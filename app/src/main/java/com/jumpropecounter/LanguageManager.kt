package com.jumpropecounter

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/**
 * Management of the app language.
 * The choice is persisted in SharedPreferences; the value "system" follows the phone's language.
 */
object LanguageManager {

    private const val PREFS_NAME = "settings"
    private const val KEY_LANGUAGE = "language"

    const val SYSTEM = "system"
    const val ITALIAN = "it"
    const val ENGLISH = "en"

    /**
     * The most spoken languages in the world, with the name in their original language
     * (endonym, so it stays readable whatever the app language is).
     * Each entry is a pair (language tag, endonym).
     */
    val spokenLanguages: List<Pair<String, String>> = listOf(
        ITALIAN to "Italiano",
        ENGLISH to "English",
        "es" to "Español",
        "zh" to "中文",
        "hi" to "हिन्दी",
        "ar" to "العربية",
        "fr" to "Français",
        "ru" to "Русский",
        "pt" to "Português",
        "ja" to "日本語",
        "de" to "Deutsch",
        "ko" to "한국어",
        "tr" to "Türkçe",
        "pl" to "Polski",
        "nl" to "Nederlands"
    )

    /** Returns the saved language code, or "system" if not set. */
    fun getLanguage(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM
    }

    /** Saves the chosen language and applies the change to the current activity. */
    fun setLanguage(context: Context, language: String, activity: AppCompatActivity) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language)
            .apply()

        val locale = if (language == SYSTEM) {
            Locale.getDefault()
        } else {
            Locale.forLanguageTag(language)
        }
        Locale.setDefault(locale)

        val config = Configuration(activity.resources.configuration)
        config.locale = locale
        activity.resources.updateConfiguration(config, activity.resources.displayMetrics)

        activity.recreate()
    }
}