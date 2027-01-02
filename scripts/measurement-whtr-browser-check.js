/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Real Chromium DOM/event regression for the measurement script resolved in the release/main merge.
// No running application, database or patient data. The installed measurement-whtr check covers persistence.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { launchBrowser } = require('./lib/playwright-harness');

const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/encounter/measurements/carlosMeasurementEntry.js'), 'utf8');
const lower = script.toLowerCase();
const marker = 'function calcwhtr(';
const first = lower.indexOf(marker);
assert.ok(first >= 0 && lower.indexOf(marker, first + 1) < 0, 'carlosMeasurementEntry.js must define calcWHtR exactly once');
assert.ok(!/<%|\$\{/.test(script), 'The browser fixture must run the page script without rewriting JSP expressions');

async function run() {
  const browser = await launchBrowser({ headless: true,
    chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH || '' });
  try {
    for (const code of ['WHTR', 'WHtR', 'whtr']) {
      const page = await browser.newPage();
      const errors = [];
      const dialogs = [];
      page.on('pageerror', error => errors.push(error.message));
      page.on('dialog', async dialog => { dialogs.push(dialog.message()); await dialog.accept(); });
      await page.route('**/*', route => {
        if (new URL(route.request().url()).pathname === '/calculation.js') {
          return route.fulfill({ contentType: 'text/javascript', body: script });
        }
        // Representative rendered rows: value is in the third cell, as Measurements.jsp emits it. The
        // row types are this fixture's own constants; the script tag loads carlosMeasurementEntry.js above.
        let html = '<!doctype html><html><body><form id="theForm" data-start="measurements.entry"><table>';
        for (const type of ['HT', 'WAIS', code]) {
          html += `<tr id="row-${type}"><td>${type}</td><td></td><td><input aria-label="${type}"></td><td></td><td></td></tr>`;
        }
        html += '</table></form>';
        html += '<script>window.carlosPage={start(n,f){document.addEventListener("DOMContentLoaded",()=>f(document.querySelector(\'[data-start="\'+n+\'"]\')))},on(){},clean(s){return s}};</script>';
        html += '<script src="/calculation.js"></script></body></html>';
        return route.fulfill({ contentType: 'text/html', body: html });
      });
      await page.goto('http://127.0.0.1/measurement-fixture');
      const height = page.getByRole('textbox', { name: 'HT', exact: true });
      const waist = page.getByRole('textbox', { name: 'WAIS', exact: true });
      const ratio = page.getByRole('textbox', { name: code, exact: true });
      await height.fill('170');
      await waist.fill('85');
      await waist.blur();
      assert.equal(await ratio.inputValue(), '0.50', `${code}: blur must calculate in the real DOM`);
      await ratio.fill('0.50');
      await waist.fill('');
      await waist.blur();
      assert.equal(await ratio.inputValue(), '0.50', `${code}: retyping the calculated value makes it manual`);
      await waist.fill('85');
      await waist.blur();
      await height.fill('0');
      await height.blur();
      assert.equal(await ratio.inputValue(), '', `${code}: zero height must clear an automatic ratio`);
      await height.fill('5\'10"');
      await height.dblclick();
      await waist.fill('34');
      await waist.dblclick();
      assert.equal(await height.inputValue(), '177.8');
      assert.equal(await waist.inputValue(), '86.4');
      assert.equal(await ratio.inputValue(), '0.49', `${code}: double-click conversion must recalculate immediately`);
      assert.equal(dialogs.length, 2, 'Each conversion must ask for confirmation once');
      await waist.fill('86 cm');
      await waist.blur();
      assert.equal(await ratio.inputValue(), '', `${code}: unit-bearing text must not leave a stale ratio`);
      assert.deepEqual(errors, [], `${code}: browser script errors`);
      await page.close();
    }
    console.log('PASS: real measurement script in Chromium; all three WHtR code cases, manual values, stale clearing and unit conversions');
  } finally {
    await browser.close();
  }
}
run().catch(error => { console.error(error); process.exitCode = 1; });
