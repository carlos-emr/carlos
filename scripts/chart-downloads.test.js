/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const web = path.join(__dirname, '../src/main/webapp');
const read = name => fs.readFileSync(path.join(web, 'WEB-INF/jsp', name), 'utf8');

test('the shared loading animation fits its display size and stays under 10 KiB', () => {
  const gif = fs.readFileSync(path.join(web, 'images/spinner.jpg'));
  assert.equal(gif.toString('ascii', 0, 6), 'GIF89a');
  assert.equal(gif.readUInt16LE(6), 100);
  assert.equal(gif.readUInt16LE(8), 77);
  assert.ok(gif.includes('NETSCAPE2.0'), 'the animation loops');
  assert.ok(gif.length < 10 * 1024);
  for (const page of ['includes/spinner.jspf', 'mcedt/mailbox/spinner.jsp',
    'eform/eformFloatingToolbar/eform_floating_toolbar.jspf']) {
    assert.match(read(page), /\/images\/spinner\.jpg" loading="lazy"/, page);
  }
  const cumulativeJsp = read('lab/CumulativeLabValues.jsp');
  assert.match(cumulativeJsp, /<carlos:script src="\/js\/lab\/cumulativeLabValues\.js"/);
  assert.match(cumulativeJsp, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
  const cumulativeJs = fs.readFileSync(path.join(web, 'js/lab/cumulativeLabValues.js'), 'utf8');
  assert.match(cumulativeJs, /spinner\.src = settings\.spinnerUrl/);
  assert.match(cumulativeJs, /spinner\.width = 100;/);
  assert.match(cumulativeJs, /spinner\.height = 77;/);
  const cumulativeAssembler = fs.readFileSync(path.join(
    __dirname, '../src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/CumulativeLabValuesViewModelAssembler.java',
  ), 'utf8');
  assert.match(cumulativeAssembler, /ctx \+ "\/images\/spinner\.jpg"/);
});

test('one static chart script uses the current document’s messages and doctor settings', () => {
  const tag = read('casemgmt/caseManagementScript.jspf');
  const source = fs.readFileSync(path.join(web, 'js/newCaseManagementView.js'), 'utf8');
  const script = new vm.Script(source);
  const bindings = {
    sessionEndedNotSavedError: 'sessionEndedNotSavedText',
    cppDateError: 'cppDateErrorText',
    noteFieldsLoadError: 'noteFieldsLoadErrorText',
    issuesChangedError: 'issuesChangedErrorText',
    groupNoteReplaceMsg: 'groupNoteReplaceText',
    facilitySelectionPendingNotSavedError: 'facilitySelectionPendingNotSavedText',
    noteSavingMessage: 'noteSavingLabel',
    noteChangedDuringSignMessage: 'noteChangedDuringSignLabel',
    noteEditorLabel: 'noteEditorLabel',
    noteLoadError: 'noteLoadErrorLabel',
    invalidObservationDateError: 'invalidObservationDateLabel',
    draftSavingMessage: 'draftSavingLabel',
    draftUnsavedChangesMessage: 'draftUnsavedChangesLabel',
    draftSaveFailedMessage: 'draftSaveFailedLabel',
    draftSaveConflictMessage: 'draftSaveConflictLabel',
    hiddenDraftWarning: 'hiddenDraftWarningLabel',
    measurementUnconfirmedMessage: 'measurementUnconfirmedLabel'
  };
  const messages = Array.from(tag.matchAll(/<fmt:message key="[^"]+" var="(\w+)"\s*\/>/g), match => match[1]);
  // The retry button reads its label lazily, without a top-level variable.
  assert.deepEqual(messages.sort(), [...Object.values(bindings), 'measurementRetryLabel'].sort());
  const settings = new Set(Array.from(source.matchAll(/\bchartSettings\.(\w+)/g), match => match[1]));
  assert.deepEqual(settings, new Set([...messages, 'showFamilyDoctor', 'showReferringDoctor']));
  assert.match(tag, /\/js\/newCaseManagementView\.js\?v=\$\{carlos:forUriComponent\(carlos:assetVersion\(\)\)\}/);
  for (const [showFamilyDoctor, showReferringDoctor, expected] of [
    [true, false, ['fDoc']], [false, true, ['rDoc']], [true, true, ['fDoc', 'rDoc']], [false, false, []]
  ]) {
    const dataset = {showFamilyDoctor: String(showFamilyDoctor), showReferringDoctor: String(showReferringDoctor)};
    for (const name of messages) {
      dataset[name] = name + ' ' + expected.join(',');
      const attribute = name.replace(/[A-Z]/g, letter => '-' + letter.toLowerCase());
      assert.ok(tag.includes('data-' + attribute + '="${carlos:forHtmlAttribute(' + name + ')}"'), name);
    }
    for (const name of settings) assert.match(dataset[name], /\S/, name);
    const chart = {document: {currentScript: {dataset}}, Image: class {}, addEventListener() {}, jQuery() {}, setInterval() {}};
    chart.window = chart;
    script.runInNewContext(chart);
    assert.deepEqual(Array.from(chart.echartDoctorPanels, panel => panel.id), expected);
    for (const [variable, name] of Object.entries(bindings)) {
      assert.match(chart[variable], /\S/, variable);
      assert.equal(chart[variable], dataset[name], variable);
    }
  }
});
