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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Local-only browser regression check for Rich Text Letter attachment behavior.
 * Requires MYSQL_HOST/USER/PASSWORD/DATABASE for source assertions and owned fixture cleanup.
 */


const legacyHarness=require('./lib/legacy-check');
const fs = require('fs');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { createSqlRunner, readConfig, sqlString } = require('./lib/playwright-harness');
const databaseConfig = readConfig({ require: ['MYSQL_PASSWORD'] });
const db = createSqlRunner(databaseConfig.mysql);
const stamp = `RTL_SOURCE_${Date.now()}_${process.pid} & "follow-up" <test>`;
const {
  assert,
  buildArtifactPath,
  buildFailureDetails,
  createRecorder,
  findLibraryEform,
  getLaunchOptions,
  gotoApp,
  invokeFetchAttached,
  letterAttachButton,
  login,
  openAddEform,
  openAttachPopup,
  openManager,
  saveCurrentEform,
  screenshot,
  validateBaseUrl,
  waitForPopupReady,
  wirePage,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
  demographicNo: process.env.RTL_DEMOGRAPHIC_NO || '1',
  screenshotDir: process.env.RTL_SCREENSHOT_DIR || '/tmp',
  formName: process.env.RTL_FORM_NAME || 'Rich Text Letter',
};

const importName = `RTL_7410_${Date.now()}_${process.pid}`;
let imported = false;

// Exercise a new, renamed upload with the original demo-only popup contract.
// RTL_IMPORT_HTML can point at eFormbox rich-text-letter-2020/rtl2.0.txt or
// RichTextLetter.html extracted from Rich86Text86Letter(1).zip.
async function importLetter(manager, controlId) {
  const source = process.env.RTL_IMPORT_HTML
    ? fs.readFileSync(process.env.RTL_IMPORT_HTML)
    : Buffer.from(db.value('SELECT HEX(form_html) FROM eform WHERE fid=?', [controlId]), 'hex');
  let html = source.toString('utf8');
  if (!process.env.RTL_IMPORT_HTML) {
    // Keep the installed editor and replace the two hooks with their legacy equivalents.
    html = html.replace(/<\/body>/i, `<script>
      function popupEformUpload() { window.open('../eform/attachEform.jsp?demo=' + gup('demographic_no')); }
      function fetchAttached() { return fetch('../eform/displayAttachedFiles.jsp?requestId=\${fdid}'); }
    </script></body>`);
  }
  assert(html.includes('attachEform.jsp?demo=') && html.includes('displayAttachedFiles.jsp'), 'Expected legacy letter hooks');
  assert(db.value('SELECT COUNT(*) FROM eform WHERE form_name=?', [importName]) === '0', 'Import name already exists');
  const frame = manager.frameLocator('#uploadFrame');
  await frame.locator('input[name="formName"]').fill(importName);
  await frame.locator('input[name="formSubject"]').fill(importName);
  await frame.locator('#formHtml').setInputFiles({ name: importName + '.html', mimeType: 'text/html', buffer: Buffer.from(html) });
  imported = true;
  const [uploaded] = await Promise.all([
    manager.waitForResponse(r => new URL(r.url()).pathname.endsWith('/eform/uploadHtml') && r.request().method() === 'POST'),
    frame.locator('input.upload[type="submit"]').click(),
  ]);
  assert(uploaded.ok(), 'Template upload failed');
  const id = db.value('SELECT fid FROM eform WHERE form_name=?', [importName]);
  assert(/^[1-9]\d*$/.test(id) && id !== controlId, 'Fresh letter import failed');
  return id;
}

async function expectSaveFirst(page) {
  const dialog = page.waitForEvent('dialog', {timeout: 15000}).then(prompt => {
    const message = prompt.message();
    // wirePage handles dismissal.
    assert(message.includes('Save this letter'), 'No save-first guidance');
  });
  await Promise.all([dialog, letterAttachButton(page).click()]);
}

