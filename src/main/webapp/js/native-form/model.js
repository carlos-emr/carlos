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
import {compile, equal, evaluate, formatDate, formatValue, isAnswer, parseDate, parseDecimal, parseValue, references} from './expression.js';
import {words} from './messages.js';

/*
 * Answers of one open form and everything that follows from them. This module knows nothing about the page: it can be
 * used and tested without a browser.
 *
 * An answer is {state, text} with the states of the specification, and ABSENT for a question without any stored value.
 * An answer that the clinician has not changed is never sent, whatever its state.
 */
const answerOf = (state, text) => Object.freeze({state, text});
export const ABSENT = answerOf('ABSENT', null);
export const NULL = answerOf('NULL', null);
export const BLANK = answerOf('BLANK', '');
const STATES = new Set(['NULL', 'BLANK', 'VALUE', 'UNREPRESENTED']);
const TYPES = {boolean: 'boolean', string: 'text', text: 'text', date: 'date', decimal: 'decimal', choice: 'text'};
const PARTS = {'year-first': ['yyyy', 'MM', 'dd'], 'day-first': ['dd', 'MM', 'yyyy'], 'month-first': ['MM', 'dd', 'yyyy']};
const BEHAVIOUR = new Set(['format', 'live', 'chartRefresh', 'derived', 'calculations', 'choices', 'dependencies', 'copies', 'checks', 'commands',
    'events', 'operations', 'lifecycle', 'links', 'prefill', 'effects']);
const UNAVAILABLE = new Set(['denied', 'failed']);
const ROUNDS = 100;
const NEW_ROW = 'new-';

export const isRecorded = answer => answer.state === 'VALUE' || answer.state === 'UNREPRESENTED';
/** Whether it answers the question. A text of blanks is stored, sent and compared as it is, but nobody has answered with it. */
export const isAnswered = answer => isRecorded(answer) && (answer.state !== 'VALUE' || isAnswer(answer.text));
/** Something is stored that is no answer of its question. In an expression it has no value, which is not the same as no answer. */
const isUnreadable = answer => answer.state === 'UNREPRESENTED';
export const same = (one, other) => one.state === other.state && one.text === other.text;
const list = value => value ?? [];
/** Length of a text as the server counts it: one for every character, also for one outside the basic plane. */
export const lengthOf = text => [...text].length;

/** What no record can hold: control characters except tab and line breaks, and half of a surrogate pair. The server says the same. */
const UNSTORABLE = /[^\t\n\r\x20-\x7e\x80-\ud7ff\ue000-\ufffd\u{10000}-\u{10ffff}]/u;
export const isStorable = text => !UNSTORABLE.test(text);

/** Answer with an exact text, null for "not answered". */
export const answer = text => text === null ? NULL : text === '' ? BLANK : answerOf('VALUE', text);

/** Text that was typed and is not a valid answer. It stays visible, blocks saving and counts as missing. */
export const invalid = (text, problem) => Object.freeze({state: 'INVALID', text, problem});

/** Pattern in which a date of this question is typed and shown, for example dd/MM/yyyy. */
export function datePattern({type, control}) {
    const {order = 'year-first', separator = type === 'date' ? '-' : '/'} = control.date ?? {};
    if (!Object.hasOwn(PARTS, order)) throw new Error('Unknown date order ' + order);
    return PARTS[order].join(separator);
}

export const showDate = (question, day) => formatDate(day, datePattern(question));

/** Value of a recorded text. A text question with a date or number control normally holds one; anything else there is missing. */
function valueOf(question, text) {
    const {type, control} = question;
    if (type !== 'string' && type !== 'text') return parseValue(TYPES[type], text);
    if (control.number) return parseDecimal(text.trim());
    if (control.date) return parseDate(text.trim(), control.date.order ?? 'year-first');
    return text === '' ? null : text;
}

/** Text in which a calculated or assigned value is recorded. */
export function textOf(question, value) {
    if (value === null) return null;
    const isDate = typeof value === 'object' && 'year' in value;
    return isDate && question.type !== 'date' && question.control.date ? showDate(question, value) : formatValue(value);
}

/** Answer from its pair of state and text in the page data. */
export function received(pair, id) {
    if (!pair) return ABSENT;
    const [state, text] = pair;
    if (!STATES.has(state)) throw new Error('Unknown answer state of ' + id);
    return state === 'NULL' ? NULL : state === 'BLANK' ? BLANK : answerOf(state, String(text));
}

/** Text of an answer as it was typed or stored, also when it is no value of its type; null when nothing is there. */
const writtenOf = ({text}) => text || null;
/** Questions whose answer or whose text something is made of. */
const IS_ITEM = /^(item|written|column):/;
const nameIn = key => key.slice(key.indexOf(':') + 1);
const itemsIn = sources => [...sources].filter(source => IS_ITEM.test(source)).map(nameIn);

/** A text as a text box holds it: a box knows one kind of line break, and a record can have others. */
export const lineFeeds = text => text.replace(/\r\n?/g, '\n');

/** An answer of one line has a blank for every line break. */
export const oneLine = text => lineFeeds(text).replaceAll('\n', ' ');

/** Whether two answers are one result. No result can be recorded in several ways. */
const sameResult = (one, other) => same(one, other) || !isRecorded(one) && !isRecorded(other);

/** Whether a dependency that ends takes the answers away. */
const isClearing = rule => rule.otherwise === 'clear' && rule.effect !== 'lock';

/** One question at one place: the only owner of its answer. */
class Cell {
    constructor(question, row, opened, initial) {
        this.question = question;
        this.row = row;
        this.opened = opened;
        /** A result, or its absence, that is not what the answers give now, because chart information that it needs is not available. */
        this.isStale = false;
        /** The clinician accepted at a save that this result is not the current one. */
        this.isAccepted = false;
        /** The record says of its own answer, which is `base`, that it is such a result. Another answer is none, and the recorded one is it again. */
        this.isOldInRecord = false;
        /** Typed instead of a result that could not be calculated. Only an explicit recalculation replaces it. */
        this.isManual = false;
        /** Text that stands in the place of a result without being the calculated one, and one that a result has replaced since the last save. */
        this.typed = null;
        this.replaced = null;
        /** Something that this result is made of got another value since the last save, so the recorded result no longer stands by itself. */
        this.isFollowing = false;
        /** For a prefilled answer that a save leaves out: the page whose save includes it, '' when none does. Otherwise null. */
        this.waiting = null;
        /** The clinician has taken over the prefilled answer, so it is sent although nothing is different. */
        this.isConfirmed = false;
        /** The answer that a dependency has cleared, as long as nothing else has changed this place since. */
        this.cleared = null;
        this.reset(initial ?? opened);
        /** What {"written": …} reads. It does not follow a text that is no value yet while somebody is still typing it. */
        this.written = writtenOf(this.answer);
        /** What this window showed at its opening. A save does not move it. */
        this.atOpening = this.base;
    }

    get id() { return this.question.id; }

    get isChanged() { return !same(this.answer, this.base); }

    /** The record holds exactly this answer. A result that was calculated at the opening can differ although nobody has changed anything. */
    get isInRecord() { return same(this.answer, this.opened); }

    /** The clinician has decided about it since the last save. */
    get isEdited() { return this.isChanged || this.isConfirmed; }

    /** The answer is another one than at the opening of this window, whether or not that is saved by now. */
    get isChangedHere() {
        return !same(this.answer, this.atOpening) && (isRecorded(this.answer) || isRecorded(this.atOpening) || this.answer.state === 'INVALID');
    }

    /** Makes an answer the untouched one. */
    reset(base) {
        this.base = base;
        this.baseValue = this.valueOf(base);
        this.answer = base;
        this.value = this.baseValue;
    }

    set(next) {
        this.answer = next;
        this.value = this.valueOf(next);
    }

    valueOf(given) {
        return given.state === 'VALUE' ? valueOf(this.question, given.text) : null;
    }
}

/** The row that an object with the values of a row was made from, so that what is drawn for each row can read its questions. */
const origins = new WeakMap();
export const rowOf = values => origins.get(values);

/** One occurrence of a repeating group. The object stays the same when the server gives a new row its key. */
class Row {
    constructor(key, group, values, isNew) {
        this.key = key;
        this.group = group.id;
        this.isNew = isNew;
        /** Key at the opening of this window, null for a row that was added later. */
        this.openedKey = isNew ? null : key;
        this.cells = new Map(group.items.map(question => [question.id, new Cell(question, this, received(values?.[question.id], question.id))]));
    }

    get values() {
        const values = Object.fromEntries([...this.cells].map(([id, cell]) => [id, cell.value]));
        origins.set(values, this);
        return values;
    }

    get isEmpty() {
        return [...this.cells.values()].every(cell => cell.answer.state !== 'INVALID' && !isAnswered(cell.answer));
    }
}

/**
 * What an expression can read at one place of the form. The scope is {row, items, variables, submission, moment, isUntouched}:
 * the row of a repeating group, the questions and the values that a command received, the submission that is being checked,
 * the facts of the moment for a command or a check, and whether the untouched answers count instead of those on the page.
 * Everything else keeps the day on which the form was opened.
 */
class Context {
    constructor(model, scope) {
        this.model = model;
        this.scope = scope ?? {};
    }

    get zone() { return this.model.data.clinic?.timeZone; }

    get locale() { return this.model.data.form.language; }

    item(id) {
        if (this.scope.values && Object.hasOwn(this.scope.values, id)) return this.scope.values[id];
        return this.model.cell(id, this.scope.row)?.value ?? null;
    }

    written(id) { return this.model.cell(id).written; }

    column(id) { return this.model.cells(id).map(cell => cell.value); }

    stored(id) {
        const cell = this.model.cell(id, this.scope.row);
        return cell ? cell.valueOf(cell.opened) : null;
    }

    fact(name) { return this.scope.moment?.[name] ?? this.model.facts.get(name) ?? null; }

    derived(name) { return this.model.derived.get(name) ?? null; }

    result(operation, field) {
        const rows = this.model.results.get(operation)?.rows ?? [];
        return field ? rows[0]?.[field] ?? null : rows;
    }

    parameter(name) { return this.model.parameters.get(name) ?? null; }

    variable(name) { return this.scope.items?.[name]?.value ?? this.scope.variables?.[name] ?? null; }

    record(name) { return this.model.record.get(name) ?? null; }

    submission() { return this.scope.submission ?? null; }

    rows(group) { return this.model.rows(group).map(row => row.values); }

    at(values) { return new this.constructor(this.model, {...this.scope, row: undefined, values}); }
}

/** The same with the recorded answers and the suggestions that still wait, whatever was entered since. What operations gave is that of now. */
class UntouchedContext extends Context {
    item(id) { return this.scope.values && Object.hasOwn(this.scope.values, id) ? this.scope.values[id] : this.model.cell(id, this.scope.row)?.baseValue ?? null; }

    written(id) { return writtenOf(this.model.cell(id).base); }

    column(id) { return this.model.cells(id, 'base').map(cell => cell.baseValue); }

    derived(name) { return this.model.value(this.model.derivedNodes.get(name).value, {isUntouched: true}); }

    rows(group) { return this.model.rows(group, 'base').map(({cells}) => Object.fromEntries([...cells].map(([id, cell]) => [id, cell.baseValue]))); }
}

