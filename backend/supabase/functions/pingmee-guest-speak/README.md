# Isolated Guest Speak (Phase 2C)

This lane is disabled until separately configured and deployed. It does not
create Supabase Auth users; the signed two-segment **application credential**
cannot authenticate to verified Edge Functions, PostgREST, Family, Storage,
or realtime sync. Verified Speak's original auth and gateway remain unchanged.
The shared Gemini token mint helper still locks the returned setup and single use.

## Request contract

All calls are JSON POSTs to `/functions/v1/pingmee-guest-speak`. Never log
credentials, proofs, model tokens, or request bodies.

| action | Extra request fields | Response |
| --- | --- | --- |
| bootstrap | `installation_id` UUID, optional `attestation` (required by configured production verifier); no Bearer required | `guest_id`, `guest_token` |
| mint | `timezone`, `current_datetime`, `locale`, optional `voiceStyle` or `style`; pass Guest Speak Bearer | `token`, `model`, `setup` |
| reserve | `operation_id` UUID, `count` integer 1–5; pass Guest Speak Bearer | `granted` (0–requested count) |
| settle | same `operation_id`, exact committed `count` 0–5; pass Guest Speak Bearer | `ok: true` |

Do not send reminder text, timestamps, transcriptions, personal identifiers, or
audio to **reserve/settle**; unknown fields are rejected. Mint accepts only
session locale/zone/voice context, not an arbitrary tool or prompt. The returned
setup pins `gemini-4-live`, `MINIMAL`, `AUDIO`, native announcement v1, and
BLOCKING `create_tasks` and `ask_clarification` only. The transport may propose
any supported language, but a guest tool call never updates, cancels, accesses
Family, or syncs a reminder.

Missing/expired bearer and unknown guest return 401. Configuration errors fail
closed; 403 means denied proof. 409 is operation conflict; replay exactly the
original values rather than mutating request data. 429 distinguishes
`guest_quota_exceeded` from `rate_limited`.

Stable Guest IDs are keyed derivations of the install UUID. Credentials expire
at 180 days; fresh bootstrap with the same install UUID and identity key maps
to the same server counters. Signing-key rotation invalidates credentials but
does not reset counts. An identity-key rotation requires a migration plan and
otherwise changes IDs. Store only keyed Guest ID and quota accounting, no raw
install UUID, IP, device fingerprint, attestation proof, reminder content, or
auth token. **There is no cross-device or reinstall-proof entitlement**: a
new UUID is a new ledger. The verifier must authenticate a fresh app/device
proof bound to the supplied install UUID. Client-local commits are attested
by the client journal; a compromised client can misreport local outcomes.
Lifetime mint and global caps bound provider cost even in that case.

- Maximum five settlements of saved reminders per Guest ID, regardless of
  deleting local reminders. An atomic hold may grant a partial batch. Retrying
  an unsettled operation returns its original grant at the original count;
  retrying a settled reserve grants zero. Same-count settlement is idempotent.
  A true, durably known zero-save releases held slots. An uncertain or orphaned
  hold is **never** auto-refunded or expired; capacity may remain stranded.
- At most 12 upstream mint attempts over the install's lifetime. This counts
  failed or uncertain provider responses to limit spend; 3/min and 8/day per
  guest; 10/min and 200/day globally. No new sessions are issued while all slots
  are saved or held. Bootstrap attempts are metered before attestation:
  guest 3/min, 12/day; global 20/min, 500/day. All limits are UTC windows.
- Reserve and settle each cap at 60/min and 1,200/day globally; reserve
  12/min, 50/day per guest; settle 12/min, 60/day per guest. Reserve holds
  require at least one admitted mint and are capped at 64 operation rows per
  guest. There is no guest-facing RPC grant.

## Deployment gate

1. Apply `backend/supabase/migrations/007_guest_speak_quota.sql` only after
   review in staging. The SQL enables RLS on private tables, denies client roles,
   and grants only the five dedicated RPCs to the server service role.
2. Set independent server-only `PINGMEE_GUEST_ID_KEY` and
   `PINGMEE_GUEST_SIGNING_KEY` (cryptographically random, base64url, at least
   32 bytes decoded). Also configure the existing `GEMINI_API_KEY`,
   `SUPABASE_URL`, and `SUPABASE_SERVICE_ROLE_KEY`. Never expose these
   values in Android, source, build logs, or chat.
3. Production needs an independently provisioned app/device verifier configured
   as `PINGMEE_GUEST_ATTESTATION_URL` (HTTPS, no redirects) and
   `PINGMEE_GUEST_ATTESTATION_SECRET` (at least 32 characters). The bridge
   receives an install UUID and attestation proof; it must consume only fresh,
   platform-authentic, app-bound proof matching that UUID, then return
   `{verified:true,installation_id:"<matching UUID>"}`. Invalid proof
   fails 403. This patch does not provide a hosted verifier or device SDK.
   Only isolated development may opt in to unverified boots by setting **both**
   `PINGMEE_GUEST_ENVIRONMENT=development` and
   `PINGMEE_GUEST_DEV_UNATTESTED=true`; never in shared/public production.
4. From `backend/`, deploy only `pingmee-guest-speak` with the target
   staging project explicitly selected. The checked-in [per-function setting](https://supabase.com/docs/guides/functions/function-configuration)
   disables the gateway's Supabase JWT check for this one endpoint; other
   functions retain default verification. The guest handler itself requires its
   HMAC token for mint/reserve/settle and attestation for production bootstrap.
5. Test configured attestation and real-device token mint in staging; then
   simulate duplicate reserve/settle failures, reinstall/reset, signed-in
   isolation, and QR/Family/Storage untouched. Do not deploy to production based
   solely on local mocks.

## Verification

```shell
node --test backend/supabase/functions/*/*.test.mjs
node backend/supabase/setup/guest-speak-db-smoke.mjs /path/to/@electric-sql/pglite/dist/index.js
```
