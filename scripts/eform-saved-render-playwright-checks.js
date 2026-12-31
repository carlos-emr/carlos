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
 * Browser regression checks for the saved eForm render path.
 *
 * The script logs into a running local CARLOS app, uploads a tiny background
 * image and a temporary eForm fixture, saves a real eForm instance to produce
 * an fdid, then verifies that reopened saved forms still render both the
 * background image and persisted field data.
 *
 * Defaults are for the local devcontainer:
 *   node scripts/eform-saved-render-playwright-checks.js
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc
 *   TEST_PASSWORD=carlos2026
 *   TEST_PIN=2026
 *   MYSQL_HOST/USER/PASSWORD/DATABASE (the owned patient and its cleanup)
 *   SAVED_RENDER_SCREENSHOT_DIR=/tmp
 *   EFORM_FAX_PREVIEW_CHECK=true to test owned-preview cancellation (seeds a sender on a disposable host)
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 *
 * FIXTURE. The eForm is saved for a FAKE patient this check creates (lib/owned-patient.js: last name = a FAKE-PW run marker). It
 * used to save it for DEMO patient 1 and never removed the imported template, so every run left an active template, an instance
 * and eight values behind. The instance, its values and the patient are now deleted by the patient's key, and the template by its
 * unique name, and each is asserted gone.
 */


// EFORM_IMAGE_DIR identifies the disposable server's mounted eForm image store for owned asset verification/cleanup.
const legacyHarness=require('./lib/legacy-check');
const { authenticatedProbe } = require('./lib/authenticated-probe');
const { validateBaseUrl } = require('./lib/playwright-harness');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { buildArtifactPath } = require('./eform-local-playwright-utils');
const h = require('./lib/playwright-harness');
const { createOwnedPatient, eformRows, newOwnedMarker, removeOwnedPatient } = require('./lib/owned-patient');
const {ownedUploadedImage}=require('./lib/owned-uploaded-image');
const { checkPreviewCapacity } = require('./eform-preview-capacity-playwright');
const { stageRxFaxAccount, cleanupRxFaxAccount } = require('./rx-fax-account-fixture');

const baseUrl = validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos');
const chromePath = process.env.CHROME_PATH || '';
const testUser = process.env.TEST_USER || 'carlosdoc';
const testPassword = process.env.TEST_PASSWORD || 'carlos2026';
const testPin = process.env.TEST_PIN || '2026';
// The owned patient the eForm is saved for, created in main (never a demo patient).
let demographicNo = null;
const screenshotDir = process.env.SAVED_RENDER_SCREENSHOT_DIR || '/tmp';

const ownedMarker = newOwnedMarker();
const bgImageName = ownedMarker+'-saved-render-bg.png';
const transparentPngBase64 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl5n2QAAAAASUVORK5CYII=';

const badResponses = [];
const consoleIssues = [];
const displayImageResponses = [];

function assert(condition, message) {
  if (!condition) {
    throw new Error(message);
  }
}

function appUrl(appPath) {
  if (!appPath.startsWith('/') || appPath.startsWith('//')) {
    throw new Error(`Application path must be root-relative, got ${appPath}`);
  }
  const relative = new URL(appPath, 'http://localhost');
  const url = new URL(baseUrl.href);
  url.pathname = `${baseUrl.pathname}${relative.pathname}`.replace(/\/{2,}/g, '/');
  url.search = relative.search;
  return url.toString();
}

