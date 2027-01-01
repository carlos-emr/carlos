/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Issue #6937: the BC bill form posts its service start and end times in hidden hour and minute fields.
// This runs the handlers from js/billing/CA/BC/billingBC.js against a small stand-in for jQuery and the DOM.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const SCRIPT = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'billing', 'CA', 'BC',
  'billingBC.js'), 'utf8');

function slice(from, to) {
  const start = SCRIPT.indexOf(from);
  const end = SCRIPT.indexOf(to, start);
  assert.ok(start > 0 && end > start, `${from} .. ${to}`);
  return SCRIPT.slice(start, end);
}

function form() {
  const fields = {};
  for (const id of ['serviceStartTime', 'serviceEndTime', 'xml_starttime_hr', 'xml_starttime_min', 'xml_endtime_hr',
    'xml_endtime_min']) {
    fields[id] = { id, value: '' };
  }
  const handlers = [];
  const alerts = [];
  const $ = (target) => {
    if (target && target.nodeType === 9) {
      return { on: (events, selector, handler) => handlers.push({ events: events.split(' '), selector, handler }) };
    }
    const field = fields[String(target).replace(/^#/, '')];
    return { val: () => field.value };
  };
  const context = {
    $,
    document: { nodeType: 9, getElementById: (id) => fields[id] },
    window: { alert: (message) => alerts.push(message) },
  };
  vm.createContext(context);
  vm.runInContext(slice('    function copyServiceTime(', '    function getDxInformation()'), context);
  vm.runInContext(slice("        $(document).on('change', '#serviceStartTime',", "        $(document).on('change', '#codingSystem',"), context);
  const fire = (event, id) => handlers
    .filter((h) => h.events.includes(event) && h.selector === `#${id}`)
    .forEach((h) => h.handler.call(fields[id], { type: event }));
  const pick = (id, time) => {
    fire('blur', id);
    fields[id].value = time;
    fire('change', id);
  };
  const pickerSets = (id, time) => {
    fields[id].value = time;
    context.copyShownServiceTime(fields[id]);
  };
  return { fields, alerts, fire, pick, pickerSets, context };
}

test('a start and end time picked with the mouse reach the posted fields', () => {
  const f = form();

  f.pick('serviceStartTime', '09:30');
  f.pick('serviceEndTime', '10:15');

  assert.equal(f.fields.xml_starttime_hr.value, '09');
  assert.equal(f.fields.xml_starttime_min.value, '30');
  assert.equal(f.fields.xml_endtime_hr.value, '10');
  assert.equal(f.fields.xml_endtime_min.value, '15');
  assert.deepEqual(f.alerts, []);
});

test('picking a different time replaces the one picked before', () => {
  const f = form();
  f.pick('serviceStartTime', '09:30');

  f.pick('serviceStartTime', '14:05');

  assert.equal(f.fields.xml_starttime_hr.value, '14');
  assert.equal(f.fields.xml_starttime_min.value, '05');
});

test('a typed time is copied when the field is left', () => {
  const f = form();
  f.fields.serviceStartTime.value = '8:45';

  f.fire('blur', 'serviceStartTime');

  assert.equal(f.fields.xml_starttime_hr.value, '08');
  assert.equal(f.fields.xml_starttime_min.value, '45');
});

test('clearing a time clears the posted fields', () => {
  const f = form();
  f.pick('serviceEndTime', '10:15');

  f.pick('serviceEndTime', '');

  assert.equal(f.fields.xml_endtime_hr.value, '');
  assert.equal(f.fields.xml_endtime_min.value, '');
});

test('an end time before the start time still warns, once', () => {
  const f = form();
  f.pick('serviceStartTime', '11:00');

  f.pick('serviceEndTime', '10:15');

  assert.deepEqual(f.alerts, ['Warning: the start time is greater than the end time.']);
});

test('both time fields are bound on change, not only on blur', () => {
  assert.match(SCRIPT, /\$\(document\)\.on\('change', '#serviceStartTime'/);
  assert.match(SCRIPT, /\$\(document\)\.on\('change', '#serviceEndTime'/);
});

test('a time the picker sets is copied at once, before its delayed change event', () => {
  const f = form();
  f.fire('blur', 'serviceStartTime');

  f.pickerSets('serviceStartTime', '14:05');
  f.pickerSets('serviceEndTime', '15:10');

  assert.deepEqual([f.fields.xml_starttime_hr.value, f.fields.xml_starttime_min.value,
    f.fields.xml_endtime_hr.value, f.fields.xml_endtime_min.value], ['14', '05', '15', '10']);
  assert.deepEqual(f.alerts, [], 'each click of the picker must not raise the start/end warning');
});

test('copying a shown time touches only that field\'s own hidden fields', () => {
  const f = form();
  f.pick('serviceEndTime', '10:15');

  f.pickerSets('serviceStartTime', '');
  assert.equal(f.context.copyShownServiceTime({ id: 'somethingElse', value: '09:00' }), '');
  assert.equal(f.context.copyShownServiceTime(null), '');

  assert.deepEqual([f.fields.xml_starttime_hr.value, f.fields.xml_starttime_min.value,
    f.fields.xml_endtime_hr.value, f.fields.xml_endtime_min.value], ['', '', '10', '15']);
});

test('the picker copies on every value it sets, and the form copies both times before it is sent', () => {
  assert.match(SCRIPT, /onValueUpdate: function \(_selectedDates, _dateStr, instance\) \{\s*copyShownServiceTime\(instance\.input\);/);
  const submit = slice('            submitHandler: function (form) {', '            },');
  const copies = [submit.indexOf("copyShownServiceTime(document.getElementById('serviceStartTime'))"),
    submit.indexOf("copyShownServiceTime(document.getElementById('serviceEndTime'))")];
  assert.ok(copies.every(at => at > 0 && at < submit.indexOf('form.submit()')), 'both times are copied before the form is sent');
});
