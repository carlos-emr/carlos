#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Administration > Data Management > Export forms. An approved XML declaration
 * supplies the format for a synthetic chart saved before package tracking.
 * Download once with the defaults and once with both explicit opt-ins.
 */
const fs = require('node:fs');
const { readZip, elements } = require('./cds-export-lab-documents-playwright-checks');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 30000;

async function runReport(form, page) {
  await form.locator('[name="acknowledged"]').check();
  const [download] = await Promise.all([
    page.waitForEvent('download', { timeout: TIMEOUT }),
    form.locator('button[type="submit"]').click(),
  ]);
  try {
    return readZip(fs.readFileSync(await download.path()));
  } finally {
    await download.delete();
  }
}

function verifyReview(files, included) {
  const result = files.get('result.txt')?.toString().trim().split(/\r?\n/);
  const counts = ['incompleteCharts=1', 'records=' + Number(included),
    'incompleteXmlIncluded=' + Number(included), 'incompleteXmlWithheld=' + Number(!included)];
  if (included) counts.push('sourceFhirIncluded=1', 'sourceFhirFailed=0');
  h.assert(result?.length === counts.length && counts.every(row => result.includes(row)),
    'The summary does not account for exactly one incomplete chart and the selected formats');
  const review = files.get('record-1-review.txt')?.toString();
  h.assert(review?.startsWith('Incomplete XML ' + (included ? 'included' : 'withheld'))
    && review.includes('LIST_NOT_USABLE (5)') && review.includes('NNA18M1 <- p4_nippisingattained'),
  'The review did not identify the unusable saved list and its XML destination');
  h.assert(files.get('record-1-omitted.txt')?.toString().split(/\r?\n/).includes('p4_nippisingattained'),
    'The omission list did not include the unsupported answer');
  const missing = files.get('record-1-missing.txt')?.toString().split(/\r?\n/);
  h.assert([1, 2, 3, 4, 5].every(index => missing?.includes('NNA18M' + index)),
    'The missing destinations did not identify all five unsupported values');
  h.assert(files.size === (included ? 6 : 4), 'The archive contains unexpected material');
}

function* items(parent) {
  for (const item of parent.item ?? []) {
    yield item;
    yield* items(item);
    for (const answer of item.answer ?? []) yield* items(answer);
  }
}

async function workflow(s) {
  const { sql, patient, marker, context, recorder } = s;
  const setName = `P${marker.slice(-8)}"<b>s</b>`;
  let id;
  s.cleanup(() => {
    sql.execute(`DELETE FROM demographicSets WHERE demographic_no=${patient} AND set_name=${h.sqlString(setName)}`);
    sql.execute(`DELETE FROM formRourke2009 WHERE demographic_no=${patient} AND c_pName=${h.sqlString(marker)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM demographicSets WHERE demographic_no=${patient} AND set_name=${h.sqlString(setName)})
      +(SELECT COUNT(*) FROM formRourke2009 WHERE demographic_no=${patient} AND c_pName=${h.sqlString(marker)})`) === '0',
    'Rourke export fixtures were not removed');
  });

  await s.step('fixtures: one Rourke 2009 form and a patient set holding only the owned patient', async () => {
    id = sql.value(`INSERT INTO formRourke2009 (demographic_no, provider_no, formCreated, formEdited, c_pName, c_birthDate, p4_nippisingattained)
      VALUES (${patient}, ${h.sqlString(s.provider)}, CURDATE(), NOW(), ${h.sqlString(marker)}, '2025-01-15', '1-3'); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'Rourke form fixture not created');
    sql.execute(`INSERT INTO demographicSets (demographic_no, set_name, eligibility, archive) VALUES (${patient}, ${h.sqlString(setName)}, '0', '0')`);
    h.assert(sql.value(`SELECT COUNT(*) FROM demographicSets WHERE set_name=${h.sqlString(setName)}`) === '1', 'Set fixture not created');
  });

  let exporter, form;
  await s.step('Administration ▸ Export forms offers the owned set as plain text', async () => {
    const { page: admin } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel, #admin2').first(),
      { context, recorder, label: 'rourke-administration', timeout: TIMEOUT });
    const link = admin.getByRole('link', { name: 'Export forms', exact: true, includeHidden: true });
    await revealAuditLink(admin, link, TIMEOUT);
    await link.click();
    const iframe = admin.locator('#dynamic-content iframe').first();
    await iframe.waitFor();
    exporter = await (await iframe.elementHandle()).contentFrame();
    h.assert(exporter, 'The form export iframe did not load');
    form = exporter.locator('form[action$="/form/exportForms"]');
    await form.locator('#choice').waitFor({ timeout: TIMEOUT });
    await exporter.waitForFunction(() => !!document.querySelector('input[name=CSRF-TOKEN]')?.value);
    await h.assertNotErrorPage(exporter, 'export forms');
    const named = form.locator('select#patientSet option').filter({ hasText: setName });
    h.assert(await named.count() === 1 && await named.textContent() === setName
      && await named.getAttribute('value') === setName && await named.locator('b').count() === 0,
    'The set name must be preserved as text in both the label and the option value');
    await form.locator('#choice').selectOption('rourke-2009/xml-rourke-2009-xml');
    await form.locator('#patientSet').selectOption(setName);
  });

  await s.step('The default download explains omitted data and withholds incomplete XML and FHIR', async () => {
    for (const id of ['#includeIncompleteXml', '#includeSourceFhir']) {
      const option = form.locator(id);
      await option.waitFor();
      h.assert(!await option.isChecked(), 'Both download choices must start unchecked');
    }
    verifyReview(await runReport(form, exporter.page()), false);
  });

  await s.step('Explicit opt-ins add incomplete XML and the exact saved FHIR answer for the owned patient', async () => {
    await form.locator('#includeIncompleteXml').check();
    await form.locator('#includeSourceFhir').check();
    const files = await runReport(form, exporter.page());
    verifyReview(files, true);
    const xml = files.get('incomplete/record-1.xml')?.toString();
    h.assert(xml && elements(xml, 'patient').length === 1 && elements(xml, 'NAME')[0] === marker + ', Workflow',
      'The incomplete XML must name the owned patient once');
    h.assert(!xml.includes('NNA18M'), 'An unsupported list must not invent XML answers');
    let saved;
    try {
      saved = JSON.parse(files.get('source/record-1.fhir.json'));
    } catch {
      throw new Error('The saved form was unavailable or invalid JSON');
    }
    h.assert(saved.resourceType === 'QuestionnaireResponse' && saved.subject?.reference === 'Patient/' + patient
      && saved.identifier?.value === id, 'The FHIR file must identify the owned patient and saved revision');
    const answers = [...items(saved)].filter(item => item.linkId === 'p4_nippisingattained');
    h.assert(answers.length === 1 && answers[0].answer?.length === 1 && answers[0].answer[0].valueString === '1-3',
      'The FHIR file must retain the exact saved list');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('gap-records-rourke-export', workflow, { openPatient: true, openMaster: false });
