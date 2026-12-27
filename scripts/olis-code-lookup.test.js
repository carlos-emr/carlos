/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OLIS search: the two code filters hold only the first of thousands of codes. The field above each
// one must find the rest, without losing what was already chosen.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const SOURCE = fs.readFileSync(path.join(WEBAPP, 'share/javascript/olis-code-lookup.js'), 'utf8');

class FakeElement {
    constructor(attributes = {}) {
        this.attributes = attributes;
        this.value = '';
        this.textContent = '';
        this.listeners = {};
    }
    getAttribute(name) { return this.attributes[name] ?? null; }
    addEventListener(type, listener) { (this.listeners[type] ||= []).push(listener); }
    fire(type, event = {}) { (this.listeners[type] || []).forEach((listener) => listener(event)); }
}

class FakeOption extends FakeElement {
    constructor(value = '', text = '', selected = false) {
        super();
        this.value = value;
        this.textContent = text;
        this.selected = selected;
    }
    get text() { return this.textContent.trim(); }
}

/** The page with two listed request codes and a server that answers when the test says so. */
function openPage(note = 'FAKE list is shortened') {
    const form = new FakeElement();
    const list = new FakeElement();
    list.options = [new FakeOption('TR90001-1', '\n  TR90001-1 - FAKE Sodium\n'), new FakeOption('TR90002-9', 'TR90002-9 - FAKE Potassium')];
    list.replaceChildren = (...options) => { list.options = options; };
    const elements = {
        olisSearchApp: new FakeElement({'data-codes-url': '/carlos/olis/codes', 'data-codes-shortened': 'FAKE list is shortened',
            'data-codes-none': 'FAKE nothing found', 'data-codes-failed': 'FAKE lookup failed'}),
        olisRequestCodeFind: new FakeElement({'data-code-table': 'REQUEST', 'data-code-list': 'olisRequestCodes',
            'aria-describedby': 'olisRequestCodesNote'}),
        olisRequestCodes: list,
        olisRequestCodesNote: new FakeElement(),
    };
    elements.olisRequestCodesNote.textContent = note;
    elements.olisRequestCodeFind.form = form;
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelectorAll: () => [elements.olisRequestCodeFind], createElement: () => new FakeOption()};
    const requests = [];
    const timers = new Map();
    const window = {
        setTimeout: (callback) => { timers.set(timers.size + 1, callback); return timers.size; },
        clearTimeout: (id) => { if (id) { timers.set(id, () => {}); } },
        fetch: (url) => new Promise((resolve, reject) => requests.push({url, reject,
            answer: (codes, shortened = false, status = 200) => resolve({ok: status === 200, status,
                json: () => Promise.resolve({ok: true, codes, shortened})})})),
    };
    vm.runInNewContext(SOURCE, {window, document});
    const wait = () => { const due = [...timers.keys()]; due.forEach((id) => { const run = timers.get(id); timers.set(id, () => {}); run(); }); };
    return {
        field: elements.olisRequestCodeFind, form, list, note: elements.olisRequestCodesNote, requests, wait,
        type(text) { this.field.value = text; this.field.fire('input'); wait(); },
        codes: () => list.options.map((option) => option.value),
    };
}

const settled = () => new Promise((resolve) => setImmediate(resolve));
const glucose = {code: 'TR94000-1', name: 'FAKE Glucose & <b>fasting</b>'};

test('lists the codes that the server finds', async () => {
    const page = openPage();
    page.type(' glucose & more ');
    assert.deepEqual(page.requests.map((request) => request.url), ['/carlos/olis/codes?table=REQUEST&query=glucose%20%26%20more']);
    page.requests[0].answer([glucose]);
    await settled();
    assert.deepEqual(page.codes(), ['TR94000-1']);
    assert.equal(page.list.options[0].textContent, 'TR94000-1 - FAKE Glucose & <b>fasting</b>');
    assert.equal(page.note.textContent, '');
});

test('keeps the chosen codes in the list and chosen', async () => {
    const page = openPage();
    page.list.options[1].selected = true;
    page.type('gl');
    page.requests[0].answer([{code: 'TR90002-9', name: 'FAKE Potassium'}, glucose], true);
    await settled();
    assert.deepEqual(page.codes(), ['TR90002-9', 'TR94000-1']);
    assert.deepEqual(page.list.options.map((option) => option.selected), [true, false]);
    assert.equal(page.note.textContent, 'FAKE list is shortened');
});

test('shows the first list again when the field is emptied', async () => {
    const page = openPage();
    page.type('glucose');
    page.requests[0].answer([]);
    await settled();
    assert.deepEqual(page.codes(), []);
    assert.equal(page.note.textContent, 'FAKE nothing found');
    page.type('');
    assert.deepEqual(page.codes(), ['TR90001-1', 'TR90002-9']);
    assert.equal(page.list.options[0].textContent, 'TR90001-1 - FAKE Sodium');
    assert.equal(page.note.textContent, 'FAKE list is shortened');
    assert.equal(page.requests.length, 1);
});

test('shows the first list again after a reset of the form', async () => {
    const page = openPage();
    page.type('glucose');
    page.requests[0].answer([glucose]);
    await settled();
    page.form.fire('reset');
    page.field.value = '';
    page.wait();
    assert.deepEqual(page.codes(), ['TR90001-1', 'TR90002-9']);
});

test('ignores an answer that a later lookup has overtaken', async () => {
    const page = openPage();
    page.type('glu');
    page.type('sodium');
    page.requests[1].answer([{code: 'TR90001-1', name: 'FAKE Sodium'}]);
    await settled();
    page.requests[0].answer([glucose]);
    await settled();
    assert.deepEqual(page.codes(), ['TR90001-1']);
});

test('says so when the lookup fails and leaves the list alone', async () => {
    for (const fail of [(request) => request.answer([], false, 503), (request) => request.reject(new TypeError('offline'))]) {
        const page = openPage();
        page.type('glucose');
        fail(page.requests[0]);
        await settled();
        assert.equal(page.note.textContent, 'FAKE lookup failed');
        assert.deepEqual(page.codes(), ['TR90001-1', 'TR90002-9']);
    }
});

test('looks the code up on Enter and does not send the OLIS search', () => {
    const page = openPage();
    let prevented = false;
    page.field.value = 'glucose';
    page.field.fire('keydown', {key: 'Enter', preventDefault() { prevented = true; }});
    assert.equal(prevented, true);
    assert.equal(page.requests.length, 1);
});
