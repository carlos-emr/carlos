/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Ontario DHDR (#3983): the DHDR, ODB Formulary and EAP links on the prescribing screen.
// The script copies only checked links out of the dhdr/rxLinks fragment. Every patient is synthetic.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const links = require(path.join(__dirname, '../src/main/webapp/share/javascript/dhdr/dhdr-rx-links.js'));

const PAGE = {origin: 'https://emr.fake.example', href: 'https://emr.fake.example/carlos/rx/choosePatient?demographicNo=123'};
const SCRIPT = 'https://emr.fake.example/carlos/share/javascript/dhdr/dhdr-rx-links.js';

function anchor(kind, href, label, title) {
    const attributes = {'data-dhdr-link': kind, href: href, title: title};
    return {getAttribute: name => (attributes[name] === undefined ? null : attributes[name]), textContent: label};
}

/** A page with the placeholder, the Rx patient context, fetch and a DOMParser over the given anchors. */
function page(options) {
    const calls = {fetch: [], popup: [], open: []};
    const appended = [];
    const holder = {
        hidden: true,
        appendChild: node => appended.push(node)
    };
    const listeners = [];
    const document = {
        getElementById: id => (id === 'dhdrRxLinks' && options.placeholder !== false ? holder : null),
        createElement: tag => {
            const attributes = {};
            return {
                tag: tag,
                attributes: attributes,
                textContent: '',
                setAttribute: (name, value) => { attributes[name] = value; },
                addEventListener: (type, listener) => listeners.push({type: type, listener: listener})
            };
        },
        createTextNode: value => ({text: value})
    };
    const win = {
        document: document,
        location: PAGE,
        RxPatientContext: {demographicNo: options.patient === undefined ? '123' : options.patient},
        DOMParser: function () {
            this.parseFromString = () => ({querySelectorAll: () => options.anchors || []});
        },
        fetch: (url, init) => {
            calls.fetch.push({url: url, init: init});
            if (options.fail) {
                return Promise.reject(new TypeError('redirected'));
            }
            return Promise.resolve({
                ok: options.status === undefined || options.status === 200,
                headers: {get: () => options.type || 'text/html;charset=UTF-8'},
                text: () => Promise.resolve('<span>fragment</span>')
            });
        },
        popupWindow: (height, width, url, name) => calls.popup.push({height, width, url, name}),
        open: (url, name) => calls.open.push({url, name})
    };
    if (options.noPopupWindow) {
        delete win.popupWindow;
    }
    return {win, holder, appended, listeners, calls};
}

const HISTORY = anchor('history', '/carlos/dhdr/history?demographicNo=123', ' FAKE  DHDR ', 'Open FAKE DHDR');
const FORMULARY = anchor('coverage', 'https://formulary.fake.example/check/', 'ODB Formulary', 'Coverage');
const EAP = anchor('coverage', 'https://eap.fake.example/SADIE?x=1', 'EAP (SADIE)', '');

test('contextPath reads the context path from the script address on the page origin', () => {
    assert.equal(links.contextPath(SCRIPT, PAGE), '/carlos');
    assert.equal(links.contextPath('/share/javascript/dhdr/dhdr-rx-links.js', PAGE), '');
    assert.equal(links.contextPath('https://other.fake.example/carlos/share/javascript/dhdr/dhdr-rx-links.js', PAGE), null);
    assert.equal(links.contextPath('https://emr.fake.example/carlos/js/other.js', PAGE), null);
    assert.equal(links.contextPath('', PAGE), null);
    assert.equal(links.contextPath(SCRIPT, null), null);
});

test('patientNo accepts only a positive whole number from the Rx patient context', () => {
    assert.equal(links.patientNo({RxPatientContext: {demographicNo: '123'}}), '123');
    assert.equal(links.patientNo({RxPatientContext: {demographicNo: 456}}), '456');
    for (const value of [null, undefined, '', '0', '-1', '12a', '1 2', '01']) {
        assert.equal(links.patientNo({RxPatientContext: {demographicNo: value}}), null, String(value));
    }
    assert.equal(links.patientNo({}), null);
});

test('readLinks keeps this patient\'s DHDR link and https coverage links, in order', () => {
    const read = links.readLinks([HISTORY, FORMULARY, EAP], '/carlos', '123');
    assert.deepEqual(read, [
        {kind: 'history', href: '/carlos/dhdr/history?demographicNo=123', label: 'FAKE DHDR', title: 'Open FAKE DHDR'},
        {kind: 'coverage', href: 'https://formulary.fake.example/check/', label: 'ODB Formulary', title: 'Coverage'},
        {kind: 'coverage', href: 'https://eap.fake.example/SADIE?x=1', label: 'EAP (SADIE)', title: ''}
    ]);
});

test('readLinks leaves out anything that is not exactly an expected link', () => {
    const refused = [
        anchor('history', '/carlos/dhdr/history?demographicNo=456', 'DHDR'),
        anchor('history', 'https://other.fake.example/carlos/dhdr/history?demographicNo=123', 'DHDR'),
        anchor('history', '/carlos/dhdr/history?demographicNo=123&x=1', 'DHDR'),
        anchor('history', 'javascript:alert(1)', 'DHDR'),
        anchor('coverage', 'http://formulary.fake.example/', 'ODB Formulary'),
        anchor('coverage', 'javascript:alert(1)', 'ODB Formulary'),
        anchor('coverage', 'https://user:pw@formulary.fake.example/', 'ODB Formulary'),
        anchor('coverage', 'https://formulary.fake.example/a b', 'ODB Formulary'),
        anchor('coverage', 'https://formulary.fake.example/"x', 'ODB Formulary'),
        anchor('coverage', 'https://formulary.fake.example/', '   '),
        anchor('other', 'https://formulary.fake.example/', 'Other'),
        anchor('coverage', null, 'ODB Formulary')
    ];
    assert.deepEqual(links.readLinks(refused, '/carlos', '123'), []);
});

test('readLinks keeps every coverage address the settings page saves', () => {
    // The same cases DhdrSettingsValidatorUnitTest checks the settings page against: a link the
    // page saves and this script then dropped would hide a mandated link without a word.
    const cases = JSON.parse(fs.readFileSync(path.join(__dirname, 'fixtures/dhdr/rx-link-addresses.json'), 'utf8'));
    assert.ok(cases.saved.length > 0);
    for (const address of cases.saved) {
        const read = links.readLinks([anchor('coverage', address, 'ODB Formulary', '')], '/carlos', '123');
        assert.equal(read.length, 1, address);
        assert.equal(read[0].href, address);
    }
});

test('readLinks shortens overlong text', () => {
    const read = links.readLinks([anchor('coverage', 'https://f.fake.example/', 'x'.repeat(500), 'y'.repeat(500))],
        '/carlos', '123');
    assert.equal(read[0].label.length, 200);
    assert.equal(read[0].title.length, 200);
});

test('start asks for this patient\'s fragment and builds the links into the placeholder', async () => {
    const p = page({anchors: [HISTORY, FORMULARY, EAP]});
    const shown = await links.start(p.win, SCRIPT);

    assert.equal(shown, 3);
    assert.equal(p.calls.fetch.length, 1);
    assert.equal(p.calls.fetch[0].url, '/carlos/dhdr/rxLinks?demographicNo=123');
    assert.equal(p.calls.fetch[0].init.method, 'GET');
    assert.equal(p.calls.fetch[0].init.credentials, 'same-origin');
    assert.equal(p.calls.fetch[0].init.redirect, 'error');
    assert.equal(p.holder.hidden, false);

    const built = p.appended.filter(node => node.tag === 'a');
    assert.deepEqual(built.map(a => a.attributes.href), [
        '/carlos/dhdr/history?demographicNo=123',
        'https://formulary.fake.example/check/',
        'https://eap.fake.example/SADIE?x=1']);
    assert.deepEqual(built.map(a => a.textContent), ['FAKE DHDR', 'ODB Formulary', 'EAP (SADIE)']);
    assert.equal(built[0].attributes.target, undefined);
    assert.equal(built[1].attributes.target, '_blank');
    assert.equal(built[1].attributes.rel, 'noopener noreferrer');
    assert.equal(built[2].attributes.rel, 'noopener noreferrer');
    assert.equal(built[2].attributes.title, undefined);
    assert.equal(p.appended.filter(node => node.text === '  ').length, 3);
});

test('the DHDR link opens the DHDR page in a window named for the patient', async () => {
    const p = page({anchors: [HISTORY]});
    await links.start(p.win, SCRIPT);
    assert.equal(p.listeners.length, 1);

    let prevented = false;
    p.listeners[0].listener({button: 0, preventDefault: () => { prevented = true; }});
    assert.equal(prevented, true);
    assert.deepEqual(p.calls.popup, [{height: 720, width: 920, url: '/carlos/dhdr/history?demographicNo=123',
        name: 'DhdrHistory123'}]);

    // A modified or middle click keeps the browser's own behaviour (a new tab).
    prevented = false;
    p.listeners[0].listener({button: 0, ctrlKey: true, preventDefault: () => { prevented = true; }});
    p.listeners[0].listener({button: 1, preventDefault: () => { prevented = true; }});
    assert.equal(prevented, false);
    assert.equal(p.calls.popup.length, 1);
});

test('the DHDR link falls back to window.open when the page has no popupWindow', async () => {
    const p = page({anchors: [HISTORY], noPopupWindow: true});
    await links.start(p.win, SCRIPT);
    p.listeners[0].listener({button: 0, preventDefault: () => {}});
    assert.deepEqual(p.calls.open, [{url: '/carlos/dhdr/history?demographicNo=123', name: 'DhdrHistory123'}]);
});

test('start leaves the placeholder hidden when the fragment cannot be had', async () => {
    for (const options of [{status: 404}, {status: 403}, {fail: true}, {type: 'application/json'}, {anchors: []}]) {
        const p = page(options);
        assert.equal(await links.start(p.win, SCRIPT), 0, JSON.stringify(options));
        assert.equal(p.holder.hidden, true, JSON.stringify(options));
        assert.equal(p.appended.length, 0, JSON.stringify(options));
    }
});

test('start asks for nothing without the placeholder, a patient or its own address', async () => {
    for (const [options, src] of [[{placeholder: false}, SCRIPT], [{patient: null}, SCRIPT], [{}, ''],
        [{}, 'https://other.fake.example/carlos/share/javascript/dhdr/dhdr-rx-links.js']]) {
        const p = page(options);
        assert.equal(await links.start(p.win, src), 0);
        assert.equal(p.calls.fetch.length, 0);
    }
});
