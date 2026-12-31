/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {checkedJob, newest, presentation, responseFailure, submissionNotice, lookupNotice, randomKey, controlNotice, pollDelay, cancelQuestion} = require('../src/main/webapp/js/demographic/cds-export.js');
const id = 'a8fe0033-468d-468c-ae0e-b11d372b533a';
function job(values = {}) {
    return {id, state: 'ACCEPTED', revision: 0, epoch: 0, totalPatients: null, processedPatients: 0, blockedPatients: 0,
        cancelRequested: false, workerOwned: false, artifactAvailable: false, complete: false, heldBack: false, waiting: true,
        safeCode: null, ...values};
}
test('unknown discovery total stays unknown and acceptance stays waiting', () => {
    const value = presentation(job());
    assert.equal(value.complete, false); assert.equal(value.terminal, false);
    assert.equal(value.count, 'Patient total is not yet known.'); assert.match(value.label, /waiting/);
});
test('a running job shows its selection, not a frozen processed count', () => {
    // The ledger records processed patients only when the package is published.
    for (const state of ['DISCOVERING', 'CAPTURING', 'PACKAGING', 'ENCRYPTING']) {
        const value = presentation(job({state, totalPatients: 55, workerOwned: true, waiting: false}));
        assert.equal(value.count, 'Exporting 55 patients. The count of exported and held patients is shown when the job ends.');
        assert.equal(value.terminal, false);
    }
    assert.equal(presentation(job({state: 'READY', artifactAvailable: true, complete: true, waiting: false,
        totalPatients: 55, processedPatients: 55})).count, '55 of 55 patients processed.');
    assert.equal(presentation(job({state: 'FAILED', waiting: false, totalPatients: 55})).count, '0 of 55 patients processed.');
    // No worker owns it (waiting, or stopped by a restart): not shown as working.
    const stalled = presentation(job({state: 'CAPTURING', totalPatients: 55}));
    assert.equal(stalled.running, false);
    assert.equal(stalled.count, '0 of 55 patients processed.');
});
test('ready requires actual artifact availability', () => {
    assert.equal(presentation(job({state: 'READY', waiting: false})).complete, false);
    assert.match(presentation(job({state: 'READY', waiting: false})).label, /unavailable/);
    assert.equal(presentation(job({state: 'READY', artifactAvailable: true, complete: true, waiting: false,
        totalPatients: 1, processedPatients: 1})).complete, true);
    assert.throws(() => checkedJob(job({state: 'READY', complete: true, waiting: false})), /STATUS_INVALID/);
});
test('artifact availability cannot hide unknown, unaccounted, blocked or cancelled patients', () => {
    for (const counters of [{}, {totalPatients: 1}, {totalPatients: 1, processedPatients: 1, blockedPatients: 1},
        {totalPatients: 1, processedPatients: 1, cancelRequested: true}]) {
        const value = job({state: 'READY', artifactAvailable: true, waiting: false, ...counters});
        assert.equal(presentation(value).complete, false);
        assert.throws(() => checkedJob({...value, complete: true}), /STATUS_INVALID/);
    }
});
test('a package with held patients is downloadable but never a complete migration', () => {
    const value = job({state: 'READY', artifactAvailable: true, heldBack: true, waiting: false,
        totalPatients: 3, processedPatients: 3, blockedPatients: 1});
    const shown = presentation(value);
    assert.equal(shown.complete, false);
    assert.equal(shown.downloadable, true);
    assert.match(shown.label, /without 1 held patient\(s\) — not a complete migration/);
    assert.throws(() => checkedJob({...value, complete: true}), /STATUS_INVALID/);
    assert.throws(() => checkedJob({...value, heldBack: false}), /STATUS_INVALID/);
    for (const changed of [{blockedPatients: 3}, {cancelRequested: true}, {artifactAvailable: false}, {processedPatients: 2}])
        assert.throws(() => checkedJob({...value, ...changed}), /STATUS_INVALID/);
    assert.equal(presentation(job({state: 'READY', artifactAvailable: true, complete: true, waiting: false,
        totalPatients: 1, processedPatients: 1})).downloadable, true);
    assert.equal(presentation(job({state: 'REVIEW_REQUIRED', waiting: false})).downloadable, false);
});
test('failed, review, cancelled and expired can never imply a completed transfer', () => {
    for (const state of ['FAILED', 'REVIEW_REQUIRED', 'CANCELLED', 'EXPIRED']) {
        assert.equal(presentation(job({state, waiting: false})).complete, false);
        assert.throws(() => checkedJob(job({state, complete: true, waiting: false})), /STATUS_INVALID/);
    }
});
test('older poll or control response cannot replace a newer attempt or revision', () => {
    const current = job({epoch: 2, revision: 10});
    assert.equal(newest(current, job({epoch: 1, revision: 11})), current);
    assert.equal(newest(current, job({epoch: 2, revision: 9})), current);
    const updated = job({epoch: 2, revision: 11}); assert.equal(newest(current, updated), updated);
});
test('malformed counters, unknown states, string booleans and clinical error text refuse', () => {
    for (const changed of [{totalPatients: undefined}, {totalPatients: 1, processedPatients: 2}, {revision: 2 ** 54},
        {epoch: -1}, {processedPatients: -1}, {state: 'COMPLETE'}, {workerOwned: 'false'}, {safeCode: '/private/patient/file'},
        {waiting: false}, {id: 'not-an-id'}]) assert.throws(() => checkedJob(job(changed)), /STATUS_INVALID/);
});
test('current cancellation disables repeated cancel without hiding final state', () => {
    assert.equal(presentation(job({cancelRequested: true})).canCancel, false);
    assert.equal(presentation(job({state: 'CANCELLED', cancelRequested: true, waiting: false})).terminal, true);
    assert.equal(presentation(job({workerOwned: true, waiting: false})).canResume, false);
});

