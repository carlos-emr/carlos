/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../src/main/webapp');
const read = file => fs.readFileSync(path.join(web, file), 'utf8');
const view = read('WEB-INF/jsp/carlosrx/ViewScript2.jsp');
const actions = read('carlosrx/print/actions.js');

function fromView(name) {
    const start = view.indexOf('function ' + name + '(');
    assert.notEqual(start, -1, name);
    const indent = view.slice(view.lastIndexOf('\n', start) + 1, start);
    const end = view.indexOf('\n' + indent + '}', start);
    assert.notEqual(end, -1, name);
    return view.slice(start, end + indent.length + 2).replace('<%= bean.getDemographicNo() %>', '11');
}

// Use the actual page handlers and gates with inert DOM controls. No signature or fax leaves the test.
function workspace(patient = '11', script = '24', delayed = false) {
    const calls = [];
    const controls = {};
    const control = () => ({ dataset: {}, addEventListener(event, listener) { this[event] = listener; } });
    for (const id of ['preview', 'addToNote', 'printButton', 'faxButton', 'removePharmacy', 'printPageSize',
        'signedNotice', 'signatureAssociationError', 'standaloneTitle', 'faxPreviewChanged', 'rxPreviewLoading', 'additionalNotesSaveError']) {
        controls[id] = control();
    }
    const form = {
        getAttribute: name => name === 'data-script-id' ? script : null,
        elements: { demographic_no: { value: patient } },
        querySelector: () => null
    };
    const preview = { paperSize: {}, compactPrint: {} };
    if (!delayed) {
        preview.preview2Form = form;
        preview.signature = { dataset: { signatureId: '8' }, complete: true, naturalWidth: 300 };
    }
    controls.preview.contentDocument = { getElementById: id => preview[id], getElementsByName: () => [] };
    const state = {
        document: { getElementById: id => controls[id], querySelectorAll: () => [] },
        window: { confirm: () => false }, frames: { preview: { document: controls.preview.contentDocument } },
        signaturePreviewReady: false, notesSaving: false, notesConflict: false, printPending: false,
        confirmedNotesText: undefined, savedAdditionalNotesHash: '', getCsrfToken: () => '',
        RxPatientContext: { withPatient: url => url }, onPrint2: () => calls.push(['halfLetter']),
        ResizeObserver: class { observe() {} disconnect() {} },
        faxScriptNo: '24', hasPreview: true, hasFaxNumber: true, hasFaxSenderAccount: true,
        hasStoredSignature: true, isSignatureSaved: false, canFaxScript: true, isReprint: false,
        signatureAssociationPending: false, signatureAssociationFailed: false, faxSubmissionPending: false,
        faxQueued: false, faxSubmissionUncertain: false, faxPreviewReloading: false,
        addressSelect() {}, applyPharmacyPreview() {},
        initialPharmacy: { id: '17' }, printPharmacy: id => calls.push(['pharmacy', id]),
        reducePreview: () => calls.push(['remove']), pendingNotesSave: Promise.resolve(),
        printIframe: () => calls.push(['print']), printPaste2Parent: (...args) => calls.push(['note', ...args]),
        sendFax: note => calls.push(['fax', note])
    };
    vm.runInNewContext(['refreshImage', 'updateSignatureAssociationControls', 'setComment', 'addNotes', 'printHalfLetter', 'notesAreConfirmed',
        'updateHalfLetterPrintControls', 'matchesFaxPreview', 'setFaxControlsDisabled', 'shouldDisableFaxControls']
        .map(name => fromView(name).replace(/<%=SafeEncode.forJavaScript\(request.getContextPath\(\)\)%>/g, '/clinic')).join('\n') + '\n' + actions, state);
    return { controls, calls, state, preview, form };
}

test('the same print and fax controls respect the encounter note choice', async () => {
    const { controls, calls } = workspace();
    await controls.printButton.click();
    controls.faxButton.click();
    controls.addToNote.checked = true;
    await controls.printButton.click();
    controls.faxButton.click();
    assert.deepEqual(calls, [['print'], ['fax', false], ['note', true, false, true], ['fax', true]]);
});

