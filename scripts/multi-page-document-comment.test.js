/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Comment on the page of a document with all its pages. The function is read from
// MultiPageDocDisplay.jsp itself and run against stubbed browser objects.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp', 'utf8');
const start = jsp.indexOf('function addDocComment(');
const end = jsp.indexOf('function updateQueryParam(', start);
assert.ok(start >= 0 && end > start, 'addDocComment not found in MultiPageDocDisplay.jsp');
const source = jsp.slice(start, end)
  .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos')
  .replace(/\$\{carlos:forJavaScript\((\w+)\)\}/g, '$1');

/** Sends a comment that the server answers with this status. */
function comment(status) {
  const seen = {alerts: [], reloads: 0};
  const jQuery = () => ({serialize: () => 'segmentID=7&comment=FAKE'});
  jQuery.ajax = options => { seen.url = options.url; options[status === 200 ? 'success' : 'error']({status}); };
  const context = {
    jQuery,
    document: {getElementById: () => ({})},
    window: {location: {reload() { seen.reloads++; }}},
    alert(message) { seen.alerts.push(message); }
  };
  vm.runInNewContext(source, context);
  context.addDocComment('7', 'N');
  return seen;
}

test('a stored comment draws the page again', () => {
  assert.deepEqual(comment(200), {url: '/carlos/oscarMDS/AddReportComment', alerts: [], reloads: 1});
});

test('a refused comment is reported and the page stays as it is', () => {
  assert.deepEqual(comment(403), {url: '/carlos/oscarMDS/AddReportComment', alerts: ['msgCommentNotSaved'], reloads: 0});
});
