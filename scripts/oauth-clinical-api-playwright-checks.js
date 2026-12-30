#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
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
 * medication/prescription, two eForm templates and the patient's saved eForm
 * instances, OAuth clients, and their issued credentials. Cleanup removes only rows keyed by the unique run markers,
 * including when a request fails part-way through or the run is interrupted
 * (SIGINT/SIGTERM stop the run before its next request; runCheck then runs
 * cleanup). It requires
 * CARLOS_DISPOSABLE_HOST=true and EXPECT_OAUTH_MODE=scoped.
 *
 * Measurement rows are immutable. A correction archives the original and records
 * a replacement. The check verifies both tables and the patient audit.
 *
 * eForm templates (eform rows, /eform/{id}) and saved patient eForm instances
 * (eform_data rows, /eform/instance/{fdid}) are both covered. Instances are
 * also checked the way a provider sees them: the patient's eForm list, the
 * saved form opened in the browser, and the deleted-eForms list.
 */
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const {
  SkipCheck, assert, assertNotErrorPage, assertStrictPage, createRecorder, createSqlRunner, insertId,
  appUrl, gotoApp, launchBrowser, login, newContext, readConfig, runCheck, wireStrictPage, withExpectedDialogs,
} = require('./lib/playwright-harness');
const { releaseChartLocks } = require('./lib/chart-lock-cleanup');
const { waitForNavbars } = require('./echart-navbar-modules-playwright-checks');
const { parseProperties } = require('./lib/java-properties');
const { oauthHeader, pct } = require('./lib/oauth1-signing');

const EXPECT_OAUTH_MODE = process.env.EXPECT_OAUTH_MODE || 'scoped';
const API_ONLY = process.env.OAUTH_CLINICAL_API_ONLY?.trim().toLowerCase() || '';
const API_TEST_GROUPS = new Set([
  'demographics', 'measurements', 'measurements.read', 'measurements.write',
  'labs', 'rxlookup', 'rx', 'schedule', 'eforms', 'eforms.templates', 'eforms.instances',
]);
const REQUIRED_SCOPES = [
  'demographic.read', 'demographic.write', 'measurement.read', 'measurement.write',
  'eform.read', 'eform.write', 'lab.read', 'lab.write',
  'rx.read', 'rx.write', 'schedule.read', 'schedule.write',
].join(' ');
const LIMITED_SCOPES = 'demographic.read measurement.read';
// A read-only eForm client (for example one that only reviews saved forms) must not be able to
// create, revise or delete an instance.
const EFORM_READ_ONLY_SCOPES = 'eform.read';

function shouldRun(group) {
  return !API_ONLY || API_ONLY === 'all' || API_ONLY === group;
}

function formFields(body) {
  return Object.fromEntries(new URLSearchParams(body.trim()));
}

async function expectStatus(response, expected, label) {
  assert(response.status() === expected, `${label}: expected HTTP ${expected}, got ${response.status()}`);
}

async function expectSuccessJson(response, label) {
  await expectStatus(response, 200, label);
  const json = await response.json();
  assert(json && json.status === 'SUCCESS' && json.body != null, `${label}: API did not return a SUCCESS response`);
  return json.body;
}

async function expectInsufficientScope(response, label) {
  await expectStatus(response, 403, label);
  assert((await response.text()).trim() === 'insufficient_scope', `${label}: OAuth did not refuse with insufficient_scope`);
}

async function expectInstanceRefusal(response, expected, message, label) {
  await expectStatus(response, expected, label);
  const text = await response.text();
  if (expected === 200) assert(JSON.parse(text).status === 'ERROR', `${label}: expected a refused write`);
  assert(text.includes(message), `${label}: the HTTP ${expected} answer did not say "${message}"`);
}

