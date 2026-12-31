package com.cutit.videocutter.ui.export

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.cutit.videocutter.data.media.MediaStoreOutputHelper
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.MediaAnalysis
import com.cutit.videocutter.domain.model.MediaOverlayItem
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.MergeTransition
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoAdjustments
import com.cutit.videocutter.domain.model.VideoMetadata
import com.cutit.videocutter.domain.model.computeTargetVideoBitrateBps
import com.cutit.videocutter.domain.model.isCopyCompatibleWith
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.media.engine.VideoEngine
import com.cutit.videocutter.processing.ExportWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class ExportPreset(val label: String) {
    ORIGINAL("Original"),
    WHATSAPP_16MB("WhatsApp 16 MB"),
    WHATSAPP_480P("WhatsApp 480p"),
    SOCIAL_720P("Social 720p"),
    YOUTUBE_1080P("YouTube 1080p"),
    AUDIO_MP3("Audio MP3"),
    GIF("GIF")
}

data class ExportUiState(
    val isInspecting: Boolean = false,
    val isExporting: Boolean = false,
    val analysis: MediaAnalysis? = null,
    val keyframesMs: List<Long> = emptyList(),
    val selectedMode: ExportMode = ExportMode.FAST_STREAM_COPY,
    val selectedContainer: OutputContainer? = null,
    val selectedStreamIndexes: Set<Int> = emptySet(),
    val rotationDegrees: Int = 0,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val fadeInSeconds: Float = 0f,
    val fadeOutSeconds: Float = 0f,
    val volumeBoostRatio: Float = 1.0f,
    val normalizeAudio: Boolean = false,
    val targetSizeMb: Int? = null,
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackAlbum: String = "",
    val progress: Float = 0f,
    val status: String? = null,
    val error: String? = null,
    val history: List<ExportHistoryItem> = emptyList(),
    val lastCompletedItem: ExportHistoryItem? = null
) {
    val hasAvailableAudio: Boolean
        get() = analysis?.streams.orEmpty().any { it.type == MediaStreamType.AUDIO }

    val isAudioMuted: Boolean
        get() = hasAvailableAudio && analysis?.streams.orEmpty()
            .none { it.type == MediaStreamType.AUDIO && it.index in selectedStreamIndexes }

    val isAudioOnlySelected: Boolean
        get() = selectedContainer?.isAudioOnly == true

    val isGifSelected: Boolean
        get() = selectedContainer?.isAnimatedImage == true

    /** Re-encoding is strictly opt-in (Precision mode, GIF, target size, loudness normalize, or downscaling). */
    val requiresReencode: Boolean
        get() = selectedMode == ExportMode.PRECISION ||
            isGifSelected ||
            normalizeAudio ||
            (!isAudioOnlySelected && (resolutionPreset != ResolutionPreset.ORIGINAL || targetSizeMb != null))

    fun compatibleContainers(): List<OutputContainer> {
        val allStreams = analysis?.streams.orEmpty()
        val selected = allStreams.filter { it.index in selectedStreamIndexes }
        val hasVideo = selected.any { it.isVideoTrack }
        val hasAudio = selected.any { it.type == MediaStreamType.AUDIO }
        val hasSubtitleOrOther = selected.any { it.type != MediaStreamType.VIDEO && it.type != MediaStreamType.AUDIO }
        val reencoding = selectedMode == ExportMode.PRECISION || resolutionPreset != ResolutionPreset.ORIGINAL || targetSizeMb != null || normalizeAudio

        val containers = mutableListOf<OutputContainer>()
        if (hasVideo) {
            if (reencoding) {
                if (!hasSubtitleOrOther) {
                    containers.addAll(listOf(OutputContainer.MP4, OutputContainer.MKV, OutputContainer.MOV, OutputContainer.GIF))
                }
            } else {
                containers.addAll(
                    OutputContainer.entries
                        .filter { !it.isAudioOnly && !it.isAnimatedImage }
                        .filter { container -> selected.all { it.isCopyCompatibleWith(container) } }
                )
                if (!hasSubtitleOrOther && OutputContainer.GIF !in containers) {
                    containers.add(OutputContainer.GIF)
                }
            }
        }
        if (hasAudio) {
            val audioStreams = selected.filter { it.type == MediaStreamType.AUDIO }
            listOf(
                OutputContainer.MP3,
                OutputContainer.WAV,
                OutputContainer.M4A,
                OutputContainer.AAC,
                OutputContainer.OGG
            ).forEach { container ->
                if (reencoding || audioStreams.all { it.isCopyCompatibleWith(container) }) {
                    if (container !in containers) containers.add(container)
                }
            }
        }
        return containers
    }
}

