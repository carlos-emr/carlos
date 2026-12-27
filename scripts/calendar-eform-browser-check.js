#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {chromium} = require('playwright');
const web = path.join(__dirname, '../src/main/webapp');
const calendarCss = fs.readFileSync(path.join(web, 'share/calendar/calendar.css'), 'utf8');

// Serves the shipped scripts so calendar.js can resolve flatpickr and the lang file can resolve its
// locale relative to their own URLs, exactly as on a deployed page.
const queuedPage = `<!doctype html><html><head>
<script src="/share/calendar/calendar.js"></script>
<script src="/share/calendar/lang/calendar-fr.js"></script>
<script src="/share/calendar/calendar-setup.js"></script>
</head><body><input id="today" value="2026-09-30"><input id="saved" value="21-Aug-2026"><input id="empty">
<script>
  // Setup runs while flatpickr.min.js is still being injected, so every call must queue.
  window.queuedResults = ['today','saved','empty'].map(id =>
    Calendar.setup({inputField:id, ifFormat:'%d-%b-%Y', button:id}));
  window.queuedBeforeLoad = Calendar._pendingSetups.length;
  window.valuesBeforeLoad = ['today','saved','empty'].map(id => document.getElementById(id).value);
</script></body></html>`;
// flatpickr and its locale are held behind a gate the check releases, so the queued state is
// observed deterministically instead of racing the injected script.
let releaseFlatpickr;
const flatpickrGate = new Promise(resolve => { releaseFlatpickr = resolve; });
const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  if (url.pathname === '/queued') {res.setHeader('Content-Type', 'text/html'); res.end(queuedPage); return;}
  if (url.pathname.startsWith('/library/flatpickr/')) await flatpickrGate;
  const target = path.resolve(web, '.' + url.pathname);
  if (target.startsWith(web + path.sep) && fs.existsSync(target) && fs.statSync(target).isFile()) {
    res.setHeader('Content-Type', 'text/javascript');
    res.end(fs.readFileSync(target)); return;
  }
  res.statusCode = 404; res.end();
});

