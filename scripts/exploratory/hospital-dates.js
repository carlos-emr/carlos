// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');

let month;
demo.prepare(() => {
  const {sql, patient, marker, cleanups} = demo();
  month = sql.value("SELECT DATE_FORMAT(CURDATE() - INTERVAL 1 MONTH, '%Y-%m')");
  assert.equal(sql.value("SELECT COUNT(*) FROM billingservice WHERE service_code IN ('X729A','X730A')"), '0');
  cleanups.push(() => {
    sql.execute("DELETE FROM billingservice WHERE service_code IN ('X729A','X730A') AND description=?", [marker]);
    const ids = sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=?', [patient]).flat();
    if (!ids.length) return;
    ids.forEach(id => assert.match(id, /^[1-9]\d*$/));
    sql.transaction(ids.flatMap(id => [
      {query: 'DELETE FROM billing_on_transaction WHERE ch1_id=?', parameters: [id]},
      {query: 'DELETE FROM billing_on_ext WHERE billing_no=?', parameters: [id]},
      {query: 'DELETE FROM billing_on_item WHERE ch1_id=?', parameters: [id]},
      {query: 'DELETE FROM billing_on_cheader1 WHERE id=? AND demographic_no=?', parameters: [id, patient]},
    ]));
  });
  sql.execute(`INSERT INTO billingservice(service_code,description,value,billingservice_date,region,anaesthesia)
    VALUES ('X729A',?,'12.34',?,'ON','00'), ('X729A',?,'23.45',?,'ON','00'), ('X730A',?,'5.67',?,'ON','00')`,
  [marker, month+'-01', marker, month+'-07', marker, month+'-07']);
});

async function confirmation(t, days, codes, existingMaster) {
  const {visit, patient} = demo();
  const master = existingMaster || await visit(t, '/demographic/DemographicEdit?demographic_no=' + patient);
  const [page] = await Promise.all([master.waitForEvent('popup'),
    master.locator('a[href*="billingShortcutPg1View"]').first().click()]);
  t.after(() => page.close());
  await page.locator('#trigger').click();
  const calendar = page.locator('.flatpickr-calendar.open');
  await calendar.locator('.flatpickr-prev-month').click();
  for (const day of days) {
    await calendar.getByText(String(day), {exact: true})
      .and(calendar.locator('.flatpickr-day:not(.prevMonthDay):not(.nextMonthDay)')).click();
  }
  await page.locator('form[name=titlesearch] b').first().click();
  const selected = (await page.locator('[name=billDate]').inputValue()).trim().split(/\s+/);
  assert.deepEqual(selected, days.map(day => month + '-' + String(day).padStart(2,'0')));
  for (const [i, code] of codes.entries()) {
    await page.locator('[name=serviceDate'+i+']').fill(code);
    await page.locator('[name=serviceUnit'+i+']').fill(i ? '1' : '2');
  }
  await page.locator('[name=dxCode]').fill('250');
  await page.locator('[name=xml_vdate]').fill(month + '-01');
  await page.keyboard.press('Escape');
  await Promise.all([page.waitForNavigation(), page.locator('[name=submit]').first().click()]);
  return page;
}

function saved(days) {
  const {sql, patient} = demo();
  return sql.rows(`SELECT DAY(h.billing_date),h.total,i.service_code,i.fee FROM billing_on_cheader1 h
    LEFT JOIN billing_on_item i ON i.ch1_id=h.id WHERE h.demographic_no=? AND h.billing_date IN (?,?)
    ORDER BY h.billing_date, i.service_code`, [patient, ...days.map(d => month+'-'+String(d).padStart(2,'0'))]);
}

async function save(page) {
  page.once('dialog', d => d.accept());
  await page.getByRole('button', {name: 'Save', exact: true}).click();
  if (!page.isClosed()) await page.waitForEvent('close', {timeout: 5000}).catch(() => {});
}

for (const days of [[2,8], [9,3]]) {
  test('Fee change, dates in order ' + days, async t => {
    const page = await confirmation(t, days, ['X729A']);
    const text = await page.locator('body').innerText();
    await save(page);
    const [early, late] = [...days].sort((a,b) => a-b);
    assert.deepEqual(saved(days), [[String(early),'24.68','X729A','24.68'], [String(late),'46.90','X729A','46.90']]);
    assert.ok(text.includes('24.68') && text.includes('46.90'), 'Review must disclose both charges before Save');
  });
}

for (const [days, codes] of [[[10,4], ['X730A']], [[11,5], ['X729A','X730A']]]) {
  test('Reject unavailable service across dates, ' + codes.length + ' code(s)', async t => {
    const page = await confirmation(t, days, codes);
    const button = page.getByRole('button', {name: 'Save', exact: true});
    if (await button.isVisible() && await button.isEnabled()) await save(page);
    assert.deepEqual(saved(days), [], 'A date without a price must not silently produce incomplete claims');
    assert.equal(page.isClosed(), false, 'Keep the form available for correction');
  });
}

for (const timezoneId of ['America/Toronto', 'America/Vancouver', 'UTC']) {
  test('Back to Edit keeps both dates when the calendar closes in ' + timezoneId, async t => {
    const {config, context, patient} = demo();
    const local = await context.browser().newContext({timezoneId, storageState: await context.storageState(),
      ignoreHTTPSErrors: config.ignoreHTTPSErrors === true});
    t.after(() => local.close());
    const master = await local.newPage();
    await master.goto(config.baseUrl + '/demographic/DemographicEdit?demographic_no=' + patient);
    const page = await confirmation(t, [14,17], ['X729A'], master);
    page.once('dialog', d => d.accept());
    await Promise.all([page.waitForNavigation(), page.getByRole('button', {name: 'Back to Edit'}).click()]);
    const dates = () => page.locator('[name=billDate]').inputValue().then(s => s.trim().split(/\s+/));
    const before = await dates();
    assert.deepEqual(before, [month+'-14', month+'-17']);
    await page.locator('#trigger').click();
    await page.locator('.flatpickr-calendar.open').waitFor();
    await page.locator('form[name=titlesearch] b').first().click();
    await page.locator('.flatpickr-calendar.open').waitFor({state: 'hidden'});
    assert.deepEqual(await dates(), before);
  });
}
