#!/usr/bin/env node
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

/*
 * Compares the browser and the server half of the expression language on generated input. Not part of the normal tests,
 * which run a small corpus that this script wrote.
 *
 *   node scripts/native-forms/expression-differential.js --count 5000 --seed 7 --grid --out /tmp/corpus.json
 *   EXPRESSION_CORPUS=/tmp/corpus.json mvn test -Dtest=ExpressionFixtureUnitTest
 *
 * The first command writes random expressions, nine out of ten well typed, with the results of the browser module, the second one
 * evaluates them in Java. --grid adds real powers with negative exponents over 138,600 combinations, rounded and
 * unrounded, and compares the rounded result with Math.pow. To renew the corpus of the normal tests:
 *
 *   node scripts/native-forms/expression-differential.js --count 300 --seed 1 --out src/test/resources/native-forms/expression-corpus.json
 */
const assert = require('node:assert/strict');
const {writeFileSync} = require('node:fs');
const {parseArgs} = require('node:util');
const {language, scopeOf, contextOf, outcome, attempt} = require('./expression-fixtures.js');

const {values: options} = parseArgs({options: {
    count: {type: 'string', default: '5000'}, seed: {type: 'string', default: '1'}, grid: {type: 'boolean', default: false}, out: {type: 'string'}
}});

/** Mulberry32: small, seeded and good enough to pick examples. */
let state = Number(options.seed);
function random() {
    state = state + 0x6D2B79F5 | 0;
    let t = Math.imul(state ^ state >>> 15, 1 | state);
    t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t;
    return ((t ^ t >>> 14) >>> 0) / 4294967296;
}
const below = n => Math.floor(random() * n);
const pick = list => list[below(list.length)];
const chance = p => random() < p;
const several = (least, most, make) => Array.from({length: least + below(most - least + 1)}, make);

const PLAIN = ['decimal', 'text', 'boolean', 'date'];
const NUMBERS = ['0', '1', '-1', '2', '3', '7', '10', '28', '64', '280', '366', '1000', '-3', '0.5', '-0.5', '2.5', '2.50', '-2.5', '0.1', '1.005', '99.995',
    '-7.25', '0.000001', '1234.5678', '999999999999999', '-0.045', '88.4', '-1.154', '12345678901234567890.123456789', '0.0000000000000000000000000000123'];
const TEXTS = ['', 'a', 'Abc', ' x ', '120/80', '12.5kg', '007', '-4.50', '1e3', 'é\u{1F600}b', '2026-01-31', '31/1/2026', '02/03/2026', '0930', '9:30', '23:59:10',
    'one\ntwo\r\n\nthree', 'Yes', 'NO', 'ß', 'a,b,,c', '\u00a0 y', 'aaa'];
const DATES = ['2026-01-31', '2024-02-29', '1900-02-28', '2000-12-31', '2026-03-08', '2026-11-01', '2026-03-07', '0001-01-01', '9999-12-31', '1980-07-15'];
const pools = {decimal: NUMBERS, text: TEXTS, boolean: ['true', 'false'], date: DATES};
const LITERALS = {
    digits: () => below(6), size: () => 1 + below(6), character: () => pick(['0', ' ', '\u{1F600}']), order: () => pick(['year-first', 'day-first', 'month-first']),
    unit: () => pick(['years', 'months', 'weeks', 'days']), pattern: () => pick(['yyyy-MM-dd', 'd MMM yy', 'MMMM', 'M/d/yyyy', 'dd', 'yyyyMMdd']),
    language: () => pick(['en', 'fr', 'es', 'pl', 'pt'])
};
/** What the generator can write as an argument: values, literals, the type of another argument, and what single operators need. */
const ARGUMENTS = new Set([...PLAIN, ...Object.keys(LITERALS), 'T', 'O', 'any', 'table', 'group', 'rows']);
const typeOf = parameter => parameter.replace(/[+?]|\[\]/g, '');

