// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Reconcile only the dedicated local, exported family month. The parent
// CARLOS run has already settled it. Use fresh controls for a clean replay.
'use strict';
const { run, record, assert, step, env } = require('./local');
const { plan, makeFile, details, cents } = require('../remittance');
async function reconcile({ p, sql, base, legacy }, week) {
  assert.equal(Number(env.PAIR_LANES || 1), 1);
  const { bytes, gross, net } = makeFile(week);
  const header = () =>
    sql.rows('SELECT raheader_no,status,totalamount FROM raheader WHERE filename=? AND trim(payable)=?', [
      week.name,
      week.marker,
    ]);
  const upload = env.PAIR_IMPORT === 'yes';
  if (upload) {
    assert.equal(header().length, 0);
    assert.equal(
      sql.value('SELECT count(*) FROM raheader WHERE filename=? OR paymentdate=?', [week.name, week.date]),
      '0'
    );
    assert.ok(week.claims.every((c) => c.status === 'B'));
    await p.goto(base + '/billing/CA/ON/' + (legacy ? 'billingONUpload.jsp' : 'BillingONUpload'));
    await p.locator('[name=file1]').setInputFiles({ name: week.name, mimeType: 'text/plain', buffer: bytes });
    await step(p, p.locator('input[value="Create Report"]'));
  } else {
    await p.goto(base + '/billing/CA/ON/' + (legacy ? 'genRA.jsp' : 'ViewGenRA'));
  }
  if (env.PAIR_DEBUG)
    console.error(week.key, p.url().split('?')[0], header(), (await p.locator('body').innerText()).slice(0, 190));
  assert.equal(header().length, 1);
  const [[ra, status, amount]] = header();
  const actual = details(sql, ra).map(([inv, code, fee, paid, error, claim, service, payer]) => [
    inv,
    code,
    cents(fee),
    cents(paid),
    error,
    claim,
    service,
    payer,
  ]);
  const expected = week.claims.flatMap((c) =>
    c.items.map((a) => [c.id, a.code, a.fee, a.paid, a.error, c.claimNo, c.date.replaceAll('-', ''), c.payer])
  );
  if (env.PAIR_DEBUG) console.error(actual.slice(0, 1), expected.slice(0, 1));
  assert.deepEqual(actual, expected);
  assert.equal(cents(amount), net);
  const row = p.locator('tr').filter({ hasText: week.marker });
  assert.equal(await row.count(), 1);
  if (env.PAIR_SETTLE === 'yes') {
    assert.equal(status, 'N');
    const button = row.locator('a,button', { hasText: /^Settle$/ });
    assert.equal(await button.count(), 1);
    const target = legacy ? '/billing/CA/ON/onGenRAsettle.jsp?rano=' + ra : '/billing/CA/ON/ViewOnGenRAsettle';
    if (legacy) assert.ok((await button.getAttribute('onclick')).includes(target));
    // OSCAR's uploaded page is rendered under /servlet/. On a later GET the
    // relative link resolves to a different directory, so require a fresh upload.
    assert.ok(!legacy || upload);
    let confirmed = false;
    p.once('dialog', async (d) => {
      confirmed = d.type() === 'confirm' && d.message().includes('reconcile');
      if (confirmed) await d.accept();
      else await d.dismiss();
    });
    const [res] = await Promise.all([p.waitForResponse((r) => r.url().includes(target)), button.click()]);
    assert.ok(confirmed);
    assert.equal(res.status(), 200);
  }
  assert.equal(header()[0][1], 'S');
  return { actual, gross, net };
}
async function visit(ctx, week) {
  const { actual, gross, net } = await reconcile(ctx, week);
  const { sql } = ctx;
  const states = new Map(sql.rows("SELECT id,status FROM billing_on_cheader1 WHERE provider_no='727727'"));
  const totals = week.claims.map((c) => states.get(c.id));
  const count = (states) => [
    states.filter((s) => s === 'S').length,
    states.filter((s) => s === 'B').length,
    actual.length,
  ];
  record(
    week.key,
    'remittance',
    count(week.claims.map((c) => c.expected)),
    count(totals),
    'gross ' + gross + ' / synthetic paid ' + net + ' cents'
  );
}
if (require.main === module) run({ plan, visit });
module.exports = { reconcile };
