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

/**
 * Assemble host-owned navigation and actions around the clinical layout.
 * A package can order known pages and name their controls. It cannot declare
 * URLs, change authorization, or register new actions.
 */
class NativeNavigation {
    static build(view, sheet, tabs, spec) {
        const brand = document.getElementById('brand');
        if (!tabs || !spec || !view.model.definition.actions || !view.panels.length) {
            throw new Error('Incomplete form navigation');
        }
        if (brand) {
            brand.replaceChildren();
            brand.hidden = true;
        }
        tabs.classList.toggle('native-tabs', spec.mode === 'tabs');
        tabs.classList.toggle('native-rows', spec.mode === 'rows');
        sheet.classList.toggle('with-tabs', spec.mode === 'tabs');
        sheet.classList.toggle('with-rows', spec.mode === 'rows');
        if ((view.panels.length === 1) !== (spec.mode === 'single')) throw new Error('Invalid form page count');
        if (spec.mode === 'routed') {
            const {pageNumber, pageUrls} = view.model.context;
            if (!Number.isInteger(pageNumber) || pageNumber < 1 || pageNumber > view.panels.length ||
                    pageUrls?.length !== view.panels.length || spec.surface !== 'lavender' ||
                    typeof spec.dirtyOnly !== 'boolean' || view.model.definition.profile !== 'simple')
                throw new Error('Invalid routed record');
            tabs.hidden = true;
            sheet.dataset.surface = spec.surface;
            sheet.classList.add('routed-record');
            sheet.classList.toggle('bold-inputs', spec.boldInputs);
            sheet.classList.toggle('edge', pageNumber > 1);
        } else if (spec.mode === 'variant') NativeNavigation.variant(view, sheet, tabs, spec);
        else if (spec.mode === 'pager') NativeNavigation.pager(view, sheet, tabs, spec);
        else if (spec.mode === 'links' || spec.mode === 'spread') NativeNavigation.guideLinks(view, sheet, tabs, spec);
        else if (spec.mode === 'single') NativeNavigation.single(view, sheet, tabs, spec);
        else if (spec.mode === 'tabs') NativeNavigation.tabStrip(view, spec);
        else if (spec.mode === 'rows') NativeNavigation.linkRows(view, sheet, tabs, spec);
        else throw new Error('Unknown navigation mode');
    }

    /** Host actions flank each routed page, with optional graphs in the middle. */
    static guideLinks(view, sheet, tabs, spec) {
        const context = view.model.context;
        const graphs = context.graphs ?? [];
        const spread = spec.mode === 'spread';
        if (spread) {
            if (!view.model.banner || context.pageNumber || context.pageUrls || spec.labels ||
                    graphs.length !== (spec.graphLinks?.length ?? 0) ||
                    graphs.some((graph, index) => graph.label !== spec.graphLinks[index]))
                throw new Error('Invalid combined guide');
        } else if (spec.labels?.length !== view.panels.length || context.pageUrls?.length !== view.panels.length ||
                !Number.isSafeInteger(context.pageNumber) || graphs.length !== (spec.graphLinks?.length ?? 0) ||
                graphs.some((graph, index) => graph.label !== spec.graphLinks[index])) {
            throw new Error('Inconsistent guide links');
        }
        sheet.classList.add('guide-links');
        sheet.classList.toggle('guide-spread', spread);
        tabs.hidden = true;
        function guideFooter(page, side) {
            const footer = view.footer(view.model.definition.actions);
            for (const extra of spec.secondary ?? []) {
                if (extra === 'printAll' && view.readOnly && !context.fullReportUrl) continue;
                const labels = {about: 'About', printAll: 'Print All'};
                if (!Object.hasOwn(labels, extra)) throw new Error('Unknown guide action');
                const button = makeButton(labels[extra], null, () => view.events.action(extra), 'native-button');
                button.dataset.action = extra;
                footer.append(button);
            }
            for (const [index, button] of Array.from(footer.children).entries()) {
                const label = spec.actionLabels?.find(item =>
                    item.page === page + 1 && item.side === side && item.key === button.dataset.action);
                if (label && label.text.trim() === button.textContent) {
                    button.textContent = label.text;
                    button.style.whiteSpace = 'pre';
                }
                if (index && !label?.joined) button.before(' ');
            }
            return footer;
        }
        function addGraphs(row, page, side) {
            const middle = row.insertCell();
            middle.className = 'guide-graphs';
            if (spec.graphSides?.[page]?.includes(side) && (!context.graphRequiresRecord || context.showGraphs)) {
                for (const [index, graph] of graphs.entries()) {
                    if (index) middle.append(element('br'));
                    middle.append(makeButton(graph.label, null, () => view.events.report(graph.urlKey), 'guide-link'));
                }
            }
        }
        function addPageLinks(row, page) {
            const links = row.insertCell();
            links.className = 'guide-pages';
            for (const [index, label] of spec.labels.entries()) {
                if (index) links.append('\u00a0|\u00a0 ');
                if (index === page) {
                    const active = element('span', null, NativeNavigation.label(label));
                    active.setAttribute('aria-current', 'page');
                    links.append(active);
                } else {
                    const button = makeButton(NativeNavigation.label(label), null,
                        () => view.events.navigate(index + 1), 'guide-link');
                    button.setAttribute('aria-controls', view.panels[index].id);
                    links.append(button);
                }
            }
        }
        const controls = (page, side) => {
            const table = element('table', 'guide-actions');
            table.setAttribute('role', 'presentation');
            const row = table.insertRow();
            const actions = row.insertCell();
            actions.className = 'guide-buttons';
            actions.append(guideFooter(page, side));
            addGraphs(row, page, side);
            if (!spread) addPageLinks(row, page);
            return table;
        };
        for (const [page, panel] of view.panels.entries()) {
            const trailing = panel.childNodes.length - spec.trailingNodes;
            if (!Number.isSafeInteger(trailing) || trailing < 0) throw new Error('Invalid guide footer');
            panel.insertBefore(controls(page, 'bottom'), panel.childNodes[trailing] ?? null);
            panel.prepend(controls(page, 'top'));
            if (spread) {
                const strip = element('div', 'guide-banner');
                const banner = view.image(view.model.banner, view.model.definition.title, 'native-banner');
                banner.width = Number(spec.bannerWidth);
                banner.height = Number(spec.bannerHeight);
                banner.title = spec.bannerTitle;
                strip.append(banner);
                panel.prepend(strip);
            }
        }
    }

