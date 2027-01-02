/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The two BC pages that add a service code (billingAddCode.jsp, billingAddPrivateCode.jsp) refuse a price that is not
 * an amount before they post it, by the same rule as the server. Runs each page's own check.
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const PAGES = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC');
const SCRIPTS = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'billing', 'CA', 'BC');

/** Submits the page's form with this price: whether it is sent, and how often the clerk was told why not. */
function submit(page, price) {
  const pageSource = fs.readFileSync(path.join(PAGES, page), 'utf8');
  assert.match(pageSource, /<carlos:script\s+src="\/js\/billing\/CA\/BC\/billingAddCode\.js"/,
    `${page} loads billingAddCode.js`);
  assert.match(pageSource, /data-on-submit="billing\.bc\.fee\.checkUnits"/,
    `${page} checks its form on submit`);
  const script = fs.readFileSync(path.join(SCRIPTS, 'billingAddCode.js'), 'utf8');
  const handlers = {};
  let told = 0;
  let prevented = false;
  const context = {
    window: { alert: () => { told += 1; }, location: { assign() {} } },
    document: { BillingAddCodeForm: { value: { value: price, focus() {} } } },
    carlosPage: {
      on: (type, map) => {
        if (type === 'submit') Object.assign(handlers, map);
      },
    },
  };
  vm.runInNewContext(script, context);
  assert.equal(typeof handlers['billing.bc.fee.checkUnits'], 'function', 'billingAddCode.js registers checkUnits');
  const sent = handlers['billing.bc.fee.checkUnits'](
    { dataset: { invalidPriceMessage: 'FAKE invalid price' } },
    { preventDefault: () => { prevented = true; } },
  );
  assert.equal(sent, !prevented, 'a refusal calls preventDefault');
  return { sent, told };
}

for (const page of ['billingAddCode.jsp', 'billingAddPrivateCode.jsp']) {
  test(`${page} keeps a price that is not an amount`, () => {
    for (const price of ['', ' ', '.', 'twelve', '12,50', '12.5.0', '-1', '12.345', '1e3', '123456.78']) {
      assert.deepEqual(submit(page, price), { sent: false, told: 1 }, `for ${JSON.stringify(price)}`);
    }
  });

  test(`${page} sends an amount`, () => {
    for (const price of ['12.34', ' 40 ', '0', '.5', '99999.99']) {
      assert.deepEqual(submit(page, price), { sent: true, told: 0 }, `for ${JSON.stringify(price)}`);
    }
  });
}

/** Saves a row of the Edit page and answers it with this failure: what the clerk is told, and whether Save is back. */
async function refusedSave(responseText) {
  const pageSource = fs.readFileSync(path.join(PAGES, 'billingEditCode.jsp'), 'utf8');
  assert.match(pageSource, /<carlos:script\s+src="\/js\/billing\/CA\/BC\/billingEditCode\.js"/,
    'billingEditCode.jsp loads billingEditCode.js');
  assert.match(pageSource, /data-on-click="billing\.bc\.fee\.save"/,
    'billingEditCode.jsp binds the save action');
  const script = fs.readFileSync(path.join(SCRIPTS, 'billingEditCode.js'), 'utf8');
  const elements = {};
  const told = [];
  const handlers = {};
  const context = {
    URLSearchParams,
    window: {
      alert: (text) => told.push(text),
      CarlosCsrf: { token: async () => 'FAKE-csrf-token' },
      fetch: async () => ({ ok: false, status: 400, text: async () => responseText }),
    },
    document: { getElementById: (id) => (elements[id] ||= { style: {}, value: '' }) },
    carlosPage: {
      on: (type, map) => {
        if (type === 'click') Object.assign(handlers, map);
      },
    },
  };
  vm.runInNewContext(script, context);
  assert.equal(typeof handlers['billing.bc.fee.save'], 'function', 'billingEditCode.js registers save');
  handlers['billing.bc.fee.save']({ dataset: { rowId: '1' } }, { preventDefault() {} });
  await new Promise((resolve) => setImmediate(resolve));
  return { told, canSaveAgain: elements.save1.style.display === '' };
}

test('billingEditCode.jsp shows why the server refused the price', async () => {
  assert.deepEqual(await refusedSave('{"error":"FAKE reason"}'), { told: ['FAKE reason'], canSaveAgain: true });
});

test('billingEditCode.jsp keeps its general message for any other failure', async () => {
  for (const answer of ['', '<html>CARLOS Error</html>', '{}', undefined]) {
    assert.deepEqual(await refusedSave(answer),
      { told: ['Unable to save billing code. Please verify the values and try again.'], canSaveAgain: true });
  }
});