/** A corrected copy uses the last acknowledged revision. Even untouched cells can have suggestions absent from it. */
class RecordedContext extends Context {
    item(id) { return this.scope.values && Object.hasOwn(this.scope.values, id) ? this.scope.values[id] : this.stored(id); }

    written(id) { return writtenOf(this.model.cell(id).opened); }

    column(id) { return this.model.cells(id, 'base').map(cell => cell.valueOf(cell.opened)); }

    rows(group) {
        return this.model.rows(group, 'base').map(({cells}) => Object.fromEntries([...cells].map(([id, cell]) => [id, cell.valueOf(cell.opened)])));
    }

    derived(name) {
        const {recorded} = this.scope;
        if (!recorded.has(name)) recorded.set(name, this.model.value(this.model.derivedNodes.get(name).value, {recorded}));
        return recorded.get(name);
    }
}

const KEYS = {item: 'item:', written: 'written:', column: 'column:', derived: 'derived:', result: 'result:', group: 'group:', stored: 'stored', record: 'record',
    fact: null, parameter: null, var: null, submission: null};
/** Compares the release of the first revision, which never changes in a window but may be one that nobody could read. */
const SAVED_BEFORE = 'record:savedBefore';
const compiled = new WeakMap();
const literals = new Map();

/** An expression of the package, compiled once, with the names of the things whose change can give it another value. */
export function expression(json) {
    const known = typeof json === 'object' && json !== null ? compiled : literals;
    let result = known.get(json);
    if (!result) {
        const code = compile(json);
        const keys = references(code).map(({kind, name}) => {
            if (!Object.hasOwn(KEYS, kind)) throw new Error('Unknown reference ' + kind);
            if (kind === 'record' && name === 'savedBefore') return SAVED_BEFORE;
            return KEYS[kind]?.endsWith(':') ? KEYS[kind] + name : KEYS[kind];
        });
        known.set(json, result = {code, keys: new Set(keys.filter(Boolean))});
    }
    return result;
}

/** Value of the page data, whose type the server names; a value without a type is text. */
function typed(type, value) {
    if (value === null || value === undefined) return null;
    if (Array.isArray(value)) return value.map(entry => typed(type?.replace(/s$/, ''), entry));
    return typeof value === 'boolean' ? value : parseValue(type ?? 'text', String(value));
}

const typedMap = (values, types) => new Map(Object.entries(values ?? {}).map(([name, value]) => [name, typed(types?.[name], value)]));

function sameValue(one, other) {
    const [left, right] = [one ?? null, other ?? null];
    if (left === right) return true;
    // Rows and lists are made anew each time. Treating them as changed only costs a repeated evaluation.
    return left !== null && right !== null && !Array.isArray(left) && !Array.isArray(right) && equal(left, right);
}

export class FormModel {
    #listeners = new Set();
    #openedAt = Date.now();
    #newRows = 0;
    /** Places with an answer that a condition took away and gave back since the last save. The clinician has to see that. */
    returned = new Set();
    #turn = null;
    // Operations whose result is another one than at opening, as far as stored results are concerned.
    #renewed = new Set();
    #storedTexts;

