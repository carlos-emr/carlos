#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const h=require('./lib/playwright-harness');
const {runWorkflow}=require('./lib/workflow-session');
const {prepareRx}=require('./lib/rx-ui-workflow');
const {stageCustomDrugSettled}=require('./rx-stash-patient-isolation-playwright-checks');
const {viewScriptFrame}=require('./rx-drug-name-quotes-playwright-checks');
const {noteBodyTracker}=require('./gap-encounter-rx-script-notes-playwright-checks');
const { randomInt } = require('node:crypto');
const { stageRxFaxAccount, cleanupRxFaxAccount } = require('./rx-fax-account-fixture');

// A sender alone is insufficient. Without a destination ViewScript2 disables
// every option, and without senders the selector is empty.
function stageFaxRoute(s) {
  const { sql, marker, patient } = s;
  const sender = stageRxFaxAccount(sql, '555' + String(randomInt(10000000)).padStart(7, '0'));
  s.cleanup(() => cleanupRxFaxAccount(sql, sender));
  const pharmacy = sql.insertId(`INSERT INTO pharmacyInfo (uid,name,address,city,province,postalCode,fax,status)
    VALUES (0,?,'1 Fixture Lane','Fixture City','ON','M1A 1A1','4165550100','1')`, [marker]);
  s.cleanup(() => {
    sql.execute('DELETE FROM demographicPharmacy WHERE demographic_no=? AND pharmacyID=?', [patient, pharmacy]);
    h.assert(sql.value('SELECT COUNT(*) FROM demographicPharmacy WHERE pharmacyID=?', [pharmacy]) === '0',
      'Another patient is linked to the preview pharmacy');
    sql.execute('DELETE FROM pharmacyInfo WHERE recordID=? AND name=?', [pharmacy, marker]);
    h.assert(sql.value('SELECT COUNT(*) FROM pharmacyInfo WHERE recordID=?', [pharmacy]) === '0',
      'The preview pharmacy was not removed');
  });
  sql.execute(`INSERT INTO demographicPharmacy (pharmacyID,demographic_no,status,addDate,preferredOrder,consentToContact)
    VALUES (?,?,'1',NOW(),1,0)`, [pharmacy, patient]);
  return { sender: sender.faxNumber, pharmacy };
}

async function checkEarlyFax(view, sender) {
  await view.frameLocator('#preview').getByText('Loading preview', { exact: true }).waitFor();
  await view.evaluate(number => {
    const select = document.getElementById('faxNumber');
    const notice = document.getElementById('rxPreviewLoading');
    const owned = select?.querySelector(`option[value="${number}"]`);
    if (!owned || owned.disabled || !hasFaxNumber || !hasFaxSenderAccount) {
      throw new Error('The synthetic sender and destination are not eligible');
    }
    const original = { index: select.selectedIndex, unload: window.onbeforeunload, print: window.onPrint2 };
    const unload = () => undefined;
    let attempted = false;
    function verifyRefusal(scenario, expectWarning) {
      if (!notice.hidden) throw new Error('Unexpected preview warning before ' + scenario);
      const refused = sendFax(false) === false;
      const warned = !notice.hidden;
      if (!refused || attempted || faxSubmissionPending || window.onbeforeunload !== unload || warned !== expectWarning) {
        throw new Error('Unexpected early fax state or warning with ' + scenario);
      }
    }
    // Model unavailable senders in this frame only. Keep the real options
    // for the loading warning, and fail if the code tries to transmit.
    const empty = select.cloneNode(false);
    try {
      window.onPrint2 = () => { attempted = true; };
      window.onbeforeunload = unload;
      select.replaceWith(empty);
      verifyRefusal('no senders', false);
      const disabled = owned.cloneNode(true);
      disabled.disabled = true;
      empty.add(disabled);
      empty.selectedIndex = -1;
      verifyRefusal('only disabled senders', false);
      empty.replaceWith(select);
      select.value = number;
      verifyRefusal('the selected sender', true);
    } finally {
      if (empty.isConnected) empty.replaceWith(select);
      select.selectedIndex = original.index;
      window.onbeforeunload = original.unload;
      window.onPrint2 = original.print;
    }
  }, sender);
  await view.locator('#rxPreviewLoading').waitFor({ state: 'visible' });
}

async function workflow(s) {
  const { sender, pharmacy } = stageFaxRoute(s);
  const f=await prepareRx(s),rx=await f.open();
  const consumeNoteBodies=noteBodyTracker(rx,s.recorder);
  const note=s.marker+' loading-preview notes';
  const key=await stageCustomDrugSettled(rx,s.marker+' preview');
  await rx.locator('#instructions_'+key).fill('1 tab PO OD');
  await rx.locator('label[for="jsonDxSearch_'+key+'"]').click();
  await rx.waitForLoadState('networkidle');
  let intercepted=false;
  // Supply a loading document without the preview form, then request the real preview below.
  // Delaying the route itself can be superseded by the native signature refresh and cancel it.
  const handler=async route=>{intercepted=true;await route.fulfill({status:200,contentType:'text/html',body:'<!doctype html><html><body>Loading preview</body></html>'});};
  await s.context.route('**/rx/ViewPreview2?**',handler);
  try {
    const [saved]=await Promise.all([rx.waitForResponse(r=>r.request().method()==='POST'&&r.url().includes('parameterValue=updateSaveAllDrugs')),rx.locator('#saveButton').click()]);
    h.assert(saved.status()===200,'The owned prescription was not saved');
    const script=(await saved.json()).scriptId,view=await viewScriptFrame(rx);
    await view.locator('#additionalNotes').waitFor();
    await view.waitForFunction(()=>typeof signatureAssociationPending !== 'undefined' && !signatureAssociationPending && !signatureAssociationFailed);
    await s.step('early fax preserves state and notes save while the real preview is loading',async()=>{
      h.assert(intercepted,'The real preview was not held');
      h.assert(new URL(view.url()).searchParams.get('pharmacyId') === pharmacy, 'The preview used another pharmacy');
      await checkEarlyFax(view, sender);
      h.assert(s.sql.value('SELECT COUNT(*) FROM faxes WHERE demographicNo=?', [s.patient]) === '0',
        'An early fax was queued');
      await view.locator('#additionalNotes').fill(note);
      await view.locator('#saveAdditionalNotes').click();
      await view.evaluate(()=>pendingNotesSave);
      h.assert(s.sql.value(`SELECT rx_comments FROM prescription WHERE script_no=${Number(script)} AND demographic_no=${s.patient}`)===note,'Notes did not save independently of the loading preview');
      h.assert(await view.locator('#additionalNotesSaveError').isHidden(),'A confirmed notes save remained in error');
      // Consume only the existing Chromium empty-204 body artefact after durable acknowledgement.
      await consumeNoteBodies();
    });
    await s.context.unroute('**/rx/ViewPreview2?**',handler);
    await view.locator('#preview').evaluate(frame=>{frame.src=frame.src;});
    await view.frameLocator('#preview').locator('#preview2Form').waitFor();
    // The form is attached before the iframe's load event applies notes and clears the notice.
    await view.locator('#rxPreviewLoading').waitFor({state:'hidden'});
    await view.frameLocator('#preview').locator('#additNotes').filter({hasText:note}).waitFor();
    await rx.waitForLoadState('networkidle');
  } finally { await s.context.unroute('**/rx/ViewPreview2?**',handler); }
}
if(require.main===module)runWorkflow('rx-preview-loading-notes',workflow);
module.exports={workflow};
