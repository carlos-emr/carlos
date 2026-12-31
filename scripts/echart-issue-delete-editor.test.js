/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');
const { install } = require('./lib/chart-notes-test');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');

function block(from, to) {
  const start = source.indexOf(from); const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `missing source between ${from} and ${to}`);
  return source.slice(start, end);
}

// The chart's editor on saved note 501, with the page's own request, rename and queue code.
// Deleting an unused issue saves the open note too, so the answer names a new revision.
// The list names each issue by its row and its diagnosis, and says whether the note has it.
const LIST = [['41', '741', true], ['42', '742', false]];
function chart(noteId = '501', list = LIST) {
  const elements = []; const updates = []; const alerts = []; const timers = [];
  let boxes = []; let marker = null;
  const add = element => { elements.push(element); return element; };
  const find = id => elements.find(element => element.id === id);
  const drop = id => { const at = elements.findIndex(element => element.id === id); if (at >= 0) elements.splice(at, 1); };
  const box = (id, diagnosis, checked) => ({ checked,
    getAttribute: name => ({ 'data-issue-id': id, 'data-catalog-issue-id': diagnosis })[name] || '' });
  const encounterType = (id, value) => add({ id: `encTypeSelect${id}`, value, tagName: 'SELECT', options: [{ value }],
    add(option) { this.options.push(option); } });

  const container = add({ id: `n${noteId}`, parentNode: { id: 'nc1' } });
  const editor = add({ id: `caseNote_note${noteId}`, value: 'FAKE saved text and an addendum', parentNode: container });
  add({ id: `sig${noteId}` }); add({ id: `signed${noteId}`, value: 'false' }); add({ id: `editWarn${noteId}`, value: 'false' });
  add({ id: 'observationDate', value: '24-Dec-2026 09:00', style: {} });
  encounterType(noteId, 'face to face encounter with client');
  boxes = list.map(entry => box(...entry));
  const form = {
    method: { value: '' }, ajax: { value: '' }, note_edit: { value: 'existing' },
    noteId: { value: noteId.startsWith('0') ? '0' : noteId }, elements: {},
    querySelectorAll: selector => selector.includes('data-issue-id') ? boxes
      : elements.filter(({ id }) => id === 'observationDate' || id.startsWith('encTypeSelect')),
  };
  const context = {
    chartSettings: { issuesChangedErrorText: 'the issues have changed' },
    caseNote: editor.id, demographicNo: '123', ctx: '/carlos', chartContext: '', updatedNoteId: -1,
    origCaseNote: 'FAKE saved text', origObservationDate: '24-Dec-2026 09:00', noteIssuesChanged: false,
    lostNoteLock: false, autoSaveTimer: null, showIssue: false, expandedIssues: [], maxNcId: 1,
    document: {
      forms: { caseManagementEntryForm: form }, getElementById: id => find(id) || null,
      querySelector: selector => selector === '[data-issue-fields]' ? marker : null,
      createElement: () => ({}),
    },
    $: id => find(id), $F: id => find(id).value,
    Form: { serialize: () => `method=${form.method.value}&noteId=${form.noteId.value}`
      + `&caseNote_note=${encodeURIComponent(editor.value)}` },
    CarlosAjax: { updater: (target, url, options) => updates.push({ target: target.success, options }) },
    alert: message => alerts.push(message), confirm: () => true,
    clearAutoSaveTimer: () => timers.push(`paused before request ${updates.length + 1}`),
    clearTimeout: () => {}, setTimer: () => timers.push('running'),
    noteIsQeued: () => -1, destroyNoteIssueAutocomplete() {}, initializeIssueAutocomplete() {},
    completeChangeToView: () => alerts.push('the editor was closed'), removeIssue() {},
    Calendar: { setup() {} }, Autocompleter: { SelectBox: function () {} }, URLSearchParams, console,
    setPrintControlSelected() {}, unsavedNoteWarning: 'save changes?',
  };
  vm.createContext(context);
  vm.runInContext(chartActionUrlSource(source), context);
  vm.runInContext(block('    var ajaxRequest;', '    function submitIssue('), context);
  vm.runInContext(block('    function changeToView(', '    function notePrintButton('), context);
  install(context);
  Object.assign(context, { updateIssueError: 'issue update failed', issueSaveError: 'save refused', savingNoteError: 'note not saved' });

  const row = id => ({ querySelector: selector => selector.includes('checkbox') ? box(id, `7${id}`, false) : { id: `noteIssueDetails${id}` } });
  const signature = find(`sig${noteId}`);
  const control = (id, more = {}) => ({ closest: selector => selector === 'td' ? row(id) : signature, ...more });
  return {
    context, editor, form, updates, alerts, timers, find, addElement: add,
    boxes: () => boxes,
    remove: id => context.queueIssueMutation('issueDelete', control(id)),
    change: (id, flag, value) => context.queueIssueMutation('issueChange', control(id, { name: `issueCheckList[0].issue.${flag}`, value })),
    body: index => new URLSearchParams(updates[index].options.postBody),
    // The server's fragment: fresh fields with the stored values, and the marker naming the saved revision.
    answer(index, savedId = '', { stored = 'face to face encounter with client', status = 200, issuesChanged = null,
      list: loaded = list } = {}) {
      const { options, target } = updates[index];
      if (status !== 200) {
        const refusal = { status, getResponseHeader: name => name === 'X-Carlos-Issues-Changed' ? issuesChanged : null };
        options.onFailure(refusal); options.onComplete(refusal); return;
      }
      assert.ok(find(target), `the answer needs ${target} on the page`);
      options.onSuccess({ status });
      const opened = context.caseNote.replace('caseNote_note', '');
      drop(`encTypeSelect${opened}`); drop('observationDate');
      add({ id: 'observationDate', value: '24-Dec-2026 09:00', style: {} });
      encounterType(savedId || opened, stored);
      boxes = loaded.map(entry => box(...entry));
      marker = { dataset: { originalId: savedId ? opened : '', savedId, preserve: String(new URLSearchParams(options.postBody).get('preserveEditor') === 'true'),
        noteText: '', index: savedId || opened, encounterType: stored, select: `encTypeSelect${savedId || opened}` },
      remove() { marker = null; } };
      options.onComplete({ status, updateSucceeded: true });
    },
  };
}

