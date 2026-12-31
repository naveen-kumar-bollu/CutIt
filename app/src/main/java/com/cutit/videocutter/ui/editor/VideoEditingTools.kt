package com.cutit.videocutter.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.data.repository.VideoMetadataRepository
import com.cutit.videocutter.data.storage.MediaPickerIntents
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.MergeTransition
import com.cutit.videocutter.domain.model.VideoAdjustments
import com.cutit.videocutter.domain.model.VideoFilterPreset
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.ui.theme.CutItTrackInactive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun VideoEditingTools(
    editorState: EditorUiState,
    primaryClipName: String,
    primaryClipUri: String,
    viewModel: EditorViewModel,
    onRemovePrimaryClip: () -> Unit,
    onReorderClip: (clipId: String?, targetPosition: Int) -> Unit,
    onEditClipCrop: (ExtraClipItem) -> Unit,
    onOpenVisualCrop: () -> Unit,
    onJumpToClip: (Int) -> Unit,
    selectedToolTab: Int,
    isAudioOnly: Boolean = false,
    metadataRepository: VideoMetadataRepository? = null,
    previewingSegmentId: String? = null,
    onTogglePreviewAudioSegment: (AudioTimelineSegment) -> Unit = {},
    onSeekAudioSegment: (AudioTimelineSegment, Long) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    if (selectedToolTab !in 1..6) return
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedToolTab) {
                1 -> CropAndCanvasPanel(editorState, viewModel, onOpenVisualCrop)
                2 -> AdjustmentsPanel(editorState, viewModel)
                3 -> SpeedAndReversePanel(editorState, viewModel)
                4 -> AudioAndBgmPanel(
                    editorState = editorState,
                    viewModel = viewModel,
                    isAudioOnly = isAudioOnly,
                    metadataRepository = metadataRepository,
                    previewingSegmentId = previewingSegmentId,
                    onTogglePreviewAudioSegment = onTogglePreviewAudioSegment,
                    onSeekAudioSegment = onSeekAudioSegment
                )
                5 -> MultiClipMergePanel(
                    editorState = editorState,
                    primaryClipName = primaryClipName,
                    primaryClipUri = primaryClipUri,
                    viewModel = viewModel,
                    onRemovePrimaryClip = onRemovePrimaryClip,
                    onReorderClip = onReorderClip,
                    onEditClipCrop = onEditClipCrop,
                    onJumpToClip = onJumpToClip,
                    isAudioOnly = isAudioOnly
                )
                6 -> OverlayEditorPanel(
                    editorState = editorState,
                    viewModel = viewModel,
                    isAudioOnly = isAudioOnly
                )
            }
        }
    }
}

