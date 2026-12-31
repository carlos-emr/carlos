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
import {confirm, inform, showDialog, tickButtons} from './dialogs.js';
import {button, el, freeId, isKey, isTextEntry, withWords} from './dom.js';
import {equal, formatValue, parseDate, parseDecimal} from './expression.js';
import {lookUp, openEmptyWindow, openWindow} from './lookup.js';
import {say, show} from './messages.js';
import {expression, isAnswered, NULL, same, textOf} from './model.js';
import {canonicalAnswer, staleText} from './controls.js';
import {EntryWindow} from './entries.js';
import {known, Owner} from './view.js';

/** Commands that every form has. Those marked true can also be used in a record that is only read. */
const BUILT_IN = {save: false, saveExit: false, exit: true, print: true, nextPage: true, previousPage: true, page: true, help: true, refreshChart: false,
    rowAdd: false, rowRemove: false, rowUp: false, rowDown: false};
const LONG_LIST = 12;
/** Commands and steps that need nothing from the server. They do not wait for a save that is on its way. */
const LOCAL = new Set(['nextPage', 'previousPage', 'page', 'help', 'rowAdd', 'rowRemove', 'rowUp', 'rowDown']);
const LOCAL_STEPS = new Set(['assign', 'clear', 'calculate', 'confirm', 'alert', 'choose', 'ask', 'page', 'focus', 'toggle', 'rows', 'stop', 'help']);

/** Value of an expression in the form in which the server reads it. */
function wire(value) {
    if (value === null || typeof value !== 'object') return value;
    if (Array.isArray(value)) return value.map(wire);
    return Object.getPrototypeOf(value) === Object.prototype ? Object.fromEntries(Object.entries(value).map(([name, entry]) => [name, wire(entry)])) : formatValue(value);
}

/** Rows as a variable: the list, whose fields are those of the first row. */
const asVariable = rows => Object.assign([...rows], Object.fromEntries(Object.entries(rows[0] ?? {}).filter(([name]) => name !== 'length')));

/**
 * Runs what a package lists as steps of a command. A step returns false to end the command. Commands wait for each other,
 * so that a save never overtakes the edit that a slower command is still making. Only the work on the page goes on while
 * the server is being waited for.
 */
export class Commands {
    #queue = Promise.resolve();
    #local = Promise.resolve();
    #running = new Set();
    /** Actions that have been started and have not ended, whether or not they have begun. */
    #count = 0;
    /** Help that stays open in a window of its own, by its step. */
    #beside = new Map();
    #events = new Map();
    /** The open window for entries. */
    #entries = null;
    /** Results that have changed since the clinician has last finished with a question. */
    #calculated = new Set();
    /** The control whose entry a key has ended while the clinician stayed in it. */
    #finished = null;

    constructor(data, model, view, session) {
        this.data = data;
        this.model = model;
        this.view = view;
        this.session = session;
        const {commands = {}, events = [], operations = {}, lifecycle = {}} = data.behaviour ?? {};
        this.definitions = commands;
        this.operations = operations;
        this.lifecycle = known(lifecycle, ['submissions', 'completeOn', 'autosave', 'saveWhen', 'confirmSave', 'readOnlyAfterSave', 'encounterText',
            'enterSaves', 'initialFocus'], 'lifecycle property');
        for (const [name, definition] of Object.entries(commands)) {
            known(definition, ['arguments', 'readOnly', 'steps'], 'property of command ' + name + ':');
            for (const step of definition.steps) if (!Object.hasOwn(STEPS, step.do)) throw new Error('Unknown step ' + step.do);
        }
        for (const event of events) {
            if (!['open', 'change', 'click', 'doubleClick', 'focus', 'leave', 'key'].includes(event.on)) throw new Error('Unknown event ' + event.on);
            this.#definition(event.command);
            for (const item of event.items ?? [null]) {
                const key = event.on + ' ' + (item ?? '');
                this.#events.set(key, [...this.#events.get(key) ?? [], event]);
            }
        }
        model.subscribe(turn => this.#follow(turn));
    }

    // ---- what is offered

    #definition(command) {
        const {name} = typeof command === 'string' ? {name: command} : command;
        if (Object.hasOwn(this.definitions, name)) return this.definitions[name];
        if (Object.hasOwn(BUILT_IN, name)) return null;
        throw new Error('Unknown command ' + name);
    }

    /** Whether this user can use a command in this record. */
    isUsable(command) {
        const definition = this.#definition(command);
        const writes = (definition?.steps ?? []).map(({operation}) => operation).filter(operation => this.operations[operation]?.writes);
        // An entry in the chart needs an editor, answers that can be trusted, and the privileges of this user for it.
        if (writes.length && (!this.session.canWrite || writes.some(operation => this.data.denied?.includes(operation)))) return false;
        return !this.model.readOnly || (definition ? definition.readOnly === true : BUILT_IN[command.name ?? command]);
    }

