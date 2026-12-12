package com.jumpropecounter

import android.content.Context

/**
 * Persistence of the "Sounds" setting: enables or disables the countdown
 * audio (the beeps before the recording starts and the end-of-recording
 * countdown in timer mode). Default: enabled.
 */
object SoundsManager {

    private const val PREFS_NAME = "settings"
    const val KEY_ENABLED = "sounds_enabled"

    /** Returns whether the countdown sounds are enabled (default: true). */
    fun isEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
    }

    /** Saves whether the countdown sounds are enabled. */
    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }
}