/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const digest = value => require('node:crypto').createHash('sha256').update(value).digest('hex');
const acknowledged = value => ({ok: true, headers: {get: name => name === 'X-Carlos-Rx-Comment' ? 'written' : digest(value)}});

// Execute the actual JSP's browser functions. No browser, server or duplicate
// implementation is needed to exercise the delayed-save/click/event ordering.
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/viewScript.js'), 'utf8');
test('Print and Paste initially disables reprints and missing previews without fax JavaScript', () => {
  const marker = jsp.indexOf('id="printPasteButton"');
  const start = jsp.lastIndexOf('<input ', marker);
  const button = jsp.slice(start, jsp.indexOf('/>', marker) + 2);
  assert.ok(marker > start && start >= 0);
  assert.equal((button.match(/<input\b/g) || []).length, 1);
  assert.ok(button);
  assert.match(button, /<c:if test="\$\{viewScript\.reprint or not viewScript\.previewAvailable\}">disabled="disabled"<\/c:if>/);
});
function browserFunction(name, nextName) {
  const start = js.indexOf(`function ${name}(`);
  const end = js.indexOf(`function ${nextName}(`, start + 1);
  assert.ok(start >= 0 && end > start, `missing JS function ${name}`);
  return js.slice(start, end);
}

function setup(priorReadOnly = false, priorSaveDisabled = false) {
  const notes = { value: 'note at fax click', readOnly: priorReadOnly, disabled: false };
  const save = { disabled: priorSaveDisabled };
  const previewForm = { elements: { rx_no_newlines: { value: 'prescription' } } };
  const elements = {
    additionalNotes: notes,
    saveAdditionalNotes: save,
    additionalNotesSaveError: { hidden: true },
    faxButton: { disabled: false },
    faxPasteButton: { disabled: false },
    printPasteButton: { disabled: false },
    faxPasteRetryRow: { style: { display: 'none' } },
    faxPasteRetryButton: { disabled: false },
    faxPasteUncertain: { hidden: true },
    faxPasteRecoveryText: { value: '' },
    faxSubmissionUncertain: { hidden: true },
    faxSubmissionRecoveryText: { hidden: true, value: '' },
    faxPreviewChanged: { hidden: true },
    rxPreviewLoading: {hidden: true},
    faxNumber: { selectedIndex: 0, options: [{ value: '5555555555' }] },
    preview: { contentWindow: { document: { getElementById: () => previewForm } } },
  };
  const previewElements = { preview2Form: previewForm, finalFax: { value: '' }, additNotes: { style: {} } };
  const savedBodies = [];
  const deferredTimeouts = [];
  const clearedTimeouts = [];
  const closedWindows = [];
  const modalHandlers = new Map();
  const windowHandlers = new Map();
  const modal = {
    addEventListener: (event, handler) => modalHandlers.set(event, handler),
    removeEventListener: (event) => modalHandlers.delete(event),
  };
  let releaseSave;
  const saveGate = new Promise((resolve) => { releaseSave = resolve; });
  const context = vm.createContext({
    console,
    ctx: '/carlos',
    viewScriptDemographicNo: '1',
    viewScriptChartContext: '1',
    satelliteAddresses: [],
    msgs: {},
    config: {
      pdfActionBase: '/carlos/form/createcustomedpdf',
      signatureRequestId: 'fixture-req',
      prefPharmacy: 'Example Pharmacy',
      pharmacyFax: '5555555555',
      pharmacyPhoneSegment: '',
      loggedInProviderName: 'Dr Example',
      providerNo: '1',
      providerName: 'Dr Example',
      faxTimestamp: '11-Sep-2026 01:23 PM',
      pasteAsterisk: false,
    },
    document: { getElementById: (id) => elements[id] || null },
    frames: { preview: { document: {
      getElementById: (id) => previewElements[id],
      getElementsByName: () => [{ value: '' }],
    } } },
    onbeforeunload: () => 'unsaved',
    top: { close: () => { closedWindows.push(true); } },
    addEventListener: (event, handler) => windowHandlers.set(event, handler),
    parent: { document: { getElementById: () => modal } },
    setTimeout: (fn) => { deferredTimeouts.push(fn); return deferredTimeouts.length; },
    clearTimeout: (id) => { clearedTimeouts.push(id); },
    faxScriptNo: '12345',
    savedAdditionalNotesHash: digest('original notes'),
    notesConflict: false,
    faxSubmissionPending: false,
    faxSubmissionUncertain: false,
    faxPreviewReloading: false,
    faxNotesState: null,
    pendingNotesSave: Promise.resolve(),
    pendingFaxCancellation: null,
    faxQueued: false,
    faxPasteRetryText: null,
    lastFaxPasteText: null,
    faxPasteCanRetry: false,
    faxPasteRetryPending: false,
    hasPreview: true,
    isReprint: false,
    hasFaxNumber: true,
    hasFaxSenderAccount: true,
    canFaxScript: true,
    isSignatureSaved: true,
    signatureAssociationPending: false,
    signatureAssociationFailed: false,
    hasStoredSignature: false,
    getCsrfToken: () => 'fixture-token',
    fetch: async (_url, options) => {
      savedBodies.push(options.body);
      await saveGate;
      return acknowledged(new URLSearchParams(options.body).get('comment'));
    },
  });
  context.window = context;
  for (const [name, next] of [
    ['cancelPendingFax', 'bindFaxModalCancellation'],
    ['bindFaxModalCancellation', 'resetStash'],
    ['addNotes', 'printIframe'],
    ['lockFaxNotes', 'unlockFaxNotes'],
    ['unlockFaxNotes', 'setFaxControlsDisabled'],
    ['setFaxControlsDisabled', 'shouldDisableFaxControls'],
    ['shouldDisableFaxControls', 'resetFailedFaxSubmission'],
    ['resetFailedFaxSubmission', 'matchesFaxPreview'],
    ['matchesFaxPreview', 'restoreFaxPreviewAfterFailure'],
    ['enterFaxPasteRecovery', 'retryFaxPaste'],
    ['retryFaxPaste', 'refreshImage'],
    ['sendFax', 'unloadMess'],
  ]) vm.runInContext(browserFunction(name, next), context);
  return { context, notes, save, elements, savedBodies, releaseSave, deferredTimeouts, clearedTimeouts, closedWindows,
    modalHandlers, windowHandlers };
}

