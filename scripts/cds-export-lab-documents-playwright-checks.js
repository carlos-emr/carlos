#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Exercise the CDS chart export from an owned synthetic patient with a mixed
 * PATHL7 lab, a note and an appointment. A managed password delivery, JDK and
 * installed zip4j are required. Set CDS_EXPORT_ZIP4J to override the jar path.
 * The browser downloads the encrypted archive and retrieves its password
 * separately. Only the encrypted Playwright download uses a temporary file.
 */

const path = require('node:path');
const zlib = require('node:zlib');
const { randomBytes, randomUUID } = require('node:crypto');
const { execFileSync } = require('node:child_process');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

// Same shape as src/test/java/.../lab/ca/all/parsers/PathL7EmbeddedDocumentMessage.java.
const PDF = Buffer.from('%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n', 'ascii');
const LONG_TEXT_RESULT = `ABCDEFGHIJ${'KLMNOPQRST'.repeat(14)}`;
const CONTROL_TEXT_RESULT = 'Hemolysed\u000Bsample';

function buildMessage(accession, marker, includeMalformedEd = false) {
  return [
    'MSH|^~\\&|PATHL7|CARLOSTEST|HTTPCLIENT|carlos|20260901101500||ORU^R01|PW3946MSG|P|2.3|||ER|AL',
    `PID||9999999999|3946||${marker}^WORKFLOW||19800102|F`,
    `ORC|RE||${accession}|||||||||TESTLAB^CARLOS^TEST LAB`,
    `OBR|1||${accession}|CHEM^Chemistry|RT|20260901100000|20260901100000|||||||20260901100000||`
      + 'TESTLAB^CARLOS^TEST LAB||||||20260901100000||CHEM1|F',
    'OBX|1|NM|GLU^Glucose Random||5.2|mmol/L|3.3-7.7|N|||F|||20260901100000',
    `OBX|2|FT|NOTE^Interpretation||${LONG_TEXT_RESULT}||||||F|||20260901100000`,
    `OBX|3|ST|SPEC^Specimen Quality||${CONTROL_TEXT_RESULT}||||||F|||20260901100000`,
    `OBR|2||${accession}|PDF^Pathology Report|RT|20260901100000|20260901100000|||||||20260901100000||`
      + 'TESTLAB^CARLOS^TEST LAB||||||20260901100000||PATH|F',
    ...(includeMalformedEd ? ['OBX|1|ED|MISSING^Unavailable report||||||||F|||20260901100000',
      'NTE|1||Document pending'] : []),
    `OBX|${includeMalformedEd ? 2 : 1}|ED|PDF^Pathology Report||^TEXT^PDF^Base64^${PDF.toString('base64')}||||||F|||20260901100000`,
  ].join('\r') + '\r';
}

/**
 * Minimal reader for the export's zip (stored or deflated entries, no zip64).
 * Walks the central directory rather than the local headers, which is where a
 * writer that streams sizes (data descriptors) records them.
 */
function readZip(buffer) {
  const eocd = buffer.lastIndexOf(Buffer.from([0x50, 0x4b, 0x05, 0x06]));
  h.assert(eocd >= 0, 'the export download is not a zip file');
  const count = buffer.readUInt16LE(eocd + 10);
  let offset = buffer.readUInt32LE(eocd + 16);
  const entries = new Map();
  for (let i = 0; i < count; i++) {
    h.assert(buffer.readUInt32LE(offset) === 0x02014b50, 'the export zip has a corrupt central directory');
    const method = buffer.readUInt16LE(offset + 10);
    const compressedSize = buffer.readUInt32LE(offset + 20);
    const nameLength = buffer.readUInt16LE(offset + 28);
    const extraLength = buffer.readUInt16LE(offset + 30);
    const commentLength = buffer.readUInt16LE(offset + 32);
    const localOffset = buffer.readUInt32LE(offset + 42);
    const name = buffer.toString('utf8', offset + 46, offset + 46 + nameLength);
    const dataStart = localOffset + 30 + buffer.readUInt16LE(localOffset + 26) + buffer.readUInt16LE(localOffset + 28);
    const data = buffer.subarray(dataStart, dataStart + compressedSize);
    h.assert(method === 0 || method === 8, `export zip entry uses unsupported compression method ${method}`);
    entries.set(name, method === 8 ? zlib.inflateRawSync(data) : Buffer.from(data));
    offset += 46 + nameLength + extraLength + commentLength;
  }
  return entries;
}

