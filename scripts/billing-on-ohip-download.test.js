/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const { parseClaimFile } = require('./billing-on-ohip-simulation-report-playwright-checks');

const batch = 'HEB'.padEnd(79) + '\r\n' + 'HEE0001000000001'.padEnd(79) + '\r';

test('the OHIP download ends once after the last batch, including a bare CR between members', () => {
  const records = parseClaimFile(batch + batch + '\x1a');
  assert.deepEqual(records.map(record => record.type), ['HEB', 'HEE', 'HEB', 'HEE']);
  assert.equal(records.at(-1).claims, 1);
});

test('the OHIP download rejects missing, duplicated or misplaced markers and blank records', () => {
  for (const payload of [batch, batch + '\x1a\x1a', batch + '\x1a' + batch + '\x1a',
    batch + '\x1a\n', batch + '\r\x1a', batch.replace('\r\n', '\n') + '\x1a']) {
    assert.throws(() => parseClaimFile(payload), /OHIP/);
  }
});
