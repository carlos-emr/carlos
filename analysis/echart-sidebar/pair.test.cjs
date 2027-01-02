// SPDX-License-Identifier: AGPL-3.0-or-later
const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const vm = require('node:vm');

function setup(failing) {
    const calls = [];
    const scope = {window: {labMode:'group'}, EventTarget, Event, queueMicrotask, URL, URLSearchParams,
        location: {href:'http://localhost/'}, CarlosAjax: {request(url, options) { calls.push({url, ...options}); }}};
    vm.runInNewContext(fs.readFileSync(__dirname + '/pair.js', 'utf8'), scope);
    const state = {};
    const seen = [];
    function send(div, patient = 1, retry = false) {
        return scope.labRequest(state, div, retry, div === a ? '/displayIssues?hC=123456' : '/displayResolvedIssues?hC=abcdef', {
            postBody:'demographicNo=' + patient,
            onSuccess(r) {
                if (div === failing) throw new Error('render error');
                seen.push(div + '/' + r.responseText);
            },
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
    assert.equal(calls[0].url, '/displayIssues?hC=123456');
    assert.equal(calls[0].postBody, 'demographicNo=1');
    assert.equal(calls[0].method, 'post');
    assert.equal(calls[0].requestHeaders['X-Pair'], 'abcdef');
    calls[0].onComplete({status:200, responseJSON:[{status:403, responseText:''}, ok]});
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
    calls[0].onComplete({status:200, responseJSON:[ok, ok]});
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
    assert.deepEqual(calls.map(c => c.postBody), ['demographicNo=1', 'demographicNo=12']);
    assert(calls.every(c => !c.requestHeaders));
    assert.deepEqual(seen, []);
    calls[1].onComplete({status:200, responseText:'second'});
    calls[0].onComplete({status:200, responseText:'first'});
    assert.deepEqual(seen, [b + '/second', b + '/200', a + '/first', a + '/200']);
});

test('a single visible panel uses its own route without a retry', async () => {
    const {send, calls, seen} = setup();
    send(b);
    await Promise.resolve();
    assert.equal(calls.length, 1);
    assert.equal(calls[0].url, '/displayResolvedIssues?hC=abcdef');
    assert.equal(calls[0].requestHeaders, undefined);
    calls[0].onComplete(ok);
    assert.deepEqual(seen, [b + '/ok', b + '/200']);
});

test('a render exception still completes that consumer and delivers its sibling', async () => {
    const {send, calls, seen} = setup(a);
    send(a);
    send(b);
    await Promise.resolve();
    calls[0].onComplete({status:200, responseJSON:[ok, ok]});
    assert.deepEqual(seen, [a + '/200', b + '/ok', b + '/200']);
});
