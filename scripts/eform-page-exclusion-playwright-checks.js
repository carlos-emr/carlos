/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * Browser check for the non-page exclusion pass and the signature check in COMPUTE_PAGE_GEOMETRY_JS.
 *
 * WHY THIS EXISTS AS A BROWSER CHECK: every excludedCount assertion in
 * EFormBrowserPdfServiceUnitTest feeds readPageGeometry a hand-built Map, so the DOM traversal
 * itself was never executed by any test. A scan that could not fire on 98.7% of the real corpus
 * passed the whole Java suite. Only running the real script against a real DOM catches that.
 *
 * The script under test is not duplicated here — it is EXTRACTED from the Java source, so this
 * check cannot drift from what ships. If the extraction stops matching, the check fails loudly
 * rather than silently testing a stale copy.
 *
 * Run: npm run test:eform-page-exclusion-playwright   (no Tomcat, no database)
 * Optional: CHROME_PATH=/path/to/chrome-or-chromium
 */
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const h=require('./lib/playwright-harness');
let browser;

const SERVICE_JAVA = path.join(__dirname, '..', 'src', 'main', 'java', 'io', 'github',
    'carlos_emr', 'carlos', 'eform', 'util', 'EFormBrowserPdfService.java');

/**
 * Pulls a `static final String NAME = "..." + "...";` constant out of the Java source and
 * unescapes it back into runnable JavaScript.
 */
