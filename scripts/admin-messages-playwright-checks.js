#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Clinic Messages workflow (coverage plan §3.7 admin-messages).
 *
 * User path: Schedule ▸ Administration ▸ Clinic Messages (hosted in the administration
 * iframe) ▸ Add Clinic Message ▸ Save Message; Schedule reload (the day sheet draws the
 * active messages in #clinic_messages_banner); Clinic Messages ▸ Edit ▸ Save Message with a
 * past expiry; Expire Now; Delete.
 *
 * Asserted: the browser refuses an empty message and nothing is posted; a message carrying
 * punctuation and markup is listed with its exact text and stored in SystemMessage with a
 * future expiry; the day-sheet banner shows the literal text as text and stays dismissed for
 * the session; editing the same row to a past expiry keeps its id, marks it Expired in the
 * list, and removes it from the banner on the next day-sheet load; Expire Now ends an active
 * message; Delete asks first, keeps the row when refused and removes it when accepted; last, a
 * message with a <script> literal goes the same way (no script element, no dialog, no page error).
 *
 * Fixtures: only SystemMessage rows created through the UI in this run; cleanup
 * deletes rows above the pre-run id high-water mark that carry the run marker
 * and asserts they are gone.
 *
 * SKIPs when the login's Administration menu offers no Clinic Messages (it needs _admin or
 * _admin.systemMessage).
 */
const h = require('./lib/playwright-harness');
const {openAdminPage, submitInFrame, reopenAdminPage} = require('./lib/admin-frame');
const {runWorkflow, expectValue} = require('./lib/workflow-session');

const TIMEOUT = 20000;
const ROUTE = 'ClinicMessage';

