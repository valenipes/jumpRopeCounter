package com.jumpropecounter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Bar chart of the trend over time: each bar represents
 * a session (in chronological order, from the oldest to the most recent)
 * and its height is a numeric value of the session (jumps, time,
 * speed…); the data type is free, the fragment decides.
 *
 * Colors are resolved from the theme and set by the fragment via
 * [setColors], so the chart also follows the phone's dynamic palette.
 * The bar with the maximum value (the record) is highlighted.
 *
 * WARNING: the constructor attributes must ALWAYS be passed to the
 * base constructor (`View(context, attrs, defStyleAttr)`). If `View(context)`
 * is used, the layout's `android:id` attribute is never read,
 * the view is inflated without an id and `findViewById` returns null.
 */
class JumpsChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** Value per session, in chronological order. */
    private var values: List<Double> = emptyList()

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }

    private var barColor: Int = 0
    private var recordColor: Int = 0
    private var gridColor: Int = 0

    /** Sets the chart colors (from the theme, resolved by the fragment). */
    fun setColors(bar: Int, record: Int, grid: Int) {
        barColor = bar
        recordColor = record
        gridColor = grid
        invalidate()
    }

    /** Updates the chart data and redraws. */
    fun setData(data: List<Double>) {
        values = data
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return

        val w = width.toFloat()
        val h = height.toFloat()
        val pad = dp(6f)
        val chartLeft = pad
        val chartRight = w - pad
        val chartTop = pad
        val chartBottom = h - pad
        val chartHeight = chartBottom - chartTop

        val n = values.size
        val slot = (chartRight - chartLeft) / n
        val barWidth = (slot * 0.55f).coerceAtLeast(dp(3f))

        val maxValue = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val recordIndex = values.indexOf(maxValue)

        // Horizontal guidelines (light grid)
        gridPaint.color = gridColor
        for (i in 0..3) {
            val y = chartTop + chartHeight * i / 3f
            canvas.drawLine(chartLeft, y, chartRight, y, gridPaint)
        }

        // Bars: the record one is highlighted in another color
        for (i in 0 until n) {
            val count = values[i]
            val barHeight = chartHeight * (count / maxValue).toFloat()
            val barTop = chartBottom - barHeight
            val x = chartLeft + slot * i + (slot - barWidth) / 2f

            barPaint.color = if (i == recordIndex) recordColor else barColor
            val radius = dp(3f)
            canvas.drawRoundRect(
                RectF(x, barTop, x + barWidth, chartBottom),
                radius, radius, barPaint
            )
        }
    }

    private fun dp(value: Float): Float =
        (value * resources.displayMetrics.density)
}