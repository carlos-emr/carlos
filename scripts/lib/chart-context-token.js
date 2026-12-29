/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const h = require('./playwright-harness');

/**
 * The chart context token of `ChartProgramContext`: `patient_program_nonce_signature`. The nonce is 128 bits
 * and the signature 256 bits, both in hexadecimal digits. This is the only place where browser checks
 * know that form.
 */
const TOKEN = /^([1-9][0-9]{0,9})_([0-9]{0,10})_([0-9a-f]{32})_([0-9a-f]{64})$/;

/** The fields a token signs, patient, program and the nonce of its window, or no field for any other text. */
function chartContextFields(token) {
  const match = TOKEN.exec(String(token));
  return match ? match.slice(1, 4) : [];
}

/** The same token with another signature: the server must refuse it. */
function forgeChartContext(token) {
  const match = TOKEN.exec(String(token));
  h.assert(match, 'The chart context token has no signature to forge');
  const signature = match[4];
  const at = signature.length / 2;
  const changed = signature.slice(0, at) + (signature[at] === '0' ? '1' : '0') + signature.slice(at + 1);
  return [...match.slice(1, 4), changed].join('_');
}

module.exports = { chartContextFields, forgeChartContext };
