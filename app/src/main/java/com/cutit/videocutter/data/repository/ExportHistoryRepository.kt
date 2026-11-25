package com.cutit.videocutter.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.OutputContainer
import com.cutit.videocutter.domain.model.TrimMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Small, device-local index of exports.
 * Shares one process-wide StateFlow backed by SharedPreferences so ExportWorker and UI
 * stay synchronized without overwriting each other's updates.
 */
class ExportHistoryRepository(context: Context) {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    val items: StateFlow<List<ExportHistoryItem>> = sharedFlow(preferences)

    fun upsert(item: ExportHistoryItem) = synchronized(WRITE_LOCK) {
        val current = readItems(preferences)
        val previous = current.firstOrNull { it.workId == item.workId }
        val normalized = if (previous != null) {
            item.copy(
                createdAtMs = previous.createdAtMs,
                displayName = item.displayName ?: previous.displayName,
                durationMs = if (item.durationMs > 0L) item.durationMs else previous.durationMs,
                fileSizeBytes = item.fileSizeBytes ?: previous.fileSizeBytes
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
        val updated = readItems(preferences).filterNot { it.workId == workId }
        persist(updated)
    }

    fun clearFinished() = synchronized(WRITE_LOCK) {
        val updated = readItems(preferences).filter { it.isActive }
        persist(updated)
    }

    private fun persist(updated: List<ExportHistoryItem>) {
        sharedItemsFlow?.value = updated
        preferences.edit().putString(KEY_ITEMS, JSONArray().apply {
            updated.forEach { value -> put(value.toJson()) }
        }.toString()).apply()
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
    }

    companion object {
        private const val PREFERENCES = "export_history"
        private const val KEY_ITEMS = "items"
        private const val MAX_ITEMS = 30
        private val WRITE_LOCK = Any()
        @Volatile
        private var sharedItemsFlow: MutableStateFlow<List<ExportHistoryItem>>? = null

        private fun sharedFlow(preferences: SharedPreferences): StateFlow<List<ExportHistoryItem>> {
            val existing = sharedItemsFlow
            if (existing != null) return existing.asStateFlow()
            return synchronized(WRITE_LOCK) {
                val flow = sharedItemsFlow ?: MutableStateFlow(readItems(preferences)).also {
                    sharedItemsFlow = it
                }
                flow.asStateFlow()
            }
        }

        private fun readItems(preferences: SharedPreferences): List<ExportHistoryItem> = runCatching {
            val data = JSONArray(preferences.getString(KEY_ITEMS, "[]"))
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
                    fileSizeBytes = value.optLong("fileSizeBytes", -1L).takeIf { it > 0L }
                )
            }.sortedByDescending { it.createdAtMs }.take(MAX_ITEMS)
        }.getOrDefault(emptyList())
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
    val fileSizeBytes: Long? = null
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