    // A routed record keeps a single page active. Both command bars use
    // the same host navigation event so edits are protected on every route.
    // The host resolves one branch. There is no general tab switch to the other examination.
    static variant(view, sheet, tabs, spec) {
        const {pageNumber, pageUrls, plannerUrl, consultationUrl, alternateUrl, variantWarning} = view.model.context;
        const pages = view.geometry.layout.pages;
        if (pages.length !== 2 || ![1, 2].includes(pageNumber) || pageUrls !== undefined ||
                spec.surface !== 'straw' || spec.calendar !== 'text' || !plannerUrl || Boolean(pages[pageNumber - 1].savedPrint) !== Boolean(view.model.context.savedDetails) ||
                Boolean(alternateUrl) !== Boolean(variantWarning) || (consultationUrl && !spec.consultationLabel))
            throw new Error('Invalid examination selection');
        const current = pages[pageNumber - 1];
        const anchors = view.panels[pageNumber - 1].querySelectorAll('.variant-footer');
        if (anchors.length !== 1) throw new Error('Missing examination controls');
        tabs.hidden = true;
        tabs.replaceChildren();
        sheet.dataset.surface = spec.surface;
        const bar = top => {
            const group = view.footer(view.model.definition.actions);
            if (top && current.savedPrint)
                group.append(makeButton(NativeNavigation.label(current.savedPrint.label), null,
                    view.events.savedPrint, 'native-button'));
            if (top && spec.consultationLabel && !view.readOnly) {
                const button = makeButton(NativeNavigation.label(spec.consultationLabel), null,
                    view.events.consult, 'native-button consultation');
                if (!consultationUrl) {
                    button.disabled = true;
                    button.title = 'Consultation unavailable';
                }
                group.append(button);
            }
            group.append(makeButton(NativeNavigation.label(spec.plannerLabel), null, view.events.planner, 'planner'));
            return group;
        };
        anchors[0].replaceWith(bar(false));
        sheet.prepend(bar(true));
        if (variantWarning) {
            const warning = element('div', 'alert alert-warning', variantWarning + ' ');
            warning.setAttribute('role', 'alert');
            warning.append(makeButton('Review other examination', null,
                () => view.events.navigate(3 - pageNumber), 'btn btn-link d-print-none'));
            sheet.prepend(warning);
        }
    }

