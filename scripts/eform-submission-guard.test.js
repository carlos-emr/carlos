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
const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js'), 'utf8');
const start = source.indexOf('// Guard the actual submission');
const end = source.indexOf('/*\n * The server adds a hidden newForm', start);
assert.ok(start >= 0 && end > start);

function setup({ navigation = true, templateBindings = "", windowName = "" } = {}) {
  const listeners = {};
  const nextTasks = [];
  const button = { disabled: false };
  let submitted = 0;
  let spinnerHidden = 0;
  let throws = false;
  class Form {
    constructor(guarded = true) { this.guarded = guarded; this.attributes = {}; }
    // As in the DOM, the target property reflects the target attribute, and a control named
    // "target" (an own property here) hides the property but not the attribute.
    get target() { return this.attributes.target ?? ''; }
    set target(value) { this.attributes.target = String(value); }
    getAttribute(name) { return Object.hasOwn(this.attributes, name) ? this.attributes[name] : null; }
    querySelector() { return this.guarded ? {} : null; }
    submit() { if (throws) throw new Error('synthetic navigation error'); submitted++; }
  }
  const form = new Form();
  vm.runInNewContext(templateBindings + source.slice(start, end), {
    HTMLFormElement: Form, WeakSet, WeakMap,
    HideSpin: () => spinnerHidden++,
    document: { getElementById: () => button },
    window: {
      name: windowName,
      addEventListener: (type, listener) => { listeners[type] = listener; },
      navigation: navigation ? { addEventListener: (type, listener) => { listeners[type] = listener; } } : undefined,
    },
    getEForm: () => form,
    setTimeout: callback => nextTasks.push(callback),
  });
  return { form, Form, button, listeners, submitted: () => submitted, hidden: () => spinnerHidden,
    fail: value => { throws = value; }, flush: () => { while (nextTasks.length) nextTasks.shift()(); } };
}
function submitEvent(form, prevented = false) {
  return { target: form, defaultPrevented: prevented, preventDefault() { this.defaultPrevented = true; } };
}

test('direct submit only navigates once and disables toolbar Save', () => {
  const s = setup();
  s.form.submit(); s.form.submit();
  assert.equal(s.submitted(), 1);
  assert.equal(s.button.disabled, true);
});
test('unrelated forms retain native submission behavior', () => {
  const s = setup(); const form = new s.Form(false);
  form.submit(); form.submit();
  assert.equal(s.submitted(), 2);
  assert.equal(s.button.disabled, false);
});
test('native submit exception unlocks the next attempt', () => {
  const s = setup(); s.fail(true);
  assert.throws(() => s.form.submit(), /synthetic/);
  assert.equal(s.button.disabled, false);
  s.fail(false); s.form.submit(); assert.equal(s.submitted(), 1);
});
test('template validation cancellation does not lock Save', () => {
  const s = setup();
  s.listeners.submit(submitEvent(s.form, true)); s.flush();
  assert.equal(s.button.disabled, false);
  assert.equal(s.hidden(), 1);
  s.form.submit(); assert.equal(s.submitted(), 1);
});
test('native submit blocks the next activation without changing the submitter', () => {
  const s = setup(); const first = submitEvent(s.form);
  first.submitter = { name: 'newForm', value: 'false', disabled: false };
  s.listeners.submit(first); s.flush();
  assert.equal(first.defaultPrevented, false);
  assert.equal(first.submitter.disabled, false);
  assert.equal(first.submitter.value, 'false');
  const second = submitEvent(s.form); s.listeners.submit(second);
  assert.equal(second.defaultPrevented, true);
});
test('late cancellation releases a native submit reservation', () => {
  const s = setup(); const event = submitEvent(s.form);
  s.listeners.submit(event); event.preventDefault(); s.flush();
  assert.equal(s.button.disabled, false);
  assert.equal(s.hidden(), 1);
  s.form.submit(); assert.equal(s.submitted(), 1);
});
test('late handler can take over native submission with one explicit form.submit', () => {
  const s = setup(); const event = submitEvent(s.form);
  s.listeners.submit(event);
  event.preventDefault(); s.form.submit(); s.form.submit(); s.flush();
  assert.equal(s.submitted(), 1);
  assert.equal(s.button.disabled, true);
});
test('back-forward restoration unlocks editing for another submission attempt', () => {
  const s = setup(); s.form.submit();
  s.listeners.pageshow({ persisted: true });
  assert.equal(s.button.disabled, false);
  s.form.submit(); assert.equal(s.submitted(), 2);
});

