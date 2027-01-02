/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// A chart window that closes tells the server to let go of the editor it kept for it, but only when the
// editor holds nothing unsaved and no window opened from the chart can still use it.
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');

const EDITOR = '6f0c7e1a-1111-4222-8333-00000000000a.2';

function block(from, to) {
  const start = source.indexOf(from); const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `missing source between ${from} and ${to}`);
  return source.slice(start, end);
}

function chart(changes = {}) {
  const beacons = []; const listeners = {};
  const fields = { caseNote_note0: { value: 'FAKE note' }, observationDate: { value: '24-Dec-2026 10:00' } };
  const named = { encounterDraftEditor: { value: EDITOR }, releaseEditor: { value: 'false' } };
  const form = { ...named, elements: named, method: {}, ajax: {}, chain: {}, includeIssue: {}, noteId: { value: '0' }, submit() { this.submitted = true; } };
  const context = {
    window: { addEventListener: (type, listener) => { listeners[type] = listener; } }, URLSearchParams, Blob,
    document: { forms: { caseManagementEntryForm: form, caseManagementViewForm: { method: {} } } },
    navigator: { sendBeacon: (url, body) => { beacons.push({ url, body }); return true; } },
    CarlosAjax: { getCsrfToken: () => 'FAKE+csrf' }, $: id => fields[id], $F: id => fields[id].value,
    jQuery: () => ({ each() {} }), clearAutoSaveTimer() {},
    ctx: '/carlos', chartContext: 'token-1', demographicNo: '123', providerNo: '9', caseNote: 'caseNote_note0',
    needToReleaseLock: true, measurementWindows: [], openWindows: {}, noteIssuesChanged: false,
    origCaseNote: 'FAKE note', origObservationDate: '24-Dec-2026 10:00',
  };
  vm.createContext(context);
  vm.runInContext(chartActionUrlSource(source), context);
  vm.runInContext(block('    function onClosing() {', '    var numMenus = 3;'), context);
  vm.runInContext(block('    function submitNotePage(', '    var changeIssueMsg;'), context);
  Object.assign(context, changes.context); Object.assign(fields, changes.fields);
  if (changes.editor !== undefined) named.encounterDraftEditor.value = changes.editor;
  const sent = async () => Promise.all(beacons.map(async beacon => ({ url: beacon.url,
    fields: Object.fromEntries(new URLSearchParams(beacon.body instanceof URLSearchParams ? beacon.body : await beacon.body.text())) })));
  return { context, form, close: (event = { persisted: false }) => listeners.pagehide(event), sent };
}

const cleanups = async page => (await page.sent()).filter(beacon => beacon.url.startsWith('/carlos/CaseManagementEntryReleaseEditor?'));

test('closing an unchanged chart releases its lock and its editor', async () => {
  const page = chart();
  page.close();
  assert.deepEqual(await page.sent(), [
    { url: '/carlos/CaseManagementEntryReleaseNoteLock?chartContext=token-1',
      fields: { providerNo: '9', demographicNo: '123', noteId: '0', 'CSRF-TOKEN': 'FAKE+csrf' } },
    { url: '/carlos/CaseManagementEntryReleaseEditor?chartContext=token-1',
      fields: { demographicNo: '123', encounterDraftEditor: EDITOR, 'CSRF-TOKEN': 'FAKE+csrf' } },
  ]);
});

test('an editor whose popup windows are all closed again is released', async () => {
  const page = chart({ context: { openWindows: { rx: { closed: true }, blocked: null } } });
  page.close();
  assert.equal((await cleanups(page)).length, 1);
});

for (const [name, changes, event] of [
  ['with unsaved text', { fields: { caseNote_note0: { value: 'FAKE note and more' } } }],
  ['with a changed encounter date', { fields: { observationDate: { value: '23-Dec-2026 10:00' } } }],
  ['with changed issues', { context: { noteIssuesChanged: true } }],
  ['while a window opened from it can still use the editor', { context: { openWindows: { rx: { closed: false } } } }],
  ['into the browser cache, where it can come back', {}, { persisted: true }],
  ['without a name for its editor', { editor: '' }],
  ['before an editor was opened', { fields: { caseNote_note0: undefined } }],
]) {
  test(`a chart that closes ${name} keeps its editor`, async () => {
    const page = chart(changes);
    page.close(event);
    assert.deepEqual(await cleanups(page), []);
  });
}

for (const [name, openWindows, asked] of [
  ['asks the save to release the editor', { rx: { closed: true } }, 'true'],
  ['keeps the editor for a window that is still open', { rx: { closed: false } }, 'false'],
]) {
  test(`Sign & Save ${name}, and the closing page sends nothing more`, async () => {
    const page = chart({ context: { openWindows } });
    page.context.submitNotePage('saveAndExit', '');
    assert.equal(page.form.submitted, true);
    assert.equal(page.form.elements.releaseEditor.value, asked);
    page.close();
    assert.deepEqual(await page.sent(), []);
  });
}