    static pager(view, sheet, tabs, spec) {
        const {pageNumber, pageUrls} = view.model.context;
        const count = view.panels.length;
        if (!Number.isInteger(pageNumber) || pageNumber < 1 || pageNumber > count ||
                pageUrls?.length !== count || view.model.definition.profile !== 'simple' ||
                !Array.isArray(spec.labels) || spec.labels.length !== count ||
                !Array.isArray(spec.trailingLines) || spec.trailingLines.length !== count ||
                spec.trailingLines.some(n => !Number.isInteger(n) || n < 0 || n > 16) ||
                !['top', 'both'].includes(spec.actionPosition) || !['lavender', 'catalogue'].includes(spec.surface))
            throw new Error('Invalid record navigation');
        tabs.hidden = true;
        if (typeof spec.inset !== 'boolean') throw new Error('Invalid page inset');
        sheet.classList.toggle('record-inset', spec.inset);
        sheet.dataset.pageCount = String(count);
        sheet.dataset.surface = spec.surface;
        sheet.style.paddingBottom = spec.trailingLines[pageNumber - 1] + 'lh';
        function pageLink(i, label, current) {
            const title = NativeNavigation.label(label.title);
            const item = current ? element('span', null, title) : element('a', 'record-link', title);
            if (current) item.setAttribute('aria-current', 'page');
            else {
                const path = pageUrls[i];
                if (typeof path !== 'string' || !path.startsWith('/') ||
                        path.startsWith('//') || /[\\\s]/.test(path))
                    throw new Error('Invalid record page route');
                item.href = path;
                item.setAttribute('aria-controls', view.panels[i].id);
                item.addEventListener('click', event => {
                    event.preventDefault();
                    view.events.navigate(i + 1);
                });
            }
            if (label.detail !== undefined) item.append(' ', element('small', null, NativeNavigation.label(label.detail)));
            return item;
        }
        function appendCatalogueLink(nav, item, current, i) {
            const separator = ' \u00a0|\u00a0 ';
            if (current) {
                if (i) item.prepend(separator);
                if (i + 1 < count) item.append(separator);
            } else if (i && pageNumber !== i) nav.append(separator);
            nav.append(item);
        }
        function appendLink(nav, item, current, i, catalogue) {
            if (catalogue) return appendCatalogueLink(nav, item, current, i);
            if (count === 2) {
                if (i) nav.append(' | ');
                nav.append(item);
            } else {
                if (i || !current) nav.append(' ');
                nav.append(item, ' |');
            }
        }
        const actions = () => {
            const bar = view.footer(view.model.definition.actions);
            const nav = element('nav', 'record-pages');
            nav.setAttribute('aria-label', 'Form pages');
            const catalogue = spec.surface === 'catalogue';
            if (!catalogue) nav.append(element('b', null, NativeNavigation.label(spec.label)));
            for (const [i, label] of spec.labels.entries()) {
                const current = pageNumber === i + 1;
                appendLink(nav, pageLink(i, label, current), current, i, catalogue);
            }
            nav.normalize();
            bar.append(nav);
            return bar;
        };
        sheet.prepend(actions());
        if (spec.actionPosition === 'both') sheet.append(actions());
    }

    static single(view, sheet, tabs, spec) {
        const planner = Object.hasOwn(spec, 'plannerLabel');
        const review = Object.hasOwn(spec, 'reviewPrompt');
        if (review) NativeNavigation.label(spec.reviewPrompt);
        const trailing = Object.hasOwn(spec, 'trailingLines');
        if (trailing && (!Number.isInteger(spec.trailingLines) || spec.trailingLines < 1 || spec.trailingLines > 16))
            throw new Error('Invalid trailing lines');
        if (planner !== Object.hasOwn(view.model.context, 'plannerUrl')) throw new Error('Unbound planner');
        if (view.model.definition.profile !== 'simple' || view.model.context.pageNumber !== undefined ||
                !['paper', 'compact', 'shaded', 'plain', 'blue', 'linen', 'peach', 'cream', 'lavender', 'letter', 'ruled', 'slate', 'observations'].includes(spec.surface) ||
                !['top', 'bottom', 'both'].includes(spec.actionPosition) ||
                !['left', 'center'].includes(spec.actionAlign) ||
                Object.keys(spec).length !== 4 + Number(planner) + Number(review) + Number(trailing) + Number(Object.hasOwn(spec, 'actionField'))) {
            throw new Error('Invalid single-page navigation');
        }
        tabs.hidden = true;
        sheet.dataset.surface = spec.surface;
        sheet.dataset.actionAlign = spec.actionAlign;
        const actions = () => {
            const bar = view.footer(view.model.definition.actions);
            if (planner) {
                const label = NativeNavigation.label(spec.plannerLabel);
                bar.append(makeButton(label, null, () => view.events.planner(), 'planner'));
            }
            return bar;
        };
        if (spec.actionPosition !== 'bottom') {
            const top = actions();
            if (Object.hasOwn(spec, 'actionField')) {
                const control = view.inputs.get(spec.actionField);
                if (!(control instanceof HTMLSelectElement)) throw new Error('Expected a toolbar selection');
                top.append(control);
            }
            sheet.prepend(top);
        }
        if (spec.actionPosition !== 'top') sheet.append(actions());
        if (trailing) sheet.style.paddingBottom = spec.trailingLines + 'lh';
    }

