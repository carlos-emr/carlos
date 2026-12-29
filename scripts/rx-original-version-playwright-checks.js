#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const h=require('./lib/playwright-harness');
const {runWorkflow}=require('./lib/workflow-session');
const {failureMark,consumeExpectedFailure}=require('./lib/concurrency-support');
async function workflow(s) {
  const {sql,provider,patient,marker,config}=s,q=h.sqlString;
  const script=h.insertId(sql,`INSERT INTO prescription(provider_no,demographic_no,date_prescribed,rx_comments,lastUpdateDate) VALUES(${q(provider)},${patient},CURDATE(),'Original',NOW())`,'owned prescription');
  s.cleanup(()=>sql.execute(`DELETE FROM prescription WHERE script_no=${script} AND demographic_no=${patient}`));
  const drug=h.insertId(sql,`INSERT INTO drugs(provider_no,demographic_no,customName,special,script_no,drug_form,position,archived,lastUpdateDate,dispenseInternal) VALUES(${q(provider)},${patient},${q(marker+' version')},'1 tab PO OD',${script},'Tablet',1,0,NOW(),0)`,'owned drug');
  s.cleanup(()=>sql.execute(`DELETE FROM drugs WHERE demographic_no=${patient} AND customName=${q(marker+' version')}`));
  const first=await s.context.newPage(),second=await s.context.newPage();
  const url=`${config.baseUrl}/rx/ViewUpdateForm?id=${drug}`;
  await first.goto(url);await second.goto(url);
  await s.step('two native editors retain the original version and refuse the stale second form edit',async()=>{
    const original=await second.locator('input[name="originalVersion"]').inputValue();
    h.assert(original===await first.locator('input[name="originalVersion"]').inputValue(),'Editors did not start from the same version');
    await first.locator('select[name="drugForm"]').selectOption('Capsule');
    await first.getByRole('button',{name:'submit',exact:true}).click();
    await first.waitForLoadState('networkidle');
    h.assert(sql.value(`SELECT drug_form FROM drugs WHERE drugid=${drug}`)==='Capsule','The first edit was not saved');
    await second.locator('select[name="drugForm"]').selectOption('Powder');
    const mark=failureMark(s.recorder);
    const [refused]=await Promise.all([second.waitForResponse(r=>r.request().method()==='POST'&&new URL(r.url()).pathname.endsWith('/rx/ViewUpdateForm')),second.getByRole('button',{name:'submit',exact:true}).click()]);
    h.assert(refused.status()===409,'A stale editor overwrote the first edit');
    await second.getByRole('alert').filter({hasText:'changed after you opened it'}).waitFor();
    await second.waitForLoadState('networkidle');
    consumeExpectedFailure(s.recorder,mark,{status:409,method:'POST',path:/\/rx\/ViewUpdateForm$/});
    h.assert(await second.locator('select[name="drugForm"]').inputValue()==='Capsule','The conflict did not display the stored clinical form');
    h.assert((await second.locator('body').textContent()).includes('Powder'),'The rejected choice was not shown separately');
    h.assert(sql.value(`SELECT drug_form FROM drugs WHERE drugid=${drug}`)==='Capsule','The stale edit changed the clinical row');
  });
  await s.step('comment writes compare original digests, acknowledge exact retries and preserve another window\'s notes',async()=>{
    const csrf=await first.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    const endpoint=`${config.baseUrl}/rx/ViewAddRxComment`;
    const post=comment=>s.context.request.post(endpoint,{form:{scriptNo:script,comment,originalCommentHash:require('node:crypto').createHash('sha256').update('Original').digest('hex')},headers:{'CSRF-TOKEN':csrf,'X-Requested-With':'XMLHttpRequest'}});
    const saved=await post('First notes');h.assert(saved.status()===204&&saved.headers()['x-carlos-rx-comment']==='written','Notes were not acknowledged');
    const stale=await post('Stale notes');h.assert(stale.status()===409,'Stale notes were not refused');
    h.assert(sql.value(`SELECT rx_comments FROM prescription WHERE script_no=${script}`)==='First notes','Stale notes overwrote the first edit');
    const replay=await post('First notes');h.assert(replay.status()===204,'An exact confirmed notes retry was not idempotent');
  });
  await s.step('clinical notes can be edited twice through the installed WAF without resending original text',async()=>{
    const csrf=await first.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    const endpoint=`${config.baseUrl}/rx/ViewAddRxComment`;
    const digest=value=>require('node:crypto').createHash('sha256').update(value).digest('hex');
    let original='First notes';
    for(const comment of ['Reviewed labs with the patient; find attached the CBC and lytes. ../../images/ecg.png', 'Select one of the two and order 1,2 tests. Wound <2cm']) {
      const result=await s.context.request.post(endpoint,{form:{scriptNo:script,comment,originalCommentHash:digest(original)},headers:{'CSRF-TOKEN':csrf,'X-Requested-With':'XMLHttpRequest'}});
      h.assert(result.status()===204,'The installed front door blocked an ordinary note edit');
      h.assert(result.headers()['x-carlos-rx-comment-hash']===digest(comment),'The note digest was not acknowledged');
      h.assert(sql.value(`SELECT rx_comments FROM prescription WHERE script_no=${script}`)===comment,'The acknowledged note did not land exactly');
      original=comment;
    }
  });
  await s.step('legacy REST responses keep their shape and opted-in versions reject a stale update',async()=>{
    const endpoint=`${config.baseUrl}/ws/rs/rx/drugs/all/${patient}`;
    const legacy=await s.context.request.get(endpoint,{headers:{Accept:'application/json'}});
    h.assert(legacy.status()===200,'The legacy REST list failed');
    const old=(await legacy.json()).drug.find(row=>String(row.drugId)===String(drug));
    h.assert(old&&!Object.hasOwn(old,'rowVersion'),'Legacy REST unexpectedly added a version element');
    const versioned=await s.context.request.get(endpoint+'?includeRowVersion=true',{headers:{Accept:'application/json'}});
    h.assert(versioned.status()===200,'The version-aware REST list failed');
    const original=(await versioned.json()).drug.find(row=>String(row.drugId)===String(drug));
    h.assert(Number.isSafeInteger(original.rowVersion),'The requested original version was omitted');
    const csrf=await first.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    const url=`${config.baseUrl}/ws/rs/rx/update?demographicNo=${patient}&includeRowVersion=true`;
    const headers={Accept:'application/json','CSRF-TOKEN':csrf,'X-Requested-With':'XMLHttpRequest'};
    const xmlHeaders={...headers,Accept:'application/xml','Content-Type':'application/xml'};
    const xmlReplacement=(id,prnElement)=>`<drug>
      <drugId>${id}</drugId><demographicNo>${patient}</demographicNo><customName>${marker} version</customName>
      <rxDate>2026-01-12T12:00:00Z</rxDate><endDate>2026-01-19T12:00:00Z</endDate>
      <form>Gel</form><noSubstitutions>false</noSubstitutions><archived>false</archived>${prnElement}
    </drug>`;
    const readXml=async response=>{
      h.assert(/^application\/xml\b/i.test(response.headers()['content-type'] || ''),
        'The medication endpoint did not return application/xml');
      return first.evaluate(body=>{
        const doc=new DOMParser().parseFromString(body,'application/xml');
        const root=doc.documentElement;
        if (root.localName!=='drugResponse') throw new Error('Expected the medication XML response envelope');
        return {
          success:root.querySelector(':scope > success')?.textContent,
          message:root.querySelector(':scope > message')?.textContent,
          drugId:root.querySelector(':scope > drug > drugId')?.textContent,
          prn:root.querySelector(':scope > drug > prn')?.textContent,
        };
      },await response.text());
    };
    const patientDrugCount=()=>Number(sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${patient}`));
    const initialCount=patientDrugCount();
    const invalidJson=await s.context.request.post(url,{
      data:{...original,archived:undefined,prn:undefined},headers});
    h.assert(invalidJson.status()===400,'The installed REST endpoint accepted missing JSON flags');
    const jsonError=await invalidJson.json();
    h.assert(jsonError.success===false&&jsonError.message==='Missing required boolean fields: archived, prn',
      'The JSON response did not identify both missing flags');

    const invalidXml=await s.context.request.post(url,{data:xmlReplacement(drug,''),headers:xmlHeaders});
    h.assert(invalidXml.status()===400,'The installed REST endpoint accepted a missing XML flag');
    const xmlError=await readXml(invalidXml);
    h.assert(xmlError.success==='false' && xmlError.message==='Missing required boolean fields: prn' && !xmlError.drugId,
      'The XML response did not identify the missing flag');
    h.assert(sql.value(`SELECT archived FROM drugs WHERE drugid=${drug}`)==='0',
      'A rejected replacement archived the original medication');
    h.assert(patientDrugCount()===initialCount,
      'A rejected request created a replacement medication');

    const post=form=>s.context.request.post(url,{data:{...original,form},headers});
    const saved=await post('Cream');
    const ack=await saved.json();
    h.assert(saved.status()===200&&ack.success===true&&ack.drug.drugId!==original.drugId&&Number.isSafeInteger(ack.drug.rowVersion),'The version-aware update did not return the replacement identity and version');
    h.assert(sql.value(`SELECT drug_form FROM drugs WHERE drugid=${ack.drug.drugId} AND demographic_no=${patient}`)==='Cream','The replacement did not store the selected form');
    h.assert(sql.value(`SELECT archived FROM drugs WHERE drugid=${drug}`)==='1','The original medication was not archived');
    const refused=await post('Powder');
    h.assert(refused.status()===409,'A stale REST version overwrote the saved medication');
    h.assert(sql.value(`SELECT COUNT(*) FROM drugs WHERE demographic_no=${patient} AND customName=${q(marker+' version')}`)==='2','A stale update created another replacement');
    h.assert(sql.value(`SELECT drug_form FROM drugs WHERE drugid=${ack.drug.drugId}`)==='Cream','The stale REST update changed the replacement');
    const legacyRead=await s.context.request.get(endpoint,{headers:{Accept:'application/json'}});
    const legacyReplacement=(await legacyRead.json()).drug.find(row=>row.drugId===ack.drug.drugId);
    h.assert(legacyReplacement&&!Object.hasOwn(legacyReplacement,'rowVersion'),'A legacy read unexpectedly opted in');
    const legacyWrite=await s.context.request.post(`${config.baseUrl}/ws/rs/rx/update?demographicNo=${patient}`,{
      data:{...legacyReplacement,form:'Ointment'},headers:{Accept:'application/json','CSRF-TOKEN':csrf,'X-Requested-With':'XMLHttpRequest'}});
    const legacyAck=await legacyWrite.json();
    h.assert(legacyWrite.status()===200&&legacyAck.success===true&&!Object.hasOwn(legacyAck.drug,'rowVersion'),
      'A versionless legacy update changed its response contract');
    h.assert(sql.value(`SELECT drug_form FROM drugs WHERE drugid=${legacyAck.drug.drugId} AND demographic_no=${patient}`)==='Ointment',
      'The legacy replacement was not saved');
    const xmlSaved=await s.context.request.post(url,{
      data:xmlReplacement(legacyAck.drug.drugId,'<prn>true</prn>'),headers:xmlHeaders});
    h.assert(xmlSaved.status()===200,'The installed endpoint rejected an XML replacement with both flags');
    const xmlAck=await readXml(xmlSaved);
    const xmlId=Number(xmlAck.drugId);
    h.assert(xmlAck.success==='true' && xmlAck.prn==='true' && Number.isSafeInteger(xmlId)
      && xmlId>0 && xmlId!==legacyAck.drug.drugId,'The XML replacement did not return the saved medication');
    h.assert(sql.value(`SELECT CONCAT(archived,':',prn,':',drug_form) FROM drugs WHERE drugid=${xmlId} AND demographic_no=${patient}`)==='0:1:Gel'
      && sql.value(`SELECT archived FROM drugs WHERE drugid=${legacyAck.drug.drugId}`)==='1'
      && patientDrugCount()===initialCount+3,'The XML replacement did not persist exactly once with its explicit flags');
  });
}
if(require.main===module)runWorkflow('rx-original-version',workflow,{openPatient:true});
module.exports={workflow};
