package com.cutit.videocutter.ui.export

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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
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



fun openExportedMedia(context: android.content.Context, item: ExportHistoryItem) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(item.outputUri), item.container.mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }.onFailure {
        android.widget.Toast.makeText(context, "No app could open this export", android.widget.Toast.LENGTH_SHORT).show()
    }
}

fun shareExportedMedia(context: android.content.Context, item: ExportHistoryItem) {
    runCatching {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.container.mimeType
            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.outputUri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share ${item.displayName ?: "export"}"))
    }.onFailure {
        android.widget.Toast.makeText(context, "Could not share this file", android.widget.Toast.LENGTH_SHORT).show()
    }
}


@Composable
fun RecentExports(
    items: List<ExportHistoryItem>,
    onOpen: (ExportHistoryItem) -> Unit,
    onShare: (ExportHistoryItem) -> Unit,
    onCancel: (ExportHistoryItem) -> Unit,
    onRemove: (String) -> Unit,
    onClearFinished: () -> Unit
) {
    if (items.isEmpty()) return
    val hasFinished = items.any { !it.isActive }
    Card(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Recent exports", style = MaterialTheme.typography.titleMedium)
                    Text("Saved on this device (${items.size})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (hasFinished) {
                    TextButton(onClick = onClearFinished) { Text("Clear finished", color = MaterialTheme.colorScheme.primary) }
                }
            }
            items.take(6).forEach { item ->
                HistoryItemCard(
                    item = item,
                    onOpen = onOpen,
                    onShare = onShare,
                    onCancel = onCancel,
                    onRemove = onRemove
                )
            }
        }
    }
}

@Composable
fun HistoryItemCard(
    item: ExportHistoryItem,
    onOpen: (ExportHistoryItem) -> Unit,
    onShare: (ExportHistoryItem) -> Unit,
    onCancel: (ExportHistoryItem) -> Unit,
    onRemove: (String) -> Unit
) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.displayName ?: "${item.container.name} · ${item.mode.name.replace('_', ' ').lowercase()}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaLine = buildList {
                    add(item.container.name)
                    if (item.durationMs > 0L) add(Timecode.formatCompact(item.durationMs))
                    item.fileSizeBytes?.let { add(formatFileSize(it)) }
                }.joinToString(" · ")
                Text(
                    metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    when (item.status) {
                        ExportHistoryItem.STATUS_COMPLETE -> "Complete"
                        ExportHistoryItem.STATUS_FAILED -> item.message ?: "Failed"
                        ExportHistoryItem.STATUS_CANCELLED -> "Cancelled"
                        ExportHistoryItem.STATUS_RUNNING -> item.message ?: "Exporting · ${item.progress}%"
                        else -> item.message ?: "Queued"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when (item.status) {
                        ExportHistoryItem.STATUS_FAILED -> MaterialTheme.colorScheme.error
                        ExportHistoryItem.STATUS_COMPLETE -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (!item.isActive) {
                TextButton(
                    onClick = { onRemove(item.workId) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) { Text("×", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.status == ExportHistoryItem.STATUS_COMPLETE) {
                OutlinedButton(
                    onClick = { onOpen(item) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("Open") }
                FilledTonalButton(
                    onClick = { onShare(item) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("Share") }
                if (item.container.isAudioOnly) {
                    OutlinedButton(
                        onClick = { RingtoneHelper.setAsTone(context, Uri.parse(item.outputUri), RingtoneTarget.RINGTONE) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) { Text("Set ringtone", style = MaterialTheme.typography.labelSmall) }
                }
            } else if (item.isActive) {
                OutlinedButton(
                    onClick = { onCancel(item) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("Cancel") }
            }
        }
    }
}

@Composable
fun ExportHistoryScreen(
    onNavigateBack: () -> Unit,
    onSelectVideo: () -> Unit
) {
    val context = LocalContext.current
    val appContainer = remember(context.applicationContext) {
        (context.applicationContext as com.cutit.videocutter.CutItApplication).container
    }
    val exportFactory = remember(appContainer) {
        ExportViewModelFactory(appContainer.videoEngine, appContainer.workManager, appContainer.exportHistoryRepository)
    }
    val exportViewModel: ExportViewModel = viewModel(factory = exportFactory)
    val exportState by exportViewModel.uiState.collectAsStateWithLifecycle()

    val items = exportState.history
    val onOpen = { item: ExportHistoryItem -> openExportedMedia(context, item) }
    val onShare = { item: ExportHistoryItem -> shareExportedMedia(context, item) }
    val onCancel = exportViewModel::cancelHistoryExport
    val onRemove = exportViewModel::removeHistoryItem
    val onClearFinished = exportViewModel::clearFinishedHistory

    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var selectedStatus by rememberSaveable { mutableIntStateOf(0) }
    val videoItems = remember(items) { items.filter { !it.container.isAudioOnly } }
    val audioItems = remember(items) { items.filter { it.container.isAudioOnly } }

    androidx.compose.material3.Scaffold(
        topBar = {
            @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
            androidx.compose.material3.TopAppBar(
                title = { Text("Export History") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Text("←", style = MaterialTheme.typography.titleLarge)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            androidx.compose.material3.PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Videos (${videoItems.size})", style = MaterialTheme.typography.titleSmall) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Audio (${audioItems.size})", style = MaterialTheme.typography.titleSmall) }
                )
            }

            val typedItems = if (selectedTab == 0) videoItems else audioItems
            val statusFilters = listOf("All", "In progress", "Complete", "Failed")
            if (typedItems.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    statusFilters.forEachIndexed { index, label ->
                        FilterChip(
                            selected = selectedStatus == index,
                            onClick = { selectedStatus = index },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
            }
            val currentTabItems = when (selectedStatus) {
                1 -> typedItems.filter { it.isActive }
                2 -> typedItems.filter { it.status == ExportHistoryItem.STATUS_COMPLETE }
                3 -> typedItems.filter { it.status == ExportHistoryItem.STATUS_FAILED }
                else -> typedItems
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.weight(1f))
                if (currentTabItems.any { !it.isActive }) {
                    TextButton(onClick = onClearFinished) {
                        Text("Clear finished", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (currentTabItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(
                            if (selectedTab == 0) Icons.Rounded.Movie else Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            when {
                                selectedStatus != 0 -> "No exports match this filter"
                                selectedTab == 0 -> "No video exports yet"
                                else -> "No audio exports yet"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selectedTab == 0 && selectedStatus == 0) {
                            androidx.compose.material3.Button(onClick = onSelectVideo) { Text("Select a Video") }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    currentTabItems.forEach { item ->
                        HistoryItemCard(
                            item = item,
                            onOpen = onOpen,
                            onShare = onShare,
                            onCancel = onCancel,
                            onRemove = onRemove
                        )
                    }
                }
            }
        }
    }
}
