#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Specialist contact concurrent edit conflict (409) and invalid structured address refusal (400) (#6134).
 *
 * Seeds an owned `professionalSpecialists` row with a structured 5-part address:
 * 1. Opens the same specialist editor in two tabs (both capturing the initial `specialistEditVersion`).
 * 2. Tab A saves a valid update (phone change) cleanly (HTTP 200), advancing the stored version.
 * 3. Tab B submits its stale edit -> server returns HTTP 409, renders `.alert.alert-danger[role="alert"]`,
 *    keeps Tab B's typed fields on screen so the user can copy them, and leaves Tab A's committed phone intact.
 * 4. Reloading a fresh editor and submitting a street containing a comma returns HTTP 400 with the
 *    structured address refusal and leaves the stored specialist untouched.
 */
const h = require('./lib/playwright-harness');
const { urlFor } = require('./lib/authz-read-probe');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { runWorkflow } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const lastName = `${marker}Spec`;
  const initialPhone = '416-555-0111';
  const tabAPhone = '416-555-0222';
  const tabBPhone = '416-555-0333';
  // Since #7174 a saved phone is stored in E.164; the form keeps showing the readable form.
  const tabAPhoneStored = '+14165550222';
  const initialAddress = '100 Main St,Toronto,M5V1A1,ON,CA';
  let specNo;
  let demoContactId;

  s.cleanup(() => {
    if (demoContactId) {
      sql.execute('DELETE FROM DemographicContact WHERE id=? AND demographicNo=?', [demoContactId, Number(patient)]);
    }
    if (specNo) {
      sql.execute('DELETE FROM professionalSpecialists WHERE specId=? AND lName=?', [specNo, lastName]);
    }
    const remaining = (demoContactId ? Number(sql.value('SELECT COUNT(*) FROM DemographicContact WHERE id=?', [demoContactId])) : 0)
      + (specNo ? Number(sql.value('SELECT COUNT(*) FROM professionalSpecialists WHERE specId=?', [specNo])) : 0);
    h.assert(remaining === 0, 'Owned DemographicContact or professionalSpecialists row was not removed');
  });

  specNo = Number(sql.insertId(
    `INSERT INTO professionalSpecialists
      (fName,lName,address,phone,fax,referralNo,lastUpdated,eDataUrl,eDataOscarKey,eDataServiceKey,eDataServiceName,institutionId,departmentId,hideFromView,deleted)
      VALUES ('Alex',?,?,?,'416-555-0199','99134',NOW(),'','','','',0,0,0,0)`,
    [lastName, initialAddress, initialPhone],
  ));
  h.assert(Number.isInteger(specNo) && specNo > 0, 'Owned specialist row was not created');

  demoContactId = Number(sql.insertId(
    `INSERT INTO DemographicContact
      (facilityId,creator,created,updateDate,deleted,demographicNo,contactId,role,type,category,consentToContact,active)
      VALUES (0,?,NOW(),NOW(),0,?,?,'Cardiology',3,'professional',1,1)`,
    [provider, Number(patient), String(specNo)],
  ));
  h.assert(Number.isInteger(demoContactId) && demoContactId > 0, 'Owned DemographicContact row was not created');

  const editUrl = urlFor(s.config, `/demographic/Contact?method=editHealthCareTeam&contactId=${demoContactId}`);
  const tabA = await s.context.newPage();
  const tabB = await s.context.newPage();
  h.wireStrictPage(tabA, 'specialist-contact-conflict', s.recorder);
  h.wireStrictPage(tabB, 'specialist-contact-conflict', s.recorder);

  try {
    await s.step('two tabs load the same specialist edit version and Tab A commits cleanly', async () => {
      const [respA, respB] = await Promise.all([
        tabA.goto(editUrl, { waitUntil: 'domcontentloaded' }),
        tabB.goto(editUrl, { waitUntil: 'domcontentloaded' }),
      ]);
      h.assert(respA.status() === 200 && respB.status() === 200,
        `Edit specialist tabs returned HTTP ${respA.status()} and ${respB.status()}`);
      const verA = await tabA.locator('input[name="specialistEditVersion"]').inputValue();
      const verB = await tabB.locator('input[name="specialistEditVersion"]').inputValue();
      h.assert(verA && verA === verB, `Tabs loaded mismatched edit versions: "${verA}" vs "${verB}"`);

      await tabA.locator('input[name="pcontact.workPhone"]').fill(tabAPhone);
      const saveResp = tabA.waitForResponse(
        res => new URL(res.url()).pathname.endsWith('/demographic/Contact') && res.request().method() === 'POST',
        { timeout: 20000 },
      );
      await tabA.locator('input[name="submitbtn"]').click();
      const resA = await saveResp;
      h.assert(resA.status() === 200, `Tab A specialist save returned HTTP ${resA.status()}`);
      h.assert(sql.value('SELECT phone FROM professionalSpecialists WHERE specId=?', [specNo]) === tabAPhoneStored,
        'Tab A specialist phone update was not persisted');
    });

    await s.step('Tab B stale submit is refused 409 preserving entered values and Tab A data', async () => {
      const mark = failureMark(s.recorder);
      await tabB.locator('input[name="pcontact.workPhone"]').fill(tabBPhone);
      const saveResp = tabB.waitForResponse(
        res => new URL(res.url()).pathname.endsWith('/demographic/Contact') && res.request().method() === 'POST',
        { timeout: 20000 },
      );
      await tabB.locator('input[name="submitbtn"]').click();
      const resB = await saveResp;
      h.assert(resB.status() === 409, `Expected HTTP 409 on stale specialist save, got HTTP ${resB.status()}`);
      await tabB.locator('.alert.alert-danger[role="alert"]').waitFor({ state: 'visible', timeout: 10000 });
      const preservedPhone = await tabB.locator('input[name="pcontact.workPhone"]').inputValue();
      h.assert(preservedPhone === tabBPhone,
        `409 conflict view discarded Tab B typed phone: got "${preservedPhone}"`);
      h.assert(sql.value('SELECT phone FROM professionalSpecialists WHERE specId=?', [specNo]) === tabAPhoneStored,
        'Stale 409 submit overwrote Tab A committed phone');
      consumeExpectedFailure(s.recorder, mark, { status: 409, method: 'POST', path: /\/demographic\/Contact$/ });
    });

    await s.step('fresh edit with a comma in street address is refused 400 without mutating stored address', async () => {
      const mark = failureMark(s.recorder);
      await tabB.goto(editUrl, { waitUntil: 'domcontentloaded' });
      await tabB.locator('textarea[name="pcontact.address"]').fill('100 Main St, Suite 4B');
      const saveResp = tabB.waitForResponse(
        res => new URL(res.url()).pathname.endsWith('/demographic/Contact') && res.request().method() === 'POST',
        { timeout: 20000 },
      );
      await tabB.locator('input[name="submitbtn"]').click();
      const res = await saveResp;
      h.assert(res.status() === 400, `Expected HTTP 400 for comma in street address, got HTTP ${res.status()}`);
      await tabB.locator('.alert.alert-danger[role="alert"]').waitFor({ state: 'visible', timeout: 10000 });
      h.assert(sql.value('SELECT address FROM professionalSpecialists WHERE specId=?', [specNo]) === initialAddress,
        'Rejected 400 comma address mutated the stored address');
      consumeExpectedFailure(s.recorder, mark, { status: 400, method: 'POST', path: /\/demographic\/Contact$/ });
    });
  } finally {
    await tabA.close();
    await tabB.close();
  }
}

if (require.main === module) {
  runWorkflow('specialist-contact-conflict', workflow, { openPatient: true, openMaster: false });
}
module.exports = { workflow };
