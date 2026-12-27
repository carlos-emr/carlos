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
function section(name) {
  const start = source.indexOf(`// <${name}>`);
  const end = source.indexOf(`// </${name}>`, start);
  assert.ok(start >= 0 && end > start, `${name} section markers are present`);
  return source.slice(start, end);
}
const PARAMETER = 'carlos-choice-state';
const ORIGIN = 'https://emr.example.test';

class FakeForm {
  constructor({ action = '../eform/addEForm?efmfid=1', elements = [] } = {}) {
    this.attributes = { action, method: 'post' };
    this.elements = elements;
    this.added = [];
  }
  getAttribute(name) { return Object.hasOwn(this.attributes, name) ? this.attributes[name] : null; }
  querySelector() { return this.added.find(input => !input.removed) || null; }
  appendChild(input) { this.added.push(input); }
}
const control = (type, name, { disabled = false, ...rest } = {}) =>
  ({ type, name, matches: selector => selector === ':disabled' && disabled, ...rest });
const box = (name, checked, disabled) => control('checkbox', name, { checked, disabled });
const list = (name, selected, disabled) => control('select-multiple', name, {
  disabled,
  options: selected.map(option => control('option', '', { selected: option !== false, disabled: option === 'disabled' })),
});

/** Runs the shipped sections with a fake page, after a script of the form's own, and returns what a save of a form posts. */
function load({ formDataEvent = true, formScript = '' } = {}) {
  const listeners = [];
  const timers = [];
  FakeForm.prototype.submit = function () { this.posted = [...this.added]; };
  const context = {
    eformFormDataEventSupported: formDataEvent,
    eformPreflights: new WeakSet(),
    HTMLFormElement: FakeForm,
    document: {
      baseURI: ORIGIN + '/carlos/eform/efmformadd_data?fid=1',
      addEventListener: (type, listener) => listeners.push({ type, listener }),
      createElement: () => ({ remove() { this.removed = true; } }),
    },
    window: { location: { origin: ORIGIN } },
    URL, Map, Set, WeakMap, Uint8Array, RangeError, crypto, TextEncoder, btoa, Element: class {},
    setTimeout: callback => timers.push(callback),
  };
  const sections = ['eform-field-carrier', 'eform-prose-carrier', 'eform-choice-state'].map(section).join('\n');
  vm.runInNewContext(formScript + sections + '\nthis.choiceState = eformChoiceState; this.preflights = eformPreflights;', context);
  const fire = (type, event) => listeners.filter(entry => entry.type === type).forEach(entry => entry.listener(event));
  return {
    describe: elements => plain(context.choiceState.describe(new FakeForm({ elements }))),
    encode: context.choiceState.encode,
    addTemporaryInput: context.choiceState.addTemporaryInput,
    preflights: context.preflights,
    fire,
    runTimers: () => timers.splice(0).forEach(callback => callback()),
  };
}
const plain = value => JSON.parse(JSON.stringify(value));
const decode = text => JSON.parse(Buffer.from(text, 'base64url').toString('utf8'));

test('reports the boxes a user left unticked and says nothing about ticked or disabled ones', () => {
  const { describe } = load();
  assert.deepEqual(describe([box('cleared', false), box('ticked', true), box('offByScript', false, true),
    control('text', 'note'), control('checkbox', '', { checked: false })]),
  { boxes: { cleared: '0' }, emptyLists: [] });
});

test('reports every position of boxes that share a name, or that share it with another control', () => {
  const { describe } = load();
  assert.deepEqual(describe([box('standing', false), box('standing', true), box('standing', false, true),
    box('standing', true), box('other', true), control('hidden', 'other')]),
  { boxes: { standing: '01-1', other: '1' }, emptyLists: [] });
});

test('reports the multiple selects in which nothing is chosen', () => {
  const { describe } = load();
  assert.deepEqual(describe([list('empty', [false, false]), list('noOptions', []), list('onlyDisabledChosen', ['disabled']),
    list('chosen', [false, true]), list('offByScript', [false], true), list('twice', [false]), list('twice', [true]),
    control('select-one', 'dropDown', { options: [] })]),
  { boxes: {}, emptyLists: ['empty', 'noOptions', 'onlyDisabledChosen'] });
});

