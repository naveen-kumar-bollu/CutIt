package com.cutit.videocutter.ui.export

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.TrimSelection

@Composable
fun ExportPanel(
    state: ExportUiState,
    selection: TrimSelection,
    viewModel: ExportViewModel,
    onChooseOutput: (OutputContainer) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Export", style = MaterialTheme.typography.titleLarge)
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
                if (state.selectedMode == ExportMode.FAST_STREAM_COPY)
                    "Copies selected streams without re-encoding for speed and original quality. Boundaries follow packet/keyframe limits, so the result may not match the requested timestamps exactly."
                else
                    "Decodes and re-encodes the entire selected range for frame-aware boundaries. Uses MPEG-4 video and AAC audio in MP4, MKV, or MOV; subtitles are not included. This can take much longer and may reduce quality compared with the source.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when {
                state.isInspecting -> Text("Checking source streams…", style = MaterialTheme.typography.bodySmall)
                state.analysis == null && state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                state.analysis != null -> {
                    Text("Output container", style = MaterialTheme.typography.titleSmall)
                    val sourceContainer = state.analysis.sourceContainer
                    Text(
                        when {
                            state.selectedContainer == null && sourceContainer != null ->
                                "Source is ${sourceContainer.name}. Select a compatible output; choosing another format converts the container."
                            state.selectedContainer == sourceContainer && sourceContainer != null && state.selectedMode == ExportMode.FAST_STREAM_COPY ->
                                "Keeping the source ${sourceContainer.name} container and copying streams. Choose another compatible format below only if you want a remux."
                            state.selectedContainer == sourceContainer && sourceContainer != null ->
                                "Keeping the source ${sourceContainer.name} container. Precision mode re-encodes the selected video and audio."
                            state.selectedContainer != null && sourceContainer != null ->
                                "${sourceContainer.name} → ${state.selectedContainer.name} container change selected. Fast copy will remux compatible streams; precision mode also re-encodes video/audio."
                            else -> "Choose an output format below. The source format could not be detected."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.compatibleContainers.isEmpty()) {
                        Text("These selected streams have no supported stream-copy container combination.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutputContainer.entries.forEach { container ->
                            val compatible = container in state.compatibleContainers
                            FilterChip(
                                selected = state.selectedContainer == container,
                                onClick = { if (compatible) viewModel.selectContainer(container) },
                                enabled = compatible && !state.isExporting,
                                label = { Text(container.name) }
                            )
                        }
                    }
                    Text("Streams", style = MaterialTheme.typography.titleSmall)
                    state.analysis.streams.filter { it.type != MediaStreamType.OTHER }.forEach { stream ->
                        val supportedByMode = state.selectedMode == ExportMode.FAST_STREAM_COPY ||
                            stream.type == MediaStreamType.VIDEO || stream.type == MediaStreamType.AUDIO
                        StreamRow(stream = stream, checked = stream.index in state.selectedStreamIndexes, enabled = supportedByMode && !state.isExporting) {
                            if (!state.isExporting) viewModel.toggleStream(stream)
                        }
                    }
                    Button(
                        onClick = { state.selectedContainer?.let(onChooseOutput) },
                        enabled = !state.isInspecting && !state.isExporting && state.selectedContainer != null &&
                            state.selectedStreamIndexes.any { index -> state.analysis.streams.any { it.index == index && it.type == MediaStreamType.VIDEO } },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.isExporting) "Exporting…" else "Choose output and export")
                    }
                }
            }

            if (state.isExporting) {
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                Text(state.status ?: "Exporting…", style = MaterialTheme.typography.bodySmall)
                Button(onClick = viewModel::cancelExport, modifier = Modifier.fillMaxWidth()) { Text("Cancel export") }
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
        stream.language?.takeIf(String::isNotBlank)?.let(::add)
        add(stream.codec)
        add("stream ${stream.index}")
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = { onToggle() })
        Text("$type · $details", style = MaterialTheme.typography.bodyMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
