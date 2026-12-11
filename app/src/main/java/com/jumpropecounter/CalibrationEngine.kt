package com.jumpropecounter

/**
 * Engine for automatic calibration of the counting parameters.
 *
 * The user records three test audios with known expected results:
 *
 * 1. 10 pure jumps (without speaking)          -> expected 10
 * 2. 10 jumps counting the numbers aloud       -> expected 10 (more noise)
 * 3. 10 jumps + 5 s of silence                 -> expected 10
 *
 * The calibration happens in TWO separate steps:
 *
 * - **STEP 1 — initial estimate on the first clean audio**: on the first audio
 *   (10 jumps with silence, where the peaks are clearly visible) the peak
 *   characteristics of the jumps are measured directly from the envelope and
 *   from there the parameters that depend on the signal shape are derived
 *   (then RE-OPTIMIZED in step 2):
 *
 *   1. **Peak height** (how far the peaks stand above the noise)
 *      -> initial detection margin (`marginDb`).
 *   2. **Distance between peaks** (median spacing between consecutive jumps)
 *      -> refractory period: the period factor (`periodFactor`,
 *      refractory = factor × period) is chosen among the candidates so that
 *      the refractory stays between the peak width and the distance between
 *      jumps; if autocorrelation cannot detect the period, the backup
 *      `minGapMs` is chosen with the same criterion.
 *   3. **Peak width** -> upper bound of the refractory (the
 *      refractory must never exceed the width of the widest peak,
 *      otherwise two halves of the same peak would be counted twice).
 *
 * - **STEP 2 — refine on ALL THREE audios**: margin, refractory
 *   (period factor) and backup refractory (`minGapMs`) are
 *   RE-OPTIMIZED on all three tests with the real count, starting
 *   from the step 1 values as the "center" of the grid (ties prefer the value
 *   closest to the one measured on the first audio). The margin
 *   can therefore go down (to recover weaker jumps), the refractory
 *   can grow longer (to cover wide peaks) and the refractory period
 *   is re-verified on the first clean audio. The percentile, the noise
 *   window and the offset are experimented on all three tests (the
 *   noise changes between tests: voice, silence, jumps).
 *
 * NOTE: step 1 is only a starting estimate; step 2 always has the last
 * word on the real count (values derived from the clean audio are never
 * "forced in place"), so a margin too high or a refractory
 * too short gets corrected instead of worsening the count.
 * - **Offset**: global micro-correction computed in step 2, limited to
 *   -2..+2 and applied ONLY when it is a coherent correction (all tests
 *   err in the same direction, by 1-2 jumps). See [chooseOffset].
 *
 * The step 2 combinations are classified by robustness: first the
 * **maximum deviation** among tests (a combination that guesses all 3 tests
 * always beats one that gets even one wrong), then the total deviation; only
 * on absolute ties are values close to the defaults preferred (more "natural"
 * for the user). The result is persisted in [AdvancedSettingsManager].
 */
object CalibrationEngine {

    /** Outcome of the analysis of a clip with the chosen parameters. */
    data class ClipResult(
        val jumps: Int,
        val periodMs: Double?
    )

    /** Parameters selected by the calibration (including the offset). */
    data class Outcome(
        val perTest: List<ClipResult>,
        val expected: List<Int>,
        val marginDb: Double,
        val noisePercentile: Int,
        val noiseWindowMs: Int,
        val minGapMs: Int,
        /** Computed manual offset: it is saved with the other parameters
         *  and also applied to normal counting. */
        val offset: Int,
        /** Refractory period factor (refractory = factor × period
         *  measured on the first audio). */
        val periodFactor: Double,
        /** Effective refractory (ms) used for counting: if
         *  autocorrelation detected the period it is the refractory period
         *  (factor × period), otherwise [minGapMs]. Needed to
         *  show the real refractory period in the summary. */
        val refractoryMs: Double,
        val perfect: Boolean
    )

    /** Search grid of step 2: percentile × window (ms). */
    private val PERCENTILE_GRID = intArrayOf(2, 4, 6, 8, 10, 12, 16)
    private val WINDOW_GRID = intArrayOf(500, 1000, 2000, 3000)

