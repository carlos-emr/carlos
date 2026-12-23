/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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

const {
  createAuthorizer,
  createEndpointRecorder,
  createInstanceProbes,
  createProviderPageOpener,
  createSignedRequest,
  handshakeStep,
  removeOwnedLabFile,
  requestFailure,
} = require('./oauth-clinical-api-playwright-checks');

test('requestFailure redacts OAuth headers, tokens, and verifiers while classifying transport errors', () => {
  const secretToken = 'tok-secret-999';
  const authHeader = 'OAuth oauth_consumer_key="ck", oauth_signature="sig-secret-123"';
  const cases = [
    [new Error(`Timeout 30000ms exceeded. Call log: Authorization: ${authHeader}`), 'timed out'],
    [new Error(`net::ERR_CERT_AUTHORITY_INVALID for https://host/ws/oauth/authorize?oauth_token=${secretToken}`), 'TLS certificate verification failed'],
    [new Error(`connect ECONNREFUSED 127.0.0.1:8080 header=${authHeader}`), 'connection failed'],
    [new Error(`Target page, context or browser has been closed oauth_verifier=${secretToken}`), 'browser closed'],
    [new Error(`unexpected failure carrying ${authHeader} and ${secretToken}`), 'request failed'],
  ];
  for (const [raw, expectedCategory] of cases) {
    const sanitized = requestFailure('POST /ws/services/eform/instance', raw);
    assert.equal(sanitized.message, `POST /ws/services/eform/instance: ${expectedCategory}`);
    assert.ok(!sanitized.message.includes(secretToken));
    assert.ok(!sanitized.message.includes('sig-secret-123'));
    assert.ok(!sanitized.message.includes('OAuth '));
  }
});

test('handshakeStep and createSignedRequest replace raw Playwright errors with bounded messages', async () => {
  const leaked = 'OAuth oauth_signature="super-secret-sig"';
  await assert.rejects(
    handshakeStep('OAuth access-token exchange', async () => {
      throw new Error(`request.post: Timeout 10000ms exceeded ${leaked}`);
    }),
    (error) => {
      assert.equal(error.message, 'OAuth access-token exchange: timed out');
      assert.ok(!error.message.includes('super-secret-sig'));
      return true;
    },
  );

  const endpointResults = [];
  const { endpointRecords } = createEndpointRecorder(endpointResults);
  const signedRequest = createSignedRequest({
    state: {},
    app: (p) => `https://127.0.0.1/carlos${p}`,
    anon: {
      fetch: async () => {
        throw new Error(`fetch failed: ECONNRESET ${leaked}`);
      },
    },
    consumerKey: 'ck',
    consumerSecret: 'cs',
    endpointResults,
    endpointRecords,
  });

  await assert.rejects(
    signedRequest('POST', '/ws/services/measurements/1/new', {
      oauth_token: 'tok', oauth_token_secret: 'tsec',
    }, { type: 'BP', dataField: '120/80' }),
    (error) => {
      assert.equal(error.message, 'POST /carlos/ws/services/measurements/1/new: connection failed');
      assert.ok(!error.message.includes('super-secret-sig'));
      assert.equal(endpointResults.length, 1);
      assert.equal(endpointResults[0].outcome, 'FAIL');
      assert.equal(endpointResults[0].verification, error.message);
      return true;
    },
  );
});

test('createAuthorizer checks cancellation before initiating and closes consent page on cancellation', async () => {
  const cancelError = new Error('cancelled by SIGINT');
  let initiateCalls = 0;
  const cancelledAuth = createAuthorizer({
    state: { throwIfCancelled: () => { throw cancelError; } },
    app: (p) => `https://127.0.0.1/carlos${p}`,
    anon: { post: async () => { initiateCalls += 1; } },
    sessionContext: { newPage: async () => { throw new Error('must not open page'); } },
    recorder: { pageErrors: [], consoleErrors: [], failedRequests: [] },
    consumerKey: 'ck',
    consumerSecret: 'cs',
    recordEndpoint: () => {},
  });
  await assert.rejects(cancelledAuth('demographic.read'), /cancelled by SIGINT/);
  assert.equal(initiateCalls, 0);

  let cancellationChecks = 0;
  let navigated = false;
  let closed = false;
  const midFlowAuth = createAuthorizer({
    state: {
      throwIfCancelled: () => {
        cancellationChecks += 1;
        if (cancellationChecks >= 3) throw cancelError;
      },
    },
    app: (p) => `https://127.0.0.1/carlos${p}`,
    anon: {
      post: async () => ({
        status: () => 200,
        text: async () => 'oauth_token=reqtok&oauth_token_secret=reqsec&oauth_callback_confirmed=true',
      }),
    },
    sessionContext: {
      newPage: async () => ({
        on: () => {},
        url: () => 'https://127.0.0.1/carlos/ws/oauth/authorize',
        goto: async () => { navigated = true; return { status: () => 200 }; },
        title: async () => 'Authorize',
        locator: (sel) => ({
          innerText: async () => (sel === 'body' ? 'Authorize demographic.read' : ''),
          allTextContents: async () => ['Authorize'],
          count: async () => 0,
        }),
        close: async () => { closed = true; },
      }),
    },
    recorder: { pageErrors: [], consoleErrors: [], failedRequests: [] },
    consumerKey: 'ck',
    consumerSecret: 'cs',
    recordEndpoint: () => {},
  });
  await assert.rejects(midFlowAuth('demographic.read'), /cancelled by SIGINT/);
  assert.equal(navigated, false, 'cancellation after page creation must stop consent navigation');
  assert.equal(closed, true, 'consent page must be closed in finally when cancelled before approval');
});

