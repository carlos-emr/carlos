/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * New Note while the chart's notes are still loading, or after they failed to load, must open one working
 * editor: empty, with its draft saved, and never beside a second one whose text Save would join to it.
 * Runs the production page and scripts in a browser against a stand-in server.
 */
const {after, before, test} = require('node:test');
const assert = require('node:assert/strict');
const { launchTestChromium } = require('./lib/test-chromium');
const {openChart, chartNotesPanel, firstNotes, olderNotes, noteIssues, messages} = require('./lib/echart-notes-page');
const { noteOperation } = require('./lib/chart-note-addresses');

const QUESTION = 'FAKE unsaved note warning';
const HIDDEN_DRAFT = messages['encounter.hiddenDraftWarning.msg'];
const LOADED = {body: firstNotes()};
const OLDER = {body: olderNotes()};
let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/** Opens the chart; `notes` holds the answers to the requests for its notes, the last one for all further ones. */
async function chart(notes, options = {}) {
  const opened = await openChart(browser, {
    ...options,
    notes: async () => {
      const answer = notes.length > 1 ? notes.shift() : notes[0];
      return typeof answer === 'function' ? answer() : answer;
    },
    entry: options.entry || ((params, query, path) => {
      if (noteOperation(path) === 'saveBeforeSwitch') return {body: noteIssues('777', params.get('nId'))};
      if (params.get('ajaxview')) return {body: chartNotesPanel()};
      return {body: noteOperation(path) === 'edit' ? noteIssues(params.get('newNoteIdx')) : ''};
    }),
  });
  opened.editors = opened.page.locator('#encMainDiv textarea[name="caseNote_note"]');
  opened.failure = opened.page.locator('#notesLoadFailed');
  opened.retry = opened.page.getByRole('button', {name: messages['encounter.Index.btnRetryLoadNotes'], exact: true});
  opened.newNote = () => opened.page.locator('#newNoteImg').click();
  opened.sent = operation => opened.requests.filter(({path}) => noteOperation(path) === operation);
  opened.loadAll = () => opened.page.locator('[data-note-action="all"]').click();
  opened.pages = () => opened.requests.filter(({path}) => path === '/CaseManagementViewNotesPage');
  opened.asked = () => opened.pages().map(({params}) => `${params.get('offset')}/${params.get('numToReturn')}`);
  opened.until = async condition => {
    const end = Date.now() + 10000;
    while (!condition()) {
      if (Date.now() > end) throw new Error(`timed out waiting for ${condition}`);
      await opened.page.waitForTimeout(20);
    }
  };
  return opened;
}

/** An answer that waits until `release(answer)`. */
function held() {
  let release;
  const answer = new Promise(resolve => { release = resolve; });
  return {answer: () => answer, release};
}

async function openNewNote(opened) {
  await opened.newNote();
  await opened.editors.waitFor();
  await opened.page.locator('#observationDate').waitFor();
}

for (const [what, answer] of [['was dropped', null], ['failed on the server', {status: 500, body: 'FAKE error'}]]) {
  test(`after a load that ${what}, New Note opens an empty editor that saves its draft`, async () => {
    const opened = await chart([answer]);
    await opened.failure.waitFor();
    await opened.newNote();
    await opened.editors.waitFor();
    assert.equal(await opened.editors.inputValue(), '');
    await opened.editors.pressSequentially('FAKE dizziness');
    await opened.until(() => opened.sent('saveDraft').length > 0);
    assert.equal(opened.sent('saveDraft')[0].params.get('note'), 'FAKE dizziness');
    assert.deepEqual(opened.dialogs, []);
    assert.deepEqual(opened.errors, []);
    await opened.page.close();
  });
}

