package com.cutit.videocutter.ui.editor

import androidx.lifecycle.ViewModel
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.AudioTimelineSegment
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
    val selection: TrimSelection? = null,
    val keepRange: TrimSelection? = null,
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
    val extraClips: List<ExtraClipItem> = emptyList(),
    val audioSegments: List<AudioTimelineSegment> = emptyList(),
    val originalAudioVolumeRatio: Float = 1f
) {
    val effectiveWindowEndMs: Long
        get() = if (windowEndMs > windowStartMs) windowEndMs else durationMs

    /** The source range and cuts remain independent when switching tools. */
    val effectiveKeepRange: TrimSelection?
        get() = if (trimMode == TrimMode.KEEP_SELECTION) selection else keepRange

    val activeCuts: List<TrimSelection> get() = cuts

    val keptSegments: List<TrimSelection>
        get() = effectiveKeepRange?.let { computeKeptSegments(it, cuts) } ?: emptyList()

    val exportedDurationMs: Long
        get() {
            val baseMs = keptSegments.sumOf { it.durationMs }
            return if (exportPlaybackSpeed > 0f) (baseMs / exportPlaybackSpeed).toLong() else baseMs
        }
}

class EditorViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()
    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()
    private data class TrimSnapshot(
        val selection: TrimSelection?,
        val keepRange: TrimSelection?,
        val cuts: List<TrimSelection>,
        val activeCutIndex: Int,
        val mode: TrimMode
    )
    private val undoStack = ArrayDeque<TrimSnapshot>()

    private fun EditorUiState.snapshot() = TrimSnapshot(selection, keepRange, cuts, activeCutIndex, trimMode)

    fun resetForMedia() {
        undoStack.clear()
        _uiState.value = EditorUiState()
        _playheadMs.value = 0L
    }

    fun setDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        val before = _uiState.value
        if (before.durationMs == durationMs) return
        undoStack.clear()
        _uiState.update { current ->
            if (current.durationMs == durationMs) current
            else {
                current.copy(
                    durationMs = durationMs,
                    selection = TrimSelection(0L, durationMs),
                    keepRange = null,
                    cuts = emptyList(),
                    activeCutIndex = 0,
                    trimMode = TrimMode.KEEP_SELECTION,
                    zoomLevel = 1f,
                    windowStartMs = 0L,
                    windowEndMs = durationMs,
                    canUndo = false,
                    startError = null,
                    endError = null
                )
            }
        }
        _playheadMs.value = 0L
    }

    /** Records the current selection once before a continuous drag or discrete edit. */
    fun recordUndoSnapshot() {
        val current = _uiState.value.snapshot()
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

    private fun clampPlayheadToCurrentState() {
        val current = _uiState.value
        _playheadMs.value = clampPlayhead(_playheadMs.value, current.durationMs, current.selection, current.trimMode)
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        _uiState.update {
            it.copy(
                selection = previous.selection,
                keepRange = previous.keepRange,
                cuts = previous.cuts,
                activeCutIndex = previous.activeCutIndex,
                trimMode = previous.mode,
                canUndo = undoStack.isNotEmpty(),
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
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
                    defaultCutIn(current.effectiveKeepRange ?: TrimSelection(0L, current.durationMs))
                } else {
                    TrimSelection(0L, current.durationMs)
                }
                current.copy(
                    selection = restored,
                    cuts = if (current.trimMode == TrimMode.REMOVE_SELECTION && current.activeCutIndex in current.cuts.indices)
                        current.cuts.toMutableList().apply { this[current.activeCutIndex] = restored } else current.cuts,
                    canUndo = undoStack.isNotEmpty(),
                    startError = null,
                    endError = null
                )
            }
        }
        _playheadMs.value = _uiState.value.selection?.let { selection ->
            if (_uiState.value.trimMode == TrimMode.REMOVE_SELECTION) 0L
            else clampPlayhead(_playheadMs.value, _uiState.value.durationMs, selection, _uiState.value.trimMode)
        } ?: 0L
    }

    fun setTrimMode(mode: TrimMode) {
        _uiState.update { current ->
            if (current.trimMode == mode || current.durationMs <= 0L) return@update current
            if (mode == TrimMode.REMOVE_SELECTION) {
                val keep = current.selection ?: return@update current
                val index = current.activeCutIndex.coerceIn(0, (current.cuts.size - 1).coerceAtLeast(0))
                val cut = current.cuts.getOrNull(index) ?: defaultCutIn(keep)
                current.copy(
                    trimMode = mode, keepRange = keep, selection = cut, activeCutIndex = index,
                    cuts = if (current.cuts.isEmpty()) listOf(cut) else current.cuts,
                    startError = null, endError = null
                )
            } else {
                current.copy(
                    trimMode = mode, selection = current.keepRange ?: TrimSelection(0L, current.durationMs),
                    startError = null, endError = null
                )
            }
        }
        clampPlayheadToCurrentState()
    }

    private fun defaultCutIn(keep: TrimSelection): TrimSelection {
        val relative = defaultMiddleSelection(keep.durationMs)
        return TrimSelection(keep.startMs + relative.startMs, keep.startMs + relative.endMs)
    }

    fun setNudgeStep(stepMs: Long) {
        _uiState.update { it.copy(nudgeStepMs = stepMs.coerceAtLeast(50L)) }
    }

    fun toggleLooping() {
        _uiState.update { it.copy(isLooping = !it.isLooping) }
    }

    fun setLooping(isLooping: Boolean) {
        _uiState.update { it.copy(isLooping = isLooping) }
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
        setZoomWindow((current.zoomLevel * 2f).coerceAtMost(MAX_ZOOM), _playheadMs.value)
    }

    fun zoomOut() {
        val current = _uiState.value
        setZoomWindow((current.zoomLevel / 2f).coerceAtLeast(1f), _playheadMs.value)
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
        val current = _uiState.value
        _playheadMs.value = clampPlayhead(positionMs, current.durationMs, current.selection, current.trimMode)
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
        val current = _uiState.value
        var updatedSelection: TrimSelection? = null
        _uiState.update { current ->
            val duration = current.durationMs
            if (duration <= 0L) return@update current
            val previous = current.selection ?: TrimSelection(0L, duration)
            val bounds = if (current.trimMode == TrimMode.REMOVE_SELECTION) current.effectiveKeepRange else null
            val lower = bounds?.startMs ?: 0L
            val upper = bounds?.endMs ?: duration
            val start = (startMs ?: previous.startMs).coerceIn(lower, upper)
            val end = (endMs ?: previous.endMs).coerceIn(lower, upper)
            when {
                startMs != null && start >= end -> current.copy(startError = "Start must be before end")
                endMs != null && end <= start -> current.copy(endError = "End must be after start")
                else -> {
                    val updated = TrimSelection(start, end)
                    updatedSelection = updated
                    val updatedCuts = if (current.trimMode == TrimMode.REMOVE_SELECTION) {
                        current.cuts.toMutableList().apply {
                            if (current.activeCutIndex in indices) this[current.activeCutIndex] = updated
                            else add(updated)
                        }
                    } else current.cuts
                    current.copy(
                        selection = updated,
                        cuts = updatedCuts,
                        activeCutIndex = if (current.trimMode == TrimMode.REMOVE_SELECTION && current.activeCutIndex !in updatedCuts.indices) updatedCuts.lastIndex else current.activeCutIndex,
                        startError = null,
                        endError = null
                    )
                }
            }
        }
        updatedSelection?.let {
            _playheadMs.value = clampPlayhead(_playheadMs.value, current.durationMs, it, current.trimMode)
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
            val keep = current.effectiveKeepRange ?: return@update current
            val cuts = current.cuts.toMutableList()
            val selected = current.selection
            if (cuts.isEmpty() && selected != null) cuts.add(selected)
            val nextStart = (selected?.endMs ?: keep.startMs).coerceIn(keep.startMs, keep.endMs - 1L)
            val nextEnd = (nextStart + 5_000L).coerceAtMost(keep.endMs)
            val next = if (nextEnd > nextStart) TrimSelection(nextStart, nextEnd) else defaultCutIn(keep)
            cuts.add(next)
            current.copy(cuts = cuts, activeCutIndex = cuts.lastIndex, selection = next,
                startError = null, endError = null)
        }
        clampPlayheadToCurrentState()
    }

    fun selectCut(index: Int) {
        _uiState.update { current ->
            val cut = current.cuts.getOrNull(index) ?: return@update current
            current.copy(activeCutIndex = index, selection = cut, startError = null, endError = null)
        }
        clampPlayheadToCurrentState()
    }

    fun removeCutAt(index: Int) {
        if (index !in _uiState.value.cuts.indices) return
        recordUndoSnapshot()
        _uiState.update { current ->
            val cuts = current.cuts.toMutableList().apply { removeAt(index) }
            val nextIndex = index.coerceAtMost(cuts.lastIndex).coerceAtLeast(0)
            val keep = current.effectiveKeepRange ?: return@update current
            val next = if (current.trimMode == TrimMode.REMOVE_SELECTION) cuts.getOrNull(nextIndex) ?: defaultCutIn(keep) else current.selection
            current.copy(cuts = cuts, activeCutIndex = nextIndex, selection = next,
                startError = null, endError = null)
        }
        clampPlayheadToCurrentState()
    }

    fun clearAllCuts() {
        recordUndoSnapshot()
        _uiState.update { current ->
            val keep = current.effectiveKeepRange ?: return@update current
            current.copy(cuts = emptyList(), activeCutIndex = 0,
                selection = if (current.trimMode == TrimMode.REMOVE_SELECTION) defaultCutIn(keep) else current.selection,
                startError = null, endError = null)
        }
        clampPlayheadToCurrentState()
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
        _uiState.update { current ->
            val segments = if (audio == null) emptyList() else listOf(
                AudioTimelineSegment(
                    uri = audio.uri,
                    displayName = audio.displayName,
                    mediaDurationMs = audio.durationMs,
                    sourceStartMs = audio.startMs,
                    sourceEndMs = audio.endMs.takeIf { it > audio.startMs } ?: audio.durationMs,
                    volumeRatio = audio.volumeRatio,
                    mode = audio.mode
                )
            )
            current.copy(externalAudio = audio, audioSegments = segments)
        }
    }

    fun addExternalAudioSegment(audio: ExternalAudioTrack) {
        _uiState.update { current ->
            val newSegment = AudioTimelineSegment(
                uri = audio.uri,
                displayName = audio.displayName,
                mediaDurationMs = audio.durationMs,
                sourceStartMs = audio.startMs,
                sourceEndMs = audio.endMs.takeIf { it > audio.startMs } ?: audio.durationMs,
                volumeRatio = audio.volumeRatio,
                mode = audio.mode
            )
            current.copy(
                externalAudio = current.externalAudio ?: audio,
                audioSegments = current.audioSegments + newSegment
            )
        }
    }

    fun restoreAudioTracks(segments: List<AudioTimelineSegment>, originalVolumeRatio: Float) {
        val first = segments.firstOrNull()
        val legacyTrack = first?.let {
            ExternalAudioTrack(
                uri = it.uri,
                displayName = it.displayName,
                durationMs = it.mediaDurationMs,
                startMs = it.sourceStartMs,
                endMs = it.sourceEndMs,
                volumeRatio = it.volumeRatio,
                mode = it.mode
            )
        }
        _uiState.update { current ->
            current.copy(
                audioSegments = segments,
                externalAudio = legacyTrack,
                originalAudioVolumeRatio = originalVolumeRatio.coerceIn(0f, 2f)
            )
        }
    }

    fun updateExternalAudioTrim(startMs: Long, endMs: Long) {
        _uiState.update { current ->
            val ext = current.externalAudio ?: return@update current
            val boundedStart = startMs.coerceAtLeast(0L)
            val boundedEnd = endMs.coerceAtLeast(boundedStart)
            current.copy(
                externalAudio = ext.copy(startMs = boundedStart, endMs = boundedEnd),
                audioSegments = current.audioSegments.mapIndexed { index, segment ->
                    if (index == 0) segment.copy(sourceStartMs = boundedStart, sourceEndMs = boundedEnd) else segment
                }
            )
        }
    }

    fun updateExternalAudioVolume(volumeRatio: Float) {
        _uiState.update { current ->
            val ext = current.externalAudio ?: return@update current
            val bounded = volumeRatio.coerceIn(0f, 2f)
            current.copy(
                externalAudio = ext.copy(volumeRatio = bounded),
                audioSegments = current.audioSegments.map { it.copy(volumeRatio = bounded) }
            )
        }
    }

    fun setExternalAudioMode(mode: ExternalAudioMode) {
        _uiState.update { current ->
            val ext = current.externalAudio ?: return@update current
            current.copy(
                externalAudio = ext.copy(mode = mode),
                audioSegments = current.audioSegments.map { it.copy(mode = mode) }
            )
        }
    }

    fun updateAudioSegmentVolume(id: String, volumeRatio: Float) {
        val bounded = volumeRatio.coerceIn(0f, 2f)
        _uiState.update { current ->
            val firstId = current.audioSegments.firstOrNull()?.id
            current.copy(
                externalAudio = if (id == firstId) current.externalAudio?.copy(volumeRatio = bounded) else current.externalAudio,
                audioSegments = current.audioSegments.map { if (it.id == id) it.copy(volumeRatio = bounded) else it }
            )
        }
    }

    fun setAudioSegmentMode(id: String, mode: ExternalAudioMode) {
        _uiState.update { current ->
            val firstId = current.audioSegments.firstOrNull()?.id
            current.copy(
                externalAudio = if (id == firstId) current.externalAudio?.copy(mode = mode) else current.externalAudio,
                audioSegments = current.audioSegments.map { if (it.id == id) it.copy(mode = mode) else it }
            )
        }
    }

    fun setOriginalAudioVolume(volumeRatio: Float) {
        _uiState.update { it.copy(originalAudioVolumeRatio = volumeRatio.coerceIn(0f, 2f)) }
    }

    /** Splits the selected audio region at an output-timeline position without rendering media. */
    fun splitAudioSegment(id: String, timelinePositionMs: Long) {
        _uiState.update { current ->
            val index = current.audioSegments.indexOfFirst { it.id == id }
            if (index < 0) return@update current
            val segment = current.audioSegments[index]
            val splitAt = timelinePositionMs - segment.timelineStartMs
            if (splitAt <= 0L || splitAt >= segment.sourceDurationMs) return@update current
            val sourceSplit = segment.sourceStartMs + splitAt
            val left = segment.copy(sourceEndMs = sourceSplit)
            val right = segment.copy(
                id = java.util.UUID.randomUUID().toString(),
                sourceStartMs = sourceSplit,
                timelineStartMs = timelinePositionMs
            )
            current.copy(audioSegments = current.audioSegments.toMutableList().also {
                it[index] = left
                it.add(index + 1, right)
            })
        }
    }

    fun moveAudioSegment(id: String, timelineStartMs: Long) {
        _uiState.update { current ->
            current.copy(audioSegments = current.audioSegments.map {
                if (it.id == id) it.copy(timelineStartMs = timelineStartMs.coerceAtLeast(0L)) else it
            })
        }
    }

    fun trimAudioSegment(id: String, sourceStartMs: Long, sourceEndMs: Long) {
        if (sourceEndMs <= sourceStartMs) return
        _uiState.update { current ->
            current.copy(audioSegments = current.audioSegments.map {
                if (it.id == id) it.copy(sourceStartMs = sourceStartMs.coerceAtLeast(0L), sourceEndMs = sourceEndMs) else it
            })
        }
    }

    fun removeAudioSegment(id: String) {
        _uiState.update { current ->
            val segments = current.audioSegments.filterNot { it.id == id }
            current.copy(
                audioSegments = segments,
                externalAudio = if (segments.isEmpty()) null else current.externalAudio
            )
        }
    }

    fun updateClipEdit(id: String, sourceStartMs: Long, sourceEndMs: Long, speed: Float, cropRect: CropRect?) {
        if (sourceEndMs <= sourceStartMs) return
        _uiState.update { current ->
            val updated = current.extraClips.map { clip ->
                if (clip.id == id) clip.copy(
                    sourceStartMs = sourceStartMs.coerceAtLeast(0L),
                    sourceEndMs = sourceEndMs,
                    playbackSpeed = speed.coerceIn(0.25f, 4f),
                    cropRect = cropRect
                ) else clip
            }
            val primaryDuration = (current.durationMs - current.extraClips.sumOf { it.editedDurationMs }).coerceAtLeast(0L)
            val newDuration = (primaryDuration + updated.sumOf { it.editedDurationMs }).coerceAtLeast(1L)
            val oldSelection = current.selection ?: TrimSelection(0L, current.durationMs.coerceAtLeast(1L))
            val wasFullSelection = oldSelection.startMs == 0L && oldSelection.endMs >= current.durationMs
            val newStart = if (wasFullSelection) 0L else oldSelection.startMs.coerceIn(0L, newDuration - 1L)
            val newEnd = if (wasFullSelection) newDuration else oldSelection.endMs.coerceIn(newStart + 1L, newDuration)
            val updatedCuts = current.cuts.mapNotNull { cut ->
                val start = cut.startMs.coerceIn(0L, newDuration)
                val end = cut.endMs.coerceIn(0L, newDuration)
                if (end > start) TrimSelection(start, end) else null
            }
            val currentWindowStart = current.windowStartMs.coerceIn(0L, newDuration - 1L)
            val currentWindowEnd = current.effectiveWindowEndMs.coerceIn(currentWindowStart + 1L, newDuration)
            current.copy(
                extraClips = updated,
                durationMs = newDuration,
                selection = TrimSelection(newStart, newEnd),
                keepRange = current.keepRange?.let { range ->
                    val start = range.startMs.coerceIn(0L, newDuration - 1L)
                    TrimSelection(start, range.endMs.coerceIn(start + 1L, newDuration))
                },
                cuts = updatedCuts,
                activeCutIndex = updatedCuts.lastIndex.coerceAtLeast(0),
                windowStartMs = currentWindowStart,
                windowEndMs = currentWindowEnd
            )
        }
        clampPlayheadToCurrentState()
    }

    fun addExtraClip(clip: ExtraClipItem) {
        _uiState.update { current ->
            val updatedClips = current.extraClips + clip
            val primaryDurationMs = (current.durationMs - current.extraClips.sumOf { it.editedDurationMs })
                .coerceAtLeast(0L)
            val newTotalMs = primaryDurationMs + updatedClips.sumOf { it.editedDurationMs }
            current.copy(
                durationMs = newTotalMs.coerceAtLeast(1L),
                extraClips = updatedClips,
                keepRange = null, cuts = emptyList(), activeCutIndex = 0, trimMode = TrimMode.KEEP_SELECTION,
                selection = TrimSelection(0L, newTotalMs.coerceAtLeast(1L)),
                windowEndMs = newTotalMs
            )
        }
        clampPlayheadToCurrentState()
    }

    fun removeExtraClip(id: String) {
        _uiState.update { current ->
            val updatedClips = current.extraClips.filterNot { it.id == id }
            val primaryDurationMs = (current.durationMs - current.extraClips.sumOf { it.editedDurationMs })
                .coerceAtLeast(0L)
            val newTotalMs = primaryDurationMs + updatedClips.sumOf { it.editedDurationMs }
            current.copy(
                durationMs = newTotalMs.coerceAtLeast(1L),
                extraClips = updatedClips,
                keepRange = null, cuts = emptyList(), activeCutIndex = 0, trimMode = TrimMode.KEEP_SELECTION,
                selection = TrimSelection(0L, newTotalMs.coerceAtLeast(1L)),
                windowEndMs = newTotalMs
            )
        }
        clampPlayheadToCurrentState()
    }

    fun moveExtraClip(id: String, targetIndex: Int) {
        _uiState.update { current ->
            val fromIndex = current.extraClips.indexOfFirst { it.id == id }
            if (fromIndex < 0 || targetIndex !in current.extraClips.indices || fromIndex == targetIndex) return@update current
            val reordered = current.extraClips.toMutableList().apply {
                add(targetIndex, removeAt(fromIndex))
            }
            current.copy(extraClips = reordered)
        }
    }

    /** Replaces the merge tail when its first clip is promoted to the primary source. */
    fun setExtraClipsAfterPrimaryPromotion(clips: List<ExtraClipItem>) {
        undoStack.clear()
        _uiState.update { current ->
            current.copy(
                extraClips = clips,
                durationMs = 0L,
                selection = null,
                keepRange = null, trimMode = TrimMode.KEEP_SELECTION,
                cuts = emptyList(),
                activeCutIndex = 0,
                windowStartMs = 0L,
                windowEndMs = 0L,
                canUndo = false,
                startError = null,
                endError = null
            )
        }
        _playheadMs.value = 0L
    }

    fun clearExtraClips() {
        _uiState.update { current ->
            val newTotalMs = (current.durationMs - current.extraClips.sumOf { it.durationMs })
                .coerceAtLeast(1L)
            current.copy(
                durationMs = newTotalMs,
                extraClips = emptyList(),
                keepRange = null, cuts = emptyList(), activeCutIndex = 0, trimMode = TrimMode.KEEP_SELECTION,
                selection = TrimSelection(0L, newTotalMs.coerceAtLeast(1L)),
                windowEndMs = newTotalMs
            )
        }
        clampPlayheadToCurrentState()
    }

    companion object {
        private const val MAX_ZOOM = 16f
        private const val MAX_UNDO_STEPS = 25
    }
}
