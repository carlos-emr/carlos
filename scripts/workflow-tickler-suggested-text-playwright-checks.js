#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * User path: Schedule > Search > Master Record > Tickler > New Tickler > Suggested Text
 *   (tickler/ViewTicklerSuggestedText) > Add Text > Save (tickler/EditTicklerTextSuggest); the
 *   reloaded New Tickler offers it > Save; Suggested Text > ">>" (inactive) > Save; Schedule >
 *   WorkFlow (oscarWorkflow/WorkFlowList) only when WORKFLOW=yes; E-Chart > Documents > owned PDF
 *   (showDocument) > "open ticklers" (ticklerDemoMain) > Complete (tickler/DbTicklerDemoMain).
 * Asserts the owned suggestion row (active, creator), that saving the suggestion page leaves every
 * pre-existing suggestion untouched, the tickler saved from the suggestion, deactivation removing
 * the offer, that EditTicklerTextSuggest refuses GET, and the Complete status change.
 * saveWorkView (Tickler > Save Settings) is covered by provider-preferences-cpp-dx, not here.
 * Fixtures: owned FAKE- patient, its suggestion, tickler and one PDF document (row, link, file);
 * all removed and verified gone. No demo row is changed.
 * Coverage plan: workflow-tickler-suggested-text (tickler suggested text, patient tickler list,
 * WorkFlow). Env: DOCUMENT_DIR (or RX_FAX_DOCUMENT_DIR).
 */
const {randomBytes}=require('node:crypto');
const {throwawayLoginFixture}=require('./lib/throwaway-login-fixture');
const { authenticatedProbe } = require('./lib/authenticated-probe');
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { masterRecordLink } = require('./lib/master-record-link');
const { revealAuditLink } = require('./lib/playwright-link-audit');

const TIMEOUT = 20000;

