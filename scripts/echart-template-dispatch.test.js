/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync('src/main/webapp/js/newCaseManagementView.js', 'utf8');
function section(from, to) { return source.slice(source.indexOf(from), source.indexOf(to, source.indexOf(from))); }
test('template closures preserve hostile names and legacy module commands still dispatch', () => {
  const name = "Patient's A&B + ü; <script>";
  const requests = [];
  const field = {value: name};
  const context = {ctx: '/carlos', document: {getElementById: () => field}, autoCompleted: {},
    CarlosAjax: {request: (url, opts) => requests.push({url, opts})},
    writeToEncounterNote() {}, initTemplateFeatures() {}, insertTemplateError: 'failed', alert() {}};
  vm.createContext(context);
  vm.runInContext(section('    function ajaxInsertTemplate(', '    /**'), context);
  vm.runInContext(section('    function menuAction()', '    function grabEnterGetTemplate('), context);
  context.autoCompleted[name] = () => context.ajaxInsertTemplate(name);
  context.menuAction();
  assert.equal(new URLSearchParams(requests[0].opts.postBody).get('templateName'), name);
  const args = ['/carlos/form/start?demographic_no=1&appointmentNo=7', '123new', name];
  const opened = [];
  context.openEncounterForm = (...values) => opened.push(values);
  context.autoCompleted.Forms = 'openEncounterForm.apply(null,' + JSON.stringify(args) + ');';
  field.value = 'Forms';
  context.menuAction();
  assert.deepEqual(opened, [args]);
});

test('chart module completions preserve popup dimensions, local addresses and document punctuation', () => {
  const calls = [];
  const context = {
    autoCompleted: {}, document: {getElementById: () => ({value: 'Item'})},
    window: {screen: {width: 1440, height: 900}, location: new URL('https://clinic.test/carlos/chart')},
    URL, popupPage: (...args) => calls.push(args), initTemplateFeatures() {}
  };
  vm.runInNewContext(section('    function menuAction()', '    function grabEnterGetTemplate('), context);
  for (const item of [
    "popupPage(700,960,'123started', '/carlos/form/latest?id=2');",
    "popupPage(700, 800,'234','/carlos/eform/add?fid=5','5_1');",
    "popupPage( 800, 960, '456', '/carlos/eform/show?fdid=6');",
    "popupPage(700, 1000, 'hrmReport_22', '/carlos/Display?id=3&duplicateLabIds=1,2')",
    "popupPage(500,950,'warning1','/carlos/encounter/guideline?method=detail'); return false;",
    "popupPage(window.screen.width,window.screen.height,'789','/carlos/documentManager/view?id=4'); return false;",
    "popupPage(700,800,'123', '/carlos/inbox?path=\\/dir\\x26name=O\\x27Neil\\u002C A'); return false;"
  ]) {
    context.autoCompleted.Item = item;
    context.menuAction();
  }
  assert.deepEqual(calls, [
    [700, 960, '123started', '/carlos/form/latest?id=2'],
    [700, 800, '234', '/carlos/eform/add?fid=5'],
    [800, 960, '456', '/carlos/eform/show?fdid=6'],
    [700, 1000, 'hrmReport_22', '/carlos/Display?id=3&duplicateLabIds=1,2'],
    [500, 950, 'warning1', '/carlos/encounter/guideline?method=detail'],
    [1440, 900, '789', '/carlos/documentManager/view?id=4'],
    [700, 800, '123', "/carlos/inbox?path=/dir&name=O'Neil, A"]
  ]);
});

test('chart autocomplete ignores unrecognized strings and malformed module arguments', () => {
  const calls = [];
  const context = {
    autoCompleted: {}, document: {getElementById: () => ({value: 'Item'})},
    window: {location: new URL('https://clinic.test/carlos/chart')}, URL,
    popupPage: (...args) => calls.push(args), openEncounterForm: (...args) => calls.push(args),
    initTemplateFeatures() {}
  };
  vm.runInNewContext(section('    function menuAction()', '    function grabEnterGetTemplate('), context);
  for (const item of [
    'legacyOpened = true;', 'openEncounterForm.apply(null,notJson);',
    'openEncounterForm.apply(null,["url","name",0]);',
    "popupPage(700,960,'123started', 'https://elsewhere.test/path');",
    "popupPage(700,960,'123started', '/carlos/path'); extra"
  ]) {
    context.autoCompleted.Item = item;
    context.menuAction();
  }
  assert.equal(context.legacyOpened, undefined);
  assert.deepEqual(calls, []);
});

test('CPP issue components preserve delimiters, Unicode and literal percent escapes', () => {
  const description = "Patient's; Other Meds %20 <b>ü</b>";
  const payload = ['17', 'A;B', description].map(encodeURIComponent).join(';');
  const start = source.indexOf('        var noteIssueUl =');
  const end = source.indexOf('        var noteInfo =', start);
  const context = {noteIssues: payload, getCPP: () => ''};
  vm.createContext(context);
  vm.runInContext(section('    function escapeNoteText(', '    function completeChangeToView('), context);
  vm.runInContext(source.slice(start, end), context);
  assert.match(context.noteIssueUl, /value='17'/);
  assert.ok(context.noteIssueUl.includes("Patient&#39;s; Other Meds %20 &lt;b&gt;ü&lt;/b&gt;"));
  assert.equal(context.noteIssueUl.includes('<b>'), false);
});