function sqlId(value, label) {
  assert(/^[1-9]\d*$/.test(String(value)), `${label} is not a positive numeric id`);
  return String(value);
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

// Bare lab numbers are shared across lab types. Keep every pre-existing or still-referenced lock.
function removeNewRoutingLocks(sql, labIds, initialLocks) {
  if (!initialLocks) return;
  const introduced = labIds.filter((id) => !initialLocks.has(id));
  if (!introduced.length) return;
  sql.execute(`DELETE FROM providerLabRoutingLock
    WHERE lab_no IN (${introduced.map(() => '?').join(',')})
      AND NOT EXISTS (SELECT 1 FROM providerLabRouting r
        WHERE r.lab_no = providerLabRoutingLock.lab_no)`, introduced);
}

function removeFreeTextType({ sql, freeTextMeasurementType: type, marker }) {
  if (!type) return;
  const description = 'OAuth clinical API OCR ECG fixture ' + marker;
  sql.execute('DELETE FROM measurementType WHERE type=? AND typeDescription=?', [type, description]);
  assert(sql.value('SELECT COUNT(*) FROM measurementType WHERE type=?', [type]) === '0',
    'The owned synthetic free-text measurementType was not removed');
}

async function cleanup(state) {
  const { sql, consumerKey, marker, formName, providerNo } = state;
  // A browser that fails to close must not skip the database cleanup, and its error must still
  // reach the caller (a `return` inside `finally` used to swallow it when there was no SQL runner).
  let browserCloseError = null;
  try {
    if (state.browser) await state.browser.close();
  } catch (error) {
    browserCloseError = error;
  }
  if (sql) {
    try {
      if (state.labUploadUnsettled) {
        // A transport failure can precede the server commit. The import receipt and lab row are
        // written by the same transaction. Without that receipt, keep its patient and archive intact.
        const deadline = Date.now() + 60000;
        let committed;
        do {
          committed = sql.value(`SELECT COUNT(*) FROM hl7TextInfo i JOIN hl7TextMessage m ON m.lab_id=i.lab_no
            JOIN fileUploadCheck f ON f.id=m.fileUploadCheck_id WHERE i.accessionNum=? AND f.filename LIKE ?`,
          [state.labAccession, `%${state.labRunMarker}%`]) === '1';
          if (!committed) await new Promise((resolve) => setTimeout(resolve, 500));
        } while (!committed && Date.now() < deadline);
        assert(committed, 'Upload outcome is unknown. Retained its marked patient and archive for reconciliation');
      }
      if (marker && providerNo) {
        const findPatient = () => sql.value(`SELECT demographic_no FROM demographic
          WHERE last_name=? AND first_name IN ('FAKE-OAuth','FAKE-OAuth Updated')
            AND provider_no=?`, [marker, providerNo]);
        let patient = state.patientNo || findPatient();
        if (state.patientCreateUnsettled) {
          // A gateway or transport failure can precede the create transaction's commit.
          const deadline = Date.now() + 60000;
          while (!patient && Date.now() < deadline) {
            await new Promise((resolve) => setTimeout(resolve, 500));
            patient = findPatient();
          }
          assert(patient, `Demographic create outcome is unknown. Reconcile the synthetic marker ${marker}`);
        }
        if (patient) {
          const id = sqlId(patient, 'owned synthetic demographic id');
          const ownedRows = sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=?
            AND last_name=? AND first_name IN ('FAKE-OAuth','FAKE-OAuth Updated')
            AND provider_no=?`, [id, marker, providerNo]);
          const anyRows = sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=?', [id]);
          // Zero owned rows is the API-deleted state only when no row has this id at all. A row that
          // exists without the run's marker is someone else's patient: its dependent rows must not
          // be deleted, so cleanup stops here.
          assert(ownedRows === '1' || (state.patientNo && ownedRows === '0' && anyRows === '0'),
            ownedRows === '0' && anyRows !== '0'
              ? 'The synthetic demographic id now names a patient without this run\'s marker; cleanup stopped'
              : 'The synthetic demographic ownership check did not match the created patient or its deleted state');
          // A lab-cleanup failure must not leave the patient's other clinical rows behind: it is
          // held until the rest of the patient cleanup below has run, then rethrown.
          let labCleanupError = null;
          try {
            if (state.labAccession) {
              const filePattern = state.labFilePrefix
                ? `%${state.labRunMarker}%`
                : null;
              const fileUploadIds = filePattern
                ? sql.rows(
                    'SELECT id FROM fileUploadCheck WHERE filename LIKE ?',
                    [filePattern],
                  )
                    .map(([id]) => id)
                    .filter((id) => /^[1-9]\d*$/.test(id))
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
                // Several lab types share this numeric key. Preserve every pre-upload lock,
                // including locks with no surviving route and the same timestamp as our upload.
                removeNewRoutingLocks(sql, labIds, state.priorLabLocks);
                sql.execute(
                  `DELETE FROM patientLabRouting
                    WHERE lab_type='HL7' AND lab_no IN (${labIdPlaceholders})`,
                  labIds,
                );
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
          } catch (error) {
            labCleanupError = error;
          } finally {
            if (!labCleanupError && state.labFilePrefix) {
              try {
                removeOwnedLabFile(state);
              } catch (fileError) {
                labCleanupError = fileError;
              }
            }
          }
          // Saved eForm instances (current and retired revisions) for the owned patient.
          sql.execute('DELETE FROM eform_values WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM eform_data WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM drugReason WHERE demographicNo=?', [id]);
          sql.execute('DELETE FROM drugs WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM prescription WHERE demographic_no=?', [id]);
          sql.execute(`DELETE FROM DigitalSignature
            WHERE demographicId=? AND ModuleType='PRESCRIPTION'`, [id]);
          sql.execute(`DELETE FROM measurementsExt WHERE measurement_id IN
            (SELECT id FROM measurements WHERE demographicNo=?)`, [id]);
          sql.execute('DELETE FROM measurements WHERE demographicNo=?', [id]);
          sql.execute('DELETE FROM measurementsDeleted WHERE demographicNo=?', [id]);
          sql.execute('DELETE FROM demographicExtArchive WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM demographicExt WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM demographicArchive WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM demographiccustArchive WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM demographiccust WHERE demographic_no=?', [id]);
          sql.execute('DELETE FROM admission WHERE client_id=?', [id]);
          sql.execute('DELETE FROM DemographicContact WHERE demographicNo=?', [id]);
          sql.execute('DELETE FROM demographicPharmacy WHERE demographic_no=?', [id]);
          sql.execute(`DELETE FROM demographic WHERE demographic_no=?
            AND last_name=? AND first_name IN ('FAKE-OAuth','FAKE-OAuth Updated')
            AND provider_no=?`, [id, marker, providerNo]);

          assert(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=?', [id]) === '0',
            'The owned synthetic demographic was not removed');
          assert(sql.value(`SELECT (SELECT COUNT(*) FROM drugs WHERE demographic_no=?)
              + (SELECT COUNT(*) FROM prescription WHERE demographic_no=?)
              + (SELECT COUNT(*) FROM measurements WHERE demographicNo=?)
              + (SELECT COUNT(*) FROM measurementsDeleted WHERE demographicNo=?)
              + (SELECT COUNT(*) FROM eform_data WHERE demographic_no=?)
              + (SELECT COUNT(*) FROM eform_values WHERE demographic_no=?)`,
          [id, id, id, id, id, id]) === '0',
          'Owned clinical test rows remain after cleanup');
          if (labCleanupError) throw labCleanupError;
        }
      }
    } finally {
      try {
        try {
          removeFreeTextType(state);
        } finally {
          if (formName && providerNo) {
            // Template names must be unique, so the instance template has its own owned name.
            const ownedNames = [formName, `${formName} instances`];
            // Instances of the owned templates first, in case patient cleanup did not reach them.
            const ownedTemplateIds = sql.rows(
              'SELECT fid FROM eform WHERE form_name IN (?, ?) AND form_creator=?',
              [...ownedNames, providerNo],
            ).map(([fid]) => fid).filter((fid) => /^[1-9]\d*$/.test(fid));
            if (ownedTemplateIds.length) {
              const templatePlaceholders = ownedTemplateIds.map(() => '?').join(',');
              sql.execute(`DELETE FROM eform_values WHERE fid IN (${templatePlaceholders})`, ownedTemplateIds);
              sql.execute(`DELETE FROM eform_data WHERE fid IN (${templatePlaceholders})`, ownedTemplateIds);
              assert(
                sql.value(`SELECT COUNT(*) FROM eform_data WHERE fid IN (${templatePlaceholders})`,
                  ownedTemplateIds) === '0',
                'The owned synthetic eForm instances were not removed',
              );
            }
            sql.execute(
              'DELETE FROM eform WHERE form_name IN (?, ?) AND form_creator=?',
              [...ownedNames, providerNo],
            );
            assert(
              sql.value(
                'SELECT COUNT(*) FROM eform WHERE form_name IN (?, ?) AND form_creator=?',
                [...ownedNames, providerNo],
              ) === '0',
              'The owned synthetic eForm template was not removed',
            );
          }
        }
      } finally {
        try {
          if (consumerKey) {
            const clientIds = sql.rows(
              'SELECT id FROM ServiceClient WHERE clientKey=?',
              [consumerKey],
            ).map(([id]) => id).filter((id) => /^[1-9]\d*$/.test(id));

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
        } finally {
          sql.dispose();
        }
      }
    }
  }
  if (browserCloseError) throw browserCloseError;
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
  state, app, anon, sessionContext, recorder, consumerKey, consumerSecret, recordEndpoint,
}) {
  return async function authorize(scopes) {
    if (state.throwIfCancelled) state.throwIfCancelled();
    // Cooperative cancellation: checked before each step, so a step already sent finishes and the
    // next one is not started once SIGINT/SIGTERM is recorded.
    const checkCancelled = () => { if (state.throwIfCancelled) state.throwIfCancelled(); };
    const initiateUrl = app(`/ws/oauth/initiate?scope=${pct(scopes)}`);
    let response = await handshakeStep('OAuth request-token initiation', () => anon.post(initiateUrl, {
      headers: {
        Authorization: oauthHeader({
          method: 'POST', url: initiateUrl, consumerKey, consumerSecret, extra: { oauth_callback: 'oob' },
        }),
      },
    }));
    await expectStatus(response, 200, 'OAuth request-token initiation');
    const requestToken = formFields(await response.text());
    assert(requestToken.oauth_token && requestToken.oauth_token_secret
      && requestToken.oauth_callback_confirmed === 'true',
    'OAuth initiation did not return a confirmed out-of-band request token');
    recordEndpoint('POST', '/ws/oauth/initiate', response, `request token issued (${scopes})`);

    checkCancelled();
    const consent = await sessionContext.newPage();
    let verifier;
    try {
      wireStrictPage(consent, 'oauth-clinical-api-consent', recorder);
      checkCancelled();
      const pageResponse = await handshakeStep('OAuth consent page', () => consent.goto(
        app(`/ws/oauth/authorize?oauth_token=${pct(requestToken.oauth_token)}`), { waitUntil: 'load' }));
      assert(pageResponse && pageResponse.status() === 200, 'The OAuth consent page did not load successfully');
      await assertNotErrorPage(consent, 'OAuth clinical API consent page');
      recordEndpoint('GET', '/ws/oauth/authorize', pageResponse, `consent page loaded (${scopes})`);
      const consentText = await consent.locator('body').innerText();
      for (const scope of scopes.split(' ')) {
        assert(consentText.includes(scope), `The OAuth consent page omitted requested scope ${scope}`);
      }
      assert(await consent.locator('#legacyRestrictedWarning, #fullAccessWarning').count() === 0,
        'The test server is not using OAuth scoped mode; use a separate disposable scoped installation');
      checkCancelled();
      const [approval] = await handshakeStep('OAuth consent approval', () => Promise.all([
        consent.waitForResponse((item) => item.request().method() === 'POST'
          && new URL(item.url()).pathname.endsWith('/ws/oauth/authorize'), { timeout: 30000 }),
        consent.locator('#scopeForm button[type="submit"]').click(),
      ]));
      await expectStatus(approval, 200, 'OAuth consent approval');
      verifier = formFields(await approval.text()).oauth_verifier;
      assert(verifier, 'OAuth consent did not issue a verifier');
      recordEndpoint('POST', '/ws/oauth/authorize', approval, `consent approved (${scopes})`);
    } finally {
      await consent.close();
    }

    checkCancelled();
    const tokenUrl = app('/ws/oauth/token');
    response = await handshakeStep('OAuth access-token exchange', () => anon.post(tokenUrl, {
      headers: {
        Authorization: oauthHeader({
          method: 'POST', url: tokenUrl, consumerKey, consumerSecret,
          token: requestToken.oauth_token, tokenSecret: requestToken.oauth_token_secret,
          extra: { oauth_verifier: verifier },
        }),
      },
    }));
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
  if (/timeout/i.test(text)) category = 'timed out';
  else if (/ERR_CERT_|ERR_SSL_|SELF[_ ]SIGNED|certificate/i.test(text)) category = 'TLS certificate verification failed';
  else if (/ECONNREFUSED|ECONNRESET|EHOSTUNREACH|ENOTFOUND|EAI_AGAIN|socket hang up/i.test(text)) category = 'connection failed';
  else if (/has been closed|Target (page|context|browser).*closed/i.test(text)) category = 'browser closed';
  return new Error(`${label}: ${category}`);
}

/** Runs one network step of the OAuth handshake, replacing a raw failure with requestFailure's. */
async function handshakeStep(label, operation) {
  try {
    return await operation();
  } catch (error) {
    throw requestFailure(label, error);
  }
}

/** Returns signedRequest(method, path, token, body), which records a row for every request it sends. */
function createSignedRequest({
  state, app, anon, consumerKey, consumerSecret, endpointResults, endpointRecords,
}) {
  return async (method, requestPath, token, body) => {
    // Cooperative cancellation (runCheck's SIGINT/SIGTERM handling): stop before sending the next
    // request, never mid-request, so a submitted write settles before cleanup removes its rows.
    if (state.throwIfCancelled) state.throwIfCancelled();
    const url = app(requestPath);
    const headers = {
      Accept: 'application/json',
      Authorization: oauthHeader({
        method, url, consumerKey, consumerSecret,
        token: token.oauth_token, tokenSecret: token.oauth_token_secret,
      }),
    };
    const options = { method, headers };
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
      // A dispatched write can still commit after a network timeout or gateway failure.
      const importingLab = state.labAccession && method === 'POST' && requestPath === '/ws/services/labs/hl7LabUpload';
      const creatingPatient = method === 'POST' && requestPath === '/ws/services/demographics/';
      if (creatingPatient) state.patientCreateUnsettled = true;
      if (importingLab) state.labUploadUnsettled = true;
      const response = await anon.fetch(url, options);
      if (creatingPatient && response.status() < 500) state.patientCreateUnsettled = false;
      if (importingLab && response.status() < 500) state.labUploadUnsettled = false;
      result.status = response.status();
      endpointRecords.set(response, result);
      return response;
    } catch (error) {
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
async function setUpRun(state) {
  // The suite-wide opt-in for checks that write to the deployment (run-playwright-suite.js
  // demands it of every live run). Required here too because this check is normally run directly.
  if (process.env.CARLOS_DISPOSABLE_HOST !== 'true') {
    throw new SkipCheck('Requires CARLOS_DISPOSABLE_HOST=true: this check creates and deletes '
      + 'patient, clinical, eForm and OAuth rows on a separate disposable scoped installation');
  }
  assert(EXPECT_OAUTH_MODE === 'scoped',
    'OAuth clinical API acceptance requires EXPECT_OAUTH_MODE=scoped on a separate disposable installation');
  assert(!API_ONLY || API_ONLY === 'all' || API_TEST_GROUPS.has(API_ONLY),
    `Unsupported OAUTH_CLINICAL_API_ONLY=${API_ONLY}; use all, demographics, measurements, `
      + 'measurements.read, measurements.write, labs, rxlookup, rx, schedule, eforms, '
      + 'eforms.templates, or eforms.instances');
  const config = readConfig();
  const sql = createSqlRunner(config.mysql);
  state.sql = sql;
  const base = new URL(config.baseUrl);
  base.hash = '';
  const app = (appPath) => appUrl(base, appPath);
  const runMarker = crypto.randomUUID().replace(/-/g, '');
  const marker = `FAKE-PW${runMarker.slice(0, 12)}`;
  const today = new Date();
  const isoDate = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
  const tomorrow = new Date(today);
  tomorrow.setDate(tomorrow.getDate() + 1);
  const nextIsoDate = `${tomorrow.getFullYear()}-${String(tomorrow.getMonth() + 1).padStart(2, '0')}-${String(tomorrow.getDate()).padStart(2, '0')}`;
  const formName = `PW OAuth clinical API ${runMarker}`;
  const consumerKey = crypto.randomBytes(12).toString('hex');
  const consumerSecret = crypto.randomBytes(24).toString('hex');
  const providerNo = sql.value(
    'SELECT provider_no FROM security WHERE user_name=? LIMIT 1',
    [config.testUser],
  );
  if (!providerNo) throw new SkipCheck(`${config.testUser} has no security row; a real provider login is required`);

  state.marker = marker;
  state.formName = formName;
  state.providerNo = providerNo;
  state.consumerKey = consumerKey;
  insertId(
    sql,
    `INSERT INTO ServiceClient(name,clientKey,clientSecret,uri,lifetime)
      VALUES(?,?,?,'oob',3600)`,
    'OAuth clinical API client',
    [`PW OAuth clinical API ${runMarker}`, consumerKey, consumerSecret],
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
  state.throwIfCancelled?.();
  await login(sessionContext, config, recorder, {
    label: 'oauth-clinical-api-login', throwIfCancelled: state.throwIfCancelled,
  });

  const authorize = createAuthorizer({
    state, app, anon, sessionContext, recorder, consumerKey, consumerSecret, recordEndpoint,
  });
  const fullToken = await authorize(REQUIRED_SCOPES);
  const limitedToken = await authorize(LIMITED_SCOPES);
  const signedRequest = createSignedRequest({
    state, app, anon, consumerKey, consumerSecret, endpointResults, endpointRecords,
  });

  const ctx = {
    state, sql, config, recorder, endpointResults, recordEndpoint, recordFailure, signedRequest,
    authorize, sessionContext, fullToken, limitedToken, runMarker, marker, formName, providerNo,
    today, isoDate, nextIsoDate,
  };
  await verifyTokenIdentity(ctx);
  await createPatientFixture(ctx);
  return ctx;
}

async function verifyTokenIdentity({ signedRequest, fullToken, providerNo, recordEndpoint }) {
  const infoResponse = await signedRequest('GET', '/ws/services/oauth/info', fullToken);
  await expectStatus(infoResponse, 200, 'Signed OAuth token identity check');
  assert(String((await infoResponse.json()).login) === String(providerNo),
    'The OAuth token is not bound to the provider who approved it');
  recordEndpoint('GET', '/ws/services/oauth/info', infoResponse, 'signed token identity verified');
}

/**
 * Creates the owned synthetic patient over OAuth and inserts its BP fixture directly, recording on
 * the context the ids and names the group checks use.
 */
async function createPatientFixture(ctx) {
  const {
    state, sql, signedRequest, fullToken, recordEndpoint, runMarker, marker, providerNo,
  } = ctx;
  // The patient's first name as CARLOS currently stores it. The demographics group renames the
  // patient; later fixtures that identify the patient by name (the HL7 PID segment) read this
  // instead of assuming that rename ran, so a focused run (OAUTH_CLINICAL_API_ONLY=labs) matches too.
  let patientFirstName = 'FAKE-OAuth';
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
    hin: '',
    hcType: 'ON',
    address: { address: '', city: '', province: 'ON', postal: '' },
    previousAddress: { address: '', city: '', province: 'ON', postal: '' },
  });
  await expectStatus(createDemographicResponse, 200, 'OAuth synthetic demographic create');
  const createdDemographic = await createDemographicResponse.json();
  const patientNo = sqlId(createdDemographic.demographicNo, 'created synthetic demographic id');
  assert(createdDemographic.firstName === 'FAKE-OAuth' && createdDemographic.lastName === marker,
    'Demographic create did not return the uniquely owned synthetic record');
  state.patientNo = patientNo;
  assert(sql.value('SELECT COUNT(*) FROM admission WHERE client_id=?', [patientNo]) === '0',
    'Synthetic demographic creation unexpectedly created a retired CAISI admission');
  recordEndpoint('POST', '/ws/services/demographics/', createDemographicResponse,
    'temporary patient created without a legacy admission');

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
  const allDemographics = await allDemographicsResponse.json();
  const demographicPage = allDemographics.Item || allDemographics.content || [];
  const readableTotal = Number(allDemographics.total);
  assert(Array.isArray(demographicPage) && Number.isSafeInteger(readableTotal) && readableTotal >= 1,
    'Paginated demographic list did not return a result page');
  recordEndpoint('GET', '/ws/services/demographics/', allDemographicsResponse,
    'paginated patient-list response returned');
  // The list holds only the patients this provider may read (DemographicManager.getActiveDemographics).
  // So the synthetic patient's place in it is at most the number of active patients with a lower id,
  // and lower when some of those are restricted. Scan pages back from that bound until it appears.
  const offsetBound = Number(sql.value(`SELECT COUNT(*) FROM demographic
    WHERE demographic_no < ? AND patient_status = 'AC'`, [patientNo]));
  const pageSize = 50;
  let pageEnd = Math.min(offsetBound, readableTotal - 1);
  let patientPageResponse;
  let found = false;
  while (!found && pageEnd >= 0) {
    const pageStart = Math.max(0, pageEnd - pageSize + 1);
    patientPageResponse = await signedRequest(
      'GET', `/ws/services/demographics/?offset=${pageStart}&limit=${pageSize}`, fullToken,
    );
    await expectStatus(patientPageResponse, 200, 'OAuth demographic page scan for the synthetic patient');
    const patientPage = await patientPageResponse.json();
    const patientItems = patientPage.Item || patientPage.content || [];
    assert(Array.isArray(patientItems), 'Paginated demographic list did not return a result page');
    found = patientItems.some((item) => String(item.demographicNo) === patientNo);
    if (!found) {
      recordEndpoint('GET', '/ws/services/demographics/', patientPageResponse,
        `readable page from offset ${pageStart} scanned; synthetic patient not on it`);
    }
    pageEnd = pageStart - 1;
  }
  assert(found, 'Paginated demographic list did not include the synthetic patient at or below its calculated offset');
  recordEndpoint('GET', '/ws/services/demographics/', patientPageResponse,
    'synthetic patient returned on a readable page at or below its calculated offset');

  const demographicResponse = await signedRequest('GET', demographicPath, fullToken);
  await expectStatus(demographicResponse, 200, 'OAuth demographic fetch');
  const demographic = await demographicResponse.json();
  assert(String(demographic.demographicNo) === patientNo && demographic.lastName === marker,
    'OAuth demographic fetch did not return the owned synthetic record');
  recordEndpoint('GET', '/ws/services/demographics/{demographicNo}', demographicResponse,
    'owned synthetic demographic returned');

  const basicDemographicResponse = await signedRequest(
    'GET', `/ws/services/demographics/basic/${patientNo}`, fullToken,
  );
  await expectStatus(basicDemographicResponse, 200, 'OAuth basic demographic fetch');
  const basicDemographic = await basicDemographicResponse.json();
  assert(String(basicDemographic.demographicNo) === patientNo && basicDemographic.lastName === marker,
    'Basic demographic fetch did not return the synthetic patient');
  recordEndpoint('GET', '/ws/services/demographics/basic/{dataId}', basicDemographicResponse,
    'basic profile returned');

  const demographicSummaryResponse = await signedRequest(
    'GET', `/ws/services/demographics/summary/${patientNo}`, fullToken,
  );
  await expectStatus(demographicSummaryResponse, 200, 'OAuth demographic summary fetch');
  const demographicSummary = await demographicSummaryResponse.json();
  assert(String(demographicSummary.demographicNo) === patientNo
    && demographicSummary.lastName === marker,
  'Demographic summary did not return the synthetic patient');
  recordEndpoint('GET', '/ws/services/demographics/summary/{demographicNo}', demographicSummaryResponse,
    'short demographic summary returned');

  const quickSearchResponse = await signedRequest(
    'GET', `/ws/services/demographics/quickSearch?query=${encodeURIComponent(marker)}`, fullToken,
  );
  await expectStatus(quickSearchResponse, 200, 'OAuth demographic quick search');
  const quickSearch = await quickSearchResponse.json();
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
  const demographicSearch = await demographicSearchResponse.json();
  assert(Array.isArray(demographicSearch.content)
    && demographicSearch.content.some((item) => String(item.demographicNo) === patientNo),
  'Structured demographic search did not return the synthetic patient');
  recordEndpoint('POST', '/ws/services/demographics/search', demographicSearchResponse,
    'structured name search finds the synthetic patient');

  demographic.firstName = 'FAKE-OAuth Updated';
  const updateResponse = await signedRequest('PUT', '/ws/services/demographics/', fullToken, demographic);
  await expectStatus(updateResponse, 200, 'OAuth demographic update');
  const updated = await updateResponse.json();
  assert(String(updated.demographicNo) === patientNo && updated.firstName === 'FAKE-OAuth Updated',
    'OAuth demographic update response did not contain the changed field');
  recordEndpoint('PUT', '/ws/services/demographics/', updateResponse, 'updated field returned');
  const demographicReload = await signedRequest('GET', demographicPath, fullToken);
  await expectStatus(demographicReload, 200, 'OAuth demographic update read-after-write');
  const reloadedDemographic = await demographicReload.json();
  assert(reloadedDemographic.firstName === 'FAKE-OAuth Updated',
    'OAuth demographic update was not persisted');
  ctx.patientFirstName = reloadedDemographic.firstName;
  recordEndpoint('GET', '/ws/services/demographics/{demographicNo}', demographicReload,
    'updated field persisted on read-after-write');

  const limitedDemographicUpdate = await signedRequest(
    'PUT', '/ws/services/demographics/', limitedToken,
    { ...reloadedDemographic, firstName: 'FAKE-OAuth' },
  );
  await expectInsufficientScope(limitedDemographicUpdate,
    'OAuth demographic update with a token lacking demographic.write');
  recordEndpoint('PUT', '/ws/services/demographics/', limitedDemographicUpdate,
    'missing demographic.write refused with insufficient_scope');
  const afterRefusal = await signedRequest('GET', demographicPath, fullToken);
  await expectStatus(afterRefusal, 200, 'OAuth demographic read after refused update');
  const unchanged = await afterRefusal.json();
  assert(String(unchanged.demographicNo) === patientNo && unchanged.firstName === 'FAKE-OAuth Updated',
    'The refused demographic update changed the stored patient');
  recordEndpoint('GET', '/ws/services/demographics/{demographicNo}', afterRefusal,
    'refused update left the authorized name intact');
}

async function checkMeasurementRead({
  signedRequest, fullToken, limitedToken, recordEndpoint, patientNo, measurementComment,
}) {
  const measurementsResponse = await signedRequest('POST', `/ws/services/measurements/${patientNo}`, fullToken, {
    types: ['BP'],
  });
  await expectStatus(measurementsResponse, 200, 'OAuth measurement fetch');
  const measurements = await measurementsResponse.json();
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
  const limitedMeasurements = await limitedMeasurementsResponse.json();
  const limitedBpRows = limitedMeasurements.measurements && limitedMeasurements.measurements.BP;
  assert(Array.isArray(limitedBpRows) && limitedBpRows.some((row) =>
    row.dataField === '121/79' && row.comments === measurementComment),
  'The measurement.read-only token did not read the owned BP fixture');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}', limitedMeasurementsResponse,
    'limited token (demographic.read measurement.read) accepted for the measurement read');
}

/** Let both requests settle before inspecting the database or cleaning up the patient. */
async function concurrentWrites(submit) {
  const attempts = await Promise.allSettled([submit(), submit()]);
  return attempts.map(attempt => {
    if (attempt.status === 'rejected') throw attempt.reason;
    return attempt.value;
  });
}

async function checkMeasurementWrite(ctx) {
  const {
    sql, signedRequest, fullToken, limitedToken, recordEndpoint, runMarker, patientNo,
    measurementComment, measurementId,
  } = ctx;
  const newMeasurementComment = `OAuth clinical API new measurement ${runMarker}`;
  const newMeasurementPayload = {
    type: 'BP',
    dataField: '122/80',
    comments: newMeasurementComment,
    // Must match a configured measurementType row: the endpoint refuses a
    // type/instruction pair it cannot resolve to exactly one type. The ON and
    // BC seed data (V1.0.2__*_data.sql) configure BP as "sitting position".
    measuringInstruction: 'sitting position',
    dateObserved: Date.now(),
  };
  const limitedMeasurementCreate = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, limitedToken, newMeasurementPayload,
  );
  await expectInsufficientScope(limitedMeasurementCreate,
    'OAuth new measurement without measurement.write');
  assert(
    sql.value(
      'SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND comments=?',
      [patientNo, newMeasurementComment],
    ) === '0',
    'The refused measurement.write request should not have written a measurement row',
  );
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', limitedMeasurementCreate,
    'missing measurement.write refused with insufficient_scope');

  const submitReading = () => signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken, newMeasurementPayload,
  );
  const [newMeasurementResponse, retryResponse] = await concurrentWrites(submitReading);
  await expectStatus(newMeasurementResponse, 200, 'OAuth new measurement create');
  const newMeasurement = await newMeasurementResponse.json();
  const newMeasurementId = sqlId(newMeasurement.id, 'created new measurement id');
  assert(newMeasurementId !== measurementId
    && String(newMeasurement.demographicId) === patientNo
    && newMeasurement.type === newMeasurementPayload.type
    && newMeasurement.dataField === newMeasurementPayload.dataField
    && newMeasurement.comments === newMeasurementComment,
  'OAuth new measurement did not return the saved patient reading');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', newMeasurementResponse,
    'new BP measurement recorded for the patient');
  await expectStatus(retryResponse, 200, 'OAuth dated measurement retry');
  const retry = await retryResponse.json();
  const observed = Math.floor(newMeasurementPayload.dateObserved / 1000) * 1000;
  assert(String(retry.id) === newMeasurementId && retry.dateObserved === observed
    && newMeasurement.dateObserved === observed, 'The two dated submissions returned different readings or dates');
  const matching = sql.rows('SELECT id FROM measurements WHERE demographicNo=? AND comments=?',
    [patientNo, newMeasurementComment]);
  assert(matching.length === 1 && matching[0][0] === newMeasurementId,
    'Concurrent dated submissions must store one row matching both response IDs');
  const auditCount = (action) => sql.value(
    `SELECT COUNT(*) FROM log
      WHERE demographic_no=? AND content='measurement' AND contentId=? AND action=?`,
    [patientNo, newMeasurementId, action],
  );
  assert(auditCount('MeasurementManager.addMeasurement') === '1'
    && auditCount('MeasurementManager.addMeasurementUnlessStored.existing') === '1',
  'Concurrent dated submissions must write one create audit and one retry audit');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', retryResponse,
    'overlapping dated requests returned the same ID, stored one reading, and recorded create + retry audits');

  const newMeasurementReadResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}`, fullToken, { types: ['BP'] },
  );
  await expectStatus(newMeasurementReadResponse, 200, 'OAuth new measurement read-after-write');
  const newMeasurementRead = await newMeasurementReadResponse.json();
  const bpRowsAfterCreate = newMeasurementRead.measurements && newMeasurementRead.measurements.BP;
  assert(Array.isArray(bpRowsAfterCreate)
    && bpRowsAfterCreate.some((row) => String(row.id) === newMeasurementId
      && row.dataField === newMeasurementPayload.dataField && row.comments === newMeasurementComment)
    && bpRowsAfterCreate.some((row) => String(row.id) === measurementId
      && row.dataField === '121/79' && row.comments === measurementComment),
  'OAuth new measurement was not persisted or an existing reading changed');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}', newMeasurementReadResponse,
    'new reading persisted and previous reading retained on read-after-write');

  const route = '/ws/services/measurements/{demographicNo}';
  const correct = (token, dataField) => signedRequest('PUT', `/ws/services/measurements/${patientNo}`, token,
    { id: Number(newMeasurementId), dataField });
  const denied = await correct(limitedToken, '123/81');
  await expectInsufficientScope(denied, 'OAuth measurement correction with read-only token');
  recordEndpoint('PUT', route, denied, 'measurement.read cannot correct a reading');
  const invalid = await correct(fullToken, 'high');
  await expectStatus(invalid, 400, 'OAuth invalid replacement');
  assert((await invalid.json()).code === 'VALUE_REJECTED'
    && sql.value('SELECT dataField FROM measurements WHERE id=? AND demographicNo=?',
      [newMeasurementId, patientNo]) === newMeasurementPayload.dataField,
  'Invalid correction must leave the original intact');
  recordEndpoint('PUT', route, invalid, 'invalid replacement refused and original retained');

  const attempts = await concurrentWrites(() => correct(fullToken, '123/81'));
  const accepted = attempts.find(response => response.status() === 200);
  const conflict = attempts.find(response => response.status() === 409);
  assert(accepted && conflict,
    `Concurrent corrections must return 200 and 409, got ${attempts.map(r => r.status()).join(', ')}`);
  assert((await conflict.json()).code === 'CORRECTION_CONFLICT', 'Wrong correction conflict response');
  recordEndpoint('PUT', route, conflict, 'overlapping correction refused');
  const { archivedId, measurement } = await accepted.json();
  const replacementId = sqlId(measurement?.id, 'Replacement id');
  assert(String(archivedId) === newMeasurementId && replacementId !== newMeasurementId
    && String(measurement.demographicId) === patientNo && measurement.type === 'BP'
    && measurement.dataField === '123/81' && measurement.dateObserved === observed
    && measurement.comments === newMeasurementComment, 'Wrong replacement or archived id');
  assert(sql.value(`SELECT COUNT(*) FROM measurementsDeleted
    WHERE originalId=? AND demographicNo=? AND dataField=? AND comments=?`,
  [newMeasurementId, patientNo, newMeasurementPayload.dataField, newMeasurementComment]) === '1',
  'The original reading must be archived exactly once');
  assert(sql.value('SELECT COUNT(*) FROM measurements WHERE id=?', [newMeasurementId]) === '0'
    && sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND comments=?',
      [patientNo, newMeasurementComment]) === '1', 'Expected only one active replacement');
  assert(sql.value(`SELECT COUNT(*) FROM log WHERE action='MeasurementManager.correctMeasurement'
    AND demographic_no=? AND contentId=? AND data=?`,
  [patientNo, replacementId, `originalId=${newMeasurementId}, replacementId=${replacementId}`]) === '1',
  'Missing or duplicate correction audit entry');
  recordEndpoint('PUT', route, accepted, 'original archived and replacement audited under the patient');
  const replay = await submitReading();
  await expectStatus(replay, 409, 'Replay of a corrected dated reading');
  assert((await replay.json()).code === 'MEASUREMENT_ARCHIVED'
    && sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND comments=?',
      [patientNo, newMeasurementComment]) === '1', 'A stale retry must not recreate the retired value');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', replay,
    'delayed retry refused without restoring the corrected reading');
  const readback = await signedRequest('POST', `/ws/services/measurements/${patientNo}`, fullToken, { types: ['BP'] });
  await expectStatus(readback, 200, 'OAuth read after correction');
  const corrected = (await readback.json()).measurements?.BP;
  assert(Array.isArray(corrected) && corrected.some(row => String(row.id) === replacementId && row.dataField === '123/81')
    && corrected.some(row => String(row.id) === measurementId && row.dataField === '121/79')
    && !corrected.some(row => String(row.id) === newMeasurementId), 'Incorrect patient history after correction');
  recordEndpoint('POST', route, readback, 'corrected BP visible and earlier reading retained');
  await checkFreeTextMeasurement(ctx);
}

