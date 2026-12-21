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

/**
 * Only a host controller may register a component. Neither packages nor chart data
 * can resolve code, select a network location, or supply markup.
 */
const SpecializedViews = (() => {
    const components = new Map();

    function register(family, render) {
        if (!family || components.has(family) || typeof render !== 'function') {
            throw new Error('Duplicate or invalid form component');
        }
        components.set(family, render);
    }

    function showWarnings(context, issues) {
        // Unanswered legacy values are expected. Keep them distinct from a conflicting or
        // unrecognized answer and leave all untouched database values intact.
        const messages = new Set();
        for (const [key, issue] of Object.entries(issues ?? {})) {
            if (issue === 'null') continue;
            const label = context.accessibleNames?.[key] ?? key;
            if (issue === 'conflict') messages.add(label + ' has conflicting choices.');
            else if (issue === 'unrecognized') messages.add(label + ' has an unrecognized saved value.');
            else messages.add(issue);
        }
        if (messages.size) {
            const warnings = document.getElementById('warnings');
            warnings.textContent = 'Some stored answers require review. ' + [...messages].join(' ');
            warnings.hidden = false;
        }
    }
    async function mount() {
        const form = document.getElementById('native-form');
        const status = document.getElementById('status');
        const sheet = document.getElementById('sheet');
        let ready = false;
        form.addEventListener('submit', event => {
            if (!ready || form.inert) event.preventDefault();
        });
        try {
            const payload = JSON.parse(document.getElementById('structured-data').dataset.payload);
            const {context, record, definition, readOnly, images, banner, issues} = payload;
            const render = components.get(context.component);
            const model = {...Definition.load(definition), context, images, banner};
            if (!render || !record || model.historicalOnly || !definition.actions || typeof readOnly !== 'boolean' ||
                    !Array.isArray(context.controller.operations) || !Array.isArray(context.controller.readOnly)) {
                throw new Error('Unsupported clinical form');
            }
            for (const [name, field] of model.fields) {
                const flag = ['checkbox', 'radio'].includes(field.type);
                if (record[name] != null && typeof record[name] !== (flag ? 'boolean' : 'string')) {
                    throw new Error('Invalid recorded answer');
                }
            }
            showWarnings(context, issues);
            status.hidden = true;
            await render({form, model, definition, context, record, readOnly, sheet, status, issues, images, banner});
            if (!sheet.childElementCount) throw new Error('Missing clinical screen');
            ready = true;
            form.inert = false;
        } catch {
            form.inert = true;
            status.textContent = 'This form could not be loaded. Reopen it or contact support. No changes have been saved.';
            status.classList.replace('alert-info', 'alert-danger');
            status.hidden = false;
        }
    }

    document.addEventListener('DOMContentLoaded', mount, {once: true});
    return Object.freeze({register});
})();

// The controller owns the route and the completion action. Keep the original
// editor mounted until the response identifies the exact submitted visit.
class NativeWorksheetSave {
    static async send(form, context, action) {
        const endpoint = NativeTools.local(form.getAttribute('action'));
        const params = new URLSearchParams();
        for (const [key, value] of new FormData(form)) {
            if (typeof value !== 'string') throw new Error('Unexpected worksheet part');
            params.append(key, value.replaceAll(/\r\n?|\n/g, '\r\n'));
        }
        const expected = {demographic_no: context.patient, formId: context.source, submit: action};
        for (const [key, value] of Object.entries(expected)) {
            const values = params.getAll(key);
            if (values.length !== 1 || values[0] !== String(value)) throw new Error('Changed worksheet binding');
        }
        const response = await NativeTools.request(endpoint, params, {manual: true});
        if (response.responseURL !== new URL(endpoint, location.origin).href)
            throw new Error('Unexpected worksheet response location');
        if (![200, 422].includes(response.status)) return {warning: NativeManualSave.failure(response)};
        return this.read(response, context, action);
    }
    static read(response, context, action) {
        const type = response.getResponseHeader('Content-Type') ?? '';
        if (type.split(';')[0].trim().toLowerCase() !== 'application/json')
            throw new Error('Missing worksheet receipt');
        const result = JSON.parse(response.responseText);
        if (result?.patient !== context.patient || result.source !== context.source || result.action !== action ||
                !Number.isSafeInteger(result.patient) || result.patient <= 0 || !Number.isSafeInteger(result.source))
            throw new Error('Unexpected worksheet identity');
        if (response.status === 422) {
            if (!Array.isArray(result.errors) || !result.errors.length ||
                    result.errors.some(value => typeof value !== 'string' || !value.trim()) ||
                    Object.hasOwn(result, 'formId') || Object.hasOwn(result, 'reference'))
                throw new Error('Invalid worksheet validation result');
            return {errors: result.errors};
        }
        const {formId} = result;
        if (!Number.isSafeInteger(formId) || formId <= 0 || formId > 2147483647 || formId === result.source ||
                Object.hasOwn(result, 'errors') || Object.hasOwn(result, 'redirect'))
            throw new Error('Unexpected saved worksheet revision');
        return {receipt: result};
    }
    static laterAnswers(status, edits) {
        const list = document.createElement('dl');
        for (const {label, value} of edits) {
            const title = document.createElement('dt');
            const answer = document.createElement('dd');
            const text = document.createElement('pre');
            title.textContent = label;
            text.className = 'text-break';
            text.textContent = value;
            answer.append(text);
            list.append(title, answer);
        }
        status.append(list);
    }
}
