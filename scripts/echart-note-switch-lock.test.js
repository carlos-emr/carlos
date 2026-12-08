/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
'use strict';

// Issue #6916: with unsaved text in the open note, clicking Edit on another note asks to save the
// open note, saves it, then runs Edit again. That first pass has already taken the second note's
// lock for this window, so asking the server again found this window's own lock and showed "You
// have started to edit this note in another window"; OK then threw, because the saved note's
// editor was gone. The pass that runs again now knows the lock is held and goes straight on; a
// lock the click took is given back if the user keeps the open note or its save fails.
//
// When the note clicked is one this provider has open in another window, OK used to release the
// open note's lock at once, before that note was saved: the save was then refused for want of the
// lock and the typed text could not be saved. The other window's lock is now moved here only once
// the open note has been saved or closed (closing it releases its own lock), and not at all if the
// user keeps it. The server's lock rules are unchanged (docs/chart-note-locks.md). This runs the
// page's own editNote, changeToView and moveNoteLockHere up to the point where the selected
// note's editor is built; the browser check echart-note-switch-unsaved runs the whole switch
// against the server.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');

function slice(from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start > 0 && end > start, `${from} .. ${to}`);
  return source.slice(start, end);
}

const ANOTHER_WINDOW = 'You have started to edit this note in another window.\nDo you wish to continue?';
const UNSAVED = 'unsaved changes will be lost - save?';

// The page with note 7 open for editing (unless `open` is false) and note 42 shown read-only.
// `locks` stands in for the server: note id -> 'this window' or 'other'.
function page({ open = true, typed = 'typed text for the visit', answers = {}, saveSucceeds = true,
  saveRefused = false, locks = {} } = {}) {
  const prompts = [];
  const alerts = [];
  const posts = [];
  const opened = [];
  const lockChecks = [];
  const pendingSaves = [];
  const fields = {
    n42: { id: 'n42' },
    observationDate: { value: '2026-12-08' },
  };
  if (open) {
    fields.caseNote_note7 = { value: typed, parentNode: { id: 'n7' }, focus() {} };
  }
  const context = {
    caseNote: 'caseNote_note7', noteEditRequest: 0, demographicNo: '123', providerNo: '999998',
    origCaseNote: 'stored text of note 7', origObservationDate: '2026-12-08', noteIssuesChanged: false,
    unsavedNoteWarning: UNSAVED,
    $: (id) => fields[id],
    $F: (id) => fields[id] && fields[id].value,
    Event: { stop() {}, element: (e) => e.target },
    confirm: (message) => {
      prompts.push(message);
      return message in answers ? answers[message] : true;
    },
    alert: (message) => alerts.push(message),
    chartActionUrl: (p) => p,
    jQuery: { ajax: (request) => posts.push(request.data) },
    deferNoteSaveUntilIssues: () => false,
    fetchNote: (nId, el, openEditor) => openEditor(`stored text of note ${nId}`),
    NoteisLocked: (nId) => {
      lockChecks.push(nId);
      if (locks[nId] === 'other') return 'other';
      if (locks[nId] === 'this window') return 'user';
      locks[nId] = 'this window';
      return 'unlocked';
    },
    removeLock: (id) => { delete locks[/\d+/.exec(id)[0]]; },
    // A save refused before it is sent (a future observation date, say) returns false and never calls back.
    ajaxSaveNote: (sig, nId, text, done) => {
      if (saveRefused) return false;
      pendingSaves.push(() => done(saveSucceeds));
      return true;
    },
    finishChangeToView: (id) => {
      delete locks[fields[id].parentNode.id.substr(1)];
      delete fields[id];
    },
    xpandView() {},
    opened: (nId) => opened.push(nId),
  };
  vm.createContext(context);
  // moveNoteLockHere and changeToView in full; editNote up to where the selected note's editor is built.
  vm.runInContext(slice('    function moveNoteLockHere(', '    var noteIssuesChanged'), context);
  vm.runInContext(slice('    function changeToView(', '    function notePrintButton('), context);
  vm.runInContext(`${slice('    function editNote(', '        //get rid of minimize and print buttons')}
        opened(nId);
    }`, context);
  const clickEdit = () => context.editNote({ target: { id: 'edit42' } });
  const finishSave = () => pendingSaves.shift()();
  return { context, prompts, alerts, posts, opened, lockChecks, locks, fields, clickEdit, finishSave };
}

test('switching away from unsaved text asks once, saves, and opens the note without "another window"', () => {
  const p = page();

  p.clickEdit();
  assert.deepEqual(p.opened, [], 'the open note is saved first');
  assert.doesNotThrow(() => p.finishSave());

  assert.deepEqual(p.prompts, [UNSAVED]);
  assert.deepEqual(p.lockChecks, ['42'], 'the lock is asked for once');
  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.fields.caseNote_note7, undefined, 'the saved note was closed');
  assert.equal(p.locks['42'], 'this window', 'the selected note keeps the lock this click took');
  assert.equal(p.locks['7'], undefined);
  assert.deepEqual(p.alerts, []);
});

