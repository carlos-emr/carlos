/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/viewScript.js'), 'utf8');
const flush = () => new Promise(setImmediate);
const confirmed = () => ({ ok: true, redirected: false, headers: { get: () => 'written' } });
function setup() {
  const requests = [];
  const warning = { hidden: true };
  let disabled;
  let refreshes = 0;
  const context = vm.createContext({
    notesConflict: false, URL, Promise,
    ctx: '/carlos', viewScriptDemographicNo: '1',
    config: { signatureRequestId: 'fixture' },
    location: { href: 'https://127.0.0.1/carlos/rx/ViewScript2' },
    document: { getElementById: () => warning },
    signatureAssociationSequence: 0, signatureAssociationQueue: Promise.resolve(),
    signatureAssociationPending: false, signatureAssociationFailed: false,
    isSignatureSaved: false, hasStoredSignature: false,
    faxSubmissionPending: false, faxQueued: false, faxSubmissionUncertain: false,
    faxPreviewReloading: false, hasPreview: true, hasFaxNumber: true, frames: {},
    hasFaxSenderAccount: true, canFaxScript: true,
    cancelPendingFax() {}, getCsrfToken: () => 'fixture',
    setFaxControlsDisabled(value) { disabled = value; },
    refreshImage() { refreshes++; },
    applyPharmacyPreview() {},
    fetch(url, options) { return new Promise((resolve, reject) => requests.push({ url, options, resolve, reject })); },
  });
  context.window = context;
  for (const [name, next] of [['printHalfLetter', 'onPrint2'],
    ['shouldDisableFaxControls', 'resetFailedFaxSubmission'],
    ['updateSignatureAssociationControls', 'associateSavedSignature'],
    ['associateSavedSignature', 'setDigitalSignatureToRx'],
    ['setDigitalSignatureToRx', 'toggleFaxButtons']]) {
    const start = js.indexOf(`function ${name}(`);
    const end = js.indexOf(`function ${next}(`, start + 1);
    assert(start >= 0 && end > start);
    vm.runInContext(js.slice(start, end), context);
  }
  const save = (id) => context.associateSavedSignature({ storedImageUrl: `/image?digitalSignatureId=${id}` }, '45');
  return { context, requests, warning, save, disabled: () => disabled, refreshes: () => refreshes };
}

test('fax remains locked until the signature association is explicitly confirmed', async () => {
  const s = setup();
  const pending = s.save('12');
  assert.equal(s.disabled(), true);
  assert.equal(s.context.isSignatureSaved, false);
  await flush();
  assert.equal(s.requests.length, 1);
  s.requests[0].resolve(confirmed());
  await pending;
  assert.equal(s.context.isSignatureSaved, true);
  assert.equal(s.context.hasStoredSignature, true);
  assert.equal(s.disabled(), false);
  assert.equal(s.refreshes(), 1);
});

test('half-letter print and reprint wait for the signature association to finish', async () => {
  for (const method of ['print', 'rePrint']) {
    const s = setup();
    const button = { disabled: false, style: {} };
    s.context.frames = { preview: { document: { getElementById: () => button } } };
    const submissions = [];
    s.context.onPrint2 = (...args) => submissions.push(args);
    const pending = s.save('12');
    assert.equal(button.disabled, true);
    assert.equal(button.style.opacity, '0.5');
    s.context.printHalfLetter(method, '45');
    assert.equal(submissions.length, 0, 'a PDF must not render the previous signature during the save');

    await flush();
    s.requests[0].resolve(confirmed());
    await pending;
    assert.equal(button.disabled, false);
    assert.equal(button.style.opacity, '');
    s.context.printHalfLetter(method, '45');
    assert.equal(submissions.length, 1);
    assert.equal(submissions[0][0], method);
    assert.equal(submissions[0][1], '45');
    assert.equal(submissions[0][6], 'PageSize.HALFLETTER');
  }
});

