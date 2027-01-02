/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/carlosrx/searchDrug.js'), 'utf8');
const rename = page.slice(page.indexOf('    function changeDrugName('), page.indexOf('    function clearStashDisplay('));

function fieldset(converted, unknown) {
    const fields = {};
    function field(id, value, name = id, type = 'text') {
        fields[id + '_1'] = {id: id + '_1', name: name + '_1', value, type};
        return fields[id + '_1'];
    }
    field('drugName', 'Custom name');
    field('draftRevision', 'draft');
    field('calculationAck', converted ? '5' : '4');
    field('pickupDate', converted ? '' : '2026-01-01');
    field('comment', converted ? 'previous' : '', 'rxComment');
    field('dispenseInterval', converted ? '' : '14');
    field('refillQuantity', converted ? '' : '42');
    field('rxDate', converted ? '' : '2026-01').disabled = converted ? !unknown : unknown;
    field('startDateUnknown', 'on', 'startDateUnknown', 'checkbox').checked = converted ? !unknown : unknown;
    field('longTermY', 'yes', 'longTerm', 'radio').checked = !converted;
    field('longTermN', 'no', 'longTerm', 'radio').checked = converted;
    field('rxStatus', converted ? '--' : 'Active', 'rxStatus', 'select-one');
    field('codeTxt', converted ? '' : '123', 'reasonCode', 'hidden');
    field('jsonDxSearch', converted ? '' : 'Reason (123)');
    field('ocheck', 'on', 'ocheck', 'checkbox').checked = !converted;
    field('outsideProviderName', converted ? '' : 'Dr Example');
    field('drugForm', converted ? 'capsule' : 'tablet', 'drugForm', 'select-one').options =
        converted && unknown ? [{value: 'capsule'}] : [{value: 'tablet'}, {value: 'capsule'}];
    field('quantity', converted ? '15' : '30');
    if (!converted) field('favoriteEndDate', '2026-01-30');
    const elements = Object.values(fields);
    elements.namedItem = id => fields[id] ?? null;
    fields.otext_1 = {style: {display: converted ? 'none' : ''}};
    fields.moreLessWord_1 = {getAttribute: () => converted ? 'false' : 'true'};
    return {
        id: 'set_1', elements, fields, querySelector: selector => fields[selector.slice(1)],
        isConnected: true, remove() { this.isConnected = false; }
    };
}

test('custom conversion restores only applicable save-only fields after the verified replacement', () => {
    for (const unknown of [true, false]) {
        const original = fieldset(false, unknown);
        const replacement = fieldset(true, unknown);
        const forCard = card => id => id === card.id ? card : card.fields[id];
        let callbacks, expanded;
        const context = {
            jsMsg: {}, ctx: '/clinic', URLSearchParams, confirm: () => true,
            document: {getElementById: forCard(original)},
            DOMParser: class { parseFromString() { return {getElementById: forCard(replacement)}; } },
            showRxCalculationState() {}, renderRxStage() {}, beginInsertedCards() {}, updateMoreLess(button) { expanded = button; },
            stageCards(url, options) { callbacks = options; }
        };
        context.window = context;
        vm.runInNewContext(rename, context);
        context.changeDrugName('1', 'Original');
        callbacks.onSuccess({responseText: 'verified'});
        assert.equal(original.isConnected, false);
        context.document.getElementById = forCard(replacement);
        callbacks.onComplete({updateSucceeded: true});
        const fields = replacement.fields;
        for (const id of ['pickupDate', 'comment', 'dispenseInterval', 'refillQuantity', 'rxDate',
            'rxStatus', 'codeTxt', 'jsonDxSearch', 'outsideProviderName']) {
            assert.equal(fields[id + '_1'].value, original.fields[id + '_1'].value, id);
        }
        assert.equal(fields.startDateUnknown_1.checked, unknown);
        assert.equal(fields.rxDate_1.disabled, unknown);
        assert.equal(fields.longTermY_1.checked, true);
        assert.equal(fields.longTermN_1.checked, false);
        assert.equal(fields.ocheck_1.checked, true);
        assert.notEqual(fields.otext_1.style.display, 'none');
        assert.equal(expanded, fields.moreLessWord_1);
        assert.equal(fields.calculationAck_1.value, '5');
        assert.equal(fields.drugForm_1.value, unknown ? 'capsule' : 'tablet');
        assert.equal(fields.quantity_1.value, '15');
        assert.equal(fields.favoriteEndDate_1, undefined);
    }
});

