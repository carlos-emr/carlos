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
//
// The editor opens on a lock the server has confirmed. A lock moved here from another window is
// confirmed after the move, and a lock this click took is confirmed again once the open note has
// been saved, since it can go idle and be handed to someone else meanwhile. A lock that is not
// confirmed is asked about as a first click asks, except that a move is not offered twice.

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
// The server answers the lock requests at once unless `deferAjax` is set; `moveFails` refuses every move.
// `probeFails` and `fetchFails` list the lock checks and note reads (counted from 1) that get no answer.
// A lock release is answered at once unless `deferRelease` is set: as the page sends it, it does not wait.
function page({ open = true, typed = 'typed text for the visit', answers = {}, saveSucceeds = true,
  saveRefused = false, locks = {}, moveFails = false, deferAjax = false, probeFails = [], fetchFails = [],
  deferRelease = false } = {}) {
  const prompts = [];
  const alerts = [];
  const posts = [];
  const opened = [];
  const lockChecks = [];
  const pendingSaves = [];
  const pendingAjax = [];
  const released = [];
  const pendingReleases = [];
  const fetches = [];
  // Notes this provider has open in another window: their lock is this provider's but not this window's.
  const elsewhere = new Set(Object.keys(locks).filter((id) => locks[id] === 'this window'));
  const answerAjax = (request) => {
    const nId = /noteId=(\d+)/.exec(request.data)[1];
    if (/method=updateNoteLock/.test(request.data)) {
      if (moveFails || locks[nId] === 'other') {
        if (request.error) request.error({ status: moveFails ? 409 : 403 });
      } else {
        // A lock that is no longer there is not moved, and the answer is still a success.
        elsewhere.delete(nId);
        if (request.success) request.success('');
      }
    } else if (/method=renewNoteLock/.test(request.data)) {
      request.complete({ status: locks[nId] === 'this window' && !elsewhere.has(nId) ? 204 : 200 });
    }
  };
  const fields = {
    n42: { id: 'n42' },
    observationDate: { value: '2026-12-08' },
  };
  if (open) {
    fields.caseNote_note7 = { value: typed, parentNode: { id: 'n7' }, focus() {} };
  }
  const context = {
    caseNote: 'caseNote_note7', noteEditRequest: 0, noteEditTarget: null, demographicNo: '123', providerNo: '999998',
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
    jQuery: {
      ajax: (request) => {
        posts.push(request.data);
        if (deferAjax) pendingAjax.push(request);
        else answerAjax(request);
      },
    },
    deferNoteSaveUntilIssues: () => false,
    // As the page's fetchNote: a request of its own, ended when the note cannot be read.
    fetchNote: (nId, el, openEditor) => {
      const attempt = context.startEditRequest(nId);
      fetches.push(nId);
      if (fetchFails.includes(fetches.length)) {
        context.endEditRequest(attempt);
        alerts.push('note could not be read');
        return;
      }
      openEditor(`stored text of note ${nId}`);
    },
    NoteisLocked: (nId) => {
      lockChecks.push(nId);
      // NoteisLocked answers "" when the request fails or is refused.
      if (probeFails.includes(lockChecks.length)) return '';
      if (locks[nId] === 'other') return 'other';
      if (locks[nId] === 'this window') return 'user';
      locks[nId] = 'this window';
      return 'unlocked';
    },
    // As the page's removeLock: the release is recorded as on its way until the server answers it.
    removeLock: (id) => {
      const nId = /\d+/.exec(id)[0];
      released.push(nId);
      const answered = context.noteLockReleaseSent(nId);
      const answer = () => {
        delete locks[nId];
        answered();
      };
      if (deferRelease) pendingReleases.push(answer);
      else answer();
    },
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
  // The request helpers, moveNoteLockHere and changeToView in full; editNote up to where the selected note's
  // editor is built.
  vm.runInContext(slice('    var noteLockKeptForRequest', '    var ctx;'), context);
  vm.runInContext(slice('    function moveNoteLockHere(', '    var noteIssuesChanged'), context);
  vm.runInContext(slice('    function changeToView(', '    function notePrintButton('), context);
  vm.runInContext(`${slice('    function editNote(', '        //get rid of minimize and print buttons')}
        opened(nId);
    }`, context);
  const clickEdit = () => context.editNote({ target: { id: 'edit42' } });
  const finishSave = () => pendingSaves.shift()();
  const answerNext = () => answerAjax(pendingAjax.shift());
  const answerRelease = () => pendingReleases.shift()();
  // A request elsewhere on the page, started as editNote, fetchNote and newNote start one: another note, or New
  // Note (null).
  const requestElsewhere = (target) => context.startEditRequest(target);
  return { context, prompts, alerts, posts, opened, lockChecks, locks, elsewhere, fields, clickEdit, finishSave,
    answerNext, pendingAjax, released, requestElsewhere, fetches, answerRelease, pendingReleases };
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
  assert.deepEqual(p.posts, ['method=renewNoteLock&demographicNo=123&noteId=42'], 'the lock is confirmed, not asked for again');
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
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42', 'method=renewNoteLock&demographicNo=123&noteId=42'],
    'the other window\'s lock is moved here once, after the save, and the move is confirmed');
  assert.equal(p.locks['7'], undefined, 'closing the saved note released its lock');
});

