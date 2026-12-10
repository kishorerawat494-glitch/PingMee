# PingMee physical-device QA sign-off

Candidate: Build 106 (0.13.77). This is an unexecuted checklist, not release approval. See [Staging and cutover](STAGING-AND-CUTOVER.md). Do not deploy to production, generate a final signed release from this checklist.

| Track | Candidate commit / APK fingerprint | Device / Android / locale | Staging alias | Tester / date | Overall |
| --- | --- | --- | --- | --- | --- |
| A · isolated `com.pingmee.app.voiceqa` | — | — | — | — | NOT RUN |
| B · signed in-place Build 105 → Transitional Bridge → Native QA | — | — | — | — | NOT RUN |

PASS means the expected result was observed on the recorded device with evidence. FAIL means an observed mismatch; attach reproduction steps and a sanitized log or screenshot. NOT RUN means incomplete or blocked; note why. Debug builds, JVM/Node tests and instrumentation compilation do not count as physical QA. Never collect auth tokens, API keys, production records, raw mic recordings or identifiable data as evidence.

## Track A · isolated staging

Configure an isolated staging Supabase project and test account as described in the runbook. Check project and package before running. Use synthetic tasks and record exact locale, Android version and time zone. Use only a controlled staging fault fixture, never the live endpoint.

| ID | Procedure and expected result | Status | Evidence / notes |
| --- | --- | --- | --- |
| A01 | Verify staging host and `/functions/v1/pingmee-gemini-live-v2`. A valid same-owner structured request opens the configured Gemini 4 Live session; legacy reminder payloads are rejected before quota or mint. Record redacted status/model only. | NOT RUN | — |
| A02 | In English, Hindi/Hinglish, Arabic and Japanese, speak one complete reminder and a two-task request. Verify recognized input, saved titles, dates/times, one row per requested task and natural confirmation. Do not infer support for all languages from these samples. | NOT RUN | — |
| A03 | Give an ambiguous reminder, then answer the follow-up. Verify no premature save, only the necessary clarification and one save afterward. Include a relative-time case around local midnight. | NOT RUN | — |
| A04 | For an idle test account, capture counters before mint and after settlement. Success settles one allocation, leaves no pending hold, and a duplicate settlement does not charge twice. | NOT RUN | — |
| A05 | Induce staging upstream 429, 502 and timeout separately. Verify no permanent usage charge and that holds release according to policy. Mark individual cases NOT RUN if a controlled fixture is unavailable. | NOT RUN | — |
| A06 | Disable networking, open Speak, then restore networking and tap Retry. Verify a localized error, enabled Retry, no offline/legacy route, no save during failure, and successful recovery without duplicate tasks. | NOT RUN | — |
| A07 | Run `connectedDebugAndroidTest` from the runbook. Capture the test XML. Verify native launch without the WebView asset, all required navigation destinations and Arabic RTL across recreation. | NOT RUN | — |

A07 is a separate, network-independent instrumentation run without `supabase.properties`, not a call to the staging endpoint. See the runbook for the isolated test commands.

## Track B · production-package native debug on a clean test device

Use a dedicated test device and account. Record package, version, certificate fingerprint and APK SHA-256. Do not uninstall a differently signed build or clear existing data. No transitional upgrade is required; this track tests fresh native installs and does not certify signed Build 105 upgrades or legacy DOM migration. Seed distinct tasks, To-do items, notes, expenses, habit check-ins and focus sessions. Record before/after evidence around relaunch and account changes.

| ID | Procedure and expected result | Status | Evidence / notes |
| --- | --- | --- | --- |
| B01 | Record native debug artifact metadata. Verify clean install and launch, no WebView attached, and no HTML assets in the APK. | NOT RUN | — |
| B02 | Compare reminder IDs, due times, alarm modes and completion. Edit an active reminder; verify no duplicate alarm. Create two distinct same-minute reminders; both remain present. | NOT RUN | — |
| B03 | Compare To-do list/item IDs, order, checked state and counts. Edit/check an item and recreate the Activity; verify persistence. | NOT RUN | — |
| B04 | Compare notes IDs, timestamps, text and pins. Search, edit and delete; reconnect and confirm replay is acknowledged without resurrecting deletes or creating duplicates. | NOT RUN | — |
| B05 | Compare expense IDs, dates, amounts, currencies, categories and totals. Filter across a month boundary, edit/delete and verify totals and replay after reconnect. | NOT RUN | — |
| B06 | Verify daily and weekly habit check-ins and streaks in the recorded timezone. Check in, recreate Activity and confirm persistence; archive one habit. | NOT RUN | — |
| B07 | Compare supported focus history. Start a short custom timer, rotate/background, pause/resume against a stopwatch, then confirm exactly one completion under the active account. | NOT RUN | — |
| B08 | Record exact-alarm, notification and full-screen grants. Lock the device with a scheduled exact alarm and record timing, sound, presentation and dismissal. Repeat with a permission withheld; do not equate swiping away with force-stop. | NOT RUN | — |
| B09 | Use two dedicated test accounts on controlled devices with FCM enabled. Assign from one account and verify one background notification to the correct recipient, sender, time and assignment. An unrelated account must see nothing. | NOT RUN | — |
| B10 | Upload a synthetic profile photo. Verify the right account's header and profile after reload; verify it does not appear after switching accounts. | NOT RUN | — |
| B11 | Select `العربية` while device language remains English. Check mirroring, editor, alarm UI and localized formatting. Recreate and cold-launch, verify persistence, then restore System Default. | NOT RUN | — |
| B12 | Switch to another QA account. Verify no utility data or pending replay from the first owner reaches the second; switch back and verify the original data is intact. | NOT RUN | — |

**Release decision: HOLD.** Leave production unchanged until both tracks have evidence-backed results and release review. Record blockers and fixes in `Latest Development`. Signing and production rollout remain separate approval steps.
