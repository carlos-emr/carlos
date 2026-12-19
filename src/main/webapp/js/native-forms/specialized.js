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
