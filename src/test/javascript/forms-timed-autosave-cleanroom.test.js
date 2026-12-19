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
const FormsTimedAutosave = require('../../main/webapp/share/javascript/forms/forms-timed-autosave.js');

function createHarness(initialEntries = [['p1_note', 'FAKE text'], ['dup', 'a'], ['dup', 'b']]) {
    const formListeners = {};
    const windowListeners = {};
    const messageDivs = [{ innerText: '', innerHTML: '' }, { innerText: '', innerHTML: '' }];
    const historyCalls = [];
    const xhrs = [];
    let intervalCallback = null;
    let formEntries = initialEntries.slice();

    const fakeForm = {
        addEventListener(type, fn) {
            (formListeners[type] ||= []).push(fn);
        },
        dispatch(type) {
            for (const fn of formListeners[type] || []) {
                fn({});
            }
        }
    };

    class FakeFormData {
        constructor(_form) {
            this._entries = formEntries.slice();
        }
        append(k, v) {
            this._entries.push([k, v]);
        }
        entries() {
            return this._entries[Symbol.iterator]();
        }
    }

    class FakeXMLHttpRequest {
        constructor() {
            this.headers = {};
            this.status = 0;
            this.responseText = '';
            this.timeout = 0;
            xhrs.push(this);
        }
        open(method, url, asyncFlag) {
            this.method = method;
            this.url = url;
            this.asyncFlag = asyncFlag;
        }
        setRequestHeader(name, value) {
            this.headers[name] = value;
        }
        send(body) {
            this.sentBody = body;
        }
    }

    global.document = {
        getElementById(id) {
            return id === 'frmP1' ? fakeForm : null;
        },
        getElementsByName(name) {
            return name === 'saveMessageDiv' ? messageDivs : [];
        }
    };
    global.window = {
        setInterval(fn, _ms) {
            intervalCallback = fn;
            return 1;
        },
        addEventListener(type, fn) {
            (windowListeners[type] ||= []).push(fn);
        },
        history: {
            replaceState(state, title, url) {
                historyCalls.push({ state, title, url });
            }
        }
    };
    global.FormData = FakeFormData;
    global.XMLHttpRequest = FakeXMLHttpRequest;

    return {
        fakeForm,
        windowListeners,
        messageDivs,
        historyCalls,
        xhrs,
        setEntries(next) {
            formEntries = next.slice();
        },
        tick() {
            intervalCallback();
        }
    };
}

test('tracks input/change/keydown, encodes string-only forms as URLSearchParams, preserves duplicates and unicode', () => {
    const h = createHarness([['field1', 'caf\u00e9'], ['multi', '1'], ['multi', '2']]);
    const autosave = new FormsTimedAutosave('frmP1', 10000, '/form/formname', () => true, 'Invalid', 'saveMessageDiv', true);

    h.fakeForm.dispatch('input');
    assert.equal(autosave.changed, true);

    // dataChanged resets idleTime so first tick does not save
    h.tick();
    assert.equal(h.xhrs.length, 0);
    h.fakeForm.dispatch('dataChanged');
    h.tick();
    assert.equal(h.xhrs.length, 0);
    h.tick();
    assert.equal(h.xhrs.length, 1);

    const xhr = h.xhrs[0];
    assert.equal(xhr.method, 'POST');
    assert.equal(xhr.timeout, 60000);
    assert.equal(xhr.headers['Content-Type'], 'application/x-www-form-urlencoded;charset=UTF-8');
    assert.equal(typeof xhr.sentBody, 'string');
    const parsed = new URLSearchParams(xhr.sentBody);
    assert.equal(parsed.get('field1'), 'caf\u00e9');
    assert.deepEqual(parsed.getAll('multi'), ['1', '2']);
    assert.equal(parsed.get('submit'), 'autosaveAjax');

    // Single-flight guard blocks second concurrent request
    autosave.sendRequest();
    assert.equal(h.xhrs.length, 1);

    xhr.status = 200;
    xhr.responseText = JSON.stringify({
        success: true,
        newFormId: 42,
        newNewUrl: '/form/formname?formId=42',
        formAutosaveDate: '2026-12-19 10:00:00'
    });
    xhr.onload();

    assert.equal(autosave.changed, false);
    assert.equal(autosave.saving, false);
    assert.deepEqual(h.historyCalls, [{ state: { fromId: 42 }, title: '', url: '/form/formname?formId=42' }]);
    assert.equal(h.messageDivs[0].innerText, 'Autosaved at 2026-12-19 10:00:00');
    assert.equal(h.messageDivs[0].innerHTML, '');
});

