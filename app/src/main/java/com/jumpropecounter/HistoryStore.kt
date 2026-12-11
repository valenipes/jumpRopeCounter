package com.jumpropecounter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Represents a completed jump session.
 */
data class SessionRecord(
    val timestamp: Long,      // epoch millis
    val jumps: Int,
    val durationMs: Long
) {
    val formattedDate: String
        get() = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

    val formattedDuration: String
        get() {
            val totalSeconds = durationMs / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            return String.format("%02d:%02d", minutes, seconds)
        }

    val jumpsPerMinute: Double
        get() = if (durationMs > 0) jumps * 60000.0 / durationMs else 0.0
}

/**
 * Persistence of the session history in SharedPreferences (JSON).
 */
object HistoryStore {

    private const val PREFS_NAME = "jump_history"
    private const val KEY_SESSIONS = "sessions"

    fun saveSession(context: Context, session: SessionRecord) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val sessions = loadSessions(context)
        val updated = sessions + session

        // Keep only the most recent sessions, according to the limit chosen
        // by the user (Settings → Sessions to remember, default 100).
        // If "Never delete" is active, none are discarded.
        val trimmed = if (StatsManager.isNeverForget(context)) {
            updated
        } else {
            updated.takeLast(StatsManager.getMaxSessions(context))
        }

        val jsonArray = JSONArray()
        for (s in trimmed) {
            val obj = JSONObject()
            obj.put("timestamp", s.timestamp)
            obj.put("jumps", s.jumps)
            obj.put("durationMs", s.durationMs)
            jsonArray.put(obj)
        }

        prefs.edit().putString(KEY_SESSIONS, jsonArray.toString()).apply()
    }

    fun loadSessions(context: Context): List<SessionRecord> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_SESSIONS, null) ?: return emptyList()

        return try {
            val array = JSONArray(json)
            val sessions = mutableListOf<SessionRecord>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                sessions.add(
                    SessionRecord(
                        timestamp = obj.getLong("timestamp"),
                        jumps = obj.getInt("jumps"),
                        durationMs = obj.getLong("durationMs")
                    )
                )
            }
            sessions.sortedByDescending { it.timestamp }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Deletes a single session identified by its timestamp. */
    fun deleteSession(context: Context, timestamp: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val remaining = loadSessions(context).filter { it.timestamp != timestamp }

        val jsonArray = JSONArray()
        for (s in remaining) {
            val obj = JSONObject()
            obj.put("timestamp", s.timestamp)
            obj.put("jumps", s.jumps)
            obj.put("durationMs", s.durationMs)
            jsonArray.put(obj)
        }

        prefs.edit().putString(KEY_SESSIONS, jsonArray.toString()).apply()
    }

    fun clearAll(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_SESSIONS).apply()
    }

    fun getTotalSessions(context: Context): Int = loadSessions(context).size

    fun getTotalJumps(context: Context): Int = loadSessions(context).sumOf { it.jumps }
}