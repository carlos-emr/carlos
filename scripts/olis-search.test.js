/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OLIS search: the answer of Ontario Health's consent window decides what the user is told and
// whether the search runs again with the override. The messages are those of its developer guide.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const SOURCE = fs.readFileSync(path.join(WEBAPP, 'share/javascript/olis-search.js'), 'utf8');
const PAGE = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/olis/search.jsp'), 'utf8');
const VIEWLET = 'https://viewlet.example.test';
const TEXTS = ['cancelled', 'failed', 'partly', 'none', 'not-recorded'];

class FakeElement {
    constructor(attributes = {}, value = '') {
        this.attributes = {...attributes};
        this.value = value;
        this.src = '';
        this.textContent = '';
        this.className = '';
        this.options = [];
        this.children = [];
        this.listeners = {};
        const classes = new Set(['d-none']);
        this.classList = {add: (name) => classes.add(name), remove: (name) => classes.delete(name),
            contains: (name) => classes.has(name)};
    }
    get firstChild() { return this.children[0] || null; }
    removeChild(child) { this.children = this.children.filter((kept) => kept !== child); }
    appendChild(child) { this.children.push(child); return child; }
    scrollIntoView() { this.broughtIntoView = true; }
    getAttribute(name) { return this.attributes[name] ?? null; }
    addEventListener(type, listener) { (this.listeners[type] ||= []).push(listener); }
    fire(type, event = {}) {
        (this.listeners[type] || []).forEach((listener) => listener({preventDefault() {}, ...event}));
    }
    text() { return [this.textContent, ...this.children.flatMap((child) => child.text())].filter(Boolean); }
}

/** The search page as far as the script needs it; answers maps an action to its replies, the last one repeated. */
function searchPage(answers = {}) {
    const elements = {
        olisSearchApp: new FakeElement({
            'data-query-url': '/carlos/olis/query',
            'data-consent-decision-url': '/carlos/olis/consentDecision',
            'data-consent-context-url': '/carlos/olis/consentContext',
            'data-viewlet-attempt-url': '/carlos/olis/viewletAttempt',
            'data-viewlet-outcome-url': '/carlos/olis/viewletOutcome',
            ...Object.fromEntries(TEXTS.map((name) => [`data-consent-${name}`, `FAKE ${name}`])),
        }),
        olisTransport: new FakeElement({}, 'FHIR_R4'),
        olisDemographicNo: new FakeElement({}, '1001'),
    };
    for (const id of ['olisQueryForm', 'olisConsentPanel', 'olisConsentNotice', 'olisStatusBanner',
        'olisConsentContinueBtn', 'olisConsentRefuseBtn', 'olisConsentCancelBtn', 'olisPcoiFrameContainer',
        'olisPcoiFrame', 'olisResultsContainer']) {
        elements[id] = new FakeElement();
    }
    elements.olisPcoiFrame.contentWindow = {name: 'the consent window'};
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelector: () => null, createElement: () => new FakeElement()};
    const sent = [];
    const window = new FakeElement();
    Object.assign(window, {document, URL, location: {search: ''}, fetch(url, options) {
        const action = url.replace('/carlos/olis/', '');
        const replies = answers[action] ?? [{ok: true}];
        const reply = replies.length > 1 ? replies.shift() : replies[0];
        sent.push({action, params: new URLSearchParams(options.body), keepalive: options.keepalive === true});
        return Promise.resolve(reply).then((body) => {
            if (body instanceof Error) {
                throw body;
            }
            return {status: 200, json: () => Promise.resolve(body)};
        });
    }});
    vm.runInNewContext(SOURCE, {window, document, URLSearchParams});
    return {
        elements, window,
        press: (id) => elements[id].fire(id === 'olisQueryForm' ? 'submit' : 'click'),
        sentTo: (action) => sent.filter((request) => request.action === action),
        settled: () => new Promise((resolve) => setImmediate(resolve)),
    };
}

