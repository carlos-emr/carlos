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
        if (spec.mode === 'single') NativeNavigation.single(view, sheet, tabs, spec);
        else if (spec.mode === 'tabs') NativeNavigation.tabStrip(view, spec);
        else if (spec.mode === 'rows') NativeNavigation.linkRows(view, sheet, tabs, spec);
        else throw new Error('Unknown navigation mode');
    }

    static single(view, sheet, tabs, spec) {
        const planner = Object.hasOwn(spec, 'plannerLabel');
        const review = Object.hasOwn(spec, 'reviewPrompt');
        if (review) NativeNavigation.label(spec.reviewPrompt);
        if (planner !== Object.hasOwn(view.model.context, 'plannerUrl')) throw new Error('Unbound planner');
        if (view.model.definition.profile !== 'simple' || view.model.context.pageNumber !== undefined ||
                !['paper', 'compact', 'shaded', 'plain', 'blue', 'linen', 'cream', 'lavender', 'letter'].includes(spec.surface) ||
                !['top', 'bottom', 'both'].includes(spec.actionPosition) ||
                !['left', 'center'].includes(spec.actionAlign) || Object.keys(spec).length !== 4 + Number(planner) + Number(review)) {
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
        if (spec.actionPosition !== 'bottom') sheet.prepend(actions());
        if (spec.actionPosition !== 'top') sheet.append(actions());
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
                    !/^(?:[1-9][0-9]?|100)%$/.test(spec.bannerWidth)))) {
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
