/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const {read, searchTerm} = require('../src/main/webapp/share/javascript/carlosPhoneInput');
const {generate} = require('./generate-phone-entries');
const generated = require('./fixtures/phone/phone-entry-generated.json');
const cases = require('./fixtures/phone/phone-number-cases.json').cases;

test('browser agrees with the shared phone cases', () => {
    for (const c of cases.filter(c => c.browser)) {
        const kind = {'patient-phone': 'patient', extension: 'ext'}[c.kind] || c.kind;
        const answer = read(c.value, kind);
        const foreign = c.outcome === 'number' && c.stored.startsWith('+') && !c.stored.startsWith('+1');
        const outcome = foreign ? 'asTyped' : c.outcome === 'refused' ? 'flagged' : c.outcome;
        assert.equal(answer.outcome, outcome, c.name);
        assert.equal(answer.shown, foreign || outcome === 'flagged' ? c.value : c.shown || '', c.name);
        assert.equal(answer.ext, kind === 'ext' ? null : c.stored?.split(';ext=')[1] || null, c.name);
        assert.equal(answer.preferred, c.preferred, c.name);
        assert.equal(answer.fix, c.fix, c.name);
        assert.equal(answer.messageKey, c.refusal ? 'phone.error.' + c.refusal : c.fix ? 'phone.changedFrom' : null, c.name);
    }
});

test('generated entries equal the tool output', () => {
    assert.deepEqual(generated.map(({kind, value}) => ({kind, value})), generate());
    assert.equal(generated.length, 5000);
});

test('never shows a number the server reads differently', () => {
    for (const {kind, value, answer} of generated) {
        const browser = read(value, kind);
        if (browser.outcome === 'number') {
            assert.equal(answer.outcome, 'number');
            assert.equal(browser.shown, answer.shown);
            assert.equal(answer.readBack, answer.stored);
        }
        if (browser.outcome === 'empty') assert.equal(answer.outcome, 'empty');
    }
});

test('never flags what the server accepts on a form', () => {
    for (const {kind, value, answer} of generated) {
        if (read(value, kind).outcome === 'flagged') assert.equal(answer.outcome, 'refused');
    }
});

test('moves a matching inline extension and preserves a conflicting box', () => {
    assert.equal(read('6045550123 x022', 'phone', {extValue: '022'}).shown, '604-555-0123');
    const conflict = read('6045550123 x022', 'phone', {extValue: '22'});
    assert.equal(conflict.messageKey, 'phone.error.extensionConflict');
    assert.equal(conflict.shown, '6045550123 x022');
});


test('should route international searches with country-sensitive punctuation intact', () => {
    assert.equal(searchTerm('+44 (0) 20 7946 0100'), '+44 (0) 20 7946 0100');
    assert.equal(searchTerm('011 44 20 7946 0100'), '011 44 20 7946 0100');
    assert.equal(searchTerm('0044 20 7946 0100 ext. 22'), '0044 20 7946 0100');
    assert.equal(searchTerm('+49 (0) 1234567890123'), '+49 (0) 1234567890123');
    assert.equal(searchTerm('416-555-0100 ext. 22'), '416-555-0100');
    assert.equal(searchTerm('Jones'), null);
});

test('defers a possible extra trunk zero at the E.164 length limit to the server', () => {
    for (const value of ['+4-9 (0) 5555555550123', '+49/ (0) 5555555550123', '011 4 9 (0) 5555555550123']) {
        assert.equal(read(value).outcome, 'asTyped');
    }
    for (const prefix of ['+49', '011 49']) {
        for (const trunk of ['0', '(0)']) {
            const input = prefix + ' ' + trunk + ' 5555555550123 x22';
            const answer = read(input);
            assert.equal(answer.outcome, 'asTyped');
            assert.equal(answer.shown, input);
            assert.equal(answer.ext, '22');
        }
        assert.equal(read(prefix + ' 55555555550123').outcome, 'flagged');
    }
});

test('leaves control characters around labels and stars for refusal', () => {
    for (const input of ['\t6045550123-22', '*\t6045550123', '6045550123\tx22', '6045550123 x22\n',
        '6045550123\t ex22', '1-800-555-01BC\x1C x12', '6045550123\t ext.']) {
        assert.equal(read(input, 'patient').outcome, 'flagged', input);
    }
});
