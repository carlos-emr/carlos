/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const web = path.join(__dirname, '../src/main/webapp');
const gate = fs.readFileSync(path.join(web, 'share/javascript/rx-save-checks.js'), 'utf8');
const searchJsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/carlosrx/SearchDrug.jsp'), 'utf8');
const page = require('./lib/read-rx-card-page')(path.join(web, 'WEB-INF/jsp/carlosrx/SearchDrug.jsp'), 'utf8');
const js = fs.readFileSync(path.join(web, 'js/carlosrx/searchDrug.js'), 'utf8');
const legacyJs = fs.readFileSync(path.join(web, 'js/rx/searchDrug.js'), 'utf8');
const printProfile = js.slice(js.indexOf('function stagedRenewals('), js.indexOf('function changeLt('));
const sliceBetween = (src, a, b) => {
    const start = src.indexOf(a);
    const end = src.indexOf(b, start + 1);
    assert.ok(start >= 0 && end > start, `missing slice ${a}..${b}`);
    return src.slice(start, end);
};

function favoriteEditor() {
    const requests = [], notices = [], lists = [];
    const fields = {
        set_42: {querySelector: () => null}, draftRevision_42: {value: 'reviewed'},
        calculationAck_42: {value: '2'}, nosubs_42: {checked: true}, refillQuantity_17: {value: '45'}
    };
    const editor = {
        ctx: '/clinic', URLSearchParams, jsMsg: {favoriteRefreshFailed: 'refresh failed'},
        prompt: () => 'Daily', alert: message => notices.push(message),
        document: {
            getElementById: id => fields[id],
            querySelector: selector => selector === '.rx-favorites' && {replaceWith: list => lists.push(list)}
        },
        DOMParser: class {
            parseFromString(html) { return {querySelector: selector => selector === '.rx-favorites' && html}; }
        },
        CarlosAjax: {request(url, options) { requests.push({url, ...options}); }},
        reportRefusedRequest: () => notices.push('refused')
    };
    editor.window = editor;
    vm.runInNewContext(sliceBetween(js, 'var favoriteRefresh', 'function setSearchedDrug('), editor);
    return {editor, fields, requests, notices, lists, add: () => editor.addFav('42', 'Synthetic drug')};
}

test('favourites use the displayed substitution choice and refresh only the list without losing draft edits', () => {
    const {fields, requests, lists, add} = favoriteEditor();
    for (const checked of [true, false]) {
        fields.nosubs_42.checked = checked;
        add();
        const save = requests.shift();
        assert.equal(save.url, '/clinic/carlosrx/addFavorite');
        assert.deepEqual(Object.fromEntries(new URLSearchParams(save.parameters)), {
            randomId: '42', favoriteName: 'Daily',
            favoriteNoSubstitutions: String(checked), draftRevision: 'reviewed', calculationAck: '2'
        });
        save.onSuccess();
        save.onComplete();
        const refresh = requests.shift();
        assert.equal(refresh.url, '/clinic/carlosrx/ViewSideLinksEditFavorites2');
        refresh.onSuccess({responseText: 'updated'});
        assert.equal(fields.refillQuantity_17.value, '45');
    }
    assert.deepEqual(lists, ['updated', 'updated']);
});

test('a favourite uses the reviewed dosage form and stops if it changes during calculations', () => {
    const {fields, editor, requests, notices, add} = favoriteEditor();
    const form = {value: 'capsule'};
    const card = fields.set_42;
    card.querySelector = selector => selector === 'select[name^="drugForm_"]' ? form : null;
    add();
    const post = requests.shift();
    assert.equal(new URLSearchParams(post.parameters).get('favoriteDrugForm'), 'capsule');
    post.onComplete();
    let resume;
    editor.window.setTimeout = callback => { resume = callback; };
    card._rxCalculationPending = true;
    add();
    form.value = 'tablet';
    card._rxCalculationPending = false;
    resume();
    assert.deepEqual(notices, ['refused']);
    assert.equal(requests.length, 0);
});

