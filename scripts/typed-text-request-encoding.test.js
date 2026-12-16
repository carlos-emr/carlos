/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/**
 * Source tests for the pages that put what a user typed, a patient's name or a lab's test name
 * into a request without encoding it (issue #6991):
 *
 *  - WEB-INF/jsp/rx/ShowAllergies2.jsp: the allergy search posted its JSON as written.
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

test('shouldEncodeTheSearchJson_whenTheAllergySearchIsSent', () => {
  const page = read('rx', 'ShowAllergies2.jsp');
  const script = slice(page, 'var form = $("#searchAllergy2");',
    'sendSearchRequest(url, param, "#searchResultsContainer");', 'the allergy search request');
  assert.ok(!script.includes('<%') && !script.includes('${'), 'the allergy search script must stay free of JSP');

  // The search form: the typed text, a ticked type box, the UI-only "select all" box and an unticked box.
  const controls = [
    { name: 'searchString', type: 'text', value: TYPED },
    { name: 'type4', type: 'checkbox', checked: true },
    { name: 'typeSelectAll', type: 'checkbox', checked: true },
    { name: 'type3', type: 'checkbox', checked: false },
  ];
  const wrap = (el) => ({
    attr: (key) => (key === 'name' ? el.name : el.type),
    is: (selector) => (selector === ':checked' ? !!el.checked : selector === `:${el.type}`),
    val: () => el.value,
  });
  const sent = [];
  const context = {
    $: (target) => {
      if (target === '#searchAllergy2') {
        return {
          attr: () => '/carlos/rx/searchAllergy2',
          find: () => ({ each(callback) { controls.forEach((el) => callback.call(el)); } }),
        };
      }
      if (typeof target === 'string') { return { addClass() {} }; }
      return wrap(target);
    },
    sendSearchRequest: (url, param, target) => sent.push({ url, param, target }),
  };
  vm.createContext(context);
  vm.runInContext(script, context);

  assert.equal(sent.length, 1);
  assertDecodable(sent[0].param, 'the allergy search');
  // What the server reads: one jsonData parameter holding the whole search.
  const received = new URLSearchParams(sent[0].param);
  assert.deepEqual([...received.keys()], ['jsonData']);
  assert.deepEqual(JSON.parse(received.get('jsonData')), { searchString: TYPED, type4: true, submit: 'Search' });
});

test('shouldEncodeTheKeyword_whenADiagnosisCodeIsLookedUp', () => {
  const page = read('rx', 'prescribe.jsp');
  const request = slice(page, "data: 'method=search'", 'dataType: "json"', 'the diagnosis-code lookup');
  const expression = request.slice('data:'.length, request.lastIndexOf(','));

  const context = {
    idindex: '_2',
    jQuery: (selector) => ({
      find: () => ({ val: () => 'icd9' }),
      val: () => (selector === '#jsonDxSearch_2' ? TYPED : undefined),
    }),
  };
  vm.createContext(context);
  const data = vm.runInContext(`(${expression})`, context);

  assertDecodable(data, 'the diagnosis-code lookup');
  const received = new URLSearchParams(data);
  assert.equal(received.get('method'), 'searchICD9');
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

/** The inbox page's request builder, run with the values the server rendered into the page. */
function inboxContentQuery(values) {
  const page = read('oscarMDS', 'Index.jsp');
  const script = slice(page, 'function inboxParam(name, value) {', 'return query;', 'the inbox content request') + '\n}';
  assert.ok(!script.includes('<%') && !script.includes('${'), 'the inbox request builder must stay free of JSP');
  const context = {
    searchProviderNo: '-1', providerNo: '999998', searchStatus: 'N', page: 1, pageSize: 20, isListView: true,
    startDate: '', endDate: '', firstName: '', lastName: '', hin: '', abnormalStatus: 'L',
    selected_category: 1, selected_category_patient: '', selected_category_type: '', oldestLab: undefined,
    ...values,
  };
  vm.createContext(context);
  vm.runInContext(script, context);
  return vm.runInContext('getQuery()', context);
}

test('shouldEncodeTheSearchText_whenTheInboxAsksForItsList', () => {
  // The six list views repeat the search; each one must send it encoded.
  const views = { 1: 'all', 2: 'documents', 3: 'labs', 4: 'normal', 5: 'abnormal', 8: 'hrms' };
  for (const [category, view] of Object.entries(views)) {
    const query = inboxContentQuery({
      selected_category: Number(category), firstName: TYPED, lastName: 'O%Brien & Sons', hin: '9999 999 99%',
      startDate: '2026-01-01', endDate: '2026-12-31', searchProviderNo: TYPED,
    });

    assertDecodable(query, `the inbox ${view} list`);
    const received = new URLSearchParams(query);
    assert.equal(received.get('method'), 'prepareForContentPage');
    assert.equal(received.get('view'), view);
    assert.equal(received.get('fname'), TYPED);
    assert.equal(received.get('lname'), 'O%Brien & Sons');
    assert.equal(received.get('hnum'), '9999 999 99%');
    assert.equal(received.get('searchProviderNo'), TYPED);
    assert.equal(received.get('startDate'), '2026-01-01');
    assert.equal(received.get('endDate'), '2026-12-31');
    // Each parameter is sent once: an unencoded "&" would have started another one.
    assert.equal(new Set(received.keys()).size, [...received.keys()].length, `the inbox ${view} list repeats a parameter`);
  }
});

test('shouldSendTheSameRequestAsBefore_whenNothingInTheInboxNeedsEncoding', () => {
  // The address an inbox with no search has always asked for, parameter by parameter.
  assert.equal(inboxContentQuery({}),
    'method=prepareForContentPage&searchProviderNo=-1&providerNo=999998&status=N&page=1&pageSize=20'
    + '&isListView=true&startDate=&endDate=&view=all&fname=&lname=&hnum=');
  assert.equal(inboxContentQuery({ selected_category: 2, isListView: false, page: 3, pageSize: 5, oldestLab: '2026-03-04' }),
    'method=prepareForContentPage&searchProviderNo=-1&providerNo=999998&status=N&page=3&pageSize=5'
    + '&isListView=false&startDate=&endDate=&view=documents&fname=&lname=&hnum=&abnormalStatus=L&newestDate=2026-03-04');
  assert.equal(inboxContentQuery({ selected_category: 6, selected_category_patient: '42' }),
    'method=prepareForContentPage&searchProviderNo=-1&providerNo=999998&status=N&page=1&pageSize=20'
    + '&isListView=true&startDate=&endDate=&view=all&demographicNo=42');
  assert.equal(inboxContentQuery({ selected_category: 7, selected_category_patient: '42', selected_category_type: 'HRM' }),
    'method=prepareForContentPage&searchProviderNo=-1&providerNo=999998&status=N&page=1&pageSize=20'
    + '&isListView=true&startDate=&endDate=&demographicNo=42&view=hrms');
});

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

