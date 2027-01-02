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
const ticklerPages = [
  ['tickler/ticklerMain.jsp', 'js/tickler/ticklerMain.js'],
  ['tickler/ticklerDemoMain.jsp', 'js/tickler/ticklerDemoMain.js'],
];
function loadTicklerClickAction(scriptRel, name, onOpen) {
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp', scriptRel), 'utf8');
  const actions = {};
  vm.runInNewContext(script, {
    carlosPage: { start() {}, on(type, handlers) { if (type === 'click') Object.assign(actions, handlers); } },
    window: { open: onOpen },
  });
  assert.equal(typeof actions[name], 'function', `${scriptRel} registers ${name}`);
  return actions[name];
}
for (const [patient, note] of [['101', '501'], ['101&noteId=999', '501&demographicNo=999']]) {
  test(`tickler history carries the dialog patient and note: ${patient}`, () => {
    const elements = {
      tickler_note_demographicNo: {value: patient},
      tickler_note_noteId: {value: ''},
      tickler_note_revision_url: {setAttribute(name, value) { this[name] = value; }},
    };
    const sandbox = {document: {getElementById: id => elements[id]}};
    vm.createContext(sandbox);
    vm.runInContext(ticklerSource, sandbox);
    sandbox.applyTicklerNoteFields({noteId: note}, '/carlos');
    assert.equal(elements.tickler_note_noteId.value, note);
    assert.equal(elements.tickler_note_revision_url.onclick, undefined);
    const historyUrl = elements.tickler_note_revision_url['data-history-url'];
    assert.equal(elements.tickler_note_revision_url.href, historyUrl);
    const hrefUrl = new URL(historyUrl, 'https://example.invalid');
    assert.equal(hrefUrl.pathname, '/carlos/CaseManagementEntryNoteHistory');
    assert.deepEqual([...hrefUrl.searchParams], [['noteId', note], ['demographicNo', patient]]);

    for (const [jspRel, jsRel] of ticklerPages) {
      const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp', jspRel), 'utf8');
      assert.match(jsp, /id="tickler_note_revision_url"[^>]*data-on-click="tickler\.openNoteHistory"/, jspRel);
      assert.ok(jsp.indexOf('/js/carlosPage.js') >= 0 && jsp.indexOf('/js/carlosPage.js') < jsp.indexOf('/js/ticklerNoteDialog.js'),
        `${jspRel} must load carlosPage.js before ticklerNoteDialog.js`);
      let opened;
      let prevented = false;
      const openHistory = loadTicklerClickAction(jsRel, 'tickler.openNoteHistory', url => { opened = url; });
      openHistory({dataset: {historyUrl}}, {preventDefault() { prevented = true; }});
      assert.equal(prevented, true);
      const url = new URL(opened, 'https://example.invalid');
      assert.equal(url.pathname, '/carlos/CaseManagementEntryNoteHistory');
      assert.deepEqual([...url.searchParams], [['noteId', note], ['demographicNo', patient]]);
    }
  });
}

async function settlePromises() {
  for (let i = 0; i < 8; i++) await Promise.resolve();
}

function ticklerConflictFixture() {
  const elements = {
    tickler_note_demographicNo: {value: '101'},
    tickler_note_ticklerNo: {value: '42'},
    tickler_note_noteId: {value: '501'},
    tickler_note: {value: 'Unsaved draft'},
    tickler_note_saved: {value: ''},
    tickler_note_conflict: {hidden: true},
    tickler_note_revision_url: {setAttribute(name, value) { this[name] = value; }},
  };
  const requests = [];
  const sandbox = {
    document: {getElementById: id => elements[id]},
    carlosPage: {
      get: url => new Promise((resolve, reject) => {
        requests.push({
          url,
          success: data => resolve({json: () => Promise.resolve(data)}),
          error: err => reject(err || new Error('reload failed')),
        });
      }),
    },
  };
  vm.createContext(sandbox);
  vm.runInContext(ticklerSource, sandbox);
  return {elements, requests, sandbox};
}

for (const changeTickler of [false, true]) {
  test(`tickler conflict reload preserves the draft${changeTickler ? ' after switching charts' : ''}`, async () => {
    const {elements, requests, sandbox} = ticklerConflictFixture();
    sandbox.reloadTicklerNoteAfterConflict('/carlos', () => assert.fail('A valid conflict revision was rejected'));
    const [request] = requests;
    const url = new URL(request.url, 'https://example.invalid');
    assert.equal(url.pathname, '/carlos/CaseManagementEntryTicklerNote');
    assert.equal(url.searchParams.has('method'), false);
    assert.equal(url.searchParams.get('ticklerNo'), '42');
    assert.equal(url.searchParams.get('demographicNo'), '101');
    if (changeTickler) elements.tickler_note_ticklerNo.value = '43';
    request.success({noteId: '502', note: 'Current saved text'});
    await settlePromises();

    assert.equal(elements.tickler_note.value, 'Unsaved draft');
    assert.equal(elements.tickler_note_noteId.value, changeTickler ? '501' : '502');
    assert.equal(elements.tickler_note_saved.value, changeTickler ? '' : 'Current saved text');
    assert.equal(elements.tickler_note_conflict.hidden, changeTickler);
  });
}

test('a failed tickler reload clears the previous comparison and preserves the draft', async () => {
  const {elements, requests, sandbox} = ticklerConflictFixture();
  let failures = 0;
  const onFailure = () => { failures++; };
  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  requests[0].success({noteId: '502', note: 'Earlier saved text'});
  await settlePromises();
  assert.equal(elements.tickler_note_conflict.hidden, false);

  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  assert.equal(elements.tickler_note_conflict.hidden, true);
  assert.equal(elements.tickler_note_saved.value, '');
  requests[1].error();
  await settlePromises();
  assert.equal(failures, 1);
  assert.equal(elements.tickler_note.value, 'Unsaved draft');
  assert.equal(elements.tickler_note_noteId.value, '502');
});

test('an earlier tickler reload cannot overwrite the latest comparison', async () => {
  const {elements, requests, sandbox} = ticklerConflictFixture();
  const onFailure = () => assert.fail('A valid conflict revision was rejected');
  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  sandbox.reloadTicklerNoteAfterConflict('/carlos', onFailure);
  requests[0].success({noteId: '502', note: 'Earlier saved text'});
  await settlePromises();
  assert.equal(elements.tickler_note_conflict.hidden, true);
  requests[1].success({noteId: '503', note: 'Latest saved text'});
  await settlePromises();

  assert.equal(elements.tickler_note.value, 'Unsaved draft');
  assert.equal(elements.tickler_note_noteId.value, '503');
  assert.equal(elements.tickler_note_saved.value, 'Latest saved text');
  assert.equal(elements.tickler_note_conflict.hidden, false);
});
