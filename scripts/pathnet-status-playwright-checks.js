#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Requires legacy BC tables and PATHNET_LABS=yes in a disposable installation.
// Exercise the real Hibernate projection and patient lab list with owned labs.
// Three owned PathNet messages: one with a final (F) result, one with a preliminary (P) result and one
// with both, plus one holding a final and an in-process (I) result. The last steps are the regression
// check for app-findings-log.md finding 165 (#4552): a report mixing final and pending results is
// Partial. The status aggregate used to be the alphabetical MIN of the OBR statuses (Hl7MshDao), so F
// beside P or I read F and the list said Final. The controls (the mixed report is listed, with its
// lab-display link and its ordering provider) are in the step before them.
const { randomInt } = require('node:crypto');
const { execFileSync } = require('node:child_process');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

async function preflight({sql, env = process.env}) {
  // This optional integration cannot be inferred from leftover BC tables.
  // Operators opt in only when the installed application's property is enabled.
  if ((env.PATHNET_LABS || '').trim() !== 'yes') {
    throw new h.SkipCheck('Set PATHNET_LABS=yes only for an installation with PathNet enabled');
  }
  for (const table of ['hl7_message', 'hl7_msh', 'hl7_pid', 'hl7_orc', 'hl7_obr', 'hl7_obx']) {
    if (sql.value(`SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
      AND table_name=${h.sqlString(table)}`) !== '1') {
      throw new h.SkipCheck('Legacy BC PathNet tables and PATHNET_LABS=yes are required');
    }
  }
}

