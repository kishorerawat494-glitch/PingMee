# PingMee email verification rollout

The Android signup verification screen posts the email and code to Supabase Auth. No web page or auth redirect is required for this path. Existing confirmed users and Google login are unchanged.

1. Install the OTP-capable Android test build before changing anything in the live project. Use a test project with the same Auth configuration if it is available.
2. Leave email confirmation enabled. Save a copy of the existing **Confirm sign up** email template for rollback. To preserve older APK compatibility during the transition, append the new code section to the existing confirmation email and keep the existing link temporarily. Do not change other auth templates, Site URL, or allowed redirects.
3. On a real Android phone, sign up with a test inbox you control. Verify correct code, invalid/expired code, resend, return to the app from the inbox, signed-in state after restart, and password sign-in of a previously confirmed test account. Do not log or share the code.
4. Once the new version is in use, replace the confirm-signup template with the code-only template if older APK signup no longer needs support. Users already verified do not need to register again. If needed, restore the saved template without altering user records.
