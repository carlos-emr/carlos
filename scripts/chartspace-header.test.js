/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const header = require('../src/main/webapp/js/chartspace/chartspace-header.js');
const { FakeDocument, byClass, make } = require('./chartspace-fake-dom.js');

const JAVA = path.join(__dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'chartspace',
  'ChartSpaceHeaderItem.java');
const LABELS = { hin: 'HIN', city: 'City', email: 'Email', phone: 'Phone', name: 'Patient name' };

test('the page knows the same header items, of the same kinds, as ChartSpaceHeaderItem', () => {
  const java = fs.readFileSync(JAVA, 'utf8');
  const items = Array.from(java.matchAll(/^\s+[A-Z_]+\("(\w+)", Kind\.([A-Z]+)\)/gm), (m) => [m[1], m[2].toLowerCase()]);
  assert.ok(items.length > 20);
  assert.deepEqual(Object.entries(header.ITEMS), items);
  const defaults = /DEFAULT_ROWS = List\.of\(List\.of\(([^)]*)\)\)/.exec(java)[1].replace(/\s+/g, ' ');
  const ids = defaults.split(',').map((ref) => ref.trim().replace(/\.id$/, ''));
  const byConstant = Object.fromEntries(Array.from(java.matchAll(/^\s+([A-Z_]+)\("(\w+)"/gm), (m) => [m[1], m[2]]));
  assert.deepEqual(header.DEFAULT_ROWS, [ids.map((c) => byConstant[c])]);
});

test('normalize keeps known items once (a spacer once per row), at most three rows, and always the required items', () => {
  assert.deepEqual(header.normalize([['name', 'bogus', 'name', 'dob', 'spacer', 'spacer', 'search'], ['hin', 'editLayout']]),
    [['name', 'dob', 'spacer', 'search'], ['hin', 'editLayout']]);
  assert.deepEqual(header.normalize([['name'], ['city']]), [['name', 'dob', 'editLayout'], ['city']],
    'date of birth and Edit layout put back');
  assert.deepEqual(header.normalize([['search'], ['name', 'age', 'city']]), [['search', 'editLayout'], ['name', 'age', 'dob', 'city']],
    'the date of birth after the name and age, wherever they are');
  assert.deepEqual(header.normalize([['spacer'], [], ['age'], ['city'], ['hin']]),
    [['name', 'age', 'dob', 'editLayout'], ['city'], ['hin']], 'empty and spacer-only rows dropped, then at most three');
  assert.deepEqual(header.REQUIRED, ['name', 'dob', 'editLayout']);
  const java = fs.readFileSync(JAVA, 'utf8');
  const required = /REQUIRED = List\.of\(([^)]*)\)/.exec(java)[1].split(',').map((c) => c.trim());
  const byConstant = Object.fromEntries(Array.from(java.matchAll(/^\s+([A-Z_]+)\("(\w+)"/gm), (m) => [m[1], m[2]]));
  assert.deepEqual(header.REQUIRED, required.map((c) => byConstant[c]), 'the same as ChartSpaceHeaderItem.REQUIRED');
  assert.deepEqual(header.normalize(null), header.DEFAULT_ROWS);
  assert.deepEqual(header.normalize([[7, null]]), header.DEFAULT_ROWS);
  assert.notEqual(header.normalize(null), header.DEFAULT_ROWS, 'a fresh copy');
});

test('only tel: and mailto: links are kept', () => {
  assert.equal(header.safeHref('tel:+15555550100'), 'tel:+15555550100');
  assert.equal(header.safeHref('mailto:fake@example.com'), 'mailto:fake@example.com');
  assert.equal(header.safeHref('javascript:alert(1)'), '');
  assert.equal(header.safeHref('https://example.com'), '');
});

/** A page with the header rows and the parts chartSpace.jsp draws. */
function page() {
  const doc = new FakeDocument();
  const bar = make(doc, doc.body, 'header', { id: 'cs-header' });
  const rows = [0, 1, 2].map((n) => {
    const row = make(doc, bar, 'div', { className: 'cs-header-row' });
    row.setAttribute('data-row', String(n));
    return row;
  });
  const parts = make(doc, bar, 'div', { id: 'cs-header-parts', hidden: true });
  const part = (tag, id, text) => {
    const node = make(doc, parts, tag, {});
    node.setAttribute('data-header-item', id);
    node.textContent = text;
    return node;
  };
  const title = part('h1', 'name', 'FAKE-Family, FAKE-Given');
  title.className = 'cs-title';
  part('span', 'age', '41 years');
  part('span', 'editLayout', 'Edit layout');
  part('span', 'search', 'Search');
  return { doc, rows, parts, title };
}

