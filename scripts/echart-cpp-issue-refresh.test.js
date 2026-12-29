/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js.jsp'), 'utf8');
const ajaxSource = fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/carlos-ajax.js'), 'utf8');
const chartHelper = chartActionUrlSource(source);

// Run the production CPP save and its two-stage issue refresh, including the
// barrier that keeps an encounter save from racing stale issue fields (#4699).
function harness(checked = [true], issueChange = '') {
  const requests = []; const updates = []; const alerts = []; const errors = [];
  let changeValue = issueChange;
  const fields = {
    reloadUrl: { value: '/reload' }, containerDiv: { value: 'cpp.socialHistory' },
    issueChange: { get value() { return changeValue; }, set value(value) { changeValue = String(value); } },
    channel: { style: {} }, showEditNote: { style: {} },
    // Stands for the fields of the open note, which every answered edit request brings.
    observationDate: { value: 'original date' },
    'cpp.socialHistory': { id: 'cpp.socialHistory', update: text => { fields.cppText = text; } },
    unresolvedIssues: { id: 'unresolvedIssues', children: [], querySelector: () => null, appendChild(child) { this.children.push(child); }, update: text => { fields.issuesText = text; } },
  };
  const cppForm = {
    action: '/carlos/CaseManagementEntry?method=issueNoteSave',
    elements: { noteEditTxt: { value: 'synthetic CPP item' } },
    querySelectorAll: selector => {
      assert.equal(selector, 'input[name="issue_id"]');
      return checked.map(value => ({ checked: value }));
    },
    serialize: () => `issueChange=${fields.issueChange.value}`,
  };
  fields.frmIssueNotes = cppForm;
  const context = {
    caseNote: 'caseNote_note01', demographicNo: '123', ctx: '/carlos', chartContext: '',
    origObservationDate: 'original date', noteIssuesChanged: false,
    savingNoteError: 'save failed', CONTROL_CHAR_PATTERN_2: /unused/,
    sanitizeElementByPattern: () => {},
    document: { createElement: () => ({setAttribute() {}}), forms: { frmIssueNotes: cppForm, caseManagementEntryForm: { method: {}, ajax: {}, querySelectorAll: () => [] } } },
    Form: { serialize: () => 'fixture=form' },
    CarlosAjax: {
      request: (url, options) => requests.push({ url, options }),
      updater: (target, url, options) => updates.push({ target, url, options }),
    },
    $: id => fields[id], alert: message => alerts.push(message),
    console: { error: (...args) => errors.push(args) },
    // A save is accepted only when its response URL is the action's own (#5868).
    URL, URLSearchParams, window: { location: { href: 'https://emr.example.invalid/carlos/CaseManagementEntry?method=edit' } },
  };
  vm.createContext(context);
  vm.runInContext(chartHelper, context);
  for (const [from, to] of [
    ['function updateCPPNote()', '    function clickLoadDiv('],
    ['    function loadDiv(', '    var expandedIssues'],
    ['    var ajaxRequest;', '    function submitIssue('],
  ]) {
    const start = source.indexOf(from); const end = source.indexOf(to, start);
    assert.ok(start > 0 && end > start);
    vm.runInContext(source.slice(start, end), context);
  }
  context.updateIssueError = 'issue refresh failed';
  context.issueSaveError = 'save refused; retry Save';
  context.cppSaveError = 'CPP save failed; retry CPP Save';
  context.chartLoadError = 'chart load failed';
  context.issueSidebarRefreshError = 'sidebar refresh failed; saving remains available';
  return { context, requests, updates, fields, alerts, errors };
}

