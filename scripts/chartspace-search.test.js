/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const { FakeDocument, byClass, make } = require('./chartspace-fake-dom.js');
const search = require('../src/main/webapp/js/chartspace/chartspace-search.js');

/** A box body with one list; each row is [visible text, data-tip]. */
function box(rows) {
  const doc = new FakeDocument();
  const body = make(doc, doc.body, 'div', { className: 'cs-block-body' });
  const list = make(doc, body, 'ul');
  rows.forEach(([text, tip]) => {
    const li = make(doc, list, 'li', tip ? { 'data-tip': tip } : {});
    const link = make(doc, li, 'a', { className: 'cs-row-title' });
    link.textContent = text;
  });
  return { body, rows: list.children };
}

test('queryOf trims, lowers and waits for two characters', () => {
  assert.equal(search.queryOf('  ECG '), 'ecg');
  assert.equal(search.queryOf('e'), '');
  assert.equal(search.queryOf(null), '');
  assert.equal(search.MIN_LENGTH, 2);
});

test('filter hides the rows that do not match and counts the ones that do', () => {
  const { body, rows } = box([['FAKE Metformin 500 mg'], ['FAKE Ramipril 5 mg'], ['FAKE Atorvastatin']]);
  assert.deepEqual(search.filter(body, 'mg'), { total: 3, matched: 2 });
  assert.deepEqual(rows.map((r) => r.hidden), [false, false, true]);
});

test('filter matches the detail card text too, so a row matches on what the provider can read', () => {
  const { body, rows } = box([['FAKE Penicillin', 'FAKE Penicillin\nHives'], ['FAKE Latex', 'FAKE Latex']]);
  assert.deepEqual(search.filter(body, 'hives'), { total: 2, matched: 1 });
  assert.equal(rows[0].hidden, false);
  assert.equal(rows[1].hidden, true);
  assert.match(rows[0].className, /\bcs-hit-tip\b/, 'nothing to mark in the row: it says to hover');
  search.filter(body, 'penicillin');
  assert.doesNotMatch(rows[0].className, /cs-hit-tip/, 'a row with a mark needs no edge');
  search.filter(body, '');
  assert.doesNotMatch(rows[0].className, /cs-hit-tip/);
});

test('filter marks every match with text nodes only, ignoring case', () => {
  const { body, rows } = box([['Echo: echo normal <b>']]);
  search.filter(body, 'echo');
  const hits = byClass(rows[0], 'cs-hit');
  assert.deepEqual(hits.map((h) => h.textContent), ['Echo', 'echo']);
  assert.equal(hits[0].tagName, 'MARK');
  assert.equal(rows[0].textContent, 'Echo: echo normal <b>', 'the text is unchanged, markup-like text stays text');
});

test('filter with an empty query shows every row again and puts the text back as it was', () => {
  const { body, rows } = box([['FAKE ECG sinus rhythm'], ['FAKE Holter']]);
  search.filter(body, 'ecg');
  assert.deepEqual(search.filter(body, ''), { total: 2, matched: 2 });
  assert.deepEqual(rows.map((r) => r.hidden), [false, false]);
  assert.equal(byClass(body, 'cs-hit').length, 0);
  const link = rows[0].children[0];
  assert.equal(link.childNodes.length, 1, 'the pieces a mark split are joined again');
  assert.equal(link.textContent, 'FAKE ECG sinus rhythm');
});

test('filter replaces the marks of an earlier search instead of nesting them', () => {
  const { body, rows } = box([['FAKE ECG sinus rhythm']]);
  search.filter(body, 'sinus');
  search.filter(body, 'sin');
  assert.deepEqual(byClass(rows[0], 'cs-hit').map((h) => h.textContent), ['sin']);
});

test('filter answers null for a box with no rows: a message or the Ocean toolbar', () => {
  const doc = new FakeDocument();
  const body = make(doc, doc.body, 'div');
  make(doc, body, 'p').textContent = 'No records';
  assert.equal(search.filter(body, 'records'), null);
});

test('filter shows the hover edge when the only marks are in screen-reader-only words', () => {
  const { body, rows } = box([['FAKE PSA']]);
  make(rows[0].ownerDocument, rows[0], 'span', { className: 'visually-hidden' }).textContent = 'Pending';
  search.filter(body, 'pend');
  assert.equal(rows[0].hidden, false);
  assert.match(rows[0].className, /\bcs-hit-tip\b/);
});

test('row highlights stay on the digits after a case expansion', () => {
  const { body } = box([['İ 10 mg']]);
  search.filter(body, '10');
  assert.equal(byClass(body, 'cs-hit')[0].textContent, '10');
  assert.equal(body.textContent, 'İ 10 mg');
});
