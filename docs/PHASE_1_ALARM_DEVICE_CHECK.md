# Phase 1: personal alarm acceptance checks

Run on a signed build newer than Build 98. Use test reminders, not real appointments. Browser tests exercise the app's presentation and settings links; they do not deliver Android alarms.

| Case | Expected result |
| --- | --- |
| Notifications, Alarms & reminders and Full-screen alerts enabled; Alarm mode on; phone locked with screen off | Due alarm opens on the lock screen with Done and Snooze. The title is redacted until the device is unlocked; the type is not spoken while locked unless enabled by the user. |
| Normal app close plus airplane mode and battery saver, permissions enabled | A reminder saved on this phone fires without the server. Check separately with screen on and off. |
| Full-screen access off but notifications on | Saving reports the notification fallback and offers the full-screen settings shortcut. At the due time a notification is posted instead of a forced activity. |
| Alarm channel lowered or disabled | Lowered: save explains that full screen needs high priority. Disabled: save reports alerts are blocked and points to the channel. |
| Exact-alarm access off, notifications on | Saved with possible delay; Android Settings can re-enable on-time alarms. Grant access and confirm rescheduling. |
| Tap Done on the due screen or notification | Current notification and pending repeats stop. A recurring reminder keeps its next scheduled occurrence. Double-tap or an old notification action must not affect the next occurrence. |
| Tap Snooze 10 min | Current alert and repeats stop. One new alert is scheduled for 10 minutes later, subject to Android timing permissions. Repeated taps or a stale action must not create duplicates. |
| Two alarms due close together, then return to app | The visible popup is for a valid current occurrence. The earlier reminder is still independently actionable from its notification. The app remains in Recents. |
| Restart phone, unlock once before due | Upcoming personal reminder is re-armed. This does not claim Direct Boot coverage before the first unlock. |

Phone powered off and Android force-stop are outside normal app-closed behavior. This phase does not change Family push or recipient alerts.