test('deleting an issue keeps the open editor and moves it to the revision the server stored', () => {
  const page = chart();
  page.remove('43');
  assert.equal(page.body(0).get('method'), 'issueDelete');
  assert.equal(page.body(0).get('caseIssueId'), '43:743', 'the issue, and the diagnosis that the page shows for it');
  assert.equal(page.body(0).get('preserveEditor'), 'true', 'the answer has to be an editor, not a closed note');
  page.answer(0, '600');

  assert.equal(page.context.caseNote, 'caseNote_note600');
  assert.equal(page.find('caseNote_note600'), page.editor, 'the same text field continues');
  assert.equal(page.form.noteId.value, '600', 'later drafts, saves and signatures name the stored revision');
  assert.ok(page.find('sig600') && page.find('n600') && !page.find('sig501'));
  assert.equal(page.context.origCaseNote, 'FAKE saved text and an addendum', 'the deletion saved this text');
  assert.equal(page.context.noteIssuesChanged, false);
  assert.deepEqual(page.alerts, []);
});

test('what is typed or chosen while the issue is being deleted stays unsaved', () => {
  const page = chart();
  page.remove('43');
  page.editor.value += ', typed meanwhile';
  page.find('encTypeSelect501').value = 'telephone encounter with client';
  page.find('observationDate').value = '23-Dec-2026 09:00';
  page.boxes()[1].checked = true;
  page.answer(0, '600');

  assert.equal(page.editor.value, 'FAKE saved text and an addendum, typed meanwhile');
  assert.equal(page.context.origCaseNote, 'FAKE saved text and an addendum', 'only the submitted text was saved');
  assert.equal(page.find('encTypeSelect600').value, 'telephone encounter with client');
  assert.equal(page.find('observationDate').value, '23-Dec-2026 09:00');
  assert.equal(page.context.origObservationDate, '24-Dec-2026 09:00');
  assert.equal(page.boxes()[1].checked, true);
  assert.equal(page.context.noteIssuesChanged, true, 'leaving the note must still ask about these choices');
});