async function checkFreeTextMeasurement({
  state, sql, config, recorder, sessionContext, signedRequest, fullToken, limitedToken,
  recordEndpoint, runMarker, marker, providerNo, patientNo,
}) {
  // Free-text measurement (up to 4,000 chars) on an uncached blank-validation type, verified
  // over OAuth REST (exact retry idempotency, case-sensitive MariaDB retry distinction, 4,001-char
  // refusal) and in the provider browser (DisplayHistory and eChart Measurements box).
  const freeTextType = `ECG${runMarker.slice(0, 8)}`;
  const freeTextDisplayName = 'ECG <Report>';
  assert(sql.value('SELECT COUNT(*) FROM measurementType WHERE type=?', [freeTextType]) === '0',
    'The synthetic free-text measurementType already exists');
  state.freeTextMeasurementType = freeTextType;
  sql.execute(`INSERT INTO measurementType
      (type, typeDisplayName, typeDescription, measuringInstruction, validation, createDate)
    VALUES (?, ?, ?, '', '', NOW())`,
  [freeTextType, freeTextDisplayName, `OAuth clinical API OCR ECG fixture ${marker}`]);

  const freeTextPrefix = 'NSR\n\n  <b id="pw-meas-xss">72</b> ';
  const freeTextSuffix = ` end-report-${marker}`;
  const freeTextFiller = 'No acute ST changes. Normal PR and QRS intervals. ';
  const bodyLen = 4000 - freeTextPrefix.length - freeTextSuffix.length;
  const freeTextReport = freeTextPrefix
    + freeTextFiller.repeat(Math.ceil(bodyLen / freeTextFiller.length)).slice(0, bodyLen)
    + freeTextSuffix;
  assert(freeTextReport.length === 4000, 'Synthetic free-text report must be exactly 4000 characters');
  const freeTextObservedMs = Math.floor(Date.now() / 1000) * 1000;
  const freeTextComment = `OAuth free-text ECG ${runMarker}`;
  const freeTextPayload = {
    type: freeTextType,
    dataField: freeTextReport,
    comments: freeTextComment,
    dateObserved: freeTextObservedMs,
  };

  const freeTextCreateResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken, freeTextPayload,
  );
  await expectStatus(freeTextCreateResponse, 200, 'OAuth 4000-char free-text measurement create');
  const freeTextCreated = await freeTextCreateResponse.json();
  const freeTextId = sqlId(freeTextCreated.id, 'created free-text measurement id');
  assert(freeTextCreated.dataField === freeTextReport
    && sql.value('SELECT CHAR_LENGTH(dataField) FROM measurements WHERE id=?', [freeTextId]) === '4000',
  'OAuth 4000-char free-text measurement was truncated or altered on save');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', freeTextCreateResponse,
    '4,000-character free-text measurement recorded without truncation');

  const freeTextRowCount = () => sql.value(
    'SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND type=?', [patientNo, freeTextType]);

  const freeTextRetryResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken, freeTextPayload,
  );
  await expectStatus(freeTextRetryResponse, 200, 'OAuth free-text measurement idempotent retry');
  const freeTextRetried = await freeTextRetryResponse.json();
  assert(String(freeTextRetried.id) === freeTextId,
    'Retrying an identical free-text measurement created a duplicate row');
  assert(freeTextRowCount() === '1',
    `Expected one stored free-text row after the identical retry, found ${freeTextRowCount()}`);
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', freeTextRetryResponse,
    'identical retry returned the already-stored free-text measurement');

  const freeTextCaseVariant = freeTextReport.replace('end-report-', 'END-REPORT-');
  const freeTextVariantResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken,
    { ...freeTextPayload, dataField: freeTextCaseVariant },
  );
  await expectStatus(freeTextVariantResponse, 200, 'OAuth case-variant free-text measurement create');
  const freeTextVariant = await freeTextVariantResponse.json();
  const freeTextVariantId = sqlId(freeTextVariant.id, 'case-variant free-text measurement id');
  assert(freeTextVariantId !== freeTextId && freeTextVariant.dataField === freeTextCaseVariant,
    'Case-variant free-text reading collapsed onto the earlier row under case-insensitive collation');
  assert(freeTextRowCount() === '2',
    `Expected two stored free-text rows after the case variant, found ${freeTextRowCount()}`);
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', freeTextVariantResponse,
    'case-variant reading at the same timestamp stored as a distinct row');

  const overCeilingResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}/new`, fullToken,
    { ...freeTextPayload, dataField: `${freeTextReport}x` },
  );
  await expectStatus(overCeilingResponse, 400, 'OAuth 4001-char measurement ceiling refusal');
  const overCeilingBody = await overCeilingResponse.json();
  assert(overCeilingBody && overCeilingBody.code === 'INVALID_VALUE',
    '4,001-character measurement was not refused with INVALID_VALUE');
  // Counted after the 400, so a row inserted before the refusal is caught too.
  assert(freeTextRowCount() === '2',
    `The refused 4,001-character request changed the stored free-text rows (found ${freeTextRowCount()})`);
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/new', overCeilingResponse,
    '4,001-character dataField refused with HTTP 400 INVALID_VALUE');

  const freeTextReadResponse = await signedRequest(
    'POST', `/ws/services/measurements/${patientNo}`, fullToken, { types: [freeTextType] },
  );
  await expectStatus(freeTextReadResponse, 200, 'OAuth free-text measurement read-after-write');
  const freeTextRead = await freeTextReadResponse.json();
  const freeTextRows = freeTextRead.measurements && freeTextRead.measurements[freeTextType];
  assert(Array.isArray(freeTextRows)
    && freeTextRows.some((row) => String(row.id) === freeTextId && row.dataField === freeTextReport)
    && freeTextRows.some((row) => String(row.id) === freeTextVariantId && row.dataField === freeTextCaseVariant),
  'OAuth free-text measurement read-after-write lost or altered the stored 4,000-char readings');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}', freeTextReadResponse,
    '4,000-character free-text readings returned intact on read-after-write');

  // Verify the provider browser renders the uncached blank-validation type and encodes markup.
  const openProviderPage = createProviderPageOpener({ state, config, recorder, sessionContext });
  {
    const { page, response } = await openProviderPage(
      'oauth-clinical-api-measurement-history',
      `/encounter/oscarMeasurements/SetupDisplayHistory?type=${encodeURIComponent(freeTextType)}&demographicNo=${patientNo}`,
    );
    try {
      const dataCells = await page.locator('tr.data td[title="data"]').allTextContents();
      assert(dataCells.length === 2 && [freeTextReport, freeTextCaseVariant]
        .every((report) => dataCells.some((text) => text.trim() === report)),
        `Measurement history did not display the exact 4,000-char free-text report for the uncached type (rows=${dataCells.length}, lengths=${dataCells.map((t) => t.trim().length).join(',')})`);
      assert(await page.locator('#pw-meas-xss').count() === 0,
        'Markup inside the free-text measurement became a DOM element on DisplayHistory');
      const older = Array.from({ length: 50 }, (_, index) => 'FAKE ECG history ' + index);
      sql.execute(`INSERT INTO measurements
          (type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
        VALUES ${older.map(() => "(?,?,?,?,'','',DATE_SUB(NOW(),INTERVAL 1 DAY),NOW())").join(',')}`,
      older.flatMap((text) => [freeTextType, patientNo, providerNo, text]));
      await page.reload();
      const history = page.locator('tr.data td[title="data"]');
      const assertHistoryHint = async (expected) => {
        const hint = await page.locator('p.mb-1').innerText();
        assert(hint === expected, `Expected measurement history hint "${expected}", got "${hint}"`);
      };
      const first = (await history.allTextContents()).map((text) => text.trim());
      assert(first.length === 50 && first[0] === freeTextCaseVariant && first[1] === freeTextReport,
        'History did not start with the two most recent reports in deterministic order');
      await assertHistoryHint('Page 1 · Next Page ↓');
      await page.locator('a[rel="next"]').click();
      await page.waitForURL((url) => url.searchParams.get('historyPage') === '1');
      const second = (await history.allTextContents()).map((text) => text.trim());
      assert(second.length === 2 && await page.locator('a[rel="next"]').count() === 0
        && first.slice(2).concat(second).every((text, index) => text === older[49 - index]),
      'Paging lost, duplicated or reordered a report with matching timestamps');
      await assertHistoryHint('Page 2');
      await page.locator('a[rel="prev"]').click();
      await page.waitForURL((url) => url.searchParams.get('historyPage') === '0');
      assert(await history.count() === 50 && (await history.first().textContent()).trim() === freeTextCaseVariant,
        'Returning to the first history page did not restore the latest report');
      await assertHistoryHint('Page 1 · Next Page ↓');
      recordEndpoint('WEB', '/encounter/oscarMeasurements/SetupDisplayHistory', response,
        'uncached blank-validation type renders full 4,000-char encoded report in history');
    } finally {
      await page.close();
    }
  }
  {
    const { page: chartPage, response: chartResponse } = await openProviderPage(
      'oauth-clinical-api-measurement-echart',
      `/encounter/IncomingEncounter?demographicNo=${encodeURIComponent(patientNo)}&providerNo=${encodeURIComponent(providerNo)}`,
    );
    try {
      await waitForNavbars(chartPage, 20000);
      const typeLink = chartPage.locator(`#measurements a[onclick*="type=${freeTextType}"]`);
      if (await typeLink.count() === 0) {
        const expand = chartPage.locator('#measurements img[src*="expand.gif"]');
        if (await expand.count() > 0) {
          await expand.first().click();
          await typeLink.first().waitFor({ state: 'visible', timeout: 15000 });
        }
      }
      assert(await typeLink.count() > 0,
        'The eChart Measurements box did not list the uncached blank-validation free-text type');
      const row = chartPage.locator('#measurements li', {
        has: chartPage.locator(`a[onclick*="type=${freeTextType}"]`),
      }).first();
      const labelText = (await row.locator('.measureCol1').innerText()).trim();
      assert(labelText === freeTextDisplayName,
        `eChart Measurements box cropped or unencoded display name: got ${JSON.stringify(labelText)}`);
      const rowText = await row.innerText();
      assert(rowText.includes('NSR <b id=...'),
        `eChart Measurements box did not show flattened encoded preview: got ${JSON.stringify(rowText)}`);
      assert(await chartPage.locator('#pw-meas-xss').count() === 0,
        'Markup inside the free-text measurement became a DOM element in eChart');
      recordEndpoint('WEB', '/encounter/displayMeasurements', chartResponse,
        'eChart Measurements box preserves encoded display name and flattened 12-char preview');
    } finally {
      try {
        await releaseChartLocks(sessionContext, config.baseUrl, [chartPage]);
      } finally {
        await chartPage.close();
      }
    }
  }

  const changedReport = freeTextReport.replace('end-report-', 'new-report-');
  assert(changedReport.length === 4000 && changedReport !== freeTextReport, 'Missing replacement text fixture');
  const correctionPath = '/ws/services/measurements/' + patientNo + '/' + freeTextId + '/correct';
  const denied = await signedRequest('POST', correctionPath, limitedToken, { dataField: changedReport });
  await expectInsufficientScope(denied, 'Read-only correction of a free-text report');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/{measurementId}/correct', denied,
    'read-only token cannot replace the original report');
  const correctedReport = await signedRequest('POST', correctionPath, fullToken,
    { ...freeTextPayload, dataField: changedReport });
  await expectStatus(correctedReport, 200, 'OAuth correction of a 4,000-character report');
  const correctedBody = await correctedReport.json();
  const replacementId = sqlId(correctedBody.measurement?.id, 'replacement report id');
  assert(String(correctedBody.archivedMeasurementId) === freeTextId
    && correctedBody.measurement.dataField === changedReport && replacementId !== freeTextId
    && sql.value('SELECT COUNT(*) FROM measurementsDeleted WHERE originalId=? AND demographicNo=?'
      + ' AND type=? AND BINARY dataField=BINARY ?', [freeTextId, patientNo, freeTextType, freeTextReport]) === '1'
    && sql.value('SELECT COUNT(*) FROM measurements WHERE id=? AND demographicNo=? AND BINARY dataField=BINARY ?',
      [replacementId, patientNo, changedReport]) === '1', 'Correction lost or altered a long report');
  recordEndpoint('POST', '/ws/services/measurements/{demographicNo}/{measurementId}/correct', correctedReport,
    'full 4,000-character original and replacement preserved in archive and current table');
}