/** The search page with the consent window open; outcome is what the server makes of its answer. */
async function pageWithViewletOpen(outcome, queries = [{ok: true, reports: []}]) {
    const page = searchPage({consentContext: [{ok: true, viewletUrl: `${VIEWLET}/viewlet?launch=fake`,
        viewletOrigin: VIEWLET, frameOrigins: [VIEWLET]}], viewletOutcome: [outcome], query: queries});
    page.press('olisConsentContinueBtn');
    await page.settled();
    return page;
}

async function answer(page, data, event = {}) {
    page.window.fire('message', {origin: VIEWLET, source: page.elements.olisPcoiFrame.contentWindow, data, ...event});
    await page.settled();
}

const codes = (page, name) => page.sentTo('viewletOutcome')[0].params.getAll(name);
const banner = (page) => page.elements.olisStatusBanner;

const SUCCESSES = [
    {code: ['PCOI_CONSENT_SUCCESS_02', '201'], microService: 'DHDR', reason: 'success',
        lobTxId: {DHDR: 'FAKE-TX-1', PCOI: 'FAKE-TX-2'}},
    {code: ['PCOI_CONSENT_SUCCESS_01'], microService: 'PCOI', reason: 'success', lobTxId: {PCOI: 'FAKE-TX-2'}},
];
const CANCELLED = {appVersion: '1.0', utility: {code: ['PCOI_CONSENT_CANCELLED']}};

for (const [form, wrap] of [['object', (data) => data], ['text', JSON.stringify]]) {
    test(`a success sent as ${form} runs the search again with the override`, async () => {
        const page = await pageWithViewletOpen(
            {ok: true, finalOutcome: 'OVERRIDE_REPORTED', retrySearch: true, overrideGranted: true});

        await answer(page, wrap({appVersion: '1.0', successes: SUCCESSES}));

        assert.deepEqual(codes(page, 'success'), ['PCOI_CONSENT_SUCCESS_02', '201', 'PCOI_CONSENT_SUCCESS_01']);
        assert.deepEqual([...codes(page, 'error'), ...codes(page, 'utility'), ...codes(page, 'dropped')], []);
        assert.equal(codes(page, 'ending')[0], 'MESSAGE');
        assert.deepEqual(page.sentTo('query').map((query) => query.params.get('consentOverride')), ['true']);
        assert.equal(banner(page).textContent, '');
        assert.ok(page.elements.olisPcoiFrameContainer.classList.contains('d-none'));
    });
}

test('a cancelled consent step is said, and the message outlives the repeated search', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false});

    await answer(page, CANCELLED);

    assert.deepEqual(codes(page, 'utility'), ['PCOI_CONSENT_CANCELLED']);
    assert.deepEqual(page.sentTo('query').map((query) => query.params.get('consentOverride')), ['false']);
    assert.equal(banner(page).textContent, 'FAKE cancelled');
    assert.match(banner(page).className, /alert-warning/);
    assert.ok(banner(page).broughtIntoView, 'the consent window is lower on the page than the message');
});

test('a failed consent step is said with what Ontario Health answered', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_ERROR', retrySearch: true, overrideGranted: false});

    await answer(page, {appVersion: '1.0', errors: [
        {code: ['PCOI_CONSENT_TIMEOUT'], microService: 'PCOI', reason: 'Downstream system did not return timely response'},
        {code: ['###', '###'], microService: 'PCOI', reason: '501 DHIR Not In Service'}]});

    assert.deepEqual(codes(page, 'error'), ['PCOI_CONSENT_TIMEOUT']);
    assert.deepEqual(codes(page, 'dropped'), ['2']);
    assert.equal(banner(page).textContent, 'FAKE failed (PCOI_CONSENT_TIMEOUT '
        + 'Downstream system did not return timely response; 501 DHIR Not In Service)');
    assert.match(banner(page).className, /alert-danger/);
    // What the window says is shown to the user only; the server gets codes.
    assert.ok(!page.sentTo('viewletOutcome')[0].params.toString().includes('timely'));
});

