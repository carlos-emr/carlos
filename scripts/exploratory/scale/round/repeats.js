// SPDX-License-Identifier: GPL-2.0-or-later
// Non-program clinic. A blocked occurrence must reject the whole request.
'use strict';
const { assert, run, day, env, quote, check, seedPatients, owned } = require('./local');

const statusRows = [
  ['booked', 't', true],
  ['cancel', 'C', false],
  ['cancelSeen', 'CS', false],
  ['cancelVerified', 'CV', false],
  ['customC', 'c', true],
  ['deleted', 'D', false],
  ['customD', 'd', true],
  ['prefixD', 'DX', true],
  ['missing', null, true],
  ['empty', '', true],
];
const windows = [
  ['before', '09:15', '09:59', false],
  ['first', '09:45', '10:00', true],
  ['inside', '10:12', '10:17', true],
  ['last', '10:29', '10:45', true],
  ['after', '10:30', '11:00', false],
  ['spanning', '09:30', '11:00', true],
  ['exact', '10:00', '10:29', true],
  ['offCycle', '10:00', '10:29', false],
];
function cases() {
  const list = [];
  for (const [unit, stride, program] of [
    ['Day', 2, null],
    ['Week', 7, 17],
  ]) {
    for (const [label, status, active] of statusRows)
      for (const [where, start, end, overlap] of windows) {
        const n = list.length;
        const first = day('2029-01-01', n < 80 ? n * 9 : 720 + (n - 80) * 24);
        const dates = [0, 1, 2, 3].map((i) => day(first, stride * i));
        const blockedDate = where === 'offCycle' ? day(first, 1) : dates[unit === 'Day' ? 2 : 3];
        list.push({
          key: 'series-' + unit + '-' + label + '-' + where,
          id: 751700 + n,
          tag: 'RG7277' + n,
          dates,
          blockedDate,
          start,
          end,
          status,
          unit,
          program,
          blocked: active && overlap,
        });
      }
  }
  return list;
}
function setup({ sql }) {
  const all = cases();
  assert.equal(
    sql.value("SELECT COUNT(*) FROM appointment WHERE provider_no='999998' AND appointment_date BETWEEN ? AND ?", [
      all[0].dates[0],
      all.at(-1).dates.at(-1),
    ]),
    '0'
  );
  seedPatients(sql, all);
  const row = (vals) => '(' + vals.map((x) => (x == null ? 'NULL' : quote(x))).join(',') + ')';
  const clock = '2026-07-01 10:00:00';
  sql.execute(
    'INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,name,demographic_no,program_id,notes,reason,reasonCode,location,resources,type,style,billing,status,createdatetime,updatedatetime,creator,lastupdateuser,remarks,urgency) VALUES ' +
      all
        .flatMap((t) => [
          row([
            '999998',
            t.dates[0],
            '10:00',
            '10:29',
            'FAKE-FU' + t.id + ',Sample',
            t.id,
            0,
            t.tag,
            t.tag,
            1,
            '',
            '',
            '',
            'legacy',
            'BILL',
            't',
            clock,
            clock,
            '999998',
            '999998',
            '',
            '',
          ]),
          row([
            '999998',
            t.blockedDate,
            t.start,
            t.end,
            'do_not_book',
            0,
            t.program,
            t.tag + '-slot',
            '',
            null,
            '',
            '',
            '',
            '',
            '',
            t.status,
            clock,
            clock,
            '999998',
            '999998',
            '',
            '',
          ]),
        ])
        .join(',')
  );
}
function plan({ sql }) {
  const all = cases();
  owned(
    sql,
    all.map((t) => t.id)
  );
  return all;
}
async function visit({ p, sql, base }, t) {
  const saved = () =>
    sql.rows(
      'SELECT appointment_no,appointment_date,start_time,end_time,status,reason,style,billing,notes,provider_no FROM appointment WHERE demographic_no=? ORDER BY appointment_date',
      [t.id]
    );
  const slot = () =>
    sql.rows(
      "SELECT appointment_date,start_time,end_time,status,program_id FROM appointment WHERE name='do_not_book' AND notes=? AND provider_no='999998'",
      [t.tag + '-slot']
    );
  const before = saved();
  assert.equal(before.length, 1, 'Use a fresh booking');
  const initial = slot();
  assert.deepEqual(initial, [
    [t.blockedDate, t.start + ':00', t.end + ':00', t.status, t.program === null ? null : String(t.program)],
  ]);
  const [year, month, day] = t.dates[0].split('-');
  const target = new URLSearchParams({
    appointment_no: before[0][0],
    provider_no: '999998',
    year,
    month,
    day,
    start_time: '10:00',
    demographic_no: '0',
    dboperation: 'search',
  });
  const res = await p.goto(base + '/appointment/editappointment?' + target);
  assert.equal(res.status(), 200);
  if (env.ROUND_DEBUG)
    console.error(
      t.key,
      await p.title(),
      await p
        .locator('input[name=keyword],select[name=reasonCode],select[name=status],#end_time')
        .evaluateAll((nodes) => nodes.map((n) => [n.name, n.value]))
    );
  await Promise.all([p.waitForNavigation(), p.locator('#repeatButton').click({ timeout: 10000 })]);
  const end = p.locator('#endDate');
  await end.waitFor({ timeout: 10000 });
  const until = t.dates.at(-1);
  // Orient the date widget to the synthetic year. A real day click chooses the end.
  await end.click();
  await end.evaluate((input, until) => input._flatpickr.jumpToDate(new Date(until + 'T12:00:00')), until);
  const dates = p.locator('.flatpickr-calendar.open .flatpickr-day:not(.prevMonthDay):not(.nextMonthDay)');
  await dates.filter({ hasText: new RegExp('^' + Number(until.slice(-2)) + '$') }).click({ timeout: 5000 });
  assert.equal(await end.inputValue(), until.split('-').reverse().join('/'));
  await p.locator('#dateUnit' + t.unit).check();
  await p.locator('select[name=everyNum]').selectOption(t.unit === 'Day' ? '2' : '1');
  if (env.ROUND_DEBUG)
    console.error(
      await p
        .locator('form[name=groupappt]')
        .evaluate((form) =>
          Array.from(new FormData(form)).filter(([k]) =>
            [
              'keyword',
              'status',
              'reasonCode',
              'end_time',
              'start_time',
              'reason',
              'type',
              'urgency',
              'program_id',
              'appointment_date',
            ].includes(k)
          )
        )
    );
  await Promise.all([
    p.waitForNavigation(),
    p.getByRole('button', { name: 'Create repeats', exact: true }).click(),
  ]);
  const message = (await p.locator('#recurrence-result').innerText({ timeout: 10000 })).trim();
  if (env.ROUND_DEBUG) console.error(message);
  const rows = saved();
  const outcome = /Do Not Book/i.test(message)
    ? 'blocked'
    : /^3 appointment\(s\) created/.test(message)
      ? 'created'
      : message.slice(0, 160);
  const expected = [t.blocked ? 'blocked' : 'created', t.blocked ? [t.dates[0]] : t.dates, true, true];
  const observed = [
    outcome,
    rows.map((r) => r[1]),
    rows.every((r) => JSON.stringify(r.slice(2)) === JSON.stringify(before[0].slice(2))),
    JSON.stringify(slot()) === JSON.stringify(initial),
  ];
  check(
    t,
    'decision / dates / patient booking fields / original block',
    expected,
    observed,
    'Block ' +
      t.blockedDate +
      ' ' +
      t.start +
      '-' +
      t.end +
      ', status ' +
      JSON.stringify(t.status) +
      ', program ' +
      t.program
  );
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
