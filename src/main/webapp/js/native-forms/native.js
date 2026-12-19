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

// The host authorizes the route, definition digest, record, patient and operation.
// These checks provide immediate feedback. The server validates again before append.
(() => {
    const form = document.getElementById('native-form');
    const status = document.getElementById('status');
    let sending = false;
    let permitted = false;
    function stop(message) {
        status.hidden = false;
        status.textContent = message;
        permitted = false;
        form.inert = true;
    }
    form.addEventListener('submit', event => {
        if (!permitted || sending) {
            event.preventDefault();
            return;
        }
        permitted = false;
        sending = true;
        queueMicrotask(() => {
            if (event.defaultPrevented) {
                sending = false;
                status.hidden = false;
                status.textContent = 'Submission cancelled. Your changes have not been saved.';
            }
        });
    });
    function decimal(value, field) {
        if (field.integerDigits === undefined) {
            return /^[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)$/.test(value.trim())
                && Number.isFinite(Number(value));
        }
        const parts = value.split('.');
        return parts.length === 2 && parts[0].length <= field.integerDigits
            && parts[1].length === field.scale && parts.every(part => /^[0-9]+$/.test(part));
    }
    try {
        const data = JSON.parse(document.getElementById('structured-data').dataset.payload);
        const model = {...Definition.load(data.definition), context: data.context};
        const {record, readOnly} = data;
        if (typeof readOnly !== 'boolean' || model.historicalOnly || !record
                || !model.definition.actions) {
            throw new Error('Unsupported form');
        }
        // Only the approved text and checkbox workflow uses this native POST adapter.
        for (const [key, field] of model.fields) {
            const actual = record[key];
            const flag = field.type === 'checkbox';
            if ((!flag && field.type !== 'text') || (!flag && field.valueType && field.valueType !== 'decimal')
                    || (actual != null && typeof actual !== (flag ? 'boolean' : 'string'))) {
                throw new Error('Unexpected binding');
            }
        }
        const view = new FormView(model, {change: () => {}, action: dispatch});
        const read = key => view.read(key);
        function validate() {
            for (const [key, field] of model.fields) {
                const value = read(key);
                if (field.type === 'checkbox') {
                    continue;
                }
                const changed = form.elements.namedItem('formId').value === '0' || value !== (record[key] ?? '');
                if (changed && ((field.required && !value.trim())
                        || (value && field.valueType === 'decimal' && !decimal(value, field))
                        || (field.maxlength && value.length > field.maxlength))) {
                    window.alert(field.invalidMessage || 'Check the value you entered.');
                    view.focus(key);
                    return false;
                }
            }
            for (const members of model.groups.values()) {
                const chosen = members.filter(read);
                if (chosen.length > 1 && members.some(key => read(key) !== (record[key] === true))) {
                    window.alert('Please select one item only for each question');
                    view.focus(chosen[0]);
                    return false;
                }
            }
            const incomplete = !Definition.complete(model, Object.fromEntries(
                [...model.fields.keys()].map(key => [key, read(key)])));
            if (incomplete && !window.confirm('You have not filled in all the question(s). Are you sure you want to continue?')) {
                return false;
            }
            form.elements.namedItem('confirmedIncomplete').value = incomplete ? 'true' : '';
            return true;
        }
        function dispatch(action) {
            if (sending || !model.definition.actions.includes(action)) return;
            if (action === 'browserPrint') return window.print();
            if (action === 'exit') {
                if (window.confirm('Are you sure you wish to exit without saving your changes?')) window.close();
                return;
            }
            if (readOnly || !['save', 'saveExit'].includes(action) || !validate()) return;
            const exit = action === 'saveExit';
            if (!window.confirm(exit ? 'Are you sure you wish to save and close this window?'
                : 'Are you sure you want to save this form?')) return;
            form.elements.namedItem('submit').value = exit ? 'exit' : 'save';
            permitted = true;
            try {
                form.requestSubmit();
            } finally {
                permitted = false;
            }
        }
        view.build(readOnly);
        view.refresh(record);
        const warnings = Object.entries(data.issues ?? {}).filter(([, code]) => code !== 'null').map(([key, code]) => {
            if (!model.fields.has(key)) throw new Error('Unknown historical binding');
            const flag = model.fields.get(key).type === 'checkbox';
            if (code === 'conflict') return {keys: [key], reason: 'Conflicting stored selections', editable: true};
            return {keys: [key], reason: flag
                ? 'Unrecognized stored selection. Verify the original answer before replacing it'
                : 'Stored text requires review (' + code + ')', editable: true};
        });
        // Keep controls in the submission so an unchanged answer can be carried forward.
        view.warnings(warnings, new Set(warnings.map(issue => issue.keys[0])));
        if (readOnly) {
            for (const input of view.inputs.values()) {
                if (input.type === 'checkbox') input.disabled = true;
                else input.readOnly = true;
            }
        }
        form.addEventListener('keydown', event => {
            if (event.key === 'Enter' && !event.isComposing && event.target.type === 'text') {
                event.preventDefault();
                dispatch('save');
            }
        });
        window.addEventListener('beforeprint', () => view.beforePrint());
        window.addEventListener('afterprint', () => view.afterPrint());
        window.addEventListener('pageshow', event => {
            if (event.persisted) stop('This form was restored from history. Reopen it from the chart before editing.');
        });
        form.inert = false;
        status.hidden = true;
    } catch {
        stop('This form could not be loaded. No changes were saved. Reopen it from the chart or contact support.');
    }
})();
