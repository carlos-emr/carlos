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
import {compile, equal, evaluate, formatDate, formatValue, parseDate, parseDecimal, parseValue, references} from './expression.js';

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

export const isRecorded = answer => answer.state === 'VALUE' || answer.state === 'UNREPRESENTED';
const same = (one, other) => one.state === other.state && one.text === other.text;
const list = value => value ?? [];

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

function received(pair, id) {
    if (!pair) return ABSENT;
    const [state, text] = pair;
    if (!STATES.has(state)) throw new Error('Unknown answer state of ' + id);
    return state === 'NULL' ? NULL : state === 'BLANK' ? BLANK : answerOf(state, String(text));
}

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
        /** Typed instead of a result that could not be calculated. Only an explicit recalculation replaces it. */
        this.isManual = false;
        this.reset(initial ?? opened);
    }

    get id() { return this.question.id; }

    get isChanged() { return !same(this.answer, this.base); }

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

/** One occurrence of a repeating group. The object stays the same when the server gives a new row its key. */
class Row {
    constructor(key, group, values, isNew) {
        this.key = key;
        this.group = group.id;
        this.isNew = isNew;
        this.cells = new Map(group.items.map(question => [question.id, new Cell(question, this, received(values?.[question.id], question.id))]));
    }

    get values() {
        return Object.fromEntries([...this.cells].map(([id, cell]) => [id, cell.value]));
    }

    get isEmpty() {
        return [...this.cells.values()].every(cell => cell.answer.state !== 'INVALID' && !isRecorded(cell.answer));
    }
}

