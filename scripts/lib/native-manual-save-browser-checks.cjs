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

// Exercise the deployed manual-save script against intercepted synthetic requests only.
const assert = require('node:assert/strict');
const {renderCsrfGuardTemplate} = require('./csrfguard-template.js');
const origin = 'http://fixture.invalid';
const guard = renderCsrfGuardTemplate({host: 'fixture.invalid', token: 'fixture-token', contextPath: '/clinic'});
const endpoint = '/clinic/form/formname';
const redirect = '/clinic/form/forwardname?form_link=sample.jsp&demographic_no=42&formId=100&appointmentNo=21&saved=true';
const saved = {formId: 100, patient: 42, action: 'save', redirect};
const exited = {formId: 100, patient: 42, action: 'exit'};
const draft = 'First & second\nÉ + 55%\nLast line';
const save = '[data-action="save"]';
const exit = '[data-action="saveExit"]';
const reportEditor = '11111111-2222-4333-8444-555555555555';
const reportReceipt = {'X-Native-Form-Id': '100', 'X-Native-Editor': reportEditor};
const pdf = {contentType: 'application/pdf', body: '%PDF-1.7\nsynthetic\n%%EOF'};
const unloadAllowed = page => page.evaluate(() =>
    window.dispatchEvent(new Event('beforeunload', {cancelable: true})));

function sample({sparse = true, autosave = false, paged = false}) {
    const fields = {note: {type: 'textarea', page: 1}, flag: {type: 'checkbox', page: 1}};
    const pages = [{label: 'First', items: Object.keys(fields).map(key => ({kind: 'field', key}))}];
    const context = {sparse, autosave, appointmentNo: 21, completionActions: [], today: '2024-02-29'};
    if (paged) {
        fields.other = {type: 'text', page: 2};
        pages.push({label: 'Second', items: [{kind: 'field', key: 'other'}]});
        Object.assign(context, {pageNumber: 1, pageUrls: ['/one', '/two']});
    }
    return {
        definition: {schema: 2, id: 'sample', edition: '1', locale: 'en', profile: 'simple',
            title: 'Synthetic save', license: 'AGPL-3.0-only', fields, pages, actions: ['save', 'saveExit', 'exit']},
        context, record: {note: 'Initial', flag: false}, images: {}, readOnly: false
    };
}

async function open(browser, mount, options = {}) {
    let respond;
    const requests = [];
    const payload = sample(options);
    if (options.reportAction) {
        payload.definition.actions.push('browserPrint');
        payload.context.reportAction = options.reportAction;
        payload.context.geometry = {
            format: 1, navigation: {mode: 'single', surface: 'compact', actionPosition: 'both', actionAlign: 'left'},
            pages: [{items: payload.definition.pages[0].items}]
        };
    }
    if (options.preset) {
        // Lab presets arrive as initial answers to include even when no field has been edited.
        payload.context.initialPatchKeys = ['flag', 'note'];
        payload.record.flag = true;
    }
    const {page, close} = await mount(browser, payload, {
        deliverSubmit: true, clock: options.autosave, dismiss: options.dismiss,
        xhr: route => {
            const reply = respond;
            respond = undefined;
            return reply ? reply(route) : route.abort('blockedbyclient');
        }
    });
    page.on('request', request => {
        if (request.method() === 'POST') requests.push(request);
    });
    await page.evaluate(({path, preset}) => {
        const form = document.getElementById('native-form');
        form.setAttribute('action', path);
        form.elements.namedItem('form_class').value = 'Sample';
        if (preset) form.elements.namedItem('formId').value = '0';
    }, {path: endpoint, preset: options.preset});
    // Install CARLOS's real guard after page load so the submit capture hook must provide the token.
    await page.addScriptTag({content: guard});
    if (!options.preset) {
        await page.locator('#item-note').fill(draft);
        await page.locator('#item-flag').check();
    }

    async function post(reply, control = save, token = 'fixture-token') {
        const before = requests.length;
        respond = reply;
        const [request] = await Promise.all([
            page.waitForRequest(origin + endpoint), page.locator(control).first().click()
        ]);
        assert.equal(requests.length, before + 1);
        assert.equal(request.method(), 'POST');
        assert.equal(request.resourceType(), 'xhr');
        assert.equal(request.headers()['x-native-manual'], '1');
        assert.equal(request.headers()['x-native-autosave'], undefined);
        assert.equal(request.headers()['x-requested-with'], 'XMLHttpRequest');
        assert.equal(request.headers()['csrf-token'], token);
        assert.match(request.headers()['content-type'], /^application\/x-www-form-urlencoded/i);
        const data = new URLSearchParams(request.postData());
        assert.equal(new Set(data.keys()).size, data.size);
        assert.equal(data.get('CSRF-TOKEN'), token);
        assert.equal(data.get('structuredEditor'), 'fixture');
        assert.equal(data.get('formId'), '99');
        assert.equal(data.get('appointmentNo'), '21');
        assert.equal(data.get('submit'), control === exit ? 'exit' : 'save');
        if (options.sparse === false) {
            assert.equal(data.has('nativePatch'), false);
            assert.equal(data.get('note'), draft.replaceAll('\n', '\r\n'));
            assert.equal(data.get('flag'), 'on');
        } else {
            assert.deepEqual(JSON.parse(data.get('nativePatch')), {note: draft, flag: true});
            assert.equal(data.has('note'), false);
            assert.equal(data.has('flag'), false);
        }
        return data;
    }
    return {page, close, requests, post};
}

