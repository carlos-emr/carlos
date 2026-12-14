// SPDX-License-Identifier: GPL-2.0-or-later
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

let master;
const field = (page, name) => page.locator('[name="' + name + '"]').first();
const button = (page, name) => page.getByRole('button',{name,exact:true});
demo.prepare(async () => {
  prepareBilling();
  const {patient, context, config, sql, cleanups} = demo();
  cleanups.push(() => {
    const ids = sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=? AND provider_no=?',
      [patient,owner.providerNo]).flat();
    for (const id of ids) {
      sql.execute('DELETE FROM billing_on_transaction WHERE ch1_id=?', [id]);
      owner.headerIds.push(id);
    }
  });
  master = await context.newPage();
  await master.goto(config.baseUrl+'/demographic/DemographicEdit?demographic_no='+patient);
});

async function invoice(t, {sli='OFF', code='A005A', pay='ODP', manual=false, units='1', ref='123456'}={}) {
  const [p] = await Promise.all([master.waitForEvent('popup'), master.locator('a[href*="billRegion=ON"]').first().click()]);
  t.after(() => p.close());
  const physician = field(p,'xml_provider');
  await physician.waitFor();
  const value = await physician.locator('option').evaluateAll((es,no) =>
    es.find(e => e.value.split('|')[0] === no)?.value,owner.providerNo);
  assert.ok(value,'Owned provider must be listed');
  await physician.selectOption(value);
  if (pay === 'WCB') await field(p,'xml_billtype').selectOption({index:1});
  await field(p,'xml_slicode').selectOption(sli);
  await field(p,'m_review').setChecked(manual);
  for (const [name,v] of Object.entries({serviceCode0:code,serviceUnit0:units,dxCode:'250',dxCode1:'401',
    dxCode2:'493',referralCode:ref,referralDocName:ref ? 'FAKE-QA' : ''})) await field(p,name).fill(v);
  await p.keyboard.press('Escape');
  return p;
}

async function review(p) {
  await Promise.all([p.waitForNavigation(), p.locator('#titlesearch input[name=submit][type=submit]').click()]);
  await button(p,'Back to Edit').waitFor();
}

async function back(p) {
  await Promise.all([p.waitForNavigation(), button(p,'Back to Edit').click()]);
  await field(p,'xml_provider').waitFor();
}

async function save(p) {
  const {sql, patient} = demo();
  const rows = () => sql.rows(`SELECT h.id,h.ref_num,h.location,h.pay_program,h.man_review,i.service_code,
    i.ser_num,i.dx,i.dx1,i.dx2,i.fee,h.total FROM billing_on_cheader1 h JOIN billing_on_item i ON h.id=i.ch1_id
    WHERE h.demographic_no=? AND h.provider_no=? ORDER BY h.id DESC, i.id`, [patient,owner.providerNo]);
  const before = rows();
  const [answer] = await Promise.all([p.waitForResponse(r=>r.request().method()==='POST'
    && new URL(r.url()).pathname.endsWith('/billing/CA/ON/BillingONSave')),button(p,'Save').click()]);
  assert.ok(answer.status() < 400);
  const after = rows();
  assert.equal(after.length, before.length+1, 'Exactly one additional stored item');
  assert.ok(!before.some(row => row[0]===after[0][0]));
  return after[0].slice(1).map(x => x ?? '');
}

// The existing issue-7141 test concerns the separate Hospital Billing shortcut.
// This path uses ordinary Create Invoice and the standard physician review page.
for (const sli of ['HDS','HED','HIP','HOP','HRP','IHF','OFF','OTN','PDF','RTF']) {
  test('4.13 Create Invoice review displays '+sli, async t => {
    const p = await invoice(t,{sli});
    await review(p);
    assert.equal(await field(p,'xml_slicode').inputValue(),sli);
    const displayed = await p.locator('tr').filter({hasText:'SLI Code'}).last().innerText();
    assert.ok(displayed.includes(sli),'Selected SLI absent from visible review');
  });
}