async function checkLabs(ctx) {
  const {
    state, sql, signedRequest, fullToken, recordEndpoint, endpointResults, runMarker, marker, patientNo,
  } = ctx;
  const labReadResponse = await signedRequest(
    'GET', `/ws/services/labs/hl7LabsByDemographicNo?demographicNo=${patientNo}&offset=0&limit=10`, fullToken,
  );
  await expectStatus(labReadResponse, 200, 'OAuth HL7 lab read');
  const labRead = await labReadResponse.json();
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
    const properties = parseProperties(fs.readFileSync(process.env.CARLOS_PROPERTIES_FILE || '/etc/carlos-emr/carlos.properties'));
    const baseDocuments = properties.get('BASE_DOCUMENT_DIR');
    const configured = properties.get('DOCUMENT_DIR')
      ?? (baseDocuments && path.join(baseDocuments, 'document'));
    assert(configured && path.isAbsolute(configured), 'The installed document directory could not be determined');
    const serverStore = fs.statSync(configured, { bigint: true });
    const archive = fs.statSync(documentStore, { bigint: true });
    assert(archive.isDirectory() && archive.dev === serverStore.dev && archive.ino === serverStore.ino,
      'LAB_UPLOAD_DOCUMENT_STORE must identify the installed DOCUMENT_DIR');
    fs.accessSync(documentStore, fs.constants.W_OK | fs.constants.X_OK);
    state.documentStore = fs.realpathSync(documentStore);
    // Local until the preflight passes: cleanup deletes by state.labAccession, so recording an
    // accession that already existed would hand it lab rows this run does not own.
    const labAccession = `PWAI-${runMarker}`;
    assert(
      sql.value('SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=?', [labAccession]) === '0',
      'The synthetic lab accession already exists',
    );
    // Snapshot before claiming cleanup ownership or issuing any upload.
    state.priorLabLocks = new Set(sql.rows('SELECT lab_no FROM providerLabRoutingLock').map(([id]) => id));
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
    const hl7Xml = `<HL7Messages><Message>${hl7Segments.map(escapeXml).join('&#13;')}</Message></HL7Messages>`;
    const labFileName = `oauth-clinical-${runMarker}.xml`;
    const uploadLabResponse = await signedRequest(
      'POST', '/ws/services/labs/hl7LabUpload', fullToken,
      {
        fileName: labFileName,
        type: 'PATHL7',
        base64EncodedeMessage: Buffer.from(hl7Xml, 'utf8').toString('base64'),
      },
    );
    await expectStatus(uploadLabResponse, 200, 'OAuth synthetic HL7 lab upload');
    const uploadedLab = await uploadLabResponse.json();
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
    const importedLabRead = await importedLabReadResponse.json();
    assert(Array.isArray(importedLabRead.messages)
      && importedLabRead.messages.some((message) => String(message.id) === labNo),
    'The uploaded synthetic lab was not returned for the owned patient');
    state.verifiedLabUpload = true;
    recordEndpoint('GET', '/ws/services/labs/hl7LabsByDemographicNo', importedLabReadResponse,
      'uploaded synthetic result is linked to and retrievable for the owned patient');
  }
}

