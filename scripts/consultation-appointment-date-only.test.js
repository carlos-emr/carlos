// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 CARLOS Contributors
// Runs the save guard of the consultation request form on a request whose stored appointment has no time.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const page = fs.readFileSync(path.join(__dirname, '..',
  'src/main/webapp/js/encounter/carlosConsultationFormRequest.js'), 'utf8');

function openForm({date, hour, minute, pm}) {
  const field = value => ({value, defaultValue: value, focus() {}});
  const fields = {appointmentDate: field(date), appointmentHour: field(hour), appointmentMinute: field(minute),
    appointmentPm: field(pm), appointmentTimeDisplay: field(''), specialist: field('7'), service: field('13'),
    fax: field('5550100'), saved: field('')};
  const alerts = [];
  const form = {elements: fields, submitted: 0, addEventListener() {}, submit() { this.submitted++; }};
  const settings = {
    healthCareTeamEnabled: false,
    patientWillBookEnabled: false,
    disableFields: false,
    autoImportSections: [],
    messages: {
      refDateLabel: 'Referral Date',
      apptDateLabel: 'Appointment Date',
      followUpDateLabel: 'Follow-up Date',
      invalidDateMessage: '__FIELD__ is not a date',
      noServiceSelected: 'Select a service',
      activeConsultantRequired: 'Select an active consultant',
      appointmentTimeRequired: 'Appointment time required',
      validFaxRequired: 'Valid fax required'
    }
  };
  let startFn;
  const carlosPage = {
    start(name, fn) { if (name === 'consultation.form') startFn = fn; },
    on() {}
  };
  const window = {alert: text => alerts.push(text), focus() {}, ShowSpin() {}, HideSpin() {}};
  const context = vm.createContext({
    window,
    carlosPage,
    document: {
      getElementById: id => (id === 'EctConsultationFormRequest2Form' ? form : fields[id] || null),
      querySelectorAll: () => []
    }
  });
  const instrumented = page.replace(/\}\(\)\);\s*$/, 'globalThis.__consult = { checkForm };\n}());');
  vm.runInContext(instrumented, context);
  startFn({dataset: {settings: JSON.stringify(settings)}});
  return {fields, alerts, form, press: (address, options) => context.__consult.checkForm(address, options),
    save: () => context.__consult.checkForm('/encounter/RequestConsultationUpdate')};
}

test('a stored date without a time can be saved again unchanged', () => {
  const opened = openForm({date: '2026-12-30', hour: '', minute: '', pm: 'AM'});
  assert.equal(opened.save(), true);
  assert.deepEqual(opened.alerts, []);
  assert.equal(opened.form.submitted, 1);
  assert.equal(opened.form.action, '/encounter/RequestConsultationUpdate', 'the button names the address');
});

test('an unreadable date stops every button, also the one that prints without saving', () => {
  for (const options of [undefined, {faxNumber: true}, {unsaved: true}]) {
    const opened = openForm({date: '', hour: '', minute: '', pm: 'AM'});
    Object.assign(opened.fields.appointmentDate, {id: 'appointmentDate', validity: {badInput: true}});
    assert.equal(opened.press('/encounter/any', options), false);
    assert.deepEqual(opened.alerts, ['Appointment Date is not a date']);
    assert.equal(opened.form.submitted, 0);
  }
});

test('a new or changed date still needs a time', () => {
  for (const opened of [openForm({date: '2026-12-30', hour: '', minute: '', pm: 'AM'}),
    openForm({date: '', hour: '', minute: '', pm: 'AM'})]) {
    opened.fields.appointmentDate.value = '2027-01-15';
    assert.equal(opened.save(), false);
    assert.equal(opened.alerts.length, 1);
    assert.equal(opened.form.submitted, 0);
  }
});

test('clearing the time of a stored appointment is still refused', () => {
  const opened = openForm({date: '2026-12-30', hour: '2', minute: '5', pm: 'PM'});
  opened.fields.appointmentHour.value = '';
  opened.fields.appointmentMinute.value = '';
  assert.equal(opened.save(), false);
  assert.equal(opened.form.submitted, 0);
});