async function checkLetter(context, recorder, cancellation, fid, isImport) {
    const addPage = await openAddEform(context, config, recorder, fid, config.demographicNo, 'rtl-behavior-add');
    cancellation?.throwIfCancelled();
    await expectSaveFirst(addPage);
    const subject = isImport ? importName : stamp;
    // Fresh databases can allocate the same number from the two independent sequences.
    let fdid = await saveCurrentEform(addPage, subject);
    const collision = fdid === fid;
    if (collision) fdid = await saveCurrentEform(addPage, subject);
    assert(fdid !== fid, 'Expected distinct template and instance IDs');
    cancellation?.throwIfCancelled();

    const token = addPage.locator('input[name=carlosEformSubmission]');
    const originalToken = await token.inputValue();
    const popup = await openAttachPopup(addPage, context);
    cancellation?.throwIfCancelled();
    await waitForPopupReady(popup, recorder, 'rtl-behavior-popup');
    cancellation?.throwIfCancelled();
    const popupUrl = new URL(popup.url());
    assert(popupUrl.pathname.endsWith('/eform/attachEform') && popupUrl.searchParams.get('demo') === config.demographicNo,
      'Picker used a legacy route or wrong chart');
    const requestId = popupUrl.searchParams.get('requestId');
    assert(requestId === fdid, `Attach popup requestId should match saved fdid ${fdid}, got ${requestId || '(empty)'}`);

    await screenshot(popup, config.screenshotDir, 'rtl-attachment-behavior-popup-before-submit');
    cancellation?.throwIfCancelled();

    const firstDoc = popup.locator('input[name="docNo"]').first();
    await firstDoc.waitFor({ state: 'attached', timeout: 15000 });
    cancellation?.throwIfCancelled();
    const selectedDocValue = await firstDoc.getAttribute('value');
    cancellation?.throwIfCancelled();
    assert(/^[1-9]\d*$/.test(selectedDocValue), 'RTL attachment popup did not expose a document checkbox value');
    await firstDoc.check();
    cancellation?.throwIfCancelled();
    const lab = popup.locator('input[name="labNo"][value^="HL7:"]').first();
    await lab.waitFor({state:'attached', timeout:15000});
    cancellation?.throwIfCancelled();
    const selectedLabValue = await lab.inputValue();
    cancellation?.throwIfCancelled();
    assert(/^HL7:[1-9][0-9]*$/.test(selectedLabValue), 'lab selection lost its source');
    await lab.check();
    cancellation?.throwIfCancelled();

    const submit = popup.locator('input[type="submit"][value="Attach Selected"]');
    const post = () => popup.waitForResponse(r => r.url().endsWith('/eform/attachDoc') && r.request().method() === 'POST');
    const count = () => db.value("SELECT COUNT(*) FROM EFormDocs WHERE fdid=? AND doctype='D' AND document_no=? AND deleted IS NULL", [fdid, selectedDocValue]);
    if (isImport) {
      const hidden = popup.locator('input[name=requestId]');
      await hidden.evaluate(input => { input.disabled = true; });
      const [failed] = await Promise.all([post(), submit.click()]);
      assert(failed.status() === 400, 'Missing requestId must fail');
      await popup.locator('#attachmentStatus').filter({hasText: 'Could not confirm'}).waitFor();
      assert(count() === '0' && !await addPage.locator('#tdAttachedDocs .doc').count(), 'Rejected save changed attachments');
      await hidden.evaluate(input => { input.disabled = false; });
    }
    const [saved, refresh] = await Promise.all([
      post(),
      addPage.waitForResponse(r => new URL(r.url()).pathname.endsWith('/eform/displayAttachedFiles')),
      submit.click(),
    ]);
    const posted = new URLSearchParams(saved.request().postData());
    assert(saved.ok() && posted.get('requestId') === fdid && posted.get('demoNo') === config.demographicNo, 'Wrong attachment POST');
    assert(refresh.ok() && new URL(refresh.url()).searchParams.get('requestId') === fdid, 'Wrong sidebar refresh');
    const visibleDoc = page => page.locator('#tdAttachedDocs .doc')
      .and(page.getByText(`Doc #${selectedDocValue}`, {exact: true}));
    await visibleDoc(addPage).waitFor();
    assert(await token.inputValue() !== originalToken, 'Next save would reuse a stale attachment snapshot');
    assert(count() === '1', 'Expected exactly one active document');
    assert(await addPage.locator('#attachDocumentList [name=docNo]').inputValue() === selectedDocValue, 'Next save would lose the document');
    cancellation?.throwIfCancelled();
    await screenshot(popup, config.screenshotDir, 'rtl-attachment-behavior-popup-after-submit');
    cancellation?.throwIfCancelled();
    await popup.close();
    cancellation?.throwIfCancelled();
    assert(db.value(`SELECT COUNT(*) FROM EFormDocs WHERE fdid=${Number(fdid)} AND doctype='L' AND lab_type='HL7' AND document_no=${Number(selectedLabValue.split(':')[1])} AND deleted IS NULL`) === '1',
      'saved eForm attachment did not preserve the selected lab source');

    const reopenedPopup = await openAttachPopup(addPage, context);
    cancellation?.throwIfCancelled();
    await waitForPopupReady(reopenedPopup, recorder, 'rtl-behavior-popup-reopen');
    cancellation?.throwIfCancelled();
    const reopenedDoc = reopenedPopup.locator(`input[name="docNo"][value="${selectedDocValue}"]`);
    await reopenedDoc.waitFor({ state: 'attached', timeout: 15000 });
    cancellation?.throwIfCancelled();
    assert(await reopenedDoc.isChecked(), `Reopened attach popup should keep document ${selectedDocValue} checked`);
    cancellation?.throwIfCancelled();
    assert(await reopenedPopup.locator(`input[name="labNo"][value="${selectedLabValue}"]`).isChecked(), 'reopened eForm lost its source-qualified lab');
    cancellation?.throwIfCancelled();
    await screenshot(reopenedPopup, config.screenshotDir, 'rtl-attachment-behavior-popup-reopen');
    cancellation?.throwIfCancelled();
    await reopenedPopup.close();
    cancellation?.throwIfCancelled();

    const fetchResult = await invokeFetchAttached(addPage);
    cancellation?.throwIfCancelled();
    assert(fetchResult.hasFunction, 'Rich Text Letter page did not expose fetchAttached() after popup submit');
    assert(!fetchResult.error, `fetchAttached() threw after popup submit: ${fetchResult.error}`);
    assert(!/Error loading attachments|HTTP Status 500/i.test(fetchResult.text), `Attachment sidebar rendered an error after empty submit: ${fetchResult.text}`);
    await screenshot(addPage, config.screenshotDir, 'rtl-attachment-behavior-main');
    cancellation?.throwIfCancelled();

    const viewPage = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(viewPage, 'rtl-behavior-saved-view', recorder);
    await gotoApp(viewPage, config.baseUrl, `/eform/efmshowform_data?fdid=${encodeURIComponent(fdid)}`);
    cancellation?.throwIfCancelled();
    await viewPage.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await visibleDoc(viewPage).waitFor();
    if (isImport) {
      await viewPage.close();
      // Save directly from the editor that launched the paperclip, without reloading it.
      const revision = await saveCurrentEform(addPage, subject);
      assert(revision !== fdid, 'Expected a new revision after updating attachments');
      assert(db.value("SELECT COUNT(*) FROM EFormDocs WHERE fdid=? AND deleted IS NULL AND doctype='D' AND document_no=?",
        [revision, selectedDocValue]) === '1', 'The next revision lost or duplicated the document');
      assert(db.value("SELECT COUNT(*) FROM EFormDocs WHERE fdid=? AND deleted IS NULL AND doctype='L' AND lab_type='HL7' AND document_no=?",
        [revision, selectedLabValue.split(':')[1]]) === '1', 'The next revision lost or duplicated the lab');
      await addPage.close();
      console.log('PASS imported letter saved, refreshed and reopened with the selected document');
      return;
    }
    const reopenedSubject = await viewPage.locator('#remote_eform_subject').inputValue();
    cancellation?.throwIfCancelled();
    if (reopenedSubject !== stamp) {
      console.error('Synthetic subject diagnostics', JSON.stringify({
        storedMatches: db.value(`SELECT COUNT(*) FROM eform_data WHERE fdid=${Number(fdid)} AND subject=${sqlString(stamp)}`),
        controls: await viewPage.locator('[name=subject]').evaluateAll(fields => fields.map(field => ({
          value: field.value, type: field.type, id: field.id,
          formIndex: Array.from(document.forms).indexOf(field.form),
        }))),
      }));
    cancellation?.throwIfCancelled();
    }
    assert(reopenedSubject === stamp,
      `reopening the saved eForm changed its synthetic subject: ${JSON.stringify(reopenedSubject)}`);
    // Let the Rich Text Letter editor finish initializing (the toolbar guard refuses to save while
    // the legacy " loading... " template placeholder is still present).
    await viewPage.waitForFunction(
      () => !Array.from(document.querySelectorAll('select option')).some((o) => o.textContent.trim() === 'loading...'),
      { timeout: 20000 },
    ).catch(() => {});
    cancellation?.throwIfCancelled();
    const mergedPdfPath = buildArtifactPath(config.screenshotDir, `rtl-attachment-merged-${Date.now()}`, '.pdf');
    const downloadPromise = viewPage.waitForEvent('download', { timeout: 90000 });
    // Independent ownership marker lets cleanup find the PDF revision even if subject
    // preservation regresses. Never infer ownership from an ID range or creation time.
    await viewPage.evaluate(owner => {
      const marker = document.createElement('input');
      marker.type = 'hidden';
      marker.name = 'prValidationOwner';
      marker.value = owner;
      document.forms[0].appendChild(marker);
    }, stamp);
    cancellation?.throwIfCancelled();
    await viewPage.locator('#remoteDownloadButton').click();
    cancellation?.throwIfCancelled();
    const download = await downloadPromise;
    cancellation?.throwIfCancelled();
    await download.saveAs(mergedPdfPath);
    cancellation?.throwIfCancelled();
    assert(db.value(`SELECT COUNT(*) FROM eform_data WHERE demographic_no=${Number(config.demographicNo)} AND subject=${sqlString(stamp)}`) === (collision ? '3' : '2'),
      'PDF export must preserve the subject on its saved revision');
    const mergedBytes = fs.readFileSync(mergedPdfPath);
    assert(mergedBytes.subarray(0, 5).toString('utf8') === '%PDF-', 'Merged eForm+attachment payload was not a PDF');
    const mergedRaw = mergedBytes.toString('latin1');
    assert(mergedRaw.includes('%%EOF'), 'Merged PDF is truncated (missing %%EOF trailer)');
    // The attached dev document (LifeLabs report) is large; a merged output far above the
    // letter-alone size (~10KB) proves the attachment pages are actually in the packet. Page and
    // font dictionaries live inside compressed object streams after the PDFBox merge, so raw
    // byte-level page counts or FontFile tokens are not reliable — size and structure are. The
    // deep regression pin for the flatten font-corruption lives in
    // DocumentAttachmentManagerImplUnitTest (no-AcroForm flatten must leave the file byte-identical).
    assert(mergedBytes.length > 50000, `Merged eForm+attachment PDF looks attachment-less (${mergedBytes.length} bytes)`);
    fs.rmSync(mergedPdfPath, { force: true });
    await viewPage.close();
    cancellation?.throwIfCancelled();

    await addPage.close();
    cancellation?.throwIfCancelled();

    console.log(`PASS rtl attachment submit stays stable and reopens with selected documents pre-checked (fdid ${fdid}, doc ${selectedDocValue}); merged PDF download verified (${mergedBytes.length} bytes)`);
}

