#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * schedule-quick-jump-from-month-go — issue #6945: after the month view's Go, the day sheet's week
 * and month jump buttons went to 1899.
 *
 * WHY THIS CHECK EXISTS. The day sheet's quick buttons (W-, W+, 2W, 4W, 3M, 6M, M-, M+) move the
 * schedule by weeks or months from the date it shows. They read that date from the page's URL. The
 * month view's "Go" (jump to a typed date) posts the date, so the day sheet it opens has none in its
 * URL, and the next jump started from 30 November 1899 and showed an empty schedule in 1899 or 1900.
 * Clinicians booking a follow-up "in two weeks" from a date they had jumped to got a schedule more
 * than a century off. The buttons now jump from the date the day sheet shows.
 *
 * User path: Schedule ▸ Month ▸ type a date ▸ Go ▸ the day sheet for that date ▸ 2W; again for 3M
 * and W-.
 *
 * Asserted:
 *   1. Go opens the day sheet for the typed date with no date in its URL (otherwise this check
 *      proves nothing).
 *   2. From that day sheet 2W shows the date two weeks after the typed one, 3M three months after
 *      it, and W- one week before it.
 *
 * Read-only: it navigates between days. Nothing is booked or changed.
 *
 * Expected: PASS. Without the fix step 2 fails: the day sheet shows a date in 1899 or 1900.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 20000;
const DATE_SELECTOR = 'span.dateAppointment';

/** The day the schedule header shows, as yyyy-MM-dd. */
async function shownDate(page) {
  const text = await page.locator(DATE_SELECTOR).first().innerText({ timeout: TIMEOUT });
  const found = text.match(/(\d{4})-(\d{2})-(\d{2})/);
  h.assert(found, `The schedule header shows ${JSON.stringify(text.trim())}, which carries no yyyy-MM-dd date`);
  return found[0];
}

const pad = value => String(value).padStart(2, '0');
const iso = date => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;

/** `isoDate` moved by `days` days or `months` months, the way the page's jump buttons move a date. */
function moved(isoDate, { days = 0, months = 0 }) {
  const [year, month, day] = isoDate.split('-').map(Number);
  const date = new Date(year, month - 1, day);
  if (days) date.setDate(date.getDate() + days);
  if (months) date.setMonth(date.getMonth() + months);
  return iso(date);
}

async function workflow(s) {
  const { schedule, scheduleUrl } = s;
  // A date away from today and from a month's end, so a jump from the wrong date cannot look right.
  const target = new Date();
  target.setDate(1);
  target.setMonth(target.getMonth() + 2);
  target.setDate(12);
  const typed = iso(target);

  /** Schedule ▸ Month ▸ the typed date ▸ Go; leaves `schedule` on the day sheet it opens. */
  const goFromMonthView = async () => {
    await schedule.goto(scheduleUrl);
    await ui.clickAndAwaitReload(schedule, schedule.locator('a[href*="displaymode=month"]').first(),
      { timeout: TIMEOUT, label: 'Month' });
    const form = schedule.locator('form[name="jumptodate"]');
    await form.waitFor({ state: 'attached', timeout: TIMEOUT });
    await form.locator('input[name="year"]').fill(String(target.getFullYear()));
    await form.locator('input[name="month"]').fill(String(target.getMonth() + 1));
    await form.locator('input[name="day"]').fill(String(target.getDate()));
    const [posted] = await Promise.all([
      schedule.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/provider/providercontrol'),
        { timeout: TIMEOUT }),
      form.locator('input[type="submit"]').click(),
    ]);
    h.assert(posted.status() < 400, `Go answered HTTP ${posted.status()}`);
    await schedule.locator(DATE_SELECTOR).first().waitFor({ state: 'visible', timeout: TIMEOUT });
    await h.assertNotErrorPage(schedule, 'day sheet after Go');
  };

  await s.step('the month view\'s Go opens the typed date with no date in the URL', async () => {
    await goFromMonthView();
    h.assert(await shownDate(schedule) === typed, `Go opened ${await shownDate(schedule)}, not the typed ${typed}`);
    const params = new URL(schedule.url()).searchParams;
    h.assert(!params.get('year') && !params.get('day'),
      `The day sheet after Go names a date in its URL (${schedule.url()}); this check needs the undated page`);
  });

  const jump = async (onclick, title, expected) => {
    await goFromMonthView();
    h.assert(await schedule.locator('#dateMultiplier').inputValue() === '1', 'The jump multiplier does not start at 1');
    const button = schedule.locator(`input.quick-btn[onclick*="${onclick}"]`).first();
    await ui.clickAndAwaitReload(schedule, button, { timeout: TIMEOUT, label: title });
    await h.assertNotErrorPage(schedule, `day sheet after ${title}`);
    const shown = await shownDate(schedule);
    h.assert(shown === expected, `${title} from ${typed} showed ${shown}, not ${expected}`);
  };

  await s.step('2W, 3M and W- jump from the date the day sheet shows', async () => {
    await jump("'weekForward', 2", '2W', moved(typed, { days: 14 }));
    await jump("'monthForward', 3", '3M', moved(typed, { months: 3 }));
    await jump("'weekBackward'", 'W-', moved(typed, { days: -7 }));
  });
}

if (require.main === module) runWorkflow('schedule-quick-jump-from-month-go', workflow, { openPatient: false });
module.exports = { workflow, moved };
