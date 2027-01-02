/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../src/main/webapp');

// An electronic referral in the inbox is a received HL7 message, not a consultation request of this
// clinic, so only the HL7 viewer can show it.
for (const [page, linkedFromJsp] of [
  ['share/javascript/oscarMDSIndex.js', null],
  ['js/mds/documentsInQueues.js', 'WEB-INF/jsp/oscarMDS/documentsInQueues.jsp'],
]) {
  test(`${path.basename(page)} opens a received referral in the HL7 viewer`, () => {
    if (linkedFromJsp) {
      const jsp = fs.readFileSync(path.join(web, linkedFromJsp), 'utf8');
      assert.match(jsp, new RegExp(`<carlos:script\\s+src="/${page.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}"`));
      assert.doesNotMatch(jsp, /function\s+popupConsultation\s*\(/);
    }
    const source = fs.readFileSync(path.join(web, page), 'utf8');
    const start = source.indexOf('function popupConsultation(');
    const end = source.indexOf('function checkType(', start);
    assert.ok(start >= 0 && end > start, 'popupConsultation was not found');
    const opened = [];
    const context = { contextpath: '/carlos', window: { open: (...call) => { opened.push(call); return null; } } };
    vm.runInNewContext(source.slice(start, end), context);

    context.popupConsultation('9865010');

    assert.equal(opened.length, 1);
    assert.equal(opened[0][0], '/carlos/lab/CA/ALL/ViewLabDisplay?segmentID=9865010');
    assert.equal(opened[0][1], 'consultationRequest');
  });
}
