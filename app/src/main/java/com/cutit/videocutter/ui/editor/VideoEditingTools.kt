package com.cutit.videocutter.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.data.storage.MediaPickerIntents
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.VideoAdjustments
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
    modifier: Modifier = Modifier
) {
    if (selectedToolTab !in 1..5) return
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (selectedToolTab in 4..5) MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (selectedToolTab) {
                1 -> CropAndCanvasPanel(editorState, viewModel, onOpenVisualCrop)
                2 -> AdjustmentsPanel(editorState, viewModel)
                3 -> SpeedAndReversePanel(editorState, viewModel)
                4 -> AudioAndBgmPanel(editorState, viewModel)
                5 -> MultiClipMergePanel(
                    editorState = editorState,
                    primaryClipName = primaryClipName,
                    primaryClipUri = primaryClipUri,
                    viewModel = viewModel,
                    onRemovePrimaryClip = onRemovePrimaryClip,
                    onReorderClip = onReorderClip,
                    onEditClipCrop = onEditClipCrop,
                    onJumpToClip = onJumpToClip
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
            "Color changes apply on export; flip updates preview live.",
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
            Text("Playback Speed", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Surface(shape = RoundedCornerShape(10.dp), color = accent, modifier = Modifier.padding(start = 8.dp)) {
                Text(
                    "${speeds[speedIndex]}x",
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            speeds.forEach {
                Text(
                    "${it}x",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
    val pickerScope = rememberCoroutineScope()
    var expandedSegmentId by remember(editorState.audioSegments.firstOrNull()?.id) {
        mutableStateOf(editorState.audioSegments.firstOrNull()?.id)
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
            if (editorState.externalAudio == null) viewModel.setExternalAudio(audio)
            else viewModel.addExternalAudioSegment(audio)
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val inactiveBorder = MaterialTheme.colorScheme.outline

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Background Audio", style = MaterialTheme.typography.titleSmall)
            if (editorState.audioSegments.isNotEmpty()) {
                TextButton(
                    onClick = { viewModel.setExternalAudio(null) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Remove all", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
            }
        }

        if (editorState.audioSegments.isEmpty()) {
            OutlinedButton(
                onClick = { audioPicker.launch(MediaPickerIntents.audio()) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Add audio", modifier = Modifier.padding(start = 6.dp))
            }
        } else {
            editorState.audioSegments.forEachIndexed { index, segment ->
                val selected = expandedSegmentId == segment.id
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().clickable { expandedSegmentId = segment.id }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 10.dp, end = 4.dp),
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
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                Timecode.formatCompact(segment.mediaDurationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            if (editorState.audioSegments.size > 1) {
                                IconButton(onClick = { viewModel.removeAudioSegment(segment.id) }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove audio segment",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (selected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Mode", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(36.dp))
                            ExternalAudioMode.entries.forEach { mode ->
                                val modeSelected = segment.mode == mode
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { viewModel.setAudioSegmentMode(segment.id, mode) },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (modeSelected) accent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (modeSelected) accent else inactiveBorder)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                        Text(
                                            mode.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (modeSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false
                                        )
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

                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Trim Track", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                "${Timecode.formatCompact(segment.sourceStartMs)} – ${Timecode.formatCompact(segment.sourceEndMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AudioSegmentTimeline(
                            segment = segment,
                            durationMs = editorState.exportedDurationMs.coerceAtLeast(1L),
                            onMove = viewModel::moveAudioSegment,
                            onTrim = viewModel::trimAudioSegment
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Add audio track", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun AudioSegmentTimeline(
    segment: AudioTimelineSegment,
    durationMs: Long,
    onMove: (String, Long) -> Unit,
    onTrim: (String, Long, Long) -> Unit
) {
    val density = LocalDensity.current
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val timelineWidthPx = with(density) { maxWidth.toPx() }
        val widthFraction = (segment.sourceDurationMs.toFloat() / durationMs).coerceIn(0.035f, 1f)
        val segmentWidth = (maxWidth * widthFraction).coerceAtLeast(24.dp)
        val maxLeft = (maxWidth - segmentWidth).coerceAtLeast(0.dp)
        val left = (maxWidth * (segment.timelineStartMs.toFloat() / durationMs).coerceIn(0f, 1f))
            .coerceAtMost(maxLeft)

        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(trackInactive, shape = CircleShape)
        )

        Box(
            Modifier
                .offset(x = left)
                .width(segmentWidth)
                .height(36.dp)
                .pointerInput(segment.id, durationMs, timelineWidthPx) {
                    var originMs = segment.timelineStartMs
                    var draggedMs = 0L
                    var originSourceStartMs = segment.sourceStartMs
                    var originSourceEndMs = segment.sourceEndMs
                    var dragMode = 0
                    detectDragGestures(
                        onDragStart = { down ->
                            originMs = segment.timelineStartMs
                            draggedMs = 0L
                            originSourceStartMs = segment.sourceStartMs
                            originSourceEndMs = segment.sourceEndMs
                            dragMode = when {
                                down.x <= 20.dp.toPx() -> -1
                                down.x >= size.width - 20.dp.toPx() -> 1
                                else -> 0
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            draggedMs += (amount.x / timelineWidthPx * durationMs).toLong()
                            when (dragMode) {
                                -1 -> {
                                    val nextStart = (originSourceStartMs + draggedMs).coerceIn(0L, (originSourceEndMs - 1L).coerceAtLeast(0L))
                                    onTrim(segment.id, nextStart, originSourceEndMs)
                                }
                                1 -> {
                                    val minEnd = originSourceStartMs + 1L
                                    val nextEnd = (originSourceEndMs + draggedMs).coerceIn(minEnd, segment.mediaDurationMs.coerceAtLeast(minEnd))
                                    onTrim(segment.id, originSourceStartMs, nextEnd)
                                }
                                else -> {
                                    val maxStart = (durationMs - segment.sourceDurationMs).coerceAtLeast(0L)
                                    onMove(segment.id, (originMs + draggedMs).coerceIn(0L, maxStart))
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(accent))
            Box(Modifier.align(Alignment.CenterStart).size(14.dp).background(accent, shape = CircleShape))
            Box(Modifier.align(Alignment.CenterEnd).size(14.dp).background(accent, shape = CircleShape))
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
    onJumpToClip: (Int) -> Unit
) {
    var expandedClipId by remember { mutableStateOf<String?>(null) }
    val latestClipIds by rememberUpdatedState(editorState.extraClips.map { it.id })
    val context = LocalContext.current
    val pickerScope = rememberCoroutineScope()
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
        pickerScope.launch {
            val media = inspectPickedMedia(context.applicationContext, uri, "Video Clip")
            viewModel.addExtraClip(
                ExtraClipItem(
                    uri = uri.toString(),
                    displayName = media.name,
                    durationMs = media.durationMs
                )
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Merge Videos", style = MaterialTheme.typography.titleSmall)
            if (editorState.extraClips.isNotEmpty()) {
                Text(
                    "${editorState.extraClips.size + 1} clips",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (editorState.extraClips.isNotEmpty()) {
            Text(
                "Tap a thumbnail to jump preview · Drag handle to reorder",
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
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editorState.extraClips.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "Drag to reorder first clip",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                ClipPreviewThumbnail(
                    uri = primaryClipUri,
                    onClick = { onJumpToClip(0) }
                )
                Column(
                    Modifier.weight(1f).clickable { onJumpToClip(0) },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "1. $primaryClipName",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val primaryDuration = (editorState.durationMs - editorState.extraClips.sumOf { it.editedDurationMs }).coerceAtLeast(0L)
                    Text(
                        Timecode.formatCompact(primaryDuration),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (editorState.extraClips.isNotEmpty()) {
                    IconButton(onClick = onRemovePrimaryClip) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove primary clip",
                            tint = MaterialTheme.colorScheme.error,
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
                            onClick = { onJumpToClip(idx + 1) }
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${idx + 2}. ${clip.displayName}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOfNotNull(
                                    Timecode.formatCompact(clip.editedDurationMs),
                                    clipBadges.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (clipBadges.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.removeExtraClip(clip.id) }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove clip ${idx + 2}",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (expandedClipId == clip.id) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { onJumpToClip(idx + 1) }) { Text("Jump to clip") }
                            TextButton(onClick = { onEditClipCrop(clip) }) { Text("Crop clip") }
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

        OutlinedButton(
            onClick = { videoPicker.launch(MediaPickerIntents.video()) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                if (editorState.extraClips.isEmpty()) "Add video" else "Add another video",
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun ClipPreviewThumbnail(uri: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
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
            .size(width = 52.dp, height = 38.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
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
                modifier = Modifier.size(18.dp)
            )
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
