# PingMee release checklist

- Do not upload a debug APK to Play. For a future release, create and sign an AAB with the developer upload key, configure Play App Signing, and keep the key outside this repository.
- Check the public listing name and relevant trademark registers before launch. PingMee is the current test name.
- Verify notification permission, exact-alarm settings, offline reminders, notification tap, onboarding and upgrades on a real phone. Add and test real account handling and deletion before making it available.
- Confirm the actual privacy disclosures for any enabled cloud or microphone functionality.
- This test build uses Supabase email sign-in with no cloud sync and an optional private Gemini connection. Verify account recovery and deletion, mail delivery and privacy disclosures before enabling accounts in a public release. Do not promote sample-only Gemini access as production-ready cloud AI.