test('a limited use code updates the staged instructions before they can become a favourite', () => {
    for (const source of [page, require('./lib/read-rx-card-page')(path.join(web, 'WEB-INF/jsp/rx/SearchDrug3.jsp'), 'utf8')]) {
        const field = {value: '1 tab PO BID x 14 days', removeAttribute() {}};
        const card = {_rxCalculationPending: true};
        const fields = {
            set_42: card, instructions_42: field, quantity_42: {value: '14'},
            draftRevision_42: {value: 'draft'}, calculationAck_42: {value: '0'}
        };
        const requests = [];
        const scope = {
            ctx: '/clinic', document: {getElementById: id => fields[id]},
            CarlosAjax: {request(url, options) { requests.push({url, ...options}); }},
            parseIntr() { assert.fail('LU codes must not reparse directions'); }
        };
        vm.runInNewContext(source.slice(source.indexOf('function updateProperty('), source.indexOf('function checkPickupField('))
            + source.slice(source.indexOf('function addLuCode('), source.indexOf('function getRenalDosingInformation(')), scope);
        scope.addLuCode('instructions_42', '123');
        assert.equal(requests.length, 0);
        // The partial dispense finishes before the queued annotation is sent.
        card._rxCalculationPending = false;
        card._rxObservedSequence = 1;
        card._rxPendingPropertyEdits.instructions_42();
        assert.equal(requests.length, 1);
        const request = requests[0];
        assert.ok(request.url.endsWith('/writeScriptUpdateProperty'));
        assert.equal(request.synchronous, true);
        const body = new URLSearchParams(request.parameters);
        assert.equal(body.get('elementId'), 'instructions_42');
        assert.equal(body.get('propertyValue'), '1 tab PO BID x 14 days LU Code: 123');
        assert.equal(body.get('draftRevision'), 'draft');
        assert.equal(body.get('calculationAck'), '1');
        request.onSuccess({responseJSON: {calculationSequence: 2}});
        assert.equal(fields.calculationAck_42.value, '2');
        assert.equal(fields.quantity_42.value, '14');
    }
});

test('a late or failed favourite refresh leaves the newest list and draft in place', () => {
    const {add, requests, lists, notices} = favoriteEditor();
    function save() {
        add();
        const post = requests.shift();
        post.onSuccess();
        post.onComplete();
        return requests.shift();
    }
    const first = save();
    save().onSuccess({responseText: 'newest'});
    first.onSuccess({responseText: 'stale'});
    save().onFailure();
    save().onSuccess({responseText: ''});
    assert.deepEqual(lists, ['newest']);
    assert.deepEqual(notices, ['refresh failed', 'refresh failed']);
});

function startSave({settled = false, confirmSelection} = {}) {
    const notice = {dataset: {}};
    const pharmacy = {value: 'one'};
    const fields = [
        {id: 'instructions_1', name: 'instructions_1', value: 'once daily'},
        {id: 'siInput_1', value: ''},
        {id: 'minimum_1', value: '1'},
        {id: 'longTermY_1', checked: false}
    ];
    const check = {dataset: {checkStatus: settled ? 'checked' : 'pending'}};
    let blur;
    const form = {
        ownerDocument: {
            getElementById: id => id === 'Calcs' ? pharmacy : null,
            defaultView: {addEventListener(name, listener) { if (name === 'blur') blur = listener; }}
        },
        querySelector: () => check,
        querySelectorAll(selector) {
            if (selector === '[data-check-status="pending"]') {
                return check.dataset.checkStatus === 'pending' ? [check] : [];
            }
            if (selector === '[data-rx-allergy]') return [];
            if (selector.includes('textarea')) return fields.filter(field => !field.name);
            if (selector === '[data-check-status]' || selector.includes('interactingDrugErrorMsg')) return [check];
            throw new Error(selector);
        },
        contains: node => node === check
    };
    let onChange, timeout, saves = 0, refreshes = 0;
    const context = {
        window: {},
        URLSearchParams,
        FormData: class {
            constructor() { return fields.filter(field => field.name).map(field => [field.name, field.value]); }
        },
        MutationObserver: class {
            constructor(callback) { onChange = callback; }
            observe() {}
            disconnect() { onChange = null; }
        },
        setTimeout(callback) { timeout = callback; },
        clearTimeout() { timeout = null; }
    };
    vm.runInNewContext(gate, context);
    const afterChecks = context.window.RxSaveChecks.create(form, notice, () => {
        refreshes++;
        check.dataset.checkStatus = 'pending';
    });
    const save = () => afterChecks(() => saves++, confirmSelection);
    save();
    return {
        notice, fields, pharmacy, save, change: afterChecks.change, saves: () => saves, expire: () => timeout(),
        blur: () => blur(), refreshes: () => refreshes,
        finish(warning = false) {
            check.dataset.checkStatus = 'checked';
            check.dataset.hasWarnings = String(warning);
            check.textContent = warning ? 'interaction' : '';
            onChange?.([{target: check, oldValue: 'pending'}]);
        }
    };
}

