// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {before, test} = require('node:test');
const demo = require('./demo-session');

let first, second;
demo.prepare(() => {
  const {sql, cleanups, marker, patient} = demo();
  sql.execute("UPDATE demographic SET phone='+14165550177',phone2='+16475550188' WHERE demographic_no=?", [patient]);
  cleanups.push(() => sql.execute('DELETE FROM appointment WHERE demographic_no=? AND notes=?', [patient, marker]));
  sql.execute(`INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,name,demographic_no,
    program_id,notes,reason,location,resources,type,style,billing,status,createdatetime,updatedatetime,creator,remarks,urgency)
    SELECT '999998',CURDATE()+INTERVAL off DAY,'09:00','09:15',CONCAT(last_name,',',first_name),
    demographic_no,0,?,?,'','','','','','t',NOW(),NOW(),'999998','','' FROM demographic
    CROSS JOIN (SELECT 1 off UNION ALL SELECT 2) days WHERE demographic_no=?`, [marker, marker, patient]);
  [first, second] = sql.rows('SELECT appointment_date FROM appointment WHERE demographic_no=? ORDER BY appointment_date',
    [patient]).flat();
  assert.ok(first && second);
});

for (const status of ['c', 'cS', 'C', 'CS', '', null, 'd', 'dS', 'D', 'DS']) {
  test('Two bookings with first status ' + JSON.stringify(status), async t => {
    const {patient, sql, schedule, marker, visit} = demo();
    sql.execute('UPDATE appointment SET status=? WHERE demographic_no=? AND appointment_date=? AND notes=?',
      [status, patient, first, marker]);
    const deleted = status === 'D';
    const expected = deleted || status?.startsWith('C') ? second : first;
    const master = await visit(t, '/demographic/DemographicEdit?demographic_no=' + patient);
    const next = (await master.locator('body').innerText()).match(/Next Appointment:\s*(\d{4}-\d\d-\d\d)/)?.[1];
    await master.locator('a[href*="DemographicApptHistory"]').first().click();
    await master.locator('tbody tr').filter({hasText: second}).first().waitFor();
    const history = await master.locator('tbody tr').filter({hasText: first}).count() > 0;
    if (status === null || deleted || status?.toLowerCase().startsWith('d')) {
      const [year, month, day] = first.split('-');
      const daySheet = await visit(t, '/provider/providercontrol?year='+year+'&month='+month+'&day='+day+
        '&view=0&displaymode=day&dboperation=searchappointmentday&viewall=0');
      assert.ok((await daySheet.title()).includes('Appointment Access'));
      assert.equal((await daySheet.locator('body').innerText()).toLowerCase().includes(marker.toLowerCase()),
        !deleted, 'Day sheet inclusion');
    }
    const q = schedule.locator('#quickSearch');
    await q.fill('');
    const term = marker + ',';
    const [reply] = await Promise.all([
      schedule.waitForResponse(r => r.url().includes('/demographic/SearchDemographic')
        && new URLSearchParams(r.request().postData()).get('term') === term),
      q.pressSequentially(term, {delay: 25}),
    ]);
    await schedule.keyboard.press('Escape');
    const row = (await reply.json()).find(x => String(x.demographicNo) === patient);
    assert.ok(row && 'nextAppointment' in row, 'Enable workflow_enhance=true on this instance');
    assert.deepEqual({next, history, quick: row.nextAppointment}, {next: expected, history: !deleted, quick: expected});
  });
}

const phones = [
  ['Phone: 416-555-0177', true],
  ['Tel: (416) 555-0177', true],
  ['Ph: 416 555 0177', true],
  ['T: 4165550177', true],
  ['*416-555-0177', true],
  ['416-555-0177*', true],
  ['*416-555-0177*', false],
  ['room 4165550177', false],
  ['4165550177 results', false],
  ['+1 416 555 0177', true],
  ['647-555-0188', true],
  ['Tel: 647-555-0188', true],
  ['416.555.0177', true],
  ['(416) 555–0177', true],
];
for (const [input, expected] of phones) {
  test('Full patient search, phone field ' + input, async t => {
    const {visit, marker} = demo();
    const page = await visit(t, '/demographic/ViewSearch');
    await page.locator('#search_mode').selectOption('search_phone');
    await page.locator('[name=keyword]').first().fill(input);
    await Promise.all([page.waitForNavigation(), page.locator('input[type=submit]').first().click()]);
    const text = (await page.locator('body').innerText()).toLowerCase();
    assert.match(text, /patient search/);
    assert.equal(text.includes(marker.toLowerCase()), expected);
  });
}
