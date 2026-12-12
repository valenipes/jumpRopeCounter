package com.jumpropecounter

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.FrameLayout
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
    private lateinit var delayButton: ImageButton
    private lateinit var delayButtonContainer: FrameLayout
    private lateinit var delaySecondsText: TextView
    private lateinit var recordingBadge: LinearLayout
    private lateinit var recordingBadgeText: TextView
    private lateinit var recordingIndicatorDot: View
    private lateinit var modeTimerButton: Button
    private lateinit var modeStopwatchButton: Button
    private lateinit var timerDurationText: TextView

    // Size of the long status words ("Press the button to start", "Jumping…", …):
    // use: the layout default (30sp) fits them on screen, while the numbers
    // (countdown and final jump count) are enlarged to 64sp
    private val statusTextSize = 30f

    // Recording mode: stopwatch (default) or timer with
    // automatic stop when the chosen duration expires
    private var isTimerMode = false
    private var timerDurationMs = ModeManager.DEFAULT_TIMER_MS

    // Delay before the recording starts (0-60 seconds, persisted):
    // pressing the mic button starts a countdown instead of recording
    private var delaySeconds = ModeManager.DEFAULT_DELAY_SECONDS
    private var isCountingDown = false
    private var countdownSecondsLeft = 0

    // Ticks the countdown once per second
    private val delayTick = object : Runnable {
        override fun run() {
            if (!isCountingDown) return
            countdownSecondsLeft--
            if (countdownSecondsLeft <= 0) {
                isCountingDown = false
                startRecording()
            } else {
                // The countdown number has the same size as the final jump count
                jumpStatusText.textSize = 64f
                jumpStatusText.text = countdownSecondsLeft.toString()
                // Short beep on the last three seconds (3, 2, 1)
                if (countdownSecondsLeft <= 3) {
                    playCountdownTone(SHORT_BEEP_MS, smoothEnvelope = true)
                }
                uiHandler.postDelayed(this, 1000)
            }
        }
    }

    // Countdown sounds: a long tone when the countdown ends and the recording
    // starts and a short beep on each of the last three seconds (only when
    // the delay is > 0). The tone is a single soft tone with a trapezoid
    // envelope: quick attack, steady hold, quick release, nothing harsh.
    // The short beeps are the classic race-start "beep" (A4). The long final
    // tone is the race-start "GO" signal: a high tone (A5), louder and more
    // piercing than the countdown beeps, like the starting signal of a timed
    // race (start lights / electronic starter)
    private val LONG_TONE_MS = 450
    private val SHORT_BEEP_MS = 200
    private val TONE_HZ = 440.0           // short beeps (3, 2, 1)
    private val LONG_TONE_HZ = 880.0      // long tone at the end (GO)

    // While recording, the app uses the OS microphone pipeline (the one
    // used for video recordings), which does not pick up the media-stream
    // countdown tones: the "GO" signal does not falsify the jump count
    private val recordingAudioSource = MediaRecorder.AudioSource.DEFAULT

    // Whether the countdown audio (beeps before recording and the
    // end-of-recording countdown in timer mode) is enabled: loaded from
    // SoundsManager when the fragment is created (Settings → Sounds)
    private var soundsEnabled = true

    // Latch for the timer end-of-recording countdown: the last second for
    // which a beep has already been played (3, 2, 1) or the long tone has
    // already been played (0 = expired). Reset when a recording starts, so
    // each beep plays exactly once (the progress callback fires ~100 ms)
    private var lastTimerBeepSecond = -1

    // The recording starts when the final "GO" tone ends (the tone is not
    // recorded, otherwise it would falsify the count): the app waits for
    // this many milliseconds after the tone before starting
    private val toneTailMs = 300L

    // Runnable that starts the recording after the "GO" tone has ended
    private val startRecordingDelayed = Runnable { if (isCountingDown) startRecording() }

    private var audioAnalyzer: AudioAnalyzer? = null
    private var recordingThread: Thread? = null
    private var isRecording = false
    private var isStopped = false

    private val uiHandler = Handler(Looper.getMainLooper())

    private val TAG = "JumpRopeCounter"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        // Load the "Sounds" setting (Settings → Sounds): when disabled,
        // no countdown audio is played (beeps and "GO" tone)
        soundsEnabled = SoundsManager.isEnabled(requireContext())
        return inflater.inflate(R.layout.fragment_main, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        jumpStatusText = view.findViewById(R.id.jump_status_text)
        statusText = view.findViewById(R.id.status_text)
        micButton = view.findViewById(R.id.mic_button)
        delayButton = view.findViewById(R.id.delay_button)
        delayButtonContainer = view.findViewById(R.id.delay_button_container)
        delaySecondsText = view.findViewById(R.id.delay_seconds_text)
        recordingBadge = view.findViewById(R.id.recording_badge)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.app_name))
        recordingBadgeText = view.findViewById(R.id.recording_badge_text)
        recordingIndicatorDot = view.findViewById(R.id.recording_indicator_dot)
        modeTimerButton = view.findViewById(R.id.mode_timer_button)
        modeStopwatchButton = view.findViewById(R.id.mode_stopwatch_button)
        timerDurationText = view.findViewById(R.id.timer_duration_text)

        // Restore the saved mode, timer duration and delay
        isTimerMode = ModeManager.getMode(requireContext()) == ModeManager.MODE_TIMER
        timerDurationMs = ModeManager.getTimerDurationMs(requireContext())
        delaySeconds = ModeManager.getDelaySeconds(requireContext())
        delaySecondsText.text = delaySeconds.toString()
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
                        // In timer mode the badge shows the REMAINING time;
                        // the end-of-recording countdown sounds (beeps at
                        // 3/2/1 s and the "GO" tone) and the recording
                        // closes when the timer expires
                        val remainingMs = timerDurationMs - elapsedMs
                        updateTimerEndCountdown(remainingMs)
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

        // Delay button: opens the picker (or cancels the active countdown)
        delayButton.setOnClickListener {
            if (isRecording) return@setOnClickListener
            if (isCountingDown) {
                cancelCountdown()
            } else {
                showDelayPicker()
            }
        }

        micButton.setOnClickListener {
            if (isCountingDown) {
                // Tapping the button while the countdown is running cancels it
                cancelCountdown()
                return@setOnClickListener
            }
            if (!isRecording) {
                if (delaySeconds > 0) {
                    startCountdown()
                } else {
                    startRecording()
                }
            } else {
                stopRecording()
            }
        }
    }

    /** Starts the countdown: the app waits [delaySeconds] seconds before
     * recording. Tapping either button cancels the countdown. */
    private fun startCountdown() {
        isCountingDown = true
        countdownSecondsLeft = delaySeconds

        // The button looks like it is recording, so the user understands
        // that tapping it again stops the countdown
        micButton.setImageResource(android.R.drawable.ic_media_pause)
        micButton.background = requireContext().getDrawable(R.drawable.mic_button_bg_recording)

        statusText.text = ""
        // The countdown number has the same size as the final jump count
        jumpStatusText.textSize = 64f
        jumpStatusText.text = countdownSecondsLeft.toString()

        uiHandler.postDelayed(delayTick, 1000)
    }

    /** Plays a soft single-note tone of [durationMs] milliseconds at
     * [frequencyHz], used by the countdown (long tone when it ends and the
     * recording starts, short beeps on the last three seconds) and by the
     * timer end-of-recording countdown (same beeps, plus the "GO" tone when
     * the timer expires). The long final tone uses a trapezoid envelope, the
     * short beeps a raised-cosine one (smooth rise and fall). [volume] scales
     * the loudness (default 1.0). By default it does nothing when the delay
     * is 0 (no countdown before recording); pass [force] = true to play the
     * tone anyway (used by the timer end-of-recording countdown, which must
     * sound even without a pre-recording delay). Does nothing when the
     * "Sounds" setting is disabled (SoundsManager). */
    private fun playCountdownTone(durationMs: Int, frequencyHz: Double = TONE_HZ,
        smoothEnvelope: Boolean = false, volume: Double = 1.0, force: Boolean = false) {
        if (!soundsEnabled) return
        if (delaySeconds <= 0 && !force) return
        val sampleRate = 8000
        // A single soft tone: one steady note, nothing chime-like
        val amplitude = 0.3 * volume
        val totalSamples = (durationMs / 1000.0 * sampleRate).toInt()
        val fadeSamples = sampleRate / 100 // 10 ms attack/release ramps (long tone)
        val samples = ShortArray(totalSamples)
        val twoPi = 2.0 * Math.PI
        for (i in 0 until totalSamples) {
            val phase = twoPi * frequencyHz * i / sampleRate
            val fade = if (smoothEnvelope) {
                // Raised-cosine: fast gradual rise, smooth peak, fast gradual
                // fall, so the sound never cuts abruptly
                Math.sin(Math.PI * i / totalSamples) * Math.sin(Math.PI * i / totalSamples)
            } else {
                // Trapezoid: ramps in, steady hold, ramps out (no click)
                minOf(1.0, i.toDouble() / fadeSamples,
                    (totalSamples - i).toDouble() / fadeSamples)
            }
            samples[i] = (Math.sin(phase) * amplitude * fade * Short.MAX_VALUE).toInt().toShort()
        }

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        Thread {
            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(audioFormat)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            audioTrack.write(samples, 0, samples.size)
            // Release the track once the tone has been played completely
            audioTrack.setPlaybackPositionUpdateListener(object :
                AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(track: AudioTrack) {
                    track.stop()
                    track.release()
                }
                override fun onPeriodicNotification(track: AudioTrack) {}
            })
            audioTrack.setNotificationMarkerPosition(samples.size)
            audioTrack.play()
        }.start()
    }

    /** Cancels the active countdown and restores the idle state. */
    private fun cancelCountdown() {
        isCountingDown = false
        uiHandler.removeCallbacks(delayTick)

        micButton.setImageResource(android.R.drawable.ic_media_play)
        micButton.background = requireContext().getDrawable(R.drawable.mic_button_bg)

        statusText.text = ""
        jumpStatusText.textSize = statusTextSize
        jumpStatusText.text = getString(R.string.status_idle)
    }

    /** Shows the delay selector (0-60 seconds) and persists the choice. */
    private fun showDelayPicker() {
        val context = requireContext()
        val picker = NumberPicker(context).apply {
            minValue = 0
            maxValue = 60
            wrapSelectorWheel = false
            value = delaySeconds
        }

        AlertDialog.Builder(context)
            .setTitle(R.string.delay_set_title)
            .setView(picker)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                delaySeconds = picker.value
                ModeManager.setDelaySeconds(context, delaySeconds)
                delaySecondsText.text = delaySeconds.toString()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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
        Log.d(TAG, "=== COUNTDOWN ENDED: recording armed ===")
        isRecording = true
        isStopped = false
        uiHandler.removeCallbacksAndMessages(null)

        // The recording uses the OS microphone pipeline (the one used for
        // video recordings), which does not pick up the media-stream
        // countdown tones: the "GO" signal does not falsify the count
        audioAnalyzer?.audioSource = recordingAudioSource

        // Long tone when the countdown ends: the recording starts only when
        // the tone ends (plus a short tail), so the tone is not recorded
        // (otherwise it would falsify the count)
        val toneDelayMs = if (delaySeconds > 0) LONG_TONE_MS + toneTailMs else 0L
        playCountdownTone(LONG_TONE_MS, LONG_TONE_HZ, volume = 0.8)
        if (toneDelayMs > 0) {
            uiHandler.postDelayed({ startRecordingNow() }, toneDelayMs)
        } else {
            startRecordingNow()
        }
    }

    /** Actually starts the audio recording (the countdown tone, if any, has
     * already ended by now). */
    private fun startRecordingNow() {
        Log.d(TAG, "=== START ===")

        // In timer mode the recording closes when it expires
        // (the badge shows the remaining time). The end-of-recording
        // countdown is driven by the progress callback (updateTimerEndCountdown);
        // here there is a dedicated safety runnable that fires at the exact
        // expiry time, for the case in which the audio is not delivered to
        // the loop (it plays the "GO" tone and stops the recording if the
        // callback did not already do it). It is removed together with all
        // the other callbacks by removeCallbacksAndMessages(null) in
        // finishRecording/finishRecordingWithError/onDestroyView
        lastTimerBeepSecond = -1
        if (isTimerMode) {
            uiHandler.postDelayed(timerEndSafeguard, timerDurationMs)
        }

        // The status line above the button stays empty during recording
        // (no "press the button" hint: the button is self-explanatory)
        statusText.text = ""

        micButton.setImageResource(android.R.drawable.ic_media_pause)
        micButton.background = requireContext().getDrawable(R.drawable.mic_button_bg_recording)

        // No live counter: during recording "Jumping…" is shown
        // and the jump count appears only at the end of processing
        jumpStatusText.textSize = statusTextSize
        jumpStatusText.text = getString(R.string.status_jumping)

        // In timer mode the duration is visible only before recording
        // and again after the audio processing
        if (isTimerMode) {
            timerDurationText.visibility = View.GONE
        }

        // The delay button is hidden while recording
        delayButtonContainer.visibility = View.GONE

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

    /** Safety end-of-recording action in timer mode (postDelayed from
     * startRecordingNow): plays the "GO" tone and stops the recording when
     * the timer expires, even if the progress callback stopped delivering
     * audio. The latch (lastTimerBeepSecond) prevents a duplicate tone if
     * the callback already fired. */
    private val timerEndSafeguard = Runnable {
        if (isRecording) updateTimerEndCountdown(0L)
    }

    /** End-of-recording countdown audio in timer mode: a short beep (A4,
     * same as the pre-recording countdown) when 3, 2 and 1 seconds remain,
     * then the long "GO" tone (A5, trapezoid envelope) when the timer
     * expires. [remainingMs] drives the beeps from the actual recording
     * elapsed time (the progress callback fires ~every 100 ms); the latch
     * ensures each second sounds exactly once. When expired it also sets
     * isStopped, which closes the recording: the tone is played on the
     * media stream (not the microphone pipeline), so it is not recorded. */
    private fun updateTimerEndCountdown(remainingMs: Long) {
        if (remainingMs <= 0L) {
            if (lastTimerBeepSecond != 0) {
                lastTimerBeepSecond = 0
                isStopped = true
                playCountdownTone(LONG_TONE_MS, LONG_TONE_HZ,
                    smoothEnvelope = false, volume = 0.8, force = true)
            }
            return
        }
        // Integer seconds remaining: beep exactly when the third (then the
        // second and the first) second starts, i.e. at 3000/2000/1000 ms
        val secondsLeft = (remainingMs / 1000L).toInt()
        if (secondsLeft in 1..3 && lastTimerBeepSecond != secondsLeft) {
            lastTimerBeepSecond = secondsLeft
            playCountdownTone(SHORT_BEEP_MS, TONE_HZ,
                smoothEnvelope = true, volume = 1.0, force = true)
        }
    }

    private fun finishRecording(result: AudioAnalyzer.RecordingResult) {
        uiHandler.removeCallbacksAndMessages(null)

        // Processing completed: the timer duration becomes visible again
        if (isTimerMode) {
            timerDurationText.visibility = View.VISIBLE
            timerDurationText.text = formatTimerDuration()
        }
        delayButtonContainer.visibility = View.VISIBLE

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
        delayButtonContainer.visibility = View.VISIBLE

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