// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Read-only claim-number lookup after settlement. Search using the same form
// across patients. Compare freshly rendered feedback with synthetic HR5 entries.
'use strict';
const { run, step, record, env } = require('./local');
const { plan: invoices } = require('./invoice-follow');
const { cents } = require('./remittance');
function plan(args) {
  const descriptions = new Map(
    args.sql.rows("SELECT code,description FROM billing_on_errorCode WHERE code in ('AD','A2','55','I2')")
  );
  return invoices(args).map((j) => ({ ...j, descriptions, key: j.key.replace('follow', 'lookup') }));
}
async function visit({ base, p }, j) {
  if (p.url() === 'about:blank') await p.goto(base + '/billing/CA/ON/BillingONCorrection');
  await p.locator('#billing_no').fill(j.claim ? '' : j.id);
  await p.locator('[name=claim_no]').fill(j.claim);
  await step(p, p.locator('form[name=form1] input[value=Search]'));
  const snapshot = await p.evaluate(() => {
    const find = (s) => document.querySelector(s);
    const form = find('form[action$="/UpdateBillingONCorrection"]');
    const val = (k) => form?.elements.namedItem(k)?.value;
    const errors = [...document.querySelectorAll('table tr th:first-child > b:only-child')]
      .filter((b) => b.closest('tr').cells.length === 2)
      .map((b) => [b.innerText, b.closest('tr').cells[1].innerText.trim()]);
    const items = [...(form?.querySelectorAll('input[name^=servicecode]') || [])]
      .filter((e) => e.value)
      .map((e) => {
        const n = e.name.slice('servicecode'.length);
        return [e.value, val('billingunit' + n), val('billingamount' + n)];
      });
    return {
      id: val('xml_billing_no'),
      claim: find('[name=claim_no]')?.value,
      version: Boolean(val('correctionVersion')),
      date: val('xml_appointment_date'),
      status: val('status'),
      payer: val('payProgram'),
      provider: val('provider_no'),
      dx: val('xml_diagnostic_detail'),
      total: find('#billTotal')?.value,
      errors,
      items,
      balance: find('#balance')?.innerText,
      third: find('#thirdParty')?.getClientRects().length > 0,
    };
  });
  if (env.SCALE_DEBUG) console.error(j.key, j.mode, j.errors, snapshot);
  const failures = [];
  for (const [k, v] of Object.entries({
    id: j.id,
    claim: j.claim,
    version: true,
    date: j.day,
    status: j.state,
    payer: j.payer === 'ODP' ? 'HCP' : j.payer,
    provider: '727727',
    dx: j.dx,
    third: j.state === 'P',
  }))
    if (snapshot[k] !== v) failures.push(k);
  if (cents(snapshot.total) !== cents(j.total)) failures.push('total');
  if (j.state === 'P' && cents(snapshot.balance?.replaceAll('$', '')) !== cents(j.total)) failures.push('balance');
  const got = snapshot.errors
    .map(([code]) => code)
    .sort()
    .join('+');
  if (
    got !== j.errors.slice().sort().join('+') ||
    snapshot.errors.some(([code, desc]) => desc !== (j.descriptions.get(code) || 'Unknown').trim())
  )
    failures.push('advice ' + (got || 'missing'));
  if (
    snapshot.items.length !== j.codes.length ||
    snapshot.items.some(
      ([code, units, fee], i) => code !== j.codes[i] || units !== '1' || cents(fee) !== cents(j.fees[i])
    )
  )
    failures.push('service rows');
  record(
    j.key,
    j.state,
    'correction form and explanations',
    'match',
    failures.join(' / ') || 'match',
    j.mode +
      ' / ' +
      (j.claim ? 'claim number' : 'invoice number') +
      ' / ' +
      (j.errors.map((code) => code + (j.descriptions.has(code) ? '' : ' (unknown)')).join('+') || 'no messages')
  );
}
if (require.main === module)
  run({ plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 2;
  });