async function workflow(s) {
  const {sql, marker} = s;
  const message = `${marker} O'Neil "A&B" 100% <b>FAKE</b> done`;
  const scriptMessage = `${marker} O'Neil "A&B" 100% <script>alert('pw')</script> done`;
  const highWater = Number(sql.value('SELECT COALESCE(MAX(id),0) FROM SystemMessage'));
  const ownedPredicate = `id>${highWater} AND message LIKE ${h.sqlString(marker + '%')}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM SystemMessage WHERE ${ownedPredicate}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM SystemMessage WHERE ${ownedPredicate}`) === '0', 'Owned clinic messages were not removed');
  });
  const [today, tomorrow, yesterday] = sql.rows(
    'SELECT CURDATE(), DATE_ADD(CURDATE(), INTERVAL 1 DAY), DATE_SUB(CURDATE(), INTERVAL 1 DAY)')[0];
  h.assert(/^\d{4}-\d{2}-\d{2}$/.test(today), 'The database did not report a calendar date');
  const scheduleUrl = s.schedule.url();

  let admin;
  let frame;
  // The list of the messages: through the schedule's Administration opener, or its menu entry again.
  async function openList() {
    if (admin && !admin.isClosed() && admin !== s.schedule) {
      frame = await reopenAdminPage(admin, ROUTE);
    } else {
      ({admin, frame} = await openAdminPage(s, ROUTE, {label: 'clinic-messages', timeout: TIMEOUT,
        skipReason: 'Administration offers no Clinic Messages to this login; it needs _admin or _admin.systemMessage'}));
    }
    return frame;
  }
  const row = messageId => frame.locator('tbody tr', {has: frame.locator(`a[href$="/ClinicMessageEdit?id=${messageId}"]`)});
  async function openEditor(link) {
    await link.click();
    await frame.locator('form[action$="/ClinicMessageSave"] textarea[name="message"]').waitFor({timeout: TIMEOUT});
  }
  // One button of the pages: its POST is sent on to the list, which says what was done.
  async function press(button, operation, done, note) {
    let response;
    ({response, frame} = await submitInFrame(admin, button, `ClinicMessage${operation}`,
      {afterRoute: ROUTE, afterQuery: `done=${done}`, timeout: TIMEOUT}));
    h.assert(response.status() === 302, `${operation} was answered HTTP ${response.status()}`);
    h.assert((await frame.locator('.alert-success').innerText()).trim() === note, `The list does not say "${note}"`);
  }
  async function save(expiryDate, text) {
    const form = frame.locator('form[action$="/ClinicMessageSave"]');
    await form.locator('input[name="expiryDate"]').fill(expiryDate);
    await form.locator('input[name="expiryTime"]').fill('23:59');
    await form.locator('textarea[name="message"]').fill(text);
    await press(form.getByRole('button', {name: 'Save Message', exact: true}), 'Save', 'saved', 'Clinic message saved.');
  }
  async function assertStored(messageId, text) {
    h.assert(await frame.getByRole('cell', {name: text, exact: true}).count() === 1, 'The list does not show the exact message text once');
    h.assert(sql.value(`SELECT CONCAT(BINARY message=BINARY ${h.sqlString(text)}, '|', expiryDate>NOW(), '|', DATE(expiryDate)) FROM SystemMessage WHERE id=${messageId}`)
      === `1|1|${tomorrow}`, 'The stored message text or expiry does not match what was entered');
    h.assert(await row(messageId).getByText('Active', {exact: true}).count() === 1, 'An active message is not listed as Active');
  }
  // The day sheet draws its banner with the page, so a new load is all it needs.
  async function reloadDaySheet() {
    await s.schedule.goto(scheduleUrl);
    await s.schedule.locator('#scheduleTable').waitFor({timeout: TIMEOUT});
    return s.schedule.locator('#clinic_messages_banner .clinic-message-item', {hasText: marker});
  }
  async function assertShownAsText(text) {
    const items = await reloadDaySheet();
    const own = items.filter({hasText: text});
    h.assert(await own.count() === 1, 'The banner does not show the literal message text exactly once');
    h.assert((await own.locator('span').innerText()).trim() === `Clinic Message: ${text}`, 'The banner changed the message text');
    h.assert(await own.locator('script, img, b').count() === 0, 'The banner rendered message markup as elements');
    return own;
  }

  let id;
  await s.step('an empty message is refused by the editor without a request', async () => {
    await openList();
    await openEditor(frame.getByRole('link', {name: 'Add Clinic Message', exact: true}));
    let posts = 0;
    const listener = request => { if (request.method() === 'POST' && new URL(request.url()).pathname.includes('/ClinicMessage')) posts++; };
    s.context.on('request', listener);
    try {
      const text = frame.locator('textarea[name="message"]');
      await frame.locator('input[name="expiryDate"]').fill(tomorrow);
      await frame.getByRole('button', {name: 'Save Message', exact: true}).click();
      h.assert(await text.evaluate(field => field.validity.valueMissing && document.activeElement === field),
        'The browser did not ask for the message text');
      h.assert(posts === 0, 'A refused message was still posted');
    } finally { s.context.off('request', listener); }
    h.assert(sql.value(`SELECT COUNT(*) FROM SystemMessage WHERE ${ownedPredicate}`) === '0', 'A refused message reached the database');
  });
  await s.step('a punctuated message is listed and stored with a future expiry', async () => {
    await save(tomorrow, message);
    await expectValue(sql, `SELECT COUNT(*) FROM SystemMessage WHERE ${ownedPredicate}`, '1', 'Exactly one owned message was not stored');
    id = sql.value(`SELECT id FROM SystemMessage WHERE ${ownedPredicate}`);
    h.assert(/^[1-9]\d*$/.test(id), 'The stored message has no id');
    await assertStored(id, message);
  });
  await s.step('the day sheet shows the active message as text and keeps it dismissed for the session', async () => {
    let own = await assertShownAsText(message);
    await own.getByRole('button', {name: 'Dismiss clinic message'}).click();
    h.assert(!(await own.isVisible()), 'The dismissed message is still shown');
    own = (await reloadDaySheet()).filter({hasText: message});
    h.assert(await own.count() === 1 && !(await own.isVisible()), 'A new load of the day sheet shows the dismissed message again');
  });
  await s.step('editing the message to a past expiry keeps its id and lists it as expired', async () => {
    await openList();
    await openEditor(row(id).getByRole('link', {name: 'Edit', exact: true}));
    h.assert(await frame.locator('textarea[name="message"]').inputValue() === message, 'The editor does not hold the stored text');
    await save(yesterday, message);
    h.assert(sql.value(`SELECT COUNT(*) FROM SystemMessage WHERE ${ownedPredicate}`) === '1', 'Editing created a second message');
    h.assert(sql.value(`SELECT CONCAT(expiryDate<NOW(), '|', DATE(expiryDate), '|', BINARY message=BINARY ${h.sqlString(message)}) FROM SystemMessage WHERE id=${id}`)
      === `1|${yesterday}|1`, 'The edited expiry or text did not persist on the same row');
    h.assert(await row(id).getByText('Expired', {exact: true}).count() === 1, 'The expired message is not listed as Expired');
    h.assert(await row(id).getByRole('button', {name: 'Expire Now'}).count() === 0, 'An expired message still offers Expire Now');
  });
  await s.step('the expired message no longer appears on the day sheet', async () => {
    h.assert(await (await reloadDaySheet()).count() === 0, 'The expired message is still rendered in the banner');
  });
  await s.step('Expire Now ends an active message at once', async () => {
    await openList();
    await openEditor(row(id).getByRole('link', {name: 'Edit', exact: true}));
    await save(tomorrow, message);
    await press(row(id).getByRole('button', {name: 'Expire Now', exact: true}), 'Expire', 'expired', 'Clinic message expired.');
    h.assert(sql.value(`SELECT expiryDate<=NOW() FROM SystemMessage WHERE id=${id}`) === '1', 'Expire Now left the message active');
    h.assert(await row(id).getByText('Expired', {exact: true}).count() === 1, 'The message is not listed as Expired');
  });
  await s.step('Delete asks first, and removes the message only when it is confirmed', async () => {
    const button = () => row(id).getByRole('button', {name: 'Delete', exact: true});
    const refused = await h.withExpectedDialogs(admin, () => button().click(), {accept: false});
    h.assert(refused.length === 1, 'Delete did not ask exactly once');
    h.assert(sql.value(`SELECT COUNT(*) FROM SystemMessage WHERE id=${id}`) === '1', 'A refused Delete removed the message');
    const accepted = await h.withExpectedDialogs(admin, () => press(button(), 'Delete', 'deleted', 'Clinic message deleted.'));
    h.assert(accepted.length === 1, 'Delete did not ask exactly once');
    h.assert(sql.value(`SELECT COUNT(*) FROM SystemMessage WHERE id=${id}`) === '0', 'Delete left the message');
    h.assert(await row(id).count() === 0, 'The deleted message is still listed');
  });
  // Last: a front door with the packaged firewall refuses this text (finding 330).
  await s.step('a punctuated message with a script literal is listed and stored with a future expiry', async () => {
    await openList();
    await openEditor(frame.getByRole('link', {name: 'Add Clinic Message', exact: true}));
    await save(tomorrow, scriptMessage);
    id = sql.value(`SELECT id FROM SystemMessage WHERE ${ownedPredicate}`);
    h.assert(/^[1-9]\d*$/.test(id), 'The stored message has no id');
    await assertStored(id, scriptMessage);
  });
  await s.step('the day sheet shows the script literal as text and does not execute it', async () => {
    await assertShownAsText(scriptMessage);
  });
  if (admin && admin !== s.schedule && !admin.isClosed()) await admin.close();
}

if (require.main === module) runWorkflow('admin-messages', workflow, {openPatient: false});
module.exports = {workflow};
