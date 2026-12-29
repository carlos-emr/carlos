/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the requests of the BC MSP Quick Billing page
 * (WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp).
 *
 * "add" sends the line as JSON in the parameter `data`: the patient's name and number and the
 * diagnosis code. A browser keeps the address of every page it opens in its history, also of a
 * POST, so the line belongs in the body of the form and never in the address.
 *
 * Run with:
 *   node --test scripts/bc-quick-billing-form-post.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC', 'quickBillingBC.jsp');
const SOURCE = fs.readFileSync(PAGE, 'utf8');
const LINE = { ptName: 'FAKE-Beta, Bob', ptNumber: '2', billingCode: '00100', halfBilling: '1.0', dxCode1: '401' };

function between(from, to) {
  const start = SOURCE.indexOf(from);
  const end = SOURCE.indexOf(to, start);
  assert.ok(start > 0 && end > start, `quickBillingBC.jsp no longer has the script from "${from}" to "${to}"`);
  return SOURCE.slice(start, end);
}

/** The page's add handler and removeBill(), unchanged but for the context path. */
function pageScript() {
  const script = [
    between('$.fn.serializeObject = function', '// for adding patient to billing list.'),
    between('$("#addDemo").click(', '// for incremental patient search'),
    between('function removeBill(bill) {', '</script>'),
  ].join('\n').replaceAll('${carlos:forJavaScript(oscar_context_path)}', '/carlos');
  assert.ok(!/\$\{|<%/.test(script), 'the script under test must not hold other JSP expressions');
  return script;
}

/** The hidden fields the page itself writes into the form, with their disabled state. */
function hiddenFields() {
  return [...SOURCE.matchAll(/<input type="hidden"[^>]*>/g)].map(([tag]) => ({
    id: /\bid="([^"]*)"/.exec(tag)?.[1],
    name: /\bname="([^"]*)"/.exec(tag)?.[1],
    value: '',
    disabled: /\bdisabled\b/.test(tag),
  }));
}

/** A small jQuery: only what the page's add and remove handlers use on one form. */
function quickBillingPage() {
  const fields = hiddenFields();
  for (const [name, value] of Object.entries(LINE)) {
    const known = fields.find((field) => field.name === name);
    if (known) known.value = value;
    else fields.push({ id: name, name, value, disabled: false });
  }
  const form = { action: '/carlos/saveQuickBillingBC' };
  const sent = [];
  const handlers = {};
  const wrap = (selector) => {
    const field = typeof selector === 'string' ? fields.find((one) => `#${one.id}` === selector) : undefined;
    const self = Object.create($.fn);
    return Object.assign(self, {
      click(handler) { handlers[selector] = handler; return self; },
      focus() { return self; },
      val(value) {
        if (value === undefined) return field?.value;
        if (field) field.value = String(value);
        return self;
      },
      prop(name, value) {
        if (value === undefined) return field?.[name];
        if (field) field[name] = value;
        return self;
      },
      attr(name, value) {
        assert.equal(selector, '#quickBillingForm');
        form[name] = value;
        return self;
      },
      // As in a browser: a disabled control is neither serialized nor sent.
      serializeArray() { return fields.filter((one) => !one.disabled).map(({ name, value }) => ({ name, value })); },
      submit() {
        assert.equal(selector, '#quickBillingForm');
        sent.push({
          address: form.action,
          body: Object.fromEntries(fields.filter((one) => !one.disabled).map(({ name, value }) => [name, value])),
        });
        return self;
      },
    });
  };
  const $ = (selector) => wrap(selector);
  $.fn = {};
  $.each = (list, visit) => list.forEach((item, index) => visit.call(item, index, item));
  const context = {
    $, document: { quickBillingForm: form }, encodeURIComponent, JSON,
    alert(text) { assert.fail(`unexpected alert: ${text}`); },
  };
  vm.createContext(context);
  vm.runInContext(pageScript(), context);
  return {
    field: (name) => fields.find((one) => one.name === name),
    add() { handlers['#addDemo'](); return sent.at(-1); },
    remove(row) { context.removeBill(row); return sent.at(-1); },
  };
}

test('adding a line posts it in the form body, with nothing about the patient in the address', () => {
  const request = quickBillingPage().add();

  assert.equal(request.address, '/carlos/quickBillingBC');
  assert.deepEqual(JSON.parse(request.body.data), LINE);
});

test('a line added after going back to the page holds that line only', () => {
  // Going back can bring the page back exactly as it was when the first line was sent.
  const page = quickBillingPage();
  page.add();
  page.field('ptName').value = 'FAKE-Gamma, Gail';
  page.field('ptNumber').value = '3';

  assert.deepEqual(JSON.parse(page.add().body.data), { ...LINE, ptName: 'FAKE-Gamma, Gail', ptNumber: '3' });
});

test('removing a line after going back removes it and does not add the earlier line again', () => {
  // The controller reads `data` before `remove`.
  const page = quickBillingPage();
  page.add();

  const request = page.remove('0');
  assert.equal(request.address, '/carlos/quickBillingBC?remove=0');
  assert.equal(request.body.data, undefined);
});
