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

// Exercise the actual inert JSP body, pinned scripts and native POST contract
// without patient records, a database, clinical packages or external traffic.
const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const {layoutSources, checkIdentity} = require('../native-form-fhir-schema.cjs');
const root = join(__dirname, '../../src/main/webapp');
const jsp = readFileSync(join(root, 'WEB-INF/jsp/form/structured/native.jsp'), 'utf8');
const fixture = require('../../src/test/resources/io/github/carlos_emr/carlos/form/structured/layout-features.json');
const body = jsp.slice(jsp.indexOf('<body>'), jsp.indexOf('</body>')).replace(/\$\{[^}]+}/g, '');
const pinned = pinnedAssets(jsp);
const scripts = [...pinned.keys()].filter(file => pinned.get(file).script);
const styles = [...pinned.keys()].filter(file => !pinned.get(file).script);
const hostStyles = readFileSync(join(root, 'WEB-INF/jsp/includes/global-head.jspf'), 'utf8');
const bootstrap = hostStyles.match(/href="[^"]*?\}\/(library\/bootstrap\/[^"]+\/bootstrap\.min\.css)"/)?.[1];
const icons = new Set(['/images/clear.png', '/images/cal.gif', '/form/graphics/Checkmark_L.gif', '/form/graphics/Checkmark_Lwhite.gif']);

// Keep the JSP's entire cache-keyed URL for browser matching. Only the local
// filesystem lookup excludes the version, and every loaded file must match SRI.
function pinnedAssets(source) {
    const assets = new Map();
    const tags = /<(?:script\b[^>]*?\bsrc|link\b[^>]*?\bhref)="[^"]*?\}\/([^"]+)"([^>]*)>/g;
    for (const [tag, url, attributes] of source.matchAll(tags)) {
        const script = tag.startsWith('<script');
        if (!script && url === 'images/favicon.ico') continue;
        const parts = /^((?:[\w-]+\/)+[\w.-]+\.(js|css))(?:\?v=[1-9]\d*)?$/.exec(url);
        assert(parts && (parts[2] === 'js') === script && !assets.has(url), 'Invalid clinical asset ' + url);
        const path = join(root, parts[1]);
        const integrity = 'sha384-' + createHash('sha384').update(readFileSync(path)).digest('base64');
        assert.equal(attributes.match(/\sintegrity="([^"]+)"/)?.[1], integrity, 'Stale clinical asset ' + url);
        assets.set(url, {script, path, integrity});
    }
    return assets;
}

// Only the host's fixed pictograms can use a relative URL. Clinical images
// must come from the digest-verified package, never an external HTTP request.
function iconPath(request) {
    const url = new URL(request.url());
    if (url.origin === 'http://fixture.invalid' && icons.has(url.pathname) && !url.search &&
            request.resourceType() === 'image' && request.method() === 'GET') return join(root, url.pathname);
}

async function loadStyles(page, geometry) {
    assert(bootstrap, 'Missing Bootstrap stylesheet in global-head.jspf');
    if (geometry) {
        assert(['geometry', 'navigation'].every(part =>
            styles.includes('css/native-forms/' + part + '.css') && scripts.includes('js/native-forms/' + part + '.js')),
            'Missing composed screen assets in JSP');
    }
    // global-head.jspf loads Bootstrap on every form. Leaving out its visually-hidden rule
    // puts a heading above the study forms and shifts every control.
    await page.addStyleTag({path: join(root, bootstrap)});
    for (const file of styles) await page.addStyleTag({path: pinned.get(file).path});
}

// Mirror the server's equality check before using the FHIR attachment.
// The expected layout and its separately hashed projections must agree.
function projectGeometry(assets) {
    const path = 'assets/geometry.json';
    const questionnaire = assets.get('assets/questionnaire.json');
    if (!questionnaire && !assets.has(path)) return;
    assert.equal(questionnaire?.resourceType, 'Questionnaire');
    const extensions = questionnaire.extension.filter(item =>
        item.url === 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout');
    assert.equal(extensions.length, 1);
    const attachment = extensions[0].valueAttachment;
    assert.equal(attachment.contentType, 'application/json');
    const layout = JSON.parse(Buffer.from(attachment.data, 'base64'));
    assert.equal(layout.format, 1);
    const definition = assets.get('form.json');
    assert.equal(layout.template.id, definition.id, 'Questionnaire layout id');
    assert.equal(layout.template.edition, definition.edition, 'Questionnaire layout edition');
    assert.equal(Object.hasOwn(layout, 'geometry'), assets.has(path), 'Geometry inventory drift');
    if (assets.has(path)) assert.equal(layout.geometry?.format, 1);
    for (const part of ['geometry', 'screen', 'presentation', 'scoring', 'rules']) {
        assert.deepEqual(layout[part], assets.get('assets/' + part + '.json'), 'Questionnaire drift: ' + part);
    }
    return layout.geometry;
}

// A stored numeric route has the primary identity. A historical source can
// have its own identity, such as the approved 2minwalk-o19 edition.
function checkNumericGuide(assets, name, bindings) {
    const workflow = assets.get('assets/workflow.json');
    assert(bindings && assets.get('assets/questionnaire-numeric.json'), 'Missing alternate guide');
    assert.equal(assets.get('assets/geometry.json')?.navigation.mode, 'links');
    assert.equal(bindings.id, assets.get('form.json').id);
    assert.equal(bindings.edition, assets.get('form.json').edition);
    for (const [i] of bindings.pages.entries()) {
        assert.equal(workflow.storedPages[i + 1], name);
        assert.equal(workflow.storedPages['p' + (i + 1)], 'form.json');
    }
}

function guideVariants(assets, manifest) {
    const resources = assets.has('assets/capabilities.json') ||
        [...assets.keys()].some(name => /^assets\/questionnaire.*\.json$/.test(name));
    const sources = layoutSources(assets.get('assets/workflow.json'), assets, resources);
    const variants = new Map();
    const editions = new Set();
    assert.equal(assets.get('form.json').id, manifest.id);
    assert.equal(assets.get('form.json').edition, manifest.edition);
    for (const [name, suffix] of sources) {
        const bindings = assets.get(name);
        if (suffix === '-numeric') checkNumericGuide(assets, name, bindings);
        else {
            const edition = JSON.stringify([bindings.id, bindings.edition]);
            assert(!editions.has(edition), 'Ambiguous historical edition');
            editions.add(edition);
        }
        const variant = new Map(assets);
        variant.set('form.json', bindings);
        if (resources) {
            const resource = assets.get('assets/questionnaire' + suffix + '.json');
            checkIdentity(resource, manifest, suffix);
            variant.set('assets/questionnaire.json', resource);
        }
        // Geometry may be shared. Presentation is specific to the selected layout.
        const geometry = 'assets/geometry' + suffix + '.json';
        if (assets.has(geometry)) variant.set('assets/geometry.json', assets.get(geometry));
        const presentation = 'assets/presentation' + suffix + '.json';
        if (assets.has(presentation)) variant.set('assets/presentation.json', assets.get(presentation));
        else variant.delete('assets/presentation.json');
        variants.set(name, variant);
    }
    return variants;
}

function guideContext(geometry, assets) {
    const {navigation, pages} = geometry;
    const flow = assets.get('assets/workflow.json');
    const spread = navigation.mode === 'spread';
    assert(spread || navigation.mode === 'links');
    if (spread) {
        assert.equal(navigation.labels, undefined);
        assert(assets.has(flow.banner), 'Missing guide banner');
        assert(assets.has(flow.reports), 'Missing guide report');
    } else assert.equal(navigation.labels.length, pages.length);
    assert.equal(assets.get('form.json').pages.length, pages.length);
    const context = {
        geometry, sparse: true,
        ...(spread ? {reportAction: 'preview', graphRequiresRecord: true, showGraphs: true, aboutUrl: 'https://fixture.invalid/about'} :
            {pageNumber: 1, pageUrls: pages.map((_, i) => '/screen/' + (i + 1))}),
        sex: 'Female', graphs: (navigation.graphLinks ?? []).map((label, i) => ({label, urlKey: 'graph' + i + 'Url'})),
        toCentimetres: flow.toCentimetres, toKilograms: flow.toKilograms
    };
    if (spread) assert.deepEqual(navigation.secondary, ['about']);
    else if (navigation.secondary) {
        assert.deepEqual(navigation.secondary, ['printAll', 'about']);
        assert(assets.has(flow.reports), 'Missing print layout');
        context.reportAction = 'preview';
        context.introduction = assets.get(flow.introduction)?.paragraphs;
        assert(context.introduction?.length, 'Missing introduction');
    }
    return context;
}

const png = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
const context = {sparse: true, today: '2024-02-29', birthDate: '2024-01-31', completionActions: []};
const synthetic = () => ({
    definition: structuredClone(fixture), record: {name: 'Example', note: 'Initial', other: null},
    context: {...context}, images: {'assets/scale.png': png}, banner: png, readOnly: false
});

async function mount(browser, payload, {xhr, clock = false, invalid = false, audit = false, dismiss, deliverSubmit = false} = {}) {
    const page = await browser.newPage();
    const errors = [];
    const dialogs = [];
    page.setDefaultTimeout(15000);
    page.on('pageerror', err => errors.push(err.message));
    page.on('dialog', async dialog => {
        dialogs.push(dialog.message());
        if (dismiss?.(dialog.message())) await dialog.dismiss();
        else await dialog.accept();
    });
    await page.route('**/*', async route => {
        if (route.request().url() === 'http://fixture.invalid/form/launch')
            return route.fulfill({contentType: 'text/html', body: '<!doctype html>' + body + '</body>'});
        const file = payload.context.geometry && iconPath(route.request());
        if (file) return route.fulfill({path: file});
        if (xhr && route.request().method() === 'POST') return xhr(route);
        errors.push('Unexpected request ' + route.request().resourceType());
        await route.abort();
    });
    if (clock) await page.clock.install();
    await page.goto('http://fixture.invalid/form/launch');
    await loadStyles(page, payload.context.geometry);
    await page.evaluate(({data, studyID, deliverSubmit}) => {
        document.getElementById('structured-data').dataset.payload = data;
        const form = document.getElementById('native-form');
        form.elements.namedItem('demographic_no').value = '42';
        form.elements.namedItem('form_link').value = 'sample.jsp';
        form.elements.namedItem('formId').value = '99';
        if (studyID !== undefined) form.elements.namedItem('studyID').value = studyID;
        form.elements.namedItem('structuredEditor').value = 'fixture';
        window.posts = [];
        if (deliverSubmit !== true) form.addEventListener('submit', event => {
            event.preventDefault();
            window.posts.push(Object.fromEntries(new FormData(form)));
        });
    }, {data: JSON.stringify(payload), studyID: payload.context.studyID, deliverSubmit});
    if (audit) await page.evaluate(() => {
        // Inspect registrations, not just button text. This is isolated to the offline test document.
        const events = new WeakMap();
        const register = EventTarget.prototype.addEventListener;
        EventTarget.prototype.addEventListener = function (name, listener, options) {
            if (!events.has(this)) events.set(this, new Set());
            if (listener) events.get(this).add(name);
            return register.call(this, name, listener, options);
        };
        window.listens = (node, event) => events.get(node)?.has(event);
    });
    for (const file of scripts) await page.addScriptTag({path: pinned.get(file).path});
    assert.equal(await page.locator('#native-form').evaluate(node => node.inert), invalid,
        'Unexpected startup result: ' + await page.locator('#status').textContent());
    const submit = async (selector = '[data-action="save"]') => {
        const count = await page.evaluate(() => posts.length);
        await page.locator(selector).first().click();
        return page.evaluate(count => posts[count], count);
    };
    const close = async () => {
        assert.deepEqual(errors, []);
        await page.close();
    };
    return {page, dialogs, submit, close};
}

function hostChoices(field) {
    const entries = ['Clinic', 'Provider', 'Program'].map((type, index) => ({
        code: ['-1', '123', 'prog_1'][index], label: type,
        details: {clinicName: type + ' name', clinicAddress: type + ' street',
            clinicCity: type + ' city', clinicPC: type + ' postal'}
    }));
    return {[field]: entries};
}

async function observationChecks(browser) {
    const fields = {};
    for (const name of ['mass', 'dose', 'creatinine', 'estimate']) {
        fields[name] = {page: 1, type: 'text', maxlength: name === 'dose' ? 40 : 5};
    }
    for (const name of ['yes', 'no', 'positive', 'negative', 'mild', 'severe', 'low', 'middle', 'high']) {
        fields[name] = {page: 1, type: 'checkbox'};
    }
    const items = Object.keys(fields).map(key => ({kind: 'field', key}));
    const observations = {
        links: [{label: 'Reference', action: 'reference'}, {label: 'Order', action: 'order'}],
        pickers: [{menu: 'dose', key: 'dose', yes: 'yes', no: 'no'}],
        menus: {dose: {heading: 'Choose', choices: [
            {label: 'A', target: false}, {label: 'B', target: true}, {label: 'Disputed', conflict: 'Other'}]}},
        conversions: [{key: 'mass', unit: 'lb', width: 3, maxLength: 5, tabIndex: 4}],
        priorities: [{levels: [[], ['mild'], ['severe']], outputs: ['low', 'middle', 'high']}],
        opposites: [['positive', 'negative']],
        formats: [{keys: ['creatinine'], format: 'whole'}],
        estimates: [{input: 'creatinine', output: 'estimate', method: 'mdrd-186', unit: 'umol/L'}]
    };
    const payload = {
        definition: {schema: 2, profile: 'simple', id: 'visits', edition: 'legacy', locale: 'en', fields,
            title: 'Observations', license: 'LicenseRef-Clinical-Instrument-Review',
            pages: [{label: 'Visit', items}], actions: ['save', 'saveExit', 'exit', 'browserPrint']},
        context: {...context, observations, clinicTimeZone: 'America/Toronto', reportAction: 'browser',
            orderUrl: '/order', referenceUrl: '/reference', rowDetails: {clientSex: 'M', clientDOB: '2008/12/31'},
            geometry: {format: 1, navigation: {mode: 'single', surface: 'slate', actionAlign: 'left', actionPosition: 'top'},
                pages: [{items: [...items, {kind: 'picker', target: 'dose'}, {kind: 'convert', target: 'mass'}]}]}},
        record: {dose: ' Existing ', yes: true, estimate: '73', creatinine: '156', mass: '95'}, images: {}, readOnly: false
    };
    const {page, dialogs, submit, close} = await mount(browser, payload);
    const input = key => page.locator('#item-' + key);
    const picker = page.locator('[data-picker=dose]');
    const pounds = page.locator('[data-conversion=mass]');
    const change = async (control, value) => {
        await control.fill(value);
        // Commit through the browser. Dispatching a synthetic change here also fires a second
        // change on blur, whose modal validation alert can consume the subsequent save click.
        await control.blur();
    };
    assert.equal(await input('estimate').inputValue(), '73');
    await picker.selectOption('3');
    assert.match(dialogs.at(-1), /Disputed.*Other.*manually/);
    assert.equal(await input('dose').inputValue(), ' Existing ');
    assert(await input('yes').isChecked());
    assert.equal(await picker.inputValue(), '');
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {});
    await picker.selectOption('1');
    assert.equal(await input('dose').inputValue(), 'A');
    assert(await input('no').isChecked() && !await input('yes').isChecked());
    await picker.selectOption('2');
    assert(await input('yes').isChecked() && !await input('no').isChecked());
    await change(pounds, '100');
    assert.equal(await input('mass').inputValue(), '45.4');
    await change(pounds, '1e2');
    assert.match(dialogs.at(-1), /not changed/);
    assert.equal(await input('mass').inputValue(), '45.4');
    await input('positive').check();
    await input('positive').uncheck();
    assert(await input('negative').isChecked());
    for (const [trigger, expected] of [['mild', 'middle'], ['severe', 'high'], ['mild', 'high'], ['severe', 'low']]) {
        await input(trigger).click();
        assert(await input(expected).isChecked());
    }
    await input('middle').check();
    assert(!await input('low').isChecked());
    await input('middle').uncheck();
    assert(!await input('middle').isChecked());
    await page.clock.setFixedTime(new Date('2026-01-01T04:59:59Z'));
    await change(input('creatinine'), '150');
    await change(input('creatinine'), '156');
    assert.equal(await input('estimate').inputValue(), '73');
    const restored = JSON.parse((await submit()).nativePatch);
    assert(!Object.hasOwn(restored, 'creatinine') && !Object.hasOwn(restored, 'estimate'));
    await change(input('estimate'), '62');
    await change(input('creatinine'), '152');
    await change(input('creatinine'), '156');
    assert.equal(await input('estimate').inputValue(), '62');
    const manualUndo = JSON.parse((await submit()).nativePatch);
    assert(!Object.hasOwn(manualUndo, 'creatinine'));
    assert.equal(manualUndo.estimate, '62');
    await change(input('creatinine'), '151');
    assert.equal(await input('estimate').inputValue(), '');
    await page.clock.setFixedTime(new Date('2026-01-01T05:00:00Z'));
    await change(input('creatinine'), '150');
    assert.equal(await input('estimate').inputValue(), '56');
    for (const raw of ['bad', '00', '000', '2', '2x']) {
        await change(input('creatinine'), raw);
        assert.equal(await input('estimate').inputValue(), '56');
        assert.equal(await submit(), undefined);
        assert.match(dialogs.at(-1), /positive creatinine/);
        assert.equal(await input('creatinine').getAttribute('aria-invalid'), 'true');
    }
    assert.equal(await submit('[data-action=saveExit]'), undefined);
    await page.evaluate(() => { window.print = () => { window.printed = true; }; });
    await page.locator('[data-action=browserPrint]').click();
    assert.equal(await page.evaluate(() => Boolean(window.printed)), false);
    await change(input('creatinine'), '');
    assert.equal(await input('estimate').inputValue(), '');
    const results = await page.evaluate(() => {
        const estimate = (value, sex = 'M', dob = '1966/01/02') =>
            NativeObservations.mdrd(value, sex, dob, '2026-07-01');
        return [estimate('150'), estimate('150', 'f'), estimate('50'), estimate('50', 'F'),
            estimate('150', 'M', '1941/01/01'), estimate('150', 'M', '1940/12/31'),
            estimate('00'), estimate(''), estimate('bad'), estimate('150', 'U'), estimate('150', 'F', '1966/02/29')];
    });
    assert.deepEqual(results, ['44', '33', '90', '90', '41', '', '', '', '', '', '']);
    const patch = JSON.parse((await submit()).nativePatch);
    assert.equal(patch.dose, 'B');
    assert.equal(patch.mass, '45.4');
    assert.equal(patch.creatinine, '');
    assert.equal(patch.estimate, '');
    await change(input('estimate'), '37');
    assert.equal(JSON.parse((await submit()).nativePatch).estimate, '37');
    await change(input('creatinine'), '180');
    await change(input('estimate'), '40');
    const manual = JSON.parse((await submit()).nativePatch);
    assert.equal(manual.creatinine, '180');
    assert.equal(manual.estimate, '40');
    assert(Object.keys(patch).every(key => Object.hasOwn(fields, key)));
    await page.evaluate(() => {
        window.links = [];
        window.open = url => { window.links.push(url); return {}; };
        window.print = () => { window.printed = true; };
    });
    for (const link of await page.locator('.observation-link').all()) await link.click();
    assert.deepEqual(await page.evaluate(() => window.links), ['/reference', '/order']);
    await page.locator('[data-action=browserPrint]').click();
    assert(await page.evaluate(() => window.printed));
    await close();
    const imported = await mount(browser, {...payload, record: {...payload.record, creatinine: 'old'}});
    await imported.page.locator('#item-dose').fill('D');
    assert.deepEqual(JSON.parse((await imported.submit()).nativePatch), {dose: 'D'});
    // A keyboard action can precede blur. Never accept the estimate from the previous input.
    await imported.page.locator('#item-creatinine').evaluate(node => {
        node.value = '170';
        node.dispatchEvent(new Event('input', {bubbles: true}));
    });
    assert.equal(await imported.submit(), undefined);
    assert.match(imported.dialogs.at(-1), /Review or clear eGFR/);
    await imported.page.locator('#item-creatinine').fill('old');
    assert.deepEqual(JSON.parse((await imported.submit()).nativePatch), {dose: 'D'});
    assert.equal(await imported.page.locator('#item-estimate').inputValue(), '73');
    await imported.close();
    const historical = await mount(browser, {...payload, readOnly: true});
    for (const selector of ['[data-conversion]', '[data-picker]', '.observation-link:last-child']) {
        assert(await historical.page.locator(selector).isDisabled());
    }
    assert.equal(await historical.page.locator('#item-dose').inputValue(), ' Existing ');
    await historical.close();
    observations.estimates[0].unit = 'mmol/L';
    await (await mount(browser, payload, {invalid: true})).close();
}

async function orderChecks(browser) {
    const fields = {heading: {page: 1, type: 'text'}, test: {page: 1, type: 'checkbox'},
        collection: {page: 1, type: 'text'},
        notes: {page: 1, type: 'textarea'}};
    const items = Object.keys(fields).map(key => ({kind: 'field', key}));
    const choices = hostChoices('heading');
    const details = choices.heading[0].details;
    const data = {
        definition: {
            schema: 2, id: 'order', edition: 'legacy', locale: 'en', profile: 'simple',
            license: 'LicenseRef-Clinical-Instrument-Review', title: 'Order', fields,
            actions: ['save', 'saveExit', 'exit'], pages: [{label: 'Order', items}]
        },
        context: {...context, initialPatchKeys: ['test', 'notes'], launchWarnings: ['Review <alias>'],
            rowDetails: details, choiceLists: choices,
            yearFirstDates: {fields: ['collection'], minYear: 1900, maxYear: 3100},
            geometry: {format: 1,
                navigation: {mode: 'single', surface: 'ruled', actionField: 'heading', actionPosition: 'both', actionAlign: 'left'},
                pages: [{items: [...Object.keys(details).map(value => ({kind: 'display', value})), ...items]}]}},
        record: {heading: '-1', test: true, notes: '  Keep this\nLine 2  '}, images: {}, readOnly: false
    };
    const {page, submit, close} = await mount(browser, data);
    const selection = page.locator('#sheet > .native-actions:first-child select[data-binding=heading]');
    assert.equal(await selection.inputValue(), '-1');
    assert.equal(await page.locator('#sheet select').count(), 1);
    assert.equal(await page.locator('#warnings p').textContent(), 'Review <alias>');
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {test: true, notes: data.record.notes});
    await page.locator('#item-test').uncheck();
    for (const {code, details} of choices.heading.slice(1)) {
        await selection.selectOption(code);
        const text = await page.locator('#native-page-1').textContent();
        for (const value of Object.values(details)) assert(text.includes(value));
    }
    const patch = JSON.parse((await submit('#sheet > .native-actions:last-child [data-action=save]')).nativePatch);
    assert.deepEqual(patch, {test: false, notes: data.record.notes, heading: 'prog_1'});
    const collection = page.locator('#item-collection');
    for (const invalid of ['2026-02-29', '2024-02/29', '29/02/2024', '1899/1/1', '3101-01-01']) {
        await collection.fill(invalid);
        assert.equal(await submit(), undefined);
        assert.equal(await collection.getAttribute('aria-invalid'), 'true');
    }
    for (const valid of ['2024-02-29', '2024/2/29', '']) {
        await collection.fill(valid);
        assert.equal(JSON.parse((await submit()).nativePatch).collection, valid);
    }
    await close();

    const old = structuredClone(data);
    old.context.initialPatchKeys = [];
    old.record.heading = 'former';
    old.readOnly = true;
    const reopened = await mount(browser, old);
    assert(await reopened.page.locator('#item-heading').isDisabled());
    assert.equal(await reopened.page.locator('#item-heading').inputValue(), 'former');
    await reopened.close();
    data.context.yearFirstDates.fields = ['test'];
    await (await mount(browser, data, {invalid: true})).close();
}

