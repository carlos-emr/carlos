// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Only on a disposable Ontario demo. See docs/ui-tests/ontario-7277.md.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');

const path = '/encounter/oscarMeasurements/ViewTemplateFlowSheet';
function ownReadings() {
  const {sql,cleanups,patient} = demo();
  cleanups.push(()=>sql.execute('DELETE FROM measurements WHERE demographicNo=?',[patient]));
}

// Targets describe the shipped XML, not medical advice. '-' means unflagged.
// Use distinct ids (including repeated data across templates) to test row association.
const rows=[];
function add(sheet,type,spec,sex='F') {
  for (const token of spec.split(' ')) {
    const value=token.slice(1);
    const color={'+':'orange','-':'','~':'rgb(153, 153, 255)'}[token[0]];
    assert.notEqual(color,undefined);
    rows.push({sheet,type,value,color,sex,key:'rule'+rows.length});
  }
}
for(const t of ['ADYSY','ACOSY','AWHSY','ACTSY']) add('ASTH',t,'-0 -3 +4 +5');
for(const t of ['ANSY','ANELV','ASWAN']) add('ASTH',t,'-0 +1 +2');
for(const t of ['ASWA','ALPA']) add('ASTH',t,'-No +Yes -NA');
add('ASTH','ANR','-3 -4 +5');
add('COPD','BMI','-26.9 +27 +27.1');
add('chf','EGFR','+59 -60 -61');
add('chf','CERV','-0 +1 +2');
for(const sex of ['F','M']) {
  const female=sex==='F';
  add('chf','SCR',female?'-89 +90 +91 +109':'-90 -109 +110 +111',sex);
  add('hyptension','DRPW',female?'-7 +8 +9 +13':'-8 -13 +14 +15',sex);
  add('hyptension','WAIS',female?'-89 +90 +91 +99':'-90 -99 +100 +101',sex);
  add('hyptension','UMS',female?'-2 -2.7 +2.8 +2.9':'-1.9 +2 +2.1 +2.7',sex);
  add('diab2','ACR',female?'-2 -2.7 +2.8 +2.9':'-1.9 +2 +2.1 +2.7',sex);
  add('diab2','WAIS',female?'-87 -88 +89 +101':'-89 -102 ~103 ~104',sex);
}
add('diab2','A1C','-6.9 -7 +7.1');
add('diab2','FBS','~3.9 -4 -4.1 -6.9 -7 +7.1');
add('diab2','FBPC','~4.9 -5 -5.1 -9.9 -10 +10.1');
add('diab2','LDL','-1.9 -2 +2.1');
add('diab2','TCHD','-3.9 +4 +4.1');
add('diab2','TG','-1.9 +2 +2.1');
add('diab2','HYPE','-0 +1 +2');
for(const sheet of ['diab2','hyptension']) add(sheet,'BMI','~18.4 -18.5 -18.6 -24.8 -24.9 +25');
add('hyptension','FBS','-5.9 -6 +6.1');
add('hyptension','LDL','-3.4 -3.5 +3.6');
add('hyptension','TCHD','-4.9 +5 +5.1');
add('hyptension','BP','-139/89 -139/90 +139/91 -140/89 -140/90 +140/91 +141/89 +141/90 +141/91 -139/ -140/ +141/ -/89 -/90 +/91');

async function snapshot(page) {
  return page.locator('.preventionProcedure[onclick*="&id="]').evaluateAll(nodes=>Object.fromEntries(nodes.map(node=>{
    const id=node.getAttribute('onclick').match(/&id=(\d+)/)[1];
    const p=node.querySelector('p');
    return [id, {text:p.textContent, color:p.style.backgroundColor, shown:!!p.getClientRects().length}];
  })));
}
const results = {};
demo.prepare(async ()=>{
  ownReadings();
  const {sql,patient,context,config}=demo();
  const page=await context.newPage();
  for (const sex of ['F','M']) {
    sql.execute('UPDATE demographic SET sex=? WHERE demographic_no=?',[sex,patient]);
    for (const sheet of new Set(rows.filter(r=>r.sex===sex).map(r=>r.sheet))) {
      const data=rows.filter(r=>r.sex===sex && r.sheet===sheet);
      sql.execute('DELETE FROM measurements WHERE demographicNo=?',[patient]);
      const placeholders=data.map(()=>"(?,?,'999998',?,'',?,DATE_SUB(CURDATE(),INTERVAL ? DAY),NOW())");
      sql.execute(`INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
        VALUES `+placeholders.join(','),data.flatMap(({type,value,key},i)=>[type,patient,value,key,i+1]));
      const ids=Object.fromEntries(sql.rows('SELECT comments,id FROM measurements WHERE demographicNo=?',[patient]));
      assert.equal(Object.keys(ids).length,data.length);
      const query='?demographic_no='+patient+'&template='+sheet;
      const views={};
      for (const print of [false,true]) {
        await page.goto(config.baseUrl+path+(print?'Print':'')+query+'&numEle=50');
        const view=print?'print':'chart';
        views[view]=await snapshot(page);
        if (print) {
          await Promise.all([page.waitForNavigation({waitUntil:'load'}),page.locator('#outOfRange-btn').click()]);
        } else {
          // The chart's filter link resets the four-item cap. Test that interaction separately.
          await page.goto(config.baseUrl+path+query+'&numEle=50&show=outOfRange');
        }
        views[view+' filtered']=await snapshot(page);
      }
      for (const {key} of data) results[key]=Object.entries(views).map(([label,map])=>[label,map[ids[key]]]);
    }
  }
});
for (const {sheet,type,value,color,sex,key} of rows) {
  test([sheet,sex,type,value,color||'normal','chart and print with and without filter'].join(' '),()=>{
    const differences=[];
    for (const [label,item] of results[key]) {
      if (!item) differences.push(label+' missing');
      else {
        if (!item.text.includes(': '+value)) differences.push(label+' value');
        if (item.color!==color) differences.push(label+' color '+(item.color||'none'));
        if (item.shown!==(!label.endsWith('filtered')||!!color)) differences.push(label+' visibility');
      }
    }
    assert.deepEqual(differences,[]);
  });
}
