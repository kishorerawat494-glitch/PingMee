# PingMee builds on GitHub

Open **Actions** → **PingMee APK** or **PingMee AAB** → **Run workflow**. Select `main`. Download the file and checksum under **Artifacts** after a successful run.

- **APK → qa-login**: **PingMee Login QA** (`com.pingmee.app.qalogin`) tests email/password login with an existing account. Configure `PINGMEE_SUPABASE_CONFIG_B64` with the project URL and its publishable Android client key only. Google OAuth, account creation, password reset, cloud feature calls, and Firebase are not enabled in this QA build. This is not a release or an update for another package.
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

## Set up the six secrets from your own computer

The helper `scripts/setup-pingmee-release.py` prompts privately for the existing keystore
and publishes only the six values above to GitHub Actions Secrets. It never prints
secret values, includes them in Git, or automatically launches a build.
Use a current Python 3, JDK 17 (or Android Studio's bundled JDK) and a
[GitHub CLI](https://cli.github.com/) session signed in as the repository owner.

```powershell
gh auth login
py .\scripts\setup-pingmee-release.py
```

The helper accepts `--config-dir` for the folder containing both Android client configuration
files. Use `--first-release` only if this is the first Play release and you need a new upload
key; it will not overwrite an existing file. Back up the encrypted keystore separately.
