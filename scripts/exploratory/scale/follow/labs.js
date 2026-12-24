// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Create two observations using the native form, inspect the stored HL7,
// then reopen the actual report and compare the clinical text.
'use strict';
const { assert, run, env, check } = require('./local');
const comments = {
  routine: 'Repeat after rest',
  percent: 'Change > 10% from baseline',
  less: 'Previous < 0.01 mg/L',
  tilde: 'Sample drawn ~ 3 hours after meal',
  superscript: 'Count 4.5 x 10^9 per L',
  columns: 'Lying 120/80 | Standing 115/72',
  french: 'Résultat vérifié à Ottawa',
  degree: 'Specimen stored at 4 °C',
  plusminus: 'Change ± 0.2 from baseline',
  unit: 'Prior 25 µmol/L',
};
function cases() {
  const tasks = [];
  for (const [kind, text] of Object.entries(comments)) {
    for (const layout of ['paired', 'removeFirst', 'removeMiddle', 'repeat']) {
      for (const format of ['CML', 'GDML', 'MDS']) {
        const n = tasks.length;
        const option = layout === 'repeat';
        const times = ['2026-09-18 08:05', option ? '2026-09-19 00:15' : '2026-09-18 08:05'];
        const first = {
          code: '7941',
          name: 'FU PROTEIN',
          value: '4.25',
          unit: 'mg/L',
          flag: 'A',
          stat: layout === 'removeFirst' ? 'P' : 'F',
          time: times[0],
        };
        const second = {
          code: option ? '7941' : '3112',
          name: option ? 'FU PROTEIN' : 'FU SODIUM',
          value: option ? '2.75' : '138',
          unit: option ? 'mg/L' : 'mmol/L',
          flag: 'N',
          stat: layout === 'removeMiddle' ? 'P' : 'F',
          time: times[1],
        };
        const main = layout === 'removeFirst' || layout === 'repeat' ? second : first;
        const alt = main === first ? second : first;
        main.comment = 'Review ' + text + ' today';
        alt.comment = 'Control reviewed separately';
        tasks.push({
          key: 'lab-' + format + '-' + layout + '-' + kind,
          accession: 'FR7277' + String(n + 1).padStart(4, '0'),
          format,
          layout,
          kind,
          observations: [first, second],
        });
      }
    }
  }
  return tasks;
}
const matchedControl = (t) =>
  (t.layout === 'paired' && t.kind === 'routine') ||
  (t.layout === 'repeat' && ['routine', 'tilde', 'columns', 'superscript'].includes(t.kind));
