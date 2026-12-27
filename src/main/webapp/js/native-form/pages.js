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
import {dress} from './appearance.js';
import {button, el} from './dom.js';
import {say} from './messages.js';
import {expression} from './model.js';

const NAVIGATION = ['style', 'show', 'combined', 'placement', 'initial', 'saveOnLeave', 'next', 'previous', 'classes', 'alignRows'];
/** Page id of the tab that shows every page. */
const COMBINED = '';

/** The pages of a form, the ways between them, and which of them is on the screen. */
export class Pages {
    #sections = new Map();
    #bars = [];
    #isStarted = false;

    constructor(view, layout, owner) {
        this.view = view;
        this.owner = owner;
        this.pages = layout.pages;
        const {navigation = {}} = layout;
        for (const name of Object.keys(navigation)) if (!NAVIGATION.includes(name)) throw new Error('Unknown navigation property ' + name);
        this.options = navigation;
        this.style = navigation.style ?? (this.pages.length > 1 ? 'tabs' : 'none');
        this.arrangement = navigation.show ?? (this.style === 'none' ? 'all' : 'one');
        this.saveOnLeave = navigation.saveOnLeave ?? 'never';
        if (!['none', 'tabs', 'links', 'pager', 'steps', 'custom'].includes(this.style) || !['one', 'all', 'spread'].includes(this.arrangement) ||
                !['never', 'changed', 'always'].includes(this.saveOnLeave)) throw new Error('Unknown navigation');
        this.current = this.pages[0].id;
        this.isCombined = false;
    }

    get open() { return this.pages.filter(page => this.view.model.isPageOpen(page.id)); }

    /** Whether the screen shows one page at a time, and one now. */
    get isOnePage() { return this.arrangement === 'one' && !this.isCombined; }

    /** The single page shown now, or null when all pages are shown together. */
    get activePage() { return this.isOnePage ? this.current : null; }

    label(page) { return this.view.wording(page.label, {}); }