legacyHarness.runLegacyCheck('eform-rtl-attachment-behavior',async context=>{
  await (async({cancellation})=>{
  assert(/^[1-9][0-9]*$/.test(config.demographicNo), 'RTL_DEMOGRAPHIC_NO must be a positive ID');
  const recorder = createRecorder();
  const browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
  try {
    const context = await browser.newContext({ acceptDownloads: true, ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1440, height: 1100 } });
    cancellation?.throwIfCancelled();
    const landingPage = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    const managerPage = await openManager(context, config, recorder, 'rtl-manager');
    cancellation?.throwIfCancelled();
    const { fid: control } = await findLibraryEform(managerPage, config.formName);
    const fresh = await importLetter(managerPage, control);
    cancellation?.throwIfCancelled();
    await managerPage.close();
    cancellation?.throwIfCancelled();

    await checkLetter(context, recorder, cancellation, control, false);
    await checkLetter(context, recorder, cancellation, fresh, true);
    await context.close();
  } catch (error) {
    console.error('FAIL rtl attachment behavior Playwright check');
    console.error(error.stack || error.message);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    try {
      await browser.close();
    } finally {
      try {
        const ids = db.rows(`SELECT fdid FROM eform_data d WHERE demographic_no=${Number(config.demographicNo)} AND (subject IN (${sqlString(stamp)},${sqlString(importName)}) OR EXISTS (SELECT 1 FROM eform_values v WHERE v.fdid=d.fdid AND v.var_name='prValidationOwner' AND v.var_value=${sqlString(stamp)}))`).map(([id]) => Number(id));
        if (ids.length) {
          db.execute(`START TRANSACTION; DELETE FROM EFormDocs WHERE fdid IN (${ids.join(',')}); DELETE FROM eform_values WHERE fdid IN (${ids.join(',')}); DELETE FROM eform_data WHERE fdid IN (${ids.join(',')}) AND demographic_no=${Number(config.demographicNo)}; COMMIT`);
        }
        if (imported) db.execute('DELETE FROM eform WHERE form_name=?', [importName]);
        assert(db.value(`SELECT COUNT(*) FROM eform_data WHERE subject=${sqlString(stamp)}`) === '0', 'owned eForm fixture remains');
      } finally {
        db.dispose();
      }
    }
  }
})(context).catch(error => { console.error(error.message); process.exitCode = 1; });
});
