#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Schedule > Report > Waiting List > row Update / Remove. Independent scenarios
// cover the manager's own actions; the older check edits/removes from Master Record.
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { prepareWaitingLists } = require('./lib/waiting-list-ui-workflow');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');

async function workflow(s) {
  const remove = process.env.WAITING_LIST_ACTION === 'remove';
  h.assert(!process.env.WAITING_LIST_ACTION || remove, 'WAITING_LIST_ACTION must be remove when set');
  const f = await prepareWaitingLists(s, { members: true });
  const current = patient => s.sql.rows(`SELECT note,DATE(onListSince),position FROM waitingList
    WHERE listID=${f.list.id} AND demographic_no=${patient} AND is_history='N'`);
  const all = () => JSON.stringify(s.sql.rows(`SELECT * FROM waitingList WHERE listID=${f.list.id} ORDER BY id`));
  const controlBefore = JSON.stringify(s.sql.rows(`SELECT * FROM waitingList WHERE listID=${f.list.id}
    AND demographic_no=${f.control} ORDER BY id`));
  if (remove) {
    await s.step('cancelling Remove on the manager leaves both patients and all history unchanged', async () => {
      const before = all();
      const dialogs = await h.withExpectedDialogs(f.manager,
        () => f.patientRow(s.patient).getByRole('link', { name: /^remove$/i }).click(), { accept: false });
      h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Remove did not request confirmation');
      h.assert(all() === before && await f.patientRow(s.patient).count() === 1, 'Cancelled removal changed the list');
    });
    await s.step('confirming Remove archives only the selected patient and refreshes the manager', async () => {
      const responsePromise = f.manager.waitForResponse(r => r.request().method() === 'GET'
        && h.pathOnly(r.url()).endsWith('/waitinglist/SetupDisplayWaitingList'));
      const dialogs = await h.withExpectedDialogs(f.manager,
        () => f.patientRow(s.patient).getByRole('link', { name: /^remove$/i }).click());
      h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Remove did not confirm');
      const response = await responsePromise;
      h.assert(response.status() === 200, 'The manager did not refresh after Remove');
      await f.manager.waitForLoadState('domcontentloaded');
      h.assert(current(s.patient).length === 0, 'The selected patient remains current');
      h.assert(s.sql.value(`SELECT COUNT(*) FROM waitingList WHERE listID=${f.list.id}
        AND demographic_no=${s.patient} AND is_history='Y'`) === '1', 'Remove lost the selected patient history');
      h.assert(await f.patientRow(s.patient).count() === 0 && await f.patientRow(f.control).count() === 1,
        'The refreshed manager shows the wrong patients');
      h.assert(JSON.stringify(s.sql.rows(`SELECT * FROM waitingList WHERE listID=${f.list.id}
        AND demographic_no=${f.control} ORDER BY id`)) === controlBefore, 'Remove changed the other patient');
    });
    return;
  }
  const originalNote = `${s.marker} original note`;
  const newNote = `${s.marker} revised O'Neil "A&B"\nsecond line`;
  async function update(note, date) {
    const row = f.patientRow(s.patient);
    if (note !== undefined) await row.locator('textarea').fill(note);
    if (date !== undefined) await row.locator('input[name$="].onListSince"]').fill(date);
    await ui.clickAndAwaitReload(f.manager, row.locator('input[name^="update_"]'),
      { timeout: 20000, label: 'waiting-list row Update' });
    await h.assertNotErrorPage(f.manager, 'waiting-list row Update');
  }
  await s.step('row Update saves note and date, preserves history and reorders only the selected patient', async () => {
    await update(newNote, '2026-01-01');
    const saved = current(s.patient).map(row => [row[0].replace(/\r\n/g, '\n'), ...row.slice(1)]);
    h.assert(JSON.stringify(saved) === JSON.stringify([[newNote, '2026-01-01', '1']]),
      `Update lost the note/date or did not reprioritize by date: ${JSON.stringify(saved)}`);
    h.assert(JSON.stringify(current(f.control)) === JSON.stringify([[`${s.marker} control note`, '2026-02-02', '2']]),
      'Update overwrote the other patient rather than only changing its position');
    h.assert(s.sql.value(`SELECT note FROM waitingList WHERE listID=${f.list.id}
      AND demographic_no=${s.patient} AND is_history='Y'`) === originalNote, 'Update did not preserve the original note as history');
    h.assert(await f.patientRow(s.patient).locator('textarea').inputValue() === newNote, 'Reload lost the multiline note');
    const rows = await f.manager.locator('textarea[name$="].note"]').evaluateAll(nodes => nodes.map(node => node.value));
    h.assert(rows[0] === newNote, 'The manager did not render the newly prioritized patient first');
  });
  await s.step('clearing a row note persists the empty value without clearing the other patient note', async () => {
    await update('', undefined);
    h.assert(JSON.stringify(current(s.patient)) === JSON.stringify([['', '2026-01-01', '1']]), 'Clearing the note did not persist');
    h.assert(await f.patientRow(s.patient).locator('textarea').inputValue() === '', 'The cleared note reappeared after reload');
    h.assert(current(f.control)[0][0] === `${s.marker} control note`, 'Clearing changed the other patient note');
    h.assert(s.sql.value(`SELECT COUNT(*) FROM waitingList WHERE listID=${f.list.id}
      AND demographic_no=${s.patient} AND is_history='Y'`) === '2', 'Clearing lost earlier history');
  });
  await s.step('Update without an edit only recomputes positions and adds no history version', async () => {
    const before = all();
    await update(undefined, undefined);
    h.assert(all() === before, 'An unedited Update rewrote patient data or created a version');
  });

  // #6141: the note box holds what waitingList.note holds (255), counted as the server counts it:
  // code points, each line break as the CR LF the browser submits. A longer note used to be cut at the
  // column while the page reported success.
  const LIMIT = 255;
  const storedLength = () => s.sql.value(`SELECT CHAR_LENGTH(note) FROM waitingList WHERE listID=${f.list.id}
    AND demographic_no=${s.patient} AND is_history='N'`);
  await s.step(`a note of ${LIMIT} characters as submitted (a line break counts as CR LF) is saved whole`, async () => {
    await update('N'.repeat(100) + '\n' + 'N'.repeat(LIMIT - 102), undefined);
    h.assert(storedLength() === String(LIMIT), `The note at the limit was stored with ${storedLength()} characters, not ${LIMIT}`);
  });
  await s.step('a note one character longer is stopped in the browser with the limit message, and nothing is sent', async () => {
    const before = all();
    const box = f.patientRow(s.patient).locator('textarea');
    await box.fill('N'.repeat(100) + '\n' + 'N'.repeat(LIMIT - 101));
    await box.blur();
    let sent = 0;
    const watch = request => {
      if (request.method() === 'POST' && h.pathOnly(request.url()).endsWith('/waitinglist/SetupDisplayWaitingList')) sent++;
    };
    f.manager.on('request', watch);
    try {
      await f.patientRow(s.patient).locator('input[name^="update_"]').click();
      await f.manager.waitForTimeout(1500);
    } finally {
      f.manager.off('request', watch);
    }
    h.assert(sent === 0, 'An over-long note was sent to the server');
    h.assert(await box.evaluate(el => el.validationMessage) === `Maximum ${LIMIT} characters.`, 'The note box does not say its limit');
    h.assert(all() === before, 'A stopped update changed the list');
  });
  await s.step('a crafted over-long note past the browser is refused with 400, shown above the list and by its note box, and changes no row', async () => {
    const before = all();
    const mark = failureMark(s.recorder);
    const draft = '\n' + 'C'.repeat(LIMIT - 1);
    const submittedDate = '2026-01-02';
    // As a hand-made request would: the page's own row selection, then a submit that skips its checks.
    const [response] = await Promise.all([
      f.manager.waitForResponse(r => r.request().method() === 'POST'
        && h.pathOnly(r.url()).endsWith('/waitinglist/SetupDisplayWaitingList'), { timeout: 20000 }),
      f.patientRow(s.patient).locator('textarea').evaluate((box, { list, value, date }) => {
        box.value = value;
        box.closest('tr').querySelector('input[name$="].onListSince"]').value = date;
        setParameters(box);
        box.form.waitingListId.value = list;
        box.form.update.value = 'Y';
        HTMLFormElement.prototype.submit.call(box.form);
      }, { list: String(f.list.id), value: draft, date: submittedDate }),
    ]);
    await f.manager.waitForLoadState('domcontentloaded');
    h.assert(response.status() === 400, `A crafted over-long note was answered ${response.status()}, not 400`);
    h.assert((await f.manager.locator('[data-carlos-waiting-list-note-error]').innerText())
      .includes(`Waiting list note exceeds maximum length of ${LIMIT} characters.`), 'The page does not say why the note was refused');
    // The same message sits by that row's note box, which points at it.
    const rowMessage = f.patientRow(s.patient).locator('[data-carlos-waiting-list-note-row-error]');
    h.assert((await rowMessage.innerText()).includes(`Waiting list note exceeds maximum length of ${LIMIT} characters.`),
      'The refused row does not show why its note was refused');
    h.assert(await f.patientRow(s.patient).locator('textarea').getAttribute('aria-describedby') === await rowMessage.getAttribute('id'),
      'The refused note box does not point at its message');
    h.assert(await f.manager.locator('[data-carlos-waiting-list-note-row-error]').count() === 1, 'A row other than the refused one shows the message');
    h.assert(await f.patientRow(s.patient).locator('textarea').inputValue() === draft,
      'The refused note lost its leading newline or another character');
    h.assert(await f.patientRow(s.patient).locator('input[name$="].onListSince"]').inputValue() === submittedDate,
      'The refused row lost its edited date');
    h.assert(all() === before, 'A refused note changed the list');
    // The refusal is this step's expected result, not a page defect. The browser logs the refused load after the
    // page has loaded, so give it a moment before claiming the 400 and its console line.
    await f.manager.waitForTimeout(1000);
    consumeExpectedFailure(s.recorder, mark, { status: 400, path: /\/waitinglist\/SetupDisplayWaitingList$/ });
    const corrected = draft.slice(0, -1);
    await update(corrected, undefined);
    const [saved] = current(s.patient);
    h.assert(saved[0].replace(/\r\n/g, '\n') === corrected && saved[1] === submittedDate,
      'Resubmitting the corrected note did not retain its leading newline or the originally edited date');
  });

  // #6959: a row Update also needs write access to that patient's own record, so a lock an administrator
  // places while the manager is open (Assign Role/Rights writes |o| on _demographic$N and _eChart$N, here
  // keyed to this login's provider number) refuses the edit instead of saving it. Owned lock rows only.
  const lockNames = [`_demographic$${s.patient}`, `_eChart$${s.patient}`];
  const lockKey = `roleUserGroup=${h.sqlString(s.provider)}
    AND objectName IN (${lockNames.map(name => h.sqlString(name)).join(',')})`;
  let locked = false;
  const unlock = () => {
    if (!locked) return;
    s.sql.execute(`DELETE FROM secObjPrivilege WHERE ${lockKey} AND privilege='|o|'
      AND provider_no=${h.sqlString(s.provider)}`);
    h.assert(s.sql.value(`SELECT COUNT(*) FROM secObjPrivilege WHERE ${lockKey}`) === '0', 'The patient lock rows remain');
    locked = false;
  };
  s.cleanup(unlock);
  const reopen = async () => {
    const response = await h.gotoApp(f.manager, s.config.baseUrl,
      `/waitinglist/SetupDisplayWaitingList?waitingListId=${encodeURIComponent(f.list.id)}`);
    h.assert(response && response.status() === 200, 'The waiting-list manager did not reopen');
    await h.assertNotErrorPage(f.manager, 'waiting-list manager');
  };
  const lockedNote = `${s.marker} edit while locked`;
  await s.step('a row Update for a patient the login has been locked out of is refused with 403 and changes no row', async () => {
    h.assert(s.sql.value(`SELECT COUNT(*) FROM secObjPrivilege WHERE ${lockKey}`) === '0',
      'The login already holds a lock on the fixture patient');
    const before = all();
    for (const name of lockNames) {
      s.sql.execute(`INSERT INTO secObjPrivilege (roleUserGroup,objectName,privilege,priority,provider_no)
        VALUES (${h.sqlString(s.provider)},${h.sqlString(name)},'|o|',0,${h.sqlString(s.provider)})`);
      locked = true;
    }
    const mark = failureMark(s.recorder);
    const row = f.patientRow(s.patient);
    await row.locator('textarea').fill(lockedNote);
    const [response] = await Promise.all([
      f.manager.waitForResponse(r => r.request().method() === 'POST'
        && h.pathOnly(r.url()).endsWith('/waitinglist/SetupDisplayWaitingList'), { timeout: 20000 }),
      row.locator('input[name^="update_"]').click(),
    ]);
    await f.manager.waitForLoadState('domcontentloaded');
    h.assert(response.status() === 403, `An update for a locked patient was answered ${response.status()}, not 403`);
    h.assert(all() === before, 'An update for a locked patient changed the list');
    await f.manager.waitForTimeout(1000);
    consumeExpectedFailure(s.recorder, mark, { status: 403, path: /\/waitinglist\/SetupDisplayWaitingList$/ });
  });
  await s.step('while the lock holds, the reopened manager lists the control patient but not the locked one', async () => {
    await reopen();
    h.assert(await f.patientRow(f.control).count() === 1, 'The reopened manager lost the control patient');
    h.assert(await f.patientRow(s.patient).count() === 0, 'The reopened manager still shows the locked patient');
  });
  await s.step('once the lock is lifted, the same edit saves, so the refusal came from the lock', async () => {
    unlock();
    await reopen();
    await update(lockedNote, undefined);
    h.assert(current(s.patient)[0][0] === lockedNote, 'The edit did not save after the lock was lifted');
    h.assert(current(f.control)[0][0] === `${s.marker} control note`, 'The edit changed the control patient');
  });
}
if (require.main === module) runWorkflow(process.env.WAITING_LIST_ACTION === 'remove' ? 'waiting-list-manager-remove' : 'waiting-list-row-edit',
  workflow, { openPatient: true, openMaster: false });
module.exports = { workflow };
