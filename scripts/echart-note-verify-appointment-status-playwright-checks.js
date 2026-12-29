#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Verify & Sign on a chart note, the appointment status letters it sets, and the note's Encounter Date and
 * encounter type.
 *
 * WHY THIS CHECK EXISTS. echart-note-sign-bill proves that Save, Sign & Save and Sign Save & Bill write a
 * signed casemgmt_note. It never presses Verify & Sign (the chart toolbar's fifth button, #signVerifyImg),
 * never reads what signing does to the appointment the chart was opened from, and never looks at the two
 * fields every note carries beside its text: the Encounter Date (observation_date) and the encounter type. A
 * clinician relies on the day sheet's status icon to see which visits still need a signature, so the letter
 * appended to the status (S for signed, V for verified) is the only trace of the signing on the schedule.
 *
 * User path: Schedule day sheet > the appointment's "E" link (the chart opens carrying the appointment) > type
 * a note > Sign & Save or Verify & Sign (CaseManagementEntry method=saveAndExit with sign=on and, for Verify &
 * Sign, verify=on) > the chart closes and reloads the day sheet. Also Schedule > Search > Master Record >
 * E-Chart (no appointment), where the Encounter Date is picked in the calendar and Save / Sign & Save are used.
 *
 * What the application does, read from CaseManagementManagerImpl.saveCaseManagementNote and ApptStatusData:
 * the note gets the signature line of its kind appended (ECHART_SIGN_LINE, or ECHART_VERSIGN_LINE when the
 * verify flag is on, which wins over the plain signature); the appointment's status keeps its first letter and
 * its second letter becomes S or V (t -> tS, tS -> tV, H -> HV); the day sheet draws "<second letter><icon of
 * the first letter>" (Sstarbill.gif, Vhere.gif) titled "<description>/Signed" or "<description>/Verified".
 * Notes carry the Encounter Date the clinician picked; the chart lists notes by it, oldest first. A date in
 * the future is stopped by the browser (alert "Observation date must be in the past" for a day after today)
 * and, if one still reaches the server, refused before saving with a visible message and the draft retained.
 *
 * Asserted, in order, on an owned FAKE patient with two owned appointments on today's day sheet (To Do and
 * Here, the provider's own column, free slots inside the provider's hours):
 *   1. The day sheet lists both appointments with the icons of their stored statuses and an E link each.
 *   2. A chart opened from the Master Record carries no appointment (its appointmentNo is 0).
 *   3. Sign & Save on that chart signs the note (signature line, signing provider, no appointment number) and
 *      leaves both appointments, and their archive rows, exactly as they were (a digest taken before and after).
 *   4. Sign & Save from the To Do appointment's chart signs the note for that appointment and the status
 *      becomes tS (and the digest of step 3 does move, so it can tell).
 *   5. The day sheet then shows the Signed icon, title and status link for it.
 *   6. Verify & Sign from the same appointment's chart writes a signed note carrying the verify signature line
 *      (and not the plain one) and the status becomes tV (V takes S's place).
 *   7. The day sheet shows the Verified icon, title and status link.
 *   8. Verify & Sign from the Here appointment's chart (never signed) makes the status HV, the note signed with
 *      the verify line, and the day sheet shows Vhere.gif titled "Here/Verified".
 *   9. After charts were opened from appointments, a chart opened from the Master Record again carries no
 *      appointment and signing there changes neither appointment (the session still remembers the others).
 *  10. A back-dated Encounter Date, picked in the calendar and saved with Save, is stored exactly as shown.
 *  11. The same on a note signed with Sign & Save.
 *  12. Reopening the chart lists every note in Encounter Date order, oldest first: the two back-dated notes,
 *      written last (one unsigned, the chart's editor; one signed), come first, each showing its date.
 *  13. A future day picked in the calendar is stopped in the browser with the past-date message, posts
 *      no save and writes no note.
 *  14. A future Encounter Date that reaches the server (the browser's check is stepped around by rewriting the
 *      posted date in flight, because it only refuses days after today) is refused before persistence and
 *      the editor retains the draft.
 *  15. The encounter type picked in the chart's combo box is stored with the note (Save) and shown when the
 *      chart is reopened.
 *  16. The refusal shows the localized encounter-date validation message and leaves the draft available.
 *
 * ECHART_VERIFY_PIN selects a variant that pins a different finding (a script stops at its first failing step):
 *   - archive (entry echart-note-verify-appointment-status-archive) runs step 1 and step 4, then asserts that an
 *     appointmentArchive row exists for the signed appointment, then pins finding 224: that row holds the status the
 *     appointment was given (tS), not the one it replaced (t). The writers that archive (the appointment edit, the
 *     status link, the legacy encounter save) do so before they change the row.
 *   - billing (entry echart-note-verify-appointment-status-billing) runs step 1, bills the To Do appointment
 *     through the Ontario billing UI (the day sheet's B link > OHIP form > Next > Save, with an owned billing
 *     physician and a synthetic HIN), asserts the claim was saved and the appointment is Billed (B), then pins
 *     finding 228: an appointmentArchive row keeps the status the bill save replaced (t). The bill save
 *     (BillingOnLookupService.updateApptStatus) archives the appointment before it sets Billed.
 *
 * Fixtures: the workflow's owned FAKE patient; two appointment rows (marker in the reason); the notes written
 * through the chart; in the billing variant also an owned billing physician (createBillingFixture), a synthetic
 * HIN on the patient and the claim the browser saves (removed by key, with its items, ext, payment and audit
 * rows, before the physician). Cleanup deletes, by the patient key, every note (with its link, extension and issue
 * rows), draft, note lock and eChart row of the patient, the appointment rows and their archive rows, and
 * asserts them all gone. No clinic-wide state is changed.
 *
 * Expected: every step passes except the pinned one of each entry (see the manifest); a step named in an
 * expectedFailure contains only the assertion its finding breaks.
 */
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const {captureScheduleContext, assertScheduleContext} = require('./lib/native-schedule-context');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { releaseChartLocks } = require('./lib/chart-lock-cleanup');
const g = require('./lib/gap-billing-support');
const { createBillingFixture } = require('./billing-on-ohip-simulation-report-playwright-checks');

const TIMEOUT = 30000;
const NOTE = 'textarea[name="caseNote_note"]';
const SIGN_SAVE = '#signSaveImg';
const VERIFY_SIGN = '#signVerifyImg';
const SAVE = '#saveImg';
/** The CARLOS encounter types offered by noteIssueList.jsp's combo box (group types need group notes enabled). */
const ENCOUNTER_TYPE = 'email encounter with client';

/** The icons ApptStatusData draws for the signed and verified statuses when status editing is off (aStatus/aImageName). */
const LEGACY_ICONS = { tS: 'lts.gif', tV: 'ltv.gif', HV: 'hv.gif' };

/** The step labels the manifest's expectedFailure entries name; one place, so the script and the manifest agree. */
const STEP = {
  told: 'the clinician is told the future encounter date was refused and the draft is retained',
  archive: 'the appointment archive row Sign & Save writes holds the status the appointment had before, not the one it was given',
  billing: 'the appointment archive keeps the status the Ontario bill save replaced',
};

// ECHART_VERIFY_PIN selects which finding the run pins, because a script stops at its first failing step and so
// cannot pin two defects in one run. Unset: the full flow, pinned (last) to finding 223 (Save rolls a future
// Encounter Date back without the message). `archive` (entry echart-note-verify-appointment-status-archive): the
// day sheet control, Sign & Save from the To Do appointment, then finding 224. `billing` (entry
// echart-note-verify-appointment-status-billing): the day sheet control, an Ontario OHIP bill saved from the To
// Do appointment, then finding 228. The variants run only the steps their finding needs.
const PIN = (process.env.ECHART_VERIFY_PIN || '').trim();
/** ECHART_VERIFY_PIN must be unset, archive or billing. Judged when the check runs (workflow), never when the module is required. */
function validatePin(value = PIN) {
  if (!['', 'archive', 'billing'].includes(value)) throw new Error(`ECHART_VERIFY_PIN must be unset, archive or billing, not ${value}`);
}

function assertArchivedOriginal(before, after, original, archived) {
  h.assert(after.length === before.length + 1
    && JSON.stringify(after.slice(0, -1)) === JSON.stringify(before),
  'Signing changed historical archives or did not append exactly one');
  h.assert(JSON.stringify(archived) === JSON.stringify(original),
    'The new archive differs from the appointment status/audit fields that were replaced');
}

/** English bundle text for a key, read from the source tree (the same file the application's tests use). */
function bundleMessage(key) {
  const bundle = path.join(__dirname, '..', 'src', 'main', 'resources', 'oscarResources_en.properties');
  const line = fs.readFileSync(bundle, 'utf8').split(/\r?\n/).find(candidate => candidate.startsWith(`${key}=`)
    || candidate.startsWith(`${key} =`));
  h.assert(line, `The English resource bundle has no ${key}, so the expected text cannot be read`);
  return line.slice(line.indexOf('=') + 1).trim();
}
const escapeRegExp = text => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/**
 * The E link stores the appointment number in the session with a fire-and-forget fetch
 * (schedulePage.js.jsp storeApptNo, POST /provider/ViewStoreApptInSession), and Chromium reports that
 * request as ERR_ABORTED when the day sheet is reloaded before it completes, which this check does after
 * every chart. That is the browser abandoning the request, not an application failure. This check does
 * not depend on the session copy of the appointment number (the E link's own URL carries appointmentNo=, which
 * is what the chart reads), so the aborted request is excused here, not asserted. Excuse exactly those entries
 * (fetch, ERR_ABORTED, that path) and nothing else.
 */
function excuseStoreAppointmentAborts(recorder) {
  for (let i = recorder.requestFailures.length - 1; i >= 0; i--) {
    const entry = recorder.requestFailures[i];
    if (entry.resourceType === 'fetch' && /ERR_ABORTED/.test(entry.errorText || '')
        && new URL(entry.url).pathname.endsWith('/provider/ViewStoreApptInSession')) {
      recorder.requestFailures.splice(i, 1);
    }
  }
}

async function workflow(s) {
  validatePin();
  const full = PIN === '';
  const { sql, patient, marker, provider, config, schedule } = s;
  const scheduleContext = await captureScheduleContext(s);
  const q = h.sqlString;
  const signedLabel = bundleMessage('encounter.class.EctSaveEncounterAction.msgSigned');
  const byLabel = bundleMessage('encounter.class.EctSaveEncounterAction.msgSigBy');
  // Only the full flow judges these texts; the archive variant does not read them.
  const verifiedLabel = full || PIN === 'archive' ? bundleMessage('encounter.class.EctSaveEncounterAction.msgVerAndSig') : null;
  const pastDateMessage = full ? bundleMessage('encounter.pastObservationDateError.msg') : null;
  const futureDateMessage = full ? bundleMessage('encounter.observationDateInvalid.msg') : null;

  // ---- Fixtures --------------------------------------------------------------------------------
  const appointments = {};
  let beforeSignArchives;
  let beforeSignAppointment;
  s.cleanup(() => {
    h.assert(s.context.browser().isConnected() === false, 'Appointment cleanup retained: browser close is unconfirmed');
    // The patient is owned by this run, so everything below is the run's, deleted by the patient key.
    const notes = `SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`;
    sql.execute(`DELETE FROM casemgmt_issue_notes WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note_ext WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note_link WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note WHERE demographic_no=${patient};
      DELETE FROM casemgmt_tmpsave WHERE demographic_no=${patient};
      DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient};
      DELETE FROM eChart WHERE demographicNo=${patient};
      DELETE FROM appointmentArchive WHERE demographic_no=${patient};
      DELETE FROM appointment WHERE demographic_no=${patient} AND reason LIKE ${q(`${marker}%`)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM eChart WHERE demographicNo=${patient})
      + (SELECT COUNT(*) FROM appointmentArchive WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM appointment WHERE demographic_no=${patient})`) === '0',
    'Owned chart notes, drafts, locks, appointments or archive rows were not removed');
  });

  const today = scheduleContext.date;
  const [[startHour, endHour, everyMin]] = sql.rows(`SELECT COALESCE(MAX(startHour),8),
    COALESCE(MAX(endHour),18), COALESCE(MAX(everyMin),15) FROM ProviderPreference WHERE providerNo=${q(provider)}`);
  h.assert(/^\d{4}-\d{2}-\d{2}$/.test(today), 'The native day sheet did not report its date');
  const [year, month, day] = today.split('-').map(Number);
  const slotLength = Number(everyMin) * 60;
  /** The icon file the application draws for a status code: "<second letter><icon of the first letter>". */
  const statusIcons = Object.fromEntries(sql.rows('SELECT status, icon, description FROM appointment_status')
    .map(([status, icon, description]) => [status, { icon, description }]));
  const expectedIcon = (status) => {
    const base = statusIcons[status[0]];
    h.assert(base, `The appointment_status table has no row for the status letter ${status[0]}`);
    return { file: `${status.length === 2 ? status[1] : ''}${base.icon}`,
      title: `${base.description}${status.length === 2 ? `/${status[1] === 'S' ? 'Signed' : 'Verified'}` : ''}` };
  };

  /** Book an owned appointment for the patient in the next free slot of the provider's day, status as given. */
  function bookAppointment(status, label, fromHour) {
    for (let candidate = fromHour; candidate < Number(endHour); candidate++) {
      const start = `${String(candidate).padStart(2, '0')}:00:00`;
      const end = sql.value(`SELECT ADDTIME(${q(start)}, SEC_TO_TIME(${slotLength}))`);
      if (sql.value(`SELECT COUNT(*) FROM appointment WHERE provider_no=${q(provider)} AND appointment_date=${q(scheduleContext.date)}
        AND start_time<${q(end)} AND end_time>${q(start)}`) !== '0') continue;
      const id = sql.value(`INSERT INTO appointment (provider_no, appointment_date, start_time, end_time, name, demographic_no,
          notes, reason, location, resources, type, style, billing, status, createdatetime, updatedatetime, creator, lastupdateuser)
        VALUES (${q(provider)}, ${q(scheduleContext.date)}, ${q(start)}, ${q(end)}, ${q(`${marker},Workflow`)}, ${patient},
          '', ${q(`${marker} ${label}`)}, ${q(scheduleContext.location)}, '', NULL, '', '', ${q(status)}, NOW(), NOW(), ${q(config.testUser)}, ${q(provider)});
        SELECT LAST_INSERT_ID()`);
      h.assert(/^[1-9]\d*$/.test(id), `The ${label} appointment fixture was not created`);
      return { id, candidate };
    }
    throw new h.SkipCheck(`No free slot inside the provider's hours today for the ${label} appointment`);
  }
  const todo = bookAppointment('t', 'to-do visit', Number(startHour) + 2);
  const here = bookAppointment('H', 'here visit', todo.candidate + 1);
  appointments.todo = todo.id;
  appointments.here = here.id;

  // The billing variant bills the To Do appointment through the Ontario UI: an owned billing physician and a
  // synthetic HIN on the patient, and the claim the browser saves removed (registered after the physician so it
  // runs before the physician is deleted).
  let owned = null;
  if (PIN === 'billing') {
    owned = createBillingFixture(s);
    g.registerOwnedBillCleanup(s);
    g.scheduleFee(sql, 'A007A');
  }

  // ---- Database helpers ------------------------------------------------------------------------
  const statusOf = id => sql.value(`SELECT status FROM appointment WHERE appointment_no=${id}`);
  /** The status each appointmentArchive row of an appointment holds, oldest first. */
  const archivedStatuses = id => sql.rows(`SELECT status FROM appointmentArchive WHERE appointment_no=${id} ORDER BY id`).map(([status]) => status);
  const archiveFields = 'status,lastupdateuser,updatedatetime,provider_no,demographic_no';
  /** One digest of every column a note could change on the patient's appointments, plus their archive rows. */
  const appointmentsFingerprint = () => sql.value(`SELECT CONCAT(
    (SELECT COALESCE(MD5(GROUP_CONCAT(CONCAT_WS('|', appointment_no, status, provider_no, appointment_date, start_time,
      end_time, name, demographic_no, notes, reason, type, style, billing, location, resources, urgency, remarks,
      program_id, updatedatetime, lastupdateuser) ORDER BY appointment_no)), 'none')
      FROM appointment WHERE demographic_no=${patient}), '/',
    (SELECT COUNT(*) FROM appointmentArchive WHERE demographic_no=${patient}))`);
  /** The note whose text carries `text`; the check gives every note its own text. */
  const noteWith = (text) => {
    const rows = sql.rows(`SELECT note_id, signed, signing_provider_no, provider_no, appointmentNo, encounter_type,
      DATE_FORMAT(observation_date, '%Y-%m-%d %H:%i:%s'), TIMESTAMPDIFF(SECOND, observation_date, NOW()), note
      FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${q(`%${text}%`)} ORDER BY note_id`);
    h.assert(rows.length <= 1, `More than one note holds the text of this step (${rows.length})`);
    if (!rows.length) return null;
    const [id, signed, signer, owner, appointment, encounterType, observed, secondsAgo, body] = rows[0];
    return { id, signed, signer, owner, appointment, encounterType, observed, secondsAgo: Number(secondsAgo), body };
  };
  const noteCount = () => Number(sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}`));
  /** The note is a durable row (polled: the chart answers before the page is done with it). */
  async function waitForNote(text, message) {
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND note LIKE ${q(`%${text}%`)}`, '1', message);
    return noteWith(text);
  }
  const locks = () => sql.value(`SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient}`);
  const signatureName = sql.value(`SELECT COALESCE(NULLIF(TRIM(e.signature), ''), CONCAT(p.first_name, ' ', p.last_name))
    FROM provider p LEFT JOIN providerExt e ON e.provider_no = p.provider_no WHERE p.provider_no=${q(provider)}`);
  h.assert(signatureName, 'The test provider has no signature name');
  /** The signature line the application appends, as the stored note's last line. */
  const signatureLine = body => body.replace(/\s+$/, '').split('\n').pop();
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- every interpolated value goes through escapeRegExp
  const signatureShape = label => new RegExp(`^\\[${escapeRegExp(label)} \\d{2}-[A-Z][a-z]{2}-\\d{4} \\d{1,2}:\\d{2} ${escapeRegExp(byLabel)} ${escapeRegExp(signatureName)}\\]$`);

  // ---- Page helpers ----------------------------------------------------------------------------
  async function reloadDaySheet() {
    await schedule.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
    await schedule.reload({ waitUntil: 'domcontentloaded' });
    await schedule.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
    await schedule.locator('span.dateAppointment').waitFor({ timeout: TIMEOUT });
    await assertScheduleContext(s, scheduleContext);
    excuseStoreAppointmentAborts(s.recorder);
  }
  const statusLink = id => schedule.locator(`a.apptStatus[onclick*="appointment_no=${id}&"]`);
  /** The status letter's link, icon and titles the day sheet shows for an appointment. */
  async function daySheetStatus(id) {
    await reloadDaySheet();
    const link = statusLink(id);
    await link.first().waitFor({ state: 'visible', timeout: TIMEOUT });
    h.assert(await link.count() === 1, `The day sheet does not show the status letter of appointment ${id} exactly once`);
    const image = link.locator('img');
    const onclick = await link.getAttribute('onclick');
    return {
      image: new URL(await image.getAttribute('src'), schedule.url()).pathname.split('/').pop(),
      alt: await image.getAttribute('alt'),
      title: await link.getAttribute('title'),
      current: new URLSearchParams((onclick.match(/\?([^']*)'/) || [])[1]?.replace(/&amp;/g, '&')).get('currentstatus'),
    };
  }
  async function assertDaySheetShows(id, status) {
    const shown = await daySheetStatus(id);
    const expected = expectedIcon(status);
    // With ENABLE_EDIT_APPT_STATUS off the day sheet draws the legacy tables of ApptStatusData (lts.gif for tS),
    // not appointment_status, which these assertions do not describe: skip with the reason rather than fail. Any
    // other icon is judged below.
    if (shown.image !== expected.file && shown.image === LEGACY_ICONS[status]) {
      throw new h.SkipCheck(`The day sheet draws the legacy icon ${shown.image} for status ${status}: appointment status editing `
        + '(ENABLE_EDIT_APPT_STATUS) is off on this install, and the status icons asserted here are the editable ones');
    }
    h.assert(shown.current === status, `The day sheet's status link for appointment ${id} carries status ${shown.current}, the row holds ${status}`);
    h.assert(shown.image === expected.file,
      `The day sheet draws ${shown.image} for status ${status}, expected ${expected.file}`);
    h.assert(shown.alt === expected.title && shown.title === expected.title,
      `The day sheet titles status ${status} as "${shown.title}" / "${shown.alt}", expected "${expected.title}"`);
  }

  const noteField = chart => chart.locator(NOTE).first();
  /** The listed note's whole block (text, Encounter Date, editors, Enc Type), found by its note id. */
  const noteContainer = (chart, id) => chart.locator('div[id^="nc"]').filter({ has: chart.locator(`div#n${id}`) }).first();
  /** Open the chart from an appointment's E link on the day sheet. */
  async function openAppointmentChart(id) {
    await reloadDaySheet();
    const link = schedule.locator(`a.encounterBtn[onclick*=",${id});"]`).first();
    await link.waitFor({ state: 'visible', timeout: TIMEOUT });
    const chart = await ui.clickOpensPopup(schedule, link, {
      context: s.context, recorder: s.recorder, label: 'appointment-chart', timeout: TIMEOUT });
    await noteField(chart).waitFor({ state: 'visible', timeout: TIMEOUT });
    h.assert(await chart.locator('input[name="appointmentNo"]').first().inputValue() === id,
      `The chart opened from the E link does not carry appointment ${id}`);
    return chart;
  }
  /** Leave a chart that stays open after Save: release its note lock, then close the window. */
  async function leaveChart(chart, savedNoteId = null) {
    // The ajax save re-renders the notes and only then binds the saved note's id into the form; the lock is
    // released by that id, so release before the binding and the new note's lock stays behind.
    if (savedNoteId) {
      await chart.waitForFunction(id => document.querySelector('input[name="noteId"]')?.value === id, savedNoteId, { timeout: TIMEOUT });
    }
    await releaseChartLocks(s.context, config.baseUrl, [chart]);
    await chart.close();
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient}`, '0',
      'Leaving the chart left a note lock behind');
  }
  const chartSaveRequest = method => request => request.method() === 'POST' && /\/CaseManagementEntry(\?|$)/.test(request.url())
    && new URLSearchParams(request.postData() || '').get('method') === method;
  /** Press a toolbar button that submits the page and closes the chart window (saveAndExit). */
  async function pressAndExit(chart, button, opener = null, method = 'saveAndExit') {
    const closed = chart.waitForEvent('close', { timeout: TIMEOUT });
    closed.catch(() => {});
    // close.jsp reloads the window that opened the chart. Wait for that reload to finish, or the next
    // navigation of the day sheet collides with it (page.reload: net::ERR_ABORTED).
    const openerReloaded = opener ? opener.waitForEvent('load', { timeout: TIMEOUT }) : null;
    openerReloaded?.catch(() => {});
    const [response] = await Promise.all([
      chart.waitForResponse(response => chartSaveRequest(method)(response.request()), { timeout: TIMEOUT }),
      chart.locator(button).first().click({ timeout: TIMEOUT }).catch((error) => {
        // The window closes under the click when the save succeeds; that is the outcome, not an error.
        if (!chart.isClosed()) throw error;
      }),
    ]);
    h.assert(response.status() < 400, `${button} answered HTTP ${response.status()}`);
    await closed;
    if (openerReloaded) {
      await openerReloaded;
      await opener.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
      excuseStoreAppointmentAborts(s.recorder);
    }
  }
  /** Press Save (ajax) and return once the chart has re-rendered with the saved note. */
  async function pressSave(chart) {
    const [response] = await Promise.all([
      chart.waitForResponse(response => chartSaveRequest('save')(response.request()), { timeout: TIMEOUT }),
      chart.locator(SAVE).first().click({ timeout: TIMEOUT }),
    ]);
    h.assert(response.status() < 400, `Save answered HTTP ${response.status()}`);
    return response;
  }

  // ---- Steps -----------------------------------------------------------------------------------
  await s.step('the day sheet lists both owned appointments with the icons of their stored statuses and an E link each', async () => {
    h.assert(statusOf(appointments.todo) === 't' && statusOf(appointments.here) === 'H', 'The appointment fixtures do not hold the statuses this step expects');
    await assertDaySheetShows(appointments.todo, 't');
    await assertDaySheetShows(appointments.here, 'H');
    for (const id of [appointments.todo, appointments.here]) {
      h.assert(await schedule.locator(`a.encounterBtn[onclick*=",${id});"]`).count() === 1, `Appointment ${id} has no E link on the day sheet`);
    }
  });

  if (PIN === 'billing') {
    // Pinned to finding 228. The appointment edit, the status link and the chart's legacy encounter save archive the
    // appointment BEFORE changing its status; the Ontario bill save (BillingOnSaveController >
    // BillingClaimSubmissionService.updateApptStatus > BillingOnLookupService.updateApptStatus) archives the
    // appointment before it sets Billed (fixed for #4589).
    await s.step('an Ontario OHIP bill saved from the To Do appointment writes the claim and marks the appointment Billed (B)', async () => {
      await reloadDaySheet();
      const form = await g.openBillForm(s, appointments.todo);
      await g.chooseBillingPhysician(form, owned.providerNo);
      await form.locator('input[name="serviceCode0"]').fill('A007A');
      await form.locator('input[name="dxCode"]').fill('250');
      await g.nextToReview(form);
      const [response] = await Promise.all([
        form.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/billing/CA/ON/BillingONSave'), { timeout: TIMEOUT }),
        form.locator('form[name="titlesearch"] input[type="submit"][value="Save"]').click(),
      ]);
      h.assert(response.status() === 200, `The bill save answered HTTP ${response.status()}`);
      const headers = g.headersOf(sql, patient, ['appointment_no', 'provider_no']);
      h.assert(headers.length === 1 && headers[0].appointment_no === appointments.todo && headers[0].provider_no === owned.providerNo,
        `The save did not write exactly one claim for the appointment and the owned billing physician (${headers.length} header(s))`);
      h.assert(g.itemsOf(sql, headers[0].id).some(item => item.service_code === 'A007A'), 'The claim does not carry the typed service code');
      await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${appointments.todo}`, 'B',
        `The bill save did not mark the appointment Billed (its status is ${statusOf(appointments.todo)})`);
      await form.close().catch(() => {});
    });
    await s.step(STEP.billing, async () => {
      const rows = archivedStatuses(appointments.todo);
      h.assert(rows.includes('t'), `The appointment archive holds [${rows.join(', ')}] for an appointment that was t and became B: the status it replaced is in no archive row`);
    });
    return;
  }

  if (full) {
    await s.step('a chart opened from the Master Record carries no appointment', async () => {
      const chart = await s.chart();
      await noteField(chart).waitFor({ state: 'visible', timeout: TIMEOUT });
      h.assert(await chart.locator('input[name="appointmentNo"]').first().inputValue() === '0',
        'The chart opened from the Master Record carries an appointment number');
    });

    await s.step('Sign & Save on a chart with no appointment signs the note and changes no appointment', async () => {
      const chart = await s.chart();
      const text = `${marker} no-appointment sign one`;
      const before = appointmentsFingerprint();
      await noteField(chart).fill(text);
      await pressAndExit(chart, SIGN_SAVE, s.master);
      const note = await waitForNote(text, 'Sign & Save did not write the note');
      h.assert(note.signed === '1' && note.signer === provider, `The note was not signed by the provider (${note.signed}/${note.signer})`);
      h.assert(note.appointment === '0' || note.appointment === null, `The note carries appointment ${note.appointment}`);
      h.assert(signatureShape(signedLabel).test(signatureLine(note.body)), 'The note does not end with the signature line');
      h.assert(appointmentsFingerprint() === before, 'Signing a note with no appointment changed an appointment row or wrote an archive row');
    });
  }

  await s.step('Sign & Save from the To Do appointment\'s chart signs the note for it and the status becomes tS', async () => {
    const chart = await openAppointmentChart(appointments.todo);
    const text = `${marker} signed from the to-do visit`;
    const before = appointmentsFingerprint();
    if (PIN === 'archive') {
      beforeSignArchives = sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${appointments.todo} ORDER BY id`);
      [beforeSignAppointment] = sql.rows(`SELECT ${archiveFields} FROM appointment WHERE appointment_no=${appointments.todo}`);
    }
    await noteField(chart).fill(text);
    await pressAndExit(chart, SIGN_SAVE, schedule);
    const note = await waitForNote(text, 'Sign & Save did not write the note');
    h.assert(note.signed === '1' && note.signer === provider, `The note was not signed by the provider (${note.signed}/${note.signer})`);
    h.assert(note.appointment === appointments.todo, `The note carries appointment ${note.appointment}, expected ${appointments.todo}`);
    h.assert(signatureShape(signedLabel).test(signatureLine(note.body)), 'The note does not end with the Signed signature line');
    await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${appointments.todo}`, 'tS',
      `Signing did not make the appointment's status tS (it is ${statusOf(appointments.todo)})`);
    h.assert(statusOf(appointments.here) === 'H', 'Signing from one appointment changed the other appointment');
    // Control for the no-appointment steps: the digest they rely on does move when an appointment is signed.
    h.assert(appointmentsFingerprint() !== before, 'The appointment digest did not change when an appointment was signed');
  });

  if (PIN === 'archive') {
    // Both chart signing routes must archive the old status after saving the note.
    await s.step('Sign & Save from the To Do appointment writes an appointmentArchive row for it', async () => {
      await expectValue(sql, `SELECT IF(COUNT(*) >= 1, 'yes', 'no') FROM appointmentArchive WHERE appointment_no=${appointments.todo}`, 'yes',
        'Sign & Save did not write an appointmentArchive row for the appointment (the pin below judges what that row holds)');
    });
    await s.step(STEP.archive, async () => {
      const archives = sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${appointments.todo} ORDER BY id`);
      const [last] = sql.rows(`SELECT ${archiveFields} FROM appointmentArchive WHERE appointment_no=${appointments.todo} ORDER BY id DESC LIMIT 1`);
      assertArchivedOriginal(beforeSignArchives, archives, beforeSignAppointment, last);
      h.assert(last[0] === 't', 'The signing archive did not retain the old To Do status');
    });
    await s.step('Verify & Sign archives the signed status before changing the same appointment to verified', async () => {
      const chart = await openAppointmentChart(appointments.todo);
      const text = `${marker} archive verified from the to-do visit`;
      const oldArchives = sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${appointments.todo} ORDER BY id`);
      const [oldAppointment] = sql.rows(`SELECT ${archiveFields} FROM appointment WHERE appointment_no=${appointments.todo}`);
      const otherAppointment = sql.rows(`SELECT * FROM appointment WHERE appointment_no=${appointments.here}`);
      const otherArchives = sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${appointments.here} ORDER BY id`);
      await noteField(chart).fill(text);
      await pressAndExit(chart, VERIFY_SIGN, schedule);
      const note = await waitForNote(text, 'Verify & Sign did not write the owned note');
      h.assert(note.signed === '1' && note.signer === provider && note.appointment === appointments.todo,
        'Verify & Sign wrote another patient/provider/appointment note');
      h.assert(signatureShape(verifiedLabel).test(signatureLine(note.body)), 'The verified note lost its verification signature');
      await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${appointments.todo}`, 'tV',
        'Verify & Sign did not transition the owned appointment');
      const archives = sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${appointments.todo} ORDER BY id`);
      const [last] = sql.rows(`SELECT ${archiveFields} FROM appointmentArchive WHERE appointment_no=${appointments.todo} ORDER BY id DESC LIMIT 1`);
      assertArchivedOriginal(oldArchives, archives, oldAppointment, last);
      h.assert(archivedStatuses(appointments.todo).at(-1) === 'tS', 'The verification archive did not retain the old signed status');
      h.assert(JSON.stringify(sql.rows(`SELECT * FROM appointment WHERE appointment_no=${appointments.here}`)) === JSON.stringify(otherAppointment)
        && JSON.stringify(sql.rows(`SELECT * FROM appointmentArchive WHERE appointment_no=${appointments.here} ORDER BY id`)) === JSON.stringify(otherArchives),
      'Verifying one appointment changed another appointment or its archives');
    });
    return;
  }

  await s.step('the day sheet shows the Signed icon, title and status link for the signed appointment', async () => {
    await assertDaySheetShows(appointments.todo, 'tS');
    await assertDaySheetShows(appointments.here, 'H');
  });

  await s.step('Verify & Sign from the same appointment writes a signed note with the verify line and the status becomes tV', async () => {
    const chart = await openAppointmentChart(appointments.todo);
    const text = `${marker} verified from the to-do visit`;
    await noteField(chart).fill(text);
    await pressAndExit(chart, VERIFY_SIGN, schedule);
    const note = await waitForNote(text, 'Verify & Sign did not write the note');
    h.assert(note.signed === '1' && note.signer === provider, `The verified note was not signed by the provider (${note.signed}/${note.signer})`);
    h.assert(note.appointment === appointments.todo, `The note carries appointment ${note.appointment}, expected ${appointments.todo}`);
    h.assert(signatureShape(verifiedLabel).test(signatureLine(note.body)),
      `The note does not end with the Verified and Signed line: "${signatureLine(note.body)}"`);
    h.assert(!note.body.includes(`[${signedLabel} `), 'The verified note also carries the plain Signed line');
    await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${appointments.todo}`, 'tV',
      `Verify & Sign did not make the appointment's status tV (it is ${statusOf(appointments.todo)})`);
  });

  await s.step('the day sheet shows the Verified icon, title and status link', async () => {
    await assertDaySheetShows(appointments.todo, 'tV');
  });

  await s.step('Verify & Sign from the Here appointment (never signed) makes the status HV and the day sheet shows it', async () => {
    const chart = await openAppointmentChart(appointments.here);
    const text = `${marker} verified from the here visit`;
    await noteField(chart).fill(text);
    await pressAndExit(chart, VERIFY_SIGN, schedule);
    const note = await waitForNote(text, 'Verify & Sign did not write the note');
    h.assert(note.signed === '1' && note.signer === provider, `The verified note was not signed by the provider (${note.signed}/${note.signer})`);
    h.assert(note.appointment === appointments.here, `The note carries appointment ${note.appointment}, expected ${appointments.here}`);
    h.assert(signatureShape(verifiedLabel).test(signatureLine(note.body)), 'The note does not end with the Verified and Signed line');
    await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${appointments.here}`, 'HV',
      `Verify & Sign did not make the Here appointment's status HV (it is ${statusOf(appointments.here)})`);
    h.assert(statusOf(appointments.todo) === 'tV', 'Verifying one appointment changed the other appointment');
    await assertDaySheetShows(appointments.here, 'HV');
  });

  await s.step('after charts were opened from appointments, a chart from the Master Record still signs with no appointment and changes none', async () => {
    const chart = await s.chart();
    h.assert(await chart.locator('input[name="appointmentNo"]').first().inputValue() === '0',
      'The Master Record chart carries an appointment number after charts were opened from appointments');
    const text = `${marker} no-appointment sign two`;
    const before = appointmentsFingerprint();
    await noteField(chart).fill(text);
    await pressAndExit(chart, SIGN_SAVE, s.master);
    const note = await waitForNote(text, 'Sign & Save did not write the note');
    h.assert(note.signed === '1' && (note.appointment === '0' || note.appointment === null),
      `The note was not signed with no appointment (${note.signed}/${note.appointment})`);
    h.assert(appointmentsFingerprint() === before, 'Signing a note with no appointment changed an appointment row or wrote an archive row');
  });

  // ---- Encounter Date --------------------------------------------------------------------------
  const backDated = sql.value('SELECT DATE_SUB(CURDATE(), INTERVAL 3 DAY)');
  const backDatedText = `${marker} back-dated note`;
  let backDatedShown;
  await s.step('a back-dated Encounter Date picked in the calendar and saved is stored exactly as shown', async () => {
    const chart = await s.chart();
    await noteField(chart).fill(backDatedText);
    backDatedShown = await ui.pickDate(chart, '#observationDate', backDated, { timeout: TIMEOUT });
    h.assert(await chart.locator('#observationDate').inputValue() === backDatedShown, 'The Encounter Date field changed after it was picked');
    await pressSave(chart);
    const note = await waitForNote(backDatedText, 'Save did not write the back-dated note');
    h.assert(note.observed.startsWith(backDated), `The note's observation_date is ${note.observed}, not on ${backDated}`);
    const stored = sql.value(`SELECT DATE_FORMAT(observation_date, '%d-%b-%Y %H:%i') FROM casemgmt_note WHERE note_id=${note.id}`);
    h.assert(stored === backDatedShown, `The note's observation_date reads "${stored}", the field showed "${backDatedShown}"`);
    h.assert(note.signed === '0', 'Save signed the note');
    await leaveChart(chart, note.id);
  });

  const signedBackDated = sql.value('SELECT DATE_SUB(CURDATE(), INTERVAL 5 DAY)');
  const signedBackDatedText = `${marker} back-dated signed note`;
  let signedBackDatedShown;
  await s.step('a back-dated Encounter Date on a note signed with Sign & Save is stored exactly as shown', async () => {
    const chart = await s.chart();
    // The provider's unsigned back-dated note is the chart's editor; start a fresh note for this one.
    await chart.locator('#newNoteImg').click({ timeout: TIMEOUT });
    await noteField(chart).fill(signedBackDatedText);
    signedBackDatedShown = await ui.pickDate(chart, '#observationDate', signedBackDated, { timeout: TIMEOUT });
    await pressAndExit(chart, SIGN_SAVE, s.master);
    const note = await waitForNote(signedBackDatedText, 'Sign & Save did not write the back-dated note');
    h.assert(note.signed === '1' && note.signer === provider, `The note was not signed by the provider (${note.signed}/${note.signer})`);
    const stored = sql.value(`SELECT DATE_FORMAT(observation_date, '%d-%b-%Y %H:%i') FROM casemgmt_note WHERE note_id=${note.id}`);
    h.assert(note.observed.startsWith(signedBackDated) && stored === signedBackDatedShown,
      `The signed note's observation_date reads "${stored}", the field showed "${signedBackDatedShown}" (${signedBackDated})`);
  });

  await s.step('reopening the chart lists every note in Encounter Date order, oldest first, back-dated notes included, each with its date', async () => {
    const chart = await s.chart();
    const backDatedId = noteWith(backDatedText).id;
    const signedBackDatedId = noteWith(signedBackDatedText).id;
    await chart.locator(`div#n${backDatedId}`).waitFor({ timeout: TIMEOUT });
    const listed = await chart.evaluate(() => [...document.querySelectorAll('div[id^="nc"]')]
      .map(container => (container.querySelector('div[id^="n"]:not([id^="nc"])') || {}).id || '')
      .filter(id => /^n[1-9]\d*$/.test(id)).map(id => id.slice(1)));
    // Oldest first by observation_date, not by the order the notes were written: the two back-dated notes were
    // written last, one of them unsigned (the chart's editor) and one signed, and must still come first.
    const expected = sql.rows(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}
      ORDER BY observation_date ASC, note_id ASC`).map(([id]) => id);
    h.assert(expected.length >= 7 && expected[0] === signedBackDatedId && expected[1] === backDatedId,
      'The fixture notes are not the shape this step expects (the two back-dated notes oldest)');
    h.assert(JSON.stringify(listed) === JSON.stringify(expected),
      `The chart lists the notes as ${listed.join(',')}, in Encounter Date order they are ${expected.join(',')}`);
    // The unsigned note is listed in edit mode, where the date is the field's value, not text.
    for (const [id, shownDate] of [[backDatedId, backDatedShown], [signedBackDatedId, signedBackDatedShown]]) {
      const container = noteContainer(chart, id);
      const field = container.locator('#observationDate');
      const shown = await field.count() ? await field.inputValue() : await container.innerText();
      h.assert(shown.includes(shownDate), `Note ${id} does not show its Encounter Date "${shownDate}": ${shown.replace(/\s+/g, ' ').slice(0, 200)}`);
    }
    await leaveChart(chart);
  });

  // ---- Encounter type --------------------------------------------------------------------------
  const typedText = `${marker} encounter type note`;
  await s.step('the encounter type picked in the combo box is stored with the note and shown when the chart is reopened', async () => {
    const chart = await s.chart();
    // The provider's earlier unsaved-to-sign notes open in the editor, so start a fresh note with the New button.
    await chart.locator('#newNoteImg').click({ timeout: TIMEOUT });
    await noteField(chart).fill(typedText);
    const combos = chart.locator('input.encTypeCombo[id$="_combo"]');
    await combos.first().waitFor({ state: 'attached', timeout: TIMEOUT });
    const combo = combos.filter({ visible: true });
    h.assert(await combo.count() === 1, `The chart offers ${await combo.count()} visible encounter type boxes, not one`);
    const comboId = await combo.getAttribute('id');
    const selectId = comboId.replace(/_combo$/, '');
    await combo.click({ timeout: TIMEOUT });
    const option = chart.locator(`#${selectId}_options`).getByText(ENCOUNTER_TYPE, { exact: true });
    await option.first().click({ timeout: TIMEOUT });
    h.assert(await chart.locator(`#${selectId}`).inputValue() === ENCOUNTER_TYPE, 'Picking the type did not set the encounter type field');
    await pressSave(chart);
    const note = await waitForNote(typedText, 'Save did not write the note');
    h.assert(note.encounterType === ENCOUNTER_TYPE, `The note's encounter_type is "${note.encounterType}", not "${ENCOUNTER_TYPE}"`);
    await leaveChart(chart, note.id);
    const reopened = await s.chart();
    // Unsigned notes of the provider are listed in edit mode, where the type is the select's value.
    const container = noteContainer(reopened, note.id);
    const select = container.locator('select[name="caseNote.encounter_type"]');
    const shown = await select.count() ? await select.inputValue() : await container.innerText();
    h.assert(shown.includes(ENCOUNTER_TYPE), `The reopened note does not show its encounter type: ${shown.replace(/\s+/g, ' ').slice(0, 200)}`);
    await leaveChart(reopened);
  });

  // The future-date refusals deliberately leave unsaved text. Run them last so a
  // recovered draft cannot prompt to save while the encounter-type case opens a new note.
  await s.step('a future day picked in the calendar is stopped in the browser with the past-date message and nothing is posted', async () => {
    const chart = await s.chart();
    const text = `${marker} future day note`;
    const tomorrow = sql.value('SELECT DATE_ADD(CURDATE(), INTERVAL 1 DAY)');
    const posted = [];
    // Saves only: the draft autosave posts to the same route on its own timer.
    const watch = request => { if (chartSaveRequest('save')(request)) posted.push(request); };
    await noteField(chart).fill(text);
    await ui.pickDate(chart, '#observationDate', tomorrow, { timeout: TIMEOUT });
    const before = noteCount();
    chart.on('request', watch);
    const dialogs = await h.withExpectedDialogs(chart, async () => {
      await chart.locator(SAVE).first().click({ timeout: TIMEOUT });
      await chart.waitForTimeout(1500);
    });
    chart.off('request', watch);
    h.assert(dialogs.length === 1 && dialogs[0].type === 'alert' && dialogs[0].text === pastDateMessage,
      `Expected one alert "${pastDateMessage}", got ${JSON.stringify(dialogs.map(d => d.text))}`);
    h.assert(posted.length === 0, `The browser posted ${posted.length} request(s) to the chart despite refusing the date`);
    h.assert(noteCount() === before && noteWith(text) === null, 'A note was written for the refused future day');
    await leaveChart(chart);
  });

  const rolledBackText = `${marker} future date draft retained`;
  const toldAbout = { dialogs: [], page: '', response: '' };
  await s.step('a future Encounter Date that reaches the server is refused before persistence and the editor retains the draft', async () => {
    const chart = await s.chart();
    await noteField(chart).fill(rolledBackText);
    const marks = { bad: s.recorder.badResponses.length, console: s.recorder.consoleIssues.length };
    // The browser refuses a day after today, so the posted date is rewritten in flight to tomorrow. The
    // same request is what the browser sends for a time later today (the calendar's default time is 12:00).
    const tomorrow = sql.value(`SELECT DATE_FORMAT(DATE_ADD(CURDATE(), INTERVAL 1 DAY), '%d-%b-%Y 09:00')`);
    await chart.route('**/CaseManagementEntry*', async (route) => {
      const params = new URLSearchParams(route.request().postData() || '');
      if (route.request().method() === 'POST' && params.get('method') === 'save') {
        params.set('observation_date', tomorrow);
        await route.continue({ postData: params.toString() });
      } else {
        await route.continue();
      }
    });
    toldAbout.dialogs = (await h.withExpectedDialogs(chart, async () => {
      const [response] = await Promise.all([
        chart.waitForResponse(response => chartSaveRequest('save')(response.request()), { timeout: TIMEOUT }),
        chart.locator(SAVE).first().click({ timeout: TIMEOUT }),
      ]);
      h.assert(response.status() === 400, `Future-date Save answered HTTP ${response.status()}, expected 400`);
      toldAbout.response = await response.text();
      await chart.waitForTimeout(2000);
    })).map(dialog => dialog.text);
    toldAbout.page = await chart.locator('body').innerText();
    await chart.unroute('**/CaseManagementEntry*');
    h.assert(noteWith(rolledBackText) === null, 'The refused future-date draft was persisted');
    h.assert(await noteField(chart).inputValue() === rolledBackText, 'The editor lost the refused draft');
    const refusals = s.recorder.badResponses.slice(marks.bad);
    h.assert(refusals.length === 1 && refusals[0].status === 400
      && new URL(refusals[0].url).pathname.endsWith('/CaseManagementEntry'),
    'The future-date refusal was not the only bad response');
    s.recorder.badResponses.splice(marks.bad, 1);
    for (let i = s.recorder.consoleIssues.length - 1; i >= marks.console; i--) {
      const entry = s.recorder.consoleIssues[i];
      if (entry.type === 'error' && /status of 400\b/.test(entry.text) && entry.location
          && new URL(entry.location.url).pathname.endsWith('/CaseManagementEntry')) {
        s.recorder.consoleIssues.splice(i, 1);
      }
    }
    await leaveChart(chart);
  });

  // LAST, because a script stops at its first failing step: pinned to the finding in the manifest entry.
  await s.step(STEP.told, async () => {
    const told = toldAbout.dialogs.some(text => text.includes(futureDateMessage))
      || toldAbout.page.includes(futureDateMessage) || toldAbout.response.includes(futureDateMessage);
    h.assert(told, `Save refused the date without showing "${futureDateMessage}" (alerts: ${JSON.stringify(toldAbout.dialogs)}; `
      + 'neither the chart page nor the save response contains it)');
  });
}

module.exports = { workflow, STEP, validatePin, assertArchivedOriginal };
if (require.main === module) runWorkflow('echart-note-verify-appointment-status', workflow, { openPatient: true });
