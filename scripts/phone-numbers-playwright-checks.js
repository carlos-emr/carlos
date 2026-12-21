#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Real browser, server and MariaDB checks for telephone entry. Run on an isolated
 * devcontainer with npm run test:phone-numbers-playwright. Only synthetic records
 * owned by runWorkflow are updated. No fax, referral or prescription is sent.
 *
 * Each save uses the live form and its current version. No requests are replayed.
 * SQL checks the physical columns independently of what the getters display.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { clickAndAwaitReload, clickOpensPopupOrNavigates } = require('./lib/playwright-ui');
const { masterRecordLink } = require('./lib/master-record-link');

const UPDATE = /\/demographic\/DemographicUpdate$/;
const READER = /\/share\/javascript\/carlosPhoneInput\.js(?:\?|$)/;
const FORM = '#editDemographic';
const LEGACY = 'old switchboard';
// Additional unreadable values expected from this check after harness cleanup.
// The temporary legacy pharmacy row is owned and its removal is asserted.
const notStored = 0;

function isUpdate(request) {
  return request.method() === 'POST' && UPDATE.test(new URL(request.url()).pathname);
}

async function assertProtected(request) {
  const body = new URLSearchParams(request.postData());
  const headers = await request.allHeaders();
  h.assert(Boolean(body.get('CSRF-TOKEN') || headers['csrf-token']), 'A save was missing its CSRF token');
}

async function type(input, value) {
  await input.fill(value);
  await input.press('Tab');
}

async function message(input, key) {
  const matches = await input.evaluate((box, name) => {
    const expected = box.ownerDocument.getElementById('carlosPhoneMessages')?.dataset[name];
    const described = (box.getAttribute('aria-describedby') || '').split(/\s+/);
    return expected && !expected.startsWith('???') && !expected.startsWith('phone.')
      && described.some(id => {
        const text = box.ownerDocument.getElementById(id);
        return text?.getAttribute('role') === 'alert' && text.textContent.trim() === expected;
      });
  }, key);
  h.assert(matches && await input.getAttribute('aria-invalid') === 'true', 'Missing localized phone refusal: ' + key);
}

async function withoutReader(page, fn, target = 'page', recorder = null) {
  // Return an empty script so the strict harness still fails on any unrelated
  // script or network error. Verify that the real request was intercepted.
  let blocked = 0;
  // Chromium correctly refuses the fixture's empty bytes on SRI-pinned pages. Account
  // for exactly that digest, URL and response while keeping the strict harness active.
  const emptyDigest = require('node:crypto').createHash('sha384').digest('base64');
  const expected = [];
  const firstIssue = recorder?.consoleIssues.length;
  let refused = 0;
  const onConsole = message => {
    const index = expected.indexOf(message.text());
    if (index < 0 || message.type() !== 'error') return;
    const issue = recorder.consoleIssues.findIndex((entry, i) =>
      i >= firstIssue && entry.type === 'error' && entry.text === message.text());
    if (issue < 0) return;
    expected.splice(index, 1);
    recorder.consoleIssues.splice(issue, 1);
    refused++;
  };
  const block = route => {
    blocked++;
    if (recorder) expected.push(`Failed to find a valid digest in the 'integrity' attribute for resource '${route.request().url()}' `
      + `with computed SHA-384 integrity '${emptyDigest}'. The resource has been blocked.`);
    return route.fulfill({ contentType: 'application/javascript', body: '' });
  };
  await page.route(READER, block);
  if (recorder) page.on('console', onConsole);
  try {
    await page.reload({waitUntil: 'load'});
    if (target === 'page') h.assert(blocked > 0 && await page.evaluate(() => !window.carlosPhoneInput),
      'The telephone reader was still active in a server-only test');
    await fn();
    // A pharmacy loads the reader inside its modal, after the parent reload.
    if (recorder) h.assert(refused > 0, 'The form did not reject the empty phone reader');
    h.assert(blocked > 0, 'The reader was never requested');
  } finally {
    if (recorder) page.off('console', onConsole);
    await page.unroute(READER, block);
  }
}