test('a note open in another window, with nothing unsaved here, closes the open note and then moves the lock', () => {
  const p = page({ typed: 'stored text of note 7', locks: { 42: 'this window' } });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW]);
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42', 'method=renewNoteLock&demographicNo=123&noteId=42']);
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
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42', 'method=renewNoteLock&demographicNo=123&noteId=42']);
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

test('a lock this click took that another user was handed during the save is refused, not opened', () => {
  const p = page();

  p.clickEdit();
  p.locks['42'] = 'other'; // it went idle while the save ran and another provider asked for the note
  p.finishSave();

  assert.deepEqual(p.prompts, [UNSAVED]);
  assert.deepEqual(p.lockChecks, ['42', '42'], 'the server is asked again who holds it');
  assert.deepEqual(p.alerts, ['This note is being edited by another user.  Try again later']);
  assert.deepEqual(p.opened, [], 'no editor opens that could not save');
  assert.equal(p.fields.caseNote_note7, undefined, 'the open note was saved and closed');
});

test('a lock this click took that was released during the save is taken again and opened without a question', () => {
  const p = page();

  p.clickEdit();
  delete p.locks['42'];
  p.finishSave();

  assert.deepEqual(p.prompts, [UNSAVED]);
  assert.deepEqual(p.alerts, []);
  assert.deepEqual(p.lockChecks, ['42', '42']);
  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.locks['42'], 'this window');
});

test('a move after the save that finds the lock with another user opens nothing and says so', () => {
  const p = page({ locks: { 42: 'this window' } });
  p.locks['7'] = 'this window';

  p.clickEdit();
  p.locks['42'] = 'other';
  p.finishSave();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, UNSAVED]);
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42']);
  assert.deepEqual(p.alerts, ['This note is being edited by another user.  Try again later']);
  assert.deepEqual(p.opened, []);
});

test('a move after the save that finds the other window closed the note takes the lock and opens it', () => {
  const p = page({ locks: { 42: 'this window' } });
  p.locks['7'] = 'this window';

  p.clickEdit();
  delete p.locks['42'];
  p.elsewhere.delete('42');
  p.finishSave();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, UNSAVED], 'nothing is asked twice');
  assert.deepEqual(p.alerts, []);
  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.locks['42'], 'this window');
});

test('a move the server refuses is not offered a second time', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, moveFails: true });

  p.clickEdit();

  assert.deepEqual(p.prompts, [ANOTHER_WINDOW], 'the question is asked once');
  assert.deepEqual(p.alerts, ['This note is being edited in another window.  Try again later']);
  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], 'this window', 'the other window keeps its lock');
});

test('the editor waits for the move: nothing opens before the server has answered', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  assert.deepEqual(p.opened, [], 'nothing opens on an unconfirmed move');
  p.answerNext();
  assert.deepEqual(p.opened, [], 'nor before the move is confirmed');
  p.answerNext();

  assert.deepEqual(p.opened, ['42']);
  assert.deepEqual(p.posts, ['method=updateNoteLock&demographicNo=123&noteId=42', 'method=renewNoteLock&demographicNo=123&noteId=42']);
});

