# PingMee

Voice-first personal reminders, planning and productivity.

## Canonical development layout

```text
app/                       Native Kotlin + Jetpack Compose Android app
gradle/                    Gradle wrapper
build.gradle.kts           Android root build
settings.gradle.kts        Includes :app
version.properties         Android version source
backend/                   Existing backend source and SQL history
web/                       Website source (React/Vite)
docs/                      Existing documentation; older paths may be historical
changelog/                 Existing development history
.github/workflows/         Native QA and manual APK/AAB packaging
```

**Main** is the unified development branch. Android source is the exact native snapshot `081a8e893b814fd3bbd2b083f0abaf8e08a28c44` with only workflow routing changed. The website subtree is the exact production source snapshot `2854a3b544add3680540b13997cdfdb4ac4cea7f`, with no website edits. Cloudflare Pages production remains independently configured to `website/cloudflare-pages` until an explicit, verified hosting cutover. Build root `web`, command `npm run build`, output `dist`.

## Android

JDK 17, Android SDK 36, Build Tools 36.0.0. Run from the repository root:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Manual APK and AAB workflows use `main`. Android push QA is filtered to Android files and workflows. Website-only changes do not trigger Android packaging. Native package build success does not establish device or Speak functional readiness.

## Legacy archive and backend caution

The previous main tree, including the old `android/`, legacy `website/` and historical build scripts, is preserved at [archive/legacy-app-2026-12-13](https://github.com/kishorerawat494-glitch/PingMee/tree/archive/legacy-app-2026-12-13), commit `8b27a8330b1e5411874c6a47c8130271967a91ed`. Older utility logic and tests may be adapted after review. Do not restore the old app wholesale.

Existing backend files and migration history are retained without deploying anything. The live Supabase Speak V3 hotfix (including the 100 daily token admission cap) requires source reconciliation before any future backend deployment. Do not deploy stale repository functions over the live system. Do not commit credentials.

## Website

```bash
cd web
npm ci
npm run build
```

Keep the live Cloudflare project, domain and deployment configuration intact until the hosting cutover is verified.
