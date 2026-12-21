# Liberation Sans OFL Replacement for the eForm PDF Import (#7427) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the four GPL-2.0 Liberation Sans 1.07.4 faces that `pdfjs-dist` puts in the eForm
PDF import's `vendor/standard_fonts/` with the OFL-1.1 Liberation Sans 2.1.5 faces, and stop a later
`pdfjs-dist` refresh from bringing the old faces back.

**Architecture:** First, freeze what the 1.07.4 faces do today in two tests that must pass before and
after the swap: a Node test of advance widths and a Chromium step in which pdf.js renders through
the vendored files. Then swap the files. They become their own pinned package in `manifest.json`, and a
new Node test reads each face's name table and the licence text, so it fails if a 1.x face or a GPL
licence ever returns. pdf.js options, `read.js` and every other vendored file stay as they are.

**Tech Stack:** `node:test`, Playwright (repo pin 1.61.1) with Chromium, pdf.js 6.5.438 as vendored,
TrueType `name`/`cmap`/`hmtx` tables, Ubuntu `fonts-liberation` 1:2.1.5-3build1.

**Spec:** carlos-emr/carlos#7427, option 1 ("Replace with Liberation Sans 2.x (OFL-1.1)") and its
Acceptance list. The measurements below were made at `release/2026.08` `dac400d406` and are
part of the spec for this plan.

## What was measured

These facts decide the design. Each was checked on 2026-12-21 against the vendored `pdf.worker.min.js` or
the font bytes.

1. **pdf.js fetches these faces only as a last resort.** `read.js` leaves `useSystemFonts` at its browser
   default (`true`). The worker's `fetchStandardFontData` then returns `null` for every standard font
   except Symbol and ZapfDingbats. A non-embedded Helvetica or Arial becomes a CSS `@font-face` whose
   `src` lists `local()` Helvetica, Helvetica Neue, Arial, Arial Nova, Liberation Sans, Arimo, Nimbus
   Sans, DejaVu Sans, FreeSans and others before `url(<standardFontDataUrl>LiberationSans-*.ttf)`. In
   Chromium on a host with any of those fonts, importing a Helvetica/Arial PDF made **zero** requests
   for the vendored faces. The existing browser check therefore never loads them.
2. **pdf.js handles 2.1.5 the same way it handles 1.07.4.** With `useSystemFonts: false`, both sets
   load all four faces over HTTP 200 with no console warning. In the fixture of Task 1, on the
   Chromium that CI installs for the repo's Playwright 1.61.1 (headless shell build 1228), the ink
   extents of all four lines are identical before and after the swap, and the ink pixel counts differ
   by under 1% (largest: 0.65%, F3). Playwright 1.63's Chromium (build 1243) draws extents within 1 px
   of build 1228's. Chromium's `FontFace` (the production `url()` fallback) loads all four 2.1.5 files.
3. **Metrics are kept.** All 218 WinAnsi code points have a glyph in every 2.1.5 face. Advance widths
   (1/1000 em) equal 1.07.4's for every one except U+00B7 MIDDLE DOT: 278 becomes 333 in all four faces.
   Text does not move: pdf.js places each glyph of a non-embedded standard font with its own Helvetica
   widths. Spot values: Regular A 667, m 833; Bold A 722, m 889; € 556; space 278.
4. **The XFA glyph-scaling path cannot be reached.** pdf.js scales Liberation glyphs for XFA-substituted
   fonts (Myriad Pro, Calibri, Segoe UI) only when the factor table's length equals the face's glyph count
   (681 in 1.07.4, 2620 to 2622 in 2.1.5). `read.js` sets `enableXfa: false` and refuses XFA forms,
   so the path is never taken. If it were, scaling would be skipped, not wrong.
5. **Name tables.** 1.07.4: nameID 5 `Version 1.07.4`, nameID 13 `Licensed under the Liberation Fonts
   license, see https://fedoraproject.org/wiki/Licensing/LiberationFontLicense`. 2.1.5: nameID 5
   `Version 2.1.5`, nameID 13 `Licensed under the SIL Open Font License, Version 1.1`.
6. **Source.** `src/main/resources/fonts/liberation/` (Liberation Mono for Jasper/OpenPDF) already comes
   from Ubuntu `fonts-liberation_2.1.5-3build1_all.deb` (Ubuntu 26.04 "resolute"),
   SHA-256 `47f156bc945cfc69cf2f2a0c19b8c82b67a685738d3846673462de6a73266e1b`. Its four Mono faces are
   byte-identical to that deb's. github.com release downloads are blocked from the planning
   environment; the Ubuntu archive is reachable.
7. **Licence text.** The deb's `usr/share/doc/fonts-liberation/copyright` (the repo's Mono `LICENSE.txt`)
   also has a `Files: debian/*` / `License: GPL-2+` stanza. The upstream `LICENSE` in the package's source
   tarball `fonts-liberation_2.1.5.orig.tar.gz` is the OFL-1.1 text alone. It has 102 lines, no GPL text,
   and SHA-256 `93fed46019c38bbe566b479d22148e2e8a1e85ada614accb0211c37b2c61c19b`.
