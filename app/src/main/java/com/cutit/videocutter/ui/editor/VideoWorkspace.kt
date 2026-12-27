package com.cutit.videocutter.ui.editor

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.cutit.videocutter.R
import com.cutit.videocutter.data.media.MediaStoreOutputHelper
import com.cutit.videocutter.data.media.RingtoneHelper
import com.cutit.videocutter.data.media.RingtoneTarget
import com.cutit.videocutter.data.repository.VideoMetadataRepository
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoMetadata
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.media.metadata.VideoThumbnail
import com.cutit.videocutter.ui.components.ClipRangeControl
import com.cutit.videocutter.ui.editor.EditorUiState
import com.cutit.videocutter.ui.editor.EditorViewModel
import com.cutit.videocutter.ui.editor.TrimEditor
import com.cutit.videocutter.ui.editor.VideoMetadataUiState
import com.cutit.videocutter.ui.editor.VideoMetadataViewModel
import com.cutit.videocutter.ui.editor.VideoMetadataViewModelFactory
import com.cutit.videocutter.ui.export.ExportPanel
import com.cutit.videocutter.ui.export.ExportUiState
import com.cutit.videocutter.ui.export.ExportViewModel
import com.cutit.videocutter.ui.export.ExportViewModelFactory
import com.cutit.videocutter.ui.export.formatFileSize






import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.StateFlow