async function patientEntry(s) {
  const { master, patient, sql } = s;
  const select = name => master.locator(FORM + ' [name="' + name + '"]').first();
  const home = select('phone'), work = select('phone2'), mobile = select('demo_cell');
  const save = master.locator('#updateButton input[type="submit"]').first();
  const stored = column => sql.value('SELECT ' + column + ' FROM demographic WHERE demographic_no=' + patient);
  const extra = key => sql.value('SELECT value FROM demographicExt WHERE demographic_no=? AND key_val=?', [patient, key]);
  const owners = "table_name='demographic' AND row_key=" + h.sqlString(patient);
  const fixes = () => sql.value("SELECT COUNT(*) FROM phone_number_original WHERE kind='typo-fixed' AND " + owners);
  s.cleanup(() => {
    sql.execute('DELETE FROM phone_number_original WHERE (' + owners + ') OR (table_name=\'demographicExt\' AND row_key IN'
      + ' (SELECT CAST(id AS CHAR) FROM demographicExt WHERE demographic_no=' + patient + '));'
      + ' DELETE FROM demographicExtArchive WHERE demographic_no=' + patient + ';'
      + ' DELETE FROM demographiccust WHERE demographic_no=' + patient);
  });
  async function edit() {
    await master.locator('#editBtn').click();
    await save.waitFor({state: 'visible'});
  }
  async function update() {
    const [response] = await Promise.all([
      master.waitForResponse(r => isUpdate(r.request())),
      clickAndAwaitReload(master, save, {label: 'Save patient phones'}),
    ]);
    h.assert(response.status() < 400, 'The server refused a valid telephone edit');
    await assertProtected(response.request());
    await edit();
  }
  await s.step('invalid phones block the button and scripted submits without prompting', async () => {
    sql.execute('UPDATE demographic SET phone2=?, postal=? WHERE demographic_no=?', [LEGACY, 'K1A0B1', patient]);
    await master.reload({waitUntil: 'load'});
    await edit();
    for (const input of [home, work]) {
      h.assert(await input.evaluate(el => el.maxLength < 0 || el.maxLength >= 40), 'A patient number is limited to fewer than 40 characters');
    }
    let posted = false;
    const watch = req => { if (isUpdate(req)) posted = true; };
    master.on('request', watch);
    try {
      await type(home, '555-0177');
      await message(home, 'areaCodeNeeded');
      await save.click();
      await home.evaluate(input => input.form.submit());
      await message(home, 'areaCodeNeeded');
      h.assert(!posted, 'An invalid number reached the patient update action');
    } finally {
      master.off('request', watch);
    }
    await type(select('hPhoneExt'), '201');
    await type(home, '416-555-0101 x22');
    await message(home, 'extensionConflict');
    h.assert(await select('hPhoneExt').inputValue() === '201', 'A conflicting extension overwrote the companion field');
  });
  await s.step('a corrected home phone moves its extension and preference and preserves legacy text', async () => {
    await type(select('hPhoneExt'), '');
    await type(home, '(416) 555-0101 x22*');
    h.assert(await home.inputValue() === '416-555-0101' && await select('hPhoneExt').inputValue() === '22',
      'The readable base and extension were not separated');
    h.assert(await select('homePreferred').isChecked(), 'The preference mark was ignored');
    await update();
    h.assert(stored('phone') === '+14165550101' && extra('hPhoneExt') === '22', 'The home phone did not persist separately from its extension');
    h.assert(extra('phone_preference') === 'home', 'The home preference did not persist');
    h.assert(stored('phone2') === LEGACY && await work.inputValue() === LEGACY, 'An untouched legacy number changed');
    h.assert(await home.inputValue() === '416-555-0101', 'The home phone did not reopen in readable form');
  });
  await s.step('a browser correction is visible and the preference moves to the cell', async () => {
    await type(work, '604=555-0102');
    h.assert(await work.inputValue() === '604-555-0102', 'The work phone was not corrected');
    const correction = await work.evaluate(el => el.nextElementSibling?.textContent);
    const changed = await master.locator('#carlosPhoneMessages').first().getAttribute('data-changed-from');
    h.assert(changed && correction === changed.replace('{0}', '604=555-0102'), 'The correction did not name the original text');
    await type(mobile, '*1 613 555 0103');
    h.assert(await select('cellPreferred').isChecked() && !await select('homePreferred').isChecked()
      && !await select('workPreferred').isChecked(), 'More than one preferred number is selected');
    await update();
    h.assert(stored('phone2') === '+16045550102' && extra('demo_cell') === '+16135550103', 'Edited phone bytes differ from the stored form');
    h.assert(extra('phone_preference') === 'cell', 'The cell preference did not persist');
    h.assert(fixes() === '0', 'A browser correction was recorded as a server fix');
  });
  await s.step('an international dial prefix is fixed on the server even with the browser reader enabled', async () => {
    await type(work, '0044 20 7946 0958');
    await update();
    h.assert(stored('phone2') === '+442079460958' && await work.inputValue() === '+44 20 7946 0958',
      'The international phone did not reopen in readable form');
    h.assert(fixes() === '1', 'The international dial prefix fix was lost');
  });
  await withoutReader(master, async () => {
    await s.step('the server stores the same forms without the reader and archives its typo fix', async () => {
      await edit();
      await type(home, '604=555-0123');
      await type(work, '+1 (416) 555-0104');
      await type(mobile, '6135550105');
      await update();
      h.assert(stored('phone') === '+16045550123' && stored('phone2') === '+14165550104'
        && extra('demo_cell') === '+16135550105', 'Server-only normalization differs from normal entry');
      h.assert(fixes() === '2', 'The server fix did not add exactly one archive row');
      h.assert(await home.inputValue() === '604-555-0123' && await work.inputValue() === '416-555-0104'
        && await mobile.inputValue() === '613-555-0105', 'The server-only changes did not reopen in readable form');
    });
    await s.step('the server refuses a short number without a partial save and keeps the submitted text', async () => {
      const expected = await master.locator('#carlosPhoneMessages').first().getAttribute('data-area-code-needed');
      await type(home, '555-0177');
      await type(work, '416-555-0107');
      const mark = failureMark(s.recorder);
      const [response] = await Promise.all([
        master.waitForResponse(r => isUpdate(r.request())), save.click(),
      ]);
      h.assert(response.status() === 400, 'The server accepted a seven-digit number');
      const alert = master.locator(FORM + ' [id^="patient-phone-postback-"][role="alert"]').first();
      await alert.waitFor({state: 'visible'});
      h.assert(expected && (await alert.innerText()).includes(expected) && await home.getAttribute('aria-invalid') === 'true',
        'The server did not return its localized area-code message at the phone field');
      consumeExpectedFailure(s.recorder, mark, {status: 400, path: UPDATE});
      h.assert(await master.locator('#editDemographicWrapper.editing #swipeButtonBottom').isVisible()
        && !await master.locator('.record-alert-row').isVisible(),
      'Phone correction lost the bottom swipe action or exposed the saved alert over its draft');
      h.assert(stored('phone') === '+16045550123' && stored('phone2') === '+14165550104',
        'A refused edit wrote part of the form');
      h.assert(await home.inputValue() === '555-0177' && await work.inputValue() === '416-555-0107',
        'The refused form lost a submitted number');
      await type(home, '416.555.0106');
      await update();
      h.assert(stored('phone') === '+14165550106' && stored('phone2') === '+14165550107',
        'The corrected postback could not be saved');
    });
  }, 'page', s.recorder);
}