async function annualChecks(browser) {
    const fields = {}, panels = [], pages = [];
    for (const page of [1, 2]) {
        const date = 'date' + page, notes = 'notes' + page;
        fields[date] = {page, type: 'text', valueType: 'date', dateFormat: 'yyyy/mm/dd'};
        fields[notes] = {page, type: 'textarea'};
        const items = [date, notes].map(key => ({kind: 'field', key}));
        panels.push({label: 'Exam ' + page, items});
        pages.push({items: [...items, {kind: 'planner', value: 'Checklist'}, {kind: 'footer'}]});
    }
    pages[0].savedPrint = {label: 'Print Page', items: ['date1', 'notes1', 'legacy'].map(key =>
        ({kind: 'saved', key, flag: false}))};
    const payload = {
        definition: {schema: 2, id: 'exam', edition: 'legacy', locale: 'en', profile: 'simple',
            title: 'Annual review', license: 'LicenseRef-Clinical-Instrument-Review', fields,
            pages: panels, actions: ['save', 'saveExit', 'exit', 'browserPrint']},
        context: {...context, pageNumber: 1, reportAction: 'browser', savedDetails: {legacy: 'Extra Ω'},
            variantWarning: 'Additional answers exist.', alternateUrl: '/alternate', plannerUrl: '/planner',
            geometry: {format: 1, navigation: {mode: 'variant', surface: 'straw', calendar: 'text',
                plannerLabel: 'Planner', actionPosition: 'both'}, pages}},
        record: {date1: '', notes1: 'First\nSecond', notes2: 'Other branch'}, images: {}, readOnly: false
    };
    const {page, dialogs, submit, close} = await mount(browser, payload);
    assert.equal(await page.locator('#pages button').count(), 0);
    assert.equal(await page.locator('section.form-grid:visible').count(), 1);
    await page.locator('#item-date1').fill('2023/02/29');
    assert.equal(await submit('[data-action=browserPrint]'), undefined);
    assert.match(dialogs.at(-1), /date/);
    await page.locator('#item-date1').fill('2024/02/29');
    await page.locator('#item-notes1').fill('Changed');
    const [preview] = await Promise.all([page.waitForEvent('popup'),
        page.getByRole('button', {name: 'Print Page'}).click()]);
    assert.deepEqual(await preview.locator('.saved-value').allTextContents(), ['', 'First\nSecond', 'Extra Ω']);
    await preview.close();
    assert.equal(await page.evaluate(() => window.posts.length), 0);
    const post = await submit('.alert-warning button');
    assert.equal(post.nextPage, '2');
    assert.deepEqual(JSON.parse(post.nativePatch), {date1: '2024/02/29', notes1: 'Changed'});
    await close();
    const malformed = structuredClone(payload);
    malformed.context.pageUrls = ['/one', '/two'];
    await (await mount(browser, malformed, {invalid: true})).close();
}

async function antenatalChecks(browser) {
    const fields = {};
    const components = [];
    const instructions = {
        stamp: {op: 'add-days', inputs: ['start'], days: 280},
        elapsed: {op: 'weeks', inputs: ['visit', 'stamp'], days: 280},
        years: {op: 'years', inputs: ['birth', 'stamp']},
        index: {op: 'bmi', inputs: ['weight', 'height']},
        status: {op: 'choose', choices: ['negative', 'positive']},
        unit: {op: 'weight-unit', inputs: ['mass']}
    };
    for (const key of ['start', 'visit', 'stamp', 'elapsed', 'years', 'height', 'weight',
        'index', 'status', 'mass', 'unit', 'count', 'flag', 'score', 'none', 'some', 'choiceScore']) {
        const field = {page: 1, type: 'text'};
        if (['start', 'visit', 'stamp'].includes(key)) field.valueType = 'date';
        if (key === 'unit') Object.assign(field, {type: 'select', options: [['kg', 'kg'], ['lbs', 'lbs']]});
        if (key === 'flag') Object.assign(field, {type: 'select', options: [['', ''], ['Yes', 'Yes'], ['No', 'No']]});
        if (key === 'score' || key === 'choiceScore') field.readOnly = true;
        if (key === 'none' || key === 'some') {
            field.type = 'radio';
            field.group = 'choice';
        }
        fields[key] = field;
        components.push({kind: 'field', key});
    }
    fields.birth = {page: 2, type: 'text', valueType: 'date'};
    const pages = [{label: 'Record', items: components}, {label: 'Details', items: [{kind: 'field', key: 'birth'}]}];
    const actions = ['save', 'saveExit', 'exit', 'browserPrint'];
    const geometry = {format: 1, navigation: {mode: 'routed', surface: 'lavender', boldInputs: true, dirtyOnly: true},
        pages: pages.map(({items}, index) => ({items: [
            ...actions.map(action => ({kind: 'action', action, value: action})),
            {kind: 'report', selection: 'scores', value: 'Scores'},
            {kind: 'page', page: 2 - index, items: ['Other page']},
            ...items.map(n => ({...n, command: instructions[n.key]}))
        ]}))};
    const scores = [
        {output: 'score', terms: [{key: 'count', above: 2, weight: 2}, {key: 'flag', equals: 'Yes', weight: 1}]},
        {output: 'choiceScore', terms: [{key: 'none', weight: 0}, {key: 'some', weight: 2}]}
    ];
    const payload = {
        definition: {schema: 2, id: 'record', edition: 'legacy', locale: 'en', profile: 'simple',
            title: 'Record', license: 'LicenseRef-Clinical-Instrument-Review', fields, actions, pages},
        context: {...context, pageNumber: 1, pageUrls: ['/first', '/second'], geometry, scores, reportAction: 'preview'},
        record: {birth: '01/02/1990', start: '29/02/2024', visit: '03/04/2024', weight: '64', height: '160',
            score: '7', count: '4', mass: '3', unit: 'kg'}, images: {}, readOnly: false
    };
    const requests = [];
    const {page, close, dialogs, submit} = await mount(browser, payload, {xhr: route => {
        requests.push(Object.fromEntries(new URLSearchParams(route.request().postData())));
        return route.fulfill({status: 200, contentType: 'application/pdf', body: '%PDF-1.7\nsample\n%%EOF'});
    }});
    const get = key => page.locator('#item-' + key);
    assert(await page.locator('[data-action=save]:visible').isDisabled());
    await get('stamp').press('F4');
    await get('elapsed').dblclick();
    await get('years').dblclick();
    await get('index').dblclick();
    await get('unit').selectOption('lbs');
    await get('status').dblclick();
    await page.getByRole('button', {name: 'positive'}).click();
    const patch = {stamp: '05/12/2024', elapsed: '4w+6', years: '34', index: '25',
        mass: '6.614', unit: 'lbs', status: 'positive'};
    for (const [key, value] of Object.entries(patch)) assert.equal(await get(key).inputValue(), value, key);
    await page.evaluate(() => { window.open = () => null; });
    await page.locator('[data-selection=scores]:visible').click();
    await page.waitForFunction(() => document.getElementById('status').textContent.includes('PDF ready'));
    assert.equal(requests[0].submit, 'preview');
    assert.equal(requests[0].nativeSelection, 'scores');
    assert.deepEqual(JSON.parse(requests[0].nativePatch), patch);
    await get('some').click();
    assert.equal(await get('choiceScore').inputValue(), '2');
    await get('none').click();
    assert.equal(await get('choiceScore').inputValue(), '0');
    await get('none').press('Delete');
    assert(!await get('none').isChecked());
    assert.equal(await get('choiceScore').inputValue(), '');
    assert.equal(await get('score').inputValue(), '7');
    await get('count').fill('0');
    await get('count').blur();
    assert.equal(await get('score').inputValue(), '0');
    await get('count').fill('');
    await get('count').blur();
    assert.equal(await get('score').inputValue(), '', 'Erasing the only answer clears the calculated score');
    await get('flag').selectOption('No');
    assert.equal(await get('score').inputValue(), '0');
    await get('flag').selectOption('');
    assert.equal(await get('score').inputValue(), '');
    await get('count').fill('004');
    await get('count').blur();
    assert.equal(await get('score').inputValue(), '7', 'Undo restores the imported score');
    await get('count').fill('3');
    await get('count').blur();
    assert.equal(await get('score').inputValue(), '2');
    assert.equal(await page.getByText('Incomplete score.', {exact: false}).count(), 1);
    await get('flag').selectOption('Yes');
    assert.equal(await get('score').inputValue(), '3');
    await get('start').fill('31/02/2024');
    await get('stamp').press('F4');
    assert.match(dialogs.at(-1), /last menstrual period/);
    assert.equal(await get('stamp').inputValue(), patch.stamp);
    assert.equal(await submit(), undefined);
    await get('start').fill('29/02/2024');
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {...patch, start: '29/02/2024', count: '3',
        flag: 'Yes', score: '3', none: false, some: false, choiceScore: ''});
    await close();
    const chart = structuredClone(payload);
    chart.context.preservePrefilledText = true;
    chart.definition.fields.status.maxlength = 10;
    chart.record.status = '0.5 BID PRN';
    const draft = await mount(browser, chart);
    await draft.page.locator('[name=formId]').evaluate(input => { input.value = '0'; });
    assert.match(await draft.page.locator('#warnings').innerText(), /Unedited entries are preserved/);
    assert.equal(await draft.page.locator('#item-status').inputValue(), '0.5 BID PRN');
    await draft.page.locator('#item-mass').fill('4');
    assert.deepEqual(JSON.parse((await draft.submit()).nativePatch), {mass: '4'});
    await draft.page.locator('#item-status').evaluate(input => {
        input.value = '0.5 TID PRN';
        input.dispatchEvent(new Event('input'));
    });
    assert.equal(await draft.submit(), undefined);
    assert.match(draft.dialogs.at(-1), /too long/);
    await draft.close();
    payload.record.none = true;
    payload.record.choiceScore = '0';
    payload.readOnly = true;
    const history = await mount(browser, payload);
    assert.equal(await history.page.locator('[data-action=save]').count(), 0);
    assert(await history.page.locator('#item-stamp').isDisabled());
    const locked = history.page.locator('#item-none');
    assert(await locked.isDisabled());
    await locked.dispatchEvent('keydown', {key: 'Delete'});
    assert(await locked.isChecked());
    await history.page.locator('[data-selection=scores]:visible').click();
    assert.match(history.dialogs.at(-1), /Printing this stored page is unavailable/);
    await history.close();
}