test('Save rechecks settled interaction results after a preference change or a temporary failure', () => {
    const {create} = require('../src/main/webapp/share/javascript/rx-save-checks.js');
    for (const [checkStatus, status, text, warnings] of [
        ...['off', 'unavailable', 'too_many_codes', 'checked'].map(previous => [previous, 'checked', 'new interaction', 'true']),
        ['checked', 'off', 'Interaction warnings are off', 'false'],
        ['checked', 'checked', 'High severity only', 'false']
    ]) {
        const notice = {dataset: {}};
        const message = {dataset: {checkStatus}, textContent: 'previous status'};
        const form = {
            ownerDocument: {getElementById: () => null},
            querySelector: () => message,
            querySelectorAll: selector => selector.includes('interactingDrugErrorMsg') ? [message] : []
        };
        const gate = create(form, notice, () => {
            message.textContent = text;
            message.dataset = {checkStatus: status, hasWarnings: warnings,
                interactionLevel: status === 'off' ? '4' : text === 'High severity only' ? '3' : '1'};
        });
        let saves = 0;
        gate(() => saves++);
        assert.equal(saves, 0, checkStatus);
        assert.equal(notice.dataset.state, 'review');
        gate(() => saves++);
        assert.equal(saves, 1, 'the same warning has already been reviewed');
    }
});

test('save requires fresh consent for edits made during checks, including unposted clinical fields', () => {
    for (const edit of [
        s => { s.fields[0].value = 'twice daily'; },
        s => { s.fields[1].value = 'unfinished'; },
        s => { s.fields[2].value = '2'; },
        s => { s.fields[3].checked = true; },
        s => { s.pharmacy.value = 'two'; }
    ]) {
        const state = startSave();
        edit(state);
        state.finish();
        assert.equal(state.saves(), 0);
        assert.equal(state.notice.dataset.state, 'changed');
    }
});

test('timeout confirmation does not carry over to an edited special instruction', () => {
    const state = startSave();
    state.expire();
    state.fields[1].value = 'unfinished';
    state.save();
    assert.equal(state.saves(), 0);
    assert.equal(state.notice.dataset.state, 'waiting');
    state.finish(true);
    assert.equal(state.saves(), 0);
    assert.equal(state.notice.dataset.state, 'review');
});

test('leaving the tab during checks cancels the save and any pending timeout confirmation', () => {
    for (const when of ['waiting', 'timeout']) {
        for (const settled of [false, true]) {
            const state = startSave({settled: true});
            if (when === 'timeout') state.expire();
            state.blur();
            if (settled) state.finish();
            assert.equal(state.saves(), 0);
            state.save();
            assert.equal(state.saves(), 0, 'switching tabs could have changed allergies');
            assert.equal(state.refreshes(), 2, 'do not accept an answer to a pre-blur request');
            assert.equal(state.notice.dataset.state, 'waiting');
        }
    }
});

test('legacy Save requires a fresh check after leaving during unstaged renewal removal', () => {
    const requests = [];
    const context = {
        document: {getElementById: () => null},
        selectedReRxIDs: [12], confirm: () => true, buildConfirmationMessage: String,
        removeReRxDrugId(id, success) { requests.push(success); },
        getReRxCheckboxByUiRefId: () => null, updateReRxStageConfirmBoxVisibility() {}
    };
    context.window = context;
    vm.runInNewContext(sliceBetween(legacyJs, 'function cancelAndClearSelection(', 'function stageSelectedReRxMedications(') +
        sliceBetween(legacyJs, 'function showUnstagedReRxConfirmation(', 'function reopenRxPage('), context);
    const state = startSave({confirmSelection: context.showUnstagedReRxConfirmation});
    state.finish();
    assert.equal(requests.length, 1);
    assert.equal(state.saves(), 0);
    state.blur();
    requests.shift()();
    assert.equal(state.saves(), 0, 'a late response must not save in the background');
    assert.equal(state.notice.dataset.state, 'review');
    state.save();
    assert.equal(state.refreshes(), 2);
    state.finish();
    assert.equal(state.saves(), 1);
});

test('retrying a timed-out save still waits for a terminal result', () => {
    for (const warning of [true, false]) {
        const state = startSave();
        state.expire();
        state.save();
        assert.equal(state.saves(), 0);
        assert.equal(state.notice.dataset.state, 'waiting');
        state.finish(warning);
        assert.equal(state.saves(), warning ? 0 : 1);
        if (warning) assert.equal(state.notice.dataset.state, 'review');
    }
});

