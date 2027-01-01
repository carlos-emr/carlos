/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Ontario Batch Billing: a Generate refused because some ticked rows were already billed on the service date comes
// back with those rows marked and unticked, and the others still ticked. Select All used to tick every row again,
// the refused ones included, so the next Generate was refused once more and nothing was billed. The rows the
// refusal was about now carry data-refused, and Select All leaves them unticked (they can still be ticked by hand).
// The browser check billing-on-batch-percentage-limit runs this against the server.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/batchBilling.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/billing/CA/ON/batchBilling.js'), 'utf8');

function slice(source, from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `${from} .. ${to}`);
  return source.slice(start, end);
}

// The page's selectAll over rows given as [checked, refused] pairs; returns the page and its rows.
function page(rows) {
  const boxes = rows.map(([checked, refused]) => ({
    checked,
    hasAttribute: (name) => name === 'data-refused' && refused,
  }));
  const context = { document: { getElementsByName: (name) => (name === 'bill' ? boxes : []) } };
  vm.createContext(context);
  vm.runInContext(slice(script, '    var selected = false;', '    function showProvider('), context);
  return { context, boxes, ticked: () => boxes.map((box) => box.checked) };
}

test('Select All ticks every row but the ones the last Generate refused', () => {
  // A refused Generate: the first row was already billed (marked, unticked), the second still ticked, the third
  // never ticked.
  const p = page([[false, true], [true, false], [false, false]]);

  p.context.selectAll();

  assert.deepEqual(p.ticked(), [false, true, true]);
});

test('Select All a second time unticks every row, a refused row ticked by hand included', () => {
  const p = page([[false, true], [true, false], [false, false]]);

  p.context.selectAll();
  p.boxes[0].checked = true; // ticked by hand
  p.context.selectAll();

  assert.deepEqual(p.ticked(), [false, false, false]);
});

test('with no refusal Select All ticks every row, as before', () => {
  const p = page([[false, false], [false, false]]);

  p.context.selectAll();

  assert.deepEqual(p.ticked(), [true, true]);
});

test('the rows the refusal was about are marked for Select All, the others are not', () => {
  const checkbox = slice(jsp, '<input type="checkbox"\n                           name="bill"', '>\n');
  assert.match(checkbox, /\$\{__row\.refused \? ' data-refused="true"' : ''\}/,
    'a refused row carries data-refused');
  assert.match(checkbox, /\$\{__row\.checked \? ' checked' : ''\}/, 'a row still ticked stays ticked');
  assert.equal((checkbox.match(/data-refused/g) || []).length, 1, 'only the refused branch writes the marker');
});