for (const code of ['A005A','A330A','A007A']) {
  test('4.10 keep referring doctor through Back to Edit and save '+code, async t => {
    const p = await invoice(t,{code,sli:'OTN',manual:true});
    await review(p);
    assert.match(await p.locator('body').innerText(), /123456/);
    await back(p);
    const ref = await field(p,'referralCode').inputValue();
    const name = await field(p,'referralDocName').inputValue();
    await field(p,'serviceUnit0').fill('2');
    await review(p);
    const [stored,location,program,flag,service,count,dx,dx1,dx2] = await save(p);
    assert.deepEqual([location,program,flag,service,count,dx,dx1,dx2],['OTN','HCP','Y',code,'2','250','401','493']);
    assert.deepEqual([ref,name,stored],['123456','FAKE-QA','123456']);
  });
}

for (const [sli,code,pay,manual] of [['OFF','A001A','ODP',true],['OTN','K005A','ODP',false],['HED','A003A','WCB',true]]) {
  test('4.7 direct Save preserves '+sli+' and three diagnoses for '+pay, async t => {
    const p = await invoice(t,{sli,code,pay,manual,units:'2'});
    await review(p);
    const [ref,location,program,flag,service,count,dx,dx1,dx2,fee,total] = await save(p);
    assert.deepEqual([ref,location,program,flag,service,count,dx,dx1,dx2,Number(fee)],
      ['123456',sli,pay==='ODP'?'HCP':pay,manual?'Y':'',code,'2','250','401','493',Number(total)]);
  });
}

for (const [code,pay] of [['T101A','WCB'],['V302A','WCB'],['A007A','ODP'],['G400A','ODP']]) {
  test('Review flags '+(pay==='WCB'?'WSIB exclusion ':'missing diagnosis ')+code, async t => {
    const p = await invoice(t,{code,pay});
    if (pay==='ODP') for (const name of ['dxCode','dxCode1','dxCode2']) await field(p,name).fill('');
    const dialogs = [];
    p.on('dialog', async d => { dialogs.push(d.message()); await d.dismiss(); });
    await p.locator('#titlesearch input[name=submit][type=submit]').click();
    if (!dialogs.length) await p.locator('body').waitFor();
    const warning = dialogs.join(' ')+' '+(await p.locator('body').innerText());
    assert.ok(dialogs.length || /Billing Confirmation/i.test(warning), 'Expected review or explicit validation');
    const hasReason = pay==='WCB' ? /cannot bill|excluded|not (?:allowed|eligible)|not billable/i.test(warning)
      : /missing (?:dx|diagnos)|diagnos\w* code (?:required|is required)|enter a diagnostic/i.test(warning);
    assert.ok(hasReason || (dialogs.some(d=>/diagnostic code/i.test(d)) && pay==='ODP'),'No specific warning before review');
  });
}

for (const code of ['J102C','J103C','J301C','G104A','G111A','X182B']) {
  test('4.13 typed '+code+' needs a specific SLI, not the default', async t => {
    const p = await invoice(t,{sli:'3821',code});
    const messages = [];
    p.on('dialog',async d=>{messages.push(d.message());await d.dismiss();});
    await p.locator('#titlesearch input[name=submit][type=submit]').click();
    if (!messages.length) await p.locator('body').waitFor();
    const text = (await p.locator('body').innerText()).replace(/\s+/g,' ');
    assert.ok(messages.length || text.includes(code),'Expected code on review or an explicit alert');
    assert.ok(messages.some(d=>/SLI|location indicator/i.test(d)) || /requires? an? SLI/i.test(text),
      'Typed code reached review without the missing-SLI warning');
  });
}

for (const code of ['S197A','S266A']) {
  test('4.7 review warns before a single fee larger than 500000 cents '+code, async t => {
    const p = await invoice(t,{code});
    await review(p);
    const total = Number(await field(p,'total').inputValue());
    assert.ok(Number.isFinite(total) && total > 0, 'Expected a priced review');
    const body = await p.locator('body').innerText();
    assert.ok(total<=5000 || !(await button(p,'Save').isVisible()) || /exceed|too large|maximum fee/i.test(body),
      'Review offers Save without a fee limit warning');
  });
}
