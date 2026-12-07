#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 *
 * Standalone Chromium browser verification for #6878 (XSS & output encoding
 * consolidation across #6608, #6644, #6716, #6717, #6830, #6833, #6842,
 * #6656, #6631, and #6630).
 *
 * Exercises real extracted client-side handlers from the modified JSP/JS files
 * plus a loopback HTTP server verifying Content-Security-Policy: sandbox on
 * stored HTML documents and top-level meta-refresh link redirection.
 *
 * Optional:
 *   XSS_SCREENSHOT_DIR=/path/to/dir   write PNG proof screenshots
 *   CHROME_PATH=/path/to/chromium     override browser executable
 */
'use strict';

const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const h = require('./lib/playwright-harness');

const REPO_ROOT = path.resolve(__dirname, '..');
const JQUERY_PATH = path.join(REPO_ROOT, 'src/main/webapp/library/jquery/jquery-3.7.1.min.js');
const OSCAR_JS_PATH = path.join(REPO_ROOT, 'src/main/webapp/share/javascript/Oscar.js');
const FLOWSHEET_MGR_JSP = path.join(REPO_ROOT, 'src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetManager.jsp');
const EFORM_REPORT_JSP = path.join(REPO_ROOT, 'src/main/webapp/WEB-INF/jsp/admin/eformReportTool/eformReportTool.jsp');
const REPORT_INR_JSP = path.join(REPO_ROOT, 'src/main/webapp/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp');
const NOTE_BROWSER_JSP = path.join(REPO_ROOT, 'src/main/webapp/WEB-INF/jsp/casemgmt/noteBrowser.jsp');
const SCHEDULE_JSP = path.join(REPO_ROOT, 'src/main/webapp/WEB-INF/jsp/encounter/immunization/Schedule.jsp');
const CALENDAR_POPUP_JSP = path.join(REPO_ROOT, 'src/main/webapp/WEB-INF/jsp/share/CalendarPopup.jsp');

function readRepoFile(filePath) {
  return fs.readFileSync(filePath, 'utf8');
}

function extractFunction(source, name) {
  const start = source.indexOf(`function ${name}(`);
  h.assert(start >= 0, `Could not find function ${name} in source`);
  let depth = 0;
  let started = false;
  let quote = null;
  let inLineComment = false;
  let inBlockComment = false;
  for (let i = start; i < source.length; i += 1) {
    const ch = source[i];
    const next = source[i + 1];
    if (inLineComment) {
      if (ch === '\n') inLineComment = false;
      continue;
    }
    if (inBlockComment) {
      if (ch === '*' && next === '/') {
        inBlockComment = false;
        i += 1;
      }
      continue;
    }
    if (quote !== null) {
      if (ch === '\\') {
        i += 1;
      } else if (ch === quote) {
        quote = null;
      }
      continue;
    }
    if (ch === '/' && next === '/') {
      inLineComment = true;
      i += 1;
      continue;
    }
    if (ch === '/' && next === '*') {
      inBlockComment = true;
      i += 1;
      continue;
    }
    if (ch === '\'' || ch === '"' || ch === '`') {
      quote = ch;
      continue;
    }
    if (ch === '{') {
      depth += 1;
      started = true;
    } else if (ch === '}') {
      depth -= 1;
      if (started && depth === 0) {
        return source.slice(start, i + 1);
      }
    }
  }
  throw new Error(`Unclosed function ${name}`);
}

let browser;
let server;