test('apply puts each item in its row, builds the patient details as text, and hides empty rows', () => {
  const p = page();
  const values = {
    hin: { text: 'FAKE 123 <b>', href: '' },
    email: { text: 'fake@example.com', href: 'mailto:fake@example.com' },
    city: { text: 'FAKE-Town', href: 'javascript:alert(1)' }
  };
  const result = header.apply({ doc: p.doc, rows: [['name', 'age', 'spacer', 'search'], ['hin', 'email', 'city', 'editLayout']],
    values, i18n: { labels: LABELS, clickToCopy: 'Click to copy' } });
  assert.deepEqual(result.placed, ['name', 'age', 'spacer', 'search', 'hin', 'email', 'city', 'editLayout']);
  const ids = (row) => row.children.map((n) => n.getAttribute('data-header-item'));
  assert.deepEqual(ids(p.rows[0]), ['name', 'age', 'spacer', 'search']);
  assert.deepEqual(ids(p.rows[1]), ['hin', 'email', 'city', 'editLayout']);
  assert.equal(p.rows[2].hidden, true);
  const hin = p.rows[1].children[0];
  assert.equal(byClass(hin, 'cs-hd-label')[0].textContent, 'HIN');
  const value = byClass(hin, 'cs-hd-value')[0];
  assert.equal(value.tagName, 'BUTTON', 'a value without a link copies itself');
  assert.equal(value.textContent, 'FAKE 123 <b>', 'written as text');
  assert.equal(byClass(p.rows[1].children[1], 'cs-hd-value')[0].getAttribute('href'), 'mailto:fake@example.com');
  assert.equal(byClass(p.rows[1].children[2], 'cs-hd-value')[0].tagName, 'BUTTON', 'a link other than tel:/mailto: is dropped');
  assert.equal(p.title.className, 'cs-title');
});

test('the template keeps a missing patient field movable and removable without inventing a value', () => {
  const p = page();
  const options = { doc: p.doc, rows: [['name'], ['gender']], template: true,
    i18n: { labels: { gender: 'Gender' }, remove: 'Remove {0}' } };
  header.apply(options);
  const field = p.rows[1].children[0];
  assert.equal(p.rows[1].hidden, false);
  assert.equal(byClass(field, 'cs-hd-label')[0].textContent, 'Gender');
  assert.equal(byClass(field, 'cs-hi-grip').length, 1);
  assert.equal(byClass(field, 'cs-hi-remove')[0].getAttribute('aria-label'), 'Remove Gender');
  assert.equal(byClass(field, 'cs-hd-value').length, 0);
  header.apply({ ...options, values: { gender: { text: 'Woman' } } });
  assert.equal(byClass(p.rows[1], 'cs-hd-value')[0].textContent, 'Woman');
});

test('apply again moves items back, keeps those left out, and a detail without a value is not shown', () => {
  const p = page();
  const values = { hin: { text: 'FAKE 123', href: '' } };
  header.apply({ doc: p.doc, rows: [['hin', 'editLayout', 'city']], values, i18n: { labels: LABELS } });
  assert.deepEqual(p.rows[0].children.map((n) => n.getAttribute('data-header-item')).filter((id) => id !== 'name'),
    ['hin', 'editLayout'], 'no city in the record: nothing shown for it');
  // Without the name in the rows, the page's h1 stays first in row one, visually hidden.
  assert.equal(p.rows[0].children[0], p.title);
  assert.ok(p.title.className.includes('visually-hidden'));
  header.apply({ doc: p.doc, rows: [['name', 'editLayout']], values, i18n: { labels: LABELS } });
  assert.deepEqual(p.rows[0].children.map((n) => n.getAttribute('data-header-item')), ['name', 'editLayout']);
  assert.equal(p.title.className, 'cs-title');
  assert.equal(p.parts.children.filter((n) => n.getAttribute('data-header-item') === 'hin').length, 1, 'kept for later, built once');
  header.apply({ doc: p.doc, rows: [['hin', 'name', 'editLayout']], values, i18n: { labels: LABELS } });
  assert.equal(p.rows[0].children[0].getAttribute('data-header-item'), 'hin');
});

test('each placed item is wrapped with its place, a grip to move it, and an x to take it out (not the required items)', () => {
  const p = page();
  header.apply({ doc: p.doc, rows: [['name', 'spacer', 'editLayout'], ['search']], values: {},
    i18n: { labels: Object.assign({ spacer: 'Space', editLayout: 'Edit layout', search: 'Search chart' }, LABELS),
      move: 'Move {0}', remove: 'Take {0} out' } });
  const [name, spacer, editLayout] = p.rows[0].children;
  const search = p.rows[1].children[0];
  assert.equal(name.className, 'cs-hi');
  assert.deepEqual([name.getAttribute('data-row'), name.getAttribute('data-index')], ['0', '0']);
  assert.deepEqual([p.rows[1].children[0].getAttribute('data-row'), p.rows[1].children[0].getAttribute('data-index')], ['1', '0']);
  const grip = byClass(name, 'cs-hi-grip')[0];
  assert.equal(grip.getAttribute('draggable'), 'true');
  assert.equal(grip.getAttribute('aria-label'), 'Move Patient name');
  assert.equal(byClass(name, 'cs-hi-remove').length, 0, 'the name cannot be taken out');
  assert.equal(byClass(editLayout, 'cs-hi-remove').length, 0, 'Edit layout cannot be taken out');
  assert.equal(byClass(search, 'cs-hi-remove')[0].getAttribute('aria-label'), 'Take Search chart out');
  assert.equal(spacer.textContent.includes('Space'), true, 'a space is named, for the editor');
  // Placing again unwraps everything first: nothing is wrapped twice, the parts keep what is left out.
  header.apply({ doc: p.doc, rows: [['editLayout']], values: {}, i18n: { labels: LABELS } });
  assert.deepEqual(p.rows[0].children.map((n) => n.getAttribute('data-header-item')), ['name', 'editLayout']);
  assert.equal(p.rows[0].children[0], p.title, 'the h1 alone, unwrapped and visually hidden');
  assert.equal(byClass(p.parts, 'cs-hi').length, 0);
});
