# PingMee forms setup

Cloudflare Pages Functions handle same-origin JSON submissions on `POST /api/contact` and `POST /api/waitlist`. They persist records in Supabase only; they neither send email nor expose submissions. Success requires acknowledgement by the storage RPC. A duplicate waitlist signup returns the same response as a new signup without creating another row.

## Local verification

From the website root with Node 22.13+ (Node 24 recommended), run:

```sh
node --test tests/forms.test.mjs
```

These tests mock HTTP transport and verify the Supabase REST request contract and form security checks. They do not use credentials, call any network endpoint, or send email. Vite serves static pages and does not execute Pages Functions.

## Enable on Cloudflare Pages (only after separate release approval)

1. Apply `supabase/migrations/027_billing_tracking_and_web_forms.sql` after `026` in the target Supabase project. Both form RPCs accept only server-authorized requests, and both tables are private. Use a separate Supabase project for safe preview/testing.
2. In the corresponding Pages environment set `SUPABASE_URL` to the HTTPS root URL of that Supabase project. Set `SUPABASE_SERVICE_ROLE_KEY` as an **encrypted Pages secret**, not a public or Vite build variable. It may hold an `sb_secret_…` server key (preferred) or the legacy `service_role` key; do not use an anon or publishable key. Never store the secret in Git, a screenshot, or a client bundle.
3. The Pages project root is the website folder containing `functions/`; build output is `dist`. No database binding is required. Before production cutover, account for any historical submissions separately; switching destinations does not copy or delete older records. Do not submit test data to production.
4. In preview, verify a successful contact write, retry/duplicate handling for waitlist, invalid input rejection and failure when server configuration is unavailable. Review the privacy wording and assign an owner and retention schedule for both form queues. The current controls (strict Origin check, bounded UTF-8 JSON, server validation, honeypot) do not replace platform-level rate limiting.

The API sends the optional language tag `locale` from the website to the RPC as `p_locale_code`; it does not use the tag to authorize requests or select a backend. If configuration is absent or storage cannot confirm the submission, the endpoint returns an error. Contact email remains available.

## Website controls

- Before launch, `launch` in `src/content/site.ts` points to `/#early-access`. The header, homepage footer CTA, Features and Planner share it; FAQ always opens the homepage activation area.
- After the public listing is verified, set `mode: 'play'`, use the public Play URL as `href`, and set both labels to “Download on Google Play.” The homepage then replaces its waitlist form with the Play download button.
- Put an approved Android screenshot or muted demo under `public/media/` and return its record from `homeProof()` in `src/content/media.ts`. Images use their native dimensions and alt text. Video can be portrait or landscape, has playback controls, and does not autoplay with reduced motion. Media errors revert to the illustrated example.
- The waitlist records signup; it does not send a launch email automatically. The contact form adds to a private queue; it does not email the address directory. Both direct email alternatives and grievance details remain available on Contact.
