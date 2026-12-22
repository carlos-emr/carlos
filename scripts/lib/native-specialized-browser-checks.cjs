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

// Render the same inert frame and integrity-pinned assets as the specialized clinical controllers.
// All records, permissions and browser postbacks are synthetic. No database or external traffic.
const assert = require('node:assert/strict');
const {readFileSync, writeFileSync} = require('node:fs');
const {join} = require('node:path');
const {iconPath, pinnedAssets} = require('./native-form-browser-checks.cjs');
const {renderCsrfGuardTemplate} = require('./csrfguard-template.js');
const root = join(__dirname, '../../src/main/webapp');

function frame(formClass, action) {
    const code = readFileSync(join(root, 'WEB-INF/jsp/form/structured/specialized.jsp'), 'utf8')
        .replace(/<c:if test="([^"]*)">([\s\S]*?)<\/c:if>/g,
            (_, test, html) => test.includes("frame.formClass() eq '" + formClass + "'") ? html : '');
    const body = code.slice(code.indexOf('<body>'), code.indexOf('</body>'))
        .replace(/\$\{[^}]+}/g, '').replace('action="/"', 'action="/' + action + '"');
    assert(body.includes('structuredEditor') && body.includes('id="native-form"'));
    const shared = readFileSync(join(root, 'WEB-INF/jsp/includes/global-head.jspf'), 'utf8');
    const sharedStyles = [...shared.matchAll(/href="[^"]*?\}\/([^"]+\.css)"/g)].map(m => m[1]);
    const assets = new Map();
    const lines = sharedStyles.map(file => {
        assets.set('/' + file, join(root, file));
        return '<link rel="stylesheet" href="/' + file + '">';
    });
    for (const [url, {script, path, integrity}] of pinnedAssets(code)) {
        assets.set('/' + url, path);
        lines.push(script ? '<script defer src="/' + url + '" integrity="' + integrity + '"></script>' :
            '<link rel="stylesheet" href="/' + url + '" integrity="' + integrity + '">');
    }
    assert(assets.has('/js/native-forms/specialized.js?v=2'));
    if (formClass === 'VTForm') {
        assert(assets.has('/js/native-forms/observations.js?v=2'));
        assert(assets.has('/form/form-completion.js?v=3'));
    }
    return {assets, html: '<!doctype html><html lang="en"><head><meta charset="UTF-8">' +
            lines.join('\n') + '</head>' + body + '</body></html>'};
}

async function mountSpecialized(browser, formClass, action, payload, {capturePosts = true} = {}) {
    const {assets, html} = frame(formClass, action);
    const page = await browser.newPage({viewport: {width: 1280, height: 960}, locale: 'en-CA',
        timezoneId: 'America/Toronto', deviceScaleFactor: 1});
    const errors = [];
    page.on('pageerror', e => errors.push(e.message));
    page.setDefaultTimeout(15000);
    await page.addInitScript(({data, capturePosts}) => {
        if (location.pathname !== '/form/launch') return;
        document.addEventListener('DOMContentLoaded', () => {
            document.getElementById('structured-data').dataset.payload = data;
            const form = document.getElementById('native-form');
            form.elements.namedItem('structuredEditor').value = 'synthetic';
            if (!capturePosts) return;
            window.posts = [];
            form.addEventListener('submit', event => {
                event.preventDefault();
                window.posts.push([...new FormData(form, event.submitter)]);
            });
        }, {once: true});
    }, {data: JSON.stringify(payload), capturePosts});
    await page.route('**/*', async route => {
        const request = route.request();
        const url = new URL(request.url());
        if (request.method() === 'GET' && url.origin === 'http://fixture.invalid') {
            if (url.pathname === '/form/launch') return route.fulfill({contentType: 'text/html', body: html});
            const file = assets.get(url.pathname + url.search) ?? iconPath(request);
            if (file) return route.fulfill({path: file});
        }
        errors.push('Unapproved clinical request ' + request.resourceType());
        return route.abort();
    });
    await page.goto('http://fixture.invalid/form/launch');
    await page.evaluate(() => document.fonts.ready);
    const close = async () => {
        await page.close();
        assert.deepEqual(errors, []);
    };
    if (await page.locator('#native-form').evaluate(node => node.inert)) {
        const message = await page.locator('#status').textContent();
        await close();
        throw new Error(message);
    }
    return {page, close};
}

