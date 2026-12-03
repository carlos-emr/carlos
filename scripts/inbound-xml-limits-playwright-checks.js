#!/usr/bin/env node
/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/*
 * Browser check for issue #6494: on JDK 25 the XML parser refuses a document with more than
 * 100,000 escaped characters (&amp;, &lt;, &gt;, &quot;, &apos;) unless the caller sets its own
 * limits. Lab files whose messages travel as escaped text, HL7 v2 XML read by HAPI, and HRM
 * reports with long narratives reached that limit, so a deployed CARLOS refused real input. CARLOS
 * now sets explicit limits beside each of those parses (InboundXmlLimits, BoundedHl7XmlParser):
 * no cap on escaped characters, and the JDK's caps on nesting depth, attributes and name length.
 *
 * Steps, on a packaged install:
 *   1. An Excelleris ON batch of three synthetic messages, one carrying 120,000 escaped
 *      characters, is reported "Uploaded successfully" and every message is stored whole.
 *   2. A batch nested past depth 100 is not uploaded, stores no message, and the server log names
 *      jdk.xml.maxElementDepth and nothing from the batch.
 *   3. A PHS/STAR HL7 v2 XML message with 100,001 escaped characters is read (the upload reports
 *      success). It is an ADT^A01, which the PHS/STAR handler reads and does not store.
 *   4. A PHS/STAR message nested past depth 100 is refused and the log names the limit.
 *   5. An HRM report whose narrative has 150,000 escaped characters opens and shows its last line.
 *   6. An HRM report nested past depth 100 shows "HRM report not found", shows nothing of the
 *      report, and the log names the limit and nothing from the report.
 *
 * Without the fix, steps 1, 3 and 5 fail (the upload or the report is refused), and steps 2, 4 and
 * 6 fail on the log: it carried the parser's own message, quoting the archived file name, instead
 * of a line naming the limit.
 *
 * FIXTURE SAFETY: every lab message is synthetic, carries this run's FAKE- patient name and an
 * accession unique to the run. Cleanup removes, pass or fail, every hl7TextMessage, hl7TextInfo,
 * patientLabRouting, providerLabRouting, providerLabRoutingLock and measurement row of those
 * accessions, the fileUploadCheck rows and archived copies of this run's stamped uploads, and the
 * owned HRM reports (rows and files).
 *
 * Environment: the common contract in lib/playwright-harness.js, plus
 *   LAB_UPLOAD_JOURNAL_UNIT    systemd unit whose journal holds the server log (carlos-emr), or
 *   LAB_UPLOAD_SERVER_LOG      the server's log file; one is required (the refusals are proved there)
 *   LAB_UPLOAD_DOCUMENT_STORE  the server's DOCUMENT_DIR; enables removal of this run's archived uploads
 *   DOCUMENT_DIR               the installed document store, where the owned HRM reports are written
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { createOwnedHrmReport } = require('./lib/gap-records-hrm-fixture');
const { serverLogFromEnvironment } = require('./lib/server-log');

/** The JDK 25 default that CARLOS keeps: the deepest an element may be nested, the root being 1. */
const MAX_DEPTH = 100;
/** The JDK 25 default that CARLOS lifts for these parses: escaped characters per document. */
const JDK_ENTITY_DEFAULT = 100000;
const DEPTH_REFUSAL = 'the XML parser limit jdk.xml.maxElementDepth (100)';
const LONG_NOTE_PAIRS = 60000;

const escapeXml = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
const nested = (text, levels) => `${'<n>'.repeat(levels)}${text}${'</n>'.repeat(levels)}`;

/** Predefined references in `xml`: the count the JDK's entity size limit applies to. */
function escapedCharacters(xml) {
  return (xml.match(/&(amp|lt|gt|quot|apos);/g) || []).length;
}

/** The deepest element nesting in `xml`, the root being 1; a small scanner for generated markup only. */
function elementDepth(xml) {
  let depth = 0;
  let deepest = 0;
  for (const [, closing, , selfClosing] of xml.matchAll(/<(\/?)([A-Za-z_][\w.:-]*)[^>]*?(\/?)>/g)) {
    if (closing) depth -= 1;
    else if (!selfClosing) deepest = Math.max(deepest, (depth += 1));
  }
  return deepest;
}

