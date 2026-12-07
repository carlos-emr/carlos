#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Local-only browser regression check for the Rich Text Letter's Print and PDF workflows, driven the
 * way a clinician drives them, against a running CARLOS (devcontainer Tomcat or a packaged install
 * through nginx). It covers the defects that shipped green through every other check:
 *
 *   1. Save PDF Only produces a real PDF download and retains the editor window;
 *   2. toolbar Download produces the same packet;
 *   3. the form's own "PDF" / "Submit & PDF" buttons (printControl.js) still produce a real PDF
 *      download (they used to be a plain Save: the print flag was never posted, and the server had
 *      no mapped result for it anyway); "PDF" leaves the window open, "Submit & PDF" auto-closes it
 *      after the download like a plain Submit. The floating toolbar hides these buttons, so the
 *      check dispatches their click: forms and scripts that call them remain supported;
 *   4. Print Only PDF prints current unsaved editor content without saving or navigating;
 *   5. regular Print invokes the editor iframe and saves, and the form's own "Submit & Print"
 *      (PrintSaveButton, also hidden by the toolbar) prints the iframe and submits through the CSP
 *      timer shim;
 *   6. the Preventions sidebar button loads through eform/rtlPreventions.do (unmapped before);
 *   7. a clinic .rtl template loads with a script-free CSP and stays editable by the parent.
 *      By default the check uses
 *      clinic_letter.rtl, which EFormAssetDeployer seeds into the eForm images directory on every
 *      install, so this step needs no fixture (#4412). RTL_TEMPLATE_NAME names a different one,
 *      e.g. a clinic-uploaded template (deb-install-validation.md fixture c); if that template is
 *      not installed the step falls back to the seeded one, and a run that otherwise passes reports
 *      SKIP (exit 2) naming the missing fixture, rather than failing on a template it was never given.
 *
 * Every page is checked for uncaught JS errors and severe console errors; the only tolerated one is
 * the stamps.js 404 of an install whose stamps.js placeholder was removed.
 *
 * The letters are saved for a FAKE patient this check creates (lib/owned-patient.js: last name = a FAKE-PW run marker): nothing it
 * asserts depends on a demo patient's records (the Preventions button is checked for either a table or the empty-list message).
 * The patient, the saved instances and their values are removed by the patient's key afterwards, where the application's own
 * Delete only marks an instance removed; it used to leave six instances and 56 values on demo patient 1 per run. MYSQL_* reaches
 * the database.
 *
 * Environment: BASE_URL (default http://127.0.0.1:8080/carlos), TEST_USER/TEST_PASSWORD/TEST_PIN,
 * RTL_FORM_NAME (default "Rich Text Letter"), RTL_TEMPLATE_NAME
 * (default clinic_letter.rtl; e.g. MissedAppointment.rtl), RTL_SCREENSHOT_DIR (default /tmp),
 * CHROME_PATH (optional).
 */


const legacyHarness=require('./lib/legacy-check');
const fs = require('fs');
const { chromium } = require('playwright');
const { createSqlRunner, readConfig, sqlString, shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { createOwnedPatient, eformRows, newOwnedMarker, removeOwnedPatient } = require('./lib/owned-patient');
const {
  assert,
  assertNoPageErrors,
  assertNotErrorPage,
  buildArtifactPath,
  buildFailureDetails,
  createRecorder,
  findLibraryEform,
  getLaunchOptions,
  gotoApp,
  login,
  openManager,
  screenshot,
  validateBaseUrl,
  wirePage,
} = require('./eform-local-playwright-utils');

// A non-blank starter template EFormAssetDeployer seeds on every install (see its ASSETS list), so
// the template step has something to load on a fresh package install with no fixture staged.
const SEEDED_TEMPLATE_NAME = 'clinic_letter.rtl';

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
  // The owned patient, created in main (never a demo patient).
  demographicNo: null,
  screenshotDir: process.env.RTL_SCREENSHOT_DIR || '/tmp',
  formName: process.env.RTL_FORM_NAME || 'Rich Text Letter',
  templateName: process.env.RTL_TEMPLATE_NAME || SEEDED_TEMPLATE_NAME,
  // Only an operator-named template can be a missing fixture; the seeded default being absent is a
  // deployment defect and fails like any other step.
  templateIsFixture: Boolean(process.env.RTL_TEMPLATE_NAME),
};

const LETTER_TEXT = 'Dear Dr. Smith, the patient reports "chest pain" & <cough>. Playwright RTL check.';

function escapeLikeSaveRTL(s) {
  return s.replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/'/g, '&#39;');
}

// stamps.js holds clinic signature stamps: CARLOS seeds a comment-only placeholder and never
// replaces a clinic's own, so only an install whose placeholder was removed logs a 404 + MIME
// refusal for it on every letter. Documented in docs/ui-tests/deb-install-validation.md.
function isKnownConsoleIssue(issue) {
  // Chromium's resource-load errors carry the URL in the message location, not in the text.
  const where = (issue.location && issue.location.url) || '';
  const text = issue.text || '';
  // Only the two messages a MISSING stamps.js produces are exempt: the 404 resource-load failure
  // (located at the asset URL) and the MIME refusal for the HTML 404 page (located at the letter
  // page, naming the asset). A JavaScript error thrown by an installed stamps.js is not.
  const missingStamps = (/imagefile=stamps\.js/.test(where) && /Failed to load resource/.test(text))
    || (/Refused to execute script from .*imagefile=stamps\.js/.test(text) && /MIME type/.test(text));
  // The site root's favicon is nginx's concern, not the letter's.
  const missingFavicon = /\/favicon\.ico$/.test(where) && /Failed to load resource/.test(text);
  // The installed upgrade fixture still has the old designMode handler. The policy
  // blocks it while the parent enables editing and expands the template.
  const blockedLegacyHandler = issue.label === 'rtl-template-MissedAppointment.rtl'
    && /[?&]imagefile=MissedAppointment\.rtl(?:&|$)/.test(where)
    && text.startsWith("Executing inline event handler violates the following Content Security Policy directive 'script-src 'none''.");
  return missingStamps || missingFavicon || blockedLegacyHandler;
}

async function waitForEditor(page) {
  await page.locator('#remotePrintButton').waitFor({ state: 'attached', timeout: 30000 });
  await page.locator('iframe#edit').waitFor({ state: 'attached', timeout: 30000 });
  await page.waitForFunction(() => {
    const sel = document.getElementById('template');
    return sel && !Array.from(sel.options).some((o) => o.textContent.trim() === 'loading...');
  }, null, { timeout: 30000 });
  await page.waitForFunction(() => {
    const f = document.getElementById('edit');
    const doc = f?.contentDocument;
    return doc?.readyState === 'complete' && doc.body && doc.designMode === 'on'
      && typeof measureInitialTemplateLoading === 'boolean' && !measureInitialTemplateLoading
      && measureTemplateLookupsPending === 0;
  }, null, { timeout: 30000 });
}

function editorFrame(page) {
  const frame = page.frames().find((fr) => fr.parentFrame() === page.mainFrame());
  assert(frame, 'editor iframe not found');
  return frame;
}

async function typeLetter(page, text = LETTER_TEXT) {
  const frame = editorFrame(page);
  // Contenteditable can render typed spaces as non-breaking ones, so compare as plain text.
  const plainText = () => frame.evaluate(() => document.body.innerText.replace(/\u00a0/g, ' '));
  const before = await plainText();
  await frame.locator('body').click();
  await page.keyboard.press('End');
  await page.keyboard.type(text);
  const html = await frame.evaluate(() => document.body.innerHTML);
  const landed = await plainText();
  // Check the text this call typed, not a marker an earlier save may already have put in the
  // letter: the editor must have grown by the typed text and hold one more copy of it.
  const occurrences = (haystack) => haystack.split(text).length - 1;
  assert(landed.length >= before.length + text.length && occurrences(landed) === occurrences(before) + 1,
    `typed text did not land in the editor (${before.length} -> ${landed.length} chars): ${html.slice(0, 200)}`);
  return html;
}

async function openNewLetter(context, recorder, fid, label, onRequest) {
  const page = await context.newPage();
  wirePage(page, label, recorder);
  if (onRequest) page.on('request', onRequest);
  await gotoApp(page, config.baseUrl, `/eform/efmformadd_data?fid=${encodeURIComponent(fid)}&demographic_no=${encodeURIComponent(config.demographicNo)}`);
  await assertNotErrorPage(page, label);
  await waitForEditor(page);
  return page;
}

// The legacy printControl.js / template buttons are hidden behind the floating toolbar, so a user
// click cannot reach them; a dispatched click still runs their handlers exactly as a form's own
// script calling them would.
const dispatchClick = (locator) => locator.dispatchEvent('click');

/** Waits (bounded) until the Node-side print recorder has seen `count` print() calls. */
async function waitForPrints(printLog, count, timeoutMs = 10000) {
  const deadline = Date.now() + timeoutMs;
  while (printLog.length < count && Date.now() < deadline) {
    await new Promise((resolve) => setTimeout(resolve, 50));
  }
}

/** Clicks a control that ends in a browser download and returns the saved PDF's bytes. */
async function clickAndDownloadPdf(page, locator, label, trigger = (target) => target.click()) {
  const downloadPromise = page.waitForEvent('download', { timeout: 120000 });
  const saveResponsePromise = page.waitForResponse(
    (r) => r.url().includes('/eform/addEForm') && r.request().method() === 'POST', { timeout: 120000 });
  await trigger(locator);
  const [download, saveResponse] = await Promise.all([downloadPromise, saveResponsePromise]);
  assert(saveResponse.status() < 400, `${label}: addEForm answered HTTP ${saveResponse.status()}`);
  // buildArtifactPath keeps the file under the validated artifact directory and creates it.
  const target = buildArtifactPath(config.screenshotDir, `rtl-${label}-${Date.now()}`, '.pdf');
  await download.saveAs(target);
  const bytes = fs.readFileSync(target);
  assert(download.suggestedFilename().toLowerCase().endsWith('.pdf'), `${label}: download is not a .pdf (${download.suggestedFilename()})`);
  assert(bytes.length > 1024, `${label}: PDF is implausibly small (${bytes.length} bytes)`);
  assert(bytes.subarray(0, 5).toString('latin1') === '%PDF-', `${label}: downloaded bytes are not a PDF`);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await assertNotErrorPage(page, label);
  return { bytes, file: target, name: download.suggestedFilename() };
}

/** Clicks a control whose handler ends in a save, and waits for that save's response and result page. */
async function clickAndAwaitSave(page, locator, trigger = (target) => target.click()) {
  const saveResponse = page.waitForResponse(
    (r) => r.url().includes('/eform/addEForm') && r.request().method() === 'POST', { timeout: 60000 });
  await trigger(locator);
  const response = await saveResponse;
  assert(response.status() < 400, `save POST to addEForm answered HTTP ${response.status()} (a WAF 403 means the letter was lost)`);
  await page.waitForLoadState('domcontentloaded', { timeout: 30000 }).catch(() => {});
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return response;
}

async function savedFdid(page) {
  await page.locator('#fdid').waitFor({ state: 'attached', timeout: 30000 });
  const fdid = await page.locator('#fdid').inputValue();
  assert(/^\d+$/.test(fdid), `expected a saved fdid on the page, got "${fdid}"`);
  return fdid;
}

legacyHarness.runLegacyCheck('eform-rtl-print-pdf',async({cancellation})=>{
  const recorder = createRecorder();
  const results = [];
  let missingTemplate = '';
  const step = (name, ok, detail) => { results.push({ name, ok }); console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? ' — ' + detail : ''}`); };
  const browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
  const printLog = [];
  const sql = createSqlRunner(readConfig().mysql);
  const ownedMarker = newOwnedMarker();
  // Taken before anything is saved, so only the run's own attachment rows are ever deleted.
  const ownedRows = eformRows(sql);
  let ownedPatient = null;
  try {
    const provider = sql.value(`SELECT provider_no FROM security WHERE user_name=${sqlString(config.testUser)}`);
    assert(provider, 'The configured test login has no provider');
    ownedPatient = createOwnedPatient(sql, { marker: ownedMarker, provider });
    config.demographicNo = ownedPatient;
    // A self-signed front door is only acceptable on the loopback install the runbook describes;
    // a remote HTTPS target must present a certificate the test user actually trusts.
    const loopbackTarget = /^https?:\/\/(127\.0\.0\.1|localhost|\[::1\])(:\d+)?(\/|$)/i.test(config.baseUrl);
    const context = await browser.newContext({ acceptDownloads: true, ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1440, height: 1100 } });
    cancellation?.throwIfCancelled();
    // Record window.print() from EVERY frame on the Node side (the pages navigate right after printing),
    // and neutralize window.close() so the post-save auto-close does not tear the page down under us.
    await context.exposeBinding('__carlosRecordPrint', (source, info) => { printLog.push(info); });
    cancellation?.throwIfCancelled();
    await context.addInitScript(() => {
      window.print = function () {
        window.__carlosRecordPrint({ href: location.href, isTop: window === window.top, body: (document.body || {}).innerText || '' });
      };
      window.close = () => { window.__playwrightCloseIntercepted = true; };
    });
    cancellation?.throwIfCancelled();

    const landing = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landing.close();
    cancellation?.throwIfCancelled();
    const manager = await openManager(context, config, recorder, 'rtl-manager');
    cancellation?.throwIfCancelled();
    const { fid } = await findLibraryEform(manager, config.formName);
    cancellation?.throwIfCancelled();
    await manager.close();
    cancellation?.throwIfCancelled();

    // ---------- 1. New letter: Preventions button (eform/rtlPreventions.do alias) ----------
    let page = await openNewLetter(context, recorder, fid, 'rtl-preventions');
    cancellation?.throwIfCancelled();
    const preventionsResponse = page.waitForResponse((r) => /\/eform\/rtlPreventions/.test(r.url()), { timeout: 30000 });
    await page.locator('input[name="Preventions"]').click();
    cancellation?.throwIfCancelled();
    const pr = await preventionsResponse;
    cancellation?.throwIfCancelled();
    const preventionsBody = await editorFrame(page).evaluate(() => document.body.innerText);
    cancellation?.throwIfCancelled();
    step('Preventions button loads through the rtlPreventions route with HTTP 200', pr.status() === 200, `${pr.status()} ${pr.url()}`);
    // Detail carries shape only, never the editor text: on a real patient that is clinical data,
    // and this log ends up in consoles and CI output.
    step('Preventions content lands in the editor (table or "No preventions on file.")',
      /No preventions on file|Prevention|Date/i.test(preventionsBody) && !/Error loading preventions/i.test(preventionsBody),
      `${preventionsBody.length} chars, ${/No preventions on file/i.test(preventionsBody) ? 'empty-list message' : 'prevention rows'}`);
    await page.close();
    cancellation?.throwIfCancelled();

    // ---------- 2. New letter: typing marks it dirty; toolbar Download yields a real PDF ----------
    page = await openNewLetter(context, recorder, fid, 'rtl-download');
    cancellation?.throwIfCancelled();
    step('new letter opens clean (needToConfirm=false)', (await page.evaluate(() => window.needToConfirm)) === false, '');
    cancellation?.throwIfCancelled();
    const typed = await typeLetter(page);
    cancellation?.throwIfCancelled();
    step('typing sets the dirty flag (needToConfirm=true)', (await page.evaluate(() => window.needToConfirm)) === true, '');
    cancellation?.throwIfCancelled();
    await page.locator('#remote_eform_subject').fill(`RTL print/pdf check ${Date.now()}`);
    cancellation?.throwIfCancelled();
    const dl1 = await clickAndDownloadPdf(page, page.locator('#remoteDownloadButton'), 'toolbar-download');
    cancellation?.throwIfCancelled();
    const fdidAfterDownload = await savedFdid(page);
    cancellation?.throwIfCancelled();
    step('toolbar Download saves the letter and downloads a real PDF', dl1.bytes.length > 1024, `${dl1.name}, ${dl1.bytes.length} bytes, fdid ${fdidAfterDownload}`);
    await screenshot(page, config.screenshotDir, 'rtl-print-pdf-after-download');
    cancellation?.throwIfCancelled();

    // ---------- 3. Saved letter page: Save PDF Only in the toolbar menu ----------
    const storedLetter = await page.locator('#Letter').inputValue();
    cancellation?.throwIfCancelled();
    step('saved letter stores the typed text with saveRTL() escaping', storedLetter === escapeLikeSaveRTL(typed) || storedLetter.includes(escapeLikeSaveRTL('"chest pain" & <cough>')), storedLetter.slice(0, 120));
    const reopened = await editorFrame(page).evaluate(() => document.body.innerHTML);
    cancellation?.throwIfCancelled();
    step('saved letter reopens in the editor as markup', reopened.includes('Playwright RTL check') && reopened.includes('&amp; &lt;cough&gt;'), reopened.slice(0, 120));
    await page.locator("#remotePrintOptions summary").click();
    cancellation?.throwIfCancelled();
    const dl2 = await clickAndDownloadPdf(page, page.locator("#remoteSavePdfButton"), "toolbar-save-pdf");
    cancellation?.throwIfCancelled();
    const fdidAfterPdfButton = await savedFdid(page);
    cancellation?.throwIfCancelled();
    step('Save PDF Only downloads a real PDF', dl2.bytes.length > 1024, `${dl2.name}, ${dl2.bytes.length} bytes, fdid ${fdidAfterPdfButton}`);
    // "PDF" is a preview: the saved alert (5 s countdown) never shows and the window stays open.
    // Wait past that countdown before asserting, or the check would pass vacuously.
    await page.waitForTimeout(6500);
    cancellation?.throwIfCancelled();
    step('Save PDF Only leaves the window open (no auto-close)', !(await page.evaluate(() => window.__playwrightCloseIntercepted === true)), '');
    cancellation?.throwIfCancelled();

    // ---------- 3a. Saved letter page: the form's own "PDF" button (printControl.js, print=true) ----------
    const dlLegacyPdf = await clickAndDownloadPdf(page, page.locator('input[name="pdfButton"]'), 'form-pdf-button', dispatchClick);
    cancellation?.throwIfCancelled();
    const fdidAfterLegacyPdf = await savedFdid(page);
    cancellation?.throwIfCancelled();
    step('form "PDF" button downloads a real PDF', dlLegacyPdf.bytes.length > 1024, `${dlLegacyPdf.name}, ${dlLegacyPdf.bytes.length} bytes, fdid ${fdidAfterLegacyPdf}`);
    // "PDF" is a preview: the saved alert (5 s countdown) never shows and the window stays open.
    await page.waitForTimeout(6500);
    cancellation?.throwIfCancelled();
    step('form "PDF" button leaves the window open (no auto-close)', !(await page.evaluate(() => window.__playwrightCloseIntercepted === true)), '');
    cancellation?.throwIfCancelled();

    // ---------- 3b. Print Only uses current unsaved editor content without a chart save ----------
    const currentLetter = 'Current unsaved print-only letter';
    await typeLetter(page, currentLetter);
    cancellation?.throwIfCancelled();
    printLog.length = 0;
    const printOnlySaves = [];
    const recordSave = request => {
      if (request.method() === 'POST' && /\/eform\/addEForm/.test(request.url())) printOnlySaves.push(request.url());
    };
    page.on('request', recordSave);
    const beforePrintOnlyUrl = page.url();
    await page.locator('#remotePrintOptions summary').click();
    cancellation?.throwIfCancelled();
    await page.locator('#remotePrintPdfButton').click();
    cancellation?.throwIfCancelled();
    // Observe the print itself rather than guessing how long it takes, then keep sampling well past
    // the legacy string-timer submit shim (1 s, see "Submit & Print" below): a regression that
    // saved on a timer after printing would otherwise escape a short window.
    await waitForPrints(printLog, 1);
    cancellation?.throwIfCancelled();
    await page.waitForTimeout(2500);
    cancellation?.throwIfCancelled();
    page.off('request', recordSave);
    step('Print Only PDF prints current unsaved editor text', printLog.length === 1 && !printLog[0].isTop && printLog[0].body.includes(currentLetter), '');
    step('Print Only PDF never saves or navigates', printOnlySaves.length === 0 && page.url() === beforePrintOnlyUrl && (await savedFdid(page)) === fdidAfterLegacyPdf, '');
    cancellation?.throwIfCancelled();
    step('Print Only PDF preserves the dirty flag and editable letter', (await page.evaluate(() => window.needToConfirm)) === true
      && await page.locator('#remotePrintButton').isVisible()
      && await editorFrame(page).evaluate((text) => document.body.innerText.includes(text), currentLetter), '');
    cancellation?.throwIfCancelled();

    // ---------- 3c. Saved letter page: the form's own "Submit & PDF" downloads, then auto-closes ----------
    const dl3 = await clickAndDownloadPdf(page, page.locator('input[name="pdfSaveButton"]'), 'form-submit-pdf-button', dispatchClick);
    cancellation?.throwIfCancelled();
    const fdidAfterSubmitPdf = await savedFdid(page);
    cancellation?.throwIfCancelled();
    step('form "Submit & PDF" button downloads a real PDF', dl3.bytes.length > 1024, `${dl3.name}, ${dl3.bytes.length} bytes, fdid ${fdidAfterSubmitPdf}`);
    // A submission: the result page sets isSuccess_Autoclose, so the toolbar closes the window
    // once the saved alert's countdown ends (window.close is intercepted by the init script above).
    const autoClosed = await page.waitForFunction(() => window.__playwrightCloseIntercepted === true, null, { timeout: 15000 }).then(() => true).catch(() => false);
    cancellation?.throwIfCancelled();
    step('form "Submit & PDF" then auto-closes the window after the download', autoClosed, '');
    await page.close();
    cancellation?.throwIfCancelled();

    // ---------- 4. New letter: toolbar Print prints the iframe, then saves ----------
    printLog.length = 0;
    page = await openNewLetter(context, recorder, fid, 'rtl-toolbar-print');
    cancellation?.throwIfCancelled();
    await typeLetter(page);
    cancellation?.throwIfCancelled();
    await page.locator('#remote_eform_subject').fill(`RTL toolbar print ${Date.now()}`);
    cancellation?.throwIfCancelled();
    await clickAndAwaitSave(page, page.locator('#remotePrintButton'));
    cancellation?.throwIfCancelled();
    step('toolbar Print invokes print() exactly once, on the EDITOR IFRAME', printLog.length === 1 && !printLog[0].isTop, JSON.stringify(printLog.map((c) => ({ href: c.href, isTop: c.isTop }))));
    step('toolbar Print printed document contains the typed letter', printLog.length === 1 && printLog[0].body.includes('Playwright RTL check'), '');
    await assertNotErrorPage(page, 'rtl-toolbar-print');
    cancellation?.throwIfCancelled();
    const fdidAfterPrint = await savedFdid(page);
    cancellation?.throwIfCancelled();
    step('toolbar Print then saves the letter (new fdid on the result page)', /^\d+$/.test(fdidAfterPrint) && fdidAfterPrint !== fdidAfterSubmitPdf, `fdid ${fdidAfterPrint}`);
    await page.close();
    cancellation?.throwIfCancelled();

    // ---------- 5. New letter: the form's own "Submit & Print" ----------
    printLog.length = 0;
    page = await openNewLetter(context, recorder, fid, 'rtl-form-print');
    cancellation?.throwIfCancelled();
    await typeLetter(page);
    cancellation?.throwIfCancelled();
    await page.locator('#remote_eform_subject').fill(`RTL submit and print ${Date.now()}`);
    cancellation?.throwIfCancelled();
    const printSave = page.locator('input[name="PrintSaveButton"]');
    // The form's own button submits through a 1s string timer (the CSP shim), so wait for the save
    // itself rather than for whatever load state the still-current page happens to report.
    await clickAndAwaitSave(page, printSave, dispatchClick);
    cancellation?.throwIfCancelled();
    step('"Submit & Print" prints the editor iframe', printLog.length === 1 && !printLog[0].isTop, '');
    await assertNotErrorPage(page, 'rtl-form-print');
    cancellation?.throwIfCancelled();
    const fdidAfterFormPrint = await savedFdid(page);
    cancellation?.throwIfCancelled();
    step('"Submit & Print" submits through the string-timer shim and saves', /^\d+$/.test(fdidAfterFormPrint) && fdidAfterFormPrint !== fdidAfterPrint, `fdid ${fdidAfterFormPrint}`);
    await page.close();
    cancellation?.throwIfCancelled();

    // ---------- 6. Every shipped template fills without false AP lookup warnings (#5625) ----------
    const templates = [...new Set(['clinic_letter.rtl', 'patient_letter.rtl', 'consultation_letter.rtl', config.templateName])];
    let templateLookupRequests = 0;
    for (const requestedTemplate of templates) {
      const lookupKeys = [];
      // Observe before navigation: the configured default can warm the cache before selection.
      page = await openNewLetter(context, recorder, fid, 'rtl-template-' + requestedTemplate, request => {
        const query = new URL(request.url()).searchParams;
        if (query.get('oscarAPCacheLookupType') === 'template') {
          templateLookupRequests++;
          lookupKeys.push(...query.getAll('key'));
        }
      });
      cancellation?.throwIfCancelled();
      let templateName = requestedTemplate;
      if (config.templateIsFixture && requestedTemplate === config.templateName
          && (await page.locator(`#template option[value="${templateName}"]`).count()) !== 1) {
        missingTemplate = templateName;
        templateName = SEEDED_TEMPLATE_NAME;
        console.log(`[skip] RTL_TEMPLATE_NAME=${missingTemplate} is not in the template dropdown; `
          + `testing the seeded ${SEEDED_TEMPLATE_NAME} instead.`);
      }
      const offered = (await page.locator(`#template option[value="${templateName}"]`).count()) === 1;
      step(`template dropdown offers ${templateName}`, offered, '');
      if (offered) {
        const templateResponse = page.waitForResponse(r => new URL(r.url()).searchParams.get('imagefile') === templateName, {timeout: 30000});
        await page.locator('#template').selectOption(templateName);
        cancellation?.throwIfCancelled();
        const tr = await templateResponse;
        cancellation?.throwIfCancelled();
        const csp = tr.headers()['content-security-policy'] || '';
        step(`${templateName} is served with a script-free, same-origin policy`,
          tr.status() === 200 && csp.includes("script-src 'none'") && !/sandbox/.test(csp), `${tr.status()} csp="${csp}"`);
        const ready = await page.waitForFunction(name => {
          const frame = document.getElementById('edit');
          return !measureInitialTemplateLoading && measureTemplateLookupsPending === 0
            && frame?.contentDocument?.readyState === 'complete'
            && new URL(frame.contentDocument.URL).searchParams.get('imagefile') === name
            && !frame.contentDocument.body.textContent.includes('##');
        }, templateName, {timeout: 30000}).then(() => true, () => false);
        cancellation?.throwIfCancelled();
        const expanded = await page.evaluate(name => {
          try {
            const d = document.getElementById('edit').contentDocument;
            const normalize = text => text.replace(/\s+/g, ' ').trim();
            const fields = ['clinic_letter.rtl', 'patient_letter.rtl', 'consultation_letter.rtl'].includes(name)
              ? ['letterhead', '_ClosingSalutation'] : [];
            if (name === 'consultation_letter.rtl') fields.push('ageGender');
            const filled = d.body.innerHTML.length > 0 && fields.every(key => {
              if (!cache.contains(key) || !cache.get(key)) return false;
              const field = document.createElement('template');
              field.innerHTML = cache.get(key);
              return normalize(d.body.textContent).includes(normalize(field.content.textContent));
            });
            return {ok: true, designMode: d.designMode, filled};
          } catch (error) { return {ok: false, error: String(error)}; }
        }, templateName);
        cancellation?.throwIfCancelled();
        step(`${templateName} stays editable with its composed fields filled`, ready && expanded.ok && expanded.designMode === 'on' && expanded.filled, JSON.stringify({...expanded, ready}));
        step(`${templateName} shows no false autofill warning`, await page.locator('#carlos-apcache-lookup-failure').count() === 0, '');
        const composites = ['letterhead', '_ClosingSalutation', '_age', 'gender', 'ageGender'];
        // A configured default may already have warmed every field in this template.
        step(`${templateName} requests no composite names from the server`, !lookupKeys.some(key => composites.includes(key)), lookupKeys.join(', '));
        // Wait for the letter's images. Polling from the parent page does not
        // affect when these files finish loading.
        const imagesSettled = await editorFrame(page).waitForFunction(
          () => Array.from(document.images).every(image => image.complete),
          null, {timeout: 30000}).then(() => true, () => false);
        cancellation?.throwIfCancelled();
        if (!imagesSettled) step(`${templateName} image requests finish before close`, false, 'timed out after 30 seconds');
      }
      await page.close();
      cancellation?.throwIfCancelled();
    }
    step('template lookup requests were observed during initial load or selection', templateLookupRequests > 0, String(templateLookupRequests));

    // ---------- 7. No JS failures anywhere ----------
    assertNoPageErrors(recorder);
    const severe = recorder.consoleIssues.filter((i) => !isKnownConsoleIssue(i));
    step('no severe console errors on any RTL page', severe.length === 0,
      severe.map((i) => `[${i.label}] ${i.text.slice(0, 120)} @ ${(i.location && i.location.url) || ''}`).join(' | '));
    step('no unexpected dialogs', recorder.dialogs.length === 0, JSON.stringify(recorder.dialogs));
  } catch (error) {
    console.error('RTL print/PDF check failed:', error && error.stack || error);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    results.push({ name: 'harness', ok: false });
  } finally {
    await browser.close();
    try {
      if (ownedPatient !== null) removeOwnedPatient(sql, ownedPatient, ownedMarker, ownedRows);
    } catch (error) {
      step('the saved letters and the owned patient were removed', false, error.message);
    } finally {
      sql.dispose();
    }
  }
  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  if (!failed.length && missingTemplate) {
    // Exit 2 is the suite's SKIP (#3313): every step that could run passed, but the one the
    // operator asked for had no fixture to run against, so this is not a clean PASS either.
    console.log(`SKIP eform-rtl-print-pdf -- RTL_TEMPLATE_NAME=${missingTemplate} is not installed `
      + `(deb-install-validation.md fixture c); every other step passed, the template step against ${SEEDED_TEMPLATE_NAME}`);
    {process.exitCode=2;return;}
  }
  {process.exitCode=failed.length ? 1 : 0;return;}
});
