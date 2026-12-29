/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Which of a form's own buttons the eForm toolbar hides, run from the shipped source.
 *
 * The toolbar hides a form's submit button because its own Save presses that button, and Save
 * finds it by name. A script button that carries only the id (the OSCAR 19 Rourke Baby Record's
 * "Sign & Save") is never pressed, so hiding it removed the form's sign-and-save from the page.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const toolbarPath = path.join(__dirname, '../src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js');
const source = fs.readFileSync(toolbarPath, 'utf8');

function slice(from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `toolbar source no longer holds ${from}`);
  return source.slice(start, end);
}

const code = [
  slice('function isAdminPreview()', 'function hideAdminPreviewSaveButton()'),
  slice('function hideElements()', '/**\n * True when the form\'s own SubmitButton'),
  slice('function isScriptOnlySubmitButton(', '/**\n * A javascript includes method'),
].join('\n');

class NodeList extends Array {}

function control(attributes) {
  return {
    style: {},
    getAttribute: name => (name in attributes ? attributes[name] : null),
    get hidden() { return this.style.display === 'none'; },
  };
}

/**
 * A page holding the given controls, each described by its id, name and type attributes. The
 * returned array also carries the page's document click listeners, the toolbar Save steps they
 * called, and a switch for the outcome of the subject check.
 */
function page(controls, demographicNo, validPhone = true) {
  const elements = controls.map(attributes => Object.assign(control(attributes), { attributes }));
  const listeners = [];
  const calls = [];
  let blocked = false;
  const saveForm = {};
  const document = {
    forms: [saveForm],
    addEventListener(type, listener, capture) { listeners.push({ type, listener, capture }); },
    getElementById(id) {
      if (id === 'demographicNo') return demographicNo === undefined ? null : { value: demographicNo };
      return elements.find(element => element.attributes.id === id) || null;
    },
    getElementsByName(name) {
      return NodeList.from(elements.filter(element => element.attributes.name === name));
    },
  };
  const context = vm.createContext({
    document, NodeList,
    checkEFormPhoneInputs: () => { calls.push('checkEFormPhoneInputs'); return validPhone; },
    eFormValidationBlocked: () => { calls.push('eFormValidationBlocked'); return blocked; },
    appendImageInputs: () => calls.push('appendImageInputs'),
    moveSubject: () => calls.push('moveSubject'),
    eformChoiceState: { addTemporaryInput: form => { assert.equal(form, saveForm); calls.push('addTemporaryInput'); } },
  });
  vm.runInContext(code, context);
  context.hideElements();
  return Object.assign(elements, { listeners, calls, block: value => { blocked = value; } });
}

/** Clicks target through the page's document listeners; returns what the click was told to do. */
function click(p, target) {
  const event = {
    target, prevented: false, stopped: false,
    preventDefault() { this.prevented = true; },
    stopImmediatePropagation() { this.stopped = true; },
  };
  for (const { type, listener } of p.listeners) if (type === 'click') listener(event);
  return event;
}

test('a script button with only the SubmitButton id stays on the page', () => {
  const [signSave, print] = page([
    { id: 'SubmitButton', type: 'button' },
    { id: 'PrintButton', type: 'button' },
  ], '5');

  assert.equal(signSave.hidden, false);
  assert.equal(print.hidden, true);
});

test('a button element declared type="button" is treated the same way', () => {
  const [signSave] = page([{ id: 'SubmitButton', type: 'BUTTON' }], '5');

  assert.equal(signSave.hidden, false);
});

test('a submit button the toolbar presses by name is hidden as before', () => {
  const [named, both] = page([
    { name: 'SubmitButton', type: 'submit' },
    { id: 'PrintSubmitButton', name: 'PrintSubmitButton', type: 'button' },
  ], '5');

  assert.equal(named.hidden, true);
  assert.equal(both.hidden, true);
});

test('a script button that has the id and the name is hidden, because Save presses it', () => {
  const [button] = page([{ id: 'SubmitButton', name: 'SubmitButton', type: 'button' }], '5');

  assert.equal(button.hidden, true);
});

test('a script button with the id is hidden when another control has the name', () => {
  const [byId, byName] = page([
    { id: 'SubmitButton', type: 'button' },
    { name: 'SubmitButton', type: 'submit' },
  ], '5');

  assert.equal(byId.hidden, true);
  assert.equal(byName.hidden, false, 'hideElements stops at the control it finds by id, as before');
});

test('a native submit control with only the id is hidden: a plain submit is the same request', () => {
  const [submit, untyped] = [
    page([{ id: 'SubmitButton', type: 'submit' }], '5')[0],
    page([{ id: 'SubmitButton' }], '5')[0],
  ];

  assert.equal(submit.hidden, true);
  assert.equal(untyped.hidden, true);
});

test('the manager preview offers nothing that saves', () => {
  const [signSave] = page([{ id: 'SubmitButton', type: 'button' }], '-1');

  assert.equal(signSave.hidden, true);
});

test('a page without the toolbar demographic field keeps the script button', () => {
  const [signSave] = page([{ id: 'SubmitButton', type: 'button' }]);

  assert.equal(signSave.hidden, false);
});

test('the kept script button runs the toolbar Save steps before its own handler', () => {
  // The form's handler is its save (the Rourke form's Sign & Save): the toolbar's subject, the image
  // placeholders and the state of the boxes must be in the form first, as they are when the toolbar's
  // own Save is used.
  const p = page([{ id: 'SubmitButton', type: 'button' }], '5');
  const [signSave] = p;

  assert.equal(p.listeners.length, 1);
  assert.equal(p.listeners[0].capture, true, 'a capture listener on document runs before the button\'s onclick');
  const event = click(p, signSave);

  assert.deepEqual(p.calls, ['checkEFormPhoneInputs', 'eFormValidationBlocked', 'appendImageInputs', 'moveSubject',
    'addTemporaryInput']);
  assert.equal(event.prevented, false);
  assert.equal(event.stopped, false);
});

test('an invalid phone stops the kept script button before subject validation or saving', () => {
  const p = page([{ id: 'SubmitButton', type: 'button' }], '5', false);
  const event = click(p, p[0]);

  assert.deepEqual(p.calls, ['checkEFormPhoneInputs']);
  assert.equal(event.prevented, true);
  assert.equal(event.stopped, true);
});

test('a failed subject check stops the kept script button before the form saves', () => {
  const p = page([{ id: 'SubmitButton', type: 'button' }], '5');
  p.block(true);

  const event = click(p, p[0]);

  assert.deepEqual(p.calls, ['checkEFormPhoneInputs', 'eFormValidationBlocked']);
  assert.equal(event.prevented, true);
  assert.equal(event.stopped, true, 'the form\'s own handler must not run');
});

test('a click inside the kept button counts; a click elsewhere is left alone', () => {
  const p = page([{ id: 'SubmitButton', type: 'button' }], '5');
  const label = { label: true };
  p[0].contains = node => node === label;

  click(p, { elsewhere: true });
  assert.deepEqual(p.calls, []);
  click(p, label);
  assert.deepEqual(p.calls, ['checkEFormPhoneInputs', 'eFormValidationBlocked', 'appendImageInputs', 'moveSubject',
    'addTemporaryInput']);
});

test('a hidden submit button gets no extra click handling', () => {
  const p = page([{ name: 'SubmitButton', type: 'submit' }], '5');

  assert.deepEqual(p.listeners, []);
});
