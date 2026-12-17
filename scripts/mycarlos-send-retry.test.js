/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {FakeDocument, sendRoot, load, tick, delivery, state} = require('./lib/mycarlos-send-fake-dom');

// Exercise the actual shipped script on the standalone page, with deterministic DOM and fetch boundaries.
function mount(rows, data = {}) {
    const document = new FakeDocument();
    const {root, parts} = sendRoot(document, {data: {delivery: delivery(999).deliveryId, next: '20', ...data}, rows,
        devices: ['FAKE-current-device']});
    document.ids['mycarlos-send'] = root;
    const {window, calls} = load(document);
    return {root, parts, calls, window};
}

test('the standalone page keeps its operation id in its URL', () => {
    const {window} = mount([]);
    assert.equal(new URL(window.history.replaced[0]).searchParams.get('deliveryId'), delivery(999).deliveryId);
});

test('21st pending copy reached through Older deliveries retries its exact UUID/device with CSRF', async () => {
    const recent = Array.from({length: 20}, (_, index) => delivery(index + 1));
    const {root, parts, calls} = mount(recent);
    assert.equal(parts.history.querySelectorAll('[data-retry]').length, 0, 'terminal copies have no retry');
    parts.more.click(); await tick();
    assert.equal(new URL(calls[0].url).searchParams.get('before'), '20');
    const older = delivery(21, 'staged'); calls[0].resolve(state([older])); await tick();
    assert.equal(parts.history.rows.length, 21);
    const retry = parts.history.rows[20].querySelector('[data-retry]');
    assert.ok(retry, 'older pending row has a reachable retry');
    retry.click(); retry.click(); await tick();
    assert.equal(calls.length, 2, 'busy protection prevents a duplicate click upload');
    const sent = new URLSearchParams(calls[1].options.body);
    assert.equal(calls[1].options.method, 'POST');
    assert.equal(sent.get('deliveryId'), older.deliveryId);
    assert.equal(sent.get('deviceKeyId'), older.deviceKeyId, 'use stored row device, not current chooser');
    assert.equal(sent.get('demographicNo'), '6001'); assert.equal(sent.get('documentId'), '44');
    assert.equal(sent.get('CSRF-TOKEN'), 'FAKE-CSRF');
    assert.equal(root.dataset.delivery, delivery(999).deliveryId, 'new-copy operation remains separate');
    calls[1].resolve(state(recent)); await tick();
    assert.equal(parts.message.textContent, 'retried');
});

test('lost reply leaves the pending row retryable with exactly the same identity and body', async () => {
    const pending = delivery(21, 'staged'); const {parts, calls} = mount([pending]);
    const retry = parts.history.rows[0].querySelector('[data-retry]');
    retry.click(); await tick(); calls[0].reject(new Error('FAKE lost reply')); await tick();
    assert.equal(retry.disabled, false); assert.equal(parts.message.textContent, 'error');
    retry.click(); await tick();
    assert.equal(calls[1].options.body, calls[0].options.body);
    calls[1].resolve(state([pending])); await tick();
});

test('waiting-for-pickup rows offer status checking rather than an upload retry', () => {
    const {parts} = mount([delivery(21, 'waiting')]);
    assert.equal(parts.history.querySelectorAll('[data-retry]').length, 0);
    assert.equal(parts.check.disabled, false);
});

test('service date display distinguishes explicit unknown from a known saved date', async () => {
    const {parts, calls} = mount([]);
    parts.check.click(); await tick(); calls[0].resolve(state([])); await tick();
    assert.equal(parts['service-date'].textContent, 'dateNotRecorded');
    parts.check.click(); await tick();
    calls[1].resolve(state([], {serviceDate: '2026-10-17'})); await tick();
    assert.equal(parts['service-date'].textContent, '2026-10-17');
});

test('a send says it is sending, then that it was sent', async () => {
    const {parts, calls} = mount([]);
    parts.form.dispatch('submit'); await tick();
    assert.equal(parts.message.textContent, 'sending');
    // The portal took the upload: the copy waits for pickup.
    calls[0].resolve(state([{...delivery(999, 'waiting'), deviceKeyId: 'FAKE-current-device'}])); await tick();
    assert.equal(parts.message.textContent, 'sent');
    assert.equal(parts.send.disabled, true, 'this operation id is queued: the same copy is not sent twice');
});

