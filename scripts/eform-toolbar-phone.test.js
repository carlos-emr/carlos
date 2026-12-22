/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync(require('node:path').join(__dirname,
    '../src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js'), 'utf8');
function block(begin, end) {
    return source.slice(source.indexOf(begin), source.indexOf(end, source.indexOf(begin)));
}

const selectionSource = block('function selectedEformFaxRecipient()',
    'function initializeFaxRecipient()');
const raw = '  (604) 555-0101 x22  ';
function toolbar(loaded, validity = {ok: true}) {
    const form = {}, fax = {value: raw, dataset: {edited: 'true'}}, calls = [];
    const phone = {check(scope) { calls.push('check'); return validity.ok; },
        read(value) { return {outcome: 'number', shown: value}; }};
    const context = {
        window: {__carlosEformSubmissionGuard: {isSubmitting: () => false}},
        document: {getElementById: id => id === 'remoteFaxNumber' ? fax : null, getElementsByName: () => []},
        getEForm: () => form, editorStillLoading: () => false, isAdminPreview: () => false,
        eFormValidationBlocked: () => false,
        HideSpin() {}, clearWorkflowFlags() {}, setHiddenFormInput(id, name, value) {calls.push([name, value]);},
        jQuery: () => ({on() {}}), appendImageInputs() {}, moveSubject() {},
        submitEForm() { calls.push('submit'); return true; }
    };
    if (loaded) context.window.carlosPhoneInput = phone;
    vm.runInNewContext(block('function checkEFormPhoneInputs()', 'function eformDialogHost()')
        + selectionSource
        + block('function remoteFax()', 'function setHiddenFormInput('), context);
    return {calls, context};
}

for (const action of ['remoteSave', 'remoteFax']) {
    test(action + ' refuses before submission and permits a corrected save on the same form', () => {
        const validity = {ok: false};
        const {calls, context} = toolbar(true, validity);
        context[action]();
        assert.deepEqual(calls, ['check']);
        validity.ok = true;
        assert.equal(context.remoteSave(), true);
        assert.equal(calls.filter(call => call === 'submit').length, 1);
    });
}

for (const action of ['remoteSave', 'remoteFax']) {
    test(action + ' completes the ordinary eForm handoff when the phone script fails to load', () => {
        const {calls, context} = toolbar(false);
        context[action]();
        assert.deepEqual(calls, action === 'remoteSave' ? ['submit'] : [
            ['faxEForm', 'true'], ['recipient', ''], ['recipientFaxNumber', raw], 'submit'
        ]);
    });
}

test('Print exposes a collapsed invalid fax before printing or saving', () => {
    const {context, calls} = toolbar(true);
    const fax = context.document.getElementById('remoteFaxNumber');
    const options = {open: false};
    fax.closest = () => options;
    fax.focus = () => calls.push('focus');
    context.window.carlosPhoneInput.check = field => field !== fax;
    context.formPrint = () => calls.push('print');
    context.saveAfterPrint = () => calls.push('save');
    vm.runInNewContext(block('function remotePrint()', '/**'), context);
    context.remotePrint();
    assert.equal(options.open, true);
    assert.deepEqual(calls, ['focus']);
});
