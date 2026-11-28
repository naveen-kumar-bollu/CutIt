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

        fun saveHistory(status: String, progress: Int, message: String? = null, fileSizeBytes: Long? = null) {
            history.upsert(
                ExportHistoryItem(
                    workId = id.toString(),
                    inputUri = request.inputUri,
                    outputUri = request.outputUri,
                    container = request.outputContainer,
                    mode = request.mode,
                    trimMode = request.trimMode,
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
            // Gracefully ignore Android 12+ background foreground-service restrictions so exports still finish.
            runCatching { setForeground(foregroundInfo("Preparing export", 0)) }
            var completed = false
            var lastNotifiedPercent = -1
            var lastUpdateElapsedMs = 0L

            FfmpegVideoEngine(applicationContext).export(request).collect { event ->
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
                            runCatching { setForeground(foregroundInfo(statusText, percent)) }
                        }
                    }
                    ExportEvent.Completed -> completed = true
                    is ExportEvent.Failed -> throw ExportFailure(event.message)
                }
            }
            if (!completed) throw ExportFailure("Export ended before it completed")
            com.cutit.videocutter.data.media.MediaStoreOutputHelper.markCompleted(applicationContext, outputUri)
            val finalSize = queryFileSize(outputUri)
            saveHistory(ExportHistoryItem.STATUS_COMPLETE, 100, "Export complete", finalSize)
            Result.success(workDataOf(KEY_PROGRESS to 100, KEY_STATUS to "Export complete"))
        } catch (cancelled: CancellationException) {
            deletePartialOutput(outputUri)
            saveHistory(ExportHistoryItem.STATUS_CANCELLED, 0, "Export cancelled")
            throw cancelled
        } catch (error: Exception) {
            com.google.firebase.crashlytics.FirebaseCrashlytics.getInstance().recordException(error)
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
            volumeBoostRatio = volumeBoost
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
            KEY_VOLUME_BOOST to request.volumeBoostRatio
        )
    }
}