test('a failed blur save is observed immediately, stays rejected for fax, and shows a recoverable warning', async () => {
  const { context, elements } = setup();
  context.fetch = async () => { throw new Error('fixture save rejection'); };
  context.addNotes();
  const failedSave = context.pendingNotesSave;
  // Yield before attaching a consumer: an unhandled rejection here fails node:test.
  await new Promise(setImmediate);
  assert.equal(elements.additionalNotesSaveError.hidden, false);
  await assert.rejects(failedSave, /fixture save rejection/);
  assert.equal(context.pendingNotesSave, failedSave, 'the UI observer must not replace the rejected fax guard');
  context.fetch = async () => acknowledged(context.document.getElementById('additionalNotes').value);
  context.addNotes();
  await context.pendingNotesSave;
  assert.equal(elements.additionalNotesSaveError.hidden, true);
  assert.match(jsp, /<p id="additionalNotesSaveError"[^>]*role="alert"[^>]*hidden(?:="hidden")?>/);
});

for (const previewState of ['absent-frame', 'absent-document', 'absent-elements', 'inaccessible']) {
  test(`notes still save when preview is ${previewState}`, async () => {
    const fixture = setup();
    const { context, notes, savedBodies, releaseSave } = fixture;
    notes.value = 'exact note\nwith an apostrophe and &';
    if (previewState === 'absent-frame') delete context.frames.preview;
    if (previewState === 'absent-document') context.frames.preview.document = null;
    if (previewState === 'absent-elements') context.frames.preview.document = {
      getElementById: () => null, getElementsByName: () => [],
    };
    if (previewState === 'inaccessible') Object.defineProperty(context.frames.preview, 'document', {
      get() { throw new Error('cross-origin preview'); },
    });
    try {
      assert.doesNotThrow(() => context.addNotes());
    } finally {
      releaseSave();
      await context.pendingNotesSave;
    }
    assert.equal(savedBodies.length, 1);
    assert.equal(new URLSearchParams(savedBodies[0]).get('comment'), notes.value);
  });
}

for (const [input, expected] of [
  ['', ''], [' \t\r\n ', ''], ['\u00a0\u2003', ''],
  ['  Keep internal  spaces\nSecond line \r\n', 'Keep internal  spaces\nSecond line'],
]) {
  test(`Fax & Paste trims surrounding notes and omits blank notes: ${JSON.stringify(input)}`, () => {
    const { context, notes } = setup();
    notes.value = input;
    let captured;
    context.onPrint2 = (_method, _script, _pdf, _paste, text) => { captured = text; };
    assert.equal(context.sendFax(true), true);
    assert.equal(captured, 'prescription\n' + (expected ? expected + '\n' : ''));
    assert.equal(notes.value, input, 'Pasting must not rewrite the stored prescription note');
  });

  test(`Print and Paste trims surrounding notes and omits blank notes: ${JSON.stringify(input)}`, async () => {
    const { context, notes } = setup();
    context.parent = { opener: null };
    context.frames.preview = { document: { forms: [{ rx_no_newlines: { value: 'prescription' } }], getElementById: () => ({}) } };
    const writes = [];
    context.writeToEncounter = (_print, text) => { writes.push(text); return Promise.resolve(true); };
    context.alert = message => { throw new Error(message); };
    vm.runInContext(browserFunction('printPaste2Parent', 'writeToEncounter'), context);
    notes.value = '';
    assert.equal(await context.printPaste2Parent(true, false, true), true);
    notes.value = input;
    assert.equal(await context.printPaste2Parent(true, false, true), true);
    assert.equal(writes[1], writes[0].replace('prescription\n',
      'prescription\n' + (expected ? expected + '\n' : '')));
    assert.equal(notes.value, input, 'Pasting must not rewrite the stored prescription note');
  });
}

