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
import {calendarButton, monthNamed, typedAnswer} from './controls.js';
import {pickDate} from './date-picker.js';
import {confirm, showDialog} from './dialogs.js';
import {el, freeId, withWords} from './dom.js';
import {equal, formatValue, parseValue, references} from './expression.js';
import {say, show} from './messages.js';
import {expression, isRecorded, isStorable, lengthOf, NULL} from './model.js';

/** A day, a month or a year, as the operation takes them. The clinician can type another separator, and a month without its zero. */
const PARTIAL = {type: 'string', control: {date: {accept: 'partial', separator: '-'}}};
const written = text => text.replace(/^(\d{4})[-/.](\d{1,2})$/, (all, year, month) => year + '-' + month.padStart(2, '0'));

/** Choices of a field: rows of an operation first, then the fixed ones. A choice without a value cannot be taken. */
function choicesOf({from, options = []}, {model, view}, scope) {
    const rows = from === undefined || model.lack(from.rows, scope) !== null ? [] : model.value(from.rows, scope) ?? [];
    const inside = row => ({...scope, variables: {...scope.variables, row}});
    return [...rows.map(row => ({label: show(model.value(from.label, inside(row))), value: model.value(from.value, inside(row))})),
        ...options.map(({label, value}) => ({label: view.wording(label, scope), value}))];
}

/**
 * One field of the window. What was entered in it stays when it is not offered for a while, so that a changed mind costs
 * nothing, but then it has no value.
 */
class Field {
    isOffered = false;
    #opened;
    #chosen = null;

    constructor(definition, tools, scope) {
        const {model, view} = tools;
        const {id, label, type, required = false, maxLength, unit, value, from, when} = definition;
        Object.assign(this, {id, type, required, maxLength, when, model});
        this.name = view.wording(label, scope);
        // The words and the rules of a typed answer, for a question that no record has.
        this.cell = {question: type === 'partialDate' ? PARTIAL : {type: type === 'text' ? 'string' : type, control: {}}, base: NULL};
        this.isDate = type === 'date' || type === 'partialDate';
        const given = value === undefined || model.lack(value, scope) !== null ? null : model.value(value, scope);
        this.error = el('span', {class: 'nf-error', role: 'alert', id: freeId('nf-entry-error')});
        this.choices = type === 'choice' ? choicesOf(definition, tools, scope) : [];
        const remarks = [];
        if (from !== undefined) {
            const isLacking = model.lack(from.rows, scope) !== null;
            remarks.push(...isLacking ? model.ownWords(from.rows) ?? [say('dialog.unavailable')] : [...model.remarksOf(from.rows), ...this.choices.length ? [] : [say('dialog.nothing')]]);
        }
        if (value !== undefined && model.lack(value, scope) !== null) remarks.push(say('dialog.unavailable'));
        const about = [unit === undefined ? null : el('span', {class: 'nf-entry-unit', text: view.wording(unit, scope), id: freeId('nf-entry-unit')}),
            ...remarks.map(text => el('span', {class: 'nf-lack', text, id: freeId('nf-entry-remark')}))].filter(Boolean);
        this.#draw(definition, given, about);
        this.main.setAttribute('aria-describedby', [...about, this.error].map(node => node.id).join(' '));
        this.root.append(this.error);
        /** Said in the place of the field when nobody knows whether it is to be offered. */
        this.unknown = el('p', {class: 'nf-lack', hidden: true, text: this.name + ': ' + say('dialog.unavailable')});
        this.#opened = this.#state;
    }

