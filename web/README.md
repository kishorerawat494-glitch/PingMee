# PingMee website (Cloudflare Pages)
Standalone, static multipage public website for `https://pingmeeapp.in`. React + TypeScript + Vite. No Astro, Android modules, Auth client, backend changes, or production secrets. React is used to render static HTML at build time; only `/demo/` loads the browser bundle.

## Local
Use Node 24 and npm. In `web/`: `npm ci`, `npm run check`, `npm run build`, `npm test`, then `npm run preview`. Build output is `dist/`. For real browser QA: `npx playwright install chromium`, run the preview on port 4173, then `node tests/browser.mjs`.

## Folder ownership
- `src/pages/routes.tsx`: URLs and page entry points.
- `src/content/pages`: page copy; `features.ts`: feature cards; `site.ts`: site identity and nav.
- `src/components`, `src/layouts`: reusable website/phone UI; `src/assets/icons`: shared SVG icon registry.
- `src/demo/data.ts`: sample steps and scenarios, not production data.
- `public/logos/`: original PingMee site logo. `public/media/`: optional recording; if an approved real recording becomes available, configure it in `src/content/media.ts` with local MP4, optional poster and captions. Until then the home phone is an illustration with waveform; `/demo/` offers optional simulated playback and manual controls.
- `scripts/render.tsx`: emits a unique HTML document per route, sitemap, robots, redirects, and 404. `dist/` is generated only; don't edit it.

## Cloudflare Pages after approval
1. The dedicated website branch is `website/cloudflare-pages`. Cloudflare builds only the new `web/` folder. Existing `website/` files, `android/`, `backend/`, and GitHub workflows stay unchanged. The existing APK workflow auto-runs on `main`; do not merge website-only updates into `main` without first adding an Android-specific path filter if you want to prevent Android builds there.
2. Workers & Pages → Create → Continue to Pages → Import Git repository. Grant access to only the intended repo. Production branch `website/cloudflare-pages`; framework preset None, root directory `web`, build command `npm run build`, output directory `dist`, Node `24`. No secrets. Include `web/*` in Build watch paths, removing default `*`. Keep API deploy scoped to its own real repo paths.
3. Validate the `pages.dev` deployment in a private/incognito session: all ten routes, no missing images, mobile/desktop, demo, canonical links, and legacy `.html` mappings. Then add `pingmeeapp.in` in Pages > Custom domains. Apex requires Cloudflare DNS; preserve unrelated MX/TXT records when changing nameservers. Verify HTTPS and the final URL before changing OAuth Branding.
4. For Google ownership, verify the domain in Search Console with an account that is Owner/Editor of the OAuth project. Submit homepage and matching privacy URL under Google Auth Branding. A domain change alone doesn't clear a policy flag. Confirm the production app's actual Google scopes, optional location, cloud retention, deletion handling, and voice data behavior against the website copy before submitting. Keep the existing Firebase site and current Android sign-in callback untouched.
5. Once a verified Play Store listing exists, add the official URL. Never expose a draft listing or test APK as public installation.
