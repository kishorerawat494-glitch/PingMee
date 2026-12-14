# PingMee Live session broker

This endpoint issues only a short-lived, single-use Gemini Live token. The
device connects directly to Google for live 16 kHz PCM16 input / 24 kHz PCM16
output; this Edge Function receives no audio and writes no reminders.

- Reminder mode requires an explicit protocol and owner, timezone,
  current_datetime, and locale. There is no legacy reminder path or device-side
  substitute for this protocol. Talk is read-only; Translate remains a separate
  mode/model, with no reminder-mutation tools.
- The Android task priority enum is `Low, Normal, High, Urgent`. The client
  clock is checked for sane ISO dates but the relative-date anchor comes from
  server time in the validated device zone. Locale is a hint only.
- The server verifies a confirmed, non-anonymous Supabase user and binds any
  supplied owner to that authenticated identity. A server-generated reservation
  ID never reaches the client. The quota RPC and Gemini API key are server-only;
  Android receives only the ephemeral resource and the locked Bidi setup.
- On admission the database holds shared capacity and independently records the
  outbound attempt. A valid token is returned only after the hold commits. A
  failed upstream call, invalid token, or malformed response releases the hold;
  attempts still count for anti-abuse limits (4/min and 120/day per account;
  20/min and 2,000/day per project). Lost settlement responses can be retried
  idempotently; an abandoned hold is reclaimed after 90 seconds on subsequent
  Live admission. The shared committed usage limits remain unchanged.
- No transcript/file logging. Errors expose bounded codes, not provider bodies.
  A static quota-settlement event code may be logged if confirmation fails.

## V2 guest access

The V2 function accepts a Supabase anonymous session for personal Speak for 72 hours from the verified Auth account creation time. Refreshing the token does not restart the window. The issuer clamps Gemini token expiry to the cutoff and rejects a mint that finishes after the token's start deadline. V2 requires the `speak_enabled` flag to be the JSON boolean `true`. Verified accounts keep Family tools. Legacy endpoints retain their existing quota contracts.

V2 uses `gemini-4-live` in `MINIMAL` mode with blocking reminder tools. The server uses the existing `GEMINI_API_KEY` secret and issues only a constrained single-use token. The project must allow Supabase anonymous sign-in for guest Speak. No new SQL or API key is required for this policy change.

The default reminder prompt includes the current local date, weekday, time to the second, time zone and UTC offset. The Android client sends its 12-hour or 24-hour display preference. Tool arguments still use 24-hour time. When the date is omitted and the time is explicit, the prompt selects the next occurrence in the device time zone. Deploy the updated V2 issuer before using an Android client that sends `clock_format`.

The current Android client also sends `calendar_version: relative-v1`. Gemini passes the date reference it heard, and Android resolves calendar-day offsets, weekdays, and upcoming clock times in the correct time zone. For Family assignments Android uses the recipient's time zone. Android rejects invalid or past dates and ambiguous daylight-saving times before saving. Confirmations use the scheduled local date and time returned by the app. Verify spoken wording, numeric date ambiguity, and mixed reminder batches on a device after the V2 update.

## Tests and staging

Use the versioned entrypoint at `../pingmee-gemini-live-v2/index.ts`; it imports
these hardened shared modules. Only deploy `pingmee-gemini-live-v2` during this
rollout. Do not deploy this directory's unversioned entrypoint or use an
all-functions deploy: installed Build 105 depends on the existing hosted slug.

- `node --test supabase/functions/pingmee-gemini-live/core.test.mjs supabase/functions/pingmee-gemini-live/quota.test.mjs`
- PostgreSQL smoke, no remote connection:
  `node supabase/functions/pingmee-gemini-live/quota-db-smoke.mjs /path/to/@electric-sql/pglite/dist/index.js`

Verify the project server secret, V2 Speak flag and anonymous sign-in settings.
The legacy issuer uses the separate quota RPCs described above. With a staging signed-in account, verify actual
constrained WebSocket setup, representative mixed-language and relative-time
sessions, and each structured tool. Local tests do not prove live model
availability, latency, or language accuracy.

The installed Build 105 cannot use this strict reminder contract. Do not
replace its production endpoint without a coordinated client update and
staging verification. This setup does not change the existing text assistant's
quota RPC.


### Coordinated blocking rollout
- The versioned V2 endpoint requires `structured-v2` and `announcement_version: native-v1`. It returns `MINIMAL`, `AUDIO`, and `BLOCKING` tools. The new Android client validates that contract. Keep existing installed clients on their current hosted endpoint and check callers before updating the V2 slug.
- Deploy the compatible v2 endpoint to staging before using the new client against it. Keep the unversioned endpoint for Build 105. No new SQL is required for V2.
- Use the Android alarm delivery result to distinguish an exact registration, an inexact fallback, and an unconfirmed schedule. A committed write is not proof that an alarm fired. Structured provider PCM remains muted; locally validated confirmation remains the release default until provider playback is separately evaluated on device.