function medicationFixture(workflow) {
    return {layout: workflow.review, name: 'Demo, Synthetic', provider: 'Example, Pharmacist',
        editProvider: true, allergies: 'NKDA', warnings: [], removed: [], review: 'synthetic',
        submission: 'fixture', rows: [{id: '9', version: 'one', what: 'SYNTHETIC', how: 'Check display',
            instruction: 'First\nSecond', use: 'Use', unconfirmedUnit: true, writtenQuantity: '5',
            chartQuantity: '10', writtenRepeats: '1', repeat: '2'}]};
}

async function checkVascularExamDetails(browser, path, open, readOnly) {
    const original = {FTDate: '2024-06-01', FTComments: 'Foot note', iDate: '2024-06-02', iComments: 'Eye note'};
    const record = {...open.record, ...original, value_DMValue_: false, value_PVDValue_: false};
    const {page, close} = await mountSpecialized(browser, 'VTForm', path, {...open, readOnly, record});
    try {
        const field = key => page.locator('#item-' + key);
        const examination = page.getByRole('button', {name: 'Examination >>', exact: true});
        await page.locator('[data-region=showDetailTitle] button').click();
        assert.equal(await field('FTComments').isVisible(), false);
        await examination.click();
        for (const [key, value] of Object.entries(original)) {
            assert.equal(await field(key).isVisible(), true);
            assert.equal(await field(key).inputValue(), value);
            assert.equal(await field(key).isEditable(), !readOnly);
        }
        for (const key of ['value_FTNeValue_', 'value_iDiaValue_', 'value_HbA1Value_', 'value_DiaCValue_']) {
            assert.equal(await field(key).isDisabled(), true);
        }
        if (readOnly) {
            assert.deepEqual(await page.evaluate(() => window.posts), []);
            return;
        }
        const edited = {FTDate: '2025-03-03', FTComments: 'Revised foot', iDate: '2025-03-04', iComments: 'Revised eye'};
        for (const [key, value] of Object.entries(edited)) await field(key).fill(value);
        await field('value_DMValue_').check();
        await field('value_DMValue_').uncheck();
        await examination.click();
        for (const [key, value] of Object.entries(edited)) assert.equal(await field(key).inputValue(), value);
        await page.locator('button[data-action=save]:visible').first().click();
        const posts = await page.evaluate(() => window.posts);
        assert.equal(posts.length, 1);
        const entries = new URLSearchParams(posts[0]);
        assert.deepEqual(entries.getAll('submit'), ['save']);
        assert.deepEqual(JSON.parse(entries.get('nativePatch')), edited);
    } finally {
        await close();
    }
}

async function checkVascularSubmission(page) {
    const form = page.locator('#native-form');
    const plan = page.locator('#item-value_plan_');
    const save = page.locator('button[data-action=save]:visible').first();
    const warning = page.locator('#status.alert-danger');
    const dirty = () => page.evaluate(() => !window.dispatchEvent(new Event('beforeunload', {cancelable: true})));
    const edit = 'Edited plan';
    await page.locator('[data-region=showDetailTitle] button').click();
    assert.equal(await dirty(), false);
    await plan.fill(edit);
    await plan.blur();
    assert.equal(await dirty(), true);
    async function expectRetry(message) {
        await save.click();
        assert.equal(await warning.isVisible(), true);
        assert.match(await warning.textContent(), message);
        assert.equal(await plan.inputValue(), edit);
        assert.equal(await plan.isEditable(), true);
        assert.equal(await dirty(), true);
        assert.equal(await form.evaluate(node => node.inert), false);
        assert.deepEqual(await form.locator(':scope > input[type=hidden]').evaluateAll(
            inputs => inputs.map(input => [input.name, input.value])), [['structuredEditor', 'synthetic']]);
    }
    await plan.evaluate(field => field.setCustomValidity('Synthetic constraint'));
    await expectRetry(/Review the form/);
    await plan.evaluate(field => field.setCustomValidity(''));
    await form.evaluate(node => {
        node.reportValidity = () => {
            delete node.reportValidity;
            throw new Error('Synthetic validation failure');
        };
    });
    await expectRetry(/Could not submit/);
    // Cancel after the form listener, as a page-level submit guard would.
    await page.evaluate(() => window.addEventListener('submit', event => event.preventDefault(), {once: true}));
    await expectRetry(/Submission cancelled/);

    const latest = 'Edited after retry & reviewed';
    await plan.fill(latest);
    await prepareVascularPost(page);
    await postVascular(page, 'save', latest, {status: 204});
    await blockedVascular(page, latest);
}

