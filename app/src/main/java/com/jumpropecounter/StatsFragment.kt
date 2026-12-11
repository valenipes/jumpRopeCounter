package com.jumpropecounter

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment

/**
 * "Statistics" section: shows three charts of the trend over time
 * (one bar per session, from the oldest to the most recent):
 * - number of jumps performed;
 * - jump time;
 * - speed (jumps/minute).
 * In each chart the bar with the maximum value is highlighted in
 * another color. Below each chart there are two panels: the record and the
 * total (for speed the "total" panel shows the average).
 */
class StatsFragment : Fragment() {

    private lateinit var statsSummary: TextView
    private lateinit var statsEmpty: TextView
    private lateinit var jumpsCard: View
    private lateinit var durationCard: View
    private lateinit var speedCard: View
    private lateinit var chartJumps: JumpsChartView
    private lateinit var chartDuration: JumpsChartView
    private lateinit var chartSpeed: JumpsChartView
    private lateinit var recordJumpsValue: TextView
    private lateinit var totalJumpsValue: TextView
    private lateinit var recordDurationValue: TextView
    private lateinit var totalDurationValue: TextView
    private lateinit var recordSpeedValue: TextView
    private lateinit var totalSpeedValue: TextView

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_stats, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        statsSummary = view.findViewById(R.id.stats_summary)
        statsEmpty = view.findViewById(R.id.stats_empty)
        jumpsCard = view.findViewById(R.id.stats_chart_jumps_card)
        durationCard = view.findViewById(R.id.stats_chart_duration_card)
        speedCard = view.findViewById(R.id.stats_chart_speed_card)
        chartJumps = view.findViewById(R.id.stats_chart_jumps)
        chartDuration = view.findViewById(R.id.stats_chart_duration)
        chartSpeed = view.findViewById(R.id.stats_chart_speed)
        recordJumpsValue = view.findViewById(R.id.stats_record_jumps_value)
        totalJumpsValue = view.findViewById(R.id.stats_total_jumps_value)
        recordDurationValue = view.findViewById(R.id.stats_record_duration_value)
        totalDurationValue = view.findViewById(R.id.stats_total_duration_value)
        recordSpeedValue = view.findViewById(R.id.stats_record_speed_value)
        totalSpeedValue = view.findViewById(R.id.stats_total_speed_value)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.stats_title))

        refreshStats()
    }

    private fun refreshStats() {
        // Sessions are loaded from the most recent to the oldest:
        // for the charts I reverse them in chronological order
        val sessions = HistoryStore.loadSessions(requireContext()).reversed()

        val totalJumps = sessions.sumOf { it.jumps }
        statsSummary.text = getString(R.string.history_summary, sessions.size, totalJumps)

        if (sessions.isEmpty()) {
            // No sessions: hide the charts, show the text
            jumpsCard.visibility = View.GONE
            durationCard.visibility = View.GONE
            speedCard.visibility = View.GONE
            statsEmpty.visibility = View.VISIBLE
            return
        }

        jumpsCard.visibility = View.VISIBLE
        durationCard.visibility = View.VISIBLE
        speedCard.visibility = View.VISIBLE
        statsEmpty.visibility = View.GONE

        // Chart colors, resolved from the current theme (including dynamic overlay)
        val barColor = ThemeManager.resolveThemeColor(requireContext(), R.attr.appAccent)
        val recordColor = ThemeManager.resolveThemeColor(requireContext(), R.attr.appSuccess)
        val gridColor = ThemeManager.resolveThemeColor(requireContext(), R.attr.appCardStroke)
        for (chart in listOf(chartJumps, chartDuration, chartSpeed)) {
            chart.setColors(bar = barColor, record = recordColor, grid = gridColor)
        }

        // Chart 1: number of jumps per session (the record is highlighted)
        chartJumps.setData(sessions.map { it.jumps.toDouble() })
        recordJumpsValue.text = sessions.maxOf { it.jumps }.toString()
        totalJumpsValue.text = totalJumps.toString()

        // Chart 2: jump time per session (in seconds)
        chartDuration.setData(sessions.map { it.durationMs / 1000.0 })
        val longest = sessions.maxBy { it.durationMs }
        recordDurationValue.text = formatDuration(longest.durationMs)
        totalDurationValue.text = formatDuration(sessions.sumOf { it.durationMs })

        // Chart 3: speed (jumps/minute); the tallest bar is the record
        chartSpeed.setData(sessions.map { it.jumpsPerMinute })
        val recordSpeed = sessions.maxOf { it.jumpsPerMinute }
        recordSpeedValue.text = getString(R.string.stats_speed_value, recordSpeed.toInt())

        // Speed "total" panel: average over all sessions
        val totalDurationMs = sessions.sumOf { it.durationMs }
        val avgSpeed = if (totalDurationMs > 0) totalJumps * 60000.0 / totalDurationMs else 0.0
        totalSpeedValue.text = getString(R.string.stats_speed_value, avgSpeed.toInt())
    }

    /** Formats a duration in milliseconds as mm:ss (minutes beyond 60). */
    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%02d:%02d", minutes, seconds)
    }
}