    #draw({control}, given, about) {
        const {type, name, required} = this;
        const id = freeId('nf-entry');
        const label = tag => el(tag, {class: 'nf-entry-label' + (required ? ' nf-entry-required' : ''), ...tag === 'label' ? {for: id} : {id}, text: name});
        const isGiven = ({value}) => given !== null && value !== null && equal(value, given);
        if (type === 'boolean') {
            this.main = el('input', {type: 'checkbox', checked: given === true, id});
            this.inputs = [this.main];
            this.root = el('div', {class: 'nf-entry'}, el('label', {}, ...withWords(this.main, name)), ...about);
        } else if (type === 'choice' && control === 'radio') {
            const group = freeId('nf-entry-choice');
            this.inputs = this.choices.map((choice, index) => el('input', {type: 'radio', name: group, value: index, checked: isGiven(choice), disabled: choice.value === null}));
            this.main = el('span', {class: 'nf-choices', role: 'radiogroup', 'aria-labelledby': id, 'aria-required': required ? 'true' : null},
                ...this.inputs.map((input, index) => el('label', {class: 'nf-choice'}, ...withWords(input, this.choices[index].label))));
            this.#chosen = this.inputs.find(input => input.checked) ?? null;
            if (!required) this.inputs.forEach(input => this.#clearWith(input));
            this.root = el('div', {class: 'nf-entry'}, label('span'), this.main, ...about);
        } else if (type === 'choice') {
            // Without an empty choice the first one would look like an answer.
            this.main = el('select', {class: 'form-select form-select-sm', id, 'aria-required': required ? 'true' : null}, el('option', {value: ''}),
                ...this.choices.map((choice, index) => el('option', {value: index, text: choice.label, disabled: choice.value === null})));
            const now = this.choices.findIndex(isGiven);
            this.main.value = now < 0 ? '' : String(now);
            this.inputs = [this.main];
            this.root = el('div', {class: 'nf-entry'}, label('label'), this.main, ...about);
        } else {
            const hint = !this.isDate ? null : type === 'date' ? say('date.year-first', {separator: '-'}) : say('date.partial');
            this.main = el('input', {type: 'text', class: 'form-control form-control-sm', id, autocomplete: 'off', 'aria-required': required ? 'true' : null,
                inputmode: type === 'decimal' ? 'decimal' : null, placeholder: hint, size: Math.max(20, hint?.length ?? 0)});
            this.main.value = given === null ? '' : show(given);
            this.inputs = [this.main];
            this.calendar = this.isDate ? calendarButton(() => this, name) : null;
            this.root = el('div', {class: 'nf-entry'}, label('label'), el('span', {class: 'nf-entry-control'}, this.main, this.calendar), ...about);
        }
    }