// Agent review S1: a device the user chose, then removed by the patient, is never replaced by another
// device on a later refresh; Send waits for a deliberate choice every time.
test('a removed device choice is never replaced by another device on later refreshes', async () => {
    const device = id => ({deviceKeyId: id, acceptedAt: '2026-10-26T00:00:00Z', fingerprint: '0'.repeat(64)});
    const document = new FakeDocument();
    const {root, parts} = sendRoot(document, {data: {delivery: '00000000-0000-4000-8000-000000000999'},
        devices: ['FAKE-device-a', 'FAKE-device-b']});
    document.ids['mycarlos-send'] = root;
    const {calls} = load(document);
    parts.device.value = 'FAKE-device-b';
    for (const round of [1, 2]) {
        parts.check.click(); await tick();
        calls[calls.length - 1].resolve(state([], {devices: [device('FAKE-device-a')]})); await tick();
        assert.equal(parts.device.value, '', `refresh ${round}: no device is chosen for the user`);
        assert.equal(parts.send.disabled, true, `refresh ${round}: Send waits for a deliberate choice`);
    }
});

test('a patient who stopped sending disables Send and every retry until resumed', async () => {
    const pending = delivery(21, 'staged');
    const control = mount([pending]);
    assert.equal(control.parts.send.disabled, false, 'control: Send is enabled without a stop');
    const {parts, calls} = mount([pending], {stopped: 'true'});
    assert.equal(parts.send.disabled, true);
    const retry = parts.history.rows[0].querySelector('[data-retry]');
    assert.equal(retry.disabled, true);
    retry.click(); await tick();
    assert.equal(calls.length, 0, 'a disabled retry sends nothing');
    parts.form.dispatch('submit'); await tick();
    assert.equal(calls.length, 0, 'a form submission cannot send while stopped');
});

test('the sending line names who stopped it and when, and a resume re-enables Send', async () => {
    const {parts, calls} = mount([]);
    const line = parts['sending-line'];
    parts.check.click(); await tick();
    calls[0].resolve(state([], {sending: {stopped: true, by: 'device', at: '2026-12-01'}})); await tick();
    assert.equal(line.hidden, false);
    assert.equal(line.textContent, 'stoppedApp 2026-12-01');
    assert.equal(line.className, 'delivery-warning');
    assert.equal(parts.send.disabled, true);
    parts.check.click(); await tick();
    calls[1].resolve(state([], {sending: {stopped: true, by: 'patient', at: '2026-12-02'}})); await tick();
    assert.equal(line.textContent, 'stoppedPortal 2026-12-02');
    parts.check.click(); await tick();
    calls[2].resolve(state([], {sending: {stopped: false, at: '2026-12-03'}})); await tick();
    assert.equal(line.textContent, 'resumed 2026-12-03');
    assert.equal(line.className, '');
    assert.equal(parts.send.disabled, false);
    parts.check.click(); await tick();
    calls[3].resolve(state([])); await tick();
    assert.equal(line.hidden, true);
    assert.equal(line.textContent, '');
});

test('a 409 sending_stopped refusal shows its message and disables Send; another 409 does not', async () => {
    const control = mount([]);
    control.parts.form.dispatch('submit'); await tick();
    control.calls[0].resolve({ok: false, reason: 'state_conflict', message: 'FAKE conflict'}, 409); await tick();
    assert.equal(control.parts.message.textContent, 'FAKE conflict');
    assert.equal(control.parts.send.disabled, false, 'control: another refusal leaves Send enabled');
    const {parts, calls} = mount([]);
    parts.form.dispatch('submit'); await tick();
    assert.equal(calls[0].options.method, 'POST');
    calls[0].resolve({ok: false, reason: 'sending_stopped', message: 'FAKE stopped'}, 409); await tick();
    assert.equal(parts.message.textContent, 'FAKE stopped');
    assert.equal(parts.send.disabled, true);
});
