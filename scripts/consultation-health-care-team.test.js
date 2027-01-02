/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {test} = require('node:test');
const jspSource = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp'), 'utf8');
const specialistsSource = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/encounter/carlosConsultationFormSpecialists.js'), 'utf8');
const requestSource = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/encounter/carlosConsultationFormRequest.js'), 'utf8');
const viewModelSource = fs.readFileSync(path.join(__dirname,
  '../src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationFormRequestViewModel.java'), 'utf8');

function fixture(services, role) {
  const fields = Object.fromEntries(['annotation', 'phone', 'fax', 'address', 'service',
    'appointmentDate', 'appointmentHour', 'appointmentMinute'].map(name =>
    [name, {value: name === 'service' ? '0' : (name.startsWith('appointment') ? '' : 'FAKE previous value'), focus() {}}]));
  const options = [{value: '41', disabled: false}];
  options.selectedIndex = 0;
  fields.specialist = {options, focus() {}, get value() {
    return this.options[this.options.selectedIndex]?.value ?? '';
  }, set value(next) {
    const idx = this.options.findIndex(opt => opt.value === next);
    if (idx >= 0) this.options.selectedIndex = idx;
  }};
  const member = {note: 'FAKE referral annotation', phoneNum: '555-0100', specFax: '555-0101',
    specAddress: 'FAKE synthetic address', service: role};
  const settings = {
    healthCareTeamEnabled: true,
    patientWillBookEnabled: false,
    disableFields: false,
    canFaxConsult: true,
    autoImportSections: [],
    consultationServices: services,
    healthCareTeam: {41: member},
    hctSpecialistValue: '41',
    hctServiceValue: '0',
    messages: {
      refDateLabel: 'Referral Date',
      apptDateLabel: 'Appointment Date',
      followUpDateLabel: 'Follow-up Date',
      invalidDateMessage: '__FIELD__ is invalid',
      noServiceSelected: 'Please select a service',
      hctSelectConsultant: 'Please select a Consultant. Or add a Consultant using edit Health Care Team.',
      hctInvalidSpecialty: 'The selected consultant contains an invalid specialty type.',
      activeConsultantRequired: 'Please select an active consultant from the consultant directory before saving.',
      appointmentTimeRequired: 'Please enter appointment time.',
      validFaxRequired: 'Please enter a valid 10 digit consultant fax number'
    }
  };
  // Stand in for JsonAttribute.of -> HTML attribute decode -> dataset.settings -> JSON.parse (#6202).
  const serializedSettings = JSON.stringify(settings);
  const listeners = {};
  const form = {
    elements: fields,
    action: '',
    addEventListener(type, fn) { (listeners[type] ||= []).push(fn); },
    dispatchEvent(event) {
      for (const fn of listeners[event.type] || []) fn.call(this, event);
      return !event.defaultPrevented;
    },
    submit() {}
  };
  const faxButton = {disabled: true};
  const alerts = [];
  const starts = {};
  const handlers = {change: {}, click: {}};
  const faxEvents = [];
  form.addEventListener('carlos:consult-fax-changed', event => faxEvents.push(event.detail.fax));
  const carlosPage = {
    start(name, fn) { starts[name] = fn; },
    on(type, map) { Object.assign(handlers[type] ||= {}, map); }
  };
  class FakeCustomEvent {
    constructor(type, init = {}) {
      this.type = type;
      this.detail = init.detail;
      this.cancelable = Boolean(init.cancelable);
      this.defaultPrevented = false;
    }
    preventDefault() { if (this.cancelable) this.defaultPrevented = true; }
  }
  const jQueryStub = () => ({length: 0, val() { return ''; }, on() { return this; }, autocomplete() { return this; }});
  const context = vm.createContext({
    carlosPage,
    CustomEvent: FakeCustomEvent,
    window: {
      jQuery: jQueryStub,
      alert(message) { alerts.push(message); },
      focus() {},
      ShowSpin() {},
      HideSpin() {}
    },
    document: {
      getElementById(id) {
        if (id === 'EctConsultationFormRequest2Form') return form;
        if (id === 'consultationFormRoot') return {dataset: {settings: serializedSettings}};
        if (id === 'annotation') return fields.annotation;
        if (id === 'fax_button') return faxButton;
        if (id === 'saved') return {value: 'false'};
        return null;
      },
      querySelectorAll: () => []
    }
  });
  const instrumentedRequest = requestSource.replace(/\}\(\)\);\s*$/, 'globalThis.__consult = { checkForm };\n}());');
  const instrumentedSpecialists = specialistsSource.replace(/\}\(\)\);\s*$/,
    'globalThis.__hct = { applyHealthCareTeamSelection, checkFormHCT, getConsultationServices: () => consultationServices, getHealthCareTeam: () => healthCareTeam };\n}());');
  vm.runInContext(instrumentedRequest, context);
  vm.runInContext(instrumentedSpecialists, context);
  starts['consultation.form']({dataset: {settings: serializedSettings}});
  starts['consultation.specialists']();
  return {
    context,
    form: fields,
    member,
    alerts,
    faxButton,
    faxEvents,
    choose() { handlers.change['consultation.selectHctSpecialist']({value: '41'}); }
  };
}