async function growthChecks(browser) {
    const row = {date: 'stamp', age: 'age', height: 'height', weight: 'weight', bmi: 'bmi'};
    const fields = {}, items = [];
    for (const key of Object.values(row)) {
        fields[key] = {page: 1, type: 'text', maxlength: 6};
        items.push({kind: 'field', key});
    }
    Object.assign(fields.stamp, {valueType: 'date', dateFormat: 'yyyy/mm/dd', maxlength: 10});
    items.push({kind: 'icon', icon: 'calendar', target: 'stamp'});
    const growth = {rows: [row], agePeriodDays: 365, birthDate: '2023/03/11', sex: 'F', selections: [['chart1']]};
    const print = {kind: 'growthPrint', selection: 'chart1', value: 'Print growth'};
    const reference = {kind: 'referenceLabel', female: 'Girls', male: 'Boys', unknown: 'Unspecified'};
    const payload = {
        definition: {schema: 2, id: 'graph', edition: 'legacy', locale: 'en', profile: 'simple',
            title: 'Measurements', license: 'LicenseRef-Clinical-Instrument-Review', fields,
            pages: [{label: 'Plot', items}], actions: ['save', 'saveExit', 'exit', 'browserPrint']},
        context: {...context, growth, reportAction: 'preview', geometry: {format: 1, navigation: {
            mode: 'single', surface: 'lavender', actionPosition: 'both', actionAlign: 'left'},
            pages: [{items: [reference, ...items, print]}]}},
        record: {stamp: '2024/03/10', weight: '50', height: '150', bmi: '19.1'}, images: {}, readOnly: false
    };
    const requests = [];
    const {page, submit, dialogs, close} = await mount(browser, payload, {xhr: route => {
        requests.push(Object.fromEntries(new URLSearchParams(route.request().postData())));
        return route.fulfill({status: 200, contentType: 'application/pdf', body: '%PDF-1.7\nsample\n%%EOF'});
    }});
    assert.equal(await page.locator('.reference-label').textContent(), 'Girls');
    assert.equal(await page.locator('#item-bmi').inputValue(), '19.1');
    await page.locator('#item-age').press('Alt+Enter');
    await page.locator('#item-bmi').dblclick();
    assert.equal(await page.locator('#item-age').inputValue(), '1.0');
    assert.equal(await page.locator('#item-bmi').inputValue(), '22.2');
    await page.locator('#item-height').fill('0');
    await page.locator('#item-bmi').dblclick();
    assert.equal(await page.locator('#item-bmi').inputValue(), '22.2');
    assert.equal(await submit(), undefined);
    assert.match(dialogs.at(-1), /positive decimal/);
    await page.locator('#item-height').fill("5'");
    await page.locator('#item-height').dblclick();
    assert.equal(await page.locator('#item-height').inputValue(), '152.4');
    await page.evaluate(() => { window.open = () => null; });
    await page.locator('.growth-print').click();
    await page.waitForFunction(() => document.getElementById('status').textContent.includes('PDF ready'));
    assert.equal(requests.length, 1);
    assert.equal(requests[0].submit, 'preview');
    assert.equal(requests[0].nativeSelection, 'chart1');
    const patch = {age: '1.0', bmi: '22.2', height: '152.4'};
    assert.deepEqual(JSON.parse(requests[0].nativePatch), patch);
    assert.deepEqual(JSON.parse((await submit()).nativePatch), patch);
    await close();
    const unknown = structuredClone(payload);
    unknown.context.growth.sex = '';
    const unclassified = await mount(browser, unknown);
    assert.match(await unclassified.page.locator('#status').textContent(), /reference/);
    assert(await unclassified.page.locator('.growth-print').isDisabled());
    assert(await unclassified.page.locator('#item-weight').isEditable());
    await unclassified.close();
}

async function catalogueChecks(browser) {
    const fields = {};
    const catalogues = [], panels = [], pages = [];
    const labels = [{title: 'Review'}, {title: 'Plan'}];
    for (const page of [1, 2]) {
        const keys = ['first' + page, 'second' + page, 'third' + page];
        const target = keys[0], other = 'other' + page, date = 'date' + page, notes = 'notes' + page;
        const choices = ['1', '2'];
        catalogues.push({page, keys, other, choices});
        const items = [...keys, other, date, notes].map(key => ({kind: 'field', key}));
        for (const {key} of items) fields[key] = {page, type: 'text'};
        Object.assign(fields[date], {valueType: 'date', dateFormat: 'yyyy/mm/dd'});
        fields[notes].type = 'textarea';
        panels.push({label: labels[page - 1].title, items});
        const buttons = choices.map(code => ({kind: 'catalogue', code, target, value: 'Item ' + code}));
        pages.push({items: [...items, ...buttons], print: {title: labels[page - 1].title,
            details: [{key: date, label: 'Date'}], groups: [{label: 'Choices', target, other}],
            comments: {key: notes, label: 'Comments'}}});
    }
    const payload = {
        definition: {schema: 2, id: 'record', edition: 'legacy', locale: 'en', profile: 'simple',
            title: 'Review', license: 'LicenseRef-Clinical-Instrument-Review', fields,
            pages: panels, actions: ['save', 'saveExit', 'exit', 'browserPrint']},
        context: {...context, pageNumber: 1, pageUrls: ['/one', '/two'], catalogues, reportAction: 'catalogue',
            rosterWarning: 'Check roster', initialAnswers: {date1: '2024/02/29'},
            geometry: {format: 1, navigation: {mode: 'pager', surface: 'catalogue', calendar: 'text',
                actionPosition: 'both', labels, inset: false, trailingLines: [0, 0]}, pages}},
        record: {first1: '1', third1: '1', other1: 'Review <b> & Ω', notes1: 'First\nSecond'}, images: {}, readOnly: false
    };
    const {page, dialogs, submit, close} = await mount(browser, payload);
    assert.deepEqual(dialogs, ['Check roster']);
    const second = page.locator('#item-second1');
    const choice = page.locator('[data-catalogue=first1][data-code="2"]');
    await choice.press('Enter');
    assert.equal(await second.inputValue(), '2');
    await choice.click();
    assert.match(dialogs.at(-1), /filled/);
    for (const [code, action] of [['0', 'save'], ['x', 'browserPrint'], ['3', 'saveExit']]) {
        await second.fill(code);
        assert.equal(await submit('[data-action=' + action + ']'), undefined);
        assert.match(dialogs.at(-1), /listed number/);
        assert(await second.evaluate(n => document.activeElement === n));
    }
    await second.fill('2');
    const [preview] = await Promise.all([page.waitForEvent('popup'), submit('[data-action=browserPrint]')]);
    assert.deepEqual(await preview.locator('li b').allTextContents(), ['Item 1', 'Item 2', 'Item 1']);
    assert.deepEqual(await preview.locator('article p').allTextContents(), ['Other: Review <b> & Ω', 'First\nSecond']);
    await preview.close();
    assert.equal(await page.evaluate(() => window.posts.length), 0);
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {date1: '2024/02/29', second1: '2'});
    await close();
    const history = await mount(browser, {...payload, readOnly: true});
    assert.equal(await history.page.locator('#item-date1').inputValue(), '');
    assert.equal(await history.page.locator('.catalogue-choice[aria-disabled=true]').count(), 4);
    assert.equal(await history.page.locator('[data-action=save]').count(), 0);
    await history.close();
    const bad = structuredClone(payload);
    bad.context.catalogues[0].choices.pop();
    await (await mount(browser, bad, {invalid: true})).close();
}

async function labRowChecks(browser) {
    const fields = {}, items = [], labRows = [], rows = [];
    const cell = (...items) => ({kind: 'element', tag: 'td', items});
    for (const i of [1, 2]) {
        const date = 'stamp' + i, value = 'result' + i;
        const dateField = {kind: 'field', key: date}, result = {kind: 'field', key: value};
        const calendar = {kind: 'icon', icon: 'calendar', target: date};
        labRows.push({date, value});
        fields[date] = {page: 1, type: 'text', valueType: 'date', maxlength: 10, doubleClick: 'set-today'};
        fields[value] = {page: 1, type: 'text', maxlength: 6};
        items.push(dateField, calendar, result);
        rows.push({kind: 'element', tag: 'tr', items: [cell(dateField, calendar), cell(result)]});
    }
    const table = {kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tbody', items: rows}]};
    const offer = {row: 2, date: '18/01/2024', value: '2.40'};
    const sample = {
        definition: {schema: 2, id: 'single', edition: 'legacy', locale: 'en', profile: 'simple',
            title: 'Lab results', license: 'LicenseRef-Clinical-Instrument-Review', fields,
            pages: [{label: 'Results', items}], actions: ['save', 'saveExit', 'exit']},
        context: {...context, labRows, labSuggestions: [offer], labWarning: 'Additional results require review.',
            geometry: {format: 1, navigation: {mode: 'single', surface: 'lavender',
                actionPosition: 'both', actionAlign: 'left'}, pages: [{items: [table]}]}},
        record: {stamp1: '01/01/2024', result1: '2.10'}, images: {}, readOnly: false
    };
    const {page, submit, close} = await mount(browser, sample);
    assert.equal(await page.evaluate(() => window.posts.length), 0);
    assert.equal(await page.locator('#status').textContent(), sample.context.labWarning);
    assert(await page.locator('#status').isVisible());
    const date = page.locator('#item-stamp2');
    assert(!await date.isEditable());
    assert.equal(await date.inputValue(), offer.date);
    assert.equal(await page.locator('tr.lab-suggestion #item-result2').inputValue(), offer.value);
    assert.equal(await page.locator('#item-result1').inputValue(), '2.10');
    await date.press('Delete');
    assert.equal(await date.inputValue(), '');
    await date.dblclick();
    assert.equal(await date.inputValue(), '29/02/2024');
    await page.locator('[data-target="stamp2"]').click();
    await page.locator('#calendar-date').fill('2024-03-01');
    await page.locator('#calendar').getByRole('button', {name: 'Set date'}).click();
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {stamp2: '01/03/2024', result2: '2.40'});
    await close();
    const readonly = await mount(browser, {...sample, readOnly: true});
    assert.equal(await readonly.page.locator('.lab-suggestion').count(), 0);
    assert.equal(await readonly.page.locator('#item-result2').inputValue(), '');
    await readonly.close();
    for (const invalid of [{...offer, value: '1234567'}, {...offer, row: 1}, {...offer, date: '31/02/2024'}]) {
        const blocked = await mount(browser, {...sample, context: {...sample.context, labSuggestions: [invalid]}},
            {invalid: true});
        assert.equal(await blocked.page.locator('#item-result1').inputValue(), '2.10');
        assert.equal(await blocked.page.evaluate(() => window.posts.length), 0);
        await blocked.close();
    }
}