async function checkRxLookup({ signedRequest, fullToken, recordEndpoint, recordFailure }) {
  const drugLookupResponse = await signedRequest(
    'GET', `/ws/services/rxlookup/search?string=${encodeURIComponent('acetaminophen')}`, fullToken,
  );
  await expectStatus(drugLookupResponse, 200, 'OAuth drug lookup search');
  const drugLookup = await drugLookupResponse.json();
  assert(drugLookup.success === true && Array.isArray(drugLookup.drugs) && drugLookup.drugs.length > 0,
    'Drug lookup search did not return a medication entry');
  const detailCandidate = drugLookup.drugs.find((drug) => drug.category === 13) || drugLookup.drugs[0];
  const drugCatalogId = detailCandidate.id;
  assert(drugCatalogId !== null && drugCatalogId !== undefined,
    'Drug lookup search returned an entry without a catalog id');
  recordEndpoint('GET', '/ws/services/rxlookup/search', drugLookupResponse,
    'drug catalog search returned an entry');

  await checkDrugDetails({ signedRequest, fullToken, recordEndpoint, recordFailure }, drugCatalogId);

  const parseInstructions = 'Take 1 tablet by mouth twice daily for 7 days';
  const parseDrugResponse = await signedRequest(
    'POST', `/ws/services/rxlookup/parse?input=${encodeURIComponent(parseInstructions)}`, fullToken,
  );
  await expectStatus(parseDrugResponse, 200, 'OAuth prescription instruction parsing');
  const parsedDrug = await parseDrugResponse.json();
  assert(parsedDrug.drug && parsedDrug.drug.duration === 7,
    'Instruction parsing did not extract the seven-day duration');
  recordEndpoint('POST', '/ws/services/rxlookup/parse', parseDrugResponse,
    'prescription instructions parsed into drug fields');
}

/**
 * Loads the catalog entry's details. Isolated: a failure (often a DrugRef without get_drug_2 or
 * get_generic_name) is recorded and the run continues.
 */
async function checkDrugDetails({ signedRequest, fullToken, recordEndpoint, recordFailure }, drugCatalogId) {
  let drugDetailsResponse;
  try {
    drugDetailsResponse = await signedRequest(
      'GET', `/ws/services/rxlookup/details?id=${encodeURIComponent(drugCatalogId)}`, fullToken,
    );
    await expectStatus(drugDetailsResponse, 200, 'OAuth drug lookup details');
    const drugDetails = await drugDetailsResponse.json();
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
    const verification = `details lookup failed: ${error.message || 'response validation failed'}`;
    recordFailure('GET', '/ws/services/rxlookup/details', drugDetailsResponse, error, verification);
  }
}

async function checkRxReads({ signedRequest, fullToken, recordEndpoint, recordFailure, patientNo }, drugId, archived, replacedIds = []) {
  const rxReadRoutes = [
    ['/rx/drugs', 'all drugs', true],
    [`/rx/drugs/all/${patientNo}`, 'all-drugs view', true],
    [`/rx/drugs/current/${patientNo}`, 'current-drugs view', !archived],
    [`/rx/drugs/longterm/${patientNo}`, 'long-term-drugs view', !archived],
    [`/rx/drugs/archived/${patientNo}`, 'archived-drugs view', archived],
  ];
  for (const [route, description, expected] of rxReadRoutes) {
    const requestPath = route === '/rx/drugs'
      ? `${route}?demographicNo=${patientNo}` : route;
    let response;
    try {
      response = await signedRequest('GET', `/ws/services${requestPath}`, fullToken);
      await expectStatus(response, 200, `OAuth ${description}`);
      const body = await response.json();
      const bodyShape = Array.isArray(body) ? 'array'
        : body && typeof body === 'object' ? `object with fields ${Object.keys(body).join(',')}`
          : typeof body;
      assert(body && Array.isArray(body.drug),
        `${description} did not return a drug list (response shape: ${bodyShape})`);
      if (drugId) {
        const present = body.drug.some((row) => String(row.drugId) === drugId);
        assert(present === expected, `${description} has incorrect membership for the synthetic medication`);
      }
      for (const replaced of replacedIds) {
        const present = body.drug.some((row) => String(row.drugId) === replaced);
        const activeView = route.includes('/current/') || route.includes('/longterm/');
        assert(present === !activeView, description + ' has incorrect membership for a replaced medication');
      }
      recordEndpoint('GET', `/ws/services${route}`, response, `${description} returned`);
    } catch (error) {
      const verification = `${description} failed: ${error.message || 'response validation failed'}`;
      recordFailure('GET', `/ws/services${route}`, response, error, verification);
    }
  }
}

async function checkMedicationLifecycle(ctx) {
  const { sql, signedRequest, fullToken, recordEndpoint, runMarker, providerNo, patientNo, isoDate, nextIsoDate } = ctx;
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
    longTerm: true,
    noSubstitutions: false,
  };
  const addDrugResponse = await signedRequest(
    'POST', `/ws/services/rx/new?demographicNo=${patientNo}`, fullToken, medication,
  );
  await expectStatus(addDrugResponse, 200, 'OAuth synthetic medication create');
  const addedDrugBody = await addDrugResponse.json();
  assert(addedDrugBody.success === true && addedDrugBody.drug && addedDrugBody.drug.drugId,
    `Medication create did not return a saved drug (success=${addedDrugBody.success}, `
      + `fields=${Object.keys(addedDrugBody).join(',')}, `
      + `drugIdPresent=${Boolean(addedDrugBody.drug?.drugId)}, message=${addedDrugBody.message || ''})`);
  const addedDrug = addedDrugBody.drug;
  recordEndpoint('POST', '/ws/services/rx/new', addDrugResponse,
    'synthetic medication created for the owned patient');

  const createdDrugId = sqlId(addedDrug.drugId, 'created drug id');
  await checkRxReads(ctx, createdDrugId, false);

  const represcribeResponse = await signedRequest(
    'POST', `/ws/services/rx/drug/${addedDrug.drugId}`, fullToken, {},
  );
  await expectStatus(represcribeResponse, 200, 'OAuth pre-prescribe/represcribe lookup');
  const represcribed = await represcribeResponse.json();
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
  const updatedDrugBody = await updateDrugResponse.json();
  assert(updatedDrugBody.success === true && updatedDrugBody.drug
    && String(updatedDrugBody.drug.drugId) !== String(addedDrug.drugId),
  'Medication update did not return the replacement drug row');
  const updatedMedicationRow = updatedDrugBody.drug;
  const replacementId = sqlId(updatedMedicationRow.drugId, 'replacement synthetic drug id');
  const readReplacement = await signedRequest('POST', `/ws/services/rx/drug/${replacementId}`, fullToken, {});
  await expectStatus(readReplacement, 200, 'OAuth replacement medication lookup');
  const replacement = (await readReplacement.json()).drug;
  assert(String(replacement?.drugId) === String(replacementId)
    && replacement.frequency === updatedMedication.frequency
    && replacement.instructions === updatedMedication.instructions,
  'Stored replacement medication does not contain the updated frequency and instructions');
  recordEndpoint('POST', '/ws/services/rx/drug/{drugId}', readReplacement,
    'replacement read back with the updated frequency and instructions');
  recordEndpoint('POST', '/ws/services/rx/update', updateDrugResponse,
    'updated medication saved as a replacement row');

  const replacedIds = [createdDrugId];
  await checkRxReads(ctx, replacementId, false, replacedIds);

  const prescribeResponse = await signedRequest(
    'POST', `/ws/services/rx/prescribe?demographicNo=${patientNo}`, fullToken, [updatedMedicationRow],
  );
  await expectStatus(prescribeResponse, 200, 'OAuth prescription create');
  const prescriptionResult = await prescribeResponse.json();
  assert(prescriptionResult.success === true && prescriptionResult.prescription
    && Array.isArray(prescriptionResult.drugs) && prescriptionResult.drugs.length === 1,
  'Prescription create did not return the prescription and its drug');
  const prescribedDrug = prescriptionResult.drugs[0];
  const latestDrugId = sqlId(prescribedDrug.drugId, 'prescribed synthetic drug id');
  recordEndpoint('POST', '/ws/services/rx/prescribe', prescribeResponse,
    'prescription created for the synthetic patient');

  if (latestDrugId !== replacementId) replacedIds.push(replacementId);
  await checkRxReads(ctx, latestDrugId, false, replacedIds);
  const discontinueResponse = await signedRequest(
    'POST',
    `/ws/services/rx/discontinue?drugId=${latestDrugId}&demographicNo=${patientNo}&reason=other`,
    fullToken,
  );
  await expectStatus(discontinueResponse, 200, 'OAuth synthetic medication discontinue');
  const discontinueResult = await discontinueResponse.json();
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

  await checkRxReads(ctx, latestDrugId, true, replacedIds);
  const rxHistoryResponse = await signedRequest(
    'GET', `/ws/services/rx/history?id=${latestDrugId}&demographicNo=${patientNo}`, fullToken,
  );
  await expectStatus(rxHistoryResponse, 200, 'OAuth prescription history');
  assert(Array.isArray((await rxHistoryResponse.json()).drug),
    'Prescription history did not return a drug list');
  recordEndpoint('GET', '/ws/services/rx/history', rxHistoryResponse,
    'patient prescription history returned');

  const prescriptionsResponse = await signedRequest(
    'GET', `/ws/services/rx/prescriptions?demographicNo=${patientNo}`, fullToken,
  );
  await expectStatus(prescriptionsResponse, 200, 'OAuth prescriptions list');
  const prescriptionList = await prescriptionsResponse.json();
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

function requireAvailability(body, expected) {
  assert(body && Object.keys(body).length === 1 && body.available === expected,
    'Expected only the provider availability boolean for the requested interval');
}

