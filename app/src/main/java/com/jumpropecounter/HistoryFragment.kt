package com.jumpropecounter

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment

class HistoryFragment : Fragment() {

    private lateinit var historySummary: TextView
    private lateinit var historyScroll: ScrollView
    private lateinit var historyList: LinearLayout

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_history, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        historySummary = view.findViewById(R.id.history_summary)
        historyScroll = view.findViewById(R.id.history_scroll)
        historyList = view.findViewById(R.id.history_list)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.history_title))

        refreshHistory()
    }

    private fun refreshHistory() {
        historyList.removeAllViews()

        val sessions = HistoryStore.loadSessions(requireContext())

        val totalJumps = sessions.sumOf { it.jumps }
        historySummary.text = getString(R.string.history_summary, sessions.size, totalJumps)

        if (sessions.isEmpty()) {
            val emptyView = TextView(requireContext()).apply {
                text = getString(R.string.history_empty)
                setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, 48, 0, 48)
            }
            historyList.addView(emptyView)
            return
        }

        // I measure the width of the widest text among all entries (duration + speed):
        // so the right column has the same width in every row and the values
        // align between entries (in every language, without a hard-coded fixed width)
        val paint = android.text.TextPaint().apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        var maxRightWidthPx = 0
        for (session in sessions) {
            val duration = getString(R.string.history_duration, session.formattedDuration)
            val speed = getString(R.string.history_speed, session.jumpsPerMinute.toInt())
            val w = paint.measureText(duration).coerceAtLeast(paint.measureText(speed))
            maxRightWidthPx = w.toInt().coerceAtLeast(maxRightWidthPx)
        }
        val density = resources.displayMetrics.density
        val minRightWidthPx = (110 * density).toInt()
        val rightColumnWidthPx = (maxRightWidthPx.coerceAtLeast(minRightWidthPx) + 8 * density).toInt()

        for (session in sessions) {
            historyList.addView(createHistoryItemView(session, rightColumnWidthPx))
        }
    }

    private fun createHistoryItemView(session: SessionRecord, rightColumnWidthPx: Int): View {
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            // The columns have a first text line of different size (18sp vs 14sp):
            // I center them vertically so the right block aligns with the left one
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 12, 16, 12)
            val itemBg = requireContext().getDrawable(R.drawable.history_item_bg)
            itemBg?.setTintList(android.content.res.ColorStateList.valueOf(
                ThemeManager.resolveThemeColor(requireContext(), R.attr.appItemBg)
            ))
            setBackground(itemBg)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 8, 0, 0)
            layoutParams = params
        }

        // Left column: jumps + date
        val leftColumn = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val jumpsText = TextView(requireContext()).apply {
            text = getString(R.string.history_jumps, session.jumps)
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appTextPrimary))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }

        val dateText = TextView(requireContext()).apply {
            text = session.formattedDate
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText))
            textSize = 12f
        }

        leftColumn.addView(jumpsText)
        leftColumn.addView(dateText)

        // Right column: duration + speed. Fixed width (computed on the widest text
        // of all entries) and content right-aligned: the block always stays
        // at the same horizontal position in every row
        val rightColumn = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                rightColumnWidthPx,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Both values have the same size: if the first line of each entry
        // had a different size, the two right values would not align between entries
        val durationText = TextView(requireContext()).apply {
            text = getString(R.string.history_duration, session.formattedDuration)
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appAccent))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        }

        val speedText = TextView(requireContext()).apply {
            text = getString(R.string.history_speed, session.jumpsPerMinute.toInt())
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appSuccess))
            textSize = 14f
        }

        rightColumn.addView(durationText)
        rightColumn.addView(speedText)

        container.addView(leftColumn)
        container.addView(rightColumn)

        return container
    }
}