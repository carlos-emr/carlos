// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Each chart gets its own pair of revisions, via the native toolbar.
'use strict';
const { run, assert, check, owned, seedPatients, env } = require('./local');
const { clickAndAwaitReload } = require('../../../lib/playwright-ui');
const name = 'FAKE-RG7277 Follow-up choices';
const template = `<html><head><title>Follow-up</title></head><body><form method="post">
<input type="hidden" name="subject" id="subject" value="">
<fieldset><legend>Review complete</legend>
<label><input type="radio" name="Review" value="Yes">Yes</label>
<label><input type="radio" name="Review" value="No">No</label>
<label><input type="radio" name="Review" value="Unknown" checked>Unknown</label>
</fieldset>
<label>Return method<select name="Method"><option value="Clinic">Clinic</option><option value="Phone">Phone</option><option value="Home">Home</option></select></label>
<label><input type="checkbox" name="Contacted" value="Yes">Contacted</label>
<label>Follow-up date<input type="text" name="NextVisit"></label>
<label>History<textarea name="History" rows="5"></textarea></label>
<label>Plan<textarea name="Plan" rows="5"></textarea></label>
</form></body></html>`;
const notes = {
  lines: 'Supine 129/80\nStanding 112/70',
  apostrophe: "Patient's diary reviewed",
  accent: 'Réévaluation après déjeuner',
  quote: 'Reports "steady" today',
  range: 'Previous < 0.1 and now > 0.5',
  amp: 'R & L measured separately',
  symbols: 'Δ −7 → +2, 25 µmol/L',
  paragraph: 'At rest\n\nRepeat on exertion',
  signs: '+ cough\n- dyspnea\n± fatigue',
  numbered: '1. Review on 2026-09-30\n2. Recheck 2/52',
};
function cases() {
  const out = [];
  for (const [from, to] of [
    ['Unknown', 'Yes'],
    ['Yes', 'No'],
    ['No', 'Unknown'],
  ])
    for (const edit of ['clear', 'amend', 'add', 'move'])
      for (const [kind, text] of Object.entries(notes)) {
        // The first profile uses the reserved replacement chart. 751480 was a pilot.
        const id = out.length === 0 ? 751890 : 751480 + out.length;
        const original = [from, 'Phone', edit !== 'add', '2026-09-30', text, 'Revisit ' + id];
        const changed = [...original];
        changed[0] = to;
        if (edit === 'clear') {
          changed[2] = false;
          changed[3] = '';
          changed[4] = '';
        }
        if (edit === 'amend') {
          changed[1] = 'Home';
          changed[4] = text + '\nUpdated ' + id;
          changed[3] = '2026-10-01';
        }
        if (edit === 'add') {
          changed[2] = true;
          changed[5] = text + '\nReturn ' + id;
        }
        if (edit === 'move') {
          changed[1] = 'Clinic';
          changed[2] = false;
          changed[4] = '';
          changed[5] = text;
        }
        out.push({ key: 'form-' + from + '-' + edit + '-' + kind, id, original, changed });
      }
  return out;
}
function setup({ sql }) {
  assert.equal(
    sql.value(
      'SELECT count(*) FROM eform_data WHERE demographic_no BETWEEN 751481 AND 751599 OR demographic_no=751890'
    ),
    '0'
  );
  assert.equal(sql.value('SELECT count(*) FROM eform WHERE form_name=?', [name]), '0');
  seedPatients(sql, cases());
  sql.execute(
    "INSERT INTO eform(form_name,file_name,subject,form_date,form_time,form_creator,status,form_html,showLatestFormOnly,patient_independent) VALUES (?,'','',CURDATE(),CURTIME(),'999998',1,?,0,0)",
    [name, template]
  );
}
function plan({ sql }) {
  const all = cases();
  owned(
    sql,
    all.map((t) => t.id)
  );
  const rows = sql.rows('SELECT fid FROM eform WHERE form_name=? AND status=1 AND form_html=?', [name, template]);
  assert.equal(rows.length, 1);
  return all.map((t) => ({ ...t, fid: rows[0][0] }));
}
const field = (p, name) => p.locator('[name="' + name + '"]');
async function fill(p, values, prior = []) {
  const [review, method, checked, ...text] = values;
  await p.locator('[name="Review"][value="' + review + '"]').check();
  if (method !== prior[1]) await field(p, 'Method').selectOption(method);
  if (checked !== prior[2]) await field(p, 'Contacted').setChecked(checked);
  for (const [i, key] of ['NextVisit', 'History', 'Plan'].entries())
    if (text[i] !== prior[i + 3]) await field(p, key).fill(text[i]);
}
async function view(p) {
  return p.evaluate(() => {
    const value = (name) => document.querySelector('[name="' + name + '"]')?.value;
    return [
      document.querySelector('[name="Review"]:checked')?.value,
      value('Method'),
      document.querySelector('[name="Contacted"]')?.checked,
      value('NextVisit'),
      value('History'),
      value('Plan'),
    ];
  });
}
const configured = new WeakSet();
async function visit({ p, sql, base }, t) {
  const { fid, id, original, changed } = t;
  if (!configured.has(p)) {
    await p.addInitScript(() => {
      window.close = () => {};
    });
    configured.add(p);
  }
  const revisions = () =>
    sql.rows(
      'SELECT fdid,status,replaced_by_fdid,subject FROM eform_data WHERE demographic_no=? AND fid=? ORDER BY fdid',
      [id, fid]
    );
  const stored = (n) =>
    sql
      .rows(
        'SELECT var_name,HEX(var_value) FROM eform_values WHERE fdid=? AND demographic_no=? AND fid=? ORDER BY var_name',
        [n, id, fid]
      )
      .filter(([key]) => ['Review', 'Method', 'NextVisit', 'History', 'Plan', 'Contacted'].includes(key))
      .map(([k, v]) => [
        k,
        Buffer.from(v || '', 'hex')
          .toString()
          .replaceAll('\r\n', '\n'),
      ]);
  const load = async (path) => {
    const r = await p.goto(base + '/eform/' + path);
    assert.equal(r.status(), 200);
    await p.locator('#remoteSubmitButton').waitFor({ timeout: 12000 });
  };
  const save = async () =>
    clickAndAwaitReload(p, p.locator('#remoteSubmitButton'), { timeout: 25000, label: t.key });
  assert.deepEqual(revisions(), [], 'Use a fresh chart');
  await load('efmformadd_data?fid=' + fid + '&demographic_no=' + id);
  const subject = 'FU ' + id;
  await p.locator('#remote_eform_subject').fill(subject);
  await fill(p, original);
  assert.deepEqual(await view(p), original);
  await save();
  const r1 = revisions();
  assert.equal(r1.length, 1);
  const first = r1[0][0];
  const immutable = stored(first);
  await load('efmshowform_data?fdid=' + first);
  const opened = await view(p);
  await fill(p, changed, original);
  const before = await view(p);
  await save();
  const r2 = revisions();
  assert.equal(r2.length, 2);
  const second = r2[1][0];
  await load('efmshowform_data?fdid=' + second);
  const now = await view(p);
  if (env.ROUND_DEBUG) console.error(t.key, r2, immutable, stored(second), opened, now);
  // Browser saves keep both copies. Only PUT predecessors have a successor
  // (EFormData.replacedByFdid). Empty fields may be absent from eform_values.
  const decode = (rows) => {
    const get = (k) => rows.find(([key]) => key === k)?.[1] || '';
    return [
      get('Review'),
      get('Method'),
      get('Contacted') === 'Yes',
      get('NextVisit'),
      get('History'),
      get('Plan'),
    ];
  };
  const target = [original, changed, changed, true, true, true, original, changed];
  const observed = [
    opened,
    before,
    now,
    JSON.stringify(immutable) === JSON.stringify(stored(first)),
    r2.every((r) => r[1] === '1' && r[2] === null),
    r2.every((r) => r[3] === subject),
    decode(immutable),
    decode(stored(second)),
  ];
  check(
    t,
    'first reopen / edit / second reopen / original values intact / active copies / subject / stored values',
    target,
    observed,
    'Two revisions for FU ' + id
  );
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
