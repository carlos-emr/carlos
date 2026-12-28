/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const {before, it} = require('node:test');
const assert = require('node:assert/strict');
const {registerHooks} = require('node:module');
const path = require('node:path');

let Session;
let FormModel;
const directory = path.join(__dirname, '../src/main/webapp/js/native-form/');

// Exercise the real session, answer parser and model with a controlled dialog response.
before(async () => {
    const hook = registerHooks({load(url, context, next) {
        if (!url.endsWith('/native-form/dialogs.js')) return next(url, context);
        return {format: 'module', shortCircuit: true, source: `
            export const isDialogOpen = () => false, tickButtons = () => {}, inform = async () => {};
            export async function confirm(text) { return globalThis.decide(text); }
            export async function showDialog(options) { return globalThis.decide(options.title, options); }
        `};
    }});
    try {
        [{Session}, {FormModel}] = await Promise.all(['session', 'model'].map(name => import(directory + name + '.js')));
    } finally {
        hook.deregister();
    }
});

function editor(t, {values = {}, initial, draft, unavailable = [], behaviour = {}, accept = true, mode = 'off'} = {}) {
    const notices = {}, requests = [], events = {}, dialogs = [], addresses = [];
    const noop = () => {};
    const globals = {
        decide(message, options) { dialogs.push(message); return typeof accept === 'function' ? accept(options) : accept; },
        location: {href: 'https://example.invalid/carlos/form/native?form=f&formId=5'},
        history: {replaceState(state, title, url) { addresses.push(url); }},
        window: {opener: null, refreshEncounterForms: () => true}, addEventListener: noop,
        document: {querySelector: () => ({value: 'FAKE'}), visibilityState: 'hidden',
            addEventListener(type, fn) { events[type] = fn; },
            createElement: () => ({append: noop, setAttribute(key, value) { this[key] = key === 'checked' || value; }, addEventListener: noop})}
    };
    for (const [key, value] of Object.entries(globals)) {
        const previous = Object.getOwnPropertyDescriptor(globalThis, key);
        Object.defineProperty(globalThis, key, {value, configurable: true});
        t.after(() => previous ? Object.defineProperty(globalThis, key, previous) : delete globalThis[key]);
    }
    t.mock.method(globalThis, 'setInterval', () => 1);
    const q = type => ({type, text: 'FAKE', page: 'p', group: null, options: [], maxLength: null});
    const data = {view: 'edit', form: {language: 'en'}, urls: {save: '/save', draft: '/draft'},
        record: {id: '5', isNew: false, isReadOnly: false}, editor: {token: 'first'}, groups: {},
        parameters: {}, clinic: {}, facts: {}, results: {}, undisplayed: [], unavailable,
        questions: {note: q('string'), yes: q('boolean'), no: q('boolean'), mirror: q('boolean'), dose: q('decimal')},
        layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values, rows: {}}, initial, draft,
        behaviour: {lifecycle: {autosave: {mode, seconds: 3600}}, ...behaviour}};
    const model = new FormModel(data);
    const view = {main: {setAttribute: noop, removeAttribute: noop}, notices: {querySelectorAll: () => []},
        sheet: {}, state: {textContent: ''}, setState: noop, notice(id, details) { notices[id] = details; },
        announce: noop, tellPaper: noop, clearIssues: noop, updateOffers: noop, settled: noop,
        nameOf: cell => cell.id, namesOf: ids => ids, wordsOf: (cell, answer) => (answer ?? cell.answer).text,
        withoutControl: () => ({answers: [], details: []}), textOf: () => 'Check dose',
        sentenceOfFinding: () => 'Check dose', wording: text => text};
    const session = new Session(data, model, view);
    session.commands = {start: (_source, action) => action()};
    session.server.send = async (url, body) => { requests.push(body); return {state: 'ok', data: {}}; };
    session.start();
    return {model, session, requests, events, dialogs, addresses, notices, restore: () => notices.draft.actions[0].run()};
}

it('requests a corrected copy using the saved revision even when the editor has unsaved changes', async t => {
    const {session, model, requests} = editor(t, {accept: 'corrected'});
    session.data.form.release = '1.0.0';
    session.data.printCorrection = {release: '1.0.1', manifest: 'ab'.repeat(32)};
    session.data.reports = {sheet: {title: 'FAKE', shows: 'current'}};
    session.data.urls.report = '/report';
    model.type(model.cell('note'), {state: 'VALUE', text: 'unsaved'});
    session.server.send = async (url, body) => {
        assert.equal(url, '/report');
        requests.push(body);
        return {state: 'refused'};
    };
    await session.printReport({report: 'sheet', selection: 'front', save: 'always'});
    assert.deepEqual(requests, [{record: '5', report: 'sheet', selection: 'front', printCorrection: 'ab'.repeat(32)}]);
    assert.deepEqual(model.patch().set, {note: 'unsaved'});
});

