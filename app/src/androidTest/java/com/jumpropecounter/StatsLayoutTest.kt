package com.jumpropecounter

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test: the statistics section layout must contain
 * the chart with the correct id. If the [JumpsChartView] constructor does
 * not pass attrs/defStyleAttr to the base constructor, the view is inflated
 * without an id and `findViewById` returns null (crash in StatsFragment).
 */
@RunWith(AndroidJUnit4::class)
class StatsLayoutTest {

    @Test
    fun chartViewIsPresentInStatsLayout() {
        // The layout uses theme attributes: we need a context with the app theme
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val context = ContextThemeWrapper(base, R.style.Theme_JumpRopeCounter)

        val view = LayoutInflater.from(context).inflate(R.layout.fragment_stats, null, false)

        // The statistics layout contains three charts (jumps, time, speed)
        for (chartId in intArrayOf(R.id.stats_chart_jumps, R.id.stats_chart_duration, R.id.stats_chart_speed)) {
            assertNotNull(
                "JumpsChartView not found in the statistics layout (id $chartId)",
                view.findViewById<View>(chartId)
            )
        }
    }
}