    draw() {
        const {owner, view} = this;
        const isTabs = this.style === 'tabs' && this.arrangement === 'one';
        const sections = this.pages.map(page => {
            const section = dress(el('section', {class: 'nf-page', id: 'nf-page-' + page.id, 'data-page': page.id, tabindex: '-1',
                role: isTabs ? 'tabpanel' : null, 'aria-label': this.pages.length > 1 ? this.label(page) : null}), page);
            section.append(...view.render(page.items, {owner}));
            this.#sections.set(page.id, section);
            if (page.when !== undefined) view.watch(expression(page.when).keys, () => {
                view.hide(section, 'when', !view.model.isPageOpen(page.id));
                if (this.#isStarted) this.#arrange();
            }, owner);
            return section;
        });
        return this.arrangement === 'spread' ? [el('div', {class: 'nf-spread'}, ...sections)] : sections;
    }

    /** The navigation of one side, if the form has one there. */
    navigation(side) {
        const {placement = 'top', classes, next, previous, combined} = this.options;
        if (!['top', 'bottom', 'both'].includes(placement)) throw new Error('Unknown placement');
        if (this.style === 'none' || this.style === 'custom' || placement !== side && placement !== 'both') return [];
        const nav = dress(el('nav', {class: 'nf-navigation nf-navigation-' + this.style, 'aria-label': say('page.label')}), {classes});
        const bar = {entries: new Map()};
        const isTabs = this.style === 'tabs';
        const go = (id, isNext) => this.view.commands.start(nav, () => this.view.commands.openPage(id, isNext), this.view.commands.isPagingLocal);
        if (this.style !== 'pager') {
            const holder = el(this.style === 'steps' ? 'ol' : 'ul', {class: isTabs ? 'nav nav-tabs' : 'nf-page-links', role: isTabs ? 'tablist' : null});
            const add = (id, text) => {
                const entry = button(text, () => go(id), isTabs ? 'nav-link' : 'nf-link', isTabs ? {role: 'tab', 'aria-controls': id === COMBINED ? null : 'nf-page-' + id} : {});
                const item = el('li', {class: isTabs ? 'nav-item' : null, role: isTabs ? 'presentation' : null}, entry);
                bar.entries.set(id, {entry, item});
                holder.append(item);
            };
            for (const page of this.pages) add(page.id, this.label(page));
            if (combined !== undefined) add(COMBINED, this.view.wording(combined, {}));
            if (isTabs) holder.addEventListener('keydown', event => this.#moveTab(event, bar));
            nav.append(holder);
        }
        if (this.style === 'pager' || this.style === 'steps') {
            const step = (message, standard, distance) => button(message === undefined ? say(standard) : this.view.wording(message, {}),
                () => go(this.neighbour(distance), distance === 1), 'btn btn-sm btn-outline-secondary');
            bar.previous = step(previous, 'action.previousPage', -1);
            bar.next = step(next, 'action.nextPage', 1);
            if (this.style === 'pager') bar.position = el('span', {class: 'nf-page-position'});
            nav.append(...this.style === 'steps' ? [el('div', {class: 'nf-steps-buttons'}, bar.previous, bar.next)] : [bar.previous, bar.position, bar.next]);
        }
        this.#bars.push(bar);
        return [nav];
    }

    /** Arrow keys move between tabs without opening them, because opening can ask questions; Enter opens. */
    #moveTab(event, {entries}) {
        const tabs = [...entries.values()].filter(({item}) => !item.hidden).map(({entry}) => entry);
        const at = tabs.indexOf(document.activeElement);
        const to = {ArrowRight: at + 1, ArrowLeft: at - 1, Home: 0, End: tabs.length - 1}[event.key];
        if (at < 0 || to === undefined) return;
        event.preventDefault();
        tabs[(to + tabs.length) % tabs.length].focus();
    }

    neighbour(distance) {
        const {open} = this;
        return open[open.findIndex(page => page.id === this.current) + distance]?.id;
    }

    /** Opens the first page: the one the package calculates, the one the address asked for, or the first. */
    start() {
        const {data, model} = this.view;
        const wanted = [this.options.initial === undefined ? null : model.value(this.options.initial, {}), data.record.page];
        this.current = wanted.find(id => this.open.some(page => page.id === id)) ?? this.open[0]?.id ?? this.pages[0].id;
        this.#isStarted = true;
        this.#arrange();
    }

    has(id) { return id === COMBINED ? this.options.combined !== undefined : this.open.some(page => page.id === id); }

    isAt(id) { return id === COMBINED ? this.isCombined : !this.isCombined && this.current === id; }

    /**
     * Shows a page without asking anything.
     *
     * @param isStep the clinician went there: the focus follows
     */
    show(id, isStep) {
        if (!this.has(id)) return;
        const isNew = !this.isAt(id);
        this.isCombined = id === COMBINED || this.isCombined && !isStep;
        if (id !== COMBINED) this.current = id;
        if (isNew) this.#arrange();
        if (!isStep) return;
        const page = this.open.find(other => other.id === id);
        if (page) this.view.announce(this.#position(page));
        const isOne = this.arrangement === 'one';
        if (isOne && (document.activeElement?.getAttribute('role') === 'tab' || this.isCombined)) return;
        const section = this.#sections.get(this.current);
        section.focus({preventScroll: true});
        (isOne ? this.view.sheet : section).scrollIntoView({block: 'start'});
    }

    #position(page) {
        const {open} = this;
        return say('page.position', {page: open.indexOf(page) + 1, pages: open.length, label: this.label(page)});
    }

    #arrange() {
        const {open, view: {model}} = this;
        if (!model.isPageOpen(this.current) && open.length) {
            const at = this.pages.findIndex(page => page.id === this.current);
            this.current = (this.pages.slice(at).find(page => model.isPageOpen(page.id)) ?? open.at(-1)).id;
        }
        const isOne = this.isOnePage;
        for (const [id, section] of this.#sections) section.classList.toggle('nf-away', isOne && id !== this.current);
        for (const {entries, previous, next, position} of this.#bars) {
            for (const [id, {entry, item}] of entries) {
                const isHere = this.isAt(id);
                item.hidden = id !== COMBINED && !model.isPageOpen(id);
                entry.classList.toggle('active', isHere);
                if (entry.getAttribute('role') === 'tab') {
                    entry.setAttribute('aria-selected', String(isHere));
                    entry.tabIndex = isHere ? 0 : -1;
                } else if (isHere) entry.setAttribute('aria-current', this.style === 'steps' ? 'step' : 'page');
                else entry.removeAttribute('aria-current');
            }
            if (previous) previous.disabled = this.neighbour(-1) === undefined;
            if (next) next.disabled = this.neighbour(1) === undefined;
            const page = open.find(other => other.id === this.current);
            if (position) position.textContent = page ? this.#position(page) : '';
        }
        if (model.page !== this.activePage) model.setPage(this.activePage);
        this.view.remeasure();
    }
}