test('New Note during a slow load waits for the notes and uses the new note the chart opens', async () => {
  const slow = held();
  const opened = await chart([slow.answer]);
  await opened.newNote();
  await opened.newNote();
  assert.equal(await opened.editors.count(), 0, 'no editor opens before the notes');

  slow.release(LOADED);
  await opened.editors.first().waitFor();
  await opened.page.waitForTimeout(300);
  assert.equal(await opened.editors.count(), 1);
  assert.equal(await opened.editors.getAttribute('id'), 'caseNote_note0');
  assert.equal(await opened.editors.evaluate(editor => editor === document.activeElement), true);
  assert.deepEqual(opened.dialogs, []);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('New Note during a slow load opens a new note when the chart opens an earlier unsigned one', async () => {
  const slow = held();
  const opened = await chart([slow.answer]);
  await opened.newNote();
  slow.release({body: firstNotes({id: '640', text: 'FAKE unsigned note'})});

  await opened.page.locator('#caseNote_note01').waitFor();
  assert.equal(await opened.editors.count(), 1, 'the earlier note is closed again');
  assert.match(await opened.page.locator('#n640').innerText(), /FAKE unsigned note/);
  assert.deepEqual(opened.dialogs, []);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('New Note during a slow load that then fails opens an empty editor', async () => {
  const slow = held();
  const opened = await chart([slow.answer]);
  await opened.newNote();
  slow.release(null);

  await opened.editors.waitFor();
  assert.equal(await opened.editors.inputValue(), '');
  assert.equal(await opened.failure.isVisible(), true);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('a new note is not opened in a chart that closes because its note is open in another window', async () => {
  const slow = held();
  const opened = await chart([slow.answer], {confirm: false});
  await opened.newNote();
  slow.release({body: firstNotes().replace('data-same-user="false"', 'data-same-user="true"')});

  await opened.until(() => opened.dialogs.length > 0);
  await opened.page.waitForTimeout(300).catch(() => {});
  if (!opened.page.isClosed()) {
    assert.equal(await opened.page.locator('#caseNote_note01').count(), 0);
  }
  assert.deepEqual(opened.errors, []);
});

/*
 * A chart that opens on the provider's unsaved text brings it with the first notes. While they are missing, nothing on
 * the page shows that text, and a clinic with programs keeps one draft for each patient.
 */
test('New Note asks before it leaves an unsaved text that the failed load did not show', async () => {
  const opened = await chart([null, {body: firstNotes({text: 'FAKE earlier text'})}], {draftId: '91', confirm: false});
  await opened.failure.waitFor();
  await opened.newNote();

  assert.deepEqual(opened.dialogs, [HIDDEN_DRAFT]);
  await opened.page.waitForTimeout(300);
  assert.equal(await opened.editors.count(), 0);
  assert.deepEqual(opened.sent('edit'), [], 'the server would remove the draft');
  assert.equal(await opened.page.locator('[name="encounterDraftId"]').inputValue(), '91');

  await opened.retry.click();
  await opened.editors.waitFor();
  assert.equal(await opened.editors.inputValue(), 'FAKE earlier text');
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('New Note asks the same when it waited for a load that then fails', async () => {
  const slow = held();
  const opened = await chart([slow.answer], {draftId: '91', confirm: false});
  await opened.newNote();
  assert.deepEqual(opened.dialogs, []);
  slow.release(null);

  await opened.failure.waitFor();
  await opened.page.waitForTimeout(300);
  assert.deepEqual(opened.dialogs, [HIDDEN_DRAFT]);
  assert.equal(await opened.editors.count(), 0);
  assert.deepEqual(opened.sent('edit'), []);
  await opened.page.close();
});

test('a new note does not replace the unsaved text it leaves', async () => {
  // The answer that would give the editor a draft of its own never comes.
  const opened = await chart([null], {
    draftId: '91', entry: (params, query, path) => noteOperation(path) === 'edit' ? new Promise(() => {}) : {body: ''},
  });
  await opened.failure.waitFor();
  await opened.newNote();
  await opened.editors.waitFor();
  assert.deepEqual(opened.dialogs, [HIDDEN_DRAFT]);
  await opened.editors.pressSequentially('FAKE dizziness');
  await opened.until(() => opened.sent('saveDraft').length > 0);
  assert.equal(opened.sent('saveDraft')[0].params.get('note'), 'FAKE dizziness');
  assert.equal(opened.sent('saveDraft')[0].params.get('encounterDraftId'), '');
  await opened.page.close();
});

for (const [name, press] of [
  ['Retry', opened => opened.retry.click()],
  ['Load All Notes', opened => opened.loadAll()],
]) {
  test(`${name} saves the open new note before the notes come`, async () => {
    const opened = await chart([null, {body: firstNotes({id: '777', text: 'FAKE dizziness'})}, OLDER]);
    await opened.failure.waitFor();
    await openNewNote(opened);
    await opened.editors.pressSequentially('FAKE dizziness');
    await press(opened);

    await opened.page.locator('#n501').waitFor();
    assert.deepEqual(opened.dialogs, [QUESTION]);
    assert.equal(opened.sent('saveBeforeSwitch').length, 1);
    assert.equal(opened.sent('saveBeforeSwitch')[0].params.get('noteTxt'), 'FAKE dizziness');
    const reload = opened.requests.find(({params}) => params.get('ajaxview'));
    assert.equal(reload.params.get('previousNoteId'), '777', 'the server is told which note the chart leaves');
    assert.equal(await opened.editors.count(), 1, 'one editor');
    assert.equal(await opened.editors.inputValue(), 'FAKE dizziness');
    assert.equal(await opened.failure.isVisible(), false);
    if (name === 'Load All Notes') await opened.page.locator('#n400').waitFor();
    assert.deepEqual(opened.asked(), name === 'Retry' ? ['0/20', '0/20'] : ['0/20', '0/20', '20/1000000']);
    assert.deepEqual(opened.errors, []);
    await opened.page.close();
  });
}

test('Retry leaves everything as it is when the open new note is not to be saved yet', async () => {
  const opened = await chart([null, LOADED], {confirm: false});
  await opened.failure.waitFor();
  await openNewNote(opened);
  await opened.editors.pressSequentially('FAKE dizziness');
  await opened.retry.click();

  assert.deepEqual(opened.dialogs, [QUESTION]);
  await opened.page.waitForTimeout(300);
  assert.equal(await opened.editors.inputValue(), 'FAKE dizziness');
  assert.equal(await opened.failure.isVisible(), true);
  assert.equal(opened.pages().length, 1);
  await opened.page.close();
});

test('Retry replaces a new note without any text', async () => {
  const opened = await chart([null, LOADED]);
  await opened.failure.waitFor();
  await openNewNote(opened);
  await opened.retry.click();

  await opened.page.locator('#n501').waitFor();
  assert.deepEqual(opened.dialogs, []);
  assert.equal(opened.sent('saveBeforeSwitch').length, 0);
  assert.equal(await opened.editors.count(), 1);
  assert.equal(await opened.editors.getAttribute('id'), 'caseNote_note0');
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('the notes do not load by themselves behind an open new note', async () => {
  const opened = await chart([null, LOADED]);
  await opened.failure.waitFor();
  await openNewNote(opened);
  await opened.page.locator('#encMainDivWrapper').evaluate(pane => {
    pane.style.cssText = 'flex: none; height: 40px; overflow: auto';
    pane.scrollTop = 0;
  });
  await opened.page.waitForTimeout(2500);
  assert.equal(opened.pages().length, 1);
  assert.equal(await opened.editors.count(), 1);
  await opened.page.close();
});

test('Load All Notes during a slow load brings all notes, and the first ones keep a working editor', async () => {
  const slow = held();
  const opened = await chart([slow.answer, OLDER]);
  await opened.loadAll();
  assert.deepEqual(opened.asked(), ['0/20']);
  slow.release(LOADED);

  await opened.page.locator('#n400').waitFor();
  assert.deepEqual(opened.asked(), ['0/20', '20/1000000']);
  assert.equal(await opened.editors.count(), 1);
  await opened.editors.pressSequentially('FAKE dizziness');
  await opened.until(() => opened.sent('saveDraft').length > 0);
  assert.match(opened.sent('saveDraft')[0].params.get('note'), /FAKE dizziness/);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('Load All Notes and New Note during a slow load both do their work', async () => {
  const slow = held();
  const opened = await chart([slow.answer, OLDER]);
  await opened.loadAll();
  await opened.newNote();
  slow.release({body: firstNotes({id: '640', text: 'FAKE unsigned note'})});

  await opened.page.locator('#n400').waitFor();
  await opened.page.locator('#caseNote_note01').waitFor();
  assert.equal(await opened.editors.count(), 1);
  assert.deepEqual(opened.asked(), ['0/20', '20/1000000']);
  assert.deepEqual(opened.dialogs, []);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('Load All Notes during a slow load that then fails brings all notes after Retry', async () => {
  const slow = held();
  const opened = await chart([slow.answer, LOADED, OLDER]);
  await opened.loadAll();
  slow.release(null);
  await opened.failure.waitFor();
  assert.deepEqual(opened.asked(), ['0/20'], 'nothing more is asked for by itself');
  await opened.retry.click();

  await opened.page.locator('#n400').waitFor();
  assert.deepEqual(opened.asked(), ['0/20', '0/20', '20/1000000']);
  assert.equal(await opened.failure.isVisible(), false);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('Load All Notes asks for nothing more when the chart has no notes', async () => {
  const slow = held();
  const opened = await chart([slow.answer, OLDER]);
  await opened.loadAll();
  slow.release({body: firstNotes().replace('data-size="1"', 'data-size="0"')});

  await opened.editors.waitFor();
  await opened.page.waitForTimeout(1500);
  assert.deepEqual(opened.asked(), ['0/20']);
  assert.deepEqual(opened.errors, []);
  await opened.page.close();
});

test('a truncated 200 with a parseable batch marker inserts nothing and Retry loads the complete batch', async () => {
  // The browser closes the marker div even if the JSP failed while writing its contents.
  const partial = firstNotes().slice(0, firstNotes().lastIndexOf('</div>'));
  const opened = await chart([{body: partial + '<p>FAKE error page</p>'}, LOADED]);
  try {
    await opened.failure.waitFor();
    assert.equal(await opened.page.locator('#encMainDiv .note').count(), 0);
    await opened.retry.click();
    await opened.editors.waitFor();
    assert.deepEqual(opened.asked(), ['0/20', '0/20']);
    assert.equal(await opened.page.locator('#txt501').count(), 1);
    assert.equal(await opened.failure.isVisible(), false);
    assert.deepEqual(opened.errors, []);
  } finally {
    await opened.page.close();
  }
});
