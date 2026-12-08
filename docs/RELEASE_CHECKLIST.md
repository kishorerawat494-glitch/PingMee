# PingMee release checklist

Baseline: signed Build 98 (v0.13.69). The changes below are in source only; do not use Build 98 to verify the new UI.

## Implemented in the next source revision
- Default new personal reminders to Alarm mode across the reminder form, assistant, Quick Add batch and weekly planner. Preserve an explicit opt-out and leave existing reminders unchanged.
- Explain when Android will use a notification rather than show the full-screen alarm.
- Put Add members on each family you own, without generating a code until you request it. Other members can view the member list without an invite action.
- Compact the Manage account button without reducing its touch target.
- Cases covered in UI tests: Alarm mode opt-out, spoken batch defaults, manual batch opt-out, Family load retry and owner-only invite controls, profile widths/themes, and Notes linking.

## Release blockers, in order
1. **Personal alerts.** Install a signed candidate on real phones. Test screen locked/off, app normally closed, battery saver, offline and reboot. Verify exact-alarm and full-screen permission branches, notification fallback, and that Done and Snooze stop the current repeats. Keep notification contents private on the lock screen. Power-off or Android force stop is not the same as closing the app.
2. **Family delivery.** Connect authenticated account/device registration and token refresh/revocation to the Supabase assignment outbox and an authorized FCM sender. Use the Firebase-enabled release build. On two accounts and phones, accept an invite, assign, receive a notification while the receiving app is closed, open the exact task, and check the separate offline due-time alert. Verify de-duplication, sign-out and permission loss. The build can schedule an already synced Family task as a local alarm notification (ringtone, vibration, exact clock when allowed) and open its task details from that notification. It does not have Family full-screen controls or app-closed assignment push.
3. **Account and sync.** Verify Google Sign-In, email recovery, wrong credentials, reinstall restore, simultaneous edits, offline queue/reconnect, deletions, no duplicated reminders, and account-switch isolation. Check whether Alarm mode preferences need a cloud migration before promising they follow the account across phones.
4. **Speak and utilities.** Test Hindi/Hinglish capture, clarification, 3–4-second pause and multiple reminder saves on the actual app. Verify offline fallback, Notes-link persistence and cross-device behavior, and focus timer completion.
5. **Privacy and security.** Verify cross-account data boundaries, Firebase token privacy, backend-only secrets, account deletion end-to-end, and personal notification visibility.
6. **Distribution.** Build a new signed APK/AAB from current main with verified configs and signing identity. Test over Build 98 and from a fresh install. Confirm public privacy/deletion links and applicable Play declarations before submitting.