async function checkSchedule({
  signedRequest, fullToken, limitedToken, recordEndpoint, providerNo, patientNo, today, isoDate, sql, marker,
}) {
  const scheduleRoutes = [
    ['/schedule/day/today', 'daily appointment list', null],
    ['/schedule/statuses', 'appointment statuses', 'content'],
  ];
  const year = today.getFullYear();
  const month = today.getMonth() + 1;
  scheduleRoutes.push(
    [`/schedule/fetchMonthly/${providerNo}/${year}/${month}`, 'monthly appointment list', 'appointments'],
    [`/schedule/fetchProviderAppts/${providerNo}/${isoDate}/${isoDate}`, 'provider appointment list for period', 'ProviderPeriodApps'],
    [`/schedule/fetchDays/${isoDate}/${isoDate}/${providerNo}`, 'appointments by period and provider', 'appointmentExt'],
  );
  for (const [route, description, field] of scheduleRoutes) {
    const response = await signedRequest('GET', `/ws/services${route}`, fullToken);
    await expectStatus(response, 200, `OAuth ${description}`);
    const body = await response.json();
    assert(Array.isArray(field ? body?.[field] : body), `OAuth ${description} did not return the expected ${field || "top-level"} array`);
    recordEndpoint('GET', `/ws/services${route}`, response, `${description} returned`);
  }

  const existingAppointmentsResponse = await signedRequest(
    'POST', `/ws/services/schedule/${patientNo}/appointmentHistory`, fullToken, {},
  );
  await expectStatus(existingAppointmentsResponse, 200, 'OAuth existing appointments for synthetic patient');
  assert(Array.isArray((await existingAppointmentsResponse.json()).appointments),
    'Existing appointments response did not contain an appointment list');
  recordEndpoint('POST', '/ws/services/schedule/{demographicNo}/appointmentHistory',
    existingAppointmentsResponse, 'patient appointment history returned');

  const route = '/ws/services/schedule/{date}/{provider}/{start}/{end}/checkProvAvali';
  const availability = (token, end, date = isoDate, start = '09%3A00') => signedRequest('GET',
    `/ws/services/schedule/${date}/${providerNo}/${start}/${end}/checkProvAvali`, token);
  const denied = await availability(limitedToken, '09%3A30');
  await expectInsufficientScope(denied, 'OAuth availability without schedule.read');
  recordEndpoint('GET', route, denied, 'schedule.read required');
  const invalid = await availability(fullToken, '09%3A00');
  await expectStatus(invalid, 400, 'OAuth empty availability interval');
  recordEndpoint('GET', route, invalid, 'empty interval refused');
  // Use an unused schedule day and keep both dates of the overnight fixture clear.
  let date;
  let previous;
  for (let attempt = 0; attempt < 10; attempt++) {
    const day = Date.UTC(2040, 0, 1 + crypto.randomInt(15000));
    const candidate = new Date(day).toISOString().slice(0, 10);
    const prior = new Date(day - 86400000).toISOString().slice(0, 10);
    const occupied = sql.value(`SELECT (SELECT COUNT(*) FROM scheduledate WHERE provider_no=? AND sdate=?)
        + (SELECT COUNT(*) FROM scheduleholiday WHERE sdate=?)
        + (SELECT COUNT(*) FROM appointment WHERE provider_no=? AND appointment_date IN (?,?))`,
    [providerNo, candidate, candidate, providerNo, prior, candidate]);
    if (occupied === '0') {
      previous = prior;
      date = candidate;
      break;
    }
  }
  assert(date, 'No unused schedule date found for the availability fixture');
  const verifyAvailability = async (expected, label, start = '09%3A00', end = '09%3A30') => {
    const response = await availability(fullToken, end, date, start);
    await expectStatus(response, 200, 'OAuth provider availability');
    const result = await response.json();
    requireAvailability(result, expected);
    assert(response.headers()['cache-control']?.includes('no-store'),
      `Expected no-store for ${label}`);
    recordEndpoint('GET', route, response, label);
  };
  try {
    await verifyAvailability(false, 'no work schedule');
    sql.execute('INSERT INTO scheduletemplate(provider_no,name,summary,timecode) VALUES(?,?,?,?)',
      [providerNo, marker, marker, '111' + '_'.repeat(33) + '11' + '_'.repeat(58)]);
    sql.execute(`INSERT INTO scheduledate(sdate,provider_no,available,priority,reason,hour,creator,status)
        VALUES(?,?,'1','c',?,?,?,'A')`, [date, providerNo, marker, marker, providerNo]);
    await verifyAvailability(true, 'two consecutive open quarter hours');
    sql.execute(`INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,name,demographic_no,status)
        VALUES(?,?,'09:15:00','09:44:00',?,?,'t')`, [providerNo, date, marker, patientNo]);
    await verifyAvailability(false, 'booking overlaps the second quarter hour');
    for (const status of ['CS', 'CV', 'N', 'NS', 'NV', 'c']) {
      sql.execute('UPDATE appointment SET status=? WHERE provider_no=? AND appointment_date=? AND name=? AND demographic_no=?',
        [status, providerNo, date, marker, patientNo]);
      await verifyAvailability(status !== 'c', `overlapping appointment with status ${status}`);
    }
    sql.execute(`UPDATE appointment SET status='t', start_time='09:07:00', end_time='09:10:00'
        WHERE provider_no=? AND appointment_date=? AND name=? AND demographic_no=?`,
    [providerNo, date, marker, patientNo]);
    await verifyAvailability(false, 'booking occupies minutes between grid starts');
    sql.execute(`UPDATE appointment SET start_time='09:30:00', end_time='09:44:00'
        WHERE provider_no=? AND appointment_date=? AND name=? AND demographic_no=?`,
    [providerNo, date, marker, patientNo]);
    await verifyAvailability(true, 'the next appointment starts at the exclusive end');
    sql.execute(`UPDATE appointment SET start_time='23:30:00', end_time='00:29:00'
        WHERE provider_no=? AND appointment_date=? AND name=? AND demographic_no=?`,
    [providerNo, date, marker, patientNo]);
    await verifyAvailability(true, 'a late overnight appointment leaves the morning open');
    sql.execute(`UPDATE appointment SET appointment_date=?
        WHERE provider_no=? AND appointment_date=? AND name=? AND demographic_no=?`,
    [previous, providerNo, date, marker, patientNo]);
    await verifyAvailability(false, 'the previous night occupies 00:29', '00%3A29', '00%3A30');
    await verifyAvailability(true, 'the overnight appointment releases 00:30', '00%3A30', '00%3A45');
  } finally {
    sql.execute('DELETE FROM appointment WHERE provider_no=? AND appointment_date IN (?,?) AND name=? AND demographic_no=?',
      [providerNo, previous, date, marker, patientNo]);
    sql.execute('DELETE FROM scheduledate WHERE provider_no=? AND sdate=? AND reason=? AND hour=?',
      [providerNo, date, marker, marker]);
    sql.execute('DELETE FROM scheduletemplate WHERE provider_no=? AND name=? AND summary=?', [providerNo, marker, marker]);
  }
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
    formName, formHtml: htmlBefore, formSubject: 'Refused template change',
  });
  await expectInsufficientScope(limitedEformUpdate, 'OAuth eForm update with a token lacking eform.write');
  recordEndpoint('PUT', '/ws/services/eform/{id}/json', limitedEformUpdate,
    'missing eform.write refused with insufficient_scope');
  const afterRefusal = await signedRequest('GET', '/ws/services/eform/' + formId, fullToken);
  const unchanged = await expectSuccessJson(afterRefusal, 'OAuth eForm template after refused update');
  assert(String(unchanged.id) === formId && unchanged.formName === formName
    && unchanged.formHtml === htmlAfter && unchanged.subject === reloadedEform.subject,
  'The refused template update changed the stored eForm');
  recordEndpoint('GET', '/ws/services/eform/{id}', afterRefusal,
    'refused template update left the authorized HTML and subject intact');
}

