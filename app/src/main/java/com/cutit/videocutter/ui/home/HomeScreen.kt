package com.cutit.videocutter.ui.home

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.NavigationDrawerItem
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.cutit.videocutter.R
import com.cutit.videocutter.CutItApplication
import com.cutit.videocutter.data.media.MediaStoreOutputHelper
import com.cutit.videocutter.data.media.RingtoneHelper
import com.cutit.videocutter.data.media.RingtoneTarget
import com.cutit.videocutter.data.storage.MediaPickerIntents
import com.cutit.videocutter.data.repository.VideoMetadataRepository
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.ui.components.ClipRangeControl
import com.cutit.videocutter.ui.editor.EditorUiState
import com.cutit.videocutter.ui.editor.EditorViewModel
import com.cutit.videocutter.ui.editor.TrimEditor
import com.cutit.videocutter.ui.editor.VideoMetadataUiState
import com.cutit.videocutter.ui.editor.VideoMetadataViewModel
import com.cutit.videocutter.ui.editor.VideoMetadataViewModelFactory
import com.cutit.videocutter.ui.editor.VideoWorkspace
import com.cutit.videocutter.ui.export.RecentExports
import com.cutit.videocutter.ui.export.ExportPanel
import com.cutit.videocutter.ui.export.ExportUiState
import com.cutit.videocutter.ui.export.ExportViewModel
import com.cutit.videocutter.ui.export.ExportViewModelFactory
import com.cutit.videocutter.ui.export.formatFileSize
import com.cutit.videocutter.ui.settings.AppSettings
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.ui.export.openExportedMedia
import com.cutit.videocutter.ui.export.shareExportedMedia

