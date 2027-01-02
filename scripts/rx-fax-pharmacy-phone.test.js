/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Issue #3974 (port of Open-O PR #2494): the "[Rx faxed to ...]" encounter note carries the
// pharmacy phone. Runs the real printPaste2Parent from rx/ViewScript2.jsp with its JSP output
// expressions replaced by what the server would render, so the composed note, the placement of
// the Tel: segment and the as-is retry path are asserted without a browser or server.
// scripts/rx-fax-pharmacy-phone-playwright-checks.js covers the same behaviour end to end.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/viewScript.js'), 'utf8');
const assembler = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxViewScriptViewModelAssembler.java'), 'utf8');

/** Mirrors the segment construction in RxViewScriptViewModelAssembler: " Tel: <phones>" or "" (composePharmacyPhone is unit-tested in Java). */
function segmentFor(phones) {
  return phones ? ` Tel: ${phones}` : '';
}

function printPaste2ParentSource() {
  const start = js.indexOf('function printPaste2Parent(');
  const end = js.indexOf('function matchesRxChart(', start);
  assert.ok(start >= 0 && end > start, 'printPaste2Parent is missing from js/rx/viewScript.js');
  return js.slice(start, end);
}

function run(pharmacy) {
  const writes = [];
  const context = vm.createContext({
    notesConflict: false,
    faxSubmissionUncertain: false, faxPreviewReloading: false, isReprint: false, hasPreview: true,
    faxQueued: false, faxSubmissionPending: false, faxPasteCanRetry: false, lastFaxPasteText: null,
    viewScriptDemographicNo: '1', viewScriptChartContext: '',
    msgs: {},
    config: {
      pasteAsterisk: false,
      prefPharmacy: pharmacy.name,
      pharmacyFax: pharmacy.fax,
      pharmacyPhoneSegment: segmentFor(pharmacy.phones),
      loggedInProviderName: 'Dr Example',
      faxTimestamp: '26-Sep-2026 10:15 AM',
    },
    parent: { opener: null },
    frames: { preview: { document: { getElementById() { return {}; } } } },
    document: { getElementById: () => null, all: undefined },
    alert: (message) => { throw new Error(String(message)); },
    Promise,
    writeToEncounter: (print, text) => { writes.push(text); return Promise.resolve(true); },
  });
  context.window = context;
  vm.runInContext(printPaste2ParentSource(), context);
  return { context, writes };
}

const faxedLine = (text) => text.split('\n').find((line) => line.startsWith('[Rx faxed to '));

test('the note carries both numbers straight after the fax number', async () => {
  const { context, writes } = run({ name: 'Main St Pharmacy', fax: '5550101', phones: '555-0100 555-0102' });
  assert.equal(await context.printPaste2Parent(false, true, true, 'Amoxicillin 500 mg\n'), true);
  assert.equal(faxedLine(writes[0]),
    '[Rx faxed to Main St Pharmacy Fax#: 5550101 Tel: 555-0100 555-0102 prescribed by Dr Example, 26-Sep-2026 10:15 AM]');
});

test('with no phone on file the note is exactly the pre-feature text', async () => {
  const { context, writes } = run({ name: 'Main St Pharmacy', fax: '5550101', phones: '' });
  await context.printPaste2Parent(false, true, true, 'Amoxicillin 500 mg\n');
  const line = faxedLine(writes[0]);
  assert.equal(line, '[Rx faxed to Main St Pharmacy Fax#: 5550101 prescribed by Dr Example, 26-Sep-2026 10:15 AM]');
  assert.doesNotMatch(line, /Tel:|null| {2}/);
});

test('script-significant phone text stays inside JSON config data and arrives verbatim', async () => {
  const hostile = '\'"</script><b>1';
  const { context, writes } = run({ name: 'Main St Pharmacy', fax: '5550101', phones: hostile });
  await context.printPaste2Parent(false, true, true, 'Amoxicillin 500 mg\n');
  assert.ok(faxedLine(writes[0]).includes(`Fax#: 5550101 Tel: ${hostile} prescribed by `));
});

test('a paste retry reuses the captured text as-is and never appends the segment twice', async () => {
  const { context, writes } = run({ name: 'Main St Pharmacy', fax: '5550101', phones: '555-0100' });
  await context.printPaste2Parent(false, true, true, 'Amoxicillin 500 mg\n');
  const captured = context.lastFaxPasteText;
  assert.equal(captured, writes[0]);
  await context.printPaste2Parent(false, true, true, captured, true);
  assert.equal(writes[1], writes[0]);
  assert.equal((writes[1].match(/ Tel: /g) || []).length, 1);
});

test('the print path does not gain a Tel: segment', async () => {
  const { context, writes } = run({ name: 'Main St Pharmacy', fax: '5550101', phones: '555-0100' });
  await context.printPaste2Parent(true, false, true, 'Amoxicillin 500 mg\n');
  assert.doesNotMatch(writes[0], /Tel:|Rx faxed to/);
});

test('the segment is built server-side from composePharmacyPhone and encoded via config JSON', () => {
  assert.match(assembler, /String pharmacyPhone = RxPharmacyService\.composePharmacyPhone\(pharmacy\);/);
  assert.match(assembler, /String pharmacyPhoneSegment = pharmacyPhone\.isEmpty\(\) \? "" : " Tel: " \+ pharmacyPhone;/);
  assert.match(assembler, /config\.put\("pharmacyPhoneSegment", pharmacyPhoneSegment\);/);
  assert.match(jsp, /data-config="\$\{carlos:forHtmlAttribute\(viewScript\.configJson\)\}"/);
  const source = printPaste2ParentSource();
  assert.equal(source.split('pharmacyPhoneSegment').length - 1, 1);
  assert.ok(source.indexOf('config.pharmacyPhoneSegment') > source.indexOf("' Fax#: ' + (config.pharmacyFax || '')"));
});