for (const controlSucceeds of [true, false]) {
    test('in-flight polling is fenced across a ' + (controlSucceeds ? 'successful' : 'failed') + ' control', async () => {
        const vm = require('node:vm'), fs = require('node:fs');
        const nodes = new Map(), timers = new Map(), pending = [];
        let initialize, serial = 0;
        function node(id) {
            if (!nodes.has(id)) nodes.set(id, {value: '', dataset: {}, events: {},
                addEventListener(event, handler) { this.events[event] = handler; },
                removeAttribute() {}, setAttribute() {}, replaceChildren() {}, querySelectorAll() { return []; }});
            return nodes.get(id);
        }
        node('cdsExport').dataset = {context: '', owner: 'web-7', canResume: 'true'};
        const document = {getElementById: node, createElement: () => node('created-' + serial++),
            querySelector: () => ({value: 'synthetic-csrf'}), addEventListener(event, handler) {
                if (event === 'DOMContentLoaded') initialize = handler;
            }};
        const window = {document, location: {search: '?runId=' + id},
            sessionStorage: {getItem() { return ''; }, setItem() {}},
            crypto: require('node:crypto'), confirm: () => true, addEventListener() {}};
        vm.runInNewContext(fs.readFileSync(require.resolve('../src/main/webapp/js/demographic/cds-export.js'), 'utf8'), {
            window, document, URLSearchParams, AbortController,
            setTimeout(callback, delay) { const token = ++serial; timers.set(token, {callback, delay}); return token; },
            clearTimeout(token) { timers.delete(token); },
            fetch(url, options) { return new Promise(resolve => pending.push({url, options, resolve})); }
        });
        const settle = () => new Promise(resolve => setImmediate(resolve));
        function answer(call, data, ok = true) {
            call.resolve({ok, headers: {get(name) {
                return name === 'Content-Type' ? 'application/json' : '2';
            }}, async json() { return {apiVersion: 2, ok, ...data}; }});
        }
        initialize();
        answer(pending.shift(), {jobs: [], nextAfter: '', mayHaveMore: false});
        answer(pending.shift(), {job: job()});
        await settle();
        const [token, timer] = [...timers].find(([, value]) => value.delay === 5000);
        timers.delete(token); timer.callback();
        const oldPoll = pending.shift();
        const control = node('cancelExport').events.click();
        await settle();
        const command = pending.shift();
        assert.match(command.url, /cdsExportCancel$/);
        answer(command, controlSucceeds ? {job: job({revision: 1, cancelRequested: true})}
            : {code: 'CDS_EXPORT_REQUEST_UNAVAILABLE'}, controlSucceeds);
        await settle();
        const newPoll = pending.shift();
        assert.match(newPoll.url, /cdsExportStatus/);
        answer(oldPoll, {job: job()});
        await settle();
        assert.equal([...timers.values()].filter(value => value.delay === 5000).length, 0);
        answer(newPoll, {job: controlSucceeds ? job({state: 'CANCELLED', revision: 2,
            cancelRequested: true, waiting: false}) : job({revision: 1})});
        await control;
        assert.equal([...timers.values()].filter(value => value.delay === 5000).length, controlSucceeds ? 0 : 1);
        assert.equal(pending.length, 0);
    });
}

test('an access refusal names only a fixed missing right, never response text', () => {
    const named = responseFailure({code: 'CDS_EXPORT_ACCESS_DENIED', missingRight: '_lab_sensitive'});
    assert.equal(named.message, 'CDS_EXPORT_ACCESS_DENIED');
    assert.match(submissionNotice(named, 'key-1'), /lack read access to _lab_sensitive/);
    const hostile = responseFailure({code: '<b>x</b>', missingRight: '<script>'});
    assert.equal(hostile.message, 'CDS_EXPORT_RESPONSE_UNCONFIRMED');
    assert.equal(hostile.missingRight, undefined);
    assert.match(submissionNotice(hostile, 'key-1'), /could not be confirmed .*key-1/);
});

test('definitive control refusals are named, other failures stay unconfirmed', () => {
    assert.match(controlNotice(new Error('CDS_EXPORT_WORKER_BUSY')), /worker is processing this job/);
    assert.match(controlNotice(new Error('CDS_EXPORT_RUNTIME_CHANGED')), /Start a new export/);
    assert.match(controlNotice(new Error('CDS_EXPORT_REQUEST_UNAVAILABLE')), /could not be confirmed/);
    assert.match(submissionNotice(new Error('CDS_EXPORT_ADMISSION_DISABLED'), 'k'), /turned off.*Nothing was submitted/);
});

