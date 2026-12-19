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

// Pass one or more package directories. Exercise the installed browser scripts
// against synthetic authorized contexts without accessing clinical data or a
// live server. The expected components come from the package, never from the DOM.
const assert = require('node:assert/strict');
const {readFileSync, lstatSync} = require('node:fs');
const {join} = require('node:path');
const {createHash} = require('node:crypto');
const {launchBrowser} = require('./lib/playwright-harness');
const {mount} = require('./lib/native-form-browser-checks.cjs');
const Definition = require('../src/main/webapp/js/native-forms/definition.js');

function load(dir) {
    const manifest = JSON.parse(readFileSync(join(dir, 'manifest.json')));
    const assets = new Map();
    for (const [name, digest] of Object.entries(manifest.sha256)) {
        assert(/^(LICENSE\.md|form\.json|assets\/[A-Za-z0-9][A-Za-z0-9_.-]*\.(json|png|pdf))$/.test(name));
        assert(lstatSync(join(dir, name)).isFile());
        const bytes = readFileSync(join(dir, name));
        assert.equal(createHash('sha256').update(bytes).digest('hex'), digest, name);
        if (name.endsWith('.json')) assets.set(name, JSON.parse(bytes));
        else if (name.endsWith('.png')) assets.set(name, 'data:image/png;base64,' + bytes.toString('base64'));
        else assets.set(name, true);
    }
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
    const images = Object.fromEntries([...model.imageKeys].map(key => [key, assets.get(key)]));
    const context = {
        sparse: Boolean(paged || workflow?.newRecord), demographicNo: 42, appointmentNo: 7,
        birthDate: '2020-02-29', today: '2026-03-01', measurementsUrl: '/measurement',
        layout: assets.get('assets/presentation.json')?.layout ?? {},
        completionActions: workflow?.completionActions,
        aboutUrl: workflow?.about, graphs: workflow?.graphs, toCentimetres: workflow?.toCentimetres
    };
    if (assets.has('assets/scoring.json')) context.scoring = assets.get('assets/scoring.json');
    if (assets.has('assets/rules.json')) context.rules = assets.get('assets/rules.json');
    if (workflow?.referenceNotes) {
        assert(assets.has(workflow.referenceNotes), 'Missing approved notes');
        context.notesUrl = '/notes';
    }
    if (workflow?.banner) assert(assets.has(workflow.banner), 'Missing approved banner');
    for (const graph of context.graphs ?? []) context[graph.urlKey] = '/report';
    const opening = {definition, context, record: {}, images, readOnly: false, banner: assets.get(workflow?.banner)};
    if (!paged) return [opening];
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
    const nodes = [];
    function visit(node) {
        if (typeof node === 'string') return;
        nodes.push(node);
        node.items?.forEach(visit);
    }
    definition.pages[index].items.forEach(visit);
    const result = await page.evaluate(({index, expected, context}) => {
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
        for (const node of root.querySelectorAll('[id]')) {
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
            if (!node || !root.contains(node)) {
                errors.push('Missing ' + key);
                continue;
            }
            const rendered = node.closest('.static-text') ?? node;
            if (!rendered.getClientRects().length || getComputedStyle(rendered).visibility === 'hidden') errors.push('Hidden ' + key);
            if ((context.sparse ? node.dataset.binding : node.name) !== key) errors.push('Wrong binding ' + key);
            const kind = node.tagName === 'INPUT' ? node.type : node.localName;
            if (kind !== field.type && !(field.readOnly && kind === 'hidden' && rendered !== node)) errors.push('Type ' + key);
            if (!node.getAttribute('aria-label')) errors.push('Missing accessible label ' + key);
            if (field.readOnly && !node.readOnly) errors.push('Editable protected field ' + key);
            if (!field.readOnly && !window.listens(node, field.type === 'radio' ? 'click' : 'input')) errors.push('No edit handler ' + key);
            if (field.enter && !window.listens(node, 'keydown')) errors.push('No keyboard handler ' + key);
            if ((shortcuts.has(key) || field.doubleClick || field.measurement) && !window.listens(node, 'dblclick'))
                errors.push('No shortcut ' + key);
            if (field.options && node.options.length !== field.options.length) errors.push('Missing options ' + key);
        }
        for (const node of document.querySelectorAll('#sheet button, #pages button')) {
            if (node.type !== 'button' || !window.listens(node, 'click')) errors.push('Missing action handler');
            if (!node.getAttribute('aria-label') && !node.textContent.trim()) errors.push('Unlabelled button');
        }
        if (root.querySelector('script, style, iframe, embed, object, [onclick], [onload], [onerror]')) errors.push('Executable markup');
        const all = selector => Array.from(root.querySelectorAll(selector));
        return {
            errors, text: root.textContent,
            bulk: all('.native-bulk').map(n => n.textContent),
            choices: all('.native-multi').map(n => n.textContent),
            shortcuts: Array.from(shortcuts).filter(k => fields.has(k)).length,
            controls: all('[id^="item-"]').length,
            mirrors: all('[id^="mirror-"]').length, assets: all('img.form-asset').length,
            resets: all('.group-reset').length, scores: all('.calculate').map(n => n.dataset.target),
            dates: all('.date-tool').map(n => n.dataset.target), notes: all('[data-reference="notes"]').length,
            measurements: all('[data-measurement]').map(n => n.dataset.measurement),
            imports: all('[data-import]').map(n => n.dataset.import),
            actions: Array.from(document.querySelectorAll('.native-actions:first-of-type [data-action]'), n => n.dataset.action),
            reports: Array.from(document.querySelectorAll('.native-actions:first-of-type .reports button'), n => n.textContent)
        };
    }, {index, expected, context});
    assert.deepEqual(result.errors, []);
    assert.doesNotMatch(result.text, artifact, 'Orphan markup or script fragment on page ' + (index + 1));
    assert.equal(result.controls, expected.length);
    for (const [property, kind] of [['mirrors', 'mirror'], ['assets', 'image'], ['resets', 'reset']])
        assert.equal(result[property], nodes.filter(n => n.kind === kind).length, property);
    assert.deepEqual(result.bulk.sort(), (context.bulkChoices ?? []).map(choice => choice.label).sort());
    assert.deepEqual(result.choices, context.multiSelect ? [context.multiSelect.label] : []);
    assert.deepEqual(result.scores, nodes.filter(n => n.kind === 'calculate').map(n => n.target));
    const icons = nodes.filter(n => n.kind === 'icon' && n.target);
    const extra = (context.dateKeys ?? []).filter(key => !icons.some(n => n.target === key && n.icon === 'calendar'));
    assert.deepEqual(result.dates.sort(), [...icons.map(n => n.target), ...extra].sort());
    assert.equal(result.notes, nodes.filter(n => n.notes).length);
    if (result.notes) assert(context.notesUrl);
    assert.deepEqual(result.measurements, nodes.filter(n => n.kind === 'caption' && n.target).map(n => n.target));
    assert.deepEqual(result.imports.sort(), Object.entries(context.imports ?? {}).flatMap(([k, values]) => values.map(() => k)).sort());
    assert.deepEqual(result.actions, definition.actions);
    assert.deepEqual(result.reports, (context.graphs ?? []).map(graph => graph.label));
    return {page: index + 1, controls: result.controls, dates: result.dates.length, imports: result.imports.length,
        shortcuts: result.shortcuts, calculations: context.calculations?.length ?? 0, scores: result.scores.length,
        dependencies: context.dependencies?.length ?? 0, bulk: result.bulk.length, choices: result.choices.length,
        measurements: result.measurements.length, notes: result.notes, actions: result.actions.length};
}

