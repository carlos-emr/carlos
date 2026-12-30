/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/js/demographic/record-details.js', 'utf8');
const start = jsp.indexOf('function updateEnrolledTo()');
const end = jsp.indexOf('function validateHC()', start);
assert.ok(start >= 0 && end > start);

// A select as the browser keeps it: its value is the selected option's, and a value none of
// its options has selects nothing.
function select(values, selected) {
  const options = values.map(value => ({ value, text: `Provider ${value}` }));
  let index = options.findIndex(option => option.value === selected);
  return {
    options,
    get selectedIndex() { return index; },
    get value() { return index < 0 ? '' : options[index].value; },
    set value(next) { index = options.findIndex(option => option.value === String(next)); },
    add(option) { options.push(option); },
  };
}

function update(status, enrolled, confirmResult, { mrp = '42', offered = ['', '17', '42'] } = {}) {
  const fields = { roster_status: { value: status }, enrolledTo: select(offered, enrolled),
    mrp: mrp === null ? null : select(['', '17', '42', '99'], mrp) };
  const prompts = [];
  const context = { document: { getElementById: id => fields[id] },
    Option: function Option(text, value) { return { text, value }; },
    i18n: { msgConfirmEnrolledToMRP: 'Use MRP?', msgConfirmClearEnrolledTo: 'Clear for {0}?' },
    confirm(message) { prompts.push(message); return confirmResult; } };
  vm.runInNewContext(jsp.slice(start, end) + '\nupdateEnrolledTo();', context);
  return { value: fields.enrolledTo.value, prompts,
    offered: fields.enrolledTo.options.map(option => `${option.value}:${option.text}`) };
}

test('rostering can enroll to the MRP using a native select value', () => {
  const result = update('RO', '', true);
  assert.equal(result.value, '42');
  assert.deepEqual(result.prompts, ['Use MRP?']);
  assert.equal(result.offered.length, 3, 'a provider the list already offers is not added again');
});
test('declining the roster confirmation preserves the enrolled provider', () => {
  assert.equal(update('RO', '17', false).value, '17');
});
test('leaving the roster clears the provider only after confirmation', () => {
  const cleared = update('NR', '17', true);
  assert.equal(cleared.value, '');
  assert.deepEqual(cleared.prompts, ['Clear for NR?']);
  assert.equal(update('NR', '17', false).value, '17');
});
test('unchanged enrollment does not prompt', () => {
  assert.deepEqual(update('RO', '42', true).prompts, []);
  assert.deepEqual(update('NR', '', true).prompts, []);
});
// The MRP list keeps a provider who is no longer an active doctor when the patient is assigned
// to them (#7003); the Enrolled To list keeps only its own. Setting a select to a value it does
// not offer selects nothing, and the save would clear the field the clinician asked to set.
test('rostering enrolls to an MRP the Enrolled To list did not offer', () => {
  const result = update('RO', '17', true, { mrp: '99' });
  assert.equal(result.value, '99');
  assert.deepEqual(result.offered, [':Provider ', '17:Provider 17', '42:Provider 42', '99:Provider 99']);
});
test('declining leaves the Enrolled To list as it was', () => {
  const result = update('RO', '17', false, { mrp: '99' });
  assert.equal(result.value, '17');
  assert.equal(result.offered.length, 3);
});
test('rostering with no MRP chosen clears nothing that is not offered', () => {
  const result = update('RO', '17', true, { mrp: '' });
  assert.equal(result.value, '');
  assert.equal(result.offered.length, 3);
});
// A clinic can switch off the section that holds the MRP list and keep the rostering one.
test('rostering without an MRP list on the page leaves the enrolled provider alone', () => {
  const result = update('RO', '17', true, { mrp: null });
  assert.equal(result.value, '17');
  assert.deepEqual(result.prompts, []);
});

