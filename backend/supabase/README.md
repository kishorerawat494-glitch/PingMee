# PingMee Supabase Backend Setup

This directory contains the SQL migrations and Edge Function (`reminder-assistant`) for PingMee.

## 1. Run SQL Migrations (in Order)

Open your Supabase Dashboard → **SQL Editor** → **New Query**, and run the migration files in exact numerical order (all scripts are idempotent and safe to re-run):

1. `migrations/001_classification_rules.sql`
   - Creates `public.classification_rules` with RLS (`authenticated` read) and seeds English/Hindi/Hinglish high-gravity task keywords.
2. `migrations/002_profiles_plans_quota.sql`
   - Creates `public.user_profiles` (auto-synced from `auth.users` via trigger), `public.user_subscriptions` (`free` / `pro` / `family`), `public.ai_usage_daily`, and the atomic `public.increment_ai_usage` RPC (`service_role` only).
3. `migrations/003_reminders_sync_and_sharing.sql`
   - Creates `public.reminders`, `public.checklists`, `public.reminder_shares`, and `public.user_classification_rules` with indexes and strict Row Level Security (including accepted `viewer` / `editor` share access on `reminders`).

## 2. Configure Edge Function Secrets

In Supabase Dashboard → **Edge Functions** → **Secrets** (or via CLI `supabase secrets set`):

- `GEMINI_API_KEY` *(required)* — Gemini API key used by `reminder-assistant` for parsing, translation, and voice translation.
- `SUPABASE_SERVICE_ROLE_KEY` *(required for Google Play-compliant account deletion)* — Used exclusively by `action: "delete_account"` to call `DELETE /auth/v1/admin/users/:id` after verifying the caller's JWT.
- `SUPABASE_URL` & `SUPABASE_ANON_KEY` — Automatically injected by Supabase Edge Functions runtime (set explicitly only if self-hosting).
- `REMIND_ASSISTANT_PILOT_TOKEN` *(optional)* — Legacy pilot token fallback; omit in production if only Supabase Auth JWTs are used.

## 3. Deploy the Edge Function

```bash
supabase functions deploy reminder-assistant
```

## 4. Verify Locally

```bash
node --test supabase/functions/reminder-assistant/*.test.mjs gateway/*.test.mjs
```
