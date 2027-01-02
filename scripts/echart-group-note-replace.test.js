/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// A group note shows one saved version in the other charts. Every save the user starts asks whether those charts
// get the version being saved, and only a "yes" to that question is sent, with that save alone.
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');

const webapp = path.join(__dirname, '../src/main/webapp');
const read = name => fs.readFileSync(path.join(webapp, name), 'utf8');
const source = read('js/newCaseManagementView.js');
const classic = read('WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp');
const classicScript = read('js/casemgmt/caseManagementEntry.js');
const QUESTION = 'Other charts: {0}. Replace their version?';

function slice(text, from, to) {
  const start = text.indexOf(from); const end = text.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `missing source between ${from} and ${to}`);
  return text.slice(start, end);
}

function chart({ charts = '3', answer = true } = {}) {
  const questions = []; const requests = []; const submissions = [];
  const editor = { value: 'FAKE group note' };
  const added = [];
  const form = {
    noteId: { value: '42' }, method: {}, ajax: {}, chain: {}, includeIssue: {}, elements: {},
    appendChild: field => { added.push(field); field.remove = () => { added.splice(added.indexOf(field), 1); }; },
    submit() { submissions.push(added.map(field => `${field.name}=${field.value}`)); },
  };
  const issues = {
    dataset: { groupNoteCharts: charts }, querySelectorAll: () => [],
    update() {},
  };
  const fields = { observationDate: { value: '' }, encTypeSelect42: { value: '' }, caseNote_note42: editor, noteIssues: issues };
  const context = {
    URLSearchParams, window: {}, ctx: '/carlos', chartContext: '', demographicNo: '123', providerNo: '9', fullChart: 'false',
    caseNote: 'caseNote_note42', lostNoteLock: false, needToReleaseLock: true, origCaseNote: '',
    document: {
      forms: { caseManagementEntryForm: form, caseManagementViewForm: { method: {} } },
      getElementById: id => fields[id] || null, createElement: () => ({}),
    },
    $: id => fields[id] || null, $F: id => fields[id].value, Form: { serialize: () => 'caseNote_note=FAKE' },
    jQuery: () => ({ each() {} }), CarlosAjax: { request: (url, options) => requests.push(options.postBody) },
    confirm: question => { questions.push(question); return answer; },
    chartWindowIsOpen: () => false, noteLockReleaseLate: () => false, deferNoteSaveUntilIssues: () => false,
  };
  vm.createContext(context);
  vm.runInContext(chartActionUrlSource(source), context);
  vm.runInContext(slice(source, '    function validateEncounterTimeInputs() {', '    var changeIssueMsg;'), context);
  Object.assign(context, {
    validateEncounterTimeInputs: () => true, groupNoteReplaceMsg: QUESTION, clearAutoSaveTimer() {}, setTimer() {},
    beginNoteSwitchSave: () => () => {}, whenNoteLockSettled: (id, send) => send(), whenStillSignedIn: send => send(),
    editorNoteId: () => '42', releaseHeldNoteInsertions: () => 0,
  });
  const sent = () => requests.map(body => new URLSearchParams(body).getAll('replaceGroupNote'))
    .concat(submissions.map(body => body.filter(field => field.startsWith('replaceGroupNote=')).map(field => field.split('=')[1])));
  return { context, form, issues, questions, added, sent };
}

const SAVES = [
  ['Save', page => page.context.saveNoteAjax('save', 'list')],
  ['Sign & Save', page => page.context.savePage('saveAndExit', '')],
  ['the save before another note opens', page => page.context.ajaxSaveNote('sig42', '42', 'FAKE group note')],
];

for (const [name, save] of SAVES) {
  test(`${name} asks about the other charts and sends a yes with that save only`, () => {
    const page = chart();
    save(page);
    assert.deepEqual(page.questions, ['Other charts: 3. Replace their version?']);
    assert.deepEqual(page.sent(), [['true']]);
    assert.deepEqual(page.added, [], 'no later request of the page repeats the answer');
  });

  test(`${name} still saves the note when the other charts keep their version`, () => {
    const page = chart({ answer: false });
    save(page);
    assert.equal(page.questions.length, 1);
    assert.deepEqual(page.sent(), [[]]);
  });

  test(`${name} asks nothing for a note that is in no other chart`, () => {
    const page = chart({ charts: '0' });
    save(page);
    assert.deepEqual(page.questions, []);
    assert.deepEqual(page.sent(), [[]]);
  });
}

test('a note that was just entered in other charts is asked about on its next save', () => {
  const page = chart({ charts: '0' });
  runGroupWindowScript(page.context, { groupNoteId: '42', groupNoteCharts: '2' });
  page.context.saveNoteAjax('save', 'list');
  assert.deepEqual(page.questions, ['Other charts: 2. Replace their version?']);
});

for (const [name, answer] of [['another note', { groupNoteId: '41', groupNoteCharts: '2' }],
  ['no number of charts', { groupNoteId: '42', groupNoteCharts: 'x' }]]) {
  test(`the chart ignores a group window that names ${name}`, () => {
    const page = chart({ charts: '0' });
    runGroupWindowScript(page.context, answer);
    assert.equal(page.issues.dataset.groupNoteCharts, '0');
  });
}

/** Runs the closing page's external script against its opener. */
function runGroupWindowScript(opener, param) {
  const page = read('WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp');
  assert.match(page, /<carlos:script\s+src="\/js\/casemgmt\/groupNoteSelectAction\.js"/);
  assert.match(page, /data-group-note-id="\$\{carlos:forHtmlAttribute\(param\.groupNoteId\)\}"/);
  assert.match(page, /data-group-note-charts="\$\{carlos:forHtmlAttribute\(param\.groupNoteCharts\)\}"/);
  const script = read('js/casemgmt/groupNoteSelectAction.js');
  let closed = 0;
  const document = {
    readyState: 'loading',
    body: { dataset: { groupNoteId: param.groupNoteId, groupNoteCharts: param.groupNoteCharts } },
  };
  const window = { opener, close() { closed += 1; }, addEventListener: (type, listener) => listener() };
  vm.runInNewContext(script, { window, document });
  assert.equal(closed, 1);
}

for (const [charts, answer, expected, asked] of [['3', true, 'true', 1], ['3', false, 'false', 1], ['0', true, 'false', 0]]) {
  test(`the classic editor sends ${expected} for ${charts} other charts when the user answers ${answer}`, () => {
    const field = { value: 'unset', dataset: { groupNoteCharts: charts, question: QUESTION } };
    const questions = [];
    const form = { elements: Object.assign([{ type: 'checkbox', name: 'issueCheckList[0].checked', checked: true }],
      { 'caseNote.encounter_type': { value: 'face to face encounter with client' } }), sign: { checked: true }, replaceGroupNote: field };
    const context = { document: { caseManagementEntryForm: form }, alert: message => assert.fail(message),
      confirm: question => { questions.push(question); return answer; } };
    assert.match(classic, /<carlos:script\s+src="\/js\/casemgmt\/caseManagementEntry\.js"/);
    assert.match(classic, /<input type="hidden" name="replaceGroupNote" value="false" data-group-note-charts="\$\{carlos:forHtmlAttribute\(page\.groupNoteCharts\)\}"\s+data-question="\$\{carlos:forHtmlAttribute\(groupNoteReplaceText\)\}"\/>/);
    context.form = null;
    vm.runInNewContext(slice(classicScript, '    function validateIssuecheck(', '    function startLegacyEditing('), context);
    assert.equal(context.validateSave(), true, 'either answer saves the note');
    assert.equal(field.value, expected);
    assert.equal(questions.length, asked);
  });
}