test('createProviderPageOpener and createInstanceProbes stop on cancellation before opening pages', async () => {
  let newPageCalls = 0;
  const opener = createProviderPageOpener({
    state: { throwIfCancelled: () => { throw new Error('stopped by SIGTERM'); } },
    config: { baseUrl: 'https://127.0.0.1/carlos' },
    recorder: { pageErrors: [], consoleErrors: [], failedRequests: [] },
    sessionContext: {
      newPage: async () => {
        newPageCalls += 1;
        throw new Error('should not open page after cancellation');
      },
    },
  });
  await assert.rejects(opener('test-page', '/eform/efmpatientformlist?demographic_no=1'), /stopped by SIGTERM/);
  assert.equal(newPageCalls, 0);

  const probes = createInstanceProbes({
    state: { throwIfCancelled: () => { throw new Error('stopped by SIGINT'); } },
    sql: { rows: () => [], value: () => '0' },
    config: { baseUrl: 'https://127.0.0.1/carlos' },
    recorder: { pageErrors: [], consoleErrors: [], failedRequests: [] },
    sessionContext: {
      newPage: async () => {
        newPageCalls += 1;
        throw new Error('should not open page after cancellation');
      },
    },
    recordEndpoint: () => {},
    patientNo: '1',
  });
  await assert.rejects(probes.openProviderPage('list', '/eform/efmpatientformlist?demographic_no=1'), /stopped by SIGINT/);
  assert.equal(newPageCalls, 0);
});

test('removeOwnedLabFile removes only matching regular files and refuses symlinks', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-oauth-lab-cleanup-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));

  const runMarker = 'deadbeef0123456789abcdef01234567';
  const prefix = `LabUpload.oauth-clinical-${runMarker}.xml.`;
  const owned = path.join(dir, `${prefix}1700000000`);
  const unrelated = path.join(dir, 'LabUpload.other-clinic.xml.1700000000');
  fs.writeFileSync(owned, '<messages/>');
  fs.writeFileSync(unrelated, '<messages/>');

  removeOwnedLabFile({ documentStore: dir, labFilePrefix: prefix });
  assert.equal(fs.existsSync(owned), false);
  assert.equal(fs.existsSync(unrelated), true);

  const symlinkTarget = path.join(dir, 'target.txt');
  const symlinkPath = path.join(dir, `${prefix}1700000001`);
  fs.writeFileSync(symlinkTarget, 'keep');
  fs.symlinkSync(symlinkTarget, symlinkPath);
  assert.throws(
    () => removeOwnedLabFile({ documentStore: dir, labFilePrefix: prefix }),
    /Refusing to remove non-file lab artifact/,
  );
  assert.equal(fs.existsSync(symlinkTarget), true);
});