const byType = prefix => Object.fromEntries(PLAIN.flatMap(type => [1, 2, 3].map(i => [prefix + type + i, type])));
const TYPES = {
    item: byType('i_'), fact: {...byType('f_'), f_list: 'text[]', f_numbers: 'decimal[]'}, derived: byType('d_'), parameter: {p_text: 'text', p_number: 'decimal'},
    variable: {v_text: 'text', v_date: 'date', v_row: byType('c_'), v_rows: byType('c_')}, result: {r_rows: byType('c_')}, group: {g_first: byType('q_'), g_second: byType('h_')}
};

const canonical = (type, missing = 0.2) => chance(missing) ? null : pick(pools[type]);
const fill = types => Object.fromEntries(Object.entries(types).map(([name, type]) =>
    [name, type.endsWith('[]') ? several(0, 4, () => canonical(type.slice(0, -2))) : canonical(type)]));
const rows = types => several(0, 4, () => fill(types));
const makeContext = () => ({
    item: fill(TYPES.item), stored: fill(TYPES.item), fact: fill(TYPES.fact), derived: fill(TYPES.derived), parameter: fill(TYPES.parameter),
    variable: {v_text: canonical('text'), v_date: canonical('date'), v_row: fill(TYPES.variable.v_row), v_rows: rows(TYPES.variable.v_rows)},
    result: {r_rows: rows(TYPES.result.r_rows)}, group: {g_first: rows(TYPES.group.g_first), g_second: rows(TYPES.group.g_second)},
    record: {isNew: 'true', isLatest: 'false', created: '2026-01-02', author: 'FAKE-Author', id: '12'}, submission: chance(0.5) ? 'sign' : null,
    zone: pick(['America/Toronto', 'America/Vancouver', 'America/St_Johns', 'America/Regina']), locale: pick(['en', 'fr-CA', 'pl'])
});

/** Writes expressions of a wanted type. site lists the names of the loops around it: {items, fields}. */
class Generator {
    constructor(operators) {
        this.operators = Object.entries(operators).map(([name, signature]) => {
            const [given, result] = signature.split(' -> ');
            const parameters = given.split(', ');
            const unknown = parameters.map(typeOf).find(type => !ARGUMENTS.has(type));
            if (unknown) throw new Error('The operator "' + name + '" takes a "' + unknown + '", and LITERALS has no example of one');
            return {name, result, parameters};
        });
        this.used = new Set();
        /** Mixes types up, to compare what is refused and where. */
        this.careless = false;
    }

    expression(type, depth, site) {
        if (this.careless && chance(0.05)) return chance(0.3) ? this.list(type, depth, site) : this.expression(pick(PLAIN), depth, chance(0.5) ? site : {});
        if (depth <= 0 || chance(0.15)) return this.leaf(type, site);
        const operator = pick(this.operators.filter(({name, result}) => result === type || result === 'T' || (result === 'O' && type !== 'boolean') ||
            (name === 'and' && type === 'boolean')));
        this.used.add(operator.name);
        return {[operator.name]: this.arguments(operator, type, depth - 1, site)};
    }

    leaf(type, site) {
        const kinds = ['literal', 'item', 'stored', 'fact', 'derived', ...(site.items ? ['row', 'row', 'row'] : []), ...(site.fields ? ['field', 'field', 'field'] : [])];
        const name = letter => letter + type + (1 + below(3));
        switch (pick(kinds)) {
            case 'item': return {item: name('i_')};
            case 'stored': return {stored: name('i_')};
            case 'fact': return {fact: name('f_')};
            case 'derived': return type === 'text' && chance(0.3) ? pick([{var: 'v_text'}, {parameter: 'p_text'}, {record: 'id'}, {submission: true}]) : {derived: name('d_')};
            case 'row': return {item: name(site.items)};
            case 'field': return {var: 'row', field: name(site.fields)};
            default: return this.literal(type);
        }
    }