/** One synthetic Excelleris ON ORU^R01 message for the run's FAKE- patient, segments separated by LF. */
function excellerisMessage({ accession, controlId, patientLast, note }) {
  return [
    `MSH|^~\\&|PATHL7|EXC-RV^LIFELABS ONTARIO|HTTPCLIENT|testusr1|20261203120000-0500||ORU^R01|${controlId}|D|2.3.1|||AL`,
    `PID|||||${patientLast}^Workflow^^^^^L||19800102|F|||||^H`,
    'PV1|1|OU',
    `ORC|RE||${accession}|${accession}`,
    `OBR|1|${accession}-1_TR11972-7|${accession}-1_TR11972-7|TR11972-7^Synthetic Culture|||20261203100000|||||||20261203110000||13131301^QA^LIFELABS||||||20261203120000||MICRO3|F|||13131301^QA^LIFELABS`,
    'OBX|1|ST|31208-2^Specimen Source||SYNTHETIC||||||F|||20261203120000-0500',
    `NTE|||${note}`,
  ].join('\n');
}

/**
 * An Excelleris ON batch: each message is escaped text in a <Message> element, the elements written
 * with nothing between them (the handler reads every child of the root as a message). The first
 * message is wrapped in `depthPadding` <n> elements when given.
 */
function excellerisBatch(messages, depthPadding = 0) {
  const body = messages.map((message, index) => {
    const text = escapeXml(message);
    return `<Message MsgID="${index + 1}">${index === 0 && depthPadding ? nested(text, depthPadding) : text}</Message>`;
  }).join('');
  return `<?xml version="1.0" encoding="UTF-8"?>\n<HL7Messages MessageFormat="" MessageCount="${messages.length}" Version="">${body}</HL7Messages>`;
}

/** The run's three messages: the first carries a long note of escaped characters between markers. */
function batchMessages(accessions, patientLast, stamp) {
  return accessions.map((accession, index) => excellerisMessage({
    accession,
    controlId: `PW6494${stamp}${index + 1}`,
    patientLast,
    note: index === 0
      ? `XML-LIMITS-HEAD ${'<>'.repeat(LONG_NOTE_PAIRS)} XML-LIMITS-TAIL`
      : 'SYNTHETIC XML LIMITS BROWSER CHECK - NOT A PATIENT RESULT',
  }));
}

/** A minimal HL7 v2 XML ADT^A01 whose family name (XPN.1) is `familyName`, markup included. */
function phsXml(familyName) {
  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<ADT_A01 xmlns="urn:hl7-org:v2xml">',
    '<MSH><MSH.1>|</MSH.1><MSH.2>^~\\&amp;</MSH.2>',
    '<MSH.3><HD.1>PW6494</HD.1></MSH.3><MSH.7><TS.1>20261203120000</TS.1></MSH.7>',
    '<MSH.9><CM_MSG.1>ADT</CM_MSG.1><CM_MSG.2>A01</CM_MSG.2></MSH.9>',
    '<MSH.10>PW6494</MSH.10><MSH.11><PT.1>P</PT.1></MSH.11><MSH.12>2.3</MSH.12></MSH>',
    '<EVN><EVN.1>A01</EVN.1></EVN>',
    `<PID><PID.1>1</PID.1><PID.5><XPN.1>${familyName}</XPN.1><XPN.2>FAKE-PW6494</XPN.2></PID.5></PID>`,
    '<PV1><PV1.1>1</PV1.1></PV1>',
    '</ADT_A01>',
    '',
  ].join('\n');
}

/** The run's synthetic inputs, built once so the unit test pins exactly what the browser uploads. */
function buildInputs({ stamp, digits, deepDigits, patientLast }) {
  const accessionsOf = (prefix) => [1, 2, 3].map((n) => `2026-${prefix}${String(n).padStart(2, '0')}`);
  const escapedAccessions = accessionsOf(digits);
  const deepAccessions = accessionsOf(deepDigits);
  // Root (1) and <Message> (2) come first; this padding puts the deepest element at depth 101.
  const deepPadding = MAX_DEPTH - 1;
  return {
    escapedAccessions,
    deepAccessions,
    escapedBatch: excellerisBatch(batchMessages(escapedAccessions, patientLast, stamp)),
    deepBatch: excellerisBatch(batchMessages(deepAccessions, patientLast, stamp).map((message, index) =>
      (index === 0 ? message.replace(/XML-LIMITS-HEAD .* XML-LIMITS-TAIL/, 'XML-LIMITS-DEEP') : message)), deepPadding),
    phsEscaped: phsXml('&amp;'.repeat(JDK_ENTITY_DEFAULT + 1)),
    phsDeep: phsXml(nested('FAKE-PW6494-DEEP', MAX_DEPTH)),
    hrmEscaped: `XML-LIMITS-HEAD ${'&amp;&lt;&gt;'.repeat(50000)} XML-LIMITS-TAIL`,
    hrmDeep: nested('XML-LIMITS-DEEP', MAX_DEPTH),
  };
}

