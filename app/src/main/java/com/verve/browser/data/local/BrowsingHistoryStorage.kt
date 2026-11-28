package com.verve.browser.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class HistoryEntry(
    val id: String,
    val url: String,
    val title: String,
    val visitedAtMillis: Long
)

object BrowsingHistoryStorage {
    private const val PREFS_NAME = "verve_browsing_history_prefs"
    private const val KEY_ENTRIES = "history_entries_v1"
    private const val MAX_ENTRIES = 500

    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            _entries.value = loadFromDisk(appContext)
            initialized = true
        }
    }

    /**
     * Records a visited page URL for normal (non-Incognito) tabs.
     * Callers must never invoke this for Incognito tabs.
     */
    fun recordVisit(url: String, title: String = "") {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty() ||
            cleanUrl.equals("about:blank", ignoreCase = true) ||
            cleanUrl.startsWith("data:", ignoreCase = true) ||
            cleanUrl.startsWith("javascript:", ignoreCase = true) ||
            cleanUrl.startsWith("file://", ignoreCase = true)
        ) {
            return
        }

        val cleanTitle = title.trim()
        val now = System.currentTimeMillis()

        mutate { current ->
            val latest = current.firstOrNull()
            // Deduplicate consecutive visits/reloads to the same URL within 10 minutes
            if (latest != null &&
                latest.url.equals(cleanUrl, ignoreCase = true) &&
                (now - latest.visitedAtMillis) < 10 * 60 * 1000L
            ) {
                val updatedTop = latest.copy(
                    title = cleanTitle.ifBlank { latest.title },
                    visitedAtMillis = now
                )
                listOf(updatedTop) + current.drop(1)
            } else {
                val newEntry = HistoryEntry(
                    id = UUID.randomUUID().toString(),
                    url = cleanUrl,
                    title = cleanTitle,
                    visitedAtMillis = now
                )
                (listOf(newEntry) + current).take(MAX_ENTRIES)
            }
        }
    }

    /**
     * Updates the title of the most recent visit matching [url] once WebChromeClient/WebView
     * finishes loading the page title.
     */
    fun updateTitleForUrl(url: String, title: String) {
        val cleanUrl = url.trim()
        val cleanTitle = title.trim()
        if (cleanUrl.isEmpty() || cleanTitle.isEmpty()) return

        mutate { current ->
            val index = current.indexOfFirst { it.url.equals(cleanUrl, ignoreCase = true) }
            if (index == -1 || current[index].title == cleanTitle) {
                current
            } else {
                current.toMutableList().apply {
                    this[index] = this[index].copy(title = cleanTitle)
                }
            }
        }
    }

    fun deleteEntry(id: String) {
        mutate { current -> current.filterNot { it.id == id } }
    }

    fun clearAll() {
        mutate { emptyList() }
    }

    private fun mutate(transform: (List<HistoryEntry>) -> List<HistoryEntry>) {
        var snapshot: List<HistoryEntry> = emptyList()
        _entries.update { current ->
            snapshot = transform(current)
            snapshot
        }
        saveToDisk(snapshot)
    }

    private fun saveToDisk(items: List<HistoryEntry>) {
        val ctx = appContextRef ?: return
        runCatching {
            val array = JSONArray()
            items.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("url", entry.url)
                        put("title", entry.title)
                        put("visitedAtMillis", entry.visitedAtMillis)
                    }
                )
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ENTRIES, array.toString())
                .apply()
        }
    }

    private fun loadFromDisk(context: Context): List<HistoryEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url").ifBlank { continue }
                    add(
                        HistoryEntry(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            url = url,
                            title = obj.optString("title", ""),
                            visitedAtMillis = obj.optLong("visitedAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}