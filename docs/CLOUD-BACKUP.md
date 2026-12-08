# Reminder backup and reinstall
1. Update the installed app without uninstalling. Sign in, open My Profile, and enable Reminder backup. Confirm the account and wait for **Backed up** before clearing storage or uninstalling.
2. The app backs up personal reminders and events in the foreground after local changes, and retries on later app opens. Original reminders still save and fire locally offline. No Family items, standalone checklists, utilities, audio, account tokens, or unrelated preferences are copied.
3. On an empty install, sign in to the same account while online. The app validates and restores the latest backup in a single SQLite transaction, then reconciles future Android alerts. A restore never overwrites a non-empty local store.
4. The backup is scoped to the signed-in account. The app will not send a store already backed up by another account. A newer server revision is not overwritten on conflict; this is safe reinstall protection, not a two-way merge.
5. If the previous APK was uninstalled before a completed backup, records that existed only on that device are not recoverable through this feature.
6. Before release, check with two real Android devices/test installs: backup + restore, expired/active account, offline edits, updates, completed items and deletions, account switching, conflicts, disabled notification permission, and a future alarm in airplane mode.

## Offline queue
Once enabled, successful local reminder/event changes enqueue a single persistent Android background job. The job requires internet and retries with backoff; no sync errors are sent as notifications. The system may delay a job under battery restrictions, and a force-stopped app needs to be opened again. Local alarms are not scheduled by this job (except reconciling restored records) and do not need internet. Account ownership, revision conflicts, and non-empty restore safeguards remain unchanged.