8. **CI gates on `release/2026.08`.** `scripts/ci/check_gpl2_only_compliance.py` (clean-room gate,
   run from the PR base) passes on the base and lists `LICENSE_LIBERATION` in `VERBATIM_EXEMPT_PATHS`.
   `docs/testing/release-2026.08-node-cases.json` pins the SHA-256 and every case of each
   `scripts/*.test.js`, so it must be regenerated after the test changes.
9. **Size.** Each 2.1.5 face is about 410 KB (1.07.4: about 140 KB), so the WAR grows by about 1.1 MB uncompressed.
   No WAR or package size budget exists. `scripts/ci/run-main-release-wire-compatibility.py` reads only
   `WEB-INF/classes` and `WEB-INF/lib`.
10. **No stale faces after an upgrade.** The URLs stay the same. The packaged nginx sends
    `Cache-Control: no-store` on every response (`debian/assets/nginx/snippets/carlos-emr-headers.conf`),
    so a browser cannot keep serving itself a 1.07.4 face.
11. **The bytes ship unchanged.** `.gitattributes` marks `*.ttf` binary and the vendor files `-text`, so
    git never rewrites them. `maven-war-plugin` copies `src/main/webapp` without filtering.
12. **Dry run.** On 2026-12-21 every step of Tasks 1 to 3 was run, uncommitted, in a throwaway worktree
    of this plan's commit. The expected outputs below are what that run produced:
    - Characterization tests 8/8, then 10/10 after the swap.
    - The browser check passed before and after the swap. With the Bold face truncated, it failed.
    - All five file hashes and both archive hashes matched.
    - The clean-room gate passed with 0 detections.
    - The full Node release suite passed (9392 cases), and the inventory diff was as predicted.
    - The five files in `target/carlos-2026.08.0-beta11-SNAPSHOT.war` matched their hashes.

## Decisions

- **Option 1 of the issue.** Option 2 (delete the faces) would leave hosts that have none of the `local()`
  fonts with the generic `sans-serif`. Option 3 (keep the faces) keeps the only GPL-2.0 file in the tree.
- **Faces from `fonts-liberation_2.1.5-3build1_all.deb`**, the same package as the Mono bundle, so CARLOS
  pins one Liberation build.
- **`LICENSE_LIBERATION` is the upstream `LICENSE`** from that package's source tarball. It is the OFL
  text the issue asks for, with no GPL text near the fonts. Alternative, if the owner prefers one source
  file: the deb's `copyright` (SHA-256 `f32df582…`, identical to the Mono `LICENSE.txt`). Choosing it changes
  Task 2's licence assertion from "no GNU General Public License text" to "no Liberation 1.x EULA text".
- **The file names stay `LiberationSans-*.ttf` / `LICENSE_LIBERATION`.** pdf.js requests these exact names.
- **No change to `read.js`.** Whether imports should stop using host fonts (`useSystemFonts: false`) is a
  separate behaviour question; see Out of scope.

## Global Constraints

- Branch from `origin/release/2026.08` (`dac400d406` when planned) and open one PR into
  `release/2026.08`. #7220 landed the PDF import there, and the GPL-3 relicensing (#7424) is on that line.
  Maintainers forward-merge it (`docs/release-process.md`, "Forward and back merges"). Keep the
  `2026.08.0-beta11-SNAPSHOT` version and the SCM tag as they are.
- Session branch `claude/elegant-rubin-grnhjh` is on the remote, branched from `release/2026.08`
  (`dac400d406`), and holds only this plan. Implement on it, or on a branch the owner names. If
  `release/2026.08` has moved on, merge it in (`git merge origin/release/2026.08`); never rebase or
  force-push.
- The fonts and licence are byte-for-byte unmodified copies with these SHA-256 values:
  - `LiberationSans-Regular.ttf` `075e71be4c58beda172ecb574a799308f04c3d054c6a5b7434954d3b0f1b28d8`
  - `LiberationSans-Bold.ttf` `b72c65e551d653b54217ffad0d1454ce0657e4e8d4a28bcc79e0acd2598f4bf3`
  - `LiberationSans-Italic.ttf` `4ccb79043bd3a6d131b5a53901abb21261b1417f6052b38a9fa9716a4e5a3d81`
  - `LiberationSans-BoldItalic.ttf` `64263238517af60213cdb469165fc7e9acd0c09c35f4155f924a379f97125a57`
  - `LICENSE_LIBERATION` `93fed46019c38bbe566b479d22148e2e8a1e85ada614accb0211c37b2c61c19b`
- Archives:
  - `https://archive.ubuntu.com/ubuntu/pool/main/f/fonts-liberation/fonts-liberation_2.1.5-3build1_all.deb`
    `47f156bc945cfc69cf2f2a0c19b8c82b67a685738d3846673462de6a73266e1b`
  - `https://archive.ubuntu.com/ubuntu/pool/main/f/fonts-liberation/fonts-liberation_2.1.5.orig.tar.gz`
    `9a823ccb33c8a8a865e84b982bcdc44d03ba4914adb91e6000df035dc0e55936`
