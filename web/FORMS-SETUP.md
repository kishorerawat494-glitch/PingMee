# PingMee forms setup

Cloudflare Pages Functions handle same-origin JSON submissions on `POST /api/contact` and `POST /api/waitlist`. They persist records only; they neither send mail nor expose the submitted records. A successful response is returned only after storage confirms the write. An existing waitlist email gets the same response as a new signup, without adding another record.

## Local verification

From the website root with Node 22.13+ (Node 24 recommended), run:

```sh
node --test tests/forms.test.mjs
```

The test applies the D1 schema to in-memory SQLite and wraps it with a D1-compatible test adapter. It never contacts Cloudflare or sends any email. Vite serves static pages and does not execute Pages Functions; its preview alone is not a production forms test.

## Enable on Cloudflare Pages

1. Apply `migrations/0001_pingmee_forms.sql` to a dedicated D1 database. Use a separate database for preview/testing and never seed production with test data.
2. Configure `PINGMEE_FORMS` as a D1 database binding for the required Pages environment. Use the website folder containing `functions/` as the Pages project root; the build output remains `dist`.
3. Deploy through the normal Pages workflow. Confirm that the API responds with JSON. Submit test records only in the preview environment and verify a successful write and duplicate waitlist handling.
4. Assign an owner to review the contact queue in D1 and maintain a retention policy. Review the website privacy wording before public enablement and add platform-level abuse controls if traffic warrants them. Forms use strict Origin validation, bounded JSON requests, server validation, and a honeypot; these do not replace rate limiting. There is no secret in browser code and no automatic email or marketing workflow.

If the binding is missing or a database write fails, the endpoint returns a non-success status; the website should show its error state and keep direct email available.

To plug in another backend, implement the repository interface in `server/forms.mjs` (`joinWaitlist` and `recordContact`) and keep validation and API responses unchanged.

## Website controls

- Before launch, `launch` in `src/content/site.ts` points to `/#early-access`. The header, homepage footer CTA, Features and Planner share it; FAQ always opens the homepage activation area.
- After the public listing is verified, set `mode: 'play'`, use the public Play URL as `href`, and set both labels to “Download on Google Play.” The homepage then replaces its waitlist form with the Play download button.
- Put an approved Android screenshot or muted demo under `public/media/` and return its record from `homeProof()` in `src/content/media.ts`. Images use their native dimensions and alt text. Video can be portrait or landscape, has playback controls, and does not autoplay with reduced motion. Media errors revert to the illustrated example.
- The waitlist records signup; it does not send a launch email automatically. The contact form adds to a private queue; it does not email the address directory. Both direct email alternatives and grievance details remain available on Contact.