test('a failure whose codes cannot be read is still a failure', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'NO_RESULT_REPORTED', retrySearch: true, overrideGranted: false});

    await answer(page, {appVersion: '1.0',
        errors: [{code: ['###', '###'], microService: 'PCOI', reason: '501 DHIR Not In Service'}]});

    assert.equal(banner(page).textContent, 'FAKE failed (501 DHIR Not In Service)');
});

test('an error beside a success is said as well', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'OVERRIDE_REPORTED', retrySearch: true, overrideGranted: true});

    await answer(page, {appVersion: '1.0', successes: SUCCESSES, utility: CANCELLED.utility,
        errors: [{code: ['###', '###'], microService: 'PDF', reason: '500 Internal Server Error'}]});

    assert.deepEqual(page.sentTo('query').map((query) => query.params.get('consentOverride')), ['true']);
    assert.equal(banner(page).textContent, 'FAKE partly (500 Internal Server Error)');
});

test('an answer without a result is said', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'NO_RESULT_REPORTED', retrySearch: true, overrideGranted: false});

    await answer(page, {appVersion: '1.0', utility: {code: []}});

    assert.equal(banner(page).textContent, 'FAKE none');
});

test('messages that are not the consent window\'s answer leave it open', async () => {
    const page = await pageWithViewletOpen({ok: true});
    const success = {appVersion: '1.0', successes: SUCCESSES};

    await answer(page, success, {origin: 'https://other.example.test'});
    await answer(page, success, {source: {name: 'another window of the same site'}});
    await answer(page, success, {source: null});
    for (const other of [null, 'FAKE text', '[]', '{"type":"resize","height":600}', {type: 'ready'}, [SUCCESSES], 7,
        {success: ['201']}]) {
        await answer(page, other);
    }

    assert.equal(page.sentTo('viewletOutcome').length, 0);
    assert.equal(page.sentTo('query').length, 0);
    assert.equal(page.elements.olisPcoiFrame.src, `${VIEWLET}/viewlet?launch=fake`);

    await answer(page, CANCELLED);
    assert.equal(page.sentTo('viewletOutcome').length, 1);
});

test('an answer sent twice is recorded once, in a request that outlives the page', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false});

    answer(page, CANCELLED);
    await answer(page, CANCELLED);

    assert.equal(page.sentTo('viewletOutcome').length, 1);
    assert.equal(page.sentTo('viewletOutcome')[0].keepalive, true);
    assert.equal(banner(page).textContent, 'FAKE cancelled');
    assert.equal(page.elements.olisConsentContinueBtn.disabled, false);
});

test('an answer the server did not get is said', async () => {
    const page = await pageWithViewletOpen(new Error('FAKE connection lost'));

    await answer(page, {appVersion: '1.0', successes: SUCCESSES});

    assert.equal(page.sentTo('query').length, 0);
    assert.equal(banner(page).textContent, 'FAKE not-recorded');
    assert.match(banner(page).className, /alert-danger/);
});

test('a repeated search that fails keeps the word about the consent step', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false},
        [{ok: false, message: 'FAKE search failed'}]);

    await answer(page, CANCELLED);

    assert.equal(banner(page).textContent, 'FAKE cancelled FAKE search failed');
    assert.match(banner(page).className, /alert-danger/);
});

test('has the texts in every language of the page', () => {
    for (const name of TEXTS) {
        const key = new RegExp(`data-consent-${name}="<fmt:message key="([\\w.]+)"/>"`).exec(PAGE)?.[1];
        assert.ok(key, `the page gives the script the text ${name}`);
        for (const language of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
            const texts = fs.readFileSync(
                path.join(__dirname, `../src/main/resources/oscarResources_${language}.properties`), 'latin1');
            const text = texts.split('\n').find((line) => line.startsWith(`${key}=`));
            assert.match(text ?? '', /=[^"&<>]{20,}$/, `${language} ${key}`);
        }
    }
});
