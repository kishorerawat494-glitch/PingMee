# RemindAI 0.9 private gateway

## Routes and model selection

| App feature | Backend route | Default model |
|---|---|---|
| Basic reminders, offline dictation | No server | Android on-device speech and local reminder logic |
| Draft a multi-step checklist | POST /v1/ai, kind=plan | Local sample fixture only; no real provider call |
| Translate typed text | Supabase reminder-assistant | Gemini 4 Live; not handled by this gateway |
| Spoken conversation | POST /v1/live/{start,chunk,stop}, kind=talk | Gemini 4 Live in sample config |
| Voice-to-voice interpretation | Same Live endpoints, kind=interpret | Gemini 4 Live Translate in sample config |

The server opens a Gemini WebSocket only for an opted-in Live session. Android uses native HTTPS to send short PCM audio chunks and receive 24 kHz audio plus temporary captions. It starts the microphone only after connection and permission; leaving the app or closing the screen stops it. No audio or transcript is written to disk by RemindAI. Google may use data sent to Free Tier services to improve its products; don't send sensitive information, and get consent from other speakers. The voice assistant never edits tasks. Checklist drafts still require review and save.

Use older models only as an explicitly configured test alternative, not silent fallback: 3.8 Live for conversation, 3.8 Live Extended Thinking for longer spoken reasoning (may add latency), 3.1 Flash Live / 2.5 Native Audio for legacy compatibility, and 3.5 Live Translate for translation compatibility. Legacy availability must be checked in the same project first. 3.5 Transcribe Live is cloud speech-to-text only and is not enabled because basic voice input stays offline. No automatic paid fallback; calls and sessions have caps. On error, keep local reminders available.

## Deploy one private instance

1. Pick an HTTPS host that supports a long-running Node.js 22+ service (or this Dockerfile) with a single running instance and persistent routes. Session state lives in RAM; do not use per-request serverless functions or load-balance across replicas. Run `npm ci --omit=dev` then `npm start`. Keep public network access on HTTPS only. Keep gateway request bodies, authorization headers and audio out of hosting logs.
2. Set environment variables through the host's private secret/config screen. Make **one** Gemini API key in the chosen Free Tier project, no billing upgrade required for the pilot. Never paste the key into chat, commit it, or enter it in the app.
   - `AI_MODE=real`
   - `GEMINI_API_KEY`: key from AI Studio
   - `AI_GATEWAY_TOKEN`: a separate value, generated privately (e.g. `openssl rand -hex 32`); enter this in Android.
   - `ENABLE_LIVE_AUDIO=true` only when voice streaming is wanted
   - Optional: `GEMINI_LIVE_MODEL`, `GEMINI_LIVE_TRANSLATE_MODEL`; defaults above.
   - Bind to `HOST=0.0.0.0` if the host routes to a container. For a local reverse proxy the default is 127.0.0.1:8080.
3. Open `/health` over HTTPS to check configuration (no secrets returned; this does not test Gemini access). Then open **RemindAI → Settings → AI settings → Use my gateway**, enter its HTTPS base URL and separate gateway access token. The current APK does not expose the optional gateway. Once connected in an approved audio test build, start with a non-sensitive voice sample.
4. To verify gateway mock routing without real credentials: `npm test`. Demo mode is the APK default, leaves the mic off, and makes no calls to Gemini. A real key and real deployment are needed for live connection and testing on a phone.

Pilot safeguards: text 5 calls/min and 80/day; Live 2 active sessions, 30 starts/day and up to 3 minutes per session (foreground only). Limits are per instance and reset on process restart. Google limits are separate; dashboard unlimited requests do not remove token limits. This is a private pilot, not multi-tenant production authentication.

[Google Live API](https://aistudio.google.com/docs/live-api) · [Live translation](https://aistudio.google.com/docs/live-api/live-translate) · [Free Tier terms](https://aistudio.google.com/docs/terms)