/** A one-page PDF naming the document, so the viewer has real bytes to render. */
function textPdf(label) {
  const content = `BT /F1 12 Tf 40 700 Td (${label}) Tj ET\n`;
  const objects = ['<< /Type /Catalog /Pages 2 0 R >>', '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    `<< /Length ${Buffer.byteLength(content)} >>\nstream\n${content}endstream`];
  let pdf = '%PDF-1.4\n';
  const offsets = [];
  objects.forEach((object, index) => { offsets.push(Buffer.byteLength(pdf)); pdf += `${index + 1} 0 obj\n${object}\nendobj\n`; });
  const xref = Buffer.byteLength(pdf);
  pdf += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${offsets.map(o => `${String(o).padStart(10, '0')} 00000 n \n`).join('')}`;
  return Buffer.from(`${pdf}trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`);
}

function documentStore() {
  const configured = process.env.DOCUMENT_DIR || process.env.RX_FAX_DOCUMENT_DIR;
  if (!configured) throw new h.SkipCheck('Set DOCUMENT_DIR to the installed document directory');
  const real = fs.realpathSync(configured);
  h.assert(fs.statSync(real).isDirectory(), 'DOCUMENT_DIR is not a directory');
  return real;
}

/** Verify suggested-text route dispatch, malformed requests and permission denials with owned preferences and task records. */
async function workflow(s) {
  const { sql, marker, patient, provider, recorder } = s;
  const suggestion = `${marker} recall suggestion`;
  const S = h.sqlString(suggestion);
  const store = documentStore();
  const docFile = path.join(store, `20260101000000${marker}-tickler.pdf`);
  s.cleanup(() => {
    const ticklers = `SELECT tickler_no FROM tickler WHERE demographic_no=${patient}`;
    sql.execute([
      `DELETE FROM tickler_update WHERE tickler_no IN (${ticklers})`,
      `DELETE FROM tickler_comments WHERE tickler_no IN (${ticklers})`,
      `DELETE FROM tickler_link WHERE tickler_no IN (${ticklers})`,
      `DELETE FROM tickler WHERE demographic_no=${patient}`,
      `DELETE FROM tickler_text_suggest WHERE suggested_text=${S} AND creator=${h.sqlString(provider)}`,
      `DELETE FROM ctl_document WHERE module='demographic' AND module_id=${patient}`,
      `DELETE FROM document WHERE docdesc=${h.sqlString(marker)}`,
      `DELETE FROM eChart WHERE demographicNo=${patient}`,
    ].join(';'));
    if (fs.existsSync(docFile)) fs.unlinkSync(docFile);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM tickler WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM tickler_text_suggest WHERE suggested_text=${S})
      + (SELECT COUNT(*) FROM ctl_document WHERE module='demographic' AND module_id=${patient})
      + (SELECT COUNT(*) FROM document WHERE docdesc=${h.sqlString(marker)})`) === '0'
      && !fs.existsSync(docFile), 'Owned tickler, suggestion or document rows were not removed');
  });

  // Saving the suggestion page re-posts every listed suggestion; none of the existing ones may change.
  const baselineMax = Number(sql.value('SELECT COALESCE(MAX(id),0) FROM tickler_text_suggest'));
  const existing = () => JSON.stringify(sql.rows(`SELECT id,suggested_text,active,creator,create_date
    FROM tickler_text_suggest WHERE id<=${baselineMax} ORDER BY id`));
  const before = existing();
  const ownedSuggestion = `SELECT CONCAT(COUNT(*),':',COALESCE(MAX(active),'-')) FROM tickler_text_suggest
    WHERE suggested_text=${S} AND creator=${h.sqlString(provider)} AND id>${baselineMax}`;

  const ticklerList = await s.popup(s.master, masterRecordLink(s.master, '/tickler/ViewTicklerMain').first(), 'tickler-list');
  await ticklerList.waitForLoadState('domcontentloaded');
  async function openAdd() {
    const add = await s.popup(ticklerList, ticklerList.locator('input.btn-primary[onclick*="/tickler/ViewAddTickler"]').first(), 'tickler-add');
    await add.locator('form[name="serviceform"]').waitFor();
    h.assert(await add.locator('form[name="serviceform"] input[name="demographic_no"]').last().inputValue() === patient,
      'The New Tickler popup opened for another patient');
    return add;
  }
  async function openSuggestions(add) {
    const page = await s.popup(add, add.locator('a', { hasText: 'Suggested Text' }).first(), 'tickler-suggested-text');
    await page.locator('select[name="activeText"]').waitFor();
    return page;
  }
  // Save submits, closes the window and reloads the New Tickler opener.
  async function saveSuggestions(page, add) {
    const reloaded = add.waitForEvent('load', { timeout: TIMEOUT });
    const [response] = await Promise.all([
      page.waitForResponse(r => new URL(r.url()).pathname.endsWith('/tickler/EditTicklerTextSuggest') && r.request().method() === 'POST'),
      page.waitForEvent('close', { timeout: TIMEOUT }),
      page.locator('input[name="saveTextChanges"]').click(),
    ]);
    h.assert(response.status() === 200, `Saving suggestions answered HTTP ${response.status()}`);
    await reloaded;
    await add.locator('select[name="suggestedText"]').waitFor();
  }
  const offered = add => add.locator('select[name="suggestedText"] option').evaluateAll(
    (options, text) => options.filter(option => option.textContent.trim() === text).length, suggestion);

  let add;
  await s.step('Suggested Text adds an owned active suggestion and leaves the existing ones untouched', async () => {
    add = await openAdd();
    const page = await openSuggestions(add);
    await page.locator('#newTextSuggest').fill(suggestion);
    await page.locator('input[name="addNewTextSuggest"]').click();
    h.assert(await page.locator('select[name="activeText"] option').evaluateAll(
      (options, text) => options.filter(option => option.textContent.trim() === text).length, suggestion) === 1,
    'Add Text did not list the new suggestion as active');
    await saveSuggestions(page, add);
    await expectValue(sql, ownedSuggestion, '1:1', 'The suggestion was not stored exactly once as active for the user');
    h.assert(existing() === before, 'Saving the suggestion page changed pre-existing suggestions');
  });

  let ticklerNo;
  await s.step('the reloaded New Tickler offers the suggestion and saves it as the owned patient\'s tickler', async () => {
    h.assert(await offered(add) === 1, 'The reloaded New Tickler does not offer the new suggestion');
    await add.locator('select[name="suggestedText"]').selectOption({ label: suggestion });
    h.assert(await add.locator('#ticklerMessage').inputValue() === suggestion, 'Choosing the suggestion did not fill the message');
    await add.locator('select[name="task_assigned_to"]').first().selectOption(provider);
    await add.locator('input.btn-primary[name="Button"]').first().click();
    await add.waitForFunction(() => {
      const frame = document.getElementById('ticklerSubmitFrame');
      return Boolean(frame && frame.contentDocument && frame.contentDocument.getElementById('tickler-save-ok'));
    }, undefined, { timeout: 30000 }).catch(error => { if (!add.isClosed()) throw error; });
    await expectValue(sql, `SELECT COUNT(*) FROM tickler WHERE demographic_no=${patient} AND message=${S}
      AND status='A' AND task_assigned_to=${h.sqlString(provider)}`, '1', 'The tickler from the suggestion was not saved');
    ticklerNo = sql.value(`SELECT tickler_no FROM tickler WHERE demographic_no=${patient} AND message=${S}`);
    if (!add.isClosed()) await add.close();
  });

  await s.step('moving the suggestion to Inactive stores it inactive and New Tickler stops offering it', async () => {
    add = await openAdd();
    const page = await openSuggestions(add);
    const id = sql.value(`SELECT id FROM tickler_text_suggest WHERE suggested_text=${S} AND id>${baselineMax}`);
    await page.locator('select[name="activeText"]').selectOption(id);
    await page.locator('input[name="movetoInactive"]').click();
    h.assert(await page.locator(`select[name="inactiveText"] option[value="${id}"]`).count() === 1, '>> did not move the suggestion');
    await saveSuggestions(page, add);
    await expectValue(sql, ownedSuggestion, '1:0', 'The suggestion was not stored inactive');
    h.assert(await offered(add) === 0, 'New Tickler still offers the inactive suggestion');
    h.assert(existing() === before, 'Saving the suggestion page changed pre-existing suggestions');
    await add.close();
  });

  await s.step('EditTicklerTextSuggest refuses GET with 405 and changes nothing', async () => {
    const id = sql.value(`SELECT id FROM tickler_text_suggest WHERE suggested_text=${S} AND id>${baselineMax}`);
    const response = await authenticatedProbe(s, h.appUrl(s.config.baseUrl,
      `/tickler/EditTicklerTextSuggest?method=updateTextSuggest&activeText=${id}&inactiveText=0`), { maxRedirects: 0 });
    h.assert(response.status() === 405, `GET EditTicklerTextSuggest answered HTTP ${response.status()}`);
    h.assert(sql.value(ownedSuggestion) === '1:0' && existing() === before, 'A refused GET changed suggestions');
  });

  const taskSnapshot=()=>JSON.stringify([
    sql.rows(`SELECT * FROM tickler WHERE tickler_no=${ticklerNo}`),
    sql.rows(`SELECT * FROM tickler_update WHERE tickler_no=${ticklerNo}`),
    sql.rows(`SELECT * FROM tickler_comments WHERE tickler_no=${ticklerNo}`),
    sql.rows(`SELECT * FROM ticklerdocs WHERE tickler_id=${ticklerNo}`),
  ]);
  await s.step('Tickler routes refuse cross-operation dispatch and malformed suggested-text lists without writes',async()=>{
    h.assert(/^[1-9]\d*$/.test(ticklerNo),'Ambiguous owned task identity');
    const initial=taskSnapshot(),id=sql.value(`SELECT id FROM tickler_text_suggest WHERE suggested_text=${S} AND id>${baselineMax}`);
    const day=sql.value(`SELECT DATE_FORMAT(service_date,'%Y-%m-%d') FROM tickler WHERE tickler_no=${ticklerNo}`);
    for(const [route,form] of [
      ['EditTicklerTextSuggest',{method:'editTickler',ticklerNo,status:'C',priority:'High',assignedToProviders:provider,xml_appointment_date:day}],
      ['EditTickler',{method:'updateTextSuggest',activeText:id,inactiveText:'0'}],
      ['EditTicklerTextSuggest',{method:'updateTextSuggest'}],
    ]) {
      const response=await authenticatedProbe(s,h.appUrl(s.config.baseUrl,'/tickler/'+route),
        {method:'POST',allowPost:true,mutatingPost:true,form});
      try {h.assert(response.status()===400,route+' did not refuse the wrong/malformed operation');}
      finally {await response.dispose();}
      h.assert(taskSnapshot()===initial&&sql.value(ownedSuggestion)==='1:0'&&existing()===before,'Refused route changed clinical or suggestion records');
    }
  });

  await s.step('revoked Tickler update rights answer 403 and preserve the open draft and all task rows',async()=>{
    const loginMarker='FAKE-PW'+randomBytes(8).toString('hex'),role=loginMarker+'-ro',q=h.sqlString;
    const fixture=throwawayLoginFixture({sql,marker:loginMarker,provider,testUser:s.config.testUser});
    let roleOwned=false;
    s.cleanup(()=>{
      fixture.cleanup();
      if(roleOwned) {
        h.assert(sql.value(`SELECT COUNT(*) FROM secUserRole WHERE role_name=${q(role)}`)==='0','Owned role still has users');
        sql.execute(`DELETE FROM secObjPrivilege WHERE roleUserGroup=${q(role)};DELETE FROM secRole WHERE role_name=${q(role)} AND description=${q(loginMarker)}`);
        h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM secRole WHERE role_name=${q(role)})+(SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup=${q(role)})`)==='0','Owned permission role remains');
      }
    });
    h.assert(sql.value(`SELECT COUNT(*) FROM secRole WHERE role_name=${q(role)}`)==='0','Permission role collision');
    roleOwned=true;
    const grants=[['_tickler','w'],['_appointment','r'],['_msg','r'],['_demographic','r'],['_search','r']];
    sql.execute(`INSERT INTO secRole(role_name,description) VALUES(${q(role)},${q(loginMarker)});
      INSERT INTO secObjPrivilege(roleUserGroup,objectName,privilege,priority,provider_no)
      VALUES ${grants.map(([object,right])=>`(${q(role)},${q(object)},${q(right)},0,${q(provider)})`).join(',')}`);
    fixture.create({roleNames:[role]});
    const context=await h.newContext(s.context.browser(),s.config);s.cleanup(()=>context.close());
    context.on('page',page=>h.wireStrictPage(page,'tickler-refusals',recorder));
    await h.login(context,{...s.config,testUser:fixture.username},recorder);
    const edit=await context.newPage();
    const opening=await edit.goto(h.appUrl(s.config.baseUrl,'/tickler/ViewTicklerEdit?tickler_no='+ticklerNo));
    h.assert(opening.status()===200,'Initial owned write role could not open the editor');
    const draft=loginMarker+' unsaved permission draft';await edit.locator('#newMessage').fill(draft);
    const initial=taskSnapshot();
    sql.execute(`UPDATE secObjPrivilege SET privilege='r' WHERE roleUserGroup=${q(role)} AND objectName='_tickler' AND privilege='w'`);
    const beforeRefusal={http:new Set(recorder.badResponses),console:new Set(recorder.consoleIssues)};
    const [response]=await Promise.all([
      edit.waitForResponse(r=>r.request().method()==='POST'&&new URL(r.url()).pathname.endsWith('/tickler/EditTickler')),
      edit.locator('input[name="updateTickler"]').click(),
    ]);
    h.assert(response.status()===403,'A revoked update privilege did not answer 403');
    await edit.locator('#error').waitFor({state:'visible'});
    h.assert(await edit.locator('#newMessage').inputValue()===draft&&!edit.isClosed(),'Permission refusal discarded the draft or closed the editor');
    h.assert(await edit.locator('#error').innerText()!==''&&taskSnapshot()===initial,'Permission refusal was silent or changed task rows');
    await require('./lib/tickler-refusal-diagnostics').acknowledgeTickler403(recorder,{
      before:beforeRefusal,response,page:edit,expectedUrl:h.appUrl(s.config.baseUrl,'/tickler/EditTickler'),ticklerNo,label:'tickler-refusals',
    });
    console.log('  PASS tickler-refusals: reconciled the exact owned iframe 403 after UI and no-write checks');
    const reader={...s,context};
    for(const [route,options] of [
      ['/tickler/EditTicklerTextSuggest',{method:'POST',allowPost:true,mutatingPost:true,form:{method:'updateTextSuggest'}}],
      ['/tickler/AddTickler',{method:'POST',allowPost:true,mutatingPost:true,form:{demo:s.patient,message:loginMarker}}],
      ['/tickler/ForwardDemographicTickler?demographic_no='+s.patient,{}],
    ]) {
      const denied=await authenticatedProbe(reader,h.appUrl(s.config.baseUrl,route),options);
      try {h.assert(denied.status()===403&&(await denied.text()).includes('carlos-permission-denied'),'Tickler privilege denial did not use the explicit 403 response');}
      finally {await denied.dispose();}
      h.assert(taskSnapshot()===initial&&sql.value(ownedSuggestion)==='1:0'&&existing()===before,'Denied action changed owned or control records');
    }
    await context.close();
  });

  await s.step('literal zero survives adding another suggestion, saving and moving to Inactive', async () => {
    const zeroStart = sql.value('SELECT COALESCE(MAX(id),0) FROM tickler_text_suggest');
    const extraText = `${marker} after zero`;
    const owned = `id>${zeroStart} AND creator=${h.sqlString(provider)}
      AND suggested_text IN ('0',${h.sqlString(extraText)})`;
    s.cleanup(() => {
      sql.execute(`DELETE FROM tickler_text_suggest WHERE ${owned}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM tickler_text_suggest WHERE ${owned}`) === '0', 'Numeric-text fixture was not removed');
    });
    add = await openAdd();
    let page = await openSuggestions(add);
    for (const text of ['0', extraText]) {
      await page.locator('#newTextSuggest').fill(text);
      await page.locator('input[name="addNewTextSuggest"]').click();
    }
    await saveSuggestions(page, add);
    await expectValue(sql, `SELECT COUNT(*) FROM tickler_text_suggest WHERE ${owned} AND active=1`, '2',
      'Literal zero or its following suggestion was lost on save');
    const zeroId = sql.value(`SELECT id FROM tickler_text_suggest WHERE ${owned} AND suggested_text='0'`);
    h.assert(/^[1-9]\d*$/.test(zeroId), 'Literal zero did not receive a suggestion identity');
    page = await openSuggestions(add);
    await page.locator('select[name="activeText"]').selectOption(zeroId);
    await page.locator('input[name="movetoInactive"]').click();
    await saveSuggestions(page, add);
    await expectValue(sql, `SELECT active FROM tickler_text_suggest WHERE id=${zeroId}`, '0',
      'Literal zero was not moved to Inactive');
    page = await openSuggestions(add);
    h.assert(await page.locator(`select[name="inactiveText"] option[value="${zeroId}"]`).innerText() === '0',
      'Reopened Inactive list lost literal zero');
    h.assert(existing() === before, 'Numeric-text saves changed existing suggestions');
    await page.close();
    await add.close();
  });

  const workflowLink = s.schedule.locator('a', { hasText: /^\s*WorkFlow\s*$/ });
  if (await workflowLink.count() === 0) {
    console.log('  SKIP workflow-tickler-suggested-text: WorkFlow list (WORKFLOW property is off; no top-bar entry)');
  } else {
    await s.step('Schedule > WorkFlow opens the WorkFlow list', async () => {
      const page = await s.popup(s.schedule, workflowLink.first(), 'workflow-list');
      await page.locator('#scrollNumber1').waitFor();
      await h.assertNotErrorPage(page, 'the WorkFlow list');
      h.assert((await page.locator('.MainTableTopRowLeftColumn').innerText()).trim() === 'workFlow', 'The WorkFlow list did not render');
    });
  }

  await s.step('E-Chart document > open ticklers > Complete (DbTicklerDemoMain) completes the owned tickler', async () => {
    const owner = fs.statSync(store);
    fs.writeFileSync(docFile, textPdf(marker), { flag: 'wx', mode: 0o640 });
    fs.chownSync(docFile, owner.uid, owner.gid);
    const documentNo = sql.value(`INSERT INTO document (doctype,docdesc,docfilename,doccreator,responsible,source,updatedatetime,
        status,contenttype,contentdatetime,public1,observationdate,number_of_pages,restrictToProgram,abnormal)
      VALUES ('others',${h.sqlString(marker)},${h.sqlString(path.basename(docFile))},${h.sqlString(provider)},${h.sqlString(provider)},
        '',NOW(),'A','application/pdf',NOW(),0,CURDATE(),1,0,0); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(documentNo), 'The document fixture was not created');
    sql.execute(`INSERT INTO ctl_document (module,module_id,document_no,status) VALUES ('demographic',${patient},${documentNo},'A')`);
    const chart = await s.chart();
    const link = chart.locator(`#leftNavBar a[onclick*="segmentID=${documentNo}'"], #rightNavBar a[onclick*="segmentID=${documentNo}'"]`).first();
    // Where the Documents panel files documents into collapsed folders by type (#4741, the provider's eChart
    // preference, on by default; release/2026.08 has no folders): open the document's folder first, as
    // document-pagination does. With no folder to open this reveals nothing.
    await link.waitFor({ state: 'attached', timeout: TIMEOUT });
    await revealAuditLink(chart, link, TIMEOUT);
    // The trailing date <span> overlays the link's centre (as in the eChart navbar), so click its start.
    const viewer = await ui.clickOpensPopup(chart, link,
      { context: s.context, recorder, label: 'show-document', timeout: TIMEOUT, position: { x: 4, y: 4 } });
    const alert = viewer.locator('.alert-info', { hasText: suggestion });
    await alert.waitFor();
    // Last on purpose: on this release the patient tickler list fails to render (see the report).
    const list = await s.popup(viewer, alert.locator('a.alert-link', { hasText: 'open ticklers' }), 'tickler-demo-main')
      .catch(error => { throw new Error(`The patient tickler list (ViewTicklerDemoMain) did not render for a patient with a tickler: ${error.message}`); });
    const box = list.locator(`form[name="ticklerform"] input[name="checkbox"][value="${ticklerNo}"]`);
    await box.check();
    await Promise.all([
      list.waitForURL(/\/tickler\/ViewTicklerMain\?/),
      list.locator('form[name="ticklerform"] input[type="button"][value="Complete"]').click(),
    ]);
    await expectValue(sql, `SELECT status FROM tickler WHERE tickler_no=${ticklerNo}`, 'C', 'Complete did not mark the tickler completed');
    h.assert(new URL(list.url()).searchParams.get('demoview') === patient, 'Complete returned to another patient\'s list');
  });
}

if (require.main === module) runWorkflow('workflow-tickler-suggested-text', workflow, { openPatient: true });
module.exports = { workflow };