test('going on to another note while the move is answered gives the moved lock back', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  p.requestElsewhere('43'); // the user clicks another note meanwhile
  p.answerNext();
  p.answerNext();

  assert.deepEqual(p.opened, []);
  assert.equal(p.locks['42'], undefined, 'the lock moved here for note 42 is released');
  assert.deepEqual(p.released, ['42']);
});

test('going on to New Note while the move is answered gives the moved lock back', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  p.requestElsewhere(null);
  p.answerNext();
  p.answerNext();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, ['42']);
});

test('a second click on the same note while the move is answered keeps the lock that click opens with', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  p.clickEdit(); // asked again, since the first move is not answered yet
  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, ANOTHER_WINDOW]);
  p.answerNext(); // the first click's move
  p.answerNext(); // the second click's move
  p.answerNext(); // the first click's check: this window's, but stale
  assert.deepEqual(p.released, [], 'the stale answer does not release the lock the second click is using');
  p.answerNext(); // the second click's check

  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.locks['42'], 'this window');
  assert.deepEqual(p.released, []);
});

test('a failed save gives back the lock the click took even after a click on another note', () => {
  const p = page({ saveSucceeds: false });
  p.locks['7'] = 'this window';

  p.clickEdit();
  p.requestElsewhere('43');
  p.finishSave();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, ['42']);
  assert.equal(p.locks['7'], 'this window');
});

test('a failed save keeps the lock the click took when a newer click on the same note is using it', () => {
  const p = page({ saveSucceeds: false });
  p.locks['7'] = 'this window';

  p.clickEdit();
  p.requestElsewhere('42'); // a newer request for note 42 in this window, relying on the same lock
  p.finishSave();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, [], 'the abandoned click does not release the lock the newer one is using');
  assert.equal(p.locks['42'], 'this window');
  assert.equal(p.locks['7'], 'this window');
});

test('a second click on the same note that is cancelled lets the first click\'s stale answer give the lock back', () => {
  const answers = {};
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true, answers });

  p.clickEdit(); // continues in this window; the move is not answered yet
  answers[ANOTHER_WINDOW] = false;
  p.clickEdit(); // asked again, and cancelled: this click opens nothing
  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, ANOTHER_WINDOW]);
  assert.equal(p.context.noteEditTarget, null, 'the cancelled click is no longer a request for note 42');
  p.answerNext(); // the first click's move
  p.answerNext(); // its check: this window's lock, but the answer is stale

  assert.deepEqual(p.opened, [], 'no editor opens on a stale answer');
  assert.deepEqual(p.released, ['42'], 'no editor uses the moved lock, so it is given back');
  assert.equal(p.locks['42'], undefined);
});

test('keeping the open note ends the click, so it is no longer a request for the note it was for', () => {
  const p = page({ answers: { [UNSAVED]: false } });

  p.clickEdit();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, ['42']);
  assert.equal(p.context.noteEditTarget, null);
});

test('a stale answer does not give back the lock of a note whose editor is open in this window', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  // Meanwhile this window's editor is open on note 42, and a request for another note is pending.
  p.fields.caseNote_note42 = { value: 'stored text of note 42', parentNode: { id: 'n42' }, focus() {} };
  p.context.caseNote = 'caseNote_note42';
  p.requestElsewhere('43');
  p.answerNext();
  p.answerNext();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, [], 'the open editor keeps its lock');
  assert.equal(p.locks['42'], 'this window');
});

test('a lock a stale answer kept for a newer click on the same note is given back when that click\'s save fails', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true, saveSucceeds: false });

  p.clickEdit(); // continues in this window; the move is not answered yet
  // Meanwhile note 7 is open here with unsaved text, and the second click on note 42 saves it first.
  p.fields.caseNote_note7 = { value: 'typed text for the visit', parentNode: { id: 'n7' }, focus() {} };
  p.clickEdit();
  assert.deepEqual(p.prompts, [ANOTHER_WINDOW, ANOTHER_WINDOW, UNSAVED]);
  p.answerNext(); // the first click's move
  p.answerNext(); // its check: this window's, stale, and kept for the second click
  assert.deepEqual(p.released, [], 'the second click may still use the lock');
  p.finishSave(); // the open note's save fails: the second click opens nothing

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, ['42'], 'no editor uses the kept lock, so it is given back');
  assert.equal(p.context.noteEditTarget, null);
});

