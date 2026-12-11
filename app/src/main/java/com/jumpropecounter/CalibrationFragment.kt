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

/**
 * "Calibration" page: guides the user through test recordings with
 * known expected results. At the end, [CalibrationEngine] analyzes the clips
 * with hundreds of parameter combinations and chooses the most robust one;
 * the result is saved in [AdvancedSettingsManager] (used by
 * [MainFragment] in subsequent sessions).
 *
 * The tests are:
 * 1. 10 pure jumps (without speaking)                   -> expected 10
 * 2. 10 jumps counting the numbers aloud                -> expected 10
 * 3. 10 jumps, then 5 s of silence                      -> expected 10
 */
class CalibrationFragment : Fragment() {

    /** Static definition of a calibration test. */
    private class TestInfo(val titleRes: Int, val descRes: Int, val expected: Int)

    private val tests = listOf(
        TestInfo(R.string.calib_test1_title, R.string.calib_test1_desc, 10),
        TestInfo(R.string.calib_test2_title, R.string.calib_test2_desc, 10),
        TestInfo(R.string.calib_test3_title, R.string.calib_test3_desc, 10)
    )

    /** Recorded clips (PCM samples + duration), one per test. */
    private val clips = arrayOfNulls<Pair<ShortArray, Long>>(tests.size)

    private lateinit var testsContainer: LinearLayout
    private lateinit var runButton: Button
    private lateinit var resultContainer: LinearLayout

    /** View of each test card (to update them during recording). */
    // (le card vengono costruite in buildTestCard e mostrate in testsContainer)
    private data class TestCard(
        val statusText: TextView,
        val recordButton: Button
    )
    private val cards = mutableListOf<TestCard>()

    private var analyzer: AudioAnalyzer? = null
    private var recordingThread: Thread? = null
    private var isRecording = false
    private var isStopped = false
    private var activeTest = -1