for (const [name, checked, changed] of [
  ['one checked issue', [true], ''],
  ['several checked issues', [true, true], ''],
  ['an unchecked issue', [true, false], ''],
  ['no issue checkboxes', [], ''],
  ['a newly assigned issue', [true, true], 'true'],
]) {
  for (const responseText of ['', '<p>saved CPP item</p>']) {
    test(`CPP save with ${name} refreshes both issue fragments after ${responseText ? 'a nonempty' : 'an empty'} response`, () => {
      const h = harness(checked, changed);
      assert.equal(h.context.updateCPPNote(), false);
      assert.equal(h.requests.length, 1);
      assert.equal(h.updates.length, 0, 'do not refresh before the CPP save succeeds');
      assert.equal(new URLSearchParams(h.requests[0].options.postBody).get('issueChange'),
        checked.includes(false) ? 'true' : changed, 'preserve actual issue-change detection');

      h.requests[0].options.onSuccess({ status: 200, responseText });
      assert.equal(h.updates.length, 1);
      assert.equal(h.updates[0].target.success, 'sig01');
      assert.equal(h.updates[0].url, '/carlos/CaseManagementEntry');
      assert.equal(h.context.document.forms.caseManagementEntryForm.method.value, 'edit');
      let saves = 0;
      assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), true);
      h.updates[0].options.onSuccess({ status: 200 });
      h.updates[0].options.onComplete({ updateSucceeded: true, status: 200 });
      assert.equal(saves, 0, 'wait for Unresolved Issues too');
      assert.equal(h.requests.length, 2);
      const refresh = h.requests[1];
      const url = new URL(refresh.url, 'https://example.invalid');
      assert.equal(url.pathname, '/carlos/encounter/displayIssues');
      assert.equal(url.searchParams.get('cmd'), 'unresolvedIssues');
      assert.equal(url.searchParams.get('demographicNo'), '123');
      refresh.options.onSuccess({ status: 200, responseText: '<p>current issues</p>' });
      refresh.options.onComplete({ status: 200 });
      assert.equal(h.fields.issuesText, '<p>current issues</p>');
      assert.equal(saves, 1);
      assert.deepEqual(h.alerts, []);
      assert.deepEqual(h.errors, []);
    });
  }
}

test('a failed CPP save restores the editor without requesting issue refreshes', () => {
  const h = harness();
  h.context.updateCPPNote();
  h.requests[0].options.onFailure({ status: 500 });
  assert.equal(h.fields.showEditNote.style.display, 'block');
  assert.equal(h.fields.channel.style.visibility, 'hidden');
  assert.equal(h.requests.length, 1);
  assert.equal(h.updates.length, 0);
  assert.deepEqual(h.alerts, ['CPP save failed; retry CPP Save 500']);
  assert.deepEqual(h.errors, []);
});

test('a CPP save refused for a date keeps the editor open at that date and says how to type it', () => {
  const h = harness();
  h.context.cppDateError = 'enter the date as YYYY-MM-DD';
  const calls = [];
  h.fields.resolutiondate = { value: 'June 2019', focus: () => calls.push('focus'), select: () => calls.push('select') };
  h.context.updateCPPNote();
  h.requests[0].options.onFailure({ status: 400,
    getResponseHeader: name => name === 'X-Carlos-Cpp-Date-Field' ? 'resolutiondate' : null });
  assert.equal(h.fields.showEditNote.style.display, 'block');
  assert.equal(h.fields.resolutiondate.value, 'June 2019', 'the typed date is kept');
  assert.deepEqual(calls, ['focus', 'select']);
  assert.deepEqual(h.alerts, ['enter the date as YYYY-MM-DD']);
  assert.equal(h.requests.length, 1);
  assert.equal(h.updates.length, 0);
});

test('a CPP save refused for another reason keeps its own message', () => {
  const h = harness();
  h.context.cppDateError = 'enter the date as YYYY-MM-DD';
  h.context.updateCPPNote();
  h.requests[0].options.onFailure({ status: 400, getResponseHeader: () => null });
  assert.equal(h.fields.showEditNote.style.display, 'block');
  assert.deepEqual(h.alerts, ['CPP save failed; retry CPP Save 400']);
});

