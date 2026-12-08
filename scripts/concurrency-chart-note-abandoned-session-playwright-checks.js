#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Concurrency check: a provider comes back to a chart after their own earlier session was
 * abandoned with the note editor open (issue #3423).
 *
 * User path: Schedule > Search > Master Record > E-Chart. Session A of the test login opens the
 * chart (a new note, with its lock) and is then abandoned: its window stops reporting, as a closed
 * laptop or a crashed browser does, and no exit or logout runs. Later the same provider signs in
 * again (session B) and opens the same chart.
 *
 * Asserted: once the abandoned session's lease has run out, session B opens the chart with no
 * "You have started to edit this note in another window" prompt, takes over the one lock row
 * instead of adding a second, and types and saves a note (HTTP 200, the note stored, no 409 and no
 * lock-lost message). While the first window is still open and reporting, the prompt is shown as
 * before; concurrency-chart-note-takeover pins that half.
 * The lock's time is moved back by 25 hours, past the longest lease that can be configured, so the
 * check does not depend on casemgmt.note_lock_timeout_minutes.
 *
 * Fixtures: the owned FAKE- patient and the notes this run saves on it; removed by cleanup and
 * asserted gone. Uses the shared test login in two sessions and changes none of its rows.
 * Wave-7 sweep "concurrency".
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { openSecondSession } = require('./lib/concurrency-support');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

const isEntry = method => response => response.request().method() === 'POST'
  && h.pathOnly(response.url()).endsWith('/CaseManagementEntry')
  && new URLSearchParams(response.request().postData() || '').get('method') === method;

async function workflow(s) {
  const { sql, patient, marker, provider } = s;
  const q = h.sqlString;
  s.cleanup(() => {
    const notes = sql.rows(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`).map(row => row[0]);
    h.assert(notes.every(id => /^[1-9]\d*$/.test(id)), 'Owned note id is invalid');
    if (notes.length) {
      sql.execute(`DELETE FROM casemgmt_note_link WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_issue_notes WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_note_ext WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_note WHERE demographic_no=${patient} AND note_id IN (${notes.join(',')})`);
    }
    sql.execute(`DELETE FROM eChart WHERE demographicNo=${patient};
      DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient};
      DELETE FROM casemgmt_tmpsave WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=${patient})`) === '0',
    'Owned notes, note locks or drafts were not removed');
  });
  const text = `${marker} note written after coming back`;
  const locks = () => sql.rows(`SELECT id, provider_no, session_id, note_id FROM casemgmt_note_lock WHERE demographic_no=${patient} ORDER BY id`);
  const editorOf = chart => chart.locator('#encMainDiv textarea[name="caseNote_note"]');

  const aChart = await s.chart();
  let abandoned;
  await s.step('session A opens the chart on a new note and holds its lock', async () => {
    await editorOf(aChart).waitFor({ state: 'visible', timeout: 20000 });
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient} AND provider_no=${q(provider)}`,
      '1', 'Opening the chart did not take a note lock');
    [abandoned] = locks();
  });
  await s.step('session A is abandoned with the editor open, and its lease runs out', async () => {
    // No exit, no logout: the window's timers stop, so nothing renews the lock, and time passes.
    // A build without the editor's report has no such timer; the check must then fail on what the
    // provider sees, not here.
    await aChart.evaluate(() => {
      clearAutoSaveTimer();
      if (typeof noteLockRenewalTimer !== 'undefined') clearInterval(noteLockRenewalTimer);
    });
    sql.execute(`UPDATE casemgmt_note_lock SET lock_acquired = lock_acquired - INTERVAL 25 HOUR WHERE id=${abandoned[0]}`);
    h.assert(locks().length === 1, 'The abandoned session\'s lock row is gone before anyone came back for it');
  });
  const dialogs = [];
  let bChart;
  await s.step('the same provider signs in again and opens the chart: no prompt, and the abandoned lock is taken over', async () => {
    const b = await openSecondSession(s, {
      label: 'second-session',
      async dialogHandler(dialog, entry) {
        dialogs.push(entry);
        s.recorder.unexpectedDialogs.push(entry);
        await dialog.dismiss();
      },
    });
    const prompted = () => `Coming back to the chart raised ${dialogs.length} dialog(s) about a session nobody is behind`
      + (dialogs.length ? `: ${dialogs[0].text.replace(/\s+/g, ' ')}` : '');
    try {
      bChart = await openChart(b.context, b.master, s.recorder, 20000);
      await waitForNavbars(bChart, 20000);
      await editorOf(bChart).waitFor({ state: 'visible', timeout: 20000 });
    } catch (error) {
      // A declined prompt closes the chart, so the wait fails; report the prompt, which is the cause.
      h.assert(dialogs.length === 0, prompted());
      throw error;
    }
    h.assert(dialogs.length === 0, prompted());
    const rows = locks();
    h.assert(rows.length === 1 && rows[0][0] === abandoned[0], 'The patient has a second lock row instead of the abandoned one changing hands');
    h.assert(rows[0][1] === provider && rows[0][2] !== abandoned[2], 'The lock still belongs to the abandoned session');
  });
  await s.step('the provider types a note and saves it without a conflict', async () => {
    const editor = editorOf(bChart);
    await editor.click();
    await editor.fill(text);
    const [saved] = await Promise.all([bChart.waitForResponse(isEntry('save'), { timeout: 30000 }), bChart.locator('#saveImg').first().click()]);
    h.assert(saved.status() === 200, `The save after coming back answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient} AND note=${q(text)}`,
      '1', 'The note written after coming back did not reach casemgmt_note');
    h.assert(await bChart.evaluate(() => lostNoteLock) === false, 'The editor believes it lost its note');
  });
  await s.step('the editor goes on reporting that it holds its note and is answered 204', async () => {
    // Bring the next report forward and let the editor's own timer send it.
    const [report] = await Promise.all([
      bChart.waitForResponse(isEntry('renewNoteLock'), { timeout: 40000 }),
      bChart.evaluate(() => { noteLockRenewedAt = 0; }),
    ]);
    h.assert(report.status() === 204, `The editor's report answered HTTP ${report.status()}, expected 204`);
    h.assert(await bChart.evaluate(() => lostNoteLock) === false, 'The editor believes it lost its note');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('concurrency-chart-note-abandoned-session', workflow, { openPatient: true });