test('a late warning needs review before a fresh save and a late clear never submits by itself', () => {
    for (const warning of [false, true]) {
        const state = startSave({settled: true});
        state.expire();
        assert.equal(state.notice.dataset.state, 'timeout');
        state.finish(warning);
        assert.equal(state.saves(), 0);
        if (warning) {
            assert.equal(state.notice.dataset.state, 'review');
            state.save();
            assert.equal(state.saves(), 0);
            assert.equal(state.notice.dataset.state, 'review');
        }
        state.save();
        assert.equal(state.notice.dataset.state, 'waiting');
        assert.equal(state.refreshes(), 2);
        state.finish(warning);
        assert.equal(state.saves(), 1);
    }
});

test('late results cannot be reused after an edit or switching tabs', () => {
    for (const invalidate of [
        state => { state.fields[1].value = 'changed after the response'; },
        state => state.blur()
    ]) {
        const state = startSave({settled: true});
        state.expire();
        state.finish();
        invalidate(state);
        state.save();
        assert.equal(state.saves(), 0);
        assert.equal(state.notice.dataset.state, 'waiting');
    }
});

test('a clear result resumes the unchanged save once, while a late warning requires review', () => {
    const clear = startSave();
    clear.save();
    clear.finish();
    assert.equal(clear.saves(), 1);
    const warning = startSave();
    warning.finish(true);
    assert.equal(warning.saves(), 0);
    assert.equal(warning.notice.dataset.state, 'review');
});

test('strict medication term checks every card and rejects an unset term before a valid one', () => {
    const visited = [];
    const context = {
        document: {querySelectorAll: () => [{id: 'set_1'}, {id: 'set_2'}]},
        isMedTermChecked(id) { visited.push(id); return id === '2'; },
        alert() {}, jsMsg: {}
    };
    context.window = context;
    vm.runInNewContext(sliceBetween(js, 'function checkMedTerm(', 'function medTermCheckOne('), context);
    assert.equal(context.checkMedTerm(), false);
    assert.deepEqual(visited, ['1', '2']);
    context.isMedTermChecked = () => true;
    assert.equal(context.checkMedTerm(), true);
});

test('selecting long term from repeats clears a previously selected short term', () => {
    const checked = {'#shortTerm_1': true};
    const context = {
        config: {selectLongTermWhenRepeat: true},
        jQuery: selector => ({
            val: () => '2',
            prop(name, value) { assert.equal(name, 'checked'); checked[selector] = value; }
        })
    };
    context.window = context;
    vm.runInNewContext(sliceBetween(js, 'function updateShortTerm(', 'window.confirmDraftNavigation ='), context);
    context.updateLongTerm('1');
    assert.equal(checked['#longTermY_1'], true);
    assert.equal(checked['#shortTerm_1'], false);
});

test('skipping unstaged renewals cannot remove a draft or defer Save until a later edit', () => {
    const box = {id: 'reRxCheckBox_12', checked: true};
    const calls = [];
    const context = {
        document: {querySelectorAll: () => [box], getElementById: () => null},
        selectedReRxIDs: new Set(),
        confirm: () => true, buildConfirmationMessage: String,
        CarlosAjax: {request: () => assert.fail('unstaged selections must not mutate the server stash')}
    };
    const selections = sliceBetween(js, 'function setRenewalChecked(', 'function rePrescribeMulti(');
    const confirmSave = sliceBetween(js, 'function showUnstagedReRxConfirmation(', 'function reopenRxPage(');
    context.window = context;
    vm.runInNewContext(selections + confirmSave, context);
    context.updateReRxStatusForPrescribedDrug(box, 12);
    let instructions = 'daily';
    context.showUnstagedReRxConfirmation(() => calls.push(instructions));
    instructions = 'twice daily';
    assert.deepEqual(calls, ['daily']);
    assert.equal(box.checked, false);
    assert.equal(context.selectedReRxIDs.size, 0);
});

test('unstaged renewals survive profile filters for printing and stage as one explicit batch', () => {
    const selectedReRxIDs = new Set([12, 99]);
    const staged = [];
    let url;
    const context = {
        document: {querySelectorAll: () => [{dataset: {drugRefId: '31'}}], getElementById: () => null},
        ctx: '/clinic', demoNo: '1', selectedReRxIDs,
        popupWindow(height, width, target) { url = target; },
        rePrescribeMulti(ids) { staged.push(...ids); }
    };
    context.window = context;
    vm.runInNewContext(printProfile + sliceBetween(js, 'function updateReRxStageConfirmBoxVisibility(', 'function rePrescribeMulti('), context);
    context.printDrugProfile();
    assert.equal(url, '/clinic/carlosrx/ViewPrintDrugProfile2?ids=12,99,31');
    context.stageSelectedReRxMedications();
    assert.deepEqual(staged, [12, 99]);
    assert.equal(selectedReRxIDs.size, 2, 'a request alone does not confirm staging');
});

