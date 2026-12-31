/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const actions = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/hospitalReportManager/hrmActions.js'), 'utf8');

/** The page of report 88 in chart 4711, and a server that gives one answer. */
function reportPage(answer) {
  const element = (value) => ({ value, hidden: false, textContent: '', style: {}, childNodes: [],
    get firstChild() { return this.childNodes[0] || null; },
    removeChild(child) { this.childNodes.splice(this.childNodes.indexOf(child), 1); },
    appendChild(child) { this.childNodes.push(child); },
    setAttribute() {}, querySelector: () => null });
  const elements = {
    'carlos-hrm-chart-correction88': element(),
    chartcorrectionstatus88: element(),
    demostatus88: element(),
    demofind88hrm: element('4711'),
    autocompletedemo88hrm: element('FAKE-Typed, One (1990-02-03)'),
    assignedProviders88: element(),
  };
  const sent = [];
  const page = { sent, elements,
    document: { getElementById: (id) => elements[id] || null, createElement: () => element(),
      createTextNode: (text) => ({ textContent: text }) },
    jQuery: { ajax: (call) => { sent.push({ url: call.url, ...call.data }); call.success(answer); } } };
  page.window = page;
  vm.createContext(page);
  vm.runInContext(actions, page);
  return page;
}

const ASSIGN = '/hospitalReportManager/ModifyAssignDemographic';
const button = { getAttribute: (name) => (name === 'data-demographic-no' ? '4712' : 'FAKE-Right, One') };
const shown = (container) => container.childNodes.map((node) => node.textContent).join('|');

test('the open version is filed in the chart the other version was moved to', () => {
  const page = reportPage({ success: true, message: 'FAKE linked', providers: [] });
  page.carlosHrmFileWithOtherVersion('88', button);
  assert.deepEqual(page.sent, [{ url: ASSIGN, reportId: '88', demographicNo: '4712' }]);
  assert.equal(page.elements['carlos-hrm-chart-correction88'].hidden, true);
  assert.equal(page.elements.demofind88hrm.value, '4712', 'the patient buttons act for the new patient');
  assert.match(shown(page.elements.demostatus88), /^FAKE linked\| \|FAKE-Right, One /);
});

test('a refusal stays readable next to the button', () => {
  const page = reportPage({ success: false, message: 'FAKE refusal' });
  page.carlosHrmFileWithOtherVersion('88', button);
  assert.equal(page.elements['carlos-hrm-chart-correction88'].hidden, false);
  assert.equal(page.elements.chartcorrectionstatus88.textContent, 'FAKE refusal');
  assert.equal(page.elements.demofind88hrm.value, '4711');
});

test('a patient chosen in the search is linked and shown as before', () => {
  const page = reportPage({ success: true, message: 'FAKE linked', providers: [] });
  page.carlosHrmLinkPatient('88');
  assert.deepEqual(page.sent, [{ url: ASSIGN, reportId: '88', demographicNo: '4711' }]);
  assert.match(shown(page.elements.demostatus88), /^FAKE linked\| \|FAKE-Typed, One /);
  assert.equal(page.elements.autocompletedemo88hrm.style.display, 'none');
});
