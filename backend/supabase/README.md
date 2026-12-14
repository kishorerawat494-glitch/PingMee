# PingMee backend plan and task tracker

Updated 12 December 2026. The local Kotlin application is the integration target. The separate frontend proposal remains under design. The rollout gates below apply to this revision.

**Status key** · Applied means Supabase recorded the migration. Local means code is present in this workspace. Active means an existing service or schedule was listed. None of these states proves successful device delivery or end-to-end operation.

| Phase | Task | Status | Next acceptance check |
| --- | --- | --- | --- |
| 1 · Baseline | Reuse Firebase, Supabase, signing and shared Edge inputs | Reviewed | On an approved build check the selected Android app, project and package |
| 1 · Database | Profile mapping, personal V4 receipts, Family delivery, app flags, utility V3 and account lifecycle | Applied | Use isolated accounts to verify access rules and malformed requests |
| 2 · Personal | Durable Room queue, immutable retries, paging, failed-row isolation, conflict decisions and selective guest import | Local | Edit on two devices, kill the process after a write, verify retries and tombstones |
| 2 · Notes | Notes and checklists, linked task ownership, compare-and-set timestamps and conflict copies | Applied + local | Verify note edits while offline, linked task deletion and restoring checkmarks |
| 2 · Realtime | Owner-filtered Supabase signal, explicit refresh after reconnect, foreground cancellation and token refresh | Published table + local listener | Exercise interruption, backgrounding and two-account isolation |
| 3 · Family | Membership, invites, directional labels, consent, recipient time zone, private WebP and edit/cancel | Applied + local | Two phones in different zones and revoked access |
| 3 · Recurrence | Daily, weekly, monthly and yearly occurrences, independent history IDs, delayed reconciliation, paginated history | Applied + local | Feb 29, month end, DST, Done, missed, offline cancellation and history over 500 rows |
| 3 · Offline rollover | Prefetch one successor per active Family series. Invalidate the prefetched copy on a successful edit, cancel or decline of the current occurrence. | Applied | Sync while online, go offline before the first due time, and check both alarms. Repeat with an online edit and cancellation. |
| 3 · Family announcements | Separate title, offline speech and language, revision updates, repeating occurrences and Android cache migration | Applied + local | Assign and edit in two languages, check recipient sync, offline playback, fallback and Room upgrade |
| 3 · FCM | Existing dispatcher and scheduler, Android opt-in, token rotation and owner-only unbind retry | Active server + local Android | Verify authorized registration, data signal, scheduled receipt and sign-out on two phones |
| 4 · Speak | Gemini 4 Live in MINIMAL mode, V2 issuer, verified Family tools, receipt-gated local operations | Existing V2 active, updated source local | Verify provider key access and anonymous Auth on an approved rollout |
| 4 · Guest access | 72 hours of guest access, sign-up or sign-in at expiry, no per-save guest limit on V2 | Local Android and V2 source | Check the cutoff before and after app restart, offline, on token refresh and during voice capture |
| 4 · Account | Verified profile ID, deletion choices, completion proof, operator gate | SQL applied, request endpoint and worker local | Wire authenticated website and test with isolated synthetic accounts before enabling processing |
| 5 · UI handoff | Connect new presentation to real IDs, verified results, conflict controls and device state | Frontend owner | Do not replace real state with demo data |
| 5 · Occasions | Yearly birthday and anniversary defaults in typed and spoken flows, days until the next occurrence, and a quiet notification on the event date | Local scheduling, countdown data and Speak. Frontend wiring and hosted V2 version comparison pending. | Check Today, date rollover, recurring events across years, quiet-channel permission and duplicate prevention |
| 6 · Release | Build, integration tests, Edge deployment, Firebase Hosting, CI, signing and APK | Awaiting approval | Restore workflow dependencies and complete device matrix before release |

## Local hardening acceptance checks