    literal(type) {
        const text = pick(pools[type]);
        switch (type) {
            case 'decimal': return text.replace(/^0\.0+|\D/g, '').length > 15 || text.length > 17 ? 1.25 : Number(text);
            case 'boolean': return text === 'true';
            case 'date': return {toDate: [text, 'year-first']};
            default: return text;
        }
    }

    list(type, depth, site) {
        const letters = {item: 'i_', column: pick(['q_', 'h_'])};
        const choices = [
            () => ({items: several(1, 4, () => letters.item + type + (1 + below(3)))}),
            () => ({column: letters.column + type + (1 + below(3))}),
            () => {
                const [source, inner] = this.rows(depth - 1, site);
                this.used.add('each');
                return {each: [source, this.expression(type, depth - 1, inner)]};
            }
        ];
        if (type === 'text') choices.push(() => ({split: [this.expression('text', depth - 1, site), pick(['/', ',', ' ', 'a'])]}),
            () => ({lines: this.expression('text', depth - 1, site)}), () => ({fact: 'f_list'}));
        if (type === 'decimal') choices.push(() => ({fact: 'f_numbers'}));
        const result = pick(choices)();
        this.used.add(Object.keys(result)[0]);
        return result;
    }

    /** Rows, and the names that an expression over them can use. */
    rows(depth, site) {
        const group = pick(['g_first', 'g_second']);
        const [source, inner] = pick([
            [group, {...site, items: group === 'g_first' ? 'q_' : 'h_', fields: group === 'g_first' ? 'q_' : 'h_'}],
            [{rows: group}, {...site, items: group === 'g_first' ? 'q_' : 'h_', fields: group === 'g_first' ? 'q_' : 'h_'}],
            [{result: 'r_rows'}, {...site, fields: 'c_'}], [{var: 'v_rows'}, {...site, fields: 'c_'}]]);
        if (typeof source === 'object' && source.rows) this.used.add('rows');
        if (depth <= 0 || chance(0.6)) return [source, inner];
        this.used.add('where');
        return [{where: [source, this.expression('boolean', depth - 1, inner)]}, inner];
    }

    arguments({name, parameters}, type, depth, site) {
        const make = wanted => chance(0.03) ? null : this.expression(wanted, depth, site);
        const bound = pick(PLAIN);
        switch (name) {
            case 'countRows': {
                const [source, inner] = this.rows(depth, site);
                return chance(0.3) ? [source] : [source, this.expression('boolean', depth, inner)];
            }
            case 'in': return [this.expression(bound, depth, site), bound === 'date' || chance(0.5) ? this.list(bound, depth, site) : several(1, 4, () => this.literal(bound))];
            case 'map': {
                const code = pick(['text', 'boolean', 'decimal']);
                const codes = code === 'text' ? TEXTS : code === 'boolean' ? ['true', 'false'] : ['0', '1', '2.5', '-1', '7', '280'];
                const table = Object.fromEntries(several(1, 4, () => [pick(codes), make(type)]));
                return [this.expression(code, depth, site), table, ...(chance(0.5) ? [make(type)] : [])];
            }
            case 'bands': {
                const minimums = [...new Set(several(1, 4, () => pick([-5, -0.5, 0, 1, 2.5, 7, 100])))].sort((a, b) => a - b);
                return [this.expression('decimal', depth, site), minimums.map(minimum => [minimum, make(type)]), ...(chance(0.5) ? [make(type)] : [])];
            }
            case 'cases': return [...several(1, 3, () => [this.expression('boolean', depth, site), make(type)]), ...(chance(0.5) ? [make(type)] : [])];
        }
        const compares = ['eq', 'ne', 'lt', 'le', 'gt', 'ge'].includes(name);
        const generic = parameter => compares ? parameter.startsWith('O') && bound === 'boolean' ? 'decimal' : bound : type;
        return parameters.flatMap(parameter => {
            const wanted = typeOf(parameter);
            if (LITERALS[wanted]) return parameter.endsWith('?') && chance(0.5) ? [] : [LITERALS[wanted]()];
            const of = wanted === 'T' || wanted === 'O' ? generic(parameter) : wanted;
            const one = () => compares ? this.expression(of, depth, site) : make(of === 'any' ? pick(PLAIN) : of);
            if (parameter.endsWith('?')) return chance(0.5) ? [one()] : [];
            if (parameter.endsWith('[]')) return [this.list(of, depth, site)];
            if (!parameter.endsWith('+')) return [one()];
            return several(1, 4, () => chance(0.3) ? this.list(of === 'any' ? pick(PLAIN) : of, depth, site) : one());
        });
    }
}