- Do not change `pdfjs-dist` (6.5.438), the Foxit faces, `read.js`, `scripts/ci/check_gpl2_only_compliance.py`
  or any workflow.
- New source files carry the short header from `docs/copyright-header-carlos.md`
  (`SPDX-License-Identifier: GPL-3.0-or-later`, `Copyright (C) 2026 CARLOS Contributors`). Existing
  files keep their headers. JSON fixtures carry none.
- Node 22, and JDK 25 for Task 3, as CI's `setup-java` provides. Conventional Commits, signed off
  (`git commit -s`), ending with the session's attribution trailers.
- Use "CARLOS EMR" in user-facing text. Name no patient and no real person in fixtures.

## Review Focus

1. **A wholesale `pdfjs-dist` refresh.** Someone copies `standard_fonts/` from a new `pdfjs-dist` and
   re-hashes the manifest. The build must fail because of the bytes (name-table version and licence),
   not only because of the manifest. Pinned in Task 2, Step 1 (`LIBERATION_IDENTITY_TEST`).
2. **A host with none of the `local()` fonts** (a minimal Linux kiosk). The `url()` fallback then fires,
   and Chromium must accept the 2.1.5 files and draw the same extents. Pinned in Task 1, Step 4
   (`FontFace` loads and extents in the browser step).
3. **Arial-named fonts, not only Helvetica.** Forms exported from Office name `Arial,Bold` or
   `Arial-BoldItalicMT`. The Task 1 fixture uses both name families across all four faces.
4. **Non-ASCII WinAnsi text** (French accents, €, curly quotes, bullets, dashes on Canadian forms). Each one
   needs a glyph and an unchanged width. Pinned in Task 1, Step 2 over all 218 code points.
5. **The one width that changed** (U+00B7). It is excluded from the frozen-width check, but pinned at 333 so
   a future face change is noticed. Pinned in Task 2, Step 1.

## File Map

| File | Task | Change |
|---|---|---|
| `scripts/lib/truetype-metrics.js` | 1 | Create: minimal TrueType reader (name, cmap 3/1 format 4, hmtx) |
| `scripts/fixtures/eform/liberation-sans-winansi-widths.json` | 1 | Create: 1.07.4 WinAnsi advance widths, generated before the swap |
| `scripts/eform-pdf-import.test.js` | 1, 2 | Add width, identity and licence tests; widen the manifest purl rule |
| `scripts/eform-pdf-import-browser-check.js` | 1 | Add `checkStandardFontFallback(page)` |
| `src/main/webapp/library/eforms/pdf/vendor/standard_fonts/LiberationSans-*.ttf`, `LICENSE_LIBERATION` | 2 | Replace |
| `src/main/webapp/library/eforms/pdf/vendor/manifest.json` | 2 | Move five entries out of `pdfjs-dist` into a `fonts-liberation` package |
| `src/main/webapp/library/eforms/pdf/README.md` | 2 | Record the package and the refresh rule |
| `docs/testing/release-2026.08-node-cases.json` | 3 | Regenerate |

---

### Task 1: Freeze today's Liberation Sans behaviour (passes on 1.07.4)

The tests here are characterization tests. They pass before any font changes; Task 2 shows that they
still pass afterwards.

**Files:**
- Create: `scripts/lib/truetype-metrics.js`
- Create: `scripts/fixtures/eform/liberation-sans-winansi-widths.json`
- Modify: `scripts/eform-pdf-import.test.js`
- Modify: `scripts/eform-pdf-import-browser-check.js`

**Interfaces:**
- Produces (CommonJS, `scripts/lib/truetype-metrics.js`):
  - `readTrueType(buffer: Buffer) -> { name(id: number): string | undefined, advance(codePoint: number): number | undefined }`.
    `name` reads the Windows Unicode English record (platform 3, encoding 1, language 0x409, UTF-16BE).
    `advance` returns `Math.round(advanceWidth * 1000 / unitsPerEm)` for the glyph that the (3,1) format 4
    `cmap` maps the code point to. It returns `undefined` when the glyph is 0. Glyphs at or past
    `hhea.numberOfHMetrics` take the last long metric. Throw `Error` when `name`, `cmap`, `head`, `hhea`
    or `hmtx` is missing, or when there is no (3,1) format 4 subtable.
  - `WIN_ANSI_CODE_POINTS: readonly number[]`: 218 entries. 0x20–0x7E, 0xA0–0xFF, and the 27 Unicode
    values of WinAnsi 0x80–0x9F: U+20AC, 201A, 0192, 201E, 2026, 2020, 2021, 02C6, 2030, 0160, 2039, 0152,
    017D, 2018, 2019, 201C, 201D, 2022, 2013, 2014, 02DC, 2122, 0161, 203A, 0153, 017E, 0178.
