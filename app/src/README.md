# PingMee Android App Source

Canonical workspace rules live in [RULE.md](../../RULE.md) and [AGENTS.md](../../AGENTS.md). Version metadata (`VERSION_CODE` and `VERSION_NAME`, currently Build 132 / `0.13.103`) is sourced exclusively from [version.properties](../../version.properties).

## Architecture

- **UI**: Native Jetpack Compose (Material 3) under `app/src/main/java/com/pingmee/app/ui/`.
- **Persistence**: Local Room database (schema v3, exported to `app/schemas/`), supporting offline-first personal reminders, quick notes, and utilities.
- **Alarms & Speech**: `alarm/` handles exact/fallback scheduling, `AlarmAlertActivity`, TTS playback (`TtsEngine`), and boot rescheduling (`BootReceiver`). `speak/` integrates optional live voice reminders via Supabase Edge Functions (`pingmee-gemini-live-v2`).
- **Sync & Family**: `data/` handles Supabase Auth, Family sharing, FCM push intake (`PingMeeMessagingService`), and Cloudflare R2 media via `pingmee-media-url`.
- **Identity & Compatibility**: Application ID and Kotlin package are `com.pingmee.app`. The launcher `<activity-alias>` keeps the name `com.remindai.mvp.MainActivity` for in-place launcher compatibility with earlier installs.

## Localization & Resources

- Android string resources live in `app/src/main/res/values*/` across 13 locales (`values` plus `ar`, `de`, `es`, `fr`, `hi`, `in`, `it`, `ja`, `ko`, `pt`, `ru`, `ta`). Theme resources live in `values/themes.xml` and `values-night/themes.xml`.
- Validate XML integrity, placeholders, plurals, and UTF-8 mojibake with:
  ```bash
  node scripts/validate_localization.mjs
  ```

## Backend & Verification

- Supabase Edge Functions and migrations live under `supabase/functions/` and `supabase/migrations/`. Run Edge Function tests with `node --test supabase/functions/**/*.test.mjs` (or explicit per-directory globs on Windows).
- Build and test Android from a clean `%TEMP%` copy (see `RULE.md` to avoid Google Drive lock interference) with JDK 21 and Android SDK 36:
  ```bash
  ./gradlew.bat :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
  ```
- Push changes from Drive to GitHub `main` only via `Push-PingMee.bat`. Never commit secrets (`supabase.properties`, `google-services.json`, keystores, `.env`, or PATs).
