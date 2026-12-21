// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Read the full signed encounter through the eChart, including the source
// retained for editing. All text in the matrix is synthetic.
'use strict';
const { assert, owned, seedPatients, run, check, env } = require('./local');
const fragments = {
  dipstick: 'Ketones\n-\nBlood\n+\nProtein\n++',
  paired: 'Right\n-\nLeft\n+',
  score: 'Trend\n-2 to +3\nDifference −5',
  divider: 'Assessment\n---\nRepeat\n===',
  reflex: 'R knee 2+\nL knee 1+\nPlantar -/-',
  posneg: '+ fever\n- chills\n+ cough\n- dyspnea',
  range: 'Hb < 120 g/L\nK > 5.0\nINR 2.0–3.0',
  bracket: '[BP]: 120/80\n[HR]: 78\n[SpO2]: 97%',
  reference: '[INR](2.4)\n[BP](115/72)\n[Plan](review)',
  ratio: '[O2](L/min)\n[PT](PT:INR)\nNa/K 33:1',
  laterality: 'R + / L -\nR > L\nΔ 0.5 cm',
  balance: 'Input +125 mL\nOutput -175 mL\nNet -50 mL',
  orthostatic: 'Supine 135/80\nStanding 110/70\nΔ -25/-10',
  trend: 'pH 7.36 → 7.42\nHCO₃⁻ 24\nBase excess -1',
  ordinal: 'Day 1.5\n1/2 tab\n0.25 mL Q12H',
  signature: 'CrCl ≥ 60\nA & B\nSigned - É. Example',
};
const contexts = [
  ['paragraph', 'Follow up', 'Follow up'],
  ['heading', '## Follow up', 'Follow up'],
  ['bold', '**Follow up**', 'Follow up'],
  ['list', '+ prior finding\n- prior symptom', '+ prior finding\n- prior symptom'],
  ['ordered', '1. First\n2. Next', 'First\nNext'],
];
const flat = (s) => s.replace(/\s+/g, ' ').trim();
function cases() {
  const tasks = [];
  for (const [kind, body] of Object.entries(fragments))
    for (const [context, source, visible] of contexts) {
      const id = 751400 + tasks.length;
      const wrap = (prefix) => ['FU' + id, prefix, body, 'End FU' + id].join('\n');
      tasks.push({
        key: 'note-' + kind + '-' + context,
        kind,
        context,
        id,
        raw: wrap(source),
        visible: flat(wrap(visible)),
      });
    }
  return tasks;
}
function setup({ sql }) {
  const rows = cases();
  assert.equal(
    sql.value('SELECT count(*) FROM casemgmt_note WHERE demographic_no BETWEEN 751400 AND 751479'),
    '0'
  );
  seedPatients(sql, rows);
  const prog = sql.value("SELECT id FROM program WHERE name='OSCAR' ORDER BY id LIMIT 1");
  const role = sql.value(
    "SELECT role_id FROM program_provider WHERE provider_no='999998' AND program_id=? LIMIT 1",
    [prog]
  );
  assert.match(prog, /^\d+$/);
  assert.match(role, /^\d+$/);
  for (const t of rows)
    sql.execute(
      "INSERT INTO casemgmt_note(update_date,observation_date,demographic_no,provider_no,note,signed,signing_provider_no,encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived) VALUES(NOW(),'2026-06-21 14:20:00',?,'999998',?,1,'999998','',?,?,'x',UUID(),'0',0)",
      [t.id, t.raw, prog, role]
    );
}
function plan({ sql }) {
  const list = cases();
  owned(
    sql,
    list.map((t) => t.id)
  );
  return list;
}
async function visit({ p, base }, t) {
  const res = await p.goto(
    base + '/encounter/IncomingEncounter?demographicNo=' + t.id + '&providerNo=999998&chartView=legacy',
    { waitUntil: 'domcontentloaded' }
  );
  assert.equal(res.status(), 200);
  const pane = p.locator('#encMainDiv');
  const note = pane.locator('.note-md').filter({ hasText: 'FU' + t.id });
  await note.first().waitFor({ timeout: 30000 });
  async function read() {
    const info = await note.evaluate((node) => ({
      text: node.innerText,
      source: node.nextElementSibling?.content?.textContent,
      heads: [...node.querySelectorAll('h1,h2,h3,h4,h5,h6')].map((n) => n.innerText),
      strong: node.querySelectorAll('strong').length,
      links: node.querySelectorAll('a').length,
    }));
    if (env.FOLLOW_DEBUG) console.error(t.key, info);
    return [flat(info.text), info.source === t.raw, info.heads, info.strong, info.links];
  }
  const expected = [
    t.visible,
    true,
    t.context === 'heading' ? ['Follow up'] : [],
    t.context === 'bold' ? 1 : 0,
    0,
  ];
  const first = await read();
  const controls = p.locator('#note-control-panel button');
  const card = pane
    .locator('.note-contents')
    .filter({ hasText: 'FU' + t.id })
    .first();
  const height = () => card.evaluate((el) => el.offsetHeight);
  const before = await height();
  await controls.filter({ hasText: /collapse/i }).click();
  await p.waitForFunction(
    ({ id, before }) =>
      [...document.querySelectorAll('#encMainDiv .note-contents')].some(
        (el) => el.innerText.includes('FU' + id) && el.offsetHeight < before
      ),
    { id: t.id, before },
    { timeout: 6000 }
  );
  await controls.filter({ hasText: /expand/i }).click();
  await note.waitFor();
  assert.ok((await height()) >= before - 5);
  const again = await read();
  check(
    t,
    'visible text / source / headings / bold / links',
    [expected, expected],
    [first, again],
    t.raw.replaceAll('\n', ' / ')
  );
}
if (require.main === module) run({ setup, plan, visit, formattedNotes: true });
module.exports = { cases };