/** Real powers over every whole first value, age and factor that one clinical estimate accepts. */
function grid(module) {
    const product = {mul: [186, {pow: [{div: [{item: 'first'}, 88.4]}, -1.154]}, {pow: [{item: 'second'}, -0.203]}, {item: 'factor'}]};
    const expression = {join: [' ', {text: {round: [{min2: [product, 90]}, 0]}}, {text: product}]};
    const types = {first: 'decimal', second: 'decimal', factor: 'decimal'};
    const compiled = module.compile(expression, {scope: scopeOf({item: types})});
    const vectors = [];
    let different = 0;
    for (const factor of ['0.742', '1']) for (let second = 17; second <= 86; second++) for (let first = 10; first <= 999; first++) {
        const answers = {first: String(first), second: String(second), factor};
        const {expected} = outcome(module, compiled, contextOf(module, {item: types}, {item: answers}));
        vectors.push({answers, expected});
        const binary = Math.round(Math.min(186 * (first / 88.4) ** -1.154 * second ** -0.203 * Number(factor), 90));
        if (expected.split(' ')[0] !== String(binary)) different++;
    }
    console.log(vectors.length + ' powers, ' + different + ' rounded results differ from Math.pow');
    return {name: 'real powers', types, expression, vectors};
}

async function main() {
    const module = await language;
    const generator = new Generator(module.operators());
    const scope = scopeOf(TYPES);
    const contexts = several(12, 12, makeContext);
    const prepared = contexts.map(context => contextOf(module, TYPES, context));
    const vectors = Array.from({length: Number(options.count)}, () => {
        generator.careless = chance(0.1);
        const expression = chance(0.1) ? generator.list(pick(PLAIN), 3, {}) : generator.expression(pick(PLAIN), 1 + below(5), {});
        const context = below(contexts.length);
        const result = attempt(module, expression, scope, prepared[context]);
        // A page compiles without the types of the names and must get the same value.
        if (!('refused' in result)) assert.deepEqual(attempt(module, expression, null, prepared[context]), result, JSON.stringify(expression));
        return {expression, context, ...result};
    });
    const missing = vectors.filter(({expected}) => expected === null).length;
    const refused = vectors.filter(vector => 'refused' in vector).length;
    const unused = Object.keys(module.operators()).filter(name => !generator.used.has(name));
    console.log(vectors.length + ' expressions, ' + missing + ' missing results, ' + refused + ' refused, operators not used: ' + (unused.join(', ') || 'none'));
    const head = {about: 'Written by scripts/native-forms/expression-differential.js; expected values are those of the browser module.', types: TYPES};
    const lines = (name, entries) => JSON.stringify(name) + ': [\n' + entries.map(entry => JSON.stringify(entry)).join(',\n') + '\n]';
    if (options.out) writeFileSync(options.out, JSON.stringify(head).slice(0, -1) + ',\n' + lines('contexts', contexts) + ',\n' + lines('vectors', vectors) + ',\n' +
        lines('calculations', options.grid ? [grid(module)] : []) + '}\n');
}

main();