function assertContact(f) {
  assert.equal(f.form.annotation.value, f.member.note);
  assert.equal(f.form.phone.value, f.member.phoneNum);
  assert.equal(f.form.fax.value, f.member.specFax);
  assert.equal(f.form.address.value, f.member.specAddress);
  assert.equal(f.faxEvents.at(-1), f.member.specFax);
  assert.equal(f.faxButton.disabled, false);
  assert.equal(f.context.__hct.checkFormHCT(), true);
  assert.deepEqual(f.alerts, []);
}

test('a team member with no matching services keeps the HCT sentinel and can be submitted', () => {
  const f = fixture([], 'FAKE unmatched role');
  f.choose();
  assert.equal(f.form.service.value, '0');
  assertContact(f);
});

test('an unmatched role keeps the HCT sentinel when other services are available', () => {
  const f = fixture([{id: '13', description: 'Cardiology'}], 'FAKE unmatched role');
  f.choose();
  assert.equal(f.form.service.value, '0');
  assertContact(f);
});

for (const role of ['', null]) {
  test('a team member with ' + (role === null ? 'a NULL' : 'an empty') + ' role retains the HCT sentinel', () => {
    const f = fixture([], role);
    f.choose();
    assert.equal(f.form.service.value, '0');
    assertContact(f);
  });
}

test('a matching role retains its exact consultation service id', () => {
  const f = fixture([{id: '13', description: 'Cardiology'}], 'Cardiology');
  f.choose();
  assert.equal(f.form.service.value, '13');
  assertContact(f);
});

test('selecting an unmatched member after a matching member clears the previous service id', () => {
  const f = fixture([{id: '13', description: 'Cardiology'}], 'Cardiology');
  f.choose();
  assert.equal(f.form.service.value, '13');
  f.context.__hct.getHealthCareTeam()['41'].service = 'FAKE unmatched role';
  f.choose();
  assert.equal(f.form.service.value, '0');
  assertContact(f);
});

test('a service description with quotes, backticks or ${ is data, not script (#6202)', () => {
  const description = 'FAKE "Cardio" `${globalThis.pwned = 1}` \\ </script>';
  const f = fixture([{id: '13', description}], description);
  f.choose();
  assert.equal(f.context.pwned, undefined);
  assert.equal(f.context.__hct.getConsultationServices()[0].description, description);
  assert.equal(f.form.service.value, '13');
  assertContact(f);
});

test('health care team values are JSON-encoded settings, never template literals or inline scripts (#6202)', () => {
  assert.match(jspSource, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/,
    'ConsultationFormRequest.jsp must pass page.settings via carlos:forJsonAttribute');
  assert.doesNotMatch(jspSource, /<script\b/i, 'ConsultationFormRequest.jsp must not emit inline scripts');
  assert.match(viewModelSource, /List<ConsultationServiceItem> consultationServices/,
    'Settings must carry typed consultationServices');
  assert.match(viewModelSource, /Map<String, HealthCareTeamContact> healthCareTeam/,
    'Settings must carry typed healthCareTeam');
  assert.ok(!specialistsSource.includes('`'), 'carlosConsultationFormSpecialists.js must not use template literals');
  assert.doesNotMatch(specialistsSource, /innerHTML/, 'carlosConsultationFormSpecialists.js must not write innerHTML');
});

test('the empty-team placeholder or no selection is refused before submit (#6202)', () => {
  const f = fixture([], 'FAKE unmatched role');
  f.choose();
  const placeholder = [{value: '', disabled: true}];
  placeholder.selectedIndex = 0;
  f.form.specialist.options = placeholder;
  assert.equal(f.context.__consult.checkForm('/encounter/RequestConsultationCreate'), false);
  const none = [{value: '41', disabled: false}];
  none.selectedIndex = -1;
  f.form.specialist.options = none;
  assert.equal(f.context.__consult.checkForm('/encounter/RequestConsultationUpdate'), false);
  assert.deepEqual(f.alerts, Array(2).fill(
    'Please select a Consultant. Or add a Consultant using edit Health Care Team.'));
});
