# 1.0.2: What's new

This release builds on v1.0.1 and adds a countdown before recording and a new Sounds setting.

## New features

- **Delay before recording**: a stopwatch button next to the record button shows the number of seconds to wait; tap it to choose 0–60 seconds, then press the record button and the app counts down before starting to record/count. During the countdown the number is shown large (like the final jump count) and sounds: soft beeps on the last three seconds and a high "GO" tone when the countdown ends; the recording starts right after the final tone, so the tone is never recorded.
- **Sounds setting**: a switch in Settings enables or disables all the countdown audio (beeps before recording and the "GO" tone). Enabled by default.

## Fixes

- **Countdown tones**: the tones no longer get picked up by the recording microphone (the recording now uses the OS microphone pipeline), so they never falsify the jump count.