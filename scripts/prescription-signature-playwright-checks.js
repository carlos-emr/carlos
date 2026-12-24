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
 * Browser regression check for adding a prescription signature.
 *
 * The script logs in, initializes the prescription session for an existing
 * unsigned prescription, uploads a new signature using the production upload
 * endpoint, saves it through /rx/saveDigitalSignature, verifies the live
 * preview reloads the signature image, then rebuilds the prescription view and
 * verifies the stored signature is persisted on the preview. The uploaded
 * association is cleared after the check. Set PRESCRIPTION_SIGNATURE_CLEANUP=true
 * with local MYSQL_HOST/USER/PASSWORD/DATABASE settings to remove this run's
 * unreferenced signature row and encrypted image as well. The same setting also puts back the two audit columns the
 * application moves on the demo prescription while its signature association is saved (lastUpdateDate, and the reprint log),
 * which nothing restored before: the fixture is the demo's own script 45 of patient 1, not a row this check owns
 * (lib/demo-timestamp-restore.js).
 *
 * Required fixture:
 *   PRESCRIPTION_SCRIPT_ID=123 npm run test:prescription-signature-playwright
 *
 * The fixture must have at least one drugs row and must be unsigned
 * (prescription.digital_signature_id IS NULL). Use a disposable local fixture;
 * for the standard throwaway VM, script 45 can be reset with:
 *   UPDATE prescription SET digital_signature_id = NULL WHERE script_no = 45;
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   PRESCRIPTION_DEMOGRAPHIC_NO=1
 *   PRESCRIPTION_PHARMACY_ID=6
 *   TEST_USER=carlosdoc
 *   TEST_PASSWORD=carlos2026
 *   TEST_PIN=2026
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */

const { validateBaseUrl } = require('./lib/playwright-harness');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { browserErrorClass } = require('./browser-error-class');
const { createGracefulSignalCancellation } = require('./graceful-signal-cancellation');
const { localFixtureSql, deleteOwnedPrescriptionSignature } = require('./local-fixture-cleanup');
const demoAudit = require('./lib/demo-timestamp-restore');

// localFixtureSql() (a trimmed string) as the rows()/execute() client lib/demo-timestamp-restore.js takes.
const auditSql = {
  rows: (query) => { const out = localFixtureSql(query); return out ? out.split('\n').map((line) => line.split('\t')) : []; },
  execute: (query) => { localFixtureSql(query); },
};

const baseUrl = validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos');
const chromePath = process.env.CHROME_PATH || '';
const testUser = process.env.TEST_USER || 'carlosdoc';
const testPassword = process.env.TEST_PASSWORD || 'carlos2026';
const testPin = process.env.TEST_PIN || '2026';
const prescriptionScriptId = String(process.env.PRESCRIPTION_SCRIPT_ID || '').trim();
const prescriptionDemographicNo = String(process.env.PRESCRIPTION_DEMOGRAPHIC_NO || '1').trim();
const prescriptionPharmacyId = String(process.env.PRESCRIPTION_PHARMACY_ID || '').trim();

const findings = [];
const visited = [];

if (!/^\d+$/.test(prescriptionScriptId)) {
  throw new Error('PRESCRIPTION_SCRIPT_ID must be set to an existing numeric prescription script id');
}
if (!/^\d+$/.test(prescriptionDemographicNo)) {
  throw new Error('PRESCRIPTION_DEMOGRAPHIC_NO must be numeric');
}
if (prescriptionPharmacyId && !/^\d+$/.test(prescriptionPharmacyId)) {
  throw new Error('PRESCRIPTION_PHARMACY_ID must be numeric when provided');
}

function appUrl(appPath) {
  if (!appPath.startsWith('/') || appPath.startsWith('//')) {
    throw new Error(`Application path must be root-relative, got ${appPath}`);
  }
  const parsedPath = new URL(appPath, 'http://app.local');
  const url = new URL(baseUrl.href);
  url.pathname = `${baseUrl.pathname}${parsedPath.pathname}`.replace(/\/{2,}/g, '/');
  url.search = parsedPath.search;
  url.hash = parsedPath.hash;
  return url.toString();
}

