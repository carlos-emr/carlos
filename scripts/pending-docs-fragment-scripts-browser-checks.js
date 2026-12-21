/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
// Pending Docs loads each queued document as an HTML fragment (showDocument.jsp) whose inline
// scripts wire up its controls. This runs the production showDocLab() from documentsInQueues.jsp,
// the production carlos-ajax.js and the helper scripts that page really loads, in Chromium; only
// the fragment and the two page helpers showDocLab() calls are fixtures (issue #6914, BUG-D20-02).
//
//   node --test scripts/pending-docs-fragment-scripts-browser-checks.js
//
// PENDING_DOCS_JSP points the check at another copy of the page (for example an older revision).
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const {test, before, after} = require('node:test');
const {chromium} = require('playwright');

const ROOT = path.join(__dirname, '..');
const WEBAPP = path.join(ROOT, 'src/main/webapp');
const JSP = process.env.PENDING_DOCS_JSP || path.join(WEBAPP, 'WEB-INF/jsp/oscarMDS/documentsInQueues.jsp');
const CONTEXT_PATH = '${pageContext.servletContext.contextPath}';

/** The static scripts the page loads from its own context path, in page order. */
function pageScripts(jsp) {
  const sources = [...jsp.matchAll(/<script[^>]*\ssrc="([^"]+)"/g)].map(match => match[1]);
  return sources.filter(src => src.startsWith(CONTEXT_PATH + '/') && !src.includes('<'))
    .map(src => src.slice(CONTEXT_PATH.length));
}

function productionShowDocLab(jsp) {
  const start = jsp.indexOf('function showDocLab(');
  const end = jsp.indexOf('function createNewElement(', start);
  assert.ok(start >= 0 && end > start, 'showDocLab() is missing from the Pending Docs page');
  const source = jsp.slice(start, end).replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '');
  assert.ok(!/<%|\$\{/.test(source), 'Unrendered JSP expression in showDocLab()');
  return source;
}

function fixtureHtml() {
  const jsp = fs.readFileSync(JSP, 'utf8');
  // Only the scripts under test are loaded; the rest of the page's list (calendar, jQuery UI,
  // the inbox script) is not needed to load a fragment and would need the whole page around it.
  const wanted = ['/share/javascript/carlos-ajax.js', '/js/documentDescriptionTypeahead.js',
    '/share/javascript/csrfTokenFetch.js'];
  const loaded = pageScripts(jsp).filter(src => wanted.includes(src));
  const tags = loaded.map(src => `<script src="${src}"></script>`).join('\n');
  return `<!doctype html><html><head><script>var contextpath = ''; const ctx = contextpath;</script>
${tags}
<script>
  // Fixtures for the two page helpers showDocLab() calls.
  function $(id) { return document.getElementById(id); }
  function checkType(docNo) { return 'DOC'; }
  function focusFirstDocLab() { window.loadedDocuments = (window.loadedDocuments || 0) + 1; }
  ${productionShowDocLab(jsp)}
</script></head><body><div id="docViews"></div></body></html>`;
}

/** A cut-down showDocument.jsp: the same controls, wired the same way, by an inline script. */
function fragment(docId) {
  return `<script type="text/javascript">
    var _in_window = false;
    var contextpath = "";
</script>
<div id="labdoc_${docId}">
  <input type="text" id="docDesc_${docId}" name="documentDescription" value="FAKE document">
  <input type="hidden" id="demofind${docId}" name="demog" value="-1">
  <input type="text" id="autocompletedemo${docId}" name="demographicKeyword">
  <input type="hidden" name="CSRF-TOKEN" value="">
</div>
<script type="text/javascript" src="/share/javascript/csrfTokenFetch.js"></script>
<script type="text/javascript">
    function setupDemoAutoCompletion() {
        var inputEl = document.getElementById('autocompletedemo${docId}');
        inputEl.addEventListener('input', function () {
            document.getElementById('demofind${docId}').value = 'searched:' + inputEl.value;
        });
    }
    setupDemoAutoCompletion();
    setupDocDescriptionTypeahead('${docId}');
    fetchCsrfToken('');
</script>`;
}

const DOCUMENT_IDS = ['7', '8'];
const FRAGMENTS = new Map(DOCUMENT_IDS.map(docId => [docId, fragment(docId)]));

let browser;
let server;
let origin;
before(async () => {
  server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://fixture');
    if (url.pathname === '/') {
      res.writeHead(200, {'Content-Type': 'text/html'});
      res.end(fixtureHtml());
    } else if (url.pathname === '/documentManager/ViewShowDocument') {
      // Only the two documents this check opens exist; nothing from the request is echoed.
      const known = FRAGMENTS.get(url.searchParams.get('segmentID'));
      res.writeHead(known ? 200 : 404, {'Content-Type': 'text/html'});
      res.end(known || '');
    } else if (url.pathname === '/csrfguard') {
      res.writeHead(200, {'Content-Type': 'application/javascript'});
      res.end('var masterTokenValue = "FAKE-TOKEN";');
    } else if (/^\/(share\/javascript|js)\/[\w.-]+\.js$/.test(url.pathname)) {
      res.writeHead(200, {'Content-Type': 'application/javascript'});
      res.end(fs.readFileSync(path.join(WEBAPP, url.pathname)));
    } else {
      res.writeHead(404).end();
    }
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  origin = `http://127.0.0.1:${server.address().port}`;
  browser = await chromium.launch({headless: true,
    ...(process.env.PLAYWRIGHT_BROWSER_PATH ? {executablePath: process.env.PLAYWRIGHT_BROWSER_PATH} : {})});
});
after(async () => {
  if (browser) await browser.close();
  if (server) await new Promise(resolve => server.close(resolve));
});

