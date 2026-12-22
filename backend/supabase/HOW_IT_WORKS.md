# PingMee — historical SQL architecture

Use [the active backend tracker](README.md) for the current Android project. The older filenames, run order and deployment commands below are historical only. Do not run them against the active project.

Is folder mein PingMee ke **saare SQL schemas alag-alag files** mein organized hain. Neeche har file ka exact kaam aur app ke saath uska connection diya gaya hai:

---

## 1. Execution Order (Supabase SQL Editor mein Run karein)

| Order | File | Purpose | Kaun Use Karta Hai |
| :---: | :--- | :--- | :--- |
| **1** | `setup/gemini-usage.sql` | Server-side Gemini rate-limit counters (`pingmee_private.gemini_usage` + `pingmee_reserve_gemini()`) | `functions/reminder-assistant` |
| **2** | `setup/pingmee-backup.sql` | Encrypted/JSON device transfer backup (`public.pingmee_device_backups`, 1–500 reminders, max 1MB) | Android Cloud Backup (`CLOUD-BACKUP.md`) |
| **3** | `migrations/001_classification_rules.sql` | Global keyword gravity + time-window rules (`public.classification_rules`, 20 Hindi/Hinglish/English seeds) | `reminder-assistant` + Android `ClassificationRules` |
| **4** | `migrations/002_profiles_plans_quota.sql` | `user_profiles` (auto-seed trigger on `auth.users`), `user_subscriptions` (`free`/`pro`/`family`), `ai_usage_daily` + `increment_ai_usage()` | `AuthGateway` + Paid Plan billing + Quota |
| **5** | `migrations/003_reminders_sync_and_sharing.sql` | Normalized `reminders`, `checklists`, `reminder_shares` (Family sharing), `user_classification_rules` | Multi-device sync + Family Alarms |

---

## 2. Har SQL File Kaise Kaam Karti Hai?

### 1. `setup/gemini-usage.sql`
- **Kya banata hai:** Private schema `pingmee_private` (anon/authenticated se bilkul locked) + table `pingmee_private.gemini_usage` + function `public.pingmee_reserve_gemini(account_id)`.
- **Kaise kaam karta hai:** Har Gemini request par Edge Function (`service_role`) `pingmee_reserve_gemini()` call karta hai. Yeh Postgres advisory lock ke saath check karta hai ki project-wide (20/min, 500/day) aur per-user (4/min, 30/day) limit cross toh nahi hui.

### 2. `setup/pingmee-backup.sql`
- **Kya banata hai:** `public.pingmee_device_backups` table + strict RLS (`auth.uid() = user_id` aur `is_anonymous = false`).
- **Kaise kaam karta hai:** Jab user phone transfer / cloud backup karta hai, toh app JSON snapshot (`version: 1`, 1–500 reminders) yahan save karti hai taaki naye phone par restore ho sake.

### 3. `migrations/001_classification_rules.sql`
- **Kya banata hai:** `public.classification_rules` table (`keyword`, `gravity`, `category`, `urgent_window_minutes`) + authenticated read RLS + 20 seed keywords (`hospital`, `अस्पताल`, `doctor`, `dawai`, `flight`, `exam`, `emi`, `urgent`, `zaroori`, etc.).
- **Kaise kaam karta hai:** Edge Function aur Android app isse latest words sync karte hain. Agar task mein high-gravity word ho aur time `urgent_window_minutes` (default 12h) ke andar ho ➔ `Urgent`, warna `High`.

### 4. `migrations/002_profiles_plans_quota.sql`
- **Kya banata hai:**
  - `public.user_profiles` + trigger `handle_auth_user_profile()` (Google/Email signup par `auth.users.raw_user_meta_data` se automatic row banata/sync karta hai).
  - `public.user_subscriptions` (`free` | `pro` | `family`, server-only write) — **SUPERSEDED by `027` `pingmee_billing_private.user_subscriptions` and retired in `028_consolidate_user_subscriptions.sql`.**
  - `public.ai_usage_daily` + `public.increment_ai_usage()` RPC (re-pointed in `028` to read canonical `pingmee_billing_private.user_subscriptions` / `subscription_seats`).
- **Cascade Delete:** Sabhi tables `auth.users(id) ON DELETE CASCADE` se linked hain — Google Play Account Deletion par user ka poora data automatically clean ho jata hai.

### 5. `migrations/003_reminders_sync_and_sharing.sql`
- **Kya banata hai:** `public.reminders`, `public.checklists`, `public.reminder_shares`, aur `public.user_classification_rules`.
- **Kaise kaam karta hai:**
  - `reminders` aur `checklists` SQLite ke exact fields mirror karte hain (`rev` optimistic locking + `deleted_at` soft delete).
  - `reminder_shares` family/team members ko specific reminder share karne deta hai (RLS owner OR accepted `reminder_shares` ko access deta hai).
  - `user_classification_rules` user ko apne personal urgent words add karne deta hai.
