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

// Closed library of user-initiated actions. The package binds existing fields
// and literal parameters, never JavaScript, arbitrary paths or request keys.
class NativeActions {
    constructor(changes) {
        this.changes = changes;
        this.view = changes.view;
        this.fields = this.view.model.fields;
        const {calculations = [], dependencies = [], bulkChoices = [], multiSelect} = this.view.model.context;
        this.dependencies = new Map();
        for (const rule of dependencies) {
            const {target, all, none} = rule;
            if (!this.fields.has(target) || !Array.isArray(all) || !Array.isArray(none) ||
                    this.dependencies.has(target) || ![...all, ...none].every(key => this.checkbox(key)))
                throw new Error('Invalid dependent field');
            this.dependencies.set(target, rule);
        }
        if (this.dependencies.size) {
            const onChange = changes.onChange;
            changes.onChange = key => {
                onChange(key);
                this.update(key);
            };
            this.update();
        }
        for (const rule of calculations) this.calculation(rule);
        for (const choice of bulkChoices) this.bulk(choice);
        if (multiSelect) this.multi(multiSelect);
    }
    checkbox(key) {
        return this.fields.get(key)?.type === 'checkbox' && this.changes.active(key);
    }
    applicable({all, none}) {
        return all.every(key => this.view.read(key)) && none.every(key => !this.view.read(key));
    }
    update(changed) {
        for (const [key, rule] of this.dependencies) {
            if (changed && changed !== key && !rule.all.includes(changed) && !rule.none.includes(changed)) continue;
            const inactive = !this.applicable(rule);
            const input = this.view.inputs.get(key);
            const populated = Boolean(this.view.read(key));
            // An inactive historical value stays visible and can be explicitly
            // cleared. Never silently discard it as a side effect of a toggle.
            input.disabled = this.view.readOnly || (inactive && !populated);
            input.classList.toggle('inactive-answer', inactive && populated);
            for (const button of input.parentNode.querySelectorAll('button.date-tool')) {
                if (button.dataset.target === key) button.disabled = input.disabled;
            }
        }
    }
    conflict(page) {
        for (const [key, rule] of this.dependencies) {
            if (page && page !== this.fields.get(key).page) continue;
            if (!this.view.read(key) || this.applicable(rule)) continue;
            if ([key, ...rule.all, ...rule.none].some(member => this.changes.pending.has(member)))
                return {key, message: 'This answer conflicts with the selection. Review both answers before saving.'};
        }
        return null;
    }
    calculation(rule) {
        const {operation, target, inputs, days, text} = rule;
        const arity = {bmi: 2, addDays: 1, ageInYears: 2, gestationalAge: 2, setText: 0};
        const field = this.fields.get(target);
        if (!Object.hasOwn(arity, operation) || !Array.isArray(inputs) || inputs.length !== arity[operation] ||
                !inputs.every(k => this.fields.get(k)?.type === 'text') || !this.changes.active(target) ||
                field?.type !== 'text' || field.readOnly ||
                (['addDays', 'gestationalAge'].includes(operation) && (!Number.isSafeInteger(days) || days < 1 || days > 366)) ||
                (operation === 'setText' && typeof text !== 'string')) throw new Error('Invalid calculation');
        const node = this.view.inputs.get(target);
        node.addEventListener('dblclick', () => {
            if (!this.changes.editable(target) || node.readOnly) return;
            const value = this.result(rule);
            if (value == null || (field.maxlength && value.length > field.maxlength))
                return window.alert('Cannot calculate this answer. Check the dates and measurements.');
            if (value === node.value) return;
            if (node.value && !window.confirm('Replace the existing answer with ' + value + '?')) return;
            this.changes.setText(target, value);
            if (rule.prompt) window.alert(rule.prompt);
        });
    }
    result({operation, inputs, days, text, target}) {
        if (operation === 'setText') return text;
        const raw = inputs.map(key => this.view.read(key));
        if (operation === 'bmi') {
            if (!raw.every(value => NativeChanges.decimal(value, {}) && Number(value) > 0)) return null;
            const height = Number(raw[0]) / 100;
            const value = Math.round(Number(raw[1]) * 10 / height / height) / 10;
            return Number.isFinite(value) && value > 0 ? String(value) : null;
        }
        const dates = raw.map((value, i) => Definition.calendarDate(value, this.fields.get(inputs[i])));
        if (!dates.every(Boolean)) return null;
        const [first, second] = dates;
        const day = 86400000;
        switch (operation) {
            case 'addDays': {
                const iso = new Date(Date.parse(first) + days * day).toISOString().slice(0, 10);
                const field = this.fields.get(target);
                const result = Definition.formatDate(iso, field);
                return Definition.calendarDate(result, field) ? result : null;
            }
            case 'ageInYears':
                return NativeTools.age(first, second)?.[3].split(' ')[0];
            case 'gestationalAge': {
                const elapsed = days + (Date.parse(second) - Date.parse(first)) / day;
                return elapsed < 0 ? null : Math.floor(elapsed / 7) + 'w/' + (elapsed % 7) + 'd';
            }
        }
    }
    bulk({keys, label, before}) {
        if (!this.fields.has(before) || !label || !Array.isArray(keys) || !keys.length ||
                !keys.every(key => this.checkbox(key))) throw new Error('Invalid bulk choice');
        const button = makeButton(label, null, () => {
            if (keys.some(key => !this.changes.editable(key))) return window.alert('Check the inactive choices first.');
            const replaces = keys.some(key => (this.changes.exclusive.get(key) ?? [])
                .some(peer => peer !== key && this.view.read(peer)));
            if (replaces && !window.confirm('Replace the existing selections?')) return;
            for (const key of keys) {
                this.view.inputs.get(key).checked = true;
                this.changes.change(key);
            }
        }, 'native-bulk');
        button.disabled = this.view.readOnly;
        this.view.inputs.get(before).before(button);
    }
    multi({key, label, options}) {
        const field = this.fields.get(key);
        if (!['text', 'textarea'].includes(field?.type) || field.readOnly || !label ||
                !Array.isArray(options) || !options.length || new Set(options.map(o => o.value)).size !== options.length ||
                !options.every(o => o.label && typeof o.value === 'string' && o.value && !o.value.includes(',')))
            throw new Error('Invalid multiple-choice field');
        const button = makeButton(label, null, () => {
            if (!this.changes.editable(key)) return;
            const box = makeDialog('multiple-choice', label);
            const old = this.view.read(key).split(',');
            const choices = new Map();
            for (const option of options) {
                const row = element('label');
                const input = element('input', 'form-check-input');
                input.type = 'checkbox';
                input.checked = old.some(raw => raw.trim() === option.value);
                choices.set(option.value, input);
                row.append(input, ' ', option.label, ' ', option.hint ?? '');
                box.append(row);
            }
            const footer = element('footer');
            footer.append(makeButton('Cancel', null, () => box.close()), makeButton('Okay', 'check', () => {
                const values = old.filter(raw => raw && (choices.get(raw.trim())?.checked ?? true));
                for (const [value, input] of choices) {
                    if (input.checked && !old.some(raw => raw.trim() === value)) values.push(value);
                }
                const result = values.join(',');
                if (field.maxlength && result.length > field.maxlength) return window.alert('The answer is too long.');
                if (result !== this.view.read(key)) this.changes.setText(key, result);
                box.close();
            }));
            box.append(footer);
            box.showModal();
        }, 'native-multi');
        button.disabled = this.view.readOnly;
        this.view.inputs.get(key).before(button);
    }
}
