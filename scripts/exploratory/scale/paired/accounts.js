// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Deliberately use the lookup form, then read the correction form. No saves.
'use strict';
const { assert, step, run, record, env } = require('./local');
const { plan: invoices } = require('../invoice-follow');
function plan(ctx) {
  const dict = new Map(
    ctx.sql.rows("SELECT code,description FROM billing_on_errorCode WHERE code IN ('AD','A2','55','I2')")
  );
  const states = new Map(
    ctx.sql.rows("SELECT h.id,h.status FROM billing_on_cheader1 h WHERE h.provider_no='727727'")
  );
  // Validate item status separately because headers and lines are independent.
  const items = new Map(
    ctx.sql.rows(
      "SELECT h.id,group_concat(i.status order by i.id) FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id=h.id WHERE h.provider_no='727727' GROUP BY h.id"
    )
  );
  const list = invoices(ctx).map((j, i) => ({
    ...j,
    key: 'invoice-' + (i + 1),
    dict,
    header: states.get(j.id),
    lines: items.get(j.id),
  }));
  return [{ ...list[1], key: 'search-claim-only' }, ...list];
}
async function visit({ base, p, legacy }, job) {
  const byClaim = job.key === 'search-claim-only';
  if (p.url() === 'about:blank')
    await p.goto(
      base + '/billing/CA/ON/' + (legacy ? 'billingONCorrection.jsp?billing_no=' : 'BillingONCorrection')
    );
  const lookup = p.locator('form[name=form1]');
  const invoice = lookup.locator('#billing_no');
  const claim = lookup.locator('[name=claim_no]');
  await invoice.fill(byClaim ? '' : job.id);
  await claim.fill(byClaim ? job.claim : '');
  const search = lookup.locator('input[value=Search]');
  if (byClaim && (await invoice.evaluate((e) => e.validity.valueMissing))) {
    await search.click();
    assert.ok(await invoice.evaluate((e) => e.matches(':invalid')));
    record(job.key, 'search', 'loaded', 'blocked by required invoice field');
    return;
  }
  await step(p, search);
  const info = await readCorrection(p);
  if (env.PAIR_DEBUG) console.error(job.key, info);
  if (byClaim) {
    record(
      job.key,
      'search',
      'loaded',
      info.id === job.id && info.claim === job.claim ? 'loaded' : 'wrong or missing account'
    );
    return;
  }
  assert.equal(info.id, job.id);
  assert.equal(info.date, job.day);
  const descriptions = job.errors.map((code) => [code, (job.dict.get(code) || 'Unknown').trim()]);
  const expected = [
    job.state,
    job.state,
    job.codes.map(() => (job.state === 'P' ? 'P' : 'O')).join(','),
    job.codes.map((c) => [c, false]),
    descriptions,
    true,
  ];
  record(
    job.key,
    'correction',
    expected,
    [job.header, info.status, job.lines, info.items, info.shown, info.claim === job.claim],
    job.payer
  );
}
function readCorrection(p) {
  return p.evaluate(() => {
    const fields = document.querySelector('[name=xml_billing_no]')?.form;
    const value = (k) => fields?.elements.namedItem(k)?.value;
    const shown = [...document.querySelectorAll('table tr th:first-child > b:only-child')]
      .filter((b) => b.closest('tr').cells.length === 2)
      .map((b) => [b.innerText.trim(), b.closest('tr').cells[1].innerText.trim()]);
    const items = [...(fields?.querySelectorAll('input[name^=servicecode]') || [])]
      .filter((e) => e.value.trim())
      .map((e) => [
        e.value.trim(),
        fields.elements.namedItem('itemStatus' + e.name.slice('servicecode'.length))?.checked,
      ]);
    return {
      id: value('xml_billing_no'),
      claim: document.querySelector('[name=claim_no]')?.value,
      date: value('xml_appointment_date'),
      status: value('status'),
      shown,
      items,
    };
  });
}
if (require.main === module) run({ plan, visit });
module.exports = { readCorrection };
