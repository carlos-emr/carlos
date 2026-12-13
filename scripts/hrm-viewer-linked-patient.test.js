/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/**
 * Source tests for the patient the HRM report viewer's buttons open (issue #7000).
 *
 * WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp renders the Msg, Tickler, E-Chart, Master
 * and Appt Hist buttons with the linked patient's number written into each handler. A report can
 * then be unlinked and linked to another patient in place (hospitalReportManager/hrmActions.js),
 * which updates the hidden `demofind<id>hrm` field and nothing else. The handlers preferred the
 * number they were rendered with, so after a re-link every button opened the PREVIOUS patient.
 *
 * Run with:
 *   node --test scripts/hrm-viewer-linked-patient.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const PAGE = fs.readFileSync(
  path.join(WEBAPP, 'WEB-INF', 'jsp', 'hospitalReportManager', 'displayHRMReport.jsp'), 'utf8');
const ACTIONS = fs.readFileSync(path.join(WEBAPP, 'hospitalReportManager', 'hrmActions.js'), 'utf8');

/** The page's own popup helpers, from its inline script, unchanged. */
function popupHelpers() {
  const start = PAGE.indexOf('function hrmLinkedDemographic(');
  const end = PAGE.indexOf('function popupPage(');
  assert.ok(start > 0 && end > start, 'displayHRMReport.jsp no longer keeps its patient popup helpers together');
  const script = PAGE.slice(PAGE.lastIndexOf('/**', start), end);
  assert.ok(!script.includes('<%'), 'the patient popup helpers must stay free of JSP scriptlets');
  return script;
}

/**
 * A rendered viewer for report 7, linked to patient 42 when the page was built. Loads the page's
 * popup helpers and hrmActions.js into one context, as the browser does.
 */
function viewer({ withField = true } = {}) {
  const element = (extra = {}) => ({
    value: '', style: {}, textContent: '', children: [],
    appendChild(child) { this.children.push(child); },
    querySelector: () => null,
    ...extra,
  });
  const elements = {
    demostatus7: element(),
    autocompletedemo7hrm: element({ value: 'FAKE-PATIENT, NEW (2001-01-01)' }),
  };
  if (withField) { elements.demofind7hrm = element({ value: '42' }); }
  const opened = [];
  const disabled = {};
  const jQuery = (selector) => ({
    prop(name, value) { if (name === 'disabled') { disabled[String(selector)] = value; } },
    val(value) { const el = elements[String(selector).replace(/^#/, '')]; if (el) { el.value = value; } },
  });
  const context = vm.createContext({
    jQuery,
    document: {
      getElementById: (id) => elements[id] || null,
      createTextNode: (text) => ({ text: String(text) }),
      createElement: (tag) => element({ tag, addEventListener() {} }),
    },
    popup2: (height, width, top, left, url, name) => { opened.push({ url, name }); return true; },
    console: { error() {} },
  });
  vm.runInContext(ACTIONS, context);
  vm.runInContext(popupHelpers(), context);
  // The server accepts every change; the link handlers are what is under test.
  context.hrmModify = (data, done) => done({ success: true, message: 'Saved', providers: [] });
  return { context, elements, opened, disabled };
}

/** What the Master button's rendered handler does: it still carries patient 42. */
function clickMaster(context) {
  return context.popupPatient(710, 1024, '/carlos/demographic/DemographicEdit?demographic_no=', 'master', '7', '42');
}

test('shouldOpenTheLinkedPatient_whenTheReportWasNotRelinked', () => {
  const { context, opened } = viewer();

  clickMaster(context);

  assert.deepEqual(opened, [{ url: '/carlos/demographic/DemographicEdit?demographic_no=42', name: 'master' }]);
});

test('shouldOpenTheNewPatient_afterTheReportIsLinkedToAnotherPatientInPlace', () => {
  const { context, elements, opened, disabled } = viewer();

  context.removeDemoFromHrm('7');
  assert.equal(elements.demofind7hrm.value, null);
  assert.equal(disabled['#mainMaster_7'], true);

  // The autocomplete's select handler writes the chosen patient, then links the report.
  elements.demofind7hrm.value = '99';
  context.addDemoToHrm('7');
  assert.equal(disabled['#mainMaster_7'], false);

  clickMaster(context);

  assert.deepEqual(opened, [{ url: '/carlos/demographic/DemographicEdit?demographic_no=99', name: 'master' }]);
});

test('shouldOpenNothing_whileTheReportIsLinkedToNoPatient', () => {
  const { context, opened } = viewer();
  context.removeDemoFromHrm('7');

  const result = clickMaster(context);

  assert.equal(result, false);
  assert.deepEqual(opened, []);
});

test('shouldUseTheRenderedPatient_whereThePageHasNoLinkField', () => {
  const { context, opened } = viewer({ withField: false });

  clickMaster(context);

  assert.deepEqual(opened, [{ url: '/carlos/demographic/DemographicEdit?demographic_no=42', name: 'master' }]);
});

test('shouldOpenTheNewPatientsTickler_afterTheReportIsRelinked', () => {
  const { context, elements, opened } = viewer();
  elements.demofind7hrm.value = '99';

  context.popupPatientTickler(710, 1024, '/carlos/tickler/ticklerAdd?', 'Tickler', '7', '42', 'FAKE-PATIENT, NEW');

  assert.equal(opened.length, 1);
  assert.match(opened[0].url, /tickler\.demographicNo=99&docType=HRM&docId=7$/);
});
