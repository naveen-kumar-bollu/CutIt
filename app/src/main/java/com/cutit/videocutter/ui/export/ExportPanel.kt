package com.cutit.videocutter.ui.export

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.data.media.MediaStoreOutputHelper
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoMetadata
import java.util.Locale

@Composable
fun ExportPanel(
    state: ExportUiState,
    selection: TrimSelection,
    trimMode: TrimMode,
    exportedDurationMs: Long,
    metadata: VideoMetadata?,
    viewModel: ExportViewModel,
    onQuickExport: (OutputContainer) -> Unit,
    onChooseOutput: (OutputContainer) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMoreOptions by rememberSaveable { mutableStateOf(false) }
    val compatibleContainers = state.compatibleContainers()
    val estimatedBytes = viewModel.estimateOutputBytes(metadata, exportedDurationMs)
    val directSaveAvailable = MediaStoreOutputHelper.isDirectSaveSupported

    val activeOptionsSummary = buildList {
        if (state.requiresReencode) {
            if (state.resolutionPreset != ResolutionPreset.ORIGINAL) add(state.resolutionPreset.label)
            else add("Precision")
        } else {
            add("Lossless copy")
        }
        if (state.isAudioMuted && !state.isAudioOnlySelected) add("Muted")
        if (state.rotationDegrees != 0 && !state.isAudioOnlySelected) add("${state.rotationDegrees}°")
    }.joinToString(" · ")

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Export", style = MaterialTheme.typography.titleLarge)
                    Text(
                        activeOptionsSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (estimatedBytes != null && !state.isInspecting) {
                    Text(
                        "Est. ${formatFileSize(estimatedBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
            }

            when {
                state.isInspecting -> Text("Checking source streams…", style = MaterialTheme.typography.bodySmall)
                state.analysis == null && state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                state.analysis != null -> {
                    // Format selector stays clean and accessible right at the top.
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutputContainer.entries.forEach { container ->
                            val compatible = container in compatibleContainers
                            FilterChip(
                                selected = state.selectedContainer == container,
                                onClick = { if (compatible) viewModel.selectContainer(container) },
                                enabled = compatible && !state.isExporting,
                                label = {
                                    Text(
                                        if (container.isAudioOnly) "${container.name} · Audio" else container.name,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            )
                        }
                    }

                    if (compatibleContainers.isEmpty()) {
                        Text(
                            "These streams have no stream-copy container match. Open More options to switch to Precision mode or adjust streams.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    // Dedicated full-width disclosure bar for advanced export options (never crowds or wraps).
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showMoreOptions = !showMoreOptions }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    "More options",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (state.isAudioOnlySelected) "Mode · Streams" else "Mode · Resolution · Rotation · Streams",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                if (showMoreOptions) "Hide ▲" else "Show ▼",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Collapsible advanced export options (Mode, Resolution, Mute, Rotation, Streams).
                    AnimatedVisibility(visible = showMoreOptions) {
                        Column(
                            modifier = Modifier.padding(top = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Processing mode", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = state.selectedMode == mode,
                                        onClick = { viewModel.selectMode(mode) },
                                        enabled = !state.isExporting,
                                        label = {
                                            Text(
                                                if (mode == ExportMode.FAST_STREAM_COPY) "Fast copy (default)" else "Precision",
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    )
                                }
                            }
                            Text(
                                if (!state.requiresReencode) {
                                    if (trimMode == TrimMode.REMOVE_SELECTION) {
                                        "Zero re-encoding: stream-copies the before/after parts and stitches them directly at keyframe boundaries."
                                    } else {
                                        "Zero re-encoding: copies streams directly for instant speed and original quality (keyframe boundaries)."
                                    }
                                } else {
                                    "Re-encodes the exported range for frame-accurate boundaries or scaled resolution (subtitles excluded)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (!state.isAudioOnlySelected) {
                                Text("Resolution", style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ResolutionPreset.entries.forEach { preset ->
                                        FilterChip(
                                            selected = state.resolutionPreset == preset,
                                            onClick = { viewModel.setResolutionPreset(preset) },
                                            enabled = !state.isExporting,
                                            label = {
                                                Text(
                                                    if (preset == ResolutionPreset.ORIGINAL) "Original (Copy)" else preset.label,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                }

                                Text("Audio & Rotation", style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (state.hasAvailableAudio) {
                                        FilterChip(
                                            selected = state.isAudioMuted,
                                            onClick = { viewModel.toggleMuteAudio() },
                                            enabled = !state.isExporting,
                                            label = {
                                                Text(
                                                    if (state.isAudioMuted) "Audio muted" else "Mute audio",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                    listOf(0, 90, 180, 270).forEach { deg ->
                                        FilterChip(
                                            selected = state.rotationDegrees == deg,
                                            onClick = { viewModel.setRotation(deg) },
                                            enabled = !state.isExporting,
                                            label = {
                                                Text(
                                                    if (deg == 0) "0°" else "↻ ${deg}°",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                }
                            }

                            if (state.hasAvailableAudio) {
                                Text("Audio Fade & Volume Boost", style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Fade In:", style = MaterialTheme.typography.labelSmall)
                                    listOf(0f to "Off", 1f to "1s", 2f to "2s", 3f to "3s").forEach { (sec, label) ->
                                        FilterChip(
                                            selected = state.fadeInSeconds == sec,
                                            onClick = { viewModel.setFadeInSeconds(sec) },
                                            enabled = !state.isExporting,
                                            label = { Text(label, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Fade Out:", style = MaterialTheme.typography.labelSmall)
                                    listOf(0f to "Off", 1f to "1s", 2f to "2s", 3f to "3s").forEach { (sec, label) ->
                                        FilterChip(
                                            selected = state.fadeOutSeconds == sec,
                                            onClick = { viewModel.setFadeOutSeconds(sec) },
                                            enabled = !state.isExporting,
                                            label = { Text(label, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Volume:", style = MaterialTheme.typography.labelSmall)
                                    listOf(1.0f to "100%", 1.25f to "125%", 1.5f to "150%", 2.0f to "200%").forEach { (vol, label) ->
                                        FilterChip(
                                            selected = state.volumeBoostRatio == vol,
                                            onClick = { viewModel.setVolumeBoostRatio(vol) },
                                            enabled = !state.isExporting,
                                            label = { Text(label, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text("Streams", style = MaterialTheme.typography.titleSmall)
                            if (state.isAudioOnlySelected && state.analysis.streams.any { it.type == MediaStreamType.VIDEO }) {
                                Text(
                                    "Tap a video stream to switch back to video export.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            state.analysis.streams.filter { it.type != MediaStreamType.OTHER }.forEach { stream ->
                                val supportedByMode = when {
                                    // Keep video rows available so users can switch back after
                                    // selecting an audio-only output container.
                                    state.isAudioOnlySelected -> stream.type == MediaStreamType.AUDIO || stream.type == MediaStreamType.VIDEO
                                    state.requiresReencode -> stream.type == MediaStreamType.VIDEO || stream.type == MediaStreamType.AUDIO
                                    else -> true
                                }
                                StreamRow(
                                    stream = stream,
                                    checked = stream.index in state.selectedStreamIndexes,
                                    enabled = supportedByMode && !state.isExporting
                                ) {
                                    if (!state.isExporting) viewModel.toggleStream(stream)
                                }
                            }
                        }
                    }

                    val hasPrimaryTrack = if (state.isAudioOnlySelected) {
                        state.selectedStreamIndexes.any { idx ->
                            state.analysis.streams.any { it.index == idx && it.type == MediaStreamType.AUDIO }
                        }
                    } else {
                        state.selectedStreamIndexes.any { idx ->
                            state.analysis.streams.any { it.index == idx && it.type == MediaStreamType.VIDEO }
                        }
                    }
                    val canExport = !state.isInspecting &&
                        !state.isExporting &&
                        state.selectedContainer != null &&
                        hasPrimaryTrack &&
                        exportedDurationMs > 0L

                    // Save action buttons grouped cleanly with clear primary/secondary visual hierarchy.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                state.selectedContainer?.let { container ->
                                    if (directSaveAvailable) onQuickExport(container) else onChooseOutput(container)
                                }
                            },
                            enabled = canExport,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val actionLabel = when {
                                state.isExporting -> "Exporting…"
                                directSaveAvailable && state.isAudioOnlySelected -> "Save to Music"
                                directSaveAvailable && trimMode == TrimMode.REMOVE_SELECTION -> "Cut out & save to Videos"
                                directSaveAvailable -> "Save to Videos"
                                state.isAudioOnlySelected -> "Extract audio (${state.selectedContainer?.name})"
                                trimMode == TrimMode.REMOVE_SELECTION -> "Cut out & export"
                                else -> "Choose output and export"
                            }
                            Text(
                                actionLabel,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (directSaveAvailable) {
                            OutlinedButton(
                                onClick = { state.selectedContainer?.let(onChooseOutput) },
                                enabled = canExport,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Save to another folder…",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (state.isExporting) {
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                Text(state.status ?: "Exporting…", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = viewModel::cancelExport,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Cancel export") }
            } else if (state.status != null) {
                Text(state.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (state.error != null && state.analysis != null) {
                Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun StreamRow(stream: MediaStream, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val type = when (stream.type) {
        MediaStreamType.VIDEO -> "Video"
        MediaStreamType.AUDIO -> "Audio"
        MediaStreamType.SUBTITLE -> "Subtitle"
        MediaStreamType.OTHER -> "Other"
    }
    val details = buildList {
        stream.title?.takeIf(String::isNotBlank)?.let(::add)
        stream.language?.takeIf(String::isNotBlank)?.let { add(it.uppercase(Locale.ROOT)) }
        add(stream.codec)
        add("#${stream.index}")
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = { onToggle() })
        Text(
            "$type · $details",
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun formatFileSize(bytes: Long): String {
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ROOT, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.ROOT, "%.1f MB", mb)
    return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0)
}
