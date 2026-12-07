#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

// The installed appointment-options profile enables emailApptReminder, which is what shows the box (#5887).
const BOX = 'input[name="emailPt"]';

async function assertReminderOffered(page) {
  h.assert(await page.locator(BOX).count() === 1,
    'The form did not offer the appointment email reminder box although emailApptReminder is on');
  h.assert(await page.locator('input[name="emailPtShown"]').count() === 1,
    'The form did not say the reminder box was on it (emailPtShown)');
}

function recordPosts(context, endpoint, into) {
  const listener = request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname.endsWith(endpoint)) {
      into.push(new URLSearchParams(request.postData() || ''));
    }
  };
  context.on('request', listener);
  return () => context.off('request', listener);
}

async function workflow(s) {
  process.env.APPOINTMENT_DEMOGRAPHIC_NO = s.patient;
  process.env.APPOINTMENT_PROVIDER_NO = s.provider;
  const fixture = require('./appointment-lifecycle-playwright-checks');
  fixture.initMysqlDefaults();
  let ordinary;
  let selected;
  s.cleanup(() => {
    try {
      // The reminder rows belong to the two bookings this run made and go before the bookings do.
      const owned = [ordinary, selected].filter(Boolean).map(booking => Number(booking.id)).filter(Number.isInteger);
      if (owned.length > 0) {
        s.sql.execute(`DELETE FROM appointment_reminder WHERE appointment_no IN (${owned.join(',')})`);
      }
      fixture.cleanupRows();
    } finally {
      fixture.cleanupMysqlDefaults();
    }
  });
  s.sql.execute(`UPDATE demographic SET email=${h.sqlString(s.marker + '@carlos.invalid')} WHERE demographic_no=${s.patient}`);
  // 1 when the appointment has a requested email reminder, 0 when it has none or a withdrawn one.
  const requested = booking => Number(s.sql.value(
    `SELECT COUNT(*) FROM appointment_reminder WHERE appointment_no=${Number(booking.id)} AND channel='EMAIL' AND requested=1`));

  await s.step('Add offers the box and posts an unticked and a ticked choice for the two bookings', async () => {
    const posts = [];
    const stop = recordPosts(s.context, '/appointment/AddRecord', posts);
    try {
      ordinary = await fixture.bookFromSlot(s.context, s.schedule, {
        slotIndex: 2,
        configureAdd: async page => {
          await assertReminderOffered(page);
          await page.locator(BOX).uncheck();
        },
      });
      selected = await fixture.bookFromSlot(s.context, s.schedule, {
        slotIndex: 4,
        configureAdd: async page => {
          await assertReminderOffered(page);
          await page.locator(BOX).check();
        },
      });
    } finally {
      stop();
    }
    h.assert(posts.length === 2 && posts.every(body => body.get('emailPtShown') === '1'),
      'The Add requests did not both say the reminder box was on the form');
    h.assert(!posts[0].has('emailPt') && posts[1].get('emailPt') === 'email reminder',
      'The Add requests did not carry the unticked and the ticked choice');
    h.assert(ordinary.id !== selected.id, 'The two bookings share an appointment identity');
    h.assert(requested(selected) === 1, 'The ticked booking has no requested email reminder');
    h.assert(requested(ordinary) === 0, 'The unticked booking has a requested email reminder');
  });

  await s.step('closing Edit with the box ticked changes neither the appointment nor its reminder', async () => {
    const before = JSON.stringify(s.sql.rows(`SELECT * FROM appointment WHERE appointment_no=${Number(ordinary.id)}`));
    const editor = await fixture.openEditPopup(s.context, s.schedule, ordinary.id);
    await assertReminderOffered(editor);
    await editor.locator(BOX).check();
    await editor.close();
    h.assert(JSON.stringify(s.sql.rows(`SELECT * FROM appointment WHERE appointment_no=${Number(ordinary.id)}`)) === before,
      'Closing Edit changed the appointment');
    h.assert(requested(ordinary) === 0, 'Closing Edit requested a reminder');
  });

  await s.step('Edit shows the stored choice, with a status line only for the requested reminder', async () => {
    const ticked = await fixture.openEditPopup(s.context, s.schedule, selected.id);
    h.assert(await ticked.locator(BOX).isChecked(), 'Edit did not show the stored reminder choice as ticked');
    h.assert((await ticked.locator('#emailReminderStatus').count()) === 1
      && (await ticked.locator('#emailReminderStatus').innerText()).trim() !== '',
      'Edit showed no status line for the requested reminder');
    await ticked.close();
    const unticked = await fixture.openEditPopup(s.context, s.schedule, ordinary.id);
    h.assert(!(await unticked.locator(BOX).isChecked()), 'Edit showed a reminder choice that was never made as ticked');
    h.assert((await unticked.locator('#emailReminderStatus').count()) === 0,
      'Edit showed a reminder status line for an appointment with no reminder');
    await unticked.close();
  });

  await s.step('Edit saves a repeated ticked choice once and unticking withdraws the reminder', async () => {
    const posts = [];
    const stop = recordPosts(s.context, '/appointment/UpdateRecord', posts);
    try {
      for (const [booking, checked] of [[ordinary, true], [ordinary, true], [selected, false]]) {
        const editor = await fixture.openEditPopup(s.context, s.schedule, booking.id);
        await editor.locator(BOX).setChecked(checked);
        const [response] = await Promise.all([
          editor.waitForResponse(reply => reply.request().method() === 'POST'
            && new URL(reply.url()).pathname.endsWith('/appointment/UpdateRecord')),
          editor.locator('#updateButton').click(),
        ]);
        h.assert(response.ok(), `Appointment edit returned HTTP ${response.status()}`);
        await editor.close();
      }
    } finally {
      stop();
    }
    h.assert(posts.length === 3 && posts.every(body => body.get('emailPtShown') === '1'),
      'The Edit requests did not all say the reminder box was on the form');
    h.assert(posts.slice(0, 2).every(body => body.get('emailPt') === 'email reminder') && !posts[2].has('emailPt'),
      'The Edit requests did not carry the ticked, repeated and unticked choices');
    h.assert(fixture.stampedAppointments().length === 2, 'The reminder edits duplicated a booking');
    h.assert(requested(ordinary) === 1, 'Ticking the box on Edit did not request the reminder');
    h.assert(Number(s.sql.value(`SELECT COUNT(*) FROM appointment_reminder WHERE appointment_no=${Number(ordinary.id)} AND channel='EMAIL'`)) === 1,
      'A repeated ticked Save stored the reminder more than once');
    h.assert(requested(selected) === 0, 'Unticking the box on Edit did not withdraw the reminder');
  });
}

if (require.main === module) {
  runWorkflow('appointment-email-option', workflow, { openPatient: true, openMaster: false });
}
module.exports = { workflow };