test('preview reload reflects the pending signature save and unlocks after confirmation', async () => {
  const s = setup();
  const pending = s.save('12');
  await flush();
  const button = { disabled: false, style: {} };
  s.context.frames.preview = { document: { getElementById: () => button } };
  s.context.setComment = () => {};
  const onload = js.match(/previewFrame\.addEventListener\('load', function \(\) \{([\s\S]*?)\n\s*\}\);/)[1];
  vm.runInContext(onload, s.context);
  assert.equal(button.disabled, true);
  assert.equal(button.style.cursor, 'wait');
  s.requests[0].resolve(confirmed());
  await pending;
  assert.equal(button.disabled, false);
  assert.equal(button.style.cursor, 'pointer');
});

for (const scenario of ['no-preview', 'missing-frame', 'loading-frame', 'missing-fields', 'inaccessible-frame', 'ready']) {
  test(`confirmed signature remains saved with the real preview refresh (${scenario})`, async () => {
    const s = setup();
    const signature = {};
    const imageField = {};
    s.context.hasPreview = scenario !== 'no-preview';
    s.context.counter = 0;
    s.context.frames = {};
    if (scenario === 'loading-frame') s.context.frames.preview = { document: null };
    if (scenario === 'missing-fields') s.context.frames.preview = { document: { getElementById: () => null } };
    if (scenario === 'inaccessible-frame') s.context.frames.preview = { get document() { throw new Error('fixture access denial'); } };
    if (scenario === 'ready') s.context.frames.preview = { document: {
      getElementById: id => id === 'signature' ? signature : id === 'imgFile' ? imageField : null,
    } };
    const start = js.indexOf('function refreshImage(');
    const end = js.indexOf('function sendFax(', start);
    assert(start >= 0 && end > start);
    vm.runInContext(js.slice(start, end), s.context);
    const pending = s.save('12');
    await flush();
    s.requests[0].resolve(confirmed());
    await pending;
    assert.equal(s.context.isSignatureSaved, true);
    assert.equal(s.context.signatureAssociationFailed, false);
    assert.equal(s.context.signatureAssociationPending, false);
    if (scenario === 'no-preview') assert.equal(s.disabled(), true, 'no preview still cannot be faxed');
    if (scenario === 'ready') {
      assert.match(signature.src, /rand=1$/);
      assert.match(signature.src, /source=signature_stored&digitalSignatureId=12&rand=1$/);
      assert.equal(imageField.value, '');
    }
  });
}

for (const failure of ['http', 'redirect', 'missing-marker', 'network']) {
  test(`signature ${failure} failure keeps fax and half-letter print locked even with an earlier stored signature`, async () => {
    const s = setup();
    const button = { disabled: false, style: {} };
    s.context.frames.preview = { document: { getElementById: () => button } };
    const submissions = [];
    s.context.onPrint2 = (...args) => submissions.push(args);
    s.context.hasStoredSignature = true;
    const pending = s.save('12');
    await flush();
    if (failure === 'network') s.requests[0].reject(new Error('fixture'));
    else s.requests[0].resolve({ ok: failure !== 'http', redirected: failure === 'redirect',
      headers: { get: () => failure === 'missing-marker' ? null : 'written' } });
    await pending;
    assert.equal(s.context.isSignatureSaved, false);
    assert.equal(s.context.signatureAssociationFailed, true);
    assert.equal(s.disabled(), true);
    assert.equal(s.warning.hidden, false);
    assert.equal(button.disabled, true);
    assert.equal(button.style.cursor, 'not-allowed');
    s.context.printHalfLetter('print', '45');
    s.context.printHalfLetter('rePrint', '45');
    assert.equal(submissions.length, 0);
  });
}

