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
const {NativeManualSave} = NativeTools;

function field(type, value, name) {
    return {type, value, getAttribute: key => key === 'aria-label' ? name : null};
}

function editor() {
    const note = field('textarea', 'At submit', 'Clinical note');
    const repeat = {...note};
    const answer = {...field('radio', 'on', 'Reviewed'), checked: true};
    const flag = {...field('checkbox', 'on', 'Flag'), checked: false};
    const choice = {...field('select-one', '', 'Result'), selectedIndex: 0};
    const inputs = new Map(Object.entries({note, answer, flag, choice}));
    const view = {
        inputs,
        controls: key => key === 'note' ? [note, repeat] : [inputs.get(key)],
        panels: [
            {contains: item => item === note || item === answer},
            {contains: item => [repeat, flag, choice].includes(item), hidden: true}
        ]
    };
    const changes = {pending: new Map([['note', 1]]), revision: 1};
    return {note, repeat, answer, flag, choice, changes, later: NativeManualSave.observe(view, changes)};
}

test('an unchanged manual submission has no later edits, including previously pending answers', () => {
    assert.deepEqual(editor().later(), []);
});

test('an in-flight assignment on another page preserves the exact repeated answer without an event', () => {
    const {note, repeat, later} = editor();
    repeat.value = '  Later <answer>\nline 2  ';
    assert.deepEqual(later(), [{label: 'Clinical note (note) — page 2', value: repeat.value}]);
    assert.equal(note.value, 'At submit');
});

test('a later clear, a checked flag and an unchecked radio remain distinguishable', () => {
    const {note, flag, answer, later} = editor();
    note.value = '';
    answer.checked = false;
    flag.checked = true;
    assert.deepEqual(later(), [
        {label: 'Clinical note (note) — page 1', value: '(cleared)'},
        {label: 'Reviewed (answer) — page 1', value: 'Unchecked'},
        {label: 'Flag (flag) — page 2', value: 'Checked'}
    ]);
});

test('explicitly reselecting an existing suggestion is an edit even when its state is unchanged', () => {
    const {changes, later} = editor();
    changes.pending.set('answer', ++changes.revision);
    assert.deepEqual(later(), [{label: 'Reviewed (answer) — page 1', value: 'Checked'}]);
});

test('replacing a retained option with an explicit blank can keep the same wire value', () => {
    const {choice, later} = editor();
    choice.selectedIndex += 1;
    assert.deepEqual(later(), [{label: 'Result (choice) — page 2', value: '(cleared)'}]);
});

test('a delayed receipt acknowledges only the sent patch and a later draft stays separate', async t => {
    const {note, later} = editor();
    const patch = JSON.stringify({note: note.value});
    const old = {location: global.location, formData: global.FormData};
    t.after(() => {
        global.FormData = old.formData;
        if (old.location) global.location = old.location;
        else delete global.location;
    });
    global.location = {origin: 'https://example.invalid'};
    global.FormData = class extends Map {
        constructor() {
            super([['formId', '12'], ['submit', 'exit'], ['demographic_no', '3'], ['nativePatch', patch]]);
        }
    };
    const endpoint = '/carlos/form/formname';
    let finish;
    const reply = new Promise(resolve => { finish = resolve; });
    const request = t.mock.method(NativeTools, 'request', () => reply);
    const pending = NativeManualSave.send({getAttribute: () => endpoint});
    note.value = 'Additional detail';
    const receipt = {formId: 13, action: 'exit', patient: 3};
    finish({status: 200, responseURL: location.origin + endpoint,
        getResponseHeader: () => 'application/json', responseText: JSON.stringify(receipt)});
    assert.deepEqual(await pending, receipt);
    assert.equal(request.mock.callCount(), 1);
    assert.equal(request.mock.calls[0].arguments[1].get('nativePatch'), patch);
    assert.deepEqual(later(), [{label: 'Clinical note (note) — page 1', value: 'Additional detail'}]);
});
