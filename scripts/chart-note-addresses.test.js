/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { NOTE_ADDRESSES, isLeavingBeacon, isNotePost, noteAddress, noteOperation } = require('./lib/chart-note-addresses');

const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');
const casemgmtWeb = path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/casemgmt/web');
const controller = ['CaseManagementEntryController.java', 'CaseManagementNoteLockController.java',
  'CaseManagementIssueController.java'].map(name => fs.readFileSync(path.join(casemgmtWeb, name), 'utf8')).join('\n');

test('the checks and the chart script send each request to the same address', () => {
  const listed = /const NOTE_ADDRESSES = Object\.freeze\((\{[^}]*\})\)/.exec(script)[1];
  const ofTheScript = Object.fromEntries([...listed.matchAll(/^\s*(\w+): "([^"]+)"/gm)].map(([, name, address]) => [name, address]));

  assert.equal(Object.keys(ofTheScript).length, 16);
  assert.deepEqual(Object.fromEntries(Object.entries(NOTE_ADDRESSES).slice(0, 16)), ofTheScript);
});

test('the note editor answers every address of the list, and has no other one', () => {
  const answered = [...controller.matchAll(/Mapping\(value = "(\/CaseManagementEntry\w*)", params = "!method"\)/g)].map(([, address]) => address);

  assert.deepEqual(answered.toSorted(), Object.values(NOTE_ADDRESSES).toSorted());
});

test('a request is told by its address, whatever its host, context path and query are', () => {
  for (const address of ['https://clinic.test/carlos/CaseManagementEntrySave', '/carlos/CaseManagementEntrySave?chartContext=x',
    'CaseManagementEntrySave#note']) {
    assert.equal(noteOperation(address), 'save');
  }
  for (const address of ['/carlos/CaseManagementEntrySaved', '/carlos/ViewCaseManagementEntrySave/other', '/carlos/casemgmt/ViewForward',
    'https://[bad/CaseManagementEntrySave']) {
    assert.equal(noteOperation(address), null);
  }
  const request = (method, url) => ({ method: () => method, url: () => url });
  assert.equal(isNotePost(request('POST', 'https://clinic.test/carlos/CaseManagementEntrySaveAndExit'), 'saveAndExit'), true);
  assert.equal(isNotePost(request('POST', 'https://clinic.test/carlos/CaseManagementEntrySaveAndExit'), 'save'), false);
  assert.equal(isNotePost(request('GET', 'https://clinic.test/carlos/CaseManagementEntrySave'), 'save'), false);
  assert.throws(() => noteAddress('ajaxsave'), /no address/);
  assert.throws(() => isNotePost(request('POST', '/'), 'ajaxsave'), /no address/);
});

test('only the requests of a window that closes count as its last ones', () => {
  assert.equal(isLeavingBeacon('/carlos/CaseManagementEntryReleaseNoteLock'), true);
  assert.equal(isLeavingBeacon('/carlos/CaseManagementEntryReleaseEditor'), true);
  assert.equal(isLeavingBeacon('/carlos/CaseManagementEntrySaveDraft'), false);
});
