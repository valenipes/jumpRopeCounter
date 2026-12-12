package com.jumpropecounter

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.MediaRecorder.AudioSource
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Audio analyzer for counting rope jumps.
 *
 * How it works (as required): the audio is recorded in full
 * and (counted) ONLY at the end of the recording, processing the complete
 * envelope. The logic is a direct transposition of test/jump_counter.py:
 *
 * 1. Decoding: mono samples at 22050 Hz (the recording is native).
 * 2. High-pass filter: two 4th-order Butterworth biquads at 300 Hz, filtered
 *    FORWARD AND BACKWARD (filtfilt, like scipy.signal.sosfiltfilt).
 * 3. Envelope: RMS on 10 ms frames, in dB (not normalized).
 * 4. Noise profile: [noisePercentile]-th moving percentile over a
 *    [noiseWindowMs] milliseconds window; during the first [calibMs] milliseconds
 *    an expanding window is used. In silence the floor is clamped to
 *    [noiseFloorMinDb] dB.
 * 5. Threshold = floor + [marginDb] dB; every frame above the threshold is a candidate.
 * 6. Adaptive refractory period: period estimated with the autocorrelation
 *    of the noise-free envelope (200–800 ms, peak ≥ [acThreshold]);
 *    between two counted jumps [periodFactor] × period must pass, limited to
 *    [periodClampMinMs]..[periodClampMaxMs] ms. Keeping the strongest event.
 * 7. Silence is not counted because no frame exceeds the threshold.
 * 8. WEAK-JUMP RECOVERY (always active): between two strong jumps there is
 *    often a gap much larger than the period when the athlete gets
 *    tired and the jumps lower. A shape model (template) is built by averaging
 *    the normalized envelope around each strong
 *    jump, and in large gaps events resembling the model are looked for
 *    (correlation ≥ [weakCorrThr]) and they exceed the noise by
 *    [weakAmpDb] dB, never accepting more jumps than the gap
 *    can contain (gap/period − 1).
 */
class AudioAnalyzer {

    companion object {
        private const val TAG = "AudioAnalyzer"
        private const val SAMPLE_RATE = 22050
        private const val BUFFER_MS = 20 // read buffer (20ms)
    }

    /** Optional callback during recording (elapsed seconds, total ms). */
    var onProgressUpdate: ((Double, Long) -> Unit)? = null

    /** Optional callback: invoked when the recording ends and before
     *  the audio processing (to show "Analyzing audio…"). */
    var onRecordingComplete: (() -> Unit)? = null

    data class RecordingResult(
        val jumps: Int,
        val durationMs: Long,
        val wavFile: File? = null,
        /** Jumps detected by the algorithm, before the manual offset. */
        val rawJumps: Int = jumps,
        /** Manual offset applied (added to the detected jumps). */
        val offset: Int = 0
    )

    /** Result of the analysis of an audio (also used by the calibration). */
    data class CountResult(
        val jumps: Int,
        val periodMs: Double?,   // estimated refractory period (null: no period detected)
        val durationMs: Long
    )

    // Detection parameters (consistent with the Python version)
    var marginDb: Double = 12.0           // how far the peak must stand above the noise
    var noisePercentile: Double = 8.0     // low percentile -> background noise
    var noiseWindowMs: Int = 2000         // window of the moving percentile
    var calibMs: Int = 2000               // during the first N ms: expanding window
    var noiseFloorMinDb: Double = -65.0   // below this: "digital silence"
    var minGapMs: Int = 200               // default refractory period (ms)
    var periodFactor: Double = 0.60       // refractory = factor × estimated period
    var periodClampMinMs: Int = 120       // lower bound of the refractory
    var periodClampMaxMs: Int = 350       // upper bound of the refractory
    var periodSearchLoMs: Int = 200       // lower bound of the period search
    var periodSearchHiMs: Int = 800       // upper bound of the period search
    var acThreshold: Double = 0.2         // periodicity too weak -> no estimate
    var halfAcFactor: Double = 0.6        // if P/2 correlates almost as P, try P/2

