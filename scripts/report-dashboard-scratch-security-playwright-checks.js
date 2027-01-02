#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/**
 * Exercises the production scratchpad JavaScript in Chromium against a loopback
 * history and save fixture. Checks the UTF-8 byte counter, rejected saves,
 * pagination and day rollover while preserving unsaved text.
 *
 * ReportFormMutatorActionsUnitTest exercises the configured report method gates.
 * ThirdApptAndInrReporterSecurityUnitTest checks HTML emitted by the reporters.
 *
 * Run: npm run test:report-dashboard-scratch-security-playwright
 * Optional: REPORT_SECURITY_SCREENSHOT_DIR=/tmp/sec-6882-shots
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
  // scratch_text is MEDIUMTEXT (V1.0.59.27); a smaller ceiling refused every edit of a larger
  // OSCAR 19 import or earlier save, so the ceiling is the column's capacity.
  assert.equal(maxUtf8Bytes, 16777215, 'ScratchPad.MAX_TEXT_UTF8_BYTES must equal the MEDIUMTEXT capacity, 16777215');
  assert.ok(scratchJsp.includes('data-max-bytes="<carlos:encode value=\'<%= Integer.toString(ScratchPad.MAX_TEXT_UTF8_BYTES) %>\''),
    'scratch/index.jsp must publish ScratchPad.MAX_TEXT_UTF8_BYTES as data-max-bytes');

  assert.ok(scratchJsp.includes('function measureUtf8Bytes('), 'scratch/index.jsp must define measureUtf8Bytes()');
  assert.ok(scratchJsp.includes('function loadOlderVersions('), 'scratch/index.jsp must define loadOlderVersions()');
  assert.ok(scratchJsp.includes('value="/ScratchListVersions"'), 'scratch/index.jsp must load older versions from /ScratchListVersions');
  assert.ok(scratchJsp.includes('id="byteCounter"'), 'scratch/index.jsp must render #byteCounter');
  assert.ok(scratchJsp.includes('id="loadMoreVersions"'), 'scratch/index.jsp must render #loadMoreVersions');

  assert.ok(!recordJsp.includes('reportItem.deleteRecord('), 'reportFormRecord.jsp must not mutate DB in JSP scriptlets');
  assert.ok(!recordJsp.includes('reportItem.insertRecord('), 'reportFormRecord.jsp must not insert DB in JSP scriptlets');
  assert.ok(recordJsp.includes('${carlos:forJavaScriptAttribute(item.id)}'), 'reportFormRecord.jsp must encode JS attribute IDs');

  assert.ok(!configJsp.includes('captionName.matches('), 'reportFormConfig.jsp must use literal Set exclusion, not regex');
  assert.ok(configJsp.includes('items="${availableFields}"'), 'reportFormConfig.jsp must offer the fields that the controller left over');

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