// After the inactivity limit (or with a facility still to be chosen) the login filter
// redirects the CPP save, and the browser follows it to that page as HTTP 200 (#5868).
// A saved item is answered by issueNoteSave's own redirect, to the refreshed CPP listing.
const SIGNED_OUT = 'not saved; sign in again';
for (const [name, landing] of [['the sign-in page', '/carlos/logoutPage'], ['facility selection', '/carlos/select_facility']]) {
  test(`a CPP save redirected to ${name} is not saved and reopens the editor with the typed text`, () => {
    const h = harness();
    h.context.sessionEndedNotSavedError = SIGNED_OUT;
    h.context.updateCPPNote();
    assert.equal(h.fields.showEditNote.style.display, 'none');
    h.requests[0].options.onSuccess({ status: 200, responseText: '<form id="loginForm">sign in</form>',
      responseURL: `https://emr.example.invalid${landing}` });
    assert.equal(h.fields.cppText, undefined, 'the CPP panel is not replaced by the sign-in page');
    assert.equal(h.fields.frmIssueNotes.elements.noteEditTxt.value, 'synthetic CPP item', 'the typed CPP text is kept');
    assert.equal(h.fields.showEditNote.style.display, 'block');
    assert.equal(h.fields.channel.style.visibility, 'hidden');
    assert.equal(h.updates.length, 0, 'no issue refresh for an unsaved item');
    assert.equal(h.requests.length, 1);
    assert.deepEqual(h.alerts, [SIGNED_OUT]);
    assert.deepEqual(h.errors, []);
  });
}

test('a CPP save refused with 401 reopens the editor and says to sign in again', () => {
  const h = harness();
  h.context.sessionEndedNotSavedError = SIGNED_OUT;
  h.context.updateCPPNote();
  h.requests[0].options.onFailure({ status: 401 });
  assert.equal(h.fields.showEditNote.style.display, 'block');
  assert.equal(h.fields.cppText, undefined);
  assert.equal(h.fields.frmIssueNotes.elements.noteEditTxt.value, 'synthetic CPP item', 'the typed CPP text is kept');
  assert.equal(h.updates.length, 0);
  assert.deepEqual(h.alerts, [SIGNED_OUT]);
});

for (const [name, landing] of [
  // issueNoteSave answers a saved item with listCPPNotes, a 302 to the refreshed listing.
  ['the redirect to its refreshed CPP listing', '/carlos/CaseManagementView?method=listNotes&providerNo=1&demographicNo=123&issue_code=SocHistory'],
  ['the save action itself', '/carlos/CaseManagementEntry?method=issueNoteSave'],
]) {
  test(`a CPP save answered by ${name} is saved and refreshed`, () => {
    const h = harness();
    h.context.sessionEndedNotSavedError = SIGNED_OUT;
    h.context.updateCPPNote();
    h.requests[0].options.onSuccess({ status: 200, responseText: '<p>saved CPP item</p>',
      responseURL: `https://emr.example.invalid${landing}` });
    assert.equal(h.fields.cppText, '<p>saved CPP item</p>');
    assert.equal(h.updates.length, 1);
    assert.deepEqual(h.alerts, []);
  });
}

test('CPP refresh preserves the latest unsaved selections by issue id before a queued save resumes', () => {
  const h = harness();
  const checkbox = (id, checked) => ({ checked, getAttribute: () => id });
  let checkboxes = [checkbox('41', false), checkbox('42', true)];
  h.context.document.forms.caseManagementEntryForm.querySelectorAll = () => checkboxes;
  h.context.updateCPPNote();
  h.requests[0].options.onSuccess({ status: 200, responseText: '' });
  // A clinician can change a checkbox while the refresh request is in flight.
  checkboxes[0].checked = true;
  checkboxes[1].checked = false;
  h.updates[0].options.onSuccess({ status: 200 });
  // edit() rebuilds persisted selections, and a new CPP issue can reorder them.
  checkboxes = [checkbox('43', false), checkbox('42', true), checkbox('41', false)];
  let saved;
  h.context.deferNoteSaveUntilIssues(() => { saved = checkboxes.map(box => box.checked); });
  h.updates[0].options.onComplete({ updateSucceeded: true, status: 200 });
  assert.deepEqual(checkboxes.map(box => box.checked), [false, false, true]);
  assert.equal(saved, undefined);
  h.requests[1].options.onSuccess({ status: 200, responseText: '' });
  h.requests[1].options.onComplete({ status: 200 });
  assert.deepEqual(saved, [false, false, true]);
});

