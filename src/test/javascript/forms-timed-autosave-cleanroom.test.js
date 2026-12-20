/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SCRIPT_PATH = path.resolve(
    __dirname,
    '../../main/webapp/share/javascript/forms/forms-timed-autosave.js'
);
const SCRIPT_SOURCE = fs.readFileSync(SCRIPT_PATH, 'utf8');

function createHarness(options = {}) {
    const includeWindow = options.includeWindow === true;
    const formEntries = options.formEntries || [['c_pName', 'FAKE Patient'], ['demographic_no', '1001']];

    const formListeners = new Map();
    const formElement = {
        addEventListener(type, fn) {
            if (!formListeners.has(type)) {
                formListeners.set(type, []);
            }
            formListeners.get(type).push(fn);
        },
        dispatch(type, event = {}) {
            const handlers = formListeners.get(type) || [];
            handlers.forEach((fn) => fn(event));
        }
    };

    const messageDivs = [
        { innerText: '', innerHTML: '' },
        { innerText: '', innerHTML: '' }
    ];

    const intervals = [];
    const xhrInstances = [];

    class FakeFormData {
        constructor(_form) {
            this._entries = formEntries.map(([k, v]) => [k, v]);
        }
        append(key, value) {
            this._entries.push([key, value]);
        }
        entries() {
            return this._entries[Symbol.iterator]();
        }
        [Symbol.iterator]() {
            return this._entries[Symbol.iterator]();
        }
    }

    class FakeXMLHttpRequest {
        constructor() {
            this.timeout = 0;
            this.status = 0;
            this.responseText = '';
            this.headers = new Map();
            this.listeners = new Map();
            this.sentBody = undefined;
            this.method = null;
            this.url = null;
            this.async = null;
            xhrInstances.push(this);
        }
        open(method, url, async = true) {
            this.method = method;
            this.url = url;
            this.async = async;
        }
        setRequestHeader(name, value) {
            this.headers.set(name, value);
        }
        addEventListener(type, fn) {
            if (!this.listeners.has(type)) {
                this.listeners.set(type, []);
            }
            this.listeners.get(type).push(fn);
        }
        send(body) {
            this.sentBody = body;
        }
        emit(type) {
            const handlers = this.listeners.get(type) || [];
            handlers.forEach((fn) => fn());
        }
    }

    const windowListeners = new Map();
    const replaceStateCalls = [];

    const sandbox = {
        document: {
            getElementById(id) {
                return id === 'frmP1' ? formElement : null;
            },
            getElementsByName(name) {
                return name === 'saveMessageDiv' ? messageDivs : [];
            }
        },
        setInterval(fn, ms) {
            intervals.push({ fn, ms });
            return intervals.length;
        },
        FormData: FakeFormData,
        XMLHttpRequest: FakeXMLHttpRequest,
        URLSearchParams
    };

    if (includeWindow) {
        sandbox.window = {
            addEventListener(type, fn) {
                if (!windowListeners.has(type)) {
                    windowListeners.set(type, []);
                }
                windowListeners.get(type).push(fn);
            },
            dispatch(type, event = {}) {
                const handlers = windowListeners.get(type) || [];
                handlers.forEach((fn) => fn(event));
            },
            history: {
                replaceState(state, title, url) {
                    replaceStateCalls.push({ state: { ...state }, title, url });
                }
            }
        };
    }

    const context = vm.createContext(sandbox);
    vm.runInContext(SCRIPT_SOURCE + '\nthis.FormsTimedAutosave = FormsTimedAutosave;', context);

    return {
        FormsTimedAutosave: context.FormsTimedAutosave,
        formElement,
        messageDivs,
        intervals,
        xhrInstances,
        window: sandbox.window,
        replaceStateCalls,
        FakeFormData
    };
}

