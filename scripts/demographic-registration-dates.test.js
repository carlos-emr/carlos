/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const root = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/demographic');
const source = fs.readFileSync(path.join(root, '../../../js/demographic/registration.js'), 'utf8');
const dateFields = ['roster_date', 'date_joined', 'end_date', 'hc_renew_date', 'eff_date'];
function functionSource(name) {
  const functions = [...source.matchAll(/^function (\w+)\([^)]*\) \{[\s\S]*?^\}/gm)];
  const match = functions.find(candidate => candidate[1] === name);
  assert.ok(match, `Missing production function ${name}`);
  return match[0];
}
function fieldMarkup(name) {
  const page = name === 'eff_date' || name === 'hc_renew_date' ? 'add-form-personal.jsp' : 'add-form-clinical.jsp';
  const jsp = fs.readFileSync(path.join(root, page), 'utf8');
  const start = jsp.indexOf('name="' + name + '"');
  assert.ok(start >= 0, `Missing visible input ${name}`);
  return jsp.slice(start, jsp.indexOf('</div>', start));
}
function harness(names = dateFields, functions = ['parseDateField']) {
  // Read the real backing controls rather than assuming their names match the parser.
  const fields = Object.fromEntries(names.flatMap(name => {
    const block = fieldMarkup(name);
    const hiddenNames = [...block.matchAll(/<input type="hidden" name="([^"]+)"/g)].map(match => match[1]);
    return [name, ...hiddenNames].map(key => [key, { value: '' }]);
  }));
  const context = {
    document: {
      getElementById: id => fields[id] || null,
      querySelector: selector => fields[/^input\[name="([^"]+)"\]$/.exec(selector)?.[1]] || null,
      adddemographic: fields,
    },
    window: {},
  };
  vm.createContext(context);
  for (const name of functions) vm.runInContext(functionSource(name), context);
  return { fields, context };
}
function parts(fields, name) {
  return ['_year', '_month', '_date'].map(suffix => fields[name + suffix]?.value);
}

test('date selectors contain no JSP EL expressions that consume the JavaScript field name', () => {
  assert.doesNotMatch(functionSource('parseDateField'), /\$\{/);
});

for (const name of dateFields) {
  test(`${name} copies typed date parts without losing leading zeroes`, () => {
    const { fields, context } = harness();
    fields[name].value = '2024-02-09';
    context.parseDateField(name);
    assert.deepEqual(parts(fields, name), ['2024', '02', '09']);
    for (const other of dateFields.filter(field => field !== name)) assert.deepEqual(parts(fields, other), ['', '', '']);
  });
  test(`${name} clears stale hidden parts when the visible date is cleared`, () => {
    const { fields, context } = harness();
    fields[name].value = '2024-02-29';
    context.parseDateField(name);
    fields[name].value = '';
    context.parseDateField(name);
    assert.deepEqual(parts(fields, name), ['', '', '']);
  });
  test(`${name} starts blank instead of silently assuming today's date`, () => {
    const input = fieldMarkup(name).match(/value="([^"]*)"/);
    assert.ok(input, `Missing ${name} input`);
    assert.equal(input[1], '');
  });
}

test('an optional date field absent from the rendered form is harmless', () => {
  const { context } = harness([]);
  assert.doesNotThrow(() => context.parseDateField('eff_date'));
});

test('submission synchronizes current date values before validating or checking roster requirements', () => {
  const { fields, context } = harness(dateFields, ['parseDateField', 'syncDateFields']);
  for (const name of dateFields) fields[name].value = '2024-03-05';
  // A stale previous selection must not survive a cleared visible field.
  fields.end_date.value = '';
  for (const suffix of ['_year', '_month', '_date']) fields['end_date' + suffix].value = 'stale';
  fields.reportValidity = () => true;
  fields.roster_status = { value: 'RO' };
  fields.roster_enrolled_to = { value: '999998' };
  Object.assign(context, {
    parseHINforVC() {}, syncInputDobParts() {},
    checkFormTypeIn() {
      for (const name of dateFields) assert.deepEqual(parts(fields, name), name === 'end_date' ? ['', '', ''] : ['2024', '03', '05']);
      return true;
    },
    ignoreDuplicates: () => true, isPostalCode: () => true,
    alert: message => assert.fail(`Unexpected validation alert: ${message}`),
    i18n: { msgEnrolledToRequired: 'Provider required', msgRosterDateRequired: 'Date required' },
  });
  context.registrationData = { validatePostal: 'true' };
  vm.runInContext(functionSource('aSubmit'), context);
  assert.equal(context.aSubmit(), true);
});

