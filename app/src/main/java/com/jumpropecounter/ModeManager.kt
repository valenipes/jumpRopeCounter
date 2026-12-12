package com.jumpropecounter

import android.content.Context

/**
 * Management of the recording mode and of the timer duration.
 *
 * Two modes selectable in the main screen (panel above the jump counter):
 * - [MODE_STOPWATCH] (default): stopwatch, the recording ends only with the
 *   button;
 * - [MODE_TIMER]: the recording stops automatically when the time chosen by
 *   the user expires.
 *
 * The choice is persisted in SharedPreferences (keys `rec_mode`,
 * `timer_minutes`, `timer_seconds` and `delay_seconds` in the "settings"
 * prefs).
 */
object ModeManager {

    private const val PREFS_NAME = "settings"

    const val KEY_MODE = "rec_mode"
    const val KEY_TIMER_MINUTES = "timer_minutes"
    const val KEY_TIMER_SECONDS = "timer_seconds"
    const val KEY_DELAY_SECONDS = "delay_seconds"

    const val MODE_TIMER = "timer"
    const val MODE_STOPWATCH = "stopwatch"

    /** Default timer duration: 1 minute. */
    const val DEFAULT_TIMER_MS = 60_000L

    /** Default delay before the recording starts: 0 (no wait). */
    const val DEFAULT_DELAY_SECONDS = 0

    /** Saved current mode (default: stopwatch). */
    fun getMode(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MODE, MODE_STOPWATCH) ?: MODE_STOPWATCH
    }

    fun setMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode).apply()
    }

    /** Timer duration in milliseconds (default: 1 minute). */
    fun getTimerDurationMs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val minutes = prefs.getInt(KEY_TIMER_MINUTES, (DEFAULT_TIMER_MS / 60000).toInt())
        val seconds = prefs.getInt(KEY_TIMER_SECONDS, (DEFAULT_TIMER_MS % 60000).toInt() / 1000)
        return (minutes * 60L + seconds) * 1000L
    }

    fun setTimerDurationMs(context: Context, durationMs: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_TIMER_MINUTES, (durationMs / 60000).toInt())
            .putInt(KEY_TIMER_SECONDS, ((durationMs % 60000) / 1000).toInt())
            .apply()
    }

    /** Seconds to wait before the recording starts (default: 0). */
    fun getDelaySeconds(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_DELAY_SECONDS, DEFAULT_DELAY_SECONDS)
    }

    fun setDelaySeconds(context: Context, seconds: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_DELAY_SECONDS, seconds)
            .apply()
    }
}