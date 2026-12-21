/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

test('the preview accepts saved and palette colours and ignores non-colours', () => {
    const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/picker.js'), 'utf8');
    const sample = { backgroundColor: '' };
    const picker = { sample, doc: {} };
    vm.runInNewContext(script.slice(script.indexOf('function TCPaint'), script.indexOf('function TCGenerateSafe')), picker);
    picker.TCPaint('#ff00cc', true);
    assert.equal(sample.backgroundColor, '#FF00CC');
    picker.TCPaint('0dC');
    assert.equal(sample.backgroundColor, '#0DC');
    picker.TCPaint('##abcdef', true);
    assert.equal(sample.backgroundColor, '#0DC');
});
