/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Regression checks for the staged-card helpers in SearchDrug3.jsp:
//   #3871 - the card X button must send the card's stash random id, not the drug id;
//   #3872 - unticking ReRx must find the card through data-drug-ref-id, not set_<drugId>.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const RxSigCard = require('../src/main/webapp/share/javascript/rx-sig-card');

const root = path.join(__dirname, '..');
const jsp = require('./lib/read-rx-card-page')(path.join(root, 'src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp'), 'utf8');
const searchDrugJs = fs.readFileSync(path.join(root, 'src/main/webapp/js/rx/searchDrug.js'), 'utf8');
const prescribe = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp'), 'utf8');
const prescribeCardsJs = fs.readFileSync(path.join(root, 'src/main/webapp/js/rx/prescribeCards.js'), 'utf8');

function slice(startMarker, endMarker) {
    const start = searchDrugJs.indexOf(startMarker);
    const end = searchDrugJs.indexOf(endMarker, start);
    assert.ok(start >= 0 && end > start, `could not find ${startMarker}`);
    return searchDrugJs.slice(start, end);
}

const helpers = slice('    function removeDrugFromReRxList(', '    function countStagedMedications(');

function card(id, drugRefId, revision = 'draft-' + id) {
    return {
        id,
        revision,
        removed: false,
        getAttribute(name) { return name === 'data-drug-ref-id' ? drugRefId : null; },
        querySelector(selector) {
            assert.equal(selector, `input[name="draftRevision_${id.split('_')[1]}"]`);
            return this.revision === null ? null : { value: this.revision };
        },
        remove() { this.removed = true; },
    };
}

function run(script, cards) {
    const requests = [];
    const alerts = [];
    const byId = Object.fromEntries(cards.map(c => [c.id, c]));
    const pane = { querySelectorAll() { return cards.filter(c => c.id.startsWith('set_')); } };
    const context = {
        document: { getElementById(id) { return id === 'rxText' ? pane : (byId[id] || null); } },
        jQuery(selector) { return { remove() { const el = byId[selector.slice(1)]; if (el) el.remove(); } }; },
        afterRxChecks: { beginRemoval: () => () => {} },
        CarlosAjax: { request(url, options) { requests.push({url, options}); } },
        ctx: '/carlos',
        jsMsg: { removeRefused: 'Removal failed' },
        alert: message => alerts.push(message),
        selectedReRxIDs: [],
        updateReRxStageConfirmBoxVisibility() {},
        String,
    };
    context.window = context;
    const deleteHelper = slice('    function deletePrescribe(', '    function useFav2(');
    const removeHelper = slice('    function removeReRxDrugId(', '    function updateReRxStatusForPrescribedDrug(');
    vm.runInNewContext(`${deleteHelper}\n${removeHelper}\n${helpers}\n${script}`, context);
    return { requests, alerts, context };
}

test('card X waits for deletion success before hiding the card and unchecking ReRx', () => {
    const staged = card('set_734512', '4242');
    const checkbox = { id: 'reRxCheckBox_4242', checked: true };
    const { requests } = run('removePrescribingDrug(document.getElementById("set_734512"), 4242);', [staged, checkbox]);
    assert.equal(requests.length, 1);
    assert.match(requests[0].options.parameters, /^randomId=734512&/);
    assert.equal(new URLSearchParams(requests[0].options.parameters).get('draftRevision'), 'draft-set_734512');
    assert.equal(staged.removed, false);
    assert.equal(checkbox.checked, true);
    requests[0].options.onSuccess();
    assert.equal(staged.removed, true);
    assert.equal(checkbox.checked, false);
});

test('a refused card deletion stays visible and can be retried', () => {
    const staged = card('set_900001', '0');
    const { requests, alerts, context } = run('removePrescribingDrug(document.getElementById("set_900001"), 0);', [staged]);
    requests[0].options.onFailure({status: 409});
    assert.equal(staged.removed, false);
    assert.deepEqual(alerts, ['Removal failed']);
    context.removePrescribingDrug(staged, 0);
    requests[1].options.onSuccess();
    assert.equal(staged.removed, true);
});