test('bulk staging removes only rendered renewals from the skip prompt and restores profile checks', () => {
    const selectedReRxIDs = new Set([12, 99]);
    const cards = [12, 31, 0].map(id => ({dataset: {drugRefId: String(id)}}));
    const boxes = [12, 31, 99, 40].map(id => ({id: 'reRxCheckBox_' + id}));
    const context = {
        selectedReRxIDs, rxInteractionCheck: {schedule() {}}, countStagedMedications: () => cards.length,
        document: {
            querySelectorAll: selector => selector.startsWith('#rxText') ? cards : boxes,
            getElementById: id => id === 'rxStageCount' ? {} : null
        }
    };
    vm.runInNewContext(printProfile + sliceBetween(js, 'function syncRenewals(', 'function rePrescribeMulti(')
        + sliceBetween(js, 'function updateCurrentInteractions(', 'function toDrugSearchItem('), context);
    context.updateCurrentInteractions();
    assert.deepEqual([...selectedReRxIDs], [99]);
    assert.deepEqual(boxes.map(box => box.checked), [true, true, true, false]);
    cards.shift();
    context.updateCurrentInteractions();
    assert.equal(boxes[0].checked, false);
    assert.match(js, /if \(!loading\) \{\s*syncRenewals\(\);\s*\}/);
});

test('long-term changes block a pending Save, refresh interactions and retire a pending renewal only on confirmed replacement', () => {
    for (const [conflict, imported] of [[false, false], [false, true], [true, false], [true, true]]) {
        const state = startSave();
        const selectedReRxIDs = new Set([40, 50]);
        let request, checks = 0;
        const context = {
            ctx: '', ds: {}, confirm: () => true, selectedReRxIDs, changeDraft: state.change,
            CarlosAjax: {request(url, options) { request = options; }},
            refreshDrugProfile() {}, updateCurrentInteractions() { checks++; },
            jsMsg: {longTermConflict: 'conflict'}, alert: message => assert.equal(message, 'conflict'),
            checkboxRevertStatus() {}
        };
        context.window = context;
        vm.runInNewContext(sliceBetween(js, 'function changeLt(', 'function checkboxRevertStatus(')
            + sliceBetween(js, 'function changeProfile(', 'function delete2('), context);
        context.changeLt({checked: true, dataset: {version: 'v1', imported: String(imported)}}, '40');
        state.finish();
        assert.equal(state.saves(), 0, 'the previous answer no longer describes the current drug list');
        state.save();
        assert.equal(state.notice.dataset.state, 'changed');
        if (conflict) request.onFailure({status: 409});
        else request.onSuccess({responseText: '{"success":true}'});
        request.onComplete();
        assert.deepEqual([...selectedReRxIDs], conflict || imported ? [40, 50] : [50]);
        assert.equal(checks, 1);
        state.save();
        assert.equal(state.notice.dataset.state, 'waiting');
        state.finish();
        assert.equal(state.saves(), 1);
    }
});

test('only a confirmed deletion or discontinuation withdraws that drug from pending renewals', () => {
    const selectedReRxIDs = new Set([12, 31, 99]);
    let request;
    const context = {
        ctx: '', demoNo: '1', jsMsg: {discontinueFailed: 'Discontinuation failed'}, selectedReRxIDs, confirm: () => true,
        changeDraft: (send, options) => send(options),
        alert: message => assert.equal(message, 'Discontinuation failed'),
        CarlosAjax: {request(url, options) { request = options; }},
        document: {getElementById: () => ({value: '99'})},
        reportRefusedDelete() {}, reportRefusedRequest() {}, refreshDrugProfile() {}, updateCurrentInteractions() {}
    };
    context.window = context;
    vm.runInNewContext(sliceBetween(js, 'function changeProfile(', 'function checkAllergy(')
        + sliceBetween(js, 'function discontinue2(', 'function rePrescribeLongTerm('), context);
    context.delete2({id: 'del_12'});
    request.onFailure();
    assert.deepEqual([...selectedReRxIDs], [12, 31, 99]);
    request.onSuccess();
    assert.deepEqual([...selectedReRxIDs], [31, 99]);
    context.discontinue2('31', 'reason', '', 'medication');
    request.onSuccess({responseText: '{"id":99}'});
    assert.deepEqual([...selectedReRxIDs], [31, 99]);
    request.onSuccess({responseText: '{"id":31}'});
    assert.deepEqual([...selectedReRxIDs], [99]);
    selectedReRxIDs.add(31);
    context.discontinue2('31', 'reason', '', 'medication');
    request.onFailure({status: 500, responseJSON: {error: 'RX_DISCONTINUE_FAILED'}});
    assert.deepEqual([...selectedReRxIDs], [99, 31]);
    context.discontinue2('31', 'reason', '', 'medication');
    request.onFailure({status: 409, responseJSON: {error: 'STALE_RX_DISCONTINUE'}});
    assert.deepEqual([...selectedReRxIDs], [99]);
});

