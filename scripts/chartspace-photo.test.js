/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const { FakeDocument, byClass, make } = require('./chartspace-fake-dom.js');

const MODULE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-photo.js');
const I18N = {
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  msgChanged: 'This box has changed. Reload the chart to show it.',
  photo: { take: 'Take a photo', upload: 'Upload a photo', saving: 'Saving', unknown: 'Check Documents', savingContinues: 'Saving; closing keeps saving', cancel: 'Cancel', close: 'Close', saved: 'Saved', failed: 'Failed', wrongType: 'Wrong type', unreadable: 'Unreadable', open: 'Open the photo' }
};
const NONE = { status: 'EMPTY', items: [] };
const photo = (n) => ({ title: 'FAKE photo ' + n, date: '2026-12-0' + n, path: '/documentManager/ManageDocument?method=display&doc_no=' + n + '&providerNo=999998' });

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
    crypto: require('node:crypto').webcrypto,
    fetch: (url, init) => new Promise((resolve, reject) => requests.push({ url, init, resolve, reject }))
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

test('without document read the box says so and offers no buttons', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: false });
    const vm = block.toViewModel({ status: 'NO_ACCESS', items: [] });
    const body = page.doc.createElement('div');
    block.render(body, vm, I18N);
    assert.equal(body.textContent, 'You do not have access to this section');
    assert.equal(byClass(body, 'cs-photo-add').length, 0);
  } finally {
    page.done();
  }
});

test('a photo box whose widget the server no longer has says it changed, and shows no photo or bar', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true });
    const vm = block.toViewModel({ status: 'CHANGED', items: [photo(1)] });
    assert.deepEqual(vm, { state: 'CHANGED', items: [] });
    const body = page.doc.createElement('div');
    block.render(body, vm, I18N);
    assert.equal(body.textContent, I18N.msgChanged);
    assert.equal(byClass(body, 'cs-state-changed').length, 1);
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
      block.render(body, block.toViewModel(NONE), I18N);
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
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    assert.equal(page.requests.length, 1);
    const { url, init } = page.requests[0];
    assert.equal(url, '/carlos/encounter/chartspace/photo');
    assert.equal(init.method, 'POST');
    assert.equal(init.headers['CSRF-TOKEN'], 'FAKE-TOKEN');
    assert.match(init.headers['X-ChartSpace-Upload'], /^[0-9a-f]{32}$/);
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

const SAVED = { ok: true, status: 200, headers: { get: () => 'application/json' }, json: () => Promise.resolve({ id: 7 }) };

test('a second photo is not sent while the first is saving; the buttons wait and come back after', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    const add = byClass(body, 'cs-photo-add')[0];
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    assert.equal(add.disabled, true);
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    assert.equal(page.requests.length, 1, 'the same photo chosen again is not filed twice');
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Saving');
    page.requests[0].resolve(SAVED);
    await settle();
    assert.equal(add.disabled, false);
    picker.files = [{ name: 'FAKE2.jpg' }];
    picker.dispatch('change');
    await settle();
    assert.equal(page.requests.length, 2, 'once it has settled, another may be added');
    assert.notEqual(page.requests[0].init.headers['X-ChartSpace-Upload'],
      page.requests[1].init.headers['X-ChartSpace-Upload'], 'each intentional submission gets its own ID');
    page.requests[1].resolve(SAVED);
    await settle();
  } finally {
    page.done();
  }
});