/** Every element named `name` (any namespace prefix), as its inner text. */
function elements(xml, name) {
  // A fixed pattern extracts names; the caller's name is only an equality comparison.
  const pattern = /<((?:[\w.-]+:)?([\w.-]+))(?:\s[^>]*)?>([\s\S]*?)<\/\1>/g;
  const found = [];
  for (const match of xml.matchAll(pattern)) {
    if (match[2] === name) found.push(match[3]);
    else found.push(...elements(match[3], name));
  }
  return found;
}

function firstText(xml, name) {
  const [value] = elements(xml, name);
  return value === undefined ? undefined : value.trim();
}

/** XML 1.0 Char production; anything else makes the file unparseable. */
function invalidXmlCharacters(text) {
  return [...text].filter((ch) => {
    const cp = ch.codePointAt(0);
    return !(cp === 0x9 || cp === 0xA || cp === 0xD || (cp >= 0x20 && cp <= 0xD7FF)
      || (cp >= 0xE000 && cp <= 0xFFFD) || (cp >= 0x10000 && cp <= 0x10FFFF));
  });
}

/**
 * The #3946 contract for one exported patient file. Pure, so the node unit test
 * can pin it against hand-built XML without a deployment.
 */
function assertLabExport(xml, { accession, pdf = PDF, emptyDocument = false, chart }) {
  h.assert(invalidXmlCharacters(xml).length === 0, 'the exported XML contains characters XML 1.0 forbids');

  const labs = elements(xml, 'LaboratoryResults').filter(block => block.includes(accession));
  h.assert(labs.length === 3, `expected the lab's 3 discrete results as LaboratoryResults, found ${labs.length}`);
  const pdfBase64 = pdf.toString('base64');
  h.assert(labs.every(block => !block.includes(pdfBase64)), 'the embedded PDF was exported as a lab result value');
  const result = (code) => {
    const block = labs.find(candidate => firstText(candidate, 'LabTestCode') === code);
    h.assert(block, 'A required discrete result is missing from the export');
    return block;
  };
  const note = firstText(result('NOTE'), 'Value');
  const specimen = firstText(result('SPEC'), 'Value');
  if (chart) {
    h.assert(firstText(result('GLU'), 'Value') === '5.2', 'The numeric result changed');
    h.assert(!note && firstText(result('NOTE'), 'TestResultsInformationReportedByTheLab')?.includes(LONG_TEXT_RESULT),
      'The full long result must travel with the laboratory information');
    h.assert(specimen === 'Hemolysed\uFFFDsample', 'A forbidden XML character was not marked as replaced');
  } else {
    // Keep checking the inline report examples used by the historical #3946 regression tests.
    h.assert(note === LONG_TEXT_RESULT.slice(0, 120),
      'a long base64-alphabet result was exported with ' + (note?.length || 0) + ' characters, expected 120');
    h.assert(specimen === 'Hemolysedsample',
      'a result containing a vertical tab was not exported with the character removed');
  }
  const reports = elements(xml, 'Reports').filter(block => chart
    ? firstText(block, 'Notes')?.includes('Accession number: ' + accession)
    : firstText(block, 'MessageUniqueID') === accession);
  h.assert(reports.length === (emptyDocument ? 2 : 1),
    emptyDocument ? `expected the unavailable report and later PDF, found ${reports.length}`
      : `expected the embedded PDF as exactly one Reports entry, found ${reports.length}`);
  const report = emptyDocument ? reports.find(block => firstText(block, 'Format') === 'Binary') : reports[0];
  h.assert(report, 'the valid PDF after the unavailable document was not exported');
  if (emptyDocument) {
    const unavailable = reports.find(block => firstText(block, 'Format') === 'Text');
    h.assert(unavailable && firstText(unavailable, 'Class') === 'Lab Report', 'unavailable report metadata is missing');
    h.assert(firstText(unavailable, 'FileExtensionAndVersion') === (chart ? 'txt' : '.txt'), 'unavailable report is not a text fallback');
    h.assert((firstText(unavailable, 'Notes') || '').includes('Document pending'), 'unavailable report notes were lost');
    h.assert(!firstText(unavailable, 'TextContent'), 'an unavailable report acquired an invented value');
  }
  h.assert(firstText(report, 'Class') === 'Lab Report', 'the embedded document is not classed as a Lab Report');
  h.assert(firstText(report, 'Format') === 'Binary', 'the embedded document is not exported as Binary');
  h.assert(firstText(report, 'FileExtensionAndVersion') === (chart ? 'pdf' : '.pdf'), 'The PDF extension is missing');
  if (chart) {
    const file = firstText(report, 'FilePath');
    h.assert(file && /^Reports\/[a-f0-9]{64}\.pdf$/.test(file)
      && chart.entries.get(path.posix.join(chart.directory, file))?.equals(pdf),
    'The referenced report does not carry the embedded PDF bytes');
  } else {
    const media = firstText(report, 'Media');
    h.assert(media && Buffer.from(media.replace(/\s+/g, ''), 'base64').equals(pdf),
      'the exported report does not carry the embedded PDF bytes');
  }
  h.assert(elements(report, 'ReportReviewed').length === 1, "the lab's acknowledgement was not carried to the report");
  return { labs: labs.length, reports: reports.length };
}

