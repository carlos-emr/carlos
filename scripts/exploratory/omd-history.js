// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Only on a disposable Ontario demo. See docs/ui-tests/ontario-7277.md.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');

const path = '/encounter/oscarMeasurements/ViewTemplateFlowSheet';
const field = (page, name) => page.locator('[name="'+name+'"]');
async function popup(page, trigger) {
  const [entry] = await Promise.all([page.waitForEvent('popup'),trigger.click()]);
  await entry.locator('#measurementForm').waitFor();
  return entry;
}
async function follow(page, link) {
  await Promise.all([page.waitForNavigation({waitUntil:'load'}),link.click()]);
}
const reading = (p,id) => p.locator('.preventionProcedure[onclick*="&id='+id+'&"] p').first();
function ownReadings() {
  const {sql,cleanups,patient} = demo();
  cleanups.push(()=>sql.execute('DELETE FROM measurements WHERE demographicNo=?',[patient]));
}

// DE16.066 and DE16.098 as described in #3892, #3893 and #3900.
// Use observation times deliberately out of insertion order. Include a leap day.
const history = {
  AACP:['No','Provided','Revised','Reviewed','Provided'],
  FTLS:['NA','Yes','No','NA','Yes'],
  NRTF:['Yes','No','NA','Yes','No'],
  BMI:['28','24.3','21.5','22.6','23.4'],
  BP:['152/81','135/80','120/79','139/80','115/77']
};
const dates=['2024-02-28 23:59','2024-02-29 00:00','2024-02-29 12:34','2024-02-29 23:59','2024-03-01 00:00'];
const ids={};
const variants={ASTH:['AACP'],COPD:['BMI'],chf:['BP'],diab2:['FTLS','NRTF'],diab3:['FTLS','NRTF'],hyptension:['BP']};
demo.prepare(()=>{
  ownReadings();
  const {sql,patient}=demo();
  const values=[];
  for (const [type,list] of Object.entries(history)) {
    for (const i of [4,3,1,0,2]) {
      values.push([type,patient,list[i],type==='AACP'?(i?'Provided/Revised/Reviewed':'Yes/No'):type==='BP'?'sitting position':'Normal',type+i,dates[i]]);
    }
  }
  sql.execute(`INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
    VALUES `+values.map(()=>"(?,?,'999998',?,?,?,?,NOW())").join(','),values.flat());
  Object.assign(ids,Object.fromEntries(sql.rows('SELECT comments,id FROM measurements WHERE demographicNo=?',[patient])));
  assert.equal(Object.keys(ids).length,values.length);
});
async function visible(p,types) {
  const actual=await p.locator('.preventionProcedure:visible').evaluateAll(nodes=>nodes.map(node=>node.getAttribute('onclick').match(/&id=(\d+)/)?.[1]));
  const keys=Object.keys(ids).filter(key=>types.includes(key.slice(0,-1)));
  return keys.filter(key=>actual.includes(ids[key])).sort();
}
function expected(types,times) {
  return types.flatMap(type=>times.map(i=>type+i)).sort();
}
async function filtered(p,n,start='',end='') {
  await p.locator('#numEle').fill(n);
  await p.locator('#flowsheetStartDate').fill(start);
  await p.locator('#flowsheetEndDate').fill(end);
  await follow(p,p.locator('input[value=go]'));
}
const day='2024-02-29';
for (const [sheet,types] of Object.entries(variants)) {
  const open = t=> demo().visit(t,path+'?demographic_no='+demo().patient+'&template='+sheet);
  for (const [label,count,start,end,times] of [
    ['latest two by observation','2','','',[3,4]],
    ['inclusive start','8',day,'',[1,2,3,4]],
    ['inclusive end','8','',day,[0,1,2,3]],
    ['ordinary end day','8','','2024-02-28',[0]],
    ['all of leap day','8',day,day,[1,2,3]],
    ['most recent on leap day','1',day,day,[3]],
    ['outside range','8','2024-03-02','2024-03-03',[]]
  ]) test(sheet+' history '+label,async t=>{
    const p=await open(t);
    await filtered(p,count,start,end);
    assert.equal(await p.locator('#numEle').inputValue(),count);
    assert.deepEqual(await visible(p,types),expected(types,times));
  });
  test(sheet+' Last Only uses observation order for each row',async t=>{
    const p=await open(t);
    await follow(p,p.getByText('Last Only',{exact:true}).first());
    assert.deepEqual(await visible(p,types),expected(types,[4]));
  });
  test(sheet+' Clear restores the four most recent per row',async t=>{
    const p=await open(t);
    await filtered(p,'1','2025-01-01','');
    await follow(p,p.locator('input[value=clear]'));
    assert.deepEqual(await visible(p,types),expected(types,[1,2,3,4]));
  });
  test(sheet+' Custom Print same day includes each selected timed reading',async t=>{
    const p=await open(t);
    await follow(p,p.getByText('Custom Print',{exact:true}).first());
    for (const type of types) {
      await p.locator('label[for="printHP'+type+'"]').click();
      await field(p,'printStyle'+type).selectOption('range');
      await field(p,'sDate'+type).fill(day);
      await field(p,'eDate'+type).fill(day);
    }
    await follow(p,p.locator('button.preview'));
    await p.emulateMedia({media:'print'});
    assert.deepEqual(await visible(p,types),expected(types,[1,2,3]));
  });
  if (!['ASTH','diab2','diab3'].includes(sheet)) continue;
  for (const type of types) {
    for (const i of [0,1,2,3]) test(sheet+' reopen '+type+' '+history[type][i]+' '+dates[i],async t=>{
      const p=await open(t);
      await filtered(p,'8');
      const item=reading(p,ids[type+i]);
      assert.ok(await item.isVisible(),'Reading missing');
      const entry=await popup(p,item);
      t.after(()=>entry.close());
      assert.equal(await field(entry,'inputType-0').inputValue(),type);
      assert.equal(await field(entry,'inputValue-0').inputValue(),history[type][i]);
      assert.equal(await field(entry,'comments-0').inputValue(),type+i);
      if (type==='AACP' && i===0) {
        assert.ok(await field(entry,'inputValue-0').locator('option:checked').isDisabled());
        assert.ok(await entry.locator('#legacyValueNote-0').isVisible());
      }
    });
  }
}
test('hyptension Only out of Range after expanding history to include an older abnormal BP',async t=>{
  const p=await demo().visit(t,path+'?demographic_no='+demo().patient+'&template=hyptension');
  await filtered(p,'8');
  assert.ok(await reading(p,ids.BP0).isVisible());
  await follow(p,p.locator('a[href*="show=outOfRange"]').first());
  assert.deepEqual(await visible(p,['BP']),['BP0']);
});