async function timingChecks(browser) {
    const fields = Object.fromEntries(['start', 'end', 'hour', 'minute', 'total', 'full', 'time',
        'name', 'city', 'provider'].map(key => [key, {page: 1, type: 'text', maxlength: key === 'hour' ? 2 : 16}]));
    const items = Object.keys(fields).map(key => ({kind: 'field', key}));
    const rule = {start: ['start'], end: ['end']};
    const timing = {times: ['time'], dateTimes: ['start', 'end'], elapsed: [
        {...rule, format: 'split', outputs: ['hour', 'minute']},
        {...rule, format: 'clock', outputs: ['full']}, {...rule, format: 'hours', outputs: ['total']}
    ]};
    const geometry = {format: 1,
        navigation: {mode: 'single', surface: 'lavender', actionPosition: 'both', actionAlign: 'left'},
        pages: [{items: [...items, ...timing.dateTimes.map(target => ({kind: 'icon', icon: 'calendar', target})),
            {kind: 'provider', target: 'provider', value: 'Provider'}, {kind: 'sync', value: 'Synchronize'}]}]};
    const sample = {
        definition: {schema: 2, id: 'single', edition: 'legacy', locale: 'en', profile: 'simple',
            title: 'Timing', license: 'LicenseRef-Clinical-Instrument-Review',
            fields, pages: [{label: 'Timing', items}], actions: ['save', 'saveExit', 'exit']},
        context: {...context, geometry, timing, clinicTimeZone: 'America/Vancouver', providerTarget: 'provider',
            providerLookupUrl: '/provider?nativeProvider=1&fieldname=provider&demographic_no=42', syncTargets: ['name', 'city'],
            demographicSync: {name: 'New name', city: 'Paris'}},
        record: {name: 'Original', city: 'Paris', time: 'legacy'}, images: {}, readOnly: false
    };
    const {page, dialogs, submit, close} = await mount(browser, sample);
    const field = key => page.locator('#item-' + key);
    await page.locator('.date-tool').first().click();
    await page.locator('#calendar-date').fill('2024-01-31');
    const commit = page.locator('#calendar').getByRole('button', {name: 'Set date and time'});
    await commit.click();
    assert.equal(await field('start').inputValue(), '');
    await page.locator('#calendar-time').fill('23:58');
    await commit.click();
    assert.equal(await field('start').inputValue(), '31/01/2024 23:58');
    await field('end').fill('01/02/2024 1:03');
    await field('full').press('Alt+Enter');
    assert.equal(dialogs.length, 0, 'Calculation shortcut must not ask to save');
    assert.equal(await page.evaluate(() => window.posts.length), 0, 'Calculation shortcut must not submit');
    await field('total').dblclick();
    assert.equal(await field('full').inputValue(), '1:05');
    assert.equal(await field('total').inputValue(), '1');
    for (const [day, hours] of [['10/03/2024', '2'], ['03/11/2024', '4']]) {
        await field('start').fill(day + ' 00:30');
        await field('end').fill(day + ' 0340');
        await field('hour').dblclick();
        assert.equal(await field('hour').inputValue(), hours);
        assert.equal(await field('minute').inputValue(), '10');
    }
    for (const [invalid, reason] of [['', /valid start/], ['31/02/2024 05:00', /valid start/],
        ['10/03/2024 02:30', /not possible/], ['03/11/2024 01:30', /ambiguous/],
        ['04/11/2024 01:00', /precede/], ['01/01/2024 03:00', /too long/]]) {
        await field('start').fill(invalid);
        await field('hour').dblclick();
        assert.match(dialogs.at(-1), reason);
        assert.equal(await field('hour').inputValue(), '4');
        assert.equal(await field('minute').inputValue(), '10');
    }
    await field('start').fill('03/11/2024 00:30');
    await field('end').fill('03/11/2024 24:00');
    assert.equal(await submit(), undefined);
    assert.match(dialogs.at(-1), /valid date and time/);
    await field('end').fill('03/11/2024 03:40');
    await page.locator('.demographic-sync').click();
    assert.equal(await field('name').inputValue(), 'New name');
    await page.context().route('**/provider?**', route => route.fulfill({contentType: 'text/html', body: '<!doctype html>'}));
    const [popup] = await Promise.all([page.waitForEvent('popup'), page.locator('.provider').click()]);
    const choose = name => popup.evaluate(value => window.opener.receiveNativeProvider(window, value), name);
    await popup.waitForURL(url => url.pathname === '/provider');
    const picker = new URL(popup.url());
    assert.equal(picker.searchParams.get('demographic_no'), '42');
    picker.searchParams.set('demographic_no', '43');
    await popup.evaluate(url => history.replaceState(null, '', url), picker.href);
    assert.equal(await choose('Dr. Other'), false);
    picker.searchParams.set('demographic_no', '42');
    picker.searchParams.set('orderby', 'last_name');
    await popup.evaluate(url => history.replaceState(null, '', url), picker.href);
    assert.equal(await choose('x'.repeat(17)), false);
    assert.equal(await choose('Dr. Demo'), true);
    assert.equal(await choose('Dr. Later'), false);
    await popup.close();
    const patch = JSON.parse((await submit()).nativePatch);
    assert.equal(patch.name, 'New name');
    assert.equal(patch.provider, 'Dr. Demo');
    assert(!Object.hasOwn(patch, 'time') && !Object.hasOwn(patch, 'city'));
    await close();
    const readonly = await mount(browser, {...sample, readOnly: true});
    assert(await readonly.page.locator('.provider').isDisabled());
    assert.equal(await readonly.page.locator('.demographic-sync').count(), 0);
    await readonly.close();
}

async function documentReportChecks(browser) {
    const receipt = {'X-Native-Form-Id': '100', 'X-Native-Editor': '11111111-2222-4333-8444-555555555555'};
    const pdf = {status: 200, contentType: 'application/pdf', body: '%PDF-1.7\nsynthetic\n%%EOF'};
    const item = {kind: 'field', key: 'note'};
    const payload = action => ({
        definition: {
            schema: 2, id: 'single', edition: 'legacy', locale: 'en', profile: 'simple',
            license: 'LicenseRef-Clinical-Instrument-Review', title: 'Sample report',
            fields: {note: {page: 1, type: 'text'}}, pages: [{label: 'Report', items: [item]}],
            actions: ['save', 'saveExit', 'exit', 'browserPrint']
        },
        context: {...context, reportAction: action, geometry: {
            format: 1, navigation: {mode: 'single', surface: 'compact', actionPosition: 'both', actionAlign: 'left'},
            pages: [{items: [item]}]
        }},
        record: {}, images: {}, readOnly: false
    });
    for (const [action, response, expected] of [
        ['printall', {...pdf, headers: receipt}, /Saved revision 100.*Changes remain unsaved.*PDF ready/],
        ['preview', pdf, /Preview only.*PDF ready/],
        ...Object.entries({
            CONTENT_TOO_LONG: /Saved revision 100.*No PDF.*exceeds.*Other Tests/,
            AMBIGUOUS_ORDER: /Saved revision 100.*No PDF.*selection.*Hematology/,
            HISTORICAL_FIELDS: /Saved revision 100.*No PDF.*historical orders/
        }).map(([code, expected]) => ['printall', {status: 422, contentType: 'text/plain', body: '',
            headers: {...receipt, 'X-Native-Report-Issue': code}}, expected]),
        ['printall', {status: 500, contentType: 'text/plain', body: 'failed', headers: receipt}, /Saved revision 100.*unavailable/],
        ['printall', {...pdf, headers: {'X-Native-Form-Id': '100', 'X-Native-Reopen': '1'}}, /Saved revision 100.*Reopen.*PDF ready/],
        ['printall', pdf, /Save could not be confirmed.*unavailable/],
        ['preview', {...pdf, body: '%PDF-1.7\ntruncated'}, /Preview only.*unavailable/]
    ]) {
        const requests = [];
        const {page, submit, close} = await mount(browser, payload(action), {xhr: route => {
            requests.push({url: route.request().url(), body: Object.fromEntries(new URLSearchParams(route.request().postData()))});
            return route.fulfill(response);
        }});
        await page.locator('#item-note').fill('First');
        const concurrent = response.headers === receipt && response.status === 200;
        await page.evaluate(concurrent => {
            window.open = () => null;
            for (const button of document.querySelectorAll('[data-action=browserPrint]')) button.click();
            if (concurrent) {
                const node = document.getElementById('item-note');
                node.value = 'Later';
                node.dispatchEvent(new Event('input', {bubbles: true}));
            }
        }, concurrent);
        await page.waitForFunction(() => /PDF ready|unavailable|No PDF was generated/.test(document.getElementById('status').textContent));
        assert.equal(requests.length, 1, 'Duplicate report submission');
        const {url, body} = requests[0];
        assert.equal(url, 'http://fixture.invalid/form/formname');
        assert.equal(body.submit, action);
        assert.equal(body.structuredEditor, 'fixture');
        assert.equal(body.formId, '99');
        assert.deepEqual(JSON.parse(body.nativePatch), {note: 'First'});
        const status = await page.locator('#status').textContent();
        assert.match(status, expected);
        assert.equal(await page.locator('#status a[download]').count(), Number(status.includes('PDF ready')));
        if (response.headers?.['X-Native-Reopen']) {
            assert(await page.locator('#native-form').evaluate(form => form.inert));
        } else {
            const after = await submit();
            assert.equal(after.structuredEditor, response.headers?.['X-Native-Editor'] ?? 'fixture');
            assert.equal(after.formId, response.headers?.['X-Native-Form-Id'] ?? '99');
            assert.deepEqual(JSON.parse(after.nativePatch), concurrent ? {note: 'Later'} : response.headers ? {} : {note: 'First'});
        }
        await close();
    }
    const openViewer = await mount(browser, payload('preview'), {xhr: route => route.fulfill(pdf)});
    await openViewer.page.evaluate(image => {
        window.viewer = {document: {body: {}}, location: {href: 'about:blank', replace(url) { this.href = url; }}};
        window.open = () => window.viewer;
        document.querySelector('[data-action=browserPrint]').click();
        // A late approved image failure must remain visible after the pending PDF completes.
        const node = FormView.prototype.image(image, 'Approved diagram', '');
        document.getElementById('sheet').append(node);
        node.dispatchEvent(new Event('error'));
    }, png);
    const link = openViewer.page.locator('#status a[download]');
    await link.waitFor();
    const reportUrl = await link.getAttribute('href');
    assert.match(reportUrl, /^blob:/);
    assert.equal(await openViewer.page.evaluate(() => window.viewer.location.href), reportUrl);
    assert.equal(await openViewer.page.evaluate(() => window.viewer.opener), null);
    assert.doesNotMatch(await openViewer.page.locator('#status').textContent(), /could not open/);
    assert(await openViewer.page.locator('#native-form').evaluate(form => form.inert));
    assert.match(await openViewer.page.locator('#form-image-error:visible').textContent(), /Saving is blocked.*Reopen/);
    await openViewer.close();
    const dated = payload('browser');
    Object.assign(dated.definition.fields.note, {valueType: 'date', doubleClick: 'set-today'});
    const calendar = {kind: 'icon', target: 'note', icon: 'calendar'};
    dated.definition.pages[0].items.push(calendar);
    dated.context.geometry.pages[0].items.push(calendar);
    dated.record.note = '15/11/2023';
    const form = await mount(browser, dated);
    const field = form.page.locator('#item-note');
    await field.dblclick();
    assert.equal(await field.inputValue(), '29/02/2024');
    await field.dblclick();
    assert.equal(await field.inputValue(), '29/02/2024');
    assert.deepEqual(JSON.parse((await form.submit()).nativePatch), {note: '29/02/2024'});
    await form.close();
    dated.readOnly = true;
    const locked = await mount(browser, dated);
    await locked.page.locator('#item-note').dispatchEvent('dblclick');
    assert.equal(await locked.page.locator('#item-note').inputValue(), '15/11/2023');
    await locked.close();
    const browserOnly = payload('browser');
    browserOnly.context.geometry.navigation.plannerLabel = 'Open planner';
    const missing = await mount(browser, browserOnly, {invalid: true});
    await missing.close();
    browserOnly.context.plannerUrl = '/planner?formId=99';
    const local = await mount(browser, browserOnly);
    await local.page.evaluate(() => {
        window.print = () => { window.printed = true; };
        window.open = url => { window.opened = url; return {}; };
    });
    await local.page.locator('#item-note').fill('Not yet saved');
    await local.page.locator('[data-action=browserPrint]').last().click();
    await local.page.getByRole('button', {name: 'Open planner'}).first().click();
    assert(await local.page.evaluate(() => window.printed));
    assert.equal(await local.page.evaluate(() => window.opened), browserOnly.context.plannerUrl);
    assert.deepEqual(JSON.parse((await local.submit()).nativePatch), {note: 'Not yet saved'});
    await local.close();
    const referral = payload('browser');
    referral.context.referralUrl = '/billing/CA/ON/ViewSearchRefDoc';
    referral.context.geometry.navigation.reviewPrompt = 'Review changes?';
    const destinations = {name: 'to', address: 'address', phone: 'phone', fax: 'fax'};
    const targets = ['number', ...Object.values(destinations)];
    const items = referral.context.geometry.pages[0].items;
    for (const key of targets) {
        referral.definition.fields[key] = {type: key === 'address' ? 'textarea' : 'text', page: 1};
        referral.definition.pages[0].items.push({kind: 'field', key});
        const row = {kind: 'field', key};
        if (key === 'address') row.rowSizing = 'line-count';
        if (key === 'number') row.referral = {label: 'Search', ...destinations};
        items.push(row);
    }
    referral.definition.fields.note.type = 'textarea';
    items[0] = {...items[0], classes: ['ruled'], rowSizing: 'line-count'};
    const recipient = await mount(browser, referral, {dismiss: text => text === 'Review changes?'});
    const lookup = recipient.page.locator('#item-number');
    await recipient.page.evaluate(() => {
        window.print = () => { window.printed = true; };
        window.open = url => {
            const popup = {location: {href: url}, close() { this.closed = true; }};
            window.picker = popup;
            return popup;
        };
    });
    const select = data => recipient.page.evaluate(data => window.receiveNativeReferral(window.picker, data), data);
    const selected = ['00072', 'Example & Test', 'Street\nCity', '555', '556'];
    await recipient.page.locator('#item-to').fill('A & B');
    await lookup.click();
    assert.equal(await recipient.page.evaluate(() => new URL(picker.location.href).searchParams.get('keyword')), 'A & B');
    assert(!await recipient.page.evaluate(data => window.receiveNativeReferral(window, data), selected));
    await recipient.page.locator('#item-address').fill('Manual');
    assert(!await select(selected), 'An intervening edit must not be overwritten');
    await lookup.click();
    assert(!await select([...selected.slice(0, 4), 'x'.repeat(41)]));
    assert(!await select(['2147483648', ...selected.slice(1)]));
    assert.equal(await recipient.page.locator('#item-address').inputValue(), 'Manual');
    assert(await select(selected));
    assert.equal(await recipient.page.locator('#item-address').evaluate(node => node.rows), 4);
    const body = recipient.page.locator('#item-note');
    for (const [value, rows] of [['x'.repeat(47), 3], ['x'.repeat(48), 4], ['x'.repeat(67), 5],
            ['\nabc', 3], ['ab\nc\nd', 5], ['', 3]]) {
        await body.fill(value);
        assert.equal(await body.evaluate(node => node.rows), rows);
    }
    assert(!await select(selected), 'Selection consumed');
    const note = '\n\nFirst line\n<&>';
    await recipient.page.locator('#item-note').fill(note);
    await recipient.page.locator('[data-action=browserPrint]').last().click();
    assert(await recipient.page.evaluate(() => window.printed && posts.length === 0));
    assert.equal(await recipient.page.locator('.print-review div').textContent(), note);
    await recipient.page.locator('.print-review button').click();
    assert.equal(await recipient.page.locator('#item-note').inputValue(), note);
    const answers = JSON.parse((await recipient.submit()).nativePatch);
    assert.deepEqual(answers, {note, ...Object.fromEntries(targets.map((key, i) => [key, selected[i]]))});
    await recipient.close();
    delete referral.context.referralUrl;
    referral.context.referralUnavailable = true;
    const noLookup = await mount(browser, referral);
    assert(await noLookup.page.locator('#item-number').isDisabled());
    assert.match(await noLookup.page.locator('#warnings').textContent(), /referral could not be filled/);
    await noLookup.close();
    const invalid = await mount(browser, payload('other'), {invalid: true});
    await invalid.close();
}

async function checkClippedHistory(browser, payload) {
    const data = structuredClone(payload);
    data.readOnly = true;
    data.definition.actions = ['save', 'exit'];
    const full = 'W'.repeat(40) + ' <END>';
    data.record.name = full;
    const {page, close} = await mount(browser, data);
    try {
        for (const id of ['item-name', 'mirror-2-name']) {
            const field = page.locator('#' + id);
            await page.waitForFunction(id => {
                const node = document.getElementById(id);
                return node.readOnly && !node.disabled;
            }, id);
            await field.press('End');
            assert(await field.evaluate(node => document.activeElement === node && node.scrollLeft > 0));
            await field.press('x');
            assert.equal(await field.inputValue(), full);
            assert.equal(await field.evaluate(node => node.name), '');
            assert(await page.locator('#item-a').isDisabled());
            await page.emulateMedia({media: 'print'});
            await page.evaluate(() => window.dispatchEvent(new Event('beforeprint')));
            const copy = page.locator('#' + id + ' + .print-answer');
            assert(await copy.isVisible());
            assert.equal(await copy.textContent(), full);
            await page.evaluate(() => window.dispatchEvent(new Event('afterprint')));
            await page.emulateMedia({media: 'screen'});
            assert.equal(await page.locator('.print-answer').count(), 0);
            if (id === 'item-name') await page.locator('#pages .nav-link').first().press('ArrowRight');
        }
        assert.equal(await page.evaluate(() => window.posts.length), 0);
    } finally {
        await close();
    }
}

