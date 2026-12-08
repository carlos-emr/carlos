#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Modifications by CARLOS Contributors, 2026.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser check for HL7 lab upload, driven the way an operator does it: log in,
 * open the Inbox hub, click "HL7 Lab Upload" (a popup), choose a file and a lab
 * type, click Upload. This is the `lab-upload-hl7` surface the 2026.08 coverage
 * plan listed with no script behind it (issue #3774).
 *
 * The lab is a SYNTHETIC CML HL7 v2.3 message built here, with a per-run
 * accession number and the run's FAKE- patient in PID, so its content is unique and
 * every row it creates can be found and removed. It is never a real result.
 *
 * Steps:
 *   1. First upload: the popup reports "Uploaded successfully", the lab
 *      reaches hl7TextInfo under this run's accession, and patientLabRouting
 *      links it to the run's patient.
 *   2. Same file again: the popup reports "Already uploaded" (FileUploadCheck's
 *      MD5 gate) and no second hl7TextInfo row appears.
 *   3. The ON CML uploader (lab/CMLlabUpload) answers its XML outcome for the
 *      same bytes. A wrong key must answer accessDenied. With CML_UPLOAD_KEY set
 *      to the server's key, the already-recorded file must answer
 *      uploadedPreviously -- before #3915 a duplicate answered an empty
 *      <outcome/>. That half is skipped (and says so) when CML_UPLOAD_KEY is
 *      unset, because the package ships no key and the action then refuses
 *      every request.
 *
 * Both CML posts carry the session's CSRF token as the CSRF-TOKEN header, the
 * way an AJAX client does, so the CSRF filter and (through the packaged front
 * door) ModSecurity see a legitimate multipart lab upload.
 *
 * FIXTURE SAFETY: the synthetic patient, and every hl7TextMessage,
 * hl7TextInfo, patientLabRouting, providerLabRouting, measurement and
 * fileUploadCheck row the upload creates, are removed in cleanup by this run's
 * accession and stamped file name, pass or fail. The uploaders also ARCHIVE the file under
 * DOCUMENT_DIR as LabUpload.lab-upload-probe-<stamp>.hl7.<millis>. With
 * LAB_UPLOAD_DOCUMENT_STORE pointing at that directory as this process sees it,
 * cleanup deletes exactly the files carrying this run's stamp and asserts none
 * remain. Without it a browser cannot reach them, so they are kept and the
 * check says so; remove them later by that prefix.
 *
 * Environment (beyond the common contract in lib/playwright-harness.js):
 *   CML_UPLOAD_KEY             the server's CML_UPLOAD_KEY; enables the
 *                              uploadedPreviously half of step 3. Unset: that
 *                              half is skipped.
 *   LAB_UPLOAD_DOCUMENT_STORE  the server's DOCUMENT_DIR, mounted or local;
 *                              enables removal of this run's archived files.
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const {createRoutingLockFixture} = require('./lib/lab-routing-fixture');
const { PROVIDER_LINKING_RULES_LOCK } = require('./lib/document-fixture-allocation');
const { serverLogFromEnvironment, verifyStorageFailureLog } = require('./lib/server-log');
const { startFaultObservation } = require('./lib/installed-fault-events');

const { createFaultReceipt, ownedTriggerStatements, observeOwnedTrigger, dropOwnedTrigger, normalize, sha } = require('./lib/lab-rollback-fault-proof');

const contextPathOf = (baseUrl) => new URL(baseUrl).pathname.replace(/\/+$/, '');

/**
 * A minimal CML ORU^R01 v2.3 message for the run's synthetic patient. A non-empty `hin` is sent
 * as the alternate patient id (PID-4), where the CML handler reads the health number.
 */
function syntheticCmlLab(accession, patientLast, hin = '') {
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const ts = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}`
    + `${pad(now.getHours())}${pad(now.getMinutes())}`;
  return [
    // The backslash is doubled so the template literal emits MSH-2 as the four HL7 encoding
    // characters ^~\&; HAPI rejects anything shorter before the CML handler sees the message.
    `MSH|^~\\&|Reports|CML|||${ts}-500||ORU^R01||1|2.3`,
    `PID|1|||${hin}^^ON|${patientLast}^Workflow||19800102|F`,
    `ORC|NW|${accession}|||F|||||||999998^DR. PROBE|||${ts.slice(0, 8)}`,
    `OBR|1|${accession}||ML70^SYNTHETIC PANEL||${ts.slice(0, 8)}|${ts.slice(0, 8)}|||||||||999998^DR. PROBE|||||||||F`,
    'OBX|1|ST|7010^SYNTHETIC RESULT|^^CHEMISTRY|NORMAL|||N|||F||765^1007010||70',
    'NTE|1|L|SYNTHETIC LAB UPLOAD BROWSER CHECK - NOT A PATIENT RESULT',
    'FTS|1',
    '',
  ].join('\r');
}

/** One legacy CML A/B/C report with a run-specific location and accession. */
function syntheticCmlFlatFile(accession, marker, hin) {
  const rows = [
    ['A', accession, '20260925', '12:00', '1', '1', '0'],
    ['B', accession, '999998', '20260925', 'Workflow', marker, 'F', hin, '19800102', 'F',
      '999998', 'DR PROBE', 'SYNTHETIC ADDRESS', '', '', 'X0X0X0', '', 'SYNTHETIC TEST', '',
      '5550000000', '5550000001', '25 SEP 26'],
    ['C', 'SYNTHETIC PANEL', '', '', 'SYNTHETIC RESULT', 'N', '0', '10', 'unit', '5', '70', 'Y'],
  ];
  return rows.map((row) => `${row.join('^')}^`).join('\n');
}

/** Open the HL7 Lab Upload popup from the Inbox hub, the way an operator does. */
async function openUploader(session) {
  const inbox = await session.context.newPage();
  await h.gotoApp(inbox, session.config.baseUrl, '/web/inboxhub/Inboxhub');
  await inbox.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  const link = inbox.locator('a[href*="ViewInsideLabUpload"]').first();
  await link.waitFor({ state: 'attached', timeout: 20000 });
  const popup = await session.popup(inbox, link, 'hl7-lab-upload');
  await popup.locator('#uploadForm').waitFor({ state: 'visible', timeout: 20000 });
  return { inbox, popup };
}

/** Upload one file through the inbox and return the status text the page reports for it. */
async function uploadThroughPopup(session, filePath, fileName, proof, phase, invalidFixture, options = {}) {
  const { inbox, popup } = await openUploader(session);
  try {
    await popup.locator('#importFiles').setInputFiles(filePath);
    await popup.locator('#type').selectOption(options.labType || 'CML');
    const confirmFault = phase === 'invalid' && startFaultObservation('invalid-lab');
    if (proof) proof.request(phase, { startedAt: new Date().toISOString() });
    const [response] = await Promise.all([
      popup.waitForResponse((r) => r.request().method() === 'POST'
        && new URL(r.url()).pathname.endsWith('/lab/CA/ALL/insideLabUpload'), { timeout: 60000 }),
      popup.locator('#uploadForm button[type="submit"]').click(),
    ]);
    h.assert(response.status() < 400, `HL7 lab upload answered HTTP ${response.status()}`);
    await popup.waitForLoadState('domcontentloaded');
    const item = popup.locator('#file-list .file-item').filter({ hasText: fileName });
    await item.first().waitFor({ state: 'visible', timeout: 20000 });
    const outcome = (await item.first().locator('.upload-text').innerText()).trim();
    if (options.expectedReason) await popup.getByText(options.expectedReason, {exact: true}).first().waitFor({state: 'visible'});
    if (confirmFault && outcome === 'Invalid lab') {
      await confirmFault(invalidFixture, await response.headerValue('x-carlos-lab-upload-reference'));
    }
    if (proof) {
      const actual = new URL(response.url());
      h.assert(actual.origin === new URL(session.config.baseUrl).origin
        && actual.pathname === contextPathOf(session.config.baseUrl) + '/lab/CA/ALL/insideLabUpload'
        && !actual.search && !actual.hash, 'Rollback receipt must name the actual same-origin upload route');
      proof.request(phase, {method: response.request().method(), path: '/lab/CA/ALL/insideLabUpload',
        status: response.status(), outcome, finishedAt: new Date().toISOString()});
    }
    return outcome;
  } finally {
    await popup.close().catch(() => {});
    await inbox.close().catch(() => {});
  }
}

/** POST the file to lab/CMLlabUpload from the logged-in page and return the XML outcome. */
async function postCml(page, contextPath, bytes, fileName, key) {
  const result = await page.evaluate(async ({ context, content, name, uploadKey }) => {
    const tokenInput = document.querySelector('input[name="CSRF-TOKEN"]');
    const form = new FormData();
    form.append('importFile', new Blob([content], { type: 'application/octet-stream' }), name);
    form.append('key', uploadKey);
    const headers = { 'X-Requested-With': 'XMLHttpRequest' };
    if (tokenInput && tokenInput.value) headers['CSRF-TOKEN'] = tokenInput.value;
    const response = await fetch(`${context}/lab/CMLlabUpload`, {
      method: 'POST', body: form, headers, credentials: 'same-origin',
    });
    return { status: response.status, text: await response.text(), hadToken: !!(tokenInput && tokenInput.value) };
  }, {
    context: contextPath, content: bytes.toString('latin1'), name: fileName, uploadKey: key,
  });
  h.assert(result.hadToken, 'The uploader page carried no CSRF token to send with the CML post');
  h.assert(result.status === 200, `lab/CMLlabUpload answered HTTP ${result.status}`);
  const match = /<outcome>([^<]*)<\/outcome>|<outcome\/>/.exec(result.text);
  h.assert(match, 'lab/CMLlabUpload did not answer its labUploadResult XML');
  return match[1] || '';
}

/**
 * Counts this run's archived uploads in LAB_UPLOAD_DOCUMENT_STORE, or returns null when the store
 * is not set. Only names built from the fixed probe prefix, this run's stamp and the uploader's
 * millisecond suffix are counted.
 */
function countArchivedUploads(stamp) {
  const store = process.env.LAB_UPLOAD_DOCUMENT_STORE;
  if (!store) return null;
  const prefix = `LabUpload.lab-upload-probe-${stamp}.hl7.`;
  return fs.readdirSync(fs.realpathSync(store))
    .filter((name) => /^LabUpload\.lab-upload-probe-[0-9A-F]{8}\.hl7\.\d+$/.test(name) && name.startsWith(prefix))
    .length;
}

/**
 * Asserts how many archived copies this run has left in DOCUMENT_DIR (#4086): only a stored lab
 * keeps one; a rejected, rolled-back or duplicate upload must not leave a copy behind.
 */
function expectArchivedUploads(stamp, count, why) {
  const found = countArchivedUploads(stamp);
  if (found === null) {
    console.log(`    SKIP archived-copy count (${why}): LAB_UPLOAD_DOCUMENT_STORE is not set`);
    return;
  }
  h.assert(found === count, `${why}: expected ${count} archived LabUpload.lab-upload-probe-${stamp}.hl7.* files, found ${found}`);
}

/**
 * Deletes this run's archived uploads from LAB_UPLOAD_DOCUMENT_STORE. Only names built entirely
 * from the fixed probe prefix, this run's random stamp and the uploader's millisecond suffix match,
 * so no other document in the store can be touched.
 */
function removeArchivedUploads(stamp, {requireArchive = true} = {}) {
  const store = process.env.LAB_UPLOAD_DOCUMENT_STORE;
  if (!store) {
    console.warn(`    archived uploads retained: set LAB_UPLOAD_DOCUMENT_STORE to remove LabUpload.lab-upload-probe-${stamp}.hl7.*`);
    return;
  }
  const root = fs.realpathSync(store);
  const prefix = `LabUpload.lab-upload-probe-${stamp}.hl7.`;
  const ownFiles = () => fs.readdirSync(root)
    .filter((name) => /^LabUpload\.lab-upload-probe-[0-9A-F]{8}\.hl7\.\d+$/.test(name) && name.startsWith(prefix));
  const found = ownFiles();
  // name matched the fixed pattern above and is joined to the resolved store root.
  for (const name of found) fs.unlinkSync(path.join(root, name)); // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal
  // A committed source requires an archive. Setup failure before any accepted
  // upload legitimately has none; still remove any owned partial archive.
  h.assert(!requireArchive || found.length > 0, `No archived LabUpload.lab-upload-probe-${stamp}.hl7.* file was found in LAB_UPLOAD_DOCUMENT_STORE`);
  h.assert(ownFiles().length === 0, 'The archived synthetic lab uploads were not all removed');
}

/*
 * The routing locks present before this check uploads anything: report ids, all positive. The
 * application also keeps ONE row that is no report, ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK
 * (Integer.MIN_VALUE), its clinic-wide coordination row; it exists from the first time the provider
 * linking rules are saved (provider-linking-rules does that) and stays. The snapshot leaves out
 * exactly that key, as lib/document-fixture-allocation.js does; any other key that is not a positive
 * id still fails the check.
 */
const INITIAL_ROUTING_LOCKS_QUERY = 'SELECT lab_no FROM providerLabRoutingLock'
  + ` WHERE BINARY CAST(lab_no AS CHAR) <> '${PROVIDER_LINKING_RULES_LOCK}' ORDER BY lab_no`;
function initialRoutingLocks(sql) {
  return sql.rows(INITIAL_ROUTING_LOCKS_QUERY).map(row => {
    h.assert(row.length === 1 && /^[1-9]\d*$/.test(row[0]), 'Invalid initial routing lock snapshot');
    return row[0];
  });
}

async function workflow(session, options = {}) {
  const { sql, patient, marker, cleanup, config } = session;
  // A native HL7 continuation returns before the separate legacy flat-CML path.
  // Its lifecycle must not depend on ON-only labReportInformation on BC.
  const includeLegacyCml = !options.afterInitial;
  const exclusiveLocks = process.env.EXCLUSIVE === '1' && process.env.CARLOS_DISPOSABLE_VM === 'true';
  const initialLocks = exclusiveLocks ? initialRoutingLocks(sql) : undefined;
  const stamp = crypto.randomBytes(4).toString('hex').toUpperCase();
  const accession = `LU${stamp}`;
  const flatAccession = `FL${stamp}`;
  const failureTrigger = `lab_upload_probe_${stamp}`;
  let triggerMayExist = false;
  const fileName = `lab-upload-probe-${stamp}.hl7`;
  // Optional native-version workflow owns only this accession and the same
  // durable upload cleanup. Ordinary upload/rollback checks keep their fixture.
  const content = Buffer.from(options.initialContent
    ? options.initialContent(accession, marker) : syntheticCmlLab(accession, marker), 'latin1');
  let proof = null;
  if (options.injectFailure) {
    if (!process.env.LAB_ROLLBACK_FAULT_ARTIFACT_DIR) throw new h.SkipCheck(
      'Set LAB_ROLLBACK_FAULT_ARTIFACT_DIR to a private directory for rollback fault evidence');
    h.assert(process.env.LAB_UPLOAD_DOCUMENT_STORE, 'Rollback fault requires actual installed document store');
    h.assert(serverLogFromEnvironment().configured, 'Rollback fault requires actual server-log proof');
    proof = createFaultReceipt(process.env.LAB_ROLLBACK_FAULT_ARTIFACT_DIR, {
      triggerName: failureTrigger, accession, payloadSha256: sha(content),
      testSourceSha256: sha(fs.readFileSync(__filename)),
      wrapperSourceSha256: sha(fs.readFileSync(path.join(__dirname, 'lab-upload-rollback-playwright-checks.js'))),
      helperSourceSha256: sha(fs.readFileSync(require.resolve('./lib/lab-rollback-fault-proof'))),
      handlerSourceSha256: sha(fs.readFileSync(path.resolve(__dirname, '../src/main/java/io/github/carlos_emr/carlos/lab/ca/all/upload/handlers/CMLHandler.java'))),
      logTimeZone: new Date().getTimezoneOffset() === 0 ? 'UTC' : 'UNVERIFIED',
    });
    cleanup(() => proof.close());
  }
  // The uploader records the saved file's name (LabUpload.<name>.<millis>), which carries the
  // run's random stamp, so the check finds its own fileUploadCheck row without hashing.
  const ownUpload = `filename LIKE ${h.sqlString(`%${fileName}%`)}`;
  const workDir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-lab-upload-'));
  cleanup(() => fs.rmSync(workDir, { recursive: true, force: true }));
  // fileName is built from a fixed prefix and random hex, never from input.
  const filePath = path.join(workDir, fileName); // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal
  h.assert(sql.value(`SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload}`) === '0',
    'A fileUploadCheck row already carries this run\'s stamp');

  h.assert(sql.value(`SELECT /* assert empty upload namespace */
    (SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)})
    + (SELECT COUNT(*) FROM hl7TextMessage WHERE FROM_BASE64(message) LIKE ${h.sqlString('%'+accession+'%')})
    + ${includeLegacyCml ? `(SELECT COUNT(*) FROM labPatientPhysicianInfo WHERE accession_num=${h.sqlString(flatAccession)})
    + (SELECT COUNT(*) FROM labReportInformation WHERE location_id=${h.sqlString(flatAccession)})` : '0'}`) === '0',
  'The generated upload namespace already belongs to another source');

  // Keep ownership after deleting measurementsExt: a later DELETE may fail or
  // lose its acknowledgement, and the lab_no discovery links will already be gone.
  const ownedMeasurements = new Set();
  let archivedUploadsRemoved = false;
  let storedLabObserved = false;
  cleanup(async () => {
    if (triggerMayExist) dropOwnedTrigger(sql, failureTrigger, accession);
    const flatLabs = includeLegacyCml ? sql.rows(`SELECT id FROM labPatientPhysicianInfo WHERE accession_num=${h.sqlString(flatAccession)}`)
      .map(([id]) => id).filter((id) => /^\d+$/.test(id)) : [];
    storedLabObserved ||= flatLabs.length > 0;
    if (flatLabs.length) {
      const ids = flatLabs.join(',');
      // Keep the accession-bearing rows until lock cleanup succeeds, so a failed
      // teardown can rediscover the same owned IDs on its next attempt.
      if (exclusiveLocks) {
        createRoutingLockFixture(query => sql.execute(query), query => sql.rows(query), flatLabs,
          {exclusive: true, initialLocks}).cleanup();
      }
      sql.execute(`DELETE FROM providerLabRouting WHERE lab_type='CML' AND lab_no IN (${ids});
        DELETE FROM patientLabRouting WHERE lab_type='CML' AND lab_no IN (${ids});
        DELETE FROM labTestResults WHERE labPatientPhysicianInfo_id IN (${ids});
        DELETE FROM labPatientPhysicianInfo WHERE id IN (${ids})`);
    }
    if (includeLegacyCml) sql.execute(`DELETE FROM labReportInformation WHERE location_id=${h.sqlString(flatAccession)}`);
    const labs = sql.rows(`SELECT lab_no FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)}
      UNION SELECT lab_id FROM hl7TextMessage WHERE FROM_BASE64(message) LIKE ${h.sqlString(`%${accession}%`)}`)
      .map(([labNo]) => labNo).filter((labNo) => /^\d+$/.test(labNo));
    storedLabObserved ||= labs.length > 0;
    if (labs.length) {
      const measurements = sql.rows(`SELECT measurement_id FROM measurementsExt
        WHERE keyval='lab_no' AND val IN (${labs.map((labNo) => h.sqlString(labNo)).join(',')})`)
        .map(([id]) => id).filter((id) => /^\d+$/.test(id));
      measurements.forEach(id => ownedMeasurements.add(id));
    }
    if (ownedMeasurements.size) {
      const ids = [...ownedMeasurements].join(',');
      sql.execute(`DELETE FROM measurementsExt WHERE measurement_id IN (${ids});
        DELETE FROM measurements WHERE id IN (${ids});
        DELETE FROM measurementsDeleted WHERE originalId IN (${ids}) AND demographicNo=${patient}`);
      h.assert(sql.value(`SELECT
        (SELECT COUNT(*) FROM measurementsExt WHERE measurement_id IN (${ids}))
        + (SELECT COUNT(*) FROM measurements WHERE id IN (${ids}))
        + (SELECT COUNT(*) FROM measurementsDeleted WHERE originalId IN (${ids}) AND demographicNo=${patient})`) === '0',
      'The synthetic lab measurements were not all removed');
    }
    if (labs.length) {
      const list = labs.join(',');
      // As with CML, lock failures must leave the source IDs available for retry.
      if (exclusiveLocks) {
        createRoutingLockFixture(query => sql.execute(query), query => sql.rows(query), labs,
          {exclusive: true, initialLocks}).cleanup();
      } else {
        sql.execute(`DELETE FROM providerLabRoutingLock WHERE lab_no IN (${list})`);
      }
      sql.execute(`DELETE FROM providerLabRouting WHERE lab_type='HL7' AND lab_no IN (${list});
        DELETE FROM patientLabRouting WHERE lab_type='HL7' AND lab_no IN (${list});
        DELETE FROM hl7TextInfo WHERE lab_no IN (${list});
        DELETE FROM hl7TextMessage WHERE lab_id IN (${list})`);
    }
    sql.execute(`DELETE FROM fileUploadCheck WHERE ${ownUpload}`);
    if (!archivedUploadsRemoved) {
      removeArchivedUploads(stamp, {requireArchive: storedLabObserved});
      // A later database verification can fail after file removal succeeded.
      // Keep the initial missing-archive guard, but do not demand deleted files on retry.
      archivedUploadsRemoved = Boolean(process.env.LAB_UPLOAD_DOCUMENT_STORE);
    }
    h.assert(sql.value(`SELECT
        (SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)})
      + (SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload})
      + (SELECT COUNT(*) FROM hl7TextMessage WHERE FROM_BASE64(message) LIKE ${h.sqlString(`%${accession}%`)})
      + ${includeLegacyCml ? `(SELECT COUNT(*) FROM labPatientPhysicianInfo WHERE accession_num=${h.sqlString(flatAccession)})
      + (SELECT COUNT(*) FROM labReportInformation WHERE location_id=${h.sqlString(flatAccession)})` : '0'}`) === '0',
    'The synthetic lab rows were not all removed');
    if (proof) proof.update({cleanupAcknowledged: true});
  });

  fs.writeFileSync(filePath, content);

  await session.step('rejected content stays retryable without a checksum', async () => {
    const invalid = Buffer.from(`SYNTHETIC INVALID LAB ${stamp}`);
    fs.writeFileSync(filePath, invalid);
    try {
      for (let attempt = 0; attempt < 2; attempt += 1) {
        const status = await uploadThroughPopup(session, filePath, fileName, null, 'invalid', invalid.toString('utf8'));
        h.assert(status === 'Invalid lab',
          `Invalid upload attempt ${attempt + 1} reported "${status}"`);
        h.assert(sql.value(`SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload}`) === '0',
          'Rejected content left a checksum that would block its retry');
        expectArchivedUploads(stamp, 0, `after rejected attempt ${attempt + 1}`);
      }
    } finally {
      fs.writeFileSync(filePath, content);
    }
  });

  if (options.injectFailure) {
    await session.step('database rejection rolls back the checksum and partial lab', async () => {
      // The trigger applies only to this run's synthetic accession. It rejects metadata after
      // the checksum and raw HL7 message have been inserted, exercising actual MariaDB rollback.
      h.assert(sql.value(`SELECT COUNT(*) FROM information_schema.TRIGGERS
        WHERE TRIGGER_SCHEMA=DATABASE() AND TRIGGER_NAME=${h.sqlString(failureTrigger)}`) === '0', 'Owned rollback trigger already exists');
      proof.update({triggerAbsentBeforeCreate: true});
      triggerMayExist = true;
      try {
        const {body, sql: triggerSql} = ownedTriggerStatements(failureTrigger, accession);
        proof.update({triggerSqlSha256: sha(triggerSql), expectedTriggerBodySha256: sha(normalize(body))});
        sql.execute(triggerSql);
        proof.update(observeOwnedTrigger(sql, failureTrigger, accession));
        const serverLog = serverLogFromEnvironment();
        const logMark = serverLog.mark();
        proof.update({logCursorBeforeFault: logMark?.cursor || null, logSource: serverLog.source});
        const status = await uploadThroughPopup(session, filePath, fileName, proof, 'fault');
        h.assert(['Invalid lab', 'Failed to upload HL7 lab'].includes(status),
          `Injected database failure reported "${status}"`);
        h.assert(sql.value(`SELECT
          (SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload})
          + (SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)})
          + (SELECT COUNT(*) FROM hl7TextMessage WHERE FROM_BASE64(message) LIKE ${h.sqlString(`%${accession}%`)})`) === '0',
        'A rejected lab left its checksum or partially stored rows behind');
        expectArchivedUploads(stamp, 0, 'after the rolled-back upload');
        proof.update({rollbackRows: 0, archivedCopiesAfterFailure: 0});
        // After the rollback, which matters more, so a log failure cannot mask it. #4436: the handler's
        // cleanup used to run in the session the rejected insert had poisoned, so Hibernate logged
        // HHH000099 and the database's own message never reached an ERROR line.
        await verifyStorageFailureLog({ reader: serverLog, mark: logMark,
          databaseMessage: 'Synthetic upload rollback probe', assert: h.assert });
      } finally {
        dropOwnedTrigger(sql, failureTrigger, accession);
        triggerMayExist = false;
        proof.update({triggerDropAcknowledged: true, triggerAbsentAfterDrop: true});
      }
    });
  }

  await session.step('first HL7 upload is filed', async () => {
    const status = await uploadThroughPopup(session, filePath, fileName, proof, 'retry');
    h.assert(status === 'Uploaded successfully', `First upload reported "${status}"`);
    await expectValue(sql, `SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)}`, '1',
      'The uploaded lab did not reach hl7TextInfo under its accession');
    await expectValue(sql, `SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload}`, '1',
      'The upload recorded no fileUploadCheck row for its content');
    const matched = sql.value(`SELECT COUNT(*) FROM patientLabRouting pl JOIN hl7TextInfo h
      ON h.lab_no=pl.lab_no AND pl.lab_type='HL7'
      WHERE h.accessionNum=${h.sqlString(accession)} AND pl.demographic_no=${patient}`);
    // PID carries the run patient's unique surname, DOB and sex, so matching is deterministic;
    // a lab that files but stays unmatched is a routing regression, not a pass.
    h.assert(matched === '1', `The uploaded lab was not routed to the run's patient (matched ${matched})`);
    expectArchivedUploads(stamp, 1, 'after the stored upload');
  });

  await session.step('the same file again is refused as already uploaded', async () => {
    const status = await uploadThroughPopup(session, filePath, fileName, proof, 'duplicate');
    h.assert(status === 'Already uploaded', `Duplicate upload reported "${status}"`);
    h.assert(sql.value(`SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)}`) === '1',
      'The duplicate upload filed a second copy of the lab');
    expectArchivedUploads(stamp, 1, 'after the duplicate upload');
  });

  if (options.afterInitial) {
    await options.afterInitial({accession, stamp, filePath, fileName, content});
    return;
  }

  await session.step('lab/CMLlabUpload answers a distinct XML outcome', async () => {
    const { inbox, popup } = await openUploader(session);
    try {
      const contextPath = contextPathOf(config.baseUrl);
      const denied = await postCml(popup, contextPath, content, fileName, `wrong-${stamp}`);
      h.assert(denied === 'accessDenied', `A wrong CML key answered "${denied}"`);
      const key = process.env.CML_UPLOAD_KEY || '';
      if (!key) {
        console.log('    SKIP uploadedPreviously half: CML_UPLOAD_KEY is not set');
        return;
      }
      // Only the already-stored valid HL7 file may hold a checksum under this run's filename.
      // Counting owned rows catches a recorded empty report without reimplementing hashing.
      const emptyReport = Buffer.from(`A^${stamp}^20260925^12:00^0^0^0^`);
      for (let attempt = 0; attempt < 2; attempt += 1) {
        const rejected = await postCml(popup, contextPath, emptyReport, fileName, key);
        h.assert(rejected === 'exception', `A CML report without patients answered "${rejected}"`);
        h.assert(sql.value(`SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload}`) === '1',
          'The empty CML report committed a checksum');
        expectArchivedUploads(stamp, 1, `after rejected CML report ${attempt + 1}`);
      }
      const duplicate = await postCml(popup, contextPath, content, fileName, key);
      h.assert(duplicate === 'uploadedPreviously',
        `An already-recorded file answered "${duplicate}" instead of uploadedPreviously`);
      h.assert(sql.value(`SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${h.sqlString(accession)}`) === '1',
        'The CML duplicate filed another copy of the lab');
      expectArchivedUploads(stamp, 1, 'after the CML duplicate');
      // Exercise the legacy parser's successful database path as well as its duplicate gate.
      const hin = `999${String(Number.parseInt(stamp, 16) % 10000000).padStart(7, '0')}`;
      sql.execute(`UPDATE demographic SET hin=${h.sqlString(hin)} WHERE demographic_no=${patient}`);
      const flatFile = Buffer.from(syntheticCmlFlatFile(flatAccession, marker, hin));
      const firstFlat = await postCml(popup, contextPath, flatFile, fileName, key);
      h.assert(firstFlat === 'uploaded', `A valid legacy CML report answered "${firstFlat}"`);
      h.assert(sql.value(`SELECT COUNT(*) FROM labTestResults r
        JOIN labPatientPhysicianInfo p ON p.id=r.labPatientPhysicianInfo_id
        JOIN patientLabRouting pl ON pl.lab_no=p.id AND pl.lab_type='CML'
        WHERE p.accession_num=${h.sqlString(flatAccession)} AND pl.demographic_no=${patient}`) === '1',
      'The legacy CML report did not store its result and route it to the synthetic patient');
      h.assert(await postCml(popup, contextPath, flatFile, fileName, key) === 'uploadedPreviously',
        'The legacy CML report was not recognized as a duplicate');
      h.assert(sql.value(`SELECT COUNT(*) FROM labPatientPhysicianInfo WHERE accession_num=${h.sqlString(flatAccession)}`) === '1',
        'The legacy CML duplicate created another patient report');
      expectArchivedUploads(stamp, 2, 'after the legacy CML report and its duplicate');
    } finally {
      await popup.close().catch(() => {});
      await inbox.close().catch(() => {});
    }
  });
}

if (require.main === module) runWorkflow('lab-upload', workflow);
module.exports = {
  workflow, syntheticCmlLab, syntheticCmlFlatFile, openUploader, uploadThroughPopup, removeArchivedUploads,
  INITIAL_ROUTING_LOCKS_QUERY, initialRoutingLocks,
};
