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
