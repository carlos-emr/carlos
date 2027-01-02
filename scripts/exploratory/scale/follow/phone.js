// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// One practice roster per area code. One household changed numbers.
// Model the current address book independently of how the DAO joins history.
'use strict';
const { run, assert, owned, seedPatients, check, bulk, env, h, step } = require('./local');
const { clickOpensPopupOrNavigates } = require('../../../lib/playwright-ui');
const areas = ['343', '226', '519', '613', '905', '289', '705', '807', '437', '249'];
function roster() {
  const groups = [];
  for (const [i, area] of areas.entries()) {
    const inactive = ['IN', 'DE', 'IC', 'ID', 'MO', 'FI'][i % 6];
    const [a, b, c] = [0, 1, 2].map((j) => area + '55501' + i + j);
    const legacy = (n) => '(' + area + ') 555-' + n.slice(6);
    const format = (n) => '+1' + n;
    const ext = (fmt) => fmt + ';ext=003';
    const stamp = (n) => '2026-05-0' + n + ' 09:30:00';
    const previous = { value: i % 2 ? legacy(a) : format(a), at: stamp(1), hidden: '0' };
    const current = { value: i % 2 ? format(b) : legacy(b) };
    // Each patient's current lines are stated separately from the saved
    // representation, including when multiple fields share a number.
    const members = [
      { phone: legacy(a), numbers: [a] },
      { phone2: ext(format(a)), status: inactive, numbers: [a] },
      { phone: format(a), phone2: legacy(a), cells: [format(a)], numbers: [a] },
      { phone2: format(c), history: [previous, current], numbers: [b, c] },
      { status: inactive, history: [previous, current], numbers: [b] },
      { phone: legacy(b), cells: [format(c)], numbers: [b, c] },
      { status: inactive, phone: format(c), phone2: format(b), numbers: [c, b] },
      { phone2: format(a), cells: [format(b)], numbers: [a, b] },
    ].map((r, k) => ({ ...r, id: 751200 + i * 10 + k }));
    const input = (n) =>
      [legacy(n), format(n), '1 ' + legacy(n), '011 1 ' + legacy(n), 'Tel: ' + legacy(n)][i % 5];
    groups.push({
      area,
      members,
      queries: [
        ['prior', input(a), a],
        ['replacement', input(b), b],
        ['shared', input(c), c],
        ['cluster', area + ' 555-01' + i, area + '55501' + i],
      ],
    });
  }
  return groups;
}
function cases() {
  return roster().flatMap(({ area, members, queries }) =>
    queries.flatMap(([label, term, digits]) =>
      ['active', 'inactive', 'all'].map((scope) => ({
        key: 'phone-' + area + '-' + label + '-' + scope,
        scope,
        term,
        expected: members
          .filter(
            (m) =>
              (scope === 'all' || (scope === 'inactive') === Boolean(m.status)) &&
              m.numbers.some((n) => n.includes(digits))
          )
          .map((m) => m.id),
      }))
    )
  );
}
const all = () => roster().flatMap((g) => g.members);
function setup({ sql }) {
  const rows = all();
  assert.equal(
    sql.value('SELECT count(*) FROM demographicExt WHERE demographic_no BETWEEN 751200 AND 751299'),
    '0'
  );
  seedPatients(sql, rows);
  addCells(sql, rows);
}
function addCells(sql, rows) {
  const cells = rows.flatMap((m) =>
    (
      m.history?.slice(0, 1) ||
      m.cells?.map((value) => ({ value, at: '2026-05-02 12:00:00', hidden: '0' })) ||
      []
    ).map((c) => [m.id, c.value, c.at, c.hidden])
  );
  sql.transaction([bulk('INSERT INTO demographicExt(demographic_no,provider_no,key_val,value,date_time,hidden)',
    "(?,'999998','demo_cell',?,?,?)", cells)]);
}
function plan({ sql }) {
  owned(
    sql,
    all().map((t) => t.id)
  );
  const moves = all().filter((m) => m.history);
  if (env.FOLLOW_MOVE === 'yes') return moves.map((m) => ({ ...m, key: 'move-' + m.id }));
  for (const m of moves) assert.equal(cell(sql, m.id), digits(m.history[1].value), 'Complete moves before search');
  return cases();
}
const digits = (s) => s.replace(/[^0-9]/g, '').slice(-10);
const cell = (sql, id) =>
  digits(sql.value("SELECT value FROM demographicExt WHERE demographic_no=? AND key_val='demo_cell'", [id]));
async function move({ p, sql, base }, m) {
  const wanted = digits(m.history[1].value);
  if (cell(sql, m.id) === wanted) return;
  assert.equal(cell(sql, m.id), digits(m.history[0].value));
  await p.goto(base + '/demographic/DemographicEdit?demographic_no=' + m.id);
  await p.locator('#editBtn').click();
  const field = p.locator('#editDemographic [name=demo_cell]').first();
  await field.fill(m.history[1].value);
  await field.blur();
  await step(p, p.locator('#updateButton input[type=submit]').first());
  assert.equal(cell(sql, m.id), wanted);
}

const pages = new WeakMap();
async function visit({ context, p, base }, t) {
  if (!pages.has(p)) {
    await p.goto(
      base + '/provider/providercontrol?view=0&displaymode=day&dboperation=searchappointmentday&viewall=0'
    );
    const opened = await clickOpensPopupOrNavigates(p, p.locator('#search a').first(), {
      context,
      recorder: h.createRecorder(),
      label: 'roster',
      timeout: 30000,
    });
    pages.set(p, opened.page);
  }
  const page = pages.get(p),
    form = page.locator('form[name=titlesearch]').first();
  const keyword = form.locator('input[name=keyword]').first();
  if (!(await keyword.isVisible())) await page.locator('#searchPopUpButton').first().click();
  await form.locator('select[name=search_mode]').first().selectOption('search_phone');
  await keyword.fill(t.term);
  await step(
    page,
    form
      .locator(t.scope === 'active' ? 'input[type=submit]' : 'input[data-record-click="search-' + t.scope + '"]')
      .first()
  );
  const ids = (await page.locator('a[title="Master Demographic File"], button[title="Master Demographic File"]').allTextContents())
    .filter((v) => /^\d+$/.test(v.trim()))
    .map(Number)
    .sort((a, b) => a - b);
  if (env.FOLLOW_DEBUG) console.error(t.key, ids, t.expected, page.url().split('?')[0]);
  assert.ok(
    ids.every((id) => id >= 751200 && id < 751300),
    'Unexpected external roster match'
  );
  check(t, 'current numbers, deduplicated within status', t.expected, ids, t.term);
}
if (require.main === module) run({ setup, plan, visit: env.FOLLOW_MOVE === 'yes' ? move : visit });
module.exports = { cases, roster };