test('selecting a small sheet enables compact pagination even on a Letter printer', () => {
    const { controls, preview } = workspace();
    for (const [choice, dimensions] of [['A6', '105mm 148mm'], ['HALFLETTER', '5.5in 8.5in']]) {
        controls.printPageSize.value = 'PageSize.' + choice;
        controls.printPageSize.change();
        assert.equal(preview.paperSize.textContent, '@page { size: ' + dimensions + '; }');
        assert.equal(preview.compactPrint.media, 'print');
    }
    controls.printPageSize.value = 'PageSize.Letter';
    controls.printPageSize.change();
    assert.equal(preview.compactPrint.media, 'print and (max-height: 230mm)');
});

test('a stale patient or prescription disables both output paths', async () => {
    for (const [patient, script] of [['12', '24'], ['11', '25']]) {
        const { controls, calls } = workspace(patient, script);
        assert.equal(controls.preview.hidden, true);
        assert.equal(controls.printButton.disabled, true);
        assert.equal(controls.faxButton.disabled, true);
        assert.equal(controls.faxPreviewChanged.hidden, false);
        await controls.printButton.click();
        controls.faxButton.click();
        assert.deepEqual(calls, []);
    }
});

test('a rejected notes save or pending signature cannot print or append a chart entry', async () => {
    const { controls, calls, state } = workspace();
    controls.addToNote.checked = true;
    state.pendingNotesSave = Promise.reject(new Error('unconfirmed'));
    await controls.printButton.click();
    assert.equal(controls.additionalNotesSaveError.hidden, false);
    state.pendingNotesSave = Promise.resolve();
    state.signatureAssociationPending = true;
    await controls.printButton.click();
    assert.deepEqual(calls, []);
});

test('removing and restoring the pharmacy cannot override the fax gate', () => {
    const { controls, calls, state } = workspace();
    controls.removePharmacy.checked = true;
    controls.removePharmacy.change();
    assert.equal(controls.faxButton.disabled, true);
    controls.removePharmacy.checked = false;
    controls.removePharmacy.change();
    assert.equal(controls.faxButton.disabled, false);
    for (const key of ['hasStoredSignature', 'hasFaxSenderAccount', 'hasFaxNumber', 'canFaxScript', 'isReprint',
        'signatureAssociationFailed', 'signatureAssociationPending', 'faxSubmissionPending', 'faxQueued', 'faxSubmissionUncertain']) {
        state[key] = !state[key];
        controls.faxButton.click();
        state[key] = !state[key];
    }
    assert.deepEqual(calls, [['remove'], ['pharmacy', '17']]);
});

