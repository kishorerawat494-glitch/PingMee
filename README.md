# PingMee

A personal reminder for any individual

Voice-first reminder, planner, and personal productivity companion powered by Gemini Live.

## Repository Architecture

```text
PingMee/
├── android/            # Kotlin Compose UI with the existing Java 17 reminder, alarm and account engines
├── backend/
│   ├── gateway/        # Node.js Gemini Live WebSocket gateway (server.mjs, live.mjs, Dockerfile)
│   └── supabase/       # Database migrations, Edge Functions, and setup scripts
├── website/            # Public Play Store & OAuth verification pages (index, privacy, terms, delete-account)
├── config/
│   └── private/        # Sensitive signing/build configs (git-ignored, never commit)
├── docs/               # Architecture, API, and operational documentation
├── design/             # UI/UX assets and design references
├── changelog/          # Development logs and deployment notes
├── releases/           # Release artifacts and APK/AAB builds
├── .gitignore
└── README.md
```

## Local native debug build

Use JDK 17, Android SDK platform 36 and Build Tools 36.0.0:

```bash
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
```

All Android variants use native Compose. Neither debug nor release packages HTML UI. Debug output is not a Play release. For backend configuration and device QA, see [the cutover runbook](docs/STAGING-AND-CUTOVER.md).

## Versioning & Release Build
- Version is managed in `android/version.properties` (`VERSION_CODE`, `VERSION_NAME`).
- Bump version: `./gradlew bumpVersion` (in `android/`), then build release: `./gradlew assembleRelease` (outputs `PingMee_<VERSION_NAME>_build<VERSION_CODE>_release.apk`).

- Official APK/AAB signing in CI runs `:app:testDebugUnitTest` and `:app:lintVitalRelease` before packaging and signing. If either fails, no release is signed.
- CI uploads the matching R8 mapping and its checksum next to the release artifact. Keep a private copy with each distributed release and use that mapping to deobfuscate its crash reports.