const vtOrigin = 'http://fixture.invalid';
const vtTarget = vtOrigin + '/form/SubmitForm';
const vtSaved = {patient: 555005, source: 1, action: 'save', formId: 73};
const vtExited = {...vtSaved, action: 'exit', reference: 'See Vascular Tracker Template'};
const vtDraft = 'Pending & reviewed É';
const vtMarkup = '<em id="vt-response-markup">plain text</em>';
const vtDirty = page => page.evaluate(() => !window.dispatchEvent(new Event('beforeunload', {cancelable: true})));

async function prepareVascularPost(page) {
    // Install the production capture hook after load. Its token must accompany the sparse patch.
    const content = renderCsrfGuardTemplate({host: 'fixture.invalid', token: 'vt-token'});
    await page.addScriptTag({content});
    await page.evaluate(() => {
        window.worksheetCloses = 0;
        window.close = () => window.worksheetCloses++;
    });
}

async function postVascular(page, action, plan, reply, pending) {
    const form = page.locator('#native-form');
    const control = action === 'exit' ? 'saveExit' : 'save';
    const button = page.locator('button[data-action=' + control + ']:visible').first();
    const confirmations = [];
    if (action === 'exit') page.once('dialog', dialog => {
        confirmations.push(dialog.type());
        return dialog.accept();
    });
    await page.evaluate(() => {
        window.worksheetHook = null;
        window.addEventListener('submit', event => {
            window.worksheetHook = [event instanceof SubmitEvent, event.bubbles, event.cancelable, event.target.id];
        }, {once: true});
    });
    const {promise, resolve} = Promise.withResolvers();
    await page.route(vtTarget, async route => {
        await promise;
        return route.fulfill(reply);
    }, {times: 1});
    try {
        const [request] = await Promise.all([page.waitForRequest(vtTarget), button.click()]);
        assert.deepEqual(confirmations, action === 'exit' ? ['confirm'] : []);
        assert.equal(request.method(), 'POST');
        assert.equal(request.resourceType(), 'xhr');
        assert.equal(request.headers()['x-native-manual'], '1');
        assert.equal(request.headers()['x-native-autosave'], undefined);
        assert.equal(request.headers()['csrf-token'], 'vt-token');
        assert.match(request.headers()['content-type'], /^application\/x-www-form-urlencoded/i);
        const values = new URLSearchParams(request.postData());
        for (const [key, value] of Object.entries({
            structuredEditor: 'synthetic', 'value(formName)': 'VTForm', demographic_no: '555005',
            formId: '1', submit: action, nativeRevision: '1', nativePatch: JSON.stringify({value_plan_: plan}),
            'CSRF-TOKEN': 'vt-token'
        })) assert.deepEqual(values.getAll(key), [value], key);
        assert.deepEqual(await page.evaluate(() => window.worksheetHook), [true, true, true, 'native-form']);
        assert.equal(await form.evaluate(node => node.inert), true);
        assert.equal(await form.evaluate(node => node.dispatchEvent(new Event('submit', {cancelable: true}))), false);
        if (pending) await pending();
    } finally {
        resolve();
    }
}

async function blockedVascular(page, value, reason = /could not confirm/i) {
    const warning = page.locator('#status.alert-danger');
    await warning.filter({hasText: reason}).waitFor();
    assert.doesNotMatch(await warning.textContent(), /vt-response-markup|Saved revision/);
    assert.equal(page.url(), vtOrigin + '/form/launch');
    assert.equal(await page.locator('#native-form').evaluate(form => form.inert), false);
    const plan = page.locator('#item-value_plan_');
    assert(await plan.isVisible());
    assert.equal(await plan.inputValue(), value);
    assert.equal(await plan.evaluate(field => {
        field.select();
        return field.selectionStart === 0 && field.selectionEnd === field.value.length;
    }), true);
    assert.equal(await vtDirty(page), true);
    for (const action of ['save', 'saveExit']) {
        const controls = page.locator('button[data-action=' + action + ']');
        assert(await controls.evaluateAll(buttons => buttons.length > 0 && buttons.every(button => button.disabled)));
    }
    // A scripted submit cannot bypass the disabled actions. Any second POST is an unapproved request.
    assert.equal(await page.locator('#native-form').evaluate(form =>
        form.dispatchEvent(new SubmitEvent('submit', {bubbles: true, cancelable: true}))), false);
    assert.equal(await page.locator('#encounterFormRecovery').isVisible(), false);
    assert.equal(await page.evaluate(() => window.worksheetCloses), 0);
}

async function vascularEditor(browser, path, open, check) {
    const {page, close} = await mountSpecialized(browser, 'VTForm', path, open, {capturePosts: false});
    try {
        await page.locator('[data-region=showDetailTitle] button').click();
        await page.locator('#item-value_plan_').fill(vtDraft);
        await prepareVascularPost(page);
        await check(page);
        assert.equal(await page.locator('#vt-response-markup').count(), 0);
    } finally {
        await close();
    }
}

