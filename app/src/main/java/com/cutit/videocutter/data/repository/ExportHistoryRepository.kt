package com.cutit.videocutter.data.repository

import android.content.Context
import com.cutit.videocutter.domain.model.ExportMode
import com.cutit.videocutter.domain.model.OutputContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Small, device-local index of exports. WorkManager remains the source of truth for live work. */
class ExportHistoryRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(readItems())
    val items: StateFlow<List<ExportHistoryItem>> = _items.asStateFlow()

    fun upsert(item: ExportHistoryItem) = synchronized(WRITE_LOCK) {
        // Worker and UI hold different repository instances; always merge against disk to
        // avoid an older in-memory snapshot overwriting another instance's recent updates.
        val current = readItems()
        val previous = current.firstOrNull { it.workId == item.workId }
        val normalized = if (previous != null) item.copy(createdAtMs = previous.createdAtMs) else item
        val updated = (listOf(normalized) + current.filterNot { it.workId == item.workId })
            .sortedByDescending { it.createdAtMs }
            .take(MAX_ITEMS)
        _items.value = updated
        preferences.edit().putString(KEY_ITEMS, JSONArray().apply {
            updated.forEach { value -> put(value.toJson()) }
        }.toString()).apply()
    }

    private fun readItems(): List<ExportHistoryItem> = runCatching {
        val data = JSONArray(preferences.getString(KEY_ITEMS, "[]"))
        (0 until data.length()).mapNotNull { index ->
            val value = data.optJSONObject(index) ?: return@mapNotNull null
            ExportHistoryItem(
                workId = value.getString("workId"),
                inputUri = value.getString("inputUri"),
                outputUri = value.getString("outputUri"),
                container = OutputContainer.valueOf(value.getString("container")),
                mode = ExportMode.valueOf(value.getString("mode")),
                createdAtMs = value.getLong("createdAtMs"),
                status = value.getString("status"),
                progress = value.optInt("progress", 0),
                message = value.optString("message").takeIf(String::isNotBlank)
            )
        }.sortedByDescending { it.createdAtMs }.take(MAX_ITEMS)
    }.getOrDefault(emptyList())

    private fun ExportHistoryItem.toJson() = JSONObject().apply {
        put("workId", workId); put("inputUri", inputUri); put("outputUri", outputUri)
        put("container", container.name); put("mode", mode.name); put("createdAtMs", createdAtMs)
        put("status", status); put("progress", progress); put("message", message)
    }

    companion object {
        private const val PREFERENCES = "export_history"
        private const val KEY_ITEMS = "items"
        private const val MAX_ITEMS = 30
        private val WRITE_LOCK = Any()
    }
}

data class ExportHistoryItem(
    val workId: String,
    val inputUri: String,
    val outputUri: String,
    val container: OutputContainer,
    val mode: ExportMode,
    val createdAtMs: Long,
    val status: String,
    val progress: Int = 0,
    val message: String? = null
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
