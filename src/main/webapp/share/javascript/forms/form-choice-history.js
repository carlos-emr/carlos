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
 * Legacy full-form posts omit unchecked controls, including in timed FormData snapshots.
 * A stored choice with no control must survive. Name only the choices cleared since opening.
 * Both save paths compare to the original revision until the page actually reloads.
 */
function bindFormChoiceHistory(form, warning) {
    form.addEventListener('formdata', event => {
        const cleared = Array.from(form.elements)
            .filter(field => ['radio', 'checkbox'].includes(field.type) && field.name
                && !field.disabled && field.defaultChecked && !field.checked)
            .map(field => field.name);
        event.formData.set('__clearedChoices', cleared.join(' '));
    });

    // The legacy Boolean writer cannot copy non-binary codes. Keep the other answers
    // readable and the report accessible. The server independently refuses the write.
    if (!warning) return;
    const invalid = new Set(warning.dataset.fields.split(' '));
    for (const field of form.elements) {
        if (field.name && invalid.has(field.name)) {
            field.setAttribute('aria-invalid', 'true');
            field.setAttribute('aria-describedby', warning.id);
            field.style.outline = '2px solid currentColor';
        }
        if (['text', 'textarea'].includes(field.type)) field.readOnly = true;
        if (['checkbox', 'radio', 'select-one', 'select-multiple'].includes(field.type)
                || field.getAttribute('onclick')?.includes('onSave')) {
            field.disabled = true;
        }
    }
}
