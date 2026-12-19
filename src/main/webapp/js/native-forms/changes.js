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

// Track explicit intent separately from displayed values. A visual default is
// not an answer, a cleared flag is not an omitted field, and a patch must not
// include off-page defaults, transient toggles, or unedited historical data.
class NativeChanges {
    constructor(view, record, onChange) {
        this.view = view;
        this.model = view.model;
        this.record = record;
        if (Object.hasOwn(this.model.context, 'rules'))
            this.rule = NativeRules.compile(this.model.context.rules, this.model.fields);
        this.onChange = onChange;
        this.pending = new Map();
        this.initialPatchKeys = new Set(this.model.context.initialPatchKeys ?? []);
        for (const key of this.initialPatchKeys) {
            const field = this.model.fields.get(key);
            if (!this.model.context.sparse || !field || field.readOnly || !view.inputs.has(key) ||
                    !Object.hasOwn(record, key)) throw new Error('Invalid initial answer');
        }
        this.#configureDates();
        this.#configureTextLimits();
        this.revision = 0;
        this.exclusive = new Map();
        this.#bindDependents();
        const {copyFields = {}, exclusiveGroups = []} = this.model.context;
        this.#bindCopies(copyFields);
        this.#bindExclusiveGroups(exclusiveGroups);
    }
    #configureDates() {
        this.yearFirstDates = new Set();
        const dates = this.model.context.yearFirstDates;
        if (dates !== undefined) {
            if (!Array.isArray(dates?.fields) || !dates.fields.length ||
                !Number.isInteger(dates.minYear) || !Number.isInteger(dates.maxYear) ||
                dates.minYear < 1 || dates.maxYear > 9999 || dates.maxYear < dates.minYear)
                throw new Error('Invalid native date range');
            for (const key of dates.fields) {
                const field = this.model.fields.get(key);
                if (field?.type !== 'text' || field.valueType || field.readOnly || this.yearFirstDates.has(key))
                    throw new Error('Invalid native date field');
                this.yearFirstDates.add(key);
            }
        }
    }
    #configureTextLimits() {
        this.textLimits = new Map();
        const limits = this.model.context.textLimits;
        if (limits !== undefined) {
            if (!limits || typeof limits !== 'object' || Array.isArray(limits)) throw new Error('Invalid text limits');
            for (const [key, limit] of Object.entries(limits)) {
                const unit = limit && Object.keys(limit)[0];
                if (!['text', 'textarea'].includes(this.model.fields.get(key)?.type) ||
                        !['bytes', 'characters'].includes(unit) || Object.keys(limit).length !== 1 ||
                        !Number.isSafeInteger(limit[unit]) || limit[unit] < 1)
                    throw new Error('Invalid field storage limit');
                this.textLimits.set(key, limit);
            }
        }
    }
    #bindDependents() {
        this.dependents = new Map(Object.entries(this.model.context.dependentFields ?? {}));
        this.controllers = new Map();
        for (const [key, targets] of this.dependents) {
            const fields = this.model.fields;
            if (fields.get(key)?.type !== 'checkbox' || !Array.isArray(targets) ||
                    !targets.every(target => fields.has(target) && fields.get(target).page === fields.get(key).page))
                throw new Error('Invalid dependent fields');
            for (const target of targets) {
                if (!this.controllers.has(target)) this.controllers.set(target, new Set());
                this.controllers.get(target).add(key);
            }
            this.updateDependents(key);
        }
    }
    #bindCopies(copyFields) {
        const view = this.view;
        this.copyFields = new Map(Object.entries(copyFields));
        for (const [toggle, mappings] of this.copyFields) {
            const matches = Object.entries(mappings);
            if (this.model.fields.get(toggle)?.type !== 'checkbox' || !matches.length)
                throw new Error('Invalid copy rule');
            for (const [from, to] of matches) {
                for (const key of [from, to]) {
                    const field = this.model.fields.get(key);
                    if (field?.type !== 'text' || field.page !== this.model.fields.get(toggle).page
                        || field.readOnly || from === to) throw new Error('Invalid copy field');
                }
            }
            const same = matches.every(([from, to]) => view.read(from) === view.read(to));
            view.inputs.get(toggle).checked = same;
            for (const [, to] of matches) this.setLocked(to, same);
        }
    }
    #bindExclusiveGroups(exclusiveGroups) {
        for (const members of exclusiveGroups) {
            if (!Array.isArray(members) || members.length < 2) throw new Error('Invalid group');
            for (const key of members) {
                const field = this.model.fields.get(key);
                if (field?.type !== 'checkbox' || field.page !== this.model.fields.get(members[0]).page
                    || this.exclusive.has(key)) throw new Error('Invalid exclusive field');
                this.exclusive.set(key, members);
            }
        }
    }
    updateDependents(key) {
        for (const target of this.dependents.get(key) ?? []) {
            // Never clear or hide an existing imported answer on load.
            const enabled = Array.from(this.controllers.get(target)).some(controller => this.view.read(controller));
            const disabled = this.view.readOnly || (!enabled && !this.view.read(target));
            for (const input of this.view.controls(target)) input.disabled = disabled;
            for (const button of document.querySelectorAll('[data-import]')) {
                if (button.dataset.import === target) button.disabled = disabled;
            }
        }
    }
    setLocked(key, lock) {
        for (const input of this.view.controls(key)) input.readOnly = lock;
    }
    active(key) {
        const page = this.model.context.pageNumber;
        return page === undefined || page === this.model.fields.get(key).page ||
            (this.model.context.geometry?.navigation?.mode === 'links' &&
                this.view.mirrors.get(key)?.some(control => this.view.panels[page - 1].contains(control)) === true);
    }
    editable(key) {
        return !this.view.readOnly && this.active(key) && !this.view.inputs.get(key).disabled;
    }
    mark(key) {
        const group = this.model.fields.get(key).group;
        for (const member of this.model.groups.get(group) ?? this.exclusive.get(key) ?? [key]) {
            for (const input of this.view.controls(member)) input.removeAttribute('aria-invalid');
        }
        this.pending.set(key, ++this.revision);
        this.onChange(key);
        if (this.dependents.has(key)) this.updateDependents(key);
        for (const controller of this.controllers.get(key) ?? []) this.updateDependents(controller);
        const score = this.view.scoring;
        if (score && (score.output === key || score.factors.has(key)))
            this.view.scoreWarning.textContent = this.scoreError(false)?.message ?? '';
    }
    snapshot() {
        const patch = Object.create(null);
        for (const key of this.initialPatchKeys) patch[key] = this.view.read(key);
        for (const key of this.pending.keys()) patch[key] = this.view.read(key);
        return {patch, revision: this.revision};
    }
    acknowledge({patch, revision}) {
        // An autosave may finish after more keystrokes, even in the same field.
        for (const [key, value] of Object.entries(patch)) {
            this.initialPatchKeys.delete(key);
            this.record[key] = value;
            if (this.pending.get(key) <= revision) this.pending.delete(key);
        }
    }
    calendarOnly(key) {
        const input = this.view.inputs.get(key);
        input.readOnly = true;
        if (this.view.readOnly) return;
        input.title = this.model.fields.get(key).doubleClick === 'set-today'
            ? 'Use the calendar, double-click for today, or press Delete to clear.'
            : 'Use the calendar or press Delete to clear.';
        input.addEventListener('keydown', event => {
            if (event.key === 'Delete' && this.editable(key) && this.view.read(key)) {
                event.preventDefault();
                this.setText(key, '');
            }
        });
    }
    setText(key, value) {
        if (!this.editable(key)) return;
        this.view.setText(key, value);
        this.change(key);
    }
    copy(toggle) {
        const checked = this.view.read(toggle);
        const entries = Object.entries(this.copyFields.get(toggle));
        if (entries.some(([, to]) => !this.editable(to)) ||
                (entries.some(([, to]) => this.view.read(to)) &&
                !window.confirm('Replace the existing answer?'))) {
            this.view.inputs.get(toggle).checked = !checked;
            return;
        }
        for (const [from, to] of entries) {
            this.setLocked(to, checked);
            this.view.setText(to, checked ? this.view.read(from) : '');
            this.mark(to);
        }
    }
    change(key) {
        if (!this.editable(key)) return;
        if (this.copyFields.has(key)) return this.copy(key);
        const field = this.model.fields.get(key);
        const group = field.type === 'radio' ? this.model.groups.get(field.group) : this.exclusive.get(key);
        if (group && this.view.read(key)) {
            for (const member of group) {
                this.view.inputs.get(member).checked = member === key;
                this.mark(member);
            }
            if (field.type === 'radio') this.view.decorate(field.group, {[key]:true});
            return;
        }
        this.mark(key);
        for (const [toggle, mappings] of this.copyFields) {
            if (!Object.hasOwn(mappings, key) || !this.view.read(toggle)) continue;
            this.view.setText(mappings[key], this.view.read(key));
            this.mark(mappings[key]);
        }
    }
    reset(keys) {
        if (!this.model.resets.has(keys) || !keys.every(k => this.editable(k))) return;
        for (const key of keys) {
            this.view.inputs.get(key).checked = false;
            this.mark(key);
        }
        for (const key of keys) this.view.decorate(this.model.fields.get(key).group, {[key]:false});
    }
    static decimal(value, field) {
        if (field.integerDigits === undefined) {
            return /^[+-]?(?:\d+(?:[.]\d*)?|[.]\d+)$/.test(value.trim())
                && Number.isFinite(Number(value));
        }
        const parts = value.split('.');
        return parts.length === 2 && parts[0].length <= field.integerDigits
            && parts[1].length === field.scale && parts.every(part => /^\d+$/.test(part));
    }
    total() {
        let total = 0;
        for (const [key, value] of this.view.scoring.factors) if (this.view.read(key)) total += value;
        return String(total);
    }
    calculate(key) {
        const score = this.view.scoring;
        if (!score || score.output !== key || !this.editable(key)) return;
        for (const group of score.groups) {
            const chosen = group.filter(k => this.view.read(k));
            if (chosen.length > 1) {
                for (const choice of chosen) this.view.inputs.get(choice).setAttribute('aria-invalid', 'true');
                window.alert('Please select one item only for each question');
                return this.view.focus(chosen[0]);
            }
        }
        this.setText(key, this.total());
    }
    scoreError(firstSave) {
        const score = this.view.scoring;
        if (!score) return null;
        const key = score.output;
        const value = this.view.read(key);
        const changed = value !== (this.record[key] ?? '') ||
            [...score.factors.keys()].some(k => this.view.read(k) !== (this.record[k] === true));
        if (value && (firstSave || changed) && value !== this.total())
            return {key, message: 'The score differs from the answers. Recalculate or clear it before saving.'};
        return null;
    }
    exceedsTextLimit(key, value) {
        const limit = this.textLimits.get(key);
        if (!limit) return false;
        return limit.bytes ? new TextEncoder().encode(value).length > limit.bytes
            : Array.from(value).length > limit.characters;
    }
    validationError(firstSave, page) {
        const read = key => this.view.read(key);
        const changed = key => this.active(key) && (firstSave || this.pending.has(key)) &&
            (page === undefined || this.model.fields.get(key).page === page);
        for (const [key, field] of this.model.fields) {
            if (!changed(key) || ['checkbox', 'radio'].includes(field.type)) continue;
            const problem = this.#fieldError(key, field, read(key), firstSave);
            if (problem) return problem;
        }
        const visit = this.#visitError(read, changed);
        if (visit) return visit;
        for (const members of new Set([...this.model.groups.values(), ...this.exclusive.values()])) {
            const chosen = members.filter(read);
            if (chosen.length > 1 && members.some(changed))
                return {key: chosen[0], keys: chosen, message: 'Please select one item only for each question'};
        }
        return page === undefined ? this.scoreError(firstSave) : null;
    }
    #fieldError(key, field, value, firstSave) {
        if (field.options && !field.options.some(([code]) => code === value))
            return {key, message: 'Choose a listed option.'};
        if (field.required && !value?.trim())
            return {key, message: field.invalidMessage || 'A required value is missing.'};
        if (!value) return null;
        if (field.maxlength && value.length > field.maxlength) {
            // Only the exact, untouched server value is retained. Never submit it as a new edit.
            const retained = firstSave && !this.pending.has(key) && !this.initialPatchKeys.has(key) &&
                value === this.record[key] && this.view.longPrefill(key, value);
            if (!retained) return {key, message: 'The value is too long.'};
        }
        if (this.exceedsTextLimit(key, value))
            return {key, message: 'The value is too long for this field. Shorten it before saving.'};
        return this.#valueError(key, field, value);
    }
    #valueError(key, field, value) {
        if (this.yearFirstDates.has(key)) {
            // Validate a temporary copy. Neither the screen nor the sparse write changes spelling.
            const date = value.replace(/^(\d{4})-(\d{1,2})-(\d{1,2})$/, '$1/$2/$3');
            const {minYear, maxYear} = this.model.context.yearFirstDates;
            if (!Definition.calendarDate(date, {dateFormat: 'yyyy/mm/dd', minYear, maxYear}))
                return {key, message: 'Enter a valid date (YYYY-MM-DD or YYYY/MM/DD).'};
        }
        if (field.valueType === 'date' && (!Definition.calendarDate(value, field) ||
                (this.model.context.dateKeys?.includes(key) && !value.includes('/'))))
            return {key, message: field.invalidMessage || 'Enter a valid date.'};
        if (this.model.context.currencyFields?.includes(key) && !/^\d{1,10}(?:[.]\d{1,2})?$/.test(value))
            return {key, message: 'Enter a non-negative amount with up to two decimal places.'};
        if (field.valueType === 'decimal' && !NativeChanges.decimal(value, field))
            return {key, message: field.invalidMessage || 'Enter a numeric measurement.'};
        return null;
    }
    #visitError(read, changed) {
        for (const {date, measurements} of this.model.definition.visits ?? []) {
            for (const key of measurements) {
                if (!read(key) || !(changed(date) || changed(key))) continue;
                if (!NativeChanges.decimal(read(key), this.model.fields.get(key)))
                    return {key, message: 'Enter a numeric measurement.'};
                if (!Definition.calendarDate(read(date), this.model.fields.get(date)))
                    return {key: date, message: 'Set a valid visit date for the measurement.'};
            }
        }
        return null;
    }
    incomplete(action, page) {
        const applies = this.model.context.completionActions;
        const read = key => this.model.context.sparse && !this.pending.has(key)
            ? this.record[key] : this.view.read(key);
        if (this.rule) {
            if (!this.rule(action ?? 'nextPage', read)) return false;
        } else if (action !== undefined && applies && !applies.includes(action)) return false;
        const values = Object.fromEntries([...this.model.fields.keys()].map(key => [key, read(key)]));
        return !Definition.complete(this.model, values, page);
    }
}

