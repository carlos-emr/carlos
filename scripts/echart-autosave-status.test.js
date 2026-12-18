/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const modernSource = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
const legacySource = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp'), 'utf8');
const resourceSource = fs.readFileSync(path.join(__dirname, '../src/main/resources/oscarResources_en.properties'), 'utf8');
const recoveryMessage = /^encounter\.draftSaveConflict\.msg=(.*)$/m.exec(resourceSource)[1];
const labels = { noteLockLostLabel: 'Your note lock has been lost.', draftSavingLabel: 'Saving draft...', draftSaveFailedLabel: 'Draft failed; retrying.',
  draftSaveConflictLabel: recoveryMessage, draftSavedLabel: 'Draft saved',
  draftUnsavedChangesLabel: 'Draft has unsaved changes.',
  noteLockReleaseFailedLabel: 'Your note lock could not be released.' };
const renderLabels = source => source.replace(/\$\{carlos:forJavaScriptBlock\((\w+)\)\}/g,
  (_, key) => { assert.ok(labels[key]); return labels[key]; });

function statusElement() {
  return { textContent: 'Draft saved previously', attributes: {},
    setAttribute(name, value) { this.attributes[name] = value; } };
}

const ack = overrides => ({ status: 200, responseText: '',
  responseURL: 'https://clinic.example/CaseManagementEntry?chartContext=valid', ...overrides });
function unexpectedAcks(requestUrl) {
  const otherOrigin = new URL(requestUrl); otherOrigin.hostname = 'other.example';
  const changedQuery = new URL(requestUrl); changedQuery.searchParams.set('unexpected', 'changed');
  return [
    ['login HTML', { responseText: '<html><h1>Login</h1>clinician-secret</html>' }],
    ['an empty redirect to logout', { responseURL: 'https://clinic.example/logoutPage' }],
    ['another origin', { responseURL: otherOrigin.href }],
    ['a changed action query', { responseURL: changedQuery.href }],
    ['missing response bytes', { responseText: undefined }],
    ['an invalid final URL', { responseURL: 'http://[invalid' }],
  ];
}

function modern() {
  const status = statusElement();
  const editor = { value: 'Unsaved H&P + clinical text' };
  const requests = [];
  const timers = [];
  const intervals = [];
  const diagnostics = [];
  const elements = { editor, autosaveTime: status, observationDate: { value: 'today' } };
  const context = {
    caseNote: 'editor', noteEditRequest: 0, demographicNo: '101', case_program_id: '11',
    document: { getElementById: id => elements[id], forms: { caseManagementEntryForm: { noteId: { value: '0' } } } },
    $: id => elements[id], $F: id => elements[id].value,
    chartActionUrl: () => '/CaseManagementEntry?chartContext=valid',
    sanitizeElementByPattern() {}, CONTROL_CHAR_PATTERN_2: /x/,
    origCaseNote: 'saved', origObservationDate: 'today',
    URL, window: { location: { href: 'https://clinic.example/CaseManagementEntry' } },
    console: { error: (...args) => diagnostics.push(args) }, clearTimeout() {},
    setTimeout: fn => { timers.push(fn); return timers.length; },
    setInterval: (fn, delay) => { intervals.push({ fn, delay }); return intervals.length; },
    CarlosAjax: { request(url, options) {
      const request = { url, options, abort() { options.onFailure({ status: 0 }); options.onComplete(); } };
      requests.push(request); return request;
    } },
  };
  vm.createContext(context);
  // The note lock settling helpers that the save paths wait on (whenNoteLockSettled, noteLockIsSettling).
  vm.runInContext(modernSource.slice(modernSource.indexOf('    function advanceDraftEditor('),
    modernSource.indexOf('    function finishChangeToView(')), context);
  vm.runInContext(modernSource.slice(modernSource.indexOf('    var NOTE_LOCK_SETTLING_MAX_MS'), modernSource.indexOf("    // Whether this window's editor is open on note element")), context);
  // Checking the lock again after a late release asks the server; here that check ends at once.
  context.retakeNoteLockAfterLateRelease = (nId, done) => done();
  vm.runInContext(renderLabels(modernSource.slice(modernSource.indexOf('var month=new Array(12);'),
    modernSource.indexOf('    var unsavedNoteMsg;', modernSource.indexOf('var month=new Array(12);')))), context);
  context.msgDraftSaved = 'Draft saved';
  return { context, status, editor, requests, timers, intervals, elements, diagnostics };
}

/** Execute the real CarlosAjax request path and dispatch native XHR callbacks. */
function modernNativeAjax() {
  const h = modern();
  const nativeRequests = [];
  class NativeXhr {
    constructor() { this.timeout = 0; this.headers = {}; nativeRequests.push(this); }
    open(method, url, asynchronous) { this.method = method; this.url = url; this.asynchronous = asynchronous; }
    setRequestHeader(name, value) { this.headers[name] = value; }
    getResponseHeader(name) { return this.responseHeaders?.[name.toLowerCase()] ?? null; }
    getAllResponseHeaders() {
      return Object.entries(this.responseHeaders ?? {}).map(([name, value]) => `${name}: ${value}\r\n`).join('');
    }
    send(body) { this.body = body; }
    abort() { this.aborted = true; this.responseHeaders = null; }
    finish(response = ack()) { Object.assign(this, response); this.onload(); }
  }
  h.context.XMLHttpRequest = NativeXhr;
  h.context.document.querySelector = selector => selector === 'input[name="CSRF-TOKEN"]' ? { value: 'owned-csrf' } : null;
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/carlos-ajax.js'), 'utf8'), h.context);
  return { ...h, nativeRequests };
}

test('real CarlosAjax preserves response headers on a failed request', () => {
  const h = modernNativeAjax();
  let refusal;
  h.context.CarlosAjax.request('/carlos/CaseManagementEntry', {
    method: 'post',
    onFailure: response => { refusal = response; },
  });
  const xhr = h.nativeRequests[0];
  xhr.responseHeaders = { 'x-carlos-note-lock-lost': 'true' };
  xhr.finish({ status: 409, responseText: '' });
  assert.equal(refusal.getResponseHeader('X-Carlos-Note-Lock-Lost'), 'true');
  assert.equal(refusal.getResponseHeader('X-Missing-Header'), null);
});

test('real CarlosAjax gives onComplete the response headers after onFailure aborts the native request', () => {
  const h = modernNativeAjax();
  const values = [];
  const xhr = h.context.CarlosAjax.request('/carlos/CaseManagementEntry', {
    method: 'post',
    onFailure: response => {
      values.push(response.getResponseHeader('X-Carlos-Note-Lock-Lost'));
      xhr.abort();
    },
    onComplete: response => {
      values.push(response.status, response.getResponseHeader('x-carlos-NOTE-lock-lost'),
        response.getResponseHeader('x-missing'));
    },
  });
  xhr.responseHeaders = {'x-carlos-note-lock-lost': 'true'};
  xhr.finish({status: 409, responseText: ''});

  assert.equal(xhr.getResponseHeader('x-carlos-note-lock-lost'), null);
  assert.deepEqual(values, ['true', 409, 'true', null]);
});

test('real CarlosAjax autosave XHR times out after 45 seconds, reports failure and releases the next backup retry', () => {
  const h = modernNativeAjax(); h.context.backup();
  const first = h.nativeRequests[0];
  assert.equal(first.timeout, 45000);
  assert.equal(first.method, 'POST'); assert.equal(first.asynchronous, true);
  assert.equal(new URLSearchParams(first.body).get('CSRF-TOKEN'), 'owned-csrf');
  assert.equal(new URLSearchParams(first.body).get('note'), h.editor.value);
  first.ontimeout();
  assert.equal(h.status.attributes['data-autosave-state'], 'failed');
  assert.equal(h.context.autoSaveOperation, null); assert.equal(h.context.autoSaveXhr, null);
  assert.deepEqual(h.diagnostics, [['CaseManagement autoSave failed', 0, 'Request timed out']]);
  assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
  h.context.backup(); assert.equal(h.nativeRequests.length, 2);
  assert.equal(h.nativeRequests[1].timeout, 45000);
  h.nativeRequests[1].finish();
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
});

test('late native timeout and completion callbacks cannot clear or overwrite another active autosave', () => {
  const h = modernNativeAjax(); h.context.autoSave();
  const first = h.nativeRequests[0]; first.ontimeout();
  h.context.autoSave(); const retry = h.nativeRequests[1];
  first.ontimeout(); first.finish();
  assert.equal(h.context.autoSaveXhr, retry);
  assert.equal(h.status.attributes['data-autosave-state'], 'pending');
  assert.equal(h.diagnostics.length, 1);
  retry.finish(); assert.equal(h.status.attributes['data-autosave-state'], 'saved');
});

test('a native timeout releases serialization even if updating the failure status throws', () => {
  const h = modernNativeAjax(); h.context.backup();
  const updateStatus = h.status.setAttribute;
  h.status.setAttribute = function (name, value) {
    if (value === 'failed') throw new Error('synthetic status update failure');
    updateStatus.call(this, name, value);
  };
  assert.throws(() => h.nativeRequests[0].ontimeout(), /synthetic status update failure/);
  assert.equal(h.context.autoSaveOperation, null); assert.equal(h.context.autoSaveXhr, null);
  h.status.setAttribute = updateStatus;
  h.context.backup(); assert.equal(h.nativeRequests.length, 2);
  h.nativeRequests[1].finish();
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
});

test('a cancelled first native autosave retries reverted text once without reporting a stale timeout', () => {
  const h = modernNativeAjax(); h.context.origCaseNote = '';
  h.context.backup(); const first = h.nativeRequests[0]; h.context.clearAutoSaveTimer();
  assert.equal(first.aborted, true); first.ontimeout();
  assert.notEqual(h.status.attributes['data-autosave-state'], 'failed');
  assert.equal(h.context.acknowledgedDrafts.get(h.editor).needsRetry, true);
  h.editor.value = ''; h.context.backup();
  assert.equal(h.nativeRequests.length, 2);
  assert.equal(new URLSearchParams(h.nativeRequests[1].body).get('note'), '');
  h.nativeRequests[1].finish(); h.context.backup();
  assert.equal(h.nativeRequests.length, 2); assert.equal(h.diagnostics.length, 0);
});

