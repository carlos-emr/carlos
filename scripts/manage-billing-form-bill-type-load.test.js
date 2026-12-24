/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Run the production manageType() from the Ontario Manage Billing Form page. Only the DOM and
// transport are synthetic (#7154 D4).
const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/manageBillingform.jsp'), 'utf8');
const start = jsp.indexOf('function manageType(');
const end = jsp.indexOf('function postToPopup(');
assert.ok(start > 0 && end > start, 'manageType must be present in the page');
const source = jsp.slice(start, end).replace(/\$\{pageContext\.request\.contextPath\}/g, '/carlos');

function load(response) {
  let html = '';
  let text = '';
  const attributes = new Map();
  const panel = {
    get innerHTML() { return html; },
    set innerHTML(value) { html = value; text = ''; },
    get textContent() { return text; },
    set textContent(value) { text = value; html = ''; },
    setAttribute(name, value) { attributes.set(name, value); },
    getAttribute(name) { return attributes.get(name); },
    removeAttribute(name) { attributes.delete(name); },
  };
  const requests = [];
  const context = {
    URLSearchParams,
    String,
    Error,
    msgLoadBillTypeFailed: 'The bill type could not be loaded.',
    document: { getElementById: id => (id === 'manage_type' ? panel : null) },
    fetch: (url, options) => { requests.push({ url, options }); return Promise.resolve(typeof response === "function" ? response() : response); },
    showManageType: () => {},
  };
  vm.runInNewContext(source, context);
  return { panel, requests, manageType: context.manageType };
}

const settle = () => new Promise(resolve => setTimeout(resolve, 0));

test('shouldEncodeTheWholeServiceTypeName_forAmpersandHashPlusAndPercent', async () => {
  const name = 'A&B #1 +x 100%';
  const page = load({ ok: true, status: 200, text: () => Promise.resolve('<b>ok</b>') });
  page.manageType('Z01', name);
  await settle();
  assert.equal(page.requests.length, 1);
  const [base, query] = page.requests[0].url.split('?');
  assert.equal(base, '/carlos/billing/CA/ON/ManageBillingformBilltype');
  assert.equal(page.requests[0].options.method, 'get');
  assert.equal(query, 'type_id=Z01&type_name=A%26B+%231+%2Bx+100%25');
  assert.deepEqual([...new URLSearchParams(query).entries()],
    [['type_id', 'Z01'], ['type_name', name]]);
});

test('shouldShowTheFailureMessageAsText_whenTheResponseIsNotOk', async () => {
  const page = load({ ok: false, status: 403, text: () => Promise.resolve('<html>error page</html>') });
  page.manageType('Z01', 'Form');
  await settle();
  assert.equal(page.panel.textContent, 'The bill type could not be loaded.');
  assert.equal(page.panel.innerHTML, '');
});

test('shouldPutTheReturnedHtmlInThePanel_whenTheResponseIsOk', async () => {
  const page = load({ ok: true, status: 200, text: () => Promise.resolve('<select>x</select>') });
  page.manageType('Z01', 'Form');
  await settle();
  assert.equal(page.panel.innerHTML, '<select>x</select>');
  assert.equal(page.panel.textContent, '');
});

test('a late failure leaves the newer bill type open', async () => {
  let finishFirst;
  const first = new Promise(resolve => { finishFirst = resolve; });
  const responses = [first, { ok: true, text: async () => '<select>B</select>' }];
  const page = load(() => responses.shift());
  page.manageType('A', 'First');
  page.manageType('B', 'Second');
  await settle();
  finishFirst({ ok: false, status: 500 });
  await settle();
  assert.equal(page.panel.textContent, '');
  assert.equal(page.panel.innerHTML, '<select>B</select>');
});

test('selecting a different form removes the old change and delete controls while loading', async () => {
  let finishSecond;
  const second = new Promise(resolve => { finishSecond = resolve; });
  const firstHtml = '<input name="bill_servicetype" value="A"><button>Change</button><button>Delete</button>';
  const secondHtml = '<input name="bill_servicetype" value="B"><button>Change</button><button>Delete</button>';
  const responses = [{ ok: true, text: async () => firstHtml }, second];
  const page = load(() => responses.shift());
  page.manageType('A', 'First');
  await settle();
  assert.equal(page.panel.innerHTML, firstHtml);

  page.manageType('B', 'Second');
  assert.equal(page.panel.innerHTML, '');
  assert.equal(page.panel.getAttribute('aria-busy'), 'true');

  finishSecond({ ok: true, text: async () => secondHtml });
  await settle();
  assert.equal(page.panel.innerHTML, secondHtml);
  assert.equal(page.panel.getAttribute('aria-busy'), undefined);
});

test('an older response cannot restore its controls or clear a newer pending state', async () => {
  let finishFirst;
  let finishSecond;
  const first = new Promise(resolve => { finishFirst = resolve; });
  const second = new Promise(resolve => { finishSecond = resolve; });
  const responses = [first, second];
  const page = load(() => responses.shift());
  page.manageType('A', 'First');
  page.manageType('B', 'Second');
  finishFirst({ ok: true, text: async () => '<button>Delete A</button>' });
  await settle();
  assert.equal(page.panel.innerHTML, '');
  assert.equal(page.panel.getAttribute('aria-busy'), 'true');

  finishSecond({ ok: false, status: 500 });
  await settle();
  assert.equal(page.panel.textContent, 'The bill type could not be loaded.');
  assert.equal(page.panel.innerHTML, '');
  assert.equal(page.panel.getAttribute('aria-busy'), undefined);
});
