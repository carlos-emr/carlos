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

test('shouldRequireTheLabReadback_whenUploadVerificationIsEnabled', () => {
  const previous = process.env.REQUIRE_LAB_UPLOAD_VERIFICATION;
  process.env.REQUIRE_LAB_UPLOAD_VERIFICATION = 'true';
  try {
    const ctx = { recorder: createRecorder(), state: {}, endpointResults: [{ outcome: 'PASS' }] };
    assert.throws(() => finishRun(ctx, {}), /successful upload and patient readback/);
    ctx.state.verifiedLabUpload = true;
    assert.deepEqual(finishRun(ctx, { selected: 'labs' }), { selected: 'labs' });
  } finally {
    if (previous === undefined) delete process.env.REQUIRE_LAB_UPLOAD_VERIFICATION;
    else process.env.REQUIRE_LAB_UPLOAD_VERIFICATION = previous;
  }
});
