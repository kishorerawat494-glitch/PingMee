# PingMee — native implementation and release task list

Design: [approved interactive HTML v32](https://drive.google.com/file/d/12r1LDUBIc0uV7fut_EWcirL1AvKCgRiO/view), SHA-256 e9aee3cf7c953ed4a8b5b9d3a00e4f0664fbe361188da24425735133962add4b. Code baseline: GitHub main e22a22aab065305db81950935388ee4b25ccd77e (Build 108). No WebView, APK, GitHub push or production deployment.

| Phase | Task | Status and release gate |
|---|---|---|
| 1 | Theme, brand, bottom navigation | **Source applied.** Exact approved bell asset, sage palette, soft dark mode, green side groups, transparent Speak cutout, selected underline. Android system serif approximates Georgia without bundling a proprietary font. Compare on device in Arabic RTL, dark mode and large text. |
| 1 | Home and Tasks | **Source applied.** Count-first KPIs, Next Reminder, standalone schedule, shortcut cards, overdue filter, Done/Undo and guest notice. Uses real local reminders; verify Undo and calendar navigation on device. |
| 1 | Planner, Events, Quick Add and editor | **Source applied.** Week/month navigation, distinct Event/Birthday/Anniversary/Other, yearly Birthday and Anniversary, native picker and backup/restore acceptance. Test leap day, DST, same-time priorities, cloud round-trip and old records without modifying existing database policy. |
| 1 | Account, Profile, Settings and App Tour | **Source applied.** Real Google/email entry, required signup fields, matching passwords, country, optional phone, language, OTP, and profile edits. Real auth email stays separate from contact email. Existing sync supports name/phone/country. Region/contact email are device-local until cloud schema is verified. |
| 1 | Full-screen Speak | **Source applied.** Existing native mic amplitude moves the glyph; raw transcript not rendered. Real consent, permission, error, clarify, saved and undo flows retained. Verify Hindi/Hinglish, silence, off-topic and cut-off; save only once. |
| 1 | Family and Utilities | **Source applied.** Vertical picker and native utility styling keep real callbacks. Family date/time already uses the existing assignment API. Verify received/sent, member/owner access, media and delivery. |
| 2 | Guest cap and isolation | **Source applied.** Five active reminders checked on insert and when restoring completed reminders; no implicit guest-to-account transfer. Existing guest records are not deleted. Family remains gated. Verify on device including repeat completion and account switching. |
| 2 | Notes checklists, task linking, View Notes in alert | **Pending.** Standalone Notes CRUD is real. Add versioned checklist and owner-scoped reminder↔note links, compatible offline/sync, delete/unlink rules and a private alert handoff. No placeholder controls. |
| 2 | Backend and alerts | **Source audited; live QA pending.** Reuse existing signup/profile, Family scheduling, native alarms and Speak v2. See PINGMEE-BACKEND-PARITY.md. Verify hosted field support, privacy/permissions, airplane mode, reboot, snooze/voice policy and real account workflows before any deployment. |
| 3 | Release | **Pending.** Compile and run native QA, compare device screens to HTML, verify live/staging workflows, then produce signed APK only when release gates pass. No APK built here. |

## Verification and handoff
- Passed: 12 locales × 450 translatable keys, 20 Java smoke suites, 5 atomic reminder SQLite checks, 3 guest limit checks, 43 local Node backend tests (all checked-in .test.mjs suites), and 7 mic scaling checks. These are not mobile UI or hosted backend tests.
- Android compilation is not yet verified. Initial attempts were blocked at dependency resolution. Do not mark release ready based on source and fixture tests alone.
- Apply the source patch only onto the matching baseline and check local changes first. Source-only next gate: Android compile, debug unit tests, and instrumentation-test compile. No release secrets or private configuration are included in the patch.
