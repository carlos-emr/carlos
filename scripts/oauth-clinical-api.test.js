/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const { createRecorder, login } = require('./lib/playwright-harness');
const { cleanup, finishRun } = require('./oauth-clinical-api-playwright-checks');

test('shouldFailAcceptance_whenARequestStillNeedsValidation', () => {
  const ctx = { recorder: createRecorder(), endpointResults: [{ outcome: 'PASS' }, { outcome: 'PENDING' }] };
  assert.throws(() => finishRun(ctx, {}), /1 endpoint validation\(s\) failed or remained incomplete/);
});

test('shouldRejectGapsAndReturnTheSummaryOnlyAfterVerification', (t) => {
  const previous = process.env.REQUIRE_LAB_UPLOAD_VERIFICATION;
  t.after(() => {
    if (previous === undefined) delete process.env.REQUIRE_LAB_UPLOAD_VERIFICATION;
    else process.env.REQUIRE_LAB_UPLOAD_VERIFICATION = previous;
  });
  process.env.REQUIRE_LAB_UPLOAD_VERIFICATION = 'false';
  const summary = { selected: 'all' };
  const ctx = { recorder: createRecorder(), endpointResults: [{ outcome: 'PASS' }, { outcome: 'GAP' }] };
  assert.throws(() => finishRun(ctx, summary), /1 endpoint validation/);
  ctx.endpointResults[1].outcome = 'PASS';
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

for (const receiptCount of ['0', '2']) {
  test(`cleanup retains the patient and lab archive when an interrupted upload has ${receiptCount} matching receipts`, async (t) => {
    const documentStore = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-lab-cleanup-'));
    t.after(() => fs.rmSync(documentStore, { recursive: true, force: true }));
    const labFilePrefix = 'LabUpload.oauth-clinical-abcd.xml.';
    const archive = path.join(documentStore, labFilePrefix + '1');
    fs.writeFileSync(archive, 'fixture');
    let receiptQueries = 0;
    let disposed = false;
    const sql = {
      value(query, args) {
        assert.match(query, /JOIN fileUploadCheck/);
        assert.deepEqual(args, ['PWAI-abcd', '%abcd%']);
        receiptQueries++;
        return receiptCount;
      },
      execute() { assert.fail('Cleanup tried to change an unsettled patient'); },
      dispose() { disposed = true; },
    };
    t.mock.timers.enable({ apis: ['Date', 'setTimeout'] });
    const result = cleanup({
      sql, documentStore, labFilePrefix, marker: 'FAKE-PWabcd', providerNo: '1', patientNo: '2',
      labAccession: 'PWAI-abcd', labRunMarker: 'abcd', labUploadUnsettled: true,
    });
    const rejected = assert.rejects(result, /Upload outcome is unknown/);
    t.mock.timers.tick(60000);
    await rejected;
    assert.equal(receiptQueries, 1);
    assert.equal(fs.readFileSync(archive, 'utf8'), 'fixture');
    assert.equal(disposed, true);
  });
}

test('login stops before navigation when cancelled during page creation', async () => {
  let cancelled = false;
  const context = {
    async newPage() {
      cancelled = true;
      return { on() {}, goto() { assert.fail('Unexpected navigation'); } };
    },
  };
  await assert.rejects(login(context, {}, createRecorder(), {
    throwIfCancelled() { if (cancelled) throw new Error('cancelled during page creation'); },
  }), /cancelled during page creation/);
});

for (const committed of [true, false]) {
  test(`cleanup rechecks an unsettled demographic create with late commit=${committed}`, async (t) => {
    t.mock.timers.enable({ apis: ['Date', 'setTimeout'] });
    let queries = 0;
    const deletions = [];
    const sql = {
      value(query, args) {
        if (query.includes('SELECT demographic_no FROM demographic')) {
          assert.deepEqual(args, ['FAKE-PWabcd', '1']);
          return ++queries > 1 && committed ? '2' : '';
        }
        assert.equal(args[0], '2');
        return deletions.length ? '0' : '1';
      },
      execute(query, args) {
        assert.equal(args[0], '2');
        deletions.push(query);
      },
      dispose() {},
    };
    const result = cleanup({ sql, marker: 'FAKE-PWabcd', providerNo: '1', patientCreateUnsettled: true });
    const checked = committed ? result : assert.rejects(result, /unknown.*FAKE-PWabcd/);
    t.mock.timers.tick(60000);
    await checked;
    assert.equal(deletions.some(query => query.startsWith('DELETE FROM admission ')), committed);
    assert.equal(deletions.some(query => query.startsWith('DELETE FROM demographic ')), committed);
    assert.equal(queries, 2);
  });
}