async function workflow(s) {
  const {sql, patient, provider, marker} = s;
  const owned = [];
  s.cleanup(() => {
    for (const id of owned) {
      h.assert(sql.value(`SELECT COUNT(*) FROM hl7_message WHERE message_id=${id}
        AND notes=${h.sqlString(marker)}`) === '1', 'Owned PathNet message identity changed');
      sql.execute(`DELETE FROM patientLabRouting WHERE lab_type='BCP' AND lab_no=${id} AND demographic_no=${patient};
        DELETE FROM providerLabRouting WHERE lab_type='BCP' AND lab_no=${id} AND provider_no=${h.sqlString(provider)};
        DELETE FROM hl7_obr WHERE pid_id=${id}; DELETE FROM hl7_orc WHERE pid_id=${id};
        DELETE FROM hl7_pid WHERE pid_id=${id} AND message_id=${id};
        DELETE FROM hl7_msh WHERE message_id=${id};
        DELETE FROM hl7_message WHERE message_id=${id} AND notes=${h.sqlString(marker)}`);
      h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM hl7_message WHERE message_id=${id})
        +(SELECT COUNT(*) FROM hl7_pid WHERE pid_id=${id})+(SELECT COUNT(*) FROM hl7_msh WHERE message_id=${id})
        +(SELECT COUNT(*) FROM hl7_orc WHERE pid_id=${id})+(SELECT COUNT(*) FROM hl7_obr WHERE pid_id=${id})
        +(SELECT COUNT(*) FROM patientLabRouting WHERE lab_type='BCP' AND lab_no=${id})
        +(SELECT COUNT(*) FROM providerLabRouting WHERE lab_type='BCP' AND lab_no=${id})`) === '0',
      'Owned PathNet fixture was not removed');
    }
  });
  // One OBR per status in `statuses`: ['F'] final, ['P'] preliminary, ['F', 'P'] and ['F', 'I'] reports mixing final and pending results.
  for (const statuses of [['F'], ['P'], ['F', 'P'], ['F', 'I']]) {
    const status = statuses.join('');
    const id = randomInt(1000000000, 1800000000);
    const occupied = sql.value(`SELECT (SELECT COUNT(*) FROM hl7_message WHERE message_id=${id})
      +(SELECT COUNT(*) FROM hl7_pid WHERE pid_id=${id} OR message_id=${id})
      +(SELECT COUNT(*) FROM hl7_msh WHERE message_id=${id})
      +(SELECT COUNT(*) FROM hl7_orc WHERE pid_id=${id})+(SELECT COUNT(*) FROM hl7_obr WHERE pid_id=${id})
      +(SELECT COUNT(*) FROM patientLabRouting WHERE lab_no=${id})
      +(SELECT COUNT(*) FROM providerLabRouting WHERE lab_no=${id})
      +(SELECT COUNT(*) FROM hl7TextInfo WHERE lab_no=${id})`);
    h.assert(occupied === '0', 'Random PathNet fixture identifier is already occupied');
    sql.execute(`INSERT INTO hl7_message(message_id,date_time,notes) VALUES(${id},NOW(),${h.sqlString(marker)})`);
    owned.push(id);
    // The legacy patient query joins PID IDs to message IDs. Keep that historic
    // relationship here; these regressions concern the projected status type.
    sql.execute(`INSERT INTO hl7_msh(message_id,date_time_of_message) VALUES(${id},NOW());
      INSERT INTO hl7_pid(pid_id,message_id,patient_name,external_id,sex)
        VALUES(${id},${id},${h.sqlString(`${marker}^Workflow`)},'FAKE-PATHNET','F');
      INSERT INTO hl7_orc(pid_id,filler_order_number,ordering_provider)
        VALUES(${id},'FAKE-ACCESSION-TEST',${h.sqlString(`000000^${marker}^${status}`)});
      INSERT INTO hl7_obr(pid_id,result_status,diagnostic_service_sect_id,
        requested_date_time,observation_date_time,specimen_received_date_time,results_report_status_change)
        VALUES ${statuses.map(result => `(${id},${h.sqlString(result)},'CHEM',NOW(),NOW(),NOW(),NOW())`).join(',')};
      INSERT INTO patientLabRouting(lab_no,lab_type,demographic_no,created) VALUES(${id},'BCP',${patient},NOW());
      INSERT INTO providerLabRouting(lab_no,lab_type,provider_no,status)
        VALUES(${id},'BCP',${h.sqlString(provider)},'U')`);
  }
  // Optional installed-service regression for #5189. A cursor scopes the check to
  // these requests, without accepting earlier errors or exposing HL7 log content.
  const journalUnit = process.env.PATHNET_JOURNAL_UNIT;
  const journal = args => execFileSync('journalctl', ['-u', journalUnit, ...args], {encoding: 'utf8', timeout: 30000, maxBuffer: 64 * 1024 * 1024});
  let journalCursor;
  if (journalUnit) {
    journalCursor = journal(['-n', '0', '--show-cursor', '--no-pager']).match(/^-- cursor: (.+)$/m)?.[1];
    h.assert(journalCursor, 'PathNet parser audit requires a readable service journal cursor');
  }
  const page = await s.context.newPage();
  await s.step('patient lab listing retains final and preliminary PathNet reports', async () => {
    await h.gotoApp(page, s.config.baseUrl, `/lab/ViewDemographicLab?demographicNo=${patient}`);
    await h.assertNotErrorPage(page, 'legacy PathNet patient lab listing');
    await page.locator('#labResultsTbl').waitFor();
    for (const [index, status] of ['Final', 'Partial'].entries()) {
      // The href embeds a JavaScript string, so its slashes and separators may
      // be escaped. The owned numeric segment ID survives that encoding.
      const row = page.locator('#labResultsTbl tbody tr').filter({has:
        page.locator(`a[href*="${owned[index]}"]`)});
      h.assert(await row.count() === 1, `PathNet ${status} report was omitted from the patient listing`);
      h.assert((await row.locator('a').first().getAttribute('href')).includes('ViewLabDisplay'),
        'PathNet row has no lab-display link');
      h.assert((await row.innerText()).includes(marker), 'PathNet row lost its owned ordering provider');
      h.assert((await row.locator('td').nth(4).innerText()).trim() === status,
        `PathNet ${status} report has the wrong final/partial classification`);
    }
  });

  const mixedRow = () => page.locator('#labResultsTbl tbody tr').filter({ has: page.locator(`a[href*="${owned[2]}"]`) });
  await s.step('patient lab listing includes the report that mixes final and preliminary results', async () => {
    await h.gotoApp(page, s.config.baseUrl, `/lab/ViewDemographicLab?demographicNo=${patient}`);
    await h.assertNotErrorPage(page, 'legacy PathNet patient lab listing');
    await page.locator('#labResultsTbl').waitFor();
    h.assert(await mixedRow().count() === 1, 'The PathNet report with both F and P results was omitted from the patient listing');
    h.assert((await mixedRow().locator('a').first().getAttribute('href')).includes('ViewLabDisplay'),
      'The mixed PathNet row has no lab-display link');
    h.assert((await mixedRow().innerText()).includes(marker), 'The mixed PathNet row lost its owned ordering provider');
    h.assert(sql.value(`SELECT COUNT(*) FROM hl7_obr WHERE pid_id=${owned[2]}`) === '2',
      'The mixed PathNet fixture does not hold one final and one preliminary result');
  });

  // Finding 165 (#4552): a report holding a pending result is never listed as Final.
  await s.step('a PathNet report with both final and preliminary results is listed as Partial, not Final', async () => {
    await h.gotoApp(page, s.config.baseUrl, `/lab/ViewDemographicLab?demographicNo=${patient}`);
    await page.locator('#labResultsTbl').waitFor();
    const shown = (await mixedRow().locator('td').nth(4).innerText()).trim();
    h.assert(shown === 'Partial', `The PathNet report with a final and a preliminary result is listed as ${shown}, expected Partial`);
  });

  await s.step('a PathNet report with both final and in-process results is listed as Partial, not Final', async () => {
    await h.gotoApp(page, s.config.baseUrl, `/lab/ViewDemographicLab?demographicNo=${patient}`);
    await page.locator('#labResultsTbl').waitFor();
    const row = page.locator('#labResultsTbl tbody tr').filter({ has: page.locator(`a[href*="${owned[3]}"]`) });
    h.assert(await row.count() === 1, 'The PathNet report with F and I results was omitted from the patient listing');
    const shown = (await row.locator('td').nth(4).innerText()).trim();
    h.assert(shown === 'Partial', `The PathNet report with a final and an in-process result is listed as ${shown}, expected Partial`);
  });
  if (journalUnit) {
    await s.step('PathNet listing logs no HL7 factory warnings or errors', async () => {
      const output = journal([`--after-cursor=${journalCursor}`, '--no-pager', '-o', 'cat']);
      h.assert(!/\b(?:ERROR|WARN)\b[^\n]*\bparsers\.Factory\b/.test(output),
        'PathNet listing logged an HL7 factory warning or error; inspect the local service journal');
    });
  }
}

if (require.main === module) runWorkflow('pathnet-status', workflow, {preflight});
module.exports = {workflow, preflight};