test('choices the deletion itself saved are no longer unsaved', () => {
  const page = chart();
  page.boxes()[1].checked = true;
  page.context.noteIssuesChanged = true;
  page.remove('43');
  page.answer(0, '600');
  assert.equal(page.context.noteIssuesChanged, false);
});

test('a Save and a change of note chosen during the deletion continue on the renamed editor', () => {
  let page = chart(); let saved = null;
  page.remove('43');
  assert.equal(page.context.deferNoteSaveUntilIssues(() => { saved = page.form.noteId.value; }), true);
  page.answer(0, '600');
  assert.equal(saved, '600');
  assert.deepEqual(page.alerts, []);

  page = chart(); const closed = [];
  page.context.finishChangeToView = id => closed.push(id);
  page.remove('43');
  assert.equal(page.context.changeToView('caseNote_note501'), false);
  page.answer(0, '600');
  assert.deepEqual(closed, ['caseNote_note600'], 'the open note is closed, not taken for one that is already gone');
});

test('an issue change chosen during the deletion is sent for the stored revision', () => {
  const page = chart();
  page.remove('43');
  page.change('41', 'major', 'true');
  page.context.ajaxUpdateIssues('edit', 'sig501', true);
  page.answer(0, '600');
  assert.equal(page.updates.length, 2);
  assert.equal(page.updates[1].target, 'sig600');
  assert.equal(page.body(1).get('noteId'), '600');
  page.answer(1);
  assert.equal(page.updates[2].target, 'sig600');
  page.remove('42');
  page.answer(2);
  page.answer(3, '601');
  // A refresh whose own first request started before both deletions still finds the editor.
  page.context.ajaxUpdateIssues('edit', 'sig501', true);
  assert.equal(page.updates[4].target, 'sig601');
  assert.equal(page.form.noteId.value, '601');
  assert.deepEqual(page.alerts, []);
});

test('no draft is sent while the deletion runs, and autosave goes on afterwards', () => {
  for (const [status, lost, expected] of [[200, false, true], [409, false, true], [409, true, false]]) {
    const page = chart();
    page.change('41', 'major', 'true');
    page.remove('43');
    assert.deepEqual(page.timers, [], 'a deletion still waiting for its turn does not stop autosave');
    page.answer(0);
    assert.deepEqual(page.timers, ['paused before request 2']);
    if (lost) page.context.lostNoteLock = true;
    let savedAfter = null;
    page.context.deferNoteSaveUntilIssues(() => { savedAfter = page.timers.length; });
    page.answer(1, '600', { status });
    assert.deepEqual(page.timers.slice(1), expected ? ['running'] : []);
    if (status === 200) assert.equal(savedAfter, 2, 'a waiting Save starts last, so that it can stop autosave itself');
  }
});

test('autosave goes on as soon as the deletion is answered, even if the side panels never are', () => {
  const page = chart();
  page.addElement({ id: 'unresolvedIssues' });
  const panels = [];
  page.context.loadDiv = (id, url, side, done) => panels.push(done);
  page.remove('43');
  page.answer(0, '600');
  assert.equal(panels.length, 1);
  assert.deepEqual(page.timers, ['paused before request 1', 'running']);
  assert.equal(page.form.noteId.value, '600', 'the next draft is for the stored revision');
  panels[0](true);
  assert.equal(page.timers.length, 2, 'the panels do not start a second timer');
});