test('a page whose first token request failed asks for one again before sending, and sends nothing without one', async () => {
  for (const [ensure, sent] of [
    [(params) => { params.set('CSRF-TOKEN', 'FRESH-TOKEN'); return Promise.resolve(params); }, 'FRESH-TOKEN'],
    [() => Promise.reject(new Error('CSRF token request timed out')), null]
  ]) {
    const page = setUp({ csrfTokenReady: Promise.reject(new Error('offline')), carlosEnsureCsrfParam: ensure, URLSearchParams });
    try {
      page.doc.querySelector('input[name="CSRF-TOKEN"]').value = '';
      const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
      const body = page.doc.createElement('div');
      block.render(body, block.toViewModel(NONE), I18N);
      const picker = byClass(body, 'cs-photo-file')[0];
      picker.files = [{ name: 'FAKE.jpg' }];
      picker.dispatch('change');
      await settle();
      if (sent) {
        assert.equal(page.requests.length, 1);
        assert.equal(page.requests[0].init.headers['CSRF-TOKEN'], sent);
        page.requests[0].resolve(SAVED);
        await settle();
      } else {
        assert.equal(page.requests.length, 0, 'not sent to be refused');
        assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Failed');
        assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false, 'the provider can try again');
      }
    } finally {
      page.done();
    }
  }
});

test('a camera still is not filed when Cancel came before it was ready', async () => {
  const stills = [];
  const page = setUp({ navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } } });
  try {
    const create = page.doc.createElement.bind(page.doc);
    page.doc.createElement = (tag) => {
      const node = create(tag);
      if (tag === 'dialog') {
        node.open = false;
        node.showModal = function () { this.open = true; };
        node.close = function () { this.open = false; this.dispatch('close'); };
      } else if (tag === 'canvas') {
        node.toBlob = (done) => stills.push(done);
      }
      return node;
    };
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const openDialog = () => {
      byClass(body, 'cs-photo-camera')[0].dispatch('click');
      const dialog = byClass(page.doc.body, 'cs-camera')[0];
      const [, keep] = byClass(dialog, 'btn-primary');
      const [, cancel] = byClass(dialog, 'btn-outline-secondary');
      return { dialog, keep, cancel };
    };
    const first = openDialog();
    first.keep.dispatch('click');
    first.cancel.dispatch('click');
    stills[0]({ size: 1 });
    await settle();
    assert.equal(page.requests.length, 0, 'cancelled: nothing is filed');

    const second = openDialog();
    const [snap] = byClass(second.dialog, 'btn-primary');
    const [retake] = byClass(second.dialog, 'btn-outline-secondary');
    second.keep.dispatch('click');
    // While the still is encoded and sent, no second frame can be captured over it.
    assert.equal(retake.disabled, true, 'no retake while the still is encoded');
    assert.equal(snap.disabled, true);
    stills[1]({ size: 1 });
    await settle();
    assert.equal(page.requests.length, 1);
    assert.equal(byClass(second.dialog, 'cs-camera-msg')[0].textContent, 'Saving; closing keeps saving',
      'once sent, the dialog says closing it does not stop the save');
    assert.equal(second.cancel.textContent, 'Close', 'and its Cancel becomes Close');
    assert.equal(retake.disabled, true, 'no retake while the still is sent');
    assert.equal(snap.disabled, true);
    assert.equal(second.cancel.disabled, false, 'Close still closes the dialog');
    page.requests[0].resolve({ status: 415 });
    await settle();
    assert.equal(retake.disabled, false);
    assert.equal(snap.disabled, false);
    assert.equal(second.keep.disabled, false);
    assert.equal(second.cancel.textContent, 'Cancel');
    second.keep.dispatch('click');
    stills[2](null);
    assert.equal(retake.disabled, false, 'a still that could not be encoded can be retaken');
    assert.equal(snap.disabled, false);
    assert.equal(second.keep.disabled, false);
    assert.equal(page.requests.length, 1);

    second.keep.dispatch('click');
    stills[3]({ size: 1 });
    await settle();
    page.requests[1].reject(new TypeError('FAKE dropped connection'));
    await settle();
    assert.equal(second.dialog.open, false, 'the camera cannot retry an unconfirmed save');
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Check Documents');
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
    block.render(body, block.toViewModel(NONE), I18N);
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

test('a photo over the size limit says which files can be saved, naming the limit', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE-large.jpg' }];
    picker.dispatch('change');
    await settle();
    page.requests[0].resolve({ ok: false, status: 413, headers: { get: () => 'text/html' } });
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Wrong type');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false);
  } finally {
    page.done();
  }
});

