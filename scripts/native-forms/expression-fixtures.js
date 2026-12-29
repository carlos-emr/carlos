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
 * Scope and context for the shared expression fixtures (src/test/resources/native-forms/expressions.json) and for the
 * corpus that expression-differential.js writes. The Java twin is ExpressionFixtures.
 */
const {readFileSync} = require('node:fs');
const {join} = require('node:path');

const root = join(__dirname, '../..');
const load = name => JSON.parse(readFileSync(join(root, 'src/test/resources/native-forms', name), 'utf8'));
const language = import(join(root, 'src/main/webapp/js/native-form/expression.js'));

/** Types of all names. An object of types stands for rows with these fields. */
function scopeOf(types) {
    const named = (kind, name, field) => {
        const type = types[kind]?.[name];
        if (typeof type !== 'object') return field === null ? type : null;
        return field === null ? 'rows' : type[field];
    };
    return {
        item: name => types.item?.[name],
        column(name) {
            const type = Object.values(types.group ?? {}).find(group => Object.hasOwn(group, name))?.[name];
            return type && type + '[]';
        },
        fact: name => types.fact?.[name],
        derived: name => types.derived?.[name],
        parameter: name => types.parameter?.[name],
        result: (name, field) => named('result', name, field),
        variable: (name, field) => named('variable', name, field),
        release: () => types.release,
        isGroup: name => Object.hasOwn(types.group ?? {}, name),
        inside: name => ({...scopeOf(types), item: key => types.group[name][key] ?? types.item?.[key]})
    };
}

/** Context with the given canonical texts. */
function contextOf({parseValue}, types, given) {
    const parse = (type, value) => {
        if (typeof type === 'object') return Array.isArray(value) ? value.map(row => parseRow(type, row)) : value && parseRow(type, value);
        return Array.isArray(value) ? value.map(entry => parseValue(type.slice(0, -2), entry)) : parseValue(type, value);
    };
    const parseRow = (type, row) => Object.fromEntries(Object.entries(type).map(([field, of]) => [field, parse(of, row[field])]));
    const values = (kind, of = kind) => Object.fromEntries(Object.entries(types[of] ?? {}).map(([name, type]) => [name, parse(type, given[kind]?.[name])]));
    const all = {...values('fact'), ...values('derived')};
    const [item, stored, parameter, variable, result, group] =
        [values('item'), values('stored', 'item'), values('parameter'), values('variable'), values('result'), values('group')];
    const dates = {created: 'date', edited: 'date', isNew: 'boolean', isReadOnly: 'boolean', isLatest: 'boolean'};
    return {
        item: name => item[name],
        column: name => Object.values(group).find((rows, i) => Object.hasOwn(Object.values(types.group)[i], name)).map(row => row[name]),
        written: name => given.written?.[name] ?? null,
        stored: name => stored[name],
        fact: name => all[name],
        derived: name => all[name],
        parameter: name => parameter[name],
        variable: name => variable[name],
        result: name => result[name],
        record: name => name === 'firstRelease' ? given.record?.[name] ?? null : parseValue(dates[name] ?? 'text', given.record?.[name]),
        submission: () => given.submission,
        rows: name => group[name],
        at(row) {
            return {...this, item: name => Object.hasOwn(row, name) ? row[name] : this.item(name)};
        },
        zone: given.zone ?? 'America/Toronto',
        locale: given.locale ?? 'en'
    };
}

/** Canonical form of a value as the fixtures write it, or the word that stands for an exceeded limit. */
function outcome({evaluate, formatValue}, compiled, context) {
    let value;
    try {
        value = evaluate(compiled, context);
    } catch (error) {
        if (error instanceof RangeError) return {limit: true};
        throw error;
    }
    return {expected: Array.isArray(value) ? value.map(formatValue) : formatValue(value)};
}

/** As outcome, or the position at which the expression is refused. */
function attempt(module, expression, scope, context) {
    try {
        return outcome(module, module.compile(expression, {scope}), context);
    } catch (error) {
        if (error instanceof module.ExpressionError) return {refused: error.pointer};
        throw error;
    }
}

module.exports = {load, language, scopeOf, contextOf, outcome, attempt};
