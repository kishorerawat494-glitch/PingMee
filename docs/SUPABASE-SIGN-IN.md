# PingMee Android sign-in

## Google (Android test build)
The two account pages offer Google first, email below, and optional guest entry. On the phone PingMee checks that the project's Google provider is enabled, then opens the system browser (not the embedded WebView). Supabase acts as Google OAuth client. Returning to the app exchanges a short-lived authorization code using PKCE; a server-verified session is kept in Android Keystore-backed storage. No Google or SMTP secrets are compiled into the APK. The browser preview never accepts credentials or signs in.

To enable:
1. In Google Auth Platform, set up the PingMee consent screen and create an OAuth client of type **Web application**. In that client add the exact Google redirect URI shown in Supabase Authentication → Providers → Google (normally `https://vnpdcmxvmeyakcysttxb.supabase.co/auth/v1/callback`). For Google Testing mode, add intended test users. This browser flow does not use an Android SHA-1 OAuth client.
2. Paste the Web client ID and secret directly in Supabase Authentication → Providers → Google; turn it on. Add the exact app return URI `com.pingmee.app://auth/callback` to Supabase Authentication → URL Configuration → Redirect URLs. Do not add that URI to the Google client.
3. Test on an Android device: start Google from both screens, choose account, return to PingMee and verify Profile shows it. Test cancellation and repeat login. Keep Google credentials private. For public release prefer a verified HTTPS Android App Link rather than relying on a custom URI scheme.

## Email confirmation
Supabase email sign-up and confirmation are required by the project's public settings. Supabase Auth generates the confirmation link when signup is accepted. Once delivered, the user opens the link, then returns to PingMee and logs in with email and password. Google sign-in has no separate PingMee confirmation mail.

In Supabase, set a suitable HTTPS Site URL/confirmation landing page; keep **Confirm email** enabled. Connect a verified sender via custom SMTP in Authentication → Emails before external signup testing. Supabase's built-in SMTP is limited to project team email addresses, not public recipients. Review the Confirm signup template and test actual delivery to a fresh test inbox before promising it works. SMTP configuration and live receipt could not be verified from the public endpoint. See https://supabase.com/docs/guides/auth/auth-smtp.

Only a publishable Supabase key belongs in the APK; `app/src/main/assets/supabase.properties` is deliberately excluded from the shared source ZIP. Account sync, recovery, deletion and public release are not part of this build. Guest reminders remain on-device. 

## Package migration
Keep the old callback allowlisted while the legacy APK is in use, and add `com.pingmee.app://auth/callback` for the new APK. The Google OAuth client still uses the Supabase HTTPS callback. Re-register the Android app in Firebase under `com.pingmee.app`; do not reuse the old Android config. Export no session credentials. Before switching, confirm the old app shows Backed up, then sign into the same account on the new install. This backup covers reminders and events, not all local utilities or device settings.

### Email sign-in feedback
The email-password form keeps the password masked during the request, shows
a disabled “Signing in…” button with progress, and clears the password on
completion. Duplicate submits are suppressed. For the password grant only,
a typed provider `invalid_credentials` response opens an email-or-password
dialog without distinguishing which credential is wrong. An unverified
email, service/network failure, rate limit, or unrecognized response is
handled separately. Neither provider error descriptions nor passwords are
stored in UI state after the attempt or written to logs.

Phone QA: submit a test account's wrong password, dismiss the dialog, check
that the email remains and re-enter the password. Separately check airplane
mode, an unconfirmed test account, and normal successful sign-in.