import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    incomingVideoUri: Uri? = null,
    onIncomingVideoConsumed: () -> Unit = {},
    onNavigateToHistory: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    autoOpenVideoPicker: Boolean = false,
    onAutoOpenVideoPickerConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    var videoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var promotedMergeTail by remember { mutableStateOf<List<ExtraClipItem>?>(null) }
    var promotedAudioState by remember { mutableStateOf<Pair<List<AudioTimelineSegment>, Float>?>(null) }
    var pendingOutputContainer by remember { mutableStateOf<OutputContainer?>(null) }
    var pendingUseDirectSave by remember { mutableStateOf(false) }
    var pendingOutputName by remember { mutableStateOf<String?>(null) }
    var hasAskedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    var showLicensesDialog by rememberSaveable { mutableStateOf(false) }
    var initializedVideoUri by rememberSaveable { mutableStateOf<String?>(null) }
    val drawerState = androidx.compose.material3.rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    val editorViewModel: EditorViewModel = viewModel()
    val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()
    val appContainer = remember(context.applicationContext) {
        (context.applicationContext as CutItApplication).container
    }
    val metadataRepository = appContainer.videoMetadataRepository
    val metadataFactory = remember(metadataRepository) { VideoMetadataViewModelFactory(metadataRepository) }
    val metadataViewModel: VideoMetadataViewModel = viewModel(factory = metadataFactory)
    val metadataState by metadataViewModel.uiState.collectAsStateWithLifecycle()
    val videoEngine = appContainer.videoEngine
    val workManager = appContainer.workManager
    val exportHistoryRepository = appContainer.exportHistoryRepository
    val exportFactory = remember(videoEngine, workManager, exportHistoryRepository) {
        ExportViewModelFactory(videoEngine, workManager, exportHistoryRepository)
    }
    val exportViewModel: ExportViewModel = viewModel(factory = exportFactory)
    val exportState by exportViewModel.uiState.collectAsStateWithLifecycle()
    val appSettings = remember(context) { AppSettings(context) }

    BackHandler(enabled = videoUri != null && !showLicensesDialog) {
        videoUri = null
    }

    LaunchedEffect(incomingVideoUri) {
        if (incomingVideoUri != null) {
            videoUri = incomingVideoUri
            onIncomingVideoConsumed()
        }
    }

    LaunchedEffect(videoUri) {
        val selectedUri = videoUri
        if (selectedUri == null) {
            initializedVideoUri = null
        } else if (
            initializedVideoUri != selectedUri.toString() ||
            editorState.durationMs <= 0L ||
            exportState.analysis == null
        ) {
            initializedVideoUri = selectedUri.toString()
            editorViewModel.resetForMedia()
            // Apply initial settings for editing
            editorViewModel.setLooping(appSettings.previewLooping)
            editorViewModel.setNudgeStep(appSettings.seekStep * 1000L)

            promotedMergeTail?.let { remainingClips ->
                editorViewModel.setExtraClipsAfterPrimaryPromotion(remainingClips)
                promotedMergeTail = null
            }
            promotedAudioState?.let { (segments, originalVolume) ->
                editorViewModel.restoreAudioTracks(segments, originalVolume)
                promotedAudioState = null
            }
            metadataViewModel.load(selectedUri)
            val mode = if (appSettings.processingMode == "precision") ExportMode.PRECISION else ExportMode.FAST_STREAM_COPY
            exportViewModel.load(selectedUri, defaultMode = mode)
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

    LaunchedEffect(autoOpenVideoPicker) {
        if (autoOpenVideoPicker) {
            runCatching {
                videoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }.onFailure {
                fallbackVideoPicker.launch(MediaPickerIntents.video())
            }
            onAutoOpenVideoPickerConsumed()
        }
    }

    val onOutputPicked: (Uri?) -> Unit = { uri ->
        val selection = editorState.effectiveKeepRange
        if (uri != null && selection != null && editorState.keptSegments.isNotEmpty()) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            exportViewModel.startExport(
                selection = selection,
                outputUri = uri,
                trimMode = TrimMode.KEEP_SELECTION,
                exportDurationMs = editorState.exportedDurationMs,
                outputDisplayName = pendingOutputName,
                cuts = editorState.activeCuts,
                cropRect = editorState.cropRect,
                canvasAspectRatio = editorState.canvasAspectRatio,
                playbackSpeed = editorState.exportPlaybackSpeed,
                isReversed = editorState.isReversed,
                externalAudio = editorState.externalAudio,
                extraInputUris = editorState.extraClips.map { it.uri },
                audioSegments = editorState.audioSegments,
                extraClips = editorState.extraClips,
                originalAudioVolumeRatio = editorState.originalAudioVolumeRatio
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
        val selection = editorState.effectiveKeepRange
        if (selection != null && editorState.keptSegments.isNotEmpty()) {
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
                    trimMode = TrimMode.KEEP_SELECTION,
                    exportDurationMs = editorState.exportedDurationMs,
                    outputDisplayName = filename,
                    cuts = editorState.activeCuts,
                    cropRect = editorState.cropRect,
                    canvasAspectRatio = editorState.canvasAspectRatio,
                    playbackSpeed = editorState.exportPlaybackSpeed,
                    isReversed = editorState.isReversed,
                    externalAudio = editorState.externalAudio,
                    extraInputUris = editorState.extraClips.map { it.uri },
                    audioSegments = editorState.audioSegments,
                    extraClips = editorState.extraClips,
                    originalAudioVolumeRatio = editorState.originalAudioVolumeRatio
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CutIt", style = MaterialTheme.typography.headlineSmall)
                    Text("Video & Audio Cutter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider()
                    NavigationDrawerItem(
                        label = { Text("Home") },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        selected = true,
                        onClick = { drawerScope.launch { drawerState.close() } }
                    )
                    NavigationDrawerItem(
                        label = { Text("Export History") },
                        icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        selected = false,
                        onClick = { drawerScope.launch { drawerState.close(); onNavigateToHistory() } }
                    )
                    NavigationDrawerItem(
                        label = { Text("Settings") },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        selected = false,
                        onClick = { drawerScope.launch { drawerState.close(); onNavigateToSettings() } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    NavigationDrawerItem(
                        label = { Text("Privacy Policy") },
                        icon = { Icon(Icons.Rounded.PrivacyTip, contentDescription = null) },
                        selected = false,
                        onClick = {
                            drawerScope.launch { drawerState.close() }
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(context.getString(R.string.privacy_policy_url))))
                            }.onFailure {
                                Toast.makeText(context, "No browser available to open the Privacy Policy", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    NavigationDrawerItem(
                        label = { Text("Open Source Licenses") },
                        icon = { Icon(Icons.Rounded.Code, contentDescription = null) },
                        selected = false,
                        onClick = { drawerScope.launch { drawerState.close(); showLicensesDialog = true } }
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "v${com.cutit.videocutter.BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    ) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(WindowInsets.safeDrawing.asPaddingValues())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (videoUri == null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { drawerScope.launch { drawerState.open() } }) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Open menu", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.weight(1f))
                    Image(
                        painter = painterResource(R.drawable.cutit_mascot),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp))
                    )
                    Text("CutIt", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onNavigateToHistory) {
                        Icon(Icons.Rounded.History, contentDescription = "Export history", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (showLicensesDialog) {
                OpenSourceLicensesDialog(onDismiss = { showLicensesDialog = false })
            }

            Crossfade(
                targetState = videoUri != null,
                animationSpec = tween(400),
                label = "Workspace vs Empty"
            ) { isVideoLoaded ->
                if (isVideoLoaded) {
                    val activeVideoUri = videoUri
                    if (activeVideoUri != null) VideoWorkspace(
                        videoUri = activeVideoUri,
                        editorState = editorState,
                        metadataState = metadataState,
                        metadataRepository = metadataRepository,
                        editorViewModel = editorViewModel,
                        exportState = exportState,
                        exportViewModel = exportViewModel,
                        onQuickExport = { container -> requestExport(container, directSave = appSettings.saveDirectly) },
                        onChooseOutput = { container -> requestExport(container, directSave = false) },
                        directSaveByDefault = appSettings.saveDirectly,
                        onRemovePrimaryClip = {
                            val clips = editorState.extraClips
                            val nextPrimary = clips.firstOrNull()
                            if (nextPrimary != null) {
                                promotedMergeTail = clips.drop(1)
                                promotedAudioState = editorState.audioSegments to editorState.originalAudioVolumeRatio
                                videoUri = Uri.parse(nextPrimary.uri)
                            }
                        },
                        onReorderClip = { clipId, targetPosition ->
                            val currentUri = videoUri ?: return@VideoWorkspace
                            val clips = editorState.extraClips
                            if (clips.isEmpty()) return@VideoWorkspace

                            val baseDuration = (metadataState.metadata?.durationMs ?: editorState.durationMs).coerceAtLeast(1L)
                            val baseName = metadataState.metadata?.displayName
                                ?: currentUri.lastPathSegment?.substringAfterLast('/')
                                ?: "Video"
                            val sourceRanges = if (editorState.selection == null) {
                                listOf(TrimSelection(0L, baseDuration))
                            } else {
                                editorState.keptSegments.mapNotNull { range ->
                                    val start = range.startMs.coerceIn(0L, baseDuration)
                                    val end = range.endMs.coerceIn(0L, baseDuration)
                                    if (end > start) TrimSelection(start, end) else null
                                }
                            }
                            val previousPrimarySegments = sourceRanges.mapIndexed { index, range ->
                                ExtraClipItem(
                                    uri = currentUri.toString(),
                                    displayName = if (sourceRanges.size == 1) baseName else "$baseName · part ${index + 1}",
                                    durationMs = baseDuration,
                                    sourceStartMs = range.startMs,
                                    sourceEndMs = range.endMs,
                                    playbackSpeed = editorState.exportPlaybackSpeed,
                                    cropRect = editorState.cropRect
                                )
                            }

                            if (clipId == null) {
                                val newPrimary = clips.firstOrNull() ?: return@VideoWorkspace
                                val newTail = clips.filterNot { it.id == newPrimary.id }.toMutableList()
                                newTail.addAll((targetPosition - 1).coerceIn(0, newTail.size), previousPrimarySegments)
                                promotedMergeTail = newTail
                                promotedAudioState = editorState.audioSegments to editorState.originalAudioVolumeRatio
                                videoUri = Uri.parse(newPrimary.uri)
                            } else {
                                val sourceIndex = clips.indexOfFirst { it.id == clipId }
                                if (sourceIndex < 0) return@VideoWorkspace
                                if (targetPosition == 0) {
                                    val newPrimary = clips[sourceIndex]
                                    val newTail = clips.filterNot { it.id == newPrimary.id }.toMutableList()
                                    newTail.addAll(0, previousPrimarySegments)
                                    promotedMergeTail = newTail
                                    promotedAudioState = editorState.audioSegments to editorState.originalAudioVolumeRatio
                                    videoUri = Uri.parse(newPrimary.uri)
                                } else {
                                    editorViewModel.moveExtraClip(clipId, targetPosition - 1)
                                }
                            }
                        },
                        onExitEditor = { videoUri = null },
                        onReplaceVideo = {
                            if (metadataState.metadata?.isAudioOnly == true) {
                                audioPicker.launch(MediaPickerIntents.audio())
                            } else {
                                fallbackVideoPicker.launch(MediaPickerIntents.video())
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    else Spacer(Modifier.fillMaxSize())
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
                            if (exportState.history.isEmpty()) {
                                FeatureHighlights()
                            } else {
                                RecentExports(
                                    items = exportState.history.take(3),
                                    onOpen = { openExportedMedia(context, it) },
                                    onShare = { shareExportedMedia(context, it) },
                                    onCancel = exportViewModel::cancelHistoryExport,
                                    onRemove = exportViewModel::removeHistoryItem,
                                    onClearFinished = exportViewModel::clearFinishedHistory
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

@Composable
private fun EmptyPreview(
    onSelectVideo: () -> Unit,
    onSelectAudio: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Select Media to Cut", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text("Choose a video or audio file", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SelectMediaCard(Modifier.weight(1f), "Video File", "Trim & cut video", Icons.Rounded.Movie, true, onSelectVideo)
            SelectMediaCard(Modifier.weight(1f), "Audio File", "Trim & cut audio", Icons.Rounded.AudioFile, false, onSelectAudio)
        }
    }
}

@Composable
private fun FeatureHighlights() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FeatureBadge(Modifier.weight(1f), Icons.Rounded.Speed, "Fast, lossless cuts")
        FeatureBadge(Modifier.weight(1f), Icons.Rounded.Lock, "On-device processing")
    }
}

@Composable
private fun SelectMediaCard(
    modifier: Modifier,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.heightIn(min = 150.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 1,
                color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FeatureBadge(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
