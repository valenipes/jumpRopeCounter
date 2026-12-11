package com.jumpropecounter

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.fragment.app.Fragment

/**
 * Dedicated page for theme selection.
 * Options are: system default (follows the phone's palette),
 * dark theme and light (white) theme.
 */
class ThemeSettingsFragment : Fragment() {

    private lateinit var backButton: ImageButton
    private lateinit var systemOption: TextView
    private lateinit var darkOption: TextView
    private lateinit var lightOption: TextView

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_theme_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        backButton = view.findViewById(R.id.back_button)
        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.settings_theme))

        systemOption = view.findViewById(R.id.theme_system_option)
        darkOption = view.findViewById(R.id.theme_dark_option)
        lightOption = view.findViewById(R.id.theme_light_option)

        backButton.setOnClickListener {
            (activity as? MainActivity)?.openSettings()
        }

        systemOption.setOnClickListener { setTheme(ThemeManager.SYSTEM) }
        darkOption.setOnClickListener { setTheme(ThemeManager.DARK) }
        lightOption.setOnClickListener { setTheme(ThemeManager.LIGHT) }

        highlightCurrent()
    }

    /** Highlights the currently selected theme. */
    private fun highlightCurrent() {
        val corrente = ThemeManager.getTheme(requireContext())
        val coloreAttivo = ThemeManager.resolveThemeColor(requireContext(), R.attr.appAccent)
        val coloreInattivo = ThemeManager.resolveThemeColor(requireContext(), R.attr.appTextSecondary)

        for ((opzione, tema) in listOf(systemOption to ThemeManager.SYSTEM,
                                        darkOption to ThemeManager.DARK,
                                        lightOption to ThemeManager.LIGHT)) {
            val selezionato = corrente == tema
            opzione.setTextColor(if (selezionato) coloreAttivo else coloreInattivo)
            opzione.setTypeface(null, if (selezionato) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun setTheme(theme: String) {
        val activity = activity as? MainActivity ?: return
        ThemeManager.setTheme(requireContext(), theme, activity)
    }
}