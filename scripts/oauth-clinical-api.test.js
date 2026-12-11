/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const { createRecorder } = require('./lib/playwright-harness');
const { finishRun } = require('./oauth-clinical-api-playwright-checks');

test('shouldFailAcceptance_whenARequestStillNeedsValidation', () => {
  const ctx = { recorder: createRecorder(), endpointResults: [{ outcome: 'PASS' }, { outcome: 'PENDING' }] };
  assert.throws(() => finishRun(ctx, {}), /1 endpoint validation\(s\) failed or remained incomplete/);
});

test('shouldReturnTheSummary_whenAllEndpointsAreVerifiedOrDocumentedGaps', () => {
  const summary = { selected: 'all' };
  const ctx = { recorder: createRecorder(), endpointResults: [{ outcome: 'PASS' }, { outcome: 'GAP' }] };
  assert.equal(finishRun(ctx, summary), summary);
});