async function geometryChecks(browser) {
    const data = synthetic();
    const calendar = {kind: 'icon', icon: 'calendar', target: 'date'};
    const field = key => ({kind: 'field', key});
    const spec = {
        format: 1,
        navigation: {mode: 'tabs', allLabel: 'All pages', trailingNodes: 0},
        pages: [
            {items: [{kind: 'element', tag: 'div', items: ['note', 'name', 'date', 'weight', 'today', 'a', 'b', 'c', 'd'].map(field)},
                calendar, {...calendar, target: 'today'}, {kind: 'icon', icon: 'clear', target: 'today'}]},
            {items: [field('other'), {kind: 'mirror', key: 'note'}, {kind: 'mirror', key: 'name'}]},
            {items: [{kind: 'image', asset: 'assets/scale.png', alt: 'Example scale'}]}
        ]
    };
    Object.assign(data.context, {geometry: spec, dateKeys: ['date']});
    await checkClippedHistory(browser, data);
    const tabs = await mount(browser, data);
    assert.equal(await tabs.page.locator('.form-grid .native-banner').count(), 3);
    assert.equal(await tabs.page.locator('.native-actions:visible').count(), 2);
    await tabs.page.locator('[aria-label="Set date"]').click();
    await tabs.page.locator('#calendar-date').fill('2024-02-29');
    await tabs.page.locator('#calendar').getByRole('button', {name: 'Set date'}).click();
    await tabs.page.locator('#pages .nav-link').first().press('ArrowRight');
    await tabs.page.locator('#mirror-2-note').fill('Composed');
    await tabs.page.getByRole('button', {name: 'All pages'}).click();
    assert.equal(await tabs.page.locator('.form-grid:visible').count(), 3);
    assert.equal(await tabs.page.locator('.native-actions:visible').count(), 6);
    const saved = await tabs.submit('#native-page-2 .native-actions:last-child [data-action="save"]');
    assert.deepEqual(JSON.parse(saved.nativePatch), {date: '2024/02/29', note: 'Composed'});
    const extended = 'Long text '.repeat(5);
    await tabs.page.locator('#item-note').fill(extended);
    await tabs.page.locator('#item-note').evaluate(node => {node.style.width = '30px';});
    await tabs.page.emulateMedia({media: 'print'});
    await tabs.page.evaluate(() => window.dispatchEvent(new Event('beforeprint')));
    assert.equal(await tabs.page.locator('#item-note').isVisible(), false);
    const answer = tabs.page.locator('#item-note + .print-answer');
    assert(await answer.isVisible());
    assert.equal(await answer.textContent(), extended);
    await tabs.page.evaluate(() => window.dispatchEvent(new Event('afterprint')));
    await tabs.page.emulateMedia({media: 'screen'});
    assert.equal(await tabs.page.locator('#item-note').inputValue(), extended);
    assert.equal(await tabs.page.locator('.print-answer').count(), 0);
    await tabs.close();

    const fallback = structuredClone(data);
    fallback.context.geometry.pages[0].items.splice(1, 1);
    const compact = await mount(browser, fallback);
    await compact.page.locator('[aria-label="Set date"]').click();
    assert(await compact.page.locator('#calendar').isVisible());
    await compact.close();

    const grouped = structuredClone(data);
    const label = 'Select all positive answers in this column';
    grouped.context.bulkChoices = [{keys: ['a', 'c'], before: 'a', label}];
    grouped.context.geometry.pages[0].items.push({kind: 'bulk', target: 'a'});
    grouped.context.geometry.navigation.bannerWidth = '80%';
    const pristine = await mount(browser, grouped);
    assert(await pristine.page.locator('#item-b').isChecked());
    const suggestion = pristine.page.locator('#item-b');
    assert.match(await suggestion.getAttribute('aria-description'), /No answer was recorded/);
    assert.equal(await suggestion.getAttribute('title'), await suggestion.getAttribute('aria-description'));
    await pristine.page.getByRole('button', {name: label}).click();
    assert.deepEqual(pristine.dialogs, [], 'The initial empty-state hint is not an answer');
    assert(await pristine.page.locator('#item-a').isChecked());
    assert.equal(await suggestion.getAttribute('aria-description'), null);
    assert.equal(await suggestion.getAttribute('title'), null);
    await pristine.close();
    Object.assign(grouped.record, {a: false, b: true, c: false, d: false, today: '29/02/2024'});
    const group = await mount(browser, grouped, {dismiss: msg => msg.startsWith('Replace')});
    assert.equal(await group.page.locator('#item-b').getAttribute('aria-description'), null);
    const button = group.page.getByRole('button', {name: label});
    await button.press('Enter');
    assert.match(group.dialogs.at(-1), /Replace/);
    assert(await group.page.locator('#item-b').isChecked());
    assert.equal(await group.page.locator('#item-c').isChecked(), false, 'Decline must cancel the whole group');
    await group.close();
    const confirmed = await mount(browser, grouped);
    const mark = confirmed.page.getByRole('button', {name: label});
    await confirmed.page.locator('#item-d').evaluate(node => { node.disabled = true; });
    await mark.click();
    assert.match(confirmed.dialogs.at(-1), /inactive/);
    assert.equal(await confirmed.page.locator('#item-a').isChecked(), false, 'A locked peer must block all edits');
    await confirmed.page.locator('#item-d').evaluate(node => { node.disabled = false; });
    await mark.click();
    assert.match(confirmed.dialogs.at(-1), /Replace/);
    await confirmed.page.locator('[data-date-action="clear"]').click();
    const changes = JSON.parse((await confirmed.submit()).nativePatch);
    assert.deepEqual(changes, {a: true, b: false, c: true, d: false, today: ''});
    await confirmed.close();

    spec.navigation = {mode: 'rows', label: 'Edit', labels: ['One', 'Two', 'Three'], rows: [[1], [3, 2]]};
    Object.assign(data.context, {pageNumber: 1, pageUrls: ['/one', '/two', '/three']});
    const rows = await mount(browser, data);
    assert.deepEqual(await rows.page.locator('#pages .nav-link').allTextContents(), ['One', 'Three', 'Two']);
    assert.equal(await rows.page.locator('[data-action="save"]').isDisabled(), true);
    await rows.page.locator('#item-note').fill('Next');
    const next = await rows.submit('#pages [aria-controls="native-page-3"]');
    assert.equal(next.nextPage, '3');
    assert.deepEqual(JSON.parse(next.nativePatch), {note: 'Next'});
    await rows.close();

    // Clinical history remains readable without chart import access. Missing
    // configuration alone must never be treated as an access decision.
    const unavailable = structuredClone(data);
    unavailable.context.geometry.pages[0].items.push({kind: 'imports', target: 'note'});
    await (await mount(browser, unavailable, {invalid: true})).close();
    unavailable.context.importsUnavailable = true;
    const restricted = await mount(browser, unavailable);
    assert(await restricted.page.getByRole('button', {name: 'Chart imports unavailable'}).isDisabled());
    assert(await restricted.page.locator('#item-note').isEditable());
    assert.equal(await restricted.page.locator('[data-import]').count(), 0);
    await restricted.close();
    unavailable.context.imports = {note: []};
    await (await mount(browser, unavailable, {invalid: true})).close();

    for (const corrupt of [
        layout => { layout.navigation.rows = [[1, 1, 3]]; },
        layout => { layout.navigation.rows = [[1, 3]]; },
        layout => { layout.navigation.labels.pop(); },
        layout => { layout.pages[0].items.push(calendar); },
        layout => { layout.pages[0].items[1].target = 'note'; },
        layout => { layout.pages[0].items.push(field('note')); },
        layout => { layout.pages[1].items.shift(); },
        layout => { layout.pages[0].items[0].tag = 'script'; }
    ]) {
        const invalid = structuredClone(data);
        corrupt(invalid.context.geometry);
        await (await mount(browser, invalid, {invalid: true})).close();
    }
    console.log('PASS composed toolbar posts, keyboard navigation, calendar, mirrors, reordered routes and invalid layouts');
}

async function patchChecks(browser) {
    const data = synthetic();
    data.definition.fields.choice = {type: 'select', page: 1, options: [['', ''], ['Y', 'Yes']]};
    data.definition.pages[0].items.push({kind: 'field', key: 'choice'}, {kind: 'display', value: 'age'});
    data.record.choice = 'legacy';
    data.issues = {choice: 'unrecognized'};
    const {page, submit, close, dialogs} = await mount(browser, data);
    assert.equal(await page.locator('.age-unit').textContent(), '29 days');
    await page.locator('.age-unit').dblclick();
    assert.equal(await page.locator('.age-unit').textContent(), '4 weeks');
    await page.locator('.age-unit').press('Enter');
    assert.equal(await page.locator('.age-unit').textContent(), '1 month');
    assert.equal(await page.locator('.historical').count(), 1);
    assert.equal(await page.locator('#sheet [name]').count(), 0);
    assert(await page.locator('#item-b').isChecked());
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {});
    await page.locator('#item-b').click();
    await page.locator('#item-choice').selectOption('');
    await page.locator('#item-weight').fill('12.5');
    assert.equal(await submit(), undefined);
    assert.match(dialogs.at(-1), /valid visit date/);
    await page.locator('#item-date').fill('2023/2/29');
    assert.equal(await submit(), undefined);
    assert.match(dialogs.at(-1), /valid date/);
    await page.locator('#item-date').fill('2024/2/29');
    await page.locator('#item-today').dblclick();
    assert.equal(await page.locator('#item-today').inputValue(), '29/02/2024');
    await page.locator('[aria-label="Set today"]').click();
    await page.locator('#calendar-date').fill('2024-01-31');
    await page.getByRole('button', {name: 'Set date'}).click();
    await page.locator('#pages button').nth(1).click();
    await page.locator('#mirror-2-note').fill('Edited\n<inert>');
    const post = await submit();
    assert.deepEqual(JSON.parse(post.nativePatch), {a: false, b: true, choice: '', weight: '12.5',
        date: '2024/2/29', today: '31/01/2024', note: 'Edited\n<inert>'});
    assert.equal(post.confirmedIncomplete, '');
    assert.equal(Object.keys(post).length, 10);
    await page.locator('#pages button').first().click();
    await page.locator('.group-reset').click();
    const reset = JSON.parse((await submit()).nativePatch);
    for (const key of ['a', 'b', 'c', 'd']) assert.equal(reset[key], false);
    await page.evaluate(() => window.dispatchEvent(new PageTransitionEvent('pageshow', {persisted: true})));
    assert(await page.locator('#native-form').evaluate(n => n.inert));
    await close();
    console.log('PASS sparse patches, untouched nulls and suggestions, explicit groups, dates, age, mirrors and stale history');
}

async function textCounterChecks(browser) {
    const data = synthetic();
    const limits = {characters: 5, lines: 2};
    data.context.textCounters = {note: limits};
    data.record.note = 'Original\r\ntext\r\nretained';
    data.issues = {note: 'historical'};
    const {page, submit, close, dialogs} = await mount(browser, data);
    const input = page.locator('#item-note');
    const counter = page.locator('#counter-item-note');
    const summary = page.locator('.native-counter-summary');
    assert.equal(await input.getAttribute('aria-describedby'), 'warning-note counter-item-note');
    assert.equal(await input.inputValue(), 'Original\ntext\nretained');
    assert.equal(await input.evaluate(node => node.maxLength), 56);
    assert(await counter.isVisible());
    assert.match(await counter.textContent(), /Print limit exceeded.*Lines: 3\/2/);
    assert.match(await summary.textContent(), /may not print in full.*\(1\)/);
    assert.doesNotMatch(await summary.textContent(), /Original/);
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {});

    await input.fill('ab\ncd');
    assert(await summary.isHidden());
    assert.equal(await counter.textContent(), 'Chars left: 0 · Lines: 2/2');
    await input.blur();
    assert(await counter.isHidden());
    await input.focus();
    assert(await counter.isVisible());
    await input.press('End');
    await input.press('x');
    assert.equal(await input.inputValue(), 'ab\ncdx');
    assert.match(await counter.textContent(), /Print limit exceeded.*Chars: 6\/5/);
    await page.locator('#pages button').nth(1).click();
    const mirror = page.locator('#mirror-2-note');
    const mirrored = page.locator('#counter-mirror-2-note');
    assert(await mirrored.isVisible());
    assert.equal(await mirrored.textContent(), await counter.textContent());
    await mirror.fill('a\nb');
    await mirror.press('End');
    await mirror.press('Enter');
    await mirror.blur();
    assert(await mirrored.isVisible());
    assert.match(await mirrored.textContent(), /Print limit exceeded.*Chars: 4\/5.*Lines: 3\/2/);
    assert.equal(await input.inputValue(), 'a\nb\n');
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {note: 'a\nb\n'});
    assert.deepEqual(dialogs, Array(2).fill('Are you sure you want to save this form?'));
    await mirror.fill('');
    assert(await summary.isHidden());
    assert.equal(await mirrored.textContent(), 'Chars left: 5 · Lines: 1/2');
    await close();

    const history = await mount(browser, {...data, readOnly: true});
    assert(await history.page.locator('#counter-item-note').isVisible());
    assert.equal(await history.page.locator('#item-note').inputValue(), 'Original\ntext\nretained');
    await history.close();
    for (const textCounters of [null, [], {}, {missing: limits}, {name: limits}, {note: null},
        {note: {characters: 0, lines: 1}}, {note: {characters: 65536, lines: 1}},
        {note: {characters: 1, lines: 1025}}, {note: {characters: 1, lines: 1.5}},
        {note: {characters: 1}}, {note: {...limits, truncate: true}}]) {
        await (await mount(browser, {...data, context: {...context, textCounters}}, {invalid: true})).close();
    }
    console.log('PASS advisory print counters, unchanged history, mirrored typing, full saves and invalid limits');
}