// The row mapping comes from the reviewed workflow. The host alone queries
// clinical results, verifies their status and assigns vacant rows. These
// candidate values are ordinary editable changes, committed on explicit Save.
class NativeLabRows {
    static prepare(changes, existing) {
        const {view, model} = changes;
        const {labRows, labSuggestions = [], labWarning, sparse, autosave} = model.context;
        if (!sparse || autosave || model.context.geometry?.navigation.mode !== 'single' ||
                !Array.isArray(labRows) || !labRows.length || labRows.length > 256 ||
                !Array.isArray(labSuggestions) || labSuggestions.length > labRows.length ||
                (labWarning !== undefined && (typeof labWarning !== 'string' || !labWarning.trim())))
            throw new Error('Invalid laboratory workflow');
        const occupied = new Set();
        const dates = NativeLabRows.#existingDates(changes, labRows);
        if (view.readOnly) return;
        if (labSuggestions.length && !existing) throw new Error('Unexpected new-record laboratory results');
        const updates = [];
        for (const {row, date, value} of labSuggestions) {
            if (!Number.isInteger(row) || row < 1 || row > labRows.length || occupied.has(row))
                throw new Error('Invalid laboratory row');
            const keys = labRows[row - 1], stamp = model.fields.get(keys.date);
            const day = Definition.calendarDate(date, stamp);
            const container = view.inputs.get(keys.date).closest('tr');
            const claimed = Array.from(container.querySelectorAll('[data-binding]')).some(control => {
                const key = control.dataset.binding;
                return changes.record[key] || view.read(key) || !changes.editable(key);
            });
            if (claimed || !day || dates.has(day) || Definition.formatDate(day, stamp) !== date ||
                    typeof value !== 'string' || !value.trim() || /[\0\r\n]/.test(value) ||
                    value.length > model.fields.get(keys.value).maxlength)
                throw new Error('Incompatible laboratory result');
            dates.add(day);
            occupied.add(row);
            updates.push({keys, container, date, value});
        }
        for (const {keys, container, date, value} of updates) {
            changes.setText(keys.date, date);
            changes.setText(keys.value, value);
            container.classList.add('lab-suggestion');
            container.title = 'Laboratory result for review. Save to add it to the form.';
        }
    }
    static #existingDates(changes, labRows) {
        const {view, model} = changes;
        const assigned = new Set(), dates = new Set();
        for (const {date, value} of labRows) {
            const stamp = model.fields.get(date), result = model.fields.get(value);
            const control = view.inputs.get(date), row = control?.closest('tr');
            if (!row || row !== view.inputs.get(value)?.closest('tr') || assigned.has(row) ||
                    stamp?.valueType !== 'date' || stamp.readOnly || stamp.doubleClick !== 'set-today' ||
                    !view.geometry.calendars.has(date) || result?.type !== 'text' || result.valueType ||
                    result.readOnly || !result.maxlength) throw new Error('Invalid laboratory fields');
            assigned.add(row);
            changes.calendarOnly(date);
            const day = Definition.calendarDate(view.read(date), stamp);
            if (day) dates.add(day);
        }
        return dates;
    }
}