test('a photo whose metadata the server could not remove says so and was not saved', async () => {
  const page = setUp();
  try {
    let saved = 0;
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2', onSaved: () => saved++ });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE-damaged.jpg' }];
    picker.dispatch('change');
    await settle();
    page.requests[0].resolve({ ok: false, status: 422, headers: { get: () => 'text/html' } });
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Unreadable');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false, 'another file can be chosen');
    assert.equal(saved, 0);
  } finally {
    page.done();
  }
});

test('a photo rejected before storage leaves the picker available to try again', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    for (const status of [400, 401, 403, 404, 405]) {
      picker.files = [{ name: 'FAKE.jpg' }];
      picker.dispatch('change');
      await settle();
      page.requests.shift().resolve({ ok: false, status });
      await settle();
      assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Failed');
      assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false);
    }
  } finally {
    page.done();
  }
});

test('load asks the widget block for the patient\'s photos', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w3', { canWrite: true });
    const seen = [];
    const answer = await block.load('/carlos', '2', (url) => {
      seen.push(url);
      return Promise.resolve({ ok: true, headers: { get: () => 'application/json' }, json: () => Promise.resolve({ status: 'OK', items: [photo(1)] }) });
    });
    assert.deepEqual(seen, ['/carlos/encounter/chartspace/block?id=w3&demographicNo=2']);
    assert.equal(answer.items.length, 1);
  } finally {
    page.done();
  }
});

test('the photo is shown alone, opening its document, under the bar', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '/carlos' });
    const body = page.doc.createElement('div');
    const vm = block.toViewModel({ status: 'OK', items: [photo(3)] });
    assert.equal(vm.state, 'OK');
    block.render(body, vm, I18N);
    const big = byClass(body, 'cs-photo-img')[0];
    const link = byClass(body, 'cs-photo-main')[0];
    assert.equal(byClass(body, 'cs-photo-img').length, 1);
    assert.equal(big.getAttribute('src'), '/carlos' + photo(3).path);
    assert.equal(big.getAttribute('alt'), 'FAKE photo 3 \u00b7 2026-12-03');
    assert.equal(link.getAttribute('href'), '/carlos' + photo(3).path);
    assert.equal(link.getAttribute('target'), '_blank');
    assert.equal(link.getAttribute('rel'), 'noopener');
    assert.equal(byClass(body, 'cs-photo-caption')[0].textContent, 'FAKE photo 3 \u00b7 2026-12-03');
    assert.equal(byClass(body, 'cs-photo-add').length, 1, 'the bar stays above the photo');
  } finally {
    page.done();
  }
});

test('a provider who may only look sees the photo without the bar', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: false, contextPath: '' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel({ status: 'OK', items: [photo(1)] }), I18N);
    assert.equal(byClass(body, 'cs-photo-img').length, 1);
    assert.equal(byClass(body, 'cs-photo-add').length, 0);
    assert.equal(block.toViewModel(NONE).state, 'EMPTY', 'nothing to show and nothing to add: tucked like any empty box');
  } finally {
    page.done();
  }
});

test('a provider who may add photos keeps the box before the first one; a path off the document display is dropped', () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true });
    assert.deepEqual(block.toViewModel(NONE), { state: 'OK', items: [] });
    const vm = block.toViewModel({ status: 'OK', items: [photo(1),
      { title: 'x', date: '', path: 'javascript:alert(1)' },
      { title: 'y', date: '', path: '//elsewhere.example/ManageDocument?x' },
      { title: 'z', date: '', path: '/documentManager/ViewShowDocument?segmentID=1' }] });
    assert.deepEqual(vm.items.map((item) => item.title), ['FAKE photo 1']);
    assert.equal(block.toViewModel({ status: 'ERROR' }).state, 'ERROR');
    assert.equal(block.toViewModel(null).state, 'ERROR');
  } finally {
    page.done();
  }
});