for (const method of ['print', 'rePrint']) {
  test(`a successful signature retry unlocks half-letter ${method}`, async () => {
    const s = setup();
    const button = { disabled: false, style: {} };
    s.context.frames.preview = { document: { getElementById: () => button } };
    const submissions = [];
    s.context.onPrint2 = (...args) => submissions.push(args);
    const failed = s.save('12');
    await flush();
    s.requests[0].reject(new Error('signature association failed'));
    await failed;
    s.context.printHalfLetter(method, '45');
    assert.equal(submissions.length, 0);

    const retry = s.save('13');
    await flush();
    assert.equal(button.disabled, true);
    s.requests[1].resolve(confirmed());
    await retry;
    assert.equal(s.context.signatureAssociationFailed, false);
    assert.equal(button.disabled, false);
    s.context.printHalfLetter(method, '45');
    assert.equal(submissions.length, 1);
    assert.equal(submissions[0][0], method);
    assert.equal(submissions[0][6], 'PageSize.HALFLETTER');
  });
}

test('repeated signature saves are serialized and only the latest completion unlocks fax', async () => {
  const s = setup();
  const first = s.save('12');
  const last = s.save('13');
  await flush();
  assert.equal(s.requests.length, 1);
  s.requests[0].resolve(confirmed());
  await first;
  await flush();
  assert.equal(s.requests.length, 2);
  assert.equal(s.disabled(), true);
  assert.match(s.requests[1].options.body, /digitalSignatureId=13/);
  s.requests[1].resolve(confirmed());
  await last;
  assert.equal(s.disabled(), false);
  assert.equal(s.refreshes(), 1);
});

test('invalid signature identifiers fail closed without sending an association request', async () => {
  const s = setup();
  await s.save('0');
  assert.equal(s.requests.length, 0);
  assert.equal(s.disabled(), true);
  assert.equal(s.warning.hidden, false);
});

test('an in-flight or already queued fax cannot have its signature association changed', async () => {
  for (const flag of ['faxSubmissionPending', 'faxQueued', 'faxSubmissionUncertain']) {
    const s = setup();
    s.context[flag] = true;
    assert.equal(await s.save('12'), false);
    assert.equal(s.requests.length, 0);
  }
});

test('direct fax submission returns before touching the preview while signature save is pending or failed', () => {
  for (const flag of ['signatureAssociationPending', 'signatureAssociationFailed']) {
    const s = setup();
    s.context[flag] = true;
    s.context.document.getElementById = () => { throw new Error('must not touch fax preview'); };
    const start = js.indexOf('function sendFax(');
    const end = js.indexOf('function unloadMess(', start);
    assert(start >= 0 && end > start);
    vm.runInContext(js.slice(start, end), s.context);
    assert.equal(s.context.sendFax(false), false);
  }
});

test('tablet retains the drawing on failure, rotates the token and blocks concurrent saves', () => {
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/TabletSignature.js'), 'utf8');
  const fields = { save: {}, clear: {}, signatureImage: {}, token: {value: 'initial'} };
  const requests = [];
  const events = [];
  const jQuery = () => ({serialize: () => fields.token.value});
  jQuery.ajax = options => requests.push(options);
  const context = {
    document: {getElementById: id => fields[id], querySelector: () => fields.token},
    jQuery, canvas: {style: {}, toDataURL: () => 'image'}, contextPath: '/carlos',
    _in_window: true, requestIdKey: 'initial', alert() {},
    OnSignEvent(saved, dirty, id) { events.push([saved, dirty, id]); }
  };
  vm.runInNewContext(source.slice(source.indexOf('var savingSignature'), source.indexOf('//function that runs once')), context);
  context.saveCanvas();
  context.saveCanvas();
  assert.equal(requests.length, 1);
  requests[0].error({status: 500, getResponseHeader: () => 'a'.repeat(32)});
  requests[0].complete();
  assert.equal(fields.save.disabled, false);
  assert.equal(events[0][1], true);
  context.saveCanvas();
  assert.equal(requests[1].data, 'a'.repeat(32));
  requests[1].success('<input type="hidden" name="signatureId" value="711"/>', 'ok',
    {getResponseHeader: () => 'b'.repeat(32)});
  requests[1].complete();
  assert.deepEqual(events[1], [true, false, '711']);
  assert.equal(fields.token.value, 'b'.repeat(32));
});