// Numbered choices fill the first vacant slot. The saved answer is the original
// catalogue code. Labels come from the very same data used for the screen.
class NativeCatalogues {
    constructor(changes) {
        this.changes = changes;
        this.view = changes.view;
        const {catalogues, pageNumber, geometry, initialAnswers} = changes.model.context;
        this.report = geometry?.pages[pageNumber - 1]?.print;
        this.groups = new Map();
        if (!this.report || !Array.isArray(catalogues)) throw new Error('Missing catalogue report');
        for (const group of catalogues) {
            if (group.page !== pageNumber) continue;
            const target = group.keys[0];
            if (this.groups.has(target) || !group.choices.length) throw new Error('Invalid numbered choices');
            const choices = this.view.geometry.choices.get(target);
            if (!choices || choices.size !== group.choices.length || !group.choices.every(code => choices.has(code)))
                throw new Error('Incomplete numbered choices');
            this.groups.set(target, {...group, choices});
        }
        if (!this.groups.size || this.groups.size !== this.report.groups.length ||
                !this.report.groups.every(row => this.groups.get(row.target)?.other === row.other))
            throw new Error('Incomplete report mapping');
        if (!this.view.readOnly && initialAnswers) this.#applyDefaults(initialAnswers);
    }
    #applyDefaults(initialAnswers) {
        const changes = this.changes;
        for (const [key, value] of Object.entries(initialAnswers)) {
            const field = changes.model.fields.get(key);
            if (field?.valueType !== 'date' || field.readOnly || !changes.editable(key) || this.view.read(key) ||
                    typeof value !== 'string' || !Definition.calendarDate(value, field))
                throw new Error('Invalid date default');
            changes.setText(key, value);
        }
    }
    insert(target, code) {
        if (this.view.readOnly) return;
        const group = this.groups.get(target);
        if (!group?.choices.has(code)) throw new Error('Unknown numbered choice');
        const empty = group.keys.find(key => this.view.read(key) === '');
        if (!empty) {
            window.alert('All positions are filled. Clear one before adding a choice.');
            return this.view.focus(group.keys[0]);
        }
        this.changes.setText(empty, code);
    }
    validate(firstSave) {
        for (const {keys, choices} of this.groups.values()) {
            for (const key of keys) {
                const code = this.view.read(key);
                if (code && (firstSave || this.changes.pending.has(key)) && !choices.has(code))
                    return {key, message: 'Enter a listed number or leave this position blank.'};
            }
        }
        return null;
    }
    preview() {
        NativePreview.open(popup => this.render(popup), 850, 650);
    }
    render(popup) {
        const doc = popup.document;
        doc.title = this.report.title;
        doc.documentElement.lang = document.documentElement.lang;
        const add = (parent, tag, value) => {
            const node = doc.createElement(tag);
            if (value !== undefined) node.textContent = value;
            parent.append(node);
            return node;
        };
        const read = key => this.view.read(key) ?? '';
        const toolbar = () => {
            const bar = add(doc.body, 'nav');
            const close = add(bar, 'button', 'Exit');
            close.addEventListener('click', () => popup.close());
            const print = add(bar, 'button', 'Print');
            print.addEventListener('click', () => popup.print());
        };
        // No scripts, value attributes, or HTML from the package or the chart.
        toolbar();
        const article = add(doc.body, 'article');
        add(article, 'h1', this.report.title);
        const table = add(article, 'table');
        for (const {key, label} of this.report.details) {
            const row = add(table, 'tr');
            add(row, 'th', label + ':');
            add(row, 'td', read(key));
        }
        for (const row of this.report.groups) {
            const section = add(article, 'section');
            add(section, 'h2', row.label + ':');
            const {keys, choices} = this.groups.get(row.target);
            const list = add(section, 'ol');
            for (const key of keys) {
                const code = read(key);
                const label = !code ? '' : choices.get(code) ?? 'Unrecognized stored number: ' + code;
                add(add(list, 'li'), 'b', label);
            }
            if (read(row.other)) add(section, 'p', 'Other: ' + read(row.other));
        }
        add(article, 'h2', this.report.comments.label + ':');
        add(article, 'p', read(this.report.comments.key));
        toolbar();
        doc.body.className = 'native-catalogue-report';
    }
}

