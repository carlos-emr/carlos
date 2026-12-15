// SPDX-License-Identifier: GPL-2.0-or-later
// One synthetic correction per published explanatory code. Keep the original
// submitted family month intact. No import, posting or save in this probe.
'use strict';
const { readFileSync } = require('node:fs');
const path = require('node:path');
const { run, record, assert } = require('./local');
const { quote } = require('../local');
const doc = readFileSync(
  path.join(__dirname, '../../../../docs/billing/external/remittance_advice_explanatory_codes.md'),
  'utf8'
);
const codes = [...doc.matchAll(/^\| ([A-Z0-9]{2}) \| (.+?) \|$/gm)].map((m) => m[1]);
assert.equal(new Set(codes).size, 224);
assert.equal(codes.length, 224);
const cases = codes.map((code, k) => ({ key: 'explanation-' + code, code, id: String(744000 + k) }));
const marker = 'FAKE-7277-RA-CODES';
function setup({ sql }) {
  for (const [table, field] of [
    ['billing_on_cheader1', 'id'],
    ['billing_on_item', 'ch1_id'],
    ['radetail', 'billing_no'],
  ]) {
    assert.equal(
      sql.value('SELECT COUNT(*) FROM ' + table + ' WHERE ' + field + ' BETWEEN 744000 AND 744223'),
      '0'
    );
  }
  assert.equal(sql.value('SELECT COUNT(*) FROM raheader WHERE payable=?', [marker]), '0');
  assert.equal(
    sql.value("SELECT COUNT(*) FROM demographic WHERE demographic_no=743100 AND last_name='FAKE-DATE743100'"),
    '1'
  );
  const ra = sql.value(
    "INSERT INTO raheader(filename,paymentdate,payable,totalamount,records,claims,status,readdate) VALUES ('QA7277Codes.xml','20261201'," +
      quote(marker) +
      ",'0.00','224','224','N','20261201'); SELECT LAST_INSERT_ID()"
  );
  assert.match(ra, /^[1-9]\d*$/);
  sql.execute(
    'INSERT INTO billing_on_cheader1(id,header_id,hin,ver,dob,pay_program,payee,ref_num,facilty_num,admission_date,man_review,location,demographic_no,provider_no,appointment_no,demographic_name,sex,billing_date,billing_time,total,paid,status,comment1,visittype,provider_ohip_no,creator) VALUES ' +
      cases
        .map(
          ({ id }) =>
            '(' +
            id +
            ",0,'','','19560603','HCP','P','','','2026-11-05','','OFF',743100,'999998',0,'FAKE-DATE743100,Fixture','2','2026-11-05','09:00:00',34.70,0,'B'," +
            quote(marker) +
            ",'00','960727','999998')"
        )
        .join(',')
  );
  sql.execute(
    'INSERT INTO billing_on_item(ch1_id,service_code,fee,ser_num,service_date,dx,status) VALUES ' +
      cases.map(({ id }) => '(' + id + ",'A007A',34.70,'1','2026-11-05','250','O')").join(',')
  );
  sql.execute(
    'INSERT INTO radetail(raheader_no,providerohip_no,billing_no,service_code,service_count,hin,amountclaim,amountpay,service_date,error_code,billtype,claim_no) VALUES ' +
      cases
        .map(
          ({ id, code }) =>
            '(' +
            ra +
            ",'960727'," +
            id +
            ",'A007A','01','','34.70','0.00','20261105'," +
            quote(code) +
            ",'HCP','97277" +
            id +
            "')"
        )
        .join(',')
  );
}
function plan({ sql }) {
  assert.deepEqual(
    sql.rows(
      'SELECT h.id,r.error_code FROM billing_on_cheader1 h JOIN radetail r ON h.id=r.billing_no JOIN raheader a ON a.raheader_no=r.raheader_no WHERE h.comment1=? AND a.payable=? ORDER BY h.id',
      [marker, marker]
    ),
    cases.map((t) => [t.id, t.code])
  );
  const dict = new Map(sql.rows('SELECT code,description FROM billing_on_errorCode'));
  return cases.map((t) => ({ ...t, lookup: dict.get(t.code) }));
}
async function visit({ base, p, legacy }, { key, code, id, lookup }) {
  const res = await p.goto(
    base +
      '/billing/CA/ON/' +
      (legacy ? 'billingONCorrection.jsp' : 'BillingONCorrection') +
      '?billing_no=' +
      id +
      '&claim_no='
  );
  assert.equal(res.status(), 200);
  assert.equal(await p.locator('[name=xml_billing_no]').inputValue(), id);
  const cells = await p
    .locator('table tr th:first-child > b:only-child')
    .evaluateAll(
      (nodes, code) =>
        nodes
          .filter((b) => b.innerText.trim() === code && b.closest('tr').cells.length === 2)
          .map((b) => b.closest('tr').cells[1].innerText.trim()),
      code
    );
  assert.equal(cells.length, 1, code);
  const description = cells[0];
  const normalize = (s) => s.replace(/\s+/g, ' ').trim();
  const state = !description || description === 'Unknown' ? 'missing' : 'described';
  record(key, 'dictionary', 'described', state, {
    text: description,
    lookup: lookup === undefined ? 'absent' : normalize(description) === normalize(lookup) ? 'matches' : 'differs',
  });
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
