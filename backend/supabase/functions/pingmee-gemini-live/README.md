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

## Tests and staging

Use the versioned entrypoint at `../pingmee-gemini-live-v2/index.ts`; it imports
these hardened shared modules. Only deploy `pingmee-gemini-live-v2` during this
rollout. Do not deploy this directory's unversioned entrypoint or use an
all-functions deploy: installed Build 105 depends on the existing hosted slug.

- `node --test backend/supabase/functions/pingmee-gemini-live/*.test.mjs`
- PostgreSQL smoke, no remote connection:
  `node backend/supabase/functions/pingmee-gemini-live/quota-db-smoke.mjs /path/to/@electric-sql/pglite/dist/index.js`

Apply the existing `setup/gemini-usage.sql` (where absent), then
`setup/gemini-live-quota.sql` in the staging database before deploying
the v2 function there. Verify the project server secret and the two service-only RPCs;
missing RPCs fail closed. With a staging signed-in account, verify actual
constrained WebSocket setup, representative mixed-language and relative-time
sessions, and each structured tool. Local tests do not prove live model
availability, latency, or language accuracy.

The installed Build 105 cannot use this strict reminder contract. Do not
replace its production endpoint without a coordinated client update and
staging verification. This setup does not change the existing text assistant's
quota RPC.


### Coordinated blocking rollout
- The versioned v2 endpoint accepts `structured-v2` with `MINIMAL`, `AUDIO`, and all three tools marked `BLOCKING`. The new Android client validates that contract. Existing installed `structured-v1` clients retain their prior tool behavior. The unversioned entry point does not accept `structured-v2`.
- Deploy the compatible v2 endpoint to staging before using the new client against it. Do not overwrite the unversioned endpoint. No new SQL is required for this change; the existing begin/settle RPC requirement remains.
- Use the Android alarm delivery result to distinguish an exact registration, an inexact fallback, and an unconfirmed schedule. A committed write is not proof that an alarm fired. Structured provider PCM remains muted; locally validated confirmation remains the release default until provider playback is separately evaluated on device.
