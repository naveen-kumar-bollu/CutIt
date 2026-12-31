package com.cutit.videocutter.ui.editor

import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.ExoPlayer
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.ui.components.VisualCropOverlay
import com.cutit.videocutter.ui.theme.CutItMediaBackdrop
import kotlinx.coroutines.flow.StateFlow

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun CropEditorDialog(
    player: ExoPlayer,
    playheadState: StateFlow<Long>,
    isPlaying: Boolean,
    frameAspectRatio: Float,
    sourceWidth: Int = 0,
    sourceHeight: Int = 0,
    rotationDegrees: Int,
    initialCropRect: CropRect?,
    canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
    onCanvasAspectRatioChange: (CanvasAspectRatio) -> Unit = {},
    onTogglePlayback: () -> Unit,
    onDismiss: () -> Unit,
    onApply: (CropRect?) -> Unit
) {
    val playheadMs by playheadState.collectAsStateWithLifecycle()
    var draftCrop by remember(initialCropRect) { mutableStateOf(initialCropRect ?: CropRect()) }
    val aspect = frameAspectRatio.coerceIn(0.25f, 4f)
    val rotatedAspect = if (rotationDegrees == 90 || rotationDegrees == 270) 1f / aspect else aspect
    val isQuarterTurn = rotationDegrees == 90 || rotationDegrees == 270

    fun cropForPreset(preset: CropAspectRatio): CropRect {
        val targetRatio = preset.ratio ?: return CropRect(preset = CropAspectRatio.FREE)
        // The crop rectangle is stored in source-frame fractions, so convert the
        // desired pixel ratio using the source frame's aspect ratio.
        val normalizedRatio = targetRatio / aspect
        val widthFraction: Float
        val heightFraction: Float
        if (normalizedRatio >= 1f) {
            widthFraction = 1f
            heightFraction = 1f / normalizedRatio
        } else {
            widthFraction = normalizedRatio
            heightFraction = 1f
        }
        val left = (1f - widthFraction) / 2f
        val top = (1f - heightFraction) / 2f
        return CropRect(
            leftFrac = left,
            topFrac = top,
            rightFrac = left + widthFraction,
            bottomFrac = top + heightFraction,
            preset = preset
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                // Top bar: Cancel | Crop | Done
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "Cancel",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        )
                    }
                    Text(
                        "Crop",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = { onApply(draftCrop.takeUnless { it.isDefault }) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "Done",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                // Centered video preview with crisp crop frame overlay
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 420.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val displayWidth = minOf(maxWidth, maxHeight * rotatedAspect)
                        val displayHeight = displayWidth / rotatedAspect
                        val viewportSourceWidth = if (isQuarterTurn) displayHeight else displayWidth
                        val viewportSourceHeight = if (isQuarterTurn) displayWidth else displayHeight
                        Box(
                            modifier = Modifier
                                .width(displayWidth)
                                .height(displayHeight)
                                .background(CutItMediaBackdrop),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .requiredSize(viewportSourceWidth, viewportSourceHeight)
                                    .graphicsLayer { rotationZ = rotationDegrees.toFloat() },
                                contentAlignment = Alignment.Center
                            ) {
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { viewContext ->
                                        TextureView(viewContext).also { textureView ->
                                            textureView.tag = player
                                            player.setVideoTextureView(textureView)
                                        }
                                    },
                                    update = { textureView ->
                                        if (textureView.tag !== player) {
                                            textureView.tag = player
                                            player.setVideoTextureView(textureView)
                                        }
                                    },
                                    onRelease = { textureView ->
                                        textureView.tag = null
                                        player.clearVideoTextureView(textureView)
                                    }
                                )
                                VisualCropOverlay(
                                    cropRect = draftCrop,
                                    onCropChange = { draftCrop = it },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Drag corners to resize or drag inside to move",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                // Controls card: ASPECT RATIO + BACKGROUND BLUR pill rows
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "ASPECT RATIO",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CropAspectRatio.entries.forEach { preset ->
                                    CropOptionPill(
                                        label = preset.label,
                                        selected = draftCrop.preset == preset,
                                        onClick = { draftCrop = cropForPreset(preset) }
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "BACKGROUND BLUR",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CanvasAspectRatio.entries.forEach { ratio ->
                                    CropOptionPill(
                                        label = ratio.label,
                                        selected = canvasAspectRatio == ratio,
                                        onClick = { onCanvasAspectRatioChange(ratio) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom docked transport bar: Play | dimensions • timecode | Reset
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 1.dp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(onClick = onTogglePlayback),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause crop preview" else "Play crop preview",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    val cropDimensions = if (sourceWidth > 0 && sourceHeight > 0) {
                        "${(sourceWidth * draftCrop.widthFrac).toInt()} × ${(sourceHeight * draftCrop.heightFrac).toInt()}"
                    } else {
                        "${(draftCrop.widthFrac * 100).toInt()}% × ${(draftCrop.heightFrac * 100).toInt()}%"
                    }
                    Text(
                        "$cropDimensions  •  ${Timecode.formatCompact(playheadMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                        maxLines = 1
                    )

                    TextButton(
                        onClick = { draftCrop = CropRect() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Replay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Reset",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CropOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
