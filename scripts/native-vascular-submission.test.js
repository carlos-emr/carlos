/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const vm = require('node:vm');

const runtime = join(__dirname, '../src/main/webapp/js/native-forms');
const scripts = ['changes.js', 'observations.js'].map(file => readFileSync(join(runtime, file), 'utf8'));

function worksheet({readOnly = false, validationErrors = [], initialPatchKeys = []} = {}) {
    const context = {
        patient: 12, source: 44, revision: 48, validationErrors, initialPatchKeys, sparse: true,
        controller: {operations: ['save', 'exit']},
        worksheet: {
            shared: {i: ['iDia', 'iHyp'], FT: ['FTEx', 'FTNe']},
            regions: ['eye', 'foot'], conditional: [
                {region: 'eye', any: ['dm'], keys: ['iDate', 'iComments', 'lab']},
                {region: 'foot', any: ['dm', 'pvd'], keys: ['FTDate', 'FTComments', 'finding']}
            ],
            captions: {}, negative: {when: 'negative'}, expanded: [], collapsed: []
        }
    };
    const record = {
        plan: 'original', dm: false, pvd: false, iDate: '2025-03-01', iComments: 'eye',
        FTDate: '2025-04-01', FTComments: 'foot', lab: '', finding: ''
    };
    const fields = new Map(Object.keys(record).map(key =>
        [key, {type: typeof record[key] === 'boolean' ? 'checkbox' : 'text'}]));
    const model = {context, fields, groups: new Map()};
    const status = {classList: {replace() {}}};
    const form = new EventTarget();
    const window = new EventTarget();
    const controls = new Set();
    form.append = node => {
        controls.add(node);
        node.remove = () => controls.delete(node);
    };
    form.requestSubmit = () => form.dispatchEvent(new Event('submit', {cancelable: true}));
    const regions = context.worksheet.regions.map(region => ({dataset: {region}}));
    const sheet = {querySelectorAll: () => regions};
    let handlers;
    const inputs = new Map([...fields.keys()].map(key => [key, {removeAttribute() {}}]));
    class FormView {
        constructor(data, callbacks) {
            this.model = data;
            handlers = callbacks;
            this.inputs = inputs;
        }
        build(locked) { this.readOnly = locked; }
        refresh(values) { for (const [key, field] of inputs) field.value = values[key]; }
        controls(key) { return [this.inputs.get(key)]; }
        read(key) { return this.inputs.get(key)?.value; }
    }
    const SpecializedViews = {register(name, render) {
        assert.equal(name, 'vascular-tracker');
        render({form, context, model, status, sheet, readOnly, record});
    }};
    const realm = vm.createContext({window, SpecializedViews, FormView, document: {createElement: () => ({})}});
    for (const script of scripts) vm.runInContext(script, realm);
    const edit = (value, key = 'plan') => {
        assert.equal(inputs.get(key).disabled, false);
        inputs.get(key).value = value;
        handlers.change(key);
    };
    const dirty = () => {
        const event = new Event('beforeunload', {cancelable: true});
        Object.defineProperty(event, 'returnValue', {writable: true});
        return !window.dispatchEvent(event);
    };
    const posted = () => JSON.parse([...controls].find(node => node.name === 'nativePatch').value);
    return {form, window, status, controls, edit, dirty, inputs, posted, ...handlers};
}