for (const code of [0, 400, 403, 500]) {
  test(`modern HTTP ${code} failure replaces the prior saved claim and retains clinical text, then retry succeeds`, () => {
    const h = modern(); h.context.autoSave();
    assert.equal(h.status.attributes['data-autosave-state'], 'pending');
    h.requests[0].options.onFailure({ status: code }); h.requests[0].options.onComplete();
    assert.equal(h.status.attributes['data-autosave-state'], 'failed');
    assert.equal(h.status.textContent, labels.draftSaveFailedLabel);
    assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
    h.context.autoSave();
    assert.equal(h.status.attributes['data-autosave-state'], 'pending');
    h.requests[1].options.onSuccess(ack()); h.requests[1].options.onComplete();
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
    assert.match(h.status.textContent, /^Draft saved /);
    assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('note'), h.editor.value);
  });
}

test('modern explicit cancellation does not announce an autosave failure and stale callbacks cannot replace a new status', () => {
  const h = modern(); h.context.autoSave();
  const cancelled = h.requests[0];
  h.context.clearAutoSaveTimer();
  assert.equal(h.context.autoSaveXhr, null);
  assert.notEqual(h.status.attributes['data-autosave-state'], 'failed');
  h.context.autoSave();
  cancelled.options.onFailure({ status: 500 }); cancelled.options.onComplete();
  assert.equal(h.status.attributes['data-autosave-state'], 'pending');
  assert.equal(h.context.autoSaveXhr, h.requests[1]);
});

test('modern lock conflict stops periodic retries and keeps the text available for recovery', () => {
  const h = modern(); h.context.autoSave();
  h.requests[0].options.onFailure({
    status: 409, getResponseHeader: name => name === 'X-Carlos-Note-Lock-Lost' ? 'true' : null
  });
  h.requests[0].options.onComplete();
  h.context.backup(); h.context.autoSave();
  assert.equal(h.requests.length, 1);
  assert.equal(h.status.attributes['data-autosave-state'], 'conflict');
  assert.equal(h.status.textContent, labels.draftSaveConflictLabel);
  assert.equal(h.timers.length, 0);
  assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
});

test('modern autosave can recover after an unconfirmed lock conflict', () => {
  const h = modern();
  h.context.autoSave();
  h.requests[0].options.onFailure({ status: 409, getResponseHeader: () => null });
  h.requests[0].options.onComplete();
  assert.equal(h.context.lostNoteLock, false);
  assert.equal(h.status.attributes['data-autosave-state'], 'failed');

  h.context.backup();
  assert.equal(h.requests.length, 2);
  h.requests[1].options.onSuccess(ack());
  h.requests[1].options.onComplete();
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
});

for (const reopen of [false, true]) {
  test(`a lost-lock prompt warns that edits may be unsaved and says to copy before reopening (${reopen})`, () => {
    const h = modern(); const prompts = []; let reloads = 0;
    h.context.lostNoteLock = true;
    h.context.confirm = message => { prompts.push(message); return reopen; };
    h.context.window.location.reload = () => { reloads++; };
    h.context.jQuery = () => ({val: () => h.editor.value});
    h.context.numChars = h.editor.value.length;
    h.context.adjustCaseNote = () => { throw new Error('unexpected resize'); };
    const start = modernSource.indexOf('    function monitorCaseNote(');
    const end = modernSource.indexOf('\n    function ', start + 1);
    assert.ok(start >= 0 && end > start, 'actual note lock monitor exists');
    vm.runInContext(modernSource.slice(start, end), h.context);

    h.context.monitorCaseNote({keyCode: 65});

    assert.equal(prompts.length, 1);
    assert.ok(prompts[0].startsWith(recoveryMessage));
    assert.match(prompts[0], /latest changes may not be saved/);
    assert.match(prompts[0], /Copy your changes before reopening the chart/);
    assert.equal(reloads, reopen ? 1 : 0);
    assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
  });
}

test('modern overlapping autosaves are serialized and old editor responses cannot label another editor saved', () => {
  const h = modern(); h.context.autoSave(); h.context.autoSave();
  assert.equal(h.requests.length, 1);
  h.elements.editor = { value: 'Different note editor' };
  h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  assert.notEqual(h.status.attributes['data-autosave-state'], 'saved');
  assert.equal(h.elements.editor.value, 'Different note editor');
});

test('autosave skips its turn while a late release of the note\'s lock settles, and sends the draft after', () => {
  const h = modern();
  h.editor.parentNode = { id: 'n42' };
  const lockSettled = h.context.noteLockSettling('42');
  h.context.autoSave();
  assert.equal(h.requests.length, 0, 'no draft save while the release may still remove the lock');
  assert.equal(h.context.lostNoteLock, false);
  lockSettled();
  h.context.autoSave();
  assert.equal(h.requests.length, 1);
  assert.equal(new URLSearchParams(h.requests[0].options.postBody).get('note'), h.editor.value);
});

test('an autosave refused while a late release of the note\'s lock is on its way is sent again, not taken as lost', () => {
  const h = modern();
  h.editor.parentNode = { id: 'n42' };
  let checks = 0;
  h.context.retakeNoteLockAfterLateRelease = (nId, done) => { checks += 1; done(); };
  const lockLost = { status: 409, getResponseHeader: name => name === 'X-Carlos-Note-Lock-Lost' ? 'true' : null };
  h.context.noteLockSettling('42');
  h.timers[0](); // a minute without an answer: the page checks the lock itself, and autosave goes on
  assert.equal(checks, 1);

  h.context.autoSave();
  h.requests[0].options.onFailure(lockLost);
  h.requests[0].options.onComplete();
  assert.equal(h.context.lostNoteLock, false, 'the release may have removed the lock: it is checked again');
  assert.equal(checks, 2);
  assert.notEqual(h.status.attributes['data-autosave-state'], 'conflict');

  h.context.backup();
  assert.equal(h.requests.length, 2, 'the next turn sends the draft');
  assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('note'), h.editor.value);
  h.requests[1].options.onFailure(lockLost);
  h.requests[1].options.onComplete();
  assert.equal(h.context.lostNoteLock, true, 'refused again after the check: the lock is lost');
  assert.equal(h.status.attributes['data-autosave-state'], 'conflict');
  assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
});

test('a draft sent again after a late release\'s refusal is refused once more: the lock is lost, even when the release was answered meanwhile', () => {
  // CodeRabbit on #7019: the draft is sent again while the release is still late; the release is answered and the
  // lock checked before that send's refusal arrives, so the late release is forgotten. The refusal is still the
  // second one, and the lock is lost; no third draft save is scheduled.
  const h = modern();
  h.editor.parentNode = { id: 'n42' };
  h.context.retakeNoteLockAfterLateRelease = (nId, done) => done();
  const lockLost = { status: 409, getResponseHeader: name => name === 'X-Carlos-Note-Lock-Lost' ? 'true' : null };
  const releaseAnswered = h.context.noteLockSettling('42');
  h.timers[0](); // a minute without an answer: the lock is checked, and autosave goes on

  h.context.autoSave();
  h.requests[0].options.onFailure(lockLost);
  h.requests[0].options.onComplete();
  assert.equal(h.context.lostNoteLock, false, 'the first refusal may be the late release\'s: the draft is sent again');

  h.context.backup();
  assert.equal(h.requests.length, 2, 'the next turn sends the draft again');
  releaseAnswered(); // the release is answered and the lock checked before the second refusal arrives
  assert.equal(h.context.noteLockReleaseLate('42'), false, 'the late release is forgotten once answered and checked');
  h.requests[1].options.onFailure(lockLost);
  h.requests[1].options.onComplete();
  assert.equal(h.context.lostNoteLock, true, 'the draft sent again was refused: the lock is lost');
  assert.equal(h.status.attributes['data-autosave-state'], 'conflict');
  h.context.backup();
  assert.equal(h.requests.length, 2, 'no third draft save');
  assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
});

test('a draft sent again after a late release\'s refusal and saved clears the mark: a later late release gets its own resend', () => {
  const h = modern();
  h.editor.parentNode = { id: 'n42' };
  h.context.retakeNoteLockAfterLateRelease = (nId, done) => done();
  const lockLost = { status: 409, getResponseHeader: name => name === 'X-Carlos-Note-Lock-Lost' ? 'true' : null };
  const firstAnswered = h.context.noteLockSettling('42');
  h.timers[0]();
  h.context.autoSave();
  h.requests[0].options.onFailure(lockLost);
  h.requests[0].options.onComplete();
  h.context.backup();
  h.requests[1].options.onSuccess(ack()); h.requests[1].options.onComplete();
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  firstAnswered();

  // Another release of the note goes late later; its first refusal is again taken for the release's.
  h.timers.length = 0;
  h.context.noteLockSettling('42');
  h.timers[0]();
  h.editor.value += ' more';
  h.context.autoSave();
  assert.equal(h.requests.length, 3);
  h.requests[2].options.onFailure(lockLost);
  h.requests[2].options.onComplete();
  assert.equal(h.context.lostNoteLock, false, 'a new late release gets its own resend');
});

test('modern cleared text is submitted and saved is announced only after acknowledgment', () => {
  const h = modern(); h.editor.value = ''; h.context.autoSave();
  assert.equal(new URLSearchParams(h.requests[0].options.postBody).get('note'), '');
  assert.equal(h.status.attributes['data-autosave-state'], 'pending');
  h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
});

for (const noteId of ['0', '501']) {
  test(`opening a recovered draft for note ${noteId} requires an explicit save before switching`, () => {
    const h = modern();
    const events = [];
    const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp'), 'utf8');
    assert.match(jsp, /data-restored-draft-pending="[^\n]+cform\.isRestoredDraftPending\(\)/);
    const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/chartNotes.js'), 'utf8');
    const start = script.indexOf('    caseNote = "caseNote_note" + data.savedId;');
    const end = script.indexOf("    if (data.locked === 'true')", start);
    assert.ok(start > 0 && end > start);
    const render = pending => {
      h.context.data = {savedId: noteId, restoredDraftPending: String(pending)};
      vm.runInContext('{' + script.slice(start, end) + '}', h.context);
    };
    h.editor.parentNode = {id: 'n' + noteId};
    h.elements['caseNote_note' + noteId] = h.editor;
    h.context.document.forms.caseManagementEntryForm.noteId.value = noteId;
    let confirmSave = false;
    let saved;
    Object.assign(h.context, {
      noteIssuesChanged: false, unsavedNoteWarning: 'Save?', deferNoteSaveUntilIssues: () => false,
      confirm: message => { events.push(message); return confirmSave; },
      ajaxSaveNote: (_sig, id, text, done) => { events.push([id, text]); saved = done; return true; },
      finishChangeToView: (_id, saving) => events.push(saving ? 'saved' : 'discarded'),
    });
    vm.runInContext(modernSource.slice(modernSource.indexOf('    function changeToView('),
      modernSource.indexOf('    function notePrintButton(')), h.context);
    render(true);
    h.context.backup();
    assert.equal(h.requests.length, 0, 'a recovered draft already has a backup');
    const leave = () => h.context.changeToView(h.context.caseNote, () => events.push('switched'));
    assert.equal(leave(), false);
    assert.deepEqual(events, ['Save?'], 'declining keeps the draft');
    confirmSave = true;
    assert.equal(leave(), false);
    saved(false);
    assert.deepEqual(events, ['Save?', 'Save?', [noteId, h.editor.value]], 'a failed save keeps the draft');
    assert.equal(leave(), false);
    saved(true);
    assert.deepEqual(events.slice(-2), ['saved', 'switched']);
    render(false);
    assert.equal(leave(), true, 'ordinary unchanged text needs no prompt');
  });
}

test('periodic backup replaces an acknowledged nonempty draft when the clinician reverts a new note to empty', () => {
  const h = modern(); h.context.origCaseNote = ''; h.editor.value = '';
  h.context.backup();
  assert.equal(h.requests.length, 0, 'a pristine new editor needs no draft write');
  h.editor.value = 'Typed clinical text'; h.context.backup();
  h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  h.editor.value = ''; h.context.backup();
  assert.equal(h.requests.length, 2, 'the periodic path must write the cleared draft');
  assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('note'), '');
  assert.equal(h.context.origCaseNote, '', 'draft acknowledgments must not alter explicit-save tracking');
});

