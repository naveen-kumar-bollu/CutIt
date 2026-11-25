package com.cutit.videocutter.ui.editor

import androidx.lifecycle.ViewModel
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToLong

data class EditorUiState(
    val durationMs: Long = 0L,
    val playheadMs: Long = 0L,
    val selection: TrimSelection? = null,
    val trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    val nudgeStepMs: Long = 5_000L,
    val isLooping: Boolean = true,
    val playbackSpeed: Float = 1f,
    val isMutedPreview: Boolean = false,
    val zoomLevel: Float = 1f,
    val windowStartMs: Long = 0L,
    val windowEndMs: Long = 0L,
    val startError: String? = null,
    val endError: String? = null
) {
    val effectiveWindowEndMs: Long
        get() = if (windowEndMs > windowStartMs) windowEndMs else durationMs

    val exportedDurationMs: Long
        get() {
            val range = selection ?: return 0L
            return when (trimMode) {
                TrimMode.KEEP_SELECTION -> range.durationMs
                TrimMode.REMOVE_SELECTION -> (durationMs - range.durationMs).coerceAtLeast(0L)
            }
        }
}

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
                // Select full duration by default instead of silently truncating long videos.
                selection = TrimSelection(0L, durationMs),
                zoomLevel = 1f,
                windowStartMs = 0L,
                windowEndMs = durationMs,
                startError = null,
                endError = null
            )
        }
    }

    fun resetSelection() {
        _uiState.update { current ->
            if (current.durationMs <= 0L) current
            else current.copy(
                selection = TrimSelection(0L, current.durationMs),
                startError = null,
                endError = null
            )
        }
    }

    fun setTrimMode(mode: TrimMode) {
        _uiState.update { current ->
            if (current.trimMode == mode) current
            else {
                // When switching to Remove Middle while the whole video is selected,
                // preset a sensible middle 20% slice so the user immediately sees what will be removed.
                val updatedSelection = if (
                    mode == TrimMode.REMOVE_SELECTION &&
                    current.durationMs >= 4_000L &&
                    current.selection != null &&
                    current.selection.startMs == 0L &&
                    current.selection.endMs == current.durationMs
                ) {
                    val start = (current.durationMs * 0.35).roundToLong()
                    val end = (current.durationMs * 0.65).roundToLong().coerceAtLeast(start + 1L)
                    TrimSelection(start, end)
                } else {
                    current.selection
                }
                current.copy(trimMode = mode, selection = updatedSelection, startError = null, endError = null)
            }
        }
    }

    fun setNudgeStep(stepMs: Long) {
        _uiState.update { it.copy(nudgeStepMs = stepMs.coerceAtLeast(50L)) }
    }

    fun toggleLooping() {
        _uiState.update { it.copy(isLooping = !it.isLooping) }
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.5f, 1f, 1.5f, 2f)
        _uiState.update { current ->
            val nextIdx = (speeds.indexOf(current.playbackSpeed) + 1) % speeds.size
            current.copy(playbackSpeed = speeds[nextIdx])
        }
    }

    fun toggleMutePreview() {
        _uiState.update { it.copy(isMutedPreview = !it.isMutedPreview) }
    }

    fun zoomIn() {
        val current = _uiState.value
        setZoomWindow((current.zoomLevel * 2f).coerceAtMost(MAX_ZOOM), current.playheadMs)
    }

    fun zoomOut() {
        val current = _uiState.value
        setZoomWindow((current.zoomLevel / 2f).coerceAtLeast(1f), current.playheadMs)
    }

    fun resetZoom() {
        _uiState.update { current ->
            current.copy(zoomLevel = 1f, windowStartMs = 0L, windowEndMs = current.durationMs)
        }
    }

    fun setZoomWindow(newZoom: Float, anchorMs: Long) {
        _uiState.update { current ->
            val duration = current.durationMs
            if (duration <= 0L) return@update current
            val zoom = newZoom.coerceIn(1f, MAX_ZOOM)
            if (zoom <= 1.01f) {
                return@update current.copy(zoomLevel = 1f, windowStartMs = 0L, windowEndMs = duration)
            }
            val minWindow = minOf(duration, 1_000L)
            val windowDuration = (duration / zoom).roundToLong().coerceIn(minWindow, duration)
            val anchor = anchorMs.coerceIn(0L, duration)
            val start = (anchor - windowDuration / 2L).coerceIn(0L, (duration - windowDuration).coerceAtLeast(0L))
            val end = (start + windowDuration).coerceAtMost(duration)
            current.copy(zoomLevel = zoom, windowStartMs = start, windowEndMs = end)
        }
    }

    fun panWindow(deltaMs: Long) {
        _uiState.update { current ->
            val duration = current.durationMs
            if (duration <= 0L || current.zoomLevel <= 1.01f) return@update current
            val windowDuration = (current.effectiveWindowEndMs - current.windowStartMs).coerceAtLeast(1L)
            val maxStart = (duration - windowDuration).coerceAtLeast(0L)
            val start = (current.windowStartMs + deltaMs).coerceIn(0L, maxStart)
            current.copy(windowStartMs = start, windowEndMs = (start + windowDuration).coerceAtMost(duration))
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
        val state = _uiState.value
        val parsed = Timecode.parse(value)?.takeIf { it < (state.selection?.endMs ?: 0L) }
        if (parsed == null) {
            _uiState.update { it.copy(startError = "Enter a valid time before OUT (e.g. 00:15 or 00:00:15.500)") }
            return false
        }
        setStart(parsed.coerceAtMost(state.durationMs))
        return _uiState.value.startError == null
    }

    fun commitEndTimecode(value: String): Boolean {
        val state = _uiState.value
        val parsed = Timecode.parse(value)?.takeIf { it <= state.durationMs && it > (state.selection?.startMs ?: 0L) }
        if (parsed == null) {
            _uiState.update { it.copy(endError = "Enter a valid time after IN and within the video") }
            return false
        }
        setEnd(parsed)
        return _uiState.value.endError == null
    }

    companion object {
        private const val MAX_ZOOM = 16f
    }
}
