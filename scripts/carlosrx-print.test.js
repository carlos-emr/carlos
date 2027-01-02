/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../src/main/webapp');
const read = file => file.endsWith('/SearchDrug.jsp')
    ? require('./lib/read-rx-card-page')(path.join(web, file))
    : fs.readFileSync(path.join(web, file), 'utf8');
const view = read('WEB-INF/jsp/carlosrx/ViewScript2.jsp');
const viewJs = read('js/carlosrx/viewScript.js');
const rxViewJs = read('js/rx/viewScript.js');
const searchJs = read('js/carlosrx/searchDrug.js');
const viewAssembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxViewScriptViewModelAssembler.java'), 'utf8');
const previewAssembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxPreviewViewModelAssembler.java'), 'utf8');
const printAssembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/DrugProfilePrintViewModelAssembler.java'), 'utf8');
const medListAssembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/MedicationListViewModelAssembler.java'), 'utf8');
const actions = read('carlosrx/print/actions.js');

function fromView(name) {
    const start = viewJs.indexOf('function ' + name + '(');
    assert.notEqual(start, -1, name);
    const indent = viewJs.slice(viewJs.lastIndexOf('\n', start) + 1, start);
    const end = viewJs.indexOf('\n' + indent + '}\n', start);
    assert.notEqual(end, -1, name);
    return viewJs.slice(start, end + indent.length + 2);
}

// Use the actual page handlers and gates with inert DOM controls. No signature or fax leaves the test.
function workspace(patient = '11', script = '24', delayed = false, withPad = false) {
    const calls = [];
    const controls = {};
    const control = () => ({ dataset: {}, addEventListener(event, listener) { this[event] = listener; } });
    for (const id of ['preview', 'addToNote', 'printButton', 'faxButton', 'removePharmacy', 'printPageSize',
        'signedNotice', 'signatureAssociationError', 'standaloneTitle', 'faxPreviewChanged', 'rxPreviewLoading', 'additionalNotesSaveError']) {
        controls[id] = control();
    }
    if (withPad) {
        controls.signatureFrame = { parentElement: {}, style: {} };
        controls.signatureChoices = control();
    }
    const form = {
        dataset: {printReview: 'reviewed-lines'},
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
        ctx: '/clinic', viewScriptDemographicNo: '11', viewScriptChartContext: '',
        satelliteAddresses: [], msgs: {},
        config: {
            scriptId: script,
            comment: '',
            pdfActionBase: '/clinic/carlosrx/createcustomedpdf',
            signatureRequestId: 'fixture-req',
            prefPharmacy: 'Main Street',
            pharmacyFax: '5550101',
            pharmacyPhoneSegment: '',
            loggedInProviderName: 'Dr Example',
            providerNo: '1',
            providerName: 'Dr Example',
            pasteAsterisk: false,
        },
        document: { getElementById: id => controls[id], querySelectorAll: () => [] },
        AbortSignal, confirm: () => false, fetch: async () => ({status: 204}),
        frames: { preview: { document: controls.preview.contentDocument } },
        signaturePreviewReady: false, notesSaving: false, notesConflict: false, printPending: false,
        confirmedNotesText: undefined, savedAdditionalNotesHash: '', getCsrfToken: () => '',
        RxPatientContext: { withPatient: url => url }, onPrint2: () => calls.push(['halfLetter']),
        ResizeObserver: class { observe() {} disconnect() {} },
        faxScriptNo: '24', hasPreview: true, hasFaxNumber: true, hasFaxSenderAccount: true,
        hasStoredSignature: true, isSignatureSaved: false, isSignatureDirty: false, canFaxScript: true, isReprint: false,
        signatureAssociationPending: false, signatureAssociationFailed: false, faxSubmissionPending: false,
        faxQueued: false, faxSubmissionUncertain: false, faxPreviewReloading: false, faxPasteCanRetry: false,
        addressSelect() {}, applyPharmacyPreview() {},
        initialPharmacy: { id: '17' }, printPharmacy: id => calls.push(['pharmacy', id]),
        reducePreview: () => calls.push(['remove']), pendingNotesSave: Promise.resolve(),
        printIframe: () => calls.push(['print']), printPaste2Parent: (...args) => calls.push(['note', ...args]),
        sendFax: note => calls.push(['fax', note])
    };
    state.window = state;
    vm.runInNewContext(['refreshImage', 'updateSignatureAssociationControls', 'setComment', 'addNotes', 'printHalfLetter', 'notesAreConfirmed',
        'updateHalfLetterPrintControls', 'matchesFaxPreview', 'setFaxControlsDisabled', 'shouldDisableFaxControls', 'signatureUnconfirmed']
        .map(name => fromView(name)).join('\n') + '\n' + actions, state);
    return { controls, calls, state, preview, form };
}

test('a fax freezes the signature until submission is definitively refused', () => {
    const {controls, state} = workspace('11', '24', false, true);
    const pad = [controls.signatureFrame.parentElement, controls.signatureChoices];
    for (const flag of ['faxSubmissionPending', 'faxPreviewReloading', 'faxSubmissionUncertain', 'faxQueued']) {
        state[flag] = true;
        state.setFaxControlsDisabled(state.shouldDisableFaxControls());
        assert.ok(pad.every(element => element.inert), flag);
        state[flag] = false;
    }
    state.setFaxControlsDisabled(state.shouldDisableFaxControls());
    assert.ok(pad.every(element => !element.inert));
});

test('missing and blank page sizes default to Letter while explicit choices stay selected', () => {
    assert.match(viewAssembler, /String effective = carlosRx && !values\.contains\(stored\) \? "PageSize\.Letter" : stored;/);
    assert.match(viewAssembler, /List\.of\("PageSize\.A4", "PageSize\.A6", "PageSize\.Letter", "PageSize\.HALFLETTER"\)/);
});

