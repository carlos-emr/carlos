/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const {runWorkflow, expectValue} = require('./lib/workflow-session');
const {uploadThroughPopup} = require('./lab-upload-playwright-checks');
const {removeOwnedHl7Labs, removeArchiveFiles, archivesNamed} = require('./lab-forwarding-rules-playwright-checks');

async function workflow(s) {
  const {sql, patient, marker} = s;
  const q = h.sqlString;
  const stamp = crypto.randomBytes(4).toString('hex').toUpperCase();
  const accession = 'QAON' + stamp;
  const local = 'QL' + stamp;
  const unknown = 'QU' + stamp;
  const target = 'QT' + stamp;
  const loinc = 'X' + stamp;
  const hin = '98' + String(patient).padStart(8, '0');
  const name = 'qa-ontario-' + stamp + '.hl7';
  const xml = fs.readFileSync(path.join(__dirname, '../src/test/resources/labs/Excelleris-ON/synthetic-ontario.xml'), 'utf8')
    .replaceAll('FIXTURELABACCN', accession).replaceAll('FAKEONTARIO', marker).replaceAll('9999999998', hin)
    .replaceAll('QAONTLOCAL', local).replaceAll('QAONTUNKNOWN', unknown);
  const discipline = 'PROTEIN ELECTROPHORESIS/PROTEIN ELECTROPHORESIS/ACUTE HEPATITIS: '
    + 'BIOCHEMISTRY / '.repeat(19) + 'Anti-Phospholipid Antibody';
  const reports = () => sql.rows('SELECT lab_no FROM hl7TextInfo WHERE accessionNum=' + q(accession) + ' ORDER BY lab_no').flat();
  const receipt = 'SELECT COUNT(*) FROM fileUploadCheck WHERE filename LIKE ' + q('LabUpload.' + name + '.%');
  const localValue = 'SELECT m.dataField FROM measurements m WHERE m.demographicNo=' + patient + ' AND m.type=' + q(target);
  h.assert(hin.length === 10 && sql.value('SELECT COUNT(*) FROM demographic WHERE hin=' + q(hin)) === '0', 'Fixture HIN is in use');
  h.assert(reports().length === 0 && sql.value(receipt) === '0' && !archivesNamed(name).length
    && sql.value('SELECT COUNT(*) FROM measurementMap WHERE loinc_code=' + q(loinc)) === '0'
    && sql.value('SELECT COUNT(*) FROM measurementType WHERE type=' + q(target)) === '0', 'Ontario fixture identifiers are in use');
  // The 4548-4 -> A1C expectation below relies on the stock dictionary, not on this script: no
  // clinic ExcellerisON mapping for 4548-4, the canonical PATHL7 self-mapping, and one A1C
  // flowsheet destination. Fail here, naming the cause, rather than later as a filing regression.
  h.assert(sql.value("SELECT COUNT(*) FROM measurementMap WHERE lab_type='ExcellerisON' AND ident_code='4548-4'") === '0'
    && sql.value("SELECT COUNT(*) FROM measurementMap WHERE lab_type='PATHL7' AND ident_code='4548-4' AND loinc_code='4548-4'") === '1'
    && sql.rows("SELECT DISTINCT ident_code FROM measurementMap WHERE lab_type='FLOWSHEET' AND loinc_code='4548-4'").flat().join() === 'A1C'
    && sql.value("SELECT COUNT(*) FROM measurements WHERE demographicNo=" + patient + " AND type='A1C'") === '0',
  'The canonical 4548-4 -> A1C route is not the stock configuration, or the patient already has an A1C reading');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-ontario-'));
  const file = path.join(dir, name);
  s.cleanup(() => {
    fs.rmSync(dir, {recursive: true, force: true});
    const archived = sql.rows('SELECT originalId FROM measurementsDeleted WHERE demographicNo=' + patient).flat();
    if (archived.length) {
      h.assert(archived.every(id => /^[1-9]\d*$/.test(id)), 'Unexpected archived measurement ID');
      sql.execute('DELETE FROM measurementsExt WHERE measurement_id IN (' + archived.join(',') + ')');
    }
    removeOwnedHl7Labs(sql, reports());
    removeArchiveFiles(archivesNamed(name));
    sql.execute('DELETE FROM measurementsDeleted WHERE demographicNo=' + patient
      + '; DELETE FROM measurementMap WHERE loinc_code=' + q(loinc)
      + '; DELETE FROM measurementType WHERE type=' + q(target));
    h.assert(reports().length === 0 && sql.value(receipt) === '0', 'Ontario report or checksum survived cleanup');
  });
  sql.execute('UPDATE demographic SET hin=' + q(hin) + ' WHERE demographic_no=' + patient + ' AND last_name=' + q(marker));
  sql.execute('INSERT INTO measurementType (type,typeDisplayName,typeDescription,measuringInstruction,validation,createDate) VALUES ('
    + [target, 'QA Ontario', 'Synthetic result', 'QA method', '1'].map(q).join(',') + ',NOW())');
  sql.execute('INSERT INTO measurementMap (ident_code,loinc_code,name,lab_type) VALUES '
    + [[local,loinc,'Ontario local','ExcellerisON'],[target,loinc,'QA Ontario','FLOWSHEET']]
      .map(row => '(' + row.map(q).join(',') + ')').join(','));
  async function upload(content, expected, expectedReason) {
    fs.writeFileSync(file, content);
    const outcome = await uploadThroughPopup(s, file, name, null, null, null, {labType: 'ExcellerisON', expectedReason});
    h.assert(outcome === expected, 'Ontario upload returned ' + outcome + ', expected ' + expected);
  }

  await s.step('empty and partially valid envelopes reject visibly and roll back the receipt and rows', async () => {
    await upload('<HL7Messages/>', 'Invalid lab', 'Invalid ExcellerisON message envelope.');
    await upload(xml.replace('</HL7Messages>', '<Message> </Message></HL7Messages>'), 'Invalid lab',
      'ExcellerisON message 2 could not be imported.');
    h.assert(reports().length === 0 && sql.value(receipt) === '0', 'Rejected batch committed clinical rows or its receipt');
    h.assert(!archivesNamed(name).length, 'Rejected batch retained an archived file');
  });
  await s.step('upload, retry and read the complete Ontario result in the inbox and chart views', async () => {
    await upload(xml, 'Uploaded successfully');
    await upload(xml, 'Already uploaded');
    const ids = reports();
    h.assert(ids.length === 1 && sql.value(receipt) === '1', 'An exact retry produced a second receipt or report');
    if (process.env.LAB_UPLOAD_DOCUMENT_STORE) h.assert(archivesNamed(name).length === 1, 'An exact retry retained a second file');
    const id = ids[0];
    h.assert(sql.value('SELECT discipline FROM hl7TextInfo WHERE lab_no=' + id) === discipline, 'Stored discipline differs from the wire');
    await expectValue(sql, localValue, '7.4', 'Ontario local code did not file to its configured flowsheet target');
    await expectValue(sql, 'SELECT dataField FROM measurements WHERE demographicNo=' + patient + " AND type='A1C'", '5.7',
      'Canonical 4548-4 with an unspecified coding system did not reach the A1C flowsheet');
    const page = await s.context.newPage();
    try {
      for (const view of ['ViewLabDisplay', 'ViewLabDisplayAjax']) {
        await h.gotoApp(page, s.config.baseUrl, '/lab/CA/ALL/' + view + '?segmentID=' + id + '&providerNo=' + encodeURIComponent(s.provider));
        await h.assertNotErrorPage(page, view);
        const actual = await page.locator('[data-testid="lab-discipline"] span').first().innerText();
        h.assert(actual === discipline, view + ' shortened or changed the Ontario discipline');
      }
      const expectedPdf = Buffer.from(xml.match(/\^Base64\^([A-Za-z0-9+/=]+)/)[1], 'base64');
      const download = await page.request.get(h.appUrl(s.config.baseUrl,
        '/lab/DownloadEmbeddedDocumentFromLab?labNo=' + id + '&segment=2&group=0'));
      h.assert(download.status() === 200 && (download.headers()['content-type'] || '').startsWith('application/pdf')
        && (await download.body()).equals(expectedPdf), 'Ontario lab document download changed the embedded PDF');
      await h.gotoApp(page, s.config.baseUrl, '/encounter/oscarMeasurements/ViewAddMeasurementMap');
      await h.assertNotErrorPage(page, 'measurement mapping');
      const entry = page.locator('select[name="identifier"] option').filter({hasText: unknown});
      h.assert(await entry.count() === 1 && (await entry.getAttribute('value')) === unknown + ',ExcellerisON,Unmapped, Ontario',
        'Unmapped Ontario test did not retain its source, code and name');
    } finally {
      await page.close();
    }
  });
  await s.step('a correction is filed once and a repackaged original cannot undo it', async () => {
    // Only the ORC and OBR statuses become C. PID-8 (sex) also ends its line with F; changing it
    // would stop the correction matching the chart, and an unmatched report is never filed.
    const correction = xml.replace('|7.4|', '|8.1|').replace(/^((?:ORC|OBR)\|.*)\|F$/gm, '$1|C');
    h.assert(/^OBR\|1\|.*\|C$/m.test(correction) && /^PID\|.*\|F$/m.test(correction),
      'Correction fixture must change only the order statuses');
    await upload(correction, 'Uploaded successfully');
    await expectValue(sql, localValue, '8.1', 'Corrected Ontario value did not replace the original');
    await upload(xml.replace('<!-- Synthetic', '<!-- Repackaged synthetic'), 'Uploaded successfully');
    h.assert(reports().length === 3, 'Expected a source record for each distinct envelope delivery');
    h.assert(sql.value(localValue) === '8.1', 'Retransmitted original overwrote the correction');
    h.assert(sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=' + patient + ' AND type=' + q(target)) === '1',
      'Multiple active flowsheet values survived correction');
  });
}

module.exports = {workflow};
if (require.main === module) runWorkflow('lab-excelleris-ontario', workflow, {openMaster: false});