test('cleanup preserves pre-existing routing locks and requires that no other routing remains', () => {
  const { removeNewRoutingLocks } = require('./oauth-clinical-api-playwright-checks');
  const writes = [];
  const sql = { execute: (query, ids) => writes.push({ query, ids }) };
  removeNewRoutingLocks(sql, ['1', '2'], new Set(['1']));
  removeNewRoutingLocks(sql, ['1'], new Set(['1']));
  removeNewRoutingLocks(sql, ['3'], undefined);
  assert.equal(writes.length, 1);
  assert.deepEqual(writes[0].ids, ['2']);
  assert.match(writes[0].query, /NOT EXISTS \(SELECT 1 FROM providerLabRouting r/);
});

test('Rx list checks distinguish active and archived medication IDs and fail empty responses', async () => {
  const { checkRxReads } = require('./oauth-clinical-api-playwright-checks');
  const failures = [];
  const ctx = {
    patientNo: '42', recordEndpoint() {}, recordFailure: (_method, path) => failures.push(path),
  };
  for (const archived of [false, true]) {
    ctx.signedRequest = async (_method, path) => {
      const present = path.includes('archived') ? archived
        : path.includes('current') || path.includes('longterm') ? !archived : true;
      return { status: () => 200, json: async () => ({ drug: [{ drugId: present ? 12 : 99 }] }) };
    };
    await checkRxReads(ctx, '12', archived);
    assert.deepEqual(failures, []);
  }
  ctx.signedRequest = async () => ({ status: () => 200, json: async () => ({ drug: [] }) });
  await checkRxReads(ctx, '12', false);
  // An active medication must be absent from the archived view.
  assert.deepEqual(failures, [
    '/ws/services/rx/drugs', '/ws/services/rx/drugs/all/42',
    '/ws/services/rx/drugs/current/42', '/ws/services/rx/drugs/longterm/42',
  ]);
  failures.length = 0;
  ctx.signedRequest = async (_method, path) => ({
    status: () => 200,
    json: async () => ({ drug: path.includes('/archived/') ? [{ drugId: 11 }]
      : [{ drugId: 11 }, { drugId: 12 }] }),
  });
  await checkRxReads(ctx, '12', false, ['11']);
  assert.deepEqual(failures, ['/ws/services/rx/drugs/current/42', '/ws/services/rx/drugs/longterm/42']);
});

test('provider availability requires an exact boolean and no patient or appointment details', () => {
  const { requireAvailability } = require('./oauth-clinical-api-playwright-checks');
  requireAvailability({ available: true }, true);
  requireAvailability({ available: false }, false);
  for (const body of [null, {}, { available: 'false' }, { available: true }, { available: false, appointment: {} }]) {
    assert.throws(() => requireAvailability(body, false), /availability boolean/);
  }
});

test('the clinical fixture creates a patient without a retired admission or a program lookup', async () => {
  const { createPatientFixture } = require('./oauth-clinical-api-playwright-checks');
  const ctx = {
    state: {}, marker: 'FAKE-PWlab', runMarker: 'lab', providerNo: '999998',
    recordEndpoint() {},
    async signedRequest(method, url, token, body) {
      assert.equal(method, 'POST');
      assert.equal(url, '/ws/services/demographics/');
      assert.equal(body.providerNo, '999998');
      assert.equal(Object.hasOwn(body, 'admissionProgramId'), false);
      return { status: () => 200, json: async () => ({ ...body, demographicNo: 72 }) };
    },
    sql: {
      execute(query, args) {
        assert.match(query, /INSERT INTO measurements/);
        assert.equal(args[0], '72');
      },
      value(query, args) {
        if (query.includes('FROM admission WHERE client_id=?')) {
          assert.deepEqual(args, ['72']);
          return '0';
        }
        assert.match(query, /SELECT id FROM measurements/);
        return '43';
      },
    },
  };
  await createPatientFixture(ctx);
  assert.equal(ctx.state.patientNo, '72');
  assert.equal(ctx.measurementId, '43');
  ctx.sql.value = () => '1';
  ctx.sql.execute = () => assert.fail('A rejected patient must not receive a measurement');
  await assert.rejects(createPatientFixture(ctx), /unexpectedly created a retired CAISI admission/);
});

test('PATHL7 batches preserve XML metacharacters and carriage returns in the required envelope', async (t) => {
  const { checkLabs } = require('./oauth-clinical-api-playwright-checks');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-pathl7-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const properties = path.join(dir, 'carlos.properties');
  fs.writeFileSync(properties, `DOCUMENT_DIR=${dir}\n`);
  for (const [key, value] of Object.entries({ LAB_UPLOAD_DOCUMENT_STORE: dir, CARLOS_PROPERTIES_FILE: properties })) {
    const previous = process.env[key];
    t.after(() => {
      if (previous === undefined) delete process.env[key];
      else process.env[key] = previous;
    });
    process.env[key] = value;
  }
  const state = {};
  let uploaded = false;
  await checkLabs({
    state, patientNo: '72', runMarker: 'abcd', marker: 'FAKE-PWabcd', patientFirstName: 'A&B<C>',
    sql: { rows: () => [], value: query => query.includes('SELECT lab_no') ? '17' : '0' },
    recordEndpoint() {},
    async signedRequest(method, url, token, body) {
      if (method === 'GET') {
        assert.match(url, /demographicNo=72&/);
        return { status: () => 200, json: async () => ({ messages: uploaded ? [{ id: 17 }] : [] }) };
      }
      if (!body.base64EncodedeMessage) return { status: () => 400 };
      assert.equal(body.type, 'PATHL7');
      const xml = Buffer.from(body.base64EncodedeMessage, 'base64').toString('utf8');
      assert.ok(xml.startsWith('<HL7Messages><Message>MSH|^~\\&amp;'));
      assert.ok(xml.includes('&#13;PID|1||||FAKE-PWabcd^A&amp;B&lt;C&gt;|'));
      assert.ok(xml.endsWith('</Message></HL7Messages>'));
      assert.equal(body.fileName, 'oauth-clinical-abcd.xml');
      const fileName = 'LabUpload.oauth-clinical-abcd.xml.1';
      fs.writeFileSync(path.join(dir, fileName), xml);
      uploaded = true;
      return { status: () => 200, json: async () => ({ fileName }) };
    },
  });
  assert.equal(state.verifiedLabUpload, true);
});