async function workflowChecks(browser) {
    const data = synthetic();
    Object.assign(data.context, {pageNumber: 1, pageUrls: ['/one', '/two', '/three'], printPages: true,
        printUrl: '/print', printDialog: {submitMethod: 'render', pageKeys: ['first', 'second', 'third']},
        copyFields: {same: {source: 'target'}}, exclusiveGroups: [['yes', 'no']],
        dependentFields: {yes: ['note']}, imports: {note: [{note: 'Existing', label: 'Append'}]},
        textCounters: {note: {characters: 7, lines: 1}}});
    for (const [key, type] of Object.entries({same: 'checkbox', source: 'text', target: 'text', yes: 'checkbox', no: 'checkbox'})) {
        data.definition.fields[key] = {page: 1, type};
        data.definition.pages[0].items.push({kind: 'field', key});
    }
    data.record.note = '';
    const {page, submit, close} = await mount(browser, data);
    assert(await page.locator('#item-target').evaluate(n => n.readOnly));
    assert(await page.locator('[data-action="save"]').isDisabled());
    assert(await page.locator('#item-note').isDisabled());
    await page.locator('#item-source').fill('AAA');
    await page.locator('#item-yes').check();
    await page.locator('[data-import]').click();
    assert.equal(await page.locator('#item-note').inputValue(), 'Existing');
    assert.match(await page.locator('#counter-item-note').textContent(), /Print limit exceeded.*Chars: 8\/7/);
    const post = await submit('#pages button:nth-child(2)');
    assert.deepEqual(JSON.parse(post.nativePatch), {source: 'AAA', target: 'AAA', yes: true, no: false, note: 'Existing'});
    assert.equal(post.nextPage, '2');
    assert.equal((await submit()).nextPage, undefined);
    await page.locator('#item-yes').uncheck();
    assert(await page.locator('#item-note').isEnabled(), 'Preserve an existing dependent answer');
    await page.locator('#item-note').fill('');
    assert(await page.locator('#item-note').isDisabled(), 'Cleared dependent remained enabled');
    assert(await page.locator('[data-import]').isDisabled());
    assert.equal(JSON.parse((await submit()).nativePatch).note, '', 'Clearing must still reach the server');
    await close();
    const history = await mount(browser, {...data, readOnly: true});
    assert.equal(await history.page.locator('[data-action="save"]').count(), 0);
    assert.equal(await history.page.locator('#sheet :is(input,select,textarea):enabled').count(), 0);
    await history.page.locator('[data-action="browserPrint"]').click();
    assert.equal(await history.page.locator('#print-pages input[type=checkbox]').count(), 4);
    await history.page.locator('#print-pages input[type=checkbox]').first().check();
    assert.equal(await history.page.locator('#print-pages input:checked').count(), 4);
    assert.deepEqual(await history.page.locator('#print-pages input:checked[name]').evaluateAll(nodes => nodes.map(n => n.name)),
        ['first', 'second', 'third']);
    await history.close();
    console.log('PASS per-page navigation, pre-save acknowledgement, linked answers, dependent imports, history and print selection');
}

async function rehabCalculationChecks(browser) {
    const data = synthetic();
    const trials = ['trial1', 'trial2', 'trial3'];
    const prompt = 'Confirm an unusually large household?';
    const field = {type: 'text', valueType: 'decimal', page: 1};
    const choice = {type: 'checkbox', group: 'answer', page: 2};
    const fields = {trial1: field, trial2: field, trial3: field, average: {...field, readOnly: true, maxlength: 5},
        household: field, cost: field, yes: choice, no: choice, total: {...field, readOnly: true, page: 2}};
    data.definition.actions = ['save', 'exit'];
    delete data.definition.visits;
    delete data.definition.completion;
    data.definition.fields = fields;
    data.definition.pages = ['One', 'Two'].map((label, index) => ({
        label, items: Object.keys(fields).filter(key => fields[key].page === index + 1).map(key => ({kind: 'field', key}))
    }));
    data.context = {layout: {sequential: 1}, studyID: 'Example', completionActions: [], rehab: {
        stepLabels: [{next: 'Next Page >>'}, {previous: 'Previous Page'}], numbers: {household: 'integer'},
        ranges: [{minimum: 0, maximum: 5, confirmation: prompt, fields: ['household']},
            {minimum: 0, maximum: 9999, fields: ['cost']}],
        calculations: [
            {operation: 'mean', inputs: trials, output: 'average', maximumMissing: 0, divisor: 3,
                digits: 2, missingValue: 'blank', trigger: 'change'},
            {operation: 'round', inputs: ['cost'], output: 'cost', digits: 0, trigger: 'change'},
            {operation: 'countChecked', inputs: ['yes'], output: 'total', trigger: 'change'}
        ]
    }};
    data.record = {trial1: '1', trial2: '2', trial3: '4', average: '2.3'};
    let attempts = 0;
    const {page, submit, close, dialogs} = await mount(browser, data, {
        dismiss: text => text === prompt && ++attempts === 1
    });
    const input = key => page.locator('#item-' + key);
    const next = page.locator('[data-step="next"]');
    const previous = page.locator('[data-step="previous"]');
    assert.equal(await next.textContent(), 'Next Page >>');
    assert.equal((await submit()).average, '2.3', 'Imported precision must survive an unrelated save');
    assert.equal(await input('average').isEditable(), false);
    await input('trial1').fill('2');
    assert.equal(await input('average').inputValue(), '2.67');
    await input('trial1').fill('');
    assert.equal(await input('average').inputValue(), '');
    await input('trial1').fill('invalid');
    assert.equal(await submit(), undefined);
    await input('trial1').fill('1');
    assert.equal(await input('average').inputValue(), '2.3', 'Reverting the edit must restore the original score');
    for (const invalid of ['-0.4', '9999.4']) {
        await input('cost').fill(invalid);
        await next.click();
        assert.match(dialogs.at(-1), /9999/);
        assert.equal(await input('cost').inputValue(), invalid);
    }
    await input('cost').fill('10000');
    await next.click();
    assert.match(dialogs.at(-1), /9999/);
    await input('cost').fill('12.50');
    await input('household').fill('7');
    assert.equal(await input('cost').inputValue(), '13');
    await next.click();
    assert.equal(attempts, 1);
    assert(await input('household').evaluate(node => node === document.activeElement));
    await next.click();
    assert.equal(await previous.textContent(), 'Previous Page');
    await input('yes').check();
    assert.equal(await input('total').inputValue(), '1');
    await input('yes').uncheck();
    await input('no').check();
    const confirmed = await submit();
    assert.equal(confirmed.total, '0');
    assert.equal(confirmed.confirmedRanges, 'household');
    assert.equal(attempts, 2, 'An unchanged accepted range was prompted twice');
    await previous.click();
    await input('household').fill('2');
    assert.equal((await submit()).confirmedRanges, undefined);
    await close();
    console.log('PASS imported precision, step labels, range rejection and retry, rounding and score recalculation');
}

async function rehabFlagReviewChecks(browser) {
    const data = synthetic();
    delete data.definition.visits;
    delete data.definition.completion;
    data.definition.actions = ['save', 'saveExit', 'exit'];
    const choice = {type: 'checkbox', page: 1, group: 'first'};
    data.definition.fields = {yes: choice, no: choice, another: {type: 'checkbox', page: 1},
        note: {type: 'text', page: 1}, total: {type: 'text', page: 1, readOnly: true}};
    data.definition.pages = [{label: 'One', items: Object.keys(data.definition.fields).map(key => ({kind: 'field', key}))}];
    data.context = {completionActions: [], nonstandardFlags: ['yes'], rehab: {calculations: [
        {operation: 'countChecked', inputs: ['yes', 'another'], output: 'total', trigger: 'change'}
    ]}};
    data.record = {yes: false, no: false, another: false, note: 'Original', total: '9'};
    data.issues = {yes: 'unrecognized'};
    const {page, submit, close, dialogs} = await mount(browser, data);
    const review = page.locator('#warning-yes button');
    const answers = () => page.evaluate(() => new FormData(document.getElementById('native-form')).getAll('yes'));
    try {
        assert.equal(await review.textContent(), 'Confirm unchecked');
        await page.locator('#item-note').fill('Unrelated edit');
        const unrelated = await submit();
        assert.equal(unrelated.yes, undefined);
        assert.equal(unrelated.total, '9');
        await page.locator('#item-another').check();
        assert.equal(await submit(), undefined);
        assert.match(dialogs.at(-1), /Review the stored choice/);
        await review.click();
        assert.deepEqual(await answers(), ['off']);
        const confirmed = await submit('[data-action="saveExit"]');
        assert.equal(confirmed.yes, 'off');
        assert.equal(confirmed.another, 'on');
        assert.equal(confirmed.total, '1');
        assert.equal(confirmed.note, 'Unrelated edit');
        assert.equal(await review.textContent(), 'Undo unchecked confirmation');
        await review.press('Enter');
        assert.deepEqual(await answers(), []);
        assert.equal(await submit(), undefined);
        await page.locator('#item-another').uncheck();
        assert.equal((await submit()).total, '9');
        await review.press('Space');
        assert.equal((await submit()).total, '0');
        await page.locator('#item-yes').check();
        assert.equal(await review.isDisabled(), true);
        assert.deepEqual(await answers(), ['on']);
        assert.equal((await submit()).total, '1');
        await page.locator('#item-yes').uncheck();
        assert.deepEqual(await answers(), []);
        assert.equal((await submit()).total, '9');
    } finally {
        await close();
    }
    const history = await mount(browser, {...data, readOnly: true});
    try {
        assert.equal(await history.page.locator('#warning-yes button').count(), 0);
        assert.equal(await history.page.locator('#item-yes').isDisabled(), true);
        assert.equal(await history.page.locator('#item-total').inputValue(), '9');
    } finally {
        await history.close();
    }
    console.log('PASS deliberate unchecked review, undo, changed positive, dependent score and read-only record');
}

async function checkRehabHistory(browser, data) {
    const note = 'Recorded answer '.repeat(9) + 'END';
    for (const type of ['text', 'textarea']) {
        const history = structuredClone(data);
        history.readOnly = true;
        history.context.sparse = false;
        history.definition.fields.note = {type, page: 1};
        history.record.note = note;
        const {page, close} = await mount(browser, history);
        try {
            const field = page.locator('#item-note');
            await page.waitForFunction(() => document.getElementById('item-note').readOnly);
            assert.equal(await field.getAttribute('data-binding'), 'note');
            await field.press(type === 'text' ? 'End' : 'Control+End');
            assert(await field.evaluate(node => document.activeElement === node &&
                (node.scrollLeft > 0 || node.scrollTop > 0)));
            await field.press('Backspace');
            await field.press('x');
            assert.equal(await field.inputValue(), note);
            assert.equal(await field.evaluate(node => new FormData(node.form).has('note')), false);
            assert(await page.locator('#item-a').isDisabled());
            assert.equal(await page.evaluate(() => window.posts.length), 0);
        } finally {
            await close();
        }
    }
}

async function rehabChecks(browser) {
    const data = synthetic();
    data.context = {layout: {sequential: 1, subjectHeight: 19, staticText: 1}, completionActions: ['save'],
        rules: {format: 1, language: 'json-logic', completionWhen: {'!==': [{var: 'action'}, 'save']}}};
    data.definition.actions = ['save', 'saveExit', 'exit'];
    delete data.definition.visits;
    delete data.definition.completion;
    Object.assign(data.definition.fields, {note: {type: 'text', page: 1}, a: {type: 'checkbox', group: 'one', page: 1}, b: {type: 'checkbox', group: 'one', page: 1}});
    for (const key of ['date', 'today', 'weight', 'c', 'd']) delete data.definition.fields[key];
    data.definition.pages[0].items = ['note', 'name', 'a', 'b'].map(key => ({kind: 'field', key}));
    data.definition.pages[1].items = [{kind: 'field', key: 'other'}];
    data.definition.pages.pop();
    await checkRehabHistory(browser, data);
    const {page, submit, dialogs, close} = await mount(browser, data);
    assert.equal(await page.locator('.static-text').textContent(), 'Example');
    assert.equal(await page.locator('#sheet').evaluate(n => n.style.getPropertyValue('--subject-height')), '19px');
    assert.equal(await page.locator('#pages').isVisible(), false);
    const ordinary = await submit();
    assert.equal(ordinary.nativePatch, undefined);
    assert.equal(ordinary.note, data.record.note);
    assert.equal(ordinary.name, 'Example');
    assert.equal(ordinary.confirmedIncomplete, '');
    assert.equal(dialogs.length, 1);
    await page.locator('[data-step="next"]').click();
    assert.equal(dialogs.length, 2);
    assert.equal(await page.locator('[data-step="next"]').isVisible(), false);
    await page.locator('#item-other').check();
    const exit = await submit('[data-action="saveExit"]');
    assert.equal(exit.confirmedIncomplete, 'true');
    assert.equal(exit.submit, 'exit');
    assert.equal(dialogs.length, 3, 'Previously accepted page was confirmed twice');
    await page.locator('[data-step="previous"]').click();
    await page.locator('#item-note').fill('Changed');
    await page.locator('[data-step="next"]').click();
    assert.equal(dialogs.length, 4, 'A change must invalidate earlier acknowledgement');
    await page.locator('[data-step="previous"]').click();
    await page.locator('#item-a').check();
    await page.locator('#item-b').check();
    assert.equal(await submit(), undefined);
    assert.equal(await page.locator('[aria-invalid=true]').count(), 2);
    await page.locator('#item-a').uncheck();
    assert.equal(await page.locator('[aria-invalid=true]').count(), 0);
    await close();
    data.context.rules.completionWhen = {'===': [{var: 'action'}, 'save']};
    const onSave = await mount(browser, data, {dismiss: prompt => prompt.includes('question')});
    await onSave.page.locator('[data-step="next"]').click();
    assert.equal(onSave.dialogs.length, 0);
    assert.equal(await onSave.submit(), undefined);
    assert.match(onSave.dialogs.at(-1), /question/);
    assert(await onSave.page.locator('#item-note').isVisible());
    await onSave.close();
    data.context.layout.directSave = 1;
    delete data.context.rules;
    data.context.completionActions = [];
    const direct = await mount(browser, data);
    assert.equal((await direct.submit()).submit, 'save');
    assert.equal(direct.dialogs.length, 0);
    assert.equal((await direct.submit('[data-action="saveExit"]')).submit, 'exit');
    assert.equal(direct.dialogs.length, 1);
    await direct.close();
    console.log('PASS ordinary posts, action-scoped completion, sequential page acknowledgement and revalidation');
}

async function autosaveChecks(browser) {
    let release, received;
    const started = new Promise(resolve => {received = resolve;});
    const first = new Promise(resolve => {release = resolve;});
    const requests = [];
    const data = synthetic();
    data.context.autosave = true;
    data.context.graphs = [{label: 'Chart two', urlKey: 'chartBUrl'}, {label: 'Chart one', urlKey: 'chartAUrl'}];
    const {page, close} = await mount(browser, data, {clock: true, xhr: async route => {
        requests.push({headers: route.request().headers(), params: Object.fromEntries(new URLSearchParams(route.request().postData()))});
        if (requests.length === 1) {
            received();
            await first;
            return route.fulfill({json: {formId: 101, structuredEditor: 'second', printUrl: '/report?id=101',
                chartAUrl: '/chart-a', chartBUrl: '/chart-b'}});
        }
        return route.fulfill({body: '<html>Expired</html>', contentType: 'text/html'});
    }});
    const note = page.locator('#item-note');
    assert.equal(await page.locator('.report').count(), 0);
    await note.fill('One');
    const request = page.waitForRequest('**/form/formname');
    await page.clock.runFor(20001);
    await Promise.all([request, started]);
    assert.equal(requests.length, 1);
    await note.fill('Two');
    await page.clock.runFor(20001);
    assert.equal(requests.length, 1);
    assert.equal(requests[0].headers['x-native-autosave'], '1');
    assert.deepEqual(JSON.parse(requests[0].params.nativePatch), {note: 'One'});
    release();
    await page.getByText(/New changes are still unsaved/).waitFor();
    assert.deepEqual(await page.locator('.report').allTextContents(), ['Chart two', 'Chart one']);
    await page.clock.runFor(10001);
    await page.getByText(/Could not confirm autosave/).waitFor();
    assert.equal(requests[1].params.formId, '101');
    assert.equal(requests[1].params.structuredEditor, 'second');
    assert.deepEqual(JSON.parse(requests[1].params.nativePatch), {note: 'Two'});
    await page.clock.runFor(60001);
    assert.equal(requests.length, 2, 'Do not blindly retry an ambiguous append');
    assert.equal(await note.inputValue(), 'Two');
    await close();
    let acknowledge;
    const wait = new Promise(resolve => {acknowledge = resolve;});
    const stale = await mount(browser, data, {clock: true, xhr: async route => {
        await wait;
        return route.fulfill({json: {formId: 102, reopenRequired: true}});
    }});
    const pending = stale.page.locator('#item-note');
    await pending.fill('Saved');
    const post = stale.page.waitForRequest('**/form/formname');
    await stale.page.clock.runFor(20001);
    await post;
    await pending.fill('Newer unsaved edit');
    acknowledge();
    await stale.page.getByText(/Autosaved revision 102.*Later edits.*unsaved/).waitFor();
    assert.equal(await pending.inputValue(), 'Newer unsaved edit');
    assert(await stale.page.locator('#native-form').evaluate(node => node.inert));
    assert.equal(await stale.page.locator('[name="structuredEditor"]').inputValue(), '');
    assert.equal(await stale.page.evaluate(() =>
        window.dispatchEvent(new Event('beforeunload', {cancelable: true}))), false);
    await stale.close();
    console.log('PASS autosave in-flight edits, rotated receipt, no concurrent writes and visible ambiguous failure');
}

