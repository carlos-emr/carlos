#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');
const chartHelper = chartActionUrlSource(source);
const handler = source.match(/    function showHistory\(noteId, event\) \{[\s\S]*?\n    \}/)[0];
for (const [patient, note] of [['101', '501'], ['101&noteId=999', '501&demographicNo=999']]) {
  test(`history link carries separate patient and note values: ${patient}`, () => {
    let opened;
    const event = {};
    let stopped;
    const sandbox = {ctx: '/carlos', chartContext: '', demographicNo: patient, Event: {stop: value => { stopped = value; }},
      window: {open: url => { opened = url; }}};
    vm.createContext(sandbox);
    vm.runInContext(chartHelper + handler, sandbox);
    assert.equal(sandbox.showHistory(note, event), false);
    assert.equal(stopped, event);
    const url = new URL(opened, 'https://example.invalid');
    assert.equal(url.pathname, '/carlos/CaseManagementEntryNoteHistory');
    assert.deepEqual([...url.searchParams], [['noteId', note], ['demographicNo', patient]]);
  });
}

const ticklerSource = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/ticklerNoteDialog.js'), 'utf8');
for (const [patient, note] of [['101', '501'], ['101&noteId=999', '501&demographicNo=999']]) {
  test(`tickler history carries the dialog patient and note: ${patient}`, () => {
    const elements = {
      tickler_note_demographicNo: {value: patient},
      tickler_note_noteId: {value: ''},
      tickler_note_revision_url: {setAttribute(name, value) { this[name] = value; }},
    };
    let opened;
    const sandbox = {document: {getElementById: id => elements[id]}, window: {open: url => { opened = url; }}};
    vm.createContext(sandbox);
    vm.runInContext(ticklerSource, sandbox);
    sandbox.applyTicklerNoteFields({noteId: note}, '/carlos');
    assert.equal(elements.tickler_note_noteId.value, note);
    vm.runInContext(`(function() { ${elements.tickler_note_revision_url.onclick} })()`, sandbox);
    const url = new URL(opened, 'https://example.invalid');
    assert.equal(url.pathname, '/carlos/CaseManagementEntryNoteHistory');
    assert.deepEqual([...url.searchParams], [['noteId', note], ['demographicNo', patient]]);
  });
}

function ticklerConflictFixture() {
  const elements = {
    tickler_note_demographicNo: {value: '101'},
    tickler_note_ticklerNo: {value: '42'},
    tickler_note_noteId: {value: '501'},
    tickler_note: {value: 'Unsaved draft'},
    tickler_note_saved: {value: ''},
    tickler_note_conflict: {hidden: true},
    tickler_note_revision_url: {setAttribute() {}},
  };
  const requests = [];
  const sandbox = {document: {getElementById: id => elements[id]}, jQuery: {ajax: options => requests.push(options)}};
  vm.createContext(sandbox);
  vm.runInContext(ticklerSource, sandbox);
  return {elements, requests, sandbox};
}

for (const changeTickler of [false, true]) {
  test(`tickler conflict reload preserves the draft${changeTickler ? ' after switching charts' : ''}`, () => {
    const {elements, requests, sandbox} = ticklerConflictFixture();
    sandbox.reloadTicklerNoteAfterConflict('/carlos', () => assert.fail('A valid conflict revision was rejected'));
    const [request] = requests;
    assert.equal(request.url, '/carlos/CaseManagementEntryTicklerNote');
    assert.equal('method' in request.data, false);
    assert.equal(request.data.ticklerNo, '42');
    assert.equal(request.data.demographicNo, '101');
    if (changeTickler) elements.tickler_note_ticklerNo.value = '43';
    request.success({noteId: '502', note: 'Current saved text'});

    assert.equal(elements.tickler_note.value, 'Unsaved draft');
    assert.equal(elements.tickler_note_noteId.value, changeTickler ? '501' : '502');
    assert.equal(elements.tickler_note_saved.value, changeTickler ? '' : 'Current saved text');
    assert.equal(elements.tickler_note_conflict.hidden, changeTickler);
  });
}

test('a failed tickler reload clears the previous comparison and preserves the draft', () => {
  const {elements, requests, sandbox} = ticklerConflictFixture();
  let failures = 0;
  const onFailure = () => { failures++; };
  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  requests[0].success({noteId: '502', note: 'Earlier saved text'});
  assert.equal(elements.tickler_note_conflict.hidden, false);

  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  assert.equal(elements.tickler_note_conflict.hidden, true);
  assert.equal(elements.tickler_note_saved.value, '');
  requests[1].error();
  assert.equal(failures, 1);
  assert.equal(elements.tickler_note.value, 'Unsaved draft');
  assert.equal(elements.tickler_note_noteId.value, '502');
});

test('an earlier tickler reload cannot overwrite the latest comparison', () => {
  const {elements, requests, sandbox} = ticklerConflictFixture();
  const onFailure = () => assert.fail('A valid conflict revision was rejected');
  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  requests[0].success({noteId: '502', note: 'Earlier saved text'});
  assert.equal(elements.tickler_note_conflict.hidden, true);
  requests[1].success({noteId: '503', note: 'Latest saved text'});

  assert.equal(elements.tickler_note.value, 'Unsaved draft');
  assert.equal(elements.tickler_note_noteId.value, '503');
  assert.equal(elements.tickler_note_saved.value, 'Latest saved text');
  assert.equal(elements.tickler_note_conflict.hidden, false);
});
