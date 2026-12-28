#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * End-to-end medication data preservation checks (PR #6424 / issues #6398, #6417):
 *   1. Staged card on SearchDrug3.jsp refuses count-based duration calculation for unit-qualified
 *      quantities ("30 mL"), preserves decimal quantities ("7.50") through Save Only into `drugs`.
 *   2. Staged card stale-draft HTTP 409 conflict (`STALE_RX_STASH`) surfaces the conflict message
 *      and Reopen button while keeping Retry hidden and blocking Save.
 *   3. An old stash Edit link opens the same card on the prescribing page and accepts decimal quantities.
 *   4. BPMH form renders PRN in structured directions, rejects whitespace-only patient-reported
 *      medication names with HTTP 400 while preserving entered note, use, instruction, and Remove
 *      button, preserves editable `form.note` textarea and Remove buttons across HTTP 409 review
 *      conflict, saves `otc_reviewed=1` and reported rows cleanly, prints with `Cache-Control:
 *      no-store`, and rejects negative `formId` with HTTP 400.
 *   5. REST POST `/ws/rs/rx/favorites` with explicit `medicationDetails: { components: null }`
 *      creates a distinct favorite. Staging and issuing the zero-reference brand keeps its name in the saved prescription.
 *
 * Fixtures: owned synthetic FAKE-PW patient, owned allergy, prescriptions/drugs, formBPMH rows,
 * and provider favorites keyed by `marker`. Cleanup removes every created row and asserts none
 * remain; must not run concurrently with other checks (live wrapper: EXCLUSIVE=1).
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const {
  openRx, stageCustomDrugSettled, saveOnly, clearOwnedPrescriptionRows,
} = require('./rx-stash-patient-isolation-playwright-checks');
const { captureBpmhPrint } = require('./bpmh-form-playwright-checks');
const { createUnbookedThrowaway } = require('./lib/gap-provider-fixture');
const { stageExisting } = require('./lib/rx-ui-workflow');

const TIMEOUT = 30000;

function isRxActionPost(response, route, action, parameter = 'action') {
  const request = response.request();
  return request.method() === 'POST' && h.pathOnly(response.url()).endsWith(route)
    && new URLSearchParams(request.postData() || '').get(parameter) === action;
}

function isStashRestore(response) {
  return isRxActionPost(response, '/rx/WriteScript', 'iterateStash', 'parameterValue');
}

// Save pauses for review if a new warning arrives after the click. Let the
// prescriber see the staged card's allergy and interaction results first.
async function saveAfterChecks(page) {
  await page.waitForFunction(() => {
    const interaction = document.getElementById('interactingDrugErrorMsg');
    const allergies = Array.from(document.querySelectorAll('#rxText [data-rx-allergy]'));
    const settled = node => node?.dataset.checkStatus && !['idle', 'pending'].includes(node.dataset.checkStatus);
    return settled(interaction) && allergies.length > 0 && allergies.every(settled);
  }, null, { timeout: TIMEOUT });
  await saveOnly(page);
}

function consumeSingleExpectedFailure(recorder, status, pathSuffix, responseStart, consoleStart) {
  const responses = recorder.badResponses.slice(responseStart);
  const consoles = recorder.consoleIssues.slice(consoleStart);
  h.assert(responses.length === 1 && responses[0].status === status
    && h.pathOnly(responses[0].url).endsWith(pathSuffix),
  `Expected 1 HTTP ${status} for ${pathSuffix}, got ${JSON.stringify(responses)}`);
  const matchingConsoles = consoles.filter(entry => entry.type === 'error'
    && /Failed to load resource/.test(entry.text) && entry.text.includes(String(status)));
  h.assert(matchingConsoles.length <= 1 && matchingConsoles.length === consoles.length,
    `Unexpected console entries during expected HTTP ${status}: ${JSON.stringify(consoles)}`);
  recorder.badResponses.splice(responseStart, 1);
  if (consoles.length > 0) recorder.consoleIssues.splice(consoleStart, consoles.length);
}