test('the saved message stays when the box is drawn again after a save', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2', onSaved: () => {} });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    page.requests[0].resolve({ ok: true, status: 200, headers: { get: () => 'application/json' }, json: () => Promise.resolve({ id: 7 }) });
    await settle();
    const again = page.doc.createElement('div');
    block.render(again, block.toViewModel({ status: 'OK', items: [photo(7)] }), I18N);
    assert.equal(byClass(again, 'cs-photo-status')[0].textContent, 'Saved');
  } finally {
    page.done();
  }
});

test('the box asks for the photo at its width in its own proportions, and scales it to the height it gets', () => {
  const page = setUp();
  try {
    let resized = 0;
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', onResize: () => resized++ });
    const body = page.doc.createElement('div');
    assert.equal(block.wantRows(body, 18), 0, 'no photos: the bar keeps its own height');
    block.render(body, block.toViewModel({ status: 'OK', items: [photo(1)] }), I18N);
    const img = byClass(body, 'cs-photo-img')[0];
    img.style = {};
    img.clientWidth = 300;
    img.naturalWidth = 0;
    img.getBoundingClientRect = () => ({ height: 100 });
    // The bar and the caption take the other 60px.
    body.getBoundingClientRect = () => ({ height: 160 });
    assert.equal(block.wantRows(body, 18), (60 + page.api.DEFAULT_PHOTO_PX) / 18, 'not loaded yet: a default height');
    img.naturalWidth = 600;
    img.naturalHeight = 400;
    img.dispatch('load');
    assert.equal(resized, 1, 'a loaded photo asks for the page to fit again');
    assert.equal(block.wantRows(body, 18), (60 + 200) / 18);
    block.fitTo(body, 180);
    assert.equal(img.style.maxHeight, '120px');
    block.fitTo(body, 40);
    assert.equal(img.style.maxHeight, page.api.MIN_PHOTO_PX + 'px', 'never smaller than its minimum');
    block.fitTo(body, Infinity);
    assert.equal(img.style.maxHeight, 'none');
  } finally {
    page.done();
  }
});

test('the template editor shows where the photo would be, with no image and no bar', () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { sample: true, canWrite: true, contextPath: '' });
    const body = page.doc.createElement('div');
    const vm = block.toViewModel({ status: 'EMPTY', items: [] });
    assert.equal(vm.state, 'OK', 'shown, as a photo would be');
    block.render(body, vm, { photo: { sample: "The patient's photo shows here." } });
    assert.equal(byClass(body, 'cs-photo-sample')[0].textContent, "The patient's photo shows here.");
    assert.equal(byClass(body, 'cs-photo-img').length, 0);
    assert.equal(byClass(body, 'cs-photo-add').length, 0);
    assert.equal(block.wantRows(body, 18), 0);
  } finally {
    page.done();
  }
});

test('a redraw during an upload reports the error on the mounted status', async () => {
  const page = setUp();
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    block.render(body, block.toViewModel(NONE), I18N);
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Saving');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, true);
    page.requests[0].resolve({ status: 415 });
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Wrong type');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false, 'and the provider can try another file');
  } finally {
    page.done();
  }
});

test('a stalled photo response reports uncertainty, refreshes and prevents a blind retry', async () => {
  let expire, finish;
  const page = setUp({ setTimeout: (fn) => { expire = fn; }, clearTimeout() {} });
  try {
    let refreshes = 0;
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2',
      onUncertain: () => refreshes++, onSaved: () => refreshes++ });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.jpg' }];
    picker.dispatch('change');
    await settle();
    page.requests[0].resolve({ ...SAVED, json: () => new Promise(resolve => { finish = resolve; }) });
    await settle();
    expire();
    await settle();
    assert.equal(refreshes, 1);
    block.render(body, block.toViewModel(NONE), I18N);
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Check Documents');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, true);
    finish({ id: 7 });
    await settle();
    assert.equal(refreshes, 2);
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Saved');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false);
  } finally {
    page.done();
  }
});

