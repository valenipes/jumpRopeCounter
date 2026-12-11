package com.jumpropecounter

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.slider.Slider
import java.text.DecimalFormat

/**
 * "Manual calibration" page: contains the constants that regulate the
 * jump counting mechanism, modifiable with sliders.
 * Each parameter has a title, the current value and an explanation.
 *
 * The values are persisted in [AdvancedSettingsManager] and used by
 * [MainFragment] at recording start.
 */
class ManualCalibrationFragment : Fragment() {

    /** Definition of an adjustable parameter. */
    private class ParamDef(
        val key: String,
        val titleRes: Int,
        val descRes: Int,
        val isFloat: Boolean,
        val default: Float,
        val min: Float,
        val max: Float,
        val step: Float
    )

    private val params = listOf(
        ParamDef(
            key = AdvancedSettingsManager.KEY_MARGIN_DB,
            titleRes = R.string.adv_margin_db_title,
            descRes = R.string.adv_margin_db_desc,
            isFloat = true, default = 12.0f, min = 0.0f, max = 40.0f, step = 0.5f
        ),
        ParamDef(
            key = AdvancedSettingsManager.KEY_NOISE_PERCENTILE,
            titleRes = R.string.adv_noise_percentile_title,
            descRes = R.string.adv_noise_percentile_desc,
            isFloat = false, default = 8.0f, min = 1.0f, max = 50.0f, step = 1.0f
        ),
        ParamDef(
            key = AdvancedSettingsManager.KEY_NOISE_WINDOW_MS,
            titleRes = R.string.adv_noise_window_title,
            descRes = R.string.adv_noise_window_desc,
            isFloat = false, default = 2000.0f, min = 500.0f, max = 5000.0f, step = 100.0f
        ),
        ParamDef(
            key = AdvancedSettingsManager.KEY_MIN_GAP_MS,
            titleRes = R.string.adv_min_gap_title,
            descRes = R.string.adv_min_gap_desc,
            isFloat = false, default = 200.0f, min = 100.0f, max = 500.0f, step = 10.0f
        )
    )

    private val decimalFormat = DecimalFormat("#.#")

    private lateinit var container: LinearLayout

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_manual_calibration, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.settings_manual_calibration))

        container = view.findViewById(R.id.advanced_settings_container)

        // Builds one row for each adjustable parameter
        for (param in params) {
            container.addView(buildParamRow(param))
        }

        // Button to go back to the default values
        container.addView(buildResetButton())
    }

    /** Creates the UI row of a parameter: title + value, slider, description. */
    private fun buildParamRow(param: ParamDef): View {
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
            text = getString(param.titleRes)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appTextPrimary))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        val value = TextView(context).apply {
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
            addView(value)
        }

        val slider = Slider(context).apply {
            valueFrom = param.min
            valueTo = param.max
            stepSize = param.step
            // Initial value: the saved one, or the default
            val prefs = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
            val saved = if (param.isFloat) {
                prefs.getFloat(param.key, param.default)
            } else {
                prefs.getInt(param.key, param.default.toInt()).toFloat()
            }
            setValue(saved.coerceIn(param.min, param.max))
            addOnChangeListener { _, newValue, userInitiated ->
                if (userInitiated) {
                    value.text = formatValue(param, newValue)
                    if (param.isFloat) {
                        AdvancedSettingsManager.saveFloat(context, param.key, newValue)
                    } else {
                        AdvancedSettingsManager.saveInt(context, param.key, newValue.toInt())
                    }
                }
            }
        }

        val description = TextView(context).apply {
            text = getString(param.descRes)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appMutedText))
            textSize = 12f
        }

        card.addView(titleRow)
        card.addView(slider)
        card.addView(description)

        value.text = formatValue(param, slider.value)
        return card
    }

    /** Formats a parameter value (decimal only for float parameters). */
    private fun formatValue(param: ParamDef, raw: Float): String {
        return if (param.isFloat) decimalFormat.format(raw) else raw.toInt().toString()
    }

    /** "Restore defaults" button at the bottom of the page. */
    private fun buildResetButton(): View {
        val context = requireContext()
        val button = Button(context).apply {
            text = getString(R.string.adv_reset)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appAccent))
            val pad = resources.getDimensionPixelSize(R.dimen.adv_param_padding)
            val marginStart = resources.getDimensionPixelSize(R.dimen.adv_param_margin_start)
            val marginEnd = resources.getDimensionPixelSize(R.dimen.adv_param_margin_end)
            val margin = resources.getDimensionPixelSize(R.dimen.adv_param_margin)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = margin
                setMargins(marginStart, 0, marginEnd, 0)
            }
            setOnClickListener {
                AdvancedSettingsManager.reset(context)
                // Rebuilds the rows with the default values
                container.removeAllViews()
                for (param in params) {
                    container.addView(buildParamRow(param))
                }
                container.addView(buildResetButton())
            }
        }
        return button
    }
}