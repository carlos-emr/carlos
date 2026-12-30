#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Usage Report, the practice-profile report (gap-records, Reports §3.6 report-usage).
 * User path: Schedule ▸ Administration ▸ Reports ▸ Usage Report (admin/ViewUsageReport, loaded into the
 * admin shell's #dynamic-content) ▸ pick a provider, Start / End Date ▸ Run Report.
 * Asserts, for an owned provider whose roster is six active patients (ages 5 M, 30 F, 30 M, 50 F, 70 M,
 * 90 F) plus one inactive patient: the form refuses an empty date range client-side; Practice Size counts
 * the active roster only; the age-group rows carry the share of the roster and each group's male / female
 * share (and "---" for an empty group); Scheduled Appts, Encounter Note and Rx counts equal the rows
 * dated inside the typed range (2024-05-01 .. 2024-05-31); the last steps assert that the End Date is
 * inclusive (an appointment and an encounter note dated on it are counted) and that percentages read as
 * clean numbers (issue #4176; both hold on 2026.08 now). The Billing figure counts Ontario invoices: on an Ontario
 * schema it reads 0 for the idle provider, on any other (BC) it reads "n/a", where the report used to answer HTTP 500.
 * The final comparison adds one HL7 lab and one non-lab document in separate months (#7766).
 * Fixtures: an idle demo provider (no patients or activity of any kind, else SKIP), six active + one inactive patient (marker surname), appointments, encounter
 * notes and prescriptions with the marker; all deleted in cleanup and checked gone. Counts are scoped to the
 * owned provider, so nothing global is asserted.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 20000;

/** The Ontario bill header table. Only an Ontario schema has it (migration/on/V1.0.1__on_schema.sql). */
const ONTARIO_BILL_HEADER = 'billing_on_cheader1';

/**
 * What is wrong with the counts table's Billing cell, or null. The figure counts the Ontario bill header, so on a
 * schema that has it the idle provider reads 0; elsewhere the report shows it as not available ("n/a",
 * admin.UsageReport.billingNotAvailable) instead of failing on the missing table with HTTP 500.
 */
function billingCellProblem(text, ontarioBills) {
  const shown = String(text == null ? '' : text).trim();
  if (ontarioBills) return shown === '0' ? null : `Billing reads ${shown} for a provider with no invoices`;
  return shown === 'n/a' ? null : `Billing reads "${shown}" on a schema without Ontario invoices instead of "n/a" (not available)`;
}

/** Whether the installed schema has `table`. */
function hasTable(sql, table) {
  return sql.value(`SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=${h.sqlString(table)}`) === '1';
}

/**
 * An active demo provider with no patients, appointments, notes or prescriptions at all. The provider
 * dropdown comes from a 5-minute cache of active providers, so a provider row inserted by SQL would not be
 * offered; an idle demo provider is, and holds nothing but this run's marker rows while the check runs.
 * "No invoices" is asked of the Ontario bill header, the table the report's Billing figure is counted from,
 * and only where the schema has it: naming it on a BC schema made this query, not the report, fail.
 */
function idleProviderNo(sql) {
  const noInvoices = hasTable(sql, ONTARIO_BILL_HEADER)
    ? `AND NOT EXISTS (SELECT 1 FROM ${ONTARIO_BILL_HEADER} b WHERE b.provider_no=p.provider_no)` : '';
  const free = sql.rows(`SELECT p.provider_no FROM provider p WHERE p.status='1' AND p.provider_no NOT LIKE '-%'
    AND p.provider_no REGEXP '^[0-9]{1,2}$'
    AND NOT EXISTS (SELECT 1 FROM demographic d WHERE d.provider_no=p.provider_no)
    AND NOT EXISTS (SELECT 1 FROM appointment a WHERE a.provider_no=p.provider_no)
    AND NOT EXISTS (SELECT 1 FROM casemgmt_note n WHERE n.provider_no=p.provider_no)
    AND NOT EXISTS (SELECT 1 FROM drugs x WHERE x.provider_no=p.provider_no)
    ${noInvoices}
    AND NOT EXISTS (SELECT 1 FROM providerLabRouting r WHERE r.provider_no=p.provider_no)
    ORDER BY CAST(p.provider_no AS UNSIGNED) DESC LIMIT 1`);
  if (!free.length) throw new h.SkipCheck('no idle demo provider is available for the usage-report roster');
  return free[0][0];
}

/**
 * An electronic result received in May and a non-lab document received in June (#7766).
 * Seed their own message, metadata and patient links so a report joining to the source
 * records can distinguish both. No files are opened or created by this aggregate report.
 */
function seedUsageInbox(s, prov, patient) {
  const { sql, marker } = s;
  const may = '2024-05-15 12:00:00';
  const june = '2024-06-15 12:00:00';
  const message = Buffer.from([
    `MSH|^~\\&|PATHL7|CW|CARLOS|TEST|20240515120000||ORU^R01|${marker}|P|2.3`,
    `PID|||||${marker}^Usage0||20200101|M`,
    `OBR|1||${marker}|CHEM^Chemistry|||20240515120000`,
    'OBX|1|NM|2345-7^Glucose Random||5.2|mmol/L|3.3-7.7|N|||F|||20240515120000',
  ].join('\r')).toString('base64');
  const filename = marker + '.pdf';
  // The roster patient was created by this workflow. Count its link rows independently
  // of the source records so a dangling link still fails cleanup.
  const owned = () => sql.value(`SELECT
    (SELECT COUNT(*) FROM providerLabRouting WHERE provider_no=? AND comment=?)
    + (SELECT COUNT(*) FROM hl7TextMessage WHERE message=?)
    + (SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=?)
    + (SELECT COUNT(*) FROM document WHERE docfilename=?)
    + (SELECT COUNT(*) FROM patientLabRouting WHERE demographic_no=?)
    + (SELECT COUNT(*) FROM ctl_document WHERE module='demographic' AND module_id=?)`,
  [prov, marker, message, marker, filename, patient, patient]);
  h.assert(owned() === '0', 'Usage Report inbox fixture already exists');
  const lab = 'SELECT lab_id FROM hl7TextMessage WHERE message=?';
  const doc = 'SELECT document_no FROM document WHERE docfilename=? AND docdesc=?';
  const statement = (query, ...parameters) => ({ query, parameters });
  s.cleanup(() => {
    sql.transaction([
      statement('DELETE FROM providerLabRouting WHERE provider_no=? AND comment=?', prov, marker),
      statement(`DELETE FROM patientLabRouting WHERE demographic_no=? AND
        ((lab_type='HL7' AND lab_no IN (${lab})) OR (lab_type='DOC' AND lab_no IN (${doc})))`,
        patient, message, filename, marker),
      statement(`DELETE FROM ctl_document WHERE module='demographic' AND module_id=? AND document_no IN (${doc})`,
        patient, filename, marker),
      statement('DELETE FROM hl7TextInfo WHERE accessionNum=? AND label=?', marker, marker),
      statement('DELETE FROM hl7TextMessage WHERE message=?', message),
      statement('DELETE FROM document WHERE docfilename=? AND docdesc=?', filename, marker),
    ]);
    h.assert(owned() === '0', 'Usage Report inbox fixtures were not removed');
  });
  sql.transaction([
    statement(`INSERT INTO hl7TextMessage (fileUploadCheck_id,message,type,serviceName,created)
      VALUES (0,?,'PATHL7','UsageReport',?)`, message, may),
    statement('SET @usageLab=LAST_INSERT_ID()'),
    statement(`INSERT INTO hl7TextInfo (lab_no,sex,result_status,final_result_count,obr_date,priority,
      discipline,last_name,first_name,report_status,accessionNum,label)
      VALUES (@usageLab,'M','A',1,?,'R','CHEM',?,'Usage0','F',?,?)`, may, marker, marker, marker),
    statement(`INSERT INTO document (doctype,docdesc,docfilename,doccreator,responsible,status,contenttype,
      public1,number_of_pages,restrictToProgram,observationdate,updatedatetime,contentdatetime)
      VALUES ('others',?,?,?,?,'A','application/pdf',0,1,0,DATE(?),?,?)`, marker, filename, prov, prov, june, june, june),
    statement('SET @usageDoc=LAST_INSERT_ID()'),
    statement(`INSERT INTO ctl_document (module,module_id,document_no,status)
      VALUES ('demographic',?,@usageDoc,'A')`, patient),
    statement(`INSERT INTO patientLabRouting (demographic_no,lab_no,lab_type,created)
      VALUES (?,@usageLab,'HL7',?),(?,@usageDoc,'DOC',?)`, patient, may, patient, june),
    statement(`INSERT INTO providerLabRouting (provider_no,lab_no,status,comment,timestamp,lab_type)
      VALUES (?,@usageLab,'N',?,?,'HL7'),(?,@usageDoc,'N',?,?,'DOC')`, prov, marker, may, prov, marker, june),
  ]);
  const routes = sql.rows(`SELECT lab_type, DATE(timestamp) FROM providerLabRouting
    WHERE provider_no=? ORDER BY timestamp`, [prov]);
  h.assert(owned() === '8' && routes.length === 2 && routes[0].join() === 'HL7,2024-05-15' && routes[1].join() === 'DOC,2024-06-15',
    'Usage Report needs one owned May lab and one June document with their patient and provider links');
}

async function workflow(s) {
  const { sql, marker, context, recorder } = s;
  let rosterPatient;
  const q = h.sqlString;
  const prov = idleProviderNo(sql);
  const today = new Date();
  // Date of birth `years` ago, a month before today's day so the age is unambiguous at any time of year.
  const dob = years => {
    const d = new Date(today.getFullYear() - years - 1, today.getMonth(), 15);
    return [String(d.getFullYear()), String(d.getMonth() + 1).padStart(2, '0'), '15'];
  };
  const roster = [[5, 'M'], [30, 'F'], [30, 'M'], [50, 'F'], [70, 'M'], [90, 'F']];
  s.cleanup(() => {
    sql.execute(`DELETE FROM drugs WHERE provider_no=${q(prov)} AND special=${q(marker)}`);
    sql.execute(`DELETE FROM casemgmt_note WHERE provider_no=${q(prov)} AND uuid LIKE ${q(marker + '%')}`);
    sql.execute(`DELETE FROM appointment WHERE provider_no=${q(prov)} AND name=${q(marker)}`);
    sql.execute(`DELETE FROM demographic WHERE provider_no=${q(prov)} AND last_name=${q(marker)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM drugs WHERE provider_no=${q(prov)})
      +(SELECT COUNT(*) FROM casemgmt_note WHERE provider_no=${q(prov)})
      +(SELECT COUNT(*) FROM appointment WHERE provider_no=${q(prov)})
      +(SELECT COUNT(*) FROM demographic WHERE provider_no=${q(prov)})`) === '0', 'Usage report fixtures were not removed');
  });

  await s.step('fixtures: an idle demo provider given a six-patient active roster, one inactive patient and dated activity', async () => {
    const people = [...roster.map(([age, sex]) => [age, sex, 'AC']), [40, 'F', 'IN']];
    const ids = people.map(([age, sex, status], index) => {
      const [y, m, d] = dob(age);
      return sql.value(`INSERT INTO demographic (last_name, first_name, year_of_birth, month_of_birth, date_of_birth, sex,
        patient_status, provider_no, hc_type, province, roster_status, lastUpdateDate)
        VALUES (${q(marker)}, ${q('Usage' + index)}, ${q(y)}, ${q(m)}, ${q(d)}, ${q(sex)}, ${q(status)}, ${q(prov)},
        'ON', 'ON', 'NR', NOW()); SELECT LAST_INSERT_ID()`);
    });
    rosterPatient = ids[0];
    const appt = (date, label) => sql.execute(`INSERT INTO appointment (provider_no, appointment_date, start_time, end_time, name,
      demographic_no, status, creator, lastUpdateUser) VALUES (${q(prov)}, ${q(date)}, '09:00:00', '09:15:00', ${q(marker)},
      ${ids[0]}, 't', ${q(s.provider)}, ${q(s.provider)})`);
    appt('2024-05-10'); appt('2024-05-20'); appt('2024-05-31'); appt('2024-06-01'); appt('2024-04-30');
    const note = (when, key) => sql.execute(`INSERT INTO casemgmt_note (note, history, uuid, provider_no, observation_date, update_date,
      demographic_no, signed, archived, program_no) VALUES ('Usage fixture note', 'Usage fixture note', ${q(marker + key)}, ${q(prov)},
      ${q(when)}, ${q(when)}, ${ids[0]}, 1, 0, '10000')`);
    note('2024-05-15 09:00:00', 'a'); note('2024-05-31 10:00:00', 'b'); note('2024-06-01 00:00:00', 'c'); note('2024-05-31 23:59:59', 'd');
    const rx = (date, demo) => sql.execute(`INSERT INTO drugs (provider_no, demographic_no, written_date, rx_date, end_date, special, position,
      lastUpdateDate, dispenseInternal, archived) VALUES (${q(prov)}, ${demo}, ${q(date)}, ${q(date)}, ${q(date)}, ${q(marker)}, 1, NOW(), 0, 0)`);
    rx('2024-05-12', ids[0]); rx('2024-05-13', ids[0]); rx('2024-05-14', ids[1]); rx('2024-07-01', ids[2]);
    h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE provider_no=${q(prov)}`) === '7', 'Roster fixtures not created');
  });

  let panel;
  await s.step('Administration ▸ Reports ▸ Usage Report opens the form and refuses an empty date range', async () => {
    const { page: admin } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel, #admin2').first(),
      { context, recorder, label: 'usage-administration', timeout: TIMEOUT });
    await admin.locator('#adminNav').waitFor();
    const link = admin.locator('#adminNav a[href$="/admin/ViewUsageReport"]').first();
    await revealAuditLink(admin, link, TIMEOUT);
    panel = await ui.clickInjectsPanel(admin, link, { marker: '#usageForm' });
    await panel.locator('select[name="providerNo"]').selectOption(prov);
    await panel.locator('button[type="submit"]').click();
    await admin.waitForTimeout(500);
    h.assert(await panel.locator('#usageForm label.error, #usageForm .error').count() > 0
      && await panel.locator('legend').count() === 0, 'An empty date range was not refused by the form');
    s.admin = admin;
  });

  async function runReport(start, end) {
    const admin = s.admin;
    const type = async (id, value) => {
      const box = panel.locator(id); await box.click(); await box.press('Control+a'); await box.pressSequentially(value); await box.press('Tab');
    };
    await type('#startDate', start);
    await type('#endDate', end);
    const provider = panel.locator('select[name="providerNo"]');
    await provider.selectOption(prov);
    const previous = await panel.locator('#usageForm').elementHandle();
    await panel.locator('button[type="submit"]').click();
    // The old legend also exists on subsequent runs. Wait for the panel to be replaced.
    await admin.waitForFunction(form => !form.isConnected, previous, { timeout: TIMEOUT });
    await panel.locator('legend').first().waitFor({ timeout: TIMEOUT });
    h.assert(await provider.inputValue() === prov && await panel.locator('#startDate').inputValue() === start
      && await panel.locator('#endDate').inputValue() === end, 'The report changed its provider or dates');
    const table = panel.locator('table.tooltips');
    h.assert((await table.locator('thead th').nth(7).innerText()).trim() === 'Labs', 'Missing Labs column');
    return (await table.locator('tbody tr td').allInnerTexts()).map(text => text.trim());
  }

  let numbers;
  await s.step('Run Report shows the roster size, age/sex shares and the counts for the typed range', async () => {
    const admin = s.admin;
    const cells = await runReport('2024-05-01', '2024-05-31');
    const size = (await admin.locator('#dynamic-content dl dd .badge').first().innerText()).trim();
    h.assert(size === '6', `Practice Size reads ${size} instead of the six active patients`);
    const rows = await admin.locator('#dynamic-content table').first().locator('tbody tr').evaluateAll(trs =>
      trs.map(tr => [...tr.querySelectorAll('td')].map(td => td.textContent.trim())));
    h.assert(rows.length === 5, 'The age/sex table does not have its five age groups');
    const counts = cells.map(Number);
    numbers = { rows, counts, cells };
    // Share of the six-patient roster, within 0.01 (exact: 16.67 / 33.33 / 16.67 / 16.67 / 16.67).
    const expected = [[1 / 6, 1, 0], [2 / 6, 0.5, 0.5], [1 / 6, 0, 1], [1 / 6, 1, 0], [1 / 6, 0, 1]];
    rows.forEach((row, index) => {
      expected[index].forEach((share, column) => {
        // parses a percentage as a number for an assertion; not HTML escaping.
        // nosemgrep: javascript.lang.security.audit.incomplete-sanitization.incomplete-sanitization
        const shown = Number(row[column + 1].replace('%', ''));
        h.assert(Math.abs(shown - share * 100) < 0.01, `Age group ${row[0]} column ${column + 1} shows ${row[column + 1]}, not ${(share * 100).toFixed(2)}%`);
      });
    });
  });

  await s.step('Encounter Note and Rx counts equal the rows dated inside the range', async () => {
    const { counts, cells } = numbers;
    // encounter notes 2024-05-15 (+ the 05-31 10:00 one, asserted in the End Date step), distinct patients with Rx = 2.
    h.assert(counts[5] === 2, `Rx New/Renewals reads ${counts[5]} instead of the two patients prescribed to in the range`);
    const billing = billingCellProblem(cells[1], hasTable(sql, ONTARIO_BILL_HEADER));
    h.assert(!billing, billing);
  });

  await s.step('the End Date is inclusive and percentages read as clean numbers', async () => {
    const { counts, rows } = numbers;
    const problems = [];
    if (counts[0] !== 3) problems.push(`Scheduled Appts counts ${counts[0]} not 3 (the 2024-05-31 appointment is dropped)`);
    if (counts[2] !== 3) problems.push(`Encounter Note counts ${counts[2]} not 3 (the full end date must be included and next-day midnight excluded)`);
    const dirty = rows.flatMap(row => row.slice(1)).filter(cell => !/^(---|\d+(\.\d{1,2})?%)$/.test(cell));
    if (dirty.length) problems.push(`percentages carry float noise (${dirty.slice(0, 2).join(', ')})`);
    h.assert(problems.length === 0, `Usage Report: ${problems.join('; ')}`);
  });

  let mayLabs, juneLabs;
  await s.step('rerun the report for the same provider with a May HL7 result and a June document', async () => {
    h.assert(numbers.cells.length === 8 && numbers.cells[7] === '0', 'The idle provider already has Labs');
    seedUsageInbox(s, prov, rosterPatient);
    mayLabs = (await runReport('2024-05-01', '2024-05-31'))[7];
    juneLabs = (await runReport('2024-06-01', '2024-06-30'))[7];
    // Only the exact all-routes result may reach the known-failure step.
    h.assert((mayLabs === '1' && juneLabs === '0') || (mayLabs === '2' && juneLabs === '2'),
      `Unexpected Labs counts for May and June: ${mayLabs}, ${juneLabs}`);
  });
  await s.step('Labs counts only electronic labs received inside the selected dates', async () => {
    h.assert(mayLabs === '1' && juneLabs === '0', `Labs reads ${mayLabs} in May and ${juneLabs} in June, expected 1 and 0`);
  });
}

module.exports = { workflow, idleProviderNo, billingCellProblem };
if (require.main === module) runWorkflow('gap-records-usage-report', workflow, { openPatient: true, openMaster: false });
