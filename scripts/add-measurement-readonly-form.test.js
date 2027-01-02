/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Issue #4715: opening a saved flowsheet reading shows it read-only with a Delete button. The
// page used to disable EVERY control of #measurementForm, including the hidden CSRF-TOKEN field
// CSRFGuard had put there, and a disabled control is not submitted, so Delete was refused with
// HTTP 403. This runs the externalized script of AddMeasurementData.jsp against a stub form
// and pins which controls end up disabled. The browser-level proof is the
// `flowsheet-measurement-delete` Playwright check.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEB = path.join(__dirname, '../src/main/webapp');
const JSP = process.env.ADD_MEASUREMENT_DATA_JSP || path.join(WEB,
  'WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementData.jsp');
const JS = path.join(WEB, 'js/encounter/flowsheet/carlosAddMeasurementData.js');
const jspSource = fs.readFileSync(JSP, 'utf8');
const jsSource = fs.readFileSync(JS, 'utf8');

function loadScript(context) {
  const starters = new Map();
  const handlers = new Map();
  context.carlosPage = {
    start(name, fn) { starters.set(name, fn); },
    on(type, map) {
      if (!handlers.has(type)) handlers.set(type, new Map());
      for (const [k, v] of Object.entries(map)) handlers.get(type).set(k, v);
    },
  };
  context.window = context;
  vm.createContext(context);
  vm.runInContext(jsSource, context);
  return { starters, handlers };
}

function control(tagName, type, name, id = '') {
  return { tagName: tagName.toUpperCase(), type, name, id, disabled: false, focus() {} };
}

function renderedForm(extra = []) {
  const elements = [
    control('input', 'hidden', 'numType'),
    control('input', 'hidden', 'demographicNo'),
    control('input', 'hidden', 'template'),
    control('input', 'hidden', 'id'),
    control('input', 'hidden', 'deleteCheckbox', 'deleteCheck'),
    control('fieldset', 'fieldset', ''),
    control('input', 'radio', 'inputMInstrc-0'),
    control('input', 'text', 'date-0', 'prevDate0'),
    control('select', 'select-one', 'inputValue-0', 'inputValue-0'),
    control('fieldset', 'fieldset', ''),
    control('textarea', 'textarea', 'comments-0'),
    control('input', 'submit', 'delete', 'deleteButton'),
    ...extra,
  ];
  return {
    elements,
    byName: (name) => elements.filter((el) => el.name === name),
    querySelectorAll: () => [],
  };
}

function runReadOnly(form, { withForm = true } = {}) {
  const ctx = {
    document: {
      getElementById(id) {
        if (id === 'measurementForm') return withForm ? form : null;
        return form.elements.find((el) => el.id === id) || null;
      },
    },
    Array,
  };
  const { starters } = loadScript(ctx);
  starters.get('addMeasurement.init')({
    dataset: {
      settings: JSON.stringify({ readOnly: true, rowCount: 1, calendarCount: 0, unconfirmedMessage: '' }),
      infoIcon: '',
    },
  });
}

test('hidden inputs stay enabled so the CSRFGuard token and the delete identity are submitted', () => {
  const form = renderedForm([control('input', 'hidden', 'CSRF-TOKEN')]);
  runReadOnly(form);
  assert.equal(form.byName('CSRF-TOKEN')[0].disabled, false, 'CSRF-TOKEN must be submitted with Delete');
  for (const el of form.elements.filter((e) => e.type === 'hidden')) {
    assert.equal(el.disabled, false, `hidden input ${el.name} must stay enabled: a disabled control is not submitted`);
  }
});

test('the visible data controls are read-only', () => {
  const form = renderedForm();
  runReadOnly(form);
  for (const name of ['inputMInstrc-0', 'date-0', 'inputValue-0', 'comments-0']) {
    assert.equal(form.byName(name)[0].disabled, true, `${name} must be disabled in the read-only view`);
  }
});

test('the Delete button stays enabled', () => {
  const form = renderedForm();
  runReadOnly(form);
  assert.equal(form.byName('delete')[0].disabled, false);
});

test('fieldsets are not disabled, because that would disable every control nested in them', () => {
  const form = renderedForm();
  runReadOnly(form);
  for (const el of form.elements.filter((e) => e.tagName === 'FIELDSET')) {
    assert.equal(el.disabled, false);
  }
});

test('a page without the form does not throw', () => {
  assert.doesNotThrow(() => runReadOnly(renderedForm(), { withForm: false }));
});

test('the read-only form omits data-on-submit and still posts the identity Delete needs', () => {
  assert.match(jspSource, /<c:when test="\$\{page\.readOnly\}">[\s\S]*?<form action="[^"]*"\s+id="measurementForm"\s+method="post">/);
  assert.match(jspSource, /<c:otherwise>[\s\S]*?<form action="[^"]*"\s+id="measurementForm"\s+method="post"\s+data-on-submit="addMeasurement\.submit">/);
  assert.match(jspSource, /<input type="hidden" name="deleteCheckbox" id="deleteCheck"/);
  assert.match(jspSource, /<input type="hidden" name="demographicNo"/);
});

test('Enter in the date field of a new entry saves by the script, and Delete still posts the form', () => {
  const sent = [];
  const button = { disabled: false, focus() {} };
  const form = {
    action: '/carlos/encounter/Measurements',
    querySelector: (sel) => (sel === 'input[name="CSRF-TOKEN"]' ? { value: 'fake-csrf-token' } : null),
    querySelectorAll: () => [],
  };
  const ctx = {
    document: { getElementById: (id) => (id === 'measurementForm' ? form : button) },
    opener: null,
    URLSearchParams,
    FormData: function () { return new URLSearchParams('date-0=2026-10-15 10:00'); },
    fetch: (url) => { sent.push(url); return new Promise(() => {}); },
  };
  const { starters, handlers } = loadScript(ctx);
  starters.get('addMeasurement.init')({
    dataset: {
      settings: JSON.stringify({ readOnly: false, rowCount: 1, calendarCount: 0, unconfirmedMessage: 'unconfirmed' }),
      infoIcon: '',
    },
  });
  let prevented = 0;
  const event = { preventDefault() { prevented += 1; } };
  handlers.get('submit').get('addMeasurement.submit')(form, event);
  handlers.get('submit').get('addMeasurement.submit')(form, event);
  assert.equal(prevented, 2, 'the browser must not post the form as well');
  assert.deepEqual(sent, ['/carlos/encounter/Measurements?ajax=true']);
});
