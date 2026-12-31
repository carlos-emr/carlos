#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Issue #3336. Exercise the picker, bypass it with authenticated form POSTs, and
// verify rejected creates/updates preserve entered clinical data without writing history.
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const fs = require('node:fs');
const path = require('node:path');

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  let service;
  let lab;
  const specialists = [];
  const captures = new Map();
  // On the application host, remove only byte-verified drawings owned by this run.
  const tempRoot = process.env.CONSULT_APPLICATION_TEMP_DIR
    ? fs.realpathSync(process.env.CONSULT_APPLICATION_TEMP_DIR) : null;
  s.cleanup(() => {
    if (tempRoot) for (const [id, bytes] of captures) {
      const filename = path.join(tempRoot, `signature_${id}.jpg`);
      if (!fs.existsSync(filename)) continue;
      h.assert(fs.lstatSync(filename).isFile() && fs.readFileSync(filename).equals(bytes),
        'Captured signature file changed; refusing to remove it');
      fs.unlinkSync(filename);
    }
    sql.execute(`DELETE FROM consultdocs WHERE requestId IN
      (SELECT requestId FROM consultationRequests WHERE demographicNo=${patient});
      DELETE FROM consultationRequestExtArchive WHERE requestId IN
      (SELECT requestId FROM consultationRequests WHERE demographicNo=${patient});
      DELETE FROM consultationRequestExt WHERE requestId IN
      (SELECT requestId FROM consultationRequests WHERE demographicNo=${patient});
      DELETE FROM consultationRequestsArchive WHERE demographicNo=${patient};
      DELETE FROM consultationRequests WHERE demographicNo=${patient};
      DELETE FROM DigitalSignature WHERE demographicId=${patient}`);
    if (service) {
      sql.execute(`DELETE FROM serviceSpecialists WHERE serviceId=${service};
        DELETE FROM consultationServices WHERE serviceId=${service}`);
    }
    if (lab) sql.execute(`DELETE FROM patientLabRouting WHERE lab_no=${lab} AND lab_type='HL7';
      DELETE FROM providerLabRouting WHERE lab_no=${lab} AND lab_type='HL7';
      DELETE FROM hl7TextInfo WHERE lab_no=${lab}; DELETE FROM hl7TextMessage WHERE lab_id=${lab}`);
    for (const id of specialists) sql.execute(`DELETE FROM professionalSpecialists WHERE specId=${id}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM consultationRequests WHERE demographicNo=${patient}`) === '0',
      'Owned consultation fixtures remain');
  });
  service = h.insertId(sql, `INSERT INTO consultationServices(serviceDesc,active)
    VALUES(${h.sqlString(marker)},'1')`, 'consultation service');
  for (const deleted of [0, 1]) {
    specialists.push(h.insertId(sql, `INSERT INTO professionalSpecialists(fName,lName,deleted)
      VALUES('Consultant',${h.sqlString(`${marker}-${deleted}`)},${deleted})`, 'specialist'));
  }
  const [active, inactive] = specialists;
  sql.execute(`INSERT INTO serviceSpecialists(serviceId,specId) VALUES(${service},${active}),(${service},${inactive})`);

  const stamp = '20261019100000';
  const message = [
    `MSH|^~\\&|PATHL7|CW|CARLOS|TEST|${stamp}||ORU^R01|${marker}|P|2.3`,
    `PID||9999999999|9999999999||${marker}^FAKE||19800101|F`,
    `OBR|1||${marker}|CHEM^Chemistry||${stamp}|${stamp}|||||||${stamp}||99999^FAKE^DOC||||||${stamp}||CHEM4|F`,
    `OBX|1|NM|2345-7^Glucose Random||5.2|mmol/L|3.3-7.7|N|||F|||${stamp}`,
  ].join('\r');
  lab = h.insertId(sql, `INSERT INTO hl7TextMessage(fileUploadCheck_id,message,type,serviceName,created)
    VALUES(0,${h.sqlString(Buffer.from(message).toString('base64'))},'PATHL7','CONSULTTEST',NOW())`, 'owned lab');
  sql.execute(`INSERT INTO hl7TextInfo(lab_no,sex,result_status,final_result_count,obr_date,priority,
      requesting_client,discipline,last_name,first_name,report_status,accessionNum)
    VALUES(${lab},'F','A',1,NOW(),'R','FAKE, DOC','CHEM',${h.sqlString(marker)},'FAKE','F',${h.sqlString(marker)});
    INSERT INTO patientLabRouting(demographic_no,lab_no,lab_type,created) VALUES(${patient},${lab},'HL7',NOW());
    INSERT INTO providerLabRouting(provider_no,lab_no,status,lab_type) VALUES(${h.sqlString(provider)},${lab},'N','HL7')`);

  const list = await s.context.newPage();
  h.wireStrictPage(list, 'patient-consultations', s.recorder);
  await list.goto(`${s.config.baseUrl}/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=${patient}`);
  let form = await s.popup(list, list.getByRole('link', { name: /New Consultation/i }), 'consultant-validation');
  const waitForm = async () => {
    await form.locator('#specialistInput').waitFor();
    await form.waitForFunction(() => typeof allSpecialistsData !== 'undefined' && allSpecialistsData.length > 0);
    await form.waitForLoadState('networkidle');
  };
  await waitForm();
  async function pick(selector, text) {
    await form.locator(selector).click();
    await form.locator(selector).fill(text);
    await form.locator('.ui-autocomplete:visible .ui-menu-item').filter({ hasText: text }).first().click();
    await form.waitForLoadState('networkidle');
  }
  const reason = `${marker} entered referral reason`;
  const clinical = `${marker} clinical information`;
  await pick('#serviceInput', marker);
  h.assert(await form.locator('#service').inputValue() === service, 'Picker selected a service outside the owned fixture');
  await form.locator('[name="reasonForConsultation"]').fill(reason);
  await form.locator('[name="clinicalInformation"]').fill(clinical);

  await s.step('browser requires a selected consultant and clears stale picker ids', async () => {
    const dialogs = await h.withExpectedDialogs(form, () => form.locator('[name="submitSaveOnly"]').click());
    h.assert(dialogs.some(d => /active consultant/.test(d.text)), 'Missing consultant was not explained');
    h.assert(await form.evaluate(id => !allSpecialistsData.some(s => String(s.specId) === id), inactive),
      'Inactive consultant remained in the picker');
    await pick('#specialistInput', `${marker}-0`);
    h.assert(await form.locator('#specialist').inputValue() === active, 'Picker did not select the active specialist');
    await form.locator('#specialistInput').fill('Changed unselected name');
    h.assert(await form.locator('#specialist').inputValue() === '', 'Edited name retained a stale consultant id');
    h.assert(sql.value(`SELECT COUNT(*) FROM consultationRequests WHERE demographicNo=${patient}`) === '0',
      'Browser validation created a referral');
  });

  if (!(await form.locator('#collapseLetterhead').isVisible())) {
    await form.locator('a[href="#collapseLetterhead"]').click();
    await form.locator('#collapseLetterhead').waitFor({ state: 'visible' });
  }
  const letterhead = await form.locator('#letterheadName').evaluate(select => {
    const option = Array.from(select.options).find(option => option.value && option.value !== select.value);
    return option ? option.value : select.value;
  });
  await form.locator('#letterheadName').selectOption(letterhead);
  const letterheadFields = ['letterheadName', 'letterheadAddress', 'letterheadPhone', 'letterheadFax'];
  const savedLetterhead = {};
  for (const field of letterheadFields) savedLetterhead[field] = await form.locator(`#${field}`).inputValue();
  const willBook = await form.locator('#patientWillBook').count() > 0;
  if (willBook) await form.locator('#patientWillBook').check();
  async function openAttachments() {
    await form.locator('#attachDocumentPanelBtn').click();
    await form.locator('#attachDocumentsForm').waitFor({ state: 'visible' });
  }
  async function closeAttachments() {
    await form.locator('.ui-dialog .save-and-close-button').click();
    await form.locator('#attachDocumentsForm').waitFor({ state: 'hidden' });
  }
  await openAttachments();
  await form.locator(`#labNoHL7${lab}`).check();
  await closeAttachments();

  async function reject(id, operation, requestId) {
    const dialogs = await h.withExpectedDialogs(form, async () => {
      await Promise.all([
        form.waitForNavigation({ waitUntil: 'load' }),
        form.evaluate(({ id, operation }) => {
          const f = document.getElementById('EctConsultationFormRequest2Form');
          f.elements.specialist.value = id || '';
          f.elements.specialist.disabled = id === null;
          f.action = f.action.replace(/[^/]+$/, operation);
          f.requestSubmit(); // bypass the button's checkForm to exercise the server
        }, { id, operation }),
      ]);
    });
    h.assert(dialogs.some(d => /active consultant/.test(d.text)), 'Server did not explain the consultant rejection');
    await waitForm();
    h.assert(await form.locator('[name="reasonForConsultation"]').inputValue() === reason, 'Referral reason was lost');
    h.assert(await form.locator('[name="clinicalInformation"]').inputValue() === clinical, 'Clinical information was lost');
    h.assert(await form.locator('#service').inputValue() === service, 'Service selection was lost');
    h.assert(await form.locator('#serviceInput').inputValue() === marker, 'Service name was lost');
    if (!requestId) {
      for (const field of letterheadFields) h.assert(await form.locator(`#${field}`).inputValue() === savedLetterhead[field],
        `${field} was overwritten on the retry form`);
      if (willBook) h.assert(await form.locator('#patientWillBook').isChecked(), 'Patient will book choice was lost');
    }
    h.assert(await form.locator('#specialist').inputValue() === '', 'Retry did not require a fresh active selection');
    h.assert(await form.locator('ul.ui-autocomplete:visible').count() === 0,
      'Restoring the service opened a suggestion menu over the consultant picker');
    h.assert(await form.locator(requestId ? '[name="update"]' : '[name="submitSaveOnly"]').count() === 1,
      'Retry form changed the save operation from create to update or vice versa');
    h.assert(sql.value(`SELECT COUNT(*) FROM consultationRequestsArchive WHERE demographicNo=${patient}`) === '0',
      'Rejected update wrote an archive');
    h.assert(sql.value(`SELECT COUNT(*) FROM consultationRequests WHERE demographicNo=${patient}`) === (requestId ? '1' : '0'),
      'Rejected save changed the referral count');
    h.assert(sql.value(`SELECT COUNT(*) FROM DigitalSignature WHERE demographicId=${patient}`) === '0',
      'Rejected save wrote a signature');
  }
  async function drawSignature() {
    if (!(await form.locator('#signatureFrame').isVisible())) {
      await form.locator('a[onclick*="signatureFrame"]').click();
    }
    const pad = form.frameLocator('iframe[src*="/signature_pad/tabletSignature"]');
    const canvas = pad.locator('#canvas');
    await canvas.scrollIntoViewIfNeeded();
    const box = await canvas.boundingBox();
    h.assert(box, 'Manual signature pad is not visible');
    await form.mouse.move(box.x + 30, box.y + 30);
    await form.mouse.down();
    await form.mouse.move(box.x + 180, box.y + 65, { steps: 20 });
    await form.mouse.up();
    const id = await pad.locator('[name="signatureRequestId"]').inputValue();
    h.assert(/^[a-zA-Z0-9]+$/.test(id), 'Invalid owned signature capture key');
    const bytes = Buffer.from((await canvas.evaluate(element => element.toDataURL('image/png'))).split(',')[1], 'base64');
    captures.set(id, bytes);
    const uploaded = form.waitForResponse(response => response.request().method() === 'POST'
      && new URL(response.url()).pathname.endsWith('/signature_pad/SaveSignatureUpload'));
    await pad.locator('#save').click();
    h.assert((await uploaded).status() === 200, 'Manual signature upload failed');
    await form.waitForFunction(() => document.getElementById('newSignature').value === 'true'
      && document.getElementById('signatureImg').value === document.getElementById('newSignatureImg').value);
    return {
      id,
      provider: await form.locator('#signatureProviderNo').inputValue(),
      bytes,
    };
  }
  async function assertRetainedSignature(captured) {
    h.assert(await form.locator('#signatureImg').inputValue() === captured.id, 'Captured signature reference was lost');
    h.assert(await form.locator('#newSignatureImg').inputValue() === captured.id, 'Capture key changed on retry');
    h.assert(await form.locator('#newSignature').inputValue() === 'true', 'Retry switched the drawing to a stamp');
    h.assert(await form.locator('#signatureProviderNo').inputValue() === captured.provider, 'Signing provider changed on retry');
    const padUrl = await form.locator('iframe[src*="/signature_pad/tabletSignature"]').getAttribute('src');
    h.assert(new URL(padUrl, form.url()).searchParams.get('signatureRequestId') === captured.id,
      'Retry signature pad uses a different capture key');
    await form.waitForFunction(() => {
      const img = document.getElementById('signatureImgTag');
      return img.complete && img.naturalWidth === 500 && img.naturalHeight === 100 && img.getClientRects().length > 0;
    });
    const imageUrl = await form.locator('#signatureImgTag').getAttribute('src');
    const response = await s.context.request.get(new URL(imageUrl, form.url()).href);
    try {
      h.assert(response.ok() && (await response.body()).equals(captured.bytes), 'Retry preview is not the captured drawing');
    } finally { await response.dispose(); }
  }
  async function assertSavedSignature(captured, requestId) {
    const signatureId = sql.value(`SELECT signature_img FROM consultationRequests WHERE requestId=${requestId}
      AND demographicNo=${patient}`);
    h.assert(/^[1-9]\d*$/.test(signatureId), 'Consultation was saved without the pending signature');
    h.assert(sql.value(`SELECT COUNT(*) FROM DigitalSignature WHERE id=${signatureId} AND demographicId=${patient}`) === '1',
      'Signature was not persisted for the owned patient');
    const response = await s.context.request.get(`${s.config.baseUrl}/imageRenderingServlet?source=signature_stored&digitalSignatureId=${signatureId}`);
    try {
      h.assert(response.ok() && (await response.body()).equals(captured.bytes), 'Saved signature differs from the original drawing');
    } finally { await response.dispose(); }
  }
  await s.step('server rejects missing, malformed, nonexistent and inactive consultant ids on create', async () => {
    const absent = String(Number(sql.value('SELECT MAX(specId) FROM professionalSpecialists')) + 1000);
    await reject(null, 'RequestConsultationCreate');
    h.assert(await form.locator(`#delegate_labNoHL7${lab}`).inputValue() === `HL7:${lab}`, 'Lab selection was lost on retry');
    await openAttachments();
    h.assert(await form.locator(`#labNoHL7${lab}`).isChecked(), 'Retained lab was not checked in the dialog');
    await form.locator(`#labNoHL7${lab}`).uncheck();
    await closeAttachments();
    h.assert(await form.locator(`#entry_labNoHL7${lab}`).count() === 0, 'Retained lab could not be removed');
    // CRS rule 942220 blocks integer-overflow payloads before the controller; the Java tests cover that boundary.
    for (const id of ['', '0', 'abc', '-1', absent, inactive]) await reject(id, 'RequestConsultationCreate');
  });
  let captured;
  await s.step('manual signature survives consultant rejection with the same capture key and preview', async () => {
    await pick('#specialistInput', `${marker}-0`);
    captured = await drawSignature();
    await reject(inactive, 'RequestConsultationCreate');
    await assertRetainedSignature(captured);
  });
  await s.step('active directory selection saves a consultation with its original manual signature', async () => {
    await pick('#specialistInput', `${marker}-0`);
    h.assert(await form.locator('#specialist').inputValue() === active, 'Retry picker did not select the active consultant');
    const saved = form.waitForResponse(response => response.request().method() === 'POST'
      && new URL(response.url()).pathname.endsWith('/encounter/RequestConsultationCreate'), {timeout: 30000});
    await form.locator('[name="submitSaveOnly"]').click({timeout: 10000});
    await saved;
    await form.waitForLoadState('domcontentloaded');
    h.assert(/has been\s+Created/i.test(await form.locator('body').innerText()), 'Valid consultation was not confirmed');
    h.assert(sql.value(`SELECT specId FROM consultationRequests WHERE demographicNo=${patient}`) === active,
      'Active consultant was not persisted');
    await assertSavedSignature(captured, sql.value(`SELECT requestId FROM consultationRequests WHERE demographicNo=${patient}`));
    await form.close();
  });
  await s.step('legacy unassigned consultation remains readable and invalid updates preserve it', async () => {
    const requestId = sql.value(`SELECT requestId FROM consultationRequests WHERE demographicNo=${patient}`);
    // Model an unassigned historical referral whose service was later deactivated.
    sql.execute(`UPDATE consultationRequests SET specId=NULL, signature_img=NULL WHERE requestId=${requestId};
      UPDATE consultationServices SET active='02' WHERE serviceId=${service};
      DELETE FROM DigitalSignature WHERE demographicId=${patient}`);
    form = await s.context.newPage();
    h.wireStrictPage(form, 'legacy-unassigned', s.recorder);
    await form.goto(`${s.config.baseUrl}/encounter/ViewRequest?requestId=${requestId}`);
    await waitForm();
    h.assert(await form.locator('[name="reasonForConsultation"]').inputValue() === reason, 'Legacy referral is unreadable');
    h.assert(await form.locator('#serviceInput').inputValue() === marker, 'Legacy inactive service name was lost');
    for (const id of ['', 'abc', inactive]) await reject(id, 'RequestConsultationUpdate', requestId);
    h.assert(sql.value(`SELECT IFNULL(specId,'unassigned') FROM consultationRequests WHERE requestId=${requestId}`) === 'unassigned',
      'Rejected update changed the legacy consultant');
    captured = await drawSignature();
    await reject(inactive, 'RequestConsultationUpdate', requestId);
    await assertRetainedSignature(captured);
    await pick('#specialistInput', `${marker}-0`);
    await Promise.all([form.waitForNavigation({ waitUntil: 'load' }), form.locator('[name="update"]').click()]);
    h.assert(sql.value(`SELECT specId FROM consultationRequests WHERE requestId=${requestId}`) === active,
      'Valid update did not assign the consultant');
    h.assert(sql.value(`SELECT COUNT(*) FROM consultationRequestsArchive WHERE requestId=${requestId}`) === '1',
      'Valid update did not archive exactly once');
    await assertSavedSignature(captured, requestId);
  });
}

if (require.main === module) runWorkflow('consultation-consultant-validation', workflow, { openPatient: true });
module.exports = { workflow };
