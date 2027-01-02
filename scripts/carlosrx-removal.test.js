/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const page = require('./lib/read-rx-card-page')('src/main/webapp/WEB-INF/jsp/carlosrx/SearchDrug.jsp');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/carlosrx/searchDrug.js'), 'utf8');
const part = (src, a, b) => {
    const start = src.indexOf('function ' + a + '(');
    const end = src.indexOf('function ' + b + '(', start + 1);
    assert.ok(start >= 0 && end > start, `missing ${a}..${b}`);
    return src.slice(start, end);
};
const RxSigCard = require('../src/main/webapp/share/javascript/rx-sig-card');
const code = part(js, 'resetStash', 'iterateStash') + part(js, 'deletePrescribe', 'useFav2');

function fixture(action) {
    const fields = {rxText: {}}, requests = [], timers = [];
    let now = 0, changes = 0, refused = 0, removed = 0;
    for (const name of ['set', 'quantity', 'method', 'route', 'frequency', 'minimum', 'maximum', 'duration', 'durationUnit',
        'quantityStr', 'unitName', 'prn', 'prnVal', 'rxCalculationStatus', 'rxCalculationRetry', 'draftRevision', 'calculationAck']) {
        const id = name + '_42';
        fields[id] = {id, name: id, value: '', dataset: {}, style: {}, isConnected: true, setAttribute() {}, removeAttribute() {}};
    }
    fields.draftRevision_42.value = 'original';
    fields.calculationAck_42.value = '0';
    const card = fields.set_42;
    card.querySelector = () => fields.draftRevision_42;
    card.remove = () => removed++;
    const revisions = [fields.draftRevision_42];
    const context = {
        ctx: '', URLSearchParams, crypto: require('node:crypto').webcrypto,
        Date: {now: () => now}, setTimeout: f => timers.push(f),
        document: {getElementById: id => fields[id], querySelectorAll: () => revisions},
        CarlosAjax: {request(url, opts) { requests.push({url, ...opts}); }},
        selectedReRxIDs: new Set(), refreshDrugPrice() {}, clearDrugPrice() {},
        reportRefusedRemoval() { refused++; }, showRxRecoveryNotice() { refused++; }, jsMsg: {},
        clearStashDisplay() { removed++; },
        afterRxChecks: {beginRemoval() { changes++; return () => changes--; }},
        changeDraft: (send, options) => send(options)
    };
    context.window = context;
    Object.assign(context, RxSigCard.create(context, 'carlosrx'));
    vm.runInNewContext(code, context);
    fields.quantity_42.value = '10';
    context.updateQty(fields.quantity_42, {id: action});
    const calculation = requests.shift();
    assert.equal(calculation.url, '/carlosrx/writeScriptUpdateQuantity');
    assert.equal(calculation.synchronous, false);
    if (action === 'reset') context.resetStash();
    else context.deletePrescribe('42', 'original');
    assert.equal(requests.length, 0, 'must not post before acknowledgement');
    assert.equal(changes, 1);
    function succeed() {
        calculation.onSuccess({responseText: JSON.stringify({calculationSequence: 1, method: '', route: '', frequency: '',
            duration: '', durationUnit: '', takeMin: 1, takeMax: 1, prn: false, calQuantity: '10', priceQuantity: '10',
            unitName: null, policyViolations: []})});
    }
    return {fields, requests, revisions, calculation, succeed, target: action === 'reset' ? fields.rxText : card,
        tick(ms = 50) { now += ms; timers.shift()(); },
        check(r, d) { assert.equal(changes, 0); assert.equal(refused, r); assert.equal(removed, d); assert.equal(this.target.inert, false); }};
}

