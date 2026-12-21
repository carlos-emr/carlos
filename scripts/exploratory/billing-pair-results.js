// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Generate a paired CSV from the two JSONL runs. Require each task exactly once.
'use strict';
const { readFileSync } = require('node:fs');
const assert = require('node:assert/strict');
const { isDeepStrictEqual: equal } = require('node:util');
const jobs = require('./billing-pair-plan');
const results = { CARLOS: new Map(), OSCAR19: new Map() };
for (const file of process.argv.slice(2)) {
  for (const line of readFileSync(file, 'utf8').trim().split('\n')) {
    const r = JSON.parse(line);
    assert.ok(results[r.app] && !results[r.app].has(r.name), 'Unexpected or duplicate result ' + r.name);
    results[r.app].set(r.name, r);
  }
}
for (const [app, rows] of Object.entries(results)) {
  for (const job of jobs) assert.ok(rows.has(job.name), app + ' missing ' + job.name);
  assert.equal(rows.size, jobs.length);
}
const csv = (values) =>
  console.log(values.map((v) => '"' + String(v ?? '').replaceAll('"', '""') + '"').join(','));
const flags = [
  'date',
  'total',
  'SLI',
  'referral',
  'payer',
  'manual',
  'status',
  'visit',
  'provider',
  'code',
  'units',
  'service date',
  'fee',
  'dx',
  'dx1',
  'dx2',
  'facility',
  'admission',
];
const cents = (v) => Math.round(Number(v) * 100);
const heads = (rows) => [...new Set(rows.map((a) => a[0]))].map((id) => rows.filter((a) => a[0] === id));
const itemList = (g) => g.filter((a) => a[10] !== 'NULL');
function difference(a, b) {
  if (heads(a).length !== heads(b).length) return 'header count';
  if (a.length !== b.length) return 'row count';
  const sorted = (rows) =>
    rows.map((r) => r.slice(1)).sort((x, y) => (x[0] + x[9] + x[10]).localeCompare(y[0] + y[9] + y[10]));
  const left = sorted(a),
    right = sorted(b);
  return flags.filter((key, i) => left.some((r, j) => r[i] !== right[j][i])).join(' + ') || 'same';
}
function historyCheck(rows, history) {
  const active = heads(rows).filter((g) => g[0][7] !== 'D');
  const delta = [];
  if (history.length !== active.length) delta.push('count');
  for (const group of active) {
    const [id, date, total] = group[0];
    const row = history.find((h) => h[0] === id);
    if (!row) {
      delta.push('missing');
      continue;
    }
    if (row[1] !== date) delta.push('date');
    if (cents(row[5]) !== cents(total)) delta.push('amount');
    const items = itemList(group);
    const expected = items.map((a) => a[10] + ' x ' + a[11]).sort();
    const visible = row[3]
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)
      .sort();
    if (!equal(expected, visible)) delta.push('lines');
    if (items.length && row[4] !== items[0][14]) delta.push('dx');
  }
  return [...new Set(delta)].join(' + ') || 'matches';
}
const describe = (rows) =>
  heads(rows)
    .map((group) => {
      const a = group[0];
      const services =
        itemList(group)
          .map((r) => r[10] + ' x ' + r[11] + ' for ' + r[13])
          .join(' + ') || 'empty';
      return a[1] + ' ' + a[2] + ' [' + a[7] + '] ' + services;
    })
    .join(' / ') || 'none';
