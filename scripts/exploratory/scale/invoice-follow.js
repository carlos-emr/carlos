// SPDX-License-Identifier: GPL-2.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Per-patient follow-up after the weekly remittance(s).
'use strict';
const { assert, run, record, env } = require('./local');
const { jobs } = require('../family-month');
const { plan: weeks, feesSQL, cents } = require('./remittance');
function plan({ sql }) {
  assert.equal(
    sql.value("SELECT count(*) FROM raheader WHERE trim(payable) LIKE 'FAKE-7277-RA-WEEK-%' AND status='S'"),
    '4'
  );
  const claims = new Map(
    weeks({ sql })
      .flatMap((w) => w.claims)
      .map((c) => [c.appt, c])
  );
  const groups = Map.groupBy(sql.rows(feesSQL), (r) => Number(r[1]));
  const all = jobs.map((j, i) => {
    const group = groups.get(j.appt),
      c = claims.get(j.appt);
    return {
      ...j,
      key: 'follow-' + (i + 1),
      id: group[0][0],
      total: group[0][7],
      fees: group.map((r) => r[9]),
      claim: c?.claimNo || '',
      errors: c?.items.map((i) => i.error).filter(Boolean) || [],
      state: c?.expected || 'P',
      mode: c?.mode || 'private',
    };
  });
  return all.map((j) => ({ ...j, family: all.filter((k) => k.patient === j.patient) }));
}
async function visit({ base, p }, j) {
  const errs = [];
  const test = (label, a, b) => {
    if (String(a) !== String(b)) errs.push(label + ' ' + a + ' vs ' + b);
  };
  await p.goto(base + '/billing/CA/ON/ViewBillingONHistory?demographic_no=' + j.patient, {
    waitUntil: 'domcontentloaded',
  });
  const links = p.locator('a[onclick*="ViewBillingONDisplay?billing_no="]');
  const history = await links.evaluateAll((es) =>
    es.map((e) => [...e.closest('tr').cells].map((c) => c.innerText.trim()))
  );
  if (env.SCALE_DEBUG) console.error(j.key, j.state, history);
  test('history count', history.length, j.family.length);
  for (const invoice of j.family) {
    const row = history.find((r) => r[0].split(' ')[0] === invoice.id);
    if (!row) {
      errs.push('missing invoice');
      continue;
    }
    test('provider', row[1], 'FAKE-FAMILY, Demo');
    test('billing day', row[2], invoice.day);
    test('status label', row[3], { S: 'Settled', B: 'Submitted OHIP', P: 'PAT' }[invoice.state]);
    test(
      'services',
      row[4].replace(/ /g, '').split(',').filter(Boolean).sort(),
      invoice.codes.map((code) => code + 'x1').sort()
    );
    test('diagnosis', row[5], invoice.dx);
    test('private balance', row[6], invoice.state === 'P' ? invoice.total : '');
    test('total', row[7], invoice.total);
    test('unbill', row[8], invoice.state === 'P' ? 'Unbill' : '');
  }
  const link = links.filter({ hasText: new RegExp('^\\s*' + j.id + '\\s*$') });
  const [win] = await Promise.all([p.waitForEvent('popup'), link.click()]);
  try {
    await win.locator('[name=xml_vdate]').waitFor({ state: 'attached' });
    const fields = await win
      .locator('input[name],select[name]')
      .evaluateAll((es) =>
        Object.fromEntries(es.map((e) => [e.name, e.type === 'checkbox' ? e.checked : e.value]))
      );
    if (env.SCALE_DEBUG)
      console.error(
        Object.entries(fields).filter(([k]) =>
          /status|date|bill|demo|provider|service|amount|dx|total|pay_program|diagnos/i.test(k)
        )
      );
    test('invoice number', fields.billing_no, j.id);
    test('internal invoice', fields.xml_billing_no, j.id);
    test('patient', fields.demo_name === 'FAKE-FP' + j.patient + ', Demo', true);
    test('HIN', fields.xml_hin === '9000' + j.patient + 'ZZ', true);
    test('bill date', fields.xml_appointment_date, j.day);
    test('provider', fields.provider_no, '727727');
    test('status', fields.status, j.state);
    test('payer', fields.payProgram, j.payer === 'ODP' ? 'HCP' : j.payer);
    test('diagnostic', fields.xml_diagnostic_code, j.dx);
    test(
      'length',
      Object.keys(fields).filter((k) => /^servicecode[0-9]+$/.test(k) && fields[k]).length,
      j.codes.length
    );
    for (const [i, code] of j.codes.entries()) {
      test('code', fields['servicecode' + i], code);
      test('units', fields['billingunit' + i], '1');
      test('fee', cents(fields['billingamount' + i]), cents(j.fees[i]));
      test('line flag', fields['itemStatus' + i], false);
    }
    record(j.key, j.state, 'account and item details', 'match', errs.join(' / ') || 'match', j.mode);
  } finally {
    await win.close();
  }
}
if (require.main === module)
  run({ plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 2;
  });
module.exports = { plan };