    static label(text) {
        if (typeof text !== 'string' || !text.trim() || text.length > 128) {
            throw new Error('Invalid navigation label');
        }
        return text;
    }

    static tabStrip(view, spec) {
        if (view.model.context.pageNumber !== undefined || view.tabs.length !== view.panels.length + 1 ||
                !Number.isSafeInteger(spec.trailingNodes) || spec.trailingNodes < 0 ||
                spec.trailingNodes > 64 || Object.keys(spec).length !== (Object.hasOwn(spec, 'bannerWidth') ? 4 : 3) ||
                (Object.hasOwn(spec, 'bannerWidth') && (!view.model.banner || typeof spec.bannerWidth !== 'string' ||
                    !/^(?:[1-9]\d?|100)%$/.test(spec.bannerWidth)))) {
            throw new Error('Invalid tab strip');
        }
        const actions = view.model.definition.actions;
        const all = view.tabs.at(-1);
        all.textContent = NativeNavigation.label(spec.allLabel);
        all.setAttribute('aria-controls', view.panels.map(panel => panel.id).join(' '));
        view.panels.forEach(panel => {
            if (spec.trailingNodes > panel.childNodes.length) throw new Error('Invalid footer position');
            const last = panel.childNodes[panel.childNodes.length - spec.trailingNodes] ?? null;
            panel.insertBefore(view.footer(actions), last);
            panel.prepend(view.footer(actions));
            if (view.model.banner) {
                const banner = view.image(view.model.banner, view.model.definition.title, 'native-banner');
                if (spec.bannerWidth) banner.style.width = spec.bannerWidth;
                panel.prepend(banner);
            }
        });
        // Preserve the familiar single tab stop and arrow-key page selection.
        view.tabs.forEach((tab, i) => tab.addEventListener('keydown', event => {
            const count = view.tabs.length;
            let next;
            switch (event.key) {
                case 'Home': next = 0; break;
                case 'End': next = count - 1; break;
                case 'ArrowLeft': case 'ArrowUp': next = (i + count - 1) % count; break;
                case 'ArrowRight': case 'ArrowDown': next = (i + 1) % count; break;
                default: return;
            }
            event.preventDefault();
            view.tabs[next].focus();
            view.tabs[next].click();
        }));
    }

    static linkRows(view, sheet, tabs, spec) {
        const count = view.tabs.length;
        if (!view.model.context.pageNumber || count !== view.panels.length ||
                !Array.isArray(spec.rows) || !spec.rows.length || spec.rows.length > count ||
                !Array.isArray(spec.labels) || spec.labels.length !== count || Object.keys(spec).length !== 4) {
            throw new Error('Invalid navigation rows');
        }
        const used = new Set();
        const grid = element('table', 'native-command-grid');
        grid.setAttribute('role', 'presentation');
        const body = grid.createTBody();
        for (const pages of spec.rows) {
            if (!Array.isArray(pages) || !pages.length || pages.length > count) {
                throw new Error('Invalid navigation row');
            }
            const row = body.insertRow();
            if (!used.size) {
                const commands = row.insertCell();
                commands.rowSpan = spec.rows.length;
                commands.className = 'native-command-cell';
                const footer = view.footer(view.model.definition.actions);
                for (const action of Array.from(footer.children).slice(1)) action.before(' ');
                commands.append(footer);
                const heading = row.insertCell();
                heading.rowSpan = spec.rows.length;
                heading.className = 'native-link-heading';
                heading.append(element('b', null, NativeNavigation.label(spec.label)));
            }
            const links = row.insertCell();
            links.className = 'native-link-cell';
            pages.forEach((page, i) => {
                if (!Number.isSafeInteger(page) || page < 1 || page > count || used.has(page)) {
                    throw new Error('Invalid navigation destination');
                }
                used.add(page);
                const tab = view.tabs[page - 1];
                tab.textContent = NativeNavigation.label(spec.labels[page - 1]);
                if (i) links.append(' | ');
                links.append(tab);
            });
        }
        if (used.size !== count) throw new Error('Incomplete navigation destinations');
        tabs.replaceChildren(grid);
        sheet.prepend(tabs);
    }

    static select(view, index) {
        if (view.model.context.geometry.navigation.mode !== 'tabs') return;
        const active = index === -1 ? view.panels.length : index;
        view.tabs.forEach((tab, i) => { tab.tabIndex = i === active ? 0 : -1; });
    }
}
