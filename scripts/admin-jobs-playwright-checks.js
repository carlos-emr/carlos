#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Jobs / Job Types administration (coverage plan admin-jobs). User path: Schedule ▸
 * Administration ▸ System Management ▸ Job Type Management / Jobs Management (the
 * admin/ViewJobTypes and admin/ViewJobs pages in #myFrame, driving /ws/rs/jobs).
 * Asserted: an invalid-class type is listed invalid+disabled and reloads in its
 * editor; the job editor's required-field alert posts nothing; the unusable type is
 * offered "(N/A)"; a disabled job round-trips to OscarJob with no planned run;
 * Schedule Job stores the chosen cron without enabling the job. Also checks
 * edit-by-name without a page error, the schedule dialog
 * reopening with the stored choice, a job name listed as text, and the Job Type
 * editor saving without alerts (OscarJobType round trip).
 * Fixtures: disabled types seeded with a nonexistent CARLOS-package class and
 * UI-created jobs and types, all carrying the marker. The only enabled job has a
 * removed type and cannot run. No delete control exists; cleanup removes only
 * marker rows above the pre-run id high-water marks and asserts they are gone.
 */
const h = require('./lib/playwright-harness');
const {clickOpensPopupOrNavigates} = require('./lib/playwright-ui');
const {revealAuditLink} = require('./lib/playwright-link-audit');
const {runWorkflow, expectValue} = require('./lib/workflow-session');

const TIMEOUT = 20000;

const isRest = (path, method = 'POST') => response => response.request().method() === method
  && new URL(response.url()).pathname.endsWith(`/ws/rs/jobs/${path}`);

async function workflow(s) {
  const {sql, marker, provider} = s;
  const typeName = `${marker} type O'Neil "A&B"`;
  const className = `io.github.carlos_emr.carlos.FakePw${marker.slice(-16)}NoSuchJob`;
  const jobName = `${marker} job O'Neil "A&B"`;
  const typeHigh = Number(sql.value('SELECT COALESCE(MAX(id),0) FROM OscarJobType'));
  const jobHigh = Number(sql.value('SELECT COALESCE(MAX(id),0) FROM OscarJob'));
  const ownedType = `id>${typeHigh} AND name LIKE ${h.sqlString(marker + '%')}`;
  const ownedJob = `id>${jobHigh} AND name LIKE ${h.sqlString(marker + '%')}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM OscarJob WHERE ${ownedJob}; DELETE FROM OscarJobType WHERE ${ownedType}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM OscarJob WHERE ${ownedJob})+(SELECT COUNT(*) FROM OscarJobType WHERE ${ownedType})`)
      === '0', 'Owned job fixtures were not removed');
  });

  let admin;
  // Open a System Management item from the schedule's Administration opener; the
  // page is hosted in the shell's #myFrame iframe.
  async function openSection(linkName, route, ready) {
    if (!admin || admin.isClosed()) {
      ({page: admin} = await clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel,#admin2').first(),
        {context: s.context, recorder: s.recorder, label: 'jobs-administration', timeout: TIMEOUT}));
      // The .xlink handlers bind on document ready; a click before then is lost.
      await admin.waitForLoadState('load', {timeout: TIMEOUT});
    }
    const link = admin.getByRole('link', {name: linkName, exact: true, includeHidden: true});
    await revealAuditLink(admin, link, TIMEOUT);
    await link.click();
    const iframe = admin.locator(`#dynamic-content iframe#myFrame[src*="${route}"]`);
    await iframe.waitFor({timeout: TIMEOUT});
    const frame = await (await iframe.elementHandle()).contentFrame();
    h.assert(frame, `${linkName} did not load in the administration frame`);
    await frame.waitForLoadState('domcontentloaded', {timeout: TIMEOUT});
    await ready(frame);
    return frame;
  }
  const dialogButton = (frame, dialogId, name) =>
    frame.locator(`.ui-dialog:has(#${dialogId})`).getByRole('button', {name, exact: true});
  async function clickAwaiting(predicate, locator) {
    const [response] = await Promise.all([admin.waitForResponse(predicate, {timeout: TIMEOUT}), locator.click()]);
    h.assert(response.status() === 200, `The jobs service answered HTTP ${response.status()}`);
    return response;
  }

  async function refuseSaveAsSignIn(frame, dialogId, endpoint, expectedSavedValue, retained) {
    const pattern = `**/ws/rs/jobs/${endpoint}`;
    const handler = route => route.fulfill({status: 200, contentType: 'text/html', body: '<html><body>FAKE sign-in response</body></html>'});
    const save = dialogButton(frame, dialogId, dialogId === 'new-job' ? 'Save Job' : 'Save');
    await s.context.route(pattern, handler);
    try {
      await clickAwaiting(isRest(endpoint), save);
      await frame.waitForFunction(() => window.jQuery && jQuery.active === 0, null, {timeout: TIMEOUT});
      h.assert(await frame.locator(`#${dialogId}`).isVisible(), 'An unconfirmed save closed the dialog');
      h.assert((await frame.locator(`#${dialogId} .save-error`).innerText()).trim().length > 0,
        'An unconfirmed save has no visible error');
      h.assert(await save.isDisabled(), 'An unconfirmed save allowed a retry before checking stored values');
      await retained();
    } finally { await s.context.unroute(pattern, handler); }
    await clickAwaiting(isRest(`job/${jobId}`, 'GET'), dialogButton(frame, dialogId, 'Check saved values'));
    const savedValues = frame.locator(`#${dialogId} .saved-job-values`);
    await savedValues.waitFor({state: 'visible', timeout: TIMEOUT});
    h.assert((await savedValues.innerText()).includes(expectedSavedValue) && await save.isEnabled(),
      'The dialog did not display the saved values before allowing a retry');
  }

  // ---- Job Type Management -------------------------------------------------
  let types;
  const typesLoaded = async frame => {
    await frame.locator('#jobTypeTable tbody tr').first().waitFor({timeout: TIMEOUT});
    await frame.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
  };
  // Keep UI create/edit last so a table-refresh regression does not hide the
  // independent Jobs Management checks.
  const seedName = `${marker} seeded type`;
  const typeId = sql.value(`INSERT INTO OscarJobType(name,description,className,enabled,updated)
    VALUES(${h.sqlString(seedName)},${h.sqlString(`${marker} never runs`)},${h.sqlString(className)},0,NOW());
    SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(typeId) && Number(typeId) > typeHigh, 'The job type fixture was not created');
  const staleTypeName = `${marker} type removed between form open and save`;
  const staleTypeId = sql.value(`INSERT INTO OscarJobType(name,description,className,enabled,updated)
    VALUES(${h.sqlString(staleTypeName)},${h.sqlString(staleTypeName)},${h.sqlString(className)},0,NOW());
    SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(staleTypeId) && Number(staleTypeId) > typeHigh, 'The stale type fixture was not created');
  await s.step('Job Type Management lists the disabled type as an invalid class and reloads it in the editor', async () => {
    types = await openSection('Job Type Management', '/admin/ViewJobTypes', typesLoaded);
    const row = types.locator('#jobTypeTable tbody tr', {hasText: seedName});
    const cells = (await row.locator('td').allInnerTexts()).map(text => text.trim());
    h.assert(cells[0] === seedName && cells[2] === className && cells[3] === 'false' && cells[4] === 'false',
      'The job type list does not show the exact name, class, invalid class and disabled state');
    const loaded = admin.waitForResponse(isRest(`jobType/${typeId}`, 'GET'), {timeout: TIMEOUT});
    await row.getByRole('link', {name: seedName, exact: true}).click();
    h.assert((await loaded).status() === 200, 'The job type editor could not load the stored type');
    await types.locator('#new-jobtype').waitFor({state: 'visible', timeout: TIMEOUT});
    await types.waitForFunction(id => document.getElementById('jobTypeId').value === String(id), typeId, {timeout: TIMEOUT});
    h.assert(await types.locator('#jobTypeName').inputValue() === seedName
      && await types.locator('#jobTypeClassName').inputValue() === className
      && !(await types.locator('#jobTypeEnabled').isChecked()), 'The job type editor did not reload the stored values');
    await dialogButton(types, 'new-jobtype', 'Cancel').click();
    await types.locator('#new-jobtype').waitFor({state: 'hidden', timeout: TIMEOUT});
  });

  // ---- Jobs Management -----------------------------------------------------
  let jobs;
  const jobRow = () => jobs.locator('#jobTable tbody tr', {hasText: marker});
  const jobsLoaded = async frame => {
    await frame.locator(`#jobType option[value="${typeId}"]`).waitFor({state: 'attached', timeout: TIMEOUT});
    // Matched in the page, not in a selector, so a timeout message cannot carry the provider number.
    await frame.waitForFunction(wanted => [...document.querySelectorAll('#jobProvider option')].some(option => option.value === wanted),
      provider, {timeout: TIMEOUT});
    await frame.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
  };
  let jobId;
  await s.step('the job editor refuses an unnamed job and offers the unusable type as N/A', async () => {
    jobs = await openSection('Jobs Management', '/admin/ViewJobs', jobsLoaded);
    h.assert(await jobRow().count() === 0, 'An owned job was listed before it was created');
    h.assert((await jobs.locator(`#jobType option[value="${typeId}"]`).innerText()).trim() === `${seedName} (N/A)`,
      'The job type with no valid class is not marked N/A in the job editor');
    await jobs.getByRole('button', {name: 'Add New', exact: true}).click();
    await jobs.locator('#new-job').waitFor({state: 'visible', timeout: TIMEOUT});
    h.assert(await jobs.locator('#jobProvider').inputValue() === provider, 'Run As Provider does not default to the signed-in provider');
    let posts = 0;
    const listener = request => { if (request.method() === 'POST' && request.url().includes('/ws/rs/jobs/')) posts++; };
    s.context.on('request', listener);
    try {
      const dialogs = await h.withExpectedDialogs(admin, () => dialogButton(jobs, 'new-job', 'Save Job').click());
      h.assert(dialogs.length === 1 && dialogs[0].text.includes('Please provide a name for the job')
        && dialogs[0].text.includes('Please provide a valid job type'), 'The required-field alert did not name the missing name and type');
    } finally { s.context.off('request', listener); }
    h.assert(posts === 0, 'A refused job was still posted');
    h.assert(await jobs.locator('#new-job').isVisible(), 'The job editor closed after a refused save');
    h.assert(sql.value(`SELECT COUNT(*) FROM OscarJob WHERE ${ownedJob}`) === '0', 'A refused job reached the database');
  });
  await s.step('a disabled job is saved on the owned type and listed with no schedule', async () => {
    await jobs.locator('#jobName').fill(jobName);
    await jobs.locator('#jobType').selectOption(String(typeId));
    await jobs.locator('#jobDescription').fill(`${marker} disabled fixture`);
    await jobs.locator('#jobEnabled').uncheck();
    await clickAwaiting(isRest('saveJob'), dialogButton(jobs, 'new-job', 'Save Job'));
    await jobRow().waitFor({timeout: TIMEOUT});
    await expectValue(sql, `SELECT COUNT(*) FROM OscarJob WHERE ${ownedJob}`, '1', 'Exactly one owned job was not stored');
    jobId = sql.value(`SELECT id FROM OscarJob WHERE ${ownedJob}`);
    h.assert(sql.value(`SELECT CONCAT_WS('|', BINARY name=BINARY ${h.sqlString(jobName)}, oscarJobTypeId, enabled,
      providerNo=${h.sqlString(provider)}, cronExpression IS NULL) FROM OscarJob WHERE id=${jobId}`) === `1|${typeId}|0|1|1`,
    'The stored job does not match the editor values');
    const cells = (await jobRow().locator('td').allInnerTexts()).map(text => text.trim());
    h.assert(cells[1] === jobName && cells[3].startsWith('Disabled') && cells[5] === 'N/A',
      'The job list does not show the exact name, a disabled state and no planned run');
    h.assert(await jobRow().locator('td').first().locator('i.fa-calendar.red').count() === 1, 'An unscheduled job is not flagged red');
  });
  async function openSchedule() {
    const loaded = admin.waitForResponse(isRest(`job/${jobId}`, 'GET'), {timeout: TIMEOUT});
    await jobRow().locator('td').first().locator('a').click();
    h.assert((await loaded).status() === 200, 'The schedule dialog could not load the stored job');
    await jobs.locator('#scheduleDialog').waitFor({state: 'visible', timeout: TIMEOUT});
    await jobs.waitForFunction(id => document.getElementById('scheduleJobId').value === String(id), jobId, {timeout: TIMEOUT});
  }
  await s.step('the schedule dialog stores the chosen minutes and hour as the job cron expression', async () => {
    await openSchedule();
    await jobs.locator('#minute_chooser_choose').check();
    await jobs.locator('#minute').selectOption(['15', '45']);
    await jobs.locator('#hour_chooser_choose').check();
    await jobs.locator('#hour').selectOption('3');
    await refuseSaveAsSignIn(jobs, 'scheduleDialog', 'saveCrontabExpression', 'N/A', async () => {
      h.assert(JSON.stringify(await jobs.locator('#minute').evaluate(select => Array.from(select.selectedOptions, option => option.value))) === JSON.stringify(['15', '45']),
        'The schedule minute selection was lost after refusal');
      h.assert(await jobs.locator('#hour').inputValue() === '3', 'The schedule hour was lost after refusal');
      h.assert(sql.value('SELECT cronExpression IS NULL FROM OscarJob WHERE id=?', [jobId]) === '1',
        'The controlled refusal changed the stored schedule');
    });
    await clickAwaiting(isRest('saveCrontabExpression'), dialogButton(jobs, 'scheduleDialog', 'Save'));
    await expectValue(sql, `SELECT cronExpression FROM OscarJob WHERE id=${jobId}`, '0 15,45 3 * * *',
      'The schedule dialog did not store the chosen cron expression');
    await jobRow().locator('i.fa-calendar.blue').waitFor({timeout: TIMEOUT});
    h.assert(sql.value(`SELECT enabled FROM OscarJob WHERE id=${jobId}`) === '0', 'Scheduling enabled the job');
    h.assert((await jobRow().locator('td').nth(5).innerText()).trim() === 'N/A', 'A disabled job shows a planned run');
  });
  await s.step('editing the job by name reloads it and updates the same disabled row', async () => {
    const loaded = admin.waitForResponse(isRest(`job/${jobId}`, 'GET'), {timeout: TIMEOUT});
    await jobRow().getByRole('link', {name: jobName, exact: true}).click();
    h.assert((await loaded).status() === 200, 'The job editor could not load the stored job');
    await jobs.locator('#new-job').waitFor({state: 'visible', timeout: TIMEOUT});
    await jobs.waitForFunction(id => document.getElementById('jobId').value === String(id), jobId, {timeout: TIMEOUT});
    h.assert(await jobs.locator('#jobName').inputValue() === jobName && await jobs.locator('#jobType').inputValue() === String(typeId)
      && await jobs.locator('#jobProvider').inputValue() === provider && !(await jobs.locator('#jobEnabled').isChecked()),
    'The job editor did not reload the stored values');
    await jobs.locator('#jobDescription').fill(`${marker} edited disabled fixture`);
    await refuseSaveAsSignIn(jobs, 'new-job', 'saveJob', `${marker} disabled fixture`, async () => {
      h.assert(await jobs.locator('#jobDescription').inputValue() === `${marker} edited disabled fixture`,
        'The edited description was lost after refusal');
      h.assert(sql.value('SELECT description FROM OscarJob WHERE id=?', [jobId]) === `${marker} disabled fixture`,
        'The controlled refusal changed the stored job');
    });
    await clickAwaiting(isRest('saveJob'), dialogButton(jobs, 'new-job', 'Save Job'));
    await expectValue(sql, `SELECT description FROM OscarJob WHERE id=${jobId}`, `${marker} edited disabled fixture`,
      'The job edit did not update the stored row');
    h.assert(sql.value(`SELECT CONCAT_WS('|', COUNT(*), SUM(enabled), MAX(cronExpression), MAX(oscarJobTypeId), MAX(providerNo)=${h.sqlString(provider)})
      FROM OscarJob WHERE ${ownedJob}`) === `1|0|0 15,45 3 * * *|${typeId}|1`, 'Editing duplicated, enabled, or lost fields of the job');
  });
  await s.step('reopening the schedule dialog shows the stored choice', async () => {
    await openSchedule();
    h.assert(await jobs.locator('#minute_chooser_choose').isChecked() && await jobs.locator('#hour_chooser_choose').isChecked()
      && await jobs.locator('#day_chooser_every').isChecked() && await jobs.locator('#weekday_chooser_every').isChecked(),
    'The schedule dialog did not restore which parts are chosen');
    const selected = select => jobs.locator(select).evaluate(el => [...el.selectedOptions].map(option => option.value).join(','));
    h.assert(await selected('#minute') === '15,45' && await selected('#hour') === '3' && await jobs.locator('#minute').isEnabled(),
      'The schedule dialog did not restore the stored minutes and hour');
    await dialogButton(jobs, 'scheduleDialog', 'Cancel').click();
    await jobs.locator('#scheduleDialog').waitFor({state: 'hidden', timeout: TIMEOUT});
    h.assert(sql.value(`SELECT cronExpression FROM OscarJob WHERE id=${jobId}`) === '0 15,45 3 * * *', 'Cancel changed the schedule');
  });
  await s.step('a job name containing markup is listed as literal text', async () => {
    const markupName = `${marker} <b>bold</b> job`;
    const loaded = admin.waitForResponse(isRest(`job/${jobId}`, 'GET'), {timeout: TIMEOUT});
    await jobRow().getByRole('link', {name: jobName, exact: true}).click();
    h.assert((await loaded).status() === 200, 'The job editor could not load the stored job');
    await jobs.waitForFunction(id => document.getElementById('jobId').value === String(id), jobId, {timeout: TIMEOUT});
    await jobs.locator('#jobName').fill(markupName);
    await clickAwaiting(isRest('saveJob'), dialogButton(jobs, 'new-job', 'Save Job'));
    await expectValue(sql, `SELECT name FROM OscarJob WHERE id=${jobId}`, markupName, 'The renamed job was not stored');
    await jobs.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
    await jobRow().waitFor({timeout: TIMEOUT});
    h.assert(await jobRow().locator('b').count() === 0 && (await jobRow().locator('td').nth(1).innerText()).trim() === markupName,
      'Jobs Management renders a stored job name as HTML instead of text');
  });
  await s.step('retrying a confirmed create with failed activation updates the saved job', async () => {
    const missingTypeJobName = `${marker} job with a removed type`;
    const savedJob = `${ownedJob} AND name=${h.sqlString(missingTypeJobName)}`;
    await jobs.getByRole('button', {name: 'Add New', exact: true}).click();
    await jobs.locator('#jobName').fill(missingTypeJobName);
    await jobs.locator('#jobType').selectOption(String(staleTypeId));
    await jobs.locator('#jobEnabled').check();
    sql.execute(`DELETE FROM OscarJobType WHERE id=${staleTypeId} AND ${ownedType}`);

    const save = dialogButton(jobs, 'new-job', 'Save Job');
    const created = await clickAwaiting(isRest('saveJob'), save);
    const confirmation = await created.json();
    const id = confirmation.jobs?.[0]?.id;
    h.assert(confirmation.scheduleActivation === 'FAILED' && Number(id) > jobHigh,
      'The server did not confirm the created job and failed activation');
    await jobs.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
    h.assert(await jobs.locator('#new-job').isVisible() && await save.isEnabled(),
      'The confirmed create with failed activation did not leave an editable dialog');
    h.assert(await jobs.locator('#jobId').inputValue() === String(id),
      'The dialog kept a create ID after the server confirmed the saved row');

    await jobs.locator('#jobType').selectOption(String(typeId));
    await jobs.locator('#jobEnabled').uncheck();
    const retried = await clickAwaiting(isRest('saveJob'), save);
    h.assert(new URLSearchParams(retried.request().postData()).get('job.id') === String(id),
      'The retry did not submit the confirmed job ID');
    await jobs.locator('#new-job').waitFor({state: 'hidden', timeout: TIMEOUT});
    await expectValue(sql, `SELECT COUNT(*) FROM OscarJob WHERE ${savedJob}`, '1', 'The retry created another job row');
    h.assert(sql.value(`SELECT id FROM OscarJob WHERE ${savedJob}`) === String(id),
      'The retry did not update the originally created job');
  });
  await s.step('Job Type Management creates a disabled job type and edits the same row', async () => {
    types = await openSection('Job Type Management', '/admin/ViewJobTypes', typesLoaded);
    const row = () => types.locator('#jobTypeTable tbody tr', {hasText: typeName});
    await types.getByRole('button', {name: 'Add New', exact: true}).click();
    await types.locator('#new-jobtype').waitFor({state: 'visible', timeout: TIMEOUT});
    h.assert(await types.locator('#jobTypeEnabled').isChecked(), 'A new job type does not default to enabled');
    await types.locator('#jobTypeName').fill(typeName);
    await types.locator('#jobTypeDescription').fill(`${marker} never runs`);
    await types.locator('#jobTypeClassName').fill(className);
    await types.locator('#jobTypeEnabled').uncheck();
    await clickAwaiting(isRest('saveJobType'), dialogButton(types, 'new-jobtype', 'Save Job Type'));
    const ownedCreated = `${ownedType} AND id<>${typeId}`;
    await expectValue(sql, `SELECT COUNT(*) FROM OscarJobType WHERE ${ownedCreated}`, '1', 'Exactly one job type was not stored');
    const createdId = sql.value(`SELECT id FROM OscarJobType WHERE ${ownedCreated}`);
    h.assert(sql.value(`SELECT CONCAT_WS('|', BINARY name=BINARY ${h.sqlString(typeName)}, className=${h.sqlString(className)}, enabled)
      FROM OscarJobType WHERE id=${createdId}`) === '1|1|0', 'The stored job type does not match the editor values');
    await row().waitFor({timeout: TIMEOUT});
    await types.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
    h.assert(await types.locator('#jobTypeTable tbody tr', {hasText: seedName}).count() === 1, 'The refreshed list duplicated or lost rows');
    h.assertStrictPage(s.recorder);
    await row().getByRole('link', {name: typeName, exact: true}).click();
    await types.waitForFunction(id => document.getElementById('jobTypeId').value === String(id), createdId, {timeout: TIMEOUT});
    await types.locator('#jobTypeDescription').fill(`${marker} edited never runs`);
    await clickAwaiting(isRest('saveJobType'), dialogButton(types, 'new-jobtype', 'Save Job Type'));
    await expectValue(sql, `SELECT description FROM OscarJobType WHERE id=${createdId}`, `${marker} edited never runs`,
      'The job type edit did not update the stored row');
    h.assert(sql.value(`SELECT CONCAT(COUNT(*),'|',SUM(enabled)) FROM OscarJobType WHERE ${ownedType}`) === '2|0',
      'Editing created another job type or enabled one');
    await types.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
    h.assert((await row().locator('td').nth(1).innerText()).trim() === `${marker} edited never runs`,
      'The refreshed table does not show the edited description');
    const tableState = await types.evaluate(name => {
      const table = jQuery('#jobTypeTable').DataTable();
      table.search(name).draw();
      return {
        instances: jQuery.fn.dataTable.settings.filter(setting => setting.nTable.id === 'jobTypeTable').length,
        matches: table.rows({search: 'applied'}).count(),
      };
    }, typeName);
    h.assert(tableState.instances === 1 && tableState.matches === 1,
      'The refreshed DataTable must keep one instance and exactly one searchable copy of the saved type');
    h.assertStrictPage(s.recorder);
  });
}

if (require.main === module) runWorkflow('admin-jobs', workflow, {openPatient: false});
module.exports = {workflow};
