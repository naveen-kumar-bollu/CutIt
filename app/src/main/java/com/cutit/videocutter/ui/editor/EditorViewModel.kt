package com.cutit.videocutter.ui.editor

import androidx.lifecycle.ViewModel
import com.cutit.videocutter.data.repository.EditorDraft
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.MediaOverlayItem
import com.cutit.videocutter.domain.model.MergeTransition
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoAdjustments
import com.cutit.videocutter.domain.model.VideoFilterPreset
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
    val activeCutIndex: Int = -1,
    val trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    val nudgeStepMs: Long = 1_000L,
    val isLooping: Boolean = true,
    val snapToKeyframes: Boolean = true,
    val playbackSpeed: Float = 1f,
    val isMutedPreview: Boolean = false,
    val zoomLevel: Float = 1f,
    val windowStartMs: Long = 0L,
    val windowEndMs: Long = 0L,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val startError: String? = null,
    val endError: String? = null,
    val cropRect: CropRect? = null,
    val canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
    val adjustments: VideoAdjustments = VideoAdjustments(),
    val exportPlaybackSpeed: Float = 1.0f,
    val isReversed: Boolean = false,
    val externalAudio: ExternalAudioTrack? = null,
    val extraClips: List<ExtraClipItem> = emptyList(),
    val audioSegments: List<AudioTimelineSegment> = emptyList(),
    val originalAudioVolumeRatio: Float = 1f,
    val mergeTransition: MergeTransition = MergeTransition.NONE,
    val transitionDurationMs: Long = 500L,
    val overlays: List<MediaOverlayItem> = emptyList(),
    val selectedOverlayId: String? = null
) {
    val effectiveWindowEndMs: Long
        get() = if (windowEndMs > windowStartMs) windowEndMs else durationMs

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

    val hasEdits: Boolean
        get() {
            val trimmed = effectiveKeepRange?.let { it.startMs > 0L || it.endMs < durationMs } == true
            return trimmed || cuts.isNotEmpty() || (cropRect != null && !cropRect.isDefault) ||
                canvasAspectRatio != CanvasAspectRatio.ORIGINAL || !adjustments.isDefault ||
                exportPlaybackSpeed != 1f || isReversed || audioSegments.isNotEmpty() ||
                extraClips.isNotEmpty() || overlays.isNotEmpty()
        }
    }

class EditorViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()
    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private data class EditorSnapshot(
        val selection: TrimSelection?,
        val keepRange: TrimSelection?,
        val cuts: List<TrimSelection>,
        val activeCutIndex: Int,
        val mode: TrimMode,
        val cropRect: CropRect?,
        val canvasAspectRatio: CanvasAspectRatio,
        val adjustments: VideoAdjustments,
        val exportPlaybackSpeed: Float,
        val isReversed: Boolean,
        val audioSegments: List<AudioTimelineSegment>,
        val externalAudio: ExternalAudioTrack?,
        val originalAudioVolumeRatio: Float,
        val extraClips: List<ExtraClipItem>,
        val durationMs: Long,
        val mergeTransition: MergeTransition,
        val transitionDurationMs: Long,
        val overlays: List<MediaOverlayItem>
    )

    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()

    private fun EditorUiState.snapshot() = EditorSnapshot(
        selection = selection,
        keepRange = keepRange,
        cuts = cuts,
        activeCutIndex = activeCutIndex,
        mode = trimMode,
        cropRect = cropRect,
        canvasAspectRatio = canvasAspectRatio,
        adjustments = adjustments,
        exportPlaybackSpeed = exportPlaybackSpeed,
        isReversed = isReversed,
        audioSegments = audioSegments,
        externalAudio = externalAudio,
        originalAudioVolumeRatio = originalAudioVolumeRatio,
        extraClips = extraClips,
        durationMs = durationMs,
        mergeTransition = mergeTransition,
        transitionDurationMs = transitionDurationMs,
        overlays = overlays
    )

    private fun applySnapshot(s: EditorSnapshot) {
        _uiState.update {
            it.copy(
                selection = s.selection,
                keepRange = s.keepRange,
                cuts = s.cuts,
                activeCutIndex = s.activeCutIndex,
                trimMode = s.mode,
                cropRect = s.cropRect,
                canvasAspectRatio = s.canvasAspectRatio,
                adjustments = s.adjustments,
                exportPlaybackSpeed = s.exportPlaybackSpeed,
                isReversed = s.isReversed,
                audioSegments = s.audioSegments,
                externalAudio = s.externalAudio,
                originalAudioVolumeRatio = s.originalAudioVolumeRatio,
                extraClips = s.extraClips,
                durationMs = s.durationMs,
                mergeTransition = s.mergeTransition,
                transitionDurationMs = s.transitionDurationMs,
                overlays = s.overlays,
                selectedOverlayId = it.selectedOverlayId?.takeIf { id -> s.overlays.any { ov -> ov.id == id } },
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
    }

    fun resetForMedia() {
        undoStack.clear()
        redoStack.clear()
        _uiState.value = EditorUiState()
        _playheadMs.value = 0L
    }

    fun toDraft(sourceUri: String, displayName: String?, rotationDegrees: Int): EditorDraft {
        val s = _uiState.value
        return EditorDraft(
            sourceUri = sourceUri,
            displayName = displayName,
            durationMs = s.durationMs,
            selection = s.selection,
            keepRange = s.keepRange,
            cuts = s.cuts,
            trimMode = s.trimMode,
            cropRect = s.cropRect,
            canvasAspectRatio = s.canvasAspectRatio,
            adjustments = s.adjustments,
            exportPlaybackSpeed = s.exportPlaybackSpeed,
            isReversed = s.isReversed,
            rotationDegrees = rotationDegrees,
            audioSegments = s.audioSegments,
            extraClips = s.extraClips,
            originalAudioVolumeRatio = s.originalAudioVolumeRatio,
            overlays = s.overlays,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun restoreDraft(draft: EditorDraft) {
        undoStack.clear()
        redoStack.clear()
        val firstAudio = draft.audioSegments.firstOrNull()?.let {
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
            val dur = draft.durationMs.coerceAtLeast(current.durationMs)
            current.copy(
                durationMs = dur,
                selection = draft.selection ?: if (dur > 0L) TrimSelection(0L, dur) else null,
                keepRange = draft.keepRange,
                cuts = draft.cuts,
                trimMode = draft.trimMode,
                cropRect = draft.cropRect,
                canvasAspectRatio = draft.canvasAspectRatio,
                adjustments = draft.adjustments,
                exportPlaybackSpeed = draft.exportPlaybackSpeed,
                isReversed = draft.isReversed,
                audioSegments = draft.audioSegments,
                externalAudio = firstAudio,
                extraClips = draft.extraClips,
                originalAudioVolumeRatio = draft.originalAudioVolumeRatio,
                overlays = draft.overlays,
                selectedOverlayId = draft.overlays.firstOrNull()?.id,
                windowStartMs = 0L,
                windowEndMs = dur,
                canUndo = false,
                canRedo = false
            )
        }
        clampPlayheadToCurrentState()
    }

    fun addOverlay(item: MediaOverlayItem) {
        recordUndoSnapshot()
        _uiState.update { state ->
            state.copy(
                overlays = state.overlays + item,
                selectedOverlayId = item.id
            )
        }
    }

    fun selectOverlay(id: String?) {
        _uiState.update { it.copy(selectedOverlayId = id) }
    }

    fun updateOverlay(
        id: String,
        recordUndo: Boolean = false,
        transform: (MediaOverlayItem) -> MediaOverlayItem
    ) {
        if (recordUndo) recordUndoSnapshot()
        _uiState.update { state ->
            state.copy(
                overlays = state.overlays.map { item ->
                    if (item.id == id) {
                        val next = transform(item)
                        next.copy(
                            centerXFrac = next.centerXFrac.coerceIn(0.05f, 0.95f),
                            centerYFrac = next.centerYFrac.coerceIn(0.05f, 0.95f),
                            widthFrac = next.widthFrac.coerceIn(0.06f, 0.90f),
                            opacity = next.opacity.coerceIn(0.10f, 1.0f),
                            startMs = next.startMs.coerceAtLeast(0L),
                            endMs = if (next.endMs > 0L) next.endMs.coerceAtLeast(next.startMs + 200L) else 0L
                        )
                    } else item
                }
            )
        }
    }

    fun removeOverlay(id: String) {
        recordUndoSnapshot()
        _uiState.update { state ->
            val remaining = state.overlays.filterNot { it.id == id }
            state.copy(
                overlays = remaining,
                selectedOverlayId = if (state.selectedOverlayId == id) remaining.lastOrNull()?.id else state.selectedOverlayId
            )
        }
    }

    fun clearOverlays() {
        if (_uiState.value.overlays.isEmpty()) return
        recordUndoSnapshot()
        _uiState.update { it.copy(overlays = emptyList(), selectedOverlayId = null) }
    }

    fun setDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        val before = _uiState.value
        if (before.durationMs == durationMs) return
        undoStack.clear()
        redoStack.clear()
        _uiState.update { current ->
            if (current.durationMs == durationMs) current
            else {
                current.copy(
                    durationMs = durationMs,
                    selection = TrimSelection(0L, durationMs),
                    keepRange = null,
                    cuts = emptyList(),
                    activeCutIndex = -1,
                    trimMode = TrimMode.KEEP_SELECTION,
                    zoomLevel = 1f,
                    windowStartMs = 0L,
                    windowEndMs = durationMs,
                    canUndo = false,
                    canRedo = false,
                    startError = null,
                    endError = null
                )
            }
        }
        _playheadMs.value = 0L
    }

    /** Records the current state once before a continuous drag or discrete edit. */
    fun recordUndoSnapshot() {
        val current = _uiState.value.snapshot()
        if (undoStack.lastOrNull() == current) return
        undoStack.addLast(current)
        redoStack.clear()
        while (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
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
        redoStack.addLast(_uiState.value.snapshot())
        while (redoStack.size > MAX_UNDO_STEPS) redoStack.removeFirst()
        applySnapshot(previous)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_uiState.value.snapshot())
        while (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()
        applySnapshot(next)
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
                    canRedo = redoStack.isNotEmpty(),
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
                // Start in draft mode (activeCutIndex = -1) without mutating cuts.
                // Nothing is removed until the user explicitly taps "Cut out range".
                val draft = if (current.activeCutIndex in current.cuts.indices) {
                    current.cuts[current.activeCutIndex]
                } else {
                    defaultCutIn(keep)
                }
                val nextActiveIndex = if (current.activeCutIndex in current.cuts.indices) current.activeCutIndex else -1
                current.copy(
                    trimMode = mode,
                    keepRange = keep,
                    selection = draft,
                    activeCutIndex = nextActiveIndex,
                    startError = null,
                    endError = null
                )
            } else {
                current.copy(
                    trimMode = mode,
                    selection = current.keepRange ?: TrimSelection(0L, current.durationMs),
                    activeCutIndex = -1,
                    startError = null,
                    endError = null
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
        _uiState.update { it.copy(nudgeStepMs = stepMs.coerceAtLeast(33L)) }
    }

    fun toggleLooping() {
        _uiState.update { it.copy(isLooping = !it.isLooping) }
    }

    fun setLooping(isLooping: Boolean) {
        _uiState.update { it.copy(isLooping = isLooping) }
    }

    fun setSnapToKeyframes(enabled: Boolean) {
        _uiState.update { it.copy(snapToKeyframes = enabled) }
    }

    fun toggleSnapToKeyframes() {
        _uiState.update { it.copy(snapToKeyframes = !it.snapToKeyframes) }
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

    fun setStartToPlayhead() {
        val sel = _uiState.value.selection ?: return
        val ph = _playheadMs.value
        if (ph < sel.endMs) setStart(ph, recordUndo = true)
    }

    fun setEndToPlayhead() {
        val sel = _uiState.value.selection ?: return
        val ph = _playheadMs.value
        if (ph > sel.startMs) setEnd(ph, recordUndo = true)
    }

    /** Creates a cut starting at the current playhead and enters Cut Out mode so the user can drop or adjust that segment. */
    fun splitAtPlayhead(): Boolean {
        val current = _uiState.value
        val keep = current.effectiveKeepRange ?: return false
        val ph = _playheadMs.value
        if (ph <= keep.startMs + 50L || ph >= keep.endMs - 50L) return false
        recordUndoSnapshot()
        val cutDuration = minOf(2_000L, keep.endMs - ph)
        val newCut = TrimSelection(ph, (ph + cutDuration).coerceAtMost(keep.endMs))
        _uiState.update { state ->
            val updatedCuts = (state.cuts + newCut).sortedBy { it.startMs }
            val newIndex = updatedCuts.indexOfFirst { it == newCut }.coerceAtLeast(0)
            state.copy(
                trimMode = TrimMode.REMOVE_SELECTION,
                keepRange = keep,
                cuts = updatedCuts,
                activeCutIndex = newIndex,
                selection = newCut,
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
        return true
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
        _uiState.update { state ->
            val duration = state.durationMs
            if (duration <= 0L) return@update state
            val previous = state.selection ?: TrimSelection(0L, duration)
            val bounds = if (state.trimMode == TrimMode.REMOVE_SELECTION) state.effectiveKeepRange else null
            val lower = bounds?.startMs ?: 0L
            val upper = bounds?.endMs ?: duration
            val start = (startMs ?: previous.startMs).coerceIn(lower, upper)
            val end = (endMs ?: previous.endMs).coerceIn(lower, upper)
            when {
                startMs != null && start >= end -> state.copy(startError = "Start must be before end")
                endMs != null && end <= start -> state.copy(endError = "End must be after start")
                else -> {
                    val updated = TrimSelection(start, end)
                    updatedSelection = updated
                    val updatedCuts = if (state.trimMode == TrimMode.REMOVE_SELECTION && state.activeCutIndex in state.cuts.indices) {
                        state.cuts.toMutableList().apply { this[state.activeCutIndex] = updated }
                    } else state.cuts
                    state.copy(
                        selection = updated,
                        cuts = updatedCuts,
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

    /** Commits the current draft range in Cut Out mode into the list of removed segments. */
    fun commitPendingCut(): Boolean {
        val current = _uiState.value
        if (current.trimMode != TrimMode.REMOVE_SELECTION) return false
        val draft = current.selection ?: return false
        if (draft.endMs <= draft.startMs) return false
        recordUndoSnapshot()
        _uiState.update { state ->
            val updatedCuts = (state.cuts + draft).sortedBy { it.startMs }
            val committedIndex = updatedCuts.indexOfFirst { it == draft }.coerceAtLeast(0)
            state.copy(
                cuts = updatedCuts,
                activeCutIndex = committedIndex,
                selection = draft,
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
        return true
    }

    /** Prepares a fresh draft range inside the keep range without committing it to cuts yet. */
    fun startNewDraftCut() {
        _uiState.update { current ->
            val keep = current.effectiveKeepRange ?: return@update current
            val lastEnd = current.cuts.maxOfOrNull { it.endMs } ?: current.selection?.endMs ?: keep.startMs
            val nextStart = lastEnd.coerceIn(keep.startMs, (keep.endMs - 1L).coerceAtLeast(keep.startMs))
            val nextEnd = (nextStart + 5_000L).coerceAtMost(keep.endMs)
            val draft = if (nextEnd > nextStart) TrimSelection(nextStart, nextEnd) else defaultCutIn(keep)
            current.copy(
                activeCutIndex = -1,
                selection = draft,
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
    }

    fun addCut() {
        if (_uiState.value.activeCutIndex in _uiState.value.cuts.indices) {
            startNewDraftCut()
        } else {
            commitPendingCut()
        }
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
            val keep = current.effectiveKeepRange ?: return@update current
            val next = if (current.trimMode == TrimMode.REMOVE_SELECTION) {
                current.selection ?: defaultCutIn(keep)
            } else {
                current.selection
            }
            current.copy(
                cuts = cuts,
                activeCutIndex = -1,
                selection = next,
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
    }

    fun clearAllCuts() {
        recordUndoSnapshot()
        _uiState.update { current ->
            val keep = current.effectiveKeepRange ?: return@update current
            current.copy(
                cuts = emptyList(),
                activeCutIndex = -1,
                selection = if (current.trimMode == TrimMode.REMOVE_SELECTION) defaultCutIn(keep) else current.selection,
                startError = null,
                endError = null
            )
        }
        clampPlayheadToCurrentState()
    }

    fun setCropRect(cropRect: CropRect?) {
        recordUndoSnapshot()
        _uiState.update { it.copy(cropRect = cropRect) }
    }

    fun setCropAspectRatioPreset(preset: CropAspectRatio) {
        recordUndoSnapshot()
        _uiState.update { current ->
            val ratio = preset.ratio
            if (ratio == null) {
                current.copy(cropRect = CropRect(0f, 0f, 1f, 1f, preset))
            } else {
                val w = if (ratio <= 1.0f) ratio else 1.0f
                val h = if (ratio > 1.0f) 1.0f / ratio else 1.0f
                current.copy(cropRect = CropRect(0f, 0f, w, h, preset))
            }
        }
    }

    fun setCanvasAspectRatio(canvasRatio: CanvasAspectRatio) {
        recordUndoSnapshot()
        _uiState.update { it.copy(canvasAspectRatio = canvasRatio) }
    }

    fun setAdjustments(adjustments: VideoAdjustments) {
        _uiState.update { it.copy(adjustments = adjustments) }
    }

    fun resetAdjustments() {
        recordUndoSnapshot()
        _uiState.update { it.copy(adjustments = VideoAdjustments()) }
    }

    fun toggleFlipHorizontal() {
        recordUndoSnapshot()
        _uiState.update { it.copy(adjustments = it.adjustments.copy(flipHorizontal = !it.adjustments.flipHorizontal)) }
    }

    fun applyFilterPreset(preset: VideoFilterPreset) {
        recordUndoSnapshot()
        _uiState.update {
            it.copy(
                adjustments = it.adjustments.copy(
                    brightness = preset.brightness,
                    contrast = preset.contrast,
                    saturation = preset.saturation
                )
            )
        }
    }

    fun setMergeTransition(transition: MergeTransition) {
        recordUndoSnapshot()
        _uiState.update { it.copy(mergeTransition = transition) }
    }

    fun setTransitionDurationMs(durationMs: Long) {
        recordUndoSnapshot()
        _uiState.update { it.copy(transitionDurationMs = durationMs.coerceIn(200L, 1_500L)) }
    }

    fun toggleFlipVertical() {
        recordUndoSnapshot()
        _uiState.update { it.copy(adjustments = it.adjustments.copy(flipVertical = !it.adjustments.flipVertical)) }
    }

    fun setExportPlaybackSpeed(speed: Float) {
        recordUndoSnapshot()
        _uiState.update { it.copy(exportPlaybackSpeed = speed.coerceIn(0.25f, 4.0f)) }
    }

    fun toggleReversed() {
        recordUndoSnapshot()
        _uiState.update { it.copy(isReversed = !it.isReversed) }
    }

    fun setExternalAudio(audio: ExternalAudioTrack?) {
        recordUndoSnapshot()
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
        recordUndoSnapshot()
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

    fun updateAudioSegmentFades(id: String, fadeInSeconds: Float, fadeOutSeconds: Float) {
        _uiState.update { current ->
            current.copy(
                audioSegments = current.audioSegments.map {
                    if (it.id == id) it.copy(
                        fadeInSeconds = fadeInSeconds.coerceIn(0f, 5f),
                        fadeOutSeconds = fadeOutSeconds.coerceIn(0f, 5f)
                    ) else it
                }
            )
        }
    }

    fun setAudioSegmentMode(id: String, mode: ExternalAudioMode) {
        recordUndoSnapshot()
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

    fun splitAudioSegment(id: String, timelinePositionMs: Long) {
        recordUndoSnapshot()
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
        val safeStart = sourceStartMs.coerceAtLeast(0L)
        _uiState.update { current ->
            val firstId = current.audioSegments.firstOrNull()?.id
            current.copy(
                externalAudio = if (id == firstId) {
                    current.externalAudio?.copy(startMs = safeStart, endMs = sourceEndMs)
                } else current.externalAudio,
                audioSegments = current.audioSegments.map {
                    if (it.id == id) it.copy(sourceStartMs = safeStart, sourceEndMs = sourceEndMs) else it
                }
            )
        }
    }

    fun removeAudioSegment(id: String) {
        recordUndoSnapshot()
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
        recordUndoSnapshot()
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
        recordUndoSnapshot()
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
        recordUndoSnapshot()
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
        recordUndoSnapshot()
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
        redoStack.clear()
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
                canRedo = false,
                startError = null,
                endError = null
            )
        }
        _playheadMs.value = 0L
    }

    fun clearExtraClips() {
        recordUndoSnapshot()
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
        private const val MAX_UNDO_STEPS = 30
    }
}
