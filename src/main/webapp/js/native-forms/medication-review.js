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

/** Medication reconciliation table. Layout, prompts and control definitions come from the questionnaire. */
SpecializedViews.register('native-medication-review', ({form, definition, context, record, readOnly, sheet, status}) => {
    const review = context.medication;
    const {labels, sections, columns, maximumReported} = review.layout;
    if (!Array.isArray(review.rows) || !Array.isArray(review.warnings) || !Array.isArray(sections) ||
        !Array.isArray(columns) || maximumReported !== 256 || readOnly !== (context.source > 0) ||
        (!readOnly && !review.submission)) throw new Error('Incomplete medication review');
    const warnings = new Set(review.warnings);
    const messages = new Map(Object.entries(labels).map(([name, pointer]) => {
        const text = pointer.split('/').slice(1).reduce((node, key) => node[key], definition);
        if (typeof text !== 'string' || !text.trim()) throw new Error('Invalid medication caption');
        return [name, text];
    }));
    function label(key, ...values) {
        const text = messages.get(key);
        if (!text) throw new Error('Missing medication caption');
        return text.replace(/\{([01])\}/g, (_, i) => values[Number(i)] ?? '');
    }
    function add(parent, tag, text, attributes) {
        const node = document.createElement(tag);
        if (text != null) node.textContent = text;
        if (attributes) Object.assign(node, attributes);
        parent.append(node);
        return node;
    }
    function hidden(parent, name, value) {
        return add(parent, 'input', null, {type: 'hidden', name, value: value ?? ''});
    }
    function action(parent, method, caption) {
        if (!(readOnly ? context.controller.readOnly : context.controller.operations).includes(method)) {
            throw new Error('Unsupported operation');
        }
        return add(parent, 'button', label(caption), {type: 'submit', name: 'method', value: method});
    }
    function textArea(parent, name, value) {
        return add(parent, 'textarea', null, {name, rows: definition.fields[name].rows, value: value ?? ''});
    }
    function section(id) {
        return add(sheet, 'section', null, {id});
    }
    function table(parent, id, title, count) {
        const grid = add(parent, 'table', null, {id});
        if (title) add(add(grid, 'tr'), 'th', label(title), {colSpan: count});
        return grid;
    }
    function pair(row, name, value, span = 1, unknown = false) {
        const header = add(row, 'td', null, {rowSpan: span, className: 'columnTitle'});
        const title = label(name);
        const match = name === 'patient.dob' && /^(.*) (\([^()]+\))$/.exec(title);
        if (match) {
            header.append(match[1] + ' ');
            add(header, 'span', match[2], {className: 'smallText'});
        } else header.textContent = title;
        const data = add(row, 'td', value, {rowSpan: span});
        if (!value && unknown) add(data, 'span', label('error.unknown'), {className: 'red'});
    }
    function alert(key) {
        return add(sheet, 'div', key && label(key), {className: 'alert alert-warning', role: 'alert'});
    }
    document.body.id = 'formBPMH';
    hidden(form, 'form.demographicNo', context.patient).id = 'demographicNo';
    hidden(form, 'form.formId', context.source).id = 'formId';
    if (!readOnly) {
        hidden(form, 'form.reviewToken', review.review);
        hidden(form, 'carlosFormSubmission', review.submission);
    }
    for (const [key, message] of [['HistoryTooLarge', 'history.tooLarge'], ['HistoryBusy', 'history.busy'],
            ['SavedDraftChanged', 'review.savedDraftChanged']]) {
        if (warnings.has(key)) alert(message);
    }
    if (warnings.has('ReviewChanged')) {
        const box = alert();
        add(box, 'p', label('review.changed'));
        for (const old of review.removed ?? []) {
            const text = add(box, 'p', label('review.removed', old.what, old.id));
            text.append(document.createElement('br'), old.use ?? '', document.createElement('br'), old.instruction ?? '');
            if (old.use || old.instruction) add(box, 'p', label('review.removedDraft'));
        }
    }
    function identity() {
        const header = add(sheet, 'header');
        add(header, 'h1', label('title'));
        const byline = add(header, 'div', null, {id: 'bpmhId'});
        const preparer = add(byline, 'span', label('preparedby') + ' ');
        if (review.provider) preparer.append(review.provider + ' (' + (review.providerNumber || label('error.unknown')) + ')');
        else {
            preparer.className = 'red';
            preparer.append(label('error.unknown'));
        }
        if (review.prepared) add(byline, 'span', label('preparedon') + ' ' + review.prepared, {id: 'bpmhPreparedOn'});
        if (review.saved) add(byline, 'span', label('savedon') + ' ' + review.saved, {id: 'bpmhSavedOn'});
    }
    function patient() {
        const panel = section('subHeader');
        const grid = table(panel, 'patientId', 'patient', 6);
        const row = add(grid, 'tr');
        pair(row, 'patient.name', review.name, 2);
        pair(row, 'patient.insurance', review.healthNumber);
        pair(row, 'patient.gender', review.gender);
        const other = add(grid, 'tr');
        pair(other, 'patient.dob', review.dateOfBirth);
        pair(other, 'patient.phone', review.phone);
        pair(add(table(panel, 'allergies'), 'tr'), 'patient.allergies', review.allergies);
    }
    function family() {
        const row = add(table(section('familyPhysician'), 'providerId', 'familyDr', 7), 'tr');
        pair(row, 'familyDr.name', review.familyName, 1, true);
        pair(row, 'familyDr.phone', review.familyPhone, 1, true);
        pair(row, 'familyDr.fax', review.familyFax, 1, true);
        if (readOnly || !review.editProvider) return;
        const edit = add(add(row, 'td', null, {className: 'columnTitle edit-contact'}), 'input', null,
            {type: 'button', id: 'editFamilyDr', value: label('edit')});
        edit.addEventListener('click', () => {
            const url = new URL('demographic/ViewManageHealthCareTeam', form.action);
            url.search = new URLSearchParams({demographicNo: context.patient, view: 'detached', element: 'providerId'});
            const popup = window.open(url.href, 'manageHealthCareTeam', 'width=700,height=400,scrollbars=yes,resizable=yes');
            if (!popup) {
                status.hidden = false;
                status.textContent = 'The contact window was blocked. Allow pop-ups and try again.';
                return;
            }
            // The existing care-team editor calls this callback on its opener. Repost the draft
            // for clinical review so a contact change cannot silently erase unsaved instructions.
            window.popUpData = changed => {
                if (changed) {
                    const refresh = action(form, 'review', 'review.retry');
                    refresh.formNoValidate = true;
                    refresh.hidden = true;
                    form.requestSubmit(refresh);
                }
            };
        });
    }
    const lines = (parent, value) => add(parent, 'div', value, {className: 'preserve-lines'});
    function medicationName(what, item, index, reported) {
        let name;
        what.id = 'drugWhat' + index;
        if (!readOnly) {
            hidden(what, 'bpmhReviewedVersion', item.version);
            hidden(what, 'bpmhMedicationId', item.id);
        }
        if (reported) {
            name = add(add(what, 'label', label('reported.medication') + ' '), 'input', null,
                {name: 'bpmhReportedMedication', required: true, pattern: String.raw`.*\S.*`, value: item.reported ?? ''});
            if (warnings.has('InvalidReportedMedication') && !item.what && !item.fresh)
                add(what, 'p', label('reported.nameRequired'), {className: 'text-danger', role: 'alert'});
        } else {
            what.append(item.what ?? '');
            if (item.reported) add(what, 'small', ' ' + label('reported.medication'));
            if (!readOnly) hidden(what, 'bpmhReportedMedication', '');
        }
        if (warnings.has('ReviewChanged') && item.changed) add(what, 'p', label('review.rowChanged'));
        return name;
    }
    function directions(how, item) {
        const note = (key, ...p) => add(add(how, 'div', null, {role: 'note'}), 'strong', label(key, ...p));
        if (item.unconfirmedUnit) note('review.unconfirmedDispenseUnit');
        if (item.writtenQuantity) note('review.dispenseConflict', item.writtenQuantity, item.chartQuantity);
        if (item.writtenRepeats) note('review.repeatConflict', item.writtenRepeats, item.repeat);
        if (item.how) lines(how, item.how);
        else if (item.minimumOnly || item.maximumOnly) {
            add(how, 'div', label('review.directionsUnconfirmed'));
            add(how, 'small', item.minimumOnly ? label('review.minimumOnly', item.minimumOnly)
                : label('review.maximumOnly', item.maximumOnly));
        } else if (!item.reported && item.id) how.append(label('review.unknown'));
        if (!readOnly) textArea(add(how, 'label', label('reported.use') + ' '), 'bpmhReportedUse', item.use);
        else if (item.use) lines(how, label('reported.use') + '\n' + item.use);
    }
    function medicationRow(container, item, index, remove) {
        const row = add(container, 'tr');
        const reported = !readOnly && !item.id;
        const cells = Object.fromEntries(columns.map(key => [key, add(row, 'td')]));
        const {what, how, why, instructions} = cells;
        const name = medicationName(what, item, index, reported);
        directions(how, item);
        if (reported) {
            const button = add(why, 'button', label('reported.remove'), {type: 'button'});
            button.dataset.removeReportedMedication = '';
            button.addEventListener('click', () => remove(row));
        } else if (!item.why && !item.reported) why.append(label('review.unknown'));
        else lines(why, item.why);
        if (readOnly) lines(instructions, item.instruction);
        else {
            const parent = item.fresh ? add(instructions, 'label', label('drugs.instructions') + ' ') : instructions;
            const input = textArea(parent, 'bpmhInstruction', item.instruction);
            input.id = 'drugInstruction' + index;
            if (!item.fresh) input.setAttribute('aria-labelledby', 'drugInstructionsHeader ' + what.id);
        }
        return name;
    }
    function medications() {
        const panel = section('drugData');
        const grid = table(panel, 'drugtable', 'drugs', columns.length);
        const headings = add(grid, 'tr', null, {id: 'drugtableSubheading'});
        for (const key of columns) {
            const cell = add(headings, 'td', label('drugs.' + key), {className: 'columnTitle'});
            if (key === 'instructions') cell.id = 'drugInstructionsHeader';
            add(cell, 'br');
            add(cell, 'span', label('drugs.' + key + '.sub'), {className: 'smallText'});
        }
        const rows = add(grid, 'tbody', null, {id: 'bpmhMedicationRows'});
        const fields = new Set();
        let index = 0;
        function remove(row) {
            fields.delete(row.querySelector('input[name=bpmhReportedMedication]'));
            row.remove();
            sync();
        }
        for (const item of review.rows) {
            const field = medicationRow(rows, item, index++, remove);
            if (field) fields.add(field);
        }
        if (readOnly) return;
        const button = add(panel, 'button', label('reported.add'), {type: 'button', id: 'bpmhAddReportedMedication'});
        const limit = add(panel, 'p', label('reported.rowLimit'), {role: 'alert', className: 'text-danger'});
        function sync() {
            button.disabled = fields.size >= maximumReported;
            limit.hidden = fields.size <= maximumReported;
        }
        button.addEventListener('click', () => {
            if (fields.size >= maximumReported) return;
            const field = medicationRow(rows, {fresh: true}, index++, remove);
            fields.add(field);
            sync();
            field.focus();
        });
        form.addEventListener('submit', event => {
            if (fields.size > maximumReported) {
                event.preventDefault();
                limit.hidden = false;
                limit.scrollIntoView();
            }
        });
        sync();
    }
    function declaration() {
        const cell = add(add(add(section('declaration'), 'table'), 'tr'), 'td');
        add(cell, 'input', null, {type: 'checkbox', name: 'form.confirm', id: 'confirm', value: 'true',
            checked: record['form.confirm'] === true, disabled: readOnly});
        add(cell, 'label', label('confirm'), {htmlFor: 'confirm'});
    }
    function notes() {
        const grid = add(section('note'), 'table');
        add(add(grid, 'tr'), 'td', label('notes'), {id: 'bpmhNoteLabel'});
        const cell = add(add(grid, 'tr'), 'td');
        if (readOnly) add(cell, 'div', (record['form.note'] ?? '') + '\u00a0', {className: 'preserve-lines'});
        else {
            const note = textArea(cell, 'form.note', record['form.note']);
            note.id = 'bpmhNote';
            note.setAttribute('aria-labelledby', 'bpmhNoteLabel');
        }
    }
    function controls() {
        const cell = add(add(add(section('controls'), 'table'), 'tr'), 'td');
        if (!review.allergies) add(cell, 'span', label('allergiesRequired'), {className: 'allergy-required'});
        if (!review.provider) add(cell, 'span', label('error.missing.provider'), {className: 'red'});
        if (review.allergies && (review.provider || readOnly)) {
            action(cell, 'print', 'print');
            if (!readOnly) {
                cell.append(' ');
                action(cell, 'save', 'save');
            }
        }
        if (warnings.has('ReviewUnavailable') && !readOnly) action(cell, 'review', 'review.retry').formNoValidate = true;
        if (review.savedMessage) add(cell, 'div', review.savedMessage, {className: 'messages'});
    }
    const owner = () => add(add(sheet, 'footer'), 'span', label('formowner'));
    const panels = new Map(Object.entries({identity, patient, family, medications, declaration, notes, controls, owner}));
    if (new Set(sections).size !== panels.size || sections.length !== panels.size) throw new Error('Incomplete review');
    for (const section of sections) panels.get(section)();
});
