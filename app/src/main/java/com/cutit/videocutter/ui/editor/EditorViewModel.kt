package com.cutit.videocutter.ui.editor

import androidx.lifecycle.ViewModel
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class EditorUiState(
    val durationMs: Long = 0L,
    val playheadMs: Long = 0L,
    val selection: TrimSelection? = null,
    val startError: String? = null,
    val endError: String? = null
)

class EditorViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    fun resetForMedia() {
        _uiState.value = EditorUiState()
    }

    fun setDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        _uiState.update { current ->
            if (current.durationMs == durationMs) current
            else current.copy(
                durationMs = durationMs,
                playheadMs = 0L,
                selection = TrimSelection(0L, minOf(durationMs, DEFAULT_SELECTION_MS)),
                startError = null,
                endError = null
            )
        }
    }

    fun setPlayhead(positionMs: Long) {
        _uiState.update { current -> current.copy(playheadMs = positionMs.coerceIn(0L, current.durationMs)) }
    }

    fun setStart(startMs: Long) = updateSelection(startMs = startMs)
    fun setEnd(endMs: Long) = updateSelection(endMs = endMs)

    private fun updateSelection(startMs: Long? = null, endMs: Long? = null) {
        _uiState.update { current ->
            val duration = current.durationMs
            if (duration <= 0L) return@update current
            val previous = current.selection ?: TrimSelection(0L, duration)
            val start = (startMs ?: previous.startMs).coerceIn(0L, duration)
            val end = (endMs ?: previous.endMs).coerceIn(0L, duration)
            when {
                startMs != null && start >= end -> current.copy(startError = "Start must be before end")
                endMs != null && end <= start -> current.copy(endError = "End must be after start")
                else -> current.copy(selection = TrimSelection(start, end), startError = null, endError = null)
            }
        }
    }

    fun commitStartTimecode(value: String): Boolean {
        val parsed = Timecode.parse(value)?.takeIf { it < (_uiState.value.selection?.endMs ?: 0L) }
        if (parsed == null) {
            _uiState.update { it.copy(startError = "Enter a valid time before the end time") }
            return false
        }
        setStart(parsed.coerceAtMost(_uiState.value.durationMs))
        return _uiState.value.startError == null
    }

    fun commitEndTimecode(value: String): Boolean {
        val state = _uiState.value
        val parsed = Timecode.parse(value)?.takeIf { it <= state.durationMs && it > (state.selection?.startMs ?: 0L) }
        if (parsed == null) {
            _uiState.update { it.copy(endError = "Enter a valid time after the start and within the video") }
            return false
        }
        setEnd(parsed)
        return _uiState.value.endError == null
    }
}

private const val DEFAULT_SELECTION_MS = 10 * 60 * 1_000L
