# PingMee native migration, Build 105 baseline

> Historical reference. Current Android builds use native Compose only. See [the current cutover runbook](STAGING-AND-CUTOVER.md) for testing and release steps.

Base: fcad15c5d0b5209cb098f4a1ade3108009ac1175, com.pingmee.app, Java 17,
compile/target SDK 36, min SDK 26. The migration uses one source tree. No
production deployment, schema migration, public push, version bump or signed
production APK is implied by this work.

## Phase 1: Live session endpoint

- backend/supabase/functions/pingmee-gemini-live/index.ts starts the Edge handler.
- core.mjs verifies JWT/account and calls the existing quota RPC before minting
  a v1beta ephemeral token with one use, 60-second session-start expiry and
  10-minute overall expiry. The Android setup and token constraint are the same
  object. The server does not receive microphone bytes.
- Existing APK requests still get the old tool contract/translation model.
  Structured reminder requests identify protocol structured-v1. Model names,
  modes and user-selectable voices are allowlisted. Device IANA timezone is
  validated, with current time represented from the server clock in that zone.
  The app locale is a hint only, not a forced spoken language.
- core.test.mjs proves request/response and failure contracts without sending
  production model requests. Nothing here proves model entitlement or a 70+
  language recognition accuracy target on real audio.

## Phase 2: Native voice actions

- GeminiSession.java requests and verifies structured session setup. LiveVoice.java
  still uses native AudioRecord/AudioTrack, echo cancellation, cancellation,
  barge-in, auth, consent and short-lived tokens. It publishes typed callbacks
  and dispatches tools without blocking the audio reader.
- StructuredVoicePlan.java validates tool payloads, timezone, DST fold/gap,
  task count (1–6), allowed values, future time and duplicate keys. It permits
  direct save only when the instruction and timing can be checked against the
  speech evidence; unverified or ambiguous proposals are shown for review.
- StructuredVoiceActions.java uses a bound ReminderStore without changing
  schema v9. It reports local save separately from OS alarm scheduling.
  Existing-task changes show the exact target and require user approval; ambiguous
  names are not changed. Revision/owner checks run again at commit.
- Native result and undo use the same existing database and alarm coordinator.
  Existing offline speech and opt-in online text code remain separate paths.
  Device speech may not be present on all Android versions/devices; typed entry
  remains available. Real ASR and provider frame ordering still require testing.

## Phase 3: Compose Android UI

- android/app/build.gradle enables Kotlin 2.1.21, Compose BOM, Material 3,
  Navigation, Lifecycle and activity integration while retaining Java 17.
- MainActivity uses the same launcher identity, auth callback, permission,
  alarm, widget, and sync lifecycles. NativeRoot.kt installs a Compose NavHost
  before the WebView setup and returns from that branch.
- Kotlin UI covers Today/Upcoming/Completed, editor, Speak, Settings and Family;
  task CRUD, calendar/time selection, swipe actions, cloud sync, group assignment
  and sign-in use actual existing engine/gateways, not sample data.
- Run the native debug migration variant with:
  cd android
  ./gradlew -PpingmeeNativeUi=true assembleDebug testDebugUnitTest
- The native debug variant packages no interface.html. The release variant is
  disabled for that flag, and the existing release path has not been changed
  over. The transitional Java source still contains WebView/UiBridge for the
  old supported entry. Do not confuse a native preview build with removal of
  the production legacy code.
- Release cutover requires feature parity and upgrade verification: migrated
  WebView utility data, Planner/events, profile photo and account-deletion UI,
  smart rescheduling and app tour, notification/permission states, widget taps,
  Family push, live refresh from two devices, login and data isolation, and
  same package + signing certificate. Keep the signed release unchanged until
  these are verified. Do not uninstall an existing signed install just to try
  a locally debug-signed package.

## Phase 4: Android localization

- Android resources include default English plus Hindi, Russian, French,
  Italian, Portuguese, Spanish, German, Arabic, Japanese, Korean, Indonesian.
  Android uses values-in for Indonesian resources and id in locales_config.xml.
- Settings offers System default and the 12 language autonyms. AppCompat
  stores per-app languages before Android 13; Android 13+ exposes them in
  system App Languages. The localized context also serves alarms and widgets.
- Compose text uses resources; server/user-provided titles, transcript and
  model replies remain as provided. UI controls and status resources use
  localized weekday/date/time and preserve the device's 12/24-hour preference.
- Verify locale parity with python3 android/tools/verify-native-locales.py.
  Plurals/format placeholders and RTL configuration are validated structurally;
  physical-phone layout, fonts, line breaks, switch persistence and spoken
  language output still need runtime checks.

## Verification gates

