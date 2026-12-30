package com.cutit.videocutter.ui.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.domain.timecode.Timecode
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

@Composable
fun CompactTrimModeButton(
    label: String,
    selected: Boolean,
    selectedColor: Color,
    selectedTextColor: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) selectedColor else Color.Transparent
    ) {
        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) selectedTextColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
fun PlayheadTimecode(
    playhead: StateFlow<Long>,
    durationMs: Long,
    rotationDegrees: Int,
    modifier: Modifier = Modifier
) {
    val positionMs by playhead.collectAsStateWithLifecycle()
    val rotationTag = if (rotationDegrees != 0) "  ·  ↻$rotationDegrees°" else ""
    Text(
        "${Timecode.formatSeconds(positionMs)} / ${Timecode.formatSeconds(durationMs)}$rotationTag",
        modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
fun CompactSeekButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = description, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun BoundaryStepper(
    modifier: Modifier,
    label: String,
    time: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(
                label,
                modifier = Modifier.padding(start = 6.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onMinus) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label")
                }
                Text(time, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                IconButton(onClick = onPlus) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase $label")
                }
            }
        }
    }
}

@Composable
fun TimelineZoomBar(
    zoomLevel: Float,
    canPanLeft: Boolean,
    canPanRight: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetZoom: () -> Unit,
    onPanLeft: () -> Unit,
    onPanRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onZoomOut, enabled = zoomLevel > 1.01f) {
            Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out timeline")
        }
        Text(
            String.format(Locale.ROOT, "%.0f×", zoomLevel),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        IconButton(onClick = onZoomIn, enabled = zoomLevel < 15.9f) {
            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in timeline")
        }
        if (zoomLevel > 1.01f) {
            TextButton(onClick = onResetZoom, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Fit", style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onPanLeft, enabled = canPanLeft) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Pan timeline left")
            }
            IconButton(onClick = onPanRight, enabled = canPanRight) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Pan timeline right")
            }
        }
    }
}

@Composable
fun ExportCompletedBanner(
    item: ExportHistoryItem,
    onOpen: (ExportHistoryItem) -> Unit,
    onShare: (ExportHistoryItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "Export saved",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    item.displayName ?: item.container.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = { onOpen(item) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) { Text("Open", style = MaterialTheme.typography.labelSmall) }
            FilledTonalButton(
                onClick = { onShare(item) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) { Text("Share", style = MaterialTheme.typography.labelSmall) }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss export notice",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun EditorToolDock(editorState: EditorUiState, selectedToolTab: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        Triple(Icons.Rounded.ContentCut, "Trim", false),
        Triple(
            Icons.Rounded.Crop,
            "Crop",
            editorState.cropRect?.isDefault == false ||
                editorState.canvasAspectRatio != com.cutit.videocutter.domain.model.CanvasAspectRatio.ORIGINAL ||
                editorState.extraClips.any { it.cropRect?.isDefault == false }
        ),
        Triple(Icons.Rounded.Tune, "Adjust", !editorState.adjustments.isDefault),
        Triple(
            Icons.Rounded.Speed,
            "Speed",
            editorState.exportPlaybackSpeed != 1f || editorState.isReversed || editorState.extraClips.any { it.playbackSpeed != 1f }
        ),
        Triple(
            Icons.Rounded.GraphicEq,
            "Audio",
            editorState.audioSegments.isNotEmpty() || editorState.externalAudio != null
        ),
        Triple(Icons.Rounded.Layers, "Merge", editorState.extraClips.isNotEmpty())
    )
    val effectiveSelectedTab = if (selectedToolTab == -1) 0 else selectedToolTab
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_floating_dock"),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEachIndexed { index, (icon, label, hasEdits) ->
                    val selected = effectiveSelectedTab == index
                    val containerColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        animationSpec = spring(stiffness = 480f, dampingRatio = 0.85f),
                        label = "dock_pill_bg_$index"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = when {
                            selected -> MaterialTheme.colorScheme.onPrimaryContainer
                            hasEdits -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = spring(stiffness = 480f, dampingRatio = 0.85f),
                        label = "dock_pill_fg_$index"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(containerColor)
                            .clickable { onSelect(index) }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .testTag("dock_tool_${label.lowercase(Locale.ROOT)}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            if (hasEdits) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 5.dp, y = (-2).dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}