test('a refused deletion leaves the editor, its revision and its unsaved text as they were', () => {
  const page = chart();
  page.context.noteIssuesChanged = true;
  page.remove('43');
  page.answer(0, '600', { status: 409 });
  assert.equal(page.context.caseNote, 'caseNote_note501');
  assert.equal(page.form.noteId.value, '501');
  assert.equal(page.context.origCaseNote, 'FAKE saved text');
  assert.equal(page.context.noteIssuesChanged, true);
  assert.deepEqual(page.alerts, ['409 issue update failed']);
});

for (const [name, act] of [
  ['status change', page => page.change('41', 'major', 'true')],
  ['deletion', page => page.remove('43')],
  ['replacement', page => page.context.ajaxUpdateIssues('ajaxChangeDiagnosis', 'sig501')],
]) {
  test(`a ${name} refused for issues that have changed says so and loads the list again`, () => {
    const page = chart();
    page.boxes()[1].checked = true;
    page.find('observationDate').value = '23-Dec-2026 09:00';
    page.context.noteIssuesChanged = true;
    act(page);
    page.answer(0, '', { status: 409, issuesChanged: 'true' });
    assert.deepEqual(page.alerts, ['the issues have changed']);
    assert.equal(page.updates.length, 2);
    assert.equal(page.body(1).get('method'), 'edit');
    assert.equal(page.body(1).get('noteId'), '501');
    assert.equal(page.body(1).get('forceNote'), 'true', 'exactly the open note');
    assert.equal(page.body(1).get('preserveIssueEditor'), 'true', 'its draft stays');

    page.answer(1);
    assert.equal(page.editor.value, 'FAKE saved text and an addendum');
    assert.equal(page.boxes()[1].checked, true, 'a tick that is not saved yet');
    assert.equal(page.find('observationDate').value, '23-Dec-2026 09:00');
    assert.equal(page.context.noteIssuesChanged, true);
    let saved = 0;
    if (!page.context.deferNoteSaveUntilIssues(() => { saved += 1; })) saved += 1;
    assert.equal(saved, 1, 'the next Save does not wait for another load');
    assert.equal(page.updates.length, 2);
    assert.deepEqual(page.alerts, ['the issues have changed'], 'said once');
  });
}

test('a tick stays with its issue when the loaded list has one issue less and another diagnosis', () => {
  const page = chart('501', [['41', '741', true], ['42', '742', false], ['44', '744', false]]);
  page.boxes()[1].checked = true;
  page.change('44', 'major', 'true');
  page.answer(0, '', { status: 409, issuesChanged: 'true' });
  // Another clinician has deleted 41, and has given 42 another diagnosis. The saved note does not have 42 yet.
  page.answer(1, '', { list: [['42', '799', false], ['44', '744', false]] });

  assert.deepEqual(page.boxes().map(entry => [entry.getAttribute('data-issue-id'),
    entry.getAttribute('data-catalog-issue-id'), entry.checked]), [['42', '799', true], ['44', '744', false]]);
  assert.deepEqual(page.alerts, ['the issues have changed'], 'the user is asked to look at the list');
});

test('the list is loaded once after a refusal, and a failure of that load is reported', () => {
  const page = chart();
  page.change('41', 'major', 'true');
  page.answer(0, '', { status: 409, issuesChanged: 'true' });
  page.answer(1, '', { status: 409, issuesChanged: 'true' });
  assert.equal(page.updates.length, 2);
  assert.deepEqual(page.alerts, ['the issues have changed', '409 save refused']);
});

test('deleting an issue from a note that was never saved keeps it a new, unsaved note', () => {
  const page = chart('01');
  page.context.noteIssuesChanged = true;
  page.remove('43');
  page.answer(0);
  assert.equal(page.context.caseNote, 'caseNote_note01');
  assert.equal(page.form.noteId.value, '0');
  assert.equal(page.context.origCaseNote, 'FAKE saved text');
  assert.equal(page.context.noteIssuesChanged, true);
  assert.deepEqual(page.alerts, []);
});
