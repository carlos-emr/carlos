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
import {compareDecimals, Day, formatDate, formatDecimal, formatValue, parseDate, parseDecimal, parseValue} from './expression.js';
import {el, freeId, icon, withWords} from './dom.js';
import {pickDate} from './date-picker.js';
import {answer, datePattern, invalid, isRecorded, lineFeeds, NULL, oneLine, showDate} from './model.js';
import {currentLanguage, say, words} from './messages.js';

/** Control of a question for which the package names none. */
const DEFAULTS = {boolean: 'yesno', string: 'text', text: 'textarea', date: 'date', decimal: 'number', choice: 'select'};
const ENTRY = new Set(['text', 'textarea', 'date', 'number']);
/** A year, or a year and a month, as the server and the date expressions read them: the year is first in every date order. */
const PARTIAL = /^(\d{4})(?:[-/.](?:0?[1-9]|1[0-2]))?$/;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const PLAIN_NUMBER = /^[+-]?\d+(?:\.\d+)?$/;

function controlKind({id, type, control}, option) {
    const kind = control.control ?? (type === 'choice' && option !== undefined ? 'radio' : DEFAULTS[type]);
    const isKnown = ENTRY.has(kind) ? type !== 'boolean' && type !== 'choice'
        : kind === 'checkbox' || kind === 'yesno' ? type === 'boolean'
        : kind === 'select' ? type === 'choice'
        : kind === 'radio' ? type === 'choice' || type === 'boolean' : kind === 'hidden' || kind === 'readout';
    if (!isKnown) throw new Error('Unknown control ' + kind + ' of ' + id);
    return kind;
}

/** Pattern of a typed date in the words of the form language. */
function dateHint(question) {
    const separator = /[^a-z]/i.exec(datePattern(question))[0];
    return say('date.' + (question.control.date?.order ?? 'year-first'), {separator});
}

function dateAnswer(question, text) {
    const {order = 'year-first', accept = 'date', minYear = 1000, maxYear = 9999} = question.control.date ?? {};
    const given = text.trim();
    // Year, month and day with dashes cannot mean another day in any order, and the original pages read it everywhere.
    const day = ISO_DATE.test(given) ? parseValue('date', given) : parseDate(given, order);
    const partial = accept === 'partial' ? PARTIAL.exec(given) : null;
    if (!day && !partial) return accept === 'text' ? answer(text)
        : invalid(text, say(accept === 'partial' ? 'problem.partialDate' : 'problem.date', {pattern: dateHint(question)}));
    const year = day?.year ?? Number(partial[1]);
    if (year < minYear || year > maxYear) return invalid(text, say('problem.dateRange', {min: minYear, max: maxYear}));
    return answer(!day ? given : question.type === 'date' ? formatValue(day) : showDate(question, day));
}

const MONTH_NAMES = new Map();

function monthNamesFor(language) {
    const key = language || 'en';
    let cached = MONTH_NAMES.get(key);
    if (!cached) {
        cached = Array.from({length: 12}, () => new Set());
        for (const style of ['long', 'short']) {
            try {
                const format = new Intl.DateTimeFormat(key, {timeZone: 'UTC', month: style});
                for (let index = 0; index < 12; index++) {
                    cached[index].add(format.format(new Date(Date.UTC(2000, index, 1))).toLowerCase());
                }
            } catch {
                // Ignore unsupported locale tags; formatDate patterns still apply.
            }
        }
        MONTH_NAMES.set(key, cached);
    }
    return cached;
}

/** First day of the month that a text such as "2001/03" or "Mar 2001" names, or null. The calendar opens there. */
export function monthNamed(text, writes, language) {
    const yearMatch = /\d{4}/.exec(text);
    const year = Number(yearMatch?.[0] ?? 0);
    if (!year) return null;
    const trimmed = text.trim().toLowerCase();
    const yearText = yearMatch[0];
    const patterns = [...new Set([writes, 'yyyy', 'yyyy/MM', 'yyyy-MM', 'MMM yyyy', 'MMMM yyyy'].filter(Boolean))];
    const names = monthNamesFor(language);
    const isNamed = (day, index) => {
        if (!day) return false;
        if (patterns.some(pattern => formatDate(day, pattern, language).toLowerCase() === trimmed)) return true;
        for (const name of names[index]) {
            if (trimmed === name + ' ' + yearText || trimmed === yearText + ' ' + name) return true;
        }
        return false;
    };
    return Array.from({length: 12}, (none, index) => Day.of(year, index + 1, 1)).find((day, index) => isNamed(day, index)) ?? null;
}