- node --test backend/supabase/functions/{pingmee-gemini-live,reminder-assistant}/*.test.mjs backend/gateway/*.test.mjs
- python3 android/tools/test-java-pure.py
- android/qa/StructuredVoicePlanSmoke.java tests wire validation, same-time
  different tasks, limits, transcript evidence, DST and ledger replay.
- python3 android/tools/build-ui.py --check verifies the unchanged transitional
  bundle remains reproducible for the legacy build.
- Compare the DB helper and AlertEngine against the Build 105 baseline; no
  migration or core engine edits are expected. DueReminderScreen resource calls
  are changed for localization, not alarm timing.
- Before live cutover verify the Supabase staging deployment and token/model
  behavior against a real test account and physical devices.

## Follow-on: native Planner and account controls

- Home opens the Compose Planner with upcoming reminders and events. Events
  use the existing owner-bound reminder database, recurrence anchor, and alarm
  scheduler. Birthday/anniversary/other types, one-time/yearly recurrence and
  on-day/1/3/7-day notice are supported without changing the DB schema.
- Settings uses the existing private ProfilePhoto client and Android document
  picker to load, resize, upload or remove photos. Stale owner/session results
  are dropped. Account deletion requests and status use the existing authenticated
  request-only backend; a receipt is never presented as completed deletion.
- Legacy app delivery remains active. Planner currently covers upcoming events
  and basic create/edit/delete; past-event history and remaining legacy extras
  still need parity review. No signed cutover, photo round trip, deletion request,
  or on-device scheduling verification is implied by the debug build.

## Follow-on: safe utility handoff and schedule tools

- A **transitional legacy build**, launched under the existing Android signing
  identity, is required before the native cutover. Its bundled UI checkpoints
  only the current validated owner and lease, through AuthGateway's existing
  encrypted local storage. No migration WebView is started in native Compose.
- Checkpoints copy known expense, budget, note, to-do, focus and habit values
  without removing or editing DOM originals. Ownerless keys, guest data and
  another signed-in account never merge. Note/expense journals are preserved
  byte-for-byte but are not replayed by the current native checkpoint.
- Native To-do supports add, complete/reopen and delete with compare-and-set on
  the original account and session. It intentionally blocks until a valid
  checkpoint exists rather than creating an empty replacement. Legacy writes
  must not coexist with native edits on a production device: validate the
  bridge-to-native rollout and define a rollback/export workflow first.
- Native Planner adds past-event display for rows still stored in the current
  DB. It does not synthesize completed annual occurrences.
- Native rescheduling checks the existing 30-minute overlap and 14-day
  recurrence policy, shows a proposed time, and requires confirmation. The
  existing Java transaction rejects stale account/schedule versions and changed
  availability; approval updates the task and reschedules its Android alert.
- Native Settings opens a short real-action tour for Speak, Planner and Family.
  There is no mock transcript, automatic microphone start, or sample reminder.
- Still unverified: signed legacy-to-native upgrade/corruption recovery across
  device versions, focus completion alarms, note/expense offline replay and
  competing cloud snapshots, full utility parity, real voice and two devices.

### Isolated voice staging build

A separate test Supabase project with the same required auth and quota RPC is
needed. Deploy the structured function there, set the Gemini server secret there,
and build against that project's private Android publishable configuration.
Example command, with the actual staging project reference substituted:
`./gradlew -PpingmeeNativeUi=true -PpingmeeVoiceStageRef=<staging-ref> assembleDebug`.
The debug APK has a separate `.voiceqa` application ID. The app refuses to use
an auth configuration pointing anywhere but that explicitly selected staging
host. This flag rejects the production Supabase project and a production
Firebase config, and cannot produce a release. Without the flag the original
production endpoint and application ID remain unchanged. An identifier in this
build flag is not an API key; don't include staging secrets in the repo.

## Hardening checkpoint

- Structured reminder sessions require `structured-v1`; old plain-text
  reminder sessions are rejected. Native and transitional voice controls use
  online structured capture only, with explicit Retry. Manual reminder creation
  is independent; persisted/device-scheduled reminders are not made online-only.
- Deploy `backend/supabase/setup/gemini-live-quota.sql` to staging before
  changing the Edge Function. Successful mints settle usage; failed mints
  release the success reservation but still count as rate-limited attempts.
  Public Build 105 still expects the legacy voice contract, so do not replace
  its live endpoint as an isolated change.
- Shared priority/zone boundary rules, typed account and voice status, typed
  picker inputs, and host-lifecycle cancellation replace the former implicit
  casts and text parsing. Reminder/alert metadata edits now use one lease-bound
  SQLite compare-and-set; Android scheduling is attempted post-commit and
  delivery failures/permission restrictions are still reported separately.
- The transitional WebView and owner-bound utility handoff are not part of
  voice fallback. The default release's native-only cutover and actual device,
  staging voice, and signed upgrade verification remain separate gates.