- Produces (test file constants, reused by Task 2): `LIBERATION_FACES = ['Regular', 'Bold', 'Italic', 'BoldItalic']`,
  `MIDDLE_DOT = 0xb7`, `fontsDir` (the vendor `standard_fonts` directory), and
  `codePointKey(cp) -> 'U+' + four upper-case hex digits`.
- Produces (browser check): `async function checkStandardFontFallback(page)`.

- [ ] **Step 1: Write `scripts/lib/truetype-metrics.js`** to the interface above. It has no dependencies:
  read the table directory at offset 12, `head.unitsPerEm` at byte 18, `hhea.numberOfHMetrics` at byte 34,
  and the format 4 segments (endCode, startCode, idDelta, idRangeOffset).

- [ ] **Step 2: Generate the width fixture from the 1.07.4 faces now in the tree, before any font changes**

```bash
node -e "
const fs = require('fs'), { readTrueType, WIN_ANSI_CODE_POINTS } = require('./scripts/lib/truetype-metrics');
const dir = 'src/main/webapp/library/eforms/pdf/vendor/standard_fonts', widths = {};
for (const face of ['Regular', 'Bold', 'Italic', 'BoldItalic']) {
  const f = readTrueType(fs.readFileSync(dir + '/LiberationSans-' + face + '.ttf'));
  widths[face] = Object.fromEntries(WIN_ANSI_CODE_POINTS.map((cp) =>
    ['U+' + cp.toString(16).toUpperCase().padStart(4, '0'), f.advance(cp)]));
}
fs.writeFileSync('scripts/fixtures/eform/liberation-sans-winansi-widths.json',
  JSON.stringify({ source: 'Liberation Sans 1.07.4, pdfjs-dist 6.5.438 standard_fonts', widths }, null, 2) + '\n');"
```

Expected: four objects of 218 entries each, with no `null`. Regular has `U+0041` 667, `U+006D` 833 and
`U+00B7` 278; Bold has `U+0041` 722 and `U+006D` 889. Any other values mean the reader is wrong: fix
it, not the fixture.

- [ ] **Step 3: Add the width test to `scripts/eform-pdf-import.test.js`.** Below the existing
  `require`s, add `const { readTrueType, WIN_ANSI_CODE_POINTS } = require('./lib/truetype-metrics');`
  and the four constants from Interfaces. Append after the last test:

```js
test('Liberation Sans faces keep the 1.07.4 advance widths for every WinAnsi character but the middle dot', () => {
    const { widths } = JSON.parse(fs.readFileSync(path.resolve(__dirname, 'fixtures/eform/liberation-sans-winansi-widths.json'), 'utf8'));
    assert.equal(WIN_ANSI_CODE_POINTS.length, 218);
    for (const face of LIBERATION_FACES) {
        const font = readTrueType(fs.readFileSync(path.join(fontsDir, `LiberationSans-${face}.ttf`)));
        for (const cp of WIN_ANSI_CODE_POINTS) {
            assert.notEqual(font.advance(cp), undefined, `${face} ${codePointKey(cp)} has no glyph`);
            // pdf.js positions non-embedded Helvetica glyphs with its own widths; 2.x follows Arial's 333 here.
            if (cp !== MIDDLE_DOT) assert.equal(font.advance(cp), widths[face][codePointKey(cp)], `${face} ${codePointKey(cp)}`);
        }
    }
});
```

Run: `node --test scripts/eform-pdf-import.test.js`. Expected: PASS (8 tests).