    /** A choice that need not be made can be taken back, like that of a question. */
    #clearWith(input) {
        const clear = () => {
            input.checked = false;
            input.dispatchEvent(new Event('change', {bubbles: true}));
        };
        input.addEventListener('click', event => { if (this.#chosen === input && event.detail < 2) clear(); });
        input.addEventListener('keydown', event => { if ((event.key === 'Delete' || event.key === 'Backspace') && input.checked) clear(); });
    }

    /** Opens the calendar. Nobody waits for it: what goes wrong in it is said where the text is typed. */
    openPicker(at) {
        const {state, text} = this.#typed;
        const day = state === 'VALUE' && parseValue('date', text) !== null ? text : null;
        const near = day === null && state === 'VALUE' ? formatValue(monthNamed(text)) : null;
        pickDate({value: day, near, today: this.model.today, at}).then(day => {
            if (day === null) return;
            this.main.value = day;
            for (const type of ['input', 'change']) this.main.dispatchEvent(new Event(type, {bubbles: true}));
            this.main.focus();
        }).catch(error => this.#say(say('fatal.command', {detail: error.message})));
    }

    get #typed() {
        const typed = typedAnswer(this.cell, this.main.value.trim());
        return this.type === 'partialDate' && typed.state === 'VALUE' ? {...typed, text: written(typed.text)} : typed;
    }

    /** What the controls show, whether or not it is an answer. */
    get #state() { return this.inputs.map(({type, checked, value}) => type === 'checkbox' || type === 'radio' ? checked : value).join('\n'); }

    get isChanged() { return this.#state !== this.#opened; }

    get value() {
        if (!this.isOffered) return null;
        if (this.type === 'boolean') return this.main.checked;
        if (this.type === 'choice') {
            const index = this.inputs.length === 1 && this.main.localName === 'select' ? this.main.value : this.inputs.find(input => input.checked)?.value ?? '';
            return index === '' ? null : this.choices[index].value;
        }
        const typed = this.#typed;
        return isRecorded(typed) ? parseValue(this.type === 'partialDate' ? 'text' : this.type, typed.text) : null;
    }

    get #problem() {
        if (!this.isOffered) return '';
        if (this.main.localName === 'input' && this.type !== 'boolean') {
            const {state, problem} = this.#typed;
            if (state === 'INVALID') return problem;
            if (!isStorable(this.main.value.trim())) return say('problem.characters');
            const used = lengthOf(this.main.value.trim());
            if (this.maxLength !== undefined && used > this.maxLength) return say('problem.length', {used, limit: this.maxLength});
        }
        return this.required && this.value === null ? say('problem.required') : '';
    }

    #say(problem) {
        if (this.error.textContent !== problem) this.error.textContent = problem;
        if (problem) this.main.setAttribute('aria-invalid', 'true');
        else this.main.removeAttribute('aria-invalid');
    }

    /** Shows what is wrong. While somebody is still entering something, a message only goes away. @return whether something is wrong */
    check({isTyping = false} = {}) {
        const problem = this.#problem;
        if (!isTyping || !problem) this.#say(problem);
        return problem !== '';
    }

    /** Offers the field as its condition says for the entries before it. */
    offer(scope) {
        const isUnknown = this.model.lack(this.when, scope) !== null;
        this.isOffered = this.model.holds(this.when, scope);
        this.root.hidden = !this.isOffered;
        this.unknown.hidden = !isUnknown;
        if (!this.isOffered) this.#say('');
        this.#chosen = this.inputs.find(input => input.checked) ?? null;
    }

    lock(isLocked) {
        for (const [index, input] of this.inputs.entries()) input.disabled = isLocked || input.type === 'radio' && this.choices[index].value === null;
        if (this.calendar) this.calendar.disabled = isLocked;
    }

    focus() { (this.inputs.find(input => input.checked) ?? this.inputs.find(input => !input.disabled) ?? this.main).focus(); }
}

/** Values for the operation. One that reads nothing but fields that are not offered is not sent, because nobody could enter it. */
function inputOf({input = {}, as}, fields) {
    const isLeftOut = json => {
        const read = references(expression(json).code);
        return read.length > 0 && read.every(({kind, name, field}) => kind === 'var' && name === as && fields.some(({id, isOffered}) => id === field && !isOffered));
    };
    return Object.fromEntries(Object.entries(input).filter(([, json]) => !isLeftOut(json)));
}

/**
 * The window of the step "enter": fields for something that belongs elsewhere in the chart and has no place in the record.
 * With an operation its button makes the entry, and the window stays open until CARLOS has confirmed it.
 */
export class EntryWindow {
    #fields;
    #sections;
    #pending = null;
    #isBusy = false;
    #isEnded = false;
    #isOver = false;