function extractJavaStringConstant(source, name) {
    const start = source.indexOf(`static final String ${name} =`);
    if (start < 0) {
        throw new Error(`Could not find constant ${name} — extraction is stale, fix this check.`);
    }
    // The constant ends at the first semicolon that is outside both string literals and comments.
    // Comments must be skipped explicitly: the JS is interleaved with // explainers that themselves
    // contain quotes and semicolons, and treating those as code opens a bogus string literal.
    let i = source.indexOf('=', start) + 1;
    let inString = false;
    let escaped = false;
    const literals = [];
    let current = null;
    for (; i < source.length; i++) {
        const c = source[i];
        if (inString) {
            if (escaped) { current += c; escaped = false; continue; }
            if (c === '\\') { current += c; escaped = true; continue; }
            if (c === '"') { literals.push(current); current = null; inString = false; continue; }
            current += c;
            continue;
        }
        if (c === '/' && source[i + 1] === '/') {
            i = source.indexOf('\n', i);
            if (i < 0) { break; }
            continue;
        }
        if (c === '/' && source[i + 1] === '*') {
            i = source.indexOf('*/', i) + 1;
            if (i < 1) { break; }
            continue;
        }
        if (c === '"') { inString = true; current = ''; continue; }
        if (c === ';') { break; }
    }
    if (literals.length === 0) {
        throw new Error(`Constant ${name} yielded no string literals — extraction is stale.`);
    }
    return literals.join('')
        .replace(/\\n/g, '\n')
        .replace(/\\t/g, '\t')
        .replace(/\\"/g, '"')
        .replace(/\\\\/g, '\\');
}

/** body > form > [page1, interstitial, page2] — the shape 220 of 223 stored forms use. */
const FORM_WRAPPED = `
<body>
  <form method="post" name="FormName" id="FormName">
    <div id="page1" style="height:200px">page one content</div>
    <div id="carlos-interstitial" style="height:60px">RETURN THIS FORM TO THE CLINIC</div>
    <div id="page2" style="height:200px">page two content</div>
  </form>
</body>`;

/** body > [page1, interstitial, page2] — the shape the original scan handled. */
const DIRECT_CHILD = `
<body>
  <div id="page1" style="height:200px">page one content</div>
  <div id="carlos-interstitial" style="height:60px">RETURN THIS FORM TO THE CLINIC</div>
  <div id="page2" style="height:200px">page two content</div>
</body>`;

/** No interstitial at all — must stay at zero, or the pass would flag every ordinary form. */
const CLEAN_FORM = `
<body>
  <form id="FormName">
    <div id="page1" style="height:200px">page one content</div>
    <div id="page2" style="height:200px">page two content</div>
  </form>
</body>`;

const SIGNATURE_URL = 'https://renderer.invalid/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=';
const PNG = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
/** A Rich Text Letter carries its signatures as plain images in the text, with no signature area. */
const letterWithImages = (...addresses) => `
<body>
  <p>Dear FAKE colleague,</p>
  ${addresses.map((address) => `<p><img src="${address}"></p>`).join('')}
</body>`;

const failures = [];
function checkSignature(label, actual, expected) {
    if (actual === expected) {
        console.log(`  PASS  ${label} (signatureBroken=${actual})`);
    } else {
        failures.push(`${label}: expected signatureBroken=${expected}, got ${actual}`);
        console.log(`  FAIL  ${label}: expected ${expected}, got ${actual}`);
    }
}
function check(label, actual, expected) {
    if (actual === expected) {
        console.log(`  PASS  ${label} (excludedCount=${actual})`);
    } else {
        failures.push(`${label}: expected excludedCount=${expected}, got ${actual}`);
        console.log(`  FAIL  ${label}: expected ${expected}, got ${actual}`);
    }
}

h.runCheck({name:'eform-page-exclusion',async run({cancellation}) {
    const source = fs.readFileSync(SERVICE_JAVA, 'utf8');
    const geometryJs = extractJavaStringConstant(source, 'CLIP_VISIBILITY_JS')
        + extractJavaStringConstant(source, 'COMPUTE_PAGE_GEOMETRY_JS');

    // Guard the extraction itself: if these markers vanish the constant moved and the check is
    // testing something else. Better to fail here than to report a green run on the wrong script.
    for (const marker of ['pageNodes', 'carlos-render-nonpage', 'excludedCount']) {
        if (!geometryJs.includes(marker)) {
            throw new Error(`Extracted script is missing '${marker}' — extraction is stale.`);
        }
    }

    const chromePath = process.env.CHROME_PATH || '';
    const launchOptions = { headless: true, args: ['--no-sandbox'],...h.NO_PLAYWRIGHT_SIGNAL_HANDLING };
    if (chromePath) {
        launchOptions.executablePath = chromePath;
    }
    browser = await chromium.launch(launchOptions);
    cancellation.throwIfCancelled();
    const page = await browser.newPage();
    cancellation.throwIfCancelled();

    // Selenium's executeScript wraps the body in a function, so the script ends in a bare `return`.
    // page.evaluate takes an expression, so reproduce the same wrapping rather than editing the JS.
    const asExpression = `(() => { ${geometryJs} })()`;

    const run = async (html) => {
        // html is one of the three fixed HTML fixtures in this test file.
        // nosemgrep: javascript.playwright.security.audit.playwright-setcontent-injection.playwright-setcontent-injection
        cancellation.throwIfCancelled();
        await page.setContent(html);
        cancellation.throwIfCancelled();
        // asExpression comes from a named constant in a fixed repository Java file.
        // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-code-injection.playwright-evaluate-code-injection
        return page.evaluate(asExpression);
    };

    console.log('eForm non-page exclusion checks:');

    // The regression case. Before the descend fix this returned 0: body.children is [<form>],
    // the form contains both page nodes, and the loop skipped its only iteration.
    const wrapped = await run(FORM_WRAPPED);
    check('interstitial inside <form> is counted', wrapped.excludedCount, 1);

    const direct = await run(DIRECT_CHILD);
    check('interstitial as direct body child still counted', direct.excludedCount, 1);

    const clean = await run(CLEAN_FORM);
    check('form with no interstitial stays at zero', clean.excludedCount, 0);

    // Content that the composer had to take out of a letter is missing from its PDF, as if excluded.
    const letterWithRemoved = (count) => `<body><p>Dear FAKE colleague,</p>`
        + `<div id="carlos-letter-content-removed" style="display:none" data-count="${count}"></div></body>`;
    check('content removed from a letter is counted', (await run(letterWithRemoved(2))).excludedCount, 2);
    check('removed content without a readable count', (await run(letterWithRemoved(''))).excludedCount, 1);

    // A signature that did not load is a missing signature, wherever the form carries it: in the
    // signature area or as an image in the text of a letter. Another missing picture is not one.
    await page.route('https://renderer.invalid/**', (route) => (
        /=1?7$/.test(route.request().url())
            ? route.fulfill({ contentType: 'image/png', body: PNG })
            : route.fulfill({ status: 403, body: '' })));
    const padForm = (id) => `<body><div id="signatureDisplay"><img src="${SIGNATURE_URL}${id}"></div></body>`;
    checkSignature('pad signature that loads', (await run(padForm(7))).signatureBroken, false);
    checkSignature('pad signature that fails', (await run(padForm(6))).signatureBroken, true);
    // A signature that loads into an area without height or width is on no page of the PDF.
    const sizedPadForm = (style, area = '') => `<body><div id="signatureDisplay" style="${area}">`
        + `<img src="${SIGNATURE_URL}7" style="${style}"></div></body>`;
    checkSignature('pad signature with a size', (await run(sizedPadForm('width:210px;height:64px'))).signatureBroken, false);
    checkSignature('pad signature without height', (await run(sizedPadForm('width:210px;height:0px'))).signatureBroken, true);
    checkSignature('pad signature without width', (await run(sizedPadForm('width:0px;height:64px'))).signatureBroken, true);
    checkSignature('pad signature in a hidden area', (await run(sizedPadForm('', 'display:none'))).signatureBroken, true);
    checkSignature('hidden picture that is no signature', (await run('<body><div id="signatureDisplay">'
        + '<img src="https://renderer.invalid/carlos/logo=7" style="display:none"></div></body>')).signatureBroken, false);
    checkSignature('pad signature that is invisible',
        (await run(sizedPadForm('', 'visibility:hidden'))).signatureBroken, true);
    checkSignature('pad signature that is transparent', (await run(sizedPadForm('', 'opacity:0'))).signatureBroken, true);
    // The same rule for a signature in the text of a letter. A copy for the screen only is no loss
    // when the same signature is printed elsewhere.
    const signature = (id, style) => `<p style="${style}"><img src="${SIGNATURE_URL}${id}"></p>`;
    checkSignature('letter signature in a hidden area',
        (await run(`<body>${signature(7, 'display:none')}</body>`)).signatureBroken, true);
    checkSignature('letter signature that is invisible',
        (await run(`<body>${signature(7, 'visibility:hidden')}</body>`)).signatureBroken, true);
    checkSignature('hidden copy of a printed letter signature',
        (await run(`<body>${signature(7, 'display:none')}${signature(7, '')}</body>`)).signatureBroken, false);
    checkSignature('hidden pad signature printed elsewhere', (await run(
        `<body><div id="signatureDisplay" style="display:none"><img src="${SIGNATURE_URL}7"></div>${signature(7, '')}</body>`))
        .signatureBroken, false);
    checkSignature('hidden signature beside another one that prints',
        (await run(`<body>${signature(17, 'display:none')}${signature(7, '')}</body>`)).signatureBroken, true);
    await page.emulateMedia({ media: 'print' });
    checkSignature('letter signature that only the print style hides', (await run(
        `<head><style>@media print { .screen { display: none } }</style></head><body><div class="screen">${
            signature(7, '')}</div></body>`)).signatureBroken, true);
    await page.emulateMedia({ media: null });
    checkSignature('letter signature that loads',
        (await run(letterWithImages(`${SIGNATURE_URL}7`))).signatureBroken, false);
    checkSignature('letter signature that fails',
        (await run(letterWithImages(`${SIGNATURE_URL}6`))).signatureBroken, true);
    checkSignature('second letter signature that fails',
        (await run(letterWithImages(`${SIGNATURE_URL}7`, `${SIGNATURE_URL}6`))).signatureBroken, true);
    checkSignature('letter signature of an old server that cannot be reached',
        (await run(letterWithImages('https://renderer.invalid/oscar/imageRenderingServlet'
            + '?source=signature_stored&amp;digitalSignatureId=6&amp;r=1'))).signatureBroken, true);
    checkSignature('letter with another picture that fails',
        (await run(letterWithImages('https://renderer.invalid/carlos/logo.png'))).signatureBroken, false);

    // The page divs themselves must never be hidden — hiding them would blank the whole document.
    cancellation.throwIfCancelled();
    await page.setContent(FORM_WRAPPED);
    // asExpression comes from a named constant in a fixed repository Java file.
    // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-code-injection.playwright-evaluate-code-injection
    await page.evaluate(asExpression);
    const hidden = await page.evaluate(() => Array.from(
        document.querySelectorAll('.carlos-render-nonpage')).map((el) => el.id));
    if (hidden.length === 1 && hidden[0] === 'carlos-interstitial') {
        console.log(`  PASS  only the interstitial is marked non-page (${hidden.join(',')})`);
    } else {
        failures.push(`expected only carlos-interstitial marked, got [${hidden.join(',')}]`);
        console.log(`  FAIL  expected only carlos-interstitial marked, got [${hidden.join(',')}]`);
    }

    cancellation.throwIfCancelled();
    await browser.close();
    cancellation.throwIfCancelled();

    if (failures.length > 0) {
        console.error(`\n${failures.length} check(s) failed:`);
        failures.forEach((f) => console.error(`  - ${f}`));
        throw new Error(`${failures.length} eForm geometry checks failed`);
    }
    console.log('\nAll eForm non-page exclusion checks passed.');
},async cleanup(){if(browser)await browser.close();}});