test('status polling backs off after failures and stops after six', () => {
    assert.equal(pollDelay(0), 5000);
    assert.equal(pollDelay(1), 10000);
    assert.equal(pollDelay(4), 60000);
    assert.equal(pollDelay(5), 60000);
    assert.equal(pollDelay(6), null);
});
test('page text replaces the English defaults and fills its markers', () => {
    // A fresh copy of the script, so the shared module keeps its English defaults for the other tests.
    const vm = require('node:vm'), fs = require('node:fs');
    const sandbox = {module: {exports: {}}};
    vm.runInNewContext(fs.readFileSync(require.resolve('../src/main/webapp/js/demographic/cds-export.js'), 'utf8'), sandbox);
    const page = sandbox.module.exports;
    page.useMessages({heldBack: 'Dossier prêt sans {0} patient(s) retenu(s)', countProgress: '{0} sur {1}',
        stateAccepted: 'Acceptée', unknownKey: 'ignored', stateReady: 42, workerBusy: '',
        submissionUnconfirmed: 'Non confirmée ({0}); clé {1}'});
    const held = job({state: 'READY', artifactAvailable: true, heldBack: true, waiting: false,
        totalPatients: 3, processedPatients: 3, blockedPatients: 1});
    assert.equal(page.presentation(held).label, 'Dossier prêt sans 1 patient(s) retenu(s)');
    assert.equal(page.presentation(held).count, '3 sur 3');
    assert.equal(page.presentation(job()).label, 'Acceptée');
    // Non-text or empty values and unknown keys leave the English default in place.
    assert.equal(page.controlNotice(new Error('CDS_EXPORT_WORKER_BUSY')),
        'A worker is processing this job now, so it cannot be resumed or changed. Refresh to see its progress.');
    assert.equal(page.submissionNotice(new Error('CDS_EXPORT_RESPONSE_UNCONFIRMED'), 'key-1'),
        'Non confirmée (CDS_EXPORT_RESPONSE_UNCONFIRMED); clé key-1');
    // The shared module still speaks English.
    assert.equal(presentation(held).count, '3 of 3 patients processed.');
});

test('a fixed-code 4xx refusal says nothing was submitted; other failures stay unconfirmed', () => {
    const invalid = responseFailure({code: 'CDS_EXPORT_SELECTION_INVALID'}, 400);
    assert.match(submissionNotice(invalid, 'k'), /refused \(CDS_EXPORT_SELECTION_INVALID\).*Nothing was submitted/);
    assert.match(submissionNotice(responseFailure({code: 'CDS_EXPORT_RECIPIENT_UNAVAILABLE'}, 409), 'k'),
        /refused \(CDS_EXPORT_RECIPIENT_UNAVAILABLE\)\. Nothing was submitted/);
    assert.match(submissionNotice(responseFailure({code: 'CDS_EXPORT_SUBMISSION_CONFLICT'}, 409), 'key-9'),
        /key-9 was already used for a different export/);
    assert.match(submissionNotice(responseFailure({code: 'CDS_EXPORT_CLIENT_REFRESH_REQUIRED'}, 409), 'k'), /out of date/);
    // Rights of the signed-in account cannot be avoided by leaving out categories.
    assert.match(submissionNotice(responseFailure({code: 'CDS_EXPORT_ACCESS_DENIED', missingRight: '_cds_export'}, 403), 'k'),
        /your account lacks _cds_export/);
    for (const unknown of [responseFailure({code: 'CDS_EXPORT_REQUEST_UNAVAILABLE'}, 503),
        responseFailure({code: 'CDS_EXPORT_REQUEST_UNAVAILABLE'}, 429), responseFailure({}, 400), new Error('Failed to fetch')])
        assert.match(submissionNotice(unknown, 'key-1'), /could not be confirmed .*key-1/);
});

test('an unknown, foreign or outdated job lookup ends, a failure that may pass does not', () => {
    assert.match(lookupNotice(responseFailure({code: 'CDS_EXPORT_RUN_NOT_FOUND'}, 404)), /No export job/);
    assert.match(lookupNotice(responseFailure({code: 'CDS_EXPORT_ACCESS_DENIED'}, 403)), /cannot view/);
    assert.match(lookupNotice(responseFailure({code: 'CDS_EXPORT_CLIENT_REFRESH_REQUIRED'}, 409)), /out of date/);
    assert.match(lookupNotice(responseFailure({code: 'CDS_EXPORT_PARAMETERS_INVALID'}, 400)), /valid job ID/);
    assert.equal(lookupNotice(responseFailure({code: 'CDS_EXPORT_REQUEST_UNAVAILABLE'}, 503)), null);
    assert.equal(lookupNotice(new Error('CDS_EXPORT_RESPONSE_UNCONFIRMED')), null);
});