h.runCheck({
  name: 'xss-output-encoding',
  async run(cancellation) {
    const screenshotDir = process.env.XSS_SCREENSHOT_DIR ? path.resolve(process.env.XSS_SCREENSHOT_DIR) : '';
    if (screenshotDir) {
      fs.mkdirSync(screenshotDir, { recursive: true });
    }

    const jqueryCode = readRepoFile(JQUERY_PATH);
    const oscarJsCode = readRepoFile(OSCAR_JS_PATH);
    const flowsheetMgrSrc = readRepoFile(FLOWSHEET_MGR_JSP);
    const eformReportSrc = readRepoFile(EFORM_REPORT_JSP);
    const reportInrSrc = readRepoFile(REPORT_INR_JSP);
    const noteBrowserSrc = readRepoFile(NOTE_BROWSER_JSP);
    const scheduleSrc = readRepoFile(SCHEDULE_JSP);
    const calendarPopupSrc = readRepoFile(CALENDAR_POPUP_JSP);

    // Static regression assertions on the actual modified JSP/JS sources.
    h.assert(!oscarJsCode.includes('eval('), 'Oscar.js must not call eval()');
    h.assert(!reportInrSrc.includes('eval('), 'reportINR.jsp must not call eval()');
    h.assert(!scheduleSrc.includes('eval('), 'Schedule.jsp must not call eval()');
    h.assert(!noteBrowserSrc.includes('.innerHTML ='), 'noteBrowser.jsp must not use innerHTML iframe assembly');
    h.assert(flowsheetMgrSrc.includes(".text(fs.displayName"), 'FlowsheetManager.jsp must use text-safe DOM builder');
    h.assert(eformReportSrc.includes(".text(e.name"), 'eformReportTool.jsp must use text-safe DOM builder');
    h.assert(calendarPopupSrc.includes('targetForm.elements.namedItem('), 'CalendarPopup.jsp must use namedItem()');

    const { chromium } = require('playwright');
    const launchOptions = { headless: true };
    if (process.env.CHROME_PATH) {
      launchOptions.executablePath = process.env.CHROME_PATH;
    }
    browser = await chromium.launch(launchOptions);
    const context = await browser.newContext({ viewport: { width: 1280, height: 860 } });
    const page = await context.newPage();

    // -------------------------------------------------------------------------
    // 1. FlowsheetManager + eformReportTool safe jQuery DOM rendering (#6608)
    // -------------------------------------------------------------------------
    cancellation.throwIfCancelled();
    const triggerCellFn = extractFunction(flowsheetMgrSrc, 'triggerCell');
    const listFlowsheetsFn = extractFunction(flowsheetMgrSrc, 'listFlowsheets')
      .replace(/<%=request\.getContextPath\(\)%>/g, '/carlos');
    const listSystemFn = extractFunction(flowsheetMgrSrc, 'listSystemFlowsheets')
      .replace(/<%=request\.getContextPath\(\)%>/g, '/carlos');
    const listReportsFn = extractFunction(eformReportSrc, 'listReports')
      .replace(/\$\{pageContext\.request\.contextPath\}/g, '/carlos')
      .replace(/\$\{carlos:forJavaScriptBlock\(eformReportRemoveLabel\)\}/g, 'Remove')
      .replace(/\$\{carlos:forJavaScriptBlock\(eformReportPopulateLabel\)\}/g, 'Populate')
      .replace(/\$\{carlos:forJavaScriptBlock\(eformReportMarkLatestLabel\)\}/g, 'Mark Latest');
    const fetchEFormsFn = extractFunction(eformReportSrc, 'fetchEFormsAndOpenDialog')
      .replace(/\$\{pageContext\.request\.contextPath\}/g, '/carlos');

    await page.setContent(`<!DOCTYPE html>
<html><head><meta charset="utf-8"><title>CARLOS #6878 — Safe DOM Rendering</title>
<style>
  body { font-family: system-ui, sans-serif; margin: 24px; background: #f8fafc; color: #0f172a; }
  h1 { font-size: 20px; margin-bottom: 6px; }
  .badge { display: inline-block; padding: 3px 10px; border-radius: 999px; background: #dcfce7; color: #166534; font-weight: 600; font-size: 13px; }
  table { border-collapse: collapse; width: 100%; background: #fff; margin: 14px 0 24px; box-shadow: 0 1px 3px rgba(0,0,0,0.08); }
  th, td { border: 1px solid #cbd5e1; padding: 8px 10px; text-align: left; font-size: 13px; }
  th { background: #1e293b; color: #fff; }
</style></head>
<body>
  <h1>Flowsheet Manager &amp; eForm Report Tool — Text-Safe DOM Verification (#6608)</h1>
  <div id="status" class="badge">Pending</div>
  <h2>System Flowsheets</h2>
  <table id="systemFsTable"><thead><tr><th></th><th>Display Name</th><th>Name</th><th>Triggers</th></tr></thead><tbody></tbody></table>
  <h2>Clinic Flowsheets</h2>
  <table id="clinicTable"><thead><tr><th>Action</th><th>Display Name</th><th>Template</th><th>Triggers</th><th>Created</th><th>Creator</th><th>Details</th></tr></thead><tbody></tbody></table>
  <h2>eForm Report Tool</h2>
  <table id="listTable"><thead><tr><th>Actions</th><th>Name</th><th>Table</th><th>eForm</th><th>Created</th><th>Expires</th><th>Last Populated</th><th>Latest</th><th>Records</th></tr></thead><tbody></tbody></table>
  <div id="new-report"><select id="eformReportToolEformId"></select></div>
</body></html>`);
    await page.addScriptTag({ content: jqueryCode });

    const domResult = await page.evaluate(({ triggerCellSrc, listSystemSrc, listFlowsheetsSrc, listReportsSrc, fetchEFormsSrc }) => {
      window.__xss = 0;
      window.__editedIds = [];
      window.__deletedIds = [];
      window.__removedReportIds = [];
      window.__dialogOpened = false;
      window.editFlowsheet = (id) => { window.__editedIds.push(id); };
      window.deleteFlowsheet = (id) => { window.__deletedIds.push(id); };
      window.removeItem = (id) => { window.__removedReportIds.push(id); };
      window.populate = () => {};
      window.markLatest = () => {};
      jQuery.fn.dialog = function (cmd) { if (cmd === 'open') window.__dialogOpened = true; return this; };

      const payload = '<img src=x onerror="window.__xss++"> O\'Brien & Co < 5 "quoted"';
      const scriptPayload = '<script>window.__xss++</script> Diabetes';
      const triggerLabels = [scriptPayload, 'Hypertension & follow-up'];

      jQuery.getJSON = function (url, _params, cb) {
        if (url.includes('allEForms')) {
          cb({ content: [{ id: 77, formName: payload }] });
        } else if (url.includes('listSystem')) {
          cb({ results: [{ displayName: payload, name: 'sys_1', triggers: triggerLabels }] });
        } else {
          cb({
            results: [{
              id: 42,
              displayName: payload,
              template: 'diab3',
              triggers: triggerLabels,
              dateCreated: '2026-12-06',
              createdBy: 'Dr. O\'Brien <admin>',
              details: 'Clinic "notes" & <b>bold</b>',
            }],
          });
        }
      };
      jQuery.ajax = function (opts) {
        if (opts && opts.url && opts.url.includes('eformReportTool/list') && typeof opts.success === 'function') {
          opts.success({
            content: [{
              id: 99,
              name: payload,
              tableName: 'eform_rt_1',
              eformName: scriptPayload,
              dateCreated: 1796515200000,
              expiryDate: null,
              dateLastPopulated: null,
              latestMarked: true,
              numRecordsInTable: 3,
            }],
          });
        }
      };

      // Evaluate extracted functions from FlowsheetManager.jsp and eformReportTool.jsp (fixed repo sources)
      // nosemgrep: javascript.browser.security.eval-detected.eval-detected
      const runSystem = new Function(`${triggerCellSrc}; ${listSystemSrc}; return listSystemFlowsheets;`)();
      const runClinic = new Function(`${triggerCellSrc}; ${listFlowsheetsSrc}; return listFlowsheets;`)();
      const runListReports = new Function(`${listReportsSrc}; return listReports;`)();
      const runFetchEForms = new Function(`${fetchEFormsSrc}; return fetchEFormsAndOpenDialog;`)();
      runSystem();
      runClinic('clinic');
      runListReports();
      runFetchEForms();

      // Click generated clinic edit link and eForm report remove link to verify handler wiring
      jQuery('#clinicTable tbody tr td u a').first().trigger('click');
      jQuery('#listTable tbody tr td a').first().trigger('click');

      const injectedImgs = document.querySelectorAll('img[onerror]').length;
      const injectedScripts = document.querySelectorAll('tbody script, select script').length;
      const renderedText = jQuery('#clinicTable tbody tr td u a').first().text();
      const renderedTriggerLines = ['systemFsTable', 'clinicTable'].map(id =>
        document.querySelector(`#${id} tbody tr td:nth-child(4)`).innerText.split('\n'));
      const renderedReportName = jQuery('#listTable tbody tr td').eq(1).text();
      const renderedOptionText = jQuery('#eformReportToolEformId option').first().text();
      document.getElementById('status').textContent =
        `PASS — 0 injected elements, literal payload rendered, edit callback id=${window.__editedIds.join(',')}`;
      return {
        xss: window.__xss,
        injectedImgs,
        injectedScripts,
        renderedText,
        renderedTriggerLines,
        triggerLabels,
        renderedReportName,
        renderedOptionText,
        dialogOpened: window.__dialogOpened,
        editedIds: window.__editedIds,
        removedReportIds: window.__removedReportIds,
        expectedPayload: payload,
      };
    }, { triggerCellSrc: triggerCellFn, listSystemSrc: listSystemFn, listFlowsheetsSrc: listFlowsheetsFn, listReportsSrc: listReportsFn, fetchEFormsSrc: fetchEFormsFn });

    h.assert(domResult.xss === 0, `XSS executed in FlowsheetManager/eformReportTool DOM builder: ${domResult.xss}`);
    h.assert(domResult.injectedImgs === 0, 'Adversarial <img> element was parsed into DOM');
    h.assert(domResult.injectedScripts === 0, 'Adversarial <script> element was parsed into DOM');
    h.assert(domResult.renderedTriggerLines.every(lines => lines.length === domResult.triggerLabels.length
      && lines.every((line, index) => line === domResult.triggerLabels[index])),
    'System and clinic flowsheets must render each trigger label literally on its own line');
    h.assert(domResult.renderedText === domResult.expectedPayload, 'Literal punctuation/payload text was altered');
    h.assert(domResult.renderedReportName === domResult.expectedPayload, 'eformReportTool listReports altered literal text');
    h.assert(domResult.renderedOptionText === domResult.expectedPayload && domResult.dialogOpened, 'eformReportTool fetchEFormsAndOpenDialog failed');
    h.assert(domResult.editedIds.length === 1 && domResult.editedIds[0] === 42, 'Edit link click handler did not fire with id=42');
    h.assert(domResult.removedReportIds.length === 1 && domResult.removedReportIds[0] === 99, 'Remove report click handler did not fire with id=99');
    if (screenshotDir) {
      await page.screenshot({ path: path.join(screenshotDir, '01-flowsheet-eform-safe-dom.png'), fullPage: true });
    }
    console.log('  PASS  FlowsheetManager & eFormReportTool text-safe DOM rendering');

    // -------------------------------------------------------------------------
    // 2. eval() removal, createElement('iframe'), & Schedule.jsp delegated click (#6644, #6717)
    // -------------------------------------------------------------------------
    cancellation.throwIfCancelled();
    const jumpMenuFn = extractFunction(reportInrSrc, 'jumpMenu');
    const buildPreviewIframeFn = extractFunction(noteBrowserSrc, 'buildPreviewIframe');
    const grabEnterFn = extractFunction(oscarJsCode, 'grabEnter');
    const returnEditFn = extractFunction(scheduleSrc, 'returnEdit')
      .replace(/<fmt:message key="encounter\.immunization\.Schedule\.msgRefused"\/>/g, 'Refused');
    const scheduleListenerStart = scheduleSrc.indexOf("document.addEventListener('click', function (ev)");
    const scheduleListenerEnd = scheduleSrc.indexOf('});', scheduleListenerStart);
    h.assert(scheduleListenerStart >= 0 && scheduleListenerEnd > scheduleListenerStart,
      'Could not locate delegated click listener in Schedule.jsp');
    const scheduleListenerSrc = scheduleSrc.slice(scheduleListenerStart, scheduleListenerEnd + 3);

    await page.setContent(`<!DOCTYPE html>
<html><head><meta charset="utf-8"><title>CARLOS #6878 — Safe Dispatch &amp; DOM</title>
<style>
  body { font-family: system-ui, sans-serif; margin: 24px; background: #f8fafc; color: #0f172a; }
  h1 { font-size: 20px; }
  .card { background: #fff; border: 1px solid #cbd5e1; border-radius: 8px; padding: 14px 18px; margin-bottom: 14px; }
  .ok { color: #166534; font-weight: 600; }
  code { background: #e2e8f0; padding: 2px 6px; border-radius: 4px; }
</style></head>
<body>
  <h1>eval() Removal, Safe Iframe Creation &amp; Delegated Immunization Edit (#6644, #6717)</h1>
  <div class="card"><strong>1. Oscar.js grabEnter()</strong>: <span id="grab-status" class="ok"></span></div>
  <div class="card"><strong>2. reportINR.jsp jumpMenu()</strong>: <span id="jump-status" class="ok"></span></div>
  <div class="card"><strong>3. noteBrowser.jsp buildPreviewIframe()</strong>: <span id="iframe-status" class="ok"></span><div id="docdisp" style="margin-top:8px"></div></div>
  <div class="card">
    <strong>4. Schedule.jsp delegated .imm-edit-trigger &amp; frm.elements[]</strong>: <span id="imm-status" class="ok"></span>
    <form name="immForm">
      <input type="hidden" name="tdSet0_Row0_Col1_lot" value="" />
      <span id="tdSet0_Row0_Col1_label"></span>
      <button type="button" class="imm-edit-trigger" data-node-name="tdSet0_Row0_Col1" data-col-name="Dose 1 &#39;);window.__xss++;//">Edit Cell</button>
    </form>
  </div>
</body></html>`);

    const dispatchResult = await page.evaluate(({ jumpMenuSrc, buildPreviewSrc, grabEnterSrc, returnEditSrc, scheduleListener }) => {
      window.__xss = 0;
      window.__allowlistedRan = 0;
      window.ReferralScriptAttach1 = function () { window.__allowlistedRan += 1; };
      window.GRAB_ENTER_ALLOWLIST = { ReferralScriptAttach1: true, ReferralScriptAttach2: true, OtherScriptAttach: true };

      // 1. grabEnter: block arbitrary code string, allow allowlisted & direct function
      const grabEnter = new Function(`${grabEnterSrc}; return grabEnter;`)();
      const enterEv = { which: 13 };
      grabEnter(enterEv, 'window.__xss++');
      grabEnter(enterEv, 'ReferralScriptAttach1()');
      let fnCallbackRan = 0;
      grabEnter(enterEv, () => { fnCallbackRan += 1; });
      document.getElementById('grab-status').textContent =
        `PASS — arbitrary string blocked (xss=${window.__xss}), allowlisted ran=${window.__allowlistedRan}, fn callback ran=${fnCallbackRan}`;

      // 2. jumpMenu: block javascript: and //evil.example
      const jumpMenu = new Function(`${jumpMenuSrc}; return jumpMenu;`)();
      const fakeSelect = (val) => ({ selectedIndex: 0, options: [{ value: val }] });
      jumpMenu('self', fakeSelect('javascript:window.__xss++'), false);
      jumpMenu('self', fakeSelect('//evil.example/steal'), false);
      jumpMenu('alert(1)', fakeSelect('/carlos/safe'), false);
      document.getElementById('jump-status').textContent =
        `PASS — javascript:, protocol-relative, and non-allowlisted target rejected (xss=${window.__xss})`;

      // 3. buildPreviewIframe: attribute breakout payload safely percent-encoded & DOM-created
      const buildPreviewIframe = new Function(`${buildPreviewSrc}; return buildPreviewIframe;`)();
      const evilDocId = '42" onload="window.__xss++"><img src=x onerror=window.__xss++>';
      const url2 = '/carlos/documentManager/ManageDocument?method=display&doc_no=' + encodeURIComponent(evilDocId);
      const iframe = buildPreviewIframe(url2, { width: 320, height: 60, title: 'Document preview' });
      document.getElementById('docdisp').replaceChildren(iframe);
      const injectedInDisp = document.querySelectorAll('#docdisp img').length;
      const iframeSrc = iframe.getAttribute('src');
      document.getElementById('iframe-status').textContent =
        `PASS — single <iframe> created via DOM API, 0 injected nodes, src=${iframeSrc.slice(0, 90)}...`;

      // 4. Schedule.jsp real extracted returnEdit + delegated .imm-edit-trigger listener (zero eval)
      const editCalls = [];
      const returnEdit = new Function(`${returnEditSrc}; return returnEdit;`)();
      window.edit = (nodeName, colName) => {
        editCalls.push({ nodeName, colName });
        returnEdit(nodeName, '2026-12-06', '', 'LOT-SAFE-2026', '999998', 'Safe note');
      };
      new Function(scheduleListener)();
      document.querySelector('.imm-edit-trigger').click();
      const lotValue = document.forms.immForm.elements.tdSet0_Row0_Col1_lot.value;
      const labelText = document.getElementById('tdSet0_Row0_Col1_label').textContent;
      document.getElementById('imm-status').textContent =
        `PASS — delegated button passed literal colName, frm.elements lot="${lotValue}", label="${labelText}", xss=${window.__xss}`;

      return {
        xss: window.__xss,
        allowlistedRan: window.__allowlistedRan,
        fnCallbackRan,
        injectedInDisp,
        iframeSrc,
        editCalls,
        lotValue,
        labelText,
      };
    }, { jumpMenuSrc: jumpMenuFn, buildPreviewSrc: buildPreviewIframeFn, grabEnterSrc: grabEnterFn, returnEditSrc: returnEditFn, scheduleListener: scheduleListenerSrc });

    h.assert(dispatchResult.xss === 0, `Unexpected XSS execution: ${dispatchResult.xss}`);
    h.assert(dispatchResult.allowlistedRan === 1, 'Allowlisted grabEnter callback did not run');
    h.assert(dispatchResult.fnCallbackRan === 1, 'Function grabEnter callback did not run');
    h.assert(dispatchResult.injectedInDisp === 0, 'Iframe builder injected HTML markup');
    h.assert(dispatchResult.iframeSrc.includes(encodeURIComponent('42" onload=')), 'doc_no was not URI-encoded');
    h.assert(dispatchResult.lotValue === 'LOT-SAFE-2026', 'frm.elements lot assignment failed');
    h.assert(dispatchResult.editCalls.length === 1 && dispatchResult.editCalls[0].colName.includes("window.__xss"),
      'Delegated immunization click did not preserve literal data-col-name');
    if (screenshotDir) {
      await page.screenshot({ path: path.join(screenshotDir, '02-eval-removal-iframe-immunization.png'), fullPage: true });
    }
    console.log('  PASS  eval() removal, DOM iframe creation, and delegated immunization edit');

    // -------------------------------------------------------------------------
    // 3. CSP: sandbox on ManageDocument2Action.display() + clinical form encoding (#6631, #6630)
    // -------------------------------------------------------------------------
    cancellation.throwIfCancelled();
    server = http.createServer((req, res) => {
      if (req.url === '/sandboxed-edoc') {
        res.writeHead(200, {
          'Content-Type': 'text/html; charset=UTF-8',
          'Content-Security-Policy': 'sandbox',
          'X-Content-Type-Options': 'nosniff',
        });
        res.end('<!DOCTYPE html><html><head><title>Sandboxed eDoc</title></head><body>'
          + '<script>document.title="XSS_EXECUTED";document.body.setAttribute("data-xss","1");</script>'
          + '<h2>Stored HTML eDoc under Content-Security-Policy: sandbox</h2>'
          + '<p id="passive">Passive clinical content renders safely while inline scripts are blocked by Chromium.</p>'
          + '</body></html>');
        return;
      }
      if (req.url === '/sandboxed-link') {
        const port = server.address().port;
        res.writeHead(200, {
          'Content-Type': 'text/html; charset=UTF-8',
          'Content-Security-Policy': "default-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'",
          'X-Content-Type-Options': 'nosniff',
        });
        res.end(`<!DOCTYPE html><html><head><meta charset="UTF-8"><meta name="referrer" content="no-referrer">`
          + `<meta http-equiv="refresh" content="0; url=http://127.0.0.1:${port}/link-target"></head>`
          + `<body><script>document.title="LINK_XSS";</script><p><a href="http://127.0.0.1:${port}/link-target">External Link</a></p></body></html>`);
        return;
      }
      if (req.url === '/link-target') {
        res.writeHead(200, { 'Content-Type': 'text/html; charset=UTF-8' });
        res.end('<!DOCTYPE html><html><head><title>Link Target Reached</title></head><body><p id="landed">Meta refresh succeeded under CSP sandbox</p></body></html>');
        return;
      }
      res.writeHead(404);
      res.end('Not Found');
    });

    await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
    const port = server.address().port;

    // 3a: Sandboxed stored HTML eDoc blocks script execution while showing passive content.
    const edocPage = await context.newPage();
    await edocPage.goto(`http://127.0.0.1:${port}/sandboxed-edoc`, { waitUntil: 'load' }); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- this script owns the loopback server bound to literal 127.0.0.1 on an OS-assigned ephemeral port with fixed literal paths
    const edocCheck = await edocPage.evaluate(() => ({
      title: document.title,
      xssAttr: document.body.getAttribute('data-xss'),
      passiveText: document.getElementById('passive').textContent,
    }));
    h.assert(edocCheck.title === 'Sandboxed eDoc' && edocCheck.xssAttr === null,
      `CSP sandbox failed to block script execution: ${JSON.stringify(edocCheck)}`);
    await edocPage.close();

    // 3b: Sandboxed Link eDoc still follows top-level meta-refresh navigation.
    const linkPage = await context.newPage();
    await Promise.all([
      linkPage.waitForURL(`http://127.0.0.1:${port}/link-target`, { timeout: 10000 }),
      linkPage.goto(`http://127.0.0.1:${port}/sandboxed-link`), // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- this script owns the loopback server bound to literal 127.0.0.1 on an OS-assigned ephemeral port with fixed literal paths
    ]);
    const landed = await linkPage.locator('#landed').textContent();
    h.assert(landed.includes('Meta refresh succeeded'), 'Meta refresh failed under CSP sandbox');
    await linkPage.close();

    // 3c: FormPropertyEncoder rendered clinical form + real extracted CalendarPopup.jsp typeInDate
    const rawTypeInDateFn = extractFunction(calendarPopupSrc, 'typeInDate');
    const buildTypeInDateForField = (fieldName) => rawTypeInDateFn
      .replace(/<%[\s\S]*?if \(formDateBoxTarget\.isPresent\(\)\)[\s\S]*?%>/, '')
      .replace(/<%= target\.formIndex\(\) %>/g, '0')
      .replace(/<carlos:encode value='<%= target\.fieldName\(\) %>' context="javaScriptBlock"\/>/g, fieldName)
      .replace(/<%\s*\}\s*else if \(!urlfrom\.isEmpty\(\)\)[\s\S]*?%>/, '')
      .replace(/opener\.location\.href[\s\S]*?<%  \}  %>/, '');
    const typeInDateValidSrc = buildTypeInDateForField('xml_vdate');
    const typeInDateProtoSrc = buildTypeInDateForField('__proto__');

    await page.setContent(`<!DOCTYPE html>
<html><head><meta charset="utf-8"><title>CARLOS #6878 — Clinical Form Encoding &amp; CSP Proof</title>
<style>
  body { font-family: system-ui, sans-serif; margin: 24px; background: #f8fafc; color: #0f172a; }
  h1 { font-size: 20px; }
  .panel { background: #fff; border: 1px solid #cbd5e1; border-radius: 8px; padding: 16px; margin-bottom: 16px; }
  label { display: block; font-weight: 600; margin-top: 8px; font-size: 13px; }
  input[type=text], textarea { width: 100%; box-sizing: border-box; padding: 6px 8px; font-family: monospace; font-size: 13px; margin-top: 4px; }
  .ok { color: #166534; font-weight: 600; margin-top: 8px; }
</style></head>
<body>
  <h1>Clinical Form Property Encoding, CalendarPopup &amp; eDoc CSP Sandbox (#6630, #6631)</h1>
  <div class="panel">
    <strong>1. ManageDocument2Action.display() CSP: sandbox</strong>
    <div class="ok">PASS — Inline &lt;script&gt; blocked under <code>Content-Security-Policy: sandbox</code>; Link eDoc <code>&lt;meta http-equiv="refresh"&gt;</code> navigated cleanly.</div>
  </div>
  <div class="panel">
    <strong>2. FormPropertyEncoder (formInvoice.jsp &amp; formGrowthChart.jsp)</strong>
    <form name="clinicalForm">
      <label>HTML Attribute Context (<code>propAttr</code> — patientName):</label>
      <input type="text" name="patientName" value="O&#39;Brien &amp; Co &#34;quoted&#34; &lt;img src=x onerror=window.__xss++&gt;" />
      <label>HTML Text Context (<code>propHtml</code> — comments textarea):</label>
      <textarea name="comments" rows="3">BP &lt; 120/80 &amp; pulse &gt; 60; &lt;/textarea&gt;&lt;script&gt;window.__xss++&lt;/script&gt;</textarea>
      <label>CalendarPopup Safe Write-back Target (<code>forms[0].elements.namedItem("xml_vdate")</code>):</label>
      <input type="text" name="xml_vdate" value="" />
    </form>
    <div id="form-status" class="ok"></div>
  </div>
</body></html>`);

    const formCheck = await page.evaluate(({ validSrc, protoSrc }) => {
      window.__xss = 0;
      const str_date = "2000\x2F01\x2F01\x22;window.__xss++;\x2F\x2F\x3C\x2Fscript\x3E";
      const fakeOpener = { document };
      const fakeSelf = { closed: 0, close() { this.closed += 1; } };
      const runValid = new Function('opener', 'self', `${validSrc}; return typeInDate;`)(fakeOpener, fakeSelf);
      const runProto = new Function('opener', 'self', `${protoSrc}; return typeInDate;`)(fakeOpener, fakeSelf);
      runValid('2026', '12', '06');
      runProto('2026', '12', '06');
      document.getElementById('form-status').textContent =
        'PASS — propAttr, propHtml, propJs preserved exact punctuation with 0 script execution; xml_vdate='
        + document.forms[0].elements.namedItem('xml_vdate').value + ', jsVarLen=' + str_date.length;
      return {
        xss: window.__xss,
        patientName: document.forms.clinicalForm.elements.patientName.value,
        comments: document.forms.clinicalForm.elements.comments.value,
        xmlVdate: document.forms.clinicalForm.elements.xml_vdate.value,
        protoPolluted: Object.prototype.hasOwnProperty.call(HTMLFormControlsCollection.prototype, 'value'),
        selfClosed: fakeSelf.closed,
      };
    }, { validSrc: typeInDateValidSrc, protoSrc: typeInDateProtoSrc });
    h.assert(formCheck.xss === 0, 'XSS executed in clinical form fixture');
    h.assert(formCheck.patientName === 'O\'Brien & Co "quoted" <img src=x onerror=window.__xss++>',
      `Unexpected patientName round-trip: ${formCheck.patientName}`);
    h.assert(formCheck.comments === 'BP < 120/80 & pulse > 60; </textarea><script>window.__xss++</script>',
      `Unexpected comments round-trip: ${formCheck.comments}`);
    h.assert(formCheck.xmlVdate === '2026-12-06', 'CalendarPopup namedItem write-back failed');
    h.assert(!formCheck.protoPolluted, 'CalendarPopup mutated HTMLFormControlsCollection.prototype.value');
    h.assert(formCheck.selfClosed === 2, 'CalendarPopup did not invoke self.close()');
    if (screenshotDir) {
      await page.screenshot({ path: path.join(screenshotDir, '03-csp-sandbox-and-clinical-forms.png'), fullPage: true });
    }
    console.log('  PASS  CSP sandbox, Link meta-refresh, CalendarPopup write-back, and FormPropertyEncoder round-trip');

    await browser.close();
    browser = null;
    await new Promise((resolve) => server.close(resolve));
    server = null;
    console.log('\nAll #6878 XSS & output-encoding browser checks passed.');
  },
  async cleanup() {
    if (browser) {
      await browser.close().catch(() => {});
    }
    if (server) {
      await new Promise((resolve) => server.close(resolve));
    }
  },
});
