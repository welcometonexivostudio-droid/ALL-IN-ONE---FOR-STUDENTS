package com.nexivo.allinone

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One finished job (a PDF that was made, or a set of images that were saved). */
data class LogEntry(
    val tool: String,
    val title: String,
    val detail: String,
    val uris: List<String>,
    val mime: String,
    val time: Long
)

/** Saves the history of each tool on the phone (newest first, last 50 per tool). */
object ActivityLog {
    private const val LIMIT = 50

    private fun key(tool: String) = "log_$tool"

    fun load(prefs: SharedPreferences, tool: String): List<LogEntry> {
        val raw = prefs.getString(key(tool), null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val uriArray = o.optJSONArray("uris") ?: JSONArray()
                LogEntry(
                    tool = tool,
                    title = o.optString("title"),
                    detail = o.optString("detail"),
                    uris = (0 until uriArray.length()).map { uriArray.getString(it) },
                    mime = o.optString("mime"),
                    time = o.optLong("time")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(prefs: SharedPreferences, tool: String, entries: List<LogEntry>) {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject()
                    .put("title", e.title)
                    .put("detail", e.detail)
                    .put("uris", JSONArray(e.uris))
                    .put("mime", e.mime)
                    .put("time", e.time)
            )
        }
        prefs.edit().putString(key(tool), array.toString()).apply()
    }

    fun add(prefs: SharedPreferences, entry: LogEntry): List<LogEntry> {
        val updated = (listOf(entry) + load(prefs, entry.tool)).take(LIMIT)
        save(prefs, entry.tool, updated)
        return updated
    }

    fun remove(prefs: SharedPreferences, entry: LogEntry): List<LogEntry> {
        val updated = load(prefs, entry.tool).filterNot { it.time == entry.time && it.title == entry.title }
        save(prefs, entry.tool, updated)
        return updated
    }

    fun clear(prefs: SharedPreferences, tool: String) {
        prefs.edit().remove(key(tool)).apply()
    }
}