function gotoApp(page, appPath, options = { waitUntil: 'domcontentloaded', timeout: 30000 }) {
  return page.goto(appUrl(appPath), options); // nosemgrep // appUrl rejects non-root-relative paths and validateBaseUrl restricts hosts.
}

function isExpectedMissingAsset(status, responseUrl) {
  return status === 404 && (/\/favicon\.ico$/.test(responseUrl)
    || /\/imageRenderingServlet\?source=signature_stored&digitalSignatureId=\d+/.test(responseUrl));
}

function isExpectedConsoleNoise(message) {
  const location = message.location ? message.location() : {};
  return /Failed to load resource: the server responded with a status of 404/.test(message.text())
    && /\/imageRenderingServlet\?source=signature_stored&digitalSignatureId=\d+/.test(location.url || '');
}

function wirePage(page, label) {
  page.on('response', (response) => {
    const responseUrl = response.url();
    const status = response.status();
    if (status >= 400 && !isExpectedMissingAsset(status, responseUrl)) {
      findings.push({ label, type: 'http', status });
    }
  });
  page.on('console', (message) => {
    const text = message.text();
    if (isExpectedConsoleNoise(message)) {
      return;
    }
    if (message.type() === 'error' || /(ReferenceError|TypeError|SyntaxError|Cannot read|Cannot set)/i.test(text)) {
      findings.push({ label, type: 'console-error' });
    }
  });
  page.on('pageerror', (error) => {
    findings.push({ label, type: 'pageerror', errorClass: browserErrorClass(error) });
  });
  page.on('dialog', async (dialog) => {
    findings.push({ label, type: 'dialog' });
    await dialog.accept();
  });
}

async function assertNoErrorPage(page, label) {
  const bodyText = await page.locator('body').innerText().catch(() => '');
  if (/CARLOS has encountered an unexpected error|HTTP Status 500|Exception Report|Security Error/i.test(bodyText)) {
    findings.push({
      label,
      type: 'error-page',
    });
  }
}

async function login(context) {
  const page = await context.newPage();
  wirePage(page, 'login');
  await gotoApp(page, '/');
  await page.locator('#username').fill(testUser);
  await page.locator('#password').fill(testPassword);
  if (await page.locator('#pin').count()) {
    await page.locator('#pin').fill(testPin);
  }
  await Promise.all([
    page.waitForURL(/providercontrol|appointment/i, { timeout: 30000 }),
    page.locator('input[type="submit"], button[type="submit"]').first().click(),
  ]);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  visited.push({ label: 'login' });
  await assertNoErrorPage(page, 'login');
  return page;
}

async function choosePrescriptionPatient(page) {
  const params = new URLSearchParams({ demographicNo: prescriptionDemographicNo });
  await gotoApp(page, `/rx/choosePatient?${params.toString()}`);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  visited.push({ label: 'choose-patient' });
  await assertNoErrorPage(page, 'choose-patient');
}

async function postReprintSession(page) {
  const result = await page.evaluate(async ({ scriptId, demographicNo }) => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection // scriptId and demographicNo are numeric-validated before this call; data is passed as a serialized argument, not string-interpolated into the function body.
    const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
    const csrfToken = csrfEl ? csrfEl.value || '' : '';
    const body = new URLSearchParams({
      scriptNo: scriptId,
      demographicNo,
      rand: String(Math.floor(Math.random() * 10001)),
    });
    if (csrfToken) {
      body.append('CSRF-TOKEN', csrfToken);
    }
    const contextPath = window.location.pathname.split('/rx/')[0] || '';
    const response = await fetch(`${contextPath}/rx/rePrescribe2?method=reprint2`, {
      method: 'POST',
      credentials: 'same-origin',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
        'X-Requested-With': 'XMLHttpRequest',
        'CSRF-TOKEN': csrfToken,
      },
      body,
    });
    return {
      status: response.status,
      redirected: response.redirected,
    };
  }, { scriptId: prescriptionScriptId, demographicNo: prescriptionDemographicNo });
  if (result.redirected) {
    throw new Error(`Prescription reprint session setup redirected (HTTP ${result.status}); check the login and permissions.`);
  }
  if (result.status === 404) {
    // Current reprint handlers reject an empty, missing or foreign script before opening the
    // preview. Unlike hasPreview=false, this response cannot distinguish those fixture causes.
    throw new Error(`Prescription ${prescriptionScriptId} cannot be reprinted for demographic ${prescriptionDemographicNo} `
      + '(HTTP 404): the script may be missing, belong to another patient, or have no owned drug rows. '
      + 'Choose an unsigned disposable fixture with matching prescription and drug ownership: '
      + `SELECT MAX(p.script_no) FROM prescription p JOIN drugs d ON d.script_no=p.script_no `
      + `WHERE p.demographic_no=${prescriptionDemographicNo} AND d.demographic_no=${prescriptionDemographicNo} `
      + 'AND p.digital_signature_id IS NULL.');
  }
  if (result.status !== 200) {
    throw new Error(`Prescription reprint session setup returned HTTP ${result.status}`);
  }
}

