/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * The date, encounter type and issues of a note that is opened come with an answer of their own. While that answer is
 * missing, and when it never comes, the text typed in the note is still kept as a draft, and the user is told that the
 * fields are missing. Runs the production page and scripts in a browser against a stand-in server.
 */
const {after, before, describe, test} = require('node:test');
const assert = require('node:assert/strict');
const {launchTestChromium} = require('./lib/test-chromium');
const {openChart, chartNotesPanel, firstNotes, noteIssues, messages} = require('./lib/echart-notes-page');
const { noteOperation } = require('./lib/chart-note-addresses');

const NOT_LOADED = messages['encounter.noteFieldsLoadError.msg'];
const LATER = '25-Dec-2026 10:15';
let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/**
 * Opens a chart on the editor of note `before` and then a new note, or the saved note 501 when `saved` is set. `fields`
 * answers each request for the opened note's fields, the last one for all further ones.
 *
 * The stand-in server refuses drafts as CaseManagementEntryController does. The request for a note's fields also opens the
 * note on the server and takes the lock of a new one; until that request is handled (`open`), a draft of the note is
 * refused, as a lost lock when a new note was open before and without that word otherwise.
 */
async function openNote(fields, {before: openedOn = '0', saved = false} = {}) {
  const server = {note: openedOn, locks: new Set([openedOn]), drafts: [], refused: [], lastDraft: 41};
  const notes = (params, query, path) => {
    if (path === '/CaseManagementViewNote') {
      return {body: JSON.stringify({noteId: '501', patient: '1001', text: 'FAKE older note'})};
    }
    return {body: firstNotes({id: openedOn}).replace('<div id="txt501">', `<input type="hidden" id="signed501" value="false">
      <input type="hidden" id="full501" value="true"><input type="hidden" id="editWarn501" value="false">
      <input type="hidden" id="bgColour501" value="color:#000000;background-color:#CCCCFF;">
      <a id="edit501" href="#" data-note-action="edit">Edit</a><div class="sig" id="sig501"></div><div id="txt501">`)};
  };
  const opened = await openChart(browser, {
    notes,
    entry: async (params, query, path) => {
      switch (noteOperation(path)) {
        case 'releaseNoteLock':
          server.locks.delete(params.get('noteId'));
          return {body: ''};
        case 'takeNoteLock':
          server.locks.add(params.get('noteId'));
          return {contentType: 'application/json', body: '{"isNoteEdited":"unlocked"}'};
        case 'saveDraft': {
          const note = params.get('note_id');
          if (server.note === note && server.locks.has(note)) {
            server.drafts.push(params);
            return {body: '', headers: {'X-Carlos-Encounter-Draft-Id': String(++server.lastDraft)}};
          }
          server.refused.push(params);
          return {status: 409, body: '', headers: server.note === note ? {'X-Carlos-Note-Lock-Lost': 'true'} : {}};
        }
        case 'edit': {
          const answer = fields.length > 1 ? fields.shift() : fields[0];
          return typeof answer !== 'function' ? answer : answer(params, () => {
            server.note = params.get('noteId');
            server.locks.add(server.note);
          });
        }
        default:
          return {body: params.get('ajaxview') ? chartNotesPanel() : ''};
      }
    },
  });
  Object.assign(opened, {drafts: server.drafts, refused: server.refused});
  opened.sent = operation => opened.requests.filter(({path}) => noteOperation(path) === operation).map(({params}) => params);
  opened.until = async condition => {
    const end = Date.now() + 20000;
    while (!condition()) {
      if (Date.now() > end) throw new Error(`timed out waiting for ${condition}`);
      await opened.page.waitForTimeout(20);
    }
  };
  opened.save = () => opened.page.locator('#saveImg').click();
  await opened.page.locator(`#caseNote_note${openedOn}`).waitFor();
  await opened.page.locator(saved ? '#edit501' : '#newNoteImg').click();
  opened.editor = opened.page.locator(saved ? '#caseNote_note501' : '#caseNote_note01');
  await opened.editor.waitFor();
  return opened;
}

/** An answer with the fields; the server has opened the note. */
const loaded = (params, open) => {
  open();
  return {body: noteIssues(params.get('newNoteIdx') || params.get('noteId')).replace('15-Jul-2026 9:30', LATER)};
};
const stored = opened => opened.drafts.map(params => params.get('note'));

