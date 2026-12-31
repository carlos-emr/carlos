// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 CARLOS Contributors
// Runs the save guard of the consultation request form on a request whose stored appointment has no time.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const page = fs.readFileSync(path.join(__dirname, '..',
  'src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp'), 'utf8');

/** One function of the page, cut out by its braces. */
function pageFunction(name) {
  const start = page.indexOf(`function ${name}(`);
  assert.ok(start > 0, `Missing page function ${name}`);
  let cursor = page.indexOf('{', start);
  let depth = 0;
  do {
    if (page[cursor] === '{') depth++;
    if (page[cursor] === '}') depth--;
    cursor++;
  } while (depth > 0);
  return page.slice(start, cursor).replace('<fmt:message key="Errors.service.noServiceSelected"/>', 'Select a service');
}

function openForm({date, hour, minute, pm}) {
  const field = value => ({value, defaultValue: value, focus() {}});
  const fields = {appointmentDate: field(date), appointmentHour: field(hour), appointmentMinute: field(minute),
    appointmentPm: field(pm), appointmentTimeDisplay: field(''), specialist: field('7'), service: field('13'),
    fax: field('5550100'), saved: field('')};
  const alerts = [];
  const form = {...fields, submitted: 0, submit() { this.submitted++; }};
  const context = vm.createContext({alert: text => alerts.push(text), ShowSpin() {}, HideSpin() {},
    consultDateMessage: '__FIELD__ is not a date', consultDateLabels: {appointmentDate: 'Appointment Date'},
    document: {EctConsultationFormRequest2Form: form, forms: {EctConsultationFormRequest2Form: form},
      getElementById: id => fields[id] || null}});
  const declared = page.match(/^\s*var dateStoredWithoutTime = null;$/m);
  vm.runInContext([declared ? declared[0] : '', pageFunction('initAppointmentTimeDisplay'), pageFunction('checkForm')].join('\n'), context);
  context.initAppointmentTimeDisplay();
  return {fields, alerts, form, press: (address, options) => context.checkForm(address, options),
    save: () => context.checkForm('/encounter/RequestConsultationUpdate')};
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
