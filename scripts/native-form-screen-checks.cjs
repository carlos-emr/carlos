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
const {checkSpecialized} = require('./lib/native-specialized-browser-checks.cjs');

// Pass one or more package directories. Exercise the installed browser scripts
// against synthetic authorized contexts without accessing clinical data or a
// live server. The expected components come from the package, never from the DOM.
const assert = require('node:assert/strict');
const {readFileSync, lstatSync} = require('node:fs');
const {join} = require('node:path');
const {createHash} = require('node:crypto');
const {launchBrowser} = require('./lib/playwright-harness');
const {mount, guideVariants, guideContext, projectGeometry, hostChoices, syntheticRowDetails} = require('./lib/native-form-browser-checks.cjs');
const Definition = require('../src/main/webapp/js/native-forms/definition.js');

// Mirror NativeScreenSpecification.project on the display supplied to this test.
// A package can refer only to text nodes, never fields, arbitrary JSON or record data.
const displayText = /^\/pages\/(?:0|[1-9][0-9]{0,4})(?:\/items\/(?:0|[1-9][0-9]{0,4})){1,48}$/;
const object = value => value !== null && typeof value === 'object' && !Array.isArray(value);
function projectScreen(screen, display) {
    if (screen === undefined) return {};
    assert(object(screen) && Object.keys(screen).length === 3 && screen.format === 1 &&
        object(screen.accessibleNames) && object(screen.textCounters) &&
        object(display?.fields) && Array.isArray(display.pages), 'Malformed native screen specification');
    const count = Object.keys(display.fields).length;
    assert(count <= 10000 && Object.keys(screen.accessibleNames).length <= count &&
        Object.keys(screen.textCounters).length <= count, 'Too many screen bindings');
    const names = Object.entries(screen.accessibleNames).map(([key, parts]) => {
        assert(Object.hasOwn(display.fields, key) && object(display.fields[key]), 'Unknown accessible name field ' + key);
        assert(Array.isArray(parts) && parts.length > 0 && parts.length <= 16 &&
            new Set(parts).size === parts.length, 'Invalid accessible name parts for ' + key);
        const name = parts.map(path => {
            assert(typeof path === 'string' && displayText.test(path), 'Invalid accessible name path for ' + key);
            const value = path.split('/').slice(1).reduce((node, part) => node?.[part], display);
            assert(typeof value === 'string' && value.length <= 2048, 'Missing display text for ' + key);
            const text = value.replace(/\p{White_Space}+/gu, ' ').replace(/^[ \u001c-\u001f]+|[ \u001c-\u001f]+$/gu, '');
            assert(text && !/\p{Cc}/u.test(text), 'Invalid accessible name text for ' + key);
            return text;
        }).join(' ');
        assert(name.length <= 2048, 'Accessible name too long for ' + key);
        return [key, name];
    });
    const counters = Object.entries(screen.textCounters).map(([key, limits]) => {
        assert(Object.hasOwn(display.fields, key) && display.fields[key]?.type === 'textarea' &&
            object(limits) && Object.keys(limits).length === 2, 'Invalid text counter binding for ' + key);
        const {characters, lines} = limits;
        assert(Number.isSafeInteger(characters) && characters >= 1 && characters <= 65535 &&
            Number.isSafeInteger(lines) && lines >= 1 && lines <= 1024, 'Invalid text counter limits for ' + key);
        return [key, {characters, lines}];
    });
    const context = {};
    if (names.length) context.accessibleNames = Object.fromEntries(names);
    if (counters.length) context.textCounters = Object.fromEntries(counters);
    return context;
}

function components(page) {
    const nodes = [];
    function visit(node) {
        if (typeof node === 'string') return;
        nodes.push(node);
        node.items?.forEach(visit);
    }
    page.items.forEach(visit);
    return nodes;
}

function load(dir) {
    const manifest = JSON.parse(readFileSync(join(dir, 'manifest.json')));
    const assets = new Map();
    for (const [name, digest] of Object.entries(manifest.sha256)) {
        assert(/^(LICENSE\.md|form\.json|assets\/[A-Za-z0-9][A-Za-z0-9_.-]*\.(json|png|pdf))$/.test(name));
        assert(lstatSync(join(dir, name)).isFile());
        const bytes = readFileSync(join(dir, name));
        assert.equal(createHash('sha256').update(bytes).digest('hex'), digest, name);
        if (name === 'assets/screen.json') {
            // Jackson requires integer tokens. Check the token too on runtimes exposing JSON.parse source.
            assets.set(name, JSON.parse(bytes, (_key, value, token) => {
                if (typeof value === 'number' && token?.source)
                    assert(/^[0-9]+$/.test(token.source), 'Expected integer screen parameter');
                return value;
            }));
        } else if (name.endsWith('.json')) assets.set(name, JSON.parse(bytes));
        else if (name.endsWith('.png')) assets.set(name, 'data:image/png;base64,' + bytes.toString('base64'));
        else assets.set(name, true);
    }
    return [...guideVariants(assets).values()].map(variant => screensForLayout(manifest, variant));
}

