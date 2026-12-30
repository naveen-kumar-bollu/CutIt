package com.cutit.videocutter.ui.editor

import android.net.Uri
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.data.storage.MediaPickerIntents
import java.util.Locale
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
    selectedToolTab: Int,
    modifier: Modifier = Modifier
) {
    if (selectedToolTab !in 1..4) return
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (selectedToolTab == 3 || selectedToolTab == 4) MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (selectedToolTab) {
                1 -> CropAndCanvasPanel(editorState, viewModel)
                2 -> SpeedAndReversePanel(editorState, viewModel)
                3 -> AudioAndBgmPanel(editorState, viewModel)
                4 -> MultiClipMergePanel(
                    editorState = editorState,
                    primaryClipName = primaryClipName,
                    primaryClipUri = primaryClipUri,
                    viewModel = viewModel,
                    onRemovePrimaryClip = onRemovePrimaryClip,
                    onReorderClip = onReorderClip,
                    onEditClipCrop = onEditClipCrop
                )
            }
        }
    }
}

@Composable
private fun CropAndCanvasPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedAndReversePanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel
) {
    val accentRed = Color(0xFFFF5242)
    val darkTrackColor = Color(0xFF383C4A)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val speeds = listOf(0.25f, 0.5f, 1f, 1.5f, 2f)
        val speedIndex = speeds.indices.minBy { kotlin.math.abs(speeds[it] - editorState.exportPlaybackSpeed) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Playback Speed", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Surface(shape = RoundedCornerShape(10.dp), color = accentRed, modifier = Modifier.padding(start = 8.dp)) {
                Text("${speeds[speedIndex]}x", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
        Slider(
            value = speedIndex.toFloat(),
            onValueChange = { viewModel.setExportPlaybackSpeed(speeds[it.roundToInt().coerceIn(speeds.indices)]) },
            valueRange = 0f..(speeds.lastIndex).toFloat(),
            steps = speeds.size - 2,
            colors = SliderDefaults.colors(
                thumbColor = accentRed,
                activeTrackColor = accentRed,
                inactiveTrackColor = darkTrackColor
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(accentRed, shape = CircleShape)
                )
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(4.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = accentRed,
                        activeTrackColor = accentRed,
                        inactiveTrackColor = darkTrackColor
                    ),
                    drawStopIndicator = null
                )
            }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            speeds.forEach { Text("${it}x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Background Audio", style = MaterialTheme.typography.titleSmall)
            if (editorState.audioSegments.isNotEmpty()) {
                TextButton(
                    onClick = { viewModel.setExternalAudio(null) },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
            }
        }

        if (editorState.audioSegments.isEmpty()) {
            OutlinedButton(
                onClick = { audioPicker.launch(MediaPickerIntents.audio()) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("+ Add audio")
            }
        } else {
            editorState.audioSegments.forEachIndexed { index, segment ->
                val selected = expandedSegmentId == segment.id
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().clickable { expandedSegmentId = segment.id }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(segment.displayName, modifier = Modifier.weight(1f).padding(start = 7.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Timecode.formatCompact(segment.mediaDurationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (editorState.audioSegments.size > 1) {
                                IconButton(onClick = { viewModel.removeAudioSegment(segment.id) }, modifier = Modifier.size(34.dp)) {
                                    Text("×", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }

                    if (selected) {
                        val accentRed = Color(0xFFFF5242)
                        val inactiveBorder = Color(0xFF2C303E)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Mode", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(36.dp))
                            ExternalAudioMode.entries.forEach { mode ->
                                val modeSelected = segment.mode == mode
                                Surface(
                                    modifier = Modifier.weight(1f).height(30.dp).clickable { viewModel.setAudioSegmentMode(segment.id, mode) },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (modeSelected) accentRed.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (modeSelected) accentRed else inactiveBorder)
                                ) {
                                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            mode.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (modeSelected) accentRed else MaterialTheme.colorScheme.onSurfaceVariant,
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
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Trim Track",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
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
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = {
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
                            }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp), modifier = Modifier.weight(1f).height(30.dp)) { Text("Split", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                            TextButton(onClick = { viewModel.removeAudioSegment(segment.id) }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp), modifier = Modifier.weight(1f).height(30.dp)) {
                                Text("Delete segment", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { audioPicker.launch(MediaPickerIntents.audio()) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(34.dp),
                contentPadding = PaddingValues(vertical = 0.dp)
            ) { Text("+ Add audio track") }
        }
    }
}

@Composable
private fun AudioSegmentTimeline(
    segment: com.cutit.videocutter.domain.model.AudioTimelineSegment,
    durationMs: Long,
    onMove: (String, Long) -> Unit,
    onTrim: (String, Long, Long) -> Unit
) {
    val density = LocalDensity.current
    val accentRed = Color(0xFFFF5242)
    val darkTrackColor = Color(0xFF383C4A)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val timelineWidthPx = with(density) { maxWidth.toPx() }
        val widthFraction = (segment.sourceDurationMs.toFloat() / durationMs).coerceIn(0.035f, 1f)
        val segmentWidth = (maxWidth * widthFraction).coerceAtLeast(20.dp)
        val maxLeft = (maxWidth - segmentWidth).coerceAtLeast(0.dp)
        val left = (maxWidth * (segment.timelineStartMs.toFloat() / durationMs).coerceIn(0f, 1f))
            .coerceAtMost(maxLeft)

        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(darkTrackColor, shape = CircleShape)
        )

        Box(
            Modifier
                .offset(x = left)
                .width(segmentWidth)
                .height(30.dp)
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
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(accentRed)
            )
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(14.dp)
                    .background(accentRed, shape = CircleShape)
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(14.dp)
                    .background(accentRed, shape = CircleShape)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactVolumeSlider(label: String, value: Float, onValueChange: (Float) -> Unit) {
    val accentRed = Color(0xFFFF5242)
    val darkTrackColor = Color(0xFF383C4A)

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
            modifier = Modifier
                .weight(1f)
                .height(30.dp),
            colors = SliderDefaults.colors(
                thumbColor = accentRed,
                activeTrackColor = accentRed,
                inactiveTrackColor = darkTrackColor
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(accentRed, shape = CircleShape)
                )
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(4.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = accentRed,
                        activeTrackColor = accentRed,
                        inactiveTrackColor = darkTrackColor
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
    onEditClipCrop: (ExtraClipItem) -> Unit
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

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Merge Videos", style = MaterialTheme.typography.titleSmall)
            if (editorState.extraClips.isNotEmpty()) {
                Text("${editorState.extraClips.size + 1} clips", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (editorState.extraClips.isNotEmpty()) {
            Text("Drag to reorder clips", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editorState.extraClips.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "Drag to reorder first clip",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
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
                ClipPreviewThumbnail(primaryClipUri)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("1. $primaryClipName", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val primaryDuration = (editorState.durationMs - editorState.extraClips.sumOf { it.editedDurationMs }).coerceAtLeast(0L)
                    Text(Timecode.formatCompact(primaryDuration), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (editorState.extraClips.isNotEmpty()) {
                    IconButton(
                        onClick = onRemovePrimaryClip,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Text("×", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        editorState.extraClips.forEachIndexed { idx, clip ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (expandedClipId == clip.id) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.fillMaxWidth().clickable {
                    expandedClipId = if (expandedClipId == clip.id) null else clip.id
                }
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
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
                        ClipPreviewThumbnail(clip.uri)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${idx + 2}. ${clip.displayName}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Timecode.formatCompact(clip.editedDurationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(
                            onClick = { viewModel.removeExtraClip(clip.id) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Text("×", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (expandedClipId == clip.id) {
                        TextButton(onClick = { onEditClipCrop(clip) }) { Text("Crop clip") }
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
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(MaterialTheme.colorScheme.primary, shape = CircleShape)
                                )
                            },
                            endThumb = {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(MaterialTheme.colorScheme.primary, shape = CircleShape)
                                )
                            }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Speed", style = MaterialTheme.typography.labelMedium)
                            Text("${String.format(Locale.ROOT, "%.2f", clip.playbackSpeed)}×", modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
                        }
                        val accentRed = Color(0xFFFF5242)
                        val darkTrackColor = Color(0xFF383C4A)
                        Slider(
                            value = clip.playbackSpeed,
                            onValueChange = { speed ->
                                val snapped = listOf(0.25f, 0.5f, 1f, 1.5f, 2f).minBy { kotlin.math.abs(it - speed) }
                                viewModel.updateClipEdit(clip.id, clip.sourceStartMs, clipEnd, snapped, clip.cropRect)
                            },
                            valueRange = 0.25f..2f,
                            colors = SliderDefaults.colors(
                                thumbColor = accentRed,
                                activeTrackColor = accentRed,
                                inactiveTrackColor = darkTrackColor
                            ),
                            thumb = {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(accentRed, shape = CircleShape)
                                )
                            },
                            track = { sliderState ->
                                SliderDefaults.Track(
                                    sliderState = sliderState,
                                    modifier = Modifier.height(4.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = accentRed,
                                        activeTrackColor = accentRed,
                                        inactiveTrackColor = darkTrackColor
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
            onClick = {
                videoPicker.launch(MediaPickerIntents.video())
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (editorState.extraClips.isEmpty()) "+ Add video" else "+ Add another video") }
    }
}

@Composable
private fun ClipPreviewThumbnail(uri: String) {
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
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "Video clip thumbnail",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 50.dp, height = 38.dp).clip(RoundedCornerShape(6.dp)).padding(end = 8.dp)
        )
    } else {
        Surface(
            modifier = Modifier.size(width = 50.dp, height = 38.dp).padding(end = 8.dp),
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) { Text("▶", style = MaterialTheme.typography.labelSmall) }
        }
    }
}

private data class PickedMediaInfo(val name: String, val durationMs: Long)

/** Provider queries and metadata extraction can block, so keep both off the Compose main thread. */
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