// The page reads its ceiling from data-max-bytes, so the browser fixture can publish a small one:
// the counter, refusal and kept-text behaviour are the same at any size, and filling a textarea
// with more than 16 MiB would only make the check slow. The real ceiling is pinned above.
const FIXTURE_MAX_UTF8_BYTES = 65535;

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
    verifyShippedSources();
    const maxUtf8Bytes = FIXTURE_MAX_UTF8_BYTES;
    const screenshotDir = process.env.REPORT_SECURITY_SCREENSHOT_DIR || '';
    const listVersionsRequests = [];
    const initialHistoryDay = '2026-08-01';
    let serverHistoryDay = initialHistoryDay;
    let historyGate = Promise.resolve();
    const jquery = fs.readFileSync(path.join(ROOT, 'src/main/webapp/library/jquery/jquery-3.7.1.min.js'));
    const scratchJsp = fs.readFileSync(SCRATCH_JSP, 'utf8');
    const scratchScripts = Array.from(scratchJsp.matchAll(/<script type="text\/javascript">([\s\S]*?)<\/script>/g),
      (match) => match[1]);
    assert.equal(scratchScripts.length, 2, 'Expected the scratch page and initialization scripts');
    const scratchScript = scratchScripts.join('\n')
      .replace('"${carlos:forJavaScript(scratchUrl)}"', '"/scratch"')
      .replace('"${carlos:forJavaScript(showVersionUrl)}"', '"/scratch-version"')
      .replace('"${carlos:forJavaScript(listVersionsUrl)}"', '"/scratch-versions"');
    assert.ok(!scratchScript.includes('${carlos:'), 'Every JSP expression must be bound in the browser fixture');

    server = await listenServer((req, res) => {
      const url = new URL(req.url, 'http://127.0.0.1');

      if (url.pathname === '/jquery.js' && req.method === 'GET') {
        res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
        res.end(jquery);
        return;
      }

      if (url.pathname === '/scratch.js' && req.method === 'GET') {
        res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
        res.end(scratchScript);
        return;
      }

      if (url.pathname === '/scratch-versions' && req.method === 'GET') {
        const offset = Number(url.searchParams.get('offset') || '0');
        const limit = Number(url.searchParams.get('limit') || '2');
        const historyDay = url.searchParams.get('historyDay');
        listVersionsRequests.push({ offset, limit, historyDay });
        const older = [
          { id: '103', label: '2026-07-31 16:40' },
          { id: '102', label: '2026-07-30 11:15' },
          { id: '101', label: '2026-07-29 09:05' },
        ];
        const historyReset = historyDay !== serverHistoryDay;
        const rows = historyReset ? [{ id: '105', label: '2026-08-01 14:20' }, ...older] : older;
        const start = historyReset ? 0 : offset - 2;
        const versions = rows.slice(start, start + limit);
        const nextOffset = (historyReset ? 0 : offset) + versions.length;
        const hasMore = start + versions.length < rows.length;
        historyGate.then(() => {
          res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ success: true, versions, hasMore, nextOffset, historyDay: serverHistoryDay,
            historyReset }));
        });
        return;
      }

      if (url.pathname === '/scratch' && req.method === 'GET') {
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
          + '    #saveError { margin-top: 10px; padding: 10px; border-radius: 6px; background: #fee2e2; color: #991b1b; border: 1px solid #fca5a5; }\n'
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
          + '        <button type="button" id="loadMoreVersions" onclick="loadOlderVersions()">Load older versions</button>\n'
          + '        <div id="lastSavedTimestamp"></div><div id="byteCounter"></div>\n'
          + '      </div>\n'
          + '      <div class="editor">\n'
          + '        <form id="scratch" data-max-bytes="' + maxUtf8Bytes + '" data-versions-offset="2" '
          + 'data-versions-page-size="2" data-history-day="' + initialHistoryDay + '">\n'
          + '          <input type="hidden" name="id" id="curr_id" value="105"><input type="hidden" id="dirty">\n'
          + '          <textarea id="thetext" name="scratchpad" oninput="setDirty()"></textarea>\n'
          + '        </form>\n'
          + '        <button type="button" id="savebutton" onclick="checkScratch()">Save</button>\n'
          + '        <div id="saveError" role="alert" hidden><p id="saveErrorText"></p>'
          + '<button id="retryScratch">Retry</button><button id="openCurrentScratch">Open</button></div>\n'
          + '      </div>\n'
          + '    </div>\n'
          + '  </div>\n'
          + '  <script src="/jquery.js"></script><script src="/scratch.js"></script>\n'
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
    assert.deepEqual(listVersionsRequests, [
      { offset: 2, limit: 2, historyDay: initialHistoryDay }, { offset: 4, limit: 2, historyDay: initialHistoryDay },
    ]);

    await gotoLocal(page, server.origin, '/scratch');
    await page.fill('#thetext', 'unsaved note through midnight');
    serverHistoryDay = '2026-08-02';
    let resumeHistory;
    historyGate = new Promise(resolve => { resumeHistory = resolve; });
    try {
      await page.click('#loadMoreVersions');
      assert.equal(await page.locator('#savebutton').isDisabled(), true, 'Save waits for the history update');
    } finally {
      resumeHistory();
    }
    await page.waitForFunction(() => document.getElementById('scratch').dataset.historyDay === '2026-08-02');
    assert.deepEqual(await page.locator('#scratchVersions option').evaluateAll(options => options.map(o => o.value)),
      ['showVersion', '105', '103']);
    assert.equal(await page.locator('#thetext').inputValue(), 'unsaved note through midnight');
    assert.equal(await page.locator('#savebutton').isDisabled(), false);

    // Fill 22,000 3-byte UTF-8 chars (66,000 bytes > the fixture's 65,535) and trigger save -> 400 keeps text
    const oversizedUtf8 = '\u65e5'.repeat(22000);
    await page.fill('#thetext', oversizedUtf8);
    const counterText = await page.locator('#byteCounter').textContent();
    assert.match(counterText, /66,000 \/ 65,535 bytes/);
    const counterColor = await page.locator('#byteCounter').evaluate((el) => el.style.color);
    assert.ok(counterColor.includes('176, 42, 55') || counterColor === '#b02a37', `Expected warning color, got ${counterColor}`);

    await page.click('#savebutton');
    await page.waitForSelector('#saveError', { state: 'visible' });
    const errorText = await page.locator('#saveError').textContent();
    assert.match(errorText, /65535 UTF-8 bytes.*Your unsaved text has been kept/);
    assert.equal((await page.locator('#thetext').inputValue()).length, 22000, 'Unsaved text must remain intact after HTTP 400');
    await capture(page, screenshotDir, '01-scratchpad-utf8-bounds-and-pagination.png');

    if (cancellation?.requested) {
      throw new Error('Cancelled');
    }
    return {
      summary: 'Verified scratchpad UTF-8 bounds, save refusal, pagination and day rollover in Chromium',
      screenshots: screenshotDir ? ['01-scratchpad-utf8-bounds-and-pagination.png'] : [],
    };
  },
  async cleanup() {
    if (browser) await browser.close();
    if (server) await server.close();
  },
});
