#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute it and/or modify it under version 2 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Exercise the OAuth clinical API workflows an external client relies on against a running,
 * disposable CARLOS EMR deployment. This is intentionally a live check: CXF
 * local-transport tests cannot verify the OAuth handshake, scope enforcement,
 * database persistence, or deployed routing.
 *
 * The check owns one synthetic patient, two BP measurements (a SQL fixture and,
 * when the measurement-write group runs, the API reading), one synthetic
 * medication/prescription, one eForm template, OAuth clients, and their issued
 * credentials. Cleanup removes only rows keyed by the unique run markers,
 * including when a request fails part-way through or the run is interrupted
 * (SIGINT/SIGTERM stop the run before its next request; runCheck then runs
 * cleanup). It requires
 * CARLOS_DISPOSABLE_HOST=true, EXCLUSIVE=1, and EXPECT_OAUTH_MODE=scoped.
 *
 * Measurement rows are immutable. The REST write operation records a separate
 * new measurement for the patient and leaves previous readings unchanged.
 * The eForm REST API manages templates, not completed patient eForm instances.
 */
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const {
  SkipCheck, appUrl, assert, assertNotErrorPage, assertStrictPage, createRecorder, createSqlRunner,
  insertId, launchBrowser, login, newContext, readConfig, wireStrictPage, withoutQueryStrings,
} = require('./lib/playwright-harness');
const legacyHarness = require('./lib/legacy-check');
const { oauthHeader, pct } = require('./lib/oauth1-signing');

const API_TEST_GROUPS = new Set([
  'demographics', 'measurements', 'measurements.read', 'measurements.write',
  'labs', 'rxlookup', 'rx', 'schedule', 'eforms', 'eforms.templates',
]);
const REQUIRED_SCOPES = [
  'demographic.read', 'demographic.write', 'measurement.read', 'measurement.write',
  'eform.read', 'eform.write', 'lab.read', 'lab.write',
  'rx.read', 'rx.write', 'schedule.read', 'schedule.write',
].join(' ');
const LIMITED_SCOPES = 'demographic.read measurement.read';
const DEMOGRAPHIC_READONLY_LOOKUPS = Object.freeze([
  'doctors', 'nurses', 'midwives', 'referralDoctors',
  'waitingListNames', 'patientStatusList', 'rosterStatusList', 'provider',
]);

function responsePathname(rawUrl) {
  try {
    return new URL(String(rawUrl)).pathname;
  } catch {
    return '';
  }
}

function demographicUpdatePayload(dto, overrides = {}) {
  const copy = { ...dto, ...overrides };
  for (const key of DEMOGRAPHIC_READONLY_LOOKUPS) delete copy[key];
  return copy;
}

function resolveCancellation(state, cancellation) {
  if (cancellation) return cancellation;
  if (state && state.cancellation) return state.cancellation;
  if (state && typeof state.throwIfCancelled === 'function') {
    return {
      throwIfCancelled: () => state.throwIfCancelled(),
      isCancellation: () => false,
    };
  }
  return null;
}

function getApiOnly() {
  return process.env.OAUTH_CLINICAL_API_ONLY?.trim().toLowerCase() || '';
}

function shouldRun(group, apiOnly = getApiOnly()) {
  return !apiOnly || apiOnly === 'all' || apiOnly === group;
}

function formFields(body) {
  return Object.fromEntries(new URLSearchParams(body.trim()));
}

async function expectStatus(response, expected, label) {
  assert(response.status() === expected, `${label}: expected HTTP ${expected}, got ${response.status()}`);
}

/**
 * Parses a JSON API response without allowing V8 SyntaxError messages to quote raw HTML/body text
 * (which could carry PHI or server internals) into failure diagnostics.
 */
async function readJson(response, label) {
  try {
    return await response.json();
  } catch {
    throw new Error(`${label}: response was not valid JSON (HTTP ${response.status()})`);
  }
}

async function expectSuccessJson(response, label) {
  await expectStatus(response, 200, label);
  const json = await readJson(response, label);
  assert(json && json.status === 'SUCCESS' && json.body != null, `${label}: API did not return a SUCCESS response`);
  return json.body;
}

async function expectInsufficientScope(response, label) {
  await expectStatus(response, 403, label);
  assert((await response.text()).trim() === 'insufficient_scope', `${label}: OAuth did not refuse with insufficient_scope`);
}

function sqlId(value, label) {
  assert(/^[1-9]\d*$/.test(String(value)), `${label} is not a positive numeric id`);
  return String(value);
}

function safeErrorCode(value) {
  return typeof value === 'string' && /^[A-Z0-9_]{1,64}$/.test(value) ? value : 'unexpected';
}

function printEndpointResults(results) {
  const rows = results.map(({ outcome, method, path: endpointPath, status, verification }) => ({
    outcome,
    endpoint: `${method} ${endpointPath}`,
    http: status,
    verification,
  }));
  const widths = {
    outcome: Math.max('RESULT'.length, ...rows.map((row) => row.outcome.length)),
    endpoint: Math.max('ENDPOINT'.length, ...rows.map((row) => row.endpoint.length)),
    http: Math.max('HTTP'.length, ...rows.map((row) => String(row.http).length)),
  };
  const line = (row) => `${row.outcome.padEnd(widths.outcome)}  `
    + `${row.endpoint.padEnd(widths.endpoint)}  `
    + `${String(row.http).padEnd(widths.http)}  ${row.verification}`;
  console.log('\nOAuth clinical API endpoint results');
  console.log(line({ outcome: 'RESULT', endpoint: 'ENDPOINT', http: 'HTTP', verification: 'VERIFICATION' }));
  console.log(rows.map(line).join('\n'));
  console.log(`\n${rows.filter((row) => row.outcome === 'PASS').length} passed; `
    + `${rows.filter((row) => row.outcome === 'GAP').length} capability gaps; `
    + `${rows.filter((row) => row.outcome === 'UNVERIFIED').length} workflows unverified; `
    + `${rows.filter((row) => row.outcome === 'FAIL').length} failed.`);
}

function removeOwnedLabFile(state) {
  if (!state.documentStore || !state.labFilePrefix) return;
  const root = fs.realpathSync(state.documentStore);
  const ownedFiles = () => fs.readdirSync(root)
    .filter((name) => name.startsWith(state.labFilePrefix)
      && /^LabUpload\.oauth-clinical-[A-Fa-f0-9]+\.xml\.\d+$/.test(name));
  for (const name of ownedFiles()) {
    const file = path.join(root, name);
    assert(fs.lstatSync(file).isFile(), `Refusing to remove non-file lab artifact ${name}`);
    fs.unlinkSync(file);
  }
  assert(ownedFiles().length === 0, 'The owned synthetic HL7 upload file was not removed');
}

function cleanOwnedLabRows(sql, state) {
  const filePattern = state.labFilePrefix
    ? `%${state.labRunMarker}%`
    : null;
  const fileUploadIds = filePattern
    ? sql.rows(
        'SELECT id FROM fileUploadCheck WHERE filename LIKE ?',
        [filePattern],
      )
        .map(([uploadId]) => uploadId)
        .filter((uploadId) => /^[1-9]\d*$/.test(uploadId))
    : [];
  const fileUploadIdPlaceholders = fileUploadIds.map(() => '?').join(',');
  const uploadedLabIds = fileUploadIds.length
    ? sql.rows(
        `SELECT lab_id FROM hl7TextMessage
          WHERE fileUploadCheck_id IN (${fileUploadIdPlaceholders})`,
        fileUploadIds,
      )
        .map(([labId]) => labId)
        .filter((labId) => /^[1-9]\d*$/.test(labId))
    : [];
  const labIds = [...new Set([
    ...sql.rows(
      'SELECT lab_no FROM hl7TextInfo WHERE accessionNum=?',
      [state.labAccession],
    )
      .map(([labNo]) => labNo)
      .filter((labNo) => /^[1-9]\d*$/.test(labNo)),
    ...uploadedLabIds,
  ])];

  if (labIds.length) {
    const labIdPlaceholders = labIds.map(() => '?').join(',');
    const measurementIds = [...new Set(
      sql.rows(
        `SELECT measurement_id FROM measurementsExt
          WHERE keyval='lab_no' AND val IN (${labIdPlaceholders})`,
        labIds,
      )
        .map(([measurementId]) => measurementId)
        .filter((measurementId) => /^[1-9]\d*$/.test(measurementId)),
    )];

    if (measurementIds.length) {
      const measurementPlaceholders = measurementIds.map(() => '?').join(',');
      sql.execute(
        `DELETE FROM measurementsExt
          WHERE measurement_id IN (${measurementPlaceholders})`,
        measurementIds,
      );
      sql.execute(
        `DELETE FROM measurements
          WHERE id IN (${measurementPlaceholders})`,
        measurementIds,
      );
    }

    sql.execute(
      `DELETE FROM providerLabRouting
        WHERE lab_type='HL7' AND lab_no IN (${labIdPlaceholders})`,
      labIds,
    );
    sql.execute(
      `DELETE FROM patientLabRouting
        WHERE lab_type='HL7' AND lab_no IN (${labIdPlaceholders})`,
      labIds,
    );
    // providerLabRoutingLock is keyed by a bare lab_no shared across lab types and
    // serializes both providerLabRouting and patientLabRouting. Remove only lock rows
    // that did not exist in the pre-upload snapshot and that no remaining routing row
    // of any type still uses.
    if (state.initialLabLocks instanceof Set) {
      const introducedLocks = labIds.filter((labNo) => !state.initialLabLocks.has(String(labNo)));
      if (introducedLocks.length) {
        const lockPlaceholders = introducedLocks.map(() => '?').join(',');
        sql.execute(
          `DELETE FROM providerLabRoutingLock
            WHERE lab_no IN (${lockPlaceholders})
              AND NOT EXISTS (SELECT 1 FROM providerLabRouting r
                WHERE r.lab_no = providerLabRoutingLock.lab_no)
              AND NOT EXISTS (SELECT 1 FROM patientLabRouting p
                WHERE p.lab_no = providerLabRoutingLock.lab_no)`,
          introducedLocks,
        );
        assert(
          sql.value(
            `SELECT COUNT(*) FROM providerLabRoutingLock
              WHERE lab_no IN (${lockPlaceholders})
                AND NOT EXISTS (SELECT 1 FROM providerLabRouting r
                  WHERE r.lab_no = providerLabRoutingLock.lab_no)
                AND NOT EXISTS (SELECT 1 FROM patientLabRouting p
                  WHERE p.lab_no = providerLabRoutingLock.lab_no)`,
            introducedLocks,
          ) === '0',
          'The owned providerLabRoutingLock rows were not removed',
        );
      }
    }
    sql.execute(
      `DELETE FROM hl7TextInfo WHERE lab_no IN (${labIdPlaceholders})`,
      labIds,
    );
    sql.execute(
      `DELETE FROM hl7TextMessage WHERE lab_id IN (${labIdPlaceholders})`,
      labIds,
    );
  }

  if (state.labFilePrefix) {
    sql.execute(
      'DELETE FROM fileUploadCheck WHERE filename LIKE ?',
      [filePattern],
    );
    assert(
      sql.value(
        'SELECT COUNT(*) FROM fileUploadCheck WHERE filename LIKE ?',
        [filePattern],
      ) === '0',
      'The owned synthetic HL7 upload bookkeeping row was not removed',
    );

    if (fileUploadIds.length) {
      assert(
        sql.value(
          `SELECT COUNT(*) FROM hl7TextMessage
            WHERE fileUploadCheck_id IN (${fileUploadIdPlaceholders})`,
          fileUploadIds,
        ) === '0',
        'The owned synthetic HL7 message rows were not removed',
      );

      if (uploadedLabIds.length) {
        const uploadedLabPlaceholders = uploadedLabIds.map(() => '?').join(',');
        assert(
          sql.value(
            `SELECT COUNT(*) FROM hl7TextInfo
              WHERE lab_no IN (${uploadedLabPlaceholders})`,
            uploadedLabIds,
          ) === '0',
          'The owned synthetic HL7 lab information rows were not removed',
        );
      }
    }
  }

  assert(
    sql.value(
      'SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=?',
      [state.labAccession],
    ) === '0',
    'The owned synthetic HL7 lab rows were not removed',
  );
}

