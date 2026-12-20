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
/** Offline conformance test for inert installed layouts, including alternate history layouts. */
const { chromium } = require('playwright');
const { createHash } = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {projectGeometry, guideVariants, guideContext, iconPath, loadStyles, applySyntheticRow} = require('./lib/native-form-browser-checks.cjs');
const runtime = path.resolve(__dirname, '../src/main/webapp/js/native-forms');

function packages(roots) {
    const result = new Map();
    for (const root of roots) {
        for (const entry of fs.readdirSync(root, {withFileTypes: true})) {
            if (!entry.isDirectory() || entry.name === '.git') continue;
            const dir = path.join(root, entry.name);
            const manifest = JSON.parse(fs.readFileSync(path.join(dir, 'manifest.json')));
            assert.equal(manifest.id, entry.name);
            assert(!result.has(entry.name), 'Duplicate package');
            const layouts = [];
            const pictures = {};
            const assets = new Map();
            for (const [name, hash] of Object.entries(manifest.sha256)) {
                assert(/^(LICENSE\.md|form\.json|assets\/[A-Za-z0-9][A-Za-z0-9_.-]*\.(json|png|pdf))$/.test(name));
                const file = path.join(dir, name);
                assert(fs.lstatSync(file).isFile());
                const bytes = fs.readFileSync(file);
                assert.equal(createHash('sha256').update(bytes).digest('hex'), hash, file);
                if (name.endsWith('.png')) pictures[name] = 'data:image/png;base64,' + bytes.toString('base64');
                if (name.endsWith('.png')) assets.set(name, pictures[name]);
                if (!name.endsWith('.json')) continue;
                const doc = JSON.parse(bytes);
                assets.set(name, doc);
                if (doc.fields && doc.pages && doc.profile) layouts.push({name, doc});
            }
            assert(layouts.some(layout => layout.name === 'form.json' && layout.doc.id === manifest.id));
            const variants = guideVariants(assets, manifest);
            assert.equal(layouts.length, variants.size, 'Unexpected form layout');
            const screens = layouts.map(({name, doc}) => {
                const variant = variants.get(name);
                assert(variant, 'Missing layout declaration');
                const {context, banner, specialized} = layoutContext(variant, pictures);
                return {name, doc, context, banner, specialized};
            });
            result.set(entry.name, {layouts: screens, pictures});
        }
    }
    assert(result.size, 'Supply one or more installed package directories');
    return result;
}

function layoutContext(assets, pictures) {
    const geometry = projectGeometry(assets);
    const guide = geometry && ['links', 'spread'].includes(geometry.navigation.mode);
    const context = guide ? guideContext(geometry, assets) : {};
    context.scoring = assets.get('assets/scoring.json');
    context.layout = assets.get('assets/presentation.json')?.layout;
    let banner;
    if (geometry) {
        const workflow = assets.get('assets/workflow.json');
        banner = pictures[workflow?.banner];
        if (workflow?.banner) assert(banner, 'Missing approved banner');
        context.geometry = geometry;
        if (['single', 'pager', 'variant', 'routed'].includes(geometry.navigation.mode)) {
            applySyntheticRow(context, workflow, geometry.navigation);
            if (geometry.navigation.mode === 'variant') {
                context.pageNumber = 1;
                if (workflow.savedDetails) context.savedDetails = Object.fromEntries(workflow.savedDetails.map(k => [k, '']));
                if (geometry.navigation.consultationLabel) context.consultationUrl = '/consult';
            }
        }
        if (['rows', 'pager', 'routed'].includes(geometry.navigation.mode)) {
            assert.equal(workflow.pages.length, geometry.pages.length);
            context.pageNumber = 1;
            context.pageUrls = workflow.pages.map((_, index) => '/page/' + (index + 1));
        }
    }
    const workflow = assets.get('assets/workflow.json');
    const specialized = workflow?.controller ? workflow : undefined;
    if (specialized) {
        const screen = assets.get('assets/screen.json');
        const definition = assets.get('form.json');
        context.accessibleNames = Object.fromEntries(Object.entries(screen?.accessibleNames ?? {}).map(
            ([key, paths]) => [key, paths.map(pointer => pointer.split('/').slice(1).reduce(
                (node, name) => node[name], definition)).join(' ')]));
        context.textCounters = screen?.textCounters;
    }
    return {context, banner, specialized};
}

