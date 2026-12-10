# PingMee — App Purpose, Working Flow & All Functions

> Historical reference. Current Android builds use native Compose only. See [the current cutover runbook](STAGING-AND-CUTOVER.md) for testing and release steps.

## 1. App Purpose & Use
**PingMee** ek voice-first personal reminder, daily planner, aur family sync app hai.
- **Core Idea:** User sirf bolta hai (*"Call Mum tomorrow at 8 pm"*), aur app natural language samajhkar exact time, alarm, aur reminder set kar deti hai.
- **Key Use Cases:**
  - **Voice-to-Reminder:** Natural speech se instant reminders aur alarms banana (Gemini Live + Android STT/TTS).
  - **Offline-Reliable Alarms:** Device alarms jo offline, Doze mode, aur phone reboot ke baad bhi reliable ring karte hain.
  - **Smart Planner & Habits:** Daily tasks, recurring schedules, aur icons ke saath structured planning.
  - **Family Sync & Pings:** Family members ko reminders assign karna aur live/push pings bhejna.
  - **Cloud Backup & Multi-Device Sync:** Supabase ke through encrypted account sync aur automatic backup.

---

## 2. How PingMee Works (End-to-End Flow)
1. **Voice Input (`feature/voice`):** User Speak Orb tap karta hai → `LiveVoice` / `GeminiSession` audio ya speech text capture karta hai → `GeminiReminderTurn` / `VoiceDraft` title, date, time, aur recurrence extract karta hai.
2. **Local Storage & Alarm Scheduling (`feature/reminder`):** Reminder `ReminderStore` (local SQLite/storage) me save hota hai → `AlertEngine` exact `AlarmManager` alarm schedule karta hai.
3. **Alarm Ringing (`feature/reminder/alarm`):** Time aane par `ReminderReceiver` trigger hota hai → `AlarmReminderActivity` / `DueReminderScreen` lock-screen par ring karta hai (`AlarmVoice` + `ReminderAlertText`).
4. **Cloud Sync & Backup (`backend/supabase` & `feature/reminder/backup`):** `ReminderBackupJob` background me `ReminderBackup` ke through Supabase se sync karta hai.
5. **Family Pings (`feature/family`):** `FamilyGateway` family members aur pings sync karta hai; incoming family alert par `FamilyAlarmReceiver` ring/notify karta hai.

---

## 3. Complete Module & Function Reference

### A. Android App (`android/app/src/main/java/com/remindai/mvp/`)

| Package | Class | Function / Responsibility |
|---|---|---|
| `feature/home` | `MainActivity` | Main app shell, navigation, OAuth callback intent handling, aur home UI orchestration. |
| `feature/auth` | `AuthGateway` | Supabase Sign-In, Google OAuth PKCE flow, session/token management, aur logout. |
| `feature/voice` | `GeminiSession` | Gemini Live WebSocket session lifecycle (connect, stream, reconnect). |
| `feature/voice` | `GeminiReminderTurn` | Gemini turn parsing — spoken input ko structured reminder fields me convert karta hai. |
| `feature/voice` | `LiveVoice` | Live voice interaction manager (mic input + live response). |
| `feature/voice` | `SoftSpeech` | Smooth TTS / speech output wrapper. |
| `feature/voice` | `SpeechLocaleRules` | Multi-language speech recognition & locale formatting rules. |
| `feature/voice` | `VoiceDraft` | Voice se bane unconfirmed reminder draft ka state model. |
| `feature/reminder/data` | `ReminderStore` | Local reminder CRUD storage aur persistence. |
| `feature/reminder/data` | `SmartPlanner` | Smart scheduling suggestions aur daily planner grouping. |
| `feature/reminder/data` | `PlanRules` | Free/Pro plan limits aur feature gating rules. |
| `feature/reminder/data` | `TaskIconSync` | Task categories ke hisaab se icons sync/map karta hai. |
| `feature/reminder/data` | `MarketDefaults` | Default regional/market settings. |
| `feature/reminder/data` | `NativeCopy` | Localized UI strings aur native copy helpers. |
| `feature/reminder/alarm` | `AlertEngine` | Core `AlarmManager` scheduling, cancellation, aur exact-alarm logic. |
| `feature/reminder/alarm` | `ReminderReceiver` | `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, aur alarm broadcasts handle karta hai. |
| `feature/reminder/alarm` | `AlarmReminderActivity` | Full-screen lock-screen alarm UI (`showWhenLocked`, `turnScreenOn`). |
| `feature/reminder/alarm` | `DueReminderScreen` | Due reminder snooze/dismiss/complete actions UI. |
| `feature/reminder/alarm` | `AlarmMode` | Alarm ringing modes (sound, vibrate, voice). |
| `feature/reminder/alarm` | `AlarmVoice` | Alarm ring hote waqt spoken voice alert. |
| `feature/reminder/alarm` | `AlarmCopyRules` | Alarm notification aur screen text formatting. |
| `feature/reminder/alarm` | `ReminderAlertText` | Reminder alert messages generate karta hai. |
| `feature/reminder/alarm` | `AlertDiagnostics` | Alarm permission aur delivery diagnostics. |
| `feature/reminder/backup` | `ReminderBackup` | Cloud backup/restore payload builder aur sync logic. |
| `feature/reminder/backup` | `ReminderBackupJob` | Background `JobService` jo periodic cloud backup chalata hai. |
| `feature/family/data` | `FamilyGateway` | Family group, invites, aur shared pings ke API calls. |
| `feature/family/alarm` | `FamilyAlarmReceiver` | Family ping alarms aur boot/timezone reschedule handle karta hai. |
| `ui` | `UiFeedback` | Toasts, snackbars, aur user feedback helpers. |

---

### B. Backend (`backend/`)
- **`backend/gateway/`**
  - `server.mjs`: HTTP + WebSocket server jo Android app ko Gemini Live se connect karta hai.
  - `live.mjs`: Gemini Live API streaming, audio/text turn handling, aur tool/function calls.
- **`backend/supabase/`**
  - `migrations/` (`001`–`004`): Classification rules, user profiles/plans/quota, reminders sync & sharing, utilities & habits tables + RLS.
  - `functions/reminder-assistant/`: Edge Function (`index.ts`, `core.mjs`, `live-adapter.mjs`, `live-translate.mjs`, `account-access.mjs`) jo AI assistant, translation, aur account access handle karti hai.
