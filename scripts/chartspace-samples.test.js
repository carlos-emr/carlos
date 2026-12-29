/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const { FakeDocument } = require('./chartspace-fake-dom.js');

const JS_DIR = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace');
const samples = require(path.join(JS_DIR, 'chartspace-samples.js'));
const rows = require(path.join(JS_DIR, 'chartspace-rows.js'));
const allergies = require(path.join(JS_DIR, 'chartspace-allergies.js'));
const medications = require(path.join(JS_DIR, 'chartspace-medications.js'));
const preventions = require(path.join(JS_DIR, 'chartspace-preventions.js'));

// Every box the page knows, and two widgets of a layout.
const BOXES = rows.LIST_BLOCKS.concat(['allergies', 'medications', 'preventions', 'w1', 'w12']);

function viewModel(id, json) {
  const block = { allergies, medications, preventions }[id] || rows;
  return block.toViewModel(json);
}

test('the new chart has every box empty', () => {
  BOXES.forEach((id) => assert.deepEqual(samples.blockAnswer('none', id), { status: 'EMPTY', items: [] }, id));
});

test('every sample answer reads as the box reads its real answer: invented, FAKE, and linking nowhere', () => {
  ['some', 'lots'].forEach((sample) => BOXES.forEach((id) => {
    const json = samples.blockAnswer(sample, id);
    const vm = viewModel(id, json);
    assert.equal(vm.state, 'OK', sample + ' ' + id);
    assert.ok(vm.items.length > 0, sample + ' ' + id);
    vm.items.forEach((item) => {
      const text = item.title || item.description || item.text || item.name;
      assert.match(text, /^FAKE/, sample + ' ' + id + ': ' + text);
      assert.ok(!item.path, 'no row links anywhere');
    });
  }));
});

test('lots holds more rows than a box shows, some only a few', () => {
  assert.equal(samples.blockAnswer('lots', 'labs').items.length, 25);
  assert.equal(samples.blockAnswer('some', 'labs').items.length, 3);
  assert.ok(samples.blockAnswer('lots', 'medications').items.length > samples.blockAnswer('some', 'medications').items.length);
  assert.deepEqual(samples.blockAnswer('some', 'bogus'), { status: 'EMPTY', items: [] }, 'an unknown box is empty');
  assert.equal(samples.blockAnswer('lots', 'familyDoctor').items.length, 1, 'one family doctor, however long the chart');
});

test('the page sample comes from the body, and is "some" when it names none the editor has', () => {
  const doc = new FakeDocument();
  doc.body.setAttribute('data-sample', 'lots');
  assert.equal(samples.sampleOf(doc), 'lots');
  doc.body.setAttribute('data-sample', 'everything');
  assert.equal(samples.sampleOf(doc), 'some');
  doc.body.setAttribute('data-sample', '');
  assert.equal(samples.sampleOf(doc), 'some');
});

test('on the page, the shared block requests are answered here and never reach the server', async () => {
  const doc = new FakeDocument();
  doc.body.setAttribute('data-sample', 'none');
  let fetched = 0;
  global.window = { document: doc, fetch: () => { fetched++; return Promise.reject(new Error('no request')); } };
  const file = path.join(JS_DIR, 'chartspace-samples.js');
  try {
    // As in the browser: no module object, so the script installs itself on window.ChartSpace.
    new Function('window', 'module', fs.readFileSync(file, 'utf8'))(global.window, undefined);
    const cs = global.window.ChartSpace;
    assert.deepEqual(await cs.fetchBlock('/carlos', 'labs', ''), { status: 'EMPTY', items: [] });
    assert.deepEqual(Object.keys(await cs.fetchBlocks('/carlos', ['labs', 'allergies'], '')), ['labs', 'allergies']);
    assert.equal(fetched, 0);
  } finally {
    delete global.window;
  }
});