async function run(dirs) {
    assert(dirs.length, 'Pass one or more installed native package directories');
    for (const bad of ['type="text/javascript">', '<script>', '<% request', '<fmt:message />', '${key}', 'onclick="call()"'])
        assert.match(bad, artifact);
    assert.doesNotMatch('A < 4 mm or > 12 mm', artifact);
    const browser = await launchBrowser({chromePath: process.env.CHROME_PATH});
    try {
        for (const dir of dirs) {
            const screens = load(dir);
            const {definition} = screens[0];
            const checks = [];
            for (const data of screens) {
                const {page, close} = await mount(browser, data, {audit: true});
                try {
                    for (let index = 0; index < definition.pages.length; index++) {
                        if (data.context.pageNumber && data.context.pageNumber !== index + 1) continue;
                        if (!data.context.pageNumber && index > 0) {
                            if (data.context.layout.sequential) await page.locator('[data-step="next"]').click();
                            else await page.locator('#pages button').nth(index).click();
                        }
                        checks.push(await inspect(page, index, data));
                    }
                } finally {
                    await close();
                }
            }
            assert.equal(checks.reduce((n, info) => n + info.controls, 0), Object.keys(definition.fields).length);
            console.log(JSON.stringify({id: definition.id, checks}));
        }
    } finally {
        await browser.close();
    }
}
run(process.argv.slice(2)).catch(error => {console.error(error); process.exitCode = 1;});