// Timeout/disconnect 4xx statuses (408 Request Timeout, nginx 444 No Response, ALB 460 client
// disconnect before origin finished, nginx 499 Client Closed Request), non-200 2xx responses (such
// as 202 Accepted), and all 5xx responses (e.g. 500, 502, 503, 504, 52x) do not prove whether
// Tomcat's synchronous hl7LabUpload handler finished or is still committing upstream. Clear the
// uncertainty flag only on HTTP 200, 3xx redirects (createSignedRequest sets maxRedirects: 0), or
// synchronous pre-commit 4xx rejections (including 429 from nginx limit_req / RateLimitFilter).
const UNCERTAIN_LAB_UPLOAD_4XX_STATUSES = new Set([408, 444, 460, 499]);

function applyLabUploadResponseUncertainty(state, response) {
  if (isSettledResponse(response)) state.labUploadUncertain = false;
}

function isSettledResponse(response) {
  const status = response && typeof response.status === 'function' ? response.status() : 0;
  if (!Number.isInteger(status)) return false;
  const isRedirect = status >= 300 && status < 400;
  const isSettledClientRejection = status >= 400 && status < 500
    && !UNCERTAIN_LAB_UPLOAD_4XX_STATUSES.has(status);
  return status === 200 || isRedirect || isSettledClientRejection;
}

/**
 * Waits for an HL7 upload whose outcome is uncertain (lost in transport or answered with an
 * upstream/gateway error such as 502/503/504 before origin completion is known) to reach a
 * committed or discarded state before cleanup deletes lab rows or unlinks the archived file.
 */
async function settleUncertainLabUpload(sql, state) {
  const timeoutMs = Number.isFinite(state.labUploadSettleTimeoutMs) ? state.labUploadSettleTimeoutMs : 15000;
  const pollMs = Number.isFinite(state.labUploadSettlePollMs) ? state.labUploadSettlePollMs : 250;
  const deadline = Date.now() + Math.max(0, timeoutMs);
  let sawStagedArtifact = false;
  for (;;) {
    const labCount = Number(sql.value(
      'SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=?',
      [state.labAccession],
    ));
    const uploadCount = state.labRunMarker
      ? Number(sql.value('SELECT COUNT(*) FROM fileUploadCheck WHERE filename LIKE ?', [`%${state.labRunMarker}%`]))
      : 0;
    const stagedFiles = (state.documentStore && state.labFilePrefix && fs.existsSync(state.documentStore))
      ? fs.readdirSync(state.documentStore).filter((name) => name.startsWith(state.labFilePrefix))
      : [];
    sawStagedArtifact = sawStagedArtifact || stagedFiles.length > 0 || uploadCount > 0;
    if (labCount > 0 && (!state.labRunMarker || uploadCount > 0)) {
      state.labUploadUncertain = false;
      return;
    }
    if (sawStagedArtifact && stagedFiles.length === 0 && uploadCount === 0 && labCount === 0) {
      state.labUploadUncertain = false;
      return;
    }
    if (Date.now() >= deadline) {
      throw new Error(
        'Uncertain HL7 lab upload did not settle. Retire the disposable host and document store before reuse.',
      );
    }
    await new Promise((resolve) => setTimeout(resolve, pollMs));
  }
}

async function findOwnedPatients(sql, state) {
  const deadline = Date.now() + (state.patientSettleTimeoutMs ?? 15000);
  for (;;) {
    const rows = sql.rows('SELECT demographic_no FROM demographic WHERE last_name=?', [state.marker]);
    if (rows.length || !state.patientCreateUncertain) return rows;
    if (Date.now() >= deadline) {
      throw new Error('Uncertain demographic create did not settle. Reconcile the fixture or retire the disposable host before reuse.');
    }
    await new Promise((resolve) => setTimeout(resolve, state.patientSettlePollMs ?? 250));
  }
}

async function cleanup(state) {
  const { sql, consumerKey, marker, formName, providerNo } = state;
  const cleanupErrors = [];
  const recordCleanupError = (error) => {
    cleanupErrors.push(error);
  };
  let labRowsCleaned = false;
  // A browser that fails to close must not skip the database cleanup, and its error must still
  // reach the caller (a `return` inside `finally` used to swallow it when there was no SQL runner).
  try {
    if (state.browser) await state.browser.close();
  } catch (error) {
    recordCleanupError(error);
  }
  if (sql) {
    // Clean lab DB rows in an independent phase keyed by state.labAccession / state.labFilePrefix
    // so demographic lookup or ownership errors never strand lab rows or DOCUMENT_DIR files.
    try {
      if (state.labAccession) {
        if (state.labUploadUncertain) {
          await settleUncertainLabUpload(sql, state);
        }
        cleanOwnedLabRows(sql, state);
        labRowsCleaned = true;
      }
    } catch (error) {
      recordCleanupError(error);
    }
    try {
      if (marker) {
        const markerIds = (await findOwnedPatients(sql, state))
          .map(([demoId]) => String(demoId))
          .filter((demoId) => /^[1-9]\d*$/.test(demoId));
        const candidateIds = new Set(markerIds);
        if (state.patientNo) {
          const id = sqlId(state.patientNo, 'owned synthetic demographic id');
          const ownedRows = sql.value(
            'SELECT COUNT(*) FROM demographic WHERE demographic_no=? AND last_name=?',
            [id, marker],
          );
          const anyRows = sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=?', [id]);
          // Zero owned rows is the API-deleted state only when no row has this id at all. A row that
          // exists without the run's marker is someone else's patient: its dependent rows must not
          // be deleted, so cleanup stops here.
          assert(ownedRows === '1' || (ownedRows === '0' && anyRows === '0'),
            ownedRows === '0' && anyRows !== '0'
              ? 'The synthetic demographic id now names a patient without this run\'s marker; cleanup stopped'
              : 'The synthetic demographic ownership check did not match the created patient or its deleted state');
          candidateIds.add(id);
        }
        for (const id of candidateIds) {
          try {
            sql.execute('DELETE FROM drugReason WHERE demographicNo=?', [id]);
            sql.execute('DELETE FROM drugs WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM prescription WHERE demographic_no=?', [id]);
            sql.execute(`DELETE FROM DigitalSignature
              WHERE demographicId=? AND ModuleType='PRESCRIPTION'`, [id]);
            sql.execute(`DELETE FROM measurementsExt WHERE measurement_id IN
              (SELECT id FROM measurements WHERE demographicNo=?)`, [id]);
            sql.execute('DELETE FROM measurements WHERE demographicNo=?', [id]);
            sql.execute('DELETE FROM demographicExtArchive WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM demographicExt WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM demographicArchive WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM demographiccustArchive WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM demographiccust WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM admission WHERE client_id=?', [id]);
            sql.execute('DELETE FROM DemographicContact WHERE demographicNo=?', [id]);
            sql.execute('DELETE FROM demographicPharmacy WHERE demographic_no=?', [id]);
            sql.execute('DELETE FROM demographic WHERE demographic_no=? AND last_name=?', [id, marker]);

            assert(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=?', [id]) === '0',
              'The owned synthetic demographic was not removed');
            assert(sql.value(`SELECT (SELECT COUNT(*) FROM drugs WHERE demographic_no=?)
                + (SELECT COUNT(*) FROM prescription WHERE demographic_no=?)
                + (SELECT COUNT(*) FROM measurements WHERE demographicNo=?)`,
            [id, id, id]) === '0',
            'Owned clinical test rows remain after cleanup');
          } catch (error) {
            recordCleanupError(error);
          }
        }
      }
    } catch (error) {
      recordCleanupError(error);
    } finally {
      try {
        if (formName && providerNo) {
          sql.execute(
            'DELETE FROM eform WHERE form_name=? AND form_creator=?',
            [formName, providerNo],
          );
          assert(
            sql.value(
              'SELECT COUNT(*) FROM eform WHERE form_name=? AND form_creator=?',
              [formName, providerNo],
            ) === '0',
            'The owned synthetic eForm template was not removed',
          );
        }
      } catch (error) {
        recordCleanupError(error);
      } finally {
        try {
          if (consumerKey) {
            const clientIds = sql.rows(
              'SELECT id FROM ServiceClient WHERE clientKey=?',
              [consumerKey],
            ).map(([clientId]) => clientId).filter((clientId) => /^[1-9]\d*$/.test(clientId));

            if (clientIds.length) {
              const placeholders = clientIds.map(() => '?').join(',');
              sql.execute(
                `DELETE FROM ServiceAccessToken WHERE clientId IN (${placeholders})`,
                clientIds,
              );
              sql.execute(
                `DELETE FROM ServiceRequestToken WHERE clientId IN (${placeholders})`,
                clientIds,
              );
            }

            sql.execute(
              'DELETE FROM ServiceOAuthNonce WHERE consumerKey=?',
              [consumerKey],
            );
            sql.execute(
              'DELETE FROM ServiceClient WHERE clientKey=?',
              [consumerKey],
            );

            assert(
              sql.value(
                `SELECT (SELECT COUNT(*) FROM ServiceClient WHERE clientKey=?)
                  + (SELECT COUNT(*) FROM ServiceOAuthNonce WHERE consumerKey=?)`,
                [consumerKey, consumerKey],
              ) === '0',
              'The owned OAuth client or its nonces were not removed',
            );
          }
        } catch (error) {
          recordCleanupError(error);
        } finally {
          try {
            sql.dispose();
          } catch (error) {
            recordCleanupError(error);
          }
        }
      }
    }
  }
  // Remove the archived lab upload only after confirming this upload has no remaining database
  // references, and in its own try/catch after all DB deletes, so an EACCES/EROFS never skips DB
  // cleanup while a failed lab-row cleanup retains the archive so remaining rows do not dangle.
  if (labRowsCleaned) {
    try {
      removeOwnedLabFile(state);
    } catch (error) {
      recordCleanupError(error);
    }
  }
  if (cleanupErrors.length === 1) throw cleanupErrors[0];
  if (cleanupErrors.length > 1) {
    throw new AggregateError(
      cleanupErrors,
      `Multiple cleanup failures: ${cleanupErrors.map((e) => e.message).join('; ')}`,
    );
  }
}

/**
 * Endpoint result rows for the run's table. `recordEndpoint` updates the row
 * `signedRequest` opened for a response (or adds one); `recordFailure` marks a failed
 * check, reusing the transport-failure row when the request itself failed, so it is reported once.
 */
function createEndpointRecorder(endpointResults) {
  const endpointRecords = new WeakMap();
  const recordEndpoint = (method, endpointPath, response, verification, outcome = 'PASS') => {
    const row = endpointRecords.get(response);
    if (row) {
      Object.assign(row, { outcome, path: endpointPath, status: response.status(), verification });
    } else {
      endpointResults.push({ outcome, method, path: endpointPath, status: response.status(), verification });
    }
  };
  // A failed check of one request: updates the row its response recorded, or, when the request
  // itself failed (timeout, connection reset), the FAIL row signedRequest already recorded, so a
  // transport failure is reported once.
  const recordFailure = (method, endpointPath, response, error, verification) => {
    if (response) {
      recordEndpoint(method, endpointPath, response, verification, 'FAIL');
    } else if (error && error.endpointRecord) {
      Object.assign(error.endpointRecord, { outcome: 'FAIL', path: endpointPath, verification });
    } else {
      endpointResults.push({ outcome: 'FAIL', method, path: endpointPath, status: 'n/a', verification });
    }
  };
  return { endpointRecords, recordEndpoint, recordFailure };
}

