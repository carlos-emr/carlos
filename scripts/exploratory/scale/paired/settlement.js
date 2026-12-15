// SPDX-License-Identifier: GPL-2.0-or-later
// Does the presence of an explanation affect settlement independently of
// payment? One new, isolated provider and one simulated remittance.
'use strict';
const { assert, run, record } = require('./local');
const { day, quote } = require('../local');
const { reconcile } = require('./advice');
const marker = 'FAKE-7277-RA-PAID';
const cases = [
  // The third field predicts the default settle action from the DAO.
  // It is not advice on whether an invoice should be written off.
  ['', 3470, 'S'],
  ['33', 3470, 'B'],
  ['W3', 3470, 'B'],
  ['55', 3470, 'S'],
  ['30', 0, 'S'],
  ['35', 0, 'S'],
  ['I2', 0, 'S'],
  ['31', 0, 'B'],
  ['AD', 0, 'B'],
].map(([error, paid, expected], i) => ({
  id: String(745000 + i),
  date: day('2026-07-06', i),
  claimNo: 'QA00074500' + i,
  patient: '731000',
  payer: 'HCP',
  hin: '9000731000',
  items: [{ code: 'A007A', fee: 3470, paid, error }],
  expected,
}));
function setup({ sql }) {
  for (const [table, field] of [
    ['billing_on_cheader1', 'id'],
    ['billing_on_item', 'ch1_id'],
    ['radetail', 'billing_no'],
  ])
    assert.equal(
      sql.value('SELECT COUNT(*) FROM ' + table + ' WHERE ' + field + ' BETWEEN 745000 AND 745008'),
      '0'
    );
  assert.equal(sql.value("SELECT COUNT(*) FROM provider WHERE provider_no='727729' OR ohip_no='960729'"), '0');
  assert.equal(
    sql.value(
      "SELECT COUNT(*) FROM demographic WHERE demographic_no=731000 AND last_name='FAKE-FP731000' AND hin='9000731000'"
    ),
    '1'
  );
  sql.execute(
    "INSERT INTO provider(provider_no,last_name,first_name,provider_type,specialty,sex,ohip_no,billing_no,status,lastUpdateDate) VALUES ('727729','FAKE-RA','Demo','doctor','FAMILY','F','960729','960729','1',NOW())"
  );
  sql.execute(
    'INSERT INTO billing_on_cheader1(id,header_id,hin,ver,dob,pay_program,payee,ref_num,facilty_num,admission_date,man_review,location,demographic_no,provider_no,appointment_no,demographic_name,sex,billing_date,billing_time,total,paid,status,comment1,visittype,provider_ohip_no,creator) VALUES ' +
      cases
        .map(
          ({ id, date }) =>
            '(' +
            id +
            ",0,'9000731000','ZZ','20210603','HCP','P','','',NULL,'','OFF',731000,'727729',0,'FAKE-FP731000,Demo','2'," +
            quote(date) +
            ",'09:00:00',34.70,0,'B'," +
            quote(marker) +
            ",'00','960729','999998')"
        )
        .join(',')
  );
  sql.execute(
    'INSERT INTO billing_on_item(ch1_id,service_code,fee,ser_num,service_date,dx,status) VALUES ' +
      cases.map(({ id, date }) => '(' + id + ",'A007A',34.70,'1'," + quote(date) + ",'250','O')").join(',')
  );
}
const status = (sql) =>
  sql.rows("SELECT id,status FROM billing_on_cheader1 WHERE provider_no='727729' AND comment1=? ORDER BY id", [
    marker,
  ]);
function plan({ sql }) {
  const rows = status(sql);
  assert.deepEqual(
    rows.map((r) => r[0]),
    cases.map((c) => c.id)
  );
  const claims = cases.map((c, i) => ({ ...c, status: rows[i][1] }));
  return [{ key: 'settlement-codes', marker, ohip: '960729', name: 'P7277009.001', date: '20261209', claims }];
}
async function visit(ctx, week) {
  await reconcile(ctx, week);
  const rows = status(ctx.sql);
  assert.deepEqual(
    rows.map((r) => r[0]),
    cases.map((c) => c.id)
  );
  record(
    week.key,
    'settlement',
    cases.map((c) => c.expected),
    rows.map((r) => r[1]),
    cases.map((c) => [c.items[0].error, c.items[0].paid])
  );
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
