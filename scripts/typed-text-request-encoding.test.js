/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the pages that put what a user typed, a patient's name or a lab's test name
 * into a request without encoding it (issue #6991):
 *
 *  - WEB-INF/jsp/rx/ShowAllergies2.jsp: the allergy search posted the typed text as written.
 *  - WEB-INF/jsp/rx/prescribe.jsp: the diagnosis-code lookup appended the typed keyword.
 *  - WEB-INF/jsp/oscarMDS/Search.jsp: the lab search appended names, health number and dates.
 *  - WEB-INF/jsp/oscarMDS/Index.jsp: the inbox the search opens repeated them in its own request
 *    for the list, so the search arrived and the list it asked for did not.
 *  - share/javascript/oscarMDSIndex.js: the inbox preview sent the patient's name as stored.
 *  - WEB-INF/jsp/lab/CA/ON/CMLDisplay.jsp: the link to a test's history carried the test name.
 *
 * Tomcat 11 refuses a request whose parameters hold a "%" that does not start an escape, so
 * "1% hydrocortisone" or a test named "Lymphocytes %" failed the whole request. Each page's own
 * script is taken from the JSP and run here with text that needs encoding.
 *
 * Run with:
 *   node --test scripts/typed-text-request-encoding.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const JSP = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp');
const read = (...parts) => fs.readFileSync(path.join(JSP, ...parts), 'utf8');

/** Typed text with every character that changes or breaks an unencoded request. Synthetic. */
const TYPED = '1% hydrocortisone & 50+ #2';

/** What Tomcat requires of a query string or form body: every "%" starts a two-digit escape. */
function assertDecodable(encoded, where) {
  assert.doesNotMatch(encoded, /%(?![0-9A-Fa-f]{2})/, `${where} sends a "%" that is not an escape`);
  assert.doesNotMatch(encoded, /[ #]/, `${where} sends a raw space or "#"`);
}

/** The slice of `source` from `from` up to and including `to`. */
function slice(source, from, to, what) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `${what} is no longer where this test reads it`);
  return source.slice(start, end + to.length);
}

test('shouldLeaveTheEncodingToJQuery_whenTheAllergySearchIsSent', () => {
  const allergyJs = fs.readFileSync(
    path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'rx', 'showAllergies.js'), 'utf8');
  for (const [module, jsp] of [['rx', ['rx', 'ShowAllergies2.jsp']], ['carlosrx', ['carlosrx', 'allergyRecords.jspf']]]) {
    assert.match(read(module, 'ShowAllergies2.jsp'), /\/js\/rx\/showAllergies\.js/);
    assert.match(read(...jsp), /data-on-click="rx\.searchAllergies"/);
    const script = slice(allergyJs, 'var form = $(\'#searchAllergy2\');',
      '\'#searchResultsContainer\');', 'the allergy search request');
    const sent = [];
    vm.runInNewContext(script, {
      $: (target) => (target === '#searchAllergy2'
        ? { attr: () => `/carlos/${module}/searchAllergy`, serialize: () => 'the encoded form' }
        : { addClass() {} }),
      sendSearchRequest: (...request) => sent.push(request),
    });

    assert.deepEqual(sent, [[`/carlos/${module}/searchAllergy`, 'the encoded form', '#searchResultsContainer']]);
  }
});

test('shouldNameTheCheckedKindsAsTrue_inEverySearchForAnAllergen', () => {
  // The server reads any other value of a box as "not checked" and would look among no allergens at all.
  for (const page of [['rx', 'ShowAllergies2.jsp'], ['rx', 'ChooseAllergy2.jsp'],
    ['carlosrx', 'allergyRecords.jspf'], ['carlosrx', 'ChooseAllergy2.jsp']]) {
    const boxes = read(...page).match(/<input type="checkbox" name="type[1-4]"[^>]*>/g);
    assert.equal(boxes.length, 4, page.join('/'));
    for (const box of boxes) assert.match(box, /value="true"/, page.join('/'));
  }
});

test('shouldEncodeTheKeyword_whenADiagnosisCodeIsLookedUp', () => {
  const prescribeCardsJs = fs.readFileSync(
    path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'rx', 'prescribeCards.js'), 'utf8');
  const request = slice(prescribeCardsJs, "data: 'keyword='", "dataType: 'json'", 'the diagnosis-code lookup');
  const expression = request.slice('data:'.length, request.lastIndexOf(','));

  const context = {
    request: { term: TYPED },
    encodeURIComponent,
  };
  vm.createContext(context);
  const data = vm.runInContext(`(${expression})`, context);

  assertDecodable(data, 'the diagnosis-code lookup');
  const received = new URLSearchParams(data);
  assert.deepEqual([...received.keys()], ['keyword']);
  assert.equal(received.get('keyword'), TYPED);
});

