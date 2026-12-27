/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/carlosrx/SearchDrug3.jsp'), 'utf8');
const rename = page.slice(page.indexOf('function changeDrugName('), page.indexOf('function clearStashDisplay('));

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
    field('drugForm', converted ? '' : 'tablet');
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
            showRxCalculationState() {}, renderRxStage() {}, updateMoreLess(button) { expanded = button; },
            stageCards(url, options) { callbacks = options; }
        };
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
        assert.equal(fields.drugForm_1.value, '');
        assert.equal(fields.quantity_1.value, '15');
        assert.equal(fields.favoriteEndDate_1, undefined);
    }
});