async function retained(page, reason = /Could not confirm the save/) {
    await page.locator('#native-form:not([inert])').waitFor();
    const status = page.locator('#status.alert-danger');
    await status.waitFor();
    assert.match(await status.textContent(), reason);
    assert.match(await status.textContent(), /entries are still on this screen/);
    assert.equal(page.url(), origin + '/form/launch');
    assert.equal(await page.locator('#item-note').inputValue(), draft);
    assert(await page.locator('#item-flag').isChecked());
    assert.equal(await page.locator('[name="formId"]').inputValue(), '99');
    assert.equal(await page.locator('[name="structuredEditor"]').inputValue(), 'fixture');
    assert.equal(await page.locator('[name="nextPage"]').count(), 0);
    assert.equal(await unloadAllowed(page), false);
}

async function preparationFailure(browser, mount) {
    const {page, requests, close, post} = await open(browser, mount);
    try {
        await page.evaluate(() => {
            const confirm = window.confirm;
            window.confirm = () => {
                window.confirm = confirm;
                throw new Error('Synthetic confirmation failed');
            };
        });
        await page.locator(save).first().click();
        await retained(page);
        assert.equal(requests.length, 0);
        await post(route => route.abort('internetdisconnected'));
        await retained(page);
    } finally {
        await close();
    }
}

async function cancelled(browser, mount) {
    let dismiss = true;
    const {page, close, requests, post} = await open(browser, mount, {dismiss: () => dismiss});
    try {
        const submit = page.locator(save).first();
        await submit.click();
        dismiss = false;
        await page.locator('#item-note').evaluate(node => node.setCustomValidity('Review this field'));
        await submit.click();
        await page.locator('#item-note').evaluate(node => node.setCustomValidity(''));
        await page.evaluate(() => {
            document.getElementById('native-form').requestSubmit();
            document.addEventListener('submit', event => event.preventDefault(), {once: true});
        });
        await submit.click();
        await page.getByText(/Submission cancelled/).waitFor();
        assert.equal(requests.length, 0);
        await post(route => route.abort('internetdisconnected'));
        await retained(page);
    } finally {
        await close();
    }
}

// Keep all traffic inside Playwright. Model a redirected 200 by overriding only
// the final URL on the next real XHR, without making a second network request.
async function nextResponseURL(page) {
    await page.evaluate(() => {
        const send = XMLHttpRequest.prototype.send;
        XMLHttpRequest.prototype.send = function (body) {
            XMLHttpRequest.prototype.send = send;
            Object.defineProperty(this, 'responseURL', {value: location.origin + '/login'});
            send.call(this, body);
        };
    });
}

