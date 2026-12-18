# PingMee website forms

Cloudflare only hosts the website. Both forms POST JSON to the PingMee Supabase Edge Function `pingmee-website-forms`. No Cloudflare D1 database or Cloudflare secrets are needed.

- `supabase/migrations/` creates two private PostgreSQL tables: `pingmee_website_forms.waitlist_signups` and `pingmee_website_forms.contact_submissions`. Row-level security is enabled and the website's public JWT cannot access the schema or invoke its write-only RPC. The Edge Function uses its Supabase-managed server-only credential to call that RPC. Do not publish that credential.
- The Edge Function accepts requests from the two PingMee website origins, validates and bounds JSON, rejects the honeypot and rate-limits database inserts. The waitlist is case-insensitively deduplicated and never reveals whether an email is already present.
- Email is optional to browse the site. Forms do not send mail: use the private Supabase project to view contact entries and manage launch notifications. Do not publish entries or use them for unrelated outreach. The published Privacy Policy explains submission purposes and withdrawal.
- `src/content/site.ts` controls the launch CTA. Switch to the publicly verified Play URL when available. `homeProof()` in `src/content/media.ts` accepts an approved app screenshot or muted demo from `public/media/`.
- Run `npm run check`, `npm run build`, `npm test`, and `node --test tests/forms.test.mjs`. Browser tests stub only the live write and use the real form validation and response handling; remote smoke tests should use disposable synthetic data.
