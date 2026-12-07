#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
'use strict';
const h=require('./lib/playwright-harness');
const ui=require('./lib/playwright-ui');
const {runWorkflow}=require('./lib/workflow-session');
const {throwawayLoginFixture}=require('./lib/throwaway-login-fixture');
const {createRecoverablePatientFixture,newOwnedMarker}=require('./lib/owned-patient');
const q=h.sqlString,NAME='appointment-cut-recovery';

async function workflow(s) {
  const {sql,marker,patient,config,recorder}=s;
  const actor=throwawayLoginFixture({sql,marker,provider:s.provider,testUser:config.testUser,reserveSchedule:true});
  s.cleanup(()=>{
    if(actor.providerNo)h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM appointment WHERE provider_no=${q(actor.providerNo)})+
      (SELECT COUNT(*) FROM appointmentArchive WHERE provider_no=${q(actor.providerNo)})+(SELECT COUNT(*) FROM mygroup WHERE provider_no=${q(actor.providerNo)})`)==='0',
    'Cut-recovery actor retained while dependent rows remain');
    actor.cleanup();
  });
  actor.create();
  const provider=q(actor.providerNo),group=q('PW'+marker.slice(-8));
  h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM appointment WHERE provider_no=${provider})+
    (SELECT COUNT(*) FROM appointmentArchive WHERE provider_no=${provider})+(SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group})`)==='0','Appointment fixture namespace is occupied');
  const all=()=>sql.rows(`SELECT * FROM appointment WHERE provider_no=${provider} ORDER BY appointment_no`);
  const unrelated=JSON.stringify(sql.rows(`SELECT * FROM appointment WHERE provider_no<>${provider} ORDER BY appointment_no`));
  const ids={};
  s.cleanup(()=>{
    h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${provider} AND last_name=${q(marker)}`)==='1','Actor ownership changed');
    for(const table of ['appointment','appointmentArchive'])h.assert(sql.value(`SELECT COUNT(*) FROM ${table} WHERE provider_no=${provider}
      AND (demographic_no<>${patient} OR demographic_no IS NULL OR reason NOT LIKE ${q(marker+'%')} OR reason IS NULL)`)==='0','Foreign appointment encountered; retaining fixtures');
    h.assert(sql.value(`SELECT COUNT(*) FROM other_id WHERE table_name=2 AND table_id IN
      (SELECT appointment_no FROM appointment WHERE provider_no=${provider} UNION SELECT appointment_no FROM appointmentArchive WHERE provider_no=${provider})`)==='0',
    'Unexpected appointment links; retaining fixture');
    sql.execute(`DELETE FROM PageMonitor WHERE providerNo=${provider}; DELETE FROM appointmentArchive WHERE provider_no=${provider};
      DELETE FROM appointment WHERE provider_no=${provider}; DELETE FROM mygroup WHERE mygroup_no=${group} AND provider_no=${provider}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM appointment WHERE provider_no=${provider})+(SELECT COUNT(*) FROM appointmentArchive WHERE provider_no=${provider})+
      (SELECT COUNT(*) FROM PageMonitor WHERE providerNo=${provider})+(SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group})`)==='0','Owned appointment recovery residue remains');
    h.assert(JSON.stringify(sql.rows(`SELECT * FROM appointment WHERE provider_no<>${provider} ORDER BY appointment_no`))===unrelated,'Unrelated schedule changed');
  });
  sql.execute(`INSERT INTO mygroup (mygroup_no,provider_no,last_name,first_name) VALUES (${group},${provider},${q(marker)},'Cut recovery');
    INSERT INTO ProviderPreference (providerNo,startHour,endHour,everyMin,myGroupNo,colourTemplate,printQrCodeOnPrescriptions,
      lastUpdated,appointmentScreenLinkNameDisplayLength,defaultDoNotDeleteBilling) VALUES (${provider},8,18,15,${group},'deepblue',0,NOW(),20,0)`);
  const activeCodes=sql.rows('SELECT HEX(CONVERT(status USING utf8mb4)) FROM appointment_status WHERE active=1 ORDER BY id')
    .map(([hex])=>Buffer.from(hex,'hex').toString('utf8'));
  const clipboardCode=activeCodes.find(code=>/[^A-Za-z]/u.test(code)) || activeCodes.find(code=>code!=='t') || 't';
  const historicalCode=['Ω','Ψ','Ж','1'].map(base=>base+'V')
    .find(code=>!activeCodes.includes(code) && !activeCodes.includes(code[0]));
  h.assert(historicalCode,'No unused historical status available for the owned booking');
  for(const [index,label] of ['recover','abandon','snapshot','control'].entries()) {
    const status=label==='control'?historicalCode:clipboardCode;
    const statusHex=q(Buffer.from(status,'utf8').toString('hex'));
    ids[label]=sql.value(`INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,demographic_no,reason,notes,
      location,resources,type,status,createdatetime,updatedatetime,creator,lastupdateuser)
      VALUES (${provider},CURDATE(),${q(`${String(9+index).padStart(2,'0')}:00:00`)},${q(`${String(9+index).padStart(2,'0')}:14:00`)},
      ${q(marker+' Workflow')},${patient},${q(marker+' '+label)},${q(marker+' '+label+' notes')},'','','',CONVERT(UNHEX(${statusHex}) USING utf8mb4),NOW(),NOW(),${q(actor.username)},${provider}); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(ids[label]),'Seeded source has no appointment identity');
  }
  const chartNumber = 'FAKE-' + marker.slice(-10);
  const previousChart = sql.value(`SELECT IFNULL(HEX(chart_no),'NULL') FROM demographic WHERE demographic_no=${patient}`);
  s.cleanup(() => sql.execute(`UPDATE demographic SET chart_no=${previousChart === 'NULL' ? 'NULL' : "UNHEX(" + q(previousChart) + ")"} WHERE demographic_no=${patient}`));
  sql.execute(`UPDATE demographic SET chart_no=${q(chartNumber)} WHERE demographic_no=${patient}`);
  const full=id=>sql.rows(`SELECT * FROM appointment WHERE appointment_no=${id}`);
  const archive=id=>sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${id} ORDER BY id`);
  const control=JSON.stringify({row:full(ids.control),archive:archive(ids.control)});
  const snapshots=Object.fromEntries(Object.entries(ids).map(([label,id])=>[label,full(id)]));
  const sharedColumns=sql.rows("SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='appointment' ORDER BY ORDINAL_POSITION")
    .map(([name])=>name).filter(name=>name!=='reasonCode');
  // The archive has no reasonCode column. Every other original field is retained.
  const archivedSource=id=>sql.rows(`SELECT ${sharedColumns.map(name=>'`'+name+'`').join(',')} FROM appointmentArchive WHERE appointment_no=${id} ORDER BY id`);
  const originalSource=id=>sql.rows(`SELECT ${sharedColumns.map(name=>'`'+name+'`').join(',')} FROM appointment WHERE appointment_no=${id}`);
  let context,schedule;
  async function login() {
    const created=await h.newContext(s.context.browser(),config);s.cleanup(()=>created.close());
    created.setDefaultTimeout(20000);created.on('page',page=>h.wireStrictPage(page,NAME,recorder));
    context=created;schedule=await h.login(created,{...config,testUser:actor.username},recorder);
  }
  await login();
  async function reload(){await schedule.reload({waitUntil:'networkidle'});}
  async function edit(id) {
    await reload();
    return ui.clickOpensPopup(schedule,schedule.locator(`a.apptLink[onclick*="appointment_no=${id}&"],a.apptLink[onclick*="appointment_no=${id}'"]`).first(),
      {context,recorder,label:'cut-source-editor'});
  }
  async function destination(time) {
    await reload();
    const page=await ui.clickOpensPopup(schedule,schedule.locator(`a.adhour[onclick*="provider_no=${actor.providerNo}&"]`).filter({hasText:time}).first(),
      {context,recorder,label:'cut-destination'});
    await page.waitForLoadState('networkidle');return page;
  }
  async function copyOrCut(id,cut) {
    const page=await edit(id);
    h.assert(await page.locator('[name="chart_no"]').inputValue() === chartNumber,'The source editor lost the alphanumeric chart number');
    h.assert(await page.locator('[name="status"]').inputValue()===(id===ids.control?historicalCode:clipboardCode),'Source editor substituted the booking status');
    await Promise.all([schedule.waitForEvent('framenavigated',{predicate:frame=>frame===schedule.mainFrame()}),
      page.waitForEvent('close'),page.locator(cut?'a.btn:has(i.fa-scissors)':'a.btn:has(i.fa-copy)').click()]);
    await schedule.waitForLoadState('networkidle');
    h.assert(await schedule.evaluate(()=>localStorage.getItem('copyPaste'))==='1','Native Cut/Copy did not arm automatic Paste');
  }
  async function pasted(page,label) {
    h.assert(await page.locator('#demographic_no').inputValue()===patient&&await page.locator('#reason').inputValue()===marker+' '+label
      &&await page.locator('textarea[name="notes"]').inputValue()===marker+' '+label+' notes','Clipboard patient/reason/notes were substituted');
    h.assert(await page.evaluate(()=>localStorage.getItem('copyPaste'))==='0','Automatic Paste flag did not reset');
    h.assert(await page.locator('#duration').inputValue()==='15','Clipboard duration changed');
    const status=page.locator('[name="status"]');
    const initial=await status.evaluate(field=>field.options
      ? (Array.from(field.options).find(option=>option.defaultSelected) || field.options[0]).value : field.defaultValue);
    const actual=await status.inputValue();
    const pasteSetting=process.env.CARLOS_TEST_APPOINTMENT_PASTE_STATUS;
    if(label==='control' || pasteSetting==='false')h.assert(actual===initial,'Paste replaced the destination default status');
    else if(pasteSetting==='true')h.assert(actual===clipboardCode,`Paste returned "${actual}" for the configured clinic status "${clipboardCode}"`);
    else h.assert(actual===initial || actual===clipboardCode,'Paste substituted a different clinic status');
  }
  let moved;
  await s.step('a rejected Copy for a second patient cannot auto-paste the previous patient into Add Appointment',async()=>{
    const second=createRecoverablePatientFixture({sql,marker:newOwnedMarker(),provider:actor.providerNo});
    const browser=s.context.browser();
    s.cleanup(()=>second.cleanup({browserClosed:!browser.isConnected()}));
    const patientB=second.create();
    await copyOrCut(ids.snapshot,false);
    sql.execute(`UPDATE appointment SET demographic_no=${patientB} WHERE appointment_no=${ids.control}
      AND provider_no=${provider} AND demographic_no=${patient}`);
    try {
      const rejected=await edit(ids.control);
      h.assert(await rejected.locator('#demographic_no').inputValue()===patientB,'The second editor did not load its own patient');
      await rejected.locator('input[name="appointment_date"]').fill('');
      const refusedRoute='/appointment/appointmentcopyrecord';
      const beforeResponses=recorder.badResponses.length,beforeConsole=recorder.consoleIssues.length;
      const [response]=await Promise.all([
        rejected.waitForResponse(result=>result.request().method()==='POST'&&new URL(result.url()).pathname.endsWith(refusedRoute)),
        rejected.locator('a.btn:has(i.fa-copy)').click(),
      ]);
      h.assert(response.status()===409,'Copy without a date was not refused');
      await rejected.waitForLoadState('networkidle');
      for(let i=recorder.badResponses.length-1;i>=beforeResponses;i--){
        const entry=recorder.badResponses[i];
        if(entry.status===409&&entry.method==='POST'&&entry.url===response.url())recorder.badResponses.splice(i,1);
      }
      for(let i=recorder.consoleIssues.length-1;i>=beforeConsole;i--){
        const entry=recorder.consoleIssues[i];
        if(/status of 409\b/.test(entry.text)&&entry.location?.url===response.url())recorder.consoleIssues.splice(i,1);
      }
      await rejected.close();

      const page=await destination('13:45');
      h.assert(await page.locator('#demographic_no').inputValue()===''
        && await page.locator('#reason').inputValue()===''
        && await page.locator('textarea[name="notes"]').inputValue()==='',
      'The rejected Copy auto-pasted the previous patient into the next booking');
      h.assert(await page.evaluate(()=>localStorage.getItem('copyPaste'))==='0','The rejected Copy armed automatic Paste');
      await page.close();
    } finally {
      sql.execute(`UPDATE appointment SET demographic_no=${patient} WHERE appointment_no=${ids.control}
        AND provider_no=${provider} AND demographic_no=${patientB}`);
    }
  });
  await s.step('native Cut immediately archives the complete original and removes it before any destination exists',async()=>{
    h.assert(sql.value(`SELECT reasonCode IS NULL FROM appointment WHERE appointment_no=${ids.recover}`)==='1','The archive comparison cannot discard a populated reason code');
    const before=originalSource(ids.recover);
    await copyOrCut(ids.recover,true);
    h.assert(full(ids.recover).length===0&&JSON.stringify(archivedSource(ids.recover))===JSON.stringify(before),'Cut did not archive the exact original row');
    h.assert(sql.value(`SELECT HEX(status) FROM appointmentArchive WHERE appointment_no=${ids.recover}`)===Buffer.from(clipboardCode).toString('hex').toUpperCase(),'Cut changed the archived clinic status');
    h.assert(archive(ids.recover).length===1&&all().length===3,'Cut produced an ambiguous booking/archive outcome');
    h.assert(sql.value(`SELECT COUNT(*) FROM log WHERE provider_no=${provider} AND action='Appointment.cut' AND data=${q('id='+ids.recover)}`)==='1','Cut audit receipt is absent or duplicated');
  });
  await s.step('closing an unsaved destination does not restore or book the cut source; explicit Paste recovers its session snapshot',async()=>{
    let page=await destination('14:00');await pasted(page,'recover');await page.close();
    h.assert(full(ids.recover).length===0&&archive(ids.recover).length===1&&all().length===3,'Cancelling falsely completed or restored the move');
    page=await destination('14:15');
    h.assert(await page.locator('#demographic_no').inputValue()!==patient,'Consumed auto-paste flag unexpectedly pasted again');
    await page.locator('#pasteButton').click();await pasted(page,'recover');
    await page.close();
  });
  await s.step('invalid destination has visible feedback and no write; corrected retry completes exactly one move',async()=>{
    const page=await destination('14:30');await page.locator('#pasteButton').click();await pasted(page,'recover');
    const destinationStatus=await page.locator('[name="status"]').inputValue();
    const before=JSON.stringify(all()),writes=[];
    const listen=request=>{if(request.method()==='POST'&&new URL(request.url()).pathname.endsWith('/appointment/AddRecord'))writes.push(request);};
    page.on('request',listen);
    try {
      await page.locator('#duration').fill('7500');await page.locator('#addButton').click();
      await page.locator('#jsAlertBanner').waitFor({state:'visible'});
      h.assert(/start time/i.test(await page.locator('#jsAlertText').innerText())&&/same day/i.test(await page.locator('#jsAlertText').innerText()),'Invalid destination has no actionable same-day feedback');
      h.assert(writes.length===0&&JSON.stringify(all())===before,'Invalid destination partially wrote a booking');
      await page.locator('#duration').fill('15');
      await Promise.all([schedule.waitForEvent('framenavigated',{predicate:frame=>frame===schedule.mainFrame()}),
        page.waitForEvent('close'),page.locator('#addButton').click()]);
      h.assert(writes.length===1,'Corrected retry did not submit exactly once');
    }finally{page.off('request',listen);}
    const result=sql.rows(`SELECT appointment_no,provider_no,appointment_date,TIME_FORMAT(start_time,'%H:%i'),TIME_FORMAT(end_time,'%H:%i'),demographic_no,reason,notes
      FROM appointment WHERE provider_no=${provider} AND reason=${q(marker+' recover')}`);
    h.assert(result.length===1&&result[0][0]!==ids.recover&&JSON.stringify(result[0].slice(1))===JSON.stringify([
      actor.providerNo,sql.value('SELECT CURDATE()'),'14:30','14:44',patient,marker+' recover',marker+' recover notes']),
    'Completed move has wrong identity, slot, patient or content');
    moved=result[0][0];h.assert(all().length===4&&archive(ids.recover).length===1,'Completed move duplicated or lost a booking/archive');
    h.assert(sql.value(`SELECT HEX(status) FROM appointment WHERE appointment_no=${moved}`)===Buffer.from(destinationStatus).toString('hex').toUpperCase(),'Save changed the pasted booking status');
    await reload();h.assert(await schedule.locator(`a.apptLink[onclick*="appointment_no=${moved}&"]`).count()===1,'Moved appointment is absent from the day sheet');
  });
  await s.step('repeated explicit Paste fills the retained snapshot without silently creating another booking',async()=>{
    const before=JSON.stringify(all()),page=await destination('15:00');
    const writes=[];
    const listen=request=>{if(request.method()==='POST'&&new URL(request.url()).pathname.endsWith('/appointment/AddRecord')){
      writes.push(request);require('./lib/uncertain-server-writes').retainFixtures(s.context);
    }};
    page.on('request',listen);
    try {
      for(let attempt=0;attempt<2;attempt++){await page.locator('#pasteButton').click();await pasted(page,'recover');}
      await require('./graceful-signal-cancellation').settleOperations([page.waitForEvent('close'),page.locator('#backButton').click()]);
      h.assert(writes.length===0&&JSON.stringify(all())===before&&archive(ids.recover).length===1,'Repeated Paste or Back silently submitted a save or wrote a duplicate');
    } finally {page.off('request',listen);}
  });
  await s.step('browser session interruption after Cut retains a truthful archive with no invented completed move',async()=>{
    const before=originalSource(ids.abandon);
    await copyOrCut(ids.abandon,true);
    h.assert(JSON.stringify(archivedSource(ids.abandon))===JSON.stringify(before),'Abandoned Cut lost its source archive');
    h.assert(sql.value(`SELECT COUNT(*) FROM log WHERE provider_no=${provider} AND action='Appointment.cut' AND data=${q('id='+ids.abandon)}`)==='1','Abandoned Cut has no unique audit receipt');
    await context.close();await login();
    const page=await destination('15:15');
    h.assert(await page.locator('#demographic_no').inputValue()!==patient,'Fresh browser session adopted stale patient clipboard');
    h.assert(await page.locator('#pasteButton').count()===0||await page.locator('#pasteButton').isHidden(),'Fresh session offers an unavailable clipboard');
    await page.close();
    h.assert(full(ids.abandon).length===0&&archive(ids.abandon).length===1&&all().length===3,'Interrupted Cut was falsely restored or completed');
    console.log('  EVIDENCE abandoned Cut: source absent, one exact archive and cut audit retained, destination absent; no automatic undo is provided');
  });
  await s.step('Copy is a reusable session snapshot across later source edits and deletion, and never books by itself',async()=>{
    await copyOrCut(ids.snapshot,false);
    h.assert(JSON.stringify(full(ids.snapshot))===JSON.stringify(snapshots.snapshot)&&archive(ids.snapshot).length===0,'Copy changed or archived the original');
    let page=await edit(ids.snapshot);
    await page.locator('#reason').fill(marker+' snapshot edited');
    const [saved]=await Promise.all([page.waitForResponse(response=>response.request().method()==='POST'&&new URL(response.url()).pathname.endsWith('/appointment/UpdateRecord')),
      schedule.waitForEvent('framenavigated',{predicate:frame=>frame===schedule.mainFrame()}),page.waitForEvent('close'),
      page.locator('#updateButton').click()]);
    h.assert(saved.status()===200,'Source edit failed');
    page=await destination('15:30');await pasted(page,'snapshot');await page.close();
    page=await edit(ids.snapshot);
    await h.withExpectedDialogs(page,async()=>{
      await Promise.all([schedule.waitForEvent('framenavigated',{predicate:frame=>frame===schedule.mainFrame()}),
        page.waitForEvent('close'),page.locator('#deleteButton').click()]);
    },{accept:true});
    h.assert(full(ids.snapshot).length===0&&archive(ids.snapshot).length===2,'Native edited-source deletion has the wrong archive trail');
    const before=JSON.stringify(all());page=await destination('15:45');await page.locator('#pasteButton').click();await pasted(page,'snapshot');await page.close();
    h.assert(JSON.stringify(all())===before&&all().length===2,'Stale Copy silently created a booking');
    h.assert(JSON.stringify({row:full(ids.control),archive:archive(ids.control)})===control,'Recovery operations changed the control booking');
    h.assert(full(moved).length===1&&archive(ids.recover).length===1&&archive(ids.abandon).length===1,'Final move/abandon evidence changed');
  });
  await s.step('a historical booking can be copied while its inactive status stays out of the new booking',async()=>{
    await copyOrCut(ids.control,false);
    const page=await destination('16:00');await pasted(page,'control');await page.close();
    h.assert(JSON.stringify({row:full(ids.control),archive:archive(ids.control)})===control,'Historical Copy changed the source');
  });
}
if(require.main===module)runWorkflow(NAME,workflow,{openMaster:false,preflightConfig:()=>{
  if(process.env.EXCLUSIVE!=='1'||process.env.CARLOS_DISPOSABLE_HOST!=='true')throw new h.SkipCheck('Requires EXCLUSIVE=1 and CARLOS_DISPOSABLE_HOST=true for owned cut-recovery fixtures');
}});
module.exports={workflow};
