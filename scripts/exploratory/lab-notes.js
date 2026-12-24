// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {before, after, test} = require('node:test');
const h = require('../lib/playwright-harness');
const {randomBytes} = require('node:crypto');
const {removeOwnedHl7Labs} = require('../lab-forwarding-rules-playwright-checks');

let config, sql, browser, context;
const recorder = h.createRecorder();
before(async () => {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes', 'Requires a disposable demo database');
  config = h.readConfig();
  assert.ok(['127.0.0.1', 'localhost'].includes(new URL(config.baseUrl).hostname));
  sql = h.createSqlRunner(config.mysql);
  browser = await h.launchBrowser(config);
  context = await h.newContext(browser, config);
  context.setDefaultTimeout(30000);
  await h.login(context, config, recorder);
});
after(async () => {
  sql?.dispose();
  await browser?.close();
});

async function visit(t, path) {
  const page = await context.newPage();
  t.after(() => page.close());
  await h.gotoApp(page, config.baseUrl, path, 'load');
  return page;
}

async function fillRow(page, values) {
  for (const [name, value] of Object.entries(values)) {
    const el = page.locator('[id="test_1.' + name + '"]');
    if (name === 'flag') await el.selectOption(value);
    else await el.fill(value);
    await page.keyboard.press('Escape');
  }
}

for (const format of ['CML', 'GDML', 'MDS']) {
  for (const [label, note] of [['plain', 'Before and after'], ['ampersand', 'Before & after'],
    ['two lines', 'First line\nSecond line']]) {
    test(format + ' manual lab round trip, ' + label, async t => {
      const accession = 'QA' + randomBytes(6).toString('hex').toUpperCase();
      // CML can report success with NULL accessionNum. Match the unique raw message too.
      const ids = () => sql.rows('SELECT lab_id FROM hl7TextMessage WHERE LOCATE(?, FROM_BASE64(message)) > 0',
        [accession]).flat();
      assert.deepEqual(ids(), []);
      t.after(() => removeOwnedHl7Labs(sql, ids()));
      const form = await visit(t, '/oscarMDS/ViewCreateLab');
      await form.locator('#labname').selectOption(format);
      for (const [id, value] of Object.entries({accession, lab_req_date: '2026-07-11 08:35',
        lastname: 'FAKE-' + accession, firstname: 'Workflow', dob: '1980-01-02'})) {
        await form.locator('#' + id).fill(value);
        await form.keyboard.press('Escape');
      }
      await form.getByRole('link', {name: 'Add Test'}).click();
      await fillRow(form, {valDate: '2026-07-11 09:00', code: '7941', lab_test_name: 'QA longitudinal',
        codeVal: '4.20', codeUnit: 'mg/L', flag: 'A', refRangeLow: '1', refRangeHigh: '4', labnotes: note});
      form.once('dialog', d => d.accept());
      await Promise.all([
        form.waitForNavigation({waitUntil: 'load'}),
        form.locator('form[name=testForm] button[type=submit]').click(),
      ]);
      const labs = ids();
      if (!/Lab submitted successfully/.test(await form.locator('body').innerText())) {
        assert.equal(await form.locator('[id="test_1.labnotes"]').inputValue(), note);
        assert.deepEqual(labs, []);
        assert.fail('Submission rejected, draft retained');
      }
      assert.equal(labs.length, 1);
      const report = await context.newPage();
      t.after(() => report.close());
      const response = await report.goto(config.baseUrl + '/lab/CA/ALL/ViewLabDisplay?segmentID='
        + labs[0] + '&providerNo=999998');
      assert.equal(response.status(), 200, 'Saved lab must open');
      const text = (await report.locator('body').innerText()).replace(/\s+/g, ' ');
      assert.ok(text.includes(accession) && text.includes('4.20'), 'Wrong report or missing value');
      assert.ok(text.includes(note.replace(/\s+/g, ' ')), 'Viewer omitted part of the note');
    });
  }
}
