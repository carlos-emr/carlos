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

// Closed, typed JSON Logic profile shared with the server. All branches are
// validated once, even those that cannot be reached for the current record.
// Expressions have no object traversal, side effects or executable strings.
const NativeRules = (() => {
    const fail = () => {throw new Error('Invalid form completion rule');};
    const object = value => value !== null && typeof value === 'object' && !Array.isArray(value);
    const variable = /^fields\.([A-Za-z0-9][A-Za-z0-9_-]{0,127})$/;
    const flag = field => ['checkbox', 'radio'].includes(field.type);
    const actions = new Set(['save', 'saveExit', 'nextPage']);

    function compile(document, fields) {
        if (!object(document) || Object.keys(document).length !== 3 || document.format !== 1 ||
                document.language !== 'json-logic' || !Object.hasOwn(document, 'completionWhen')) fail();
        let nodes = 0;
        function readVariable(args) {
            if (args === 'action') return {type: 'string', evaluate: action => action};
            if (typeof args !== 'string') fail();
            const key = variable.exec(args)?.[1];
            if (!key || !fields.has(key)) fail();
            const type = flag(fields.get(key)) ? 'boolean' : 'string';
            return {type, evaluate: (_, read) => {
                const value = read(key) ?? (type === 'boolean' ? false : '');
                if (typeof value !== type) fail();
                return value;
            }};
        }
        function parse(node, depth) {
            if (++nodes > 128 || depth > 12) fail();
            if (typeof node === 'boolean' || (typeof node === 'string' && node.length <= 256))
                return {type: typeof node, evaluate: () => node};
            if (!object(node) || Object.keys(node).length !== 1) fail();
            const [[operator, args]] = Object.entries(node);
            if (operator === 'var') return readVariable(args);
            if (!Array.isArray(args) || args.length > 32) fail();
            const terms = args.map(arg => parse(arg, depth + 1));
            return operation(operator, terms);
        }
        function operation(operator, terms) {
            const bool = evaluate => ({type: 'boolean', evaluate});
            if (operator === '===' || operator === '!==') {
                if (terms.length !== 2 || terms[0].type !== terms[1].type) fail();
                return bool((action, read) => {
                    const equal = terms[0].evaluate(action, read) === terms[1].evaluate(action, read);
                    return operator === '===' ? equal : !equal;
                });
            }
            if (!terms.every(term => term.type === 'boolean')) fail();
            switch (operator) {
                case '!':
                    if (terms.length !== 1) fail();
                    return bool((action, read) => !terms[0].evaluate(action, read));
                case 'and':
                    if (terms.length < 2) fail();
                    return bool((action, read) => terms.every(term => term.evaluate(action, read)));
                case 'or':
                    if (terms.length < 2) fail();
                    return bool((action, read) => terms.some(term => term.evaluate(action, read)));
                case 'if':
                    if (terms.length !== 3) fail();
                    return bool((action, read) => terms[terms[0].evaluate(action, read) ? 1 : 2].evaluate(action, read));
                default: fail();
            }
        }
        const rule = parse(document.completionWhen, 1);
        if (rule.type !== 'boolean') fail();
        return (action, read) => {
            if (!actions.has(action) || typeof read !== 'function') fail();
            return rule.evaluate(action, read);
        };
    }
    return Object.freeze({compile});
})();
if (typeof module !== 'undefined') module.exports = NativeRules;
