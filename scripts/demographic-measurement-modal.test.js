/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/demographicMeasurementModal.jsp'), 'utf8');
// nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- Extracts executable test code only from the fixed, checked-in JSP path above; no external data or HTML response is accepted.
const source = jsp.slice(jsp.indexOf('<script>') + '<script>'.length, jsp.lastIndexOf('</script>'))
  .replace(/<fmt:message key=["']([^"']+)["']\s*\/>/g, '$1')
  .replaceAll('<%=request.getContextPath()%>', '/carlos');
const loadedScripts = [...jsp.matchAll(/share\/javascript\/forms\/[\w-]+\.js/g)]
  .map(([name]) => fs.readFileSync(path.join(__dirname, '../src/main/webapp', name), 'utf8'));

function setup(history = null, saveResult = {success:true}, DateImpl = Date, type = 'WT', birthDate = '2026-01-01') {
  class Element {
    constructor(tag) { this.tag = tag; this.children = []; this.listeners = {}; this.value = ''; this.classList = { add() {}, remove() {} }; }
    appendChild(child) { this.children.push(child); child.parentNode = this; return child; }
    removeChild(child) { const i = this.children.indexOf(child); assert.ok(i >= 0); this.children.splice(i, 1); }
    get firstChild() { return this.children[0] || null; }
    addEventListener(name, callback) { this.listeners[name] = callback; }
    removeEventListener(name) { delete this.listeners[name]; }
    dispatchEvent(event) {
      if (this.listeners[event.type]) this.listeners[event.type](event);
      if (event.bubbles && this.parentNode) this.parentNode.dispatchEvent(event);
      return !event.defaultPrevented;
    }
    setAttribute() {}
    focus() {}
    find(predicate) { return predicate(this) ? this : this.children.map(child => child.find(predicate)).find(Boolean); }
  }
  const body = new Element('body');
  const document = new Element('document');
  Object.assign(document, { body, createElement: tag => new Element(tag),
    createTextNode: text => Object.assign(new Element('text'), { textContent: text }),
    getElementById: id => body.find(element => element.id === id) || null });
  const form = body.appendChild(Object.assign(new Element('form'), { id: 'clinicalForm' }));
  const target = form.appendChild(Object.assign(new Element('input'), { id: 'weight', value: '3.4' }));
  const requests = [];
  const jQuery = { each(data, callback) { for (const value of Object.values(data)) callback.call(value); }, ajax(options) {
    requests.push(options);
    if (options.url.includes('saveMeasurement') && saveResult === 'network-error') {
      if (options.error) options.error();
    } else if (options.url.includes('saveMeasurement') && saveResult?.status === 400) {
      options.error(saveResult);
    } else {
      options.success(options.url.includes('saveMeasurement') ? saveResult : (history || {'-1':'No Results Found'}));
    }
  }};
  const context = vm.createContext({ document, jQuery, Date: DateImpl, Event,
    window: { addEventListener() {} }, setInterval() {}, setTimeout() {}, requestAnimationFrame: callback => callback() });
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/forms/forms-timed-autosave.js'), 'utf8'), context);
  const autosaver = vm.runInContext("new FormsTimedAutosave('clinicalForm', 10000, '/save', () => true, '', '', true)", context);
  const autosaved = [];
  autosaver.sendRequest = () => autosaved.push(target.value);
  for (const script of loadedScripts) vm.runInContext(script, context);
  vm.runInContext(source, context);
  context.displayDemographicMeasurements('weight', type, '17', birthDate, '42');
  document.getElementById('currentMeasurementValue').value = '3.75';
  document.getElementById('currentMeasurementObservationDate').value = '2026-01-08';
  const click = className => body.find(element => element.className === className).listeners.click();
  return { context, document, target, requests, click, body, autosaver, autosaved };
}

function assertTrackedImport(fixture, value) {
  assert.equal(fixture.autosaver.changed, true, 'import must reach the form change listener');
  const closing = new Event('beforeunload', { cancelable: true });
  fixture.autosaver.promptSaveBeforeClose(closing);
  assert.equal(closing.defaultPrevented, true, 'an unsaved import must warn before closing');
  fixture.autosaver.timerIncrement();
  fixture.autosaver.timerIncrement();
  assert.deepEqual(fixture.autosaved, [value], 'the timer must autosave the imported value');
}

function closed(fixture) {
  assert.equal(fixture.document.getElementById('currentMeasurementValue'), null, 'dialog inputs must be detached');
  assert.equal(fixture.document.listeners.keydown, undefined, 'dialog key handler must be removed');
}

