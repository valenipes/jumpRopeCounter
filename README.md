# Jump Rope Counter

Android app for counting rope jumps through microphone. 

> ⚠️ **Beta version**: the app is still in beta — expect bugs. If you find a problem, please report it.

## Features

- **Counting**: analysis at the end of the recording (high-pass filter, noise-adaptive threshold, refractory period from autocorrelation, weak-jump recovery). Details in the [Detection logic](#detection-logic) section.
- **Modes**: stopwatch (manual stop) or timer (auto stop when the chosen time expires). In timer mode the last seconds sound too: soft beeps on the last three seconds and a high "GO" tone when the timer expires (the recording ends at the same moment; the tones are not recorded).
- **Delay before recording**: a stopwatch button next to the record button shows the number of seconds to wait; tap it to choose 0–60 seconds, then press the record button and the app counts down before starting to record/count. During the countdown the number is shown large (like the final jump count) and a tone sounds: soft beeps on the last three seconds and a high tone when the countdown ends; the recording starts right after the final tone.
- **Statistics**: 3 charts of the trend over time — jumps, jump time, speed — with record and totals.
- **History**: sessions saved (jumps, date, duration, speed), with a configurable limit ("Sessions to remember", default 100, or "Never delete"), a "Clear history" action and **swipe to delete**: swipe an entry sideways to reveal the trash icon and release past the threshold to delete just that session.
- **Calibration**: 3 guided test recordings with known results automatically compute the best parameters for your environment (see the [Calibration](#calibration) section).
- **Themes**: system default (phone's dynamic palette on Android 12+), dark and light. Colors come from theme attributes, never hard-coded.
- **15 languages**: Italian, English, Spanish, 中文, हिन्दी, العربية, French, Russian, Portuguese, 日本語, German, Korean, Turkish, Polish, Dutch. Default is "system": the app follows the phone's language. 
- **Sounds**: a switch in Settings enables or disables all the countdown audio (beeps before the recording starts and the end-of-recording countdown in timer mode). Enabled by default.

## Detection logic

Implemented in `AudioAnalyzer.kt` (audio recorded in full, analyzed only at the end):

1. **High-pass filter** at 300 Hz (zero phase): removes footstep rumble; the rope sound is high frequency.
2. **Envelope**: RMS on 10 ms frames, in dB.
3. **Noise floor**: moving percentile over a 2 s window (expanding window during the first 2 s), clamped at -65 dB in silence.
4. **Threshold** = noise floor + margin (default 12 dB): every frame above it is a candidate.
5. **Refractory period**: the jump period is estimated with autocorrelation (200–800 ms search); between two counted jumps it must pass `period_factor` × period (clamped 120–350 ms), keeping the strongest event. One jump per event, even with multiple peaks.
6. **Weak-jump recovery** (always active): when the athlete gets tired, jumps fall below the threshold but keep the same shape — a template is built from strong jumps and used to find them in large gaps (never more jumps than the gap can contain).

All parameters are adjustable in **Settings → Advanced settings** (manual calibration) or computed automatically by the calibration tests; they are persisted in SharedPreferences (`AdvancedSettingsManager.kt`).

## Calibration

From the side menu → **Calibration**: 3 test recordings with known results (10 pure jumps, 10 counting aloud, 10 jumps + 5 s of silence) calibrate margin, refractory period, noise percentile/window and offset. Each audio is recorded once and analyzed offline with a two-step search (initial estimate from the clean audio, then refinement on all three), choosing the most robust combination. The recordings are persistent (`calib_test_N.wav`); "Repeat the tests" wipes them. The chosen parameters take effect on the next session.

## Privacy

This app works **completely offline**: no internet connection is required and no data is ever sent anywhere. All recordings, statistics and settings are stored **only on your device**.

## Vibe coding

This app was built using the model **unsloth/Qwen4-35B-A3B-GGUF:UD-IQ1_M** hosted locally on my own computer (8 GB VRAM, 16 GB RAM).

## License

This project is released under the MIT License (see [LICENSE](LICENSE)).
