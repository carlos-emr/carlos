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

    // Typed text. Flatpickr reads whatever pieces of its format it finds in the text and writes the
    // result back: 19800512 became 1984-03-02, and any date in another style 1 January of this year.
    const typed = await browser.newPage();
    const typedErrors = [], typedAlerts = [];
    typed.on('pageerror', error => typedErrors.push(error.message));
    typed.on('dialog', dialog => { typedAlerts.push(dialog.message()); return dialog.accept(); });
    // What a mouse has to reach comes first: a calendar opens below its box.
    await typed.setContent('<p id="elsewhere">Elsewhere</p><form id="f">'
      + '<p><a id="today" href="#">Today</a> <button id="save">Save</button> <button id="skip" formnovalidate>Print</button> '
      + '<button id="script" type="button">Save by script</button></p>'
      + '<input id="iso"><button id="iso_cal" type="button">Calendar</button>'
      + '<input id="time"><input id="dmy"><input id="month"><input id="partial">'
      + '<input id="stored" value="May 2019"><input id="storedIso" value="2019-05-04"><input id="storedTime" value="12 May 2019">'
      + '<input id="spelled" value="2026-01-05"><input id="spelledTime" value="2026-01-05 10:15">'
      + '<input id="spelledLive" value="2026-01-05"></form>'
      + '<form id="own" novalidate><input name="submit" type="submit" value="Save"><div id="section"><input id="ownIso"></div><input id="below"></form>');
    await typed.addStyleTag({path:path.join(web, 'library/flatpickr/flatpickr.min.css')});
    await typed.addScriptTag({path:path.join(web, 'library/flatpickr/flatpickr.min.js')});
    await typed.evaluate(() => {
      window.Calendar = {_flatpickrReady:true};
      window.saves = [];
      // Stands for the browser sending the form: nothing after it may run, nothing before it may be skipped.
      const record = form => window.saves.push([...form.querySelectorAll('input[id]')].filter(box => box.value)
        .map(box => `${box.id}=${box.value}`).join(' '));
      HTMLFormElement.prototype.submit = function () { record(this); };
      document.addEventListener('submit', event => { event.preventDefault(); record(event.target); });
      document.getElementById('today').addEventListener('click', event => {
        event.preventDefault(); document.getElementById('iso').value = '2026-07-01'; });
      document.getElementById('script').addEventListener('click', () => document.getElementById('f').submit());
      // A form that shows each date in a spelling of its own, 9 January 2026 for 2026-01-09.
      window.spell = event => {
        event.target.value = event.target.value.trim().replace(/^(\d{4})-01-(\d\d)/, (iso, year, day) => `${+day} January ${year}`);
      };
      for (const [id, when] of [['spelled', 'change'], ['spelledTime', 'change'], ['spelledLive', 'input']]) {
        document.getElementById(id).addEventListener(when, window.spell);
      }
    });
    await typed.addScriptTag({path:path.join(web, 'share/calendar/lang/calendar-en.js')});
    await typed.addScriptTag({path:path.join(web, 'share/calendar/calendar-setup.js')});
    await typed.evaluate(() => {
      Calendar.setup({inputField:'iso', button:'iso_cal', ifFormat:'%Y-%m-%d'});
      Calendar.setup({inputField:'time', ifFormat:'%Y-%m-%d %H:%M', showsTime:true});
      Calendar.setup({inputField:'dmy', ifFormat:'%d/%m/%Y'});
      Calendar.setup({inputField:'month', ifFormat:'%b %Y'});
      Calendar.setup({inputField:'partial', ifFormat:'%Y-%m-%d', partialDates:true});
      Calendar.setup({inputField:'stored', ifFormat:'%Y-%m-%d'});
      Calendar.setup({inputField:'storedIso', ifFormat:'%d/%m/%Y'});
      Calendar.setup({inputField:'storedTime', ifFormat:'%Y-%m-%d %H:%M', showsTime:true});
      Calendar.setup({inputField:'spelled', ifFormat:'%Y-%m-%d'});
      Calendar.setup({inputField:'spelledTime', ifFormat:'%Y-%m-%d %H:%M', showsTime:true});
      Calendar.setup({inputField:'spelledLive', ifFormat:'%Y-%m-%d'});
      Calendar.setup({inputField:'ownIso', ifFormat:'%Y-%m-%d'});
      ['spelled', 'spelledTime', 'spelledLive'].forEach(id => { document.getElementById(id).value = ''; });
    });
    const stored = 'stored=May 2019 storedIso=2019-05-04 storedTime=12 May 2019';
    const saves = () => typed.evaluate(() => window.saves.splice(0));
    const leave = {
      tab: () => typed.keyboard.press('Tab'),
      click: () => typed.locator('#elsewhere').click(),
    };
    const type = async (id, text, how) => {
      await typed.locator(`#${id}`).click();
      await typed.locator(`#${id}`).fill('');
      await typed.keyboard.type(text);
      await leave[how]();
      return typed.locator(`#${id}`).inputValue();
    };
    const marked = id => typed.locator(`#${id}`).evaluate(el => {
      const note = (el.getAttribute('aria-describedby') || '').split(' ').map(ref => ref && document.getElementById(ref)).find(Boolean);
      return [el.getAttribute('aria-invalid'), el.checkValidity(), note ? note.textContent : null];
    });
    const unmarked = [null, true, null];
    const refusals = {
      iso: ['19800512', '05/02/2026', '02-05-2026', '5/3/2026', 'Mar 5 2026', '20260405', '2026-02-31', '2026-13-01',
        '26-03-05', '2026', '2026-05', 'abc'],
      time: ['12/11/2026 09:30', '2026-05-12 25:00', '2026-05-12 9'],
      dmy: ['31/02/2026', '2026-05-12', '05/2026'],
      month: ['2018', 'Foo 2018'],
      partial: ['2019-13', '19'],
    };
    const examples = {iso:'2026-12-31', time:'2026-12-31 14:30', dmy:'31/12/2026', month:'Dec 2026', partial:'2026-12-31'};
    for (const [id, texts] of Object.entries(refusals)) {
      for (const text of texts) {
        for (const how of ['tab', 'click']) {
          assert.equal(await type(id, text, how), text, `${id}: "${text}" left by ${how} stays as typed`);
          const [invalid, valid, message] = await marked(id);
          assert.deepEqual([invalid, valid], ['true', false], `${id}: "${text}" left by ${how} is marked`);
          assert.ok(message && message.includes(examples[id]), `${id}: the message shows how to write it (${message})`);
        }
      }
      for (const button of ['#save', '#script']) {
        await typed.locator(button).click();
        assert.deepEqual(await saves(), [], `${id}: ${button} saves nothing while the date is unreadable`);
        assert.equal(await typed.locator(`#${id}`).evaluate(el => el === document.activeElement), true, `${id}: ${button} leads back to the box`);
      }
      await typed.locator(`#${id}`).click();
      await typed.locator(`#${id}`).fill('');
      assert.deepEqual(await marked(id), unmarked, `${id}: an empty box is not marked`);
      await leave.click();
      await typed.locator('#save').click();
      assert.deepEqual(await saves(), [stored], `${id}: an empty box can be saved`);
    }
    // The focus can go into the calendar and come back before the box is left.
    const visits = {
      'by key': async id => {
        await typed.keyboard.press('Alt+ArrowDown');
        assert.equal(await typed.locator('.flatpickr-day:focus').count(), 1);
        await typed.keyboard.press('Escape');
        assert.equal(await typed.locator(`#${id}`).evaluate(el => el === document.activeElement), true);
      },
      'by mouse': async id => {
        await typed.locator('.flatpickr-calendar.open .cur-year').click();
        await typed.locator(`#${id}`).click();
      },
    };
    for (const [id, text] of [['iso', '19800512'], ['time', '12/11/2026 09:30']]) {
      for (const [visit, through] of Object.entries(visits)) {
        for (const how of ['tab', 'click']) {
          await typed.locator(`#${id}`).click();
          await typed.locator(`#${id}`).fill('');
          await typed.keyboard.type(text);
          await through(id);
          await leave[how]();
          assert.equal(await typed.locator(`#${id}`).inputValue(), text, `${id}: visit ${visit}, left by ${how}`);
          assert.deepEqual((await marked(id)).slice(0, 2), ['true', false], `${id}: visit ${visit}, left by ${how} is marked`);
          await typed.locator('#save').click();
          assert.deepEqual(await saves(), [], `${id}: visit ${visit}, left by ${how} is not saved`);
        }
      }
      await typed.locator(`#${id}`).fill('');
      await leave.tab();
    }
    // Text that the page writes after the user's own was read is the page's.
    for (const [visit, through] of [['none', async () => {}], ...Object.entries(visits)]) {
      await typed.locator('#iso').click();
      await typed.locator('#iso').fill('');
      await typed.keyboard.type('2026-03-05');
      await through('iso');
      await leave.click();
      await typed.locator('#iso').click();
      await typed.locator('#iso').evaluate(el => { el.value = '5 March 2026'; });
      await leave.tab();
      assert.equal(await typed.locator('#iso').inputValue(), '5 March 2026', `visit ${visit}`);
      assert.deepEqual(await marked('iso'), unmarked, `visit ${visit}: the page's own text is not marked`);
    }
    await typed.locator('#iso').fill('');
    await leave.tab();
    // Only the user's own text is refused, not the spelling a form gives to a date typed or picked in its box.
    const pick = async day => {
      await typed.locator('.flatpickr-calendar.open .flatpickr-day:not(.prevMonthDay):not(.nextMonthDay)').nth(day - 1).click();
    };
    const respelled = {
      'typed': async (enter, how) => { await enter('2026-01-09'); await leave[how](); },
      'emptied, then picked': async (enter, how) => { await enter(''); await pick(9); await leave[how](); },
      'emptied, picked, then another day picked': async (enter, how, id) => {
        await enter(''); await pick(8); await leave[how]();
        await typed.locator(`#${id}`).click(); await pick(9); await leave[how]();
      },
      'typed unreadable, then picked': async (enter, how) => { await enter('19800512'); await pick(9); await leave[how](); },
      'refused, then picked': async (enter, how, id) => {
        // The form trims the blank, which does not make the text its own.
        await enter('19800512 '); await leave[how]();
        assert.deepEqual((await marked(id)).slice(0, 2), ['true', false], `${id}: unreadable text left by ${how} is marked`);
        await typed.locator('#save').click();
        assert.deepEqual(await saves(), [], `${id}: unreadable text left by ${how} is not saved`);
        await typed.locator(`#${id}`).click(); await pick(9); await leave[how]();
      },
      'refused, then typed as the message says': async (enter, how) => {
        await enter('19800512'); await leave[how](); await enter('2026-01-09'); await leave[how]();
      },
    };
    for (const [id, time] of [['spelled', ''], ['spelledTime', ' 10:15'], ['spelledLive', '']]) {
      for (const [name, fillIn] of Object.entries(respelled)) {
        for (const how of ['tab', 'click']) {
          // After a pick the focus is in the time boxes of the calendar, which a tab does not leave.
          if (how === 'tab' && time && name.includes('picked')) continue;
          await typed.locator(`#${id}`).evaluate((el, value) => {
            el._flatpickr.setDate(value);
            window.spell({target:el});
          }, `2026-01-05${time}`);
          await fillIn(async text => {
            // Flatpickr reports the change of a box with a time 300 ms after the calendar was left.
            if (time) await typed.waitForTimeout(350);
            await typed.locator(`#${id}`).click();
            await typed.keyboard.press('ControlOrMeta+A');
            await typed.keyboard.press('Delete');
            await typed.keyboard.type(/^2026/.test(text) ? text + time : text);
          }, how, id);
          const shown = `9 January 2026${time}`, where = `${id}: ${name}, left by ${how}`;
          await typed.waitForFunction(([box, value]) => document.getElementById(box).value === value, [id, shown], {timeout:3000})
            .catch(() => {});
          assert.equal(await typed.locator(`#${id}`).inputValue(), shown, where);
          await typed.locator('#save').click();
          assert.deepEqual(await saves(), [`${stored} ${id}=${shown}`], `${where} is saved`);
          assert.deepEqual(await marked(id), unmarked, `${where} is not marked`);
        }
      }
      await typed.locator(`#${id}`).fill('');
      await leave.tab();
    }
    const accepted = {
      iso: {'2026-03-05':'2026-03-05', '2026/03/05':'2026-03-05', '2026-3-5':'2026-03-05', '2024-02-29':'2024-02-29', 'today':null},
      time: {'2026-05-12 09:30':'2026-05-12 09:30', '2026-05-12':'2026-05-12 00:00'},
      dmy: {'05/12/2026':'05/12/2026', '5.12.2026':'05/12/2026'},
      month: {'mar 2018':'Mar 2018'},
      partial: {'2019':'2019-01-01', '2019-05':'2019-05-01', '2019-05-06':'2019-05-06'},
    };
    for (const [id, texts] of Object.entries(accepted)) {
      for (const [text, expected] of Object.entries(texts)) {
        for (const how of ['tab', 'click']) {
          const value = await type(id, text, how);
          if (expected) assert.equal(value, expected, `${id}: "${text}" left by ${how}`);
          else assert.match(value, /^\d{4}-\d{2}-\d{2}$/, `${id}: "${text}" left by ${how}`);
          assert.deepEqual(await marked(id), unmarked, `${id}: "${text}" left by ${how} is not marked`);
        }
      }
      await typed.locator(`#${id}`).fill('');
      await leave.tab();
    }
    // Enter commits the text and submits the form in one key press.
    await typed.locator('#iso').click();
    await typed.keyboard.type('19800512');
    await typed.keyboard.press('Enter');
    assert.equal(await typed.locator('#iso').inputValue(), '19800512');
    assert.deepEqual(await saves(), [], 'Enter in the box saves nothing while the date is unreadable');
    // A button that skips the browser's checks (print, cancel) still works.
    await typed.locator('#skip').click();
    assert.deepEqual(await saves(), [`iso=19800512 ${stored}`]);
    // The calendar and the page's own scripts correct the box.
    await typed.locator('#iso_cal').click();
    await typed.locator('.flatpickr-calendar.open .flatpickr-day.today').click();
    assert.match(await typed.locator('#iso').inputValue(), /^\d{4}-\d{2}-\d{2}$/);
    assert.deepEqual(await marked('iso'), unmarked, 'a picked date clears the mark');
    await type('iso', '19800512', 'tab');
    await typed.locator('#today').click();
    await typed.locator('#save').click();
    assert.deepEqual(await saves(), [`iso=2026-07-01 ${stored}`], 'a date the page put in clears the mark');
    // Text the page opened with is the server's: passing through the box neither changes nor refuses it.
    for (const [id, text] of [['stored', 'May 2019'], ['storedIso', '2019-05-04'], ['storedTime', '12 May 2019']]) {
      for (const how of ['tab', 'click']) {
        await typed.locator(`#${id}`).click();
        await leave[how]();
        assert.equal(await typed.locator(`#${id}`).inputValue(), text, `${id} left by ${how}`);
        assert.deepEqual(await marked(id), unmarked, `${id} left by ${how}`);
      }
    }
    // A form that turns the browser's checks off, with a control named "submit", and a box hidden since.
    await type('ownIso', '19800512', 'tab');
    // The message lies over the row below, so it goes out of the way of the box being filled in there.
    assert.equal(await typed.evaluate(() => document.activeElement.id), 'below');
    const message = typed.locator('#section [role=alert]');
    assert.equal(await message.isVisible(), false, 'the message does not cover the box in use');
    await typed.locator('#dmy').focus();
    assert.equal(await message.isVisible(), true, 'the message is back when it covers nothing in use');
    await typed.keyboard.press('Escape');
    await typed.locator('#own [name=submit]').click();
    assert.deepEqual(await saves(), [], 'a novalidate form is not saved either');
    assert.deepEqual(typedAlerts, []);
    await typed.locator('#section').evaluate(el => { el.hidden = true; });
    await typed.locator('#own [name=submit]').click();
    assert.deepEqual(await saves(), []);
    assert.equal(typedAlerts.length, 1, 'a box out of sight is named in a message');
    assert.match(typedAlerts[0], /19800512/);
    assert.deepEqual(typedErrors, []);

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
    console.log('PASS calendar preserves eForm values and unreadable typed text, keyboard trigger visibility and date selection, directly and after queued replay');
  } finally { releaseFlatpickr(); await browser.close(); server.close(); }
})().catch(error => {console.error(error); releaseFlatpickr(); server.close(); process.exitCode=1;});
