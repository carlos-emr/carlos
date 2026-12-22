/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Ontario DHDR (#3983): the page's list filters (CarlosDhdrViews.filterMatches). The server offers
// one generic-name or prescriber option for values that differ only in case, so the page must show
// every row such an option stands for, not only the rows spelled as the option is.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
    path.join(__dirname, '../src/main/webapp/share/javascript/dhdr/dhdr-views.js'), 'utf8');

function views() {
    const window = {document: {}, setTimeout: () => null, clearTimeout: () => {}};
    vm.runInNewContext(SOURCE, {window});
    return window.CarlosDhdrViews;
}

test('matches a generic name or prescriber whatever its case', () => {
    const filterMatches = views().filterMatches;

    assert.equal(filterMatches('genericName', 'Fakedrugine', 'FAKEDRUGINE'), true);
    assert.equal(filterMatches('genericName', 'FAKEDRUGINE', 'fakedrugine'), true);
    assert.equal(filterMatches('prescriber', 'Dr FAKE Prescriber', 'DR FAKE PRESCRIBER'), true);
    assert.equal(filterMatches('genericName', 'FAKEDRUGINE', 'FAKEOTHERINE'), false);
});

test('matches the empty option only to rows without a value', () => {
    const filterMatches = views().filterMatches;

    assert.equal(filterMatches('prescriber', '', ''), true);
    assert.equal(filterMatches('prescriber', 'Dr FAKE Prescriber', ''), false);
});

test('matches a dispensed day exactly', () => {
    const filterMatches = views().filterMatches;

    assert.equal(filterMatches('dispensedDay', '2026-11-02', '2026-11-02'), true);
    assert.equal(filterMatches('dispensedDay', '2026-11-02', '2026-11-03'), false);
});
