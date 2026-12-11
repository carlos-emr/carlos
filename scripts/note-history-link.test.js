#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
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
    assert.equal(url.pathname, '/carlos/CaseManagementEntry');
    assert.deepEqual([...url.searchParams], [['method', 'notehistory'], ['noteId', note], ['demographicNo', patient]]);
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
    assert.equal(url.pathname, '/carlos/CaseManagementEntry');
    assert.deepEqual([...url.searchParams], [['method', 'notehistory'], ['noteId', note], ['demographicNo', patient]]);
  });
}

for (const changeTickler of [false, true]) {
  test(`tickler conflict reload preserves the draft${changeTickler ? ' after switching charts' : ''}`, () => {
    const elements = {
      tickler_note_demographicNo: {value: '101'},
      tickler_note_ticklerNo: {value: '42'},
      tickler_note_noteId: {value: '501'},
      tickler_note: {value: 'Unsaved draft'},
      tickler_note_saved: {value: ''},
      tickler_note_conflict: {hidden: true},
      tickler_note_revision_url: {setAttribute() {}},
    };
    let request;
    const sandbox = {document: {getElementById: id => elements[id]}, jQuery: {ajax: options => { request = options; }}};
    vm.createContext(sandbox);
    vm.runInContext(ticklerSource, sandbox);
    sandbox.reloadTicklerNoteAfterConflict('/carlos', () => assert.fail('A valid conflict revision was rejected'));
    assert.equal(request.url, '/carlos/CaseManagementEntry');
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
