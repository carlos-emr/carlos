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
        this.revision = 0;
        this.exclusive = new Map();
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
        const {copyFields = {}, exclusiveGroups = []} = this.model.context;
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
        for (const key of this.pending.keys()) patch[key] = this.view.read(key);
        return {patch, revision: this.revision};
    }
    acknowledge({patch, revision}) {
        // An autosave may finish after more keystrokes, even in the same field.
        for (const [key, value] of Object.entries(patch)) {
            this.record[key] = value;
            if (this.pending.get(key) <= revision) this.pending.delete(key);
        }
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
            return /^[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)$/.test(value.trim())
                && Number.isFinite(Number(value));
        }
        const parts = value.split('.');
        return parts.length === 2 && parts[0].length <= field.integerDigits
            && parts[1].length === field.scale && parts.every(part => /^[0-9]+$/.test(part));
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
    validationError(firstSave, page) {
        const read = key => this.view.read(key);
        const changed = key => this.active(key) && (firstSave || this.pending.has(key)) &&
            (page === undefined || this.model.fields.get(key).page === page);
        for (const [key, field] of this.model.fields) {
            if (!changed(key) || ['checkbox', 'radio'].includes(field.type)) continue;
            const value = read(key);
            if (field.options && !field.options.some(([code]) => code === value))
                return {key, message: 'Choose a listed option.'};
            if (field.required && !value?.trim())
                return {key, message: field.invalidMessage || 'A required value is missing.'};
            if (!value) continue;
            if (field.maxlength && value.length > field.maxlength)
                return {key, message: 'The value is too long.'};
            if (field.valueType === 'date' && (!Definition.calendarDate(value, field) ||
                    (this.model.context.dateKeys?.includes(key) && !value.includes('/'))))
                return {key, message: field.invalidMessage || 'Enter a valid date.'};
            if (field.valueType === 'decimal' && !NativeChanges.decimal(value, field))
                return {key, message: field.invalidMessage || 'Enter a numeric measurement.'};
        }
        for (const {date, measurements} of this.model.definition.visits ?? []) {
            for (const key of measurements) {
                if (!read(key) || !(changed(date) || changed(key))) continue;
                if (!NativeChanges.decimal(read(key), this.model.fields.get(key)))
                    return {key, message: 'Enter a numeric measurement.'};
                if (!Definition.calendarDate(read(date), this.model.fields.get(date)))
                    return {key: date, message: 'Set a valid visit date for the measurement.'};
            }
        }
        for (const members of new Set([...this.model.groups.values(), ...this.exclusive.values()])) {
            const chosen = members.filter(read);
            if (chosen.length > 1 && members.some(changed))
                return {key: chosen[0], keys: chosen, message: 'Please select one item only for each question'};
        }
        return page === undefined ? this.scoreError(firstSave) : null;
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