test('periodic backup remembers the submitted text when the editor changes before the response arrives', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.editor.value = 'In-flight text'; h.context.backup();
  h.editor.value = '';
  h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  h.context.backup();
  assert.equal(h.requests.length, 2, 'acknowledging the old request must not claim the current empty editor was saved');
  assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('note'), '');
});

test('periodic backup retries a failed clear even though it matches the original empty note', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.context.backup(); h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  h.editor.value = ''; h.context.backup();
  h.requests[1].options.onFailure({ status: 500 }); h.requests[1].options.onComplete();
  h.context.backup();
  assert.equal(h.requests.length, 3);
  assert.equal(new URLSearchParams(h.requests[2].options.postBody).get('note'), '');
  h.requests[2].options.onSuccess(ack()); h.requests[2].options.onComplete();
  h.context.backup();
  assert.equal(h.requests.length, 3, 'an acknowledged empty draft needs no further write');
});

test('a failed initial request remains retryable after the clinician reverts its possibly committed text', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.editor.value = 'Unacknowledged text'; h.context.backup();
  h.editor.value = ''; h.requests[0].options.onFailure({ status: 0 }); h.requests[0].options.onComplete();
  h.context.backup();
  assert.equal(h.requests.length, 2);
  assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('note'), '');
});

test('cancelling an in-flight draft retries the last acknowledged text if the editor stays open', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.editor.value = 'Recovered'; h.context.backup();
  h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  h.editor.value = 'Possibly committed'; h.context.backup();
  h.context.clearAutoSaveTimer();
  h.editor.value = 'Recovered'; h.context.backup();
  assert.equal(h.requests.length, 3);
  assert.equal(new URLSearchParams(h.requests[2].options.postBody).get('note'), 'Recovered');
  h.requests[2].options.onSuccess(ack()); h.requests[2].options.onComplete();
  h.context.backup();
  assert.equal(h.requests.length, 3);
});

test('first autosave cancelled by a failed explicit save retries only for its original note', () => {
  const h = modern(); h.context.origCaseNote = 'Original';
  const note = h.context.document.forms.caseManagementEntryForm.noteId;
  const originalId = note.value;
  h.editor.value = 'Possibly committed'; h.context.backup();
  h.context.clearAutoSaveTimer();
  note.value = '502'; h.editor.value = 'Original'; h.context.backup();
  assert.equal(h.requests.length, 1, 'the retry must not follow the textarea to a different note');
  note.value = originalId; h.context.backup();
  assert.equal(h.requests.length, 2);
  assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('note'), 'Original');
  h.requests[1].options.onSuccess(ack()); h.requests[1].options.onComplete(); h.context.backup();
  assert.equal(h.requests.length, 2);
});

test('cancelled and replaced editor requests cannot create a draft baseline for a new pristine editor', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.context.backup(); const cancelled = h.requests[0]; h.context.clearAutoSaveTimer();
  h.elements.editor = { value: '' };
  cancelled.options.onSuccess(ack()); cancelled.options.onComplete();
  h.context.backup();
  assert.equal(h.requests.length, 1, 'an explicitly cancelled response is not an acknowledgment');
  h.elements.editor.value = 'Previous editor text'; h.context.backup();
  const previous = h.requests[1];
  h.elements.editor = { value: '' };
  previous.options.onSuccess(ack()); previous.options.onComplete(); h.context.backup();
  assert.equal(h.requests.length, 2, 'a stale editor completion must not dirty its replacement');
});

test('a successful draft for an earlier note ID cannot dirty a newly selected note in a reused textarea', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.context.backup(); h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
  h.editor.value = '';
  h.context.document.forms.caseManagementEntryForm.noteId.value = '502';
  h.context.backup();
  assert.equal(h.requests.length, 1);
});

test('a note ID switched during a request cannot receive the previous note acknowledgment or failure', () => {
  const h = modern(); h.context.origCaseNote = '';
  h.context.backup();
  h.editor.value = '';
  h.context.document.forms.caseManagementEntryForm.noteId.value = '502';
  h.requests[0].options.onSuccess(ack());
  h.requests[0].options.onFailure({ status: 500 }); h.requests[0].options.onComplete();
  assert.notEqual(h.status.attributes['data-autosave-state'], 'saved');
  assert.notEqual(h.status.attributes['data-autosave-state'], 'failed');
  h.context.backup(); assert.equal(h.requests.length, 1);
});

for (const outcome of ['success', 'lock conflict', 'network failure']) {
  test(`a replaced form with the same note and textarea ignores its predecessor's ${outcome}`, () => {
    const h = modern(); h.context.autoSave();
    const previous = h.requests[0];
    h.context.document.forms.caseManagementEntryForm = { noteId: { value: '0' } };
    if (outcome === 'success') previous.options.onSuccess(ack());
    else previous.options.onFailure({ status: outcome === 'lock conflict' ? 409 : 0 });
    previous.options.onComplete();
    assert.equal(h.context.lostNoteLock, false, 'the replacement editor still owns its own lock');
    assert.equal(h.context.acknowledgedDrafts.get(h.editor), undefined);
    assert.deepEqual(h.diagnostics, [], 'stale requests must not label the replacement failed');
    h.context.backup();
    assert.equal(h.requests.length, 2, 'the replacement form can immediately back up its text');
    h.requests[1].options.onSuccess(ack()); h.requests[1].options.onComplete();
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  });
}

for (const [description, response] of unexpectedAcks('https://clinic.example/CaseManagementEntry?chartContext=valid')) {
  test(`modern HTTP200 ${description} is a visible failure, never a saved draft or a false retry baseline`, () => {
    const h = modern(); h.context.origCaseNote = '';
    h.context.backup();
    const originalText = h.editor.value;
    h.requests[0].options.onSuccess(ack(response)); h.requests[0].options.onComplete();
    assert.equal(h.status.attributes['data-autosave-state'], 'failed');
    assert.equal(h.editor.value, originalText);
    assert.equal(h.context.acknowledgedDrafts.get(h.editor).text, undefined);
    assert.deepEqual(h.diagnostics, [['CaseManagement autoSave failed', 200, 'Unexpected autosave response']]);
    assert.ok(!JSON.stringify(h.diagnostics).includes('clinician-secret'));
    h.editor.value = ''; h.context.backup();
    assert.equal(h.requests.length, 2, 'even a reverted note must retry after an unacknowledged response');
    h.requests[1].options.onSuccess(ack()); h.requests[1].options.onComplete();
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
    h.context.backup(); assert.equal(h.requests.length, 2);
  });
}

test('modern acknowledgments accept empty response bytes when the transport has no final URL', () => {
  const h = modern(); h.context.autoSave();
  h.requests[0].options.onSuccess(ack({ responseURL: '' })); h.requests[0].options.onComplete();
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
});

