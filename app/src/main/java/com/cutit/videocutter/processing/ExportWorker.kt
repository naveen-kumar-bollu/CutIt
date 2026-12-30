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
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.cutit.videocutter.R
import com.cutit.videocutter.data.repository.ExportHistoryItem
import com.cutit.videocutter.data.repository.ExportHistoryRepository
import com.cutit.videocutter.domain.model.ExportEvent
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.ExportRequest
import com.cutit.videocutter.domain.model.AudioTimelineSegment
import com.cutit.videocutter.domain.model.ExternalAudioMode
import com.cutit.videocutter.domain.model.ExtraClipItem
import com.cutit.videocutter.domain.model.CropRect
import com.cutit.videocutter.domain.model.CropAspectRatio
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.ResolutionPreset
import com.cutit.videocutter.domain.model.TrimMode
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.media.engine.FfmpegVideoEngine
import kotlinx.coroutines.CancellationException

/** Runs a local export as persistent, user-visible work. All request data is URI/scalar only. */
class ExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val request = runCatching { readRequest() }.getOrElse {
            return Result.failure(workDataOf(KEY_ERROR to (it.message ?: "Invalid export request")))
        }
        val outputUri = Uri.parse(request.outputUri)
        val outputName = request.outputDisplayName ?: queryDisplayName(outputUri)
        val history = ExportHistoryRepository(applicationContext)
        val exportDurationMs = inputData.getLong(KEY_EXPORT_DURATION, request.selection.durationMs)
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
                    fileSizeBytes = fileSizeBytes
                )
            )
        }

        saveHistory(ExportHistoryItem.STATUS_RUNNING, 0, "Preparing export")
        return try {
            // Foreground promotion is required for reliable long-running local media processing.
            // If Android rejects it, fail visibly instead of silently running as killable background work.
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
                "Export finished, but Android could not publish it in the expected Videos/Music folder"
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

    private fun readRequest(): ExportRequest {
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
        val cutsRaw = inputData.getString(KEY_CUTS)
        val cuts = cutsRaw.orEmpty().split(';').mapNotNull { pair ->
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
            ?.let { runCatching { com.cutit.videocutter.domain.model.CropAspectRatio.valueOf(it) }.getOrNull() }
            ?: com.cutit.videocutter.domain.model.CropAspectRatio.FREE
        val cropRect = if (cropLeft >= 0f && cropTop >= 0f && cropRight > cropLeft && cropBottom > cropTop) {
            com.cutit.videocutter.domain.model.CropRect(cropLeft, cropTop, cropRight, cropBottom, cropPreset)
        } else null

        val canvasRatio = inputData.getString(KEY_CANVAS_RATIO)
            ?.let { runCatching { com.cutit.videocutter.domain.model.CanvasAspectRatio.valueOf(it) }.getOrNull() }
            ?: com.cutit.videocutter.domain.model.CanvasAspectRatio.ORIGINAL

        val speed = inputData.getFloat(KEY_PLAYBACK_SPEED, 1.0f)
        val isReversed = inputData.getBoolean(KEY_IS_REVERSED, false)

        val extAudioUri = inputData.getString(KEY_EXT_AUDIO_URI)
        val extAudioName = inputData.getString(KEY_EXT_AUDIO_NAME) ?: "External Audio"
        val extAudioDur = inputData.getLong(KEY_EXT_AUDIO_DUR, 0L)
        val extAudioStart = inputData.getLong(KEY_EXT_AUDIO_START, 0L)
        val extAudioEnd = inputData.getLong(KEY_EXT_AUDIO_END, 0L)
        val extAudioVol = inputData.getFloat(KEY_EXT_AUDIO_VOL, 1.0f)
        val extAudioMode = inputData.getString(KEY_EXT_AUDIO_MODE)
            ?.let { runCatching { com.cutit.videocutter.domain.model.ExternalAudioMode.valueOf(it) }.getOrNull() }
            ?: com.cutit.videocutter.domain.model.ExternalAudioMode.OVERLAY_MIX

        val externalAudio = if (!extAudioUri.isNullOrBlank()) {
            com.cutit.videocutter.domain.model.ExternalAudioTrack(
                uri = extAudioUri,
                displayName = extAudioName,
                durationMs = extAudioDur,
                startMs = extAudioStart,
                endMs = extAudioEnd,
                volumeRatio = extAudioVol,
                mode = extAudioMode
            )
        } else null

        val extraInputsRaw = inputData.getString(KEY_EXTRA_INPUTS)
        val extraInputUris = extraInputsRaw.orEmpty().split(';').filter { it.isNotBlank() }
        val audioSegments = runCatching {
            val array = org.json.JSONArray(inputData.getString(KEY_AUDIO_SEGMENTS).orEmpty())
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
                    mode = runCatching { ExternalAudioMode.valueOf(item.optString("mode")) }
                        .getOrDefault(ExternalAudioMode.OVERLAY_MIX)
                )
            }
        }.getOrDefault(emptyList())
        val extraClips = runCatching {
            val array = org.json.JSONArray(inputData.getString(KEY_EXTRA_CLIPS).orEmpty())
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
        val originalAudioVolumeRatio = inputData.getFloat(KEY_ORIGINAL_AUDIO_VOLUME, 1f).coerceIn(0f, 2f)

        val indexes = inputData.getString(KEY_STREAMS).orEmpty().split(',')
            .mapNotNull(String::toIntOrNull).toSet()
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
            KEY_AUDIO_SEGMENTS to org.json.JSONArray().also { array ->
                request.audioSegments.forEach { segment ->
                    array.put(org.json.JSONObject().apply {
                        put("id", segment.id)
                        put("uri", segment.uri)
                        put("name", segment.displayName)
                        put("duration", segment.mediaDurationMs)
                        put("in", segment.sourceStartMs)
                        put("out", segment.sourceEndMs)
                        put("at", segment.timelineStartMs)
                        put("volume", segment.volumeRatio.toDouble())
                        put("mode", segment.mode.name)
                    })
                }
            }.toString(),
            KEY_EXTRA_CLIPS to org.json.JSONArray().also { array ->
                request.extraClips.forEach { clip ->
                    array.put(org.json.JSONObject().apply {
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
            }.toString(),
            KEY_ORIGINAL_AUDIO_VOLUME to request.originalAudioVolumeRatio
        )
    }
}