test('a submission key is a version 4 UUID even where randomUUID is withheld', () => {
    const key = randomKey({getRandomValues: bytes => require('node:crypto').getRandomValues(bytes)});
    assert.match(key, /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    assert.equal(randomKey({randomUUID: () => 'from-randomUUID'}), 'from-randomUUID');
    assert.equal(randomKey(undefined), null);
    assert.equal(randomKey({}), null);
});

function pageHarness(search) {
    const vm = require('node:vm'), fs = require('node:fs');
    const nodes = new Map(), timers = new Map(), pending = [], submitted = [];
    let initialize, serial = 0;
    function node(nodeId) {
        if (!nodes.has(nodeId)) nodes.set(nodeId, {value: '', textContent: '', dataset: {}, events: {},
            addEventListener(event, handler) { this.events[event] = handler; },
            removeAttribute() {}, setAttribute() {}, replaceChildren() {}, querySelectorAll() { return []; }});
        return nodes.get(nodeId);
    }
    node('cdsExport').dataset = {context: '', owner: 'web-7', canResume: 'true'};
    const document = {getElementById: node, createElement: () => node('created-' + serial++),
        querySelector: () => ({value: 'synthetic-csrf'}), addEventListener(event, handler) {
            if (event === 'DOMContentLoaded') initialize = handler;
        }};
    const window = {document, location: {search}, sessionStorage: {getItem() { return ''; }, setItem() {}},
        crypto: require('node:crypto'), confirm: () => true, addEventListener() {}};
    vm.runInNewContext(fs.readFileSync(require.resolve('../src/main/webapp/js/demographic/cds-export.js'), 'utf8'), {
        window, document, URLSearchParams, AbortController,
        HTMLFormElement: {prototype: {submit() { submitted.push(this); }}},
        setTimeout(callback, delay) { const token = ++serial; timers.set(token, {callback, delay}); return token; },
        clearTimeout(token) { timers.delete(token); },
        fetch(url, options) { return new Promise(resolve => pending.push({url, options, resolve})); }
    });
    function answer(call, data, status = 200) {
        call.resolve({ok: status < 300, status, headers: {get(name) {
            return name === 'Content-Type' ? 'application/json' : '2';
        }}, async json() { return {apiVersion: 2, ok: status < 300, ...data}; }});
    }
    return {node, timers, pending, answer, window, submitted, initialize: () => initialize(),
        settle: () => new Promise(resolve => setImmediate(resolve))};
}

test('only a saved password ZIP offers password retrieval, independent of the next submission', async () => {
    const page = pageHarness('');
    page.node('cdsExport').dataset.managed = 'true';
    page.node('recipientId').value = 'clinic-password';
    page.initialize();
    page.answer(page.pending.shift(), {jobs: [], nextAfter: '', mayHaveMore: false});
    await page.settle();
    const form = page.node('passwordForm');
    const submit = () => form.events.submit.call(form, {preventDefault() {}});
    const ready = job({state: 'READY', artifactAvailable: true, complete: true, waiting: false,
        totalPatients: 2, processedPatients: 2});
    async function open(row) {
        page.node('runId').value = row.id;
        const opened = page.node('openExport').events.click();
        assert.equal(form.hidden, true);
        assert.equal(page.node('passwordRunId').value, '');
        page.answer(page.pending.shift(), {job: row});
        await opened;
        assert.equal(page.node('downloadExport').disabled, false);
    }
    await open({...ready, passwordAvailable: true});
    assert.equal(form.hidden, false);
    assert.equal(page.node('revealPassword').disabled, false);
    // Older status replies omit the flag. A certificate or plain ZIP sends false.
    for (const row of [ready, {...ready, passwordAvailable: false}]) {
        await open(row);
        assert.equal(form.hidden, true);
        assert.equal(page.node('revealPassword').disabled, true);
        await submit();
        assert.equal(page.submitted.length, 0);
    }
    page.node('recipientId').value = 'clinic-certificate';
    page.node('recipientId').events.change();
    await open({...ready, passwordAvailable: true, complete: false, heldBack: true, blockedPatients: 1});
    assert.equal(form.hidden, false);
    assert.equal(page.node('revealPassword').disabled, false);
    assert.equal(page.node('passwordRunId').value, id);
    await submit();
    assert.deepEqual(page.submitted, [form]);
    assert.equal(page.node('revealPassword').disabled, true);
    for (const value of ['true', 1, null])
        assert.throws(() => checkedJob({...ready, passwordAvailable: value}), /STATUS_INVALID/);
    assert.equal(presentation(job({passwordAvailable: true})).passwordAvailable, false);
});

test('a password request waiting for CSRF cannot transfer to another job', async () => {
    const page = pageHarness('?runId=' + id);
    page.node('cdsExport').dataset.managed = 'true';
    page.initialize();
    const ready = job({state: 'READY', artifactAvailable: true, complete: true, waiting: false,
        totalPatients: 1, processedPatients: 1, passwordAvailable: true});
    page.answer(page.pending.shift(), {jobs: [], nextAfter: '', mayHaveMore: false});
    page.answer(page.pending.shift(), {job: ready});
    await page.settle();
    let resolve;
    page.window.csrfTokenReady = new Promise(done => { resolve = done; });
    const form = page.node('passwordForm');
    const pending = form.events.submit.call(form, {preventDefault() {}});
    const other = 'b8fe0033-468d-468c-ae0e-b11d372b533b';
    page.node('runId').value = other;
    const opened = page.node('openExport').events.click();
    page.answer(page.pending.shift(), {job: {...ready, id: other}});
    await opened;
    resolve();
    await pending;
    assert.equal(page.node('passwordRunId').value, other);
    assert.equal(page.submitted.length, 0);
});

/**
 * The page with a clock the test moves: timers fire when advance() passes them, and a request
 * the page abandons rejects as the browser rejects an aborted fetch.
 */
function clockHarness(hash = '', removed = []) {
    const vm = require('node:vm'), fs = require('node:fs');
    const nodes = new Map(), timers = new Map(), pending = [];
    let initialize, serial = 0, now = 0;
    function node(nodeId) {
        if (!nodes.has(nodeId)) nodes.set(nodeId, {value: '', textContent: '', dataset: {}, events: {}, fields: {},
            addEventListener(event, handler) { this.events[event] = handler; },
            removeAttribute() {}, setAttribute() {}, replaceChildren() {}, querySelectorAll() { return []; }});
        return nodes.get(nodeId);
    }
    node('cdsExport').dataset = {context: '', owner: 'web-7', canResume: 'true'};
    const document = {getElementById: node, createElement: () => node('created-' + serial++),
        querySelector: () => ({value: 'synthetic-csrf'}), addEventListener(event, handler) {
            if (event === 'DOMContentLoaded') initialize = handler;
        }};
    const window = {document, location: {hash, pathname: '/form/cdsExport', search: ''},
        history: {replaceState(_data, _title, url) { removed.push(url); }}, sessionStorage: {getItem() { return ''; }, setItem() {}},
        crypto: require('node:crypto'), confirm: () => true, addEventListener() {}};
    vm.runInNewContext(fs.readFileSync(require.resolve('../src/main/webapp/js/demographic/cds-export.js'), 'utf8'), {
        window, document, URLSearchParams, AbortController,
        // The form's own fields, as FormData would list them.
        FormData: function (form) { return Object.entries(form.fields); },
        setTimeout(callback, delay) { const token = ++serial; timers.set(token, {callback, at: now + delay}); return token; },
        clearTimeout(token) { timers.delete(token); },
        fetch(url, options) {
            return new Promise((resolve, reject) => {
                options.signal.addEventListener('abort', () => reject(new Error('The operation was aborted.')));
                pending.push({url, options, resolve});
            });
        }
    });
    const settle = () => new Promise(resolve => setImmediate(resolve));
    function response(data, status = 200, json = async () => ({apiVersion: 2, ok: status < 300, ...data})) {
        return {ok: status < 300, status, headers: {get(name) {
            return name === 'Content-Type' ? 'application/json' : '2';
        }}, json};
    }
    /** Moves the clock forward, firing every timer due by then in order. */
    async function advance(millis) {
        const until = now + millis;
        for (;;) {
            const due = [...timers].filter(([, timer]) => timer.at <= until).sort((a, b) => a[1].at - b[1].at)[0];
            if (!due) break;
            timers.delete(due[0]); now = due[1].at; due[1].callback();
            await settle();
        }
        now = until;
    }
    function submit(patients) {
        node('exportForm').fields = {submissionKey: 'key-1', providerNo: '999998', profile: 'omd-5.2',
            selection: 'SELECTED_PATIENTS', patientNos: patients, recipientId: 'recipient', auditPlanId: 'audit'};
        return node('exportForm').events.submit({preventDefault() {}, target: node('exportForm')});
    }
    return {node, pending, response, advance, settle, submit, initialize: () => initialize()};
}

async function openedPage() {
    const page = clockHarness();
    page.initialize();
    page.pending.shift().resolve(page.response({jobs: [], nextAfter: '', mayHaveMore: false}));
    await page.settle();
    return page;
}

test('both roster modes require physicians and keep the chosen scope on submit', async () => {
    for (const selection of ['ACTIVE_PHYSICIAN_ROSTER', 'PHYSICIAN_ROSTER']) {
        const page = await openedPage();
        page.node('selection').value = selection;
        page.node('selection').events.change();
        assert.equal(page.node('rosterOptions').hidden, false);
        assert.equal(page.node('physicianNos').required, true);
        assert.equal(page.node('physicianNos').disabled, false);
        assert.equal(page.node('patientNos').disabled, true);
        assert.equal(page.node('patientSet').disabled, true);
        const form = page.node('exportForm');
        form.fields = {selection, physicianNos: '100,200', submissionKey: 'key-1'};
        form.events.submit({preventDefault() {}, target: form});
        await page.settle();
        const sent = new URLSearchParams(page.pending.shift().options.body);
        assert.equal(sent.get('selection'), selection);
        assert.equal(sent.get('physicianNos'), '100,200');
    }
});

test('a submission names every one of 20,000 listed patients in the request it posts', async () => {
    const page = await openedPage();
    const patients = Array.from({length: 20000}, (_, index) => String(1000000 + index)).join(',');
    assert.ok(patients.length > 120000);
    page.submit(patients);
    await page.settle();
    const post = page.pending.shift();
    assert.match(post.url, /cdsExportSubmit$/);
    assert.equal(post.options.method, 'POST');
    const sent = new URLSearchParams(post.options.body).get('patientNos');
    assert.equal(sent, patients);
    assert.equal(sent.split(',').length, 20000);
});

test('a submission the server answers after 20 seconds is still accepted', async () => {
    // The page once abandoned every request after 15 seconds in total.
    const page = await openedPage();
    page.submit('27');
    await page.settle();
    const post = page.pending.shift();
    await page.advance(20000);
    post.resolve(page.response({job: job()}, 202));
    await page.settle();
    assert.equal(page.node('exportNotice').textContent, 'Export accepted. Job ' + id + '. Acceptance does not mean the package is ready.');
});

test('each part of an answer restarts the wait, so a slow reply is not abandoned', async () => {
    const page = await openedPage();
    page.submit('27');
    await page.settle();
    const post = page.pending.shift();
    await page.advance(25000);
    let body;
    post.resolve(page.response({}, 202, () => new Promise(resolve => { body = resolve; })));
    await page.settle();
    await page.advance(25000);
    body({apiVersion: 2, ok: true, job: job()});
    await page.settle();
    assert.match(page.node('exportNotice').textContent, /^Export accepted\. Job /);
});

test('a submission that receives nothing for 30 seconds is reported as unconfirmed, naming its key', async () => {
    const page = await openedPage();
    const key = page.node('submissionKey').value;
    page.submit('27');
    await page.settle();
    page.pending.shift();
    await page.advance(29999);
    assert.match(page.node('exportNotice').textContent, /^Confirming submission/);
    await page.advance(1);
    assert.equal(page.node('exportNotice').textContent, 'Submission could not be confirmed'
        + ' (CDS_EXPORT_RESPONSE_UNCONFIRMED). Check saved key ' + key + ' before starting another export.');
});

test('opening an unknown job says so at once instead of retrying for minutes', async () => {
    const page = pageHarness('?runId=' + id);
    page.initialize();
    page.answer(page.pending.shift(), {jobs: [], nextAfter: '', mayHaveMore: false});
    page.answer(page.pending.shift(), {code: 'CDS_EXPORT_RUN_NOT_FOUND'}, 404);
    await page.settle();
    assert.equal(page.timers.size, 0);
    assert.equal(page.node('exportState').textContent, 'No export job with this ID was found.');
    assert.equal(page.node('runId').value, id);
});

test('a failed submission lookup leaves the shown job refreshing', async () => {
    const page = pageHarness('?runId=' + id);
    page.initialize();
    page.answer(page.pending.shift(), {jobs: [], nextAfter: '', mayHaveMore: false});
    page.answer(page.pending.shift(), {job: job({state: 'CAPTURING', workerOwned: true, waiting: false})});
    await page.settle();
    assert.equal([...page.timers.values()].filter(value => value.delay === 5000).length, 1);
    page.node('savedSubmission').value = 'never-used-key';
    const lookup = page.node('findSubmission').events.click();
    page.answer(page.pending.shift(), {code: 'CDS_EXPORT_RUN_NOT_FOUND'}, 404);
    await lookup;
    assert.equal([...page.timers.values()].filter(value => value.delay === 5000).length, 1);
    assert.equal(page.node('reportExport').disabled, false);
    assert.match(page.node('exportNotice').textContent, /No job uses submission key never-used-key/);
});

test('a stopped job that keeps finished charts says how many, until when, and that cancel erases them', () => {
    const until = '2026-11-21T15:04:05.123456Z';
    const stopped = job({state: 'REVIEW_REQUIRED', waiting: false, epoch: 1, totalPatients: 6,
        safeCode: 'CDS_EXPORT_DOCUMENT_STORAGE_UNTRUSTED', keptCharts: 4, keptUntil: until, adoptedCharts: 0, builtCharts: 4});
    const shown = presentation(stopped);
    assert.match(shown.kept, /^This stopped job keeps 4 finished chart\(s\), encrypted, until .+\. Resume export adopts/);
    assert.ok(shown.kept.includes(new Date(until).toLocaleString()));
    assert.equal(shown.adopted, '');
    // Cancelling a stopped job is offered only while it keeps charts, and says they are erased.
    assert.equal(shown.canCancel, true);
    assert.equal(shown.canResume, true);
    assert.match(cancelQuestion(stopped), /The 4 finished chart\(s\) it keeps are erased now/);
    const nothingKept = job({state: 'REVIEW_REQUIRED', waiting: false, keptCharts: 0, keptUntil: null});
    assert.equal(presentation(nothingKept).canCancel, false);
    assert.equal(presentation(nothingKept).kept, '');
    assert.match(cancelQuestion(job({state: 'CAPTURING', workerOwned: true, waiting: false})), /Work stops/);
    // An older server sends no resume evidence: nothing is shown and nothing is refused.
    assert.equal(presentation(job({state: 'FAILED', waiting: false})).kept, '');
});

test('a job without Reports says how many legacy lab reports it wrote in Reports', () => {
    // Owner decision 2026-11-14: Laboratory Results without Reports still exports the MDS, CML
    // and BC PathNet reports, as Lab Report entries in Reports; the status counts them.
    const ready = job({state: 'READY', artifactAvailable: true, complete: true, waiting: false,
        totalPatients: 2, processedPatients: 2, legacyLabReports: 3});
    assert.equal(presentation(ready).legacy, '3 older-format laboratory report(s) (MDS, CML or BC PathNet) were exported as Lab Report entries in Reports, because Laboratory Results was selected without Reports.');
    // None written, or an older server that sends no count: nothing is shown and nothing is refused.
    assert.equal(presentation(job({legacyLabReports: 0})).legacy, '');
    assert.equal(presentation(job()).legacy, '');
    for (const invalid of [-1, 1.5, '3'])
        assert.throws(() => checkedJob(job({legacyLabReports: invalid})), /STATUS_INVALID/);
});

test('a resumed attempt reports the charts it adopted and the charts it built', () => {
    const ready = job({state: 'READY', artifactAvailable: true, complete: true, waiting: false, epoch: 2,
        totalPatients: 6, processedPatients: 6, keptCharts: 0, keptUntil: null, adoptedCharts: 5, builtCharts: 1});
    assert.equal(presentation(ready).adopted, '5 chart(s) adopted unchanged from a stopped attempt; 1 built from current records.');
    assert.equal(presentation(ready).kept, '');
    assert.equal(presentation(job({adoptedCharts: 0, builtCharts: 3})).adopted, '');
    // A later attempt that adopted nothing still says so.
    assert.equal(presentation(job({epoch: 2, adoptedCharts: 0, builtCharts: 3})).adopted,
        '0 chart(s) adopted unchanged from a stopped attempt; 3 built from current records.');
});

test('malformed resume evidence refuses the status', () => {
    for (const changed of [{keptCharts: -1, keptUntil: '2026-11-21T00:00:00Z'}, {keptCharts: 2, keptUntil: null},
        {keptCharts: 0, keptUntil: '2026-11-21T00:00:00Z'}, {keptCharts: 1, keptUntil: 'next week'},
        {keptCharts: '1', keptUntil: '2026-11-21T00:00:00Z'}, {adoptedCharts: 1.5}, {builtCharts: -2}, {keptUntil: 7}])
        assert.throws(() => checkedJob(job(changed)), /STATUS_INVALID/);
});

for (const operation of ['cancel', 'resume']) {
    test('the ' + operation + ' notice of a stopped job that keeps charts names what happens to them', async () => {
        const page = pageHarness('?runId=' + id);
        page.initialize();
        page.answer(page.pending.shift(), {jobs: [], nextAfter: '', mayHaveMore: false});
        const stopped = job({state: 'FAILED', waiting: false, epoch: 1, revision: 4, totalPatients: 6,
            keptCharts: 3, keptUntil: '2026-11-21T00:00:00Z', adoptedCharts: 0, builtCharts: 3});
        page.answer(page.pending.shift(), {job: stopped});
        await page.settle();
        assert.match(page.node('exportCounts').textContent, /keeps 3 finished chart\(s\)/);
        assert.equal(page.node('cancelExport').disabled, false);
        const control = page.node(operation === 'cancel' ? 'cancelExport' : 'resumeExport').events.click();
        await page.settle();
        const command = page.pending.shift();
        assert.match(command.url, operation === 'cancel' ? /cdsExportCancel$/ : /cdsExportResume$/);
        page.answer(command, {job: operation === 'cancel'
            ? job({state: 'FAILED', waiting: false, epoch: 1, revision: 5, totalPatients: 6, cancelRequested: true,
                keptCharts: 0, keptUntil: null, adoptedCharts: 0, builtCharts: 3})
            : job({state: 'ACCEPTED', epoch: 1, revision: 5, totalPatients: 6,
                keptCharts: 3, keptUntil: '2026-11-21T00:00:00Z', adoptedCharts: 0, builtCharts: 3})});
        await page.settle();
        assert.equal(page.node('exportNotice').textContent, operation === 'cancel'
            ? 'Cancellation recorded. The kept charts were erased.'
            : 'Resume requested. Each of the 3 kept chart(s) is adopted only if its records are unchanged; the others are built again. Processing may still be waiting.');
        page.answer(page.pending.shift(), {job: job({state: 'FAILED', waiting: false, epoch: 1, revision: 5, totalPatients: 6})});
        await control;
    });
}

test('every page text is published by the page and translated in both bundles', () => {
    const fs = require('node:fs'), path = require('node:path');
    const root = path.join(__dirname, '..');
    const jsp = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/demographic/demographicCdsExport.jsp'), 'utf8');
    const tokens = /<c:forTokens items="([^"]+)"/.exec(jsp)[1].split(',');
    const script = fs.readFileSync(path.join(root, 'src/main/webapp/js/demographic/cds-export.js'), 'utf8');
    for (const key of ['keptCharts', 'chartsAdopted', 'confirmCancelKept', 'cancelErased', 'resumeKept'])
        assert.ok(tokens.includes(key), key);
    for (const bundle of ['cdsExportMessages.properties', 'cdsExportMessages_fr.properties']) {
        const text = fs.readFileSync(path.join(root, 'src/main/resources', bundle), 'utf8');
        // Fresh roles lack this right. Identify the selected category before submission.
        assert.match(text, /^category\.LaboratoryResults=.+\b_lab_sensitive\b/m, bundle);
        for (const key of tokens) {
            assert.match(text, new RegExp('^js\\.' + key + '=.+$', 'm'), bundle + ' ' + key);
            assert.match(script, new RegExp('\\b' + key + ': \''), key);
        }
    }
});

