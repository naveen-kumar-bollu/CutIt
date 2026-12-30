package com.cutit.videocutter.ui.editor

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cutit.videocutter.data.repository.VideoMetadataRepository
import com.cutit.videocutter.domain.model.VideoMetadata
import com.cutit.videocutter.media.metadata.VideoThumbnail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoMetadataUiState(
    val isLoading: Boolean = false,
    val isLoadingThumbnails: Boolean = false,
    val metadata: VideoMetadata? = null,
    val thumbnails: List<VideoThumbnail> = emptyList(),
    val audioAmplitudes: List<Float> = emptyList(),
    val error: String? = null
)

class VideoMetadataViewModel(private val repository: VideoMetadataRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(VideoMetadataUiState())
    val uiState: StateFlow<VideoMetadataUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var waveformJob: Job? = null
    private var rangeThumbnailJob: Job? = null
    private var loadedUri: Uri? = null
    private var loadedMetadata: VideoMetadata? = null
    private var lastLoadedRangeKey: Triple<Uri, Long, Long>? = null

    fun load(uri: Uri) {
        loadJob?.cancel()
        waveformJob?.cancel()
        rangeThumbnailJob?.cancel()
        loadedUri = uri
        loadedMetadata = null
        lastLoadedRangeKey = null
        loadJob = viewModelScope.launch {
            _uiState.value = VideoMetadataUiState(isLoading = true)
            try {
                val metadata = repository.inspect(uri)
                currentCoroutineContext().ensureActive()
                if (loadedUri != uri) return@launch
                loadedMetadata = metadata
                // Emit metadata immediately so video thumbnails and UI don't wait on FFmpeg waveform scanning.
                _uiState.value = VideoMetadataUiState(metadata = metadata)

                if (metadata.isAudioOnly) {
                    waveformJob = viewModelScope.launch {
                        val amplitudes = repository.loadAudioAmplitudes(uri, count = 120)
                        if (loadedUri == uri) {
                            _uiState.update { it.copy(audioAmplitudes = amplitudes) }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (loadedUri == uri) {
                    _uiState.value = VideoMetadataUiState(error = error.message ?: "Unable to inspect this video")
                }
            }
        }
    }

    /** Debounced and cached thumbnail extraction following the visible timeline window. */
    fun loadThumbnailsForRange(uri: Uri, startMs: Long, endMs: Long) {
        val metadata = loadedMetadata ?: return
        if (loadedUri != uri || metadata.isAudioOnly || endMs <= startMs) return
        val bucketStart = (startMs / 200L) * 200L
        val bucketEnd = ((endMs + 199L) / 200L) * 200L
        val cacheKey = Triple(uri, bucketStart, bucketEnd)
        if (cacheKey == lastLoadedRangeKey && _uiState.value.thumbnails.isNotEmpty()) return

        rangeThumbnailJob?.cancel()
        rangeThumbnailJob = viewModelScope.launch {
            delay(220L)
            _uiState.update { it.copy(isLoadingThumbnails = true) }
            try {
                val thumbnails = repository.loadThumbnails(uri, metadata, startMs, endMs, count = 10)
                if (loadedUri == uri) {
                    lastLoadedRangeKey = cacheKey
                    _uiState.update { it.copy(thumbnails = thumbnails, isLoadingThumbnails = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (loadedUri == uri) _uiState.update { it.copy(isLoadingThumbnails = false) }
            }
        }
    }
}

class VideoMetadataViewModelFactory(private val repository: VideoMetadataRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VideoMetadataViewModel::class.java))
        return VideoMetadataViewModel(repository) as T
    }
}