for (const revision of [null, '']) {
    test(`card X visibly refuses a missing revision (${revision}) without changing its ReRx selection`, () => {
        const staged = card('set_900001', '4242', revision);
        const checkbox = { id: 'reRxCheckBox_4242', checked: true };
        const { requests, alerts } = run('removePrescribingDrug(document.getElementById("set_900001"), 4242);',
            [staged, checkbox]);
        assert.equal(requests.length, 0);
        assert.equal(staged.removed, false);
        assert.equal(checkbox.checked, true);
        assert.deepEqual(alerts, ['Removal failed']);
    });
}

test('card X sends the rendered revision unchanged and preserves card and ReRx on a stale conflict', () => {
    const staged = card('set_42', '4242', 'old draft+&=revision');
    const checkbox = { id: 'reRxCheckBox_4242', checked: true };
    const { requests, alerts } = run('removePrescribingDrug(document.getElementById("set_42"), 4242);',
        [staged, checkbox]);
    const body = new URLSearchParams(requests[0].options.parameters);
    assert.equal(body.get('randomId'), '42');
    assert.equal(body.get('draftRevision'), 'old draft+&=revision');
    requests[0].options.onFailure({status: 409});
    assert.equal(staged.removed, false);
    assert.equal(checkbox.checked, true);
    assert.deepEqual(alerts, ['Removal failed']);
});

for (const change of ['replacement element', 'refreshed revision', 'missing element']) {
    test(`a delayed deletion success preserves newer display and ReRx after ${change}`, () => {
        const staged = card('set_42', '4242', 'original-revision');
        const replacement = card('set_42', '4242', 'replacement-revision');
        const checkbox = {id: 'reRxCheckBox_4242', checked: true};
        const {requests, context} = run('removePrescribingDrug(document.getElementById("set_42"), 4242);',
            [staged, checkbox]);
        if (change === 'refreshed revision') staged.revision = 'replacement-revision';
        else {
            const lookup = context.document.getElementById;
            context.document.getElementById = id => id === 'set_42'
                ? (change === 'replacement element' ? replacement : null) : lookup(id);
        }
        requests[0].options.onSuccess();
        assert.equal(staged.removed, false);
        assert.equal(replacement.removed, false);
        assert.equal(checkbox.checked, true);
    });
}

test('unticking ReRx waits for success before removing every card for the source', () => {
    const other = card('set_111', '77');
    const target = card('set_222', '4242');
    const duplicate = card('set_333', '4242');
    const { requests } = run('removeDrugFromReRxList(4242);', [other, target, duplicate]);
    assert.equal(target.removed, false);
    assert.match(requests[0].url, /\/rx\/writeScriptRemoveFromReRxList$/);
    assert.match(requests[0].options.parameters, /^reRxDrugId=4242(?:&|$)/);
    requests[0].options.onSuccess();
    assert.equal(target.removed, true);
    assert.equal(duplicate.removed, true);
    assert.equal(other.removed, false);
});

for (const status of [403, 409]) {
    test(`a ReRx removal refused with ${status} restores its checkbox and retains the card`, () => {
        const staged = card('set_222', '4242');
        const checkbox = { id: 'reRxCheckBox_4242', checked: false };
        const { requests, alerts } = run('removeDrugFromReRxList(4242);', [staged, checkbox]);
        requests[0].options.onFailure({status});
        assert.equal(staged.removed, false);
        assert.equal(checkbox.checked, true);
        assert.deepEqual(alerts, ['Removal failed']);
    });
}

test('archive-on-close mechanism is gone (#3871)', () => {
    assert.ok(!jsp.includes('deleteOnCloseRxBox'));
    assert.ok(!jsp.includes('DeleteRxOnCloseRxBox'));
});

test('staged cards carry an encoded data-drug-ref-id (#3872)', () => {
    assert.match(prescribe, /<fieldset[^>]*id="set_\$\{carlos:forHtmlAttribute\(rand\)\}"[\s\S]*?data-drug-ref-id="\$\{carlos:forHtmlAttribute\(card\.drugReferenceId\)\}"/);
});


