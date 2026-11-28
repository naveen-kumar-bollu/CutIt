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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.work.WorkManager
import com.cutit.videocutter.R
import com.cutit.videocutter.data.media.MediaStoreOutputHelper
import com.cutit.videocutter.data.media.RingtoneHelper
import com.cutit.videocutter.data.media.RingtoneTarget
import com.cutit.videocutter.data.repository.DefaultVideoMetadataRepository
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.media.engine.FfmpegVideoEngine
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






import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToLong

import com.cutit.videocutter.ui.export.*
import com.cutit.videocutter.ui.home.*


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoWorkspace(
    videoUri: Uri,
    editorState: EditorUiState,
    metadataState: VideoMetadataUiState,
    editorViewModel: EditorViewModel,
    exportState: ExportUiState,
    exportViewModel: ExportViewModel,
    onQuickExport: (OutputContainer) -> Unit,
    onChooseOutput: (OutputContainer) -> Unit,
    onOpenExport: (ExportHistoryItem) -> Unit,
    onShareExport: (ExportHistoryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var durationMs by remember(videoUri) { mutableLongStateOf(0L) }
    var playbackState by remember(videoUri) { mutableStateOf("Loading…") }
    var isPlaying by remember(videoUri) { mutableStateOf(false) }
    var isExpandedPreview by rememberSaveable { mutableStateOf(false) }
    var showFineControls by rememberSaveable { mutableStateOf(false) }

    val player = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                    isPlaying = isPlayingNow
                }

                override fun onPlaybackStateChanged(state: Int) {
                    playbackState = when (state) {
                        Player.STATE_BUFFERING -> "Loading…"
                        Player.STATE_READY -> "Ready"
                        Player.STATE_ENDED -> "Ended"
                        else -> "Preparing…"
                    }
                    if (state == Player.STATE_READY) {
                        durationMs = duration.coerceAtLeast(0L)
                        editorViewModel.setDuration(durationMs)
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    playbackState = "Cannot play this video"
                }
            })
            prepare()
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(player, lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    LaunchedEffect(player, editorState.playbackSpeed) {
        player.playbackParameters = PlaybackParameters(editorState.playbackSpeed)
    }
    LaunchedEffect(player, editorState.isMutedPreview) {
        player.volume = if (editorState.isMutedPreview) 0f else 1f
    }

    LaunchedEffect(player, editorState.selection?.startMs, durationMs) {
        val range = editorState.selection ?: return@LaunchedEffect
        if (durationMs <= 0L) return@LaunchedEffect
        val resumePlayback = player.playWhenReady
        if (editorState.trimMode == TrimMode.REMOVE_SELECTION) {
            if (range.startMs <= 0L && range.endMs >= durationMs) {
                player.pause()
                player.setSeekParameters(SeekParameters.EXACT)
                player.seekTo(0L)
                editorViewModel.setPlayhead(0L)
                return@LaunchedEffect
            }
            if (resumePlayback) {
                val safeTarget = if (range.startMs > 0L) 0L else range.endMs.coerceAtMost((durationMs - 1L).coerceAtLeast(0L))
                player.setSeekParameters(SeekParameters.EXACT)
                player.seekTo(safeTarget)
                editorViewModel.setPlayhead(safeTarget)
                player.play()
                return@LaunchedEffect
            }
        }
        player.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(range.startMs.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L)))
        editorViewModel.setPlayhead(range.startMs)
        if (resumePlayback) player.play()
    }

    LaunchedEffect(player, editorState.selection?.endMs, editorState.trimMode, durationMs) {
        val range = editorState.selection ?: return@LaunchedEffect
        if (durationMs <= 0L || editorState.trimMode != TrimMode.KEEP_SELECTION) return@LaunchedEffect
        if (player.currentPosition > range.endMs) {
            val target = range.endMs.coerceAtMost((durationMs - 1L).coerceAtLeast(0L)).coerceAtLeast(range.startMs)
            player.pause()
            player.setSeekParameters(SeekParameters.EXACT)
            player.seekTo(target)
            editorViewModel.setPlayhead(range.endMs)
        }
    }

    LaunchedEffect(player, editorState.selection?.startMs, editorState.selection?.endMs, editorState.trimMode, editorState.isLooping, durationMs, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        val selectedRange = editorState.selection
        val mode = editorState.trimMode
        val loop = editorState.isLooping
        while (true) {
            if (selectedRange != null) {
                val position = player.currentPosition.coerceAtLeast(0L)
                if (mode == TrimMode.KEEP_SELECTION) {
                    if (position >= selectedRange.endMs) {
                        if (loop) {
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(selectedRange.startMs)
                            editorViewModel.setPlayhead(selectedRange.startMs)
                        } else {
                            player.pause()
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(selectedRange.endMs.coerceAtMost((durationMs - 1L).coerceAtLeast(0L)).coerceAtLeast(selectedRange.startMs))
                            editorViewModel.setPlayhead(selectedRange.endMs)
                        }
                    } else {
                        editorViewModel.setPlayhead(position.coerceIn(selectedRange.startMs, selectedRange.endMs))
                    }
                } else {
                    val cutsList = editorState.activeCuts
                    val currentCut = cutsList.firstOrNull { position >= it.startMs && position < it.endMs }
                    if (currentCut != null) {
                        if (currentCut.endMs < durationMs) {
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(currentCut.endMs)
                            editorViewModel.setPlayhead(currentCut.endMs)
                        } else if (loop) {
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(0L)
                            editorViewModel.setPlayhead(0L)
                        } else {
                            player.pause()
                            editorViewModel.setPlayhead(currentCut.startMs)
                        }
                    } else if (durationMs > 0L && position >= durationMs - 60L && loop) {
                        val restart = if (selectedRange.startMs == 0L) selectedRange.endMs else 0L
                        if (restart < durationMs) {
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(restart.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L)))
                            editorViewModel.setPlayhead(restart)
                        } else {
                            player.pause()
                        }
                    } else {
                        editorViewModel.setPlayhead(position)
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
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        player.seekTo(playerTarget)
        editorViewModel.setPlayhead(clamped)
        if (wasPlayWhenReady) {
            player.play()
        } else {
            player.pause()
        }
    }

    fun stepFrame(direction: Int) {
        if (durationMs <= 0L) return
        val frameRate = player.currentTracks.groups.firstNotNullOfOrNull { group ->
            if (group.type == C.TRACK_TYPE_VIDEO && group.length > 0) {
                group.getTrackFormat(0).frameRate.takeIf { it.isFinite() && it > 0f }
            } else null
        } ?: 30f
        val frameDurationMs = (1_000f / frameRate).roundToLong().coerceAtLeast(1L)
        val target = clampPlayheadForMode(editorState.playheadMs + direction * frameDurationMs)
        seekToPosition(target, exact = true)
    }

    fun adjustStartBoundary(deltaMs: Long) {
        val range = selection ?: return
        val newStart = (range.startMs + deltaMs).coerceIn(0L, (range.endMs - 1L).coerceAtLeast(0L))
        if (newStart != range.startMs) {
            val resumePlayback = player.playWhenReady
            player.pause()
            player.setSeekParameters(SeekParameters.EXACT)
            editorViewModel.setStart(newStart, recordUndo = true)
            player.seekTo(newStart)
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
            player.setSeekParameters(SeekParameters.EXACT)
            player.seekTo((newEnd - 1L).coerceAtLeast(range.startMs))
            editorViewModel.setPlayhead(newEnd)
            if (resumePlayback) player.play()
        }
    }

    fun setInToPreviewPosition() {
        val range = selection ?: return
        val pos = editorState.playheadMs.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
        if (pos < range.endMs) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            editorViewModel.setStart(pos, recordUndo = true)
            player.pause()
        }
    }

    fun setEndToPreviewPosition() {
        val range = selection ?: return
        val pos = editorState.playheadMs.coerceIn(0L, durationMs)
        if (pos > range.startMs) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            editorViewModel.setEnd(pos, recordUndo = true)
            player.pause()
        }
    }

    fun previewEndingOrSplice() {
        val range = selection ?: return
        if (durationMs <= 0L) return
        val target = if (editorState.trimMode == TrimMode.KEEP_SELECTION) {
            (range.endMs - 2_000L).coerceAtLeast(range.startMs)
        } else {
            (range.startMs - 2_000L).coerceAtLeast(0L)
        }
        player.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(target)
        editorViewModel.setPlayhead(target)
        player.play()
    }

    val meta = metadataState.metadata
    val userRotation = exportState.rotationDegrees.mod(360)
    val videoAspect = remember(meta?.displayWidth, meta?.displayHeight) {
        val w = meta?.displayWidth?.toFloat()
        val h = meta?.displayHeight?.toFloat()
        if (w != null && h != null && w > 0f && h > 0f) (w / h).coerceIn(0.56f, 2.2f) else 16f / 9f
    }
    val rotatedContainerAspect = if (userRotation == 90 || userRotation == 270) (1f / videoAspect).coerceIn(0.56f, 2.2f) else videoAspect
    val maxPreviewHeight = if (isExpandedPreview) 390.dp else 224.dp

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. PINNED VIDEO PREVIEW with live TextureView rotation support
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 156.dp, max = maxPreviewHeight)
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
                                    Text("🎵", style = MaterialTheme.typography.headlineLarge)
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
                    val fitScale = if (userRotation == 90 || userRotation == 270) {
                        minOf(videoAspect, 1f / videoAspect)
                    } else 1f
                    AndroidView(
                        modifier = Modifier
                            .aspectRatio(videoAspect)
                            .graphicsLayer {
                                rotationZ = userRotation.toFloat()
                                scaleX = fitScale
                                scaleY = fitScale
                            },
                        factory = { viewContext ->
                            TextureView(viewContext).also { tv ->
                                tv.tag = player
                                player.setVideoTextureView(tv)
                            }
                        },
                        update = { tv ->
                            if (tv.tag !== player) {
                                tv.tag = player
                                player.setVideoTextureView(tv)
                            }
                        },
                        onRelease = { tv ->
                            tv.tag = null
                            player.clearVideoTextureView(tv)
                        }
                    )
                }
            }
            // Playhead timecode pill (whole seconds only, no milliseconds)
            Surface(
                Modifier.align(Alignment.TopStart).padding(10.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.68f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                val rotTag = if (userRotation != 0) "  ·  ↻$userRotation°" else ""
                Text(
                    "${Timecode.formatSeconds(editorState.playheadMs)} / ${Timecode.formatSeconds(durationMs)}$rotTag",
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Surface(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .clickable { isExpandedPreview = !isExpandedPreview },
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.68f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Text(
                    if (isExpandedPreview) "Compact" else "Expand",
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }

        // 2. COMPACT TRANSPORT BAR
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = {
                    if (player.isPlaying) {
                        player.pause()
                    } else if (selection != null) {
                        if (editorState.trimMode == TrimMode.KEEP_SELECTION) {
                            val resumeTarget = if (editorState.playheadMs >= selection.endMs - 50L || editorState.playheadMs < selection.startMs) {
                                selection.startMs
                            } else {
                                editorState.playheadMs
                            }
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(resumeTarget.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L)))
                            editorViewModel.setPlayhead(resumeTarget)
                            player.play()
                        } else if (selection.startMs > 0L || selection.endMs < durationMs) {
                            val resumeTarget = if (editorState.playheadMs in selection.startMs until selection.endMs) {
                                if (selection.endMs < durationMs) selection.endMs else 0L
                            } else {
                                editorState.playheadMs
                            }
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(resumeTarget.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L)))
                            editorViewModel.setPlayhead(resumeTarget)
                            player.play()
                        }
                    }
                },
                enabled = selection != null,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(if (isPlaying) "Ⅱ Pause" else "▶ Play", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = editorViewModel::toggleLooping,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                border = BorderStroke(1.dp, if (editorState.isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Text(
                    if (editorState.isLooping) "Loop" else "Once",
                    color = if (editorState.isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = editorViewModel::cyclePlaybackSpeed,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
            ) {
                val speedLabel = if (editorState.playbackSpeed == 1f) "1x" else "${editorState.playbackSpeed}x"
                Text(speedLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            OutlinedButton(
                onClick = editorViewModel::toggleMutePreview,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                border = BorderStroke(1.dp, if (editorState.isMutedPreview) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Text(
                    if (editorState.isMutedPreview) "Muted" else "Sound",
                    color = if (editorState.isMutedPreview) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = { previewEndingOrSplice() },
                enabled = selection != null,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Text(
                    if (editorState.trimMode == TrimMode.KEEP_SELECTION) "End 2s" else "Splice",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 3. CLEAN SCROLLABLE WORKSPACE
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SourceMetadata(metadataState, playbackState)

            if (selection != null && durationMs > 0L) {
                // Mode toggle + Undo + Reset
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = editorState.trimMode == TrimMode.KEEP_SELECTION,
                            onClick = { editorViewModel.setTrimMode(TrimMode.KEEP_SELECTION) },
                            label = { Text("Keep range") }
                        )
                        FilterChip(
                            selected = editorState.trimMode == TrimMode.REMOVE_SELECTION,
                            onClick = { editorViewModel.setTrimMode(TrimMode.REMOVE_SELECTION) },
                            label = { Text("Cut out") }
                        )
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
                    playheadMs = editorState.playheadMs,
                    trimMode = editorState.trimMode,
                    cuts = editorState.activeCuts,
                    windowStartMs = editorState.windowStartMs,
                    windowEndMs = editorState.effectiveWindowEndMs,
                    zoomLevel = editorState.zoomLevel,
                    thumbnails = metadataState.thumbnails,
                    audioAmplitudes = metadataState.audioAmplitudes,
                    keyframesMs = exportState.keyframesMs,
                    snapToKeyframes = !exportState.requiresReencode,
                    onDragStart = editorViewModel::recordUndoSnapshot,
                    onStartChange = { ms -> editorViewModel.setStart(ms, recordUndo = false) },
                    onEndChange = { ms -> editorViewModel.setEnd(ms, recordUndo = false) },
                    onSeek = { target -> seekToPosition(target, exact = false) },
                    onZoomChange = editorViewModel::setZoomWindow
                )

                // Primary Cut Actions: Set IN / Set OUT + Frame Step
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { setInToPreviewPosition() },
                        enabled = editorState.playheadMs < selection.endMs,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text(if (editorState.trimMode == TrimMode.KEEP_SELECTION) "Set IN here" else "Set cut start") }
                    OutlinedButton(
                        onClick = { setEndToPreviewPosition() },
                        enabled = editorState.playheadMs > selection.startMs,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text(if (editorState.trimMode == TrimMode.KEEP_SELECTION) "Set OUT here" else "Set cut end") }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { stepFrame(-1) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("‹ Prev frame", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                    OutlinedButton(
                        onClick = { stepFrame(1) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Next frame ›", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                }

                // Parts to Remove Card (displayed above Fine controls)
                AnimatedVisibility(visible = editorState.trimMode == TrimMode.REMOVE_SELECTION) {
                    PartsToRemoveCard(
                        cuts = editorState.cuts,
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
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showFineControls = !showFineControls }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    "Fine controls & timestamps",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${Timecode.formatCompact(selection.startMs)} → ${Timecode.formatCompact(selection.endMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                if (showFineControls) "Hide ▲" else "Show ▼",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        AnimatedVisibility(visible = showFineControls) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
                                val stepLabel = formatStepLabel(editorState.nudgeStepMs)
                                BoundaryNudgeRow(
                                    label = if (editorState.trimMode == TrimMode.KEEP_SELECTION) "IN" else "Cut start",
                                    stepLabel = stepLabel,
                                    minusEnabled = selection.startMs > 0L,
                                    plusEnabled = selection.startMs < selection.endMs - 1L,
                                    onMinus = { adjustStartBoundary(-editorState.nudgeStepMs) },
                                    onPlus = { adjustStartBoundary(editorState.nudgeStepMs) }
                                )
                                BoundaryNudgeRow(
                                    label = if (editorState.trimMode == TrimMode.KEEP_SELECTION) "OUT" else "Cut end",
                                    stepLabel = stepLabel,
                                    minusEnabled = selection.endMs > selection.startMs + 1L,
                                    plusEnabled = selection.endMs < durationMs,
                                    onMinus = { adjustEndBoundary(-editorState.nudgeStepMs) },
                                    onPlus = { adjustEndBoundary(editorState.nudgeStepMs) }
                                )
                                BoundaryNudgeRow(
                                    label = "Preview",
                                    stepLabel = stepLabel,
                                    minusEnabled = if (editorState.trimMode == TrimMode.KEEP_SELECTION) {
                                        editorState.playheadMs > selection.startMs
                                    } else {
                                        editorState.playheadMs > 0L
                                    },
                                    plusEnabled = if (editorState.trimMode == TrimMode.KEEP_SELECTION) {
                                        editorState.playheadMs < selection.endMs
                                    } else {
                                        editorState.playheadMs < durationMs - 1L
                                    },
                                    onMinus = { seekToPosition(editorState.playheadMs - editorState.nudgeStepMs) },
                                    onPlus = { seekToPosition(editorState.playheadMs + editorState.nudgeStepMs) }
                                )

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

                                if (metadataState.thumbnails.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    ThumbnailStrip(
                                        state = metadataState,
                                        onThumbnailTap = { timestampMs -> seekToPosition(timestampMs, exact = false) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Clean Export Panel (Fast Copy default + one-tap Save to Movies/CutIt + collapsible More options)
                ExportPanel(
                    state = exportState,
                    selection = selection,
                    trimMode = editorState.trimMode,
                    exportedDurationMs = editorState.exportedDurationMs,
                    metadata = metadataState.metadata,
                    viewModel = exportViewModel,
                    onQuickExport = onQuickExport,
                    onChooseOutput = onChooseOutput
                )
            }

            RecentExports(
                items = exportState.history,
                onOpen = onOpenExport,
                onShare = onShareExport,
                onCancel = exportViewModel::cancelHistoryExport,
                onRemove = exportViewModel::removeHistoryItem,
                onClearFinished = exportViewModel::clearFinishedHistory
            )

            PrivacyFooter()
        }
    }
}
