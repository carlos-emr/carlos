// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Read-only reconciliation. Currency arithmetic is in cents.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { jobs, provider } = require('./family-month');
const { sql, app } = require('./billing-pairs');
const cents = (s) => Math.round(Number(s) * 100);
const money = (n) => (n / 100).toFixed(2);
const sum = (values) => values.reduce((a, b) => a + b, 0);
const read = (file) =>
  fs
    .readFileSync(file, 'utf8')
    .trim()
    .split('\n')
    .filter(Boolean)
    .map((s) => JSON.parse(s));
function audit(files) {
  const receipts = files.flatMap(read);
  const codes = [...new Set(jobs.flatMap((j) => j.codes))];
  const rates = sql(`SELECT service_code,value,billingservice_date,termination_date FROM billingservice
    WHERE region='ON' AND service_code IN (${codes.map(() => '?').join(',')})
    ORDER BY billingservice_date DESC`, codes);
  const rows = sql(`SELECT a.appointment_no,a.demographic_no,a.appointment_date,a.start_time,a.end_time,a.status,
    h.id,h.demographic_no,h.provider_no,h.provider_ohip_no,h.billing_date,h.billing_time,h.total,h.status,
    h.pay_program,h.ref_num,h.location,i.service_code,i.ser_num,i.service_date,i.fee,i.dx,i.status,d.sex,d.year_of_birth,
    h.hin=d.hin,h.ver=d.ver,h.dob=CONCAT(d.year_of_birth,d.month_of_birth,d.date_of_birth),h.sex,
    h.apptProvider_no,h.creator,h.visittype,h.facilty_num,h.paid
    FROM appointment a JOIN demographic d ON d.demographic_no=a.demographic_no
    LEFT JOIN billing_on_cheader1 h ON h.appointment_no=a.appointment_no
    LEFT JOIN billing_on_item i ON i.ch1_id=h.id
    WHERE a.provider_no=? AND a.notes='QA7277' ORDER BY a.appointment_no,i.id`, [provider]);
  const unlinked =
    sql(`SELECT id FROM billing_on_cheader1 WHERE (provider_no=? OR demographic_no BETWEEN 731000 AND 731399)
    AND (appointment_no IS NULL OR appointment_no NOT BETWEEN 732000 AND 732399)`, [provider]);
  assert.deepEqual(unlinked, [], 'Unlinked claims for the dedicated provider or patients');
  for (const j of jobs) {
    const r = rows.filter((a) => Number(a[0]) === j.appt),
      a = r[0];
    const visits = receipts.filter((x) => x.appt === j.appt);
    const review = visits.filter((x) => x.http === 200);
    const problems = [];
    const check = (ok, reason) => {
      if (!ok) problems.push(reason);
    };
    const cost = j.codes.map((code) => {
      const rate = rates.find(([key, , start, end]) => key === code && start <= j.day && end >= j.day);
      assert.ok(rate, 'No price ' + code + ' ' + j.day);
      return cents(rate[1]);
    });
    const expected = sum(cost);
    check(review.length === 1, 'save responses');
    check(a && a[6] !== 'NULL' && new Set(r.map((t) => t[6])).size === 1, 'header count');
    check(
      a && a[1] === String(j.patient) && a[2] === j.day && a[3] === j.start + ':00' && a[4] === j.end + ':00',
      'appointment'
    );
    check(a && a[5] === 'B', 'booking status');
    check(a && a[7] === a[1] && a[8] === provider && a[9] === '960728', 'patient/provider');
    check(a && a[10] === j.day && a[11] === a[3], 'claim time');
    check(a && a[23] === j.sex && Number(a[24]) === 2026 - j.years, 'chart');
    check(
      a && a.slice(25, 28).every((v) => v === '1') && a[28] === (j.sex === 'M' ? '1' : '2'),
      'identity on invoice'
    );
    check(
      a && a[29] === provider && a[30] === '999998' && a[31] === '00' && a[32] === '3866' && cents(a[33]) === 0,
      'provider, creator, visit, facility or payment'
    );
    check(a && a[13] === j.payer[0] && a[14] === (j.payer === 'ODP' ? 'HCP' : j.payer), 'payer/status');
    check(
      a && a[15] === (j.label === 'consultation' ? '234567' : '') && a[16].trim() === 'OFF',
      'referral/location'
    );
    check(
      r.length === j.codes.length &&
        j.codes.every((code, k) =>
          r.some(
            (t) =>
              t[17] === code &&
              t[18] === '1' &&
              t[19] === j.day &&
              cents(t[20]) === cost[k] &&
              t[21] === j.dx &&
              t[22] === (j.payer === 'PAT' ? 'P' : 'O')
          )
        ),
      'items'
    );
    check(a && cents(a[12]) === expected && sum(r.map((t) => cents(t[20]))) === expected, 'amount');
    check(cents(review[0]?.total) === expected, 'review');
    if (problems.length) process.exitCode = 1;
    console.log(
      JSON.stringify({
        app,
        appt: j.appt,
        expected,
        review: review[0]?.total,
        stored: a?.[12],
        fees: r.map((t) => [t[17], t[20]]),
        problems,
      })
    );
  }
}
function join(files) {
  const [left, right] = files.map(read);
  for (const list of [left, right]) assert.equal(list.length, 400);
  assert.ok(left[0].app === 'CARLOS' && right[0].app === 'OSCAR19');
  const csv = (values) =>
    console.log(values.map((v) => '"' + String(v ?? '').replaceAll('"', '""') + '"').join(','));
  const stats = {};
  const values = (a) => [
    money(a.expected),
    a.review,
    a.stored,
    a.fees.map((f) => f.join(' ')).join(' + '),
    a.problems.join(' / ') || 'OK',
  ];
  if (!process.env.MONTH_DAILY)
    csv([
      'Encounter',
      'Synthetic chart',
      'Day',
      'Start',
      'End',
      'Minutes',
      'Age',
      'Sex',
      'Return visit',
      'Scenario',
      'Payer',
      'Dx',
      'Services',
      ...['CARLOS', 'OSCAR 19'].flatMap((a) =>
        ['catalogue', 'review', 'saved', 'lines', 'checks'].map((k) => a + ' ' + k)
      ),
      'OSCAR minus CARLOS',
    ]);
  for (const [idx, j] of jobs.entries()) {
    const l = left[idx],
      r = right[idx];
    assert.equal(l.appt, j.appt);
    assert.equal(r.appt, j.appt);
    assert.ok(!l.problems.length && !r.problems.length, 'Unreconciled visit ' + j.appt);
    const diff = cents(r.stored) - cents(l.stored);
    const payer = j.payer === 'ODP' ? 'HCP' : j.payer;
    if (!process.env.MONTH_DAILY)
      csv([
        j.appt,
        j.patient,
        j.day,
        j.start,
        j.end,
        j.length,
        j.years,
        j.sex,
        j.returning,
        j.label,
        payer,
        j.dx,
        j.codes.join(' + '),
        ...values(l),
        ...values(r),
        money(diff),
      ]);
    const day = (stats[j.day] ??= { n: 0, min: 0, lines: 0, HCP: 0, WCB: 0, PAT: 0, c: 0, o: 0, issues: 0 });
    day.n++;
    day.min += j.length;
    day.lines += j.codes.length;
    day[payer]++;
    day.c += cents(l.stored);
    day.o += cents(r.stored);
    day.issues += Number(!!(l.problems.length || r.problems.length));
  }
  if (process.env.MONTH_DAILY) {
    csv([
      'Day',
      'Visits',
      'Minutes',
      'Lines',
      'HCP',
      'WCB',
      'PAT',
      'CARLOS',
      'OSCAR 19',
      'Difference',
      'Visits to check',
    ]);
    for (const [key, d] of Object.entries(stats))
      csv([key, d.n, d.min, d.lines, d.HCP, d.WCB, d.PAT, money(d.c), money(d.o), money(d.o - d.c), d.issues]);
  }
}
if (process.argv[2] === 'compare') join(process.argv.slice(3));
else audit(process.argv.slice(2));
