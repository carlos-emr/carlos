/* Copyright (c) 2026 CARLOS Contributors. */
/* SPDX-License-Identifier: GPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const SOURCE_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-preventions.js');
const preventions = require(SOURCE_PATH);
const { FakeDocument, byTag, byClass } = require('./chartspace-fake-dom.js');

test('toViewModel maps OK rows and reads an unknown row state as not documented', () => {
  const vm = preventions.toViewModel({
    status: 'OK',
    items: [
      { name: 'Flu', description: 'Influenza', state: 'UP_TO_DATE', date: '2025-10-21' },
      { name: 'Odd', state: 'SOMETHING_ELSE' },
      { name: 'Proto', state: 'constructor' }
    ]
  });
  assert.equal(vm.state, 'OK');
  assert.deepEqual(vm.items[0], { name: 'Flu', description: 'Influenza', state: 'UP_TO_DATE', date: '2025-10-21' });
  assert.equal(vm.items[1].state, 'NOT_DOCUMENTED');
  assert.equal(vm.items[2].state, 'NOT_DOCUMENTED', 'an Object.prototype name is not a state');
});

test('toViewModel turns the server ERROR status and anything unexpected into ERROR', () => {
  [{ status: 'ERROR', items: [] }, null, '<html>', { status: 'OK' }]
    .forEach((input) => assert.equal(preventions.toViewModel(input).state, 'ERROR'));
  assert.deepEqual(preventions.toViewModel({ status: 'EMPTY', items: [] }), { state: 'EMPTY', items: [] });
});

test('load asks the shared block endpoint for the preventions block', async () => {
  const calls = [];
  const fetchImpl = (url) => {
    calls.push(url);
    return Promise.resolve({ ok: true, headers: { get: () => 'application/json' }, json: async () => ({ status: 'EMPTY', items: [] }) });
  };
  await preventions.load('/carlos', '2', fetchImpl);
  assert.deepEqual(calls, ['/carlos/encounter/chartspace/block?id=preventions&demographicNo=2']);
});

function withDom(fn) {
  const doc = new FakeDocument();
  global.window = { document: doc };
  delete require.cache[require.resolve(SOURCE_PATH)];
  try {
    return fn(require(SOURCE_PATH), doc);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(SOURCE_PATH)];
  }
}

const I18N = {
  msgEmpty: 'No records',
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  prevention: {
    DUE: 'Due', TIMING_REVIEW: 'Timing needs review', UP_TO_DATE: 'Up to date', DECLINED: 'Declined',
    INELIGIBLE: 'Ineligible', PENDING: 'Pending', NOT_DOCUMENTED: 'Not documented',
    STATUS_UNKNOWN: 'Status not known',
    CATALOGUE_REVIEW: 'Catalogue match uncertain. Check the original record.'
  }
};

test('render gives each row its legacy symbol, its state as text and a state class', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: ['DUE', 'TIMING_REVIEW', 'UP_TO_DATE', 'DECLINED', 'INELIGIBLE', 'PENDING', 'NOT_DOCUMENTED', 'STATUS_UNKNOWN']
        .map((state) => ({ name: 'p' + state, description: 'd', state, date: '' }))
    }), I18N);
    const rows = byTag(body, 'li');
    assert.deepEqual(rows.map((r) => byClass(r, 'cs-prev-symbol')[0].textContent),
      ['⚠', '◷', '✓', '✗', '–', '⏳', '○', '?']);
    assert.deepEqual(rows.map((r) => byClass(r, 'visually-hidden')[0].textContent),
      ['Due', 'Timing needs review', 'Up to date', 'Declined', 'Ineligible', 'Pending', 'Not documented', 'Status not known']);
    assert.ok(rows[2].className.split(' ').includes('cs-prev-up-to-date'), rows[2].className);
    assert.equal(byClass(rows[0], 'cs-prev-symbol')[0].getAttribute('aria-hidden'), 'true');
  });
});

test('a dose needing catalogue review keeps its name and date and announces the warning', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [{ name: 'Generic influenza', state: 'CATALOGUE_REVIEW', date: '2024-10-01' }]
    }), I18N);
    const row = byTag(body, 'li')[0];
    assert.equal(byClass(row, 'cs-prev-symbol')[0].textContent, '⚠');
    assert.equal(byClass(row, 'visually-hidden')[0].textContent, I18N.prevention.CATALOGUE_REVIEW);
    assert.equal(row.getAttribute('data-tip'), 'Generic influenza\n' + I18N.prevention.CATALOGUE_REVIEW + '\n2024-10-01');
  });
});

test('render shows the date only when there is one and puts the description in the row detail', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [
        { name: 'Flu', description: 'Influenza', state: 'UP_TO_DATE', date: '2025-10-21' },
        { name: 'HPV', description: '', state: 'NOT_DOCUMENTED', date: '' }
      ]
    }), I18N);
    const rows = byTag(body, 'li');
    assert.equal(byClass(rows[0], 'cs-prev-date')[0].textContent, '2025-10-21');
    assert.equal(byClass(rows[1], 'cs-prev-date').length, 0);
    assert.equal(rows[0].getAttribute('data-tip'), 'Flu\nUp to date\n2025-10-21\nInfluenza');
    assert.equal(rows[1].getAttribute('data-tip'), 'HPV\nNot documented');
  });
});

test('render shows a markup-looking name as text', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    const payload = '<img src=x onerror=alert(1)>';
    block.render(body, block.toViewModel({ status: 'OK', items: [{ name: payload, state: 'DUE' }] }), I18N);
    assert.equal(byClass(body, 'cs-prev-name')[0].textContent, payload);
    assert.equal(byTag(body, 'img').length, 0);
  });
});

test('render source uses no innerHTML-style sinks (secondary static check)', () => {
  const source = fs.readFileSync(SOURCE_PATH, 'utf8');
  ['innerHTML', 'outerHTML', 'insertAdjacentHTML', 'document.write'].forEach((sink) => {
    assert.ok(!source.includes(sink), `source must not use ${sink}`);
  });
});