test('Save posts exact measurement values and updates the form after dialog removal', () => {
  const f = setup();
  f.click('meas-btn-save');
  assert.equal(f.requests.length, 2);
  const saved = f.requests[1];
  assert.equal(saved.type, 'POST');
  assert.equal(saved.url, '/carlos/encounter/MeasurementData?action=saveMeasurement&demographicNo=17&appointmentNo=42&type=WT');
  assert.deepEqual(JSON.parse(JSON.stringify(saved.data)), {value:'3.75', instruction:'in kg', dateObserved:'2026-01-08'});
  assert.equal(f.target.value, '3.75');
  closed(f);
});

test('Okay imports the value without creating a measurement', () => {
  const f = setup();
  f.click('meas-btn-cancel');
  assert.equal(f.target.value, '3.75');
  assertTrackedImport(f, '3.75');
  assert.equal(f.requests.length, 1);
  closed(f);
});

test('Save imports a selected existing measurement without duplicating it', () => {
  const f = setup();
  f.context.setDemographicMeasurementModalValues('4.1', 'in kg', '2026-02-01');
  f.click('meas-btn-save');
  assert.equal(f.target.value, '4.1');
  assertTrackedImport(f, '4.1');
  assert.equal(f.requests.length, 1);
  closed(f);
});

test('editing an imported value enables a new measurement save', () => {
  const f = setup();
  f.context.setDemographicMeasurementModalValues('4.1', 'old instructions', '2026-02-01');
  f.document.getElementById('currentMeasurementValue').listeners.input();
  f.document.getElementById('currentMeasurementValue').value = '4.2';
  f.click('meas-btn-save');
  assert.equal(f.requests.length, 2);
  assert.equal(f.requests[1].data.value, '4.2');
  assert.equal(f.requests[1].data.instruction, 'in kg');
  closed(f);
});

test('a selected measurement with another observation date is a new measurement', () => {
  const f = setup();
  f.context.setDemographicMeasurementModalValues('4.1', 'old instructions', '2026-02-01');
  f.document.getElementById('currentMeasurementObservationDate').value = '2026-02-09';
  f.click('meas-btn-save');
  assert.equal(f.requests.length, 2, 'The reading of the new date must be stored');
  assert.deepEqual(JSON.parse(JSON.stringify(f.requests[1].data)),
    {value:'4.1', instruction:'old instructions', dateObserved:'2026-02-09'});
  assert.equal(f.target.value, '4.1');
  closed(f);
});

test('restoring the date and value of a selected measurement does not duplicate it', () => {
  const f = setup();
  f.context.setDemographicMeasurementModalValues('4.1', 'in kg', '2026-02-01');
  const date = f.document.getElementById('currentMeasurementObservationDate');
  const value = f.document.getElementById('currentMeasurementValue');
  for (const [input, edited] of [[date, '2026-02-09'], [value, '4.2']]) {
    const original = input.value;
    for (const typed of [edited, original]) {
      input.value = typed;
      for (const event of ['input', 'change']) if (input.listeners[event]) input.listeners[event]();
    }
  }
  f.click('meas-btn-save');
  assert.equal(f.requests.length, 1, 'The same value on the same date is already in the chart');
  assert.equal(f.target.value, '4.1');
  closed(f);
});

// Legacy history has only a timestamp, which the modal displays in the browser's local zone.
const localObservation = new Date(2026, 0, 8);
for (const [representation, date] of [
  ['epoch milliseconds', localObservation.getTime()],
  ['nested epoch milliseconds', {time: localObservation.getTime()}],
  ['ISO timestamp', localObservation.toISOString()],
  ['null', null],
]) {
  test(`measurement history accepts its observation-date representation: ${representation}`, () => {
    const f = setup({12:{dateObserved:date, dataField:'3.6', measuringInstruction:'in kg'}});
    const link = f.body.find(element => element.tag === 'a');
    assert.ok(link, 'Existing measurement is not displayed');
    assert.ok(!link.children[0].textContent.includes('NaN'), 'Unknown observation dates must not invent an age');
    link.listeners.click({preventDefault() {}});
    assert.equal(f.document.getElementById('currentMeasurementObservationDate').value, date === null ? '' : '2026-01-08');
    f.click('meas-btn-save');
    assert.equal(f.target.value, '3.6');
    assert.equal(f.requests.length, 1, 'Importing history must not save a duplicate');
    closed(f);
  });
}