for (const pasteAfterSuccess of [false, true]) {
  test(`pending ${pasteAfterSuccess ? 'Fax & Paste' : 'Fax'} blocks later note writes`, async () => {
    const fixture = setup();
    const { context, notes, save, savedBodies, releaseSave } = fixture;
    let submitted;
    context.onPrint2 = (_method, _script, _pdf, paste, capturedText) => {
      submitted = context.pendingNotesSave.then(() => ({ paste, capturedText, note: notes.value }));
    };
    context.addNotes(); // textarea blur happens before the Fax click
    assert.equal(context.sendFax(pasteAfterSuccess), true);
    assert.equal(notes.readOnly, true);
    assert.equal(save.disabled, true);
    const pendingSave = context.pendingNotesSave;
    notes.value = 'late edit that must not reach the prescription';
    assert.equal(context.addNotes(), false); // queued event/direct handler call
    assert.equal(context.pendingNotesSave, pendingSave);
    assert.equal(notes.value, 'note at fax click');
    assert.equal(context.sendFax(pasteAfterSuccess), false);
    releaseSave();
    const result = await submitted;
    assert.equal(savedBodies.length, 1);
    assert.equal(new URLSearchParams(savedBodies[0]).get('comment'), 'note at fax click');
    assert.equal(result.note, 'note at fax click');
    assert.equal(result.paste, pasteAfterSuccess);
    assert.equal(result.capturedText, pasteAfterSuccess ? 'prescription\nnote at fax click\n' : null);
    assert.equal(notes.readOnly, true); // retain the queued document state on success
  });
}

for (const priorReadOnly of [false, true]) {
  test(`failed fax restores prior note controls (readOnly=${priorReadOnly})`, () => {
    const { context, notes, save } = setup(priorReadOnly, priorReadOnly);
    const unload = context.window.onbeforeunload;
    context.onPrint2 = () => { throw new Error('fixture submission failure'); };
    assert.throws(() => context.sendFax(false), /fixture submission failure/);
    assert.equal(context.faxSubmissionPending, false);
    assert.equal(context.faxNotesState, null);
    assert.equal(notes.readOnly, priorReadOnly);
    assert.equal(notes.disabled, false);
    assert.equal(save.disabled, priorReadOnly);
    assert.equal(context.window.onbeforeunload, unload);
  });
}

test('queued fax with a failed encounter paste offers a retry and refuses a second fax', async () => {
  const { context, notes, elements, deferredTimeouts, closedWindows } = setup();
  context.onPrint2 = () => {};
  assert.equal(context.sendFax(true), true);

  // Fax accepted by the server, encounter write rejected.
  const queuedFaxText = '[Rx faxed to Example Pharmacy Fax#: 5555555555 prescribed by Dr Example, 11-Sep-2026 01:23 PM]\nprescription\nnote at fax click\n';
  context.faxPasteCanRetry = true; // explicit rejection before any encounter write
  context.enterFaxPasteRecovery(queuedFaxText);

  assert.equal(context.faxSubmissionPending, false); // no longer stuck mid-submission
  assert.equal(context.faxQueued, true);
  assert.equal(elements.faxPasteRetryRow.style.display, '');
  assert.equal(elements.faxPasteRetryButton.disabled, false);
  assert.equal(elements.faxButton.disabled, true); // the pharmacy already has this script
  assert.equal(elements.faxPasteButton.disabled, true);
  assert.equal(context.sendFax(true), false);
  assert.equal(notes.readOnly, true); // still holds exactly what was faxed, selectable to copy
  notes.value = 'edit after the fax went out';
  assert.equal(context.addNotes(), false);
  assert.equal(notes.value, 'note at fax click');

  // A retry that fails again leaves the recovery path available.
  const pasteAttempts = [];
  context.printPaste2Parent = (print, fax, pasteRx, text, useAsIs) => {
    pasteAttempts.push({ print, fax, pasteRx, text, useAsIs });
    return Promise.resolve(pasteAttempts.length > 1);
  };
  assert.equal(context.retryFaxPaste(), true);
  assert.equal(context.retryFaxPaste(), false); // do not dispatch concurrent appends
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(pasteAttempts, [
    { print: false, fax: true, pasteRx: true, text: queuedFaxText, useAsIs: true },
  ]);
  assert.equal(elements.faxPasteRetryButton.disabled, false);
  assert.equal(elements.faxPasteRetryRow.style.display, '');
  assert.equal(closedWindows.length, 0);

  // A successful retry pastes the faxed text, hides the retry and closes the window.
  assert.equal(context.retryFaxPaste(), true);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(pasteAttempts.length, 2);
  assert.equal(pasteAttempts[1].text, queuedFaxText);
  assert.equal(pasteAttempts[1].useAsIs, true);
  assert.equal(context.faxPasteRetryText, null);
  assert.equal(elements.faxPasteRetryRow.style.display, 'none');
  assert.equal(context.retryFaxPaste(), false); // nothing left to retry
  assert.equal(deferredTimeouts.length, 1);
  deferredTimeouts[0]();
  assert.equal(closedWindows.length, 1);
});

