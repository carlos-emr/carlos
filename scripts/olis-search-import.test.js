/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OLIS search: after "Import to Chart & Inbox" the page must say what happened to the results. A
// report that CARLOS already has is not stored again, and the page may not call it newly imported.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const SOURCE = fs.readFileSync(path.join(WEBAPP, 'share/javascript/olis-search.js'), 'utf8');
const ALREADY_STORED = 'FAKE already stored: {0}.';

class FakeElement {
    constructor(attributes = {}, value = '') {
        this.attributes = attributes;
        this.value = value;
        this.textContent = '';
        this.className = '';
        this.listeners = {};
        this.classList = {add() {}, remove() {}};
    }
    getAttribute(name) { return this.attributes[name] ?? null; }
    addEventListener(type, listener) { (this.listeners[type] ||= []).push(listener); }
    fire(type) { (this.listeners[type] || []).forEach((listener) => listener({preventDefault() {}})); }
}

/** Presses the import button and returns the banner once the server has answered. */
async function bannerAfterImport(answer) {
    const elements = {
        olisSearchApp: new FakeElement({'data-import-url': '/carlos/olis/import',
            'data-already-stored': ALREADY_STORED}),
        olisDemographicNo: new FakeElement({}, '1001'),
        olisImportBtn: new FakeElement(),
        olisStatusBanner: new FakeElement(),
    };
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelector: () => null, createElement: () => new FakeElement()};
    const window = new FakeElement();
    Object.assign(window, {document, URL, location: {search: ''},
        fetch: () => Promise.resolve({status: 200, json: () => Promise.resolve(answer)})});
    vm.runInNewContext(SOURCE, {window, document, URLSearchParams});
    elements.olisImportBtn.fire('click');
    await new Promise((resolve) => setImmediate(resolve));
    return elements.olisStatusBanner;
}

const imported = (labNumber) => ({status: 'INGESTED', labNumber});
const stored = (labNumber) => ({status: 'DUPLICATE_SKIPPED', labNumber});

test('says that a report was already stored', async () => {
    const banner = await bannerAfterImport({ok: true, imported: [stored(1001)]});
    assert.equal(banner.textContent, 'FAKE already stored: 1001.');
    assert.match(banner.className, /alert-info/);
});

test('names every new report as imported', async () => {
    const banner = await bannerAfterImport({ok: true, imported: [imported(1002), imported(1003)]});
    assert.equal(banner.textContent, 'Imported OLIS result into chart and inbox (Lab #1002, 1003).');
    assert.match(banner.className, /alert-success/);
});

test('tells new reports from stored ones when a search returned both', async () => {
    const banner = await bannerAfterImport({ok: true, imported: [stored(1001), imported(1004), stored(1005)]});
    assert.equal(banner.textContent, 'Imported OLIS result into chart and inbox (Lab #1004). FAKE already stored: 1001, 1005.');
    assert.match(banner.className, /alert-success/);
});

test('has the text in every language of the page', () => {
    const page = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/olis/search.jsp'), 'utf8');
    const key = /data-already-stored="<fmt:message key="([\w.]+)"\/>"/.exec(page)?.[1];
    assert.ok(key, 'the page gives the script the translated text');
    for (const language of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
        const texts = fs.readFileSync(path.join(__dirname, `../src/main/resources/oscarResources_${language}.properties`), 'latin1');
        const text = texts.split('\n').find((line) => line.startsWith(`${key}=`));
        assert.match(text ?? '', /\{0\}/, language);
    }
});
