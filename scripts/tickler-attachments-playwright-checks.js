#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser check for tickler attachments through the shared attachment picker (#3984).
 *
 *   1. Add Tickler: opens the picker for the demo patient, checks every kind of item the
 *      picker offers (document, lab, eForm, HRM report, form), saves, and asserts the
 *      ticklerdocs rows: one live row per checked item, the lab row carrying its source, the
 *      provider column holding the LOGGED-IN provider.
 *   2. Edit Tickler: the stored attachments are listed by name and pre-checked in the
 *      picker; unchecking the document and saving soft-deletes exactly that row;
 *      re-checking it revives that row (one row per item, no duplicate) and it is
 *      detached again.
 *   3. Edit Tickler without opening the picker: a plain field update leaves the stored
 *      set untouched (the parallel fork detached everything on every save).
 *   4. Tickler list and patient tickler view render one attachment link per live row, and
 *      the list JSON carries the legacy viewer code per link.
 *   6. Re-filed item: the stored lab's routing is moved to another patient underneath the
 *      row; the Edit window and the list JSON leave it out, a save that resubmits it
 *      detaches it, and the routing is restored.
 *   5. Crafted requests: another patient's document, a lab id under a source that does not
 *      route it, and a document id submitted as a DOC-sourced lab are refused by the edit
 *      action and the stored rows are unchanged; a GET to the address that saves the edit is 405; the picker
 *      endpoint is 400 on a non-numeric demographic and 403/redirect-free otherwise.
 *
 * The check SKIPS (exit 2) when the patient has no document, lab, or eForm to attach,
 * which is the case on a fresh install without the demo dataset.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:tickler-attachments-playwright
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc TEST_PASSWORD=carlos2026 TEST_PIN=2026
 *   MYSQL_HOST=localhost MYSQL_USER=root MYSQL_PASSWORD=... MYSQL_DATABASE=carlos
 *   TICKLER_DEMOGRAPHIC_NO=1
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */


const legacyHarness=require('./lib/legacy-check');
const {
  EXIT_SKIP,
  SkipCheck,
  assert,
  buildFailureDetails,
  createRecorder,
  createSqlRunner,
  gotoApp,
  launchBrowser,
  login,
  newContext,
  readConfig,
  sqlString,
  wirePage,
} = require('./lib/playwright-harness');

const config = readConfig({ require: ['MYSQL_PASSWORD'] });
const { selectTicklerAssignee } = require('./lib/tickler-clinic');
const demographicNo = process.env.TICKLER_DEMOGRAPHIC_NO || '1';
assert(/^\d+$/.test(demographicNo), 'TICKLER_DEMOGRAPHIC_NO must be numeric');
const stamp = `PW_TICKLER_ATTACH_${Date.now()}`;
const message = `${stamp} call patient about attached results`;

const db = createSqlRunner(config.mysql);

function ticklerRows() {
  // Own rows only: this run's marker in the message and the configured patient, the same
  // ownership rule scripts/lib/tickler-fixture-cleanup.js applies.
  return db.rows(`SELECT tickler_no, status FROM tickler WHERE demographic_no=${Number(demographicNo)} AND message LIKE ${sqlString(`%${stamp}%`)} ORDER BY tickler_no`)
    .map(([id, status]) => ({ id, status }));
}

function attachmentRows(ticklerNo) {
  return db.rows(`SELECT doctype, document_no, IFNULL(lab_type, ''), provider_no, IFNULL(deleted, '') FROM ticklerdocs WHERE tickler_id=${Number(ticklerNo)} ORDER BY id`)
    .map(([doctype, documentNo, labType, providerNo, deleted]) => ({ doctype, documentNo, labType, providerNo, deleted }));
}

function liveRows(ticklerNo) {
  return attachmentRows(ticklerNo).filter((row) => row.deleted === '');
}

// Set while step 6 has moved the stored lab's routing to another patient; restored on cleanup.
let movedLabFixture = null;
let restrictedLabGrants = null;

function restoreRestrictedLabGrants() {
  if (!restrictedLabGrants) return;
  // Stay pending until every grant is back, so a failed restore is retried by the outer cleanup.
  for (const [objectName, role, privilege] of restrictedLabGrants) {
    db.execute(`UPDATE secObjPrivilege SET privilege=${sqlString(privilege)} WHERE objectName=${sqlString(objectName)} AND roleUserGroup=${sqlString(role)}`);
  }
  restrictedLabGrants = null;
}

function restoreMovedLab() {
  if (!movedLabFixture) {
    return;
  }
  db.execute(`UPDATE patientLabRouting SET demographic_no=${Number(demographicNo)} WHERE id IN (${movedLabFixture.routingIds.join(',')}) AND lab_no=${Number(movedLabFixture.labNo)} AND lab_type=${sqlString(movedLabFixture.labType)} AND demographic_no=${Number(movedLabFixture.otherPatient)}`);
  movedLabFixture = null;
}

function cleanupRows() {
  restoreMovedLab();
  for (const row of ticklerRows()) {
    db.execute(`DELETE FROM ticklerdocs WHERE tickler_id=${Number(row.id)}`);
    db.execute(`DELETE FROM tickler_comments WHERE tickler_no=${Number(row.id)}`);
    db.execute(`DELETE FROM tickler_update WHERE tickler_no=${Number(row.id)}`);
    db.execute(`DELETE FROM tickler WHERE tickler_no=${Number(row.id)}`);
  }
}

