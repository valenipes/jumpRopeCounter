package com.jumpropecounter

import android.content.Context

/**
 * Management of the advanced jump counting settings.
 *
 * Exposes the constants that regulate the detection algorithm (the same as
 * [AudioAnalyzer]) and persists them in SharedPreferences. If a value has
 * never been set by the user, the default is used (consistent with the
 * Python version in test/jump_counter.py).
 */
object AdvancedSettingsManager {

    private const val PREFS_NAME = "settings"

    // SharedPreferences keys (public: also used by ManualCalibrationFragment)
    const val KEY_MARGIN_DB = "adv_margin_db"
    const val KEY_NOISE_PERCENTILE = "adv_noise_percentile"
    const val KEY_NOISE_WINDOW_MS = "adv_noise_window_ms"
    const val KEY_MIN_GAP_MS = "adv_min_gap_ms"
    const val KEY_OFFSET = "adv_offset"
    /** Refractory period factor (refractory = factor × period
     *  estimated by autocorrelation). Saved by the automatic
     *  calibration; not exposed in manual calibration. */
    const val KEY_PERIOD_FACTOR = "adv_period_factor"

    /** Default values (consistent with the Python version). */
    const val DEFAULT_MARGIN_DB = 12.0
    const val DEFAULT_NOISE_PERCENTILE = 8
    const val DEFAULT_NOISE_WINDOW_MS = 2000
    const val DEFAULT_MIN_GAP_MS = 200
    const val DEFAULT_OFFSET = 0
    const val DEFAULT_PERIOD_FACTOR = 0.60

    /** Representation of all detection parameters. */
    data class DetectionParams(
        val marginDb: Double,
        val noisePercentile: Int,
        val noiseWindowMs: Int,
        val minGapMs: Int,
        val offset: Int,
        /** Refractory period factor (experimented by the automatic
         *  calibration and applied to normal counting). */
        val periodFactor: Double
    )

    /** Returns the saved parameters, or the default values. */
    fun getParams(context: Context): DetectionParams {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return DetectionParams(
            marginDb = prefs.getFloat(KEY_MARGIN_DB, DEFAULT_MARGIN_DB.toFloat()).toDouble(),
            noisePercentile = prefs.getInt(KEY_NOISE_PERCENTILE, DEFAULT_NOISE_PERCENTILE),
            noiseWindowMs = prefs.getInt(KEY_NOISE_WINDOW_MS, DEFAULT_NOISE_WINDOW_MS),
            minGapMs = prefs.getInt(KEY_MIN_GAP_MS, DEFAULT_MIN_GAP_MS),
            offset = prefs.getInt(KEY_OFFSET, DEFAULT_OFFSET),
            periodFactor = prefs.getFloat(KEY_PERIOD_FACTOR, DEFAULT_PERIOD_FACTOR.toFloat()).toDouble()
        )
    }

    /** Applies the saved parameters to an [AudioAnalyzer] (overrides its defaults). */
    fun applyTo(context: Context, analyzer: AudioAnalyzer) {
        val p = getParams(context)
        analyzer.marginDb = p.marginDb
        analyzer.noisePercentile = p.noisePercentile.toDouble()
        analyzer.noiseWindowMs = p.noiseWindowMs
        analyzer.minGapMs = p.minGapMs
        analyzer.periodFactor = p.periodFactor
    }

    /** Returns the saved manual offset (default 0). */
    fun getOffset(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_OFFSET, DEFAULT_OFFSET)
    }

    /** Saves an integer parameter. */
    fun saveInt(context: Context, key: String, value: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(key, value).apply()
    }

    /** Saves a decimal parameter. */
    fun saveFloat(context: Context, key: String, value: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putFloat(key, value).apply()
    }

    /** Resets the advanced settings: back to the default values. */
    fun reset(context: Context) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        editor.remove(KEY_MARGIN_DB)
            .remove(KEY_NOISE_PERCENTILE)
            .remove(KEY_NOISE_WINDOW_MS)
            .remove(KEY_MIN_GAP_MS)
            .remove(KEY_OFFSET)
            .remove(KEY_PERIOD_FACTOR)
        // Also removes the keys of the old parameters (previous algorithm)
        editor.remove("adv_merge_gap_ms")
            .remove("adv_min_peak_duration_ms")
            .remove("adv_max_peak_duration_ms")
            .remove("adv_floor_update_ms")
            .remove("adv_calib_percentile")
            .remove("adv_calib_margin_db")
            .remove("adv_min_jump_period_ms")
            .remove("adv_default_period_ms")
            .remove("adv_period_history_size")
            .apply()
    }
}