async function checkEmptyPrescriptionPrint(page) {
  await choosePrescriptionPatient(page);
  const countQuery = `SELECT COUNT(*) FROM prescription WHERE demographic_no=${prescriptionDemographicNo}`;
  const before = process.env.PRESCRIPTION_SIGNATURE_CLEANUP === 'true' ? localFixtureSql(countQuery) : null;
  const params = new URLSearchParams({ demographicNo: prescriptionDemographicNo });
  const response = await gotoApp(page, `/rx/viewScript?${params.toString()}`);
  if (!response || response.status() !== 200) {
    throw new Error(`Empty prescription view returned HTTP ${response ? response.status() : 'no response'}`);
  }
  await assertNoErrorPage(page, 'empty-prescription-view');
  const state = await page.evaluate(() => {
    const button = document.getElementById('printButton');
    const state = { hasPreview: window.hasPreview, framePresent: !!document.getElementById('preview'),
      printDisabled: !!button && button.disabled, helperPresent: typeof window.printIframe === 'function' };
    if (state.helperPresent) window.printIframe();
    return state;
  });
  if (state.hasPreview !== false || state.framePresent || !state.printDisabled || !state.helperPresent) {
    throw new Error(`Empty prescription must disable Print and safely handle a programmatic print attempt: ${JSON.stringify(state)}`);
  }
  if (before !== null && localFixtureSql(countQuery) !== before) {
    throw new Error('Viewing an empty prescription must not create an orphan prescription row');
  }
  visited.push({ label: 'empty-prescription-print-guard', databaseUnchanged: before === null ? 'not-checked' : true });
}

async function openPrescriptionView(page, label) {
  await choosePrescriptionPatient(page);
  await postReprintSession(page);
  const viewParams = new URLSearchParams({ scriptId: prescriptionScriptId, demographicNo: prescriptionDemographicNo });
  if (prescriptionPharmacyId) {
    viewParams.set('pharmacyId', prescriptionPharmacyId);
  }
  const response=await gotoApp(page, `/rx/viewScript?${viewParams.toString()}`);
  if(!response||response.status()!==200)throw new Error(`Prescription view returned HTTP ${response?response.status():'no response'}`);
  await assertNoErrorPage(page,label);
  await waitForPreviewOrExplain(page);
  await previewFrame(page);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  visited.push({ label });
  await assertNoErrorPage(page, label);
}

/**
 * Adapted from Michael Yingbull's PR #3753 (7a1f1f3): diagnose an empty preview only
 * when the completed print page says hasPreview=false. Slow renders keep the full 30s budget;
 * login/error pages retain the original timeout. Never include rendered clinical text.
 */
async function waitForPreviewOrExplain(page) {
  const preview = page.locator('#preview');
  const inspect = () => page.evaluate(() => ({
    frameAttached: !!document.querySelector('#preview'),
    complete: document.readyState === 'complete',
    serverFoundDrugs: typeof window.hasPreview === 'boolean' ? window.hasPreview : null,
  }));
  const emptyPrescriptionError = () => new Error(
    `Prescription ${prescriptionScriptId} rendered a completed print page with hasPreview=false and no preview frame. `
    + 'Choose an unsigned disposable prescription with owned drug rows: '
    + `SELECT MAX(p.script_no) FROM prescription p JOIN drugs d ON d.script_no=p.script_no `
    + `WHERE p.demographic_no=${prescriptionDemographicNo} AND d.demographic_no=${prescriptionDemographicNo} `
    + 'AND p.digital_signature_id IS NULL.',
  );
  try {
    await preview.waitFor({state: 'attached', timeout: 5000});
    return;
  } catch (error) { /* Inspect the page before diagnosing a missing frame. */ }
  const settled = await inspect();
  if (settled.complete && !settled.frameAttached && settled.serverFoundDrugs === false) {
    throw emptyPrescriptionError();
  }
  try {
    await preview.waitFor({state: 'attached', timeout: 25000});
  } catch (error) {
    const final = await inspect();
    if (final.complete && !final.frameAttached && final.serverFoundDrugs === false) {
      throw emptyPrescriptionError();
    }
    throw error;
  }
}