    constructor(data) {
        this.data = data;
        const {questions, groups, answers, initial, behaviour, record} = data;
        this.readOnly = record.isReadOnly === true || !data.editor?.token || ![undefined, 'edit'].includes(data.view);
        this.questions = new Map(Object.entries(questions).map(([id, question]) => {
            if (!Object.hasOwn(TYPES, question.type)) throw new Error('Unknown question type of ' + id);
            const control = data.layout?.controls?.[id] ?? {};
            // A package can have other words for an option in each language. The code is the same in all of them.
            const options = control.choices ? question.options.map(option => ({...option, display: Object.hasOwn(control.choices, option.code) ? words(control.choices[option.code]) : option.display}))
                : question.options;
            return [id, {...question, id, options, control}];
        }));
        this.groups = new Map(Object.entries(groups ?? {}).map(([id, group]) => [id, {...group, id, items: group.items.map(item => this.question(item))}]));
        // Either the site has no place for a question, or the whole text that is stored there is damaged. Neither is unanswered.
        this.damaged = new Set(list(data.unreadable).map(id => this.question(id).id));
        this.unavailable = new Set([...list(data.unavailable).map(id => this.question(id).id), ...this.damaged]);
        this.facts = typedMap(data.facts, data.types?.facts);
        this.parameters = typedMap(data.parameters, data.types?.parameters);
        this.results = new Map(Object.entries(data.results ?? {}).map(([name, result]) => [name, this.typedResult(name, result)]));
        // Said at the opening, not hours later by the first save.
        if (data.clinic?.now && Number.isNaN(Date.parse(data.clinic.now))) throw new Error('Unknown time ' + data.clinic.now);
        this.setRecord(record);
        this.single = new Map();
        for (const question of this.questions.values()) {
            if (!question.group) this.single.set(question.id, new Cell(question, null, received(answers?.values?.[question.id], question.id),
                initial?.[question.id] && received(initial[question.id], question.id)));
        }
        // Answers that were read from a text of another form, such as a date without its zeros.
        this.#storedTexts = new Map(Object.entries(data.storedTexts ?? {}).map(([id, text]) => [this.single.get(id), text]));
        for (const [id, page] of Object.entries(data.waiting ?? {})) this.single.get(this.question(id).id).waiting = page;
        this.#hasPrefills = Object.keys(data.waiting ?? {}).length > 0;
        this.occurrences = new Map([...this.groups.values()].map(group => {
            const rows = list(answers?.rows?.[group.id]).map(({key, values}) => new Row(key, group, values, false));
            return [group.id, {atOpening: rows, base: rows, now: rows}];
        }));
        // Results that the clinician accepted at an earlier save although they did not belong to the answers beside them.
        for (const {item, row} of list(data.outdated)) for (const cell of this.cells(item)) if (!cell.row || cell.row.key === String(row)) cell.isStale = cell.isAccepted = cell.isOldInRecord = true;
        this.derived = new Map();
        this.#readRules(behaviour ?? {});
        this.#derive();
        for (const rule of this.dependencies) {
            this.#activate(rule);
            rule.based = rule.held;
        }
        this.copiedAtBase = this.#copiesNow();
        this.#openPages();
        // A new record starts with its results. One that needs missing chart information is empty, and that has to be seen.
        if (record.isNew) for (const node of this.order) {
            if (node.kind === 'calculation' && node.automatic && !node.group && this.#isOutdated(node)) this.single.get(node.id).isStale = true;
        }
        else this.#findTyped();
        this.#findSuggested();
    }

    /** A recorded value that the recorded answers do not give was typed over the result, or comes from other rules. Losing it has to be said. */
    #findTyped() {
        for (const node of this.calculations.values()) {
            if (!node.automatic || node.locked) continue;
            for (const row of this.#places([node.group])) {
                const cell = this.cell(node.id, row);
                if (!isRecorded(cell.answer) || cell.isStale || this.#isBlocked(node, row)) continue;
                const value = this.value(node.value, {row});
                if (!sameValue(cell.value, value === null ? null : cell.valueOf(answer(textOf(cell.question, value))))) cell.typed = cell.answer.text;
            }
        }
    }

    // ---- reading

    question(id) {
        const question = this.questions.get(id);
        if (!question) throw new Error('Unknown question ' + id);
        return question;
    }

    group(id) {
        const group = this.groups.get(id);
        if (!group) throw new Error('Unknown group ' + id);
        return group;
    }

    /** The answer of a question, for a question of a repeating group in the given row. */
    cell(id, row) {
        return this.question(id).group ? row?.cells.get(id) : this.single.get(id);
    }

    /** All places of a question, in the order of the rows. */
    cells(id, at = 'now') {
        const {group} = this.question(id);
        return group ? this.rows(group, at).map(row => row.cells.get(id)) : [this.single.get(id)];
    }

    /** @param at 'now', or 'base' for those of the record */
    rows(group, at = 'now') {
        return this.occurrences.get(this.group(group).id)[at];
    }

    *everyCell() {
        yield* this.single.values();
        for (const {now} of this.occurrences.values()) for (const row of now) yield* row.cells.values();
    }

    /** Value of an expression of the package at one place of the form; see {@link Context}. */
    value(json, scope) { return this.valueOfCode(expression(json).code, scope); }

    /** The same for a compiled expression or a part of one. */
    valueOfCode(code, scope) {
        const Reading = scope?.recorded ? RecordedContext : scope?.isUntouched ? UntouchedContext : Context;
        return evaluate(code, new Reading(this, scope));
    }

    /** An absent condition is true, a condition whose value is missing is false. */
    isTrue(json, scope) {
        return json === undefined || this.value(json, scope) === true;
    }

    /**
     * What an expression needs and does not have. Its value alone does not tell: without the rows of a failed read a count
     * is zero and "there are none" is true.
     *
     * @return 'unavailable' for chart information that was refused or could not be read, 'stale' for a result that is not
     *     the current one for that reason, otherwise null
     */
    lack(json, scope) {
        return json === undefined ? null : this.#lackOf(scope?.recorded ? this.keysOf([json]) : expression(json).keys, scope?.row, false, scope?.recorded);
    }

    /**
     * The same for an expression whose value is a result: a calculated answer, a check, a number in a text. A stored answer
     * that nobody can read is missing there too, 'unreadable'. Counted as no answer it would give a wrong result.
     */
    lackOfResult(json, scope) {
        return json === undefined ? null : this.#lackOf(scope?.recorded ? this.keysOf([json]) : expression(json).keys, scope?.row, true, scope?.recorded);
    }

    /**
     * Why nobody knows whether the condition of a question, a page or a copy is true, null when it is known. A stored answer
     * that nobody can read is not an empty one there either: it could be the one that opens the question.
     *
     * @return 'unavailable' for chart information that was refused or could not be read, 'unreadable' for such an answer
     */
    doubtOf(json, scope) { return this.lackOfResult(json, scope) && this.#reasonIn(expression(json).keys, scope?.row); }

    /**
     * Why an earlier result is not the current one: 'unreadable' when only stored answers that nobody can read stand in the way.
     * A release can have given up the calculation. Its record still says that the answer does not belong to the ones beside it.
     */
    reasonOf(cell) {
        const node = this.calculations.get(cell.id);
        return node ? this.#reasonIn(node.keys, cell.row) : 'unavailable';
    }

    #reasonIn(keys, row) {
        const lack = this.#lackOf(keys, row, true);
        if (lack !== 'stale') return lack ?? 'unavailable';
        // Made of another earlier result, so the reason is the one of that result.
        const reasons = [...keys].flatMap(key => {
            const id = key.slice(key.indexOf(':') + 1);
            if (key.startsWith('derived:')) return this.derivedNodes.get(id).lackOfResult ? [this.#reasonIn(this.derivedNodes.get(id).ownKeys, null)] : [];
            return IS_ITEM.test(key) ? this.#cellsOf(key, row).filter(({isStale}) => isStale).map(cell => this.reasonOf(cell)) : [];
        });
        return reasons.every(reason => reason === 'unreadable') ? 'unreadable' : 'unavailable';
    }

    /** What an expression reads of a question at a place: the answer of that row, or of all rows. */
    #cellsOf(key, row, at = 'now') {
        const id = nameIn(key);
        const {group} = this.question(id);
        if (!group) return [this.single.get(id)];
        return row && group === row.group && !key.startsWith('column:') ? [row.cells.get(id)] : this.occurrences.get(group)[at].map(line => line.cells.get(id));
    }

    /** What the operations in an expression say about their rows, such as that some of them may not be read. */
    remarksOf(json) {
        const found = new Set();
        const collect = keys => {
            for (const key of keys) {
                const {state, message} = key.startsWith('result:') ? this.results.get(key.slice(7)) ?? {} : {};
                if (state === 'ok' && message) found.add(message);
                if (key.startsWith('derived:')) collect(list(this.derivedNodes.get(key.slice(8))?.keys));
            }
        };
        collect(expression(json).keys);
        return [...found];
    }

    /** Every answer that a finding is about: for a check all that its rule reads, also what its list of questions does not name. */
    answersBehind({kind, id, row, cells}) {
        const found = new Set(cells);
        const collect = keys => {
            for (const key of keys) {
                const name = key.slice(key.indexOf(':') + 1);
                if (key.startsWith('derived:')) collect(this.derivedNodes.get(name).keys);
                else if (key.startsWith('group:')) this.rows(name).forEach(({cells: more}) => more.forEach(cell => found.add(cell)));
                else if (IS_ITEM.test(key)) this.#cellsOf(key, row).forEach(cell => found.add(cell));
            }
        };
        if (kind === 'check') collect(expression(this.checks.find(check => check.id === id).valid).keys);
        return [...found];
    }

    /** The operations whose rows an expression uses, also through derived and calculated values. */
    operationsOf(json) {
        const sources = [...expression(json).keys].flatMap(key => {
            const id = key.slice(key.indexOf(':') + 1);
            if (key.startsWith('derived:')) return [...this.derivedNodes.get(id)?.sources ?? []];
            return IS_ITEM.test(key) ? [...this.calculations.get(id)?.sources ?? []] : [key];
        });
        return new Set(sources.filter(source => source.startsWith('result:')).map(source => source.slice(7)));
    }

    /**
     * Keys whose change can affect any of these expressions. Derived values are expanded recursively; callers that read row
     * fields or recorded texts can also expand repeating groups to their item keys and include written text keys.
     */
    keysOf(expressions, {includeGroupCells = false, includeWritten = false} = {}) {
        const found = new Set();
        const add = key => {
            if (found.has(key)) return;
            found.add(key);
            const name = nameIn(key);
            if (key.startsWith('derived:')) {
                for (const next of this.derivedNodes.get(name)?.keys ?? []) add(next);
            } else if (includeGroupCells && key.startsWith('group:')) {
                for (const {id} of this.groups.get(name)?.items ?? []) {
                    add('item:' + id);
                    if (includeWritten) add('written:' + id);
                }
            } else if (includeWritten && (key.startsWith('item:') || key.startsWith('column:'))) {
                add('written:' + name);
            }
        };
        for (const json of expressions) if (json !== undefined) for (const key of expression(json).keys) add(key);
        return found;
    }

    /**
     * What the unavailable operations in an expression say themselves about it, such as the wording of the package. Null when
     * one of them says nothing, or when something else is missing: then the page has to find the words.
     */
    ownWords(json) {
        const missing = [...this.operationsOf(json)].map(name => this.results.get(name)).filter(result => UNAVAILABLE.has(result?.state));
        return missing.length && missing.every(({message}) => message) ? [...new Set(missing.map(({message}) => message))] : null;
    }

    /** Whether a condition is true and somebody knows it. */
    holds(json, scope) {
        return this.isTrue(json, scope) && !this.lack(json, scope);
    }

    /** Rows of an operation with the types that the server declares. */
    typedResult(name, {state, rows, message}) {
        const types = this.data.types?.results?.[name];
        return {state, message, rows: list(rows).map(row =>
            Object.fromEntries(Object.entries(row).map(([field, value]) => [field, typed(types?.[field], value)])))};
    }

    /** The day of the clinic as yyyy-MM-dd and its time as HH:MM: those of the server at the opening and what has passed since. */
    #clock() {
        const {today, now, timeZone} = this.data.clinic ?? {};
        if (!now) return {day: today};
        // The clock of the computer may be wrong, but it goes on while the computer sleeps, unlike performance.now().
        const passed = Math.max(0, Date.now() - this.#openedAt);
        const parts = Object.fromEntries(new Intl.DateTimeFormat('en-CA', {timeZone, calendar: 'gregory', numberingSystem: 'latn', hourCycle: 'h23',
            year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit'}).formatToParts(Date.parse(now) + passed).map(({type, value}) => [type, value]));
        const day = [parts.year, parts.month, parts.day].join('-');
        return {day: day < today ? today : day, time: parts.hour + ':' + parts.minute};
    }

    /** The day of the clinic now, as yyyy-MM-dd. */
    get today() { return this.#clock().day; }

    /** The facts that a command or a check reads as they are now. */
    get moment() {
        const {day, time} = this.#clock();
        // Without the time of the server nobody can say which day it is by now.
        return time === undefined ? {} : {today: parseValue('date', day), 'now.time': time};
    }

    setRecord(record) {
        this.data.record = record;
        const day = value => value ? parseValue('date', String(value).slice(0, 10)) : null;
        this.record = new Map(Object.entries({...record, id: record.id === null || record.id === undefined ? null : String(record.id),
            created: day(record.created), edited: day(record.edited), page: this.page ?? record.page ?? null,
            // The page data has null for a record of the earlier program, and nothing when the release could not be read.
            firstRelease: record.firstRelease === null ? '' : record.firstRelease ?? null}));
    }

    // ---- rules

    #readRules(behaviour) {
        const unknown = Object.keys(behaviour).find(name => !BEHAVIOUR.has(name));
        if (unknown) throw new Error('Unknown behaviour ' + unknown);
        const nodes = [];
        // A save changes {"stored": …} and a page change {"record": "page"}. Neither is an edit, so no stored result follows it.
        const inputs = (...expressions) => new Set(expressions.flatMap(json => [...expression(json).keys]).filter(key => key.includes(':')));
        this.calculations = new Map();
        for (const {item, value, mode, override, missing} of list(behaviour.calculations)) {
            const node = {kind: 'calculation', output: 'item:' + item, id: item, value, keys: inputs(value), group: this.question(item).group,
                automatic: mode !== 'command', locked: override !== 'allowed', missing: missing ?? 'clear'};
            nodes.push(node);
            this.calculations.set(item, node);
        }
        for (const [name, {value}] of Object.entries(behaviour.derived ?? {})) {
            const {code, keys: ownKeys} = expression(value);
            const keys = code.type === 'rows'
                ? new Set([...ownKeys, ...[...ownKeys].filter(key => key.startsWith('group:')).flatMap(key => this.group(nameIn(key)).items.map(({id}) => 'item:' + id))])
                : ownKeys;
            nodes.push({kind: 'derived', output: 'derived:' + name, name, value, keys, ownKeys, lack: null, lackOfResult: null});
        }
        /** Copies of each target in the order of the file. The first one whose condition holds decides the answer. */
        this.copies = new Map();
        for (const {from, to, when = true} of list(behaviour.copies)) {
            const earlier = list(this.copies.get(to));
            const conditions = inputs(when);
            const node = {kind: 'copy', output: 'item:' + to, id: to, from: this.question(from).id, when, conditions,
                keys: new Set(['item:' + from, ...conditions, ...earlier.flatMap(other => [...other.conditions])]), group: this.question(to).group};
            nodes.push(node);
            this.copies.set(to, [...earlier, node]);
        }
        this.order = inOrder(nodes);
        this.derivedNodes = new Map(this.order.filter(({kind}) => kind === 'derived').map(node => [node.name, node]));
        this.choices = new Map();
        for (const choice of list(behaviour.choices)) {
            if (![undefined, 'exclusive', 'mirror'].includes(choice.relation)) throw new Error('Unknown relation ' + choice.relation);
            for (const member of choice.members) {
                if (this.question(member).type !== 'boolean') throw new Error('Unknown choice member ' + member);
                this.choices.set(member, [...list(this.choices.get(member)), choice]);
            }
        }
        this.rulesOf = new Map();
        this.dependencies = list(behaviour.dependencies).map(source => {
            if (!['enable', 'show', 'require', 'lock'].includes(source.effect)) throw new Error('Unknown effect ' + source.effect);
            const rule = {...source, keys: expression(source.when).keys, active: new Map(), held: new Map(), based: new Map(), unknown: new Map(), on: source.on ?? ['save'],
                groups: new Set(source.items.map(item => this.question(item).group ?? null))};
            for (const item of rule.items) this.rulesOf.set(item, [...list(this.rulesOf.get(item)), rule]);
            return rule;
        });
        this.pageRules = new Map(list(this.data.layout?.pages).filter(({when}) => when !== undefined)
            .map(({id, when}) => [id, {when, keys: expression(when).keys, isOpen: true}]));
        this.checks = list(behaviour.checks).map(source => {
            if (![undefined, 'error', 'confirm', 'warning'].includes(source.severity)) throw new Error('Unknown severity ' + source.severity);
            // The compiler decides it for every check. A default of the page could only be another one than that of the server.
            if (!['always', 'edited'].includes(source.scope)) throw new Error('Unknown scope ' + source.scope);
            const items = list(source.items);
            // Beside a question outside of the rows a check cannot mean one row. Then it is made once, about all of them.
            const groups = new Set(items.map(item => this.question(item).group ?? null));
            return {...source, items, severity: source.severity ?? 'error', on: source.on ?? ['save'], always: source.scope === 'always',
                group: groups.size === 1 ? [...groups][0] : null};
        });
    }

    /** Places at which a rule is evaluated: once, and once per row for questions of a repeating group. */
    #places(groups) {
        return [...groups].flatMap(group => group ? this.rows(group) : [undefined]);
    }

    /** Whether a condition is true or, for all that is known, can be true. Then nothing is taken away because of it. */
    #canHold(when, row, doubt = this.doubtOf(when, {row})) { return doubt !== null || this.isTrue(when, {row}); }

    /**
     * Evaluates the condition of a dependency and returns the places where it is no longer what it was. Where nobody knows
     * whether it is true the question stays open, and nothing else follows.
     */
    #activate(rule) {
        const turned = [];
        const [active, held, unknown] = [new Map(), new Map(), new Map()];
        for (const row of this.#places(rule.groups)) {
            const doubt = this.doubtOf(rule.when, {row});
            const canHold = this.#canHold(rule.when, row, doubt);
            const now = canHold && (doubt === null || rule.effect === 'enable' || rule.effect === 'show');
            active.set(row, now);
            held.set(row, canHold);
            if (doubt) unknown.set(row, doubt);
            // What the clinician answers ends a condition. Chart information that has come back does not: with the recorded answers
            // the condition would not hold either.
            const hasEnded = !canHold && rule.held.get(row) === true && (rule.unknown.get(row) !== 'unavailable' || this.isTrue(rule.when, {row, isUntouched: true}));
            const hasBegun = canHold && rule.held.get(row) !== true;
            if (rule.active.get(row) !== now || hasEnded || hasBegun) turned.push({row, hasBegun, hasEnded});
        }
        Object.assign(rule, {active, held, unknown});
        return turned;
    }

    /** Evaluates the conditions of the pages and returns the pages that were opened or closed by it. */
    #openPages(concerns = () => true) {
        const turned = [];
        for (const [id, page] of this.pageRules) {
            if (!concerns(page.keys)) continue;
            const isOpen = this.#canHold(page.when);
            if (isOpen !== page.isOpen) turned.push(id);
            page.isOpen = isOpen;
        }
        return turned;
    }

    isPageOpen(id) { return this.pageRules.get(id)?.isOpen ?? true; }

    /** Questions of a rule at one of its places. */
    #cellsAt(rule, row) {
        return rule.items.filter(item => (this.question(item).group ?? null) === (row?.group ?? null)).map(item => this.cell(item, row));
    }

