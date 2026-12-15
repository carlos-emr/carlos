// SPDX-License-Identifier: GPL-2.0-or-later
'use strict';
const lib = require('../local');
const { env, assert, quote } = lib;
const h = require('../../../lib/playwright-harness');
function run(test) {
  assert.equal(env.QA_7277_FOLLOW, 'yes');
  // The search popup has a fixed window name, and Rx state is shared by login.
  env.SCALE_LANES ||= '1';
  assert.equal(env.SCALE_LANES, '1');
  assert.equal(h.readConfig().mysql.database || 'carlos', 'carlos');
  lib.run(test).catch((e) => {
    console.error(e.stack.slice(0, 750));
    process.exitCode = 2;
  });
}
function seedPatients(sql, rows) {
  const ids = rows.map((r) => r.id);
  assert.ok(ids.every((id) => Number.isInteger(id) && id >= 751000 && id <= 751999));
  assert.equal(new Set(ids).size, ids.length);
  for (const [table, col] of [
    ['demographic', 'demographic_no'],
    ['drugs', 'demographic_no'],
    ['casemgmt_note', 'demographic_no'],
    ['appointment', 'demographic_no'],
  ]) {
    assert.equal(
      sql.value('SELECT count(*) FROM ' + table + ' WHERE ' + col + ' IN (' + ids.join(',') + ')'),
      '0',
      'Occupied ' + table
    );
  }
  sql.execute(
    'INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver,middleNames,pref_name,lastUpdateUser,address,city,postal,phone,phone2,email,chart_no,family_doctor,patient_status_date,date_joined) VALUES ' +
      rows
        .map(
          (r) =>
            '(' +
            [
              r.id,
              'FAKE-FU' + r.id,
              'Sample',
              '1970',
              '04',
              '12',
              'F',
              r.status || 'AC',
              '999998',
              'ON',
              'ON',
              'NR',
              '2026-01-04',
              '',
              '',
              '',
              '',
              '999998',
              '',
              '',
              '',
              r.phone || '',
              r.phone2 || '',
              '',
              'FU' + r.id,
              '',
              '2026-01-04',
              '2026-01-04',
            ]
              .map(quote)
              .join(',') +
            ')'
        )
        .join(',')
  );
}
function owned(sql, ids) {
  assert.ok(ids.every((id) => Number.isInteger(id) && id >= 751000 && id <= 751999));
  assert.equal(
    sql.value(
      'SELECT count(*) FROM demographic WHERE demographic_no IN (' +
        ids.join(',') +
        ") AND last_name=CONCAT('FAKE-FU',demographic_no) AND chart_no=CONCAT('FU',demographic_no)"
    ),
    String(ids.length)
  );
}
function check(t, metric, want, got, detail) {
  const json = (x) => JSON.stringify(x);
  lib.record(t.key, t.key.split('-')[0], metric, json(want), json(got), detail);
}
module.exports = { ...lib, h, run, owned, seedPatients, check };