test('instruction examples use the requested prescription', () => {
    const history = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/carlosrx/displayMedHistory.jsp'), 'utf8');
    const assembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/MedHistoryViewModelAssembler.java'), 'utf8');
    assert.doesNotMatch(history, /getListMedHistory/);
    assert.match(assembler, /revision\.equals\(rx\.getDraftRevision\(\)\)[^]*RxUtil\.getPreviousInstructions\(\s*rx,\s*bean\.getDemographicNo\(\),\s*user\.getLoggedInProviderNo\(\)\)/);
});

for (const editor of ['carlosrx/SearchDrug.jsp', 'rx/SearchDrug3.jsp']) {
test(editor + ' binds instruction examples to the accepted product and draft revision', () => {
    const runtime = require('./lib/read-rx-card-page')(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp', editor));
    const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js', editor.startsWith('carlosrx') ? 'carlosrx/searchDrug.js' : 'rx/searchDrug.js'), 'utf8');
    const revision = {value: 'original', isConnected: true};
    const name = {id: 'drugName_7', value: 'A', defaultValue: 'A', isConnected: true,
        dataset: {customNote: 'false'}, getAttribute() { return null; }};
    const card = {};
    const fields = {draftRevision_7: revision, drugName_7: name, set_7: card};
    let frame, refused = 0, stopped = 0, opened = 0;
    const state = {
        URLSearchParams, ctx: '', RxPatientContext: {withPatient: url => url + '&demographicNo=2'},
        CarlosAjax: {request(url, options) { options.onSuccess(); }},
        setTimeout(fn) { fn(); },
        reportRefusedRequest() { refused++; },
        document: {
            body: {appendChild(child) { frame = child; }},
            getElementById(id) {
                if (id === 'dragifm') return {replaceChildren(child) { opened++; frame = child; }, appendChild() { opened++; }};
                return id === 'xmaskframe' ? frame : fields[id];
            },
            createElement() {
                return {style: {}, remove() { frame = null; }, setAttribute(key, value) { this[key] = value; },
                    classList: {add() {}, remove() {}},
                    contentDocument: {addEventListener(name, fn, capture) { assert.ok(capture); this[name] = fn; }}};
            }
        }
    };
    state.window = state;
    const modalStart = editor.startsWith('carlosrx') ? script.indexOf('    var mb = {') : script.indexOf('    function ModalBox() {');
    vm.runInNewContext(runtime.slice(runtime.indexOf('function rxHistorySelection('), runtime.indexOf('function updateProperty('))
        + '\n' + script.slice(modalStart, script.indexOf('    function displayInstructions(')), state);
    state.displayMedHistory('7');
    assert.equal(frame.src, editor.startsWith('carlosrx')
        ? '/carlosrx/ViewDisplayMedHistory?randomId=7&draftRevision=original&demographicNo=2'
        : '/rx/ViewDisplayMedHistory?randomId=7&demographicNo=2');
    frame.onload();
    const click = () => frame.contentDocument.click({stopImmediatePropagation() { stopped++; }});
    card._rxObservedSequence = 4;
    click();
    assert.equal(stopped, 0);
    name.value = 'B';
    card._rxPendingPropertyEdits = {drugName_7() {}};
    state.displayMedHistory('7');
    assert.equal(opened, 1);
    click();
    assert.equal(stopped, 1);
    delete card._rxPendingPropertyEdits.drugName_7;
    state.displayMedHistory('7');
    assert.equal(opened, 1, 'unacknowledged name must not open history');
    name._rxAcceptedName = 'B';
    state.displayMedHistory('7');
    frame.onload();
    click();
    assert.equal(stopped, 1);
    name.value = name._rxAcceptedName = 'C';
    click();
    assert.equal(stopped, 2, 'an accepted rename keeps the same revision but changes the medication');
    state.displayMedHistory('7');
    frame.onload();
    revision.value = 'replaced';
    click();
    assert.equal(stopped, 3);
    assert.equal(refused, 5);
});
}

test('custom conversion cannot replace a card with a refused edit or failed calculation', () => {
    for (const failure of [{_rxFailedPropertyEdits: {siInput: true}}, {_rxCalculationErrors: {updateQty: {}}},
        {querySelector: selector => selector === '[aria-invalid="true"]' && {id: 'repeats_1'}}]) {
        const card = Object.assign(fieldset(false, false), failure);
        let refused = 0;
        const context = {
            document: {getElementById: id => id === card.id ? card : card.fields[id]},
            confirm() { assert.fail('must resolve errors before conversion'); },
            reportRefusedRequest() { refused++; }
        };
        vm.runInNewContext(rename, context);
        context.changeDrugName('1', 'Original');
        assert.equal(card.fields.drugName_1.value, 'Original');
        assert.equal(card.isConnected, true);
        assert.equal(refused, 1);
    }
});

test('editing an indication clears only that card’s submitted ICD-9 code', () => {
    const cardsScript = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/prescribeCards.js'), 'utf8');
    const fields = {};
    function jQuery(id) {
        return fields[id] ??= {
            hide() {},
            on(type, callback) { this[type] = callback; },
            autocomplete(options) { this.options = options; },
            val(value) { if (arguments.length) this.value = value; return this.value; }
        };
    }
    const starts = {};
    const window = {
        jQuery,
        carlosPage: {
            start(name, fn) { starts[name] = fn; },
            on() {},
        },
    };
    vm.runInNewContext(cardsScript, {window, document: {getElementById: () => null}});
    const event = {preventDefault() {}};
    for (const id of ['12', '34']) {
        starts['rx.prescribe-card']({dataset: {cardInit: JSON.stringify({rowId: id, carlosRx: true, dxSearchUrl: '/clinic/dx'})}});
        fields['#jsonDxSearch_' + id].options.select(event, {item: {label: 'Diagnosis ' + id, value: id}});
    }
    const input = fields['#jsonDxSearch_12'];
    input.options.focus(event, {item: {label: 'Other'}});
    assert.equal(input.val(), 'Diagnosis 12');
    for (const value of ['', 'Other']) {
        input.options.select(event, {item: {label: 'Diagnosis 12', value: '12'}});
        assert.equal(fields['#codeTxt_12'].val(), '12');
        input.val(value);
        input.input();
        assert.equal(fields['#codeTxt_12'].val(), '');
        assert.equal(fields['#codeTxt_34'].val(), '34');
    }
});

test('a modified catalogue form stays on the original card when a custom product cannot retain it', () => {
    const original = fieldset(false, false);
    const choice = original.fields.drugForm_1;
    choice.options[0].defaultSelected = true;
    choice.value = 'capsule';
    let focused = false;
    let notice;
    choice.focus = () => { focused = true; };
    const context = {
        document: {getElementById: id => id === original.id ? original : original.fields[id]},
        jsMsg: {customFormConflict: 'Restore the original form'},
        alert(text) { notice = text; },
        stageCards() { assert.fail('must not replace the original draft'); },
        confirm() { assert.fail('must resolve the conflict before conversion'); }
    };
    context.window = context;
    vm.runInNewContext(rename, context);
    context.changeDrugName('1', 'Original');
    assert.equal(notice, context.jsMsg.customFormConflict);
    assert.ok(focused && original.isConnected);
    assert.equal(choice.value, 'capsule');
    assert.equal(original.fields.drugName_1.value, 'Original');
});
