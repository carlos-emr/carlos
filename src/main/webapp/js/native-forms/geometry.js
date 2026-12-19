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

// The Questionnaire supplies a closed tree of presentation primitives. All control
// creation and interaction is shared with the schema-2 renderer. No markup is parsed.
class NativeGeometry {
    static tags = new Set('table thead tbody tfoot tr th td colgroup col caption div span p br hr b strong i em small sup sub u ul ol li label h1 h2 h3 h4 h5 h6'.split(' '));
    static attributes = new Set('width height colspan rowspan cellpadding cellspacing border align valign nowrap start scope size rows cols title placeholder tabindex'.split(' '));
    static properties = new Set(('overflow width height min-width max-width min-height max-height text-align vertical-align ' +
        'font-size font-style padding margin padding-top padding-bottom padding-left padding-right margin-left margin-right ' +
        'margin-bottom margin-top border border-bottom border-top border-left border-right border-collapse flex-wrap').split(' '));

    constructor(view, layout) {
        if (layout?.format !== 1 || !Array.isArray(layout.pages) ||
                layout.pages.length !== view.model.definition.pages.length) throw new Error('Invalid screen layout');
        this.view = view;
        this.layout = layout;
        this.slots = new Map();
        this.detailNodes = new Map();
        this.calendars = new Set();
        this.choices = new Map();
        this.keys = new Set();
        this.lists = [];
    }
    updateDetails(values) {
        for (const [key, text] of Object.entries(values)) {
            if (typeof text !== 'string' || !this.detailNodes.has(key)) throw new Error('Unknown display target');
            for (const node of this.detailNodes.get(key)) node.data = text;
        }
    }
    page(index, section) {
        const items = this.layout.pages[index].items;
        if (!Array.isArray(items) || !items.length) throw new Error('Missing page layout');
        section.append(...items.map(child => this.render(child, index + 1)));
    }
    verify(panels) {
        if (this.keys.size !== this.view.model.fields.size) throw new Error('Layout omitted an answer');
        for (const button of panels.querySelectorAll('.date-tool[data-target]')) {
            const input = this.view.inputs.get(button.dataset.target);
            const name = input?.getAttribute('aria-label');
            if (!name) throw new Error('Calendar without a labelled field');
            const action = button.classList.contains('date-label') ? button.textContent :
                button.dataset.dateAction === 'clear' ? 'Clear' : 'Set';
            const label = action + ' ' + name;
            button.title = label;
            button.setAttribute('aria-label', label);
        }
        if (this.lists.length) panels.append(...this.lists);
    }
    verifyActions() {
        const context = this.view.model.context;
        if (context.importsUnavailable === true && (context.imports || context.importUrl))
            throw new Error('Conflicting import availability');
        for (const [id, place] of this.slots) {
            if (context.pageNumber && place.closest('section[hidden]')) continue;
            if (!id.startsWith('imports:') || context.importsUnavailable !== true)
                throw new Error('Missing workflow action');
            const button = element('button', 'native-imports', 'Chart imports unavailable');
            button.type = 'button';
            button.disabled = true;
            this.slot('imports', id.slice('imports:'.length), button);
        }
    }
    slot(kind, key, control) {
        const id = kind + ':' + key;
        const place = this.slots.get(id);
        if (!place || !place.isConnected) throw new Error('Missing action placement');
        if (place.dataset.label) control.textContent = place.dataset.label;
        control.classList.add(...place.classList);
        if (place.title) control.title = place.title;
        place.replaceWith(control);
        this.slots.delete(id);
    }
    decorate(el, n) {
        for (const name of n.classes ?? []) {
            if (!/^[A-Za-z][A-Za-z0-9_-]{0,63}$/.test(name)) throw new Error('Invalid layout token');
            el.classList.add('gl-' + name);
        }
        if (n.region) el.dataset.region = n.region;
        if (n.whenFact) el.hidden = !this.view.model.context.worksheet.facts[n.whenFact].length;
        if (n.group) el.dataset.heightGroup = n.group;
        for (const [key, value] of Object.entries(n.attrs ?? {})) {
            if (!NativeGeometry.attributes.has(key) || typeof value !== 'string') throw new Error('Invalid layout attribute');
            el.setAttribute(key, value);
        }
        for (const [key, value] of Object.entries(n.style ?? {})) {
            if (!NativeGeometry.properties.has(key) || typeof value !== 'string' ||
                    !/^[#a-zA-Z0-9. %_-]{1,100}$/.test(value) || !CSS.supports(key, value))
                throw new Error('Invalid layout property: ' + key);
            el.style.setProperty(key, value);
        }
        return el;
    }
    render(n, page) {
        if (typeof n === 'string') return document.createTextNode(n);
        const view = this.view;
        let el;
        switch (n.kind) {
            case 'element':
                if (!NativeGeometry.tags.has(n.tag)) throw new Error('Unsupported layout component: ' + n.tag);
                el = element(n.tag);
                if (n.tag === 'table' && n.classes?.includes('record-toolbar')) el.classList.add('native-actions');
                if (n.tag === 'label' && n.target) el.htmlFor = 'item-' + n.target;
                break;
            case 'field':
                if (view.model.fields.get(n.key)?.page !== page || this.keys.has(n.key)) throw new Error('Invalid control placement');
                this.keys.add(n.key);
                if (n.command) {
                    this.commands ??= new Map();
                    this.commands.set(n.key, n.command);
                }
                if (n.referral) {
                    const spec = n.referral;
                    const keys = [n.key, spec.name, spec.address, spec.phone, spec.fax];
                    if (this.layout.navigation.mode !== 'single' || this.referral || n.suggestions ||
                            !spec.label?.trim() || new Set(keys).size !== 5 ||
                            keys.some(key => {
                                const field = view.model.fields.get(key);
                                return field?.page !== page || field.readOnly || field.valueType || field.measurement ||
                                    (field.type !== 'text' && !(key === spec.address && field.type === 'textarea'));
                            })) throw new Error('Invalid referral mapping');
                    this.referral = {...spec, key: n.key};
                    el = makeButton(spec.label, null, () => view.events.referral(), 'referral');
                    el.id = 'item-' + n.key;
                    el.dataset.binding = n.key;
                    el.disabled = view.readOnly || !view.model.context.referralUrl;
                    el.setAttribute('aria-label', view.model.context.accessibleNames?.[n.key] ?? spec.label);
                    if (!view.model.context.referralUrl) el.title = 'Referral lookup unavailable';
                    view.inputs.set(n.key, el);
                } else el = view.control(n.key);
                if (n.rowSizing !== undefined) {
                    if (n.rowSizing !== 'line-count' || !(el instanceof HTMLTextAreaElement))
                        throw new Error('Invalid textarea sizing rule');
                    el.dataset.rowSizing = n.rowSizing;
                }
                if (el instanceof HTMLTextAreaElement && el.hasAttribute('cols') && n.classes?.includes('monospace'))
                    el.style.setProperty('--native-columns', String(el.cols));
                if (n.attrs?.title && !view.model.context.accessibleNames?.[n.key] && !el.readOnly) {
                    el.setAttribute('aria-label', n.attrs.title);
                }
                if (n.suggestions) {
                    const list = element('datalist');
                    list.id = 'choices-' + n.key;
                    for (const option of n.suggestions) {
                        const label = typeof option === 'string' ? option : option.label;
                        const value = typeof option === 'string' ? option : option.value;
                        const limit = view.model.fields.get(n.key).maxlength ?? 256;
                        if (!label || typeof value !== 'string' || value.length > Math.min(256, limit))
                            throw new Error('Invalid suggestion');
                        list.append(new Option(label, value));
                    }
                    el.setAttribute('list', list.id);
                    this.lists.push(list);
                }
                break;
            case 'fact': {
                const observations = view.model.context.worksheet;
                const lines = observations.facts[n.name];
                if (!Array.isArray(lines) || lines.some(line => typeof line !== 'string')) throw new Error('Invalid observation');
                el = element('span');
                if (lines.length === 0) el.textContent = observations.empty[n.name] ?? '';
                else lines.forEach((line, i) => {
                    if (i) el.append(element('br'));
                    el.append(line);
                });
                break;
            }
            case 'toggle':
                el = makeButton(n.value, null, () => view.events.toggle(n.section), 'section-toggle');
                break;
            case 'clearChoice':
                el = makeButton(n.value, null, () => view.events.clearChoice(n.target), 'clear-choice');
                el.disabled = view.readOnly;
                el.title = 'clear all';
                el.setAttribute('aria-label', 'Clear ' + (view.model.context.worksheet.captions[n.target] ?? 'choice'));
                {
                    const wrapper = element('span', 'clear-label', '\u00a0 ');
                    wrapper.append(el);
                    el = wrapper;
                }
                break;
            case 'footer':
                el = element('span', 'variant-footer');
                break;
            case 'planner':
                el = makeButton(n.value, null, view.events.planner, 'inline-planner');
                break;
            case 'referenceLabel': {
                const sex = view.model.context.growth?.sex;
                if (!['F', 'M', ''].includes(sex)) throw new Error('Invalid growth reference');
                el = element('span', 'reference-label', sex === 'F' ? n.female : sex === 'M' ? n.male : n.unknown);
                break;
            }
            case 'growthPrint': {
                const context = view.model.context;
                const spec = context.growth;
                if (!spec?.selections?.flat().includes(n.selection)) throw new Error('Unbound graph selection');
                el = makeButton(n.value, null, () => view.events.growthPrint(n.selection), 'native-button growth-print');
                el.dataset.selection = n.selection;
                el.disabled = !spec.sex || (view.readOnly && !context.printUrl);
                el.setAttribute('aria-label', n.value + ' section ' + n.selection.replace(/^[a-z]+/i, ''));
                break;
            }
            case 'catalogue': {
                const group = view.model.context.catalogues?.find(g => g.keys[0] === n.target);
                if (group?.page !== page || !group.choices.includes(n.code) || !n.value?.trim())
                    throw new Error('Unbound catalogue choice');
                if (!this.choices.has(n.target)) this.choices.set(n.target, new Map());
                const choices = this.choices.get(n.target);
                if (choices.has(n.code)) throw new Error('Duplicate numbered choice');
                choices.set(n.code, n.value);
                el = element('span', 'catalogue-choice', n.code + '. ' + n.value);
                el.setAttribute('role', 'button');
                if (view.readOnly) el.setAttribute('aria-disabled', 'true');
                else {
                    el.tabIndex = 0;
                    el.addEventListener('click', () => view.events.catalogue(n.target, n.code));
                    el.addEventListener('keydown', event => {
                        if (event.isComposing || !['Enter', ' '].includes(event.key)) return;
                        event.preventDefault();
                        if (!event.repeat) el.click();
                    });
                }
                el.dataset.catalogue = n.target;
                el.dataset.code = n.code;
                break;
            }
            case 'reset': {
                if (!Array.isArray(n.keys) || !n.keys.length ||
                    n.keys.some(key => view.model.fields.get(key)?.page !== page)) throw new Error('Invalid reset targets');
                // Layout arrays are decoded independently. Bind the exact approved command
                // so the change tracker can verify its identity before clearing answers.
                const keys = [...view.model.resets].find(group =>
                    group.length === n.keys.length && group.every((key, index) => n.keys[index] === key));
                if (!keys) throw new Error('Unknown reset group');
                el = view.layout({...n, keys}, page);
                break;
            }
            case 'mirror':
                el = view.control(n.key, n, page);
                break;
            case 'display':
                if (n.value === 'sex' && this.layout.navigation.mode === 'spread')
                    return document.createTextNode(view.model.context.sex);
                if (n.value !== 'age' && n.value !== 'sex') {
                    const details = view.model.context.rowDetails;
                    if (this.layout.navigation.mode !== 'single' || !details || !Object.hasOwn(details, n.value)
                            || typeof details[n.value] !== 'string') throw new Error('Missing record detail');
                    const value = document.createTextNode(details[n.value]);
                    if (!this.detailNodes.has(n.value)) this.detailNodes.set(n.value, []);
                    this.detailNodes.get(n.value).push(value);
                    if (!n.classes && !n.attrs && !n.style) return value;
                    el = element('span');
                    el.append(value);
                } else if (n.value === 'age' && n.attrs?.size) {
                    el = element('input', 'age-unit');
                    el.type = 'text';
                    el.readOnly = true;
                    el.setAttribute('aria-label', 'Age');
                    el.addEventListener('dblclick', () => view.events.age());
                    el.addEventListener('keydown', event => {
                        if (event.key === 'Enter') { event.preventDefault(); view.events.age(); }
                    });
                } else {
                    el = view.layout(n, page);
                    if (n.classes?.includes('spaced')) el.textContent = ' ' + el.textContent;
                }
                break;
            case 'action':
                if (!view.model.definition.actions.includes(n.action)) throw new Error('Unknown page action');
                el = makeButton(n.value, null, () => view.events.action(n.action), 'native-button');
                el.dataset.action = n.action;
                if (['save', 'saveExit'].includes(n.action)) {
                    if (view.readOnly) return document.createTextNode('');
                    el.disabled = this.layout.navigation.dirtyOnly;
                }
                break;
            case 'report':
                el = makeButton(n.value, null, () => view.events.pageReport(n.selection), 'native-button');
                el.dataset.selection = n.selection;
                break;
            case 'page':
                if (!view.model.context.pageUrls?.[n.page - 1] || n.page === page)
                    throw new Error('Invalid page link');
                el = element('a', 'record-link');
                el.href = '#native-page-' + n.page;
                el.addEventListener('click', event => {
                    event.preventDefault();
                    if (n.view) view.events.preview(n.page);
                    else view.events.navigate(n.page);
                });
                el.dataset.pageLink = n.page;
                if (n.view) el.dataset.preview = 'true';
                break;
            case 'hint':
                el = makeButton(n.value, null, () => window.alert(n.hint), 'record-link');
                break;
            case 'provider': {
                const context = view.model.context;
                const primary = context.providerTarget === n.target;
                const property = primary ? 'provider' : 'secondaryProvider';
                const url = primary ? context.providerLookupUrl : context.secondaryProviderUrl;
                if (this[property] || (!primary && context.secondaryProvider !== n.target) ||
                        view.model.fields.get(n.target)?.page !== page) throw new Error('Invalid provider lookup');
                this[property] = n.target;
                el = makeButton(n.value, null, () => view.events.provider(n.target), 'provider');
                el.disabled = view.readOnly || !url;
                if (!url) el.title = 'Provider lookup unavailable';
                break;
            }
            case 'sync':
                this.sync ??= new Set();
                if (this.sync.has(page) || !Array.isArray(view.model.context.syncTargetsByPage?.[page - 1]
                        ?? view.model.context.syncTargets)) throw new Error('Invalid demographic action');
                this.sync.add(page);
                if (view.readOnly || !view.model.context.demographicSync ||
                        page !== (view.model.context.pageNumber ?? 1)) return document.createTextNode('');
                el = makeButton(n.value, null, () => view.events.sync(), 'demographic-sync');
                break;
            case 'notice':
                el = element('textarea');
                el.readOnly = true;
                el.value = n.value;
                break;
            case 'convert':
            case 'picker':
            case 'imports':
            case 'bulk':
            case 'multi': {
                const id = n.kind + ':' + n.target;
                if (this.slots.has(id)) throw new Error('Duplicate action slot');
                el = element('span');
                el.hidden = true;
                if (n.value) el.dataset.label = n.value;
                this.slots.set(id, el);
                break;
            }
            case 'caption':
                if (n.notes || n.target || n.reference) {
                    el = element('span', 'ref-link');
                    el.setAttribute('role', 'button');
                    el.tabIndex = 0;
                    el.addEventListener('click', () => view.events.help(n));
                    el.addEventListener('keydown', event => {
                        if (event.key === 'Enter' || event.key === ' ') {
                            event.preventDefault();
                            el.click();
                        }
                    });
                    if (n.target) el.dataset.measurement = n.target;
                    if (n.notes) el.dataset.reference = 'notes';
                } else el = element('span');
                if (n.hint) el.title = n.hint;
                break;
            case 'icon':
                if (n.icon === 'check') {
                    el = element('img', 'tick');
                    el.alt = '✓';
                    el.src = n.classes?.includes('light') ? '../form/graphics/Checkmark_Lwhite.gif' : '../form/graphics/Checkmark_L.gif';
                } else {
                    el = view.layout(n, page);
                    const clear = n.icon === 'clear';
                    const timestamp = !clear && view.model.context.timing?.dateTimes.includes(n.target);
                    if ((!clear && n.icon !== 'calendar') || (!timestamp && view.model.fields.get(n.target)?.valueType !== 'date'))
                        throw new Error('Invalid date action');
                    if (n.value) {
                        if (clear || !n.value.trim()) throw new Error('Invalid date label');
                        el.classList.add('date-label');
                        el.textContent = n.value;
                    } else {
                        const icon = element('img');
                        icon.alt = '';
                        icon.src = clear ? '../images/clear.png' : '../images/cal.gif';
                        el.replaceChildren(icon);
                    }
                    if (clear) {
                        el.dataset.dateAction = 'clear';
                    } else {
                        if (this.calendars.has(n.target)) throw new Error('Duplicate calendar');
                        this.calendars.add(n.target);
                    }
                }
                break;
            case 'image':
                el = view.layout(n, page);
                break;
            default:
                throw new Error('Unknown screen component: ' + n.kind);
        }
        if (n.items) {
            el.append(...n.items.map(child => this.render(child, page)));
            if (['single', 'spread'].includes(this.layout.navigation.mode) && n.items.some(child => child.kind === 'display'))
                el.normalize();
        }
        return this.decorate(el, n);
    }
}

// Related visit rows reserve a common minimum. Nested tables either share the
// leading row's height, balance adjacent cells, or fill their own visit row.
class NativeRowHeights {
    static #layouts = new WeakMap();

    static #groups(panels) {
        const groups = new Map();
        for (const panel of panels) {
            for (const node of panel.querySelectorAll('[data-height-group]')) {
                const key = node.dataset.heightGroup;
                if (!groups.has(key)) groups.set(key, { rows: [], tables: [] });
                const group = groups.get(key);
                if (node.tagName !== 'TABLE') {
                    group.rows.push(node);
                    continue;
                }
                const row = node.parentElement.closest('[data-height-group]');
                if (!group.rows.includes(row)) throw new Error('Missing parent row for grouped table');
                group.tables.push({ node, row });
            }
        }
        return [...groups.values()];
    }

    static #size(groups) {
        // Measure before writing, so a row in one group cannot inflate another.
        const sizes = groups.map(({rows}) => Math.max(...rows.map(row => row.offsetHeight)));
        groups.forEach(({rows}, index) => {
            for (const row of rows) row.style.height = sizes[index] + 'px';
        });
        for (const {rows, tables} of groups) {
            if (!tables.length) continue;
            const common = rows[0].offsetHeight;
            for (const {node, row} of tables) {
                let height = common;
                if (node.classList.contains('gl-balance')) height = rows[0].offsetHeight;
                if (node.classList.contains('gl-fill')) height = row.offsetHeight || common;
                node.style.height = height + 'px';
            }
        }
    }

