/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/staticScript.js'), 'utf8');
function setup(prompt = 'Synthetic favorite') {
  const requests = [], alerts = [], location = { href: 'history', reloads: 0, reload() { this.reloads++; } };
  const handlers = {};
  let startFn;
  const win = {
    prompt: () => prompt,
    alert: message => alerts.push(message),
    location,
    RxPatientContext: require('../src/main/webapp/share/javascript/rx-patient-context.js').create('fixture'),
    carlosPage: {
      start(_name, fn) { startFn = fn; },
      on(type, map) { handlers[type] = map; },
    },
  };
  const context = vm.createContext({
    window: win,
    location,
    URLSearchParams,
    document: { querySelector: () => ({ value: 'csrf-fixture' }) },
    alert: message => alerts.push(message),
    fetch: (url, options) => new Promise((resolve, reject) => requests.push({ url, ...options, resolve, reject })),
  });
  vm.runInContext(script, context);
  const settings = {
    demographicNo: 'fixture',
    addFavoriteUrl: '/carlos/rx/addFavorite',
    rePrescribeUrl: '/carlos/rx/rePrescribeDrugToStash',
    redirectAfterStageUrl: '/carlos/rx/choosePatient',
    msgFavoritePrompt: 'Favorite name?',
    msgFavoriteNameLength: 'Name too long',
    msgRequestError: 'Request failed',
    msgDoseRangeInvalid: 'Invalid dose range',
    msgDispensingReview: 'Check the quantity and repeats against the chart',
    msgReRxRefused: 'Re-prescribe refused',
  };
  startFn({ dataset: { settings: JSON.stringify(settings) } });
  return {
    settings,
    requests,
    alerts,
    location,
    addFavorite2: (drugId, brandName) => handlers.click['static-script.add-favorite']({ dataset: { drugId: String(drugId), brandName } }),
    reRxDrugSearch3: drugId => handlers.click['static-script.represcribe']({ dataset: { drugId: String(drugId) } }),
    setDispensingReview: message => {
      settings.msgDispensingReview = message;
      startFn({ dataset: { settings: JSON.stringify(settings) } });
    },
  };
}
const flush = () => new Promise(resolve => setImmediate(resolve));
test('cancelling the favorite prompt does not send a request', async () => {
  const s = setup(null);
  s.addFavorite2(1, 'Drug');
  await flush();
  assert.equal(s.requests.length, 0);
  assert.equal(s.location.reloads, 0);
  assert.equal(s.location.href, 'history');
});
for (const success of [false, true]) {
  test(`favorite navigation requires a successful protected request (${success})`, async () => {
    const s = setup("Quote ' & value");
    const original = s.location.href = 'history?atc=B01&bn=Drug&cn=Custom&regionalIdentifier=123';
    s.addFavorite2(1, 'Drug');
    await flush();
    assert.equal(s.requests.length, 1);
    assert.equal(s.requests[0].method, 'POST');
    assert.equal(s.requests[0].headers['CSRF-TOKEN'], 'csrf-fixture');
    assert.equal(new URLSearchParams(s.requests[0].body).get('favoriteName'), "Quote ' & value");
    assert.equal(s.location.href, original);
    assert.equal(s.location.reloads, 0);
    s.requests[0].resolve({ ok: success, status: success ? 200 : 403, text: async () => '' });
    await flush();
    assert.equal(s.alerts.length, success ? 0 : 1);
    assert.equal(s.location.href, original);
    assert.equal(s.location.reloads, success ? 1 : 0);
  });
}
for (const outcome of ['success', 'forbidden', 'redirect', 'network']) {
  test(`re-prescribe uses one atomic protected write and stays on failure (${outcome})`, async () => {
    const s = setup();
    s.reRxDrugSearch3(7);
    await flush();
    assert.equal(s.requests.length, 1);
    const request = s.requests[0];
    assert.match(request.url, /\/rx\/rePrescribeDrugToStash$/);
    assert.equal(request.method, 'POST');
    assert.equal(request.headers['CSRF-TOKEN'], 'csrf-fixture');
    assert.equal(new URLSearchParams(request.body).get('drugId'), '7');
    assert.equal(new URLSearchParams(request.body).get('demographicNo'), 'fixture');
    assert.equal(s.location.href, 'history');
    if (outcome === 'network') request.reject(new Error('synthetic network failure'));
    else request.resolve({ ok: outcome !== 'forbidden', redirected: outcome === 'redirect', status: 200, text: async () => '' });
    await flush();
    assert.equal(s.requests.length, 1);
    assert.equal(s.alerts.length, outcome === 'success' ? 0 : 1);
    assert.equal(s.location.href === 'history', outcome !== 'success');
    if (outcome === 'success') assert.match(s.location.href, /\/rx\/choosePatient\?demographicNo=fixture$/);
  });
}

test('a dispensing conflict from medication history explains what to check and leaves the page open', async () => {
  const s = setup();
  const reviewMessage = 'Check the quantity and repeats against the chart';
  s.setDispensingReview(reviewMessage);
  s.reRxDrugSearch3(7);
  await flush();
  s.requests[0].resolve({ok: false, status: 409, headers: {get(name) {
    assert.equal(name, 'X-Carlos-Rx-Review');
    return 'dispensing';
  }}, text: async () => 'synthetic error page'});
  await flush();
  assert.deepEqual(s.alerts, [reviewMessage]);
  assert.equal(s.location.href, 'history');
  assert.equal(s.requests.length, 1);
});

for (const readFails of [false, true]) {
  test(`refused re-prescribe drains its body before reporting and stays put when reading fails (${readFails})`, async () => {
    const s = setup();
    s.reRxDrugSearch3(7);
    await flush();
    let finishBody;
    let reads = 0;
    const body = new Promise((resolve, reject) => {
      finishBody = () => readFails ? reject(new Error('truncated refusal body')) : resolve('synthetic error body');
    });
    s.requests[0].resolve({ok: false, status: 404, text() { reads += 1; return body; }});
    await flush();
    assert.equal(reads, 1, 'the refusal body was left unread');
    assert.equal(s.alerts.length, 0, 'refusal was displayed before the response finished');
    assert.equal(s.location.href, 'history');
    finishBody();
    await flush();
    assert.equal(s.alerts.length, 1);
    assert.match(s.alerts[0], /\(HTTP 404\)$/);
    assert.equal(s.location.href, 'history', 'a refused request must never open the prescribing pad');
    assert.equal(s.requests.length, 1);
  });
}