async function vascularValidation(page) {
    const errors = ['Corrigez la date de visite.', 'Vérifiez le poids ' + vtMarkup];
    const validation = {patient: 555005, source: 1, action: 'save', errors};
    await postVascular(page, 'save', vtDraft, {status: 422, json: validation});
    const warning = page.locator('#status.alert-danger');
    await warning.filter({hasText: errors[0]}).waitFor();
    assert((await warning.textContent()).includes(errors[1]));
    assert.equal(await page.locator('#vt-response-markup').count(), 0);
    assert.equal(await vtDirty(page), true);
    const plan = page.locator('#item-value_plan_');
    assert(await plan.isVisible() && await plan.isEditable());
    assert.equal(await plan.inputValue(), vtDraft);
    const corrected = 'Corrected after validation';
    await plan.fill(corrected);
    const next = vtOrigin + '/form/SetupForm?formName=VTForm&formId=73&demographic_no=555005';
    await page.route(next, route => route.fulfill({contentType: 'text/html', body: '<p>Reopened</p>'}), {times: 1});
    await postVascular(page, 'save', corrected, {json: vtSaved});
    await page.waitForURL(next);
    assert.equal(await page.locator('p').innerText(), 'Reopened');
}

async function vascularExit(page, chart) {
    if (chart !== 'missing') await page.evaluate(() => {
        const doc = document.implementation.createHTMLDocument();
        const note = doc.createElement('textarea');
        note.name = 'caseNote_note';
        note.value = 'Chart note';
        const visit = doc.createElement('input');
        visit.name = 'noteId';
        visit.value = '1';
        doc.body.append(note, visit);
        window.opener = {closed: false, document: doc, Event, demographicNo: '555005',
            location: new URL('/encounter/encounter?demographicNo=555005', location.href)};
    });
    await postVascular(page, 'exit', vtDraft, {json: vtExited}, async () => {
        if (chart === 'changed') await page.evaluate(() => {
            window.opener.document.querySelector('input').value = '2';
        });
    });
    if (chart === 'matching') {
        await page.waitForFunction(() => window.worksheetCloses === 1);
        assert.equal(await page.evaluate(() => window.opener.document.querySelector('textarea').value),
            'Chart note\n' + vtExited.reference);
        assert.equal(await page.locator('#encounterFormRecovery').isVisible(), false);
    } else {
        await page.locator('#encounterFormRecovery').waitFor();
        assert.equal(await page.locator('#encounterFormReference').inputValue(), vtExited.reference);
        assert.equal(await page.evaluate(() => window.worksheetCloses), 0);
        if (chart === 'changed') assert.equal(
            await page.evaluate(() => window.opener.document.querySelector('textarea').value), 'Chart note');
    }
    assert.equal(await vtDirty(page), false);
    assert.equal(await page.locator('#native-form').evaluate(form => form.inert), true);
}

async function vascularDelayedEdit(page, receipt) {
    const later = 'Later edit É & ' + vtMarkup;
    const plan = page.locator('#item-value_plan_');
    await postVascular(page, receipt.action, vtDraft, {json: receipt}, () =>
        plan.evaluate((field, value) => { field.value = value; }, later));
    const status = page.locator('#status');
    const answer = status.locator('dd pre');
    await answer.waitFor();
    assert.match(await status.textContent(), /Saved revision 73.*Later changes/i);
    assert.equal(await status.locator('dt').count(), 1);
    assert.equal(await answer.textContent(), later);
    assert.equal(await answer.evaluate(node => {
        const selection = window.getSelection();
        selection.selectAllChildren(node);
        return selection.toString();
    }), later);
    assert.equal(await plan.inputValue(), later);
    assert.equal(await page.locator('#native-form').evaluate(form => form.inert), true);
    assert.equal(await vtDirty(page), true);
    assert.equal(await page.locator('#encounterFormRecovery').isVisible(), false);
    assert.equal(await page.evaluate(() => window.worksheetCloses), 0);
    assert.equal(page.url(), vtOrigin + '/form/launch');
}

