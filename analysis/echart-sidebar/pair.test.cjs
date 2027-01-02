// SPDX-License-Identifier: AGPL-3.0-or-later
const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const vm = require('node:vm');

function setup() {
    const calls = [];
    const scope = {window: {labMode:'group'}, EventTarget, Event, queueMicrotask, URL, URLSearchParams,
        location: {href:'http://localhost/'}, CarlosAjax: {request(url, options) { calls.push(options); }}};
    vm.runInNewContext(fs.readFileSync(__dirname + '/pair.js', 'utf8'), scope);
    const state = {};
    const seen = [];
    function send(div, patient = 1, retry = false) {
        return scope.labRequest(state, div, retry, '/chart?hC=123456', {
            postBody:'demographicNo=' + patient,
            onSuccess(r) {seen.push(div + '/' + r.responseText);},
            onComplete(r) {seen.push(div + '/' + (r.networkError ? 'retry' : r.status));}
        });
    }
    return {calls, send, state, seen};
}

const a = 'unresolvedIssues', b = 'resolvedIssues';
const ok = {status:200, responseText:'ok'};
test('one panel failure leaves the sibling usable, refresh and retry send directly', async () => {
    const {send, calls, seen, state} = setup();
    send(a);
    send(b);
    await Promise.resolve();
    assert.equal(calls.length, 1);
    calls[0].onComplete({responseJSON:[{status:403, responseText:''}, ok]});
    assert.deepEqual(seen, [a + '/403', b + '/ok', b + '/200']);
    send(a, 1, true);
    state.scheduled = true;
    send(b);
    assert.equal(calls.length, 3);
});

test('abort suppresses late delivery for just that consumer', async () => {
    const {send, calls, seen} = setup();
    const handle = send(a);
    send(b);
    await Promise.resolve();
    handle.abort();
    calls[0].onComplete({responseJSON:[ok, ok]});
    assert.deepEqual(seen, [b + '/ok', b + '/200']);
});

test('transport failure triggers existing independent recovery', async () => {
    const {send, calls, seen} = setup();
    send(a);
    send(b);
    await Promise.resolve();
    calls[0].onComplete({networkError:true});
    assert.deepEqual(seen, [a + '/retry', b + '/retry']);
});

test('different charts are never grouped', async () => {
    const {send, calls, seen} = setup();
    send(a);
    send(b, 12);
    await Promise.resolve();
    assert.equal(calls.length, 0);
    assert.deepEqual(seen, [a + '/retry', b + '/retry']);
});
