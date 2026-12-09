# PingMee — Development, Impact & Deployment Log

---

## v0.13.70 / Build 99 candidate
- Includes Phase 1 personal alarm changes.
- Phase 2, local delivery: synced Family reminders use the alarm channel and open the matching task. Background delivery gates remain in the release checklist.
- No production database or Firebase changes in this build.

## Unreleased: Phase 1 personal lock-screen alerts
- Keep the alarm screen in a separate Android task and refresh it for each valid occurrence.
- Show the notification fallback and appropriate settings link when full-screen access or channel priority is insufficient.
- Bind Done and Snooze to one occurrence, cancel old reminder retries before the next occurrence, and protect reminder details on the locked screen.
- [Real-device acceptance matrix](../docs/PHASE_1_ALARM_DEVICE_CHECK.md); Family delivery is unchanged.

## Unreleased: Alarm defaults and Family/Profile UI
- New personal reminders start in Alarm mode; existing selections and events are not migrated.
- Explain the lock-screen notification fallback. Add members is visible to owners from the Family list; Manage account is visually smaller.
- See [release checklist](../docs/RELEASE_CHECKLIST.md) for device tests and deployment gates.

---

## 1. Auth, Account & Profile
- **Changes Made:**
  - Added Forgot Password flow (`AuthGateway.forgotPassword()`, `UiBridge.forgotPassword()`, `#accountForgot`).
  - Kept Google Sign-In (`#continueGoogle`) always visible in Auth UI.
  - Upgraded `Manage account` (`#manageAccountForm`) with Full Name, Email (read-only), Phone, Country, Time zone (read-only), Save toast, Sign Out, and Delete Account.
  - Synced `AuthGateway.saveProfileDetails()` to both `auth.users.user_metadata` and `public.pingmee_profiles`.
  - Fixed `window.accountResult` to close the sheet and redirect to `Home` immediately after login.
- **Impact:** Users can recover passwords, manage profile details in one place, see instant save feedback, and land directly on Home after signing in.
- **Deploy / Sync Steps:**
  - Rebuild Android APK from `app/` so Java (`AuthGateway.java`, `MainActivity.java`) and `interface.html` updates take effect.
  - *(Optional)* Enable Google OAuth credentials in **Supabase Dashboard → Authentication → Providers → Google**.
  - *(Optional)* Configure **Resend Custom SMTP** in **Supabase Dashboard → Project Settings → Authentication → SMTP Settings** for reliable OTP/recovery emails.

---

## 2. Gemini 4 Live Primary Speak Orb
- **Changes Made:**
  - Wired bottom Speak Orb (`#addBtn`) to `MainActivity.startLive("reminder", "")` and `LiveVoice.java` (`submit_reminder_turn` tool call/response) for signed-in users.
  - Updated `pingmee-gemini-live/handler.mjs` to use the **`Aoede`** HD voice and a warm, multilingual conversational prompt.
  - Added continuous on-device fallback (`MAX_VOICE_SILENCE_RETRIES = 4`) for signed-out/offline mode.
- **Impact:** Signed-in users get natural, human-like multilingual voice responses in their spoken language; signed-out/offline users retain continuous voice-to-task capture.
- **Deploy / Sync Steps:**
  - **Deploy Edge Function:** Run `npx supabase functions deploy pingmee-gemini-live --project-ref <YOUR_PROJECT_REF>` from `app/` (no APK rebuild needed for prompt/voice changes in `handler.mjs`).
  - Ensure `GEMINI_API_KEY` secret is set in **Supabase Dashboard → Edge Functions → Secrets**.

---

## 3. Onboarding, App Tour & Typography
- **Changes Made:**
  - Redesigned Stage 1 Welcome USP (`"Speak once. Never forget."`) with 3-tier CTA (`Show me how`, `Continue as guest`, `Already have an account? Sign in`).
  - Fixed App Tour sequence to `[1, 5, 3, 4]` (removed forced mid-tour login) and added `"How to use PingMee"` guide in Profile.
  - Moved Light/Dark toggle (`#themeToggle`) to top bar (`#topTools`) and removed `Appearance` card from Profile Settings.
  - Bundled offline `Fraunces` + `Plus Jakarta Sans` `.woff2` fonts in `fonts.css`.
- **Impact:** Consistent typography across Browser Preview HTML and Android WebView APK (`setBlockNetworkLoads(true)`), cleaner first-run onboarding, and 1-tap theme switching.
- **Deploy / Sync Steps:**
  - Included automatically in `app/app/src/main/assets/interface.html` and `PingMee_v0.13.9_Browser_Preview.html` — rebuild APK to ship.

---