/**
 * What an expression can read at one place of the form. The scope is {row, items, variables, submission}: the row of a
 * repeating group, the questions and the values that a command received, and the submission that is being checked.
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

    column(id) { return this.model.cells(id).map(cell => cell.value); }

    stored(id) {
        const cell = this.model.cell(id, this.scope.row);
        return cell ? cell.valueOf(cell.opened) : null;
    }

    fact(name) { return this.model.facts.get(name) ?? null; }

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

    at(values) { return new Context(this.model, {...this.scope, row: undefined, values}); }
}

const KEYS = {item: 'item:', column: 'item:', derived: 'derived:', result: 'result:', group: 'group:', stored: 'stored', record: 'record',
    fact: null, parameter: null, var: null, submission: null};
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
    #newRows = 0;
    #turn = null;
    // Operations whose result is another one than at opening, as far as stored results are concerned.
    #renewed = new Set();

    constructor(data) {
        this.data = data;
        const {questions, groups, answers, initial, behaviour, record} = data;
        this.readOnly = record.isReadOnly === true || !data.editor?.token || ![undefined, 'edit'].includes(data.view);
        this.questions = new Map(Object.entries(questions).map(([id, question]) => {
            if (!Object.hasOwn(TYPES, question.type)) throw new Error('Unknown question type of ' + id);
            return [id, {...question, id, control: data.layout?.controls?.[id] ?? {}}];
        }));
        this.groups = new Map(Object.entries(groups ?? {}).map(([id, group]) => [id, {...group, id, items: group.items.map(item => this.question(item))}]));
        this.facts = typedMap(data.facts, data.types?.facts);
        this.parameters = typedMap(data.parameters, data.types?.parameters);
        this.results = new Map(Object.entries(data.results ?? {}).map(([name, result]) => [name, this.typedResult(name, result)]));
        this.setRecord(record);
        this.single = new Map();
        for (const question of this.questions.values()) {
            if (!question.group) this.single.set(question.id, new Cell(question, null, received(answers?.values?.[question.id], question.id),
                initial?.[question.id] && received(initial[question.id], question.id)));
        }
        this.occurrences = new Map([...this.groups.values()].map(group => {
            const rows = list(answers?.rows?.[group.id]).map(({key, values}) => new Row(key, group, values, false));
            return [group.id, {base: rows, now: rows}];
        }));
        this.derived = new Map();
        this.#readRules(behaviour ?? {});
        for (const node of this.derivedNodes.values()) {
            this.derived.set(node.name, this.value(node.value));
            node.isBlocked = this.#isBlocked(node);
        }
        for (const rule of this.dependencies) this.#activate(rule);
        // A new record starts with its results. One that needs missing chart information is empty, and that has to be seen.
        if (record.isNew) for (const node of this.order) {
            if (node.kind !== 'calculation' || !node.automatic || node.group || !this.#isBlocked(node) || this.#isUnanswered(node)) continue;
            this.single.get(node.id).isStale = true;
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
    cells(id) {
        const {group} = this.question(id);
        return group ? this.rows(group).map(row => row.cells.get(id)) : [this.single.get(id)];
    }

    rows(group) {
        return this.occurrences.get(this.group(group).id).now;
    }

    *everyCell() {
        yield* this.single.values();
        for (const {now} of this.occurrences.values()) for (const row of now) yield* row.cells.values();
    }

    /** Value of an expression of the package at one place of the form; see {@link Context}. */
    value(json, scope) {
        return evaluate(expression(json).code, new Context(this, scope));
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
        return json === undefined ? null : this.#lackOf(expression(json).keys, scope?.row);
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

    setRecord(record) {
        this.data.record = record;
        const day = value => value ? parseValue('date', String(value).slice(0, 10)) : null;
        this.record = new Map(Object.entries({...record, id: record.id === null || record.id === undefined ? null : String(record.id),
            created: day(record.created), edited: day(record.edited), page: this.page ?? record.page ?? null}));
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
        for (const [name, {value}] of Object.entries(behaviour.derived ?? {}))
            nodes.push({kind: 'derived', output: 'derived:' + name, name, value, keys: expression(value).keys, isBlocked: false});
        this.copies = new Map();
        for (const {from, to, when = true} of list(behaviour.copies)) {
            const node = {kind: 'copy', output: 'item:' + to, id: to, from: this.question(from).id, when,
                keys: new Set(['item:' + from, ...inputs(when)]), group: this.question(to).group};
            nodes.push(node);
            this.copies.set(to, node);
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
            const rule = {...source, keys: expression(source.when).keys, active: new Map(), on: source.on ?? ['save'],
                groups: new Set(source.items.map(item => this.question(item).group ?? null))};
            for (const item of rule.items) this.rulesOf.set(item, [...list(this.rulesOf.get(item)), rule]);
            return rule;
        });
        this.checks = list(behaviour.checks).map(source => {
            if (![undefined, 'error', 'confirm', 'warning'].includes(source.severity)) throw new Error('Unknown severity ' + source.severity);
            const items = list(source.items);
            const groups = new Set(items.map(item => this.question(item).group).filter(Boolean));
            return {...source, items, severity: source.severity ?? 'error', on: source.on ?? ['save'], always: source.scope === 'always' || !items.length,
                group: groups.size === 1 ? [...groups][0] : null};
        });
    }

    /** Places at which a rule is evaluated: once, and once per row for questions of a repeating group. */
    #places(groups) {
        return [...groups].flatMap(group => group ? this.rows(group) : [undefined]);
    }

    /** Evaluates the condition of a dependency and returns the places where it is no longer what it was. */
    #activate(rule) {
        const turned = [];
        const active = new Map();
        for (const row of this.#places(rule.groups)) {
            const now = this.isTrue(rule.when, {row});
            const before = rule.active.get(row);
            active.set(row, now);
            if (before !== now) turned.push({row, now, before});
        }
        rule.active = active;
        return turned;
    }

    /** Questions of a rule at one of its places. */
    #cellsAt(rule, row) {
        return rule.items.filter(item => (this.question(item).group ?? null) === (row?.group ?? null)).map(item => this.cell(item, row));
    }

    /** What the rules allow at one question now. */
    gate(cell) {
        const gate = {enabled: true, shown: true, required: cell.question.required === true, locked: cell.question.readOnly === true || this.readOnly};
        for (const rule of list(this.rulesOf.get(cell.id))) {
            const active = rule.active.get(cell.row ?? undefined) === true;
            if (rule.effect === 'enable') gate.enabled &&= active;
            else if (rule.effect === 'show') gate.shown &&= active;
            else if (rule.effect === 'require') gate.required ||= active;
            else gate.locked ||= active;
        }
        const copy = this.copies.get(cell.id);
        if (copy && this.isTrue(copy.when, {row: cell.row}) || this.calculations.get(cell.id)?.locked) gate.locked = true;
        return gate;
    }

    /** Whether a rule of the form locks a question now. A command cannot change it either. */
    isLockedByRule(cell) {
        return list(this.rulesOf.get(cell.id)).some(rule => rule.effect === 'lock' && rule.active.get(cell.row ?? undefined) === true);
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
            for (const [cell, value] of changes) {
                this.#write(cell, value, seen);
                const node = this.calculations.get(cell.id);
                // Typing the old result again does not make it a current one.
                if (node) cell.isManual = cell.isChanged && (cell.isManual || this.#isBlocked(node, cell.row));
                if (cell.isManual) this.#mark(cell, false, seen);
            }
        });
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
        if (turn.keys.size || turn.cells.size) for (const listener of this.#listeners) listener(turn);
        this.isBroken = wasBroken;
    }

    #touch(key, seen) {
        this.#turn.keys.add(key);
        seen.add(key);
    }

    #write(cell, given, seen) {
        // Taking an edit back restores the untouched answer exactly, also an unusual empty one.
        const {base} = cell;
        let next = given;
        if (given === NULL && !isRecorded(base) || same(given, base)) next = base;
        if (same(cell.answer, next) && cell.answer.problem === next.problem) return;
        const before = cell.value;
        cell.set(next);
        this.#turn.cells.add(cell);
        if (sameValue(before, cell.value)) return;
        this.#touch('item:' + cell.id, seen);
        for (const choice of list(this.choices.get(cell.id))) {
            const others = choice.members.filter(member => member !== cell.id).map(member => this.cell(member, cell.row)).filter(Boolean);
            if (choice.relation === 'mirror') others.forEach(other => this.#write(other, isRecorded(next) ? next : NULL, seen));
            else if (cell.value === true) others.filter(other => other.value === true).forEach(other => this.#write(other, this.unset(other), seen));
        }
    }

    /** Follows the changes once in dependency order; returns what the dependent answers changed in turn. */
    #settle(seen) {
        const concerns = keys => { for (const key of keys) if (seen.has(key)) return true; return false; };
        for (const node of this.order) {
            if (!concerns(node.keys)) continue;
            if (node.kind === 'derived') {
                const value = this.value(node.value);
                const isBlocked = this.#isBlocked(node);
                if (sameValue(value, this.derived.get(node.name)) && isBlocked === node.isBlocked) continue;
                this.derived.set(node.name, value);
                node.isBlocked = isBlocked;
                this.#touch(node.output, seen);
            } else for (const row of this.#places([node.group])) {
                if (node.kind === 'copy') this.#copy(node, row, seen);
                else if (node.automatic) this.#calculate(node, row, seen, false);
            }
        }
        const next = new Set();
        for (const rule of this.dependencies) {
            if (!concerns(rule.keys) && ![...rule.groups].some(group => seen.has('group:' + group))) continue;
            for (const {row, now, before} of this.#activate(rule)) {
                rule.items.forEach(item => this.#turn.gates.add(item));
                // Only the clinician's own change clears an answer, never what was already contradictory in the record.
                if (now || before !== true || rule.otherwise !== 'clear' || rule.effect === 'lock') continue;
                for (const cell of this.#cellsAt(rule, row)) this.#write(cell, NULL, next);
            }
        }
        for (const [id, copy] of this.copies) if (concerns(copy.keys)) this.#turn.gates.add(id);
        return next;
    }

    #copy(node, row, seen) {
        const target = this.cell(node.id, row);
        const source = this.cell(node.from, row);
        if (!this.isTrue(node.when, {row})) return;
        const untouched = !row?.isNew && this.#isUntouched(node, row);
        this.#write(target, untouched ? target.base : source.answer.state === 'ABSENT' ? NULL : source.answer, seen);
    }

    #calculate(node, row, seen, always) {
        const cell = this.cell(node.id, row);
        if (always) cell.isManual = false;
        else if (cell.isManual) {
            this.#turn.cells.add(cell);
            return;
        }
        // A stored result stays as it was recorded while everything it is made of has the opened value.
        const untouched = !row?.isNew && this.#isUntouched(node, row);
        const isBlocked = this.#isBlocked(node, row) && !this.#isUnanswered(node, row);
        if (untouched && !always) {
            this.#write(cell, cell.base, seen);
            this.#mark(cell, isBlocked && this.data.record.isNew || cell.isStale && cell.isAccepted, seen);
            return;
        }
        if (isBlocked) {
            // An accepted old result has to be accepted again, and so do the results that are made of it.
            if (cell.isAccepted) this.#touch('item:' + cell.id, seen);
            cell.isAccepted = false;
            this.#mark(cell, !untouched || this.data.record.isNew, seen);
            return;
        }
        this.#mark(cell, false, seen);
        const value = this.#isBlocked(node, row) ? null : this.value(node.value, {row});
        if (value !== null) this.#write(cell, answer(textOf(cell.question, value)), seen);
        else if (node.missing !== 'keep') this.#write(cell, node.missing === 'blank' ? BLANK : NULL, seen);
    }

    /** Results that are made of this one follow it, although its value did not change. */
    #mark(cell, isStale, seen) {
        if (!isStale) cell.isAccepted = false;
        if (cell.isStale === isStale) return;
        cell.isStale = isStale;
        this.#turn.cells.add(cell);
        this.#touch('item:' + cell.id, seen);
    }

    /** Whether something that a result is made of is not available: a refused or failed operation, or a result that waits for one. */
    #isBlocked(node, row) { return this.#lackOf(node.keys, row) !== null; }

    #lackOf(keys, row) {
        let found = null;
        for (const key of keys) {
            const at = key.indexOf(':');
            const id = key.slice(at + 1);
            const kind = key.slice(0, at);
            if (kind === 'result' && UNAVAILABLE.has(this.results.get(id)?.state) || kind === 'derived' && this.derivedNodes.get(id)?.isBlocked) return 'unavailable';
            if (kind === 'item' && this.calculations.has(id)) {
                const own = row && this.question(id).group === row.group;
                if ((own ? [row.cells.get(id)] : this.cells(id)).some(cell => cell.isStale)) found = 'stale';
            }
        }
        return found;
    }

    /** Without any answer to calculate from, a result is simply empty: nothing was lost with the chart information. */
    #isUnanswered(node, row) {
        const cells = [...node.sources].filter(source => /^(item|group):/.test(source)).flatMap(source => {
            const id = source.slice(source.indexOf(':') + 1);
            if (source.startsWith('group:')) return this.rows(id).flatMap(line => [...line.cells.values()]);
            return row && this.question(id).group === row.group ? [row.cells.get(id)] : this.cells(id);
        });
        const hasAnswers = [...node.sources].some(source => /^(item|group):/.test(source));
        return hasAnswers && cells.every(cell => cell.value === null);
    }

    /** 'stale': the shown result is an earlier one, or there is none although one is expected. 'manual': a typed value stands where a result could be calculated again. */
    resultState(cell) {
        if (cell.isStale) return 'stale';
        return cell.isManual && !this.#isBlocked(this.calculations.get(cell.id), cell.row) ? 'manual' : null;
    }

    #isUntouched(node, row) {
        for (const source of node.sources) {
            const at = source.indexOf(':');
            const id = source.slice(at + 1);
            const kind = source.slice(0, at);
            if (kind === 'result') {
                if (this.#renewed.has(id)) return false;
            } else if (kind === 'group') {
                if (this.#rowsChanged(id)) return false;
            } else {
                const {group} = this.question(id);
                const inRow = row && group === row.group;
                if (group && !inRow && this.#rowsChanged(group)) return false;
                const cells = inRow ? [row.cells.get(id)] : this.cells(id);
                if (cells.some(cell => !sameValue(cell.value, cell.baseValue))) return false;
            }
        }
        return true;
    }

    /**
     * Calculates stored results now, whatever their mode. Without items: all that wait for a command.
     *
     * @return places whose result could not be calculated because chart information is not available
     */
    calculate(items) {
        const blocked = [];
        if (this.readOnly) return blocked;
        const unknown = items?.find(item => !this.calculations.has(item));
        if (unknown) throw new Error('Unknown calculation ' + unknown);
        this.#during(seen => {
            for (const node of this.order) {
                if (node.kind !== 'calculation' || (items ? !items.includes(node.id) : node.automatic)) continue;
                for (const row of this.#places([node.group])) {
                    if (this.#isBlocked(node, row)) blocked.push(this.cell(node.id, row));
                    this.#calculate(node, row, seen, true);
                }
            }
        });
        return blocked;
    }

    /** New rows of an operation. A failed attempt is not a result: the earlier state stays. */
    setResult(operation, result) {
        // Reading at the second attempt what should have been there at opening is no reason to replace a recorded result.
        if (this.data.record.isNew || !UNAVAILABLE.has(this.results.get(operation)?.state)) this.#renewed.add(operation);
        this.results.set(operation, result);
        this.#during(seen => this.#touch('result:' + operation, seen));
    }

    setPage(id) {
        this.page = id;
        this.record.set('page', id);
        this.#during(seen => this.#touch('record', seen));
    }

    // ---- repeating groups

    #rowsChanged(group) {
        const {base, now} = this.occurrences.get(group);
        return base.length !== now.length || base.some((row, index) => row !== now[index]);
    }

    #setRows(group, rows, seen) {
        this.occurrences.get(group.id).now = rows;
        this.#touch('group:' + group.id, seen);
        // Lists over the group have other entries now, although no single answer changed.
        for (const question of group.items) this.#touch('item:' + question.id, seen);
    }

    /** Adds an empty row at the end; null when the group is full. */
    addRow(id) {
        const group = this.group(id);
        const rows = this.rows(id);
        if (this.readOnly || group.max && rows.length >= group.max) return null;
        const row = new Row('new-' + ++this.#newRows, group, null, true);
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
        for (const cell of this.everyCell()) if (cell.isChanged) return true;
        return [...this.groups.keys()].some(id => this.#rowsChanged(id));
    }

    /** Problem of what was typed into one question, whatever is being done; null when it can be saved. */
    problem(cell) {
        const {answer: now, question} = cell;
        if (now.state === 'INVALID') return {kind: 'invalid', text: now.problem};
        const used = now.text?.length ?? 0;
        return cell.isChanged && question.maxLength > 0 && used > question.maxLength ? {kind: 'length', params: {used, limit: question.maxLength}} : null;
    }

    /**
     * What is wrong at the given events (change, save, complete, print, leavePage, open).
     *
     * @param counts test for the questions that matter, for one page only
     * @return array of {kind, id, severity, message, params, cells}: message is one of the package, otherwise the engine names the kind
     */
    findings(events, {submission, counts = () => true} = {}) {
        const found = [];
        const add = finding => { if (!finding.cells.length || finding.cells.some(counts)) found.push({severity: 'error', ...finding}); };
        const isOpen = cell => { const gate = this.gate(cell); return gate.enabled && gate.shown; };
        const missing = new Set();
        const require = (cell, message) => {
            if (missing.has(cell) || isRecorded(cell.answer) || cell.answer.state === 'INVALID' || !isOpen(cell)) return;
            missing.add(cell);
            add({kind: 'required', message, cells: [cell]});
        };
        for (const cell of this.everyCell()) {
            const problem = this.problem(cell);
            if (problem) add({...problem, cells: [cell]});
            else if (cell.isStale && !cell.isAccepted && events.includes('save'))
                add({kind: 'stale', id: 'calculation:' + cell.id, severity: 'confirm', cells: [cell]});
        }
        if (events.includes('complete')) {
            for (const cell of this.everyCell()) if (cell.question.required) require(cell);
            for (const {id, min} of this.groups.values()) if (min > this.rows(id).length) add({kind: 'rows', params: {min}, group: id, cells: []});
            for (const choice of new Set([...this.choices.values()].flat())) {
                if (!choice.required) continue;
                for (const row of this.#places([this.question(choice.members[0]).group])) {
                    const cells = choice.members.map(member => this.cell(member, row));
                    if (cells.every(cell => cell.value !== true) && cells.some(isOpen)) add({kind: 'choice', label: choice.label, cells});
                }
            }
        }
        for (const rule of this.dependencies) {
            if (rule.effect !== 'require' || !rule.on.some(event => events.includes(event))) continue;
            for (const [row, active] of rule.active) if (active) for (const cell of this.#cellsAt(rule, row)) require(cell, rule.message);
        }
        for (const check of this.checks) {
            if (!check.on.some(event => events.includes(event))) continue;
            for (const row of this.#places([check.group])) {
                const cells = check.items.map(item => this.cell(item, row)).filter(Boolean);
                if (!check.always && !cells.some(cell => cell.isChanged)) continue;
                if (this.value(check.valid, {row, submission}) === false)
                    add({kind: 'check', id: check.id, severity: check.severity, message: check.message, row, cells});
            }
        }
        return found;
    }

    // ---- saving

    /** The changes in the form of the save request. An invalid entry has no representation and is left out. */
    patch() {
        const wire = ({answer: {state, text}, question}) => state === 'BLANK' ? '' : state !== 'VALUE' ? null : question.type === 'boolean' ? text === 'true' : text;
        const changes = cells => Object.fromEntries([...cells].filter(cell => cell.isChanged && cell.answer.state !== 'INVALID').map(cell => [cell.id, wire(cell)]));
        const rows = {};
        for (const id of this.groups.keys()) {
            const lines = this.rows(id).map(row => ({key: row.key, set: changes(row.cells.values())}));
            if (this.#rowsChanged(id) || lines.some(line => Object.keys(line.set).length)) rows[id] = lines;
        }
        return {set: changes(this.single.values()), rows};
    }

    /** Remembers the answers of this moment for {@link saved}. */
    snapshot() {
        const cells = [...this.everyCell()];
        return {answers: new Map(cells.map(cell => [cell, cell.answer])), stale: cells.filter(cell => cell.isStale),
            rows: new Map([...this.occurrences].map(([id, {now}]) => [id, now]))};
    }

    /**
     * Makes the answers that were sent the saved ones. Everything entered after the snapshot stays an unsaved change.
     *
     * @param keys stable keys of new rows by group, as the server gave them
     */
    saved(snapshot, keys) {
        for (const [id, rows] of snapshot.rows) {
            if (rows.some(row => row.isNew && keys?.[id]?.[row.key] === undefined)) throw new Error('Missing row key of ' + id);
        }
        for (const [cell, sent] of snapshot.answers) {
            const now = cell.answer;
            if (sent.state !== 'INVALID') {
                cell.reset(sent);
                cell.opened = sent;
            }
            if (!same(now, sent)) cell.set(now);
        }
        for (const cell of snapshot.stale) cell.isAccepted = cell.isStale;
        for (const [id, rows] of snapshot.rows) {
            for (const row of rows) if (row.isNew) {
                row.key = keys[id][row.key];
                row.isNew = false;
            }
            this.occurrences.get(id).base = rows;
        }
        this.#renewed.clear();
        this.#during(seen => {
            this.#touch('stored', seen);
            this.#touch('record', seen);
        });
    }

    /**
     * Puts the changes of a draft into the form as edits.
     *
     * @param parse makes an answer from a text for one cell, as if it had been typed
     * @return wording of the questions that no longer exist
     */
    restore(patch, parse) {
        const left = [];
        this.#during(seen => {
            const apply = (values, row) => {
                for (const [id, value] of Object.entries(values ?? {})) {
                    const cell = this.questions.has(id) ? this.cell(id, row) : null;
                    if (cell) this.#write(cell, value === null ? NULL : parse(cell, String(value)), seen);
                    else left.push(this.questions.get(id)?.text ?? id);
                }
            };
            for (const [id, lines] of Object.entries(patch.rows ?? {})) {
                const group = this.groups.get(id);
                if (!group) {
                    left.push(id);
                    continue;
                }
                const known = new Map(this.rows(id).map(row => [row.key, row]));
                const rows = lines.map(({key}) => known.get(key) ?? new Row('new-' + ++this.#newRows, group, null, true));
                this.#setRows(group, rows, seen);
                lines.forEach(({set}, index) => apply(set, rows[index]));
            }
            apply(patch.set, null);
        });
        return left;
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
            if (/^(item|group|result):/.test(key)) node.sources.add(key);
            for (const maker of list(makers.get(key))) {
                visit(maker);
                maker.sources.forEach(source => node.sources.add(source));
            }
        }
        state.set(node, 'done');
        ordered.push(node);
    };
    nodes.forEach(visit);
    return ordered;
}