async function failures(browser, mount) {
    const {page, close, post} = await open(browser, mount);
    try {
        for (const [response, reason] of [
            [{contentType: 'text/html', body: '<title>Sign in</title>'}],
            [{contentType: 'application/json', body: '{"formId":'}],
            [{contentType: 'text/plain', body: JSON.stringify(saved)}],
            [{status: 400, body: ''}, /could not accept/],
            [{status: 409, body: ''}, /form has changed/],
            [{status: 503, contentType: 'text/html', body: '<p id="native-form-time">Check archive time</p>'}, /Check archive time/],
            [{status: 503, contentType: 'text/html', body: '<p id="native-form-storage">Storage unavailable</p>'}, /Storage unavailable/],
            [{status: 503, body: ''}]
        ]) {
            await post(route => route.fulfill(response));
            await retained(page, reason);
        }
        await nextResponseURL(page);
        await post(route => route.fulfill({json: saved}));
        await retained(page);
        for (const json of [
            {}, exited, {...saved, formId: 99}, {...saved, formId: 2147483648}, {...saved, patient: 43},
            {...saved, redirect: undefined}, {...saved, redirect: 'https://outside.invalid' + redirect},
            {...saved, redirect: redirect.replace('sample.jsp', 'other.jsp')},
            {...saved, redirect: redirect.replace('appointmentNo=21', 'appointmentNo=20')},
            {...saved, redirect: redirect.replace('formId=100', 'formId=101')},
            {...saved, redirect: redirect + '&formId=100'}
        ]) {
            await post(route => route.fulfill({json}));
            await retained(page);
        }
        const headers = {'CSRF-TOKEN': JSON.stringify({masterToken: 'rotated'})};
        await post(route => route.fulfill({json: {...exited, redirect}, headers}), exit);
        await retained(page);
        await post(route => route.abort('internetdisconnected'), exit, 'rotated');
        await retained(page);
    } finally {
        await close();
    }
}

async function timeout(browser, mount) {
    const {page, close, post} = await open(browser, mount);
    let release;
    const waiting = new Promise(resolve => {release = resolve;});
    try {
        // Shorten the actual network timeout instead of treating a route abort as ontimeout.
        await page.evaluate(() => {
            const send = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.send = function (body) {
                XMLHttpRequest.prototype.send = send;
                this.addEventListener('timeout', () => {window.requestTimedOut = true;});
                this.timeout = 250;
                send.call(this, body);
            };
        });
        await post(async route => {
            await waiting;
            return route.abort();
        });
        await page.waitForFunction(() => window.requestTimedOut);
        await retained(page);
    } finally {
        release();
        await close();
    }
}

async function replay(browser, mount) {
    const {page, close, requests, post} = await open(browser, mount, {paged: true, autosave: true});
    const second = '#pages [aria-controls="native-page-2"]';
    let release;
    const waiting = new Promise(resolve => {release = resolve;});
    try {
        const original = await post(async route => {
            await waiting;
            return route.abort('connectionreset');
        }, second);
        assert.equal(original.get('nextPage'), '2');
        assert(await page.locator('#native-form').evaluate(form => form.inert));
        assert.equal(await unloadAllowed(page), false);
        await page.evaluate(() => document.querySelector('[data-action="saveExit"]').click());
        await page.clock.runFor(30001);
        assert.equal(requests.length, 1);
        release();
        await retained(page);
        assert.match(await page.locator('#status').textContent(), /Automatic saving is paused/);
        await page.clock.runFor(60001);
        assert.equal(requests.length, 1, 'An unknown outcome must never trigger automatic replay');

        const destination = redirect.replace('sample.jsp', 'second.jsp');
        const navigations = [];
        await page.route(url => url.href === origin + destination, route => {
            navigations.push(route.request().method());
            return route.fulfill({contentType: 'text/html', body: '<title>Reopened</title>'});
        });
        const retry = await post(route => route.fulfill({json: {...saved, redirect: destination}}), second);
        // CSRFGuard can insert the token after the transient nextPage control on the first attempt.
        assert.deepEqual(Object.fromEntries(retry), Object.fromEntries(original),
            'Retry must retain the original editor, operation and answers');
        await page.waitForURL(origin + destination);
        assert.equal(await page.title(), 'Reopened');
        assert.deepEqual(navigations, ['GET']);
        assert.equal(requests.length, 2);
    } finally {
        release();
        await close();
    }
}

function savedLocation(id, appointment = true) {
    return origin + '/clinic/form/forwardname?form_link=sample.jsp&demographic_no=42&formId=' + id +
        (appointment ? '&appointmentNo=21' : '');
}

const panelModes = ['panel-throws', 'panel-error', 'panel-ok', 'chart-switched'];