- [ ] **Step 4: Add `checkStandardFontFallback(page)` to `scripts/eform-pdf-import-browser-check.js`**,
  after `checkStalledOcr`, and call it in `run()` right after `page.goto(...)` (line 464), before the
  JPEG fixture is drawn. The step:
  - Builds this PDF with the file's existing `pdf(objects)` helper. The expected extents below depend on
    these bytes:

    ```js
    const text = 'BT /F1 24 Tf 20 160 Td (Patient Name Helvetica) Tj ET BT /F2 24 Tf 20 120 Td (Bold Arial,Bold) Tj ET ' +
        'BT /F3 24 Tf 20 80 Td (Oblique Helvetica) Tj ET BT /F4 24 Tf 20 40 Td (BoldItalic Arial) Tj ET';
    pdf([
        '<< /Type /Catalog /Pages 2 0 R >>',
        '<< /Type /Pages /Count 1 /Kids [3 0 R] >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 200] /Resources << /Font << /F1 5 0 R /F2 6 0 R /F3 7 0 R /F4 8 0 R >> >> /Contents 4 0 R >>',
        '<< /Length ' + text.length + ' >>\nstream\n' + text + '\nendstream',
        '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
        '<< /Type /Font /Subtype /TrueType /BaseFont /Arial,Bold >>',
        '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Oblique >>',
        '<< /Type /Font /Subtype /TrueType /BaseFont /Arial-BoldItalicMT >>',
    ]);
    ```

  - Adds temporary `response` and `console` listeners with `page.on`, and removes them with `page.off`
    before returning. It records `[status, basename]` for each URL containing
    `/standard_fonts/LiberationSans-`, and the text of each `warning` or `error` message.
  - In one `page.evaluate`, passes the PDF bytes as base64 and imports `/library/eforms/pdf/vendor/pdf.min.js`.
    It sets `workerSrc` to `/library/eforms/pdf/vendor/pdf.worker.min.js` and calls `getDocument` with
    `read.js`'s options (`standardFontDataUrl: '/library/eforms/pdf/vendor/standard_fonts/'`,
    `wasmUrl: '/library/eforms/pdf/vendor/wasm/'`, `maxImageSize: 16000000`, `isEvalSupported: false`,
    `stopAtErrors: true`, `enableXfa: false`) plus `useSystemFonts: false`. It renders page 1 at scale 2,
    then `await task.destroy()`. For each line it returns `{ minX, maxX, ink }`: dark pixels (red < 128)
    in rows `(200 - y - 24) * 2` to `(200 - y + 8) * 2`, for y = 160, 120, 80, 40 (F1 to F4).
  - In a second `page.evaluate`, after the font responses are recorded, loads each face with
    `new FontFace(name, 'url(/library/eforms/pdf/vendor/standard_fonts/LiberationSans-<face>.ttf)').load()`
    and returns which faces loaded.
  - Asserts:
    - The four responses are `200` for the Regular, Bold, Italic and BoldItalic files, recorded before the
      `FontFace` probe.
    - No console warning or error.
    - Every line has `ink > 0`.
    - `minX` and `maxX` are within 2 px of
      `{ F1: [44, 541], F2: [43, 382], F3: [43, 413], F4: [41, 376] }`. These are build 1228's values,
      the Chromium CI installs. Build 1243 draws `[44, 540]` and `[43, 383]`, inside the tolerance.
    - All four `FontFace` loads succeed.

  The existing route handler already serves these files: it intercepts the worker's font fetches,
  and no change to the loopback server is needed. If a Chromium change ever stopped that, the 200
  assertion fails, so nothing passes silently. pdf.js reports a face it cannot parse as a
  `warning`-type console message from its worker. When planning, a face truncated to 20 KB gave
  `Warning: Unknown/unsupported post table version`, zero ink on its line and a `FontFace` failure.
  Each of the three assertions catches it alone.

- [ ] **Step 5: Run both checks on the unchanged 1.07.4 faces**

Run, as CI's `script-regressions.yml` does:
`npm ci --ignore-scripts --no-audit --no-fund && npx --no-install playwright install chromium`,
then `node --test scripts/eform-pdf-import.test.js && node scripts/eform-pdf-import-browser-check.js`.
The install step fetches the pinned Playwright 1.61.1's Chromium (headless shell build 1228). Without
it, the check stops with `Executable doesn't exist at .../chromium_headless_shell-1228/...`. If the
default browsers path is read-only, point `PLAYWRIGHT_BROWSERS_PATH` at a writable directory for both
commands. Another Chromium can be used with `CHROMIUM_PATH=<binary>` (the script passes it as
`executablePath`), but the expected extents are build 1228's.
Expected: the tests PASS, and the browser check ends with
`Import, detection, OCR, undo, serialization and reopen passed.` If build 1228 draws an extent more
than 2 px from the expected values, stop and report the measurement; do not widen the tolerance.

- [ ] **Step 6: Prove the browser step can fail.** Truncate one face, keeping its name:
  `f=src/main/webapp/library/eforms/pdf/vendor/standard_fonts/LiberationSans-Bold.ttf; t=$(mktemp); head -c 20000 "$f" > "$t" && cp "$t" "$f"`.
  Run `node scripts/eform-pdf-import-browser-check.js`. Expected: exit 1 with an `AssertionError` from
  `checkStandardFontFallback`. In the dry run, the console assertion failed first, on
  `Warning: Unknown/unsupported post table version -16843009`. Restore with `git checkout -- "$f"`
  and confirm `git status --short` shows no change under `vendor/`.

- [ ] **Step 7: Commit**

```bash
git add scripts/lib/truetype-metrics.js scripts/fixtures/eform/liberation-sans-winansi-widths.json \
  scripts/eform-pdf-import.test.js scripts/eform-pdf-import-browser-check.js
git commit -s -m "test(eform): freeze pdf.js Liberation Sans widths and fallback rendering (#7427)"
```

### Task 2: Ship Liberation Sans 2.1.5 (OFL-1.1) as its own pinned package

**Files:**
- Replace: `src/main/webapp/library/eforms/pdf/vendor/standard_fonts/LiberationSans-{Regular,Bold,Italic,BoldItalic}.ttf`, `standard_fonts/LICENSE_LIBERATION`
- Modify: `src/main/webapp/library/eforms/pdf/vendor/manifest.json`
- Modify: `src/main/webapp/library/eforms/pdf/README.md`
- Modify: `scripts/eform-pdf-import.test.js`

**Interfaces:**
- Consumes: `readTrueType`, `LIBERATION_FACES`, `MIDDLE_DOT`, `fontsDir` from Task 1.

- [ ] **Step 1: Write the failing tests** (append to `scripts/eform-pdf-import.test.js`)