test('sends raw FormData without Content-Type header when a binary/non-string part is present', () => {
    const binaryBlob = { size: 4, type: 'application/octet-stream' };
    const h = createHarness([['upload', binaryBlob], ['note', 'FAKE']]);
    const autosave = new FormsTimedAutosave('frmP1', 10000, '/form/formname', () => true, 'Invalid', 'saveMessageDiv', false);

    autosave.sendRequest();
    assert.equal(h.xhrs.length, 1);
    assert.equal(h.xhrs[0].headers['Content-Type'], undefined);
    assert.equal(h.xhrs[0].sentBody instanceof global.FormData, true);
});

test('preserves dirty state when user edits form while autosave request is in flight', () => {
    const h = createHarness();
    const autosave = new FormsTimedAutosave('frmP1', 10000, '/form/formname', () => true, 'Invalid', 'saveMessageDiv', true);

    h.fakeForm.dispatch('change');
    autosave.sendRequest();
    h.fakeForm.dispatch('keydown');

    const xhr = h.xhrs[0];
    xhr.status = 200;
    xhr.responseText = JSON.stringify({
        success: true,
        newFormId: 55,
        newNewUrl: '/form/formname?formId=55',
        formAutosaveDate: '2026-12-19 10:05:00'
    });
    xhr.onload();

    assert.equal(autosave.changed, true);
    assert.match(h.messageDivs[0].innerText, /New changes are still unsaved/);

    let prevented = false;
    const unloadEvent = { preventDefault() { prevented = true; }, returnValue: false };
    h.windowListeners.beforeunload[0](unloadEvent);
    assert.equal(prevented, true);
    assert.equal(unloadEvent.returnValue, true);

    autosave.setChangedFalse();
    assert.equal(autosave.changed, false);
});

test('rejects invalid JSON, bad schema, non-2xx, error, abort, and timeout while keeping dirty state', () => {
    const badResponses = [
        { status: 500, body: '{}' },
        { status: 200, body: '<html>Login</html>' },
        { status: 200, body: JSON.stringify({ success: false, newFormId: 1, newNewUrl: '/u', formAutosaveDate: 'now' }) },
        { status: 200, body: JSON.stringify({ success: true, newFormId: 0, newNewUrl: '/u', formAutosaveDate: 'now' }) },
        { status: 200, body: JSON.stringify({ success: true, newFormId: 1.5, newNewUrl: '/u', formAutosaveDate: 'now' }) },
        { status: 200, body: JSON.stringify({ success: true, newFormId: 1, newNewUrl: '   ', formAutosaveDate: 'now' }) },
        { status: 200, body: JSON.stringify({ success: true, newFormId: 1, newNewUrl: '/u', formAutosaveDate: '' }) }
    ];

    for (const c of badResponses) {
        const h = createHarness();
        const autosave = new FormsTimedAutosave('frmP1', 10000, '/form/formname', () => true, 'Invalid', 'saveMessageDiv', false);
        autosave.sendRequest();
        const xhr = h.xhrs[0];
        xhr.status = c.status;
        xhr.responseText = c.body;
        xhr.onload();
        assert.equal(autosave.saving, false);
        assert.equal(autosave.changed, true);
        assert.equal(h.historyCalls.length, 0);
        assert.match(h.messageDivs[0].innerText, /still unsaved/);
    }

    for (const handler of ['onerror', 'onabort', 'ontimeout']) {
        const h = createHarness();
        const autosave = new FormsTimedAutosave('frmP1', 10000, '/form/formname', () => true, 'Invalid', 'saveMessageDiv', false);
        autosave.sendRequest();
        h.xhrs[0][handler]();
        assert.equal(autosave.saving, false);
        assert.equal(autosave.changed, true);
        assert.match(h.messageDivs[0].innerText, /still unsaved/);
    }
});

test('shows validationFailedMessage via innerText when validation fails', () => {
    const h = createHarness();
    const autosave = new FormsTimedAutosave('frmP1', 10000, '/form/formname', () => false, '<b>Bad</b> input', 'saveMessageDiv', false);
    autosave.saveForm();
    assert.equal(h.xhrs.length, 0);
    assert.equal(h.messageDivs[0].innerText, '<b>Bad</b> input');
    assert.equal(h.messageDivs[0].innerHTML, '');
});