    /** View-closed flag: the recording runs on a separate thread
     *  and must never touch the views (or the context of a destroyed fragment)
     *  after onDestroyView. */
    private var viewDestroyed = false

    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_calibration, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.nav_calibration))

        testsContainer = view.findViewById(R.id.calib_tests_container)
        runButton = view.findViewById(R.id.calib_run_button)
        resultContainer = view.findViewById(R.id.calib_result_container)

        // Fixed button to reset all tests (also before
        // having calculated the parameters)
        view.findViewById<Button>(R.id.calib_reset_button).apply {
            setOnClickListener { resetTests() }
        }

        // One card for each test
        for (i in tests.indices) {
            cards.add(buildTestCard(i))
        }

        // Load any recordings already saved (the tests must not be
        // redone from scratch at every page open)
        loadSavedClips()
        updateRunButton()

        runButton.setOnClickListener { runCalibration() }
    }

    /** WAV file of the test clip [index] (in the app's internal folder,
     *  so the calibration recordings survive across sessions). */
    private fun clipFile(index: Int): java.io.File {
        return java.io.File(requireContext().filesDir, "calib_test_${index + 1}.wav")
    }

    /** Loads the clips saved on disk (if present) and updates the cards. */
    private fun loadSavedClips() {
        // Same parameters as the advanced settings, so the count shown
        // here matches the one of the recording just made
        val analyzer = AudioAnalyzer().also { AdvancedSettingsManager.applyTo(requireContext(), it) }
        for (i in clips.indices) {
            val file = clipFile(i)
            if (!file.exists()) {
                android.util.Log.d("JumpRopeCounter", "Clip $i not saved: ${file.absolutePath}")
                continue
            }
            val pcm = analyzer.loadWav(file)
            if (pcm != null && pcm.isNotEmpty()) {
                val durationMs = pcm.size * 1000L / 22050
                clips[i] = pcm to durationMs
                // Like after a new recording: "Detected: X (expected: Y)"
                val count = analyzer.analyze(pcm, durationMs).jumps
                cards[i].statusText.text = getString(
                    R.string.calib_detected, count, tests[i].expected
                )
            } else {
                // Corrupted or unreadable file: clean it up and start over
                android.util.Log.w("JumpRopeCounter", "Clip $i unreadable, removed")
                file.delete()
                clips[i] = null
            }
        }
    }

    /** Enables the calibration button when all tests are recorded. */
    private fun updateRunButton() {
        runButton.isEnabled = clips.all { it != null }
    }

    /** Saves the test clip [index] on disk (so the tests don't have to be
     *  redone next time). */
    private fun saveClip(index: Int, pcm: ShortArray) {
        try {
            val file = clipFile(index)
            val ok = AudioAnalyzer().savePcmToWav(file, pcm)
            android.util.Log.d(
                "JumpRopeCounter",
                if (ok) "Clip $index saved: ${file.absolutePath} (${pcm.size} samples)"
                else "ERROR saving clip $index in ${file.absolutePath}"
            )
        } catch (e: Exception) {
            android.util.Log.e("JumpRopeCounter", "Error saving clip $index", e)
        }
    }

    /** Creates a test card: title, description, expected, status, button. */
    private fun buildTestCard(index: Int): TestCard {
        val context = requireContext()
        val info = tests[index]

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
            text = getString(info.titleRes)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appTextPrimary))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        val expectedRow = TextView(context).apply {
            text = getString(R.string.calib_expected, info.expected)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appAccent))
            textSize = 13f
        }

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(expectedRow)
        }

        val desc = TextView(context).apply {
            text = getString(info.descRes)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appMutedText))
            textSize = 13f
        }

        val status = TextView(context).apply {
            text = getString(R.string.calib_not_recorded)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appMutedText))
            textSize = 14f
        }

        val button = Button(context).apply {
            text = getString(R.string.calib_record)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appAccent))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = resources.getDimensionPixelSize(R.dimen.adv_param_margin)
            }
            setOnClickListener { toggleRecording(index) }
        }

        card.addView(titleRow)
        card.addView(desc)
        card.addView(status)
        card.addView(button)
        testsContainer.addView(card)

        return TestCard(statusText = status, recordButton = button)
    }

    /** Starts or stops the recording of the indicated test. */
    private fun toggleRecording(index: Int) {
        if (viewDestroyed) return
        if (!isRecording) {
            startRecording(index)
        } else if (activeTest == index) {
            isStopped = true
        }
    }

    /** Records test [index] (in a dedicated thread) and counts it with the current parameters. */
    private fun startRecording(index: Int) {
        isRecording = true
        isStopped = false
        activeTest = index

        // Disable the other tests during recording
        for (i in cards.indices) {
            cards[i].recordButton.isEnabled = i == index
        }
        cards[index].recordButton.text = getString(R.string.calib_stop)
        runButton.isEnabled = false

        analyzer = AudioAnalyzer().also {
            AdvancedSettingsManager.applyTo(requireContext(), it)
        }

        // During recording the card shows the elapsed time
        analyzer?.onProgressUpdate = { _, elapsedMs ->
            activity?.runOnUiThread {
                if (isRecording && activeTest == index) {
                    val seconds = elapsedMs / 1000
                    cards[index].statusText.text = String.format(
                        "REC  %02d:%02d", seconds / 60, seconds % 60
                    )
                }
            }
        }

        recordingThread = Thread {
            try {
                val (pcm, durationMs) = analyzer!!.recordPcm(shouldStop = { isStopped })

                // Save the clip on disk IMMEDIATELY, as soon as the recording
                // ends (even if the stop is automatic): the tests must not be
                // redone at the next page open.
                saveClip(index, pcm)

                // Immediate analysis with the saved parameters (count preview)
                val count = analyzer!!.analyze(pcm, durationMs).jumps

                activity?.runOnUiThread {
                    if (viewDestroyed) return@runOnUiThread
                    isRecording = false
                    activeTest = -1
                    clips[index] = pcm to durationMs
                    cards[index].recordButton.text = getString(R.string.calib_record)
                    cards[index].statusText.text = getString(
                        R.string.calib_detected, count, tests[index].expected
                    )
                    // Re-enable the buttons of all the other tests
                    for (i in cards.indices) {
                        if (i != index) cards[i].recordButton.isEnabled = true
                    }
                    // Enable the calibration button when all tests are recorded
                    updateRunButton()
                }
            } catch (e: Exception) {
                android.util.Log.e("JumpRopeCounter", "Error in calibration recording (test $index)", e)
                activity?.runOnUiThread {
                    if (viewDestroyed) return@runOnUiThread
                    isRecording = false
                    activeTest = -1
                    cards[index].recordButton.text = getString(R.string.calib_record)
                    cards[index].statusText.text = getString(
                        R.string.calib_error, e.message ?: getString(R.string.unknown_error)
                    )
                    // Even on error re-enable the buttons of the other tests
                    for (i in cards.indices) {
                        if (i != index) cards[i].recordButton.isEnabled = true
                    }
                }
            }
        }
        recordingThread!!.start()
    }

    /** Computes the optimal parameters on the recorded clips (dedicated thread). */
    private fun runCalibration() {
        val clipsData = List(tests.size) { clips[it]!! }
        val expected = tests.map { it.expected }

        runButton.isEnabled = false
        for (card in cards) card.recordButton.isEnabled = false
        resultContainer.removeAllViews()

        val runningText = TextView(requireContext()).apply {
            text = getString(R.string.calib_running)
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText))
            textSize = 14f
        }
        resultContainer.addView(runningText)

        Thread {
            try {
                // Current parameters (before calibration), to show
                // the old → new comparison in the summary
                val oldParams = AdvancedSettingsManager.getParams(requireContext())

                val outcome = CalibrationEngine.calibrate(clipsData, expected)
                CalibrationEngine.saveToSettings(requireContext().applicationContext, outcome)

                activity?.runOnUiThread {
                    if (viewDestroyed) return@runOnUiThread
                    showCalibrationResults(outcome, oldParams)
                }
            } catch (e: Exception) {
                android.util.Log.e("JumpRopeCounter", "Error in calibration", e)
                activity?.runOnUiThread {
                    if (viewDestroyed) return@runOnUiThread
                    resultContainer.removeAllViews()
                    val errorText = TextView(requireContext()).apply {
                        text = getString(R.string.calib_error, e.message ?: getString(R.string.unknown_error))
                        setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appError))
                        textSize = 14f
                    }
                    resultContainer.addView(errorText)
                    runButton.isEnabled = true
                    for (card in cards) card.recordButton.isEnabled = true
                }
            }
        }.start()
    }

    /** Shows the calibration outcome: counts per test, saved parameters
     *  and old → new comparison for each parameter. */
    private fun showCalibrationResults(
        outcome: CalibrationEngine.Outcome,
        oldParams: AdvancedSettingsManager.DetectionParams
    ) {
        resultContainer.removeAllViews()
        val context = requireContext()

        // Row for each test: detected / expected
        for (i in outcome.perTest.indices) {
            val ok = outcome.perTest[i].jumps == outcome.expected[i]
            val row = TextView(context).apply {
                text = getString(R.string.calib_result_row, i + 1, outcome.perTest[i].jumps, outcome.expected[i])
                setTextColor(ThemeManager.resolveThemeColor(
                    context,
                    if (ok) R.attr.appSuccess else R.attr.appError
                ))
                textSize = 14f
            }
            resultContainer.addView(row)
        }

        // Summary of the saved parameters, with the old → new comparison
        val title = TextView(context).apply {
            text = getString(R.string.calib_params_title)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appTextPrimary))
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            val topMargin = resources.getDimensionPixelSize(R.dimen.adv_param_margin)
            setPadding(0, topMargin, 0, 0)
        }
        resultContainer.addView(title)

        // One row for each parameter: name, old value, new value.
        // The refractory is shown as the effective refractory period
        // (factor × estimated period, or min_gap if the period is not detected).
        val newRefractory = String.format("%.0f", outcome.refractoryMs)
        val oldRefractory = String.format(
            "%.0f",
            oldParams.periodFactor * outcome.refractoryMs / outcome.periodFactor
        )
        addParamRow(context, R.string.calib_row_margin,
            String.format("%.1f", oldParams.marginDb), String.format("%.1f", outcome.marginDb))
        addParamRow(context, R.string.calib_row_percentile,
            oldParams.noisePercentile.toString(), outcome.noisePercentile.toString())
        addParamRow(context, R.string.calib_row_window,
            oldParams.noiseWindowMs.toString(), outcome.noiseWindowMs.toString())
        addParamRow(context, R.string.calib_row_refractory,
            oldRefractory, newRefractory)
        addParamRow(context, R.string.calib_row_offset,
            oldParams.offset.toString(), outcome.offset.toString())

        val message = TextView(context).apply {
            text = getString(
                if (outcome.perfect) R.string.calib_done_ok else R.string.calib_done_partial
            )
            setTextColor(ThemeManager.resolveThemeColor(
                context,
                if (outcome.perfect) R.attr.appSuccess else R.attr.appMutedText
            ))
            textSize = 14f
            val topMargin = resources.getDimensionPixelSize(R.dimen.adv_param_margin)
            setPadding(0, topMargin, 0, 0)
        }
        resultContainer.addView(message)

        // Button to redo the tests from scratch
        val againButton = Button(context).apply {
            text = getString(R.string.calib_again)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appAccent))
            val topMargin = resources.getDimensionPixelSize(R.dimen.adv_param_margin)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                this.topMargin = topMargin
            }
            setOnClickListener { resetTests() }
        }
        resultContainer.addView(againButton)

        runButton.isEnabled = true
        for (card in cards) card.recordButton.isEnabled = true
    }

    /** Adds a "Name: old → new" row to the results container. */
    private fun addParamRow(context: android.content.Context, nameRes: Int, old: String, new: String) {
        val row = TextView(context).apply {
            text = getString(nameRes, old, new)
            setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appTextPrimary))
            textSize = 14f
        }
        resultContainer.addView(row)
    }

    /** Resets the tests (also the saved files) and goes back to the initial state. */
    private fun resetTests() {
        for (i in clips.indices) {
            clips[i] = null
            val deleted = clipFile(i).delete()
            android.util.Log.d(
                "JumpRopeCounter",
                "Cleaned clip $i: file deleted=$deleted (${clipFile(i).absolutePath})"
            )
            cards[i].statusText.text = getString(R.string.calib_not_recorded)
            cards[i].recordButton.text = getString(R.string.calib_record)
            cards[i].recordButton.isEnabled = true
        }
        resultContainer.removeAllViews()
        runButton.isEnabled = false
    }

    override fun onDestroyView() {
        // Block any UI write from the recording/calibration threads
        viewDestroyed = true
        isStopped = true
        uiHandler.removeCallbacksAndMessages(null)
        recordingThread?.join()
        recordingThread = null
        analyzer = null
        super.onDestroyView()
    }
}