test('uncertain encounter outcome preserves text but cannot retry or resend', () => {
  const { context, elements } = setup();
  context.faxPasteCanRetry = false;
  context.enterFaxPasteRecovery('exact queued fax text');
  assert.equal(elements.faxPasteRetryButton.disabled, true);
  assert.equal(elements.faxPasteUncertain.hidden, false);
  assert.equal(elements.faxPasteRecoveryText.value, 'exact queued fax text');
  assert.equal(context.retryFaxPaste(), false);
  assert.equal(context.sendFax(true), false);
});

function faxResultFixture({ submitThrows = false, notesReject = false, notesGate, script = '12345', patient = '1', missing = false } = {}) {
  const fixture = setup();
  const { context, elements } = fixture;
  const frame = elements.preview;
  const form = frame.contentWindow.document.getElementById('preview2Form');
  let handler;
  let submissions = 0;
  let result = missing ? 'markerless' : 'preview';
  elements.printPageSize = { value: 'A4' };
  elements.addressSel = { value: 'none' };
  frame.addEventListener = (_event, callback) => { handler = callback; };
  frame.removeEventListener = () => {};
  frame.getAttribute = () => '/rx/ViewPreview2?scriptId=12345';
  form.querySelector = () => ({ value: '' });
  form.getAttribute = () => script;
  form.elements.demographic_no = { value: patient };
  form.submit = () => {
    submissions += 1;
    if (submitThrows) throw new Error('submit outcome unknown');
  };
  context.frames.preview.document.getElementById = (id) => {
    if (result === 'inaccessible') throw new Error('response inaccessible');
    if (id === 'preview2Form') return result === 'preview' ? form : null;
    if (id === 'fax-success') return result === 'success' ? {} : null;
    if (id === 'fax-failure' && result === 'voided') return {dataset: {stalePreview: 'true'}};
    if (id === 'fax-failure') return result === 'failure' ? {} : null;
    return null;
  };
  frame.contentWindow.document = context.frames.preview.document;
  context.console = { log() {}, error() {} };
  context.alert = () => {};
  context.lockFaxNotes();
  context.faxSubmissionPending = true;
  context.setFaxControlsDisabled(true);
  if (notesReject) context.pendingNotesSave = Promise.reject(new Error('notes not saved'));
  if (notesGate) context.pendingNotesSave = notesGate;
  vm.runInContext(browserFunction('printHalfLetter', 'onPrint2'), context);
  vm.runInContext(browserFunction('restoreFaxPreviewAfterFailure', 'markFaxSubmissionUncertain'), context);
  vm.runInContext(browserFunction('markFaxSubmissionUncertain', 'enterFaxPasteRecovery'), context);
  vm.runInContext(browserFunction('onPrint2', 'setComment'), context);
  context.bindFaxModalCancellation();
  context.onPrint2('oscarRxFax', '12345', 'attempt-id', false, 'captured prescription text', () => 'unsaved');
  return { ...fixture, submissions: () => submissions, load: (state) => { result = state; handler(); } };
}

