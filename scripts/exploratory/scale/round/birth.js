// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { assert, run, check, env, owned, seedPatients } = require('./local');
const samples = [
  ['leap', '2000', '02', '29'],
  ['nonLeap', '2001', '02', '29'],
  ['absent', null, null, null],
  ['zeros', '0000', '00', '00'],
  ['missingDay', '1980', '04', null],
  ['missingMonth', '1980', null, '21'],
  ['missingYear', null, '04', '21'],
  ['emptyDay', '1980', '04', ''],
  ['emptyMonth', '1980', '', '21'],
  ['emptyYear', '', '04', '21'],
  ['zeroDay', '1980', '04', '00'],
  ['zeroMonth', '1980', '00', '21'],
  ['zeroYear', '0000', '04', '21'],
  ['centuryLeap', '1900', '02', '29'],
  ['centuryEnd', '1900', '02', '28'],
  ['commonEnd', '2001', '02', '28'],
  ['badApril', '1991', '04', '31'],
  ['badJune', '1971', '06', '31'],
  ['badSeptember', '1961', '09', '31'],
  ['badNovember', '2001', '11', '31'],
  ['beyondFeb', '2000', '02', '30'],
  ['thirteen', '1990', '13', '01'],
  ['thirtyTwo', '1990', '12', '32'],
  ['legacyMonth', '1982', '6', '15'],
  ['legacyDay', '1982', '06', '5'],
  ['legacyBoth', '1982', '6', '5'],
  ['yearEnd', '1999', '12', '31'],
  ['yearStart', '2000', '01', '01'],
  ['fallClock', '2008', '11', '02'],
  ['springClock', '2008', '03', '09'],
];
const routes = {
  master: '/demographic/DemographicEdit?demographic_no=',
  rx: '/rx/choosePatient?providerNo=999998&demographicNo=',
  chart: '/encounter/IncomingEncounter?providerNo=999998&chartView=legacy&demographicNo=',
  consult: '/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=',
};
function cases() {
  return samples.flatMap(([label, ...dob], n) =>
    Object.keys(routes).map((view) => ({ key: 'birth-' + view + '-' + label, view, dob, id: 751860 + n }))
  );
}
const patients = () => cases().filter((t) => t.view === 'master');
function setup({ sql }) {
  const rows = patients();
  seedPatients(sql, rows);
  for (const t of rows)
    sql.execute(
      'UPDATE demographic SET year_of_birth=?,month_of_birth=?,date_of_birth=? WHERE demographic_no=? AND chart_no=?',
      [...t.dob, t.id, 'FU' + t.id]
    );
}
function plan({ sql }) {
  owned(
    sql,
    patients().map((t) => t.id)
  );
  return cases();
}
// Gregorian round trip. Missing components, the year zero and impossible
// dates cannot supply a precise age or a different patient birth date.
function reference(dob, today) {
  const [year, m, d] = dob.map(Number);
  const dt = new Date(Date.UTC(year, m - 1, d));
  if (year < 1 || dt.getUTCFullYear() !== year || dt.getUTCMonth() + 1 !== m || dt.getUTCDate() !== d) return null;
  const iso = dt.toISOString().slice(0, 10);
  const age = Number(today.slice(0, 4)) - year - (today.slice(5) < iso.slice(5) ? 1 : 0);
  return {
    iso,
    age,
    rx: dt.toLocaleDateString('en-US', { timeZone: 'UTC', month: 'short', day: 'numeric', year: 'numeric' }),
  };
}
function localDate() {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Toronto',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  return ['year', 'month', 'day'].map((k) => parts.find((x) => x.type === k).value).join('-');
}
function parseHeader(view, body, chart) {
  if (view === 'rx') return body.match(/DOB:\s*(.*?)\s*Pharmacy:/)?.[1] ?? 'undetected';
  if (view === 'master') return body.match(/Female ·\s*(.*?)\s*· DOB:/)?.[1] ?? 'undetected';
  if (view === 'chart') return chart;
  if (view === 'consult') return body.match(/,\s*Sample F\s*(.*?)\s*New Consultation/)?.[1] ?? 'undetected';
}
async function visit({ p, base, sql }, t) {
  const { view, id, dob } = t;
  assert.deepEqual(
    sql.rows('SELECT year_of_birth,month_of_birth,date_of_birth FROM demographic WHERE demographic_no=?', [id]),
    [dob]
  );
  const response = await p.goto(base + routes[view] + id, { waitUntil: 'domcontentloaded' });
  const body = (await p.locator('body').innerText()).replace(/\s+/g, ' ');
  const chart = await p
    .locator('#patient-age,#patient-dob')
    .evaluateAll((nodes) => nodes.map((n) => (n.id === 'patient-dob' ? n.title : n.innerText)));
  const actual = parseHeader(view, body, chart[0] ?? 'undetected');
  const today = localDate(),
    ref = reference(dob, today);
  const expected = !ref ? '' : view === 'rx' ? ref.rx : view === 'consult' ? String(ref.age) : ref.age + ' years';
  const shown = /^(?:unknown|n\/a|[-—?]|not available)$/i.test(actual) ? '' : actual;
  const ok = body.toUpperCase().includes('FAKE-FU' + id);
  if (env.ROUND_DEBUG || actual === 'undetected')
    console.error(t.key, response.status(), body.slice(0, 138), chart);
  check(
    t,
    'HTTP / patient / ' + (view === 'rx' ? 'DOB' : 'age'),
    [200, true, expected],
    [response.status(), ok, shown.slice(0, 50)],
    'DOB ' + JSON.stringify(dob) + ' on ' + today
  );
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases, reference, parseHeader };
