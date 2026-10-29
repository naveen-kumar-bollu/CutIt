package com.cutit.videocutter.ui.export

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.cutit.videocutter.processing.ExportWorker
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.MediaAnalysis
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.isCopyCompatibleWith
import com.cutit.videocutter.media.engine.VideoEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ExportUiState(
    val isInspecting: Boolean = false,
    val isExporting: Boolean = false,
    val analysis: MediaAnalysis? = null,
    val selectedMode: ExportMode = ExportMode.FAST_STREAM_COPY,
    val selectedContainer: OutputContainer? = null,
    val selectedStreamIndexes: Set<Int> = emptySet(),
    val progress: Float = 0f,
    val status: String? = null,
    val error: String? = null,
    val history: List<ExportHistoryItem> = emptyList()
) {
    val compatibleContainers: List<OutputContainer>
        get() {
            val selected = analysis?.streams.orEmpty().filter { it.index in selectedStreamIndexes }
            if (selected.none { it.type == MediaStreamType.VIDEO }) return emptyList()
            if (selectedMode == ExportMode.PRECISION) {
                if (selected.any { it.type != MediaStreamType.VIDEO && it.type != MediaStreamType.AUDIO }) return emptyList()
                return listOf(OutputContainer.MP4, OutputContainer.MKV, OutputContainer.MOV)
            }
            return OutputContainer.entries.filter { container -> selected.all { it.isCopyCompatibleWith(container) } }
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
    private var inspectJob: Job? = null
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

    fun load(uri: Uri) {
        if (sourceUri == uri && _uiState.value.analysis != null) return
        sourceUri = uri
        inspectJob?.cancel()
        activeWorkId = null
        _uiState.value = ExportUiState(isInspecting = true, history = historyRepository.items.value)
        inspectJob = viewModelScope.launch {
            try {
                val analysis = engine.inspect(uri)
                val selected = analysis.streams.filter { it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO }
                    .mapTo(mutableSetOf()) { it.index }
                val preliminary = ExportUiState(analysis = analysis, selectedStreamIndexes = selected)
                val suggested = analysis.sourceContainer ?: suggestContainer(analysis.containerNames)
                val containers = preliminary.compatibleContainers
                _uiState.value = preliminary.copy(
                    selectedContainer = suggested.takeIf { it in containers },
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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = ExportUiState(error = error.message ?: "Could not inspect export streams", history = historyRepository.items.value)
            }
        }
    }

    fun toggleStream(stream: MediaStream) {
        _uiState.update { current ->
            if (current.selectedMode == ExportMode.PRECISION && stream.type != MediaStreamType.VIDEO && stream.type != MediaStreamType.AUDIO) return@update current
            val selected = current.selectedStreamIndexes.toMutableSet().apply {
                if (stream.index in this) remove(stream.index) else add(stream.index)
            }
            val changed = current.copy(selectedStreamIndexes = selected)
            if (changed.selectedContainer in changed.compatibleContainers) changed
            else changed.copy(selectedContainer = null)
        }
    }

    fun selectMode(mode: ExportMode) {
        _uiState.update { current ->
            val selected = if (mode == ExportMode.PRECISION) {
                current.analysis?.streams.orEmpty()
                    .filter { it.index in current.selectedStreamIndexes && (it.type == MediaStreamType.VIDEO || it.type == MediaStreamType.AUDIO) }
                    .mapTo(mutableSetOf()) { it.index }
            } else current.selectedStreamIndexes
            val changed = current.copy(selectedMode = mode, selectedStreamIndexes = selected)
            if (changed.selectedContainer in changed.compatibleContainers) changed
            else changed.copy(selectedContainer = null)
        }
    }

    fun selectContainer(container: OutputContainer) {
        _uiState.update { current ->
            if (container in current.compatibleContainers) current.copy(selectedContainer = container) else current
        }
    }

    fun startExport(selection: TrimSelection, outputUri: Uri) {
        val current = _uiState.value
        val input = sourceUri ?: return
        val container = current.selectedContainer ?: return
        if (current.isExporting || current.selectedStreamIndexes.isEmpty()) return
        if (current.selectedStreamIndexes.none { index -> current.analysis?.streams?.any { it.index == index && it.type == MediaStreamType.VIDEO } == true }) return
        val request = ExportRequest(
            input.toString(), outputUri.toString(), selection, container,
            current.selectedMode, current.selectedStreamIndexes
        )
        val work = OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(ExportWorker.inputData(request))
            .addTag(EXPORT_WORK_TAG)
            .build()
        activeWorkId = work.id
        historyRepository.upsert(
            ExportHistoryItem(
                workId = work.id.toString(), inputUri = request.inputUri, outputUri = request.outputUri,
                container = request.outputContainer, mode = request.mode, createdAtMs = System.currentTimeMillis(),
                status = ExportHistoryItem.STATUS_QUEUED, message = "Waiting to start"
            )
        )
        _uiState.update {
            it.copy(isExporting = true, progress = 0f, status = "Preparing ${current.selectedMode.displayName.lowercase()} export…", error = null)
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

    private fun observeWork(id: UUID) {
        if (workObserverJobs[id]?.isActive == true) return
        workObserverJobs[id] = viewModelScope.launch {
            workManager.getWorkInfoByIdFlow(id).collect { info ->
                if (info == null) {
                    historyRepository.items.value.firstOrNull { it.workId == id.toString() }?.let { item ->
                        if (item.isActive) historyRepository.upsert(
                            item.copy(
                                status = ExportHistoryItem.STATUS_FAILED,
                                message = "Export job is no longer available. Choose the source and start again."
                            )
                        )
                    }
                    return@collect
                }
                val percent = info.progress.getInt(ExportWorker.KEY_PROGRESS, _uiState.value.progress.times(100).toInt())
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> _uiState.update {
                        it.copy(isExporting = true, progress = percent / 100f, status = info.progress.getString(ExportWorker.KEY_STATUS) ?: "Export queued…")
                    }
                    WorkInfo.State.SUCCEEDED -> _uiState.update {
                        it.copy(isExporting = false, progress = 1f, status = "Export complete", error = null)
                    }
                    WorkInfo.State.CANCELLED -> _uiState.update {
                        it.copy(isExporting = false, status = "Export cancelled")
                    }
                    WorkInfo.State.FAILED -> _uiState.update {
                        it.copy(isExporting = false, status = null, error = info.outputData.getString(ExportWorker.KEY_ERROR) ?: "Export failed")
                    }
                }
                historyRepository.items.value.firstOrNull { it.workId == id.toString() }?.let { item ->
                    val (status, message, progress) = when (info.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Triple(ExportHistoryItem.STATUS_QUEUED, "Waiting to start", percent)
                        WorkInfo.State.RUNNING -> Triple(ExportHistoryItem.STATUS_RUNNING, info.progress.getString(ExportWorker.KEY_STATUS) ?: "Exporting", percent)
                        WorkInfo.State.SUCCEEDED -> Triple(ExportHistoryItem.STATUS_COMPLETE, "Export complete", 100)
                        WorkInfo.State.CANCELLED -> Triple(ExportHistoryItem.STATUS_CANCELLED, "Export cancelled", 0)
                        WorkInfo.State.FAILED -> Triple(ExportHistoryItem.STATUS_FAILED, info.outputData.getString(ExportWorker.KEY_ERROR) ?: "Export failed", 0)
                    }
                    historyRepository.upsert(item.copy(status = status, message = message, progress = progress))
                }
            }
        }
    }

    private fun suggestContainer(formatNames: List<String>): OutputContainer? {
        val names = formatNames.map(String::lowercase)
        return when {
            names.any { "webm" in it } -> OutputContainer.WEBM
            names.any { "matroska" in it } -> OutputContainer.MKV
            names.any { "quicktime" in it } -> OutputContainer.MOV
            names.any { "mp4" in it } -> OutputContainer.MP4
            else -> null
        }
    }
}

private val ExportMode.displayName: String
    get() = if (this == ExportMode.FAST_STREAM_COPY) "fast stream-copy" else "precision"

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