test('half-letter printing preserves a delayed fax target and locked notes', async () => {
  let finishNotes;
  const notesGate = new Promise((resolve) => { finishNotes = resolve; });
  const fixture = faxResultFixture({ notesGate });
  const { context, elements, notes } = fixture;
  const form = elements.preview.contentWindow.document.getElementById('preview2Form');
  const submissions = [];
  const submit = form.submit;
  form.submit = () => {
    submissions.push({ target: form.target, action: form.action });
    submit();
  };

  context.printHalfLetter('print', '12345');
  assert.equal(submissions.length, 1);
  assert.equal(submissions[0].target, '_blank');
  const print = new URL(submissions[0].action, 'https://fixture.invalid');
  assert.equal(print.searchParams.get('__method'), 'print');
  assert.equal(print.searchParams.get('scriptId'), '12345');
  assert.equal(print.searchParams.get('rxPageSize'), 'PageSize.HALFLETTER');
  assert.equal(context.faxSubmissionPending, true);
  assert.equal(notes.readOnly, true);

  finishNotes();
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(submissions.length, 2);
  assert.equal(submissions[1].target, '');
  const fax = new URL(submissions[1].action, 'https://fixture.invalid');
  assert.equal(fax.searchParams.get('__method'), 'oscarRxFax');
  assert.equal(fax.searchParams.get('scriptId'), '12345');
  assert.equal(context.faxSubmissionPending, true);
  assert.equal(notes.readOnly, true);
});

test('half-letter printing requires an available preview and permits reprints', () => {
  const { context } = setup();
  const submissions = [];
  vm.runInContext(browserFunction('printHalfLetter', 'onPrint2'), context);
  context.onPrint2 = (...args) => submissions.push(args);
  context.hasPreview = false;
  context.printHalfLetter('print', '12345');
  context.hasPreview = true;
  context.frames.preview = null;
  context.printHalfLetter('print', '12345');
  assert.equal(submissions.length, 0);
  context.frames.preview = {};
  context.isReprint = true;
  context.printHalfLetter('rePrint', '12345');
  assert.equal(submissions.length, 1);
  assert.equal(submissions[0][0], 'rePrint');
  assert.equal(submissions[0][6], 'PageSize.HALFLETTER');
});

for (const cancellation of ['modal hide', 'reset', 'pagehide']) {
  test(`${cancellation} cancels a deferred fax without claiming an in-flight fax was cancelled`, async () => {
    let finishNotes;
    const notesGate = new Promise((resolve) => { finishNotes = resolve; });
    const fixture = faxResultFixture({ notesGate });
    if (cancellation === 'modal hide') fixture.modalHandlers.get('hide.bs.modal')();
    else if (cancellation === 'pagehide') {
      const hide = fixture.windowHandlers.get('pagehide');
      hide({ persisted: true });
      assert.equal(fixture.context.pendingFaxCancellation, null);
      assert.equal(fixture.modalHandlers.has('hide.bs.modal'), true);
      hide({ persisted: false });
    } else fixture.context.cancelPendingFax();
    finishNotes();
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(fixture.submissions(), 0);
    assert.equal(fixture.context.faxSubmissionPending, false);
    assert.equal(fixture.notes.readOnly, false);
    assert.equal(fixture.context.pendingFaxCancellation, null);
    if (cancellation === 'pagehide') assert.equal(fixture.modalHandlers.size, 0);
  });
}

test('dismissal after the fax POST starts never resets an uncertain in-flight operation', async () => {
  const fixture = faxResultFixture();
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(fixture.submissions(), 1);
  fixture.modalHandlers.get('hide.bs.modal')();
  assert.equal(fixture.context.faxSubmissionPending, true);
  assert.equal(fixture.notes.readOnly, true);
  fixture.load('markerless');
  assert.equal(fixture.context.faxSubmissionUncertain, true);
});

