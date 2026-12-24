#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// #5783: native admin saves exercise the retry-reset wiring without contacting a fax provider.
const h = require('./lib/playwright-harness');
const {runWorkflow} = require('./lib/workflow-session');
const {createFaxConfigGuard} = require('./lib/fax-config-state');

function preflightConfig() {
  if (process.env.CARLOS_DISPOSABLE_HOST !== 'true' || process.env.EXCLUSIVE !== '1') {
    throw new h.SkipCheck('Requires a disposable exclusive application host');
  }
}
function preflight({sql}) {
  if (sql.value('SELECT COUNT(*) FROM fax_config WHERE active=1') !== '0') {
    throw new h.SkipCheck('Refusing to replace configuration while a fax account is active');
  }
}

async function requireOwnedAccount(frame, id, faxUser, accountName) {
  const form = frame.locator('#configFrm');
  await form.waitFor();
  const matches = await form.evaluate((element, expected) =>
    element.elements.namedItem('id')?.value === expected.id
      && element.elements.namedItem('faxUser')?.value === expected.faxUser
      && element.elements.namedItem('accountName')?.value === expected.accountName,
  {id, faxUser, accountName});
  h.assert(matches, 'The installed fax form did not load the owned account from the fixture database');
}

async function workflow(s) {
  const {sql, marker, schedule, config} = s;
  const own = {faxUser: '123456', accountName: marker};
  const guard = createFaxConfigGuard({sql, own});
  guard.begin();
  s.cleanup(() => guard.finish());
  // The entire inactive configuration is private-snapshotted and restored byte for
  // byte. Both test accounts stay disabled, so no provider is contacted.
  sql.execute('DELETE FROM fax_config WHERE active=0 OR active IS NULL');
  const id = h.insertId(sql, `INSERT INTO fax_config
    (faxUser,faxNumber,senderEmail,accountName,active,download,providerType,queue)
    VALUES(?,?,?,?,0,0,'SRFAX',1)`, 'owned inactive fax account',
  [own.faxUser, '4165550100', 'fake@example.invalid', own.accountName]);
  await h.gotoApp(schedule, config.baseUrl, '/administration');
  await schedule.locator('button[data-bs-target="#collapseFifteen"]').click();
  const link = schedule.locator('a.xlink[rel$="/admin/ViewConfigureFax"]');
  await link.click();
  const frame = schedule.frameLocator('#myFrame');
  // The rendered row proves the application sees the same unique fixture as the SQL guard.
  await requireOwnedAccount(frame, id, own.faxUser, marker);
  await frame.locator('#faxPasswd').fill('FAKE-5783-password');

  async function save(name, expectedId = id) {
    await frame.locator('#accountName').fill('');
    await frame.locator('#accountName').pressSequentially(name);
    h.assert(!await frame.locator('#on').isChecked() && await frame.locator('#of').isChecked(),
      'Owned fax account was enabled');
    h.assert(!await frame.locator('#downloadCheckbox').isChecked(), 'Owned inbound polling was enabled');
    const [response] = await Promise.all([
      schedule.waitForResponse(answer => answer.request().method() === 'POST'
        && new URL(answer.url()).pathname.endsWith('/admin/ManageFax')
        && new URLSearchParams(answer.request().postData() || '').get('method') === 'configure', {timeout: 30000}),
      frame.locator('#submit').click(),
    ]);
    const payload = await response.json();
    h.assert(response.status() === 200 && payload.success === true, 'Native fax configuration save was refused');
    const savedId = String(payload.accountId);
    h.assert(/^[1-9]\d*$/.test(savedId) && (expectedId === null ? savedId !== id : savedId === expectedId),
      'The save did not target the expected account');
    const rows = sql.rows('SELECT accountName,active,download,faxPasswd IS NOT NULL FROM fax_config WHERE id=?', [savedId]);
    h.assert(JSON.stringify(rows) === JSON.stringify([[name, '0', '0', '1']]), 'Owned fax settings were not persisted exactly');
    h.assert(sql.value('SELECT COUNT(*) FROM fax_config WHERE active=1 OR download=1') === '0', 'Fax polling was enabled');
    await schedule.waitForFunction(() => document.querySelector('#myFrame')?.contentDocument
      ?.getElementById('submit')?.disabled === true, null, {timeout: 20000});
    h.assert(await frame.locator('#id').inputValue() === savedId, 'Subsequent edits would target a different account');
    return savedId;
  }
  await s.step('an inactive account saves through the native admin action without enabling polling', async () => {
    await save(marker + ' saved');
  });
  await s.step('reopening and saving the masked password retains its encrypted stored bytes', async () => {
    const credential = sql.value('SELECT HEX(faxPasswd) FROM fax_config WHERE id=?', [id]);
    await link.click();
    await requireOwnedAccount(frame, id, own.faxUser, marker + ' saved');
    h.assert(await frame.locator('#faxPasswd').inputValue() === '**********', 'Stored fax password was not masked');
    await save(marker + ' saved again');
    h.assert(sql.value('SELECT HEX(faxPasswd) FROM fax_config WHERE id=?', [id]) === credential, 'Masked fax credential was rewritten');
  });
  await s.step('adding and editing a separate SRFax account preserves the original account and credentials', async () => {
    const credential = sql.value('SELECT HEX(faxPasswd) FROM fax_config WHERE id=?', [id]);
    await frame.locator('#addFaxAccount').click();
    await frame.locator('#id[value="-1"]').waitFor({state: 'attached'});
    for (const field of ['faxUser', 'faxPasswd', 'faxNumber', 'senderEmail', 'accountName']) {
      h.assert(await frame.locator('#' + field).inputValue() === '', 'New account inherited existing account data');
    }
    await frame.locator('#faxUser').fill('654321');
    await frame.locator('#faxPasswd').fill('FAKE-5783-replacement');
    await frame.locator('#faxNumber').fill('4165550101');
    await frame.locator('#senderEmail').fill('replacement@example.invalid');
    const replacement = await save(marker + ' replacement', null);
    await save(marker + ' updated', replacement);
    h.assert(sql.value('SELECT COUNT(*) FROM fax_config') === '2', 'Saving the new account twice changed account count');
    h.assert(sql.value('SELECT HEX(faxPasswd) FROM fax_config WHERE id=? AND faxNumber=?', [id, '4165550100']) === credential,
      'The original line or its password changed');
    await frame.locator(`#faxAccountPicker a[href$="faxAccountId=${id}"]`).click();
    await frame.locator(`#id[value="${id}"]`).waitFor({state: 'attached'});
    await requireOwnedAccount(frame, id, own.faxUser, marker + ' saved again');
  });
}
if (require.main === module) runWorkflow('fax-configuration-save', workflow,
  {openPatient: false, preflightConfig, preflight});
module.exports = {preflightConfig, preflight, workflow};