function screensForLayout(manifest, assets) {
    const definition = assets.get('form.json');
    const model = Definition.load(definition);
    assert.equal(definition.id, manifest.id);
    const workflow = assets.get('assets/workflow.json');
    const paged = workflow?.pages?.every(page => Array.isArray(page.controls));
    const expected = new Map();
    if (paged) {
        assert.equal(definition.pages.length, workflow.pages.length);
        for (const [index, page] of workflow.pages.entries()) {
            assert.deepEqual(page.unresolvedLabels ?? [], [], 'Unresolved page labels');
            for (const binding of page.controls) {
                assert(!expected.has(binding.key), 'Duplicate workflow binding ' + binding.key);
                expected.set(binding.key, {type: binding.type, page: index + 1});
            }
        }
        assert.equal(expected.size, model.fields.size, 'Control inventory size mismatch');
        for (const [key, field] of expected) {
            assert.equal(model.fields.get(key)?.type, field.type, key);
            assert.equal(model.fields.get(key).page, field.page, key);
        }
    }
    const geometry = projectGeometry(assets);
    const keys = new Set(model.imageKeys);
    if (geometry) {
        assert.equal(geometry.pages.length, definition.pages.length);
        if (geometry.navigation.mode === 'links') {
            assert.equal(geometry.navigation.labels.length, geometry.pages.length);
        } else if (geometry.navigation.mode === 'spread') {
            assert.equal(geometry.navigation.labels, undefined);
            assert(geometry.pages.length > 1);
        } else if (['pager', 'variant', 'routed'].includes(geometry.navigation.mode)) {
            assert.equal(definition.profile, 'simple');
            assert.equal(workflow.pages.length, geometry.pages.length);
            assert(geometry.pages.length > 1);
        } else assert.equal(geometry.navigation.mode, geometry.pages.length === 1 ? 'single' : paged ? 'rows' : 'tabs');
        for (const node of geometry.pages.flatMap(components)) if (node.kind === 'image') keys.add(node.asset);
    }
    const images = Object.fromEntries([...keys].map(key => {
        assert(key.endsWith('.png') && assets.has(key), 'Missing form image ' + key);
        return [key, assets.get(key)];
    }));
    const context = {
        sparse: Boolean(paged || workflow?.newRecord), demographicNo: 42, appointmentNo: 7,
        birthDate: '2020-02-29', today: '2026-03-01', measurementsUrl: '/measurement',
        geometry, layout: assets.get('assets/presentation.json')?.layout ?? {},
        ...projectScreen(assets.get('assets/screen.json'), definition),
        completionActions: workflow?.completionActions,
        aboutUrl: workflow?.about, graphs: workflow?.graphs, toCentimetres: workflow?.toCentimetres,
        ...(['links', 'spread'].includes(geometry?.navigation.mode) ? guideContext(geometry, assets) : {})
    };
    if (['single', 'pager', 'variant', 'routed'].includes(geometry?.navigation.mode)) {
        context.rowDetails = syntheticRowDetails;
        if (workflow.observations) Object.assign(context, {observations: workflow.observations,
            orderUrl: '/form/order', referenceUrl: '/form/reference'});
        if (workflow.growth) context.growth = {...workflow.growth, sex: 'F', birthDate: '2020/02/29'};
        if (geometry.navigation.actionField) {
            assert.equal(workflow.order?.directory, true);
            context.choiceLists = hostChoices(geometry.navigation.actionField);
        }
        if (workflow.catalogues) context.catalogues = workflow.catalogues;
        if (workflow.timing) {
            context.timing = workflow.timing;
            context.clinicTimeZone = 'America/Vancouver';
        }
        if (workflow.labRows) context.labRows = workflow.labRows;
        if (workflow.syncTargets) context.syncTargets = workflow.syncTargets;
        if (workflow.syncTargetsByPage) context.syncTargetsByPage = workflow.syncTargetsByPage;
        if (workflow.scores) context.scores = workflow.scores;
        if (workflow.secondaryProvider) {
            context.secondaryProvider = workflow.secondaryProvider;
            context.secondaryProviderUrl = '/provider?nativeProvider=1&demographic_no=42&fieldname=' + workflow.secondaryProvider;
        }
        if (workflow.providerTarget) {
            context.providerTarget = workflow.providerTarget;
            context.providerLookupUrl = '/provider?nativeProvider=1&demographic_no=42&fieldname=' + workflow.providerTarget;
        }
        if (geometry.navigation.plannerLabel) context.plannerUrl = '/planner';
        if (geometry.pages.flatMap(components).some(node => node.referral)) context.referralUrl = '/referral';
        context.sparse = true;
        if (definition.actions.includes('browserPrint')) {
            const features = assets.get('assets/capabilities.json').requires;
            context.reportAction = workflow.catalogues ? 'catalogue' : features.includes('save-and-print') ? 'printall' :
                features.includes('browser-print') ? 'browser' : 'preview';
        }
    }
    if (!paged && (workflow?.ranges?.length || workflow?.calculations?.length || workflow?.guide || workflow?.stepLabels)) {
        const {ranges, calculations, guide, stepLabels} = workflow;
        context.rehab = {ranges, calculations, guide, stepLabels};
    }
    if (assets.has('assets/scoring.json')) context.scoring = assets.get('assets/scoring.json');
    if (assets.has('assets/rules.json')) context.rules = assets.get('assets/rules.json');
    if (workflow?.referenceNotes) {
        assert(assets.has(workflow.referenceNotes), 'Missing approved notes');
        context.notesUrl = '/notes';
    }
    if (workflow?.banner) assert(assets.has(workflow.banner), 'Missing approved banner');
    for (const graph of context.graphs ?? []) context[graph.urlKey] = '/report';
    const opening = {definition, context, record: {}, images, readOnly: false, banner: assets.get(workflow?.banner)};
    if (workflow?.controller) return [{...opening, specialized: workflow}];
    for (const [field, entries] of Object.entries(context.choiceLists ?? {})) opening.record[field] = entries[0].code;
    if (geometry?.navigation.mode === 'links') {
        return geometry.pages.map((_, i) => ({...opening, context: {...context, pageNumber: i + 1}}));
    }
    if (geometry?.navigation.mode === 'variant') {
        if (geometry.navigation.consultationLabel) context.consultationUrl = '/consult';
        return workflow.pages.map((_, i) => ({...opening, context: {...context, pageNumber: i + 1,
            savedDetails: geometry.pages[i].savedPrint ? Object.fromEntries(workflow.savedDetails.map(k => [k, ''])) : undefined}}));
    }
    if (['pager', 'routed'].includes(geometry?.navigation.mode)) {
        const pageUrls = workflow.pages.map((_, i) => '/screen/' + (i + 1));
        return workflow.pages.map((_, i) => ({...opening, context: {...context, pageNumber: i + 1, pageUrls}}));
    }
    if (!paged) {
        if (geometry) context.bulkChoices = (workflow.pages ?? []).flatMap(page => page.bulkChoices ?? []);
        return [opening];
    }
    return workflow.pages.map((screen, index) => {
        const imports = Object.fromEntries(Object.entries(screen.imports ?? {}).map(([key, options]) =>
            [key, options.map(button => button.code ? {label: button.label, note: 'Synthetic'} : button)]));
        return {...opening, context: {...context,
            pageNumber: index + 1, pageUrls: workflow.pages.map((_, i) => '/screen/' + i), pageLabels: workflow.pageLabels,
            printUrl: '/report', printPages: true, printDialog: {...workflow.printDialog,
                submitMethod: 'print', pageKeys: workflow.pages.map((_, i) => 'page' + i)},
            exclusiveGroups: screen.exclusiveGroups, copyFields: screen.copyFields, measurements: screen.measurements,
            dateKeys: screen.controls.filter(binding => definition.fields[binding.key].valueType === 'date').map(item => item.key),
            dependentFields: screen.dependentFields, imports, importUrl: '/imports', toKilograms: screen.toKilograms,
            dependencies: screen.dependencies, calculations: screen.calculations, bulkChoices: screen.bulkChoices, multiSelect: screen.multiSelect
        }};
    });
}