// A match between systems alone misses shared losses. Check the operator's
// original selections as well as the displayed and persisted results.
function observations(r, job) {
  const seen = new Set();
  if (job.cancel && r.rows.length) seen.add('cancel wrote claim');
  if (!r.rows.length) return '';
  const dates = job.days?.map((d) => '2026-11-' + String(d).padStart(2, '0'));
  const review = r.reviews.at(-1);
  if (dates && !equal([...new Set(r.rows.map((a) => a[1]))].sort(), dates.sort())) seen.add('dates changed');
  if (!job.days && review.sli === 'SLI Code') seen.add('blank review SLI');
  for (const group of heads(r.rows)) {
    const row = group[0];
    if (job.ref && row[4] !== job.ref) seen.add('referral lost');
    if (row[3].trim() !== (job.sli || (job.days ? 'HIP' : 'OFF'))) seen.add('SLI changed');
    if (itemList(group).length !== job.lines.length) seen.add('missing lines');
    if (itemList(group).some((a) => a[11] === '0')) seen.add('zero units');
    if (row[2] !== (r.editedTotal ?? review.total) && !review.amounts.includes(row[2]))
      seen.add('undisclosed amount');
  }
  return [...seen].join(' / ');
}
function details(r, job) {
  const rows = r.after || r.rows;
  const header = rows[0];
  const mismatch = (data) =>
    heads(data).filter((g) => itemList(g).reduce((sum, i) => sum + cents(i[13]), 0) !== cents(g[0][2]));
  assert.ok(r.stopped || r.save === 200, r.name + ' unexpected save response ' + r.save);
  const actions = r.alerts.filter((t) => !/^Are you sure you want to Save\?/i.test(t));
  return [
    r.stopped || (r.rows.length ? 'saved' : 'Save, no claim'),
    r.picked,
    r.reopened,
    r.reviews.map((v) => v.total || 'none').join(' then '),
    r.reviews.map((v) => v.sli.replace(/^SLI Code\s*/, '') || 'blank').join(' then '),
    describe(r.rows),
    historyCheck(r.rows, r.history),
    r.after ? describe(r.after) : '',
    r.after ? historyCheck(r.after, r.historyAfter) : '',
    header?.[3],
    header?.[4],
    header?.[5],
    header?.[6],
    header
      ?.slice(14, 17)
      .filter((v) => v && v !== 'NULL')
      .join('/'),
    mismatch(r.rows)
      .map((g) => g[0][1])
      .join('/'),
    r.after
      ? mismatch(r.after)
          .map((g) => g[0][1])
          .join('/')
      : '',
    r.editedTotal,
    r.editedLines?.join(' + '),
    r.returned?.[1],
    r.historyAfter?.[0]?.[6],
    actions.join(' / '),
    observations(r, job),
  ];
}
const columns = [
  'action',
  'picked',
  'reopened',
  'review totals',
  'SLI on review',
  'initial claims (line amounts)',
  'history',
  'post-action claims',
  'post-action history',
  'first SLI',
  'first referral',
  'first payer',
  'first manual flag',
  'first line diagnoses',
  'header sum mismatch dates',
  'post-action mismatch dates',
  'total after edit',
  'lines after edit',
  'SLI after Back',
  'first final history balance',
  'dialogs',
  'observations',
];
csv([
  'Task',
  'Requested dates (November 2026)',
  'Entered services',
  'Requested payer',
  'Requested SLI',
  '@ multiplier',
  'Review override',
  'After review',
  'Stored field differences',
  'Post-action differences',
  ...Object.keys(results).flatMap((app) => columns.map((col) => app + ' ' + col)),
]);
for (const j of jobs) {
  const c = results.CARLOS.get(j.name),
    o = results.OSCAR19.get(j.name);
  if (j.post) assert.ok(c.after && o.after, j.name + ' missing post-action readback');
  const action = j.cancel
    ? 'Back then close'
    : j.edit
      ? 'Back then units ' + j.edit
      : j.post
        ? JSON.stringify(j.post)
        : j.back
          ? j.reselect
            ? 'Back then reselect SLI'
            : 'Back unchanged'
          : '';
  csv([
    j.name,
    j.days?.join('/'),
    j.lines.map(([code, n]) => code + ' x ' + n).join(' + '),
    j.payer || (j.wcb ? 'WCB' : 'ODP'),
    j.sli || (j.days ? 'HIP' : 'OFF'),
    j.times,
    j.price ? JSON.stringify(j.price) : '',
    action,
    difference(c.rows, o.rows),
    j.post ? difference(c.after, o.after) : '',
    ...details(c, j),
    ...details(o, j),
  ]);
}