test('a pending product status check holds Save until the result is displayed', () => {
    const source = sliceBetween(js, 'function checkIfInactive(', 'function discontinue(');
    for (const [answer, status] of [[null, 'checked'], ['2026-01-01', 'review'], ['invalid', 'review']]) {
        let request;
        const target = {dataset: {}, setAttribute() {}};
        const context = {document: {getElementById: () => target}, ctx: '', CarlosAjax: {request(url, options) { request = options; }}};
        context.window = context;
        vm.runInNewContext(source, context);
        context.checkIfInactive('1', '123');
        assert.equal(target.dataset.checkStatus, 'pending');
        request.onSuccess({responseText: JSON.stringify({checked: true, inactiveDate: answer})});
        assert.equal(target.dataset.checkStatus, status);
    }
});

test('a removal invalidates the original Save immediately and parallel edits hold the next Save', () => {
    const state = startSave();
    const requests = [];
    state.change(options => requests.push(options), {});
    state.change(options => requests.push(options), {});
    state.finish();
    assert.equal(state.notice.dataset.state, 'changed');
    requests[0].onComplete({status: 200});
    state.save();
    assert.equal(state.saves(), 0);
    requests[1].onComplete({status: 409});
    assert.equal(state.saves(), 0);
});

test('a late allergy response cannot overwrite a new card with the same ID', () => {
    const source = sliceBetween(js, 'function checkAllergy(', 'function checkIfInactive(');
    let table = {};
    const requests = [];
    const renders = [];
    const context = {
        document: {getElementById: () => table}, ctx: '', demoNo: '1',
        CarlosAllergyAlert: {render(doc, id, result) { renders.push(result); }},
        CarlosAjax: {request(url, options) { requests.push(options); }}
    };
    context.window = context;
    vm.runInNewContext(source, context);
    context.checkAllergy(7, 'original', '123');
    table = {};
    context.checkAllergy(7, '', '');
    requests[1].onSuccess({responseText: '{"unchecked":["example"]}'});
    requests[0].onSuccess({responseText: '{"unchecked":[]}'});
    requests[0].onFailure();
    assert.equal(renders.length, 3);
    assert.equal(renders.at(-1).unchecked[0], 'example');
});

test('Reset binds the displayed revisions and leaves newer cards visible on conflicts or late responses', () => {
    let request, cleared = 0, notices = 0;
    const cards = {inert: false};
    const fields = [{name: 'draftRevision_42', value: 'shown'}];
    const state = {
        ctx: '', URLSearchParams, selectedReRxIDs: new Set(), document: {querySelectorAll: () => fields, getElementById: name => name === 'rxText' ? cards : {name, value: '3'}},
        changeDraft: (send, options) => send(options),
        CarlosAjax: {request(url, options) { request = options; }},
        clearStashDisplay() { cleared++; },
        jsMsg: {reopenToContinue: 'reopen'}, showRxRecoveryNotice() { notices++; }
    };
    state.window = state;
    vm.runInNewContext(sliceBetween(js, 'function resetStash()', 'function iterateStash()'), state);
    state.resetStash();
    assert.equal(request.parameters, 'draftCount=1&draftRevision_42=shown&calculationAck_42=3');
    assert.equal(cards.inert, true);
    request.onFailure({status: 409});
    request.onComplete();
    assert.equal(cards.inert, false);
    state.resetStash();
    fields.push({name: 'draftRevision_99', value: 'new'});
    request.onSuccess();
    request.onComplete();
    assert.equal(cards.inert, false);
    assert.equal(cleared, 0);
    assert.equal(notices, 2);
    state.resetStash();
    request.onSuccess();
    request.onComplete();
    assert.equal(cards.inert, false);
    assert.equal(cleared, 1);
});