    /** Margin grid experimented in step 2: values lower than
     *  5 dB serve to recover weaker jumps when the margin
     *  derived from the peak height is too high (the lower peaks
     *  must stay above the threshold). */
    private val MARGIN_GRID = doubleArrayOf(
        3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0, 11.0, 12.0,
        13.0, 14.0, 15.0, 16.0, 17.0, 18.0, 19.0, 20.0, 21.0
    )

    /** Candidates for the refractory period when autocorrelation does not
     *  detect the period. */
    private val MIN_GAP_CANDIDATES = intArrayOf(100, 150, 200, 250, 300)

    /** Candidates for the refractory period factor (refractory =
     *  factor × period): it is always experimented with, so the refractory
     *  adapts to the user's jump rhythm (slow → high factor, fast →
     *  low factor), with the constraint of staying between the peak width and
     *  the distance between jumps measured on the first audio. */
    private val PERIOD_FACTOR_CANDIDATES = doubleArrayOf(0.45, 0.55, 0.60, 0.65, 0.75)

    /** Upper bound of the refractory (ms): it must never exceed the
     *  peak width (see [refractoryScore]). */
    private const val MAX_REFRACTORY_MS = 350.0

    /** Lower bound of the refractory (ms). */
    private const val MIN_REFRACTORY_MS = 120.0

    /** Candidates for the manual offset: -2..+2. The offset is a
     *  global correction for FIXED errors of 1-2 jumps; if the errors are
     *  "scattered" (mixed or large) no offset is applied (see [chooseOffset]). */
    private val OFFSET_CANDIDATES = intArrayOf(-2, -1, 0, 1, 2)

    /** Low margin (dB) used ONLY for the peak MEASURING phase on
     *  the first audio: with a minimum margin all peaks are identified
     *  (even the weakest ones), from which the working margin is then derived. */
    private const val MEASURE_MARGIN_DB = 5.0

    /** At least N measured peaks are needed to consider the
     *  spacing (distance between jumps) and the peak height reliable. */
    private const val MIN_PEAKS_FOR_STATS = 4

    /** Score of a combination: (maximum deviation, total deviation,
     *  tie-break towards the defaults). Ordered lexicographically. */
    private data class ComboScore(
        val maxDeviation: Int,
        val sumDeviation: Int,
        val tieBreak: Double
    ) : Comparable<ComboScore> {
        override fun compareTo(other: ComboScore): Int {
            if (maxDeviation != other.maxDeviation) return Integer.signum(maxDeviation - other.maxDeviation)
            if (sumDeviation != other.sumDeviation) return Integer.signum(sumDeviation - other.sumDeviation)
            return tieBreak.compareTo(other.tieBreak)
        }
    }

    /** Reference values (used as tie-break on equal deviation). */
    private const val DEFAULT_MARGIN = 12.0
    private const val DEFAULT_PERCENTILE = 8
    private const val DEFAULT_WINDOW = 2000
    private const val DEFAULT_MIN_GAP = 200

