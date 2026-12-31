#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const {runWorkflow} = require('./lib/workflow-session');
// Pick a future leap year whose next four-year return is also a leap year.
// Skipping the exceptional 2100/2200/2300 boundary keeps the explicit clinical
// examples (including the return to Feb 29) stable without implementing recurrence.
function calendarCases(now = new Date()) {
  const leap = year => year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  let year = now.getUTCFullYear() + 1;
  while (!leap(year) || !leap(year + 4)) year++;
  const y = year, common = year + 1;
  return [
    {id:'jan29', start:`${y}-01-29`, unit:'Month', every:'1', dates:[`${y}-01-29`,`${y}-02-29`,`${y}-03-29`]},
    {id:'jan30', start:`${y}-01-30`, unit:'Month', every:'1', dates:[`${y}-01-30`,`${y}-02-29`,`${y}-03-30`]},
    {id:'jan31', start:`${y}-01-31`, unit:'Month', every:'1', dates:[`${y}-01-31`,`${y}-02-29`,`${y}-03-31`,`${y}-04-30`]},
    {id:'jan31-common', start:`${common}-01-31`, unit:'Month', every:'1', dates:[`${common}-01-31`,`${common}-02-28`,`${common}-03-31`]},
    {id:'feb29-yearly', start:`${y}-02-29`, unit:'Year', every:'1', dates:[`${y}-02-29`,`${y+1}-02-28`,`${y+2}-02-28`,`${y+3}-02-28`,`${y+4}-02-29`]},
    {id:'feb29-biennial', start:`${y}-02-29`, unit:'Year', every:'2', dates:[`${y}-02-29`,`${y+2}-02-28`,`${y+4}-02-29`]},
  ];
}
const CASES = calendarCases();
async function workflow(s) {
  process.env.APPOINTMENT_DEMOGRAPHIC_NO = s.patient;
  process.env.APPOINTMENT_PROVIDER_NO = s.provider;
  const chosen=process.env.APPOINTMENT_CALENDAR_CASE;
  h.assert(!chosen||CASES.some(testCase=>['new','saved'].some(mode=>chosen===`${mode}:${testCase.id}`)),'Unknown calendar recurrence case');
  for (const testCase of CASES) for (const mode of ['new', 'saved']) {
    if(chosen&&chosen!==`${mode}:${testCase.id}`)continue;
    const now = new Date(), today = Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate());
    const distance = Math.round((Date.parse(testCase.start+'T00:00:00Z') - today) / 86400000);
    h.assert(distance > 0 && distance < 3650, 'Calendar recurrence fixtures must be future dates within ten years');
    process.env.APPOINTMENT_DAYS_AHEAD = String(distance);
    delete require.cache[require.resolve('./appointment-lifecycle-playwright-checks')];
    const f = require('./appointment-lifecycle-playwright-checks'); f.initMysqlDefaults();
    let active=true;
    const cleanup=()=>{if(!active)return;let failure;try{f.initMysqlDefaults();f.cleanupRows();}catch(error){failure=error;}finally{try{f.cleanupMysqlDefaults();}catch(error){failure=failure||error;}}if(failure)throw failure;active=false;};
    s.cleanup(cleanup);
    await s.step(`${mode} ${testCase.unit} interval ${testCase.every} from ${testCase.start} retains calendar boundaries`, async () => {
      await f.openDaySheet(s.schedule);
      let source, page;
      if (mode === 'saved') {
        source = await f.bookFromSlot(s.context, s.schedule);
        page = await f.openEditPopup(s.context, s.schedule, source.id);
        await Promise.all([page.waitForEvent('domcontentloaded'), page.locator('#repeatButton').click()]);
      } else {
        page = await f.openBookingForm(s.context, s.schedule);
        await page.locator('#reason').fill(f.bookedReason); await page.locator('textarea[name="notes"]').fill(f.bookedNotes);
        await Promise.all([page.waitForEvent('domcontentloaded'), page.locator('#apptRepeatButton').click()]);
      }
      await page.locator('#endDate').waitFor({state: 'visible'});
      const priorDate = new Date(Date.parse(testCase.start+'T12:00:00Z') - 86400000).toISOString().slice(0, 10);
      await ui.pickDate(page, page.locator('#endDate'), priorDate,{maxMonthSteps:180});
      await page.locator(`#dateUnit${testCase.unit}`).check();
      await page.locator('select[name="everyNum"]').selectOption(testCase.every);
      async function submit() {
        const posts=[],onRequest=request=>{if(request.method()==='POST'&&request.frame()===page.mainFrame())posts.push(new URL(request.url()).pathname);};
        page.on('request',onRequest);
        try {
        const [response] = await Promise.all([
          page.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/appointment/appointmenteditrepeatbookingAdd')),
          page.getByRole('button', {name: 'Create repeats', exact: true}).click(),
        ]);
        h.assert(response.status() === 200, `Recurrence returned HTTP ${response.status()}`);
        await page.locator('#recurrence-result').waitFor({state: 'visible'});
        return page.locator('#recurrence-result').innerText();
        } catch(error) {console.error(JSON.stringify(h.buildFailureDetails(f.recorder)));throw new Error(`${error.message}; recurrence POST paths=${JSON.stringify(posts)}, action=${await page.locator('form[name="groupappt"]').getAttribute('action',{timeout:500}).catch(()=>'absent')}, page=${new URL(page.url()).pathname}`);}finally{page.off('request',onRequest);}
      }
      h.assert(/end date on or after/i.test(await submit()), 'Invalid end date was not explained');
      h.assert(f.stampedAppointments().length === (mode === 'saved' ? 1 : 0), 'Rejected recurrence wrote rows');
      await ui.pickDate(page, page.locator('#endDate'), testCase.dates.at(-1),{maxMonthSteps:180});
      await submit();
      const rows = f.stampedAppointments();
      h.assert(JSON.stringify(rows.map(row => row.date).sort()) === JSON.stringify(testCase.dates), 'Calendar recurrence dates/count differ from the original-date rule');
      h.assert(rows.every(row => row.provider === s.provider && row.demographic === s.patient
        && row.reason === f.bookedReason && row.notes === f.bookedNotes
        && row.startTime === rows[0].startTime && row.endTime === rows[0].endTime), 'Repeats lost patient, provider, times or details');
      if (source) h.assert(rows.some(row => row.id === source.id && row.date === source.date), 'Recurring creation replaced its source booking');
      // Success replaces the editor with a Close button. Re-enter recurrence
      // from its real saved appointment before attempting duplicate creation.
      await page.close();
      page=await f.openEditPopup(s.context,s.schedule,rows.find(row=>row.date===testCase.start).id);
      await Promise.all([page.waitForEvent('domcontentloaded'),page.locator('#repeatButton').click()]);
      await ui.pickDate(page,page.locator('#endDate'),testCase.dates.at(-1),{maxMonthSteps:180});
      await page.locator(`#dateUnit${testCase.unit}`).check();
      await page.locator('select[name="everyNum"]').selectOption(testCase.every);
      h.assert(/No appointments created: repeats already exist/.test(await submit()),'Duplicate recurrence was not explained');
      h.assert(f.stampedAppointments().length === rows.length, 'Repeated submission created duplicates');
      await page.close(); await f.openDaySheet(s.schedule);
      h.assert(await s.schedule.locator(`a.apptLink[onclick*="appointment_no=${rows[0].id}"]`).count() > 0, 'The original day sheet lost its booking');
      h.assertStrictPage(f.recorder);
      cleanup();
    });
  }
}
if (require.main === module) runWorkflow('appointment-calendar-recurrence', workflow, {openPatient: true, openMaster: false});
module.exports = {workflow, CASES, calendarCases};