async function checkDemographicDelete({
  sql, signedRequest, fullToken, recordEndpoint, marker, patientNo, demographicPath,
}) {
  const deleteDemographicResponse = await signedRequest(
    'DELETE', demographicPath, fullToken,
  );
  await expectStatus(deleteDemographicResponse, 200, 'OAuth synthetic demographic delete');
  const deletedDemographic = await deleteDemographicResponse.json();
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

/**
 * Creates the owned instance template: text, textarea and default-only fields, with visible labels
 * so the saved form renders like a real eForm.
 */
async function createInstanceTemplate({ sql, signedRequest, fullToken, recordEndpoint, formName }) {
  // Saved patient eForm instances (eform_data rows) through /eform/instance, then the same rows
  // as the signed-in provider meets them in the browser: the patient's eForm list, the saved
  // form opened from it, and the deleted-eForms list. The API is only useful to an external client if what
  // it writes is what a clinician then reads in the chart.
  //
  // eForm template names must be unique; cleanup removes this owned name and its instances too.
  const instanceFormName = `${formName} instances`;
  const instanceTemplateHtml = '<html><head><title>OAuth clinical API instance fixture</title></head><body>'
    + '<form method="post" action="">'
    // Visible labels, like a real eForm: a page of bare fields has no body text, which the
    // harness rightly treats as a blank (failed) render.
    + '<h1>OAuth clinical API instance fixture</h1>'
    + '<label>Summary <input type="text" name="ais_summary" value="template summary"></label>'
    + '<label>Plan <textarea name="ais_plan">template plan</textarea></label>'
    + '<label>Kept <input type="text" name="ais_kept" value="template kept"></label>'
    + '<label>Status <select name="ais_status"><option>Normal</option><option value="">Not assessed</option></select></label>'
    + '<label>Sites <select multiple name="ais_sites"><option value="" selected>Unspecified</option>'
    + '<option>Other</option><option selected>Left</option><option selected>Right</option></select></label>'
    + '<label>Route <select name="ais_route"><option>PO</option><option>IV</option>'
    + '<optgroup disabled label="Retired"><option>IM</option></optgroup></select></label>'
    + '</form></body></html>';
  const instanceTemplateResponse = await signedRequest('POST', '/ws/services/eform/json', fullToken, {
    formName: instanceFormName,
    formSubject: 'OAuth clinical API OAuth instance fixture',
    formHtml: instanceTemplateHtml,
    patientIndependent: false,
  });
  const instanceTemplate = await expectSuccessJson(instanceTemplateResponse, 'OAuth instance template create');
  const instanceFid = sqlId(instanceTemplate.id, 'instance template id');
  assert(sql.value('SELECT status FROM eform WHERE fid=?', [instanceFid]) === '1',
    'The instance template was not stored as an active template');
  recordEndpoint('POST', '/ws/services/eform/json', instanceTemplateResponse,
    'active template with text, textarea, select and default-only fields created for instances');
  return { instanceFid, instanceFormName, instanceTemplateHtml };
}

/**
 * Database and browser probes for the instance checks. Browser pages are opened in the provider's
 * signed-in session, as a clinician would open them.
 */
function createProviderPageOpener({ state = {}, config, recorder, sessionContext }) {
  return async (label, appPath) => {
    if (state.throwIfCancelled) state.throwIfCancelled();
    const page = await sessionContext.newPage();
    try {
      // Strict, like the consent page: an unexpected dialog is recorded as a finding.
      wireStrictPage(page, label, recorder);
      if (state.throwIfCancelled) state.throwIfCancelled();
      const response = await gotoApp(page, config.baseUrl, appPath, 'load');
      assert(response && response.status() === 200,
        `${label}: expected HTTP 200, got ${response ? response.status() : 'no response'}`);
      await assertNotErrorPage(page, label);
      return { page, response };
    } catch (error) {
      await page.close().catch(() => {});
      throw error;
    }
  };
}

function createInstanceProbes({ state, sql, config, recorder, sessionContext, recordEndpoint, patientNo }) {
  const instanceRow = (fdid) => {
    const rows = sql.rows(`SELECT status, fid, demographic_no, form_provider, subject, replaced_by_fdid
      FROM eform_data WHERE fdid=?`, [fdid]);
    assert(rows.length === 1, `eform_data row ${fdid} was not found`);
    const [status, fid, demographicNo, provider, subject, replacedBy] = rows[0];
    return { status, fid, demographicNo, provider, subject, replacedBy };
  };
  const instanceValueRows = (fdid) => {
    const rows = sql.rows('SELECT var_name, var_value FROM eform_values WHERE fdid=? ORDER BY var_name', [fdid]);
    assert(new Set(rows.map(([name]) => name)).size === rows.length, 'Saved eForm contains duplicate field values');
    return Object.fromEntries(rows);
  };
  const patientInstanceCount = () => sql.value(
    'SELECT COUNT(*) FROM eform_data WHERE demographic_no=?', [patientNo]);

  // Browser pages are opened in the provider's signed-in session, as a clinician would.
  const openProviderPage = createProviderPageOpener({ state, config, recorder, sessionContext });
  const listPath = `/eform/efmpatientformlist?demographic_no=${patientNo}`;
  const deletedListPath = `/eform/efmpatientformlistdeleted?demographic_no=${patientNo}`;
  // The fdids on the patient's ACTIVE eForm list. An fdid missing from a page proves nothing unless
  // that page is the list, so it is identified first: its table, and the link to the deleted list
  // that only the active list carries, for this patient.
  const listedFdids = async (page) => {
    assert(await page.locator('table#efmTable').count() === 1,
      'The patient eForm list page has no eForm table');
    const deletedListLinks = await page.locator('a[href^="efmpatientformlistdeleted?"]')
      .evaluateAll((links) => links.map((link) => link.getAttribute('href')));
    assert(deletedListLinks.some((href) =>
      new URLSearchParams(href.slice(href.indexOf('?') + 1)).get('demographic_no') === patientNo),
    'The page is not the active eForm list of the synthetic patient');
    return page.locator('input[type="hidden"][name="fdid"]')
      .evaluateAll((inputs) => inputs.map((input) => input.value));
  };
  const checkFormInBrowser = async (label, fdid, expectedFields, verification) => {
    const { page, response } = await openProviderPage(label, `/eform/efmshowform_data?fdid=${fdid}`);
    try {
      for (const [name, expected] of Object.entries(expectedFields)) {
        const field = page.locator(`[name="${name}"]`);
        assert(await field.count() === 1, `${label}: the saved form has no single ${name} field`);
        if (Array.isArray(expected)) {
          const selected = await field.evaluate(select => Array.from(select.selectedOptions, option => option.value));
          assert(JSON.stringify(selected) === JSON.stringify(expected),
            `${label}: ${name} shows ${JSON.stringify(selected)}, expected ${JSON.stringify(expected)}`);
          continue;
        }
        const shown = await field.inputValue();
        assert(shown === expected,
          `${label}: ${name} shows ${JSON.stringify(shown)}, expected ${JSON.stringify(expected)}`);
      }
      // Submitted text must stay text: none of the markup in the values may become an element.
      assert(await page.locator('#ais-inject-1, #ais-inject-2').count() === 0,
        `${label}: markup submitted as a field value became part of the page`);
      recordEndpoint('WEB', '/eform/efmshowform_data', response, verification);
    } finally {
      await page.close();
    }
  };
  return {
    instanceRow, instanceValueRows, patientInstanceCount, openProviderPage, listPath, deletedListPath,
    listedFdids, checkFormInBrowser,
  };
}

/** Create, then read back over the API and in the provider's list and saved form. */
async function checkInstanceCreate(run) {
  const {
    signedRequest, fullToken, recordEndpoint, runMarker, providerNo, patientNo, instanceFid,
    instanceFormName, instanceRow, instanceValueRows, openProviderPage, listPath, listedFdids,
    checkFormInBrowser,
  } = run;
  const summary = `OAuth clinical API summary ${runMarker}: BP < 140 & "stable" <b id="ais-inject-1">bold</b>`;
  const plan = `Plan ${runMarker}\nReview tomorrow</textarea><i id="ais-inject-2">x</i>`;
  const instanceSubject = `OAuth clinical API instance ${runMarker}`;
  const disabled = await signedRequest('POST', '/ws/services/eform/instance', fullToken, {
    fid: Number(instanceFid), demographicNo: Number(patientNo), values: { ais_route: 'IM' },
  });
  await expectStatus(disabled, 200, 'OAuth disabled eForm option');
  const refusal = await disabled.json();
  assert(refusal.status === 'ERROR' && JSON.stringify(refusal).includes('cannot be set through the API')
    && run.patientInstanceCount() === '0', 'A disabled option was not refused before saving');
  recordEndpoint('POST', '/ws/services/eform/instance', disabled, 'disabled route refused without storing a form');

  const multiline = await signedRequest('POST', '/ws/services/eform/instance', fullToken, {
    fid: Number(instanceFid), demographicNo: Number(patientNo), values: { ais_summary: '1\n2' },
  });
  await expectInstanceRefusal(multiline, 200, 'cannot be set through the API', 'OAuth multiline text input');
  assert(run.patientInstanceCount() === '0', 'An invalid single-line reading was stored');
  recordEndpoint('POST', '/ws/services/eform/instance', multiline, 'single-line input rejected an embedded LF');

  const createInstanceResponse = await signedRequest('POST', '/ws/services/eform/instance', fullToken, {
    fid: Number(instanceFid),
    demographicNo: Number(patientNo),
    subject: instanceSubject,
    values: { ais_summary: summary, ais_plan: plan, ais_kept: null, ais_status: '', ais_route: 'IV' },
  });
  const createdInstance = await expectSuccessJson(createInstanceResponse, 'OAuth eForm instance create');
  const firstFdid = sqlId(createdInstance.fdid, 'created eForm instance fdid');
  assert(String(createdInstance.fid) === instanceFid
    && String(createdInstance.demographicNo) === patientNo
    && createdInstance.current === true
    && createdInstance.subject === instanceSubject
    && createdInstance.formHtml == null,
  'OAuth eForm instance create did not return the new current instance without its HTML');
  const createdRow = instanceRow(firstFdid);
  assert(createdRow.status === '1' && createdRow.fid === instanceFid && createdRow.demographicNo === patientNo
    && createdRow.provider === String(providerNo) && createdRow.subject === instanceSubject,
  'The created eForm instance was not stored as a current row for the patient and the token\'s provider');
  const createdValues = instanceValueRows(firstFdid);
  assert(JSON.stringify(createdValues) === JSON.stringify({ ais_plan: plan, ais_route: 'IV', ais_summary: summary }),
    'eform_values for the created instance do not hold exactly the three nonblank submitted values');
  recordEndpoint('POST', '/ws/services/eform/instance', createInstanceResponse,
    'instance stored as current eform_data row with only the nonblank submitted eform_values');

  const readInstanceResponse = await signedRequest('GET', `/ws/services/eform/instance/${firstFdid}`, fullToken);
  const readInstance = await expectSuccessJson(readInstanceResponse, 'OAuth eForm instance read');
  assert(String(readInstance.fdid) === firstFdid && readInstance.current === true
    && readInstance.values?.ais_summary === summary && readInstance.values?.ais_plan === plan
    && readInstance.values?.ais_sites === '' && readInstance.values?.ais_status === '' && readInstance.values?.ais_route === 'IV'
    && !('ais_kept' in (readInstance.values || {})),
  'OAuth eForm instance read did not return the stored values and cleared implicit select default');
  assert(typeof readInstance.formHtml === 'string' && readInstance.formHtml.includes(runMarker)
    && !readInstance.formHtml.includes('<b id="ais-inject-1">')
    && !readInstance.formHtml.includes('<i id="ais-inject-2">'),
  'The stored eForm HTML is missing the values or carries submitted markup unescaped');
  recordEndpoint('GET', '/ws/services/eform/instance/{fdid}', readInstanceResponse,
    'instance read returns stored values, cleared implicit select, and escaped HTML');

  {
    const { page, response } = await openProviderPage('oauth-clinical-api-eform-list-created', listPath);
    try {
      assert((await listedFdids(page)).includes(firstFdid),
        'The patient eForm list does not show the instance created through the API');
      const row = page.locator('tr', { has: page.locator(`input[name="fdid"][value="${firstFdid}"]`) });
      const rowText = await row.innerText();
      assert(rowText.includes(instanceFormName) && rowText.includes(instanceSubject),
        'The patient eForm list row does not show the template name and API subject');
      recordEndpoint('WEB', '/eform/efmpatientformlist', response,
        'provider\'s patient eForm list shows the API-created instance');
    } finally {
      await page.close();
    }
  }
  await checkFormInBrowser('oauth-clinical-api-eform-show-created', firstFdid,
    { ais_summary: summary, ais_plan: plan, ais_kept: 'template kept', ais_status: '', ais_route: 'IV',
      ais_sites: ['', 'Left', 'Right'] },
    'saved form opens with API values, cleared implicit select, kept default, and no injected elements');
  return { summary, firstFdid, createdValues, readInstance };
}

/** Remove the saved route from this run's template and check that an unchanged PUT cannot substitute PO. */
async function checkRemovedRoute(run, { firstFdid, readInstance, createdValues }) {
  const { signedRequest, fullToken, recordEndpoint, instanceFid, instanceFormName, instanceTemplateHtml } = run;
  const edited = await signedRequest('PUT', `/ws/services/eform/${instanceFid}/json`, fullToken, {
    formName: instanceFormName,
    formHtml: instanceTemplateHtml.replace('<option>IV</option>', '')
      .replace('<option value="" selected>Unspecified</option>', '')
      .replace('<option>Other</option><option selected>Left</option><option selected>Right</option>',
        '<option selected>Other</option><option>Left</option><option>Right</option>'),
    formSubject: 'OAuth clinical API updated routes',
  });
  const template = await expectSuccessJson(edited, 'OAuth remove saved route');
  assert(String(template.id) === instanceFid, 'Route change updated the wrong template');
  recordEndpoint('PUT', '/ws/services/eform/{id}/json', edited, 'removed IV from the owned instance template');

  const conflict = await signedRequest('PUT', `/ws/services/eform/instance/${firstFdid}`, fullToken, readInstance);
  await expectInstanceRefusal(conflict, 409, 'previous selection', 'OAuth unavailable route');
  assert(run.patientInstanceCount() === '1' && run.instanceRow(firstFdid).status === '1'
    && JSON.stringify(run.instanceValueRows(firstFdid)) === JSON.stringify(createdValues),
  'A refused route substitution changed the original or added a revision');
  recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', conflict, 'refused route substitution without changing IV');
  await run.checkFormInBrowser('oauth-clinical-api-eform-original-route', firstFdid,
    { ais_route: 'IV' }, 'original still shows IV after template change and refused revision');
}

/** A revision may move a consultation attachment only with delegated consultation write authority. */
async function reviseWithConsultationLink(run, firstFdid, submitRevision) {
  const { sql, providerNo, patientNo, fullToken, authorize, recordEndpoint, patientInstanceCount, instanceRow } = run;
  const responseId = insertId(sql,
    'INSERT INTO consultationResponse (responseDate, providerNo, demographicNo) VALUES (CURRENT_DATE,?,?)',
    'consultation response', [providerNo, patientNo]);
  try {
    const linkId = insertId(sql,
      "INSERT INTO consultResponseDoc (responseId,documentNo,docType,providerNo) VALUES (?,?,'E',?)",
      'consultation response eForm', [responseId, firstFdid, providerNo]);
    const linkedFdid = () => sql.value(
      "SELECT documentNo FROM consultResponseDoc WHERE id=? AND responseId=? AND docType='E' AND deleted IS NULL",
      [linkId, responseId]);
    const denied = await submitRevision(fullToken);
    await expectInsufficientScope(denied, 'Revising a consultation attachment without consultation.write');
    assert(patientInstanceCount() === '1' && instanceRow(firstFdid).status === '1' && linkedFdid() === firstFdid,
      'Refused revision changed the current form or its consultation response attachment');
    recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', denied,
      'eform.write alone cannot move the linked consultation response');

    const delegated = await authorize('eform.read eform.write consultation.write');
    const responses = await concurrentWrites(() => submitRevision(delegated));
    return { responses, attachment: linkedFdid() };
  } finally {
    sql.execute('DELETE FROM consultResponseDoc WHERE responseId=? AND providerNo=?', [responseId, providerNo]);
    sql.execute('DELETE FROM consultationResponse WHERE responseId=? AND demographicNo=? AND providerNo=?',
      [responseId, patientNo, providerNo]);
  }
}

/** The GET response sent back with new values, as the API doc allows. */
async function checkInstanceRevise(run, { summary, firstFdid, createdValues, readInstance }) {
  const {
    signedRequest, fullToken, recordEndpoint, runMarker, patientNo, instanceFid, instanceRow,
    instanceValueRows, patientInstanceCount, openProviderPage, listPath, listedFdids,
    checkFormInBrowser,
  } = run;
  const invalidEdit = await signedRequest('PUT', `/ws/services/eform/instance/${firstFdid}`, fullToken, {
    ...readInstance, values: { ais_summary: '1\r2', ais_route: 'PO' },
  });
  await expectInstanceRefusal(invalidEdit, 200, 'cannot be set through the API', 'OAuth multiline text edit');
  assert(instanceRow(firstFdid).status === '1' && patientInstanceCount() === '1'
    && JSON.stringify(instanceValueRows(firstFdid)) === JSON.stringify(createdValues),
  'An invalid single-line edit changed or retired the original');
  recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', invalidEdit, 'refused an embedded CR without revising');

  const revisedSummary = `OAuth clinical API revised ${runMarker}`;
  const revisedSubject = `OAuth clinical API instance revised ${runMarker}`;
  const submitRevision = (token) => signedRequest('PUT', `/ws/services/eform/instance/${firstFdid}`, token, {
    ...readInstance,
    subject: revisedSubject,
    values: { ...readInstance.values, ais_summary: revisedSummary, ais_plan: '', ais_route: 'PO' },
  });
  const { responses, attachment } = await reviseWithConsultationLink(run, firstFdid, submitRevision);
  const reviseResponse = responses.find(response => response.status() === 200);
  const conflict = responses.find(response => response.status() === 409);
  assert(reviseResponse && conflict,
    `Concurrent eForm revisions returned HTTP ${responses.map(response => response.status()).join(' and ')}`);
  await expectInstanceRefusal(conflict, 409, 'no longer current', 'OAuth competing eForm revision');
  recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', conflict,
    'two simultaneous saves of the same revision accept one write and return a conflict for the other');
  const revised = await expectSuccessJson(reviseResponse, 'OAuth eForm instance revise');
  const revisedFdid = sqlId(revised.fdid, 'revised eForm instance fdid');
  assert(attachment === revisedFdid, 'The authorized revision lost the consultation response link');
  assert(revisedFdid !== firstFdid && revised.current === true
    && String(revised.demographicNo) === patientNo && String(revised.fid) === instanceFid
    && revised.subject === revisedSubject,
  'OAuth eForm instance revise did not return a new current revision for the same patient and template');
  const predecessor = instanceRow(firstFdid);
  assert(predecessor.status === '0' && predecessor.replacedBy === revisedFdid && instanceRow(revisedFdid).status === '1'
    && patientInstanceCount() === '2',
  'Revising did not retire the old row and store exactly one new current row');
  assert(JSON.stringify(instanceValueRows(revisedFdid)) === JSON.stringify({ ais_route: 'PO', ais_summary: revisedSummary })
    && JSON.stringify(instanceValueRows(firstFdid)) === JSON.stringify(createdValues),
  'The revision\'s eform_values are wrong, or the old row\'s values were changed');
  recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', reviseResponse,
    'GET body sent back stores a new revision; old row retired with its values intact');

  const oldReadResponse = await signedRequest('GET', `/ws/services/eform/instance/${firstFdid}`, fullToken);
  const oldRead = await expectSuccessJson(oldReadResponse, 'OAuth eForm read of the retired revision');
  assert(oldRead.current === false && oldRead.values?.ais_summary === summary,
    'The retired revision is not readable as history');
  recordEndpoint('GET', '/ws/services/eform/instance/{fdid}', oldReadResponse,
    'retired revision still readable as history (current=false)');

  const staleReviseResponse = await signedRequest('PUT', `/ws/services/eform/instance/${firstFdid}`, fullToken, {
    values: { ais_summary: 'stale edit' },
  });
  await expectInstanceRefusal(staleReviseResponse, 409, 'no longer current', 'OAuth revise of a retired revision');
  assert(patientInstanceCount() === '2', 'A refused stale revision still stored a row');
  recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', staleReviseResponse,
    'stale revision refused with 409 and nothing stored');

  {
    const { page, response } = await openProviderPage('oauth-clinical-api-eform-list-revised', listPath);
    try {
      const fdids = await listedFdids(page);
      assert(fdids.includes(revisedFdid) && !fdids.includes(firstFdid),
        'The patient eForm list does not show only the current revision');
      recordEndpoint('WEB', '/eform/efmpatientformlist', response,
        'patient eForm list shows the new revision and no longer the retired one');
    } finally {
      await page.close();
    }
  }
  await checkFormInBrowser('oauth-clinical-api-eform-show-revised', revisedFdid,
    { ais_summary: revisedSummary, ais_plan: '', ais_kept: 'template kept', ais_status: '', ais_route: 'PO',
      ais_sites: ['Left', 'Right'] },
    'revision keeps both selected sites after removal of the blank first option and a change of defaults');
  return { revisedFdid, revisedSummary };
}

