/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// Real Chromium DOM/event regression for the measurement script resolved in the release/main merge.
// No running application, database or patient data. The installed measurement-whtr check covers persistence.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { launchBrowser } = require('./lib/playwright-harness');

const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/Measurements.jsp'), 'utf8');
// The inline script that defines the calculation, located by index search on a lower-cased copy
// (so <SCRIPT> would match too) instead of a tag pattern; it must sit in exactly one block.
const lower = source.toLowerCase();
const marker = 'function calcwhtr(';
const first = lower.indexOf(marker);
assert.ok(first >= 0 && lower.indexOf(marker, first + 1) < 0, 'The page must define calcWHtR exactly once');
const open = lower.lastIndexOf('<script', first); // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- offline test: indexes a checked-in JSP, builds no markup from external input
const close = lower.indexOf('</script', first); // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- offline test: indexes a checked-in JSP, builds no markup from external input
assert.ok(open >= 0 && close > first, 'calcWHtR must sit inside an inline script block');
assert.ok(lower.indexOf('</script', open) === close, 'calcWHtR must sit inside a single script block');
const calculationBlocks = [source.slice(source.indexOf('>', open) + 1, close)];
const script = calculationBlocks[0];
assert.ok(!/<%|\$\{/.test(script), 'The browser fixture must run the page script without rewriting JSP expressions');

async function run() {
  const browser = await launchBrowser({ headless: true,
    chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH || '' });
  try {
    // Use literal calendar answers independent of the Node host and the page's date logic.
    // Both Toronto instants read 01:30 locally. Vancouver is still on the previous UTC day.
    for (const [code, timezoneId, instant, expectedDay] of [
      ['WHTR', 'America/Toronto', '2025-11-02T05:30:00Z', '2025-11-02'],
      ['WHtR', 'America/Toronto', '2025-11-02T06:30:00Z', '2025-11-02'],
      ['whtr', 'America/Vancouver', '2025-03-10T06:59:59Z', '2025-03-09'],
    ]) {
      const page = await browser.newPage({ timezoneId });
      await page.clock.setFixedTime(new Date(instant));
      const errors = [];
      const dialogs = [];
      page.on('pageerror', error => errors.push(error.message));
      page.on('dialog', async dialog => { dialogs.push(dialog.message()); await dialog.accept(); });
      await page.route('**/*', route => {
        if (new URL(route.request().url()).pathname === '/calculation.js') {
          return route.fulfill({ contentType: 'text/javascript', body: script });
        }
        // Representative rendered rows: value is in the third cell, as Measurements.jsp emits it. The
        // row types are this fixture's own constants; the script tag loads the block read above.
        let html = '<!doctype html><html><body><table>';
        for (const [index, type] of ['HT', 'WAIS', code].entries()) {
          html += `<tr id="row-${type}"><td>${type}</td><td></td><td><input aria-label="${type}"></td><td><input id="date-${index}"></td><td></td></tr>`;
        }
        html += '</table><script src="/calculation.js"></script></body></html>';
        return route.fulfill({ contentType: 'text/html', body: html });
      });
      await page.goto('http://127.0.0.1/measurement-fixture');
      const days = await page.locator('input[id^="date-"]').evaluateAll(inputs => inputs.map(input => input.value));
      assert.deepEqual(days, [expectedDay, expectedDay, expectedDay], `${timezoneId} ${instant} observation days`);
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
    console.log('PASS: real measurement script in Chromium; local observation dates, all three WHtR code cases, manual values, stale clearing and unit conversions');
  } finally {
    await browser.close();
  }
}
run().catch(error => { console.error(error); process.exitCode = 1; });
