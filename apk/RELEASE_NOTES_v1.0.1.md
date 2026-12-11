# 1.0.1: What's new

This release builds on v1.0.0 and adds the first-launch onboarding, swipe to delete in History, a fix to the main-screen layout and a fix to the counting analysis.

## New features

- **First-launch onboarding**: on the first use the app shows a swipeable popup intro with two pages — privacy (everything is stored locally, no internet required) and phone placement (~50 cm from the feet while jumping) — with Skip/Next buttons. The microphone permission is requested at the end of the onboarding.
- **Swipe to delete in History**: swipe a session entry sideways to reveal the red delete background with the trash icon (near each edge of the row) and release past the threshold (~48 dp) to delete just that session without confirmation. If you don't swipe far enough, the row springs back.

## Fixes

- **Main screen layout**: the mode panel (stopwatch/timer selector) is anchored to the top of the screen and never moves; the REC badge now appears below the whole panel during recording, so nothing shifts when a recording starts.
- **History**: deleting a session no longer crashes the app (the list rebuild happens outside the touch/draw pass); a single session can be deleted by timestamp.
- **Smaller APK**: a stray unused illustration (~6 MB) was removed from the package, shrinking the download by about a third.