/** Open the HL7 Lab Upload popup from the Inbox hub and upload one file as the given lab type. */
async function uploadAs(s, type, filePath, fileName) {
  const inbox = await s.context.newPage();
  await h.gotoApp(inbox, s.config.baseUrl, '/web/inboxhub/Inboxhub');
  await inbox.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  const link = inbox.locator('a[href*="ViewInsideLabUpload"]').first();
  await link.waitFor({ state: 'attached', timeout: 20000 });
  const popup = await s.popup(inbox, link, 'xml-limits-upload');
  try {
    await popup.locator('#uploadForm').waitFor({ state: 'visible', timeout: 20000 });
    await popup.locator('#importFiles').setInputFiles(filePath);
    // The popup does not list PHS; InsideLabUpload2Action accepts any registered handler name in
    // `type` (as lab-hapi-hl7-playwright-checks.js does), so offer the option in the page.
    await popup.locator('#type').evaluate((select, value) => {
      if (![...select.options].some((option) => option.value === value)) select.add(new Option(value, value));
    }, type);
    await popup.locator('#type').selectOption(type);
    const [response] = await Promise.all([
      popup.waitForResponse((r) => r.request().method() === 'POST'
        && new URL(r.url()).pathname.endsWith('/lab/CA/ALL/insideLabUpload'), { timeout: 120000 }),
      popup.locator('#uploadForm button[type="submit"]').click(),
    ]);
    h.assert(response.status() < 500, `the ${type} upload answered HTTP ${response.status()}`);
    await popup.waitForLoadState('domcontentloaded');
    const item = popup.locator('#file-list .file-item').filter({ hasText: fileName });
    await item.first().waitFor({ state: 'visible', timeout: 20000 });
    return (await item.first().locator('.upload-text').innerText()).trim();
  } finally {
    await popup.close().catch(() => {});
    await inbox.close().catch(() => {});
  }
}