    /** Whether a button of the command is there at all, when it can be pressed, and what that depends on. */
    offer(command, place) {
        const isOffered = this.isUsable(command);
        const name = command.name ?? command;
        const always = {isOffered, isEnabled: () => true, keys: []};
        if (Object.hasOwn(this.definitions, name)) return always;
        const {model, view} = this;
        if (name === 'nextPage' || name === 'previousPage') {
            const keys = view.layout.pages.flatMap(page => page.when === undefined ? [] : [...expression(page.when).keys]);
            return {isOffered, isEnabled: () => view.pages.neighbour(name === 'nextPage' ? 1 : -1) !== undefined, keys: ['record', ...keys]};
        }
        if (!name.startsWith('row')) return always;
        const {row} = place;
        const group = model.group(command.with?.group ?? row?.group);
        const rows = () => model.rows(group.id);
        const isEnabled = {
            rowAdd: () => model.isGroupAvailable(group.id) && (!group.max || rows().length < group.max), rowRemove: () => rows().length > (group.min ?? 0),
            rowUp: () => rows()[0] !== row, rowDown: () => rows().at(-1) !== row
        }[name];
        return {isOffered, isEnabled, keys: ['group:' + group.id]};
    }

    /** Whether a command only opens references for which this site has no address. Its caption is then nothing but text. */
    leadsNowhere(command) {
        const {links, behaviour} = this.data;
        const steps = this.#definition(command)?.steps ?? [];
        return steps.length > 0 && steps.every(({do: name, link}) => name === 'open' && behaviour.links?.[link]?.to === 'reference' && !links?.[link]?.url);
    }

    /**
     * Whether the last thing that a command does is to open a link for which the server gave no address: the site does not
     * have what it leads to, or this user may not open it. What the command says before would be a promise that nobody keeps.
     */
    endsNowhere(command) {
        const last = this.#definition(command)?.steps?.at(-1);
        // Under a condition it is not always the last step, and an address that names the record is there after the first save.
        return last?.do === 'open' && last.when === undefined && !(last.saved && !this.session.record.id) && !this.data.links?.[last.link]?.url;
    }

    /** Wording of a built-in command for a button without its own. */
    wordingOf(name) {
        return Object.hasOwn(BUILT_IN, name) && !Object.hasOwn(this.definitions, name) && name !== 'page' ? say('action.' + name) : '';
    }

    /** Regions that a command does nothing but open and close. */
    regionsOf(command) {
        const steps = this.#definition(command)?.steps ?? [];
        return steps.length && steps.every(step => step.do === 'toggle') ? steps.flatMap(step => step.regions) : [];
    }

    // ---- starting