/**
 * Returns authorize(scopes): the out-of-band OAuth 1.0a flow for this run's client, approved in the
 * signed-in provider's browser session.
 */
function createAuthorizer({
  state, app, anon, sessionContext, recorder, consumerKey, consumerSecret,
  endpointResults, endpointRecords, recordEndpoint, cancellation,
}) {
  const checkCancellation = resolveCancellation(state, cancellation);
  return async function authorize(scopes) {
    if (checkCancellation) await checkCancellation.throwIfCancelled();
    // Open a PENDING row before every handshake request so non-200 responses and transport errors
    // report their actual endpoint and HTTP status instead of a generic RUN failure.
    const sendHandshake = async (method, endpointPath, label, operation) => {
      const result = {
        outcome: 'PENDING',
        method,
        path: endpointPath,
        status: 'n/a',
        verification: 'request sent; response assertions pending',
      };
      endpointResults.push(result);
      try {
        const response = await operation();
        if (response) {
          result.status = response.status();
          endpointRecords.set(response, result);
        }
        return response;
      } catch (error) {
        if (checkCancellation && checkCancellation.isCancellation(error)) throw error;
        const failure = requestFailure(label, error);
        result.outcome = 'FAIL';
        result.verification = failure.message;
        failure.endpointRecord = result;
        throw failure;
      }
    };

    const initiateUrl = app(`/ws/oauth/initiate?scope=${pct(scopes)}`);
    let response = await sendHandshake(
      'POST', '/ws/oauth/initiate', 'OAuth request-token initiation',
      () => anon.post(initiateUrl, {
        maxRedirects: 0,
        headers: {
          Authorization: oauthHeader({
            method: 'POST', url: initiateUrl, consumerKey, consumerSecret, extra: { oauth_callback: 'oob' },
          }),
        },
      }),
    );
    await expectStatus(response, 200, 'OAuth request-token initiation');
    const requestToken = formFields(await response.text());
    assert(requestToken.oauth_token && requestToken.oauth_token_secret
      && requestToken.oauth_callback_confirmed === 'true',
    'OAuth initiation did not return a confirmed out-of-band request token');
    recordEndpoint('POST', '/ws/oauth/initiate', response, `request token issued (${scopes})`);

    if (checkCancellation) await checkCancellation.throwIfCancelled();
    const consent = await sessionContext.newPage();
    let verifier;
    try {
      wireStrictPage(consent, 'oauth-clinical-api-consent', recorder);
      const pageResponse = await sendHandshake(
        'GET', '/ws/oauth/authorize', 'OAuth consent page',
        () => consent.goto(
          app(`/ws/oauth/authorize?oauth_token=${pct(requestToken.oauth_token)}`), { waitUntil: 'load' },
        ),
      );
      assert(pageResponse && pageResponse.status() === 200, 'The OAuth consent page did not load successfully');
      try {
        await assertNotErrorPage(consent, 'OAuth clinical API consent page');
        const consentText = await consent.locator('body').innerText();
        for (const scope of scopes.split(' ')) {
          assert(consentText.includes(scope), `The OAuth consent page omitted requested scope ${scope}`);
        }
        assert(await consent.locator('#legacyRestrictedWarning, #fullAccessWarning').count() === 0,
          'The test server is not using OAuth scoped mode; use a separate disposable scoped installation');
      } catch (error) {
        if (checkCancellation && checkCancellation.isCancellation(error)) throw error;
        throw new Error(withoutQueryStrings(error && error.message ? error.message : 'OAuth consent page check failed'));
      }
      recordEndpoint('GET', '/ws/oauth/authorize', pageResponse, `consent page loaded (${scopes})`);
      if (checkCancellation) await checkCancellation.throwIfCancelled();
      const approval = await sendHandshake(
        'POST', '/ws/oauth/authorize', 'OAuth consent approval',
        async () => {
          const settled = await Promise.allSettled([
            consent.waitForResponse((item) => item.request().method() === 'POST'
              && responsePathname(item.url()).endsWith('/ws/oauth/authorize'), { timeout: 30000 }),
            consent.locator('#scopeForm button[type="submit"]').click(),
          ]);
          const rejected = settled.find((item) => item.status === 'rejected');
          if (rejected) throw rejected.reason;
          return settled[0].value;
        },
      );
      await expectStatus(approval, 200, 'OAuth consent approval');
      verifier = formFields(await approval.text()).oauth_verifier;
      assert(verifier, 'OAuth consent did not issue a verifier');
      recordEndpoint('POST', '/ws/oauth/authorize', approval, `consent approved (${scopes})`);
    } finally {
      await consent.close().catch(() => {});
    }

    if (checkCancellation) await checkCancellation.throwIfCancelled();
    const tokenUrl = app('/ws/oauth/token');
    response = await sendHandshake(
      'POST', '/ws/oauth/token', 'OAuth access-token exchange',
      () => anon.post(tokenUrl, {
        maxRedirects: 0,
        headers: {
          Authorization: oauthHeader({
            method: 'POST', url: tokenUrl, consumerKey, consumerSecret,
            token: requestToken.oauth_token, tokenSecret: requestToken.oauth_token_secret,
            extra: { oauth_verifier: verifier },
          }),
        },
      }),
    );
    await expectStatus(response, 200, 'OAuth access-token exchange');
    const accessToken = formFields(await response.text());
    assert(accessToken.oauth_token && accessToken.oauth_token_secret,
      'OAuth access-token exchange did not return signed credentials');
    recordEndpoint('POST', '/ws/oauth/token', response, `access token issued (${scopes})`);
    return accessToken;
  };
}

/**
 * A bounded description of a failed request. Playwright's request errors carry a call log that can
 * include the request's headers, among them the signed OAuth Authorization header, and handshake URLs
 * carrying tokens or verifiers. Only a category and the caller's own label leave this function, so
 * none of that reaches the results table, stdout or RESULT_JSON.
 */
function requestFailure(label, error) {
  const text = String((error && error.message) || '');
  let category = 'request failed';
  if (/timeout|timed out/i.test(text)) category = 'timed out';
  else if (/ERR_CERT_|ERR_SSL_|SELF[_ ]SIGNED|certificate/i.test(text)) category = 'TLS certificate verification failed';
  else if (/ECONNREFUSED|ECONNRESET|EHOSTUNREACH|ENOTFOUND|EAI_AGAIN|socket hang up/i.test(text)) category = 'connection failed';
  else if (/has been closed|Target (page|context|browser).*closed/i.test(text)) category = 'browser closed';
  return new Error(`${label}: ${category}`);
}

/** Returns signedRequest(method, path, token, body), which records a row for every request it sends. */
function createSignedRequest({
  state, app, anon, consumerKey, consumerSecret, endpointResults, endpointRecords, cancellation,
}) {
  const checkCancellation = resolveCancellation(state, cancellation);
  return async (method, requestPath, token, body, { onBeforeSend } = {}) => {
    // Cooperative cancellation (runCheck's SIGINT/SIGTERM handling): stop before sending the next
    // request, never mid-request, so a submitted write settles before cleanup removes its rows.
    if (checkCancellation) await checkCancellation.throwIfCancelled();
    const url = app(requestPath);
    const headers = {
      Accept: 'application/json',
      Authorization: oauthHeader({
        method, url, consumerKey, consumerSecret,
        token: token.oauth_token, tokenSecret: token.oauth_token_secret,
      }),
    };
    // Do not follow redirects automatically so status checks validate the signed endpoint itself.
    const options = { method, headers, maxRedirects: 0 };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      options.data = JSON.stringify(body);
    }
    const result = {
      outcome: 'PENDING',
      method,
      path: new URL(url).pathname,
      status: 'n/a',
      verification: 'request sent; response assertions pending',
    };
    endpointResults.push(result);
    try {
      if (onBeforeSend) onBeforeSend();
      const response = await anon.fetch(url, options);
      result.status = response.status();
      endpointRecords.set(response, result);
      return response;
    } catch (error) {
      if (checkCancellation && checkCancellation.isCancellation(error)) throw error;
      // Not the raw error: its call log may carry the signed Authorization header.
      const failure = requestFailure(`${method} ${result.path}`, error);
      result.outcome = 'FAIL';
      result.verification = failure.message;
      failure.endpointRecord = result;
      throw failure;
    }
  };
}

/**
 * Checks the opt-ins, registers this run's OAuth client, signs in, issues the full and limited
 * tokens, and creates the owned synthetic patient and its BP fixture. Returns the run context the
 * group checks share. Everything created is recorded on `state` for cleanup.
 */
async function setUpRun(state, cancellation) {
  const checkCancellation = resolveCancellation(state, cancellation);
  // The suite-wide opt-ins for exclusive fixture-heavy checks (matches appointment-cut-recovery):
  // writes clinic-wide eForm and OAuth ServiceClient rows, so refuse to run unless explicitly
  // opted into a separate disposable exclusive host before touching config or the database.
  if (process.env.CARLOS_DISPOSABLE_HOST !== 'true' || process.env.EXCLUSIVE !== '1') {
    throw new SkipCheck('Requires CARLOS_DISPOSABLE_HOST=true and EXCLUSIVE=1: this check creates '
      + 'and deletes patient, clinical, eForm and OAuth rows on a separate disposable scoped installation');
  }
  if (!process.env.EXPECT_OAUTH_MODE) {
    throw new SkipCheck('Requires EXPECT_OAUTH_MODE=scoped on a separate disposable scoped installation');
  }
  const expectedOAuthMode = process.env.EXPECT_OAUTH_MODE;
  const apiOnly = getApiOnly();
  assert(expectedOAuthMode === 'scoped',
    'OAuth clinical API acceptance requires EXPECT_OAUTH_MODE=scoped on a separate disposable installation');
  assert(!apiOnly || apiOnly === 'all' || API_TEST_GROUPS.has(apiOnly),
    `Unsupported OAUTH_CLINICAL_API_ONLY=${apiOnly}; use all, demographics, measurements, `
      + 'measurements.read, measurements.write, labs, rxlookup, rx, schedule, eforms, '
      + 'or eforms.templates');
  if (process.env.CARLOS_STRICT_RELEASE === 'true') {
    assert(!apiOnly || apiOnly === 'all',
      `CARLOS_STRICT_RELEASE=true requires full oauth-clinical-api coverage (OAUTH_CLINICAL_API_ONLY=all), got ${apiOnly}`);
  }
  const config = readConfig();
  const sql = createSqlRunner(config.mysql);
  state.sql = sql;
  const app = (appPath) => appUrl(config.baseUrl, appPath);
  const runMarker = crypto.randomUUID().replace(/-/g, '');
  // Prefix with FAKE-PW so scripts/lib/residue-audit.js catches any leaked patient row by marker.
  const marker = `FAKE-PW${runMarker.slice(0, 12)}`;
  const today = new Date();
  const isoDate = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
  const tomorrow = new Date(today);
  tomorrow.setDate(tomorrow.getDate() + 1);
  const nextIsoDate = `${tomorrow.getFullYear()}-${String(tomorrow.getMonth() + 1).padStart(2, '0')}-${String(tomorrow.getDate()).padStart(2, '0')}`;
  const formName = `FAKE-PW OAuth clinical API ${runMarker}`;
  const consumerKey = crypto.randomBytes(12).toString('hex');
  const consumerSecret = crypto.randomBytes(24).toString('hex');
  const providerNo = sql.value(
    'SELECT provider_no FROM security WHERE user_name=? LIMIT 1',
    [config.testUser],
  );
  if (!providerNo) throw new SkipCheck(`${config.testUser} has no security row; a real provider login is required`);
  const admissionProgramId = sql.value('SELECT id FROM program ORDER BY id LIMIT 1');
  assert(/^[1-9]\d*$/.test(admissionProgramId),
    'The install has no program to admit the synthetic demographic to');

  if (checkCancellation) await checkCancellation.throwIfCancelled();
  state.marker = marker;
  state.formName = formName;
  state.providerNo = providerNo;
  state.consumerKey = consumerKey;
  insertId(
    sql,
    `INSERT INTO ServiceClient(name,clientKey,clientSecret,uri,lifetime)
      VALUES(?,?,?,'oob',3600)`,
    'OAuth clinical API client',
    [`FAKE-PW OAuth clinical API ${runMarker}`, consumerKey, consumerSecret],
  );

  const recorder = createRecorder();
  const endpointResults = [];
  state.endpointResults = endpointResults;
  state.resultsPrinted = false;
  const { endpointRecords, recordEndpoint, recordFailure } = createEndpointRecorder(endpointResults);
  state.browser = await launchBrowser(config);
  const anonContext = await newContext(state.browser, config);
  const anon = anonContext.request;
  const sessionContext = await newContext(state.browser, config);
  await login(sessionContext, config, recorder, { label: 'oauth-clinical-api-login' });

  const authorize = createAuthorizer({
    state, app, anon, sessionContext, recorder, consumerKey, consumerSecret,
    endpointResults, endpointRecords, recordEndpoint, cancellation: checkCancellation,
  });
  const fullToken = await authorize(REQUIRED_SCOPES);
  const limitedToken = await authorize(LIMITED_SCOPES);
  const signedRequest = createSignedRequest({
    state, app, anon, consumerKey, consumerSecret, endpointResults, endpointRecords,
    cancellation: checkCancellation,
  });

  const ctx = {
    state, sql, config, recorder, endpointResults, recordEndpoint, recordFailure, signedRequest,
    fullToken, limitedToken, runMarker, marker, formName, providerNo, admissionProgramId,
    today, isoDate, nextIsoDate, cancellation: checkCancellation,
  };
  await verifyTokenIdentity(ctx);
  await createPatientFixture(ctx);
  return ctx;
}