function legacy(ownsLock = true) {
  const status = statusElement();
  const editor = { value: 'Legacy H&P + clinical text' };
  const requests = [];
  const timers = [];
  const activeTimers = new Map();
  const listeners = {};
  class FakeXhr {
    constructor() { this.readyState = 0; this.status = 0; this.responseText = '';
      this.responseURL = 'https://clinic.example/carlos/CaseManagementEntry'; requests.push(this); }
    open() {}
    setRequestHeader() {}
    send(body) { this.body = body; }
    finish(code, headers = {}) { this.status = code; this.headers = headers; this.readyState = 4; this.onreadystatechange(); }
    getResponseHeader(name) { return this.headers && name in this.headers ? this.headers[name] : null; }
    abort() { this.aborted = true; this.onabort(); }
  }
  const context = {
    document: { getElementById: id => id === 'legacyAutosaveStatus' ? status : editor,
      forms: { caseManagementEntryForm: { elements: { encounterDraftId: {value: ''}, encounterDraftEditor: {value: 'editor'} } } } },
    XMLHttpRequest: FakeXhr, clearTimeout: id => activeTimers.delete(id),
    setTimeout: fn => { timers.push(fn); activeTimers.set(timers.length, fn); return timers.length; },
    URL, window: { XMLHttpRequest: FakeXhr, location: { href: 'https://clinic.example/carlos/CaseManagementEntry' },
      addEventListener: (name, callback) => { listeners[name] = callback; } },
  };
  const from = legacySource.indexOf('        var XMLHttpRequestObject = false;');
  const to = legacySource.indexOf('        function init()', from);
  let source = legacySource.slice(from, to)
    .replace('<%=request.getContextPath() %>', '/carlos')
    .replace(/var demographicNo = [\s\S]+?XMLHttpRequestObject.send\(/,
      "var demographicNo = '101'; var noteId = '0'; var programId = '11'; var chartContext = 'valid'; XMLHttpRequestObject.send(");
  vm.createContext(context); vm.runInContext(renderLabels(source), context);
  context.legacyNoteLockOwned = ownsLock;
  return { context, status, editor, requests, timers, activeTimers, listeners };
}

for (const [name, harness] of [['modern', modernNativeAjax], ['legacy', legacy]]) {
  for (const opened of ['', '41']) {
    test(`${name} autosave posts the ${opened ? 'opened' : 'empty'} draft identity and follows the replacement`, () => {
      const h = harness();
      const form = h.context.document.forms.caseManagementEntryForm;
      form.elements = {encounterDraftId: {value: opened}, encounterDraftEditor: {value: 'editor.1'}};
      const requests = h.nativeRequests ?? h.requests;
      h.context.autoSave();
      assert.equal(new URLSearchParams(requests[0].body).get('encounterDraftEditor'), 'editor.1');
      assert.deepEqual(new URLSearchParams(requests[0].body).getAll('encounterDraftId'), [opened]);
      if (h.nativeRequests) {
        requests[0].responseHeaders = {'x-carlos-encounter-draft-id': '42'};
        requests[0].finish();
      } else {
        requests[0].finish(200, {'X-Carlos-Encounter-Draft-Id': '42'});
      }
      h.editor.value += ' extra text &encounterDraftId=99';
      h.context.autoSave();
      assert.equal(new URLSearchParams(requests[1].body).get('encounterDraftEditor'), 'editor.1');
      assert.deepEqual(new URLSearchParams(requests[1].body).getAll('encounterDraftId'), ['42']);
    });
  }
}

test('opening the classic form for reading neither autosaves nor starts an autosave timer', () => {
  const h = legacy(false);
  h.context.setTimer();
  h.context.autoSave();
  assert.equal(h.requests.length, 0);
  assert.equal(h.timers.length, 0);
});

for (const code of [0, 403, 500]) {
  test(`legacy HTTP ${code} failure is visible and retries once without losing text or scheduling duplicate timers`, () => {
    const h = legacy(); h.context.autoSave(); h.context.autoSave();
    assert.equal(h.requests.length, 1);
    assert.equal(h.status.attributes['data-autosave-state'], 'pending');
    h.requests[0].finish(code); h.requests[0].onerror();
    assert.equal(h.timers.length, 1);
    assert.equal(h.status.attributes['data-autosave-state'], 'failed');
    assert.equal(h.status.textContent, labels.draftSaveFailedLabel);
    assert.equal(h.editor.value, 'Legacy H&P + clinical text');
    h.context.autoSave(); h.requests[1].finish(200);
    assert.notEqual(h.requests[0], h.requests[1]);
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
    assert.equal(h.status.textContent, labels.draftSavedLabel);
    assert.equal(new URLSearchParams(h.requests[1].body).get('note'), h.editor.value);
  });
}

const LOCK_LOST = { 'X-Carlos-Note-Lock-Lost': 'true' };

test('legacy lock conflict stops further autosaves and page teardown cancellation stays silent', () => {
  const conflict = legacy(); conflict.context.autoSave(); conflict.requests[0].finish(409, LOCK_LOST);
  conflict.context.autoSave();
  assert.equal(conflict.requests.length, 1); assert.equal(conflict.timers.length, 0);
  assert.equal(conflict.status.attributes['data-autosave-state'], 'conflict');
  const teardown = legacy(); teardown.context.autoSave(); teardown.listeners.pagehide();
  assert.equal(teardown.timers.length, 0);
  assert.notEqual(teardown.status.attributes['data-autosave-state'], 'failed');
});

for (const [description, headers] of [['no lock header', {}], ['a lock header that is not true', { 'X-Carlos-Note-Lock-Lost': 'false' }]]) {
  test(`legacy 409 with ${description} keeps autosaving: the lock is not known to be lost`, () => {
    // A pending session handoff or a failed lock read answers 409 without the header. The lock is
    // still this editor's, and its autosaves are what keep the lease from going idle.
    const h = legacy(); h.context.autoSave(); h.requests[0].finish(409, headers);
    assert.equal(h.context.legacyAutosaveStopped, false);
    assert.equal(h.status.attributes['data-autosave-state'], 'failed');
    assert.equal(h.status.textContent, labels.draftSaveFailedLabel);
    assert.equal(h.activeTimers.size, 1, 'one retry is scheduled');
    h.editor.value = 'Later H&P text';
    h.timers.at(-1)();
    assert.equal(h.requests.length, 2);
    assert.equal(new URLSearchParams(h.requests[1].body).get('note'), 'Later H&P text');
    h.requests[1].finish(200);
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
    assert.equal(h.activeTimers.size, 1);
  });
}

test('legacy persisted page restoration resumes one timer and saves the latest text after aborting the old transport', () => {
  const h = legacy(); h.context.autoSave();
  const abandoned = h.requests[0];
  h.listeners.pagehide();
  assert.equal(abandoned.aborted, true);
  assert.equal(h.context.legacyAutosavePending, false);
  assert.equal(h.activeTimers.size, 0);
  h.editor.value = 'Restored exact H&P + café 中文\n  50% & note_id=999';
  h.listeners.pageshow({ persisted: true });
  assert.equal(h.context.legacyAutosaveStopped, false);
  assert.equal(h.activeTimers.size, 1);
  h.listeners.pageshow({ persisted: true });
  assert.equal(h.timers.length, 1, 'the same restore cannot schedule a duplicate timer');
  h.timers.at(-1)();
  assert.equal(h.requests.length, 2);
  assert.equal(new URLSearchParams(h.requests[1].body).get('note'), h.editor.value);
  assert.deepEqual(new URLSearchParams(h.requests[1].body).getAll('note_id'), ['0']);
  abandoned.finish(409); abandoned.onerror(); abandoned.ontimeout();
  assert.equal(h.context.legacyAutosavePending, true);
  assert.equal(h.context.legacyAutosaveStopped, false);
  h.requests[1].finish(200);
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  assert.equal(h.activeTimers.size, 1);
});

test('legacy ordinary pageshow never restarts a hidden editor or replaces an existing timer', () => {
  const h = legacy(); h.context.setTimer();
  h.listeners.pageshow({ persisted: false });
  h.listeners.pageshow({ persisted: true });
  assert.equal(h.timers.length, 1, 'pageshow without pagehide does not replace the active timer');
  h.listeners.pagehide();
  h.listeners.pageshow({ persisted: false });
  assert.equal(h.context.legacyAutosaveStopped, true);
  assert.equal(h.activeTimers.size, 0);
  assert.equal(h.requests.length, 0);
});

for (const hide of [false, true]) {
  test(`legacy conflict remains stopped on persisted pageshow ${hide ? 'after pagehide' : 'without pagehide'}`, () => {
    const h = legacy(); h.context.autoSave(); h.requests[0].finish(409, LOCK_LOST);
    if (hide) h.listeners.pagehide();
    h.listeners.pageshow({ persisted: true });
    h.context.autoSave();
    assert.equal(h.context.legacyAutosaveStopped, true);
    assert.equal(h.activeTimers.size, 0);
    assert.equal(h.requests.length, 1);
    assert.equal(h.status.attributes['data-autosave-state'], 'conflict');
    assert.equal(h.status.textContent, labels.draftSaveConflictLabel);
    assert.equal(h.editor.value, 'Legacy H&P + clinical text');
  });
}

test('legacy timeout retries its latest complete text once and ignores late callbacks from the failed request', () => {
  const h = legacy(); h.context.autoSave();
  const timedOut = h.requests[0];
  assert.equal(timedOut.timeout, 45000);
  timedOut.ontimeout();
  assert.equal(h.status.attributes['data-autosave-state'], 'failed');
  assert.equal(h.timers.length, 1);
  h.editor.value = 'Latest H&P + 50% = 1\n\u00e9\u4e2d\u6587 & note_id=999';
  h.timers[0]();
  assert.equal(h.requests.length, 2);
  const retry = h.requests[1];
  const body = new URLSearchParams(retry.body);
  assert.equal(body.get('note'), h.editor.value, 'clinical punctuation and Unicode remain one exact field');
  assert.deepEqual(body.getAll('note_id'), ['0'], 'note text must never inject another draft identity');
  timedOut.finish(409); timedOut.onerror(); timedOut.ontimeout();
  assert.equal(h.status.attributes['data-autosave-state'], 'pending');
  assert.equal(h.context.legacyAutosavePending, true);
  assert.equal(h.context.legacyAutosaveStopped, false);
  assert.equal(h.timers.length, 1, 'old transport callbacks cannot schedule another retry');
  retry.finish(200);
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  assert.equal(h.context.legacyAutosavePending, false);
  assert.equal(h.timers.length, 2, 'the acknowledged retry schedules one next backup');
});

for (const [description, response] of unexpectedAcks('https://clinic.example/carlos/CaseManagementEntry')) {
  test(`legacy HTTP200 ${description} leaves the editor intact and reports failure until a genuine retry succeeds`, () => {
    const h = legacy(); h.context.autoSave();
    Object.assign(h.requests[0], response); h.requests[0].finish(200);
    assert.equal(h.status.attributes['data-autosave-state'], 'failed');
    assert.equal(h.status.textContent, labels.draftSaveFailedLabel);
    assert.equal(h.editor.value, 'Legacy H&P + clinical text');
    assert.equal(h.timers.length, 1);
    h.context.autoSave(); h.requests[1].finish(200);
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
    assert.equal(h.status.textContent, labels.draftSavedLabel);
  });
}

test('both editors expose an atomic polite status region', () => {
  for (const [source, id] of [[legacySource, 'legacyAutosaveStatus'],
    [fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/casemgmt/noteIssueList.jsp'), 'utf8'), 'autosaveTime']]) {
    const tag = source.match(new RegExp(`<div[^>]+id=['"]${id}['"][^>]*>`))[0];
    assert.match(tag, /role=['"]status['"]/); assert.match(tag, /aria-live=['"]polite['"]/);
    assert.match(tag, /aria-atomic=['"]true['"]/);
  }
});

// The classic editor's Edit and Cancel buttons (#6132). The page script is loaded as the JSP ships it,
// with its server-rendered values filled in.
function classicEditor({ ownedAtRender = false, attemptAtRender = '' } = {}) {
  const requests = [];
  const closed = [];
  const alerts = [];
  class FakeXhr {
    constructor() { this.readyState = 0; this.status = 0; this.responseText = ''; requests.push(this); }
    open(method, url) { this.method = method; this.url = url; }
    setRequestHeader() {}
    send(body) { this.body = body; }
    answer(status, json) { this.status = status; this.responseText = typeof json === 'string' ? json : JSON.stringify(json);
      this.readyState = 4; this.onreadystatechange(); }
  }
  const fields = [{ disabled: true }, { disabled: true }];
  const edit = { disabled: false, hidden: false };
  const note = { readOnly: true, value: 'text', focused: false, focus() { this.focused = true; } };
  const attemptField = { value: '' };
  const timers = [];
  let draws = 0;
  // A distinct, repeatable "random" draw per attempt.
  const crypto = { getRandomValues(bytes) { draws += 1; for (let i = 0; i < bytes.length; i += 1) bytes[i] = (draws * 37 + i * 11) & 255; return bytes; } };
  const context = {
    alert: message => alerts.push(message), URL,
    XMLHttpRequest: FakeXhr, clearTimeout() {}, setTimeout: fn => { timers.push(fn); return timers.length; },
    document: {
      getElementById: id => ({ editLegacyNote: edit, caseNote_note: note, editAttemptField: attemptField }[id] || { setAttribute() {} }),
      querySelectorAll: () => fields,
    },
    window: { XMLHttpRequest: FakeXhr, close: () => closed.push('closed'), opener: null, crypto,
      location: { href: 'https://clinic.example/carlos/CaseManagementEntry' }, addEventListener() {} },
  };
  const fill = text => renderLabels(text)
    .replace(/<%=request\.getContextPath\(\) %>/g, '/carlos')
    .replace(/var demographicNo = '\$\{carlos:forJavaScript\(param\.demographicNo\)\}';/, "var demographicNo = '101';")
    .replace(/var noteId = '<carlos:encode[\s\S]+?<%--[\s\S]+?--%>/, "var noteId = '5009';")
    .replace(/var chartContext = '<%=[\s\S]+?%>';/, "var chartContext = 'valid';")
    .replace(/var legacyEditAttempt = '<%=[\s\S]+?%>';/, `var legacyEditAttempt = '${attemptAtRender}';`);
  const first = legacySource.indexOf('        var XMLHttpRequestObject = false;');
  const second = legacySource.indexOf('        function init() {', first);
  const third = legacySource.indexOf('        function restore() {', second);
  vm.createContext(context);
  vm.runInContext(fill(legacySource.slice(first, second)) + fill(legacySource.slice(second, third)), context);
  context.noteLockOwnedAtRender = ownedAtRender;
  const submitted = [];
  const form = { elements: { method: { value: 'save' } }, submit() { submitted.push(this.elements.method.value); } };
  return { context, requests, closed, alerts, fields, edit, note, timers, form, submitted, attemptField };
}

const fields = request => new URLSearchParams(request.body);
const GRANTED = { isNoteEdited: 'unlocked', ownedBySession: true, lockTaken: true };

test('Edit takes the lock and starts editing only once this session owns it', () => {
  const h = classicEditor();
  h.context.takeNoteLock();
  assert.equal(h.requests.length, 1);
  assert.equal(fields(h.requests[0]).get('method'), 'isNoteEdited');
  // The page says it is the one asking, so the server can refuse a reload when its form is gone.
  assert.equal(fields(h.requests[0]).get('classicEdit'), 'true');
  // The attempt's identity, which Cancel names later.
  assert.match(fields(h.requests[0]).get('editAttempt'), /^[0-9a-f]{32}$/);
  assert.equal(h.note.readOnly, true, 'nothing is editable while the request is in flight');
  h.requests[0].answer(200, GRANTED);
  assert.equal(h.note.readOnly, false);
  assert.ok(h.fields.every(field => field.disabled === false));
  assert.equal(h.edit.hidden, true);
  assert.equal(h.timers.length, 1, 'autosave starts');
  assert.equal(h.attemptField.value, fields(h.requests[0]).get('editAttempt'), 'the form carries the attempt into a Save');
});

test('Edit refused as stale or while another note is open keeps the page read-only and says so', () => {
  for (const state of ['stale', 'editorOpen', 'other', 'reload']) {
    const h = classicEditor();
    h.context.takeNoteLock();
    h.requests[0].answer(200, { isNoteEdited: state, ownedBySession: false, lockTaken: false });
    assert.equal(h.note.readOnly, true, state);
    assert.deepEqual(h.alerts, [labels.noteLockLostLabel], state);
    assert.equal(h.edit.disabled, false, 'Edit can be tried again');
    assert.equal(h.timers.length, 0);
  }
});

test('a retried Edit repeats an attempt whose answer was lost, and a refused Edit starts a new one', () => {
  const h = classicEditor();
  h.context.takeNoteLock();
  const first = fields(h.requests[0]).get('editAttempt');
  h.requests[0].answer(0, '');
  assert.equal(h.note.readOnly, true);
  assert.equal(h.edit.disabled, false);
  h.context.takeNoteLock();
  assert.equal(fields(h.requests[1]).get('editAttempt'), first, 'the server may have granted it: the same attempt asks again');
  h.requests[1].answer(200, { isNoteEdited: 'other', ownedBySession: false, lockTaken: false });
  h.context.takeNoteLock();
  const third = fields(h.requests[2]).get('editAttempt');
  assert.match(third, /^[0-9a-f]{32}$/);
  assert.notEqual(third, first, 'a refused attempt took nothing');
});

test('Cancel while Edit is in flight waits, releases the lock Edit took, and closes only afterwards', () => {
  const h = classicEditor();
  h.context.takeNoteLock();
  assert.equal(h.context.cancelLegacyNote(h.form), false, 'the form is not submitted');
  assert.deepEqual(h.closed, [], 'the window stays open until the answer is in');
  assert.equal(h.requests.length, 1, 'no release before the lock is known');
  h.requests[0].answer(200, GRANTED);
  // A cancelled reader never starts editing.
  assert.equal(h.note.readOnly, true);
  assert.equal(h.timers.length, 0);
  assert.equal(h.requests.length, 2);
  const release = fields(h.requests[1]);
  assert.equal(release.get('method'), 'releaseNoteLock');
  assert.equal(release.get('noteId'), '5009');
  assert.equal(release.get('demographicNo'), '101');
  assert.equal(release.get('editAttempt'), fields(h.requests[0]).get('editAttempt'), 'Cancel names the attempt Edit sent');
  assert.equal(release.get('classicEdit'), null, 'only the Edit request carries it');
  assert.equal(h.requests[1].method, 'POST');
  assert.deepEqual(h.closed, [], 'closed only after the release answers');
  h.requests[1].answer(200, { releaseNoteLock: 'released' });
  assert.deepEqual(h.closed, ['closed']);
  assert.deepEqual(h.alerts, []);
});

test('Cancel while Edit is in flight releases nothing when Edit was refused or took no lock', () => {
  for (const answer of [
    [200, { isNoteEdited: 'user', ownedBySession: true, lockTaken: false }],
    [200, { isNoteEdited: 'other', ownedBySession: false, lockTaken: false }],
    [200, { isNoteEdited: 'editorOpen', ownedBySession: false, lockTaken: false }],
  ]) {
    const h = classicEditor();
    h.context.takeNoteLock();
    h.context.cancelLegacyNote(h.form);
    h.requests[0].answer(...answer);
    assert.equal(h.requests.length, 1, JSON.stringify(answer));
    assert.deepEqual(h.closed, ['closed'], JSON.stringify(answer));
    assert.equal(h.note.readOnly, true);
  }
});

test('Cancel while Edit is in flight asks the server to settle the attempt when the Edit answer is lost', () => {
  for (const [lost, settled] of [
    [[0, ''], 'released'], [[403, 'Forbidden'], 'notHeld'], [[500, 'Server error'], 'cancelled'], [[200, 'not json'], 'notHeld'],
  ]) {
    const h = classicEditor();
    h.context.takeNoteLock();
    h.context.cancelLegacyNote(h.form);
    h.requests[0].answer(...lost);
    assert.equal(h.requests.length, 2, `${JSON.stringify(lost)}: the server knows whether this attempt took the lock`);
    const release = fields(h.requests[1]);
    assert.equal(release.get('method'), 'releaseNoteLock');
    assert.equal(release.get('editAttempt'), fields(h.requests[0]).get('editAttempt'));
    assert.deepEqual(h.closed, []);
    h.requests[1].answer(200, { releaseNoteLock: settled });
    assert.deepEqual(h.closed, ['closed'], JSON.stringify(lost));
    assert.equal(h.note.readOnly, true);
  }
});

test('a failed or uncertain release keeps the window open, says so, and Cancel asks again for the same attempt', () => {
  for (const failure of [
    [500, { releaseNoteLock: 'failed' }], [0, ''], [200, ''], [200, '<html>Login</html>'], [200, { releaseNoteLock: 'surprise' }],
  ]) {
    const h = classicEditor();
    h.context.takeNoteLock();
    h.context.cancelLegacyNote(h.form);
    h.requests[0].answer(200, GRANTED);
    const attempt = fields(h.requests[1]).get('editAttempt');
    assert.equal(h.context.cancelLegacyNote(h.form), false);
    assert.equal(h.requests.length, 2, 'a second Cancel waits for the release on its way');
    h.requests[1].answer(...failure);
    assert.deepEqual(h.closed, [], JSON.stringify(failure));
    assert.deepEqual(h.alerts, [labels.noteLockReleaseFailedLabel], JSON.stringify(failure));
    assert.equal(h.context.cancelLegacyNote(h.form), false);
    assert.equal(h.requests.length, 3, 'Cancel asks again');
    assert.equal(fields(h.requests[2]).get('method'), 'releaseNoteLock');
    assert.equal(fields(h.requests[2]).get('editAttempt'), attempt);
    h.requests[2].answer(200, { releaseNoteLock: 'released' });
    assert.deepEqual(h.closed, ['closed'], JSON.stringify(failure));
  }
});

test('Cancel with no Edit closes at once; Cancel after Edit gives the lock back first, then submits the cancel', () => {
  const idle = classicEditor();
  assert.equal(idle.context.cancelLegacyNote(idle.form), false);
  assert.deepEqual(idle.closed, ['closed']);
  assert.equal(idle.requests.length, 0);

  const editing = classicEditor();
  editing.context.takeNoteLock();
  editing.requests[0].answer(200, GRANTED);
  assert.equal(editing.timers.length, 1);
  assert.equal(editing.context.cancelLegacyNote(editing.form), false, 'nothing is submitted before the lock is given back');
  assert.equal(editing.requests.length, 2);
  assert.equal(fields(editing.requests[1]).get('method'), 'releaseNoteLock');
  assert.equal(fields(editing.requests[1]).get('editAttempt'), fields(editing.requests[0]).get('editAttempt'));
  // Cancel is final: the editor takes no more changes, and no draft is sent while the lock is given back.
  assert.equal(editing.note.readOnly, true);
  assert.ok(editing.fields.every(field => field.disabled === true));
  editing.timers[0]();
  assert.equal(editing.requests.length, 2);
  assert.deepEqual(editing.submitted, []);
  editing.requests[1].answer(200, { releaseNoteLock: 'released' });
  assert.deepEqual(editing.submitted, ['cancel'], 'the cancel request discards the draft and closes the window');
  assert.deepEqual(editing.closed, []);

  // A failed release leaves the editor closed to changes and drafts, says so, and Cancel asks again.
  const kept = classicEditor();
  kept.context.takeNoteLock();
  kept.requests[0].answer(200, GRANTED);
  kept.context.cancelLegacyNote(kept.form);
  kept.requests[1].answer(500, { releaseNoteLock: 'failed' });
  assert.deepEqual(kept.submitted, []);
  assert.deepEqual(kept.alerts, [labels.noteLockReleaseFailedLabel]);
  assert.equal(kept.note.readOnly, true, 'editing does not resume while the lock may be gone');
  assert.ok(kept.fields.every(field => field.disabled === true));
  assert.equal(kept.timers.length, 1, 'no autosave is scheduled again');
  kept.timers[0]();
  assert.equal(kept.requests.length, 2, 'no draft is sent');
  assert.equal(kept.context.cancelLegacyNote(kept.form), false);
  assert.equal(fields(kept.requests[2]).get('method'), 'releaseNoteLock');
  assert.equal(fields(kept.requests[2]).get('editAttempt'), fields(kept.requests[0]).get('editAttempt'));
  kept.requests[2].answer(200, { releaseNoteLock: 'released' });
  assert.deepEqual(kept.submitted, ['cancel']);
});

test('a page rendered after a Save that kept the lock goes straight to editing; a fresh GET does not', () => {
  const attempt = '0123456789abcdef0123456789abcdef';
  const saved = classicEditor({ ownedAtRender: true, attemptAtRender: attempt });
  saved.context.init();
  assert.equal(saved.note.readOnly, false);
  assert.ok(saved.fields.every(field => field.disabled === false));
  assert.equal(saved.edit.hidden, true);
  assert.equal(saved.timers.length, 1);
  assert.equal(saved.note.focused, false, 'the cursor is not moved');
  assert.equal(saved.requests.length, 0, 'no second lock request');
  assert.equal(saved.attemptField.value, attempt, 'the next Save carries the attempt on');
  // Its Cancel gives back what the attempt that opened this editor took, then submits the cancel.
  assert.equal(saved.context.cancelLegacyNote(saved.form), false);
  assert.equal(fields(saved.requests[0]).get('method'), 'releaseNoteLock');
  assert.equal(fields(saved.requests[0]).get('editAttempt'), attempt);
  saved.requests[0].answer(200, { releaseNoteLock: 'notHeld' });
  assert.deepEqual(saved.submitted, ['cancel']);

  // An editor that no Edit attempt opened submits its cancel as before.
  const unnamed = classicEditor({ ownedAtRender: true });
  unnamed.context.init();
  assert.equal(unnamed.context.cancelLegacyNote(unnamed.form), true);
  assert.equal(unnamed.form.elements.method.value, 'cancel');
  assert.equal(unnamed.requests.length, 0);

  const fresh = classicEditor();
  fresh.context.init();
  assert.equal(fresh.note.readOnly, true);
  assert.equal(fresh.timers.length, 0);
  assert.equal(fresh.requests.length, 0);
});

// Execute editor activation through its DOM and form updates.
function editorAfterLostLock(kind, accepted) {
  const h = modern();
  const alerts = [];
  let switchAttempts = 0;
  const form = h.context.document.forms.caseManagementEntryForm;
  Object.assign(form, {noteId: {value: '515'}, note_edit: {}, newNoteIdx: {}, method: {},
    ajax: {}, chain: {}, includeIssue: {}});
  h.context.lostNoteLock = true;
  h.editor.parentNode = {id: 'nOld'};
  h.editor.focus = () => {};
  const insertEditor = input => { h.elements[input.id] = input; };
  const jquery = {on() { return this; }, off() { return this; }};
  Object.assign(h.context, {
    Event: {stop() {}, element: () => ({id: 'edit42'})},
    deferNoteSaveUntilIssues: () => false,
    changeToView: () => { switchAttempts++; return accepted; },
    createNoteTextarea: (id, value) => ({id, value: value || 'FAKE later note', focus() {}}),
    setCaretPosition() {},
    newNoteCounter: 0, reason: 'FAKE later note',
    NoteisLocked: () => 'unlocked',
    Element: {remove: id => {delete h.elements[id];}, stopObserving() {}, observe() {}},
    fullView() {}, fetchNote: (_id, _target, openEditor) => openEditor('FAKE later note'),
    notePrintButton: () => '', noteIsQeued: () => -1,
    setPrintControlSelected() {}, initTemplateFeatures() {}, getActiveText() {},
    monitorCaseNote() {}, adjustCaseNote() {}, enableNotePassthroughScroll() {},
    jQuery: () => jquery, ctx: '/carlos', fullChart: 'false',
    alert: value => alerts.push(value),
    validDate: () => true, caisiEnabled: false, providerNo: '999998',
    noteLockLostError: 'Lock lost; copy the text and reopen the chart.',
    Form: {serialize: current => new URLSearchParams({
      noteId: String(current.noteId.value), note: h.elements[h.context.caseNote].value,
    }).toString()},
    beginNoteSwitchSave: () => () => {},
  });
  h.elements.encMainDiv = {insertAdjacentHTML(_position, html) {
    const signature = html.match(/id='(sig[0-9]+)'/)[1];
    h.elements[signature] = {parentNode: {insertBefore: insertEditor}, addClassName() {}};
  }};
  h.elements.n42 = {id: 'n42', getElementsBySelector: () => [],
    insertBefore: insertEditor, insertAdjacentHTML() {}};
  h.elements.full42 = {value: 'false'};
  const from = modernSource.indexOf(`    function ${kind}(`);
  const boundary = kind === 'newNote'
    ? '            $(caseNote).focus();'
    : '        //we want to make sure update issue ajax call';
  const to = modernSource.indexOf(boundary, from);
  assert.ok(from > 0 && to > from);
  let body = modernSource.slice(from, to).replace(/<%--[\s\S]*?--%>/g, '');
  body += kind === 'newNote' ? '        } return false; }' : ' return false; }';
  // The edit request helpers that newNote and editNote start their request with.
  vm.runInContext(modernSource.slice(modernSource.indexOf('    var noteLockKeptForRequest'),
    modernSource.indexOf('    var ctx;')), h.context);
  vm.runInContext(body, h.context);
  h.context[kind](kind === 'newNote' ? null : {});
  const noteId = kind === 'newNote' ? '0' : '42';
  vm.runInContext(modernSource.slice(modernSource.indexOf('    function saveNoteAjax('),
    modernSource.indexOf('    function savePage(')), h.context);
  return {...h, alerts, noteId, switchAttempts, form};
}

for (const kind of ['newNote', 'editNote']) {
  test(`${kind} starts an independent editor with working autosave and manual saving after an earlier lock loss`, () => {
    const h = editorAfterLostLock(kind, true);
    h.context.autoSave();
    assert.equal(h.requests.length, 1, 'the later editor must retain autosave protection');
    assert.equal(h.context.lostNoteLock, false);
    assert.equal(String(h.form.noteId.value), h.noteId);
    assert.equal(new URLSearchParams(h.requests[0].options.postBody).get('note_id'), h.noteId);
    h.requests[0].options.onSuccess(ack()); h.requests[0].options.onComplete();
    assert.equal(h.status.attributes['data-autosave-state'], 'saved');
    h.context.saveNoteAjax('save', 'list');
    assert.equal(h.requests.length, 2, 'manual saves must use the later editor too');
    assert.equal(new URLSearchParams(h.requests[1].options.postBody).get('noteId'), h.noteId);
    assert.equal(h.editor.value, 'Unsaved H&P + clinical text', 'the original refused text remains available');
  });
  test(`${kind} leaves the original editor conflicted when a switch is refused`, () => {
    const h = editorAfterLostLock(kind, false);
    assert.equal(h.switchAttempts, 1, 'the old editor refused the requested switch');
    h.context.autoSave();
    assert.equal(h.context.lostNoteLock, true);
    assert.equal(h.context.caseNote, 'editor');
    assert.equal(h.form.noteId.value, '515');
    assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
    assert.equal(h.requests.length, 0);
  });
}

test('a confirmed save-on-switch conflict survives restoring the original editor controls', () => {
  const h = editorAfterLostLock('editNote', true);
  Object.assign(h.form, {elements: [], setAttribute() {}, removeAttribute() {}});
  h.context.noteSavingMessage = 'Saving note';
  h.context.showAutosaveStatus('saved', labels.draftSavedLabel);
  vm.runInContext(modernSource.slice(modernSource.indexOf('    function beginNoteSwitchSave('),
    modernSource.indexOf('    function deferNoteSaveUntilIssues(')), h.context);

  h.context.saveNoteAjax('save', 'list');
  h.requests[0].options.onFailure({
    status: 409,
    getResponseHeader: name => name === 'X-Carlos-Note-Lock-Lost' ? 'true' : null,
  });
  h.requests[0].options.onComplete();

  assert.equal(h.context.lostNoteLock, true);
  assert.equal(h.status.attributes['data-autosave-state'], 'conflict');
  assert.equal(h.status.textContent, labels.draftSaveConflictLabel);
  assert.equal(h.elements[h.context.caseNote].value, 'FAKE later note');
});

for (const outcome of ['refused', 'deferred', 'failed', 'no replacement', 'activated']) {
  test(`filter preserves the lock conflict until a replacement editor is activated (${outcome})`, () => {
    const h = modern();
    const forms = h.context.document.forms;
    const previous = forms.caseManagementEntryForm;
    Object.assign(previous, {method: {}, note_edit: {}, ajax: {}, chain: {}, cloneNode() { return {...this}; }});
    forms.caseManagementViewForm = {method: {}, resetFilter: {}, elements: []};
    h.elements.notCPP = {update() {
      if (outcome === 'activated') forms.caseManagementEntryForm = {noteId: {value: '0'}};
    }};
    Object.assign(h.context, {lostNoteLock: true, fullChart: 'false',
      changeToView: () => outcome !== 'refused', deferNoteSaveUntilIssues: () => outcome === 'deferred',
      Form: {serialize: () => 'fixture=valid'}, showChartLoadError() {},
    });
    const from = modernSource.indexOf('    function filter(');
    vm.runInContext(modernSource.slice(from, modernSource.indexOf('\n    function ', from + 1)), h.context);

    h.context.filter(false, false);
    if (outcome === 'refused' || outcome === 'deferred') assert.equal(h.requests.length, 0);
    else if (outcome === 'failed') h.requests[0].options.onFailure({status: 500});
    else h.requests[0].options.onSuccess({responseText: 'FAKE chart'});

    assert.equal(h.context.lostNoteLock, outcome !== 'activated');
    assert.equal(forms.caseManagementEntryForm === previous, outcome !== 'activated');
    assert.equal(h.editor.value, 'Unsaved H&P + clinical text');
  });
}

// The open editor's keep-alive for its note lock (NoteLockLease, issue #3423).
const renewals = h => h.requests.filter(request => String(request.options.postBody).startsWith('method=renewNoteLock'));
/** Let the editor believe its last report was sent long enough ago for the next to be due. */
const untilDue = h => { h.context.noteLockRenewedAt -= h.context.NOTE_LOCK_RENEWAL_MS; };
/** One tick of the keep-alive's own timer. */
const tick = h => h.intervals[0].fn();
/** Let the promise callbacks the editor queued run. */
const settled = () => new Promise(resolve => setImmediate(resolve));
const signedIn = { ok: true, json: async () => ({ valid: true }) };

/** The editor with a session heartbeat the test answers; each question is recorded. */
function editorWithHeartbeat() {
  const h = modern();
  h.heartbeats = [];
  h.context.ctx = '/carlos';
  h.context.fetch = (url, options) => new Promise((resolve, reject) => h.heartbeats.push({ url, options, resolve, reject }));
  return h;
}
/** A due report whose heartbeat question is answered as given. */
async function report(h, answer = signedIn) {
  untilDue(h); tick(h);
  const asked = h.heartbeats.at(-1);
  if (answer instanceof Error) asked.reject(answer); else asked.resolve(answer);
  await settled();
}

test('the keep-alive runs on its own timer, checked more often than a report is due', () => {
  const h = modern();
  assert.equal(h.intervals.length, 1);
  assert.equal(h.intervals[0].fn, h.context.renewNoteLock);
  // A hidden window's timers run about once a minute; each of those ticks must find a report due.
  assert.ok(h.context.NOTE_LOCK_RENEWAL_MS < 60000);
  assert.ok(h.intervals[0].delay <= h.context.NOTE_LOCK_RENEWAL_MS / 2);
});

test('an open editor reports that it still holds its note, as a background request', async () => {
  const h = editorWithHeartbeat();
  tick(h);
  assert.equal(h.heartbeats.length, 0, 'nothing is due right after the chart opens');

  await report(h);
  assert.equal(renewals(h).length, 1);
  const sent = renewals(h)[0];
  assert.equal(sent.options.method, 'post');
  assert.equal(sent.options.postBody, 'method=renewNoteLock&demographicNo=101&noteId=0');
  assert.equal(sent.url, '/CaseManagementEntry?chartContext=valid');

  tick(h); tick(h);
  assert.equal(h.heartbeats.length, 1, 'the next report waits until it is due');
  await report(h);
  assert.equal(renewals(h).length, 2);
});

// A report to an ended sign-in would be refused, so the editor asks first, the way a save does.
test('the keep-alive asks the session heartbeat first, as a background request that follows no redirect', async () => {
  const h = editorWithHeartbeat();
  untilDue(h); tick(h);
  assert.equal(h.heartbeats.length, 1);
  assert.equal(h.heartbeats[0].url, '/carlos/status/SessionHeartbeat?autoRefresh=true');
  assert.deepEqual({ ...h.heartbeats[0].options }, { credentials: 'same-origin', redirect: 'manual', cache: 'no-store' });
  assert.equal(renewals(h).length, 0, 'nothing is reported before the heartbeat answers');
  h.heartbeats[0].resolve(signedIn);
  await settled();
  assert.equal(renewals(h).length, 1);
});

for (const [name, answer] of [
  ['an ended sign-in', { ok: true, json: async () => ({ valid: false }) }],
  ['a sign-in still choosing its facility', { ok: true, json: async () => ({ valid: true, facilitySelectionPending: true }) }],
  ['an answer that does not say the sign-in is valid', { ok: true, json: async () => ({}) }],
  ['a redirect', { ok: false, type: 'opaqueredirect', status: 0, json: async () => ({ valid: true }) }],
  ['a refusal', { ok: false, status: 403, json: async () => ({ valid: true }) }],
  ['a server error', { ok: false, status: 500, json: async () => ({ valid: true }) }],
  ['an answer that is not JSON', { ok: true, json: async () => { throw new SyntaxError('Unexpected token <'); } }],
  ['an empty answer', { ok: true, json: async () => null }],
  ['no answer', new TypeError('Failed to fetch')],
]) {
  test(`a heartbeat answered by ${name} sends no report, and the editor asks again when the next is due`, async () => {
    const h = editorWithHeartbeat();
    await report(h, answer);
    assert.equal(h.requests.length, 0);
    assert.equal(h.context.lostNoteLock, false);
    assert.notEqual(h.status.attributes['data-autosave-state'], 'conflict');
    assert.deepEqual(h.diagnostics, []);

    await report(h);
    assert.equal(renewals(h).length, 1);
  });
}

test('the keep-alive does not depend on autosave: it is sent while the autosave timer is stopped', async () => {
  const h = editorWithHeartbeat();
  h.context.clearAutoSaveTimer();
  assert.equal(h.timers.length, 0);
  await report(h);
  assert.equal(renewals(h).length, 1);
  assert.equal(h.requests.length, 1, 'the report writes no draft');
});

test('the keep-alive names the saved note it holds and treats an unsaved note as note 0', async () => {
  for (const [field, sent] of [['515', '515'], ['-1', '0'], ['0.731', '0.731']]) {
    const h = editorWithHeartbeat();
    h.context.document.forms.caseManagementEntryForm.noteId.value = field;
    await report(h);
    assert.equal(renewals(h)[0].options.postBody, `method=renewNoteLock&demographicNo=101&noteId=${sent}`);
  }
});

// autoRefresh keeps the report from postponing the inactivity sign-out.
test('the keep-alive is sent with the chart context and the background-request marker', async () => {
  const h = editorWithHeartbeat(); const asked = [];
  h.context.chartActionUrl = path => { asked.push(path); return path + '&chartContext=valid'; };
  await report(h);
  assert.deepEqual(asked, ['/CaseManagementEntry?autoRefresh=true']);
  assert.equal(renewals(h)[0].url, '/CaseManagementEntry?autoRefresh=true&chartContext=valid');
});

// The answer is not shown. A lost lock is reported by the next save or draft save, which is refused.
test('the keep-alive shows nothing, whatever its answer, and keeps reporting', async () => {
  const h = editorWithHeartbeat();
  await report(h);
  const sent = renewals(h)[0];
  assert.deepEqual(Object.keys(sent.options).sort(), ['method', 'postBody'], 'the report has no answer handlers');
  assert.equal(h.context.lostNoteLock, false);
  assert.equal(h.status.textContent, 'Draft saved previously');
  assert.deepEqual(h.status.attributes, {});
  assert.equal(h.editor.value, 'Unsaved H&P + clinical text');

  await report(h);
  assert.equal(renewals(h).length, 2);
});

test('the keep-alive reports the note the editor holds when the heartbeat answers, not the one it held when it asked', async () => {
  const h = editorWithHeartbeat();
  h.context.document.forms.caseManagementEntryForm.noteId.value = '515';
  untilDue(h); tick(h);
  h.context.document.forms.caseManagementEntryForm.noteId.value = '600';
  h.heartbeats[0].resolve(signedIn);
  await settled();
  assert.equal(renewals(h)[0].options.postBody, 'method=renewNoteLock&demographicNo=101&noteId=600');
});

test('no report follows a heartbeat answer that finds the editor closed or its note lost', async () => {
  const closed = editorWithHeartbeat();
  untilDue(closed); tick(closed);
  delete closed.elements.editor;
  closed.heartbeats[0].resolve(signedIn);
  await settled();
  assert.equal(closed.requests.length, 0);

  const lost = editorWithHeartbeat();
  untilDue(lost); tick(lost);
  lost.context.lostNoteLock = true;
  lost.heartbeats[0].resolve(signedIn);
  await settled();
  assert.equal(lost.requests.length, 0);
});

test('nothing is asked without an open editor, without its form, after the note was lost, or without fetch', () => {
  const closed = editorWithHeartbeat();
  delete closed.elements.editor;
  untilDue(closed); tick(closed);

  const formless = editorWithHeartbeat();
  delete formless.context.document.forms.caseManagementEntryForm;
  untilDue(formless); tick(formless);

  const lost = editorWithHeartbeat();
  lost.context.lostNoteLock = true;
  untilDue(lost); tick(lost);

  for (const h of [closed, formless, lost]) {
    assert.equal(h.heartbeats.length, 0);
    assert.equal(h.requests.length, 0);
  }

  const old = modern();
  untilDue(old); tick(old);
  assert.equal(old.requests.length, 0, 'a browser without fetch sends no report and raises no error');
});

test('a heartbeat that cannot be asked at all is passed over', () => {
  const h = editorWithHeartbeat();
  h.context.fetch = () => { throw new TypeError('fetch refused'); };
  untilDue(h); tick(h);
  assert.equal(h.requests.length, 0);
  assert.deepEqual(h.diagnostics, []);
});

test('autosave itself sends no keep-alive', () => {
  const h = editorWithHeartbeat();
  untilDue(h); h.context.backup();
  assert.equal(h.heartbeats.length, 0);
  assert.equal(renewals(h).length, 0);
});

const measurementText = '\nHR    72 bpm\n';
const measurementReceipt = () => Response.json({draftSaved: true, submission: 'form-a', demographicNo: '101', encounterText: measurementText});

function chartMeasurement() {
  const h = modern();
  const source = {};
  const form = h.context.document.forms.caseManagementEntryForm;
  const sign = {disabled: false};
  Object.assign(h.editor, {value: 'Original draft', disabled: false, isConnected: true, focus() {}});
  Object.assign(form, {elements: [h.editor], querySelectorAll: () => [sign], setAttribute() {}, removeAttribute() {}});
  h.status.appendChild = function (button) { this.retryButton = button; };
  h.context.document.createElement = () => ({});
  const chart = {location: new URL('https://clinic.example/carlos/encounter')};
  Object.assign(h.context, {window: chart, AbortSignal, AbortController, Response, ctx: '/carlos', chartContext: 'program-window',
    isExpectedMeasurementSource: candidate => candidate === source, heldNoteReference: () => '0',
    issueUpdatesPending: 0, noteSwitchSavePending: false, noteSavingMessage: 'Saving', alert() {},
    adjustCaseNote() {}, setCaretPosition() {}, noteSaveAwaitingConfirmation: false});
  function declarations(from, to) {
    const start = modernSource.indexOf(from);
    const end = modernSource.indexOf(to, start);
    assert.ok(start >= 0 && end > start);
    vm.runInContext(modernSource.slice(start, end), h.context);
  }
  declarations('var noteSignPreflightPending', 'var insertTemplateError');
  declarations('function beginNoteSwitchSave(', 'function setNoteIssueControlsBusy(');
  declarations('var measurementDraftPending', 'function receiveMessage(');
  function post(value = '72', token = 'form-a') {
    const params = new URLSearchParams({demographicNo: '101', carlosFormSubmission: token, 'inputValue-0': value, 'date-0': '2026-10-15'});
    return h.context.beginMeasurementDraft(source, params)('/carlos/encounter/Measurements?ajax=true', {
      method: 'POST', headers: {'X-Requested-With': 'XMLHttpRequest'}, body: params.toString(),
    });
  }
  return {...h, source, chart, sign, post};
}

test('a server-rotated token releases an uncertain measurement retry for correction', async () => {
  const h = chartMeasurement();
  const tokenField = {value: 'form-a'};
  const replacement = '487fb4f1-8fc1-4d2e-9e60-e875f13474a4';
  h.source.document = {querySelector: () => tokenField};
  h.source.fetch = async () => { throw new Error('Connection closed'); };
  h.chart.fetch = async () => Response.json({errors: ['Invalid reading'], demographicNo: '101',
    submission: 'form-a', replacementSubmission: replacement});
  assert.deepEqual((await (await h.post('invalid')).json()).errors, ['Invalid reading']);
  assert.equal(h.editor.disabled, false);
  assert.equal(h.sign.disabled, false);
  assert.equal(tokenField.value, replacement);
  h.source.fetch = async (url, options) => {
    assert.equal(new URLSearchParams(options.body).get('inputValue-0'), '72');
    return Response.json({draftSaved: true, submission: replacement, demographicNo: '101', encounterText: measurementText});
  };
  await h.post('72', replacement);
  assert.equal(h.editor.value, 'Original draft' + measurementText);
});

test('backup leaves an unchanged acknowledged measurement draft alone and still detects an observation date edit', async () => {
  const h = chartMeasurement();
  h.context.origCaseNote = h.editor.value;
  h.context.showAutosaveStatus('failed', 'The previous draft save failed');
  h.source.fetch = async () => measurementReceipt();
  await h.post();
  assert.equal(h.context.acknowledgedDrafts.get(h.editor).text, h.editor.value);
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  assert.match(h.status.textContent, /^Draft saved /);
  h.context.backup();
  assert.equal(h.requests.length, 0, 'the measurement transaction already saved this text');
  assert.equal(h.context.origCaseNote, 'Original draft', 'the explicit save/discard baseline stays intact');

  h.elements.observationDate.value = 'tomorrow';
  h.context.backup();
  assert.equal(h.requests.length, 1, 'the observation date edit still schedules a backup');
});

test('a stalled measurement response body times out and recovers without AbortSignal.timeout', async () => {
  const h = chartMeasurement();
  h.context.AbortSignal = {};
  h.status.textContent = '';
  const timers = new Map();
  let sequence = 0;
  h.context.setTimeout = (fn, ms) => { timers.set(++sequence, {fn, ms}); return sequence; };
  h.context.clearTimeout = id => timers.delete(id);
  let started;
  const readingBody = new Promise(resolve => { started = resolve; });
  let firstSignal;
  h.source.fetch = async (url, options) => {
    firstSignal = options.signal;
    return {ok: true, clone: () => ({json() { started(); return new Promise(() => {}); }})};
  };
  h.chart.fetch = async () => measurementReceipt();
  const saving = h.post();
  await Promise.race([readingBody, saving.then(() => assert.fail('the incomplete response body was accepted'))]);
  assert.equal(timers.size, 1);
  const deadline = [...timers.values()][0];
  assert.equal(deadline.ms, 30000);
  deadline.fn();
  await saving;
  assert.equal(firstSignal.aborted, true);
  assert.equal(timers.size, 0);
  assert.equal(h.editor.value, 'Original draft' + measurementText);
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  assert.match(h.status.textContent, /^Draft saved /);
});

test('a lost measurement receipt replaces the opened draft ID on retry without a second backup', async () => {
  const h = chartMeasurement();
  h.context.origCaseNote = h.editor.value;
  const openedDraft = {value: '41'};
  h.context.document.forms.caseManagementEntryForm.elements.encounterDraftId = openedDraft;
  const requests = [];
  h.source.fetch = async (url, options) => {
    requests.push(options.body);
    throw new TypeError('The first acknowledgment was lost');
  };
  h.chart.fetch = async (url, options) => {
    requests.push(options.body);
    const replay = measurementReceipt();
    replay.headers.set('X-Carlos-Encounter-Draft-Id', '42');
    return replay;
  };
  await h.post();
  assert.equal(requests.length, 2);
  assert.equal(new URLSearchParams(requests[0]).get('encounterDraftId'), '41');
  assert.equal(requests[1], requests[0]);
  assert.equal(openedDraft.value, '42');
  assert.equal(h.editor.value, 'Original draft' + measurementText);
  assert.equal(h.status.attributes['data-autosave-state'], 'saved');
  h.context.backup();
  assert.equal(h.requests.length, 0);
});

test('a lost measurement receipt retries the same request and keeps concurrent template text unsaved', async () => {
  const h = chartMeasurement();
  h.context.showAutosaveStatus('saved', 'Earlier draft saved');
  const attempts = [];
  let loseFirst;
  h.source.fetch = (url, options) => { attempts.push(options); return new Promise((resolve, reject) => { loseFirst = reject; }); };
  h.chart.fetch = async (url, options) => { attempts.push(options); return measurementReceipt(); };
  const saving = h.post();
  h.context.writeToEncounterNote({responseText: '\nTemplate text'});
  assert.equal(h.editor.value, 'Original draft');
  h.editor.value += ' local edit';
  loseFirst(new TypeError('The first acknowledgment was lost'));
  await saving;
  assert.equal(attempts.length, 2);
  assert.equal(attempts[0].body, attempts[1].body);
  assert.equal(new URLSearchParams(attempts[1].body).get('note'), 'Original draft');
  assert.equal(h.editor.value, 'Original draft local edit' + measurementText + '\nTemplate text');
  assert.equal(h.context.acknowledgedDrafts.get(h.editor).text, 'Original draft' + measurementText);
  assert.equal(h.status.attributes['data-autosave-state'], 'unsaved');
  assert.equal(h.status.textContent, 'Draft has unsaved changes.');
  h.context.backup();
  assert.equal(new URLSearchParams(h.requests[0].options.postBody).get('note'), h.editor.value);
});

test('two uncertain measurement replies block stale saves and signing until the original receipt is confirmed', async () => {
  const h = chartMeasurement();
  const attempts = [];
  h.source.fetch = async (url, options) => { attempts.push(options.body); throw new TypeError('First reply lost'); };
  h.chart.fetch = async (url, options) => { attempts.push(options.body); return Response.json({draftSaved: true, submission: 'wrong'}); };
  await assert.rejects(h.post());
  assert.equal(h.editor.disabled, true);
  assert.equal(h.sign.disabled, true);
  assert.equal(h.context.noteSaveAwaitingConfirmation, true);
  h.context.backup();
  assert.equal(h.requests.length, 0);
  assert.equal(h.context.deferNoteSaveUntilIssues(() => assert.fail('A stale draft must not be signed')), true);
  h.context.writeToEncounterNote({responseText: '\nLate template'});
  assert.throws(() => h.post('90'), 'A changed measurement form cannot replace the retained request');
  let confirm;
  h.chart.fetch = (url, options) => { attempts.push(options.body); return new Promise(resolve => { confirm = resolve; }); };
  h.status.retryButton.onclick();
  const fromPopup = h.post();
  confirm(measurementReceipt());
  await fromPopup;
  assert.equal((await h.post()).status, 200, 'the original popup can retrieve the confirmed chart retry');
  assert.equal(attempts.length, 3, 'chart and popup share one reconciliation');
  assert.equal(new Set(attempts).size, 1);
  assert.equal(h.editor.value, 'Original draft' + measurementText + '\nLate template');
  assert.equal(h.context.acknowledgedDrafts.get(h.editor).text, 'Original draft' + measurementText);
  assert.equal(h.editor.disabled, false);
  assert.equal(h.sign.disabled, false);
  assert.equal(h.context.noteSaveAwaitingConfirmation, false);
});

test('measurement validation releases the editor while an ambiguous HTTP failure is reported immediately and stays recoverable', async () => {
  const h = chartMeasurement();
  let calls = 0;
  h.chart.fetch = () => assert.fail('An explicit HTTP failure must be returned before a user retries');
  h.source.fetch = async () => { ++calls; return Response.json({errors: ['Invalid reading']}, {status: 400}); };
  const invalid = await h.post();
  assert.equal(invalid.status, 400);
  assert.deepEqual(await invalid.json(), {errors: ['Invalid reading']});
  assert.equal(h.editor.disabled, false);
  h.source.fetch = async () => { ++calls; return new Response('Gateway timeout', {status: 504}); };
  const gateway = await h.post();
  assert.equal(gateway.status, 504);
  assert.equal(await gateway.text(), 'Gateway timeout');
  assert.equal(calls, 2);
  assert.equal(h.editor.disabled, true);
  h.chart.fetch = async () => Response.json({errors: ['Receipt unavailable']}, {status: 409});
  assert.equal((await h.post()).status, 409);
  assert.equal(h.editor.disabled, true, 'a subsequent refusal cannot disprove the earlier commit');
  h.chart.fetch = async () => measurementReceipt();
  await h.post();
  assert.equal(h.editor.disabled, false);
  assert.equal(h.editor.value, 'Original draft' + measurementText);
});

for (const [status, uncertain] of [[422, false], [408, true], [503, true]]) {
  test(`a stalled HTTP ${status} measurement error body releases the popup with the received status`, async () => {
    const h = chartMeasurement();
    let started;
    const readingBody = new Promise(resolve => { started = resolve; });
    h.source.fetch = async () => ({status, ok: false, clone: () => ({text() {
      started();
      return new Promise(() => {});
    }})});
    h.chart.fetch = () => assert.fail('The received error status must not automatically resubmit the group');
    const saving = h.post();
    await Promise.race([readingBody, saving.then(() => assert.fail('The unread error body escaped its deadline'))]);
    assert.equal(h.timers.length, 1);
    h.timers[0]();
    const response = await saving;
    assert.equal(response.status, status);
    await assert.rejects(response.json(), SyntaxError, 'the popup can immediately display its failure message');
    assert.equal(h.editor.disabled, uncertain);
    assert.equal(h.sign.disabled, uncertain);
    assert.equal(h.editor.value, 'Original draft');
    if (uncertain) assert.equal(typeof h.status.retryButton.onclick, 'function');
  });
}