    /**
     * Runs an action after everything that was started before it.
     *
     * @param source what the clinician pressed: pressing it again before it has finished does nothing
     * @param isLocal the action needs nothing from the server
     */
    start(source, action, isLocal = false) {
        if (source && this.#running.has(source)) return this.#queue;
        if (source) this.#running.add(source);
        this.#count++;
        const run = earlier => earlier.then(action).catch(error => this.session.fail(error)).finally(() => {
            this.#running.delete(source);
            this.#count--;
            if (!this.#count) this.session.allDone();
        });
        return isLocal ? this.#local = run(this.#local) : this.#queue = run(Promise.all([this.#queue, this.#local]));
    }

    /** Whether changing the page only shows another one. */
    get isPagingLocal() { return this.model.readOnly || this.view.pages.saveOnLeave === 'never'; }

    #isLocal(command) {
        const definition = this.#definition(command);
        const names = definition ? definition.steps.map(step => step.do) : [command.name ?? command];
        return names.every(name => (definition ? LOCAL_STEPS : LOCAL).has(name) && (this.isPagingLocal || !['page', 'nextPage', 'previousPage'].includes(name)));
    }

    press(command, place, source) {
        this.session.noticesSeen();
        return this.start(source, () => this.execute(command, place), this.#isLocal(command));
    }

    /** Runs the commands of an event at a question, and its checks after a change. */
    happen(type, control, event) {
        const {cell, node} = control;
        // What belongs to leaving this box was started by the key. A message that takes the focus for a while and the real end
        // of the visit must not start it again, unless something else was entered or another question was visited.
        if (this.#finished !== control || type === 'change') this.#finished = null;
        else if (type === 'focus' || type === 'leave') return;
        if (type === 'change') {
            this.#check([cell, ...this.#calculated]);
            this.#calculated.clear();
        }
        const wanted = [node.commands?.[type], ...(this.#events.get(type + ' ' + cell.id) ?? []).map(({command}) => command)];
        this.#runAll(wanted, {...control.place, items: {item: cell}}, event);
    }

    #runAll(commands, place, event, control) {
        const usable = commands.filter(command => command !== undefined && this.isUsable(command));
        if (usable.length && event?.type === 'keydown') {
            event.preventDefault();
            if (control && isTextEntry(event.target) && usable.some(command => !this.#isLocal(command))) this.#finishEntry(control, event.target);
        }
        for (const command of usable) this.press(command, place, null);
        return usable.length > 0;
    }

    /**
     * Ends the entry in a text box as leaving it does, so that a save by a key holds everything that this entry sets, as a
     * save by a button does. The clinician stays in the box.
     */
    #finishEntry(control, box) {
        const {selectionStart: from, selectionEnd: to} = box;
        box.blur();
        this.#finished = control;
        box.focus({preventScroll: true});
        if (typeof from === 'number') box.setSelectionRange(from, to);
    }

    key(control, event) {
        const cell = control?.cell;
        const place = control ? {...control.place, items: {item: cell}} : {};
        const own = Object.entries(control?.node.commands?.key ?? {}).filter(([wanted]) => isKey(event, wanted)).map(([, command]) => command);
        const events = [...cell ? this.#events.get('key ' + cell.id) ?? [] : [], ...this.#events.get('key ') ?? []];
        if (this.#runAll([...own, ...events.filter(({key}) => isKey(event, key)).map(({command}) => command)], place, event, control)) return;
        if (this.lifecycle.enterSaves && isKey(event, 'Enter') && !event.isComposing && isTextEntry(event.target) && event.target.localName === 'input')
            this.#runAll(['save'], {}, event, control);
    }

    opened() { this.#runAll(this.#ofOpening, {isOpening: true}); }

    get #ofOpening() { return (this.#events.get('open ') ?? []).map(({command}) => command); }

    /** Operations that the opening of the record as it is now would read, and that nobody has read in this window. */
    notRead() {
        return Object.entries(this.operations).filter(([name, {load, when}]) =>
            load !== 'demand' && when !== undefined && !this.model.results.has(name) && this.model.holds(when)).map(([name]) => name);
    }

    /** Commands of the opening that use what one of these operations gives. */
    #waitingFor(operations) {
        const isReference = value => typeof (value.result ?? value.derived ?? value.item) === 'string' && Object.keys(value).every(key => ['result', 'derived', 'item', 'field'].includes(key));
        const uses = value => typeof value === 'object' && value !== null &&
            (isReference(value) ? operations.some(name => this.model.operationsOf(value).has(name)) : Object.values(value).some(uses));
        return this.#ofOpening.filter(command => this.isUsable(command) && uses(this.#definition(command)?.steps));
    }

    /**
     * Whether those commands would change an answer that is not saved. At the opening there is none. Later one of them could
     * put a value of the chart in the place of what was typed, or beside it, where the two belong to different days.
     */
    wouldReplace(operations) {
        const {model} = this;
        return this.#waitingFor(operations).some(command => this.#definition(command).steps.some(step => {
            const named = step.do === 'assign' ? step.assign.map(({item}) => item) : step.do === 'clear' ? step.items
                : step.do === 'calculate' ? step.items ?? [...model.calculations.keys()] : [];
            return named.map(item => typeof item === 'string' ? item : command.with?.[item.var]).some(item => model.cells(item).some(cell => cell.isEdited));
        }));
    }

    /** Runs the commands of the opening again that waited for these operations. */
    async arrived(operations) {
        for (const command of this.#waitingFor(operations)) await this.execute(command, {isOpening: true});
    }

    /**
     * Results follow every key that is typed. What a check says about them waits until the clinician has finished with the
     * question, as it does for the question itself. Nobody finishes with a question that a command has changed.
     */
    #follow({cells, typed}) {
        for (const cell of cells) if (cell !== typed && this.model.calculations.has(cell.id)) this.#calculated.add(cell);
        if (typed || !this.#calculated.size) return;
        this.#check([...this.#calculated]);
        this.#calculated.clear();
    }

    /** Runs the checks of a change at these questions, and shows what they say at the first of them that the check names. */
    #check(cells) {
        const {model, view} = this;
        const isFollowed = check => check.on.includes('change');
        const changed = cells.filter(({id}) => model.checks.some(check => isFollowed(check) && check.items.includes(id)));
        if (!changed.length) return;
        for (const {id, row, question: {group}} of changed) for (const item of new Set(model.checks.filter(check => isFollowed(check) && check.items.includes(id)).flatMap(check => check.items)))
            for (const other of model.question(item).group === group ? [model.cell(item, row)] : model.cells(item)) if (other) view.setIssue(other);
        for (const finding of model.findings(['change'], {counts: cell => changed.includes(cell)})) {
            if (finding.kind !== 'check' && finding.kind !== 'unchecked') continue;
            const text = view.textOf(finding);
            view.setIssue(changed.find(cell => finding.cells.includes(cell)), text, finding.severity !== 'error');
            view.announce(text);
        }
    }

    // ---- running

    /** @return false when the command ended early */
    async execute(command, place) {
        const {name, with: given = {}} = typeof command === 'string' ? {name: command} : command;
        if (!this.isUsable(command)) return false;
        const definition = this.#definition(command);
        if (!definition) return this.#builtIn(name, given, place);
        // All steps see the same day, that of the start.
        const {moment} = this.model;
        const scope = {row: place.row, items: {}, variables: {...place.variables}, isOpening: place.isOpening, moment};
        for (const [argument, type] of Object.entries(definition.arguments ?? {})) {
            const value = given[argument];
            if (type !== 'item') scope.variables[argument] = value === undefined ? null : this.model.value(value, {...place, moment});
            else if (value !== undefined) scope.items[argument] = this.#target(value, place);
        }
        return this.#run(definition.steps, scope);
    }

    async #run(steps, scope) {
        for (const [index, step] of steps.entries()) {
            // A step under a condition that nobody knows is left out like one whose condition is false, but not silently.
            if (this.model.lack(step.when, scope) && !scope.isTold) {
                scope.isTold = true;
                await this.#tellLack(step.when, scope);
            }
            const rest = () => this.#run(steps.slice(index + 1), scope);
            if (this.model.holds(step.when, scope) && await STEPS[step.do].call(this, step, scope, rest) === false) return false;
        }
        return true;
    }

    /** Whether the page has just said above the form, in the words of the operation, what an expression lacks. */
    #isTold(json, {isOpening}) { return isOpening === true && json !== undefined && this.model.ownWords(json) !== null; }

    /** Says why a step is left out. */
    async #tellLack(json, scope) {
        if (!this.#isTold(json, scope)) await inform(this.model.ownWords(json) ?? say('dialog.unavailable'));
    }

    /** Question that a step names, or that the command received. */
    #target(target, {row, items}) {
        const cell = typeof target === 'string' ? this.model.cell(target, row) : items?.[target.var];
        if (!cell) throw new Error('Unknown question ' + (target.var ?? target));
        return cell;
    }

    #builtIn(name, given, place) {
        const {view, session} = this;
        switch (name) {
            case 'save': case 'saveExit': return session.save(name);
            case 'exit': return session.exit();
            case 'print': return this.printScreen();
            case 'nextPage': return this.openPage(view.pages.neighbour(1), true);
            case 'previousPage': return this.openPage(view.pages.neighbour(-1));
            case 'page': return this.openPage(this.model.value(given.page, place));
            case 'refreshChart': return session.refreshChart();
            case 'help': return inform(say('help.about', this.data.form), say('action.help'));
            default: return this.#moveRow({rowAdd: 'add', rowRemove: 'remove', rowUp: 'up', rowDown: 'down'}[name], given.group ?? place.row?.group, place);
        }
    }

    // ---- answers

    /** A calculated value for a question. A value that needs what is missing, or what nobody can read, is none: lack says why. */
    #valueFor(cell, json, scope) {
        return {cell, value: this.model.value(json, scope), lack: this.model.lackOfResult(json, scope), isTold: this.#isTold(json, scope)};
    }

    /** An answer with this value, as somebody would type it. */
    #answerOf(cell, value) {
        const text = textOf(cell.question, value);
        return text === null ? NULL : canonicalAnswer(cell, text);
    }

