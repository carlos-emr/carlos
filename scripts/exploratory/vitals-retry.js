// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');
const {openChart} = require('../echart-navbar-modules-playwright-checks');
const h = require('../lib/playwright-harness');

let chart;
demo.prepare(async () => {
  const {patient, context, config, sql, cleanups, recorder} = demo();
  cleanups.push(() => {
    sql.transaction([
      {query: 'DELETE x FROM measurementsExt x JOIN measurements m ON m.id=x.measurement_id WHERE m.demographicNo=?',
        parameters: [patient]},
      {query: 'DELETE FROM measurements WHERE demographicNo=?', parameters: [patient]},
    ]);
  });
  const master = await context.newPage();
  await h.gotoApp(master, config.baseUrl, '/demographic/DemographicEdit?demographic_no=' + patient, 'load');
  chart = await openChart(context, master, recorder, 30000);
  await chart.locator('textarea[id^=caseNote_note]:visible').first().waitFor();
});

async function vitals(t, value, tag) {
  await chart.locator('#menuTitle3 a').hover();
  const [popup] = await Promise.all([chart.waitForEvent('popup'),
    chart.locator('#menu3 a.menuItemleft').filter({hasText: 'Vitals'}).first().click()]);
  t.after(() => popup.close());
  await popup.locator('#row-HR').waitFor();
  assert.equal(new URL(popup.url()).searchParams.get('demographicNo'), demo().patient);
  await popup.locator('#row-HR [name^=inputValue]').fill(value);
  await popup.locator('#row-HR [name^=comments]').fill(tag);
  return popup;
}

const submit = page => page.getByRole('button', {name: 'Submit', exact: true}).click();
const editor = () => chart.locator('textarea[id^=caseNote_note]:visible').first();

test('Vitals validation displays human-readable messages without HTML list tags', async t => {
  const page = await vitals(t, 'invalid', 'validation');
  await page.locator('#row-BP [name^=inputValue]').fill('121/81');
  await submit(page);
  const errors = page.locator('#errors_list li');
  await errors.first().waitFor();
  const text = await errors.allInnerTexts();
  assert.equal(await page.locator('#row-BP [name^=inputValue]').inputValue(), '121/81');
  assert.doesNotMatch(text.join(' '), /<\/?li>/i);
});

for (const [value, lost, recovery] of [['79',1,'automatic'], ['80',2,'chart'], ['81',2,'popup'], ['82',2,'close popup']]) {
  test('Lost Vitals acknowledgment, recover via ' + recovery, async t => {
    const {sql, patient, context} = demo();
    const tag = 'QA7277R' + value;
    const page = await vitals(t, value, tag);
    let requests = 0;
    const pattern = '**/encounter/Measurements?ajax=true';
    const dropped = [];
    // Complete the actual save, then withhold only its reply from the browser.
    await context.route(pattern, async route => {
      if (++requests > lost) return route.continue();
      const response = await route.fetch();
      dropped.push(response.status());
      await route.abort('failed');
    });
    t.after(() => context.unroute(pattern));
    const retry = chart.getByRole('button', {name: 'Retry', exact: true});
    const closed = page.waitForEvent('close').then(() => true, () => false);
    await submit(page);
    if (lost === 2) {
      await retry.waitFor();
      await page.locator('#errors_list li').first().waitFor();
      assert.equal(await editor().isEditable(), false);
      if (recovery === 'close popup') await page.close();
      if (recovery === 'popup') await submit(page);
      else await retry.click();
    }
    if (recovery !== 'chart') assert.ok(await closed);
    await chart.waitForFunction(tag => Array.from(document.querySelectorAll('textarea[id^=caseNote_note]'))
      .some(e => e.value.includes(tag) && !e.readOnly && !e.disabled), tag);
    assert.equal(requests, lost + 1);
    assert.deepEqual(dropped, Array(lost).fill(200));
    assert.equal((await editor().inputValue()).split(tag).length, 2);
    assert.deepEqual(sql.rows("SELECT dataField FROM measurements WHERE demographicNo=? AND type='HR' AND comments=?",
      [patient, tag]), [[value]]);
    const draft = sql.value('SELECT note FROM casemgmt_tmpsave WHERE demographic_no=?', [patient]);
    assert.equal(draft.split(tag).length, 2);
  });
}
