#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * measurement-entry-local-date — issue #6946: the measurement popup pre-filled tomorrow's date.
 *
 * WHY THIS CHECK EXISTS. The Measurements popup fills every observation date with today's date. It
 * read the date with toJSON(), which is the UTC date, so from 16:00 in British Columbia (19:00 in
 * Ontario) every reading entered without retyping the date was stored as taken tomorrow. The page
 * now uses the browser's own calendar day.
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ E-Chart ▸ Measurements "+" ▸ Input Groups ▸ Vitals
 * (popup) ▸ BP value ▸ Submit, with the browser in Vancouver at 17:30 on 8 December 2026 (01:30 on
 * 9 December in UTC).
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. Every date field of the popup shows 2026-12-08, the browser's day, not the UTC day.
 *   2. Submit without touching the date stores the reading observed on 2026-12-08.
 *
 * Fixtures: one BP reading carrying the run marker as its comment. Cleanup deletes this patient's
 * readings, archived readings and encounter notes (with their issue, ext and link rows) and asserts
 * them gone.
 *
 * Expected: PASS. Without the fix step 1 fails: the fields show 2026-12-09.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const LOCAL_DAY = '2026-12-08';
// 17:30 Pacific Standard Time; already 9 December in UTC.
const CLINIC_EVENING = new Date('2026-12-08T17:30:00-08:00');
const VALUE = '124/78';

async function workflow(s) {
  const { sql, patient, marker } = s;
  s.cleanup(() => {
    const ownedNotes = `SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`;
    sql.execute(`DELETE FROM measurements WHERE demographicNo=${patient};
      DELETE FROM measurementsDeleted WHERE demographicNo=${patient};
      DELETE FROM casemgmt_issue_notes WHERE note_id IN (${ownedNotes});
      DELETE FROM casemgmt_note_ext WHERE note_id IN (${ownedNotes});
      DELETE FROM casemgmt_note_link WHERE note_id IN (${ownedNotes});
      DELETE FROM casemgmt_note WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM measurements WHERE demographicNo=${patient})
      + (SELECT COUNT(*) FROM measurementsDeleted WHERE demographicNo=${patient})
      + (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient})`) === '0',
    'Owned readings or notes were not removed');
  });

  const chart = await s.chart();
  let group;

  await s.step('in the evening in Vancouver every date field shows the local day', async () => {
    // Every page of this browser reads the fixed clock from here on, the popup included.
    await chart.context().clock.setFixedTime(CLINIC_EVENING);
    await chart.locator('#menuTitle3 a').hover();
    const item = chart.locator('#menu3 a.menuItemleft').filter({ hasText: 'Vitals' });
    await item.waitFor({ state: 'visible' });
    group = await s.popup(chart, item, 'measurement-local-date');
    await group.locator('#row-BP').waitFor({ state: 'visible' });
    const browserDay = await group.evaluate(() => [new Date().getDate(), new Date().getUTCDate()]);
    h.assert(browserDay[0] === 8 && browserDay[1] === 9,
      `The browser clock is not 8 December locally and 9 December in UTC: ${JSON.stringify(browserDay)}`);
    const dates = await group.locator('input[id^="date-"]').evaluateAll(inputs => inputs.map(input => input.value));
    h.assert(dates.length > 0, 'The Vitals popup has no date field');
    const wrong = dates.filter(value => value !== LOCAL_DAY);
    h.assert(!wrong.length, `Date fields not pre-filled with ${LOCAL_DAY}: ${JSON.stringify([...new Set(wrong)])}`);
  });

  await s.step('Submit without touching the date stores the reading on the local day', async () => {
    const row = group.locator('#row-BP');
    await row.locator('input[name^="inputValue-"]').fill(VALUE);
    await row.locator('input[name^="comments-"]').fill(marker);
    const closed = group.waitForEvent('close', { timeout: 20000 });
    await group.getByRole('button', { name: 'Submit', exact: true }).click();
    await closed;
    await expectValue(sql, `SELECT DATE_FORMAT(dateObserved, '%Y-%m-%d') FROM measurements WHERE demographicNo=${patient}
      AND type='BP' AND dataField=${h.sqlString(VALUE)} AND comments=${h.sqlString(marker)}`, LOCAL_DAY,
    'The reading was not stored as observed on the local day');
  });
}

if (require.main === module) runWorkflow('measurement-entry-local-date', workflow, { contextOptions: { timezoneId: 'America/Vancouver' } });
module.exports = { workflow };
