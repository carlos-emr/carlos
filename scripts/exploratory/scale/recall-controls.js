// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Retest one exposure at a time. Three otherwise identical histories with
// the event absent, active, or archived. Independent of recall.js fixtures.
'use strict';
const { assert, run, step, record, day, env } = require('./local');
const cohorts = ['2024-02-29', '2025-01-01'];
const members = ['742310', '742311', '742312', '742320', '742321', '742322'];
const checks = [
  ['PAP', 'PAP'],
  ['Mammogram', 'MAM'],
  ['FOBT', 'FOBT'],
  ['Flu', 'Inf'],
  ['FOBT', 'COLONOSCOPY'],
];
const query = 'QA7277-counterfactual';
function setup({ sql }) {
  for (const table of ['demographic', 'preventions'])
    assert.equal(
      sql.value('SELECT COUNT(*) FROM ' + table + ' WHERE demographic_no BETWEEN 742310 AND 742322'),
      '0'
    );
  assert.equal(sql.value('SELECT COUNT(*) FROM demographicQueryFavourites WHERE queryName=?', [query]), '0');
  const statements = [];
  const addStatement = (query, parameters) => statements.push({ query, parameters });
  for (const [index, patient] of members.entries()) {
    addStatement(
      "INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate) VALUES (?,?,'Twin','1955','06','12','F','AC','999998','ON','ON','NR',NOW())",
      [patient, 'FAKE-PAIR' + patient]
    );
    const anchor = cohorts[Math.floor(index / 3)];
    const add = (when, type, status, deleted) =>
      addStatement(
        "INSERT INTO preventions(demographic_no,creation_date,prevention_date,provider_no,provider_name,prevention_type,deleted,refused,never,lastUpdateDate) VALUES (?,NOW(),?,'999998','Fixture',?,?,?,0,NOW())",
        [patient, when + ' 12:05:00', type, deleted, status]
      );
    for (const [, code] of checks) {
      if (code !== 'COLONOSCOPY') add(day(anchor, -45), code, 0, 0);
      // Cohort 1 tests a later exclusion. Cohort 2 isolates colonoscopy.
      if (index % 3 && index < 3 === (code !== 'COLONOSCOPY'))
        add(anchor, code, index < 3 ? 2 : 0, index % 3 === 2 ? 1 : 0);
    }
  }
  addStatement('INSERT INTO demographicQueryFavourites(queryName,archived,demoIds,selects) VALUES (?,1,?,?)', [
    query,
    members.join(','),
    '<root><item value="demographic_no"/></root>',
  ]);
  sql.transaction(statements);
}
function plan({ sql }) {
  const fav = sql.value('SELECT favId FROM demographicQueryFavourites WHERE queryName=?', [query]);
  assert.match(fav, /^\d+$/);
  return cases(fav);
}
function cases(fav) {
  return checks.flatMap(([type, code]) =>
    [-1, 0, 1].map((offset) => {
      const index = code === 'COLONOSCOPY' ? 1 : 0;
      return {
        key: 'control-' + code + '-' + ['before', 'on', 'after'][offset + 1],
        type,
        code,
        index,
        offset,
        asOf: day(cohorts[index], offset),
        fav,
      };
    })
  );
}
async function visit({ p, base }, { key, type, code, index, offset, asOf, fav }) {
  if (p.url() === 'about:blank') await p.goto(base + '/prevention/PreventionReport');
  await p.locator('#patientSet').selectOption(fav);
  await p.locator('#prevention').selectOption(type);
  await p.locator('#asofDate').fill(asOf);
  await step(p, p.locator('input[type=submit]').first());
  await p.locator('#preventionTable').waitFor();
  const badges = new Map(
    await p.locator('#preventionTable tbody tr').evaluateAll((es) =>
      es.map((e) => [
        e
          .querySelector('a[onclick*="demographic_no="]')
          ?.getAttribute('onclick')
          .match(/demographic_no=(\d+)/)?.[1],
        e.querySelector('span.badge')?.textContent.trim(),
      ])
    )
  );
  assert.equal(badges.size, 6);
  assert.deepEqual([...badges.keys()].sort(), members);
  if (env.SCALE_EVIDENCE_DIR && offset < 0) {
    const path = require('node:path');
    await p.locator('#preventionTable').screenshot({ path: path.join(env.SCALE_EVIDENCE_DIR, key + '.png') });
  }
  const got = members
    .slice(index * 3, index * 3 + 3)
    .map((id) => badges.get(id))
    .join(' / ');
  const affected = type === 'Flu' ? 'Eligibility requires review' : 'Ineligible';
  record(
    key,
    code,
    'absent / active / archived',
    'Up to date / ' + (offset < 0 ? 'Up to date' : affected) + ' / Up to date',
    got,
    asOf
  );
}
if (require.main === module)
  run({ setup, plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 2;
  });

module.exports = { cases, setup, plan, members };