async function calendarChecks(browser) {
    const data = synthetic();
    data.context.storageDateRange = {minYear: 1000, maxYear: 9999};
    data.context.dateKeys = ['date'];
    data.record.today = '29/02/2024';
    data.record.date = '2024/2/29';
    const {page, close, submit} = await mount(browser, data);
    await page.evaluate(() => {document.documentElement.lang = 'fr-CA';});
    const open = page.locator('[aria-label="Set today"]');
    const dialog = page.locator('#calendar');
    const draft = dialog.locator('#calendar-date');
    const accept = dialog.getByRole('button', {name: 'Set date'});
    await open.click();
    assert.equal(await draft.inputValue(), '2024-02-29');
    assert.equal(await dialog.locator('.flatpickr-day.selected').textContent(), '29');
    assert.match(await dialog.locator('option:checked').textContent(), /février/i);
    await dialog.locator('.flatpickr-day[aria-label*="28"]').first().click();
    assert.equal(await draft.inputValue(), '2024-02-28');
    await page.keyboard.press('Escape');
    await dialog.waitFor({state: 'detached'});
    assert.equal(await page.locator('#item-today').inputValue(), '29/02/2024');
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {});
    await open.click();
    for (const bad of ['2023-02-29', '0999-01-01', '', '2024-02-31', '2024-0', '2024-01-01x']) {
        await draft.fill(bad);
        await accept.click();
        assert(await dialog.isVisible(), bad);
        assert.equal(await draft.inputValue(), bad);
    }
    await draft.fill('2024-03-10');
    await draft.press('Enter');
    assert.equal(await page.locator('#item-today').inputValue(), '10/03/2024');
    await page.locator('[aria-label="Set date"]').click();
    assert.equal(await draft.inputValue(), '2024-02-29');
    await draft.fill('1899-12-31');
    await accept.click();
    assert(await dialog.isVisible(), 'A storage range must not widen the package range');
    await draft.fill('2024-03-09');
    await accept.click();
    assert.equal(await page.locator('#item-date').inputValue(), '2024/03/09');
    assert.deepEqual(JSON.parse((await submit()).nativePatch), {date: '2024/03/09', today: '10/03/2024'});
    await page.evaluate(() => {window.flatpickr = undefined;});
    await open.click();
    await page.getByText(/calendar could not be loaded/).waitFor();
    assert.equal(await page.locator('#item-today').inputValue(), '10/03/2024');
    assert.equal(await page.locator('.flatpickr-calendar').count(), 0);
    await close();
    const history = await mount(browser, {...data, readOnly: true});
    assert(await history.page.locator('[aria-label="Set today"]').isDisabled());
    assert.equal(await history.page.locator('.flatpickr-calendar').count(), 0);
    await history.close();
    console.log('PASS shared Flatpickr, locale, leap day, both date formats, limits, cancel, read-only and missing library');
}

async function measurementChecks(browser) {
    const data = synthetic();
    data.definition.fields.weight.measurement = 'WT';
    data.definition.pages[0].items.push({kind: 'caption', target: 'weight', items: ['Weight']});
    Object.assign(data.context, {measurementsUrl: '/measurement', demographicNo: 42, appointmentNo: 123});
    let saves = 0;
    const {page, close} = await mount(browser, data, {xhr: async route => {
        const req = route.request();
        const query = new URL(req.url()).searchParams;
        assert.equal(query.get('demographicNo'), '42');
        if (query.get('action') === 'getMeasurementsByType') {
            assert.equal(query.get('measurementType'), 'WT');
            return route.fulfill({json: {'2': {dataField: '4.2', measuringInstruction: 'kg <inert>',
                dateObserved: 1709164800000, dateObservedLocal: '2024-02-29'}}});
        }
        assert.equal(query.get('action'), 'saveMeasurement');
        assert.equal(query.get('appointmentNo'), '123');
        assert.equal(query.get('type'), 'WT');
        const params = new URLSearchParams(req.postData());
        assert.equal(params.get('value'), '5.2');
        assert.equal(params.get('instruction'), 'in kg');
        assert.equal(params.get('dateObserved'), '2024-02-29');
        saves++;
        return route.fulfill({json: {success: saves === 2}});
    }});
    const trigger = page.getByRole('button', {name: 'Weight', exact: true});
    const weight = page.locator('#item-weight');
    await trigger.click();
    const dialog = page.locator('#measurements');
    const prior = dialog.locator('.observation');
    await prior.waitFor();
    assert.match(await prior.textContent(), /kg <inert>.*2024-02-29/);
    await prior.click();
    await dialog.getByRole('button', {name: 'Save'}).click();
    assert.equal(await weight.inputValue(), '4.2');
    assert.equal(saves, 0, 'An imported observation must not be duplicated');
    await trigger.click();
    await dialog.locator('#currentMeasurementValue').fill('5.2');
    const observed = dialog.locator('#currentMeasurementObservationDate');
    const current = dialog.locator('#currentMeasurementValue');
    await current.fill('unknown');
    await dialog.getByRole('button', {name: 'Save'}).click();
    assert.equal(await current.getAttribute('aria-invalid'), 'true');
    assert.equal(await current.getAttribute('aria-describedby'), 'measurement-status');
    assert(await current.evaluate(node => document.activeElement === node));
    await current.fill('5.2');
    assert.equal(await current.getAttribute('aria-invalid'), null);
    assert.equal(await current.getAttribute('aria-describedby'), null);
    await observed.fill('2024-02-31');
    await dialog.getByRole('button', {name: 'Save'}).click();
    await dialog.getByText(/valid observation date/).waitFor();
    assert.equal(await observed.getAttribute('aria-invalid'), 'true');
    assert.equal(await observed.getAttribute('aria-describedby'), 'measurement-status');
    assert(await observed.evaluate(node => document.activeElement === node));
    assert.equal(saves, 0);
    await dialog.getByRole('button', {name: 'Select observation date'}).click();
    await page.locator('#calendar-date').fill('2024-02-29');
    await page.locator('#calendar').getByRole('button', {name: 'Set date'}).click();
    assert.equal(await observed.inputValue(), '2024-02-29');
    assert.equal(await observed.getAttribute('aria-invalid'), null);
    assert.equal(await observed.getAttribute('aria-describedby'), null);
    await dialog.getByRole('button', {name: 'Save'}).click();
    await dialog.getByText(/Could not confirm/).waitFor();
    assert.equal(await weight.inputValue(), '4.2');
    await dialog.getByRole('button', {name: 'Save'}).click();
    await dialog.waitFor({state: 'detached'});
    assert.equal(await weight.inputValue(), '5.2');
    await weight.fill('10');
    await weight.dblclick();
    assert.equal(await weight.inputValue(), '4.5');
    await close();
    console.log('PASS measured-value import without duplicate write, server calendar date, failed write recovery and conversion');
}

async function chartImportChecks(browser) {
    const data = synthetic();
    data.definition.fields.note.maxlength = 65535;
    Object.assign(data.context, {demographicNo: 42, importUrl: '/imports', textLimits: {note: {bytes: 65535}},
        imports: {note: [
            {label: 'History', method: 'fetchIssueNote', issueType: 'MEDHISTORY', singleLine: true},
            {label: 'Reminders', method: 'fetchIssueNote', issueType: 'REMINDERS', singleLine: false},
            {label: 'Allergies', method: 'fetchAllergies', noteType: 'Allergies'}
        ]}});
    const responses = [
        {json: {noteType: 'MEDHISTORY', note: '  History\r\n  of <br>   42'}},
        {json: {noteType: 'REMINDERS', note: 'A\r\nB\rC\n'}},
        {json: {noteType: 'Allergies', note: 'Allergies'}},
        {json: {noteType: 'MEDHISTORY', note: '   '}}, {status: 403}, {status: 503}, null,
        {json: {noteType: 'REMINDERS', note: 'Wrong section'}},
        {json: {noteType: 'Medications', note: 'Wrong section'}},
        {json: {noteType: 'MEDHISTORY'}},
        {json: {noteType: 'MEDHISTORY', note: 'é'}},
        {json: {noteType: 'MEDHISTORY', note: 'é'}}
    ];
    const requests = [];
    const {page, submit, close} = await mount(browser, data, {
        xhr: route => {
            const params = new URLSearchParams(route.request().postData());
            requests.push([params.get('method'), params.get('issueType'), params.get('demographicNo')]);
            const response = responses.shift();
            return response ? route.fulfill(response) : route.abort();
        }
    });
    const note = page.locator('#item-note');
    const append = async i => {
        await page.locator('[data-import]').nth(i).click();
        await page.locator('#importing[open]').waitFor({state: 'hidden'});
    };
    assert.deepEqual(requests, []);
    for (const i of [0, 1, 2]) await append(i);
    assert.deepEqual(requests, [['fetchIssueNote', 'MEDHISTORY', '42'], ['fetchIssueNote', 'REMINDERS', '42'],
        ['fetchAllergies', null, '42']]);
    const expected = 'Initial\nHistory of <br> 42\nA\nB\nC\nAllergies';
    assert.equal(await note.inputValue(), expected);
    await append(0);
    assert.match(await page.locator('#status').textContent(), /No matching chart/);
    for (const i of [0, 0, 0, 0, 2, 0]) {
        await append(i);
        assert.match(await page.locator('#status.alert-danger').textContent(), /could not be imported/);
        assert.equal(await note.inputValue(), expected);
    }
    const boundary = 'é'.repeat(32766);
    await note.fill(boundary + '!');
    await append(0);
    assert.match(await page.locator('#status.alert-danger').textContent(), /exceed the field size/);
    assert.equal(await note.inputValue(), boundary + '!');
    await note.fill(boundary + 'éé');
    assert.equal(await submit(), undefined);
    assert.equal(await note.inputValue(), boundary + 'éé');
    await note.fill(boundary);
    await append(0);
    assert.equal(JSON.parse((await submit()).nativePatch).note, boundary + '\né');
    assert.deepEqual(responses, []);
    await close();

    data.context.textLimits.note = {characters: 255};
    const imported = await mount(browser, data);
    const old = imported.page.locator('#item-note');
    const maximum = 'é'.repeat(254) + '𝄞';
    await old.fill(maximum + '!');
    assert.equal(await imported.submit(), undefined);
    await old.fill(maximum);
    assert.equal(JSON.parse((await imported.submit()).nativePatch).note, maximum);
    await imported.close();
    for (const limits of [null, [], {missing: {bytes: 5}}, {note: {}}, {note: {bytes: 1, characters: 2}},
        {note: {characters: -1}}, {note: {bytes: 1.5}}]) {
        data.context.textLimits = limits;
        const invalid = await mount(browser, data, {invalid: true});
        await invalid.close();
    }
    console.log('PASS chart section identity, preference, denied/failed reads, exact byte and character limits');
}

async function delayedChartChecks(browser) {
    const data = synthetic();
    data.definition.fields.weight.measurement = 'WT';
    data.definition.pages[0].items.push({kind: 'caption', target: 'weight', items: ['Weight']},
        {kind: 'label', target: 'note', items: ['Clinical history']});
    Object.assign(data.context, {clinicTimeZone: 'America/Toronto', birthDateUnavailable: true,
        measurementsUrl: '/measurement', demographicNo: 42, importUrl: '/import',
        imports: {note: [{method: 'history', label: 'Import history'}]}});
    let reads = 0, saves = 0, matches = 0;
    const {page, close} = await mount(browser, data, {
        dismiss: text => text.startsWith('A matching measurement') && ++matches === 1,
        xhr: async route => {
            const request = route.request();
            const url = new URL(request.url());
            if (url.pathname === '/import') {
                await page.evaluate(() => { document.getElementById('native-form').inert = true; });
                return route.fulfill({json: {note: 'Late history'}});
            }
            if (url.searchParams.get('action') === 'getMeasurementsByType') {
                reads++;
                if (reads === 1) return route.fulfill({json: {'-1': 'No Results Found'}});
                if (reads === 2) return route.abort();
                return route.fulfill({json: {17: {dataField: '5.2', measuringInstruction: 'in kg', dateObservedLocal: '2024-03-01'}}});
            }
            assert.equal(url.searchParams.get('action'), 'saveMeasurement');
            const params = new URLSearchParams(request.postData());
            assert.equal(params.get('dateObserved'), '2024-03-01');
            saves++;
            if (saves === 1 || saves === 3) return route.abort();
            if (saves === 2) return route.fulfill({json: {success: true}});
            await page.evaluate(() => { document.getElementById('native-form').inert = true; });
            return route.fulfill({json: {success: true}});
        }
    });
    await page.getByText(/chart birth date is missing/).waitFor();
    const note = page.getByRole('textbox', {name: 'Clinical history', exact: true});
    assert.equal(await note.inputValue(), 'Initial');
    await page.clock.setFixedTime(new Date('2024-03-01T04:59:59Z'));
    await page.locator('#item-today').dblclick();
    assert.equal(await page.locator('#item-today').inputValue(), '29/02/2024');
    await page.locator('#item-today').dblclick();
    await page.clock.setFixedTime(new Date('2024-03-01T05:00:01Z'));
    await page.locator('#item-today').dblclick();
    assert.equal(await page.locator('#item-today').inputValue(), '01/03/2024');
    await page.locator('[data-import]').click();
    await page.getByText(/no longer editable.*No changes/).waitFor();
    assert.equal(await page.locator('#item-note').inputValue(), 'Initial');
    await page.evaluate(() => { document.getElementById('native-form').inert = false; });
    const trigger = page.getByRole('button', {name: 'Weight', exact: true});
    const save = page.locator('#measurements').getByRole('button', {name: 'Save'});
    const value = page.locator('#currentMeasurementValue');
    const answer = page.locator('#item-weight');
    await trigger.click();
    await value.fill('5.2');
    assert.equal(await page.locator('#currentMeasurementObservationDate').inputValue(), '2024-03-01');
    await save.click();
    await page.getByText(/Could not confirm/).waitFor();
    await save.click();
    await page.waitForFunction(() => !document.getElementById('measurements').inert);
    assert.equal(saves, 1, 'A failed reconciliation read must not trigger a duplicate write');
    await save.click();
    await page.waitForFunction(() => !document.getElementById('measurements').inert);
    assert.equal(matches, 1, 'Clinician declined the first chart match');
    assert.equal(saves, 1, 'A declined match must not trigger another write');
    await save.click();
    await page.locator('#measurements').waitFor({state: 'detached'});
    assert.equal(await answer.inputValue(), '5.2');
    assert.equal(saves, 1, 'Reused the matching chart entry after a lost response');
    assert.equal(matches, 2, 'Declining a chart match preserves the reconciliation requirement');
    await trigger.click();
    await value.fill('5.2');
    await save.click();
    await page.locator('#measurements').waitFor({state: 'detached'});
    assert.equal(saves, 2, 'An accepted chart match must not prevent a distinct later observation');
    assert.equal(matches, 2);
    await trigger.click();
    await value.fill('6.5');
    await save.click();
    await page.getByText(/Could not confirm/).waitFor();
    await save.click();
    await page.getByText(/chart measurement was saved.*answer was not recorded/).waitFor();
    assert.equal(saves, 4, 'A missing measurement can be retried after a successful reread and confirmation');
    assert.equal(await answer.inputValue(), '5.2', 'A late chart save cannot edit a locked form');
    await close();
    console.log('PASS visible labels, chart warnings, clinic midnight, locked forms and lost measurement reply recovery');
}

