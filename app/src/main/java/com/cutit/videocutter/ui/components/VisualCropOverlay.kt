package com.cutit.videocutter.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.CropRect
import kotlin.math.abs
import kotlin.math.min

@Composable
fun VisualCropOverlay(
    cropRect: CropRect,
    onCropChange: (CropRect) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentCropRect by rememberUpdatedState(cropRect)
    val currentOnCropChange by rememberUpdatedState(onCropChange)
    val handleHitRadiusPx = with(LocalDensity.current) { 32.dp.toPx() }
    val cornerStrokePx = with(LocalDensity.current) { 2.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = "Crop editor. In Free mode, drag any edge to move that crop boundary. Drag a corner to resize, or drag inside the frame to move it."
            }
            .pointerInput(handleHitRadiusPx) {
                var activeHandle: CropHandle? = null
                detectDragGestures(
                    onDragStart = { point ->
                        val rect = currentCropRect
                        val left = rect.leftFrac * size.width
                        val top = rect.topFrac * size.height
                        val right = rect.rightFrac * size.width
                        val bottom = rect.bottomFrac * size.height
                        val corners = listOf(
                            CropHandle.TOP_LEFT to Offset(left, top),
                            CropHandle.TOP_RIGHT to Offset(right, top),
                            CropHandle.BOTTOM_LEFT to Offset(left, bottom),
                            CropHandle.BOTTOM_RIGHT to Offset(right, bottom)
                        )
                        val nearestCorner = corners.minByOrNull { (_, corner) ->
                            val dx = point.x - corner.x
                            val dy = point.y - corner.y
                            dx * dx + dy * dy
                        }
                        val nearestCornerDistance = nearestCorner?.let { (_, corner) ->
                            val dx = point.x - corner.x
                            val dy = point.y - corner.y
                            dx * dx + dy * dy
                        } ?: Float.MAX_VALUE
                        val cornerHitRadiusSquared = handleHitRadiusPx * handleHitRadiusPx
                        activeHandle = when {
                            nearestCorner != null && nearestCornerDistance <= cornerHitRadiusSquared -> nearestCorner.first
                            rect.preset.ratio == null -> {
                                // Treat the entire crop boundary as a handle, not just its midpoint.
                                // This makes long edges practical to grab on a phone screen.
                                val edgeDistances = buildList {
                                    if (point.y in top..bottom) add(CropHandle.LEFT_EDGE to abs(point.x - left))
                                    if (point.x in left..right) add(CropHandle.TOP_EDGE to abs(point.y - top))
                                    if (point.y in top..bottom) add(CropHandle.RIGHT_EDGE to abs(point.x - right))
                                    if (point.x in left..right) add(CropHandle.BOTTOM_EDGE to abs(point.y - bottom))
                                }
                                val nearestEdge = edgeDistances.minByOrNull { it.second }
                                when {
                                    nearestEdge != null && nearestEdge.second <= handleHitRadiusPx -> nearestEdge.first
                                    point.x in left..right && point.y in top..bottom -> CropHandle.MOVE
                                    else -> null
                                }
                            }
                            point.x in left..right && point.y in top..bottom -> CropHandle.MOVE
                            else -> null
                        }
                    },
                    onDragEnd = { activeHandle = null },
                    onDragCancel = { activeHandle = null },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val handle = activeHandle ?: return@detectDragGestures
                        val rect = currentCropRect
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        var left = rect.leftFrac * width
                        var top = rect.topFrac * height
                        var right = rect.rightFrac * width
                        var bottom = rect.bottomFrac * height
                        val minWidth = width * 0.06f
                        val minHeight = height * 0.06f

                        if (handle == CropHandle.MOVE) {
                            val rectWidth = right - left
                            val rectHeight = bottom - top
                            left = (left + dragAmount.x).coerceIn(0f, width - rectWidth)
                            top = (top + dragAmount.y).coerceIn(0f, height - rectHeight)
                            right = left + rectWidth
                            bottom = top + rectHeight
                        } else {
                            when (handle) {
                                CropHandle.TOP_LEFT -> { left += dragAmount.x; top += dragAmount.y }
                                CropHandle.TOP_RIGHT -> { right += dragAmount.x; top += dragAmount.y }
                                CropHandle.BOTTOM_LEFT -> { left += dragAmount.x; bottom += dragAmount.y }
                                CropHandle.BOTTOM_RIGHT -> { right += dragAmount.x; bottom += dragAmount.y }
                                CropHandle.LEFT_EDGE -> left += dragAmount.x
                                CropHandle.TOP_EDGE -> top += dragAmount.y
                                CropHandle.RIGHT_EDGE -> right += dragAmount.x
                                CropHandle.BOTTOM_EDGE -> bottom += dragAmount.y
                                CropHandle.MOVE -> Unit
                            }
                            val ratio = rect.preset.ratio
                            if (handle in setOf(CropHandle.LEFT_EDGE, CropHandle.TOP_EDGE, CropHandle.RIGHT_EDGE, CropHandle.BOTTOM_EDGE)) {
                                left = left.coerceIn(0f, right - minWidth)
                                right = right.coerceIn(left + minWidth, width)
                                top = top.coerceIn(0f, bottom - minHeight)
                                bottom = bottom.coerceIn(top + minHeight, height)
                            } else if (ratio != null && ratio > 0f) {
                                val anchorX = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT) right else left
                                val anchorY = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT) bottom else top
                                val horizontalAvailable = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT) anchorX else width - anchorX
                                val verticalAvailable = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT) anchorY else height - anchorY
                                val maximumWidth = min(horizontalAvailable, verticalAvailable * ratio).coerceAtLeast(1f)
                                val minimumWidth = min(maximumWidth, maxOf(minWidth, minHeight * ratio))
                                val draggedX = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT) left else right
                                val draggedY = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT) top else bottom
                                val desiredWidth = maxOf(abs(draggedX - anchorX), abs(draggedY - anchorY) * ratio)
                                    .coerceIn(minimumWidth, maximumWidth)
                                val desiredHeight = desiredWidth / ratio
                                when (handle) {
                                    CropHandle.TOP_LEFT -> { left = anchorX - desiredWidth; top = anchorY - desiredHeight; right = anchorX; bottom = anchorY }
                                    CropHandle.TOP_RIGHT -> { left = anchorX; top = anchorY - desiredHeight; right = anchorX + desiredWidth; bottom = anchorY }
                                    CropHandle.BOTTOM_LEFT -> { left = anchorX - desiredWidth; top = anchorY; right = anchorX; bottom = anchorY + desiredHeight }
                                    CropHandle.BOTTOM_RIGHT -> { left = anchorX; top = anchorY; right = anchorX + desiredWidth; bottom = anchorY + desiredHeight }
                                CropHandle.LEFT_EDGE, CropHandle.TOP_EDGE, CropHandle.RIGHT_EDGE, CropHandle.BOTTOM_EDGE, CropHandle.MOVE -> Unit
                                }
                            } else {
                                left = left.coerceIn(0f, right - minWidth)
                                right = right.coerceIn(left + minWidth, width)
                                top = top.coerceIn(0f, bottom - minHeight)
                                bottom = bottom.coerceIn(top + minHeight, height)
                            }
                        }

                        currentOnCropChange(
                            rect.copy(
                                leftFrac = (left / width).coerceIn(0f, 1f),
                                topFrac = (top / height).coerceIn(0f, 1f),
                                rightFrac = (right / width).coerceIn(0f, 1f),
                                bottomFrac = (bottom / height).coerceIn(0f, 1f)
                            )
                        )
                    }
                )
            }
    ) {
        val left = (cropRect.leftFrac * size.width).coerceIn(0f, size.width)
        val top = (cropRect.topFrac * size.height).coerceIn(0f, size.height)
        val right = (cropRect.rightFrac * size.width).coerceIn(left, size.width)
        val bottom = (cropRect.bottomFrac * size.height).coerceIn(top, size.height)
        val cropWidth = right - left
        val cropHeight = bottom - top

        val outside = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
        val inside = Path().apply { addRect(Rect(left, top, right, bottom)) }
        val shade = Path().apply { op(outside, inside, PathOperation.Difference) }
        drawPath(shade, Color.Black.copy(alpha = 0.62f))
        drawRect(Color.White, Offset(left, top), Size(cropWidth, cropHeight), style = Stroke(cornerStrokePx))

        val thirdW = cropWidth / 3f
        val thirdH = cropHeight / 3f
        val grid = Color.White.copy(alpha = 0.38f)
        drawLine(grid, Offset(left + thirdW, top), Offset(left + thirdW, bottom), 1.dp.toPx())
        drawLine(grid, Offset(left + 2f * thirdW, top), Offset(left + 2f * thirdW, bottom), 1.dp.toPx())
        drawLine(grid, Offset(left, top + thirdH), Offset(right, top + thirdH), 1.dp.toPx())
        drawLine(grid, Offset(left, top + 2f * thirdH), Offset(right, top + 2f * thirdH), 1.dp.toPx())

        val cornerLength = 16.dp.toPx()
        val bracketLines = listOf(
            Offset(left, top) to Offset(left + cornerLength, top),
            Offset(left, top) to Offset(left, top + cornerLength),
            Offset(right, top) to Offset(right - cornerLength, top),
            Offset(right, top) to Offset(right, top + cornerLength),
            Offset(left, bottom) to Offset(left + cornerLength, bottom),
            Offset(left, bottom) to Offset(left, bottom - cornerLength),
            Offset(right, bottom) to Offset(right - cornerLength, bottom),
            Offset(right, bottom) to Offset(right, bottom - cornerLength)
        )
        bracketLines.forEach { (start, end) ->
            drawLine(Color.Black.copy(alpha = 0.85f), start, end, 6.dp.toPx(), cap = StrokeCap.Square)
            drawLine(Color.White, start, end, 3.dp.toPx(), cap = StrokeCap.Square)
        }
        if (cropRect.preset.ratio == null) {
            val edgeLength = 22.dp.toPx()
            val edgeWidth = 5.dp.toPx()
            val edgeHandles = listOf(
                Offset(left, (top + bottom) / 2f) to Offset(left + edgeLength, (top + bottom) / 2f),
                Offset((left + right) / 2f, top) to Offset((left + right) / 2f, top + edgeLength),
                Offset(right - edgeLength, (top + bottom) / 2f) to Offset(right, (top + bottom) / 2f),
                Offset((left + right) / 2f, bottom - edgeLength) to Offset((left + right) / 2f, bottom)
            )
            edgeHandles.forEach { (start, end) ->
                drawLine(Color.Black.copy(alpha = 0.75f), start, end, edgeWidth + 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(Color.White, start, end, edgeWidth, cap = StrokeCap.Round)
            }
        }
    }
}

private enum class CropHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT_EDGE,
    TOP_EDGE,
    RIGHT_EDGE,
    BOTTOM_EDGE,
    MOVE
}
