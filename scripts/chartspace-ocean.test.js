/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const SOURCE_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-ocean.js');
const { FakeDocument, byClass, descendants } = require('./chartspace-fake-dom.js');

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

const I18N = { msgError: 'This section could not be loaded', oceanOff: 'The Ocean toolbar is turned off' };

test('the Ocean box loads without a request, OK when Ocean may show and EMPTY otherwise', async () => {
  await withDom(async (ocean) => {
    assert.deepEqual(ocean.toViewModel(await ocean.oceanBlock('w1', true).load()), { state: 'OK', items: [] });
    assert.deepEqual(ocean.toViewModel(await ocean.oceanBlock('w1', false).load()), { state: 'EMPTY', items: [] });
    assert.equal(ocean.toViewModel({ status: 'NO_ACCESS' }).state, 'ERROR');
    assert.equal(ocean.toViewModel(null).state, 'ERROR');
  });
});

test('an OK Ocean box offers the toolbar its #ocean_placeholder, once per page', () => {
  withDom((ocean, doc) => {
    const first = doc.createElement('div');
    const second = doc.createElement('div');
    doc.body.appendChild(first);
    doc.body.appendChild(second);
    ocean.render(first, { state: 'OK', items: [] }, I18N);
    ocean.render(second, { state: 'OK', items: [] }, I18N);
    assert.equal(descendants(doc.body).filter((n) => n.id === ocean.PLACEHOLDER_ID).length, 1);
    assert.equal(doc.getElementById(ocean.PLACEHOLDER_ID).parentNode, first);
  });
});

test('an Ocean box that may not show says so, as text', () => {
  withDom((ocean, doc) => {
    const body = doc.createElement('div');
    doc.body.appendChild(body);
    ocean.render(body, { state: 'EMPTY', items: [] }, I18N);
    assert.equal(doc.getElementById(ocean.PLACEHOLDER_ID), null);
    assert.equal(byClass(body, 'cs-state-text')[0].textContent, I18N.oceanOff);
    ocean.render(body, { state: 'ERROR', items: [] }, I18N);
    assert.equal(byClass(body, 'cs-state-text')[0].textContent, I18N.msgError);
  });
});