    /**
     * @param tools model and view of the form
     * @param carryOut makes the entry: receives the values of the step and gives {isDone}, or {text, isUnknown, isEnded}
     */
    constructor(step, tools, scope, carryOut) {
        const {view} = tools;
        this.step = step;
        this.model = tools.model;
        this.carryOut = carryOut;
        this.title = view.wording(step.title, scope);
        this.label = step.accept !== undefined ? view.wording(step.accept, scope) : say(step.operation === undefined ? 'dialog.ok' : 'action.save');
        this.#sections = step.sections.map(({title, fields}) => {
            const own = fields.map(definition => new Field(definition, tools, scope));
            const nodes = own.flatMap(({unknown, root}) => [unknown, root]);
            return {fields: own, root: title === undefined ? el('div', {class: 'nf-entry-section'}, ...nodes)
                : el('fieldset', {class: 'nf-entry-section'}, el('legend', {text: view.wording(title, scope)}), ...nodes)};
        });
        this.#fields = this.#sections.flatMap(({fields}) => fields);
        this.scope = {...scope, variables: {...scope.variables}};
        this.#follow();
    }

    /** Whether something would be lost with the window. */
    get isChanged() { return !this.#isOver && this.#fields.some(field => field.isChanged); }

    get values() { return Object.fromEntries(this.#fields.map(({id, value}) => [id, value])); }

    /** Each condition sees the entries before its field, and nothing of those after it. */
    #follow() {
        const values = Object.fromEntries(this.#fields.map(({id}) => [id, null]));
        this.scope.variables[this.step.as] = values;
        for (const field of this.#fields) {
            field.offer(this.scope);
            values[field.id] = field.value;
        }
        for (const {root, fields} of this.#sections) root.hidden = fields.every(field => field.root.hidden && field.unknown.hidden);
    }

    /** @return the entries, or null when the window was closed without them */
    async open() {
        const {title, step} = this;
        const status = el('p', {class: 'nf-entry-status', role: 'alert'});
        const body = el('div', {class: 'nf-entries'}, ...this.#sections.map(({root}) => root));
        body.addEventListener('input', () => this.#follow());
        body.addEventListener('change', () => this.#follow());
        for (const field of this.#fields) {
            field.root.addEventListener('input', () => field.check({isTyping: true}));
            field.root.addEventListener('change', () => field.check());
        }
        let buttons;
        const show = (text, isError) => {
            status.textContent = text;
            status.classList.toggle('nf-error', isError);
            if (text) status.scrollIntoView({block: 'nearest'});
        };
        const send = async () => {
            // The scope of the values is that of the first attempt. Every other one repeats exactly this request.
            this.#pending ??= {input: inputOf(step, this.#fields), scope: this.scope};
            this.#isBusy = true;
            this.#fields.forEach(field => field.lock(true));
            buttons.forEach(button => button.setAttribute('aria-disabled', 'true'));
            show(say('state.saving'), false);
            const {isDone, isUnknown, isEnded, text} = await this.carryOut(this.#pending);
            this.#isBusy = false;
            if (isDone) return true;
            buttons.forEach(button => button.removeAttribute('aria-disabled'));
            show(text, true);
            const [leave, accept] = buttons;
            if (!isUnknown) {
                this.#pending = null;
                this.#fields.forEach(field => field.lock(false));
                return false;
            }
            leave.textContent = say('dialog.close');
            accept.textContent = say('invoke.retry');
            this.#isEnded = isEnded;
            accept.hidden = isEnded;
            if (isEnded) leave.focus();
            return false;
        };
        const accept = async () => {
            if (this.#isBusy) return false;
            if (!this.#pending) {
                this.#follow();
                const wrong = this.#fields.filter(field => field.check());
                if (wrong.length) {
                    wrong[0].focus();
                    return false;
                }
            }
            if (step.operation !== undefined && !await send()) return false;
            this.#isOver = true;
            return {values: this.scope.variables[step.as]};
        };
        try {
            const result = await showDialog({title, body: [body], mayClose: () => this.#mayClose(),
                // A key pressed in a field must not make an entry in the chart: the button is its confirmation.
                buttons: [{label: say('dialog.cancel'), value: null}, {label: this.label, primary: true, isDeliberate: step.operation !== undefined, accept}],
                opened: dialog => {
                    const footer = dialog.querySelector('.nf-dialog-buttons');
                    footer.before(status);
                    buttons = [...footer.children];
                    this.#fields.find(({isOffered}) => isOffered)?.focus();
                }});
            return result?.values ?? null;
        } finally {
            this.#isOver = true;
        }
    }

    async #mayClose() {
        if (this.#isBusy) return false;
        // The page above the form still knows a request without an answer and can repeat it.
        if (!this.isChanged || this.#pending && !this.#isEnded) return true;
        return confirm(say('enter.leave'), {title: this.title, accept: say('dialog.close'), refuse: say('exit.stay')});
    }
}