// Leave the mounted form-completion.js intact. Only the opener and its chart loader are synthetic.
function installPanelOpener(mode) {
    const doc = document.implementation.createHTMLDocument();
    const note = doc.createElement('textarea');
    note.name = 'caseNote_note';
    note.value = 'Untouched chart draft';
    doc.body.append(note);
    for (const id of ['forms', 'measurements']) {
        const panel = doc.createElement('div');
        panel.id = id;
        panel.textContent = id;
        doc.body.append(panel);
    }
    window.chartEvents = [];
    window.close = () => window.chartEvents.push(['close']);
    window.panelCompletions = [];
    window.opener = {
        closed: false, ctx: '/clinic', demographicNo: '42', document: doc,
        location: new URL('/clinic/encounter/encounter?demographicNo=42', window.location.href),
        loadDiv(panel, url, limit, complete) {
            window.chartEvents.push([panel, url, limit]);
            if (mode === 'panel-throws') throw new Error('Chart panel dispatch failed');
            window.panelCompletions.push(complete);
            // newCaseManagementView.js.jsp returns false even when it queues the request.
            return false;
        }
    };
}

async function setupDraftChart(page, chart) {
    if (panelModes.includes(chart)) return page.evaluate(installPanelOpener, chart);
    await page.evaluate(mode => {
        window.chartEvents = [];
        window.close = () => window.chartEvents.push(['close']);
        if (mode === 'missing') {
            // Simulate the shared completion script failing to load.
            delete window.encounterTarget;
            delete window.refreshEncounterForms;
            delete window.completeEncounterForm;
            return;
        }
        const refresh = window.refreshEncounterForms;
        window.refreshEncounterForms = (popup, patient, ...args) => {
            window.chartEvents.push(['refresh', popup === window, patient]);
            if (mode === 'throws') throw new Error('Chart refresh failed');
            return refresh(popup, patient, ...args);
        };
        window.completeEncounterForm = () => window.chartEvents.push(['complete']);
    }, chart);
}

async function checkDraftRefresh(page, recovery, chart) {
    const warning = recovery.getByText('Could not refresh the chart. Reload the chart to see the saved revision.', {exact: true});
    if (chart === 'panel-error' || chart === 'panel-ok') {
        assert.equal(await warning.count(), 0);
        assert.deepEqual(await page.evaluate(() => window.panelCompletions.map(cb => typeof cb)), ['function', 'function']);
        // Deliver both callbacks in reverse order, after the receipt is visible.
        await page.evaluate(ok => {
            for (const complete of window.panelCompletions.toReversed()) complete(ok);
        }, chart === 'panel-ok');
    }
    const events = await page.evaluate(() => window.chartEvents);
    if (panelModes.includes(chart)) {
        assert.deepEqual(events, chart === 'chart-switched' ? [] : [
            ['forms', origin + '/clinic/encounter/displayForms?demographicNo=42&cmd=forms&numToDisplay=6', 0],
            ['measurements', origin + '/clinic/encounter/displayMeasurements?demographicNo=42&cmd=measurements&numToDisplay=6', 0]
        ]);
        assert.deepEqual(await page.evaluate(() => Array.from(window.opener.document.querySelectorAll('textarea, div'),
            node => node.value ?? node.textContent)), ['Untouched chart draft', 'forms', 'measurements']);
    } else {
        assert.deepEqual(events, chart === 'missing' ? [] : [['refresh', true, '42']]);
    }
    const failed = ['missing', 'throws', 'panel-throws', 'panel-error'].includes(chart);
    assert.equal(await warning.count(), Number(failed));
    if (failed) assert(await warning.isVisible());
}