class ExportViewModel(
    private val engine: VideoEngine,
    private val workManager: WorkManager,
    private val historyRepository: ExportHistoryRepository,
    private val appContext: Context? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(ExportUiState(history = historyRepository.items.value))
    val uiState: StateFlow<ExportUiState> = _uiState.asStateFlow()
    private var sourceUri: Uri? = null
    private var requestedDefaultMode: ExportMode? = null
    private var inspectJob: Job? = null
    private var keyframeJob: Job? = null
    private val workObserverJobs = mutableMapOf<UUID, Job>()
    private var activeWorkId: UUID? = null

    init {
        viewModelScope.launch {
            historyRepository.items.collect { items -> _uiState.update { it.copy(history = items) } }
        }
        historyRepository.items.value.filter { it.isActive }.forEach { item ->
            runCatching { UUID.fromString(item.workId) }.getOrNull()?.let(::observeWork)
        }
    }

    fun load(uri: Uri, defaultMode: ExportMode? = null) {
        if (defaultMode != null) requestedDefaultMode = defaultMode
        if (sourceUri == uri && _uiState.value.analysis != null) {
            if (defaultMode != null) selectMode(defaultMode)
            return
        }
        sourceUri = uri
        inspectJob?.cancel()
        keyframeJob?.cancel()
        activeWorkId = null
        _uiState.value = ExportUiState(isInspecting = true, history = historyRepository.items.value)
        inspectJob = viewModelScope.launch {
            try {
                val analysis = engine.inspect(uri)
                val selected = analysis.streams.filter { it.isVideoTrack || it.type == MediaStreamType.AUDIO }
                    .mapTo(mutableSetOf()) { it.index }
                val preliminary = ExportUiState(
                    analysis = analysis,
                    selectedStreamIndexes = selected,
                    selectedMode = defaultMode ?: ExportMode.FAST_STREAM_COPY
                )
                val isSourceAudioOnly = analysis.streams.none { it.isVideoTrack }
                val suggested = analysis.sourceContainer ?: suggestContainer(analysis.containerNames)
                val containers = preliminary.compatibleContainers()
                val chosen = suggested?.takeIf { it in containers }
                    ?: if (isSourceAudioOnly) {
                        containers.firstOrNull { it.isAudioOnly } ?: containers.firstOrNull()
                    } else {
                        containers.firstOrNull { !it.isAudioOnly && !it.isAnimatedImage } ?: containers.firstOrNull()
                    }
                val isAudioChosen = chosen?.isAudioOnly == true || isSourceAudioOnly
                val finalSelected = if (isAudioChosen) {
                    analysis.streams.filter { it.type == MediaStreamType.AUDIO }.mapTo(mutableSetOf()) { it.index }
                } else {
                    selected
                }
                _uiState.value = preliminary.copy(
                    selectedContainer = chosen,
                    selectedStreamIndexes = finalSelected,
                    history = historyRepository.items.value
                )
                historyRepository.items.value.firstOrNull { it.inputUri == uri.toString() && it.isActive }
                    ?.let { item ->
                        val restoredId = runCatching { UUID.fromString(item.workId) }.getOrNull()
                        if (restoredId != null) {
                            activeWorkId = restoredId
                            observeWork(restoredId)
                        }
                    }
                keyframeJob = viewModelScope.launch {
                    val keyframes = engine.probeKeyframes(uri)
                    if (sourceUri == uri && keyframes.isNotEmpty()) {
                        _uiState.update { it.copy(keyframesMs = keyframes) }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = ExportUiState(
                    error = inspectionErrorMessage(error),
                    history = historyRepository.items.value
                )
            }
        }
    }

    fun retryInspection() {
        sourceUri?.let { load(it, requestedDefaultMode) }
    }

    private fun inspectionErrorMessage(error: Exception): String {
        val details = error.message.orEmpty().lowercase()
        return when {
            "moov atom not found" in details || "invalid data found" in details ->
                "This video may be incomplete or damaged. Try selecting another copy."
            "permission" in details || "access denied" in details ->
                "CutIt can’t access this video. Select it again."
            else -> "Couldn’t read this video. Select it again or try another file."
        }
    }

    fun applyPreset(preset: ExportPreset) {
        val current = _uiState.value
        val allStreams = current.analysis?.streams.orEmpty()
        when (preset) {
            ExportPreset.ORIGINAL -> {
                _uiState.update { it.copy(targetSizeMb = null, normalizeAudio = false) }
                setResolutionPreset(ResolutionPreset.ORIGINAL)
                selectMode(ExportMode.FAST_STREAM_COPY)
                val videoStreams = allStreams.filter { it.isVideoTrack || it.type == MediaStreamType.AUDIO }.mapTo(mutableSetOf()) { it.index }
                _uiState.update { st ->
                    val compatible = st.copy(selectedStreamIndexes = videoStreams).compatibleContainers()
                    val preferred = st.analysis?.sourceContainer?.takeIf { it in compatible && !it.isAnimatedImage }
                        ?: compatible.firstOrNull { !it.isAudioOnly && !it.isAnimatedImage }
                        ?: compatible.firstOrNull()
                    st.copy(selectedStreamIndexes = videoStreams, selectedContainer = preferred)
                }
            }
            ExportPreset.WHATSAPP_16MB -> {
                selectMode(ExportMode.PRECISION)
                setResolutionPreset(ResolutionPreset.P720)
                setTargetSizeMb(16)
                if (OutputContainer.MP4 in _uiState.value.compatibleContainers()) selectContainer(OutputContainer.MP4)
            }
            ExportPreset.WHATSAPP_480P -> {
                setTargetSizeMb(null)
                selectMode(ExportMode.PRECISION)
                setResolutionPreset(ResolutionPreset.P480)
                if (OutputContainer.MP4 in _uiState.value.compatibleContainers()) selectContainer(OutputContainer.MP4)
            }
            ExportPreset.SOCIAL_720P -> {
                setTargetSizeMb(null)
                selectMode(ExportMode.PRECISION)
                setResolutionPreset(ResolutionPreset.P720)
                if (OutputContainer.MP4 in _uiState.value.compatibleContainers()) selectContainer(OutputContainer.MP4)
            }
            ExportPreset.YOUTUBE_1080P -> {
                setTargetSizeMb(null)
                selectMode(ExportMode.PRECISION)
                setResolutionPreset(ResolutionPreset.P1080)
                _uiState.update { it.copy(normalizeAudio = true) }
                if (OutputContainer.MP4 in _uiState.value.compatibleContainers()) selectContainer(OutputContainer.MP4)
            }
            ExportPreset.AUDIO_MP3 -> {
                setTargetSizeMb(null)
                selectMode(ExportMode.PRECISION)
                if (OutputContainer.MP3 in _uiState.value.compatibleContainers()) selectContainer(OutputContainer.MP3)
            }
            ExportPreset.GIF -> {
                setTargetSizeMb(null)
                selectMode(ExportMode.PRECISION)
                if (OutputContainer.GIF in _uiState.value.compatibleContainers()) selectContainer(OutputContainer.GIF)
            }
        }
    }

    fun toggleStream(stream: MediaStream) {
        _uiState.update { current ->
            if (current.requiresReencode && stream.type != MediaStreamType.VIDEO && stream.type != MediaStreamType.AUDIO) {
                return@update current
            }
            val isAddingVideo = stream.isVideoTrack &&
                stream.index !in current.selectedStreamIndexes
            val selected = current.selectedStreamIndexes.toMutableSet().apply {
                if (stream.index in this) remove(stream.index) else add(stream.index)
            }
            val changed = current.copy(selectedStreamIndexes = selected)
            val compatible = changed.compatibleContainers()
            val selectedContainer = when {
                isAddingVideo && current.selectedContainer?.isAudioOnly == true ->
                    compatible.firstOrNull { !it.isAudioOnly && !it.isAnimatedImage }
                changed.selectedContainer in compatible -> changed.selectedContainer
                selected.any { index -> current.analysis?.streams.orEmpty().any { it.index == index && it.isVideoTrack } } ->
                    compatible.firstOrNull { !it.isAudioOnly && !it.isAnimatedImage } ?: compatible.firstOrNull()
                else -> compatible.firstOrNull()
            }
            changed.copy(selectedContainer = selectedContainer)
        }
    }

    fun toggleMuteAudio() {
        _uiState.update { current ->
            val audioIndexes = current.analysis?.streams.orEmpty()
                .filter { it.type == MediaStreamType.AUDIO }
                .map { it.index }
                .toSet()
            if (audioIndexes.isEmpty()) return@update current
            val currentlyMuted = audioIndexes.none { it in current.selectedStreamIndexes }
            val updated = current.selectedStreamIndexes.toMutableSet().apply {
                if (currentlyMuted) addAll(audioIndexes) else removeAll(audioIndexes)
            }
            val changed = current.copy(selectedStreamIndexes = updated)
            val compatible = changed.compatibleContainers()
            if (changed.selectedContainer in compatible) changed
            else changed.copy(selectedContainer = compatible.firstOrNull())
        }
    }

    fun selectMode(mode: ExportMode) {
        _uiState.update { current ->
            val selected = if (mode == ExportMode.PRECISION) {
                current.analysis?.streams.orEmpty()
                    .filter { it.index in current.selectedStreamIndexes && (it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO) }
                    .mapTo(mutableSetOf()) { it.index }
            } else {
                current.selectedStreamIndexes
            }
            val resolution = if (mode == ExportMode.FAST_STREAM_COPY) ResolutionPreset.ORIGINAL else current.resolutionPreset
            val changed = current.copy(selectedMode = mode, selectedStreamIndexes = selected, resolutionPreset = resolution)
            val compatible = changed.compatibleContainers()
            if (changed.selectedContainer in compatible && !(mode == ExportMode.FAST_STREAM_COPY && changed.selectedContainer?.isAnimatedImage == true)) changed
            else changed.copy(selectedContainer = compatible.firstOrNull { !it.isAudioOnly && !it.isAnimatedImage } ?: compatible.firstOrNull())
        }
    }

    fun selectContainer(container: OutputContainer) {
        _uiState.update { current ->
            if (container !in current.compatibleContainers()) return@update current
            val allStreams = current.analysis?.streams.orEmpty()
            val updatedStreams = if (container.isAudioOnly) {
                val selectedAudio = allStreams.filter { it.type == MediaStreamType.AUDIO && it.index in current.selectedStreamIndexes }
                    .map { it.index }.toSet()
                selectedAudio.ifEmpty { allStreams.filter { it.type == MediaStreamType.AUDIO }.map { it.index }.toSet() }
            } else if (container.isAnimatedImage) {
                allStreams.filter { it.isVideoTrack }.take(1).map { it.index }.toSet()
            } else {
                val hasVideo = allStreams.any { it.isVideoTrack && it.index in current.selectedStreamIndexes }
                if (hasVideo) current.selectedStreamIndexes
                else current.selectedStreamIndexes + allStreams.filter { it.isVideoTrack }.take(1).map { it.index }
            }
            val nextMode = if (container.isAnimatedImage) ExportMode.PRECISION else current.selectedMode
            current.copy(selectedContainer = container, selectedStreamIndexes = updatedStreams, selectedMode = nextMode)
        }
    }

    fun setRotation(degrees: Int) {
        _uiState.update { it.copy(rotationDegrees = degrees.mod(360)) }
    }

    fun setResolutionPreset(preset: ResolutionPreset) {
        _uiState.update { current ->
            val mode = if (preset != ResolutionPreset.ORIGINAL || current.isGifSelected) ExportMode.PRECISION else ExportMode.FAST_STREAM_COPY
            val selected = if (mode == ExportMode.PRECISION) {
                current.analysis?.streams.orEmpty()
                    .filter { it.index in current.selectedStreamIndexes && (it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO) }
                    .mapTo(mutableSetOf()) { it.index }
            } else current.selectedStreamIndexes
            val changed = current.copy(selectedMode = mode, resolutionPreset = preset, selectedStreamIndexes = selected)
            val compatible = changed.compatibleContainers()
            if (changed.selectedContainer in compatible) changed
            else changed.copy(selectedContainer = compatible.firstOrNull { !it.isAudioOnly } ?: compatible.firstOrNull())
        }
    }

    fun suggestOutputFilename(
        sourceDisplayName: String?,
        selection: TrimSelection?,
        trimMode: TrimMode,
        container: OutputContainer
    ): String {
        val base = sourceDisplayName
            ?.substringBeforeLast('.')
            ?.replace(Regex("[^A-Za-z0-9._-]+"), "_")
            ?.trim('_')
            ?.take(36)
            ?.takeIf(String::isNotBlank)
            ?: "CutIt"
        val suffix = when {
            container.isAnimatedImage -> "clip"
            container.isAudioOnly -> "audio"
            trimMode == TrimMode.REMOVE_SELECTION -> "cutout"
            selection != null -> "${Timecode.formatForFilename(selection.startMs)}-${Timecode.formatForFilename(selection.endMs)}"
            else -> "trim"
        }
        return "${base}_${suffix}.${container.extension}"
    }

    fun estimateOutputBytes(metadata: VideoMetadata?, exportDurationMs: Long): Long? {
        if (exportDurationMs <= 0L) return null
        val state = _uiState.value
        val seconds = exportDurationMs / 1_000.0
        if (state.isAudioOnlySelected) {
            return (seconds * 24_000.0).toLong().coerceAtLeast(16_384L)
        }
        if (state.isGifSelected) {
            return (seconds * 160_000.0).toLong().coerceAtLeast(32_768L)
        }
        val targetMb = state.targetSizeMb
        if (targetMb != null && targetMb > 0) {
            val videoBps = computeTargetVideoBitrateBps(
                targetSizeMb = targetMb,
                durationMs = exportDurationMs,
                audioBitrateBps = if (state.isAudioMuted) 0L else 192_000L
            )
            val totalBps = videoBps + if (state.isAudioMuted) 0L else 192_000L
            return ((totalBps / 8.0) * seconds / 0.92).toLong().coerceAtLeast(32_768L)
        }
        val estimatedBps: Double = if (state.requiresReencode && state.resolutionPreset != ResolutionPreset.ORIGINAL) {
            parseBitrateBps(state.resolutionPreset.targetBitrate).toDouble()
        } else {
            (metadata?.bitrateBitsPerSecond?.takeIf { it > 0L }
                ?: if (metadata?.fileSizeBytes != null && metadata.durationMs > 0L) {
                    (metadata.fileSizeBytes * 8_000L / metadata.durationMs)
                } else {
                    null
                })?.toDouble() ?: return null
        }
        val muteFactor = if (state.isAudioMuted) 0.92 else 1.0
        return ((estimatedBps / 8.0) * seconds * muteFactor).toLong().coerceAtLeast(32_768L)
    }

    private fun parseBitrateBps(spec: String): Long = when {
        spec.endsWith("M", ignoreCase = true) -> (spec.dropLast(1).toDoubleOrNull() ?: 4.0).times(1_000_000.0).toLong()
        spec.endsWith("k", ignoreCase = true) -> (spec.dropLast(1).toDoubleOrNull() ?: 1500.0).times(1_000.0).toLong()
        else -> spec.toLongOrNull() ?: 4_000_000L
    }

    fun setFadeInSeconds(seconds: Float) {
        _uiState.update { it.copy(fadeInSeconds = seconds) }
    }

    fun setFadeOutSeconds(seconds: Float) {
        _uiState.update { it.copy(fadeOutSeconds = seconds) }
    }

    fun setVolumeBoostRatio(ratio: Float) {
        _uiState.update { it.copy(volumeBoostRatio = ratio.coerceIn(0f, 2f)) }
    }

    fun toggleNormalizeAudio() {
        _uiState.update { current ->
            val next = !current.normalizeAudio
            val mode = if (next || current.targetSizeMb != null || current.resolutionPreset != ResolutionPreset.ORIGINAL || current.isGifSelected) {
                ExportMode.PRECISION
            } else current.selectedMode
            current.copy(normalizeAudio = next, selectedMode = mode)
        }
    }

    fun setTargetSizeMb(sizeMb: Int?) {
        _uiState.update { current ->
            val sanitized = sizeMb?.coerceIn(2, 2_000)
            val mode = if (sanitized != null) ExportMode.PRECISION else current.selectedMode
            current.copy(targetSizeMb = sanitized, selectedMode = mode)
        }
    }

    fun setTrackTitle(value: String) {
        _uiState.update { it.copy(trackTitle = value) }
    }

    fun setTrackArtist(value: String) {
        _uiState.update { it.copy(trackArtist = value) }
    }

    fun setTrackAlbum(value: String) {
        _uiState.update { it.copy(trackAlbum = value) }
    }

    fun prefillTrackMetadata(title: String?, artist: String?) {
        _uiState.update { current ->
            current.copy(
                trackTitle = current.trackTitle.ifBlank { title.orEmpty() },
                trackArtist = current.trackArtist.ifBlank { artist.orEmpty() }
            )
        }
    }

    fun startExport(
        selection: TrimSelection,
        outputUri: Uri,
        trimMode: TrimMode,
        exportDurationMs: Long,
        outputDisplayName: String? = null,
        cuts: List<TrimSelection> = emptyList(),
        cropRect: CropRect? = null,
        canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
        adjustments: VideoAdjustments = VideoAdjustments(),
        playbackSpeed: Float = 1.0f,
        isReversed: Boolean = false,
        externalAudio: ExternalAudioTrack? = null,
        extraInputUris: List<String> = emptyList(),
        audioSegments: List<AudioTimelineSegment> = emptyList(),
        extraClips: List<ExtraClipItem> = emptyList(),
        originalAudioVolumeRatio: Float = 1f,
        mergeTransition: MergeTransition = MergeTransition.NONE,
        transitionDurationMs: Long = 500L,
        overlays: List<MediaOverlayItem> = emptyList()
    ) {
        val current = _uiState.value
        val input = sourceUri ?: return
        val container = current.selectedContainer ?: return
        if (current.isExporting || current.selectedStreamIndexes.isEmpty()) return
        val streams = current.analysis?.streams.orEmpty()
        val hasValidPrimaryStream = if (container.isAudioOnly) {
            current.selectedStreamIndexes.any { idx -> streams.any { it.index == idx && it.type == MediaStreamType.AUDIO } }
        } else {
            current.selectedStreamIndexes.any { idx -> streams.any { it.index == idx && it.isVideoTrack } }
        }
        if (!hasValidPrimaryStream) return

        val validOverlays = if (container.isAudioOnly) emptyList() else overlays.filter { it.isValid }

        // Multi-segment trims/cuts can use lossless stream copy when no filter/re-encode edits are active.
        val hasAudioFilter = current.fadeInSeconds > 0f || current.fadeOutSeconds > 0f ||
            kotlin.math.abs(current.volumeBoostRatio - 1f) > 0.01f ||
            current.normalizeAudio
        val requiresFeatureReencode = container.isAnimatedImage ||
            extraInputUris.isNotEmpty() ||
            extraClips.any { clip ->
                clip.sourceStartMs > 0L || clip.effectiveSourceEndMs < clip.durationMs ||
                    clip.playbackSpeed != 1f || clip.cropRect?.isDefault == false
            } ||
            (extraClips.isNotEmpty() && mergeTransition == MergeTransition.CROSSFADE) ||
            audioSegments.isNotEmpty() ||
            externalAudio != null ||
            validOverlays.isNotEmpty() ||
            cropRect?.isDefault == false ||
            canvasAspectRatio != CanvasAspectRatio.ORIGINAL ||
            !adjustments.isDefault ||
            playbackSpeed != 1f ||
            isReversed ||
            hasAudioFilter ||
            (!container.isAudioOnly && current.targetSizeMb != null) ||
            current.resolutionPreset != ResolutionPreset.ORIGINAL

        val effectiveMode = if (requiresFeatureReencode) ExportMode.PRECISION else current.selectedMode
        val requestStreamIndexes = if (requiresFeatureReencode) {
            current.selectedStreamIndexes.filter { id ->
                streams.any { it.index == id && (it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO) }
            }.toSet()
        } else current.selectedStreamIndexes
        if (requestStreamIndexes.isEmpty()) return
        if (requestStreamIndexes != current.selectedStreamIndexes || effectiveMode != current.selectedMode) {
            _uiState.update {
                it.copy(selectedStreamIndexes = requestStreamIndexes, selectedMode = effectiveMode)
            }
        }

        val metadataOverrides = buildMap {
            current.trackTitle.trim().takeIf { it.isNotEmpty() }?.let { put("title", it) }
            current.trackArtist.trim().takeIf { it.isNotEmpty() }?.let { put("artist", it) }
            current.trackAlbum.trim().takeIf { it.isNotEmpty() }?.let { put("album", it) }
        }

        val request = ExportRequest(
            inputUri = input.toString(),
            outputUri = outputUri.toString(),
            selection = selection,
            outputContainer = container,
            mode = effectiveMode,
            selectedStreamIndexes = requestStreamIndexes,
            trimMode = trimMode,
            cuts = cuts,
            rotationDegrees = current.rotationDegrees,
            resolutionPreset = current.resolutionPreset,
            outputDisplayName = outputDisplayName,
            fadeInSeconds = current.fadeInSeconds,
            fadeOutSeconds = current.fadeOutSeconds,
            volumeBoostRatio = current.volumeBoostRatio,
            cropRect = cropRect,
            canvasAspectRatio = canvasAspectRatio,
            adjustments = adjustments,
            playbackSpeed = playbackSpeed,
            isReversed = isReversed,
            externalAudio = externalAudio,
            extraInputUris = extraInputUris,
            audioSegments = audioSegments,
            extraClips = extraClips,
            originalAudioVolumeRatio = originalAudioVolumeRatio,
            normalizeAudio = current.normalizeAudio,
            targetSizeMb = if (container.isAudioOnly || container.isAnimatedImage) null else current.targetSizeMb,
            mergeTransition = mergeTransition,
            transitionDurationMs = transitionDurationMs,
            metadataOverrides = metadataOverrides,
            overlays = validOverlays
        )

        enqueueExportRequest(request, exportDurationMs)
    }

    fun retryExport(context: Context, item: ExportHistoryItem): Boolean {
        val path = item.requestJsonPath ?: return false
        val file = File(path)
        if (!file.isFile) return false
        val previousRequest = runCatching { ExportWorker.parseRequestJson(file.readText()) }.getOrNull() ?: return false
        val filename = previousRequest.outputDisplayName ?: item.displayName ?: "CutIt_retry.${previousRequest.outputContainer.extension}"
        val freshOutput = MediaStoreOutputHelper.createOutputUri(context, filename, previousRequest.outputContainer)
            ?: return false
        val updatedRequest = previousRequest.copy(outputUri = freshOutput.toString(), outputDisplayName = filename)
        val durationMs = item.durationMs.takeIf { it > 0L } ?: updatedRequest.exportDurationMs
        enqueueExportRequest(updatedRequest, durationMs)
        return true
    }

    private fun enqueueExportRequest(request: ExportRequest, exportDurationMs: Long) {
        val ctx = appContext
        val requestFile = ctx?.let { ExportWorker.writeRequestFile(it, request, exportDurationMs) }
        val inputData = if (requestFile != null) {
            ExportWorker.inputDataFromFile(requestFile, exportDurationMs)
        } else {
            ExportWorker.inputData(request, exportDurationMs)
        }

        val work = OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(inputData)
            .addTag(EXPORT_WORK_TAG)
            .build()
        activeWorkId = work.id
        historyRepository.upsert(
            ExportHistoryItem(
                workId = work.id.toString(),
                inputUri = request.inputUri,
                outputUri = request.outputUri,
                container = request.outputContainer,
                mode = request.mode,
                trimMode = request.trimMode,
                createdAtMs = System.currentTimeMillis(),
                status = ExportHistoryItem.STATUS_QUEUED,
                message = "Waiting to start",
                displayName = request.outputDisplayName,
                durationMs = exportDurationMs,
                requestJsonPath = requestFile?.absolutePath
            )
        )
        _uiState.update {
            it.copy(
                isExporting = true,
                progress = 0f,
                status = "Preparing ${request.mode.displayName} export…",
                error = null
            )
        }
        workManager.enqueueUniqueWork("cutit-export-${work.id}", ExistingWorkPolicy.KEEP, work)
        observeWork(work.id)
    }

    fun cancelExport() {
        activeWorkId?.let(workManager::cancelWorkById)
    }

    fun cancelHistoryExport(item: ExportHistoryItem) {
        if (!item.isActive) return
        runCatching { UUID.fromString(item.workId) }.getOrNull()?.let(workManager::cancelWorkById)
    }

    fun removeHistoryItem(workId: String) {
        historyRepository.remove(workId)
    }

    fun clearFinishedHistory() {
        historyRepository.clearFinished()
    }

    private fun observeWork(id: UUID) {
        if (workObserverJobs[id]?.isActive == true) return
        workObserverJobs[id] = viewModelScope.launch {
            val observerJob = coroutineContext[Job]
            try {
                workManager.getWorkInfoByIdFlow(id).transformWhile { info ->
                    emit(info)
                    info == null || !info.state.isFinished
                }.collect { info ->
                    if (info == null) {
                        historyRepository.items.value.firstOrNull { it.workId == id.toString() }?.let { item ->
                            if (item.isActive) historyRepository.upsert(
                                item.copy(
                                    status = ExportHistoryItem.STATUS_FAILED,
                                    message = "Export job is no longer available. Start again."
                                )
                            )
                        }
                        return@collect
                    }
                    val percent = info.progress.getInt(ExportWorker.KEY_PROGRESS, _uiState.value.progress.times(100).toInt())
                    if (id == activeWorkId) {
                        when (info.state) {
                            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> _uiState.update {
                                it.copy(
                                    isExporting = true,
                                    progress = percent / 100f,
                                    status = info.progress.getString(ExportWorker.KEY_STATUS) ?: "Export queued…"
                                )
                            }
                            WorkInfo.State.SUCCEEDED -> {
                                val completedItem = historyRepository.items.value.firstOrNull { it.workId == id.toString() }
                                _uiState.update {
                                    it.copy(
                                        isExporting = false,
                                        progress = 1f,
                                        status = "Export complete",
                                        error = null,
                                        lastCompletedItem = completedItem?.copy(status = ExportHistoryItem.STATUS_COMPLETE)
                                    )
                                }
                            }
                            WorkInfo.State.CANCELLED -> _uiState.update {
                                it.copy(isExporting = false, status = "Export cancelled")
                            }
                            WorkInfo.State.FAILED -> _uiState.update {
                                it.copy(
                                    isExporting = false,
                                    status = null,
                                    error = info.outputData.getString(ExportWorker.KEY_ERROR) ?: "Export failed"
                                )
                            }
                        }
                    }
                    if (info.state.isFinished) {
                        historyRepository.items.value.firstOrNull { it.workId == id.toString() }?.let { item ->
                            if (item.isActive) {
                                val (status, message, finalProgress) = when (info.state) {
                                    WorkInfo.State.SUCCEEDED -> Triple(ExportHistoryItem.STATUS_COMPLETE, "Export complete", 100)
                                    WorkInfo.State.CANCELLED -> Triple(ExportHistoryItem.STATUS_CANCELLED, "Export cancelled", 0)
                                    else -> Triple(ExportHistoryItem.STATUS_FAILED, info.outputData.getString(ExportWorker.KEY_ERROR) ?: "Export failed", 0)
                                }
                                historyRepository.upsert(item.copy(status = status, message = message, progress = finalProgress))
                            }
                        }
                    }
                }
            } finally {
                if (workObserverJobs[id] === observerJob) workObserverJobs.remove(id)
            }
        }
    }

    private fun suggestContainer(formatNames: List<String>): OutputContainer? {
        val names = formatNames.map(String::lowercase)
        return when {
            names.any { "mp3" in it } -> OutputContainer.MP3
            names.any { "wav" in it } -> OutputContainer.WAV
            names.any { "aac" in it } -> OutputContainer.AAC
            names.any { "ogg" in it } -> OutputContainer.OGG
            names.any { "webm" in it } -> OutputContainer.WEBM
            names.any { "matroska" in it } -> OutputContainer.MKV
            names.any { "quicktime" in it } -> OutputContainer.MOV
            names.any { "mp4" in it } -> OutputContainer.MP4
            else -> null
        }
    }
}

private val ExportMode.displayName: String
    get() = if (this == ExportMode.FAST_STREAM_COPY) "lossless stream-copy" else "precision"

private const val EXPORT_WORK_TAG = "cutit_export"

class ExportViewModelFactory(
    private val engine: VideoEngine,
    private val workManager: WorkManager,
    private val historyRepository: ExportHistoryRepository,
    private val appContext: Context? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ExportViewModel::class.java))
        return ExportViewModel(engine, workManager, historyRepository, appContext) as T
    }
}
