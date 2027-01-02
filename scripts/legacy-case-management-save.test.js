/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/casemgmt/caseManagementEntry.js'), 'utf8');
const start = script.indexOf('    function validateIssuecheck(');
const end = script.indexOf('    function startLegacyEditing(', start);
assert.ok(start >= 0 && end > start, 'legacy issue and Save validation functions exist');
const handlerStart = script.indexOf("'casemgmt.entry.validateSave':");
const handlerEnd = script.indexOf("'casemgmt.entry.openBilling':", handlerStart);
assert.ok(handlerStart >= 0 && handlerEnd > handlerStart, 'legacy Save click handler exists');

test('osteoporosis calculator retains the result until the encounter editor inserts it', () => {
  const jsp = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/encounter/calculators/OsteoporoticFracture.jsp'), 'utf8');
  assert.doesNotMatch(jsp, /<script\b/i, 'JSP contains no inline or raw script tags');
  assert.match(jsp, /<carlos:scriptPolicy\s*\/>/);
  assert.match(jsp, /<carlos:script\s+src="\/js\/carlosPage\.js"\s+defer="defer"\s*\/>/);
  assert.match(jsp, /<carlos:script\s+src="\/js\/encounter\/carlosOsteoporoticFracture\.js"\s+defer="defer"\s*\/>/);
  assert.match(jsp, /<body\b[^>]*\bdata-start="encounter\.osteoporoticFracture"/);
  assert.match(jsp, /value="Paste"[^>]*data-on-click="encounter\.osteoporoticFracture\.paste"/);

  const calculator = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/js/encounter/carlosOsteoporoticFracture.js'), 'utf8');
  const start = calculator.indexOf('    var pastewin;');
  const end = calculator.indexOf('    function setValues(', start);
  assert.ok(start >= 0 && end > start);
  let closeCount = 0;
  let inserted;
  let waitingForSign = false;
  const result = 'Synthetic osteoporosis assessment';
  const context = {
    document: {second: {prediction: {value: result}}},
    window: null,
  };
  const opener = {
    document: {forms: {caseManagementEntryForm: {}}},
    pasteToEncounterNote(text, expectedEditor, onInserted, sourceWindow) {
      assert.equal(text, result);
      assert.equal(expectedEditor, null);
      assert.equal(sourceWindow, context.window);
      if (!waitingForSign) return false;
      inserted = onInserted;
      return true;
    },
  };
  context.window = {opener, close() { closeCount++; }};
  vm.runInNewContext(calculator.slice(start, end), context);
  assert.equal(context.write2Parent(), false);
  assert.equal(closeCount, 0);
  waitingForSign = true;
  assert.equal(context.write2Parent(), true);
  assert.equal(closeCount, 0);
  inserted();
  assert.equal(closeCount, 1);

  // Verify the full unmodified script registers write2Parent on the paste click handler.
  let handlerCloseCount = 0;
  let handlerInserted;
  const clickHandlers = {};
  const handlerWindow = {
    opener: {
      document: {forms: {caseManagementEntryForm: {}}},
      pasteToEncounterNote(text, expectedEditor, onInserted, sourceWindow) {
        assert.equal(text, result);
        assert.equal(expectedEditor, null);
        assert.equal(sourceWindow, handlerWindow);
        handlerInserted = onInserted;
        return true;
      },
    },
    close() { handlerCloseCount++; },
  };
  vm.runInNewContext(calculator, {
    document: {second: {prediction: {value: result}}},
    window: handlerWindow,
    carlosPage: {
      start() {},
      on(event, map) {
        if (event === 'click') Object.assign(clickHandlers, map);
      },
    },
  });
  assert.equal(typeof clickHandlers['encounter.osteoporoticFracture.paste'], 'function');
  clickHandlers['encounter.osteoporoticFracture.paste']();
  assert.equal(handlerCloseCount, 0);
  assert.equal(typeof handlerInserted, 'function');
  handlerInserted();
  assert.equal(handlerCloseCount, 1);
});

