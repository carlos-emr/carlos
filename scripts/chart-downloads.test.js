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
  assert.match(read('lab/CumulativeLabValues.jsp'), /\/images\/spinner\.jpg/);
});

test('one static chart script uses the current document’s messages and doctor settings', () => {
  const tag = read('casemgmt/caseManagementScript.jspf');
  const script = new vm.Script(fs.readFileSync(path.join(web, 'js/newCaseManagementView.js'), 'utf8'));
  assert.match(tag, /\/js\/newCaseManagementView\.js\?v=\$\{carlos:forUriComponent\(carlos:assetVersion\(\)\)\}/);
  for (const [showFamilyDoctor, showReferringDoctor, expected] of [
    [true, false, ['fDoc']], [false, true, ['rDoc']], [true, true, ['fDoc', 'rDoc']], [false, false, []]
  ]) {
    const dataset = {showFamilyDoctor: String(showFamilyDoctor), showReferringDoctor: String(showReferringDoctor)};
    for (const [, name] of tag.matchAll(/<fmt:message key="[^"]+" var="(\w+)"\/>/g)) {
      dataset[name] = name + ' ' + expected.join(',');
      const attribute = name.replace(/[A-Z]/g, letter => '-' + letter.toLowerCase());
      assert.ok(tag.includes('data-' + attribute + '="${carlos:forHtmlAttribute(' + name + ')}"'), name);
    }
    const chart = {document: {currentScript: {dataset}}, Image: class {}, addEventListener() {}, jQuery() {}, setInterval() {}};
    chart.window = chart;
    script.runInNewContext(chart);
    assert.deepEqual(Array.from(chart.echartDoctorPanels, panel => panel.id), expected);
    assert.equal(chart.noteEditorLabel, dataset.noteEditorLabel);
    assert.equal(chart.draftSaveConflictMessage, dataset.draftSaveConflictLabel);
  }
});
