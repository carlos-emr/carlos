/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

const { SkipCheck, appUrl } = require('./lib/playwright-harness');
const oauth1 = require('./lib/oauth1-signing');
const { checkpointSites } = require('./signal-cleanup-audit');
const {
  cleanup, removeOwnedLabFile, requestFailure, readJson, setUpRun, shouldRun, finishRun,
  createAuthorizer, createEndpointRecorder, createSignedRequest, selectBpInstruction,
  checkMeasurementWrite, checkDrugDetails, checkRxReads,
} = require('./oauth-clinical-api-playwright-checks');

test('shouldRegisterOAuthClinicalApiCheck_inManifestAndPackageJson', () => {
  const manifest = JSON.parse(fs.readFileSync(path.join(__dirname, 'playwright-suite.json'), 'utf8'));
  const entry = manifest.checks.find((c) => c.name === 'oauth-clinical-api');
  assert.ok(entry, 'playwright-suite.json must register oauth-clinical-api');
  assert.equal(entry.script, 'scripts/oauth-clinical-api-playwright-checks.js');
  assert.equal(entry.manual, true);
  assert.equal(entry.assertsDatabase, true);
  assert.deepEqual(entry.envSet, { EXPECT_OAUTH_MODE: 'scoped' });
  assert.ok(entry.env.includes('OAUTH_CLINICAL_API_BP_INSTRUCTION'));
  assert.deepEqual(
    entry.mutates,
    ['eform', 'ServiceClient', 'providerLabRoutingLock', 'file:DOCUMENT_DIR'],
  );
  assert.match(entry.fixtures, /oauth\.scope\.enforcement\.enabled=true/);
  assert.match(entry.fixtures, /must not run concurrently with other checks \(live wrapper: EXCLUSIVE=1\)/);

  const pkg = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'package.json'), 'utf8'));
  assert.equal(
    pkg.scripts['test:oauth-clinical-api-playwright'],
    'node scripts/oauth-clinical-api-playwright-checks.js',
  );
});

test('shouldExposeCooperativeCheckpoints_forSignalCleanupAudit', () => {
  const source = fs.readFileSync(
    path.join(__dirname, 'oauth-clinical-api-playwright-checks.js'),
    'utf8',
  );
  assert.ok(
    checkpointSites(source) >= 5,
    'oauth-clinical-api-playwright-checks.js must expose checkCancellation.throwIfCancelled() sites to signal-cleanup-audit.js',
  );
});

test('shouldSkipOrFailFast_whenOptInsOrExpectedOAuthModeAreMissingOrInvalid', async () => {
  const saved = {
    CARLOS_DISPOSABLE_HOST: process.env.CARLOS_DISPOSABLE_HOST,
    EXCLUSIVE: process.env.EXCLUSIVE,
    EXPECT_OAUTH_MODE: process.env.EXPECT_OAUTH_MODE,
  };
  try {
    delete process.env.CARLOS_DISPOSABLE_HOST;
    delete process.env.EXCLUSIVE;
    delete process.env.EXPECT_OAUTH_MODE;
    await assert.rejects(() => setUpRun({}), SkipCheck);

    process.env.CARLOS_DISPOSABLE_HOST = 'true';
    delete process.env.EXCLUSIVE;
    process.env.EXPECT_OAUTH_MODE = 'scoped';
    await assert.rejects(() => setUpRun({}), SkipCheck);

    delete process.env.CARLOS_DISPOSABLE_HOST;
    process.env.EXCLUSIVE = '1';
    process.env.EXPECT_OAUTH_MODE = 'scoped';
    await assert.rejects(() => setUpRun({}), SkipCheck);

    process.env.CARLOS_DISPOSABLE_HOST = 'true';
    process.env.EXCLUSIVE = '1';
    delete process.env.EXPECT_OAUTH_MODE;
    await assert.rejects(() => setUpRun({}), SkipCheck);

    process.env.EXPECT_OAUTH_MODE = 'legacy-restricted';
    await assert.rejects(() => setUpRun({}), /requires EXPECT_OAUTH_MODE=scoped/);
  } finally {
    for (const [k, v] of Object.entries(saved)) {
      if (v === undefined) delete process.env[k];
      else process.env[k] = v;
    }
  }
});

test('shouldFilterGroups_byApiOnlySelector', () => {
  assert.equal(shouldRun('measurements', ''), true);
  assert.equal(shouldRun('measurements', 'all'), true);
  assert.equal(shouldRun('measurements', 'measurements'), true);
  assert.equal(shouldRun('labs', 'measurements'), false);
  assert.equal(shouldRun('measurements.write', 'measurements.write'), true);
  assert.equal(shouldRun('measurements.read', 'measurements.write'), false);
});

test('shouldRedactSignedCredentials_inRequestFailureMessages', () => {
  const secretErr = new Error(
    'apiRequestContext.fetch: Request timed out\n'
    + 'Call log:\n'
    + '  - Authorization: OAuth oauth_consumer_key="ck123", oauth_token="tok456", oauth_signature="sig789"',
  );
  const redacted = requestFailure('POST /ws/services/measurements/1/new', secretErr);
  assert.equal(redacted.message, 'POST /ws/services/measurements/1/new: timed out');
  assert.ok(!redacted.message.includes('ck123'));
  assert.ok(!redacted.message.includes('tok456'));
  assert.ok(!redacted.message.includes('sig789'));

  assert.equal(
    requestFailure('GET /x', new Error('ERR_CERT_AUTHORITY_INVALID')).message,
    'GET /x: TLS certificate verification failed',
  );
  assert.equal(
    requestFailure('GET /x', new Error('connect ECONNREFUSED 127.0.0.1:443')).message,
    'GET /x: connection failed',
  );
  assert.equal(
    requestFailure('GET /x', new Error('Target page, context or browser has been closed')).message,
    'GET /x: browser closed',
  );
  assert.equal(
    requestFailure('GET /x', new Error('unexpected internal detail')).message,
    'GET /x: request failed',
  );
});

test('shouldRedactRawBodyText_whenReadJsonEncountersMalformedJson', async () => {
  const htmlPhiResponse = {
    status: () => 502,
    json: async () => JSON.parse('<html>PATIENT_SURNAME_PHI</html>'),
  };
  await assert.rejects(
    () => readJson(htmlPhiResponse, 'OAuth demographic fetch'),
    (err) => {
      assert.equal(err.message, 'OAuth demographic fetch: response was not valid JSON (HTTP 502)');
      assert.ok(!err.message.includes('PATIENT_SURNAME_PHI'));
      return true;
    },
  );
});

