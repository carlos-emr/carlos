/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OLIS search: a laboratory's notes can change how a result is read, so the result list has to show
// the notes on the whole report as well as those on a request or on one result.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/share/javascript/olis-search.js'), 'utf8');

class FakeElement {
    constructor(value = '') {
        this.value = value;
        this.textContent = '';
        this.options = [];
        this.children = [];
        this.listeners = {};
        this.classList = {add() {}, remove() {}};
    }
    get firstChild() { return this.children[0] || null; }
    removeChild(child) { this.children = this.children.filter((kept) => kept !== child); }
    appendChild(child) { this.children.push(child); return child; }
    getAttribute() { return '/carlos/olis/query'; }
    addEventListener(type, listener) { this.listeners[type] = listener; }
    text() { return [this.textContent, ...this.children.flatMap((child) => child.text())].filter(Boolean); }
}

/** The lines of the result list after a search that answers with the given report. */
async function shownFor(report) {
    const elements = {olisSearchApp: new FakeElement(), olisQueryForm: new FakeElement(),
        olisResultsContainer: new FakeElement(), olisTransport: new FakeElement('FHIR_R4')};
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelector: () => null, createElement: () => new FakeElement()};
    const window = new FakeElement();
    Object.assign(window, {document, URL, location: {search: ''}, fetch: () => Promise.resolve(
        {status: 200, json: () => Promise.resolve({ok: true, reports: [report]})})});
    vm.runInNewContext(SOURCE, {window, document, URLSearchParams});
    elements.olisQueryForm.listeners.submit({preventDefault() {}});
    await new Promise((resolve) => setImmediate(resolve));
    return elements.olisResultsContainer.text();
}

test('shows the notes on the whole report before its results', async () => {
    const shown = await shownFor({placerGroupNumber: 'FAKE-PGN',
        reportNotes: ['FAKE specimen partly spilled', 'FAKE repeat advised'],
        testRequests: [{requestName: 'FAKE Panel', requestNotes: ['FAKE order note'], observations: []}]});

    const at = (line) => shown.indexOf(line);
    assert.ok(at('Report Note: FAKE specimen partly spilled') > 0, shown.join('\n'));
    assert.ok(at('Report Note: FAKE repeat advised') > at('Report Note: FAKE specimen partly spilled'));
    assert.ok(at('FAKE Panel') > at('Report Note: FAKE repeat advised'));
    assert.ok(at('Order Note: FAKE order note') > at('FAKE Panel'));
});

test('shows a report without notes as before', async () => {
    const shown = await shownFor({placerGroupNumber: 'FAKE-PGN',
        testRequests: [{requestName: 'FAKE Panel', observations: []}]});

    assert.ok(shown.includes('FAKE Panel'));
    assert.ok(!shown.some((line) => line.startsWith('Report Note')));
});
