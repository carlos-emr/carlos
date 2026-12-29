/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

/* The browser half of the native form expression language. ExpressionFixtureUnitTest runs the same fixtures in Java. */
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const {mkdtempSync, readFileSync, rmSync} = require('node:fs');
const {tmpdir} = require('node:os');
const path = require('node:path');
const {load, language, scopeOf, contextOf, outcome, attempt} = require('./native-forms/expression-fixtures.js');

const fixtures = load('expressions.json');

for (const name of ['expressions.json', 'expression-corpus.json']) {
    test('evaluates every expression of ' + name, async () => {
        const module = await language;
        const {types, contexts, vectors} = load(name);
        const scope = scopeOf(types);
        for (const {expression, context = 0, ...expected} of vectors) {
            assert.deepEqual(attempt(module, expression, scope, contextOf(module, types, contexts[context])), expected, JSON.stringify(expression));
            if ('refused' in expected) continue;
            // The page compiles without a scope, because the server has checked the package.
            const unchecked = module.compile(expression);
            assert.deepEqual(outcome(module, unchecked, contextOf(module, types, contexts[context])), expected, JSON.stringify(expression));
        }
    });
}

test('has the corpus that the generator writes today, so that no operator is left out of it', () => {
    const directory = mkdtempSync(path.join(tmpdir(), 'expression-corpus-'));
    const file = path.join(directory, 'corpus.json');
    try {
        const said = execFileSync(process.execPath, [path.join(__dirname, 'native-forms/expression-differential.js'), '--count', '300', '--seed', '1', '--out', file],
            {encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe']});
        assert.match(said, /^300 expressions, .* operators not used: none$/m);
        assert.deepEqual(JSON.parse(readFileSync(file, 'utf8')), load('expression-corpus.json'), 'the head of expression-differential.js has the command that renews the corpus');
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});

test('has the operator table of the server', async () => {
    assert.deepEqual((await language).operators(), fixtures.operators);
});

test('gives the results of the existing calculations', async t => {
    const module = await language;
    for (const {name, types, expression, vectors} of fixtures.calculations) {
        await t.test(name, () => {
            const compiled = module.compile(expression, {scope: scopeOf({item: types})});
            for (const {answers, expected} of vectors) {
                const context = contextOf(module, {item: types}, {item: answers});
                assert.deepEqual(outcome(module, compiled, context), {expected}, JSON.stringify(answers));
            }
        });
    }
});

test('writes months in the language of the form', async () => {
    const {formatDate, parseDate} = await language;
    for (const {locale, pattern, expected} of fixtures.months) assert.equal(formatDate(parseDate('2026-08-01'), pattern, locale), expected);
});

test('refuses a wrong expression at its position', async () => {
    const {compile, ExpressionError} = await language;
    const scope = scopeOf(fixtures.types);
    for (const {expression, pointer} of fixtures.errors) {
        assert.throws(() => compile(expression, {scope, pointer: '/base'}), error => {
            assert.ok(error instanceof ExpressionError, JSON.stringify(expression) + ' ' + error);
            assert.equal(error.pointer, '/base' + pointer, JSON.stringify(expression));
            return true;
        }, JSON.stringify(expression));
    }
    assert.throws(() => compile({add: [1, 2]}, {expected: 'text'}), /text is expected, found decimal/);
});

const nested = depth => {
    let expression = 1;
    for (let i = 0; i < depth; i++) expression = {neg: expression};
    return expression;
};

test('bounds the size of an expression', async () => {
    const {compile} = await language;
    const parts = size => ({add: Array.from({length: 5}, () => ({add: Array(size).fill(1)}))});
    compile(nested(200));
    assert.throws(() => compile(nested(201)), /200 operators deep/);
    compile(parts(998));
    assert.throws(() => compile(parts(999)), /5000 parts/);
    assert.throws(() => compile({add: Array(1001).fill(1)}), /takes 1 to 1000/);
});

test('bounds the work of a request and the length of a text', async () => {
    const module = await language;
    const rows = Array.from({length: 500}, () => ({x: null}));
    const context = {rows: () => rows, at() { return this; }, item: () => null};
    const loops = module.compile({countRows: ['g', {eq: [{countRows: ['g', {missing: {item: 'x'}}]}, 500]}]});
    assert.throws(() => module.evaluate(loops, context), RangeError);
    const work = {left: 3};
    const sum = module.compile({add: [1, 2]});
    for (let i = 0; i < 3; i++) assert.equal(String(module.evaluate(sum, {work})), '3');
    assert.throws(() => module.evaluate(sum, {work}), RangeError);
    let text = 'x'.repeat(10000);
    for (let i = 0; i < 3; i++) text = {concat: Array(10).fill(text)};
    assert.throws(() => module.evaluate(module.compile(text), {}), RangeError);
});

test('lists what an expression reads without duplicates', async () => {
    const {compile, references} = await language;
    const read = (expression, options) => references(compile(expression, options)).map(({kind, name, field}) => [kind, name, field].filter(part => part !== null).join(' '));
    const expression = {and: [{countRows: ['visits', {gt: [{item: 'weight'}, {item: 'n'}]}]}, {items: ['b', 'c']}, {item: 'b'}]};
    expression.and[0] = {gt: [expression.and[0], {result: 'history', field: 'value'}]};
    assert.throws(() => compile(expression, {scope: scopeOf({...fixtures.types, result: {}})}), /Unknown result/);
    assert.deepEqual(read(expression, {scope: scopeOf(fixtures.types)}), ['group visits', 'column weight', 'item n', 'result history value', 'item b', 'item c']);
    assert.deepEqual(read({each: [{var: 'list'}, {concat: [{var: 'row', field: 'code'}, {fact: 'x'}]}]}), ['var list', 'fact x']);
    assert.deepEqual(read({each: ['visits', {var: 'row', field: 'place'}]}), ['group visits', 'column place']);
});

test('knows that one value is enough for an operator that leaves missing ones out, and that every other operator needs all', async () => {
    const {compile, needs} = await language;
    const names = list => list.map(({name, some, taken, group, needs: inside}) => some ? [taken, ...some.map(each => names(each.needs))] : inside ? {[group]: names(inside)} : name);
    assert.deepEqual(names(needs(compile({add: [{item: 'a'}, {first: [{mul: [{item: 'b'}, {item: 'c'}]}, 5, {first: [{item: 'd'}, {item: 'a'}]}]}, {item: 'a'}]}))),
        ['a', ['first', ['b', 'c'], [], [['first', ['d'], ['a']]]], 'a']);
    assert.deepEqual(names(needs(compile({first: {items: ['a', 'b']}}))), [['first', ['a'], ['b']]]);
    assert.deepEqual(names(needs(compile({sum: {items: ['a', 'b']}}))), [['all', ['a'], ['b']]]);
    assert.deepEqual(names(needs(compile({add: {items: ['a', 'b']}}))), ['a', 'b']);
    assert.deepEqual(names(needs(compile({if: [{answered: [{item: 'a'}]}, {add: [{item: 'b'}, {item: 'c'}]}, {item: 'd'}]}))), [['chosen', ['b', 'c'], ['d']]]);
    assert.deepEqual(names(needs(compile({cases: [[{answered: [{item: 'a'}]}, {item: 'b'}], [{answered: [{item: 'b'}]}, 5], {item: 'c'}]}))), [['chosen', ['b'], [], ['c']]]);
    assert.deepEqual(names(needs(compile({map: [{item: 'a'}, {x: {item: 'b'}, y: '-'}, {item: 'c'}]}))), [['keyed', ['b'], [], ['c'], ['a']]]);
    assert.deepEqual(names(needs(compile({bands: [{item: 'a'}, [[0, {item: 'b'}]], 1]}))), [['keyed', ['b'], [], ['a']]]);
    const selected = {where: ['visits', {eq: [{item: 'place'}, {item: 'a'}]}]};
    assert.deepEqual(names(needs(compile({countRows: [selected, {item: 'seen'}]}))), ['visits']);
    assert.deepEqual(names(needs(compile({max: {each: [selected, {add: [{item: 'weight'}, {item: 'b'}]}]}}))), [['all', ['visits', {visits: ['weight', 'b']}]]]);
});

test('knows which result a condition chooses, and whether it can be decided', async () => {
    const module = await language;
    const context = contextOf(module, fixtures.types, fixtures.contexts[0]);
    assert.ok(fixtures.choices.length > 0);
    for (const {expression, position, isCertain} of fixtures.choices) {
        const [{some, choice}] = module.needs(module.compile(expression));
        const found = module.evaluate({run: choice}, context);
        assert.deepEqual([some[found.position] ? found.position : -1, found.isCertain], [position, isCertain], JSON.stringify(expression));
    }
});

// Without a scope nothing has checked the types, and a rule that is true for every number would refuse nothing.
test('never answers a question about a text for a number', async () => {
    const {compile, evaluate, parseDecimal} = await language;
    const context = {item: () => parseDecimal('12')};
    for (const operator of ['consistsOf', 'contains', 'startsWith']) {
        assert.throws(() => evaluate(compile({[operator]: [{item: 'x'}, '0123456789']}), context), TypeError);
    }
});

test('has values that cannot be changed', async () => {
    const {Decimal, Day, parseDecimal, parseValue, formatValue, equal, compile} = await language;
    const number = parseDecimal('7.50');
    assert.throws(() => { number.units = 1n; }, TypeError);
    assert.equal(String(number), '7.50');
    assert.ok(equal(number, new Decimal(75n, 1)));
    assert.ok(!equal(number, '7.50'));
    assert.ok(equal(parseValue('date', '2026-01-31'), Day.of(2026, 1, 31)));
    assert.equal(parseValue('date', '2026-1-31'), null);
    assert.equal(parseValue('boolean', 'yes'), null);
    assert.equal(formatValue(false), 'false');
    assert.ok(Object.isFrozen(compile(1)) && Object.isFrozen(compile(1).references));
});
