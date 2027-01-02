/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { checkBalance } = require('./billing-bc-account-report-types-playwright-checks');

const claim = { billingNo: '1234567', billingmasterNo: '7654321' };
const key = '1234567-7654321';

test('Invoice PDF checks the balance beside the charge on the exact claim, including wrapped keys', () => {
  const invoice = text => checkBalance(text, 'pdf', 'REP_INVOICE', claim, 'open', '11.24');
  invoice('RF MSP 1234567- FAKE 1 00100 $10.01 $11.24\n       7654321  Patient');
  invoice(`RF MSP ${key} FAKE ¤10.01 ¤11.24`);
  assert.throws(() => invoice(`RF MSP ${key} FAKE ¤10.01 -¤11.24`), /expected amounts/);
  assert.throws(() => invoice(`RF MSP ${key} FAKE $10.01 $8.78\nRF MSP 9${key} FAKE $10.01 $11.24\nTOTAL $11.24`), /expected amounts/);
  assert.throws(() => invoice(`RF MSP ${key} FAKE $10.01 -$11.24`), /expected amounts/);
  assert.throws(() => checkBalance(`RF ICBC ${key} FAKE $40.04`, 'pdf', 'REP_INVOICE', claim, 'rejected', '40.04'), /expected amounts/);
});

test('A/R PDF requires one current balance and omits the paid private claim', () => {
  const row = `MSP FAKE 30-Dec-26 ${key} $8.78`;
  const receivable = text => checkBalance(text, 'pdf', 'REP_ACCOUNT_REC', claim, 'open', '8.78');
  receivable(row);
  receivable(`MSP FAKE 30-Dec-26 ${key} ¤8.78`);
  assert.throws(() => receivable(`MSP FAKE 30-Dec-26 ${key} ¤-8.78`), /expected amounts/);
  assert.throws(() => receivable(`${row}\n${row}`), /found 2/);
  assert.throws(() => receivable('TOTAL $8.78'), /found 0/);
  assert.throws(() => checkBalance(row, 'pdf', 'REP_ACCOUNT_REC', claim, 'private', null), /expected no row/);
});

test('CSV checks the claim’s Balance or 0–30 Days column, even when another field has the expected value', () => {
  const invoice = ['', 'MSP', '', key, '', '1', '00100', '10.01', '11.24'];
  const ar = ['MSP', 'FAKE', '', key, '', '', '', '11.24'];
  for (const [type, row] of [['REP_INVOICE', invoice], ['REP_ACCOUNT_REC', ar]]) {
    const verify = rows => checkBalance(rows, 'csv', type, claim, 'open', '11.24');
    verify([row]);
    const wrong = row.slice();
    wrong[wrong.length - 2] = '11.24';
    wrong[wrong.length - 1] = '8.78';
    assert.throws(() => verify([wrong]), /expected balance/);
    assert.throws(() => verify([row, row]), /found 2/);
  }
});