@Composable
private fun CropAndCanvasPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel,
    onOpenVisualCrop: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Crop & Frame", style = MaterialTheme.typography.titleSmall)
                val cropText = if (editorState.cropRect != null && !editorState.cropRect.isDefault) {
                    "${(editorState.cropRect.widthFrac * 100).toInt()}% × ${(editorState.cropRect.heightFrac * 100).toInt()}%"
                } else {
                    "Full frame"
                }
                Text(cropText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editorState.cropRect != null && !editorState.cropRect.isDefault) {
                    TextButton(onClick = { viewModel.setCropRect(null) }) { Text("Reset") }
                }
                FilledTonalButton(onClick = onOpenVisualCrop) {
                    Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Open Crop", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
private fun AdjustmentsPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel
) {
    val adj = editorState.adjustments
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Adjust & Flip", style = MaterialTheme.typography.titleSmall)
            if (!adj.isDefault) {
                TextButton(onClick = viewModel::resetAdjustments) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Reset", modifier = Modifier.padding(start = 4.dp))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VideoFilterPreset.entries.forEach { preset ->
                FilterChip(
                    selected = preset.matches(adj),
                    onClick = { viewModel.applyFilterPreset(preset) },
                    label = { Text(preset.label, maxLines = 1, softWrap = false) }
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = adj.flipHorizontal,
                onClick = viewModel::toggleFlipHorizontal,
                leadingIcon = { Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("Flip H") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = adj.flipVertical,
                onClick = viewModel::toggleFlipVertical,
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Flip,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 90f }
                    )
                },
                label = { Text("Flip V") },
                modifier = Modifier.weight(1f)
            )
        }

        AdjustmentSlider(
            label = "Brightness",
            value = adj.brightness,
            valueRange = -0.5f..0.5f,
            displayValue = String.format(Locale.ROOT, "%+.2f", adj.brightness),
            onValueChange = { viewModel.setAdjustments(adj.copy(brightness = it)) },
            onFinished = { viewModel.recordUndoSnapshot() }
        )
        AdjustmentSlider(
            label = "Contrast",
            value = adj.contrast,
            valueRange = 0.5f..2.0f,
            displayValue = String.format(Locale.ROOT, "%.2f", adj.contrast),
            onValueChange = { viewModel.setAdjustments(adj.copy(contrast = it)) },
            onFinished = { viewModel.recordUndoSnapshot() }
        )
        AdjustmentSlider(
            label = "Saturation",
            value = adj.saturation,
            valueRange = 0f..2.0f,
            displayValue = String.format(Locale.ROOT, "%.2f", adj.saturation),
            onValueChange = { viewModel.setAdjustments(adj.copy(saturation = it)) },
            onFinished = { viewModel.recordUndoSnapshot() }
        )
        Text(
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                "Hold preview to compare original vs edited."
            } else {
                "Color changes apply on export; flip updates preview live."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdjustmentSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(84.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = valueRange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = trackInactive
            ),
            thumb = {
                Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(4.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = trackInactive
                    ),
                    drawStopIndicator = null
                )
            }
        )
        Text(
            displayValue,
            modifier = Modifier.width(44.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedAndReversePanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel
) {
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val speeds = listOf(0.25f, 0.5f, 1f, 1.5f, 2f)
        val speedIndex = speeds.indices.minBy { abs(speeds[it] - editorState.exportPlaybackSpeed) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Playback Speed",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(shape = RoundedCornerShape(10.dp), color = accent) {
                Text(
                    "${speeds[speedIndex]}x",
                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Slider(
                value = speedIndex.toFloat(),
                onValueChange = { viewModel.setExportPlaybackSpeed(speeds[it.roundToInt().coerceIn(speeds.indices)]) },
                valueRange = 0f..(speeds.lastIndex).toFloat(),
                steps = speeds.size - 2,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = trackInactive
                ),
                thumb = {
                    Box(modifier = Modifier.size(18.dp).background(accent, shape = CircleShape))
                },
                track = { sliderState ->
                    SliderDefaults.Track(
                        sliderState = sliderState,
                        modifier = Modifier.height(5.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = trackInactive
                        ),
                        drawStopIndicator = null
                    )
                }
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                speeds.forEach {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier
                                .width(1.5.dp)
                                .height(6.dp)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
                        )
                        Text(
                            "${it}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "Reverse Video & Audio",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Applied on export (preview plays forward)",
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
                    uncheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    uncheckedBorderColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }
}

@Composable
private fun AudioAndBgmPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel,
    isAudioOnly: Boolean = false,
    metadataRepository: VideoMetadataRepository? = null,
    previewingSegmentId: String? = null,
    onTogglePreviewAudioSegment: (AudioTimelineSegment) -> Unit = {},
    onSeekAudioSegment: (AudioTimelineSegment, Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val pickerScope = rememberCoroutineScope()
    var expandedSegmentId by remember(editorState.audioSegments.lastOrNull()?.id) {
        mutableStateOf(editorState.audioSegments.lastOrNull()?.id)
    }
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
        pickerScope.launch {
            val media = inspectPickedMedia(context.applicationContext, uri, "Background Music")
            val audio = ExternalAudioTrack(
                uri = uri.toString(),
                displayName = media.name,
                durationMs = media.durationMs,
                endMs = media.durationMs
            )
            if (editorState.audioSegments.isEmpty()) viewModel.setExternalAudio(audio)
            else viewModel.addExternalAudioSegment(audio)
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val inactiveBorder = MaterialTheme.colorScheme.outline
    val isOriginalReplaced = editorState.audioSegments.any { it.mode == ExternalAudioMode.REPLACE_ORIGINAL }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (isAudioOnly) "Audio Mix / Replace" else "Background Audio",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (editorState.audioSegments.isNotEmpty()) {
                TextButton(
                    onClick = { viewModel.setExternalAudio(null) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (editorState.audioSegments.size > 1) "Remove all" else "Remove",
                        color = accent,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        if (isAudioOnly) {
            Text(
                "Mix or replace over this track (plays simultaneously). Use Merge to join tracks back-to-back.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (isOriginalReplaced) {
            Text(
                "Original video audio is muted (Replace mode).",
                style = MaterialTheme.typography.bodySmall,
                color = accent
            )
        }

        if (editorState.audioSegments.isEmpty()) {
            OutlinedButton(
                onClick = { audioPicker.launch(MediaPickerIntents.audio()) },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text("Add audio", color = accent, modifier = Modifier.padding(start = 6.dp))
            }
        } else {
            editorState.audioSegments.forEachIndexed { index, segment ->
                val selected = expandedSegmentId == segment.id
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth().clickable { expandedSegmentId = segment.id }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                segment.displayName,
                                modifier = Modifier.weight(1f).padding(start = 8.dp, end = 8.dp),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                Timecode.formatCompact(segment.mediaDurationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            if (editorState.audioSegments.size > 1) {
                                IconButton(onClick = { viewModel.removeAudioSegment(segment.id) }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove audio segment",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (selected) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Mode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, inactiveBorder.copy(alpha = 0.55f))
                            ) {
                                Row {
                                    ExternalAudioMode.entries.forEach { mode ->
                                        val modeSelected = segment.mode == mode
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .heightIn(min = 38.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (modeSelected) accent.copy(alpha = 0.18f) else Color.Transparent)
                                                .clickable { viewModel.setAudioSegmentMode(segment.id, mode) }
                                                .then(
                                                    if (modeSelected) {
                                                        Modifier
                                                            .padding(0.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                    } else Modifier
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color.Transparent,
                                                border = if (modeSelected) BorderStroke(1.2.dp, accent) else null
                                            ) {
                                                Text(
                                                    mode.label,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = if (modeSelected) FontWeight.SemiBold else FontWeight.Normal
                                                    ),
                                                    color = if (modeSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (segment.mode == ExternalAudioMode.OVERLAY_MIX) {
                            CompactVolumeSlider("Original Audio", editorState.originalAudioVolumeRatio, viewModel::setOriginalAudioVolume)
                        }
                        CompactVolumeSlider(
                            "Music Volume",
                            segment.volumeRatio,
                            { viewModel.updateAudioSegmentVolume(segment.id, it) }
                        )
                        AdjustmentSlider(
                            label = "Fade in",
                            value = segment.fadeInSeconds,
                            valueRange = 0f..5f,
                            displayValue = String.format(Locale.ROOT, "%.1fs", segment.fadeInSeconds),
                            onValueChange = { viewModel.updateAudioSegmentFades(segment.id, it, segment.fadeOutSeconds) },
                            onFinished = { viewModel.recordUndoSnapshot() }
                        )
                        AdjustmentSlider(
                            label = "Fade out",
                            value = segment.fadeOutSeconds,
                            valueRange = 0f..5f,
                            displayValue = String.format(Locale.ROOT, "%.1fs", segment.fadeOutSeconds),
                            onValueChange = { viewModel.updateAudioSegmentFades(segment.id, segment.fadeInSeconds, it) },
                            onFinished = { viewModel.recordUndoSnapshot() }
                        )

                        val isPreviewingThis = previewingSegmentId == segment.id
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Trim Track", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "${Timecode.formatCompact(segment.sourceStartMs)} – ${Timecode.formatCompact(segment.sourceEndMs)} · ${Timecode.formatCompact(segment.sourceDurationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isPreviewingThis) accent else accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = if (isPreviewingThis) 1f else 0.55f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onTogglePreviewAudioSegment(segment) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        if (isPreviewingThis) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPreviewingThis) "Stop audio preview" else "Preview selected audio",
                                        tint = if (isPreviewingThis) MaterialTheme.colorScheme.onPrimary else accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        if (isPreviewingThis) "Stop" else "Preview",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isPreviewingThis) MaterialTheme.colorScheme.onPrimary else accent,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        AudioSourceTrimmer(
                            segment = segment,
                            videoDurationMs = editorState.exportedDurationMs.coerceAtLeast(1L),
                            metadataRepository = metadataRepository,
                            onTrim = { id, startMs, endMs ->
                                viewModel.trimAudioSegment(id, startMs, endMs)
                            },
                            onTrimCommitted = { startMs, endMs ->
                                onSeekAudioSegment(
                                    segment.copy(sourceStartMs = startMs, sourceEndMs = endMs),
                                    startMs
                                )
                            },
                            onMoveStartInVideo = { newStartMs ->
                                viewModel.moveAudioSegment(segment.id, newStartMs)
                            }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = {
                                    val playhead = viewModel.playheadMs.value
                                    var outputPosition = 0L
                                    var found = false
                                    editorState.keptSegments.forEach { kept ->
                                        if (!found && playhead >= kept.startMs && playhead < kept.endMs) {
                                            outputPosition += playhead - kept.startMs
                                            found = true
                                        } else if (!found) outputPosition += kept.durationMs
                                    }
                                    if (found) {
                                        val exportPosition = (outputPosition / editorState.exportPlaybackSpeed.coerceAtLeast(0.25f)).toLong()
                                        viewModel.splitAudioSegment(segment.id, exportPosition)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Split at playhead", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                            TextButton(
                                onClick = { viewModel.removeAudioSegment(segment.id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Delete segment", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { audioPicker.launch(MediaPickerIntents.audio()) },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text("Add audio track", color = accent, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioSourceTrimmer(
    segment: AudioTimelineSegment,
    videoDurationMs: Long,
    metadataRepository: VideoMetadataRepository?,
    onTrim: (id: String, sourceStartMs: Long, sourceEndMs: Long) -> Unit,
    onTrimCommitted: (sourceStartMs: Long, sourceEndMs: Long) -> Unit,
    onMoveStartInVideo: (timelineStartMs: Long) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive
    val mediaDurationMs = segment.mediaDurationMs.coerceAtLeast(segment.sourceEndMs).coerceAtLeast(1_000L)
    val minSelectionMs = minOf(500L, mediaDurationMs)
    val density = LocalDensity.current

    val currentSegment by rememberUpdatedState(segment)
    val currentOnTrim by rememberUpdatedState(onTrim)
    val currentOnTrimCommitted by rememberUpdatedState(onTrimCommitted)

    val amplitudes by produceState<List<Float>>(
        initialValue = remember(segment.id) {
            List(64) { idx ->
                val v = kotlin.math.abs(kotlin.math.sin(idx * 0.42 + 0.7) * 0.65 + kotlin.math.sin(idx * 1.13) * 0.35)
                v.toFloat().coerceIn(0.18f, 0.95f)
            }
        },
        segment.uri,
        metadataRepository
    ) {
        if (metadataRepository == null) return@produceState
        val loaded = runCatching {
            withContext(Dispatchers.IO) {
                metadataRepository.loadAudioAmplitudes(Uri.parse(segment.uri), count = 64)
            }
        }.getOrNull()
        if (!loaded.isNullOrEmpty()) value = loaded
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.CenterStart
        ) {
            val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val startFrac = (segment.sourceStartMs.toFloat() / mediaDurationMs).coerceIn(0f, 1f)
            val endFrac = (segment.sourceEndMs.toFloat() / mediaDurationMs).coerceIn(startFrac, 1f)
            val handleWidthPx = with(density) { 10.dp.toPx() }
            val hitZonePx = with(density) { 26.dp.toPx() }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .pointerInput(segment.id, mediaDurationMs, widthPx) {
                        var dragMode = 0 // -1 = left, 1 = right, 2 = slide window
                        var originStartMs = 0L
                        var originEndMs = 0L
                        var accumDeltaMs = 0L
                        var latestStartMs = 0L
                        var latestEndMs = 0L

                        detectDragGestures(
                            onDragStart = { down ->
                                val snap = currentSegment
                                originStartMs = snap.sourceStartMs.coerceIn(0L, mediaDurationMs)
                                originEndMs = snap.sourceEndMs.coerceIn(originStartMs, mediaDurationMs)
                                latestStartMs = originStartMs
                                latestEndMs = originEndMs
                                accumDeltaMs = 0L

                                val sX = (originStartMs.toFloat() / mediaDurationMs) * widthPx
                                val eX = (originEndMs.toFloat() / mediaDurationMs) * widthPx
                                dragMode = when {
                                    abs(down.x - sX) <= hitZonePx && abs(down.x - sX) <= abs(down.x - eX) -> -1
                                    abs(down.x - eX) <= hitZonePx -> 1
                                    down.x in sX..eX -> 2
                                    down.x < sX -> -1
                                    else -> 1
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumDeltaMs += (dragAmount.x / widthPx * mediaDurationMs).toLong()
                                when (dragMode) {
                                    -1 -> {
                                        latestStartMs = (originStartMs + accumDeltaMs)
                                            .coerceIn(0L, (originEndMs - minSelectionMs).coerceAtLeast(0L))
                                        latestEndMs = originEndMs
                                    }
                                    1 -> {
                                        latestStartMs = originStartMs
                                        latestEndMs = (originEndMs + accumDeltaMs)
                                            .coerceIn((originStartMs + minSelectionMs).coerceAtMost(mediaDurationMs), mediaDurationMs)
                                    }
                                    2 -> {
                                        val windowLen = (originEndMs - originStartMs).coerceAtLeast(minSelectionMs)
                                        val maxStart = (mediaDurationMs - windowLen).coerceAtLeast(0L)
                                        latestStartMs = (originStartMs + accumDeltaMs).coerceIn(0L, maxStart)
                                        latestEndMs = latestStartMs + windowLen
                                    }
                                }
                                currentOnTrim(currentSegment.id, latestStartMs, latestEndMs)
                            },
                            onDragEnd = {
                                currentOnTrimCommitted(latestStartMs, latestEndMs)
                            },
                            onDragCancel = {
                                currentOnTrimCommitted(latestStartMs, latestEndMs)
                            }
                        )
                    }
            ) {
                val barCount = amplitudes.size.coerceAtLeast(1)
                val step = size.width / barCount
                val barWidth = (step * 0.56f).coerceAtLeast(2f)
                val midY = size.height / 2f
                val maxBarHalfH = size.height * 0.36f
                val selLeftPx = startFrac * size.width
                val selRightPx = endFrac * size.width

                // Draw waveform bars (dimmed outside selected region, bright inside)
                amplitudes.forEachIndexed { idx, amp ->
                    val x = idx * step + (step - barWidth) / 2f
                    val centerX = x + barWidth / 2f
                    val inSelection = centerX in selLeftPx..selRightPx
                    val halfH = (amp.coerceIn(0.12f, 1f) * maxBarHalfH).coerceAtLeast(3f)
                    drawRoundRect(
                        color = if (inSelection) accent.copy(alpha = 0.92f) else trackInactive.copy(alpha = 0.65f),
                        topLeft = Offset(x, midY - halfH),
                        size = Size(barWidth, halfH * 2f),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }

                // Dimmed unselected wings
                if (selLeftPx > 0f) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.42f),
                        topLeft = Offset.Zero,
                        size = Size(selLeftPx, size.height)
                    )
                }
                if (selRightPx < size.width) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.42f),
                        topLeft = Offset(selRightPx, 0f),
                        size = Size(size.width - selRightPx, size.height)
                    )
                }

                // Selected region top/bottom outline rails
                val railStroke = 2.dp.toPx()
                drawRect(
                    color = accent,
                    topLeft = Offset(selLeftPx, 0f),
                    size = Size((selRightPx - selLeftPx).coerceAtLeast(railStroke), railStroke)
                )
                drawRect(
                    color = accent,
                    topLeft = Offset(selLeftPx, size.height - railStroke),
                    size = Size((selRightPx - selLeftPx).coerceAtLeast(railStroke), railStroke)
                )

                // Left & right thick coral handles
                val clampedLeftHandle = selLeftPx.coerceIn(0f, (size.width - handleWidthPx).coerceAtLeast(0f))
                val clampedRightHandle = (selRightPx - handleWidthPx).coerceIn(0f, (size.width - handleWidthPx).coerceAtLeast(0f))
                val gripColor = Color.White.copy(alpha = 0.85f)
                val gripW = 2.dp.toPx()
                val gripH = 14.dp.toPx()

                drawRoundRect(
                    color = accent,
                    topLeft = Offset(clampedLeftHandle, 0f),
                    size = Size(handleWidthPx, size.height),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = gripColor,
                    topLeft = Offset(clampedLeftHandle + (handleWidthPx - gripW) / 2f, midY - gripH / 2f),
                    size = Size(gripW, gripH),
                    cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
                )

                drawRoundRect(
                    color = accent,
                    topLeft = Offset(clampedRightHandle, 0f),
                    size = Size(handleWidthPx, size.height),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = gripColor,
                    topLeft = Offset(clampedRightHandle + (handleWidthPx - gripW) / 2f, midY - gripH / 2f),
                    size = Size(gripW, gripH),
                    cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("00:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Drag handles or slide window",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
            )
            Text(
                Timecode.formatCompact(mediaDurationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (videoDurationMs > 1_000L) {
            val maxTimelineStartMs = (videoDurationMs - 1_000L).coerceAtLeast(1_000L)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Start in video",
                    modifier = Modifier.width(92.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
                Slider(
                    value = segment.timelineStartMs.coerceIn(0L, maxTimelineStartMs).toFloat(),
                    onValueChange = { onMoveStartInVideo(it.toLong()) },
                    valueRange = 0f..maxTimelineStartMs.toFloat(),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = trackInactive
                    ),
                    thumb = {
                        Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
                    },
                    track = { sliderState ->
                        SliderDefaults.Track(
                            sliderState = sliderState,
                            modifier = Modifier.height(4.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = trackInactive
                            ),
                            drawStopIndicator = null
                        )
                    }
                )
                Text(
                    Timecode.formatCompact(segment.timelineStartMs),
                    modifier = Modifier.width(46.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactVolumeSlider(label: String, value: Float, onValueChange: (Float) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(95.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..2f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = trackInactive
            ),
            thumb = {
                Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(4.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = trackInactive
                    ),
                    drawStopIndicator = null
                )
            }
        )
        Text(
            "${(value * 100).toInt()}%",
            modifier = Modifier.width(38.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiClipMergePanel(
    editorState: EditorUiState,
    primaryClipName: String,
    primaryClipUri: String,
    viewModel: EditorViewModel,
    onRemovePrimaryClip: () -> Unit,
    onReorderClip: (clipId: String?, targetPosition: Int) -> Unit,
    onEditClipCrop: (ExtraClipItem) -> Unit,
    onJumpToClip: (Int) -> Unit,
    isAudioOnly: Boolean = false
) {
    var expandedClipId by remember { mutableStateOf<String?>(null) }
    val latestClipIds by rememberUpdatedState(editorState.extraClips.map { it.id })
    val context = LocalContext.current
    val pickerScope = rememberCoroutineScope()
    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        pickerScope.launch {
            val media = inspectPickedMedia(
                context.applicationContext,
                uri,
                if (isAudioOnly) "Audio Track" else "Video Clip"
            )
            viewModel.addExtraClip(
                ExtraClipItem(
                    uri = uri.toString(),
                    displayName = media.name,
                    durationMs = media.durationMs
                )
            )
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isAudioOnly) "Merge Audio" else "Merge Videos",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (editorState.extraClips.isNotEmpty()) {
                    Text(
                        if (isAudioOnly) "${editorState.extraClips.size + 1} tracks" else "${editorState.extraClips.size + 1} clips",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                if (isAudioOnly) "Drag to reorder tracks" else "Drag to reorder clips",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editorState.extraClips.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "Drag to reorder first clip",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(28.dp)
                            .pointerInput(latestClipIds) {
                                var dragDistance = 0f
                                detectDragGestures(
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragDistance += amount.y
                                    },
                                    onDragEnd = {
                                        val moveBy = (dragDistance / 64.dp.toPx()).roundToInt()
                                        val targetPosition = moveBy.coerceIn(0, latestClipIds.size)
                                        if (targetPosition > 0) onReorderClip(null, targetPosition)
                                        dragDistance = 0f
                                    },
                                    onDragCancel = { dragDistance = 0f }
                                )
                            }
                    )
                }
                val primaryDuration = (editorState.durationMs - editorState.extraClips.sumOf { it.editedDurationMs }).coerceAtLeast(0L)
                ClipPreviewThumbnail(
                    uri = primaryClipUri,
                    isAudioOnly = isAudioOnly,
                    durationLabel = null,
                    onClick = { onJumpToClip(0) }
                )
                Column(
                    Modifier.weight(1f).clickable { onJumpToClip(0) },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "1. $primaryClipName",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isAudioOnly) "Current track · ${Timecode.formatCompact(primaryDuration)}"
                        else "Current video · ${Timecode.formatCompact(primaryDuration)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (editorState.extraClips.isNotEmpty()) {
                    IconButton(onClick = onRemovePrimaryClip) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove primary clip",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        editorState.extraClips.forEachIndexed { idx, clip ->
            val clipBadges = buildList {
                if (clip.playbackSpeed != 1f) add("${String.format(Locale.ROOT, "%.2f", clip.playbackSpeed)}×")
                if (clip.cropRect?.isDefault == false) add("Cropped")
            }.joinToString(" · ")

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (expandedClipId == clip.id) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.fillMaxWidth().clickable {
                    expandedClipId = if (expandedClipId == clip.id) null else clip.id
                }
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.DragIndicator,
                            contentDescription = "Drag to reorder clip",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .pointerInput(clip.id) {
                                    var dragDistance = 0f
                                    detectDragGestures(
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragDistance += amount.y
                                        },
                                        onDragEnd = {
                                            val rowDistance = 64.dp.toPx()
                                            val moveBy = (dragDistance / rowDistance).roundToInt()
                                            val currentIndex = latestClipIds.indexOf(clip.id) + 1
                                            if (currentIndex > 0 && moveBy != 0) {
                                                val targetPosition = (currentIndex + moveBy).coerceIn(0, latestClipIds.size)
                                                if (targetPosition != currentIndex) onReorderClip(clip.id, targetPosition)
                                            }
                                            dragDistance = 0f
                                        },
                                        onDragCancel = { dragDistance = 0f }
                                    )
                                }
                        )
                        ClipPreviewThumbnail(
                            uri = clip.uri,
                            isAudioOnly = isAudioOnly,
                            durationLabel = if (!isAudioOnly) Timecode.formatCompact(clip.editedDurationMs) else null,
                            onClick = { onJumpToClip(idx + 1) }
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${idx + 2}. ${clip.displayName}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOfNotNull(
                                    Timecode.formatCompact(clip.editedDurationMs),
                                    clipBadges.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (clipBadges.isNotBlank()) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.removeExtraClip(clip.id) }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = if (isAudioOnly) "Remove track ${idx + 2}" else "Remove clip ${idx + 2}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (expandedClipId == clip.id) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { onJumpToClip(idx + 1) }) {
                                Text(if (isAudioOnly) "Jump to track" else "Jump to clip")
                            }
                            if (!isAudioOnly) {
                                TextButton(onClick = { onEditClipCrop(clip) }) { Text("Crop clip") }
                            }
                        }
                        val clipEnd = clip.effectiveSourceEndMs.coerceAtLeast(clip.sourceStartMs + 1L)
                        var draftClipRange by remember(clip.id, clip.sourceStartMs, clipEnd) {
                            mutableStateOf(clip.sourceStartMs.toFloat()..clipEnd.toFloat())
                        }
                        Text("Clip trim", style = MaterialTheme.typography.labelMedium)
                        RangeSlider(
                            value = draftClipRange,
                            onValueChange = { draftClipRange = it },
                            onValueChangeFinished = {
                                viewModel.updateClipEdit(
                                    clip.id,
                                    draftClipRange.start.toLong(),
                                    draftClipRange.endInclusive.toLong(),
                                    clip.playbackSpeed,
                                    clip.cropRect
                                )
                            },
                            valueRange = 0f..clip.durationMs.coerceAtLeast(1L).toFloat(),
                            startThumb = {
                                Box(modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, shape = CircleShape))
                            },
                            endThumb = {
                                Box(modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, shape = CircleShape))
                            }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Speed", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "${String.format(Locale.ROOT, "%.2f", clip.playbackSpeed)}×",
                                modifier = Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        val accent = MaterialTheme.colorScheme.primary
                        val trackInactive = CutItTrackInactive
                        Slider(
                            value = clip.playbackSpeed,
                            onValueChange = { speed ->
                                val snapped = listOf(0.25f, 0.5f, 1f, 1.5f, 2f).minBy { abs(it - speed) }
                                viewModel.updateClipEdit(clip.id, clip.sourceStartMs, clipEnd, snapped, clip.cropRect)
                            },
                            valueRange = 0.25f..2f,
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = trackInactive
                            ),
                            thumb = {
                                Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
                            },
                            track = { sliderState ->
                                SliderDefaults.Track(
                                    sliderState = sliderState,
                                    modifier = Modifier.height(4.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = accent,
                                        activeTrackColor = accent,
                                        inactiveTrackColor = trackInactive
                                    ),
                                    drawStopIndicator = null
                                )
                            }
                        )
                    }
                }
            }
        }

        if (editorState.extraClips.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Transition",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MergeTransition.entries.forEach { transition ->
                        FilterChip(
                            selected = editorState.mergeTransition == transition,
                            onClick = { viewModel.setMergeTransition(transition) },
                            label = { Text(transition.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
            if (editorState.mergeTransition == MergeTransition.CROSSFADE) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Duration",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(300L to "0.3s", 500L to "0.5s", 1_000L to "1.0s").forEach { (ms, label) ->
                            FilterChip(
                                selected = editorState.transitionDurationMs == ms,
                                onClick = { viewModel.setTransitionDurationMs(ms) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                mediaPicker.launch(
                    if (isAudioOnly) MediaPickerIntents.audio() else MediaPickerIntents.video()
                )
            },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                when {
                    isAudioOnly && editorState.extraClips.isEmpty() -> "Add audio"
                    isAudioOnly -> "Add another audio"
                    editorState.extraClips.isEmpty() -> "Add video"
                    else -> "Add another video"
                },
                color = accent,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun ClipPreviewThumbnail(
    uri: String,
    isAudioOnly: Boolean = false,
    durationLabel: String? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri, isAudioOnly) {
        if (isAudioOnly) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uri))
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null && frame.width > 240) {
                    val scaledHeight = (frame.height * 160f / frame.width).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(frame, 160, scaledHeight, true).also { scaled ->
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
            .minimumInteractiveComponentSize()
            .size(width = if (isAudioOnly) 48.dp else 72.dp, height = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isAudioOnly) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isAudioOnly) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = "Jump to audio track",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        } else if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Jump to video clip",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = "Jump to video clip",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (durationLabel != null && !isAudioOnly) {
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(3.dp),
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Text(
                    durationLabel,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

private data class PickedMediaInfo(val name: String, val durationMs: Long)

private suspend fun inspectPickedMedia(context: Context, uri: Uri, fallbackName: String): PickedMediaInfo =
    withContext(Dispatchers.IO) {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()?.takeIf(String::isNotBlank) ?: uri.lastPathSegment ?: fallbackName
        val durationMs = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        }.getOrDefault(0L)
        PickedMediaInfo(name, durationMs)
    }