for (const action of ['remove', 'reset']) {
    for (const outcome of ['accepted', 'stale']) test(action + ' waits for quantity blur, then handles ' + outcome, () => {
        const f = fixture(action);
        f.tick();
        assert.equal(f.requests.length, 0);
        f.succeed();
        f.tick();
        assert.equal(f.requests.length, 1);
        const sent = f.requests[0], body = new URLSearchParams(sent.parameters);
        assert.equal(body.get(action === 'reset' ? 'calculationAck_42' : 'calculationAck'), '1');
        assert.equal(body.get(action === 'reset' ? 'draftRevision_42' : 'draftRevision'), 'original');
        assert.equal(f.target.inert, true);
        if (outcome === 'accepted') sent.onSuccess();
        else sent.onFailure({status: 409});
        sent.onComplete();
        f.check(outcome === 'accepted' ? 0 : 1, outcome === 'accepted' ? 1 : 0);
    });
    for (const reason of ['timeout', 'failed calculation', 'new revision']) test(action + ' preserves edits on ' + reason, () => {
        const f = fixture(action);
        if (reason === 'failed calculation') f.calculation.onFailure({status: 503});
        if (reason === 'new revision') { f.succeed(); f.fields.draftRevision_42.value = 'new'; }
        f.tick(reason === 'timeout' ? 15001 : 50);
        assert.equal(f.requests.length, 0);
        f.check(1, 0);
    });
}
test('reset refuses cards newly staged during the wait', () => {
    const f = fixture('reset');
    f.revisions.push({name: 'draftRevision_43', value: 'new'});
    f.succeed();
    f.tick();
    assert.equal(f.requests.length, 0);
    f.check(1, 0);
});
for (const action of ['remove', 'reset']) {
    test(action + ' waits through queued edits and their reconciliation', () => {
        const f = fixture(action);
        f.succeed();
        f.fields.set_42._rxCalculationPending = true;
        f.fields.set_42._rxNeedsReconciliation = true;
        f.tick();
        assert.equal(f.requests.length, 0);
        f.fields.set_42._rxCalculationPending = false;
        f.fields.set_42._rxNeedsReconciliation = false;
        f.fields.calculationAck_42.value = '3';
        f.tick();
        assert.equal(f.requests.length, 1);
        const sent = f.requests[0];
        assert.equal(new URLSearchParams(sent.parameters).get(action === 'reset' ? 'calculationAck_42' : 'calculationAck'), '3');
        sent.onSuccess();
        sent.onComplete();
        f.check(0, 1);
    });
    test(action + ' refuses a detached card even when its numeric key is reused', () => {
        const f = fixture(action);
        const original = f.fields.set_42;
        original.isConnected = false;
        f.fields.set_42 = {...original, isConnected: true};
        f.succeed();
        f.tick();
        assert.equal(f.requests.length, 0);
        f.check(1, 0);
    });
}

for (const outcome of ['updated', 'renamed', 'replaced', 'failed', 'timeout']) {
    test('instruction examples after quantity blur when the card outcome is ' + outcome, () => {
        const card = {isConnected: true, _rxCalculationPending: true};
        const name = {value: 'A', defaultValue: 'A', getAttribute: () => null, isConnected: true,
            dataset: {customNote: 'false'}};
        const revision = {value: 'original', isConnected: true};
        const ack = {value: '4'};
        let result, tick, clock = 0, waiting = 0;
        const fields = {set_7: card, drugName_7: name, draftRevision_7: revision, calculationAck_7: ack,
            dragifm: {replaceChildren(frame) { result = frame.src; }}};
        const context = {
            document: {getElementById: id => fields[id], createElement: () => ({style: {}})},
            URLSearchParams, ctx: '', RxPatientContext: {withPatient: url => url},
            afterRxChecks: {beginRemoval() { waiting++; return () => waiting--; }},
            setTimeout: callback => { tick = callback; }, Date: {now: () => clock},
            reportRefusedRequest: response => { result = response.status; }
        };
        context.window = context;
        vm.runInNewContext(part(page, 'rxHistorySelection', 'updateProperty')
            + '\n' + js.slice(js.indexOf('var mb = {'), js.indexOf('function displayInstructions('))
            + '\n' + part(js, 'waitForCardCalculations', 'iterateStash'), context);
        context.displayMedHistory('7');
        assert.equal(result, undefined);
        assert.equal(waiting, 1);
        ack.value = '5';
        if (outcome === 'timeout') clock = 16000;
        else card._rxCalculationPending = false;
        if (outcome === 'renamed') name.value = name._rxAcceptedName = 'B';
        if (outcome === 'replaced') revision.isConnected = false;
        if (outcome === 'failed') card._rxCalculationErrors = {quantity: 'failed'};
        tick();
        if (outcome === 'updated') assert.match(result, /draftRevision=original&calculationAck=5/);
        else assert.equal(result, 409);
        assert.equal(waiting, 0);
        assert.equal(card.inert, false);
    });
}
