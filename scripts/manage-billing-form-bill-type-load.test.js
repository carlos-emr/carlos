/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Run the production manageBillingform.js openType handler. Only the DOM and
// transport are synthetic (#7154 D4).
const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/billing/CA/ON/manageBillingform.js'), 'utf8');

function load(response) {
  let html = '';
  let text = '';
  let loadTurn = 0;
  const attributes = new Map();
  const panel = {
    style: { display: '' },
    get innerHTML() { return html; },
    set innerHTML(value) { html = value; text = ''; },
    get textContent() { return text; },
    set textContent(value) { text = value; html = ''; },
    setAttribute(name, value) { attributes.set(name, value); },
    getAttribute(name) { return attributes.get(name); },
    removeAttribute(name) { attributes.delete(name); },
  };
  const requests = [];
  const starters = {};
  const clickActions = {};
  const context = {
    URLSearchParams,
    String,
    Error,
    window: { self: { location: { href: '/carlos/billing/CA/ON/ManageBillingform' } }, history: { go() {} } },
    document: { getElementById: id => (id === 'manage_type' ? panel : null), forms: {} },
    carlosPage: {
      start: (name, fn) => { starters[name] = fn; },
      on: (type, handlers) => { if (type === 'click') Object.assign(clickActions, handlers); },
      load: async (target, url) => {
        const turn = ++loadTurn;
        requests.push({ url, options: { method: 'get' } });
        const answer = await (typeof response === 'function' ? response() : response);
        if (turn !== loadTurn) return;
        if (!answer.ok) throw Object.assign(new Error('The answer has the status ' + answer.status), { status: answer.status });
        const body = await answer.text();
        if (turn !== loadTurn) return;
        target.innerHTML = body;
      },
    },
  };
  vm.runInNewContext(source, context);
  starters['billing.manageForm']({
    dataset: {
      billtypeUrl: '/carlos/billing/CA/ON/ManageBillingformBilltype',
      msgLoadBillTypeFailed: 'The bill type could not be loaded.',
    },
  });
  return {
    panel,
    requests,
    manageType: (typeId, typeName) => clickActions['billing.manageForm.openType'](
      { dataset: { typeId, typeName } },
      { preventDefault() {} }
    ),
  };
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