async function previewFrame(page) {
  const iframe = await page.locator('#preview').elementHandle({ timeout: 30000 });
  const frame = await iframe.contentFrame();
  if (!frame) {
    throw new Error('Prescription preview iframe did not expose a frame');
  }
  try {
    await frame.locator('#signature').waitFor({ state: 'attached', timeout: 30000 });
  } catch (error) {
    throw new Error('Prescription preview did not render the signature element');
  }
  return frame;
}

async function readPreviewSignature(page, options = {}) {
  const frame = await previewFrame(page);
  if (options.requireLoaded !== false) {
    await frame.waitForFunction(() => {
      const img = document.getElementById('signature');
      return img && img.complete && img.naturalWidth > 0 && img.naturalHeight > 0;
    }, { timeout: 15000 });
  }
  return frame.evaluate(() => {
    const img = document.getElementById('signature');
    const storedMatch = img && img.src.match(/[?&]digitalSignatureId=(\d+)/);
    return {
      src: img ? img.src : '',
      width: img ? img.naturalWidth : 0,
      height: img ? img.naturalHeight : 0,
      storedSignatureId: storedMatch ? storedMatch[1] : '',
    };
  });
}

async function waitForSignatureFrame(page) {
  await page.locator('#signatureFrame').waitFor({ state: 'attached', timeout: 30000 });
  const signatureFrame = await page.locator('#signatureFrame').elementHandle();
  const frame = await signatureFrame.contentFrame();
  if (!frame) {
    throw new Error('Prescription signature iframe did not expose a frame');
  }
  await frame.locator('#signatureForm').waitFor({ state: 'attached', timeout: 30000 });
}

async function readCsrfToken(page) {
  const csrfInput = page.locator('input[name="CSRF-TOKEN"]').first();
  if (await csrfInput.count() === 0) {
    return '';
  }
  return csrfInput.inputValue({ timeout: 5000 }).catch(() => '');
}

async function savePrescriptionSignatureAssociation(page, digitalSignatureId) {
  const signatureId = String(digitalSignatureId || '').trim();
  if (signatureId && !/^\d+$/.test(signatureId)) {
    throw new Error(`Prescription digitalSignatureId must be numeric when provided, got ${signatureId}`);
  }

  const csrfToken = await readCsrfToken(page);
  // Names the prescribing window's patient, as ViewScript2's setDigitalSignatureToRx does: the
  // server refuses (409) a signature write that does not name the script's patient (#3908).
  const form = {
    method: 'saveDigitalSignature',
    scriptId: prescriptionScriptId,
    demographicNo: prescriptionDemographicNo,
  };
  if (signatureId) {
    form.digitalSignatureId = signatureId;
  }
  if (csrfToken) {
    form['CSRF-TOKEN'] = csrfToken;
  }

  const headers = { 'X-Requested-With': 'XMLHttpRequest' };
  if (csrfToken) {
    headers['CSRF-TOKEN'] = csrfToken;
  }

  const response = await page.context().request.post(appUrl('/rx/saveDigitalSignature'), {
    form,
    headers,
  });
  if (response.status() !== 200 || response.headers()['x-carlos-signature-write'] !== 'written') {
    throw new Error(`Saving prescription signature association returned HTTP ${response.status()}`);
  }
}

