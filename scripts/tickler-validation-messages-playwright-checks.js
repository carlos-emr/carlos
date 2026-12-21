#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser regression check for issue #3957: tickler add/edit validation
 * messages must REPLACE the previous attempt's messages, not pile up.
 *
 * ticklerAdd.jsp and ticklerEdit.jsp used to append every validation message
 * to the #error alert with insertAdjacentText("beforeend") and never cleared
 * it, so each failed Save added the same message again and a message stayed
 * on screen after the operator had fixed the field. The fix (ported from
 * openo-beta/Open-O PR #2410 by Liam Stanziani) empties the alert at the start
 * of every validation pass and renders each current message on its own line.
 *
 * The check is entered the way a clinician gets there: Schedule > Search >
 * Master Record > Tickler (the patient's tickler list) > New Tickler. It then
 * proves, on the add popup and again on the edit popup:
 *   1. a Save with the service date cleared shows exactly ONE message line,
 *      and that line is the bundle's "missing service date" text;
 *   2. a second Save with the field still empty shows exactly ONE line -- the
 *      regression: the old code showed two;
 *   3. restoring the date and saving succeeds, the alert is hidden and empty
 *      (no stale message), and the row that reached MariaDB carries the date.
 *
 * It owns everything it writes: the synthetic patient comes from
 * lib/workflow-session.js, and the one tickler it saves is deleted on exit,
 * together with the edit comment the edit save records.
 *
 * Implements docs/ui-tests/playwright-coverage-plan-2026.08.md section 3.4
 * (Tickler); see the "Checks implementing this plan" table there.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:tickler-validation-messages-playwright
 *
 * Environment (the common contract in lib/playwright-harness.js readConfig()):
 *   BASE_URL, CHROME_PATH, TEST_USER, TEST_PASSWORD, TEST_PIN,
 *   MYSQL_HOST, MYSQL_USER, MYSQL_PASSWORD, MYSQL_DATABASE, EXPECT_FRONT_DOOR.
 *   TICKLER_DIRECT_LIST=true verifies the CAISI schedule then opens the owned
 *   patient tickler list directly, for tickler users without PMM search access.
 */

const { authenticatedProbe } = require('./lib/authenticated-probe');
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const {selectTicklerAssignee}=require('./lib/tickler-clinic');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { masterRecordLink } = require('./lib/master-record-link');

/** Bundle key each message line is compared against, and its English value. */
const MISSING_DATE_KEY = 'tickler.ticklerAdd.msgMissingDate';
const MISSING_DATE_FALLBACK = 'Missing service date, please verify!';

/** Selectors shared by ticklerAdd.jsp and ticklerEdit.jsp. */
const SELECTORS = {
  alert: '#error',
  // One element per message: the fix renders each line separately so the
  // count of lines IS the count of messages, with no string splitting.
  messageLine: '#error .tickler-validation-message',
  date: 'input[name="xml_appointment_date"]',
  addSave: 'input.btn-primary[name="Button"]',
  editSave: 'input[name="updateTickler"]',
  addSavedMarker: 'ticklerSubmitFrame',
  editSavedMarker: 'ticklerEditFrame',
};

/**
 * The English text of a bundle key, read from the source tree the check runs
 * in, so a reworded message moves the assertion with it. Falls back to the
 * known value when the script runs from a copy without src/ (a packaged VM).
 */
function bundleMessage(key, fallback) {
  const bundle = path.join(__dirname, '..', 'src', 'main', 'resources', 'oscarResources_en.properties');
  try {
    const line = fs.readFileSync(bundle, 'utf8').split('\n').find((candidate) => candidate.startsWith(`${key}=`));
    return line ? line.slice(key.length + 1).trim() : fallback;
  } catch (error) {
    return fallback;
  }
}

/**
 * Exactly `expectedTexts` message lines, in order, and the alert visible.
 * Assertions run against the rendered DOM, never the alert's raw innerHTML.
 */
async function assertMessages(page, expectedTexts, label) {
  const alert = page.locator(SELECTORS.alert);
  await alert.waitFor({ state: 'visible', timeout: 10000 });
  // Behaviour first, shape second. The alert's whole text is what the operator
  // reads, so count the copies of each message in it: the #3957 defect is a
  // second copy after a second submit, and this is the assertion that names it.
  // On the pre-fix pages the count is right after ONE submit and wrong after two.
  const whole = (await alert.innerText()).replace(/\s+/g, ' ').trim();
  for (const expected of new Set(expectedTexts)) {
    const wanted = expectedTexts.filter((text) => text === expected).length;
    const copies = whole.split(expected).length - 1;
    h.assert(copies === wanted,
      `${label}: expected ${wanted} copy of the validation message in the alert, found ${copies}`
      + (copies > wanted ? ' (messages piled up from an earlier submit)' : ''));
  }
  h.assert(whole === expectedTexts.join(' ').replace(/\s+/g, ' ').trim(),
    `${label}: the alert carries text other than the expected message(s)`);
  // Then the shape the fix renders: one element per message, so the line count
  // is the message count without string splitting, and text never becomes markup.
  const texts = (await page.locator(SELECTORS.messageLine).allTextContents()).map((text) => text.trim());
  h.assert(texts.length === expectedTexts.length,
    `${label}: the message text is present but rendered as ${texts.length} message line(s), not ${expectedTexts.length}`
    + (texts.length === 0 ? ' (bare text in the alert is the pre-fix append path)' : ''));
  expectedTexts.forEach((expected, index) => {
    h.assert(texts[index] === expected, `${label}: message line ${index + 1} did not match the bundle text`);
  });
}

/** The alert is hidden and holds no message -- the state after a fixed field. */
async function assertNoMessages(page, label) {
  const alert = page.locator(SELECTORS.alert);
  h.assert(!(await alert.isVisible()), `${label}: the validation alert is still visible after a valid save`);
  h.assert((await page.locator(SELECTORS.messageLine).count()) === 0,
    `${label}: stale validation message lines survived a valid save`);
  h.assert((await alert.textContent()).trim() === '', `${label}: the validation alert still carries text`);
}

/** The hidden submit iframe rendered the server's success sentinel. */
async function waitForSaveSentinel(page, frameId, sentinelId) {
  await page.waitForFunction(({ frame, sentinel }) => {
    const iframe = document.getElementById(frame);
    return Boolean(iframe && iframe.contentDocument && iframe.contentDocument.getElementById(sentinel));
  }, { frame: frameId, sentinel: sentinelId }, { timeout: 30000 });
}

/**
 * Drive one popup (add or edit) through the three-step contract:
 * empty date -> one message; save again -> still one; restore -> saved, clean.
 */
async function exerciseValidation(popup, { saveSelector, frameId, sentinelId, restoreDate, label, missingDate }) {
  const date = popup.locator(SELECTORS.date);
  await date.waitFor({ state: 'visible', timeout: 20000 });
  // Nothing shown before the first submit: the alert starts hidden.
  h.assert(!(await popup.locator(SELECTORS.alert).isVisible()), `${label}: the alert was visible before any submit`);

  await date.fill('');
  if (frameId === SELECTORS.addSavedMarker) {
    const demographic = popup.locator('form[name="serviceform"] input[name="demographic_no"]').last();
    const patient = await demographic.inputValue();
    const missingPatient = bundleMessage('tickler.ticklerAdd.msgInvalidDemographic',
      'Invalid demographic information, please verify!');
    await demographic.evaluate((input) => { input.value = ''; });
    for (let retry = 0; retry < 2; retry++) {
      await popup.locator(saveSelector).first().click();
      await assertMessages(popup, [missingPatient, missingDate], `${label} multiple errors attempt ${retry + 1}`);
    }
    await demographic.evaluate((input, value) => { input.value = value; }, patient);
  }
  await popup.locator(saveSelector).first().click();
  await assertMessages(popup, [missingDate], `${label} first failed save`);

  // The regression itself: the same failure again must not add a second copy.
  await popup.locator(saveSelector).first().click();
  await assertMessages(popup, [missingDate], `${label} second failed save`);

  // Fixing the field and saving must clear the message, not leave it behind.
  await date.fill(restoreDate);
  await popup.locator(saveSelector).first().click();
  await waitForSaveSentinel(popup, frameId, sentinelId);
  await assertNoMessages(popup, `${label} valid save`);
}

/** Submit an owned form through the authenticated API context to test server validation independently. */
async function postInvalidForm(context, popup, changes, expectedStatus, sentinel) {
  const submission = await popup.locator('form[name="serviceform"]').evaluate((form) => ({
    url: form.action,
    fields: Object.fromEntries(new FormData(form)),
  }));
  h.assert(submission.fields['CSRF-TOKEN'], 'The tickler form has no CSRF token');
  const response = await context.request.post(submission.url, {
    form: { ...submission.fields, ...changes },
    headers: { 'CSRF-TOKEN': submission.fields['CSRF-TOKEN'] },
    maxRedirects: 0,
  });
  h.assert(response.status() === expectedStatus, 'Invalid tickler form returned an unexpected status');
  h.assert(!(await response.text()).includes(sentinel), 'Invalid tickler form reported success');
}

/** Exercise repeated native Add/Edit validation attempts and verify recovery without duplicate messages or unauthorized writes. */
async function workflow(s) {
  const { sql, patient, marker, provider } = s;
  const missingDate = bundleMessage(MISSING_DATE_KEY, MISSING_DATE_FALLBACK);
  const ticklerMessage = `${marker} tickler validation check`;
  const addDate = '2026-03-04';
  const editDate = '2026-03-05';
  let ticklerNo;
  const frenchMessages=['Normal','Low','High'].map(priority=>`${marker} French Add ${priority}`);
  const ownedMessages=[ticklerMessage,...frenchMessages].map(h.sqlString).join(',');

  s.cleanup(() => {
    // Own rows only: the message carries this run's marker, and the row must
    // still belong to the owned patient before anything is deleted.
    const rows = sql.rows(`SELECT tickler_no FROM tickler WHERE demographic_no=${patient}
      AND message IN (${ownedMessages})`);
    for (const [id] of rows) {
      h.assert(/^[1-9]\d*$/.test(id), "Owned tickler ID is invalid");
      sql.execute(`DELETE FROM tickler_comments WHERE tickler_no=${id}`);
      sql.execute(`DELETE FROM tickler_update WHERE tickler_no=${id}`);
    }
    sql.execute(`DELETE FROM tickler WHERE demographic_no=${patient} AND message IN (${ownedMessages})`);
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${patient}
      AND message IN (${ownedMessages})`) === '0',
      'Tickler fixture cleanup left rows behind');
  });

  // Master Record > Tickler opens the patient's tickler list as a popup.
  let ticklerList;
  if (process.env.TICKLER_DIRECT_LIST === 'true') {
    await s.schedule.locator('#bedprogram_no').waitFor({ state: 'visible', timeout: 20000 });
    ticklerList = await s.context.newPage();
    await h.gotoApp(ticklerList, s.config.baseUrl, `/tickler/ViewTicklerMain?demoview=${patient}`);
  } else {
    ticklerList = await s.popup(s.master, masterRecordLink(s.master, '/tickler/ViewTicklerMain').first(),
      'tickler-list');
  }
  await ticklerList.waitForLoadState('domcontentloaded', { timeout: 20000 });
  await h.assertNotErrorPage(ticklerList, 'the patient tickler list');

  await s.step('add popup: repeated failed saves show one message line, a valid save clears it', async () => {
    // Tickler list > New Tickler opens ticklerAdd.jsp with this patient attached.
    const addPopup = await s.popup(ticklerList,
      ticklerList.locator('input.btn-primary[onclick*="/tickler/ViewAddTickler"]').first(), 'tickler-add');
    await addPopup.waitForLoadState('domcontentloaded', { timeout: 20000 });
    await h.assertNotErrorPage(addPopup, 'the add tickler popup');
    await addPopup.locator('form[name="serviceform"]').waitFor({ state: 'visible', timeout: 20000 });
    h.assert(await addPopup.locator('form[name="serviceform"] input[name="demographic_no"]').last().inputValue() === patient,
      'the add popup did not open for the owned patient');
    await addPopup.locator('textarea[name="ticklerMessage"]').fill(ticklerMessage);
    await addPopup.locator('select[name="task_assigned_to"]').first().selectOption(provider);
    await postInvalidForm(s.context, addPopup, { xml_appointment_date: '2026-02-29' }, 400, 'tickler-save-ok');
    await postInvalidForm(s.context, addPopup, { xml_appointment_date: addDate, task_assigned_to: '' }, 400, 'tickler-save-ok');
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${patient}`) === '0',
      'A rejected add created a tickler');
    await exerciseValidation(addPopup, {
      saveSelector: SELECTORS.addSave,
      frameId: SELECTORS.addSavedMarker,
      sentinelId: 'tickler-save-ok',
      restoreDate: addDate,
      label: 'add popup',
      missingDate,
    });
    // The row the valid save wrote is the one the edit half works on.
    await expectValue(sql, `SELECT COUNT(*) FROM tickler WHERE demographic_no=${patient}
      AND message=${h.sqlString(ticklerMessage)}`, '1', 'the valid add save did not reach the database');
    ticklerNo = sql.value(`SELECT tickler_no FROM tickler WHERE demographic_no=${patient}
      AND message=${h.sqlString(ticklerMessage)}`);
    h.assert(/^[1-9]\d*$/.test(ticklerNo), 'the saved tickler has no id');
    h.assert(sql.value(`SELECT DATE(service_date) FROM tickler WHERE tickler_no=${ticklerNo}`) === addDate,
      'the saved tickler did not carry the restored service date');
    if (!addPopup.isClosed()) await addPopup.close();
  });

  await s.step('edit popup: repeated failed saves show one message line, a valid save clears it', async () => {
    // Wait for the application's broadcast-driven refresh. A forced page reload
    // here can abort its in-flight ListTicklers request and mask refresh failures.
    const row = ticklerList.locator('#ticklerResults tbody tr').filter({ hasText: ticklerMessage }).first();
    await row.waitFor({ state: 'visible', timeout: 20000 });
    const editPopup = await s.popup(ticklerList, row.locator('a[onclick*="openTicklerEdit"]'), 'tickler-edit');
    await editPopup.waitForLoadState('domcontentloaded', { timeout: 20000 });
    await h.assertNotErrorPage(editPopup, 'the edit tickler popup');
    await editPopup.locator('form[name="serviceform"]').waitFor({ state: 'visible', timeout: 20000 });
    h.assert(new URL(editPopup.url()).searchParams.get('tickler_no') === ticklerNo,
      'the edit popup opened a tickler other than the one this check saved');
    const priorityBefore = sql.value(`SELECT priority FROM tickler WHERE tickler_no=${ticklerNo}`);
    const historyBefore = sql.value(`SELECT COUNT(*) FROM tickler_update WHERE tickler_no=${ticklerNo}`);
    const unsafeGet = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, '/tickler/EditTickler'), {
      params: { method: 'editTickler', ticklerNo, status: 'C', priority: 'High',
        assignedToProviders: provider, xml_appointment_date: editDate, newMessage: 'must not save via GET' },
      maxRedirects: 0,
    });
    h.assert(unsafeGet.status() === 405 && unsafeGet.headers().allow === 'POST',
      'Tickler edits must reject GET with Allow: POST');
    h.assert(sql.value(`SELECT priority FROM tickler WHERE tickler_no=${ticklerNo}`) === priorityBefore,
      'A rejected GET changed the tickler priority');
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler_update WHERE tickler_no=${ticklerNo}`) === historyBefore,
      'A rejected GET changed history');
    // An unchanged date-only form must retain a legacy service timestamp.
    sql.execute(`UPDATE tickler SET service_date=${h.sqlString(`${addDate} 14:35:00`)} WHERE tickler_no=${ticklerNo}`);
    // The form names the version of the tickler it was rendered from, and the service time is
    // part of it. Render the form again from the row as it now stands; posting the earlier
    // rendering would be refused as a stale edit, which is another check's subject.
    await editPopup.reload({ waitUntil: 'domcontentloaded' });
    await h.assertNotErrorPage(editPopup, 'the edit tickler popup after the stored time changed');
    await editPopup.locator('form[name="serviceform"]').waitFor({ state: 'visible', timeout: 20000 });
    const unchangedForm = await editPopup.locator('form[name="serviceform"]').evaluate(form => ({
      url: form.action, fields: Object.fromEntries(new FormData(form)),
    }));
    h.assert(unchangedForm.fields['CSRF-TOKEN'], 'The edit form has no CSRF token');
    const unchangedSave = await s.context.request.post(unchangedForm.url, {
      form: { ...unchangedForm.fields, xml_appointment_date: addDate, newMessage: '' },
      headers: { 'CSRF-TOKEN': unchangedForm.fields['CSRF-TOKEN'] }, maxRedirects: 0,
    });
    h.assert(unchangedSave.status() === 200 && (await unchangedSave.text()).includes('tickler-edit-ok'),
      'An unchanged calendar-day save did not succeed');
    h.assert(sql.value(`SELECT service_date FROM tickler WHERE tickler_no=${ticklerNo}`) === `${addDate} 14:35:00`,
      'An unchanged calendar-day save erased the service time');
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler_update WHERE tickler_no=${ticklerNo}`) === historyBefore,
      'An unchanged calendar-day save invented history');
    await postInvalidForm(s.context, editPopup, {
      xml_appointment_date: '2026-02-29', newMessage: 'rejected comment', status: 'C',
    }, 200, 'tickler-edit-ok');
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler_comments WHERE tickler_no=${ticklerNo}`) === '0',
      'A rejected edit persisted a comment');
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler_update WHERE tickler_no=${ticklerNo}`) === historyBefore,
      'A rejected edit changed history');
    h.assert(sql.value(`SELECT CONCAT(DATE(service_date), ':', status) FROM tickler WHERE tickler_no=${ticklerNo}`) === `${addDate}:A`,
      'A rejected edit changed the tickler');
    await exerciseValidation(editPopup, {
      saveSelector: SELECTORS.editSave,
      frameId: SELECTORS.editSavedMarker,
      sentinelId: 'tickler-edit-ok',
      restoreDate: editDate,
      label: 'edit popup',
      missingDate,
    });
    await expectValue(sql, `SELECT DATE(service_date) FROM tickler WHERE tickler_no=${ticklerNo}`, editDate,
      'the valid edit save did not reach the database');
    if (!editPopup.isClosed()) await editPopup.close();
  });

  await s.step('French edits retain and submit stable priorities while displaying translated labels', async () => {
    for (const priority of ['Low', 'Normal', 'High', 'High']) {
      const stored = sql.value(`SELECT priority FROM tickler WHERE tickler_no=${ticklerNo}`);
      const row = ticklerList.locator('#ticklerResults tbody tr').filter({ hasText: ticklerMessage }).first();
      await row.waitFor({ state: 'visible' });
      const popup = await s.popup(ticklerList, row.locator('a[onclick*="openTicklerEdit"]'), 'tickler-edit-french');
      await popup.waitForLoadState('networkidle');
      await popup.setExtraHTTPHeaders({ 'Accept-Language': 'fr' });
      await popup.reload({ waitUntil: 'networkidle' });
      const select = popup.locator('#priority');
      const options = await select.locator('option').evaluateAll(items => items.map(item => ({
        value: item.value, label: item.textContent.trim(),
      })));
      h.assert(JSON.stringify(options) === JSON.stringify([
        { value: 'High', label: '\u00c9lev\u00e9e' }, { value: 'Normal', label: 'Normale' }, { value: 'Low', label: 'Faible' },
      ]), 'Translated priorities lost their stable submitted values or translated labels');
      h.assert(await select.inputValue() === stored, 'Opening a translated edit changed the selected priority');
      await select.selectOption(priority);
      const comment = `${marker} French priority ${priority}`;
      await popup.locator('#newMessage').fill(comment);
      await popup.locator(SELECTORS.editSave).click();
      await waitForSaveSentinel(popup, SELECTORS.editSavedMarker, 'tickler-edit-ok');
      await expectValue(sql, `SELECT priority FROM tickler WHERE tickler_no=${ticklerNo}`, priority,
        'Translated edit did not persist the selected priority');
      h.assert(sql.value(`SELECT COUNT(*) FROM tickler_comments WHERE tickler_no=${ticklerNo}
        AND message=${h.sqlString(comment)}`) !== '0', 'Translated edit lost its comment');
      if (!popup.isClosed()) await popup.close();
    }
  });

  await s.step('French Add drafts retain priority, date and message through patient-search Back and save the chosen priority',async()=>{
    for(const [index,priority] of ['Normal','Low','High'].entries()) {
      const popup=await s.popup(ticklerList,ticklerList.locator('input.btn-primary[onclick*="/tickler/ViewAddTickler"]').first(),'tickler-add-french');
      await popup.setExtraHTTPHeaders({'Accept-Language':'fr'});await popup.reload({waitUntil:'networkidle'});
      const select=popup.locator('select[name="priority"]');
      const options=await select.locator('option').evaluateAll(items=>items.map(item=>({value:item.value,label:item.textContent.trim()})));
      h.assert(JSON.stringify(options)===JSON.stringify([{value:'High',label:'Élevée'},{value:'Normal',label:'Normale'},{value:'Low',label:'Faible'}]),'Translated Add priorities lost their stable IDs or labels');
      await select.selectOption(priority);await popup.locator('#ticklerMessage').fill(frenchMessages[index]);
      await popup.locator(SELECTORS.date).fill(addDate);await selectTicklerAssignee(popup,provider);
      const search=popup.locator('form[name="ADDAPPT"]');await search.locator('input[name="keyword"]').fill(marker);
      await ui.clickAndAwaitReload(popup,search.locator('input[type="submit"][name="Submit"]'));
      await ui.clickAndAwaitReload(popup,popup.locator('#ticklerReturnDraft'));
      h.assert(await popup.locator('select[name="priority"]').inputValue()===priority&&await popup.locator(SELECTORS.date).inputValue()===addDate&&await popup.locator('#ticklerMessage').inputValue()===frenchMessages[index],'Returning a translated draft changed its priority, date or message');
      await popup.locator(SELECTORS.addSave).first().click();await waitForSaveSentinel(popup,SELECTORS.addSavedMarker,'tickler-save-ok');
      await expectValue(sql,`SELECT priority FROM tickler WHERE demographic_no=${patient} AND message=${h.sqlString(frenchMessages[index])}`,priority,'Translated Add saved another priority');
      if(!popup.isClosed())await popup.close();
    }
  });

}

if (require.main === module) runWorkflow('tickler-validation-messages', workflow, {
  openMaster: process.env.TICKLER_DIRECT_LIST !== 'true',
});
module.exports = {
  MISSING_DATE_KEY, SELECTORS, assertMessages, assertNoMessages, bundleMessage, exerciseValidation, workflow,
};