test('the same print and fax controls respect the encounter note choice', async () => {
    const { controls, calls } = workspace();
    await controls.printButton.click();
    controls.faxButton.click();
    controls.addToNote.checked = true;
    await controls.printButton.click();
    controls.addToNote.checked = true;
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
    assert.match(viewAssembler, /previewAvailable && rxSignatureEnabled && canWriteScript && !isReprint\s*&& \(!faxTargetSigned \|\| stampApplied\)/);
    assert.match(viewAssembler, /"\/carlosrx\/createcustomedpdf"/);
    assert.match(viewAssembler, /"\/ViewPreview2\?scriptId="[\s\S]*?"&demographicNo=" \+ demographicNo/);
    assert.match(viewJs, /'\/carlosrx\/saveDigitalSignature'[\s\S]*?'&demographicNo=' \+ viewScriptDemographicNo/);
    assert.doesNotMatch(view, /\/rx\/|setTimeout\(function \(\) \{ window\.top\.close/);
    assert.doesNotMatch(viewJs, /\/rx\/|setTimeout\(function \(\) \{ window\.top\.close/);
    assert.match(printAssembler, /findByDemographicIdOrderByDate\(chart, showAll \? null : Boolean\.FALSE\)/);
    assert.match(printAssembler, /mayAccessPatient\(\s*securityInfoManager, user, bean\.getDemographicNo\(\), "_allergy", SecurityInfoManager\.READ\)/);
});

test('a selected profile includes archived doses by default and preserves the selection across filters', () => {
    const profile = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(printAssembler, /String show = request\.getParameter\("show"\);/);
    assert.match(printAssembler, /\("all"\.equals\(show\) \|\| \(show == null && !idFilter\.isEmpty\(\)\)\)/);
    assert.match(printAssembler, /if \(!idFilter\.isEmpty\(\) && !idFilter\.contains\(drug\.getId\(\)\)\) \{\s*continue;\s*\}/);
    for (const filter of ['current', 'all']) {
        assert.match(profile, new RegExp('<c:url var="' + filter + 'ProfileUrl" value="/carlosrx/ViewPrintDrugProfile2">[\\s\\S]*?<c:param name="show" value="' + filter + '"/>[\\s\\S]*?<c:param name="demographicNo" value="\\$\\{page\\.demographicNo\\}"/>[\\s\\S]*?<c:param name="ids" value="\\$\\{page\\.rawIds\\}"/>'));
    }
});

test('printed drug profiles retain unknown and partial start dates from the chart', () => {
    const profile = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(printAssembler, /boolean unknownStart = UniqueMedicationList\.recordedStart\(drug, partial\) == null;/);
    assert.match(profile, /<c:when test="\$\{drug\.startDateUnknown\}"><fmt:message key="WriteScript\.msgUnknown"\/><\/c:when>/);
    assert.match(printAssembler, /partialDateDao\.getDatePartial\(drug\.getRxDate\(\), precision\)/);
    assert.doesNotMatch(profile, /fmt:formatDate[^>]*rxDate/);
    assert.match(profile, /<c:if test="\$\{not empty drug\.statusDateText\}">\s*<carlos:encode value="\$\{drug\.statusDateText\}"\/>/);
});

test('printed status and both countdowns use the same recorded dates as Timeline', () => {
    // The Java tests exercise the archive, authored end and partial start rules directly.
    assert.match(printAssembler, /Date statusDate = UniqueMedicationList\.profileStatusDate\(drug, partial\);/);
    assert.match(medListAssembler, /boolean showExpiry = UniqueMedicationList\.recordedEnd\(prescriptDrug, partial\) != null/);
    assert.match(medListAssembler, /showExpiry \? prescriptDrug\.daysToExpire\(\) : 0L/);
    for (const module of ['carlosrx', 'rx']) {
        const profile = read(`WEB-INF/jsp/${module}/ListDrugs.jsp`);
        assert.match(profile, /row\.showExpiry/);
        assert.match(profile, /row\.daysToExpire/);
        const details = read(`WEB-INF/jsp/${module}/DisplayRxRecord.jsp`);
        assert.ok(details.includes('include file="/WEB-INF/jsp/common/rxRecordDetails.jspf"'));
        assert.match(read('WEB-INF/jsp/common/rxRecordDetails.jspf'), /<carlos:encode value="\$\{rxRecordDetails\.rxEndDate\}" context="html"\/>/);
        assert.match(fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxRecordDetailsViewModelAssembler.java'), 'utf8'), /UniqueMedicationList\.recordedEnd\(drug, partial\)/);
    }
});

test('a drawing blocks print and fax through upload until the user saves or clears it', async () => {
    const { controls, state, preview, calls } = workspace();
    controls.signatureFrame = { parentElement: {} };
    controls.paperSignature = {};
    preview.halfLetterPrint = { style: {} };
    state.rxFaxEnabled = true;
    state.cancelPendingFax = () => {};
    state.unloadMess = () => {};
    state.associateSavedSignature = () => { state.signatureAssociationPending = true; };
    vm.runInContext(fromView('signatureHandler'), state);
    const signal = (isSave, isDirty) => state.signatureHandler({ target: {}, isSave, isDirty });
    // TabletSignature fires dirty on the first stroke and save only after the upload succeeds.
    for (const stamped of [false, true]) {
        state.hasStoredSignature = stamped;
        signal(false, true);
        assert.equal(controls.printButton.disabled, true);
        assert.equal(controls.paperSignature.disabled, true);
        assert.equal(preview.halfLetterPrint.disabled, true);
        assert.equal(controls.faxButton.disabled, true);
        await controls.printButton.click();
        controls.faxButton.click();
        state.printHalfLetter('print', '24');
        assert.deepEqual(calls, []);
        signal(false, true); // Upload failed. The unfinished drawing remains on the pad.
        assert.equal(controls.printButton.disabled, true);
        signal(false, false); // Clear, returning to unsigned paper or the existing stamp.
        assert.equal(controls.printButton.disabled, false);
        assert.equal(controls.paperSignature.disabled, false);
        assert.equal(controls.faxButton.disabled, !stamped);
    }
    signal(false, true);
    signal(true, false);
    await controls.printButton.click();
    assert.equal(controls.printButton.disabled, true);
    assert.deepEqual(calls, []);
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
    assert.equal(controls.faxButton.disabled, true);
    controls.addToNote.checked = true;
    await controls.printButton.click();
    controls.faxButton.click();
    assert.deepEqual(calls, []);
    preview.signature.onerror();
    assert.equal(controls.rxPreviewLoading.hidden, false);
    assert.equal(controls.printButton.disabled, true);
    assert.equal(controls.faxButton.disabled, true);
    controls.faxButton.click();
    assert.deepEqual(calls, []);
    preview.signature.complete = true;
    preview.signature.naturalWidth = 300;
    preview.signature.onload();
    assert.equal(controls.printButton.disabled, false);
    assert.equal(preview.halfLetterPrint.disabled, false);
    assert.equal(controls.faxButton.disabled, false);
    await controls.printButton.click();
    assert.deepEqual(calls, [['note', true, false, true]]);
});

test('fax waits for the stored signature on each preview load, including a retry', () => {
    assert.match(view, /id="faxButton"[^>]*\bdisabled\b/);
    const { controls, calls, preview, form } = workspace();
    assert.equal(controls.faxButton.disabled, false);
    delete preview.preview2Form;
    controls.preview.load();
    assert.equal(controls.faxButton.disabled, true);
    controls.faxButton.click();
    preview.preview2Form = form;
    preview.signature = { dataset: { signatureId: '8' }, complete: true, naturalWidth: 0 };
    controls.preview.load();
    preview.signature.onerror();
    controls.faxButton.click();
    assert.equal(controls.faxButton.disabled, true);
    assert.deepEqual(calls, []);
    preview.signature.naturalWidth = 300;
    preview.signature.onload();
    assert.equal(controls.faxButton.disabled, false);
    controls.faxButton.click();
    assert.deepEqual(calls, [['fax', false]]);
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
    state.fetch = (url, options) => options && options.headers && options.headers['X-Carlos-Rx-Print-Review']
        ? Promise.resolve({status: 204}) : response;
    state.addNotes();
    page.confirmSave = () => confirm({
        ok: true, status: 200,
        headers: { get: key => key === 'X-Carlos-Rx-Comment' ? 'written' : 'a'.repeat(64) }
    });
    return page;
}

function faxWaitingForNotes(append = false) {
    const page = savingNotes();
    const { controls, state, form, calls } = page;
    controls.preview.contentWindow = state.frames.preview;
    controls.preview.removeEventListener = () => {};
    controls.faxRefusal = { hidden: true };
    controls.faxCancelledBeforeSend = {hidden: true};
    form.elements.previewCommentHash = { value: '' };
    form.elements.previewSignatureId = { value: '' };
    form.querySelector = () => ({});
    form.submit = () => calls.push(form.elements.previewCommentHash.value);
    state.setTimeout = state.clearTimeout = () => {};
    state.savedAdditionalNotesHash = 'b'.repeat(64);
    state.faxSubmissionPending = true;
    vm.runInContext(fromView('onPrint2'), state);
    vm.runInContext(['cancelPendingFax', 'resetFailedFaxSubmission', 'unlockFaxNotes'].map(fromView).join('\n'), state);
    state.faxNotesState = null;
    state.onPrint2('oscarRxFax', '24', 'test-id', append, 'note');
    assert.deepEqual(calls, []);
    return page;
}

test('fax stops if the signature fails or the preview changes during the notes save', async () => {
    for (const change of ['failed', 'reloaded']) {
        const { controls, state, form, preview, calls, confirmSave } = faxWaitingForNotes();
        if (change === 'failed') {
            preview.signature.naturalWidth = 0;
            preview.signature.onerror();
        } else {
            preview.preview2Form = { ...form };
            controls.preview.load();
        }
        confirmSave();
        await new Promise(resolve => setImmediate(resolve));
        assert.deepEqual(calls, []);
        assert.equal(state.faxSubmissionPending, false);
        assert.equal(state.pendingFaxCancellation, null);
        assert.equal(controls.faxButton.disabled, true);
    }
});

test('fax submits the last acknowledged notes digest and requires reopening after a stale preview refusal', async () => {
    assert.match(read('WEB-INF/jsp/carlosrx/Preview2.jsp'), /name="previewCommentHash"/);
    const { controls, state, preview, calls, confirmSave } = faxWaitingForNotes();
    confirmSave();
    await new Promise(resolve => setImmediate(resolve));
    assert.deepEqual(calls, ['a'.repeat(64)]);
    assert.equal(preview.preview2Form.elements.previewSignatureId.value, '8');
    preview['fax-failure'] = { textContent: 'Reopen the prescription', dataset: { stalePreview: 'true' } };
    controls.preview.load();
    assert.equal(controls.faxRefusal.hidden, false);
    assert.equal(controls.faxButton.disabled, true);
    assert.equal(state.hasPreview, false);
    assert.equal(state.faxSubmissionPending, false);
    assert.equal(state.faxQueued, false);
});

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

test('the pad and paper settings cannot change during a print with an encounter append', async () => {
    for (const faxEnabled of [false, true]) {
        const { controls, calls, state, preview } = workspace('11', '24', false, true);
        if (!faxEnabled) delete state.canFaxScript;
        controls.addToNote.checked = true;
        controls.addressSel = {};
        controls.additionalNotes = { value: '', defaultValue: '', readOnly: false };
        controls.onPaper = {};
        controls.asFax = {};
        preview.halfLetterPrint = { style: {} };
        let finishAppend;
        state.printPaste2Parent = async () => {
            calls.push('append');
            await new Promise(resolve => { finishAppend = resolve; });
            if (!state.signatureUnconfirmed()) calls.push('print');
        };
        const printing = controls.printButton.click();
        await new Promise(resolve => setImmediate(resolve));
        assert.deepEqual(calls, ['append']);
        const pad = [controls.signatureFrame.parentElement, controls.signatureChoices];
        const settings = [controls.removePharmacy, controls.addressSel, controls.printPageSize,
            controls.addToNote, controls.onPaper, controls.asFax];
        assert.ok(pad.every(element => element.inert));
        assert.ok(settings.every(element => element.disabled));
        assert.equal(controls.additionalNotes.readOnly, true);
        assert.equal(preview.halfLetterPrint.disabled, true);
        state.printHalfLetter('print', '24');
        finishAppend();
        await printing;
        assert.deepEqual(calls, ['append', 'print']);
        assert.ok(pad.every(element => !element.inert));
        assert.ok(settings.every(element => !element.disabled));
        assert.equal(controls.additionalNotes.readOnly, false);
    }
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
    assert.equal(controls.addToNote.checked, false);
    await controls.printButton.click();
    assert.deepEqual(calls, ['append', ['print']]);
});

test('the preview can cancel a deferred fax but stays open through submission and encounter writes', async () => {
    for (const deferred of [true, false]) {
        const {state, controls, preview, confirmSave, calls} = faxWaitingForNotes(true);
        let hide;
        state.parent = {document: {getElementById: () => ({
            addEventListener(name, handler) { if (name === 'hide.bs.modal') hide = handler; }
        })}};
        state.window.addEventListener = () => {};
        state.faxPastePending = false;
        vm.runInContext(fromView('canLeavePreview') + '\n' + fromView('bindFaxModalCancellation'), state);
        state.bindFaxModalCancellation();
        function blocked() {
            let prevented = false;
            hide({preventDefault() { prevented = true; }});
            return prevented;
        }
        if (deferred) {
            assert.equal(blocked(), true, 'the note is still being saved');
            assert.equal(controls.faxCancelledBeforeSend.hidden, false);
        }
        confirmSave();
        await new Promise(resolve => setImmediate(resolve));
        if (deferred) {
            assert.equal(blocked(), false);
            assert.deepEqual(calls, []);
            continue;
        }
        assert.equal(blocked(), true);
        controls.faxQueuedNotice = {};
        controls.preview.getAttribute = () => '/preview';
        preview['fax-success'] = {dataset: {queuedAt: '2026-12-27T09:30:00Z'}};
        let finish;
        state.printPaste2Parent = (...args) => new Promise(resolve => {
            assert.equal(args[5], '2026-12-27T09:30:00Z');
            finish = resolve;
        });
        controls.preview.load();
        assert.equal(state.faxQueued, true);
        assert.equal(blocked(), true);
        finish(true);
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(blocked(), false);
        state.printPending = true;
        assert.equal(blocked(), true);
    }
});

test('imported profiles distinguish suspended treatment and partial dates from unknown starts', () => {
    assert.match(printAssembler, /boolean partial = UniqueMedicationList\.partialDate\(precision\);/);
    assert.match(printAssembler, /boolean unknownStart = UniqueMedicationList\.recordedStart\(drug, partial\) == null;/);
    assert.match(printAssembler, /if \("SUSPENDED"\.equals\(importedStatus\)\)/);
    assert.match(read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp'), /<c:when test="\$\{drug\.statusKind eq 'SUSPENDED'\}"><fmt:message key="WriteScript\.msgRxStatus\.Suspended"\/><\/c:when>/);
});

test('reopening Reprint fetches fresh history and ignores an older response', async () => {
    const pending = [];
    const list = {hidden: true, replaceChildren(...rows) { this.rows = rows; }, setAttribute() {}, removeAttribute() {}};
    const state = {
        document: {getElementById: () => list}, ctx: '/clinic',
        RxPatientContext: {withPatient: url => url + '&demographicNo=11'},
        fetch(url, options) {
            assert.equal(url, '/clinic/carlosrx/ViewListDrugs?history=true&demographicNo=11');
            assert.equal(options.cache, 'no-store');
            return new Promise(resolve => pending.push(rows => resolve({ok: true, text: () => rows})));
        },
        DOMParser: class { parseFromString(rows) { return {getElementById: () => ({childNodes: rows})}; } }
    };
    state.window = state;
    vm.runInNewContext(searchJs.slice(searchJs.indexOf('var historyRequest'), searchJs.indexOf('function reprint2(')), state);
    const button = {setAttribute() {}};
    const earlier = state.toggleReprints(button);
    await state.toggleReprints(button);
    const later = state.toggleReprints(button);
    pending[1](['saved']);
    await later;
    pending[0]([]);
    await earlier;
    assert.deepEqual(list.rows, ['saved']);
    state.document.querySelector = () => button;
    let profileRefreshes = 0;
    state.rxProfileLoader = {refresh() { profileRefreshes++; }};
    vm.runInNewContext(searchJs.slice(searchJs.indexOf('function refreshDrugProfile('), searchJs.indexOf('var rxInteractionCheck =')), state);
    state.refreshDrugProfile();
    assert.equal(profileRefreshes, 1);
    assert.equal(list.hidden, false);
    assert.deepEqual(list.rows, []);
    pending[2](['reprinted']);
    await new Promise(resolve => setImmediate(resolve));
    assert.deepEqual(list.rows, ['reprinted']);
});

test('the repeating print heading follows the visit site and manual address changes', () => {
    assert.match(read('WEB-INF/jsp/carlosrx/Preview2.jsp'), /<thead>[\s\S]*?id="printClinicName"[\s\S]*?<\/thead>/);
    const heading = {textContent: 'Main'};
    const site = {value: '0', selectedOptions: [{textContent: 'North & West'}]};
    const state = {
        hasPreview: true, setDefaultAddr() {}, setComment() {},
        satelliteAddresses: ['addr'], config: {comment: ''},
        document: {getElementById: () => site},
        frames: {preview: {document: {getElementById: id => id === 'printClinicName' ? heading : {}}}}
    };
    state.window = state;
    vm.runInNewContext(fromView('addressSelect'), state);
    state.addressSelect(false);
    assert.equal(heading.textContent, 'North & West');
    site.selectedOptions[0].textContent = 'South';
    state.addressSelect(true);
    assert.equal(heading.textContent, 'South');
});

test('a second queued notes edit holds preview dismissal through its own confirmation', async () => {
    const {state, controls, confirmSave} = savingNotes();
    vm.runInContext(fromView('canLeavePreview'), state);
    state.cancelPendingFax = () => {};
    state.faxPastePending = false;
    controls.notesSavingNotice = {hidden: true};
    await new Promise(resolve => setImmediate(resolve));
    let finish;
    state.fetch = () => new Promise(resolve => { finish = resolve; });
    controls.additionalNotes.value = 'Second edit';
    state.document.activeElement = controls.additionalNotes;
    controls.additionalNotes.blur = () => {
        state.document.activeElement = null;
        state.addNotes();
    };
    assert.equal(state.canLeavePreview(), false);
    confirmSave();
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(state.canLeavePreview(), false);
    assert.equal(controls.notesSavingNotice.hidden, false);
    finish({ok: true, headers: {get: name => name === 'X-Carlos-Rx-Comment' ? 'written' : 'b'.repeat(64)}});
    await state.pendingNotesSave;
    assert.equal(state.confirmedNotesText, 'Second edit');
    assert.equal(state.canLeavePreview(), true);
    assert.equal(controls.notesSavingNotice.hidden, true);
});

test('starting over from the saved preview reopens the patient without clearing newer drafts', () => {
    const state = {
        parent: {reopenRxPage() { state.reopened = true; }},
        canLeavePreview: () => false
    };
    state.window = state;
    vm.runInNewContext(fromView('startNewPrescription'), state);
    state.startNewPrescription();
    assert.equal(state.reopened, undefined);
    state.canLeavePreview = () => true;
    state.startNewPrescription();
    assert.equal(state.reopened, true);
    assert.doesNotMatch(view, /\/carlosrx\/clearStash|\/carlosrx\/clearPending/);
});

test('preview requests read the workspace token independently of the embedded print form', () => {
    assert.match(view, /<body>\s*<%@ include file="\/WEB-INF\/jspf\/csrf-token.jspf" %>/);
    assert.doesNotMatch(view, /<csrf:tokenname/);
    const field = {value: 'first'};
    const state = {document: {querySelector: selector => selector === 'input[name="CSRF-TOKEN"]' && field}};
    vm.runInNewContext(fromView('getCsrfToken'), state);
    assert.equal(state.getCsrfToken(), 'first');
    field.value = 'second';
    assert.equal(state.getCsrfToken(), 'second');
});

test('saved preview and reprint use the latest prescription date regardless of profile order', () => {
    const header = previewAssembler.slice(previewAssembler.indexOf('Date rxDate ='), previewAssembler.indexOf('RxPatientData.Patient patient'));
    assert.match(header, /Date rxDate = carlosRx \? null : RxUtil\.Today\(\);/);
    assert.match(header, /if \(!carlosRx\) \{\s*rxDate = bean\.getStashItem\(0\)\.getRxDate\(\);/);
    assert.match(header, /candidate != null && \(rxDate == null \|\| candidate\.after\(rxDate\)\)/);
    assert.match(header, /rxDate = candidate;/);
});

test('Reprint sends one audited request and keeps an active preview until the modal closes', () => {
    const requests = [], previews = [], events = {};
    const elements = {
        reprint: {}, carlosModalLabel: {textContent: 'Preview'}, carlosModalCloseBtn: {},
        carlosModalBody: {appendChild() {}},
        carlosModal: {addEventListener(name, callback) { events[name] = callback; }}
    };
    const refreshes = [];
    const state = {
        toggleReprints(button, refresh) { refreshes.push(refresh); },
        ctx: '', ds: {}, RxPatientContext: {withPatient: url => url}, jQuery: () => ({val: () => null}),
        oscarLog(error) { throw error; }, reportRefusedRequest() {},
        bootstrap: {Modal: class { static getInstance() {} show() {} }},
        changeDraft: (send, options) => send(options),
        CarlosAjax: {request(url, options) { requests.push(options); }},
        document: {
            getElementById: id => elements[id],
            querySelector: () => ({value: 'token', style: {}}),
            createElement: () => ({appendChild() {}, remove() {}, submit() { previews.push(this.action); }})
        }
    };
    state.window = state;
    vm.runInNewContext(searchJs.slice(searchJs.indexOf('function reprint2('), searchJs.indexOf('function deletePrescribe(')) +
        searchJs.slice(searchJs.indexOf('function popForm2('), searchJs.indexOf('var drugProfile = document')), state);
    state.reprint2(5);
    state.reprint2(5);
    state.reprint2(6);
    assert.equal(requests.length, 1);
    requests[0].onSuccess();
    state.reprint2(6);
    state.popForm2(7, true);
    assert.equal(requests.length, 1);
    assert.deepEqual(previews, ['/carlosrx/viewScript?scriptId=5']);
    events['hidden.bs.modal']();
    assert.deepEqual(refreshes, [true]);
    state.reprint2(6);
    requests[1].onFailure({status: 409});
    state.reprint2(6);
    assert.equal(requests.length, 3);
});

test('printed long-term medications stay current with a separate end date after imported status checks', () => {
    assert.match(printAssembler, /boolean active = UniqueMedicationList\.isActive\(drug\);/);
    assert.match(printAssembler, /if \(importedStatus != null\) \{\s*return "UNKNOWN";\s*\}[\s\S]*?if \(!active\) \{\s*return statusDate != null \? "INACTIVE_END_DATE" : "INACTIVE";\s*\}\s*if \(drug\.isLongTerm\(\)\) \{\s*return statusDate != null \? "CURRENT_END_DATE" : "CURRENT";\s*\}/);
    const profile = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(profile, /CURRENT_END_DATE[\s\S]*?SearchDrug\.msgShowCurrent[\s\S]*?WriteScript\.endDate/);
});

test('moving a pharmacy in either direction promotes the lower row in a single request', () => {
    const source = read('js/rx/selectPharmacy.js');
    const promoteCode = source.slice(source.indexOf('function promotePharmacy('), source.indexOf('function renderPreferredList('));
    const moveHandlers = source.slice(source.indexOf("'rx.selectPharmacy.moveUp':"), source.indexOf("'rx.selectPharmacy.choose':")).trim().replace(/,\s*$/, '');
    for (const up of [false, true]) {
        const requests = [];
        const first = {length: 1, attr: key => key === 'pharmId' ? 'A' : '1', next: () => second};
        const second = {length: 1, attr: key => key === 'pharmId' ? 'B' : '2', prev: () => first};
        const $ = selector => ({closest: () => selector});
        $.post = (url, data, success) => {
            requests.push({...data});
            success({id: 'B'});
            return {always(done) { done(); }};
        };
        let reloads = 0;
        const state = {
            settings: {setPreferredPharmacyUrl: '/carlosrx/setPreferredPharmacy'},
            jQuery: $, preferredListReady: true, demo: '33', ShowSpin() {},
            alert(msg) { throw new Error(msg); },
            location: {reload() { reloads++; }}
        };
        state.window = state;
        vm.runInNewContext(promoteCode + '\nthis.actions = {' + moveHandlers + '};', state);
        const move = () => up ? state.actions['rx.selectPharmacy.moveUp'](second) : state.actions['rx.selectPharmacy.moveDown'](first);
        move();
        move();
        assert.deepEqual(requests, [{pharmId: 'B', demographicNo: '33', preferredOrder: '1'}]);
        assert.equal(reloads, 1);
    }
});

test('unconfirmed preview notes require explicit discard after a failed save', async () => {
    const {state, controls} = workspace();
    controls.additionalNotes = {defaultValue: '', value: 'Unsaved'};
    state.cancelPendingFax = () => {};
    state.faxPastePending = false;
    state.fetch = async () => ({ok: false, status: 409});
    vm.runInContext(fromView('canLeavePreview'), state);
    state.addNotes();
    await assert.rejects(state.pendingNotesSave);
    assert.equal(state.notesConflict, true);
    assert.equal(state.canLeavePreview(), false);
    assert.equal(controls.additionalNotes.value, 'Unsaved');
    state.window.confirm = () => true;
    assert.equal(state.canLeavePreview(), true);
    assert.match(view, /data-on-click="rx-view\.close-window"/);
    assert.match(viewJs, /'rx-view\.close-window': function \(\) \{\s*if \(canLeavePreview\(\)\) \{\s*window\.close\(\);/);
    assert.match(view, /data-on-click="rx-view\.reload-form"/);
    assert.match(viewJs, /'rx-view\.reload-form': function \(\) \{\s*if \(canLeavePreview\(\)\) \{\s*window\.location\.reload\(\);/);
});

test('printable medication profiles show note text without a drug history link', () => {
    const profile = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(printAssembler, /boolean linkable = Integer\.valueOf\(bean\.getDemographicNo\(\)\)\.equals\(drug\.getDemographicId\(\)\)\s*&& !Boolean\.TRUE\.equals\(drug\.isCustomNote\(\)\);/);
    assert.match(profile, /<c:when test="\$\{drug\.linkable\}">\s*<a href="[^"]*\/carlosrx\/ViewStaticScript2\?/);
    assert.match(profile, /<c:otherwise>\s*<a><carlos:encode value="\$\{drug\.outline\}"\/><\/a>/);
});

test('pharmacy details open below the sticky selector and stay within the viewport', () => {
    const script = read('carlosrx/js/rx.js');
    const panel = {style: {}, offsetWidth: 350, offsetHeight: 210};
    const viewport = {clientHeight: 650, clientWidth: 900};
    const selector = {getBoundingClientRect: () => ({left: 480, bottom: 38})};
    const state = {document: {documentElement: viewport, getElementById: id => id === 'Calcs' ? selector : panel}};
    assert.match(read('WEB-INF/jsp/carlosrx/SearchDrug.jsp'), /<carlos:stylesheet href="\/carlosrx\/workspace\.css"\/>/);
    assert.match(read('carlosrx/workspace.css'), /#Layer1\s*\{\s*position:\s*fixed/);
    vm.runInNewContext(script.slice(script.indexOf('function showpic('), script.indexOf('function hidepic(')), state);
    state.showpic('Layer1');
    assert.deepEqual(panel.style, {left: '480px', top: '42px', visibility: 'visible'});
    viewport.clientWidth = 410;
    viewport.clientHeight = 230;
    state.showpic('Layer1');
    assert.equal(panel.style.left, '52px');
    assert.equal(panel.style.top, '12px');
});

test('closing a reprint or reopening prescribing respects unsaved parent drafts', () => {
    let consent = false, closed = 0;
    const parent = {
        close() { closed++; }, location: {href: 'original'}, confirm: () => consent,
        selectedReRxIDs: new Set(), document: {querySelector: () => ({}), addEventListener() {}},
        RxPatientContext: {withPatient: url => url}, ctx: '', jsMsg: {}
    };
    parent.window = parent;
    vm.runInNewContext(searchJs.slice(searchJs.indexOf('function confirmLeavingDraft('), searchJs.indexOf("document.addEventListener('click', confirmDraftNavigation)"))
        + searchJs.slice(searchJs.indexOf('function reopenRxPage('), searchJs.indexOf('function isMedTermChecked(')), parent);
    const state = {parent, canLeavePreview: () => true};
    state.window = state;
    vm.runInNewContext(fromView('closePrescriptionWindow') + '\n' + fromView('startNewPrescription'), state);
    assert.match(view, /data-on-click="rx-view\.back-to-oscar"/);
    assert.match(viewJs, /'rx-view\.back-to-oscar': function \(\) \{\s*closePrescriptionWindow\(\);/);
    state.closePrescriptionWindow();
    state.startNewPrescription();
    assert.equal(closed, 0);
    assert.equal(parent.window.location.href, 'original');
    consent = true;
    state.closePrescriptionWindow();
    state.startNewPrescription();
    assert.equal(closed, 1);
    assert.equal(parent.window.location.href, '/carlosrx/prescribe');

    // The page may be the result of POST chooseDrug. Review must never replay that form.
    consent = false;
    parent.location = {reload() { assert.fail('must not resubmit chooseDrug'); }};
    parent.window.location.href = '/carlosrx/chooseDrug';
    parent.RxPatientContext.withPatient = url => url + '?demographicNo=17';
    parent.reopenRxPage(true);
    assert.equal(parent.window.location.href, '/carlosrx/prescribe?demographicNo=17');
});

test('retrying Print only repeats an encounter append after a definite refusal', async () => {
    for (const outcome of ['written', 'uncertain', 'not-written']) {
        const { controls, state, calls } = workspace();
        controls.addToNote.checked = true;
        state.printPaste2Parent = async () => {
            calls.push('append');
            state.faxPasteCanRetry = outcome === 'not-written';
            return outcome === 'written';
        };
        await controls.printButton.click();
        await controls.printButton.click();
        assert.deepEqual(calls, ['append', outcome === 'not-written' ? 'append' : ['print']], outcome);
    }
});

test('Half Letter PDF submits the displayed signature including an unsigned preview', () => {
    const { controls, state, form, preview, calls } = workspace();
    controls.preview.contentWindow = state.frames.preview;
    form.elements.previewSignatureId = { value: 'old' };
    form.submit = () => calls.push(form.elements.previewSignatureId.value);
    vm.runInContext(fromView('onPrint2'), state);
    state.printHalfLetter('print', '24');
    preview.signature.dataset.signatureId = '';
    state.printHalfLetter('rePrint', '24');
    assert.deepEqual(calls, ['8', '']);
});

test('removing pharmacy information also omits the name from encounter notes', () => {
    const { controls, state } = workspace();
    vm.runInContext(fromView('encounterPharmacyName'), state);
    assert.equal(state.encounterPharmacyName(), 'Main Street');
    controls.removePharmacy.checked = true;
    assert.equal(state.encounterPharmacyName(), '');
    assert.match(fromView('printPaste2Parent'), /var pharmacyName = encounterPharmacyName\(\)/);
    assert.match(fromView('writeToEncounter'), /var prefPharmacy = encounterPharmacyName\(\)/);
});

test('an unfinished signature needs explicit discard even when the notes are confirmed', () => {
    const {state} = workspace();
    vm.runInContext(fromView('canLeavePreview'), state);
    state.cancelPendingFax = () => {};
    state.faxPastePending = false;
    state.notesAreConfirmed = () => true;
    state.isSignatureDirty = true;
    state.window.confirm = () => false;
    assert.equal(state.canLeavePreview(), false);
    state.window.confirm = () => true;
    assert.equal(state.canLeavePreview(), true);
    state.isSignatureDirty = false;
    state.window.confirm = () => assert.fail('clean preview');
    assert.equal(state.canLeavePreview(), true);
});

test('pharmacy editor waits for the requested record and serializes submissions through reload', () => {
    const source = read('js/rx/managePharmacy.js');
    const code = source.slice(source.indexOf('let pharmacySaving'), source.indexOf('carlosPage.start('));
    for (const editingPharmacy of [true, false]) {
        const requests = [];
        const submit = {disabled: false};
        const form = {elements: {pharmacyId: {value: ''}, pharmacyFax: {value: '5551234'}}};
        const $ = () => ({val: () => 'Example', serialize: () => 'form'});
        $.post = (url, data, done) => ({fail(fail) { requests.push({url, done, fail}); }});
        const state = {
            settings: {
                editing: editingPharmacy,
                requestedId: '7',
                saveUrl: '/clinic/carlosrx/savePharmacy',
                addUrl: '/clinic/carlosrx/addPharmacy',
                incompleteMessage: 'msg_pharmacyIncomplete',
                refusedMessage: 'msg_pharmacyRefused',
                faxRequiredMessage: 'msg_faxRequired',
            },
            jQuery: $, alert() {}, prompt: () => 'yes',
            top: {location: {reload() {}}}, sanitizeAllElements() {},
            document: {getElementById: id => id === 'pharmacyForm' ? form : submit}
        };
        state.window = state;
        vm.runInNewContext(code, state);
        if (editingPharmacy) {
            state.savePharmacy();
            assert.equal(requests.length, 0);
            form.elements.pharmacyId.value = '7';
        }
        state.savePharmacy();
        state.savePharmacy();
        assert.equal(requests.length, 1);
        assert.equal(requests[0].url, editingPharmacy ? '/clinic/carlosrx/savePharmacy' : '/clinic/carlosrx/addPharmacy');
        requests[0].fail({status: 400, responseJSON: {errors: {pharmacyFax: 'invalid'}}});
        state.savePharmacy();
        assert.equal(requests.length, 2, 'validation failed before the write');
        requests[1].fail({status: 0});
        state.savePharmacy();
        if (editingPharmacy) {
            assert.equal(requests.length, 3);
            requests[2].done({id: '7'});
            state.savePharmacy();
            assert.equal(requests.length, 3);
        } else {
            assert.equal(requests.length, 2, 'a lost response may follow a committed addition');
            assert.equal(submit.disabled, true);
        }
    }
});

test('a malformed pharmacy addition response leaves the form locked for reconciliation', () => {
    const source = read('js/rx/managePharmacy.js');
    const code = source.slice(source.indexOf('let pharmacySaving'), source.indexOf('carlosPage.start('));
    const requests = [];
    const submit = {disabled: false};
    const form = {elements: {pharmacyFax: {value: '5551234'}}};
    const $ = () => ({val: () => 'Example', serialize: () => 'form'});
    $.post = (url, data, done) => ({fail() { requests.push(done); }});
    const alerts = [];
    const state = {
        settings: {
            editing: false,
            addUrl: '/clinic/carlosrx/addPharmacy',
            incompleteMessage: 'msg_pharmacyIncomplete',
            refusedMessage: 'msg_pharmacyRefused',
            faxRequiredMessage: 'msg_faxRequired',
        },
        jQuery: $, alert: msg => alerts.push(msg), sanitizeAllElements() {},
        document: {getElementById: id => id === 'pharmacyForm' ? form : submit}
    };
    state.window = state;
    vm.runInNewContext(code, state);
    state.savePharmacy();
    requests[0]({success: 'true'});
    state.savePharmacy();
    assert.equal(requests.length, 1);
    assert.match(alerts[0], /msg_pharmacyIncomplete/);
});

test('the printed profile labels historical medications and each Info link stays in its drug cell', () => {
    const profile = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(printAssembler, /if \("HISTORICAL"\.equals\(importedStatus\)\)/);
    assert.match(profile, /<c:when test="\$\{drug\.statusKind eq 'HISTORICAL'\}"><fmt:message key="SearchDrug\.msgInactive"\/><\/c:when>/);
    const script = read('WEB-INF/jsp/carlosrx/StaticScript2.jsp');
    const link = script.indexOf('/carlosrx/drugInfo', script.indexOf('<c:if test="${drug.showInfoLink}">'));
    assert.ok(link > 0);
    assert.ok(script.lastIndexOf('<td', link) > script.lastIndexOf('</td>', link));
});

test('both fax previews tell clinicians to save after insertion into the live encounter draft', () => {
    for (const source of [viewJs, rxViewJs]) {
        const start = source.indexOf('var inserted = chartSpace');
        const end = source.indexOf('} else if (matchesRxChart', start);
        assert.ok(start >= 0 && end > start);
        for (const accepted of [true, false]) {
            const alerts = [];
            const state = {chartSpace: {pasteRxToEncounter: () => accepted}, matchesRxChart() {},
                msgs: {msgNoteDraft: 'msg_noteDraft', msgNoteRefused: 'msg_noteRefused'},
                text: 'example', print: false, fax: true, pasteRx: true, alert: msg => alerts.push(msg)};
            state.window = state;
            vm.runInNewContext('(function () {' + source.slice(start, end) + '})()', state);
            assert.equal(alerts.length, accepted ? 1 : 0);
            if (accepted) assert.match(alerts[0], /msg_noteDraft/);
            else assert.equal(state.faxPasteCanRetry, true);
        }
    }
});

test('a fax uses the selected sender for submission and restores the clinic callback for printing', async () => {
    const { controls, state, form, calls, confirmSave } = faxWaitingForNotes();
    form.elements.clinicFax = {value: 'clinic callback'};
    controls.faxNumber = {value: 'outgoing line'};
    form.submit = () => calls.push(form.elements.clinicFax.value);
    confirmSave();
    await new Promise(resolve => setImmediate(resolve));
    assert.deepEqual(calls, ['outgoing line']);
    assert.equal(form.elements.clinicFax.value, 'clinic callback');
    assert.equal(state.faxSubmissionPending, true);
});

test('browser print waits for the QR containing the last confirmed notes before appending', async () => {
    const { controls, state, calls, preview, confirmSave } = savingNotes();
    controls.addToNote.checked = true;
    controls.qrUnavailable = {hidden: true};
    const requests = [];
    let decoded;
    preview.prescriptionQr = {dataset: {url: '/qr'}, decode: () => new Promise(resolve => { decoded = resolve; })};
    state.URL = {createObjectURL: () => 'blob:new', revokeObjectURL() {}};
    const save = state.fetch;
    state.fetch = (url, options) => {
        if (url !== '/qr') return save(url, options);
        requests.push(options);
        return Promise.resolve({ok: true, blob: async () => ({})});
    };
    const printing = controls.printButton.click();
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(requests.length, 0);
    confirmSave();
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(requests.length, 1);
    assert.equal(requests[0].cache, 'no-store');
    assert.equal(requests[0].headers['X-Carlos-Rx-Comment-Hash'], 'a'.repeat(64));
    assert.deepEqual(calls, []);
    decoded();
    await printing;
    assert.equal(preview.prescriptionQr.hidden, false);
    assert.deepEqual(calls, [['note', true, false, true]]);
});

test('failed QR loading preserves the encounter choice and retries before printing', async () => {
    const {controls, state, calls, preview} = workspace();
    controls.addToNote.checked = true;
    controls.qrUnavailable = {hidden: true};
    state.URL = {createObjectURL: () => 'blob:retry', revokeObjectURL() {}};
    preview.prescriptionQr = {dataset: {url: '/qr'}, decode: async () => { throw new Error('bad image'); }};
    state.fetch = async (url, options) => options && options.headers && options.headers['X-Carlos-Rx-Print-Review']
        ? {status: 204} : {ok: true, blob: async () => ({})};
    await controls.printButton.click();
    assert.equal(controls.qrUnavailable.hidden, false);
    assert.equal(controls.addToNote.checked, true);
    assert.deepEqual(calls, []);
    preview.prescriptionQr.decode = async () => {};
    await controls.printButton.click();
    assert.equal(controls.qrUnavailable.hidden, true);
    assert.deepEqual(calls, [['note', true, false, true]]);
});

test('a voided order in a refreshed preview stops both print paths and fax', () => {
    for (const signed of [true, false]) {
        const {controls, state, preview, calls} = workspace();
        preview.halfLetterPrint = {style: {}};
        state.hasStoredSignature = signed;
        if (!signed) delete preview.signature;
        state.refreshImage();
        assert.equal(controls.printButton.disabled, false);
        delete preview.signature;
        preview.voidedOrder = {};
        state.refreshImage();
        assert.equal(controls.printButton.disabled, true);
        assert.equal(controls.faxButton.disabled, true);
        assert.equal(preview.halfLetterPrint.disabled, true);
        assert.equal(controls.rxPreviewLoading.hidden, true);
        state.printHalfLetter('rePrint', '24');
        assert.equal(calls.length, 0);
    }
});

test('Print checks the current order before opening the dialog or writing to the encounter', async () => {
    for (const append of [true, false]) {
        for (const status of [409, 200, 'offline']) {
            const {controls, calls, state} = workspace();
            controls.addToNote.checked = append;
            controls.preview.src = '/carlosrx/ViewPreview2?scriptId=24&demographicNo=11';
            let posted;
            state.window.fetch = async (url, options) => {
                posted = {url, ...options};
                if (status === 'offline') throw new Error('network unavailable');
                return {status};
            };
            await controls.printButton.click();
            assert.equal(posted.url, controls.preview.src);
            assert.equal(posted.cache, 'no-store');
            assert.equal(posted.headers['X-Carlos-Rx-Print-Review'], 'reviewed-lines');
            assert.equal(posted.headers['X-Carlos-Rx-Signature'], '8');
            assert.deepEqual(calls, []);
            assert.equal(controls.addToNote.checked, append);
            assert.equal(controls.faxPreviewChanged.hidden, false);
            assert.equal(controls.printButton.disabled, true);
            assert.equal(controls.faxButton.disabled, true);
        }
    }
});