test('works cleanly in a minimal VM context without window using bare setInterval and xhr.addEventListener', () => {
    const h = createHarness({ includeWindow: false });
    const saver = new h.FormsTimedAutosave(
        'frmP1',
        10000,
        '/carlos/form/formname',
        () => true,
        'Validation failed',
        'saveMessageDiv',
        true
    );

    assert.equal(h.intervals.length, 1);
    assert.equal(h.intervals[0].ms, 10000);
    assert.equal(saver.lastsavedDateString, '');

    h.formElement.dispatch('input');
    h.intervals[0].fn(); // idleTime -> 1
    assert.equal(h.xhrInstances.length, 0);

    h.intervals[0].fn(); // idleTime -> 2 -> triggers saveForm
    assert.equal(h.xhrInstances.length, 1);

    const xhr = h.xhrInstances[0];
    assert.equal(xhr.method, 'POST');
    assert.equal(xhr.url, '/carlos/form/formname');
    assert.equal(xhr.timeout, 60000);
    assert.equal(xhr.onload, undefined);
    assert.equal(xhr.onerror, undefined);
    assert.equal(xhr.onabort, undefined);
    assert.equal(xhr.ontimeout, undefined);
    assert.deepEqual([...xhr.listeners.keys()].sort(), ['abort', 'error', 'load', 'timeout']);

    assert.equal(xhr.headers.get('Content-Type'), 'application/x-www-form-urlencoded;charset=UTF-8');
    const decoded = new URLSearchParams(xhr.sentBody);
    assert.equal(decoded.get('c_pName'), 'FAKE Patient');
    assert.equal(decoded.get('submit'), 'autosaveAjax');

    xhr.status = 200;
    xhr.responseText = JSON.stringify({
        success: true,
        newFormId: 77,
        newNewUrl: '/carlos/form/formrourke2020complete?formId=77',
        formAutosaveDate: '2026-12-19 14:00:00'
    });
    xhr.emit('load');

    assert.equal(saver.saving, false);
    assert.equal(saver.changed, false);
    assert.equal(saver.lastsavedDateString, '2026-12-19 14:00:00');
    assert.equal(h.messageDivs[0].innerText, 'Autosaved at 2026-12-19 14:00:00');
    assert.equal(h.messageDivs[0].innerHTML, '');
});

test('updates window.history.replaceState with formId state key and handles beforeunload when window exists', () => {
    const h = createHarness({ includeWindow: true });
    const saver = new h.FormsTimedAutosave(
        'frmP1',
        5000,
        '/carlos/form/formname',
        () => true,
        'Validation failed',
        'saveMessageDiv',
        true
    );

    h.formElement.dispatch('change');
    const closeEvent = {
        prevented: false,
        returnValue: false,
        preventDefault() {
            this.prevented = true;
        }
    };
    h.window.dispatch('beforeunload', closeEvent);
    assert.equal(closeEvent.prevented, true);
    assert.equal(closeEvent.returnValue, true);

    saver.saveForm();
    const xhr = h.xhrInstances[0];
    xhr.status = 200;
    xhr.responseText = JSON.stringify({
        success: true,
        newFormId: 405,
        newNewUrl: '/carlos/form/formrourke2020complete?formId=405',
        formAutosaveDate: '2026-12-19 15:10:00'
    });
    xhr.emit('load');

    assert.deepEqual(h.replaceStateCalls, [
        {
            state: { formId: 405 },
            title: '',
            url: '/carlos/form/formrourke2020complete?formId=405'
        }
    ]);
    assert.equal(saver.changed, false);

    // Explicit setChangedFalse clears dirty flag
    h.formElement.dispatch('keydown');
    assert.equal(saver.changed, true);
    saver.setChangedFalse();
    assert.equal(saver.changed, false);
});

test('sends raw FormData without Content-Type header when a binary/non-string value is present', () => {
    const fakeBlob = { size: 12, type: 'application/pdf' };
    const h = createHarness({
        includeWindow: false,
        formEntries: [['demographic_no', '1001'], ['attachment', fakeBlob]]
    });
    const saver = new h.FormsTimedAutosave(
        'frmP1',
        5000,
        '/carlos/form/formname',
        () => true,
        'Validation failed',
        'saveMessageDiv',
        false
    );

    h.formElement.dispatch('input');
    saver.saveForm();

    assert.equal(h.xhrInstances.length, 1);
    const xhr = h.xhrInstances[0];
    assert.equal(xhr.headers.has('Content-Type'), false);
    assert.equal(xhr.sentBody instanceof h.FakeFormData, true);
});

