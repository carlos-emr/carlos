#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * The edit popup's "No show" and "Cancel Appt" buttons. Both post the form to appointment/UpdateRecord
 * with buttoncancel set, a branch of AppointmentUpdateRecordController that changes only the status.
 * appointment-lifecycle cancels through the status select instead, so no check pressed either button.
 *
 * User path (throwaway login, its own day sheet): Schedule ▸ the appointment's own link ▸ edit popup
 * (appointment/editappointment) ▸ No show; another appointment ▸ Cancel Appt; two billed appointments ▸
 * No show or Cancel Appt ▸ the billed confirmation, dismissed and then accepted.
 * Asserted: No show stores status N and Cancel Appt status C, with the throwaway as lastupdateuser and
 * every other field as it was; each writes one appointmentArchive row holding the status before; the
 * popup closes and the day sheet reloads, greys the cell (class Cancelled) and drops the appointment
 * from the provider's count. Dismissing the billed confirmation sends nothing and leaves the popup open.
 * On Ontario, an invoice and payment linked to the billed No Show must survive both decisions unchanged.
 * Fixtures: the throwaway login (lib/gap-provider-fixture.js, a number owning no appointment rows), the
 * owned FAKE- patient and four appointments for today seeded by SQL. Cleanup deletes the appointment
 * and archive rows by the throwaway's number, then the throwaway, and asserts they are gone.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { createUnbookedThrowaway, registerAppointmentCleanup } = require('./lib/gap-provider-fixture');

// Every column the full-update branch rewrites from the form, which the buttoncancel branch must leave alone.
const KEPT = ['appointment_date', 'start_time', 'end_time', 'name', 'demographic_no', 'reason', 'notes', 'location', 'resources',
  'type', 'style', 'billing', 'remarks', 'urgency'];

// A billed flag alone cannot show whether marking No Show also touched a payment.
// Ontario and BC have different invoice schemas. Keep the status and archive assertions on both.
function checkOntarioInvoice(s, appointment, date, provider) {
  const { sql, patient, marker } = s;
  if (sql.value("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='billing_on_cheader1'") === '0') {
    h.assert(sql.value("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='billingmaster'") === '1',
      'No supported provincial billing schema was found');
    return () => {};
  }
  const owned = 'demographic_no=? AND appointment_no=? AND comment1=?';
  const keys = [patient, appointment, marker];
  const headers = () => sql.rows(`SELECT * FROM billing_on_cheader1 WHERE ${owned} ORDER BY id`, keys);
  h.assert(headers().length === 0, 'Invoice marker is already in use');
  s.cleanup(() => {
    const ids = sql.rows(`SELECT id FROM billing_on_cheader1 WHERE ${owned}`, keys);
    for (const [id] of ids) {
      sql.execute('DELETE FROM billing_on_payment WHERE billing_no=? AND creator=?', [id, provider]);
      h.assert(sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE billing_no=?', [id]) === '0',
        'A payment remains on the owned invoice');
      sql.execute(`DELETE FROM billing_on_cheader1 WHERE id=? AND ${owned}`, [id, ...keys]);
    }
    h.assert(headers().length === 0, 'The owned invoice remains');
  });
  const id = sql.insertId(`INSERT INTO billing_on_cheader1
    (header_id,transc_id,rec_id,pay_program,demographic_no,appointment_no,comment1,provider_no,billing_date,total,paid,status,creator)
    VALUES (0,'HE','H','PAT',?,?,?,?,?,40.00,15.00,'P',?)`, [...keys, provider, date, provider]);
  sql.execute(`INSERT INTO billing_on_payment
    (billing_no,pay_date,creator,total_payment,total_discount,total_refund,total_credit)
    VALUES (?,NOW(),?,15.00,0,0,0)`, [id, provider]);
  const payments = () => sql.rows('SELECT * FROM billing_on_payment WHERE billing_no=? ORDER BY payment_id', [id]);
  const snapshot = () => JSON.stringify([headers(), payments()]);
  h.assert(headers().length === 1 && payments().length === 1, 'Failed to seed a linked invoice and payment');
  const before = snapshot();
  return () => h.assert(snapshot() === before, 'A booking action modified the invoice or payment');
}