function chartFromFragment(hash, sets = []) {
    const removed = [];
    const page = clockHarness(hash, removed);
    assert.deepEqual(removed, ['/form/cdsExport'], 'Clear the fragment before DOMContentLoaded or any lookup');
    const boxes = ['Demographics', 'LaboratoryResults', 'Reports', 'Appointments'].map(value => ({value, checked: true}));
    page.node('cdsExport').querySelectorAll = selector => selector === '.export-category' ? boxes : [];
    page.node('patientSet').options = sets.map(value => ({value}));
    page.node('patientSet').value = sets[0] || '';
    page.node('selection').value = 'PHYSICIAN_ROSTER';
    page.initialize();
    assert.equal(page.pending.length, 1);
    assert.equal(page.pending[0].url, '/form/cdsExportHistory?after=&limit=25&apiVersion=2');
    assert.equal(page.pending[0].options.method, 'GET');
    return {node: page.node, checked: boxes.filter(box => box.checked).map(box => box.value)};
}

function exportFormsPage(withPackage = false) {
    const vm = require('node:vm'), fs = require('node:fs');
    const nodes = {}, destinations = [];
    function node(id) {
        return nodes[id] ||= {value: '', hidden: true, events: {}, focus() {},
            addEventListener(event, callback) { this.events[event] = callback; }};
    }
    const form = node('form');
    node('patient').form = form;
    node('patientSet').options = [];
    node('chartLink').href = 'https://localhost/carlos/form/cdsExport';
    const options = [{checked: false}, {checked: false}];
    node('xmlOptions').querySelectorAll = () => options;
    if (withPackage) node('choice').form = form;
    const document = {getElementById: id => !withPackage && id === 'choice' ? null : node(id)};
    const window = {location: {origin: 'https://localhost', assign: url => destinations.push(new URL(url))}, addEventListener() {}};
    vm.runInNewContext(fs.readFileSync(require.resolve('../src/main/webapp/js/export-forms.js'), 'utf8'),
        {document, window, URL, URLSearchParams});
    return {node, open: node('chartExport').events.click, destinations, options};
}