```js
// LIBERATION_IDENTITY_TEST: a pdfjs-dist refresh must not bring back the GPL-2 1.07.4 faces (#7427).
test('Liberation Sans faces are the OFL-1.1 2.1.5 release, pinned apart from pdfjs-dist', () => {
    const manifest = JSON.parse(fs.readFileSync(path.join(fontsDir, '../manifest.json'), 'utf8'));
    const owner = (rel) => manifest.packages.find((p) => Object.hasOwn(p.files, rel));
    for (const face of LIBERATION_FACES) {
        const font = readTrueType(fs.readFileSync(path.join(fontsDir, `LiberationSans-${face}.ttf`)));
        assert.equal(font.name(5), 'Version 2.1.5', face);
        assert.equal(font.name(13), 'Licensed under the SIL Open Font License, Version 1.1', face);
        assert.equal(font.advance(MIDDLE_DOT), 333, face);
        assert.equal(owner(`standard_fonts/LiberationSans-${face}.ttf`)?.name, 'fonts-liberation', face);
    }
    const fonts = owner('standard_fonts/LICENSE_LIBERATION');
    assert.equal(fonts?.name, 'fonts-liberation');
    assert.equal(fonts.license, 'OFL-1.1');
    const licence = fs.readFileSync(path.join(fontsDir, 'LICENSE_LIBERATION'), 'utf8');
    assert.match(licence, /SIL OPEN FONT LICENSE Version 1\.1/);
    assert.doesNotMatch(licence, /LIBERATION FONT SOFTWARE|General Public License/i);
});

test('no vendored PDF or OCR licence text is under the GNU General Public License', () => {
    const vendorDir = path.join(fontsDir, '..');
    const manifest = JSON.parse(fs.readFileSync(path.join(vendorDir, 'manifest.json'), 'utf8'));
    for (const rel of manifest.packages.flatMap((p) => Object.keys(p.files)).filter((rel) => /LICENSE/i.test(rel))) {
        assert.doesNotMatch(fs.readFileSync(path.join(vendorDir, rel), 'utf8'), /General Public License/i, rel);
    }
});
```

In the existing test `vendored PDF and OCR assets match vendor/manifest.json SHA-256 digests with no untracked files`,
replace `assert.match(pkg.purl, /^pkg:npm\/.+@.+$/);` with:

```js
assert.match(pkg.purl, /^pkg:(npm|deb)\/.+@.+$/);
if (pkg.purl.startsWith('pkg:deb/')) {
    assert.ok(Array.isArray(pkg.downloads) && pkg.downloads.length > 0, pkg.name + ' downloads');
    for (const d of pkg.downloads) {
        assert.match(d.url, /^https:\/\/archive\.ubuntu\.com\/ubuntu\/pool\//);
        assert.match(d.sha256, /^[0-9a-f]{64}$/);
    }
}
```

- [ ] **Step 2: Run to see the new tests fail**

Run: `node --test scripts/eform-pdf-import.test.js`.
Expected: FAIL. `Version 1.07.4` is not `Version 2.1.5`, and `LICENSE_LIBERATION` matches
`General Public License`. The other eight tests pass.

- [ ] **Step 3: Fetch, verify and copy the files** (in a scratch directory outside the repo)

```bash
repo=$(git rev-parse --show-toplevel) && work=$(mktemp -d) && cd "$work"
base=https://archive.ubuntu.com/ubuntu/pool/main/f/fonts-liberation
curl -fsSLO "$base/fonts-liberation_2.1.5-3build1_all.deb"
curl -fsSLO "$base/fonts-liberation_2.1.5.orig.tar.gz"
printf '%s  %s\n' 47f156bc945cfc69cf2f2a0c19b8c82b67a685738d3846673462de6a73266e1b fonts-liberation_2.1.5-3build1_all.deb \
  9a823ccb33c8a8a865e84b982bcdc44d03ba4914adb91e6000df035dc0e55936 fonts-liberation_2.1.5.orig.tar.gz | sha256sum -c
mkdir deb && dpkg-deb -x fonts-liberation_2.1.5-3build1_all.deb deb
tar -xzf fonts-liberation_2.1.5.orig.tar.gz liberation-fonts-2.1.5/LICENSE
dest="$repo/src/main/webapp/library/eforms/pdf/vendor/standard_fonts"
cp deb/usr/share/fonts/truetype/liberation/LiberationSans-{Regular,Bold,Italic,BoldItalic}.ttf "$dest"/
cp liberation-fonts-2.1.5/LICENSE "$dest"/LICENSE_LIBERATION
sha256sum "$dest"/LiberationSans-*.ttf "$dest"/LICENSE_LIBERATION
```

Expected: both archives `OK`, and the five file hashes equal the ones in Global Constraints. If an
archive hash differs, stop: the pool file is not the one this plan was written against.

- [ ] **Step 4: Edit `manifest.json`.** Delete the four `standard_fonts/LiberationSans-*.ttf` entries
  and `standard_fonts/LICENSE_LIBERATION` from `pdfjs-dist`'s `files`. Add this package after
  `pdfjs-dist`:

