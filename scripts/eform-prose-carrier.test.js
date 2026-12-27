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
const factoryStart = source.indexOf('// <eform-field-carrier>');
const factoryEnd = source.indexOf('// </eform-field-carrier>', factoryStart);
assert.ok(factoryStart >= 0 && factoryEnd > factoryStart, 'shared carrier factory markers are present');
const start = source.indexOf('// <eform-prose-carrier>');
const end = source.indexOf('// </eform-prose-carrier>', start);
assert.ok(start >= 0 && end > start, 'prose carrier section markers are present');
const carrierSource = source.slice(factoryStart, factoryEnd) + '\n' + source.slice(start, end);
const ORIGIN = 'https://emr.example.test';

class FakeForm {
  constructor({ action = '../eform/addEForm?efmfid=1', method = 'post', elements = [] } = {}) {
    this.attributes = { action, method };
    this.elements = elements;
  }
  getAttribute(name) { return Object.hasOwn(this.attributes, name) ? this.attributes[name] : null; }
  querySelector() { return null; }
}

function load({ formDataEvent = true, FormData, formScript = '' } = {}) {
  const listeners = [];
  const alerts = [];
  let nativeSubmits = 0;
  let clearedFlags = 0;
  let hiddenSpins = 0;
  FakeForm.prototype.submit = function () { nativeSubmits++; };
  const context = {
    FormData,
    eformFormDataEventSupported: formDataEvent,
    HTMLFormElement: FakeForm,
    document: {
      baseURI: ORIGIN + '/carlos/eform/efmformadd_data?fid=1',
      addEventListener: (type, listener, capture) => listeners.push({ type, listener, capture }),
    },
    window: { location: { origin: ORIGIN } },
    alert: (msg) => alerts.push(msg),
    clearWorkflowFlags: () => { clearedFlags++; },
    HideSpin: () => { hiddenSpins++; },
    URL, Map, Set, WeakMap, Uint8Array, RangeError, crypto, Element: class {},
    setTimeout: () => {},
  };
  vm.runInNewContext(formScript + carrierSource + '\nthis.carrier = eformProseCarrier;', context);
  return {
    carrier: context.carrier,
    listeners,
    alerts,
    nativeSubmits: () => nativeSubmits,
    clearedFlags: () => clearedFlags,
    hiddenSpins: () => hiddenSpins,
  };
}

test('carries clinical prose in author-named fields while leaving structural, numeric, and data-URI fields untouched', () => {
  const { carrier } = load();
  const data = new FormData();
  data.append('efmfid', '1');
  data.append('efmdemographic_no', '42');
  data.append('subject', 'Day 3 post op');
  data.append('Letter', '<p>RTL body</p>');
  data.append('SignatureBox', 'carlos-data-uri:0123456789abcdef0123456789abcdef:0');
  data.append('VisitDate', '2026-12-13');
  data.append('CheckBox1', 'on');
  data.append('BP', '120/80');
  data.append('ClinicalNotes', 'Wound clean, day 3 post op\nReviewed labs; find attached');
  data.append('ReasonForReferral', 'head CT');
  data.append('PacsLink', 'http://10.0.0.5/pacs/study');

  const count = carrier.carryFormData(data);
  assert.equal(count, 3);
  const nonce = data.get('carlos-eform-prose-nonce');
  assert.match(nonce, /^[0-9a-f]{32}$/);
  assert.equal(data.get('efmfid'), '1');
  assert.equal(data.get('subject'), 'Day 3 post op');
  assert.equal(data.get('Letter'), '<p>RTL body</p>');
  assert.equal(data.get('SignatureBox'), 'carlos-data-uri:0123456789abcdef0123456789abcdef:0');
  assert.equal(data.get('VisitDate'), '2026-12-13');
  assert.equal(data.get('CheckBox1'), 'on');
  assert.equal(data.get('BP'), '120/80');
  assert.equal(data.get('ClinicalNotes'), `carlos-eform-prose:${nonce}:0`);
  assert.equal(data.get('ReasonForReferral'), `carlos-eform-prose:${nonce}:1`);
  assert.equal(data.get('PacsLink'), `carlos-eform-prose:${nonce}:2`);
  assert.deepEqual(data.getAll('carlos-eform-prose'), [
    'Wound clean, day 3 post op\nReviewed labs; find attached',
    'head CT',
    'http://10.0.0.5/pacs/study',
  ]);
});

test('carries prose under a nonce the server accepts in a form that brings an old Prototype.js', () => {
  const formScript = fs.readFileSync(path.join(__dirname, 'fixtures/eform/old-prototype-imitation.js'), 'utf8');
  const { carrier } = load({ formScript });
  const nonces = new Set();
  for (let save = 0; save < 50; save++) { // enough saves for bytes below 16, which need a leading zero
    const data = new FormData();
    data.append('ClinicalNotes', 'Wound clean, day 3 post op');
    assert.equal(carrier.carryFormData(data), 1);
    const nonce = data.get('carlos-eform-prose-nonce');
    assert.match(nonce, /^[0-9a-f]{32}$/);
    assert.equal(data.get('ClinicalNotes'), `carlos-eform-prose:${nonce}:0`);
    nonces.add(nonce);
  }
  assert.equal(nonces.size, 50);
});

