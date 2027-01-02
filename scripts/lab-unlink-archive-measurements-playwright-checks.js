#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Lab patient unlink archives linked chart measurements and requires POST (#6352 / #6214).
 *
 * Seeds an owned HL7 lab report linked to our synthetic patient along with a measurement
 * linked via `measurementsExt (keyval='lab_no')`:
 * 1. `GET /lab/CA/ALL/UnlinkDemographic?labNo=...` is refused HTTP 405 without touching routing or measurements.
 * 2. Opening `/lab/CA/ALL/ViewLabDisplay` and clicking the Unlink button posts `/lab/CA/ALL/UnlinkDemographic`
 *    returning `archivedMeasurementCount: 1`.
 * 3. The measurement moves out of `measurements` into `measurementsDeleted` (with `originalId` preserved),
 *    `patientLabRouting.demographic_no` resets to `0`, and the reloaded lab viewer displays the archive notice.
 */
const h = require('./lib/playwright-harness');
const { urlFor } = require('./lib/authz-read-probe');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const accession = `UNL${marker.slice(-10).toUpperCase()}`;
  let uploadId;
  let labNo;
  let measId;

  s.cleanup(() => {
    if (measId) {
      sql.execute('DELETE FROM measurementsExt WHERE measurement_id=?', [measId]);
      sql.execute('DELETE FROM measurementsDeleted WHERE originalId=? OR demographicNo=?', [measId, Number(patient)]);
      sql.execute('DELETE FROM measurements WHERE id=? AND demographicNo=?', [measId, Number(patient)]);
    }
    if (labNo) {
      sql.execute("DELETE FROM providerLabRouting WHERE lab_type='HL7' AND lab_no=?", [labNo]);
      sql.execute(
        "DELETE FROM providerLabRoutingLock WHERE lab_no=? AND NOT EXISTS (SELECT 1 FROM providerLabRouting other WHERE other.lab_no=providerLabRoutingLock.lab_no AND other.lab_type<>'HL7')",
        [labNo],
      );
      sql.execute("DELETE FROM patientLabRouting WHERE lab_type='HL7' AND lab_no=?", [labNo]);
      sql.execute('DELETE FROM labMeasurementFilingQueue WHERE lab_no=?', [labNo]);
      sql.execute('DELETE FROM hl7TextInfo WHERE lab_no=? AND accessionNum=?', [labNo, accession]);
      sql.execute('DELETE FROM hl7TextMessage WHERE lab_id=?', [labNo]);
      sql.execute('DELETE FROM log WHERE demographic_no=?', [Number(patient)]);
    }
    if (uploadId) {
      sql.execute('DELETE FROM fileUploadCheck WHERE id=? AND filename=?', [uploadId, `${marker}.hl7`]);
    }
    const remaining = sql.value(
      'SELECT '
      + (measId ? `(SELECT COUNT(*) FROM measurements WHERE id=${measId})+(SELECT COUNT(*) FROM measurementsExt WHERE measurement_id=${measId})+(SELECT COUNT(*) FROM measurementsDeleted WHERE originalId=${measId})+` : '')
      + (labNo ? `(SELECT COUNT(*) FROM hl7TextInfo WHERE lab_no=${labNo})+(SELECT COUNT(*) FROM hl7TextMessage WHERE lab_id=${labNo})+(SELECT COUNT(*) FROM patientLabRouting WHERE lab_no=${labNo} AND lab_type='HL7')+(SELECT COUNT(*) FROM providerLabRouting WHERE lab_no=${labNo} AND lab_type='HL7')+(SELECT COUNT(*) FROM labMeasurementFilingQueue WHERE lab_no=${labNo})+` : '')
      + (uploadId ? `(SELECT COUNT(*) FROM fileUploadCheck WHERE id=${uploadId})` : '0'),
    );
    h.assert(remaining === '0', `Owned lab unlink fixture rows remain (${remaining})`);
  });

  // Minimal valid HL7 ORU^R01 (MDS/CML/GDML style) base64-encoded message for labDisplay.jsp.
  const rawHl7 = [
    `MSH|^~\\&|LAB|SYNTH|CARLOS|CLINIC|20261115100000||ORU^R01|${accession}|P|2.3`,
    `PID|1||9999999999||${marker}^Workflow||19800102|F`,
    `OBR|1|${accession}|${accession}|GLU^Glucose|||20261115093000|||||||||||||||20261115100000|||F`,
    'OBX|1|NM|GLU^Glucose||5.4|mmol/L|3.6-6.0|N|||F',
  ].join('\r');
  const encodedHl7 = Buffer.from(rawHl7, 'utf8').toString('base64');

  uploadId = Number(sql.insertId(
    'INSERT INTO fileUploadCheck (provider_no,filename,md5sum,date_time) VALUES (?,?,?,NOW())',
    [provider, `${marker}.hl7`, accession],
  ));
  labNo = Number(sql.insertId(
    "INSERT INTO hl7TextMessage (fileUploadCheck_id,message,type,serviceName,created) VALUES (?,?,'GDML','SYNTH',NOW())",
    [uploadId, encodedHl7],
  ));
  sql.execute(
    `INSERT INTO hl7TextInfo (lab_no,sex,health_no,result_status,final_result_count,obr_date,priority,
      requesting_client,discipline,last_name,first_name,report_status,accessionNum,filler_order_num,sending_facility,label)
      VALUES (?,'F','','',1,'2026-11-15 09:30:00','R','Dr Synthetic','CHEM',?,'Workflow','F',?,?,'SYNTH',?)`,
    [labNo, marker, accession, accession, marker],
  );
  sql.execute(
    "INSERT INTO patientLabRouting (demographic_no,lab_no,lab_type,created) VALUES (?,?,'HL7',NOW())",
    [Number(patient), labNo],
  );
  sql.execute(
    "INSERT INTO providerLabRouting (provider_no,lab_no,status,comment,timestamp,lab_type) VALUES (?,?,'N','',NOW(),'HL7')",
    [provider, labNo],
  );
  measId = Number(sql.insertId(
    `INSERT INTO measurements (type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
      VALUES ('BG',?,?,'5.4','mmol/L',?,NOW(),NOW())`,
    [Number(patient), provider, marker],
  ));
  sql.execute(
    "INSERT INTO measurementsExt (measurement_id,keyval,val) VALUES (?,'lab_no',?)",
    [measId, String(labNo)],
  );

  const page = await s.context.newPage();
  h.wireStrictPage(page, 'lab-unlink-archive-measurements', s.recorder);

  try {
    await s.step('GET UnlinkDemographic is refused 405 without unlinking or archiving measurements', async () => {
      const resp = await s.context.request.get(
        urlFor(s.config, `/lab/CA/ALL/UnlinkDemographic?labNo=${labNo}&reason=Wrong+patient`),
        { maxRedirects: 0 },
      );
      try {
        h.assert(resp.status() === 405,
          `GET /lab/CA/ALL/UnlinkDemographic returned HTTP ${resp.status()} instead of 405`);
      } finally {
        await resp.dispose();
      }
      h.assert(sql.value("SELECT demographic_no FROM patientLabRouting WHERE lab_no=? AND lab_type='HL7'", [labNo]) === String(patient),
        'GET UnlinkDemographic mutated patientLabRouting');
      h.assert(sql.value('SELECT COUNT(*) FROM measurements WHERE id=?', [measId]) === '1',
        'GET UnlinkDemographic removed the linked measurement');
    });

    await s.step('clicking Unlink in labDisplay archives linked measurement and displays archive notice', async () => {
      const displayUrl = urlFor(s.config,
        `/lab/CA/ALL/ViewLabDisplay?segmentID=${labNo}&providerNo=${provider}&searchProviderNo=${provider}&status=N`);
      const resp = await page.goto(displayUrl, { waitUntil: 'domcontentloaded' });
      h.assert(resp.status() === 200, `ViewLabDisplay returned HTTP ${resp.status()}`);
      await h.assertNotErrorPage(page, 'ViewLabDisplay before unlink');

      const unlinkBtn = page.locator('[data-on-click="lab.unlink"], input[onclick*="unlinkDemographic"]').first();
      await unlinkBtn.waitFor({ state: 'visible' });

      // labDisplay reloads immediately after fetch resolves, which drops the pre-reload XHR body from
      // Chromium's network buffer; route.fetch captures status and JSON body before fulfilling.
      let unlinkResult = null;
      const captureRoute = async route => {
        if (route.request().method() !== 'POST') {
          await route.continue();
          return;
        }
        const upstream = await route.fetch();
        const text = await upstream.text();
        unlinkResult = { status: upstream.status(), text };
        await route.fulfill({ response: upstream, body: text });
      };
      await page.route('**/lab/CA/ALL/UnlinkDemographic*', captureRoute);
      try {
        await h.withExpectedDialogs(page, async () => {
          const reloadPromise = page.waitForNavigation({ waitUntil: 'domcontentloaded', timeout: 20000 });
          await Promise.all([
            reloadPromise,
            unlinkBtn.click(),
          ]);
        }, { promptText: 'Wrong patient chart' });
      } finally {
        await page.unroute('**/lab/CA/ALL/UnlinkDemographic*', captureRoute);
      }

      h.assert(unlinkResult && unlinkResult.status === 200,
        `POST UnlinkDemographic failed: ${JSON.stringify(unlinkResult)}`);
      const payload = JSON.parse(unlinkResult.text);
      h.assert(payload.success === true, `UnlinkDemographic JSON did not report success: ${JSON.stringify(payload)}`);
      h.assert(payload.archivedMeasurementCount === 1,
        `Expected archivedMeasurementCount=1, got ${JSON.stringify(payload)}`);
      await h.assertNotErrorPage(page, 'ViewLabDisplay after unlink reload');

      await expectValue(sql, 'SELECT COUNT(*) FROM measurements WHERE id=?', '0',
        'Linked measurement was not removed from measurements table', [measId]);
      await expectValue(sql, 'SELECT COUNT(*) FROM measurementsDeleted WHERE originalId=? AND demographicNo=?', '1',
        'Linked measurement was not archived in measurementsDeleted with originalId', [measId, Number(patient)]);
      await expectValue(sql, "SELECT demographic_no FROM patientLabRouting WHERE lab_no=? AND lab_type='HL7'", '0',
        'patientLabRouting was not cleared to demographic_no=0', [labNo]);

      const alert = page.locator('[data-carlos-lab-unlink-notice="1"]').first();
      await alert.waitFor({ state: 'visible', timeout: 10000 });
      const alertText = await alert.innerText();
      h.assert(
        /\barchived\b/i.test(alertText)
          && /\b(readings?|measurements?)\b/i.test(alertText)
          && /(?:(?:readings?|measurements?)\s+archived:\s*1\b|\b1\s+(?:reading|measurement)\b)/i.test(alertText),
        `Reloaded labDisplay alert did not report exactly 1 archived reading/measurement: "${alertText}"`,
      );
    });
  } finally {
    await page.close();
  }
}

if (require.main === module) {
  runWorkflow('lab-unlink-archive-measurements', workflow, { openPatient: true, openMaster: false });
}
module.exports = { workflow };