test('reports nothing for a form whose own entries say everything', () => {
  const { describe } = load();
  assert.equal(describe([box('ticked', true), list('chosen', [true]), control('text', 'note')]), null);
});

test('keeps field names a script object also has, and writes only WAF-neutral characters', () => {
  const { describe, encode } = load();
  const names = ['constructor', '__proto__', 'Vérifié "a" <b> ??>>~~ œdème'];
  const text = encode(describe(names.map(name => box(name, false))));
  assert.match(text, /^[A-Za-z0-9_-]+$/);
  assert.deepEqual(Object.keys(decode(text).boxes).sort(), [...names].sort());
});

test('writes the same report in a form that brings an old Prototype.js', () => {
  const formScript = fs.readFileSync(path.join(__dirname, 'fixtures/eform/old-prototype-imitation.js'), 'utf8');
  const elements = [box('lone', false), box('Vérifié "a" \\ b', false), box('standing', false), box('standing', true),
    list('empty', [false]), list('second "list"', []), list('chosen', [false, true])];
  const report = page => {
    const formData = new FormData();
    page.fire('formdata', { target: new FakeForm({ elements }), formData });
    return formData.get(PARAMETER);
  };
  const expected = report(load());
  assert.deepEqual(decode(expected).emptyLists, ['empty', 'second "list"']);
  assert.equal(report(load({ formScript })), expected);
});

test('adds the report to a save only, not to a preflight or to a form that posts elsewhere', () => {
  const page = load();
  const post = (form) => {
    const formData = new FormData();
    page.fire('formdata', { target: form, formData });
    return formData.getAll(PARAMETER);
  };
  const elements = [box('cleared', false)];
  const saved = post(new FakeForm({ elements }));
  assert.equal(saved.length, 1);
  assert.deepEqual(decode(saved[0]), { boxes: { cleared: '0' }, emptyLists: [] });
  assert.deepEqual(post(new FakeForm({ elements, action: '../eform/createpdf' })), []);
  const preflight = new FakeForm({ elements });
  page.preflights.add(preflight);
  assert.deepEqual(post(preflight), []);
});

test('puts the report in the form for a save that its own button posts with a script', () => {
  const page = load();
  const form = new FakeForm({ elements: [box('cleared', false)] });
  page.addTemporaryInput(form);
  page.addTemporaryInput(form);
  assert.equal(form.added[0].removed, true, 'a second report replaces the first');
  assert.deepEqual(form.added.filter(input => !input.removed).map(input => [input.type, input.name, decode(input.value)]),
    [['hidden', PARAMETER, { boxes: { cleared: '0' }, emptyLists: [] }]]);
  page.runTimers();
  assert.equal(form.added[1].removed, true);

  const nothingToReport = new FakeForm({ elements: [box('ticked', true)] });
  page.addTemporaryInput(nothingToReport);
  assert.deepEqual(nothingToReport.added, []);
});

test('uses a temporary hidden input in browsers without the formdata event', () => {
  const page = load({ formDataEvent: false });
  const form = new FakeForm({ elements: [box('cleared', false)] });
  form.submit();
  assert.equal(form.posted.length, 1);
  assert.equal(form.posted[0].name, PARAMETER);
  assert.deepEqual(decode(form.posted[0].value), { boxes: { cleared: '0' }, emptyLists: [] });
  page.runTimers();
  assert.equal(form.posted[0].removed, true);

  const native = new FakeForm({ elements: [box('cleared', false)] });
  page.fire('submit', { target: native, defaultPrevented: true });
  assert.equal(native.added.length, 0, 'a cancelled save adds nothing');
  page.fire('submit', { target: native, defaultPrevented: false });
  assert.equal(native.added.length, 1);

  const elsewhere = new FakeForm({ elements: [box('cleared', false)], action: '../eform/createpdf' });
  elsewhere.submit();
  assert.equal(elsewhere.posted.length, 0);
});