async function checkVascularReceipts(browser, path, open) {
    const check = run => vascularEditor(browser, path, open, run);
    await check(vascularValidation);
    for (const chart of ['matching', 'changed', 'missing']) await check(page => vascularExit(page, chart));
    for (const receipt of [vtSaved, vtExited]) await check(page => vascularDelayedEdit(page, receipt));
    for (const [action, reply, reason] of [
        ['save', {status: 400, body: vtMarkup}, /could not accept/i],
        ['exit', {status: 409, body: vtMarkup}, /changed|latest saved/i],
        ['save', {status: 503, body: vtMarkup}],
        ['save', {contentType: 'application/json', body: '{'}],
        ['save', {contentType: 'text/html', body: JSON.stringify(vtSaved)}],
        ['exit', {json: {...vtExited, patient: 555006}}],
        ['save', {json: {...vtSaved, source: 2}}],
        ['save', {json: vtExited}],
        ['save', {json: {...vtSaved, formId: 1}}],
        ['save', {json: {...vtSaved, formId: 0}}],
        ['save', {json: {...vtSaved, reference: vtExited.reference}}],
        ['exit', {json: {...vtSaved, action: 'exit'}}],
        ['exit', {json: {...vtExited, reference: vtMarkup}}],
        ['save', {status: 422, json: {patient: 555006, source: 1, action: 'save', errors: [vtMarkup]}}]
    ]) {
        await check(async page => {
            await postVascular(page, action, vtDraft, reply);
            await blockedVascular(page, vtDraft, reason);
        });
    }
}

async function checkMedicationReview(page) {
    await page.locator('#bpmhAddReportedMedication').click();
    const inserted = page.locator('#bpmhMedicationRows tr').last();
    const name = inserted.locator('[name=bpmhReportedMedication]');
    await name.fill('  ');
    assert.equal(await name.evaluate(input => input.validity.valid), false);
    await name.fill('Example medication');
    await inserted.locator('[name=bpmhReportedUse]').fill('Reported use');
    await inserted.locator('[name=bpmhInstruction]').fill('Reported instructions');
    assert.equal(await page.locator('#bpmhMedicationRows [role=note]').count(), 3);
    await page.locator('#bpmhNote').fill('Review <not markup>');
    await page.locator('#confirm').check();
    await page.locator('button[value=save]').click();
    const posts = await page.evaluate(() => window.posts);
    assert.equal(posts.length, 1);
    const values = new URLSearchParams(posts[0]);
    assert.deepEqual(values.getAll('bpmhMedicationId'), ['9', '']);
    assert.deepEqual(values.getAll('bpmhReviewedVersion'), ['one', '']);
    assert.deepEqual(values.getAll('bpmhReportedMedication'), ['', 'Example medication']);
    assert.deepEqual(values.getAll('bpmhReportedUse'), ['Use', 'Reported use']);
    assert.deepEqual(values.getAll('bpmhInstruction'), ['First\nSecond', 'Reported instructions']);
    assert.equal(values.get('method'), 'save');
    assert.equal(values.get('form.note'), 'Review <not markup>');
    assert.equal(values.get('form.confirm'), 'true');
    assert.equal(values.get('structuredEditor'), 'synthetic');
    await inserted.locator('[data-remove-reported-medication]').click();
    assert.equal(await page.locator('#bpmhMedicationRows tr').count(), 1);
    await page.evaluate(() => {
        const button = document.getElementById('bpmhAddReportedMedication');
        for (let i = 0; i < 257; i++) button.click();
    });
    assert.equal(await page.locator('#bpmhMedicationRows tr').count(), 257);
    assert.equal(await page.locator('#bpmhAddReportedMedication').isDisabled(), true);
    await page.locator('[data-remove-reported-medication]').last().click();
    assert.equal(await page.locator('#bpmhAddReportedMedication').isEnabled(), true);
}

module.exports = {mountSpecialized, medicationFixture, checkMedicationReview};