async function uploadPrescriptionSignature(page) {
  return page.evaluate(async ({ demographicNo }) => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection // demographicNo is numeric-validated before this call; data is passed as a serialized argument, not string-interpolated into the function body.
    const getCsrfToken = () => {
      const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
      return csrfEl ? csrfEl.value || '' : '';
    };
    const iframe = document.getElementById('signatureFrame');
    if (!iframe) {
      throw new Error('signatureFrame is missing; prescription may already have a stored signature or Rx signatures are disabled');
    }
    const iframeUrl = new URL(iframe.src, window.location.href);
    const signatureKey = iframeUrl.searchParams.get('signatureRequestId')
      || (document.querySelector('input[name="signatureRequestId"]') || {}).value
      || '';
    if (!/^[a-zA-Z0-9]+$/.test(signatureKey)) {
      throw new Error(`Missing or invalid prescription signatureRequestId: ${signatureKey}`);
    }

    const canvas = document.createElement('canvas');
    canvas.width = 300;
    canvas.height = 60;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#fff';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.strokeStyle = '#111';
    ctx.lineWidth = 5;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(20, 40);
    ctx.bezierCurveTo(70, 5, 115, 58, 165, 25);
    ctx.bezierCurveTo(200, 4, 235, 44, 280, 18);
    ctx.stroke();

    const csrfToken = getCsrfToken();
    const body = new URLSearchParams({
      source: 'IPAD',
      signatureImage: canvas.toDataURL('image/png'),
      signatureRequestId: signatureKey,
      demographicNo,
      ModuleType: 'PRESCRIPTION',
      saveToDB: 'true',
    });
    if (csrfToken) {
      body.append('CSRF-TOKEN', csrfToken);
    }

    const uploadUrl = `${iframeUrl.origin}${iframeUrl.pathname.replace('/signature_pad/tabletSignature', '/signature_pad/SaveSignatureUpload')}`;
    const response = await fetch(uploadUrl, {
      method: 'POST',
      credentials: 'same-origin',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
        'X-Requested-With': 'XMLHttpRequest',
        'CSRF-TOKEN': csrfToken,
      },
      body,
    });
    const text = await response.text();
    if (response.status !== 200) {
      throw new Error(`SaveSignatureUpload returned HTTP ${response.status}`);
    }
    const doc = new DOMParser().parseFromString(text, 'text/html');
    const signatureId = (doc.querySelector('input[name="signatureId"]') || {}).value || '';
    if (!/^\d+$/.test(signatureId)) {
      throw new Error('SaveSignatureUpload did not return a numeric signatureId');
    }
    return { signatureId, signatureKey, image: canvas.toDataURL('image/png') };
  }, { demographicNo: prescriptionDemographicNo });
}

async function assertUploadedPreview(page, upload) {
  const state = await readPreviewSignature(page);
  const image = new URL(state.src);
  const expected = new URL(appUrl('/imageRenderingServlet'));
  if (image.origin !== expected.origin || image.pathname !== expected.pathname
      || image.searchParams.get('source') !== 'signature_stored'
      || image.searchParams.get('digitalSignatureId') !== upload.signatureId) {
    throw new Error('The prescription preview did not use the confirmed stored signature');
  }
  const frame = await previewFrame(page);
  const actualImage = await frame.evaluate(() => {
    const img = document.getElementById('signature');
    const canvas = document.createElement('canvas');
    canvas.width = img.naturalWidth;
    canvas.height = img.naturalHeight;
    canvas.getContext('2d').drawImage(img, 0, 0);
    return canvas.toDataURL('image/png');
  });
  if (actualImage !== upload.image) throw new Error('The prescription preview differs from the uploaded signature image');
  return state;
}

async function refreshLivePreview(page, upload) {
  await page.evaluate(() => {
    if (typeof window.refreshImage !== 'function') {
      throw new Error('ViewScript2 refreshImage() is missing');
    }
    window.refreshImage();
  });
  return assertUploadedPreview(page, upload);
}

