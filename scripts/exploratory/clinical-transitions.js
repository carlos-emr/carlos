// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
// #7277. Run only on the disposable Ontario demo specified in the report.
// The referral test enrolls one synthetic patient after explicit confirmation.
'use strict';

const {before, after, test} = require('node:test');
const assert = require('node:assert/strict');
const h = require('../lib/playwright-harness');
const {openChart} = require('../echart-navbar-modules-playwright-checks');

let browser, context, config;
const recorder = h.createRecorder();
before(async () => {
  config = h.readConfig();
  browser = await h.launchBrowser(config);
  context = await h.newContext(browser, config);
  context.setDefaultTimeout(30000);
  await h.login(context, config, recorder);
});
after(async () => browser?.close());

async function visit(t, path) {
  const page = await context.newPage();
  t.after(() => page.close());
  await h.gotoApp(page, config.baseUrl, path, 'load');
  await h.assertNotErrorPage(page, 'demo workflow');
  return page;
}

test('Quick Open keeps keyboard focus after tabbing out of Calculators', async t => {
  const master = await visit(t, '/demographic/DemographicEdit?demographic_no=1');
  const chart = await openChart(context, master, recorder, 30000);
  const toggle = chart.locator('#chartCalculatorsToggle');
  const menu = chart.locator('#chartCalculatorsMenu');
  const quick = chart.locator('#enTemplate');
  await toggle.press('Enter');
  await menu.waitFor({state: 'visible'});
  const count = await menu.locator('[role=menuitem]').count();
  assert.ok(count > 0);
  for (let i = 0; i < count; i++) await chart.keyboard.press('Tab');
  const focused = () => quick.evaluate(input => document.activeElement === input);
  assert.ok(await focused(), 'Tab path to Quick Open changed');
  await chart.keyboard.type('FAKE');
  await chart.keyboard.press('ArrowDown');
  assert.deepEqual({quick: await focused(), open: await menu.isVisible()}, {quick: true, open: false});
});

test('a capacity acknowledgement belongs to one program', async t => {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes', 'Referral submission needs a disposable demo');
  assert.ok(['localhost', '127.0.0.1'].includes(new URL(config.baseUrl).hostname));
  const page = await visit(t, '/programs/ProgramReferral?demographicNo=10');
  const program = page.locator('#refProgramId');
  const confirm = page.locator('#refConfirmOverCapacity');
  const optionFor = name => program.getByRole('option', {name, exact: true});
  const counts = async () => Promise.all(['FAKE A Direct', 'FAKE B Direct']
    .map(name => optionFor(name).getAttribute('data-enrolled')));
  // Supply two full demo programs created as described in the manual steps.
  for (const name of ['FAKE A Direct', 'FAKE B Direct']) {
    const option = optionFor(name);
    assert.equal(await option.count(), 1, 'Seed both FAKE programs first');
    assert.equal(await option.getAttribute('data-waitlist'), 'false');
    assert.equal(await option.getAttribute('data-capacity'), '1');
    assert.equal(await option.getAttribute('data-at-capacity'), 'true', 'Fill both demo slots first');
  }
  assert.deepEqual(await counts(), ['1', '1']);
  const destination = await optionFor('FAKE B Direct').getAttribute('value');
  const reason = 'FAKE capacity check';
  const notes = 'FAKE first line\nKeep this second line';
  const submit = async () => {
    const [response] = await Promise.all([
      page.waitForNavigation(),
      page.getByRole('button', {name: 'Submit Referral', exact: true}).click(),
    ]);
    assert.equal(response?.status(), 200);
    await h.assertNotErrorPage(page, 'demo referral');
  };
  await program.selectOption({label: 'FAKE A Direct'});
  await page.locator('#refPriority').selectOption('URGENT');
  await page.locator('#refReason').fill(reason);
  await page.locator('#refNotes').fill(notes);
  await page.locator('#refCreateTickler').uncheck();
  await confirm.check();
  await program.selectOption({label: 'FAKE B Direct'});
  await confirm.waitFor({state: 'visible'});
  assert.equal(await confirm.isChecked(), false, 'Program B inherited confirmation for A');
  await submit();
  assert.match(await page.locator('.alert-danger').innerText(), /confirm over-capacity enrollment/i);
  assert.equal(await program.inputValue(), destination);
  assert.equal(await page.locator('#refPriority').inputValue(), 'URGENT');
  assert.equal(await page.locator('#refReason').inputValue(), reason);
  assert.equal(await page.locator('#refNotes').inputValue(), notes);
  assert.equal(await confirm.isChecked(), false);
  assert.deepEqual(await counts(), ['1', '1'], 'Unconfirmed submission changed enrollment');
  await confirm.check();
  await submit();
  assert.match(await page.locator('.alert-success').innerText(), /directly enrolled/i);
  assert.deepEqual(await counts(), ['1', '2'], 'Only program B should gain an enrollment');
});

test('temporary Cardiology preset agrees with the editor and live chart', async t => {
  const chart = await visit(t, '/encounter/chartspace?demographicNo=2');
  const popup = context.waitForEvent('page');
  await chart.locator('#cs-layout-edit').click();
  const editor = await popup;
  const preset = editor.locator('#cs-layout-preset');
  await preset.waitFor();
  assert.equal(await preset.inputValue(), 'familyPractice', 'Start on the Family practice layout');
  editor.once('dialog', dialog => dialog.accept());
  await Promise.all([
    editor.waitForEvent('framenavigated', {predicate: frame => frame === editor.mainFrame()}),
    preset.selectOption('cardiology'),
  ]);
  await editor.waitForLoadState('load');
  await editor.locator('#cs-layout-text').click();
  const exported = JSON.parse(await editor.locator('dialog:visible textarea').inputValue());
  assert.equal(exported.preset, 'cardiology');
  const state = {
    selector: await preset.inputValue(),
    editor: await editor.locator('#cs-layout-name').innerText(),
    live: await chart.locator('#cs-layout-name').innerText(),
  };
  await editor.getByRole('button', {name: 'Close', exact: true}).click();
  await editor.locator('#cs-layout-discard').click();
  assert.deepEqual({
    selector: state.selector,
    editor: /Cardiology/i.test(state.editor),
    live: /Cardiology/i.test(state.live),
  }, {selector: 'cardiology', editor: true, live: true});
});
