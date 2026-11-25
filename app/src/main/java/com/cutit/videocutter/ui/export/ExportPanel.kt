package com.cutit.videocutter.ui.export

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    onChooseOutput: (OutputContainer) -> Unit,
    modifier: Modifier = Modifier
) {
    val compatibleContainers = state.compatibleContainers(trimMode)
    val estimatedBytes = viewModel.estimateOutputBytes(metadata, exportedDurationMs)
    val requiresReencode = state.selectedMode == ExportMode.PRECISION ||
        trimMode == TrimMode.REMOVE_SELECTION ||
        state.resolutionPreset != ResolutionPreset.ORIGINAL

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
                Text("Export", style = MaterialTheme.typography.titleLarge)
                if (estimatedBytes != null && !state.isInspecting) {
                    Text(
                        "Est. ${formatFileSize(estimatedBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text("Processing mode", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.selectedMode == mode,
                        onClick = { viewModel.selectMode(mode) },
                        enabled = !state.isExporting,
                        label = { Text(if (mode == ExportMode.FAST_STREAM_COPY) "Fast copy" else "Precision") }
                    )
                }
            }
            Text(
                when {
                    trimMode == TrimMode.REMOVE_SELECTION ->
                        "Cutting out a middle section automatically re-encodes and stitches the remaining segments cleanly (video + audio only)."
                    state.selectedMode == ExportMode.FAST_STREAM_COPY ->
                        "Copies selected streams without re-encoding for speed and original quality. Boundaries follow nearest keyframes."
                    else ->
                        "Decodes and re-encodes the selected range for frame-accurate boundaries and optional resizing (subtitles excluded)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when {
                state.isInspecting -> Text("Checking source streams…", style = MaterialTheme.typography.bodySmall)
                state.analysis == null && state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                state.analysis != null -> {
                    Text("Output format", style = MaterialTheme.typography.titleSmall)
                    val sourceContainer = state.analysis.sourceContainer
                    Text(
                        when {
                            state.selectedContainer?.isAudioOnly == true ->
                                "Extracting audio only to M4A."
                            state.selectedContainer == null && sourceContainer != null ->
                                "Source is ${sourceContainer.name}. Select a compatible output format below."
                            state.selectedContainer == sourceContainer && sourceContainer != null && !requiresReencode ->
                                "Keeping the source ${sourceContainer.name} container with stream copy."
                            state.selectedContainer == sourceContainer && sourceContainer != null ->
                                "Keeping ${sourceContainer.name} container with re-encoding."
                            state.selectedContainer != null && sourceContainer != null ->
                                "${sourceContainer.name} → ${state.selectedContainer.name} selected."
                            else -> "Choose an output format below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (compatibleContainers.isEmpty()) {
                        Text(
                            "These selected streams have no supported container combination. Try Precision mode or adjust streams.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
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

                    // Quick export tools (Mute audio, Rotation, Resolution)
                    if (!state.isAudioOnlySelected) {
                        Text("Quick adjustments", style = MaterialTheme.typography.titleSmall)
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

                        Text("Resolution (scales in Precision mode)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ResolutionPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.resolutionPreset == preset,
                                    onClick = { viewModel.setResolutionPreset(preset) },
                                    enabled = !state.isExporting,
                                    label = { Text(preset.label) }
                                )
                            }
                        }
                    }

                    Text("Streams", style = MaterialTheme.typography.titleSmall)
                    state.analysis.streams.filter { it.type != MediaStreamType.OTHER }.forEach { stream ->
                        val supportedByMode = when {
                            state.isAudioOnlySelected -> stream.type == MediaStreamType.AUDIO
                            requiresReencode -> stream.type == MediaStreamType.VIDEO || stream.type == MediaStreamType.AUDIO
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

                    Button(
                        onClick = { state.selectedContainer?.let(onChooseOutput) },
                        enabled = canExport,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val actionLabel = when {
                            state.isExporting -> "Exporting…"
                            state.isAudioOnlySelected -> "Extract audio (${state.selectedContainer?.name})"
                            trimMode == TrimMode.REMOVE_SELECTION -> "Cut out & export"
                            else -> "Choose output and export"
                        }
                        Text(actionLabel)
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