/** People who write in these languages use a comma for decimals. In English 1,000 is a thousand, so a comma is refused there. */
const DECIMAL_COMMA = /^(es|fr|pl|pt)\b/i;

function numberAnswer(question, text) {
    const {integerDigits = Infinity, fractionDigits = Infinity, min, max, exclusiveMin, signed, accept} = question.control.number ?? {};
    // A text question with accept="text" keeps what is typed as it is.
    const hasComma = accept !== 'text' && DECIMAL_COMMA.test(currentLanguage());
    const given = hasComma ? text.trim().replace(/^([^,.]*),([^,.]*)$/, '$1.$2') : text.trim();
    const number = parseDecimal(given);
    if (accept === 'text') return answer(text);
    if (number === null) return invalid(text, say('problem.number'));
    // Zeros at the end say nothing about the size of a number, and the chart holds weights such as 82.50.
    const [, digits = '', rawFraction = ''] = /^[+-]?(\d*)(?:\.(\d*))?$/.exec(given) ?? [];
    let fractionEnd = rawFraction.length;
    while (fractionEnd > 0 && rawFraction[fractionEnd - 1] === '0') fractionEnd--;
    const fraction = rawFraction.slice(0, fractionEnd);
    const whole = digits.replace(/^0+/, '');
    const against = limit => compareDecimals(number, parseDecimal(String(limit)));
    const problem = signed === false && against(0) < 0 ? say('problem.negative')
        : whole.length > integerDigits ? say('problem.whole', {whole: integerDigits})
        : fraction.length > fractionDigits ? fractionDigits === 0 ? say('problem.integer') : say('problem.fraction', {fraction: fractionDigits})
        : min !== undefined && exclusiveMin && against(min) <= 0 ? say('problem.above', {min})
        : min !== undefined && against(min) < 0 ? say('problem.minimum', {min})
        : max !== undefined && against(max) > 0 ? say('problem.maximum', {max}) : null;
    return problem ? invalid(text, problem) : answer(question.type === 'decimal' || !PLAIN_NUMBER.test(given) ? formatDecimal(number) : given);
}

function timeAnswer({seconds, compact}, text) {
    const given = text.trim();
    const match = (seconds ? /^(\d{1,2}):(\d{2})(?::(\d{2}))?$/ : /^(\d{1,2}):(\d{2})$/).exec(given) ??
        (compact ? (seconds ? /^(\d{2})(\d{2})(\d{2})?$/ : /^(\d{2})(\d{2})$/).exec(given) : null);
    if (!match || Number(match[1]) > 23 || Number(match[2]) > 59 || Number(match[3] ?? 0) > 59) return invalid(text, say(seconds ? 'problem.timeSeconds' : 'problem.time'));
    return answer([match[1].padStart(2, '0'), match[2], ...(seconds ? [match[3] ?? '00'] : [])].join(':'));
}

/** Answer that a typed text means for a question. */
export function typedAnswer({question, base}, text) {
    if (text === '') return NULL;
    // What was already in the record is never refused or rewritten because it breaks a rule of today.
    if (base.text !== null && lineFeeds(base.text) === text) return base;
    if (question.type === 'date' || question.control.date) return dateAnswer(question, text);
    if (question.type === 'decimal' || question.control.number) return numberAnswer(question, text);
    if (question.control.time) return timeAnswer(question.control.time, text);
    return answer(question.control.newline === 'blank' ? oneLine(text) : text);
}

