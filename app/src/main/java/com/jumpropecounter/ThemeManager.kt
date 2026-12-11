package com.jumpropecounter

import android.content.Context
import android.content.res.TypedArray
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

/**
 * Management of the app theme.
 * The choice is persisted in SharedPreferences; the value "system" follows
 * the theme set on the phone.
 */
object ThemeManager {

    private const val PREFS_NAME = "settings"
    private const val KEY_THEME = "theme"

    /** Default theme: follows the phone's color palette. */
    const val SYSTEM = "system"
    /** Forced dark theme. */
    const val DARK = "dark"
    /** Forced light (white) theme. */
    const val LIGHT = "light"

    /** Returns the saved theme, or "system" if not set. */
    fun getTheme(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, SYSTEM) ?: SYSTEM
    }

    /** Maps the saved theme to the AppCompat night mode. */
    private fun nightMode(theme: String): Int = when (theme) {
        DARK -> AppCompatDelegate.MODE_NIGHT_YES
        LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    /** Applies the saved theme (to be called in onCreate, before super.onCreate). */
    fun applyTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(nightMode(getTheme(context)))
    }

    /** Saves the chosen theme and recreates the activity to apply it immediately. */
    fun setTheme(context: Context, theme: String, activity: AppCompatActivity) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, theme)
            .apply()

        AppCompatDelegate.setDefaultNightMode(nightMode(theme))
        activity.recreate()
    }

    /** Resolves a theme attribute (e.g. R.attr.appAccent) in the current context.
     *  Includes any dynamic overlay already applied (e.g. phone colors). */
    fun resolveThemeColor(context: Context, attr: Int): Int {
        val typedArray = context.theme.obtainStyledAttributes(intArrayOf(attr))
        return try {
            typedArray.getColor(0, android.graphics.Color.BLACK)
        } finally {
            typedArray.recycle()
        }
    }
}