test('card X resolves its fieldset explicitly without named-window globals', () => {
    assert.match(prescribe, /data-on-click="rx-card\.remove"/);
    assert.match(prescribeCardsJs, /'rx-card\.remove':[\s\S]*?window\.removePrescribingDrug\(control\.closest\('fieldset'\),\s*Number\(control\.dataset\.drugRefId \|\| '0'\)\);/);
});

test('declining a discontinued drug keeps the card until removal succeeds and skips focus', () => {
    const staged = card('set_901', '4242');
    const checkbox = { id: 'reRxCheckBox_4242', checked: true };
    const { requests, alerts, context } = run('', [staged, checkbox]);
    const start = prescribeCardsJs.indexOf('        var keepStagedRx = true;');
    const end = prescribeCardsJs.indexOf('\n    }', start);
    const script = prescribeCardsJs.slice(start, end);
    context.info = {
        rowId: '901',
        discontinuedLatest: true,
        archivedReason: 'adverse reaction',
        archivedDate: '2026-01-01',
        priceQuantity: '30',
        drugReferenceId: 4242,
        carriedDirections: false,
        customDrug: false,
        lastInBatch: true,
    };
    context.rowId = '901';
    context.confirm = () => false;
    vm.runInNewContext(script, context);
    assert.equal(requests.length, 1);
    assert.match(requests[0].options.parameters, /^randomId=901&/);
    assert.equal(staged.removed, false);
    requests[0].options.onFailure({ status: 409 });
    assert.equal(staged.removed, false);
    assert.deepEqual(alerts, ['Removal failed']);
    requests[0].options.onSuccess();
    assert.equal(staged.removed, true);
    assert.equal(checkbox.checked, false);
});

test('discontinued confirmation encodes stored reason and date as JavaScript data', () => {
    assert.match(prescribe, /data-card-init="\$\{carlos:forHtmlAttribute\(card\.initJson\)\}"/);
    assert.match(prescribeCardsJs, /info\.archivedDate/);
    assert.match(prescribeCardsJs, /info\.archivedReason/);
    assert.doesNotMatch(prescribe, /<%=\s*(?:archivedReason|archivedDate)\s*%>/);
});


for (const helper of ['updateQty', 'parseIntr']) {
    test(`${helper} ignores a response after its staged card was removed`, () => {
        let request;
        let present = true;
        let touchedMissingField = false;
        const card = {setAttribute() {}, removeAttribute() {}};
        const context = {
            ctx: '/carlos',
            crypto: require('node:crypto').webcrypto,
            CarlosAjax: { request(url, options) { request = options; } },
            document: { getElementById(id) {
                if (id === 'set_901') return present ? card : null;
                if (present && id === 'draftRevision_901') return {value: 'current-revision'};
                if (present && id === 'calculationAck_901') return {value: '0'};
                if (present && id === 'rxCalculationStatus_901') return {dataset: {}};
                if (present && id === 'rxCalculationRetry_901') return {};
                touchedMissingField = true;
                throw new Error('removed card fields must not be read');
            } },
        };
        Object.assign(context, RxSigCard.create(context));
        context[helper]({id: helper === 'updateQty' ? 'quantity_901' : 'instructions_901', value: '30'});
        present = false;
        assert.doesNotThrow(() => request.onSuccess({responseText: '{"policyViolations":["retired card"]}'}));
        assert.equal(touchedMissingField, false);
    });
}

