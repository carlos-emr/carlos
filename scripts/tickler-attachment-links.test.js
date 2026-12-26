/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/tickler/ticklerMain.jsp'), 'utf8');
const start = jsp.indexOf('function encodeUrlParam(');
const end = jsp.indexOf('function openNoteDialog(', start);
assert.ok(start >= 0 && end > start, 'the attachment link builder of the tickler list was not found');

// Clicks the link the page builds, as a browser does: the onclick runs first, and the text of a
// javascript: address is percent-decoded before it runs.
function openedBy(link) {
  const opened = [];
  const context = {
    ctx: '/carlos', i18nAttachmentRestricted: 'Restricted', i18nViewAttachment: 'View attachment',
    reportWindow: address => opened.push(address),
  };
  vm.createContext(context);
  vm.runInContext(jsp.slice(start, end), context);
  const html = context.buildAttachmentLink(link, { demographicNo: 42 });
  const attribute = name => (new RegExp(`<a[^>]* ${name}="([^"]*)"`).exec(html) || [])[1];
  const href = attribute('href');
  if (href === undefined) return opened;
  context.href = href;
  const proceed = attribute('onclick') === undefined ? true
    : vm.runInContext(`(function () { ${attribute('onclick')} }).call({ href: href })`, context);
  if (proceed !== false) {
    const lowerHref = href.toLowerCase();
    assert.ok(
      !lowerHref.startsWith('data:') && !lowerHref.startsWith('vbscript:') && lowerHref.startsWith('javascript:'),
      'the click left the tickler list',
    );
    vm.runInContext(decodeURIComponent(href.slice('javascript:'.length)), context);
  }
  return opened;
}

test('a form attachment opens whatever its name contains', () => {
  for (const formName of ['FAKE Annual', "FAKE Women's", 'FAKE A & B', 'FAKE 100% <"x">']) {
    const [address, ...more] = openedBy({ tableName: 'FORM', tableId: 11, formName });
    assert.deepEqual(more, []);
    const url = new URL(address, 'https://clinic.invalid');
    assert.equal(url.pathname, '/carlos/form/forwardshortcutname');
    assert.deepEqual([...url.searchParams], [['formname', formName], ['demographic_no', '42'], ['formId', '11']]);
  }
});

test('each other attachment opens its own viewer', () => {
  for (const [tableName, address] of Object.entries({
    MDS: '/carlos/oscarMDS/ViewSegmentDisplay?segmentID=11',
    CML: '/carlos/lab/CA/ON/ViewCMLDisplay?segmentID=11',
    HL7: '/carlos/lab/CA/ALL/ViewLabDisplay?segmentID=11',
    BCP: '/carlos/lab/CA/BC/ViewLabDisplay?segmentID=11',
    DOC: '/carlos/documentManager/ManageDocument?method=display&doc_no=11',
    HRM: '/carlos/hospitalReportManager/Display?id=11&segmentID=11',
    EFORM: '/carlos/eform/efmshowform_data?fdid=11',
  })) assert.deepEqual(openedBy({ tableName, tableId: 11 }), [address]);
});

test('an attachment that cannot be opened is not a link', () => {
  assert.deepEqual(openedBy({ restricted: true }), []);
  assert.deepEqual(openedBy({ tableName: 'FORM', tableId: 11 }), []);
});