test('the initial stash renders before staging controls, favorites and long-term renewals run', () => {
    assert.match(searchJsp, /id="searchDrugWrapper" <c:if test="\$\{searchDrugView\.hasRxWriteAccess\}">inert="inert"<\/c:if>/);
    assert.doesNotMatch(searchJsp, /<body[^>]*checkReRxLongTerm/);
    for (const installed of [true, false]) {
        const workspace = {inert: true}, calls = [];
        let pending;
        const state = {
            ctx: '', document: {getElementById: () => workspace},
            stageCards(url, options) { pending = options; },
            beginInsertedCards() {},
            renderRxStage() { calls.push('render'); }, checkFav() { calls.push('favorite'); },
            checkReRxLongTerm() { calls.push('renew'); }, reportRefusedRequest() {},
            jsMsg: {}, showRxRecoveryNotice() { calls.push('reopen'); }
        };
        state.window = state;
        vm.runInNewContext(sliceBetween(js, 'function iterateStash()', 'function rxPageSizeSelect()'), state);
        state.iterateStash();
        assert.equal(workspace.inert, true);
        assert.deepEqual(calls, []);
        pending.onComplete({updateSucceeded: installed, responseText: 'card'});
        assert.equal(workspace.inert, false);
        assert.deepEqual(calls, installed ? ['render', 'favorite', 'renew'] : ['reopen']);
    }
});

test('closing a card sends the displayed calculation sequence alongside its revision', () => {
    let sent;
    const state = {
        ctx: '', document: {getElementById: id => id === 'calculationAck_42' ? {value: '5'} : {}},
        changeDraft: (send, options) => send(options), reportRefusedRemoval() {},
        CarlosAjax: {request(url, options) { sent = new URLSearchParams(options.parameters); }}
    };
    state.window = state;
    vm.runInNewContext(sliceBetween(js, 'function deletePrescribe(', 'function useFav2('), state);
    state.deletePrescribe('42', 'original');
    assert.equal(sent.get('calculationAck'), '5');
    assert.equal(sent.get('draftRevision'), 'original');
});

test('same-tab links warn before losing staged fields and renewal selections', () => {
    let staged = true, consent = false, prompts = 0;
    const state = {
        selectedReRxIDs: new Set(), jsMsg: {leaveDraft: 'leave?'},
        confirm() { prompts++; return consent; },
        document: {querySelector: selector => selector === '#rxText fieldset.rx-card' && staged,
            addEventListener(name, listener) { this[name] = listener; }}
    };
    state.window = state;
    vm.runInNewContext(sliceBetween(js, 'function confirmLeavingDraft(', 'function saveLinks('), state);
    const link = {getAttribute: () => '/carlosrx/allergies?demographicNo=7', protocol: 'https:'};
    function follow(options) {
        let allowed = true;
        state.document.click({target: {closest: () => link}, preventDefault() { allowed = false; }, ...options});
        return allowed;
    }
    assert.equal(follow(), false);
    assert.equal(follow({ctrlKey: true}), true);
    link.target = '_blank';
    assert.equal(follow(), true);
    link.target = '';
    staged = false;
    assert.equal(follow(), true);
    assert.equal(prompts, 1);
    state.selectedReRxIDs.add(42);
    assert.equal(follow(), false);
    consent = true;
    assert.equal(follow(), true);
    assert.equal(prompts, 3);
});

test('reloading a favorite or long-term renewal link cannot restage a saved or removed card', () => {
    for (const [query, expected] of [['usefav=true&favid=52', ['52']], ['ltm=true', ['renew']],
        ['usefav=true&favid=null', []], ['otherltm=true', []]]) {
        const calls = [];
        const base = 'https://example.test/carlosrx/prescribe?demographicNo=7&chartContext=a%2Bb';
        const location = {href: base + '&' + query + '#profile'};
        const history = {state: {key: 1}, replaceState(state, title, href) {
            assert.equal(state, this.state);
            location.href = href;
        }};
        const handlers = sliceBetween(js, 'function checkFav(', 'function renderRxStage(')
            + sliceBetween(js, 'function checkReRxLongTerm(', 'function changeContainerHeight(');
        for (let load = 0; load < 2; load++) {
            const ctxObj = {
                URL, location, history, useFav2: id => calls.push(id), rePrescribeLongTerm: () => calls.push('renew')
            };
            ctxObj.window = ctxObj;
            vm.runInNewContext(handlers + '\ncheckFav(); checkReRxLongTerm();', ctxObj);
        }
        assert.deepEqual(calls, expected);
        assert.equal(location.href, base + (query === 'otherltm=true' ? '&' + query : '') + '#profile');
    }
});