async function verifyTokenIdentity({ signedRequest, fullToken, providerNo, recordEndpoint }) {
  const infoResponse = await signedRequest('GET', '/ws/services/oauth/info', fullToken);
  await expectStatus(infoResponse, 200, 'Signed OAuth token identity check');
  assert(String((await readJson(infoResponse, 'Signed OAuth token identity check')).login) === String(providerNo),
    'The OAuth token is not bound to the provider who approved it');
  recordEndpoint('GET', '/ws/services/oauth/info', infoResponse, 'signed token identity verified');
}

/**
 * Creates the owned synthetic patient over OAuth and inserts its BP fixture directly, recording on
 * the context the ids and names the group checks use.
 */
async function createPatientFixture(ctx) {
  const {
    state, sql, signedRequest, fullToken, recordEndpoint, runMarker, marker, providerNo, admissionProgramId,
  } = ctx;
  // The patient's first name as CARLOS currently stores it. The demographics group renames the
  // patient; later fixtures that identify the patient by name (the HL7 PID segment) read this
  // instead of assuming that rename ran, so a focused run (OAUTH_CLINICAL_API_ONLY=labs) matches too.
  const patientFirstName = 'FAKE-OAuth';
  const createDemographicResponse = await signedRequest('POST', '/ws/services/demographics/', fullToken, {
    firstName: patientFirstName,
    lastName: marker,
    dobYear: '1980',
    dobMonth: '01',
    dobDay: '02',
    sex: 'F',
    patientStatus: 'AC',
    rosterStatus: 'NR',
    providerNo,
    admissionProgramId: Number(admissionProgramId),
    hin: '',
    hcType: 'ON',
    address: { address: '', city: '', province: 'ON', postal: '' },
    previousAddress: { address: '', city: '', province: 'ON', postal: '' },
  }, { onBeforeSend: () => { state.patientCreateUncertain = true; } });
  state.patientCreateUncertain = !isSettledResponse(createDemographicResponse);
  await expectStatus(createDemographicResponse, 200, 'OAuth synthetic demographic create');
  const createdDemographic = await readJson(createDemographicResponse, 'OAuth synthetic demographic create');
  const patientNo = sqlId(createdDemographic.demographicNo, 'created synthetic demographic id');
  assert(createdDemographic.firstName === 'FAKE-OAuth' && createdDemographic.lastName === marker,
    'Demographic create did not return the uniquely owned synthetic record');
  state.patientNo = patientNo;
  recordEndpoint('POST', '/ws/services/demographics/', createDemographicResponse,
    'temporary patient created as selected-workflow setup');

  const measurementComment = `OAuth clinical API measurement ${runMarker}`;
  sql.execute(`INSERT INTO measurements
      (type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
    VALUES ('BP',?,?, '121/79','',?,NOW(),NOW())`,
  [patientNo, providerNo, measurementComment]);

  const measurementId = sql.value(`SELECT id FROM measurements
    WHERE demographicNo=? AND type='BP' AND comments=?`,
  [patientNo, measurementComment]);
  ctx.patientFirstName = patientFirstName;
  ctx.patientNo = patientNo;
  ctx.measurementComment = measurementComment;
  ctx.measurementId = measurementId;
  ctx.demographicPath = `/ws/services/demographics/${patientNo}`;
}

async function checkDemographics(ctx) {
  const {
    sql, signedRequest, fullToken, limitedToken, recordEndpoint, marker, patientNo, demographicPath,
  } = ctx;
  const allDemographicsResponse = await signedRequest(
    'GET', '/ws/services/demographics/?offset=0&limit=2', fullToken,
  );
  await expectStatus(allDemographicsResponse, 200, 'OAuth paginated demographic list');
  const allDemographics = await readJson(allDemographicsResponse, 'OAuth paginated demographic list');
  const demographicPage = allDemographics.Item || allDemographics.content || [];
  assert(Array.isArray(demographicPage) && Number(allDemographics.total) >= 1,
    'Paginated demographic list did not return a result page');
  recordEndpoint('GET', '/ws/services/demographics/', allDemographicsResponse,
    'paginated patient-list response returned');
  // The list holds only the patients this provider may read (DemographicManager.getActiveDemographics),
  // and allDemographics.total is that provider-readable active count. Bound the starting offset by both
  // the provider-readable count and the active lower-id count, and scan at most 20 pages so the check
  // respects the front-door /ws/ rate budget while handling restricted lower-id rows.
  const offsetBound = Number(sql.value(`SELECT COUNT(*) FROM demographic
    WHERE demographic_no < ? AND patient_status = 'AC'`, [patientNo]));
  const readableIndexBound = Math.max(0, Number(allDemographics.total) - 1);
  const startOffset = Math.min(offsetBound, readableIndexBound);
  const pageSize = 50;
  const maxScannedPages = 20;
  let pageEnd = startOffset;
  let scannedPages = 0;
  let patientPageResponse;
  let found = false;
  while (!found && pageEnd >= 0 && scannedPages < maxScannedPages) {
    scannedPages += 1;
    const pageStart = Math.max(0, pageEnd - pageSize + 1);
    patientPageResponse = await signedRequest(
      'GET', `/ws/services/demographics/?offset=${pageStart}&limit=${pageSize}`, fullToken,
    );
    await expectStatus(patientPageResponse, 200, 'OAuth demographic page scan for the synthetic patient');
    const patientPage = await readJson(patientPageResponse, 'OAuth demographic page scan for the synthetic patient');
    const patientItems = patientPage.Item || patientPage.content || [];
    assert(Array.isArray(patientItems), 'Paginated demographic list did not return a result page');
    found = patientItems.some((item) => String(item.demographicNo) === patientNo);
    if (!found) {
      recordEndpoint('GET', '/ws/services/demographics/', patientPageResponse,
        `readable page from offset ${pageStart} scanned; synthetic patient not on it`);
    }
    pageEnd = pageStart - 1;
  }
  assert(
    found,
    `Paginated demographic list did not include the synthetic patient within the ${maxScannedPages}-page `
      + `(${maxScannedPages * pageSize}-patient) rate-budget scan from offset ${startOffset}`,
  );
  recordEndpoint('GET', '/ws/services/demographics/', patientPageResponse,
    'synthetic patient returned on a readable page at or below its calculated offset');

  const demographicResponse = await signedRequest('GET', demographicPath, fullToken);
  await expectStatus(demographicResponse, 200, 'OAuth demographic fetch');
  const demographic = await readJson(demographicResponse, 'OAuth demographic fetch');
  assert(String(demographic.demographicNo) === patientNo && demographic.lastName === marker,
    'OAuth demographic fetch did not return the owned synthetic record');
  recordEndpoint('GET', '/ws/services/demographics/{demographicNo}', demographicResponse,
    'owned synthetic demographic returned');

  const basicDemographicResponse = await signedRequest(
    'GET', `/ws/services/demographics/basic/${patientNo}`, fullToken,
  );
  await expectStatus(basicDemographicResponse, 200, 'OAuth basic demographic fetch');
  const basicDemographic = await readJson(basicDemographicResponse, 'OAuth basic demographic fetch');
  assert(String(basicDemographic.demographicNo) === patientNo && basicDemographic.lastName === marker,
    'Basic demographic fetch did not return the synthetic patient');
  recordEndpoint('GET', '/ws/services/demographics/basic/{dataId}', basicDemographicResponse,
    'basic profile returned');

  const demographicSummaryResponse = await signedRequest(
    'GET', `/ws/services/demographics/summary/${patientNo}`, fullToken,
  );
  await expectStatus(demographicSummaryResponse, 200, 'OAuth demographic summary fetch');
  const demographicSummary = await readJson(demographicSummaryResponse, 'OAuth demographic summary fetch');
  assert(String(demographicSummary.demographicNo) === patientNo
    && demographicSummary.lastName === marker,
  'Demographic summary did not return the synthetic patient');
  recordEndpoint('GET', '/ws/services/demographics/summary/{demographicNo}', demographicSummaryResponse,
    'short demographic summary returned');

  const quickSearchResponse = await signedRequest(
    'GET', `/ws/services/demographics/quickSearch?query=${encodeURIComponent(marker)}`, fullToken,
  );
  await expectStatus(quickSearchResponse, 200, 'OAuth demographic quick search');
  const quickSearch = await readJson(quickSearchResponse, 'OAuth demographic quick search');
  assert(Array.isArray(quickSearch.content)
    && quickSearch.content.some((item) => String(item.demographicNo) === patientNo),
  'Name quick search did not return the synthetic patient');
  recordEndpoint('GET', '/ws/services/demographics/quickSearch', quickSearchResponse,
    'quickSearch finds the synthetic patient by last name');

  const demographicSearchResponse = await signedRequest(
    'POST', '/ws/services/demographics/search?startIndex=0&itemsToReturn=10', fullToken,
    { type: 'Name', term: marker, active: true },
  );
  await expectStatus(demographicSearchResponse, 200, 'OAuth demographic search request');
  const demographicSearch = await readJson(demographicSearchResponse, 'OAuth demographic search request');
  assert(Array.isArray(demographicSearch.content)
    && demographicSearch.content.some((item) => String(item.demographicNo) === patientNo),
  'Structured demographic search did not return the synthetic patient');
  recordEndpoint('POST', '/ws/services/demographics/search', demographicSearchResponse,
    'structured name search finds the synthetic patient');

  const updatePayload = demographicUpdatePayload(demographic, { firstName: 'FAKE-OAuth Updated' });
  const updateResponse = await signedRequest('PUT', '/ws/services/demographics/', fullToken, updatePayload);
  await expectStatus(updateResponse, 200, 'OAuth demographic update');
  const updated = await readJson(updateResponse, 'OAuth demographic update');
  assert(String(updated.demographicNo) === patientNo && updated.firstName === 'FAKE-OAuth Updated',
    'OAuth demographic update response did not contain the changed field');
  recordEndpoint('PUT', '/ws/services/demographics/', updateResponse, 'updated field returned');
  const demographicReload = await signedRequest('GET', demographicPath, fullToken);
  await expectStatus(demographicReload, 200, 'OAuth demographic update read-after-write');
  const reloadedDemographic = await readJson(demographicReload, 'OAuth demographic update read-after-write');
  assert(reloadedDemographic.firstName === 'FAKE-OAuth Updated',
    'OAuth demographic update was not persisted');
  ctx.patientFirstName = reloadedDemographic.firstName;
  recordEndpoint('GET', '/ws/services/demographics/{demographicNo}', demographicReload,
    'updated field persisted on read-after-write');

  const limitedDemographicUpdate = await signedRequest(
    'PUT', '/ws/services/demographics/', limitedToken,
    demographicUpdatePayload(reloadedDemographic, { firstName: 'FAKE-OAuth Denied' }),
  );
  await expectInsufficientScope(limitedDemographicUpdate,
    'OAuth demographic update with a token lacking demographic.write');
  assert(sql.value('SELECT first_name FROM demographic WHERE demographic_no=? AND last_name=?',
    [patientNo, marker]) === 'FAKE-OAuth Updated', 'Scope-refused demographic update changed the patient');
  recordEndpoint('PUT', '/ws/services/demographics/', limitedDemographicUpdate,
    'missing demographic.write refused with insufficient_scope');
}

