package com.jumpropecounter

import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * Main settings page: list of entries.
 * Each specific setting has its own dedicated page.
 */
class SettingsFragment : Fragment() {

    private lateinit var languageSettingItem: LinearLayout
    private lateinit var languageSettingValue: TextView
    private lateinit var themeSettingItem: LinearLayout
    private lateinit var themeSettingValue: TextView
    private lateinit var advancedSettingItem: LinearLayout
    private lateinit var historyLimitSettingItem: LinearLayout
    private lateinit var historyLimitSettingValue: TextView
    private lateinit var clearHistorySettingItem: LinearLayout
    private lateinit var soundsSettingItem: LinearLayout
    private lateinit var soundsSwitch: SwitchMaterial

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        languageSettingItem = view.findViewById(R.id.language_setting_item)
        languageSettingValue = view.findViewById(R.id.language_setting_value)
        themeSettingItem = view.findViewById(R.id.theme_setting_item)
        themeSettingValue = view.findViewById(R.id.theme_setting_value)
        advancedSettingItem = view.findViewById(R.id.advanced_setting_item)
        historyLimitSettingItem = view.findViewById(R.id.history_limit_setting_item)
        historyLimitSettingValue = view.findViewById(R.id.history_limit_setting_value)
        clearHistorySettingItem = view.findViewById(R.id.clear_history_setting_item)
        soundsSettingItem = view.findViewById(R.id.sounds_setting_item)
        soundsSwitch = view.findViewById(R.id.sounds_switch)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.nav_settings))

        // Show the current language value
        languageSettingValue.text = getLanguageLabel(LanguageManager.getLanguage(requireContext()))

        // Show the current theme value
        themeSettingValue.text = getThemeLabel(ThemeManager.getTheme(requireContext()))

        languageSettingItem.setOnClickListener {
            (activity as? MainActivity)?.openLanguageSettings()
        }

        themeSettingItem.setOnClickListener {
            (activity as? MainActivity)?.openThemeSettings()
        }

        advancedSettingItem.setOnClickListener {
            (activity as? MainActivity)?.openAdvancedSettings()
        }

        // Show the current value: "Never delete" if active, otherwise the number
        historyLimitSettingValue.text = if (StatsManager.isNeverForget(requireContext())) {
            getString(R.string.history_never_forget)
        } else {
            StatsManager.getMaxSessions(requireContext()).toString()
        }

        historyLimitSettingItem.setOnClickListener {
            (activity as? MainActivity)?.openHistoryLimitSettings()
        }

        // Clear history: destructive action, always ask for confirmation.
        // Touches only the history (HistoryStore); calibration is not touched.
        // Sounds: a single switch enables or disables all the countdown
        // audio (beeps before recording and end-of-recording countdown).
        // The whole row is clickable: tapping it toggles the switch
        soundsSwitch.isChecked = SoundsManager.isEnabled(requireContext())
        soundsSwitch.setOnCheckedChangeListener { _, checked ->
            SoundsManager.setEnabled(requireContext(), checked)
        }
        soundsSettingItem.setOnClickListener {
            soundsSwitch.toggle()
        }

        clearHistorySettingItem.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.history_clear_confirm_title)
                .setMessage(R.string.history_clear_confirm_message)
                .setPositiveButton(R.string.history_clear_confirm_yes) { _, _ ->
                    HistoryStore.clearAll(requireContext())
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.history_cleared_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    /** Label of the saved language (endonyms for known languages). */
    private fun getLanguageLabel(language: String): String {
        return when (language) {
            LanguageManager.SYSTEM -> getString(R.string.lang_system)
            LanguageManager.ITALIAN -> "Italiano"
            LanguageManager.ENGLISH -> "English"
            else -> language
        }
    }

    /** Label of the saved theme (translated, see the values-<code>/strings.xml folders). */
    private fun getThemeLabel(theme: String): String {
        return when (theme) {
            ThemeManager.SYSTEM -> getString(R.string.theme_system)
            ThemeManager.DARK -> getString(R.string.theme_dark)
            ThemeManager.LIGHT -> getString(R.string.theme_light)
            else -> theme
        }
    }
}