test('enforces single-flight guard and preserves dirty state on concurrent edits while request is in flight', () => {
    const h = createHarness({ includeWindow: true });
    const saver = new h.FormsTimedAutosave(
        'frmP1',
        5000,
        '/carlos/form/formname',
        () => true,
        'Validation failed',
        'saveMessageDiv',
        false
    );

    h.formElement.dispatch('input');
    saver.saveForm();
    // Second overlapping call must be suppressed
    saver.saveForm();
    assert.equal(h.xhrInstances.length, 1);
    assert.equal(saver.saving, true);

    // User edits again while request is in flight
    h.formElement.dispatch('input');

    const xhr = h.xhrInstances[0];
    xhr.status = 200;
    xhr.responseText = JSON.stringify({
        success: true,
        newFormId: 88,
        newNewUrl: '/carlos/form/formrourke2020complete?formId=88',
        formAutosaveDate: '2026-12-19 16:00:00'
    });
    xhr.emit('load');

    assert.equal(saver.saving, false);
    assert.equal(saver.changed, true);
    assert.match(h.messageDivs[0].innerText, /Autosaved at 2026-12-19 16:00:00/);
    assert.match(h.messageDivs[0].innerText, /still unsaved/i);
});

test('rejects invalid responses, non-2xx status, error, abort, and timeout without calling replaceState', () => {
    const invalidCases = [
        { name: 'HTTP 500', event: 'load', status: 500, body: '{"success":true,"newFormId":1,"newNewUrl":"/a","formAutosaveDate":"now"}' },
        { name: 'malformed JSON', event: 'load', status: 200, body: 'not-json' },
        { name: 'success=false', event: 'load', status: 200, body: '{"success":false,"newFormId":1,"newNewUrl":"/a","formAutosaveDate":"now"}' },
        { name: 'non-positive newFormId', event: 'load', status: 200, body: '{"success":true,"newFormId":0,"newNewUrl":"/a","formAutosaveDate":"now"}' },
        { name: 'blank newNewUrl', event: 'load', status: 200, body: '{"success":true,"newFormId":5,"newNewUrl":"   ","formAutosaveDate":"now"}' },
        { name: 'blank formAutosaveDate', event: 'load', status: 200, body: '{"success":true,"newFormId":5,"newNewUrl":"/a","formAutosaveDate":""}' },
        { name: 'network error', event: 'error', status: 0, body: '' },
        { name: 'abort', event: 'abort', status: 0, body: '' },
        { name: 'timeout', event: 'timeout', status: 0, body: '' }
    ];

    for (const tc of invalidCases) {
        const h = createHarness({ includeWindow: true });
        const saver = new h.FormsTimedAutosave(
            'frmP1',
            5000,
            '/carlos/form/formname',
            () => true,
            'Validation failed',
            'saveMessageDiv',
            false
        );

        h.formElement.dispatch('input');
        saver.saveForm();
        const xhr = h.xhrInstances[0];
        xhr.status = tc.status;
        xhr.responseText = tc.body;
        xhr.emit(tc.event);

        assert.equal(saver.saving, false, tc.name);
        assert.equal(saver.changed, true, tc.name);
        assert.equal(h.replaceStateCalls.length, 0, tc.name);
        assert.match(h.messageDivs[0].innerText, /still unsaved/i, tc.name);
        assert.equal(h.messageDivs[0].innerHTML, '', tc.name);
    }
});

test('dataChanged resets idleTime and validation failure updates status text without sending XHR', () => {
    let allowSave = false;
    const h = createHarness({ includeWindow: false });
    const saver = new h.FormsTimedAutosave(
        'frmP1',
        5000,
        '/carlos/form/formname',
        () => allowSave,
        'FAKE validation failed',
        'saveMessageDiv',
        false
    );

    h.formElement.dispatch('input');
    saver.timerIncrement(); // idleTime = 1
    h.formElement.dispatch('dataChanged'); // resets idleTime = 0
    saver.timerIncrement(); // idleTime = 1
    assert.equal(h.xhrInstances.length, 0);

    saver.timerIncrement(); // idleTime = 2 -> triggers validation failure
    assert.equal(h.xhrInstances.length, 0);
    assert.equal(h.messageDivs[0].innerText, 'FAKE validation failed');

    allowSave = true;
    saver.saveForm();
    assert.equal(h.xhrInstances.length, 1);
});
