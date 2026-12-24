// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Only on a disposable Ontario demo. See docs/ui-tests/ontario-7277.md.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');
const {createBillingFixture} = require('../billing-on-ohip-simulation-report-playwright-checks');

// The manual's worked example (§4.14). Keep all output in the local simulation.
const hin = '9876543217';
let owner;
function prepareBilling() {
  const s = demo();
  owner = createBillingFixture({...s, provider: '999998', cleanup: fn => s.cleanups.push(fn)});
  owner.hin = hin;
  s.sql.execute("UPDATE demographic SET hin=?, ver='ZZ' WHERE demographic_no=?", [hin, s.patient]);
}

// Each case models an already stored claim. A red case means a mismatch between
// the v6.2 rule and the visible simulation verdict. No batch is generated.
let page, id, day, tomorrow, prior, submitted = false;
demo.prepare(async () => {
  prepareBilling();
  const {sql, context, config} = demo();
  [[day, tomorrow, prior]] = sql.rows('SELECT CURDATE(),CURDATE()+INTERVAL 1 DAY,CURDATE()-INTERVAL 1 DAY');
  id = owner.addClaim({tag: 'simulation', date: day, status: 'O', items: [{code: 'A007A', fee: '34.70'}]}).id;
  page = await context.newPage();
  await page.goto(config.baseUrl + '/billing/CA/ON/ViewBillingOHIPsimulation');
  await page.locator('[name=providers]').selectOption(owner.providerNo);
  for (const selector of ['#xml_vdate','#xml_appointment_date']) {
    await page.locator(selector).fill(day);
    await page.locator('h3').first().click();
    assert.equal(await page.locator(selector).inputValue(), day);
  }
});

function check(section, label, expected, patch) {
  test('OHIP ' + section + ' ' + label + ' expects ' + expected, async () => {
    const {sql, patient} = demo();
    const v = {card: hin, ver: 'ZZ', payer: 'HCP', payee: 'P', master: '3866', admission: prior, ref: '123456',
      visit:'00', lab: '', review: '', sli: 'OFF', dx: '250', units: '1', fee: '34.70', code: 'A007A', date: day, ...patch};
    const status = v.payer === 'WCB' ? 'W' : 'O';
    sql.transaction([
      {query: 'UPDATE demographic SET hin=?,ver=? WHERE demographic_no=?',
        parameters: [v.card, v.ver, patient]},
      {query: `UPDATE billing_on_cheader1 SET hin=?,ver=?,pay_program=?,payee=?,ref_num=?,facilty_num=?,
        admission_date=?,ref_lab_num=?,man_review=?,location=?,status=?,total=?,visittype=? WHERE id=? AND demographic_no=?`,
        parameters: [v.card,v.ver,v.payer,v.payee,v.ref,v.master,v.admission,v.lab,v.review,v.sli,status,v.fee,v.visit,id,patient]},
      {query: 'UPDATE billing_on_item SET service_code=?,fee=?,ser_num=?,service_date=?,dx=?,status=? WHERE ch1_id=?',
        parameters: [v.code,v.fee,v.units,v.date === 'future' ? tomorrow : v.date,v.dx,status,id]},
    ]);
    if (!submitted) {
      await Promise.all([page.waitForNavigation(), page.locator('#serviceform button[type=submit]').click()]);
      submitted = true;
    } else {
      assert.equal((await page.reload()).status(), 200);
    }
    const text = (await page.locator('body').innerText()).replace(/\s+/g,' ');
    assert.ok(/1 RECORDS? PROCESSED/.test(text), 'Expected exactly one processed item');
    assert.ok(text.includes(v.code), 'Report did not include the selected service');
    assert.equal(sql.value('SELECT status FROM billing_on_cheader1 WHERE id=?', [id]), status);
    const verdict = /\bPass\b/i.test(text) && /0 ERROR/.test(text) ? 'pass'
      : /FAIL|Please correct the errors/i.test(text) ? 'flag' : 'unknown';
    assert.equal(verdict, expected, 'Simulation verdict');
  });
}
const accept = (s, l, p) => check(s, l, 'pass', p);
const flag = (s, l, p) => check(s, l, 'flag', p);