```json
{
  "name": "fonts-liberation",
  "version": "1:2.1.5-3build1",
  "license": "OFL-1.1",
  "purl": "pkg:deb/ubuntu/fonts-liberation@1:2.1.5-3build1?arch=all&distro=resolute",
  "downloads": [
    { "url": "https://archive.ubuntu.com/ubuntu/pool/main/f/fonts-liberation/fonts-liberation_2.1.5-3build1_all.deb", "sha256": "47f156bc945cfc69cf2f2a0c19b8c82b67a685738d3846673462de6a73266e1b" },
    { "url": "https://archive.ubuntu.com/ubuntu/pool/main/f/fonts-liberation/fonts-liberation_2.1.5.orig.tar.gz", "sha256": "9a823ccb33c8a8a865e84b982bcdc44d03ba4914adb91e6000df035dc0e55936" }
  ],
  "files": {
    "standard_fonts/LICENSE_LIBERATION": "93fed46019c38bbe566b479d22148e2e8a1e85ada614accb0211c37b2c61c19b",
    "standard_fonts/LiberationSans-Bold.ttf": "b72c65e551d653b54217ffad0d1454ce0657e4e8d4a28bcc79e0acd2598f4bf3",
    "standard_fonts/LiberationSans-BoldItalic.ttf": "64263238517af60213cdb469165fc7e9acd0c09c35f4155f924a379f97125a57",
    "standard_fonts/LiberationSans-Italic.ttf": "4ccb79043bd3a6d131b5a53901abb21261b1417f6052b38a9fa9716a4e5a3d81",
    "standard_fonts/LiberationSans-Regular.ttf": "075e71be4c58beda172ecb574a799308f04c3d054c6a5b7434954d3b0f1b28d8"
  }
}
```

- [ ] **Step 5: Update `src/main/webapp/library/eforms/pdf/README.md`.** Change "from the following npm
  distributions" to "from the following packages". Change "refresh them," (it starts line 10; "Use
  `npm pack` with the exact versions below to" ends line 9) to "refresh the npm packages,". Change the
  pdfjs-dist bullet's "standard_fonts and wasm except QuickJS" to "standard_fonts except the Liberation
  Sans files, and wasm except QuickJS". Append:

```markdown
* fonts-liberation 1:2.1.5-3build1 (Ubuntu 26.04, SIL Open Font License 1.1):
  standard_fonts/LiberationSans-Regular.ttf, -Bold, -Italic and -BoldItalic from
  usr/share/fonts/truetype/liberation/ in fonts-liberation_2.1.5-3build1_all.deb, and
  standard_fonts/LICENSE_LIBERATION, which is liberation-fonts-2.1.5/LICENSE from the package's
  source, fonts-liberation_2.1.5.orig.tar.gz. Both archive URLs and digests are in
  `vendor/manifest.json`. The same package supplies the Liberation Mono faces in
  `src/main/resources/fonts/liberation/`.

pdfjs-dist ships Liberation Sans 1.07.4 under GPL-2.0 only, with a font exception. That licence
cannot be upgraded to the GPL-3.0-or-later and AGPL-3.0-or-later licences CARLOS is moving to
(#7427), so Liberation Sans 2.1.5 under the SIL Open Font License 1.1 replaces it. When
refreshing pdfjs-dist, do not copy its LiberationSans-*.ttf or LICENSE_LIBERATION.
`scripts/eform-pdf-import.test.js` reads each face's version and licence and fails if a 1.x
face or a GPL licence text returns.

pdf.js uses these faces only for PDFs that do not embed Helvetica or Arial, and only when the
browser has none of the substitutes it tries first (Helvetica, Arial, Liberation Sans, Arimo,
Nimbus Sans, DejaVu Sans and others). Liberation Sans 2.1.5 keeps the 1.07.4 advance width of
every WinAnsi character except the middle dot (U+00B7, 278 to 333 of 1000 em). Text does not
move, because pdf.js places each glyph with its own Helvetica widths.
```

- [ ] **Step 6: Run everything that covers the swap**

Run: `node --test scripts/eform-pdf-import.test.js && node scripts/eform-pdf-import-browser-check.js`.
Expected: all 10 tests PASS. The browser check passes with the same expected extents that Task 1 froze, and ends with
`Import, detection, OCR, undo, serialization and reopen passed.`

Run: `grep -rli 'general public license' src/main/webapp/library/eforms/pdf/vendor/`.
Expected: no output.

Run: `python3 -I scripts/ci/check_gpl2_only_compliance.py --repo . --base-allowlist scripts/ci/cleanroom/gpl2_only_allowlist.json --allowlist scripts/ci/cleanroom/gpl2_only_allowlist.json --json`.
Expected: exit 0, `"ok": true`, `"totalDetected": 0`.

- [ ] **Step 7: Commit**