test('ordinary editor loads use persisted selections without preserving another note\'s checklist', () => {
  const h = harness();
  h.context.document.forms.caseManagementEntryForm.querySelectorAll = () => {
    throw new Error('initial note load must not inspect the previous editor selections');
  };
  h.context.ajaxUpdateIssues('edit', 'sig01');
  h.updates[0].options.onSuccess({ status: 200 });
  h.updates[0].options.onComplete({ updateSucceeded: true, status: 200 });
  assert.equal(h.requests.length, 1);
  h.requests[0].options.onSuccess({ status: 200, responseText: '' });
  h.requests[0].options.onComplete({ status: 200 });
  assert.deepEqual(h.errors, []);
});

test('an encounter save requested before the CPP response waits for both refreshes and restored selections', () => {
  const h = harness();
  const checkbox = (id, checked) => ({ checked, getAttribute: () => id });
  let boxes = [checkbox('41', true), checkbox('42', false)];
  h.context.document.forms.caseManagementEntryForm.querySelectorAll = () => boxes;
  h.context.updateCPPNote();
  assert.equal(h.context.issueUpdatesPending, 1, 'register before sending the CPP request');
  const saves = [];
  assert.equal(h.context.deferNoteSaveUntilIssues(() => saves.push('old choice')), true);
  assert.equal(h.context.deferNoteSaveUntilIssues(() => saves.push(boxes.map(box => box.checked))), true);
  h.requests[0].options.onSuccess({ status: 200, responseText: '' });
  assert.deepEqual(saves, []);
  assert.equal(h.context.issueUpdatesPending, 1, 'transfer the existing slot to the refresh');
  h.updates[0].options.onSuccess({ status: 200 });
  boxes = [checkbox('42', true), checkbox('43', false), checkbox('41', false)];
  h.updates[0].options.onComplete({ updateSucceeded: true, status: 200 });
  assert.deepEqual(saves, []);
  h.requests[1].options.onSuccess({ status: 200, responseText: '' });
  h.requests[1].options.onComplete({ status: 200 });
  assert.deepEqual(saves, [[false, false, true]]);
  assert.equal(h.context.issueUpdatesPending, 0);
  h.requests[1].options.onComplete({ status: 200 });
  assert.deepEqual(saves, [[false, false, true]], 'completion cannot release or save twice');
  assert.equal(h.context.issueUpdatesPending, 0);
});

for (const phase of ['CPP POST', 'note refresh', 'request setup', 'refresh setup', 'selection restore']) {
  test(`a failed ${phase} releases the CPP barrier, cancels the queued save, and permits explicit recovery`, () => {
    const h = harness();
    let saves = 0;
    if (phase === 'request setup') {
      h.context.CarlosAjax.request = () => {
        assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), true);
        throw new Error('request setup failed');
      };
    }
    h.context.updateCPPNote();
    if (phase !== 'request setup') {
      h.context.deferNoteSaveUntilIssues(() => saves++);
      if (phase === 'CPP POST') h.requests[0].options.onFailure({ status: 500 });
      else {
        if (phase === 'refresh setup') h.context.CarlosAjax.updater = () => { throw new Error('refresh setup failed'); };
        h.requests[0].options.onSuccess({ status: 200, responseText: '' });
        if (phase !== 'refresh setup') {
          h.updates[0].options.onSuccess({ status: 200 });
          if (phase === 'selection restore') {
            h.context.document.forms.caseManagementEntryForm.querySelectorAll = () => { throw new Error('restore failed'); };
          }
          h.updates[0].options.onComplete({ updateSucceeded: true, status: phase === 'note refresh' ? 500 : 200 });
          if (['Unresolved Issues', 'panel rendering'].includes(phase)) {
            if (phase === 'panel rendering') {
              h.fields.unresolvedIssues.update = () => { throw new Error('render failed'); };
              assert.throws(() => h.requests[1].options.onSuccess({ status: 200, responseText: '' }), /render failed/);
            }
            h.requests[1].options.onComplete({ status: phase === 'Unresolved Issues' ? 500 : 200 });
          }
        }
      }
    }
    assert.equal(h.context.issueUpdatesPending, 0);
    assert.equal(h.context.issueUpdateFailed, true);
    assert.equal(h.context.queuedNoteSave, null);
    assert.equal(saves, 0);
    assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), true, 'incomplete issue state blocks a new save');
    // A fresh, successful refresh recovers the barrier, but never resurrects the failed save.
    h.context.CarlosAjax.updater = (target, url, options) => h.updates.push({ target, url, options });
    h.context.loadDiv = (div, url, limit, complete) => complete(true);
    h.context.ajaxUpdateIssues('edit', 'sig01');
    h.updates.at(-1).options.onComplete({ updateSucceeded: true, status: 200 });
    assert.equal(h.context.issueUpdatesPending, 0);
    assert.equal(h.context.issueUpdateFailed, false);
    assert.equal(saves, 0);
    assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), false);
  });
}

