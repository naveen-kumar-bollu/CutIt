package com.cutit.videocutter.processing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.cutit.videocutter.R
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.CanvasAspectRatio
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.ExportEvent
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExternalAudioTrack
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.MediaOverlayItem
import com.cutit.videocutter.domain.model.MergeTransition
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.OverlayTextStyle
import com.cutit.videocutter.domain.model.OverlayType
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.domain.model.VideoAdjustments
import com.cutit.videocutter.media.engine.FfmpegVideoEngine
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Runs a local export as persistent, user-visible work.
 * Full requests are stored as JSON in filesDir/export-requests/ to avoid WorkManager's 10 KB Data limit
 * and to support retrying failed exports cleanly.
 */
class ExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val requestFilePath = inputData.getString(KEY_REQUEST_FILE)
        val request = runCatching {
            if (!requestFilePath.isNullOrBlank() && File(requestFilePath).isFile) {
                parseRequestJson(File(requestFilePath).readText())
            } else {
                readLegacyRequest()
            }
        }.getOrElse {
            return Result.failure(workDataOf(KEY_ERROR to (it.message ?: "Invalid export request")))
        }
        val outputUri = Uri.parse(request.outputUri)
        val outputName = request.outputDisplayName ?: queryDisplayName(outputUri)
        val history = ExportHistoryRepository(applicationContext)
        val exportDurationMs = inputData.getLong(KEY_EXPORT_DURATION, request.exportDurationMs.takeIf { it > 0L } ?: request.selection.durationMs)
        val requestWithDuration = request.copy(exportDurationMs = exportDurationMs)

        fun saveHistory(status: String, progress: Int, message: String? = null, fileSizeBytes: Long? = null) {
            history.upsert(
                ExportHistoryItem(
                    workId = id.toString(),
                    inputUri = requestWithDuration.inputUri,
                    outputUri = requestWithDuration.outputUri,
                    container = requestWithDuration.outputContainer,
                    mode = requestWithDuration.mode,
                    trimMode = requestWithDuration.trimMode,
                    createdAtMs = System.currentTimeMillis(),
                    status = status,
                    progress = progress,
                    message = message,
                    displayName = outputName,
                    durationMs = exportDurationMs,
                    fileSizeBytes = fileSizeBytes,
                    requestJsonPath = requestFilePath
                )
            )
        }

        saveHistory(ExportHistoryItem.STATUS_RUNNING, 0, "Preparing export")
        return try {
            setForeground(foregroundInfo("Preparing export", 0))
            var completed = false
            var lastNotifiedPercent = -1
            var lastUpdateElapsedMs = 0L

            FfmpegVideoEngine(applicationContext).export(requestWithDuration).collect { event ->
                when (event) {
                    is ExportEvent.Progress -> {
                        val percent = (event.fraction * 100f).toInt().coerceIn(0, 100)
                        val now = SystemClock.elapsedRealtime()
                        val shouldEmit = percent != lastNotifiedPercent &&
                            (now - lastUpdateElapsedMs >= PROGRESS_THROTTLE_MS || percent == 0 || percent == 100)
                        if (shouldEmit) {
                            lastNotifiedPercent = percent
                            lastUpdateElapsedMs = now
                            val statusText = if (event.speed != null) "Exporting · $percent% (${event.speed})" else "Exporting · $percent%"
                            setProgress(workDataOf(KEY_PROGRESS to percent, KEY_STATUS to statusText))
                            saveHistory(ExportHistoryItem.STATUS_RUNNING, percent, statusText)
                            setForeground(foregroundInfo(statusText, percent))
                        }
                    }
                    ExportEvent.Completed -> completed = true
                    is ExportEvent.Failed -> throw ExportFailure(event.message)
                }
            }
            if (!completed) throw ExportFailure("Export ended before it completed")
            check(
                com.cutit.videocutter.data.media.MediaStoreOutputHelper.markCompleted(
                    applicationContext,
                    outputUri,
                    requestWithDuration.outputContainer
                )
            ) {
                "Export finished, but Android could not publish it in the expected destination folder"
            }
            val finalSize = queryFileSize(outputUri)
            saveHistory(ExportHistoryItem.STATUS_COMPLETE, 100, "Export complete", finalSize)
            Result.success(workDataOf(KEY_PROGRESS to 100, KEY_STATUS to "Export complete"))
        } catch (cancelled: CancellationException) {
            deletePartialOutput(outputUri)
            saveHistory(ExportHistoryItem.STATUS_CANCELLED, 0, "Export cancelled")
            throw cancelled
        } catch (error: Exception) {
            deletePartialOutput(outputUri)
            saveHistory(ExportHistoryItem.STATUS_FAILED, 0, error.message ?: "Export failed")
            Result.failure(workDataOf(KEY_ERROR to (error.message ?: "Export failed")))
        }
    }

    private fun readLegacyRequest(): ExportRequest {
        val input = inputData.getString(KEY_INPUT) ?: error("Missing input video")
        val output = inputData.getString(KEY_OUTPUT) ?: error("Missing output file")
        val start = inputData.getLong(KEY_START, -1L)
        val end = inputData.getLong(KEY_END, -1L)
        val container = inputData.getString(KEY_CONTAINER)?.let(OutputContainer::valueOf)
            ?: error("Missing output container")
        val mode = inputData.getString(KEY_MODE)?.let(ExportMode::valueOf)
            ?: error("Missing export mode")
        val trimMode = inputData.getString(KEY_TRIM_MODE)
            ?.let { runCatching { TrimMode.valueOf(it) }.getOrNull() }
            ?: TrimMode.KEEP_SELECTION
        val rotationDegrees = inputData.getInt(KEY_ROTATION, 0)
        val resolutionPreset = inputData.getString(KEY_RESOLUTION)
            ?.let { runCatching { ResolutionPreset.valueOf(it) }.getOrNull() }
            ?: ResolutionPreset.ORIGINAL
        val outputName = inputData.getString(KEY_OUTPUT_NAME)
        val cuts = inputData.getString(KEY_CUTS).orEmpty().split(';').mapNotNull { pair ->
            val parts = pair.split(',')
            if (parts.size == 2) {
                val s = parts[0].toLongOrNull()
                val e = parts[1].toLongOrNull()
                if (s != null && e != null && e > s) TrimSelection(s, e) else null
            } else null
        }
        val fadeIn = inputData.getFloat(KEY_FADE_IN, 0f)
        val fadeOut = inputData.getFloat(KEY_FADE_OUT, 0f)
        val volumeBoost = inputData.getFloat(KEY_VOLUME_BOOST, 1.0f)

        val cropLeft = inputData.getFloat(KEY_CROP_LEFT, -1f)
        val cropTop = inputData.getFloat(KEY_CROP_TOP, -1f)
        val cropRight = inputData.getFloat(KEY_CROP_RIGHT, -1f)
        val cropBottom = inputData.getFloat(KEY_CROP_BOTTOM, -1f)
        val cropPreset = inputData.getString(KEY_CROP_PRESET)
            ?.let { runCatching { CropAspectRatio.valueOf(it) }.getOrNull() }
            ?: CropAspectRatio.FREE
        val cropRect = if (cropLeft >= 0f && cropTop >= 0f && cropRight > cropLeft && cropBottom > cropTop) {
            CropRect(cropLeft, cropTop, cropRight, cropBottom, cropPreset)
        } else null

        val canvasRatio = inputData.getString(KEY_CANVAS_RATIO)
            ?.let { runCatching { CanvasAspectRatio.valueOf(it) }.getOrNull() }
            ?: CanvasAspectRatio.ORIGINAL

        val speed = inputData.getFloat(KEY_PLAYBACK_SPEED, 1.0f)
        val isReversed = inputData.getBoolean(KEY_IS_REVERSED, false)
        val extAudioUri = inputData.getString(KEY_EXT_AUDIO_URI)
        val externalAudio = if (!extAudioUri.isNullOrBlank()) {
            ExternalAudioTrack(
                uri = extAudioUri,
                displayName = inputData.getString(KEY_EXT_AUDIO_NAME) ?: "External Audio",
                durationMs = inputData.getLong(KEY_EXT_AUDIO_DUR, 0L),
                startMs = inputData.getLong(KEY_EXT_AUDIO_START, 0L),
                endMs = inputData.getLong(KEY_EXT_AUDIO_END, 0L),
                volumeRatio = inputData.getFloat(KEY_EXT_AUDIO_VOL, 1.0f),
                mode = inputData.getString(KEY_EXT_AUDIO_MODE)
                    ?.let { runCatching { ExternalAudioMode.valueOf(it) }.getOrNull() }
                    ?: ExternalAudioMode.OVERLAY_MIX
            )
        } else null

        val extraInputUris = inputData.getString(KEY_EXTRA_INPUTS).orEmpty().split(';').filter { it.isNotBlank() }
        val audioSegments = parseAudioSegments(inputData.getString(KEY_AUDIO_SEGMENTS).orEmpty())
        val extraClips = parseExtraClips(inputData.getString(KEY_EXTRA_CLIPS).orEmpty())
        val originalAudioVolumeRatio = inputData.getFloat(KEY_ORIGINAL_AUDIO_VOLUME, 1f).coerceIn(0f, 2f)
        val indexes = inputData.getString(KEY_STREAMS).orEmpty().split(',').mapNotNull(String::toIntOrNull).toSet()
        require(indexes.isNotEmpty()) { "No streams selected" }

        return ExportRequest(
            inputUri = input,
            outputUri = output,
            selection = TrimSelection(start, end),
            outputContainer = container,
            mode = mode,
            selectedStreamIndexes = indexes,
            trimMode = trimMode,
            cuts = cuts,
            rotationDegrees = rotationDegrees,
            resolutionPreset = resolutionPreset,
            outputDisplayName = outputName,
            fadeInSeconds = fadeIn,
            fadeOutSeconds = fadeOut,
            volumeBoostRatio = volumeBoost,
            cropRect = cropRect,
            canvasAspectRatio = canvasRatio,
            playbackSpeed = speed,
            isReversed = isReversed,
            externalAudio = externalAudio,
            extraInputUris = extraInputUris,
            audioSegments = audioSegments,
            extraClips = extraClips,
            originalAudioVolumeRatio = originalAudioVolumeRatio
        )
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        applicationContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    private fun queryFileSize(uri: Uri): Long? {
        val queried = runCatching {
            applicationContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0).takeIf { it > 0L } else null }
        }.getOrNull()
        if (queried != null) return queried
        return runCatching {
            applicationContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { len -> len > 0L } }
        }.getOrNull()
    }

    private fun foregroundInfo(message: String, progress: Int): ForegroundInfo {
        ensureNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_cut)
            .setContentTitle("CutIt export")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, false)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                androidx.work.WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
            )
            .build()
        val type = when {
            Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            else -> 0
        }
        return ForegroundInfo(NOTIFICATION_ID, notification, type)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Video exports", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun deletePartialOutput(uri: Uri) {
        val resolver = applicationContext.contentResolver
        if (DocumentsContract.isDocumentUri(applicationContext, uri)) {
            val deleted = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)
            if (!deleted) runCatching { resolver.delete(uri, null, null) }
        } else {
            runCatching { resolver.delete(uri, null, null) }
        }
    }

    private class ExportFailure(message: String) : Exception(message)

    companion object {
        const val KEY_REQUEST_FILE = "request_file_path"
        const val KEY_INPUT = "input_uri"
        const val KEY_OUTPUT = "output_uri"
        const val KEY_START = "start_ms"
        const val KEY_END = "end_ms"
        const val KEY_CONTAINER = "container"
        const val KEY_MODE = "mode"
        const val KEY_TRIM_MODE = "trim_mode"
        const val KEY_ROTATION = "rotation"
        const val KEY_RESOLUTION = "resolution"
        const val KEY_OUTPUT_NAME = "output_name"
        const val KEY_EXPORT_DURATION = "export_duration_ms"
        const val KEY_STREAMS = "streams"
        const val KEY_CUTS = "cuts"
        const val KEY_FADE_IN = "fade_in"
        const val KEY_FADE_OUT = "fade_out"
        const val KEY_VOLUME_BOOST = "volume_boost"
        const val KEY_PROGRESS = "progress"
        const val KEY_STATUS = "status"
        const val KEY_ERROR = "error"

        const val KEY_CROP_LEFT = "crop_left"
        const val KEY_CROP_TOP = "crop_top"
        const val KEY_CROP_RIGHT = "crop_right"
        const val KEY_CROP_BOTTOM = "crop_bottom"
        const val KEY_CROP_PRESET = "crop_preset"

        const val KEY_CANVAS_RATIO = "canvas_ratio"
        const val KEY_PLAYBACK_SPEED = "playback_speed"
        const val KEY_IS_REVERSED = "is_reversed"

        const val KEY_EXT_AUDIO_URI = "ext_audio_uri"
        const val KEY_EXT_AUDIO_NAME = "ext_audio_name"
        const val KEY_EXT_AUDIO_DUR = "ext_audio_dur"
        const val KEY_EXT_AUDIO_START = "ext_audio_start"
        const val KEY_EXT_AUDIO_END = "ext_audio_end"
        const val KEY_EXT_AUDIO_VOL = "ext_audio_vol"
        const val KEY_EXT_AUDIO_MODE = "ext_audio_mode"

        const val KEY_EXTRA_INPUTS = "extra_inputs"
        const val KEY_AUDIO_SEGMENTS = "audio_segments"
        const val KEY_EXTRA_CLIPS = "extra_clips"
        const val KEY_ORIGINAL_AUDIO_VOLUME = "original_audio_volume"

        const val CHANNEL_ID = "cutit_exports"
        private const val NOTIFICATION_ID = 4182
        private const val PROGRESS_THROTTLE_MS = 400L

        /** Persists the request JSON to disk so WorkManager Data stays tiny even for huge timelines. */
        fun writeRequestFile(context: Context, request: ExportRequest, exportDurationMs: Long): File {
            val dir = File(context.applicationContext.filesDir, "export-requests").apply { mkdirs() }
            val file = File(dir, "req_${UUID.randomUUID()}.json")
            file.writeText(serializeRequestJson(request.copy(exportDurationMs = exportDurationMs)))
            return file
        }

        fun inputDataFromFile(requestFile: File, exportDurationMs: Long): Data = workDataOf(
            KEY_REQUEST_FILE to requestFile.absolutePath,
            KEY_EXPORT_DURATION to exportDurationMs
        )

        fun serializeRequestJson(request: ExportRequest): String = JSONObject().apply {
            put("inputUri", request.inputUri)
            put("outputUri", request.outputUri)
            put("startMs", request.selection.startMs)
            put("endMs", request.selection.endMs)
            put("container", request.outputContainer.name)
            put("mode", request.mode.name)
            put("trimMode", request.trimMode.name)
            put("rotation", request.rotationDegrees)
            put("resolution", request.resolutionPreset.name)
            if (request.outputDisplayName != null) put("outputName", request.outputDisplayName)
            put("exportDurationMs", request.exportDurationMs)
            put("streams", JSONArray(request.selectedStreamIndexes.sorted()))
            put("cuts", JSONArray().apply {
                request.cuts.forEach { put(JSONObject().apply { put("s", it.startMs); put("e", it.endMs) }) }
            })
            put("fadeIn", request.fadeInSeconds.toDouble())
            put("fadeOut", request.fadeOutSeconds.toDouble())
            put("volumeBoost", request.volumeBoostRatio.toDouble())
            put("canvasRatio", request.canvasAspectRatio.name)
            put("speed", request.playbackSpeed.toDouble())
            put("reversed", request.isReversed)
            put("originalAudioVolume", request.originalAudioVolumeRatio.toDouble())
            put("adjustments", JSONObject().apply {
                put("brightness", request.adjustments.brightness.toDouble())
                put("contrast", request.adjustments.contrast.toDouble())
                put("saturation", request.adjustments.saturation.toDouble())
                put("flipH", request.adjustments.flipHorizontal)
                put("flipV", request.adjustments.flipVertical)
            })
            request.cropRect?.let { crop ->
                put("crop", JSONObject().apply {
                    put("left", crop.leftFrac.toDouble())
                    put("top", crop.topFrac.toDouble())
                    put("right", crop.rightFrac.toDouble())
                    put("bottom", crop.bottomFrac.toDouble())
                    put("preset", crop.preset.name)
                })
            }
            request.externalAudio?.let { ext ->
                put("externalAudio", JSONObject().apply {
                    put("uri", ext.uri); put("name", ext.displayName); put("dur", ext.durationMs)
                    put("start", ext.startMs); put("end", ext.endMs); put("vol", ext.volumeRatio.toDouble())
                    put("mode", ext.mode.name)
                })
            }
            put("extraInputUris", JSONArray(request.extraInputUris))
            put("audioSegments", serializeAudioSegments(request.audioSegments))
            put("extraClips", serializeExtraClips(request.extraClips))
            put("normalizeAudio", request.normalizeAudio)
            if (request.targetSizeMb != null) put("targetSizeMb", request.targetSizeMb)
            put("mergeTransition", request.mergeTransition.name)
            put("transitionDurationMs", request.transitionDurationMs)
            if (request.metadataOverrides.isNotEmpty()) {
                put("metadataOverrides", JSONObject().apply {
                    request.metadataOverrides.forEach { (k, v) -> put(k, v) }
                })
            }
            if (request.overlays.isNotEmpty()) {
                put("overlays", serializeOverlays(request.overlays))
            }
        }.toString()

        fun parseRequestJson(raw: String): ExportRequest {
            val obj = JSONObject(raw)
            val streamsArr = obj.getJSONArray("streams")
            val streams = (0 until streamsArr.length()).map { streamsArr.getInt(it) }.toSet()
            val cutsArr = obj.optJSONArray("cuts") ?: JSONArray()
            val cuts = List(cutsArr.length()) { i ->
                val c = cutsArr.getJSONObject(i)
                val s = c.getLong("s").coerceAtLeast(0L)
                val e = c.getLong("e")
                if (e > s) TrimSelection(s, e) else null
            }.filterNotNull()
            val adjObj = obj.optJSONObject("adjustments")
            val adjustments = if (adjObj != null) VideoAdjustments(
                brightness = adjObj.optDouble("brightness", 0.0).toFloat(),
                contrast = adjObj.optDouble("contrast", 1.0).toFloat(),
                saturation = adjObj.optDouble("saturation", 1.0).toFloat(),
                flipHorizontal = adjObj.optBoolean("flipH", false),
                flipVertical = adjObj.optBoolean("flipV", false)
            ) else VideoAdjustments()
            val cropObj = obj.optJSONObject("crop")
            val crop = if (cropObj != null) CropRect(
                leftFrac = cropObj.optDouble("left", 0.0).toFloat(),
                topFrac = cropObj.optDouble("top", 0.0).toFloat(),
                rightFrac = cropObj.optDouble("right", 1.0).toFloat(),
                bottomFrac = cropObj.optDouble("bottom", 1.0).toFloat(),
                preset = runCatching { CropAspectRatio.valueOf(cropObj.optString("preset")) }.getOrDefault(CropAspectRatio.FREE)
            ) else null
            val extObj = obj.optJSONObject("externalAudio")
            val extAudio = if (extObj != null && extObj.optString("uri").isNotBlank()) {
                ExternalAudioTrack(
                    uri = extObj.getString("uri"),
                    displayName = extObj.optString("name", "External Audio"),
                    durationMs = extObj.optLong("dur", 0L),
                    startMs = extObj.optLong("start", 0L),
                    endMs = extObj.optLong("end", 0L),
                    volumeRatio = extObj.optDouble("vol", 1.0).toFloat(),
                    mode = runCatching { ExternalAudioMode.valueOf(extObj.optString("mode")) }.getOrDefault(ExternalAudioMode.OVERLAY_MIX)
                )
            } else null
            val extraUrisArr = obj.optJSONArray("extraInputUris") ?: JSONArray()
            val extraInputUris = List(extraUrisArr.length()) { extraUrisArr.getString(it) }.filter(String::isNotBlank)
            val audioSegments = parseAudioSegments(obj.optJSONArray("audioSegments")?.toString().orEmpty())
            val extraClips = parseExtraClips(obj.optJSONArray("extraClips")?.toString().orEmpty())

            return ExportRequest(
                inputUri = obj.getString("inputUri"),
                outputUri = obj.getString("outputUri"),
                selection = TrimSelection(obj.getLong("startMs"), obj.getLong("endMs")),
                outputContainer = OutputContainer.valueOf(obj.getString("container")),
                mode = ExportMode.valueOf(obj.getString("mode")),
                selectedStreamIndexes = streams,
                trimMode = runCatching { TrimMode.valueOf(obj.optString("trimMode")) }.getOrDefault(TrimMode.KEEP_SELECTION),
                cuts = cuts,
                rotationDegrees = obj.optInt("rotation", 0),
                resolutionPreset = runCatching { ResolutionPreset.valueOf(obj.optString("resolution")) }.getOrDefault(ResolutionPreset.ORIGINAL),
                outputDisplayName = obj.optString("outputName").takeIf(String::isNotBlank),
                fadeInSeconds = obj.optDouble("fadeIn", 0.0).toFloat(),
                fadeOutSeconds = obj.optDouble("fadeOut", 0.0).toFloat(),
                volumeBoostRatio = obj.optDouble("volumeBoost", 1.0).toFloat(),
                cropRect = crop,
                canvasAspectRatio = runCatching { CanvasAspectRatio.valueOf(obj.optString("canvasRatio")) }.getOrDefault(CanvasAspectRatio.ORIGINAL),
                adjustments = adjustments,
                playbackSpeed = obj.optDouble("speed", 1.0).toFloat(),
                isReversed = obj.optBoolean("reversed", false),
                externalAudio = extAudio,
                extraInputUris = extraInputUris,
                exportDurationMs = obj.optLong("exportDurationMs", 0L),
                audioSegments = audioSegments,
                extraClips = extraClips,
                originalAudioVolumeRatio = obj.optDouble("originalAudioVolume", 1.0).toFloat(),
                normalizeAudio = obj.optBoolean("normalizeAudio", false),
                targetSizeMb = if (obj.has("targetSizeMb")) obj.optInt("targetSizeMb").takeIf { it > 0 } else null,
                mergeTransition = runCatching { MergeTransition.valueOf(obj.optString("mergeTransition")) }
                    .getOrDefault(MergeTransition.NONE),
                transitionDurationMs = obj.optLong("transitionDurationMs", 500L).coerceIn(200L, 1_500L),
                metadataOverrides = obj.optJSONObject("metadataOverrides")?.let { metaObj ->
                    buildMap {
                        val keys = metaObj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val value = metaObj.optString(key).trim()
                            if (value.isNotEmpty()) put(key, value)
                        }
                    }
                }.orEmpty(),
                overlays = parseOverlays(obj.optJSONArray("overlays")?.toString().orEmpty())
            )
        }

        private fun serializeAudioSegments(segments: List<AudioTimelineSegment>) = JSONArray().also { array ->
            segments.forEach { segment ->
                array.put(JSONObject().apply {
                    put("id", segment.id)
                    put("uri", segment.uri)
                    put("name", segment.displayName)
                    put("duration", segment.mediaDurationMs)
                    put("in", segment.sourceStartMs)
                    put("out", segment.sourceEndMs)
                    put("at", segment.timelineStartMs)
                    put("volume", segment.volumeRatio.toDouble())
                    put("fadeIn", segment.fadeInSeconds.toDouble())
                    put("fadeOut", segment.fadeOutSeconds.toDouble())
                    put("mode", segment.mode.name)
                })
            }
        }

        private fun serializeExtraClips(clips: List<ExtraClipItem>) = JSONArray().also { array ->
            clips.forEach { clip ->
                array.put(JSONObject().apply {
                    put("id", clip.id)
                    put("uri", clip.uri)
                    put("name", clip.displayName)
                    put("duration", clip.durationMs)
                    put("in", clip.sourceStartMs)
                    put("out", clip.effectiveSourceEndMs)
                    put("speed", clip.playbackSpeed.toDouble())
                    put("hasCrop", clip.cropRect != null)
                    clip.cropRect?.let { crop ->
                        put("left", crop.leftFrac.toDouble())
                        put("top", crop.topFrac.toDouble())
                        put("right", crop.rightFrac.toDouble())
                        put("bottom", crop.bottomFrac.toDouble())
                        put("preset", crop.preset.name)
                    }
                })
            }
        }

        private fun parseAudioSegments(raw: String): List<AudioTimelineSegment> = runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                AudioTimelineSegment(
                    id = item.optString("id"),
                    uri = item.getString("uri"),
                    displayName = item.optString("name", "Audio"),
                    mediaDurationMs = item.optLong("duration", 0L),
                    sourceStartMs = item.optLong("in", 0L),
                    sourceEndMs = item.optLong("out", 0L),
                    timelineStartMs = item.optLong("at", 0L),
                    volumeRatio = item.optDouble("volume", 1.0).toFloat(),
                    fadeInSeconds = item.optDouble("fadeIn", 0.0).toFloat(),
                    fadeOutSeconds = item.optDouble("fadeOut", 0.0).toFloat(),
                    mode = runCatching { ExternalAudioMode.valueOf(item.optString("mode")) }
                        .getOrDefault(ExternalAudioMode.OVERLAY_MIX)
                )
            }
        }.getOrDefault(emptyList())

        private fun parseExtraClips(raw: String): List<ExtraClipItem> = runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val crop = if (item.optBoolean("hasCrop")) CropRect(
                    leftFrac = item.optDouble("left", 0.0).toFloat(),
                    topFrac = item.optDouble("top", 0.0).toFloat(),
                    rightFrac = item.optDouble("right", 1.0).toFloat(),
                    bottomFrac = item.optDouble("bottom", 1.0).toFloat(),
                    preset = runCatching { CropAspectRatio.valueOf(item.optString("preset")) }.getOrDefault(CropAspectRatio.FREE)
                ) else null
                ExtraClipItem(
                    id = item.optString("id"),
                    uri = item.getString("uri"),
                    displayName = item.optString("name", "Clip"),
                    durationMs = item.optLong("duration", 0L),
                    sourceStartMs = item.optLong("in", 0L),
                    sourceEndMs = item.optLong("out", item.optLong("duration", 0L)),
                    playbackSpeed = item.optDouble("speed", 1.0).toFloat(),
                    cropRect = crop
                )
            }
        }.getOrDefault(emptyList())

        private fun serializeOverlays(overlays: List<MediaOverlayItem>) = JSONArray().also { array ->
            overlays.forEach { ov ->
                array.put(JSONObject().apply {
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
        }

        private fun parseOverlays(raw: String): List<MediaOverlayItem> = runCatching {
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val type = runCatching { OverlayType.valueOf(item.optString("type")) }.getOrDefault(OverlayType.TEXT)
                MediaOverlayItem(
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    type = type,
                    imageUri = item.optString("uri").takeIf(String::isNotBlank),
                    displayName = item.optString("name", if (type == OverlayType.IMAGE) "Logo" else "Text"),
                    text = item.optString("text", ""),
                    textColorHex = item.optLong("color", 0xFFFFFFFFL),
                    textStyle = runCatching { OverlayTextStyle.valueOf(item.optString("style")) }
                        .getOrDefault(OverlayTextStyle.SHADOW),
                    centerXFrac = item.optDouble("cx", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                    centerYFrac = item.optDouble("cy", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                    widthFrac = item.optDouble("wf", if (type == OverlayType.IMAGE) 0.24 else 0.30).toFloat().coerceIn(0.06f, 0.90f),
                    opacity = item.optDouble("op", 1.0).toFloat().coerceIn(0.1f, 1.0f),
                    startMs = item.optLong("s", 0L).coerceAtLeast(0L),
                    endMs = item.optLong("e", 0L).coerceAtLeast(0L)
                )
            }
        }.getOrDefault(emptyList())

        fun inputData(request: ExportRequest, exportDurationMs: Long = request.selection.durationMs) = workDataOf(
            KEY_INPUT to request.inputUri,
            KEY_OUTPUT to request.outputUri,
            KEY_START to request.selection.startMs,
            KEY_END to request.selection.endMs,
            KEY_CONTAINER to request.outputContainer.name,
            KEY_MODE to request.mode.name,
            KEY_TRIM_MODE to request.trimMode.name,
            KEY_ROTATION to request.rotationDegrees,
            KEY_RESOLUTION to request.resolutionPreset.name,
            KEY_OUTPUT_NAME to request.outputDisplayName,
            KEY_EXPORT_DURATION to exportDurationMs,
            KEY_STREAMS to request.selectedStreamIndexes.sorted().joinToString(","),
            KEY_CUTS to request.cuts.joinToString(";") { "${it.startMs},${it.endMs}" },
            KEY_FADE_IN to request.fadeInSeconds,
            KEY_FADE_OUT to request.fadeOutSeconds,
            KEY_VOLUME_BOOST to request.volumeBoostRatio,
            KEY_CROP_LEFT to (request.cropRect?.leftFrac ?: -1f),
            KEY_CROP_TOP to (request.cropRect?.topFrac ?: -1f),
            KEY_CROP_RIGHT to (request.cropRect?.rightFrac ?: -1f),
            KEY_CROP_BOTTOM to (request.cropRect?.bottomFrac ?: -1f),
            KEY_CROP_PRESET to (request.cropRect?.preset?.name ?: ""),
            KEY_CANVAS_RATIO to request.canvasAspectRatio.name,
            KEY_PLAYBACK_SPEED to request.playbackSpeed,
            KEY_IS_REVERSED to request.isReversed,
            KEY_EXT_AUDIO_URI to (request.externalAudio?.uri ?: ""),
            KEY_EXT_AUDIO_NAME to (request.externalAudio?.displayName ?: ""),
            KEY_EXT_AUDIO_DUR to (request.externalAudio?.durationMs ?: 0L),
            KEY_EXT_AUDIO_START to (request.externalAudio?.startMs ?: 0L),
            KEY_EXT_AUDIO_END to (request.externalAudio?.endMs ?: 0L),
            KEY_EXT_AUDIO_VOL to (request.externalAudio?.volumeRatio ?: 1.0f),
            KEY_EXT_AUDIO_MODE to (request.externalAudio?.mode?.name ?: ""),
            KEY_EXTRA_INPUTS to request.extraInputUris.joinToString(";"),
            KEY_AUDIO_SEGMENTS to serializeAudioSegments(request.audioSegments).toString(),
            KEY_EXTRA_CLIPS to serializeExtraClips(request.extraClips).toString(),
            KEY_ORIGINAL_AUDIO_VOLUME to request.originalAudioVolumeRatio
        )
    }
}