    static align(view) {
        const panels = view.panels;
        if (!this.#layouts.has(panels)) {
            const groups = this.#groups(panels);
            if (!groups.length) return;
            this.#size(groups);
            // Collect shared minimums while all rows participate in the layout.
            // This happens synchronously, before the first paint.
            const hidden = panels.filter(panel => panel.hidden);
            const minimums = new Map();
            try {
                for (const panel of hidden) panel.hidden = false;
                for (const {rows, tables} of groups) {
                    if (tables.some(({node}) => node.classList.contains('gl-fill'))) continue;
                    const height = Math.max(...rows.map(row => row.offsetHeight));
                    for (const row of rows) minimums.set(row, height + 'px');
                }
            } finally {
                for (const panel of hidden) panel.hidden = true;
            }
            // Always restore the initial measurements when changing tabs. Without
            // this baseline, table borders would accumulate on every visit.
            const initial = new Map();
            for (const {rows, tables} of groups) {
                for (const row of rows) initial.set(row, row.style.height);
                for (const {node} of tables) initial.set(node, node.style.height);
            }
            this.#layouts.set(panels, {groups, initial, minimums, index: view.index});
            return;
        }
        const {groups, initial, minimums, index} = this.#layouts.get(panels);
        for (const [node, height] of initial) node.style.height = height;
        if (view.index === index) return;
        for (const [row, height] of minimums) row.style.height = height;
        if (view.index === -1) {
            // In the combined view resolve local fill heights before balancing
            // the corresponding rows across all visits.
            for (const {tables} of groups) {
                for (const {node, row} of tables) {
                    if (node.classList.contains('gl-fill')) node.style.height = row.offsetHeight + 'px';
                }
            }
        }
        this.#size(groups);
    }
}