test('complete reset keeps cards and ReRx selection until the server accepts it', () => {
    const requests = [];
    const alerts = [];
    const pane = { textContent: 'staged prescription' };
    const checkbox = { checked: true };
    let focused = false;
    const context = {
        ctx: '/carlos', selectedReRxIDs: [42],
        afterRxChecks: { beginRemoval: () => () => {} },
        document: {
            getElementById(id) { return id === 'rxText' ? pane : { focus() { focused = true; } }; },
            querySelectorAll() { return [checkbox]; },
        },
        CarlosAjax: { request(url, options) { requests.push({ url, options }); } },
        renderRxStage() {}, updateReRxStageConfirmBoxVisibility() {},
        reportRefusedRemoval() { alerts.push('refused'); },
    };
    context.window = context;
    context.jQuery = () => ({ prop() { checkbox.checked = false; } });
    vm.runInNewContext(slice('    function clearStashDisplay(', '    function iterateStash('), context);
    context.resetStash();
    assert.equal(requests.length, 1);
    assert.equal(pane.textContent, 'staged prescription');
    assert.equal(checkbox.checked, true);
    requests[0].options.onFailure();
    assert.equal(pane.textContent, 'staged prescription');
    assert.equal(checkbox.checked, true);
    assert.deepEqual(alerts, ['refused']);
    context.resetStash();
    requests[1].options.onSuccess();
    assert.equal(pane.textContent, '');
    assert.equal(checkbox.checked, false);
    assert.equal(context.selectedReRxIDs.length, 0);
    assert.equal(focused, true);
});

function modalElementFixture() {
    const listeners = new Map();
    const element = {
        showing: true,
        classList: { contains(name) { return name === 'show' && element.showing; } },
        addEventListener(name, handler, options) {
            if (!listeners.has(name)) listeners.set(name, []);
            listeners.get(name).push({ handler, once: options && options.once });
        },
        removeEventListener(name, handler) {
            listeners.set(name, (listeners.get(name) || []).filter(entry => entry.handler !== handler));
        },
        emit(name) {
            for (const entry of [...(listeners.get(name) || [])]) {
                if (entry.once) element.removeEventListener(name, entry.handler);
                entry.handler();
            }
        },
        listenerCount(name) { return (listeners.get(name) || []).length; },
    };
    return element;
}

const printJsp = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp'), 'utf8');
const printJs = fs.readFileSync(path.join(root, 'src/main/webapp/js/rx/viewScript.js'), 'utf8');
const resetStart = printJs.indexOf('    function resetStash(');
const printReset = printJs.slice(resetStart, printJs.indexOf('\n    function printHalfLetter(', resetStart));
for (const result of ['success', 'refused', 'redirected', 'network failure']) {
    test(`preview reset preserves cards and modal until acknowledgement: ${result}`, async () => {
        let resolve;
        let reject;
        let cleared = 0;
        let hidden = 0;
        let cancelled = 0;
        const alerts = [];
        const context = {
            ctx: '/carlos', viewScriptDemographicNo: '42', msgs: { msgRemoveRefused: 'refused' },
            cancelPendingFax() { cancelled++; }, getCsrfToken() { return 'token'; },
            fetch() { return new Promise((ok, fail) => { resolve = ok; reject = fail; }); },
            parent: {
                clearStashDisplay() { cleared++; },
                document: { getElementById() { return modalElementFixture(); } },
                bootstrap: { Modal: { getInstance() { return { hide() { hidden++; } }; } } },
            },
            alert(message) { alerts.push(message); },
        };
        context.window = context;
        vm.runInNewContext(printReset, context);
        const pending = context.resetStash();
        assert.equal(cancelled, 1);
        assert.equal(cleared, 0);
        assert.equal(hidden, 0);
        if (result === 'network failure') reject(new Error('offline'));
        else resolve({ ok: result === 'success' || result === 'redirected', redirected: result === 'redirected' });
        assert.equal(await pending, result === 'success');
        assert.equal(cleared, result === 'success' ? 1 : 0);
        assert.equal(hidden, result === 'success' ? 1 : 0);
        assert.equal(alerts.length, result === 'success' ? 0 : 1);
    });
}