async function checkMeasurementRead({
  signedRequest, fullToken, limitedToken, recordEndpoint, patientNo, measurementComment,
}) {
  const measurementsResponse = await signedRequest('POST', `/ws/services/measurements/${patientNo}`, fullToken, {
    types: ['BP'],
  });
  await expectStatus(measurementsResponse, 200, 'OAuth measurement fetch');
  const measurements = await readJson(measurementsResponse, 'OAuth measurement fetch');
  const bpRows = measurements.measurements && measurements.measurements.BP;
  assert(Array.isArray(bpRows) && bpRows.some((row) =>
    row.dataField === '121/79' && row.comments === measurementComment),
  'OAuth measurement fetch did not return the owned BP fixture');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}', measurementsResponse,
    'owned BP measurement returned');

  // The limited token (LIMITED_SCOPES) holds measurement.read: show it is accepted for a read
  // it is granted, not only refused for writes it lacks.
  const limitedMeasurementsResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}`, limitedToken, { types: ['BP'] },
  );
  await expectStatus(limitedMeasurementsResponse, 200, 'OAuth measurement fetch with measurement.read only');
  const limitedMeasurements = await readJson(limitedMeasurementsResponse, 'OAuth measurement fetch with measurement.read only');
  const limitedBpRows = limitedMeasurements.measurements && limitedMeasurements.measurements.BP;
  assert(Array.isArray(limitedBpRows) && limitedBpRows.some((row) =>
    row.dataField === '121/79' && row.comments === measurementComment),
  'The measurement.read-only token did not read the owned BP fixture');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}', limitedMeasurementsResponse,
    'limited token (demographic.read measurement.read) accepted for the measurement read');
}

/**
 * Chooses a valid, unambiguous configured BP measuring instruction so disposable installations with
 * several BP instructions (e.g. sitting and standing) do not fail before sending any request.
 * Operators may override the choice with OAUTH_CLINICAL_API_BP_INSTRUCTION.
 */
function selectBpInstruction(sql, requestedInstruction = process.env.OAUTH_CLINICAL_API_BP_INSTRUCTION) {
  const rows = sql.rows(
    `SELECT m.measuringInstruction, m.validation,
        CASE WHEN v.regularExp IS NOT NULL AND v.regularExp <> ''
          AND '122/80' REGEXP CONCAT('^(', v.regularExp, ')$')
          AND COALESCE(v.isNumeric,0)=0 AND COALESCE(v.isDate,0)=0
          AND COALESCE(v.minLength,0)<=6 AND (COALESCE(v.maxLength,0)=0 OR v.maxLength>=6)
          AND ((v.minValue IS NULL AND v.maxValue1 IS NULL) OR (v.minValue=0 AND v.maxValue1=0))
        THEN 1 ELSE 0 END
      FROM measurementType m LEFT JOIN validations v ON TRIM(m.validation)=CAST(v.id AS CHAR)
      WHERE m.type = ? ORDER BY m.measuringInstruction, m.id`,
    ['BP'],
  );
  assert(rows.length >= 1, 'Expected at least one configured BP measurement instruction');
  const rulesByInstruction = new Map();
  for (const [rawInstruction, rawValidation, compatible] of rows) {
    const instruction = rawInstruction ?? '';
    const key = instruction.toLowerCase();
    const validation = (rawValidation ?? '').trim();
    if (!rulesByInstruction.has(key)) {
      rulesByInstruction.set(key, { instruction, validations: new Set(), compatible: Boolean(validation) && compatible === '1' });
    }
    rulesByInstruction.get(key).validations.add(validation);
  }
  const unambiguous = [...rulesByInstruction.values()]
    // With a regex the server applies its BP parser too, so "high" must be refused.
    .filter((entry) => entry.validations.size === 1 && entry.compatible)
    .map((entry) => entry.instruction);
  assert(unambiguous.length >= 1, 'Expected at least one unambiguous configured BP measurement instruction with a rule accepting 122/80 and rejecting high');
  if (requestedInstruction !== undefined && requestedInstruction !== '') {
    const match = unambiguous.find((instruction) => instruction.toLowerCase() === requestedInstruction.toLowerCase());
    assert(match !== undefined,
      `OAUTH_CLINICAL_API_BP_INSTRUCTION=${JSON.stringify(requestedInstruction)} is not an unambiguous configured BP instruction `
        + `(configured: ${unambiguous.map((value) => JSON.stringify(value)).join(', ')})`);
    return match;
  }
  const sitting = unambiguous.find((instruction) => instruction.toLowerCase() === 'sitting position');
  return sitting !== undefined ? sitting : unambiguous[0];
}

function deterministicObservedEpochMillis(now = new Date()) {
  // Use Jan 15 12:00:00 UTC of the previous UTC year so the reading is always in the past
  // (including Jan 1–15 runs) and never falls inside a spring-forward or autumn-DST overlap hour.
  return Date.UTC(now.getUTCFullYear() - 1, 0, 15, 12, 0, 0);
}

async function checkMeasurementWrite({
  sql, signedRequest, fullToken, limitedToken, recordEndpoint, runMarker, patientNo,
  measurementComment, measurementId,
}) {
  const bpInstruction = selectBpInstruction(sql);
  const expectedObservedAt = deterministicObservedEpochMillis();
  const observedAt = expectedObservedAt + 345;
  const newMeasurementComment = `OAuth clinical API new measurement ${runMarker}`;
  const newMeasurementPayload = {
    type: 'BP',
    dataField: '122/80',
    comments: newMeasurementComment,
    measuringInstruction: bpInstruction,
    dateObserved: observedAt,
  };
  const limitedMeasurementCreate = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, limitedToken, newMeasurementPayload,
  );
  await expectInsufficientScope(limitedMeasurementCreate,
    'OAuth new measurement without measurement.write');
  assert(
    sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND type=?', [patientNo, 'BP']) === '1'
      && sql.value(
        'SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND type=? AND comments=?',
        [patientNo, 'BP', newMeasurementComment],
      ) === '0',
    'The scope-refused measurement write still persisted a row',
  );
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', limitedMeasurementCreate,
    'missing measurement.write refused with insufficient_scope and nothing stored');

  const newMeasurementResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken, newMeasurementPayload,
  );
  await expectStatus(newMeasurementResponse, 200, 'OAuth new measurement create');
  const newMeasurement = await readJson(newMeasurementResponse, 'OAuth new measurement create');
  const newMeasurementId = sqlId(newMeasurement.id, 'created new measurement id');
  assert(newMeasurementId !== measurementId
    && String(newMeasurement.demographicId) === patientNo
    && newMeasurement.type === newMeasurementPayload.type
    && newMeasurement.dataField === newMeasurementPayload.dataField
    && newMeasurement.comments === newMeasurementComment
    && newMeasurement.measuringInstruction === bpInstruction
    && newMeasurement.dateObserved === expectedObservedAt,
  'OAuth new measurement did not return the saved patient reading with instruction and truncated dateObserved');
  const auditCount = (action) => sql.value(
    `SELECT COUNT(*) FROM log
      WHERE demographic_no=? AND content='measurement' AND contentId=? AND action=?`,
    [patientNo, newMeasurementId, action],
  );
  const createAction = 'MeasurementManager.addMeasurement';
  const retryAction = 'MeasurementManager.addMeasurementUnlessStored.existing';
  assert(auditCount(createAction) === '1' && auditCount(retryAction) === '0',
    'Expected a single patient-scoped create audit and no retry audit before the retry');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', newMeasurementResponse,
    'new BP measurement and create audit recorded for the patient');

  // Repeating the same dated request must return the already-stored reading instead of inserting
  // a duplicate row.
  const retryMeasurementResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken, newMeasurementPayload,
  );
  await expectStatus(retryMeasurementResponse, 200, 'OAuth dated measurement retry');
  const retriedMeasurement = await readJson(retryMeasurementResponse, 'OAuth dated measurement retry');
  assert(String(retriedMeasurement.id) === newMeasurementId
    && String(retriedMeasurement.demographicId) === patientNo
    && retriedMeasurement.type === newMeasurementPayload.type
    && retriedMeasurement.dataField === newMeasurementPayload.dataField
    && retriedMeasurement.comments === newMeasurementComment
    && retriedMeasurement.measuringInstruction === bpInstruction
    && retriedMeasurement.dateObserved === expectedObservedAt
    && sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND type=?', [patientNo, 'BP']) === '2',
  'Retrying the same dated measurement created a duplicate or returned a different reading');
  assert(auditCount(createAction) === '1' && auditCount(retryAction) === '1',
    'Expected one patient-scoped create audit and one retry audit for the same reading');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', retryMeasurementResponse,
    'dated retry returned the stored reading and recorded only a retry audit');

  const newMeasurementReadResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}`, fullToken, { types: ['BP'] },
  );
  await expectStatus(newMeasurementReadResponse, 200, 'OAuth new measurement read-after-write');
  const newMeasurementRead = await readJson(newMeasurementReadResponse, 'OAuth new measurement read-after-write');
  const bpRowsAfterCreate = newMeasurementRead.measurements && newMeasurementRead.measurements.BP;
  assert(Array.isArray(bpRowsAfterCreate)
    && bpRowsAfterCreate.some((row) => String(row.id) === newMeasurementId
      && row.dataField === newMeasurementPayload.dataField
      && row.comments === newMeasurementComment
      && row.measuringInstruction === bpInstruction
      && row.dateObserved === expectedObservedAt)
    && bpRowsAfterCreate.some((row) => String(row.id) === measurementId
      && row.dataField === '121/79' && row.comments === measurementComment),
  'OAuth new measurement was not persisted with instruction/dateObserved or an existing reading changed');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}', newMeasurementReadResponse,
    'new reading persisted (value, instruction, dateObserved) and previous reading retained');

  const invalidMeasurementResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken, {
      type: 'BP',
      dataField: 'high',
      measuringInstruction: bpInstruction,
    },
  );
  await expectStatus(invalidMeasurementResponse, 400, 'OAuth invalid BP measurement value');
  const invalidMeasurementBody = await readJson(invalidMeasurementResponse, 'OAuth invalid BP measurement value');
  assert(invalidMeasurementBody && invalidMeasurementBody.code === 'VALUE_REJECTED'
    && sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND type=?', [patientNo, 'BP']) === '2',
  `Invalid BP measurement did not fail with VALUE_REJECTED or changed stored rows (code=${safeErrorCode(invalidMeasurementBody && invalidMeasurementBody.code)})`);
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', invalidMeasurementResponse,
    'invalid BP value refused with 400 VALUE_REJECTED and nothing stored');

  // Correcting an existing measurement is not implemented (#6136): MeasurementService routes no PUT,
  // so CXF answers 405 before PRE_INVOKE. Record the unrouted PUT as an explicit GAP and confirm
  // the stored reading is unchanged.
  const measurementCorrectionResponse = await signedRequest(
    'PUT', `/ws/services/measurements/${patientNo}`, fullToken,
    { id: Number(newMeasurementId), dataField: '123/81' },
  );
  assert([404, 405].includes(measurementCorrectionResponse.status()),
    `Measurement correction route should be unavailable, got HTTP ${measurementCorrectionResponse.status()}`);
  assert(sql.value('SELECT dataField FROM measurements WHERE id=?', [newMeasurementId])
    === newMeasurementPayload.dataField,
  'The unrouted measurement correction changed the stored reading');
  recordEndpoint('PUT', '/ws/services/measurements/{demographicNo}', measurementCorrectionResponse,
    'measurement correction is not implemented (see #6136); PUT is not routed', 'GAP');
}