    /**
     * Asks once before a step takes the place of other answers. Where one of its questions is locked, the step changes nothing:
     * half of it would look like the whole.
     */
    async #mayReplace(changes, message, scope) {
        const {model, view} = this;
        const effects = changes.filter(({lack}) => !lack).map(({cell, value}) => model.effectOf(cell, this.#answerOf(cell, value)));
        const names = (cells, nameOf) => el('ul', {}, ...[...cells].map(cell => el('li', {text: nameOf(cell)})));
        const locked = new Set(effects.flatMap(effect => effect.locked));
        if (locked.size) {
            await inform([say('replace.locked'), names(locked, cell => view.nameOf(cell))]);
            return false;
        }
        const isAnswer = cell => !model.isDefault(cell) && (cell.value !== false || !model.isOption(cell) && !view.isUnticked(cell));
        const replaced = new Set(effects.flatMap(effect => effect.replaced).filter(isAnswer));
        return !replaced.size || await confirm([view.wording(message, scope), say('replace.answers', {count: replaced.size}), names(replaced, cell => view.sentenceOf(cell))],
            {accept: say('answer.yes'), refuse: say('answer.no')});
    }

    /** Applies values that a command calculated as one edit of the clinician. */
    #assign(changes, {isOpening} = {}) {
        const {model, view} = this;
        const edits = [];
        const locked = [];
        for (const {cell, value} of changes.filter(({lack}) => !lack)) {
            const next = this.#answerOf(cell, value);
            // To choose again what is there ends a contradiction of the record, and that takes a clinician.
            if (isOpening && same(next, cell.answer)) continue;
            if (!model.isLockedByRule(cell)) edits.push([cell, next]);
            else if (next.text !== cell.answer.text) locked.push(cell);
        }
        model.edit(edits);
        edits.forEach(([cell]) => view.settled(cell));
        const told = [...locked.map(cell => say('problem.locked', {question: view.nameOf(cell)})),
            ...changes.filter(({lack, isTold}) => lack && !isTold).map(({cell, lack}) => view.nameOf(cell) + ': ' + say(lack === 'unreadable' ? 'answer.notCalculatedUnreadable' : 'answer.notCalculatedHint'))];
        return told.length ? inform(told) : undefined;
    }