async function calculationChecks(browser) {
    const data = synthetic();
    const fields = {height: 'text', mass: 'text', index: 'text', anchor: 'text', due: 'text', birth: 'text',
        age: 'text', gestation: 'text', custom: 'textarea', info: 'text', yes: 'checkbox', no: 'checkbox'};
    for (const [key, type] of Object.entries(fields)) {
        data.definition.fields[key] = {type, page: 1};
        data.definition.pages[0].items.push({kind: 'field', key});
    }
    Object.assign(data.record, {height: '180', mass: '80', birth: '29/02/2000', anchor: '01/01/2024', custom: 'Prior text'});
    data.context.calculations = [
        {operation: 'bmi', target: 'index', inputs: ['height', 'mass']},
        {operation: 'addDays', target: 'due', days: 280, inputs: ['anchor']},
        {operation: 'ageInYears', target: 'age', inputs: ['birth', 'due']},
        {operation: 'gestationalAge', target: 'gestation', inputs: ['due', 'anchor'], days: 280},
        {operation: 'setText', target: 'info', inputs: [], text: 'Selected note'}
    ];
    data.context.multiSelect = {key: 'custom', label: 'Choose', options: [{label: 'Known', value: 'Known'}]};
    data.context.exclusiveGroups = [['yes', 'no']];
    data.context.bulkChoices = [{label: 'Set negative', before: 'no', keys: ['no']}];
    data.context.dependencies = [{target: 'info', all: ['yes'], none: ['no']}];
    const {page, dialogs, submit, close} = await mount(browser, data);
    for (const [key, result] of Object.entries({index: '24.7', due: '07/10/2024', age: '24', gestation: '0w/0d'})) {
        const control = page.locator('#item-' + key);
        await control.dblclick();
        assert.equal(await control.inputValue(), result);
    }
    await page.locator('#item-anchor').fill('31/12/2023');
    await page.locator('#item-gestation').dblclick();
    assert.match(dialogs.at(-1), /Cannot calculate/);
    assert.equal(await page.locator('#item-gestation').inputValue(), '0w/0d');
    await page.locator('.native-multi').click();
    await page.locator('#multiple-choice input').check();
    await page.getByRole('button', {name: 'Okay'}).click();
    assert.equal(await page.locator('#item-custom').inputValue(), 'Prior text,Known');
    const info = page.locator('#item-info');
    assert(await info.isDisabled());
    await page.locator('#item-yes').check();
    await info.dblclick();
    assert.equal(await info.inputValue(), 'Selected note');
    await page.locator('.native-bulk').click();
    assert(await page.locator('#item-no').isChecked());
    assert.equal(await info.inputValue(), 'Selected note');
    assert.equal(await submit(), undefined);
    assert.match(dialogs.at(-1), /conflicts/);
    await info.fill('');
    assert(await info.isDisabled());
    assert.equal(JSON.parse((await submit()).nativePatch).info, '');
    await close();
    console.log('PASS manual calculations, calendar boundaries, unknown choice preservation, dependencies and bulk changes');
}

async function scoreChecks(browser) {
    const data = synthetic();
    data.definition.pages = [{label: 'One', items: [
        {kind: 'field', key: 'a'}, {kind: 'field', key: 'b'},
        {kind: 'field', key: 'total'}, {kind: 'calculate', target: 'total'}
    ]}];
    data.definition.fields = {a: {type: 'checkbox', page: 1, group: 'one'},
        b: {type: 'checkbox', page: 1, group: 'one'}, total: {type: 'text', page: 1, valueType: 'decimal', maxlength: 2}};
    delete data.definition.completion;
    delete data.definition.visits;
    data.record = {a: false, b: false, total: '17'};
    data.context = {scoring: {format: 1, operation: 'weightedSum', label: 'Calculate', output: 'total',
        inputs: ['a', 'b'], weights: [3, 0]}};
    const {page, submit, dialogs, close} = await mount(browser, data);
    assert.equal((await submit()).total, '17', 'Preserve untouched historical score');
    await page.locator('#item-a').check();
    assert.equal(await submit(), undefined);
    assert.match(dialogs.at(-1), /score differs/);
    await page.locator('.calculate').click();
    assert.equal((await submit()).total, '3');
    await page.locator('#item-a').uncheck();
    await page.locator('.calculate').click();
    assert.equal((await submit()).total, '0');
    await close();
    const reviewed = structuredClone(data);
    reviewed.context.rehab = {};
    reviewed.context.nonstandardFlags = ['a'];
    reviewed.issues = {a: 'unrecognized'};
    const review = await mount(browser, reviewed);
    try {
        await review.page.locator('#warning-a button').click();
        assert.equal(await review.submit(), undefined);
        assert.match(review.dialogs.at(-1), /score differs/);
        await review.page.locator('.calculate').click();
        const confirmed = await review.submit();
        assert.equal(confirmed.a, 'off');
        assert.equal(confirmed.total, '0');
    } finally {
        await review.close();
    }
    const malformed = structuredClone(data);
    malformed.context.scoring.inputs.pop();
    malformed.context.scoring.weights.pop();
    await (await mount(browser, malformed, {invalid: true})).close();
    console.log('PASS explicit scoring, unchanged history, inconsistent results, partial groups and empty selection');
}

async function groupedPrintChecks(browser) {
    const data = synthetic();
    const notices = Array.from({length: 450}, (_, i) => 'Stored topic ' + i);
    const coverage = {
        indexes: notices.map((_, i) => i), title: 'Avis', detail: 'Contenu enregistré',
        caption: 'Non abordé', cancel: 'Annuler', proceed: 'Continuer',
        unavailable: 'Indisponible', reason: 'Document indisponible'
    };
    Object.assign(data.context, {autosave: true, printUrl: '/reports/current',
        printOmissions: [...notices, 'Not Discussed <stored>'], printDisclosure: coverage});
    const {page, close} = await mount(browser, data, {clock: true, xhr: route => route.fulfill({
        json: {formId: 100, structuredEditor: 'new', printUrl: '/reports/next', printOmissions: ['Other']}
    })});
    await page.evaluate(() => {
        window.requests = [];
        window.open = url => {
            window.requests.push(url);
            return {};
        };
    });
    const print = page.locator('[data-action="browserPrint"]');
    const dialog = page.locator('#print-coverage');
    const summary = dialog.locator('summary');
    await print.click();
    assert.equal(await dialog.getAttribute('aria-label'), 'Avis');
    assert.deepEqual(await dialog.locator('li:visible').allTextContents(), ['Not Discussed <stored>']);
    assert.equal(await summary.textContent(), 'Non abordé (450)');
    await summary.press('Enter');
    assert.deepEqual(await dialog.locator('details li:visible').allTextContents(), notices);
    await dialog.getByRole('button', {name: 'Annuler'}).click();
    await dialog.waitFor({state: 'detached'});
    assert.deepEqual(await page.evaluate(() => window.requests), []);
    await print.click();
    await dialog.getByRole('button', {name: 'Continuer'}).click();
    await dialog.waitFor({state: 'detached'});
    assert.deepEqual(await page.evaluate(() => window.requests), ['/reports/current']);
    await page.locator('#item-note').fill('Updated');
    await page.clock.runFor(20001);
    await page.getByText(/Autosaved at/).waitFor();
    await print.click();
    assert.equal(await summary.count(), 0);
    assert.deepEqual(await dialog.locator('li').allTextContents(), ['Other']);
    await dialog.getByRole('button', {name: 'Continue to print'}).click();
    assert.deepEqual(await page.evaluate(() => window.requests), ['/reports/current', '/reports/next']);
    await close();

    data.readOnly = true;
    data.context.printCorrectionUnavailable = true;
    for (const labels of [[], ['One saved answer']]) {
        data.context.printOmissions = labels;
        data.context.printDisclosure = {...coverage, indexes: labels.map((_, i) => i)};
        const history = await mount(browser, data);
        const saved = history.page.locator('#print-coverage');
        await history.page.evaluate(() => { window.open = () => { throw new Error('Unexpected report'); }; });
        await history.page.locator('[data-action="browserPrint"]').click();
        assert.equal(await saved.getAttribute('aria-label'), 'Indisponible');
        assert(await saved.getByText('Document indisponible').isVisible());
        assert.deepEqual(await saved.locator('li:visible').allTextContents(), labels);
        assert.equal(await saved.getByRole('button').count(), 1);
        await saved.getByRole('button', {name: 'Annuler'}).click();
        await saved.waitFor({state: 'detached'});
        assert.equal(await history.page.locator('#item-note').inputValue(), data.record.note);
        await history.close();
    }
    data.context.printDisclosure.indexes = [0, 0];
    await (await mount(browser, data, {invalid: true})).close();
    console.log('PASS translated grouped print disclosures, keyboard expansion, saved coverage and unavailable reprints');
}

async function printCoverageChecks(browser) {
    const data = synthetic();
    data.record.note = 'Value must stay in chart';
    Object.assign(data.context, {autosave: true, printUrl: '/reports/current', printOmissions: ['Answer <one>', 'Notes'],
        graphs: [{label: 'Graph', urlKey: 'plotUrl'}], plotUrl: '/plot'});
    const {page, close} = await mount(browser, data, {clock: true, xhr: route => route.fulfill({
        json: {formId: 100, structuredEditor: 'new', printUrl: '/reports/new', printOmissions: []}
    })});
    await page.evaluate(() => {
        window.requests = [];
        window.open = url => {
            window.requests.push(url);
            return {};
        };
    });
    await page.locator('.report').click();
    assert.deepEqual(await page.evaluate(() => window.requests), ['/plot']);
    const print = page.locator('[data-action="browserPrint"]');
    const note = page.locator('#item-note');
    const assertChartNote = async stage => {
        assert(await note.isVisible(), `Chart note hidden ${stage}`);
        assert.equal(await note.inputValue(), data.record.note, `Chart note changed ${stage}`);
    };
    await assertChartNote('before Print');
    await print.click();
    const dialog = page.locator('#print-coverage');
    assert.deepEqual(await dialog.locator('li').allTextContents(), ['Answer <one>', 'Notes']);
    assert.doesNotMatch(await dialog.textContent(), /Value must stay in chart/);
    await dialog.getByRole('button', {name: 'Cancel'}).click();
    await dialog.waitFor({state: 'detached'});
    assert.deepEqual(await page.evaluate(() => window.requests), ['/plot']);
    await assertChartNote('after Cancel');
    await print.click();
    await dialog.getByRole('button', {name: 'Continue to print'}).click();
    await dialog.waitFor({state: 'detached'});
    assert.deepEqual(await page.evaluate(() => window.requests), ['/plot', '/reports/current']);
    await assertChartNote('after Continue to print');
    await note.fill('');
    await page.clock.runFor(20001);
    await page.getByText(/Autosaved at/).waitFor();
    await print.click();
    assert.equal(await dialog.count(), 0);
    assert.deepEqual(await page.evaluate(() => window.requests), ['/plot', '/reports/current', '/reports/new']);
    await close();
    console.log('PASS print dialog lists labels only, chart note stays visible and unchanged after Cancel and Continue, graph isolation and refreshed coverage');
}

async function nativeBrowserChecks(browser) {
    await geometryChecks(browser);
    await documentReportChecks(browser);
    await timingChecks(browser);
    await annualChecks(browser);
    await growthChecks(browser);
    await antenatalChecks(browser);
    await catalogueChecks(browser);
    await labRowChecks(browser);
    await observationChecks(browser);
    await orderChecks(browser);
    await calendarChecks(browser);
    await printCoverageChecks(browser);
    await groupedPrintChecks(browser);
    await patchChecks(browser);
    await textCounterChecks(browser);
    await workflowChecks(browser);
    await rehabCalculationChecks(browser);
    await rehabFlagReviewChecks(browser);
    await rehabChecks(browser);
    await require('./native-manual-save-browser-checks.cjs')(browser, mount);
    await autosaveChecks(browser);
    await measurementChecks(browser);
    await chartImportChecks(browser);
    await delayedChartChecks(browser);
    await calculationChecks(browser);
    await scoreChecks(browser);
    for (const bad of [{storageDateRange: {minYear: 1900, maxYear: 1600}},
        {storageDateRange: {minYear: 1500, maxYear: 1700}}, {rules: {format: 1, language: 'json-logic', completionWhen: {var: 'fields.missing'}}},
        {graphs: [{label: 'Unavailable', urlKey: 'notesUrl'}]},
        {graphs: [{label: 'Report', urlKey: 'reportUrl'}], reportUrl: 'https://other.invalid'},
        {layout: {subjectHeight: '19px'}}, {layout: {unknown: 1}}, {notesUrl: '//example.invalid/'},
        {pageNumber: 0}, {printUrl: 'javascript:void(0)'}, {layout: {answerHeight: 10001}}]) {
        const test = await mount(browser, {...synthetic(), context: {...context, ...bad}}, {invalid: true});
        await test.close();
    }
    console.log('PASS invalid layout sizes, unknown metrics, page bounds and unsafe links fail closed');
}
module.exports = nativeBrowserChecks;
module.exports.pinnedAssets = pinnedAssets;
module.exports.mount = mount;
module.exports.hostChoices = hostChoices;
module.exports.projectGeometry = projectGeometry;
module.exports.guideVariants = guideVariants;
module.exports.guideContext = guideContext;
const syntheticRowDetails = Object.freeze({
    clientAge: '25 years', clientSex: 'F', formDate: '2026/03/01',
    clientName: 'Synthetic client', clientAddress: 'Client address', clientDOB: '2010/01/31',
    providerName: 'Synthetic provider',
    clinicName: 'Synthetic clinic', clinicAddress: 'Clinic address', clinicCity: 'City',
    clinicPhone: '123', clinicFax: '456', clinicPC: 'Postal code',
    reqProvName: 'Ordering clinician', familyProvider: 'Family provider', familyTitle: 'Family Physician:',
    practitionerNo: '123', healthNumber: '456', version: 'AB', province: 'ON', hcType: 'ON',
    patientAddress: 'Patient address', patientCity: 'Patient city', patientPC: 'Patient postal',
    phoneNumber: '123', patientChartNo: '42'
});
// Reproduce the host projection in both package and page trials. The package
// describes the bindings. The test host supplies the clinician and action URLs.
function applySyntheticRow(context, workflow, navigation) {
    context.rowDetails = syntheticRowDetails;
    if (workflow.observations) {
        context.observations = workflow.observations;
        context.orderUrl = '/form/order';
        context.referenceUrl = '/form/reference';
    }
    if (workflow.growth) context.growth = {...workflow.growth, sex: 'F', birthDate: '2020/02/29'};
    if (navigation.actionField) {
        assert.equal(workflow.order?.directory, true);
        context.choiceLists = hostChoices(navigation.actionField);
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
    if (navigation.plannerLabel) context.plannerUrl = '/planner';
}
module.exports.applySyntheticRow = applySyntheticRow;
module.exports.iconPath = iconPath;
module.exports.loadStyles = loadStyles;
