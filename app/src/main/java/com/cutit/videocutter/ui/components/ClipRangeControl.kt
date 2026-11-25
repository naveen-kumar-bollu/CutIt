package com.cutit.videocutter.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.media.metadata.VideoThumbnail
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive timeline control with integrated filmstrip thumbnails, distinct IN/OUT grab handles,
 * Keep vs Cut-Out-Middle visualization, and pinch-to-zoom window support.
 */
@Composable
fun ClipRangeControl(
    durationMs: Long,
    selection: TrimSelection,
    playheadMs: Long,
    trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    windowStartMs: Long = 0L,
    windowEndMs: Long = durationMs,
    zoomLevel: Float = 1f,
    thumbnails: List<VideoThumbnail> = emptyList(),
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onZoomChange: (Float, Long) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val currentSelection by rememberUpdatedState(selection)
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentWindowStart by rememberUpdatedState(windowStartMs)
    val currentWindowEnd by rememberUpdatedState(if (windowEndMs > windowStartMs) windowEndMs else durationMs)
    val currentZoom by rememberUpdatedState(zoomLevel)
    val currentOnStartChange by rememberUpdatedState(onStartChange)
    val currentOnEndChange by rememberUpdatedState(onEndChange)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnZoomChange by rememberUpdatedState(onZoomChange)

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val keepColor = MaterialTheme.colorScheme.primary
    val removeColor = MaterialTheme.colorScheme.error
    val playheadColor = Color(0xFFFF5C72)
    val imageBitmaps = remember(thumbnails) { thumbnails.map { it.bitmap.asImageBitmap() } }

    val effectiveWindowStart = windowStartMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
    val effectiveWindowEnd = (if (windowEndMs > effectiveWindowStart) windowEndMs else durationMs).coerceAtLeast(effectiveWindowStart + 1L)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .semantics {
                contentDescription = "Clip range timeline. Drag IN and OUT handles to choose the range. Tap or drag elsewhere to scrub."
                stateDescription = "IN ${Timecode.format(selection.startMs)}, OUT ${Timecode.format(selection.endMs)}, preview ${Timecode.format(playheadMs)}"
            }
            .pointerInput(durationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                    val handleInset = 10.dp.toPx()
                    val usableWidth = (trackWidth - handleInset * 2f).coerceAtLeast(1f)

                    fun timeAt(x: Float): Long {
                        val winStart = currentWindowStart
                        val winDur = (currentWindowEnd - winStart).coerceAtLeast(1L)
                        val fraction = ((x - handleInset) / usableWidth).coerceIn(0f, 1f)
                        return (winStart + (fraction * winDur).toLong()).coerceIn(0L, durationMs)
                    }

                    fun xAt(timeMs: Long): Float {
                        val winStart = currentWindowStart
                        val winDur = (currentWindowEnd - winStart).coerceAtLeast(1L)
                        val fraction = (timeMs - winStart).toFloat() / winDur.toFloat()
                        return handleInset + fraction * usableWidth
                    }

                    val startX = xAt(currentSelection.startMs)
                    val endX = xAt(currentSelection.endMs)
                    val playheadX = xAt(currentPlayhead)
                    val downX = down.position.x
                    val handleTolerance = 28.dp.toPx()
                    val playheadTolerance = 22.dp.toPx()

                    val startDist = abs(downX - startX)
                    val endDist = abs(downX - endX)
                    val playheadDist = abs(downX - playheadX)

                    // Pick the closest control so playhead isn't trapped when near IN/OUT handles.
                    val target = when {
                        playheadDist <= playheadTolerance && playheadDist < minOf(startDist, endDist) -> 2
                        minOf(startDist, endDist) <= handleTolerance -> if (startDist <= endDist) 0 else 1
                        else -> 2
                    }

                    fun updateSingle(x: Float) {
                        val value = timeAt(x)
                        when (target) {
                            0 -> currentOnStartChange(value.coerceIn(0L, (currentSelection.endMs - 1L).coerceAtLeast(0L)))
                            1 -> currentOnEndChange(value.coerceIn((currentSelection.startMs + 1L).coerceAtMost(durationMs), durationMs))
                            else -> currentOnSeek(value.coerceIn(0L, durationMs))
                        }
                    }

                    var isPinching = false
                    updateSingle(downX)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }
                        if (pressedChanges.isEmpty()) break

                        if (pressedChanges.size >= 2) {
                            isPinching = true
                            val zoomChange = event.calculateZoom()
                            if (abs(zoomChange - 1f) > 0.01f) {
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val anchorMs = timeAt(centroid.x)
                                currentOnZoomChange((currentZoom * zoomChange).coerceIn(1f, 16f), anchorMs)
                            }
                            pressedChanges.forEach { it.consume() }
                        } else if (!isPinching) {
                            val change = pressedChanges.firstOrNull { it.id == down.id } ?: pressedChanges.first()
                            updateSingle(change.position.x)
                            change.consume()
                        }
                    }
                }
            }
    ) {
        if (durationMs <= 0L || size.width <= 0f) return@Canvas
        val handleInset = 10.dp.toPx()
        val usableWidth = (size.width - handleInset * 2f).coerceAtLeast(1f)
        val winDur = (effectiveWindowEnd - effectiveWindowStart).coerceAtLeast(1L)

        fun xAt(timeMs: Long): Float {
            val fraction = (timeMs - effectiveWindowStart).toFloat() / winDur.toFloat()
            return handleInset + fraction * usableWidth
        }

        val trackTop = 14.dp.toPx()
        val trackHeight = size.height - 26.dp.toPx()
        val trackRect = Rect(handleInset, trackTop, size.width - handleInset, trackTop + trackHeight)
        val cornerRadius = CornerRadius(10.dp.toPx())
        val trackPath = Path().apply { addRoundRect(RoundRect(trackRect, cornerRadius)) }

        val startX = xAt(selection.startMs).coerceIn(trackRect.left, trackRect.right)
        val endX = xAt(selection.endMs).coerceIn(trackRect.left, trackRect.right)
        val playheadX = xAt(playheadMs.coerceIn(0L, durationMs))

        // 1. Track background & integrated filmstrip thumbnails.
        drawRoundRect(
            color = trackColor,
            topLeft = trackRect.topLeft,
            size = trackRect.size,
            cornerRadius = cornerRadius
        )
        if (imageBitmaps.isNotEmpty()) {
            clipPath(trackPath) {
                val tileWidth = trackRect.width / imageBitmaps.size
                imageBitmaps.forEachIndexed { idx, bitmap ->
                    val dstLeft = (trackRect.left + idx * tileWidth).roundToInt()
                    val dstRight = (trackRect.left + (idx + 1) * tileWidth).roundToInt()
                    drawImage(
                        image = bitmap,
                        dstOffset = IntOffset(dstLeft, trackRect.top.roundToInt()),
                        dstSize = IntSize((dstRight - dstLeft).coerceAtLeast(1), trackRect.height.roundToInt())
                    )
                }
            }
        }

        // 2. Dim excluded regions and highlight kept / removed regions.
        clipPath(trackPath) {
            if (trimMode == TrimMode.KEEP_SELECTION) {
                if (startX > trackRect.left) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.68f),
                        topLeft = trackRect.topLeft,
                        size = Size(startX - trackRect.left, trackRect.height)
                    )
                }
                if (endX < trackRect.right) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.68f),
                        topLeft = Offset(endX, trackRect.top),
                        size = Size(trackRect.right - endX, trackRect.height)
                    )
                }
                // Top and bottom active selection rails.
                val railThickness = 3.dp.toPx()
                drawRect(
                    color = keepColor,
                    topLeft = Offset(startX, trackRect.top),
                    size = Size((endX - startX).coerceAtLeast(2f), railThickness)
                )
                drawRect(
                    color = keepColor,
                    topLeft = Offset(startX, trackRect.bottom - railThickness),
                    size = Size((endX - startX).coerceAtLeast(2f), railThickness)
                )
            } else {
                // REMOVE_SELECTION: highlight outer kept parts with lime rails, shade middle cut-out in red.
                val railThickness = 3.dp.toPx()
                if (startX > trackRect.left) {
                    drawRect(color = keepColor, topLeft = Offset(trackRect.left, trackRect.top), size = Size(startX - trackRect.left, railThickness))
                    drawRect(color = keepColor, topLeft = Offset(trackRect.left, trackRect.bottom - railThickness), size = Size(startX - trackRect.left, railThickness))
                }
                if (endX < trackRect.right) {
                    drawRect(color = keepColor, topLeft = Offset(endX, trackRect.top), size = Size(trackRect.right - endX, railThickness))
                    drawRect(color = keepColor, topLeft = Offset(endX, trackRect.bottom - railThickness), size = Size(trackRect.right - endX, railThickness))
                }
                drawRect(
                    color = removeColor.copy(alpha = 0.48f),
                    topLeft = Offset(startX, trackRect.top),
                    size = Size((endX - startX).coerceAtLeast(2f), trackRect.height)
                )
            }
        }

        // 3. Prominent IN and OUT grab handles with center grip ticks.
        val handleColor = if (trimMode == TrimMode.KEEP_SELECTION) keepColor else removeColor
        val handleWidth = 14.dp.toPx()
        val handleHeight = trackRect.height + 6.dp.toPx()
        val handleTop = trackRect.top - 3.dp.toPx()
        val handleCorner = CornerRadius(5.dp.toPx())

        listOf(startX, endX).forEach { hx ->
            val left = (hx - handleWidth / 2f).coerceIn(0f, size.width - handleWidth)
            drawRoundRect(
                color = handleColor,
                topLeft = Offset(left, handleTop),
                size = Size(handleWidth, handleHeight),
                cornerRadius = handleCorner
            )
            val gripX = left + handleWidth / 2f
            drawLine(
                color = Color(0xFF10140C),
                start = Offset(gripX, handleTop + handleHeight * 0.30f),
                end = Offset(gripX, handleTop + handleHeight * 0.70f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // 4. Playhead marker (only drawn when inside the visible zoom window).
        if (playheadX in (trackRect.left - 4f)..(trackRect.right + 4f)) {
            val clampedX = playheadX.coerceIn(trackRect.left, trackRect.right)
            drawLine(
                color = Color.White,
                start = Offset(clampedX, 4.dp.toPx()),
                end = Offset(clampedX, size.height - 4.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = Offset(clampedX, 7.dp.toPx()))
            drawCircle(color = playheadColor, radius = 4.5.dp.toPx(), center = Offset(clampedX, 7.dp.toPx()))
        }
    }
}
