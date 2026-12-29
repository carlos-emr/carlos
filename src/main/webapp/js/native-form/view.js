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
import {className, dress, dressControl, packageStyles, paperStyles, paperWidth, scopedSelector, TAGS} from './appearance.js';
import {answerText, calendarButton, Control, staleText, Suggestions} from './controls.js';
import {el, freeId, icon, listOf} from './dom.js';
import {isAnswer} from './expression.js';
import {fill, say, show, wording} from './messages.js';
import {expression, isAnswered, isRecorded, lengthOf} from './model.js';
import {Pages} from './pages.js';
import {drawPlot} from './plot.js';

/** Closed vocabulary of the page tree. A name outside it stops the form instead of being left out silently. */
const DRESS = ['attributes', 'style', 'classes', 'when'];
const NODES = {
    element: ['tag', 'region', 'collapsed', 'alignRow', 'for', 'command', 'items', 'styleWhen', ...DRESS],
    text: ['text', 'when'],
    field: ['item', 'option', 'label', 'editable', 'commands', 'styleWhen', ...DRESS],
    mirror: ['item', 'option', 'label', 'editable', 'commands', 'styleWhen', ...DRESS],
    value: ['value', 'empty', 'lines', ...DRESS],
    button: ['command', 'label', 'items', 'icon', 'appearance', 'key', 'enabledWhen', ...DRESS],
    icon: ['icon', 'calendar', 'label', ...DRESS],
    image: ['asset', 'alt', 'command', ...DRESS],
    repeat: ['group', 'items', 'empty'],
    each: ['from', 'as', 'items', 'empty'],
    plot: ['plot', ...DRESS]
};
const LAYOUT = ['sheet', 'patientLine', 'styles', 'navigation', 'actions', 'controls', 'pages'];
const ACTIONS = ['save', 'saveExit', 'print', 'exit'].map(command => ({kind: 'button', command}));

export function known(value, names, what) {
    for (const name of Object.keys(value ?? {})) if (!names.includes(name)) throw new Error('Unknown ' + what + ' ' + name);
    return value ?? {};
}

/** Words of the engine, normally "Not available", in an element that may stand where the given one would. */
function lackWords(tag = 'span', text = say('value.unavailable')) {
    const words = name => el(name, {class: 'nf-own nf-lack', text});
    if (/^t(head|body|foot)$/.test(tag)) return el(tag, {}, lackWords('tr', text));
    if (tag === 'tr') return el('tr', {}, el('td', {colspan: 100}, words('span')));
    return ['td', 'th', 'li', 'dt', 'dd'].includes(tag) ? el(tag === 'th' ? 'td' : tag, {}, words('span')) : words('span');
}

/** Whether there is a question in a node. */
const hasField = ({kind, items}) => kind === 'field' || kind === 'mirror' || (items ?? []).some(hasField);

/** Things that end when a part of the page is taken away. */
export class Owner {
    #ends = [];

    add(end) { this.#ends.push(end); }

    end() {
        this.#ends.forEach(end => end());
        this.#ends = [];
    }
}

/** Nodes of one entry of a list, between two comments. A table row cannot have a wrapper around it. */
class Block {
    constructor() {
        this.owner = new Owner();
        this.first = document.createComment('');
        this.last = document.createComment('');
        this.fragment = document.createDocumentFragment();
        this.fragment.append(this.first, this.last);
    }

    get nodes() {
        const nodes = [this.first];
        while (nodes.at(-1) !== this.last) nodes.push(nodes.at(-1).nextSibling);
        return nodes;
    }

    remove() {
        this.owner.end();
        this.nodes.forEach(node => node.remove());
    }
}

/**
 * Draws the layout and keeps it in step with the model. A place is where an expression or a command is evaluated:
 * {row, variables, items, owner}.
 */
export class FormView {
    #watchers = new Map();
    /** For each button of a command, whether this user can use it now. */
    #offers = new Set();
    #controls = new Map();
    /** For each question the values of the package that are made of its answer. */
    #values = new Map();
    #controlOf = new WeakMap();
    #labels = new Map();
    #reasons = new WeakMap();
    #regions = new Map();
    #rowNumbers = new WeakMap();
    /** Radio buttons of mirrors that are on the page. */
    #mirrored = new Set();
    #issues = new Map();
    #errors = new Map();
    #counters = new Map();
    /** Pictures that the form needs and that could not be loaded. */
    #missing = new Map();
    #growing = new Set();
    #toGrow = new Set();
    #aligned = new Map();
    #fresh = [];
    #depth = 0;
    #rowCount = 0;
    #isMoved = true;
    #isResized = true;
    #isPlanned = false;
    #hiddenAtOpening = new Set();
    #hiddenNow = new Set();
    /** The browser makes a print of this page at the moment. */
    isPrinting = false;
    #usualPrint = null;
    #isPressing = false;
    #waiting = new Set();
    #afterPress = new Set();