    /**
     * Calibrates the parameters on the recorded clips.
     *
     * @param clips  pairs (PCM samples, duration ms) of each test clip
     * @param expected expected number of jumps for each clip (e.g. 10, 10, 10)
     */
    fun calibrate(
        clips: List<Pair<ShortArray, Long>>,
        expected: List<Int>
    ): Outcome {
        require(clips.size == expected.size)

        val analyzer = AudioAnalyzer()
        val envs = clips.map { (pcm, _) -> analyzer.preprocess(pcm) }

        // -------------------------------------------------------------------------
        // STEP 1: margin, refractory and period from the FIRST clean audio
        // -------------------------------------------------------------------------
        // Floor and period (autocorrelation) computed with the default
        // parameters: they serve only for the measuring phase.
        val floor0 = analyzer.computeNoiseFloor(envs[0])
        val period0 = analyzer.estimatePeriodMs(envs[0], floor0)

        // Peak measuring on the first audio (low margin, no refractory:
        // ALL peaks want to be seen, even the weakest or the widest ones).
        val peaks = measurePeaks(envs[0], floor0, MEASURE_MARGIN_DB)
        val heightDb = peaks.map { it.heightDb }
        val widthMs: Double? = if (peaks.isNotEmpty()) peaks.maxOf { it.widthMs } else null
        val spacingMs: Double? = if (peaks.size >= MIN_PEAKS_FOR_STATS) {
            val times = peaks.map { it.timeMs }
            val gaps = (1 until times.size).map { times[it] - times[it - 1] }
            median(gaps)
        } else null

        // 1) HEIGHT of the peaks -> margin: the margin is placed below
        //    the typical peak height (25th percentile × 0.8, rounded
        //    to the grid), so all jumps stay above the threshold.
        val marginDb: Double = if (heightDb.size >= MIN_PEAKS_FOR_STATS) {
            val target = 0.8 * percentile(heightDb, 0.25)
            snapToGrid(target, MARGIN_GRID_FALLBACK)
        } else DEFAULT_MARGIN

        // 2) DISTANCE between peaks -> reference period for the
        //    refractory: the measured median spacing is more direct
        //    than autocorrelation; autocorrelation remains the backup.
        val periodTarget = spacingMs ?: period0

        var step1PeriodFactor = advancedPeriodFactor()
        var step1MinGap = advancedMinGap()

        if (period0 != null) {
            // Period detected: the refractory is factor × period. Among the
            // candidates the one that aligns with the distance
            // between jumps is preferred, without exceeding the peak width.
            var bestScore = ComboScore(Int.MAX_VALUE, Int.MAX_VALUE, Double.MAX_VALUE)
            var bestFactor = advancedPeriodFactor()
            for (f in PERIOD_FACTOR_CANDIDATES) {
                val refr = (f * period0).coerceIn(MIN_REFRACTORY_MS, MAX_REFRACTORY_MS)
                val events = detectEvents(envs[0], floor0, marginDb, refr)
                val score = refractoryScore(events, periodTarget, refr, widthMs, spacingMs)
                if (score < bestScore) {
                    bestScore = score
                    bestFactor = f
                }
            }
            step1PeriodFactor = bestFactor
            analyzer.periodFactor = bestFactor
        } else {
            // Period not detected: the refractory is the min_gap chosen among the
            // candidates with the same criteria (NOTE: do not read analyzer.minGapMs,
            // which gets overwritten by the search loop).
            var bestScore = ComboScore(Int.MAX_VALUE, Int.MAX_VALUE, Double.MAX_VALUE)
            var bestGap = advancedMinGap()
            for (g in MIN_GAP_CANDIDATES) {
                val events = detectEvents(envs[0], floor0, marginDb, g.toDouble())
                val score = refractoryScore(events, periodTarget ?: g.toDouble(), g.toDouble(), widthMs, spacingMs)
                // On ties prefer the min_gap closest to the default.
                val tie = score.tieBreak + Math.abs(g - DEFAULT_MIN_GAP) / 100.0
                if (ComboScore(score.maxDeviation, score.sumDeviation, tie) < bestScore) {
                    bestScore = ComboScore(score.maxDeviation, score.sumDeviation, tie)
                    bestGap = g
                }
            }
            step1MinGap = bestGap
            analyzer.minGapMs = bestGap
        }

        // -------------------------------------------------------------------------
        // STEP 2: refine on ALL THREE audios
        // -------------------------------------------------------------------------
        // Margin, refractory (period factor) and backup min_gap
        // are RE-OPTIMIZED with the real count on all three
        // tests, starting from the step 1 values as the "center" of the grid:
        // on ties the value closest to the one measured on the first audio
        // is preferred. The refractory can thus grow longer if it does not
        // separate the peaks well (e.g. the step 1 value is at the lower
        // clamp of 120 ms and does not cover the peak width) and the margin
        // can go down if weaker jumps are lost.
        var bestMargin = marginDb
        var bestPeriodFactor = step1PeriodFactor
        var bestMinGap = step1MinGap
        var bestPercentile = DEFAULT_PERCENTILE
        var bestWindow = DEFAULT_WINDOW
        var bestOffset = 0
        var bestComboScore = ComboScore(Int.MAX_VALUE, Int.MAX_VALUE, Double.MAX_VALUE)
        var bestResults: List<ClipResult>? = null

        for (m in MARGIN_GRID) {
            for (p in PERCENTILE_GRID) {
                for (w in WINDOW_GRID) {
                    analyzer.noisePercentile = p.toDouble()
                    analyzer.noiseWindowMs = w

                    // Floor and period for each clip (the floor changes with
                    // percentile/window, and the period depends on the floor).
                    val comboFloors = envs.map { analyzer.computeNoiseFloor(it) }
                    val comboPeriods = envs.indices.map { i ->
                        analyzer.estimatePeriodMs(envs[i], comboFloors[i])
                    }
                    val comboAnyPeriodMissing = comboPeriods.any { it == null }

                    for (f in PERIOD_FACTOR_CANDIDATES) {
                        for (g in MIN_GAP_CANDIDATES) {
                            analyzer.periodFactor = f
                            analyzer.minGapMs = g

                            val results = ArrayList<ClipResult>(envs.size)
                            for (i in envs.indices) {
                                val refr = if (comboAnyPeriodMissing) {
                                    g.toDouble()
                                } else {
                                    analyzer.refractoryMs(comboPeriods[i])
                                }
                                val jumps = analyzer.countJumps(envs[i], comboFloors[i], m, refr)
                                results.add(ClipResult(jumps, comboPeriods[i]))
                            }

                            // Offset: global micro-correction (see [chooseOffset]).
                            val bestOffsetForCombo = chooseOffset(results, expected)
                            val base = comboScore(results, expected, bestOffsetForCombo)

                            // Tie-break: on equal maximum and total deviation
                            // the "center" value (measured on the
                            // first audio) and values close to the defaults are preferred.
                            val centerDev = if (comboAnyPeriodMissing) {
                                Math.abs(g - step1MinGap).toDouble()
                            } else {
                                Math.abs(f - step1PeriodFactor)
                            }
                            val tieBreak =
                                    centerDev * 10.0 +
                                    Math.abs(m - marginDb) * 100.0 +
                                    Math.abs(p - DEFAULT_PERCENTILE).toDouble() +
                                    Math.abs(w - DEFAULT_WINDOW) / 1000.0

                            val comboScore = ComboScore(base.maxDeviation, base.sumDeviation, tieBreak)
                            if (comboScore < bestComboScore) {
                                bestComboScore = comboScore
                                bestMargin = m
                                bestPeriodFactor = f
                                bestMinGap = g
                                bestPercentile = p
                                bestWindow = w
                                bestOffset = bestOffsetForCombo
                                bestResults = results
                            }
                        }
                    }
                }
            }
        }

        val results = bestResults ?: error("No valid combination")
        // The shown results are the ones corrected by the offset
        val corrected = results.map { ClipResult(it.jumps + bestOffset, it.periodMs) }
        // The effective refractory is recomputed with the final parameters
        // (the reference period is the one of the first audio).
        val refractoryFinal = if (period0 == null) {
            bestMinGap.toDouble()
        } else {
            analyzer.periodFactor = bestPeriodFactor
            analyzer.refractoryMs(period0)
        }

        return Outcome(
            perTest = corrected,
            expected = expected,
            marginDb = bestMargin,
            noisePercentile = bestPercentile,
            noiseWindowMs = bestWindow,
            minGapMs = bestMinGap,
            offset = bestOffset,
            periodFactor = bestPeriodFactor,
            refractoryMs = refractoryFinal,
            perfect = corrected.indices.all { corrected[it].jumps == expected[it] }
        )
    }