async function checkLabs(ctx) {
  const {
    state, sql, signedRequest, fullToken, recordEndpoint, endpointResults, runMarker, marker, patientNo,
  } = ctx;
  const labReadResponse = await signedRequest(
    'GET', `/ws/services/labs/hl7LabsByDemographicNo?demographicNo=${patientNo}&offset=0&limit=10`, fullToken,
  );
  await expectStatus(labReadResponse, 200, 'OAuth HL7 lab read');
  const labRead = await readJson(labReadResponse, 'OAuth HL7 lab read');
  assert(labRead && Array.isArray(labRead.messages),
    'HL7 lab read did not return a message list');
  recordEndpoint('GET', '/ws/services/labs/hl7LabsByDemographicNo', labReadResponse,
    'patient lab message list returned');

  const invalidLabUploadResponse = await signedRequest(
    'POST', '/ws/services/labs/hl7LabUpload', fullToken,
    { fileName: `${marker}.hl7`, type: 'PHS', base64EncodedeMessage: '' },
  );
  await expectStatus(invalidLabUploadResponse, 400, 'OAuth HL7 lab upload validation');
  recordEndpoint('POST', '/ws/services/labs/hl7LabUpload', invalidLabUploadResponse,
    'malformed upload rejected before import');

  const documentStore = process.env.LAB_UPLOAD_DOCUMENT_STORE;
  if (!documentStore) {
    endpointResults.push({
      outcome: 'UNVERIFIED',
      method: 'POST',
      path: '/ws/services/labs/hl7LabUpload',
      status: 'not run',
      verification: 'valid HL7 import requires LAB_UPLOAD_DOCUMENT_STORE so cleanup can remove its archived file',
    });
  } else {
    state.documentStore = fs.realpathSync(documentStore);
    assert(fs.statSync(state.documentStore).isDirectory(),
      'LAB_UPLOAD_DOCUMENT_STORE must point to the running server document directory');
    // Cleanup must be able to enumerate the archive as well as remove it.
    fs.accessSync(state.documentStore, fs.constants.R_OK | fs.constants.W_OK | fs.constants.X_OK);
    fs.readdirSync(state.documentStore);
    // Local until the preflight passes: cleanup deletes by state.labAccession, so recording an
    // accession that already existed would hand it lab rows this run does not own. Keep exactly
    // one hyphen: PATHL7Handler.getAccessionNum() splits on '-' and preserves a 2-segment value
    // verbatim (returning "" for 1 segment and only nums[0] for 3 segments).
    const labAccession = `FAKEPW-${runMarker}`;
    assert(
      sql.value('SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=?', [labAccession]) === '0',
      'The synthetic lab accession already exists',
    );
    // Snapshot existing providerLabRoutingLock keys before upload so cleanup removes only lock
    // rows introduced by this run (the lock key is a bare lab_no shared across lab types).
    state.initialLabLocks = new Set(
      sql.rows('SELECT lab_no FROM providerLabRoutingLock')
        .map(([labNo]) => String(labNo)),
    );
    // Recorded before the upload, so cleanup still removes the rows if the write succeeds but its
    // response is lost.
    state.labRunMarker = runMarker;
    state.labAccession = labAccession;
    state.labFilePrefix = `LabUpload.oauth-clinical-${runMarker}.xml.`;

    const hl7Timestamp = new Date().toISOString().replace(/\D/g, '').slice(0, 14);
    const hl7Segments = [
      `MSH|^~\\&|PATHL7|CW|CARLOS|TEST|${hl7Timestamp}||ORU^R01|${runMarker}|P|2.3|||ER|AL`,
      `PID|1||||${marker}^${ctx.patientFirstName}||19800102|F`,
      `ORC|NW|${state.labAccession}|${state.labAccession}||F|||||||999998^DR. PROBE|||${hl7Timestamp}`,
      `OBR|1|${state.labAccession}||ML70^SYNTHETIC PANEL||${hl7Timestamp}|${hl7Timestamp}|||||||||999998^DR. PROBE|||||||||F`,
      'OBX|1|ST|7010^SYNTHETIC RESULT|^^CHEMISTRY|NORMAL|||N|||F||765^1007010||70',
    ];
    const escapeXml = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    const hl7Xml = `<messages><message>${hl7Segments.map(escapeXml).join('&#13;')}</message></messages>`;
    const labFileName = `oauth-clinical-${runMarker}.xml`;
    const uploadLabResponse = await signedRequest(
      'POST', '/ws/services/labs/hl7LabUpload', fullToken,
      {
        fileName: labFileName,
        type: 'PATHL7',
        base64EncodedeMessage: Buffer.from(hl7Xml, 'utf8').toString('base64'),
      },
      {
        onBeforeSend: () => {
          state.labUploadUncertain = true;
        },
      },
    );
    applyLabUploadResponseUncertainty(state, uploadLabResponse);
    await expectStatus(uploadLabResponse, 200, 'OAuth synthetic HL7 lab upload');
    state.labUploadUncertain = false;
    const uploadedLab = await readJson(uploadLabResponse, 'OAuth synthetic HL7 lab upload');
    assert(uploadedLab && uploadedLab.fileName, 'HL7 lab upload did not return its saved file name');
    const savedLabFile = String(uploadedLab.fileName);
    // Cleanup removes files by this run's prefix; a name outside it, or a file not on the configured
    // mount, would leave the archived upload behind.
    assert(path.basename(savedLabFile) === savedLabFile && savedLabFile.startsWith(state.labFilePrefix)
      && /^LabUpload\.oauth-clinical-[A-Fa-f0-9]+\.xml\.\d+$/.test(savedLabFile),
    'HL7 lab upload returned a saved file name outside this run\'s owned prefix');
    assert(fs.existsSync(path.join(state.documentStore, savedLabFile)),
      'The uploaded lab file is not in LAB_UPLOAD_DOCUMENT_STORE; point it at the server document directory');
    const labNo = sqlId(
      sql.value('SELECT lab_no FROM hl7TextInfo WHERE accessionNum=?', [state.labAccession]),
      'stored synthetic HL7 lab id',
    );
    recordEndpoint('POST', '/ws/services/labs/hl7LabUpload', uploadLabResponse,
      `synthetic PATHL7 result persisted as lab ${labNo}`);

    const importedLabReadResponse = await signedRequest(
      'GET', `/ws/services/labs/hl7LabsByDemographicNo?demographicNo=${patientNo}&offset=0&limit=10`,
      fullToken,
    );
    await expectStatus(importedLabReadResponse, 200, 'OAuth synthetic HL7 lab read-after-upload');
    const importedLabRead = await readJson(importedLabReadResponse, 'OAuth synthetic HL7 lab read-after-upload');
    assert(Array.isArray(importedLabRead.messages)
      && importedLabRead.messages.some((message) => String(message.id) === labNo),
    'The uploaded synthetic lab was not returned for the owned patient');
    recordEndpoint('GET', '/ws/services/labs/hl7LabsByDemographicNo', importedLabReadResponse,
      'uploaded synthetic result is linked to and retrievable for the owned patient');
  }
}

async function checkRxLookup({ signedRequest, fullToken, recordEndpoint, recordFailure, cancellation }) {
  const drugLookupResponse = await signedRequest(
    'GET', `/ws/services/rxlookup/search?string=${encodeURIComponent('acetaminophen')}`, fullToken,
  );
  await expectStatus(drugLookupResponse, 200, 'OAuth drug lookup search');
  const drugLookup = await readJson(drugLookupResponse, 'OAuth drug lookup search');
  assert(drugLookup.success === true && Array.isArray(drugLookup.drugs) && drugLookup.drugs.length > 0,
    'Drug lookup search did not return a medication entry');
  const detailCandidate = drugLookup.drugs.find((drug) => drug.category === 13) || drugLookup.drugs[0];
  const drugCatalogId = detailCandidate.id;
  assert(drugCatalogId !== null && drugCatalogId !== undefined,
    'Drug lookup search returned an entry without a catalog id');
  recordEndpoint('GET', '/ws/services/rxlookup/search', drugLookupResponse,
    'drug catalog search returned an entry');

  await checkDrugDetails({ signedRequest, fullToken, recordEndpoint, recordFailure, cancellation }, drugCatalogId);

  const parseInstructions = 'Take 1 tablet by mouth twice daily for 7 days';
  const parseDrugResponse = await signedRequest(
    'POST', `/ws/services/rxlookup/parse?input=${encodeURIComponent(parseInstructions)}`, fullToken,
  );
  await expectStatus(parseDrugResponse, 200, 'OAuth prescription instruction parsing');
  const parsedDrug = await readJson(parseDrugResponse, 'OAuth prescription instruction parsing');
  assert(parsedDrug.drug && parsedDrug.drug.duration === 7,
    'Instruction parsing did not extract the seven-day duration');
  recordEndpoint('POST', '/ws/services/rxlookup/parse', parseDrugResponse,
    'prescription instructions parsed into drug fields');
}

/**
 * Loads the catalog entry's details. Isolated: a failure (often a DrugRef without get_drug_2 or
 * get_generic_name) is recorded and the run continues, while SIGINT/SIGTERM cancellation rethrows.
 */
async function checkDrugDetails({
  signedRequest, fullToken, recordEndpoint, recordFailure, cancellation,
}, drugCatalogId) {
  let drugDetailsResponse;
  try {
    drugDetailsResponse = await signedRequest(
      'GET', `/ws/services/rxlookup/details?id=${encodeURIComponent(drugCatalogId)}`, fullToken,
    );
    await expectStatus(drugDetailsResponse, 200, 'OAuth drug lookup details');
    const drugDetails = await readJson(drugDetailsResponse, 'OAuth drug lookup details');
    const detailDrug = Array.isArray(drugDetails.drugs) ? drugDetails.drugs[0] : null;
    assert(drugDetails.success === true && Array.isArray(drugDetails.drugs)
      && drugDetails.drugs.length === 1 && typeof detailDrug?.name === 'string'
      && detailDrug.name.trim() !== '',
    `Drug lookup details did not return a populated drug record (success=${drugDetails.success}, `
      + `records=${drugDetails.drugs?.length ?? 0}, fields=${detailDrug ? Object.keys(detailDrug).join(',') : 'none'}, `
      + `namePresent=${typeof detailDrug?.name === 'string' && detailDrug.name.trim() !== ''}, `
      + `components=${Array.isArray(detailDrug?.components) ? detailDrug.components.length : 'missing'})`);
    recordEndpoint('GET', '/ws/services/rxlookup/details', drugDetailsResponse,
      'drug detail returned for the selected catalog id');
  } catch (error) {
    if (cancellation && cancellation.isCancellation(error)) throw error;
    const verification = `details lookup failed: ${error.message || 'response validation failed'}`;
    recordFailure('GET', '/ws/services/rxlookup/details', drugDetailsResponse, error, verification);
  }
}