    /** Whether a pointer button is currently held down, so layout-shifting notices should wait for release. */
    get isPressing() { return this.#isPressing; }

    /** Runs {@code work} once the current pointer press ends, avoiding button shift between pointerdown and click. */
    afterPress(work) { this.#afterPress.add(work); }
    #placedRemarks = new WeakSet();
    /** Selectors of what the package leaves out on paper. */
    #paperless = [];
    /** Selectors of the print styles that show something on paper. */
    #forPaper = [];
    #stale = new Set();
    #replaced = new Map();
    /** Calendar buttons of each question. */
    #calendars = new Map();
    /** Questions whose calendar button the package places itself. */
    #placed = new Set();

    constructor(data, model, main) {
        this.data = data;
        this.model = model;
        this.main = main;
        this.layout = known(data.layout, LAYOUT, 'layout');
        this.sheetOptions = known(this.layout.sheet, ['style', 'print', 'look'], 'sheet');
        this.look = this.sheetOptions.look ?? 'carlos';
        if (!['carlos', 'plain'].includes(this.look)) throw new Error('Unknown look');
        const find = node => {
            if (!node || typeof node !== 'object') return;
            if (node.kind === 'icon' && node.calendar && node.when === undefined) this.#placed.add(node.calendar);
            Object.values(node).forEach(find);
        };
        find(this.layout.pages);
    }

    // ---- page

    /** Draws everything. {@code commands} runs what the clinician presses. */
    open(commands) {
        this.commands = commands;
        const {layout, main, sheetOptions} = this;
        const owner = new Owner();
        this.live = el('div', {class: 'visually-hidden nf-live', 'aria-live': 'polite'});
        this.state = el('span', {class: 'nf-state', role: 'status'});
        this.notices = el('div', {class: 'nf-notices'});
        this.problems = el('div', {class: 'nf-problems', role: 'alert', tabindex: '-1', hidden: true});
        this.sheet = dress(el('div', {class: 'nf-sheet nf-' + this.look}), {style: sheetOptions.style});
        this.pages = new Pages(this, layout, owner);
        const {placement = 'bottom', align = 'left', classes, style, items} =
            known(layout.actions, ['placement', 'align', 'classes', 'style', 'items'], 'actions property') && (layout.actions ?? {items: ACTIONS});
        if (!['top', 'bottom', 'both', 'none'].includes(placement) || !['left', 'center', 'right', 'justify'].includes(align)) throw new Error('Unknown placement');
        const bar = where => {
            if (placement !== where && placement !== 'both') return [];
            const actions = dress(el('div', {class: 'nf-actions nf-align-' + align, role: 'group'}), {classes, style});
            actions.append(...this.render(items, {owner}));
            return [actions];
        };
        this.#depth++;
        const top = [...this.pages.navigation('top'), ...bar('top')];
        const pages = this.pages.draw();
        this.sheet.append(...top, ...pages, ...bar('bottom'), ...this.pages.navigation('bottom'));
        this.#depth--;
        this.#complete();
        this.header = el('div', {class: 'nf-header'}, el('h1', {class: 'nf-title', text: this.data.form.title}), this.state);
        const styles = [paperStyles(sheetOptions.print), packageStyles(layout.styles)];
        this.#paperless = (layout.styles ?? []).filter(({media, set}) => media === 'print' && (/^\s*none/i.test(set.display ?? '') || /^\s*(hidden|collapse)/i.test(set.visibility ?? '')))
            .map(({select}) => scopedSelector(select));
        this.#forPaper = (layout.styles ?? []).filter(({media, set}) => media === 'print' && set.display !== undefined && !/^\s*none/i.test(set.display)).map(({select}) => scopedSelector(select));
        document.adoptedStyleSheets = [...document.adoptedStyleSheets, ...styles];
        this.sheet.classList.add('nf-print-' + (sheetOptions.print?.pages ?? 'all'));
        main.replaceChildren(this.header, this.notices, this.problems,
            this.paperNote = el('p', {class: 'nf-print-note'}), this.sheet, this.live);
        new ResizeObserver(() => this.#keepBelowHeader()).observe(this.header);
        for (const cell of this.model.everyCell()) if (!this.model.gate(cell).shown) this.#hiddenAtOpening.add(cell);
        this.model.subscribe(turn => this.#follow(turn));
        this.pages.start();
        this.#afterwards();
        this.#listen();
    }

    /** Runs the update now and after each change of one of the keys. */
    watch(keys, update, owner) {
        update();
        for (const key of keys) {
            let updates = this.#watchers.get(key);
            if (!updates) this.#watchers.set(key, updates = new Set());
            updates.add(update);
            owner.add(() => updates.delete(update));
        }
    }

    /** After an error the model tells nobody of a change any more. */
    updateOffers() { for (const update of this.#offers) update(); }

    #watchExpressions(sources, update, owner) {
        this.watch(new Set(sources.filter(source => source !== undefined).flatMap(source => [...expression(source).keys])), update, owner);
    }

    wording(message, place) { return wording(message, json => this.textAt(json, place)); }

    /** A value of the package as people read it. What cannot be read, in the chart or in the record, is said, never left empty or zero. */
    textAt(json, place) {
        const lack = this.model.lackOfResult(json, place);
        if (lack === 'unavailable' || lack === 'unreadable') return say('value.unavailable');
        const text = show(this.model.value(json, place));
        return lack === null ? text : text ? say('value.stale', {value: text}) : say('answer.notCalculated');
    }

    #watchWording(message, place, update) {
        const sources = typeof message !== 'object' || message === null ? [] : Object.hasOwn(message, 'value') ? [message.value] : Object.values(message.with ?? {});
        this.#watchExpressions(sources, () => update(this.wording(message, place)), place.owner);
    }

    #follow({keys, cells, gates}) {
        const updates = new Set();
        for (const key of keys) for (const update of this.#watchers.get(key) ?? []) updates.add(update);
        for (const update of updates) update();
        const changed = new Set(cells);
        for (const item of gates) this.model.cells(item).forEach(cell => changed.add(cell));
        for (const cell of changed) {
            this.#refresh(cell);
            if (this.#growing.size) for (const {main} of this.controlsOf(cell)) this.#toGrow.add(main);
        }
        this.#tellStale(cells);
        this.#tellReplaced(cells);
        // A save makes recorded answers of the others.
        this.#isMoved ||= keys.has('stored') || [...cells].some(cell => this.#hiddenNow.has(cell));
        this.#plan();
        this.onChange?.();
    }

    /** A result that has just become an old one is not at the place of the edit, so it is said as well as shown. */
    #tellStale(cells) {
        const fresh = [];
        for (const cell of cells) {
            const isStale = this.model.resultState(cell) === 'stale';
            if (isStale && !this.#stale.has(cell) && this.controlsOf(cell).length) fresh.push(cell);
            if (isStale) this.#stale.add(cell);
            else this.#stale.delete(cell);
        }
        if (fresh.length) this.announce(fresh.map(cell => this.nameOf(cell) + ': ' + staleText(this.model, cell).join('. ')).join(' '));
    }

    replacedText({replaced}) { return say('answer.replaced', {value: replaced}); }

    /** The same for a typed value that a result has replaced. When its place is not on the screen, a notice says it. */
    #tellReplaced(cells) {
        const fresh = [];
        for (const cell of cells) {
            if (cell.replaced !== null && this.#replaced.get(cell) !== cell.replaced) fresh.push(cell);
            if (cell.replaced === null) this.#replaced.delete(cell);
            else this.#replaced.set(cell, cell.replaced);
        }
        const text = cell => this.nameOf(cell) + ': ' + (this.wordsOf(cell) || say('answer.none')) + ' (' + this.replacedText(cell) + ')';
        if (fresh.length) this.announce(fresh.map(text).join(' '));
        const isAway = cell => !this.controlsOf(cell).some(({root}) => root.getClientRects().length > 0);
        if (fresh.some(isAway)) this.notice('replaced', {severity: 'warning', text: [...this.#replaced.keys()].filter(isAway).map(text).join(' ')});
        else if (!this.#replaced.size) this.notice('replaced');
    }

    /** Work that measures the page is done once, after everything that belongs to one edit. */
    #plan() {
        if (this.#isPlanned) return;
        this.#isPlanned = true;
        requestAnimationFrame(() => {
            this.#isPlanned = false;
            this.#afterwards();
        });
    }

    #afterwards() {
        // Measuring all growing fields after each key press would make a large page slow.
        this.#placeRemarks();
        this.#grow([...this.#growing].filter(area => this.#isMoved || this.#isResized || this.#toGrow.has(area)));
        this.#toGrow.clear();
        this.#isResized = false;
        this.#align();
        this.#placeErrors();
        if (this.#isMoved) this.#listHidden();
    }

    /**
     * The words about an answer stand below its line, where they take no width from a field: neither between a number and its unit, nor
     * in a container that shares its width among its boxes.
     */
    #placeRemarks() {
        const fresh = [...this.sheet.querySelectorAll('.nf-remark')].filter(remark => !this.#placedRemarks.has(remark));
        const displayOf = element => getComputedStyle(element).display;
        // What is not shown, or lies elsewhere, does not end the line.
        const isOnLine = node => node.nodeType !== Node.ELEMENT_NODE || node.classList.contains('nf-remark') || /^inline|^contents|^none/.test(displayOf(node))
            || /absolute|fixed/.test(getComputedStyle(node).position);
        const ends = fresh.map(remark => {
            let end = remark.previousSibling;
            for (let around = remark.parentElement; around && around !== this.sheet && /^inline|^contents|flex|grid/.test(displayOf(around)); around = around.parentElement) end = around;
            if (!end) return null;
            for (let next = end.nextSibling; next; next = next.nextSibling) {
                if (next.nodeType === Node.COMMENT_NODE) break;
                const isLast = next.localName === 'br';
                if (!isLast && !isOnLine(next)) break;
                if (!fresh.includes(next)) end = next;
                if (isLast) break;
            }
            return end;
        });
        // The last one first, so that they stand in the order of their questions.
        for (const [index, remark] of [...fresh.entries()].reverse()) {
            this.#placedRemarks.add(remark);
            if (ends[index] && ends[index].nextSibling !== remark) ends[index].after(remark);
        }
    }

    /** On a designed page a message lies on top of the page, at its question, whatever the package does with positions. */
    #placeErrors() {
        if (this.look !== 'plain') return;
        const shown = [...this.#controls.values()].flat().filter(({error, main}) => error && main.offsetParent);
        shown.forEach(({error}) => { error.style.setProperty('left', '0px'); error.style.setProperty('top', '0px'); });
        const places = shown.map(({error, main}) => {
            const [from, to] = [error.getBoundingClientRect(), main.getBoundingClientRect()];
            return [to.left - from.left, to.bottom - from.top];
        });
        shown.forEach(({error}, index) => {
            error.style.setProperty('left', places[index][0] + 'px');
            error.style.setProperty('top', places[index][1] + 'px');
        });
    }

    // ---- nodes

    /** Draws nodes of the page tree at a place. */
    render(nodes, place) {
        this.#depth++;
        const drawn = (nodes ?? []).flatMap(node => {
            if (typeof node === 'string') return document.createTextNode(node);
            const names = Object.hasOwn(NODES, node.kind) ? NODES[node.kind] : null;
            if (!names) throw new Error('Unknown node ' + node.kind);
            for (const name in node) if (name !== 'kind' && !names.includes(name)) throw new Error('Unknown property ' + name + ' of ' + node.kind);
            const parts = this['draw' + node.kind[0].toUpperCase() + node.kind.slice(1)](node, place);
            return [parts, this.#lackMark(node, place)].flat().filter(part => part !== null);
        });
        if (--this.#depth === 0) this.#complete();
        return drawn;
    }

    drawElement(node, place) {
        if (!TAGS.has(node.tag)) throw new Error('Unknown element ' + node.tag);
        const element = dress(document.createElement(node.tag), node);
        this.#shape(element, node, place);
        element.append(...this.render(node.items, place));
        this.#styleMark(element, node, place);
        if (node.command) this.#makeButton(element, node.command, place);
        if (node.for) this.#remember(this.#labels, this.#cell(node.for, place), element, place.owner);
        if (node.alignRow) this.#remember(this.#aligned, node.alignRow, element, place.owner);
        if (node.region) {
            this.#remember(this.#regions, node.region, element, place.owner);
            if (node.collapsed) this.hide(element, 'region', true);
        }
        return element;
    }

    drawText({text, when}, place) {
        const target = document.createTextNode('');
        const sources = when === undefined ? [] : [when];
        let words = '';
        const update = () => { target.textContent = this.model.holds(when, place) ? words : ''; };
        this.#watchWording(text, place, value => { words = value; update(); });
        if (sources.length) this.#watchExpressions(sources, update, place.owner);
        return target;
    }

    drawValue(node, place) {
        const {value, empty, lines, style, classes, when, attributes} = node;
        const isPlain = !lines && !style && !classes && !attributes;
        const target = isPlain ? document.createTextNode('') : dress(el('span', {class: lines ? 'nf-lines' : ''}), node);
        const sources = [value, when, ...typeof empty === 'object' ? Object.values(empty.with ?? {value: empty.value}) : []];
        for (const key of expression(value).keys) {
            const cell = key.startsWith('item:') ? this.model.cell(key.slice(5), place.row) : null;
            if (cell) this.#remember(this.#values, cell, target, place.owner);
        }
        this.#watchExpressions(sources, () => {
            const isShown = this.model.holds(when, place);
            target.textContent = isShown ? this.textAt(value, place) || this.wording(empty, place) : '';
            if (!isPlain) this.hide(target, 'when', !isShown);
        }, place.owner);
        return target;
    }

    /** A field has an owner of its own, so that it can be drawn again without the rest. */
    drawField(node, {owner: outer, ...rest}) {
        const place = {...rest, owner: new Owner()};
        outer.add(() => place.owner.end());
        return this.#drawControl(node, place);
    }

    #drawControl(node, place) {
        const cell = this.#cell(node.item, place);
        const control = new Control(this, cell, node, place.owner);
        const {date, counter, suggestions, autoGrow} = cell.question.control;
        this.#remember(this.#controls, cell, control, place.owner);
        for (const input of control.inputs.length ? control.inputs : [control.root]) this.#controlOf.set(input, control);
        control.place = place;
        control.parts = [control.root];
        const {main} = control;
        if (this.look === 'carlos') main.classList.add(...{select: ['form-select', 'form-select-sm'], checkbox: ['form-check-input'], radio: [], yesno: [], readout: [],
            hidden: []}[control.kind] ?? ['form-control', 'form-control-sm']);
        dressControl(control.root, {classes: node.classes, attributes: node.attributes, style: node.style});
        main.dataset.kind = control.kind;
        // Two buttons for the same calendar would look like two different things.
        if (control.kind === 'date' && control.editable && (date?.picker ?? (!this.#placed.has(cell.id) && (this.look === 'carlos' || date?.typed === false))))
            control.parts.push(this.#calendar(cell, calendarButton(() => control, this.nameOf(cell)), place));
        if (counter && control.isEntry) control.parts.push(this.#counter(control, counter));
        if (suggestions && control.isEntry && control.editable) {
            const list = new Suggestions(control, suggestions);
            place.owner.add(() => list.remove());
        }
        if (autoGrow && main.localName === 'textarea') {
            this.#growing.add(main);
            place.owner.add(() => this.#growing.delete(main));
        }
        this.#shape(control.root, node, place, control.parts);
        this.#fresh.push(control);
        return control.parts;
    }

    drawMirror(node, place) { return this.drawField(node, place); }

    drawButton(node, place) {
        const {command, label, items, key, enabledWhen, appearance = 'button'} = node;
        if (!['button', 'link', 'plain'].includes(appearance)) throw new Error('Unknown appearance ' + appearance);
        const isText = this.commands.leadsNowhere(command);
        const button = isText ? el('span') : el('button', {type: 'button', accesskey: key});
        const name = typeof command === 'string' ? command : command.name;
        if (isText) button.classList.add('nf-no-link');
        // What looks like the other words of the page stays on paper with them. Nobody can press a button there.
        else button.classList.add(appearance === 'button' ? 'nf-command' : 'nf-as-' + appearance);
        if (!isText && appearance === 'button' && this.look === 'carlos') button.classList.add('btn', 'btn-sm', name === 'save' || name === 'saveExit' ? 'btn-primary' : /^row[A-Z]/.test(name) ? 'btn-outline-secondary' : 'btn-secondary');
        dress(button, node);
        const words = document.createTextNode('');
        const picture = node.icon ? icon(node.icon) : null;
        const standard = this.commands.wordingOf(name);
        if (picture) button.append(picture, ...label !== undefined || !items && standard ? [' '] : []);
        if (items) button.append(...this.render(items, place));
        if (label !== undefined) this.#watchWording(label, place, text => { words.textContent = text; });
        else if (!items && standard) words.textContent = standard;
        else if (standard && !button.textContent.trim()) button.setAttribute('aria-label', standard);
        if (words.data || label !== undefined) button.append(words);
        this.#shape(button, node, place);
        if (isText) return button;
        const offer = this.commands.offer(command, place);
        // A save can leave a record that is only read, and it gives other addresses.
        const show = () => this.hide(button, 'offer', !this.commands.isUsable(command) || this.commands.endsNowhere(command));
        this.#offers.add(show);
        place.owner.add(() => this.#offers.delete(show));
        this.watch(new Set(['record', ...offer.keys, ...enabledWhen === undefined ? [] : expression(enabledWhen).keys]), () => {
            show();
            button.disabled = !offer.isEnabled() || !this.model.holds(enabledWhen, place);
        }, place.owner);
        this.#expander(button, command);
        button.addEventListener('click', () => this.commands.press(command, place, button));
        return button;
    }

    drawIcon(node, place) {
        const picture = icon(node.icon);
        const name = node.label === undefined ? null : this.wording(node.label, place);
        let target = dress(picture, {classes: node.classes, attributes: node.attributes, style: node.style});
        if (node.calendar) {
            const cell = this.#cell(node.calendar, place);
            target = this.#calendar(cell, calendarButton(() => this.controlsOf(cell).find(control => control.isEntry && control.editable), this.nameOf(cell), name, node.icon), place);
            target.replaceChildren(picture);
        } else if (name) {
            picture.removeAttribute('aria-hidden');
            picture.setAttribute('role', 'img');
            picture.setAttribute('aria-label', name);
        }
        this.#shape(target, {when: node.when}, place);
        return target;
    }

    #calendar(cell, button, place) {
        this.#remember(this.#calendars, cell, button, place.owner);
        this.#allow(cell, button);
        return button;
    }

    /** Where the answer cannot be changed, a calendar has nothing to offer. */
    #allow(cell, button) {
        const {locked, enabled} = this.model.gate(cell);
        this.hide(button, 'locked', locked);
        button.disabled = !enabled;
    }

    drawImage(node, place) {
        const image = dress(el('img', {src: this.asset(node.asset), alt: this.wording(node.alt, place)}), node);
        // An image without words is a decoration, and nobody misses it.
        const words = image.alt ? [this.needPicture(image, image.alt, place.owner)] : [];
        this.#shape(image, {when: node.when}, place, [image, ...words]);
        if (node.command) this.#makeButton(image, node.command, place);
        return image;
    }

    /**
     * Watches over a picture that belongs to the content of the form, because a page without its scale or its curves can look
     * complete. While it cannot be loaded, words stand in its place, on the screen and on paper, and a notice names it. Both have
     * a button that asks for it again. The answers have nothing to do with it and can be saved.
     *
     * @param owner of what the picture is a part of
     * @param area what cannot be used without the picture
     * @param tell receives at each change whether the picture is missing
     * @return the words, which stand after the area when they are needed
     */
    needPicture(image, name, owner, {area = image, tell = () => {}} = {}) {
        const address = image.src;
        let attempt = null;
        let isOver = false;
        const load = () => {
            if (!attempt) {
                attempt = {};
                attempt.promise = new Promise(resolve => { attempt.resolve = resolve; });
            }
            image.src = address;
            return attempt.promise;
        };
        const words = el('span', {class: 'nf-own nf-lack nf-no-picture'}, el('span', {text: say('picture.missing')}), ' ', el('button', {
            type: 'button', class: 'nf-link', text: say('picture.again'), 'aria-label': say('answer.option', {question: name, option: say('picture.again')}), on: {click: load}
        }));
        const settle = isMissing => {
            attempt?.resolve();
            attempt = null;
            if (isOver || !isMissing && !this.#missing.has(image)) return;
            if (isMissing && this.#missing.has(image)) return this.announce(say('picture.missing'));
            if (isMissing) this.#missing.set(image, {name, load});
            else this.#missing.delete(image);
            if (!words.parentNode) area.after(words);
            this.hide(area, 'picture', isMissing);
            this.hide(words, 'picture', !isMissing);
            tell(isMissing);
            this.#tellPictures();
        };
        image.addEventListener('error', () => settle(true));
        image.addEventListener('load', () => settle(false));
        owner.add(() => {
            isOver = true;
            attempt?.resolve();
            if (this.#missing.delete(image)) this.#tellPictures();
        });
        return words;
    }

    #tellPictures() {
        const missing = [...this.#missing.values()];
        this.notice('pictures', missing.length ? {severity: 'warning', canClose: false, text: say('picture.missing'), more: [listOf([...new Set(missing.map(({name}) => name))])],
            actions: [{label: say('picture.again'), run: async () => {
                await Promise.all(missing.map(({load}) => load()));
                return false;
            }}]} : undefined);
    }

    drawRepeat({group, items, empty}, place) {
        const fragment = document.createDocumentFragment();
        const end = document.createComment('');
        fragment.append(end);
        const blocks = new Map();
        let vacant = null;
        this.watch(['group:' + this.model.group(group).id], () => {
            const rows = this.model.rows(group);
            for (const [row, block] of blocks) if (!rows.includes(row)) {
                block.remove();
                blocks.delete(row);
            }
            let next = end;
            for (const row of [...rows].reverse()) {
                let block = blocks.get(row);
                if (!block) {
                    blocks.set(row, block = new Block());
                    block.last.before(...this.render(items, {...place, row, owner: block.owner}));
                }
                // Only what stands elsewhere is moved, because moving takes the focus away.
                if (block.last.nextSibling !== next) next.before(...block.nodes);
                next = block.first;
            }
            // A list that nobody can read is not an empty one.
            const isKnown = this.model.isGroupAvailable(group);
            if ((empty || !isKnown) && !rows.length && !vacant) {
                vacant = new Block();
                vacant.last.before(...isKnown ? this.render(empty, {...place, owner: vacant.owner}) : [lackWords((items ?? []).concat(empty ?? []).find(node => node.tag)?.tag)]);
                end.before(...vacant.nodes);
            } else if (rows.length && vacant) {
                vacant.remove();
                vacant = null;
            }
            this.#isMoved = true;
        }, place.owner);
        place.owner.add(() => [...blocks.values(), vacant].forEach(block => block?.owner.end()));
        return fragment;
    }

    drawEach({from, as = 'row', items, empty}, place) {
        const fragment = document.createDocumentFragment();
        const block = new Block();
        fragment.append(block.fragment);
        this.watch(this.model.keysOf([from], {includeGroupCells: true}), () => {
            const rows = this.model.value(from, place) ?? [];
            if (!Array.isArray(rows)) throw new Error('Rows are expected');
            block.owner.end();
            block.nodes.slice(1, -1).forEach(node => node.remove());
            const inside = {...place, owner: block.owner};
            const tag = (items ?? []).concat(empty ?? []).find(node => node.tag)?.tag;
            if (this.model.lack(from, place)) block.last.before(lackWords(tag));
            else block.last.before(...rows.length ? rows.flatMap(row => this.render(items, {...inside, variables: {...place.variables, [as]: row}}))
                : this.render(empty, inside), ...this.model.remarksOf(from).map(remark => lackWords(tag, remark)));
            this.#isMoved = true;
        }, place.owner);
        place.owner.add(() => block.owner.end());
        return fragment;
    }

    drawPlot(node, place) {
        if (!Object.hasOwn(this.data.plots ?? {}, node.plot)) throw new Error('Unknown plot ' + node.plot);
        const figure = dress(drawPlot(this, this.data.plots[node.plot], place), node);
        this.#shape(figure, {when: node.when}, place);
        return figure;
    }

    // ---- parts of nodes

    #cell(item, place) {
        const cell = this.model.cell(item, place.row);
        if (!cell) throw new Error('Question ' + item + ' outside its repeating group');
        return cell;
    }

    #remember(map, key, value, owner) {
        const values = map.get(key);
        if (values) values.push(value);
        else map.set(key, [value]);
        owner.add(() => {
            const rest = map.get(key)?.filter(other => other !== value) ?? [];
            if (rest.length) map.set(key, rest);
            else map.delete(key);
        });
    }

    /**
     * Whether a node is there. Around a question it has to be there as long as the question is, so also where a stored answer
     * that nobody can read decides about it.
     */
    #isThere(node, place) { return this.model.holds(node.when, place) || hasField(node) && this.model.doubtOf(node.when, place) === 'unreadable'; }

    /** What a node does while its conditions hold: being there, and having other classes. */
    #shape(element, node, place, parts = [element]) {
        const {when, styleWhen} = node;
        if (when !== undefined) this.#watchExpressions([when], () => {
            const isHidden = !this.#isThere(node, place);
            parts.forEach(part => this.hide(part, 'when', isHidden));
        }, place.owner);
        if (!styleWhen) return;
        // Two conditions can name the same class: it stays while one of them holds.
        this.#watchExpressions(styleWhen.map(rule => rule.when), () => {
            const now = new Set(styleWhen.filter(rule => this.model.holds(rule.when, place)).flatMap(rule => rule.classes));
            for (const name of new Set(styleWhen.flatMap(rule => rule.classes))) element.classList.toggle(className(name), now.has(name));
        }, place.owner);
    }

    /** Words that appear while nobody knows whether one of the conditions is true, unless it makes no difference; null when they need nothing from the chart. */
    #lackWords(conditions, place, make, isSettled = () => false) {
        const known = conditions.filter(json => json !== undefined);
        // Most conditions only read answers.
        if (!known.some(json => [...expression(json).keys].some(key => /^(result|derived):/.test(key) || this.model.calculations.has(key.slice(key.indexOf(':') + 1))))) return null;
        const mark = make();
        this.#watchExpressions(known, () => { mark.hidden = isSettled() || !known.some(json => this.model.lack(json, place)); }, place.owner);
        return mark;
    }

    /** What stands at the place of a node whose condition cannot be known. */
    #lackMark(node, place) {
        const {kind, tag, when, styleWhen} = node;
        const mark = this.#lackWords([when], place, () => lackWords(tag), () => this.#isThere(node, place));
        // An element has these words inside, where they do not disturb a table.
        const style = kind === 'field' || kind === 'mirror' ? this.#lackWords((styleWhen ?? []).map(rule => rule.when), place, () => lackWords('span', say('value.unmarked'))) : null;
        return [style, mark];
    }

    #styleMark(element, {styleWhen}, place) {
        let inside = element;
        while (/^(table|thead|tbody|tfoot|tr|ul|ol|dl)$/.test(inside.localName) && inside.lastElementChild) inside = inside.lastElementChild;
        const mark = this.#lackWords((styleWhen ?? []).map(rule => rule.when), place, () => lackWords('span', say('value.unmarked')));
        if (mark) inside.append(' ', mark);
    }

    /** An element is hidden while there is any reason for it. */
    hide(element, reason, isHidden) {
        let reasons = this.#reasons.get(element);
        if (!reasons) {
            if (!isHidden) return;
            this.#reasons.set(element, reasons = new Set());
        }
        if (isHidden) reasons.add(reason);
        else reasons.delete(reason);
        if (element.hidden === reasons.size > 0) return;
        element.hidden = reasons.size > 0;
        this.#isMoved = true;
    }

    #makeButton(element, command, place) {
        const offer = this.commands.offer(command, place);
        if (!offer.isOffered) return;
        if (this.commands.endsNowhere(command)) {
            // The package can call the element a button itself, and dress it as a link.
            for (const name of ['role', 'tabindex']) element.removeAttribute(name);
            element.classList.add('nf-no-link');
            return;
        }
        element.setAttribute('role', 'button');
        element.tabIndex = 0;
        element.classList.add('nf-pressable');
        this.#expander(element, command);
        const press = event => {
            // A control inside keeps its own keys and clicks.
            if (event.target !== element && event.target.closest('input, select, textarea, button')) return;
            event.preventDefault();
            this.commands.press(command, place, element);
        };
        element.addEventListener('click', press);
        element.addEventListener('keydown', event => { if (event.key === 'Enter' || event.key === ' ') press(event); });
    }

    /** A button that opens a region tells assistive software whether it is open. */
    #expander(element, command) {
        const regions = this.commands.regionsOf(command);
        if (!regions.length) return;
        element.dataset.regions = regions.join(' ');
        this.#fresh.push({expander: element, regions});
    }

    #updateExpanders(elements) {
        for (const element of elements) {
            const targets = element.dataset.regions.split(' ').flatMap(name => this.#regions.get(name) ?? []);
            element.setAttribute('aria-expanded', String(targets.some(target => !this.#reasons.get(target)?.has('region'))));
        }
    }

    #counter(control, {characters, lines, message}) {
        const counter = el('span', {class: 'nf-counter', id: freeId('nf-counter')});
        const update = () => {
            const text = control.cell.answer.text ?? '';
            const width = control.cell.question.control.cols;
            const used = {characters: lengthOf(text), lines: text === '' ? 0 : text.split(/\r\n?|\n/)
                .reduce((sum, line) => sum + Math.max(1, width ? Math.ceil(lengthOf(line) / width) : 1), 0)};
            const parts = Object.entries({characters, lines}).filter(([, limit]) => limit);
            counter.textContent = parts.map(([name, limit]) => message ? fill(this.wording(message, control.place), {used: used[name], limit, left: limit - used[name]})
                : say('answer.counter', {used: used[name], limit})).join(' · ');
            counter.classList.toggle('nf-over', parts.some(([name, limit]) => used[name] > limit));
        };
        this.#remember(this.#counters, control.cell, update, control.place.owner);
        control.counter = counter;
        return counter;
    }

    /** Address of a file of the package. */
    asset(path) {
        if (!/^assets\/[A-Za-z0-9][A-Za-z0-9_.-]*(\/[A-Za-z0-9][A-Za-z0-9_.-]*){0,3}$/.test(path)) throw new Error('Unknown asset');
        return this.data.urls.asset + encodeURIComponent(path);
    }

    /**
     * Radio buttons of answers that exclude each other are one group for the keyboard. The browser keeps one button of a group
     * chosen, so every mirror has a group of its own. Its buttons can stand in several nodes: a group has each of them once.
     */
    radioName({cell, isMirror, owner}, value) {
        const {question} = cell;
        const isMember = question.type === 'boolean' && (question.control.control ?? 'yesno') === 'radio';
        const group = isMember ? this.model.choices.get(cell.id)?.find(choice => choice.relation !== 'mirror') : null;
        if (cell.row && !this.#rowNumbers.has(cell.row)) this.#rowNumbers.set(cell.row, ++this.#rowCount);
        const name = ['r', group ? group.members[0] + '-group' : cell.id, cell.row ? this.#rowNumbers.get(cell.row) : ''].join('-');
        if (!isMirror) return name;
        const place = number => [name, number, cell.id, value].join('|');
        let number = 1;
        while (this.#mirrored.has(place(number))) number++;
        const own = place(number);
        this.#mirrored.add(own);
        owner.add(() => this.#mirrored.delete(own));
        return name + '-m' + number;
    }

    // ---- controls

    controlsOf(cell) { return this.#controls.get(cell) ?? []; }

    /**
     * Name of a question in a message, the same that the server uses: its wording, or the label of its control when it has none.
     * A question that the form no longer has is called by its id.
     */
    nameOfItem(id, row = null) {
        const question = this.model.questions.get(id);
        const {label} = question?.control ?? {};
        return question?.text || (label === undefined ? id : this.wording(label, {row}));
    }

    /** That name with the number of the row. */
    nameOf(cell) { return this.#inRow(this.nameOfItem(cell.id, cell.row), cell.row); }

    #inRow(text, row) { return row ? say('answer.row', {question: text, row: this.model.rows(row.group).indexOf(row) + 1}) : text; }

    /** What to call questions: a group that is unavailable as a whole has one name. */
    namesOf(ids) {
        return [...new Set([...ids].map(id => {
            const {group} = this.model.question(id);
            return group && !this.model.isGroupAvailable(group) && this.model.group(group).text || this.nameOfItem(id);
        }))];
    }

    /**
     * An answer beside the name of its question. A box is ticked or not, as on the paper of a report: "Hips, 2 weeks: No" would be a
     * finding that nobody has recorded, and "Smoker: No: Yes" would say both. "Yes" and "No" belong to a question that offers these words.
     */
    wordsOf(cell, given = cell.answer) {
        const {type, control: {control = 'yesno'}} = cell.question;
        const isBox = type === 'boolean' && control !== 'yesno' && control !== 'readout';
        return given.state === 'VALUE' && isBox ? say(given.text === 'true' ? 'answer.ticked' : 'answer.unticked') : answerText(cell, given);
    }

    /** Whether nobody can see an answer there: a box without its tick. */
    isUnticked(cell) { return isUnticked(cell, this.controlsOf(cell)); }

    /** A question with its answer, for a list, and with what the clinician has to know about the answer. */
    sentenceOf(cell) {
        const state = this.model.resultState(cell) === 'stale' ? staleText(this.model, cell)[0] : this.model.isSuggested(cell) ? say('answer.suggested') : '';
        return this.nameOf(cell) + ': ' + (this.wordsOf(cell) || say('answer.none')) + (state && ' (' + state + ')');
    }

    /** The same for a list of what the record holds: where its answer is another one, both are said. */
    #sentenceBesideRecord(cell) {
        return this.sentenceOf(cell) + (cell.isInRecord || !isAnswered(cell.opened) ? '' : ' (' + say('hidden.recorded', {value: this.wordsOf(cell, cell.opened)}) + ')');
    }

    /** Whether there is a place for the answer that can be seen, if need be on another page or after a part of the page was unfolded. */
    canReach(cell) {
        return this.controlsOf(cell).some(({kind, root}) => {
            if (kind === 'hidden') return false;
            for (let part = root.closest('[hidden]'); part; part = part.parentElement?.closest('[hidden]')) {
                const reasons = this.#reasons.get(part);
                if (!reasons || reasons.size > 1 || !reasons.has('region')) return false;
            }
            return true;
        });
    }

    /** Names, first values and first states of new controls, when all their neighbours are drawn. */
    #complete() {
        const fresh = this.#fresh;
        this.#fresh = [];
        const cells = new Set();
        const expanders = [];
        for (const control of fresh) {
            if (control.expander) {
                expanders.push(control.expander);
                continue;
            }
            cells.add(control.cell);
            if (control.kind !== 'hidden') this.#name(control);
            const own = this.data.layout.controls?.[control.cell.id]?.label;
            if (control.cell.row) this.watch(['group:' + control.cell.row.group], () => this.#name(control), control.place.owner);
            else if (typeof own === 'object') this.#watchWording(own, control.place, () => this.#name(control));
        }
        for (const cell of cells) this.#refresh(cell);
        this.#updateExpanders(expanders);
        this.#isMoved = true;
        if (this.sheet?.isConnected) this.#plan();
    }

    /** The visible words are the name wherever a package has placed some, otherwise the wording of the question. */
    #name(control) {
        const {cell, node, main, inputs, option, kind} = control;
        const labels = this.#labels.get(cell) ?? [];
        const around = control.root.closest('label');
        const own = node.label ?? (option === undefined ? cell.question.control.label : undefined);
        for (const label of labels) {
            if (label.localName !== 'label') label.id ||= freeId('nf-label');
            else if (!label.contains(main) && inputs[0] && !control.isMirror) label.htmlFor ||= inputs[0].id;
        }
        const target = kind === 'yesno' && option === undefined || inputs.length > 1 ? control.root : main;
        const outside = labels.filter(label => !label.contains(main) && hasWords(label));
        target.removeAttribute('aria-label');
        target.removeAttribute('aria-labelledby');
        if (own !== undefined) target.setAttribute('aria-label', this.wording(own, control.place));
        else if (option !== undefined) {
            // The word beside a button is the answer. Without a frame around the buttons it does not tell the question.
            const words = around?.textContent.trim() || (cell.question.type === 'boolean' ? say('answer.' + option)
                : cell.question.options.find(({code}) => code === option).display);
            if (!around?.closest('fieldset')?.querySelector('legend')) target.setAttribute('aria-label', say('answer.option', {question: this.nameOf(cell), option: words}));
        } else if (outside.length && (target !== inputs[0] || control.isMirror || outside.some(label => label.localName !== 'label')))
            target.setAttribute('aria-labelledby', outside.map(label => label.id ||= freeId('nf-label')).join(' '));
        else if (cell.row || ![...labels, around].some(label => label && hasWords(label))) target.setAttribute('aria-label', this.nameOf(cell));
        control.labels = [...labels, around].filter(Boolean);
    }

    /** Draws a control again whose kind of box does not fit its answer any more. */
    #redraw({node, place, parts, root, main, remark, error}) {
        const hasFocus = document.activeElement === main;
        place.owner.end();
        this.#depth++;
        const drawn = this.#drawControl(node, place);
        // Labels name the control by its id, so the new one takes it over.
        [drawn[0].id, root.id] = [root.id, ''];
        root.before(...drawn);
        // The focus moves on before its old place is taken away.
        if (hasFocus) drawn[0].focus({preventScroll: true});
        for (const part of [...parts, remark, error]) part?.remove();
        if (--this.#depth === 0) this.#complete();
    }

    #refresh(cell) {
        for (const control of this.controlsOf(cell)) if (control.isOutgrown) this.#redraw(control);
        const controls = this.controlsOf(cell);
        for (const control of controls) {
            control.update();
            const question = control.root.closest('.nf-question');
            const around = control.root.closest('label');
            const isAlone = around && !around.querySelectorAll('input, select, textarea, output')[1];
            for (const part of question ? [question] : [...control.parts, ...isAlone ? [around] : [], ...control.labels ?? []]) this.hide(part, 'show', !control.gate.shown);
            for (const label of control.labels ?? []) if (this.look === 'carlos' && control.option === undefined) label.classList.toggle('nf-required', control.gate.required);
            question?.querySelector('legend')?.classList.toggle('nf-required', control.gate.required);
        }
        for (const button of this.#calendars.get(cell) ?? []) this.#allow(cell, button);
        for (const update of this.#counters.get(cell) ?? []) update();
        this.#showError(cell);
        if (this.model.gate(cell).shown) this.#hiddenAtOpening.delete(cell);
    }

    /** An edit of the clinician at one question. */
    edit(cell, answer) {
        this.#issues.delete(cell);
        this.model.type(cell, answer);
        if (!this.model.problem(cell)) this.#errors.delete(cell);
        this.#showError(cell);
    }

    /** The clinician has finished with a question for now: what is wrong with it is told. */
    settled(cell) {
        this.model.leave(cell);
        const problem = this.model.problem(cell);
        if (problem) {
            const text = this.textOf({...problem, cells: [cell]});
            // The focus is already elsewhere, so the message has to be said.
            if (this.#errors.get(cell) !== text) this.announce(this.nameOf(cell) + ': ' + text);
            this.#errors.set(cell, text);
        } else this.#errors.delete(cell);
        for (const control of this.controlsOf(cell)) control.update();
        this.#showError(cell);
    }

    /** Text of a finding of the model for people. */
    textOf({kind, message, text, params, row, cells, submission, moment, reason}) {
        if (kind === 'invalid') return text;
        if (message !== undefined) return this.wording(message, {row: row ?? cells[0]?.row, submission, moment});
        if (kind === 'stale') return say(isRecorded(cells[0].answer) ? 'problem.stale' : 'problem.uncalculated',
            {question: this.nameOf(cells[0]), value: this.wordsOf(cells[0])});
        if (kind === 'unknown' || kind === 'unchecked') {
            const names = [...new Set(cells.map(cell => this.nameOf(cell)))].join(', ');
            const why = reason === 'unreadable' ? 'Unreadable' : '';
            return names ? say('problem.' + kind + why, {question: names}) : say('problem.uncheckedForm' + why);
        }
        return say('problem.' + kind, params);
    }

    /**
     * A finding for a list, where its question is not beside it. Name and text are told apart only where the text does not name
     * the question itself. The sentence of a package stands as its author wrote it, with the number of its row, as in a refusal
     * of the server.
     */
    entryOf(finding) {
        const {kind, label, group, cells, message, row} = finding;
        const text = this.textOf(finding);
        if (kind !== 'invalid' && message !== undefined) return {cells, text: this.#inRow(text, kind === 'check' ? row : cells[0].row), beside: text};
        if (['stale', 'unknown', 'unchecked'].includes(kind)) return {cells, text};
        if (label !== undefined) {
            const own = this.wording(label, {row: cells[0].row});
            return {cells, name: this.#inRow(own, cells[0].row), text, beside: own + ': ' + text};
        }
        return {cells, name: group ? this.model.group(group).text : [...new Set(cells.map(cell => this.nameOf(cell)))].join(', '), text};
    }

    /** The same as one sentence. */
    sentenceOfFinding(finding) {
        const {name, text} = this.entryOf(finding);
        return name === undefined ? text : name + ': ' + text;
    }

    /** Marks one question with a message until it is edited; without a message the mark goes. A warning does not look like an error. */
    setIssue(cell, message, isWarning = false) {
        if (message === undefined) this.#issues.delete(cell);
        else this.#issues.set(cell, {text: message, isWarning});
        this.#showError(cell);
    }

    clearIssues() {
        const cells = [...this.#issues.keys()];
        this.#issues.clear();
        cells.forEach(cell => this.#showError(cell));
        this.problems.hidden = true;
        this.problems.replaceChildren();
    }

    #showError(cell) {
        // A condition can take away what was wrong, and give it back.
        const isWrong = this.#errors.has(cell) && this.model.problem(cell);
        const {text, isWarning} = isWrong ? {text: this.#errors.get(cell), isWarning: false} : this.#issues.get(cell) ?? {isWarning: false};
        const controls = this.controlsOf(cell);
        const first = controls.find(control => !control.isMirror) ?? controls[0];
        if (!first) return;
        if (text !== undefined && !first.error && this.#isPressing) {
            this.#waiting.add(cell);
            return;
        }
        if (text === undefined) {
            first.error?.remove();
            first.error = null;
        } else {
            first.error ??= el('span', {class: 'nf-own nf-error', id: freeId('nf-error')});
            if (first.error.textContent !== text || first.error.classList.contains('nf-caution') !== isWarning)
                first.error.replaceChildren(icon(isWarning ? 'triangle-exclamation' : 'circle-exclamation'), el('span', {class: 'nf-error-text', text}));
            first.error.classList.toggle('nf-caution', isWarning);
            if (!first.error.isConnected && first.root.parentNode) (first.root.closest('label') ?? first.parts.at(-1)).after(first.error);
            this.#plan();
        }
        for (const control of controls) for (const input of control.inputs) {
            input.classList.toggle('nf-doubtful', text !== undefined && isWarning);
            if (text === undefined || isWarning) input.removeAttribute('aria-invalid');
            else input.setAttribute('aria-invalid', 'true');
            const described = [first.error?.id, control.counter?.id, first.remark?.id].filter(Boolean).join(' ');
            if (described) input.setAttribute('aria-describedby', described);
            else input.removeAttribute('aria-describedby');
        }
    }

    // ---- finding questions

    #page(control) { return control.root.closest('.nf-page')?.dataset.page; }

    pageOf(cell) {
        const control = this.controlsOf(cell).find(other => !other.isMirror) ?? this.controlsOf(cell)[0];
        return control && this.#page(control);
    }

    /** Shows a question wherever it is, and gives it the focus. */
    focus(cell) {
        const controls = this.controlsOf(cell).filter(control => control.kind !== 'hidden');
        const isReachable = control => !control.root.closest('[hidden]');
        const control = controls.find(other => isReachable(other) && this.#page(other) === this.pages.current) ?? controls.find(isReachable) ?? controls[0];
        if (!control) return false;
        for (let element = control.root; element && element !== this.sheet; element = element.parentElement) this.hide(element, 'region', false);
        this.#updateExpanders(this.sheet.querySelectorAll('[data-regions]'));
        const page = this.#page(control);
        if (page) this.pages.show(page);
        const target = control.inputs.find(input => input.checked && !input.disabled) ?? control.inputs.find(input => !input.disabled);
        control.root.scrollIntoView({block: 'center'});
        if (target) target.focus({preventScroll: true});
        else {
            control.root.tabIndex = -1;
            control.root.focus({preventScroll: true});
        }
        return true;
    }

    toggleRegions(names, isShown) {
        const elements = names.flatMap(name => {
            const found = this.#regions.get(name);
            if (!found) throw new Error('Unknown region ' + name);
            return found;
        });
        for (const element of elements) this.hide(element, 'region', isShown === undefined ? !this.#reasons.get(element)?.has('region') : !isShown);
        this.#updateExpanders(this.sheet.querySelectorAll('[data-regions]'));
        this.#plan();
    }

    // ---- telling

    /** Tells assistive software something that the page shows anyway. */
    announce(text) {
        this.live.textContent = '';
        setTimeout(() => { this.live.textContent = text; }, 50);
    }

    setState(text, isUrgent) {
        // The same words again would be read aloud again.
        if (this.state.textContent !== text) this.state.textContent = text;
        this.state.classList.toggle('nf-urgent', isUrgent === true);
    }

    /** Scrolls to a message, and to its first line when it is long: the nearest edge would be the last one. */
    reveal(message) { message.scrollIntoView({block: message.offsetHeight > innerHeight / 2 ? 'start' : 'nearest'}); }

    /**
     * Shows a notice above the form, in the place of an earlier one with the same id.
     *
     * @param actions {label, run}: run can return false to keep the notice
     */
    notice(id, {severity = 'info', text, more = [], actions = [], canClose = true} = {}) {
        if (!['info', 'success', 'warning', 'error'].includes(severity)) throw new Error('Unknown severity ' + severity);
        const old = this.notices.querySelector('[data-notice="' + CSS.escape(id) + '"]');
        if (text === undefined) return old?.remove();
        const buttons = [...actions, ...canClose ? [{label: say('dialog.close')}] : []].map(({label, run}) =>
            el('button', {type: 'button', class: 'btn btn-sm btn-outline-dark', text: label, on: {click: async ({currentTarget}) => {
                currentTarget.disabled = true;
                let isDone = false;
                try {
                    isDone = await run?.() !== false;
                } catch (error) {
                    this.commands.session.fail(error);
                }
                if (isDone) notice.remove();
                else currentTarget.disabled = false;
            }}}));
        const colour = {info: 'info', success: 'success', warning: 'warning', error: 'danger'}[severity];
        const notice = el('div', {class: 'nf-notice alert alert-' + colour, 'data-notice': id, role: severity === 'error' ? 'alert' : 'status'},
            el('div', {class: 'nf-notice-text'}, text && el('p', {}, icon({info: 'circle-info', success: 'circle-check'}[severity] ?? 'triangle-exclamation'), ' ' + text) || null, ...more),
            buttons.length ? el('div', {class: 'nf-notice-buttons'}, ...buttons) : null);
        if (old) old.replaceWith(notice);
        else this.notices.append(notice);
        // The button that was pressed can be far below.
        if (severity === 'error') this.reveal(notice);
        return notice;
    }

    /**
     * Lists what has to be looked at, as {@link entryOf} gives it, with a way to each question, and moves the focus there.
     *
     * @param more nodes below the list
     */
    showProblems(title, entries, actions = [], more = []) {
        const list = entries.map(({name, text, cells = [], beside = text}) => {
            const cell = cells.find(other => this.controlsOf(other).some(({kind}) => kind !== 'hidden'));
            if (cell) this.setIssue(cell, beside);
            const words = name ?? text;
            return el('li', {}, cell ? el('button', {type: 'button', class: 'nf-link', text: words, on: {click: () => this.focus(cell)}}) : words, name === undefined ? '' : ': ' + text);
        });
        this.problems.replaceChildren(el('p', {text: title}), ...list.length ? [el('ul', {}, ...list)] : [], ...more,
            ...actions.map(({label, run}) => el('button', {type: 'button', class: 'btn btn-sm btn-outline-secondary', text: label, on: {click: run}})));
        this.problems.hidden = false;
        this.problems.focus({preventScroll: true});
        this.reveal(this.problems);
    }

    /** The controls that show the answer. Of single option buttons only the button of the answer does. */
    #placesOf(cell) {
        const visible = this.controlsOf(cell).filter(({kind}) => kind !== 'hidden');
        const chosen = visible.filter(({option, main}) => option !== undefined && main.checked);
        return chosen.length ? [...chosen, ...visible.filter(({option}) => option === undefined)] : visible;
    }

    /** Recorded answers that no longer have a visible place are listed: nothing that is recorded disappears silently. */
    #listHidden() {
        this.#isMoved = false;
        const hidden = [];
        for (const [cell, controls] of this.#controls) {
            if (!isAnswered(cell.answer) || this.#hiddenAtOpening.has(cell)) continue;
            if (isUnticked(cell, controls)) continue;
            const places = this.#placesOf(cell);
            if (places.length && places.every(({root}) => root.closest('[hidden]'))) hidden.push(cell);
        }
        const text = hidden.map(cell => [cell.id, cell.answer.text, this.model.isSuggested(cell), cell.isInRecord].join('\n')).join('\n');
        if (text === this.hiddenText) return;
        this.hiddenText = text;
        this.#hiddenNow = new Set(hidden);
        if (!hidden.length) return this.notice('hidden');
        // An answer that was changed or calculated since the last save is not what the record says.
        const lists = [['hidden.title', hidden.filter(cell => cell.isInRecord)], ['hidden.unsaved', hidden.filter(cell => !cell.isInRecord)]].filter(([, cells]) => cells.length)
            .map(([key, cells]) => ({title: say(key, {count: cells.length}), list: el('ul', {}, ...cells.map(cell => el('li', {}, this.#sentenceBesideRecord(cell) + ' ',
                this.canReach(cell) ? el('button', {type: 'button', class: 'nf-link', text: say('hidden.show'), on: {click: () => this.focus(cell)}}) : null)))}));
        this.notice('hidden', {text: lists[0].title, canClose: false, more: lists.flatMap(({title, list}, index) => index ? [el('p', {text: title}), list] : [list])});
    }

    /**
     * In words, what is recorded and has no control that could show it. The package puts into {@code details} what only
     * repeats patient, clinic, clinician or technical details; everything else belongs beside the answers.
     *
     * @param counts test for the questions that matter
     * @param isSeen whether what stands in this element can be read, here or on paper
     */
    withoutControl(counts = () => true, isSeen = element => !element.closest('[hidden]')) {
        const lists = {answers: [], details: []};
        const add = (group, text) => lists[group === 'details' ? 'details' : 'answers'].push(text);
        for (const cell of this.#withoutPlace(counts, isSeen)) add(cell.question.control.group, this.#sentenceBesideRecord(cell));
        for (const {label, text, group} of this.data.undisplayed ?? []) if (isAnswer(text)) add(group, label + ': ' + text);
        return lists;
    }

    /** Whether a value of the package stands where it can be read, with exactly the answer of the question. */
    #isValue(cell, isSeen) {
        const texts = [cell.answer.text, answerText(cell, cell.answer)].map(text => text.trim());
        return (this.#values.get(cell) ?? []).some(target => texts.includes(target.textContent.trim()) && isSeen(target.closest ? target : target.parentElement));
    }

    /** Recorded answers whose question has no visible control anywhere, and that no value on the page shows. */
    #withoutPlace(counts, isSeen) {
        // A hidden question can have an answer that every record holds and nobody gave. The package names it.
        const isDefault = ({answer: {text}, question: {control}}) => control.default !== undefined && text === String(control.default);
        return [...this.model.everyCell()].filter(cell => isAnswered(cell.answer) && !isDefault(cell) && counts(cell) && this.controlsOf(cell).every(({kind}) => kind === 'hidden') &&
            !this.#isValue(cell, isSeen));
    }

    // ---- measuring and printing

    /** All heights are read before the first one is written: a page of growing fields is laid out only twice. */
    #grow(areas) {
        const shown = areas.filter(area => area.offsetParent);
        shown.forEach(area => area.style.setProperty('height', 'auto'));
        const heights = shown.map(area => area.scrollHeight + area.offsetHeight - area.clientHeight);
        shown.forEach((area, index) => area.style.setProperty('height', heights[index] + 'px'));
    }

    #align() {
        if (!this.layout.navigation?.alignRows) return;
        const groups = [...this.#aligned.values()].filter(elements => elements.length > 1);
        groups.flat().forEach(element => element.style.removeProperty('height'));
        const isSide = element => !element.closest('.nf-away');
        const heights = groups.map(elements => Math.max(...elements.filter(isSide).map(element => element.getBoundingClientRect().height)));
        groups.forEach((elements, index) => { if (heights[index] > 0) elements.forEach(element => element.style.setProperty('height', heights[index] + 'px')); });
    }

    /**
     * The title and the state of the form stay at the top while the page scrolls. Whatever the page scrolls to, by itself or
     * with the Tab key, has to end below them. In a small window or with large text they would take too much of the page.
     */
    #keepBelowHeader() {
        const {header} = this;
        const height = Math.ceil(header.getBoundingClientRect().height);
        const isTall = height > innerHeight / 4;
        header.classList.toggle('nf-tall', isTall);
        document.documentElement.style.setProperty('scroll-padding-top', (isTall ? 0 : height) + 4 + 'px');
    }

    remeasure() {
        this.#isResized = true;
        this.#plan();
    }

    #listen() {
        const {sheet} = this;
        const from = event => this.#controlOf.get(event.target);
        for (const [type, name] of Object.entries({change: 'change', click: 'click', dblclick: 'doubleClick', focusin: 'focus', focusout: 'leave'}))
            sheet.addEventListener(type, event => { const control = from(event); if (control) this.commands.happen(name, control, event); });
        document.addEventListener('keydown', event => { if (!event.defaultPrevented) this.commands.key(this.#controlOf.get(event.target), event); });
        // Pressing a button ends the work at a question. A message that appears at that moment would move the button away
        // from under the pointer, and the click would be lost.
        document.addEventListener('pointerdown', () => { this.#isPressing = true; }, true);
        const release = () => setTimeout(() => {
            this.#isPressing = false;
            const cells = [...this.#waiting];
            this.#waiting.clear();
            cells.forEach(cell => this.#showError(cell));
            const deferred = [...this.#afterPress];
            this.#afterPress.clear();
            deferred.forEach(work => work());
        });
        for (const type of ['pointerup', 'pointercancel', 'dragend', 'blur']) addEventListener(type, event => { if (type !== 'blur' || event.target === window) release(); }, true);
        addEventListener('resize', () => {
            this.remeasure();
            this.#keepBelowHeader();
        });
        // Images and fonts change heights after the first drawing.
        if (document.readyState === 'complete') this.remeasure();
        else addEventListener('load', () => this.remeasure(), {once: true});
        addEventListener('beforeprint', () => {
            this.isPrinting = true;
            this.#preparePrint();
        });
        addEventListener('afterprint', () => {
            this.isPrinting = false;
            this.#endPrint();
            this.#restorePrintClass();
        });
    }

    /** Shows nodes in an empty window of their own, dressed as in the sheet. They keep following the answers. */
    fillWindow(target, title, nodes) {
        const {document: page, scrollY} = target;
        if (!page.head.querySelector('link')) {
            for (const {href, integrity} of document.querySelectorAll('link[rel=stylesheet]')) page.head.append(el('link', {rel: 'stylesheet', href, integrity: integrity || null}));
            // A constructed style sheet belongs to one document.
            page.adoptedStyleSheets = [packageStyles(this.layout.styles, target)];
            page.documentElement.lang = this.data.form.language;
            page.body.className = document.body.className;
        }
        page.title = title;
        page.body.replaceChildren(el('main', {id: this.main.id}, el('h1', {class: 'nf-title', text: title}), el('div', {class: 'nf-sheet nf-' + this.look}, ...nodes)));
        target.scrollTo(0, scrollY);
    }

    print(pages) {
        const {classList} = this.sheet;
        const usual = this.#usualPrint ?? [...classList].find(name => name.startsWith('nf-print-'));
        const chosen = 'nf-print-' + pages;
        if (usual && usual !== chosen) {
            this.#usualPrint = usual;
            classList.replace(usual, chosen);
        }
        try {
            print();
        } finally {
            // Not every browser waits in print() until the paper is made; afterprint restores it then.
            if (!this.isPrinting) this.#restorePrintClass();
        }
    }

    #restorePrintClass() {
        if (!this.#usualPrint) return;
        const current = [...this.sheet.classList].find(name => name.startsWith('nf-print-'));
        if (current) this.sheet.classList.replace(current, this.#usualPrint);
        else this.sheet.classList.add(this.#usualPrint);
        this.#usualPrint = null;
    }

    /** What a printed page says about itself above the form; empty for a form as it is recorded. */
    tellPaper(text) { this.paperNote.textContent = text; }

    /** Makes the page ready for paper, which can neither scroll nor open what is folded. */
    #preparePrint() {
        this.#endPrint();
        const {sheet} = this;
        for (const button of sheet.querySelectorAll('.nf-command')) button.classList.toggle('nf-on-paper', this.#forPaper.some(selector => button.matches(selector)));
        const {style} = sheet;
        // Everything is measured where it will be printed: with all printed pages open, and not wider than the paper.
        const own = style.getPropertyValue('max-width');
        const isWide = !style.getPropertyValue('width') && !own;
        sheet.classList.add('nf-measuring');
        if (isWide) style.setProperty('max-width', paperWidth(this.sheetOptions.print));
        // White space around a text would move it, make its field higher, or push what follows to the next page.
        const isPadded = main => main.value !== main.value.trim() && (main.localName === 'textarea' || isAnswer(main.value));
        const long = [...this.#controls.values()].flat().filter(({isEntry, main}) => isEntry && main.value && !this.#isPaperless(main)).map(({main}) => main).filter(main =>
            isPadded(main) || isCut(main) && isAnswer(main.value) || main.localName === 'textarea' && (this.#growing.has(main) || main.offsetHeight > TALL)).map(main => [main, this.#copyOf(main)]);
        const {unprinted, contradictions, isIncomplete} = this.#findUnprinted();
        if (isWide) style.removeProperty('max-width');
        sheet.classList.remove('nf-measuring');
        for (const [input, copy] of long) {
            input.classList.add('nf-print-long');
            input.after(copy);
        }
        const note = (title, values, ...more) => el('div', {class: 'nf-print-list'}, el('p', {text: say(title, values)}), ...more);
        // Without a word the page would look like the whole form.
        const page = isIncomplete ? this.layout.pages.find(({id}) => id === this.pages.current) : null;
        sheet.after(...page ? [note('print.part', {page: this.wording(page.label, {}) || page.id})] : [], ...unprinted.length ? [note('print.unshown', {count: unprinted.length}, listOf(unprinted))] : [],
            ...contradictions.length ? [note('print.contradiction', {}, listOf(contradictions))] : []);
    }

    get #isPart() { return this.sheet.classList.contains('nf-print-current') && !this.pages.isCombined && this.pages.arrangement === 'one'; }

    /**
     * The text of a field as text that can go on over several lines and pages, which a field on paper cannot. It has the
     * classes and styles of the field, so that it looks like the field also where the package has other rules for paper.
     */
    #copyOf(main) {
        const copy = el('span', {class: main.className + ' nf-print-copy nf-copy-' + main.localName, type: main.getAttribute('type'), 'aria-hidden': 'true', text: main.value.trim()});
        copy.style.cssText = main.style.cssText;
        const seen = getComputedStyle(main);
        for (const name of ['border', 'box-sizing', 'font', 'padding', 'text-align', 'width']) copy.style.setProperty('--nf-' + name, seen.getPropertyValue(name));
        if (main.localName === 'textarea') copy.style.setProperty('min-height', this.#growing.has(main) ? main.rows + 'lh' : seen.height);
        // Only a block can go on at the next page. Beside other content it would push that content away.
        copy.style.setProperty('display', main.localName === 'textarea' && !hasNeighbours(main) ? 'block' : 'inline-block');
        return copy;
    }

    #isPaperless(element) { return this.#paperless.some(selector => element.closest(selector)); }

    #endPrint() {
        this.main.querySelectorAll('.nf-print-copy, .nf-print-list').forEach(part => part.remove());
        this.sheet.querySelectorAll('.nf-print-long').forEach(input => input.classList.remove('nf-print-long'));
    }

    /**
     * unprinted: in words, every recorded answer that belongs to the printed pages and has no visible place on them.
     * contradictions: for each choice with several answers that are yes, which ones. Two marks alone look like a slip of the pen.
     * isIncomplete: whether the pages that are not printed have an answer that is not on the paper either.
     */
    #findUnprinted() {
        const isPart = this.#isPart;
        const isPrinted = cell => !isPart || cell.question.page === this.pages.current;
        const isPrintedPart = element => element.getClientRects().length > 0 && !this.#isPaperless(element);
        const isOnPaper = ({root}) => isPrintedPart(root);
        // The bar with the buttons stays on the screen, with everything in it.
        const isSeen = element => isPrintedPart(element) && !element.closest('.nf-actions');
        const missing = [];
        for (const [cell, controls] of this.#controls) {
            const places = this.#placesOf(cell);
            if (isAnswered(cell.answer) && places.length && !isUnticked(cell, controls) && !places.some(isOnPaper)) missing.push(cell);
        }
        const others = this.#withoutPlace(cell => !isPrinted(cell), isSeen).some(({question}) => question.control.group !== 'details');
        // Mere details, such as an internal number, stay on the screen: they do not belong on a letter or an order.
        return {unprinted: [...missing.filter(isPrinted).map(cell => this.#sentenceBesideRecord(cell)), ...this.withoutControl(isPrinted, isSeen).answers],
            contradictions: this.model.contradictions().filter(cells => cells.some(isPrinted)).map(cells => cells.map(cell => this.nameOf(cell)).join(', ')),
            isIncomplete: others || missing.some(cell => !isPrinted(cell))};
    }
}

/** An empty box is how "no" looks on such a form, so a hidden one is not reported. */
const isUnticked = (cell, controls) => cell.value === false && 
    controls.every(({kind, option}) => kind === 'checkbox' || kind === 'radio' && option !== 'no');

/** A field of this height, in pixels, is more than a quarter of a page. Printed in one piece it can leave most of a page empty. */
const TALL = 240;

/** Whether something else stands in the same line as the element. */
function hasNeighbours(element) {
    const {top, bottom} = element.getBoundingClientRect();
    const range = document.createRange();
    return [...element.parentNode.childNodes].some(node => {
        if (node === element || node.classList?.contains('nf-own') || !node.textContent.trim() && node.nodeType === Node.TEXT_NODE) return false;
        range.selectNode(node);
        return [...range.getClientRects()].some(box => box.width > 0 && box.bottom > top + 1 && box.top < bottom - 1);
    });
}

/** Whether a field shows only a part of its text. */
const isCut = input => input.scrollHeight > input.clientHeight + 2 || input.scrollWidth > input.clientWidth + 2;

/** Whether a label says something. Some only make the place beside a box react to a click, and what the control in it shows is no name. */
function hasWords(label) {
    const texts = document.createTreeWalker(label, NodeFilter.SHOW_TEXT);
    while (texts.nextNode()) if (texts.currentNode.data.trim() && !texts.currentNode.parentElement.closest('select, textarea, button, output, [role=radiogroup], .nf-own')) return true;
    return label.querySelector('img[alt]:not([alt=""])') !== null;
}