    /** What the rules allow at one question now. */
    gate(cell) {
        const gate = {enabled: true, shown: this.isPageOpen(cell.question.page), required: cell.question.required === true, locked: cell.question.readOnly === true || this.readOnly};
        for (const rule of list(this.rulesOf.get(cell.id))) {
            const active = rule.active.get(cell.row ?? undefined) === true;
            if (rule.effect === 'enable') gate.enabled &&= active;
            else if (rule.effect === 'show') gate.shown &&= active;
            else if (rule.effect === 'require') gate.required ||= active;
            else gate.locked ||= active;
        }
        if (this.copies.has(cell.id) && this.#copyInto(cell.id, cell.row) || this.calculations.get(cell.id)?.locked) gate.locked = true;
        if (this.unavailable.has(cell.id)) Object.assign(gate, {enabled: false, required: false, isUnavailable: true});
        return gate;
    }

    /** Whether a rule of the form locks a question now. A command cannot change it either. */
    isLockedByRule(cell) {
        return this.unavailable.has(cell.id) || list(this.rulesOf.get(cell.id)).some(rule => rule.effect === 'lock' && rule.active.get(cell.row ?? undefined) === true);
    }

    // ---- editing

    /** Calls the listener after each edit with the keys of what changed, the changed cells and the questions with another gate. */
    subscribe(listener) {
        this.#listeners.add(listener);
        return () => this.#listeners.delete(listener);
    }

    /**
     * One edit: all answers are applied together, then choices, calculations and dependent answers follow once.
     *
     * @param changes array of [cell, answer]
     */
    edit(changes) {
        if (this.readOnly) return;
        this.#during(seen => {
            for (const [cell, value] of changes) this.#enter(cell, value, seen);
        });
    }

    /** One key of the clinician in a box. What is no value yet is told to the rules once the box is left. */
    type(cell, value) {
        if (this.readOnly) return;
        this.#during(seen => {
            this.#turn.typed = cell;
            this.#enter(cell, value, seen);
        });
    }

    /** The clinician has finished with a box for now. */
    leave(cell) {
        if (cell.written !== writtenOf(cell.answer)) this.#during(seen => this.#tellText(cell, seen));
    }

    #tellText(cell, seen) {
        const text = writtenOf(cell.answer);
        if (text === cell.written) return;
        cell.written = text;
        this.#touch('written:' + cell.id, seen);
    }

    #enter(cell, value, seen) {
        this.#write(cell, value, seen);
        if (cell.value === true) this.#clearOthers(cell, seen);
        const node = this.calculations.get(cell.id);
        if (node) {
            cell.replaced = null;
            cell.typed = isRecorded(cell.answer) ? cell.answer.text : null;
            // Typing the old result again does not make it a current one. Taking away what is recorded is a decision, leaving nothing empty is none.
            cell.isManual = cell.isChanged && (cell.isManual || this.#isBlocked(node, cell.row));
            if (cell.isManual) this.#mark(cell, false, seen);
            else if (node.automatic) this.#markOld(cell, seen);
        }
        // Typing the prefilled answer again is as good as confirming it.
        cell.isConfirmed = cell.waiting !== null && !cell.isChanged;
    }

    /** Answer of a yes/no question that is no longer yes: what it was before, or no if that was something else. */
    unset(cell) {
        return isRecorded(cell.base) && cell.baseValue !== false ? answer('false') : cell.base;
    }

    /** Whether a yes/no answer can be taken back altogether. One of several answers that exclude each other needs the package's permission. */
    isClearable(cell) {
        const {question} = cell;
        if (question.type !== 'boolean' || (question.control.control ?? 'yesno') !== 'radio') return true;
        return list(this.choices.get(cell.id)).some(choice => choice.clearable);
    }

    /** True after an error during an edit: some answers that follow from others may be wrong, and the page may not show them. */
    isBroken = false;

    #during(action) {
        if (this.#turn) throw new Error('An edit is already being applied');
        const turn = this.#turn = {keys: new Set(), cells: new Set(), gates: new Set()};
        const wasBroken = this.isBroken;
        this.isBroken = true;
        try {
            let seen = new Set();
            action(seen);
            for (let round = 0; seen.size; round++) {
                if (round === ROUNDS) throw new Error('The rules of this form do not come to an end');
                seen = this.#settle(seen);
            }
        } finally {
            this.#turn = null;
        }
        this.#findSuggested(turn.cells);
        if (turn.keys.size || turn.cells.size) for (const listener of this.#listeners) listener(turn);
        this.isBroken = wasBroken;
    }

    #touch(key, seen) {
        // Whatever reads all rows of a question follows the answer of each of them.
        for (const each of key.startsWith('item:') ? [key, 'column:' + nameIn(key)] : [key]) {
            this.#turn.keys.add(each);
            seen.add(each);
        }
    }

    #write(cell, given, seen) {
        if (this.unavailable.has(cell.id)) return;
        // Taking an edit back restores the untouched answer exactly, also an unusual empty one.
        const {base} = cell;
        let next = given;
        if (given.state === 'VALUE' && cell.question.control.newline === 'blank') {
            // The recorded lines are no new answer, whichever kind of line break they come back with.
            next = isRecorded(base) && lineFeeds(base.text) === lineFeeds(given.text) ? base : answer(oneLine(given.text));
        }
        if (given === NULL && !isRecorded(base) || same(next, base)) next = base;
        if (same(cell.answer, next) && cell.answer.problem === next.problem) return;
        const {value: before, answer: old} = cell;
        cell.set(next);
        cell.cleared = null;
        this.returned.delete(cell);
        this.#turn.cells.add(cell);
        if (!this.calculations.get(cell.id)?.automatic) this.#markOld(cell, seen);
        if (this.#turn.typed !== cell || next.state !== 'INVALID') this.#tellText(cell, seen);
        const isSame = sameValue(before, cell.value);
        if (isSame && isUnreadable(old) === isUnreadable(next)) return;
        this.#touch('item:' + cell.id, seen);
        if (isSame) return;
        for (const {relation, others} of this.#others(cell)) {
            if (relation === 'mirror') others.forEach(other => this.#write(other, isRecorded(next) ? next : NULL, seen));
            else if (cell.value === true) others.forEach(other => this.#takeBack(other, seen));
            // Whether this one contradicted them is shown at each of them.
            else others.filter(({value}) => value === true).forEach(other => this.#turn.cells.add(other));
        }
    }

    /**
     * Another answer of the same choice is the newer decision, so what was cleared here does not come back. One that a rule has
     * locked since the opening stays: no save would take the change, and nobody could undo it. A question that does not apply
     * has no answer, so it gets none: a save would refuse a No there, and nobody could change it on the page.
     */
    #takeBack(cell, seen) {
        if (this.#isLockedSinceOpening(cell)) return;
        cell.cleared = null;
        if (cell.value === true) this.#write(cell, this.#applies(cell) ? this.unset(cell) : NULL, seen);
    }

    #isLockedSinceOpening(cell) {
        const row = cell.row ?? undefined;
        return list(this.rulesOf.get(cell.id)).some(({effect, based, active}) => effect === 'lock' && based.get(row) === true && active.get(row) === true);
    }

    /**
     * What it would mean to enter this answer: the other answers whose place it takes, at the question itself and in each choice
     * that it belongs to, and the questions that a rule locks, so that they stay as they are. One answer in two boxes counts once.
     */
    effectOf(cell, next) {
        const replaced = new Set();
        if ((isAnswered(cell.answer) || cell.answer.state === 'INVALID') && !same(cell.answer, next)) replaced.add(cell);
        const isYes = cell.question.type === 'boolean' && next.text === 'true';
        const boxes = new Set([cell]);
        for (const box of boxes) for (const {relation, others} of this.#others(box)) for (const other of others) {
            if (relation === 'mirror') boxes.add(other);
            else if (isYes && other.value === true && !this.#others(other).some(choice => choice.relation === 'mirror' && choice.others.some(one => replaced.has(one)))) replaced.add(other);
        }
        const locked = same(cell.answer, next) && !replaced.size ? [] : this.isLockedByRule(cell) ? [cell] : [...replaced].filter(other => other !== cell && this.#isLockedSinceOpening(other));
        return {replaced: [...replaced], locked};
    }

    /**
     * The clinician chose this answer, so the others of its choice are no longer yes. That also ends a contradiction of the
     * record, in which nothing changes at the chosen answer itself.
     */
    #clearOthers(cell, seen, done = new Set()) {
        done.add(cell);
        for (const {relation, others} of this.#others(cell)) for (const other of others) {
            if (relation !== 'mirror') this.#takeBack(other, seen);
            else if (!done.has(other)) this.#clearOthers(other, seen, done);
        }
    }

    /**
     * Whether the answer is the one with which the package begins every new record, for example "not discussed". It says nothing
     * about the patient until somebody chooses another one, and nobody can tell later who gave it.
     */
    isDefault(cell) {
        if (cell.row || cell.value === null) return false;
        const mirrors = this.#others(cell).filter(({relation}) => relation === 'mirror').flatMap(({others}) => others);
        return list(this.data.behaviour?.prefill).some(({item, value}) => [cell, ...mirrors].some(({id}) => id === item) && sameValue(cell.value, cell.valueOf(answer(textOf(cell.question, this.value(value))))));
    }

    /** The other answers of every choice of a question, in the same row. */
    #others(cell) {
        return list(this.choices.get(cell.id)).map(({relation, members}) =>
            ({relation, others: members.filter(member => member !== cell.id).map(member => this.cell(member, cell.row)).filter(Boolean)}));
    }

    /** What the record holds in the place of the shown answer, when that is another text for the same. Null once it was edited. */
    storedText(cell) { return cell.isChanged ? null : this.#storedTexts.get(cell) ?? null; }

    /** Whether a yes/no question is one of several of which only one can be yes. */
    isOption(cell) { return list(this.choices.get(cell.id)).some(({relation}) => relation !== 'mirror'); }

    /**
     * Answers that exclude this one and are yes together with it. Nobody can tell which of them is right, so a record that
     * holds them is shown as it is until the clinician chooses.
     */
    contradictionsOf(cell) {
        return cell.value !== true ? [] : this.#others(cell).filter(({relation}) => relation !== 'mirror').flatMap(({others}) => others.filter(({value}) => value === true));
    }

    /** All of them, each choice once with those of its answers that are yes. */
    contradictions() {
        const found = [];
        for (const {members, relation} of new Set([...this.choices.values()].flat())) if (relation !== 'mirror') for (const row of this.#places([this.question(members[0]).group])) {
            const chosen = members.map(member => this.cell(member, row)).filter(({value}) => value === true);
            if (chosen.length > 1) found.push(chosen);
        }
        return found;
    }

    /**
     * Follows the changes once in dependency order; returns what the dependent answers changed in turn.
     *
     * @param seen keys of what changed. A row in it is a new one, for which everything is calculated and copied once, whatever it
     *     is made of. A rule, a copy or a calculation in it is looked at again by itself
     */
    #settle(seen) {
        const concerns = keys => { for (const key of keys) if (seen.has(key)) return true; return false; };
        // A result also follows an answer behind a derived value or another result that stays the same. A copy does not, but it
        // takes the text of its answer, which can change without its value.
        const isConcerned = node => seen.has(node) || concerns(node.keys) || node.kind === 'calculation' && concerns(node.sources) || node.kind === 'copy' && seen.has('written:' + node.from);
        for (const node of this.order) {
            const isAnywhere = isConcerned(node);
            if (node.kind === 'derived') {
                if (!isAnywhere) continue;
                const value = this.value(node.value);
                const [lack, lackOfResult] = [this.#lackOf(node.ownKeys), this.#lackOf(node.ownKeys, null, true)];
                if (sameValue(value, this.derived.get(node.name)) && lack === node.lack && lackOfResult === node.lackOfResult) continue;
                this.derived.set(node.name, value);
                Object.assign(node, {lack, lackOfResult});
                this.#touch(node.output, seen);
            } else for (const row of this.#places([node.group])) if (isAnywhere || seen.has(row)) {
                if (node.kind === 'copy') this.#copy(node, row, seen);
                else if (node.automatic) this.#calculate(node, row, seen, false);
            }
        }
        const next = new Set();
        const turnedOn = [];
        for (const rule of this.dependencies) {
            if (!seen.has(rule) && !concerns(rule.keys) && ![...rule.groups].some(group => seen.has('group:' + group))) continue;
            for (const {row, hasBegun, hasEnded} of this.#activate(rule)) {
                rule.items.forEach(item => this.#turn.gates.add(item));
                if (!isClearing(rule)) continue;
                // Only the clinician's own change clears an answer. What the record holds although the condition does not hold
                // there is history: to turn the condition on and off again changes nothing.
                const isHistory = cell => rule.based.get(row) === false && !cell.isChanged;
                if (hasEnded) this.#cellsAt(rule, row).filter(cell => !isHistory(cell)).forEach(cell => this.#clear(cell, next));
                else if (hasBegun) turnedOn.push(...this.#cellsAt(rule, row));
            }
        }
        for (const cell of turnedOn) {
            const node = this.calculations.get(cell.id);
            if (node?.automatic) this.#calculate(node, cell.row ?? undefined, next, false);
            else this.#giveBack(cell, next);
        }
        const turned = new Set(this.#openPages(concerns));
        if (turned.size) for (const {id, page} of this.questions.values()) if (turned.has(page)) this.#turn.gates.add(id);
        for (const [id, copies] of this.copies) if (copies.some(({keys}) => concerns(keys))) this.#turn.gates.add(id);
        return next;
    }

    /** A wrong click must not cost what was entered, so the window remembers what it takes away. A result follows its own answers. */
    #clear(cell, seen) {
        const {answer: old} = cell;
        this.#write(cell, NULL, seen);
        if (!this.calculations.get(cell.id)?.automatic) {
            if (cell.answer !== old) cell.cleared = old;
            return;
        }
        cell.isManual = false;
        cell.typed = cell.replaced = null;
        this.#mark(cell, false, seen);
    }

    /** Whether every condition holds without which this question has no answer. */
    #applies(cell) {
        const row = cell.row ?? undefined;
        return list(this.rulesOf.get(cell.id)).every(rule => !isClearing(rule) || rule.held.get(row) === true);
    }

    /** Once every condition of a cleared answer holds again, it is there again as it was. */
    #giveBack(cell, seen) {
        // What no answer can express cannot be saved again, so it comes back only where it is still stored.
        if (!cell.cleared || !this.#applies(cell) || isUnreadable(cell.cleared) && !same(cell.cleared, cell.base)) return;
        this.#write(cell, cell.cleared, seen);
        this.returned.add(cell);
    }

    /** The first copy into a question whose condition holds decides its answer. None does when nobody knows that of an earlier one: it could be the right one. */
    #copyInto(id, row) {
        const first = this.copies.get(id).find(({when}) => this.#canHold(when, row));
        return first && !this.doubtOf(first.when, {row}) ? first : undefined;
    }

    /** For each question with copies: the one that decides now, by the row of the question. */
    #copiesNow() { return new Map([...this.copies.keys()].map(id => [id, new Map(this.#places([this.question(id).group]).map(row => [row, this.#copyInto(id, row)]))])); }

    #copy(node, row, seen) {
        const target = this.cell(node.id, row);
        const source = this.cell(node.from, row);
        // Under a condition that nobody knows nothing is copied: the answer that is there may be the right one.
        if (this.#copyInto(node.id, row) !== node) return;
        // A recorded difference stays until the source, something that the own condition names, or the copy that decides is another one.
        const untouched = !row?.isNew && this.copiedAtBase.get(node.id).get(row) === node && writtenOf(source.answer) === writtenOf(source.base)
            && this.#isUntouched(node.conditions, row);
        this.#write(target, untouched ? target.base : source.answer.state === 'ABSENT' ? NULL : source.answer, seen);
    }

    #calculate(node, row, seen, always) {
        const cell = this.cell(node.id, row);
        // As in the save, there is no result where the question does not apply. The end of its condition has cleared it.
        if (!this.#applies(cell)) return;
        if (always) cell.isManual = false;
        else if (cell.isManual) {
            this.#turn.cells.add(cell);
            return;
        }
        // A stored result stays as it was recorded until an answer that it is made of gets another value. From then on it is
        // the result of the answers beside it, also when they are the recorded ones again: 100 must not give less than 101.
        // Of a lookup only the last question counts, not what was asked in between.
        if (row?.isNew || !cell.isFollowing && !this.#hasOldAnswers([...node.sources].filter(source => !this.#isCalculated(source, row)), row)) cell.isFollowing = true;
        const isUntouched = !row?.isNew && this.#isUntouched(node.sources, row);
        const canFollow = !this.#isBlocked(node, row) || this.#isUnanswered(node, row);
        if (!always && isUntouched && !(cell.isFollowing && canFollow)) {
            this.#replace(cell, cell.base, seen);
            this.#markOld(cell, seen);
            return;
        }
        if (!canFollow) {
            // An accepted old result has to be accepted again, and so do the results that are made of it.
            if (cell.isAccepted) this.#touch('item:' + cell.id, seen);
            cell.isAccepted = false;
            this.#markOld(cell, seen, true);
            return;
        }
        const isUnedited = !cell.isEdited;
        this.#replace(cell, this.#resultOf(node, cell), seen);
        // Last, because the recorded answer comes back with the mark of the record, and this one was calculated now.
        this.#mark(cell, false, seen);
        // As at an opening, the value of the chart in a live question is no edit, unless an answer has changed it. The next save stores it with the rest.
        if (isUnedited && cell.isChanged && this.#isLive(cell) && this.#hasOldAnswers(node.sources, row)) cell.reset(cell.answer);
    }

    /** Whether the question always shows the value of the chart. Which value that is, only the server knows. */
    #isLive(cell) { return list(this.data.behaviour?.live).some(({item}) => item === cell.id); }

    /** What the calculation gives now. */
    #resultOf(node, cell) {
        const {row} = cell;
        const value = this.#isBlocked(node, row) ? null : this.value(node.value, {row});
        if (value !== null) {
            const result = answer(textOf(cell.question, value));
            // 12 and 12.0 are one result, and the save keeps the recorded text.
            return isRecorded(cell.base) && sameValue(cell.valueOf(result), cell.baseValue) ? cell.base : result;
        }
        // Where nobody can type, what is kept is the recorded result, not one that was shown in between. The server has only that one.
        if (node.missing === 'keep') return node.automatic && node.locked ? cell.base : cell.answer;
        return node.missing === 'blank' ? BLANK : NULL;
    }

    /** Writes a result, and remembers the value that somebody typed there: nobody looks at that field while another one is edited. */
    #replace(cell, next, seen) {
        this.#write(cell, next, seen);
        const old = cell.typed ?? cell.replaced;
        if (old === null) return;
        const isBack = sameValue(cell.value, cell.valueOf(answer(old)));
        cell.typed = isBack ? old : null;
        cell.replaced = isBack ? null : old;
        this.#turn.cells.add(cell);
    }

    /** Whether the shown result, or its absence, is not what the answers give now, and nobody can calculate that. */
    #isOutdated(node, row) {
        return this.#isBlocked(node, row) && !this.#isUnanswered(node, row) && (Boolean(this.data.record.isNew || row?.isNew) || !this.#isUntouched(node.sources, row));
    }

    /**
     * Marks a result that is not the current one now. The mark of the record belongs to the recorded answer, for one that follows
     * its answers beside the recorded ones: it goes with that and comes back with it, accepted as it was.
     *
     * @param follows whether the answer has to be the result of those beside it. One that waits for a command, or that this
     *     release does not calculate, stays whatever changes there, so any other answer is nothing but what somebody has entered
     */
    #markOld(cell, seen, follows = this.calculations.get(cell.id)?.automatic === true) {
        const node = this.calculations.get(cell.id);
        const isRecordedOne = cell.isOldInRecord && same(cell.answer, cell.base) && (!follows || this.#isUntouched(node.sources, cell.row));
        this.#mark(cell, isRecordedOne || follows && this.#isOutdated(node, cell.row), seen);
        if (isRecordedOne) cell.isAccepted = true;
    }

    /** Results that are made of this one follow it, although its value did not change. */
    #mark(cell, isStale, seen) {
        if (!isStale) cell.isAccepted = false;
        if (cell.isStale === isStale) return;
        cell.isStale = isStale;
        this.#turn.cells.add(cell);
        this.#touch('item:' + cell.id, seen);
        this.#touch('written:' + cell.id, seen);
    }

    /** Whether something that a result is made of is missing: a refused or failed operation, an answer that nobody can read, or a result that waits for one. */
    #isBlocked(node, row) { return this.#lackOf(node.keys, row, true) !== null; }

    #lackOf(keys, row, isResult = false, recorded = null) {
        const found = new Set();
        for (const key of keys) {
            const at = key.indexOf(':');
            const id = key.slice(at + 1);
            const kind = key.slice(0, at);
            if (kind === 'result' && UNAVAILABLE.has(this.results.get(id)?.state)) return 'unavailable';
            if (key === SAVED_BEFORE && this.record.get('firstRelease') === null) return 'unavailable';
            if (IS_ITEM.test(key) && this.unavailable.has(id) || kind === 'group' && !this.isGroupAvailable(id)) return 'unavailable';
            if (kind === 'derived') {
                if (recorded) continue; // keysOf expanded the saved dependencies instead of using the editor's cached result.
                const node = this.derivedNodes.get(id);
                // Of a condition only its truth is asked, and that is not known, whatever the reason.
                if (isResult) found.add(node?.lackOfResult);
                else if (node?.lack) return 'unavailable';
            } else if (IS_ITEM.test(key) && (isResult || this.calculations.has(id))) for (const cell of this.#cellsOf(key, row, recorded ? 'base' : 'now')) {
                if (recorded ? cell.isOldInRecord : cell.isStale) found.add('stale');
                // Its text can be read, whatever it says.
                if (isResult && kind !== 'written' && isUnreadable(recorded ? cell.opened : cell.answer)) found.add('unreadable');
            }
        }
        return ['unavailable', 'unreadable', 'stale'].find(lack => found.has(lack)) ?? null;
    }

    /** Without any answer to calculate from, a result is simply empty: nothing was lost with the chart information. */
    #isUnanswered(node, row) {
        const inputs = [...node.sources].filter(source => !source.startsWith('result:'));
        return inputs.length > 0 && inputs.every(source => {
            if (source.startsWith('group:')) return !this.rows(nameIn(source)).length;
            if (source.startsWith('written:')) return this.cell(nameIn(source)).written === null;
            return this.#cellsOf(source, row).every(cell => cell.value === null && !isUnreadable(cell.answer));
        });
    }

    /**
     * 'stale': the shown result is an earlier one, or there is none although one is expected. 'manual': a typed value stands
     * where a result could be calculated again. 'replaced': a result has taken the place of a typed value.
     */
    resultState(cell) {
        if (cell.isStale) return 'stale';
        if (cell.isManual) return this.#isBlocked(this.calculations.get(cell.id), cell.row) ? null : 'manual';
        return cell.replaced === null ? null : 'replaced';
    }

    /** Whether everything that something is made of is as it was at the opening or at the last save. */
    #isUntouched(sources, row) {
        return this.#hasOldAnswers(sources, row) && ![...this.#renewed].some(operation => sources.has('result:' + operation));
    }

    /** The same for answers and rows only. Values are compared and not texts, except where a rule reads the text. */
    #hasOldAnswers(sources, row) {
        for (const source of sources) {
            if (source.startsWith('group:')) {
                if (this.#rowsChanged(nameIn(source))) return false;
            } else if (source.startsWith('written:')) {
                const {written, base} = this.cell(nameIn(source));
                if (written !== writtenOf(base)) return false;
            } else if (IS_ITEM.test(source)) {
                const [before, now] = ['base', 'now'].map(at => this.#cellsOf(source, row, at));
                if (before.length !== now.length || now.some(({value}, index) => !sameValue(value, before[index].baseValue))) return false;
                if (now.some(({answer: given}) => isUnreadable(given)) !== now.some(({base}) => isUnreadable(base))) return false;
            }
        }
        return true;
    }

    /** Whether a source holds results as they were calculated. What the clinician has entered behind them is a source of its own. */
    #isCalculated(source, row) {
        return IS_ITEM.test(source) && this.calculations.get(nameIn(source))?.automatic === true && this.#cellsOf(source, row).every(({typed, isManual}) => typed === null && !isManual);
    }

    /**
     * Calculates stored results now, whatever their mode. Without items: all that wait for a command.
     *
     * @return blocked: places whose result could not be calculated because something that it needs is not available.
     *     locked: those that would have another result now, but that a rule has locked, so that they stay as they are
     */
    calculate(items) {
        const [blocked, locked] = [[], []];
        if (this.readOnly) return {blocked, locked};
        const unknown = items?.find(item => !this.calculations.has(item));
        if (unknown) throw new Error('Unknown calculation ' + unknown);
        this.#during(seen => {
            for (const node of this.order) {
                if (node.kind !== 'calculation' || (items ? !items.includes(node.id) : node.automatic)) continue;
                for (const row of this.#places([node.group])) {
                    const cell = this.cell(node.id, row);
                    if (this.isLockedByRule(cell)) {
                        if (this.#applies(cell) && !sameResult(this.#resultOf(node, cell), cell.answer)) locked.push(cell);
                        continue;
                    }
                    if (this.#isBlocked(node, row)) blocked.push(cell);
                    // Who asks for this very result knows that it takes the place of the typed one.
                    if (items) cell.typed = cell.replaced = null;
                    this.#calculate(node, row, seen, true);
                }
            }
        });
        return {blocked, locked};
    }

    /**
     * What a read gave: new rows, or that there are none that answer what was asked.
     *
     * @param isRenewed false when this answers at a later attempt what the opening had asked in vain. That is no reason to
     *     replace a recorded result, and one that an answer to another question had replaced is the recorded one again
     */
    setResult(operation, result, isRenewed = true) {
        if (isRenewed) this.#renewed.add(operation);
        else this.#renewed.delete(operation);
        this.results.set(operation, result);
        this.#during(seen => this.#touch('result:' + operation, seen));
    }

    setPage(id) {
        this.page = id;
        this.record.set('page', id);
        this.#during(seen => this.#touch('record', seen));
    }

    // ---- suggested answers

    #hasPrefills = false;
    #suggested = new Set();
    /** Pages with an answer that the next save adds or changes. What such a page suggests belongs to these answers. */
    #changedPages = new Set();

    /** Finds them again after an edit; {@code changed} receives those that became or are no longer one. */
    #findSuggested(changed) {
        const now = new Set(this.#hasPrefills ? [...this.single.values()].filter(cell => isRecorded(cell.answer) && this.#waits(cell, () => true)) : []);
        for (const cell of new Set([...now, ...this.#suggested])) if (now.has(cell) !== this.#suggested.has(cell)) changed?.add(cell);
        this.#suggested = now;
        this.#changedPages = new Set(now.size ? this.#pagesWithChanges() : []);
    }

    /** What the form shows by itself since the opening is no change, also when it is not in the record. */
    *#pagesWithChanges() {
        for (const cell of this.single.values()) if (cell.isEdited) yield cell.question.page;
        for (const [id, group] of this.groups)
            if (this.#rowsChanged(id) || this.rows(id).some(row => [...row.cells.values()].some(cell => cell.isEdited))) yield group.page;
    }

    /** Questions that a result or a copy is made of. One that waits for a command does not follow its own. */
    #madeOf(id) {
        const node = this.calculations.get(id);
        return [...node?.automatic ? itemsIn(node.sources) : [], ...list(this.copies.get(id)).flatMap(({from}) => [from, ...this.#madeOf(from)])];
    }

    /**
     * Whether a prefilled answer, or a result or copy that is made of one, is not in the record and not sent by itself. The
     * server decides in the same way what it leaves out (PlanEvaluator.waitingResults).
     */
    #waits(cell, counts) {
        if (cell.isEdited || cell.row) return false;
        if (cell.waiting !== null) return counts(cell.waiting);
        // What is in the record stays there as it is.
        if (same(cell.base, cell.opened)) return false;
        return this.#madeOf(cell.id).map(id => this.single.get(id))
            .some(source => source && source.waiting !== null && !source.isEdited && counts(source.waiting));
    }

    /** Whether the shown answer is only suggested: it is not in the record, and the next save does not have to include it. */
    isSuggested(cell) { return this.#suggested.has(cell); }

    get suggested() { return [...this.#suggested]; }

    /**
     * Whether a save would leave this answer out: its page is not the open one, and nothing else of that page is saved with
     * it. The server decides in the same way (SaveService.stillWaiting).
     */
    isHeld(cell) {
        return this.isSuggested(cell) && this.#waits(cell, page => page === '' || Boolean(this.page) && page !== this.page && !this.#changedPages.has(page));
    }

    /** Whether a save turns suggested answers into recorded ones. */
    get hasPageToSave() { return this.suggested.some(cell => !this.isHeld(cell)); }

    /** A suggested answer about which the clinician has not decided. */
    isAwaiting(cell) { return !this.readOnly && cell.waiting !== null && !cell.isEdited; }

    /** The clinician takes over a suggested answer as it is. */
    confirm(cell) {
        if (!this.isAwaiting(cell)) return;
        this.#during(() => {
            cell.isConfirmed = true;
            this.#turn.cells.add(cell);
        });
    }

    /** Whether a save finds no answer here. The server judges what is stored, so a suggestion that it leaves out does not count. */
    #isUnansweredFor(cell) { return cell.answer.state !== 'INVALID' && (!isAnswered(cell.answer) || this.isHeld(cell)); }

    // ---- repeating groups

    #rowsChanged(group, since = 'base') {
        const {[since]: before, now} = this.occurrences.get(group);
        return before.length !== now.length || before.some((row, index) => row !== now[index]);
    }

    /** Whether a question has one answer at this place: outside repeating groups, or in the row itself. */
    #isBeside(id, row) { return [undefined, null, row?.group].includes(this.question(id).group); }

    /** Whether a question was changed since the opening of this window, for a question of another group in any of its rows. */
    #isChangedHere(id, row) {
        if (this.#isBeside(id, row)) return this.cell(id, row).isChangedHere;
        return this.#rowsChanged(this.question(id).group, 'atOpening') || this.cells(id).some(cell => cell.isChangedHere);
    }

    #setRows(group, rows, seen) {
        const before = new Set(this.rows(group.id));
        this.occurrences.get(group.id).now = rows;
        // As in the save: in a new row also what only reads answers above the table, chart information or nothing at all.
        for (const row of rows) if (!before.has(row)) seen.add(row);
        this.#touch('group:' + group.id, seen);
        // Lists over the group have other entries now, although no single answer changed.
        for (const question of group.items) this.#touch('item:' + question.id, seen);
    }

    /** Whether a row of the group could be stored at this site. */
    isGroupAvailable(id) { return this.group(id).items.some(question => !this.unavailable.has(question.id)); }

    /** Adds an empty row at the end; null when the group is full. */
    addRow(id) {
        const group = this.group(id);
        const rows = this.rows(id);
        if (this.readOnly || !this.isGroupAvailable(id) || group.max && rows.length >= group.max) return null;
        const row = new Row(NEW_ROW + ++this.#newRows, group, null, true);
        this.#during(seen => this.#setRows(group, [...rows, row], seen));
        return row;
    }

    removeRow(row) {
        if (this.readOnly) return;
        this.#during(seen => this.#setRows(this.group(row.group), this.rows(row.group).filter(other => other !== row), seen));
    }

    /** Moves a row by one place, up (-1) or down (1); false at the end of the list. */
    moveRow(row, step) {
        const rows = [...this.rows(row.group)];
        const from = rows.indexOf(row);
        const to = from + step;
        if (this.readOnly || from < 0 || to < 0 || to >= rows.length) return false;
        rows.splice(to, 0, ...rows.splice(from, 1));
        this.#during(seen => this.#setRows(this.group(row.group), rows, seen));
        return true;
    }

    // ---- checking

    /** True when something would be lost if the window closed now. */
    get isDirty() {
        for (const cell of this.everyCell()) if (cell.isEdited) return true;
        return [...this.groups.keys()].some(id => this.#rowsChanged(id));
    }

    /** Problem of what was typed into one question, whatever is being done; null when it can be saved. */
    problem(cell) {
        const {answer: now, question} = cell;
        if (now.state === 'INVALID') return {kind: 'invalid', text: now.problem};
        if (cell.isChanged && !isStorable(now.text ?? '')) return {kind: 'characters'};
        const used = lengthOf(now.text ?? '');
        return cell.isChanged && question.maxLength > 0 && used > question.maxLength ? {kind: 'length', params: {used, limit: question.maxLength}} : null;
    }

    /** What was typed and cannot be saved as it is, as findings. */
    problems() {
        return [...this.everyCell()].map(cell => ({cell, problem: this.problem(cell)})).filter(({problem}) => problem)
            .map(({cell, problem}) => ({severity: 'error', ...problem, cells: [cell]}));
    }

    /**
     * What is wrong at the given events (change, save, complete, print, leavePage, nextPage, open).
     *
     * @param counts test for the questions that matter, for one page only
     * @return array of {kind, id, severity, message, params, cells}: message is one of the package, otherwise the engine names the kind
     */
    findings(events, {submission, counts = () => true} = {}) {
        const found = [];
        const {moment} = this;
        const add = finding => { if (!finding.cells.length || finding.cells.some(counts)) found.push({severity: 'error', ...finding}); };
        const isOpen = cell => { const gate = this.gate(cell); return gate.enabled && gate.shown; };
        const missing = new Set();
        const require = (cell, message) => {
            const isHeld = this.isHeld(cell);
            if (missing.has(cell) || !this.#isUnansweredFor(cell) || !isOpen(cell)) return;
            missing.add(cell);
            add({kind: isHeld ? 'suggested' : 'required', message: isHeld ? undefined : message, cells: [cell]});
        };
        for (const cell of this.everyCell()) {
            const problem = this.problem(cell);
            if (problem) add({...problem, cells: [cell]});
            else if (cell.isStale && !cell.isAccepted && events.includes('save'))
                add({kind: 'stale', id: 'calculation:' + cell.id, severity: 'confirm', cells: [cell]});
        }
        if (events.includes('complete')) {
            for (const cell of this.everyCell()) if (cell.question.required) require(cell);
            for (const {id, min, page} of this.groups.values()) if (this.isPageOpen(page) && min > this.rows(id).length) add({kind: 'rows', params: {min}, group: id, cells: []});
            for (const choice of new Set([...this.choices.values()].flat())) {
                if (!choice.required) continue;
                for (const row of this.#places([this.question(choice.members[0]).group])) {
                    const cells = choice.members.map(member => this.cell(member, row));
                    if (cells.every(cell => cell.value !== true || this.isHeld(cell)) && cells.some(isOpen)) add({kind: 'choice', label: choice.label, cells});
                }
            }
        }
        const unknown = new Map();
        for (const rule of this.dependencies) {
            if (rule.effect !== 'require' || !rule.on.some(event => events.includes(event))) continue;
            for (const [row, active] of rule.active) for (const cell of this.#cellsAt(rule, row)) {
                if (active) require(cell, rule.message);
                else if (rule.unknown.has(row) && this.#isUnansweredFor(cell) && isOpen(cell)) unknown.set(cell, rule.unknown.get(row));
            }
        }
        // A rule that is certain has already said that the question has to be answered.
        for (const [cell, reason] of unknown) if (!missing.has(cell)) add({kind: 'unknown', id: 'required:' + cell.id, severity: 'confirm', reason, cells: [cell]});
        for (const check of this.checks) {
            if (!check.on.some(event => events.includes(event))) continue;
            for (const row of this.#places([check.group])) {
                if (!check.always && !check.items.some(item => this.#isChangedHere(item, row))) continue;
                const cells = check.items.flatMap(item => this.#isBeside(item, row) ? [this.cell(item, row)] : this.cells(item));
                const {id, severity, message} = check;
                // To go on, an entry that cannot be read is as wrong as a number that is out of range.
                const unread = severity === 'error' && events.includes('nextPage') ? cells.filter(({answer}) => answer.state === 'INVALID') : [];
                if (unread.length) {
                    add({kind: 'check', id, severity, message, row, cells: unread, moment});
                    continue;
                }
                // A count of a list that could not be read is zero. That would answer the check, and nobody has looked.
                if (this.lackOfResult(check.valid, {row}) !== null)
                    add({kind: 'unchecked', id: 'unchecked:' + id, severity: severity === 'warning' ? severity : 'confirm', reason: this.#reasonIn(expression(check.valid).keys, row), row, cells});
                else if (this.value(check.valid, {row, submission, moment}) === false) add({kind: 'check', id, severity, message, row, cells, moment});
            }
        }
        return found;
    }

    // ---- saving

    /**
     * Whether the answer was calculated here, or typed over a calculated one. It is sent although it reads like the recorded
     * one or is empty: the server knows that an input changed, and would store its own result under what the page shows.
     * One that waits for a command is never calculated there by itself, so what is not sent stays what the page shows.
     */
    #isOwnResult(cell) {
        const node = this.calculations.get(cell.id);
        return node && node.automatic && !node.locked && !cell.isStale && !this.isSuggested(cell) && !this.unavailable.has(cell.id) && (cell.row?.isNew || !this.#isUntouched(node.sources, cell.row));
    }

    /**
     * The changes in the form of the save request. An entry that is no answer has no representation and is left out.
     *
     * @param without questions outside of rows whose new value the server has already
     */
    patch(without = []) {
        const wire = ({answer: {state, text}, question}) => state === 'BLANK' ? '' : state !== 'VALUE' ? null : question.type === 'boolean' ? text === 'true' : text;
        const changes = cells => Object.fromEntries([...cells].filter(cell => (cell.isEdited || this.#isOwnResult(cell)) && !['INVALID', 'UNREPRESENTED'].includes(cell.answer.state)).map(cell => [cell.id, wire(cell)]));
        const rows = {};
        for (const id of this.groups.keys()) {
            const lines = this.rows(id).map(row => ({key: row.key, set: changes(row.cells.values())}));
            if (this.#rowsChanged(id) || lines.some(line => Object.keys(line.set).length)) rows[id] = lines;
        }
        return {set: changes([...this.single.values()].filter(({id}) => !without.includes(id))), rows};
    }

    /** Remembers the answers of this moment for {@link saved}. */
    snapshot() {
        const cells = [...this.everyCell()];
        return {answers: new Map(cells.map(cell => [cell, cell.answer])), stale: cells.filter(cell => cell.isStale), suggested: new Set(this.#suggested),
            replaced: cells.filter(cell => cell.replaced !== null).map(cell => [cell, cell.replaced]),
            rows: new Map([...this.occurrences].map(([id, {now}]) => [id, now])), renewed: new Map([...this.#renewed].map(operation => [operation, this.results.get(operation)]))};
    }

    /**
     * Makes the answers that were sent the saved ones. Everything entered after the snapshot stays an unsaved change.
     *
     * @param reply rowKeys: the keys of all rows of every group after the save, in the order in which the rows were sent.
     *     waiting: the prefilled answers that this save left out, as in the page data. assigned: answers that this save has set.
     *     stored: like the answers of the page data, those that the record holds and the page does not show, for example a "No"
     *     that its column makes of no answer, or a result that only the server has calculated. Its rows have their new keys.
     *     untouched: the places of these whose answer nobody has changed since the opening, as the "No" of such a column.
     *     outdated: as in the page data, the results that do not belong to the answers beside them
     * @throws Error before anything is changed, when it is not known which row, question or suggestion the server means
     */
    saved(snapshot, {rowKeys, waiting, assigned = {}, stored = {}, untouched = [], outdated}) {
        const given = new Map(Object.entries(assigned).map(([id, pair]) => [this.single.get(this.question(id).id), received(pair, id)]));
        if (given.has(undefined)) throw new Error('An assigned answer is in a row');
        for (const [id, rows] of snapshot.rows) {
            const keys = rowKeys?.[id];
            if (!Array.isArray(keys) || keys.length !== rows.length || new Set(keys).size !== rows.length) throw new Error('Row keys of ' + id + ' do not fit');
        }
        if (!waiting && snapshot.suggested.size) throw new Error('Suggestions that are left are not known');
        const isLeftOut = cell => snapshot.suggested.has(cell) && (cell.waiting !== null ? Object.hasOwn(waiting, cell.id)
            : this.#madeOf(cell.id).some(id => Object.hasOwn(waiting, id)));
        const leftOut = new Set([...snapshot.answers.keys()].filter(isLeftOut));
        const held = this.#heldAnswers(snapshot, rowKeys, stored);
        const cellsAt = (places, what) => new Set(places.map(place => this.#cellAt(place, what, snapshot, rowKeys)));
        const kept = cellsAt(untouched, 'untouched answer');
        const old = outdated && cellsAt(outdated, 'outdated result');
        const later = [];
        const beforeWritten = new Map();
        for (const [cell, sent] of snapshot.answers) {
            if (leftOut.has(cell)) continue;
            const now = cell.answer;
            if (sent.state !== 'INVALID' || given.has(cell)) {
                if (!same(given.get(cell) ?? sent, cell.base)) this.#storedTexts.delete(cell);
                // Nobody has changed a question by leaving it as it was, whatever its column makes of that. A result of the server is a change.
                if (kept.has(cell) && held.has(cell)) cell.atOpening = held.get(cell);
                beforeWritten.set(cell, cell.written);
                cell.reset(given.get(cell) ?? held.get(cell) ?? sent);
                cell.written = writtenOf(cell.answer);
                cell.opened = cell.base;
                cell.waiting = null;
                cell.isConfirmed = false;
            }
            if (same(now, sent)) cell.isFollowing = false;
            else later.push([cell, now]);
        }
        for (const [id, rows] of snapshot.rows) {
            rows.forEach((row, index) => {
                row.key = String(rowKeys[id][index]);
                row.isNew = false;
            });
            this.occurrences.get(id).base = rows;
        }
        // What was read while the save was under way is not in it.
        for (const [operation, result] of snapshot.renewed) if (this.results.get(operation) === result) this.#renewed.delete(operation);
        // With what the record holds now and what the chart says now, because the next save compares with that.
        const {conditions, copies} = this.#conditions(snapshot.rows);
        this.dependencies.forEach((rule, index) => { rule.based = conditions[index]; });
        this.copiedAtBase = copies;
        for (const [cell, now] of later) cell.set(now);
        for (const [cell, text] of beforeWritten) cell.written = text;
        this.#during(seen => {
            // The clinician has accepted these, but not what has been entered behind them since. The server may have had what was missing here.
            const isAsSaved = cell => {
                const node = this.calculations.get(cell.id);
                return !node?.automatic || this.#hasOldAnswers(node.sources, cell.row);
            };
            for (const cell of snapshot.stale.filter(({isStale}) => isStale)) {
                cell.isAccepted = isAsSaved(cell);
                if (cell.isAccepted && old && !leftOut.has(cell) && !old.has(cell)) this.#mark(cell, false, seen);
            }
            // Behind these stood a suggestion that the save has made an answer. Nobody has changed anything here, so only the server knows it.
            for (const cell of old ?? []) if (!cell.isStale && !cell.isChanged && !leftOut.has(cell) && isAsSaved(cell)) {
                this.#mark(cell, true, seen);
                cell.isAccepted = true;
            }
            for (const cell of snapshot.answers.keys()) if (!leftOut.has(cell)) cell.isOldInRecord = old ? old.has(cell) : cell.isStale && cell.isAccepted;
            // What was entered meanwhile was compared with the record before this one.
            for (const [cell] of later) if (!cell.isManual) this.#markOld(cell, seen);
            this.#followLater(later.map(([cell]) => cell), seen);
            // The save has settled what took the place of a typed value before it, not what did so while it was under way.
            for (const [cell, replaced] of snapshot.replaced) if (cell.replaced === replaced) {
                cell.replaced = null;
                this.#turn.cells.add(cell);
            }
            // What the record holds counts from now on. A recorded result stays until something else changes, as at an opening.
            for (const cell of new Set([...given.keys(), ...held.keys()])) {
                this.#turn.cells.add(cell);
                this.#touch('item:' + cell.id, seen);
                if (cell.answer.state !== 'INVALID') this.#tellText(cell, seen);
            }
            for (const cell of beforeWritten.keys()) if (cell.answer.state !== 'INVALID') this.#tellText(cell, seen);
            this.returned.forEach(cell => this.#turn.cells.add(cell));
            this.returned.clear();
            this.#touch('stored', seen);
            this.#touch('record', seen);
        });
    }

    /**
     * What was entered while a save was under way met the rules as they were before it. The next save starts from the new record,
     * so what ends a condition of that one or changes something that is copied counts once more: otherwise that save would clear
     * or replace an answer that the page goes on showing. A condition that has begun, and a result that can be typed over, have
     * had their effect already, and nobody could tell here what the clinician has typed after it.
     */
    #followLater(cells, seen) {
        const changed = new Set(cells.flatMap(({id}) => ['item:' + id, 'written:' + id, 'column:' + id]));
        for (const [id, {items}] of this.groups) if (this.#rowsChanged(id)) ['group:' + id, ...items.flatMap(item => ['item:' + item.id, 'column:' + item.id])].forEach(key => changed.add(key));
        if (!changed.size) return;
        for (const rule of this.dependencies) {
            const ended = [...rule.held].filter(([row, canHold]) => !canHold && rule.based.get(row) === true);
            if (!ended.length) continue;
            rule.held = new Map([...rule.held, ...ended.map(([row]) => [row, true])]);
            seen.add(rule);
        }
        for (const node of this.order)
            if ((node.kind === 'copy' || node.kind === 'calculation' && node.automatic && node.locked) && [...node.sources].some(source => changed.has(source))) seen.add(node);
    }

    /** Answers that the record holds in another form than they were sent, or that only the server has set, by their place in this window. */
    #heldAnswers(snapshot, rowKeys, {values = {}, rows = {}}) {
        const held = new Map();
        const take = (answers, cellOf) => {
            for (const [id, pair] of Object.entries(answers)) {
                const cell = cellOf(this.question(id).id);
                if (!cell) throw new Error('No place for the stored answer of ' + id);
                held.set(cell, received(pair, id));
            }
        };
        take(values, id => this.single.get(id));
        for (const [group, lines] of Object.entries(rows)) for (const {key, values: answers} of lines) {
            const row = snapshot.rows.get(this.group(group).id)[rowKeys[group].findIndex(each => String(each) === String(key))];
            take(answers, id => row?.cells.get(id));
        }
        return held;
    }

    /** The question at a place that a save response names, with the new key of its row. */
    #cellAt({item, row}, what, snapshot, rowKeys) {
        const {id, group} = this.question(item);
        const cell = group ? snapshot.rows.get(group)[rowKeys[group].findIndex(key => String(key) === row)]?.cells.get(id) : row === null && this.single.get(id);
        if (!cell) throw new Error(`No place for the ${what} of ${item}`);
        return cell;
    }

    #derive() {
        for (const node of this.derivedNodes.values()) {
            this.derived.set(node.name, this.value(node.value));
            Object.assign(node, {lack: this.#lackOf(node.ownKeys), lackOfResult: this.#lackOf(node.ownKeys, null, true)});
        }
    }

    /** What the conditions of dependencies and copies decide with these rows and the answers as they are now, before anything follows from these. */
    #conditions(rows) {
        const shown = this.derived;
        const later = [...rows.keys()].map(id => [id, this.rows(id)]);
        for (const [id, lines] of rows) this.occurrences.get(id).now = lines;
        const lacks = [...this.derivedNodes.values()].map(node => [node, {lack: node.lack, lackOfResult: node.lackOfResult}]);
        this.derived = new Map(shown);
        this.#derive();
        const conditions = this.dependencies.map(({when, groups}) => new Map(this.#places(groups).map(row => [row, this.#canHold(when, row)])));
        const copies = this.#copiesNow();
        this.derived = shown;
        for (const [node, lack] of lacks) Object.assign(node, lack);
        for (const [id, lines] of later) this.occurrences.get(id).now = lines;
        return {conditions, copies};
    }

    /** Rows of a draft with the rows of this window that they mean, and the ids of the groups that no longer fit. */
    #draftRows(patch) {
        const found = [];
        const left = [];
        for (const [id, lines] of Object.entries(patch.rows ?? {})) {
            const group = this.groups.get(id);
            // The draft knows the rows as they were at opening. A save in this window can have given them other keys.
            const known = new Map((group ? this.rows(id) : []).filter(({openedKey}) => openedKey !== null).map(row => [row.openedKey, row]));
            // An existing row holds only its changes here. Without the row itself they would replace it by a nearly empty one.
            if (!group || lines.some(({key, set}) => !known.has(key) && !key.startsWith(NEW_ROW) ||
                    Object.keys(set ?? {}).some(item => this.unavailable.has(item) || this.questions.get(item)?.group !== id))) left.push(id);
            else found.push({group, lines, known});
        }
        return {found, left};
    }

    /** Whether an answer of a draft counts. A result that nobody can type over is calculated from the answers of the draft. */
    #isTaken({id}) {
        const node = this.calculations.get(id);
        return !node || !node.automatic || !node.locked;
    }

    /**
     * Puts the changes of a draft into the form as edits.
     *
     * @param parse makes an answer from a text for one cell, as if it had been typed
     * @param requireAll leave the editor untouched when the offer has to stay pending
     * @return ids of the questions and groups that no longer fit
     */
    restore(patch, parse, {requireAll = false} = {}) {
        const {found, left} = this.#draftRows(patch);
        if (requireAll) {
            for (const id of Object.keys(patch.set ?? {})) if (this.unavailable.has(id) || !this.single.has(id)) left.push(id);
            if (left.length) return left;
        }
        const answers = [];
        const collect = (values, row) => {
            for (const [id, value] of Object.entries(values ?? {})) {
                const cell = this.questions.has(id) ? this.cell(id, row) : null;
                if (cell && !this.unavailable.has(id)) answers.push([cell, value === null ? NULL : parse(cell, String(value))]);
                else left.push(id);
            }
        };
        this.#during(seen => {
            for (const {group, lines, known} of found) {
                const rows = lines.map(({key}) => known.get(key) ?? new Row(NEW_ROW + ++this.#newRows, group, null, true));
                this.#setRows(group, [...rows, ...this.rows(group.id).filter(({openedKey}) => openedKey === null)], seen);
                lines.forEach(({set}, index) => collect(set, rows[index]));
            }
            collect(patch.set, null);
            for (const [cell, given] of answers) if (!this.calculations.has(cell.id)) this.#enter(cell, given, seen);
        });
        // A result that the clinician had typed over comes after the calculation that would replace it.
        this.#during(seen => {
            for (const [cell, given] of answers) {
                const node = this.calculations.get(cell.id);
                if (!node || same(cell.answer, given)) continue;
                // Calculated from recorded answers that were typed again: nothing else in the draft tells that.
                if (node.automatic && !this.#isBlocked(node, cell.row) && (node.locked || sameResult(this.#resultOf(node, cell), given))) {
                    cell.isFollowing = true;
                    this.#calculate(node, cell.row, seen, false);
                }
                if (!this.#isTaken(cell) || sameResult(cell.answer, given)) continue;
                this.#write(cell, given, seen);
                cell.replaced = null;
                cell.typed = isRecorded(given) ? given.text : null;
                if (!isRecorded(given) && !cell.isChanged) continue;
                cell.isManual = node.automatic;
                this.#mark(cell, false, seen);
            }
        });
        // What the draft leaves out was taken away in another window. Only what this one takes away comes back.
        for (const cell of this.everyCell()) cell.cleared = null;
        return left;
    }

    /** What {@link restore} would replace or remove of the answers that are recorded here now: {cell, next}. */
    replacedBy(patch, parse) {
        // Project the choice changes without touching the live answers before the user confirms.
        // A mirror can belong to a second choice, and the draft may also name the cleared cell.
        const changes = new Map();
        const add = (cell, next) => {
            if (!cell || this.unavailable.has(cell.id) || !this.#isTaken(cell)) return;
            const prior = changes.get(cell) ?? cell.answer;
            const changed = !same(prior, next);
            if (changes.has(cell) && !changed) return;
            changes.set(cell, next);
            if (cell.question.type !== 'boolean') return;
            for (const {relation, others} of this.#others(cell)) for (const other of others) {
                if (relation === 'mirror') {
                    if (changed) add(other, next);
                } else if (next.text === 'true' && (changes.get(other) ?? other.answer).text === 'true' && !this.#isLockedSinceOpening(other)) {
                    add(other, this.#applies(other) ? this.unset(other) : NULL);
                }
            }
        };
        const compare = (values, row) => {
            for (const [id, value] of Object.entries(values ?? {})) {
                const cell = this.questions.has(id) ? this.cell(id, row) : null;
                if (cell) add(cell, value === null ? NULL : parse(cell, String(value)));
            }
        };
        for (const {lines, known} of this.#draftRows(patch).found) {
            for (const [key, row] of known) if (!lines.some(line => line.key === key)) row.cells.forEach(cell => add(cell, NULL));
            for (const {key, set} of lines) if (known.has(key)) compare(set, known.get(key));
        }
        compare(patch.set, null);
        return [...changes].filter(([cell, next]) => (isRecorded(cell.answer) || cell.isEdited) && !same(cell.answer, next))
            .map(([cell, next]) => ({cell, next}));
    }
}

/** Dependency order, and the order of the file where nothing depends. Also finds the answers that each node is made of. */
function inOrder(nodes) {
    const makers = new Map();
    for (const node of nodes) makers.set(node.output, [...list(makers.get(node.output)), node]);
    const ordered = [];
    const state = new Map();
    const visit = node => {
        if (state.get(node) === 'done') return;
        if (state.has(node)) throw new Error('Circular calculation ' + node.output);
        state.set(node, 'open');
        node.sources = new Set();
        for (const key of node.keys) {
            if (/^(item|written|column|group|result):/.test(key)) node.sources.add(key);
            for (const maker of list(makers.get(key.replace(/^(written|column):/, 'item:')))) {
                visit(maker);
                // One that waits for a command stays as it is when its own answers change, and so does what is made of it.
                if (maker.kind === 'calculation' && !maker.automatic) continue;
                // Behind the results of all rows are the answers of all rows.
                maker.sources.forEach(source => node.sources.add(key.startsWith('column:') ? source.replace(/^item:/, 'column:') : source));
            }
        }
        state.set(node, 'done');
        ordered.push(node);
    };
    nodes.forEach(visit);
    return ordered;
}