function isPharmacyWrite(request) {
  const url = new URL(request.url());
  return request.method() === 'POST' && /\/rx\/managePharmacy$/.test(url.pathname)
    && ['save', 'add'].includes(url.searchParams.get('method'));
}

async function pharmacyEntry(s) {
  const { sql } = s;
  const name = s.marker + ' Pharmacy';
  const owned = 'SELECT recordID FROM pharmacyInfo WHERE name=' + h.sqlString(name);
  h.assert(sql.rows(owned).length === 0, 'The synthetic pharmacy marker is already in use');
  s.cleanup(() => {
    for (const [id] of sql.rows(owned)) {
      h.assert(/^[1-9]\d*$/.test(id), 'Unexpected pharmacy identifier');
      h.assert(sql.value('SELECT COUNT(*) FROM demographicPharmacy WHERE pharmacyID=?', [id]) === '0',
        'The synthetic pharmacy was linked to another record');
      sql.execute('DELETE FROM phone_number_original WHERE table_name=? AND row_key=?', ['pharmacyInfo', id]);
      sql.execute('DELETE FROM pharmacyInfo WHERE recordID=? AND name=?', [id, name]);
    }
    h.assert(!sql.rows(owned).length, 'Pharmacy cleanup was incomplete');
  });
  const rx = await s.popup(s.master, masterRecordLink(s.master, 'rx/choosePatient').first(), 'phone-rx');
  await rx.locator('a[href$="/rx/managePharmacy"]').click();
  await rx.waitForURL(/\/rx\/managePharmacy(?:\?|$)/);
  h.assert(await rx.locator('#demographicNo').inputValue() === s.patient, 'The pharmacy editor opened a different patient');
  const frame = rx.frameLocator('#pharmacyModalIframe');
  const field = id => frame.locator('#pharmacy' + id);
  const fax = field('Fax'), phone = field('Phone1');
  const save = frame.locator('input[onclick="savePharmacy();"]');
  const writes = [];
  rx.on('request', request => { if (isPharmacyWrite(request)) writes.push(request); });

  async function blankFax() {
    const count = writes.length;
    const dialogs = await h.withExpectedDialogs(rx, () => save.click());
    h.assert(dialogs.length === 1 && dialogs[0].type === 'alert',
      'A blank pharmacy fax did not request a correction before confirmation');
    // The alert handler returns before the iframe regains focus in Chromium.
    await rx.waitForFunction(() => document.querySelector('#pharmacyModalIframe')
      .contentDocument?.activeElement?.id === 'pharmacyFax');
    h.assert(writes.length === count, 'A blank pharmacy fax was submitted');
  }
  await s.step('the pharmacy modal blocks a missing fax and short numbers before AJAX', async () => {
    await rx.locator('a[onclick="addPharmacy();"]').click();
    await field('Name').fill(name);
    await blankFax();
    await type(fax, '555-0131');
    await save.click();
    await message(fax, 'areaCodeNeeded');
    h.assert(!writes.length, 'An invalid pharmacy number reached the server');
    await type(phone, '1 (613) 555-0130');
    await type(fax, '613.555.0131');
    await save.click();
    await expectValue(sql, "SELECT COUNT(*) FROM pharmacyInfo WHERE name=? AND phone1=? AND fax=?", '1',
      'The new pharmacy did not store the normalized phone and fax', [name, '+16135550130', '+16135550131']);
    h.assert(writes.length === 1, 'The pharmacy was submitted more than once');
    await assertProtected(writes[0]);
  });

  const id = sql.value(owned);
  h.assert(/^[1-9]\d*$/.test(id), 'No owned pharmacy ID after save');
  const row = rx.locator('tr.pharmacyItem[pharmId="' + id + '"]');
  await row.waitFor();
  await s.step('the AJAX editor preserves untouched legacy text and requires a replacement for a cleared fax', async () => {
    sql.execute('UPDATE pharmacyInfo SET phone1=?, fax=? WHERE recordID=? AND name=?', [LEGACY, '', id, name]);
    await row.locator('a[onclick*="editPharmacy"]').click();
    await rx.waitForFunction(text => document.querySelector('#pharmacyModalIframe')
      .contentDocument?.getElementById('pharmacyPhone1')?.value === text, LEGACY);
    await phone.focus();
    await fax.focus();
    h.assert(await phone.inputValue() === LEGACY && await phone.getAttribute('aria-invalid') !== 'true',
      'The AJAX prefill was treated as a typed phone');
    await blankFax();
    await type(fax, '1-613-555-0132');
    const [dialogs] = await Promise.all([
      h.withExpectedDialogs(rx, () => save.click(), {promptText: 'yes'}),
      rx.waitForEvent('load'),
    ]);
    h.assert(dialogs.length === 1 && dialogs[0].type === 'prompt', 'A valid pharmacy edit lost its confirmation');
    await expectValue(sql, 'SELECT COUNT(*) FROM pharmacyInfo WHERE recordID=? AND phone1=? AND fax=?', '1',
      'Saving a fax rewrote untouched text', [id, LEGACY, '+16135550132']);
    await rx.waitForLoadState('load');
  });

  await withoutReader(rx, async () => {
    await s.step('a server-side pharmacy refusal is shown on the AJAX form', async () => {
      await rx.locator('a[onclick="addPharmacy();"]').click();
      await field('Name').fill(name);
      h.assert(await fax.evaluate(el => !el.ownerDocument.defaultView.carlosPhoneInput), 'The modal reader was not blocked');
      await type(fax, '555-0133');
      const mark = failureMark(s.recorder);
      const [response] = await Promise.all([rx.waitForResponse(r => isPharmacyWrite(r.request())), save.click()]);
      h.assert(response.status() === 400, 'The pharmacy server accepted a short fax number');
      const error = field('FaxError');
      await error.waitFor({state: 'visible'});
      const expected = await frame.locator('#carlosPhoneMessages').getAttribute('data-area-code-needed');
      h.assert(expected && (await error.innerText()).includes(expected) && await fax.inputValue() === '555-0133',
        'The pharmacy did not preserve the typed value and display the server message');
      consumeExpectedFailure(s.recorder, mark, {status: 400, path: /\/rx\/managePharmacy$/});
      h.assert(sql.rows(owned).length === 1, 'A refused add created a pharmacy');
    });
  }, 'iframe', s.recorder);
  await rx.close();
}

