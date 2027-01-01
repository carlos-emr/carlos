/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const { inlineScripts } = require('./lib/jsp-inline-scripts');
const { HANDLER, decodeJsString, recordNeedle } = require('./echart-prevention-row-links-playwright-checks');

// Rendered by LeftNavBarDisplay.jsp: trackWindowString's reloadWindows prefix, then the
// handler EctDisplayPreventionController built with SafeEncode.forJavaScript (issue #3975).
const RENDERED = "reloadWindows['addPreventionData42'] = '\\/carlos\\/encounter\\/displayPrevention?hC=009999\\x26numToDisplay=6';"
  + "reloadWindows['addPreventionData42div'] = 'preventions';"
  + "popupPage(600,900,'addPreventionData42','\\/carlos\\/prevention\\/ViewAddPreventionData?prevention=HPV\\-CERVIX"
  + "\\x26demographic_no=42\\x26prevResultDesc=');return false;";

test('the handler pattern reads the popup call, not the reloadWindows prefix', () => {
  const match = HANDLER.exec(RENDERED);
  assert.ok(match);
  assert.deepEqual(match.slice(1, 4), ['600', '900', 'addPreventionData42']);
  const url = new URL(decodeJsString(match[4]), 'https://127.0.0.1');
  assert.equal(url.pathname, '/carlos/prevention/ViewAddPreventionData');
  assert.equal(url.searchParams.get('prevention'), 'HPV-CERVIX');
  assert.equal(url.searchParams.get('demographic_no'), '42');
  assert.equal(url.searchParams.get('prevResultDesc'), '');
});

test('JavaScript escapes decode to the characters the browser evaluates', () => {
  assert.equal(decodeJsString("O\\x27Brien \\x26 \\\"Co\\\" \\u00e9\\/"), "O'Brien & \"Co\" é/");
});

test('the record needle matches the encoded edit handler the action emits for an id', () => {
  const edit = "popupPage(600,900,'addPreventionData42','\\/carlos\\/prevention\\/ViewAddPreventionData?id=917\\x26demographic_no=42');return false;";
  assert.ok(edit.includes(recordNeedle('917')));
  assert.ok(!edit.includes(recordNeedle('91')));
});

const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const page = name => fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/prevention', name), 'utf8');
function inlineSource(name) {
  const scripts = inlineScripts(page(name));
  assert.equal(scripts.length, 1, `expected one inline script in ${name}`);
  return scripts[0];
}

const jsFile = name => fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/prevention', name), 'utf8');
const closeSource = jsFile('close.js');
const completionSource = jsFile('flowsheetCompletion.js');

test('inline scripts follow HTML tag boundaries and exclude external scripts', () => {
  const source = '<script src="global.js"></script><div><script data-title="a > b">first();</script >'
    + '<SCRIPT>second();</SCRIPT></div>';
  assert.deepEqual(inlineScripts(source), ['first();', 'second();']);
});

function showResult(opener, name = 'prevention42', dataset = {}, register = () => {}, result = 'close.jsp') {
  const calls = [];
  const starters = {};
  const self = { opener, name, close: () => calls.push('close'),
    setTimeout: (fn, delay) => { calls.push(delay); fn(); } };
  const carlosPage = { start: (starterName, fn) => { starters[starterName] = fn; } };
  register(self);
  assert.match(page(result), /<%@ include file="flowsheetCompletion.jspf" %>/);
  if (dataset.patient) {
    vm.runInNewContext(completionSource, { self, document: { currentScript: { dataset } } });
  }
  if (result === 'close.jsp') {
    vm.runInNewContext(closeSource, { self, carlosPage });
    assert.equal(typeof starters['prevention.close'], 'function');
    starters['prevention.close']();
  }
  return calls;
}

test('registered heading and row popups close without reloading an unsaved chart', () => {
  for (const name of ['prevention42', 'addPreventionData42']) {
    const opener = { reloadWindows: { [name]: '/panel' },
      location: { reload: () => assert.fail('must preserve unsaved chart') } };
    assert.deepEqual(showResult(opener, name), ['close']);
  }
});