test('shouldPostFormDirectlyToInboxManageIndex_whenTheLabSearchSubmits', () => {
  const page = read('oscarMDS', 'Search.jsp');
  assert.match(page, /<form id="searchFrm" method="POST" action="\$\{pageContext\.request\.contextPath\}\/documentManager\/InboxManageIndex"/);
  assert.match(page, /data-on-submit="mds\.search\.check"/);
  assert.match(page, /\/js\/mds\/search\.js/);
  assert.ok(!page.includes('name="method"'), 'the lab search form must not send a method parameter');

  const script = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'mds', 'search.js'), 'utf8');
  let provfind = TYPED;
  let dateValid = true;
  let submitHandler;
  const context = {
    carlosPage: {
      start() {},
      on(type, handlers) {
        if (type === 'submit') submitHandler = handlers['mds.search.check'];
      },
    },
    window: {
      check_date: () => dateValid,
      jQuery: (selector) => ({
        val: (...args) => {
          if (selector === '#provfind') {
            if (args.length) { provfind = args[0]; }
            return provfind;
          }
          return undefined;
        },
      }),
    },
  };
  vm.runInNewContext(script, context);
  assert.equal(typeof submitHandler, 'function');

  let prevented = false;
  submitHandler({}, { preventDefault() { prevented = true; } });
  assert.equal(prevented, false);
  assert.equal(provfind, TYPED);

  provfind = '   ';
  submitHandler({}, { preventDefault() { prevented = true; } });
  assert.equal(prevented, false);
  assert.equal(provfind, '-1');

  dateValid = false;
  submitHandler({}, { preventDefault() { prevented = true; } });
  assert.equal(prevented, true);
});

// Clean-room oscarMDS/Index.jsp builds inbox requests via oscarMDSIndex.js (covered by
// src/test/javascript/oscar-mds-index-cleanroom.test.js) rather than inline legacy scriptlets.

test('shouldEncodeThePatientName_whenTheInboxPreviewLoadsAReport', () => {
  const source = fs.readFileSync(
    path.join(__dirname, '..', 'src', 'main', 'webapp', 'share', 'javascript', 'oscarMDSIndex.js'), 'utf8');
  const loader = slice(source, 'function showDocLab(', "\n}\n", 'the inbox preview loader');
  const requested = [];
  const context = {
    checkType: () => 'DOC',
    document: { getElementById: () => ({}) },
    fetchGet: (address) => { requested.push(address); return new Promise(() => {}); },
  };
  vm.createContext(context);
  vm.runInContext(loader, context);
  vm.runInContext("showDocLab('child', '77d', '999998', '-1', 'N', 'FAKE-O%Brien & Sons, FAKE-Ann #2', 'show')", context);

  assert.equal(requested.length, 1);
  const [route, query] = requested[0].split('?');
  assert.equal(route, '../documentManager/ViewShowDocument');
  assertDecodable(query, 'the inbox preview');
  assert.deepEqual(Object.fromEntries(new URLSearchParams(query)), {
    segmentID: '77', providerNo: '999998', searchProviderNo: '-1', status: 'N',
    demoName: 'FAKE-O%Brien & Sons, FAKE-Ann #2',
  });
});

test('shouldEncodeTheTestName_whenALabPageLinksToItsHistory', () => {
  const page = read('lab', 'CA', 'ON', 'CMLDisplay.jsp');
  assert.match(page, /<a href="\$\{carlos:forHtmlAttribute\(row\.testHistoryUrl\)\}"><carlos:encode value="\$\{row\.testName\}"\/><\/a>/);
  assert.doesNotMatch(page, /ViewLabValues\?testName=/);

  const assembler = fs.readFileSync(path.join(
    __dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
    'lab', 'pageUtil', 'CmlLabDisplayViewModelAssembler.java'), 'utf8');
  assert.match(assembler, /LocalAddress\.of\(ctx \+ "\/lab\/CA\/ON\/ViewLabValues"\)\s*\.with\("testName", result\.testName\)\s*\.with\("demo", demographicNo\)\s*\.with\("labType", "CML"\)/);

  const localAddress = fs.readFileSync(path.join(
    __dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
    'app', 'mvc', 'LocalAddress.java'), 'utf8');
  assert.match(localAddress, /URLEncoder\.encode\(value\.toString\(\), StandardCharsets\.UTF_8\)/);
});

