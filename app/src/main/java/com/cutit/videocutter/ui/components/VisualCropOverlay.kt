package com.cutit.videocutter.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import kotlin.math.roundToInt

@Composable
fun VisualCropOverlay(
    cropRect: CropRect,
    onCropChange: (CropRect) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val leftPx = (cropRect.leftFrac * widthPx).coerceIn(0f, widthPx - 20f)
        val topPx = (cropRect.topFrac * heightPx).coerceIn(0f, heightPx - 20f)
        val rightPx = (cropRect.rightFrac * widthPx).coerceIn(leftPx + 20f, widthPx)
        val bottomPx = (cropRect.bottomFrac * heightPx).coerceIn(topPx + 20f, heightPx)

        val rectWidth = rightPx - leftPx
        val rectHeight = bottomPx - topPx

        // Dark dimming outside crop box + rule-of-thirds grid inside crop box
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerPath = Path().apply {
                addRect(Rect(0f, 0f, size.width, size.height))
            }
            val innerPath = Path().apply {
                addRect(Rect(leftPx, topPx, rightPx, bottomPx))
            }
            val overlayPath = Path().apply {
                op(outerPath, innerPath, androidx.compose.ui.graphics.PathOperation.Difference)
            }

            // Draw dark background outside crop area
            drawPath(overlayPath, color = Color.Black.copy(alpha = 0.55f))

            // Draw crop bounding box border
            drawRect(
                color = Color.White,
                topLeft = Offset(leftPx, topPx),
                size = Size(rectWidth, rectHeight),
                style = Stroke(width = 3.dp.toPx())
            )

            // Rule of thirds grid lines
            val thirdW = rectWidth / 3f
            val thirdH = rectHeight / 3f
            val gridColor = Color.White.copy(alpha = 0.4f)
            val strokePx = 1.dp.toPx()

            // Vertical grid lines
            drawLine(gridColor, Offset(leftPx + thirdW, topPx), Offset(leftPx + thirdW, bottomPx), strokePx)
            drawLine(gridColor, Offset(leftPx + 2 * thirdW, topPx), Offset(leftPx + 2 * thirdW, bottomPx), strokePx)

            // Horizontal grid lines
            drawLine(gridColor, Offset(leftPx, topPx + thirdH), Offset(rightPx, topPx + thirdH), strokePx)
            drawLine(gridColor, Offset(leftPx, topPx + 2 * thirdH), Offset(rightPx, topPx + 2 * thirdH), strokePx)
        }

        // Handle Drag Gestures Helper
        fun updateCrop(
            nLeftPx: Float = leftPx,
            nTopPx: Float = topPx,
            nRightPx: Float = rightPx,
            nBottomPx: Float = bottomPx
        ) {
            var cLeft = (nLeftPx / widthPx).coerceIn(0f, 0.85f)
            var cTop = (nTopPx / heightPx).coerceIn(0f, 0.85f)
            var cRight = (nRightPx / widthPx).coerceIn(cLeft + 0.1f, 1f)
            var cBottom = (nBottomPx / heightPx).coerceIn(cTop + 0.1f, 1f)

            // Enforce aspect ratio constraint if set
            val ratio = cropRect.preset.ratio
            if (ratio != null && ratio > 0f) {
                val currentW = cRight - cLeft
                val targetH = currentW / ratio
                if (cTop + targetH <= 1f) {
                    cBottom = cTop + targetH
                } else {
                    cTop = (cBottom - targetH).coerceAtLeast(0f)
                }
            }

            onCropChange(
                CropRect(
                    leftFrac = cLeft,
                    topFrac = cTop,
                    rightFrac = cRight,
                    bottomFrac = cBottom,
                    preset = cropRect.preset
                )
            )
        }

        val handleSizePx = 28.dp.value

        // Top-Left Corner Handle
        Box(
            modifier = Modifier
                .offset { IntOffset((leftPx - handleSizePx / 2f).roundToInt(), (topPx - handleSizePx / 2f).roundToInt()) }
                .size(28.dp)
                .background(Color.White, CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        updateCrop(nLeftPx = leftPx + dragAmount.x, nTopPx = topPx + dragAmount.y)
                    }
                }
        )

        // Top-Right Corner Handle
        Box(
            modifier = Modifier
                .offset { IntOffset((rightPx - handleSizePx / 2f).roundToInt(), (topPx - handleSizePx / 2f).roundToInt()) }
                .size(28.dp)
                .background(Color.White, CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        updateCrop(nRightPx = rightPx + dragAmount.x, nTopPx = topPx + dragAmount.y)
                    }
                }
        )

        // Bottom-Left Corner Handle
        Box(
            modifier = Modifier
                .offset { IntOffset((leftPx - handleSizePx / 2f).roundToInt(), (bottomPx - handleSizePx / 2f).roundToInt()) }
                .size(28.dp)
                .background(Color.White, CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        updateCrop(nLeftPx = leftPx + dragAmount.x, nBottomPx = bottomPx + dragAmount.y)
                    }
                }
        )

        // Bottom-Right Corner Handle
        Box(
            modifier = Modifier
                .offset { IntOffset((rightPx - handleSizePx / 2f).roundToInt(), (bottomPx - handleSizePx / 2f).roundToInt()) }
                .size(28.dp)
                .background(Color.White, CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        updateCrop(nRightPx = rightPx + dragAmount.x, nBottomPx = bottomPx + dragAmount.y)
                    }
                }
        )
    }
}