for (const dismissal of ['Escape', 'overlay']) {
  test(`${dismissal} discards edits without saving or importing`, () => {
    const f = setup();
    if (dismissal === 'Escape') f.document.listeners.keydown({key:'Escape'});
    else {
      const overlay = f.body.find(element => element.className === 'meas-dialog-overlay');
      overlay.listeners.click({target:overlay});
    }
    assert.equal(f.target.value, '3.4');
    assert.equal(f.autosaver.changed, false);
    assert.equal(f.requests.length, 1);
    closed(f);
  });
}
for (const failure of [{success:false}, null, 'network-error']) {
  test(`failed Save preserves the form value: ${JSON.stringify(failure)}`, () => {
    const f = setup(null, failure);
    f.click('meas-btn-save');
    assert.equal(f.requests.length, 2);
    assert.equal(f.target.value, '3.4');
    assert.equal(f.autosaver.changed, false);
    closed(f);
  });
}

test('a refused Save names the reasons and keeps the dialog open for a correction', () => {
  const invalidDate = setup(null, {status:400, responseJSON:{success:false, invalidKeys:['dateObserved'],
    errors:['The date of WT is invalid']}});
  invalidDate.click('meas-btn-save');
  assert.equal(invalidDate.document.getElementById('measurementRefusal').children[0].textContent, 'The date of WT is invalid');
  assert.equal(invalidDate.target.value, '3.4');
  assert.equal(invalidDate.autosaver.changed, false);

  const refusal = {success:false, errors:['WT is not in the range 0 through 300', 'WT must be a numerical value']};
  const f = setup(null, refusal);
  f.document.getElementById('currentMeasurementValue').value = '7,7';
  f.click('meas-btn-save');
  f.click('meas-btn-save');
  assert.equal(f.requests.length, 3);
  const reasons = f.document.getElementById('measurementRefusal');
  assert.ok(reasons, 'The reasons must be shown in the dialog');
  assert.deepEqual(reasons.children.map(child => child.textContent), refusal.errors);
  assert.equal(f.target.value, '3.4', 'A refused value must not reach the form');
  assert.equal(f.autosaver.changed, false);

  delete refusal.errors;
  refusal.success = true;
  f.document.getElementById('currentMeasurementValue').value = '7.7';
  f.click('meas-btn-save');
  assert.equal(f.requests.length, 4);
  assert.equal(f.requests[3].data.value, '7.7');
  assert.equal(f.target.value, '7.7');
  closed(f);
});

test('keyboard navigation after selecting history does not save a duplicate', () => {
  const f = setup();
  f.context.setDemographicMeasurementModalValues('4.1', 'in kg', '2026-02-01');
  const input = f.document.getElementById('currentMeasurementValue');
  if (input.listeners.keydown) input.listeners.keydown({key:'Tab'});
  f.click('meas-btn-save');
  assert.equal(f.target.value, '4.1');
  assert.equal(f.requests.length, 1, 'Tab must not turn an unchanged import into a new measurement');
  closed(f);
});

test('observation date defaults to the local date in the evening west of UTC (issue #4421)', () => {
  const previousTz = process.env.TZ;
  process.env.TZ = 'America/Vancouver';
  try {
    const RealDate = Date;
    // Task 39 / finding 152: 2026-03-10 23:00 PDT is already the next day in UTC.
    const evening = new RealDate('2026-03-11T06:00:00Z').getTime();
    class EveningDate extends RealDate {
      constructor(...args) { super(...(args.length ? args : [evening])); }
    }
    const f = setup({12:{dateObserved:evening, dataField:'3.6', measuringInstruction:'in kg'}}, {success:true}, EveningDate);
    // setup() overwrites the first dialog's date, so open a fresh dialog and read its untouched default.
    const before = f.body.children.length;
    f.context.displayDemographicMeasurements('weight', 'WT', '17', '2026-01-01', '42');
    const dialog = f.body.children[before];
    const defaultInput = dialog.find(element => element.id === 'currentMeasurementObservationDate');
    assert.equal(defaultInput.value, '2026-03-10');
    f.body.find(element => element.tag === 'a').listeners.click({preventDefault() {}});
    assert.equal(f.document.getElementById('currentMeasurementObservationDate').value, '2026-03-10');
  } finally {
    if (previousTz === undefined) delete process.env.TZ; else process.env.TZ = previousTz;
  }
});

