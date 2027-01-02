/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const vm = require('node:vm');
const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp', 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/rx\/viewScript\.js" defer="defer"\/>/);
const source = fs.readFileSync('src/main/webapp/js/rx/viewScript.js', 'utf8');
const start = source.indexOf('function setComment()');
const end = source.indexOf('function setDefaultAddr()', start);
assert.ok(start >= 0 && end > start);
const controlsStart = source.indexOf('function updateHalfLetterPrintControls()');
const controlsEnd = source.indexOf('function associateSavedSignature(', controlsStart);
assert.ok(controlsStart >= 0 && controlsEnd > controlsStart);
const onload = source.match(/previewFrame\.addEventListener\('load', function \(\) \{([\s\S]*?)\n\s*\}\);/);
assert.ok(onload, 'the preview must apply the current note after each load');

for (const value of ['A new note & "quotes"\nsecond line', '']) {
  for (const [pending, failed] of [[false, false], [true, false], [false, true]]) {
    test(`a reloaded preview uses the current note (${JSON.stringify(value)}, signature pending=${pending}, failed=${failed})`, () => {
      const notes = { style: {}, textContent: 'stale' }, hidden = { value: 'stale' };
      const loadingNotice = {hidden: false};
      const printButton = { disabled: !(pending || failed), style: {} };
      const context = {
        config: { comment: 'original saved note' },
        hasPreview: true,
        signatureAssociationPending: pending,
        signatureAssociationFailed: failed,
        applyPharmacyPreview() {},
        document: { getElementById: id => id === 'additionalNotes' ? { value } : id === 'rxPreviewLoading' ? loadingNotice : null },
        frames: { preview: { document: {
          getElementById: id => id === 'additNotes' ? notes : id === 'halfLetterPrint' ? printButton : null,
          getElementsByName: name => name === 'additNotes' ? [hidden] : []
        } } }
      };
      context.window = context;
      vm.runInNewContext(source.slice(start, end), context);
      vm.runInNewContext(source.slice(controlsStart, controlsEnd), context);
      vm.runInNewContext(onload[1], context);
      assert.equal(loadingNotice.hidden, true);
      assert.equal(notes.textContent, value);
      assert.equal(hidden.value, value.replace(/\n/g, '\r\n'));
      assert.equal(printButton.disabled, pending || failed);
    });
  }
}
