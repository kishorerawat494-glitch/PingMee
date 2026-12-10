# PingMee staging, signed upgrade and production cutover

Build 106 (0.13.77) launches native Compose in debug and release. The product owner confirmed there are no active external Build 105 installations to migrate. No production backend deployment, signed AAB or distribution is authorized by this runbook. The prerequisite for online voice remains a separately deployed and verified strict `pingmee-gemini-live-v2` with quota SQL in the target project.

## 1. Isolated Supabase staging

Provision a **separate staging project** with test users and the app's current Auth, database/RPC/RLS and Realtime prerequisites where required. Use synthetic records and configure any staging-only mail/OAuth callbacks explicitly; email test sign-in suffices for initial voice QA. Do not copy live data or use production credentials. Use the project reference shown in the staging dashboard, and an authorized Supabase CLI session. The SQL must run against staging, not merely a local or implicitly linked project.

From the repository root, enter the verified staging reference at the prompt. The block applies only the two voice scripts; it is not a general project bootstrap.

```bash
(
  set -euo pipefail
  read -r -p 'Verified staging Supabase project ref: ' STAGE_REF
  [[ "$STAGE_REF" =~ ^[a-z0-9]{20}$ && "$STAGE_REF" != jqaxymcmurmrfxzcezfv ]] ||
    { echo 'Not a valid separate staging reference' >&2; exit 1; }
  cd backend
  supabase db query --remote="$STAGE_REF" --file supabase/setup/gemini-usage.sql
  supabase db query --remote="$STAGE_REF" --file supabase/setup/gemini-live-quota.sql
  supabase db query --remote="$STAGE_REF" --read-only "
    select p.proname, r.rolname, has_function_privilege(r.oid,p.oid,'EXECUTE') as can_execute
    from pg_proc p join pg_namespace n on n.oid=p.pronamespace
    cross join pg_roles r
    where n.nspname='public'
      and p.proname in ('pingmee_begin_gemini_live','pingmee_settle_gemini_live')
      and r.rolname in ('service_role','anon','authenticated')
    order by 1,2;"
)
```

Expect exactly six rows: both RPCs are executable by `service_role` only. Stop on any mismatch. Use Supabase CLI v3 for `db query --remote`. If unavailable, select the verified **staging** project in Dashboard → SQL Editor and run the full contents of `gemini-usage.sql` first, then `gemini-live-quota.sql`; run the same verification query. A failing SQL execution must not be treated as a deploy gate pass.

In the **staging** Dashboard → Edge Function Secrets, set `GEMINI_API_KEY` from a staging Gemini project entitled to use the model. Do not upload it in the APK, repository, screenshots or logs. The hosted runtime provides `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` to the function. Then deploy only the versioned strict function, `pingmee-gemini-live-v2`, from the repository root:

```bash
(
  set -euo pipefail
  read -r -p 'Verified staging Supabase project ref: ' STAGE_REF
  [[ "$STAGE_REF" =~ ^[a-z0-9]{20}$ && "$STAGE_REF" != jqaxymcmurmrfxzcezfv ]] ||
    { echo 'Not a valid separate staging reference' >&2; exit 1; }
  cd backend
  supabase functions deploy pingmee-gemini-live-v2 --project-ref "$STAGE_REF" --use-api
  supabase functions list --project-ref "$STAGE_REF"
)
```

The v2 entrypoint reuses the hardened core and quota modules without duplicating them. Do not deploy all functions or individually deploy the unversioned slug from this checkout. The existing hosted `pingmee-gemini-live` must retain its Build 105 behavior. Do not use `--prune` or turn off JWT verification as a troubleshooting shortcut. Check the version in the staging dashboard. For staging smoke, target `/functions/v1/pingmee-gemini-live-v2`: a signed-out request is denied, a signed-in request using another owner is denied, old reminder payload without `protocol: "structured-v1"` is rejected, and valid same-owner structured requests mint a token for `gemini-4-live` and can open a live session. Record response status and model only, never credentials, token payloads or real transcripts. Finish a scripted reminder on a device to verify actual provider entitlement and tool response behavior. Verify begin/settle and refund in tests; any additional negative provider test should use controlled staging instrumentation, not disable the shared service. No real-device pass is inferred from mocked tests.

