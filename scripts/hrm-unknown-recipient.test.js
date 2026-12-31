/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const actions = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/hospitalReportManager/hrmActions.js'), 'utf8');

/** The report page of report 88 with the notice about an unknown recipient, and a server that gives one answer. */
function reportPage(answer) {
  const element = () => ({ hidden: false, textContent: '', childNodes: [], firstChild: null, setAttribute() {},
    appendChild(child) { this.childNodes.push(child); } });
  const button = element();
  button.hidden = true;
  const elements = {
    'carlos-hrm-unknown-recipient88': { hidden: false, querySelector: () => button },
    unknownrecipientstatus88: element(),
    provstatus88: element(),
    assignedProviders88: element(),
  };
  const sent = [];
  const page = { sent, button, elements,
    document: { getElementById: (id) => elements[id] || null, createElement: element, createTextNode: element },
    jQuery: { ajax: (call) => { sent.push({ url: call.url, ...call.data }); call.success(answer); } } };
  page.window = page;
  vm.createContext(page);
  vm.runInContext(actions, page);
  return page;
}

test('the notice goes when an assignment settles the unknown recipient', () => {
  const page = reportPage({ success: true, providers: [{ id: 5, name: 'FAKE' }], unknownRecipients: false });
  page.carlosHrmAssignProvider(88, '999998');
  assert.equal(page.elements['carlos-hrm-unknown-recipient88'].hidden, true);
});

test('the notice offers to dismiss the recipients once a provider has the report', () => {
  const page = reportPage({ success: true, providers: [{ id: 5, name: 'FAKE' }], unknownRecipients: true });
  page.carlosHrmAssignProvider(88, '999998');
  assert.equal(page.elements['carlos-hrm-unknown-recipient88'].hidden, false);
  assert.equal(page.button.hidden, false);
});

test('dismissing the recipients is sent to the server and removes the notice', () => {
  const page = reportPage({ success: true, providers: [{ id: 5, name: 'FAKE' }], unknownRecipients: false });
  page.carlosHrmDismissUnknownRecipient(88);
  assert.deepEqual(page.sent, [{ url: '/hospitalReportManager/ModifyDismissUnknownRecipients', reportId: '88' }]);
  assert.equal(page.elements['carlos-hrm-unknown-recipient88'].hidden, true);
});

test('a refusal stays readable in the notice', () => {
  const page = reportPage({ success: false, message: 'FAKE refusal' });
  page.carlosHrmDismissUnknownRecipient(88);
  assert.equal(page.elements['carlos-hrm-unknown-recipient88'].hidden, false);
  assert.equal(page.elements.unknownrecipientstatus88.textContent, 'FAKE refusal');
});