test('shouldEncodeParametersAndRecoverOnFailure_whenBcBillingCodeIsSavedInline', async () => {
  const page = read('billing', 'CA', 'BC', 'billingEditCode.jsp');
  assert.match(page, /<(?:carlos:)?script\b[^>]*\bsrc="\/js\/billing\/CA\/BC\/billingEditCode\.js"/);
  assert.doesNotMatch(page, /<script(?![^>]*\bsrc=)/i, 'billingEditCode.jsp must not contain inline scripts');
  assert.match(page, /data-on-click="billing\.bc\.fee\.save"/);

  const script = fs.readFileSync(
    path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'billing', 'CA', 'BC', 'billingEditCode.js'), 'utf8');
  const flush = () => new Promise((resolve) => setImmediate(resolve));

  const elements = {
    save7: { style: { display: '' } },
    working7: { style: { display: 'none' } },
    id7: { value: '100' },
    ival7: { value: '5% & +10' },
    ibillservice7: { value: '2026-01-01' },
    itermdate7: { value: '2026-12-31' },
  };
  const requests = [];
  const alerts = [];
  let clickHandlers = {};
  let fetchImpl = () => Promise.reject(new Error('network error'));
  const context = {
    document: { getElementById: (id) => elements[id] },
    carlosPage: {
      on: (type, handlers) => {
        if (type === 'click') clickHandlers = handlers;
      },
    },
    window: {
      CarlosCsrf: { token: async () => 'fake-csrf-token' },
      fetch: (url, opts) => {
        assert.equal(elements.save7.style.display, 'none');
        assert.equal(elements.working7.style.display, '');
        requests.push({ url, opts });
        return fetchImpl(url, opts);
      },
      alert: (msg) => alerts.push(msg),
    },
    URLSearchParams,
    Math,
    JSON,
  };
  vm.createContext(context);
  vm.runInContext(script, context);
  const saveHandler = clickHandlers['billing.bc.fee.save'];
  assert.equal(typeof saveHandler, 'function', 'billingEditCode.js registers billing.bc.fee.save');

  // Verify encoded URLSearchParams POST and recovery on rejected fetch (network failure)
  let prevented = false;
  saveHandler({ dataset: { rowId: '7' } }, { preventDefault() { prevented = true; } });
  await flush();

  assert.equal(prevented, true);
  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, 'billingEditCodeSave');
  assert.equal(requests[0].opts.method, 'POST');
  assert.equal(requests[0].opts.headers['CSRF-TOKEN'], 'fake-csrf-token');
  assert.ok(requests[0].opts.body instanceof URLSearchParams, 'body must be URLSearchParams encoded for POST');
  const encoded = requests[0].opts.body.toString();
  assertDecodable(encoded, 'BC billingEditCode saveCode');
  const received = new URLSearchParams(encoded);
  assert.equal(received.get('codeId'), '100');
  assert.equal(received.get('id'), '7');
  assert.equal(received.get('val'), '5% & +10');
  assert.equal(received.get('billService'), '2026-01-01');
  assert.equal(received.get('termDate'), '2026-12-31');
  assert.equal(elements.working7.style.display, 'none');
  assert.equal(elements.save7.style.display, '');
  assert.equal(alerts.length, 1);

  // Verify non-JSON 200 response also restores Save button instead of throwing
  elements.save7.style.display = 'none';
  elements.working7.style.display = '';
  fetchImpl = async () => ({ ok: true, text: async () => '<html>400 Bad Request</html>' });
  saveHandler({ dataset: { rowId: '7' } }, { preventDefault() {} });
  await flush();
  assert.equal(requests.length, 2);
  assert.equal(elements.working7.style.display, 'none');
  assert.equal(elements.save7.style.display, '');
  assert.equal(alerts.length, 2);

  // Verify non-OK response restores Save button and surfaces the JSON error reason
  elements.save7.style.display = 'none';
  elements.working7.style.display = '';
  fetchImpl = async () => ({ ok: false, text: async () => JSON.stringify({ error: 'Refused fee' }) });
  saveHandler({ dataset: { rowId: '7' } }, { preventDefault() {} });
  await flush();
  assert.equal(requests.length, 3);
  assert.equal(elements.working7.style.display, 'none');
  assert.equal(elements.save7.style.display, '');
  assert.equal(alerts.length, 3);
  assert.equal(alerts[2], 'Refused fee');
});

