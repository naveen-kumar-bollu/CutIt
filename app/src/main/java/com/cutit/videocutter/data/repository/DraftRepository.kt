package com.cutit.videocutter.data.repository

import android.content.Context
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.MediaOverlayItem
import com.cutit.videocutter.domain.model.OverlayTextStyle
import com.cutit.videocutter.domain.model.OverlayType
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoAdjustments
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class EditorDraft(
    val sourceUri: String,
    val displayName: String? = null,
    val durationMs: Long = 0L,
    val selection: TrimSelection? = null,
    val keepRange: TrimSelection? = null,
    val cuts: List<TrimSelection> = emptyList(),
    val trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    val cropRect: CropRect? = null,
    val canvasAspectRatio: CanvasAspectRatio = CanvasAspectRatio.ORIGINAL,
    val adjustments: VideoAdjustments = VideoAdjustments(),
    val exportPlaybackSpeed: Float = 1f,
    val isReversed: Boolean = false,
    val rotationDegrees: Int = 0,
    val audioSegments: List<AudioTimelineSegment> = emptyList(),
    val extraClips: List<ExtraClipItem> = emptyList(),
    val originalAudioVolumeRatio: Float = 1f,
    val overlays: List<MediaOverlayItem> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

/** Stores the latest auto-saved editor session locally so users can resume editing across launches. */
class DraftRepository(context: Context) {
    private val draftFile = File(context.applicationContext.filesDir, "active_draft.json")
    private val _draft = MutableStateFlow(readDraft(draftFile))
    val draft: StateFlow<EditorDraft?> = _draft.asStateFlow()

    fun save(draft: EditorDraft) {
        synchronized(LOCK) {
            _draft.value = draft
            runCatching {
                val json = draft.toJson().toString()
                val tmp = File(draftFile.parentFile, "active_draft.json.tmp")
                tmp.writeText(json)
                if (!tmp.renameTo(draftFile)) {
                    draftFile.writeText(json)
                    tmp.delete()
                }
            }
        }
    }

    fun clear() {
        synchronized(LOCK) {
            _draft.value = null
            runCatching { draftFile.delete() }
        }
    }

    private fun EditorDraft.toJson() = JSONObject().apply {
        put("sourceUri", sourceUri)
        if (displayName != null) put("displayName", displayName)
        put("durationMs", durationMs)
        selection?.let { put("selStart", it.startMs); put("selEnd", it.endMs) }
        keepRange?.let { put("keepStart", it.startMs); put("keepEnd", it.endMs) }
        put("trimMode", trimMode.name)
        put("canvasRatio", canvasAspectRatio.name)
        put("speed", exportPlaybackSpeed.toDouble())
        put("reversed", isReversed)
        put("rotation", rotationDegrees)
        put("origAudioVol", originalAudioVolumeRatio.toDouble())
        put("updatedAtMs", updatedAtMs)
        put("brightness", adjustments.brightness.toDouble())
        put("contrast", adjustments.contrast.toDouble())
        put("saturation", adjustments.saturation.toDouble())
        put("flipH", adjustments.flipHorizontal)
        put("flipV", adjustments.flipVertical)
        cropRect?.let {
            put("crop", JSONObject().apply {
                put("l", it.leftFrac.toDouble())
                put("t", it.topFrac.toDouble())
                put("r", it.rightFrac.toDouble())
                put("b", it.bottomFrac.toDouble())
                put("p", it.preset.name)
            })
        }
        put("cuts", JSONArray().apply {
            cuts.forEach { put(JSONObject().apply { put("s", it.startMs); put("e", it.endMs) }) }
        })
        put("audioSegments", JSONArray().apply {
            audioSegments.forEach { seg ->
                put(JSONObject().apply {
                    put("id", seg.id); put("uri", seg.uri); put("name", seg.displayName)
                    put("dur", seg.mediaDurationMs); put("in", seg.sourceStartMs); put("out", seg.sourceEndMs)
                    put("at", seg.timelineStartMs); put("vol", seg.volumeRatio.toDouble())
                    put("fadeIn", seg.fadeInSeconds.toDouble()); put("fadeOut", seg.fadeOutSeconds.toDouble())
                    put("mode", seg.mode.name)
                })
            }
        })
        put("extraClips", JSONArray().apply {
            extraClips.forEach { clip ->
                put(JSONObject().apply {
                    put("id", clip.id); put("uri", clip.uri); put("name", clip.displayName)
                    put("dur", clip.durationMs); put("in", clip.sourceStartMs); put("out", clip.effectiveSourceEndMs)
                    put("speed", clip.playbackSpeed.toDouble())
                    clip.cropRect?.let { c ->
                        put("crop", JSONObject().apply {
                            put("l", c.leftFrac.toDouble()); put("t", c.topFrac.toDouble())
                            put("r", c.rightFrac.toDouble()); put("b", c.bottomFrac.toDouble())
                            put("p", c.preset.name)
                        })
                    }
                })
            }
        })
        put("overlays", JSONArray().apply {
            overlays.forEach { ov ->
                put(JSONObject().apply {
                    put("id", ov.id)
                    put("type", ov.type.name)
                    if (ov.imageUri != null) put("uri", ov.imageUri)
                    put("name", ov.displayName)
                    put("text", ov.text)
                    put("color", ov.textColorHex)
                    put("style", ov.textStyle.name)
                    put("cx", ov.centerXFrac.toDouble())
                    put("cy", ov.centerYFrac.toDouble())
                    put("wf", ov.widthFrac.toDouble())
                    put("op", ov.opacity.toDouble())
                    put("s", ov.startMs)
                    put("e", ov.endMs)
                })
            }
        })
    }

    companion object {
        private val LOCK = Any()

        private fun parseCrop(obj: JSONObject?): CropRect? {
            obj ?: return null
            return CropRect(
                leftFrac = obj.optDouble("l", 0.0).toFloat(),
                topFrac = obj.optDouble("t", 0.0).toFloat(),
                rightFrac = obj.optDouble("r", 1.0).toFloat(),
                bottomFrac = obj.optDouble("b", 1.0).toFloat(),
                preset = runCatching { CropAspectRatio.valueOf(obj.optString("p")) }.getOrDefault(CropAspectRatio.FREE)
            )
        }

        private fun readDraft(file: File): EditorDraft? {
            if (!file.isFile) return null
            return runCatching {
                val obj = JSONObject(file.readText())
                val sourceUri = obj.getString("sourceUri").takeIf(String::isNotBlank) ?: return null
                val sel = if (obj.has("selStart") && obj.has("selEnd") && obj.getLong("selEnd") > obj.getLong("selStart")) {
                    TrimSelection(obj.getLong("selStart").coerceAtLeast(0L), obj.getLong("selEnd"))
                } else null
                val keep = if (obj.has("keepStart") && obj.has("keepEnd") && obj.getLong("keepEnd") > obj.getLong("keepStart")) {
                    TrimSelection(obj.getLong("keepStart").coerceAtLeast(0L), obj.getLong("keepEnd"))
                } else null
                val cutsArr = obj.optJSONArray("cuts") ?: JSONArray()
                val cuts = List(cutsArr.length()) { i ->
                    val c = cutsArr.getJSONObject(i)
                    val s = c.getLong("s").coerceAtLeast(0L)
                    val e = c.getLong("e")
                    if (e > s) TrimSelection(s, e) else null
                }.filterNotNull()
                val audioArr = obj.optJSONArray("audioSegments") ?: JSONArray()
                val audioSegs = List(audioArr.length()) { i ->
                    val a = audioArr.getJSONObject(i)
                    AudioTimelineSegment(
                        id = a.optString("id"),
                        uri = a.getString("uri"),
                        displayName = a.optString("name", "Audio"),
                        mediaDurationMs = a.optLong("dur", 0L),
                        sourceStartMs = a.optLong("in", 0L),
                        sourceEndMs = a.optLong("out", 0L),
                        timelineStartMs = a.optLong("at", 0L),
                        volumeRatio = a.optDouble("vol", 1.0).toFloat(),
                        fadeInSeconds = a.optDouble("fadeIn", 0.0).toFloat(),
                        fadeOutSeconds = a.optDouble("fadeOut", 0.0).toFloat(),
                        mode = runCatching { ExternalAudioMode.valueOf(a.optString("mode")) }.getOrDefault(ExternalAudioMode.OVERLAY_MIX)
                    )
                }
                val clipsArr = obj.optJSONArray("extraClips") ?: JSONArray()
                val extraClips = List(clipsArr.length()) { i ->
                    val c = clipsArr.getJSONObject(i)
                    ExtraClipItem(
                        id = c.optString("id"),
                        uri = c.getString("uri"),
                        displayName = c.optString("name", "Clip"),
                        durationMs = c.optLong("dur", 0L),
                        sourceStartMs = c.optLong("in", 0L),
                        sourceEndMs = c.optLong("out", c.optLong("dur", 0L)),
                        playbackSpeed = c.optDouble("speed", 1.0).toFloat(),
                        cropRect = parseCrop(c.optJSONObject("crop"))
                    )
                }
                val overlaysArr = obj.optJSONArray("overlays") ?: JSONArray()
                val overlays = List(overlaysArr.length()) { i ->
                    val o = overlaysArr.getJSONObject(i)
                    val type = runCatching { OverlayType.valueOf(o.optString("type")) }.getOrDefault(OverlayType.TEXT)
                    MediaOverlayItem(
                        id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                        type = type,
                        imageUri = o.optString("uri").takeIf(String::isNotBlank),
                        displayName = o.optString("name", if (type == OverlayType.IMAGE) "Logo" else "Text"),
                        text = o.optString("text", ""),
                        textColorHex = o.optLong("color", 0xFFFFFFFFL),
                        textStyle = runCatching { OverlayTextStyle.valueOf(o.optString("style")) }
                            .getOrDefault(OverlayTextStyle.SHADOW),
                        centerXFrac = o.optDouble("cx", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        centerYFrac = o.optDouble("cy", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        widthFrac = o.optDouble("wf", if (type == OverlayType.IMAGE) 0.24 else 0.30).toFloat().coerceIn(0.06f, 0.90f),
                        opacity = o.optDouble("op", 1.0).toFloat().coerceIn(0.1f, 1.0f),
                        startMs = o.optLong("s", 0L).coerceAtLeast(0L),
                        endMs = o.optLong("e", 0L).coerceAtLeast(0L)
                    )
                }
                EditorDraft(
                    sourceUri = sourceUri,
                    displayName = obj.optString("displayName").takeIf(String::isNotBlank),
                    durationMs = obj.optLong("durationMs", 0L),
                    selection = sel,
                    keepRange = keep,
                    cuts = cuts,
                    trimMode = runCatching { TrimMode.valueOf(obj.optString("trimMode")) }.getOrDefault(TrimMode.KEEP_SELECTION),
                    cropRect = parseCrop(obj.optJSONObject("crop")),
                    canvasAspectRatio = runCatching { CanvasAspectRatio.valueOf(obj.optString("canvasRatio")) }.getOrDefault(CanvasAspectRatio.ORIGINAL),
                    adjustments = VideoAdjustments(
                        brightness = obj.optDouble("brightness", 0.0).toFloat(),
                        contrast = obj.optDouble("contrast", 1.0).toFloat(),
                        saturation = obj.optDouble("saturation", 1.0).toFloat(),
                        flipHorizontal = obj.optBoolean("flipH", false),
                        flipVertical = obj.optBoolean("flipV", false)
                    ),
                    exportPlaybackSpeed = obj.optDouble("speed", 1.0).toFloat(),
                    isReversed = obj.optBoolean("reversed", false),
                    rotationDegrees = obj.optInt("rotation", 0),
                    audioSegments = audioSegs,
                    extraClips = extraClips,
                    originalAudioVolumeRatio = obj.optDouble("origAudioVol", 1.0).toFloat(),
                    overlays = overlays,
                    updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }.getOrNull()
        }
    }
}
