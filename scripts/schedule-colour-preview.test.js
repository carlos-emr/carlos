/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const picker = require('../src/main/webapp/share/javascript/carlos-colour-picker.js');

test('the preview accepts saved and palette colours and ignores non-colours', () => {
    const sample = { style: { backgroundColor: '' } };
    assert.equal(picker.applyPreview(sample, '#ff00cc'), true);
    assert.equal(sample.style.backgroundColor, '#FF00CC');
    assert.equal(picker.applyPreview(sample, '0dC'), true);
    assert.equal(sample.style.backgroundColor, '#0DC');
    assert.equal(picker.applyPreview(sample, '##abcdef'), false);
    assert.equal(sample.style.backgroundColor, '#0DC');
    assert.equal(picker.applyPreview(sample, 'ivory'), true);
    assert.equal(sample.style.backgroundColor, 'ivory');
    assert.equal(picker.applyPreview(sample, 'red; background:url(x)'), false);
    assert.equal(sample.style.backgroundColor, 'ivory');
    assert.equal(picker.normalizeHex('#0dC'), '#00ddcc');
    assert.equal(picker.normalizeHex('##abcdef'), null);
});
