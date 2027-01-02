#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const {randomBytes} = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const {runWorkflow} = require('./lib/workflow-session');
const {throwawayLoginFixture} = require('./lib/throwaway-login-fixture');
const {removeMarkedPatients} = require('./lib/gap-records-fixtures');
async function workflow(s) {
  const {sql, patient, master, marker} = s;
  const controlName = marker + '-CONTROL';
  s.cleanup(() => removeMarkedPatients(sql, controlName));
  sql.execute(`INSERT INTO demographic(last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
    VALUES (${h.sqlString(controlName)},'Control','1980','01','02','F','AC',${h.sqlString(s.provider)},'ON','ON','NR',NOW())`);
  const control = sql.value(`SELECT demographic_no FROM demographic WHERE last_name=${h.sqlString(controlName)}`);
  s.cleanup(() => sql.execute(`DELETE FROM demographicExtArchive WHERE demographic_no=${patient}; DELETE FROM demographiccust WHERE demographic_no=${patient}`));
  const state = id => sql.rows(`SELECT patient_status,COALESCE(DATE(patient_status_date),''),first_name,last_name,hin,sex FROM demographic WHERE demographic_no=${id}`);
  const controlState = JSON.stringify(state(control));
  let reportTool;
  async function reportMembership(status) {
    if(!reportTool) {
      const {page:index}=await ui.clickOpensPopupOrNavigates(s.schedule,s.schedule.locator('a[title="Generate a report"]').first(),
        {context:s.context,recorder:s.recorder,label:'status-report-index',timeout:20000});
      ({page:reportTool}=await ui.clickOpensPopupOrNavigates(index,index.locator('a[href*="ViewReportDemographicReport"]').first(),
        {context:s.context,recorder:s.recorder,label:'status-report-tool',timeout:20000}));
    }
    for(const selected of ['AC',status].filter((value,index,list)=>list.indexOf(value)===index)) {
      await reportTool.locator('#select_demographic_no').check();await reportTool.locator('#select_last_name').check();
      await reportTool.locator('textarea[name="demoIds"]').fill(`${patient}\n${control}`);
      const boxes=reportTool.locator('input[name="patientStatus"]');for(const box of await boxes.all())await box.uncheck();
      await reportTool.locator(`input[name="patientStatus"][value="${selected}"]`).check();
      await ui.clickAndAwaitReload(reportTool,reportTool.getByRole('button',{name:'Run Query',exact:true}),{label:'status-dependent demographic report',timeout:30000});
      const cells=await reportTool.locator('table tr').filter({hasText:marker}).locator('td').allTextContents();
      const ids=cells.map(value=>value.trim()).filter(value=>[patient,control].includes(value));
      h.assert(ids.includes(patient)===(selected===status),'Demographic report did not apply its explicit patient-status criterion');
      h.assert(ids.includes(control)===(selected==='AC'),'Demographic report changed active control inclusion');
    }
  }
  async function edit() {
    if (await master.locator('#editBtn').isVisible()) await master.locator('#editBtn').click();
    await master.locator('#editDemographic').waitFor({state: 'visible'});
  }
  async function save() {
    await ui.clickAndAwaitReload(master, master.locator('#updateButton input[type="submit"]').first(), {label: 'Update Record', timeout: 30000});
  }
  async function date(value) {
    const parts = value ? value.split('-') : ['', '', ''];
    for (const [index, field] of ['year', 'month', 'day'].entries()) await master.locator(`[name="patientstatus_date_${field}"]`).fill(parts[index]);
  }
  async function searchMembership(expectedInactive) {
    // The first Master Record search remains in a named popup. Close that
    // search before requesting a new one, so its reuse cannot evade capture.
    if(s.search && s.search!==s.schedule && !s.search.isClosed())await s.search.close();
    for (const mode of ['active', 'inactive', 'all']) {
      const {page} = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#search a').first(),
        {context: s.context, recorder: s.recorder, label: 'status-search', timeout: 20000});
      await page.locator('#keyword, input[name="keyword"]').first().fill(marker);
      const button = mode === 'active' ? page.locator('input[type="submit"]').first()
        : page.locator(`input[data-record-click="${mode === 'inactive' ? 'search-inactive' : 'search-all'}"]`).first();
      await ui.clickAndAwaitReload(page, button, {label: 'status patient search', timeout: 20000});
      const ids = await page.locator('a[title="Master Demographic File"], button[title="Master Demographic File"]').evaluateAll(links => links.map(link => /demographic_no=(\d+)/.exec(link.getAttribute('onclick') || link.getAttribute('data-url') || '')?.[1]));
      h.assert(ids.includes(patient) === (mode === 'all' || (mode === 'inactive') === expectedInactive), 'Status search returned incorrect primary patient membership');
      h.assert(ids.includes(control) === (mode !== 'inactive'), 'Status search changed active control membership');
      if (page !== s.schedule) await page.close();
    }
  }
  for (const status of ['DE', 'MO', 'FI']) await s.step(`${status} status and date archive, reopen and reactivate through the editor`, async () => {
    await edit(); await h.withExpectedDialogs(master, () => master.locator('[name="patient_status"]').selectOption(status));
    await date('2025-02-03'); await save();
    h.assert(state(patient)[0][0] === status && state(patient)[0][1] === '2025-02-03', 'Status/date were not saved');
    await searchMembership(true);
    // The Demographic Report Tool filters by the operator's selected statuses;
    // unlike the default search it does not impose a universal active-only rule.
    await reportMembership(status);
    await edit();
    h.assert(await master.locator('[name="patient_status"]').inputValue() === status, 'Reopened status differs');
    await date('2025-03-04'); await save();
    h.assert(state(patient)[0][1] === '2025-03-04', 'Status date edit was lost');
    h.assert(sql.value(`SELECT COUNT(*) FROM demographicArchive WHERE demographic_no=${patient} AND patient_status=${h.sqlString(status)} AND DATE(patient_status_date)='2025-02-03'`) !== '0',
      'The prior dated status was not archived');
    const before = JSON.stringify(state(patient));
    await edit(); await master.locator('[name="patient_status"]').selectOption('AC');
    await master.reload(); h.assert(JSON.stringify(state(patient)) === before, 'Abandoning an edit changed status');
    // The editor requires a date for every status transition, including AC.
    // Its supported clearing path is a subsequent edit with status unchanged.
    await edit(); await master.locator('[name="patient_status"]').selectOption('AC'); await date('2025-03-04'); await save();
    await edit();await date('');await save();
    h.assert(state(patient)[0][0] === 'AC' && state(patient)[0][1] === '', 'Reactivation retained a misleading inactive date');
    await searchMembership(false);
    await reportMembership('AC');
    h.assert(JSON.stringify(state(control)) === controlState, 'Status changes affected the control patient');
  });
  await s.step('a partial status date is visibly refused without changing persisted status', async () => {
    const before=JSON.stringify(state(patient));await edit(); await master.locator('[name="patient_status"]').selectOption('MO'); await date('2025--');
    await master.locator('#updateButton input[type="submit"]').first().click();
    await master.locator('#carlos-alert-container [role="alert"]').waitFor({state:'visible'});
    h.assert(JSON.stringify(state(patient))===before,'Partial date changed persisted status');
    await master.reload();
  });
  const providers = [];
  for (let index = 0; index < 3; index++) {
    const fixture = throwawayLoginFixture({sql, marker: 'FAKE-PW' + randomBytes(8).toString('hex'), provider: s.provider, testUser: s.config.testUser});
    s.cleanup(() => fixture.cleanup()); fixture.create(); providers.push(fixture.providerNo);
    if (index < 2) sql.execute(`INSERT INTO secUserRole(provider_no,role_name,orgcd,activeyn,lastUpdateDate) VALUES (${h.sqlString(fixture.providerNo)},'midwife','',1,NOW())`);
    else sql.execute(`DELETE FROM secUserRole WHERE provider_no=${h.sqlString(fixture.providerNo)} AND role_name='midwife'`);
  }
  // The hidden editor's options were rendered before the owned providers
  // existed. Reload the native page before opening that editor.
  await master.reload();
  const midwife = () => sql.value(`SELECT COALESCE(cust4,'') FROM demographiccust WHERE demographic_no=${patient}`);
  await s.step('eligible midwives assign, replace, preserve, cancel and clear on one patient', async () => {
    for (const selected of providers.slice(0, 2)) {
      await edit(); const picker = master.locator('select[name="midwife"]');
      h.assert(await picker.locator(`option[value="${providers[2]}"]`).count() === 0, 'A provider without a midwife role was offered');
      await picker.selectOption(selected); await save(); h.assert(midwife() === selected, 'Midwife assignment was not stored');
      await edit(); h.assert(await master.locator('select[name="midwife"]').inputValue() === selected, 'Midwife assignment did not reopen');
      await master.locator('[name="city"]').fill('Synthetic City'); await save(); h.assert(midwife() === selected, 'Unrelated edit reset the midwife');
    }
    await edit(); await master.locator('select[name="midwife"]').selectOption(providers[0]); await master.reload();
    h.assert(midwife() === providers[1], 'Cancelled midwife edit changed the assignment');
    await edit(); await master.locator('select[name="midwife"]').selectOption(''); await save(); h.assert(midwife() === '', 'Clearing midwife was not stored');
    await edit(); h.assert(await master.locator('select[name="midwife"]').inputValue() === '', 'Cleared midwife did not reopen'); await master.reload();
    h.assert(JSON.stringify(state(control)) === controlState, 'Midwife changes affected the control patient');
  });
}
if (require.main === module) runWorkflow('demographic-status-midwife', workflow, {openPatient: true});
module.exports = {workflow};
