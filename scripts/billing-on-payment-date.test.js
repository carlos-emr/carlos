/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
// Third-party payments window: the real page form and script with the real calendar and jQuery in a
// browser. The invoice is FAKE and the test answers for the server.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const webapp = path.join(__dirname, '../src/main/webapp');
const jsp = fs.readFileSync(path.join(webapp, 'WEB-INF/jsp/billing/CA/ON/billingON3rdPayments.jsp'), 'utf8');
const ROUTE = '/billing/CA/ON/billingON3rdPayments';

/** The part of the page between two texts, with one invoice line and without its server tags. */
function part(from, to) {
  const start = jsp.indexOf(from), end = jsp.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `${from} is unavailable`);
  return jsp.slice(start, end + to.length)
    .replace(/<%--[\s\S]*?--%>/g, '')
    .replaceAll('${pageContext.request.contextPath}', '')
    .replace(/<carlos:encode value='\$\{paymentsViewModel\.today\}'[^>]*>/, '2026-04-29')
    .replace(/<carlos:encode [^>]*>|<\/?c:[^>]*>/g, '')
    .replaceAll('${itr.index}', '0')
    .replace(/\$\{[^}]*\}/g, '');
}
const scripts = part('function popupPage(', '</script>').replace('</script>', '');
const setup = part('Calendar.setup({', '});');
const form = part('<form name="editPayment"', '</form>');

let browser;
test.before(async () => { browser = await launchTestChromium(); });
test.after(async () => { await browser?.close(); });

async function openWindow(t) {
  const page = await browser.newPage();
  t.after(() => page.close());
  const state = { page, posts: [], dialogs: [], loads: 0 };
  page.on('dialog', dialog => { state.dialogs.push(dialog.message()); return dialog.accept(); });
  await page.route('**/*', route => {
    const { pathname } = new URL(route.request().url());
    if (pathname === ROUTE && route.request().method() === 'POST') {
      state.posts.push(new URLSearchParams(route.request().postData()));
      return route.fulfill({ json: { ret: 0 } });
    }
    if (pathname === ROUTE) {
      state.loads += 1;
      return route.fulfill({ contentType: 'text/html', body: `<!DOCTYPE html><html><head>
        <script src="/share/calendar/calendar.js"></script>
        <script src="/share/calendar/lang/calendar-en.js"></script>
        <script src="/share/calendar/calendar-setup.js"></script>
        <script src="/library/jquery/jquery-3.7.1.min.js"></script>
        <script>${scripts}</script></head><body>${form}<script>${setup}</script></body></html>` });
    }
    const file = path.join(webapp, pathname);
    return fs.existsSync(file) ? route.fulfill({ path: file }) : route.fulfill({ status: 404, body: '' });
  });
  await page.goto('http://payments.test' + ROUTE);
  await page.waitForFunction(() => document.getElementById('paymentDate')._flatpickr);
  return state;
}

for (const button of ['saveBtn', 'saveAndSettleBtn']) {
  for (const typed of ['2026-02-31', '31-01-2026']) {
    test(`${button} sends nothing for the payment date ${typed} and keeps the amounts`, async t => {
      const state = await openWindow(t);
      const { page, posts, dialogs } = state;
      await page.locator('#payment0').fill('12.50');
      await page.locator('#paymentDate').fill('');
      await page.locator('#paymentDate').pressSequentially(typed);
      await page.locator(`#${button}`).click();

      assert.deepEqual(posts.map(String), []);
      assert.deepEqual(dialogs, []);
      assert.equal(await page.locator('#paymentDate').inputValue(), typed);
      assert.equal(await page.locator('#paymentDate').getAttribute('aria-invalid'), 'true');
      assert.equal(await page.evaluate(() => document.activeElement.id), 'paymentDate');
      assert.equal(await page.locator('#payment0').inputValue(), '12.50');
      assert.equal(state.loads, 1);

      // Corrected, the same window saves.
      await page.locator('#paymentDate').fill('');
      await page.locator('#paymentDate').pressSequentially('2026/2/28');
      const reloaded = page.waitForEvent('load');
      await page.locator(`#${button}`).click();
      await reloaded;
      assert.equal(posts.length, 1);
      assert.equal(posts[0].get('paymentDate'), '2026-02-28');
      assert.equal(posts[0].get('payment0'), '12.50');
      assert.equal(posts[0].get('status'), button === 'saveBtn' ? null : 'S');
      assert.deepEqual(dialogs, ['Save payments successfully!']);
    });
  }
}

test('an empty payment date is still asked for', async t => {
  const { page, posts, dialogs } = await openWindow(t);
  await page.locator('#paymentDate').fill('');
  await page.locator('#saveBtn').click();
  assert.deepEqual(dialogs, ['Payment Date is required']);
  assert.deepEqual(posts.map(String), []);
});
