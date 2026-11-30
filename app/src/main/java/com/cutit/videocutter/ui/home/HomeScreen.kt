package com.cutit.videocutter.ui.home

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import com.cutit.videocutter.data.storage.MediaPickerIntents
import com.cutit.videocutter.data.repository.DefaultVideoMetadataRepository
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ExtraClipItem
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
import com.cutit.videocutter.ui.editor.VideoWorkspace
import com.cutit.videocutter.ui.export.ExportPanel
import com.cutit.videocutter.ui.export.ExportUiState
import com.cutit.videocutter.ui.export.ExportViewModel
import com.cutit.videocutter.ui.export.ExportViewModelFactory
import com.cutit.videocutter.ui.export.HistoryDialog
import com.cutit.videocutter.ui.export.formatFileSize
import com.cutit.videocutter.ui.export.openExportedMedia
import com.cutit.videocutter.ui.export.shareExportedMedia

import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToLong

@Composable
fun HomeScreen(
    incomingVideoUri: Uri? = null,
    onIncomingVideoConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    var videoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var promotedMergeTail by remember { mutableStateOf<List<ExtraClipItem>?>(null) }
    var pendingOutputContainer by remember { mutableStateOf<OutputContainer?>(null) }
    var pendingUseDirectSave by remember { mutableStateOf(false) }
    var pendingOutputName by remember { mutableStateOf<String?>(null) }
    var hasAskedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    var showHistoryDialog by rememberSaveable { mutableStateOf(false) }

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

    LaunchedEffect(incomingVideoUri) {
        if (incomingVideoUri != null) {
            videoUri = incomingVideoUri
            onIncomingVideoConsumed()
        }
    }

    LaunchedEffect(videoUri) {
        if (videoUri != null) {
            editorViewModel.resetForMedia()
            promotedMergeTail?.let { remainingClips ->
                editorViewModel.setExtraClipsAfterPrimaryPromotion(remainingClips)
                promotedMergeTail = null
            }
            metadataViewModel.load(videoUri!!)
            exportViewModel.load(videoUri!!)
        }
    }

    LaunchedEffect(videoUri, metadataState.metadata, editorState.windowStartMs, editorState.effectiveWindowEndMs) {
        val uri = videoUri
        val meta = metadataState.metadata
        val winEnd = editorState.effectiveWindowEndMs
        if (uri != null && meta != null && winEnd > editorState.windowStartMs) {
            metadataViewModel.loadThumbnailsForRange(uri, editorState.windowStartMs, winEnd)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            // PickVisualMedia grants temporary read access, but we persist it if possible just in case.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            videoUri = uri
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        videoUri = uri
    }

    val fallbackVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        videoUri = uri
    }

    val onOutputPicked: (Uri?) -> Unit = { uri ->
        val selection = editorState.selection
        if (uri != null && selection != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            exportViewModel.startExport(
                selection = selection,
                outputUri = uri,
                trimMode = editorState.trimMode,
                exportDurationMs = editorState.exportedDurationMs,
                outputDisplayName = pendingOutputName,
                cuts = editorState.activeCuts,
                cropRect = editorState.cropRect,
                canvasAspectRatio = editorState.canvasAspectRatio,
                playbackSpeed = editorState.exportPlaybackSpeed,
                isReversed = editorState.isReversed,
                externalAudio = editorState.externalAudio,
                extraInputUris = editorState.extraClips.map { it.uri }
            )
        }
        pendingOutputName = null
    }

    val mp4OutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4"), onOutputPicked)
    val mkvOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/x-matroska"), onOutputPicked)
    val movOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/quicktime"), onOutputPicked)
    val webmOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/webm"), onOutputPicked)
    val mp3OutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mpeg"), onOutputPicked)
    val wavOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-wav"), onOutputPicked)
    val m4aOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4"), onOutputPicked)
    val aacOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/aac"), onOutputPicked)
    val oggOutputPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/ogg"), onOutputPicked)

    val launchOutputPicker: (OutputContainer) -> Unit = { container ->
        val filename = exportViewModel.suggestOutputFilename(
            sourceDisplayName = metadataState.metadata?.displayName,
            selection = editorState.selection,
            trimMode = editorState.trimMode,
            container = container
        )
        pendingOutputName = filename
        when (container) {
            OutputContainer.MP4 -> mp4OutputPicker.launch(filename)
            OutputContainer.MKV -> mkvOutputPicker.launch(filename)
            OutputContainer.MOV -> movOutputPicker.launch(filename)
            OutputContainer.WEBM -> webmOutputPicker.launch(filename)
            OutputContainer.MP3 -> mp3OutputPicker.launch(filename)
            OutputContainer.WAV -> wavOutputPicker.launch(filename)
            OutputContainer.M4A -> m4aOutputPicker.launch(filename)
            OutputContainer.AAC -> aacOutputPicker.launch(filename)
            OutputContainer.OGG -> oggOutputPicker.launch(filename)
        }
    }

    val launchDirectSave: (OutputContainer) -> Unit = { container ->
        val selection = editorState.selection
        if (selection != null) {
            val filename = exportViewModel.suggestOutputFilename(
                sourceDisplayName = metadataState.metadata?.displayName,
                selection = selection,
                trimMode = editorState.trimMode,
                container = container
            )
            val directUri = MediaStoreOutputHelper.createOutputUri(context, filename, container)
            if (directUri != null) {
                exportViewModel.startExport(
                    selection = selection,
                    outputUri = directUri,
                    trimMode = editorState.trimMode,
                    exportDurationMs = editorState.exportedDurationMs,
                    outputDisplayName = filename,
                    cuts = editorState.activeCuts,
                    cropRect = editorState.cropRect,
                    canvasAspectRatio = editorState.canvasAspectRatio,
                    playbackSpeed = editorState.exportPlaybackSpeed,
                    isReversed = editorState.isReversed,
                    externalAudio = editorState.externalAudio,
                    extraInputUris = editorState.extraClips.map { it.uri }
                )
            } else {
                Toast.makeText(
                    context,
                    "Could not create the default Videos/Music destination. Use ‘Save to another folder’ to choose a location.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingOutputContainer?.let { container ->
            if (pendingUseDirectSave) launchDirectSave(container) else launchOutputPicker(container)
        }
        pendingOutputContainer = null
        pendingUseDirectSave = false
    }

    fun requestExport(container: OutputContainer, directSave: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            !hasAskedNotificationPermission &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            hasAskedNotificationPermission = true
            pendingOutputContainer = container
            pendingUseDirectSave = directSave
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else if (directSave) {
            launchDirectSave(container)
        } else {
            launchOutputPicker(container)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(WindowInsets.safeDrawing.asPaddingValues())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    ) {
                        Image(
                            painter = painterResource(R.drawable.cutit_mascot),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(2.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("CutIt", style = MaterialTheme.typography.titleLarge, letterSpacing = 0.2.sp)
                        Text(
                            "VIDEO CUTTER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            letterSpacing = 1.4.sp
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (videoUri == null) {
                        OutlinedButton(
                            onClick = { showHistoryDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("🕒", style = MaterialTheme.typography.labelLarge)
                                if (exportState.history.isNotEmpty()) {
                                    Text("History (${exportState.history.size})", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { fallbackVideoPicker.launch(MediaPickerIntents.media()) },
                            enabled = !exportState.isExporting,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("Change media", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }

            AnimatedVisibility(visible = showHistoryDialog) {
                HistoryDialog(
                    items = exportState.history,
                    onDismiss = { showHistoryDialog = false },
                    onOpen = { item -> openExportedMedia(context, item) },
                    onShare = { item -> shareExportedMedia(context, item) },
                    onCancel = exportViewModel::cancelHistoryExport,
                    onRemove = exportViewModel::removeHistoryItem,
                    onClearFinished = exportViewModel::clearFinishedHistory
                )
            }

            Crossfade(
                targetState = videoUri != null,
                animationSpec = tween(400),
                label = "Workspace vs Empty"
            ) { isVideoLoaded ->
                if (isVideoLoaded) {
                    VideoWorkspace(
                        videoUri = videoUri!!,
                        editorState = editorState,
                        metadataState = metadataState,
                        editorViewModel = editorViewModel,
                        exportState = exportState,
                        exportViewModel = exportViewModel,
                        onQuickExport = { container -> requestExport(container, directSave = true) },
                        onChooseOutput = { container -> requestExport(container, directSave = false) },
                        onOpenExport = { item -> openExportedMedia(context, item) },
                        onShareExport = { item -> shareExportedMedia(context, item) },
                        onRemovePrimaryClip = {
                            val clips = editorState.extraClips
                            val nextPrimary = clips.firstOrNull()
                            if (nextPrimary != null) {
                                promotedMergeTail = clips.drop(1)
                                videoUri = Uri.parse(nextPrimary.uri)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EmptyPreview(
                                onSelectVideo = {
                                    runCatching {
                                        fallbackVideoPicker.launch(MediaPickerIntents.video())
                                    }.onFailure {
                                        videoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                    }
                                },
                                onSelectAudio = { audioPicker.launch(MediaPickerIntents.audio()) }
                            )
                            FeatureHighlights()
                            PrivacyFooter()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PrivacyFooter() {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "PRIVATE BY DESIGN",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.3.sp,
            textAlign = TextAlign.Center
        )
        Text(
            "ALL PROCESSING STAYS ON DEVICE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.0.sp,
            textAlign = TextAlign.Center
        )
        androidx.compose.material3.TextButton(onClick = {
            context.startActivity(Intent(context, com.google.android.gms.oss.licenses.OssLicensesMenuActivity::class.java))
        }) {
            Text("Open Source Licenses", style = MaterialTheme.typography.labelMedium)
        }
        Text(
            "v${com.cutit.videocutter.BuildConfig.VERSION_NAME} (${com.cutit.videocutter.BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EmptyPreview(
    onSelectVideo: () -> Unit,
    onSelectAudio: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                modifier = Modifier.size(72.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("🎬", style = MaterialTheme.typography.headlineMedium)
                }
            }
            Text(
                "Select Media to Cut",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSelectVideo,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎬", style = MaterialTheme.typography.titleMedium)
                        Text("Select Video File", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FilledTonalButton(
                    onClick = onSelectAudio,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎵", style = MaterialTheme.typography.titleMedium)
                        Text("Select Audio File", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureHighlights() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "KEY FEATURES",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        )
        FeatureCard(
            icon = "⚡",
            title = "Lossless Speed",
            desc = "Instant trim without re-encoding quality loss"
        )
        FeatureCard(
            icon = "🔒",
            title = "100% Private",
            desc = "Zero cloud upload, runs fully on device"
        )
        FeatureCard(
            icon = "🎞️",
            title = "Multi-Format",
            desc = "MP4, MKV, MOV, WEBM & M4A exports"
        )
    }
}

@Composable
private fun FeatureCard(
    icon: String,
    title: String,
    desc: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(icon, style = MaterialTheme.typography.titleMedium)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
