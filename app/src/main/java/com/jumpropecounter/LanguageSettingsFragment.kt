package com.jumpropecounter

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment

/**
 * Dedicated page for language selection.
 * The list of the most spoken languages is generated dynamically and can
 * be filtered with the search bar at the top.
 */
class LanguageSettingsFragment : Fragment() {

    private lateinit var backButton: ImageButton
    private lateinit var langSystemOption: TextView
    private lateinit var searchInput: EditText
    private lateinit var optionsContainer: LinearLayout

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_language_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        backButton = view.findViewById(R.id.back_button)
        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.settings_language))
        langSystemOption = view.findViewById(R.id.lang_system_option)
        searchInput = view.findViewById(R.id.lang_search_input)
        optionsContainer = view.findViewById(R.id.language_options)

        backButton.setOnClickListener {
            (activity as? MainActivity)?.openSettings()
        }

        langSystemOption.setOnClickListener { setLanguage(LanguageManager.SYSTEM) }

        // The search filters the list in real time on the language name
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                buildLanguageList(s?.toString().orEmpty())
            }
        })

        buildLanguageList("")
    }

    /** Builds the list of languages filtered by the search query. */
    private fun buildLanguageList(query: String) {
        optionsContainer.removeAllViews()

        val filtrate = LanguageManager.spokenLanguages.filter { (_, nome) ->
            query.isBlank() || nome.contains(query.trim(), ignoreCase = true)
        }

        for ((tagLingua, nome) in filtrate) {
            val opzione = TextView(requireContext()).apply {
                text = nome
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                val sfondo = android.util.TypedValue()
                requireContext().theme.resolveAttribute(
                    android.R.attr.selectableItemBackground, sfondo, true
                )
                setBackgroundResource(sfondo.resourceId)
                isClickable = true
                isFocusable = true
                tag = tagLingua
                setOnClickListener { setLanguage(tagLingua) }
            }
            optionsContainer.addView(opzione)
        }

        // Message when the search finds no language
        if (filtrate.isEmpty()) {
            val nessunRisultato = TextView(requireContext()).apply {
                text = getString(R.string.lang_no_results)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            }
            optionsContainer.addView(nessunRisultato)
        }

        highlightCurrent()
    }

    /** Highlights the currently selected language. */
    private fun highlightCurrent() {
        val corrente = LanguageManager.getLanguage(requireContext())
        val coloreAttivo = ThemeManager.resolveThemeColor(requireContext(), R.attr.appAccent)
        val coloreInattivo = ThemeManager.resolveThemeColor(requireContext(), R.attr.appTextSecondary)

        val sistemaSelezionato = corrente == LanguageManager.SYSTEM
        langSystemOption.setTextColor(
            if (sistemaSelezionato) coloreAttivo else coloreInattivo
        )
        langSystemOption.setTypeface(null, if (sistemaSelezionato) Typeface.BOLD else Typeface.NORMAL)

        for (i in 0 until optionsContainer.childCount) {
            val tv = optionsContainer.getChildAt(i) as TextView
            val selezionata = tv.tag == corrente
            tv.setTextColor(
                if (selezionata) coloreAttivo else coloreInattivo
            )
            tv.setTypeface(null, if (selezionata) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun dp(px: Int): Int {
        return (px * resources.displayMetrics.density).toInt()
    }

    private fun setLanguage(language: String) {
        val activity = activity as? MainActivity ?: return
        LanguageManager.setLanguage(requireContext(), language, activity)
    }
}