test('a photo request that fails after its deadline stays unconfirmed and is not sent again', async () => {
  await checkUnconfirmed(true);
});

test('a photo POST without a confirmed document stays unconfirmed even before its deadline', async () => {
  await checkUnconfirmed(false);
});

// The server stores the document before writing the response. Losing that response can happen
// on either side of the deadline, and a readable response still needs to identify the document.
async function checkUnconfirmed(late) {
  for (const [how, fail] of [
    ['the request', (request) => request.reject(new TypeError('FAKE network error'))],
    ['the answer', (request) => request.resolve({ ...SAVED, json: () => Promise.reject(new SyntaxError('FAKE')) })],
    ['a missing document ID', (request) => request.resolve({ ...SAVED, json: async () => ({ error: 'FAKE' }) })],
    ['an invalid document ID', (request) => request.resolve({ ...SAVED, json: async () => ({ id: 0 }) })],
    ['a non-JSON response', (request) => request.resolve({ ...SAVED, headers: { get: () => 'text/html' } })],
    ['a repeated upload', (request) => request.resolve({ ok: false, status: 409, headers: { get: () => 'text/html' } })],
    ['a server error', (request) => request.resolve({ ok: false, status: 500, headers: { get: () => 'text/html' } })]
  ]) {
    let expire;
    const page = setUp({ setTimeout: (fn) => { expire = fn; }, clearTimeout() {} });
    try {
      let uncertain = 0;
      let saved = 0;
      const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2',
        onUncertain: () => uncertain++, onSaved: () => saved++ });
      const body = page.doc.createElement('div');
      block.render(body, block.toViewModel(NONE), I18N);
      const picker = byClass(body, 'cs-photo-file')[0];
      picker.files = [{ name: 'FAKE.jpg' }];
      picker.dispatch('change');
      await settle();
      if (late) {
        expire();
        await settle();
        assert.equal(uncertain, 1);
      }
      fail(page.requests[0]);
      await settle();
      assert.equal(saved, 0, how);
      assert.equal(uncertain, 1, how);
      assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Check Documents', how + ' leaves the save unconfirmed');
      assert.equal(byClass(body, 'cs-photo-add')[0].disabled, true, how + ' leaves the buttons off');
      block.render(body, block.toViewModel(NONE), I18N);
      assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Check Documents');
      assert.equal(byClass(body, 'cs-photo-add')[0].disabled, true, 'a redraw keeps them off');
      const again = byClass(body, 'cs-photo-file')[0];
      again.files = [{ name: 'FAKE.jpg' }];
      again.dispatch('change');
      await settle();
      assert.equal(page.requests.length, 1, how + ' does not trigger a second upload');
    } finally {
      page.done();
    }
  }
}

test('a photo refused after its deadline as the wrong type is reported as not saved', async () => {
  // A 415 is sent only when nothing was stored: even late, it settles the unconfirmed save, and
  // the provider can choose another file without reloading the chart.
  let expire;
  const page = setUp({ setTimeout: (fn) => { expire = fn; }, clearTimeout() {} });
  try {
    const block = page.api.photoBlock('w1', { canWrite: true, contextPath: '', demographicNo: '2' });
    const body = page.doc.createElement('div');
    block.render(body, block.toViewModel(NONE), I18N);
    const picker = byClass(body, 'cs-photo-file')[0];
    picker.files = [{ name: 'FAKE.gif' }];
    picker.dispatch('change');
    await settle();
    expire();
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Check Documents');
    page.requests[0].resolve({ status: 415 });
    await settle();
    assert.equal(byClass(body, 'cs-photo-status')[0].textContent, 'Wrong type');
    assert.equal(byClass(body, 'cs-photo-add')[0].disabled, false, 'the buttons are back');
  } finally {
    page.done();
  }
});