// Side by side, because every case waits for the draft timer.
describe('a note whose fields come late or not at all', {concurrency: 4}, () => {
  for (const [what, answer, options] of [
    ['a new note fails on the server', {status: 500, body: 'FAKE error'}],
    ['a new note is dropped', null],
    ['a new note is answered with the sign-in page', {body: '<h1>FAKE sign-in page</h1>'}],
    ['a new note opened from a saved one is dropped', null, {before: '502'}],
    ['a saved note is dropped', null, {saved: true}],
  ]) {
    test(`when the request for the fields of ${what}, the user is told, and drafts and the note are saved`, async () => {
      const opened = await openNote([answer, loaded], options);
      await opened.until(() => opened.dialogs.length > 0);
      assert.equal(opened.dialogs.length, 1);
      assert.ok(NOT_LOADED && opened.dialogs[0].endsWith(NOT_LOADED), opened.dialogs[0]);

      // The first turn of the draft timer passes before anything is typed.
      await opened.page.waitForTimeout(5500);
      await opened.editor.pressSequentially('FAKE dizziness');
      await opened.until(() => stored(opened).some(text => /FAKE dizziness/.test(text)));
      assert.equal(await opened.page.locator('#observationDate').inputValue(), LATER, 'the fields were loaded again');
      await opened.page.locator('#autosaveTime[data-autosave-state="saved"]').waitFor();
      await opened.editor.pressSequentially(' since Monday');
      await opened.until(() => stored(opened).some(text => /FAKE dizziness since Monday/.test(text)));

      await opened.save();
      await opened.until(() => opened.sent('save').length > 0);
      assert.equal(opened.sent('edit').length, 2);
      assert.equal(opened.sent('save')[0].get('observation_date'), LATER);
      assert.match(opened.sent('save')[0].get('caseNote_note'), /FAKE dizziness since Monday/);
      assert.equal(opened.dialogs.length, 1);
      await opened.page.close();
    });
  }

  test('Save loads missing fields first, also after a draft was refused for want of them', async () => {
    let failures = 2;
    const opened = await openNote([(params, open) => (failures-- > 0 ? null : loaded(params, open))]);
    await opened.until(() => opened.dialogs.length > 0);
    await opened.editor.pressSequentially('FAKE dizziness');
    // The draft timer tries once and fails: the user was told already.
    await opened.until(() => opened.sent('edit').length === 2);
    await opened.page.waitForTimeout(300);
    assert.equal(opened.refused.length, 1);
    assert.equal(opened.dialogs.length, 1);

    await opened.save();
    await opened.until(() => opened.sent('save').length > 0);
    assert.equal(opened.sent('edit').length, 3);
    assert.equal(opened.sent('save')[0].get('observation_date'), LATER);
    assert.match(opened.sent('save')[0].get('caseNote_note'), /FAKE dizziness/);
    assert.equal(opened.dialogs.length, 1);
    await opened.page.close();
  });

  test('a Save that waits while missing fields are loaded for a draft is told when they do not come', async () => {
    let release;
    const late = new Promise(resolve => { release = resolve; });
    const opened = await openNote([null, async () => { await late; return null; }]);
    await opened.until(() => opened.dialogs.length > 0);
    await opened.editor.pressSequentially('FAKE dizziness');
    await opened.until(() => opened.sent('edit').length === 2);
    await opened.save();
    release();

    await opened.until(() => opened.dialogs.length > 1);
    assert.ok(opened.dialogs[1].endsWith(messages['encounter.issueSaveError.msg']), opened.dialogs[1]);
    assert.deepEqual(opened.sent('save'), []);
    assert.match(await opened.editor.inputValue(), /FAKE dizziness/);
    await opened.page.close();
  });

  test('drafts of a note the server opened are stored although its fields never came', async () => {
    const opened = await openNote([(params, open) => { open(); return null; }]);
    await opened.until(() => opened.dialogs.length > 0);
    await opened.editor.pressSequentially('FAKE dizziness');
    await opened.until(() => stored(opened).length > 0);
    await opened.editor.pressSequentially(' since Monday');
    await opened.until(() => stored(opened).some(text => /FAKE dizziness since Monday/.test(text)));
    assert.deepEqual(opened.refused, []);
    assert.equal(opened.sent('edit').length, 1, 'nothing more is asked for');
    assert.deepEqual(opened.errors, []);
    await opened.page.close();
  });

  test('while the server has not opened the note yet, a refused draft is not taken for a lost lock', async () => {
    let release;
    const late = new Promise(resolve => { release = resolve; });
    const opened = await openNote([async (params, open) => { await late; return loaded(params, open); }]);
    await opened.editor.pressSequentially('FAKE dizziness');
    await opened.until(() => opened.refused.length > 0);
    await opened.page.waitForTimeout(300);
    release();

    await opened.until(() => stored(opened).some(text => /FAKE dizziness/.test(text)));
    await opened.page.locator('#autosaveTime[data-autosave-state="saved"]').waitFor();
    assert.equal(opened.sent('edit').length, 1, 'the fields are waited for, not asked for twice');
    await opened.save();
    await opened.until(() => opened.sent('save').length > 0);
    assert.match(opened.sent('save')[0].get('caseNote_note'), /FAKE dizziness/);
    assert.deepEqual(opened.dialogs, []);
    await opened.page.close();
  });

  test('when the fields come late, the draft typed meanwhile stays the draft of the note and is shown as saved', async () => {
    let release;
    const late = new Promise(resolve => { release = resolve; });
    const opened = await openNote([async (params, open) => { open(); await late; return loaded(params, open); }]);
    await opened.editor.pressSequentially('FAKE dizziness');
    await opened.until(() => opened.sent('saveDraft').length > 0);
    await opened.page.waitForTimeout(5500);
    release();
    await opened.page.locator('#observationDate').waitFor();

    await opened.page.locator('#autosaveTime[data-autosave-state="saved"]').waitFor();
    await opened.editor.pressSequentially(' since Monday');
    const typed = () => opened.sent('saveDraft').filter(params => /since Monday/.test(params.get('note')));
    await opened.until(() => typed().length > 0);
    const [first] = opened.sent('saveDraft');
    assert.equal(first.get('encounterDraftId'), '');
    assert.notEqual(typed()[0].get('encounterDraftId'), '', 'the first draft is replaced, not left behind');
    assert.equal(typed()[0].get('encounterDraftEditor'), first.get('encounterDraftEditor'));
    assert.deepEqual(opened.dialogs, []);
    assert.deepEqual(opened.errors, []);
    await opened.page.close();
  });

  test('a new note without any text is not taken for a changed one after its fields were loaded again', async () => {
    const opened = await openNote([null, loaded]);
    await opened.until(() => opened.dialogs.length > 0);
    await opened.page.locator('#newNoteImg').click();

    await opened.page.locator('#caseNote_note02').waitFor();
    assert.equal(opened.dialogs.length, 1, 'no question about unsaved changes');
    assert.deepEqual(opened.sent('saveBeforeSwitch'), []);
    assert.deepEqual(opened.errors, []);
    await opened.page.close();
  });
});