test('a CPP save cannot start while an encounter save owns the editor', () => {
  const h = harness();
  h.context.noteSwitchSavePending = true;
  h.context.updateCPPNote();
  assert.equal(h.requests.length, 0);
  assert.equal(h.context.issueUpdatesPending, 0);
  assert.equal(h.alerts.length, 1);
});

test('a CPP refresh waits behind an older editor refresh so its new issues cannot be overwritten', () => {
  const h = harness();
  const checkbox = (id, checked) => ({ checked, getAttribute: () => id });
  let boxes = [checkbox('41', true), checkbox('42', false)];
  h.context.document.forms.caseManagementEntryForm.querySelectorAll = () => boxes;
  h.context.ajaxUpdateIssues('edit', 'sig01');
  h.context.updateCPPNote();
  let saved;
  h.context.deferNoteSaveUntilIssues(() => { saved = boxes.map(box => [box.getAttribute(), box.checked]); });
  h.requests[0].options.onSuccess({ status: 200, responseText: '' });
  assert.equal(h.updates.length, 1, 'do not send the CPP refresh while the old editor request is pending');
  h.updates[0].options.onSuccess({ status: 200 });
  h.updates[0].options.onComplete({ updateSucceeded: true, status: 200 });
  assert.equal(h.updates.length, 1, 'also wait for the old Unresolved Issues request');
  h.requests[1].options.onSuccess({ status: 200, responseText: 'old issues' });
  h.requests[1].options.onComplete({ status: 200 });
  assert.equal(h.updates.length, 2);
  assert.equal(saved, undefined);
  h.updates[1].options.onSuccess({ status: 200 });
  boxes = [checkbox('43', false), checkbox('42', true), checkbox('41', false)];
  h.updates[1].options.onComplete({ updateSucceeded: true, status: 200 });
  assert.equal(saved, undefined);
  h.requests[2].options.onSuccess({ status: 200, responseText: 'CPP-created issues' });
  h.requests[2].options.onComplete({ status: 200 });
  assert.equal(h.fields.issuesText, 'CPP-created issues');
  assert.deepEqual(saved, [['43', false], ['42', false], ['41', true]]);
  assert.equal(h.context.issueUpdatesPending, 0);
  assert.equal(h.context.issueRefreshPending, false);
});

for (const rendering of ['success', 'throws', 'missing target']) {
  test(`the real AJAX adapter ${rendering === 'success' ? 'releases a save after rendering both fragments' : `blocks a save when note rendering ${rendering}`}`, () => {
    const h = harness(); const xhrs = [];
    h.context.document.querySelector = () => null;
    h.context.document.getElementById = id => h.fields[id] || null;
    if (rendering !== 'missing target') h.fields.sig01 = {
      set innerHTML(value) {
        if (rendering === 'throws') throw new Error('synthetic DOM installation failure');
        h.fields.noteFragment = value;
      },
    };
    h.context.XMLHttpRequest = class {
      constructor() { xhrs.push(this); }
      open(method, url) { this.responseURL = url; }
      setRequestHeader() {}
      send() {}
      respond(responseText) { this.status = 200; this.responseText = responseText; this.onload(); }
    };
    vm.runInContext(ajaxSource, h.context);
    let saves = 0;
    h.context.updateCPPNote();
    h.context.deferNoteSaveUntilIssues(() => saves++);
    xhrs[0].respond('');
    xhrs[1].respond('<p>current note issues</p>');
    assert.equal(saves, 0);
    if (rendering === 'success') {
      assert.equal(h.fields.noteFragment, '<p>current note issues</p>');
      assert.equal(h.context.issueUpdatesPending, 1);
      xhrs[2].respond('<p>current unresolved issues</p>');
      assert.equal(saves, 1);
      assert.equal(h.context.issueUpdateFailed, false);
    } else {
      assert.equal(xhrs.length, 2, 'failed note rendering cannot advance to a successful sidebar completion');
      assert.equal(h.context.issueUpdateFailed, true);
      assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), true);
      assert.deepEqual(h.alerts, ['issue refresh failed', 'save refused; retry Save']);
    }
    assert.equal(h.context.issueUpdatesPending, 0);
    assert.equal(h.context.issueRefreshPending, false);
    assert.equal(h.context.queuedNoteSave, null);
  });
}


