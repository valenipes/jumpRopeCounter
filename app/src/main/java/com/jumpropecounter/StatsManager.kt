package com.jumpropecounter

import android.content.Context

/**
 * "How many sessions to remember" setting for the statistics: limit of
 * sessions kept in the history. On a new session the oldest are discarded.
 * Default 100, freely adjustable from Settings → dedicated page; with
 * "Never delete" sessions are never discarded.
 */
object StatsManager {

    private const val PREFS_NAME = "settings"
    const val KEY_MAX_SESSIONS = "stats_max_sessions"
    const val KEY_NEVER_FORGET = "stats_never_forget"

    /** Maximum number of sessions kept (default 100). */
    const val DEFAULT_MAX_SESSIONS = 100

    /** Minimum of the limit entered by the user. */
    const val MIN_MAX_SESSIONS = 1

    /** Returns the saved limit, or the default. */
    fun getMaxSessions(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MAX_SESSIONS, DEFAULT_MAX_SESSIONS)
    }

    /** Saves the limit chosen by the user (at least [MIN_MAX_SESSIONS]). */
    fun setMaxSessions(context: Context, value: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MAX_SESSIONS, value.coerceAtLeast(MIN_MAX_SESSIONS))
            .apply()
    }

    /** If active, sessions are never discarded (all are kept). */
    fun isNeverForget(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NEVER_FORGET, false)
    }

    /** Enables/disables "Never delete". */
    fun setNeverForget(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NEVER_FORGET, value)
            .apply()
    }
}