// Deliberately reject visible orphan fragments from escaped JSP/HTML and
// unexpanded templates. Clinical comparisons like "weight < 10" remain valid.
const artifact = /<%|%>|\$\{|<\/?(?:[a-z]+:|script\b|style\b|iframe\b|input\b|textarea\b|option\b|select\b|button\b|form\b|div\b|span\b|table\b|tr\b|td\b|br\b)|\btype\s*=\s*["'](?:text\/javascript|application\/javascript)|\bon(?:click|change|blur|focus|keyup|keydown)\s*=|javascript:/i;
async function inspect(page, index, data) {
    const {definition, context} = data;
    const expected = Object.entries(definition.fields).filter(([, field]) => field.page === index + 1);
    const original = components(definition.pages[index]);
    const bulkChoices = (context.bulkChoices ?? []).filter(choice => definition.fields[choice.keys[0]].page === index + 1);
    const nodes = context.geometry ? components(context.geometry.pages[index]) : original;
    const assets = nodes.filter(n => n.kind === 'image').map(n => data.images[n.asset]);
    if (context.geometry) {
        // Check against the independent workflow and original template, not just
        // the same geometry that is being rendered.
        assert.deepEqual(nodes.filter(n => n.kind === 'field').map(n => n.key).sort(), expected.map(([key]) => key).sort());
        for (const kind of ['reset', 'calculate']) {
            assert.equal(nodes.filter(n => n.kind === kind).length, original.filter(n => n.kind === kind).length, kind);
        }
        // Some guides redirect a notes caption to a distinct approved reference.
        // Other templates store historical URLs as plain text. For those screens
        // verify notes here and every geometry link against the rendered DOM below.
        const help = node => node.notes || node.reference;
        const expectedHelp = original.filter(help);
        if (expectedHelp.length > 0) {
            assert.equal(nodes.filter(help).length, expectedHelp.length, 'Missing or extra help caption');
        } else {
            assert.equal(nodes.filter(n => n.notes).length, 0, 'Unexpected guide notes');
        }
        assert.deepEqual(nodes.filter(n => n.kind === 'caption' && n.target).map(n => n.target).sort(),
            original.filter(n => n.kind === 'caption' && n.target).map(n => n.target).sort());
        assert.deepEqual(nodes.filter(n => n.kind === 'bulk').map(n => n.target).sort(),
            bulkChoices.map(choice => choice.keys[0]).sort());
        assert.deepEqual(nodes.filter(n => n.kind === 'multi').map(n => n.target),
            context.multiSelect ? [context.multiSelect.key] : []);
        assert.deepEqual(nodes.filter(n => n.kind === 'imports').map(n => n.target).sort(), Object.keys(context.imports ?? {}).sort());
    }
    const mirrors = nodes.filter(node => node.kind === 'mirror').map(node => node.key);
    const {geometry, ...controls} = context;
    controls.referrals = nodes.filter(node => node.referral).map(node => node.key);
    const result = await page.evaluate(async ({index, expected, context, navigation, pageCount, mirrors, assets, banner}) => {
        const root = document.getElementById('native-page-' + (index + 1));
        const errors = [];
        // The proportional table layout uses a boxless display:contents panel.
        // Require a painted child in that case, then check every control below.
        const visible = node => getComputedStyle(node).visibility === 'visible' &&
            Array.from(node.getClientRects()).some(rect => rect.width > 0 && rect.height > 0);
        if (!root || root.hidden || !(getComputedStyle(root).display === 'contents'
                ? Array.from(root.querySelectorAll('*')).some(visible) : visible(root)))
            throw new Error('Page not visible');
        const fields = new Map(expected);
        const ids = new Set();
        const names = context.accessibleNames ?? {};
        const counters = context.textCounters ?? {};
        const summary = document.querySelectorAll('.native-counter-summary');
        if (summary.length !== (context.textCounters ? 1 : 0) ||
                (summary.length && (!summary[0].hidden || summary[0].getAttribute('role') !== 'status')))
            errors.push('Incorrect initial text counter summary');
        function checkAids(node, key) {
            if (!node) return errors.push('Missing control for ' + key);
            const name = node.getAttribute('aria-label');
            if (!name || (Object.hasOwn(names, key) && name !== names[key])) errors.push('Accessible name ' + node.id);
            const counter = document.getElementById('counter-' + node.id);
            if (!Object.hasOwn(counters, key)) {
                if (counter) errors.push('Unexpected counter ' + node.id);
                return;
            }
            const {characters, lines} = counters[key];
            const description = (node.getAttribute('aria-describedby') ?? '').split(/\s+/);
            if (!counter || !root.contains(counter) || !counter.hidden || !counter.classList.contains('d-print-none') ||
                    !description.includes(counter.id) || !window.listens(node, 'focus') || !window.listens(node, 'blur') ||
                    counter.textContent !== 'Chars left: ' + characters + ' · Lines: 1/' + lines)
                errors.push('Incorrect text counter ' + node.id);
        }
        for (const key of mirrors) checkAids(document.getElementById('mirror-' + (index + 1) + '-' + key), key);
        for (const node of document.querySelectorAll('[id]')) {
            if (ids.has(node.id)) errors.push('Duplicate ' + node.id);
            ids.add(node.id);
        }
        const shortcuts = new Set([...(context.toCentimetres ?? []), ...(context.toKilograms ?? []),
            ...Object.keys(context.measurements ?? {}), ...(context.calculations ?? []).map(rule => rule.target)]);
        for (const key of shortcuts) {
            const input = document.getElementById('item-' + key);
            if (!input || !window.listens(input, 'dblclick')) errors.push('Missing shortcut for ' + key);
        }
        const dependencies = context.dependencies ?? [];
        for (const {target, all, none} of dependencies) {
            const node = document.getElementById('item-' + target);
            const checked = key => document.getElementById('item-' + key).checked;
            const inactive = !all.every(checked) || none.some(checked);
            if (node.disabled !== inactive) errors.push('Incorrect initial dependency ' + target);
        }
        for (const [key, field] of fields) {
            const node = document.getElementById('item-' + key);
            const toolbar = navigation?.actionField === key;
            const parent = toolbar ? document.querySelector('#sheet > .native-actions:first-child') : root;
            if (!node || !parent?.contains(node)) {
                errors.push('Missing ' + key);
                continue;
            }
            const rendered = node.closest('.static-text') ?? node;
            if (!rendered.getClientRects().length || getComputedStyle(rendered).visibility === 'hidden') errors.push('Hidden ' + key);
            if ((context.sparse ? node.dataset.binding : node.name) !== key) errors.push('Wrong binding ' + key);
            const kind = node.tagName === 'INPUT' ? node.type : node.localName;
            const referral = context.referrals.includes(key);
            if (referral && (kind !== 'button' || node.disabled || !node.classList.contains('referral')))
                errors.push('Missing referral lookup ' + key);
            if (toolbar && (field.type !== 'text' || kind !== 'select' ||
                    node.options.length !== context.choiceLists[key].length ||
                    context.choiceLists[key].some(({code, label}, i) =>
                        node.options[i].value !== code || node.options[i].text !== label))) errors.push('Invalid toolbar options');
            if (!referral && !toolbar && kind !== field.type && !(field.readOnly && kind === 'hidden' && rendered !== node)) errors.push('Type ' + key);
            checkAids(node, key);
            if (field.readOnly && !node.readOnly) errors.push('Editable protected field ' + key);
            if (!field.readOnly && !window.listens(node, referral || field.type === 'radio' ? 'click' : 'input')) errors.push('No edit handler ' + key);
            if (field.enter && !window.listens(node, 'keydown')) errors.push('No keyboard handler ' + key);
            if ((shortcuts.has(key) || field.doubleClick || field.measurement) && !window.listens(node, 'dblclick'))
                errors.push('No shortcut ' + key);
            if (field.options && node.options.length !== field.options.length) errors.push('Missing options ' + key);
        }
        if (context.growth) {
            for (const row of context.growth.rows) {
                if (!document.getElementById('item-' + row.date).readOnly) errors.push('Manual row date entry');
                for (const key of [row.age, row.weight, row.height, row.bmi, row.head].filter(Boolean))
                    if (!window.listens(document.getElementById('item-' + key), 'dblclick')) errors.push('No growth shortcut ' + key);
            }
            const selections = Array.from(root.querySelectorAll('.growth-print'), n => n.dataset.selection);
            if (JSON.stringify(selections.sort()) !== JSON.stringify(context.growth.selections.flat().sort()))
                errors.push('Wrong graph selections');
        }
        for (const node of document.querySelectorAll('#sheet button, #pages button')) {
            if (node.type !== 'button' || !window.listens(node, 'click')) errors.push('Missing action handler');
            if (!node.getAttribute('aria-label') && !node.textContent.trim()) errors.push('Unlabelled button');
        }
        if (root.querySelector('script, style, iframe, embed, object, [onclick], [onload], [onerror]')) errors.push('Executable markup');
        const all = selector => Array.from(root.querySelectorAll(selector));
        const spread = navigation?.mode === 'spread';
        const linked = navigation?.mode === 'links' || spread;
        const routed = navigation?.mode === 'routed';
        const actions = navigation?.mode === 'tabs' || linked || routed ? all('.native-actions') :
            Array.from(document.querySelectorAll('.native-actions'));
        if (navigation) {
            const variant = navigation.mode === 'variant';
            const single = navigation.mode === 'single' || variant;
            const pager = navigation.mode === 'pager' || routed;
            if (routed) {
                for (const bar of actions) {
                    const labels = [...bar.querySelectorAll('[data-page-link]:not([data-preview])')];
                    if (new Set(labels.map(n => n.dataset.pageLink)).size !== pageCount - 1 ||
                        !labels.every(n => visible(n) && window.listens(n, 'click'))) errors.push('Missing routed link');
                }
            }
            const bars = routed || linked || navigation.mode === 'tabs' || ((single || pager) && navigation.actionPosition === 'both') ? 2 : 1;
            if (actions.length !== bars || !actions.every(visible))
                errors.push('Missing or hidden form actions');
            if (single && navigation.plannerLabel) {
                for (const bar of actions) {
                    const planner = bar.querySelector('button.planner');
                    if (!planner || planner.textContent !== navigation.plannerLabel ||
                            !visible(planner) || !window.listens(planner, 'click')) errors.push('Unbound planner');
                }
            }
            const links = Array.from(document.querySelectorAll('#pages button.nav-link'));
            if (single && (pageCount !== (variant ? 2 : 1) || links.some(visible))) errors.push('Unexpected page navigation');
            if (linked) {
                const menus = all('.guide-pages');
                if (menus.length !== (spread ? 0 : 2)) errors.push('Wrong page menu count');
                if (spread && (links.some(visible) || !banner ||
                        all('.guide-banner img').filter(img => img.src === banner && visible(img)).length !== 1)) {
                    errors.push('Invalid combined guide banner or links');
                }
                for (const menu of menus) {
                    const controls = Array.from(menu.children);
                    if (controls.length !== pageCount) errors.push('Wrong page link count');
                    for (const [i, item] of controls.entries()) {
                        const selected = item.getAttribute('aria-current') === 'page';
                        if (!visible(item) || item.textContent !== navigation.labels[i] || selected !== (i === index) ||
                            (!selected && item.getAttribute('aria-controls') !== 'native-page-' + (i + 1)))
                            errors.push('Wrong guide page link');
                    }
                }
                const expected = navigation.graphLinks ?? [];
                for (const [i, item] of all('.guide-graphs').entries()) {
                    const labels = Array.from(item.querySelectorAll('button'), button => button.textContent);
                    const active = navigation.graphSides?.[index].includes(i ? 'bottom' : 'top');
                    if (JSON.stringify(labels) !== JSON.stringify(active ? expected : [])) errors.push('Wrong guide graphs');
                }
            }
            if (pager && !routed) {
                for (const bar of actions) {
                    const destinations = bar.querySelectorAll('.record-pages > :is(.record-link, [aria-current=page])');
                    if (destinations.length !== pageCount) errors.push('Wrong record page count');
                    for (const [i, item] of destinations.entries()) {
                        const expected = navigation.labels[i];
                        const title = navigation.surface === 'catalogue' && i === index
                            ? item.textContent.replace(/^\s*\|\s*|\s*\|\s*$/g, '') : item.textContent;
                        if (title !== [expected.title, expected.detail].filter(Boolean).join(' ') || !visible(item))
                            errors.push('Missing record page title');
                        if (i === index ? item.getAttribute('aria-current') !== 'page' :
                                !window.listens(item, 'click') || item.getAttribute('aria-controls') !== 'native-page-' + (i + 1))
                            errors.push('Wrong record page target');
                    }
                }
            }
            if (!single && !pager && !linked && links.some(link => !visible(link))) errors.push('Hidden page link');
            const selected = links.filter(link => link.getAttribute('aria-pressed') === 'true');
            if (!single && !pager && !linked && (selected.length !== 1 || selected[0].getAttribute('aria-controls') !== root.id))
                errors.push('Wrong active page');
            if (navigation.mode === 'rows') {
                const rows = Array.from(document.querySelectorAll('#pages .native-link-cell'), cell =>
                    Array.from(cell.querySelectorAll('button.nav-link'), button => button.getAttribute('aria-controls')));
                const ids = navigation.rows.map(row => row.map(number => 'native-page-' + number));
                if (JSON.stringify(rows) !== JSON.stringify(ids)) errors.push('Wrong page link targets');
                for (const link of links) {
                    const number = Number(link.getAttribute('aria-controls').split('-').at(-1));
                    if (link.textContent !== navigation.labels[number - 1]) errors.push('Wrong page link label');
                }
            } else if (!single && !pager && !linked) {
                if (links.length !== pageCount + 1 || links.at(-1).textContent !== navigation.allLabel)
                    errors.push('Wrong tab count or All label');
                if (banner && all('img.native-banner').filter(img => img.src === banner && visible(img)).length !== 1)
                    errors.push('Missing banner');
            }
            const helpers = new Map();
            for (const {key} of context.observations?.conversions ?? []) helpers.set('conversion:' + key, 'INPUT');
            for (const {key} of context.observations?.pickers ?? []) helpers.set('picker:' + key, 'SELECT');
            for (const node of all('input, select, textarea')) {
                const id = node.dataset.picker ? 'picker:' + node.dataset.picker : 'conversion:' + node.dataset.conversion;
                if (helpers.get(id) === node.tagName && !node.name && !node.dataset.binding &&
                    node.getAttribute('aria-label') && window.listens(node, 'change')) {
                    helpers.delete(id);
                    continue;
                }
                if (!node.id.startsWith('item-') && !node.id.startsWith('mirror-') && (!node.readOnly || node.name))
                    errors.push('Unbound editable control');
            }
            if (helpers.size) errors.push('Missing transient controls');
            for (const node of all('[role="button"]')) {
                if (!window.listens(node, 'click') || !window.listens(node, 'keydown') || node.tabIndex !== 0)
                    errors.push('Unreachable keyboard action');
            }
        }
        const pictures = all('img.form-asset');
        if (pictures.some((img, i) => img.src !== assets[i] || !visible(img))) errors.push('Wrong or hidden form image');
        await Promise.all(all('img').map(image => image.decode()));
        return {
            errors, text: root.textContent,
            bulk: all('.native-bulk').map(n => n.getAttribute('aria-label') || n.textContent),
            choices: all('.native-multi').map(n => n.textContent),
            shortcuts: Array.from(shortcuts).filter(k => fields.has(k)).length,
            controls: all('[id^="item-"]').length + (navigation?.actionField
                ? document.querySelectorAll('#sheet > .native-actions [id^="item-"]').length : 0),
            counters: all('.native-counter').length,
            mirrors: all('[id^="mirror-"]').length, assets: all('img.form-asset').length,
            resets: all('.group-reset').length, scores: all('.calculate').map(n => n.dataset.target),
            suggestions: all('input[list]').map(input => ({
                key: input.id.slice('item-'.length),
                options: Array.from(input.list.options, option => [option.value, option.label])
            })),
            checks: all('img.tick').map(img => new URL(img.src).pathname),
            calendars: all('.date-tool > img[src="../images/cal.gif"]').map(img => img.parentElement.dataset.target)
                .concat(all('button.date-tool.date-label').map(button => button.dataset.target)),
            dateLabels: all('button.date-tool.date-label').map(button => [button.dataset.target, button.textContent]),
            dates: all('.date-tool').map(n => n.dataset.target), notes: all('[data-reference="notes"]').length,
            references: all('.ref-link[role="button"]:not([data-reference]):not([data-measurement])').length,
            measurements: all('[data-measurement]').map(n => n.dataset.measurement),
            imports: all('[data-import]').map(n => n.dataset.import),
            toolbars: actions.map(bar => ({
                actions: Array.from(bar.querySelectorAll('[data-action]'), n => n.dataset.action),
                reports: Array.from(bar.querySelectorAll('.reports button'), n => n.textContent)
            }))
        };
    }, {index, expected, context: controls, navigation: geometry?.navigation, pageCount: definition.pages.length,
        mirrors, assets, banner: data.banner});
    assert.deepEqual(result.errors, []);
    assert.doesNotMatch(result.text, artifact, 'Orphan markup or script fragment on page ' + (index + 1));
    assert.equal(result.controls, expected.length);
    const named = expected.filter(([key]) => Object.hasOwn(context.accessibleNames ?? {}, key));
    const counted = expected.filter(([key]) => Object.hasOwn(context.textCounters ?? {}, key));
    assert.equal(result.counters, counted.length + mirrors.filter(key => Object.hasOwn(context.textCounters ?? {}, key)).length);
    for (const [key, field] of counted) {
        const input = page.locator('[id="item-' + key + '"]');
        if (field.readOnly || await input.isDisabled()) continue;
        const counter = page.locator('[id="counter-item-' + key + '"]');
        const {characters, lines} = context.textCounters[key];
        // A counter that disappears on blur cannot move the target of a pointer
        // action between mousedown and mouseup. Compare page coordinates so that
        // Playwright's automatic scrolling is not treated as a layout change.
        const positions = () => page.locator('#sheet input:visible, #sheet textarea:visible')
            .evaluateAll(nodes => nodes.map(node => {
                const rect = node.getBoundingClientRect();
                return [rect.x + window.scrollX, rect.y + window.scrollY];
            }));
        const stable = context.geometry?.navigation?.mode === 'links' ? await positions() : null;
        await input.fill('A');
        assert(await counter.isVisible(), 'Hidden active counter ' + key);
        if (stable) assert.deepEqual(await positions(), stable, 'Character counter moves clinical fields ' + key);
        assert.equal(await counter.textContent(), 'Chars left: ' + (characters - 1) + ' · Lines: 1/' + lines);
        await input.fill('');
        await input.blur();
        assert(await counter.isHidden(), 'Lingering counter ' + key);
    }
    for (const [property, kind] of [['mirrors', 'mirror'], ['assets', 'image'], ['resets', 'reset']])
        assert.equal(result[property], nodes.filter(n => n.kind === kind).length, property);
    const label = (kind, target, fallback) => nodes.find(n => n.kind === kind && n.target === target)?.value ?? fallback;
    assert.deepEqual(result.bulk.sort(), bulkChoices.map(choice => label('bulk', choice.keys[0], choice.label)).sort());
    const multi = context.multiSelect;
    assert.deepEqual(result.choices, multi ? [label('multi', multi.key, multi.label)] : []);
    assert.deepEqual(result.scores, nodes.filter(n => n.kind === 'calculate').map(n => n.target));
    const icons = original.filter(n => n.kind === 'icon' && n.target);
    const extra = [...(context.timing?.dateTimes ?? []),
        ...(context.dateKeys ?? []).filter(key => !icons.some(n => n.target === key && n.icon === 'calendar'))];
    assert.deepEqual(result.dates.sort(), [...icons.map(n => n.target), ...extra].sort());
    if (context.geometry) {
        if (geometry.navigation.mode === 'single') {
            for (const detail of nodes.filter(node => node.kind === 'display'))
                assert(result.text.includes(context.rowDetails[detail.value]), 'Missing record detail ' + detail.value);
        }
        const lists = nodes.filter(node => node.kind === 'field' && node.suggestions);
        assert.deepEqual(result.suggestions, lists.map(node => ({
            key: node.key,
            options: node.suggestions.map(option => typeof option === 'string'
                ? [option, option] : [option.value, option.label])
        })), 'Suggestion labels and stored values must match the layout');
        assert.deepEqual(result.checks, nodes.filter(n => n.kind === 'icon' && n.icon === 'check').map(n =>
            n.classes?.includes('light') ? '/form/graphics/Checkmark_Lwhite.gif' : '/form/graphics/Checkmark_L.gif'));
        assert.deepEqual(result.calendars.sort(), [...icons.filter(n => n.icon === 'calendar').map(n => n.target), ...extra].sort());
        assert.deepEqual(result.dateLabels, nodes.filter(n => n.kind === 'icon' && n.value).map(n => [n.target, n.value]));
        assert.equal(new Set(result.calendars).size, result.calendars.length, 'Duplicate calendar control');
    }
    assert.equal(result.notes, nodes.filter(n => n.notes).length);
    if (geometry) assert.equal(result.references, nodes.filter(n => n.reference).length);
    if (result.notes) assert(context.notesUrl);
    assert.deepEqual(result.measurements, nodes.filter(n => n.kind === 'caption' && n.target).map(n => n.target));
    assert.deepEqual(result.imports.sort(), Object.entries(context.imports ?? {}).flatMap(([k, values]) => values.map(() => k)).sort());
    assert(result.toolbars.length, 'Missing form actions');
    for (const bar of result.toolbars) {
        const linked = ['links', 'spread'].includes(geometry?.navigation.mode);
        const actions = definition.actions.filter(name => !context.growth || name !== 'browserPrint');
        assert.deepEqual(bar.actions, [...actions, ...(linked ? geometry.navigation.secondary ?? [] : [])]);
        assert.deepEqual(bar.reports, linked ? [] : (context.graphs ?? []).map(graph => graph.label));
    }
    return {page: index + 1, controls: result.controls, accessibleNames: named.length, textCounters: counted.length,
        dates: result.dates.length, imports: result.imports.length,
        shortcuts: result.shortcuts, calculations: context.calculations?.length ?? 0, scores: result.scores.length,
        dependencies: context.dependencies?.length ?? 0, bulk: result.bulk.length, choices: result.choices.length,
        measurements: result.measurements.length, notes: result.notes, actions: result.toolbars[0].actions.length};
}

async function guideSection(page, number) {
    const destination = page.locator('.study-guide [aria-controls="native-page-' + number + '"]');
    if (await destination.isHidden()) await page.locator('.study-guide [aria-expanded]').click();
    await destination.click();
}

async function guideHistoryChecks(browser, data, total) {
    const section = data.context.rehab.guide.sections.find(item => item.pages.includes(total.resultPage));
    assert(section && section.pages.at(-1) === total.resultPage);
    const [key] = total.inputs;
    const other = total.inputs.find(name => name !== key &&
        data.definition.fields[name].group === data.definition.fields[key].group);
    assert(other, 'Missing choice group on the transient score');
    for (const scenario of ['ordinary', 'conflict', 'unrecognized']) {
        const record = {[key]: true, [other]: scenario === 'conflict'};
        const issues = scenario === 'unrecognized' ? {[other]: 'unrecognized'} : {};
        const {page, close} = await mount(browser, {...data, record, issues, readOnly: true});
        try {
            await guideSection(page, section.pages[0]);
            for (const number of section.pages.slice(1)) {
                const next = page.locator('[data-step="next"]');
                if (number === total.resultPage) assert.equal(await next.textContent(), total.label);
                await next.click();
            }
            const result = page.locator('.guide-total');
            assert(await result.isVisible());
            assert.equal(await result.isEditable(), false);
            assert.equal(await result.getAttribute('name'), null);
            assert.equal(await result.inputValue(), scenario === 'ordinary' ? String(total.weights[0]) : '');
            assert.equal(await page.locator('.guide-warning').isVisible(), scenario !== 'ordinary');
        } finally {
            await close();
        }
    }
}

// Exercise the real dispatch and change tracker. A matching action label or
// an unselected group does not prove a secondary action or reset works.
async function verifyGuideActions(browser, data) {
    const {geometry, pageNumber} = data.context;
    const groups = components(geometry.pages[pageNumber - 1]).filter(node => node.kind === 'reset');
    const requests = [];
    const {page, close} = await mount(browser, data, {xhr: route => {
        requests.push(Object.fromEntries(new URLSearchParams(route.request().postData())));
        return route.fulfill({status: 200, contentType: 'application/pdf', body: '%PDF-1.7\nsynthetic\n%%EOF'});
    }});
    try {
        await page.evaluate(({pageNumber, groups}) => {
            window.open = () => null;
            const buttons = document.getElementById('native-page-' + pageNumber).querySelectorAll('.group-reset');
            if (buttons.length !== groups.length) throw new Error('Incomplete reset controls');
            for (const [index, button] of buttons.entries()) {
                const inputs = groups[index].keys.map(key => document.getElementById('item-' + key));
                inputs[0].click();
                if (!inputs[0].checked) throw new Error('Cannot select a resettable answer');
                button.click();
                if (inputs.some(input => input.checked)) throw new Error('Guide reset did not clear its answers');
            }
        }, {pageNumber, groups});
        await page.locator('[data-action="about"]:visible').last().click();
        assert(await page.locator('#introduction').isVisible());
        await page.locator('#introduction').evaluate(dialog => dialog.close());
        await page.locator('[data-action="printAll"]:visible').last().click();
        await page.waitForFunction(() => document.getElementById('status').textContent.includes('PDF ready'));
        assert.equal(requests.length, 1);
        assert.equal(requests[0].submit, 'previewall');
        const patch = JSON.parse(requests[0].nativePatch);
        for (const {keys} of groups) for (const key of keys) assert.equal(patch[key], false, key);
    } finally {
        await close();
    }
}

async function run(dirs) {
    assert(dirs.length, 'Pass one or more installed native package directories');
    for (const bad of ['type="text/javascript">', '<script>', '<% request', '<fmt:message />', '${key}', 'onclick="call()"'])
        assert.match(bad, artifact);
    assert.doesNotMatch('A < 4 mm or > 12 mm', artifact);
    const browser = await launchBrowser({chromePath: process.env.CHROME_PATH});
    try {
        for (const dir of dirs) for (const screens of load(dir)) {
            const {definition} = screens[0];
            if (screens[0].specialized) {
                const checks = await checkSpecialized(browser, screens[0], screens[0].specialized, {artifact});
                console.log(JSON.stringify({id: definition.id, checks}));
                continue;
            }
            const checks = [];
            for (const data of screens) {
                const nav = data.context.geometry?.navigation;
                if (nav?.mode === 'links' && nav.secondary) await verifyGuideActions(browser, data);
                const {page, close} = await mount(browser, data, {audit: true});
                try {
                    for (let index = 0; index < definition.pages.length; index++) {
                        if (data.context.pageNumber && data.context.pageNumber !== index + 1) continue;
                        const guide = data.context.rehab?.guide;
                        if (guide?.aids.some(aid => aid.page === index + 1)) {
                            const [popup] = await Promise.all([page.waitForEvent('popup'),
                                page.locator('[data-aid="' + (index + 1) + '"]').click()]);
                            const images = components(definition.pages[index]).filter(node => node.kind === 'image');
                            const root = popup.locator('#native-page-' + (index + 1));
                            await root.waitFor();
                            assert.equal(await root.locator('input,select,textarea,button').count(), 0);
                            assert.doesNotMatch(await root.textContent(), artifact);
                            const sources = await root.locator('img').evaluateAll(async nodes => {
                                await Promise.all(nodes.map(img => img.decode()));
                                return nodes.map(img => img.src);
                            });
                            assert.deepEqual(sources, images.map(image => data.images[image.asset]));
                            await popup.close();
                            checks.push({page: index + 1, controls: 0, accessibleNames: 0, textCounters: 0, images: images.length});
                            continue;
                        }
                        if (guide?.sections.some(section => section.pages[0] === index + 1)) {
                            await guideSection(page, index + 1);
                        } else if (!data.context.pageNumber && nav?.mode !== 'spread' && index > 0) {
                            if (data.context.layout.sequential) await page.locator('[data-step="next"]').click();
                            else await page.locator('#pages button').nth(index).click();
                        }
                        const labels = data.context.rehab?.stepLabels?.[index];
                        for (const [step, label] of Object.entries(labels ?? {})) {
                            assert.equal(await page.locator('[data-step="' + step + '"]').textContent(), label);
                        }
                        checks.push(await inspect(page, index, data));
                    }
                    if (data.context.geometry?.navigation.mode === 'tabs') {
                        const tabs = page.locator('#pages button.nav-link');
                        await tabs.first().press('End');
                        assert.equal(await tabs.last().getAttribute('aria-pressed'), 'true');
                        assert.equal(await page.locator('.form-grid:visible').count(), definition.pages.length);
                        assert.equal(await page.locator('.form-grid:visible .native-actions:visible').count(), definition.pages.length * 2);
                        await tabs.last().press('ArrowRight');
                        assert.equal(await tabs.first().getAttribute('aria-pressed'), 'true');
                        assert.equal(await page.locator('.form-grid:visible').count(), 1);
                    }
                } finally {
                    await close();
                }
                for (const rule of data.context.rehab?.calculations ?? []) {
                    if (rule.transient) await guideHistoryChecks(browser, data, rule);
                }
            }
            assert.equal(checks.reduce((n, info) => n + info.controls, 0), Object.keys(definition.fields).length);
            for (const aid of ['accessibleNames', 'textCounters'])
                assert.equal(checks.reduce((n, info) => n + info[aid], 0), Object.keys(screens[0].context[aid] ?? {}).length);
            console.log(JSON.stringify({id: definition.id, checks}));
        }
    } finally {
        await browser.close();
    }
}
run(process.argv.slice(2)).catch(error => {console.error(error); process.exitCode = 1;});