async function contactEntry(s) {
  const surname = s.marker + ' Contact';
  const contactRows = () => s.sql.rows('SELECT id FROM Contact WHERE lastName=?', [surname]);
  h.assert(contactRows().length === 0, 'The contact fixture marker already exists');
  s.cleanup(() => {
    for (const [id] of contactRows()) {
      h.assert(/^[1-9]\d*$/.test(id), 'Unexpected owned contact ID');
      h.assert(s.sql.value('SELECT COUNT(*) FROM DemographicContact WHERE type=2 AND contactId=? AND demographicNo<>?',
        [id, s.patient]) === '0', 'Contact linked to another chart');
      s.sql.execute('DELETE FROM DemographicContact WHERE type=2 AND contactId=? AND demographicNo=?', [id, s.patient]);
      s.sql.execute('DELETE FROM phone_number_original WHERE table_name=? AND row_key=?', ['Contact', id]);
      s.sql.execute('DELETE FROM Contact WHERE id=? AND lastName=?', [id, surname]);
    }
    h.assert(!contactRows().length, 'Owned directory contact remained after cleanup');
  });
  await s.step('the personal contact editor stores inline and companion extensions and lets Cancel close a flagged edit', async () => {
    // The default devcontainer has NEW_CONTACTS_UI disabled and shows the
    // relationship editor in the chart. The same directory is available directly.
    const manager = await s.context.newPage();
    await manager.goto(h.appUrl(s.config.baseUrl, '/demographic/Contact?method=manage&demographic_no=' + s.patient));
    await manager.locator('a[onclick="addContact();"]').click();
    await manager.locator('[name="contact_1.type"]').selectOption('2');
    const editor = await s.popup(manager, manager.locator('a[onclick*="doPersonalSearch"]').first(), 'phone-search');
    await clickAndAwaitReload(editor, editor.locator('a[href*="/demographic/Contact?method=addContact"]').first());
    const input = name => editor.locator('[name="contact.' + name + '"]');
    await input('lastName').fill(surname);
    await input('firstName').fill('Phone');
    await type(input('residencePhone'), '(613) 555-0150 ext. 1234567890');
    await type(input('cellPhone'), '6135550151');
    await type(input('workPhone'), '1 613 555 0152 x0044');
    await type(input('fax'), '613.555.0153');
    const [result] = await Promise.all([
      editor.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/demographic/Contact')),
      clickAndAwaitReload(editor, editor.locator('input[type="submit"][name="submit"]'), {label: 'Save contact'}),
    ]);
    h.assert(result.status() === 200, 'A valid contact phone was refused');
    await assertProtected(result.request());
    await expectValue(s.sql, 'SELECT COUNT(*) FROM Contact WHERE lastName=? AND residencePhone=?'
      + ' AND cellPhone=? AND workPhone=? AND workPhoneExtension=? AND fax=?', '1',
    'The directory did not store the phone fields and extensions as entered',
    [surname, '+16135550150;ext=1234567890', '+16135550151', '+16135550152', '0044', '+16135550153']);
    h.assert(await input('residencePhone').inputValue() === '613-555-0150 ext. 1234567890'
      && await input('workPhone').inputValue() === '613-555-0152' && await input('workPhoneExtension').inputValue() === '0044',
    'The directory did not restore the complete readable value');
    await type(input('fax'), '555-0153');
    await message(input('fax'), 'areaCodeNeeded');
    await Promise.all([
      editor.waitForEvent('close'),
      editor.locator('[name="Cancel"]').click({noWaitAfter: true}).catch(error => {
        // Chromium can destroy the popup before click() acknowledges window.close().
        if (!editor.isClosed() || !/Target page, context or browser has been closed/.test(error.message)) throw error;
      }),
    ]);
    await manager.close();
  });
}

