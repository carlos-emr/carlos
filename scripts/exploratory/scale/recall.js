// SPDX-License-Identifier: GPL-2.0-or-later
// Mixed rosters. The same people return at rollover, eligibility and grace boundaries.
// Model the demo report policies, not clinical guidance.
'use strict';
const { assert, quote, day, pad, step, run, record, env } = require('./local');
const campaigns = [
  '2022-01-31',
  '2022-02-28',
  '2022-03-13',
  '2022-12-31',
  '2023-08-31',
  '2023-11-05',
  '2024-02-29',
  '2024-03-10',
  '2024-09-30',
  '2024-11-03',
  '2025-01-01',
  '2025-06-30',
];
const intervals = { Flu: 6, Mammogram: 24, FOBT: 24, PAP: 36 };
const codes = { Flu: 'Inf', Mammogram: 'MAM', FOBT: 'FOBT', PAP: 'PAP' };
const variants = [
  'baseline',
  'refusal',
  'repeated',
  'withdrawn',
  'ineligible',
  'later-exclusion',
  'screen',
  'renewed',
  'recent',
  'archived',
  'delayed',
  'younger',
];
function shift(date, n) {
  const [year, month, d] = date.split('-').map(Number);
  const last = new Date(Date.UTC(year, month + n, 0));
  return new Date(Date.UTC(year, month + n - 1, Math.min(d, last.getUTCDate()))).toISOString().slice(0, 10);
}
const id = (campaign, index) => 742000 + campaign * 20 + index;
const name = (i) => 'QA7277-chain-' + pad(i);
function timeline(type, anchor, k, campaign) {
  const due = shift(anchor, intervals[type]);
  const specs = [
    [[anchor]],
    [[day(anchor, -40)], [day(anchor, 1), 1]],
    [[day(anchor, -2)], [day(anchor, 2)]],
    [[day(anchor, -200)], [day(anchor, 1), 0, 1]],
    [[day(anchor, -34), 2]],
    [[day(anchor, -14)], [day(due, 1), 2]],
    [[day(anchor, -300)], [day(anchor, 3)]],
    [[day(anchor, -2), 1], [day(due, 1)]],
    [[day(anchor, -1)], [shift(anchor, 6)]],
    [
      [day(anchor, -5), 2, 1],
      [day(anchor, 2), 1, 1],
    ],
    [[day(anchor, 30)]],
    [[day(anchor, -2)]],
  ];
  const events = specs[k].map(([date, status = 0, deleted = 0]) => ({
    date,
    status,
    deleted,
    code: type === 'Flu' && campaign % 2 ? 'Flu' : codes[type],
  }));
  if (type === 'FOBT' && k === 6)
    events.push({
      date: campaign % 2 ? day(due, 1) : shift(due, -120),
      code: 'COLONOSCOPY',
      status: 0,
      deleted: 0,
    });
  return events;
}
function expected(type, anchor, k, campaign, asOf) {
  const events = timeline(type, anchor, k, campaign).filter((e) => !e.deleted && e.date <= asOf);
  const eligibleYear = Number(anchor.slice(0, 4)) + 1;
  if (type === 'Flu' && k === 11 && Number(asOf.slice(0, 4)) < eligibleYear) return 'Ineligible';
  if (events.some((e) => e.status === 2)) return type === 'Flu' ? 'Eligibility requires review' : 'Ineligible';
  if (events.some((e) => e.code === 'COLONOSCOPY' && e.date > shift(asOf, -120))) return 'Ineligible';
  const latest = events.filter((e) => e.code !== 'COLONOSCOPY').sort((a, b) => b.date.localeCompare(a.date))[0];
  if (!latest) return 'No Info';
  if (latest.status === 1) return 'Refused';
  const cutoff = shift(asOf, -intervals[type]);
  if (latest.date >= cutoff) return 'Up to date';
  if (type !== 'Flu' && latest.date >= shift(cutoff, -6)) return 'due';
  return 'Overdue';
}
function setup({ sql }) {
  assert.equal(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no BETWEEN 742000 AND 742239'), '0');
  assert.equal(sql.value('SELECT COUNT(*) FROM preventions WHERE demographic_no BETWEEN 742000 AND 742239'), '0');
  assert.equal(
    sql.value("SELECT COUNT(*) FROM demographicQueryFavourites WHERE queryName LIKE 'QA7277-chain-%'"),
    '0'
  );
  for (const [i, anchor] of campaigns.entries()) {
    const people = variants.map((_, k) => id(i, k));
    sql.execute(
      'INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate) VALUES ' +
        people
          .map(
            (patient, k) =>
              '(' +
              patient +
              ",'FAKE-R" +
              patient +
              "','Recall','" +
              (k === 11 ? Number(anchor.slice(0, 4)) - 64 : 1941 + k) +
              "','12','30','F','AC','999998','ON','ON','NR',NOW())"
          )
          .join(',')
    );
    const entries = people.flatMap((patient, k) =>
      Object.keys(codes).flatMap((type) =>
        timeline(type, anchor, k, i).map(
          (e) =>
            '(' +
            patient +
            ',NOW(),' +
            quote(e.date + ' ' + (k % 2 ? '23:59:59' : '00:00:00')) +
            ",'999998','Fixture'," +
            quote(e.code) +
            ',' +
            e.deleted +
            ',' +
            e.status +
            ',0,NOW())'
        )
      )
    );
    sql.execute(
      'INSERT INTO preventions(demographic_no,creation_date,prevention_date,provider_no,provider_name,prevention_type,deleted,refused,never,lastUpdateDate) VALUES ' +
        entries.join(',')
    );
    sql.execute('INSERT INTO demographicQueryFavourites(queryName,archived,demoIds,selects) VALUES (?,1,?,?)', [
      name(i),
      people.join(','),
      '<root><item value="demographic_no"/></root>',
    ]);
  }
}
function plan({ sql }) {
  const fav = new Map(
    sql.rows("SELECT queryName,favId FROM demographicQueryFavourites WHERE queryName LIKE 'QA7277-chain-%'")
  );
  assert.equal(fav.size, 12);
  return cases(fav);
}
function cases(fav = new Map()) {
  const jobs = [];
  for (const [i, anchor] of campaigns.entries()) {
    for (const [type, months] of Object.entries(intervals)) {
      const due = shift(anchor, months),
        grace = shift(due, 6);
      for (const asOf of [
        day(anchor, -1),
        anchor,
        day(anchor, 3),
        day(due, -1),
        due,
        day(due, 1),
        day(grace, -1),
        grace,
        day(grace, 1),
        day(grace, 60),
      ]) {
        const key = type + '-' + anchor + '-' + asOf;
        jobs.push({ key, type, anchor, asOf, i, query: fav.get(name(i)) });
      }
    }
  }
  return jobs;
}
async function visit({ p, base }, { key, type, anchor, asOf, i, query }) {
  if (p.url() === 'about:blank') await p.goto(base + '/prevention/PreventionReport');
  await p.locator('#patientSet').selectOption(query);
  await p.locator('#prevention').selectOption(type);
  await p.locator('#asofDate').fill(asOf);
  await step(p, p.locator('input[type=submit]').first());
  await p.locator('#preventionTable').waitFor();
  const rows = await p.locator('#preventionTable tbody tr').evaluateAll((es) =>
    es.map((e) => [
      e
        .querySelector('a[onclick*="demographic_no="]')
        ?.getAttribute('onclick')
        .match(/demographic_no=(\d+)/)?.[1],
      e.querySelector('span.badge')?.textContent.trim(),
    ])
  );
  const lookup = new Map(rows),
    problems = [];
  if (env.SCALE_DEBUG) console.error(key, rows);
  if (rows.length !== variants.length || lookup.size !== variants.length) problems.push('roster ' + rows.length);
  if (
    (await p.locator('#patientSet').inputValue()) !== query ||
    (await p.locator('#prevention').inputValue()) !== type ||
    (await p.locator('#asofDate').inputValue()) !== asOf
  )
    problems.push('filters');
  const wanted = variants.map((_, k) => expected(type, anchor, k, i, asOf));
  for (const [k, scenario] of variants.entries()) {
    const actual = lookup.get(String(id(i, k)));
    if (actual?.toLowerCase() !== wanted[k].toLowerCase())
      problems.push(scenario + ' ' + wanted[k] + ' -> ' + (actual || 'missing'));
  }
  record(
    key,
    type,
    '12 classifications, roster and filters',
    'match',
    problems.join(' / ') || 'match',
    'set ' + pad(i) + ' / as of ' + asOf
  );
}
if (require.main === module)
  run({ setup, plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 550));
    process.exitCode = 2;
  });

module.exports = { cases, shift, setup, plan, id, variants, expected };
