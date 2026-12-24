// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Only on a disposable Ontario demo. See docs/ui-tests/ontario-7277.md.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');
const {createBillingFixture,openAdministration,openAdminFrame} = require('../billing-on-ohip-simulation-report-playwright-checks');

// The manual's worked example (§4.14). Keep all output in the local simulation.
const hin = '9876543217';
let owner;
function prepareBilling() {
  const s = demo();
  owner = createBillingFixture({...s, provider: '999998', cleanup: fn => s.cleanups.push(fn)});
  owner.hin = hin;
  s.sql.execute("UPDATE demographic SET hin=?, ver='ZZ' WHERE demographic_no=?", [hin, s.patient]);
}

const {buildRemittance, uploadMohFile, raRow, assertOwnedRemittance} = require('../billing-on-ra-import-playwright-checks');
const {clickAndAwaitReload} = require('../lib/playwright-ui');

// §5.6 HR4 followed by several HR5 records, including a reversal (position 44).
const services = [
  ['A007A',3470,2137,'A2'], ['A003A',7720,-2137,'A3'], ['A001A',2170,1,'A2'],
  ['K005A',6275,6274,'A2'], ['K017A',4360,4360,''],
];
const paid = services.reduce((sum, row) => sum + row[2], 0);
const money = cents => (cents/100).toFixed(2);
let header, claim, summary;
demo.prepare(async () => {
  prepareBilling();
  const s = demo();
  const {marker,sql,cleanups} = s;
  const name = 'P' + marker.slice(-7).toUpperCase() + '.001';
  const ids = () => sql.rows('SELECT raheader_no FROM raheader WHERE filename=? AND TRIM(payable)=?', [name,marker]).flat().map(Number);
  assert.equal(sql.value('SELECT COUNT(*) FROM raheader WHERE filename=?',[name]),'0');
  cleanups.push(() => {
    for (const id of ids()) {
      assertOwnedRemittance(sql,{id,name,marker,claimIds:owner.headerIds,ohipNo:owner.ohipNo});
      for (const table of ['billing_on_premium','radetail','raheader'])
        sql.execute('DELETE FROM '+table+' WHERE raheader_no=?',[id]);
    }
    assert.deepEqual(ids(),[]);
  });
  const items = services.map(([code,fee]) => ({code,fee:money(fee)}));
  claim = owner.addClaim({tag:'multi', date:'2004-05-12', status:'B', items}).id;
  const parts = services.map(([code,fee,payment,error])=>buildRemittance({owned:owner,marker,
    claims:[{id:claim,code,fee:money(fee),paid:money(Math.abs(payment)),error}]}).text.split('\r\n'));
  const first = parts[0][0];
  const headerLine = first.slice(0,59) + String(paid).padStart(9,'0') + first.slice(68);
  const details = parts.map((lines,i)=>lines[2].slice(0,43)+(services[i][2]<0?'-':' ')+lines[2].slice(44));
  const lines = [headerLine,parts[0][1],...details,parts[0][3],parts[0][5]];
  assert.ok(lines.every(line=>line.length===79));
  const admin = await openAdministration(s);
  const {status} = await uploadMohFile(s,admin,name,lines.join('\r\n')+'\r\n',
    '/servlet/io.github.carlos_emr.DocumentUploadServlet');
  assert.equal(status,200);
  assert.equal(ids().length,1,'Remittance import');
  header = ids()[0];
  const frame = await openAdminFrame(admin,'/billing/CA/ON/ViewGenRA','table');
  const link = raRow(frame,marker).locator('a, button',{hasText:/^Summary$/});
  [summary] = await Promise.all([admin.waitForEvent('popup'),link.click()]);
  await summary.locator('select[name=proNo]').selectOption(owner.ohipNo);
  await clickAndAwaitReload(summary, summary.locator('input[type=submit][value=Generate]'));
  await summary.locator('#ra_table').waitFor();
});

test('5.6 one remittance claim with five lines and signed total', () => {
  const [row] = demo().sql.rows('SELECT records,claims,totalamount,status FROM raheader WHERE raheader_no=?',[header]);
  assert.deepEqual(row, ['1','5',money(paid),'N']);
});
for (const [code,fee,payment,error] of services) {
  test('5.6 signed detail import and reconciliation '+code, async () => {
    const rows = demo().sql.rows('SELECT billing_no,amountclaim,amountpay,error_code FROM radetail WHERE raheader_no=? AND service_code=?',
      [header,code]);
    assert.equal(rows.length,1);
    const [id,requested,received,reason] = rows[0];
    assert.deepEqual([id,Number(requested),Number(received),reason],[claim,fee/100,payment/100,error]);
    const cells = (await summary.locator('#ra_table tbody tr').filter({hasText:code}).locator('td').allInnerTexts()).map(x=>x.trim());
    assert.deepEqual([cells[0],Number(cells[7]),Number(cells[8]),cells[12]],[claim,fee/100,payment/100,error||'**']);
  });
}
test('5.6 offsetting lines and one-cent partial appear once in net payment',async () => {
  assert.equal((await summary.locator('#amountPay').innerText()).trim(),money(paid));
  assert.equal(demo().sql.value('SELECT status FROM billing_on_cheader1 WHERE id=?',[claim]),'B');
});
