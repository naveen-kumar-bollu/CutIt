package com.cutit.videocutter.ui.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cutit.videocutter.CutItApplication
import com.cutit.videocutter.data.media.RingtoneHelper
import com.cutit.videocutter.data.media.RingtoneTarget
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.domain.timecode.Timecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun openExportedMedia(context: Context, item: ExportHistoryItem) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(item.outputUri), item.container.mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }.onFailure {
        Toast.makeText(context, "No app could open this export", Toast.LENGTH_SHORT).show()
    }
}

fun shareExportedMedia(context: Context, item: ExportHistoryItem) {
    runCatching {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.container.mimeType
            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.outputUri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share ${item.displayName ?: "export"}"))
    }.onFailure {
        Toast.makeText(context, "Could not share this file", Toast.LENGTH_SHORT).show()
    }
}

private enum class HistorySort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME("Name"),
    SIZE("Size")
}

@Composable
fun RecentExports(
    items: List<ExportHistoryItem>,
    onOpen: (ExportHistoryItem) -> Unit,
    onShare: (ExportHistoryItem) -> Unit,
    onCancel: (ExportHistoryItem) -> Unit,
    onRetry: (ExportHistoryItem) -> Unit = {},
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
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Recent exports", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Saved on this device (${items.size})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (hasFinished) {
                    TextButton(onClick = onClearFinished) {
                        Text("Clear finished", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            items.take(6).forEach { item ->
                HistoryItemCard(
                    item = item,
                    onOpen = onOpen,
                    onShare = onShare,
                    onCancel = onCancel,
                    onRetry = onRetry,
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
    onRetry: (ExportHistoryItem) -> Unit = {},
    onRemove: (String) -> Unit
) {
    val context = LocalContext.current
    var showToneDialog by remember { mutableStateOf(false) }

    if (showToneDialog) {
        val needsSettingsPermission = !RingtoneHelper.canWriteSettings(context)
        AlertDialog(
            onDismissRequest = { showToneDialog = false },
            title = { Text("Use audio as…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (needsSettingsPermission) {
                        Text(
                            "To change your default tone, Android requires the optional “Modify system settings” permission. You’ll be taken to Settings to allow it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    listOf(
                        RingtoneTarget.RINGTONE to "Ringtone",
                        RingtoneTarget.NOTIFICATION to "Notification sound",
                        RingtoneTarget.ALARM to "Alarm sound"
                    ).forEach { (target, label) ->
                        OutlinedButton(
                            onClick = {
                                showToneDialog = false
                                RingtoneHelper.setAsTone(context, Uri.parse(item.outputUri), target)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showToneDialog = false }) { Text("Cancel") }
            }
        )
    }

    val relativeTime = remember(item.createdAtMs) {
        DateUtils.getRelativeTimeSpanString(
            item.createdAtMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString()
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HistoryMediaThumbnail(item = item)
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
                    add(relativeTime)
                }.joinToString(" · ")
                Text(
                    metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                IconButton(onClick = { onRemove(item.workId) }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Remove from history",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.status == ExportHistoryItem.STATUS_COMPLETE) {
                OutlinedButton(
                    onClick = { onOpen(item) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("Open") }
                FilledTonalButton(
                    onClick = { onShare(item) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("Share") }
                if (item.container.isAudioOnly) {
                    OutlinedButton(
                        onClick = { showToneDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) { Text("Set tone…", style = MaterialTheme.typography.labelSmall) }
                }
            } else if (item.status == ExportHistoryItem.STATUS_FAILED && item.requestJsonPath != null) {
                FilledTonalButton(
                    onClick = { onRetry(item) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Retry", modifier = Modifier.padding(start = 6.dp))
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
private fun HistoryMediaThumbnail(item: ExportHistoryItem) {
    val context = LocalContext.current
    val loadThumb = item.status == ExportHistoryItem.STATUS_COMPLETE && !item.container.isAudioOnly && !item.container.isAnimatedImage
    val bitmap by produceState<Bitmap?>(null, item.outputUri, loadThumb) {
        if (!loadThumb) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(item.outputUri))
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null && frame.width > 160) {
                    val h = (frame.height * 120f / frame.width).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(frame, 120, h, true).also { scaled ->
                        if (scaled !== frame) frame.recycle()
                    }
                } else frame
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Export preview thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = when {
                    item.container.isAudioOnly -> Icons.Rounded.AudioFile
                    item.container.isAnimatedImage -> Icons.Rounded.Gif
                    else -> Icons.Rounded.Movie
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportHistoryScreen(
    onNavigateBack: () -> Unit,
    onSelectVideo: () -> Unit
) {
    val context = LocalContext.current
    val appContainer = remember(context.applicationContext) {
        (context.applicationContext as CutItApplication).container
    }
    val exportFactory = remember(appContainer) {
        ExportViewModelFactory(
            appContainer.videoEngine,
            appContainer.workManager,
            appContainer.exportHistoryRepository,
            context.applicationContext
        )
    }
    val exportViewModel: ExportViewModel = viewModel(factory = exportFactory)
    val exportState by exportViewModel.uiState.collectAsStateWithLifecycle()

    val items = exportState.history
    val onOpen = { item: ExportHistoryItem -> openExportedMedia(context, item) }
    val onShare = { item: ExportHistoryItem -> shareExportedMedia(context, item) }
    val onCancel = exportViewModel::cancelHistoryExport
    val onRetry = { item: ExportHistoryItem ->
        val started = exportViewModel.retryExport(context, item)
        if (!started) {
            Toast.makeText(context, "Could not retry this export", Toast.LENGTH_SHORT).show()
        }
    }
    val onRemove = exportViewModel::removeHistoryItem
    val onClearFinished = exportViewModel::clearFinishedHistory

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedStatus by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortIndex by rememberSaveable { mutableIntStateOf(0) }
    val currentSort = HistorySort.entries.getOrElse(sortIndex) { HistorySort.NEWEST }

    val videoItems = remember(items) { items.filter { !it.container.isAudioOnly } }
    val audioItems = remember(items) { items.filter { it.container.isAudioOnly } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export History") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Videos & GIF (${videoItems.size})", style = MaterialTheme.typography.titleSmall) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Audio (${audioItems.size})", style = MaterialTheme.typography.titleSmall) }
                )
            }

            val typedItems = if (selectedTab == 0) videoItems else audioItems
            if (typedItems.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search exports") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                val statusFilters = listOf("All", "In progress", "Complete", "Failed")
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

            val filteredItems = remember(typedItems, selectedStatus, searchQuery, currentSort) {
                val statusFiltered = when (selectedStatus) {
                    1 -> typedItems.filter { it.isActive }
                    2 -> typedItems.filter { it.status == ExportHistoryItem.STATUS_COMPLETE }
                    3 -> typedItems.filter { it.status == ExportHistoryItem.STATUS_FAILED }
                    else -> typedItems
                }
                val q = searchQuery.trim().lowercase()
                val searched = if (q.isEmpty()) statusFiltered else {
                    statusFiltered.filter {
                        it.displayName.orEmpty().lowercase().contains(q) ||
                            it.container.name.lowercase().contains(q)
                    }
                }
                when (currentSort) {
                    HistorySort.NEWEST -> searched.sortedByDescending { it.createdAtMs }
                    HistorySort.OLDEST -> searched.sortedBy { it.createdAtMs }
                    HistorySort.NAME -> searched.sortedBy { (it.displayName ?: it.container.name).lowercase() }
                    HistorySort.SIZE -> searched.sortedByDescending { it.fileSizeBytes ?: 0L }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (typedItems.isNotEmpty()) {
                    FilterChip(
                        selected = sortIndex != 0,
                        onClick = { sortIndex = (sortIndex + 1) % HistorySort.entries.size },
                        label = { Text("Sort: ${currentSort.label}") }
                    )
                } else {
                    Spacer(Modifier.size(1.dp))
                }
                if (filteredItems.any { !it.isActive }) {
                    TextButton(onClick = onClearFinished) {
                        Text("Clear finished", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (filteredItems.isEmpty()) {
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
                                searchQuery.isNotBlank() || selectedStatus != 0 -> "No exports match this filter"
                                selectedTab == 0 -> "No video exports yet"
                                else -> "No audio exports yet"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selectedTab == 0 && selectedStatus == 0 && searchQuery.isBlank()) {
                            Button(onClick = onSelectVideo) { Text("Select a Video") }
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
                    filteredItems.forEach { item ->
                        HistoryItemCard(
                            item = item,
                            onOpen = onOpen,
                            onShare = onShare,
                            onCancel = onCancel,
                            onRetry = onRetry,
                            onRemove = onRemove
                        )
                    }
                }
            }
        }
    }
}
