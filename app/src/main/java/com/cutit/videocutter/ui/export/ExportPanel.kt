package com.cutit.videocutter.ui.export

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.data.media.MediaStoreOutputHelper
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.MediaStream
import com.cutit.videocutter.domain.model.MediaStreamType
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.VideoMetadata
import com.cutit.videocutter.domain.timecode.Timecode
import java.util.Locale

@Composable
fun ExportPanel(
    state: ExportUiState,
    exportedDurationMs: Long,
    viewModel: ExportViewModel,
    onQuickExport: (OutputContainer) -> Unit,
    onChooseOutput: (OutputContainer) -> Unit,
    onDismiss: () -> Unit,
    sourceMetadata: VideoMetadata? = null,
    directSaveByDefault: Boolean = true,
    editSummary: String? = null,
    forcedReencode: Boolean = false,
    forcedReencodeReason: String? = null,
    modifier: Modifier = Modifier
) {
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var showTrackInfo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sourceMetadata?.title, sourceMetadata?.artist) {
        if (sourceMetadata != null) {
            viewModel.prefillTrackMetadata(sourceMetadata.title, sourceMetadata.artist)
        }
    }
    val compatible = state.compatibleContainers()
    val audioOnly = state.isAudioOnlySelected
    val isGif = state.isGifSelected
    val visibleFormats = if (audioOnly) compatible.filter { it.isAudioOnly } else compatible.filterNot { it.isAudioOnly }
    val audioFormats = compatible.filter { it.isAudioOnly }
    val videoFormats = compatible.filterNot { it.isAudioOnly }
    val directSaveAvailable = MediaStoreOutputHelper.isDirectSaveSupported
    val streams = state.analysis?.streams.orEmpty().filter { it.type != MediaStreamType.OTHER }
    val hasPrimaryStream = if (audioOnly) {
        state.selectedStreamIndexes.any { id -> streams.any { it.index == id && it.type == MediaStreamType.AUDIO } }
    } else {
        state.selectedStreamIndexes.any { id -> streams.any { it.index == id && it.isVideoTrack } }
    }
    val canExport = !state.isInspecting && !state.isExporting && state.selectedContainer != null && hasPrimaryStream && exportedDurationMs > 0L
    val estimatedBytes = viewModel.estimateOutputBytes(sourceMetadata, exportedDurationMs)

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Export Settings", style = MaterialTheme.typography.headlineSmall)
                val durationSummary = buildList {
                    sourceMetadata?.durationMs?.takeIf { it > 0L }?.let { add("Source ${Timecode.formatCompact(it)}") }
                    if (exportedDurationMs > 0L) add("Output ${Timecode.formatCompact(exportedDurationMs)}")
                    estimatedBytes?.let { add("~${formatFileSize(it)}") }
                }.joinToString(" · ")
                if (durationSummary.isNotBlank()) {
                    Text(durationSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Close export settings")
            }
        }
        if (!editSummary.isNullOrBlank()) {
            Text(
                editSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        when {
            state.isInspecting -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Reading streams…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.analysis == null && state.error != null -> {
                Text(state.error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::retryInspection) { Text("Retry") }
            }
            state.analysis != null -> {
                val hasVideo = streams.any { it.isVideoTrack }
                if (hasVideo) {
                    SettingsLabel("QUICK PRESETS")
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExportPreset.entries.forEach { preset ->
                            val isSelected = when (preset) {
                                ExportPreset.ORIGINAL -> !audioOnly && !isGif && state.targetSizeMb == null && state.resolutionPreset == ResolutionPreset.ORIGINAL && state.selectedMode == ExportMode.FAST_STREAM_COPY
                                ExportPreset.WHATSAPP_16MB -> !audioOnly && !isGif && state.targetSizeMb == 16
                                ExportPreset.WHATSAPP_480P -> state.targetSizeMb == null && state.resolutionPreset == ResolutionPreset.P480 && !isGif && !audioOnly
                                ExportPreset.SOCIAL_720P -> state.targetSizeMb == null && state.resolutionPreset == ResolutionPreset.P720 && !isGif && !audioOnly
                                ExportPreset.YOUTUBE_1080P -> state.targetSizeMb == null && state.resolutionPreset == ResolutionPreset.P1080 && state.normalizeAudio && !isGif && !audioOnly
                                ExportPreset.AUDIO_MP3 -> state.selectedContainer == OutputContainer.MP3
                                ExportPreset.GIF -> isGif
                            }
                            FilterChip(
                                selected = isSelected,
                                enabled = !state.isExporting && (preset != ExportPreset.AUDIO_MP3 || state.hasAvailableAudio),
                                onClick = { viewModel.applyPreset(preset) },
                                label = { Text(preset.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                SettingsLabel("FORMAT")
                FormatGrid(
                    formats = if (visibleFormats.isNotEmpty()) visibleFormats else compatible,
                    selected = state.selectedContainer,
                    enabled = !state.isExporting,
                    onSelect = viewModel::selectContainer
                )

                if (!isGif) {
                    SettingsLabel("PROCESSING MODE")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportMode.entries.forEach { mode ->
                            val fast = mode == ExportMode.FAST_STREAM_COPY
                            ExportModeCard(
                                modifier = Modifier.weight(1f),
                                title = if (fast) "Fast (Lossless)" else "Exact (Re-encode)",
                                detail = if (fast) "Instant, original quality" else "Frame-accurate & filters",
                                selected = state.selectedMode == mode || (forcedReencode && !fast && state.selectedMode != ExportMode.PRECISION),
                                enabled = !state.isExporting && !(forcedReencode && fast),
                                onClick = { viewModel.selectMode(mode) }
                            )
                        }
                    }
                    if (forcedReencode) {
                        Text(
                            if (!forcedReencodeReason.isNullOrBlank()) "Exact mode required for: $forcedReencodeReason."
                            else "Exact mode is required for this edit.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!audioOnly) {
                    SettingsLabel("RESOLUTION")
                    ResolutionPreset.entries.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { preset ->
                                FilterChip(
                                    modifier = Modifier.weight(1f),
                                    selected = state.resolutionPreset == preset,
                                    onClick = { viewModel.setResolutionPreset(preset) },
                                    enabled = !state.isExporting,
                                    label = {
                                        Text(
                                            if (preset == ResolutionPreset.ORIGINAL) "Original" else preset.label,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (!isGif) {
                        SettingsLabel("TARGET SIZE")
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(null to "Auto", 10 to "10 MB", 16 to "16 MB", 25 to "25 MB", 50 to "50 MB").forEach { (mb, label) ->
                                FilterChip(
                                    selected = state.targetSizeMb == mb,
                                    enabled = !state.isExporting,
                                    onClick = { viewModel.setTargetSizeMb(mb) },
                                    label = { Text(label, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }
                }

                if (state.hasAvailableAudio && !isGif) {
                    SettingsLabel("AUDIO")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Volume", modifier = Modifier.weight(0.75f), style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = state.volumeBoostRatio,
                            onValueChange = viewModel::setVolumeBoostRatio,
                            valueRange = 0f..2f,
                            enabled = !state.isExporting,
                            modifier = Modifier.weight(2f)
                        )
                        Text("${(state.volumeBoostRatio * 100).toInt()}%", modifier = Modifier.weight(0.55f), style = MaterialTheme.typography.labelMedium)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FadeSlider("Fade in", state.fadeInSeconds, !state.isExporting, Modifier.weight(1f), viewModel::setFadeInSeconds)
                        FadeSlider("Fade out", state.fadeOutSeconds, !state.isExporting, Modifier.weight(1f), viewModel::setFadeOutSeconds)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.isAudioMuted,
                            onClick = viewModel::toggleMuteAudio,
                            enabled = !state.isExporting,
                            label = { Text(if (state.isAudioMuted) "Audio muted" else "Mute audio", maxLines = 1, softWrap = false) }
                        )
                        FilterChip(
                            selected = state.normalizeAudio,
                            onClick = viewModel::toggleNormalizeAudio,
                            enabled = !state.isExporting && !state.isAudioMuted,
                            label = { Text("Normalize loudness", maxLines = 1, softWrap = false) }
                        )
                    }
                }

                if (audioOnly && state.selectedContainer?.supportsEmbeddedArtwork == true) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { showTrackInfo = !showTrackInfo },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Track info (Title / Artist / Album)", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Icon(
                                if (showTrackInfo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (showTrackInfo) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.trackTitle,
                                onValueChange = viewModel::setTrackTitle,
                                label = { Text("Title") },
                                singleLine = true,
                                enabled = !state.isExporting,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = state.trackArtist,
                                onValueChange = viewModel::setTrackArtist,
                                label = { Text("Artist") },
                                singleLine = true,
                                enabled = !state.isExporting,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = state.trackAlbum,
                                onValueChange = viewModel::setTrackAlbum,
                                label = { Text("Album") },
                                singleLine = true,
                                enabled = !state.isExporting,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                if (!audioOnly) {
                    SettingsLabel("ROTATION")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 90, 180, 270).forEach { degrees ->
                            FilterChip(
                                modifier = Modifier.weight(1f),
                                selected = state.rotationDegrees == degrees,
                                onClick = { viewModel.setRotation(degrees) },
                                enabled = !state.isExporting,
                                label = { Text("${degrees}°", maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { showAdvanced = !showAdvanced },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Text("Advanced · Streams (${streams.size})", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleSmall)
                        Icon(
                            if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!audioOnly && audioFormats.isNotEmpty()) {
                            SettingsLabel("AUDIO FORMAT")
                            FormatGrid(audioFormats, state.selectedContainer, !state.isExporting, viewModel::selectContainer)
                        }
                        if (videoFormats.isNotEmpty()) {
                            SettingsLabel("VIDEO & GIF FORMAT")
                            FormatGrid(videoFormats, state.selectedContainer, !state.isExporting, viewModel::selectContainer)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        streams.forEach { stream ->
                            val enabled = !state.isExporting && (!(state.requiresReencode || forcedReencode) || stream.type == MediaStreamType.VIDEO || stream.type == MediaStreamType.AUDIO)
                            StreamRow(stream, stream.index in state.selectedStreamIndexes, enabled) { viewModel.toggleStream(stream) }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    val savePath = if (directSaveAvailable && directSaveByDefault) {
                        when {
                            isGif -> "Pictures/CutIt"
                            audioOnly -> "Music"
                            else -> "Movies/CutIt"
                        }
                    } else "Choose location"
                    Text(
                        "Save to: $savePath",
                        Modifier.weight(1f).padding(start = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = { state.selectedContainer?.let { onDismiss(); onChooseOutput(it) } },
                        enabled = canExport
                    ) { Text("Change") }
                }
                Button(
                    onClick = {
                        state.selectedContainer?.let { container ->
                            if (directSaveAvailable && directSaveByDefault) onQuickExport(container)
                            else { onDismiss(); onChooseOutput(container) }
                        }
                    },
                    enabled = canExport,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val actionLabel = when {
                        isGif -> "Export GIF"
                        audioOnly -> "Export Audio"
                        else -> "Export Video"
                    }
                    Text(actionLabel, style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        if (state.isExporting) {
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            Text(state.status ?: "Exporting…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = viewModel::cancelExport, modifier = Modifier.fillMaxWidth()) { Text("Cancel export") }
        } else if (state.status != null) {
            Text(state.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (state.error != null && state.analysis != null) {
            Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SettingsLabel(label: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FormatGrid(
    formats: List<OutputContainer>,
    selected: OutputContainer?,
    enabled: Boolean,
    onSelect: (OutputContainer) -> Unit
) {
    formats.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { format ->
                FilterChip(
                    modifier = Modifier.weight(1f),
                    selected = selected == format,
                    onClick = { onSelect(format) },
                    enabled = enabled,
                    label = { Text(format.name, maxLines = 1, softWrap = false) }
                )
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ExportModeCard(
    modifier: Modifier,
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.heightIn(min = 56.dp).clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FadeSlider(
    label: String,
    value: Float,
    enabled: Boolean,
    modifier: Modifier,
    onValueChange: (Float) -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text("${value.toInt()}s", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = 0f..3f, steps = 2, enabled = enabled)
    }
}

@Composable
private fun StreamRow(stream: MediaStream, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val type = when {
        stream.isAttachedPicture -> "Cover Art"
        stream.type == MediaStreamType.VIDEO -> "Video"
        stream.type == MediaStreamType.AUDIO -> "Audio"
        stream.type == MediaStreamType.SUBTITLE -> "Subtitle"
        else -> "Other"
    }
    val details = buildList {
        stream.title?.takeIf(String::isNotBlank)?.let(::add)
        stream.language?.takeIf(String::isNotBlank)?.let { add(it.uppercase(Locale.ROOT)) }
        add(stream.codec)
        add("#${stream.index}")
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onToggle),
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

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    do {
        value /= 1024.0
        unitIndex++
    } while (value >= 1024.0 && unitIndex < units.lastIndex)
    return String.format(Locale.ROOT, "%.1f %s", value, units[unitIndex])
}