test('prescription reset and clear actions cancel the deferred fax before changing the stash', () => {
  assert.match(browserFunction('resetStash', 'printHalfLetter'), /function resetStash\(\)\s*\{\s*cancelPendingFax\(\);/);
  assert.match(browserFunction('clearPending', 'clearPendingFax'), /function clearPending\(\)\s*\{\s*cancelPendingFax\(\);/);
});

for (const result of ['markerless', 'inaccessible']) {
  test(`inconclusive ${result} fax result never permits another transmission`, async () => {
    const fixture = faxResultFixture();
    await new Promise((resolve) => setImmediate(resolve));
    fixture.load('preview'); // late initial iframe load is not a fax result
    assert.equal(fixture.context.faxSubmissionPending, true);
    fixture.load(result);
    assert.equal(fixture.context.faxSubmissionUncertain, true);
    assert.equal(fixture.context.faxQueued, false); // do not claim success
    assert.equal(fixture.elements.faxSubmissionUncertain.hidden, false);
    assert.equal(fixture.context.sendFax(true), false);
    assert.equal(fixture.context.onPrint2('oscarRxFax'), false);
    assert.equal(fixture.context.addNotes(), false);
    assert.equal(fixture.notes.readOnly, true);
    assert.equal(fixture.elements.printPasteButton.disabled, true);
    assert.deepEqual(fixture.clearedTimeouts, [1]);
    assert.equal(fixture.submissions(), 1);
  });
}

test('explicit fax-failure restores controls but fax-success retains the queue lock', async () => {
  for (const result of ['failure', 'success']) {
    const fixture = faxResultFixture();
    await new Promise((resolve) => setImmediate(resolve));
    fixture.load(result);
    assert.equal(fixture.context.faxSubmissionUncertain, false);
    if (result === 'failure') {
      assert.equal(fixture.context.faxPreviewReloading, true);
      assert.equal(fixture.elements.faxButton.disabled, true);
      fixture.load('preview');
      assert.equal(fixture.context.faxPreviewReloading, false);
    }
    assert.equal(fixture.context.faxQueued, result === 'success');
    assert.equal(fixture.elements.faxButton.disabled, result === 'success');
    assert.equal(fixture.notes.readOnly, result === 'success');
  }
});

test('an exception after submit begins is uncertain, but a notes rejection never submits', async () => {
  const uncertain = faxResultFixture({ submitThrows: true });
  const rejected = faxResultFixture({ notesReject: true });
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(uncertain.context.faxSubmissionUncertain, true);
  assert.equal(uncertain.submissions(), 1);
  assert.equal(rejected.context.faxSubmissionUncertain, false);
  assert.equal(rejected.context.faxSubmissionPending, false);
  assert.equal(rejected.notes.readOnly, false);
  assert.equal(rejected.submissions(), 0);
});

test('a failed preview reload keeps fax and note writes disabled', async () => {
  const fixture = faxResultFixture();
  await new Promise((resolve) => setImmediate(resolve));
  fixture.load('failure');
  fixture.load('markerless');
  assert.equal(fixture.context.faxSubmissionUncertain, false); // explicit no-queue result is known
  assert.equal(fixture.context.faxPreviewReloading, true);
  assert.equal(fixture.notes.readOnly, true);
  assert.equal(fixture.context.sendFax(false), false);
  assert.equal(fixture.context.addNotes(), false);
});

test('preview identity must match both the originating script and patient', () => {
  const { context } = setup();
  const form = { getAttribute: () => '12345', elements: { demographic_no: { value: '1' } } };
  assert.equal(context.matchesFaxPreview(form), true);
  form.getAttribute = () => '54321';
  assert.equal(context.matchesFaxPreview(form), false);
  form.getAttribute = () => '12345';
  form.elements.demographic_no.value = '2';
  assert.equal(context.matchesFaxPreview(form), false);
  assert.equal(context.matchesFaxPreview(null), false);
});

for (const options of [{ script: '54321' }, { patient: '2' }, { missing: true }]) {
  test(`missing or mismatched preview cannot submit: ${JSON.stringify(options)}`, async () => {
    const fixture = faxResultFixture(options);
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(fixture.submissions(), 0);
    assert.equal(fixture.context.hasPreview, !!options.missing, 'a loading document must remain retryable after its form arrives');
    assert.equal((options.missing ? fixture.elements.rxPreviewLoading : fixture.elements.faxPreviewChanged).hidden, false);
    assert.equal(fixture.context.faxSubmissionPending, false);
    if (!options.missing) assert.equal(fixture.elements.faxButton.disabled, true);
  });
}

test('missing fax load event times out to uncertainty, never to safe retry', async () => {
  const fixture = faxResultFixture();
  await new Promise((resolve) => setImmediate(resolve));
  fixture.deferredTimeouts[0]();
  assert.equal(fixture.context.faxSubmissionPending, false);
  assert.equal(fixture.context.faxSubmissionUncertain, true);
  assert.equal(fixture.context.faxQueued, false);
  assert.equal(fixture.elements.faxSubmissionRecoveryText.value, 'captured prescription text');
  assert.equal(fixture.elements.faxSubmissionRecoveryText.hidden, false);
  assert.equal(fixture.context.sendFax(true), false);
  assert.equal(fixture.elements.printPasteButton.disabled, true);
  assert.deepEqual(fixture.clearedTimeouts, [1]);
});

test('missing fax prerequisites alone do not disable Print and Paste', () => {
  const fixture = setup();
  fixture.context.hasFaxSenderAccount = false;
  fixture.context.setFaxControlsDisabled(true);
  assert.equal(fixture.elements.faxButton.disabled, true);
  assert.equal(fixture.elements.printPasteButton.disabled, false);
});

test('recalculating controls preserves the historical-reprint restriction', () => {
  const fixture = setup();
  fixture.context.isReprint = true;
  fixture.context.setFaxControlsDisabled(false);
  assert.equal(fixture.elements.printPasteButton.disabled, true);
});

test('Print and Paste works without fax-only variables and rejects historical reprints', async () => {
  const { context } = setup();
  delete context.hasFaxNumber;
  delete context.hasFaxSenderAccount;
  delete context.canFaxScript;
  delete context.hasStoredSignature;
  context.window.parent = { opener: null };
  const writes = [];
  context.writeToEncounter = (print, text) => { writes.push({ print, text }); return Promise.resolve(true); };
  context.alert = (message) => { throw new Error(message); };
  vm.runInContext(browserFunction('printPaste2Parent', 'writeToEncounter'), context);
  assert.equal(await context.printPaste2Parent(true, false, true, 'captured prescription'), true);
  assert.equal(writes.length, 1);
  assert.equal(writes[0].print, true);
  assert.ok(writes[0].text.includes('captured prescription'));
  context.isReprint = true;
  assert.equal(await context.printPaste2Parent(true, false, true, 'old prescription'), false);
  assert.equal(writes.length, 1);
  // The declarations must remain unconditional, not under the later rxFaxEnabled branch
  // that supplies the fax-only variables.
  const declarations = js.slice(js.indexOf('window.POLL_TIME'), js.indexOf('if (rxFaxEnabled)'));
  assert.match(declarations, /window\.hasPreview =/);
  assert.match(declarations, /window\.isReprint =/);
  assert.ok(!declarations.includes('if (rxFaxEnabled)'));
});

test('the Rx opener shortcut requires the originating patient and chart program context', () => {
  const { context } = setup();
  vm.runInContext(browserFunction('matchesRxChart', 'writeToEncounter'), context);
  const form = { elements: { demographicNo: { value: '1' }, chartContext: { value: '1' } } };
  assert.equal(context.matchesRxChart(form), true);
  form.elements.chartContext.value = 'other-program';
  assert.equal(context.matchesRxChart(form), false);
  delete form.elements.chartContext;
  assert.equal(context.matchesRxChart(form), false);
  form.elements.chartContext = { value: '1' };
  form.elements.demographicNo.value = '2';
  assert.equal(context.matchesRxChart(form), false);
  assert.equal(Boolean(context.matchesRxChart(null)), false);
});

test('chart reopening preserves another program window and uses an origin-specific popup name', () => {
  const { context } = setup();
  const opened = [];
  const form = { elements: { demographicNo: { value: '1' }, chartContext: { value: 'other-program' } } };
  const opener = { location: 'other-program-chart', document: { forms: { caseManagementEntryForm: form } } };
  context.parent = { opener };
  context.open = (url, name) => { opened.push({ url, name }); return { opened: true }; };
  vm.runInContext(browserFunction('matchesRxChart', 'writeToEncounter'), context);
  vm.runInContext(browserFunction('openEncounter', 'pasteRxToEchart'), context);
  context.openEncounter();
  assert.equal(opener.location, 'other-program-chart');
  assert.equal(opened.length, 1);
  assert.equal(opened[0].name, 'encounter1_1');
  assert.match(opened[0].url, /&chartContext=1$/);
  form.elements.chartContext.value = '1';
  context.openEncounter();
  assert.match(opener.location, /&chartContext=1$/);
  assert.equal(opened.length, 1, 'the matching chart should be reused');
});

function encounterFixture(fetchResult) {
  const { context } = setup();
  let requests = 0;
  context.alert = () => {};
  context.fetch = async () => {
    requests += 1;
    if (fetchResult instanceof Error) throw fetchResult;
    return fetchResult;
  };
  context.openEncounter = () => { throw new Error('window failed after commit'); };
  vm.runInContext(browserFunction('writeToEncounter', 'openEncounter'), context);
  return { context, requests: () => requests };
}

test('acknowledged append stays successful when opening encounter fails', async () => {
  const { context, requests } = encounterFixture({ ok: true, headers: { get: () => 'written' } });
  assert.equal(await context.writeToEncounter(false, 'rx text'), true);
  assert.equal(context.faxPasteCanRetry, false);
  assert.equal(requests(), 1);
});

for (const [label, response, retryable] of [
  ['lost response after commit', new Error('connection lost'), false],
  ['server error after save', { ok: false, status: 500, headers: { get: () => null } }, false],
  ['login redirect', { ok: true, redirected: true, status: 200, headers: { get: () => null } }, false],
  ['explicit pre-write rejection', { ok: false, status: 409, headers: { get: () => 'not-written' } }, true],
]) test(label, async () => {
  const { context } = encounterFixture(response);
  assert.equal(await context.writeToEncounter(false, 'rx text'), false);
  assert.equal(context.faxPasteCanRetry, retryable);
});

test('local insertion acknowledges success even if layout fails; missing editor returns no-write', () => {
  const chart = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');
  // From the Sign & Save hold the paste consults, through the paste itself.
  const source = chart.slice(chart.indexOf('var noteSignPreflightPending'), chart.indexOf('function writeToEncounterNote('));
  const editor = { value: '' };
  const messages = [];
  const context = vm.createContext({
    console: { error: (...parts) => messages.push(...parts) }, caseNote: 'caseNote', document: { getElementById: () => editor },
    adjustCaseNote: () => { throw new Error('SensitiveFixturePatient layout'); }, setCaretPosition: () => {},
  });
  vm.runInContext(source, context);
  for (const hold of ['noteSignPreflightPending', 'measurementDraftPending']) {
    context[hold] = true;
    assert.equal(context.pasteToEncounterNote('rx text', null, null, null, true), false);
    context[hold] = false;
    assert.equal(context.releaseHeldNoteInsertions(), 0);
    assert.equal(editor.value, '');
  }
  assert.equal(context.pasteToEncounterNote('rx text', null, null, null, true), true);
  assert.equal(editor.value, '\nrx text');
  assert(messages.every(message => typeof message === 'string'));
  assert.doesNotMatch(messages.join(' '), /SensitiveFixturePatient/);
  context.document.getElementById = () => null;
  assert.equal(context.pasteToEncounterNote('rx text'), false);
  assert.equal(editor.value, '\nrx text');
});

for (const state of ['missing-frame', 'missing-document', 'missing-input', 'inaccessible']) {
  test(`early fax click is visible and has no submission side effects: ${state}`, () => {
    const {context, elements} = setup();
    const unload = context.window.onbeforeunload;
    if (state === 'missing-frame') delete context.frames.preview;
    else if (state === 'missing-document') context.frames.preview.document = null;
    else if (state === 'missing-input') context.frames.preview.document.getElementById = () => null;
    else Object.defineProperty(context.frames.preview, 'document', {get() {throw new Error('loading');}});
    assert.equal(context.sendFax(false), false);
    assert.equal(context.faxSubmissionPending, false);
    assert.equal(context.window.onbeforeunload, unload);
    assert.equal(elements.rxPreviewLoading.hidden, false);
  });
}

test('queued note edits submit the last confirmed digest without resending the original note', async () => {
  const {context, notes, releaseSave, savedBodies} = setup();
  notes.value = 'First edit'; context.addNotes();
  notes.value = 'Second edit'; context.addNotes();
  releaseSave(); await context.pendingNotesSave;
  assert.equal(savedBodies.length, 2);
  assert.equal(new URLSearchParams(savedBodies[0]).get('originalCommentHash'), digest('original notes'));
  assert.equal(new URLSearchParams(savedBodies[1]).get('originalCommentHash'), digest('First edit'));
  assert.equal(context.savedAdditionalNotesHash, digest('Second edit'));
});

test('a successful-looking notes response without a write acknowledgement remains visibly unconfirmed', async () => {
  const {context, elements} = setup();
  context.fetch = async () => ({ok: true, status: 200, headers: {get: () => null}});
  context.addNotes(); await assert.rejects(context.pendingNotesSave, /ViewAddRxComment/);
  assert.equal(elements.additionalNotesSaveError.hidden, false);
  assert.equal(context.savedAdditionalNotesHash, digest('original notes'));
});


test('a note conflict blocks Print until an acknowledged retry and never resends original clinical prose', async () => {
  const {context, notes, elements} = setup();
  context.fetch = async () => ({ok: false, status: 409, headers: {get: () => null}});
  context.addNotes(); await assert.rejects(context.pendingNotesSave, /ViewAddRxComment/);
  assert.equal(context.notesConflict, true);
  vm.runInContext(browserFunction('printIframe', 'printPaste2Parent'), context);
  assert.equal(context.printIframe(), false);
  assert.equal(elements.additionalNotesSaveError.hidden, false);
  context.fetch = async (_url, options) => {
    const body = new URLSearchParams(options.body);
    assert.equal(body.has('originalComment'), false);
    assert.match(body.get('originalCommentHash'), /^[a-f0-9]{64}$/);
    return acknowledged(notes.value);
  };
  context.addNotes(); await context.pendingNotesSave;
  assert.equal(context.notesConflict, false);
});

test('a stale preview keeps the refusal visible and disables fax retries', async () => {
  const fixture = faxResultFixture();
  await new Promise((resolve) => setImmediate(resolve));
  fixture.load('voided');
  assert.equal(fixture.context.faxPreviewReloading, false);
  assert.equal(fixture.context.faxSubmissionPending, false);
  assert.equal(fixture.elements.faxButton.disabled, true);
  assert.equal(fixture.elements.faxPreviewChanged.hidden, false);
});