/** Answer from a recorded text, such as one of a draft. A text that is no longer an answer is shown as invalid. */
export function canonicalAnswer(cell, text) {
    const {question: {type, options}} = cell;
    if (text === '') return ['string', 'text'].includes(type) ? answer('') : NULL;
    if (type === 'choice') return options.some(({code}) => code === text) ? answer(text) : invalid(text, say('problem.choice'));
    if (type === 'boolean') return parseValue(type, text) === null ? invalid(text, say('problem.choice')) : answer(text);
    return typedAnswer(cell, text);
}

/** Answer as people read it: in lists of questions and in places that are only read. */
export function answerText({question}, given) {
    if (given.state === 'ABSENT' || given.state === 'NULL' || given.state === 'BLANK') return '';
    if (given.state !== 'VALUE') return given.text;
    if (question.type === 'boolean') return say(given.text === 'true' ? 'answer.yes' : 'answer.no');
    if (question.type === 'choice') return question.options.find(({code}) => code === given.text)?.display ?? given.text;
    return question.type === 'date' ? showDate(question, parseValue('date', given.text)) : given.text;
}

/** What to say about a result that could not be calculated: [short, reason]. */
export function staleText(model, cell) {
    const key = isRecorded(cell.answer) ? 'answer.notRecalculated' : 'answer.notCalculated';
    return [say(key), say(key + (model.reasonOf(cell) === 'unreadable' ? 'Unreadable' : 'Hint'))];
}

/**
 * One place where a question is shown. A field and its mirrors show the same cell of the model; the view updates all of
 * them when it changes. {@code root} is the node for the page, {@code inputs} are the form controls in it.
 */
export class Control {
    #typing = false;
    #checked = null;
    #group = null;
    /** The group of each radio button. */
    #names = new Map();
    #note = null;

    constructor(view, cell, node, owner) {
        this.view = view;
        this.owner = owner;
        this.cell = cell;
        this.node = node;
        this.isMirror = node.kind === 'mirror';
        this.editable = !this.isMirror || node.editable === true;
        this.option = node.option;
        this.kind = controlKind(cell.question, node.option);
        this.inputs = [];
        this.root = this.#create(cell.question);
        const id = [this.isMirror ? 'm' : 'q', cell.id, cell.row?.key, node.option].filter(part => part !== undefined).join('-');
        for (const input of this.inputs.length ? this.inputs : [this.root]) {
            input.id = freeId(id);
            input.dataset.item = cell.id;
        }
        owner.add(() => {
            this.#note?.remove();
            this.#note = null;
            this.error?.remove();
            this.error = null;
        });
    }

    /** The element that a label names and that takes the focus. */
    get main() { return this.inputs[0] ?? this.root; }

    get isEntry() { return ENTRY.has(this.kind); }

    get #hasLines() { return /[\r\n]/.test(this.cell.answer.text ?? ''); }

    /** Whether an answer that came after the drawing has line breaks for which this box has no place. */
    get isOutgrown() { return this.kind === 'text' && this.main.localName === 'input' && this.#hasLines; }

    #create(question) {
        const {size, rows, cols, wrap, placeholder} = question.control;
        const hint = placeholder === undefined ? undefined : this.view.wording(placeholder, {row: this.cell.row});
        const area = attributes => this.#entry(el('textarea', {placeholder: hint, wrap, ...attributes}));
        const input = attributes => this.#entry(el('input', {type: 'text', autocomplete: 'off', size, placeholder: hint, ...attributes}));
        switch (this.kind) {
            case 'textarea': return area({rows, cols});
            // A one-line input drops line breaks, and with them a part of what is stored.
            case 'text': return this.#hasLines ? area({rows: 1, cols: size}) : input();
            case 'date': return input();
            case 'number': return input({inputmode: 'decimal'});
            case 'checkbox':
                return this.#choice(el('input', {type: 'checkbox'}), checked => checked ? answer('true') : this.view.model.unset(this.cell));
            case 'yesno':
                return this.option === undefined ? this.#radios([['true', say('answer.yes')], ['false', say('answer.no')]]) : this.#radio(this.#yesOrNo());
            case 'radio':
                if (question.type === 'boolean') return this.#radio(this.option === undefined ? 'true' : this.#yesOrNo());
                if (this.option === undefined) return this.#radios(question.options.map(({code, display}) => [code, display]));
                if (!question.options.some(({code}) => code === this.option)) throw new Error('Unknown option of ' + question.id);
                return this.#radio(this.option);
            case 'select': return this.#select(question);
            case 'hidden': return el('input', {type: 'hidden'});
            default: return el('output');
        }
    }