test('a cancelled switch away from a note open here keeps that note\'s lock against a stale answer', () => {
  const answers = { [UNSAVED]: false };
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true, answers });

  p.clickEdit(); // the first click on note 42; its move is not answered yet
  // A second click on note 42 opened its editor, and the text has been changed.
  p.requestElsewhere('42');
  p.fields.caseNote_note42 = { value: 'typed text for the visit', parentNode: { id: 'n42' }, focus() {} };
  p.context.caseNote = 'caseNote_note42';
  p.fields.n43 = { id: 'n43' };
  p.context.editNote({ target: { id: 'edit43' } }); // Edit on note 43, then the unsaved-changes question is cancelled
  assert.deepEqual(p.released, ['43'], 'the lock the cancelled click took is given back');
  p.answerNext(); // the first click's move
  p.answerNext(); // its check: stale

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.released, ['43'], 'note 42 stays locked for its open editor');
  assert.equal(p.locks['42'], 'this window');
});

test('a lock kept for a newer click stops being kept once that click opens its editor', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit(); // continues in this window; the move is not answered yet
  p.clickEdit(); // continues again; this click is the latest
  while (p.pendingAjax.length > 0) p.answerNext(); // the first click's answers are stale; the second's open it
  assert.deepEqual(p.opened, ['42']);
  assert.deepEqual(p.released, []);
  assert.equal(p.context.noteLockKeptForRequest, null, 'the open editor uses the lock; nothing is kept for a request');

  // Later the editor here has moved to note 43, and another window of this login is editing note 42 on the same
  // lock. A click here that opens nothing must not give that lock back.
  p.fields.caseNote_note43 = { value: 'stored text of note 43', parentNode: { id: 'n43' }, focus() {} };
  p.context.caseNote = 'caseNote_note43';
  p.locks['50'] = 'other';
  p.context.editNote({ target: { id: 'edit50' } }); // refused: another user is editing note 50

  assert.deepEqual(p.alerts, ['This note is being edited by another user.  Try again later']);
  assert.deepEqual(p.released, [], 'note 42\'s lock stays with the window editing it');
  assert.equal(p.locks['42'], 'this window');
});

test('a lock kept for a newer click is given back when a request for another note replaces that click', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit(); // continues in this window; the move is not answered yet
  // Meanwhile note 7 is open here with unsaved text, and the second click on note 42 saves it first.
  p.fields.caseNote_note7 = { value: 'typed text for the visit', parentNode: { id: 'n7' }, focus() {} };
  p.clickEdit();
  p.answerNext(); // the first click's move
  p.answerNext(); // its check: stale, and kept for the second click
  assert.equal(p.context.noteLockKeptForRequest, '42');
  assert.deepEqual(p.released, []);

  p.requestElsewhere('43'); // a request for note 43 replaces the second click

  assert.deepEqual(p.released, ['42'], 'no request is left to use the kept lock, so it is given back');
  assert.equal(p.context.noteLockKeptForRequest, null);
  assert.equal(p.context.noteEditTarget, '43');
});

test('a request for the same note keeps a lock kept for the click it replaces', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  p.fields.caseNote_note7 = { value: 'typed text for the visit', parentNode: { id: 'n7' }, focus() {} };
  p.clickEdit();
  p.answerNext();
  p.answerNext();
  p.requestElsewhere('42'); // another request for note 42 will use the lock

  assert.deepEqual(p.released, []);
  assert.equal(p.context.noteLockKeptForRequest, '42');
});

test('a request for another note leaves a kept lock alone while this window\'s editor is open on that note', () => {
  const p = page({ open: false, locks: { 42: 'this window' }, deferAjax: true });

  p.clickEdit();
  p.fields.caseNote_note7 = { value: 'typed text for the visit', parentNode: { id: 'n7' }, focus() {} };
  p.clickEdit();
  p.answerNext();
  p.answerNext(); // kept for the second click
  // However it came to be, the editor here is open on note 42 when a request for note 43 starts.
  p.fields.caseNote_note42 = { value: 'stored text of note 42', parentNode: { id: 'n42' }, focus() {} };
  p.context.caseNote = 'caseNote_note42';
  p.requestElsewhere('43');

  assert.deepEqual(p.released, [], 'the open editor keeps its lock');
  assert.equal(p.context.noteLockKeptForRequest, null);
});

