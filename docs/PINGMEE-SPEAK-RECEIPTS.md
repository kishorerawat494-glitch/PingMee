# Speak: trusted confirmations and phone diagnostics

Reminder Speak does not play or display unvalidated Gemini output. The WebSocket tool-response envelope is unchanged. A validated create emits one `committed` result only after SQLite returns saved tasks and AlarmManager outcome is known per task. `inexact`, `blocked` and `failed` are not exact-alarm guarantees. A review request emits `needs_review` with `committed:false`. User approval later runs the owner- and revision-checked native action and acknowledges it locally; it never sends a second tool response for the same ID.

Clarification text is derived from the validated missing-field enum rather than from model prose. With recognized input but no actionable tool, the client offers a short reminder/planning redirect. The app speaks only its own localized phrases through an installed offline Android voice; it does not synthesize to disk. If a suitable voice is not installed, the on-screen result remains authoritative. Mic frames are not forwarded during native reply audio or review; capture resumes after the reply and a short echo tail. Cloud mic consent, auth and approved tool argument schemas are unchanged.

`PingMeeSpeakQA` debug logs contain counters and coarse routes only: `audioTrackUnderrunDelta`, `bufferReprimeCount`, `serverInterruptedCount`, `shortWriteCount`, `routedDeviceType`. An interruption flag is server evidence, not proof of acoustic echo: compare no-user-speech speaker tests with Bluetooth/earpiece tests. `playback=device-tts` means provider PCM was suppressed; AudioTrack counters are not TTS diagnostics and the provider track route is unknown. In alternate provider-audio modes, `playback=provider-pcm` can reveal gaps and underruns. An interruption wipes queued PCM, invalidates the active frame epoch and applies pause + flush before new frames are written. All output-track writes are nonblocking.

Phone sign-off: test a committed exact save, an inexact save, an alarm blocked after save, ambiguous/review, update/complete/cancel with and without approval, off-topic input, weak Wi-Fi, speaker versus Bluetooth, no installed same-language TTS voice, and background/sign-out during a reply. Capture only timing/counter lines, never audio or transcripts. Run live tests on a verified staging build before deployment.

## Local voice continuity
Reminder-mode replies are played one at a time. The next reply waits for the matching
device TTS completion/stop/error callback instead of flushing the current utterance.
Mic forwarding remains paused across the queue and for a short echo tail. A server
disconnect lets already queued, locally verified replies finish within a bounded window;
Stop, leaving the foreground, or account/consent changes still cancel playback. Provider
PCM remains disabled in Speak, and interrupted turns do not receive an off-topic redirect.

Physical-phone acceptance: check a spoken clarification, a single and multi-reminder
save, a correction requiring review, a non-reminder request, and a disconnect during a
local confirmation. Listen on speaker and Bluetooth. Also confirm Stop and backgrounding
cut playback immediately and no provider speech or transcript is exposed.

### Ready-to-speak and startup
Opening Speak starts one attempt for a signed-in user with prior consent.
First-time consent and the Android permission prompt remain explicit.
Speak now only appears when recording and the first audio submission work;
sound detection is local signal feedback, not a claim the reminder was understood.

The app may warm its HTTPS transport in the foreground after prior consent,
without starting Gemini, requesting a token, or opening the mic. On tap,
microphone initialization can overlap the WebSocket setup, but recording
waits for the server handshake. Local TTS prepares in parallel on tap.
Debug builds record non-identifying token and ready timings for phone QA.

### Local date/time reference
The Live setup carries timezone and current local date/time, and the Edge
prompt derives the local weekday. Existing tool replies refresh the clock
for follow-up turns without creating a second user turn. The app independently
checks the captured utterance date/time before committing any proposed reminder.
A clearly stated 2:00 AM with no date at 8:00 AM resolves to the next calendar
day, while explicit dates and ambiguous times are never silently moved.
A changed device timezone invalidates the old voice session.

The next-occurrence Edge prompt is a source change: deploy it separately to
a verified staging environment before claiming end-to-end behavior on a phone.
