package com.cutit.videocutter.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.timecode.Timecode
import kotlin.math.abs

/** One full-duration control for setting the exported range and scrubbing within it. */
@Composable
fun ClipRangeControl(
    durationMs: Long,
    selection: TrimSelection,
    playheadMs: Long,
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentSelection by rememberUpdatedState(selection)
    val currentOnStartChange by rememberUpdatedState(onStartChange)
    val currentOnEndChange by rememberUpdatedState(onEndChange)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val selectionColor = MaterialTheme.colorScheme.primary
    val playheadColor = MaterialTheme.colorScheme.error

    Canvas(
        modifier = modifier.fillMaxWidth().height(58.dp)
            .semantics {
                contentDescription = "Clip range. Drag IN and OUT handles to choose what is exported. Tap or drag elsewhere to preview anywhere in the source video."
                stateDescription = "IN ${Timecode.format(selection.startMs)}, OUT ${Timecode.format(selection.endMs)}, preview ${Timecode.format(playheadMs)}"
            }
            .pointerInput(durationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                    fun timeAt(x: Float): Long =
                        (x.coerceIn(0f, trackWidth) / trackWidth * durationMs).toLong().coerceIn(0L, durationMs)
                    fun xAt(timeMs: Long): Float =
                        (timeMs.toFloat() / durationMs.coerceAtLeast(1L) * trackWidth).coerceIn(0f, trackWidth)

                    val startX = xAt(currentSelection.startMs)
                    val endX = xAt(currentSelection.endMs)
                    val downX = down.position.x
                    val tolerance = 30.dp.toPx()
                    val startDistance = abs(downX - startX)
                    val endDistance = abs(downX - endX)
                    val target = when {
                        minOf(startDistance, endDistance) <= tolerance -> if (startDistance <= endDistance) 0 else 1
                        else -> 2
                    }
                    fun update(x: Float) {
                        val value = timeAt(x)
                        when (target) {
                            0 -> currentOnStartChange(value.coerceIn(0L, (currentSelection.endMs - 1L).coerceAtLeast(0L)))
                            1 -> currentOnEndChange(value.coerceIn((currentSelection.startMs + 1L).coerceAtMost(durationMs), durationMs))
                            else -> currentOnSeek(value.coerceIn(0L, durationMs))
                        }
                    }
                    update(downX)
                    down.consume()
                    var finished = false
                    while (!finished) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            finished = true
                        } else {
                            update(change.position.x)
                            change.consume()
                        }
                    }
                }
            }
    ) {
        if (durationMs <= 0L || size.width <= 0f) return@Canvas
        val y = size.height / 2f
        fun xAt(timeMs: Long): Float =
            (timeMs.toFloat() / durationMs * size.width).coerceIn(0f, size.width)
        val startX = xAt(selection.startMs)
        val endX = xAt(selection.endMs)
        val playheadX = xAt(playheadMs.coerceIn(0L, durationMs))
        val barHeight = 16.dp.toPx()
        val radius = CornerRadius(5.dp.toPx())

        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, y - barHeight / 2f),
            size = Size(size.width, barHeight),
            cornerRadius = radius
        )
        drawRoundRect(
            color = selectionColor,
            topLeft = Offset(startX, y - barHeight / 2f),
            size = Size((endX - startX).coerceAtLeast(1f), barHeight),
            cornerRadius = radius
        )
        // Clear boundary lines mark the IN and OUT limits of the selected segment.
        drawLine(
            color = selectionColor,
            start = Offset(startX, y - 20.dp.toPx()), end = Offset(startX, y + 20.dp.toPx()), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round
        )
        drawLine(
            color = selectionColor,
            start = Offset(endX, y - 20.dp.toPx()), end = Offset(endX, y + 20.dp.toPx()), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round
        )
        // A tall marker and outlined knob make the preview position easy to see and grab.
        drawLine(
            color = playheadColor,
            start = Offset(playheadX, y - 22.dp.toPx()),
            end = Offset(playheadX, y + 22.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(color = Color.White, radius = 10.dp.toPx(), center = Offset(playheadX, y))
        drawCircle(color = playheadColor, radius = 7.dp.toPx(), center = Offset(playheadX, y))
    }
}
