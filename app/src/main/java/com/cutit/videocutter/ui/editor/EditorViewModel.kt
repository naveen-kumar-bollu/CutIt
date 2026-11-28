package com.cutit.videocutter.ui.editor

import androidx.lifecycle.ViewModel
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.computeKeptSegments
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
    val cuts: List<TrimSelection> = emptyList(),
    val activeCutIndex: Int = 0,
    val trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    val nudgeStepMs: Long = 5_000L,
    val isLooping: Boolean = true,
    val playbackSpeed: Float = 1f,
    val isMutedPreview: Boolean = false,
    val zoomLevel: Float = 1f,
    val windowStartMs: Long = 0L,
    val windowEndMs: Long = 0L,
    val canUndo: Boolean = false,
    val startError: String? = null,
    val endError: String? = null,
    val cropRect: CropRect? = null,
    val canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
    val exportPlaybackSpeed: Float = 1.0f,
    val isReversed: Boolean = false,
    val externalAudio: ExternalAudioTrack? = null,
    val extraClips: List<ExtraClipItem> = emptyList()
) {
    val effectiveWindowEndMs: Long
        get() = if (windowEndMs > windowStartMs) windowEndMs else durationMs

    val activeCuts: List<TrimSelection>
        get() {
            if (trimMode != TrimMode.REMOVE_SELECTION) return emptyList()
            val list = cuts.toMutableList()
            val sel = selection
            if (sel != null) {
                if (activeCutIndex in list.indices) {
                    list[activeCutIndex] = sel
                } else {
                    list.add(sel)
                }
            }
            return list
        }

    val exportedDurationMs: Long
        get() {
            val range = selection ?: return 0L
            val baseMs = when (trimMode) {
                TrimMode.KEEP_SELECTION -> range.durationMs
                TrimMode.REMOVE_SELECTION -> {
                    val allCuts = activeCuts
                    if (allCuts.isEmpty()) {
                        (durationMs - range.durationMs).coerceAtLeast(0L)
                    } else {
                        computeKeptSegments(durationMs, allCuts).sumOf { it.durationMs }
                    }
                }
            }
            return if (exportPlaybackSpeed > 0f) (baseMs / exportPlaybackSpeed).toLong() else baseMs
        }
}

class EditorViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()
    private val undoStack = ArrayDeque<TrimSelection>()

    fun resetForMedia() {
        undoStack.clear()
        _uiState.value = EditorUiState()
    }

    fun setDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        _uiState.update { current ->
            if (current.durationMs == durationMs) current
            else {
                undoStack.clear()
                current.copy(
                    durationMs = durationMs,
                    playheadMs = 0L,
                    selection = TrimSelection(0L, durationMs),
                    zoomLevel = 1f,
                    windowStartMs = 0L,
                    windowEndMs = durationMs,
                    canUndo = false,
                    startError = null,
                    endError = null
                )
            }
        }
    }

    /** Records the current selection once before a continuous drag or discrete edit. */
    fun recordUndoSnapshot() {
        val current = _uiState.value.selection ?: return
        if (undoStack.lastOrNull() == current) return
        undoStack.addLast(current)
        while (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty()) }
    }

    private fun clampPlayhead(positionMs: Long, durationMs: Long, selection: TrimSelection?, trimMode: TrimMode): Long {
        if (durationMs <= 0L) return 0L
        return if (trimMode == TrimMode.KEEP_SELECTION && selection != null) {
            positionMs.coerceIn(selection.startMs, selection.endMs)
        } else {
            positionMs.coerceIn(0L, durationMs)
        }
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        _uiState.update { current ->
            val maxDur = current.durationMs
            if (maxDur <= 0L) return@update current.copy(canUndo = undoStack.isNotEmpty())
            val start = previous.startMs.coerceIn(0L, (maxDur - 1L).coerceAtLeast(0L))
            val end = previous.endMs.coerceIn((start + 1L).coerceAtMost(maxDur), maxDur)
            val restored = TrimSelection(start, end)
            current.copy(
                selection = restored,
                playheadMs = clampPlayhead(current.playheadMs, maxDur, restored, current.trimMode),
                canUndo = undoStack.isNotEmpty(),
                startError = null,
                endError = null
            )
        }
    }

    private fun defaultMiddleSelection(durationMs: Long): TrimSelection {
        if (durationMs < 4L) return TrimSelection(0L, durationMs)
        val start = (durationMs * 0.35).roundToLong().coerceIn(1L, (durationMs - 2L).coerceAtLeast(1L))
        val end = (durationMs * 0.65).roundToLong().coerceIn(start + 1L, (durationMs - 1L).coerceAtLeast(start + 1L))
        return TrimSelection(start, end)
    }

    fun resetSelection() {
        recordUndoSnapshot()
        _uiState.update { current ->
            if (current.durationMs <= 0L) current
            else {
                val restored = if (current.trimMode == TrimMode.REMOVE_SELECTION) {
                    defaultMiddleSelection(current.durationMs)
                } else {
                    TrimSelection(0L, current.durationMs)
                }
                val nextPlayhead = if (current.trimMode == TrimMode.REMOVE_SELECTION) {
                    0L
                } else {
                    clampPlayhead(current.playheadMs, current.durationMs, restored, current.trimMode)
                }
                current.copy(
                    selection = restored,
                    playheadMs = nextPlayhead,
                    canUndo = undoStack.isNotEmpty(),
                    startError = null,
                    endError = null
                )
            }
        }
    }

    fun setTrimMode(mode: TrimMode) {
        _uiState.update { current ->
            if (current.trimMode == mode) current
            else {
                val updatedSelection = if (
                    mode == TrimMode.REMOVE_SELECTION &&
                    current.durationMs >= 4_000L &&
                    current.selection != null &&
                    current.selection.startMs == 0L &&
                    current.selection.endMs == current.durationMs
                ) {
                    recordUndoSnapshot()
                    defaultMiddleSelection(current.durationMs)
                } else {
                    current.selection
                }
                current.copy(
                    trimMode = mode,
                    selection = updatedSelection,
                    playheadMs = clampPlayhead(current.playheadMs, current.durationMs, updatedSelection, mode),
                    canUndo = undoStack.isNotEmpty(),
                    startError = null,
                    endError = null
                )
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
        _uiState.update { current ->
            current.copy(
                playheadMs = clampPlayhead(positionMs, current.durationMs, current.selection, current.trimMode)
            )
        }
    }

    fun setStart(startMs: Long, recordUndo: Boolean = false) {
        if (recordUndo) recordUndoSnapshot()
        updateSelection(startMs = startMs)
    }

    fun setEnd(endMs: Long, recordUndo: Boolean = false) {
        if (recordUndo) recordUndoSnapshot()
        updateSelection(endMs = endMs)
    }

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
                else -> {
                    val updated = TrimSelection(start, end)
                    current.copy(
                        selection = updated,
                        playheadMs = clampPlayhead(current.playheadMs, duration, updated, current.trimMode),
                        startError = null,
                        endError = null
                    )
                }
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
        setStart(parsed.coerceAtMost(state.durationMs), recordUndo = true)
        return _uiState.value.startError == null
    }

    fun commitEndTimecode(value: String): Boolean {
        val state = _uiState.value
        val parsed = Timecode.parse(value)?.takeIf { it <= state.durationMs && it > (state.selection?.startMs ?: 0L) }
        if (parsed == null) {
            _uiState.update { it.copy(endError = "Enter a valid time after IN and within the video") }
            return false
        }
        setEnd(parsed, recordUndo = true)
        return _uiState.value.endError == null
    }

    fun addCut() {
        recordUndoSnapshot()
        _uiState.update { current ->
            val sel = current.selection ?: return@update current
            val newCuts = current.cuts.toMutableList()
            if (current.activeCutIndex in newCuts.indices) {
                newCuts[current.activeCutIndex] = sel
            } else {
                newCuts.add(sel)
            }
            val dur = current.durationMs
            val nextStart = (sel.endMs + 2_000L).coerceIn(0L, (dur - 2_000L).coerceAtLeast(0L))
            val nextEnd = (nextStart + 5_000L).coerceAtMost(dur)
            val nextSel = if (nextEnd > nextStart) TrimSelection(nextStart, nextEnd) else defaultMiddleSelection(dur)
            val nextIdx = newCuts.size

            current.copy(
                cuts = newCuts,
                activeCutIndex = nextIdx,
                selection = nextSel,
                startError = null,
                endError = null
            )
        }
    }

    fun selectCut(index: Int) {
        _uiState.update { current ->
            if (index !in current.cuts.indices) current
            else {
                current.copy(
                    activeCutIndex = index,
                    selection = current.cuts[index],
                    startError = null,
                    endError = null
                )
            }
        }
    }

    fun removeCutAt(index: Int) {
        recordUndoSnapshot()
        _uiState.update { current ->
            val newCuts = current.cuts.toMutableList()
            if (index in newCuts.indices) {
                newCuts.removeAt(index)
            }
            val nextIdx = (newCuts.size - 1).coerceAtLeast(0)
            val nextSel = if (newCuts.isNotEmpty()) {
                newCuts[nextIdx.coerceIn(newCuts.indices)]
            } else {
                defaultMiddleSelection(current.durationMs)
            }
            current.copy(
                cuts = newCuts,
                activeCutIndex = nextIdx,
                selection = nextSel,
                startError = null,
                endError = null
            )
        }
    }

    fun clearAllCuts() {
        recordUndoSnapshot()
        _uiState.update { current ->
            current.copy(
                cuts = emptyList(),
                activeCutIndex = 0,
                selection = defaultMiddleSelection(current.durationMs),
                startError = null,
                endError = null
            )
        }
    }

    fun setCropRect(cropRect: CropRect?) {
        _uiState.update { it.copy(cropRect = cropRect) }
    }

    fun setCropAspectRatioPreset(preset: CropAspectRatio) {
        _uiState.update { current ->
            val ratio = preset.ratio
            if (ratio == null) {
                current.copy(cropRect = CropRect(0f, 0f, 1f, 1f, preset))
            } else {
                val left = 0f
                val top = 0f
                val w = if (ratio <= 1.0f) ratio else 1.0f
                val h = if (ratio > 1.0f) 1.0f / ratio else 1.0f
                current.copy(cropRect = CropRect(left, top, left + w, top + h, preset))
            }
        }
    }

    fun setCanvasAspectRatio(canvasRatio: CanvasAspectRatio) {
        _uiState.update { it.copy(canvasAspectRatio = canvasRatio) }
    }

    fun setExportPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(exportPlaybackSpeed = speed.coerceIn(0.25f, 4.0f)) }
    }

    fun toggleReversed() {
        _uiState.update { it.copy(isReversed = !it.isReversed) }
    }

    fun setExternalAudio(audio: ExternalAudioTrack?) {
        _uiState.update { it.copy(externalAudio = audio) }
    }

    fun updateExternalAudioTrim(startMs: Long, endMs: Long) {
        _uiState.update { current ->
            val ext = current.externalAudio ?: return@update current
            current.copy(externalAudio = ext.copy(startMs = startMs, endMs = endMs))
        }
    }

    fun updateExternalAudioVolume(volumeRatio: Float) {
        _uiState.update { current ->
            val ext = current.externalAudio ?: return@update current
            current.copy(externalAudio = ext.copy(volumeRatio = volumeRatio.coerceIn(0f, 2f)))
        }
    }

    fun setExternalAudioMode(mode: ExternalAudioMode) {
        _uiState.update { current ->
            val ext = current.externalAudio ?: return@update current
            current.copy(externalAudio = ext.copy(mode = mode))
        }
    }

    fun addExtraClip(clip: ExtraClipItem) {
        _uiState.update { current ->
            val updatedClips = current.extraClips + clip
            val primaryDurationMs = (current.durationMs - current.extraClips.sumOf { it.durationMs })
                .coerceAtLeast(0L)
            val newTotalMs = primaryDurationMs + updatedClips.sumOf { it.durationMs }
            current.copy(
                durationMs = newTotalMs.coerceAtLeast(1L),
                extraClips = updatedClips,
                selection = TrimSelection(0L, newTotalMs.coerceAtLeast(1L)),
                windowEndMs = newTotalMs
            )
        }
    }

    fun removeExtraClip(id: String) {
        _uiState.update { current ->
            val updatedClips = current.extraClips.filterNot { it.id == id }
            val primaryDurationMs = (current.durationMs - current.extraClips.sumOf { it.durationMs })
                .coerceAtLeast(0L)
            val newTotalMs = primaryDurationMs + updatedClips.sumOf { it.durationMs }
            current.copy(
                durationMs = newTotalMs.coerceAtLeast(1L),
                extraClips = updatedClips,
                selection = TrimSelection(0L, newTotalMs.coerceAtLeast(1L)),
                windowEndMs = newTotalMs
            )
        }
    }

    /** Replaces the merge tail when its first clip is promoted to the primary source. */
    fun setExtraClipsAfterPrimaryPromotion(clips: List<ExtraClipItem>) {
        undoStack.clear()
        _uiState.update { current ->
            current.copy(
                extraClips = clips,
                durationMs = 0L,
                playheadMs = 0L,
                selection = null,
                cuts = emptyList(),
                activeCutIndex = 0,
                windowStartMs = 0L,
                windowEndMs = 0L,
                canUndo = false,
                startError = null,
                endError = null
            )
        }
    }

    fun clearExtraClips() {
        _uiState.update { current ->
            val newTotalMs = (current.durationMs - current.extraClips.sumOf { it.durationMs })
                .coerceAtLeast(1L)
            current.copy(
                durationMs = newTotalMs,
                extraClips = emptyList(),
                selection = TrimSelection(0L, newTotalMs.coerceAtLeast(1L)),
                windowEndMs = newTotalMs
            )
        }
    }

    companion object {
        private const val MAX_ZOOM = 16f
        private const val MAX_UNDO_STEPS = 25
    }
}