function registration() {
  const { fields, context } = harness([], ['aSubmit', 'checkName', 'ignoreDuplicates', 'isPostalCode', 'isCanadian']);
  vm.runInContext(fs.readFileSync(path.join(root, '../../../js/demographic/record-inputs.js'), 'utf8'), context);
  const counts = { sent: 0, prompts: 0, focused: 0, alerts: [] };
  fields.last_name = { value: " O'Neil ", focus() { counts.focused++; } };
  fields.first_name = { value: ' Zoë ' };
  fields.province = { value: 'CA-ON' };
  fields.postal = { value: ' K1A 0B1 ', focus() { counts.focused++; } };
  fields.eform_iframe = { contentWindow: { document: { forms: [{ submit() { counts.sent++; } }] } } };
  fields.reportValidity = () => true;
  Object.assign(context, {
    registrationData: { contextPath: '/carlos', validatePostal: 'true', msgNameRequired: 'Name required',
      msgDuplicateUnavailable: 'Retry the duplicate check' },
    i18n: { msgInvalidPostalCode: 'Postal code invalid', confirmDuplicatePatient: 'Duplicate' },
    parseHINforVC() {}, syncInputDobParts() {}, syncDateFields() {},
    checkFormTypeIn() { return context.checkName(); },
    confirm() { counts.prompts++; return false; },
    alert(text) { counts.alerts.push(text); },
    showAlert(text) { counts.alerts.push(text); },
    jQuery: { ajax(request) {
      assert.equal(request.data.firstName, 'Zoë');
      assert.equal(request.data.lastName, "O'Neil");
      assert.equal(request.url, '/carlos/demographic/CheckForDuplicates');
      assert.equal(request.type, 'POST');
      return { status: 200, responseJSON: { hasDuplicates: false } };
    } },
  });
  return { fields, context, counts };
}

test('a valid registration submits intake once and preserves the entered name and postal spacing', () => {
  const { fields, context, counts } = registration();
  assert.equal(context.aSubmit(), true);
  assert.equal(counts.sent, 1);
  assert.equal(fields.last_name.value, " O'Neil ");
  assert.equal(fields.postal.value, ' K1A 0B1 ');
  assert.equal(counts.prompts, 0);
});

test('invalid names or postal codes focus the field and do not send the intake', () => {
  const { fields, context, counts } = registration();
  fields.last_name.value = '   ';
  assert.equal(context.aSubmit(), false);
  fields.last_name.value = "O'Neil";
  fields.postal.value = 'sK1A0B1';
  assert.equal(context.aSubmit(), false);
  assert.deepEqual(counts.alerts, ['Name required', 'Postal code invalid']);
  assert.equal(counts.focused, 2);
  assert.equal(counts.sent, 0);
});

test('rejected or malformed duplicate checks keep both forms unsent and allow a retry', () => {
  const { context, counts } = registration();
  for (const response of [{ status: 503 }, { status: 200 }, { status: 200, responseJSON: { hasDuplicates: 'false' } }]) {
    context.jQuery.ajax = () => response;
    assert.equal(context.aSubmit(), false);
    assert.equal(counts.alerts.at(-1), 'Retry the duplicate check');
  }
  assert.equal(counts.alerts.length, 3);
  context.jQuery.ajax = () => ({ status: 200, responseJSON: { hasDuplicates: true } });
  assert.equal(context.aSubmit(), false);
  assert.equal(counts.prompts, 1);
  assert.equal(counts.sent, 0);
  context.confirm = () => true;
  assert.equal(context.aSubmit(), true);
  assert.equal(counts.sent, 1);
});

test('both date-of-birth pathways accept today and leap days and reject future and impossible dates', () => {
  const { context } = registration();
  const inputs = vm.runInContext('recordInputs', context);
  const today = new Date(2024, 1, 29, 12);
  for (const earliest of [1800, 1900]) {
    assert.equal(inputs.birthDateAllowed('2024', '02', '29', earliest, today), true);
    assert.equal(inputs.birthDateAllowed('2023', '02', '29', earliest, today), false);
    assert.equal(inputs.birthDateAllowed('2024', '03', '01', earliest, today), false);
    assert.equal(inputs.birthDateAllowed('2024', '00', '11', earliest, today), false);
  }
  assert.equal(inputs.foldName('ÉÇ œ Æ'), 'ecoeae');
});

test('checkDateYMD rejects impossible calendar dates and accepts valid leap days and blank dates', () => {
  const { context } = harness([], ['checkDateYear', 'checkDateMonth', 'checkDateDate', 'isValidDate', 'checkDateYMD']);
  const globalJs = fs.readFileSync(path.join(root, '../../../js/global.js'), 'utf8');
  const checkTypeNumMatch = globalJs.match(/^function checkTypeNum\([^)]*\) \{[\s\S]*?^\}/m);
  assert.ok(checkTypeNumMatch, 'Missing production function checkTypeNum in global.js');
  vm.runInContext(checkTypeNumMatch[0], context);
  const alerts = [];
  context.alert = message => alerts.push(message);

  assert.equal(context.checkDateYMD('', '', '', 'Date Joined'), true);
  assert.equal(context.checkDateYMD('2024', '02', '29', 'Date Joined'), true);
  assert.equal(context.checkDateYMD('2026', '02', '28', 'End Date'), true);
  assert.deepEqual(alerts, []);

  assert.equal(context.checkDateYMD('2026', '02', '31', 'Date Joined'), false);
  assert.equal(context.checkDateYMD('2026', '02', '29', 'End Date'), false);
  assert.equal(context.checkDateYMD('2026', '04', '31', 'EFF Date'), false);
  assert.deepEqual(alerts, [
    "You must type in the right 'Date Joined'.",
    "You must type in the right 'End Date'.",
    "You must type in the right 'EFF Date'.",
  ]);
});
