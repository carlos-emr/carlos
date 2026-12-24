#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * appointment-create-new-patient — issue #6918: "Create new patient" from an appointment's patient
 * search lost the booking.
 *
 * WHY THIS CHECK EXISTS. Booking a slot for someone not yet registered goes: the add-appointment popup ▸
 * patient Search ▸ no match ▸ "Create new patient". That button POSTs the slot being booked (provider,
 * date, times) and the search, but its route redirected to the add-patient form, and a redirect
 * carries only a query string, which the POST has none of. The new patient was saved and the user
 * was left on "Successful Addition" instead of back on the booking for that patient, as in OSCAR 19.
 * The route now chains to the add-patient form inside the same request, so nothing of the booking
 * or the patient's name goes into a URL on the way.
 *
 * User path: Schedule ▸ a free slot (appointment/addappointment, popup) ▸ Name: a name with no match ▸
 * Search (demographic/DemographicSearch) ▸ Create new patient (POST demographic/
 * ViewDemographicAddARecordHtm) ▸ the add-patient form ▸ Add Record ▸ back on the add-appointment
 * form for the slot, the new patient chosen.
 *
 * Asserted:
 *   1. The add-patient form carries the booking: fromAppt=1 and the slot's provider, date and times;
 *      the hand-off is a POST and neither its URL nor the form's carries the search name.
 *   2. Add Record returns to the add-appointment form for the same slot with the new patient chosen.
 *
 * Fixtures: the patient the form creates (the run marker as last name). Nothing is booked. Cleanup
 * removes that patient with its admission and any appointment rows (owned-patient.removeOwnedPatient)
 * and asserts it gone.
 *
 * Expected: PASS. Without the fix step 1 fails: the add-patient form has no fromAppt and no slot.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { removeOwnedPatient } = require('./lib/owned-patient');

const TIMEOUT = 30000;

async function workflow(s) {
  const { sql, marker, schedule } = s;
  const created = () => sql.rows(`SELECT demographic_no FROM demographic WHERE last_name=${h.sqlString(marker)}
    AND first_name='Booked'`).map(row => row[0]);
  s.cleanup(() => {
    for (const id of created()) {
      removeOwnedPatient(sql, id, marker, { extra: [['appointment', 'demographic_no'], ['admission', 'client_id']] });
    }
    h.assert(created().length === 0, 'The patient the form created was not removed');
  });
  const searchName = `${marker}Nomatch`;

  let appt;
  let slot;
  await s.step('Create new patient from a no-match search carries the booking to the add-patient form', async () => {
    const slots = schedule.locator('a.adhour');
    h.assert(await slots.count() > 0, 'No bookable time slot on the schedule day sheet');
    appt = await s.popup(schedule, slots.last(), 'add-appointment');
    await appt.waitForURL(url => url.pathname.endsWith('/appointment/addappointment'), { timeout: TIMEOUT });
    await appt.locator('form#addappt #keyword').waitFor({ state: 'visible', timeout: TIMEOUT });
    await h.assertNotErrorPage(appt, 'add-appointment form');
    const opened = new URL(appt.url()).searchParams;
    slot = Object.fromEntries(['provider_no', 'year', 'month', 'day', 'start_time'].map(key => [key, opened.get(key)]));
    h.assert(Object.values(slot).every(Boolean), `The slot opened without its provider, date or time: ${JSON.stringify(slot)}`);

    await appt.locator('#keyword').fill(searchName);
    await Promise.all([
      appt.waitForURL(url => url.pathname.endsWith('/demographic/DemographicSearch'), { timeout: TIMEOUT }),
      appt.locator('#searchBtn').click(),
    ]);
    const create = appt.locator('form[action$="/demographic/ViewDemographicAddARecordHtm"] button[type="submit"]').first();
    await create.waitFor({ state: 'visible', timeout: TIMEOUT });
    const [handoff] = await Promise.all([
      appt.waitForRequest(r => new URL(r.url()).pathname.endsWith('/demographic/ViewDemographicAddARecordHtm'), { timeout: TIMEOUT }),
      create.click(),
    ]);
    h.assert(handoff.method() === 'POST', `Create new patient sent a ${handoff.method()}`);
    const form = appt.locator('form[name="adddemographic"]');
    await form.waitFor({ state: 'attached', timeout: TIMEOUT });
    await h.assertNotErrorPage(appt, 'add-patient form');
    h.assert(!appt.url().includes(searchName) && !(await form.getAttribute('action') || '').includes(searchName),
      'The search name went into a URL');
    const carried = async name => form.locator(`input[type="hidden"][name="${name}"]`).first().inputValue();
    h.assert(await carried('fromAppt') === '1', `The add-patient form's fromAppt is "${await carried('fromAppt')}", not 1: the booking was dropped`);
    for (const [name, value] of Object.entries(slot)) {
      h.assert(await carried(name) === value, `The add-patient form carries ${name}="${await carried(name)}", not the slot's "${value}"`);
    }
  });

  await s.step('Add Record returns to the booking for the slot with the new patient chosen', async () => {
    const form = appt.locator('form[name="adddemographic"]');
    await form.locator('input[name="last_name"]').fill(marker);
    await form.locator('input[name="first_name"]').fill('Booked');
    await form.locator('select[name="sex"]').selectOption('F');
    await form.locator('input[name="inputDOB"]').fill('1990-01-15');
    await form.locator('input[name="postal"]').fill('M5W 1E6');
    const since = s.recorder.requestFailures.length;
    await Promise.all([
      appt.waitForURL(url => url.pathname.endsWith('/appointment/addappointment')
        && /^\d+$/.test(url.searchParams.get('demographic_no') || ''), { timeout: TIMEOUT }),
      appt.locator('input[type="submit"][value="Add Record"]').first().click(),
    ]);
    const ids = created();
    h.assert(ids.length === 1, `Add Record created ${ids.length} patients`);
    const back = new URL(appt.url()).searchParams;
    h.assert(back.get('demographic_no') === ids[0], `The booking came back for patient ${back.get('demographic_no')}, not the new one`);
    for (const [name, value] of Object.entries(slot)) {
      h.assert(back.get(name) === value, `The booking came back with ${name}="${back.get(name)}", not the slot's "${value}"`);
    }
    await appt.locator('form#addappt #demographic_no').waitFor({ state: 'attached', timeout: TIMEOUT });
    await h.assertNotErrorPage(appt, 'add-appointment form after Add Record');
    // The "Successful Addition" hand-off page posts the booking back at once (schedule-appointment.js), so
    // the deferred scripts it includes (record-actions.js, twice since #7212/#7271, and the logout broadcast
    // script) can still be loading when the booking commits. Excused only now, once the booking page has
    // replaced it, so navigatedAway() proves each abort was the browser abandoning the hand-off document.
    h.excuseAbandonedScriptLoads(s.recorder, since, 'add-appointment');
    h.assert(await appt.locator('form#addappt #demographic_no').inputValue() === ids[0],
      'The add-appointment form does not have the new patient chosen');
    await appt.close();
  });
}

if (require.main === module) runWorkflow('appointment-create-new-patient', workflow);
module.exports = { workflow };