test('hidden optional issue modules do not block a queued note save', () => {
  const h = harness();
  delete h.fields.unresolvedIssues;
  let completed;
  h.context.onIssueUpdate(value => { completed = value; });
  assert.equal(completed, true);
  assert.equal(h.requests.length, 0);
  assert.deepEqual(h.alerts, []);
});

test('issue refresh replaces complete visible modules and refreshes resolved issues', () => {
  const h = harness();
  h.fields.resolvedIssues = {};
  const loaded = [];
  h.context.loadDiv = (div, url, limit, done) => { loaded.push(div); done(true); };
  let completed;
  h.context.onIssueUpdate(value => { completed = value; });
  assert.deepEqual(loaded, ['unresolvedIssues', 'resolvedIssues']);
  assert.equal(completed, true);
});

test('a module failure displays text without inserting response HTML', () => {
  const h = harness();
  h.context.loadDiv('unresolvedIssues', '/module', 0);
  h.requests[0].options.onFailure({status: 500, responseText: '<style>body{display:none}</style><script>bad()</script>'});
  assert.equal(h.fields.issuesText, undefined);
  assert.equal(h.fields.unresolvedIssues.children[0].textContent.includes('<'), false);
  assert.match(h.fields.unresolvedIssues.children[0].textContent, /500/);
});


test('resolved issue refresh has a real Struts route and the correct module handler', () => {
  const mappings = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/classes/struts-encounter.xml'), 'utf8');
  assert.equal((mappings.match(/<action name="encounter\/displayResolvedIssues"/g) || []).length, 1);
  assert.match(mappings, /action name="encounter\/displayResolvedIssues" class="io\.github\.carlos_emr\.carlos\.encounter\.pageUtil\.EctDisplayResolvedIssues2Action"/);
});

for (const failedModule of ['unresolvedIssues', 'resolvedIssues']) {
  test(`a failed ${failedModule} presentation refresh permits queued and subsequent Save/Sign`, () => {
    const h = harness();
    h.fields.resolvedIssues = {};
    const done = h.context.beginIssueUpdate();
    const pending = [];
    h.context.loadDiv = (id, url, limit, complete) => pending.push({id, complete});
    h.context.onIssueUpdate(done);
    let saves = 0;
    assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), true);
    for (const module of pending) module.complete(module.id !== failedModule);
    assert.equal(saves, 1);
    assert.deepEqual(h.alerts, ['sidebar refresh failed; saving remains available'],
      'a presentation failure must not report that the confirmed clinical save was refused');
    assert.equal(h.context.issueUpdateFailed, false);
    assert.equal(h.context.deferNoteSaveUntilIssues(() => saves++), false);
    // Re-rendering the failed module succeeds without a new clinical mutation.
    h.context.loadDiv = (id, url, limit, complete) => complete(true);
    h.context.onIssueUpdate(value => assert.equal(value, true));
    assert.equal(h.context.issueUpdatesPending, 0);
  });
}

