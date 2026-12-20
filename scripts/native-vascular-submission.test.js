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

function worksheet({readOnly = false, validationErrors = []} = {}) {
    const context = {
        patient: 12, source: 44, revision: 48, validationErrors, sparse: true,
        controller: {operations: ['save', 'exit']},
        worksheet: {
            regions: ['eye'], conditional: [{region: 'eye', any: ['enabled'], keys: []}],
            captions: {}, negative: {when: 'negative'}, expanded: [], collapsed: []
        }
    };
    const model = {context, fields: new Map([['plan', {type: 'textarea'}]]), groups: new Map()};
    const status = {classList: {replace() {}}};
    const form = new EventTarget();
    const window = new EventTarget();
    const controls = new Set();
    form.append = node => {
        controls.add(node);
        node.remove = () => controls.delete(node);
    };
    form.requestSubmit = () => form.dispatchEvent(new Event('submit', {cancelable: true}));
    const sheet = {querySelectorAll: () => [{dataset: {region: 'eye'}}]};
    let handlers;
    const input = {value: '', removeAttribute() {}};
    class FormView {
        constructor(data, callbacks) {
            this.model = data;
            handlers = callbacks;
            this.inputs = new Map([['plan', input]]);
        }
        build(locked) { this.readOnly = locked; }
        refresh(record) { input.value = record.plan; }
        controls(key) { return [this.inputs.get(key)]; }
        read(key) { return this.inputs.get(key)?.value; }
    }
    const SpecializedViews = {register(name, render) {
        assert.equal(name, 'vascular-tracker');
        render({form, context, model, status, sheet, readOnly, record: {plan: 'original'}});
    }};
    const realm = vm.createContext({window, SpecializedViews, FormView, document: {createElement: () => ({})}});
    for (const script of scripts) vm.runInContext(script, realm);
    const edit = value => {
        input.value = value;
        handlers.change('plan');
    };
    const dirty = () => {
        const event = new Event('beforeunload', {cancelable: true});
        Object.defineProperty(event, 'returnValue', {writable: true});
        return !window.dispatchEvent(event);
    };
    return {form, window, status, controls, edit, dirty, action: handlers.action};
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