test('never carries reserved CARLOS structural parameters even if they contain prose', () => {
  const { carrier } = load();
  for (const name of ['efmfid', 'EFMFID', 'efmdemographic_no', 'eform_link', 'CSRF-TOKEN',
    'docNo', 'recipientFaxNumber', 'carlosEformSubmission', 'carlos-data-uri', 'carlos-choice-state', 'carlos-eform-prose']) {
    assert.equal(carrier.isCarriable(name, 'day 3 post op\nSutures out'), false, name);
  }
});

test('does not rewrite submissions to routes other than POST /eform/addEForm', () => {
  const { carrier } = load();
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: '../eform/addEForm?efmfid=1', method: 'post' }), null), true);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: '../eform/addEForm', method: 'get' }), null), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: '../other/action', method: 'post' }), null), false);
});

test('rejects submissions with a clear error when a prose field exceeds 256 KiB or exceeds 512 distinct values', () => {
  const { carrier, listeners, alerts, nativeSubmits, clearedFlags, hiddenSpins } = load();
  const oversized = 'day 3 post op ' + 'a'.repeat(256 * 1024);

  assert.equal(carrier.findLimitViolation([['ClinicalNotes', oversized]]), 'value-too-large');
  const overData = new FormData();
  overData.append('ClinicalNotes', oversized);
  assert.throws(() => carrier.carryFormData(overData), /value-too-large/);
  assert.equal(alerts.length, 1);
  assert.match(alerts[0], /256 KB/);
  assert.equal(clearedFlags(), 1);
  assert.equal(hiddenSpins(), 1);

  const manyEntries = [];
  for (let i = 0; i < 513; i++) {
    manyEntries.push(['Note' + i, 'Clinical prose note #' + i + '; follow up']);
  }
  assert.equal(carrier.findLimitViolation(manyEntries), 'too-many-values');

  const controls = manyEntries.map(([name, value]) => ({
    tagName: 'TEXTAREA', name, value, type: 'textarea', matches: () => false,
  }));
  const form = new FakeForm({ elements: controls });
  form.submit();
  assert.equal(nativeSubmits(), 0, 'programmatic submit is blocked when >512 distinct prose values');
  assert.equal(alerts.length, 2);
  assert.match(alerts[1], /512/);

  const bubbleSubmit = listeners.find((l) => l.type === 'submit' && !l.capture);
  assert.ok(bubbleSubmit, 'bubble-phase submit listener enforces prose carrier limits');
  let prevented = false;
  bubbleSubmit.listener({
    target: form,
    defaultPrevented: false,
    preventDefault() { prevented = true; },
  });
  assert.equal(prevented, true, 'native submit event is cancelled when prose carrier limit is exceeded');

  // Select options and checked checkbox/radio values count toward the 512-value limit before submit.
  const mixedControls = controls.slice(0, 511);
  mixedControls.push({
    tagName: 'SELECT',
    name: 'DiagnosisPick',
    matches: () => false,
    selectedOptions: [{ selected: true, matches: () => false, value: 'Follow up; head CT ordered' }],
  });
  mixedControls.push({
    tagName: 'INPUT',
    type: 'checkbox',
    name: 'ConsentCheck',
    checked: true,
    value: 'Patient consented; find attached notes',
    matches: () => false,
  });
  const mixedForm = new FakeForm({ elements: mixedControls });
  let mixedPrevented = false;
  bubbleSubmit.listener({
    target: mixedForm,
    defaultPrevented: false,
    preventDefault() { mixedPrevented = true; },
  });
  assert.equal(mixedPrevented, true, 'select and checked checkbox prose values are counted before submission');

  const option = mixedControls[511].selectedOptions[0];
  option.disabled = false;
  option.matches = (selector) => selector === ':disabled'; // inherited from optgroup
  assert.equal(carrier.checkFormLimits(mixedForm, null), null, 'disabled group leaves exactly 512 values');
  option.matches = () => false;

  // A hard wrap adds a newline during browser serialization, then CRLF on the wire.
  const note = 'a'.repeat(256 * 1024 - 1);
  const wrapped = new FakeForm({ elements: [{ name: 'Notes', tagName: 'TEXTAREA', value: note, wrap: 'hard' }] });
  const browser = load({ FormData: class {
    constructor(target) {
      assert.equal(target, wrapped);
      this.data = new FormData();
      this.data.append('Notes', note.slice(0, 80) + '\n' + note.slice(80));
      browser.listeners.find(l => l.type === 'formdata').listener({ target, formData: this.data });
    }
    entries() { return this.data.entries(); }
  } });
  assert.equal(browser.carrier.checkFormLimits(wrapped, null), null);
  wrapped.submit();
  assert.equal(browser.nativeSubmits(), 0);
  let cancelled = false;
  browser.listeners.find(l => l.type === 'submit' && !l.capture).listener({
    target: wrapped, preventDefault() { cancelled = true; },
  });
  assert.equal(cancelled, true);
  assert.equal(browser.alerts.length, 2, 'one warning per attempt');

  // Existing carrier parameter must not bypass prose limit checks.
  const preCarried = new FormData();
  preCarried.append('carlos-eform-prose', 'existing note');
  preCarried.append('ClinicalNotes', oversized);
  assert.throws(() => carrier.carryFormData(preCarried), /value-too-large/);

  const preCarriedForm = new FakeForm({ elements: controls });
  preCarriedForm.querySelector = () => ({ name: 'carlos-eform-prose' });
  assert.equal(carrier.carryControls(preCarriedForm), -1, 'carryControls rejects over-limit forms even when carrier input exists');
  assert.equal(carrier.checkFormLimits(mixedForm, null), 'too-many-values');
});
