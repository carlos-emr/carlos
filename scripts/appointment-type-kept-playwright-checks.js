#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * appointment-type-kept — issue #6921: the appointment Type menu dropped a type it did not list,
 * wrote "undefined" for its blank entry, and forgot the type chosen before a patient search.
 *
 * WHY THIS CHECK EXISTS. The Type menu on the add and edit appointment popups lists the clinic's
 * appointment types. Three things went wrong, each one silently changing the booking:
 *   - Editing an appointment whose type the list no longer holds (renamed or removed since, or typed
 *     as free text in OSCAR 19) showed the blank entry selected, so any save, made for any reason,
 *     cleared the type. The menu now offers the stored type, selected, as OSCAR 19 kept it.
 *   - Choosing the blank entry copied that entry's missing settings into the form: the notes,
 *     resources and location became the text "undefined" and the duration emptied. Choosing it now
 *     changes the type only.
 *   - Choosing a type and then searching for the patient brought the booking back with the type
 *     unselected, so it was saved with none. The type chosen now comes back with the form.
 *
 * User paths:
 *   Schedule ▸ Search ▸ Master Record ▸ Appt. History ▸ the appointment (edit popup) ▸ Update Appt;
 *   reopen ▸ Type: a listed type ▸ Type: the blank entry ▸ Type: the stored type ▸ Update Appt.
 *   Schedule (a throwaway login's day sheet) ▸ a free slot (add popup) ▸ Type: a listed type ▸
 *   Name: the patient ▸ Search ▸ pick the patient ▸ Add Appointment.
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. The edit popup shows the stored, unlisted type selected, offered once, and an unchanged
 *      Update Appt keeps it.
 *   2. After a listed type, the blank entry changes the type only: the notes, resources, location
 *      and duration stay the listed type's and none reads "undefined". The stored type can be
 *      chosen again, and the save stores it with the listed type's settings and an end time of
 *      start + duration - 1 minute.
 *   3. A type chosen before the patient search is still chosen, with its reason and duration, when
 *      the patient is picked, and the booking is saved with it.
 *
 * Fixtures: a throwaway login owning no appointment rows (lib/gap-provider-fixture.js), one
 * appointment for the owned patient booked to it with the unlisted type, and the booking step 3
 * makes. One seeded (demo) appointment type is used and never modified: the Type menu reads a
 * 30-minute cache that SQL-inserted types would miss. Cleanup deletes the throwaway's appointment
 * and archive rows, then the throwaway, and asserts they are gone.
 *
 * Expected: PASS. Without the fix step 1 fails (the blank entry is selected), as do step 2 (the
 * notes read "undefined") and step 3 (the type comes back unselected).
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { createUnbookedThrowaway, registerAppointmentCleanup } = require('./lib/gap-provider-fixture');

const TIMEOUT = 20000;
const q = h.sqlString;
const minutes = value => Number(value.slice(0, 2)) * 60 + Number(value.slice(3, 5));

/** Chooses `item` in the jQuery UI Type menu of `popup`. */
async function chooseTypeItem(popup, item) {
  await popup.locator('#type-button').click();
  const entry = typeof item === 'number'
    ? popup.locator('#type-menu li.ui-menu-item').nth(item)
    : popup.locator('#type-menu li.ui-menu-item', { hasText: item }).first();
  // Move within the item before clicking: jQuery UI caches the last pointer position, so a click at
  // the same coordinates on a reopened menu can leave the previous item active.
  await entry.hover({ position: { x: 5, y: 5 } });
  await entry.click();
}

async function workflow(s) {
  const { sql, marker, patient } = s;
  const fixture = createUnbookedThrowaway(s);
  registerAppointmentCleanup(s, fixture);
  const owner = q(fixture.providerNo);
  const [listed] = sql.rows(`SELECT name,duration,reason,notes,location,resources FROM appointmentType
    WHERE name NOT LIKE 'FAKE-PW%' AND duration>0 AND reason<>'' AND notes<>'' AND resources<>'' AND location<>'' ORDER BY id LIMIT 1`)
    .map(([name, duration, reason, notes, location, resources]) => ({ name, duration: Number(duration), reason, notes, location, resources }));
  if (!listed) throw new h.SkipCheck('No seeded appointment type with a duration, reason, notes, resources and location');

  const stored = { type: `${marker} retired type`, notes: `${marker} notes`, resources: `${marker} room`, location: `${marker} site` };
  const apptNo = sql.value(`INSERT INTO appointment
    (provider_no, appointment_date, start_time, end_time, name, demographic_no, program_id, notes, reason,
     location, resources, type, style, billing, status, createdatetime, updatedatetime, creator, remarks, urgency)
    VALUES (${owner}, CURDATE() + INTERVAL 14 DAY, '10:00:00', '10:14:00', ${q(`${marker},Workflow`)}, ${patient}, 0,
     ${q(stored.notes)}, ${q(`${marker} reason`)}, ${q(stored.location)}, ${q(stored.resources)}, ${q(stored.type)},
     '', '', 't', NOW(), NOW(), ${q(s.provider)}, '', '');
    SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(apptNo || ''), 'The appointment fixture was not created');
  const row = column => sql.value(`SELECT ${column} FROM appointment WHERE appointment_no=${apptNo}`);

  let history;
  const openEdit = async label => {
    if (!history) {
      const outcome = await ui.clickOpensPopupOrNavigates(s.master, s.master.locator('#appt_hx a'),
        { context: s.context, recorder: s.recorder, label: 'appt-history', timeout: TIMEOUT });
      history = outcome.page;
      await history.waitForURL(/\/demographic\/DemographicApptHistory/, { timeout: TIMEOUT });
    }
    const link = history.locator(`#apptHistoryTbl tbody tr[appt_no="${apptNo}"] td a`).first();
    await link.waitFor({ state: 'visible', timeout: TIMEOUT });
    const edit = await s.popup(history, link, label);
    await edit.locator('#type-button').waitFor({ state: 'visible', timeout: TIMEOUT });
    await h.assertNotErrorPage(edit, 'edit appointment popup');
    return edit;
  };
  const update = async edit => {
    // A successful Update Appt refreshes the page that opened the popup (here the history) and closes.
    const refreshed = history.waitForEvent('load', { timeout: TIMEOUT });
    const [response] = await Promise.all([
      edit.waitForResponse(r => r.request().method() === 'POST' && /\/appointment\/UpdateRecord$/.test(new URL(r.url()).pathname),
        { timeout: TIMEOUT }),
      edit.locator('#updateButton').click(),
    ]);
    h.assert(response.status() < 400, `Update Appt answered HTTP ${response.status()}`);
    await edit.waitForEvent('close', { timeout: TIMEOUT }).catch(() => {});
    await refreshed;
  };

  await s.step('the edit popup keeps a type the list does not hold, and an unchanged save stores it', async () => {
    const edit = await openEdit('edit-appointment');
    const select = edit.locator('#type');
    h.assert(await select.inputValue() === stored.type, `The Type menu shows "${await select.inputValue()}" selected, not the stored type`);
    h.assert(await select.locator('option').evaluateAll((options, value) => options.filter(o => o.value === value).length, stored.type) === 1,
      'The stored type is not offered exactly once');
    h.assert((await edit.locator('#type-button').innerText()).includes(stored.type), 'The Type menu button does not show the stored type');
    await update(edit);
    await expectValue(sql, `SELECT COUNT(*) FROM appointmentArchive WHERE appointment_no=${apptNo}`, '1', 'Update Appt was not saved');
    h.assert(row('type') === stored.type, `An unchanged Update Appt stored the type "${row('type')}"`);
  });

  await s.step('the blank type changes the type only; the stored type can be chosen again and is saved', async () => {
    const edit = await openEdit('edit-appointment-retype');
    const field = name => edit.locator(`form[name="EDITAPPT"] [name="${name}"]`).first();
    await chooseTypeItem(edit, listed.name);
    h.assert(await field('type').inputValue() === listed.name, 'Choosing a listed type did not take');
    h.assert(await field('notes').inputValue() === listed.notes && await field('duration').inputValue() === String(listed.duration),
      'Choosing a listed type did not fill its notes and duration');
    const location = await field('location').inputValue();

    await chooseTypeItem(edit, 0);
    h.assert(await field('type').inputValue() === '', 'Choosing the blank entry did not clear the type');
    const after = {
      notes: await field('notes').inputValue(), resources: await field('resources').inputValue(),
      location: await field('location').inputValue(), duration: await field('duration').inputValue(),
    };
    h.assert(!Object.values(after).includes('undefined'), `The blank type wrote "undefined" into the form: ${JSON.stringify(after)}`);
    h.assert(after.notes === listed.notes && after.resources === listed.resources && after.location === location
      && after.duration === String(listed.duration), `The blank type changed the notes, resources, location or duration: ${JSON.stringify(after)}`);

    await field('reason').fill(`${marker} typed reason`);
    await chooseTypeItem(edit, stored.type);
    h.assert(await field('type').inputValue() === stored.type, 'The stored type could not be chosen again');
    h.assert(await field('reason').inputValue() === `${marker} typed reason`, 'Choosing the stored type changed the reason');
    await update(edit);
    await expectValue(sql, `SELECT COUNT(*) FROM appointmentArchive WHERE appointment_no=${apptNo}`, '2', 'The retyped appointment was not saved');
    const [saved] = sql.rows(`SELECT type,notes,resources,location,start_time,end_time FROM appointment WHERE appointment_no=${apptNo}`);
    h.assert(saved[0] === stored.type, `The save stored the type "${saved[0]}"`);
    h.assert(!saved.slice(1, 4).includes('undefined'), `The save stored "undefined": ${JSON.stringify(saved)}`);
    h.assert(saved[1] === listed.notes && saved[2] === listed.resources, 'The save did not keep the listed type\'s notes and resources');
    h.assert(minutes(saved[5]) - minutes(saved[4]) === listed.duration - 1,
      `The saved end time ${saved[5]} is not start ${saved[4]} + ${listed.duration} minutes - 1`);
  });

  await s.step('a type chosen before the patient search is still chosen when the patient is picked, and is saved', async () => {
    const context = await h.newContext(s.context.browser(), s.config);
    context.setDefaultTimeout(TIMEOUT);
    context.on('page', page => h.wireStrictPage(page, 'throwaway', s.recorder));
    try {
      const schedule = await h.login(context, { ...s.config, testUser: fixture.username }, s.recorder, { label: 'throwaway-login' });
      const slots = schedule.locator(`a.adhour[onclick*="provider_no=${fixture.providerNo}&"]`);
      const popup = await ui.clickOpensPopup(schedule, slots.nth(6), { context, recorder: s.recorder, label: 'add-appointment', timeout: TIMEOUT });
      await popup.locator('#type-button').waitFor({ state: 'visible', timeout: TIMEOUT });
      const field = name => popup.locator(`form#addappt [name="${name}"]`).first();
      await chooseTypeItem(popup, listed.name);
      h.assert(await field('type').inputValue() === listed.name, 'Choosing a type on the add popup did not take');

      await popup.locator('#keyword').fill(marker);
      await ui.clickAndAwaitReload(popup, popup.locator('#searchBtn'), { required: false });
      const pick = popup.locator(`table tr input[type="button"][name="pick_demographic"][value="${patient}"]`).first();
      await pick.waitFor({ state: 'visible', timeout: TIMEOUT });
      await ui.clickAndAwaitReload(popup, pick, { required: false });
      await popup.locator('#type-button').waitFor({ state: 'visible', timeout: TIMEOUT });
      await h.assertNotErrorPage(popup, 'add appointment popup after picking the patient');
      h.assert(await popup.locator('#demographic_no').inputValue() === patient, 'The booking form did not take the owned patient');
      h.assert(await field('type').inputValue() === listed.name,
        `After the patient search the Type menu shows "${await field('type').inputValue()}", not the type chosen`);
      h.assert((await popup.locator('#type-button').innerText()).includes(listed.name), 'The Type menu button does not show the type chosen');
      h.assert(await field('reason').inputValue() === listed.reason && await field('duration').inputValue() === String(listed.duration),
        'The patient search lost the type\'s reason or duration');

      await ui.clickAndAwaitReload(popup, popup.locator('#addButton'), { required: false });
      await expectValue(sql, `SELECT COUNT(*) FROM appointment WHERE provider_no=${owner} AND appointment_no<>${apptNo}`, '1',
        'The booking was not saved');
      const [booked] = sql.rows(`SELECT type,demographic_no FROM appointment WHERE provider_no=${owner} AND appointment_no<>${apptNo}`);
      h.assert(booked[0] === listed.name && booked[1] === patient, `The booking was saved with type "${booked[0]}" for patient ${booked[1]}`);
      await popup.close().catch(() => {});
    } finally {
      await context.close().catch(() => {});
    }
  });
}

if (require.main === module) runWorkflow('appointment-type-kept', workflow, { openPatient: true });
module.exports = { workflow };
