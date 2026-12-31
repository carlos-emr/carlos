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
  for (const module of ['rx', 'carlosrx']) {
    const script = slice(read(module, 'ShowAllergies2.jsp'), 'var form = $("#searchAllergy2");',
      '"#searchResultsContainer");', 'the allergy search request');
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
  const page = read('rx', 'prescribe.jsp');
  const request = slice(page, "data: 'keyword='", 'dataType: "json"', 'the diagnosis-code lookup');
  const expression = request.slice('data:'.length, request.lastIndexOf(','));

  const context = {
    idindex: '_2',
    jQuery: (selector) => ({
      val: () => (selector === '#jsonDxSearch_2' ? TYPED : undefined),
    }),
  };
  vm.createContext(context);
  const data = vm.runInContext(`(${expression})`, context);

  assertDecodable(data, 'the diagnosis-code lookup');
  const received = new URLSearchParams(data);
  assert.deepEqual([...received.keys()], ['keyword']);
  assert.equal(received.get('keyword'), TYPED);
});

test('shouldEncodeEveryField_whenTheLabSearchBuildsItsAddress', () => {
  const page = read('oscarMDS', 'Search.jsp');
  const script = slice(page, 'function onSubmitCheck() {', '$("#searchFrm").attr("action", url);', 'the lab search')
    .replace('<%=request.getContextPath()%>', '/carlos')
    .replace('<%= encodedProviderNo %>', '999998') + '\n}';
  assert.ok(!script.includes('<%'), 'the lab search script has a JSP expression this test does not know');

  const fields = {
    '#provfind': TYPED, '#lname': 'O%Brien & Sons', '#fname': TYPED, '#hnum': '9999 999 99%',
    '#startDate': '2026-01-01', '#endDate': '2026-12-31',
    "input[name='searchProviderAll']": '-1', "input[name='searchProviderAll']:checked": '-1',
    "input[name='status']": 'N', "input[name='status']:checked": 'N',
  };
  let action;
  const context = {
    check_date: () => true,
    $: (selector) => ({
      val: () => fields[selector],
      is: () => true,
      attr: (name, value) => { action = value; },
    }),
  };
  vm.createContext(context);
  vm.runInContext(script, context);
  vm.runInContext('onSubmitCheck()', context);

  const [route, query] = action.split('?');
  assert.equal(route, '/carlos/documentManager/inboxManage');
  assertDecodable(query, 'the lab search');
  assert.deepEqual(Object.fromEntries(new URLSearchParams(query)), {
    method: 'prepareForIndexPage', providerNo: '999998', searchProviderNo: TYPED,
    lname: 'O%Brien & Sons', fname: TYPED, hnum: '9999 999 99%',
    startDate: '2026-01-01', endDate: '2026-12-31', searchProviderAll: '-1', status: 'N',
  });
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
  const links = [...page.matchAll(/ViewLabValues\?testName=(<%=[^%]*%>)/g)].map((match) => match[1]);

  assert.ok(links.length >= 1, 'CMLDisplay.jsp no longer links a result to its history');
  for (const expression of links) {
    assert.match(expression, /^<%=\s*SafeEncode\.forUriComponent\(/, `${expression} writes the test name unencoded`);
  }
  assert.match(page, /<%@ page import="io\.github\.carlos_emr\.carlos\.utility\.SafeEncode" %>/);
});

test('shouldEncodeParametersAndRecoverOnFailure_whenBcBillingCodeIsSavedInline', () => {
  const page = read('billing', 'CA', 'BC', 'billingEditCode.jsp');
  const fnStart = page.indexOf('function saveCode(');
  const fnEnd = page.indexOf('</script>', fnStart);
  assert.ok(fnStart >= 0 && fnEnd > fnStart, 'saveCode is present in billingEditCode.jsp');
  const saveCodeScript = page.slice(fnStart, fnEnd);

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
  const context = {
    document: { getElementById: (id) => elements[id] },
    Math,
    JSON,
    alert: (msg) => alerts.push(msg),
    shownDate: (v) => String(v || ''),
    CarlosAjax: { request: (url, opts) => requests.push({ url, opts }) },
  };
  vm.createContext(context);
  vm.runInContext(saveCodeScript, context);
  vm.runInContext("saveCode(7, '00100', '10.00', '2026-01-01', '')", context);

  assert.equal(requests.length, 1);
  assert.equal(typeof requests[0].opts.parameters, 'object', 'parameters must be an object encoded by CarlosAjax');
  const encoded = new URLSearchParams(requests[0].opts.parameters).toString();
  assertDecodable(encoded, 'BC billingEditCode saveCode');
  assert.equal(new URLSearchParams(encoded).get('val'), '5% & +10');
  assert.equal(typeof requests[0].opts.onFailure, 'function', 'onFailure handler must restore Save button');

  // Verify onFailure restores save7 and hides working7
  requests[0].opts.onFailure();
  assert.equal(elements.working7.style.display, 'none');
  assert.equal(elements.save7.style.display, '');
  assert.equal(alerts.length, 1);

  // Verify non-JSON response in onSuccess also restores Save button instead of throwing
  elements.save7.style.display = 'none';
  elements.working7.style.display = '';
  requests[0].opts.onSuccess({ responseText: '<html>400 Bad Request</html>' });
  assert.equal(elements.working7.style.display, 'none');
  assert.equal(elements.save7.style.display, '');
  assert.equal(alerts.length, 2);
});

test('shouldEncodeEveryParameter_whenQueuedDocumentPreviewLoads', () => {
  const page = read('oscarMDS', 'documentsInQueues.jsp');
  const loader = slice(page, 'function showDocLab(', 'function createNewElement(', 'documentsInQueues showDocLab')
    .replaceAll('<%= request.getContextPath() %>', '/carlos');
  const body = loader.slice(0, loader.lastIndexOf('function createNewElement('));

  const calls = [];
  const context = {
    $: () => ({}),
    checkType: () => 'DOC',
    document: { getElementById: () => null },
    focusFirstDocLab: () => {},
    CarlosAjax: { updater: (target, url, opts) => calls.push({ target, url, opts }) },
  };
  vm.createContext(context);
  vm.runInContext(body, context);
  vm.runInContext("showDocLab('docViews', '42', '999998', '-1', 'N', 'FAKE-O%Brien & Sons #2 +1', '10')", context);

  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, '/carlos/documentManager/ViewShowDocument');
  assertDecodable(calls[0].opts.parameters, 'documentsInQueues showDocLab');
  assert.deepEqual(Object.fromEntries(new URLSearchParams(calls[0].opts.parameters)), {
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
  assert.match(page, /String url = request\.getContextPath\(\) \+ "\/lab\/CA\/BC\/ViewSearchReports\?cmd_search=search&provider_no="\s*\+\s*SafeEncode\.forUriComponent\(provider_no\)/);
  assert.match(page, /url \+= "&start=" \+ SafeEncode\.forUriComponent\(startParam\)/);
  assert.match(page, /url \+= "&end=" \+ SafeEncode\.forUriComponent\(endParam\)/);
  assert.doesNotMatch(page, /window\.opener\.open/);
  assert.match(page, /labReport = window\.open\('<%= request\.getContextPath\(\) %>\/lab\/CA\/BC\/ViewReport\?pid=' \+ encodeURIComponent\(pid\)/);
  assert.match(page, /if \(labReport\) \{\s*labReport\.focus\(\);\s*\}/);
});