function cases(workflow) {
    const stamp = {patient: 555005, source: 0, controller: workflow.controller, today: '2026-01-14'};
    switch (workflow.form) {
        case 'bpmh': {
            const medication = medicationFixture(workflow);
            const context = {...stamp, component: 'native-medication-review', medication};
            return [
                {formClass: 'BPMH', path: 'formBPMH', context, index: 1},
                {formClass: 'BPMH', path: 'formBPMH', context: {...context, source: 51}, index: 1, saved: true}
            ];
        }
        case 'vascular-tracker': {
            const worksheet = {...workflow.worksheet,
                facts: Object.fromEntries(workflow.worksheet.facts.map(key => [key, []]))};
            const context = {...stamp, component: 'vascular-tracker', sparse: true, source: 1, revision: 1, worksheet,
                layout: {directSave: 1}, labels: {save: worksheet.updateLabel}, reportAction: 'browser'};
            return [{formClass: 'VTForm', path: 'form/SubmitForm', context, index: 1}];
        }
        case 'bc-wcb': {
            const context = {...stamp, component: 'bc-wcb', wcb: {layout: workflow.wcb,
                locations: [{code: 'A', label: 'Clinic'}], claims: [], employers: [], provider: '999998',
                user: '999998', fromBilling: false, hideToBill: false, serviceLocation: '', today: stamp.today}};
            return [
                {formClass: 'WCB', path: 'billing/CA/BC/formwcb', context, index: 1},
                {formClass: 'WCB', path: 'billing/CA/BC/formwcb', context: {...context, source: 51}, index: 1, saved: true}
            ];
        }
        case 'rh-immune-globulin': {
            const shared = {...stamp, component: 'pregnancy-prevention', root: '', program: workflow, submissionToken: 'fixture', baseline: 'a'.repeat(64),
                defaultProvider: '999998', eventLabels: {external: 'Completed externally', ineligible: 'Ineligible', unknown: 'Status not known', provider: 'Provider:'},
                providers: [ ['999998', 'Smith, Pat'], ['-1', 'Other']], injections: []};
            const pregnancy = {id: '51', state: '1', edd: '2026-08-02', weeks: '10'};
            const event = {id: '13', date: '2026-01-15', weeks: 10, status: 'given', provider: 'Smith, Pat',
                location: 'Clinic', lot: 'EXAMPLE', product: 'TEST', dosage: '0', reason: 'Synthetic'};
            return [
                {formClass: 'RhImmuneGlobulin', path: 'form/RHPrevention', index: 1,
                    context: {...shared, screen: 'parent', pregnancy}},
                {formClass: 'RhImmuneGlobulin', path: 'prevention/AddPrevention', index: 2,
                    context: {...shared, screen: 'injection', pregnancy}, record: {provider: '999998', given: true, reason_check: true, prevDate: '2026-01-01'}},
                {formClass: 'RhImmuneGlobulin', path: 'prevention/AddPrevention', index: 3,
                    context: {...shared, screen: 'history', pregnancy, injections: [event]}}
            ];
        }
        default: throw new Error('Missing clinical controller test fixture');
    }
}

async function checkRhHistory(browser, path, open) {
    const injections = ['given', 'refused', 'ineligible', 'external'].map((status, index) => ({
        id: String(index + 1), date: '2026-01-15', weeks: 10, status, provider: 'Smith <Pat>',
        location: 'Site A', lot: 'LOT-17', product: 'PRODUCT-12', dosage: '0', reason: 'Saved reason'
    }));
    injections.push({id: '5', date: '2026-01-16', status: 'ineligible'}, {id: '6', date: '2026-01-17', status: 'unknown', provider: 'Smith <Pat>', lot: 'LOT-18'});
    const context = {...open.context, injections};
    const labels = context.program.historyLabels;
    const record = {...open.record, motherSurname: 'W'.repeat(22) + 'TAIL'};
    const {page, close} = await mountSpecialized(browser, 'RhImmuneGlobulin', path, {...open, context, record, readOnly: true});
    try {
        const entries = page.locator('.event-history fieldset');
        assert.equal(await entries.count(), 6);
        const text = await entries.allInnerTexts();
        assert(text[0].includes(labels.given + ' Smith <Pat>'));
        assert(text[1].includes(labels.refused) && !text[1].includes(labels.given));
        assert(text[2].includes('Ineligible \u00b7 Provider:') && !text[2].includes(labels.given));
        assert(text[3].includes('Completed externally') && text[3].includes(labels.given));
        assert(text[4].includes('Ineligible') && !text[4].includes('\u00b7') && !text[4].includes(labels.lot));
        assert(text[5].includes('Status not known \u00b7 Provider: Smith <Pat>') && text[5].includes('LOT-18') && !text[5].includes(labels.given));
        for (const marker of ['Provider: Smith <Pat>', 'Site A', 'LOT-17', 'PRODUCT-12', labels.dosage + ' 0', 'Saved reason']) {
            assert(text[2].includes(marker), 'Missing saved event detail ' + marker);
        }
        assert(await entries.nth(2).isVisible());
        assert.equal(await page.locator('.event-delete').count(), 0);
        if (context.screen === 'parent') {
            const name = page.locator('#item-motherSurname');
            await page.waitForFunction(() => document.getElementById('item-motherSurname').readOnly);
            await name.press('End');
            assert(await name.evaluate(node => document.activeElement === node && node.scrollLeft > 0));
            assert.equal(await name.isEditable(), false);
            await page.emulateMedia({media: 'print'});
            await page.evaluate(() => window.dispatchEvent(new Event('beforeprint')));
            const copy = page.locator('#item-motherSurname + .print-answer');
            assert(await copy.isVisible());
            assert.equal(await copy.textContent(), record.motherSurname);
            await page.evaluate(() => window.dispatchEvent(new Event('afterprint')));
            assert.equal(await page.locator('.print-answer').count(), 0);
        }
    } finally {
        await close();
    }
}

