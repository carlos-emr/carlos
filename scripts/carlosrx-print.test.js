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
    const end = view.indexOf('\n            }', start);
    return view.slice(start, end + 14).replace('<%= bean.getDemographicNo() %>', '11');
}

// Use the actual page handlers and gates with inert DOM controls. No signature or fax leaves the test.
function workspace(patient = '11', script = '24') {
    const calls = [];
    const controls = {};
    const control = () => ({ dataset: {}, addEventListener(event, listener) { this[event] = listener; } });
    for (const id of ['preview', 'addToNote', 'printButton', 'faxButton', 'removePharmacy', 'printPageSize',
        'standaloneTitle', 'faxPreviewChanged', 'rxPreviewLoading', 'additionalNotesSaveError']) {
        controls[id] = control();
    }
    const form = {
        getAttribute: name => name === 'data-script-id' ? script : null,
        elements: { demographic_no: { value: patient } },
        querySelector: () => null
    };
    const preview = { preview2Form: form, paperSize: {}, compactPrint: {} };
    controls.preview.contentDocument = { getElementById: id => preview[id] };
    const state = {
        document: { getElementById: id => controls[id], querySelectorAll: () => [] },
        window: { confirm: () => false },
        ResizeObserver: class { observe() {} disconnect() {} },
        faxScriptNo: '24', hasPreview: true, hasFaxNumber: true, hasFaxSenderAccount: true,
        hasStoredSignature: true, isSignatureSaved: false, canFaxScript: true, isReprint: false,
        signatureAssociationPending: false, signatureAssociationFailed: false, faxSubmissionPending: false,
        faxQueued: false, faxSubmissionUncertain: false, faxPreviewReloading: false,
        addressSelect() {}, setComment() {}, updateHalfLetterPrintControls() {}, applyPharmacyPreview() {},
        initialPharmacy: { id: '17' }, printPharmacy: id => calls.push(['pharmacy', id]),
        reducePreview: () => calls.push(['remove']), pendingNotesSave: Promise.resolve(),
        printIframe: () => calls.push(['print']), printPaste2Parent: (...args) => calls.push(['note', ...args]),
        sendFax: note => calls.push(['fax', note])
    };
    vm.runInNewContext(['matchesFaxPreview', 'setFaxControlsDisabled', 'shouldDisableFaxControls']
        .map(fromView).join('\n') + '\n' + actions, state);
    return { controls, calls, state, preview };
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