async function workflow(s) {
  await patientEntry(s);
  // Restore the reader before opening any other patient pages.
  await s.master.reload({waitUntil: 'load'});
  await s.step('the review page lists the server fixes and excludes the browser correction', async () => {
    const { page: admin } = await clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel,#admin2').first(),
      {context: s.context, recorder: s.recorder, label: 'administration', timeout: 20000});
    await admin.waitForLoadState('load');
    const entry = admin.locator('a.xlink[rel$="/admin/phoneReview?method=view"]').first();
    await revealAuditLink(admin, entry, 20000);
    const start = performance.now();
    const [page] = await Promise.all([
      admin.waitForEvent('framenavigated', {predicate: frame => frame !== admin.mainFrame()
        && new URL(frame.url()).pathname.endsWith('/admin/phoneReview')}),
      entry.click(),
    ]);
    await page.waitForLoadState('load');
    console.log('  Phone review menu to load: ' + Math.round(performance.now() - start) + ' ms');
    await Promise.all([
      page.waitForURL(url => url.searchParams.get('list') === 'typosFixed'),
      page.locator('main nav a[href*="list=typosFixed"]').click(),
    ]);
    const rows = page.locator('main tbody tr').filter({has: page.getByText('#' + s.patient, {exact: true})});
    h.assert(await rows.count() === 2 && await rows.filter({hasText: '604=555-0123'}).count() === 1
      && await rows.filter({hasText: '0044 20 7946 0958'}).count() === 1, 'The fixes shown for the owned patient differ from the archive');
    if (admin !== s.schedule) await admin.close();
  });
  await pharmacyEntry(s);
  await contactEntry(s);
  await s.step('only the seeded legacy pharmacy value remains unreadable and no preference mark was stored', async () => {
    const rows = [
      ...s.sql.rows('SELECT phone, phone2 FROM demographic WHERE demographic_no=?', [s.patient]),
      ...s.sql.rows("SELECT value FROM demographicExt WHERE demographic_no=? AND key_val='demo_cell'", [s.patient]),
      ...s.sql.rows('SELECT residencePhone, cellPhone, workPhone, fax FROM Contact WHERE lastName=?', [s.marker + ' Contact']),
      ...s.sql.rows('SELECT phone1, fax FROM pharmacyInfo WHERE name=?', [s.marker + ' Pharmacy']),
    ].flat();
    h.assert(rows.length === 9 && !rows.some(value => value.includes('*')), 'A phone is missing or contains a star');
    const unreadable = rows.filter(value => !/^\+1\d{10}(?:;ext=\d+)?$/.test(value));
    h.assert(unreadable.length === 1 && unreadable[0] === LEGACY, 'Unexpected unreadable values after the phone saves');
  });
}

if (require.main === module) runWorkflow('phone-numbers', workflow);
module.exports = { workflow, isUpdate, isPharmacyWrite, assertProtected, withoutReader, notStored };