for (const intent of ['Save', 'Sign & Save']) {
  test(`${intent} reconciles a failed CPP request before saving and never revives its dropped intent`, () => {
    const h = harness();
    h.fields.caseNote_note01 = {parentNode: {id: 'n01'}};
    let dropped = 0; let saved = 0;
    h.context.updateCPPNote();
    h.context.deferNoteSaveUntilIssues(() => dropped++);
    h.requests[0].options.onFailure({status: 409});
    assert.equal(dropped, 0);
    assert.equal(h.context.queuedNoteSave, null);
    assert.equal(h.context.deferNoteSaveUntilIssues(() => saved++), true);
    assert.equal(saved, 0);
    assert.equal(h.updates.length, 1);
    h.updates[0].options.onSuccess({status: 200});
    h.updates[0].options.onComplete({status: 200, updateSucceeded: true});
    assert.equal(saved, 0);
    h.requests[1].options.onSuccess({status: 200, responseText: 'confirmed clinical issues'});
    h.requests[1].options.onComplete({status: 200});
    assert.equal(saved, 1);
    assert.equal(dropped, 0);
    assert.equal(h.context.issueUpdateFailed, false);
    assert.equal(h.context.issueUpdatesPending, 0);
  });
}

for (const method of ['issueChange', 'makeIssue', 'issueDelete', 'edit']) {
  test(`${method} preserves unsaved clinical fields and issue selections through rendering before a queued save`, () => {
    const h = harness();
    delete h.fields.unresolvedIssues;
    const checkbox = (id, checked) => ({checked, getAttribute: () => id});
    let boxes = [checkbox('41', true), checkbox('42', false)];
    const values = {encTypeSelect101: 'custom telephone', encTypeSelect101_combo: 'custom telephone',
      observationDate: '09-Nov-2026 10:23', hourOfEncounterTime: '1', minuteOfEncounterTime: '25',
      hourOfEncTransportationTime: '0', minuteOfEncTransportationTime: '15'};
    for (const [id, value] of Object.entries(values)) h.fields[id] = {id, value};
    const form = h.context.document.forms.caseManagementEntryForm;
    form.querySelectorAll = selector => selector.includes('data-issue-id') ? boxes : Object.keys(values).map(id => h.fields[id]);
    h.context.noteIssuesChanged = true;
    h.context.origObservationDate = '08-Nov-2026 09:00';
    h.context.ajaxUpdateIssues(method, 'sig101', method === 'edit' ? true : undefined);
    let saved;
    h.context.deferNoteSaveUntilIssues(() => {
      saved = {boxes: boxes.map(box => box.checked), fields: Object.fromEntries(Object.keys(values).map(id => [id, h.fields[id].value]))};
    });
    h.updates[0].options.onSuccess({status: 200});
    // Simulate the server-rendered fragment restoring the stored values and
    // resetting the date baseline, as the actual JSP does.
    boxes = [checkbox('42', true), checkbox('43', true), checkbox('41', false)];
    Object.keys(values).forEach(id => { h.fields[id] = {id, value: 'stored'}; });
    h.context.origObservationDate = 'stored';
    h.updates[0].options.onComplete({status: 200, updateSucceeded: true});
    assert.deepEqual(saved, {boxes: [false, true, true], fields: values});
    assert.equal(h.context.origObservationDate, '08-Nov-2026 09:00');
    assert.equal(h.context.noteIssuesChanged, true);
    if (method === 'edit') {
      const body = new URLSearchParams(h.updates[0].options.postBody);
      assert.equal(body.get('preserveIssueEditor'), 'true');
      assert.equal(body.get('forceNote'), 'true');
    }
    assert.deepEqual(h.alerts, []);
  });
}