test('shouldEncodeEveryParameter_whenQueuedDocumentPreviewLoads', () => {
  const page = read('oscarMDS', 'documentsInQueues.jsp');
  assert.match(page, /\/js\/mds\/documentsInQueues\.js/);
  const script = fs.readFileSync(
    path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'mds', 'documentsInQueues.js'), 'utf8');
  const loader = slice(script, 'function showDocLab(', '\n    function createNewElement(', 'documentsInQueues showDocLab');
  const body = loader.slice(0, loader.lastIndexOf('\n    function createNewElement('));

  const calls = [];
  const target = { appendChild() {} };
  const context = {
    URLSearchParams,
    contextpath: '/carlos',
    checkType: () => 'DOC',
    byId: (id) => (id === 'docViews' ? target : null),
    document: { createElement: () => ({}) },
    focusFirstDocLab: () => {},
    carlosPage: { load: (el, url) => { calls.push({ el, url }); return Promise.resolve(); } },
  };
  vm.createContext(context);
  vm.runInContext(body, context);
  vm.runInContext("showDocLab('docViews', '42', '999998', '-1', 'N', 'FAKE-O%Brien & Sons #2 +1', '10')", context);

  assert.equal(calls.length, 1);
  const [route, query] = calls[0].url.split('?');
  assert.equal(route, '/carlos/documentManager/ViewShowDocument');
  assertDecodable(query, 'documentsInQueues showDocLab');
  assert.deepEqual(Object.fromEntries(new URLSearchParams(query)), {
    segmentID: '42',
    providerNo: '999998',
    searchProviderNo: '-1',
    status: 'N',
    demoName: 'FAKE-O%Brien & Sons #2 +1',
    inQueue: '10',
  });
});

test('shouldIncludeContextPathEncodeParamsAndUseWindowOpen_inBcPathNetSearchReports', () => {
  const page = read('lab', 'CA', 'BC', 'searchreports.jsp');
  assert.match(page, /\/js\/lab\/pathNetSearchReports\.js/);
  assert.match(page, /href="\$\{carlos:forHtmlAttribute\(page\.reportBaseUrl\)\}\?pid=\$\{carlos:forUriComponent\(row\.pid\)\}"/);
  assert.match(page, /data-on-click="lab\.pathNetSearch\.openReport"/);
  assert.match(page, /data-report-url="\$\{carlos:forHtmlAttribute\(page\.reportBaseUrl\)\}\?pid=\$\{carlos:forUriComponent\(row\.pid\)\}"/);
  assert.doesNotMatch(page, /window\.opener\.open/);

  const assembler = fs.readFileSync(path.join(
    __dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
    'lab', 'pageUtil', 'PathNetSearchReportsViewModelAssembler.java'), 'utf8');
  assert.match(assembler, /String base = ctx \+ "\/lab\/CA\/BC\/ViewSearchReports";/);
  assert.match(assembler, /LocalAddress\.of\(base\)\s*\.with\("cmd_search", "search"\)\s*\.with\("provider_no", providerNo\)\s*\.withOptional\("start", startParam\)\s*\.withOptional\("end", endParam\)/);
  assert.match(assembler, /ctx \+ "\/lab\/CA\/BC\/ViewReport"/);

  const localAddress = fs.readFileSync(path.join(
    __dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
    'app', 'mvc', 'LocalAddress.java'), 'utf8');
  assert.match(localAddress, /URLEncoder\.encode\(value\.toString\(\), StandardCharsets\.UTF_8\)/);

  const script = fs.readFileSync(
    path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'lab', 'pathNetSearchReports.js'), 'utf8');
  assert.doesNotMatch(script, /window\.opener\.open/);
  let openReport;
  const opened = [];
  let focused = 0;
  vm.runInNewContext(script, {
    carlosPage: { on(type, handlers) { if (type === 'click') openReport = handlers['lab.pathNetSearch.openReport']; } },
    window: { open: (...args) => { opened.push(args); return { focus() { focused++; } }; } },
  });
  let prevented = false;
  openReport({ dataset: { reportUrl: '/carlos/lab/CA/BC/ViewReport?pid=42%20test' } }, { preventDefault() { prevented = true; } });
  assert.equal(prevented, true);
  assert.equal(opened.length, 1);
  assert.equal(opened[0][0], '/carlos/lab/CA/BC/ViewReport?pid=42%20test');
  assert.equal(opened[0][1], 'LabSearchReport');
  assert.equal(focused, 1);
});
