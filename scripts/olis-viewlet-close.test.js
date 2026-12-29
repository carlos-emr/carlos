/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OLIS search: while the consent viewlet is open, Ontario Health's context service holds the
// patient it was opened for. However the user leaves the consent step, the page must report that
// it ended, because the server closes the patient on that report.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/share/javascript/olis-search.js'), 'utf8');
const VIEWLET = 'https://viewlet.example.test';
const READY = {ok: true, viewletUrl: `${VIEWLET}/viewlet?launch=fake`, viewletOrigin: VIEWLET,
    frameOrigins: [VIEWLET]};

class FakeElement {
    constructor(attributes = {}, value = '') {
        this.attributes = attributes;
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
    getAttribute(name) { return this.attributes[name] ?? null; }
    addEventListener(type, listener) { (this.listeners[type] ||= []).push(listener); }
    fire(type, event = {}) {
        (this.listeners[type] || []).forEach((listener) => listener({preventDefault() {}, ...event}));
    }
}

/** The search page as far as the script needs it; answers maps an address to the reply it gets. */
function searchPage(answers = {}) {
    const elements = {
        olisSearchApp: new FakeElement({
            'data-query-url': '/carlos/olis/query',
            'data-consent-decision-url': '/carlos/olis/consentDecision',
            'data-consent-context-url': '/carlos/olis/consentContext',
            'data-viewlet-attempt-url': '/carlos/olis/viewletAttempt',
            'data-viewlet-outcome-url': '/carlos/olis/viewletOutcome',
        }),
        olisTransport: new FakeElement({}, 'FHIR_R4'),
        olisDemographicNo: new FakeElement({}, '1001'),
        olisConsentReason: new FakeElement({}, 'FAKE reason'),
    };
    for (const id of ['olisQueryForm', 'olisConsentPanel', 'olisConsentNotice', 'olisStatusBanner',
        'olisConsentContinueBtn', 'olisConsentRefuseBtn', 'olisConsentCancelBtn', 'olisPcoiFrameContainer',
        'olisPcoiFrame', 'olisResultsContainer']) {
        elements[id] = new FakeElement();
    }
    elements.olisPcoiFrame.contentWindow = {};
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelector: () => null, createElement: () => new FakeElement()};
    const sent = [];
    const window = new FakeElement();
    Object.assign(window, {document, URL, location: {search: ''}, fetch(url, options) {
        const params = Object.fromEntries(new URLSearchParams(options.body));
        sent.push({url, params, keepalive: options.keepalive === true});
        const answer = answers[url] ?? {ok: true};
        return Promise.resolve(answer).then((body) => ({status: 200, json: () => Promise.resolve(body)}));
    }});
    vm.runInNewContext(SOURCE, {window, document, URLSearchParams});
    return {
        elements, window,
        press: (id) => elements[id].fire(id === 'olisQueryForm' ? 'submit' : 'click'),
        sentTo: (action) => sent.filter((request) => request.url === `/carlos/olis/${action}`),
        settled: () => new Promise((resolve) => setImmediate(resolve)),
    };
}

async function pageWithViewletOpen() {
    const page = searchPage({'/carlos/olis/consentContext': READY});
    page.press('olisConsentContinueBtn');
    await page.settled();
    assert.equal(page.elements.olisPcoiFrame.src, READY.viewletUrl);
    return page;
}

function assertEnded(page, ending) {
    assert.deepEqual(page.sentTo('viewletOutcome').map((request) => request.params),
        [{demographicNo: '1001', ending}]);
    assert.equal(page.elements.olisPcoiFrame.src, 'about:blank');
    assert.ok(page.elements.olisPcoiFrameContainer.classList.contains('d-none'));
}

for (const [button, decision] of [['olisConsentCancelBtn', 'CANCEL'], ['olisConsentRefuseBtn', 'REFUSE']]) {
    test(`${decision} with the viewlet open ends it and is still recorded`, async () => {
        const page = await pageWithViewletOpen();

        page.press(button);
        await page.settled();

        assertEnded(page, 'CONTEXT_ABANDONED');
        assert.deepEqual(page.sentTo('consentDecision').map((request) => request.params.decision), [decision]);
    });
}

test('a new search with the viewlet open ends it', async () => {
    const page = await pageWithViewletOpen();

    page.press('olisQueryForm');
    await page.settled();

    assertEnded(page, 'CONTEXT_ABANDONED');
    assert.equal(page.sentTo('query').length, 1);
});

test('leaving the page with the viewlet open reports it in a request that outlives the page', async () => {
    const page = await pageWithViewletOpen();

    page.window.fire('pagehide');
    page.window.fire('pagehide');

    assertEnded(page, 'WINDOW_LEFT');
    assert.equal(page.sentTo('viewletOutcome')[0].keepalive, true);
});

test('nothing is reported when no viewlet is open', async () => {
    const page = searchPage();

    page.press('olisConsentCancelBtn');
    page.press('olisQueryForm');
    page.window.fire('pagehide');
    await page.settled();

    assert.deepEqual(page.sentTo('viewletOutcome'), []);
});

test('cancelling before the viewlet address arrives ends the step when it does', async () => {
    let arrive;
    const page = searchPage({'/carlos/olis/consentContext': new Promise((resolve) => { arrive = resolve; })});
    page.press('olisConsentContinueBtn');
    page.press('olisConsentCancelBtn');
    await page.settled();
    assert.deepEqual(page.sentTo('viewletOutcome'), []);

    arrive(READY);
    await page.settled();

    assert.deepEqual(page.sentTo('viewletOutcome').map((request) => request.params),
        [{demographicNo: '1001', ending: 'CONTEXT_ABANDONED'}]);
    assert.equal(page.elements.olisPcoiFrame.src, '');
});

test('a viewlet address the page does not accept ends the step', async () => {
    const page = searchPage({'/carlos/olis/consentContext': {...READY, viewletOrigin: 'https://other.example.test'}});

    page.press('olisConsentContinueBtn');
    await page.settled();

    assert.deepEqual(page.sentTo('viewletOutcome').map((request) => request.params),
        [{demographicNo: '1001', ending: 'NOT_LOADED'}]);
    assert.match(page.elements.olisStatusBanner.className, /alert-danger/);
});

test('the report names the patient the viewlet was opened for, whatever the field says now', async () => {
    const page = await pageWithViewletOpen();
    page.elements.olisDemographicNo.value = '1002';

    page.window.fire('message', {origin: VIEWLET, source: page.elements.olisPcoiFrame.contentWindow,
        data: {appVersion: '1.0', successes: [{code: ['201']}]}});
    await page.settled();

    assert.equal(page.sentTo('viewletOutcome')[0].params.demographicNo, '1001');
});

test('Continue cannot be pressed again until the first request and its ending are answered', async () => {
    let arrive;
    const page = searchPage({'/carlos/olis/consentContext': new Promise((resolve) => { arrive = resolve; })});

    page.press('olisConsentContinueBtn');
    assert.equal(page.elements.olisConsentContinueBtn.disabled, true);

    arrive(READY);
    await page.settled();
    assert.equal(page.elements.olisConsentContinueBtn.disabled, false);
});
