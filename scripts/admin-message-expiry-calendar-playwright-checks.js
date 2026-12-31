#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * admin-message-expiry-calendar: the expiry fields of the clinic message editor.
 *
 * User path: Schedule ▸ Administration ▸ Clinic Messages, hosted in the administration iframe ▸
 * Add Clinic Message ▸ Expiry Date and Expiry Time, which are the browser's own date and time fields.
 * admin-messages saves messages with these fields; this check covers what they offer and refuse.
 *
 *   1. A new message is offered a week, until the end of the day;
 *   2. The date field takes a day of the calendar and the time field a time of the day, and an
 *      impossible one leaves them empty;
 *   3. LAST: without a date or a time the browser asks for it and sends nothing.
 *
 * Nothing is saved, so no message rows are written. SKIPs when the login's Administration menu offers
 * no Clinic Messages (it needs _admin or _admin.systemMessage).
 */
const h = require('./lib/playwright-harness');
const {openAdminPage} = require('./lib/admin-frame');
const {runWorkflow} = require('./lib/workflow-session');

const TIMEOUT = 20000;
const DAY = 24 * 60 * 60 * 1000;

async function workflow(s) {
  let admin;
  let frame;
  const field = name => frame.locator(`form[action$="/ClinicMessageSave"] input[name="${name}"]`);

  await s.step('Clinic Messages ▸ Add Clinic Message offers a week until the end of the day', async () => {
    ({admin, frame} = await openAdminPage(s, 'ClinicMessage', {label: 'clinic-message-expiry', timeout: TIMEOUT,
      skipReason: 'Administration offers no Clinic Messages to this login; it needs _admin or _admin.systemMessage'}));
    await frame.getByRole('link', {name: 'Add Clinic Message', exact: true}).click();
    await field('expiryDate').waitFor({timeout: TIMEOUT});
    h.assert(await field('expiryDate').getAttribute('type') === 'date' && await field('expiryTime').getAttribute('type') === 'time',
      'The expiry is not entered in a date field and a time field');
    const offered = Date.parse(`${await field('expiryDate').inputValue()}T00:00:00Z`);
    // A time-zone difference between the runner and the server is at most a day.
    const now = new Date();
    const days = (offered - Date.UTC(now.getFullYear(), now.getMonth(), now.getDate())) / DAY;
    h.assert(days >= 6 && days <= 8, `The form offers an expiry in ${days} days, not in a week`);
    h.assert(await field('expiryTime').inputValue() === '23:59', `The form offers ${await field('expiryTime').inputValue()}, not 23:59`);
  });

  await s.step('the fields take a day and a time, and no impossible ones', async () => {
    await field('expiryDate').fill('2099-02-28');
    await field('expiryTime').fill('07:05');
    h.assert(await field('expiryDate').inputValue() === '2099-02-28' && await field('expiryTime').inputValue() === '07:05',
      'The fields do not hold what was entered');
    for (const [name, impossible] of [['expiryDate', '2099-02-30'], ['expiryTime', '24:01']]) {
      const kept = await field(name).evaluate((input, value) => { input.value = value; return input.value; }, impossible);
      h.assert(kept === '', `${name} holds the impossible value ${kept}`);
    }
  });

  await s.step('without a date or a time the browser asks for it and sends nothing', async () => {
    let posts = 0;
    const listener = request => { if (request.method() === 'POST' && new URL(request.url()).pathname.includes('/ClinicMessage')) posts++; };
    s.context.on('request', listener);
    try {
      await frame.locator('textarea[name="message"]').fill(`${s.marker} never saved`);
      for (const [empty, name, value] of [['expiryDate', 'expiryTime', '07:05'], ['expiryTime', 'expiryDate', '2099-02-28']]) {
        await field(empty).fill('');
        await field(name).fill(value);
        await frame.getByRole('button', {name: 'Save Message', exact: true}).click();
        h.assert(await field(empty).evaluate(input => input.validity.valueMissing && document.activeElement === input),
          `The browser did not ask for ${empty}`);
      }
    } finally { s.context.off('request', listener); }
    h.assert(posts === 0, 'A message without its expiry was still posted');
  });
  if (admin !== s.schedule && !admin.isClosed()) await admin.close();
}

if (require.main === module) runWorkflow('admin-message-expiry-calendar', workflow, {openPatient: false});
module.exports = {workflow};