    #yesOrNo() {
        if (this.option !== 'yes' && this.option !== 'no') throw new Error('Unknown option of ' + this.cell.id);
        return this.option === 'yes' ? 'true' : 'false';
    }

    #entry(input) {
        this.inputs.push(input);
        input.addEventListener('input', () => {
            this.#typing = true;
            this.view.edit(this.cell, typedAnswer(this.cell, input.value));
        });
        for (const type of ['change', 'blur']) input.addEventListener(type, () => {
            this.#typing = false;
            this.view.settled(this.cell);
        });
        const {date, newline} = this.cell.question.control;
        if (date?.typed === false) {
            input.addEventListener('click', () => this.openPicker());
            input.addEventListener('keydown', event => {
                if (event.key === 'Delete' || event.key === 'Backspace') this.enter('');
                else if (event.key === 'Enter' || event.key === ' ') this.openPicker();
                else return;
                event.preventDefault();
            });
        }
        if (input.localName === 'textarea' && newline === 'shift-enter') input.addEventListener('keydown', event => {
            if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) event.preventDefault();
        });
        return input;
    }

    /** Puts a text into the control as if it had been typed, so that everything that follows a typed answer happens. */
    enter(text) {
        if (this.main.disabled || this.isLocked) return;
        this.main.value = text;
        this.main.dispatchEvent(new Event('input', {bubbles: true}));
        this.main.dispatchEvent(new Event('change', {bubbles: true}));
    }

    #choice(input, chosen) {
        this.inputs.push(input);
        input.addEventListener('change', () => {
            this.view.edit(this.cell, chosen(input.checked));
            this.view.settled(this.cell);
        });
        return input;
    }

    #radio(value) {
        const {cell, view} = this;
        const input = this.#choice(el('input', {type: 'radio', value}), () => answer(value));
        this.#names.set(input, view.radioName(this, value));
        // The second click of a double click must not take back what the first one chose.
        input.addEventListener('click', event => {
            if (this.#checked !== input || event.detail > 1) return;
            if (this.#isContradicted(value)) this.#decide();
            // Choosing what is only suggested confirms it. It is not yet a choice that a click could take back.
            else if (view.model.isAwaiting(cell)) this.#confirm();
            else this.#clear();
        });
        input.addEventListener('keydown', event => {
            if (event.key === 'Delete' || event.key === 'Backspace') this.#clear();
            // The browser does nothing with the space bar at a button that is already ticked.
            else if (event.key === ' ' && this.#checked === input) {
                if (this.#isContradicted(value)) {
                    event.preventDefault();
                    this.#decide();
                } else if (view.model.isAwaiting(cell)) {
                    event.preventDefault();
                    this.#confirm();
                }
            }
        });
        return input;
    }

    /** Whether this is a yes beside another one that excludes it. */
    #isContradicted(value) { return value === 'true' && this.view.model.contradictionsOf(this.cell).length > 0; }

    /** The record holds several answers that exclude each other, and the clinician chooses this one. */
    #decide() {
        const {cell, view} = this;
        if (this.isLocked || !this.gate.enabled) return;
        view.edit(cell, cell.answer);
        view.settled(cell);
    }

    #clear() {
        const {cell, view} = this;
        if (this.isLocked || !this.gate.enabled || !view.model.isClearable(cell) || !isRecorded(cell.answer)) return;
        view.edit(cell, this.kind === 'radio' && cell.question.type === 'boolean' ? view.model.unset(cell) : NULL);
        view.settled(cell);
        view.announce(say('answer.option', {question: view.nameOf(cell), option: say('answer.none')}));
    }

    /** Takes over a suggested answer as it is. */
    #confirm() {
        if (this.isLocked || !this.gate.enabled) return;
        this.view.model.confirm(this.cell);
        this.view.settled(this.cell);
    }

    #radios(options) {
        this.#group = el('span', {class: 'nf-choices', role: 'radiogroup'},
            ...options.map(([value, label]) => el('label', {class: 'nf-choice'}, ...withWords(this.#radio(value), label))));
        return this.#group;
    }

    #select({control, options, required}) {
        // Without an empty choice an unanswered question shows no choice at all, never the first one.
        const blank = control.blank !== undefined ? words(control.blank) : control.control === undefined && !required ? '' : undefined;
        const input = el('select', {}, blank === undefined ? null : el('option', {value: '', text: blank}),
            ...options.map(({code, display}) => el('option', {value: code, text: display})));
        this.inputs.push(input);
        input.addEventListener('change', () => {
            this.view.edit(this.cell, input.value === '' && blank !== undefined ? NULL : answer(input.value));
            this.view.settled(this.cell);
        });
        return input;
    }

    /** Opens the calendar. Nobody waits for it, so what goes wrong in it is said here. */
    openPicker(at) { this.#pick(at).catch(error => this.view.commands.session.fail(error)); }

    async #pick(at = this.main) {
        const {cell, view} = this;
        if (this.main.disabled || this.isLocked) return;
        const {minYear, maxYear} = cell.question.control.date ?? {};
        const {type, control} = cell.question;
        const day = cell.answer.state !== 'VALUE' ? null
            : type === 'date' ? cell.value : parseDate(cell.answer.text, control.date?.order ?? 'year-first');
        const {writes} = control.date ?? {};
        const {language} = view.model.data.form;
        const near = day || !isRecorded(cell.answer) ? null : monthNamed(cell.answer.text, writes, language);
        const chosen = await pickDate({value: formatValue(day), near: formatValue(near), today: view.model.today, minYear, maxYear, at});
        if (chosen === null) return;
        const picked = parseValue('date', chosen);
        this.enter(chosen === '' ? '' : writes ? formatDate(picked, writes, language) : showDate(cell.question, picked));
        this.main.focus();
    }

    /** Shows the answer and what the rules allow now. */
    update() {
        const {cell, inputs, kind} = this;
        const {answer: now, question} = cell;
        const gate = this.gate = this.view.model.gate(cell);
        this.isLocked = gate.locked || !this.editable;
        const isForeign = now.state === 'UNREPRESENTED' || question.type === 'choice' && now.state === 'VALUE' && !question.options.some(({code}) => code === now.text);
        if (this.isEntry) {
            const [input] = inputs;
            // Typing goes on undisturbed as long as the text means the answer that is recorded.
            const typed = this.#typing ? typedAnswer(cell, input.value) : null;
            const text = answerText(cell, now);
            if (!(typed?.state === now.state && typed.text === now.text) && lineFeeds(input.value) !== lineFeeds(text)) input.value = text;
            input.readOnly = this.isLocked || question.control.date?.typed === false;
            input.disabled = !gate.enabled;
        } else if (kind === 'readout') this.root.textContent = answerText(cell, now);
        else if (kind === 'hidden') this.root.value = answerText(cell, now);
        else if (kind === 'select') {
            const [input] = inputs;
            input.querySelector('[data-stored]')?.remove();
            if (isForeign) input.prepend(el('option', {value: now.text, text: say('answer.stored', {value: now.text}), 'data-stored': true}));
            if (isForeign) input.selectedIndex = 0;
            else if (isRecorded(now)) input.value = now.text;
            else input.selectedIndex = input.options[0]?.value === '' ? 0 : -1;
            input.disabled = this.isLocked || !gate.enabled;
        } else {
            this.#checked = null;
            // The browser keeps one button of a group ticked. Answers that contradict each other are all shown.
            const own = this.view.model.contradictionsOf(cell).length ? '|' + cell.id : '';
            for (const [input, name] of this.#names) if (input.name !== name + own) input.name = name + own;
            for (const input of inputs) {
                input.checked = now.state === 'VALUE' && now.text === (kind === 'checkbox' ? 'true' : input.value);
                if (input.checked && input.type === 'radio') this.#checked = input;
                input.disabled = this.isLocked || !gate.enabled;
            }
        }
        // A single radio button cannot be required, only its group.
        const owner = this.#group ?? (inputs[0]?.type === 'radio' ? null : inputs[0]);
        if (gate.required) owner?.setAttribute('aria-required', 'true');
        else owner?.removeAttribute('aria-required');
        this.#remark(isForeign, now.text);
    }

    /** Tells what is unusual about the shown value, in words: a value that is no answer, or a result that is not current. */
    #remark(isForeign, text) {
        const {cell, view} = this;
        const state = view.model.resultState(cell);
        const isKept = !isForeign && cell.base.state === 'UNREPRESENTED';
        const isSuggested = view.model.isSuggested(cell);
        const isReturned = view.model.returned.has(cell);
        const {isUnavailable} = this.gate;
        const storedText = view.model.storedText(cell);
        const isFirst = isUnavailable || !this.isMirror && view.controlsOf(cell).find(control => !control.isMirror) === this;
        if (!isFirst || !(isForeign || isKept || state || isSuggested || isUnavailable || isReturned || storedText !== null)) {
            this.#note?.remove();
            this.#note = null;
            return;
        }
        const canEdit = !this.isLocked && this.gate.enabled;
        // The same remark is not drawn again: its button may have the focus, or be pressed right now.
        const content = [(isForeign || this.kind === 'hidden') && text, isKept, state, isSuggested, isReturned, isRecorded(cell.answer), state === 'stale' && view.model.reasonOf(cell), cell.replaced, storedText, canEdit].join('|');
        if (this.#note?.dataset.content === content) return;
        this.#note ??= el('span', {class: 'nf-own nf-remark', id: freeId('nf-remark')});
        this.#note.dataset.content = content;
        const act = (label, action, name) => canEdit ? [' ', el('button', {type: 'button', class: 'nf-link', text: label, 'aria-label': name, on: {click: action}})] : [];
        this.#note.classList.toggle('nf-warning', state === 'stale' || !state && isSuggested);
        this.#note.classList.toggle('nf-returned', isReturned);
        // Where the answer itself has no visible place, the words need one. Below a line of several questions they name theirs.
        const around = this.root.closest('td, th, div, p, li, fieldset');
        const isAlone = !around || [...around.querySelectorAll('[data-item]')].every(({dataset}) => dataset.item === cell.id);
        const what = this.kind === 'hidden' ? [view.nameOf(cell) + ': ' + view.wordsOf(cell) + '. '] : isAlone ? [] : [view.nameOf(cell) + ': '];
        this.#note.replaceChildren(...what, ...isUnavailable ? [view.model.damaged.has(cell.id) ? el('span', {class: 'nf-lack', text: say('unreadable.hint')})
                : el('span', {class: 'nf-lack', text: say('value.unavailable'), title: say('unavailable.hint')})]
            : isForeign ? [el('span', {text: say('answer.stored', {value: text}), title: say('answer.storedHint')})]
            : isKept ? act(say('answer.keepStored'), () => { view.edit(cell, cell.base); view.settled(cell); })
            : state === 'stale' ? this.#staleWords()
            : isSuggested && cell.waiting === null ? [say('answer.suggestedResult')]
            : isSuggested ? [say('answer.suggested'), ...act(say('answer.confirm'), () => {
                this.#confirm();
                this.main.focus();
            }, say('answer.option', {question: view.nameOf(cell), option: say('answer.confirm')}))]
            : isReturned ? [say('answer.returned')]
            : state === 'replaced' ? [view.replacedText(cell)]
            : !state ? [say('answer.stored', {value: storedText})]
            : [say('answer.manual'), ...act(say('answer.recalculate'), () => view.model.calculate([cell.id]))]);
        if (!this.#note.isConnected && this.root.parentNode) (this.root.closest('label') ?? this.root).after(this.#note);
    }

    /** Short words beside the value; the reason is a tooltip and part of what a screen reader says. */
    #staleWords() {
        const [text, hint] = staleText(this.view.model, this.cell);
        return [icon('triangle-exclamation'), el('span', {text: ' ' + text, title: hint}), el('span', {class: 'visually-hidden', text: '. ' + hint})];
    }

    get remark() { return this.#note; }
}

