#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Print through the installed chart dialog and inspect the downloaded PDF.
// SQL fixtures are synthetic, owned by this run, and removed even on failure.
// The last step signs in a throwaway login whose role holds the seeded doctor role's rights except _lab, _rx,
// _prevention and _allergy: its print dialog offers none of those sections, and both chart prints refuse each
// with 403 while still printing the chart's notes.
const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const print = require('./lib/gap-clinical-print');
const x = require('./lib/export-content-helpers');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { probe, forbiddenByApp, signIn } = require('./lib/authz-read-probe');
const { failureMark } = require('./lib/concurrency-support');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');
const q = h.sqlString;
// The print sections a reader needs a chart panel's object for (CaseManagementPrint.unreadablePrintedSection):
// the dialog's icon, the encounter form's flag and the REST print option of each.
const SECTIONS = Object.freeze([
  { label: 'Medications', object: '_rx', icon: 'imgPrintRx', flag: 'printRx', option: 'rx' },
  { label: 'Labs', object: '_lab', icon: 'imgPrintLabs', flag: 'printLabs', option: 'labs' },
  { label: 'Preventions', object: '_prevention', icon: 'imgPrintPreventions', flag: 'printPreventions', option: 'preventions' },
  { label: 'Allergies', object: '_allergy', icon: 'imgPrintAllergies', flag: 'printAllergies', option: 'allergies' },
]);

