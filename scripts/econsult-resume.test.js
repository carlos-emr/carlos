/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// eConsult opened for several patients before ONE ID is connected: each window must come back to its
// own patient. A window is its sessionStorage plus the page it shows. Every patient is synthetic.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SCRIPT = fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/share/javascript/econsult-resume.js'), 'utf8');
const MINUTE = 60 * 1000;
const NOTE_KEY = 'carlos.econsult.waitingLaunch';

/** One browser window: what it keeps, and the address it was last sent to. */
function browserWindow(options = {}) {
    const kept = new Map();
    const storage = {
        getItem: key => (kept.has(key) ? kept.get(key) : null),
        setItem: (key, value) => kept.set(key, String(value)),
        removeItem: key => kept.delete(key)
    };
    let now = 1000 * MINUTE;
    let sentTo = null;

    /** Loads a page with these elements by id and runs the script in it. */
    function load(elements) {
        const win = {
            document: {readyState: 'complete', getElementById: id => elements[id] || null},
            location: {origin: 'https://emr.fake.example', replace: url => { sentTo = url; }}
        };
        Object.defineProperty(win, 'sessionStorage', {
            get: () => {
                if (options.storageBlocked) {
                    throw new Error('blocked');
                }
                return storage;
            }
        });
        vm.runInNewContext(SCRIPT, {window: win, Date: {now: () => now}});
    }

    function element(attributes) {
        return {getAttribute: name => (name in attributes ? attributes[name] : null)};
    }

    return {
        kept,
        wait: minutes => { now += minutes * MINUTE; },
        /** /econsult answers that ONE ID is needed; returns what pressing its button does. */
        openEconsult(demographicNo, tagName = 'FORM', encounterId = '', serviceRequestId = '') {
            const listeners = {};
            const way = {tagName, addEventListener: (type, listener) => { listeners[type] = listener; }};
            const page = element({
                'data-demographic-no': demographicNo, 'data-encounter-id': encounterId,
                'data-service-request-id': serviceRequestId
            });
            page.querySelectorAll = selector => (selector === '[data-econsult-leave]' ? [way] : []);
            load({econsultLaunch: page});
            return () => listeners[tagName === 'FORM' ? 'submit' : 'click']();
        },
        /** ONE ID sends the window to /econsult/resume. */
        returnFromOneId(launchPath = '/carlos/econsultContinue') {
            const waiting = {hidden: false};
            const nothing = {hidden: true};
            sentTo = null;
            load({
                econsultResume: element({'data-econsult-path': launchPath, 'data-max-age-minutes': '15'}),
                econsultResumeWaiting: waiting, econsultResumeNothing: nothing
            });
            return {sentTo, asksToReopen: waiting.hidden && !nothing.hidden};
        }
    };
}

test('each window comes back to its own patient, whichever connects first', () => {
    const first = browserWindow();
    const second = browserWindow();
    const connectFirst = first.openEconsult('1003');
    const connectSecond = second.openEconsult('1001');

    connectFirst();
    assert.equal(first.returnFromOneId().sentTo,
        'https://emr.fake.example/carlos/econsultContinue?demographicNo=1003');
    connectSecond();
    assert.equal(second.returnFromOneId().sentTo,
        'https://emr.fake.example/carlos/econsultContinue?demographicNo=1001');
});

test('the encounter and the service request come back with the patient', () => {
    const window = browserWindow();
    window.openEconsult('1003', 'FORM', 'FAKE e&1', 'FAKE-s1')();

    assert.equal(window.returnFromOneId().sentTo, 'https://emr.fake.example/carlos/econsultContinue'
        + '?demographicNo=1003&encounterId=FAKE%20e%261&serviceRequestId=FAKE-s1');
});

test('the link to the organization choice is remembered as well', () => {
    const window = browserWindow();
    window.openEconsult('1003', 'A')();

    assert.match(window.returnFromOneId().sentTo, /demographicNo=1003/);
});

test('a window uses its note once and never for a later patient', () => {
    const window = browserWindow();
    window.openEconsult('1003')();
    window.openEconsult('1001')();
    assert.match(window.returnFromOneId().sentTo, /demographicNo=1001/);

    assert.deepEqual(window.returnFromOneId(), {sentTo: null, asksToReopen: true});
});

test('a window without a fresh note asks the user to open eConsult again', () => {
    const never = browserWindow();
    assert.deepEqual(never.returnFromOneId(), {sentTo: null, asksToReopen: true});

    const late = browserWindow();
    late.openEconsult('1003')();
    late.wait(16);
    assert.deepEqual(late.returnFromOneId(), {sentTo: null, asksToReopen: true});

    const damaged = browserWindow();
    for (const note of ['{', 'null', '{"demographicNo":"1 or 2","savedAt":60000000}', '{"demographicNo":"1003"}']) {
        damaged.kept.set(NOTE_KEY, note);
        assert.deepEqual(damaged.returnFromOneId(), {sentTo: null, asksToReopen: true}, note);
        assert.equal(damaged.kept.size, 0);
    }

    const blocked = browserWindow({storageBlocked: true});
    blocked.openEconsult('1003')();
    assert.deepEqual(blocked.returnFromOneId(), {sentTo: null, asksToReopen: true});
});

test('the note names nobody, and the way back stays on this CARLOS', () => {
    const window = browserWindow();
    window.openEconsult('1003')();
    assert.deepEqual(Object.keys(JSON.parse(window.kept.get(NOTE_KEY))).sort(),
        ['demographicNo', 'encounterId', 'savedAt', 'serviceRequestId']);

    for (const elsewhere of ['//other.fake.example/econsult', 'https://other.fake.example', 'javascript:alert(1)', '']) {
        window.openEconsult('1003')();
        assert.equal(window.returnFromOneId(elsewhere).sentTo, null, elsewhere);
    }
});