async function workflow(s) {
  const { sql, config, recorder, marker, patient } = s;
  const fixture = createUnbookedThrowaway(s);
  registerAppointmentCleanup(s, fixture);
  const owner = h.sqlString(fixture.providerNo);
  // The schedule opens on the server's today, which can differ from the runner's clock around midnight; the database date
  // is the one the other checks seed against (CURDATE()).
  const dateKey = sql.value("SELECT DATE_FORMAT(CURDATE(),'%Y-%m-%d')");
  const name = `${marker},Workflow`;
  // Non-empty values for every kept column, so "unchanged" cannot hold by accident; style and billing are VARCHAR(10).
  const marked = h.sqlString(marker);
  const short = h.sqlString(`p${marker.slice(-8)}`);
  const seeded = {};
  for (const [label, start, status] of [['noShow', '09:00:00', 't'], ['cancel', '10:00:00', 't'], ['billed', '11:00:00', 'B'], ['billedNoShow', '12:00:00', 'B']]) {
    seeded[label] = sql.value(`INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,demographic_no,reason,notes,
        location,resources,type,style,billing,remarks,urgency,status,createdatetime,updatedatetime,creator,lastupdateuser)
      VALUES (${owner},${h.sqlString(dateKey)},${h.sqlString(start)},${h.sqlString(start.replace(':00:00', ':14:00'))},${h.sqlString(name)},${patient},
        ${h.sqlString(`${marker} ${label}`)},${h.sqlString(`${marker} notes`)},${marked},${marked},${marked},${short},${short},${marked},${marked},
        ${h.sqlString(status)},NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)});
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(seeded[label]), `The ${label} appointment was not seeded`);
  }
  const assertInvoiceUnchanged = checkOntarioInvoice(s, seeded.billedNoShow, dateKey, fixture.providerNo);
  const kept = id => JSON.stringify(sql.rows(`SELECT ${KEPT.join(',')} FROM appointment WHERE appointment_no=${id}`));
  const before = Object.fromEntries(Object.entries(seeded).map(([label, id]) => [label, kept(id)]));

  const context = await h.newContext(s.context.browser(), config);
  context.setDefaultTimeout(20000);
  context.on('page', page => h.wireStrictPage(page, 'throwaway', recorder));
  const schedule = await h.login(context, { ...config, testUser: fixture.username }, recorder, { label: 'throwaway-login' });
  const link = id => schedule.locator(`a[onclick*="/appointment/editappointment?appointment_no=${id}&"]`).first();
  const cell = id => schedule.locator('td.appt').filter({ has: link(id) });
  // The zoom-view link heads the provider's column as "<name> (<count>)", counting booked, not cancelled, patients.
  const count = async () => {
    const text = await schedule.locator(`a[onclick^="goZoomView('${fixture.providerNo}'"]`).first().innerText();
    const match = /\((\d+)\)\s*$/.exec(text.trim());
    h.assert(match, `The day sheet's provider heading shows no appointment count: "${text}"`);
    return Number(match[1]);
  };
  const openEdit = async (id, label) => {
    await link(id).waitFor({ state: 'attached' });
    const edit = await ui.clickOpensPopup(schedule, link(id), { context, recorder, label, timeout: 20000 });
    await edit.waitForLoadState('networkidle', { timeout: 20000 }).catch(() => {});
    return edit;
  };
  // The result page calls opener.refresh() (a reload of the day sheet) and closes itself.
  const pressAndAwaitClose = async (edit, button, expectedPrompt) => {
    const reloaded = schedule.waitForEvent('framenavigated', { predicate: frame => frame === schedule.mainFrame(), timeout: 20000 })
      .then(() => true, () => false);
    const closed = edit.waitForEvent('close', { timeout: 20000 }).then(() => true, () => false);
    // Chromium can report the popup's own window.close() before it acknowledges the click.
    const click = () => button.click({ noWaitAfter: true }).catch(async error => { if (!await closed) throw error; });
    if (expectedPrompt) {
      const accepted = await h.withExpectedDialogs(edit, click, { accept: true });
      h.assert(accepted.length === 1 && accepted[0].type === 'confirm' && accepted[0].text === expectedPrompt,
        'Expected the same billed prompt');
    } else {
      await click();
    }
    h.assert(await closed, 'The edit popup did not close after the save');
    h.assert(await reloaded, 'The day sheet did not reload after the popup saved');
    await schedule.waitForLoadState('domcontentloaded');
  };
  const archived = id => sql.value(`SELECT COALESCE(GROUP_CONCAT(status ORDER BY id), '') FROM appointmentArchive WHERE appointment_no=${id}`);

  await s.step('the day sheet lists the four appointments and counts them', async () => {
    for (const id of Object.values(seeded)) {
      await link(id).waitFor({ state: 'attached' });
      h.assert(!/\bCancelled\b/.test(await cell(id).getAttribute('class')), `Appointment ${id} is greyed before any change`);
    }
    h.assert(await count() === 4, `The provider heading counts ${await count()} appointments, not 4`);
  });

  for (const [label, buttonId, status, remaining] of [['noShow', '#noShowButton', 'N', 3], ['cancel', '#cancelButton', 'C', 2]]) {
    const id = seeded[label];
    await s.step(`${buttonId === '#noShowButton' ? 'No show' : 'Cancel Appt'} stores status ${status}, archives the booking and leaves the rest`, async () => {
      const edit = await openEdit(id, `edit-${label}`);
      await pressAndAwaitClose(edit, edit.locator(buttonId));
      await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${id}`, status, `The appointment status is not ${status}`);
      h.assert(sql.value(`SELECT lastupdateuser FROM appointment WHERE appointment_no=${id}`) === fixture.providerNo,
        'The change is not recorded as made by the logged-in provider');
      h.assert(kept(id) === before[label], 'The button changed more than the status');
      h.assert(archived(id) === 't', `The archive holds "${archived(id)}", not the one booking as it was (t)`);
    });

    await s.step(`the reloaded day sheet greys the ${status} appointment and counts ${remaining}`, async () => {
      await link(id).waitFor({ state: 'attached' });
      h.assert(/\bCancelled\b/.test(await cell(id).getAttribute('class')), `The ${status} appointment is not greyed on the day sheet`);
      h.assert(await count() === remaining, `The provider heading counts ${await count()} appointments, not ${remaining}`);
    });
  }

  for (const [label, buttonId, action, status, remaining] of [
    ['billed', '#cancelButton', 'Cancel Appt', 'C', 1],
    ['billedNoShow', '#noShowButton', 'No Show', 'N', 0],
  ]) {
    await s.step(`${action} on a billed appointment asks first; dismissing sends nothing`, async () => {
      const id = seeded[label];
      const edit = await openEdit(id, `edit-${label}`);
      const actionField = edit.locator('[name="buttoncancel"]');
      const previousAction = await actionField.inputValue();
      const posts = [];
      edit.on('request', request => { if (request.method() === 'POST') posts.push(request.url()); });
      const dialogs = await h.withExpectedDialogs(edit, () => edit.locator(buttonId).click(), { accept: false });
      const billed = /billed|facturé|facturado|faturad[oa]|rozliczona|pobrana/i;
      const requestedAction = status === 'N' ? /no-show|pas présenté|inasistencia|nieobecno|compareceu/i : /cancel|annuler|anulowa/i;
      h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm'
        && billed.test(dialogs[0].text) && requestedAction.test(dialogs[0].text),
        `${action} on a billed appointment did not ask about the bill: ${JSON.stringify(dialogs)}`);
      h.assert(!edit.isClosed() && posts.length === 0, 'Dismissing the confirmation still sent the form');
      h.assert(await actionField.inputValue() === previousAction, 'Dismissing the confirmation changed the pending action');
      h.assert(sql.value(`SELECT status FROM appointment WHERE appointment_no=${id}`) === 'B' && archived(id) === '',
        'Dismissing the confirmation changed the billed appointment');
      assertInvoiceUnchanged();

      await pressAndAwaitClose(edit, edit.locator(buttonId), dialogs[0].text);
      await expectValue(sql, `SELECT status FROM appointment WHERE appointment_no=${id}`, status, `Accepting did not set status ${status}`);
      h.assert(kept(id) === before[label], 'Updating the billed appointment changed more than the status');
      assertInvoiceUnchanged();
      h.assert(archived(id) === 'B', `The archive holds "${archived(id)}", not the billed booking (B)`);
      await link(id).waitFor({ state: 'attached' });
      h.assert(/\bCancelled\b/.test(await cell(id).getAttribute('class')) && await count() === remaining,
        `Expected a greyed appointment and a count of ${remaining}`);
    });
  }
}

if (require.main === module) runWorkflow('appointment-cancel-no-show', workflow, { openPatient: true, openMaster: false });
module.exports = { workflow };