function message(marker, accession, stamp, token) {
  return [
    `MSH|^~\\&|PATHL7|CW|CARLOS|TEST|${stamp}||ORU^R01|${token}|P|2.3|||ER|AL`,
    `PID||9999999999|9999999999||${marker}^Workflow||19800102|F`,
    `ORC|RE||${accession}|||||||||99999^FAKE-ORDERING^DOC`,
    `OBR|1||${accession}|CHEM^Chemistry||${stamp}|${stamp}|||||||${stamp}||99999^FAKE-ORDERING^DOC||||||${stamp}||CHEM4|F|||99999^FAKE-ORDERING^DOC`,
    `OBX|1|ST|XXX-0001^Synthetic range test||${token}||||||F|||${stamp}`,
  ].join('\r');
}

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  const scratch = print.scratchDir();
  const owned = [];
  const fixture = authzReadFixture({ sql, marker, provider, testUser: s.config.testUser });
  // Registered first so it runs last: notes the restricted login's chart may file go with the patient's notes below.
  s.cleanup(() => fixture.cleanup());
  s.cleanup(() => fs.rmSync(scratch, { recursive: true, force: true }));
  s.cleanup(() => {
    const notes = `SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`;
    sql.execute(`DELETE FROM casemgmt_issue_notes WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note_ext WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note_link WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}`) === '0', 'Owned notes remain');
    sql.execute(`DELETE FROM eChart WHERE demographicNo=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM eChart WHERE demographicNo=${patient}`) === '0', 'Owned chart row remains');
    for (const id of owned) {
      h.assert(sql.value(`SELECT COUNT(*) FROM hl7TextMessage WHERE lab_id=${id} AND serviceName=${q(marker)}`) === '1',
        'Owned lab identity changed');
      sql.execute(`DELETE FROM patientLabRouting WHERE lab_no=${id} AND lab_type='HL7';
        DELETE FROM providerLabRouting WHERE lab_no=${id} AND lab_type='HL7';
        DELETE FROM hl7TextInfo WHERE lab_no=${id};
        DELETE FROM hl7TextMessage WHERE lab_id=${id} AND serviceName=${q(marker)}`);
      h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM patientLabRouting WHERE lab_no=${id} AND lab_type='HL7')
        + (SELECT COUNT(*) FROM providerLabRouting WHERE lab_no=${id} AND lab_type='HL7')
        + (SELECT COUNT(*) FROM hl7TextInfo WHERE lab_no=${id})
        + (SELECT COUNT(*) FROM hl7TextMessage WHERE lab_id=${id})`) === '0', 'Owned lab rows remain');
    }
  });
  const program = sql.value("SELECT id FROM program WHERE name='OSCAR' ORDER BY id LIMIT 1");
  const role = sql.value(`SELECT role_id FROM program_provider WHERE provider_no=${q(provider)} AND program_id=${program || 0} LIMIT 1`);
  h.assert(program && role, 'The default program or test provider role is missing');
  const noteTokens = { inside: `${marker} NOTEINSIDE`, outside: `${marker} NOTEOUTSIDE` };
  for (const [key, date] of [['inside', '2021-06-15 12:00:00'], ['outside', '2021-06-17 12:00:00']]) {
    sql.execute(`INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,signed,
        signing_provider_no,encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived)
      VALUES (NOW(),${q(date)},${patient},${q(provider)},${q(noteTokens[key])},1,${q(provider)},'',${q(program)},
        ${q(role)},${q(noteTokens[key])},UUID(),'0',0)`);
  }
  const cases = [
    ['BEFORE', '2021-06-14 23:59:59', 'BEFORE'],
    ['START', '2021-06-15 00:00:00', 'START'],
    ['END', '2021-06-16 23:59:59', 'END'],
    ['AFTER', '2021-06-17 00:00:00', 'AFTER'],
    ['OLDER', '2021-06-15 12:00:00', 'VERSION'],
    ['NEWER', '2021-06-17 12:00:00', 'VERSION'],
  ];
  const tokens = {};
  for (const [key, date, group] of cases) {
    const token = `RANGE${key}${marker.slice(-8)}`;
    tokens[key] = token;
    const accession = `${marker.slice(-10)}-${group}`;
    const stamp = date.replace(/[- :]/g, '');
    const payload = Buffer.from(message(marker, accession, stamp, token), 'utf8').toString('base64');
    const id = sql.value(`INSERT INTO hl7TextMessage (fileUploadCheck_id,message,type,serviceName,created)
      VALUES (0,${q(payload)},'PATHL7',${q(marker)},NOW()); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'Synthetic lab did not insert');
    owned.push(id);
    sql.execute(`INSERT INTO hl7TextInfo (lab_no,sex,health_no,result_status,final_result_count,obr_date,priority,
        requesting_client,discipline,last_name,first_name,report_status,accessionNum,filler_order_num,sending_facility)
      VALUES (${id},'F','9999999999','N',1,${q(date)},'R','FAKE-ORDERING, DOC','CHEM',${q(marker)},'Workflow','F',
        ${q(accession)},${q(accession)},'CW');
      INSERT INTO providerLabRouting (provider_no,lab_no,status,lab_type) VALUES (${q(provider)},${id},'N','HL7');
      INSERT INTO patientLabRouting (demographic_no,lab_no,lab_type,created) VALUES (${patient},${id},'HL7',NOW())`);
  }
  const chart = await s.chart();
  const assertLabs = (text, expected) => {
    const content = x.squash(text);
    for (const [key, token] of Object.entries(tokens)) {
      h.assert(content.includes(token) === expected.includes(key), `Printed lab ${key}: expected ${expected.includes(key) ? 'included' : 'excluded'}`);
    }
  };
  await s.step('the print section buttons support keyboard selection and Clear resets the dialog', async () => {
    await print.openPrintDialog(chart);
    for (const [flag, selector] of Object.entries(print.FLAG_ICONS)) {
      const button = chart.getByRole('button').and(chart.locator(selector));
      await button.press('Space');
      h.assert((await print.flagState(chart))[flag] === 'true'
        && await button.getAttribute('aria-pressed') === 'true', `${flag} did not select with Space`);
    }
    const labs = chart.locator(print.FLAG_ICONS.printLabs);
    await labs.press('Enter');
    h.assert((await print.flagState(chart)).printLabs === 'false'
      && await labs.getAttribute('aria-pressed') === 'false', 'Labs did not deselect with Enter');
    await chart.locator('#clearprintOp').click();
    await chart.locator('#printOps').waitFor({ state: 'hidden' });
    h.assert(Object.values(await print.flagState(chart)).every(value => value === 'false'),
      'Clear left sections selected for printing');
    for (const selector of Object.values(print.FLAG_ICONS)) {
      h.assert(await chart.locator(selector).getAttribute('aria-pressed') === 'false',
        'Clear left a section button pressed');
    }
  });
  await s.step('unrestricted chart print includes all dates and only the latest accession version', async () => {
    await print.openPrintDialog(chart);
    await chart.locator('#printopAll').check();
    await print.setFlags(chart, ['printLabs']);
    const { text } = await print.pressPrint(chart, scratch);
    assertLabs(text, ['BEFORE', 'START', 'END', 'AFTER', 'NEWER']);
    h.assert(Object.values(noteTokens).every(token => text.includes(token)), 'Unrestricted print omitted an owned note');
  });
  await s.step('date-range print includes both boundary days and the latest version inside the range', async () => {
    await print.openPrintDialog(chart);
    await chart.locator('#printopDates').check();
    await print.setFlags(chart, ['printLabs']);
    await chart.evaluate(() => {
      document.getElementById('printStartDate')._flatpickr.setDate('2021-06-15', false, 'Y-m-d');
      document.getElementById('printEndDate')._flatpickr.setDate('2021-06-16', false, 'Y-m-d');
    });
    const { text } = await print.pressPrint(chart, scratch);
    assertLabs(text, ['START', 'END', 'OLDER']);
    h.assert(text.includes(noteTokens.inside) && !text.includes(noteTokens.outside),
      'Date-range print failed to hydrate the in-range note or included an out-of-range note');
  });
  await s.step('a date range with no matching notes or labs still produces a complete PDF', async () => {
    await print.openPrintDialog(chart);
    await chart.locator('#printopDates').check();
    await chart.evaluate(() => {
      for (const id of ['printStartDate', 'printEndDate']) {
        document.getElementById(id)._flatpickr.setDate('2022-06-15', false, 'Y-m-d');
      }
    });
    const { text } = await print.pressPrint(chart, scratch);
    assertLabs(text, []);
    h.assert(Object.values(noteTokens).every(token => !text.includes(token)), 'Empty range printed an owned note');
  });
  await s.step('a login without lab, prescription, prevention or allergy read sees none of those print options, and both chart prints refuse each (403) but print the rest', async () => {
    // The doctor role less the four printed sections' objects: a clinic that gives a role the chart without
    // them, as the seeded nurse role is. Rights are copied as the seed stores them (one letter); anything else
    // would not be a seeded doctor right.
    const doctorRights = fixture.rolePrivileges('doctor');
    h.assert(SECTIONS.every(section => doctorRights.includes(`${section.object}:x`)),
      'The seeded doctor role no longer holds every printed section\'s object');
    const withheld = new Set(SECTIONS.map(section => section.object));
    const rights = Object.fromEntries(doctorRights
      .map(entry => [entry.slice(0, entry.lastIndexOf(':')), entry.slice(entry.lastIndexOf(':') + 1)])
      .filter(([object, right]) => !withheld.has(object) && /^_[A-Za-z0-9_.]{1,60}$/.test(object)
        && /^[ruwdxo]$/.test(right)));
    h.assert(['_demographic', '_eChart', '_casemgmt.notes', '_search'].every(object => object in rights),
      'The doctor role without the printed sections no longer reads charts');
    const login = fixture.addLogin(fixture.addRole(rights));
    // The chart files and reads notes under the provider's program; a provider in none cannot open it.
    fixture.joinTestLoginPrograms(login);
    const reader = await signIn(s, login);
    const pageLabels = new Map();
    reader.context.on('page', page => {
      const label = `chart-print-lab-range-restricted-${pageLabels.size + 1}`;
      pageLabels.set(page, label);
      h.wireStrictPage(page, label, s.recorder);
    });
    const { masterPage } = await openMasterRecord(reader.context, reader.page, s.recorder,
      { searchTerm: marker, preferredDemographicNo: patient, timeout: 30000 });
    h.assert(new URL(masterPage.url()).searchParams.get('demographic_no') === patient,
      'The restricted login opened a patient other than the owned fixture');
    const restrictedChart = await openChart(reader.context, masterPage, s.recorder, 30000);
    await waitForNavbars(restrictedChart, 30000);

    await print.openPrintDialog(restrictedChart);
    for (const section of SECTIONS) {
      h.assert(await restrictedChart.locator(`#${section.icon}`).count() === 0,
        `The print dialog offers ${section.label} to a login without ${section.object} read`);
    }
    h.assert(await restrictedChart.locator('#imgPrintCPP').isVisible(), 'The print dialog lost its history option');

    // A dialog rendered before the right was removed, or a crafted form, still posts the section's flag. Each
    // print differs from the notes-only print below by that one flag, so its 403 is that section's refusal.
    const endpoint = new URL(await restrictedChart.locator('#caseManagementEntryForm').evaluate(form => form.action));
    const setFlags = flags => restrictedChart.evaluate(values => {
      for (const [id, value] of Object.entries(values)) document.getElementById(id).value = value;
    }, flags);
    // The print icon toggles the dialog: open it only when a print has closed it.
    const showDialog = async () => {
      if (!await restrictedChart.locator('#printOps').isVisible()) await print.openPrintDialog(restrictedChart);
    };
    const noSections = Object.fromEntries(SECTIONS.map(section => [section.flag, 'false']));
    for (const section of SECTIONS) {
      await showDialog();
      await restrictedChart.locator('#printopAll').check();
      await setFlags({ ...noSections, [section.flag]: 'true' });
      const mark = failureMark(s.recorder);
      const popup = reader.context.waitForEvent('page', { timeout: 40000 });
      const refusal = reader.context.waitForEvent('response', {
        predicate: response => response.url() === endpoint.href
          && response.request().resourceType() === 'document'
          && response.request().method() === 'POST'
          && new URLSearchParams(response.request().postData() || '').get('method') === 'print'
          && new URLSearchParams(response.request().postData() || '').get(section.flag) === 'true',
        timeout: 40000,
      });
      const [refusalPage, refused] = await Promise.all([
        popup, refusal, restrictedChart.locator('#printOp').click(),
      ]);
      const body = await refused.body();
      h.assert(refused.status() === 403 && Object.hasOwn(refused.headers(), h.APPLICATION_HEADER),
        `The encounter print with ${section.label} answered HTTP ${refused.status()} to a login without ${section.object} read`);
      h.assert(body.subarray(0, 5).toString('latin1') !== '%PDF-'
        && Object.values(tokens).every(token => !body.includes(token)),
      `The refused print with ${section.label} carried a PDF or the lab reports`);
      // The verified navigation can reach Chromium before Playwright attaches the page's
      // response listener. Correlate any response or console notice with this popup.
      await refusalPage.waitForURL(refused.url(), { waitUntil: 'domcontentloaded' });
      const label = pageLabels.get(refusalPage);
      h.assert(label, 'The refused print popup was not tracked');
      await refusalPage.close();
      const responses = s.recorder.badResponses.slice(mark.responses).filter(entry => entry.label === label
        && entry.url === refused.url() && entry.status === 403 && entry.method === 'POST'
        && entry.resourceType === 'document');
      const notices = s.recorder.consoleIssues.slice(mark.console).filter(entry => entry.label === label
        && entry.location?.url === refused.url()
        && /^Failed to load resource: the server responded with a status of 403(?: \(|$)/.test(entry.text));
      h.assert(responses.length <= 1 && notices.length <= 1, 'The print popup reported repeated refusals');
      s.recorder.badResponses = s.recorder.badResponses.filter(entry => !responses.includes(entry));
      s.recorder.consoleIssues = s.recorder.consoleIssues.filter(entry => !notices.includes(entry));
    }

    // The same login still prints the chart's notes from the dialog.
    await setFlags(noSections);
    await showDialog();
    await restrictedChart.locator('#printopAll').check();
    const { text } = await print.pressPrint(restrictedChart, scratch);
    assertLabs(text, []);

    const rest = asked => h.appUrl(s.config.baseUrl, `/ws/rs/recordUX/${patient}/print?${new URLSearchParams({
      printOps: JSON.stringify({ printType: 'all', selectedList: [], cpp: false, rx: false, labs: false,
        preventions: false, allergies: false, ...asked }),
    })}`);
    // Compare whitespace-free text, as assertLabs does: pdftotext can break a token across lines. The text is
    // the synthetic fixture's own (FAKE patient, marker tokens).
    const restPrint = async (context, asked) => {
      const result = await probe(context, rest(asked), { keepText: true });
      const content = x.squash(result.text || '');
      return { ...result, labs: Object.keys(tokens).filter(key => content.includes(tokens[key])) };
    };
    for (const section of SECTIONS) {
      const refused = await restPrint(reader.context, { [section.option]: true });
      h.assert(forbiddenByApp(refused) && !refused.pdf && refused.labs.length === 0,
        `The REST chart print with ${section.label} answered HTTP ${refused.status} to a login without ${section.object} read`);
    }
    const notesOnly = await restPrint(reader.context, {});
    h.assert(notesOnly.status === 200 && notesOnly.pdf && notesOnly.labs.length === 0,
      `The REST chart print without those sections answered HTTP ${notesOnly.status} to a login that reads the chart`);
    const everySection = Object.fromEntries(SECTIONS.map(section => [section.option, true]));
    const full = await restPrint(s.context, everySection);
    h.assert(full.status === 200 && full.pdf && full.labs.includes('NEWER'),
      `The REST chart print with every section did not give the full login its labs (HTTP ${full.status}, labs printed: ${full.labs.join(', ') || 'none'})`);
  });
}

if (require.main === module) runWorkflow('chart-print-lab-range', workflow,
  { openPatient: true, preflight: () => x.requirePoppler('pdftotext') });
module.exports = { workflow };
