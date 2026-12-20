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

/** Checked questionnaire workflows. Only verified host controls and data are used. */
class NativeRehab {
    constructor(changes, spec) {
        this.changes = changes;
        this.view = changes.view;
        this.spec = spec;
        // Text controls strip line breaks and SQL NULL renders as an empty input.
        // Compare against the original display, never coerce an untouched chart value.
        this.initial = new Map(Array.from(this.view.inputs.keys(), key => [key, this.view.read(key)]));
        this.confirmed = new Map();
        this.failed = new Map();
        this.rules = [];
        this.reviewed = new Set();
        if (!this.view.readOnly) {
            for (const key of this.view.model.context.nonstandardFlags ?? []) this.#bindReview(key);
        }
        for (const range of spec.ranges ?? []) {
            if (!range.confirmation || this.view.readOnly) continue;
            for (const key of range.fields) {
                for (const input of this.view.controls(key))
                    input.addEventListener('input', () => this.confirmed.delete(key));
            }
        }
        for (const rule of spec.calculations ?? []) this.#bindCalculation(rule);
        if (spec.guide) this.guide(spec.guide);
    }
    // An unchecked checkbox is absent from a full post. Require a deliberate review
    // before replacing an unrecognized historical byte with a confirmed negative.
    #bindReview(key) {
        const input = this.view.inputs.get(key);
        const warning = document.getElementById('warning-' + key);
        if (input?.type !== 'checkbox' || !input.form || !warning || !input.classList.contains('historical'))
            throw new Error('Missing historical checkbox');
        const button = makeButton('Confirm unchecked', null, () => {
            if (input.form.inert || !this.changes.editable(key) || input.checked) return;
            if (!this.reviewed.delete(key)) this.reviewed.add(key);
            input.dispatchEvent(new Event('input', {bubbles: true}));
            if (this.total && this.view.index === this.total.resultPage - 1) this.selected(this.view.index);
        }, 'warning-edit d-print-none');
        button.setAttribute('aria-controls', input.id);
        warning.append(' ', button);
        const refresh = () => {
            if (input.checked) this.reviewed.delete(key);
            button.disabled = input.checked || !this.changes.editable(key);
            button.textContent = this.reviewed.has(key) ? 'Undo unchecked confirmation' : 'Confirm unchecked';
        };
        const group = this.view.model.fields.get(key).group;
        for (const member of this.view.model.groups.get(group) ?? [key]) {
            this.view.inputs.get(member).addEventListener('input', refresh);
        }
        refresh();
        input.form.addEventListener('formdata', event => {
            if (this.reviewed.has(key) && !input.checked && !input.disabled && !event.formData.has(key))
                event.formData.append(key, 'off');
        });
    }

    #bindCalculation(rule) {
        if (rule.transient) {
            if (rule.operation !== 'weightedSum' || this.total) throw new Error('Invalid temporary score');
            this.total = rule;
            return;
        }
        const output = this.view.inputs.get(rule.output);
        if (!output || (rule.operation === 'round') === output.readOnly)
            throw new Error('Invalid calculation output');
        const triggers = this.#triggers(rule);
        const entry = {rule, triggers, output};
        this.rules.push(entry);
        if (rule.sourceMissingMarker && !output.value) {
            const missing = rule.inputs.filter(key => !this.view.read(key)).length;
            if (missing > rule.maximumMissing && missing < rule.inputs.length)
                output.placeholder = rule.sourceMissingMarker;
        }
        entry.placeholder = output.placeholder;
        if (this.view.readOnly) return;
        for (const key of triggers) {
            const recalculate = () => this.update(entry, key);
            const source = this.view.inputs.get(key);
            // Rounding in place must not interrupt entry of fractional digits.
            if (rule.operation !== 'round') source.addEventListener('input', recalculate);
            source.addEventListener('change', recalculate);
        }
    }
    #triggers(rule) {
        const triggers = new Set();
        for (const key of [...rule.inputs, ...(rule.whenChecked ? [rule.whenChecked] : [])]) {
            const field = this.view.model.fields.get(key);
            if (field?.page !== this.view.model.fields.get(rule.output).page || field.readOnly)
                throw new Error('Invalid calculation source');
            for (const member of this.view.model.groups.get(field.group) ?? [key]) triggers.add(member);
        }
        return triggers;
    }

    // Base-ten integer arithmetic matches BigDecimal, including exact half steps.
    static decimal(value) {
        value = String(value).trim();
        if (value.length > 255 || !/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$/.test(value))
            throw new RangeError('Enter a number.');
        const [whole, fraction = ''] = value.split('.');
        return {units: BigInt(whole + fraction), scale: fraction.length};
    }

    static average(values, divisor, digits, fixed) {
        const entries = values.map(NativeRehab.decimal);
        const scale = Math.max(...entries.map(entry => entry.scale), 0);
        const sum = entries.reduce((value, entry) =>
            value + entry.units * 10n ** BigInt(scale - entry.scale), 0n);
        const denominator = BigInt(divisor) * 10n ** BigInt(scale);
        const magnitude = (sum < 0n ? -sum : sum) * 10n ** BigInt(digits);
        const rounded = (magnitude + denominator / 2n) / denominator;
        const raw = String(rounded).padStart(digits + 1, '0');
        let result = digits ? raw.slice(0, -digits) + '.' + raw.slice(-digits) : raw;
        if (digits && !fixed) {
            let end = result.length;
            while (result[end - 1] === '0') end--;
            if (result[end - 1] === '.') end--;
            result = result.slice(0, end);
        }
        return sum < 0n && rounded ? '-' + result : result;
    }

    /** Reject precision loss before posting, including values that Number() rounds to an integer. */
    static fitsStorage(raw, type) {
        const number = Number(raw);
        if (!Number.isFinite(number)) return false;
        let entered;
        try {
            entered = NativeRehab.decimal(raw);
        } catch (error) {
            if (error instanceof RangeError) return false;
            throw error;
        }
        const denominator = 10n ** BigInt(entered.scale);
        if (type === 'integer') {
            return Number.isInteger(number) && number >= -2147483648 && number <= 2147483647
                && entered.units === BigInt(number) * denominator;
        }
        if (type !== 'double') throw new Error('Invalid numeric storage type');
        const [mantissa, exponent = '0'] = String(number).split('e');
        const stored = NativeRehab.decimal(mantissa);
        const scale = stored.scale - Number(exponent);
        return entered.units * 10n ** BigInt(Math.max(0, scale)) ===
            stored.units * denominator * 10n ** BigInt(Math.max(0, -scale));
    }

    changed(key) {
        return this.reviewed.has(key) || this.view.read(key) !== this.initial.get(key);
    }

    ambiguous(keys) {
        const chosen = new Set();
        for (const key of keys) {
            const field = this.view.model.fields.get(key);
            if (field.type !== 'checkbox') continue;
            if (this.view.inputs.get(key).classList.contains('historical') && !this.changed(key)) return key;
            if (!field.group || !this.view.read(key)) continue;
            if (chosen.has(field.group)) return key;
            chosen.add(field.group);
        }
    }

    calculate(rule) {
        const cells = rule.inputs.map(key => this.view.read(key));
        const present = cells.filter(value => value !== '');
        switch (rule.operation) {
            case 'mean':
                if (cells.length - present.length > rule.maximumMissing) {
                    present.forEach(NativeRehab.decimal);
                    return '';
                }
                return NativeRehab.average(present, rule.divisor, rule.digits, Boolean(rule.sourceMissingMarker));
            case 'round':
                return present.length ? NativeRehab.average(present, 1, 0, false) : '';
            case 'countChecked':
                return String(cells.filter(Boolean).length);
            case 'mappedSum': {
                let sum = 0;
                for (const value of present) {
                    const category = Number(value);
                    if (!Number.isInteger(category) || !Object.hasOwn(rule.values, category))
                        throw new RangeError('Enter a valid category.');
                    sum += rule.values[category];
                }
                return String(sum);
            }
            case 'bands': {
                if (rule.whenChecked && !this.view.read(rule.whenChecked)) return String(rule.otherwise);
                const value = Number(cells[0]);
                if (!Number.isFinite(value) || value < 0) throw new RangeError('Enter a non-negative number.');
                return String(rule.values[rule.minimums.findLastIndex(minimum => value >= minimum)]);
            }
            default: throw new Error('Unknown calculation');
        }
    }

    #allowRounding(rule) {
        // A fractional entry outside the allowed range must remain visible for correction.
        const raw = this.view.read(rule.output);
        const amount = Number(raw);
        for (const limit of this.spec.ranges ?? []) {
            if (limit.fields.includes(rule.output) && raw &&
                (amount < limit.minimum || (!limit.confirmation && amount > limit.maximum))) {
                this.failed.set(rule.output, {key: rule.output,
                    message: 'Enter a value between ' + limit.minimum + ' and ' + limit.maximum + '.'});
                return false;
            }
        }
        return true;
    }
    update({rule, triggers, output, placeholder}, key) {
        const changed = Array.from(triggers).some(input => this.changed(input));
        this.failed.delete(rule.output);
        if (rule.operation === 'round' && (!changed || !this.#allowRounding(rule))) return;
        let result;
        const issue = changed && this.ambiguous(triggers);
        try {
            if (issue) throw new RangeError('Review the stored choice before recalculating the score.');
            result = changed ? this.calculate(rule) : this.initial.get(rule.output);
            if (changed && output.maxLength > 0 && result.length > output.maxLength)
                throw new RangeError('The calculated result is too long for the original form. Check the readings.');
        } catch (error) {
            if (!(error instanceof RangeError)) throw error;
            this.failed.set(rule.output, {key: issue || key, message: error.message});
            if (rule.operation === 'round') return;
            result = '';
        }
        this.#applyResult(rule, result, output, changed, placeholder);
    }

    #applyResult(rule, result, output, changed, placeholder) {
        if (rule.sourceMissingMarker) {
            const missing = !result && !this.failed.has(rule.output);
            if (changed) output.placeholder = missing ? rule.sourceMissingMarker : '';
            else output.placeholder = placeholder;
        }
        if (result !== output.value) {
            this.view.setText(rule.output, result);
            this.changes.mark(rule.output);
        }
    }

    validate(page) {
        const onPage = key => !page || this.view.model.fields.get(key).page === page;
        for (const entry of this.rules) {
            if (entry.rule.operation === 'round' && onPage(entry.rule.output) && this.changes.pending.has(entry.rule.output))
                this.update(entry, entry.rule.output);
        }
        for (const failure of this.failed.values()) if (onPage(failure.key)) return failure;
        const error = this.#reviewedScoreError(onPage) ?? this.#checkStorage(onPage);
        if (error) return error;
        for (const rule of this.spec.ranges ?? []) {
            const problem = this.#checkRange(rule, onPage);
            if (problem) return problem;
        }
        return null;
    }
    #reviewedScoreError(onPage) {
        // A confirmed negative changes the stored input even though it still looks unchecked.
        const score = this.view.scoring;
        if (score && onPage(score.output) && Array.from(this.reviewed).some(key => score.factors.has(key)))
            return this.changes.scoreError(true);
    }
    #checkStorage(onPage) {
        for (const key of this.changes.pending.keys()) {
            if (!onPage(key) || !this.changed(key)) continue;
            const raw = this.view.read(key);
            if (!raw || typeof raw !== 'string') continue;
            if (Array.from(raw).length > this.spec.lengths?.[key]) return {key, message: 'The answer is too long.'};
            const type = this.spec.numbers?.[key];
            if (type && !NativeRehab.fitsStorage(raw, type)) {
                return {key, message: type === 'integer' ? 'Enter a whole number within the original form limit.'
                    : 'Enter a number that the original form can store without losing precision.'};
            }
        }
        return null;
    }
    #checkRange(rule, onPage) {
        const pending = [];
        for (const key of rule.fields) {
            if (!onPage(key)) continue;
            const raw = this.view.read(key);
            const value = Number(raw);
            if (!raw || !this.changed(key) || value <= rule.maximum) this.confirmed.delete(key);
            if (!raw || !this.changed(key)) continue;
            if (value < rule.minimum || (value > rule.maximum && !rule.confirmation))
                return {key, message: 'Enter a value between ' + rule.minimum + ' and ' + rule.maximum + '.'};
            if (value > rule.maximum && this.confirmed.get(key) !== raw) pending.push(key);
        }
        return pending.length ? this.#confirmRange(rule, pending) : null;
    }
    #confirmRange(rule, pending) {
        if (!window.confirm(rule.confirmation)) return {key: pending[0], cancelled: true};
        for (const key of pending) {
            this.confirmed.set(key, this.view.read(key));
            for (const input of this.view.controls(key)) input.removeAttribute('aria-invalid');
        }
        return null;
    }

    guide(spec) {
        const view = this.view;
        const sheet = document.getElementById('sheet');
        sheet.classList.add('with-guide');
        const menu = element('nav', 'study-guide d-print-none');
        menu.setAttribute('aria-label', spec.label);
        const jump = (label, page) => {
            const button = makeButton(label, null, () => {
                view.select(page - 1);
                window.scrollTo(0, 0);
            }, 'guide-link');
            button.setAttribute('aria-controls', view.panels[page - 1].id);
            return button;
        };
        menu.append(jump(view.model.definition.pages[spec.intro - 1].label, spec.intro));
        for (const aid of spec.aids) {
            const panel = view.panels[aid.page - 1];
            if (!panel || panel.querySelector('input,select,textarea,button'))
                throw new Error('Invalid visual aid');
            const label = view.model.definition.pages[aid.page - 1].label;
            const button = makeButton(label, null, () => this.popup(panel, label, aid, button), 'guide-link');
            button.title = aid.title;
            button.dataset.aid = aid.page;
            menu.append(button);
        }
        if (spec.sections.length === 1) {
            menu.append(jump(spec.label, spec.sections[0].pages[0]));
        } else {
            const links = element('div', 'guide-sections');
            links.hidden = true;
            const toggle = makeButton(spec.label, null, () => {
                links.hidden = !links.hidden;
                toggle.setAttribute('aria-expanded', String(!links.hidden));
            }, 'guide-link');
            toggle.setAttribute('aria-expanded', 'false');
            menu.append(toggle, links);
            for (const section of spec.sections) {
                const link = jump(section.label, section.pages[0]);
                link.replaceChildren('• ', element('span', null, section.label));
                links.append(link);
            }
        }
        this.menu = menu;
        this.actions = sheet.querySelector('.native-actions');
        this.steps = sheet.querySelector('.native-steps');
        this.study = sheet.querySelector('.study-id');
        this.pages = spec.sections.map(section => section.pages.map(page => page - 1));
        this.regions = view.panels.map((panel, i) => this.guideLayout(panel, i, spec.intro));
        if (this.total) {
            const panel = view.panels[this.total.resultPage - 1];
            const slots = panel.querySelectorAll('span.cf-data');
            if (slots.length !== 1) throw new Error('Missing transient result');
            this.output = element('input', 'guide-total');
            this.output.type = 'text';
            this.output.readOnly = true;
            this.output.setAttribute('aria-label', panel.getAttribute('aria-label'));
            slots[0].replaceWith(this.output);
            this.conflict = element('span', 'guide-warning', 'Score unavailable. Review conflicting or unrecognized stored selections.');
            this.conflict.setAttribute('role', 'alert');
            this.conflict.hidden = true;
            this.output.after(this.conflict);
        }
        view.guide = this;
        this.selected(view.index);
    }

    /** Reuse the package header, optional subtitle, body and footer grids without duplicating controls. */
    guideLayout(panel, index, intro) {
        const assessment = panel.querySelector(':scope > .cf-assessment');
        if (!assessment || ![3, 4].includes(assessment.childElementCount) ||
                !Array.from(assessment.children).every(item => item instanceof HTMLTableElement))
            throw new Error('Invalid questionnaire guide layout');
        const [header, ...grids] = assessment.children;
        const footer = grids.pop();
        const content = grids.pop();
        const section = this.pages.find(pages => pages.includes(index));
        const popup = !section && index !== intro - 1;
        const page = element('table', 'guide-page');
        const inner = element('table', 'guide-inner');
        const cell = (row, name, node) => {
            const box = row.insertCell();
            box.className = name;
            if (node) box.append(node);
            return box;
        };
        for (const table of [page, inner]) table.setAttribute('role', 'presentation');
        if (grids.length) header.querySelector('.cf-subject').append(grids[0]);
        if (popup) {
            const spacer = header.querySelector('th.cf-top');
            if (spacer && !spacer.childElementCount && !spacer.textContent.trim()) spacer.remove();
        }
        cell(page.insertRow(), 'guide-header', header).colSpan = 2;
        const row = page.insertRow();
        const menu = popup ? null : cell(row, 'guide-menu');
        cell(row, 'guide-main', inner);
        cell(inner.insertRow(), 'guide-content', content);
        const bottom = cell(inner.insertRow(), 'guide-footer', footer);
        assessment.append(page);
        if (!section) return {menu, bottom};
        page.classList.add('guide-questions');
        const steps = section.length > 1 ? cell(content.insertRow(), 'guide-steps') : null;
        if (steps) steps.colSpan = 2;
        const controls = footer.insertRow(0);
        const actions = cell(controls, 'guide-actions');
        const study = cell(controls, 'guide-study');
        return {menu, bottom, steps, actions, study};
    }

    selected(index) {
        const region = this.regions[index];
        region.menu?.append(this.menu);
        (region.actions ?? region.bottom).append(this.actions);
        (region.steps ?? region.bottom).append(this.steps);
        if (this.study && region.study) region.study.append(this.study);
        this.actions.hidden = !region.actions;
        this.steps.hidden = !region.steps;
        const sequence = this.pages.find(group => group.includes(index)) ?? [index];
        const i = sequence.indexOf(index);
        this.view.previous.hidden = i === 0;
        this.view.next.hidden = i === sequence.length - 1;
        if (this.total && sequence[i + 1] === this.total.resultPage - 1)
            this.view.next.textContent = this.total.label;
        if (this.total && index === this.total.resultPage - 1) {
            const {inputs, weights} = this.total;
            // Older records can contain multiple answers in one choice group.
            // Preserve those entries but never represent them as a valid total.
            this.conflict.hidden = !this.ambiguous(inputs);
            this.output.value = this.conflict.hidden ? String(inputs.reduce((score, key, i) =>
                score + (this.view.read(key) ? weights[i] : 0), 0)) : '';
        }
    }

    popup(panel, label, aid, button) {
        // Only the inert aid page is copied. No chart data, form handler, or package URL.
        const popup = window.open('', '_blank', 'popup,width=' + aid.width + ',height=' + aid.height +
            ',resizable=yes,scrollbars=yes');
        if (!popup) return window.alert('The visual aid window was blocked. Allow popups and try again.');
        const doc = popup.document;
        doc.title = label;
        doc.documentElement.lang = document.documentElement.lang;
        const unavailable = () => {
            const notice = doc.createElement('p');
            notice.setAttribute('role', 'alert');
            notice.textContent = 'Could not display the complete visual aid. Close this window and reopen the form.';
            doc.body.replaceChildren(notice);
        };
        for (const sheet of document.head.querySelectorAll('link[rel="stylesheet"]')) {
            const copy = doc.importNode(sheet, false);
            copy.href = sheet.href;
            copy.addEventListener('error', unavailable, {once: true});
            doc.head.append(copy);
        }
        const body = doc.importNode(panel, true);
        for (const image of body.querySelectorAll('img')) image.addEventListener('error', unavailable, {once: true});
        body.hidden = false;
        const wrapper = doc.createElement('main');
        wrapper.id = 'sheet';
        wrapper.className = 'simple guide-popup';
        wrapper.append(body);
        doc.body.replaceChildren(wrapper);
        popup.addEventListener('pagehide', () => button.focus(), {once: true});
        popup.focus();
    }
}