function createFixtureFiles() {
  const tempDir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-saved-render-'));
  const imagePath = path.join(tempDir, bgImageName);
  fs.writeFileSync(imagePath, Buffer.from(transparentPngBase64, 'base64'));

  const htmlPath = path.join(tempDir, 'playwright-saved-render.html');
  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<title>Playwright Saved Render</title>
<style type="text/css" media="print">
.DoNotPrint { display: none; }
.noborder {
  border: 0;
  background: transparent;
  overflow: hidden;
}
</style>
<script language="javascript">
var needToConfirm = false;
document.onkeyup = function setDirtyFlag() {
  needToConfirm = true;
};
function releaseDirtyFlag() {
  needToConfirm = false;
}
</script>
</head>
<body>
<form method="post" action="" name="FormName" id="FormName">
<div id="page1" style="page-break-after:always;position:relative;">
<img id="BGImage1" src="\${oscar_image_path}${bgImageName}" style="position:relative;left:0;top:0;width:750px;height:140px;">
<input name="patient_nameL" id="patient_nameL" type="text" value="TemplateSeed" class="noborder" style="position:absolute;left:40px;top:32px;width:220px;height:22px;" oscarDB="patient_nameL">
<input name="subject" id="subject" type="text" value="Saved Render Subject" class="noborder" style="position:absolute;left:40px;top:72px;width:220px;height:22px;">
<div id="choices" style="position:relative;margin-top:80px;">
<input type="checkbox" name="clearedBox" id="clearedBox" checked>
<input type="checkbox" name="offByScript" id="offByScript" checked>
<input type="checkbox" name="standing" id="standing1"><input type="checkbox" name="standing" id="standing2">
<input type="checkbox" name="standing" id="standing3"><input type="checkbox" name="standing" id="standing4">
<input type="number" step="any" name="weight" id="weight" value="1">
<select name="areas" id="areas" multiple><option value="n" selected>North</option><option value="s" selected>South</option></select>
<script>document.getElementById('offByScript').disabled = true;</script>
</div>
</div>
<div class="DoNotPrint" id="BottomButtons" style="position:absolute;top:180px;left:0;">
  <input value="Submit" name="SubmitButton" id="SubmitButton" type="submit" onclick="releaseDirtyFlag();">
</div>
</form>
</body>
</html>`;
  fs.writeFileSync(htmlPath, html, 'utf8'); // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- fixed local test fixture written under a temp directory for Playwright only

  return { tempDir, imagePath, htmlPath };
}

function isExpectedMissingAsset(status, responseUrl) {
  return status === 404 && (/\/favicon\.ico$/.test(responseUrl) || /\/imageRenderingServlet\?/.test(responseUrl));
}

function isIgnorableConsoleMessage(message) {
  const text = message.text();
  return /Content Security Policy.*report-only/i.test(text)
    || /Master token \[CSRF-TOKEN\]/.test(text)
    || /Hidden token fields .* were updated with new token value/.test(text)
    || /window\.print/i.test(text);
}

function isSevereConsoleMessage(message) {
  if (isIgnorableConsoleMessage(message)) {
    return false;
  }
  const text = message.text();
  if (message.type() === 'error') {
    return true;
  }
  return /(ReferenceError|TypeError|SyntaxError|\$ is not defined|jQuery is not defined|Cannot read|Cannot set)/i.test(text);
}

function wirePage(page, label) {
  page.on('dialog', async (dialog) => {
    consoleIssues.push({ label, type: 'dialog', text: dialog.message() });
    await dialog.dismiss().catch(() => {});
  });
  page.on('response', (response) => {
    const responseUrl = response.url();
    const status = response.status();
    const contentType = response.headers()['content-type'] || '';
    if (/\/eform\/displayImage(?:\.do)?\?imagefile=/.test(responseUrl)) {
      displayImageResponses.push({ label, status, url: responseUrl, contentType });
    }
    if (status >= 400 && !isExpectedMissingAsset(status, responseUrl)) {
      badResponses.push({ label, status, method: response.request().method(), url: responseUrl, contentType });
    }
  });
  page.on('console', (message) => {
    if (isSevereConsoleMessage(message)) {
      consoleIssues.push({ label, type: message.type(), text: message.text(), location: message.location() });
    }
  });
  page.on('pageerror', (error) => {
    consoleIssues.push({ label, type: 'pageerror', text: error.stack || error.message });
  });
}

async function gotoApp(page, appPath, waitUntil = 'domcontentloaded') {
  return page.goto(appUrl(appPath), { waitUntil, timeout: 30000 }); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- appUrl rejects non-root-relative paths and validateBaseUrl restricts hosts to local/private by default
}

async function login(context) {
  const page = await context.newPage();
  wirePage(page, 'login');
  await gotoApp(page, '/');
  await page.waitForLoadState('load', { timeout: 30000 });
  await page.locator('#username').fill(testUser);
  await page.locator('#password').fill(testPassword);
  const pinInput = page.locator('#pin');
  const hasPin = await pinInput.count() > 0;
  if (hasPin) {
    await pinInput.fill(testPin);
    assert(await pinInput.inputValue() === testPin, 'login PIN field changed before submit');
  }
  assert(await page.locator('#username').inputValue() === testUser, 'login username field changed before submit');
  assert(await page.locator('#password').inputValue() === testPassword, 'login password field changed before submit');
  await Promise.all([
    page.waitForURL(/providercontrol|appointment/i, { timeout: 30000 }),
    page.locator('input[type="submit"], button[type="submit"]').first().click(),
  ]);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return page;
}

async function ensureImageUploaded(context, imagePath, imageName) {
  const page = await context.newPage();
  wirePage(page, `image:${imageName}`);
  try {
    await gotoApp(page, '/eform/efmimagemanager');
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    const imageLink = page.locator('#tblImage a.viewImage', { hasText: imageName }).first();
    if (await imageLink.count()) {
      return;
    }

    const frame = page.frameLocator('#uploadFrame');
    await frame.locator('#image').setInputFiles(imagePath);
    await frame.locator('input.upload[type="submit"]').click();
    await page.waitForURL(/administration\?show=ImageUpload/, { timeout: 10000 }).catch(() => {});
    await gotoApp(page, '/eform/efmimagemanager');
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    await page.locator('#tblImage a.viewImage', { hasText: imageName }).first().waitFor({ state: 'visible', timeout: 15000 });
  } finally {
    await page.close();
  }
}

async function uploadEform(context, formName, formSubject, htmlPath) {
  const page = await context.newPage();
  wirePage(page, 'eform-upload');
  try {
    await gotoApp(page, '/eform/efmformmanager');
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});

    const frame = page.frameLocator('#uploadFrame');
    await frame.locator('input[name="formName"]').fill(formName);
    await frame.locator('input[name="formSubject"]').fill(formSubject);
    await frame.locator('#formHtml').setInputFiles(htmlPath);
    await frame.locator('input.upload[type="submit"]').click();

    await page.waitForURL(/administration\?show=Forms/, { timeout: 10000 }).catch(() => {});
    await gotoApp(page, '/eform/efmformmanager');
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});

    const row = page.locator('#eformTbl tbody tr', { hasText: formName }).first();
    await row.waitFor({ state: 'visible', timeout: 15000 });

    const previewHref = await row.locator('a[onclick*="efmshowform_data?fid="]').first().getAttribute('onclick');
    const match = previewHref && previewHref.match(/fid=([^&'"]+)/);
    assert(match && match[1], `Could not extract fid from manager preview link for ${formName}`);
    return { page, row, fid: decodeURIComponent(match[1]) };
  } catch (error) {
    await page.close().catch(() => {});
    throw error;
  }
}

async function openAddEform(context, fid) {
  const page = await context.newPage();
  await page.addInitScript(() => {
    window.close = () => {
      window.__playwrightCloseIntercepted = true;
    };
  });
  wirePage(page, 'add-eform');
  await gotoApp(page, `/eform/efmformadd_data?fid=${encodeURIComponent(fid)}&demographic_no=${encodeURIComponent(demographicNo)}`);
  await page.waitForLoadState('domcontentloaded', { timeout: 30000 });
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return page;
}

async function openSavedEformDirect(context, fdid) {
  const page = await context.newPage();
  wirePage(page, 'saved-direct');
  await gotoApp(page, `/eform/efmshowform_data?fdid=${encodeURIComponent(fdid)}`);
  await page.waitForLoadState('domcontentloaded', { timeout: 30000 });
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return page;
}

async function openSavedEformFromPatientList(context, formName) {
  const page = await context.newPage();
  wirePage(page, 'patient-list');
  await gotoApp(page, `/eform/efmpatientformlist?demographic_no=${encodeURIComponent(demographicNo)}`);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});

  const row = page.locator('#efmTable tbody tr', { hasText: formName }).first();
  await row.waitFor({ state: 'visible', timeout: 15000 });
  const popupPromise = context.waitForEvent('page');
  await row.locator('a').first().click();
  const popup = await popupPromise;
  wirePage(popup, 'patient-list-popup');
  await popup.waitForLoadState('domcontentloaded', { timeout: 30000 });
  await popup.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await page.close();
  return popup;
}

async function assertNotErrorPage(page, label) {
  const text = await page.locator('body').innerText({ timeout: 10000 }).catch(() => '');
  assert(!/CARLOS has encountered an unexpected error|HTTP Status 500|Exception Report/i.test(text), `${label} rendered an error page`);
  assert(text.trim().length > 0, `${label} rendered a blank page`);
}

async function assertImageLoaded(page, selector, label) {
  const loaded = await page.locator(selector).evaluate((img) => ({
    complete: img.complete,
    width: img.naturalWidth,
    height: img.naturalHeight,
    src: img.currentSrc || img.src,
  }));
  assert(loaded.complete, `${label} did not finish loading`);
  assert(loaded.width > 0 && loaded.height > 0, `${label} failed to decode: ${loaded.src}`);
}

function assertDisplayImageFetchesSucceeded(imageName) {
  const matches = displayImageResponses.filter((response) => response.url.includes(`imagefile=${encodeURIComponent(imageName)}`) || response.url.includes(`imagefile=${imageName}`));
  assert(matches.length > 0, `No displayImage response captured for ${imageName}`);
  assert(matches.some((response) => response.status === 200), `displayImage never returned 200 for ${imageName}: ${JSON.stringify(matches, null, 2)}`);
}

async function screenshot(page, name) {
  await page.screenshot({ path: buildArtifactPath(screenshotDir, name), fullPage: true }); // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal -- buildArtifactPath constrains output to a validated local artifact directory with a sanitized basename
}

async function saveEformAndCaptureFdid(page, savedValue) {
  await assertNotErrorPage(page, 'add eForm page');
  await page.locator('#patient_nameL').fill(savedValue);
  await page.locator('#remote_eform_subject').fill('Playwright Saved Render Subject');
  await page.locator('#clearedBox').uncheck();
  await page.locator('#standing3').check();
  await page.locator('#standing4').check();
  await page.locator('#weight').fill('72.5');
  await page.locator('#areas').selectOption([]);

  await Promise.all([
    page.waitForLoadState('domcontentloaded').catch(() => {}),
    page.locator('#remoteSubmitButton').click(),
  ]);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await page.locator('#fdid').waitFor({ state: 'attached', timeout: 15000 });

  const state = await page.evaluate(() => ({
    fdid: document.getElementById('fdid') ? document.getElementById('fdid').value : '',
    patientValue: document.getElementById('patient_nameL') ? document.getElementById('patient_nameL').value : '',
    autoclose: document.getElementById('isSuccess_Autoclose') ? document.getElementById('isSuccess_Autoclose').value : '',
    closeIntercepted: Boolean(window.__playwrightCloseIntercepted),
    // The browser sends nothing while a field holds a value it refuses, and says so only at that field.
    refusedFields: Array.from(document.querySelectorAll('#FormName :invalid'), field => `${field.id}: ${field.validationMessage}`),
  }));

  assert(/^\d+$/.test(state.fdid), `Expected numeric fdid after save, got ${JSON.stringify(state)}`);
  assert(state.patientValue === savedValue, `Saved page did not preserve patient value after submit: ${JSON.stringify(state)}`);
  assert(state.autoclose === 'true', `Expected auto-close success flag after save, got ${JSON.stringify(state)}`);
  return state.fdid;
}

async function assertSavedFormState(page, expectedValue, expectedFdid, screenshotName) {
  await assertNotErrorPage(page, screenshotName);
  await page.locator('#patient_nameL').waitFor({ state: 'visible', timeout: 15000 });
  await assertImageLoaded(page, '#BGImage1', `${screenshotName} background image`);
  const state = await page.evaluate(() => ({
    fdid: document.getElementById('fdid') ? document.getElementById('fdid').value : '',
    patientValue: document.getElementById('patient_nameL') ? document.getElementById('patient_nameL').value : '',
    bgSrc: document.getElementById('BGImage1') ? document.getElementById('BGImage1').src : '',
  }));
  assert(state.fdid === expectedFdid, `${screenshotName} did not render the expected fdid: ${JSON.stringify(state)}`);
  assert(state.patientValue === expectedValue, `${screenshotName} did not render persisted patient value: ${JSON.stringify(state)}`);
  // What a browser posts nothing for: a cleared box and an emptied list. The box the form's own script
  // switched off keeps the template's tick, and boxes that share a name are told apart.
  const choices = await page.evaluate(() => ({
    ticked: Array.from(document.querySelectorAll('#choices input:checked'), box => box.id),
    chosen: Array.from(document.getElementById('areas').selectedOptions, option => option.value),
    weight: document.getElementById('weight').value,
  }));
  assert(JSON.stringify(choices) === JSON.stringify({ ticked: ['offByScript', 'standing3', 'standing4'], chosen: [], weight: '72.5' }),
    `${screenshotName} did not render the boxes, list and number as they were left: ${JSON.stringify(choices)}`);
  await screenshot(page, screenshotName);
}

async function checkOwnedFaxPreview(browser, context, fdid) {
  const page = await context.newPage();
  const pageErrors = [];
  page.on('pageerror', () => pageErrors.push('browser-script-error'));
  let otherContext;
  let faxFilePath;
  let previewTransactionId;
  let csrfToken;
  let cancelled = false;
  let handoffHtml;
  const prepareAddress = appUrl('/fax/PrepareFax');
  const cancelAddress = appUrl('/fax/CancelFax');
  const previewAddress = appUrl('/fax/PreviewFax');
  const countAddress = appUrl('/fax/FaxPageCount');
  const form = overrides => ({ 'CSRF-TOKEN': csrfToken, transactionType: 'EFORM',
    transactionId: String(previewTransactionId), demographicNo: String(demographicNo), faxFilePath, ...overrides });
  const readCsrfToken = async tokenPage => {
    await tokenPage.waitForFunction(() => Boolean(document.querySelector('input[name="CSRF-TOKEN"]')?.value));
    return tokenPage.locator('input[name="CSRF-TOKEN"]').first().inputValue();
  };
  try {
    const parameters = new URLSearchParams({ transactionType: 'EFORM',
      transactionId: String(fdid), demographicNo: String(demographicNo) });
    await gotoApp(page, `/eform/efmshowform_data?fdid=${encodeURIComponent(fdid)}&parentAjaxId=eforms`);
    csrfToken = await readCsrfToken(page);
    for (const method of ['GET', 'HEAD']) {
      const rejected = await authenticatedProbe({context, config: {baseUrl}}, `${prepareAddress}?${parameters}`, { method });
      assert(rejected.status() === 405 && rejected.headers().allow === 'POST',
        'fax preparation must reject GET/HEAD before staging');
      await rejected.dispose();
    }
    // Capture the actual response before its auto-submit navigates away. Chromium may
    // discard the handoff document's body by the time the preview has finished loading.
    await page.route(url => url.pathname === new URL(appUrl('/eform/addEForm')).pathname, async route => {
      const response = await route.fetch({ maxRedirects: 0 });
      const body = await response.body();
      handoffHtml = body.toString('utf8');
      await route.fulfill({ response, body });
    });
    const handoffPromise = page.waitForResponse(response => response.status() === 200
      && new URL(response.url()).pathname.endsWith('/eform/addEForm')
      && response.request().method() === 'POST', { timeout: 180000 });
    const preparedPromise = page.waitForResponse(response => response.url().startsWith(prepareAddress)
      && response.request().method() === 'POST', { timeout: 180000 });
    const [, prepared] = await Promise.all([
      handoffPromise, preparedPromise, page.locator('#remoteFaxButton').click(),
    ]);
    assert(handoffHtml && handoffHtml.includes('id="eform-fax-preparation"'),
      'protected eForm save must return the narrow fax handoff');
    const preparationBody = new URLSearchParams(prepared.request().postData() || '');
    assert([...preparationBody.keys()].every(key => key === 'CSRF-TOKEN')
      && Boolean(preparationBody.get('CSRF-TOKEN')),
    'fax preparation must carry its CSRF token without replaying saved form fields or signature data');
    assert(prepared && prepared.status() === 200, 'eForm fax preview preparation must succeed');
    await page.locator('#btnCancel').waitFor({ state: 'visible' });
    // The toolbar saves a new revision before staging: cancellation/replay/cleanup
    // must target that revision, not the fdid originally opened by this check.
    previewTransactionId = await page.locator('input[name="transactionId"]').inputValue();
    assert(/^\d+$/.test(previewTransactionId)
      && previewTransactionId === new URL(prepared.url()).searchParams.get('transactionId'),
    'fax ownership probes must use the exact newly prepared eForm revision');
    faxFilePath = await page.locator('input[name="faxFilePath"]').inputValue();
    assert(faxFilePath.length > 0, 'preview must contain its server-issued path');
    csrfToken = await readCsrfToken(page);
    const preview = async () => {
      const response = await authenticatedProbe({context, config: {baseUrl}}, previewAddress, { params: { faxFilePath } });
      assert(response.status() === 200, 'owned preview must remain available');
      assert((await response.body()).subarray(0, 5).toString() === '%PDF-', 'owned preview must remain a PDF');
      await response.dispose();
    };
    await preview();
    const wrongPatient = await context.request.post(cancelAddress, { form: form({ demographicNo: String(Number(demographicNo) + 1) }), maxRedirects: 0 });
    assert(wrongPatient.status() === 403, 'mismatched patient must not cancel a preview');
    await wrongPatient.dispose();
    await preview();

    otherContext = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors() });
    const otherLogin = await login(otherContext);
    // Use this session's own valid token, so a CSRF refusal cannot satisfy the ownership assertion.
    await gotoApp(otherLogin, `/encounter/oscarConsultationRequest/ViewConsultationFormRequest?de=${encodeURIComponent(demographicNo)}`);
    const otherToken = await readCsrfToken(otherLogin);
    await otherLogin.close();
    const otherSession = await otherContext.request.post(cancelAddress, { form: form({ 'CSRF-TOKEN': otherToken }), maxRedirects: 0 });
    assert(otherSession.status() === 403, 'a second authenticated session must not cancel another session preview');
    await otherSession.dispose();
    for (const address of [previewAddress, countAddress]) {
      const deniedRead = await authenticatedProbe({context: otherContext, config: {baseUrl}}, address, { params: { faxFilePath } });
      assert(deniedRead.status() === 403, 'another session must not read a claimed PDF or its page count');
      await deniedRead.dispose();
    }
    const ownedCount = await authenticatedProbe({context, config: {baseUrl}}, countAddress, { params: { faxFilePath } });
    assert(ownedCount.status() === 200 && (await ownedCount.json()).pageCount > 0,
      'the owning session must be able to read its page count without consuming the claim');
    await ownedCount.dispose();
    await preview();

    await Promise.all([
      page.waitForURL(/\/eform\/efmshowform_data/, { timeout: 30000 }),
      page.locator('#btnCancel').click(),
    ]);
    cancelled = true;
    const replay = await context.request.post(cancelAddress, { form: form({}), maxRedirects: 0 });
    assert(replay.status() === 403, 'successful cancellation must consume the owned claim');
    await replay.dispose();
    const cancelledRead = await authenticatedProbe({context, config: {baseUrl}}, previewAddress, { params: { faxFilePath } });
    assert(cancelledRead.status() === 403, 'a cancelled claim must not authorize a preview read');
    await cancelledRead.dispose();
    assert(pageErrors.length === 0, 'fax preview cancellation must not produce browser script errors');
    console.log('PASS eForm fax uses a protected POST handoff, limits PDF/count reads to its session, and cancels only its owned preview');
  } finally {
    // Only the exact preview created by this check is eligible for cleanup; never queue a fax.
    try {
      if (faxFilePath && !cancelled) {
        const cleanup = await context.request.post(cancelAddress, { form: form({}), maxRedirects: 0 });
        const status = cleanup.status();
        await cleanup.dispose();
        assert([302, 303].includes(status), 'owned test preview cleanup must succeed');
      }
    } finally {
      if (otherContext) await otherContext.close();
      await page.close();
    }
  }
}

legacyHarness.runLegacyCheck('eform-saved-render',async context=>{
  await (async({cancellation})=>{
  const fixture = createFixtureFiles();
  const timestamp = Date.now();
  const formName = `${ownedMarker} Saved Render ${timestamp}`;
  const formSubject = `Saved Render ${timestamp}`;
  const savedValue = `Playwright Saved ${timestamp}`;
  let importedFid = null;
  let managerPage = null;
  const sql = h.createSqlRunner(h.readConfig().mysql);
  let uploadedImage=null;
  let faxSender;
  // Taken before anything is saved, so only the run's own attachment rows are ever deleted.
  const ownedRows = eformRows(sql);

  const launchOptions = {
    headless: true,
    args: ['--no-sandbox', '--disable-dev-shm-usage'],
  };
  if (chromePath) {
    launchOptions.executablePath = chromePath;
  }

  let browser = null;
  try {
    h.assert(process.env.EFORM_IMAGE_DIR&&path.isAbsolute(process.env.EFORM_IMAGE_DIR),'EFORM_IMAGE_DIR must identify the disposable image store');
    uploadedImage=ownedUploadedImage(process.env.EFORM_IMAGE_DIR,bgImageName,fs.readFileSync(fixture.imagePath));
    const provider = sql.value(`SELECT provider_no FROM security WHERE user_name=${h.sqlString(testUser)}`);
    assert(provider, 'The configured test login has no provider');
    demographicNo = createOwnedPatient(sql, { marker: ownedMarker, provider });
    browser = await chromium.launch({...(launchOptions),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
    cancellation?.throwIfCancelled();
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1280, height: 1400 } });
    cancellation?.throwIfCancelled();
    const landingPage = await login(context);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    await ensureImageUploaded(context, fixture.imagePath, bgImageName);
    uploadedImage.verify();
    cancellation?.throwIfCancelled();
    const uploadResult = await uploadEform(context, formName, formSubject, fixture.htmlPath);
    cancellation?.throwIfCancelled();
    managerPage = uploadResult.page;
    importedFid = uploadResult.fid;

    const addPage = await openAddEform(context, importedFid);
    cancellation?.throwIfCancelled();
    const fdid = await saveEformAndCaptureFdid(addPage, savedValue);
    cancellation?.throwIfCancelled();
    await screenshot(addPage, 'saved-render-after-save');
    cancellation?.throwIfCancelled();
    await addPage.close();
    cancellation?.throwIfCancelled();

    const directPage = await openSavedEformDirect(context, fdid);
    cancellation?.throwIfCancelled();
    await assertSavedFormState(directPage, savedValue, fdid, 'saved-render-direct-route');
    cancellation?.throwIfCancelled();
    await directPage.close();
    cancellation?.throwIfCancelled();

    await checkPreviewCapacity(context, { appUrl, fdid, demographicNo });
    cancellation?.throwIfCancelled();

    const patientListPopup = await openSavedEformFromPatientList(context, formName);
    cancellation?.throwIfCancelled();
    assert(patientListPopup.url().includes(`fdid=${fdid}`), `Patient list popup did not open the expected saved-form route: ${patientListPopup.url()}`);
    await assertSavedFormState(patientListPopup, savedValue, fdid, 'saved-render-patient-list');
    cancellation?.throwIfCancelled();
    await patientListPopup.close();
    cancellation?.throwIfCancelled();

    if (process.env.EFORM_FAX_PREVIEW_CHECK === 'true') {
      if (process.env.CARLOS_DISPOSABLE_HOST === 'true') {
        faxSender = stageRxFaxAccount(sql, '2025550178');
      }
      await checkOwnedFaxPreview(browser, context, fdid);
      cancellation?.throwIfCancelled();
    } else {
      console.log('SKIP owned fax preview cancellation (set EFORM_FAX_PREVIEW_CHECK=true with an active fax account)');
    }

    assertDisplayImageFetchesSucceeded(bgImageName);
    assert(badResponses.length === 0, `unexpected HTTP errors: ${JSON.stringify(badResponses, null, 2)}`);
    // The origin-root /favicon.ico 404 is Tomcat's ROOT context, not this application: eForm pages
    // are raw stored HTML with no <link rel="icon">, so Chromium always asks for it. Whitelisted for
    // HTTP responses in isExpectedMissingAsset(); mirror that here so it cannot fail a run in which
    // every substantive assertion passed.
    const renderConsoleIssues = consoleIssues.filter((issue) => ['add-eform', 'saved-direct', 'patient-list-popup'].includes(issue.label)
      && !/\/favicon\.ico$/.test(issue.location && issue.location.url ? issue.location.url : ''));
    assert(renderConsoleIssues.length === 0, `unexpected render-surface browser console failures: ${JSON.stringify(renderConsoleIssues, null, 2)}`);

    console.log('PASS saved eForm render path preserves background assets and persisted field values');
    console.log(`Imported fid=${importedFid}, saved fdid=${fdid}`);
    console.log(`Screenshots written under ${screenshotDir}`);
  } finally {
    if (managerPage && !managerPage.isClosed()) {
      await managerPage.close().catch(() => {});
    }
    // Every step runs whatever the one before it did, and a failure is reported, not thrown: a throw out of this
    // `finally` would replace the failure of the check itself.
    const cleanupErrors = [];let browserClosed=!browser;
    try {
      if (browser) await browser.close();browserClosed=true;
    } catch (error) {
      cleanupErrors.push(error);
    }
    try {
      assert(browserClosed,'Browser shutdown is unconfirmed; retain saved-render fixtures');
      try {
        cleanupRxFaxAccount(sql, faxSender);
      } catch (error) {
        cleanupErrors.push(error);
      }
      if(uploadedImage)uploadedImage.cleanup({browserClosed});
      // The imported template by its unique name, then the instance, its values and the patient by the patient's key.
      try {
        sql.execute(`DELETE FROM eform WHERE form_name=${h.sqlString(formName)}`);
        if (sql.value(`SELECT COUNT(*) FROM eform WHERE form_name=${h.sqlString(formName)}`) !== '0') {
          throw new Error('The imported eForm template was not removed');
        }
      } catch (error) {
        cleanupErrors.push(error);
      }
      try {
        if (demographicNo !== null) removeOwnedPatient(sql, demographicNo, ownedMarker, ownedRows);
      } catch (error) {
        cleanupErrors.push(error);
      }
    } finally {
      fs.rmSync(fixture.tempDir,{recursive:true,force:true});
      sql.dispose();
    }
    if (cleanupErrors.length) {
      console.error(`cleanup problems: ${cleanupErrors.map((error) => String(error.message).split('\n')[0]).join('; ')}`);
      process.exitCode = 1;
    }
  }
})(context).catch((error) => {
  console.error('FAIL saved eForm render Playwright check');
  console.error(error.stack || error.message);
  if (badResponses.length) {
    console.error(`HTTP errors: ${JSON.stringify(badResponses, null, 2)}`);
  }
  if (consoleIssues.length) {
    console.error(`Console issues: ${JSON.stringify(consoleIssues, null, 2)}`);
  }
  if (displayImageResponses.length) {
    console.error(`displayImage responses: ${JSON.stringify(displayImageResponses, null, 2)}`);
  }
  {process.exitCode=1;return;}
});
});