// The encrypted attachment can be delivered to the opener or its named window.
async function downloadDelivery(page) {
  const context = page.context();
  let timer, onDownload;
  const pending = new Promise((resolve, reject) => {
    onDownload = resolve;
    timer = setTimeout(() => reject(new Error('The CDS package was not downloaded')), 60000);
  });
  const observe = popup => popup.once('download', onDownload);
  context.on('page', observe);
  observe(page);
  try {
    const [download] = await Promise.all([pending, page.locator('#downloadExport').click()]);
    return download;
  } finally {
    clearTimeout(timer);
    context.off('page', observe);
    for (const tab of context.pages()) tab.off('download', onDownload);
  }
}

function readDelivery(file, password) {
  const library = process.env.CDS_EXPORT_ZIP4J || '/usr/share/carlos-emr/webapp/carlos/WEB-INF/lib/zip4j-2.12.0.jar';
  const reader = path.join(__dirname, 'lib/ReadCdsExport.java');
  const schema = path.join(__dirname, '../src/main/resources/cds-import/schema/EMR_Data_Migration_Schema.xsd');
  try {
    const bytes = execFileSync('java', ['-cp', library, reader, file, schema],
      { input: password, stdio: ['pipe', 'pipe', 'pipe'], timeout: 60000, maxBuffer: 256 * 1024 * 1024 });
    return readZip(bytes);
  } catch {
    // Validation messages may quote patient data. Do not forward the subprocess output.
    throw new Error('The JDK and zip4j reader could not authenticate the package or validate its XML');
  } finally {
    password.fill(0);
  }
}

/** Enable password delivery in an empty disposable clinic through the same settings page as an administrator. */
async function initializeChartFixture(s) {
  h.assert(process.env.CARLOS_DISPOSABLE_VM === 'true' && process.env.EXCLUSIVE === '1'
    && s.config.baseUrl.href === 'https://127.0.0.1/carlos',
  'Automatic CDS setup requires the exclusive disposable package validation container');
  const settings = await s.context.newPage();
  try {
    const result = await h.gotoApp(settings, s.config.baseUrl, '/form/cdsExportSettings');
    h.assert(result.status() === 200, 'The administrator could not open managed chart settings');
    const form = settings.locator('form[action$="/form/cdsExportSettings"]');
    const enabled = form.locator('input[name=enabled]');
    if (await enabled.isChecked()) return;
    const fields = {
      namespace: 'urn:synthetic:clinic', clinic: 'Synthetic clinic', contact: 'Test operator',
      audit: 'Contact the test operator separately.', recipient: 'Test recipient',
    };
    for (const key of [...Object.keys(fields), 'certificate']) {
      h.assert(await form.locator('#' + key).inputValue() === '', 'Refusing to replace existing chart settings');
    }
    h.assert(!await form.locator('input[name=allowUnprotected]').isChecked(),
      'Refusing to enable unprotected chart delivery');
    await enabled.check();
    for (const [key, text] of Object.entries(fields)) await form.locator('#' + key).fill(text);
    await settings.waitForFunction(() => document.querySelector('input[name="CSRF-TOKEN"]')?.value);
    const [save] = await Promise.all([
      settings.waitForResponse(r => r.url().endsWith('/form/cdsExportSettings') && r.request().method() === 'POST'),
      form.locator('button[type=submit]').click(),
    ]);
    h.assert(save.status() === 302, 'The managed chart fixture could not be saved');
    await settings.waitForURL(h.appUrl(s.config.baseUrl, '/form/cdsExport'));
    await s.master.reload({ waitUntil: 'domcontentloaded' });
  } finally {
    await settings.close();
  }
}

