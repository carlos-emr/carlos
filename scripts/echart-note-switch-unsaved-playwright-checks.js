#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * echart-note-switch-unsaved — issue #6916: Edit on another chart note while the open note has
 * unsaved text.
 *
 * WHY THIS CHECK EXISTS. A clinician typing a note who clicks Edit on an earlier note is asked
 * whether to save the open one. Saying OK saved it and then asked "You have started to edit this
 * note in another window. Do you wish to continue?", although nothing else had the note open: the
 * first pass of the click had already taken the note's lock for this window, and the pass that
 * runs after the save asked the server again and found it. Answering OK then threw a TypeError
 * (the saved note's editor was gone), so the selected note never opened. The pass after the save
 * now goes straight on; the server's lock rules are unchanged (docs/chart-note-locks.md).
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ E-Chart ▸ type a note ▸ Save ▸ New Note ▸ type ▸
 * Edit on the saved note ▸ OK ▸ type ▸ Edit on the other note ▸ OK; then New Note ▸ type ▸ Edit ▸
 * Cancel; then Edit on a note open in another window ▸ OK ▸ OK; then Edit ▸ Cancel ▸ Edit ▸ OK
 * with the release of the first Edit's lock delayed.
 *
 * Asserted, on an owned FAKE patient:
 *   1. With unsaved text in a NEW note, Edit on a saved note asks exactly one question (save the
 *      open note?). OK saves the new note (one ajaxsave, its text stored) and opens the saved note
 *      for editing with its stored text. No "another window" question, no page error. The opened
 *      note's lock belongs to this provider, and no other lock of this patient remains.
 *   2. The same from an EXISTING note with unsaved text: one question, the open note is stored as
 *      a new revision holding the added text, and the other note opens for editing.
 *   3. Cancel keeps the open note and its text, opens nothing, and leaves the note that was
 *      clicked unlocked.
 *   4. Edit on a note this provider has open in another window (its lock planted under another
 *      session id), with unsaved text in the open note: the "another window" question, then the
 *      save question. OK to both saves the open note (HTTP 200, its text stored) before any lock
 *      is released or moved, then moves the other window's lock to this window and opens the note.
 *      Before this, the open note's lock was released first and its save was refused (409).
 *   5. Edit on another note, with unsaved text in the open note, when the clicked note's lock is
 *      handed to another provider while the open note is being saved (as an idle lock is, to
 *      whoever asks for that note): the open note is saved, the page asks the server whether
 *      this window still holds the clicked note's lock (renewNoteLock, answered 200: no), and
 *      tells the user "This note is being edited by another user" instead of opening an editor
 *      that could not save. The other provider keeps the lock and this provider holds none.
 *   6. A release of a note's lock (Cancel on a switch) held on its way to the server for longer
 *      than the ten seconds an Edit of that note waits for it: the Edit goes on after the wait and,
 *      the server still having the lock as this login's, asks the "another window" question, then
 *      the save question; it saves the open note and opens the note on that lock.
 *      A Save pressed while that release is still on its way waits. When the release then arrives
 *      and removes the lock, the page takes it again (isNoteEdited), and only then sends the save,
 *      which is accepted.
 *
 * Fixtures: the owned synthetic patient from lib/workflow-session.js, and one planted note lock
 * standing for the provider's other window (removed with the patient's locks). Its notes and their
 * link/ext/issue rows, drafts, note locks and eChart row are removed by patient id in cleanup,
 * which asserts none remain.
 *
 * Expected: PASS. Without the fix step 1 fails: a second "another window" dialog appears and the
 * page throws a TypeError. Without the later fix step 4 fails: the open note's save answers 409.
 * Without the lease check step 5 fails: the clicked note opens for editing under another
 * provider's lock. Without the lock taken again after a late release, step 6 fails: no lock
 * remains and the save is refused (409). Without the save waiting for that, it fails too: the
 * save is sent while the release is held.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const TIMEOUT = 30000;
const UNSAVED = /^Your current note has not been saved\./;
const ANOTHER_WINDOW = /^You have started to edit this note in another window\.\nDo you wish to continue\?$/;
const EDITOR = '#encMainDiv textarea[name="caseNote_note"]';

