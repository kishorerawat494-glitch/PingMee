# PingMee Architecture

> Historical reference. Current Android builds use native Compose only. See [the current cutover runbook](STAGING-AND-CUTOVER.md) for testing and release steps.

```text
PingMee/
├── android/          # Android App (Gradle Project, namespace: com.pingmee.app, + conditional firebase/FamilyMessagingService)
├── backend/          # Server + WebSocket + Supabase
│   ├── gateway/      # Node.js Gemini Live WebSocket gateway
│   └── supabase/     # Migrations, Edge Functions, setup
├── website/          # Public Web & Legal Pages
│   ├── public/       # Favicon, logos
│   ├── assets/       # CSS, JS, screenshots
│   └── *.html        # index, privacy, terms, delete-account
├── design/           # Branding & Play Store Assets (icons, store-listing, mockups)
├── docs/             # Engineering & Product Docs
├── changelog/        # Release History & versions/
├── scripts/          # Helper automation scripts
├── config/private/   # Sensitive signing/build configs (git-ignored)
├── .gitignore
└── README.md
```