test('an empty catalog offers the selected patient’s Reports without submitting or changing ordinary chart links', () => {
    const form = exportFormsPage();
    form.node('patient').value = '126';
    form.open();
    const [target] = form.destinations;
    assert.equal(target.href, 'https://localhost/carlos/form/cdsExport#reportsForPatient=126');
    const page = chartFromFragment(target.hash);
    assert.equal(page.node('selection').value, 'SELECTED_PATIENTS');
    assert.equal(page.node('patientNos').value, '126');
    assert.deepEqual(page.checked, ['Demographics', 'Reports']);
    const ordinary = chartFromFragment('#patient=126');
    assert.equal(ordinary.node('patientNos').value, '126');
    assert.deepEqual(ordinary.checked, ['Demographics', 'LaboratoryResults', 'Reports', 'Appointments']);
});

test('an exact patient set can open Reports from the standalone page without leaking its name into the request', () => {
    const form = exportFormsPage(true);
    const value = 'FAKE café &+#="A"';
    form.node('patientSet').options = [{value}];
    form.node('patientSet').value = value;
    form.open();
    const [target] = form.destinations;
    assert.equal(target.search, '');
    const page = chartFromFragment(target.hash, ['another', value]);
    assert.equal(page.node('selection').value, 'PATIENT_SET');
    assert.equal(page.node('patientSet').value, value);
    assert.equal(page.node('patientNos').disabled, true);
    assert.deepEqual(page.checked, ['Demographics', 'Reports']);
    assert.doesNotMatch(page.node('exportNotice').textContent, /FAKE/);
});