test('with nothing unsaved the note opens at once', () => {
  const p = page({ typed: 'stored text of note 7' });

  p.clickEdit();

  assert.deepEqual(p.prompts, []);
  assert.deepEqual(p.lockChecks, ['42']);
  assert.deepEqual(p.opened, ['42']);
});

test('keeping the open note gives back the lock the click took', () => {
  const p = page({ answers: { [UNSAVED]: false } });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], undefined, 'nobody else is told note 42 is being edited');
  assert.equal(p.locks['7'], 'this window', 'the open note keeps its own lock');
  assert.ok(p.fields.caseNote_note7, 'the open note stays open');
});

test('a failed save keeps the open note and gives back the lock the click took', () => {
  const p = page({ saveSucceeds: false });
  p.locks['7'] = 'this window';

  p.clickEdit();
  p.finishSave();

  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], undefined);
  assert.equal(p.locks['7'], 'this window');
  assert.ok(p.fields.caseNote_note7);
});

test('a save refused before it is sent keeps the open note and gives back the lock the click took', () => {
  const p = page({ saveRefused: true });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.prompts, [UNSAVED]);
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], undefined, 'nobody else is told note 42 is being edited');
  assert.equal(p.locks['7'], 'this window', 'the open note keeps its own lock');
  assert.ok(p.fields.caseNote_note7, 'the open note and its text stay open');
});

test('a save refused before it is sent moves no lock from the other window', () => {
  const p = page({ locks: { 42: 'this window' }, saveRefused: true });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, UNSAVED]);
  assert.deepEqual(p.posts, [], 'no lock is released or moved');
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['7'], 'this window');
  assert.equal(p.locks['42'], 'this window', 'the other window keeps its lock');
});

test('a note this provider has open in another window asks once, then is not asked about again', () => {
  const p = page({ locks: { 42: 'this window' } });
  p.locks['7'] = 'this window';

  p.clickEdit();
  // The open note is saved while it still holds its lock: nothing is released or moved before.
  assert.deepEqual(p.posts, [], 'no lock is released or moved before the open note is saved');
  assert.equal(p.locks['7'], 'this window', 'the open note keeps its lock for its save');
  p.finishSave();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, UNSAVED]);
  assert.deepEqual(p.lockChecks, ['42']);
  assert.deepEqual(p.opened, ['42']);
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42'],
    'the other window\'s lock is moved here once, after the save');
  assert.equal(p.locks['7'], undefined, 'closing the saved note released its lock');
});

test('a note open in another window, with nothing unsaved here, closes the open note and then moves the lock', () => {
  const p = page({ typed: 'stored text of note 7', locks: { 42: 'this window' } });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW]);
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42']);
  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.fields.caseNote_note7, undefined, 'the open note was closed');
  assert.equal(p.locks['7'], undefined, 'closing the open note released its lock');
});

test('keeping the open note leaves the other window\'s lock where it is and the open note\'s lock in place', () => {
  const p = page({ locks: { 42: 'this window' }, answers: { [UNSAVED]: false } });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, UNSAVED]);
  assert.deepEqual(p.posts, [], 'no lock is released or moved');
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['7'], 'this window', 'the open note keeps its lock');
  assert.equal(p.locks['42'], 'this window', 'the other window keeps its lock');
  assert.ok(p.fields.caseNote_note7, 'the open note stays open');
});

test('a failed save of the open note moves no lock from the other window', () => {
  const p = page({ locks: { 42: 'this window' }, saveSucceeds: false });
  p.locks['7'] = 'this window';

  p.clickEdit();
  p.finishSave();

  assert.deepEqual(p.posts, []);
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['7'], 'this window');
  assert.ok(p.fields.caseNote_note7, 'the open note and its text stay open');
});

test('continuing in this window with no note open moves the lock without an error', () => {
  const p = page({ open: false, locks: { 42: 'this window' } });

  assert.doesNotThrow(() => p.clickEdit());

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW]);
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42']);
  assert.deepEqual(p.opened, ['42']);
});

test('declining to continue in this window leaves everything as it was', () => {
  const p = page({ locks: { 42: 'this window' }, answers: { [ANOTHER_WINDOW]: false } });

  p.clickEdit();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW]);
  assert.deepEqual(p.posts, []);
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], 'this window');
});

test('a note another provider is editing is refused, and no lock is given back for it', () => {
  const p = page({ locks: { 42: 'other' } });

  p.clickEdit();

  assert.deepEqual(p.alerts, ['This note is being edited by another user.  Try again later']);
  assert.deepEqual(p.prompts, []);
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], 'other');
});

test('a second click is checked afresh: only the pass after the save skips the question', () => {
  const p = page({ answers: { [UNSAVED]: false } });

  p.clickEdit();
  p.locks['42'] = 'this window'; // the same provider opened note 42 in another window meanwhile
  p.context.confirm = (message) => { p.prompts.push(message); return false; };
  p.clickEdit();

  assert.deepEqual(p.lockChecks, ['42', '42']);
  assert.deepEqual(p.prompts, [UNSAVED, ANOTHER_WINDOW]);
});
