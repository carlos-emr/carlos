// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');
const h = require('../lib/playwright-harness');
const {stageCustomDrugSettled, clearOwnedPrescriptionRows} = require('../rx-stash-patient-isolation-playwright-checks');
const {enterInstructions} = require('../rx-prescription-lifecycle-playwright-checks');

let page, card;
demo.prepare(async () => {
  const {patient, marker, config, context, recorder, cleanups, sql} = demo();
  cleanups.push(() => clearOwnedPrescriptionRows(sql, patient, marker));
  page = await context.newPage();
  h.wireStrictPage(page, 'monitoring', recorder);
  await h.gotoApp(page, config.baseUrl, '/rx/choosePatient?providerNo=999998&demographicNo=' + patient, 'load');
  card = await stageCustomDrugSettled(page, marker + '-review');
});

// Reuse a single draft. Switch courses between variants to catch stale quantities.
const fiveDays = 'Take 2 tablets daily for 5 days.';
const sevenDays = 'Take 1 tablet twice daily for 7 days.';
const suffixes = [
  'Monitor pulse twice daily.',
  'Monitor pulse every 6 hours.',
  'Check blood pressure in 2 weeks.',
  'Repeat blood work in 7 days.',
  'Follow up in 10 days.',
  'Check glucose once a day.',
  'Monitor glucose QID.',
  'Check BP BID and record results.',
  'BP should be checked twice daily.',
  'Check temperature every 4 hours.',
  'Check weight daily for 2 weeks.',
  'Check INR in 3 days.',
  'Test blood sugar before meals and at bedtime.',
  'Record weight twice daily.',
  'Return in 3 weeks.',
  'Store at 15 to 30 degrees.',
];
const prefixes = ['Check glucose QID.', 'Monitor pulse twice daily.',
  'Test blood sugar before meals and at bedtime.', 'Check blood pressure every 6 hours.'];

function check(instructions, amount, frequency, duration) {
  test(instructions, async () => {
    const r = await enterInstructions(page, card, instructions);
    assert.deepEqual([r.calQuantity, r.frequency, r.duration, r.durationUnit], [amount, frequency, duration, 'D']);
    await page.waitForFunction(({card, amount}) => document.getElementById('quantity_' + card).value === amount,
      {card, amount}, {timeout: 5000});
    assert.equal(await page.locator('#instructions_' + card).inputValue(), instructions);
  });
}
for (const [i, suffix] of suffixes.entries()) {
  if (i % 2) check(sevenDays + ' ' + suffix, '14', 'BID', '7');
  else check(fiveDays + ' ' + suffix, '10', 'OD', '5');
}
for (const [i, prefix] of prefixes.entries()) {
  if (i % 2) check(prefix + ' ' + sevenDays, '14', 'BID', '7');
  else check(prefix + ' ' + fiveDays, '10', 'OD', '5');
}
