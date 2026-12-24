// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Compare every payment step, including attempts that the application declines.
'use strict';
const assert = require('node:assert/strict');
const jobs = require('./billing-pair-plan').filter((j) => j.post?.events);
const events = { CARLOS: new Map(), OSCAR19: new Map() };
for (const file of process.argv.slice(2)) {
  for (const line of require('node:fs').readFileSync(file, 'utf8').trim().split('\n')) {
    const r = JSON.parse(line);
    if (!r.events) continue;
    const results = events[r.app];
    assert.ok(!results.has(r.name), r.name);
    results.set(r.name, r);
  }
}
const cents = (v) => Math.round(Number(v) * 100);
const dollars = (v) => (v / 100).toFixed(2);
const csv = (values) =>
  console.log(values.map((v) => '"' + String(v ?? '').replaceAll('"', '""') + '"').join(','));
const totals = (rows) => [0, 1, 2, 3].map((i) => rows.reduce((sum, row) => sum + cents(row[i]), 0));
const columns = [
  'amounts after blur',
  'HTTP',
  'dialogs',
  'status',
  'invoice',
  'header paid',
  'paid',
  'discount',
  'credit',
  'refund',
  'X731A paid/discount/credit/refund',
  'X732A paid/discount/credit/refund',
  'allocation check',
  'screen balances',
  'final history balance',
  'final history type',
];
csv([
  'Task',
  'Step',
  'Action',
  'X731A',
  'X732A',
  'First discount',
  'Settle',
  'Financial results',
  ...Object.keys(events).flatMap((app) => columns.map((col) => app + ' ' + col)),
]);
function read(r, i) {
  const e = r.events[i];
  const [status, , invoice, paid] = e.paid;
  const sum = totals(e.payments);
  const lines = ['X731A', 'X732A'].map((code) =>
    totals(e.allocations.filter((a) => a[0] === code).map((a) => a.slice(1)))
  );
  const consistent = sum.every((v, k) => v === lines[0][k] + lines[1][k]);
  const history = i === r.events.length - 1 ? r.historyAfter[0] : null;
  return [
    [e.entered.X731A, e.entered.X732A].join(' / '),
    e.http,
    e.dialogs.join(' / '),
    status,
    invoice,
    paid,
    ...sum.map(dollars),
    ...lines.map((line) => line.map(dollars).join(' / ')),
    consistent ? 'matches' : 'differs',
    e.balances
      .map((v) =>
        v
          .replace(/^Balance:\s*/, '')
          .replaceAll('(', '')
          .replaceAll(')', '')
      )
      .join(' / '),
    history?.[6],
    history?.[2],
  ];
}
for (const { name, post } of jobs) {
  const pair = Object.values(events).map((m) => m.get(name));
  for (const r of pair) assert.equal(r?.events.length, post.events.length, name);
  for (const [i, [action, a, b, discount, settle]] of post.events.entries()) {
    const [l, r] = pair.map((task) => read(task, i));
    const key = (row) => JSON.stringify([...row.slice(3, 13), row[14]]);
    csv([name, i + 1, action, a, b, discount, !!settle, key(l) === key(r) ? 'same' : 'different', ...l, ...r]);
  }
}