test('template lexical bindings do not collide with private guard state', () => {
  const s = setup({ templateBindings: 'const submittingEForms = 1, pendingEFormSubmits = 2, eformNativeSubmit = 3;\n' });
  s.form.submit(); s.form.submit(); assert.equal(s.submitted(), 1);
});
test('canceled navigation permits a subsequent actual submission', () => {
  const s = setup(); s.form.submit(); s.listeners.navigateerror();
  assert.equal(s.button.disabled, false);
  assert.equal(s.hidden(), 1);
  s.form.submit(); assert.equal(s.submitted(), 2);
});
test('legacy unload cancellation recovers while ordinary navigation remains guarded', () => {
  const s = setup({ navigation: false }); s.form.submit();
  s.listeners.beforeunload({ defaultPrevented: false, returnValue: '' }); s.flush();
  s.form.submit(); assert.equal(s.submitted(), 1);
  s.listeners.beforeunload({ defaultPrevented: true, returnValue: '' }); s.flush();
  assert.equal(s.button.disabled, false);
  s.form.submit(); assert.equal(s.submitted(), 2);
});

test('a submission into another window neither locks the form nor disables Save', () => {
  // The OSCAR 19 Rourke form posts the whole form to target="_blank" for each growth chart; this
  // page never navigates, so a guard taken here was never released.
  const s = setup();
  s.form.target = '_blank';
  s.form.submit(); s.form.submit();
  assert.equal(s.submitted(), 2);
  assert.equal(s.button.disabled, false);
  s.form.target = 'growthChartWindow';
  s.form.submit();
  assert.equal(s.submitted(), 3);
  assert.equal(s.button.disabled, false);
  // The form puts its target back before saving, and that save is guarded as before.
  s.form.target = '_self';
  s.form.submit(); s.form.submit();
  assert.equal(s.submitted(), 4);
  assert.equal(s.button.disabled, true);
});
test('a submit button aimed at another window does not reserve the form', () => {
  const s = setup(); const chart = submitEvent(s.form);
  chart.submitter = { formTarget: '_BLANK' };
  s.listeners.submit(chart); s.flush();
  assert.equal(chart.defaultPrevented, false);
  assert.equal(s.button.disabled, false);
  const save = submitEvent(s.form); save.submitter = { formTarget: '' };
  s.listeners.submit(save); s.flush();
  assert.equal(save.defaultPrevented, false);
  assert.equal(s.button.disabled, true);
});
test('a control named target does not take the form out of the guard', () => {
  // OSCAR-era forms name fields "target" (a target date or value). The control replaces the
  // form's target property, which used to read as another window's name and drop the guard.
  for (const attribute of [null, '_self']) {
    const s = setup({ windowName: 'eformWindow' });
    if (attribute !== null) s.form.target = attribute;
    Object.defineProperty(s.form, 'target', { value: { name: 'target', value: '2027-01-15' }, configurable: true });
    s.form.submit(); s.form.submit();
    assert.equal(s.submitted(), 1, String(attribute));
    assert.equal(s.button.disabled, true, String(attribute));
  }
});
test('a target naming this window, its parent or the top window is still guarded', () => {
  for (const target of ['eformWindow', '_parent', '_top', ' _SELF ']) {
    const s = setup({ windowName: 'eformWindow' });
    s.form.target = target;
    s.form.submit(); s.form.submit();
    assert.equal(s.submitted(), 1, target);
    assert.equal(s.button.disabled, true, target);
  }
});
