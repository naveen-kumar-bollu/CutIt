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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class VideoMetadataUiState(
    val isLoading: Boolean = false,
    val isLoadingThumbnails: Boolean = false,
    val metadata: VideoMetadata? = null,
    val thumbnails: List<VideoThumbnail> = emptyList(),
    val error: String? = null
)

class VideoMetadataViewModel(private val repository: VideoMetadataRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(VideoMetadataUiState())
    val uiState: StateFlow<VideoMetadataUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var rangeThumbnailJob: Job? = null
    private var loadedUri: Uri? = null
    private var loadedMetadata: VideoMetadata? = null

    fun load(uri: Uri) {
        loadJob?.cancel()
        rangeThumbnailJob?.cancel()
        loadedUri = uri
        loadedMetadata = null
        loadJob = viewModelScope.launch {
            _uiState.value = VideoMetadataUiState(isLoading = true)
            try {
                val metadata = repository.inspect(uri)
                loadedMetadata = metadata
                // HomeScreen requests frames for the actual visible selection/zoom window.
                _uiState.value = VideoMetadataUiState(metadata = metadata)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = VideoMetadataUiState(error = error.message ?: "Unable to inspect this video")
            }
        }
    }

    /** Debounced thumbnail extraction follows the zoomed timeline window. */
    fun loadThumbnailsForRange(uri: Uri, startMs: Long, endMs: Long) {
        val metadata = loadedMetadata ?: return
        if (loadedUri != uri || endMs <= startMs) return
        rangeThumbnailJob?.cancel()
        rangeThumbnailJob = viewModelScope.launch {
            delay(250L)
            _uiState.value = _uiState.value.copy(isLoadingThumbnails = true)
            try {
                val thumbnails = repository.loadThumbnails(uri, metadata, startMs, endMs, count = 10)
                if (loadedUri == uri) {
                    _uiState.value = _uiState.value.copy(thumbnails = thumbnails, isLoadingThumbnails = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (loadedUri == uri) _uiState.value = _uiState.value.copy(isLoadingThumbnails = false)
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
