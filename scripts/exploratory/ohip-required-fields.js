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
let page, id, day, prior, submitted = false;
demo.prepare(async () => {
  prepareBilling();
  const {sql, context, config} = demo();
  [[day, , prior]] = sql.rows('SELECT CURDATE(),CURDATE()+INTERVAL 1 DAY,CURDATE()-INTERVAL 1 DAY');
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


// Read every explicit Yes in §4.10, pages 40–63. The fixed-width table also
// contains one duplicate H985A, two B/C pairs and one unknown referral cell.
// Exercise a single stored header per group. Every line needs the omitted field.
// A flagged group needs investigation per line before inferring individual coverage.
const {execFileSync}=require('node:child_process');
const {readFileSync}=require('node:fs');
const {createHash}=require('node:crypto');
const pdf=require('node:path').resolve(__dirname,'../../docs/billing/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf');
assert.equal(createHash('sha256').update(readFileSync(pdf)).digest('hex'),
  '549033700d20e3a5c083d5652fc4fe87580371bac8646f8617d9a355bb73f8a7');
const table=execFileSync('pdftotext',['-layout','-f','40','-l','63',pdf,'-'],{encoding:'utf8'});
const rules=new Map();
for (const match of table.matchAll(/^\s*([A-Z]\d{3}[ABC](?:\/C)?)\s+(Yes|No|\?)\s+(Yes|No)\s+(Yes|No)\s*$/gm)) {
  const [,key,...columns]=match;
  for (const code of key.endsWith('/C')?[key.slice(0,5),key.slice(0,4)+'C']:[key]) {
    if (rules.has(code)) assert.deepEqual(rules.get(code),columns);
    rules.set(code,columns);
  }
}
assert.equal(rules.size,885);
const singles=[['A005A','A330A'],['C002A','W001A','H001A','Z777A'],['C002A','W010A']];
for (const [index,label] of ['referral','master','admission'].entries()) {
  const codes=[...rules].filter(([code,columns])=>columns[index]==='Yes' && !singles[index].includes(code)).map(([code])=>code);
  console.log(label,codes.length);
  for (let offset=0;offset<codes.length;offset+=8) {
    const services=codes.slice(offset,offset+8);
    test('4.10 missing '+label+' for '+services.join(' '),async()=>{
      const {sql,patient}=demo();
      const values=services.map(()=>"(?, 'HE','T',?,'34.70','1',?,'250','','','O')");
      sql.transaction([
        {query:`UPDATE billing_on_cheader1 SET ref_num=?,facilty_num=?,admission_date=?,location='OFF',total=?
          WHERE id=? AND demographic_no=?`,parameters:[index===0?'':'123456',index===1?'':'3866',
            index===2?'':prior,(services.length*34.70).toFixed(2),id,patient]},
        {query:'DELETE FROM billing_on_item WHERE ch1_id=?',parameters:[id]},
        {query:`INSERT INTO billing_on_item(ch1_id,transc_id,rec_id,service_code,fee,ser_num,service_date,dx,dx1,dx2,status)
          VALUES `+values.join(','),parameters:services.flatMap(code=>[id,code,day])}
      ]);
      if (!submitted) {
        await Promise.all([page.waitForNavigation(),page.locator('#serviceform button[type=submit]').click()]);
        submitted=true;
      } else assert.equal((await page.reload()).status(),200);
      const body=(await page.locator('body').innerText()).replace(/\s+/g,' ');
      for (const code of services) assert.ok(body.includes(code),'Missing service '+code);
      const verdict=/\bPass\b/i.test(body) && /0 ERROR/.test(body)?'pass'
        : /FAIL|Please correct the errors/i.test(body)?'flag':'unknown';
      assert.equal(verdict,'flag','Simulation verdict for missing '+label);
    });
  }
}
