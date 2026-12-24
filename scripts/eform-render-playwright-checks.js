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
 * App-backed browser regression checks for the eForm PDF/render pipeline.
 *
 * This script logs into a running CARLOS app, uploads a tiny background image,
 * imports a temporary eForm whose HTML intentionally contains malformed comment
 * syntax plus a ${oscar_image_path} background image reference, opens the eForm
 * from the admin library, and verifies that:
 *   1. the eForm still renders in the popup without an error page
 *   2. the background image resolves through displayImage
 *   3. the downloaded PDF retains both authored pages and right-edge content
 *   4. pagination preserves percentage-positioned field coordinates
 *   5. the admin preview (no-patient sentinel "-1") and the patient render both embed the legacy
 *      measurement-history payload, i.e. the _measurement read check passed on both surfaces
 *
 * Requires pdftotext from poppler-utils to inspect the actual PDF content and positions.
 *
 * FIXTURE. The eForm is opened for, and downloads as, a FAKE patient this check creates (lib/owned-patient.js: last name = a
 * FAKE-PW run marker) and removes. It used to open demo patient 1: the download stores an eForm instance for the patient the
 * form was opened for, and the admin library's Delete only marks the TEMPLATE removed (status 0), so every run left an
 * eform_data row with its eform_values for demo patient 1 and a soft-deleted eform row. Cleanup now deletes, by the patient's key
 * and by the run's unique form name, the instances and their values, the template row and the patient, and asserts each gone.
 * The database is reached with MYSQL_*.
 *
 * Defaults are for the local devcontainer:
 *   node scripts/eform-render-playwright-checks.js
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc
 *   TEST_PASSWORD=carlos2026
 *   TEST_PIN=2026
 *   EFORM_SCREENSHOT_DIR=/tmp
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */


// EFORM_IMAGE_DIR identifies the disposable server's mounted eForm image store for owned asset verification/cleanup.
const legacyHarness=require('./lib/legacy-check');
const { validateBaseUrl } = require('./lib/playwright-harness');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFileSync } = require('node:child_process');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { buildArtifactPath } = require('./eform-local-playwright-utils');
const h = require('./lib/playwright-harness');
const {ownedUploadedImage}=require('./lib/owned-uploaded-image');
const { createOwnedPatient, newOwnedMarker, removeOwnedPatient } = require('./lib/owned-patient');

const baseUrl = validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos');
const chromePath = process.env.CHROME_PATH || '';
const testUser = process.env.TEST_USER || 'carlosdoc';
const testPassword = process.env.TEST_PASSWORD || 'carlos2026';
const testPin = process.env.TEST_PIN || '2026';
const screenshotDir = process.env.EFORM_SCREENSHOT_DIR || '/tmp';

const ownedMarker=newOwnedMarker();
const bgImageName=ownedMarker+'-render-bg.png';
const transparentPngBase64 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl5n2QAAAAASUVORK5CYII=';

const badResponses = [];
const consoleIssues = [];
const displayImageResponses = [];
const strictRecorder = h.createRecorder();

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
  const tempDir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-eform-render-'));
  const imagePath = path.join(tempDir, bgImageName);
  fs.writeFileSync(imagePath, Buffer.from(transparentPngBase64, 'base64'));

  const htmlPath = path.join(tempDir, 'playwright-render-pipeline.html');
  const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<title>Playwright Render Pipeline</title>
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
window.onbeforeunload = function confirmExit() {
  if (needToConfirm) {
    return "Unsaved changes";
  }
};
function formPrint() {
  window.print();
}
// Growth-chart forms fetch oscarMeasurements/SetupDisplayHistory; naming the route makes the
// renderer embed the measurement payload, which the checks below look for.
</script>
</head>
<body onload="">
<form method="post" action="" name="FormName" id="FormName">
<!-- malformed -- comment-->
<div id="page1" style="page-break-after:always;position:relative;width:650px;">
<img id="BGImage1" src="\${oscar_image_path}${bgImageName}" style="position:relative;left:0;top:0;width:750px;height:140px;">
<input name="patient_nameL" id="patient_nameL" type="text" value="TemplateSeed" class="noborder" style="position:absolute;left:40px;top:32px;width:220px;height:22px;" oscarDB="patient_nameL">
<input name="subject" id="subject" type="text" class="noborder" style="position:absolute;left:40px;top:72px;width:220px;height:22px;">
<span style="position:absolute;left:50%;top:108px;font:12px Arial;">PERCENTFIELD</span>
<span style="position:absolute;left:680px;top:108px;font:12px Arial;">RIGHTEDGE</span>
</div>
<div id="page2" style="page-break-after:always;position:relative;width:500px;">
<img id="BGImage2" src="\${oscar_image_path}${bgImageName}" style="width:500px;height:160px;">
<span style="position:absolute;left:20px;top:30px;font:12px Arial;">SECONDPAGE</span>
</div>
<div class="DoNotPrint" id="BottomButtons" style="position:absolute;top:180px;left:0;">
  <input value="Submit" name="SubmitButton" id="SubmitButton" type="submit" onclick="releaseDirtyFlag();">
  <input value="Print" name="PrintButton" id="PrintButton" type="button" onclick="formPrint();">
