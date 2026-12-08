/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/**
 * Source tests for four pages that put what a user typed, or a lab's test name, into a request
 * without encoding it (issue #6991):
 *
 *  - WEB-INF/jsp/rx/ShowAllergies2.jsp: the allergy search posted its JSON as written.
 *  - WEB-INF/jsp/rx/prescribe.jsp: the diagnosis-code lookup appended the typed keyword.
 *  - WEB-INF/jsp/oscarMDS/Search.jsp: the lab search appended names, health number and dates.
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

test('shouldEncodeTheTestName_whenALabPageLinksToItsHistory', () => {
  const page = read('lab', 'CA', 'ON', 'CMLDisplay.jsp');
  const links = [...page.matchAll(/ViewLabValues\?testName=(<%=[^%]*%>)/g)].map((match) => match[1]);

  assert.ok(links.length >= 1, 'CMLDisplay.jsp no longer links a result to its history');
  for (const expression of links) {
    assert.match(expression, /^<%=\s*SafeEncode\.forUriComponent\(/, `${expression} writes the test name unencoded`);
  }
  assert.match(page, /<%@ page import="io\.github\.carlos_emr\.carlos\.utility\.SafeEncode" %>/);
});