function legacy(fields) {
  const elements = [...fields];
  elements['caseNote.encounter_type'] = { value: 'face to face encounter with client' };
  const form = { elements, sign: { checked: false } };
  const alerts = []; const confirmations = [];
  const context = {
    form: null,
    document: { caseManagementEntryForm: form },
    alert: message => alerts.push(message),
    confirm: message => { confirmations.push(message); return true; },
  };
  vm.createContext(context);
  vm.runInContext(script.slice(start, end), context);
  return { context, form, alerts, confirmations };
}

for (const [label, fields, expected] of [
  ['a checked issue', [{ type: 'checkbox', name: 'issueCheckList[0].checked', checked: true }], true],
  ['no checked issue', [{ type: 'checkbox', name: 'issueCheckList[0].checked', checked: false }], false],
  ['an unrelated Sign checkbox', [{ type: 'checkbox', name: 'sign', checked: true }], false],
  ['a noncontiguous rendered issue', [{ type: 'checkbox', name: 'issueCheckList[17].checked', checked: true }], true],
  ['a disabled selected association', [{ type: 'checkbox', name: 'issueCheckList[9].checked', checked: true, disabled: true }], true],
  ['a different field with an issue-like name', [{ type: 'text', name: 'issueCheckList[0].checked', checked: true },
    { type: 'checkbox', name: 'prefixissueCheckList[0].checked', checked: true }], false],
]) {
  test(`legacy issue validation reads actual controls with ${label}`, () => {
    const h = legacy(fields);
    assert.equal(h.context.validateIssuecheck(), expected);
  });
}

const CONTEXT_PATH = /<%=\s*request\.getContextPath\(\)\s*%>|\$\{carlos:forHtmlAttribute\(pageContext\.request\.contextPath\)\}|\$\{pageContext\.request\.contextPath\}/g;
for (const [buttonLabel, address] of [['Save', '/carlos/CaseManagementEntrySave'],
  ['Save and Exit', '/carlos/CaseManagementEntrySaveAndExit']]) {
  const button = new RegExp(`value="${buttonLabel}"[^>]*data-on-click="([^"]+)"`).exec(source);
  assert.ok(button, `native ${buttonLabel} handler exists`);
  assert.equal(button[1], 'casemgmt.entry.validateSave');
  assert.match(source, /<carlos:script\s+src="\/js\/casemgmt\/caseManagementEntry\.js"/);
  test(`native legacy ${buttonLabel} submits the form to its own address`, () => {
    const start = source.lastIndexOf('<input', button.index);
    // The tag holds a JSP expression, so its end is the first ">" outside of one.
    const tag = /^(?:<%[\s\S]*?%>|[^>])*>/.exec(source.slice(start))[0].replace(CONTEXT_PATH, '/carlos');
    const form = /<form\b[^>]*name="caseManagementEntryForm"(?:<%[\s\S]*?%>|[^>])*>/.exec(source)[0]
      .replace(CONTEXT_PATH, '/carlos');
    assert.match(tag, /^<input type="submit"/);
    assert.match(form, /method="post"/i);
    assert.equal(/ formaction="([^"]*)"/.exec(tag)?.[1] ?? / action="([^"]*)"/.exec(form)[1], address);
  });
  const handler = script.slice(handlerStart, handlerEnd).replace(/,\s*$/, '');
  for (const checked of [true, false]) {
    test(`native legacy ${buttonLabel} ${checked ? 'accepts' : 'refuses'} its actual issue selection`, () => {
      const h = legacy([{ type: 'checkbox', name: 'issueCheckList[17].checked', checked }]);
      const handlers = vm.runInContext(`({ ${handler} })`, h.context);
      let prevented = false;
      handlers['casemgmt.entry.validateSave']({ form: h.form }, { preventDefault() { prevented = true; } });
      assert.equal(!prevented, checked);
      if (checked) {
        assert.deepEqual(h.alerts, []);
        assert.deepEqual(h.confirmations, ['Are you sure that you want to save without signing?']);
      } else {
        assert.deepEqual(h.alerts,
          ['You cannot save a note when there is no issue checked, please add an issue or check a currently available issue before save.']);
        assert.deepEqual(h.confirmations, []);
      }
    });
  }
}
