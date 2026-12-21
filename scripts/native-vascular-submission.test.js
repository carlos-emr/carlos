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
const source = file => readFileSync(join(runtime, file), 'utf8');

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
    const status = {scrollIntoView() {}, classList: {replace() {}}};
    const form = new EventTarget();
    const window = new EventTarget();
    const controls = new Set();
    const endpoint = '/carlos/form/SubmitForm';
    const requests = [];
    const routes = [];
    const completed = [];
    const replies = [];
    const buttons = [{}, {}];
    const location = {origin: 'https://fixture.invalid', replace: url => routes.push(url)};
    form.getAttribute = name => name === 'action' ? endpoint : null;
    form.reportValidity = () => true;
    form.querySelectorAll = () => buttons;
    window.completeEncounterForm = (...args) => completed.push(args);
    class FormData {
        *[Symbol.iterator]() {
            for (const {name, value} of controls) yield [name, value];
        }
    }
    async function send(path, params, options) {
        assert.equal(path, endpoint);
        assert.equal(options.manual, true);
        requests.push(params);
        if (!replies.length) return new Promise(() => {});
        const {status, result, type, url} = await replies.shift();
        return {status, responseURL: url ?? location.origin + endpoint, responseText: JSON.stringify(result),
            getResponseHeader: () => type ?? 'application/json;charset=UTF-8'};
    }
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
    const recovery = {hidden: true, scrollIntoView() { this.visible = true; }};
    const document = {getElementById: id => id === 'encounterFormRecovery' ? recovery : null, createElement: () => ({}), addEventListener() {}};
    const realm = vm.createContext({window, location, document, SpecializedViews, FormView, FormData, URL,
        URLSearchParams, SubmitEvent: Event, send});
    for (const file of ['changes.js', 'tools.js']) vm.runInContext(source(file), realm);
    vm.runInContext('NativeTools.request = send', realm);
    // Load the real worksheet transport alongside the isolated component registry.
    realm.NativeWorksheetSave = vm.runInContext('(() => {' + source('specialized.js') +
        '\nreturn NativeWorksheetSave; })()', realm);
    vm.runInContext(source('observations.js'), realm);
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
    return {form, window, status, controls, edit, dirty, inputs, posted, ...handlers,
        requests, routes, completed, replies, buttons, recovery};
}

for (const reason of ['cancelled', 'invalid', 'exception']) {
    test('Vascular Tracker retries with only the latest edit after submission failure (' + reason + ')', () => {
        const {form, window, status, controls, edit, dirty, action} = worksheet();
        assert.equal(dirty(), false);
        edit('initial edit');
        const request = form.requestSubmit;
        const validate = form.reportValidity;
        if (reason === 'cancelled') form.addEventListener('submit', event => event.preventDefault(), {once: true});
        if (reason === 'invalid') form.reportValidity = () => false;
        if (reason === 'exception') form.reportValidity = () => { throw new Error('Synthetic failure'); };
        action('save');
        assert.equal(dirty(), true);
        assert.equal(status.hidden, false);
        assert.match(status.textContent, /unsaved|not been saved/);
        assert.equal(controls.size, 0);
        form.reportValidity = validate;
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
        assert.equal(dirty(), true, 'An in-flight save must still warn before unload');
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


const receipt = {source: 44, patient: 12, action: 'save', formId: 49};

for (const [description, reply] of [
    ['stale editor', {status: 409}],
    ['unconfirmed write', {status: 500}],
    ['missing receipt', {status: 204}],
    ['HTML response', {status: 200, result: receipt, type: 'text/html'}],
    ['login redirect', {status: 200, result: receipt, url: 'https://fixture.invalid/login'}],
    ['wrong source', {status: 200, result: {...receipt, source: 45}}],
    ['wrong chart', {status: 200, result: {...receipt, patient: 999}}],
    ['wrong action', {status: 200, result: {...receipt, action: 'exit'}}],
    ['no new revision', {status: 200, result: {...receipt, formId: 44}}],
    ['invalid revision', {status: 200, result: {...receipt, formId: 0}}],
    ['unexpected redirect', {status: 200, result: {...receipt, redirect: '/other'}}],
    ['ambiguous validation', {status: 422, result: {...receipt, errors: ['Review the date.']}}]
]) {
    test('Vascular Tracker retains the local draft and blocks resubmission after ' + description, async () => {
        const session = worksheet();
        const {action, edit, replies, inputs, dirty, status, form, requests, routes, completed, buttons} = session;
        edit('Recheck next visit');
        replies.push(reply);
        await action('save');
        await action('save');
        assert.equal(requests.length, 1);
        assert.equal(form.inert, false);
        assert.ok(buttons.every(button => button.disabled));
        assert.equal(inputs.get('plan').value, 'Recheck next visit');
        assert.equal(dirty(), true);
        assert.match(status.textContent, /Keep this window open/);
        assert.equal(routes.length + completed.length, 0);
    });
}

test('Vascular Tracker only retries a validated refusal with the corrected sparse edit', async () => {
    const {edit, action, replies, requests, status, routes, dirty, form, controls} = worksheet();
    edit('First plan');
    replies.push({status: 422, result: {source: 44, patient: 12, action: 'save', errors: ['Review the date.']}});
    await action('save');
    assert.match(status.textContent, /Review the date/);
    assert.equal(form.inert, false);
    assert.equal(dirty(), true);
    assert.equal(controls.size, 0);
    edit('Amended plan');
    replies.push({status: 200, result: receipt});
    await action('save');
    assert.deepEqual(requests.map(data => JSON.parse(data.get('nativePatch'))),
        [{plan: 'First plan'}, {plan: 'Amended plan'}]);
    assert.equal(dirty(), false);
    assert.deepEqual(routes, ['https://fixture.invalid/carlos/form/SetupForm?formName=VTForm&formId=49&demographic_no=12']);
});

test('Vascular Tracker confirms the editor captured before Save and Exit', async () => {
    const {window, edit, action, replies, completed, dirty} = worksheet();
    const target = {visit: 'original'};
    window.encounterTarget = () => target;
    window.confirm = () => true;
    edit('Amended plan');
    const reference = 'See Vascular Tracker Template';
    replies.push({status: 200, result: {...receipt, action: 'exit', reference}});
    const pending = action('saveExit');
    window.encounterTarget = () => ({visit: 'switched'});
    await pending;
    assert.equal(completed.length, 1);
    assert.deepEqual(completed[0], [window, '12', reference, target]);
    assert.equal(dirty(), false);
});


test('Vascular Tracker brings the copyable reference into view after the editor changes', async () => {
    const {window, action, replies, recovery, requests} = worksheet();
    window.confirm = () => true;
    window.completeEncounterForm = () => { recovery.hidden = false; };
    replies.push({status: 200, result: {...receipt, action: 'exit', reference: 'See Vascular Tracker Template'}});
    await action('saveExit');
    assert.equal(recovery.visible, true);
    assert.equal(requests.length, 1);
});

test('Vascular Tracker ignores nested submissions from validation and submit hooks', async () => {
    const {form, edit, action, replies, requests} = worksheet();
    edit('Retain this plan');
    form.reportValidity = () => {
        action('save');
        return true;
    };
    form.addEventListener('submit', () => action('save'));
    replies.push({status: 200, result: receipt});
    await action('save');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('submit'), ['save']);
    assert.deepEqual(JSON.parse(requests[0].get('nativePatch')), {plan: 'Retain this plan'});
});
