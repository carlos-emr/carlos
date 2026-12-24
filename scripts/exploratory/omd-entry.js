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

// Active measurement items only. Snapshot of the five omd*.xml templates at 44efa2e3159.
// Match the ordered list, including shared spirometry rows. Do not count XML comments.
const sheets = {
  "ASTH": "FEV1BF FVCBF FEV1PCBF FEV1PRE FVCPRE FEV1PCPRE FEV1PCOFPREBF FVCRTBF FEV1FVCRTBF PEFRBF FEV1AFT FVCAFT FEV1PCAFT FEV1PCOFPREAFT FVCRTAFT FEV1FVCRTAFT PEFRAFT SPIRT ADYSY ACOSY AWHSY ACTSY ANSY ANELV ASWA ASWAN ALPA ANR AACP ARMA SMCS ARDT AEDR ASPR AENC ACOS ASTA ARAD",
  "COPD": "BMI FEV1BF FVCBF FEV1PCBF FEV1PRE FVCPRE FEV1PCPRE FEV1PCOFPREBF FVCRTBF FEV1FVCRTBF PEFRBF FEV1AFT FVCAFT FEV1PCAFT FEV1PCOFPREAFT FVCRTAFT FEV1FVCRTAFT PEFRAFT 02 SPIRT ASPR COPDC DOLE CNOLE SUO2 NOVS RABG2 COPM RPPT SMCS SMCP PRRF EPR2 PSPA COPE",
  "chf": "EGFR Napl Kpl SCR BP HR ASAU NYHA PEDE LUCR WHE JVPE HFSFT HFSDZ HFSSC HFSDE HFSDR HFSON HFSDP CERV HFMR PHIN HFMT HFMS HFMD HFMO HFMH HFCG HFCS CEDM CEDS CEDW CEDE",
  "diab2": "A1C FBS FBPC LDL HDL TCHD TG ACR EGFR UMS BP HT WT BMI WAIS SKST POSK EDF SMBG HYPE EYEE FTE FTLS NRTF FGLC ASAU ECG MCCS MCCN MCCE MCCO DMME EDNL EDND CGSD SMCD PSSC",
  "hyptension": "FBS LDL TCHD TG EGFR BP HT WT BMI WAIS SKST POSK DRPW FRAM HRMS DIER HSMG HSMC SODI UMS"
};
const examples = {
  BP:'132/83', DOLE:'2024-02-29', A1C:'6.2', FBS:'4.6', LDL:'2.5', HDL:'1.4',
  FEV1BF:'2.3', FEV1AFT:'3.2', FVCBF:'3.6', FVCAFT:'3.9', WT:'65', HT:'164',
  BMI:'24.2', WAIS:'84', HR:'71', FTLS:'Yes', NRTF:'No', AACP:'Provided',
  '02':'97', EGFR:'82', SCR:'90', Napl:'138', Kpl:'4.5'
};
demo.prepare(ownReadings);

for (const [index,[name,list]] of Object.entries(sheets).entries()) {
  const types = list.split(' ');
  const date = '2025-06-1'+index+' 11:23';
  const expected = new Map();
  let saved, chart, print;
  test(name+' Add All with a shared observation time',async () => {
    const {context,config,patient,sql} = demo();
    chart = await context.newPage();
    await chart.goto(config.baseUrl+path+'?demographic_no='+patient+'&template='+name);
    const entry = await popup(chart,chart.getByText('Add All',{exact:true}).first());
    const controls = await entry.locator('[name^="inputType-"]').evaluateAll(nodes=>nodes.map((e,i)=>{
      const get = key=>document.querySelector('[name="'+key+'-'+i+'"]');
      return {type:e.value, choices:Array.from(get('inputValue').options||[],o=>o.value).filter(Boolean),
        rule:get('validation').value};
    }));
    const master = field(entry,'date-'+controls.length);
    await master.fill(date);
    await master.press('Tab');
    const propagated = await entry.locator('form input[name^="date-"]').evaluateAll(els=>els.map(e=>e.value));
    for (const [i,{type,choices,rule}] of controls.entries()) {
      const value = examples[type] || choices[0] || ({'16':'Reviewed','18':'Yes','43':'Yes'}[rule]) || '2';
      const comment = name+' '+type+' note';
      const input = field(entry,'inputValue-'+i);
      if (choices.length) await input.selectOption(value);
      else await input.fill(value);
      await field(entry,'comments-'+i).fill(comment);
      expected.set(type,[value,comment,date+':00']);
    }
    const dialogs=[];
    entry.on('dialog',async d=>{dialogs.push(d.message());await d.accept();});
    const refresh = chart.waitForNavigation({waitUntil:'load',timeout:15000}).catch(()=>null);
    const closed = entry.waitForEvent('close',{timeout:10000}).catch(()=>null);
    await entry.getByRole('button',{name:'Save',exact:true}).click();
    await closed;
    saved = sql.rows(`SELECT type,id,dataField,comments,dateObserved FROM measurements
      WHERE demographicNo=? AND comments LIKE ?`,[patient,name+' %']);
    if (!entry.isClosed()) {
      console.log(name,dialogs,(await entry.locator('body').innerText()).split('\n').filter(l=>/invalid|required|error|must|valid|correct/i.test(l)).slice(0,6));
      await entry.close();
    }
    assert.ok(await refresh,'Chart should refresh after Save');
    assert.deepEqual(controls.map(c=>c.type),types);
    assert.deepEqual(propagated,types.map(()=>date));
    assert.equal(saved.length,types.length,'Committed count');
  });
  for (const type of types) test(name+' '+type+' saved once with its own comment, date and chart value',async () => {
    assert.ok(saved?.length,'Batch save prerequisite');
    const rows = saved.filter(r=>r[0]===type);
    assert.equal(rows.length,1);
    const [,id,...values] = rows[0];
    assert.deepEqual(values,expected.get(type));
    const p = reading(chart,id);
    assert.ok(await p.isVisible(),'Missing chart reading '+type);
    assert.ok((await p.innerText()).includes(values[0]),'Different chart value');
  });
  test(name+' Custom Print preserves all measurement identities and values',async () => {
    assert.ok(saved?.length,'Batch save prerequisite');
    print = chart;
    await follow(print,print.getByText('Custom Print',{exact:true}).first());
    const missing = [];
    for (const [type,id,value] of saved) {
      const p=reading(print,id);
      if (!await p.isVisible() || !(await p.innerText()).includes(value)) missing.push(type);
    }
    assert.deepEqual(missing,[]);
  });
}