test('a queued document loaded on Pending Docs has its patient search and helpers wired up', async () => {
  const page = await browser.newPage();
  const errors = [];
  page.on('pageerror', error => errors.push(String(error)));
  try {
    await page.goto(origin + '/'); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- this test owns the server bound to literal 127.0.0.1; the OS assigns its port and the path is fixed; no user input enters the destination
    // Two documents: the second proves the fragment's scripts can run again on the same page.
    for (const docId of DOCUMENT_IDS) {
      await page.evaluate(id => showDocLab('docViews', id, '999998', '999998', 'N', 'FAKE, Patient', '1'), docId);
      await page.waitForSelector(`#autocompletedemo${docId}`);
      await page.waitForFunction(count => window.loadedDocuments === count, docId === '7' ? 1 : 2);

      await page.fill(`#autocompletedemo${docId}`, 'fake');
      assert.equal(await page.inputValue(`#demofind${docId}`), 'searched:fake',
        `the patient search of document ${docId} is not wired up: its inline script did not run`);
      // documentDescriptionTypeahead.js inserts its suggestion list right after the description box.
      assert.equal(await page.locator(`#docDesc_${docId} + div.autocomplete`).count(), 1,
        `the description suggestions of document ${docId} were not set up`);
      await page.waitForFunction(id => document.querySelector('#labdoc_' + id + ' input[name="CSRF-TOKEN"]').value
        === 'FAKE-TOKEN', docId);
    }
    assert.deepEqual(errors, [], 'the document fragment raised a script error');
  } finally {
    await page.close();
  }
});

const FRAGMENT_JSP = process.env.SHOW_DOCUMENT_JSP || path.join(WEBAPP, 'WEB-INF/jsp/documentManager/showDocument.jsp');

/** The production runDocMacro() of showDocument.jsp, as the server would write it for one document. */
function productionRunDocMacro(docId) {
  const jsp = fs.readFileSync(FRAGMENT_JSP, 'utf8');
  const start = jsp.indexOf('function runDocMacro(');
  const end = jsp.indexOf('function runDocMacroInternal(', start);
  assert.ok(start >= 0 && end > start, 'runDocMacro() is missing from showDocument.jsp');
  const source = jsp.slice(start, end)
    .replace(/<carlos:encode value='<%=\s*docId\s*%>'[^>]*\/>/g, docId)
    .replace(/<carlos:encode value='<%=\s*request\.getContextPath\(\)\s*%>'[^>]*\/>/g, '');
  assert.ok(!/<%|<carlos:/.test(source), 'Unrendered JSP expression in runDocMacro()');
  return source;
}

// Each loaded document's fragment defines runDocMacro() again, so the one left on the page is the
// last document's. A macro clicked on an earlier document must still check that document's
// patient link, or it runs on one document with another document's patient.
test('a macro on an earlier document checks that document, not the one loaded last', async () => {
  const page = await browser.newPage();
  try {
    await page.goto(origin + '/'); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- this test owns the server bound to literal 127.0.0.1; the OS assigns its port and the path is fixed; no user input enters the destination
    await page.evaluate(() => {
      window.linkChecks = [];
      window.macroRuns = [];
      // The token helper is covered by the test above; here it must not use the fetch stub.
      window.carlosEnsureCsrfParam = () => Promise.resolve();
      window.fetch = (url, options) => {
        const checked = new URLSearchParams(options.body).get('docId');
        window.linkChecks.push(checked);
        return Promise.resolve({json: () => Promise.resolve({isLinkedToDemographic: true, demoId: 'patient-of-' + checked})});
      };
      window.runDocMacroInternal = (name, formid, closeOnSuccess, demographicNo) =>
        window.macroRuns.push({formid, demographicNo});
    });
    for (const docId of DOCUMENT_IDS) {
      await page.addScriptTag({content: productionRunDocMacro(docId)});
    }

    await page.evaluate(() => runDocMacro('FAKE macro', 'acknowledgeForm_7', false));
    await page.waitForFunction(() => window.macroRuns.length === 1);

    assert.deepEqual(await page.evaluate(() => window.linkChecks), ['7'],
      'the macro on document 7 checked the patient link of another document');
    assert.deepEqual(await page.evaluate(() => window.macroRuns),
      [{formid: 'acknowledgeForm_7', demographicNo: 'patient-of-7'}]);
  } finally {
    await page.close();
  }
});