    // --- Weak-jump recovery in gaps (see point 8 above) ---
    var weakRecovery: Boolean = true      // disableable with a single flag
    var weakCorrThr: Double = 0.74        // minimum correlation with the shape template
    var weakAmpDb: Double = 7.0           // minimum amplitude at the peak (above the noise)
    var weakTemplateHalfMs: Int = 80      // half window of the template around the peak
    var weakMinGapFactor: Double = 1.5    // gap to treat when > factor × period

    // Fixed (not exposed in the advanced settings)
    private val frameMs: Double = 10.0
    private val hpCutoffHz: Double = 300.0

    private val frameSamples: Int = (frameMs * SAMPLE_RATE / 1000.0).roundToInt() // ≈ 220 (9.98 ms)
    private val frameDbMs: Double = frameSamples * 1000.0 / SAMPLE_RATE

    // -------------------------------------------------------------------------
    // High-pass filter: cascade of two 4th-order Butterworth biquads
    // (-3 dB response exactly at the corner, verified against scipy)
    // -------------------------------------------------------------------------

    /** Direct-form biquad IIR. */
    private class Biquad(val b0: Double, val b1: Double, val b2: Double,
                         val a1: Double, val a2: Double) {
        private var x1 = 0.0; private var x2 = 0.0
        private var y1 = 0.0; private var y2 = 0.0
        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x
            y2 = y1; y1 = y
            return y
        }
    }

    /** Builds a Butterworth high-pass biquad with bilinear prewarping. */
    private fun biquadHighpass(f0: Double, zeta: Double): Biquad {
        val w0 = 2.0 * Math.PI * f0 / SAMPLE_RATE
        val wc = w0 / tan(w0 / 2.0)
        val b0 = wc * wc
        val a0 = wc * wc + 2.0 * zeta * w0 * wc + w0 * w0
        val a1 = -2.0 * wc * wc + 2.0 * w0 * w0
        val a2 = wc * wc - 2.0 * zeta * w0 * wc + w0 * w0
        return Biquad(b0 / a0, -2.0 * b0 / a0, b0 / a0, a1 / a0, a2 / a0)
    }

    /** Applies the filter FORWARD AND BACKWARD (filtfilt): zero phase, squared gain. */
    private fun filtfilt(b1: Biquad, b2: Biquad, x: DoubleArray): DoubleArray {
        val n = x.size
        val fwd = DoubleArray(n)
        val bwd = DoubleArray(n)
        for (i in 0 until n) fwd[i] = b2.process(b1.process(x[i]))
        for (i in n - 1 downTo 0) bwd[i] = b2.process(b1.process(fwd[i]))
        val out = DoubleArray(n)
        for (i in 0 until n) out[i] = bwd[i] * bwd[i] // filtfilt doubles the gain in-band
        return out
    }

    // -------------------------------------------------------------------------
    // Estimation of the refractory period with autocorrelation
    // -------------------------------------------------------------------------

    /**
     * Estimates the period between jumps (ms) with the autocorrelation of the
     * noise-free envelope ([env] minus [floor]). Returns null if no
     * detectable periodicity exists (in that case the default refractory
     * period is used). Public also for the calibration (see [CalibrationEngine]).
     */
    fun estimatePeriodMs(env: DoubleArray, floor: DoubleArray): Double? {
        val n = env.size
        val e = DoubleArray(n)
        for (i in 0 until n) e[i] = env[i] - floor[i]
        return estimatePeriodMs(e, n)
    }

    /** Internal variant: autocorrelation on an already noise-free envelope. */
    private fun estimatePeriodMs(e: DoubleArray, n: Int): Double? {
        val lo = (periodSearchLoMs / frameDbMs).roundToInt()
        val hi = min(n, (periodSearchHiMs / frameDbMs).roundToInt())
        if (hi <= lo || n < 10) return null

        var ac0 = 0.0
        for (j in 0 until n) ac0 += e[j] * e[j]
        if (ac0 < 1e-9) return null

        var bestI = lo
        var best = Double.NEGATIVE_INFINITY
        var i = lo
        while (i < hi) {
            var ac = 0.0
            var j = 0
            while (j < n - i) {
                ac += e[j] * e[j + i]
                j++
            }
            ac /= ac0
            if (ac > best) {
                best = ac
                bestI = i
            }
            i++
        }
        if (best < acThreshold) return null // periodicity too weak

        var pMs = bestI * frameDbMs
        // If the peak is a subharmonic (P/2 correlates almost as much as P), try P/2
        val half = pMs / 2.0
        val halfIdx = (half / frameDbMs).roundToInt()
        if (half >= periodSearchLoMs.toDouble() && halfIdx > 0 &&
            acAt(e, n, halfIdx) > halfAcFactor * best) {
            pMs = half
        }
        return pMs
    }

    /** Normalized autocorrelation at a given lag (for the subharmonic check). */
    private fun acAt(e: DoubleArray, n: Int, lag: Int): Double {
        var ac0 = 0.0
        var ac = 0.0
        for (j in 0 until n) {
            ac0 += e[j] * e[j]
            if (j < n - lag) ac += e[j] * e[j + lag]
        }
        return if (ac0 > 1e-9) ac / ac0 else 0.0
    }

    /** Percentile with linear interpolation (like np.percentile). */
    private fun percentile(sorted: DoubleArray, n: Int, pct: Double): Double {
        if (n <= 0) return -100.0
        val pos = pct / 100.0 * (n - 1)
        val idx = pos.toInt().coerceIn(0, n - 1)
        val frac = pos - idx
        return if (idx + 1 < n) sorted[idx] + frac * (sorted[idx + 1] - sorted[idx])
        else sorted[idx]
    }

    /**
     * Records the audio and counts the jumps ONLY at the end (no live counting).
     * Returns the number of jumps, the duration and the complete WAV file of
     * the recording (for possible re-analysis by the user).
     */
    fun recordAndCount(
        outputDir: File? = null,
        shouldStop: () -> Boolean = { false }
    ): RecordingResult {
        val (pcm, durationMs) = recordInternal(shouldStop)

        Log.d(TAG, "Recording completed: ${pcm.size} samples (${durationMs} ms)")
        onRecordingComplete?.invoke()

        if (pcm.isEmpty()) {
            return RecordingResult(0, durationMs, null)
        }

        val result = analyze(pcm, durationMs)

        // Optional saving of the complete WAV (for re-analysis)
        val wavFile = if (outputDir != null) saveWav(outputDir, pcm, durationMs) else null

        // The manual offset is NOT applied here: it stays with the callers
        // (MainFragment for normal counting, CalibrationEngine for the
        // automatic calibration) so AudioAnalyzer analysis stays
        // independent from Context.
        return RecordingResult(result.jumps, durationMs, wavFile)
    }

    /**
     * Records the audio in memory (no counting) and returns the 16-bit mono
     * PCM samples and the duration in milliseconds. Also used by
     * the calibration, which then analyzes the samples with different parameters.
     */
    fun recordPcm(shouldStop: () -> Boolean = { false }): Pair<ShortArray, Long> {
        return recordInternal(shouldStop)
    }

    /**
     * Audio source used for the recording: [AudioSource.MIC] by default,
     * or [AudioSource.DEFAULT] (the same microphone the OS uses for video
     * recordings), which does not pick up the media-stream countdown tones,
     * so the "GO" signal does not falsify the jump count.
     */
    var audioSource: Int = AudioSource.MIC

    /**
     * Analyzes already recorded PCM samples with the current parameters and
     * returns the jump count. The phases are reusable by
     * the calibration (see [CalibrationEngine]): [preprocess],
     * [computeNoiseFloor], [estimatePeriodMs], [countJumps].
     */
    fun analyze(pcm: ShortArray, durationMs: Long = 0L): CountResult {
        // 1) High-pass filter (filtfilt: zero phase) + RMS envelope -> dB
        val env = preprocess(pcm)

        // 2) Background noise profile
        val floor = computeNoiseFloor(env)

        // 3) Adaptive refractory period from autocorrelation
        val periodMs = estimatePeriodMs(env, floor)
        val refractory = refractoryMs(periodMs)

        // 4) Candidates above threshold + refractory period + weak recovery
        val count = countJumpsWithWeakRecovery(env, floor, periodMs)

        Log.d(TAG, "Counting completed: $count jumps (estimated period: ${periodMs ?: minGapMs}) ms")
        return CountResult(count, periodMs, durationMs)
    }

    /**
     * Pre-processing independent from the counting parameters: high-pass
     * filter (filtfilt) + RMS envelope -> dB on [frameMs] ms frames.
     */
    fun preprocess(pcm: ShortArray): DoubleArray {
        val x = DoubleArray(pcm.size)
        for (i in pcm.indices) x[i] = pcm[i] / 32768.0
        val filt1 = biquadHighpass(hpCutoffHz, cos(Math.PI / 8))
        val filt2 = biquadHighpass(hpCutoffHz, cos(3.0 * Math.PI / 8))
        val filtered = filtfilt(filt1, filt2, x)

        val nFrames = filtered.size / frameSamples
        val env = DoubleArray(nFrames)
        for (i in 0 until nFrames) {
            var sum = 0.0
            for (k in 0 until frameSamples) {
                val v = filtered[i * frameSamples + k]
                sum += v * v
            }
            val rms = sqrt(sum / frameSamples + 1e-12)
            env[i] = 20.0 * log10(rms + 1e-12)
        }
        return env
    }

    /**
     * Background noise profile (floor in dB) for the envelope [env],
     * with the current parameters: moving percentile with an expanding window
     * during the first [calibMs] milliseconds and minimum bound [noiseFloorMinDb].
     */
    fun computeNoiseFloor(env: DoubleArray): DoubleArray {
        val nFrames = env.size
        val noiseFrames = max(4, (noiseWindowMs / frameDbMs).roundToInt())
        val calibFrames = max(1, (calibMs / frameDbMs).roundToInt())
        // The buffer is as wide as the envelope: the expanding window in the
        // first calibFrames frames can contain more elements than the
        // moving window (noiseFrames) and the old noiseFrames-sized buffer
        // would overflow (IndexOutOfBoundsException)
        val sortedDb = DoubleArray(nFrames)
        val floor = DoubleArray(nFrames)
        for (i in 0 until nFrames) {
            val start = if (i < calibFrames) 0 else max(0, i - noiseFrames + 1)
            val len = i - start + 1
            System.arraycopy(env, start, sortedDb, 0, len)
            sortedDb.sort(0, len)
            floor[i] = max(percentile(sortedDb, len, noisePercentile), noiseFloorMinDb)
        }
        return floor
    }

    /**
     * Refractory (ms) to apply between two counted jumps: if
     * autocorrelation estimated a period, [periodFactor] × period
     * (clamped); otherwise the default [minGapMs].
     */
    fun refractoryMs(periodMs: Double?): Double {
        return if (periodMs != null) {
            (periodFactor * periodMs).coerceIn(
                periodClampMinMs.toDouble(), periodClampMaxMs.toDouble()
            )
        } else {
            minGapMs.toDouble()
        }
    }

    /**
     * Counts the jumps: candidates above the threshold (floor + [marginDb]) with
     * a refractory of [refractoryMs] ms between two counted events, keeping
     * the strongest event. Returns the frame indices of the counted jumps
     * (also used by the weak-jump recovery).
     */
    fun findJumps(env: DoubleArray, floor: DoubleArray, marginDb: Double, refractoryMs: Double): IntArray {
        val kept = ArrayList<Int>()
        var lastKeptMs = -1e18
        var i = 0
        while (i < env.size) {
            if (env[i] > floor[i] + marginDb) {
                val tMs = (i + 1) * frameDbMs
                if (tMs - lastKeptMs >= refractoryMs) {
                    kept.add(i)
                    lastKeptMs = tMs
                }
            }
            i++
        }
        return kept.toIntArray()
    }

    /**
     * Counts the jumps (see [findJumps]): returns only the number.
     */
    fun countJumps(env: DoubleArray, floor: DoubleArray, marginDb: Double, refractoryMs: Double): Int {
        return findJumps(env, floor, marginDb, refractoryMs).size
    }

    // -------------------------------------------------------------------------
    // Weak-jump recovery in gaps (shape template)
    // -------------------------------------------------------------------------

    /**
     * Builds the shape model of a jump by averaging the normalized envelope
     * (noise-free) around each strong jump.
     * Returns the normalized template and the half window (in frames);
     * null if there are not enough strong jumps.
     */
    fun buildWeakTemplate(env: DoubleArray, floor: DoubleArray, peaks: IntArray): Pair<DoubleArray, Int>? {
        val half = max(1, (weakTemplateHalfMs / frameDbMs).roundToInt())
        val win = 2 * half
        val templates = ArrayList<DoubleArray>()
        for (pk in peaks) {
            val lo = max(0, pk - half)
            val hi = min(env.size, pk + half)
            if (hi - lo < win) continue
            var m = 0.0
            for (k in lo until hi) m = max(m, env[k] - floor[k])
            if (m <= 0) continue
            val t = DoubleArray(win)
            for (k in 0 until win) t[k] = (env[lo + k] - floor[lo + k]) / m
            templates.add(t)
        }
        if (templates.isEmpty()) return null
        val avg = DoubleArray(win)
        for (t in templates) for (k in 0 until win) avg[k] += t[k]
        val n = templates.size
        for (k in 0 until win) avg[k] /= n
        return avg to half
    }

    /**
     * Pearson correlation between an envelope window (already
     * noise-free) and the template.
     */
    private fun corrCoeff(seg: DoubleArray, off: Int, template: DoubleArray, win: Int): Double {
        var sx = 0.0; var sy = 0.0; var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (k in 0 until win) {
            val x = seg[off + k]
            val y = template[k]
            sx += x; sy += y; sxy += x * y; sxx += x * x; syy += y * y
        }
        val num = sxy - sx * sy / win
        val den = sqrt((sxx - sx * sx / win) * (syy - sy * sy / win))
        return if (den > 1e-9) num / den else 0.0
    }

    /**
     * Looks for weak jumps in large gaps between two strong jumps: in gaps where
     * the athlete gets tired the jumps fall below the standard threshold,
     * but they keep the same SHAPE. Sliding correlation of the template:
     * a candidate is accepted if the shape resembles the model of a jump
     * ([weakCorrThr]), it exceeds the noise by [weakAmpDb] dB and the gap can
     * contain at least that number of jumps (gap/period − 1).
     */
    fun searchWeakJumps(env: DoubleArray, floor: DoubleArray, peaks: IntArray,
                        template: DoubleArray, half: Int, periodMs: Double): IntArray {
        val weak = ArrayList<Int>()
        val win = 2 * half
        val periodFrames = max(1, (periodMs / frameDbMs).roundToInt())
        val minDist = max(1, (0.7 * periodFrames).roundToInt())
        val edgeFrames = max(1, (0.3 * periodMs / frameDbMs).roundToInt())

        for (i in 0 until peaks.size - 1) {
            val gapMs = (peaks[i + 1] - peaks[i]) * frameDbMs
            if (gapMs <= weakMinGapFactor * periodMs) continue
            val lo = peaks[i] + edgeFrames
            val hi = peaks[i + 1] - edgeFrames
            if (hi - lo < win) continue

            // noise-free segment
            val seg = DoubleArray(hi - lo)
            for (k in 0 until hi - lo) seg[k] = env[lo + k] - floor[lo + k]

            // sliding correlation of the template
            val corr = DoubleArray(seg.size - win + 1)
            for (k in 0 until corr.size) corr[k] = corrCoeff(seg, k, template, win)

            // correlation peaks, spaced at least minDist
            val pk = ArrayList<Int>()
            for (k in corr.indices) {
                if (corr[k] < weakCorrThr) continue
                val isLocalMax = k == 0 || corr[k] >= corr[k - 1]
                val nearPrev = pk.any { k - it < minDist }
                if (isLocalMax && !nearPrev) pk.add(k)
            }
            if (pk.isEmpty()) continue

            // do not accept more jumps than the gap can contain
            val nMissing = max(0, (gapMs / periodMs).roundToInt() - 1)
            if (pk.size > nMissing) continue // "dirty" gap: too many candidates

            for (k in pk) {
                val center = k + win / 2
                if (seg[center] >= weakAmpDb) weak.add(lo + center)
            }
        }
        return weak.toIntArray()
    }

    /**
     * Counts the jumps with weak recovery: standard candidates + weak jumps
     * found with the template, merged and re-fused with the refractory
     * (keeping the strongest event). Recovery is always active unless
     * [weakRecovery] is disabled.
     */
    fun countJumpsWithWeakRecovery(env: DoubleArray, floor: DoubleArray, periodMs: Double?): Int {
        val refractory = refractoryMs(periodMs)
        val peaks = findJumps(env, floor, marginDb, refractory)
        if (!weakRecovery || periodMs == null || peaks.size < 2) {
            return peaks.size
        }
        val tmpl = buildWeakTemplate(env, floor, peaks) ?: return peaks.size
        val weak = searchWeakJumps(env, floor, peaks, tmpl.first, tmpl.second, periodMs)
        if (weak.isEmpty()) return peaks.size

        // merges strong and weak peaks, keeping the strongest event
        val all = (peaks + weak).sortedArray()
        var count = 0
        var lastKept = -1
        var lastKeptMs = -1e18
        for (i in all) {
            val tMs = (i + 1) * frameDbMs
            if (lastKept >= 0 && tMs - lastKeptMs < refractory) {
                if (env[i] > env[lastKept]) lastKept = i
                continue
            }
            count++
            lastKept = i
            lastKeptMs = tMs
        }
        return count
    }

    /**
     * Records the audio (no counting) and returns the 16-bit mono
     * PCM samples and the duration in milliseconds.
     */
    private fun recordInternal(shouldStop: () -> Boolean): Pair<ShortArray, Long> {
        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufferSize, SAMPLE_RATE * BUFFER_MS / 1000)

        Log.d(TAG, "Initializing AudioRecord: SR=$SAMPLE_RATE, buffer=$bufferSize")

        val audioRecord = AudioRecord(
            audioSource,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize * 2
        )

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            throw IllegalStateException("AudioRecord not initialized")
        }

        // Full recording in memory (16-bit mono PCM)
        val samples = ArrayList<Short>(SAMPLE_RATE * 300) // ~5 minutes preallocated
        val startTime = System.currentTimeMillis()

        Log.d(TAG, "Starting recording (counting only at the end)")
        audioRecord.startRecording()

        val buffer = ShortArray(bufferSize)
        var lastProgressTime = System.currentTimeMillis()
        var durationMs = 0L

        try {
            while (!shouldStop()) {
                val read = audioRecord.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (read > 0) {
                    for (i in 0 until read) samples.add(buffer[i])
                }
                val now = System.currentTimeMillis()
                if (now - lastProgressTime >= 100L) {
                    durationMs = now - startTime
                    lastProgressTime = now
                    onProgressUpdate?.invoke(samples.size * 1000.0 / SAMPLE_RATE, durationMs)
                }
            }
            durationMs = System.currentTimeMillis() - startTime
        } finally {
            try {
                audioRecord.stop()
            } catch (_: Exception) {
            }
            audioRecord.release()
        }

        Log.d(TAG, "Recording completed: ${samples.size} samples (${durationMs} ms)")
        return samples.toShortArray() to durationMs
    }

    /** Saves the PCM samples as 16-bit mono WAV PCM in the given file.
     *  Used by the calibration to make the tests persistent. */
    fun savePcmToWav(file: File, pcm: ShortArray): Boolean {
        val ok = writeWav(file, pcm)
        if (ok) Log.d(TAG, "WAV salvato: ${file.absolutePath}")
        return ok
    }

    /** Loads a 16-bit mono WAV PCM into a sample array.
     *  Returns null if the file is not valid. */
    fun loadWav(file: File): ShortArray? {
        return try {
            readWavPcm(file)
        } catch (e: Exception) {
            Log.e(TAG, "Error loading the WAV", e)
            null
        }
    }

    /** Saves the samples as 16-bit mono WAV PCM. */
    private fun saveWav(dir: File, pcm: ShortArray, durationMs: Long): File? {
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "registrazione_${System.currentTimeMillis()}.wav")
        return if (writeWav(file, pcm)) file else null
    }

    /** Writes the PCM samples to a 16-bit mono WAV PCM file. */
    private fun writeWav(file: File, pcm: ShortArray): Boolean {
        try {
            FileOutputStream(file).use { out ->
            val dataSize = pcm.size * 2
            val header = ByteArray(44)
            var pos = 0
            fun putInt(v: Int) {
                header[pos++] = (v and 0xFF).toByte()
                header[pos++] = ((v shr 8) and 0xFF).toByte()
                header[pos++] = ((v shr 16) and 0xFF).toByte()
                header[pos++] = ((v shr 24) and 0xFF).toByte()
            }
            fun putShort(v: Int) {
                header[pos++] = (v and 0xFF).toByte()
                header[pos++] = ((v shr 8) and 0xFF).toByte()
            }
            // RIFF header (RIFF + size + WAVE + fmt + "data" chunk)
            header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
            pos = 4 // dopo "RIFF": putInt scrive a partire da pos
            putInt(44 + dataSize)
            header[pos++] = 'W'.code.toByte(); header[pos++] = 'A'.code.toByte()
            header[pos++] = 'V'.code.toByte(); header[pos++] = 'E'.code.toByte()
            header[pos++] = 'f'.code.toByte(); header[pos++] = 'm'.code.toByte()
            header[pos++] = 't'.code.toByte(); header[pos++] = ' '.code.toByte()
            putInt(16); putShort(1); putShort(1) // fmt, PCM, mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2) // byte rate
            putShort(2); putShort(16) // block align, bit depth
            header[pos++] = 'd'.code.toByte(); header[pos++] = 'a'.code.toByte()
            header[pos++] = 't'.code.toByte(); header[pos++] = 'a'.code.toByte()
            putInt(dataSize)
            out.write(header)
            // Samples (little-endian)
            for (s in pcm) {
                out.write(s.toInt() and 0xFF)
                out.write((s.toInt() shr 8) and 0xFF)
            }
        }
        } catch (e: IOException) {
            Log.e(TAG, "Error writing the WAV", e)
            return false
        }
        return true
    }

    /** Reads the PCM samples from a 16-bit mono WAV PCM file (header
     *  RIFF/WAVE, "data" chunk). Returns null if the file is not valid. */
    private fun readWavPcm(file: File): ShortArray? {
        file.inputStream().use { input ->
            val all = input.readBytes()
            if (all.size < 44) return null
            // Check RIFF/WAVE signature
            val riff = String(all, 0, 4)
            val wave = String(all, 8, 4)
            if (riff != "RIFF" || wave != "WAVE") return null
            // Search the "data" chunk (chunks can have padding)
            var pos = 12
            var dataStart = -1
            var dataLen = 0
            while (pos + 8 <= all.size) {
                val chunkId = String(all, pos, 4)
                val chunkSize = (all[pos + 4].toInt() and 0xFF) or
                        ((all[pos + 5].toInt() and 0xFF) shl 8) or
                        ((all[pos + 6].toInt() and 0xFF) shl 16) or
                        ((all[pos + 7].toInt() and 0xFF) shl 24)
                if (chunkId == "data") {
                    dataStart = pos + 8
                    dataLen = min(chunkSize, all.size - dataStart)
                    break
                }
                // Chunks are aligned to 2 bytes
                pos += 8 + chunkSize + (chunkSize and 1)
            }
            if (dataStart < 0 || dataLen < 2) return null
            val n = dataLen / 2
            val pcm = ShortArray(n)
            for (i in 0 until n) {
                val lo = all[dataStart + 2 * i].toInt() and 0xFF
                val hi = all[dataStart + 2 * i + 1].toInt()
                pcm[i] = ((hi shl 8) or lo).toShort()
            }
            return pcm
        }
    }
}