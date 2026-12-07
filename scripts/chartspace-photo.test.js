/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const { FakeDocument, byClass, make } = require('./chartspace-fake-dom.js');

const MODULE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-photo.js');
const I18N = {
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  photo: { take: 'Take a photo', upload: 'Upload a photo', saving: 'Saving', saved: 'Saved', failed: 'Failed', wrongType: 'Wrong type' }
};

/** Loads the module on a fake window; fetch answers from a queue the test controls. */
function setUp(windowProps) {
  const doc = new FakeDocument();
  const token = make(doc, doc.body, 'input', { name: 'CSRF-TOKEN' });
  token.value = 'FAKE-TOKEN';
  doc.querySelector = (selector) => (selector === 'input[name="CSRF-TOKEN"]' ? token : null);
  const requests = [];
  class FakeFormData {
    constructor() { this.parts = []; }
    append(name, value, fileName) { this.parts.push({ name, value, fileName }); }
  }
  global.window = Object.assign({
    document: doc,
    FormData: FakeFormData,
    fetch: (url, init) => new Promise((resolve) => requests.push({ url, init, resolve }))
  }, windowProps);
  delete require.cache[require.resolve(MODULE)];
  const api = require(MODULE);
  return { doc, api, requests, done() { delete global.window; } };
}

const settle = async () => {
  for (let i = 0; i < 6; i++) {
    await new Promise((resolve) => setImmediate(resolve));
  }
};

test('without document write the box says so and offers no buttons', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: false });
    const vm = block.toViewModel(await block.load());
    const body = page.doc.createElement('div');
    block.render(body, vm, I18N);
    assert.equal(body.textContent, 'You do not have access to this section');
    assert.equal(byClass(body, 'cs-photo-add').length, 0);
  } finally {
    page.done();
  }
});

test('the bar has "+" always and the camera only where the browser has a camera API', async () => {
  for (const [props, camera] of [[{}, 0], [{ navigator: { mediaDevices: { getUserMedia: () => Promise.reject() } } }, 1]]) {
    const page = setUp(props);
    try {
      const block = page.api.photoBlock('w1', { canWrite: true });
      const body = page.doc.createElement('div');
      block.render(body, block.toViewModel(await block.load()), I18N);
      assert.equal(byClass(body, 'cs-photo-add').length, 1);
      assert.equal(byClass(body, 'cs-photo-add')[0].getAttribute('aria-label'), 'Upload a photo');
      assert.equal(byClass(body, 'cs-photo-camera').length, camera);
      assert.equal(byClass(body, 'cs-photo-file')[0].getAttribute('accept'), 'image/jpeg,image/png,image/webp');
    } finally {
      page.done();
    }
  }
});

test('a chosen file is posted as multipart with the CSRF header, then the box says so and Documents reloads', async () => {
  const page = setUp();
  try {
    let saved = 0;
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '/carlos', demographicNo: '2', onSaved: () => saved++ });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(await block.load()), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    assert.equal(page.requests.length, 1);
    const { url, init } = page.requests[0];
    assert.equal(url, '/carlos/encounter/chartspace/photo');
    assert.equal(init.method, 'POST');
    assert.equal(init.headers['CSRF-TOKEN'], 'FAKE-TOKEN');
    assert.deepEqual(init.body.parts.map((p) => p.name), ['demographicNo', 'photo']);
    assert.equal(init.body.parts[0].value, '2');
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Saving');
    page.requests[0].resolve({ ok: true, status: 200, headers: { get: () => 'application/json' }, json: () => Promise.resolve({ id: 7 }) });
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Saved');
    assert.equal(saved, 1);
  } finally {
    page.done();
  }
});

test('a file the server will not take as an image says which files can be saved', async () => {
  const page = setUp();
  try {
    let saved = 0;
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2', onSaved: () => saved++ });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(await block.load()), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.svg' }];
    picker.dispatch('change');
    await settle();
    page.requests[0].resolve({ ok: false, status: 415, headers: { get: () => 'text/html' } });
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Wrong type');
    assert.equal(saved, 0);
  } finally {
    page.done();
  }
});