(async () => {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const browser = await chromium.launch({headless:true, args:['--no-sandbox'],
    ...(process.env.CHROME_PATH ? {executablePath:process.env.CHROME_PATH} : {})});
  try {
    const page = await browser.newPage();
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.setContent('<input id="today" value="2026-09-30"><input id="saved" value="21-Aug-2026"><input id="empty">');
    await page.addScriptTag({path:path.join(web, 'library/flatpickr/flatpickr.min.js')});
    // Exercise the shipped setup shim with the already-loaded bundled library.
    await page.evaluate(() => {window.Calendar = {_flatpickrReady:true};});
    await page.addScriptTag({path:path.join(web, 'share/calendar/calendar-setup.js')});
    await page.evaluate(() => {
      for (const id of ['today','saved','empty']) {
        Calendar.setup({inputField:id, ifFormat:'%d-%b-%Y', button:id});
      }
    });
    assert.equal(await page.locator('#today').inputValue(), '2026-09-30');
    assert.equal(await page.locator('#saved').inputValue(), '21-Aug-2026');
    assert.equal(await page.locator('#empty').inputValue(), '');
    assert.deepEqual(await page.evaluate(() => {
      const date = document.getElementById('today')._flatpickr.selectedDates[0];
      return [date.getFullYear(), date.getMonth(), date.getDate()];
    }), [2026,8,30]);
    // Model the real NeuPath form's onload formatter, which expects the original ISO value.
    await page.evaluate(() => {
      const field = document.getElementById('today');
      const [year, month, day] = field.value.split('-');
      const shortMonth = new Date(Number(year), Number(month)-1, Number(day))
        .toLocaleString('en', {month:'short'});
      field.value = `${day}/${shortMonth}/${year}`;
    });
    assert.equal(await page.locator('#today').inputValue(), '30/Sep/2026');
    await page.locator('#today').click();
    await page.locator('.flatpickr-calendar.open .flatpickr-day[aria-label="September 29, 2026"]').click();
    assert.equal(await page.locator('#today').inputValue(), '29-Sep-2026');
    assert.deepEqual(errors, []);

    // The old *_cal CSS rule hid configured controls even after the shim made
    // them keyboard-usable (#5058/#5258). Exercise the shipped CSS as well as JS.
    const controls = await browser.newPage();
    const controlErrors = [];
    controls.on('pageerror', error => controlErrors.push(error.message));
    await controls.setContent('<form>'
      + '<input id="native" value="2026-09-30"><button id="native_cal" type="button" aria-label="Choose date">Calendar</button>'
      + '<input id="image" value="2026-09-30"><img id="image_cal" alt="Calendar">'
      + '<input id="span" value="2026-09-30"><span id="span_cal">Calendar</span>'
      + '<input id="link" value="2026-09-30"><a id="link_cal" href="#">Calendar</a>'
      + '<input id="optout"><span id="optout_cal" tabindex="-1">Calendar</span>'
      + '<span id="unused_cal">Unused calendar</span></form>');
    await controls.addStyleTag({path:path.join(web, 'library/flatpickr/flatpickr.min.css')});
    await controls.addStyleTag({content:calendarCss.replace(/^@import[^;]+;/m, '')});
    await controls.addScriptTag({path:path.join(web, 'library/flatpickr/flatpickr.min.js')});
    await controls.evaluate(() => {window.Calendar = {_flatpickrReady:true}; window.submissions = 0;
      document.querySelector('form').addEventListener('submit', event => {event.preventDefault(); window.submissions++;});});
    await controls.addScriptTag({path:path.join(web, 'share/calendar/calendar-setup.js')});
    await controls.evaluate(() => {
      for (const id of ['native','image','span','link','optout']) {
        Calendar.setup({inputField:id, button:`${id}_cal`, ifFormat:'%Y-%m-%d'});
      }
    });
    for (const id of ['native','image','span','link']) {
      const trigger = controls.locator(`#${id}_cal`);
      assert.equal(await trigger.isVisible(), true, `${id}: configured calendar trigger is hidden`);
      assert.match(await trigger.ariaSnapshot(), /^- (button|link) "[^"]+"/);
      for (const key of id === 'link' ? ['Enter'] : ['Enter','Space']) {
        await controls.locator(`#${id}`).focus();
        await controls.keyboard.press('Escape');
        await controls.keyboard.press('Tab');
        assert.equal(await trigger.evaluate(el => el === document.activeElement), true);
        await controls.keyboard.press(key);
        assert.equal(await controls.locator('.flatpickr-day:focus').count(), 1);
        await controls.keyboard.press('Escape');
        assert.equal(await controls.locator('.flatpickr-calendar.open').count(), 0);
        assert.equal(await trigger.evaluate(el => el === document.activeElement), true);
      }
    }
    assert.equal(await controls.locator('#optout_cal').isVisible(), false);
    assert.equal(await controls.locator('#unused_cal').isVisible(), false);
    assert.equal(await controls.evaluate(() => window.submissions), 0);
    assert.deepEqual(controlErrors, []);

    // Rourke reserves its read-only field for a double-click shortcut; the separate icon
    // must still open the picker, and the shortcut must keep the picker's state in sync.
    const rourke = await browser.newPage();
    const rourkeErrors = [];
    rourke.on('pageerror', error => rourkeErrors.push(error.message));
    await rourke.setContent('<form id="frmP1"><input id="visit" readonly ondblclick="resetDate(this)"><button id="visit_cal" type="button" aria-label="Calendar"><img alt="" src="data:image/gif;base64,R0lGODlhAQABAAD/ACwAAAAAAQABAAACADs="></button><input id="other"></form>');
    await rourke.addStyleTag({path:path.join(web, 'library/flatpickr/flatpickr.min.css')});
    // Inline the shipped rules, with their import already loaded above, so no network is needed.
    await rourke.addStyleTag({content:calendarCss.replace(/^@import[^;]+;/m, '')});
    await rourke.addScriptTag({path:path.join(web, 'library/flatpickr/flatpickr.min.js')});
    await rourke.evaluate(() => {window.Calendar = {_flatpickrReady:true};});
    await rourke.addScriptTag({path:path.join(web, 'share/calendar/calendar-setup.js')});
    const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/form/formrourke2017complete.jsp'), 'utf8');
    for (const match of jsp.matchAll(/<style\b[^>]*>([\s\S]*?)<\/style\b[^>]*>/gi)) {
      await rourke.addStyleTag({content:match[1]});
    }
    const start = jsp.indexOf('function resetDate(textbox)');
    const end = jsp.indexOf('function setDefaultValues()', start);
    assert.ok(start >= 0 && end > start, 'Rourke date handler is missing');
    await rourke.addScriptTag({content:jsp.slice(start, end)});
    await rourke.evaluate(() => Calendar.setup({inputField:'visit', button:'visit_cal', ifFormat:'%d/%m/%Y', clickOpens:false}));
    await rourke.locator('#visit').dblclick();
    const stamped = await rourke.locator('#visit').inputValue();
    assert.match(stamped, /^\d{2}\/\d{2}\/\d{4}$/);
    await rourke.locator('#other').click();
    assert.equal(await rourke.locator('#visit').inputValue(), stamped);
    assert.equal(await rourke.locator('.flatpickr-calendar.open').count(), 0);
    await rourke.locator('#visit').dblclick();
    assert.equal(await rourke.locator('#visit').inputValue(), '');
    await rourke.locator('#other').click();
    assert.equal(await rourke.locator('#visit').inputValue(), '', 'Cleared date must remain empty after blur');
    assert.equal(await rourke.locator('#visit_cal').isVisible(), true);
    await rourke.locator('#visit_cal').click();
    await rourke.locator('.flatpickr-calendar.open .flatpickr-day.today').click();
    assert.equal(await rourke.locator('#visit').inputValue(), stamped);
    for (const key of ['Enter', 'Space']) {
      await rourke.locator('#visit').focus();
      await rourke.keyboard.press('Tab');
      assert.equal(await rourke.locator('#visit_cal').evaluate(el => el === document.activeElement), true);
      await rourke.keyboard.press(key);
      await rourke.locator('.flatpickr-calendar.open').waitFor();
      await rourke.keyboard.press('ArrowDown');
      assert.equal(await rourke.locator('.flatpickr-day:focus').count(), 1);
      await rourke.keyboard.press('Enter');
      assert.equal(await rourke.locator('.flatpickr-calendar.open').count(), 0);
      assert.match(await rourke.locator('#visit').inputValue(), /^\d{2}\/\d{2}\/\d{4}$/);
    }
    assert.deepEqual(rourkeErrors, []);

    // Hospital billing's service dates (billingShortcutPg1.jsp, #5055): the field is a read-only
    // textarea named, not identified, billDate, so the trigger has no field; the page collects
    // several dates and copies them in its own onClose, which ends with the legacy cal.hide().
    // The calendar used to open and close on the same click, and that hide() re-entered close()
    // until the stack overflowed, so no hospital bill could be dated.
    const shortcutJsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/billing/CA/ON/billingShortcutPg1.jsp'), 'utf8');
    assert.ok(/<a id="trigger"\s+href="#">/.test(shortcutJsp), 'the service-date trigger is a link');
    assert.ok(/<textarea name="billDate" [^>]*readonly>/.test(shortcutJsp), 'the service dates go in a read-only textarea');
    assert.ok(!/id="billDate"/.test(shortcutJsp), 'the page names its date box without an id, as this case models');
    const shortcutStart = shortcutJsp.indexOf('var MA = [];');
    const shortcutEnd = shortcutJsp.indexOf('//]]>', shortcutStart);
    assert.ok(shortcutStart >= 0 && shortcutEnd > shortcutStart, 'the service-date script is missing');
    const shortcut = await browser.newPage();
    const shortcutErrors = [];
    shortcut.on('pageerror', error => shortcutErrors.push(error.message));
    await shortcut.setContent('<form name="titlesearch"><b id="label">Billing</b> <a id="trigger" href="#">[Service Date]</a><br>'
      + '<textarea name="billDate" cols="11" rows="5" readonly></textarea></form>');
    await shortcut.addStyleTag({path:path.join(web, 'library/flatpickr/flatpickr.min.css')});
    await shortcut.addScriptTag({path:path.join(web, 'library/flatpickr/flatpickr.min.js')});
    await shortcut.evaluate(() => {window.Calendar = {_flatpickrReady:true};});
    // The page loads its calendar lang file too; the legacy date formatter reads its day names.
    await shortcut.addScriptTag({path:path.join(web, 'share/calendar/lang/calendar-en.js')});
    await shortcut.addScriptTag({path:path.join(web, 'share/calendar/calendar-setup.js')});
    await shortcut.addScriptTag({content:shortcutJsp.slice(shortcutStart, shortcutEnd)});
    const shortcutOpen = () => shortcut.locator('.flatpickr-calendar.open').count();
    await shortcut.locator('#trigger').click();
    assert.equal(await shortcutOpen(), 1, 'the service-date trigger opens the calendar');
    assert.equal(await shortcut.locator('form input:visible').count(), 0, 'the stand-in field the calendar is bound to stays hidden');
    const todayIso = await shortcut.locator('.flatpickr-calendar.open .flatpickr-day.today').evaluate(el => {
      const d = el.dateObj;
      return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    });
    await shortcut.locator('.flatpickr-calendar.open .flatpickr-day.today').click();
    assert.equal(await shortcutOpen(), 1, 'several dates can be picked: the calendar stays open after a pick');
    await shortcut.locator('#label').click();
    assert.equal(await shortcutOpen(), 0, 'a click elsewhere closes it');
    assert.equal(await shortcut.locator('textarea[name="billDate"]').inputValue(), `${todayIso}\n`,
      'the page\'s onClose copies the picked date into the read-only box');
    await shortcut.locator('#trigger').click();
    assert.equal(await shortcutOpen(), 1);
    await shortcut.locator('#trigger').click();
    assert.equal(await shortcutOpen(), 0, 'the trigger closes the calendar it opened');
    assert.equal(await shortcut.locator('textarea[name="billDate"]').inputValue(), `${todayIso}\n`);
    assert.deepEqual(shortcutErrors, [], 'closing must not re-enter itself through the page\'s cal.hide()');

    // Production path: flatpickr and the French locale load asynchronously, so the setups are
    // queued and replayed once both have arrived, still without rewriting the fields.
    const queued = await browser.newPage();
    const queuedErrors = [];
    queued.on('pageerror', error => queuedErrors.push(error.message));
    await queued.goto(`http://127.0.0.1:${server.address().port}/queued`, {waitUntil: 'domcontentloaded'}); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- the URL is this script's own loopback fixture server bound to 127.0.0.1 on an ephemeral port and the path is a string literal
    assert.deepEqual(await queued.evaluate(() => window.queuedResults), [null, null, null]);
    assert.equal(await queued.evaluate(() => window.queuedBeforeLoad), 3);
    assert.deepEqual(await queued.evaluate(() => window.valuesBeforeLoad), ['2026-09-30', '21-Aug-2026', '']);
    // Still held: nothing has been replayed yet.
    assert.deepEqual(await queued.evaluate(() => [typeof window.flatpickr, Calendar._flatpickrReady,
      Calendar._pendingSetups.length, ['today', 'saved', 'empty'].some(id => document.getElementById(id)._flatpickr)]),
      ['undefined', false, 3, false]);
    releaseFlatpickr();
    await queued.waitForFunction(() => ['today', 'saved', 'empty']
      .every(id => document.getElementById(id)._flatpickr) && Calendar._pendingSetups.length === 0);
    assert.equal(await queued.locator('#today').inputValue(), '2026-09-30');
    assert.equal(await queued.locator('#saved').inputValue(), '21-Aug-2026');
    assert.equal(await queued.locator('#empty').inputValue(), '');
    assert.deepEqual(await queued.evaluate(() => {
      const instance = document.getElementById('today')._flatpickr;
      const date = instance.selectedDates[0];
      return [date.getFullYear(), date.getMonth(), date.getDate(), instance.l10n.months.longhand[8]];
    }), [2026, 8, 30, 'septembre']);
    assert.deepEqual(queuedErrors, []);
    console.log('PASS calendar preserves eForm values, keyboard trigger visibility and date selection, directly and after queued replay');
  } finally { releaseFlatpickr(); await browser.close(); server.close(); }
})().catch(error => {console.error(error); releaseFlatpickr(); server.close(); process.exitCode=1;});