test('invalid or ambiguous handoffs never start a job or select a roster or a neighbouring set', () => {
    for (const [patient, group] of [['', ''], ['1', 'A'], ['01', ''], ['2147483648', ''], ['1,2', ''], ['', 'stale']]) {
        const form = exportFormsPage();
        form.node('patient').value = patient;
        form.node('patientSet').value = group;
        form.node('patientSet').options = [{value: 'A'}];
        form.open();
        assert.equal(form.node('chartSelectionError').hidden, false);
        assert.equal(form.destinations.length, 0);
    }
    for (const hash of ['#reportsForSet=FAKE', '#reportsForPatient=1&reportsForSet=A', '#patient=1&patient=2',
        '#reportsForPatient=0', '#reportsForPatient=2147483648', '#reportsForSet=%', '#reportsForSet=A%0A',
        '#reportsForSet=a', '#reportsForSet=A&categories=LaboratoryResults']) {
        const {node} = chartFromFragment(hash, ['A', '%', 'A\n']);
        assert.equal(node('selection').value, 'SELECTED_PATIENTS');
        assert.equal(node('patientNos').value, '');
        assert.equal(node('patientNos').required, true);
        assert.equal(node('patientSet').disabled, true);
        assert.equal(node('patientSet').value, '');
        assert.match(node('exportNotice').textContent, /could not be selected/);
        assert.doesNotMatch(node('exportNotice').textContent, /FAKE/);
    }
});