// Older reports can store text under a condition that was off at the time of the save.
async function checkWcbHistory(browser, path, open) {
    const record = {formNeeded: false, w_clinicinfo: 'Saved history', w_capreason: 'Prior limitations'};
    const {page, close} = await mountSpecialized(browser, 'WCB', path, {...open, record});
    try {
        const reveal = page.getByRole('button', {name: 'Show saved details'});
        const note = page.locator('#item-w_clinicinfo');
        const child = page.locator('#item-w_capreason');
        const state = () => page.locator('#sheet :is(input, textarea, select)').evaluateAll(nodes =>
            nodes.map(node => [node.id, node.value, node.checked, node.disabled, node.readOnly]));
        const original = await state();
        assert(await page.locator('#item-formNeeded').isDisabled());
        assert(await note.isHidden() && await child.isHidden());
        assert(await reveal.isVisible(), 'Saved information needs a read-only disclosure');
        assert.equal(await reveal.getAttribute('aria-expanded'), 'false');
        await reveal.press('Enter');
        const restore = page.getByRole('button', {name: 'Restore report view'});
        assert.equal(await restore.getAttribute('aria-expanded'), 'true');
        assert(await note.isVisible() && await child.isVisible());
        assert.equal(await note.inputValue(), record.w_clinicinfo);
        assert.equal(await child.inputValue(), record.w_capreason);
        assert.deepEqual(await state(), original);
        await page.emulateMedia({media: 'print'});
        assert(await page.locator('[data-action=savedDetails]').isHidden());
        assert(await note.isVisible() && await child.isVisible());
        await page.emulateMedia({media: 'screen'});
        await restore.click();
        assert(await note.isHidden() && await child.isHidden());
        assert.deepEqual(await state(), original);
        assert.deepEqual(await page.evaluate(() => window.posts), []);
    } finally {
        await close();
    }
}

// A billing link for a report-required service shows the saved report immediately.
async function checkWcbBillingView(browser, path, open) {
    const context = {...open.context, wcb: {...open.context.wcb, showReport: true, hideToBill: true}};
    const record = {formNeeded: false, w_clinicinfo: 'Saved history'};
    const {page, close} = await mountSpecialized(browser, 'WCB', path, {...open, context, record});
    try {
        assert(await page.locator('#item-w_clinicinfo').isVisible(), 'The billing report must open expanded');
        const flag = page.locator('#item-formNeeded');
        assert(await flag.isDisabled() && !(await flag.isChecked()));
        assert.equal(await page.locator('[data-action=savedDetails]').count(), 0);
        assert.equal(await page.locator('[type=submit]').count(), 0);
    } finally {
        await close();
    }
}

// Exercise the rendered hit targets with a valid chart, separately from the blank reference screen.
async function checkWcbSubmission(browser, path, open) {
    const record = {...open.record, formNeeded: true, w_dob: '1980-03-15',
        w_servicedate: '2026/01/14', w_doi: '2026/01/12'};
    const {page, close} = await mountSpecialized(browser, 'WCB', path, {...open, record}, {capturePosts: false});
    try {
        const problem = page.locator('#item-w_problem');
        const counter = page.locator('#item-w_problem + .wcb-counter');
        const save = page.locator('[data-action=save]');
        const alerts = [];
        page.on('dialog', dialog => {
            alerts.push(dialog.message());
            return dialog.dismiss();
        });
        await problem.fill('Test');
        assert.equal(await counter.innerText(), '4 / 160');
        await problem.press('Tab');
        assert.equal(await counter.isVisible(), false);

        // Holding and dragging off Save must neither move the hit target nor activate it.
        await problem.focus();
        await save.scrollIntoViewIfNeeded();
        const box = await save.boundingBox();
        await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
        await page.mouse.down();
        assert.deepEqual(await save.boundingBox(), box);
        await page.mouse.move(2, 2);
        await page.mouse.up();
        assert.equal(await counter.isVisible(), false);
        assert.equal(await problem.inputValue(), 'Test');

        await problem.fill('Tést');
        await save.click();
        assert.equal(alerts.length, 1);
        assert.match(alerts[0], /plain ASCII/);
        assert.equal(await page.locator('#status').innerText(), alerts[0]);
        assert.equal(await problem.inputValue(), 'Tést');
        assert.equal(await problem.evaluate(field => document.activeElement === field), true);

        await problem.fill('Corrected entry');
        const target = 'http://fixture.invalid/' + path;
        await page.route(target, route => route.fulfill({status: 204}), {times: 1});
        const [request] = await Promise.all([page.waitForRequest(target), save.click()]);
        assert.equal(request.method(), 'POST');
        const values = new URLSearchParams(request.postData());
        assert.deepEqual(values.getAll('w_problem'), ['Corrected entry']);
        assert.deepEqual(values.getAll('save'), ['Save']);
        assert.equal(await page.locator('#status').isVisible(), false);
        assert.equal(alerts.length, 1);
    } finally {
        await close();
    }
}

