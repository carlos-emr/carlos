/** Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Exercise the shipped pad and jQuery in Chromium: a rejected/redirected upload must
// never become a saved-signature event in a prescription, consultation or eForm.
const assert = require('node:assert/strict');
const { placed, browserOnly } = require('./fixtures/eform/signature-position-cases.json');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');

const web = path.resolve(__dirname, '../src/main/webapp');
const key = '0123456789abcdef0123456789abcdef';
// Render the enabled signature library at the root context. The locale, bundle and
// message tags with a var attribute set server-side values without emitting text.
const control = fs.readFileSync(path.join(web, 'WEB-INF/jsp/library/eforms/signatureControl.jsp'), 'utf8')
  .replace(/<%[\s\S]*?%>/g, '')
  .replace(/<fmt:(?:setLocale|setBundle)\b[^>]*\/>/g, '')
  .replace(/<fmt:message\b[^>]*\bvar="[^"]+"[^>]*\/>/g, '')
  .replace(/<c:if\s+test="\$\{(?:not empty requestScope\.bundleLocale|requestScope\.eformSignatureEnabled)\}">/g, '')
  .replace(/<\/c:if>/g, '')
  .replaceAll('${carlos:forJavaScript(pageContext.request.contextPath)}', '')
  .replaceAll('${carlos:forJavaScript(signatureNotShownNote)}', 'Saved signature cannot be shown.')
  .replaceAll('${carlos:forJavaScript(signatureNotAddedNote)}', 'New signature could not be added.');
assert.doesNotMatch(control, /<%|<fmt:|<c:|\$\{/, 'Unrendered server expression in the signature library fixture');

(async () => {
  const browser = await chromium.launch({ headless: true, args: ['--no-sandbox'],
    ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) });
  try {
    const page = await browser.newPage();
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    let result;
    let uploads = [];
    await page.route('http://signature.test/**', async route => {
      const url = new URL(route.request().url());
      if (url.pathname === '/signature_pad/SaveSignatureUpload') {
        uploads.push(new URLSearchParams(route.request().postData()));
        // A reply can be held back (result.hold) to act on the pad while its save is pending.
        const reply = result;
        if (reply.hold) await reply.hold;
        await route.fulfill({ status: reply.status, contentType: 'text/html', body: reply.body });
      } else if (url.pathname === '/control.js') {
        await route.fulfill({ contentType: 'text/javascript', body: control });
      } else if (url.pathname === '/control') {
        await route.fulfill({ contentType: 'text/html', body: `<!doctype html>
          <script src="/library/jquery/jquery-3.7.1.min.js"></script><script src="/control.js"></script>
          <input type="hidden" name="efmdemographic_no" value="42">
          <input id="signatureValue" value="${(url.searchParams.get('saved') || '').replaceAll('&', '&amp;')}"><div id="signatureDisplay"></div>
          <div id="signatureInput"></div><div id="letter"></div>
          <script>
            if (${url.searchParams.get('mode') === 'rtl'}) {
              signatureControl.initialize({
                sigHTML: '/signature_pad/tabletSignature?inWindow=true&saveToDB=true&demographicNo=',
                demographicNo: '84', signatureInput: '#signatureInput',
                refreshImage: function(event) { jQuery('#letter').append(jQuery('<img>').attr('src', event.storedImageUrl)); }
              });
            } else { window.control = signatureControl.initialize(${url.searchParams.get('options') || ''}); }
          </script>` });
      } else if (url.pathname === '/imageRenderingServlet') {
        // The server's answer when the signature was not imported, or belongs to another patient.
        if (url.searchParams.get('digitalSignatureId') === '404') return route.fulfill({ status: 404, body: '' });
        await route.fulfill({ contentType: 'image/png', body: Buffer.from(
          'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl6nAAAAABJRU5ErkJggg==', 'base64') });
      } else if (url.pathname === '/fixture' || url.pathname === '/signature_pad/tabletSignature') {
        await route.fulfill({ contentType: 'text/html', body: `<!doctype html>
          <script src="/library/jquery/jquery-3.7.1.min.js"></script>
          <script>
            var _in_window = true, contextPath = '', requestIdKey = '${key}';
            var previewImageUrl = '/imageRenderingServlet?source=signature_preview&signatureRequestId=${key}';
            var storedImageUrl = '/imageRenderingServlet?source=signature_stored&digitalSignatureId=';
            var events = [], alerts = [];
            window.alert = message => alerts.push(message);
            function signatureHandler(event) { events.push(event); }
          </script>
          <script src="/share/javascript/TabletSignature.js"></script>
          <canvas id="canvas"></canvas><span id="signMessage">Sign above</span>
          <button id="save" style="display:none">Save</button><button id="clear" style="display:none">Clear</button>
          <form id="signatureForm" method="post" action="/signature_pad/SaveSignatureUpload">
            <input id="signatureImage" name="signatureImage"><input name="source" value="IPAD">
            <input name="signatureRequestId" value="${key}">
            <input name="saveToDB" value="${url.searchParams.get('persist') || url.searchParams.get('saveToDB')}">
            <input name="demographicNo" value="${url.searchParams.get('demographicNo') || ''}">
            <input name="ModuleType" value="${url.searchParams.get('ModuleType') || ''}">
          </form>` });
      } else {
        const assets = {
          '/library/jquery/jquery-3.7.1.min.js': 'library/jquery/jquery-3.7.1.min.js',
          '/share/javascript/TabletSignature.js': 'share/javascript/TabletSignature.js',
        };
        if (!assets[url.pathname]) return route.fulfill({ status: 404, body: '' });
        await route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(web, assets[url.pathname]), 'utf8') });
      }
    });

    async function draw(persist) {
      uploads = [];
      await page.goto('http://signature.test/fixture?persist=' + persist);
      const box = await page.locator('#canvas').boundingBox();
      await page.mouse.move(box.x + 20, box.y + 20);
      await page.mouse.down();
      await page.mouse.move(box.x + 150, box.y + 70, { steps: 12 });
      await page.mouse.up();
      await page.locator('#save').waitFor({ state: 'visible' });
      return page.locator('#canvas').evaluate(canvas => canvas.toDataURL());
    }

    for (const rejected of [
      { status: 403, body: 'Unknown signature request' },
      { status: 500, body: 'Save failed' },
      { status: 200, body: '<html><body>Log in</body></html>' },
      { status: 200, body: '<input name="signatureId" value="">' },
      { status: 200, body: '<input name="signatureId" value="undefined">' },
    ]) {
      const drawing = await draw(true);
      result = rejected;
      await page.locator('#save').click();
      await page.waitForFunction(() => alerts.length === 1);
      assert.equal(await page.evaluate(() => events.some(event => event.isSave)), false);
      assert.equal(await page.locator('#save').isVisible(), true);
      assert.equal(await page.locator('#canvas').evaluate(canvas => canvas.toDataURL()), drawing);
      assert.equal(uploads[0].get('signatureRequestId'), key);
      if (rejected.status === 403) assert.match(await page.evaluate(() => alerts[0]), /could not be saved \(server responded 403\)/);

      result = { status: 200, body: '<input type="hidden" name="signatureId" value="73"/>' };
      await page.locator('#save').click();
      await page.waitForFunction(() => events.some(event => event.isSave));
      assert.equal(await page.evaluate(() => events.at(-1).storedImageUrl), storedUrl(73));
      assert.equal(await page.locator('#save').isVisible(), false);
    }

    // While a save waits for its reply the pad is locked. A stroke, Clear, or a second Save
    // changes and sends nothing, so the reply describes exactly the drawing that was uploaded and the
    // parent (the Rich Text Letter inserts an image per success) gets one success for one capture.
    function heldReply(status, body) {
      let release;
      const hold = new Promise(resolve => { release = resolve; });
      result = { status, body, hold };
      return release;
    }
    async function strokeAcross() {
      const box = await page.locator('#canvas').boundingBox();
      await page.mouse.move(box.x + 30, box.y + 80);
      await page.mouse.down();
      await page.mouse.move(box.x + 400, box.y + 10, { steps: 12 });
      await page.mouse.up();
    }
    {
      const drawing = await draw(true);
      const release = heldReply(200, '<input type="hidden" name="signatureId" value="74"/>');
      await page.locator('#save').click();
      await page.waitForFunction(() => document.getElementById('save').disabled);
      assert.equal(uploads.length, 1);
      assert.equal(await page.locator('#clear').isDisabled(), true);
      // Clear is a disabled button while the save is pending, so a click on it reaches no handler.
      await page.evaluate(() => { saveCanvas(); saveCanvas(); });
      await page.locator('#clear').click({ force: true });
      await strokeAcross();
      assert.equal(await page.locator('#canvas').evaluate(canvas => canvas.toDataURL()), drawing);
      release();
      await page.waitForFunction(() => events.some(event => event.isSave));
      await page.waitForTimeout(200);
      assert.equal(uploads.length, 1);
      assert.equal(uploads[0].get('signatureImage'), drawing);
      assert.equal(await page.evaluate(() => events.filter(event => event.isSave).length), 1);
      assert.equal(await page.evaluate(() => events.at(-1).storedImageUrl), storedUrl(74));
      assert.equal(await page.locator('#save').isVisible(), false);
      assert.equal(await page.locator('#clear').isDisabled(), false);
    }
    {
      // A stroke released outside the canvas never fires the canvas mouseup, so its move listener
      // stays attached: once a save is pending, moving back over the canvas must draw nothing.
      await draw(true);
      const box = await page.locator('#canvas').boundingBox();
      await page.mouse.move(box.x + 40, box.y + 40);
      await page.mouse.down();
      await page.mouse.move(box.x + box.width + 60, box.y + box.height + 60, { steps: 8 });
      await page.mouse.up();
      const sent = await page.locator('#canvas').evaluate(canvas => canvas.toDataURL());
      const release = heldReply(200, '<input type="hidden" name="signatureId" value="76"/>');
      await page.locator('#save').click();
      await page.waitForFunction(() => document.getElementById('save').disabled);
      await page.mouse.move(box.x + 10, box.y + 10);
      await page.mouse.move(box.x + 300, box.y + 80, { steps: 16 });
      await page.mouse.move(box.x + 20, box.y + 90, { steps: 16 });
      assert.equal(await page.locator('#canvas').evaluate(canvas => canvas.toDataURL()), sent);
      release();
      await page.waitForFunction(() => events.some(event => event.isSave));
      assert.equal(uploads.length, 1);
      assert.equal(uploads[0].get('signatureImage'), sent);
    }
    {
      // A failed reply unlocks the pad: the clinician can keep drawing and retry.
      const drawing = await draw(true);
      const release = heldReply(500, 'Save failed');
      await page.locator('#save').click();
      await page.waitForFunction(() => document.getElementById('save').disabled);
      release();
      await page.waitForFunction(() => alerts.length === 1);
      assert.equal(await page.locator('#save').isDisabled(), false);
      assert.equal(await page.locator('#save').isVisible(), true);
      await strokeAcross();
      const redrawn = await page.locator('#canvas').evaluate(canvas => canvas.toDataURL());
      assert.notEqual(redrawn, drawing);
      result = { status: 200, body: '<input type="hidden" name="signatureId" value="75"/>' };
      await page.locator('#save').click();
      await page.waitForFunction(() => events.some(event => event.isSave));
      assert.equal(uploads.length, 2);
      assert.equal(uploads[1].get('signatureImage'), redrawn);
      assert.equal(await page.evaluate(() => events.at(-1).storedImageUrl), storedUrl(75));
    }

    // Consultations retain their temporary capture until the parent form is saved.
    await draw(false);
    result = { status: 200, body: '<input type="hidden" name="signatureId" value=""/>' };
    await page.locator('#save').click();
    await page.waitForFunction(() => events.some(event => event.isSave));
    assert.equal(await page.evaluate(() => alerts.length), 0);
    assert.equal(await page.evaluate(() => events.at(-1).requestIdKey), key);

    for (const mode of ['eform', 'rtl']) {
      uploads = [];
      await page.goto('http://signature.test/control?mode=' + mode);
      const frame = page.frameLocator('#signatureFrame');
      const padUrl = new URL(await page.locator('#signatureFrame').getAttribute('src'), page.url());
      assert.equal(padUrl.searchParams.get('demographicNo'), mode === 'rtl' ? '84' : '42');
      // The module is bound to the capture the server issues for the pad, not sent by the page.
      assert.equal(padUrl.searchParams.has('ModuleType'), false);
      const box = await frame.locator('#canvas').boundingBox();
      await page.mouse.move(box.x + 10, box.y + 20);
      await page.mouse.down();
      await page.mouse.move(box.x + 150, box.y + 60, { steps: 12 });
      await page.mouse.up();
      result = { status: 200, body: '<input type="hidden" name="signatureId" value="73"/>' };
      await frame.locator('#save').click();
      const image = page.locator(mode === 'rtl' ? '#letter img' : '#signatureDisplay img');
      await image.waitFor();
      await image.evaluate(img => img.decode());
      assert.equal(uploads[0].get('demographicNo'), mode === 'rtl' ? '84' : '42');
      if (mode === 'eform') assert.match(await page.locator('#signatureValue').inputValue(), /digitalSignatureId=73/);
    }

    // A saved signature that the server does not deliver is reported in words, not as a broken picture.
    const saved = id => '/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=' + id;
    await page.goto('http://signature.test/control?mode=eform&saved=' + encodeURIComponent(saved(73)));
    await page.locator('#signatureDisplay img').evaluate(img => img.decode());
    assert.equal(await page.locator('#signatureDisplay').innerText(), '');
    await page.goto('http://signature.test/control?mode=eform&saved=' + encodeURIComponent(saved(404)));
    await page.locator('#signatureDisplay span').waitFor();
    assert.equal(await page.locator('#signatureDisplay').innerText(), 'Saved signature cannot be shown.');
    assert.equal(await page.locator('#signatureDisplay img').count(), 0);
    assert.match(await page.locator('#signatureValue').inputValue(), /digitalSignatureId=404/);

    // Every offset that the browser itself takes places the signature, and text that it refuses does not.
    for (const { name, options, position } of [...placed, ...browserOnly]) {
      await page.goto('http://signature.test/control?mode=eform&options=' + encodeURIComponent(`{eform: true, ${options}}`));
      assert.deepEqual(await page.locator('#signatureDisplay').evaluate(display =>
        Object.fromEntries([...display.style].map(property => [property, display.style.getPropertyValue(property)]))),
      Object.keys(position).length ? { position: 'absolute', ...position } : {}, name);
    }

    // Forms read the two flags as plain values, on the library and on what initialize returns, and a form
    // that brings its own handler is told of every pad event and keeps the signature itself.
    for (const ownHandler of [false, true]) {
      const options = ownHandler ? '{eform: true, signatureHandler: event => (window.told ??= []).push(event)}' : '{eform: true}';
      await page.goto('http://signature.test/control?mode=eform&options=' + encodeURIComponent(options));
      const flags = () => page.evaluate(() => [signatureControl, control]
        .map(object => [object.isSignatureDirty, object.isSignatureSaved]));
      assert.deepEqual(await flags(), [[false, false], [false, false]]);
      const frame = page.frameLocator('#signatureFrame');
      const stroke = async () => {
        const box = await frame.locator('#canvas').boundingBox();
        await page.mouse.move(box.x + 10, box.y + 20);
        await page.mouse.down();
        await page.mouse.move(box.x + 150, box.y + 60, { steps: 12 });
        await page.mouse.up();
        await frame.locator('#save').waitFor({ state: 'visible' });
      };
      await stroke();
      assert.deepEqual(await flags(), [[true, false], [true, false]]);
      result = { status: 200, body: '<input type="hidden" name="signatureId" value="73"/>' };
      await frame.locator('#save').click();
      await frame.locator('#save').waitFor({ state: 'hidden' });
      assert.deepEqual(await flags(), [[false, true], [false, true]]);
      const told = await page.evaluate(() => (window.told || []).map(event => [event.isDirty, event.isSave, event.storedImageUrl]));
      assert.equal(await page.locator('#signatureDisplay img').count(), ownHandler ? 0 : 1);
      if (ownHandler) {
        assert.deepEqual(told[0].slice(0, 2), [true, false]);
        assert.deepEqual(told.at(-1).slice(0, 2), [false, true]);
        assert.match(told.at(-1)[2], /digitalSignatureId=73(?:&|$)/);
        assert.equal(await page.locator('#signatureValue').inputValue(), '');
      }
      await frame.locator('#clear').click();
      await stroke();
      assert.deepEqual(await flags(), [[true, false], [true, false]]);
    }
    assert.deepEqual(errors, []);
    console.log('PASS: rejected uploads, login HTML, invalid IDs, retained drawings, retries, a pad locked while its save is pending, temporary captures, RTL/eForm patient-bound saves and a note for a saved signature that does not load');
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });

function storedUrl(id) { return '/imageRenderingServlet?source=signature_stored&digitalSignatureId=' + id; }