test('a lock check that gets no answer opens nothing, keeps the open note and asks the user to try again', () => {
  const p = page({ probeFails: [1] });
  p.locks['7'] = 'this window';

  p.clickEdit();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.prompts, [], 'the open note is not offered for saving');
  assert.deepEqual(p.alerts, ['This note could not be opened for editing.  Try again.']);
  assert.ok(p.fields.caseNote_note7, 'the open note stays open');
  assert.equal(p.locks['7'], 'this window', 'the open note keeps its lock');
  assert.equal(p.locks['42'], undefined);
  assert.deepEqual(p.released, [], 'no lock is given back for a note this window never held');
  assert.equal(p.context.noteEditTarget, null, 'the click is over');
});

test('a lock check that gets no answer after a refused move opens nothing and says so', () => {
  const p = page({ locks: { 42: 'this window' }, moveFails: true, probeFails: [2] });

  p.clickEdit();
  p.finishSave();

  assert.deepEqual(p.opened, []);
  assert.deepEqual(p.alerts, ['This note could not be opened for editing.  Try again.']);
  assert.equal(p.context.noteEditTarget, null);
});

test('a lock confirmed after the save is given back when the note cannot be read again', () => {
  const p = page({ fetchFails: [2] });

  p.clickEdit();
  p.finishSave();

  assert.deepEqual(p.fetches, ['42', '42'], 'the note is read again once its lock is confirmed');
  assert.deepEqual(p.opened, []);
  assert.equal(p.fields.caseNote_note7, undefined, 'the saved note was closed');
  assert.equal(p.locks['42'], undefined, 'nobody else is told note 42 is being edited');
  assert.deepEqual(p.released, ['42']);
  assert.equal(p.context.noteLockKeptForRequest, null);
});

test('a lock confirmed after the save stays with the editor the second read opens', () => {
  const p = page();

  p.clickEdit();
  p.finishSave();

  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.locks['42'], 'this window');
  assert.deepEqual(p.released, []);
  assert.equal(p.context.noteLockKeptForRequest, null, 'the opened editor holds the lock, not a pending request');
});

test('an Edit of a note whose lock release is still on its way waits for it, and its editor keeps the lock', () => {
  // The user keeps the open note, which gives back the lock the click took, and clicks Edit on the same note again
  // before the server has answered that release. Asked at once, the server would still have the lock as this
  // window's; the release arriving afterwards would then take it from the editor this click opens, and its save
  // would be refused.
  const answers = { [UNSAVED]: false };
  const p = page({ answers, deferRelease: true });
  p.locks['7'] = 'this window';

  p.clickEdit();
  assert.deepEqual(p.released, ['42'], 'the lock the click took is given back');
  assert.equal(p.pendingReleases.length, 1);

  answers[UNSAVED] = true;
  p.clickEdit();
  assert.deepEqual(p.lockChecks, ['42'], 'the lock is not asked about while its release is on its way');
  assert.deepEqual(p.prompts, [UNSAVED], 'nothing is asked while the release is on its way');
  assert.deepEqual(p.opened, []);

  p.answerRelease();
  assert.deepEqual(p.lockChecks, ['42', '42'], 'the click goes on once the release is answered');
  assert.deepEqual(p.prompts, [UNSAVED, UNSAVED], 'the open note is offered for saving, once');
  p.finishSave();

  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.locks['42'], 'this window', 'the editor holds the lock, so its save is accepted');
  assert.deepEqual(p.pendingReleases, [], 'no release is left to take the lock from the editor');
  assert.deepEqual(p.released, ['42'], 'no other release of the note was sent');
  assert.deepEqual(p.alerts, []);
});

test('an Edit of a note whose lock release was answered goes on at once', () => {
  const answers = { [UNSAVED]: false };
  const p = page({ answers, deferRelease: true });
  p.locks['7'] = 'this window';

  p.clickEdit();
  p.answerRelease();
  assert.equal(p.locks['42'], undefined, 'the lock the click took was given back');

  answers[UNSAVED] = true;
  p.clickEdit();
  assert.deepEqual(p.lockChecks, ['42', '42'], 'no release is on its way, so the lock is asked about at once');
  p.finishSave();
  assert.deepEqual(p.opened, ['42']);
  assert.equal(p.locks['42'], 'this window');
});
