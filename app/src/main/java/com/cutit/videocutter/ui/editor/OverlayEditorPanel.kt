package com.cutit.videocutter.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.cutit.videocutter.domain.model.MediaOverlayItem
import com.cutit.videocutter.domain.model.OverlayTextStyle
import com.cutit.videocutter.domain.model.OverlayType
import com.cutit.videocutter.domain.timecode.Timecode
import com.cutit.videocutter.ui.theme.CutItTrackInactive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val OverlayColorSwatches = listOf(
    0xFFFFFFFFL to "White",
    0xFFFF5533L to "Coral",
    0xFFFFD60AL to "Yellow",
    0xFF32D7FFL to "Cyan",
    0xFF111111L to "Black"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverlayEditorPanel(
    editorState: EditorUiState,
    viewModel: EditorViewModel,
    isAudioOnly: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = copyOverlayImageToAppStorage(context.applicationContext, uri) ?: return@launch
            viewModel.addOverlay(
                MediaOverlayItem(
                    type = OverlayType.IMAGE,
                    imageUri = saved.first.absolutePath,
                    displayName = saved.second,
                    centerXFrac = 0.80f,
                    centerYFrac = 0.18f,
                    widthFrac = 0.20f,
                    opacity = 0.95f
                )
            )
        }
    }

    if (isAudioOnly) {
        Text(
            "Image and text overlays are available for video clips.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val selected = editorState.overlays.firstOrNull { it.id == editorState.selectedOverlayId }
        ?: editorState.overlays.lastOrNull()
    val totalDurMs = editorState.exportedDurationMs.coerceAtLeast(1_000L)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Logo & Text",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (editorState.overlays.isNotEmpty()) {
                TextButton(
                    onClick = viewModel::clearOverlays,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Clear all", color = accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("overlay_add_logo_button")
            ) {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text("Add logo", color = accent, modifier = Modifier.padding(start = 6.dp), maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = {
                    viewModel.addOverlay(
                        MediaOverlayItem(
                            type = OverlayType.TEXT,
                            displayName = "Text",
                            text = "Your text",
                            centerXFrac = 0.5f,
                            centerYFrac = 0.78f,
                            widthFrac = 0.30f,
                            textStyle = OverlayTextStyle.SHADOW
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("overlay_add_text_button")
            ) {
                Icon(Icons.Rounded.TextFields, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text("Add text", color = accent, modifier = Modifier.padding(start = 6.dp), maxLines = 1, softWrap = false)
            }
        }

        if (editorState.overlays.isEmpty()) {
            Text(
                "Add a PNG logo/watermark or text title, then drag and pinch it directly on the video preview.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        // Compact horizontal chips for switching between overlays
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            editorState.overlays.forEach { item ->
                val isSelected = selected?.id == item.id
                val chipLabel = if (item.type == OverlayType.TEXT) {
                    item.text.trim().ifBlank { "Text" }.take(14)
                } else {
                    item.displayName.take(14)
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { viewModel.selectOverlay(item.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (item.type == OverlayType.IMAGE && !item.imageUri.isNullOrBlank()) {
                            OverlayMiniThumbnail(item.imageUri)
                        } else {
                            Icon(
                                Icons.Rounded.TextFields,
                                contentDescription = null,
                                tint = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            chipLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = { viewModel.removeOverlay(item.id) }
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove overlay",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        if (selected != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            if (selected.type == OverlayType.TEXT) {
                OutlinedTextField(
                    value = selected.text,
                    onValueChange = { next ->
                        viewModel.updateOverlay(selected.id) { it.copy(text = next, displayName = next.trim().ifBlank { "Text" }) }
                    },
                    label = { Text("Overlay text") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("overlay_text_input")
                )

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        OverlayColorSwatches.forEach { (hex, label) ->
                            val isChosen = selected.textColorHex == hex
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .semantics { contentDescription = "$label color" }
                                    .clip(CircleShape)
                                    .background(Color(hex.toInt()))
                                    .border(
                                        width = if (isChosen) 2.5.dp else 1.dp,
                                        color = if (isChosen) accent else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        viewModel.updateOverlay(selected.id, recordUndo = true) { it.copy(textColorHex = hex) }
                                    }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OverlayTextStyle.entries.forEach { style ->
                        FilterChip(
                            selected = selected.textStyle == style,
                            onClick = { viewModel.updateOverlay(selected.id, recordUndo = true) { it.copy(textStyle = style) } },
                            label = { Text(style.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            // Quick position snap pills
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Place", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(
                    Triple("Top-L", 0.16f, 0.16f),
                    Triple("Top-R", 0.84f, 0.16f),
                    Triple("Center", 0.50f, 0.50f),
                    Triple("Bot-L", 0.16f, 0.82f),
                    Triple("Bot-R", 0.84f, 0.82f)
                ).forEach { (label, x, y) ->
                    val atPreset = kotlin.math.abs(selected.centerXFrac - x) < 0.04f &&
                        kotlin.math.abs(selected.centerYFrac - y) < 0.04f
                    FilterChip(
                        selected = atPreset,
                        onClick = {
                            viewModel.updateOverlay(selected.id, recordUndo = true) {
                                it.copy(centerXFrac = x, centerYFrac = y)
                            }
                        },
                        label = { Text(label, maxLines = 1, softWrap = false) }
                    )
                }
            }

            OverlaySliderRow(
                label = "Size",
                value = selected.widthFrac,
                valueRange = 0.08f..0.75f,
                displayValue = "${(selected.widthFrac * 100).toInt()}%",
                onValueChange = { viewModel.updateOverlay(selected.id) { ov -> ov.copy(widthFrac = it) } },
                onFinished = { viewModel.recordUndoSnapshot() }
            )
            OverlaySliderRow(
                label = "Opacity",
                value = selected.opacity,
                valueRange = 0.15f..1.0f,
                displayValue = "${(selected.opacity * 100).toInt()}%",
                onValueChange = { viewModel.updateOverlay(selected.id) { ov -> ov.copy(opacity = it) } },
                onFinished = { viewModel.recordUndoSnapshot() }
            )

            // Visibility timing range
            val effEnd = selected.effectiveEndMs(totalDurMs)
            val isFull = selected.startMs <= 50L && (selected.endMs <= 0L || selected.endMs >= totalDurMs - 100L)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Show timing",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${Timecode.formatCompact(selected.startMs)} – ${if (isFull) "Full" else Timecode.formatCompact(effEnd)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                    if (!isFull) {
                        TextButton(
                            onClick = {
                                viewModel.updateOverlay(selected.id, recordUndo = true) {
                                    it.copy(startMs = 0L, endMs = 0L)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Full", style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
            RangeSlider(
                value = selected.startMs.coerceIn(0L, totalDurMs).toFloat()..effEnd.coerceIn(0L, totalDurMs).toFloat(),
                onValueChange = { range ->
                    val s = range.start.toLong().coerceIn(0L, (totalDurMs - 200L).coerceAtLeast(0L))
                    val e = range.endInclusive.toLong().coerceIn((s + 200L).coerceAtMost(totalDurMs), totalDurMs)
                    val endStored = if (e >= totalDurMs - 100L) 0L else e
                    viewModel.updateOverlay(selected.id) { it.copy(startMs = s, endMs = endStored) }
                },
                onValueChangeFinished = { viewModel.recordUndoSnapshot() },
                valueRange = 0f..totalDurMs.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = trackInactive
                ),
                startThumb = {
                    Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
                },
                endThumb = {
                    Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
                }
            )

            Text(
                "Drag or pinch overlays directly on the video preview.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverlaySliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val trackInactive = CutItTrackInactive
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(62.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = valueRange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = trackInactive
            ),
            thumb = {
                Box(modifier = Modifier.size(16.dp).background(accent, shape = CircleShape))
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(4.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = trackInactive
                    ),
                    drawStopIndicator = null
                )
            }
        )
        Text(
            displayValue,
            modifier = Modifier.width(40.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun OverlayMiniThumbnail(pathOrUri: String) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, pathOrUri) {
        value = withContext(Dispatchers.IO) {
            decodeOverlayBitmap(context, pathOrUri, maxDim = 96)
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(18.dp).clip(RoundedCornerShape(4.dp))
        )
    } else {
        Icon(
            Icons.Rounded.AddPhotoAlternate,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}

internal fun decodeOverlayBitmap(context: Context, pathOrUri: String, maxDim: Int = 720): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    fun openStream() = when {
        pathOrUri.startsWith("/") -> File(pathOrUri).takeIf(File::isFile)?.inputStream()
        pathOrUri.startsWith("file://") -> Uri.parse(pathOrUri).path?.let(::File)?.takeIf(File::isFile)?.inputStream()
        else -> context.contentResolver.openInputStream(Uri.parse(pathOrUri))
    }
    openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) return null
    var sample = 1
    while (maxOf(w, h) / sample > maxDim * 2) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    openStream()?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

private suspend fun copyOverlayImageToAppStorage(context: Context, uri: Uri): Pair<File, String>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri)?.lowercase()
            val ext = when (mime) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            val displayName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?.substringBeforeLast('.')
                ?.takeIf(String::isNotBlank)
                ?: "Logo"
            val dir = File(context.filesDir, "overlay-assets").apply { mkdirs() }
            val dest = File(dir, "ov_${UUID.randomUUID()}.$ext")
            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            input.use { src ->
                dest.outputStream().use { out -> src.copyTo(out) }
            }
            if (dest.isFile && dest.length() > 0L) dest to displayName else {
                dest.delete()
                null
            }
        }.getOrNull()
    }

/**
 * Interactive overlay preview layer placed inside the video frame's aspect-ratio box.
 * Coordinates match FfmpegVideoEngine.renderTextOverlayToPng and overlay filter placement 1:1.
 * Hit-testing and pan/pinch gestures run in stationary parent coordinates to prevent drag jitter.
 */
@Composable
internal fun OverlayPreviewLayer(
    overlays: List<MediaOverlayItem>,
    selectedOverlayId: String?,
    outputPositionMs: Long,
    totalDurationMs: Long,
    isOverlayTabOpen: Boolean,
    onSelect: (String) -> Unit,
    onGestureStart: () -> Unit,
    onTransform: (id: String, dxFrac: Float, dyFrac: Float, zoom: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val itemSizes = remember { mutableStateMapOf<String, IntSize>() }
    val latestOverlays by rememberUpdatedState(overlays)
    val latestOutputPos by rememberUpdatedState(outputPositionMs)
    val latestTotalDur by rememberUpdatedState(totalDurationMs)
    val latestSelectedId by rememberUpdatedState(selectedOverlayId)
    val latestTabOpen by rememberUpdatedState(isOverlayTabOpen)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val frameWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val frameHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val touchPadPx = with(density) { 24.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(frameWidthPx, frameHeightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val activeList = latestOverlays.filter { item ->
                            val visible = item.isVisibleAt(latestOutputPos, latestTotalDur)
                            visible || (latestTabOpen && item.id == latestSelectedId)
                        }
                        // Hit-test topmost overlay first with generous touch padding for small logos.
                        val hit = activeList.asReversed().firstOrNull { item ->
                            val sz = itemSizes[item.id] ?: IntSize(
                                width = (frameWidthPx * item.widthFrac).roundToInt(),
                                height = (frameWidthPx * item.widthFrac * 0.5f).roundToInt()
                            )
                            val cx = item.centerXFrac * frameWidthPx
                            val cy = item.centerYFrac * frameHeightPx
                            val halfW = maxOf(sz.width / 2f, touchPadPx) + touchPadPx * 0.35f
                            val halfH = maxOf(sz.height / 2f, touchPadPx) + touchPadPx * 0.35f
                            abs(down.position.x - cx) <= halfW && abs(down.position.y - cy) <= halfH
                        } ?: return@awaitEachGesture

                        down.consume()
                        onSelect(hit.id)
                        var undoRecorded = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val anyPressed = event.changes.any { it.pressed }
                            if (!anyPressed) break
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            if (pan != Offset.Zero || abs(zoom - 1f) > 0.001f) {
                                if (!undoRecorded) {
                                    undoRecorded = true
                                    onGestureStart()
                                }
                                onTransform(
                                    hit.id,
                                    pan.x / frameWidthPx,
                                    pan.y / frameHeightPx,
                                    zoom
                                )
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        }
                    }
                }
        ) {
            overlays.forEach { item ->
                val visibleNow = item.isVisibleAt(outputPositionMs, totalDurationMs)
                val isSelected = item.id == selectedOverlayId
                if (!visibleNow && !(isOverlayTabOpen && isSelected)) return@forEach
                val effectiveAlpha = if (visibleNow) item.opacity else item.opacity * 0.35f
                val size = itemSizes[item.id] ?: IntSize.Zero

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (item.centerXFrac * frameWidthPx - size.width / 2f).roundToInt(),
                                y = (item.centerYFrac * frameHeightPx - size.height / 2f).roundToInt()
                            )
                        }
                        .onSizeChanged { itemSizes[item.id] = it }
                        .graphicsLayer { alpha = effectiveAlpha }
                        .then(
                            if (isOverlayTabOpen && isSelected) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = accent.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(6.dp)
                                )
                            } else {
                                Modifier
                            }
                        )
                ) {
                    OverlayPreviewVisual(
                        item = item,
                        frameWidthPx = frameWidthPx,
                        frameHeightPx = frameHeightPx
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayPreviewVisual(
    item: MediaOverlayItem,
    frameWidthPx: Float,
    frameHeightPx: Float
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    when (item.type) {
        OverlayType.IMAGE -> {
            val uri = item.imageUri
            val bitmap by produceState<Bitmap?>(null, uri) {
                value = if (uri.isNullOrBlank()) null else withContext(Dispatchers.IO) {
                    decodeOverlayBitmap(context, uri, maxDim = 720)
                }
            }
            val targetWidthDp = with(density) {
                (frameWidthPx * item.widthFrac.coerceIn(0.06f, 0.90f)).toDp()
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.width(targetWidthDp)
                )
            }
        }
        OverlayType.TEXT -> {
            val text = item.text.trim()
            if (text.isEmpty()) return
            // Matches FfmpegVideoEngine.renderTextOverlayToPng font & padding formulas exactly.
            val fontSizePx = (frameWidthPx * item.widthFrac.coerceIn(0.06f, 0.90f) * 0.22f)
                .coerceIn(10f, (frameHeightPx * 0.35f).coerceAtLeast(14f))
            val fontSizeSp = with(density) { fontSizePx.toSp() }
            val padXDp = with(density) {
                when (item.textStyle) {
                    OverlayTextStyle.BOXED -> (fontSizePx * 0.44f).toDp()
                    OverlayTextStyle.SHADOW -> (fontSizePx * 0.24f).toDp()
                    OverlayTextStyle.CLEAN -> (fontSizePx * 0.12f).toDp()
                }
            }
            val padYDp = with(density) {
                when (item.textStyle) {
                    OverlayTextStyle.BOXED -> (fontSizePx * 0.24f).toDp()
                    OverlayTextStyle.SHADOW -> (fontSizePx * 0.20f).toDp()
                    OverlayTextStyle.CLEAN -> (fontSizePx * 0.10f).toDp()
                }
            }
            val maxWidthDp = with(density) { (frameWidthPx * 0.86f).toDp() }
            val textColorInt = item.textColorHex.toInt()
            val textColor = Color(textColorInt)
            val boxBgColor = if (item.textStyle == OverlayTextStyle.BOXED) {
                val r = android.graphics.Color.red(textColorInt)
                val g = android.graphics.Color.green(textColorInt)
                val b = android.graphics.Color.blue(textColorInt)
                val lum = 0.299 * r + 0.587 * g + 0.114 * b
                if (lum < 100.0) Color(255, 255, 255, 205) else Color(18, 18, 22, 190)
            } else {
                Color.Transparent
            }
            val cornerRadiusDp = with(density) { (fontSizePx * 0.26f).toDp() }
            val textStyle = TextStyle(
                color = textColor,
                fontSize = fontSizeSp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                shadow = if (item.textStyle == OverlayTextStyle.SHADOW) {
                    Shadow(
                        color = Color.Black.copy(alpha = 0.82f),
                        offset = Offset(0f, fontSizePx * 0.05f),
                        blurRadius = fontSizePx * 0.14f
                    )
                } else {
                    null
                }
            )
            Box(
                modifier = Modifier
                    .widthIn(max = maxWidthDp)
                    .background(boxBgColor, RoundedCornerShape(cornerRadiusDp))
                    .padding(horizontal = padXDp, vertical = padYDp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    style = textStyle,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