```bash
git add src/main/webapp/library/eforms/pdf/vendor/standard_fonts/ \
  src/main/webapp/library/eforms/pdf/vendor/manifest.json \
  src/main/webapp/library/eforms/pdf/README.md scripts/eform-pdf-import.test.js
git commit -s -m "fix(eform): ship OFL Liberation Sans 2.1.5 with the PDF import, not GPL-2 1.07.4 (#7427)"
```

### Task 3: Release-line inventory and branch verification

**Files:**
- Modify: `docs/testing/release-2026.08-node-cases.json` (generated)

- [ ] **Step 1: Run the full Node release suite.** It needs what CI's `script-regressions.yml` sets up:
  - Node 22.
  - JDK 25 first on `PATH`. `scripts/deb-upgrade-snapshot.test.js` compiles with `javac --release 25`;
    under JDK 21 all 66 of its cases fail with `error: release version 25 not supported`.
  - The Step 5 Chromium from Task 1.
  - `CARLOS_CTL_SRC` set to a `carlos-ctl` checkout at the release in `debian/carlos-ctl.pin`
    (`tag=1.5.1`, `fallback=445f11d2a45ed9b7ee2cb09123eb6a5b4f7d09de`), for example
    `git -C <carlos-ctl clone> worktree add --detach <dir> 1.5.1`.

  Run `node scripts/run-node-release-tests.js --output target/node-ci-results.json`.
  Expected: `Node release tests: all cases passed`, with zero failures, cancellations, skips or todos
  (9392 cases, about 3 minutes in the dry run). On any failure the script exits 1 with
  `Node release readiness incomplete`, and Step 2 then refuses the report.

- [ ] **Step 2: Regenerate the inventory**

```bash
python3 -m venv /tmp/inv && /tmp/inv/bin/pip install --require-hashes -r scripts/ci/requirements.txt
/tmp/inv/bin/python scripts/ci/generate-node-case-inventory.py \
  --report target/node-ci-results.json --output docs/testing/release-2026.08-node-cases.json --replace
git diff --stat docs/testing/release-2026.08-node-cases.json
```

Expected: the generator prints its file and case counts (`{"files": 655, "cases": 9392}` in the dry
run). The diff touches only `scripts/eform-pdf-import.test.js` entries. Its file hash changes, three
cases are added (the width, identity and licence tests), the seven existing cases keep their names
with new line numbers, and no other file's entries move. CI's "Verify the CARLOS EMR 2026.08 Node
case inventory" step regenerates this file and fails on any difference, so commit exactly what the
generator wrote.

- [ ] **Step 3: Check the packaged WAR.** Run `mvn -q -DskipTests package` (JDK 25; about 6 minutes
  in the dry run, starting from an empty `~/.m2`). Then, for each of the five files, compare
  `unzip -p target/carlos-*.war library/eforms/pdf/vendor/standard_fonts/<file> | sha256sum` with the
  Global Constraints hash. Expected: all five match. Run `git diff --stat origin/release/2026.08...HEAD`.
  Expected: only the files in the File Map, plus this plan.

- [ ] **Step 4: Commit and hand off**

```bash
git add docs/testing/release-2026.08-node-cases.json
git commit -s -m "test(ci): record the Liberation Sans checks in the 2026.08 Node inventory (#7427)"
```

Push, and open the PR into `release/2026.08` only once the owner approves. Fill in the PR
template headings. In "How Was This Tested?", put the before and after browser-check extents and
the three gate results. Say that `Fixes #7427` closes the issue only when the forward merge reaches the default branch.

## Acceptance Mapping (#7427)

| Acceptance line | Where |
|---|---|
| No GPL-2.0-only font remains under `vendor/` | Task 2: swap, identity test, `grep` |
| `manifest.json`, the test, the vendor README and the licence file match what ships | Task 2, Steps 1, 4 and 5; Task 3, Step 3 (WAR hashes) |
| Browser check passes, including non-embedded Helvetica/Arial | Task 1, Step 4 (four faces, both name families); Task 2, Step 6 |
| A later `pdfjs-dist` refresh keeps the replacement | Task 2: identity test reads the bytes; README refresh rule |

## Out of Scope (record in the PR)

- **Host fonts decide imported backgrounds.** With `useSystemFonts` at its default, a Windows workstation
  draws non-embedded Helvetica as Arial, while a Linux one may use DejaVu Sans, which is not
  metric-compatible. The stored background PNG then depends on the workstation. Setting
  `useSystemFonts: false` in `read.js` would make the vendored faces decide, as `docs/pdf-font-policy.md`
  requires for server-side PDFs (#5046). That is a behaviour change for its own issue.
- `scripts/ci/check_gpl2_only_compliance.py` keeps `LICENSE_LIBERATION` in `VERBATIM_EXEMPT_PATHS`.
  After the swap the entry is stale but harmless. CI runs the base branch's copy, so remove it in a
  later clean-room change.
- `debian/copyright` (`Files: *`, GPL-2+) and `NOTICE.md` list none of the vendored webapp assets
  (pdf.js, tesseract.js, fonts). This predates the change; it belongs to the relicensing review (#7424).
