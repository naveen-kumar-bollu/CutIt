package com.cutit.videocutter.ui.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.data.storage.MediaPickerIntents
import java.util.Locale

@Composable
fun VideoEditingTools(
    editorState: EditorUiState,
    primaryClipName: String,
    viewModel: EditorViewModel,
    onRemovePrimaryClip: () -> Unit,
    isCroppingVisually: Boolean = false,
    onToggleVisualCrop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedToolTab by remember { mutableIntStateOf(0) }
    var toolsExpanded by rememberSaveable { mutableStateOf(false) }
    val toolTabs = listOf("Crop", "Speed", "Audio", "Merge")
    val activeEdits = buildList {
        if (isCroppingVisually) add("Adjusting crop")
        if (editorState.cropRect?.isDefault == false) add("Crop")
        if (editorState.canvasAspectRatio != CanvasAspectRatio.ORIGINAL) add("Canvas")
        if (editorState.exportPlaybackSpeed != 1f) add("${editorState.exportPlaybackSpeed}×")
        if (editorState.isReversed) add("Reverse")
        if (editorState.externalAudio != null) add("Audio")
        if (editorState.extraClips.isNotEmpty()) add("${editorState.extraClips.size + 1} clips")
    }
    val toolsSummary = activeEdits.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        ?: "Optional crop, speed, audio and merge controls"

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("More editing tools", style = MaterialTheme.typography.titleSmall)
                    Text(
                        toolsSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = {
                        if (toolsExpanded && isCroppingVisually) onToggleVisualCrop()
                        toolsExpanded = !toolsExpanded
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text(if (toolsExpanded) "Hide" else "Show")
                }
            }

            AnimatedVisibility(visible = toolsExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        toolTabs.forEachIndexed { index, title ->
                            FilterChip(
                                selected = selectedToolTab == index,
                                onClick = { selectedToolTab = index },
                                label = { Text(title) }
                            )
                        }
                    }
                    when (selectedToolTab) {
                        0 -> CropAndCanvasPanel(editorState, viewModel, isCroppingVisually, onToggleVisualCrop)
                        1 -> SpeedAndReversePanel(editorState, viewModel)
                        2 -> AudioAndBgmPanel(editorState, viewModel)
                        3 -> MultiClipMergePanel(
                            editorState = editorState,
                            primaryClipName = primaryClipName,
                            viewModel = viewModel,
                            onRemovePrimaryClip = onRemovePrimaryClip
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CropAndCanvasPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel,
    isCroppingVisually: Boolean,
    onToggleVisualCrop: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Crop Aspect Ratio", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CropAspectRatio.entries.forEach { preset ->
                val isSelected = editorState.cropRect?.preset == preset || (preset == CropAspectRatio.FREE && editorState.cropRect == null)
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.setCropAspectRatioPreset(preset) },
                    label = { Text(preset.label) }
                )
            }
        }

        FilledTonalButton(
            onClick = onToggleVisualCrop,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (isCroppingVisually) "Done Cropping Visually ✓" else "✂️ Adjust Crop Visually on Video",
                style = MaterialTheme.typography.labelMedium
            )
        }

        if (editorState.cropRect != null && !editorState.cropRect.isDefault) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Crop Bounds: ${(editorState.cropRect.widthFrac * 100).toInt()}% × ${(editorState.cropRect.heightFrac * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(
                    onClick = { viewModel.setCropRect(null) },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("Reset Crop") }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("Canvas Background Blur Ratio", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CanvasAspectRatio.entries.forEach { ratio ->
                FilterChip(
                    selected = editorState.canvasAspectRatio == ratio,
                    onClick = { viewModel.setCanvasAspectRatio(ratio) },
                    label = { Text(ratio.label) }
                )
            }
        }
    }
}