async function checkRxReads({ signedRequest, fullToken, recordEndpoint, recordFailure, patientNo, cancellation }) {
  const rxReadRoutes = [
    ['/rx/drugs', 'all drugs'],
    [`/rx/drugs/all/${patientNo}`, 'all-drugs view'],
    [`/rx/drugs/current/${patientNo}`, 'current-drugs view'],
    [`/rx/drugs/longterm/${patientNo}`, 'long-term-drugs view'],
    [`/rx/drugs/archived/${patientNo}`, 'archived-drugs view'],
  ];
  for (const [route, description] of rxReadRoutes) {
    const requestPath = route === '/rx/drugs'
      ? `${route}?demographicNo=${patientNo}` : route;
    let response;
    try {
      response = await signedRequest('GET', `/ws/services${requestPath}`, fullToken);
      await expectStatus(response, 200, `OAuth ${description}`);
      const body = await readJson(response, `OAuth ${description}`);
      const bodyShape = Array.isArray(body) ? 'array'
        : body && typeof body === 'object' ? `object with fields ${Object.keys(body).join(',')}`
          : typeof body;
      assert(body && Array.isArray(body.drug),
        `${description} did not return a drug list (response shape: ${bodyShape})`);
      recordEndpoint('GET', `/ws/services${route}`, response, `${description} returned`);
    } catch (error) {
      if (cancellation && cancellation.isCancellation(error)) throw error;
      const verification = `${description} failed: ${error.message || 'response validation failed'}`;
      recordFailure('GET', `/ws/services${route}`, response, error, verification);
    }
  }
}

async function checkMedicationLifecycle({
  sql, signedRequest, fullToken, recordEndpoint, runMarker, providerNo, patientNo, isoDate, nextIsoDate,
}) {
  const medicationName = `OAuth clinical API synthetic medication ${runMarker}`;
  const medication = {
    customName: medicationName,
    genericName: medicationName,
    demographicNo: Number(patientNo),
    providerNo,
    takeMin: 1,
    takeMax: 1,
    rxDate: isoDate,
    writtenDate: isoDate,
    endDate: nextIsoDate,
    frequency: 'BID',
    duration: 7,
    durationUnit: 'D',
    route: 'PO',
    form: 'tablet',
    method: 'oral',
    strength: 500,
    strengthUnit: 'mg',
    prn: false,
    archived: false,
    repeats: 0,
    quantity: 14,
    instructions: 'OAuth clinical API test fixture: take one tablet twice daily',
    longTerm: false,
    noSubstitutions: false,
  };
  const addDrugResponse = await signedRequest(
    'POST', `/ws/services/rx/new?demographicNo=${patientNo}`, fullToken, medication,
  );
  await expectStatus(addDrugResponse, 200, 'OAuth synthetic medication create');
  const addedDrugBody = await readJson(addDrugResponse, 'OAuth synthetic medication create');
  assert(addedDrugBody.success === true && addedDrugBody.drug && addedDrugBody.drug.drugId,
    `Medication create did not return a saved drug (success=${addedDrugBody.success}, `
      + `fields=${Object.keys(addedDrugBody).join(',')}, `
      + `drugIdPresent=${Boolean(addedDrugBody.drug?.drugId)}, `
      + `hasMessage=${Boolean(addedDrugBody.message)})`);
  const addedDrug = addedDrugBody.drug;
  recordEndpoint('POST', '/ws/services/rx/new', addDrugResponse,
    'synthetic medication created for the owned patient');

  const represcribeResponse = await signedRequest(
    'POST', `/ws/services/rx/drug/${addedDrug.drugId}`, fullToken, {},
  );
  await expectStatus(represcribeResponse, 200, 'OAuth pre-prescribe/represcribe lookup');
  const represcribed = await readJson(represcribeResponse, 'OAuth pre-prescribe/represcribe lookup');
  assert(represcribed.success === true && String(represcribed.drug.drugId) === String(addedDrug.drugId),
    'Pre-prescribe endpoint did not return the saved synthetic medication');
  recordEndpoint('POST', '/ws/services/rx/drug/{drugId}', represcribeResponse,
    'prescribing candidate returned without changing the saved medication');

  const updatedMedication = {
    ...addedDrug,
    instructions: 'OAuth clinical API test fixture: updated to one tablet once daily',
    frequency: 'OD',
  };
  const updateDrugResponse = await signedRequest(
    'POST', `/ws/services/rx/update?demographicNo=${patientNo}`, fullToken, updatedMedication,
  );
  await expectStatus(updateDrugResponse, 200, 'OAuth synthetic medication update');
  const updatedDrugBody = await readJson(updateDrugResponse, 'OAuth synthetic medication update');
  assert(updatedDrugBody.success === true && updatedDrugBody.drug
    && String(updatedDrugBody.drug.drugId) !== String(addedDrug.drugId),
  'Medication update did not return the replacement drug row');
  const updatedMedicationRow = updatedDrugBody.drug;
  recordEndpoint('POST', '/ws/services/rx/update', updateDrugResponse,
    'updated medication saved as a replacement row');

  const prescribeResponse = await signedRequest(
    'POST', `/ws/services/rx/prescribe?demographicNo=${patientNo}`, fullToken, [updatedMedicationRow],
  );
  await expectStatus(prescribeResponse, 200, 'OAuth prescription create');
  const prescriptionResult = await readJson(prescribeResponse, 'OAuth prescription create');
  assert(prescriptionResult.success === true && prescriptionResult.prescription
    && Array.isArray(prescriptionResult.drugs) && prescriptionResult.drugs.length === 1,
  'Prescription create did not return the prescription and its drug');
  const prescribedDrug = prescriptionResult.drugs[0];
  const latestDrugId = sqlId(prescribedDrug.drugId, 'prescribed synthetic drug id');
  recordEndpoint('POST', '/ws/services/rx/prescribe', prescribeResponse,
    'prescription created for the synthetic patient');

  const discontinueResponse = await signedRequest(
    'POST',
    `/ws/services/rx/discontinue?drugId=${latestDrugId}&demographicNo=${patientNo}&reason=other`,
    fullToken,
  );
  await expectStatus(discontinueResponse, 200, 'OAuth synthetic medication discontinue');
  const discontinueResult = await readJson(discontinueResponse, 'OAuth synthetic medication discontinue');
  assert(discontinueResult.status === 'SUCCESS',
    'Medication discontinue did not return a success response');
  // RxManagerImpl.discontinue archives the drug row in place: archived=1, the reason and a date.
  const discontinuedRows = sql.rows(`SELECT archived, archived_reason, archived_date IS NOT NULL
    FROM drugs WHERE drugid=? AND demographic_no=?`, [latestDrugId, patientNo]);
  assert(discontinuedRows.length === 1 && discontinuedRows[0][0] === '1'
    && discontinuedRows[0][1] === 'other' && discontinuedRows[0][2] === '1',
  'Medication discontinue did not archive the drug row with reason "other" and an archived date');
  recordEndpoint('POST', '/ws/services/rx/discontinue', discontinueResponse,
    'drug row archived in the database with reason "other" and an archived date');

  const rxHistoryResponse = await signedRequest(
    'GET', `/ws/services/rx/history?id=${latestDrugId}&demographicNo=${patientNo}`, fullToken,
  );
  await expectStatus(rxHistoryResponse, 200, 'OAuth prescription history');
  assert(Array.isArray((await readJson(rxHistoryResponse, 'OAuth prescription history')).drug),
    'Prescription history did not return a drug list');
  recordEndpoint('GET', '/ws/services/rx/history', rxHistoryResponse,
    'patient prescription history returned');

  const prescriptionsResponse = await signedRequest(
    'GET', `/ws/services/rx/prescriptions?demographicNo=${patientNo}`, fullToken,
  );
  await expectStatus(prescriptionsResponse, 200, 'OAuth prescriptions list');
  const prescriptionList = await readJson(prescriptionsResponse, 'OAuth prescriptions list');
  // The owned patient has exactly the one prescription the prescribe call above created.
  const scriptNos = sql.rows('SELECT script_no FROM prescription WHERE demographic_no=?', [patientNo]);
  assert(scriptNos.length === 1, 'The prescribe call did not store exactly one prescription row');
  const scriptNo = sqlId(scriptNos[0][0], 'stored synthetic prescription id');
  assert(Array.isArray(prescriptionList)
    && prescriptionList.some((item) => String(item.scriptId) === scriptNo),
  'Prescriptions list did not include the prescription created earlier in the run');
  recordEndpoint('GET', '/ws/services/rx/prescriptions', prescriptionsResponse,
    'patient prescription list includes the prescription created in this run');
}

async function checkSchedule({
  sql, signedRequest, fullToken, recordEndpoint, providerNo, patientNo, today, isoDate,
}) {
  const scheduleRoutes = [
    ['/schedule/day/today', 'daily appointment list', 'getAppointmentsForDay'],
    ['/schedule/statuses', 'appointment statuses', 'getAppointmentStatuses'],
  ];
  const year = today.getFullYear();
  const month = today.getMonth() + 1;
  scheduleRoutes.push(
    [`/schedule/fetchMonthly/${providerNo}/${year}/${month}`, 'monthly appointment list', 'fetchMonthlyData'],
    [`/schedule/fetchProviderAppts/${providerNo}/${isoDate}/${isoDate}`, 'provider appointment list for period',
      'listProviderApptsForPeriod'],
    [`/schedule/fetchDays/${isoDate}/${isoDate}/${providerNo}`, 'appointments by period and provider',
      'listAppointmentsByPeriodProvider'],
  );
  for (const [route, description, operation] of scheduleRoutes) {
    const path = `/ws/services${route}`;
    const lastAuditId = sql.value('SELECT COALESCE(MAX(id), 0) FROM log');
    const response = await signedRequest('GET', path, fullToken);
    await expectStatus(response, 200, `OAuth ${description}`);
    await readJson(response, `OAuth ${description}`);
    // A response can succeed even when the independent REST audit transaction failed.
    assert(sql.value(
      `SELECT COUNT(*) FROM log WHERE id > ? AND provider_no=? AND action=?
        AND (RIGHT(content, CHAR_LENGTH(?))=? OR RIGHT(data, CHAR_LENGTH(?))=?)`,
      [lastAuditId, providerNo, `REST WS: ScheduleService.${operation}`, path, path, path, path],
    ) === '1', `Expected one new provider audit with the complete path for ${description}`);
    recordEndpoint('GET', path, response, `${description} returned and audited`);
  }

  const existingAppointmentsResponse = await signedRequest(
    'POST', `/ws/services/schedule/${patientNo}/appointmentHistory`, fullToken, {},
  );
  await expectStatus(existingAppointmentsResponse, 200, 'OAuth existing appointments for synthetic patient');
  assert(Array.isArray((await readJson(existingAppointmentsResponse, 'OAuth existing appointments for synthetic patient')).appointments),
    'Existing appointments response did not contain an appointment list');
  recordEndpoint('POST', '/ws/services/schedule/{demographicNo}/appointmentHistory',
    existingAppointmentsResponse, 'patient appointment history returned');

  const availabilityResponse = await signedRequest(
    'GET',
    `/ws/services/schedule/${isoDate}/${providerNo}/09%3A00/09%3A30/checkProvAvali`,
    fullToken,
  );
  assert([404, 405].includes(availabilityResponse.status()),
    `Provider-availability route should be unavailable, got HTTP ${availabilityResponse.status()}`);
  recordEndpoint('GET', '/ws/services/schedule/{date}/{provider}/{start}/{end}/checkProvAvali',
    availabilityResponse, 'availability operation is commented out and not routed', 'GAP');
}