async function delayedDraft(browser, mount, control, outcome, chart = 'available') {
    const {page, close, post, requests} = await open(browser, mount);
    const later = 'Unsaved later note <&> É';
    const receipt = control === exit ? exited : saved;
    const {promise, resolve} = Promise.withResolvers();
    try {
        await setupDraftChart(page, chart);
        await post(async route => {
            await promise;
            if (outcome === 'unavailable') return route.fulfill({status: 503, body: ''});
            return route.fulfill({json: outcome === 'confirmed' ? receipt : {...receipt, patient: 43}});
        }, control);
        // A pending script can still update a control after the inert form was serialized.
        assert(await page.locator('#native-form').evaluate(form => form.inert));
        await page.locator('#item-note').evaluate((field, note) => { field.value = note; }, later);
        assert.deepEqual(await page.evaluate(() => window.chartEvents), []);
        if (chart === 'chart-switched') {
            // The patient in the URL changed while the request was pending. The global is stale.
            await page.evaluate(() => window.opener.location.searchParams.set('demographicNo', '43'));
        }
        resolve();
        const recovery = page.locator('#native-retained-draft');
        if (outcome === 'confirmed') {
            await recovery.waitFor();
            await checkDraftRefresh(page, recovery, chart);
            assert(await recovery.isVisible());
            assert(await recovery.locator('dd pre').isVisible());
            assert.match(await recovery.textContent(), /Saved revision 100.*Later changes may still be unsaved/);
            assert.deepEqual(await recovery.locator('dd pre').allTextContents(), [later]);
            assert(await page.locator('#native-form').evaluate(form => form.inert));
            assert.equal(await page.locator('[name=formId]').inputValue(), '100');
            assert.equal(await page.locator('[name=structuredEditor]').inputValue(), '');
            assert.equal(page.url(), savedLocation(100));
            assert.equal(await page.locator('#status').isVisible(), false);
        } else {
            await page.locator('#native-form:not([inert])').waitFor();
            await page.locator('#status.alert-danger').filter({hasText: /Could not confirm the save/}).waitFor();
            assert.equal(await recovery.count(), 0);
            assert.equal(await page.locator('[name=formId]').inputValue(), '99');
            assert.equal(await page.locator('[name=structuredEditor]').inputValue(), 'fixture');
            assert.equal(page.url(), origin + '/form/launch');
            assert.deepEqual(await page.evaluate(() => window.chartEvents), []);
        }
        assert.equal(await page.locator('#item-note').inputValue(), later);
        assert.equal(await unloadAllowed(page), false);
        assert.equal(requests.length, 1);
    } finally {
        resolve();
        await close();
    }
}

async function autosaveHistory(browser, mount) {
    for (const source of ['0', '99']) {
        const {page, close, requests} = await open(browser, mount, {autosave: true});
        try {
            const length = await page.evaluate(id => {
                const fields = document.getElementById('native-form').elements;
                fields.namedItem('formId').value = id;
                if (id === '99') fields.namedItem('appointmentNo').remove();
                return history.length;
            }, source);
            const answers = [
                {formId: 100, structuredEditor: 'second'},
                {formId: 101, structuredEditor: 'third'},
                {formId: 101, structuredEditor: 'stale'}
            ];
            await page.route(origin + endpoint, route => route.fulfill({json: answers.shift()}));
            for (const id of [100, 101]) {
                if (id === 101) await page.locator('#item-note').fill('Second edit');
                await page.clock.runFor(20001);
                await page.waitForFunction(expected => document.querySelector('[name=formId]').value === expected, String(id));
                assert.equal(page.url(), savedLocation(id, source === '0'));
                assert.deepEqual(await page.evaluate(() => [history.length, history.state]), [length, null]);
                assert(await unloadAllowed(page));
            }
            await page.locator('#item-note').fill('Still pending');
            await page.clock.runFor(20001);
            await page.getByText(/Could not confirm autosave/).waitFor();
            await page.clock.runFor(60001);
            assert.equal(requests.length, 3);
            assert(requests.every(request => request.headers()['x-native-autosave'] === '1'));
            const sent = requests.map(request => new URLSearchParams(request.postData()));
            assert.deepEqual(sent.map(data => data.get('formId')), [source, '100', '101']);
            assert.deepEqual(sent.map(data => data.get('structuredEditor')), ['fixture', 'second', 'third']);
            assert.equal(page.url(), savedLocation(101, source === '0'));
            assert.equal(await page.locator('[name=structuredEditor]').inputValue(), 'third');
            assert.equal(await page.locator('#item-note').inputValue(), 'Still pending');
            assert.equal(await unloadAllowed(page), false);
        } finally {
            await close();
        }
    }
}

