package com.jumpropecounter

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * "Sessions to remember" page: sets how many sessions to keep in the
 * statistics (the oldest are discarded). The number is entered
 * manually (any value, minimum [StatsManager.MIN_MAX_SESSIONS], default
 * 100) or "Never delete" is enabled to keep them all; in that case the
 * manual selection of the number is disabled.
 */
class HistoryLimitFragment : Fragment() {

    private lateinit var neverForgetSwitch: SwitchMaterial
    private lateinit var limitCard: LinearLayout
    private lateinit var limitInput: EditText

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_history_limit, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.settings_history_limit))

        neverForgetSwitch = view.findViewById(R.id.never_forget_switch)
        limitCard = view.findViewById(R.id.history_limit_card)
        limitInput = view.findViewById(R.id.history_limit_input)

        val savedLimit = StatsManager.getMaxSessions(requireContext())
        limitInput.setText(savedLimit.toString())
        limitInput.requestFocus()

        // Initial state: if "never delete" is active, the number is dimmed
        val neverForget = StatsManager.isNeverForget(requireContext())
        neverForgetSwitch.isChecked = neverForget
        setLimitEnabled(!neverForget)

        neverForgetSwitch.setOnCheckedChangeListener { _, checked ->
            StatsManager.setNeverForget(requireContext(), checked)
            setLimitEnabled(!checked)
        }

        limitInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val value = s?.toString()?.toIntOrNull() ?: return
                StatsManager.setMaxSessions(requireContext(), value)
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    /** Enables/disables the number field based on "Never delete":
     *  when active, the whole card turns gray. */
    private fun setLimitEnabled(enabled: Boolean) {
        limitCard.isEnabled = enabled
        limitInput.isEnabled = enabled
        limitInput.isClickable = enabled
        limitInput.isFocusable = enabled

        // Disabled (gray) coloring via tint on the background drawable
        val context = requireContext()
        val bg = context.getDrawable(R.drawable.history_item_bg)
        if (bg != null) {
            val baseColor = ThemeManager.resolveThemeColor(context, R.attr.appItemBg)
            val gray = if (enabled) {
                baseColor
            } else {
                // Blend with gray to make the effect visible
                val r = ((baseColor and 0xFF) * 0.55).toInt()
                val g = (((baseColor shr 8) and 0xFF) * 0.55).toInt()
                val b = (((baseColor shr 16) and 0xFF) * 0.55).toInt()
                0xFF shl 24 or (r shl 16) or (g shl 8) or b
            }
            bg.setTintList(android.content.res.ColorStateList.valueOf(gray))
        }

        // The text is also dimmed when disabled
        val textColor = if (enabled) {
            ThemeManager.resolveThemeColor(context, R.attr.appTextPrimary)
        } else {
            ThemeManager.resolveThemeColor(context, R.attr.appMutedText)
        }
        limitCard.findViewById<android.widget.TextView>(R.id.history_limit_title)?.setTextColor(textColor)
        limitInput.setTextColor(textColor)
    }
}