/** Scope and lookup refusals: missing scopes, an eform.read-only token, an unknown fdid. */
async function checkInstanceRefusals(run, { revisedFdid }) {
  const {
    sql, signedRequest, fullToken, limitedToken, authorize, recordEndpoint, patientNo,
    instanceFid, instanceRow, patientInstanceCount,
  } = run;
  const limitedInstanceRead = await signedRequest('GET', `/ws/services/eform/instance/${revisedFdid}`, limitedToken);
  await expectInsufficientScope(limitedInstanceRead, 'OAuth instance read with a token lacking eform.read');
  recordEndpoint('GET', '/ws/services/eform/instance/{fdid}', limitedInstanceRead,
    'missing eform.read refused with insufficient_scope');

  const readOnlyToken = await authorize(EFORM_READ_ONLY_SCOPES);
  const readOnlyRead = await signedRequest('GET', `/ws/services/eform/instance/${revisedFdid}`, readOnlyToken);
  const readOnlyInstance = await expectSuccessJson(readOnlyRead, 'OAuth instance read with eform.read only');
  assert(String(readOnlyInstance.fdid) === revisedFdid, 'The eform.read token read a different instance');
  assert(readOnlyInstance.values?.ais_sites === '',
    'A new default or a surviving site replaced the historical blank answer on GET');
  recordEndpoint('GET', '/ws/services/eform/instance/{fdid}', readOnlyRead, 'eform.read alone can read');
  const readOnlyCreate = await signedRequest('POST', '/ws/services/eform/instance', readOnlyToken, {
    fid: Number(instanceFid), demographicNo: Number(patientNo), values: { ais_summary: 'read-only create' },
  });
  await expectInsufficientScope(readOnlyCreate, 'OAuth instance create with eform.read only');
  recordEndpoint('POST', '/ws/services/eform/instance', readOnlyCreate,
    'eform.read without eform.write refused with insufficient_scope');
  const readOnlyRevise = await signedRequest('PUT', `/ws/services/eform/instance/${revisedFdid}`, readOnlyToken, {
    values: { ais_summary: 'read-only revise' },
  });
  await expectInsufficientScope(readOnlyRevise, 'OAuth instance revise with eform.read only');
  recordEndpoint('PUT', '/ws/services/eform/instance/{fdid}', readOnlyRevise,
    'eform.read without eform.write refused with insufficient_scope');
  const readOnlyDelete = await signedRequest('DELETE', `/ws/services/eform/instance/${revisedFdid}`, readOnlyToken);
  await expectInsufficientScope(readOnlyDelete, 'OAuth instance delete with eform.read only');
  recordEndpoint('DELETE', '/ws/services/eform/instance/{fdid}', readOnlyDelete,
    'eform.read without eform.write refused with insufficient_scope');
  assert(instanceRow(revisedFdid).status === '1' && patientInstanceCount() === '2',
    'A write refused for missing scope still changed the patient\'s eForm instances');

  const missingFdid = sql.value('SELECT COALESCE(MAX(fdid), 0) + 1000000 FROM eform_data');
  const missingRead = await signedRequest('GET', `/ws/services/eform/instance/${missingFdid}`, fullToken);
  await expectInstanceRefusal(missingRead, 404, 'not found', 'OAuth read of a missing instance');
  recordEndpoint('GET', '/ws/services/eform/instance/{fdid}', missingRead, 'unknown fdid answered 404');
}

/** Delete retires the row, and the provider's lists follow. */
async function checkInstanceDelete(run, { firstFdid, revisedFdid, revisedSummary }) {
  const {
    signedRequest, fullToken, recordEndpoint, instanceRow, instanceValueRows,
    patientInstanceCount, openProviderPage, listPath, deletedListPath, listedFdids,
  } = run;
  const deleteInstanceResponse = await signedRequest('DELETE', `/ws/services/eform/instance/${revisedFdid}`, fullToken);
  const deletedFdid = await expectSuccessJson(deleteInstanceResponse, 'OAuth eForm instance delete');
  assert(String(deletedFdid) === revisedFdid, 'OAuth eForm instance delete returned a different fdid');
  assert(instanceRow(revisedFdid).status === '0' && patientInstanceCount() === '2'
    && JSON.stringify(instanceValueRows(revisedFdid)) === JSON.stringify({ ais_route: 'PO', ais_summary: revisedSummary }),
  'Delete did not retire the row while keeping it and its values');
  recordEndpoint('DELETE', '/ws/services/eform/instance/{fdid}', deleteInstanceResponse,
    'instance retired (status=0), row and values kept for restore');

  const repeatDelete = await signedRequest('DELETE', `/ws/services/eform/instance/${revisedFdid}`, fullToken);
  await expectInstanceRefusal(repeatDelete, 409, 'no longer current', 'OAuth repeated instance delete');
  recordEndpoint('DELETE', '/ws/services/eform/instance/{fdid}', repeatDelete,
    'repeated delete refused with 409');

  {
    const { page, response } = await openProviderPage('oauth-clinical-api-eform-list-deleted', listPath);
    try {
      const fdids = await listedFdids(page);
      assert(!fdids.includes(revisedFdid) && !fdids.includes(firstFdid),
        'The patient eForm list still shows an instance deleted through the API');
      recordEndpoint('WEB', '/eform/efmpatientformlist', response,
        'patient eForm list no longer shows the deleted instance');
    } finally {
      await page.close();
    }
  }
  {
    const { page, response } = await openProviderPage('oauth-clinical-api-eform-deleted-list', deletedListPath);
    try {
      const restorable = await page.locator('table tr a[onclick*="unRemoveEForm("]').evaluateAll(
        (links) => links.map((link) => link.getAttribute('onclick').match(/unRemoveEForm\('(\d+)'/)?.[1]));
      assert(restorable.includes(revisedFdid),
        'The deleted-eForms list does not offer the instance deleted through the API');
      assert(!restorable.includes(firstFdid),
        'The deleted-eForms list would restore a superseded revision');
      const history = page.locator(`table#efmTable a[onclick*="efmshowform_data?fdid=${firstFdid}'"]`);
      assert(await history.count() === 1, 'The predecessor must remain readable in the chart');
      const restore = page.locator(`table#efmTable a[onclick*="unRemoveEForm('${revisedFdid}'"]`);
      const dialogs = await withExpectedDialogs(page, async () => {
        run.state.throwIfCancelled?.();
        const [post] = await Promise.all([
          page.waitForResponse((item) => item.request().method() === 'POST'
              && new URL(item.url()).pathname.endsWith('/eform/unRemoveEForm')),
          restore.click(),
        ]);
        assert([302, 303].includes(post.status()), 'Restore did not redirect back to the chart');
      });
      assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Restore must ask for confirmation');
      assert(instanceRow(firstFdid).status === '0' && instanceRow(revisedFdid).status === '1',
        'Chart restore must reactivate only the deleted successor');
      recordEndpoint('WEB', '/eform/efmpatientformlistdeleted', response,
        'predecessor remains history and only the API-deleted successor can be restored');
    } finally {
      await page.close();
    }
  }
  {
    const { page } = await openProviderPage('oauth-clinical-api-eform-restored', listPath);
    try {
      const current = await listedFdids(page);
      assert(current.includes(revisedFdid) && !current.includes(firstFdid),
        'Restore did not return only the successor to the active list');
      const remove = page.locator('form[action$="/eform/removeEForm"]', {
        has: page.locator(`input[name="fdid"][value="${revisedFdid}"]`),
      }).locator('a[onclick]');
      const dialogs = await withExpectedDialogs(page, async () => {
        run.state.throwIfCancelled?.();
        const [post] = await Promise.all([
          page.waitForResponse((item) => item.request().method() === 'POST'
              && new URL(item.url()).pathname.endsWith('/eform/removeEForm')),
          remove.click(),
        ]);
        assert([302, 303].includes(post.status()), 'Delete did not redirect back to the chart');
        const predecessor = instanceRow(firstFdid);
        assert(predecessor.status === '0' && predecessor.replacedBy === revisedFdid
          && instanceRow(revisedFdid).status === '0',
        'Browser delete changed the predecessor or failed to retire the restored successor');
        recordEndpoint('WEB', '/eform/removeEForm', post,
          'browser delete retires only the restored successor and leaves the revision link intact');
      });
      assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Delete must ask for confirmation');
    } finally {
      await page.close();
    }
  }
}

/**
 * Saved patient eForm instances (eform_data rows) through /eform/instance: create, read, revise,
 * the scope and lookup refusals, and delete. Each step is also checked the way the signed-in
 * provider meets it in the browser: the patient's eForm list, the saved form, and the
 * deleted-eForms list.
 */
async function checkEformInstances(ctx) {
  const run = { ...ctx, ...await createInstanceTemplate(ctx), ...createInstanceProbes(ctx) };
  const created = await checkInstanceCreate(run);
  await checkRemovedRoute(run, created);
  const revised = await checkInstanceRevise(run, created);
  await checkInstanceRefusals(run, revised);
  await checkInstanceDelete(run, { firstFdid: created.firstFdid, ...revised });
}

/** Fails the run if the browser pages or any endpoint check failed; otherwise returns the summary. */
function finishRun({ recorder, endpointResults, state }, summary) {
  assertStrictPage(recorder);
  const failedEndpoints = endpointResults.filter(({ outcome }) => !['PASS', 'UNVERIFIED'].includes(outcome));
  assert(failedEndpoints.length === 0,
    `${failedEndpoints.length} endpoint validation(s) failed or remained incomplete. See the endpoint results table.`);
  if (process.env.REQUIRE_LAB_UPLOAD_VERIFICATION === 'true') {
    assert(state?.verifiedLabUpload === true, 'REQUIRE_LAB_UPLOAD_VERIFICATION=true requires a successful upload and patient readback');
    const unverifiedEndpoints = endpointResults.filter((row) => row.outcome === 'UNVERIFIED');
    assert(unverifiedEndpoints.length === 0,
      `${unverifiedEndpoints.length} endpoint validation(s) remained UNVERIFIED while REQUIRE_LAB_UPLOAD_VERIFICATION=true; set LAB_UPLOAD_DOCUMENT_STORE and verify HL7 upload`);
  }
  return summary;
}

async function main(state = {}) {
  const ctx = await setUpRun(state);
  if (shouldRun('demographics')) await checkDemographics(ctx);
  if (shouldRun('measurements') || shouldRun('measurements.read')) await checkMeasurementRead(ctx);
  if (shouldRun('measurements') || shouldRun('measurements.write')) await checkMeasurementWrite(ctx);
  if (API_ONLY.startsWith('measurements')) {
    state.throwIfCancelled?.();
    return finishRun(ctx, {
      oauthMode: 'scoped',
      selected: API_ONLY,
      checked: ['OAuth bootstrap', 'temporary demographic fixture setup', `${API_ONLY} API workflow`],
    });
  }
  if (shouldRun('labs')) await checkLabs(ctx);
  if (shouldRun('rxlookup')) await checkRxLookup(ctx);
  if (shouldRun('rx')) {
    await checkRxReads(ctx);
    await checkMedicationLifecycle(ctx);
  }
  if (shouldRun('schedule')) await checkSchedule(ctx);
  if (shouldRun('eforms') || shouldRun('eforms.templates')) await checkEformTemplates(ctx);
  if (shouldRun('eforms') || shouldRun('eforms.instances')) await checkEformInstances(ctx);
  // Last, so every other group runs against the patient before the API deletes it.
  if (shouldRun('demographics')) await checkDemographicDelete(ctx);
  state.throwIfCancelled?.();
  return finishRun(ctx, {
    oauthMode: 'scoped',
    selected: API_ONLY || 'all',
    checked: ['signed OAuth request-token and access-token flow',
      `${API_ONLY && API_ONLY !== 'all' ? API_ONLY : 'all'} API workflow(s)`],
  });
}


if (require.main === module) {
  const state = {};
  runCheck({
    name: 'oauth-clinical-api',
    run: async ({ throwIfCancelled }) => {
      // SIGINT/SIGTERM: runCheck keeps the process alive and runs cleanup in its finally; main()
      // checks this before each request so an interrupted run stops early instead of finishing.
      state.throwIfCancelled = throwIfCancelled;
      try {
        return await main(state);
      } catch (error) {
        state.failureMessage = error.message || 'check failed';
        // A skip (missing opt-in or provider) is reported by runCheck as a skip, not as a FAIL row.
        if (!(error instanceof SkipCheck) && !(state.endpointResults || []).some((row) =>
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
        throw error;
      }
    },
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
          verification: error.message || 'cleanup failed',
        });
        throw error;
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
  main, cleanup, finishRun, checkRxReads, createAuthorizer, createEndpointRecorder, createInstanceProbes,
  createProviderPageOpener, createSignedRequest, handshakeStep, removeNewRoutingLocks, removeOwnedLabFile,
  requestFailure, requireAvailability, createPatientFixture, checkLabs,
};