test('save and reset flows do not send a second unordered ReRx clear request', () => {
    assert.doesNotMatch(searchDrugJs, /resetReRxDrugList|parameterValue=clearReRxDrugList/);
    assert.doesNotMatch(jsp, /resetReRxDrugList|parameterValue=clearReRxDrugList/);
    assert.doesNotMatch(printJsp, /resetReRxDrugList|parameterValue=clearReRxDrugList/);
    assert.doesNotMatch(printJs, /resetReRxDrugList|parameterValue=clearReRxDrugList/);
    assert.match(printJs, /'rx-view\.new-rx':\s*function\s*\(\)\s*\{\s*resetStash\(\);/);
});

for (const bootstrapLocation of ['iframe', 'unavailable']) {
    test(`acknowledged preview reset remains successful when modal API is ${bootstrapLocation}`, async () => {
        let cleared = 0;
        let hidden = 0;
        const alerts = [];
        const context = {
            ctx: '/carlos', viewScriptDemographicNo: '42', msgs: { msgRemoveRefused: 'refused' },
            cancelPendingFax() {}, getCsrfToken() { return 'token'; },
            fetch() { return Promise.resolve({ ok: true }); },
            parent: {
                clearStashDisplay() { cleared++; },
                document: { getElementById() { return modalElementFixture(); } },
            },
            alert(message) { alerts.push(message); },
        };
        if (bootstrapLocation === 'iframe') {
            context.bootstrap = { Modal: { getInstance() { return { hide() { hidden++; } }; } } };
        }
        context.window = context;
        vm.runInNewContext(printReset, context);
        assert.equal(await context.resetStash(), true);
        assert.equal(cleared, 1);
        assert.equal(hidden, bootstrapLocation === 'iframe' ? 1 : 0);
        assert.equal(alerts.length, 0);
    });
}

for (const phase of ['opening', 'shown', 'already dismissed']) {
    test(`successful reset closes a ${phase} preview without retaining a close listener`, async () => {
        const element = modalElementFixture();
        element.showing = phase !== 'already dismissed';
        let transitioning = phase === 'opening';
        let hidden = 0;
        const modal = {
            hide() {
                // Bootstrap ignores hide during show transitions and after dismissal.
                if (transitioning || !element.showing) return;
                element.showing = false;
                hidden++;
                element.emit('hidden.bs.modal');
            },
        };
        const context = {
            ctx: '/carlos', viewScriptDemographicNo: '42', msgs: { msgRemoveRefused: 'refused' },
            cancelPendingFax() {}, getCsrfToken() { return 'token'; },
            fetch() { return Promise.resolve({ ok: true }); },
            parent: {
                clearStashDisplay() {},
                document: { getElementById() { return element; } },
                bootstrap: { Modal: { getInstance() { return modal; } } },
            },
            alert() { assert.fail('successful reset must not report refusal'); },
        };
        context.window = context;
        vm.runInNewContext(printReset, context);
        assert.equal(await context.resetStash(), true);
        if (phase === 'opening') {
            assert.equal(hidden, 0);
            transitioning = false;
            element.emit('shown.bs.modal');
        }
        assert.equal(hidden, phase === 'already dismissed' ? 0 : 1);
        assert.equal(element.listenerCount('shown.bs.modal'), 0);
        assert.equal(element.listenerCount('hidden.bs.modal'), 0);
        // A later prescription opened in the same modal must not inherit this reset.
        element.showing = true;
        element.emit('shown.bs.modal');
        assert.equal(element.showing, true);
    });
}

for (const [move, direction] of [['moveDrugDown', 'down'], ['moveDrugUp', 'up']]) {
    test(`${move} shows the new order and leaves the staged cards alone`, () => {
        const requests = [];
        let refreshed = 0;
        const refused = [];
        const context = {
            ctx: '/carlos',
            CarlosAjax: { request(url, options) { requests.push({ url, options }); } },
            refreshDrugProfile() { refreshed++; },
            reportRefusedRequest(response) { refused.push(response); },
            resetStash() { assert.fail('the staged prescriptions are not part of the saved list'); },
        };
        context.window = context;
        vm.runInNewContext(slice('    function moveDrug(', '    function showPreviousPrints('), context);
        context[move](41, 42, 7);
        assert.equal(requests[0].url, '/carlos/rx/reorderDrug');
        assert.deepEqual({ ...requests[0].options.parameters },
            { direction, drugId: 41, swapDrugId: 42, demographicNo: 7 });
        const unexpected = { status: 200, responseText: '<html>Login</html>' };
        requests[0].options.onSuccess(unexpected);
        assert.deepEqual(refused, [unexpected]);
        assert.equal(refreshed, 0);
        requests[0].options.onSuccess({ status: 200, responseText: 'ok\n' });
        assert.equal(refreshed, 1);
    });
}