async function runPrescriptionSignatureCheck(context) {
  const page = await context.newPage();
  wirePage(page, 'prescription-signature');
  let uploadedSignatureId = '';
  let associationCleared = false;
  let auditBefore = null;

  try {
    if (process.env.PRESCRIPTION_SIGNATURE_CLEANUP === 'true') {
      // Check the explicitly enabled local database access before creating a signature.
      localFixtureSql('SELECT 1');
      // The demo prescription's audit columns as they are before the signature association is saved.
      auditBefore = demoAudit.snapshot(auditSql, prescriptionDemographicNo);
    }
    await checkEmptyPrescriptionPrint(page);
    await openPrescriptionView(page, 'initial-prescription-view');
    const initialPreview = await readPreviewSignature(page, { requireLoaded: false });
    if (initialPreview.storedSignatureId) {
      throw new Error('PRESCRIPTION_SCRIPT_ID must refer to an unsigned disposable fixture');
    }

    await savePrescriptionSignatureAssociation(page, null);
    associationCleared = true;
    await openPrescriptionView(page, 'unsigned-prescription-view');
    await waitForSignatureFrame(page);

    const upload = await uploadPrescriptionSignature(page);
    uploadedSignatureId = upload.signatureId;
    const association = await page.evaluate(async (signatureId) => {
      const pending = associateSavedSignature({ storedImageUrl:
        `/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=${signatureId}` }, faxScriptNo);
      const lockedWhilePending = signatureAssociationPending && shouldDisableFaxControls();
      await pending;
      return { lockedWhilePending, saved: isSignatureSaved, failed: signatureAssociationFailed,
        pending: signatureAssociationPending };
    }, uploadedSignatureId);
    if (!association.lockedWhilePending || !association.saved || association.failed || association.pending) {
      throw new Error('Signature association UI did not enforce pending-to-confirmed fax gating');
    }
    // Acknowledgment selects the persisted image immediately. A refresh and a
    // full reprint must show that same signature without using a transient preview.
    await assertUploadedPreview(page, upload);
    const livePreview = await refreshLivePreview(page, upload);
    await openPrescriptionView(page, 'stored-prescription-view');
    const storedPreview = await assertUploadedPreview(page, upload);

    return {
      signatureMatched: true,
      livePreview: { width: livePreview.width, height: livePreview.height },
      storedPreview: { width: storedPreview.width, height: storedPreview.height },
    };
  } finally {
    if (associationCleared || uploadedSignatureId) {
      try {
        await savePrescriptionSignatureAssociation(page, null);
        if (uploadedSignatureId && process.env.PRESCRIPTION_SIGNATURE_CLEANUP === 'true') {
          deleteOwnedPrescriptionSignature(uploadedSignatureId, prescriptionDemographicNo);
        } else if (uploadedSignatureId) {
          console.warn('Created signature retained: enable PRESCRIPTION_SIGNATURE_CLEANUP with local MYSQL settings for full teardown');
        }
      } catch (error) {
        findings.push({
          label: 'prescription-signature:restore',
          type: 'restore-error',
          text: 'Could not completely restore the prescription signature fixture',
        });
      }
    }
    // Attempted on its own, after the association is cleared (which stamps the row again) and whether or not the signature
    // delete above threw: a failed delete must not leave the demo prescription's lastUpdateDate and reprint log stamped.
    if (auditBefore) {
      try {
        demoAudit.restore(auditSql, auditBefore);
      } catch (error) {
        findings.push({
          label: 'prescription-signature:audit-restore',
          type: 'restore-error',
          text: 'Could not write back the demo prescription\'s audit columns',
        });
      }
    }
    await page.close();
  }
}

const legacyHarness = require('./lib/legacy-check');
legacyHarness.runLegacyCheck('prescription-signature', async () => {
  await (async () => {
  const cancellation = createGracefulSignalCancellation();
  const launchOptions = {
    headless: true,
    handleSIGINT: false,
    handleSIGTERM: false,
    args: ['--no-sandbox', '--disable-dev-shm-usage'],
  };
  if (chromePath) {
    launchOptions.executablePath = chromePath;
  }

  let browser;
  try {
    browser = await chromium.launch(launchOptions);
    cancellation.throwIfCancelled();
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1440, height: 1000 } });
    const loginPage = await login(context);
    await loginPage.close();

    const result = await cancellation.run(() => runPrescriptionSignatureCheck(context));
    console.log(JSON.stringify({ visited, result, findings }, null, 2));
    if (findings.length) {
      process.exitCode = 1;
    }
  } finally {
    try { if (browser) await browser.close(); } finally { cancellation.dispose(); }
  }
})().catch((error) => {
  // The cause is what makes a one-line failure diagnosable; a fixture guard ("must refer
  // to an unsigned disposable fixture") and a browser timeout print identically without it.
  console.error('Prescription signature validation failed');
  console.error(error && (error.stack || error.message || String(error)));
  process.exitCode = error.exitCode || 1;
});
}, {existingSignalHandlers:true});
