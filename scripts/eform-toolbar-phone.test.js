/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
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

for (const action of ['remoteSave', 'remoteFax']) {
    test(action + ' refuses before submission and permits a corrected save on the same form', () => {
        const form = {}, fax = {}, calls = [];
        let valid = false;
        const phone = {check(scope) { calls.push('check'); return valid; },
            read(value) { return {outcome: 'number', shown: value}; }};
        const context = {
            window: {carlosPhoneInput: phone, __carlosEformSubmissionGuard: {isSubmitting: () => false}},
            carlosPhoneInput: phone, document: {getElementById: () => fax, getElementsByName: () => []},
            getEForm: () => form, editorStillLoading: () => false, eFormValidationBlocked: () => false,
            selectedEformFaxRecipient: () => ({fax: '604-555-0101', name: ''}),
            HideSpin() {}, clearWorkflowFlags() {}, setHiddenFormInput() {calls.push('workflow');},
            jQuery: () => ({on() {}}), appendImageInputs() {}, moveSubject() {},
            submitEForm() { calls.push('submit'); return true; }
        };
        vm.runInNewContext(block('function checkEFormPhoneInputs()', 'function eformDialogHost()')
            + block('function remoteFax()', 'function setHiddenFormInput('), context);
        context[action]();
        assert.ok(calls.includes('check'));
        assert.ok(!calls.includes('submit') && !calls.includes('workflow'));
        valid = true;
        assert.equal(context.remoteSave(), true);
        assert.equal(calls.filter(call => call === 'submit').length, 1);
    });
}
