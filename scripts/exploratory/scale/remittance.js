// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Four remittance advices for the exported family practice month on #7278.
// Local upload, reconciliation and readback. No payer connection.
'use strict';
const { assert, run, step, record, env, pad } = require('./local');
const { jobs } = require('../family-month');
const cents = (n) => Math.round(Number(n) * 100);
const money = (n) => (n / 100).toFixed(2);
const digits = (n, width) => String(n).padStart(width, '0');
const field = (text, n) => {
  assert.ok(text.length <= n);
  return text.padEnd(n);
};
// On a one-line account, the secondary-denial rule leaves the line
// untouched. The first-line denial rule still rejects it.
const states = [
  'full',
  'reject',
  'adjust',
  'overpaid',
  'secondary-reject',
  'partial',
  'zero-guidance',
  'first-reject',
  'full',
  'full',
  'full',
];
const feesSQL = `SELECT h.id,h.appointment_no,h.demographic_no,h.hin,h.pay_program,h.status,h.billing_date,h.total,i.service_code,i.fee,i.ser_num,i.dx,h.header_id
 FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id=h.id
 WHERE h.provider_no='727727' ORDER BY h.appointment_no,i.id`;
function plan({ sql }) {
  assert.equal(
    sql.value(
      "SELECT COUNT(*) FROM provider WHERE provider_no='727727' AND ohip_no='960728' AND last_name='FAKE-FAMILY'"
    ),
    '1'
  );
  const rows = sql.rows(feesSQL);
  assert.equal(rows.length, 492, 'Requires complete family month after file generation');
  const byVisit = Map.groupBy(rows, (r) => Number(r[1]));
  const weeks = Array.from({ length: 4 }, (_, n) => ({
    key: 'ra-week-' + (n + 1),
    name: 'P72770' + pad(n + 1) + '.001',
    marker: 'FAKE-7277-RA-WEEK-' + (n + 1),
    date: '202612' + pad(n + 2),
    claims: [],
  }));
  let multi = 0;
  for (const [i, j] of jobs.entries()) {
    const group = byVisit.get(j.appt);
    assert.equal(group.length, j.codes.length);
    const [id, , patient, hin, payer, status, date, total] = group[0];
    assert.equal(patient, String(j.patient));
    assert.equal(date, j.day);
    assert.equal(hin, '9000' + patient);
    assert.equal(payer, j.payer === 'ODP' ? 'HCP' : j.payer);
    assert.ok(group.every((r) => r[0] === id));
    if (payer === 'PAT') {
      assert.equal(status, 'P');
      continue;
    }
    assert.ok(['B', 'S'].includes(status) && Number(group[0][12]) > 0);
    const week = weeks[Math.floor(i / 100)];
    const mode =
      group.length > 1
        ? ['first-reject', 'secondary-reject', 'full', 'adjust', 'partial', 'overpaid'][multi++ % 6]
        : states[i % states.length];
    const claimNo = 'QA' + digits(j.appt, 9);
    const items = group.map((r, n) => {
      const code = r[8],
        fee = cents(r[9]);
      assert.equal(code, j.codes[n]);
      assert.equal(r[10], '1');
      assert.equal(r[11], j.dx);
      const denied =
        mode === 'reject' || (n === 0 && mode === 'first-reject') || (n === 1 && mode === 'secondary-reject');
      const error = denied
        ? 'AD'
        : mode === 'adjust'
          ? 'A2'
          : mode === 'partial'
            ? '55'
            : mode === 'zero-guidance'
              ? 'I2'
              : '';
      const paid =
        denied || mode === 'zero-guidance'
          ? 0
          : mode === 'adjust'
            ? fee - 1
            : mode === 'partial'
              ? Math.floor(fee / 2)
              : mode === 'overpaid'
                ? fee + 100
                : fee;
      return { code, fee, error, paid };
    });
    assert.equal(
      items.reduce((sum, a) => sum + a.fee, 0),
      cents(total)
    );
    const expected = items.some((a) => ['AD', 'A2'].includes(a.error)) ? 'B' : 'S';
    week.claims.push({ id, patient, hin, payer, status, date, claimNo, items, expected, mode, appt: j.appt });
  }
  assert.equal(weeks.flatMap((w) => w.claims).length, 376);
  return weeks;
}
function makeFile(week) {
  const lines = week.claims.flatMap((c) => c.items);
  const net = lines.reduce((s, l) => s + l.paid, 0),
    gross = lines.reduce((s, l) => s + l.fee, 0);
  const ohip = week.ohip || '960728';
  assert.match(ohip, /^\d{6}$/);
  const records = ['HR1V0300000' + ohip + '00  ' + week.date + field(week.marker, 30) + digits(net, 9) + ' '];
  for (const claim of week.claims) {
    records.push(
      'HR4' +
        claim.claimNo +
        '1' +
        ohip +
        '00' +
        digits(claim.id, 8) +
        field('FAKE-FP' + claim.patient, 14) +
        field('DEMO', 5) +
        'ON' +
        field(claim.hin, 12) +
        'ZZ' +
        claim.payer
    );
    for (const { code, paid, fee, error } of claim.items) {
      records.push(
        'HR5' +
          claim.claimNo +
          '1' +
          claim.date.replaceAll('-', '') +
          '01' +
          code +
          ' ' +
          digits(fee, 6) +
          digits(paid, 6) +
          ' ' +
          field(error, 2)
      );
    }
  }
  records.push('HR6' + '000000000 '.repeat(4), 'HR8' + field(week.marker + ' SYNTHETIC WEEKLY PAYMENT', 70));
  return { bytes: Buffer.from(records.map((r) => field(r, 79)).join('\r\n') + '\r\n', 'ascii'), gross, net };
}
function details(sql, ra) {
  assert.match(ra, /^\d+$/);
  return sql.rows(
    'SELECT billing_no,service_code,amountclaim,amountpay,error_code,claim_no,service_date,billtype FROM radetail WHERE raheader_no=? ORDER BY radetail_no',
    [ra]
  );
}
async function visit({ sql, p, base }, week) {
  assert.equal(env.SCALE_LANES, '1');
  const { bytes, gross, net } = makeFile(week);
  const header = () =>
    sql.rows(
      'SELECT raheader_no,status,totalamount,records,claims FROM raheader WHERE filename=? AND trim(payable)=?',
      [week.name, week.marker]
    );
  const key = week.key;
  if (env.SCALE_IMPORT === 'yes') {
    assert.equal(
      sql.value('SELECT count(*) FROM raheader WHERE filename=? OR paymentdate=?', [week.name, week.date]),
      '0'
    );
    assert.ok(week.claims.every((c) => c.status === 'B'));
    await p.goto(base + '/billing/CA/ON/BillingONUpload');
    await p.locator('input[name=file1]').setInputFiles({ name: week.name, mimeType: 'text/plain', buffer: bytes });
    await step(p, p.locator('input[type=submit][value="Create Report"]'));
  }
  if (env.SCALE_DEBUG) console.error(key, header(), (await p.locator('body').innerText()).slice(-220));
  assert.equal(header().length, 1);
  const [[ra, status, total, count, claims]] = header();
  const actual = details(sql, ra);
  const expected = week.claims.flatMap((c) =>
    c.items.map((a) => [
      c.id,
      a.code,
      money(a.fee),
      money(a.paid),
      a.error,
      c.claimNo,
      c.date.replaceAll('-', ''),
      c.payer,
    ])
  );
  if (env.SCALE_DEBUG) console.error('details', actual.slice(0, 2), expected.slice(0, 2));
  const diffs =
    expected.filter((r, i) => JSON.stringify(r) !== JSON.stringify(actual[i])).length +
    Math.abs(expected.length - actual.length);
  record(
    key + '-upload',
    key,
    'incorrect remittance rows',
    0,
    diffs,
    week.claims.length + ' invoices / ' + actual.length + ' services / ' + money(net) + ' paid'
  );
  assert.equal(diffs, 0);
  assert.equal(cents(total), net);
  // Header records count HR4 accounts. Claims count HR5 service rows.
  assert.equal(Number(count), week.claims.length);
  assert.equal(Number(claims), expected.length);
  await p.goto(base + '/billing/CA/ON/ViewGenRA');
  const row = p.locator('tbody tr').filter({ hasText: week.marker });
  const [summary] = await Promise.all([
    p.waitForEvent('popup'),
    row.locator('a,button', { hasText: /^Summary$/ }).click(),
  ]);
  try {
    await summary.locator('select[name=proNo]').selectOption('960728');
    await step(summary, summary.locator('input[type=submit][value=Generate]'));
    await summary.locator('#ra_table_wrapper').waitFor();
    const cells = await summary
      .locator('#ra_table tbody tr')
      .evaluateAll((es) => es.map((e) => [...e.cells].map((c) => c.innerText.trim())));
    if (env.SCALE_DEBUG) console.error('summary', cells.length, cells.slice(0, 2));
    const mismatches = week.claims.flatMap((c) =>
      c.items.filter(
        (a) =>
          !cells.some(
            (r) =>
              r[0] === c.id &&
              r[1] === c.claimNo &&
              r[2].includes('FAKE-FP' + c.patient) &&
              r[4] === c.hin &&
              r[6] === a.code &&
              cents(r[7]) === a.fee &&
              cents(r[8]) === a.paid &&
              r[12] === (a.error || '**')
          )
      )
    );
    const amounts = await summary.locator('#amountSubmit,#amountPay').allInnerTexts();
    record(
      key + '-summary',
      key,
      'wrong or absent lines / invoiced / paid',
      '0 / ' + gross + ' / ' + net,
      [mismatches.length + Math.abs(expected.length - cells.length), ...amounts.map(cents)].join(' / '),
      'totals in cents'
    );
    if (env.SCALE_SETTLE === 'yes') {
      assert.equal(mismatches.length, 0);
      assert.equal(expected.length, cells.length);
      assert.deepEqual(amounts.map(cents), [gross, net]);
    }
  } finally {
    await summary.close();
  }
  if (env.SCALE_SETTLE === 'yes') {
    assert.equal(status, 'N');
    assert.equal(
      sql.value(
        "SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no='727727' AND appointment_no BETWEEN ? AND ? AND status='B'",
        [week.claims[0].appt, week.claims.at(-1).appt]
      ),
      String(week.claims.length)
    );
    const dialogs = [];
    p.once('dialog', async (d) => {
      dialogs.push(d.type());
      if (d.type() === 'confirm' && d.message().includes('reconcile')) await d.accept();
      else await d.dismiss();
    });
    const [response] = await Promise.all([
      p.waitForResponse((r) => r.request().method() === 'POST' && r.url().includes('/ViewOnGenRAsettle')),
      row.locator('a,button', { hasText: /^Settle$/ }).click(),
    ]);
    assert.equal(response.status(), 200);
    await row.locator('a,button', { hasText: /^S35$/ }).waitFor();
    assert.deepEqual(dialogs, ['confirm']);
    assert.equal(header()[0][1], 'S');
    const final = new Map(sql.rows("SELECT id,status FROM billing_on_cheader1 WHERE provider_no='727727'"));
    const wrong = week.claims.filter((c) => final.get(c.id) !== c.expected);
    record(
      key + '-settle',
      key,
      'wrong final invoice statuses',
      0,
      wrong.length,
      week.claims.filter((c) => final.get(c.id) === 'S').length +
        ' settled / ' +
        week.claims.filter((c) => final.get(c.id) === 'B').length +
        ' held'
    );
  }
}
if (require.main === module)
  run({ plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 2;
  });
module.exports = { plan, makeFile, feesSQL, cents, details };
