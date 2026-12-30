package com.cutit.videocutter.ui.export

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.MediaAnalysis
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoMetadata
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
import java.util.UUID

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
    val progress: Float = 0f,
    val status: String? = null,
    val error: String? = null,
    val history: List<ExportHistoryItem> = emptyList()
) {
    val hasAvailableAudio: Boolean
        get() = analysis?.streams.orEmpty().any { it.type == MediaStreamType.AUDIO }

    val isAudioMuted: Boolean
        get() = hasAvailableAudio && analysis?.streams.orEmpty()
            .none { it.type == MediaStreamType.AUDIO && it.index in selectedStreamIndexes }

    val isAudioOnlySelected: Boolean
        get() = selectedContainer?.isAudioOnly == true

    /** Re-encoding is strictly opt-in (Precision mode or downscaling to 1080p/720p/480p). */
    val requiresReencode: Boolean
        get() = selectedMode == ExportMode.PRECISION ||
            (!isAudioOnlySelected && resolutionPreset != ResolutionPreset.ORIGINAL)

    fun compatibleContainers(): List<OutputContainer> {
        val allStreams = analysis?.streams.orEmpty()
        val selected = allStreams.filter { it.index in selectedStreamIndexes }
        val hasVideo = selected.any { it.type == MediaStreamType.VIDEO }
        val hasAudio = selected.any { it.type == MediaStreamType.AUDIO }
        val hasSubtitleOrOther = selected.any { it.type != MediaStreamType.VIDEO && it.type != MediaStreamType.AUDIO }
        val reencoding = selectedMode == ExportMode.PRECISION || resolutionPreset != ResolutionPreset.ORIGINAL

        val containers = mutableListOf<OutputContainer>()
        if (hasVideo) {
            if (reencoding) {
                if (!hasSubtitleOrOther) {
                    containers.addAll(listOf(OutputContainer.MP4, OutputContainer.MKV, OutputContainer.MOV))
                }
            } else {
                containers.addAll(
                    OutputContainer.entries
                        .filter { !it.isAudioOnly }
                        .filter { container -> selected.all { it.isCopyCompatibleWith(container) } }
                )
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
    private val historyRepository: ExportHistoryRepository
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
                val selected = analysis.streams.filter { it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO }
                    .mapTo(mutableSetOf()) { it.index }
                val preliminary = ExportUiState(
                    analysis = analysis,
                    selectedStreamIndexes = selected,
                    selectedMode = defaultMode ?: ExportMode.FAST_STREAM_COPY
                )
                val isSourceAudioOnly = analysis.streams.none { it.type == MediaStreamType.VIDEO }
                val suggested = analysis.sourceContainer ?: suggestContainer(analysis.containerNames)
                val containers = preliminary.compatibleContainers()
                val chosen = suggested?.takeIf { it in containers }
                    ?: if (isSourceAudioOnly) {
                        containers.firstOrNull { it.isAudioOnly } ?: containers.firstOrNull()
                    } else {
                        containers.firstOrNull { !it.isAudioOnly } ?: containers.firstOrNull()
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
                // Probe keyframes asynchronously in the background without delaying UI readiness.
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

    fun toggleStream(stream: MediaStream) {
        _uiState.update { current ->
            if (current.requiresReencode && stream.type != MediaStreamType.VIDEO && stream.type != MediaStreamType.AUDIO) {
                return@update current
            }
            val isAddingVideo = stream.type == MediaStreamType.VIDEO &&
                stream.index !in current.selectedStreamIndexes
            val selected = current.selectedStreamIndexes.toMutableSet().apply {
                if (stream.index in this) remove(stream.index) else add(stream.index)
            }
            val changed = current.copy(selectedStreamIndexes = selected)
            val compatible = changed.compatibleContainers()
            val selectedContainer = when {
                isAddingVideo && current.selectedContainer?.isAudioOnly == true ->
                    compatible.firstOrNull { !it.isAudioOnly }
                changed.selectedContainer in compatible -> changed.selectedContainer
                selected.any { index -> current.analysis?.streams.orEmpty().any { it.index == index && it.type == MediaStreamType.VIDEO } } ->
                    compatible.firstOrNull { !it.isAudioOnly } ?: compatible.firstOrNull()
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
            if (changed.selectedContainer in compatible) changed
            else changed.copy(selectedContainer = compatible.firstOrNull { !it.isAudioOnly } ?: compatible.firstOrNull())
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
            } else {
                val hasVideo = allStreams.any { it.type == MediaStreamType.VIDEO && it.index in current.selectedStreamIndexes }
                if (hasVideo) current.selectedStreamIndexes
                else current.selectedStreamIndexes + allStreams.filter { it.type == MediaStreamType.VIDEO }.take(1).map { it.index }
            }
            current.copy(selectedContainer = container, selectedStreamIndexes = updatedStreams)
        }
    }

    fun setRotation(degrees: Int) {
        _uiState.update { it.copy(rotationDegrees = degrees.mod(360)) }
    }

    fun setResolutionPreset(preset: ResolutionPreset) {
        _uiState.update { current ->
            val mode = if (preset != ResolutionPreset.ORIGINAL) ExportMode.PRECISION else ExportMode.FAST_STREAM_COPY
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
        val sourceBps = metadata?.bitrateBitsPerSecond?.takeIf { it > 0L }
            ?: if (metadata?.fileSizeBytes != null && metadata.durationMs > 0L) {
                (metadata.fileSizeBytes * 8_000L / metadata.durationMs)
            } else {
                null
            } ?: return null

        val resolutionFactor = when (state.resolutionPreset) {
            ResolutionPreset.ORIGINAL -> 1.0
            ResolutionPreset.P1080 -> {
                val srcH = metadata?.displayHeight ?: 1080
                if (srcH > 1080) (1080.0 / srcH) * (1080.0 / srcH) else 1.0
            }
            ResolutionPreset.P720 -> {
                val srcH = metadata?.displayHeight ?: 720
                if (srcH > 720) (720.0 / srcH) * (720.0 / srcH) else 1.0
            }
            ResolutionPreset.P480 -> {
                val srcH = metadata?.displayHeight ?: 480
                if (srcH > 480) (480.0 / srcH) * (480.0 / srcH) else 1.0
            }
        }
        val muteFactor = if (state.isAudioMuted) 0.92 else 1.0
        return ((sourceBps / 8.0) * seconds * resolutionFactor * muteFactor).toLong().coerceAtLeast(32_768L)
    }

    fun setFadeInSeconds(seconds: Float) {
        _uiState.update { it.copy(fadeInSeconds = seconds) }
    }

    fun setFadeOutSeconds(seconds: Float) {
        _uiState.update { it.copy(fadeOutSeconds = seconds) }
    }

    fun setVolumeBoostRatio(ratio: Float) {
        _uiState.update { it.copy(volumeBoostRatio = ratio) }
    }

    fun startExport(
        selection: TrimSelection,
        outputUri: Uri,
        trimMode: TrimMode,
        exportDurationMs: Long,
        outputDisplayName: String? = null,
        cuts: List<TrimSelection> = emptyList(),
        cropRect: com.cutit.videocutter.domain.model.CropRect? = null,
        canvasAspectRatio: com.cutit.videocutter.domain.model.CanvasAspectRatio = com.cutit.videocutter.domain.model.CanvasAspectRatio.ORIGINAL,
        playbackSpeed: Float = 1.0f,
        isReversed: Boolean = false,
        externalAudio: com.cutit.videocutter.domain.model.ExternalAudioTrack? = null,
        extraInputUris: List<String> = emptyList(),
        audioSegments: List<com.cutit.videocutter.domain.model.AudioTimelineSegment> = emptyList(),
        extraClips: List<com.cutit.videocutter.domain.model.ExtraClipItem> = emptyList(),
        originalAudioVolumeRatio: Float = 1f
    ) {
        val current = _uiState.value
        val input = sourceUri ?: return
        val container = current.selectedContainer ?: return
        if (current.isExporting || current.selectedStreamIndexes.isEmpty()) return
        val streams = current.analysis?.streams.orEmpty()
        val hasValidPrimaryStream = if (container.isAudioOnly) {
            current.selectedStreamIndexes.any { idx -> streams.any { it.index == idx && it.type == MediaStreamType.AUDIO } }
        } else {
            current.selectedStreamIndexes.any { idx -> streams.any { it.index == idx && it.type == MediaStreamType.VIDEO } }
        }
        if (!hasValidPrimaryStream) return

        val requiresFeatureReencode = extraInputUris.isNotEmpty() || extraClips.any { clip ->
            clip.sourceStartMs > 0L || clip.effectiveSourceEndMs < clip.durationMs || clip.playbackSpeed != 1f || clip.cropRect?.isDefault == false
        } || audioSegments.isNotEmpty() || externalAudio != null || cropRect?.isDefault == false || playbackSpeed != 1f || isReversed || cuts.isNotEmpty() || trimMode != TrimMode.KEEP_SELECTION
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
            playbackSpeed = playbackSpeed,
            isReversed = isReversed,
            externalAudio = externalAudio,
            extraInputUris = extraInputUris,
            audioSegments = audioSegments,
            extraClips = extraClips,
            originalAudioVolumeRatio = originalAudioVolumeRatio
        )
        val work = OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(ExportWorker.inputData(request, exportDurationMs))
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
                displayName = outputDisplayName,
                durationMs = exportDurationMs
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
                        WorkInfo.State.SUCCEEDED -> _uiState.update {
                            it.copy(isExporting = false, progress = 1f, status = "Export complete", error = null)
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
    private val historyRepository: ExportHistoryRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ExportViewModel::class.java))
        return ExportViewModel(engine, workManager, historyRepository) as T
    }
}