async function checkSpecialized(browser, data, workflow, {preview, artifact} = {}) {
    const {definition} = data;
    assert.equal(workflow.form, definition.id);
    const checks = [];
    for (const {formClass, path, context, record, index, saved} of cases(workflow)) {
        const open = {...data, readOnly: Boolean(saved), record: {...data.record, ...record},
            context: {...data.context, ...context}};
        const {page, close} = await mountSpecialized(browser, formClass, path, open,
            {capturePosts: formClass !== 'VTForm'});
        try {
            const text = await page.locator('#sheet').innerText();
            assert(text.trim().length > 0, 'Empty clinical screen');
            if (artifact) assert.doesNotMatch(text, artifact);
            if (saved) {
                assert.equal(await page.locator('#sheet :is(input,textarea,select):enabled:not([readonly],[type=hidden],[type=button])').count(), 0);
                assert.equal(await page.locator('button[value=save]').count(), 0);
                if (formClass === 'WCB') {
                    await checkWcbHistory(browser, path, open);
                    await checkWcbBillingView(browser, path, open);
                }
                if (formClass === 'BPMH') {
                    assert.match(text, /SYNTHETIC/);
                    await page.locator('button[value=print]').click();
                    assert.equal(await page.evaluate(() => window.posts[0].find(([k]) => k === 'method')[1]), 'print');
                }
                continue;
            }
            if (preview) {
                assert(/^[a-z0-9][a-z0-9-]*$/.test(definition.id));
                const suffix = index === 1 ? '' : '--p' + index;
                writeFileSync(join(preview, definition.id + suffix + '.png'),
                    await page.screenshot({fullPage: true, animations: 'disabled'}), {flag: 'wx'});
            }
            if (formClass === 'BPMH') await page.locator('#bpmhAddReportedMedication').click();
            if (formClass === 'RhImmuneGlobulin' && index === 3) assert.match(text, /EXAMPLE/);
            const keys = Object.keys(definition.fields).filter(key => definition.fields[key].page === index);
            const controls = await page.evaluate(keys => {
                const fields = [...document.querySelectorAll('#sheet input:not([type=hidden]), #sheet select, #sheet textarea')];
                return keys.map(key => {
                    const input = fields.find(node => node.id === 'item-' + key || node.dataset.binding === key || node.name === key);
                    if (!input) return [key, null];
                    const type = input.tagName === 'INPUT' ? input.type : input.localName;
                    return [key, type, Boolean(input.getAttribute('aria-label') || input.getAttribute('aria-labelledby') ||
                        input.labels?.length)];
                });
            }, keys);
            for (const [key, type, labelled] of controls) {
                assert.equal(type, definition.fields[key].type, 'Missing or incorrect clinical field ' + key);
                assert(labelled, 'Missing clinical label ' + key);
            }
            if (formClass === 'VTForm') {
                await checkVascularExamDetails(browser, path, open, false);
                await checkVascularExamDetails(browser, path, open, true);
                await checkVascularSubmission(page);
                await checkVascularReceipts(browser, path, open);
            }
            if (formClass === 'RhImmuneGlobulin' && index !== 2) await checkRhHistory(browser, path, open);
            if (formClass === 'BPMH') {
                await page.locator('[data-remove-reported-medication]').click();
                await checkMedicationReview(page);
            }
            if (formClass === 'WCB') {
                assert.equal(await page.locator('[data-action=savedDetails]').count(), 0);
                await checkWcbSubmission(browser, path, open);
            }
            const count = map => keys.filter(key => Object.hasOwn(map ?? {}, key)).length;
            checks.push({page: index, controls: controls.length, accessibleNames: count(data.context.accessibleNames),
                textCounters: count(data.context.textCounters)});
        } finally {
            await close();
        }
    }
    assert.equal(checks.length, definition.pages.length);
    assert.equal(checks.reduce((n, row) => n + row.controls, 0), Object.keys(definition.fields).length);
    return checks;
}
module.exports.checkSpecialized = checkSpecialized;
