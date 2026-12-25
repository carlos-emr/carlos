#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Schedule administration settings end to end. Implements coverage plan §2.3
 * `schedule-admin-settings`.
 *
 * User path: Schedule ▸ Administration ▸ Schedule Management ▸ Schedule Setting (admin iframe)
 * ▸ Holiday Setting popup (schedule/HolidaySetting) and Template Code Setting popup
 * (schedule/TemplateCodeSetting); ▸ provider selector ▸ week setting ▸ template list preview
 * (schedule/DisplayTemplate) ▸ Next ▸ calendar ▸ day popup (schedule/DatePopup ▸
 * schedule/DateSave); ▸ Appointment Status Setting (appointment/apptStatusSetting) ▸ Edit /
 * Disable / Enable; ▸ Appointment Type List (appointment/appointmentTypeAction) ▸ Save / Edit /
 * Delete; Schedule ▸ slot ▸ Add Appointment popup ▸ Type menu offers the owned type.
 *
 * Asserts the `scheduleholiday`, `scheduletemplatecode`, `scheduledate`, `appointment_status` and
 * `appointmentType` rows after each save/delete, the validation alerts, the preview and calendar
 * rendering of the owned code and holiday, that Template Code Setting's Save adds the second case of
 * a letter beside the first and its Edit, Save and Delete act on the code in the case they name
 * (#6920, #7346), and that GET
 * cannot reach any of the mutators.
 * Fixtures: a throwaway login (doctor + an owned role holding _admin.schedule; the seeded admin
 * role carries _site_access_privacy; #4528 stopped that hiding Holiday/Template Code Setting) with one seeded day
 * template, an unused template code character, a lower- and upper-case pair of a letter unused in
 * both cases (added through the form, removed by the step and in cleanup), a holiday on a free far-future date, and a marker
 * appointment type. One editable appointment
 * status is snapshotted, changed through the UI and restored (run with EXCLUSIVE=1: the status
 * label/colour is clinic-wide). Cleanup deletes only rows carrying the marker or owned keys.
 */
const { authenticatedProbe } = require('./lib/authenticated-probe');
const {randomInt} = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const {revealAuditLink} = require('./lib/playwright-link-audit');
const {bundleMessage, throwawayLoginFixture} = require('./lib/throwaway-login-fixture');
const {runWorkflow, expectValue} = require('./lib/workflow-session');

const WEEKDAYS = ['sun', 'mon', 'tue', 'wed', 'thu', 'fri', 'sat'];
// Never a code already present in either case: the column compares case-insensitively.
const CODE_CANDIDATES = ['Q', 'Z', 'X', 'Y', 'J', 'K', '7', '8', '9', '0', '4', '5'];
// Letters for the lower- and upper-case pair the case step owns: free in both cases.
const TWIN_CANDIDATES = ['W', 'V', 'U', 'G', 'F', 'N', 'M', 'L', 'H', 'R', 'T', 'P'];
const LABEL = {
  save: bundleMessage('schedule.scheduleholidaysetting.btnSave', 'Save'),
  delete: bundleMessage('schedule.scheduleholidaysetting.btnDelete', 'Delete'),
  holidayAlert: bundleMessage('schedule.scheduleholidaysetting.msgCheckInput', 'Please check your input!!!'),
  codeAlert: bundleMessage('schedule.scheduletemplatecodesetting.msgCheckInput', 'Please check your input!!!'),
  codeEdit: bundleMessage('schedule.scheduletemplatecodesetting.btnEdit', 'Edit'),
  codeSave: bundleMessage('schedule.scheduletemplatecodesetting.btnSave', 'Save'),
  codeDelete: bundleMessage('schedule.scheduletemplatecodesetting.btnDelete', 'Delete'),
  dateSave: bundleMessage('schedule.scheduledatepopup.btnSave', 'Save'),
  disable: bundleMessage('admin.appt.status.mgr.label.disable', 'Disable'),
  enable: bundleMessage('admin.appt.status.mgr.label.enableAction', 'Enable'),
};
// The date popup's label from the moment its Save is pressed: its save answer closes it at once.
const CLOSING_DATE_POPUP = 'schedule-date-popup-closing';

/** Open a left-nav admin section through its .xlink into the shell's iframe. */
async function openAdminSection(admin, relSuffix, readySelector) {
  const link = admin.locator(`a.xlink[rel$="${relSuffix}"]`).first();
  await revealAuditLink(admin, link, 20000);
  const path = relSuffix.split('?')[0];
  // Armed before the click: re-opening the same section must yield the NEW document.
  const loaded = admin.waitForEvent('framenavigated', {
    predicate: frame => frame !== admin.mainFrame() && new URL(frame.url()).pathname.endsWith(path), timeout: 20000,
  });
  loaded.catch(() => {});
  await link.click({timeout: 20000});
  const frame = await loaded;
  await frame.waitForLoadState('domcontentloaded', {timeout: 20000}).catch(() => {});
  await frame.locator(readySelector).first().waitFor({timeout: 20000});
  await h.assertNotErrorPage(frame, relSuffix);
  return frame;
}

/** Click something inside an admin iframe that navigates that iframe, and wait for it. */
async function frameNavigation(admin, frame, action) {
  const navigated = admin.waitForEvent('framenavigated', {predicate: candidate => candidate === frame, timeout: 20000});
  navigated.catch(() => {});
  await action();
  await navigated;
  await frame.waitForLoadState('domcontentloaded', {timeout: 20000}).catch(() => {});
}

async function navigates(page, action) {
  await Promise.all([page.waitForEvent('domcontentloaded', {timeout: 20000}), action()]);
  await h.assertNotErrorPage(page, 'popup after submit');
}

async function workflow(s) {
  const {sql, marker, provider, recorder} = s;
  const hex = marker.slice(-16);
  const q = h.sqlString;
  // ---- fixtures -----------------------------------------------------------------------------
  const code = CODE_CANDIDATES.find(candidate => sql.value(`SELECT COUNT(*) FROM scheduletemplatecode WHERE code=${q(candidate)}`) === '0');
  if (!code) throw new h.SkipCheck('Every candidate template code character is already defined');
  const codeDesc = marker;
  const codeColor = '#C0FFEE';
  const templateName = `PW${hex.slice(0, 12)}`;
  const typeName = marker;
  // A free far-future weekday, 15 months out, for the holiday and the one-day schedule change.
  const [[target, , targetMonth, targetDay, weekday]] = sql.rows(`SELECT d, YEAR(d), MONTH(d), DAY(d), DAYOFWEEK(d) FROM (
      SELECT DATE_ADD(DATE_ADD(LAST_DAY(DATE_ADD(CURDATE(), INTERVAL 14 MONTH)), INTERVAL 1 DAY), INTERVAL ${randomInt(9, 19)} DAY) d) x`);
  let holidayDate = target;
  let day = Number(targetDay);
  for (let i = 0; i < 7 && (['1', '7'].includes(sql.value(`SELECT DAYOFWEEK(${q(holidayDate)})`))
    || sql.value(`SELECT COUNT(*) FROM scheduleholiday WHERE sdate=${q(holidayDate)}`) !== '0'); i++) {
    day += 1;
    holidayDate = sql.value(`SELECT DATE_ADD(${q(target)}, INTERVAL ${day - Number(targetDay)} DAY)`);
  }
  h.assert(sql.value(`SELECT COUNT(*) FROM scheduleholiday WHERE sdate=${q(holidayDate)}`) === '0', 'No free far-future holiday date was found');
  h.assert(weekday && Number(targetMonth) >= 1, 'The database did not compute the far-future date');
  const holidayName = `${marker} holiday`;
  const dayName = WEEKDAYS[Number(sql.value(`SELECT DAYOFWEEK(${q(holidayDate)})`)) - 1];
  const statusRow = sql.rows(`SELECT id,status,description,color,active FROM appointment_status
    WHERE editable=1 AND active=1 AND status IN ('f','e','d','b','a') ORDER BY status DESC LIMIT 1`)[0];
  if (!statusRow) throw new h.SkipCheck('No editable active custom appointment status is available');
  const [statusId, statusCode, statusDesc, statusColor] = statusRow;
  const statusSnapshot = () => JSON.stringify(sql.rows(`SELECT description,color,active FROM appointment_status WHERE id=${Number(statusId)}`));
  const originalStatus = statusSnapshot();
  const fixture = throwawayLoginFixture({sql, marker, provider, testUser: s.config.testUser});
  // The throwaway is a doctor plus an owned schedule-administrator role, so the check owns its
  // privileges. The role deliberately has no _site_access_privacy: the seeded admin's does not hide
  // Holiday/Template Code Setting since #4528, which the unit test on the JSP pins.
  const role = `PW${hex}`;
  let owner = null;
  // Cleanups run in reverse: settings rows go before the throwaway login.
  s.cleanup(() => fixture.cleanup());
  s.cleanup(() => {
    const statements = [
      `DELETE FROM scheduleholiday WHERE sdate=${q(holidayDate)} AND holiday_name LIKE ${q(`${marker}%`)}`,
      `DELETE FROM scheduletemplatecode WHERE code=${q(code)} AND description LIKE ${q(`${marker}%`)}`,
      `DELETE FROM appointmentType WHERE name=${q(typeName)}`,
      `UPDATE appointment_status SET description=${q(statusDesc)},color=${q(statusColor)},active=${Number(statusRow[4])} WHERE id=${Number(statusId)}`,
      `DELETE FROM secObjPrivilege WHERE roleUserGroup=${q(role)}`,
      `DELETE FROM secRole WHERE role_name=${q(role)}`,
    ];
    if (owner) {
      for (const table of ['scheduletemplate', 'scheduledate', 'rschedule']) statements.push(`DELETE FROM ${table} WHERE provider_no=${q(owner)}`);
      statements.push(`DELETE FROM ProviderPreference WHERE providerNo=${q(owner)}`);
    }
    sql.execute(statements.join(';'));
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM scheduleholiday WHERE sdate=${q(holidayDate)} AND holiday_name LIKE ${q(`${marker}%`)})
      + (SELECT COUNT(*) FROM scheduletemplatecode WHERE description LIKE ${q(`${marker}%`)})
      + (SELECT COUNT(*) FROM appointmentType WHERE name=${q(typeName)})
      + (SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup=${q(role)})
      + (SELECT COUNT(*) FROM secRole WHERE role_name=${q(role)})
      + (SELECT COUNT(*) FROM ProviderPreference WHERE providerNo=${q(owner || '')})
      + (SELECT COUNT(*) FROM scheduletemplate WHERE provider_no=${q(owner || '')})
      + (SELECT COUNT(*) FROM scheduledate WHERE provider_no=${q(owner || '')})
      + (SELECT COUNT(*) FROM rschedule WHERE provider_no=${q(owner || '')})`) === '0', 'Owned schedule settings rows were not removed');
    h.assert(statusSnapshot() === originalStatus, 'The appointment status was not restored to its snapshot');
  });
  fixture.create();
  owner = fixture.providerNo;
  h.assert(sql.value(`SELECT COUNT(*) FROM secUserRole WHERE provider_no=${q(owner)} AND role_name='doctor'`) === '1',
    'The test login is not a doctor, so the throwaway has no appointment rights');
  h.assert(sql.value(`SELECT COUNT(*) FROM secRole WHERE role_name=${q(role)}`) === '0', 'The owned role already exists');
  const timecode = '_'.repeat(36) + code.repeat(8) + '_'.repeat(52);
  sql.execute(`DELETE FROM secUserRole WHERE provider_no=${q(owner)} AND role_name<>'doctor';
    INSERT INTO secRole (role_name,description) VALUES (${q(role)},${q(`${marker} schedule admin`)});
    INSERT INTO secObjPrivilege (roleUserGroup,objectName,privilege,priority,provider_no) VALUES (${q(role)},'_admin.schedule','x',0,${q(provider)});
    INSERT INTO secUserRole (provider_no,role_name,orgcd,activeyn,lastUpdateDate)
      SELECT provider_no,${q(role)},orgcd,1,NOW() FROM secUserRole WHERE provider_no=${q(owner)} AND role_name='doctor';
    INSERT INTO ProviderPreference (providerNo,startHour,endHour,everyMin,myGroupNo,colourTemplate,printQrCodeOnPrescriptions,
      lastUpdated,appointmentScreenLinkNameDisplayLength,defaultDoNotDeleteBilling)
      VALUES (${q(owner)},8,18,15,${q(owner)},'deepblue',0,NOW(),20,0);
    INSERT INTO scheduletemplate (provider_no,name,summary,timecode) VALUES (${q(owner)},${q(templateName)},${q(`${marker} day`)},${q(timecode)})`);
  h.assert(sql.value(`SELECT COUNT(*) FROM scheduletemplate WHERE provider_no=${q(owner)}`) === '1', 'The owned day template was not seeded');
  h.assert(sql.value(`SELECT COUNT(*) FROM secUserRole WHERE provider_no=${q(owner)}`) === '2', 'The throwaway roles were not set');

  // ---- administration shell, as the throwaway ---------------------------------------------------
  const context = await h.newContext(s.context.browser(), s.config);
  context.setDefaultTimeout(20000);
  context.on('page', page => h.wireStrictPage(page, 'schedule-admin', recorder));
  const schedule = await h.login(context, {...s.config, testUser: fixture.username}, recorder, {label: 'throwaway-login'});
  const landing = schedule.url();
  const {page: admin, isPopup} = await ui.clickOpensPopupOrNavigates(schedule, schedule.locator('#admin-panel,#admin2').first(),
    {context, recorder, label: 'administration', timeout: 20000});
  let daySheet = schedule;
  if (!isPopup) {
    // The schedule navigation preference opened Administration in this tab; the day sheet
    // is the login landing route, so reopen it in a tab of its own (as my-groups does).
    // providercontrol renders an empty document without the landing parameters, so reuse the
    // exact URL the login landed on.
    daySheet = await context.newPage();
    await daySheet.goto(landing, {waitUntil: 'domcontentloaded'});
    await daySheet.locator('a.adhour').first().waitFor({timeout: 20000});
    await h.assertNotErrorPage(daySheet, 'day sheet');
  }
  const scheduleSetting = () => openAdminSection(admin, '/schedule/TemplateSetting', 'select[name="provider_no"]');
  const popupFrom = (frame, selector, label) => ui.clickOpensPopup(admin, frame.locator(selector).first(),
    {context, recorder, label, timeout: 20000});

  async function holidayPopupAtTarget() {
    const frame = await scheduleSetting();
    const popup = await popupFrom(frame, 'a[onclick*="/schedule/HolidaySetting"]', 'holiday-setting');
    await popup.locator('input[name="holiday_name"]').waitFor();
    await walkToMonth(popup, action => navigates(popup, action), 'Holiday Setting');
    return popup;
  }
  const [hYear, hMonth, hDay] = holidayDate.split('-').map(Number);
  /** Both calendars step one month per "next month" link and title the month as yyyy-M. */
  async function walkToMonth(page, navigate, label) {
    const want = `${hYear}-${hMonth}`;
    for (let i = 0; i < 30 && (await page.locator('span.title').first().innerText()).trim() !== want; i++) {
      await navigate(() => page.locator('a[href*="delta=1&bFirstDisp=0"]').first().click());
    }
    h.assert((await page.locator('span.title').first().innerText()).trim() === want, `${label} did not reach the target month`);
  }
  const holidayBox = popup => popup.locator(`input[type="checkbox"][name="sdate_${hMonth}_${hDay}"]`);
  const holidayRows = () => sql.rows(`SELECT holiday_name FROM scheduleholiday WHERE sdate=${q(holidayDate)}`);

  await s.step('Holiday Setting refuses an empty name, then saves the owned far-future holiday', async () => {
    const popup = await holidayPopupAtTarget();
    await holidayBox(popup).check();
    const seen = await h.withExpectedDialogs(popup, async () => {
      await popup.locator(`input[type="button"][value="${LABEL.save}"]`).click();
    });
    h.assert(seen.length === 1 && seen[0].text === LABEL.holidayAlert, 'An empty holiday name did not raise exactly the validation alert');
    h.assert(holidayRows().length === 0, 'A refused holiday save wrote a row');
    await popup.locator('input[name="holiday_name"]').fill(holidayName);
    await navigates(popup, () => popup.locator(`input[type="button"][value="${LABEL.save}"]`).click());
    h.assert(JSON.stringify(holidayRows()) === JSON.stringify([[holidayName]]), 'The holiday row was not saved with the typed name');
    h.assert((await holidayBox(popup).locator('xpath=..').innerText()).includes(holidayName), 'The saved holiday is not shown on its calendar day');
    await popup.close();
  });

  const codeRow = () => sql.rows(`SELECT code,description,duration,color,confirm,bookinglimit FROM scheduletemplatecode
    WHERE description LIKE ${q(`${marker}%`)}`);
  async function codePopup() {
    const frame = await scheduleSetting();
    const popup = await popupFrom(frame, 'a[onclick*="/schedule/TemplateCodeSetting"]', 'template-code-setting');
    await popup.locator('form[name="addtemplatecode"] #code').waitFor();
    return popup;
  }
  async function editCode(popup, value) {
    await popup.locator('form[name="deletetemplatecode"] select[name="code"]').selectOption(value);
    await navigates(popup, () => popup.locator(`form[name="deletetemplatecode"] input[type="submit"][value="${LABEL.codeEdit}"]`).click());
  }
  const saveCode = popup => popup.locator(`form[name="addtemplatecode"] input[type="button"][value="${LABEL.codeSave}"]`);

  await s.step('Template Code Setting refuses a non-numeric booking limit, saves the owned code and reloads it for Edit', async () => {
    const popup = await codePopup();
    const form = popup.locator('form[name="addtemplatecode"]');
    await form.locator('#code').fill(code);
    await form.locator('#description').fill(codeDesc);
    await form.locator('#duration').fill('20');
    await form.locator('#color').fill(codeColor);
    await form.locator('#bookinglimit').fill('two');
    await form.locator('input[name="confirm"][value="No"]').check();
    const seen = await h.withExpectedDialogs(popup, async () => { await saveCode(popup).click(); });
    h.assert(seen.length === 1 && seen[0].text === LABEL.codeAlert, 'A non-numeric booking limit did not raise exactly the validation alert');
    h.assert(codeRow().length === 0, 'A refused template code save wrote a row');
    await form.locator('#bookinglimit').fill('2');
    await navigates(popup, () => saveCode(popup).click());
    h.assert(JSON.stringify(codeRow()) === JSON.stringify([[code, codeDesc, '20', codeColor, 'No', '2']]),
      'The template code row does not hold the typed code, description, duration, colour, limit type and booking limit');
    await editCode(popup, code);
    h.assert(await form.locator('#code').inputValue() === code && await form.locator('#description').inputValue() === codeDesc
      && await form.locator('#duration').inputValue() === '20' && await form.locator('#color').inputValue() === codeColor
      && await form.locator('#bookinglimit').inputValue() === '2'
      && await form.locator('input[name="confirm"][value="No"]').isChecked(), 'Edit did not reload the saved template code');
    await popup.close();
  });

  let settingFrame;
  await s.step('the week-setting template list previews the owned template in the owned code\'s colour and description', async () => {
    // ProviderDao.getActiveProviders() is a five-minute Spring cache evicted only by provider
    // admin writes, so a provider row seeded by SQL appears once the entry expires.
    const deadline = Date.now() + 330000;
    settingFrame = await scheduleSetting();
    while (await settingFrame.locator(`select[name="provider_no"] option[value="${owner}"]`).count() === 0) {
      h.assert(Date.now() < deadline, 'Schedule Setting never offered the owned provider');
      await new Promise(resolve => setTimeout(resolve, 15000));
      settingFrame = await scheduleSetting();
    }
    await frameNavigation(admin, settingFrame, () => settingFrame.locator('select[name="provider_no"]').selectOption(owner));
    h.assert(/\/schedule\/TemplateApplying/.test(settingFrame.url()), 'Selecting the provider did not open the week setting step');
    const option = settingFrame.locator(`select[name="mytemplate"] option[value="${templateName}"]`);
    h.assert(await option.count() === 1, 'The week setting does not list the provider\'s day template');
    const [preview] = await Promise.all([
      admin.waitForResponse(r => new URL(r.url()).pathname.endsWith('/schedule/DisplayTemplate')),
      option.click(),
    ]);
    h.assert(preview.status() === 200, `The template preview answered HTTP ${preview.status()}`);
    const cells = settingFrame.locator(`#template td[title="${codeDesc}"]`);
    await cells.first().waitFor({timeout: 20000});
    h.assert(await cells.count() === 8, 'The preview did not paint exactly the eight owned-code slots');
    h.assert((await cells.first().getAttribute('bgcolor')) === codeColor && (await cells.first().innerText()).trim() === code,
      'The preview does not show the owned code in its colour');
  });

  const deferred = {};
  const dateRows = (where = '1=1') => sql.rows(`SELECT available,hour,status FROM scheduledate WHERE provider_no=${q(owner)}
    AND sdate=${q(holidayDate)} AND ${where} ORDER BY id`);
  await s.step('the calendar step shows the owned holiday and the date popup saves that day as unavailable', async () => {
    const f = settingFrame;
    for (const [name, value] of [['syear', hYear], ['smonth', hMonth], ['sday', 1], ['eyear', hYear], ['emonth', hMonth], ['eday', 28]]) {
      await f.locator(`input[name="${name}"]`).fill(String(value));
    }
    await f.locator('select[name="mytemplate"]').selectOption(templateName);
    await f.locator(`input[name="check${dayName}"]`).check();
    await f.locator(`input[name="${dayName}to1"]`).click();
    await frameNavigation(admin, f, () => f.locator('input[type="submit"]').first().click());
    h.assert(/\/schedule\/CreateDate/.test(f.url()), 'Next did not advance to the calendar step');
    h.assert(JSON.stringify(dateRows()) === JSON.stringify([['1', templateName, 'A']]), 'The week setting did not schedule the owned template on the target day');
    await walkToMonth(f, action => frameNavigation(admin, f, action), 'The calendar step');
    const cell = f.locator(`a[onclick*="/schedule/DatePopup"][onclick*="&day=${hDay}&"]`);
    const cellText = await cell.innerText();
    h.assert(cellText.includes(holidayName) && cellText.includes(templateName), 'The calendar day does not show the owned holiday and template');
    const popup = await ui.clickOpensPopup(admin, cell, {context, recorder, label: 'schedule-date-popup', timeout: 20000});
    await popup.locator('select[name="hour"]').waitFor();
    h.assert(await popup.locator('input[name="available"][value="1"]').isChecked(), 'The date popup did not load the day as available');
    // Observed here, asserted in the last step so every other step is proven first.
    deferred.datePopupHour = await popup.locator('select[name="hour"]').inputValue();
    await popup.locator('select[name="hour"]').selectOption(templateName);
    await popup.locator('input[name="available"][value="0"]').check();
    const reloaded = admin.waitForEvent('framenavigated', {predicate: candidate => candidate === f, timeout: 20000});
    reloaded.catch(() => {});
    // DateSave's answer closes the popup at once, which can abandon its logout broadcast script load. The popup
    // is labelled apart for the save, so only its own proven-abandoned script loads are excused.
    h.relabelStrictPage(popup, CLOSING_DATE_POPUP);
    const since = recorder.requestFailures.length;
    await popup.locator(`input[type="button"][value="${LABEL.dateSave}"]`).click();
    await popup.waitForEvent('close', {timeout: 20000}).catch(() => {});
    h.assert(popup.isClosed(), 'The date popup did not close after saving');
    h.excuseAbandonedScriptLoads(recorder, since, CLOSING_DATE_POPUP);
    await reloaded;
    h.assert(JSON.stringify(dateRows()) === JSON.stringify([['1', templateName, 'D'], ['0', templateName, 'A']]),
      'DateSave did not supersede the day with an unavailable entry');
    await h.assertNotErrorPage(f, 'calendar after the date popup saved');
  });

  await s.step('the date popup reloads the saved manual override and its template', async () => {
    const cell = settingFrame.locator(`a[onclick*="/schedule/DatePopup"][onclick*="&day=${hDay}&"]`);
    const popup = await ui.clickOpensPopup(admin, cell, {context, recorder, label: 'manual-date-popup', timeout: 20000});
    await popup.locator('select[name="hour"]').waitFor();
    h.assert(await popup.locator('input[name="available"][value="0"]').isChecked(),
      'The saved unavailable override did not reload');
    h.assert(await popup.locator('select[name="hour"]').inputValue() === templateName,
      'The manual override lost its template');
    h.assert(JSON.stringify(dateRows()) === JSON.stringify([['1', templateName, 'D'], ['0', templateName, 'A']]),
      'Opening the manual override changed its schedule rows');
    await popup.close();
  });

  await s.step('the date popup prefers the manual override when a newer generated row is also active', async () => {
    // Only the owned provider/date is touched; workflow cleanup also removes this row after a failure.
    const duplicateId = sql.value(`INSERT INTO scheduledate (sdate,provider_no,available,priority,reason,hour,creator,status)
      SELECT sdate,provider_no,'1','b',reason,hour,creator,'A' FROM scheduledate
      WHERE provider_no=${q(owner)} AND sdate=${q(holidayDate)} AND status='D' ORDER BY id LIMIT 1;
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(duplicateId) && dateRows("status='A'").length === 2,
      'The duplicate active-day fixture was not created');
    const cell = settingFrame.locator(`a[onclick*="/schedule/DatePopup"][onclick*="&day=${hDay}&"]`);
    const popup = await ui.clickOpensPopup(admin, cell, {context, recorder, label: 'duplicate-date-popup', timeout: 20000});
    await popup.locator('select[name="hour"]').waitFor();
    h.assert(await popup.locator('input[name="available"][value="0"]').isChecked()
      && await popup.locator('select[name="hour"]').inputValue() === templateName,
      'A duplicate generated day hid the manual override');
    await popup.close();
    sql.execute(`DELETE FROM scheduledate WHERE id=${Number(duplicateId)} AND provider_no=${q(owner)}`);
  });

  await s.step('Holiday Setting deletes the owned holiday', async () => {
    const popup = await holidayPopupAtTarget();
    await holidayBox(popup).check();
    await navigates(popup, () => popup.locator(`input[type="button"][value="${LABEL.delete}"]`).click());
    h.assert(holidayRows().length === 0, 'Delete did not remove the holiday row');
    h.assert(!(await holidayBox(popup).locator('xpath=..').innerText()).includes(holidayName), 'The deleted holiday is still shown');
    await popup.close();
  });

  await s.step('Template Code Setting deletes the owned code', async () => {
    const popup = await codePopup();
    await editCode(popup, code);
    await navigates(popup, () => popup.locator(`form[name="addtemplatecode"] input[type="button"][value="${LABEL.codeDelete}"]`).click());
    h.assert(codeRow().length === 0, 'Delete did not remove the template code row');
    h.assert(await popup.locator(`form[name="deletetemplatecode"] select[name="code"] option[value="${code}"]`).count() === 0,
      'The deleted code is still offered');
    await popup.close();
  });

  await s.step('Template Code Setting keeps the two cases of a letter apart: Save adds the second, Edit, Save and Delete act on the one named (#6920, #7346)', async () => {
    // Clinics give the two cases of a letter different meanings (the seed has s for 15 minutes and
    // S for 30), but the column compares case-insensitively, so the database answers both rows.
    // A lookup that took the first row found the lower case for both: saving the upper case
    // overwrote the lower one, and Edit and Delete of the upper case reached the lower one.
    // Both codes are added through the form: the code list is a 30-minute application cache that
    // only the application's own writes evict, so rows seeded by SQL would not be offered.
    const letter = TWIN_CANDIDATES.find(candidate => candidate !== code.toUpperCase()
      && sql.value(`SELECT COUNT(*) FROM scheduletemplatecode WHERE code=${q(candidate)}`) === '0');
    if (!letter) throw new h.SkipCheck('Every candidate letter is already a template code in one of its cases');
    const lower = letter.toLowerCase();
    const twinRows = () => sql.rows(`SELECT code,description,duration FROM scheduletemplatecode
      WHERE code=${q(letter)} AND description LIKE ${q(`${marker}%`)} ORDER BY id`);
    s.cleanup(() => {
      sql.execute(`DELETE FROM scheduletemplatecode WHERE code=${q(letter)} AND description LIKE ${q(`${marker}%`)}`);
      h.assert(twinRows().length === 0, 'The owned template code twins were not removed');
    });

    const popup = await codePopup();
    const form = popup.locator('form[name="addtemplatecode"]');
    async function addCode(value, description, duration) {
      await form.locator('#code').fill(value);
      await form.locator('#description').fill(description);
      await form.locator('#duration').fill(duration);
      await form.locator('#color').fill(codeColor);
      await form.locator('#bookinglimit').fill('1');
      await form.locator('input[name="confirm"][value="No"]').check();
      await navigates(popup, () => saveCode(popup).click());
    }
    await addCode(lower, `${marker} lower`, '15');
    h.assert(JSON.stringify(twinRows()) === JSON.stringify([[lower, `${marker} lower`, '15']]),
      `Save did not add the owned ${lower} code: ${JSON.stringify(twinRows())}`);
    await addCode(letter, `${marker} upper`, '30');
    h.assert(JSON.stringify(twinRows()) === JSON.stringify([[lower, `${marker} lower`, '15'], [letter, `${marker} upper`, '30']]),
      `Saving ${letter} beside ${lower} did not add a second code: ${JSON.stringify(twinRows())}`);

    await editCode(popup, letter);
    h.assert(await form.locator('#code').inputValue() === letter
      && await form.locator('#description').inputValue() === `${marker} upper`
      && await form.locator('#duration').inputValue() === '30',
    `Edit of ${letter} loaded ${JSON.stringify([await form.locator('#code').inputValue(),
      await form.locator('#description').inputValue(), await form.locator('#duration').inputValue()])}, not the ${letter} row`);

    await form.locator('#description').fill(`${marker} upper edited`);
    await navigates(popup, () => saveCode(popup).click());
    h.assert(JSON.stringify(twinRows()) === JSON.stringify([[lower, `${marker} lower`, '15'], [letter, `${marker} upper edited`, '30']]),
      `Saving ${letter} did not change only the ${letter} row: ${JSON.stringify(twinRows())}`);

    await editCode(popup, letter);
    await navigates(popup, () => popup.locator(`form[name="addtemplatecode"] input[type="button"][value="${LABEL.codeDelete}"]`).click());
    h.assert(JSON.stringify(twinRows()) === JSON.stringify([[lower, `${marker} lower`, '15']]),
      `Deleting ${letter} did not remove only the ${letter} row: ${JSON.stringify(twinRows())}`);

    await editCode(popup, lower);
    h.assert(await form.locator('#code').inputValue() === lower
      && await form.locator('#description').inputValue() === `${marker} lower`
      && await form.locator('#duration').inputValue() === '15', `Edit of ${lower} did not load the ${lower} row`);
    await navigates(popup, () => popup.locator(`form[name="addtemplatecode"] input[type="button"][value="${LABEL.codeDelete}"]`).click());
    h.assert(twinRows().length === 0, `Deleting ${lower} did not remove its row`);
    await popup.close();
  });

  await s.step('Appointment Status Setting edits a status label and colour, disables and enables it, then restores it', async () => {
    const list = () => openAdminSection(admin, '/appointment/apptStatusSetting?dispatch=view', 'table.borderAll');
    let frame = await list();
    async function edit(desc, color) {
      await frameNavigation(admin, frame, () => frame.locator(`a[href*="dispatch=modify&id=${statusId}"]`).first().click());
      h.assert(await frame.locator('#apptStatus').inputValue() === statusCode, 'The status edit form opened another status');
      await frame.locator('#apptDesc').fill(desc);
      const swatch = frame.locator('#apptColorSwatch');
      const hexField = frame.locator('#apptColor');
      const sample = await swatch.inputValue() === '#1248ab' ? '#3469bc' : '#1248ab';
      await swatch.fill(sample);
      h.assert(await hexField.inputValue() === sample, 'The colour swatch did not update the hex field');
      await hexField.fill(color);
      await hexField.blur();
      h.assert(await swatch.inputValue() === color.toLowerCase(), 'The swatch does not reflect the typed colour');
      h.assert(await hexField.inputValue() === color, 'The typed hex colour changed on blur');
      await frameNavigation(admin, frame, () => frame.locator('form input[type="submit"]').click());
      await frame.locator('table.borderAll').waitFor();
    }
    const desc = `PW${hex}`;
    await edit(desc, '#123456');
    h.assert(JSON.stringify(sql.rows(`SELECT description,color FROM appointment_status WHERE id=${Number(statusId)}`)) === JSON.stringify([[desc, '#123456']]),
      'The status label and colour were not saved');
    h.assert(await frame.locator('tr', {hasText: desc}).count() === 1, 'The status list does not show the new label');
    const toggle = label => frame.locator(`form:has(input[name="id"][value="${statusId}"]) button`, {hasText: label});
    await frameNavigation(admin, frame, () => toggle(LABEL.disable).click());
    await expectValue(sql, `SELECT active FROM appointment_status WHERE id=${Number(statusId)}`, '0', 'Disable did not deactivate the status');
    await frameNavigation(admin, frame, () => toggle(LABEL.enable).click());
    await expectValue(sql, `SELECT active FROM appointment_status WHERE id=${Number(statusId)}`, '1', 'Enable did not reactivate the status');
    frame = await list();
    await edit(statusDesc, statusColor);
    h.assert(statusSnapshot() === originalStatus, 'Editing back did not restore the status label and colour');
  });

  const typeRows = () => sql.rows(`SELECT id,name,duration,reason,notes,location,resources FROM appointmentType WHERE name=${q(typeName)}`);
  let typeFrame;
  await s.step('Appointment Type List saves the owned type and edits it', async () => {
    typeFrame = await openAdminSection(admin, '/appointment/appointmentTypeAction', '#appointmentTypeName');
    const f = typeFrame;
    await f.locator('#appointmentTypeName').fill(typeName);
    await f.locator('#appointmentTypeDuration').fill('25');
    await f.locator('#appointmentTypeReason').fill(`${marker} reason`);
    await f.locator('#appointmentTypeNotes').fill(`${marker} notes`);
    await f.locator('#appointmentTypeLocation').fill(`${marker} room`);
    await f.locator('#appointmentTypeResources').fill('PWROOM');
    await frameNavigation(admin, f, () => f.locator('form input[type="submit"]').first().click());
    let rows = typeRows();
    h.assert(rows.length === 1 && JSON.stringify(rows[0].slice(1)) === JSON.stringify([typeName, '25', `${marker} reason`,
      `${marker} notes`, `${marker} room`, 'PWROOM']), 'The appointment type row does not hold the typed values');
    await frameNavigation(admin, f, () => f.locator(`a[href*="oper=edit"][href*="no=${rows[0][0]}"]`).click());
    h.assert(await f.locator('#appointmentTypeName').inputValue() === typeName, 'Edit did not load the owned type');
    await f.locator('#appointmentTypeNotes').fill(`${marker} notes edited`);
    await f.locator('#appointmentTypeDuration').fill('30');
    await frameNavigation(admin, f, () => f.locator('form input[type="submit"]').first().click());
    rows = typeRows();
    h.assert(rows.length === 1 && rows[0][2] === '30' && rows[0][4] === `${marker} notes edited`, 'Edit did not update the type in place');
  });

  await s.step('the add-appointment form offers the owned type and fills its defaults', async () => {
    // A slot whose template code asks for no booking confirmation (empty confirm argument).
    const slot = daySheet.locator(`a.adhour[onclick*="','',"]`).first();
    const popup = await ui.clickOpensPopup(daySheet, slot, {context, recorder, label: 'add-appointment', timeout: 20000});
    await popup.locator('#type-button').waitFor({timeout: 20000});
    await popup.locator('#type-button').click();
    const item = popup.locator('#type-menu li', {hasText: typeName});
    h.assert(await item.count() === 1, 'The add form type menu does not offer the owned type');
    await item.click();
    h.assert(await popup.locator('#duration').inputValue() === '30'
      && await popup.locator('#reason').inputValue() === `${marker} reason`
      && await popup.locator('textarea[name="notes"]').inputValue() === `${marker} notes edited`
      && await popup.locator('input[name="resources"]').inputValue() === 'PWROOM'
      && await popup.locator('#type').inputValue() === typeName, 'Choosing the owned type did not fill its defaults');
    await popup.locator('#backButton').click();
    await popup.waitForEvent('close', {timeout: 20000}).catch(() => {});
    h.assert(sql.value(`SELECT COUNT(*) FROM appointment WHERE reason LIKE ${q(`${marker}%`)}`) === '0', 'Previewing the type booked an appointment');
  });

  await s.step('Appointment Type List deletes the owned type after confirmation', async () => {
    const f = typeFrame;
    const id = typeRows()[0][0];
    const seen = await h.withExpectedDialogs(admin, async () => {
      await frameNavigation(admin, f, () => f.locator(`form.delete-appointment-type:has(input[name="no"][value="${id}"]) button`).click());
    });
    h.assert(seen.length === 1 && seen[0].type === 'confirm', 'Deleting the type did not ask for confirmation exactly once');
    h.assert(typeRows().length === 0, 'Delete did not remove the appointment type');
  });

  await s.step('GET cannot save a holiday, template code, date, status or appointment type', async () => {
    const probes = [
      `/schedule/HolidaySetting?dboperation=${LABEL.save}&holiday_name=x&sdate_1_1=${holidayDate}`,
      `/schedule/TemplateCodeSetting?dboperation=${LABEL.codeSave}&code=${code}&description=x&bookinglimit=1`,
      `/schedule/DateSave?provider_no=${owner}&date=${holidayDate}&Submit=${LABEL.dateSave}&available=1&hour=${templateName}`,
      `/appointment/apptStatusSetting?dispatch=update&id=${statusId}&apptDesc=x&apptColor=%23000000`,
      `/appointment/appointmentTypeAction?oper=save&name=${encodeURIComponent(typeName)}&duration=15`,
    ];
    for (const probe of probes) {
      const response = await authenticatedProbe({context, config: s.config}, h.appUrl(s.config.baseUrl, probe), {maxRedirects: 0});
      h.assert(response.status() === 405, `GET ${probe.split('?')[0]} answered HTTP ${response.status()}`);
    }
    h.assert(holidayRows().length === 0 && codeRow().length === 0 && typeRows().length === 0
      && statusSnapshot() === originalStatus && dateRows().length === 2, 'A GET probe wrote a row');
  });

  await s.step('edit forms reload what was saved: an apostrophe code description and a generated day\'s template', async () => {
    const problems = [];
    // Assert the generated-day selection after preserving the other positive workflow checks.
    if (deferred.datePopupHour !== templateName) {
      problems.push('the date popup for a day the week setting just scheduled did not preselect that day\'s template');
    }
    const popup = await codePopup();
    const form = popup.locator('form[name="addtemplatecode"]');
    const desc = `${marker} O'Neil \"<>&`;
    await form.locator('#code').fill(code);
    await form.locator('#description').fill(desc);
    await form.locator('#bookinglimit').fill('1');
    await navigates(popup, () => saveCode(popup).click());
    h.assert(JSON.stringify(codeRow().map(r => r[1])) === JSON.stringify([desc]), 'The apostrophe description was not saved');
    await editCode(popup, code);
    if (await form.locator('#description').inputValue() !== desc) {
      problems.push('Template Code Setting Edit truncated a description containing an apostrophe');
    }
    await navigates(popup, () => popup.locator(`form[name="addtemplatecode"] input[type="button"][value="${LABEL.codeDelete}"]`).click());
    h.assert(codeRow().length === 0, 'Delete did not remove the apostrophe template code');
    await popup.close();
    h.assert(problems.length === 0, problems.join('; '));
  });
}

if (require.main === module) runWorkflow('schedule-admin-settings', workflow, {openPatient: false});
module.exports = {workflow, openAdminSection, frameNavigation, navigates};
