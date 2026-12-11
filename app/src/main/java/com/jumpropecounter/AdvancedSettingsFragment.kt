package com.jumpropecounter

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.slider.Slider

/**
 * "Advanced settings" page: contains the "Manual calibration" entry
 * (sliders of the counting parameters) and the offset slider,
 * the manual correction of the jump count.
 */
class AdvancedSettingsFragment : Fragment() {

    private lateinit var container: LinearLayout
    private lateinit var valueText: TextView

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_advanced_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.settings_advanced))

        view.findViewById<LinearLayout>(R.id.manual_calibration_item)
            .setOnClickListener { (activity as? MainActivity)?.openManualCalibration() }

        container = view.findViewById(R.id.advanced_settings_container)
        container.addView(buildOffsetRow())
    }

    /** Creates the UI row of the offset slider. */
    private fun buildOffsetRow(): View {
        val context = requireContext()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.getDimensionPixelSize(R.dimen.adv_param_padding)
            val margin = resources.getDimensionPixelSize(R.dimen.adv_param_margin)
            val marginStart = resources.getDimensionPixelSize(R.dimen.adv_param_margin_start)
            val marginEnd = resources.getDimensionPixelSize(R.dimen.adv_param_margin_end)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(marginStart, margin, marginEnd, 0)
            }
            val bg = context.getDrawable(R.drawable.history_item_bg)
            bg?.setTintList(android.content.res.ColorStateList.valueOf(
                ThemeManager.resolveThemeColor(context, R.attr.appItemBg)))
            setBackground(bg)
            elevation = 2f
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(context).apply {
            text = getString(R.string.adv_offset_title)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appTextPrimary))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        valueText = TextView(context).apply {
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appAccent))
            textSize = 14f
            gravity = Gravity.END
        }

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                title,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(valueText)
        }

        val slider = Slider(context).apply {
            valueFrom = -5f
            valueTo = 5f
            stepSize = 1f
            // Initial value: the saved one, or the default
            val saved = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                .getInt(AdvancedSettingsManager.KEY_OFFSET, AdvancedSettingsManager.DEFAULT_OFFSET)
            setValue(saved.toFloat().coerceIn(-5f, 5f))
            valueText.text = formatOffset(saved)
            addOnChangeListener { _, newValue, userInitiated ->
                if (userInitiated) {
                    valueText.text = formatOffset(newValue.toInt())
                    AdvancedSettingsManager.saveInt(context, AdvancedSettingsManager.KEY_OFFSET, newValue.toInt())
                }
            }
        }

        val description = TextView(context).apply {
            text = getString(R.string.adv_offset_desc)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appMutedText))
            textSize = 12f
        }

        card.addView(titleRow)
        card.addView(slider)
        card.addView(description)
        return card
    }

    /** Formats the offset with the explicit sign (e.g. "+2", "-1", "0"). */
    private fun formatOffset(value: Int): String {
        return if (value > 0) "+$value" else value.toString()
    }
}