    /** Margin grid used only to round the margin measured
     *  on the first audio (initial estimate of step 1). */
    private val MARGIN_GRID_FALLBACK: DoubleArray =
        MARGIN_GRID.filter { it >= 5.0 }.toDoubleArray()

    /** Saved refractory period factor (or the default). */
    private fun advancedPeriodFactor(): Double {
        return AudioAnalyzer().periodFactor
    }

    /** Saved min_gap (or the default). */
    private fun advancedMinGap(): Int {
        return AudioAnalyzer().minGapMs
    }

    /** A peak measured on the envelope: instant (ms), height above the
     *  background noise (dB) and width (ms). */
    private data class Peak(
        val timeMs: Double,
        val heightDb: Double,
        val widthMs: Double
    )

    /** Measures the peaks on the envelope [env]: each group of consecutive
     *  frames above the threshold (floor + [marginDb] dB) is a peak; for each
     *  peak the instant (first frame above threshold), the height (maximum
     *  above the floor in the group) and the width are recorded. No
     *  refractory: all peaks want to be seen, even the weakest ones. */
    private fun measurePeaks(
        env: DoubleArray,
        floor: DoubleArray,
        marginDb: Double
    ): List<Peak> {
        val peaks = mutableListOf<Peak>()
        var i = 0
        while (i < env.size) {
            if (env[i] > floor[i] + marginDb) {
                val start = i
                var j = i
                var peak = 0.0
                while (j < env.size && env[j] > floor[j] + marginDb) {
                    if (env[j] - floor[j] > peak) peak = env[j] - floor[j]
                    j++
                }
                peaks.add(
                    Peak(
                        timeMs = (start + 1) * 10.0,
                        heightDb = peak,
                        widthMs = (j - start) * 10.0
                    )
                )
                i = j
            } else {
                i++
            }
        }
        return peaks
    }