const isEntry = method => r => r.request().method() === 'POST' && /\/CaseManagementEntry(\?|$)/.test(r.url())
  && new URLSearchParams(r.request().postData() || '').get('method') === method;

async function waitVisible(locator, label, timeout = TIMEOUT) {
  try {
    await locator.waitFor({ state: 'visible', timeout });
  } catch (error) {
    throw new Error(`${label}: ${error.message}`, { cause: error });
  }
}

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  const q = h.sqlString;
  const tag = marker.slice(-10);
  const textA = `${tag} switch note A: FAKE review, plan unchanged.`;
  const textB = `${tag} switch note B: FAKE follow-up in two weeks.`;
  const addedA = `${tag} switch note A addendum: FAKE result reviewed.`;
  const textC = `${tag} switch note C: FAKE text kept on Cancel.`;
  const notes = `SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM casemgmt_issue_notes WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note_ext WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note_link WHERE note_id IN (${notes});
      DELETE FROM casemgmt_note WHERE demographic_no=${patient};
      DELETE FROM casemgmt_tmpsave WHERE demographic_no=${patient};
      DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient};
      DELETE FROM eChart WHERE demographicNo=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient})`) === '0',
    'The owned notes and note locks were not removed');
  });

  /** The latest stored revision of the note holding `text`, or '' when none does. */
  const latestHolding = text => sql.value(`SELECT COALESCE(MAX(note_id), '') FROM casemgmt_note
    WHERE demographic_no=${patient} AND LOCATE(${q(text)}, note) > 0`);
  /** "<note>:<provider>" for every lock of this patient, in note order. */
  const locks = () => sql.value(`SELECT COALESCE(GROUP_CONCAT(CONCAT(note_id, ':', provider_no) ORDER BY note_id), '')
    FROM casemgmt_note_lock WHERE demographic_no=${patient}`);

  const chart = await s.chart();
  const editor = chart.locator(EDITOR);
  const waitIssues = () => chart.waitForFunction(() => typeof issueUpdatesPending === 'undefined'
    || issueUpdatesPending === 0, null, { timeout: TIMEOUT });

  /**
   * The response to the next CaseManagementEntry POST of `method`. Start it before the click that
   * sends the request: a waiter sees only responses that arrive after it starts, and the save a
   * dialog answer sends can finish before the click returns. The no-op catch keeps a step that fails
   * earlier from leaving the waiter's own timeout unhandled.
   */
  const nextEntry = method => {
    const response = chart.waitForResponse(isEntry(method), { timeout: TIMEOUT });
    response.catch(() => {});
    return response;
  };

  /** Clicks Edit on `noteId` with the given answer to every dialog; returns the dialogs seen. */
  async function editWithAnswer(noteId, accept, afterClick) {
    return h.withExpectedDialogs(chart, async () => {
      await chart.locator(`#edit${noteId}`).click({ timeout: TIMEOUT });
      await afterClick();
    }, { accept });
  }

  let noteA;
  let noteB;
  await s.step('fixtures: note A saved, then a new note B with unsaved text', async () => {
    await waitVisible(editor.first(), 'open note editor');
    await editor.click();
    await editor.fill(textA);
    const [saved] = await Promise.all([chart.waitForResponse(isEntry('save'), { timeout: TIMEOUT }),
      chart.locator('#saveImg').first().click()]);
    h.assert(saved.status() === 200, `Saving note A answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(textA)}, note) > 0`, '1', 'Note A was not stored');
    noteA = latestHolding(textA);
    await chart.waitForFunction(id => {
      const field = document.querySelector('input[name="noteId"]');
      return field && field.value === id;
    }, noteA, { timeout: TIMEOUT });
    await waitIssues();
    // Nothing is unsaved, so New Note closes note A without a question.
    await chart.locator('#newNoteImg').click({ timeout: TIMEOUT });
    await waitVisible(chart.locator(`#edit${noteA}`), 'note A Edit link after New Note');
    await waitVisible(editor.first(), 'new note editor');
    await waitIssues();
    await editor.click();
    await editor.fill(textB);
  });

  await s.step('Edit on note A with unsaved text in a new note: one question, the new note is saved, A opens', async () => {
    let saved;
    const saving = nextEntry('ajaxsave');
    const dialogs = await editWithAnswer(noteA, true, async () => {
      saved = await saving;
      await waitVisible(chart.locator(`#n${noteA} textarea[name="caseNote_note"]`), 'note A editor');
      await waitIssues();
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && UNSAVED.test(dialogs[0].text),
      `Expected one save question, saw: ${JSON.stringify(dialogs.map(d => d.text))}`);
    h.assert(saved.status() === 200, `Saving the new note answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(textB)}, note) > 0`, '1', 'The new note was not stored');
    noteB = latestHolding(textB);
    const opened = chart.locator(`#n${noteA} textarea[name="caseNote_note"]`);
    h.assert((await opened.inputValue()).startsWith(textA), 'Note A did not open with its stored text');
    h.assert(await editor.count() === 1, `Expected one open note editor, found ${await editor.count()}`);
    await expectValue(sql, `SELECT COALESCE(GROUP_CONCAT(CONCAT(note_id, ':', provider_no) ORDER BY note_id), '')
      FROM casemgmt_note_lock WHERE demographic_no=${patient}`, `${noteA}:${provider}`,
    'Note A is not locked to this provider alone');
  });

  await s.step('Edit on note B with unsaved text in note A: one question, A gets a new revision, B opens', async () => {
    const opened = chart.locator(`#n${noteA} textarea[name="caseNote_note"]`);
    const loaded = await opened.inputValue();
    await opened.click();
    await opened.fill(`${loaded.trimEnd()}\n${addedA}`);
    await waitVisible(chart.locator(`#edit${noteB}`), 'note B Edit link');
    let saved;
    const saving = nextEntry('ajaxsave');
    const dialogs = await editWithAnswer(noteB, true, async () => {
      saved = await saving;
      await waitVisible(chart.locator(`#n${noteB} textarea[name="caseNote_note"]`), 'note B editor');
      await waitIssues();
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && UNSAVED.test(dialogs[0].text),
      `Expected one save question, saw: ${JSON.stringify(dialogs.map(d => d.text))}`);
    h.assert(saved.status() === 200, `Saving note A answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(addedA)}, note) > 0 AND LOCATE(${q(textA)}, note) > 0`, '1',
    'Note A was not stored as a new revision holding the added text');
    const editedB = chart.locator(`#n${noteB} textarea[name="caseNote_note"]`);
    h.assert((await editedB.inputValue()).startsWith(textB), 'Note B did not open with its stored text');
    await expectValue(sql, `SELECT COALESCE(GROUP_CONCAT(CONCAT(note_id, ':', provider_no) ORDER BY note_id), '')
      FROM casemgmt_note_lock WHERE demographic_no=${patient}`, `${noteB}:${provider}`,
    'Note B is not locked to this provider alone');
  });

  await s.step('Cancel keeps the open note and its text and leaves the clicked note unlocked', async () => {
    const latestA = latestHolding(addedA);
    const openB = chart.locator(`#n${noteB} textarea[name="caseNote_note"]`);
    const loaded = await openB.inputValue();
    await openB.click();
    await openB.fill(`${loaded.trimEnd()}\n${textC}`);
    await waitVisible(chart.locator(`#edit${latestA}`), 'note A Edit link');
    const before = sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}`);
    // The lock taken for note A is given back by a release POST.
    const releasing = nextEntry('releaseNoteLock');
    const dialogs = await editWithAnswer(latestA, false, async () => {
      await releasing;
    });
    h.assert(dialogs.length === 1 && UNSAVED.test(dialogs[0].text),
      `Expected one save question, saw: ${JSON.stringify(dialogs.map(d => d.text))}`);
    h.assert((await openB.inputValue()).endsWith(textC), 'Cancel lost the text typed in the open note');
    h.assert(await chart.locator(`#n${latestA} textarea[name="caseNote_note"]`).count() === 0,
      'Cancel still opened the clicked note');
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}`) === before,
      'Cancel saved a note');
    await expectValue(sql, `SELECT COALESCE(GROUP_CONCAT(CONCAT(note_id, ':', provider_no) ORDER BY note_id), '')
      FROM casemgmt_note_lock WHERE demographic_no=${patient}`, `${noteB}:${provider}`,
    'The clicked note stayed locked after Cancel, or the open note lost its lock');
    h.assert(locks() === `${noteB}:${provider}`, 'Unexpected note locks after Cancel');
  });

  await s.step('Edit on a note this provider has open in another window, with unsaved text here: the open note is saved, then the lock moves here', async () => {
    const latestA = latestHolding(addedA);
    const openB = chart.locator(`#n${noteB} textarea[name="caseNote_note"]`);
    h.assert((await openB.inputValue()).endsWith(textC), 'Note B no longer holds the text typed before Cancel');
    // The provider's other window: a live lock on note A in another session of this provider. Its time is
    // copied from note B's lock, which the application has just renewed, so the lease reads it as live
    // whatever the database's clock or zone.
    const otherWindow = `FAKE-other-window-${tag}`;
    const planted = sql.value(`INSERT INTO casemgmt_note_lock (session_id, ip_address, provider_no, note_id, demographic_no, lock_acquired)
      SELECT ${q(otherWindow)}, '192.0.2.1', provider_no, ${latestA}, demographic_no, lock_acquired
      FROM casemgmt_note_lock WHERE demographic_no=${patient} AND note_id=${noteB} AND provider_no=${q(provider)};
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(planted || ''), 'The other window\'s lock on note A was not planted');
    // The order the page sends its lock and save requests in: the open note must be saved while it still
    // holds its lock, and the other window's lock moved only after that.
    const sent = [];
    const onRequest = request => {
      if (request.method() === 'POST' && /\/CaseManagementEntry(\?|$)/.test(request.url())) {
        const params = new URLSearchParams(request.postData() || '');
        sent.push(`${params.get('method')}:${params.get('noteId') || ''}`);
      }
    };
    chart.on('request', onRequest);
    const saving = nextEntry('ajaxsave');
    const moving = nextEntry('updateNoteLock');
    let dialogs;
    let saved;
    try {
      dialogs = await editWithAnswer(latestA, true, async () => {
        saved = await saving;
        await moving;
        await waitVisible(chart.locator(`#n${latestA} textarea[name="caseNote_note"]`), 'note A editor');
        await waitIssues();
      });
    } finally {
      chart.off('request', onRequest);
    }
    h.assert(dialogs.length === 2 && dialogs.every(d => d.type === 'confirm')
      && ANOTHER_WINDOW.test(dialogs[0].text) && UNSAVED.test(dialogs[1].text),
    `Expected the "another window" question, then the save question; saw: ${JSON.stringify(dialogs.map(d => d.text))}`);
    h.assert(saved.status() === 200, `Saving note B answered HTTP ${saved.status()}: it lost its lock before its save`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(textC)}, note) > 0`, '1', 'Note B was not stored with the text typed in it');
    const saveAt = sent.findIndex(entry => entry.startsWith('ajaxsave:'));
    const moveAt = sent.indexOf(`updateNoteLock:${latestA}`);
    h.assert(saveAt >= 0 && moveAt > saveAt, `The lock was moved before the open note was saved: ${JSON.stringify(sent)}`);
    h.assert(!sent.slice(0, saveAt).some(entry => entry.startsWith('releaseNoteLock:')),
      `A lock was released before the open note was saved: ${JSON.stringify(sent)}`);
    h.assert((await chart.locator(`#n${latestA} textarea[name="caseNote_note"]`).inputValue()).startsWith(textA),
      'Note A did not open with its stored text');
    // The other window's row, moved to this window; note B's lock released when it was closed.
    await expectValue(sql, `SELECT CONCAT(COUNT(*), ':', COALESCE(SUM(id=${planted} AND session_id<>${q(otherWindow)}), 0))
      FROM casemgmt_note_lock WHERE demographic_no=${patient}`, '1:1',
    'Note A\'s lock was not moved to this window, or another lock remains');
    h.assert(locks() === `${latestA}:${provider}`, 'Unexpected note locks after continuing in this window');
  });

  await s.step('Edit on a note whose lock goes to another provider while the open note is saved: the user is told, no editor opens', async () => {
    const latestA = latestHolding(addedA);
    const latestB = latestHolding(textC);
    const textD = `${tag} switch note A second addendum: FAKE plan confirmed.`;
    const openA = chart.locator(`#n${latestA} textarea[name="caseNote_note"]`);
    const loaded = await openA.inputValue();
    await openA.click();
    await openA.fill(`${loaded.trimEnd()}\n${textD}`);
    await waitVisible(chart.locator(`#edit${latestB}`), 'note B Edit link');
    // Another provider, as the lease hands an idle lock to whoever asks for the note. The click takes
    // note B's lock for this window first; it is handed on while the open note's save is on its way.
    const otherProvider = provider === '999990' ? '999991' : '999990';
    let handedOn = false;
    const handOn = async route => {
      const params = new URLSearchParams(route.request().postData() || '');
      if (!handedOn && route.request().method() === 'POST' && params.get('method') === 'ajaxsave') {
        handedOn = true;
        sql.execute(`UPDATE casemgmt_note_lock SET provider_no=${q(otherProvider)},
          session_id=${q(`FAKE-other-provider-${tag}`)}, ip_address='192.0.2.2'
          WHERE demographic_no=${patient} AND note_id=${latestB}`);
      }
      await route.continue();
    };
    const entryRoute = /\/CaseManagementEntry(\?|$)/;
    await chart.route(entryRoute, handOn);
    const saving = nextEntry('ajaxsave');
    const confirming = nextEntry('renewNoteLock');
    const alerted = chart.waitForEvent('dialog', { predicate: d => d.type() === 'alert', timeout: TIMEOUT });
    alerted.catch(() => {});
    let dialogs;
    let saved;
    let confirmed;
    try {
      dialogs = await editWithAnswer(latestB, true, async () => {
        saved = await saving;
        confirmed = await confirming;
        await alerted;
      });
    } finally {
      await chart.unroute(entryRoute, handOn);
    }
    h.assert(handedOn, 'The open note\'s save was not sent');
    h.assert(dialogs.length === 2 && dialogs[0].type === 'confirm' && UNSAVED.test(dialogs[0].text)
      && dialogs[1].type === 'alert' && dialogs[1].text === 'This note is being edited by another user.  Try again later',
    `Expected the save question, then the other-user notice; saw: ${JSON.stringify(dialogs.map(d => d.text))}`);
    h.assert(saved.status() === 200, `Saving note A answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(textD)}, note) > 0`, '1', 'Note A was not stored with the text typed in it');
    h.assert(confirmed.status() === 200, `The lease check answered HTTP ${confirmed.status()}, not 200 (not held)`);
    h.assert(await chart.locator(`#n${latestB} textarea[name="caseNote_note"]`).count() === 0,
      'Note B opened for editing under another provider\'s lock');
    h.assert(await editor.count() === 0, `Expected no open note editor, found ${await editor.count()}`);
    h.assert(locks() === `${latestB}:${otherProvider}`,
      `The other provider should hold note B's lock and this provider none; locks: ${locks()}`);
  });

  await s.step('A release answered after an Edit stopped waiting for it: the editor that Edit opened waits to save, gets its lock back and saves', async () => {
    const latestA = latestHolding(addedA);
    const latestB = latestHolding(textC);
    const textE = `${tag} switch note A third addendum: FAKE text kept on Cancel.`;
    const textF = `${tag} switch note B addendum: FAKE saved after a late release.`;
    // The other provider is done with note B.
    sql.execute(`DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient} AND provider_no<>${q(provider)}`);
    const opening = await editWithAnswer(latestA, true, async () => {
      await waitVisible(chart.locator(`#n${latestA} textarea[name="caseNote_note"]`), 'note A editor');
      await waitIssues();
    });
    h.assert(opening.length === 0, `Opening note A asked: ${JSON.stringify(opening.map(d => d.text))}`);
    const openA = chart.locator(`#n${latestA} textarea[name="caseNote_note"]`);
    await openA.click();
    await openA.fill(`${(await openA.inputValue()).trimEnd()}\n${textE}`);
    await waitVisible(chart.locator(`#edit${latestB}`), 'note B Edit link');

    // Cancel gives back the lock the click took on note B. Its release is held on its way to the server for
    // longer than the ten seconds an Edit of note B waits for it.
    let holding;
    const held = new Promise(resolve => { holding = resolve; });
    let letGo;
    const gate = new Promise(resolve => { letGo = resolve; });
    const hold = async route => {
      const params = new URLSearchParams(route.request().postData() || '');
      if (holding && route.request().method() === 'POST' && params.get('method') === 'releaseNoteLock'
        && params.get('noteId') === String(latestB)) {
        holding();
        holding = null;
        await gate;
      }
      await route.continue();
    };
    const entryRoute = /\/CaseManagementEntry(\?|$)/;
    await chart.route(entryRoute, hold);
    // The CaseManagementEntry methods sent from when note B's editor has opened, in order.
    const sent = [];
    const onRequest = request => {
      if (request.method() === 'POST' && entryRoute.test(request.url())) {
        sent.push(new URLSearchParams(request.postData() || '').get('method'));
      }
    };
    let waited;
    let saved;
    let retaken;
    let stored;
    try {
      const cancelled = await editWithAnswer(latestB, false, async () => { await held; });
      h.assert(cancelled.length === 1 && UNSAVED.test(cancelled[0].text),
        `Expected one save question, saw: ${JSON.stringify(cancelled.map(d => d.text))}`);

      // Edit on note B again: it waits for the release and gives up after ten seconds. The server still has
      // note B's lock as this login's, which it cannot tell from another window's, so the Edit asks the
      // "another window" question (as OSCAR 19 does), then the save question; it saves note A and opens
      // note B on that lock.
      const saving = nextEntry('ajaxsave');
      const started = Date.now();
      const dialogs = await editWithAnswer(latestB, true, async () => {
        saved = await saving;
        await waitVisible(chart.locator(`#n${latestB} textarea[name="caseNote_note"]`), 'note B editor');
        await waitIssues();
      });
      waited = Date.now() - started;
      h.assert(dialogs.length === 2 && ANOTHER_WINDOW.test(dialogs[0].text) && UNSAVED.test(dialogs[1].text),
        `Expected the "another window" question, then the save question; saw: ${JSON.stringify(dialogs.map(d => d.text))}`);
      h.assert(locks() === `${latestB}:${provider}`, `Note B's editor opened without its lock; locks: ${locks()}`);

      // Typed and saved while the release is still on its way: the save waits, as the release may yet remove
      // the lock this editor uses. It shows as saving, and nothing is sent.
      const openB = chart.locator(`#n${latestB} textarea[name="caseNote_note"]`);
      await openB.click();
      await openB.fill(`${(await openB.inputValue()).trimEnd()}\n${textF}`);
      chart.on('request', onRequest);
      await chart.locator('#saveImg').first().click();
      await chart.waitForTimeout(2000);
      h.assert(!sent.includes('save'), `Note B's save was sent while the late release could still remove its lock: ${sent}`);

      // The release now reaches the server and removes the lock; the page takes it again for the open editor,
      // and only then sends the save.
      const releasing = chart.waitForResponse(r => isEntry('releaseNoteLock')(r)
        && new URLSearchParams(r.request().postData() || '').get('noteId') === String(latestB), { timeout: TIMEOUT });
      releasing.catch(() => {});
      const retaking = nextEntry('isNoteEdited');
      const storing = nextEntry('save');
      letGo();
      await releasing;
      retaken = await retaking;
      stored = await storing;
    } finally {
      letGo();
      chart.off('request', onRequest);
      await chart.unroute(entryRoute, hold);
    }
    h.assert(waited >= 9000, `The Edit did not wait for the release (${waited} ms)`);
    h.assert(saved.status() === 200, `Saving note A answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(textE)}, note) > 0`, '1', 'Note A was not stored with the text typed in it');
    h.assert(retaken.status() === 200, `Taking the lock again answered HTTP ${retaken.status()}`);
    h.assert(sent.indexOf('isNoteEdited') >= 0 && sent.indexOf('isNoteEdited') < sent.indexOf('save'),
      `Note B's save was not sent after its lock was taken again: ${sent}`);
    // Accepted only on a lock this session holds.
    h.assert(stored.status() === 200, `Saving note B answered HTTP ${stored.status()}: it lost its lock`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}
      AND LOCATE(${q(textF)}, note) > 0`, '1', 'Note B was not stored with the text typed after the late release');
  });
}

if (require.main === module) runWorkflow('echart-note-switch-unsaved', workflow, { openPatient: true });
module.exports = { workflow };