async function run() {
    const args = process.argv.slice(2);
    const preview = args[0] === '--preview' ? args.splice(0, 2)[1] : undefined;
    if (preview !== undefined) fs.mkdirSync(preview, {recursive: true});
    assert(args.length, 'Provide at least one package root');
    const inputs = packages(args);
    assert(inputs.size, 'No native forms found');
    const browser = await chromium.launch(process.env.CHROMIUM ? {executablePath: process.env.CHROMIUM} : {});
    try {
        const page = await browser.newPage({offline: true, viewport: {width: 1280, height: 960}});
        const errors = [];
        page.on('pageerror', error => errors.push(error.message));
        let composed = false;
        await page.route('**/*', async route => {
            const file = composed && iconPath(route.request());
            if (file) return route.fulfill({path: file});
            errors.push('External request');
            return route.abort();
        });
        await page.setContent('<!doctype html><html lang="en"><head><base href="http://fixture.invalid/form/"></head>' +
            '<body><div id="brand"></div><nav id="pages"></nav><aside id="warnings"></aside><main id="sheet"></main></body></html>');
        await loadStyles(page, [...inputs.values()].some(input => input.layouts.some(layout => layout.context.geometry)));
        for (const file of ['definition.js', 'view.js', 'geometry.js', 'navigation.js'])
            await page.addScriptTag({path: path.join(runtime, file)});
        for (const [id, {layouts, pictures}] of inputs) {
            for (const {name, doc, context, banner, specialized} of layouts) {
                try {
                    if (specialized && name === 'form.json') {
                        const checks = await checkSpecialized(browser, {definition: doc, context, record: {},
                            images: pictures, banner}, specialized, {preview});
                        console.log(JSON.stringify({id, name, pages: checks.length, fields: Object.keys(doc.fields).length,
                            readOnly: false}));
                        continue;
                    }
                    composed = Boolean(context.geometry);
                    const exercise = settings => page.evaluate(async ({definition, images, context, banner}) => {
                        // A paged renderer moves the navigation into its own toolbar.
                        // Restore the outer host before loading another installed form.
                        const sheet = document.getElementById('sheet');
                        const tabs = document.getElementById('pages');
                        sheet.before(tabs);
                        tabs.className = 'nav';
                        sheet.className = '';
                        const model = {...Definition.load(definition), images, banner,
                            context: {name: 'Synthetic case', age: '2', ...context}};
                        const actions = [], routes = [];
                        const view = new FormView(model, {
                            action(name) { actions.push(name); },
                            navigate(number) { routes.push(number); },
                            step(delta) { view.select(view.index + delta); },
                            reset(keys) {
                                if (!model.resets.has(keys)) throw new Error('Unknown reset');
                                for (const key of keys) view.inputs.get(key).checked = false;
                            }
                        });
                        // The full host screen test covers clinical validation. Here exercise the
                        // actual navigation controls and the single moving action bar in both modes.
                        function verifySteps() {
                            if (!tabs.hidden || !view.previous || !view.next) throw new Error('Missing step controls');
                            const last = view.panels.length - 1;
                            function check(index) {
                                if (view.index !== index || view.panels.some((p, i) => p.hidden !== (i !== index)) ||
                                    view.previous.hidden !== (index === 0) || view.next.hidden !== (index === last)) {
                                    throw new Error('Incorrect step navigation');
                                }
                                if (context.layout.stepTable && !view.panels[index].contains(view.next)) {
                                    throw new Error('Step controls on another sheet');
                                }
                            }
                            view.select(0);
                            check(0);
                            for (let i = 1; i <= last; i++) {
                                view.next.click();
                                check(i);
                            }
                            for (let i = last - 1; i >= 0; i--) {
                                view.previous.click();
                                check(i);
                            }
                        }
                        const values = Object.create(null);
                        const chosen = new Set();
                        for (const [key, field] of model.fields) {
                            if (model.context.choiceLists?.[key]) {
                                values[key] = model.context.choiceLists[key].at(-1).code;
                                continue;
                            }
                            switch (field.type) {
                                case 'select': values[key] = field.options.at(-1)[0]; break;
                                case 'radio':
                                case 'checkbox':
                                    values[key] = !field.group || !chosen.has(field.group);
                                    chosen.add(field.group);
                                    break;
                                default: values[key] = field.valueType === 'decimal' ? '12.0' : 'A<&"é';
                            }
                        }
                        for (const readOnly of [true, false]) {
                            view.build(readOnly);
                            view.refresh(values);
                            view.warnings([], new Set());
                            if (view.inputs.size !== model.fields.size) throw new Error('Lost input');
                            for (const [key, node] of view.inputs) {
                                if (view.read(key) !== values[key]) throw new Error('Round trip ' + key);
                                if (!node.isConnected || (readOnly && !node.disabled)) throw new Error('State ' + key);
                            }
                            for (let index = 0; index < view.panels.length; index++) {
                                view.select(index);
                                if (view.panels[index].hidden) throw new Error('Panel navigation');
                            }
                            if (context.geometry) {
                                const nav = context.geometry.navigation;
                                const expected = definition.actions.filter(name =>
                                    (!context.growth || name !== 'browserPrint') &&
                                    (!view.readOnly || !['save', 'saveExit'].includes(name)));
                                const bars = sheet.querySelectorAll('.native-actions');
                                if (['links', 'spread'].includes(nav.mode)) {
                                    for (const name of nav.secondary ?? []) {
                                        if (name === 'printAll' && readOnly && !context.fullReportUrl) continue;
                                        expected.push(name);
                                    }
                                }
                                const groups = ['tabs', 'links', 'spread', 'routed'].includes(nav.mode) ? view.panels.length * 2 :
                                    (['single', 'pager', 'variant'].includes(nav.mode) && nav.actionPosition === 'both' ? 2 : 1);
                                if (bars.length !== groups)
                                    throw new Error('Missing action group');
                                for (const bar of bars) {
                                    actions.length = 0;
                                    for (const button of bar.querySelectorAll('[data-action]')) {
                                        const gated = nav.mode === 'routed' && nav.dirtyOnly &&
                                            ['save', 'saveExit'].includes(button.dataset.action);
                                        if (gated && !button.disabled) throw new Error('Ungated routed save');
                                        if (gated) button.disabled = false;
                                        button.click();
                                        if (gated) button.disabled = true;
                                    }
                                    if (JSON.stringify(actions) !== JSON.stringify(expected)) throw new Error('Wrong form actions');
                                }
                                if (nav.mode === 'spread') {
                                    view.select(-1);
                                    if (view.panels.some(panel => panel.hidden || !panel.querySelector('.guide-banner')
                                            || panel.querySelector('.guide-pages'))) throw new Error('Invalid combined guide');
                                }
                                if (nav.mode === 'links') {
                                    for (const [i, panel] of view.panels.entries()) {
                                        const expected = view.panels.map((_, index) => index + 1).filter(n => n !== i + 1);
                                        const menus = panel.querySelectorAll('.guide-pages');
                                        if (menus.length !== 2) throw new Error('Missing page menu');
                                        for (const menu of menus) {
                                            routes.length = 0;
                                            for (const button of menu.querySelectorAll('button')) button.click();
                                            if (JSON.stringify(routes) !== JSON.stringify(expected)) throw new Error('Wrong guide route');
                                        }
                                    }
                                }
                                routes.length = 0;
                                for (const [index, tab] of view.tabs.entries()) {
                                    if (nav.mode === 'variant') {
                                        if (tab.isConnected) throw new Error('Unexpected variant navigation');
                                        continue;
                                    }
                                    tab.click();
                                    if (['rows', 'pager', 'links', 'routed'].includes(nav.mode)) {
                                        if (routes[index] !== index + 1) throw new Error('Wrong route');
                                    } else if (view.index !== (index === view.panels.length ? -1 : index))
                                        throw new Error('Wrong tab');
                                }
                            }
                            if (context.layout?.sequential) verifySteps();
                            else view.select(-1);
                            await Promise.all([...document.images].map(image => image.decode()));
                            if (!view.readOnly) {
                                for (const [button, keys] of view.resets) {
                                    button.click();
                                    if (keys.some(key => view.read(key))) throw new Error('Reset failed');
                                }
                                view.refresh(values);
                            }
                            view.beforePrint();
                            view.afterPrint();
                        }
                        window.previewForm = view;
                        return {pages: view.panels.length, fields: view.inputs.size, readOnly: view.readOnly};
                    }, {definition: doc, images: pictures, banner: composed ? banner : undefined, context: settings});
                    // Retain the plain fallback round trip as well as the installed presentation.
                    if (!composed && context.layout) await exercise({scoring: context.scoring});
                    const result = await exercise(context);
                    if (preview && name === 'form.json') {
                        // Separate empty review screens from round-trip assertions and clinical evidence.
                        // These are layout previews with no chart endpoints or write access.
                        assert(/^[a-z0-9][a-z0-9-]*$/.test(id));
                        for (let number = 1; number <= result.pages; number++) {
                            await page.evaluate(async index => {
                                const view = window.previewForm;
                                view.refresh(Object.create(null));
                                view.select(index);
                                await document.fonts.ready;
                                window.scrollTo(0, 0);
                            }, number - 1);
                            const suffix = number === 1 ? '' : '--p' + number;
                            const file = path.join(preview, id + suffix + '.png');
                            const bytes = await page.screenshot({fullPage: true, animations: 'disabled'});
                            fs.writeFileSync(file, bytes, {flag: 'wx'});
                        }
                    }
                    console.log(JSON.stringify({id, name, ...result}));
                } catch (error) {
                    errors.push(id + '/' + name + ' ' + error.message.slice(0, 240));
                }
            }
        }
        assert.deepEqual(errors, []);
    } finally {
        await browser.close();
    }
}
if (require.main === module) run().catch(error => { console.error(error); process.exitCode = 1; });
module.exports = {packages};
