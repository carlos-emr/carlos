// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Only on a disposable Ontario demo. See docs/ui-tests/ontario-7277.md.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');

const path = '/encounter/oscarMeasurements/ViewTemplateFlowSheet';
const field = (page, name) => page.locator('[name="'+name+'"]');
async function follow(page, link) {
  await Promise.all([page.waitForNavigation({waitUntil:'load'}),link.click()]);
}
function ownReadings() {
  const {sql,cleanups,patient} = demo();
  cleanups.push(()=>sql.execute('DELETE FROM measurements WHERE demographicNo=?',[patient]));
}

// Verify which notes reach the paper when rows and dates are limited.
const pairs={
  ASTH:['AACP','ANR'],COPD:['BMI','02'],chf:['BP','SCR'],
  diab2:['FTLS','NRTF'],diab3:['NRTF','FTLS'],hyptension:['BP','FBS']
};
const examples={
  AACP:['Provided','Reviewed'],ANR:['2','3'],BMI:['25','23'],'02':['95','96'],
  BP:['110/70','112/72'],SCR:['92','93'],FTLS:['Yes','No'],NRTF:['No','Yes'],FBS:['4.7','5']
};
const note=(type,i)=>'Observation '+type+' visit '+i;
demo.prepare(()=>{
  ownReadings();
  const {sql,patient}=demo();
  const rows=Object.entries(examples).flatMap(([type,pair])=>pair.map((v,i)=>
    [type,patient,v,note(type,i),'2025-07-0'+(i+1)+' 12:30']));
  sql.execute(`INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
    VALUES `+rows.map(()=>"(?,?,'999998',?,'',?,?,NOW())").join(','),rows.flat());
});
for (const [sheet,[target,other]] of Object.entries(pairs)) {
  const open = t=>demo().visit(t,path+'?demographic_no='+demo().patient+'&template='+sheet);
  test(sheet+' Last Only excludes older comments',async t=>{
    const p=await open(t);
    await follow(p,p.getByText('Last Only',{exact:true}).first());
    const body=await p.locator('body').innerText();
    assert.ok(body.includes(note(target,1)));
    assert.ok(!body.includes(note(target,0)),'Hidden reading left a comment');
  });
  for (const checked of [false,true]) {
    test(sheet+' Custom Print one '+target+' comments '+(checked?'on':'off'),async t=>{
      const p=await open(t);
      await follow(p,p.getByText('Custom Print',{exact:true}).first());
      await p.locator('label[for="printHP'+target+'"]').click();
      await field(p,'printStyle'+target).selectOption('num');
      await field(p,'numEle'+target).fill('1');
      if (checked) await p.locator('label[for=print-comments-chk]').click();
      assert.equal(await p.locator('#print-comments-chk').isChecked(),checked);
      assert.equal(await p.locator('#printHP'+other).isChecked(),false);
      await follow(p,p.locator('button.preview'));
      await p.emulateMedia({media:'print'});
      const cards=p.locator('.preventionProcedure:visible');
      assert.equal(await cards.count(),1);
      assert.ok((await cards.first().innerText()).includes(examples[target][1]));
      const comments=(await p.locator('#comments-list:visible li').allInnerTexts()).map(s=>s.trim());
      assert.deepEqual(comments,checked?[note(target,1)]:[]);
    });
  }
}
