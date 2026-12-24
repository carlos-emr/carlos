/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const tip = require('../src/main/webapp/js/chartspace/chartspace-tip.js');

test('row detail keeps the non-empty parts, one per line, and ignores anything that is not text', () => {
  assert.equal(tip.tipText(['FAKE x-ray', '', '  ', null, 'radiology', 3, undefined]), 'FAKE x-ray\nradiology');
  assert.equal(tip.tipText([]), '');
  assert.equal(tip.tipText(null), '');
  assert.equal(tip.tipText(['FAKE subject', '2025-01-02', ' FAKE subject ']), 'FAKE subject\n2025-01-02', 'a repeated line once');
});

test('the card goes under the row, inside the window', () => {
  assert.deepEqual(tip.place({ left: 100, top: 50, bottom: 68 }, 200, 40, 1000, 800), { left: 100, top: 70 });
  assert.deepEqual(tip.place({ left: 900, top: 50, bottom: 68 }, 200, 40, 1000, 800), { left: 796, top: 70 }, 'kept off the right edge');
  assert.deepEqual(tip.place({ left: -20, top: 50, bottom: 68 }, 200, 40, 1000, 800), { left: 4, top: 70 }, 'kept off the left edge');
});

test('the card goes above a row near the bottom of the window, never above the top', () => {
  assert.deepEqual(tip.place({ left: 10, top: 760, bottom: 778 }, 200, 60, 1000, 800), { left: 10, top: 698 });
  assert.deepEqual(tip.place({ left: 10, top: 30, bottom: 48 }, 200, 900, 1000, 800), { left: 10, top: 4 });
});

test('a card wider than the window starts at its left margin', () => {
  assert.deepEqual(tip.place({ left: 10, top: 10, bottom: 28 }, 1200, 40, 1000, 800), { left: 4, top: 30 });
});

test('each box has one non-link tab stop, skipping filtered and linked rows', () => {
  const rows = [false, true, false, false].map((hidden, i) => ({
    hidden, getAttribute: () => 'FAKE', querySelector: () => i === 2 ? {} : null
  }));
  const body = { querySelectorAll: () => rows };
  assert.deepEqual(tip.prepare(body), [rows[0], rows[3]]);
  assert.deepEqual(rows.map(row => row.tabIndex), [0, undefined, undefined, -1]);
  tip.prepare(body, rows[3]);
  assert.deepEqual(rows.map(row => row.tabIndex), [-1, undefined, undefined, 0]);
  rows[3].hidden = true;
  tip.prepare(body);
  assert.equal(rows[0].tabIndex, 0);
});