async function add(p, i, test) {
  await p.getByRole('link', { name: 'Add Test' }).click();
  const row = p.locator('#test_' + i);
  await row.waitFor();
  if (!test) {
    await row.locator('[name$=".labnotes"]').fill('Removed FU row');
    await row.locator('button[onclick^=deleteTest]').click();
    await row.waitFor({ state: 'detached' });
    return;
  }
  const values = {
    valDate: test.time,
    code: test.code,
    lab_test_name: test.name,
    codeVal: test.value,
    codeUnit: test.unit,
    refRangeLow: test.code === '7941' ? '1' : '130',
    refRangeHigh: test.code === '7941' ? '4' : '145',
    flag: test.flag,
    stat: test.stat,
    labnotes: test.comment,
  };
  for (const [k, v] of Object.entries(values)) {
    const el = row.locator('[name="test_' + i + '.' + k + '"]');
    if (['flag', 'stat'].includes(k)) await el.selectOption(v);
    else await el.fill(v);
    if (k === 'valDate') await p.keyboard.press('Escape');
  }
}
function read(sql, acc) {
  return sql.rows(
    'SELECT m.lab_id,i.accessionNum,HEX(FROM_BASE64(m.message)) FROM hl7TextMessage m LEFT JOIN hl7TextInfo i ON i.lab_no=m.lab_id WHERE LOCATE(?,FROM_BASE64(m.message))>0',
    [acc]
  );
}
function extract(hex) {
  const obx = [];
  for (const line of Buffer.from(hex, 'hex')
    .toString('utf8')
    .split(/[\r\n]+/)) {
    const f = line.split('|');
    if (f[0] === 'OBX') obx.push([f[5], f[6], f[8], f[11], '']);
    if (f[0] === 'NTE' && obx.length)
      obx.at(-1)[4] = f
        .slice(3)
        .join('|')
        .replace(/^(NOTE: |\^)/, '');
  }
  return obx;
}
// Only a comment displayed after its own result and before the next one counts.
// Some reports add a NOTE prefix or repeat a test heading.
function reportRows(body, obs) {
  const start = body.indexOf('Test Name(s)');
  const report = body.slice(Math.max(0, start)).split('END OF REPORT')[0];
  const offsets = obs.map((o) => report.indexOf(o.name + ' ' + o.value + ' '));
  return obs.map((o, i) => {
    const text = offsets[i] < 0 ? '' : report.slice(offsets[i], offsets[i + 1] >= 0 ? offsets[i + 1] : undefined);
    const found = text.search(/Review |Control /);
    const comment =
      found < 0
        ? ''
        : text
            .slice(found)
            .trim()
            .replace(/ FU PROTEIN$/, '');
    return [text.includes(o.unit) && text.includes(' ' + o.flag + ' '), text.includes(o.time), comment];
  });
}
async function visit({ p, base, sql }, t) {
  const { accession, format, layout, observations: obs } = t;
  const expected = obs.map((x) => [x.value, x.unit, x.flag, x.stat, x.comment]);
  const want = [1, true, expected, 200, true, ...obs.map((o) => [true, true, o.comment]), true];
  assert.equal(read(sql, accession).length, 0, 'Choose an unused lab fixture');
  const open = await p.goto(base + '/oscarMDS/ViewCreateLab');
  assert.equal(open.status(), 200);
  await p.locator('#labname').selectOption(format);
  for (const [id, v] of Object.entries({
    accession,
    lab_req_date: '2026-09-18 07:35',
    lastname: 'FAKE-' + accession,
    firstname: 'Sample',
    dob: '1980-01-02',
  })) {
    await p.locator('#' + id).fill(v);
    await p.keyboard.press('Escape');
  }
  let i = 1;
  if (layout === 'removeFirst') await add(p, i++);
  await add(p, i++, obs[0]);
  if (layout === 'removeMiddle') await add(p, i++);
  await add(p, i, obs[1]);
  assert.equal(await p.locator('#test_num').inputValue(), '2');
  p.once('dialog', (dlg) => dlg.accept());
  const [res] = await Promise.all([
    p.waitForNavigation(),
    p.locator('form[name=testForm] button[type=submit]').click(),
  ]);
  const success = (await p.locator('body').innerText()).includes('Lab submitted successfully');
  const rows = read(sql, accession);
  const detail = obs.map((x) => x.comment).join(' / ');
  if (rows.length !== 1 || !success) {
    const draft = await p.locator('[name$=".labnotes"]').allTextContents();
    check(
      t,
      'form / index / stored observations / viewer',
      want,
      [rows.length, success, res.status(), draft],
      detail
    );
    return;
  }
  const [[lab, idx, hex]] = rows;
  assert.match(lab, /^\d+$/);
  const raw = extract(hex);
  const response = await p.goto(base + '/lab/CA/ALL/ViewLabDisplay?segmentID=' + lab + '&providerNo=999998');
  const body = (await p.locator('body').innerText()).replace(/\s+/g, ' ');
  if (env.FOLLOW_DEBUG) console.error(t.key, idx, raw, body.slice(-1300));
  const segments = reportRows(body, obs);
  const got = [
    rows.length,
    idx === accession,
    raw,
    response.status(),
    body.includes(accession),
    ...segments,
    !body.includes('Removed FU row'),
  ];
  check(t, 'form / index / stored observations / viewer', want, got, detail);
}
if (require.main === module) run({ plan: cases, visit });
module.exports = { cases, extract, reportRows, matchedControl };