import com.cutit.videocutter.ui.export.*
import com.cutit.videocutter.ui.home.*


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun VideoWorkspace(
    videoUri: Uri,
    editorState: EditorUiState,
    metadataState: VideoMetadataUiState,
    metadataRepository: VideoMetadataRepository,
    editorViewModel: EditorViewModel,
    exportState: ExportUiState,
    exportViewModel: ExportViewModel,
    onQuickExport: (OutputContainer) -> Unit,
    onChooseOutput: (OutputContainer) -> Unit,
    directSaveByDefault: Boolean = true,
    onExitEditor: () -> Unit,
    onReplaceVideo: () -> Unit,
    onRemovePrimaryClip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var durationMs by remember(videoUri) { mutableLongStateOf(0L) }
    var isPlaying by remember(videoUri) { mutableStateOf(false) }
    var isExpandedPreview by rememberSaveable { mutableStateOf(false) }
    var isCroppingVisually by rememberSaveable { mutableStateOf(false) }
    var refreshPreviewAfterCrop by remember(videoUri) { mutableStateOf(false) }
    var resumePreviewAfterCrop by remember(videoUri) { mutableStateOf(false) }
    var showFineControls by rememberSaveable { mutableStateOf(false) }
    var selectedToolTab by rememberSaveable { mutableIntStateOf(-1) }
    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    val exportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val exportSheetScrollState = rememberScrollState()
    val exportSheetScope = androidx.compose.runtime.rememberCoroutineScope()
    val latestPrimaryDurationMs = rememberUpdatedState(metadataState.metadata?.durationMs ?: 0L)
    val latestExtraDurationMs = rememberUpdatedState(editorState.extraClips.sumOf { it.durationMs })

    val player = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                    isPlaying = isPlayingNow
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) {
                        val primaryDuration = latestPrimaryDurationMs.value
                        val extraDuration = latestExtraDurationMs.value
                        durationMs = if (primaryDuration > 0L && extraDuration > 0L) {
                            primaryDuration + extraDuration
                        } else {
                            duration.coerceAtLeast(0L)
                        }
                        editorViewModel.setDuration(durationMs)
                    }
                }

            })
        }
    }
    var previewTextureView by remember(player) { mutableStateOf<TextureView?>(null) }

    LaunchedEffect(player, isCroppingVisually, previewTextureView) {
        val preview = previewTextureView ?: return@LaunchedEffect
        if (isCroppingVisually) {
            preview.tag = null
        } else {
            preview.tag = player
            player.setVideoTextureView(preview)
        }
    }

    val bgmPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    val extraDurationTotalMs = editorState.extraClips.sumOf { it.durationMs }
    val primaryClipDurationMs = (metadataState.metadata?.durationMs?.takeIf { it > 0L }
        ?: (editorState.durationMs - extraDurationTotalMs).coerceAtLeast(0L))
        .takeIf { it > 0L } ?: durationMs.coerceAtLeast(1L)
    val timelineClipDurations = buildList {
        add(primaryClipDurationMs)
        editorState.extraClips.forEach { add(it.durationMs.coerceAtLeast(1L)) }
    }
    val timelineDurationMs = timelineClipDurations.sum().coerceAtLeast(1L)
    val thumbnailRepository = metadataRepository
    var mergedTimelineThumbnails by remember(videoUri) {
        mutableStateOf<List<VideoThumbnail>>(emptyList())
    }

    LaunchedEffect(
        videoUri,
        editorState.extraClips,
        metadataState.metadata,
        editorState.windowStartMs,
        editorState.effectiveWindowEndMs
    ) {
        if (editorState.extraClips.isEmpty()) {
            mergedTimelineThumbnails = emptyList()
            return@LaunchedEffect
        }
        val primaryMetadata = metadataState.metadata ?: return@LaunchedEffect
        val sources = buildList {
            add(Triple(videoUri, primaryMetadata.durationMs, primaryMetadata))
            editorState.extraClips.forEach { clip ->
                add(
                    Triple(
                        Uri.parse(clip.uri),
                        clip.durationMs,
                        VideoMetadata(
                            durationMs = clip.durationMs,
                            width = null,
                            height = null,
                            bitrateBitsPerSecond = null,
                            mimeType = null,
                            rotationDegrees = 0
                        )
                    )
                )
            }
        }.filter { it.second > 0L }
        val visibleStartMs = editorState.windowStartMs.coerceIn(0L, (timelineDurationMs - 1L).coerceAtLeast(0L))
        val visibleEndMs = editorState.effectiveWindowEndMs.coerceIn(visibleStartMs + 1L, timelineDurationMs)
        val visibleDurationMs = (visibleEndMs - visibleStartMs).coerceAtLeast(1L)

        mergedTimelineThumbnails = emptyList()
        val result = withContext(Dispatchers.IO) {
            buildList {
                var sourceOffsetMs = 0L
                sources.forEach { (uri, sourceDurationMs, sourceMetadata) ->
                    val sourceEndMs = sourceOffsetMs + sourceDurationMs
                    val overlapStartMs = maxOf(visibleStartMs, sourceOffsetMs)
                    val overlapEndMs = minOf(visibleEndMs, sourceEndMs)
                    if (overlapEndMs > overlapStartMs) {
                        val localStartMs = overlapStartMs - sourceOffsetMs
                        val localEndMs = overlapEndMs - sourceOffsetMs
                        val count = ((10.0 * (overlapEndMs - overlapStartMs) / visibleDurationMs).roundToLong())
                            .toInt().coerceAtLeast(1)
                        val clipThumbnails = try {
                            thumbnailRepository.loadThumbnails(
                                uri = uri,
                                metadata = sourceMetadata,
                                startMs = localStartMs,
                                endMs = localEndMs,
                                count = count
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList()
                        }
                        clipThumbnails.forEach { thumbnail ->
                            add(thumbnail.copy(positionMs = sourceOffsetMs + thumbnail.positionMs))
                        }
                    }
                    sourceOffsetMs = sourceEndMs
                }
            }.sortedBy { it.positionMs }
        }
        mergedTimelineThumbnails = result
    }
    val timelineThumbnails = if (editorState.extraClips.isEmpty()) {
        metadataState.thumbnails
    } else {
        mergedTimelineThumbnails
    }

    fun timelinePositionMs(): Long {
        val itemIndex = player.currentMediaItemIndex.coerceIn(0, timelineClipDurations.lastIndex)
        val offsetMs = timelineClipDurations.take(itemIndex).sum()
        return (offsetMs + player.currentPosition.coerceAtLeast(0L)).coerceIn(0L, timelineDurationMs)
    }

    val keptSegments = remember(editorState.effectiveKeepRange, editorState.cuts) {
        editorState.keptSegments
    }

    fun externalAudioSourcePosition(track: ExternalAudioTrack, videoPositionMs: Long): Long? {
        var outputPositionMs = 0L
        var found = false
        for (segment in keptSegments) {
            if (videoPositionMs < segment.startMs) break
            if (videoPositionMs < segment.endMs) {
                outputPositionMs += videoPositionMs - segment.startMs
                found = true
                break
            }
            outputPositionMs += segment.durationMs
        }
        if (!found) return null
        val sourceEndMs = track.endMs.takeIf { it > track.startMs } ?: track.durationMs
        val selectedAudioDurationMs = (sourceEndMs - track.startMs).coerceAtLeast(0L)
        val elapsedMs = (outputPositionMs / editorState.exportPlaybackSpeed.coerceAtLeast(0.25f)).toLong()
        if (elapsedMs >= selectedAudioDurationMs) return null
        return track.startMs + elapsedMs
    }

    fun syncExternalAudioAt(videoPositionMs: Long, startPlayback: Boolean = player.playWhenReady) {
        val track = editorState.externalAudio
        val audioPositionMs = track?.let { externalAudioSourcePosition(it, videoPositionMs) }
        if (track == null || audioPositionMs == null) {
            bgmPlayer.pause()
            return
        }
        bgmPlayer.seekTo(audioPositionMs)
        if (startPlayback) bgmPlayer.play() else bgmPlayer.pause()
    }

    fun seekTimelineTo(targetMs: Long, exact: Boolean = false) {
        val target = targetMs.coerceIn(0L, (timelineDurationMs - 1L).coerceAtLeast(0L))
        var remainingMs = target
        var targetIndex = timelineClipDurations.lastIndex
        for (index in timelineClipDurations.indices) {
            val clipDuration = timelineClipDurations[index].coerceAtLeast(1L)
            if (remainingMs < clipDuration || index == timelineClipDurations.lastIndex) {
                targetIndex = index
                break
            }
            remainingMs -= clipDuration
        }
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        if (player.mediaItemCount > 1) {
            player.seekTo(targetIndex, remainingMs)
        } else {
            player.seekTo(target)
        }
        editorViewModel.setPlayhead(target)
    }

    LaunchedEffect(player, isCroppingVisually, previewTextureView, refreshPreviewAfterCrop) {
        if (isCroppingVisually || !refreshPreviewAfterCrop || previewTextureView == null) return@LaunchedEffect
        // The attachment effect above runs first. Waiting a frame lets the editor surface
        // replace the crop dialog's TextureView before seeking to refresh the shown frame.
        withFrameNanos { }
        seekTimelineTo(editorViewModel.playheadMs.value, exact = true)
        if (resumePreviewAfterCrop) player.play()
        resumePreviewAfterCrop = false
        refreshPreviewAfterCrop = false
    }

    LaunchedEffect(player, keptSegments, editorState.isLooping) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_ENDED || !editorState.isLooping) return
                val restart = keptSegments.firstOrNull()?.startMs ?: return
                seekTimelineTo(restart, exact = true)
                syncExternalAudioAt(restart, startPlayback = true)
                player.play()
            }
        }
        player.addListener(listener)
        try {
            awaitCancellation()
        } finally {
            player.removeListener(listener)
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(player, bgmPlayer, lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                player.pause()
                bgmPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
            bgmPlayer.release()
        }
    }

    // Use ExoPlayer's native playlist so it transitions from the primary clip into each added clip.
    LaunchedEffect(player, videoUri, editorState.extraClips) {
        runCatching {
            val resumePlayback = player.playWhenReady
            player.pause()
            val playlist = buildList {
                add(MediaItem.fromUri(videoUri))
                editorState.extraClips.forEach { clip -> add(MediaItem.fromUri(Uri.parse(clip.uri))) }
            }
            player.setMediaItems(playlist, 0, 0L)
            player.prepare()
            if (resumePlayback) player.play()
        }
    }

    // Synchronize background audio track safely
    LaunchedEffect(bgmPlayer, editorState.externalAudio) {
        runCatching {
            val extAudio = editorState.externalAudio
            if (extAudio != null && extAudio.uri.isNotBlank()) {
                bgmPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(extAudio.uri)))
                bgmPlayer.prepare()
            } else {
                bgmPlayer.stop()
                bgmPlayer.clearMediaItems()
            }
        }
    }

    // Volume & Audio Mode management between main player and bgm player
    LaunchedEffect(player, bgmPlayer, editorState.isMutedPreview, editorState.externalAudio) {
        val extAudio = editorState.externalAudio
        if (editorState.isMutedPreview) {
            player.volume = 0f
            bgmPlayer.volume = 0f
        } else if (extAudio != null && extAudio.uri.isNotBlank()) {
            bgmPlayer.volume = extAudio.volumeRatio
            if (extAudio.mode == com.cutit.videocutter.domain.model.ExternalAudioMode.REPLACE_ORIGINAL) {
                player.volume = 0f
            } else {
                player.volume = 1f
            }
        } else {
            player.volume = 1f
            bgmPlayer.volume = 0f
        }
    }

    // Synchronize speed settings
    LaunchedEffect(player, bgmPlayer, editorState.exportPlaybackSpeed, editorState.playbackSpeed) {
        val activeSpeed = if (editorState.exportPlaybackSpeed != 1.0f) editorState.exportPlaybackSpeed else editorState.playbackSpeed
        val params = PlaybackParameters(activeSpeed)
        player.playbackParameters = params
        bgmPlayer.playbackParameters = params
    }

    // Synchronize BGM playback state
    LaunchedEffect(isPlaying, editorState.externalAudio) {
        val extAudio = editorState.externalAudio
        if (extAudio != null && extAudio.uri.isNotBlank()) {
            if (isPlaying) {
                val currentPos = timelinePositionMs()
                val bgmPos = externalAudioSourcePosition(extAudio, currentPos)
                if (bgmPos != null) {
                    bgmPlayer.seekTo(bgmPos)
                    bgmPlayer.play()
                } else {
                    bgmPlayer.pause()
                }
            } else {
                bgmPlayer.pause()
            }
        } else {
            bgmPlayer.pause()
        }
    }

    LaunchedEffect(player, editorState.selection?.startMs, editorState.trimMode) {
        val range = editorState.selection ?: return@LaunchedEffect
        if (durationMs <= 0L) return@LaunchedEffect
        seekTimelineTo(range.startMs, exact = true)
    }

    LaunchedEffect(player, keptSegments, editorState.isLooping, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        if (keptSegments.isEmpty()) {
            player.pause()
            return@LaunchedEffect
        }
        while (true) {
            val position = timelinePositionMs()
            val segment = keptSegments.firstOrNull { position < it.endMs }
            when {
                segment == null -> {
                    if (editorState.isLooping) {
                        val restart = keptSegments.first().startMs
                        seekTimelineTo(restart, exact = true)
                        syncExternalAudioAt(restart)
                    } else {
                        player.pause()
                        val end = (keptSegments.last().endMs - 1L).coerceAtLeast(0L)
                        seekTimelineTo(end, exact = true)
                    }
                }
                position < segment.startMs -> {
                    seekTimelineTo(segment.startMs, exact = true)
                    syncExternalAudioAt(segment.startMs)
                }
                else -> {
                    editorViewModel.setPlayhead((position / 100L) * 100L)
                    editorState.externalAudio?.let { track ->
                        val audioPosition = externalAudioSourcePosition(track, position)
                        if (audioPosition == null) bgmPlayer.pause()
                        else if (!bgmPlayer.isPlaying) {
                            bgmPlayer.seekTo(audioPosition)
                            bgmPlayer.play()
                        }
                    }
                }
            }
            delay(50L)
        }
    }

    val selection = editorState.selection

    fun clampPlayheadForMode(targetMs: Long): Long {
        if (durationMs <= 0L) return 0L
        val range = editorState.selection
        return if (range != null && editorState.trimMode == TrimMode.KEEP_SELECTION) {
            targetMs.coerceIn(range.startMs, range.endMs)
        } else {
            targetMs.coerceIn(0L, durationMs)
        }
    }

    fun seekToPosition(targetMs: Long, exact: Boolean = false) {
        if (durationMs <= 0L) return
        val clamped = clampPlayheadForMode(targetMs)
        val playerTarget = clamped.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
        val wasPlayWhenReady = player.playWhenReady
        seekTimelineTo(playerTarget, exact)
        val extAudio = editorState.externalAudio
        if (extAudio != null && extAudio.uri.isNotBlank()) {
            val bgmTarget = externalAudioSourcePosition(extAudio, playerTarget)
            if (bgmTarget != null) bgmPlayer.seekTo(bgmTarget) else bgmPlayer.pause()
        }
        if (wasPlayWhenReady) {
            player.play()
            if (extAudio != null && extAudio.uri.isNotBlank() && externalAudioSourcePosition(extAudio, playerTarget) != null) bgmPlayer.play()
        } else {
            player.pause()
            bgmPlayer.pause()
        }
    }

    fun adjustStartBoundary(deltaMs: Long) {
        val range = selection ?: return
        val newStart = (range.startMs + deltaMs).coerceIn(0L, (range.endMs - 1L).coerceAtLeast(0L))
        if (newStart != range.startMs) {
            val resumePlayback = player.playWhenReady
            player.pause()
            editorViewModel.setStart(newStart, recordUndo = true)
            seekTimelineTo(newStart, exact = true)
            if (resumePlayback) player.play()
        }
    }

    fun adjustEndBoundary(deltaMs: Long) {
        val range = selection ?: return
        val newEnd = (range.endMs + deltaMs).coerceIn((range.startMs + 1L).coerceAtMost(durationMs), durationMs)
        if (newEnd != range.endMs) {
            val resumePlayback = player.playWhenReady
            editorViewModel.setEnd(newEnd, recordUndo = true)
            player.pause()
            seekTimelineTo((newEnd - 1L).coerceAtLeast(range.startMs), exact = true)
            if (resumePlayback) player.play()
        }
    }

    val meta = metadataState.metadata
    val userRotation = exportState.rotationDegrees.mod(360)
    val videoAspect = remember(meta?.displayWidth, meta?.displayHeight) {
        val w = meta?.displayWidth?.toFloat()
        val h = meta?.displayHeight?.toFloat()
        if (w != null && h != null && w > 0f && h > 0f) (w / h).coerceIn(0.56f, 2.2f) else 16f / 9f
    }
    val previewCrop = editorState.cropRect?.takeUnless { it.isDefault } ?: CropRect()
    val previewCropAspect = (videoAspect * previewCrop.widthFrac / previewCrop.heightFrac).coerceIn(0.25f, 4f)
    val rotatedContainerAspect = if (userRotation == 90 || userRotation == 270) {
        (1f / previewCropAspect).coerceIn(0.25f, 4f)
    } else {
        previewCropAspect
    }
    val maxPreviewHeight = if (isExpandedPreview) 390.dp else 184.dp

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onExitEditor) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = onReplaceVideo,
                enabled = !exportState.isExporting,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Replace", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
            }
            Button(
                onClick = { showExportSheet = true },
                enabled = !exportState.isExporting && keptSegments.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                shape = RoundedCornerShape(20.dp)
            ) { Text("Export", style = MaterialTheme.typography.labelLarge) }
        }

        // 1. PINNED VIDEO PREVIEW with live TextureView rotation support
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp, max = maxPreviewHeight)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (meta != null && (meta.isAudioOnly || meta.artworkBitmap != null)) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0F172A)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        if (meta.artworkBitmap != null) {
                            Image(
                                bitmap = meta.artworkBitmap.asImageBitmap(),
                                contentDescription = "Song Artwork",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(if (isExpandedPreview) 180.dp else 130.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black.copy(alpha = 0.3f))
                            )
                        } else {
                            Surface(
                                modifier = Modifier.size(90.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = "Audio preview", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(40.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .aspectRatio(rotatedContainerAspect, matchHeightConstraintsFirst = true)
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val isQuarterTurn = userRotation == 90 || userRotation == 270
                        val sourceViewportWidth = if (isQuarterTurn) maxHeight else maxWidth
                        val sourceViewportHeight = if (isQuarterTurn) maxWidth else maxHeight
                        Box(
                            modifier = Modifier
                                .requiredSize(sourceViewportWidth, sourceViewportHeight)
                                .graphicsLayer { rotationZ = userRotation.toFloat() },
                            contentAlignment = Alignment.Center
                        ) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                    val cropWidth = previewCrop.widthFrac
                                    val cropHeight = previewCrop.heightFrac
                                    scaleX = 1f / cropWidth
                                    scaleY = 1f / cropHeight
                                    translationX = size.width * (0.5f - (previewCrop.leftFrac + previewCrop.rightFrac) / 2f) / cropWidth
                                    translationY = size.height * (0.5f - (previewCrop.topFrac + previewCrop.bottomFrac) / 2f) / cropHeight
                                },
                                factory = { viewContext ->
                                    TextureView(viewContext).also { tv ->
                                        previewTextureView = tv
                                        tv.tag = player
                                        player.setVideoTextureView(tv)
                                    }
                                },
                                update = { tv ->
                                    if (!isCroppingVisually && tv.tag !== player) {
                                        tv.tag = player
                                        player.setVideoTextureView(tv)
                                    }
                                },
                                onRelease = { tv ->
                                    tv.tag = null
                                    if (previewTextureView === tv) previewTextureView = null
                                    player.clearVideoTextureView(tv)
                                }
                            )
                        }
                    }
                }
            }
            Surface(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .clickable { isExpandedPreview = !isExpandedPreview }
                    .size(38.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.68f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (isExpandedPreview) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (isExpandedPreview) "Compact preview" else "Expand preview",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            PlayheadTimecode(
                playhead = editorViewModel.playheadMs,
                durationMs = durationMs,
                rotationDegrees = userRotation,
                modifier = Modifier.padding(vertical = 2.dp)
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = editorViewModel::toggleMutePreview, modifier = Modifier.size(44.dp)) {
                Icon(if (editorState.isMutedPreview) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (editorState.isMutedPreview) "Unmute preview" else "Mute preview",
                    tint = if (editorState.isMutedPreview) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            CompactSeekButton("−1s", "Back one second") { seekToPosition(editorViewModel.playheadMs.value - 1_000) }
            CompactSeekButton("−5s", "Back five seconds") { seekToPosition(editorViewModel.playheadMs.value - 5000) }
            Surface(
                modifier = Modifier.size(48.dp).clip(CircleShape).clickable(enabled = keptSegments.isNotEmpty()) {
                    if (player.isPlaying) {
                        player.pause()
                    } else if (keptSegments.isNotEmpty()) {
                        val position = editorViewModel.playheadMs.value
                        val target = keptSegments.firstOrNull { position < it.endMs }
                            ?.let { maxOf(position, it.startMs) } ?: keptSegments.first().startMs
                        seekTimelineTo(target, exact = true)
                        syncExternalAudioAt(target, startPlayback = true)
                        player.play()
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (isPlaying) "Pause" else "Play", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            CompactSeekButton("+5s", "Forward five seconds") { seekToPosition(editorViewModel.playheadMs.value + 5000) }
            CompactSeekButton("+1s", "Forward one second") { seekToPosition(editorViewModel.playheadMs.value + 1_000) }
            IconButton(onClick = editorViewModel::toggleLooping, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Repeat, contentDescription = if (editorState.isLooping) "Loop enabled" else "Enable loop",
                    tint = if (editorState.isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 3. CLEAN SCROLLABLE WORKSPACE
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            VideoEditingTools(
                editorState = editorState,
                primaryClipName = metadataState.metadata?.displayName
                    ?: videoUri.lastPathSegment?.substringAfterLast('/')
                    ?: "Video",
                viewModel = editorViewModel,
                onRemovePrimaryClip = onRemovePrimaryClip,
                selectedToolTab = selectedToolTab,
                isCroppingVisually = isCroppingVisually,
                onToggleVisualCrop = { isCroppingVisually = true }
            )

            if (selection != null && durationMs > 0L) {
                // Trim Range: Mode toggle + Undo + Reset
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(modifier = Modifier.padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            CompactTrimModeButton(
                                label = "Keep range",
                                selected = editorState.trimMode == TrimMode.KEEP_SELECTION,
                                selectedColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = { editorViewModel.setTrimMode(TrimMode.KEEP_SELECTION) }
                            )
                            CompactTrimModeButton(
                                label = "Cut out",
                                selected = editorState.trimMode == TrimMode.REMOVE_SELECTION,
                                selectedColor = MaterialTheme.colorScheme.errorContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onErrorContainer,
                                onClick = { editorViewModel.setTrimMode(TrimMode.REMOVE_SELECTION) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (editorState.canUndo) {
                            TextButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    editorViewModel.undo()
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) { Text("Undo", color = MaterialTheme.colorScheme.onSurface) }
                        }
                        TextButton(
                            onClick = editorViewModel::resetSelection,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Reset", color = MaterialTheme.colorScheme.primary) }
                    }
                }

                // Filmstrip Timeline with Keyframe Ticks & Haptic Snap
                ClipRangeControl(
                    durationMs = durationMs,
                    selection = selection,
                    playheadState = editorViewModel.playheadMs,
                    trimMode = editorState.trimMode,
                    cuts = editorState.activeCuts,
                    windowStartMs = editorState.windowStartMs,
                    windowEndMs = editorState.effectiveWindowEndMs,
                    zoomLevel = editorState.zoomLevel,
                    thumbnails = timelineThumbnails,
                    audioAmplitudes = metadataState.audioAmplitudes,
                    keyframesMs = exportState.keyframesMs,
                    snapToKeyframes = !exportState.requiresReencode,
                    onDragStart = editorViewModel::recordUndoSnapshot,
                    onStartChange = { ms -> editorViewModel.setStart(ms, recordUndo = false) },
                    onEndChange = { ms -> editorViewModel.setEnd(ms, recordUndo = false) },
                    onSeek = { target -> seekToPosition(target, exact = false) },
                    onZoomChange = editorViewModel::setZoomWindow
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BoundaryStepper(
                        modifier = Modifier.weight(1f),
                        label = if (editorState.trimMode == TrimMode.KEEP_SELECTION) "IN" else "Cut in",
                        time = Timecode.format(selection.startMs),
                        onMinus = { adjustStartBoundary(-editorState.nudgeStepMs) },
                        onPlus = { adjustStartBoundary(editorState.nudgeStepMs) }
                    )
                    BoundaryStepper(
                        modifier = Modifier.weight(1f),
                        label = if (editorState.trimMode == TrimMode.KEEP_SELECTION) "OUT" else "Cut out",
                        time = Timecode.format(selection.endMs),
                        onMinus = { adjustEndBoundary(-editorState.nudgeStepMs) },
                        onPlus = { adjustEndBoundary(editorState.nudgeStepMs) }
                    )
                }

                // Sequence Summary Card
                AnimatedVisibility(visible = editorState.trimMode == TrimMode.REMOVE_SELECTION) {
                    SequenceSummaryCard(
                        durationMs = durationMs,
                        cuts = editorState.cuts,
                        keptSegments = keptSegments,
                        selection = selection,
                        activeCutIndex = editorState.activeCutIndex,
                        onAddCut = editorViewModel::addCut,
                        onSelectCut = editorViewModel::selectCut,
                        onRemoveCut = editorViewModel::removeCutAt,
                        onClearCuts = editorViewModel::clearAllCuts
                    )
                }

                // Clean Collapsible Fine Controls (Nudges + Exact Timestamps + Tappable Frames)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showFineControls = !showFineControls }
                                .padding(vertical = 2.dp)
                                .heightIn(min = 34.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    "Precision",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                if (showFineControls) "▲" else "▼",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        AnimatedVisibility(visible = showFineControls) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                TrimEditor(
                                    selection = selection,
                                    trimMode = editorState.trimMode,
                                    exportedDurationMs = editorState.exportedDurationMs,
                                    startError = editorState.startError,
                                    endError = editorState.endError,
                                    cuts = editorState.cuts,
                                    onCommitStart = editorViewModel::commitStartTimecode,
                                    onCommitEnd = editorViewModel::commitEndTimecode
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Nudge step",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Row(
                                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(100L to "0.1s", 1_000L to "1s", 5_000L to "5s", 30_000L to "30s").forEach { (ms, label) ->
                                            FilterChip(
                                                selected = editorState.nudgeStepMs == ms,
                                                onClick = { editorViewModel.setNudgeStep(ms) },
                                                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        EditorToolDock(selectedToolTab = selectedToolTab, onSelect = { selectedToolTab = if (selectedToolTab == it) -1 else it })
    }

    if (showExportSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            sheetState = exportSheetState,
            sheetGesturesEnabled = false,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(exportSheetState) {
                            var dragDistancePx = 0f
                            val dismissThresholdPx = 64.dp.toPx()
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, dragAmount ->
                                    dragDistancePx += dragAmount
                                    change.consume()
                                },
                                onDragEnd = {
                                    if (dragDistancePx > dismissThresholdPx) {
                                        exportSheetScope.launch {
                                            exportSheetState.hide()
                                            showExportSheet = false
                                        }
                                    }
                                    dragDistancePx = 0f
                                },
                                onDragCancel = { dragDistancePx = 0f }
                            )
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.size(width = 34.dp, height = 4.dp),
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    ) {}
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(exportSheetScrollState).navigationBarsPadding()
            ) {
                if (keptSegments.isNotEmpty()) ExportPanel(
                    state = exportState,
                    exportedDurationMs = editorState.exportedDurationMs,
                    viewModel = exportViewModel,
                    onQuickExport = onQuickExport,
                    onChooseOutput = onChooseOutput,
                    onDismiss = { showExportSheet = false },
                    directSaveByDefault = directSaveByDefault,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (isCroppingVisually) {
        CropEditorDialog(
            player = player,
            playheadState = editorViewModel.playheadMs,
            isPlaying = isPlaying,
            frameAspectRatio = videoAspect,
            rotationDegrees = userRotation,
            initialCropRect = editorState.cropRect,
            onTogglePlayback = {
                if (player.isPlaying) player.pause() else player.play()
            },
            onDismiss = { isCroppingVisually = false },
            onApply = { cropRect ->
                resumePreviewAfterCrop = player.playWhenReady
                editorViewModel.setCropRect(cropRect)
                player.pause()
                refreshPreviewAfterCrop = true
                isCroppingVisually = false
            }
        )
    }
}

@Composable
private fun CompactTrimModeButton(
    label: String,
    selected: Boolean,
    selectedColor: Color,
    selectedTextColor: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.height(32.dp).clip(RoundedCornerShape(11.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (selected) selectedColor else Color.Transparent
    ) {
        Box(Modifier.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) selectedTextColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlayheadTimecode(
    playhead: StateFlow<Long>,
    durationMs: Long,
    rotationDegrees: Int,
    modifier: Modifier = Modifier
) {
    val positionMs by playhead.collectAsStateWithLifecycle()
    val rotationTag = if (rotationDegrees != 0) "  ·  ↻$rotationDegrees°" else ""
    Text(
        "${Timecode.formatSeconds(positionMs)} / ${Timecode.formatSeconds(durationMs)}$rotationTag",
        modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun CompactSeekButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 40.dp, height = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BoundaryStepper(
    modifier: Modifier,
    label: String,
    time: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onMinus, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label")
                }
                Text(time, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                IconButton(onClick = onPlus, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase $label")
                }
            }
        }
    }
}

@Composable
private fun EditorToolDock(selectedToolTab: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        Icons.Rounded.Crop to "Crop",
        Icons.Rounded.Speed to "Speed",
        Icons.Rounded.GraphicEq to "Audio",
        Icons.Rounded.Layers to "Merge"
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { index, (icon, label) ->
                val selected = selectedToolTab == index
                Column(
                    Modifier.weight(1f).clickable { onSelect(index) }.padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
