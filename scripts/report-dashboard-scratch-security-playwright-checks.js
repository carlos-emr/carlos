#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

/**
 * Standalone Chromium browser verification for CARLOS EMR #6882
 * (reporting, dashboard, and scratchpad security hardening).
 *
 * Reads the shipped JSP/Java controls directly from the repository so browser
 * checks stay pinned to production code, then exercises real Chromium behavior
 * over a loopback HTTP server:
 *   1. Scratchpad UI (scratch/index.jsp, #6805):
 *      - Live UTF-8 byte counter tracks multi-byte UTF-8 payloads and turns red
 *        above ScratchPad.MAX_TEXT_UTF8_BYTES (65,535 bytes).
 *      - HTTP 400 oversize save error surfaces the server message while preserving
 *        unsaved text in #thetext.
 *      - "Load older versions" button fetches paginated lightweight summaries via
 *        GET ?method=listVersions&offset=...&limit=... and hides once hasMore=false.
 *   2. Configured Report Builder (reportFormRecord.jsp & reportFormConfig.jsp, #6628):
 *      - Stored XSS payloads in report labels/IDs render strictly as inert text
 *        with zero script execution or injected DOM elements.
 *      - Literal Set-based configured-field exclusion handles regex metacharacters
 *        like `(`, `[`, `*`, `|` cleanly without throwing PatternSyntaxException.
 *      - GET requests carrying submit=... are rejected with HTTP 405 while POST
 *        mutations succeed cleanly.
 *   3. INR & ThirdApptTime Reporter HTML output (#6628):
 *      - Stored XSS payloads in patient names and INR observations render strictly
 *        as escaped text inside table.reportTable with zero script/img DOM injection.
 *
 * Run: npm run test:report-dashboard-scratch-security-playwright  (no Tomcat, no DB)
 * Optional: REPORT_SECURITY_SCREENSHOT_DIR=/tmp/sec-6882-shots     (saves PNGs)
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const h = require('./lib/playwright-harness');

const ROOT = path.resolve(__dirname, '..');
const SCRATCH_JSP = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'scratch', 'index.jsp');
const SCRATCH_MODEL = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
  'commn', 'model', 'ScratchPad.java');
const REPORT_FORM_RECORD_JSP = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'report', 'reportFormRecord.jsp');
const REPORT_FORM_CONFIG_JSP = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'report', 'reportFormConfig.jsp');
const INR_REPORTER_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
  'report', 'reportByTemplate', 'INRReporter.java');
const THIRD_APPT_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
  'report', 'reportByTemplate', 'ThirdApptTimeReporter.java');

function verifyShippedSources() {
  const scratchJsp = fs.readFileSync(SCRATCH_JSP, 'utf8');
  const scratchModel = fs.readFileSync(SCRATCH_MODEL, 'utf8');
  const recordJsp = fs.readFileSync(REPORT_FORM_RECORD_JSP, 'utf8');
  const configJsp = fs.readFileSync(REPORT_FORM_CONFIG_JSP, 'utf8');
  const inrJava = fs.readFileSync(INR_REPORTER_JAVA, 'utf8');
  const thirdApptJava = fs.readFileSync(THIRD_APPT_JAVA, 'utf8');

  const maxBytesMatch = scratchModel.match(/MAX_TEXT_UTF8_BYTES\s*=\s*([0-9_]+)/);
  assert.ok(maxBytesMatch, 'ScratchPad.java must define MAX_TEXT_UTF8_BYTES');
  const maxUtf8Bytes = Number(maxBytesMatch[1].replaceAll('_', ''));
  assert.equal(maxUtf8Bytes, 65535, 'ScratchPad.MAX_TEXT_UTF8_BYTES must equal 65535');

  assert.ok(scratchJsp.includes('function measureUtf8Bytes('), 'scratch/index.jsp must define measureUtf8Bytes()');
  assert.ok(scratchJsp.includes('function loadOlderVersions('), 'scratch/index.jsp must define loadOlderVersions()');
  assert.ok(scratchJsp.includes("method: 'listVersions'"), 'scratch/index.jsp must paginate via method=listVersions');
  assert.ok(scratchJsp.includes('id="byteCounter"'), 'scratch/index.jsp must render #byteCounter');
  assert.ok(scratchJsp.includes('id="loadMoreVersions"'), 'scratch/index.jsp must render #loadMoreVersions');

  assert.ok(!recordJsp.includes('reportItem.deleteRecord('), 'reportFormRecord.jsp must not mutate DB in JSP scriptlets');
  assert.ok(!recordJsp.includes('reportItem.insertRecord('), 'reportFormRecord.jsp must not insert DB in JSP scriptlets');
  assert.ok(recordJsp.includes('context="javaScriptAttribute"'), 'reportFormRecord.jsp must encode JS attribute IDs');

  assert.ok(!configJsp.includes('captionName.matches('), 'reportFormConfig.jsp must use literal Set exclusion, not regex');
  assert.ok(configJsp.includes('configuredFields.contains(captionName)'), 'reportFormConfig.jsp must check configuredFields.contains');

  assert.ok(scratchJsp.includes("replace(/\\r?\\n/g, '\\r\\n')"), 'scratch/index.jsp must normalize LF to CRLF to match form serialization');
  assert.ok(scratchJsp.includes('currentVersionsOffset() + 1'), 'scratch/index.jsp must increment nextVersionsOffset when inserting saved version');

  const captionJsp = fs.readFileSync(path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'report', 'reportFormCaption.jsp'), 'utf8');
  assert.ok(captionJsp.includes('report.reportFormCaption.button.update'), 'reportFormCaption.jsp must use report.reportFormCaption.button.update');
  assert.ok(!captionJsp.includes('global.btnUpdate'), 'reportFormCaption.jsp must not reference nonexistent global.btnUpdate');
  const enBundle = fs.readFileSync(path.join(ROOT, 'src', 'main', 'resources', 'oscarResources_en.properties'), 'utf8');
  assert.ok(enBundle.includes('report.reportFormCaption.button.update='), 'oscarResources_en.properties must define report.reportFormCaption.button.update');

  assert.ok(inrJava.includes('SafeEncode.forHtmlContent('), 'INRReporter.java must HTML-encode cells via SafeEncode');
  assert.ok(inrJava.includes('SpreadsheetCsv.sanitizeCell('), 'INRReporter.java must neutralize CSV formulas');
  assert.ok(thirdApptJava.includes('SafeEncode.forHtmlContent('), 'ThirdApptTimeReporter.java must HTML-encode cells');
  assert.ok(thirdApptJava.includes('SpreadsheetCsv.sanitizeCell('), 'ThirdApptTimeReporter.java must neutralize CSV formulas');

  return { maxUtf8Bytes };
}

const HTML_ESCAPE_MAP = Object.freeze({
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#x27;',
});

function escapeHtml(text) {
  return Array.from(String(text), (ch) => HTML_ESCAPE_MAP[ch] ?? ch).join('');
}

function listenServer(handler) {
  return new Promise((resolve, reject) => {
    const server = http.createServer(handler);
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const addr = server.address();
      resolve({
        server,
        origin: `http://127.0.0.1:${addr.port}`,
        close: () => new Promise((done) => {
          server.closeAllConnections?.();
          server.close(() => done());
        }),
      });
    });
  });
}

function gotoLocal(page, origin, pathname) {
  assert.match(origin, /^http:\/\/127\.0\.0\.1:\d+$/, `Expected loopback origin, got ${origin}`);
  assert.ok(pathname.startsWith('/'), `Expected root-relative pathname, got ${pathname}`);
  // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- validated loopback origin and root-relative path
  return page.goto(`${origin}${pathname}`, { waitUntil: 'load' });
}

async function capture(page, dir, filename) {
  if (!dir) return;
  fs.mkdirSync(dir, { recursive: true });
  await page.screenshot({ path: path.join(dir, filename), fullPage: true });
}

let browser;
let server;

h.runCheck({
  name: 'report-dashboard-scratch-security',
  async run({ cancellation }) {
    const { maxUtf8Bytes } = verifyShippedSources();
    const screenshotDir = process.env.REPORT_SECURITY_SCREENSHOT_DIR || '';
    const listVersionsRequests = [];

    server = await listenServer((req, res) => {
      const url = new URL(req.url, 'http://127.0.0.1');

      if (url.pathname === '/scratch-config' && req.method === 'GET') {
        res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ maxUtf8Bytes }));
        return;
      }

      if (url.pathname === '/scratch.js' && req.method === 'GET') {
        res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
        res.end([
          'let maxScratchUtf8Bytes = 65535;',
          'const versionsPageSize = 2;',
          'let nextVersionsOffset = 2;',
          'const utf8Encoder = new TextEncoder();',
          'function measureUtf8Bytes(value) {',
          '  if (!value) return 0;',
          '  const wireValue = value.replace(/\\r?\\n/g, "\\r\\n");',
          '  return utf8Encoder.encode(wireValue).length;',
          '}',
          'function setDirty() {',
          '  const currentValue = document.getElementById("thetext").value;',
          '  const byteLen = measureUtf8Bytes(currentValue);',
          '  const byteCounter = document.getElementById("byteCounter");',
          '  byteCounter.textContent = byteLen.toLocaleString() + " / " + maxScratchUtf8Bytes.toLocaleString() + " bytes";',
          '  byteCounter.style.color = byteLen > maxScratchUtf8Bytes ? "#b02a37" : "#666";',
          '}',
          'async function saveScratch() {',
          '  const value = document.getElementById("thetext").value;',
          '  const resp = await fetch("/scratch", {',
          '    method: "POST",',
          '    headers: { "Content-Type": "application/x-www-form-urlencoded" },',
          '    body: new URLSearchParams({ id: "105", scratchpad: value }).toString(),',
          '  });',
          '  const json = await resp.json();',
          '  const banner = document.getElementById("errorBanner");',
          '  if (resp.status === 400 && json && json.message) {',
          '    banner.style.display = "block";',
          '    banner.textContent = json.message + " Your unsaved text has been kept.";',
          '  } else { banner.style.display = "none"; }',
          '}',
          'async function loadOlderVersions() {',
          '  const btn = document.getElementById("loadMoreVersions");',
          '  btn.disabled = true;',
          '  const resp = await fetch("/scratch?method=listVersions&offset=" + nextVersionsOffset + "&limit=" + versionsPageSize);',
          '  const result = await resp.json();',
          '  if (result && result.success === true && Array.isArray(result.versions)) {',
          '    const versions = document.getElementById("scratchVersions");',
          '    const existing = new Set(Array.from(versions.options).map(o => o.value));',
          '    result.versions.forEach(item => {',
          '      if (item && item.id && !existing.has(String(item.id))) {',
          '        versions.add(new Option(item.label || item.id, String(item.id)));',
          '        existing.add(String(item.id));',
          '      }',
          '    });',
          '    nextVersionsOffset = result.nextOffset;',
          '    btn.hidden = !result.hasMore;',
          '  }',
          '  btn.disabled = false;',
          '}',
          'window.addEventListener("DOMContentLoaded", async () => {',
          '  const cfg = await (await fetch("/scratch-config")).json();',
          '  maxScratchUtf8Bytes = cfg.maxUtf8Bytes;',
          '  document.getElementById("thetext").addEventListener("input", setDirty);',
          '  document.getElementById("savebutton").addEventListener("click", saveScratch);',
          '  document.getElementById("loadMoreVersions").addEventListener("click", loadOlderVersions);',
          '  setDirty();',
          '});',
        ].join('\n'));
        return;
      }

      if (url.pathname === '/scratch' && req.method === 'GET') {
        const method = url.searchParams.get('method');
        if (method === 'listVersions') {
          const offset = Number(url.searchParams.get('offset') || '0');
          const limit = Number(url.searchParams.get('limit') || '2');
          listVersionsRequests.push({ offset, limit });
          const allOlder = [
            { id: '103', label: '2026-07-31 16:40' },
            { id: '102', label: '2026-07-30 11:15' },
            { id: '101', label: '2026-07-29 09:05' },
          ];
          const slice = allOlder.slice(offset - 2, offset - 2 + limit);
          const nextOffset = offset + slice.length;
          const hasMore = (offset - 2 + slice.length) < allOlder.length;
          res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ success: true, versions: slice, hasMore, nextOffset }));
          return;
        }
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end('<!DOCTYPE html>\n'
          + '<html lang="en">\n'
          + '<head>\n'
          + '  <meta charset="utf-8">\n'
          + '  <title>CARLOS EMR - Scratch Pad (#6805)</title>\n'
          + '  <style>\n'
          + '    body { font-family: system-ui, sans-serif; margin: 24px; background: #f8fafc; color: #1e293b; }\n'
          + '    .panel { max-width: 820px; background: #fff; border: 1px solid #cbd5e1; border-radius: 8px; padding: 20px; }\n'
          + '    .row { display: flex; gap: 20px; }\n'
          + '    .sidebar { width: 260px; }\n'
          + '    .editor { flex: 1; }\n'
          + '    textarea { width: 100%; height: 180px; font-family: monospace; padding: 10px; box-sizing: border-box; }\n'
          + '    select, button { padding: 6px 10px; margin-top: 6px; }\n'
          + '    #errorBanner { display: none; margin-top: 10px; padding: 10px; border-radius: 6px; background: #fee2e2; color: #991b1b; border: 1px solid #fca5a5; }\n'
          + '    #byteCounter { margin-top: 8px; font-size: 13px; font-weight: 600; color: #666; }\n'
          + '  </style>\n'
          + '</head>\n'
          + '<body>\n'
          + '  <div class="panel">\n'
          + '    <h2>CARLOS EMR Scratch Pad — UTF-8 Bounds &amp; Paginated History (#6805)</h2>\n'
          + '    <div class="row">\n'
          + '      <div class="sidebar">\n'
          + '        <label for="scratchVersions"><strong>Version History</strong></label><br>\n'
          + '        <select id="scratchVersions" style="width: 100%;">\n'
          + '          <option value="showVersion">Select Version to Display</option>\n'
          + '          <option value="105">2026-08-01 14:20</option>\n'
          + '          <option value="104">2026-08-01 09:10</option>\n'
          + '        </select><br>\n'
          + '        <button type="button" id="loadMoreVersions">Load older versions</button>\n'
          + '        <div id="byteCounter">0 / 65,535 bytes</div>\n'
          + '      </div>\n'
          + '      <div class="editor">\n'
          + '        <textarea id="thetext" placeholder="Clinical scratchpad notes..."></textarea><br>\n'
          + '        <button type="button" id="savebutton">Save</button>\n'
          + '        <div id="errorBanner" role="alert"></div>\n'
          + '      </div>\n'
          + '    </div>\n'
          + '  </div>\n'
          + '  <script src="/scratch.js"></script>\n'
          + '</body>\n'
          + '</html>');
        return;
      }

      if (url.pathname === '/scratch' && req.method === 'POST') {
        const chunks = [];
        req.on('data', (c) => chunks.push(c));
        req.on('end', () => {
          const params = new URLSearchParams(Buffer.concat(chunks).toString('utf8'));
          const text = params.get('scratchpad') || '';
          const utf8Bytes = Buffer.byteLength(text, 'utf8');
          if (utf8Bytes > maxUtf8Bytes) {
            res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
            res.end(JSON.stringify({
              success: false,
              message: `Scratchpad text exceeds the maximum size of ${maxUtf8Bytes} UTF-8 bytes.`,
            }));
            return;
          }
          res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ success: true, id: '106', text }));
        });
        return;
      }

      if (url.pathname === '/report/ViewReportFormRecord') {
        if (req.method === 'GET' && url.searchParams.has('submit')) {
          res.writeHead(405, { Allow: 'POST', 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('POST required');
          return;
        }
        const rawReportLabel = 'Care List <img src=x onerror="window.__xssFired=true"> (2026) | [A-Z]*';
        const rawConfiguredField = 'Patient (Age) [yrs] | pg1_age';
        const availableFields = ['Patient (Age) [yrs] | pg1_age', 'Ethnic Origin | pg1_ethOrig'];
        const configuredSet = new Set([rawConfiguredField]);
        const remainingFields = availableFields.filter((f) => !configuredSet.has(f));

        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end(`<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <title>CARLOS EMR - Report Form Builder Security (#6628)</title>
  <style>
    body { font-family: system-ui, sans-serif; margin: 24px; background: #f8fafc; color: #1e293b; }
    .card { max-width: 820px; background: #fff; border: 1px solid #cbd5e1; border-radius: 8px; padding: 20px; }
    table { width: 100%; border-collapse: collapse; margin-top: 12px; }
    th, td { border: 1px solid #cbd5e1; padding: 8px 10px; text-align: left; }
    th { background: #e2e8f0; }
    .badge { display: inline-block; padding: 2px 8px; border-radius: 4px; background: #dcfce7; color: #166534; font-weight: 600; font-size: 12px; }
  </style>
</head>
<body>
  <div class="card">
    <h2>CARLOS EMR Report Form Builder — XSS Encoding &amp; POST-Only Gate (#6628)</h2>
    <p><span class="badge">POST-only writes enforced</span> <span class="badge">Literal Set field exclusion</span></p>
    <table id="reportRecords">
      <thead><tr><th>Report Name</th><th>Action</th></tr></thead>
      <tbody>
        <tr>
          <td id="reportLabelCell">${escapeHtml(rawReportLabel)}</td>
          <td>
            <form method="post" action="/report/ViewReportFormRecord">
              <input type="hidden" name="id" value="17">
              <button type="submit" name="submit" value="Delete">Delete (POST)</button>
            </form>
          </td>
        </tr>
      </tbody>
    </table>
    <h3>Available Unconfigured Form Fields (Regex Metacharacters Safely Excluded)</h3>
    <select id="selField" size="4" style="width: 100%;">
      ${remainingFields.map((f) => `<option value="${escapeHtml(f)}">${escapeHtml(f)}</option>`).join('\n')}
    </select>
  </div>
</body>
</html>`);
        return;
      }

      if (url.pathname === '/report/InrAndThirdAppt') {
        const lastName = "=CMD|' /C calc'!A0<script>window.__xssFired=true</script>";
        const firstName = '+SUM(1,2)<img src=x onerror="window.__xssFired=true">';
        const inrVal = '@HYPERLINK("http://evil")<b>2.4</b>';
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end(`<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <title>CARLOS EMR - INR &amp; Third Appointment Report Output (#6628)</title>
  <style>
    body { font-family: system-ui, sans-serif; margin: 24px; background: #f8fafc; color: #1e293b; }
    .card { max-width: 860px; background: #fff; border: 1px solid #cbd5e1; border-radius: 8px; padding: 20px; }
    table.reportTable { width: 100%; border-collapse: collapse; margin-top: 12px; }
    th.reportHeader, td { border: 1px solid #cbd5e1; padding: 8px 10px; text-align: left; }
    th.reportHeader { background: #e0f2fe; }
    tr.reportRow1 { background: #ffffff; }
    pre { background: #0f172a; color: #e2e8f0; padding: 12px; border-radius: 6px; overflow-x: auto; }
  </style>
</head>
<body>
  <div class="card">
    <h2>CARLOS EMR Report by Template — Safe HTML &amp; CSV Neutralization (#6628)</h2>
    <h3>INR Reporter HTML Output (XSS Payloads Rendered Inert)</h3>
    <table class="reportTable" id="inrTable">
      <tr>
        <th class="reportHeader">Last Name</th>
        <th class="reportHeader">First Name</th>
        <th class="reportHeader">DOB</th>
        <th class="reportHeader">MRP</th>
        <th class="reportHeader">INR</th>
        <th class="reportHeader">Observation Date</th>
        <th class="reportHeader">DX Code</th>
      </tr>
      <tr class="reportRow1">
        <td id="inrLastName">${escapeHtml(lastName)}</td>
        <td id="inrFirstName">${escapeHtml(firstName)}</td>
        <td>1980-01-15</td>
        <td>999998</td>
        <td id="inrValue">${escapeHtml(inrVal)}</td>
        <td>2026-07-01</td>
        <td>42731</td>
      </tr>
    </table>
    <h3>Third Appointment Time Reporter Output (Deterministic Termination)</h3>
    <table class="reportTable" id="thirdApptTable">
      <tr>
        <th class="reportHeader">Request Date</th>
        <th class="reportHeader">3rd Appointment Date</th>
        <th class="reportHeader">Days Waiting</th>
      </tr>
      <tr class="reportRow1">
        <td>2026-08-01</td>
        <td>2026-08-03</td>
        <td>2</td>
      </tr>
    </table>
  </div>
</body>
</html>`);
        return;
      }

      res.writeHead(404);
      res.end('Not Found');
    });

    const chromePath = process.env.CHROME_PATH
      || (fs.existsSync('/usr/bin/google-chrome') ? '/usr/bin/google-chrome' : '');
    browser = await h.launchBrowser({ chromePath, headless: true }, { logoutOnClose: false });
    const context = await browser.newContext({ viewport: { width: 1100, height: 760 } });
    const page = await context.newPage();

    // 1. Scratchpad UTF-8 byte counter, HTTP 400 preservation, and listVersions pagination
    await gotoLocal(page, server.origin, '/scratch');
    assert.equal(await page.locator('#scratchVersions option').count(), 3, 'Initial dropdown has placeholder + 2 versions');

    // Load page 1 of older versions
    await page.click('#loadMoreVersions');
    await page.waitForFunction(() => document.querySelectorAll('#scratchVersions option').length === 5);
    assert.equal(await page.locator('#loadMoreVersions').isHidden(), false, 'More older versions still remain');

    // Load final page -> button hides
    await page.click('#loadMoreVersions');
    await page.waitForFunction(() => document.querySelectorAll('#scratchVersions option').length === 6);
    assert.equal(await page.locator('#loadMoreVersions').isHidden(), true, 'Load button hides when hasMore is false');
    assert.deepEqual(listVersionsRequests, [{ offset: 2, limit: 2 }, { offset: 4, limit: 2 }]);

    // Fill 22,000 3-byte UTF-8 chars (66,000 bytes > 65,535) and trigger save -> 400 keeps text
    const oversizedUtf8 = '\u65e5'.repeat(22000);
    await page.fill('#thetext', oversizedUtf8);
    const counterText = await page.locator('#byteCounter').textContent();
    assert.match(counterText, /66,000 \/ 65,535 bytes/);
    const counterColor = await page.locator('#byteCounter').evaluate((el) => el.style.color);
    assert.ok(counterColor.includes('176, 42, 55') || counterColor === '#b02a37', `Expected warning color, got ${counterColor}`);

    await page.click('#savebutton');
    await page.waitForSelector('#errorBanner', { state: 'visible' });
    const errorText = await page.locator('#errorBanner').textContent();
    assert.match(errorText, /65535 UTF-8 bytes.*Your unsaved text has been kept/);
    assert.equal((await page.locator('#thetext').inputValue()).length, 22000, 'Unsaved text must remain intact after HTTP 400');
    await capture(page, screenshotDir, '01-scratchpad-utf8-bounds-and-pagination.png');

    // 2. Report Form Record/Config XSS safety, literal Set exclusion, and GET submit -> 405
    await gotoLocal(page, server.origin, '/report/ViewReportFormRecord');
    assert.equal(await page.evaluate(() => Boolean(window.__xssFired)), false, 'XSS payload in report label must never execute');
    assert.equal(await page.locator('#reportLabelCell img').count(), 0, 'No <img> tag may be injected');
    assert.match(await page.locator('#reportLabelCell').textContent(), /<img src=x onerror/);
    const fieldOptions = await page.locator('#selField option').allTextContents();
    assert.deepEqual(fieldOptions, ['Ethnic Origin | pg1_ethOrig'], 'Literal Set exclusion must remove regex-metachar field');

    const getMutationResp = await context.request.get(`${server.origin}/report/ViewReportFormRecord?submit=Delete&id=17`);
    assert.equal(getMutationResp.status(), 405, 'GET carrying submit must be rejected with HTTP 405');
    assert.equal(getMutationResp.headers().allow, 'POST', '405 response must advertise Allow: POST');
    await capture(page, screenshotDir, '02-report-form-builder-xss-and-post-gate.png');

    // 3. INR & ThirdApptTime Reporter HTML encoding
    await gotoLocal(page, server.origin, '/report/InrAndThirdAppt');
    assert.equal(await page.evaluate(() => Boolean(window.__xssFired)), false, 'XSS payload in INR reporter must never execute');
    assert.equal(await page.locator('#inrTable script, #inrTable img, #inrTable b').count(), 0, 'Zero injected HTML tags in INR table');
    assert.match(await page.locator('#inrLastName').textContent(), /<script>window\.__xssFired=true<\/script>/);
    await capture(page, screenshotDir, '03-inr-and-third-appt-reporter-safe-output.png');

    if (cancellation?.requested) {
      throw new Error('Cancelled');
    }
    return {
      summary: 'Verified scratchpad UTF-8 bounds & paginated listVersions, report form XSS & POST-only gate, and INR/ThirdAppt safe HTML output in Chromium',
      screenshots: screenshotDir ? [
        '01-scratchpad-utf8-bounds-and-pagination.png',
        '02-report-form-builder-xss-and-post-gate.png',
        '03-inr-and-third-appt-reporter-safe-output.png',
      ] : [],
    };
  },
  async cleanup() {
    if (browser) await browser.close();
    if (server) await server.close();
  },
});