async function downloadChart(s, sections) {
  if (process.env.CDS_EXPORT_INITIALIZE_FIXTURE === 'true') {
    await s.step('Enable password delivery for the disposable test clinic', () => initializeChartFixture(s));
  }
  let page;
  await s.step('The chart opens CDS export for the owned patient', async () => {
    page = await s.popup(s.master,
      s.master.locator('input[type="button"][data-url*="/form/cdsExport#patient="]').first(), 'cds-export');
    await page.waitForFunction(() => document.querySelector('input[name="CSRF-TOKEN"]')?.value);
    h.assert(await page.locator('#selection').inputValue() === 'SELECTED_PATIENTS'
      && await page.locator('#patientNos').inputValue() === s.patient,
    'The CDS page did not preselect the owned chart');
    h.assert(await page.locator('#providerNo').inputValue() === String(s.provider)
      && await page.locator('#recipientId').inputValue() === 'clinic-password',
    'This check requires the signed-in provider and the managed password delivery profile');
  });

  await s.step('The operator submits the selected sections and the worker completes one chart', async () => {
    const wanted = new Set(['Demographics', ...sections]);
    for (const box of await page.locator('.export-category').all()) {
      const selected = wanted.delete(await box.inputValue());
      if (selected !== await box.isChecked()) await box.setChecked(selected);
    }
    h.assert(wanted.size === 0, 'The CDS page is missing a required category');
    const [submission] = await Promise.all([
      page.waitForResponse(response => response.url().endsWith('/form/cdsExportSubmit')
        && response.request().method() === 'POST'),
      page.locator('#submitExport').click(),
    ]);
    h.assert(submission.status() === 202, 'The chart export was not accepted');
    await page.locator('#downloadExport:enabled').waitFor({ timeout: 180000 });
    const id = await page.locator('#runId').inputValue();
    const statusUrl = new URL('cdsExportStatus?apiVersion=2&runId=' + encodeURIComponent(id), page.url());
    const response = await page.context().request.get(statusUrl.href);
    h.assert(response.ok(), 'The chart export status is unavailable');
    const { job } = await response.json();
    h.assert(job.id === id && job.complete && job.artifactAvailable && job.passwordAvailable
      && job.totalPatients === 1 && job.processedPatients === 1 && job.blockedPatients === 0,
    'The CDS job did not deliver exactly one chart');
  });

  let chart;
  await s.step('The password-protected download holds one schema-valid patient file', async () => {
    const download = await downloadDelivery(page);
    try {
      const [response] = await Promise.all([
        page.context().waitForEvent('response', {
          predicate: r => r.url().endsWith('/form/cdsExportDownload') && r.request().method() === 'POST',
          timeout: 60000,
        }),
        page.locator('#revealPassword').click({ timeout: 60000 }),
      ]);
      h.assert(response.status() === 200 && response.headers()['cache-control'] === 'no-store',
        'The separately requested password was unavailable or cacheable');
      const entries = readDelivery(await download.path(), await response.body());
      const names = [...entries.keys()].filter(name => name.endsWith('.xml'));
      h.assert(names.length === 1, 'Expected exactly one chart XML file');
      const xml = entries.get(names[0]).toString('utf8');
      h.assert(elements(xml, 'PatientRecord').length === 1 && elements(xml, 'Demographics')[0]?.includes(s.marker),
        'The chart does not identify the owned patient');
      chart = { entries, xml, directory: path.posix.dirname(names[0]) };
    } finally {
      await download.delete();
    }
  });
  await page.close();
  return chart;
}