</div>
</form>
</body>
</html>`;
  fs.writeFileSync(htmlPath, html, 'utf8'); // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- html is a fixed local test fixture, not external input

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
  return /(ReferenceError|TypeError|SyntaxError|\$ is not defined|jQuery is not defined|Cannot read|Cannot set|is not defined)/i.test(text);
}

function wirePage(page, label) {
  h.wireStrictPage(page, label, strictRecorder, { baseline: [] });
  page.on('response', (response) => {
    const responseUrl = response.url();
    const status = response.status();
    if (/\/eform\/displayImage(?:\.do)?\?imagefile=/.test(responseUrl)) {
      displayImageResponses.push({ label, status, url: responseUrl, contentType: response.headers()['content-type'] || '' });
    }
    if (status >= 400 && !isExpectedMissingAsset(status, responseUrl)) {
      badResponses.push({ label, status, method: response.request().method(), url: responseUrl, contentType: response.headers()['content-type'] || '' });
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
  if (await page.locator('#pin').count()) {
    await page.locator('#pin').fill(testPin);
  }
  assert(await page.locator('#username').inputValue() === testUser, 'login username field changed before submit');
  assert(await page.locator('#password').inputValue() === testPassword, 'login password field changed before submit');
  if (await page.locator('#pin').count()) {
    assert(await page.locator('#pin').inputValue() === testPin, 'login PIN field changed before submit');
  }
  await Promise.all([
    page.waitForURL(/providercontrol|appointment/i, { timeout: 30000 }),
    page.locator('input[type="submit"], button[type="submit"]').first().click(),
  ]);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return page;
}

async function submitUploadAndAwaitAdmin(page, submitButton, section) {
  const administration = new URL(appUrl('/administration'));
  // The upload iframe redirects the top window from its AJAX completion handler.
  // A current URL/load state is not evidence that this new navigation finished.
  const completed = page.waitForNavigation({
    url: url => url.origin === administration.origin && url.pathname === administration.pathname
      && url.searchParams.get('show') === section,
    waitUntil: 'networkidle', timeout: 30000,
  });
  completed.catch(() => {});
  await submitButton.click();
  const response = await completed;
  assert(response && response.status() === 200, 'The native upload did not finish on its administration page');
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
    await submitUploadAndAwaitAdmin(page, frame.locator('input.upload[type="submit"]'), 'ImageUpload');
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
    await frame.locator('#patientIndependent').check();
    await frame.locator('#formHtml').setInputFiles(htmlPath);
    await submitUploadAndAwaitAdmin(page, frame.locator('input.upload[type="submit"]'), 'Forms');
    await gotoApp(page, '/eform/efmformmanager');
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});

    const row = page.locator('#eformTbl tbody tr', { hasText: formName }).first();
    await row.waitFor({ state: 'visible', timeout: 15000 });

    const editHref = await row.locator('a[href*="efmformmanageredit?fid="]').first().getAttribute('href');
    assert(editHref, `Could not find edit link for imported eForm ${formName}`);
    const parsed = new URL(editHref, baseUrl.href);
    const fid = parsed.searchParams.get('fid');
    assert(fid, `Could not extract fid from edit link ${editHref}`);
    return { page, row, fid };
  } catch (error) {
    await page.close().catch(() => {});
    throw error;
  }
}

async function openManagerPreview(context, row) {
  const popupPromise = context.waitForEvent('page');
  await row.locator('td a').first().click();
  const popup = await popupPromise;
  wirePage(popup, 'manager-preview');
  await popup.waitForLoadState('domcontentloaded', { timeout: 30000 });
  await popup.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return popup;
}

async function openImportedEform(context, fid, demographicNo) {
  const popup = await context.newPage();
  wirePage(popup, 'eform-popup');
  await gotoApp(popup, `/eform/efmformadd_data?fid=${encodeURIComponent(fid)}&demographic_no=${encodeURIComponent(demographicNo)}`);
  await popup.waitForLoadState('domcontentloaded', { timeout: 30000 });
  await popup.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  return popup;
}

async function assertNotErrorPage(page, label) {
  const text = await page.locator('body').innerText({ timeout: 10000 }).catch(() => '');
  assert(!/CARLOS has encountered an unexpected error|HTTP Status 500|Exception Report/i.test(text), `${label} rendered an error page`);
  assert(text.trim().length > 0, `${label} rendered a blank page`);
}

/**
 * The measurement-history payload LegacyMeasurementHistory embeds for forms that name the legacy route.
 * Its presence proves the _measurement read check passed: on the admin preview that check is asked
 * about the no-patient sentinel "-1", which must reach the general object rather than be refused as
 * a malformed patient number (a refusal embeds nothing and the form would fetch the dead route).
 */
async function assertMeasurementPayloadEmbedded(page, label) {
  const payload = await page.evaluate(() => {
    const element = document.getElementById('carlos-legacy-measurement-history');
    if (!element) return null;
    try { return Object.keys(JSON.parse(element.textContent)).sort(); } catch (error) { return ['unparsable']; }
  });
  assert(payload !== null, `${label} did not embed the measurement-history payload`);
  assert(JSON.stringify(payload) === '["HEAD","HT","WT"]', `${label} embedded an unexpected payload: ${JSON.stringify(payload)}`);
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

 async function cleanupImportedEform(page, fid) {
  if (!fid) {
    return;
  }
  await page.evaluate((submittedFid) => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- submittedFid is passed as a Playwright argument, not interpolated into code
    const form = document.createElement('form');
    form.method = 'post';
    form.action = `${window.location.origin}${window.location.pathname.replace(/\/efmformmanager.*$/, '')}/delEForm`;
    const input = document.createElement('input');
    input.type = 'hidden';
    input.name = 'fid';
    input.value = submittedFid;
    form.appendChild(input);
    document.body.appendChild(form);
    form.submit();
  }, fid);
  await page.waitForLoadState('domcontentloaded', { timeout: 15000 }).catch(() => {});
  await page.waitForLoadState('networkidle', { timeout: 15000 }).catch(() => {});
}

legacyHarness.runLegacyCheck('eform-render',async context=>{
  await (async({cancellation})=>{
  const fixture = createFixtureFiles();
  const timestamp = Date.now();
  const importedFormName=ownedMarker+' Render Pipeline';
  const importedFormSubject = `Render pipeline ${timestamp}`;
  const artifactBaseName = `eform-render-pipeline-${timestamp}`;
  const renderedPdfPath = buildArtifactPath(screenshotDir, artifactBaseName, '.pdf');
  const screenshotPath = buildArtifactPath(screenshotDir, artifactBaseName);
  let importedFid = null;
  let managerPage = null;
  // The owned patient the eForm is opened for (never a demo patient), created before anything else is written.
  const sql = h.createSqlRunner(h.readConfig().mysql);
  let patient = null;

  const launchOptions = {
    headless: true,
    args: ['--no-sandbox', '--disable-dev-shm-usage'],
  };
  if (chromePath) {
    launchOptions.executablePath = chromePath;
  }

  let browser = null;
  let uploadedImage;
  try {
    if(!process.env.EFORM_IMAGE_DIR)throw new h.SkipCheck('EFORM_IMAGE_DIR is required to remove the owned uploaded background');
    uploadedImage=ownedUploadedImage(process.env.EFORM_IMAGE_DIR,bgImageName,Buffer.from(transparentPngBase64,'base64'));
    const provider = sql.value(`SELECT provider_no FROM security WHERE user_name=${h.sqlString(testUser)}`);
    assert(provider, 'The configured test login has no provider');
    patient = createOwnedPatient(sql, { marker: ownedMarker, provider });
    browser = await chromium.launch({...(launchOptions),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
    cancellation?.throwIfCancelled();
    const context = await browser.newContext({ acceptDownloads: true, ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1100, height: 1600 } });
    cancellation?.throwIfCancelled();
    context.on('page', page => h.wireStrictPage(page, 'eform-render', strictRecorder, { baseline: [] }));
    const landingPage = await login(context);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    await ensureImageUploaded(context, fixture.imagePath, bgImageName);
    uploadedImage.verify();
    cancellation?.throwIfCancelled();
    const uploadResult = await uploadEform(context, importedFormName, importedFormSubject, fixture.htmlPath);
    cancellation?.throwIfCancelled();
    managerPage = uploadResult.page;
    importedFid = uploadResult.fid;

    const managerPreview = await openManagerPreview(context, uploadResult.row);
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(managerPreview, 'manager preview popup');
    cancellation?.throwIfCancelled();
    await assertMeasurementPayloadEmbedded(managerPreview, 'manager preview popup');
    cancellation?.throwIfCancelled();
    await assertImageLoaded(managerPreview, '#BGImage1', 'manager preview background image');
    cancellation?.throwIfCancelled();
    const managerPreviewState = await managerPreview.evaluate(() => ({
      patientLast: document.getElementById('patient_nameL') ? document.getElementById('patient_nameL').value : '',
      bgSrc: document.getElementById('BGImage1') ? document.getElementById('BGImage1').src : '',
    }));
    cancellation?.throwIfCancelled();
    assert(managerPreviewState.patientLast === 'TemplateSeed', `Manager preview did not render template-stored field data: ${managerPreviewState.patientLast}`);
    await managerPreview.close();
    cancellation?.throwIfCancelled();

    const popup = await openImportedEform(context, importedFid, patient);
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(popup, 'render-pipeline eForm popup');
    cancellation?.throwIfCancelled();
    await assertMeasurementPayloadEmbedded(popup, 'render-pipeline eForm popup');
    cancellation?.throwIfCancelled();

    await popup.fill('#patient_nameL', 'Playwright');
    cancellation?.throwIfCancelled();
    const popupState = await popup.evaluate(() => ({
      patientLast: document.getElementById('patient_nameL').value,
      title: document.title,
      warningMessage: document.getElementById('warningMessage') ? document.getElementById('warningMessage').value : '',
      bgSrc: document.getElementById('BGImage1') ? document.getElementById('BGImage1').src : '',
    }));
    cancellation?.throwIfCancelled();
    assert(popupState.patientLast === 'Playwright', 'Imported render-pipeline eForm field was not editable');
    assert(!popupState.warningMessage, `Unexpected warning message on initial popup render: ${popupState.warningMessage}`);
    await assertImageLoaded(popup, '#BGImage1', 'render-pipeline background image');
    cancellation?.throwIfCancelled();
    assertDisplayImageFetchesSucceeded(bgImageName);

    const downloadPromise = popup.waitForEvent('download', { timeout: 60000 });
    await popup.locator('#remoteDownloadButton').click();
    cancellation?.throwIfCancelled();
    const download = await downloadPromise;
    cancellation?.throwIfCancelled();

    await download.saveAs(renderedPdfPath);
    cancellation?.throwIfCancelled();
    const pdfBytes = fs.readFileSync(renderedPdfPath);
    assert(pdfBytes.subarray(0, 5).toString('utf8') === '%PDF-', 'Downloaded payload was not a PDF');
    assert(pdfBytes.length > 500, `Downloaded PDF payload was unexpectedly small (${pdfBytes.length} bytes)`);

    // Requires poppler-utils. Inspect the produced PDF, not just the DOM or generated CSS:
    // clipping a narrow page div used to silently remove the right edge of a wider background.
    const bbox = execFileSync('pdftotext', ['-bbox', renderedPdfPath, '-'], { encoding: 'utf8' });
    const pages = [...bbox.matchAll(/<page\b[^>]*>([\s\S]*?)<\/page>/g)].map(match => match[1]);
    assert(pages.length === 2, `Expected two authored pages without blank spill pages, got ${pages.length}`);
    assert(pages[0].includes('>RIGHTEDGE<'), 'The first PDF page silently clipped its right-edge content');
    assert(pages[1].includes('>SECONDPAGE<'), 'The second authored page was omitted or shifted');
    const percentField = pages[0].match(/<word\b[^>]*xMin="([0-9.]+)"[^>]*>PERCENTFIELD<\/word>/);
    assert(percentField && Math.abs(Number(percentField[1]) - 243.75) < 0.1,
      'PDF pagination changed the authored container width and moved its percentage-positioned field');

    await popup.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    const postDownloadState = await popup.evaluate(() => ({
      warningMessage: document.getElementById('warningMessage') ? document.getElementById('warningMessage').value : '',
      errorMessage: document.getElementById('errorMessage') ? document.getElementById('errorMessage').value : '',
      isDownloadEForm: document.getElementById('isDownloadEForm') ? document.getElementById('isDownloadEForm').value : '',
    }));
    cancellation?.throwIfCancelled();
    assert(!postDownloadState.warningMessage, `Unexpected warning after remote download: ${postDownloadState.warningMessage}`);
    assert(!postDownloadState.errorMessage, `Unexpected error after remote download: ${postDownloadState.errorMessage}`);

    await popup.screenshot({ path: screenshotPath, fullPage: true });
    cancellation?.throwIfCancelled(); // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal -- buildArtifactPath constrains output to a validated local artifact directory with a sanitized basename

    const fatalBadResponses = badResponses.filter((response) => !(response.label === 'eform-popup' && response.url.includes('/oscar/eform/displayImage?imagefile=')));
    const fatalConsoleIssues = consoleIssues.filter((issue) => issue.type !== 'dialog' &&
      // Chromium requests the ORIGIN-ROOT /favicon.ico for any page with no <link rel="icon">, and
      // eForm pages are raw stored HTML that never declares one. The 404 comes from the Tomcat ROOT
      // context, not the application. Already whitelisted for HTTP responses in
      // isExpectedMissingAsset(); the console leg was missed, which failed this check on a run whose
      // every substantive assertion — including a real PDF download — had passed.
      !/\/favicon\.ico$/.test(issue.location && issue.location.url ? issue.location.url : '') &&
      !(issue.label && issue.label.startsWith('image:') && /\$ is not defined/.test(issue.text)) &&
      !(issue.label === 'eform-upload' && /checkFormAndDisable is not defined/.test(issue.text)) &&
      !(issue.label === 'eform-popup' && /Failed to load resource/.test(issue.text) && /\/oscar\/eform\/displayImage\?imagefile=/.test(issue.location && issue.location.url ? issue.location.url : '')));
    assert(fatalBadResponses.length === 0, `unexpected HTTP errors: ${JSON.stringify(fatalBadResponses, null, 2)}`);
    assert(fatalConsoleIssues.length === 0, `unexpected browser console failures: ${JSON.stringify(fatalConsoleIssues, null, 2)}`);
    h.assertStrictPage(strictRecorder);

    console.log(JSON.stringify({
      importedFormName,
      importedFormSubject,
      importedFid,
      screenshotPath,
      renderedPdfPath,
      pdfBytes: pdfBytes.length,
      managerPreviewBgSrc: managerPreviewState.bgSrc,
      popupBgSrc: popupState.bgSrc,
      isDownloadEFormAfterSave: postDownloadState.isDownloadEForm,
      ignoredPopupDisplayImage404s: badResponses.filter((response) => response.label === 'eform-popup' && response.url.includes('/oscar/eform/displayImage?imagefile=')).length,
    }, null, 2));
    console.log('PASS app-backed eForm render pipeline Playwright check');

    await popup.close();
    cancellation?.throwIfCancelled();
  } finally {
    if (managerPage && !managerPage.isClosed()) {
      await cleanupImportedEform(managerPage, importedFid).catch(() => {});
      await managerPage.close().catch(() => {});
    }
    fs.rmSync(fixture.tempDir, { recursive: true, force: true });
    let browserClosed=!browser;
    try {if(browser)await browser.close();browserClosed=true;}
    finally {
    try {
      assert(browserClosed,'Browser shutdown is unconfirmed; retain render fixtures');
      if(uploadedImage)uploadedImage.cleanup({browserClosed});
      removeFixtureRows();
    } finally {
      sql.dispose();
    }
    }
  }

  /**
   * The rows the run wrote, by key. The instance the download stored carries the patient's key; the template carries the run's
   * unique form name (the admin Delete soft-deletes it, so the row stays until it is removed here). Every one is asserted gone.
   */
  function removeFixtureRows() {
    if (patient === null) return;
    const q = h.sqlString;
    sql.execute(`DELETE FROM eform_values WHERE fdid IN (SELECT fdid FROM eform_data WHERE demographic_no=${patient});
      DELETE FROM eform_data WHERE demographic_no=${patient};
      DELETE FROM eform WHERE form_name=${q(importedFormName)}`);
    assert(sql.value(`SELECT (SELECT COUNT(*) FROM eform_data WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM eform WHERE form_name=${q(importedFormName)})
      + (SELECT COUNT(*) FROM eform_data WHERE form_name=${q(importedFormName)})`) === '0',
    'The eForm instances or the template this run created were not removed');
    removeOwnedPatient(sql, patient, ownedMarker);
  }
  h.assertStrictPage(strictRecorder);
})(context).catch((error) => {
  if (error instanceof h.SkipCheck) throw error;
  console.error('FAIL app-backed eForm render pipeline Playwright check');
  console.error(error.stack || error.message);
  console.error(JSON.stringify(h.buildFailureDetails(strictRecorder), null, 2));
  if (badResponses.length) {
    console.error(`HTTP errors: ${JSON.stringify(badResponses, null, 2)}`);
  }
  if (consoleIssues.length) {
    console.error(`Console issues: ${JSON.stringify(consoleIssues, null, 2)}`);
  }
  {process.exitCode=1;return;}
});
});
