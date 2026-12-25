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

/** Submits the page's form with this price: whether it is sent, and how often the clerk was told why not. */
function submit(page, price) {
  const source = fs.readFileSync(path.join(PAGES, page), 'utf8');
  const script = source.match(/<script type="text\/javascript">([\s\S]*?function checkUnits[\s\S]*?)<\/script>/);
  assert.ok(script, `${page} checks its form`);
  let told = 0;
  const context = {
    alert: () => { told += 1; },
    document: { BillingAddCodeForm: { value: { value: price, focus() {} } } },
  };
  return { sent: vm.runInNewContext(`${script[1]}\ncheckUnits();`, context), told };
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
function refusedSave(responseText) {
  const source = fs.readFileSync(path.join(PAGES, 'billingEditCode.jsp'), 'utf8');
  const start = source.indexOf('function saveCode(');
  const script = source.slice(start, source.indexOf('</script>', start));
  const elements = {};
  const told = [];
  const context = {
    alert: (text) => told.push(text),
    document: { getElementById: (id) => (elements[id] ||= { style: {}, value: '' }) },
    CarlosAjax: { request: (url, options) => options.onFailure({ status: 400, responseText }) },
  };
  vm.runInNewContext(`${script}\nsaveCode('1');`, context);
  return { told, canSaveAgain: elements.save1.style.display === '' };
}

test('billingEditCode.jsp shows why the server refused the price', () => {
  assert.deepEqual(refusedSave('{"error":"FAKE reason"}'), { told: ['FAKE reason'], canSaveAgain: true });
});

test('billingEditCode.jsp keeps its general message for any other failure', () => {
  for (const answer of ['', '<html>CARLOS Error</html>', '{}', undefined]) {
    assert.deepEqual(refusedSave(answer),
      { told: ['Unable to save billing code. Please verify the values and try again.'], canSaveAgain: true });
  }
});
