# Watcher

A private, on-device focus companion for Android.

A small animated character stays on your screen. It learns your goals and the apps you overuse,
tracks usage live, warns you gently and then more firmly as limits get close, blocks apps when
time runs out, and reminds you of your tasks during the day. All data and AI processing stay on
your device, using a small local language model.

## Status
Early development.

## Tech
- Kotlin + Jetpack Compose
- AccessibilityService + UsageStatsManager (usage tracking & blocking)
- Overlay window (floating companion)
- Room (local storage), WorkManager / AlarmManager (reminders)
- On-device LLM (no cloud)