function seedLab(s) {
  const accession = `PW3946-${randomBytes(6).toString('hex')}`;
  const message = Buffer.from(buildMessage(accession, s.marker, true), 'utf8').toString('base64');
  const labNo = s.sql.value(`INSERT INTO hl7TextMessage (fileUploadCheck_id, message, type, serviceName, created)
    VALUES (0, ${h.sqlString(message)}, 'PATHL7', 'PLAYWRIGHT-3946', NOW()); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(labNo), 'the synthetic HL7 lab was not created');
  s.cleanup(() => {
    s.sql.execute(`DELETE FROM providerLabRouting WHERE lab_no=${labNo} AND lab_type='HL7';
      DELETE FROM patientLabRouting WHERE lab_no=${labNo} AND lab_type='HL7';
      DELETE FROM hl7TextInfo WHERE lab_no=${labNo};
      DELETE FROM hl7TextMessage WHERE lab_id=${labNo} AND serviceName='PLAYWRIGHT-3946'`);
    h.assert(s.sql.value(`SELECT (SELECT COUNT(*) FROM hl7TextMessage WHERE lab_id=${labNo})
      + (SELECT COUNT(*) FROM hl7TextInfo WHERE lab_no=${labNo})
      + (SELECT COUNT(*) FROM patientLabRouting WHERE lab_no=${labNo} AND lab_type='HL7')
      + (SELECT COUNT(*) FROM providerLabRouting WHERE lab_no=${labNo} AND lab_type='HL7')`) === '0',
    'the synthetic lab rows were not removed');
  });
  s.sql.execute(`INSERT INTO hl7TextInfo (lab_no, sex, result_status, final_result_count, obr_date, priority,
      discipline, last_name, first_name, report_status, accessionNum)
    VALUES (${labNo}, 'F', '', 3, '2026-09-01 10:00:00', 'R', 'CHEM/PATH', ${h.sqlString(s.marker)}, 'Workflow', 'F',
      ${h.sqlString(accession)});
    INSERT INTO patientLabRouting (demographic_no, lab_no, lab_type, created)
    VALUES (${s.patient}, ${labNo}, 'HL7', NOW());
    INSERT INTO providerLabRouting (provider_no, lab_no, status, comment, timestamp, lab_type)
    VALUES (${h.sqlString(s.provider)}, ${labNo}, 'A', '', NOW(), 'HL7')`);
  return { accession, labNo };
}

function seedSurroundingSections(s) {
  const marker = h.sqlString(s.marker);
  // Register before either insert, so a partial fixture still has an ownership-scoped cleanup.
  s.cleanup(() => {
    s.sql.execute(`DELETE FROM casemgmt_note WHERE demographic_no=${s.patient} AND note=${marker};
      DELETE FROM appointment WHERE demographic_no=${s.patient} AND name=${marker}`);
    h.assert(s.sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${s.patient} AND note=${marker})
      + (SELECT COUNT(*) FROM appointment WHERE demographic_no=${s.patient} AND name=${marker})`) === '0',
    'Owned export note/appointment fixtures were not removed');
  });
  s.sql.execute(`INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,demographic_no,
      notes,reason,location,resources,type,style,billing,status,createdatetime,creator)
    VALUES (${h.sqlString(s.provider)},CURDATE(),'10:00:00','10:15:00',${marker},${s.patient},
      '','','','','','','','t',NOW(),${h.sqlString(s.config.testUser)});
    INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,history,uuid,locked,archived)
    VALUES (NOW(),NOW(),${s.patient},${h.sqlString(s.provider)},${marker},'',${h.sqlString(randomUUID())},'0',0)`);
}

async function workflow(s) {
  const { accession } = seedLab(s);
  seedSurroundingSections(s);
  const chart = await downloadChart(s, ['LaboratoryResults', 'Reports', 'Appointments', 'ClinicalNotes', 'NewCategory']);
  const { xml } = chart;
  await s.step('Lab results preserve long text, pending document metadata and the exact PDF', async () => {
    assertLabExport(xml, { accession, emptyDocument: true, chart });
    h.assert(elements(xml, 'Appointments').length === 1, 'Owned appointment is missing from the complete export');
    h.assert(elements(xml, 'ClinicalNotes').length === 1, 'Owned clinical note is missing from the complete export');
    h.assert(firstText(xml, 'MyClinicalNotesContent') === s.marker, 'Exported clinical note changed');
  });
}

if (require.main === module) runWorkflow('cds-export-lab-documents', workflow);
module.exports = {
  workflow, downloadChart, buildMessage, readZip, elements, assertLabExport, invalidXmlCharacters, PDF, LONG_TEXT_RESULT,
};
