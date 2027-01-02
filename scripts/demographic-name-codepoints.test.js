/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
// Limits per model class, read from the Java sources the fragment prints them from.
const limitsOf = className => {
  const model = fs.readFileSync(path.join(__dirname,`../src/main/java/io/github/carlos_emr/carlos/commn/model/${className}.java`),'utf8');
  return Object.fromEntries([...model.matchAll(/public static final int ([A-Z_]+_MAX_LENGTH) = (\d+);/g)]
    .map(([,name,value]) => [name,Number(value)]));
};
const limitsByClass = {Demographic: limitsOf('Demographic'), DemographicCust: limitsOf('DemographicCust'),
  WaitingList: limitsOf('WaitingList')};
const fragment = fs.readFileSync(path.join(__dirname,'../src/main/webapp/WEB-INF/jspf/demographic-field-length-limits.jspf'),'utf8');
assert.match(fragment, /\/js\/demographic\/field-length-limits\.js/);
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/demographic/field-length-limits.js'), 'utf8');
const expectedLimits = {
  'last-name': ['Demographic', 'LAST_NAME_MAX_LENGTH'],
  'first-name': ['Demographic', 'FIRST_NAME_MAX_LENGTH'],
  'middle-names': ['Demographic', 'MIDDLE_NAMES_MAX_LENGTH'],
  'name-used': ['Demographic', 'ALIAS_MAX_LENGTH'],
  'pronouns': ['Demographic', 'PRONOUN_MAX_LENGTH'],
  'gender': ['Demographic', 'GENDER_MAX_LENGTH'],
  'address': ['Demographic', 'ADDRESS_MAX_LENGTH'],
  'city': ['Demographic', 'CITY_MAX_LENGTH'],
  'year-of-birth': ['Demographic', 'YEAR_OF_BIRTH_MAX_LENGTH'],
  'residential-address': ['Demographic', 'RESIDENTIAL_ADDRESS_MAX_LENGTH'],
  'residential-city': ['Demographic', 'RESIDENTIAL_CITY_MAX_LENGTH'],
  'postal': ['Demographic', 'POSTAL_MAX_LENGTH'],
  'residential-postal': ['Demographic', 'RESIDENTIAL_POSTAL_MAX_LENGTH'],
  'email': ['Demographic', 'EMAIL_MAX_LENGTH'],
  'hin': ['Demographic', 'HIN_MAX_LENGTH'],
  'ver': ['Demographic', 'VER_MAX_LENGTH'],
  'sin': ['Demographic', 'SIN_MAX_LENGTH'],
  'chart-no': ['Demographic', 'CHART_NO_MAX_LENGTH'],
  'r-doctor': ['Demographic', 'REFERRING_DOCTOR_INPUT_MAX_LENGTH'],
  'r-doctor-ohip': ['Demographic', 'REFERRING_DOCTOR_OHIP_INPUT_MAX_LENGTH'],
  'alert': ['DemographicCust', 'ALERT_MAX_LENGTH'],
  'cust3': ['DemographicCust', 'ALERT_MAX_LENGTH'],
  'waiting-list-note': ['WaitingList', 'NOTE_MAX_LENGTH'],
};
assert.match(fragment, /<carlos:script\s+src="\/js\/demographic\/field-length-limits\.js"/);
assert.doesNotMatch(fragment, /<%(?![-@])/);
const dataset = { demographicCodePointLimitMessage: 'Maximum {0} characters.' };
const seenFields = new Set();
for (const [, field, rawValue] of fragment.matchAll(/data-([a-z][a-z0-9-]*)="(\d+)"/g)) {
  const mapping = expectedLimits[field];
  assert.ok(mapping, `Unexpected literal field limit attribute: data-${field}`);
  const [model, limit] = mapping;
  assert.ok(Number.isInteger(limitsByClass[model][limit]), `Unknown ${model} field limit: ${limit}`);
  assert.equal(Number(rawValue), limitsByClass[model][limit], `data-${field} drifted from ${model}.${limit}`);
  seenFields.add(field);
  dataset[field.replace(/-([a-z])/g, (_, letter) => letter.toUpperCase())] = rawValue;
}
assert.deepEqual([...seenFields].sort(), Object.keys(expectedLimits).sort());
// Runs the fragment against one fake field and returns it with its listeners and attributes.
const applyTo = (fieldName, initial) => {
  const handlers={}; const formHandlers={}; const attributes={};
  const field = {value:initial,form:{addEventListener:(name,fn)=>{formHandlers[name]=fn;}},
    setAttribute:(name,value)=>{attributes[name]=value;},setCustomValidity(message){this.error=message;},
    addEventListener:(name,fn)=>{handlers[name]=fn;},reportValidity(){this.reported=true;}};
  const document={currentScript: { dataset }, querySelectorAll:selector=>selector.includes(`name="${fieldName}"`)?[field]:[],addEventListener(){}};
  const context={document};vm.createContext(context);vm.runInContext(script,context);context.applyDemographicFieldLengthLimits();
  return {field, handlers, formHandlers, attributes};
};
// The waiting-list note is VARCHAR(255) (#5869); the patient alert (edit: alert, add: cust3) is TEXT (D244).
const ALERT = limitsByClass.DemographicCust.ALERT_MAX_LENGTH;
assert.equal(ALERT, 16383, 'TEXT holds 65,535 bytes: 16,383 four-byte characters');
const fieldLimits = {first_name: 50, last_name: 50, pronouns: 25, gender: 25,
  alert: ALERT, cust3: ALERT, waiting_list_note: 255};
for (const [fieldName, maximum] of Object.entries(fieldLimits)) {
  test(`${fieldName} preserves ${maximum} supplementary characters and refuses ${maximum + 1} without truncation`, () => {
    const initial = '😀'.repeat(maximum);
    const {field, handlers, formHandlers, attributes} = applyTo(fieldName, initial);
    assert.equal(field.value,initial);assert.equal(field.error,'');assert.equal(attributes.maxlength,maximum * 2);
    assert.equal(attributes['data-max-codepoints'],maximum);
    field.value+='😀';handlers.input();assert.equal(field.error,`Maximum ${maximum} characters.`);
    let prevented=false;formHandlers.submit({preventDefault(){prevented=true;}});
    assert.equal(prevented,true);assert.equal(field.reported,true);assert.equal(field.value,'😀'.repeat(maximum + 1));
    field.value='A'.repeat(maximum);handlers.input();assert.equal(field.error,'');
    field.value+='A';handlers.input();assert.notEqual(field.error,'');
  });
}
for (const fieldName of ['alert','cust3']) {
  test(`${fieldName} counts each line break as the CR LF the browser submits`, () => {
    // ALERT - 2 letters and one line break fill the column once submitted; a second break is 2 more.
    const half = Math.floor((ALERT - 2) / 2), rest = ALERT - 2 - half;
    const {field, handlers} = applyTo(fieldName, 'A'.repeat(half) + '\n' + 'A'.repeat(rest));
    assert.equal(field.error,'');
    field.value = 'A'.repeat(half) + '\n' + 'A'.repeat(rest - 1) + '\n' + 'A';handlers.input();
    assert.equal(field.error,`Maximum ${ALERT} characters.`);
    field.value = 'A'.repeat(half) + '\r\n' + 'A'.repeat(rest);handlers.input();
    assert.equal(field.error,'');
  });
}
