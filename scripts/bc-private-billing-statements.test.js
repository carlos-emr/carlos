/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Behaviour of js/bc-private-billing-statements.js, the script of the BC private statement list and
 * its print preview (WEB-INF/jsp/billing/CA/BC/privateBilling).
 *
 * The list has no paging and offers Select All, so one print can name every open statement. The
 * packaged server refuses an address over 16 KB, about 220 statements, with a bare HTTP 400; the
 * selection therefore goes to the preview in the body of a POST.
 *
 * Run with:
 *   node --test scripts/bc-private-billing-statements.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const PAGES = path.join(WEBAPP, 'WEB-INF', 'jsp', 'billing', 'CA', 'BC', 'privateBilling');
const SCRIPT = fs.readFileSync(path.join(WEBAPP, 'js', 'bc-private-billing-statements.js'), 'utf8');
const LIST_URL = '/carlos/billing/CA/BC/privateBilling/Statements';
const PREVIEW_URL = '/carlos/billing/CA/BC/privateBilling/StatementPreview';

function element(properties = {}) {
  const listeners = {};
  return {
    dataset: {}, checked: false, disabled: false, value: '',
    addEventListener(type, listener) { (listeners[type] ||= []).push(listener); },
    fire(type) { (listeners[type] || []).forEach((listener) => listener.call(this)); },
    ...properties,
  };
}

/** Runs the script on a page of these elements and records where it goes and what it posts. */
function open(byId, byClass = {}) {
  const visited = [];
  const posted = [];
  const window = {
    location: { assign(address) { visited.push(address); } },
    carlosPostForm(action, fields) { posted.push({ action, fields: { ...fields } }); return Promise.resolve(); },
  };
  const context = {
    window, URLSearchParams,
    carlosPostForm: window.carlosPostForm,
    document: {
      readyState: 'complete',
      getElementById(id) { return byId[id] || null; },
      querySelectorAll(selector) { return byClass[selector] || []; },
    },
  };
  vm.createContext(context);
  vm.runInContext(SCRIPT, context);
  return { visited, posted };
}

function statementList(count) {
  const statement = (index) => ({ demographicNo: String(1000 + index), recipientId: index % 2 ? String(100 + index) : '' });
  const list = {
    clinic: element(), print: element(), all: element(), provider: element({ value: '999998' }),
    boxes: Array.from({ length: count }, (_, index) => element({ dataset: statement(index) })),
    buttons: Array.from({ length: count }, (_, index) => element({ dataset: statement(index) })),
  };
  const page = open({
    'carlos-bc-private-billing-container': element({
      dataset: { listUrl: LIST_URL, previewUrl: PREVIEW_URL, providerId: 'V1' } }),
    'carlos-bc-provider-filter': list.provider,
    'carlos-bc-bill-to-clinic': list.clinic,
    'carlos-bc-print-selected': list.print,
    'carlos-bc-select-all': list.all,
  }, { '.carlos-bc-statement-checkbox': list.boxes, '.carlos-bc-print-row': list.buttons });
  return { ...list, ...page };
}

test('Select All and Print posts every statement, however many are open', () => {
  const page = statementList(230);
  page.all.checked = true;
  page.all.fire('change');
  assert.equal(page.print.disabled, false);

  page.print.fire('click');

  assert.deepEqual(page.visited, [], 'the selection must not become part of an address');
  assert.equal(page.posted.length, 1);
  assert.equal(page.posted[0].action, PREVIEW_URL);
  assert.equal(page.posted[0].fields.billToClinic, 'false');
  assert.equal(page.posted[0].fields.providerId, 'V1');
  const selection = JSON.parse(page.posted[0].fields.billIds);
  assert.equal(selection.length, 230);
  assert.deepEqual(selection.slice(0, 2), [
    { demographicNumber: 1000, recipientId: '' }, { demographicNumber: 1001, recipientId: '101' }]);
});

test('a row prints its own statement, billed to the clinic when that is ticked', () => {
  const page = statementList(3);
  page.clinic.checked = true;

  page.buttons[1].fire('click');

  assert.deepEqual(page.visited, []);
  assert.deepEqual(page.posted, [{ action: PREVIEW_URL, fields: {
    billIds: '[{"demographicNumber":1001,"recipientId":"101"}]', billToClinic: 'true', providerId: 'V1' } }]);
});

test('Print Selected without a selection sends nothing', () => {
  const page = statementList(2);
  page.print.fire('click');

  assert.deepEqual([page.visited, page.posted], [[], []]);
});

test('Bill To Clinic on the preview posts the same statements again', () => {
  const billIds = JSON.stringify(Array.from({ length: 230 }, (_, index) => ({ demographicNumber: 1000 + index, recipientId: '55' })));
  const toggle = element({ checked: true });
  const page = open({
    bcPrivateBillingPreviewToolbar: element({
      dataset: { listUrl: LIST_URL, previewUrl: PREVIEW_URL, billIds, providerId: 'V1' } }),
    cbPreviewBillToClinic: toggle,
  });

  toggle.fire('change');
  toggle.checked = false;
  toggle.fire('change');

  assert.deepEqual(page.visited, []);
  assert.deepEqual(page.posted, ['true', 'false'].map((billToClinic) => ({
    action: PREVIEW_URL, fields: { billIds, billToClinic, providerId: 'V1' } })));
});

test('Go Back returns to the list of the same provider', () => {
  for (const [providerId, query] of [['V1', 'providerId=V1'], ['%', 'providerId=%25'], ['A&B', 'providerId=A%26B']]) {
    const back = element();
    const page = open({
      bcPrivateBillingPreviewToolbar: element({
        dataset: { listUrl: LIST_URL, previewUrl: PREVIEW_URL, billIds: '[]', providerId } }),
      btnBackToStatements: back,
    });

    back.fire('click');

    assert.deepEqual(page.visited, [`${LIST_URL}?${query}`]);
  }
});

/** A browser that returns to the list can put another provider back into the select than the rows are for. */
test('a print is for the provider the list was made for, not for the one now in the select', () => {
  const page = statementList(1);
  assert.equal(page.provider.value, '999998');

  page.buttons[0].fire('click');

  assert.equal(page.posted[0].fields.providerId, 'V1');
});

test('the provider filter still opens the list by its address', () => {
  const page = statementList(1);
  page.provider.fire('change');

  assert.deepEqual(page.visited, [`${LIST_URL}?providerId=999998`]);
  assert.deepEqual(page.posted, []);
});

test('both pages load the script that sends a form with the CSRF token first', () => {
  for (const name of ['viewStatement.jsp', 'printPreview.jsp']) {
    const sources = [...fs.readFileSync(path.join(PAGES, name), 'utf8').matchAll(/<(?:carlos:)?script\b[^>]*\bsrc="([^"]*)"/g)]
      .map((match) => match[1]);
    const helper = sources.findIndex((src) => src.endsWith('/share/javascript/carlosCsrfForm.js'));
    const own = sources.findIndex((src) => src.endsWith('/js/bc-private-billing-statements.js'));
    assert.ok(helper >= 0 && helper < own, `${name} loads ${JSON.stringify(sources)}`);
  }
});