test('an unregistered popup reloads its list even if another window is registered', () => {
  let reloaded = 0;
  assert.deepEqual(showResult({ reloadWindows: { otherWindow: '/panel' },
    location: { reload: () => reloaded++ } }), ['close']);
  assert.equal(reloaded, 1);
});

test('standalone and closed parents are safe, while legacy refreshInfo remains supported', () => {
  assert.deepEqual(showResult(null), []);
  assert.deepEqual(showResult({ closed: true }), []);
  let refreshed = 0;
  assert.deepEqual(showResult({ refreshInfo: () => refreshed++ }), [5000, 'close']);
  assert.equal(refreshed, 1);
});

const chartSource = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');
const preventionSource = chartSource.slice(chartSource.indexOf('var flowsheetPreventions ='),
  chartSource.indexOf('function measurementLoaded('));
const pasteSource = chartSource.slice(chartSource.indexOf('function pasteToEncounterNote('),
  chartSource.indexOf('function writeToEncounterNote('));

function deliver(record = {}, changeEditor = () => {}, result = 'close.jsp') {
  const editor = {value: 'Initial note', dispatchEvent() {}};
  const draft = [];
  const chart = {
    demographicNo: '42', providerNo: '99', caseNote: 'note', editor, noteId: '0', Event,
    document: {getElementById: () => chart.editor,
      forms: {caseManagementEntryForm: {elements: {encounterDraftEditor: {value: 'original.0'}}}}},
    heldNoteReference: () => chart.noteId,
    isExpectedMeasurementSource: source => source === chart.source,
    noteInsertionHeld: () => false, holdNoteInsertion: () => false,
    adjustCaseNote() {}, setCaretPosition() {}, autoSave: () => draft.push(chart.editor.value),
  };
  vm.runInNewContext(preventionSource + pasteSource, chart);
  const sheet = {opener: chart, location: {reload() {}}};
  const saved = {patient: '42', provider: '99', type: 'Inf', completed: 'Completed', date: '2026-10-03', ...record};
  let popup;
  const calls = showResult(sheet, 'addPreventionData', saved, source => {
    popup = chart.source = source;
    chart.registerFlowsheetPrevention(source, '42', 'Inf', 'Flu Vaccine');
    changeEditor(chart);
  }, result);
  assert.deepEqual(calls, result === 'close.jsp' ? ['close'] : []);
  const beforeRepeat = draft.slice();
  chart.completeFlowsheetPrevention(popup, saved); // a repeated close callback
  assert.deepEqual(draft, beforeRepeat, 'a repeated callback must not append to the note');
  return {draft, original: editor.value, current: chart.editor.value};
}

test('a flowsheet completion appends once to the original draft before the sheet reloads', () => {
  const expected = 'Initial note\nFlu Vaccine (Completed) 2026-10-03';
  assert.deepEqual(deliver(), {draft: [expected], original: expected, current: expected});
});

test('Save & Submit delivers the local dose before any decision and leaves DHIR review open', () => {
  const expected = 'Initial note\nFlu Vaccine (Completed) 2026-10-03';
  assert.deepEqual(deliver({}, undefined, 'review.jsp'), {draft: [expected], original: expected, current: expected});
});

test('other patients, clinicians, prevention types and stale or read-only notes keep their text', () => {
  const unchanged = {draft: [], original: 'Initial note', current: 'Initial note'};
  for (const record of [{patient: '43'}, {provider: '100'}, {type: 'Pneu-P-23'}, {date: ''}]) {
    assert.deepEqual(deliver(record), unchanged);
  }
  assert.deepEqual(deliver({}, chart => { chart.noteId = '7'; }), unchanged);
  assert.deepEqual(deliver({}, chart => {
    chart.document.forms.caseManagementEntryForm.elements.encounterDraftEditor.value = 'original.1';
  }), unchanged);
  assert.deepEqual(deliver({}, chart => { chart.editor.readOnly = true; }), unchanged);
  assert.deepEqual(deliver({}, chart => { chart.editor = {value: 'Other note'}; }),
    {...unchanged, current: 'Other note'});
});