## 4. Modular Utilities (`assets_src/js/features/`) & Relational SQL
- **Changes Made:**
  - Added login-gated Utilities Hub (`Add task | New event | Utilities` inline on Home) with locked consistent sheet height (`min(78dvh, 620px)`).
  - Built `calculator.js` (Compact Math + Bidirectional Currency with silent live FX + Bidirectional Unit Converter), `expense.js` (1-line smart parse, auto-category, custom categories, monthly budget), `timer.js` (Deep-Focus `168px` circular ring + category tags), `habits.js` (task-driven + Family `received` tasks), and `notes.js`.
  - Created `004_utilities_and_habits.sql` (`expense_categories`, `expense_category_rules`, `expenses` with `trg_expenses_auto_category`, `expense_budgets`, `focus_sessions`, `quick_notes`, RLS, and `habit_focus_summary` view) and wired `AuthGateway.syncUtility()`.
- **Impact:** Signed-in users get a full personal productivity suite with automatic server-side expense categorization and per-user RLS isolation.
- **Deploy / Sync Steps:**
  - **Run SQL:** Execute `backend/supabase/migrations/004_utilities_and_habits.sql` in **Supabase Dashboard → SQL Editor** *(already run)*.
  - **APK:** Rebuild APK from `app/` to enable `AuthGateway.syncUtility()`.

---

## 5. 2026-12-07 — PingMee v0.13.54 (Android test APK)
- **App:** Owner-scoped profile read/save, 79 remotely served task icons with bundled offline fallback, and consent-based reminder/event backup. Android retries pending backup silently when connectivity returns; reinstall restore into an empty local store is supported.
- **Backend deployed:** Icon catalog, owner-only reminder backup RPCs, and `pingmee-gemini-live` v4 (Aoede and multilingual prompt, JWT required). Profile fields use `pingmee_profiles` as the canonical cloud record. Gemini guest access and branded Auth SMTP templates were not enabled.
- **Family:** Assignment, Task Info attribution and Done are implemented; the recipient fetches assignments when the app resumes. Closed-app push is not included in this APK.
- **Verified:** Version 83, same Android signing key, exact root HTML preview, Drive checksum, and Family/backup UI tests. Real two-device delivery, reconnect while closed, reinstall restore, and signed-in voice are pending.
- **APK:** PingMee_0.13.54_Android.apk. Install over v0.13.53 without uninstalling; enable backup before clearing app data.

---

## 6. 2026-12-07 — Android package migration (source and internal test only)
- **Source:** Android application ID changed to `com.pingmee.app`. Internal Java namespace remains unchanged. Browser auth callback is now `com.pingmee.app://auth/callback`; app-specific alarm actions also use the new ID.
- **Verified:** Android compilation/signature, APK manifest and launch component, callback routing, and unchanged browser preview in the package.
- **Release:** No new APK published. v0.13.54 remains available under the old ID. Confirm Backed up in the old app before installing a later new-ID APK as a separate app.
- **Pending:** Register the Android app as `com.pingmee.app` in the existing Firebase project `pingmee-d2876`; add the new callback in Supabase Auth without removing the old callback during transition. No Family push, Firebase, or Supabase configuration changed by this package migration.

---

## 7. 2026-12-07 — Firebase registration and Android SDK wiring
- **Verified:** Firebase project `pingmee-d2876` has a registered Android app `com.pingmee.app`. Its Android client config was checked and moved to the app module.
- **Source:** Google Services Gradle plugin 4.6.0 and Firebase BoM 35.2.0 / Messaging dependency. Messaging auto-init and analytics collection are off until the Family integration is ready.
- **Checks:** Groovy syntax and standalone Android build passed. Full Firebase Gradle sync could not be run to completion because this environment could not reach the Android Gradle plugin repository. The standalone build does not contain Firebase dependencies.
- **Still pending:** FCM device registration and message receiver, server-side sender credentials, and a two-phone closed-app assignment and no-tap due reminder test. No FCM-enabled APK or production push was released.

## 0.13.73 / Build 102 (candidate)

- Port the reviewed Login, compact Profile, Family, regional settings, and Smart rescheduling flows to the modular Android UI.
- Default to 12-hour display while retaining a user's explicit 24-hour preference. Reminder scheduling instants are unchanged.
- Use Android's document picker and private, per-account profile photo storage. Changing or removing a photo does not clear unsaved profile fields.
- Add owner-controlled, non-expiring family codes with rotation and rate-limited redemption. Older clients retain their existing invite path.
- Fit cards and their actions to the available screen width without side overflow.

The additive migration 005 is required before releasing this build. It does not need an application-server secret or publish a photo bucket. Do not replace the signed Build 101 with the unsigned compile-check output.

## 0.13.74 / Build 103 candidate

- Match the reviewed mobile login, account creation and verification-code layouts. Real authentication is unchanged; demo sign-in stays in the standalone HTML.

- Include the responsive Family styles in the Android bundle, not just the browser preview. The Family screen is full-height with a compact refresh action, width-aware group cards, Received/Sent tabs, and collapsible notifications.
- Distinguish same-name families while displaying each real group only once. Existing invite codes, members, and the backend contract are unchanged.
