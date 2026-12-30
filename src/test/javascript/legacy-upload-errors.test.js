/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/webapp/share/javascript/noswfupload.js'), 'utf8');

function refusedUpload(headers) {
    class RefusedRequest extends EventTarget {
        upload = new EventTarget();
        status = 403;
        readyState = 4;
        open() {}
        getResponseHeader(name) { return headers[name] || null; }
        send() { this.upload.dispatchEvent(new Event('load')); }
    }
    const browser = {document: {}, XMLHttpRequest: RefusedRequest, FormData, setTimeout: callback => callback()};
    vm.runInNewContext(script, browser);
    const errors = [];
    browser.noswfupload.sendFile({
        url: '/upload', name: 'filedata', file: 'FAKE',
        onerror: reason => errors.push(reason),
    }, -1);
    return errors;
}

test('legacy upload displays the full queue refusal and falls back if the encoded header is unavailable', () => {
    const message = 'Vous n’avez pas accès à cette file de documents.';
    const headers = {oscar_error: 'Queue access denied'};
    assert.deepEqual(refusedUpload({...headers, oscar_error_utf8: encodeURIComponent(message)}), [message]);
    assert.deepEqual(refusedUpload({...headers, oscar_error_utf8: '%FF'}), [headers.oscar_error]);
    assert.deepEqual(refusedUpload(headers), [headers.oscar_error]);
    assert.deepEqual(refusedUpload({}), ['Upload failed (403)']);
});
