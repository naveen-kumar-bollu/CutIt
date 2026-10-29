package com.cutit.videocutter.ui.home

import android.net.Uri
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.WorkManager
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import com.cutit.videocutter.ui.editor.EditorViewModel
import com.cutit.videocutter.ui.editor.EditorUiState
import com.cutit.videocutter.ui.editor.TrimEditor
import com.cutit.videocutter.data.repository.DefaultVideoMetadataRepository
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.ui.editor.VideoMetadataViewModel
import com.cutit.videocutter.ui.editor.VideoMetadataViewModelFactory
import com.cutit.videocutter.ui.editor.VideoMetadataUiState
import com.cutit.videocutter.media.engine.FfmpegVideoEngine
import com.cutit.videocutter.ui.export.ExportViewModel
import com.cutit.videocutter.ui.export.ExportViewModelFactory
import com.cutit.videocutter.ui.export.ExportUiState
import com.cutit.videocutter.ui.export.ExportPanel
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.ui.components.ClipRangeControl
import com.cutit.videocutter.domain.timecode.Timecode
import kotlinx.coroutines.delay
import kotlin.math.roundToLong
import com.cutit.videocutter.ui.theme.CutItBackground
import com.cutit.videocutter.ui.theme.CutItLime
import com.cutit.videocutter.ui.theme.CutItSurfaceHigh
import com.cutit.videocutter.R

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    var videoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingOutputContainer by remember { mutableStateOf<OutputContainer?>(null) }
    val editorViewModel: EditorViewModel = viewModel()
    val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()
    val metadataRepository = remember(context) { DefaultVideoMetadataRepository(context.applicationContext) }
    val metadataFactory = remember(metadataRepository) { VideoMetadataViewModelFactory(metadataRepository) }
    val metadataViewModel: VideoMetadataViewModel = viewModel(factory = metadataFactory)
    val metadataState by metadataViewModel.uiState.collectAsStateWithLifecycle()
    val videoEngine = remember(context) { FfmpegVideoEngine(context.applicationContext) }
    val workManager = remember(context) { WorkManager.getInstance(context.applicationContext) }
    val exportHistoryRepository = remember(context) { ExportHistoryRepository(context.applicationContext) }
    val exportFactory = remember(videoEngine, workManager, exportHistoryRepository) {
        ExportViewModelFactory(videoEngine, workManager, exportHistoryRepository)
    }
    val exportViewModel: ExportViewModel = viewModel(factory = exportFactory)
    val exportState by exportViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(videoUri) {
        if (videoUri != null) {
            editorViewModel.resetForMedia()
            metadataViewModel.load(videoUri!!)
            exportViewModel.load(videoUri!!)
        }
    }
    LaunchedEffect(videoUri, metadataState.metadata, editorState.selection) {
        val uri = videoUri
        val selection = editorState.selection
        if (uri != null && metadataState.metadata != null && selection != null) {
            metadataViewModel.loadThumbnailsForRange(uri, selection.startMs, selection.endMs)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            videoUri = uri
        }
    }
    val onOutputPicked: (Uri?) -> Unit = { uri ->
        val selection = editorState.selection
        if (uri != null && selection != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            exportViewModel.startExport(selection, uri)
        }
    }
    val mp4OutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4"), onOutputPicked)
    val mkvOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/x-matroska"), onOutputPicked)
    val movOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/quicktime"), onOutputPicked)
    val webmOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/webm"), onOutputPicked)
    val launchOutputPicker: (OutputContainer) -> Unit = { container ->
        val filename = "CutIt_trim.${container.extension}"
        when (container) {
            OutputContainer.MP4 -> mp4OutputPicker.launch(filename)
            OutputContainer.MKV -> mkvOutputPicker.launch(filename)
            OutputContainer.MOV -> movOutputPicker.launch(filename)
            OutputContainer.WEBM -> webmOutputPicker.launch(filename)
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingOutputContainer?.let { container ->
            if (!granted) {
                android.widget.Toast.makeText(context, "Notifications are off. Keep CutIt open to monitor this export.", android.widget.Toast.LENGTH_LONG).show()
            }
            launchOutputPicker(container)
        }
        pendingOutputContainer = null
    }
    val chooseOutput: (OutputContainer) -> Unit = { container ->
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            pendingOutputContainer = container
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else launchOutputPicker(container)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(CutItBackground, Color(0xFF0C1017), CutItBackground)))
                .verticalScroll(rememberScrollState())
                .padding(WindowInsets.safeDrawing.asPaddingValues())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(CutItLime),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.cutit_mascot),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(1.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("CutIt", style = MaterialTheme.typography.titleLarge, letterSpacing = 0.2.sp)
                        Text("VIDEO CUTTER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.5.sp)
                    }
                }
            }

            if (videoUri != null) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Trim your video", style = MaterialTheme.typography.headlineMedium)
                    Text("Choose the part you want to keep and export.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("video/*")) },
                        enabled = !exportState.isExporting,
                        modifier = Modifier.align(Alignment.End),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CutItSurfaceHigh)
                    ) { Text("Try another", color = CutItLime) }
                }
                VideoPreview(
                    videoUri = videoUri!!,
                    editorState = editorState,
                    metadataState = metadataState,
                    editorViewModel = editorViewModel,
                    exportState = exportState,
                    exportViewModel = exportViewModel,
                    onChooseOutput = chooseOutput
                )
            } else {
                EmptyPreview(onClick = { picker.launch(arrayOf("video/*")) })
            }

            RecentExports(
                items = exportState.history,
                onOpen = { item ->
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(item.outputUri), item.container.mimeType)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        )
                    }.onFailure {
                        android.widget.Toast.makeText(context, "No app could open this export", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onCancel = exportViewModel::cancelHistoryExport
            )

            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center) {
                Text("PRIVATE BY DESIGN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.4.sp)
                Text("  ·  ", color = CutItLime)
                Text("ALL PROCESSING STAYS ON DEVICE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.1.sp)
            }
        }
    }
}

@Composable
private fun RecentExports(
    items: List<ExportHistoryItem>,
    onOpen: (ExportHistoryItem) -> Unit,
    onCancel: (ExportHistoryItem) -> Unit
) {
    if (items.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Recent exports", style = MaterialTheme.typography.titleMedium)
                    Text("Saved on this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${items.size}", style = MaterialTheme.typography.labelLarge, color = CutItLime)
            }
            items.take(5).forEach { item ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${item.container.name} · ${item.mode.name.replace('_', ' ').lowercase()}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            when (item.status) {
                                ExportHistoryItem.STATUS_COMPLETE -> "Complete"
                                ExportHistoryItem.STATUS_FAILED -> item.message ?: "Failed"
                                ExportHistoryItem.STATUS_CANCELLED -> "Cancelled"
                                ExportHistoryItem.STATUS_RUNNING -> "Exporting · ${item.progress}%"
                                else -> item.message ?: "Queued"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.status == ExportHistoryItem.STATUS_FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.status == ExportHistoryItem.STATUS_COMPLETE) {
                        OutlinedButton(onClick = { onOpen(item) }, shape = RoundedCornerShape(12.dp)) { Text("Open") }
                    } else if (item.isActive) {
                        OutlinedButton(onClick = { onCancel(item) }, shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPreview(onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(0.92f)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF17212A), Color(0xFF10151E), Color(0xFF1D1A29))))
    ) {
        Box(Modifier.fillMaxSize().padding(22.dp)) {
            Text("01 / EDIT", style = MaterialTheme.typography.labelMedium, color = CutItLime, letterSpacing = 1.5.sp)
            Box(
                Modifier.align(Alignment.Center).size(144.dp).clip(RoundedCornerShape(38.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF28374A), Color(0xFF1C2431)))),
                contentAlignment = Alignment.Center
            ) {
                Text("▶", style = MaterialTheme.typography.displaySmall, color = CutItLime)
            }
            Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Make the cut\nthat matters.", style = MaterialTheme.typography.displaySmall)
                Text("Fast, frame-aware video trimming.\nYour source never leaves this device.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                Button(
                    onClick = onClick,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CutItLime, contentColor = Color(0xFF10140C)),
                    modifier = Modifier.padding(top = 5.dp)
                ) {
                    Text("＋   Open a video", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                }
            }
        }
    }
}

@Composable
private fun VideoPreview(
    videoUri: Uri,
    editorState: EditorUiState,
    metadataState: VideoMetadataUiState,
    editorViewModel: EditorViewModel,
    exportState: ExportUiState,
    exportViewModel: ExportViewModel,
    onChooseOutput: (OutputContainer) -> Unit
) {
    val context = LocalContext.current
    var durationMs by remember(videoUri) { mutableLongStateOf(0L) }
    var playbackState by remember(videoUri) { mutableStateOf("Loading video…") }
    var isPlaying by remember(videoUri) { mutableStateOf(false) }
    val player = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                    isPlaying = isPlayingNow
                }

                override fun onPlaybackStateChanged(state: Int) {
                    playbackState = when (state) {
                        Player.STATE_BUFFERING -> "Loading video…"
                        Player.STATE_READY -> "Ready to preview"
                        Player.STATE_ENDED -> "Playback finished"
                        else -> "Preparing preview"
                    }
                    if (state == Player.STATE_READY) {
                        durationMs = duration.coerceAtLeast(0L)
                        editorViewModel.setDuration(durationMs)
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    playbackState = "This video could not be played by this device."
                }
            })
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, editorState.selection?.startMs, durationMs) {
        val startMs = editorState.selection?.startMs ?: return@LaunchedEffect
        if (durationMs <= 0L) return@LaunchedEffect
        val resumePlayback = player.isPlaying
        player.seekTo(startMs)
        editorViewModel.setPlayhead(startMs)
        if (resumePlayback) player.play()
    }
    LaunchedEffect(player, editorState.selection?.startMs, editorState.selection?.endMs) {
        val selectedRange = editorState.selection
        while (true) {
            val position = player.currentPosition
            if (selectedRange != null && player.isPlaying && position !in selectedRange.startMs until selectedRange.endMs) {
                if (player.isPlaying) player.pause()
                player.seekTo(selectedRange.startMs)
                editorViewModel.setPlayhead(selectedRange.startMs)
            } else {
                editorViewModel.setPlayhead(position)
            }
            delay(60L)
        }
    }

    val selection = editorState.selection

    fun seekWithinClip(targetMs: Long) {
        val range = selection ?: return
        val target = targetMs.coerceIn(range.startMs, (range.endMs - 1L).coerceAtLeast(range.startMs))
        player.seekTo(target)
    }

    fun stepFrame(direction: Int) {
        val range = selection ?: return
        val frameRate = player.currentTracks.groups.firstNotNullOfOrNull { group ->
            if (group.type == C.TRACK_TYPE_VIDEO && group.length > 0) {
                group.getTrackFormat(0).frameRate.takeIf { it.isFinite() && it > 0f }
            } else null
        } ?: 30f
        val frameDurationMs = (1_000f / frameRate).roundToLong().coerceAtLeast(1L)
        val maximumPosition = (range.endMs - 1L).coerceAtLeast(range.startMs)
        player.pause()
        player.setSeekParameters(SeekParameters.EXACT)
        seekWithinClip((player.currentPosition + direction * frameDurationMs).coerceIn(range.startMs, maximumPosition))
    }

    fun adjustStartBoundary(deltaMs: Long) {
        val range = selection ?: return
        val newStart = (range.startMs + deltaMs).coerceIn(0L, range.endMs - 1L)
        if (newStart != range.startMs) {
            val resumePlayback = player.isPlaying
            player.pause()
            editorViewModel.setStart(newStart)
            player.seekTo(newStart)
            if (resumePlayback) player.play()
        }
    }

    fun adjustEndBoundary(deltaMs: Long) {
        val range = selection ?: return
        val newEnd = (range.endMs + deltaMs).coerceIn(range.startMs + 1L, durationMs)
        if (newEnd != range.endMs) {
            val resumePlayback = player.isPlaying
            editorViewModel.setEnd(newEnd)
            if (player.currentPosition >= newEnd) {
                player.pause()
                player.seekTo(newEnd - 1L)
                if (resumePlayback) player.play()
            }
        }
    }

    fun seekPreviewBy(deltaMs: Long) {
        if (durationMs <= 0L) return
        val target = (editorState.playheadMs + deltaMs).coerceIn(0L, durationMs - 1L)
        player.pause()
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        player.seekTo(target)
        editorViewModel.setPlayhead(target)
    }

    fun setEndToPreviewPosition() {
        val range = selection ?: return
        val previewPosition = editorState.playheadMs.coerceIn(0L, durationMs)
        if (previewPosition > range.startMs) {
            editorViewModel.setEnd(previewPosition)
            player.pause()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp))
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = player
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                update = { it.player = player }
            )
            Surface(
                Modifier.align(Alignment.TopStart).padding(12.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.64f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            ) {
                Text("PREVIEW", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = CutItLime, letterSpacing = 1.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(playbackState.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
            if (durationMs > 0L) Text("SOURCE  ${formatDuration(durationMs)}", style = MaterialTheme.typography.labelMedium, color = CutItLime)
        }
        SourceMetadata(metadataState)
        if (selection != null && durationMs > 0L) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Clip range", style = MaterialTheme.typography.titleMedium)
                    Text("${Timecode.format(selection.durationMs)} selected", style = MaterialTheme.typography.labelMedium, color = CutItLime)
                }
                Text(
                    "Drag IN and OUT to choose what to keep. Tap or drag the timeline to preview anywhere in the source.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ClipRangeControl(
                durationMs = durationMs,
                selection = selection,
                playheadMs = editorState.playheadMs,
                onStartChange = editorViewModel::setStart,
                onEndChange = editorViewModel::setEnd,
                onSeek = { target ->
                    player.pause()
                    player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                    player.seekTo(target.coerceIn(0L, durationMs))
                    editorViewModel.setPlayhead(target.coerceIn(0L, durationMs))
                }
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BoundaryNudgeRow(
                label = "IN boundary",
                minusEnabled = selection != null && selection.startMs > 0L,
                plusEnabled = selection != null && selection.startMs < selection.endMs - 1L,
                onMinus = { adjustStartBoundary(-5_000L) },
                onPlus = { adjustStartBoundary(5_000L) }
            )
            BoundaryNudgeRow(
                label = "OUT boundary",
                minusEnabled = selection != null && selection.endMs > selection.startMs + 1L,
                plusEnabled = selection != null && selection.endMs < durationMs,
                onMinus = { adjustEndBoundary(-5_000L) },
                onPlus = { adjustEndBoundary(5_000L) }
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("PREVIEW POSITION", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Timecode.format(editorState.playheadMs), style = MaterialTheme.typography.labelMedium, color = CutItLime)
            }
            Text(
                "Move through the source, then set OUT at the preview position.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { seekPreviewBy(-5_000L) },
                    enabled = editorState.playheadMs > 0L,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("−5 sec") }
                FilledTonalButton(
                    onClick = {
                        if (player.isPlaying) player.pause()
                        else {
                            if (selection != null && player.currentPosition !in selection.startMs until selection.endMs) {
                                player.seekTo(selection.startMs)
                            }
                            player.play()
                        }
                    },
                    enabled = selection != null,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CutItLime, contentColor = Color(0xFF10140C)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1.2f)
                ) { Text(if (isPlaying) "Ⅱ PAUSE" else "▶ PLAY", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
                OutlinedButton(
                    onClick = { seekPreviewBy(5_000L) },
                    enabled = editorState.playheadMs < durationMs - 1L,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("+5 sec") }
            }
            OutlinedButton(
                onClick = { setEndToPreviewPosition() },
                enabled = selection != null && editorState.playheadMs > selection.startMs,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Set OUT here") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { stepFrame(-1) },
                enabled = selection != null,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("‹ PREVIOUS FRAME", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { stepFrame(1) },
                enabled = selection != null,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("NEXT FRAME ›", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
            }
        }
        if (selection != null && editorState.durationMs > 0L) {
            TrimEditor(
                selection = selection,
                startError = editorState.startError,
                endError = editorState.endError,
                onCommitStart = editorViewModel::commitStartTimecode,
                onCommitEnd = editorViewModel::commitEndTimecode
            )
            ThumbnailStrip(metadataState)
            ExportPanel(
                state = exportState,
                selection = selection,
                viewModel = exportViewModel,
                onChooseOutput = onChooseOutput
            )
        }
    }
}

@Composable
private fun BoundaryNudgeRow(
    label: String,
    minusEnabled: Boolean,
    plusEnabled: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = CutItLime,
            maxLines = 1,
            softWrap = false
        )
        OutlinedButton(
            onClick = onMinus,
            enabled = minusEnabled,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f)
        ) { Text("−5 sec", maxLines = 1, softWrap = false) }
        OutlinedButton(
            onClick = onPlus,
            enabled = plusEnabled,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f)
        ) { Text("+5 sec", maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun SourceMetadata(state: VideoMetadataUiState) {
    val metadata = state.metadata
    if (metadata == null && !state.isLoading && state.error == null) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Source video", style = MaterialTheme.typography.titleSmall)
            when {
                state.isLoading -> Text("Reading video details…", style = MaterialTheme.typography.bodySmall)
                state.error != null -> Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                metadata != null -> {
                    val resolution = if (metadata.displayWidth != null && metadata.displayHeight != null) {
                        "${metadata.displayWidth} × ${metadata.displayHeight}"
                    } else "Resolution unavailable"
                    Text(
                        listOfNotNull(resolution, metadata.mimeType, metadata.bitrateBitsPerSecond?.let { "%.1f Mbps".format(it / 1_000_000.0) })
                            .joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ThumbnailStrip(state: VideoMetadataUiState) {
    when {
        state.isLoadingThumbnails -> Text("Generating timeline thumbnails…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.thumbnails.isNotEmpty() -> Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.thumbnails.forEach { thumbnail ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Image(
                        bitmap = thumbnail.bitmap.asImageBitmap(),
                        contentDescription = "Video frame at ${formatDuration(thumbnail.positionMs)}",
                        modifier = Modifier.size(width = 96.dp, height = 56.dp).clip(RoundedCornerShape(6.dp))
                    )
                    Text(formatDuration(thumbnail.positionMs), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        state.metadata != null -> Text("Timeline thumbnails are unavailable for this video.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000L
    return "%02d:%02d:%02d".format(totalSeconds / 3_600L, (totalSeconds / 60L) % 60L, totalSeconds % 60L)
}