for (const reason of ['cancelled', 'invalid', 'exception']) {
    test('Vascular Tracker retries with only the latest edit after submission failure (' + reason + ')', () => {
        const {form, window, status, controls, edit, dirty, action} = worksheet();
        assert.equal(dirty(), false);
        edit('initial edit');
        const request = form.requestSubmit;
        if (reason === 'cancelled') form.addEventListener('submit', event => event.preventDefault(), {once: true});
        if (reason === 'invalid') form.requestSubmit = () => form.dispatchEvent(new Event('invalid'));
        if (reason === 'exception') form.requestSubmit = () => { throw new Error('Synthetic failure'); };
        action('save');
        assert.equal(dirty(), true);
        assert.equal(status.hidden, false);
        assert.match(status.textContent, /unsaved|not been saved/);
        assert.equal(controls.size, 0);
        form.requestSubmit = request;
        assert.equal(request(), false, 'A direct retry without the action must be rejected');
        edit('revised');
        window.confirm = () => false;
        action('saveExit');
        assert.equal(controls.size, 0);
        window.confirm = () => true;
        let accepted = 0;
        form.addEventListener('submit', event => {
            if (!event.defaultPrevented) {
                accepted++;
                action('save');
            }
        });
        action('saveExit');
        action('save');
        assert.equal(accepted, 1);
        assert.equal(form.inert, true);
        assert.equal(dirty(), false);
        assert.equal(controls.size, 6);
        assert.deepEqual(Object.fromEntries([...controls].map(node => [node.name, node.value])), {
            'value(formName)': 'VTForm', demographic_no: '12', formId: '44', nativeRevision: '48',
            submit: 'exit', nativePatch: JSON.stringify({plan: 'revised'})
        });
    });
}

test('Vascular Tracker keeps server feedback and unsaved status until an accepted submission', () => {
    const {form, dirty, status, action} = worksheet({validationErrors: ['Review the date.']});
    assert.equal(dirty(), true);
    form.addEventListener('submit', event => event.preventDefault());
    action('save');
    assert.match(status.textContent, /Submission cancelled.*Review the date\./);
    assert.equal(dirty(), true);
});

test('Vascular Tracker rejects direct and programmatic saves from history', () => {
    const {form, controls, action} = worksheet({readOnly: true});
    action('save');
    action('saveExit');
    assert.equal(controls.size, 0);
    assert.equal(form.requestSubmit(), false);
});

for (const mode of ['save', 'saveExit']) {
    test('Vascular Tracker permits shared examination details without activating a result on ' + mode, () => {
        const {edit, inputs, action, posted, toggle, window} = worksheet();
        window.confirm = () => true;
        toggle(['foot', 'eye']);
        for (const key of ['finding', 'lab']) assert.equal(inputs.get(key).disabled, true);
        const changes = {FTDate: '2025-03-12', FTComments: 'foot review', iDate: '2025-03-14', iComments: 'eye review'};
        for (const [key, value] of Object.entries(changes)) edit(value, key);
        action(mode);
        assert.deepEqual(posted(), changes);
    });
}

test('Switching diagnoses and reverting a shared answer do not rewrite stored examination details', () => {
    const {edit, inputs, action, posted} = worksheet();
    edit(true, 'pvd');
    assert.equal(inputs.get('lab').disabled, true);
    assert.equal(inputs.get('finding').disabled, false);
    edit('temporary', 'FTComments');
    edit('foot', 'FTComments');
    edit(false, 'pvd');
    edit(true, 'dm');
    edit(false, 'dm');
    edit('unrelated');
    action('save');
    assert.deepEqual(posted(), {plan: 'unrelated'});
});

test('A rejected shared answer survives retry while edited inactive results still block saving', () => {
    const {edit, controls, action, posted, window} = worksheet({initialPatchKeys: ['iComments']});
    let alerts = 0;
    window.alert = () => alerts++;
    edit(true, 'dm');
    edit('7', 'lab');
    edit(false, 'dm');
    action('save');
    assert.equal(alerts, 1);
    assert.equal(controls.size, 0);
    edit(true, 'dm');
    edit('', 'lab');
    edit(false, 'dm');
    action('save');
    assert.deepEqual(posted(), {iComments: 'eye'});
});

test('Examination details stay locked on a read-only worksheet', () => {
    const {toggle, inputs, controls, action} = worksheet({readOnly: true});
    toggle(['foot', 'eye']);
    for (const key of ['iDate', 'iComments', 'FTDate', 'FTComments']) assert.equal(inputs.get(key).disabled, true);
    action('save');
    assert.equal(controls.size, 0);
});
