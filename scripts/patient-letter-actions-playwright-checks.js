#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Master Record > Print / Labels > Generate Letters > Manage Letters. Separate
// scenarios test Delete, real Generate submission, and a stale template form.
const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { preparePatientLetters } = require('./lib/patient-letter-ui-workflow');

async function workflow(s) {
  const mode = process.env.PATIENT_LETTER_ACTION || 'delete';
  h.assert(['delete', 'generate', 'stale', 'labels'].includes(mode), 'PATIENT_LETTER_ACTION must be generate, stale or labels');
  const f = await preparePatientLetters(s);
  const [target, control] = f.templates;
  if (mode === 'labels') {
    await s.step('Manage Letters displays readable field labels and action names without unresolved message keys', async () => {
      const buttons = await f.manager.locator('input[type="submit"]').evaluateAll(nodes => nodes.map(node => node.value));
      const text = `${await f.manager.title()}\n${await f.manager.locator('body').innerText()}\n${buttons.join('\n')}`;
      const unresolved = [...new Set(text.match(/\?\?\?report\.ManageLetters\.[^?]+\?\?\?/g) || [])];
      h.assert(unresolved.length === 0, `Manage Letters displays unresolved labels: ${unresolved.join(', ')}`);
    });
    return;
  }
  const states = () => s.sql.rows(`SELECT ID,archive FROM report_letters
    WHERE ID IN (${target.id},${control.id}) ORDER BY ID`);
  const page = await f.letters();
  const select = page.locator('select[name="reportLetter"]');
  await select.selectOption(target.id);
  const button = page.locator('#listDemographic input[type="submit"]');
  const isGeneration = response => response.request().method() === 'POST'
    && h.pathOnly(response.url()).endsWith('/report/GenerateLetters');
  if (mode === 'delete') {
    await s.step('the uploaded template download preserves its original HTML bytes, filename, attachment headers, and CSP', async () => {
      const link = f.row(target).locator(`a[href*="/report/DownloadLetter?reportID=${target.id}"]`);
      const href = await link.getAttribute('href');
      h.assert(href, 'The template row has no DownloadLetter link');
      const headerResponse = await s.context.request.get(new URL(href, f.manager.url()).toString(), { maxRedirects: 0 });
      try {
        h.assert(headerResponse.status() === 200, `Unexpected DownloadLetter status ${headerResponse.status()}`);
        const headers = headerResponse.headers();
        const cd = headers['content-disposition'] || '';
        const nosniff = headers['x-content-type-options'] || '';
        const csp = headers['content-security-policy'] || '';
        h.assert(/^attachment;/i.test(cd) && cd.includes(`filename="letter-template-${target.id}.html"`),
          `Unexpected Content-Disposition: ${cd}`);
        h.assert(nosniff.toLowerCase() === 'nosniff', `Expected X-Content-Type-Options: nosniff, got: ${nosniff}`);
        h.assert(/sandbox/i.test(csp) && /default-src\s+'none'/i.test(csp),
          `Expected sandbox Content-Security-Policy, got: ${csp}`);
      } finally {
        await headerResponse.dispose();
      }
      await f.manager.evaluate(() => {
        window.__cspViolations = 0;
        document.addEventListener('securitypolicyviolation', () => { window.__cspViolations++; });
      });
      const produced = await ui.clickDownloadsOrOpens(f.manager, link,
        { context: s.context, recorder: s.recorder, label: 'letter-template-download' });
      h.assert(produced.kind === 'download', 'The template link did not deliver a download');
      const expectedDownloadName = `letter-template-${target.id}.html`;
      h.assert(produced.download.suggestedFilename() === expectedDownloadName,
        `The download used "${produced.download.suggestedFilename()}" instead of "${expectedDownloadName}"`);
      h.assert(fs.readFileSync(await produced.download.path(), 'utf8') === target.html, 'The template download changed its bytes');
      h.assert(await f.manager.evaluate(() => window.__cspViolations) === 0, 'Manage Letters logged a CSP violation');
    });
    await s.step('uploading refused HTML returns 400, explains the problem, and saves no row', async () => {
      const refusedPath = path.join(__dirname, '..', 'src', 'test', 'resources', 'patient-letter-templates', 'refused', 'script.html');
      const refusedName = `${s.marker}-refused`;
      await f.manager.locator('input[name="reportFile"]').setInputFiles({
        name: 'script.html',
        mimeType: 'text/html',
        buffer: fs.readFileSync(refusedPath),
      });
      await f.manager.locator('input[name="reportName"]').fill(refusedName);
      const isUpload = r => r.request().method() === 'POST' && h.pathOnly(r.url()).endsWith('/report/ManageLetters');
      const [refusedResponse] = await Promise.all([
        f.manager.waitForResponse(isUpload),
        ui.clickAndAwaitReload(f.manager, f.manager.locator('form[action$="/report/ManageLetters"] input[type="submit"]'),
          { label: 'Upload refused script template' }),
      ]);
      h.assert(refusedResponse.status() === 400, `Expected HTTP 400 for refused upload, got ${refusedResponse.status()}`);
      await f.manager.locator('#letterUploadFailed').waitFor({ state: 'visible' });
      const alertText = await f.manager.locator('#letterUploadFailed').innerText();
      h.assert(/script/i.test(alertText), `Expected refusal banner to mention "script", got: ${alertText}`);
      h.assert(s.sql.value(`SELECT COUNT(*) FROM report_letters WHERE report_name=${h.sqlString(refusedName)}`) === '0',
        'Refused upload inserted a report_letters row');
      // Expected 400 validation refusal for this step; keep other HTTP/JS errors enforced by assertStrictPage.
      s.recorder.badResponses = s.recorder.badResponses.filter(entry => !(entry.url === refusedResponse.url()
        && entry.method === 'POST' && entry.status === 400));
      s.recorder.consoleIssues = s.recorder.consoleIssues.filter(entry => !(entry.location?.url === refusedResponse.url()
        && /Failed to load resource: the server responded with a status of 400/.test(entry.text)));
    });
    await s.step('starter template downloads, uploads cleanly, and renders a PDF preview', async () => {
      const starterHref = await f.manager.locator('a[href*="/report/DownloadLetter?starter=true"]').getAttribute('href');
      h.assert(starterHref, 'Manage Letters has no starter template link');
      const starterResp = await s.context.request.get(new URL(starterHref, f.manager.url()).toString(), { maxRedirects: 0 });
      let starterBytes;
      try {
        h.assert(starterResp.status() === 200, `Expected HTTP 200 for starter template, got ${starterResp.status()}`);
        const starterHeaders = starterResp.headers();
        h.assert(/^attachment;/i.test(starterHeaders['content-disposition'] || ''),
          `Expected attachment Content-Disposition for starter, got: ${starterHeaders['content-disposition'] || ''}`);
        h.assert((starterHeaders['x-content-type-options'] || '').toLowerCase() === 'nosniff',
          `Expected nosniff for starter, got: ${starterHeaders['x-content-type-options'] || ''}`);
        const starterCsp = starterHeaders['content-security-policy'] || '';
        h.assert(/sandbox/i.test(starterCsp) && /default-src\s+'none'/i.test(starterCsp),
          `Expected sandbox Content-Security-Policy for starter, got: ${starterCsp}`);
        starterBytes = await starterResp.body();
      } finally {
        await starterResp.dispose();
      }
      const starterName = `${s.marker}-starter`;
      await f.manager.locator('input[name="reportFile"]').setInputFiles({
        name: 'starter-letter.html',
        mimeType: 'text/html',
        buffer: starterBytes,
      });
      await f.manager.locator('input[name="reportName"]').fill(starterName);
      await ui.clickAndAwaitReload(f.manager, f.manager.locator('form[action$="/report/ManageLetters"] input[type="submit"]'),
        { label: 'Upload starter template' });
      await h.assertNotErrorPage(f.manager, 'starter template upload');
      const starterId = s.sql.value(`SELECT ID FROM report_letters WHERE provider_no=${h.sqlString(s.provider)} AND report_name=${h.sqlString(starterName)}`);
      h.assert(/^[1-9]\d*$/.test(starterId), 'Starter upload did not store one template row');
      if (await f.manager.locator('input[name="reportFile"]').count() === 0) {
        await ui.clickAndAwaitReload(f.manager, f.manager.locator('a[href$="/report/ViewManageLetters"]'),
          { label: 'Return to Manage Letters after starter upload' });
      }
      const previewLink = f.row({ id: starterId }).locator(`a[href*="/report/PreviewLetter?reportID=${starterId}"]`);
      h.assert(await previewLink.count() === 1, 'Uploaded starter template lacks a Preview link');
      const previewHref = await previewLink.getAttribute('href');
      const previewResp = await s.context.request.get(new URL(previewHref, f.manager.url()).toString(), { maxRedirects: 0 });
      try {
        h.assert(previewResp.status() === 200, `Expected HTTP 200 from PreviewLetter, got ${previewResp.status()}`);
        h.assert(/application\/pdf/i.test(previewResp.headers()['content-type'] || ''),
          `Expected application/pdf from PreviewLetter, got: ${previewResp.headers()['content-type'] || ''}`);
        const pdfBytes = await previewResp.body();
        h.assert(pdfBytes.subarray(0, 5).toString() === '%PDF-', 'PreviewLetter response did not start with %PDF-');
      } finally {
        await previewResp.dispose();
      }
    });
    await s.step('legacy JRXML rows show Needs replacement without Preview and are refused on generation', async () => {
      const legacyPath = path.join(__dirname, '..', 'src', 'test', 'resources', 'patient-letter-templates', 'legacy', 'java-expression.jrxml');
      const legacyHex = fs.readFileSync(legacyPath).toString('hex');
      const legacyName = `${s.marker}-legacy`;
      const legacyId = s.sql.value(`INSERT INTO report_letters(provider_no,report_name,file_name,report_file,date_time,archive)
        VALUES(${h.sqlString(s.provider)},${h.sqlString(legacyName)},'legacy.jrxml',UNHEX('${legacyHex}'),NOW(),'0');
        SELECT LAST_INSERT_ID()`);
      h.assert(/^[1-9]\d*$/.test(legacyId), 'Legacy JRXML fixture row was not inserted');
      await f.manager.goto(new URL('ViewManageLetters', f.manager.url()).toString(), { waitUntil: 'domcontentloaded' });
      await h.assertNotErrorPage(f.manager, 'Manage Letters with legacy row');
      const legacyRow = f.row({ id: legacyId });
      h.assert(await legacyRow.count() === 1, 'Legacy row is missing from Manage Letters');
      h.assert((await legacyRow.innerText()).includes('Needs replacement'),
        'Legacy row does not show the Needs replacement badge');
      h.assert(await legacyRow.locator(`a[href*="/report/PreviewLetter?reportID=${legacyId}"]`).count() === 0,
        'Legacy row unexpectedly offers a Preview link');
      h.assert(await legacyRow.locator(`a[href*="/report/DownloadLetter?reportID=${legacyId}"]`).count() === 1,
        'Legacy row lacks a Download link');
      await page.reload({ waitUntil: 'domcontentloaded' });
      h.assert(await select.locator(`option[value="${legacyId}"]`).count() === 0,
        'Generate Letters picker unexpectedly offers the legacy JRXML row');
      const csrfToken = await page.locator('input[name="CSRF-TOKEN"]').first().inputValue();
      const genResp = await s.context.request.post(new URL('GenerateLetters', page.url()).toString(), {
        form: { 'CSRF-TOKEN': csrfToken, reportLetter: legacyId, demos: s.patient },
        maxRedirects: 0,
      });
      try {
        h.assert(genResp.status() === 400, `Expected HTTP 400 generating legacy JRXML, got ${genResp.status()}`);
        const genHtml = await genResp.text();
        h.assert(/id="letterGenerationFailed"/.test(genHtml), 'Legacy JRXML refusal did not show #letterGenerationFailed');
      } finally {
        await genResp.dispose();
      }
      h.assert(s.sql.value(`SELECT (SELECT COUNT(*) FROM log_letters WHERE report_id=${legacyId})
        +(SELECT COUNT(*) FROM document WHERE docdesc=${h.sqlString(`${legacyId}-${legacyName}`)})`) === '0',
        'Refused legacy generation wrote clinical records');
    });
    await s.step('Delete archives only its template, removes the manager row and hides it from generation choices', async () => {
      await f.archive(target);
      h.assert(JSON.stringify(states()) === JSON.stringify([[target.id, '1'], [control.id, '0']]), 'Delete changed the wrong template or did not archive it');
      h.assert(await f.row(target).count() === 0 && await f.row(control).count() === 1, 'The manager lost the wrong template');
      h.assert(s.sql.value(`SELECT COUNT(*) FROM report_letters WHERE ID=${target.id}
        AND HEX(report_file)=HEX(${h.sqlString(target.html)})`) === '1', 'Archiving destroyed the retained template bytes');
      await page.reload({ waitUntil: 'domcontentloaded' });
      h.assert(await select.locator(`option[value="${target.id}"]`).count() === 0
        && await select.locator(`option[value="${control.id}"]`).count() === 1, 'The generation picker offers an archived template or lost its control');
    });
    return;
  }
  if (mode === 'stale') {
    await s.step('a template deleted after the generation form opens is visibly refused without clinical writes', async () => {
      await f.archive(target);
      h.assert(await select.inputValue() === target.id, 'The stale form no longer carries its originally selected template');
      const [response] = await Promise.all([page.waitForResponse(isGeneration),
        ui.clickAndAwaitReload(page, button, { label: 'Generate with stale template' })]);
      h.assert(response.status() === 400, `A stale template answered HTTP ${response.status()} instead of 400`);
      await page.locator('#letterGenerationFailed').waitFor({ state: 'visible' });
      h.assert(s.sql.value(`SELECT (SELECT COUNT(*) FROM log_letters WHERE report_id=${target.id})
        +(SELECT COUNT(*) FROM document WHERE docdesc=${h.sqlString(`${target.id}-${target.name}`)})`) === '0',
        'Refused stale-template generation wrote clinical data');
      h.assert(await page.locator('input[name="demos"]').inputValue() === s.patient
        && await page.locator('input[name="demos"]').isChecked(), 'The refusal lost the selected patient');
      // This one application validation response is required by the test. Keep
      // all other HTTP and JavaScript failures visible to the strict recorder.
      s.recorder.badResponses = s.recorder.badResponses.filter(entry => !(entry.url === response.url()
        && entry.method === 'POST' && entry.status === 400));
      s.recorder.consoleIssues = s.recorder.consoleIssues.filter(entry => !(entry.location?.url === response.url()
        && /Failed to load resource: the server responded with a status of 400/.test(entry.text)));
      h.assert(JSON.stringify(states()) === JSON.stringify([[target.id, '1'], [control.id, '0']]), 'Stale generation changed template states');
    });
    return;
  }
  await s.step('Generate with no patient selected shows a validation alert and sends no request', async () => {
    await page.locator('input[name="demos"]').uncheck();
    let writes = 0;
    page.on('request', request => { if (request.method() === 'POST'
      && h.pathOnly(request.url()).endsWith('/report/GenerateLetters')) writes++; });
    const dialogs = await h.withExpectedDialogs(page, () => button.click());
    h.assert(dialogs.length === 1 && dialogs[0].type === 'alert' && /No patients selected/i.test(dialogs[0].text),
      'Empty selection did not show the specific validation alert');
    h.assert(writes === 0, 'Empty selection posted a generation request');
    await page.locator('input[name="demos"]').check();
  });
  await s.step('Generate Letters delivers the selected template PDF and files one patient document and generation log', async () => {
    // Chromium's inline PDF viewer substitutes its HTML shell for response.body().
    // Observe the raw response by forwarding this UI request exactly once, with
    // no retry or redirect, then pass its status, headers and bytes through unchanged.
    let raw;
    const routePattern = '**/report/GenerateLetters';
    await page.route(routePattern, async route => {
      if (route.request().method() !== 'POST') return route.continue();
      const forwarded = await route.fetch({ maxRedirects: 0, maxRetries: 0 });
      try {
        raw = await forwarded.body();
        await route.fulfill({ response: forwarded, body: raw });
      } finally { await forwarded.dispose(); }
    });
    let response;
    try {
      [response] = await Promise.all([page.waitForResponse(isGeneration), button.click()]);
    } finally { await page.unroute(routePattern); }
    h.assert(response.status() === 200 && /application\/pdf/.test(response.headers()['content-type']), 'Generate did not answer with a PDF');
    const form = new URLSearchParams(response.request().postData());
    h.assert(form.get('reportLetter') === target.id && JSON.stringify(form.getAll('demos')) === JSON.stringify([s.patient])
      && form.get('CSRF-TOKEN'), 'Generate submitted another patient/template or omitted CSRF protection');
    h.assert(Buffer.isBuffer(raw), 'The actual Generate POST response was not captured');
    const bytes = raw;
    const text = spawnSync('pdftotext', ['-', '-'], { input: bytes, timeout: 15000 });
    h.assert(bytes.subarray(0, 5).toString() === '%PDF-' && text.status === 0
      && text.stdout.toString().replace(/\s/g, '').includes(`${target.name} patient letter`.replace(/\s/g, '')),
      `The generated PDF does not contain the selected template text: ${JSON.stringify({ head: bytes.subarray(0, 5).toString(), status: text.status, text: text.stdout.toString() })}`);
    await expectValue(s.sql, `SELECT COUNT(*) FROM log_letters WHERE report_id=${target.id}
      AND log=${h.sqlString(s.patient)} AND provider_no=${h.sqlString(s.provider)}`, '1', 'Generate did not record exactly the selected recipient');
    const docs = s.sql.rows(`SELECT d.document_no,d.docfilename FROM document d JOIN ctl_document c ON c.document_no=d.document_no
      WHERE c.module='demographic' AND c.module_id=${s.patient} AND d.docdesc=${h.sqlString(`${target.id}-${target.name}`)}`);
    h.assert(docs.length === 1 && path.basename(docs[0][1]) === docs[0][1], 'Generate did not file exactly one owned patient letter');
    const stored = fs.readFileSync(path.join(f.store, docs[0][1]));
    const storedText = spawnSync('pdftotext', ['-', '-'], { input: stored, timeout: 15000 });
    h.assert(storedText.status === 0 && storedText.stdout.toString().replace(/\s/g, '').includes(target.name), 'The filed patient PDF differs from the generated template');
    h.assert(s.sql.value(`SELECT COUNT(*) FROM log_letters WHERE report_id=${control.id}`) === '0', 'Generate used the unselected control template');
  });
}
const name = process.env.PATIENT_LETTER_ACTION === 'generate' ? 'patient-letter-generation-ui'
  : process.env.PATIENT_LETTER_ACTION === 'stale' ? 'patient-letter-stale-template'
    : process.env.PATIENT_LETTER_ACTION === 'labels' ? 'patient-letter-manager-labels' : 'patient-letter-template-delete';
if (require.main === module) runWorkflow(name, workflow);
module.exports = { workflow };
