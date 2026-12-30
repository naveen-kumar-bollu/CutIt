package com.cutit.videocutter.data.repository

import android.content.Context
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.TrimMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Device-local index of exports persisted as a JSON file in filesDir (supports 100 items cleanly).
 * Shares one process-wide StateFlow so ExportWorker and UI stay synchronized.
 */
class ExportHistoryRepository(context: Context) {
    private val appContext = context.applicationContext
    private val storageFile: File get() = File(appContext.filesDir, HISTORY_FILE_NAME)

    val items: StateFlow<List<ExportHistoryItem>> = sharedFlow(appContext, storageFile)

    fun upsert(item: ExportHistoryItem) = synchronized(WRITE_LOCK) {
        val current = readItems(appContext, storageFile)
        val previous = current.firstOrNull { it.workId == item.workId }
        val normalized = if (previous != null) {
            item.copy(
                createdAtMs = previous.createdAtMs,
                displayName = item.displayName ?: previous.displayName,
                durationMs = if (item.durationMs > 0L) item.durationMs else previous.durationMs,
                fileSizeBytes = item.fileSizeBytes ?: previous.fileSizeBytes,
                requestJsonPath = item.requestJsonPath ?: previous.requestJsonPath
            )
        } else {
            item
        }
        val updated = (listOf(normalized) + current.filterNot { it.workId == item.workId })
            .sortedByDescending { it.createdAtMs }
            .take(MAX_ITEMS)
        persist(updated)
    }

    fun remove(workId: String) = synchronized(WRITE_LOCK) {
        val current = readItems(appContext, storageFile)
        current.firstOrNull { it.workId == workId }?.requestJsonPath?.let { path ->
            runCatching { File(path).delete() }
        }
        val updated = current.filterNot { it.workId == workId }
        persist(updated)
    }

    fun clearFinished() = synchronized(WRITE_LOCK) {
        val current = readItems(appContext, storageFile)
        current.filterNot { it.isActive }.forEach { item ->
            item.requestJsonPath?.let { path -> runCatching { File(path).delete() } }
        }
        persist(current.filter { it.isActive })
    }

    private fun persist(updated: List<ExportHistoryItem>) {
        sharedItemsFlow?.value = updated
        runCatching {
            val payload = JSONArray().apply {
                updated.forEach { value -> put(value.toJson()) }
            }.toString()
            val temp = File(storageFile.parentFile, "$HISTORY_FILE_NAME.tmp")
            temp.writeText(payload)
            if (!temp.renameTo(storageFile)) {
                storageFile.writeText(payload)
                temp.delete()
            }
        }
    }

    private fun ExportHistoryItem.toJson() = JSONObject().apply {
        put("workId", workId)
        put("inputUri", inputUri)
        put("outputUri", outputUri)
        put("container", container.name)
        put("mode", mode.name)
        put("trimMode", trimMode.name)
        put("createdAtMs", createdAtMs)
        put("status", status)
        put("progress", progress)
        put("message", message)
        put("displayName", displayName)
        put("durationMs", durationMs)
        if (fileSizeBytes != null) put("fileSizeBytes", fileSizeBytes)
        if (requestJsonPath != null) put("requestJsonPath", requestJsonPath)
    }

    companion object {
        private const val LEGACY_PREFERENCES = "export_history"
        private const val LEGACY_KEY_ITEMS = "items"
        private const val HISTORY_FILE_NAME = "export_history.json"
        private const val MAX_ITEMS = 100
        private val WRITE_LOCK = Any()
        @Volatile
        private var sharedItemsFlow: MutableStateFlow<List<ExportHistoryItem>>? = null

        private fun sharedFlow(context: Context, file: File): StateFlow<List<ExportHistoryItem>> {
            val existing = sharedItemsFlow
            if (existing != null) return existing.asStateFlow()
            return synchronized(WRITE_LOCK) {
                val flow = sharedItemsFlow ?: MutableStateFlow(readItems(context, file)).also {
                    sharedItemsFlow = it
                }
                flow.asStateFlow()
            }
        }

        private fun readItems(context: Context, file: File): List<ExportHistoryItem> {
            val raw = when {
                file.isFile -> runCatching { file.readText() }.getOrNull()
                else -> {
                    // One-time migration from legacy SharedPreferences storage
                    val prefs = context.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
                    prefs.getString(LEGACY_KEY_ITEMS, null)?.also { legacy ->
                        runCatching { file.writeText(legacy) }
                        prefs.edit().remove(LEGACY_KEY_ITEMS).apply()
                    }
                }
            } ?: "[]"
            return runCatching {
                val data = JSONArray(raw)
                (0 until data.length()).mapNotNull { index ->
                    val value = data.optJSONObject(index) ?: return@mapNotNull null
                    val container = runCatching { OutputContainer.valueOf(value.getString("container")) }.getOrNull()
                        ?: return@mapNotNull null
                    val mode = runCatching { ExportMode.valueOf(value.getString("mode")) }.getOrNull()
                        ?: return@mapNotNull null
                    val trimMode = runCatching {
                        TrimMode.valueOf(value.optString("trimMode", TrimMode.KEEP_SELECTION.name))
                    }.getOrDefault(TrimMode.KEEP_SELECTION)
                    ExportHistoryItem(
                        workId = value.getString("workId"),
                        inputUri = value.getString("inputUri"),
                        outputUri = value.getString("outputUri"),
                        container = container,
                        mode = mode,
                        trimMode = trimMode,
                        createdAtMs = value.getLong("createdAtMs"),
                        status = value.getString("status"),
                        progress = value.optInt("progress", 0),
                        message = value.optString("message").takeIf(String::isNotBlank),
                        displayName = value.optString("displayName").takeIf(String::isNotBlank),
                        durationMs = value.optLong("durationMs", 0L),
                        fileSizeBytes = value.optLong("fileSizeBytes", -1L).takeIf { it > 0L },
                        requestJsonPath = value.optString("requestJsonPath").takeIf(String::isNotBlank)
                    )
                }.sortedByDescending { it.createdAtMs }.take(MAX_ITEMS)
            }.getOrDefault(emptyList())
        }
    }
}

data class ExportHistoryItem(
    val workId: String,
    val inputUri: String,
    val outputUri: String,
    val container: OutputContainer,
    val mode: ExportMode,
    val trimMode: TrimMode = TrimMode.KEEP_SELECTION,
    val createdAtMs: Long,
    val status: String,
    val progress: Int = 0,
    val message: String? = null,
    val displayName: String? = null,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long? = null,
    val requestJsonPath: String? = null
) {
    val isActive: Boolean get() = status == STATUS_QUEUED || status == STATUS_RUNNING

    companion object {
        const val STATUS_QUEUED = "QUEUED"
        const val STATUS_RUNNING = "RUNNING"
        const val STATUS_COMPLETE = "COMPLETE"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_CANCELLED = "CANCELLED"
    }
}
