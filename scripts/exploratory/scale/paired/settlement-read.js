// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { assert, run, record } = require('./local');
const { cases } = require('./settlement');
const { readCorrection } = require('./accounts');
function plan() {
  return cases.map((c) => ({ ...c, key: 'paid-check-' + (c.items[0].error || 'blank') }));
}
async function visit({ sql, p, legacy, base }, job) {
  const [[status, flag, paid, code]] = sql.rows(
    "SELECT h.status,i.status,r.amountpay,r.error_code FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id=h.id JOIN radetail r ON r.billing_no=h.id JOIN raheader a ON a.raheader_no=r.raheader_no WHERE h.id=? AND h.comment1='FAKE-7277-RA-PAID' AND a.status='S'",
    [job.id]
  );
  const res = await p.goto(
    base +
      '/billing/CA/ON/' +
      (legacy ? 'billingONCorrection.jsp' : 'BillingONCorrection') +
      '?billing_no=' +
      job.id +
      '&claim_no='
  );
  assert.equal(res.status(), 200);
  const info = await readCorrection(p);
  assert.equal(info.id, job.id);
  assert.equal(info.date, job.date);
  const item = job.items[0];
  record(
    job.key,
    'paid-correction',
    [job.expected, job.expected, 'O', item.paid, item.error, item.error ? [item.error] : [], true],
    [
      status,
      info.status,
      flag,
      Math.round(Number(paid) * 100),
      code,
      info.shown.map((pair) => pair[0]),
      info.claim === job.claimNo,
    ],
    info.shown
  );
}
if (require.main === module) run({ plan, visit });
module.exports = { plan };
