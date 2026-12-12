package com.jumpropecounter

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment

class MainFragment : Fragment() {

    private lateinit var jumpStatusText: TextView
    private lateinit var statusText: TextView
    private lateinit var micButton: ImageButton
    private lateinit var recordingBadge: LinearLayout
    private lateinit var recordingBadgeText: TextView
    private lateinit var recordingIndicatorDot: View
    private lateinit var modeTimerButton: Button
    private lateinit var modeStopwatchButton: Button
    private lateinit var timerDurationText: TextView

    // Recording mode: stopwatch (default) or timer with
    // automatic stop when the chosen duration expires
    private var isTimerMode = false
    private var timerDurationMs = ModeManager.DEFAULT_TIMER_MS

    private var audioAnalyzer: AudioAnalyzer? = null
    private var recordingThread: Thread? = null
    private var isRecording = false
    private var isStopped = false

    private val uiHandler = Handler(Looper.getMainLooper())

    private val TAG = "JumpRopeCounter"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_main, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        jumpStatusText = view.findViewById(R.id.jump_status_text)
        statusText = view.findViewById(R.id.status_text)
        micButton = view.findViewById(R.id.mic_button)
        recordingBadge = view.findViewById(R.id.recording_badge)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.app_name))
        recordingBadgeText = view.findViewById(R.id.recording_badge_text)
        recordingIndicatorDot = view.findViewById(R.id.recording_indicator_dot)
        modeTimerButton = view.findViewById(R.id.mode_timer_button)
        modeStopwatchButton = view.findViewById(R.id.mode_stopwatch_button)
        timerDurationText = view.findViewById(R.id.timer_duration_text)

        // Restore the saved mode and timer duration
        isTimerMode = ModeManager.getMode(requireContext()) == ModeManager.MODE_TIMER
        timerDurationMs = ModeManager.getTimerDurationMs(requireContext())
        updateModeUi()

        modeTimerButton.setOnClickListener {
            if (!isRecording) selectMode(ModeManager.MODE_TIMER)
        }
        modeStopwatchButton.setOnClickListener {
            if (!isRecording) selectMode(ModeManager.MODE_STOPWATCH)
        }
        timerDurationText.setOnClickListener {
            if (!isRecording) showTimerDurationPicker()
        }

        audioAnalyzer = AudioAnalyzer()
        // Detection parameters: loaded from the advanced settings
        // (defaults consistent with test/jump_counter.py)
        audioAnalyzer?.let { AdvancedSettingsManager.applyTo(requireContext(), it) }

        // When recording ends (and before the audio processing)
        // "Analyzing audio…" is shown in the middle of the screen
        audioAnalyzer?.onRecordingComplete = {
            activity?.runOnUiThread {
                if (isRecording) {
                    jumpStatusText.text = getString(R.string.status_processing)
                    // Audio is recorded: the REC badge is no longer meaningful
                    recordingBadge.visibility = View.GONE
                    recordingIndicatorDot.clearAnimation()
                }
            }
        }

        // No live counting: the audio is recorded in full and
        // processed only at the end. The badge shows the elapsed time
        // (stopwatch) or the remaining time (timer).
        audioAnalyzer?.onProgressUpdate = { _, elapsedMs ->
            activity?.runOnUiThread {
                if (isRecording) {
                    if (isTimerMode) {
                        // In timer mode the badge shows the REMAINING time
                        // and the recording closes when it expires
                        val remainingMs = timerDurationMs - elapsedMs
                        if (remainingMs <= 0) {
                            isStopped = true
                        }
                        val remainingSeconds = (maxOf(0L, remainingMs) / 1000)
                        recordingBadgeText.text = String.format(
                            "REC  %02d:%02d", remainingSeconds / 60, remainingSeconds % 60
                        )
                    } else {
                        val seconds = elapsedMs / 1000
                        val mins = seconds / 60
                        val secs = seconds % 60
                        recordingBadgeText.text = String.format("REC  %02d:%02d", mins, secs)
                    }
                }
            }
        }

        micButton.setOnClickListener {
            if (!isRecording) {
                startRecording()
            } else {
                stopRecording()
            }
        }
    }

    /** Changes the mode (stopwatch/timer) and persists it. */
    private fun selectMode(mode: String) {
        isTimerMode = mode == ModeManager.MODE_TIMER
        ModeManager.setMode(requireContext(), mode)
        updateModeUi()
    }

    /** Updates the appearance of the mode panel based on the selection. */
    private fun updateModeUi() {
        if (!isAdded || view == null) return
        // The active segment has the accent background (pink): the text
        // must be in appOnAccent (white) to stay readable
        val onAccent = ThemeManager.resolveThemeColor(requireContext(), R.attr.appOnAccent)
        val muted = ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText)
        if (isTimerMode) {
            modeTimerButton.setTextColor(onAccent)
            modeTimerButton.background = requireContext().getDrawable(R.drawable.mode_segment_bg)
            modeStopwatchButton.setTextColor(muted)
            modeStopwatchButton.background = null
            timerDurationText.visibility = View.VISIBLE
            timerDurationText.text = formatTimerDuration()
        } else {
            modeStopwatchButton.setTextColor(onAccent)
            modeStopwatchButton.background = requireContext().getDrawable(R.drawable.mode_segment_bg)
            modeTimerButton.setTextColor(muted)
            modeTimerButton.background = null
            timerDurationText.visibility = View.GONE
        }
    }

    /** Formats the timer duration as mm:ss. */
    private fun formatTimerDuration(): String {
        val totalSeconds = timerDurationMs / 1000
        return String.format("%02d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    /** Shows the timer duration selector (minutes and seconds). */
    private fun showTimerDurationPicker() {
        val context = requireContext()
        val minutesPicker = NumberPicker(context).apply {
            minValue = 0
            maxValue = 60
            wrapSelectorWheel = false
            value = (timerDurationMs / 60000).toInt()
        }
        val secondsPicker = NumberPicker(context).apply {
            minValue = 0
            maxValue = 59
            wrapSelectorWheel = false
            value = ((timerDurationMs % 60000) / 1000).toInt()
        }

        fun pickerColumn(labelRes: Int, picker: NumberPicker): LinearLayout {
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                val label = TextView(context).apply {
                    text = getString(labelRes)
                    textSize = 14f
                    setTextColor(ThemeManager.resolveThemeColor(context, R.attr.appMutedText))
                }
                addView(label)
                addView(picker)
            }
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
            setPadding(24, 16, 24, 0)
            addView(pickerColumn(R.string.timer_minutes_label, minutesPicker), 0)
            addView(pickerColumn(R.string.timer_seconds_label, secondsPicker), 1)
        }

        AlertDialog.Builder(context)
            .setTitle(R.string.timer_set_title)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                timerDurationMs = (minutesPicker.value * 60L + secondsPicker.value) * 1000L
                ModeManager.setTimerDurationMs(context, timerDurationMs)
                updateModeUi()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun startRecording() {
        Log.d(TAG, "=== START ===")
        isRecording = true
        isStopped = false
        uiHandler.removeCallbacksAndMessages(null)

        // In timer mode the recording closes when it expires
        // (the badge shows the remaining time; here there is a safety stop
        // for the case in which the audio is not delivered to the loop)
        if (isTimerMode) {
            uiHandler.postDelayed({
                if (isRecording) isStopped = true
            }, timerDurationMs)
        }

        // The status line above the button stays empty during recording
        // (no "press the button" hint: the button is self-explanatory)
        statusText.text = ""

        micButton.setImageResource(android.R.drawable.ic_media_pause)
        micButton.background = requireContext().getDrawable(R.drawable.mic_button_bg_recording)

        // No live counter: during recording "Jumping…" is shown
        // and the jump count appears only at the end of processing
        jumpStatusText.textSize = 30f
        jumpStatusText.text = getString(R.string.status_jumping)

        // In timer mode the duration is visible only before recording
        // and again after the audio processing
        if (isTimerMode) {
            timerDurationText.visibility = View.GONE
        }

        recordingBadge.visibility = View.VISIBLE
        val pulseAnim = AnimationUtils.loadAnimation(requireContext(), R.anim.pulse)
        recordingIndicatorDot.startAnimation(pulseAnim)

        recordingThread = Thread {
            try {
                // Full recording + counting only at the end
                val result = audioAnalyzer!!.recordAndCount(
                    shouldStop = { isStopped }
                )

                Log.d(TAG, "=== STOPPED: grezzi ${result.rawJumps}, offset ${result.offset}, finali ${result.jumps} ===")

                activity?.runOnUiThread {
                    isRecording = false
                    finishRecording(result)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error", e)
                activity?.runOnUiThread {
                    isRecording = false
                    finishRecordingWithError(e.message ?: getString(R.string.unknown_error))
                }
            }
        }
        recordingThread!!.start()
    }

    private fun finishRecording(result: AudioAnalyzer.RecordingResult) {
        uiHandler.removeCallbacksAndMessages(null)

        // Processing completed: the timer duration becomes visible again
        if (isTimerMode) {
            timerDurationText.visibility = View.VISIBLE
            timerDurationText.text = formatTimerDuration()
        }

        // Applies the manual offset (Advanced settings; e.g. -1 if the last
        // jump is a rope noise): the shown jumps are the corrected ones
        val offset = AdvancedSettingsManager.getOffset(requireContext())
        val jumps = maxOf(0, result.rawJumps + offset)

        // Processing completed: the jump count appears in the middle
        jumpStatusText.textSize = 64f
        jumpStatusText.text = jumps.toString()

        recordingBadge.visibility = View.GONE
        recordingIndicatorDot.clearAnimation()

        val seconds = result.durationMs / 1000
        val mins = seconds / 60
        val secs = seconds % 60

        statusText.text = getString(R.string.status_result, jumps, String.format("%02d:%02d", mins, secs))
        statusText.setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appSuccess))

        micButton.setImageResource(android.R.drawable.ic_media_play)
        micButton.background = requireContext().getDrawable(R.drawable.mic_button_bg)

        // Save the session in the history
        try {
            val session = SessionRecord(
                timestamp = System.currentTimeMillis(),
                jumps = jumps,
                durationMs = result.durationMs
            )
            HistoryStore.saveSession(requireContext(), session)
            Log.d(TAG, "Session saved: ${session.jumps} jumps in ${session.formattedDuration}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving history", e)
        }
    }

    private fun finishRecordingWithError(message: String) {
        uiHandler.removeCallbacksAndMessages(null)

        // Even on error the timer duration becomes visible again
        if (isTimerMode) {
            timerDurationText.visibility = View.VISIBLE
            timerDurationText.text = formatTimerDuration()
        }

        recordingBadge.visibility = View.GONE
        recordingIndicatorDot.clearAnimation()

        statusText.text = "❌ $message"
        statusText.setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appError))

        micButton.setImageResource(android.R.drawable.ic_media_play)
        micButton.background = requireContext().getDrawable(R.drawable.mic_button_bg)
    }

    private fun stopRecording() {
        Log.d(TAG, "=== MANUAL STOP ===")
        isStopped = true
    }

    override fun onDestroyView() {
        isStopped = true
        uiHandler.removeCallbacksAndMessages(null)
        recordingThread?.join()
        recordingThread = null
        audioAnalyzer = null
        super.onDestroyView()
    }
}