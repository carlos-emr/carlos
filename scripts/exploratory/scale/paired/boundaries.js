// SPDX-License-Identifier: GPL-2.0-or-later
// On the run date, both clocks agree. Keep the background screening recent
// so OSCAR's wall-clock due calculation cannot confound the exclusion check.
'use strict';
const { assert, run } = require('./local');
const { day, quote } = require('../local');
const { visit } = require('./recall');
const anchor = '2026-12-14';
const types = ['PAP', 'Mammogram', 'FOBT', 'Flu'];
const ids = Array.from({ length: 12 }, (_, k) => String(743100 + k));
const name = 'QA7277-paired-today';
const future = day(anchor, 1);
function setup({ sql }) {
  for (const table of ['demographic', 'preventions'])
    assert.equal(
      sql.value('SELECT COUNT(*) FROM ' + table + ' WHERE demographic_no BETWEEN 743100 AND 743111'),
      '0'
    );
  assert.equal(sql.value('SELECT COUNT(*) FROM demographicQueryFavourites WHERE queryName=?', [name]), '0');
  const rows = [];
  for (const [k, id] of ids.entries()) {
    sql.execute(
      "INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver,middleNames,pref_name,lastUpdateUser,address,city,postal,phone,phone2,email,chart_no,family_doctor,patient_status_date,date_joined) VALUES (?,?,'Fixture','1956','06','03','F','AC','999998','ON','ON','NR',NOW(),'','','','','999998','','','','','','',?,'',CURDATE(),CURDATE())",
      [id, 'FAKE-DATE' + id, 'QA' + id]
    );
    const add = (code, date, status = 0, deleted = 0) =>
      rows.push(
        '(' +
          id +
          ',NOW(),' +
          quote(date + ' 14:15:00') +
          ",'999998','Fixture'," +
          quote(code) +
          ',' +
          deleted +
          ',' +
          status +
          ',0,NOW())'
      );
    for (const code of ['PAP', 'MAM', 'FOBT']) {
      add(code, day(anchor, -30));
      if (k === 1 || k === 2) add(code, future, 2, k === 2 ? 1 : 0);
      if (k === 3) add(code, future, 1);
      if (k === 4) add(code, day(anchor, -1), 2);
      if (k === 11) add(code, future);
    }
    add(k % 2 ? 'Inf' : 'Flu', day(anchor, -30));
    if (k === 5 || k === 9 || k === 10) add('COLONOSCOPY', future, k === 9 ? 1 : 0, k === 10 ? 1 : 0);
    if (k >= 6 && k <= 8) add('COLONOSCOPY', day('2016-12-14', k - 7));
  }
  sql.execute(
    'INSERT INTO preventions(demographic_no,creation_date,prevention_date,provider_no,provider_name,prevention_type,deleted,refused,never,lastUpdateDate) VALUES ' +
      rows.join(',')
  );
  sql.execute('INSERT INTO demographicQueryFavourites(queryName,archived,demoIds,selects) VALUES (?,1,?,?)', [
    name,
    ids.join(','),
    '<root><item value="demographic_no"/></root>',
  ]);
}
function cases(query) {
  return types.flatMap((type) =>
    [-1, 0, 1].map((delta) => {
      const asOf = day(anchor, delta);
      const expected = ids.map((_, k) => {
        if (type === 'Flu') return 'up to date';
        if (k === 4 || (k === 1 && delta === 1)) return 'ineligible';
        if (k === 3 && delta === 1) return 'refused';
        if (type === 'FOBT' && ((k === 5 && delta === 1) || (k >= 6 && k <= 8 && k - 7 > delta)))
          return 'ineligible';
        return 'up to date';
      });
      return { key: 'calendar-' + type + '-' + asOf, asOf, type, query, expected, ids };
    })
  );
}
function plan({ sql }) {
  const query = sql.value('SELECT favId FROM demographicQueryFavourites WHERE queryName=?', [name]);
  assert.match(query, /^\d+$/);
  return cases(query);
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
