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

const FORM_CHOICE_HINT = 'NotDiscussed';

function isFormChoiceHint(field) {
    return field?.type === 'radio' && field.name.endsWith(FORM_CHOICE_HINT);
}

// Some historic DOM IDs use a different group name. Storage follows the posted name.
function showFormChoiceHint(field, unanswered) {
    return isFormChoiceHint(field) && !unanswered.has(field.name.slice(0, -FORM_CHOICE_HINT.length));
}

/**
 * Legacy full-form posts omit unchecked controls, including in timed FormData snapshots.
 * A stored choice with no control must survive. Name only deliberate clears.
 * Compare with the opening values until this editor receives an acknowledged revision.
 */
function bindFormChoiceHistory(form, warning, onConfirmHint) {
    const revision = form.elements.namedItem('formId');
    let saved = Number(revision?.value) > 0;
    let acknowledged;
    const recorded = field => acknowledged?.has(field.name) ?? field.defaultChecked;
    const selected = new Set();
    form.addEventListener('click', ({target}) => {
        if (!isFormChoiceHint(target) || !target.checked || selected.has(target.name)) return;
        selected.add(target.name);
        // Clicking an already checked hint fires neither input nor change.
        if (saved && !recorded(target)) onConfirmHint?.();
    });
    form.addEventListener('formdata', event => {
        const fields = Array.from(form.elements);
        if (saved) {
            for (const field of fields) {
                if (isFormChoiceHint(field) && !recorded(field) && !selected.has(field.name)) {
                    event.formData.delete(field.name);
                }
            }
        }
        const cleared = fields
            .filter(field => ['radio', 'checkbox'].includes(field.type) && field.name
                && !field.disabled && recorded(field) && !field.checked)
            .map(field => field.name);
        // An earlier handler sent the clears but also posted unconfirmed display defaults.
        event.formData.set('__choiceHistoryVersion', '2');
        event.formData.set('__clearedChoices', cleared.join(' '));
    });

    if (!warning) {
        // Only an editor with a timer consumes this hook. Snapshot the filtered submission
        // now, so an edit made during the request survives the acknowledgement.
        return data => {
            const sent = new Set(data.keys());
            for (const field of form.elements) {
                if (field.disabled && recorded(field)) sent.add(field.name);
            }
            return id => {
                revision.value = String(id);
                const legacyId = form.elements.namedItem('ID');
                if (legacyId) legacyId.value = revision.value;
                acknowledged = sent;
                saved = true;
            };
        };
    }
    // The legacy Boolean writer cannot copy non-binary codes. Keep the other answers
    // readable and the report accessible. The server independently refuses the write.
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
