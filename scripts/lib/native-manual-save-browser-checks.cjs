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
const draft = 'First & second\nÉ + 55%';
const save = '[data-action="save"]';
const exit = '[data-action="saveExit"]';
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
    const {page, close} = await mount(browser, sample(options), {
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
    await page.evaluate(path => {
        const form = document.getElementById('native-form');
        form.setAttribute('action', path);
        form.elements.namedItem('form_link').value = 'sample.jsp';
        form.elements.namedItem('form_class').value = 'Sample';
    }, endpoint);
    // Install CARLOS's real guard after page load so the submit capture hook must provide the token.
    await page.addScriptTag({content: guard});
    await page.locator('#item-note').fill(draft);
    await page.locator('#item-flag').check();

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
            assert.equal(data.get('note'), draft.replace('\n', '\r\n'));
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
    await blockedClose(browser, mount);
    console.log('PASS manual save cancellation, unavailable or invalid receipts, timeout, exact retry, navigation and blocked close');
};