test('a copy keeps its signed record and patient-specific routes', () => {
    assert.match(view, /canWriteScript && reprintEntry == null && \(!faxTargetSigned \|\| stampApplied\)/);
    assert.match(view, /\/carlosrx\/createcustomedpdf\?/);
    assert.match(view, /\/carlosrx\/ViewPreview2\?scriptId=.*demographicNo=<%= viewScriptDemographicNo %>/);
    assert.match(view, /\/carlosrx\/saveDigitalSignature[\s\S]*?&demographicNo=<%= viewScriptDemographicNo %>/);
    assert.doesNotMatch(view, /\/rx\/|setTimeout\(function \(\) \{ window\.top\.close/);
    const profile = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(profile, /findByDemographicIdOrderByDate\(bean.getDemographicNo\(\), showAll \? null : Boolean.FALSE\)/);
    assert.match(profile, /resolveAuthorised\(request, "_allergy", "r"\)/);
});

test('a signature saved before the preview arrives must load on the matching paper before print or paste', async () => {
    const { controls, calls, state, preview, form } = workspace('11', '24', true);
    state.isSignatureSaved = true;
    state.refreshImage('789');
    state.updateSignatureAssociationControls();
    preview.preview2Form = form;
    preview.signature = { dataset: {}, src: '/images/1x1.gif', complete: false, naturalWidth: 0 };
    preview.halfLetterPrint = { style: {} };
    controls.preview.load();
    assert.match(preview.signature.src, /digitalSignatureId=789(&|$)/);
    assert.equal(controls.printButton.disabled, true);
    assert.equal(preview.halfLetterPrint.disabled, true);
    controls.addToNote.checked = true;
    await controls.printButton.click();
    assert.deepEqual(calls, []);
    preview.signature.onerror();
    assert.equal(controls.rxPreviewLoading.hidden, false);
    assert.equal(controls.printButton.disabled, true);
    preview.signature.complete = true;
    preview.signature.naturalWidth = 300;
    preview.signature.onload();
    assert.equal(controls.printButton.disabled, false);
    assert.equal(preview.halfLetterPrint.disabled, false);
    await controls.printButton.click();
    assert.deepEqual(calls, [['note', true, false, true]]);
});

test('a late signature cannot be applied to another prescription or unlock its controls', () => {
    const { controls, state, preview } = workspace('11', '25');
    state.refreshImage('789');
    assert.equal(preview.signature.src, undefined);
    assert.equal(controls.printButton.disabled, true);
    assert.equal(controls.faxButton.disabled, true);
});

test('unsigned paper prescriptions remain printable without a signature image', async () => {
    const { controls, state, preview, calls } = workspace();
    state.hasStoredSignature = false;
    preview.signature = { dataset: {}, complete: true, naturalWidth: 1 };
    controls.preview.load();
    await controls.printButton.click();
    assert.deepEqual(calls, [['print']]);
});

test('print waits for a second notes edit made while the first save is pending', async () => {
    const { controls, state, calls } = workspace();
    let first;
    state.pendingNotesSave = new Promise(resolve => { first = resolve; });
    const printing = controls.printButton.click();
    let second;
    state.pendingNotesSave = new Promise((resolve, reject) => { second = reject; });
    first();
    await Promise.resolve();
    assert.deepEqual(calls, []);
    second(new Error('second edit refused'));
    await printing;
    assert.equal(controls.additionalNotesSaveError.hidden, false);
    assert.deepEqual(calls, []);
});

function savingNotes() {
    const page = workspace();
    const { controls, state, preview } = page;
    controls.additionalNotes = { defaultValue: '', value: 'First edit', readOnly: false };
    preview.additNotes = { style: {} };
    preview.halfLetterPrint = { style: {} };
    let confirm;
    const response = new Promise(resolve => { confirm = resolve; });
    state.fetch = () => response;
    state.addNotes();
    page.confirmSave = () => confirm({
        ok: true, status: 200,
        headers: { get: key => key === 'X-Carlos-Rx-Comment' ? 'written' : 'a'.repeat(64) }
    });
    return page;
}

test('a preview edit without a change event cannot print or enter the chart on an earlier save', async () => {
    const { controls, state, calls, preview, confirmSave } = savingNotes();
    controls.addToNote.checked = true;
    const printing = controls.printButton.click();
    // Simulate an input event without a blur. No second save has been queued.
    controls.additionalNotes.value = 'Unconfirmed edit';
    state.setComment();
    assert.equal(preview.additNotes.textContent, 'Unconfirmed edit');
    confirmSave();
    await printing;
    state.printHalfLetter('print', '24');
    assert.deepEqual(calls, []);
    assert.equal(controls.additionalNotesSaveError.hidden, false);
    assert.equal(controls.additionalNotes.readOnly, false);
    state.addNotes();
    await controls.printButton.click();
    assert.deepEqual(calls, [['note', true, false, true]]);
});

test('repeated Print clicks share one action through the notes save and encounter append', async () => {
    const { controls, state, calls, preview, confirmSave } = savingNotes();
    controls.addToNote.checked = true;
    let finishAppend;
    const append = new Promise(resolve => { finishAppend = resolve; });
    state.printPaste2Parent = () => { calls.push('append'); return append; };
    const printing = controls.printButton.click();
    const repeated = controls.printButton.click();
    confirmSave();
    await new Promise(resolve => setImmediate(resolve));
    assert.deepEqual(calls, ['append']);
    state.updateSignatureAssociationControls();
    assert.equal(controls.printButton.disabled, true);
    assert.equal(preview.halfLetterPrint.disabled, true);
    assert.equal(controls.additionalNotes.readOnly, true);
    state.printHalfLetter('print', '24');
    controls.faxButton.click();
    const duringAppend = controls.printButton.click();
    finishAppend(true);
    await Promise.all([printing, repeated, duringAppend]);
    assert.deepEqual(calls, ['append']);
    assert.equal(controls.printButton.disabled, false);
    assert.equal(preview.halfLetterPrint.disabled, false);
    assert.equal(controls.additionalNotes.readOnly, false);
    controls.addToNote.checked = false;
    await controls.printButton.click();
    assert.deepEqual(calls, ['append', ['print']]);
});