async function checkEformTemplates({
  signedRequest, fullToken, limitedToken, recordEndpoint, marker, formName,
}) {
  const eformsResponse = await signedRequest('GET', '/ws/services/eforms/', fullToken);
  const eforms = await expectSuccessJson(eformsResponse, 'OAuth eForm listing');
  assert(Array.isArray(eforms), 'OAuth eForm listing did not return an array');
  recordEndpoint('GET', '/ws/services/eforms/', eformsResponse, 'template list returned');

  const htmlBefore = `<html><body><form><input name="${marker}" value="initial"></form></body></html>`;
  const createEformResponse = await signedRequest('POST', '/ws/services/eform/json', fullToken, {
    formName,
    formSubject: 'OAuth clinical API acceptance fixture',
    formHtml: htmlBefore,
    patientIndependent: false,
  });
  const createdEform = await expectSuccessJson(createEformResponse, 'OAuth eForm template create');
  const formId = sqlId(createdEform.id, 'created eForm id');
  recordEndpoint('POST', '/ws/services/eform/json', createEformResponse, 'template created');
  const updatedListResponse = await signedRequest('GET', '/ws/services/eforms/', fullToken);
  const updatedList = await expectSuccessJson(updatedListResponse, 'OAuth eForm listing after create');
  assert(updatedList.some((form) => String(form.id) === formId && form.formName === formName),
    'The newly created eForm template was absent from the OAuth eForm listing');
  recordEndpoint('GET', '/ws/services/eforms/', updatedListResponse, 'created template appears in listing');

  const eformLoad = await signedRequest('GET', `/ws/services/eform/${formId}`, fullToken);
  const loadedEform = await expectSuccessJson(eformLoad, 'OAuth eForm template load');
  assert(loadedEform.formName === formName && loadedEform.formHtml === htmlBefore,
    'OAuth eForm load did not return the newly created template');
  recordEndpoint('GET', '/ws/services/eform/{id}', eformLoad, 'created template loaded');

  const htmlAfter = `<html><body><form><input name="${marker}" value="edited"></form></body></html>`;
  const updateEform = await signedRequest('PUT', `/ws/services/eform/${formId}/json`, fullToken, {
    formName,
    formHtml: htmlAfter,
    formSubject: 'OAuth clinical API acceptance fixture updated',
  });
  const updatedEform = await expectSuccessJson(updateEform, 'OAuth eForm template update');
  assert(String(updatedEform.id) === formId, 'OAuth eForm update returned a different template id');
  recordEndpoint('PUT', '/ws/services/eform/{id}/json', updateEform, 'template update returned');
  const reloadedEformResponse = await signedRequest('GET', `/ws/services/eform/${formId}`, fullToken);
  const reloadedEform = await expectSuccessJson(reloadedEformResponse, 'OAuth eForm update read-after-write');
  assert(reloadedEform.formHtml === htmlAfter
    && reloadedEform.subject === 'OAuth clinical API acceptance fixture updated',
  'OAuth eForm template update was not persisted');
  recordEndpoint('GET', '/ws/services/eform/{id}', reloadedEformResponse,
    'updated template persisted on read-after-write');

  const limitedEformRead = await signedRequest('GET', '/ws/services/eforms/', limitedToken);
  await expectInsufficientScope(limitedEformRead, 'OAuth eForm read with a token lacking eform.read');
  recordEndpoint('GET', '/ws/services/eforms/', limitedEformRead,
    'missing eform.read refused with insufficient_scope');
  const limitedEformUpdate = await signedRequest('PUT', `/ws/services/eform/${formId}/json`, limitedToken, {
    formName, formHtml: htmlBefore, formSubject: 'FAKE denied update',
  });
  await expectInsufficientScope(limitedEformUpdate, 'OAuth eForm update with a token lacking eform.write');
  recordEndpoint('PUT', '/ws/services/eform/{id}/json', limitedEformUpdate,
    'missing eform.write refused with insufficient_scope');
  const afterRefusal = await signedRequest('GET', '/ws/services/eform/' + formId, fullToken);
  const unchanged = await expectSuccessJson(afterRefusal, 'OAuth eForm check after refusal');
  assert(unchanged.formHtml === htmlAfter && unchanged.subject === reloadedEform.subject,
    'Scope-refused eForm update changed the template');
  recordEndpoint('GET', '/ws/services/eform/{id}', afterRefusal, 'template unchanged after refused update');
}

async function checkDemographicDelete({
  sql, signedRequest, fullToken, recordEndpoint, marker, patientNo, demographicPath,
}) {
  const deleteDemographicResponse = await signedRequest(
    'DELETE', demographicPath, fullToken,
  );
  await expectStatus(deleteDemographicResponse, 200, 'OAuth synthetic demographic delete');
  const deletedDemographic = await readJson(deleteDemographicResponse, 'OAuth synthetic demographic delete');
  assert(String(deletedDemographic.demographicNo) === patientNo
    && deletedDemographic.lastName === marker,
  'Demographic delete did not identify the owned synthetic patient');
  // The REST delete is a soft delete (DemographicManagerImpl.deleteDemographic): the row stays
  // with patient_status 'DE'. Cleanup removes the row afterwards.
  assert(sql.value('SELECT patient_status FROM demographic WHERE demographic_no=? AND last_name=?',
    [patientNo, marker]) === 'DE',
  'Demographic delete did not mark the owned synthetic patient as deleted (patient_status DE)');
  recordEndpoint('DELETE', '/ws/services/demographics/{dataId}', deleteDemographicResponse,
    'patient soft-deleted: row kept with patient_status DE (cleanup removes it)');
}

/** Fails the run if the browser pages or any endpoint check failed; otherwise returns the summary. */
function finishRun({ recorder, endpointResults }, summary) {
  assertStrictPage(recorder);
  const failedEndpoints = endpointResults.filter((row) => row.outcome === 'FAIL');
  assert(failedEndpoints.length === 0,
    `${failedEndpoints.length} endpoint validation(s) failed; see the endpoint results table`);
  if (process.env.CARLOS_STRICT_RELEASE === 'true') {
    const activeFilter = getApiOnly();
    assert(!activeFilter || activeFilter === 'all',
      `CARLOS_STRICT_RELEASE=true requires full oauth-clinical-api coverage (OAUTH_CLINICAL_API_ONLY=all), got ${activeFilter}`);
  }
  if (process.env.CARLOS_STRICT_RELEASE === 'true' || process.env.LAB_UPLOAD_DOCUMENT_STORE) {
    const unverifiedEndpoints = endpointResults.filter((row) => row.outcome === 'UNVERIFIED');
    assert(unverifiedEndpoints.length === 0,
      `${unverifiedEndpoints.length} endpoint workflow(s) remained UNVERIFIED when strict/lab verification was requested`);
  }
  return summary;
}

async function main(state = {}, cancellation) {
  const checkCancellation = resolveCancellation(state, cancellation);
  const apiOnly = getApiOnly();
  const ctx = await setUpRun(state, checkCancellation);
  if (shouldRun('demographics', apiOnly)) await checkDemographics(ctx);
  if (shouldRun('measurements', apiOnly) || shouldRun('measurements.read', apiOnly)) await checkMeasurementRead(ctx);
  if (shouldRun('measurements', apiOnly) || shouldRun('measurements.write', apiOnly)) await checkMeasurementWrite(ctx);
  if (apiOnly.startsWith('measurements')) {
    if (checkCancellation) await checkCancellation.throwIfCancelled();
    return finishRun(ctx, {
      oauthMode: 'scoped',
      selected: apiOnly,
      checked: ['OAuth bootstrap', 'temporary demographic fixture setup', `${apiOnly} API workflow`],
    });
  }
  if (shouldRun('labs', apiOnly)) await checkLabs(ctx);
  if (shouldRun('rxlookup', apiOnly)) await checkRxLookup(ctx);
  if (shouldRun('rx', apiOnly)) {
    await checkRxReads(ctx);
    await checkMedicationLifecycle(ctx);
  }
  if (shouldRun('schedule', apiOnly)) await checkSchedule(ctx);
  if (shouldRun('eforms', apiOnly) || shouldRun('eforms.templates', apiOnly)) await checkEformTemplates(ctx);
  // Last, so every other group runs against the patient before the API deletes it.
  if (shouldRun('demographics', apiOnly)) await checkDemographicDelete(ctx);
  if (checkCancellation) await checkCancellation.throwIfCancelled();
  return finishRun(ctx, {
    oauthMode: 'scoped',
    selected: apiOnly || 'all',
    checked: ['signed OAuth request-token and access-token flow',
      `${apiOnly && apiOnly !== 'all' ? apiOnly : 'all'} API workflow(s)`],
  });
}


if (require.main === module) {
  const state = {};
  legacyHarness.runLegacyCheck('oauth-clinical-api', async ({ cancellation }) => {
    // SIGINT/SIGTERM: runLegacyCheck arms CARLOS_INTERRUPT_AFTER_CHECKPOINT for signal-cleanup-audit.js
    // and runs cleanup in its finally; main() awaits cancellation before each request.
    state.cancellation = cancellation;
    state.throwIfCancelled = cancellation.throwIfCancelled;
    try {
      return await main(state, cancellation);
    } catch (error) {
      state.failureMessage = withoutQueryStrings((error && error.message) || 'check failed');
      // A skip or cooperative interruption is reported by runCheck directly, not as a FAIL row.
      if (!(error instanceof SkipCheck)
        && !(cancellation && cancellation.isCancellation(error))
        && !(state.endpointResults || []).some((row) =>
          row.outcome === 'PENDING' || row.outcome === 'FAIL')) {
        state.endpointResults = state.endpointResults || [];
        state.endpointResults.push({
          outcome: 'FAIL',
          method: 'RUN',
          path: 'acceptance workflow',
          status: 'n/a',
          verification: state.failureMessage,
        });
      }
      throw legacyHarness.sanitizedError(error, cancellation && cancellation.isCancellation);
    }
  }, {
    realSignalCheckpoints: true,
    cleanup: async () => {
      try {
        await cleanup(state);
      } catch (error) {
        state.endpointResults = state.endpointResults || [];
        state.endpointResults.push({
          outcome: 'FAIL',
          method: 'CLEANUP',
          path: 'owned synthetic fixtures',
          status: 'n/a',
          verification: withoutQueryStrings((error && error.message) || 'cleanup failed'),
        });
        throw legacyHarness.sanitizedError(error, state.cancellation && state.cancellation.isCancellation);
      } finally {
        const results = state.endpointResults || [];
        for (const row of results) {
          if (row.outcome === 'PENDING') {
            row.outcome = 'FAIL';
            row.verification = `request returned; validation incomplete after: ${state.failureMessage || 'check ended'}`;
          }
        }
        if (!state.resultsPrinted) {
          printEndpointResults(results);
          state.resultsPrinted = true;
        }
      }
    },
  });
}

module.exports = {
  main, cleanup, setUpRun, findOwnedPatients, removeOwnedLabFile, settleUncertainLabUpload, applyLabUploadResponseUncertainty,
  requestFailure, readJson, shouldRun, finishRun,
  createAuthorizer, createEndpointRecorder, createSignedRequest, selectBpInstruction,
  checkMeasurementWrite, checkDrugDetails, checkRxReads, demographicUpdatePayload,
  deterministicObservedEpochMillis,
};