/** What the server logged after `mark`, once `expected` appears (or the wait runs out). */
async function logAfter(reader, mark, expected) {
  const deadline = Date.now() + 15000;
  let text = reader.since(mark);
  while (!text.includes(expected) && Date.now() < deadline) {
    await new Promise((resolve) => setTimeout(resolve, 500));
    text = reader.since(mark);
  }
  return text;
}

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const stamp = crypto.randomBytes(4).toString('hex').toUpperCase();
  const inputs = buildInputs({
    stamp,
    digits: String(crypto.randomInt(1000000, 10000000)),
    deepDigits: String(crypto.randomInt(1000000, 10000000)),
    patientLast: marker,
  });
  const serverLog = serverLogFromEnvironment();
  const ownUpload = `filename LIKE ${h.sqlString(`%xml-limits-${stamp}-%`)}`;
  const accessionList = (accessions) => accessions.map((a) => h.sqlString(a)).join(',');
  const allAccessions = accessionList([...inputs.escapedAccessions, ...inputs.deepAccessions]);
  const workDir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-xml-limits-'));
  const hrmFixtures = [];

  s.cleanup(async () => {
    hrmFixtures.forEach((fixture) => fixture.remove());
    const labs = sql.rows(`SELECT lab_no FROM hl7TextInfo WHERE accessionNum IN (${allAccessions})`)
      .map(([labNo]) => labNo).filter((labNo) => /^\d+$/.test(labNo));
    if (labs.length) {
      const list = labs.join(',');
      const measurements = sql.rows(`SELECT measurement_id FROM measurementsExt WHERE keyval='lab_no'
        AND val IN (${labs.map((labNo) => h.sqlString(labNo)).join(',')})`)
        .map(([id]) => id).filter((id) => /^\d+$/.test(id));
      if (measurements.length) {
        const ids = measurements.join(',');
        sql.execute(`DELETE FROM measurementsExt WHERE measurement_id IN (${ids});
          DELETE FROM measurements WHERE id IN (${ids});
          DELETE FROM measurementsDeleted WHERE originalId IN (${ids}) AND demographicNo=${patient}`);
      }
      sql.execute(`DELETE FROM providerLabRoutingLock WHERE lab_no IN (${list});
        DELETE FROM providerLabRouting WHERE lab_type='HL7' AND lab_no IN (${list});
        DELETE FROM patientLabRouting WHERE lab_type='HL7' AND lab_no IN (${list});
        DELETE FROM hl7TextInfo WHERE lab_no IN (${list});
        DELETE FROM hl7TextMessage WHERE lab_id IN (${list})`);
    }
    sql.execute(`DELETE FROM fileUploadCheck WHERE ${ownUpload}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum IN (${allAccessions}))
      + (SELECT COUNT(*) FROM fileUploadCheck WHERE ${ownUpload})`) === '0', 'The synthetic lab rows were not all removed');
    const store = process.env.LAB_UPLOAD_DOCUMENT_STORE;
    if (store) {
      const root = fs.realpathSync(store);
      const own = () => fs.readdirSync(root)
        .filter((name) => /^LabUpload\.xml-limits-[0-9A-F]{8}-[a-z-]+\.xml\.\d+$/.test(name)
          && name.startsWith(`LabUpload.xml-limits-${stamp}-`));
      // name matched the fixed pattern above and is joined to the resolved store root.
      for (const name of own()) fs.unlinkSync(path.join(root, name)); // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal
      h.assert(own().length === 0, 'The archived uploads were not all removed');
    } else {
      console.warn(`    archived uploads retained: set LAB_UPLOAD_DOCUMENT_STORE to remove LabUpload.xml-limits-${stamp}-*`);
    }
    fs.rmSync(workDir, { recursive: true, force: true });
  });

  const writeUpload = (suffix, text) => {
    const fileName = `xml-limits-${stamp}-${suffix}.xml`;
    // fileName is a fixed prefix, random hex and a fixed suffix.
    const filePath = path.join(workDir, fileName); // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal
    fs.writeFileSync(filePath, text, 'utf8');
    return { fileName, filePath };
  };
  const storedCount = (accessions) => sql.value(`SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum IN (${accessionList(accessions)})`);

  await s.step('an Excelleris ON batch with more than 100,000 escaped characters is uploaded and stored whole', async () => {
    h.assert(storedCount([...inputs.escapedAccessions, ...inputs.deepAccessions]) === '0', 'This run\'s accessions already exist');
    const { fileName, filePath } = writeUpload('escaped', inputs.escapedBatch);
    const status = await uploadAs(s, 'ExcellerisON', filePath, fileName);
    h.assert(status === 'Uploaded successfully', `The batch was reported "${status}"`);
    const stored = sql.rows(`SELECT i.accessionNum, FROM_BASE64(m.message) LIKE '%XML-LIMITS-TAIL%',
        LENGTH(FROM_BASE64(m.message)) FROM hl7TextInfo i JOIN hl7TextMessage m ON m.lab_id=i.lab_no
      WHERE i.accessionNum IN (${accessionList(inputs.escapedAccessions)})`);
    h.assert(stored.length === inputs.escapedAccessions.length,
      `${stored.length} of the ${inputs.escapedAccessions.length} messages were stored`);
    const long = stored.find(([accession]) => accession === inputs.escapedAccessions[0]);
    h.assert(long && long[1] === '1' && Number(long[2]) > LONG_NOTE_PAIRS * 2,
      'The long message was not stored whole');
  });

  await s.step('an Excelleris ON batch nested past depth 100 stores nothing and the log names the limit, not the batch', async () => {
    const { fileName, filePath } = writeUpload('deep', inputs.deepBatch);
    const mark = serverLog.mark();
    const status = await uploadAs(s, 'ExcellerisON', filePath, fileName);
    h.assert(status !== 'Uploaded successfully', 'The nested batch was reported uploaded');
    h.assert(storedCount(inputs.deepAccessions) === '0', 'Part of the refused batch was stored');
    const expected = `Excelleris ON lab file refused: it exceeds ${DEPTH_REFUSAL}`;
    const logged = await logAfter(serverLog, mark, expected);
    h.assert(logged.includes(expected), `The server log (${serverLog.source}) does not name the limit`);
    h.assert(!logged.includes(marker) && !logged.includes(fileName), 'The server log quoted the batch or its file name');
  });

  await s.step('a PHS/STAR HL7 v2 XML message with more than 100,000 escaped characters is read', async () => {
    const { fileName, filePath } = writeUpload('phs-escaped', inputs.phsEscaped);
    const mark = serverLog.mark();
    const status = await uploadAs(s, 'PHS', filePath, fileName);
    h.assert(status === 'Uploaded successfully', `The PHS/STAR message was reported "${status}"`);
    h.assert(!serverLog.since(mark).includes('refused: it exceeds'), 'The PHS/STAR message was refused by a limit');
  });

  await s.step('a PHS/STAR HL7 v2 XML message nested past depth 100 is refused and the log names the limit', async () => {
    const { fileName, filePath } = writeUpload('phs-deep', inputs.phsDeep);
    const mark = serverLog.mark();
    const status = await uploadAs(s, 'PHS', filePath, fileName);
    h.assert(status !== 'Uploaded successfully', 'The nested PHS/STAR message was reported uploaded');
    const expected = `PHS/STAR message refused: it exceeds ${DEPTH_REFUSAL}`;
    const logged = await logAfter(serverLog, mark, expected);
    h.assert(logged.includes(expected), `The server log (${serverLog.source}) does not name the limit`);
    h.assert(!logged.includes('FAKE-PW6494'), 'The server log quoted the message');
  });

  const ownedReport = (suffix, text) => {
    const fixture = createOwnedHrmReport({ sql, marker, suffix, description: `${marker} ${suffix}`, reportText: text });
    hrmFixtures.push(fixture);
    const id = fixture.create();
    sql.execute(`INSERT INTO HRMDocumentToDemographic (demographicNo,hrmDocumentId,timeAssigned) VALUES (${patient},${h.sqlString(id)},NOW());
      INSERT INTO HRMDocumentToProvider (providerNo,hrmDocumentId,signedOff,viewed) VALUES (${h.sqlString(provider)},${h.sqlString(id)},0,0)`);
    return id;
  };
  const reportText = async (id) => {
    const page = await s.context.newPage();
    try {
      await h.gotoApp(page, s.config.baseUrl, `/hospitalReportManager/Display?id=${id}`);
      return await page.locator('body').innerText();
    } finally {
      await page.close().catch(() => {});
    }
  };

  await s.step('an HRM report with 150,000 escaped characters in its narrative opens whole', async () => {
    const text = await reportText(ownedReport('escaped', inputs.hrmEscaped));
    h.assert(!text.includes('HRM report not found'), 'The report was not read');
    h.assert(text.includes('XML-LIMITS-HEAD') && text.includes('XML-LIMITS-TAIL'), 'The narrative was not shown whole');
    h.assert(text.includes('&<>&<>'), 'The escaped characters were not shown as text');
  });

  await s.step('an HRM report nested past depth 100 shows "HRM report not found" and the log names the limit', async () => {
    const mark = serverLog.mark();
    const text = await reportText(ownedReport('deep', inputs.hrmDeep));
    h.assert(text.includes('HRM report not found'), 'The nested report was not refused');
    h.assert(!text.includes('XML-LIMITS-DEEP'), 'Part of the refused report was shown');
    const expected = `HRM report refused: it exceeds ${DEPTH_REFUSAL}`;
    const logged = await logAfter(serverLog, mark, expected);
    h.assert(logged.includes(expected), `The server log (${serverLog.source}) does not name the limit`);
    h.assert(!logged.includes(marker) && !logged.includes('XML-LIMITS-DEEP'), 'The server log quoted the report');
  });
}

async function preflightConfig() {
  if (!serverLogFromEnvironment().configured) {
    throw new h.SkipCheck('Set LAB_UPLOAD_JOURNAL_UNIT or LAB_UPLOAD_SERVER_LOG: the refusals are proved in the server log');
  }
  // The same store lib/gap-records-hrm-fixture.js writes the owned HRM reports to.
  if (!process.env.DOCUMENT_DIR && !process.env.RX_FAX_DOCUMENT_DIR) {
    throw new h.SkipCheck('Set DOCUMENT_DIR to the installed document store');
  }
}

if (require.main === module) runWorkflow('inbound-xml-limits', workflow, { openMaster: false, preflightConfig });
module.exports = {
  workflow, buildInputs, excellerisMessage, excellerisBatch, phsXml, escapedCharacters, elementDepth,
  MAX_DEPTH, JDK_ENTITY_DEFAULT,
};
