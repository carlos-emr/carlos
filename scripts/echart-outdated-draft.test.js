/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Unsaved chart text goes for good only through the Discard button beside text typed for an older version
// of a note. Leaving the chart through Exit keeps the draft.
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

function chart({ draftId = '42', text = 'FAKE typed text' } = {}) {
  const alerts = []; const questions = []; const beacons = []; const requests = []; const events = [];
  const fields = { editor: { value: text }, observationDate: { value: 'today' } };
  const window = { location: { href: 'https://clinic.example/carlos/CaseManagementEntrySetUpMainEncounter' }, close: () => events.push('closed') };
  const context = {
    window, URL, Blob, demographicNo: '123', ctx: '/carlos', chartContext: 'token-1',
    caseNote: 'editor', origCaseNote: 'FAKE saved text', origObservationDate: 'today', noteIssuesChanged: false,
    noteSaveAwaitingConfirmation: false, heldNoteInsertions: [], noteSavingMessage: 'saving', lostNoteLock: false,
    document: { forms: { caseManagementEntryForm: { elements: { encounterDraftId: { value: draftId } } } } },
    $: id => fields[id], alert: message => alerts.push(message),
    confirm: message => { questions.push(message); return context.answer; }, answer: true,
    Event: { stop() {} }, clearAutoSaveTimer: () => events.push('autosave stopped'),
    navigator: { sendBeacon: (url, body) => { beacons.push({ url, body }); return true; } },
    CarlosAjax: { getCsrfToken: () => 'FAKE+csrf', request: (url, options) => requests.push({ url, options }) },
  };
  vm.createContext(context);
  vm.runInContext(chartActionUrlSource(source), context);
  vm.runInContext(block('    var closeWithoutSaveMsg;', '    // Bind each newly rendered editor'), context);
  vm.runInContext(block('    function saveAnsweredByAction(', '    function alertSessionEndedNotSaved('), context);
  context.closeWithoutSaveMsg = 'will be lost?';
  return { context, fields, alerts, questions, beacons, requests, events, click: install(context) };
}

const parameters = text => Object.fromEntries(new URLSearchParams(text));

test('Exit keeps the stored draft, whatever the provider answers', () => {
  const leaves = chart();
  leaves.click('close');
  assert.deepEqual(leaves.questions, ['will be lost?']);
  assert.deepEqual([leaves.beacons, leaves.requests], [[], []], 'the text waits for the next visit (#1873)');
  assert.deepEqual(leaves.events, ['autosave stopped', 'closed']);

  const stays = chart();
  stays.context.answer = false;
  stays.click('close');
  assert.deepEqual([stays.beacons, stays.requests, stays.events], [[], [], []]);
});

// Press Discard through the page's own click listener. It hands the button on, so follow that object.
function pressDiscard(h) {
  const panel = { removed: false, remove() { this.removed = true; } };
  const pressed = { panel, button: null };
  h.click('discardDraft', {
    disabled: false, dataset: { noteAction: 'discardDraft', draftId: '42', confirm: 'discard?', failed: 'still kept' },
    matches() { pressed.button = this; return false; },
    closest: selector => selector === '[data-outdated-draft]' ? panel : null,
  });
  return pressed;
}

test('Discard deletes the outdated draft and then removes its text from the chart', () => {
  const h = chart();
  const { panel, button } = pressDiscard(h);
  assert.deepEqual(h.questions, ['discard?']);
  assert.equal(h.requests.length, 1);
  assert.equal(h.requests[0].url, '/carlos/CaseManagementEntryDiscardDraft?chartContext=token-1');
  assert.equal(h.requests[0].options.method, 'post');
  assert.deepEqual(parameters(h.requests[0].options.postBody),
    { demographicNo: '123', encounterDraftId: '42' });
  assert.equal(panel.removed, false, 'the text stays until the server answered');
  assert.equal(button.disabled, true);
  h.requests[0].options.onSuccess({ status: 200, responseURL: 'https://clinic.example/carlos/CaseManagementEntryDiscardDraft?chartContext=token-1' });
  assert.equal(panel.removed, true);
  assert.deepEqual(h.alerts, []);
  assert.equal(h.fields.editor.value, 'FAKE typed text', 'the open note is untouched');
});

test('Discard sends nothing when the provider changes their mind', () => {
  const h = chart();
  h.context.answer = false;
  const { panel, button } = pressDiscard(h);
  assert.deepEqual([h.requests.length, panel.removed, button.disabled], [0, false, false]);
});

for (const [name, answer] of [
  ['refused', options => options.onFailure({ status: 403 })],
  ['answered by the sign-in page', options => options.onSuccess({ status: 200, responseURL: 'https://clinic.example/carlos/index' })],
]) {
  test(`Discard keeps the text on screen when it was ${name}`, () => {
    const h = chart();
    const { panel, button } = pressDiscard(h);
    assert.equal(button.disabled, true);
    answer(h.requests[0].options);
    assert.equal(panel.removed, false);
    assert.equal(button.disabled, false, 'it can be tried again');
    assert.deepEqual(h.alerts, ['still kept']);
  });
}
