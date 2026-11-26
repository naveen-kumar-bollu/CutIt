package com.cutit.videocutter.ui.export

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Export", style = MaterialTheme.typography.titleLarge)
                    Text(
                        activeOptionsSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (estimatedBytes != null && !state.isInspecting) {
                    Text(
                        "Est. ${formatFileSize(estimatedBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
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
                                    Text(if (container.isAudioOnly) "${container.name} · Audio" else container.name)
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

                    // Primary one-tap export button (Movies/CutIt on Android 10+, or file picker on older APIs).
                    Button(
                        onClick = {
                            state.selectedContainer?.let { container ->
                                if (directSaveAvailable) onQuickExport(container) else onChooseOutput(container)
                            }
                        },
                        enabled = canExport,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val actionLabel = when {
                            state.isExporting -> "Exporting…"
                            directSaveAvailable && state.isAudioOnlySelected -> "Save audio to Music/CutIt"
                            directSaveAvailable && trimMode == TrimMode.REMOVE_SELECTION -> "Cut out & save to Movies/CutIt"
                            directSaveAvailable -> "Save to Movies/CutIt"
                            state.isAudioOnlySelected -> "Extract audio (${state.selectedContainer?.name})"
                            trimMode == TrimMode.REMOVE_SELECTION -> "Cut out & export"
                            else -> "Choose output and export"
                        }
                        Text(actionLabel)
                    }

                    // Secondary row: "Save to another folder…" + "More options" toggle (keeps screen uncluttered).
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (directSaveAvailable) {
                            TextButton(
                                onClick = { state.selectedContainer?.let(onChooseOutput) },
                                enabled = canExport,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) { Text("Save to another folder…", style = MaterialTheme.typography.labelMedium) }
                        } else {
                            Text("", style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = { showMoreOptions = !showMoreOptions },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (showMoreOptions) "Hide options ▲" else "More options ▼",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Collapsible advanced export options (Resolution, Mode, Mute, Rotation, Streams).
                    AnimatedVisibility(visible = showMoreOptions) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Text("Processing mode", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = state.selectedMode == mode,
                                        onClick = { viewModel.selectMode(mode) },
                                        enabled = !state.isExporting,
                                        label = { Text(if (mode == ExportMode.FAST_STREAM_COPY) "Fast copy (default)" else "Precision") }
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
                                                Text(if (preset == ResolutionPreset.ORIGINAL) "Original (Copy)" else preset.label)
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
                                            label = { Text(if (state.isAudioMuted) "Audio muted" else "Mute audio") }
                                        )
                                    }
                                    listOf(0, 90, 180, 270).forEach { deg ->
                                        FilterChip(
                                            selected = state.rotationDegrees == deg,
                                            onClick = { viewModel.setRotation(deg) },
                                            enabled = !state.isExporting,
                                            label = { Text(if (deg == 0) "0°" else "↻ ${deg}°") }
                                        )
                                    }
                                }
                            }

                            Text("Streams", style = MaterialTheme.typography.titleSmall)
                            state.analysis.streams.filter { it.type != MediaStreamType.OTHER }.forEach { stream ->
                                val supportedByMode = when {
                                    state.isAudioOnlySelected -> stream.type == MediaStreamType.AUDIO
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