async function openPicker(page) {
  await page.locator('#manageAttachmentsBtn').click();
  await page.locator('#attachDocumentsForm').waitFor({ state: 'visible', timeout: 30000 });
  await page.locator('.ui-dialog .save-and-close-button').waitFor({ state: 'visible', timeout: 30000 });
}

async function saveAndClosePicker(page) {
  await page.locator('.ui-dialog .save-and-close-button').click();
  await page.locator('#attachDocumentsForm').waitFor({ state: 'hidden', timeout: 30000 });
}

async function checkFirstOfEachKind(page) {
  // The picker collapses long lists; the first entry of each kind is always rendered.
  const picked = {};
  for (const [cls, key] of [
    ['.document_check', 'D'], ['.lab_check', 'L'], ['.eForm_check', 'E'], ['.hrm_check', 'H'], ['.form_check', 'F'],
  ]) {
    const box = page.locator(`#attachDocumentsForm ${cls}:not([disabled])`).first();
    if (await box.count() === 0) {
      continue;
    }
    await box.check();
    picked[key] = await box.inputValue();
  }
  return picked;
}

async function submitAddForm(page) {
  await page.locator('.action-bar-bottom input.btn-primary[name="Button"]').first().click();
  await page.waitForFunction(() => {
    const frame = document.getElementById('ticklerSubmitFrame');
    return frame && frame.contentDocument && frame.contentDocument.getElementById('tickler-save-ok');
  }, null, { timeout: 30000 });
  const linkFailed = await page.evaluate(() => {
    const frame = document.getElementById('ticklerSubmitFrame');
    return Boolean(frame.contentDocument.getElementById('tickler-save-ok-link-failed'));
  });
  assert(!linkFailed, 'the add action reported that an attachment was refused');
}

async function submitEditForm(page) {
  await page.locator('input[name="updateTickler"]').click();
  await page.waitForFunction(() => {
    const frame = document.getElementById('ticklerEditFrame');
    return frame && frame.contentDocument && frame.contentDocument.getElementById('tickler-edit-ok');
  }, null, { timeout: 30000 });
}

async function openEdit(context, recorder, ticklerNo, label) {
  const page = await context.newPage();
  wirePage(page, label, recorder);
  await gotoApp(page, config.baseUrl, `/tickler/ViewTicklerEdit?tickler_no=${encodeURIComponent(ticklerNo)}`, 'load');
  await page.locator('form[name="serviceform"]').waitFor({ state: 'visible', timeout: 30000 });
  return page;
}

async function postEditForm(page, fields, acceptLanguage) {
  // A classic form POST through the browser session, with the CSRF token CSRFGuard injected
  // into the page's real form, so what is exercised is the controller's own check, not CSRF.
  return page.evaluate(async ({ ctx, fields, acceptLanguage }) => {
    const token = document.querySelector('input[name="CSRF-TOKEN"]');
    const body = new URLSearchParams(fields);
    if (token && token.value) {
      body.set('CSRF-TOKEN', token.value);
    }
    const response = await fetch(`${ctx}/tickler/EditTickler`, {
      method: 'POST',
      body,
      credentials: 'same-origin',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        ...(acceptLanguage ? { 'Accept-Language': acceptLanguage } : {}),
      },
    });
    return { status: response.status, text: await response.text() };
  }, { ctx: config.baseUrl.pathname, fields, acceptLanguage });
}

