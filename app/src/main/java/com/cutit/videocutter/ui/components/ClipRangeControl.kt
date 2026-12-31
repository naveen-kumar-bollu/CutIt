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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.cutit.videocutter.ui.theme.CutItPlayhead
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive timeline control with integrated filmstrip thumbnails, subtle keyframe markers
 * with gentle haptic snapping for lossless stream copy, Keep vs Cut-Out-Middle shading,
 * and pinch-to-zoom window support.
 */
@Composable
fun ClipRangeControl(
    durationMs: Long,
    selection: TrimSelection,
    playheadState: StateFlow<Long>,
    trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    cuts: List<TrimSelection> = emptyList(),
    isDraftCut: Boolean = false,
    windowStartMs: Long = 0L,
    windowEndMs: Long = durationMs,
    zoomLevel: Float = 1f,
    thumbnails: List<VideoThumbnail> = emptyList(),
    audioAmplitudes: List<Float> = emptyList(),
    keyframesMs: List<Long> = emptyList(),
    snapToKeyframes: Boolean = false,
    onDragStart: () -> Unit = {},
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onZoomChange: (Float, Long) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val playheadMs by playheadState.collectAsStateWithLifecycle()
    var dragSelection by remember(selection) { mutableStateOf(selection) }
    val haptic = LocalHapticFeedback.current
    val currentSelection by rememberUpdatedState(dragSelection)
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentTrimMode by rememberUpdatedState(trimMode)
    val currentWindowStart by rememberUpdatedState(windowStartMs)
    val currentWindowEnd by rememberUpdatedState(if (windowEndMs > windowStartMs) windowEndMs else durationMs)
    val currentZoom by rememberUpdatedState(zoomLevel)
    val currentKeyframes by rememberUpdatedState(keyframesMs)
    val currentSnap by rememberUpdatedState(snapToKeyframes)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnStartChange by rememberUpdatedState(onStartChange)
    val currentOnEndChange by rememberUpdatedState(onEndChange)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnZoomChange by rememberUpdatedState(onZoomChange)

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val keepColor = MaterialTheme.colorScheme.primary
    val handleGripColor = MaterialTheme.colorScheme.onPrimary
    val removeColor = MaterialTheme.colorScheme.error
    val playheadColor = CutItPlayhead
    val keyframeTickColor = Color.White.copy(alpha = 0.55f)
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
                    val snapPx = 9.dp.toPx()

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
                    // Broad hit targets make the narrow visual handles easy to grab,
                    // especially when the source is long and the selected range is small.
                    val handleTolerance = 54.dp.toPx()
                    val playheadTolerance = 22.dp.toPx()

                    val startDist = abs(downX - startX)
                    val endDist = abs(downX - endX)
                    val playheadDist = abs(downX - playheadX)

                    val target = when {
                        minOf(startDist, endDist) <= handleTolerance -> if (startDist <= endDist) 0 else 1
                        playheadDist <= playheadTolerance -> 2
                        else -> 2
                    }
                    val dragOffset = when (target) {
                        0 -> downX - startX
                        1 -> downX - endX
                        else -> 0f
                    }

                    if (target == 0 || target == 1) {
                        currentOnDragStart()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    val initialSelection = currentSelection
                    var workingSelection = initialSelection

                    var lastSnappedKeyframe: Long? = null

                    fun maybeSnapToKeyframe(rawMs: Long): Long {
                        if (!currentSnap || currentKeyframes.isEmpty()) return rawMs
                        val rawX = xAt(rawMs)
                        val nearest = currentKeyframes.minByOrNull { abs(it - rawMs) } ?: return rawMs
                        return if (abs(xAt(nearest) - rawX) <= snapPx) {
                            if (lastSnappedKeyframe != nearest) {
                                lastSnappedKeyframe = nearest
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            nearest
                        } else {
                            lastSnappedKeyframe = null
                            rawMs
                        }
                    }

                    fun updateSingle(x: Float) {
                        val value = timeAt(x)
                        when (target) {
                            0 -> {
                                val snapped = maybeSnapToKeyframe(value)
                                val startMs = snapped.coerceIn(0L, (workingSelection.endMs - 1L).coerceAtLeast(0L))
                                workingSelection = workingSelection.copy(startMs = startMs)
                                dragSelection = workingSelection
                            }
                            1 -> {
                                val snapped = maybeSnapToKeyframe(value)
                                val endMs = snapped.coerceIn((workingSelection.startMs + 1L).coerceAtMost(durationMs), durationMs)
                                workingSelection = workingSelection.copy(endMs = endMs)
                                dragSelection = workingSelection
                            }
                            else -> {
                                val clamped = if (currentTrimMode == TrimMode.KEEP_SELECTION) {
                                    value.coerceIn(workingSelection.startMs, workingSelection.endMs)
                                } else {
                                    value.coerceIn(0L, durationMs)
                                }
                                currentOnSeek(clamped)
                            }
                        }
                    }

                    var isPinching = false
                    updateSingle(downX - dragOffset)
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
                            updateSingle(change.position.x - dragOffset)
                            change.consume()
                        }
                    }

                    if (target == 0 && workingSelection.startMs != initialSelection.startMs) {
                        currentOnStartChange(workingSelection.startMs)
                    } else if (target == 1 && workingSelection.endMs != initialSelection.endMs) {
                        currentOnEndChange(workingSelection.endMs)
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
        val trackHeight = size.height - 28.dp.toPx()
        val trackRect = Rect(handleInset, trackTop, size.width - handleInset, trackTop + trackHeight)
        val cornerRadius = CornerRadius(10.dp.toPx())
        val trackPath = Path().apply { addRoundRect(RoundRect(trackRect, cornerRadius)) }

        val startX = xAt(dragSelection.startMs).coerceIn(trackRect.left, trackRect.right)
        val endX = xAt(dragSelection.endMs).coerceIn(trackRect.left, trackRect.right)
        val clampedPlayheadMs = if (trimMode == TrimMode.KEEP_SELECTION) {
            playheadMs.coerceIn(dragSelection.startMs, dragSelection.endMs)
        } else {
            playheadMs.coerceIn(0L, durationMs)
        }
        val playheadX = xAt(clampedPlayheadMs)

        // 1. Track background & integrated filmstrip thumbnails or audio waveform.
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
        if (audioAmplitudes.isNotEmpty() && imageBitmaps.isEmpty()) {
            clipPath(trackPath) {
                val barSpacing = trackRect.width / audioAmplitudes.size
                val centerY = trackRect.center.y
                val maxBarHeight = trackRect.height * 0.75f
                audioAmplitudes.forEachIndexed { idx, amp ->
                    val barX = trackRect.left + (idx + 0.5f) * barSpacing
                    val barH = (amp * maxBarHeight).coerceAtLeast(4f)
                    val isInsideKeptRegion = if (trimMode == TrimMode.KEEP_SELECTION) {
                        barX in startX..endX
                    } else {
                        cuts.none { barX in xAt(it.startMs)..xAt(it.endMs) }
                    }
                    val barColor = if (isInsideKeptRegion) keepColor.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.35f)
                    drawLine(
                        color = barColor,
                        start = Offset(barX, centerY - barH / 2f),
                        end = Offset(barX, centerY + barH / 2f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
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
                // Show removed portions inside the kept range in either editing mode.
                for (cut in cuts) {
                    val left = maxOf(startX, xAt(cut.startMs)).coerceIn(trackRect.left, trackRect.right)
                    val right = minOf(endX, xAt(cut.endMs)).coerceIn(trackRect.left, trackRect.right)
                    if (right > left) {
                        drawRect(
                            color = removeColor.copy(alpha = 0.55f),
                            topLeft = Offset(left, trackRect.top),
                            size = Size(right - left, trackRect.height)
                        )
                    }
                }
                val railThickness = 3.dp.toPx()
                drawRect(color = keepColor, topLeft = Offset(startX, trackRect.top), size = Size((endX - startX).coerceAtLeast(2f), railThickness))
                drawRect(color = keepColor, topLeft = Offset(startX, trackRect.bottom - railThickness), size = Size((endX - startX).coerceAtLeast(2f), railThickness))
            } else {
                for (cut in cuts) {
                    val cStartX = xAt(cut.startMs).coerceIn(trackRect.left, trackRect.right)
                    val cEndX = xAt(cut.endMs).coerceIn(trackRect.left, trackRect.right)
                    drawRect(
                        color = removeColor.copy(alpha = 0.55f),
                        topLeft = Offset(cStartX, trackRect.top),
                        size = Size((cEndX - cStartX).coerceAtLeast(2f), trackRect.height)
                    )
                }
                if (isDraftCut) {
                    val dStartX = xAt(dragSelection.startMs).coerceIn(trackRect.left, trackRect.right)
                    val dEndX = xAt(dragSelection.endMs).coerceIn(trackRect.left, trackRect.right)
                    val dWidth = (dEndX - dStartX).coerceAtLeast(2f)
                    val railThickness = 3.dp.toPx()
                    drawRect(
                        color = removeColor.copy(alpha = 0.22f),
                        topLeft = Offset(dStartX, trackRect.top),
                        size = Size(dWidth, trackRect.height)
                    )
                    drawRect(color = removeColor, topLeft = Offset(dStartX, trackRect.top), size = Size(dWidth, railThickness))
                    drawRect(color = removeColor, topLeft = Offset(dStartX, trackRect.bottom - railThickness), size = Size(dWidth, railThickness))
                }
            }
        }

        // 3. Subtle keyframe ticks directly under the track (lossless cut guide, zero UI clutter).
        if (snapToKeyframes && keyframesMs.isNotEmpty()) {
            val tickTop = trackRect.bottom + 3.dp.toPx()
            val tickBottom = tickTop + 4.dp.toPx()
            var lastDrawnX = Float.NEGATIVE_INFINITY
            val minSpacing = 4.dp.toPx()
            keyframesMs.forEach { kfMs ->
                if (kfMs in effectiveWindowStart..effectiveWindowEnd) {
                    val kx = xAt(kfMs)
                    if (kx - lastDrawnX >= minSpacing) {
                        lastDrawnX = kx
                        drawLine(
                            color = keyframeTickColor,
                            start = Offset(kx, tickTop),
                            end = Offset(kx, tickBottom),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // 4. Prominent IN and OUT grab handles with center grip ticks.
        val handleColor = if (trimMode == TrimMode.KEEP_SELECTION) keepColor else removeColor
        val handleWidth = 22.dp.toPx()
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
                color = handleGripColor,
                start = Offset(gripX, handleTop + handleHeight * 0.30f),
                end = Offset(gripX, handleTop + handleHeight * 0.70f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // 5. Playhead marker (kept strictly inside IN..OUT in KEEP_SELECTION mode).
        val minPlayheadX = if (trimMode == TrimMode.KEEP_SELECTION) startX else trackRect.left
        val maxPlayheadX = if (trimMode == TrimMode.KEEP_SELECTION) endX else trackRect.right
        if (playheadX in (trackRect.left - 4f)..(trackRect.right + 4f)) {
            val clampedX = playheadX.coerceIn(minPlayheadX, maxPlayheadX.coerceAtLeast(minPlayheadX))
            drawLine(
                color = Color.White,
                start = Offset(clampedX, 4.dp.toPx()),
                end = Offset(clampedX, trackRect.bottom + 2.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = Offset(clampedX, 7.dp.toPx()))
            drawCircle(color = playheadColor, radius = 4.5.dp.toPx(), center = Offset(clampedX, 7.dp.toPx()))
        }
    }
}
