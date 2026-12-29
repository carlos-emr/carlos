<!--
SPDX-License-Identifier: AGPL-3.0-or-later
Copyright (C) 2026 CARLOS Contributors
-->
# FullCalendar 7.2.0 (vendored)

The opt-in Schedule Workspace (`/schedule/workspace`, issue #7452) renders its calendar with these
files. They are the published npm files, byte for byte. Nothing here was edited, minified or
rebuilt, and CARLOS never loads them from a CDN.

| Served file | Source (npm tarball, path inside `package/`) | Licence |
| --- | --- | --- |
| `fullcalendar.global.js` | `fullcalendar@7.2.0`, `all/global.js` | MIT; contains Preact 11 (MIT, Jason Miller) |
| `fullcalendar-scheduler.global.js` | `fullcalendar-scheduler@7.2.0`, `all/global.js` | AGPL-3.0 (one of three FullCalendar Premium licences) |
| `skeleton.css` | `fullcalendar@7.2.0`, `skeleton.css` | MIT |
| `themes/classic/global.js`, `theme.css`, `palette.css` | `fullcalendar@7.2.0`, `themes/classic/` | MIT |
| `locales/{fr,es,pl,pt-br}/global.js` | `fullcalendar@7.2.0`, `locales/<code>/global.js` | MIT |
| `LICENSE-fullcalendar.md` | `fullcalendar@7.2.0`, `LICENSE.md` | |
| `LICENSE-fullcalendar-scheduler.md` | `fullcalendar-scheduler@7.2.0`, `LICENSE.md` | |
| `LICENSE-preact` | `preact@11.3.0`, `LICENSE` | |

The plan for #7452 named minified (`*.min.js`) files. FullCalendar 7 publishes no minified global
bundles, so these are the non-minified `global.js` bundles under file names that say what they
are (964 KB and 408 KB raw). On a packaged install, the nginx front door compresses static JS and
CSS on the fly (`gzip` level 6: ~203 KB and ~77 KB on the wire, scoped strictly to vetted static
asset paths so dynamic/PHI responses stay uncompressed against BREACH) and serves path-versioned
vendor libraries, and first-party assets whose build hash the answering build confirms, with
`Cache-Control: private, max-age=31536000, immutable` on `GET`/`HEAD` `200`/`304` responses
(`debian/assets/nginx/conf.d/carlos-emr-static-http.conf`).
Every dynamic, clinical, redirect, and error response keeps `Cache-Control: no-store` and
`Pragma: no-cache` (`debian/assets/nginx/snippets/carlos-emr-headers.conf`). Subresource Integrity
hashes the decoded bytes, so compression leaves the SHA-384 pins unchanged.

FullCalendar builds Preact into its bundle and names it in no licence file, so Preact's own is kept
here. Its dependency range is `^11.3.0`; the text is the same in 11.0.1 and 11.3.0.

## Tarball integrity (from the npm registry)

- `fullcalendar-7.2.0.tgz`:
  `sha512-s+/yUgRiBFfaPJXHt5soWkKSxygYnYnVrIwmUlmy0mD336iwEbNuJw991Wq3klv+Se0WjYubNNLD6LHT4KanFA==`
- `fullcalendar-scheduler-7.2.0.tgz`:
  `sha512-Y5P3OzyUz9NKBVMu756/unykkkjfB9fywBeIpVu06NvB8H+9cYOpCwZtTuyQ1Z9b02fKr6Em1f+ZaPYwxw+rlA==`

## File checksums (sha256)

```text
e820d4fddd9eddd883bbad2130af22483586448164d5bb3dca6608870abdb1ed  fullcalendar-scheduler.global.js
aa5f9e0dbe4ff296f4ac4d0b58b7cc36385a6d62acd1d34e6336e4e69d63abb6  fullcalendar.global.js
e2ddab88d5b7b1efa7244ee7f8f1b629d533040758701988184ac4334de42428  locales/es/global.js
1a6dd62383f80f97d354e43b233f60b4e72e248742231c81f1a8fb3dde6d4357  locales/fr/global.js
787792faf0d83f78a995e00a7aaae1c5b756b70a193926830f50cd009632a267  locales/pl/global.js
43c0d5ad40c2be1aa25f08265eb9555f443760a8338f1c3836f7e4f35aae86fd  locales/pt-br/global.js
11ccdbeabb02f09b032116d558e5e128cfe36aa0640eebce306a6f0a0438e3e7  skeleton.css
3de84db0d88807a691b480c42d92c0a7e9e26be7aa64e972dac714bdc8f6dbae  themes/classic/global.js
485b3f677b1d6a757b5a1ac68c546c5beaac9d0d23a85dbf87a980d34d3fe8da  themes/classic/palette.css
054411844c6a9b10098aaa54213b74c05dc4f81fc718c88a9a26ae37d3a91211  themes/classic/theme.css
```

Check them with `sha256sum -c` from this directory. `scripts/schedule-workspace-integrity.test.js`
also checks all ten, and `scripts/schedule-workspace-integrity.js` pins the SHA-384
Subresource Integrity value of every file the workspace page links.

## Security review (what the bundles do in the browser)

The workspace page runs under `script-src 'self'; script-src-attr 'none'; connect-src 'self'`.
The bundles were read for anything that would leave that boundary:

- **Network.** The core bundle's `fetch(` calls and the scheduler's belong to URL-based event and
  resource feeds. The workspace never configures a URL feed: it passes function sources that call
  CARLOS's own `/schedule/workspace/events` endpoint. `connect-src 'self'` would refuse any other
  host anyway.
- **Licence key.** The scheduler checks its `licenseKey` locally (an exact string or a date
  pattern) and makes no request.
- **Markup.** The two `innerHTML` uses in the core bundle are Preact's `dangerouslySetInnerHTML`,
  which a content callback reaches only by answering `{ html: ... }`. Every workspace callback
  answers `{ domNodes: [...] }`, built with DOM nodes and `textContent`, so neither runs.
- **Storage and evaluation.** No `eval`, `new Function`, `localStorage`, `sessionStorage` or
  `document.cookie`, and no injected `<style>` elements. Styles come from the linked
  stylesheets.

## Known limits of this release

Found by reading the bundles, and left alone because these files are kept as published. Check
whether a newer release has them before patching anything here.

- **A long slot on the night the clocks go back.** In the timeline, a slot longer than an hour that
  spans the repeated hour (two-hour slots from midnight) counts only its own length: dragging over
  it would select a time that ends an hour early. The workspace is not affected: it asks for
  `timeZone: 'UTC'` and keeps the clinic's clock in it, and no hour is repeated there.
- **A scroll left over from the last view.** `applyTimeScroll` can run one animation frame after its
  view was closed and then reports a `TypeError` in the browser's console. The new view is not
  affected.

## Upgrading

Unpack the new tarballs and copy the same paths under a new `library/fullcalendar/<version>/`
directory. Update the table, the checksums, `LICENSE-preact`, `debian/copyright`, the `allowedAsset` pattern in
`scripts/schedule-workspace-integrity.js`, the versioned asset paths, rejection cases and published
bundle digests in `scripts/schedule-workspace-integrity.test.js` (keeping its unsupported-version
rejection test aligned with the new version), the paths in `scripts/nginx-rate-limit.test.js` and
`debian/assets/tests/test_nginx_front_door.py`, and the links in `WEB-INF/jsp/schedule/workspace.jsp`.
Then run `node scripts/schedule-workspace-integrity.js --write` and repeat the security review
above.