test('Reset preserves renewals selected while its request was pending', () => {
    let request;
    const boxes = [11, 22].map(id => ({id: 'reRxCheckBox_' + id, checked: true}));
    const state = {
        ctx: '', URLSearchParams, selectedReRxIDs: new Set([11]),
        document: {
            getElementById: () => ({focus() {}}),
            querySelectorAll: selector => selector.startsWith('input') ? boxes : []
        },
        stagedRenewals: () => new Set(), renderRxStage() {}, updateReRxStageConfirmBoxVisibility() {},
        changeDraft: (send, options) => send(options),
        CarlosAjax: {request(url, options) { request = options; }}
    };
    state.window = state;
    vm.runInNewContext(sliceBetween(js, 'function clearStashDisplay(', 'function iterateStash()')
        + sliceBetween(js, 'function syncRenewals()', 'function updateReRxStatusForPrescribedDrug('), state);
    state.resetStash();
    state.selectedReRxIDs.add(22);
    request.onSuccess();
    request.onComplete();
    assert.deepEqual([...state.selectedReRxIDs], [22]);
    assert.deepEqual(boxes.map(box => box.checked), [false, true]);
    state.clearStashDisplay();
    assert.equal(state.selectedReRxIDs.size, 0);
    assert.deepEqual(boxes.map(box => box.checked), [false, false]);
});

test('profile print drops archived renewal sources on save and receipt recovery', () => {
    for (const result of ['success', 'RX_ALREADY_SAVED', 'RX_SAVED_EARLIER_VERSION']) {
        const card = {dataset: {drugRefId: '31'}};
        const saved = {scriptId: 99, draftRevisions: {42: 'saved'}, error: result};
        let url;
        const state = {
            selectedReRxIDs: new Set(), ctx: '', demoNo: '1', jsMsg: {}, alert() {},
            document: {
                querySelectorAll: () => [card],
                getElementById: id => id === 'set_42' ? card : {elements: {namedItem: () => ({})}}
            },
            refreshDrugProfile() {}, popForm2() {}, popupWindow(h, w, target) { url = target; }
        };
        state.window = state;
        vm.runInNewContext(printProfile
            + sliceBetween(js, 'function openSavedPrescriptionPreview(', 'function popForm2(')
            + sliceBetween(page, 'var RX_SAVE_PRE_WRITE_ERRORS', 'function reportRefusedSave(')
            + page.slice(page.indexOf('function reportRefusedSave('), page.indexOf('\n    }', page.indexOf('function reportRefusedSave(')) + 6), state);
        state.printDrugProfile();
        assert.match(url, /ids=31$/);
        state.showRxRecoveryNotice = () => {};
        if (result === 'success') state.openSavedPrescriptionPreview({responseText: JSON.stringify(saved)});
        else state.reportRefusedSave({status: 409, responseJSON: saved});
        state.printDrugProfile();
        assert.equal(url, '/carlosrx/ViewPrintDrugProfile2', result);
    }
    assert.match(fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxPrescribeViewModelAssembler.java'), 'utf8'),
        /carlosRx && rx\.getDrugId\(\) > 0 \? 0 : rx\.getDrugReferenceId\(\)/);
});

test('a pending favourite keeps its card inert until the reviewed calculation succeeds or fails', () => {
    for (const failed of [false, true]) {
        const { editor, fields, requests, notices, add } = favoriteEditor();
        const card = fields.set_42;
        let settle;
        editor.window.setTimeout = fn => { settle = fn; };
        card._rxCalculationPending = true;
        add();
        assert.equal(card.inert, true);
        assert.equal(requests.length, 0);
        card._rxCalculationPending = false;
        fields.calculationAck_42.value = '3';
        if (failed) card._rxCalculationErrors = {updateQty: true};
        settle();
        assert.equal(card.inert, false);
        if (failed) {
            assert.deepEqual(notices, ['refused']);
            assert.equal(requests.length, 0);
        } else {
            assert.equal(new URLSearchParams(requests[0].parameters).get('calculationAck'), '3');
        }
    }
});

test('a favourite never copies the previous product after an unacknowledged custom rename', () => {
    for (const source of [js, legacyJs]) {
        const {editor, fields, requests, notices, add} = favoriteEditor();
        const field = fields.drugName_42 = {
            dataset: {customNote: 'false'}, defaultValue: 'Previous product', value: 'New product',
            focus() {}, removeAttribute() {}, setAttribute() {}
        };
        vm.runInNewContext(sliceBetween(source, 'function addFav(', 'function setSearchedDrug('), editor);
        // A valid new spelling after a failed request is still unsaved.
        editor.validateCustomName = () => true;
        add();
        assert.deepEqual(notices, ['refused']);
        assert.equal(requests.length, 0);
        assert.equal(fields.set_42._rxSavingFavorite, false);
        assert.ok(!fields.set_42.inert);
        field._rxAcceptedName = field.value;
        fields.calculationAck_42.value = '3';
        add();
        assert.equal(requests.length, 1);
        assert.equal(new URLSearchParams(requests[0].parameters).get('calculationAck'), '3');
    }
});