legacyHarness.runLegacyCheck('tickler-attachments',async({cancellation})=>{
  const recorder = createRecorder();
  const browser = await launchBrowser(config);
  const providerNo = db.value(`SELECT provider_no FROM security WHERE user_name=${sqlString(config.testUser)} LIMIT 1`);
  assert(providerNo, `no security row for ${config.testUser}`);
  const otherPatientDocument = db.value(`SELECT document_no FROM ctl_document WHERE module='demographic' AND module_id<>${Number(demographicNo)} AND status='A' ORDER BY document_no LIMIT 1`);
  cleanupRows();
  try {
    const context = await newContext(browser, config);
    cancellation?.throwIfCancelled();
    const landingPage = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    // 1. Add with attachments -----------------------------------------------------------
    const addPage = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(addPage, 'tickler-add', recorder);
    await gotoApp(addPage, config.baseUrl, `/tickler/ViewAddTickler?updateParent=true&bFirstDisp=false&demographic_no=${encodeURIComponent(demographicNo)}`, 'load');
    cancellation?.throwIfCancelled();
    await addPage.locator('form[name="serviceform"]').waitFor({ state: 'visible', timeout: 30000 });
    cancellation?.throwIfCancelled();
    await selectTicklerAssignee(addPage, providerNo);
    cancellation?.throwIfCancelled();
    await addPage.locator('textarea[name="ticklerMessage"]').fill(message);
    cancellation?.throwIfCancelled();
    await openPicker(addPage);
    cancellation?.throwIfCancelled();
    const picked = await checkFirstOfEachKind(addPage);
    cancellation?.throwIfCancelled();
    if (!picked.D || !picked.L) {
      throw new SkipCheck(`patient ${demographicNo} has no document and lab to attach; load the demo dataset`);
    }
    await saveAndClosePicker(addPage);
    cancellation?.throwIfCancelled();
    const expectedCount = Object.keys(picked).length;
    assert((await addPage.locator('#attachmentCount').innerText()).trim() === String(expectedCount),
      `add form badge did not show ${expectedCount} attachments`);
    cancellation?.throwIfCancelled();
    assert(await addPage.locator('#attachmentsSubmitted').inputValue() === '1', 'picker did not set the submitted marker');
    cancellation?.throwIfCancelled();
    await submitAddForm(addPage);
    cancellation?.throwIfCancelled();
    await addPage.close();
    cancellation?.throwIfCancelled();

    const rows = ticklerRows();
    assert(rows.length === 1, `expected one created tickler, found ${rows.length}`);
    const ticklerNo = rows[0].id;
    let live = liveRows(ticklerNo);
    assert(live.length === expectedCount, `expected ${expectedCount} ticklerdocs rows, got ${JSON.stringify(live)}`);
    for (const [doctype, documentNo] of Object.entries(picked)) {
      const row = live.find((item) => item.doctype === doctype && item.documentNo === documentNo);
      assert(row, `no live ${doctype} row for ${documentNo}: ${JSON.stringify(live)}`);
      assert(row.providerNo === providerNo, `${doctype} row provider was ${row.providerNo}, expected the session provider ${providerNo}`);
      if (doctype === 'L') {
        assert(row.labType !== '', 'lab row did not record its lab source');
      }
    }

    // 2. Edit: names listed, pre-checked, detach the document ----------------------------
    let editPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit');
    cancellation?.throwIfCancelled();
    assert((await editPage.locator('#attachmentCount').innerText()).trim() === String(expectedCount),
      'edit form badge did not show the stored attachment count');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('#attachmentNames li').count() === expectedCount, 'edit form did not list every attachment by name');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator(`#delegate_docNo${picked.D}`).count() === 1, 'document delegate input missing on edit form');
    cancellation?.throwIfCancelled();
    const storedLabType = live.find((row) => row.doctype === 'L').labType;
    // Lab ids are only unique per source, so the delegate id and the picker checkbox id carry
    // the source (delegate_labNoHL7123 / labNoHL7123) and the value carries it as "HL7:123".
    assert(await editPage.locator(`#delegate_labNo${storedLabType}${picked.L}`).inputValue() === `${storedLabType}:${picked.L}`,
      'lab delegate input does not carry the lab source');
    cancellation?.throwIfCancelled();
    // Sender warning follows the selected recipient and does not imply that assigning a
    // tickler grants access to its attachments.
    const assignee = editPage.locator('#assignedToProviders');
    const originalAssignee = await assignee.inputValue();
    cancellation?.throwIfCancelled();
    const otherAssignee = await assignee.locator('option').evaluateAll((options, sender) =>
      options.map(option => option.value).find(value => value && value !== sender), providerNo);
    cancellation?.throwIfCancelled();
    if (otherAssignee) {
      await assignee.selectOption(otherAssignee);
    cancellation?.throwIfCancelled();
      assert(await editPage.locator('#attachmentAssigneeWarning').isVisible(),
        'a sender assigning attachments to another provider received no access warning');
    cancellation?.throwIfCancelled();
      if (await assignee.locator(`option[value="${providerNo}"]`).count()) {
        await assignee.selectOption(providerNo);
    cancellation?.throwIfCancelled();
        assert(!(await editPage.locator('#attachmentAssigneeWarning').isVisible()),
          'the warning remained when the sender assigned the tickler to themself');
    cancellation?.throwIfCancelled();
      }
      await assignee.selectOption(originalAssignee);
    cancellation?.throwIfCancelled();
    }

    // A recipient without lab read rights must see that an attachment exists, but its lab
    // source and identifier must never appear in the edit form. Saving after opening the
    // picker must retain the row; the service distinguishes an empty unreadable type from
    // an intentional deletion by checking the recipient's own permissions.
    const roles = db.rows(`SELECT role_name FROM secUserRole WHERE provider_no=${sqlString(providerNo)}`).map(([role]) => role);
    roles.push(providerNo);
    const roleList = roles.map(sqlString).join(',');
    const labObjects = ['_lab', `_lab$${demographicNo}`].map(sqlString).join(',');
    const grants = db.rows(`SELECT objectName, roleUserGroup, privilege FROM secObjPrivilege WHERE objectName IN (${labObjects}) AND roleUserGroup IN (${roleList})`);
    if (grants.length) {
      restrictedLabGrants = grants;
      try {
        db.execute(`UPDATE secObjPrivilege SET privilege='d' WHERE objectName IN (${labObjects}) AND roleUserGroup IN (${roleList})`);
        const restrictedPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit-restricted-lab');
    cancellation?.throwIfCancelled();
        const labGroup = restrictedPage.locator('#attachmentGroup_labNo');
        assert(await labGroup.locator('li.restricted').count() === 1,
          'a lab-restricted recipient was not told an attachment exists');
    cancellation?.throwIfCancelled();
        assert(await labGroup.locator('input[value], li[data-delegate-id]').count() === 0,
          'the restricted lab group exposed an attachment identifier');
    cancellation?.throwIfCancelled();
        assert(await restrictedPage.locator('.tickler-attachments input[name="labNo"]').count() === 0,
          'the restricted lab identifier was serialized into the form');
    cancellation?.throwIfCancelled();
        assert((await restrictedPage.locator('#attachmentCount').innerText()).trim() === String(expectedCount),
          'the attachment count excluded the restricted lab');
    cancellation?.throwIfCancelled();
        await openPicker(restrictedPage);
    cancellation?.throwIfCancelled();
        await saveAndClosePicker(restrictedPage);
    cancellation?.throwIfCancelled();
        assert((await restrictedPage.locator('#attachmentCount').innerText()).trim() === String(expectedCount),
          'closing the picker lost the restricted attachment count');
    cancellation?.throwIfCancelled();
        await submitEditForm(restrictedPage);
    cancellation?.throwIfCancelled();
        await restrictedPage.close();
    cancellation?.throwIfCancelled();
        assert(liveRows(ticklerNo).some((row) => row.doctype === 'L' && row.documentNo === picked.L),
          'saving the restricted form detached the lab');
      } finally {
        restoreRestrictedLabGrants();
      }
    } else {
      console.log('SKIP restricted lab check: test provider has no direct or role-based _lab grant to lower');
    }
    await openPicker(editPage);
    cancellation?.throwIfCancelled();
    const docBox = editPage.locator(`#attachDocumentsForm #docNo${picked.D}`);
    assert(await docBox.isChecked(), 'stored document was not pre-checked in the picker');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator(`#attachDocumentsForm #labNo${storedLabType}${picked.L}`).isChecked(), 'stored lab was not pre-checked in the picker');
    cancellation?.throwIfCancelled();
    await docBox.uncheck();
    cancellation?.throwIfCancelled();
    await saveAndClosePicker(editPage);
    cancellation?.throwIfCancelled();
    assert((await editPage.locator('#attachmentCount').innerText()).trim() === String(expectedCount - 1), 'badge did not drop after detaching');
    cancellation?.throwIfCancelled();
    await submitEditForm(editPage);
    cancellation?.throwIfCancelled();
    await editPage.close();
    cancellation?.throwIfCancelled();

    live = liveRows(ticklerNo);
    assert(live.length === expectedCount - 1 && !live.some((row) => row.doctype === 'D'),
      `document was not detached: ${JSON.stringify(attachmentRows(ticklerNo))}`);
    assert(attachmentRows(ticklerNo).some((row) => row.doctype === 'D' && row.deleted === 'Y'), 'detached document row was not soft-deleted');

    // 2a. Re-attaching revives the detached row instead of adding a second one ------------
    editPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit-reattach');
    cancellation?.throwIfCancelled();
    await openPicker(editPage);
    cancellation?.throwIfCancelled();
    await editPage.locator(`#attachDocumentsForm #docNo${picked.D}`).check();
    cancellation?.throwIfCancelled();
    await saveAndClosePicker(editPage);
    cancellation?.throwIfCancelled();
    await submitEditForm(editPage);
    cancellation?.throwIfCancelled();
    await editPage.close();
    cancellation?.throwIfCancelled();
    const documentRows = attachmentRows(ticklerNo).filter((row) => row.doctype === 'D');
    assert(documentRows.length === 1 && documentRows[0].deleted === '' && documentRows[0].providerNo === providerNo,
      `re-attaching the document did not revive its row: ${JSON.stringify(documentRows)}`);
    // Detach it again so the remaining steps see the same stored set as before.
    editPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit-redetach');
    cancellation?.throwIfCancelled();
    await openPicker(editPage);
    cancellation?.throwIfCancelled();
    await editPage.locator(`#attachDocumentsForm #docNo${picked.D}`).uncheck();
    cancellation?.throwIfCancelled();
    await saveAndClosePicker(editPage);
    cancellation?.throwIfCancelled();
    await submitEditForm(editPage);
    cancellation?.throwIfCancelled();
    await editPage.close();
    cancellation?.throwIfCancelled();
    live = liveRows(ticklerNo);
    assert(live.length === expectedCount - 1 && attachmentRows(ticklerNo).filter((row) => row.doctype === 'D').length === 1,
      `second detach left more than one document row: ${JSON.stringify(attachmentRows(ticklerNo))}`);

    // 2b. An attachment the picker does not offer survives Save and Close -----------------
    // The picker lists only current forms and eForms, so an older stored item has no
    // checkbox; the dialog must carry its delegate through instead of treating it as
    // un-checked. Simulated with an injected delegate the picker cannot know; the page is
    // closed without saving.
    editPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit-unlisted');
    cancellation?.throwIfCancelled();
    await editPage.evaluate(() => {
      const panel = document.querySelector('.tickler-attachments');
      const input = document.createElement('input');
      input.type = 'hidden';
      input.className = 'delegateAttachment';
      input.name = 'eFormNo';
      input.value = '987654321';
      input.id = 'delegate_eFormNo987654321';
      input.setAttribute('data-picker-id', 'eFormNo987654321');
      panel.appendChild(input);
      const item = document.createElement('li');
      item.setAttribute('data-delegate-id', 'delegate_eFormNo987654321');
      item.textContent = 'PW unlisted eForm';
      document.getElementById('attachmentNames_eFormNo').appendChild(item);
    });
    cancellation?.throwIfCancelled();
    const delegatesWithUnlisted = await editPage.locator('.delegateAttachment').count();
    cancellation?.throwIfCancelled();
    await openPicker(editPage);
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('#delegate_eFormNo987654321[data-unlisted="1"]').count() === 1, 'the picker did not mark the unlisted delegate');
    cancellation?.throwIfCancelled();
    await saveAndClosePicker(editPage);
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('#delegate_eFormNo987654321').count() === 1, 'Save and Close dropped an attachment the picker does not list');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('#attachmentNames li.unlisted', { hasText: 'PW unlisted eForm' }).count() === 1, 'Save and Close dropped the unlisted attachment name');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('.delegateAttachment').count() === delegatesWithUnlisted, 'Save and Close changed the delegate count without any change in the picker');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('#attachmentsSubmitted').inputValue() === '1', 'Save and Close did not set the submitted marker');
    cancellation?.throwIfCancelled();
    await editPage.close();
    cancellation?.throwIfCancelled();

    // 3. Edit without the picker leaves attachments alone ---------------------------------
    editPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit-plain');
    cancellation?.throwIfCancelled();
    // A picker whose load fails must not replace the selection: open it with the endpoint
    // blocked, close the empty dialog, and check that nothing was dropped or marked submitted.
    const pickerRoute = '**/previewDocs?method=fetchTicklerDocuments*';
    await editPage.route(pickerRoute, (route) => route.abort());
    cancellation?.throwIfCancelled();
    const delegatesBefore = await editPage.locator('.delegateAttachment').count();
    cancellation?.throwIfCancelled();
    await editPage.locator('#manageAttachmentsBtn').click();
    cancellation?.throwIfCancelled();
    await editPage.locator('.ui-dialog .save-and-close-button').waitFor({ state: 'visible', timeout: 30000 });
    cancellation?.throwIfCancelled();
    await editPage.locator('.ui-dialog .save-and-close-button').click();
    cancellation?.throwIfCancelled();
    await editPage.locator('.ui-dialog').waitFor({ state: 'hidden', timeout: 30000 });
    cancellation?.throwIfCancelled();
    await editPage.unroute(pickerRoute);
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('.delegateAttachment').count() === delegatesBefore, 'closing a picker that failed to load dropped delegates');
    cancellation?.throwIfCancelled();
    assert(await editPage.locator('#attachmentsSubmitted').inputValue() === '', 'closing a picker that failed to load set the submitted marker');
    cancellation?.throwIfCancelled();
    await editPage.locator('#priority').selectOption('High');
    cancellation?.throwIfCancelled();
    await submitEditForm(editPage);
    cancellation?.throwIfCancelled();
    await editPage.close();
    cancellation?.throwIfCancelled();
    assert(liveRows(ticklerNo).length === expectedCount - 1, 'a plain edit changed the stored attachments');

    // 4. Lists ----------------------------------------------------------------------------
    const listPage = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(listPage, 'tickler-list', recorder);
    const listJson = await listPage.request.get(
      `${config.baseUrl.href}/tickler/ListTicklers?demographicNo=${encodeURIComponent(demographicNo)}&status=A&start=0&length=500`,
    );
    cancellation?.throwIfCancelled();
    assert(listJson.status() === 200, `ListTicklers returned ${listJson.status()}`);
    const listRow = (await listJson.json()).data.find((row) => row.id === Number(ticklerNo));
    cancellation?.throwIfCancelled();
    assert(listRow, 'created tickler missing from ListTicklers JSON');
    assert(listRow.links.length === expectedCount - 1, `ListTicklers carried ${listRow.links.length} links, expected ${expectedCount - 1}`);
    assert(listRow.links.every((link) => !link.restricted && typeof link.id === 'number'), `a readable link was serialised without its id or as restricted: ${JSON.stringify(listRow.links)}`);
    const labLink = listRow.links.find((link) => link.tableId === Number(picked.L));
    assert(labLink && labLink.tableName === live.find((row) => row.doctype === 'L').labType,
      `lab link did not carry its viewer code: ${JSON.stringify(listRow.links)}`);
    await gotoApp(listPage, config.baseUrl, `/tickler/ViewTicklerMain?ticklerview=A&demoview=${encodeURIComponent(demographicNo)}`, 'networkidle');
    cancellation?.throwIfCancelled();
    await listPage.locator('#ticklerResults tbody tr', { hasText: stamp }).first().waitFor({ state: 'visible', timeout: 30000 });
    cancellation?.throwIfCancelled();
    // An encounter form whose id is claimed by more than one form table renders as an unlinked
    // paperclip rather than a link to the wrong form; count both shapes, and require that the
    // lab (always addressable) is a real link.
    const listTableRow = listPage.locator('#ticklerResults tbody tr', { hasText: stamp }).first();
    const listLinks = await listTableRow.locator('a[onclick^="reportWindow"], i.fa-paperclip[title]').count();
    cancellation?.throwIfCancelled();
    assert(listLinks === expectedCount - 1, `tickler list rendered ${listLinks} attachment markers, expected ${expectedCount - 1} (picked ${JSON.stringify(picked)})`);
    assert(await listTableRow.locator('a[href*="segmentID="]').count() >= 1, 'tickler list did not link the lab attachment');
    cancellation?.throwIfCancelled();
    await gotoApp(listPage, config.baseUrl, `/tickler/ViewTicklerDemoMain?demoview=${encodeURIComponent(demographicNo)}&ticklerview=A`, 'networkidle');
    cancellation?.throwIfCancelled();
    const demoRow = listPage.locator('tr', { hasText: stamp }).first();
    const demoLinks = await demoRow.locator('a, span').filter({ hasText: /^ATT$/ }).count();
    cancellation?.throwIfCancelled();
    assert(demoLinks === expectedCount - 1, `patient tickler view rendered ${demoLinks} ATT markers, expected ${expectedCount - 1}`);
    assert(await demoRow.locator('a[href*="segmentID="]').count() >= 1, 'patient tickler view did not link the lab attachment');
    cancellation?.throwIfCancelled();
    await listPage.close();
    cancellation?.throwIfCancelled();

    // 5. Crafted requests -----------------------------------------------------------------
    const guardPage = await openEdit(context, recorder, ticklerNo, 'tickler-guard');
    cancellation?.throwIfCancelled();
    const serviceDate = db.value(`SELECT DATE(service_date) FROM tickler WHERE tickler_no=${Number(ticklerNo)}`);
    if (otherPatientDocument) {
      const refused = await postEditForm(guardPage, {
        method: 'editTickler', ticklerNo, status: 'A', priority: 'High', assignedToProviders: providerNo,
        xml_appointment_date: serviceDate, attachmentsSubmitted: '1', docNo: otherPatientDocument,
      });
    cancellation?.throwIfCancelled();
      assert(!/tickler-edit-ok/.test(refused.text), 'the edit accepted another patient\'s document');
      assert(refused.status === 400, `foreign document refusal returned HTTP ${refused.status}, expected 400`);
      assert(/id="tickler-edit-attachments-refused"/.test(refused.text), 'foreign document refusal omitted the user-facing message');
      assert(!liveRows(ticklerNo).some((row) => row.doctype === 'D'), 'another patient\'s document was attached');
    } else {
      console.log('SKIP crafted foreign-document POST: no other patient document in this database');
    }
    // A lab id is only meaningful within its source: the same id under a source that does not
    // route it to this patient must be refused, and the stored lab must survive the attempt.
    const storedLab = live.find((row) => row.doctype === 'L');
    const wrongSource = storedLab.labType === 'HL7' ? 'MDS' : 'HL7';
    const editState = () => JSON.stringify(db.rows(`SELECT status, priority, task_assigned_to, service_date, update_date,
      (SELECT COUNT(*) FROM tickler_comments WHERE tickler_no=${Number(ticklerNo)}),
      (SELECT COUNT(*) FROM tickler_update WHERE tickler_no=${Number(ticklerNo)})
      FROM tickler WHERE tickler_no=${Number(ticklerNo)}`));
    const beforeRejectedEdit = editState();
    const wrongSourceRefused = await postEditForm(guardPage, {
      method: 'editTickler', ticklerNo, status: 'A', priority: 'Low', assignedToProviders: providerNo,
      newMessage: `${stamp} rejected comment must roll back`,
      xml_appointment_date: serviceDate, attachmentsSubmitted: '1', labNo: `${wrongSource}:${storedLab.documentNo}`,
    });
    cancellation?.throwIfCancelled();
    assert(!/tickler-edit-ok/.test(wrongSourceRefused.text), 'the edit accepted a lab id under the wrong source');
    assert(wrongSourceRefused.status === 400, `wrong-source lab refusal returned HTTP ${wrongSourceRefused.status}, expected 400`);
    assert(editState() === beforeRejectedEdit, 'rejected attachment edit saved fields, history or comment');
    assert(liveRows(ticklerNo).some((row) => row.doctype === 'L' && row.labType === storedLab.labType && row.documentNo === storedLab.documentNo),
      `stored lab was disturbed by the refused wrong-source POST: ${JSON.stringify(attachmentRows(ticklerNo))}`);
    // patientLabRouting also routes documents under DOC; a document id submitted as a DOC lab
    // must be refused as malformed rather than stored as a lab that later links as a document.
    // The document was detached in step 2; any document row, deleted or live, supplies an id.
    const storedDocument = attachmentRows(ticklerNo).find((row) => row.doctype === 'D');
    const docSourceRefused = await postEditForm(guardPage, {
      method: 'editTickler', ticklerNo, status: 'A', priority: 'High', assignedToProviders: providerNo,
      xml_appointment_date: serviceDate, attachmentsSubmitted: '1', labNo: `DOC:${storedDocument.documentNo}`,
    });
    cancellation?.throwIfCancelled();
    assert(!/tickler-edit-ok/.test(docSourceRefused.text), 'the edit accepted a document id submitted as a DOC lab');
    assert(docSourceRefused.status === 400, `malformed lab refusal returned HTTP ${docSourceRefused.status}, expected 400`);
    assert(!liveRows(ticklerNo).some((row) => row.doctype === 'L' && row.labType === 'DOC'),
      `a DOC-sourced lab row was stored: ${JSON.stringify(attachmentRows(ticklerNo))}`);

    for (const [language, expectedLang, expectedText] of [
      ['de-DE', 'en', 'One or more items were refused'],
      ['de-DE,fr-CA;q=0.9', 'fr-CA', 'Un ou plusieurs'],
    ]) {
      const localizedRefusal = await postEditForm(guardPage, {
        method: 'editTickler', ticklerNo, status: 'A', priority: 'High', assignedToProviders: providerNo,
        xml_appointment_date: serviceDate, attachmentsSubmitted: '1', labNo: `DOC:${storedDocument.documentNo}`,
      }, language);
      assert(localizedRefusal.status === 400, `localized refusal returned HTTP ${localizedRefusal.status}`);
      assert(localizedRefusal.text.includes(`<html lang="${expectedLang}">`), 'refusal language tag did not follow bundle fallback');
      assert(localizedRefusal.text.includes(expectedText), 'refusal message did not match its declared language');
    }

    // Submit the real edit form into its hidden iframe. A refusal must keep every typed
    // value and the selection available for correction, then allow a successful retry.
    const unsavedComment = `${stamp} retained comment after refusal`;
    await guardPage.locator('#newMessage').fill(unsavedComment);
    await guardPage.locator('#priority').selectOption('Low');
    await guardPage.locator('#status').selectOption('C');
    await openPicker(guardPage);
    await guardPage.locator(`#attachDocumentsForm #docNo${storedDocument.documentNo}`).check();
    await saveAndClosePicker(guardPage);
    const beforeRefusalForm = await guardPage.locator('form[name="serviceform"]').evaluate((form) =>
      Array.from(new FormData(form).entries()));
    await guardPage.evaluate((labNo) => {
      const form = document.forms.serviceform;
      form.elements.attachmentsSubmitted.value = '1';
      const forged = document.createElement('input');
      forged.type = 'hidden';
      forged.name = 'labNo';
      forged.value = labNo;
      forged.id = 'forged-lab-probe';
      form.appendChild(forged);
    }, `DOC:${storedDocument.documentNo}`);
    const beforeUiRefusal = editState();
    const beforeUiAttachments = JSON.stringify(attachmentRows(ticklerNo));
    const refusalResponse = guardPage.waitForResponse((response) =>
      response.url().endsWith('/tickler/EditTickler') && response.request().method() === 'POST');
    await guardPage.locator('input[name="updateTickler"]').click();
    const iframeStatus = (await refusalResponse).status();
    assert(iframeStatus === 400, `iframe attachment refusal returned HTTP ${iframeStatus}, expected 400`);
    await guardPage.locator('#error .tickler-validation-message').waitFor({ state: 'visible' });
    const refusalText = await guardPage.locator('#error').innerText();
    assert(refusalText.includes('One or more items were refused'), 'attachment refusal message was not shown in the edit form');
    assert(await guardPage.locator('input[name="updateTickler"]').isEnabled(), 'refusal left the save button disabled');
    assert(editState() === beforeUiRefusal, 'iframe refusal saved tickler fields, history or comment');
    assert(JSON.stringify(attachmentRows(ticklerNo)) === beforeUiAttachments, 'iframe refusal changed stored attachments');
    await guardPage.locator('#forged-lab-probe').evaluate((input) => input.remove());
    await guardPage.locator('#attachmentsSubmitted').evaluate((input, value) => { input.value = value; },
      beforeRefusalForm.find(([name]) => name === 'attachmentsSubmitted')[1]);
    const afterRefusalForm = await guardPage.locator('form[name="serviceform"]').evaluate((form) =>
      Array.from(new FormData(form).entries()));
    assert(JSON.stringify(afterRefusalForm) === JSON.stringify(beforeRefusalForm), 'refusal lost entered form values or attachment selections');
    // Revalidate the corrected attachment selection while saving the retained values.
    await guardPage.locator('#attachmentsSubmitted').evaluate((input) => { input.value = '1'; });
    await submitEditForm(guardPage);
    assert(db.value(`SELECT CONCAT(status, '|', priority) FROM tickler WHERE tickler_no=${Number(ticklerNo)}`) === 'C|Low',
      'corrected retry did not save the retained status and priority');
    const expectedAfterRetry = JSON.parse(beforeUiAttachments).map((row) =>
      row.doctype === 'D' && row.documentNo === storedDocument.documentNo ? { ...row, deleted: '' } : row);
    assert(JSON.stringify(attachmentRows(ticklerNo)) === JSON.stringify(expectedAfterRetry),
      'corrected retry did not add the newly selected document while preserving the other attachments');
    assert(db.value(`SELECT COUNT(*) FROM tickler_comments WHERE tickler_no=${Number(ticklerNo)} AND message=${sqlString(unsavedComment)}`) === '1',
      'corrected retry did not save the retained comment exactly once');
    await guardPage.close();
    const verbPage = await openEdit(context, recorder, ticklerNo, 'tickler-verb-guard');
    const getStatus = await verbPage.evaluate(async (ctx) => {
      const response = await fetch(`${ctx}/tickler/EditTickler?method=editTickler&ticklerNo=1`, { credentials: 'same-origin' });
      return response.status;
    }, config.baseUrl.pathname);
    cancellation?.throwIfCancelled();
    assert(getStatus === 405, `GET to the address that saves the edit returned ${getStatus}, expected 405`);
    const badPicker = await verbPage.request.get(`${config.baseUrl.href}/previewDocs?method=fetchTicklerDocuments&demographicNo=abc`);
    cancellation?.throwIfCancelled();
    assert(badPicker.status() === 400, `picker endpoint returned ${badPicker.status()} for a non-numeric demographic, expected 400`);
    const picker = await verbPage.request.get(`${config.baseUrl.href}/previewDocs?method=fetchTicklerDocuments&demographicNo=${encodeURIComponent(demographicNo)}`);
    cancellation?.throwIfCancelled();
    assert(picker.status() === 200 && /attachDocumentsForm/.test(await picker.text()), 'picker endpoint did not render the picker for the patient');
    cancellation?.throwIfCancelled();
    await verbPage.close();
    cancellation?.throwIfCancelled();

    // 6. An item re-filed to another patient since it was attached -----------------------
    // The lab's routing is moved to another patient underneath the stored row: the Edit
    // window and the list JSON leave the row out, and a save that resubmits it detaches it
    // (audited) instead of keeping another patient's item on this tickler.
    const otherPatient = db.value(`SELECT demographic_no FROM demographic WHERE demographic_no<>${Number(demographicNo)} AND demographic_no>0 ORDER BY demographic_no LIMIT 1`);
    if (otherPatient) {
      const movedLab = live.find((row) => row.doctype === 'L');
      const routingIds = db.rows(`SELECT id FROM patientLabRouting WHERE lab_no=${Number(movedLab.documentNo)} AND lab_type=${sqlString(movedLab.labType)} AND demographic_no=${Number(demographicNo)}`).map(([id]) => Number(id));
      assert(routingIds.length > 0 && routingIds.every(id => Number.isSafeInteger(id) && id > 0), 'missing owned lab routing rows');
      movedLabFixture = { labNo: movedLab.documentNo, labType: movedLab.labType, otherPatient, routingIds };
      db.execute(`UPDATE patientLabRouting SET demographic_no=${Number(otherPatient)} WHERE id IN (${routingIds.join(',')}) AND lab_no=${Number(movedLab.documentNo)} AND lab_type=${sqlString(movedLab.labType)} AND demographic_no=${Number(demographicNo)}`);
      const movedPage = await openEdit(context, recorder, ticklerNo, 'tickler-edit-moved');
    cancellation?.throwIfCancelled();
      assert(await movedPage.locator(`#delegate_labNo${movedLab.labType}${movedLab.documentNo}`).count() === 0,
        'edit form still lists a lab re-filed to another patient');
    cancellation?.throwIfCancelled();
      const movedJson = await movedPage.request.get(
        `${config.baseUrl.href}/tickler/ListTicklers?demographicNo=${encodeURIComponent(demographicNo)}&status=C&start=0&length=500`,
      );
    cancellation?.throwIfCancelled();
      const movedRow = (await movedJson.json()).data.find((row) => row.id === Number(ticklerNo));
    cancellation?.throwIfCancelled();
      assert(movedRow && !movedRow.links.some((link) => link.tableName === movedLab.labType && link.tableId === Number(movedLab.documentNo)),
        `ListTicklers still carries a lab re-filed to another patient: ${JSON.stringify(movedRow && movedRow.links)}`);
      assert(liveRows(ticklerNo).some((row) => row.doctype === 'L'), 'reading the tickler changed its stored rows');
      const staleSave = await postEditForm(movedPage, {
        method: 'editTickler', ticklerNo, status: 'A', priority: 'High', assignedToProviders: providerNo,
        xml_appointment_date: serviceDate, attachmentsSubmitted: '1', labNo: `${movedLab.labType}:${movedLab.documentNo}`,
      });
    cancellation?.throwIfCancelled();
      assert(/tickler-edit-ok/.test(staleSave.text), `resubmitting a moved lab failed the edit: HTTP ${staleSave.status}`);
      assert(!liveRows(ticklerNo).some((row) => row.doctype === 'L'), 'a lab re-filed to another patient stayed attached after a save');
      assert(attachmentRows(ticklerNo).some((row) => row.doctype === 'L' && row.deleted === 'Y'), 'the moved lab row was not soft-deleted');
      await movedPage.close();
    cancellation?.throwIfCancelled();
      restoreMovedLab();
    } else {
      console.log('SKIP re-filed item step: only one patient in this database');
    }

    const pageErrors = recorder.pageErrors || [];
    assert(pageErrors.length === 0, `pages reported uncaught errors: ${JSON.stringify(pageErrors)}`);

    await context.close();
    cancellation?.throwIfCancelled();
    console.log(`PASS tickler attachments: ${expectedCount} attached through the picker (${Object.keys(picked).join('')}), one detached, re-attached (row revived) and detached again, unlisted item kept, failed picker load and plain edit untouched, lists rendered, crafted requests (foreign document, wrong lab source, DOC lab source, GET, bad picker id) refused, re-filed lab left out and detached on save`);
  } catch (error) {
    if (error instanceof SkipCheck) {
      console.log(`SKIP ${error.message}`);
      process.exitCode = EXIT_SKIP;
    } else {
      console.error('FAIL tickler attachments Playwright check');
      console.error(error.stack || error.message);
      console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
      process.exitCode = 1;
    }
  } finally {
    restoreRestrictedLabGrants();
    cleanupRows();
    db.dispose();
    await browser.close();
  }
});