async function blockedHistory(browser, mount) {
    const {page, close, requests} = await open(browser, mount, {autosave: true});
    let release;
    const waiting = new Promise(resolve => {release = resolve;});
    try {
        await page.evaluate(() => {
            history.replaceState = () => {throw new DOMException('Unavailable', 'SecurityError');};
        });
        await page.route(origin + endpoint, async route => {
            await waiting;
            return route.fulfill({json: {formId: 100, structuredEditor: 'second'}});
        });
        const pending = page.waitForRequest(origin + endpoint);
        await page.clock.runFor(20001);
        await pending;
        await page.locator('#item-note').fill('Later');
        release();
        const status = page.locator('#status.alert-danger');
        await status.waitFor();
        assert.match(await status.textContent(), /Autosaved at .*New changes are still unsaved.*Reload could open an older revision.*Reopen the saved form from the chart/);
        assert.equal(await page.locator('[name=formId]').inputValue(), '100');
        assert.equal(await page.locator('[name=structuredEditor]').inputValue(), 'second');
        assert.equal(await page.locator('#item-note').inputValue(), 'Later');
        assert.equal(page.url(), origin + '/form/launch');
        assert.equal(await unloadAllowed(page), false);
        assert.equal(requests.length, 1);
    } finally {
        release();
        await close();
    }
}

async function saveAndPrintAfterInterruption(browser, mount) {
    const headers = reportReceipt;
    for (const {response, later, expected} of [
        {response: {...pdf, headers}, expected: /Saved revision 100.*PDF ready/},
        {response: {status: 500, body: '', headers}, expected: /Saved revision 100.*unavailable/},
        {response: {...pdf, headers}, later: true, expected: /Saved revision 100.*Changes remain unsaved.*PDF ready/},
        {response: pdf, expected: /Save could not be confirmed.*unavailable/}
    ]) {
        const {page, close, requests, post} = await open(browser, mount, {reportAction: 'printall'});
        try {
            await post(route => route.abort('internetdisconnected'));
            await retained(page);
            await page.route(origin + endpoint, route => route.fulfill(response));
            await page.evaluate(edit => {
                window.open = () => null;
                document.querySelector('[data-action=browserPrint]').click();
                if (edit) {
                    const note = document.getElementById('item-note');
                    note.value = 'Later';
                    note.dispatchEvent(new Event('input', {bubbles: true}));
                }
            }, later);
            await page.locator('#status').filter({hasText: expected}).waitFor();
            assert.equal(requests.length, 2);
            const printed = new URLSearchParams(requests[1].postData());
            assert.equal(printed.get('submit'), 'printall');
            assert.equal(printed.get('structuredEditor'), 'fixture');
            assert.deepEqual(JSON.parse(printed.get('nativePatch')), {note: draft, flag: true});
            const confirmed = Boolean(response.headers);
            assert.equal(page.url(), confirmed ? savedLocation(100) : origin + '/form/launch');
            assert.equal(await page.locator('[name="formId"]').inputValue(), confirmed ? '100' : '99');
            assert.equal(await page.locator('[name="structuredEditor"]').inputValue(), confirmed ? reportEditor : 'fixture');
            assert.equal(await page.locator('#item-note').inputValue(), later ? 'Later' : draft);
            assert.equal(await unloadAllowed(page), confirmed && !later,
                'Only an acknowledged revision with no newer edits may leave without a warning');
        } finally {
            await close();
        }
    }
}

