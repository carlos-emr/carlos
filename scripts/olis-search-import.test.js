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

/** Presses the import button and returns the page once the server has given all its answers. */
async function pageAfterImport(answers, confirms = false, onPost = () => {}) {
    const elements = {
        olisSearchApp: new FakeElement({'data-import-url': '/carlos/olis/import',
            'data-already-stored': ALREADY_STORED, 'data-left-out': 'FAKE left out: {0}.',
            'data-merged-into': 'FAKE see chart {0}.'}),
        olisDemographicNo: new FakeElement({}, '1001'),
        olisImportBtn: new FakeElement(),
        olisStatusBanner: new FakeElement(),
    };
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelector: () => null, createElement: () => new FakeElement()};
    const window = new FakeElement();
    const posts = [];
    const questions = [];
    Object.assign(window, {document, URL, location: {search: ''},
        confirm: (question) => { questions.push(question); return confirms; },
        fetch: (url, request) => {
            posts.push(Object.fromEntries(new URLSearchParams(request.body)));
            onPost(elements.olisImportBtn);
            return Promise.resolve({status: 200, json: () => Promise.resolve(answers[posts.length - 1])});
        }});
    vm.runInNewContext(SOURCE, {window, document, URLSearchParams});
    elements.olisImportBtn.fire('click');
    for (let turn = 0; turn < 3; turn++) await new Promise((resolve) => setImmediate(resolve));
    return {banner: elements.olisStatusBanner, button: elements.olisImportBtn, posts, questions};
}

async function bannerAfterImport(answer) {
    return (await pageAfterImport([answer])).banner;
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

test('says how many results were left out because they name another patient', async () => {
    const banner = await bannerAfterImport({ok: true, imported: [imported(1006)], otherPatients: 2});
    assert.equal(banner.textContent, 'Imported OLIS result into chart and inbox (Lab #1006). FAKE left out: 2.');
    assert.match(banner.className, /alert-warning/);
});

test('names the chart that got the results when the open one was merged into it', async () => {
    const banner = await bannerAfterImport({ok: true, imported: [imported(1009)], otherPatients: 0, mergedInto: 1099});
    assert.equal(banner.textContent, 'Imported OLIS result into chart and inbox (Lab #1009). FAKE see chart 1099.');
    const same = await bannerAfterImport({ok: true, imported: [imported(1009)], otherPatients: 0, mergedInto: 0});
    assert.equal(same.textContent, 'Imported OLIS result into chart and inbox (Lab #1009).');
});

const NOT_CONFIRMED = {ok: false, errorCode: 'PATIENT_NOT_CONFIRMED', message: 'FAKE last name differs.'};

test('imports after a question when the chart cannot confirm the patient', async () => {
    const page = await pageAfterImport([NOT_CONFIRMED, {ok: true, imported: [imported(1007)]}], true);
    assert.deepEqual(page.questions, ['FAKE last name differs.']);
    assert.deepEqual(page.posts, [{demographicNo: '1001'}, {demographicNo: '1001', patientConfirmed: 'true'}]);
    assert.equal(page.banner.textContent, 'Imported OLIS result into chart and inbox (Lab #1007).');
});

test('imports nothing when the user does not confirm the patient', async () => {
    const page = await pageAfterImport([NOT_CONFIRMED], false);
    assert.equal(page.posts.length, 1);
    assert.equal(page.banner.textContent, 'FAKE last name differs.');
});

test('takes no second click before the server has answered', async () => {
    const disabled = [];
    const page = await pageAfterImport([NOT_CONFIRMED, {ok: true, imported: [imported(1008)]}], true,
        (button) => disabled.push(button.disabled));
    assert.deepEqual(disabled, [true, true], 'while each of the two requests runs');
    assert.equal(page.button.disabled, false, 'after the last answer');
});

for (const name of ['already-stored', 'left-out', 'merged-into']) {
    test(`has the text ${name} in every language of the page`, () => {
        const page = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/olis/search.jsp'), 'utf8');
        const key = new RegExp(`data-${name}="<fmt:message key="([\\w.]+)"/>"`).exec(page)?.[1];
        assert.ok(key, 'the page gives the script the translated text');
        for (const language of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
            const texts = fs.readFileSync(path.join(__dirname, `../src/main/resources/oscarResources_${language}.properties`), 'latin1');
            const text = texts.split('\n').find((line) => line.startsWith(`${key}=`));
            assert.match(text ?? '', /\{0\}/, language);
        }
    });
}