@Composable
private fun SpeedAndReversePanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Playback Speed", style = MaterialTheme.typography.titleSmall)
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            speeds.forEach { speed ->
                FilterChip(
                    selected = editorState.exportPlaybackSpeed == speed,
                    onClick = { viewModel.setExportPlaybackSpeed(speed) },
                    label = { Text("${speed}x") }
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Reverse Video & Audio", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (editorState.isReversed) "ON · Reverse will be applied"
                    else "OFF · Reverse is not applied",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (editorState.isReversed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Preview remains forward; exported video and audio play in reverse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = editorState.isReversed,
                onCheckedChange = { viewModel.toggleReversed() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.primary,
                    uncheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                    uncheckedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                )
            )
        }
    }
}

@Composable
private fun AudioAndBgmPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel
) {
    val context = LocalContext.current
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "Background Music"

        val dur = runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val durStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            durStr?.toLongOrNull() ?: 0L
        }.getOrDefault(0L)

        viewModel.setExternalAudio(
            ExternalAudioTrack(
                uri = uri.toString(),
                displayName = name,
                durationMs = dur,
                endMs = dur
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Background Music / External Audio",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (editorState.externalAudio != null) {
                TextButton(
                    onClick = { viewModel.setExternalAudio(null) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
            }
        }

        if (editorState.externalAudio == null) {
            OutlinedButton(
                onClick = { audioPicker.launch(MediaPickerIntents.audio()) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("+ Select Background Audio Track")
            }
        } else {
            val ext = editorState.externalAudio
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        ext.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Duration: ${Timecode.formatCompact(ext.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Audio Integration Mode", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExternalAudioMode.entries.forEach { mode ->
                            val selected = ext.mode == mode
                            Surface(
                                modifier = Modifier.weight(1f).clickable { viewModel.setExternalAudioMode(mode) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                androidx.compose.foundation.layout.Box(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }

                    Text("Music Volume (${(ext.volumeRatio * 100).toInt()}%)", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = ext.volumeRatio,
                        onValueChange = { viewModel.updateExternalAudioVolume(it) },
                        valueRange = 0f..2f
                    )

                    if (ext.durationMs > 0L) {
                        Text("Trim Music Track Segment", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "Selected: ${Timecode.formatCompact(ext.startMs)} – ${Timecode.formatCompact(ext.endMs.takeIf { it > 0L } ?: ext.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        RangeSlider(
                            value = ext.startMs.toFloat()..(ext.endMs.takeIf { it > 0L } ?: ext.durationMs).toFloat(),
                            onValueChange = { range ->
                                viewModel.updateExternalAudioTrim(range.start.toLong(), range.endInclusive.toLong())
                            },
                            valueRange = 0f..ext.durationMs.toFloat().coerceAtLeast(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiClipMergePanel(
    editorState: EditorUiState,
    primaryClipName: String,
    viewModel: EditorViewModel,
    onRemovePrimaryClip: () -> Unit
) {
    val context = LocalContext.current
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "Video Clip"

        val dur = runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val durStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            durStr?.toLongOrNull() ?: 0L
        }.getOrDefault(0L)

        viewModel.addExtraClip(
            ExtraClipItem(
                uri = uri.toString(),
                displayName = name,
                durationMs = dur
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Merge videos", style = MaterialTheme.typography.titleSmall)
        }

        Text(
            if (editorState.extraClips.isEmpty()) "Add videos in the order you want them merged."
            else "Videos will merge in the order shown.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("1. $primaryClipName", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Current video", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (editorState.extraClips.isNotEmpty()) {
                    IconButton(onClick = onRemovePrimaryClip) {
                        Text("×", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        editorState.extraClips.forEachIndexed { idx, clip ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${idx + 2}. ${clip.displayName}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Timecode.formatCompact(clip.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { viewModel.removeExtraClip(clip.id) }) {
                        Text("×", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                videoPicker.launch(MediaPickerIntents.video())
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (editorState.extraClips.isEmpty()) "Add video" else "Add another video")
        }
    }
}
