# PingMee - current Android source

Use this root as the only working copy. Extract this ZIP into a new folder, not over an older checkout. The source version is in `app/build.gradle`. Older packages are archived and must not be merged into `app/src`.

- app/src/main holds the Android source. interface.html is the shared UI. Export it unchanged with `python3 tools/export-browser-preview.py path/to/preview.html`. Browser-only sample behavior is enabled only when the Android bridge is absent.
- app/build.gradle is the version and SDK source of truth for both Android Studio and build-apk.sh. The Android application ID is com.pingmee.app. It is a separate install from the legacy com.remindai.mvp APK; finish a signed-in reminder backup in the old app before switching. The Java namespace remains com.remindai.mvp for internal code compatibility.
- i18n/ is the translation catalog. After a translation edit, run python3 i18n/sync.py to refresh the generated WebView and Android packs. bash build-apk.sh --check checks metadata and verifies the locale copies without building an APK. Set `PINGMEE_APPROVED_PREVIEW` to the absolute path of the approved HTML to require an exact byte match before building; the build script checks the packaged UI asset as well.
- qa/ holds the current regression checks. The .cjs tests use Node and Playwright; set CHROME for a custom Chromium installation. Run them from this folder.
- gateway/ is optional backend source, not bundled inside the Android app. It has its own README and an example config. Do not commit real credentials or signing keys.

Reminders run locally without a network. The Android source includes account sign-in, Family and online voice; live behavior depends on the configured backend and still requires device testing. This source ZIP contains no APK/AAB, SDK, dependency caches, user data, or private signing materials. The app config, when included, contains only the public project URL and publishable client key; never put provider or service-role secrets there.

For the next build, use Android Studio with Android SDK 36 and JDK 17, or the shell builder with Bash, Python 3, the JDK, Android SDK, Build Tools and zip/unzip. Use your existing private test signing key for in-place updates, or a separate test device if the signature differs. No new APK was built for this cleanup.

Use `python3 tools/export-browser-preview.py /path/to/PingMee_v0.13.9_Browser_Preview.html` to refresh the same preview file after a UI change. It uses browser-only test data and does not activate native reminders or production sign-in.