| Area | Local change | Remaining verification |
| --- | --- | --- |
| Personal alerts | Rearm the next occurrence after delivery while retaining Done and Snooze for the current one. Summarize missed occurrences on restore. Acknowledging a one-time event's alert leaves its same-day notice eligible. | Ignore a repeating alert through its next occurrence. Repeat across reboot and sync. Check Snooze, Done, cancel, and a same-day notice after completion. |
| Personal sync and Notes | Preserve queued sync jobs after a batch runs out of retries. Normalize checklist line endings and reject stale item positions. | Queue an edit behind a failed batch. Edit and reorder one checklist on two devices, then tap a checkbox from the stale view. |
| Speak | Enforce the guest new-session cutoff through token issuance and bound the availability check. | Compare with the existing hosted V2 source. Check a synthetic guest near expiry and a signed-in Family Speak session on an approved build. |
| Speak dates | Resolve calendar references on Android using the active time zone. Return the actual scheduled date in the save receipt. | Check relative days, numeric date ambiguity, weekdays, year changes, and daylight saving. Update hosted V2 before using a client that sends `calendar_version`. |
| Family push | Bind registration to the opted-in account and installation. Preserve later sync jobs after an earlier job exhausts retries. Remove tokens only on a confirmed unregistered response. | Exercise a sign-out and sign-in while offline, delayed FCM registration, token rotation, and sync on two devices. |
| Account purge | Bound and validate the operator body. Confirm database completion after the final media batch. | Exercise the operator flow on a synthetic account before allowing live processing. |

## Live database record

The project already has the base schema. Do not replay the migration directory numerically. Earlier files describe multiple schema generations. Store genuinely new SQL in `pending/` until applied, then move it into `migrations/` with its receipt. No script below needs to be run again.

| Applied version | Local file | Responsibility |
| --- | --- | --- |
| 20261212054026 | 006_personal_reminder_announcement.sql | V4 announcement and mutation proof |
| 20261212054034 | 008_family_delivery.sql | Revision and device scheduling receipt |
| 20261212054125 | 02_app_config_and_habits.sql | Speak flags and group cap. Habits remain deferred |
| 20261212054212 | 010_family_context.sql | Directional context, cover, zone and invitation revocation |
| 20261212054409 | 011_linked_notes.sql | V3 linked notes and checklist operations |
| 20261212054436 | 009_account_purge.sql | Operator preparation, storage protection and completion proof |
| 20261212054529 | 012_owner_deletion_plan.sql | Fresh authentication and verified group plan |
| 20261212054922 | 013_mobile_profile_identity.sql | Numeric ID and initial signup fields |
| 20261212103010 | 014_family_occurrences.sql | Family series and private note signal |
| 20261212103234 | 015_family_task_pages.sql | Keyset paging for authorized Family history |
| 20261212104332 | 016_family_announcements.sql | Family announcement text and language on authorized writes and reads |
| 20261212110100 | 017_family_lookahead.sql | One prefetched successor, kept out of Upcoming until it becomes current |

## Frontend integration contract

Use `PingMeeApp` and the existing data layer. All Android names below are relative to `com.pingmee.app`. No frontend needs service-role credentials, FCM server credentials or the purge operator header.

| UI intent | Backend entry point | Result to display |
| --- | --- | --- |
| Sign in, register, recover and switch | `AuthManager`, `ReminderRepository.switchOwner` | Complete verification and guest selection before switching. Auth UUID and numeric profile ID are distinct |
| Save, edit, finish, snooze, remove | `ReminderRepository.create/edit/finish/cancel` | Use the actual alarm receipt. The existing snooze interval is ten minutes |
| Personal backup | `reminders.pendingSync(owner)`, `PersonalSyncWorker.enqueue`, `reminders.resolveConflict` | Pending, rejected or conflicting data must never display a false success |
| Notes and to-do | `app.notes.observeAll/save/toggle/delete/pendingSync/resolveConflict` | Toggle takes the displayed `QuickNote` and item index. Pass the exact displayed local and remote versions when resolving conflicts |
| Task icons | `SupabaseRpc.taskIcons(session, knownRevision)` | A changed revision supplies WebP bytes. Use bundled fallbacks offline |
| Currency | `app.currencyRates.latest(base, quote)` | Only the pair is sent. Display the provider date and source, cancel stale refreshes, and retain manual entry offline. |
| Family | `SyncManager.familyTasks`, `SupabaseRpc.familyGroups/familyMembers/assignFamilyReminder/editFamilyReminder/cancelFamilyReminder` | Keep group ID, recipient ID, zone, revision and task key. Pass optional repeatRule, with Once as the default. Pass an announcement with the speech text and language separately from the title. |
| Delivery | `FamilyPush.enable`, `FamilySyncWorker`, `acknowledgeDelivery` | FCM acceptance only means transport acceptance. The device records exact, inexact, alerts off or overdue |
| Speak | `GeminiLiveSession.standby/listen/stop` | Only tap and microphone permission permit capture. Never replay UI proposals as duplicate writes |
| Account deletion | `requestAccountDeletion`, `accountDeletionStatus`, `isAccountPurgeComplete` | Provide a map of each owned group to a successor Auth UUID or dissolve. A pending request is not deletion |

