package com.cutit.videocutter.ui.editor

import android.view.TextureView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.CanvasAspectRatio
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
        Surface(modifier = Modifier.fillMaxSize(), color = CutItMediaBackdrop) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Text(
                        "Crop",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = { onApply(draftCrop.takeUnless { it.isDefault }) }) { Text("Done") }
                }

                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val displayWidth = minOf(maxWidth, maxHeight * rotatedAspect)
                    val displayHeight = displayWidth / rotatedAspect
                    val viewportSourceWidth = if (isQuarterTurn) displayHeight else displayWidth
                    val viewportSourceHeight = if (isQuarterTurn) displayWidth else displayHeight
                    Box(
                        modifier = Modifier.width(displayWidth).height(displayHeight),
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
                Text(
                    "Drag a corner to resize or drag inside to reposition",
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Aspect ratio", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CropAspectRatio.entries.forEach { preset ->
                            FilterChip(
                                selected = draftCrop.preset == preset,
                                onClick = { draftCrop = cropForPreset(preset) },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Background blur", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CanvasAspectRatio.entries.forEach { ratio ->
                            FilterChip(
                                selected = canvasAspectRatio == ratio,
                                onClick = { onCanvasAspectRatioChange(ratio) },
                                label = { Text(ratio.label) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val cropDimensions = if (sourceWidth > 0 && sourceHeight > 0) {
                        "${(sourceWidth * draftCrop.widthFrac).toInt()} × ${(sourceHeight * draftCrop.heightFrac).toInt()}"
                    } else "${(draftCrop.widthFrac * 100).toInt()}% × ${(draftCrop.heightFrac * 100).toInt()}%"
                    Text(
                        cropDimensions,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Timecode.formatCompact(playheadMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        FilledTonalButton(
                            onClick = onTogglePlayback,
                            modifier = Modifier.padding(start = 10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause crop preview" else "Play crop preview"
                            )
                        }
                        TextButton(onClick = { draftCrop = CropRect() }) { Text("Reset") }
                    }
                }
            }
        }
    }
}