test('FHIR R4 XML and JSON never inherit the separate package XML review selections', () => {
    const form = exportFormsPage(true), choice = form.node('choice');
    for (const format of ['fhir', 'fhir-xml', 'pdf']) {
        choice.value = 'fixture/xml-specific';
        choice.events.change();
        for (const option of form.options) {
            assert.equal(option.disabled, false);
            option.checked = true;
        }
        choice.value = 'fixture/' + format;
        choice.events.change();
        assert.equal(form.node('xmlOptions').hidden, true);
        assert.ok(form.options.every(option => !option.checked && option.disabled));
    }
});

test('the form and chart pages pin the exact scripts that carry the patient selection', () => {
    const fs = require('node:fs'), path = require('node:path'), crypto = require('node:crypto');
    const root = path.join(__dirname, '../src/main/webapp');
    for (const [file, page] of [['export-forms.js', 'form/engine/export-forms.jsp'],
        ['demographic/cds-export.js', 'demographic/demographicCdsExport.jsp']]) {
        const hash = crypto.createHash('sha384').update(fs.readFileSync(path.join(root, 'js', file))).digest('base64');
        const jsp = fs.readFileSync(path.join(root, 'WEB-INF/jsp', page), 'utf8');
        assert.ok(jsp.includes('/js/' + file + '" integrity="sha384-' + hash + '"'));
    }
});