    /** Extracts the "safe" events (kept by the algorithm after the refractory)
     *  from the envelope [env]: frames above the threshold (floor + [marginDb] dB),
     *  keeping the strongest event among those too close to each other. */
    private fun detectEvents(
        env: DoubleArray,
        floor: DoubleArray,
        marginDb: Double,
        refractoryMs: Double
    ): List<Double> {
        val frameMs = 10.0
        val events = mutableListOf<Double>()
        var lastKept = -1e18
        var i = 0
        while (i < env.size) {
            if (env[i] > floor[i] + marginDb) {
                val tMs = (i + 1) * frameMs
                if (tMs - lastKept >= refractoryMs) {
                    events.add(tMs)
                    lastKept = tMs
                }
            }
            i++
        }
        return events
    }

    /**
     * Score of a candidate refractory: how well the "safe" events
     * align with the reference period [periodTargetMs] (median
     * spacing measured on the first audio, or autocorrelation period),
     * with penalties if the refractory [refractoryMs] exceeds the peak
     * width [peakWidthMs] (risk of counting the same peak twice) or
     * the distance between jumps [spacingMs] (risk of losing jumps).
     */
    private fun refractoryScore(
        events: List<Double>,
        periodTargetMs: Double?,
        refractoryMs: Double,
        peakWidthMs: Double?,
        spacingMs: Double?
    ): ComboScore {
        if (events.size < 2) return ComboScore(2, 2, 0.0)
        val target = periodTargetMs ?: refractoryMs
        var maxDev = 0.0
        var sumDev = 0.0
        for (i in 0 until events.size - 1) {
            val gap = events[i + 1] - events[i]
            val dev = Math.abs(gap - target)
            if (dev > maxDev) maxDev = dev
            sumDev += dev
        }
        var penalty = 0.0
        if (peakWidthMs != null && refractoryMs > peakWidthMs) {
            penalty += (refractoryMs - peakWidthMs) / 10.0
        }
        if (spacingMs != null && refractoryMs >= spacingMs) {
            // The refractory is longer than the distance between jumps: the
            // consecutive jumps get merged, counts would be lost.
            penalty += 50.0
        }
        return ComboScore(maxDev.toInt(), sumDev.toInt(), penalty)
    }