// Shared read-only preview window. Contents are created with DOM APIs and
// host styles only. Neither patient text nor form data supplies markup.
class NativePreview {
    static open(render, width, height) {
        const popup = window.open('', '_blank',
            'popup,width=' + width + ',height=' + height + ',resizable=yes,scrollbars=yes');
        if (!popup) return window.alert('The print window was blocked. Allow popups and try again.');
        try {
            const doc = popup.document;
            doc.documentElement.lang = document.documentElement.lang;
            const unavailable = () => {
                const warning = doc.createElement('p');
                warning.textContent = 'Could not load the print layout. Close this window and try again.';
                warning.setAttribute('role', 'alert');
                doc.body.replaceChildren(warning);
            };
            for (const sheet of document.head.querySelectorAll('link[rel="stylesheet"]')) {
                if (!new URL(sheet.href).pathname.endsWith('/native-forms/geometry.css')) continue;
                const copy = doc.importNode(sheet, false);
                copy.href = sheet.href;
                copy.addEventListener('error', unavailable, {once: true});
                doc.head.append(copy);
            }
            render(popup, unavailable);
            popup.focus();
        } catch {
            popup.close();
            window.alert('Could not prepare the complete report. No changes were saved.');
        }
    }
    static saved(changes, issues) {
        const {model, view, pending, record} = changes;
        const {geometry, pageNumber, savedDetails} = model.context;
        const report = geometry.pages[pageNumber - 1].savedPrint;
        if (!report || !savedDetails) throw new Error('Missing stored preview');
        if (pending.size && !window.confirm('Print Page shows the original record without your unsaved edits. Continue?'))
            return;
        NativePreview.open((popup, unavailable) => {
            const doc = popup.document;
            doc.title = model.definition.title;
            const savedValue = node => {
                const key = node.key;
                const detail = Object.hasOwn(savedDetails, key);
                if (!detail && model.fields.get(key)?.page !== pageNumber)
                    throw new Error('Unbound preview field');
                const value = detail ? savedDetails[key] : record[key];
                const text = doc.createElement('span');
                text.className = 'saved-value';
                if (!detail && issues?.[key] && issues[key] !== 'null') {
                    text.textContent = node.flag ? 'Unrecognized saved flag' : 'Review stored answer: ' + (value ?? '');
                    return text;
                }
                if (!node.flag) {
                    text.textContent = value ?? '';
                    return text;
                }
                if (detail && value && !['0', '1'].includes(value)) {
                    text.textContent = 'Unrecognized saved flag: ' + value;
                    return text;
                }
                const selected = detail ? value === '1' : value === true;
                const icon = doc.createElement('img');
                icon.alt = selected ? 'Checked' : 'Not checked';
                icon.addEventListener('error', unavailable, {once: true});
                icon.src = new URL(selected ? '../form/graphics/checkmark.gif' : '../form/graphics/notChecked.gif',
                    document.baseURI).href;
                return icon;
            };
            const item = node => {
                if (typeof node === 'string') return doc.createTextNode(node);
                if (node.kind === 'element' && NativeGeometry.tags.has(node.tag)) {
                    const el = view.geometry.decorate(doc.createElement(node.tag), node);
                    el.append(...node.items.map(item));
                    return el;
                }
                if (node.kind !== 'saved') throw new Error('Invalid preview item');
                return savedValue(node);
            };
            const bar = () => {
                const nav = doc.createElement('nav');
                for (const [label, action] of [['Print', () => popup.print()], ['Close', () => popup.close()]]) {
                    const button = doc.createElement('button');
                    button.textContent = label;
                    button.addEventListener('click', action);
                    nav.append(button, ' ');
                }
                return nav;
            };
            const main = doc.createElement('main');
            main.className = 'single-page saved-preview';
            main.dataset.surface = geometry.navigation.surface;
            main.id = 'sheet';
            const section = doc.createElement('section');
            section.className = 'form-grid';
            section.append(...report.items.map(item));
            main.append(bar(), section, bar());
            doc.body.append(main);
        }, 950, 700);
    }
}