The proposed frontend needs a repeat selector for Family, a checklist index, a per-group ownership plan and a Notes conflict comparison. Replace the old local-only Notes copy when the new client is enabled. Keep the signed-in and guest stores separate. The existing Firebase-hosted deletion page remains a manual request page.

For a typed Family reminder, pass `PersonalTaskAnnouncement(languageTag, text)` to assign or edit. Omit it during an edit to preserve the current value. Pass null explicitly to restore the localized title fallback. The recipient uses the saved language and adds the verified sender context during offline playback. The typed input control belongs to the frontend. Confirm the existing hosted V2 function uses the updated Gemini Live tool definition before releasing the client.

## Operational boundaries

- The frontend can call `Reminder.daysUntilEvent(nowMillis)` to show calendar days remaining or Today for zero. The countdown uses the next event date in its own time zone, separate from any advance alert. The Android device schedules a separate, quiet same-day notification at 9:00 AM in that zone. When available later that same day, it can catch up. Generic events default to one occurrence unless the user asks to repeat.
- Personal and Family due alerts request another notification and enabled offline speech every minute until answered. Android may delay delivery during idle or with restricted permissions. Snooze postpones the current alert by ten minutes. Done closes the occurrence and preserves any explicit calendar recurrence. A plain alarm defaults to Once. Quiet event-day notices and missed summaries are excluded.
- Utilities launch with Notes and To-do checklists, including reminder links and offline editing. Signed-in sync is implemented locally and awaits manual verification. Expenses, Habits and Focus are planned for after launch.

- Firebase Android config is resolved from `Archive/config/private/google-services.json` by the Gradle Kotlin setup. `Archive/Firebase/` holds setup documentation. The existing `pingmee-family-push` function consumes a server-side scheduler ticket and uses the server-only service account. The active minute job calls `dispatch_tick`. No duplicate dispatcher was deployed. The mobile payload contains the generic family_sync signal.
- Recurrence advances on authorized Family reads. The recipient can download and schedule one successor while the current occurrence is still upcoming. The successor stays out of the Upcoming list until the current occurrence is due or marked Done. Edits, cancellation and decline invalidate a prefetched successor in the same server transaction. The recipient removes the old alarm on sync. Offline coverage requires a successful prior sync and ends with the last downloaded occurrence. A cancellation made while the recipient is offline cannot reach that device until it reconnects. The current dispatch grace window is 60 seconds.
- Realtime uses the [Supabase protocol](https://supabase.com/docs/guides/realtime/protocol) to observe only the active account’s published change signal. Task and note data come from authorized RPCs. Active app use and network access are required for foreground refresh.
- The local `delete-account` endpoint takes a signed-in bearer token and a JSON action of status, families, members with group_id, or confirm with confirmation and family_plan. Browser access is limited to HTTPS on pingmeeapp.in, www.pingmeeapp.in and the existing Firebase Hosting origins. A 202 receipt is pending review. Keep the [operator procedure](functions/pingmee-account-purge/README.md) isolated.
- The client has no new broad storage, contact, location or phone-state permission. Use the Android system photo picker. Existing alert and microphone permissions remain user-controlled.
- Guest app access starts at onboarding completion on the installation. Existing local installs without a start date receive the window on first eligible launch with the updated app. V2 independently caps guest Speak at 72 hours from Supabase anonymous account creation. Android applies the earlier deadline once it learns both. Sign-up or sign-in unlocks access. Saved reminders and scheduled alerts are preserved. Family and account sync still require a verified account. This policy is per installation and anonymous account. It does not tie an unregistered person to multiple devices or validate an offline device clock.
- Offline due-time announcements stay on Android TTS. Expenses, Habits, Focus and paid voice remain outside launch scope.
