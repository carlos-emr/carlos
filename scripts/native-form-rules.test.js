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
const Definition = require('../src/main/webapp/js/native-forms/definition.js');
const NativeRules = require('../src/main/webapp/js/native-forms/rules.js');
const fixtures = require('../src/test/resources/io/github/carlos_emr/carlos/form/structured/completion-rules.json');

const profile = completionWhen => ({format: 1, language: 'json-logic', completionWhen});
const compile = expression => NativeRules.compile(profile(expression), new Map());

test('the browser implements the same typed completion examples as the server', () => {
    for (const {expression, action, fields, result, invalid} of fixtures) {
        const types = new Map(Object.entries(fields).map(([key, value]) =>
            [key, {type: typeof value === 'boolean' ? 'checkbox' : 'text'}]));
        const run = () => NativeRules.compile(profile(expression), types)(action, key => fields[key]);
        if (invalid) assert.throws(run, /Invalid form completion/);
        else assert.equal(run(), result);
    }
});

test('missing and null values are normalized by field kind without coercing strings', () => {
    const types = new Map([['choice', {type: 'radio'}], ['notes', {type: 'textarea'}]]);
    const rule = NativeRules.compile(profile({and: [
        {'!': [{var: 'fields.choice'}]}, {'===': [{var: 'fields.notes'}, '']}
    ]}), types);
    for (const value of [null, undefined]) assert.equal(rule('save', () => value), true);
    assert.throws(() => rule('save', () => 'false'));
    assert.throws(() => rule('exit', () => false));
});

test('limits apply to the whole expression, including branches that cannot be reached', () => {
    let nested = true;
    for (let i = 0; i < 11; i++) nested = {'!': [nested]};
    assert.equal(compile(nested)('save', () => false), false);
    const group = count => ({and: Array(count).fill(true)});
    const tree = count => ({or: [group(32), group(32), group(32), group(count)]});
    assert.equal(compile(tree(27))('save', () => false), true);
    const text = count => ({'===': ['x'.repeat(count), 'y']});
    assert.equal(compile(text(256))('save', () => false), false);
    for (const expr of [{'!': [nested]}, tree(28), group(33), text(257), {if: [true, false, null]},
        [], null, {}, 0, {var: ['action']}, {and: [false, {var: 'fields.x.y'}]}]) {
        assert.throws(() => compile(expr), /Invalid form completion/);
    }
    for (const extra of [{format: '1'}, {language: 'javascript'}, {expansion: false}])
        assert.throws(() => NativeRules.compile({...profile(true), ...extra}, new Map()));
});

function twoPageForm() {
    const completion = {minimumChecks: 1, minimumTexts: 1, expectedTextKeys: ['note']};
    return {
        schema: 2, id: 'survey', edition: '1', locale: 'en', profile: 'simple', title: 'Survey',
        license: 'AGPL-3.0-only', actions: ['save'], completion,
        fields: {
            accept: {type: 'radio', group: 'choice', page: 1},
            decline: {type: 'radio', group: 'choice', page: 1},
            note: {type: 'text', page: 1},
            followUp: {type: 'checkbox', page: 2}
        },
        pages: [
            {label: 'Initial', items: [
                {kind: 'field', key: 'accept'}, {kind: 'field', key: 'decline'},
                {kind: 'field', key: 'note'}, {kind: 'reset', keys: ['accept', 'decline'], value: 'Clear'}
            ], completion},
            {label: 'Follow-up', items: [
                {kind: 'mirror', key: 'note'}, {kind: 'field', key: 'followUp'}
            ], completion: {minimumChecks: 1, minimumTexts: 0}}
        ]
    };
}

test('completion counts exclusive answers once and excludes mirrors across page boundaries', () => {
    const model = Definition.load(twoPageForm());
    const answers = {accept: true, decline: false, note: '0'};
    assert.equal(Definition.complete(model, answers, 0), true);
    assert.equal(Definition.complete(model, answers, 1), true);
    assert.equal(Definition.complete(model, answers, 2), false);
    assert.equal(Definition.complete(model, answers), false);
    assert.equal(Definition.complete(model, {...answers, followUp: true}), true);
    assert.equal(Definition.complete(model, {...answers, decline: true}, 1), false);
    assert.equal(Definition.complete(model, {...answers, note: '  '}, 1), false);
    assert.throws(() => Definition.complete(model, answers, 3), /Unknown completion page/);
});

test('field and layout errors retain their precedence ahead of later invalid placements', () => {
    const doc = twoPageForm();
    doc.fields.note.size = 0;
    doc.pages[0].items[2].styles = ['unknown'];
    doc.pages[0].items[3].keys.pop();
    doc.pages[1].items.unshift({kind: 'mirror', key: 'note'});
    assert.throws(() => Definition.load(doc), /Invalid dimensions for note/);
    delete doc.fields.note.size;
    assert.throws(() => Definition.load(doc), /Unsupported style/);
    doc.pages[0].items[2].styles = ['wide'];
    assert.throws(() => Definition.load(doc), /Partial group reset/);
    doc.pages[0].items[3].keys.push('decline');
    assert.throws(() => Definition.load(doc), /Invalid or duplicate field mirror/);
});

test('layout item limits span every page and recursive child, including literal text', () => {
    const doc = twoPageForm();
    doc.pages[0].items.push({kind: 'block', items: Array(49993).fill('a')});
    doc.pages[1].items = doc.pages[1].items.concat(Array(50000).fill('b'));
    assert.equal(Definition.load(doc).fields.size, 4);
    doc.pages[1].items.push('c');
    assert.throws(() => Definition.load(doc), /Oversized layout/);
});

test('validated but untaken completion branches never read the record', () => {
    const fields = new Map([['saved', {type: 'radio'}]]);
    const rule = NativeRules.compile(profile({if: [
        {'===': [{var: 'action'}, 'save']}, true, {var: 'fields.saved'}
    ]}), fields);
    assert.equal(rule('save', () => assert.fail('Read an inactive field')), true);
    assert.equal(rule('saveExit', key => {
        assert.equal(key, 'saved');
        return false;
    }), false);
});