// Saving while interaction checks are pending pauses for review when a new
// warning arrives. Wait for the fixture's current medication to be identified
// as lacking an ATC code before submitting the reviewed card.
async function reviewUncheckedCurrent(page, name) {
  const result = page.locator('#interactingDrugErrorMsg[data-check-status="checked"][data-has-unchecked="true"][data-has-warnings="false"]');
  await result.filter({hasText: name}).waitFor({state: 'visible', timeout: TIMEOUT});
}

async function workflow(s) {
  h.assert(process.env.EXCLUSIVE === '1', 'Medication preservation checks require an exclusive disposable installation');
  const { sql, patient, provider, marker, context, config, recorder } = s;
  const q = h.sqlString;
  const tag = marker.slice(-8);
  const favName = `${marker}-fav`;

  s.cleanup(() => {
    clearOwnedPrescriptionRows(sql, patient, marker);
    sql.execute(`DELETE FROM formBPMH WHERE demographic_no=${patient};
      DELETE FROM drugReason WHERE demographicNo=${patient};
      DELETE FROM drugs WHERE demographic_no=${patient};
      DELETE FROM allergies WHERE demographic_no=${patient};
      DELETE FROM favorites WHERE provider_no=${q(provider)} AND favoritename=${q(favName)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM formBPMH WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM drugs WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM allergies WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM favorites WHERE provider_no=${q(provider)} AND favoritename=${q(favName)})`) === '0',
    'Owned medication preservation fixtures were not removed');
  });

  // Step 1: Unit-qualified quantity refusal + decimal quantity persistence on SearchDrug3.jsp
  const rx = await openRx(s, patient);
  await s.step('unit-qualified quantity skips count-based duration and decimal quantity saves cleanly', async () => {
    const key = await stageCustomDrugSettled(rx, `${marker}-decimal`);
    const customName = rx.locator('#drugName_' + key);
    h.assert((await customName.getAttribute('oninput')).includes('validateCustomName')
      && (await customName.getAttribute('onchange')).includes('saveCustomName'),
    'A custom medication must validate while typing and commit its name on change');
    await rx.locator(`#instructions_${key}`).fill('Take 1 tab po daily');
    const [parsed] = await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/UpdateScript', 'parseInstructions'), { timeout: TIMEOUT }),
      rx.locator(`label[for="jsonDxSearch_${key}"]`).click(),
    ]);
    h.assert(parsed.status() === 200, `parseInstructions answered HTTP ${parsed.status()}`);

    const qty = rx.locator(`#quantity_${key}`);
    await qty.fill('45 mL');
    const [unitResp] = await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty'), { timeout: TIMEOUT }),
      qty.blur(),
    ]);
    h.assert(unitResp.status() === 200, `updateQty(45 mL) answered HTTP ${unitResp.status()}`);
    const unitBody = await unitResp.json();
    h.assert(String(unitBody.calQuantity) === '45' && unitBody.unitName === 'mL'
      && (unitBody.duration === null || unitBody.duration === ''),
    `Unit-qualified quantity should leave duration blank, got ${JSON.stringify(unitBody)}`);

    await qty.fill('7.50');
    const [decResp] = await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty'), { timeout: TIMEOUT }),
      qty.blur(),
    ]);
    h.assert(decResp.status() === 200, `updateQty(7.50) answered HTTP ${decResp.status()}`);
    const decBody = await decResp.json();
    h.assert(String(decBody.calQuantity) === '7.5', `Expected canonical calQuantity 7.5, got ${JSON.stringify(decBody)}`);

    const [restored] = await Promise.all([
      rx.waitForResponse(isStashRestore, {timeout: TIMEOUT}),
      rx.reload(),
    ]);
    h.assert(restored.ok(), 'The saved draft could not be reloaded');
    await qty.waitFor({state: 'visible', timeout: TIMEOUT});
    h.assert(['7.5', '7.50'].includes(await qty.inputValue()),
      'Restoring the staged draft replaced the manually entered quantity');

    const pharmacyNote = 'Keep refrigerated.\nDispense weekly & supply in two packs.';
    const pharmacyInput = rx.locator(`#siInput_${key}`);
    if (!(await pharmacyInput.isVisible())) {
      await rx.locator(`a[onclick*="showHideSpecInst('siAutoComplete_${key}')"]`).click();
    }
    await pharmacyInput.fill(pharmacyNote);
    const [pharmacyUpdate] = await Promise.all([
      rx.waitForResponse(response => isRxActionPost(response, '/rx/WriteScript',
        'updateSpecialInstruction', 'parameterValue'), { timeout: TIMEOUT }),
      pharmacyInput.blur(),
    ]);
    const posted = new URLSearchParams(pharmacyUpdate.request().postData());
    h.assert(pharmacyUpdate.status() === 200 && posted.get('specialInstruction') === pharmacyNote
      && posted.get('draftRevision') && posted.has('calculationAck'), 'The staged pharmacy note was not accepted intact');
    h.assert(await pharmacyInput.getAttribute('name') === null, 'The full-form save would repeat the staged pharmacy note');
    await saveAfterChecks(rx);
    await rx.locator(`#set_${key}`).waitFor({ state: 'detached', timeout: TIMEOUT });
    await expectValue(sql, `SELECT special_instruction FROM drugs
      WHERE demographic_no=${patient} AND customName=${q(`${marker}-decimal`)}`, pharmacyNote,
    'Save Only must preserve the complete pharmacy instructions');
    await expectValue(sql, `SELECT CONCAT(quantity, '|', COALESCE(unitName, '')) FROM drugs
      WHERE demographic_no=${patient} AND customName=${q(`${marker}-decimal`)}`,
      '7.5|', 'The saved decimal quantity must be 7.5 with the removed dispense unit cleared');

    const source = sql.value(`SELECT drugid FROM drugs WHERE demographic_no=${patient} AND customName=${q(`${marker}-decimal`)} AND archived=0`);
    h.assert(/^[1-9]\d*$/.test(source), 'The original medication was not saved');
    await rx.reload();
    const renewal = await stageExisting(rx, source);
    await reviewUncheckedCurrent(rx, `${marker}-decimal`);
    const note = rx.locator(`#siInput_${renewal}`);
    h.assert(await note.inputValue() === pharmacyNote, 'ReRx lost a line break from the recorded pharmacy note');
    const edits = [];
    const watchEdit = request => {
      if (request.method() === 'POST' && h.pathOnly(request.url()).endsWith('/rx/WriteScript')
          && new URLSearchParams(request.postData() || '').get('parameterValue') === 'updateSpecialInstruction') edits.push(request);
    };
    rx.on('request', watchEdit);
    try {
      await saveAfterChecks(rx);
      await rx.locator(`#set_${renewal}`).waitFor({state: 'detached', timeout: TIMEOUT});
    } finally {
      rx.off('request', watchEdit);
    }
    h.assert(edits.length === 0, 'Saving an untouched renewal posted a pharmacy note edit');
    await expectValue(sql, `SELECT COUNT(*) FROM drugs WHERE demographic_no=${patient}
      AND customName=${q(`${marker}-decimal`)} AND BINARY special_instruction=BINARY ${q(pharmacyNote)}`,
    '2', 'The archived source and issued renewal must retain the exact multiline pharmacy instructions');
  });

  // Step 2: Stale-draft 409 conflict shows Reopen button (and keeps Retry hidden)
  let staleKey;
  let staleRealRevision;
  await s.step('stale-draft 409 calculation conflict surfaces Reopen button and blocks Save', async () => {
    staleKey = await stageCustomDrugSettled(rx, `${marker}-stale`);
    staleRealRevision = await rx.locator(`#draftRevision_${staleKey}`).inputValue();
    await rx.locator(`#draftRevision_${staleKey}`).evaluate(el => { el.value = 'stale-revision-check'; });
    const responseStart = recorder.badResponses.length;
    const consoleStart = recorder.consoleIssues.length;
    const qty = rx.locator(`#quantity_${staleKey}`);
    await qty.fill('14');
    const [conflictResp] = await Promise.all([
      rx.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty'), { timeout: TIMEOUT }),
      qty.blur(),
    ]);
    h.assert(conflictResp.status() === 409, `Expected 409 for stale draftRevision, got HTTP ${conflictResp.status()}`);
    const conflictBody = await conflictResp.json();
    h.assert(conflictBody.error === 'STALE_RX_STASH',
      `Expected STALE_RX_STASH error code, got ${JSON.stringify(conflictBody)}`);
    await rx.locator(`#rxCalculationReopen_${staleKey}`).waitFor({ state: 'visible', timeout: TIMEOUT });
    h.assert(await rx.locator(`#rxCalculationRetry_${staleKey}`).isHidden(),
      'Retry button must stay hidden on STALE_RX_STASH conflict');
    h.assert(await rx.locator(`#set_${staleKey}`).getAttribute('data-calculation-blocked') === 'true',
      'Conflicted card must remain calculation-blocked');
    consumeSingleExpectedFailure(recorder, 409, '/rx/WriteScript', responseStart, consoleStart);
  });

  await s.step('an old Edit link returns to the prescribing card and accepts a decimal quantity', async () => {
    const page = await context.newPage();
    await h.gotoApp(page, config.baseUrl,
      `/rx/stash?demographicNo=${patient}&action=edit&randomId=${encodeURIComponent(staleKey)}&draftRevision=${encodeURIComponent(staleRealRevision)}`);
    await h.assertNotErrorPage(page, 'Rx prescribing page');
    const qty = page.locator(`#quantity_${staleKey}`);
    await qty.waitFor({ state: 'visible', timeout: TIMEOUT });
    await qty.fill('7.50');
    const [submitted] = await Promise.all([
      page.waitForResponse(r => isRxActionPost(r, '/rx/WriteScript', 'updateQty'), { timeout: TIMEOUT }),
      qty.blur(),
    ]);
    h.assert(submitted.ok(), `Updating the restored card answered HTTP ${submitted.status()}`);
    h.assert(String((await submitted.json()).calQuantity) === '7.5', 'The restored card changed the decimal quantity');
    await page.close();
  });
  await rx.close();

  // Step 4: BPMH PRN fallback, whitespace-only 400 validation, 409 editable note/Remove, save + print Cache-Control, negative formId 400
  await s.step('BPMH preserves PRN, validates whitespace-only reported row, keeps editable note on 409, saves OTC flag and sets no-store on Print', async () => {
    sql.execute(`INSERT INTO allergies (demographic_no,entry_date,DESCRIPTION,TYPECODE,reaction,archived,start_date,age_of_onset,
        severity_of_reaction,onset_of_reaction,life_stage,position,lastUpdateDate,providerNo,nonDrug)
      VALUES (${patient},CURDATE(),${q(`FAKE ${tag} latex`)},0,'hives',0,NULL,0,'2','1','A',0,NOW(),${q(provider)},0)`);
    const prnDrugId = sql.value(`INSERT INTO drugs (provider_no,demographic_no,rx_date,end_date,written_date,customName,special,archived,archived_reason,
        create_date,position,lastUpdateDate,dispenseInternal,method,takemin,takemax,unit,freqcode,route,prn,quantity,duration,durunit)
      VALUES (${q(provider)},${patient},CURDATE(),DATE_ADD(CURDATE(),INTERVAL 30 DAY),CURDATE(),${q(`FAKE ${tag} ibuprofen`)},
        ${q(`FAKE ${tag} ibuprofen 200 mg`)},0,'',NOW(),1,NOW(),0,'Take',1,2,'TAB','Q6H','PO',1,'30','30','D'); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(prnDrugId), 'PRN drug fixture was not created');

    const partialName = `FAKE ${tag} partial dose`;
    sql.execute(`INSERT INTO drugs (provider_no,demographic_no,rx_date,end_date,written_date,customName,special,archived,
        create_date,position,lastUpdateDate,dispenseInternal,method,takemin,takemax,unit,freqcode,route)
      VALUES (${q(provider)},${patient},CURDATE(),DATE_ADD(CURDATE(),INTERVAL 30 DAY),CURDATE(),${q(partialName)},
        ${q(partialName)},0,NOW(),2,NOW(),0,'Take',2,NULL,'TAB','BID','PO')`);
    const historicalName = `FAKE ${tag} dispensing discrepancy`;
    sql.execute(`INSERT INTO drugs (provider_no,demographic_no,rx_date,end_date,written_date,customName,special,archived,
        create_date,position,lastUpdateDate,dispenseInternal,quantity,unitName,\`repeat\`)
      VALUES (${q(provider)},${patient},CURDATE(),DATE_ADD(CURDATE(),INTERVAL 30 DAY),CURDATE(),${q(historicalName)},
        ${q('Take as directed\nQty:2 bottles Repeats:0')},0,NOW(),3,NOW(),0,'3','bottles',2)`);
    const verifyHistoricalRows = async page => {
      const row = page.locator('#bpmhMedicationRows tr').filter({ hasText: partialName });
      const details = await row.innerText();
      h.assert(details.includes('Directions unconfirmed') && details.includes('Recorded minimum 2 TAB. Maximum unconfirmed.'),
        'BPMH lost the unconfirmed status or the recorded lower bound');
      h.assert(!details.includes('Take 2'), 'BPMH rendered an instruction from an incomplete range');
      const discrepancy = page.locator('#bpmhMedicationRows tr').filter({ hasText: historicalName });
      const flagged = await discrepancy.innerText();
      h.assert(flagged.includes('Verify dispensing quantity. Written: 2 bottles. Chart: 3 bottles.')
        && flagged.includes('Verify repeats. Written: 0. Chart: 2.')
        && flagged.includes('Qty:2 bottles Repeats:0'), 'BPMH lost the historical quantity or repeat discrepancy');
    };

    const chartProvider = sql.value(`SELECT provider_no FROM provider WHERE provider_no<>${q(provider)}
      AND provider_no NOT IN ('0','-1') AND status='1' ORDER BY provider_no LIMIT 1`)
      || createUnbookedThrowaway(s).providerNo;
    sql.execute(`UPDATE demographic SET provider_no=${q(chartProvider)} WHERE demographic_no=${patient}`);
    s.cleanup(() => sql.execute(`UPDATE demographic SET provider_no=${q(provider)} WHERE demographic_no=${patient}`));
    const appointment = sql.value(`INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
      demographic_no,reason,status,notes,type,creator,lastupdateuser,createdatetime,updatedatetime)
      VALUES (${q(chartProvider)},DATE_SUB(CURDATE(),INTERVAL 30 DAY),'11:00:00','11:14:00',${q(marker)},
      ${patient},'Synthetic historical visit','t','','',${q(provider)},${q(provider)},NOW(),NOW()); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(appointment), 'BPMH historical appointment was not created');
    s.cleanup(() => sql.execute(`DELETE FROM appointment WHERE appointment_no=${appointment} AND demographic_no=${patient}`));

    const bpmh = await context.newPage();
    await h.gotoApp(bpmh, config.baseUrl, `/formBPMH?demographic_no=${patient}&formId=0`);
    await h.assertNotErrorPage(bpmh, 'BPMH draft');
    h.assert(await bpmh.locator('#bpmhPreparedOn, #bpmhSavedOn').count() === 0,
      'The unsaved history displayed dates from the earlier appointment');
    const prnRow = bpmh.locator('#bpmhMedicationRows tr').filter({ hasText: `FAKE ${tag} ibuprofen` });
    const prnDetails = await prnRow.innerText();
    h.assert(prnDetails.includes('200 mg') && prnDetails.includes('Take 1 to 2 TAB Q6H PO as needed (PRN)'),
      'The ibuprofen row lost its written strength or its recorded dose, frequency, route or PRN');

    await verifyHistoricalRows(bpmh);
    const draftNote = `${marker} reconciliation draft note`;
    await bpmh.locator('#bpmhNote').fill(draftNote);
    await bpmh.locator('#bpmhAddReportedMedication').click();
    const reportedRow = bpmh.locator('#bpmhMedicationRows tr').filter({
      has: bpmh.locator('[data-remove-reported-medication]'),
    });
    const reportedName = reportedRow.locator('input[name="bpmhReportedMedication"]');
    const reportedUse = reportedRow.locator('textarea[name="bpmhReportedUse"]');
    await reportedName.fill('   ');
    await reportedUse.fill('Taken at bedtime');
    await reportedRow.locator('textarea[name="bpmhInstruction"]').fill('Verify OTC label');

    // Bypass HTML5 client validation to exercise server-side HTTP 400 validation & draft preservation
    const respStart400 = recorder.badResponses.length;
    const consoleStart400 = recorder.consoleIssues.length;
    await bpmh.locator('form').evaluate(f => { f.noValidate = true; });
    const [resp400] = await Promise.all([
      bpmh.waitForResponse(r => r.request().method() === 'POST' && h.pathOnly(r.url()).endsWith('/formBPMH'), { timeout: TIMEOUT }),
      bpmh.locator('button[name="method"][value="save"]').click(),
    ]);
    h.assert(resp400.status() === 400, `Whitespace-only reported medicine answered HTTP ${resp400.status()}, expected 400`);
    await bpmh.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
    h.assert(await bpmh.locator('#bpmhNote').inputValue() === draftNote, 'HTTP 400 lost editable form.note text');
    h.assert(await bpmh.locator('[data-remove-reported-medication]').count() === 1,
      'HTTP 400 lost Remove button on server-rendered reported medication row');
    h.assert(await reportedUse.inputValue() === 'Taken at bedtime',
      'HTTP 400 lost patientReportedUse on invalid reported row');
    h.assert(sql.value(`SELECT COUNT(*) FROM formBPMH WHERE demographic_no=${patient}`) === '0',
      'Invalid whitespace-only reported row saved a formBPMH record');
    consumeSingleExpectedFailure(recorder, 400, '/formBPMH', respStart400, consoleStart400);

    // Fix reported medicine name, then mutate chart drug to trigger HTTP 409 review conflict
    await reportedName.fill('Vitamin D3 1000 IU');
    sql.execute(`UPDATE drugs SET special=${q(`FAKE ${tag} ibuprofen 200 mg\nTake 1 tab Q6H PRN updated`)} WHERE drugid=${prnDrugId}`);

    const respStart409 = recorder.badResponses.length;
    const consoleStart409 = recorder.consoleIssues.length;
    const [resp409] = await Promise.all([
      bpmh.waitForResponse(r => r.request().method() === 'POST' && h.pathOnly(r.url()).endsWith('/formBPMH'), { timeout: TIMEOUT }),
      bpmh.locator('button[name="method"][value="save"]').click(),
    ]);
    h.assert(resp409.status() === 409, `Stale BPMH review answered HTTP ${resp409.status()}, expected 409`);
    await bpmh.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
    h.assert(await bpmh.locator('#bpmhNote').inputValue() === draftNote,
      'HTTP 409 review conflict replaced editable form.note textarea or lost note');
    h.assert(await bpmh.locator('[data-remove-reported-medication]').count() === 1,
      'HTTP 409 review conflict lost Remove button on server-rendered reported row');
    consumeSingleExpectedFailure(recorder, 409, '/formBPMH', respStart409, consoleStart409);

    // Confirm OTC reviewed and save cleanly
    await bpmh.locator('#confirm').check();
    const [respSave] = await Promise.all([
      bpmh.waitForResponse(r => r.request().method() === 'POST' && h.pathOnly(r.url()).endsWith('/formBPMH'), { timeout: TIMEOUT }),
      bpmh.locator('button[name="method"][value="save"]').click(),
    ]);
    h.assert(respSave.status() === 302, `BPMH save answered HTTP ${respSave.status()}, expected 302`);
    await bpmh.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
    const savedId = new URL(bpmh.url()).searchParams.get('formId');
    h.assert(/^[1-9]\d*$/.test(savedId || ''), `Saved BPMH URL did not carry formId: ${bpmh.url()}`);
    h.assert(sql.value(`SELECT otc_reviewed FROM formBPMH WHERE id=${savedId}`) === '1',
      'Saved formBPMH row did not persist otc_reviewed=1');
    const [[savedBy, prepared, saved, daysFromDatabaseDate]] = sql.rows(`SELECT provider_no, DATE_FORMAT(formCreated, '%d/%m/%Y'),
      DATE_FORMAT(formEdited, '%d/%m/%Y'), DATEDIFF(formCreated, CURDATE()) FROM formBPMH WHERE id=${savedId}`);
    h.assert(savedBy === String(Number(provider)), 'BPMH was attributed to someone other than the signed-in preparer');
    // Tomcat and MariaDB can use different time zones near midnight.
    h.assert(/^\d{2}\/\d{2}\/\d{4}$/.test(prepared) && saved === prepared && Math.abs(Number(daysFromDatabaseDate)) <= 1,
      'BPMH dates do not record the actual preparation and save');
    h.assert((await bpmh.locator('#bpmhPreparedOn').innerText()).includes(prepared)
      && (await bpmh.locator('#bpmhSavedOn').innerText()).includes(saved)
      && !(await bpmh.locator('body').innerText()).includes('Printed on'),
      'The saved history mislabels the preparation or save date');
    h.assert(sql.value(`SELECT LOCATE('Vitamin D3 1000 IU', drugs) > 0 FROM formBPMH WHERE id=${savedId}`) === '1',
      'Saved formBPMH row lost patient-reported medication');

    await bpmh.reload();
    await verifyHistoricalRows(bpmh);
    // Capture CSRF token before Print navigates the tab to the inline PDF viewer
    const csrf = await bpmh.locator('input[name="CSRF-TOKEN"]').first().inputValue();

    // Print saved form and assert Cache-Control: no-store
    const pdf = await captureBpmhPrint(bpmh, { patient, saved: savedId });
    h.assert(pdf.status === 200 && /^application\/pdf(?:\s*;|$)/i.test(pdf.headers['content-type'] || ''),
      `BPMH print answered HTTP ${pdf.status} ${pdf.headers['content-type']}`);
    h.assert((pdf.headers['cache-control'] || '').toLowerCase().includes('no-store'),
      `BPMH print response missing Cache-Control: no-store (${pdf.headers['cache-control']})`);

    // Negative formId print probe must return HTTP 400
    const negResp = await context.request.post(h.appUrl(config.baseUrl, '/formBPMH'), {
      headers: { 'CSRF-TOKEN': csrf },
      form: { 'CSRF-TOKEN': csrf, method: 'print', 'form.demographicNo': String(patient), 'form.formId': '-1' },
      maxRedirects: 0,
      failOnStatusCode: false,
    });
    const negStatus = negResp.status();
    await negResp.dispose();
    h.assert(negStatus === 400, `Negative formId print answered HTTP ${negStatus}, expected 400`);
    await bpmh.close();
  });

  // Step 5: REST favorites explicit null components vs existing multi-component favorite
  await s.step('REST POST /ws/rs/rx/favorites treats explicit medicationDetails.components=null as distinct from a multi-component favorite', async () => {
    const restFavUrl = `${config.baseUrl}/ws/rs/rx/favorites`;
    const basePayload = {
      favoriteName: favName,
      brandName: 'Hydrocortisone / Clotrimazole',
      genericName: 'Hydrocortisone / Clotrimazole',
      providerNo: Number(provider),
      takeMin: 1,
      takeMax: 1,
      frequency: 'BID',
      duration: 14,
      durationUnit: 'D',
      repeats: 0,
      prn: false,
      noSubstitutions: false,
      instructions: 'Apply sparingly BID x 14 days',
      method: 'Apply',
      route: 'TOP',
      form: 'CRM',
    };
    const multiResp = await context.request.post(restFavUrl, {
      headers: { Accept: 'application/json' },
      data: {
        ...basePayload,
        medicationDetails: {
          quantityText: '7.5',
          dispenseUnit: 'g',
          components: [
            { name: 'Hydrocortisone', strength: '1', unit: '%' },
            { name: 'Clotrimazole', strength: '1', unit: '%' },
          ],
        },
      },
    });
    h.assert(multiResp.status() === 200, `Multi-component favorite POST answered HTTP ${multiResp.status()}`);
    const multiBody = await multiResp.json();
    await multiResp.dispose();
    h.assert(multiBody.status === 'SUCCESS', `Multi-component favorite failed: ${JSON.stringify(multiBody)}`);

    const clearedResp = await context.request.post(restFavUrl, {
      headers: { Accept: 'application/json' },
      data: {
        ...basePayload,
        medicationDetails: {
          quantityText: '7.5',
          dispenseUnit: 'g',
          components: null,
        },
      },
    });
    h.assert(clearedResp.status() === 200, `Explicit-null favorite POST answered HTTP ${clearedResp.status()}`);
    const clearedBody = await clearedResp.json();
    await clearedResp.dispose();
    h.assert(clearedBody.status === 'SUCCESS', `Explicit-null favorite failed: ${JSON.stringify(clearedBody)}`);

    const counts = sql.rows(`SELECT COUNT(*), SUM(medication_components IS NOT NULL), SUM(medication_components IS NULL)
      FROM favorites WHERE provider_no=${q(provider)} AND favoritename=${q(favName)}`)[0];
    h.assert(JSON.stringify(counts) === JSON.stringify(['2', '1', '1']),
      `Expected 2 distinct favorites (1 with components, 1 null), got ${JSON.stringify(counts)}`);
    const editor = await openRx(s, patient);
    const link = editor.locator('button[title="' + favName + '"][onclick*="useFav2"]').first();
    const existing = new Set(await editor.locator('#rxText input[id^="drugName_"]').evaluateAll(nodes => nodes.map(n => n.id)));
    const [staged] = await Promise.all([
      editor.waitForResponse(r => r.request().method() === 'POST' && h.pathOnly(r.url()).endsWith('/rx/useFavorite')),
      link.click(),
    ]);
    h.assert(staged.status() === 200, 'Brand-name favorite could not be staged');
    await editor.waitForFunction(prior => Array.from(document.querySelectorAll('#rxText input[id^="drugName_"]'))
      .some(input => !prior.includes(input.id)), [...existing]);
    const card = await editor.locator('#rxText input[id^="drugName_"]').evaluateAll((nodes, prior) => {
      const input = nodes.find(node => !prior.includes(node.id));
      return { name: input.value, savesCustom: (input.getAttribute('oninput') || '').includes('validateCustomName')
        || (input.getAttribute('onchange') || '').includes('saveCustomName') };
    }, [...existing]);
    h.assert(card.name === basePayload.brandName && !card.savesCustom, 'Zero-GCN favorite lost its brand name or selected the custom-name handler');
    await reviewUncheckedCurrent(editor, `FAKE ${tag} ibuprofen`);
    await saveAfterChecks(editor);
    await expectValue(sql, 'SELECT COUNT(*) FROM drugs WHERE demographic_no=' + patient
      + ' AND GCN_SEQNO=0 AND BN=' + q(basePayload.brandName) + ' AND (customName IS NULL OR customName=' + q('') + ')',
      '1', 'Issued zero-GCN prescription did not retain the brand name from the favorite');
    await editor.close();
  });
}

if (require.main === module) runWorkflow('rx-medication-preservation', workflow);
module.exports = { workflow, isStashRestore };