test('a delayed CPP refresh preserves queued status choices and deletion across checklist reordering', () => {
  const h = harness();
  delete h.fields.unresolvedIssues;
  h.context.removeIssue = () => {};
  // A deletion saves the note, so it reads the editor and holds back autosave until it is answered.
  Object.assign(h.context, {lostNoteLock: false, autoSaveTimer: 0, clearTimeout: () => {}, setTimer: () => {},
    clearAutoSaveTimer: () => {}, $F: () => 'FAKE open note'});
  function control(issueId, index, flag, value) {
    const row = {querySelector: selector => selector.includes('checkbox')
      ? {getAttribute: () => issueId} : {id: `noteIssueDetails${issueId}`}};
    return {name: `issueCheckList[${index}].issue.${flag}`, value,
      closest: selector => selector === 'td' ? row : {id: 'sig01'}};
  }

  h.context.updateCPPNote();
  h.requests[0].options.onSuccess({status: 200, responseText: ''});
  const first = control('41', 0, 'major', 'true');
  h.context.queueIssueMutation('issueChange', first);
  h.context.queueIssueMutation('issueChange', control('42', 1, 'resolved', 'true'));
  h.context.queueIssueMutation('issueChange', control('41', 0, 'major', 'false'));
  h.context.queueIssueMutation('issueDelete', control('43', 2));
  h.context.queueIssueMutation('issueDelete', control('43', 2));
  h.context.queueIssueMutation('issueChange', control('43', 2, 'acute', 'true'));
  assert.equal(h.updates.length, 1, 'the CPP editor refresh holds the statuses and deletion');
  assert.equal(h.context.document.forms.caseManagementEntryForm.method.value, 'edit');

  // The refresh and the next responses re-render the checklist. Its indexes
  // and live radio fields no longer describe any of the queued clicks.
  first.value = 'false';
  h.context.Form.serialize = form => `method=${form.method.value}&observation_date=current&issueCheckList%5B0%5D.issue.major=false`;
  const complete = index => {
    h.updates[index].options.onSuccess({status: 200});
    h.updates[index].options.onComplete({status: 200, updateSucceeded: true});
  };
  const posted = [];
  for (let index = 1; index <= 4; index++) {
    complete(index - 1);
    assert.equal(h.updates.length, index + 1, `queue must start its next request (${h.alerts.join(', ')})`);
    const body = new URLSearchParams(h.updates[index].options.postBody);
    assert.equal(body.get('observation_date'), 'current', 'use the current editor fields');
    posted.push([body.get('method'), body.get('caseIssueId'), body.get('issueMajor'), body.get('issueResolved')]);
  }
  complete(4);
  assert.deepEqual(posted, [
    ['issueChange', '41', 'true', null],
    ['issueChange', '42', null, 'true'],
    ['issueChange', '41', 'false', null],
    ['issueDelete', '43', null, null],
  ]);
  assert.equal(h.updates.length, 5, 'the pending delete supersedes later clicks on the same issue');
  assert.equal(h.context.issueUpdatesPending, 0);
  assert.deepEqual(h.alerts, []);
});

test('sidebar refresh retains the stored module colour and collapsed display limit', () => {
  const h = harness();
  h.fields.unresolvedIssues.querySelector = () => ({value: '/carlos/encounter/displayIssues?hC=aabbcc'});
  h.context.onIssueUpdate(() => {});
  const url = new URL(h.requests[0].url, 'https://fixture.invalid');
  assert.equal(url.searchParams.get('hC'), 'aabbcc');
  assert.equal(url.searchParams.get('numToDisplay'), '6');
  assert.equal(url.searchParams.get('reloadURL'), '/carlos/encounter/displayIssues?hC=aabbcc');
});

for (const method of ['makeIssue', 'issueAdd']) {
  test(`${method} selects its explicit existing target while retaining other unsaved checkbox choices`, () => {
    const h = harness();
    delete h.fields.unresolvedIssues;
    const checkbox = (id, catalog, checked) => ({checked,
      getAttribute: name => name === 'data-issue-id' ? id : catalog});
    let boxes = [checkbox('41', '70', false), checkbox('42', '80', true), checkbox('43', '90', false)];
    const form = h.context.document.forms.caseManagementEntryForm;
    form.elements = {newIssueId: {value: '70'}};
    form.querySelectorAll = selector => selector.includes('data-issue-id') ? boxes : [];
    h.context.ajaxUpdateIssues(method, 'sig101');
    let saved;
    h.context.deferNoteSaveUntilIssues(() => { saved = boxes.map(box => box.checked); });
    h.updates[0].options.onSuccess({status: 200});
    boxes = [checkbox('43', '90', true), checkbox('41', '70', true), checkbox('42', '80', false)];
    h.updates[0].options.onComplete({status: 200, updateSucceeded: true});
    assert.deepEqual(saved, [false, true, true]);
    assert.deepEqual(h.alerts, []);
  });
}
