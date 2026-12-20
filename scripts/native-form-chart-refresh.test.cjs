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
const NativeTools = require('../src/main/webapp/js/native-forms/tools.js');
const {NativeChartRefresh, NativeManualSave} = NativeTools;

const version = 'a'.repeat(64);
function setup(t, accepted) {
    const prompts = [];
    global.window = {confirm: prompt => { prompts.push(prompt); return accepted; }};
    t.after(() => { delete global.window; });
    const model = {
        fields: new Map([['name', {type: 'text'}], ['dob', {type: 'text'}]]),
        context: {
            sparse: true,
            birthDate: '',
            chartRefresh: {
                version,
                changes: {name: 'Example, Sam', dob: '29/02/2020'},
                labels: {name: 'Name', dob: 'Date of birth'},
                display: {birthDate: '2020-02-29', initialAgeUnit: 'year'}
            }
        }
    };
    return {model, prompts};
}

test('declining the chart proposal leaves the display and autosave state alone', t => {
    const {model, prompts} = setup(t, false);
    const before = structuredClone(model);
    assert.equal(NativeChartRefresh.review(model, false), null);
    assert.equal(prompts.length, 1);
    assert.deepEqual(model, before);
});

test('acceptance stages the displayed date, requires manual saving and blocks a misleading stored report', t => {
    const {model, prompts} = setup(t, true);
    const draft = NativeChartRefresh.review(model, false);
    assert.match(prompts[0], /Name, Date of birth/);
    assert.match(prompts[0], /save manually/);
    assert.equal(draft.version, version);
    assert.equal(model.context.birthDate, '2020-02-29');
    assert.equal(model.context.initialAgeUnit, 'year');
    assert.equal(model.context.pendingChartRefresh, true);
    const tools = Object.create(NativeTools.prototype);
    tools.changes = {pending: new Map()};
    tools.context = model.context;
    const messages = [];
    global.window.alert = text => messages.push(text);
    tools.report('printUrl');
    assert.match(messages[0], /Save your changes/);
    assert.equal(NativeChartRefresh.blocksReport(model.context), true);
    assert.equal(NativeChartRefresh.blocksReport({}), false);
    assert.equal(messages.length, 2);
});

test('an unusable identity difference alone warns without offering to change the record', t => {
    const {model, prompts} = setup(t, true);
    model.context.chartRefresh = {identityMismatch: true};
    assert.throws(() => NativeChartRefresh.review(model, true), /Invalid chart/);
    assert.equal(model.context.identityMismatch, undefined);
    assert.equal(NativeChartRefresh.review(model, false), null);
    assert.equal(model.context.identityMismatch, true);
    assert.equal(model.context.pendingChartRefresh, undefined);
    assert.deepEqual(prompts, []);
});

for (const decision of [true, false]) {
    test('an unusable identity difference remains visible after a partial proposal, accepted=' + decision, t => {
        const {model, prompts} = setup(t, decision);
        model.context.chartRefresh.identityMismatch = true;
        delete model.context.chartRefresh.changes.name;
        const draft = NativeChartRefresh.review(model, false);
        assert.equal(model.context.identityMismatch, true);
        assert.deepEqual(draft?.changes, decision ? {dob: '29/02/2020'} : undefined);
        assert.equal(prompts.length, 1);
        assert.doesNotMatch(prompts[0], /Name/);
    });
}

test('unavailable, read-only and malformed proposals cannot stage anything', t => {
    const {model, prompts} = setup(t, true);
    assert.throws(() => NativeChartRefresh.review(model, true), /Invalid chart/);
    const proposal = model.context.chartRefresh;
    proposal.display.printUrl = '/unavailable';
    assert.throws(() => NativeChartRefresh.review(model, false), /Invalid chart/);
    delete proposal.display.printUrl;
    proposal.changes.name = ' ';
    assert.throws(() => NativeChartRefresh.review(model, false), /Invalid chart/);
    delete model.context.chartRefresh;
    assert.equal(NativeChartRefresh.review(model, false), null);
    assert.deepEqual(prompts, []);
});

test('a failed manual save sends only the confirmation version alongside the original sparse patch', async t => {
    const patch = JSON.stringify({remarks: 'Follow up'});
    const form = {getAttribute: () => '/carlos/form/formname'};
    const attempts = [];
    const original = {request: NativeTools.request, local: NativeTools.local, formData: global.FormData};
    t.after(() => {
        NativeTools.request = original.request;
        NativeTools.local = original.local;
        global.FormData = original.formData;
    });
    global.FormData = class extends Map {
        constructor() { super([['nativePatch', patch]]); }
    };
    NativeTools.local = path => path;
    NativeTools.request = async (path, params, options) => {
        assert.equal(options.manual, true);
        attempts.push(Object.fromEntries(params));
        return {status: 409};
    };
    assert.match((await NativeManualSave.send(form, version)).error, /changed/);
    await NativeManualSave.send(form);
    assert.deepEqual(attempts, [{nativePatch: patch, nativeChartRefresh: version}, {nativePatch: patch}]);
});