test('shouldDeleteOnlyIntroducedRoutingLocks_andRunDbDeletesEvenWhenLabFileRemovalFails', async () => {
  const executed = [];
  const uploadPatternBindings = [];
  let disposed = false;
  const fakeSql = {
    rows(query, params = []) {
      if (query.includes('FROM fileUploadCheck')) {
        uploadPatternBindings.push(params[0]);
        return [['101']];
      }
      if (query.includes('FROM hl7TextMessage')) return [['55'], ['77']];
      if (query.includes('FROM hl7TextInfo WHERE accessionNum')) return [['55'], ['77']];
      if (query.includes('FROM measurementsExt')) return [['901']];
      if (query.includes('FROM ServiceClient')) return [['9']];
      return [];
    },
    value(query) {
      if (query.includes('FROM demographic WHERE demographic_no=?') && query.includes('last_name=?')) return '1';
      if (query.includes('SELECT COUNT(*) FROM demographic WHERE demographic_no=?')) {
        return executed.some((e) => e.query.includes('DELETE FROM demographic WHERE')) ? '0' : '1';
      }
      return '0';
    },
    execute(query, params = []) {
      executed.push({ query: query.replace(/\s+/g, ' ').trim(), params });
    },
    dispose() {
      disposed = true;
    },
  };

  // Lab 55 existed in providerLabRoutingLock before the run; only lab 77 was introduced.
  // Also point documentStore at a non-existent path so removeOwnedLabFile throws.
  const state = {
    sql: fakeSql,
    marker: 'FAKE-PW0123456789ab',
    providerNo: '999998',
    patientNo: '42',
    formName: 'FAKE-PW OAuth clinical API run1',
    consumerKey: 'ck-test',
    labRunMarker: 'abcdef1234',
    labAccession: 'FAKEPW-abcdef1234',
    labFilePrefix: 'LabUpload.oauth-clinical-abcdef1234.xml.',
    initialLabLocks: new Set(['55']),
    documentStore: path.join(os.tmpdir(), 'carlos-nonexistent-docstore-for-test-99999'),
  };

  await assert.rejects(() => cleanup(state), /ENOENT/);
  assert.deepEqual(uploadPatternBindings, ['%abcdef1234%']);

  // Lab-linked measurementsExt/measurements, patient, eForm, and ServiceClient DB deletes must all have run.
  assert.ok(executed.some((e) => e.query.startsWith('DELETE FROM measurementsExt WHERE measurement_id IN')));
  assert.ok(executed.some((e) => e.query.startsWith('DELETE FROM measurements WHERE id IN')));
  assert.ok(executed.some((e) => e.query.startsWith('DELETE FROM demographic WHERE')));
  assert.ok(executed.some((e) => e.query.startsWith('DELETE FROM eform WHERE')));
  assert.ok(executed.some((e) => e.query.startsWith('DELETE FROM ServiceClient WHERE')));
  assert.equal(disposed, true);

  // providerLabRoutingLock delete must run after both providerLabRouting and patientLabRouting deletes,
  // guard against both routing tables, and target ONLY lab 77 (never pre-existing lab 55).
  const providerRoutingDeleteIdx = executed.findIndex((e) => e.query.includes('DELETE FROM providerLabRouting WHERE'));
  const patientRoutingDeleteIdx = executed.findIndex((e) => e.query.includes('DELETE FROM patientLabRouting'));
  const lockDeleteIdx = executed.findIndex((e) => e.query.includes('DELETE FROM providerLabRoutingLock'));
  assert.ok(providerRoutingDeleteIdx >= 0 && providerRoutingDeleteIdx < lockDeleteIdx);
  assert.ok(patientRoutingDeleteIdx >= 0 && patientRoutingDeleteIdx < lockDeleteIdx);
  const lockDeletes = executed.filter((e) => e.query.includes('DELETE FROM providerLabRoutingLock'));
  assert.equal(lockDeletes.length, 1);
  assert.deepEqual(lockDeletes[0].params, ['77']);
  assert.match(lockDeletes[0].query, /NOT EXISTS \(SELECT 1 FROM providerLabRouting/);
  assert.match(lockDeletes[0].query, /NOT EXISTS \(SELECT 1 FROM patientLabRouting/);
});

test('shouldRetainLabArchive_whenLabRowDbCleanupFails', async (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-lab-retain-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const owned = 'LabUpload.oauth-clinical-abcd1234.xml.1700000000';
  fs.writeFileSync(path.join(dir, owned), 'synthetic');

  const fakeSql = {
    rows(query) {
      if (query.includes('FROM fileUploadCheck')) throw new Error('database unavailable');
      return [];
    },
    value(query) {
      if (query.includes('FROM demographic WHERE demographic_no=?') && query.includes('last_name=?')) return '1';
      return '0';
    },
    execute() {},
    dispose() {},
  };

  const state = {
    sql: fakeSql,
    marker: 'FAKE-PW0123456789ab',
    providerNo: '999998',
    patientNo: '42',
    labRunMarker: 'abcd1234',
    labAccession: 'FAKEPW-abcd1234',
    labFilePrefix: 'LabUpload.oauth-clinical-abcd1234.xml.',
    documentStore: dir,
  };

  await assert.rejects(() => cleanup(state), /database unavailable/);
  assert.equal(fs.existsSync(path.join(dir, owned)), true,
    'Archive file must be retained when lab DB cleanup failed');
});

test('shouldCollectSqlDisposeError_andStillRemoveArchiveWhenLabRowsWereCleaned', async (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-lab-dispose-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const owned = 'LabUpload.oauth-clinical-abcd1234.xml.1700000000';
  fs.writeFileSync(path.join(dir, owned), 'synthetic');

  const fakeSql = {
    rows() { return []; },
    value(query) {
      if (query.includes('FROM demographic WHERE demographic_no=?') && query.includes('last_name=?')) return '1';
      return '0';
    },
    execute() {},
    dispose() { throw new Error('mysql client dispose failed'); },
  };

  const state = {
    browser: { close: async () => { throw new Error('browser close failed'); } },
    sql: fakeSql,
    marker: 'FAKE-PW0123456789ab',
    providerNo: '999998',
    patientNo: '42',
    labRunMarker: 'abcd1234',
    labAccession: 'FAKEPW-abcd1234',
    labFilePrefix: 'LabUpload.oauth-clinical-abcd1234.xml.',
    documentStore: dir,
  };

  await assert.rejects(() => cleanup(state), (err) => {
    assert.ok(err instanceof AggregateError);
    assert.equal(err.errors.length, 2);
    assert.match(err.message, /browser close failed/);
    assert.match(err.message, /mysql client dispose failed/);
    return true;
  });
  assert.equal(fs.existsSync(path.join(dir, owned)), false,
    'Archive file must still be removed after lab DB rows were cleaned even if sql.dispose() throws');
});

test('shouldCleanLabRowsAndArchive_evenWhenDemographicOwnershipFails', async (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-lab-indep-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const owned = 'LabUpload.oauth-clinical-abcd1234.xml.1700000000';
  fs.writeFileSync(path.join(dir, owned), 'synthetic');

  const executed = [];
  const fakeSql = {
    rows(query) {
      if (query.includes('FROM hl7TextInfo WHERE accessionNum')) return [['88']];
      return [];
    },
    value(query) {
      if (query.includes('last_name=?')) return '0';
      if (query.includes('SELECT COUNT(*) FROM demographic WHERE demographic_no=?')) return '1';
      return '0';
    },
    execute(query, params = []) {
      executed.push({ query: query.replace(/\s+/g, ' ').trim(), params });
    },
    dispose() {},
  };

  const state = {
    sql: fakeSql,
    marker: 'FAKE-PW0123456789ab',
    providerNo: '999998',
    patientNo: '42',
    consumerKey: 'ck-test',
    labRunMarker: 'abcd1234',
    labAccession: 'FAKEPW-abcd1234',
    labFilePrefix: 'LabUpload.oauth-clinical-abcd1234.xml.',
    documentStore: dir,
  };

  await assert.rejects(() => cleanup(state), /without this run's marker; cleanup stopped/);
  // Lab rows and archived file are cleaned because lab ownership is independent of demographic_no.
  assert.ok(executed.some((e) => e.query.includes('DELETE FROM hl7TextInfo WHERE lab_no IN')));
  assert.equal(fs.existsSync(path.join(dir, owned)), false);
  // Patient-dependent rows for unrelated demographic 42 are untouched.
  assert.ok(!executed.some((e) => e.query.includes('DELETE FROM demographic WHERE')));
  assert.ok(executed.some((e) => e.query.includes('DELETE FROM ServiceClient')));
});

test('shouldCleanMarkerOwnedDemographics_whenPatientNoWasNotRecordedOrFirstNameChanged', async () => {
  const deletedPatients = [];
  const fakeSql = {
    rows(query) {
      if (query.includes('SELECT demographic_no FROM demographic WHERE last_name=?')) {
        return [['42'], ['43']];
      }
      return [];
    },
    value() { return '0'; },
    execute(query, params = []) {
      if (query.includes('DELETE FROM demographic WHERE')) {
        deletedPatients.push(params[0]);
      }
    },
    dispose() {},
  };

  await cleanup({
    sql: fakeSql,
    marker: 'FAKE-PW0123456789ab',
  });

  assert.deepEqual(deletedPatients, ['42', '43']);
});

test('shouldRemoveOnlyOwnedLabFiles_andRefuseNonRegularLabEntries', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-lab-cleanup-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const owned = 'LabUpload.oauth-clinical-abcd1234.xml.1700000000';
  const unrelated = 'LabUpload.other-clinic.xml.1700000000';
  fs.writeFileSync(path.join(dir, owned), 'synthetic');
  fs.writeFileSync(path.join(dir, unrelated), 'keep');

  removeOwnedLabFile({ documentStore: dir, labFilePrefix: 'LabUpload.oauth-clinical-abcd1234.xml.' });

  assert.equal(fs.existsSync(path.join(dir, owned)), false);
  assert.equal(fs.existsSync(path.join(dir, unrelated)), true);

  const dirArtifact = 'LabUpload.oauth-clinical-abcd1234.xml.1700000001';
  fs.mkdirSync(path.join(dir, dirArtifact));
  assert.throws(
    () => removeOwnedLabFile({ documentStore: dir, labFilePrefix: 'LabUpload.oauth-clinical-abcd1234.xml.' }),
    /Refusing to remove non-file lab artifact/,
  );
});

test('shouldUpdateExistingOrFallbackRows_inEndpointRecorder', () => {
  const results = [];
  const { endpointRecords, recordEndpoint, recordFailure } = createEndpointRecorder(results);

  const fakeResp = { status: () => 200 };
  recordEndpoint('GET', '/ws/services/eforms/', fakeResp, 'direct fallback');
  assert.equal(results.length, 1);
  assert.equal(results[0].outcome, 'PASS');

  const transportRecord = { outcome: 'FAIL', method: 'GET', path: '/raw', status: 'n/a', verification: 'timed out' };
  const transportErr = Object.assign(new Error('timed out'), { endpointRecord: transportRecord });
  results.push(transportRecord);
  recordFailure('GET', '/ws/services/rx/drugs', undefined, transportErr, 'all drugs failed: timed out');
  assert.equal(results.length, 2);
  assert.equal(results[1].path, '/ws/services/rx/drugs');
  assert.equal(results[1].verification, 'all drugs failed: timed out');

  recordFailure('GET', '/ws/services/rxlookup/details', undefined, new Error('plain'), 'details failed');
  assert.equal(results.length, 3);
  assert.equal(results[2].status, 'n/a');
  assert.ok(endpointRecords instanceof WeakMap);
});

test('shouldCloseConsentPageAndScrubQueryTokens_whenConsentValidationFails', async () => {
  const endpointResults = [];
  const { endpointRecords, recordEndpoint } = createEndpointRecorder(endpointResults);
  let consentClosed = false;
  const fakeConsentPage = {
    on() {},
    async goto() {
      return { status: () => 200 };
    },
    locator() {
      return {
        async innerText() {
          throw new Error('Frame failed at https://127.0.0.1/carlos/ws/oauth/authorize?oauth_token=SECRET_REQ_TOKEN');
        },
      };
    },
    async close() {
      consentClosed = true;
    },
  };
  const authorize = createAuthorizer({
    state: {},
    app: (appPath) => appUrl(new URL('https://127.0.0.1/carlos'), appPath),
    anon: {
      async post() {
        return {
          status: () => 200,
          text: async () => 'oauth_token=SECRET_REQ_TOKEN&oauth_token_secret=SECRET_TS&oauth_callback_confirmed=true',
        };
      },
    },
    sessionContext: {
      async newPage() {
        return fakeConsentPage;
      },
    },
    recorder: { dialogs: [], unexpectedDialogs: [], consoleIssues: [], pageErrors: [], badResponses: [], requestFailures: [] },
    consumerKey: 'ck-test',
    consumerSecret: 'cs-test',
    endpointResults,
    endpointRecords,
    recordEndpoint,
  });

  await assert.rejects(
    () => authorize('measurement.read'),
    (err) => {
      assert.ok(!err.message.includes('SECRET_REQ_TOKEN'), 'Consent error must strip ?oauth_token query string');
      return true;
    },
  );
  assert.equal(consentClosed, true, 'Consent page must be closed in finally when consent assertions fail');
});

test('shouldRecordFailedOAuthHandshakeStatus_andDisableRedirects', async () => {
  const endpointResults = [];
  const { endpointRecords, recordEndpoint } = createEndpointRecorder(endpointResults);
  const postedCalls = [];
  const anon = {
    async post(url, options) {
      postedCalls.push({ url, options });
      return {
        status: () => 401,
        text: async () => 'oauth_problem=consumer_key_unknown',
      };
    },
  };
  const rootBase = new URL('http://127.0.0.1:8080/');
  const authorize = createAuthorizer({
    state: {},
    app: (appPath) => appUrl(rootBase, appPath),
    anon,
    sessionContext: {},
    recorder: {},
    consumerKey: 'ck-test',
    consumerSecret: 'cs-test',
    endpointResults,
    endpointRecords,
    recordEndpoint,
  });

  await assert.rejects(() => authorize('measurement.read'), /expected HTTP 200, got 401/);

  assert.equal(postedCalls.length, 1);
  assert.equal(postedCalls[0].url, 'http://127.0.0.1:8080/ws/oauth/initiate?scope=measurement.read');
  assert.equal(postedCalls[0].options.maxRedirects, 0);
  assert.equal(endpointResults.length, 1);
  assert.equal(endpointResults[0].method, 'POST');
  assert.equal(endpointResults[0].path, '/ws/oauth/initiate');
  assert.equal(endpointResults[0].status, 401);
  assert.equal(endpointResults[0].outcome, 'PENDING');
});

test('shouldDisableRedirectsSerializeJsonAndRedactTransportErrors_inSignedRequest', async () => {
  const endpointResults = [];
  const { endpointRecords } = createEndpointRecorder(endpointResults);
  const fetched = [];
  let shouldThrow = false;
  const anon = {
    async fetch(url, options) {
      fetched.push({ url, options });
      if (shouldThrow) {
        throw new Error('Request timed out; Authorization: OAuth oauth_token="LEAKED_TOKEN"');
      }
      return { status: () => 200 };
    },
  };
  const rootBase = new URL('http://127.0.0.1:8080/');
  const signedRequest = createSignedRequest({
    state: {},
    app: (appPath) => appUrl(rootBase, appPath),
    anon,
    consumerKey: 'ck-test',
    consumerSecret: 'cs-test',
    endpointResults,
    endpointRecords,
  });

  const response = await signedRequest(
    'POST',
    '/ws/services/measurements/42/new',
    { oauth_token: 'tok', oauth_token_secret: 'sec' },
    { type: 'BP', dataField: '120/80' },
  );
  assert.equal(response.status(), 200);
  assert.equal(fetched[0].url, 'http://127.0.0.1:8080/ws/services/measurements/42/new');
  assert.equal(fetched[0].options.maxRedirects, 0);
  assert.equal(fetched[0].options.headers['Content-Type'], 'application/json');
  assert.equal(fetched[0].options.data, '{"type":"BP","dataField":"120/80"}');

  shouldThrow = true;
  await assert.rejects(
    () => signedRequest('GET', '/ws/services/schedule/statuses', { oauth_token: 'tok', oauth_token_secret: 'sec' }),
    (err) => {
      assert.equal(err.message, 'GET /ws/services/schedule/statuses: timed out');
      assert.ok(!err.message.includes('LEAKED_TOKEN'));
      return true;
    },
  );
  assert.equal(endpointResults[1].outcome, 'FAIL');
});

test('shouldRethrowCancellationImmediately_inCheckDrugDetailsAndCheckRxReads', async () => {
  const cancelErr = new Error('interrupted by SIGINT');
  const cancellation = {
    throwIfCancelled() { throw cancelErr; },
    isCancellation(err) { return err === cancelErr; },
  };
  let recordedFailures = 0;
  const recordFailure = () => { recordedFailures += 1; };

  await assert.rejects(
    () => checkDrugDetails({
      signedRequest: async () => { throw cancelErr; },
      fullToken: {},
      recordEndpoint: () => {},
      recordFailure,
      cancellation,
    }, 10),
    (err) => err === cancelErr,
  );

  await assert.rejects(
    () => checkRxReads({
      signedRequest: async () => { throw cancelErr; },
      fullToken: {},
      recordEndpoint: () => {},
      recordFailure,
      patientNo: '42',
      cancellation,
    }),
    (err) => err === cancelErr,
  );
  assert.equal(recordedFailures, 0);
});

test('shouldRejectUnverifiedWorkflows_whenLabDocumentStoreOrStrictReleaseIsEnabled', async () => {
  const emptyRecorder = {
    badResponses: [], consoleIssues: [], dialogs: [], pageErrors: [], requestFailures: [], unexpectedDialogs: [],
  };
  const savedStore = process.env.LAB_UPLOAD_DOCUMENT_STORE;
  const savedStrict = process.env.CARLOS_STRICT_RELEASE;
  const savedOnly = process.env.OAUTH_CLINICAL_API_ONLY;
  const savedDisposable = process.env.CARLOS_DISPOSABLE_HOST;
  const savedExclusive = process.env.EXCLUSIVE;
  const savedMode = process.env.EXPECT_OAUTH_MODE;
  try {
    delete process.env.LAB_UPLOAD_DOCUMENT_STORE;
    delete process.env.CARLOS_STRICT_RELEASE;
    delete process.env.OAUTH_CLINICAL_API_ONLY;
    assert.deepEqual(
      finishRun({ recorder: emptyRecorder, endpointResults: [{ outcome: 'UNVERIFIED' }] }, { ok: true }),
      { ok: true },
    );

    process.env.LAB_UPLOAD_DOCUMENT_STORE = '/var/lib/carlos/documents';
    assert.throws(
      () => finishRun({ recorder: emptyRecorder, endpointResults: [{ outcome: 'UNVERIFIED' }] }, { ok: true }),
      /remained UNVERIFIED/,
    );

    delete process.env.LAB_UPLOAD_DOCUMENT_STORE;
    process.env.CARLOS_STRICT_RELEASE = 'true';
    assert.throws(
      () => finishRun({ recorder: emptyRecorder, endpointResults: [{ outcome: 'UNVERIFIED' }] }, { ok: true }),
      /remained UNVERIFIED/,
    );

    process.env.OAUTH_CLINICAL_API_ONLY = 'measurements';
    assert.throws(
      () => finishRun({ recorder: emptyRecorder, endpointResults: [] }, { ok: true }),
      /CARLOS_STRICT_RELEASE=true requires full oauth-clinical-api coverage/,
    );
    process.env.CARLOS_DISPOSABLE_HOST = 'true';
    process.env.EXCLUSIVE = '1';
    process.env.EXPECT_OAUTH_MODE = 'scoped';
    await assert.rejects(
      () => setUpRun({}),
      /CARLOS_STRICT_RELEASE=true requires full oauth-clinical-api coverage/,
    );
  } finally {
    if (savedStore === undefined) delete process.env.LAB_UPLOAD_DOCUMENT_STORE;
    else process.env.LAB_UPLOAD_DOCUMENT_STORE = savedStore;
    if (savedStrict === undefined) delete process.env.CARLOS_STRICT_RELEASE;
    else process.env.CARLOS_STRICT_RELEASE = savedStrict;
    if (savedOnly === undefined) delete process.env.OAUTH_CLINICAL_API_ONLY;
    else process.env.OAUTH_CLINICAL_API_ONLY = savedOnly;
    if (savedDisposable === undefined) delete process.env.CARLOS_DISPOSABLE_HOST;
    else process.env.CARLOS_DISPOSABLE_HOST = savedDisposable;
    if (savedExclusive === undefined) delete process.env.EXCLUSIVE;
    else process.env.EXCLUSIVE = savedExclusive;
    if (savedMode === undefined) delete process.env.EXPECT_OAUTH_MODE;
    else process.env.EXPECT_OAUTH_MODE = savedMode;
  }
});

test('shouldSelectValidBpInstruction_andFailClosedWhenEmptyOrAllAmbiguous', () => {
  const multiSql = {
    rows() {
      return [
        ['lying position', '6', '1'],
        ['sitting position', '6', '1'],
        ['standing position', '6', '1'],
      ];
    },
  };
  assert.equal(selectBpInstruction(multiSql, ''), 'sitting position');
  assert.equal(selectBpInstruction(multiSql, 'STANDING POSITION'), 'standing position');
  assert.throws(() => selectBpInstruction(multiSql, 'unknown position'), /not an unambiguous configured BP instruction/);

  const incompatible = { rows: () => [['sitting position', '', '0'], ['standing', '7', '0'], ['arm', '6', '1']] };
  assert.equal(selectBpInstruction(incompatible, ''), 'arm');
  assert.throws(() => selectBpInstruction(incompatible, 'standing'), /not an unambiguous configured/);
  assert.throws(() => selectBpInstruction({ rows: () => [['sitting', '', '0']] }, ''), /accepting 122/);

  const customOnlySql = {
    rows() {
      return [
        ['ambiguous', '6', '1'],
        ['ambiguous', '11'],
        ['left arm', '6', '1'],
        ['right arm', '6', '1'],
      ];
    },
  };
  assert.equal(selectBpInstruction(customOnlySql, ''), 'left arm');
  assert.throws(() => selectBpInstruction(customOnlySql, 'ambiguous'), /not an unambiguous configured BP instruction/);

  assert.throws(
    () => selectBpInstruction({ rows: () => [] }, ''),
    /Expected at least one configured BP measurement instruction/,
  );
  assert.throws(
    () => selectBpInstruction({ rows: () => [[null, '6'], ['', '11']] }, ''),
    /Expected at least one unambiguous configured BP measurement instruction/,
  );
});

test('shouldFailImmediately_whenScopeRefusedMeasurementCreateStillWritesToDatabase', async () => {
  const requests = [];
  const sql = {
    rows() {
      return [['sitting position', '6', '1']];
    },
    value(query) {
      // Simulate a regression where the refused 403 POST still inserted a second BP row.
      if (query.includes('COUNT(*)') && query.includes('comments=?')) return '1';
      if (query.includes('COUNT(*)')) return '2';
      return '0';
    },
  };
  const signedRequest = async (method, requestPath) => {
    requests.push({ method, requestPath });
    return {
      status: () => 403,
      text: async () => 'insufficient_scope',
    };
  };

  await assert.rejects(
    () => checkMeasurementWrite({
      sql,
      signedRequest,
      fullToken: { oauth_token: 'full', oauth_token_secret: 'fsec' },
      limitedToken: { oauth_token: 'lim', oauth_token_secret: 'lsec' },
      recordEndpoint: () => {},
      runMarker: 'abc123',
      patientNo: '42',
      measurementComment: 'fixture comment',
      measurementId: '100',
    }),
    /scope-refused measurement write still persisted a row/,
  );
  // Must stop right after the limited request, never sending the authorized request.
  assert.equal(requests.length, 1);
});

test('shouldSignOAuth1Requests_matchingRfc5849AndServerVerifierRules', () => {
  const sig = oauth1.oauthSignature({
    method: 'GET',
    url: 'http://photos.example.net/photos?file=vacation.jpg&size=original',
    oauthParams: {
      oauth_consumer_key: 'dpf43f3p2l4k3l03', // ggignore - RFC 5849 published test vector
      oauth_token: 'nnch734d00sl2jdk', // ggignore - RFC 5849 published test vector
      oauth_signature_method: 'HMAC-SHA1',
      oauth_timestamp: '1191242096',
      oauth_nonce: 'kllo9940pd9333jh', // ggignore - RFC 5849 published test vector
      oauth_version: '1.0',
      oauth_signature: 'ignored-existing-signature',
      REALM: 'https://photos.example.net/',
    },
    consumerSecret: 'kd94hf93k423kf44', // ggignore - RFC 5849 published test vector
    tokenSecret: 'pfkkdhi9sl3r4s00', // ggignore - RFC 5849 published test vector
  });
  assert.equal(sig, 'tR3+Ty81lMeYAr/Fid0kMTYa/WM='); // ggignore - RFC 5849 published vector signature

  // A raw '+' in a form-encoded query represents a space while %2B is a literal plus, matching
  // OAuth1SignatureVerifierImplementation.pctDecode; oauth_* query params are ignored.
  const baseOauth = {
    oauth_consumer_key: 'ck',
    oauth_nonce: 'n1',
    oauth_signature_method: 'HMAC-SHA1',
    oauth_timestamp: '1770000000',
    oauth_version: '1.0',
  };
  const sigLiteralPlus = oauth1.oauthSignature({
    method: 'GET',
    url: 'https://example.org:443/carlos/ws/services/rxlookup/search?string=a+b&oauth_token=rogue',
    oauthParams: baseOauth,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
  });
  const sigPercent2B = oauth1.oauthSignature({
    method: 'GET',
    url: 'https://EXAMPLE.ORG/carlos/ws/services/rxlookup/search?string=a%2Bb',
    oauthParams: baseOauth,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
  });
  const sigSpace = oauth1.oauthSignature({
    method: 'GET',
    url: 'https://example.org/carlos/ws/services/rxlookup/search?string=a%20b',
    oauthParams: baseOauth,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
  });
  assert.notEqual(sigLiteralPlus, sigPercent2B);
  assert.equal(sigLiteralPlus, sigSpace);

  // Non-default port is preserved in signatureBaseUri while default ports 80/443 are stripped.
  assert.equal(oauth1.signatureBaseUri('https://Example.ORG:443/carlos/ws'), 'https://example.org/carlos/ws');
  assert.equal(oauth1.signatureBaseUri('http://Example.ORG:80/carlos/ws'), 'http://example.org/carlos/ws');
  assert.equal(oauth1.signatureBaseUri('https://Example.ORG:8443/carlos/ws?x=1'), 'https://example.org:8443/carlos/ws');

  // Form-urlencoded body parameters join the base string across object, URLSearchParams, and string inputs,
  // while oauth_* body keys are excluded.
  const sigFormObject = oauth1.oauthSignature({
    method: 'POST',
    url: 'https://example.org/carlos/ws/services/form',
    oauthParams: baseOauth,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
    formParams: { tag: ['b', 'a'], note: 'one two', oauth_token: 'ignored' },
  });
  const sigFormEncoded = oauth1.oauthSignature({
    method: 'POST',
    url: 'https://example.org/carlos/ws/services/form',
    oauthParams: baseOauth,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
    formParams: 'tag=a&tag=b&note=one+two&oauth_signature=ignored',
  });
  assert.equal(sigFormObject, sigFormEncoded);

  const header = oauth1.oauthHeader({
    method: 'POST',
    url: 'https://example.org/carlos/ws/services/form?pct=50%25&raw=50%',
    consumerKey: 'ck',
    consumerSecret: 'cs',
    token: 'tok',
    tokenSecret: 'ts',
    extra: { oauth_signature: 'must-be-ignored', oauth_verifier: undefined, realm: 'Example', custom_null: null },
    formParams: new URLSearchParams({ a: '1' }),
  });
  assert.match(header, /^OAuth /);
  assert.ok(!header.includes('must-be-ignored'));
  assert.ok(!header.includes('undefined'));
  assert.ok(!header.includes('custom_null'));
  assert.ok(!header.toLowerCase().includes('realm='));

  // Non-hex '%' in raw query strings is retained literally (matching Java pctDecode) rather than throwing URIError.
  assert.equal(oauth1.strictPctDecode('50%'), '50%');
  assert.equal(oauth1.strictPctDecode('%41%G0'), 'A%G0');
  assert.equal(oauth1.strictPctDecode('%C3%A9+1'), 'é 1');
  assert.throws(() => oauth1.strictPctDecode('%C3'), TypeError);

  // Map/iterable array values flatten identically to plain object array values and omit undefined/null entries.
  const sigFromMap = oauth1.oauthSignature({
    method: 'POST',
    url: 'https://example.org/carlos/ws/services/form',
    oauthParams: { ...baseOauth, optional_undef: undefined },
    consumerSecret: 'cs',
    tokenSecret: 'ts',
    formParams: new Map([['tag', ['b', 'a']], ['note', 'one two'], ['omitted', undefined]]),
  });
  assert.equal(sigFromMap, sigFormObject);
});

test('shouldStripReadOnlyLookupCollections_fromDemographicUpdatePayloadAndSupportOsSignalAudit', async () => {
  const { demographicUpdatePayload } = require('./oauth-clinical-api-playwright-checks');
  const { usesOsSignalCheckpoints } = require('./signal-cleanup-audit');
  const { exemptArguments } = require('./lib/waf-exclusion-rules');
  const previousMode = process.env.EXPECT_OAUTH_MODE;
  let restSurfaces;
  try {
    process.env.EXPECT_OAUTH_MODE = 'scoped';
    restSurfaces = require('./oauth-rest-surfaces-playwright-checks');
  } finally {
    if (previousMode === undefined) delete process.env.EXPECT_OAUTH_MODE;
    else process.env.EXPECT_OAUTH_MODE = previousMode;
  }

  const fullGetDto = {
    demographicNo: 42,
    firstName: 'FAKE-Original',
    lastName: 'FAKE-PW123456',
    sex: 'F',
    doctors: [{ providerNo: '999998', comments: '<xml_p_specialty_code>00</xml_p_specialty_code>' }],
    nurses: [{ providerNo: '999997' }],
    midwives: [],
    referralDoctors: [{ id: 1, annotation: 'select * from notes' }],
    waitingListNames: [{ id: 1 }],
    patientStatusList: [{ value: 'AC' }],
    rosterStatusList: [{ value: 'RO' }],
    provider: { providerNo: '999998' },
  };
  const stripped = demographicUpdatePayload(fullGetDto, { firstName: 'FAKE-OAuth Updated' });
  assert.deepEqual(stripped, {
    demographicNo: 42,
    firstName: 'FAKE-OAuth Updated',
    lastName: 'FAKE-PW123456',
    sex: 'F',
  });
  assert.equal(fullGetDto.firstName, 'FAKE-Original', 'original GET DTO must not be mutated in place');

  // Both OAuth Playwright checks must register realSignalCheckpoints: true for signal-cleanup-audit --delivery os.
  const clinicalSrc = fs.readFileSync(path.join(__dirname, 'oauth-clinical-api-playwright-checks.js'), 'utf8');
  const surfacesSrc = fs.readFileSync(path.join(__dirname, 'oauth-rest-surfaces-playwright-checks.js'), 'utf8');
  assert.equal(usesOsSignalCheckpoints(clinicalSrc), true);
  assert.equal(usesOsSignalCheckpoints(surfacesSrc), true);

  // oauth-rest-surfaces readJson redacts invalid response bodies instead of leaking V8 SyntaxError snippets.
  await assert.rejects(
    () => restSurfaces.readJson({ status: () => 200, text: async () => '<html>SENSITIVE-SURNAME</html>' }, 'GET /demographics/1'),
    (err) => err.message === 'GET /demographics/1 returned invalid JSON (HTTP 200)' && !err.message.includes('SENSITIVE'),
  );

  // WAF Rules 1069 (POST /eform/json) and 1070 (PUT /eform/{id}/json) bind each method to its path.
  const beforeCrs = path.join(__dirname, '..', 'debian', 'assets', 'modsecurity', 'REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf');
  const rule1069 = exemptArguments(beforeCrs).get('1069');
  const rule1070 = exemptArguments(beforeCrs).get('1070');
  assert.ok(rule1069 && rule1070, 'expected WAF rules 1069 and 1070 in exemptArguments');
  assert.deepEqual([...rule1069.methods], ['POST']);
  assert.deepEqual([...rule1070.methods], ['PUT']);

  // strictPctDecode preserves leading and interior U+FEFF (%EF%BB%BF) instead of stripping a BOM, keeping signatures distinct.
  const { strictPctDecode, oauthSignature } = require('./lib/oauth1-signing');
  assert.equal(strictPctDecode('%EF%BB%BFab'), '\uFEFFab');
  assert.equal(strictPctDecode('a%EF%BB%BFb'), 'a\uFEFFb');
  const feffOAuthParams = {
    oauth_consumer_key: 'ck',
    oauth_token: 'tk',
    oauth_signature_method: 'HMAC-SHA1',
    oauth_timestamp: '1770000000',
    oauth_nonce: 'n-feff',
    oauth_version: '1.0',
  };
  const sigWithLeadingFeff = oauthSignature({
    method: 'GET',
    url: 'https://clinic.example/ws/services/demographics/quickSearch?query=%EF%BB%BFab',
    oauthParams: feffOAuthParams,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
  });
  const sigWithoutFeff = oauthSignature({
    method: 'GET',
    url: 'https://clinic.example/ws/services/demographics/quickSearch?query=ab',
    oauthParams: feffOAuthParams,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
  });
  const sigControlSame = oauthSignature({
    method: 'GET',
    url: 'https://clinic.example/ws/services/demographics/quickSearch?query=ab',
    oauthParams: feffOAuthParams,
    consumerSecret: 'cs',
    tokenSecret: 'ts',
  });
  assert.equal(sigWithoutFeff, sigControlSame);
  assert.notEqual(sigWithLeadingFeff, sigWithoutFeff);

  // deterministicObservedEpochMillis must always lie strictly in the past even on Jan 1–15 UTC.
  const {
    deterministicObservedEpochMillis,
    settleUncertainLabUpload,
    applyLabUploadResponseUncertainty,
  } = require('./oauth-clinical-api-playwright-checks');
  for (const isoNow of [
    '2027-01-01T00:00:00.000Z',
    '2027-01-15T11:54:59.000Z',
    '2026-07-15T00:00:00.000Z',
    '2026-11-01T05:30:00.000Z',
  ]) {
    const now = new Date(isoNow);
    const observed = deterministicObservedEpochMillis(now);
    assert.ok(observed < now.getTime() - 86_400_000, `expected past timestamp for ${isoNow}, got ${observed}`);
    assert.equal(observed % 1000, 0);
  }

  // Timeout/disconnect 4xx (408/444/460/499), non-200 2xx (202), and 5xx responses (500/502/503/504/524)
  // must preserve labUploadUncertain=true so cleanup runs settleUncertainLabUpload before deleting lab
  // rows or archives, while 200, 3xx redirects, and synchronous pre-commit 4xx rejections (including 429) clear it.
  for (const uncertainStatus of [0, 202, 408, 444, 460, 499, 500, 502, 503, 504, 524]) {
    const gwState = { labUploadUncertain: true };
    applyLabUploadResponseUncertainty(gwState, { status: () => uncertainStatus });
    assert.equal(gwState.labUploadUncertain, true, `status ${uncertainStatus} must keep labUploadUncertain=true`);
  }
  for (const settledStatus of [200, 301, 302, 307, 308, 400, 401, 403, 409, 413, 422, 429, 431]) {
    const okState = { labUploadUncertain: true };
    applyLabUploadResponseUncertainty(okState, { status: () => settledStatus });
    assert.equal(okState.labUploadUncertain, false, `status ${settledStatus} must clear labUploadUncertain=false`);
  }

  // End-to-end 504 gateway response -> cleanup must run settleUncertainLabUpload before deleting rows/archive.
  const gwDocDir = fs.mkdtempSync(path.join(os.tmpdir(), 'lab-gw504-'));
  try {
    const archivedFile = path.join(gwDocDir, 'LabUpload.oauth-clinical-a1b2504.xml.1');
    fs.writeFileSync(archivedFile, '<messages/>');
    let gwPolls = 0;
    let deletedAfterSettle = false;
    const gw504State = {
      labAccession: 'FAKEPW-a1b2504',
      labRunMarker: 'a1b2504',
      labFilePrefix: 'LabUpload.oauth-clinical-a1b2504.xml.',
      documentStore: gwDocDir,
      labUploadUncertain: true,
      labUploadSettleTimeoutMs: 5000,
      labUploadSettlePollMs: 5,
      sql: {
        rows(query) {
          if (query.includes('FROM hl7TextInfo')) {
            return deletedAfterSettle ? [] : [['91']];
          }
          return [];
        },
        value(query) {
          if (query.includes('COUNT(*) FROM hl7TextInfo')) {
            if (deletedAfterSettle) return '0';
            gwPolls += 1;
            return gwPolls >= 3 ? '1' : '0';
          }
          if (query.includes('COUNT(*) FROM fileUploadCheck')) {
            return deletedAfterSettle ? '0' : (gwPolls >= 3 ? '1' : '0');
          }
          return '0';
        },
        execute(query) {
          if (query.startsWith('DELETE FROM hl7TextInfo')) {
            assert.ok(gwPolls >= 3, 'cleanup deleted hl7TextInfo before uncertain 504 upload settled');
            deletedAfterSettle = true;
          }
        },
        dispose() {},
      },
    };
    applyLabUploadResponseUncertainty(gw504State, { status: () => 504 });
    assert.equal(gw504State.labUploadUncertain, true);
    await cleanup(gw504State);
    assert.ok(gwPolls >= 3);
    assert.equal(gw504State.labUploadUncertain, false);
    assert.equal(fs.existsSync(archivedFile), false);
  } finally {
    fs.rmSync(gwDocDir, { recursive: true, force: true });
  }

  // settleUncertainLabUpload waits until committed rows appear and refuses when outcome remains unknown.
  let pollTurn = 0;
  const settlingState = {
    labAccession: 'FAKEPW-settle1',
    labRunMarker: 'settle1',
    labUploadUncertain: true,
    labUploadSettleTimeoutMs: 5000,
    labUploadSettlePollMs: 5,
  };
  await settleUncertainLabUpload({
    value() {
      pollTurn += 1;
      return pollTurn >= 3 ? '1' : '0';
    },
  }, settlingState);
  assert.equal(settlingState.labUploadUncertain, false);

  const unsettledState = {
    labAccession: 'FAKEPW-unsettled',
    labRunMarker: 'unsettled',
    labUploadUncertain: true,
    labUploadSettleTimeoutMs: 20,
    labUploadSettlePollMs: 5,
  };
  await assert.rejects(
    () => settleUncertainLabUpload({ value: () => '0' }, unsettledState),
    /Uncertain HL7 lab upload did not settle/,
  );
  assert.equal(unsettledState.labUploadUncertain, true);

  // exemptArguments intersects chained REQUEST_METHOD links and rejects ungrouped/unsupported operators.
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'waf-exempt-test-'));
  try {
    const intersected = path.join(tmpDir, 'intersected.conf');
    fs.writeFileSync(intersected, [
      'SecRule REQUEST_FILENAME "@rx ^/carlos/ws/rs/eform/json(?:[;?]|$)" "id:9000,phase:1,pass,nolog,chain"',
      '    SecRule REQUEST_METHOD "@rx ^(?:POST|PUT)$" "t:none,chain"',
      '    SecRule REQUEST_METHOD "@streq POST" "t:none,ctl:ruleRemoveTargetByTag=attack-xss;ARGS:json.formHtml"',
    ].join('\n'));
    assert.deepEqual([...exemptArguments(intersected).get('9000').methods], ['POST']);

    const contradictory = path.join(tmpDir, 'contradictory.conf');
    fs.writeFileSync(contradictory, fs.readFileSync(intersected, 'utf8').replace('@rx ^(?:POST|PUT)$', '@streq PUT'));
    const impossible = exemptArguments(contradictory).get('9000');
    assert.equal(impossible.hasMethodLink, true);
    assert.equal(impossible.methods.size, 0);

    const ungrouped = path.join(tmpDir, 'ungrouped.conf');
    fs.writeFileSync(ungrouped, [
      'SecRule REQUEST_FILENAME "@rx ^/carlos/ws/rs/eform/json(?:[;?]|$)" "id:9001,phase:2,pass,nolog,chain"',
      '    SecRule REQUEST_METHOD "@rx ^POST|PUT$" "t:none,ctl:ruleRemoveTargetByTag=attack-xss;ARGS:json.formHtml"',
    ].join('\n'));
    assert.throws(() => exemptArguments(ungrouped), /unsupported REQUEST_METHOD operator/);

    const unknownOp = path.join(tmpDir, 'unknown-op.conf');
    fs.writeFileSync(unknownOp, [
      'SecRule REQUEST_FILENAME "@rx ^/carlos/ws/rs/eform/json(?:[;?]|$)" "id:9002,phase:2,pass,nolog,chain"',
      '    SecRule REQUEST_METHOD "@pm POST PUT" "t:none,ctl:ruleRemoveTargetByTag=attack-xss;ARGS:json.formHtml"',
    ].join('\n'));
    assert.throws(() => exemptArguments(unknownOp), /unsupported REQUEST_METHOD operator/);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('shouldRejectMissingOrDuplicateAuditActions_whenCheckingDatedMeasurementRetry', async () => {
  const create = 'MeasurementManager.addMeasurement';
  const retry = 'MeasurementManager.addMeasurementUnlessStored.existing';
  for (const [createCount, retryCount, expectedRequests, failure] of [
    ['0', '1', 2, /create audit/],
    ['1', '0', 3, /retry audit/],
    ['2', '1', 2, /create audit/],
    ['1', '2', 3, /retry audit/],
  ]) {
    let requests = 0;
    const sql = {
      rows: () => [['sitting position', '6', '1']],
      value(query, parameters) {
        if (query.includes('FROM log')) {
          assert.match(query, /action\s*=\s*\?/);
          assert.deepEqual(parameters.slice(0, 2), ['42', '101']);
          const action = parameters[2];
          assert.ok([create, retry].includes(action));
          if (action === create) return createCount;
          return requests === 2 ? '0' : retryCount;
        }
        if (query.includes('comments=?')) return '0';
        return requests === 1 ? '1' : '2';
      },
    };
    const signedRequest = async (method, route, token, payload) => {
      requests += 1;
      assert.equal(method, 'POST');
      assert.equal(route, '/ws/services/measurements/42/new');
      if (requests === 1) return { status: () => 403, text: async () => 'insufficient_scope' };
      return {
        status: () => 200,
        json: async () => ({
          ...payload, id: 101, demographicId: 42, dateObserved: Math.floor(payload.dateObserved / 1000) * 1000,
        }),
      };
    };
    await assert.rejects(checkMeasurementWrite({
      sql, signedRequest, recordEndpoint: () => {}, patientNo: '42', measurementId: '100', runMarker: 'audit',
    }), failure);
    assert.equal(requests, expectedRequests);
  }
});

test('shouldWaitForAnUncertainPatientCreate_andRequireReconciliationOnTimeout', async () => {
  const { findOwnedPatients } = require('./oauth-clinical-api-playwright-checks');
  const state = { marker: 'FAKE-PW-owned', patientCreateUncertain: true, patientSettlePollMs: 1 };
  let polls = 0;
  const sql = {
    rows(query, params) {
      assert.match(query, /last_name=\?/);
      assert.deepEqual(params, [state.marker]);
      return ++polls === 2 ? [['42']] : [];
    },
  };
  assert.deepEqual(await findOwnedPatients(sql, state), [['42']]);
  assert.equal(polls, 2);
  await assert.rejects(findOwnedPatients(sql, { ...state, patientSettleTimeoutMs: 0 }), /Reconcile the fixture/);
  assert.deepEqual(await findOwnedPatients(sql, { ...state, patientCreateUncertain: false }), []);
});