for (const accept of [false, true]) {
    it('confirms a draft that reverses a recorded choice before ' + (accept ? 'restoring' : 'cancelling'), async t => {
        const s = editor(t, {accept, values: {no: ['VALUE', 'true']}, draft: {isOlder: true, set: {yes: true}, rows: {}},
            behaviour: {choices: [{members: ['yes', 'no']}]}});
        assert.equal(await s.restore(), accept);
        assert.equal(s.dialogs.length, 1);
        assert.deepEqual(s.model.patch().set, accept ? {yes: true, no: false} : {});
    });
}

it('includes mirrored choices and deliberate clears in draft replacement review', t => {
    const s = editor(t, {values: {note: ['VALUE', 'first'], mirror: ['VALUE', 'false']},
        behaviour: {choices: [{members: ['yes', 'mirror'], relation: 'mirror'}]}});
    s.model.type(s.model.cell('note'), {state: 'NULL', text: null});
    const draft = {set: {yes: true, note: 'old'}, rows: {}};
    const changes = s.model.replacedBy(draft, (cell, text) => ({state: 'VALUE', text}));
    assert.deepEqual(changes.map(({cell, next}) => [cell.id, next.text]), [['mirror', 'true'], ['note', 'old']]);
    assert.deepEqual(s.model.patch().set, {note: null});
});

it('retries only the approved snapshot and leaves a newer dose unsaved', async t => {
    const s = editor(t, {behaviour: {checks: [{id: 'high', items: ['dose'], scope: 'always',
        valid: {lt: [{item: 'dose'}, 10]}, severity: 'confirm', message: 'Check dose', on: ['save']}]}});
    const type = text => s.model.type(s.model.cell('dose'), {state: 'VALUE', text});
    type('11');
    s.session.server.sendSafely = async (url, body) => {
        s.requests.push(body);
        if (s.requests.length === 1) {
            type('110');
            return {state: 'refused', error: {code: 'check', confirm: [{id: 'newer:15', message: 'Newer record'}]}};
        }
        return {state: 'ok', data: {record: {id: '16', isNew: false}, token: 'next', rowKeys: {}, waiting: {}, links: {},
            urls: {form: '/form/native?form=f&source=earlier&formId=16', report: '/report?form=f&source=earlier'}}};
    };
    await s.session.save('save');
    assert.deepEqual(s.requests.map(({set, accepted}) => [set.dose, accepted]), [['11', ['high']], ['11', ['high', 'newer:15']]]);
    assert.notEqual(s.requests[0].receipt, s.requests[1].receipt);
    assert.deepEqual(s.model.patch().set, {dose: '110'});
    assert.equal(s.addresses[0].searchParams.get('source'), 'earlier');
    assert.equal(s.session.data.urls.report, '/report?form=f&source=earlier');
});

it('keeps an unavailable draft pending when the editor is hidden', async t => {
    const s = editor(t, {unavailable: ['note'], mode: 'draft', draft: {set: {note: 'keep', yes: true}, rows: {}}});
    assert.equal(await s.restore(), false);
    assert.deepEqual(s.model.patch().set, {});
    s.events.visibilitychange();
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(s.notices['draft-restored'].severity, 'warning');
    assert.deepEqual(s.requests, []);
});

for (const pages of [undefined, 'choose']) {
    it('offers only recorded pages for a corrected copy with ' + (pages ? 'checkboxes' : 'selection buttons'), async t => {
        const {session, model, requests} = editor(t, {
            values: {yes: ['VALUE', 'true'], no: ['VALUE', 'false']},
            initial: {no: ['VALUE', 'true']},
            behaviour: {derived: {showFront: {value: {and: [{item: 'yes'}, {not: {item: 'no'}}]}}}},
            accept({buttons}) {
                if (buttons.some(b => b.value === 'corrected')) return 'corrected';
                // A response to a pending save can arrive with the page picker still open.
                session.data.record.id = '6';
                session.data.urls.report = '/report?source=next';
                if (pages) return buttons.at(-1).accept();
                assert.deepEqual(buttons.map(b => b.value?.id).filter(Boolean), ['front']);
                return buttons[1].value;
            }
        });
        session.view.pages = {isOnePage: false};
        session.data.urls.report = '/report?source=original';
        session.server.send = async (url, body) => {
            assert.equal(url, '/report?source=original');
            requests.push(body);
            return {state: 'refused'};
        };
        session.data.printCorrection = {release: '1.0.1', manifest: 'ab'.repeat(32)};
        session.data.reports = {sheet: {title: 'FAKE', selections: [
            {id: 'front', label: 'Front', when: {derived: 'showFront'}},
            {id: 'back', label: 'Back', when: {not: {item: 'yes'}}}
        ]}};
        model.type(model.cell('yes'), {state: 'VALUE', text: 'false'});
        await session.printReport({report: 'sheet', pages});
        assert.deepEqual(requests, [{record: '5', report: 'sheet', selection: 'front', printCorrection: 'ab'.repeat(32)}]);
        assert.deepEqual(model.patch().set, {yes: false});
    });
}