test('history uses the server-formatted observation day when the browser zone differs (issue #4421)', () => {
  const previousTz = process.env.TZ;
  process.env.TZ = 'America/Vancouver';
  try {
    // Stored as midnight America/Toronto = 21:00 the previous day in Vancouver.
    const stored = Date.UTC(2026, 2, 10, 4, 0, 0);
    const f = setup({12:{dateObserved:stored, dateObservedLocal:'2026-03-10', dataField:'3.6', measuringInstruction:'in kg'}});
    f.body.find(element => element.tag === 'a').listeners.click({preventDefault() {}});
    assert.equal(f.document.getElementById('currentMeasurementObservationDate').value, '2026-03-10');
  } finally {
    if (previousTz === undefined) delete process.env.TZ; else process.env.TZ = previousTz;
  }
});


test('Head circumference saves HEAD in centimetres and imports the value', () => {
  const f = setup(null, {success: true}, Date, 'HEAD');
  f.document.getElementById('currentMeasurementValue').value = '35.5';
  f.click('meas-btn-save');
  assert.equal(f.requests[1].url, '/carlos/encounter/MeasurementData?action=saveMeasurement&demographicNo=17&appointmentNo=42&type=HEAD');
  assert.deepEqual(JSON.parse(JSON.stringify(f.requests[1].data)), {value: '35.5', instruction: 'in cm', dateObserved: '2026-01-08'});
  assert.equal(f.target.value, '35.5');
  assertTrackedImport(f, '35.5');
  closed(f);
});

test('accepting an unchanged measurement does not dirty the form', () => {
  const f = setup();
  f.document.getElementById('currentMeasurementValue').value = f.target.value;
  f.click('meas-btn-cancel');
  assert.equal(f.autosaver.changed, false);
  f.autosaver.timerIncrement();
  f.autosaver.timerIncrement();
  assert.deepEqual(f.autosaved, []);
});

const AGE = 'form.measurement.age: ';
for (const zone of ['America/Toronto', 'America/Vancouver', 'UTC']) {
  test(`history shows the completed age on the day of each measurement in ${zone}`, () => {
    const previousTz = process.env.TZ;
    process.env.TZ = zone;
    try {
      for (const [birth, observed, age] of [
        ['2026-01-01', '2026-01-01', '0 form.measurement.daysOld'],
        ['2025-12-31', '2026-01-07', '7 form.measurement.daysOld'],
        ['2025-12-31', '2026-01-08', '1 form.measurement.weeksOld'],
        ['2026-01-31', '2026-02-28', '4 form.measurement.weeksOld'],
        ['2026-02-01', '2026-03-08', '1 form.measurement.monthsOld'],
        ['2026-01-01', '2026-06-30', '5 form.measurement.monthsOld'],
        ['2026-01-01', '2026-07-01', '6 form.measurement.monthsOld'],
        ['2025-01-15', '2026-02-14', '12 form.measurement.monthsOld'],
        ['2025-01-01', '2026-12-31', '1 form.measurement.yearsOld'],
        ['2024-12-31', '2026-03-01', '1 form.measurement.yearsOld'],
        ['2024-01-01', '2026-01-01', '2 form.measurement.yearsOld'],
        // The antenatal record of 2020 passes the birth date as its box shows it.
        ['13/05/1990', '2026-05-12', '35 form.measurement.yearsOld'],
      ]) {
        // The epoch is midnight in Toronto, the evening before in Vancouver; only the calendar day counts.
        const [year, month, day] = observed.split('-').map(Number);
        const f = setup({12:{dateObserved:Date.UTC(year, month - 1, day, 5), dateObservedLocal:observed, dataField:'3.6', measuringInstruction:'in kg'}},
          {success:true}, Date, 'WT', birth);
        assert.equal(f.body.find(element => element.tag === 'a').children[0].textContent,
          `3.6 in kg (${observed} - ${AGE}${age})`, `born ${birth}`);
      }
    } finally {
      if (previousTz === undefined) delete process.env.TZ; else process.env.TZ = previousTz;
    }
  });
}

test('history without a readable birth date shows the day of the measurement and no age', () => {
  const f = setup({12:{dateObserved:Date.UTC(2026, 2, 10, 5), dateObservedLocal:'2026-03-10', dataField:'3.6', measuringInstruction:'in kg'}},
    {success:true}, Date, 'WT', '');
  assert.equal(f.body.find(element => element.tag === 'a').children[0].textContent, '3.6 in kg (2026-03-10)');
});
