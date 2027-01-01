/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// "Print Pdf" of the Position Hazard form, run in node against a stand-in for the page's form. The answers belong in the
// body of a POST, as on the other forms: an address is kept in more places than a body, and its length is limited.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/formPositionHazard.jsp'), 'utf8');
const script = [...jsp.matchAll(/<script\b[^>]*>([\s\S]*?)<\/script\b[^>]*>/gi)].map(match => match[1])
  .find(source => source.includes('function onPrintPDF('))
  .replaceAll('<%= request.getContextPath() %>', '/carlos')
  .replaceAll('${pageContext.request.contextPath}', '/carlos')
  .replace(/<fmt:message\b[^>]*\/>/g, 'message');

test('shouldPostTheAnswers_whenThePageIsPrinted', () => {
  const submitted = [];
  const opened = [];
  function HTMLFormElement() {}
  HTMLFormElement.prototype.submit = function submit() {
    submitted.push({ action: this.action, target: this.target });
  };
  // The hidden input named "submit" shadows the form's own submit() method.
  const form = { action: '/carlos/form/SaveForm', target: '', method: 'post', submit: { value: 'exit' } };
  const context = vm.createContext({
    HTMLFormElement,
    URLSearchParams,
    FormData: function FormData() { return [['Handling', 'FAKE answer']]; },
    document: { forms: [form] },
    window: { open: (url) => { opened.push(url); return { focus() {} }; } },
  });
  vm.runInContext(script, context);

  assert.equal(vm.runInContext('onPrintPDF()', context), false);

  assert.deepEqual(opened, [], 'the answers of the form are in an address');
  assert.deepEqual(submitted, [{
    action: '/carlos/form/createpdf?__title=Position+Hazard&__cfgfile=PositionHazardPrint_pg1'
      + '&__cfgfile=PositionHazardPrint_pg2&__template=PositionHazardForm',
    target: '_blank',
  }]);
  // Save then finds the form as it was.
  assert.deepEqual([form.action, form.target], ['/carlos/form/SaveForm', '']);
});
