/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/**
 * Where the chart sends the requests of its note editor. The first group is the list NOTE_ADDRESSES of
 * js/newCaseManagementView.js (chart-note-addresses.test.js compares them); the others are the addresses of the
 * boxes, the tickler page and the classic editor. None of them takes a field "method".
 */
const NOTE_ADDRESSES = Object.freeze({
  edit: '/CaseManagementEntry',
  takeNoteLock: '/CaseManagementEntryTakeNoteLock',
  moveNoteLock: '/CaseManagementEntryMoveNoteLock',
  renewNoteLock: '/CaseManagementEntryRenewNoteLock',
  releaseNoteLock: '/CaseManagementEntryReleaseNoteLock',
  releaseEditor: '/CaseManagementEntryReleaseEditor',
  save: '/CaseManagementEntrySave',
  saveBeforeSwitch: '/CaseManagementEntrySaveBeforeSwitch',
  saveAndExit: '/CaseManagementEntrySaveAndExit',
  saveDraft: '/CaseManagementEntrySaveDraft',
  discardDraft: '/CaseManagementEntryDiscardDraft',
  issueList: '/CaseManagementEntryIssueList',
  issueAssign: '/CaseManagementEntryIssueAssign',
  issueReplace: '/CaseManagementEntryIssueReplace',
  issueDelete: '/CaseManagementEntryIssueDelete',
  issueChange: '/CaseManagementEntryIssueChange',

  openChart: '/CaseManagementEntrySetUpMainEncounter',
  boxNoteSave: '/CaseManagementEntryIssueNoteSave',
  ticklerNoteSave: '/CaseManagementEntryTicklerNoteSave',
  restoreDraft: '/CaseManagementEntryRestoreDraft',
  addNewIssue: '/CaseManagementEntryAddNewIssue',
  issueSearch: '/CaseManagementEntryIssueSearch',
  issueAdd: '/CaseManagementEntryIssueAdd',
  changeDiagnosis: '/CaseManagementEntryChangeDiagnosis',
  changeDiagnosisSave: '/CaseManagementEntryChangeDiagnosisSave',
});

function noteAddress(operation) {
  if (!Object.hasOwn(NOTE_ADDRESSES, operation)) throw new Error(`The chart has no address for ${operation}`);
  return NOTE_ADDRESSES[operation];
}

/** The operation an address stands for, or null. The address can be a full URL or a path, with or without a query. */
function noteOperation(address) {
  let path;
  try {
    path = new URL(String(address), 'https://clinic.invalid/').pathname;
  } catch {
    return null;
  }
  return Object.keys(NOTE_ADDRESSES).find(operation => path.endsWith(NOTE_ADDRESSES[operation])) ?? null;
}

/** Whether a Playwright request is this POST of the note editor. */
function isNotePost(request, operation) {
  noteAddress(operation);
  return request.method() === 'POST' && noteOperation(request.url()) === operation;
}

/** What a chart window sends when it goes away. The browser reports such a request as aborted. */
function isLeavingBeacon(address) {
  return ['releaseNoteLock', 'releaseEditor'].includes(noteOperation(address));
}

/**
 * Opens the classic editor with a new note in a window of its own, as the classic chart does: by POST, because a new
 * note takes its lock and writes the row. The new window keeps `page` as its opener. The CSRFGuard client of `page`
 * adds the token when the form is sent.
 */
function openNewClassicNote(page, url, fields) {
  return page.evaluate(({ action, values, name }) => {
    window.open('', name);
    const form = document.createElement('form');
    form.method = 'post';
    form.action = action;
    form.target = name;
    for (const [field, value] of values) {
      const input = document.createElement('input');
      input.type = 'hidden';
      input.name = field;
      input.value = value;
      form.append(input);
    }
    document.body.append(form);
    form.submit();
    form.remove();
  }, { action: url, values: Object.entries({ ...fields, note_edit: 'new' }), name: `classic-note-${Date.now()}` });
}

module.exports = { NOTE_ADDRESSES, isLeavingBeacon, isNotePost, noteAddress, noteOperation, openNewClassicNote };
