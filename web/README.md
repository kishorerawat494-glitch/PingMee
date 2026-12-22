# PingMee website (Cloudflare Pages)

Standalone, static multipage public website for `https://www.pingmeeapp.in`. Built with React + TypeScript + Vite (no Astro, no Android modules, and no secrets in the browser bundle). React renders static HTML at build time; the browser loads only lightweight progressive scripts, including the `/how-it-works/` walkthrough and the zero-dependency CSS 3D `home-motion` stage (`src/demo/css-stage.mjs`, no Three.js).

## Local verification

Use Node 24 and npm. `node_modules/` is intentionally kept out of Google Drive to avoid sync bloat and locking — copy `web/` to a temporary build folder (or run in CI) before installing dependencies:

```sh
npm ci
npm run check
npm run build
npm test
node --test tests/forms.test.mjs
```

Build output is `dist/` (26 static HTML routes + `404.html`, `sitemap.xml` with 25 searchable canonical URLs, `robots.txt`, and `_redirects`). `dist/` is generated only; do not hand-edit it. For real browser QA, run `node tests/launch-browser.mjs` against a local loopback server serving `dist/` (or `npm run preview` with Playwright Chromium).

## Folder ownership

- `src/pages/routes.tsx`: all 26 URLs and page entry points.
- `src/content/pages`: page copy (`support.ts` holds `/help/`, `/privacy/`, `/terms/`, `/refund/`, `/delete-account/`, `/contact/`); `features.ts`: feature cards; `site.ts`: site identity and nav.
- `src/components`, `src/layouts`: reusable website/phone UI; `src/assets/icons`: shared SVG icon registry.
- `src/demo/css-stage.mjs`, `src/demo/home-motion.mjs`, `src/demo/scroll-timeline.mjs`: lightweight CSS 3D home motion stage (`prefers-reduced-motion` falls back to readable beats).
- `src/demo/data.ts`: sample steps and scenarios for `/how-it-works/`, not production data.
- `public/logos/`: original PingMee site logo. `public/media/`: optional approved recording (`src/content/media.ts`).
- `scripts/render.tsx`: emits the 26 route HTML documents, `404.html`, sitemap, robots, and redirects.
- `functions/`: Cloudflare Pages Functions for `POST /api/waitlist` and `POST /api/contact`.

## Pushing & Cloudflare Pages deployment

1. **Unified `main` workflow (per root `RULE.md`):** Google Drive is the single source of truth. Run `Push-PingMee.bat --preview` first, then push Android + Backend/CI + Website together to GitHub `main` via the unified `Push-PingMee.bat` launcher (do not use legacy `website/cloudflare-pages` branch pushes or legacy push scripts).
2. **Cloudflare Pages configuration:** Framework preset None, root directory pointing to the website source folder containing `functions/`, build command `npm run build`, output directory `dist`, Node `24`.
3. **Forms & `027` Supabase backend:** `POST /api/contact` and `POST /api/waitlist` write to private Supabase tables via `027_billing_tracking_and_web_forms.sql` RPCs. Configure `SUPABASE_URL` and encrypted server-only `SUPABASE_SERVICE_ROLE_KEY` in Cloudflare Pages settings (never in `VITE_*` variables). Full checklist: [FORMS-SETUP.md](./FORMS-SETUP.md).
4. **Validation before domain/OAuth updates:** Check all 26 static routes + `404.html`, `/how-it-works/` walkthrough, Day/Night themes, English/Hindi switch, mobile/desktop layouts (`320`–`1440` px), canonical links, and legacy redirects. Verify domain ownership in Search Console before updating Google OAuth Branding, and never expose a draft Play listing or test APK publicly.

### Optional website billing configuration

The website works without Supabase browser configuration. Build with `VITE_SUPABASE_URL` and `VITE_SUPABASE_PUBLISHABLE_KEY` (or the legacy **anonymous public** `VITE_SUPABASE_ANON_KEY`) to read the active catalog. Never use a service-role or secret key in a `VITE_` variable. The build adds only the validated configured origin to the output's CSP `connect-src`. Server form secrets belong in the separate Cloudflare Pages secret settings documented in [FORMS-SETUP.md](./FORMS-SETUP.md).

Set `VITE_PINGMEE_WEB_SIGN_IN=true` only after configuring Google in Supabase Auth and allowing the authorized site URL followed by `/pricing/` as an Auth redirect. The official Supabase browser SDK uses PKCE and the site records web sign-ins via the authenticated `027` RPC. Browsing does not require sign-in or a payment gateway.

Pricing defaults to a display-only launch preview. The active catalog controls actual published plan details and billing amounts. Inactive placeholder amounts are deliberately not shown.
