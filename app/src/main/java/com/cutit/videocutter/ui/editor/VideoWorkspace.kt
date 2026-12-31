package com.cutit.videocutter.ui.editor

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.cutit.videocutter.data.media.FrameExtractor
import com.cutit.videocutter.data.repository.EditorDraft
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.VideoMetadataRepository
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.MergeTransition
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.VideoMetadata
import com.cutit.videocutter.domain.model.buildAdjustmentColorMatrixValues
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.media.metadata.VideoThumbnail
import com.cutit.videocutter.ui.components.ClipRangeControl
import com.cutit.videocutter.ui.export.ExportPanel
import com.cutit.videocutter.ui.export.ExportUiState
import com.cutit.videocutter.ui.export.ExportViewModel
import com.cutit.videocutter.ui.export.openExportedMedia
import com.cutit.videocutter.ui.export.shareExportedMedia
import com.cutit.videocutter.ui.theme.CutItMediaBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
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
    onSaveDraft: (EditorDraft) -> Unit = {},
    onReplaceVideo: () -> Unit,
    onRemovePrimaryClip: () -> Unit,
    onReorderClip: (clipId: String?, targetPosition: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var durationMs by remember(videoUri) { mutableLongStateOf(0L) }
    var isPlaying by remember(videoUri) { mutableStateOf(false) }
    var activeClipIndex by remember(videoUri) { mutableIntStateOf(0) }
    var isExpandedPreview by rememberSaveable { mutableStateOf(false) }
    var isCroppingVisually by rememberSaveable { mutableStateOf(false) }
    var cropEditingClipId by rememberSaveable { mutableStateOf<String?>(null) }
    var refreshPreviewAfterCrop by remember(videoUri) { mutableStateOf(false) }
    var resumePreviewAfterCrop by remember(videoUri) { mutableStateOf(false) }
    var showFineControls by rememberSaveable { mutableStateOf(false) }
    var selectedToolTab by rememberSaveable { mutableIntStateOf(-1) }
    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    var isSavingFrame by remember { mutableStateOf(false) }
    var dismissedCompletedWorkId by rememberSaveable { mutableStateOf<String?>(null) }
    var isComparingOriginal by remember { mutableStateOf(false) }
    var audioSegmentPreviewId by remember(videoUri) { mutableStateOf<String?>(null) }
    val pendingAudioSeeks = remember(videoUri) { mutableStateMapOf<String, Long>() }
    val workspaceScrollState = rememberScrollState()
    val exportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val exportSheetScrollState = rememberScrollState()
    val exportSheetScope = rememberCoroutineScope()

    LaunchedEffect(selectedToolTab) {
        workspaceScrollState.scrollTo(0)
    }

    // Debounced auto-save draft while user makes edits.
    LaunchedEffect(
        videoUri,
        editorState.selection,
        editorState.keepRange,
        editorState.cuts,
        editorState.trimMode,
        editorState.cropRect,
        editorState.canvasAspectRatio,
        editorState.adjustments,
        editorState.exportPlaybackSpeed,
        editorState.isReversed,
        editorState.audioSegments,
        editorState.extraClips,
        editorState.overlays,
        editorState.originalAudioVolumeRatio,
        exportState.rotationDegrees
    ) {
        if (!editorState.hasEdits || editorState.durationMs <= 0L) return@LaunchedEffect
        delay(600L)
        onSaveDraft(
            editorViewModel.toDraft(
                sourceUri = videoUri.toString(),
                displayName = metadataState.metadata?.displayName,
                rotationDegrees = exportState.rotationDegrees
            )
        )
    }

    val latestPrimaryDurationMs = rememberUpdatedState(metadataState.metadata?.durationMs ?: 0L)
    val latestExtraDurationMs = rememberUpdatedState(editorState.extraClips.sumOf { it.editedDurationMs })

    val player = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    activeClipIndex = currentMediaItemIndex.coerceAtLeast(0)
                }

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
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        pendingAudioSeeks.remove("__primary__")?.let { target ->
                            seekTo(target)
                        }
                    }
                }
            })
        }
    }
    val additionalAudioPlayers = remember { mutableStateMapOf<String, ExoPlayer>() }

    val extraDurationTotalMs = editorState.extraClips.sumOf { it.editedDurationMs }
    val primaryClipDurationMs = (metadataState.metadata?.durationMs?.takeIf { it > 0L }
        ?: (editorState.durationMs - extraDurationTotalMs).coerceAtLeast(0L))
        .takeIf { it > 0L } ?: durationMs.coerceAtLeast(1L)
    val timelineClipDurations = buildList {
        add(primaryClipDurationMs)
        editorState.extraClips.forEach { add(it.editedDurationMs.coerceAtLeast(1L)) }
    }
    val timelineDurationMs = timelineClipDurations.sum().coerceAtLeast(1L)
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
                            metadataRepository.loadThumbnails(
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
    val timelineThumbnails = if (editorState.extraClips.isEmpty()) metadataState.thumbnails else mergedTimelineThumbnails

    fun timelinePositionMs(): Long {
        val itemIndex = player.currentMediaItemIndex.coerceIn(0, timelineClipDurations.lastIndex)
        val offsetMs = timelineClipDurations.take(itemIndex).sum()
        return (offsetMs + player.currentPosition.coerceAtLeast(0L)).coerceIn(0L, timelineDurationMs)
    }

    val keptSegments = remember(editorState.effectiveKeepRange, editorState.cuts) {
        editorState.keptSegments
    }
    val currentEditorState by rememberUpdatedState(editorState)
    val currentKeptSegments by rememberUpdatedState(keptSegments)

    fun audioPlayerKey(segmentId: String): String =
        if (segmentId == currentEditorState.audioSegments.firstOrNull()?.id) "__primary__" else segmentId

    fun audioPlayerForSegment(segmentId: String): ExoPlayer? =
        if (segmentId == currentEditorState.audioSegments.firstOrNull()?.id) bgmPlayer else additionalAudioPlayers[segmentId]

    fun seekAudioPlayerSafely(playerKey: String, audioPlayer: ExoPlayer, targetMs: Long) {
        val safeTarget = targetMs.coerceAtLeast(0L)
        if (audioPlayer.playbackState == Player.STATE_READY) {
            pendingAudioSeeks.remove(playerKey)
            audioPlayer.seekTo(safeTarget)
        } else {
            pendingAudioSeeks[playerKey] = safeTarget
            audioPlayer.seekTo(safeTarget)
        }
    }

    fun computeFadeGain(elapsedMs: Long, remainingMs: Long, fadeInSec: Float, fadeOutSec: Float): Float {
        val fadeInMs = (fadeInSec * 1_000f).coerceAtLeast(0f)
        val fadeOutMs = (fadeOutSec * 1_000f).coerceAtLeast(0f)
        val inFactor = if (fadeInMs > 1f) (elapsedMs / fadeInMs).coerceIn(0f, 1f) else 1f
        val outFactor = if (fadeOutMs > 1f) (remainingMs / fadeOutMs).coerceIn(0f, 1f) else 1f
        return minOf(inFactor, outFactor)
    }

    fun externalAudioSourcePosition(track: ExternalAudioTrack, videoPositionMs: Long): Long? {
        val state = currentEditorState
        var outputPositionMs = 0L
        var found = false
        for (segment in currentKeptSegments) {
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
        val elapsedMs = (outputPositionMs / state.exportPlaybackSpeed.coerceAtLeast(0.25f)).toLong()
        if (elapsedMs >= selectedAudioDurationMs) return null
        return track.startMs + elapsedMs
    }

    fun outputTimelinePosition(videoPositionMs: Long): Long? {
        val state = currentEditorState
        var outputPositionMs = 0L
        for (range in currentKeptSegments) {
            if (videoPositionMs < range.startMs) return null
            if (videoPositionMs < range.endMs) {
                val sourceTimelineMs = outputPositionMs + (videoPositionMs - range.startMs)
                return (sourceTimelineMs / state.exportPlaybackSpeed.coerceAtLeast(0.25f)).toLong()
            }
            outputPositionMs += range.durationMs
        }
        return null
    }

    fun syncExternalAudioAt(videoPositionMs: Long, startPlayback: Boolean = player.playWhenReady) {
        val state = currentEditorState
        val replaceOriginal = state.audioSegments.any { it.mode == ExternalAudioMode.REPLACE_ORIGINAL } ||
            (state.audioSegments.isEmpty() && state.externalAudio?.mode == ExternalAudioMode.REPLACE_ORIGINAL)
        val originalVolume = if (state.isMutedPreview || replaceOriginal) 0f else state.originalAudioVolumeRatio
        val outputPositionMs = outputTimelinePosition(videoPositionMs)
        val activeSegments = outputPositionMs?.let { output ->
            state.audioSegments.filter { segment ->
                val segmentPlayer = if (segment.id == state.audioSegments.firstOrNull()?.id) {
                    bgmPlayer
                } else {
                    additionalAudioPlayers[segment.id]
                }
                val endMs = if (segment.sourceDurationMs > 0L) {
                    segment.timelineEndMs
                } else {
                    val durationFallback = segmentPlayer?.duration?.takeIf { it > 0L } ?: 0L
                    segment.timelineStartMs + (durationFallback - segment.sourceStartMs).coerceAtLeast(0L)
                }
                output >= segment.timelineStartMs && output < endMs
            }
        }.orEmpty()
        if (activeSegments.isNotEmpty()) {
            val activeIds = activeSegments.mapTo(mutableSetOf()) { it.id }
            activeSegments.forEach { segment ->
                val pKey = audioPlayerKey(segment.id)
                val segmentPlayer = audioPlayerForSegment(segment.id)
                if (segmentPlayer != null) {
                    val elapsedInSegmentMs = (outputPositionMs!! - segment.timelineStartMs).coerceAtLeast(0L)
                    val effectiveSourceEndMs = segment.sourceEndMs.takeIf { it > segment.sourceStartMs }
                        ?: segment.mediaDurationMs.takeIf { it > segment.sourceStartMs }
                        ?: segmentPlayer.duration.takeIf { it > segment.sourceStartMs }
                        ?: (segment.sourceStartMs + elapsedInSegmentMs + 10_000L)
                    val targetMs = (segment.sourceStartMs + elapsedInSegmentMs).coerceIn(segment.sourceStartMs, effectiveSourceEndMs)
                    val remainingInSegmentMs = (effectiveSourceEndMs - targetMs).coerceAtLeast(0L)
                    val expectedUri = Uri.parse(segment.uri)
                    if (segmentPlayer.currentMediaItem?.localConfiguration?.uri != expectedUri) {
                        segmentPlayer.setMediaItem(MediaItem.fromUri(expectedUri))
                        segmentPlayer.prepare()
                        seekAudioPlayerSafely(pKey, segmentPlayer, targetMs)
                    } else if (segmentPlayer.playbackState != Player.STATE_READY) {
                        seekAudioPlayerSafely(pKey, segmentPlayer, targetMs)
                    } else if (abs(segmentPlayer.currentPosition - targetMs) > 250L) {
                        segmentPlayer.seekTo(targetMs)
                    }
                    val fadeGain = computeFadeGain(
                        elapsedMs = elapsedInSegmentMs,
                        remainingMs = remainingInSegmentMs,
                        fadeInSec = segment.fadeInSeconds,
                        fadeOutSec = segment.fadeOutSeconds
                    )
                    segmentPlayer.volume = if (state.isMutedPreview) 0f else (segment.volumeRatio * fadeGain).coerceIn(0f, 2f)
                    if (startPlayback) segmentPlayer.play() else segmentPlayer.pause()
                }
            }
            if (state.audioSegments.firstOrNull()?.id !in activeIds) bgmPlayer.pause()
            additionalAudioPlayers.forEach { (id, audioPlayer) -> if (id !in activeIds) audioPlayer.pause() }
            player.volume = originalVolume
            return
        }

        if (state.audioSegments.isNotEmpty()) {
            bgmPlayer.pause()
            additionalAudioPlayers.values.forEach { it.pause() }
            player.volume = originalVolume
            return
        }

        val track = state.externalAudio
        val audioPositionMs = track?.let { externalAudioSourcePosition(it, videoPositionMs) }
        if (track == null || audioPositionMs == null) {
            bgmPlayer.pause()
            player.volume = if (state.isMutedPreview || replaceOriginal) 0f else 1f
            return
        }
        if (abs(bgmPlayer.currentPosition - audioPositionMs) > 500L) bgmPlayer.seekTo(audioPositionMs)
        if (startPlayback) bgmPlayer.play() else bgmPlayer.pause()
        player.volume = originalVolume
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

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(player, bgmPlayer, additionalAudioPlayers, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.pause()
                bgmPlayer.pause()
                additionalAudioPlayers.values.forEach { it.pause() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
            bgmPlayer.release()
            additionalAudioPlayers.values.forEach { it.release() }
            additionalAudioPlayers.clear()
        }
    }

    LaunchedEffect(player, videoUri, editorState.extraClips) {
        runCatching {
            val resumePlayback = player.playWhenReady
            val resumeTimelinePosition = editorViewModel.playheadMs.value
            player.pause()
            val playlist = buildList {
                add(MediaItem.fromUri(videoUri))
                editorState.extraClips.forEach { clip ->
                    add(
                        MediaItem.Builder()
                            .setUri(Uri.parse(clip.uri))
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(clip.sourceStartMs)
                                    .setEndPositionMs(clip.effectiveSourceEndMs)
                                    .build()
                            )
                            .build()
                    )
                }
            }
            activeClipIndex = 0
            player.setMediaItems(playlist, 0, 0L)
            player.prepare()
            seekTimelineTo(resumeTimelinePosition, exact = true)
            if (resumePlayback) player.play()
        }
    }

    LaunchedEffect(player, editorState.extraClips, editorState.playbackSpeed, editorState.exportPlaybackSpeed) {
        val baseSpeed = if (editorState.exportPlaybackSpeed != 1f) editorState.exportPlaybackSpeed else editorState.playbackSpeed
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val clipSpeed = editorState.extraClips.getOrNull(player.currentMediaItemIndex - 1)?.playbackSpeed ?: 1f
                player.playbackParameters = PlaybackParameters((baseSpeed * clipSpeed).coerceIn(0.25f, 4f))
            }
        }
        player.addListener(listener)
        try {
            val clipSpeed = editorState.extraClips.getOrNull(player.currentMediaItemIndex - 1)?.playbackSpeed ?: 1f
            player.playbackParameters = PlaybackParameters((baseSpeed * clipSpeed).coerceIn(0.25f, 4f))
            awaitCancellation()
        } finally {
            player.removeListener(listener)
        }
    }

    LaunchedEffect(bgmPlayer, editorState.audioSegments.map { it.uri }, editorState.externalAudio?.uri) {
        runCatching {
            val firstTrack = editorState.audioSegments.firstOrNull()?.uri
                ?: editorState.externalAudio?.uri?.takeIf { it.isNotBlank() }
            if (firstTrack != null) {
                val uri = Uri.parse(firstTrack)
                if (bgmPlayer.currentMediaItem?.localConfiguration?.uri != uri) {
                    bgmPlayer.setMediaItem(MediaItem.fromUri(uri))
                    bgmPlayer.prepare()
                }
            } else {
                bgmPlayer.stop()
                bgmPlayer.clearMediaItems()
            }
        }
    }

    LaunchedEffect(editorState.audioSegments.map { it.id to it.uri }) {
        val additionalSegments = editorState.audioSegments.drop(1)
        val keepIds = additionalSegments.mapTo(mutableSetOf()) { it.id }
        (additionalAudioPlayers.keys - keepIds).toList().forEach { id ->
            additionalAudioPlayers.remove(id)?.release()
        }
        additionalSegments.forEach { segment ->
            if (segment.id !in additionalAudioPlayers) {
                val segId = segment.id
                additionalAudioPlayers[segId] = ExoPlayer.Builder(context).build().apply {
                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) {
                                pendingAudioSeeks.remove(segId)?.let { target ->
                                    seekTo(target)
                                }
                            }
                        }
                    })
                    setMediaItem(MediaItem.fromUri(Uri.parse(segment.uri)))
                    prepare()
                }
            }
        }
    }

    // Immediately seek audio players when the user adjusts sourceStartMs / sourceEndMs, even while paused.
    LaunchedEffect(editorState.audioSegments.map { Triple(it.id, it.sourceStartMs, it.sourceEndMs) }) {
        val state = currentEditorState
        if (audioSegmentPreviewId != null && state.audioSegments.none { it.id == audioSegmentPreviewId }) {
            audioSegmentPreviewId = null
        }
        if (isPlaying || audioSegmentPreviewId != null) return@LaunchedEffect
        val outputPos = outputTimelinePosition(timelinePositionMs()) ?: 0L
        state.audioSegments.forEach { seg ->
            val audioPlayer = audioPlayerForSegment(seg.id) ?: return@forEach
            val pKey = audioPlayerKey(seg.id)
            val elapsed = (outputPos - seg.timelineStartMs).coerceAtLeast(0L)
            val desired = (seg.sourceStartMs + elapsed).coerceIn(seg.sourceStartMs, seg.sourceEndMs.coerceAtLeast(seg.sourceStartMs))
            seekAudioPlayerSafely(pKey, audioPlayer, desired)
        }
    }

    // Dedicated audition loop for previewing a selected audio segment from sourceStartMs..sourceEndMs.
    LaunchedEffect(audioSegmentPreviewId) {
        val previewId = audioSegmentPreviewId ?: return@LaunchedEffect
        val initialSeg = currentEditorState.audioSegments.firstOrNull { it.id == previewId }
        if (initialSeg == null) {
            audioSegmentPreviewId = null
            return@LaunchedEffect
        }
        player.pause()
        val pKey = audioPlayerKey(previewId)
        val segPlayer = audioPlayerForSegment(previewId)
        if (segPlayer == null) {
            audioSegmentPreviewId = null
            return@LaunchedEffect
        }
        if (segPlayer !== bgmPlayer) bgmPlayer.pause()
        additionalAudioPlayers.forEach { (id, other) -> if (id != previewId) other.pause() }

        val expectedUri = Uri.parse(initialSeg.uri)
        if (segPlayer.currentMediaItem?.localConfiguration?.uri != expectedUri) {
            segPlayer.setMediaItem(MediaItem.fromUri(expectedUri))
            segPlayer.prepare()
        }
        seekAudioPlayerSafely(pKey, segPlayer, initialSeg.sourceStartMs)
        segPlayer.play()

        try {
            while (audioSegmentPreviewId == previewId) {
                val seg = currentEditorState.audioSegments.firstOrNull { it.id == previewId } ?: break
                val endMs = seg.sourceEndMs.takeIf { it > seg.sourceStartMs }
                    ?: seg.mediaDurationMs.takeIf { it > seg.sourceStartMs }
                    ?: segPlayer.duration.takeIf { it > seg.sourceStartMs }
                    ?: Long.MAX_VALUE
                val cur = segPlayer.currentPosition.coerceAtLeast(seg.sourceStartMs)
                val fadeGain = computeFadeGain(
                    elapsedMs = (cur - seg.sourceStartMs).coerceAtLeast(0L),
                    remainingMs = if (endMs == Long.MAX_VALUE) Long.MAX_VALUE else (endMs - cur).coerceAtLeast(0L),
                    fadeInSec = seg.fadeInSeconds,
                    fadeOutSec = seg.fadeOutSeconds
                )
                segPlayer.volume = if (currentEditorState.isMutedPreview) 0f else (seg.volumeRatio * fadeGain).coerceIn(0f, 2f)
                if (segPlayer.playbackState == Player.STATE_ENDED ||
                    (segPlayer.playbackState == Player.STATE_READY && segPlayer.currentPosition >= endMs - 40L)
                ) {
                    break
                }
                delay(60L)
            }
        } finally {
            segPlayer.pause()
            if (audioSegmentPreviewId == previewId) audioSegmentPreviewId = null
        }
    }

    // Fixed: react to audioSegments changes as well as legacy externalAudio & originalAudioVolumeRatio.
    LaunchedEffect(
        player,
        bgmPlayer,
        editorState.isMutedPreview,
        editorState.externalAudio,
        editorState.audioSegments,
        editorState.originalAudioVolumeRatio
    ) {
        if (editorState.isMutedPreview) {
            player.volume = 0f
            bgmPlayer.volume = 0f
            additionalAudioPlayers.values.forEach { it.volume = 0f }
        } else if (editorState.audioSegments.isNotEmpty()) {
            val first = editorState.audioSegments.first()
            bgmPlayer.volume = first.volumeRatio
            editorState.audioSegments.drop(1).forEach { seg ->
                additionalAudioPlayers[seg.id]?.volume = seg.volumeRatio
            }
            val replaceOriginal = editorState.audioSegments.any { it.mode == ExternalAudioMode.REPLACE_ORIGINAL }
            player.volume = if (replaceOriginal) 0f else editorState.originalAudioVolumeRatio
        } else {
            val extAudio = editorState.externalAudio
            if (extAudio != null && extAudio.uri.isNotBlank()) {
                bgmPlayer.volume = extAudio.volumeRatio
                player.volume = if (extAudio.mode == ExternalAudioMode.REPLACE_ORIGINAL) 0f else editorState.originalAudioVolumeRatio
            } else {
                player.volume = 1f
                bgmPlayer.volume = 0f
                additionalAudioPlayers.values.forEach { it.volume = 0f }
            }
        }
    }

    LaunchedEffect(isPlaying, editorState.externalAudio, editorState.audioSegments) {
        if (isPlaying) {
            audioSegmentPreviewId = null
            syncExternalAudioAt(timelinePositionMs(), startPlayback = true)
        } else if (audioSegmentPreviewId == null) {
            bgmPlayer.pause()
            additionalAudioPlayers.values.forEach { it.pause() }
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
                    syncExternalAudioAt(position, startPlayback = true)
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
        syncExternalAudioAt(playerTarget, startPlayback = wasPlayWhenReady)
        if (wasPlayWhenReady) {
            player.play()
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
    val clipCrop = if (activeClipIndex > 0) {
        editorState.extraClips.getOrNull(activeClipIndex - 1)?.cropRect
    } else null
    val globalCrop = editorState.cropRect?.takeUnless { it.isDefault }
    val previewCrop = when {
        clipCrop == null || clipCrop.isDefault -> globalCrop ?: CropRect()
        globalCrop == null -> clipCrop
        else -> CropRect(
            leftFrac = clipCrop.leftFrac + globalCrop.leftFrac * clipCrop.widthFrac,
            topFrac = clipCrop.topFrac + globalCrop.topFrac * clipCrop.heightFrac,
            rightFrac = clipCrop.leftFrac + globalCrop.rightFrac * clipCrop.widthFrac,
            bottomFrac = clipCrop.topFrac + globalCrop.bottomFrac * clipCrop.heightFrac,
            preset = globalCrop.preset
        )
    }
    val previewCropAspect = (videoAspect * previewCrop.widthFrac / previewCrop.heightFrac).coerceIn(0.25f, 4f)
    val rotatedContainerAspect = if (userRotation == 90 || userRotation == 270) {
        (1f / previewCropAspect).coerceIn(0.25f, 4f)
    } else {
        previewCropAspect
    }

    val forcedReencodeReason = remember(
        editorState.extraClips,
        editorState.mergeTransition,
        editorState.audioSegments,
        editorState.cropRect,
        editorState.canvasAspectRatio,
        editorState.adjustments,
        editorState.exportPlaybackSpeed,
        editorState.isReversed,
        editorState.overlays,
        exportState.selectedContainer,
        exportState.resolutionPreset,
        exportState.normalizeAudio,
        exportState.targetSizeMb
    ) {
        buildList {
            if (exportState.selectedContainer?.isAnimatedImage == true) add("GIF")
            if (editorState.extraClips.isNotEmpty()) add("Merge")
            if (editorState.extraClips.isNotEmpty() && editorState.mergeTransition == MergeTransition.CROSSFADE) add("Crossfade")
            if (editorState.audioSegments.isNotEmpty()) add("Background audio")
            if (editorState.cropRect?.isDefault == false) add("Crop")
            if (editorState.canvasAspectRatio != CanvasAspectRatio.ORIGINAL) add("Canvas blur")
            if (!editorState.adjustments.isDefault) add("Adjustments")
            if (editorState.overlays.any { it.isValid }) add("Overlay")
            if (editorState.exportPlaybackSpeed != 1f) add("Speed")
            if (editorState.isReversed) add("Reverse")
            if (exportState.normalizeAudio) add("Loudness normalize")
            if (exportState.targetSizeMb != null) add("Target size")
            if (exportState.resolutionPreset != com.cutit.videocutter.domain.model.ResolutionPreset.ORIGINAL) add(exportState.resolutionPreset.label)
        }.joinToString(", ").takeIf { it.isNotBlank() }
    }
    val forcedReencode = forcedReencodeReason != null

    val completedBannerItem: ExportHistoryItem? = exportState.lastCompletedItem
        ?.takeIf { it.workId != dismissedCompletedWorkId && it.status == ExportHistoryItem.STATUS_COMPLETE }

    val previewBlock: @Composable (Modifier) -> Unit = { boxModifier ->
        val hasVisualEdits = !editorState.adjustments.isDefault ||
            editorState.canvasAspectRatio != CanvasAspectRatio.ORIGINAL ||
            editorState.cropRect?.isDefault == false ||
            editorState.overlays.isNotEmpty()
        val hasColorAdjust = abs(editorState.adjustments.brightness) >= 0.005f ||
            abs(editorState.adjustments.contrast - 1f) >= 0.005f ||
            abs(editorState.adjustments.saturation - 1f) >= 0.005f

        Box(
            modifier = boxModifier
                .clip(RoundedCornerShape(16.dp))
                .background(CutItMediaBackdrop)
                .then(
                    if (meta?.isAudioOnly != true && hasVisualEdits) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isComparingOriginal = true
                                    tryAwaitRelease()
                                    isComparingOriginal = false
                                }
                            )
                        }
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (meta != null && (meta.isAudioOnly || meta.artworkBitmap != null)) {
                Surface(modifier = Modifier.fillMaxSize(), color = CutItMediaBackdrop) {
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
                                    Icon(
                                        Icons.Rounded.MusicNote,
                                        contentDescription = "Audio preview",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val adj = editorState.adjustments
                val canvasTargetAspect = if (!isComparingOriginal) editorState.canvasAspectRatio.ratio else null
                val blurBackdropBitmap = remember(timelineThumbnails, activeClipIndex) {
                    timelineThumbnails.getOrNull(timelineThumbnails.size / 2)?.bitmap
                        ?: timelineThumbnails.firstOrNull()?.bitmap
                }
                val activeRenderAspect = canvasTargetAspect ?: rotatedContainerAspect
                val activeCrop = if (isComparingOriginal) CropRect() else previewCrop
                val activeFlipX = if (!isComparingOriginal && adj.flipHorizontal) -1f else 1f
                val activeFlipY = if (!isComparingOriginal && adj.flipVertical) -1f else 1f

                Box(
                    modifier = Modifier
                        .aspectRatio(activeRenderAspect, matchHeightConstraintsFirst = true)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (canvasTargetAspect != null && blurBackdropBitmap != null) {
                        Image(
                            bitmap = blurBackdropBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(22.dp)
                                .graphicsLayer { alpha = 0.85f }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .aspectRatio(
                                rotatedContainerAspect,
                                matchHeightConstraintsFirst = rotatedContainerAspect < activeRenderAspect
                            )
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
                                        val cropWidth = activeCrop.widthFrac
                                        val cropHeight = activeCrop.heightFrac
                                        scaleX = activeFlipX / cropWidth
                                        scaleY = activeFlipY / cropHeight
                                        translationX = size.width * (0.5f - (activeCrop.leftFrac + activeCrop.rightFrac) / 2f) / cropWidth
                                        translationY = size.height * (0.5f - (activeCrop.topFrac + activeCrop.bottomFrac) / 2f) / cropHeight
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
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            if (hasColorAdjust && !isComparingOriginal) {
                                                val matrix = ColorMatrix(
                                                    buildAdjustmentColorMatrixValues(
                                                        brightness = adj.brightness,
                                                        contrast = adj.contrast,
                                                        saturation = adj.saturation
                                                    )
                                                )
                                                tv.setRenderEffect(
                                                    RenderEffect.createColorFilterEffect(
                                                        ColorMatrixColorFilter(matrix)
                                                    )
                                                )
                                            } else {
                                                tv.setRenderEffect(null)
                                            }
                                        }
                                    },
                                    onRelease = { tv ->
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            tv.setRenderEffect(null)
                                        }
                                        tv.tag = null
                                        if (previewTextureView === tv) previewTextureView = null
                                        player.clearVideoTextureView(tv)
                                    }
                                )
                            }
                        }
                    }
                    if (!isComparingOriginal && editorState.overlays.isNotEmpty()) {
                        val currentPlayheadMs by editorViewModel.playheadMs.collectAsStateWithLifecycle()
                        val outputPosMs = outputTimelinePosition(currentPlayheadMs) ?: 0L
                        OverlayPreviewLayer(
                            overlays = editorState.overlays,
                            selectedOverlayId = editorState.selectedOverlayId,
                            outputPositionMs = outputPosMs,
                            totalDurationMs = editorState.exportedDurationMs,
                            isOverlayTabOpen = selectedToolTab == 6,
                            onSelect = { id -> editorViewModel.selectOverlay(id) },
                            onGestureStart = { editorViewModel.recordUndoSnapshot() },
                            onTransform = { id, dxFrac, dyFrac, zoom ->
                                editorViewModel.updateOverlay(id) { item ->
                                    item.copy(
                                        centerXFrac = item.centerXFrac + dxFrac,
                                        centerYFrac = item.centerYFrac + dyFrac,
                                        widthFrac = item.widthFrac * zoom
                                    )
                                }
                            }
                        )
                    }
                }
            }

            if (isComparingOriginal && meta?.isAudioOnly != true) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        "Original",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            } else if (hasColorAdjust && meta?.isAudioOnly != true && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        Text("Color on export", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }

            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (meta?.isAudioOnly != true) {
                    IconButton(
                        enabled = !isSavingFrame,
                        onClick = {
                            val position = editorViewModel.playheadMs.value
                            isSavingFrame = true
                            exportSheetScope.launch {
                                val res = FrameExtractor.saveFrameAsPng(
                                    context = context,
                                    videoUri = videoUri,
                                    positionMs = position,
                                    rotationDegrees = userRotation,
                                    baseName = meta?.displayName ?: "CutIt_frame"
                                )
                                isSavingFrame = false
                                res.onSuccess {
                                    Toast.makeText(context, "Frame saved to Pictures/CutIt", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Could not save frame", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.62f)
                        ) {
                            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = "Save frame as PNG", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                IconButton(onClick = { isExpandedPreview = !isExpandedPreview }) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.62f)
                    ) {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                if (isExpandedPreview) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isExpandedPreview) "Compact preview" else "Expand preview",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val transportBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                PlayheadTimecode(
                    playhead = editorViewModel.playheadMs,
                    durationMs = durationMs,
                    rotationDegrees = userRotation,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = editorViewModel::toggleMutePreview) {
                    Icon(
                        if (editorState.isMutedPreview) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (editorState.isMutedPreview) "Unmute preview" else "Mute preview",
                        tint = if (editorState.isMutedPreview) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                CompactSeekButton("−5s", "Back five seconds") { seekToPosition(editorViewModel.playheadMs.value - 5_000) }
                CompactSeekButton("−1s", "Back one second") { seekToPosition(editorViewModel.playheadMs.value - 1_000) }
                Surface(
                    modifier = Modifier.size(58.dp).clip(CircleShape).clickable(enabled = keptSegments.isNotEmpty()) {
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
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                CompactSeekButton("+1s", "Forward one second") { seekToPosition(editorViewModel.playheadMs.value + 1_000) }
                CompactSeekButton("+5s", "Forward five seconds") { seekToPosition(editorViewModel.playheadMs.value + 5_000) }
                IconButton(onClick = editorViewModel::toggleLooping) {
                    Icon(
                        Icons.Rounded.Repeat,
                        contentDescription = if (editorState.isLooping) "Loop enabled" else "Enable loop",
                        tint = if (editorState.isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    val controlsScrollBlock: @Composable (Modifier) -> Unit = { scrollMod ->
        Column(
            modifier = scrollMod.verticalScroll(workspaceScrollState),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(visible = completedBannerItem != null) {
                completedBannerItem?.let { item ->
                    ExportCompletedBanner(
                        item = item,
                        onOpen = { openExportedMedia(context, it) },
                        onShare = { shareExportedMedia(context, it) },
                        onDismiss = { dismissedCompletedWorkId = item.workId }
                    )
                }
            }

            VideoEditingTools(
                editorState = editorState,
                primaryClipName = meta?.displayName ?: videoUri.lastPathSegment?.substringAfterLast('/') ?: "Video",
                primaryClipUri = videoUri.toString(),
                viewModel = editorViewModel,
                onRemovePrimaryClip = onRemovePrimaryClip,
                onReorderClip = onReorderClip,
                onEditClipCrop = { clip ->
                    cropEditingClipId = clip.id
                    val clipIndex = editorState.extraClips.indexOfFirst { it.id == clip.id }
                    val target = timelineClipDurations.take(clipIndex + 1).sumOf { it }
                    seekTimelineTo(target, exact = true)
                    isCroppingVisually = true
                },
                onOpenVisualCrop = {
                    cropEditingClipId = null
                    isCroppingVisually = true
                },
                onJumpToClip = { clipIdx ->
                    val target = timelineClipDurations.take(clipIdx.coerceIn(0, timelineClipDurations.lastIndex)).sum()
                    seekToPosition(target, exact = true)
                },
                selectedToolTab = selectedToolTab,
                isAudioOnly = meta?.isAudioOnly == true,
                metadataRepository = metadataRepository,
                previewingSegmentId = audioSegmentPreviewId,
                onTogglePreviewAudioSegment = { seg ->
                    audioSegmentPreviewId = if (audioSegmentPreviewId == seg.id) null else seg.id
                },
                onSeekAudioSegment = { seg, targetMs ->
                    val segPlayer = audioPlayerForSegment(seg.id)
                    if (segPlayer != null) {
                        seekAudioPlayerSafely(audioPlayerKey(seg.id), segPlayer, targetMs)
                    }
                }
            )

            if (selection != null && durationMs > 0L) {
                // Trim Mode toggle + Undo / Redo / Reset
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
                                label = "Keep",
                                selected = editorState.trimMode == TrimMode.KEEP_SELECTION,
                                selectedColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = { editorViewModel.setTrimMode(TrimMode.KEEP_SELECTION) }
                            )
                            CompactTrimModeButton(
                                label = "Cut out",
                                selected = editorState.trimMode == TrimMode.REMOVE_SELECTION,
                                selectedColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = { editorViewModel.setTrimMode(TrimMode.REMOVE_SELECTION) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            enabled = editorState.canUndo,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                editorViewModel.undo()
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }
                        IconButton(
                            enabled = editorState.canRedo,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                editorViewModel.redo()
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                        }
                        TextButton(
                            onClick = editorViewModel::resetSelection,
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) { Text("Reset", color = MaterialTheme.colorScheme.primary) }
                    }
                }

                // Quick playhead actions: Set IN / Set OUT / Split / Snap chip
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            editorViewModel.setStartToPlayhead()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        label = { Text("Set IN", maxLines = 1) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            editorViewModel.setEndToPlayhead()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        label = { Text("Set OUT", maxLines = 1) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            if (editorViewModel.splitAtPlayhead()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else {
                                Toast.makeText(context, "Move playhead inside range to split", Toast.LENGTH_SHORT).show()
                            }
                        },
                        leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Split", maxLines = 1) }
                    )
                    if (exportState.keyframesMs.isNotEmpty() && !forcedReencode) {
                        FilterChip(
                            selected = editorState.snapToKeyframes,
                            onClick = editorViewModel::toggleSnapToKeyframes,
                            label = { Text("Snap", maxLines = 1) }
                        )
                    }
                }

                ClipRangeControl(
                    durationMs = durationMs,
                    selection = selection,
                    playheadState = editorViewModel.playheadMs,
                    trimMode = editorState.trimMode,
                    cuts = editorState.activeCuts,
                    isDraftCut = editorState.trimMode == TrimMode.REMOVE_SELECTION && editorState.activeCutIndex !in editorState.cuts.indices,
                    windowStartMs = editorState.windowStartMs,
                    windowEndMs = editorState.effectiveWindowEndMs,
                    zoomLevel = editorState.zoomLevel,
                    thumbnails = timelineThumbnails,
                    audioAmplitudes = metadataState.audioAmplitudes,
                    keyframesMs = exportState.keyframesMs,
                    snapToKeyframes = editorState.snapToKeyframes && !exportState.requiresReencode && !forcedReencode,
                    onDragStart = editorViewModel::recordUndoSnapshot,
                    onStartChange = { ms -> editorViewModel.setStart(ms, recordUndo = false) },
                    onEndChange = { ms -> editorViewModel.setEnd(ms, recordUndo = false) },
                    onSeek = { target -> seekToPosition(target, exact = false) },
                    onZoomChange = editorViewModel::setZoomWindow
                )

                val panStepMs = ((editorState.effectiveWindowEndMs - editorState.windowStartMs) / 4L).coerceAtLeast(250L)
                TimelineZoomBar(
                    zoomLevel = editorState.zoomLevel,
                    canPanLeft = editorState.windowStartMs > 0L,
                    canPanRight = editorState.effectiveWindowEndMs < durationMs,
                    onZoomOut = editorViewModel::zoomOut,
                    onZoomIn = editorViewModel::zoomIn,
                    onResetZoom = editorViewModel::resetZoom,
                    onPanLeft = { editorViewModel.panWindow(-panStepMs) },
                    onPanRight = { editorViewModel.panWindow(panStepMs) }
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

                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showFineControls = !showFineControls }
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Precision",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                if (showFineControls) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (showFineControls) "Collapse precision" else "Expand precision",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        AnimatedVisibility(visible = showFineControls) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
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
                                        listOf(33L to "1f", 100L to "0.1s", 1_000L to "1s", 5_000L to "5s", 30_000L to "30s").forEach { (ms, label) ->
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
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Editor Bar
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onExitEditor,
                modifier = Modifier.testTag("editor_back_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.weight(1f))
            Surface(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = !exportState.isExporting, onClick = onReplaceVideo)
                    .testTag("editor_replace_button"),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = if (!exportState.isExporting) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Replace",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (!exportState.isExporting) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        maxLines = 1
                    )
                }
            }
            Button(
                onClick = { showExportSheet = true },
                enabled = !exportState.isExporting && keptSegments.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("editor_export_button")
            ) { Text("Export", style = MaterialTheme.typography.labelLarge) }
        }

        // Adaptive Layout: side-by-side on tablets/foldables (>= 700.dp), stacked on phones.
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            val isWide = maxWidth >= 700.dp
            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1.05f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        previewBlock(Modifier.fillMaxWidth().weight(1f))
                        transportBlock()
                    }
                    controlsScrollBlock(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                val maxPreviewHeight = if (isExpandedPreview) 390.dp else 216.dp
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    previewBlock(Modifier.fillMaxWidth().heightIn(min = 156.dp, max = maxPreviewHeight))
                    transportBlock()
                    controlsScrollBlock(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .navigationBarsPadding()
        ) {
            EditorToolDock(
                editorState = editorState,
                selectedToolTab = selectedToolTab,
                onSelect = { index ->
                    selectedToolTab = if (selectedToolTab == index) -1 else index
                    if (index == 1 && selectedToolTab == 1) isCroppingVisually = true
                }
            )
        }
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
                    sourceMetadata = meta,
                    exportedDurationMs = editorState.exportedDurationMs,
                    viewModel = exportViewModel,
                    onQuickExport = onQuickExport,
                    onChooseOutput = onChooseOutput,
                    onDismiss = { showExportSheet = false },
                    directSaveByDefault = directSaveByDefault,
                    editSummary = listOfNotNull(
                        if (editorState.extraClips.isNotEmpty()) "${editorState.extraClips.size + 1} clips" else null,
                        if (editorState.exportPlaybackSpeed != 1f) "${String.format(Locale.ROOT, "%.2f", editorState.exportPlaybackSpeed)}× speed" else null,
                        if (editorState.audioSegments.isNotEmpty()) "Background audio" else null,
                        if (editorState.cropRect?.isDefault == false) "Crop" else null,
                        if (!editorState.adjustments.isDefault) "Adjustments" else null,
                        if (editorState.overlays.any { it.isValid }) "Overlay" else null
                    ).joinToString(" · ").ifBlank { null },
                    forcedReencode = forcedReencode,
                    forcedReencodeReason = forcedReencodeReason,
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
            sourceWidth = meta?.displayWidth ?: 0,
            sourceHeight = meta?.displayHeight ?: 0,
            rotationDegrees = userRotation,
            initialCropRect = if (cropEditingClipId != null) {
                editorState.extraClips.firstOrNull { it.id == cropEditingClipId }?.cropRect
            } else editorState.cropRect,
            canvasAspectRatio = editorState.canvasAspectRatio,
            onCanvasAspectRatioChange = editorViewModel::setCanvasAspectRatio,
            onTogglePlayback = {
                if (player.isPlaying) player.pause() else player.play()
            },
            onDismiss = {
                isCroppingVisually = false
                cropEditingClipId = null
            },
            onApply = { cropRect ->
                resumePreviewAfterCrop = player.playWhenReady
                val editingClip = cropEditingClipId?.let { id -> editorState.extraClips.firstOrNull { it.id == id } }
                if (editingClip != null) {
                    editorViewModel.updateClipEdit(
                        editingClip.id,
                        editingClip.sourceStartMs,
                        editingClip.effectiveSourceEndMs,
                        editingClip.playbackSpeed,
                        cropRect
                    )
                } else {
                    editorViewModel.setCropRect(cropRect)
                }
                player.pause()
                refreshPreviewAfterCrop = true
                isCroppingVisually = false
                cropEditingClipId = null
            }
        )
    }
}