// The save checks, with the page's own scripts and only the controls the page shows.
function saveChecks(controls, changes = {}) {
  const alerts = [];
  const form = {};
  for (const [name, value] of Object.entries({
    initial_patientstatus: 'AC', patient_status: 'AC',
    patientstatus_date_year: '', patientstatus_date_month: '', patientstatus_date_day: '', ...controls,
  })) form[name] = { value, defaultValue: value, focus() {} };
  if (form.roster_enrolled_to) {
    const provider = form.roster_enrolled_to.value;
    form.roster_enrolled_to.options = [{ value: '' }, { value: '42', defaultSelected: provider === '42' }];
  }
  for (const [name, value] of Object.entries(changes)) form[name].value = value;
  const context = {
    document: { updatedelete: form },
    i18n: { msgBlankRoster: 'blank roster', msgForbiddenRosterDate: 'roster date', msgWrongRosterDate: 'bad roster date',
      msgWrongRosterEnrolledTo: 'choose physician', msgWrongRosterTerminationDate: 'bad termination date',
      msgLeaveBlank: 'or blank', msgWrongPatientStatusDate: 'bad patient status date' },
    recordNavigationData: { validatePostal: 'false' },
    showAlert: message => alerts.push(message), alert: message => alerts.push(message),
    checkName: () => true, checkDob: () => true, checkHin: () => true, checkSex: () => true,
    checkDate(yyyy, mm, dd, message) {
      const valid = /^\d{4}$/.test(yyyy) && /^\d{2}$/.test(mm) && /^\d{2}$/.test(dd);
      if (!valid) alerts.push(message);
      return valid;
    },
  };
  const part = (file, from, to) => {
    const source = fs.readFileSync('src/main/webapp/js/demographic/' + file, 'utf8');
    const first = source.indexOf(from);
    const last = source.indexOf(to, first);
    assert.ok(first >= 0 && last > first, `Missing ${from}`);
    return source.slice(first, last);
  };
  vm.runInNewContext(part('record-navigation.js', 'function checkRosterStatus()', 'function checkSex()')
    + part('record-navigation.js', 'function checkTypeInEdit()', 'function rs(')
    + part('record-validation.js', 'function isValidDate(', 'function checkHin()')
    + part('record-validation.js', 'function rosterStatusChangedNotBlank()', 'function checkONReferralNo()'), context);
  return { valid: context.checkTypeInEdit(), alerts };
}

test('the save checks pass when the clinic switched the rostering section off', () => {
  assert.deepEqual(saveChecks({}), { valid: true, alerts: [] });
});
test('the patient status is still checked when the rostering section is off', () => {
  assert.deepEqual(saveChecks({ patient_status: 'IN' }), { valid: false, alerts: ['bad patient status date'] });
});
test('a roster section on the page is still checked', () => {
  const roster = { initial_rosterstatus: '', roster_status: '', roster_date_year: '2026', roster_date_month: '',
    roster_date_day: '' };
  assert.deepEqual(saveChecks(roster), { valid: false, alerts: ['roster date'] });
});
const rostered = {
  initial_rosterstatus: 'RO', roster_status: 'RO', roster_enrolled_to: '',
  roster_date_year: '2024', roster_date_month: '03', roster_date_day: '01',
  roster_termination_date_year: '', roster_termination_date_month: '', roster_termination_date_day: '',
};

test('a phone correction can leave an existing roster without a physician or date', () => {
  const withoutDate = { ...rostered, roster_date_year: '', roster_date_month: '', roster_date_day: '' };
  for (const roster of [rostered, withoutDate]) {
    assert.deepEqual(saveChecks({ ...roster, phone: '' }, { phone: '613-555-0142' }),
      { valid: true, alerts: [] });
  }
});

test('rostering, changing any roster date part or clearing the physician requires a physician', () => {
  const required = { valid: false, alerts: ['choose physician'] };
  assert.deepEqual(saveChecks({ ...rostered, initial_rosterstatus: 'NR' }), required);
  for (const change of [{ roster_date_year: '2025' }, { roster_date_month: '04' }, { roster_date_day: '02' }]) {
    assert.deepEqual(saveChecks(rostered, change), required);
  }
  assert.deepEqual(saveChecks({ ...rostered, roster_enrolled_to: '42' }, { roster_enrolled_to: '' }), required);
});

test('changing the physician requires a roster date and an unchanged enrolment still checks termination dates', () => {
  assert.deepEqual(saveChecks({ ...rostered, roster_date_year: '', roster_date_month: '', roster_date_day: '' },
    { roster_enrolled_to: '42' }), { valid: false, alerts: ['bad roster date'] });
  assert.deepEqual(saveChecks(rostered, { roster_termination_date_month: '02' }),
    { valid: false, alerts: ['bad termination date<br>or blank'] });
});

test('edit save checks reject impossible dates for date_joined, end_date, eff_date, and hc_renew_date', () => {
  for (const [prefix, label] of [
    ['date_joined', 'Date Joined'],
    ['end_date', 'End Date'],
    ['eff_date', 'EFF Date'],
    ['hc_renew_date', 'HC Renew Date'],
  ]) {
    assert.deepEqual(
      saveChecks({ [`${prefix}_year`]: '2026', [`${prefix}_month`]: '02', [`${prefix}_date`]: '31' }),
      { valid: false, alerts: [`You must type in the right '${label}'.`] },
    );
    assert.deepEqual(
      saveChecks({ [`${prefix}_year`]: '2024', [`${prefix}_month`]: '02', [`${prefix}_date`]: '29' }),
      { valid: true, alerts: [] },
    );
  }
});
