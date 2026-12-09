#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
// Print through the installed chart dialog and inspect the downloaded PDF.
// SQL fixtures are synthetic, owned by this run, and removed even on failure.
// The last step signs in a throwaway login whose role holds the seeded doctor role's rights except _lab:
// its print dialog offers no Labs option, and both chart prints refuse it labs with 403 while still
// printing the rest of the chart.
const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const print = require('./lib/gap-clinical-print');
const x = require('./lib/export-content-helpers');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { probe, forbiddenByApp, signIn } = require('./lib/authz-read-probe');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');
const q = h.sqlString;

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
  await s.step('a login without lab read sees no Labs print option, and both chart prints refuse it labs (403) but print the rest', async () => {
    // The doctor role less _lab: a clinic that takes lab access away from a role. Rights are copied as the seed
    // stores them (one letter); anything else would not be a seeded doctor right.
    const doctorRights = fixture.rolePrivileges('doctor');
    h.assert(doctorRights.includes('_lab:x'), 'The seeded doctor role no longer holds _lab');
    const rights = Object.fromEntries(doctorRights
      .map(entry => [entry.slice(0, entry.lastIndexOf(':')), entry.slice(entry.lastIndexOf(':') + 1)])
      .filter(([object, right]) => object !== '_lab' && /^_[A-Za-z0-9_.]{1,60}$/.test(object) && /^[ruwdxo]$/.test(right)));
    h.assert(['_demographic', '_eChart', '_casemgmt.notes', '_search'].every(object => object in rights),
      'The doctor role without _lab no longer reads charts');
    const login = fixture.addLogin(fixture.addRole(rights));
    // The chart files and reads notes under the provider's program; a provider in none cannot open it.
    fixture.joinTestLoginPrograms(login);
    const reader = await signIn(s, login);
    reader.context.on('page', page => h.wireStrictPage(page, 'chart-print-lab-range-no-lab', s.recorder));
    const { masterPage } = await openMasterRecord(reader.context, reader.page, s.recorder,
      { searchTerm: marker, preferredDemographicNo: patient, timeout: 30000 });
    h.assert(new URL(masterPage.url()).searchParams.get('demographic_no') === patient,
      'The login without lab read opened a patient other than the owned fixture');
    const noLabChart = await openChart(reader.context, masterPage, s.recorder, 30000);
    await waitForNavbars(noLabChart, 30000);

    await print.openPrintDialog(noLabChart);
    h.assert(await noLabChart.locator('#imgPrintLabs').count() === 0,
      'The print dialog offers Labs to a login without lab read');
    h.assert(await noLabChart.locator('#imgPrintRx').isVisible(), 'The print dialog lost its other sections');

    // A dialog rendered before the right was removed, or a crafted form, still posts printLabs=true.
    const endpoint = new URL(await noLabChart.locator('#caseManagementEntryForm').evaluate(form => form.action));
    const before = new Set(reader.context.pages());
    const mark = failureMark(s.recorder);
    const refusal = reader.context.waitForEvent('response', {
      predicate: response => new URL(response.url()).pathname === endpoint.pathname
        && response.request().method() === 'POST'
        && new URLSearchParams(response.request().postData() || '').get('method') === 'print',
      timeout: 40000,
    });
    await noLabChart.locator('#printopAll').check();
    await noLabChart.evaluate(() => { document.getElementById('printLabs').value = 'true'; });
    await noLabChart.locator('#printOp').click();
    const refused = await refusal;
    const body = await refused.body();
    h.assert(refused.status() === 403 && Object.hasOwn(refused.headers(), h.APPLICATION_HEADER),
      `The encounter print with labs answered HTTP ${refused.status()} to a login without lab read`);
    h.assert(body.subarray(0, 5).toString('latin1') !== '%PDF-'
      && Object.values(tokens).every(token => !body.includes(token)), 'The refused print carried the lab reports');
    // The print posts to a new tab; close the refusal page it opened. The tab's first response can arrive
    // before the strict recorder is wired to it, so the refusal is consumed only when it was recorded;
    // anything else recorded since the mark still fails the step.
    for (const page of reader.context.pages()) if (!before.has(page)) await page.close();
    if (s.recorder.badResponses.length > mark.responses) {
      consumeExpectedFailure(s.recorder, mark, { status: 403, method: 'POST', path: /\/CaseManagementEntry$/ });
    }

    // The same login still prints the chart without labs from the dialog.
    await noLabChart.evaluate(() => { document.getElementById('printLabs').value = 'false'; });
    await print.openPrintDialog(noLabChart);
    await noLabChart.locator('#printopAll').check();
    const { text } = await print.pressPrint(noLabChart, scratch);
    assertLabs(text, []);

    const rest = labs => h.appUrl(s.config.baseUrl, `/ws/rs/recordUX/${patient}/print?${new URLSearchParams({
      printOps: JSON.stringify({ printType: 'all', selectedList: [], cpp: false, rx: false, labs,
        preventions: false, allergies: false }),
    })}`);
    // Compare whitespace-free text, as assertLabs does: pdftotext can break a token across lines. The text is
    // the synthetic fixture's own (FAKE patient, marker tokens).
    const restPrint = async (context, labs) => {
      const result = await probe(context, rest(labs), { keepText: true });
      const content = x.squash(result.text || '');
      return { ...result, labs: Object.keys(tokens).filter(key => content.includes(tokens[key])) };
    };
    const noLabLabs = await restPrint(reader.context, true);
    h.assert(forbiddenByApp(noLabLabs) && !noLabLabs.pdf && noLabLabs.labs.length === 0,
      `The REST chart print with labs answered HTTP ${noLabLabs.status} to a login without lab read`);
    const noLabNotes = await restPrint(reader.context, false);
    h.assert(noLabNotes.status === 200 && noLabNotes.pdf && noLabNotes.labs.length === 0,
      `The REST chart print without labs answered HTTP ${noLabNotes.status} to a login that reads the chart`);
    const fullLabs = await restPrint(s.context, true);
    h.assert(fullLabs.status === 200 && fullLabs.pdf && fullLabs.labs.includes('NEWER'),
      `The REST chart print with labs did not give the full login its labs (HTTP ${fullLabs.status}, labs printed: ${fullLabs.labs.join(', ') || 'none'})`);
  });
}

if (require.main === module) runWorkflow('chart-print-lab-range', workflow,
  { openPatient: true, preflight: () => x.requirePoppler('pdftotext') });
module.exports = { workflow };