/** Calendar button beside a date control, or wherever a package places the icon. */
export const calendarButton = (find, name, label, picture = 'calendar-days') => el('button', {
    type: 'button', class: 'nf-calendar-button', 'aria-label': label || say('date.choose', {question: name}), title: label || say('date.title'),
    on: {click: event => find()?.openPicker(event.currentTarget)}
}, icon(picture));

/** Proposed texts under a control. The clinician can always type something else. */
export class Suggestions {
    #active = -1;

    constructor(control, choices) {
        this.control = control;
        this.choices = choices.map(choice => typeof choice === 'string' ? {label: choice, value: choice} : {...choice, label: words(choice.label)});
        const {main} = control;
        this.list = el('div', {class: 'nf-suggestions', role: 'listbox', id: freeId(main.id + '-choices'), hidden: true, 'aria-label': say('dialog.choose')});
        for (const [name, value] of Object.entries({role: 'combobox', 'aria-autocomplete': 'list', 'aria-expanded': 'false', 'aria-controls': this.list.id}))
            main.setAttribute(name, value);
        main.addEventListener('click', () => this.open(''));
        main.addEventListener('input', () => { if (document.activeElement === main) this.open(main.value); });
        main.addEventListener('blur', () => this.close());
        main.addEventListener('keydown', event => this.#key(event));
        // The focus stays in the control, so a choice is one step for mouse and keyboard.
        this.list.addEventListener('mousedown', event => event.preventDefault());
        this.list.addEventListener('click', event => {
            const option = event.target.closest('[role=option]');
            if (option) this.#choose(option);
        });
        document.body.append(this.list);
    }

    open(text) {
        const {main} = this.control;
        if (main.readOnly || main.disabled) return;
        const wanted = text.trim().toLowerCase();
        const found = this.choices.filter(({label, value}) => !wanted || label.toLowerCase().includes(wanted) || value.toLowerCase().includes(wanted));
        this.list.replaceChildren(...found.map(({label, value}, index) =>
            el('div', {role: 'option', id: this.list.id + '-' + index, text: label, 'data-value': value, 'aria-selected': 'false'})));
        this.#active = -1;
        main.removeAttribute('aria-activedescendant');
        this.list.hidden = !found.length;
        main.setAttribute('aria-expanded', String(found.length > 0));
        if (!found.length) return;
        const box = main.getBoundingClientRect();
        const {offsetHeight: height} = this.list;
        const isBelow = box.bottom + height <= innerHeight || box.top < height;
        this.list.style.setProperty('min-width', box.width + 'px');
        this.list.style.setProperty('left', Math.max(0, box.left + scrollX) + 'px');
        this.list.style.setProperty('top', (isBelow ? box.bottom : box.top - height) + scrollY + 'px');
    }

    close() {
        this.list.hidden = true;
        this.control.main.setAttribute('aria-expanded', 'false');
        this.control.main.removeAttribute('aria-activedescendant');
    }

    #choose(option) {
        this.control.enter(option.dataset.value);
        this.close();
    }

    #key(event) {
        if (event.key === 'ArrowDown' && this.list.hidden) this.open('');
        if (this.list.hidden) return;
        const options = [...this.list.children];
        if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
            options[this.#active]?.setAttribute('aria-selected', 'false');
            this.#active = event.key === 'ArrowDown' ? (this.#active + 1) % options.length : (Math.max(this.#active, 0) + options.length - 1) % options.length;
            const option = options[this.#active];
            option.setAttribute('aria-selected', 'true');
            option.scrollIntoView({block: 'nearest'});
            this.control.main.setAttribute('aria-activedescendant', option.id);
        } else if (event.key === 'Enter' && this.#active >= 0) this.#choose(options[this.#active]);
        else if (event.key === 'Escape') this.close();
        else return;
        event.preventDefault();
        event.stopPropagation();
    }

    remove() { this.list.remove(); }
}
