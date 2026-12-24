// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Independent replay. Read the saved CARLOS results, and create the same
// two-test reports in the 2026 Ontario OSCAR 19 demo for selected cases.
// No record produced by this file counts toward the CARLOS total.
'use strict';
const { assert, run, env, step } = require('../paired/local');
const { matchedControl, cases } = require('./labs');
function plan({ legacy }) {
  assert.equal(env.QA_7277_FOLLOW, 'yes');
  const tasks = cases();
  if (!legacy) return tasks;
  return tasks.filter(matchedControl);
}
async function create(p, base, t) {
  await p.goto(base + '/oscarMDS/CreateLab.jsp');
  await p.locator('#labname').selectOption(t.format);
  const accession = t.accession;
  for (const [key, value] of Object.entries({
    accession,
    lab_req_date: '2026-09-18 07:35',
    lastname: 'FAKE-' + accession,
    firstname: 'Sample',
    dob: '1980-01-02',
  })) {
    await p.locator('#' + key).fill(value);
    await p.keyboard.press('Escape');
  }
  for (const [index, o] of t.observations.entries()) {
    await p.getByText('[ADD]', { exact: true }).click();
    const data = {
      valDate: o.time,
      code: o.code,
      lab_test_name: o.name,
      codeVal: o.value,
      codeUnit: o.unit,
      refRangeLow: o.code === '7941' ? '1' : '130',
      refRangeHigh: o.code === '7941' ? '4' : '145',
      flag: o.flag,
      stat: o.stat,
      labnotes: o.comment,
    };
    for (const [key, value] of Object.entries(data)) {
      const el = p.locator('[id="test_' + (index + 1) + '.' + key + '"]');
      if (['flag', 'stat'].includes(key)) await el.selectOption(value);
      else await el.fill(value);
      await p.keyboard.press('Escape');
    }
  }
  p.once('dialog', (d) => d.accept());
  await step(p, p.locator('input[type=submit]'));
}
async function visit({ p, base, sql, legacy }, t) {
  const read = () =>
    sql.rows(
      'SELECT lab_id, HEX(FROM_BASE64(message)) FROM hl7TextMessage WHERE LOCATE(?,FROM_BASE64(message))>0',
      [t.accession]
    );
  if (legacy && env.FOLLOW_READ_ONLY !== 'yes') {
    assert.equal(read().length, 0, 'Use an unused synthetic accession');
    await create(p, base, t);
  }
  const rows = read();
  assert.equal(rows.length, 1, 'Expected unique saved report for ' + t.accession);
  const [[id, hex]] = rows;
  assert.match(id, /^\d+$/);
  const lines = Buffer.from(hex, 'hex')
    .toString()
    .split(/[\r\n]+/);
  const raw = (kind, n) => lines.filter((s) => s.startsWith(kind + '|')).map((s) => s.split('|')[n] || '');
  const path = legacy ? 'labDisplay.jsp' : 'ViewLabDisplay';
  const res = await p.goto(base + '/lab/CA/ALL/' + path + '?segmentID=' + id + '&providerNo=999998');
  const body = (await p.locator('body').innerText()).replace(/\s+/g, ' ');
  if (env.FOLLOW_DEBUG) console.error(t.key, body.slice(-530));
  assert.ok(body.includes(t.accession));
  const table = body.match(/Test Name\(s\).*?END OF REPORT/i)?.[0];
  assert.ok(table && table.includes('FU PROTEIN') && table.length < 800, 'Unrecognized report body');
  console.log(
    JSON.stringify({
      app: legacy ? 'OSCAR19' : 'CARLOS',
      id: t.key,
      accession: t.accession,
      status: res.status(),
      orderTimes: raw('OBR', 7),
      observationTimes: raw('OBX', 14),
      table,
    })
  );
}
if (require.main === module) run({ plan, visit, schema: 'oscarfollow' });