async function untouchedPresetReports(browser, mount) {
    const interrupt = route => route.abort('connectionreset');
    for (const [reportAction, reply] of [
        ['printall', interrupt],
        ['printall', route => route.fulfill(pdf)],
        ['preview', interrupt]
    ]) {
        const {page, close, requests} = await open(browser, mount, {reportAction, preset: true});
        const saveRequested = reportAction === 'printall';
        const print = page.locator('[data-action=browserPrint]').first();
        let release;
        const waiting = new Promise(resolve => {release = resolve;});
        try {
            await page.evaluate(() => { window.open = () => null; });
            assert(await unloadAllowed(page), 'An untouched preset must begin clean');
            await page.route(origin + endpoint, async route => {
                await waiting;
                return reply(route);
            }, {times: 1});
            const pending = page.waitForRequest(origin + endpoint);
            await print.click();
            const first = await pending;
            const body = new URLSearchParams(first.postData());
            assert.equal(body.get('submit'), reportAction);
            assert.equal(body.get('formId'), '0');
            assert.equal(body.get('structuredEditor'), 'fixture');
            assert.deepEqual(JSON.parse(body.get('nativePatch')), {flag: true, note: 'Initial'});
            if (saveRequested) assert.equal(await unloadAllowed(page), false);
            release();

            const failure = saveRequested ? /Save could not be confirmed.*unavailable/ : /Preview only.*unavailable/;
            await page.locator('#status.alert-danger').filter({hasText: failure}).waitFor();
            assert.equal(await page.locator('#status a[download]').count(), 0);
            assert.equal(requests.length, 1);
            assert.equal(page.url(), origin + '/form/launch');
            assert.equal(await page.locator('[name=formId]').inputValue(), '0');
            assert.equal(await page.locator('[name=structuredEditor]').inputValue(), 'fixture');
            assert.equal(await page.locator('#item-note').inputValue(), 'Initial');
            assert(await page.locator('#item-flag').isChecked());
            assert.equal(await unloadAllowed(page), !saveRequested,
                'Only an unconfirmed save should guard an untouched preset after report failure');
            if (!saveRequested) continue;

            await page.route(origin + endpoint, route => route.fulfill({...pdf, headers: reportReceipt}), {times: 1});
            await print.click();
            await page.locator('#status').filter({hasText: /Saved revision 100.*PDF ready/}).waitFor();
            assert.equal(requests.length, 2);
            assert.equal(requests[1].postData(), first.postData(), 'Retry must send the original order unchanged');
            assert.equal(page.url(), savedLocation(100));
            assert.equal(await page.locator('[name=formId]').inputValue(), '100');
            assert.equal(await page.locator('[name=structuredEditor]').inputValue(), reportEditor);
            assert(await unloadAllowed(page), 'Acknowledged retry must release the unload guard');
        } finally {
            release();
            await close();
        }
    }
}

async function blockedClose(browser, mount) {
    const {page, close, requests, post} = await open(browser, mount, {sparse: false});
    try {
        await page.evaluate(() => {
            window.closeAttempts = 0;
            window.completions = [];
            window.close = () => {window.closeAttempts++;};
            const complete = window.completeEncounterForm;
            window.completeEncounterForm = (popup, patient, text) => {
                window.completions.push([popup === window, patient, text]);
                complete(popup, patient, text);
            };
        });
        const fallback = page.getByRole('button', {name: 'Close window', exact: true});
        await post(route => route.abort('internetdisconnected'), exit);
        await retained(page);
        assert.equal(await page.evaluate(() => window.closeAttempts), 0);
        assert.equal(await fallback.count(), 0);
        assert.doesNotMatch(await page.locator('#status').textContent(), /Automatic saving is paused/);
        await post(route => route.fulfill({json: exited}), exit);
        await page.locator('#status.alert-info').filter({hasText: /Saved revision 100/}).waitFor();
        assert.equal(await page.evaluate(() => window.closeAttempts), 1);
        assert(await page.locator('#native-form').evaluate(form => form.inert));
        assert(await unloadAllowed(page));
        assert.equal(await page.locator('#item-note').inputValue(), draft);
        assert(await fallback.isVisible());
        await fallback.click();
        assert.equal(await page.evaluate(() => window.closeAttempts), 2);
        assert.deepEqual(await page.evaluate(() => window.completions), [[true, '42', '']]);
        assert.equal(requests.length, 2);
    } finally {
        await close();
    }
}

module.exports = async function manualSaveChecks(browser, mount) {
    await cancelled(browser, mount);
    await failures(browser, mount);
    await timeout(browser, mount);
    await replay(browser, mount);
    await saveAndPrintAfterInterruption(browser, mount);
    await untouchedPresetReports(browser, mount);
    await preparationFailure(browser, mount);
    await blockedClose(browser, mount);
    for (const control of [save, exit]) {
        for (const outcome of ['confirmed', 'unavailable', 'wrong-patient']) {
            await delayedDraft(browser, mount, control, outcome);
        }
        for (const chart of ['missing', 'throws', ...panelModes]) {
            await delayedDraft(browser, mount, control, 'confirmed', chart);
        }
    }
    console.log('PASS retained drafts refresh the same chart once after confirmed Save or Save and Exit');
    console.log('PASS chart refresh failures keep confirmed drafts locked with their later answers and a visible warning');
    await autosaveHistory(browser, mount);
    await blockedHistory(browser, mount);
    console.log('PASS untouched preset save and print unload guard, missing receipt, exact retry and preview failure');
    console.log('PASS autosave and print revision history, stale replies, appointment context and unavailable history');
    console.log('PASS manual save cancellation, unavailable or invalid receipts, timeout, exact retry, navigation, save and print, and blocked close');
};
