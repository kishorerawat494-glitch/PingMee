# PingMee offline Android build

> Historical reference. Current Android builds use native Compose only. See [the current cutover runbook](STAGING-AND-CUTOVER.md) for testing and release steps.

The manifest deliberately omits INTERNET and the WebView blocks network loads. Android schedules reminders locally. Google login, device sync, Gemini, and signed-in personalized speech are not enabled in this build. The gateway, Supabase setup, and related network documents describe a separate, parked integration and are not production instructions for this build.

- "Saved" means the task was stored. The save result independently reports Android’s scheduling outcome: alarm-clock, exact, inexact, blocked, or failed. Scheduling does not prove delivery.
- If an old one-time reminder misses the catch-up window, it appears under Missed. A recurring reminder moves to the next valid occurrence rather than sending a backlog of late alerts.
- Voice input needs an available on-device Android recognizer (Android 12+). The bundled spoken alerts do not require the recognizer. If an installed language pack is unavailable for capture, type the task instead.
- Preview uses a short, single clip. Reminder playback and follow-up intervals are separate. Android power-saving and interruption settings can affect delivery and sound.
- Before distributing a release, verify an exact Alarm-mode reminder, a normal reminder, an ordinary close, reboot/upgrade, Done/Snooze, no permission, and the lock-screen behavior across real devices. Include Battery Saver ON and internet OFF in the matrix. Android's diagnostics record whether the notification was posted, not whether anyone heard it.
- A local QA APK is not the signed Play release. Verify bundle signing and applicable Play Console declarations before attempting publication.
