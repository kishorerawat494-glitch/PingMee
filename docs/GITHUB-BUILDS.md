# PingMee builds on GitHub

Open **Actions** → **PingMee APK** or **PingMee AAB** → **Run workflow**. Select `main`. Download the file and checksum under **Artifacts** after a successful run.

- **APK → qa**: installs alongside the normal app as **PingMee QA** (`com.pingmee.app.qa`). It does not contain Firebase or Supabase configuration. It is not an update for installed PingMee.
- **AAB → unsigned**: validates release packaging. It cannot be uploaded to Google Play as-is and does not have the mobile backend configuration.
- **release**: generates the signed production-package artifact (`com.pingmee.app`); it does not publish anything to Google Play. Test an in-place upgrade and same-account task restore before distribution. Do not reuse the previous debug keystore for production.

## Release signing

Under **Settings → Secrets and variables → Actions**, add these repository secrets. Do not put their values in the repository, workflow inputs, or chat.

| Secret | What to put in it |
| --- | --- |
| `PINGMEE_KEYSTORE_B64` | Base64 of your encrypted release/upload keystore |
| `PINGMEE_STORE_PASSWORD` | Keystore password |
| `PINGMEE_KEY_ALIAS` | Alias in the keystore |
| `PINGMEE_KEY_PASSWORD` | Password for that alias |
| `PINGMEE_SUPABASE_CONFIG_B64` | Base64 of mobile `supabase.properties`, with only `url` and `publishableKey` |
| `PINGMEE_FIREBASE_CONFIG_B64` | Base64 of Firebase's `google-services.json` for `com.pingmee.app` |

The AAB uses the Play **upload** key. An APK distributed outside Google Play can update an existing install only if its app-signing certificate matches that install.

For a local build with JDK 17, Gradle 8.11.1 and the required Android SDK packages installed, run `bash scripts/ci-build-apk.sh` or `bash scripts/ci-build-aab.sh`. Outputs go to `build/ci/`.
