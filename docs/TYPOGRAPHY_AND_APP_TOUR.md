# PingMee typography and App Tour

> Historical reference. Current Android builds use native Compose only. See [the current cutover runbook](STAGING-AND-CUTOVER.md) for testing and release steps.

- Display headings use Fraunces. UI text, buttons and fields use Plus Jakarta Sans. Manrope and Noto Sans Devanagari remain in the fallback stack.
- The Android WebView and standalone preview use the same embedded variable font data and family tokens from `android/app/src/main/assets_src/css/fonts.css`. Declared weight ranges match the bundled files. No font downloads are required.
- Android-owned app layouts use the Jakarta resource font family. Custom personal and Family alarm headings use Fraunces and the app-owned alarm caption/action text uses the body family. System surfaces such as the notification shade and OS permission dialogs retain Android typography.
- The original Fraunces and Plus Jakarta Sans WOFF2 files were already in the project. The native TrueType files are fixed-weight instances of those same embedded files: Jakarta 400/700 and Fraunces 700 at optical size 26. See the OFL notices in `android/licenses` and the bundled app assets.
- Both app tours use Welcome → Speak → Review → Ready and the same feature overview and visual styles. The standalone preview simulates capture and never saves reminders. The Android tour opens the real microphone only on a user tap, passes spoken details into an editable draft, and saves only when explicitly confirmed. Unrecognized dates or times remain blank for review. Alert settings are user-initiated after a reminder is saved.
- The optional Speak prefix remains unset until text is supplied. To verify bundle parity run `python android/tools/build-ui.py --check` and `python android/tools/design-preview.py --check`. For desktop bridge tests see `android/qa/first-run-journey.cjs`. Those tests do not replace device microphone or alarm validation.