    async assign({assign, confirmReplace}, scope) {
        // Every value is calculated from the answers before the step, whatever the order of the entries.
        const changes = assign.filter(entry => this.model.isTrue(entry.when, scope) || this.model.lack(entry.when, scope))
            .map(({item, value, ifEmpty, when}) => ({...this.#valueFor(this.#target(item, scope), value, scope), ifEmpty, ...this.model.lack(when, scope) ? {lack: 'unavailable', isTold: this.#isTold(when, scope)} : {}}))
            .filter(({cell, ifEmpty}) => !ifEmpty || cell.answer.state !== 'INVALID' && !isAnswered(cell.answer));
        if (confirmReplace !== undefined && !await this.#mayReplace(changes, confirmReplace, scope)) return false;
        await this.#assign(changes, scope);
        return true;
    }

    // ---- rows

    async #moveRow(action, group, scope, values = []) {
        const {model, view} = this;
        let {row} = scope;
        if (action === 'add') {
            row = model.addRow(group);
            if (!row) {
                await inform(say('rows.full', {max: model.group(group).max}));
                return false;
            }
            await this.#assign(values.map(([item, value]) => this.#valueFor(model.cell(item, row), value, scope)));
            view.announce(say('rows.added', {row: model.rows(group).length}));
            const first = [...row.cells.values()].find(cell => view.controlsOf(cell).length);
            if (first) view.focus(first);
            return true;
        }
        if (!row || row.group !== group) throw new Error('No row of ' + group);
        const rows = model.rows(group);
        const at = rows.indexOf(row);
        if (action !== 'remove') {
            if (!model.moveRow(row, action === 'up' ? -1 : 1)) return false;
            view.announce(say('rows.moved', {row: model.rows(group).indexOf(row) + 1}));
            return true;
        }
        if (!row.isEmpty && !await confirm(say('rows.remove'), {accept: say('action.rowRemove')})) return false;
        model.removeRow(row);
        view.announce(say('rows.removed'));
        // The button that had the focus is gone with its row.
        const next = model.rows(group)[Math.min(at, rows.length - 2)];
        const cell = next && [...next.cells.values()].find(other => view.controlsOf(other).length);
        if (cell) view.focus(cell);
        return true;
    }

    async #fill({group, from, assign = {}}, scope) {
        const {model} = this;
        if (await this.#isLacking(from, scope)) return false;
        const entries = model.value(from, scope) ?? [];
        const empty = model.rows(group).filter(row => row.isEmpty);
        let missed = 0;
        const changes = [];
        for (const entry of entries) {
            const row = empty.shift() ?? model.addRow(group);
            if (!row) {
                missed++;
                continue;
            }
            const inside = {...scope, variables: {...scope.variables, row: entry}};
            for (const [item, value] of Object.entries(assign)) changes.push(this.#valueFor(model.cell(item, row), value, inside));
        }
        await this.#assign(changes);
        if (missed) await inform(say('rows.notAdded', {count: missed, max: model.group(group).max}));
        return true;
    }

    rows({group, action, from, assign}, scope) {
        return action === 'fill' ? this.#fill({group, from, assign}, scope) : this.#moveRow(action, group, scope, Object.entries(assign ?? {}));
    }

    // ---- asking

    /** Says that a list cannot be shown, because "nothing was found" would be a different answer. */
    async #isLacking(from, scope) {
        if (this.model.lack(from, scope) === null) return false;
        await this.#tellLack(from, scope);
        return true;
    }

    async choose({title, options, from, label, multiple, other, selected, as}, scope) {
        const {model, view} = this;
        if (await this.#isLacking(from, scope)) return false;
        const labelOf = row => label === undefined ? Object.values(row).filter(value => value !== null).map(show).join(', ')
            : show(model.value(label, {...scope, variables: {...scope.variables, row}}));
        const choices = options ? options.map(option => typeof option === 'string' ? {label: option, value: option}
            : {label: view.wording(option.label, scope), value: model.value(option.value, scope), isLacking: model.lack(option.value, scope) !== null})
            : (model.value(from, scope) ?? []).map(row => ({label: labelOf(row), value: row}));
        const heading = title === undefined ? say('dialog.choose') : view.wording(title, scope);
        const remarks = from === undefined ? [] : model.remarksOf(from);
        if (!choices.length && other === undefined) {
            await inform([say('dialog.nothing'), ...remarks], heading);
            return false;
        }
        const now = [].concat(selected === undefined ? [] : model.value(selected, scope) ?? []);
        const isNow = ({value}) => now.some(entry => equal(entry, value));
        let close;
        const list = el('ul', {class: 'nf-choice-list'}, ...choices.map((choice, index) => el('li', {}, multiple
            ? el('label', {}, ...withWords(el('input', {type: 'checkbox', value: index, checked: isNow(choice), disabled: choice.isLacking}), choice.label))
            : button(choice.label, () => close({value: choice.value}), 'btn btn-sm btn-outline-secondary nf-choice-button' + (isNow(choice) ? ' active' : ''),
                {'aria-current': isNow(choice) ? 'true' : null, disabled: choice.isLacking}))));
        const body = [tickButtons([...list.querySelectorAll('input')]), list, ...remarks.map(text => el('p', {text}))].filter(Boolean);
        if (choices.length > LONG_LIST) {
            const filter = el('input', {type: 'search', class: 'form-control form-control-sm', 'aria-label': say('dialog.search'), placeholder: say('dialog.search')});
            filter.addEventListener('input', () => [...list.children].forEach(item => { item.hidden = !item.textContent.toLowerCase().includes(filter.value.trim().toLowerCase()); }));
            body.unshift(filter);
        }
        const text = other === undefined ? null : el('input', {type: 'text', class: 'form-control form-control-sm'});
        if (text) body.push(el('label', {class: 'nf-dialog-field'}, view.wording(other, scope), text));
        const typed = () => text?.value.trim() ? [text.value.trim()] : [];
        const buttons = [{label: say('dialog.cancel'), value: null}];
        if (multiple) buttons.push({label: say('dialog.ok'), primary: true,
            accept: () => ({value: [...[...list.querySelectorAll('input:checked')].map(input => choices[input.value].value), ...typed()]})});
        else if (text) buttons.push({label: say('dialog.ok'), primary: true, accept: () => typed().length ? {value: typed()[0]} : (text.focus(), false)});
        const result = await showDialog({title: heading, body, buttons, opened: (dialog, finish) => {
            close = finish;
            (dialog.querySelector('[type=search]') ?? dialog.querySelector('.nf-dialog-title')).focus();
        }});
        if (!result) return false;
        scope.variables[as] = Array.isArray(result.value) && from !== undefined ? asVariable(result.value) : result.value;
        return true;
    }

    async ask({message, type = 'text', value, as}, scope) {
        const {model, view} = this;
        const given = value === undefined ? null : model.value(value, scope);
        const problem = el('p', {class: 'nf-error', role: 'alert', id: freeId('nf-ask')});
        const input = el('input', {type: 'text', class: 'form-control form-control-sm', value: given === null ? '' : show(given), 'aria-describedby': problem.id,
            inputmode: type === 'decimal' ? 'decimal' : null});
        const hint = say('date.year-first', {separator: '-'});
        const parse = {text: text => text, decimal: parseDecimal, date: text => parseDate(text)}[type];
        if (!parse) throw new Error('Unknown type ' + type);
        const result = await showDialog({
            title: view.wording(message, scope), body: [el('label', {class: 'nf-dialog-field'}, type === 'date' ? hint : '', input), problem],
            opened: () => input.focus(),
            buttons: [{label: say('dialog.cancel'), value: null}, {label: say('dialog.ok'), primary: true, accept: () => {
                const text = input.value.trim();
                const parsed = text === '' ? null : parse(text);
                if (text === '' || parsed !== null) return {value: parsed};
                problem.textContent = type === 'date' ? say('problem.date', {pattern: hint}) : say('problem.number');
                input.setAttribute('aria-invalid', 'true');
                input.focus();
                return false;
            }}]
        });
        if (!result) return false;
        scope.variables[as] = result.value;
        return true;
    }

    // ---- chart information and other windows

    /** Values that the operation takes from the form, and those of the step. */
    inputOf(operation, input, scope) {
        const given = {...this.operations[operation]?.input, ...input};
        return Object.fromEntries(Object.entries(given).map(([name, value]) => [name, wire(this.model.value(value, scope))]));
    }

    /** @param rest what follows: an entry whose answer comes later, after another attempt, still needs it */
    async invoke({operation, input, as}, scope, rest) {
        const {session} = this;
        const values = this.inputOf(operation, input, scope);
        const take = ({rows}) => {
            if (as) scope.variables[as] = asVariable(rows);
        };
        if (!this.operations[operation]?.writes) {
            const result = await session.read(operation, values, {isAfterEntry: scope.hasEntered});
            if (result) take(result);
            return result !== null;
        }
        const {isDone, result} = await session.carryOut(operation, values, {later: later => {
            scope.hasEntered = true;
            take(later);
            return rest();
        }});
        if (isDone) {
            scope.hasEntered = true;
            take(result);
        }
        return isDone;
    }

    /** Whether a window with entries that are not in the chart is open. */
    get hasEntries() { return this.#entries?.isChanged === true; }

    async enter(step, scope, rest) {
        const {operation, as} = step;
        const keep = values => {
            scope.variables[as] = values;
            scope.hasEntered ||= operation !== undefined;
        };
        const entries = this.#entries = new EntryWindow(step, this, scope, ({input, scope: inside}) =>
            this.session.carryOut(operation, this.inputOf(operation, input, inside), {isInWindow: true, later: () => {
                keep(inside.variables[as]);
                return rest();
            }}));
        try {
            const values = await entries.open();
            if (values) keep(values);
            return values !== null;
        } finally {
            this.#entries = null;
        }
    }

    async open({link, saved, as}, scope) {
        const target = this.data.links?.[link];
        // Before the first save an address that names the record cannot be there.
        if (!this.session.record.id && saved) {
            await inform(say('open.needsSave'));
            return false;
        }
        if (!target?.url) {
            await inform(say('open.unavailable'));
            return false;
        }
        if (saved && this.model.isDirty && !await confirm(say('open.unsaved'))) return false;
        const popup = openWindow(target);
        if (!popup) {
            await inform(say('open.blocked'));
            return false;
        }
        if (!as) return true;
        const fields = await lookUp(popup);
        if (!fields) return false;
        scope.variables[as] = fields;
        return true;
    }

    // ---- pages and printing

    /** Goes to another page, after its checks and the save that the form asks for. Only the "next" button asks for what is needed to go on. */
    async openPage(id, isNext = false) {
        const {model, session, view} = this;
        const {pages} = view;
        if (id === undefined || id === null || pages.isAt(id)) return true;
        if (!pages.has(id)) {
            await inform(say('open.unavailable'));
            return false;
        }
        const {current} = pages;
        if (!model.readOnly) {
            const here = cell => view.pageOf(cell) === current;
            const isSaving = pages.saveOnLeave === 'always' && model.isDirty;
            const already = await session.examine(isNext ? ['leavePage', 'nextPage'] : ['leavePage'], {counts: here, title: say('problem.page'), isSaving});
            if (!already) return false;
            if (pages.saveOnLeave !== 'never' && model.isDirty) {
                const wanted = pages.saveOnLeave === 'always' ? 'save' : await showDialog({
                    title: say('page.leaveChanged'), buttons: [{label: say('dialog.cancel'), value: null}, {label: say('page.leave'), value: 'leave'},
                        {label: say('action.save'), value: 'save', primary: true}]});
                if (!wanted || wanted === 'save' && !await session.save('save', {isStep: true, already: isSaving ? already : undefined})) return false;
            }
        }
        pages.show(id, true);
        return true;
    }

    /** A saved page's print alias can name a page with its own report button, repeated above and below the answers.
     * Only use an unambiguous, unconditional print step. Never run other package commands on a GET. */
    printAddress(page) {
        const {record, layout} = this.data;
        if (record.id && page && page === record.page && page === this.view.pages.activePage) {
            const reports = new Set();
            const visit = items => {
                for (const node of items) {
                    if (node.when !== undefined || node.enabledWhen !== undefined) continue;
                    if (node.kind === 'element' && node.items) visit(node.items);
                    if (node.kind !== 'button' || typeof node.command !== 'string') continue;
                    const command = this.definitions[node.command];
                    if (!command?.readOnly || command.steps.length !== 1) continue;
                    const [step] = command.steps;
                    if (step.do === 'print' && step.report && step.selection && step.save === 'never' && step.when === undefined) {
                        reports.add(step);
                    }
                }
            };
            visit(layout.pages.find(candidate => candidate.id === page).items);
            if (reports.size === 1) return this.session.printReport([...reports][0]);
        }
        return this.printScreen();
    }

    /** The browser's own print of the pages. @param isAsked everything was checked, and the clinician knows which answers cannot be saved */
    async printScreen({pages = this.view.sheetOptions.print?.pages ?? 'all', save = 'never', isAsked = false} = {}) {
        const {model, session, view} = this;
        if (!model.readOnly && !isAsked) {
            const isDue = save === 'always' || save === 'changed' && model.isDirty;
            // CARLOS would refuse to save them, and the paper would wait for it in vain.
            const wrong = session.refusals(isDue);
            const isDeclared = !wrong.length && isDue;
            const wanted = isDeclared || wrong.length ? null : await session.askToSave(say('action.print'));
            if (wanted === undefined) return false;
            const isSaving = isDeclared || wanted === 'save';
            const already = await session.examine(['print'], {title: say('problem.print'), isSaving});
            if (!already || wrong.length && !await session.askToPrint(wrong, say('action.print'))) return false;
            if (isSaving && !await session.save('save', {isStep: true, isAsking: !isDeclared, already}) && !await session.askAfterRefusal(say('action.print'))) return false;
        }
        const wanted = pages !== 'ask' || view.layout.pages.length < 2 ? pages : await showDialog({
            title: say('print.pages'), buttons: [{label: say('dialog.cancel'), value: null}, {label: say('print.current'), value: 'current'},
                {label: say('print.all'), value: 'all', primary: true}]});
        if (!wanted) return false;
        view.print(wanted === 'ask' ? 'all' : wanted);
        return true;
    }

    async help(step, scope) {
        const {view} = this;
        const {title, items, asset, window: size} = step;
        const heading = view.wording(title, scope);
        const owner = new Owner();
        const body = view.render(items ?? [], {...scope, owner});
        if (asset) {
            const address = view.asset(asset);
            const isDocument = /\.pdf$/i.test(asset);
            const page = isDocument ? el('iframe', {class: 'nf-document', src: address, title: heading}) : el('img', {class: 'nf-help-image', src: address, alt: heading});
            if (!isDocument) view.needPicture(page, heading, owner);
            body.push(page);
        }
        const earlier = this.#beside.get(step);
        const isOpen = earlier !== undefined && !earlier.window.closed;
        const beside = isOpen ? earlier.window : size ? openEmptyWindow(size) : null;
        if (beside) {
            // The same button can stand in another row or follow another choice, so the content is always the one of now.
            if (isOpen) earlier.owner.end();
            this.#beside.set(step, {window: beside, owner});
            view.fillWindow(beside, heading, body);
            if (isOpen) beside.focus();
            else {
                beside.addEventListener('pagehide', () => this.#beside.get(step).owner.end());
                // It follows the answers of this window, so it does not outlive it.
                addEventListener('pagehide', () => beside.close(), {once: true});
            }
            return true;
        }
        await showDialog({title: heading, body, wide: true, buttons: [{label: say('dialog.close'), value: true, primary: true}]});
        owner.end();
        return true;
    }
}

/** The closed list of steps. */
const STEPS = {
    assign(step, scope) { return this.assign(step, scope); },
    clear({items}, scope) {
        return this.assign({assign: items.map(item => ({item, value: null}))}, scope);
    },
    async calculate({items}, scope) {
        const targets = items?.map(item => typeof item === 'string' ? item : scope.items[item.var].id);
        const {blocked, locked} = this.model.calculate(targets);
        blocked.forEach(cell => this.view.settled(cell));
        const told = [...locked.map(cell => say('problem.locked', {question: this.view.nameOf(cell)})),
            ...blocked.map(cell => this.view.nameOf(cell) + ': ' + staleText(this.model, cell).join('. '))];
        if (told.length) await inform(told);
    },
    confirm({message}, scope) { return confirm(this.view.wording(message, scope)); },
    async alert({message, stop}, scope) {
        await inform(this.view.wording(message, scope));
        return stop !== true;
    },
    choose(step, scope) { return this.choose(step, scope); },
    ask(step, scope) { return this.ask(step, scope); },
    invoke(step, scope, rest) { return this.invoke(step, scope, rest); },
    enter(step, scope, rest) { return this.enter(step, scope, rest); },
    open(step, scope) { return this.open(step, scope); },
    submit({submission}) { return this.session.save(submission); },
    exit() { return this.session.exit(); },
    async print({report, selection, pages, save}) {
        return report === undefined ? this.printScreen({pages, save}) : this.session.printReport({report, selection, pages, save});
    },
    page({page}, scope) { return this.openPage(this.model.value(page, scope)); },
    focus({item}, scope) {
        const cell = typeof item === 'string' ? this.model.cell(item, scope.row) : scope.items[item.var];
        if (cell) this.view.focus(cell);
    },
    toggle({regions, show: isShown}) { this.view.toggleRegions(regions, isShown); },
    rows(step, scope) { return this.rows(step, scope); },
    refresh() { return this.session.refreshChart(); },
    stop() { return false; },
    help(step, scope) { return this.help(step, scope); }
};
