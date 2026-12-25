/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// The Full/Quick chart reload (newCaseManagementView.js.jsp loadFullChart) rebuilds its request
// from the chart's opening parameters (assembleMainChartParams, encounterLayout.js). A chart the
// Rx paste flow opened on a note must not reopen that note after another one was selected.
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/encounterLayout.js'), 'utf8');
const start = source.indexOf('/*\n * The parameters the Full/Quick chart reload sends');
const end = source.indexOf('function reorderNavBarElements(', start);
assert.ok(start > 0 && end > start, 'assembleMainChartParams found');
const code = source.slice(start, end);

function chart(params, editorNoteId) {
  const metas = Object.entries(params).map(([key, content]) => ({dataset: {key}, content}));
  const document = {
    querySelectorAll: selector => (selector === 'meta[name="chart-param"]' ? metas : []),
    querySelector(selector) {
      const match = /^meta\[name="chart-param"\]\[data-key="([^"]+)"\]$/.exec(selector);
      return match ? metas.find(meta => meta.dataset.key === match[1]) || null : null;
    },
    forms: editorNoteId === undefined ? {} : {caseManagementEntryForm: {noteId: {value: editorNoteId}}},
  };
  const context = vm.createContext({document});
  vm.runInContext(code, context);
  return new URLSearchParams(context.assembleMainChartParams(false));
}

test('shouldReloadTheSelectedNote_whenAnotherNoteWasSelectedAfterTheRxFlow', () => {
  const params = chart({demographicNo: '2', noteId: '55', openingNote: 'true'}, '56');
  assert.deepEqual(params.getAll('noteId'), ['56']);
  // Exactly that note: openingNote would let the server put another version or a draft in its place.
  assert.deepEqual(params.getAll('forceNote'), ['true']);
  assert.equal(params.has('openingNote'), false);
  assert.equal(params.get('demographicNo'), '2');
  assert.equal(params.get('method'), 'edit');
});

test('shouldReopenTheOpeningNote_whenTheEditorStillHoldsIt', () => {
  const params = chart({demographicNo: '2', noteId: '55', openingNote: 'true'}, '55');
  assert.deepEqual(params.getAll('noteId'), ['55']);
  assert.deepEqual(params.getAll('openingNote'), ['true']);
  assert.equal(params.has('forceNote'), false);
});

test('shouldAskForNoParticularNote_whenANewNoteIsInTheEditor', () => {
  const params = chart({demographicNo: '2', noteId: '55', openingNote: 'true'}, '0');
  assert.equal(params.has('noteId'), false);
  assert.equal(params.has('openingNote'), false);
  assert.equal(params.has('forceNote'), false);
  assert.equal(params.get('demographicNo'), '2');
});

test('shouldSendTheOpeningParameters_whenTheChartWasNotOpenedOnANote', () => {
  const params = chart({demographicNo: '2', reason: 'FAKE follow-up'}, '56');
  assert.equal(params.has('noteId'), false);
  assert.equal(params.get('reason'), 'FAKE follow-up');
});

test('shouldKeepTheOpeningNote_withoutAnEditorForm', () => {
  const params = chart({demographicNo: '2', noteId: '55', openingNote: 'true'});
  assert.deepEqual(params.getAll('noteId'), ['55']);
});
