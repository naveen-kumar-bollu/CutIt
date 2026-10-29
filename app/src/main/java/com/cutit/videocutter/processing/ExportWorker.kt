package com.cutit.videocutter.processing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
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
import com.cutit.videocutter.domain.model.TrimSelection
import com.cutit.videocutter.media.engine.FfmpegVideoEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

/** Runs a local export as persistent, user-visible work. All request data is URI/scalar only. */
class ExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val request = runCatching { readRequest() }.getOrElse {
            return Result.failure(workDataOf(KEY_ERROR to (it.message ?: "Invalid export request")))
        }
        val history = ExportHistoryRepository(applicationContext)
        fun saveHistory(status: String, progress: Int, message: String? = null) {
            history.upsert(
                ExportHistoryItem(
                    workId = id.toString(), inputUri = request.inputUri, outputUri = request.outputUri,
                    container = request.outputContainer, mode = request.mode,
                    createdAtMs = System.currentTimeMillis(), status = status, progress = progress, message = message
                )
            )
        }
        saveHistory(ExportHistoryItem.STATUS_RUNNING, 0, "Preparing export")
        return try {
            setForeground(foregroundInfo("Preparing export", 0))
            var completed = false
            FfmpegVideoEngine(applicationContext).export(request).collect { event ->
                when (event) {
                    is ExportEvent.Progress -> {
                        val percent = (event.fraction * 100f).toInt().coerceIn(0, 100)
                        setProgress(workDataOf(KEY_PROGRESS to percent, KEY_STATUS to "Exporting · ${event.speed ?: "working"}"))
                        saveHistory(ExportHistoryItem.STATUS_RUNNING, percent, "Exporting")
                        setForeground(foregroundInfo("Exporting · $percent%", percent))
                    }
                    ExportEvent.Completed -> completed = true
                    is ExportEvent.Failed -> throw ExportFailure(event.message)
                }
            }
            if (!completed) throw ExportFailure("Export ended before it completed")
            saveHistory(ExportHistoryItem.STATUS_COMPLETE, 100, "Export complete")
            Result.success(workDataOf(KEY_PROGRESS to 100, KEY_STATUS to "Export complete"))
        } catch (cancelled: CancellationException) {
            deletePartialOutput(Uri.parse(request.outputUri))
            saveHistory(ExportHistoryItem.STATUS_CANCELLED, 0, "Export cancelled")
            throw cancelled
        } catch (error: Exception) {
            deletePartialOutput(Uri.parse(request.outputUri))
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
        val indexes = inputData.getString(KEY_STREAMS).orEmpty().split(',')
            .mapNotNull(String::toIntOrNull).toSet()
        require(indexes.isNotEmpty()) { "No streams selected" }
        return ExportRequest(input, output, TrimSelection(start, end), container, mode, indexes)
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
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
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
        const val KEY_STREAMS = "streams"
        const val KEY_PROGRESS = "progress"
        const val KEY_STATUS = "status"
        const val KEY_ERROR = "error"
        const val CHANNEL_ID = "cutit_exports"
        private const val NOTIFICATION_ID = 4182

        fun inputData(request: ExportRequest) = workDataOf(
            KEY_INPUT to request.inputUri,
            KEY_OUTPUT to request.outputUri,
            KEY_START to request.selection.startMs,
            KEY_END to request.selection.endMs,
            KEY_CONTAINER to request.outputContainer.name,
            KEY_MODE to request.mode.name,
            KEY_STREAMS to request.selectedStreamIndexes.sorted().joinToString(",")
        )
    }
}