References: [Supabase CLI v3](https://supabase.com/docs/guides/local-development/cli/migrating-to-v3), [Edge Function deployment](https://supabase.com/docs/guides/functions/deploy), [Edge Function secrets](https://supabase.com/docs/guides/functions/secrets).

## 2. Physical QA: two distinct tracks

### Track A: isolated `com.pingmee.app.voiceqa`

Use a disposable checkout: both `android/app/google-services.json` and `config/private/google-services.json` must be absent. Do not remove them from the canonical project; Gradle copies the latter into the app if it exists. In that checkout only, provide a nontracked `android/app/src/main/assets/supabase.properties` using the verified staging URL and its **publishable** key. The format is `url=https://<staging-ref>.supabase.co` and `publishableKey=sb_publishable_...` on separate lines. Never use a service-role key. Set `STAGE_REF` to the same staging reference and use JDK 17 + Android SDK 36:

```bash
(
  set -euo pipefail
  : "${STAGE_REF:?Set to the verified staging project reference}"
  cd android
  ./gradlew -PpingmeeVoiceStageRef="$STAGE_REF" \
    :app:assembleDebug :app:testDebugUnitTest
)
```

For the resulting APK set `APK` to its path and run:

```bash
(
  set -euo pipefail
  : "${APK:?Set to the voice QA APK path}"
  test "$(apkanalyzer manifest application-id "$APK")" = com.pingmee.app.voiceqa
  unzip -Z1 "$APK" | awk 'tolower($0) ~ /^assets\/.*\.(html?|xhtml)$/ {found=1} END {exit found?1:0}'
  apksigner verify --print-certs "$APK"
  adb install -r "$APK"
)
```

Use a plugged-in test device and record hosted staging evidence in [PHYSICAL-QA-SIGNOFF.md](PHYSICAL-QA-SIGNOFF.md). Do not confuse this different application ID/sandbox with an in-place upgrade. Firebase push is not enabled in this staging variant; check it separately on Track B. For everything available on this track, rotate, background and relaunch during an action; switch between two staging accounts while a request is pending and make sure the old account's result cannot appear or write under the new account.

### Network-independent Compose smoke suite

Use a separate disposable checkout with **no** `supabase.properties` app asset and no Firebase configuration. Use a dedicated physical QA device/profile, without an existing signed release installed under the default package. These tests never sign in or clear storage and are not a substitute for the hosted staging track.

```bash
cd android
adb devices -l
./gradlew :app:compileDebugAndroidTestKotlin
./gradlew :app:connectedDebugAndroidTest
```

Archive the instrumentation XML and record device/API evidence in the sign-off. The same tests can use the isolated package suffix through `-PpingmeeVoiceStageRef`, but only with the cloud credentials/config asset absent.

### Track B: production-package native test candidate, no bridge upgrade

1. Start on a spare phone or emulator without installed PingMee, using a dedicated synthetic test account. Build `:app:assembleDebug` without a staging ref to get `com.pingmee.app`. Supply only the verified mobile publishable Supabase configuration when testing login/sync, and the matching Firebase client config for FCM checks. A debug build is debug-signed and cannot normally update a release-signed installation of the same package. Do not uninstall or clear existing test data to work around a signing mismatch.
2. Record package, versionCode, SHA-256 and signing certificate; confirm no HTML assets. Check login/restore, local use, logout and isolation. Seed fresh test records in each utility. No transitional WebView is required; any existing complete owner-bound handoff can still be read, but unexported legacy WebView DOM data is not imported.
3. If a same-package upgrade is tested later on a controlled fixture, compare the signing identity and require an increasing version code. Verify retained SQLite reminders and alarms separately. Do not infer signed upgrade, data migration or cloud sync from successful compilation.

| Area | Verify and capture |
| --- | --- |
| Reminders | Create/edit/done/snooze/delete, same-time different tasks, restart/rotation, switch timezone/date format, offline manual edit then two-device convergence. No owner leakage, duplicate notification or alarm on a deleted item. |
| To-do | Add/complete/reopen/delete, relaunch and confirm checked states persist; change account during writes and verify isolation. |
| Notes | Original IDs/timestamps/items and pin state preserved; search, edit, delete; queue notes while offline, then reconnect and restart; cloud restoration cannot resurrect deletes or overwrite pending edits. |
| Expenses | IDs/timestamps, categories, currencies and dates persist after relaunch; add/edit/delete, month/category filters and exact totals; offline changes replay once after reconnect; no wrong-owner result. |
| Habits | IDs/history persist after relaunch; daily/weekly check-ins and streak boundaries across a day/week rollover in device time zone; edit/archive/delete; repeat operation after restart. |
| Focus | Preset/custom duration; start/pause/resume/reset; rotation and background do not drift against independent elapsed time; finish once and persist one owner-bound session. Verify completion behavior on locked/backgrounded device separately. |
| Live Voice | Clear and ambiguous relative time; single/batch tasks, duplicate tool messages, restricted existing-task changes, language/code-switch, interruption, disconnect and Retry. No false “saved”, double write, or old text contract on the strict endpoint. Check mic return/lifecycle and app language hint. |
| Alarms and widgets | Exact alarm and full-screen permission allowed/denied; locked screen, background, reboot and timezone change; distinguish force-stop limitations from ordinary background. Confirm permitted alarm sound, snooze/done, correct widget tap and actual alarm delivery after edit. |
| Family Push | Two accounts/devices in same Family; assign and receive exactly once, including when recipient app is backgrounded/locked; validate unauthorized account sees nothing, and a valid notification opens correct task. |
| Arabic RTL | Arabic app language with an English device, and System Default with an Arabic device. Check nav/cards/sheets, keyboard/date/time, notification/widget text and bidi content; switch back and check language survives restart. |

Record PASS / FAIL / NOT RUN with test ID, build hash/version, sanitized log/path and device/OS. Cover Android 8/12 for older app-language/device behavior, and 13+/latest for per-app locale, notifications and alarm permissions; do not report untested API levels as passed.

## 3. Production gate and rollback (future approval only)

1. Freeze the tested commit, APK hash, signer, exact SQL and Edge Function revision. Require automated and physical QA evidence for the features to be released. Before building a signed Play AAB, confirm the release configuration, quota RPC grants and strict v2 deployment against the intended project. Missing v2 is a voice blocker, not a reason to fall back to the original slug.
2. After separate approval, apply the additive quota SQL, deploy only `pingmee-gemini-live-v2` and verify it end to end. Do not overwrite or remove the existing unversioned Edge Function as part of a client cutover.
3. On failure, halt distribution. Restore a previously tested compatible v2 deployment or ship a higher-version native fix signed with the same app signing identity. Preserve user data, outbox and additive quota schema; never treat dropping data or restoring the WebView as a routine rollback.