    /** Score of a combination (percentile/window/offset): first the
     *  maximum deviation among tests, then the total deviation, on ties the
     *  tie-break towards the defaults. */
    private fun comboScore(
        results: List<ClipResult>,
        expected: List<Int>,
        offset: Int
    ): ComboScore {
        var maxDev = 0
        var sumDev = 0
        for (i in results.indices) {
            val corrected = results[i].jumps + offset
            val deviation = if (corrected < 0) -corrected
            else Math.abs(corrected - expected[i])
            if (deviation > maxDev) maxDev = deviation
            sumDev += deviation
        }
        return ComboScore(maxDev, sumDev, 0.0)
    }

    /**
     * Chooses the offset: global correction applied ONLY when the errors
     * are FIXED, i.e. all tests err in the same direction with a
     * maximum deviation of 2 jumps (underestimated by 1-2 → offset +1/+2;
     * overestimated by 1-2 → offset -1/-2). If the errors are mixed
     * ("scattered") or large, no offset: better to leave the best parameters
     * than a trick.
     */
    private fun chooseOffset(
        results: List<ClipResult>,
        expected: List<Int>
    ): Int {
        var allUnder = true
        var allOver = true
        var allNonZero = true
        var maxUnder = 0
        var maxOver = 0
        for (i in results.indices) {
            val diff = results[i].jumps - expected[i]
            if (diff < 0) {
                allOver = false
                maxUnder = Integer.max(maxUnder, -diff)
            } else if (diff > 0) {
                allUnder = false
                maxOver = Integer.max(maxOver, diff)
            } else {
                // Some test is exact: the correction would make it wrong,
                // so it is not a "fixed" error to correct.
                allNonZero = false
            }
        }
        // Same direction, all tests wrong and deviation of at most
        // 2 jumps: the offset corrects with ±1 or ±2.
        if (allNonZero && allUnder && maxUnder in 1..2) return maxUnder
        if (allNonZero && allOver && maxOver in 1..2) return -maxOver
        // Otherwise (mixed errors, large deviation or some exact test):
        // no offset, better the best parameters than a trick.
        return 0
    }

    /** Median of a list of values (average of the two central ones if the list has
     *  an even number of elements). */
    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    }

    /** Percentile (0..1) with linear interpolation. */
    private fun percentile(sorted: List<Double>, q: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val s = sorted.sorted()
        val pos = q * (s.size - 1)
        val idx = pos.toInt().coerceIn(0, s.size - 1)
        val frac = pos - idx
        return if (idx + 1 < s.size) s[idx] + frac * (s[idx + 1] - s[idx]) else s[idx]
    }

    /** Rounds [value] to the closest grid value. */
    private fun snapToGrid(value: Double, grid: DoubleArray): Double {
        var best = grid[0]
        var bestDist = Double.MAX_VALUE
        for (g in grid) {
            val d = Math.abs(g - value)
            if (d < bestDist) {
                bestDist = d
                best = g
            }
        }
        return best
    }

    /** Saves the chosen parameters in the advanced settings. */
    fun saveToSettings(context: android.content.Context, outcome: Outcome) {
        AdvancedSettingsManager.saveFloat(
            context, AdvancedSettingsManager.KEY_MARGIN_DB, outcome.marginDb.toFloat()
        )
        AdvancedSettingsManager.saveInt(
            context, AdvancedSettingsManager.KEY_NOISE_PERCENTILE, outcome.noisePercentile
        )
        AdvancedSettingsManager.saveInt(
            context, AdvancedSettingsManager.KEY_NOISE_WINDOW_MS, outcome.noiseWindowMs
        )
        AdvancedSettingsManager.saveInt(
            context, AdvancedSettingsManager.KEY_MIN_GAP_MS, outcome.minGapMs
        )
        AdvancedSettingsManager.saveInt(
            context, AdvancedSettingsManager.KEY_OFFSET, outcome.offset
        )
        // The refractory period factor: saves the real experimented
        // refractory (not only the backup min_gap).
        AdvancedSettingsManager.saveFloat(
            context, AdvancedSettingsManager.KEY_PERIOD_FACTOR, outcome.periodFactor.toFloat()
        )
    }
}