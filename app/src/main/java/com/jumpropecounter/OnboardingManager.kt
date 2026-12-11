package com.jumpropecounter

import android.content.Context

/**
 * Tracks whether the onboarding (first-launch intro) has already been shown.
 * The flag is persisted in SharedPreferences (prefs "onboarding", key "shown").
 */
object OnboardingManager {

    private const val PREFS_NAME = "onboarding"
    private const val KEY_SHOWN = "shown"

    /** Returns true if the onboarding has already been completed/shown. */
    fun isShown(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_SHOWN, false)

    /** Marks the onboarding as shown so it is never displayed again. */
    fun markShown(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SHOWN, true).apply()
    }
}