accept('4.14', 'worked example', {});
for (let i = 0; i < 10; i++) {
  const card = hin.slice(0,i) + (Number(hin[i])+1)%10 + hin.slice(i+1);
  flag('4.14', 'changed digit ' + (i+1), {card});
}
flag('4.7', 'short card', {card: hin.slice(1)});
flag('4.7', 'non-numeric card', {card: 'X'+hin.slice(1)});
for (const ver of ['A','ZZ']) accept('4.7', 'alphabetic version length '+ver.length, {ver});
for (const ver of ['##','12','Z2']) flag('4.7', 'version '+ver, {ver});
for (const review of ['Y','']) accept('4.7', 'manual review '+(review||'blank'), {review});
for (const review of ['N','1']) flag('4.7', 'manual review '+review, {review});
for (const ref of ['12345','ABCDEF']) flag('4.7', 'referral '+ref, {ref});
for (const sli of ['HDS','HED','HIP','HOP','HRP','RTF','IHF','OFF','OTN','PDF','3821']) {
  accept('4.13', 'location '+sli, {sli});
  if (['HDS','HED','HIP','HOP','HRP','RTF'].includes(sli))
    flag('4.7', sli+' missing master', {sli,master:''});
  if (['HIP','RTF'].includes(sli)) flag('4.7', sli+' missing admission', {sli,admission:''});
}
for (const sli of ['ZZZ','HI','H0P','123']) flag('4.13', 'location '+sli, {sli});
for (const payer of ['HCP','WCB']) {
  for (const payee of ['P','S','X']) {
    const ok = payee==='P'||(payer==='HCP' && payee==='S');
    (ok ? accept : flag)('4.16', payer+' payee '+payee, {payer,payee});
  }
}
for (const code of ['T101A','V302A']) flag('4.17', 'WSIB excluded '+code, {code,payer:'WCB'});
for (const [units, fee, ok] of [['1','5000.00',true],['1','5000.01',false],['2','34.70',true],
  ['3','34.70',false],['3','34.71',true],['99','49.50',true],['99','49.51',false],['0','0.00',false]]) {
  (ok ? accept : flag)('4.7', units+' services for '+fee, {units, fee});
}
flag('4.7', 'service later than batch', {date:'future'});
flag('4.7', 'admission after service', {sli:'HIP', admission:'2099-01-01'});
flag('4.7', 'invalid leap day', {sli:'HIP', admission:'2025-02-29'});
accept('4.7', 'valid leap day', {sli:'HIP', admission:'2024-02-29'});
for (const code of ['A005A','A330A']) flag('4.10', code+' missing referral', {code, ref:''});
for (const code of ['C002A','W001A','H001A','T101A','Z777A']) flag('4.10', code+' missing master', {code,master:''});
for (const code of ['C002A','W010A']) flag('4.10', code+' missing admission', {code,admission:''});
for (const code of ['A007A','B990A','C002A','D001A','E077A','E102A','E359A','F001A','G390A','G400A',
  'G402A','G423A','G800A','H002A','K005A','M001A','N001A','P009A','R001A','S001A','T100A','U021A',
  'U236A','V302A','V409A','W001A','Z777A']) flag('4.9', code+' missing diagnosis', {code,dx:''});
for (const code of ['A330A','A998A','C101A','C110A','H001A','K017A','K056A','P001A','W010A'])
  accept('4.9', code+' diagnosis exception', {code,dx:''});
for (const code of ['C983B','C985C','E101B','E005C','G176B','J100C','J399B','P015C','X001B','Y602C','Z431B'])
  accept('4.11', code+' single-unit exception', {code});
for (const code of ['R110B','R110C','S318B','S318C']) flag('4.11', code+' single unit', {code});

for (const code of ['G104A','G111A','J102B','J602B','X182B','X183B','X184B']) {
  flag('4.13', 'A7 technical fee with HIP '+code, {code,sli:'HIP'});
  accept('4.13', 'A7 technical fee with HOP '+code, {code,sli:'HOP'});
}
for (const code of ['J102C','J103C','J301C']) {
  flag('4.13', 'diagnostic SLI absent '+code, {code,sli:''});
  accept('4.13', 'diagnostic SLI present '+code, {code,sli:'HIP'});
}
for (const code of ['A00XA','A007D','I007A','O007A','7007A']) flag('4.7','invalid format '+code,{code});
for (const dx of ['2','25']) flag('4.7','short diagnosis '+dx,{dx});
for (const [code,lab] of [['L700A','1234'],['L100B','1234'],['L100A','ABCD']])
  flag('4.7', 'referred laboratory '+code+' '+lab,{code,lab});

// §4.7, pp. 24–27. Four numeric characters remain acceptable for
// non-hospital diagnostic services. A hospital visit changes that rule.
for (const code of ['J103C','J301C','J102C']) {
  accept('4.7',code+' office diagnostic numeric location',{code,visit:'00',sli:'3821'});
  flag('4.7',code+' hospital diagnostic numeric location',{code,visit:'02',sli:'3821'});
  flag('4.7',code+' hospital diagnostic unknown three letters',{code,visit:'02',sli:'XYZ'});
  accept('4.7',code+' hospital diagnostic valid location',{code,visit:'02',sli:'HIP'});
}
for (const code of ['C002A','H001A','W001A']) {
  const visit=code.startsWith('W')?'04':'02';
  const sli=visit==='04'?'RTF':'HIP';
  flag('4.10',code+' institutional visit missing facility',{code,visit,sli,master:''});
  accept('4.10',code+' institutional visit with facility',{code,visit,sli});
}
