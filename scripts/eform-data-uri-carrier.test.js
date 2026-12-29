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
/*
 * The page half of the eForm signature data-URI carrier (#3552), run from the shipped toolbar source.
 *
 * eform_floating_toolbar.js moves signature-pad data URIs out of an eForm's author-named fields into
 * the one argument the WAF exempts (carlos-data-uri) and leaves carlos-data-uri:<n> behind;
 * AddEFormController restores them through EFormDataUriCarrier. The shared case file makes both sides
 * decide every value the same way (EFormDataUriCarrierUnitTest reads it too). The real browser paths
 * (formdata event, legacy temporary inputs) are driven in Chromium by eform-toolbar-browser-check.js.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js'), 'utf8');
const start = source.indexOf('// <eform-data-uri-carrier>');
const end = source.indexOf('// </eform-data-uri-carrier>', start);
assert.ok(start >= 0 && end > start, 'carrier section markers are present');
const carrierSource = source.slice(start, end);
const shared = JSON.parse(fs.readFileSync(path.join(__dirname, 'fixtures/eform/data-uri-carrier-cases.json'), 'utf8'));

const PNG = shared.cases.find(c => c.name === 'canvas PNG').value;
const JSIGNATURE = shared.cases.find(c => c.name === 'jSignature strokes').value;
const ORIGIN = 'https://emr.example.test';

class FakeForm {
  constructor({ action = '../eform/addEForm?efmfid=1', method = 'post' } = {}) {
    this.attributes = { action, method };
    // What a template field named "action" or "method" does to the properties.
    this.action = { name: 'action', value: 'clobbered' };
    this.method = { name: 'method', value: 'clobbered' };
  }
  getAttribute(name) { return Object.hasOwn(this.attributes, name) ? this.attributes[name] : null; }
}

/** Loads the carrier section with stub browser globals; returns its API and what it registered. */
function load({ formDataEvent = true } = {}) {
  const listeners = [];
  const timers = [];
  let nativeSubmits = 0;
  FakeForm.prototype.submit = function () { nativeSubmits++; };
  const nativeSubmit = FakeForm.prototype.submit;
  const context = {
    eformFormDataEventSupported: formDataEvent,
    HTMLFormElement: FakeForm,
    document: {
      baseURI: ORIGIN + '/carlos/eform/efmformadd_data?fid=1',
      addEventListener: (type, listener, capture) => listeners.push({ type, listener, capture }),
    },
    window: { location: { origin: ORIGIN } },
    atob, URL, Map, Set, WeakMap, Array, Uint8Array, crypto, Element: class {},
    setTimeout: callback => timers.push(callback),
  };
  vm.runInNewContext(carrierSource + '\nthis.carrier = eformDataUriCarrier;', context);
  return { carrier: context.carrier, listeners, timers, nativeSubmit, nativeSubmits: () => nativeSubmits };
}

test('decides every shared case exactly as EFormDataUriCarrier does', () => {
  const { carrier } = load();
  assert.ok(shared.cases.length > 20);
  for (const c of shared.cases) {
    assert.equal(carrier.isCarriable(c.value), c.accepted, c.name);
  }
});

test('refuses non-strings and payloads past the shared size limit', () => {
  const { carrier } = load();
  assert.equal(carrier.isCarriable(undefined), false);
  assert.equal(carrier.isCarriable({ value: PNG }), false);
  // MAX_PAYLOAD_CHARS = EFormDataUriCarrier.MAX_BASE64_CHARS; one more 4-character group is refused.
  const header = PNG.slice('data:image/png;base64,'.length, 'data:image/png;base64,'.length + 12);
  const at = 'data:image/png;base64,' + header + 'A'.repeat(6990504 - 12);
  assert.equal(carrier.isCarriable(at), true);
  assert.equal(carrier.isCarriable(at + 'AAAA'), false);
  assert.equal(carrier.isCarriable('data:image/jsignature;base30,' + 'a'.repeat(6990505)), false);
});

const NONCED = /^carlos-data-uri:([0-9a-f]{32}):(\d+)$/;

/** The nonce the request's references bear; asserts they all bear the posted one. */
function postedNonce(data) {
  const nonces = data.getAll('carlos-data-uri-nonce');
  assert.equal(nonces.length, 1, 'exactly one nonce is posted');
  assert.match(nonces[0], /^[0-9a-f]{32}$/);
  return nonces[0];
}

test('rewrites the request: references in place, carried values appended once each', () => {
  const { carrier } = load();
  const data = new FormData();
  data.append('efmfid', '1');
  data.append('SignatureBox', PNG);
  data.append('clinicalNote', 'Routine follow up.');
  data.append('StoreSignature1', JSIGNATURE);
  data.append('MirrorSignature', PNG);
  data.append('carlos-image-link', JSON.stringify({ id: 'sig', value: PNG }));
  data.append('svgDrawing', 'data:image/svg+xml;base64,PHN2Zz4=');

  assert.equal(carrier.carryFormData(data), 2);

  const nonce = postedNonce(data);
  assert.deepEqual(Array.from(data.entries()), [
    ['efmfid', '1'],
    ['SignatureBox', `carlos-data-uri:${nonce}:0`],
    ['clinicalNote', 'Routine follow up.'],
    ['StoreSignature1', `carlos-data-uri:${nonce}:1`],
    ['MirrorSignature', `carlos-data-uri:${nonce}:0`],
    // The image placeholder has its own exemption (1030) and is JSON, never carried.
    ['carlos-image-link', JSON.stringify({ id: 'sig', value: PNG })],
    // SVG can hold script: posted where it is, so the WAF still scores it.
    ['svgDrawing', 'data:image/svg+xml;base64,PHN2Zz4='],
    ['carlos-data-uri', PNG],
    ['carlos-data-uri', JSIGNATURE],
    ['carlos-data-uri-nonce', nonce],
  ]);
});

test('draws a fresh nonce for every request', () => {
  const { carrier } = load();
  const nonces = new Set();
  for (let i = 0; i < 20; i++) {
    const data = new FormData();
    data.append('SignatureBox', PNG);
    carrier.carryFormData(data);
    const nonce = postedNonce(data);
    assert.equal(data.get('SignatureBox'), `carlos-data-uri:${nonce}:0`);
    nonces.add(nonce);
  }
  assert.equal(nonces.size, 20);
});

test('keeps repeated names and file entries in their places', () => {
  const { carrier } = load();
  const data = new FormData();
  const file = new File(['scan'], 'scan.pdf', { type: 'application/pdf' });
  data.append('pads', PNG);
  data.append('upload', file);
  data.append('pads', 'second value');
  carrier.carryFormData(data);
  const entries = Array.from(data.entries());
  assert.deepEqual(entries.map(([name]) => name), ['pads', 'upload', 'pads', 'carlos-data-uri', 'carlos-data-uri-nonce']);
  assert.deepEqual(data.getAll('pads'), [`carlos-data-uri:${postedNonce(data)}:0`, 'second value']);
  assert.equal(entries[1][1].name, 'scan.pdf');
});

test('leaves a request with nothing to carry, or already carried, untouched', () => {
  const { carrier } = load();
  const plain = new FormData();
  plain.append('clinicalNote', 'carlos-data-uri:0');
  assert.equal(carrier.carryFormData(plain), 0);
  assert.deepEqual(Array.from(plain.entries()), [['clinicalNote', 'carlos-data-uri:0']]);
  assert.equal(plain.has('carlos-data-uri-nonce'), false);

  const carried = new FormData();
  carried.append('SignatureBox', PNG);
  carried.append('carlos-data-uri', PNG);
  assert.equal(carrier.carryFormData(carried), 0);
  assert.equal(carried.get('SignatureBox'), PNG);
});

test('carries at most EFormDataUriCarrier.MAX_VALUES distinct values', () => {
  const { carrier } = load();
  const pads = [];
  for (let i = 0; i < 258; i++) {
    // Distinct, valid PNG data URIs: the PNG signature then a varying tail.
    const tail = Buffer.from(String(i).padStart(3, '0') + '!').toString('base64');
    pads.push(['pad' + i, PNG.slice(0, 'data:image/png;base64,'.length + 12) + tail]);
  }
  assert.ok(pads.every(([, value]) => carrier.isCarriable(value)));
  const plan = carrier.plan(pads, '0123456789abcdef0123456789abcdef');
  assert.equal(plan.carried.length, 256);
  assert.equal(plan.replacements.size, 256);
  assert.equal(plan.replacements.has(256), false);
  assert.equal(plan.replacements.get(255), 'carlos-data-uri:0123456789abcdef0123456789abcdef:255');
});

test('only an eForm save form is rewritten', () => {
  const { carrier } = load();
  // The server writes action="../eform/addEForm?..."; fields named action/method do not hide it.
  assert.equal(carrier.postsToEFormSave(new FakeForm()), true);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: ORIGIN + '/eform/addEForm' })), true);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ method: null })), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: null })), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: ORIGIN + '/carlos/eform/addEForm;jsessionid=x?efmfid=1' })), true);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ method: 'POST' })), true);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ method: 'get' })), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: ORIGIN + '/carlos/eform/addEFormEvil' })), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: ORIGIN + '/carlos/eform/editForm' })), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: 'https://elsewhere.test/carlos/eform/addEForm' })), false);
  assert.equal(carrier.postsToEFormSave({ getAttribute: () => 'post' }), false);
});

/** A submit button with the given override attributes. */
function submitter(attributes = {}) {
  return {
    hasAttribute: name => Object.hasOwn(attributes, name),
    getAttribute: name => (Object.hasOwn(attributes, name) ? attributes[name] : null),
  };
}

test("a submit button's formaction/formmethod decide the destination", () => {
  const { carrier } = load();
  const form = new FakeForm();
  assert.equal(carrier.postsToEFormSave(form, submitter()), true);
  assert.equal(carrier.postsToEFormSave(form, submitter({ formaction: '../eform/addEForm?print=true' })), true);
  assert.equal(carrier.postsToEFormSave(form, submitter({ formaction: '/carlos/eform/otherRoute' })), false);
  assert.equal(carrier.postsToEFormSave(form, submitter({ formmethod: 'get' })), false);
  assert.equal(carrier.postsToEFormSave(form, submitter({ formmethod: 'dialog' })), false);
  const elsewhere = new FakeForm({ action: '/carlos/somewhere' });
  assert.equal(carrier.postsToEFormSave(elsewhere, submitter({ formaction: '../eform/addEForm' })), true);
});

test('with the formdata event, rewrites each eForm save request as it is built', () => {
  const { listeners, timers } = load();
  const formdata = listeners.filter(l => l.type === 'formdata');
  assert.equal(formdata.length, 1);
  assert.equal(formdata[0].capture, true, 'capture phase: formdata does not bubble');
  const submit = listeners.filter(l => l.type === 'submit');
  assert.equal(submit.length, 1);
  assert.equal(submit[0].capture, true, 'the submitter is noted before any handler can take over');

  // A clicked button that posts elsewhere: that request keeps its raw values.
  const form = new FakeForm();
  const elsewhere = new FormData();
  elsewhere.append('SignatureBox', PNG);
  submit[0].listener({ target: form, submitter: submitter({ formaction: '/carlos/eform/otherRoute' }) });
  formdata[0].listener({ target: form, formData: elsewhere });
  assert.equal(elsewhere.get('SignatureBox'), PNG);
  // A handler that cancels it and calls form.submit() saves through the form's own action.
  submit[0].listener({ target: form, submitter: submitter({ formaction: '/carlos/eform/otherRoute' }) });
  form.submit();
  const takeover = new FormData();
  takeover.append('SignatureBox', PNG);
  formdata[0].listener({ target: form, formData: takeover });
  assert.match(takeover.get('SignatureBox'), NONCED);
  // The noted submitter is forgotten on the next task.
  submit[0].listener({ target: form, submitter: submitter({ formaction: '/carlos/eform/otherRoute' }) });
  timers.splice(0).forEach(callback => callback());
  const later = new FormData();
  later.append('SignatureBox', PNG);
  formdata[0].listener({ target: form, formData: later });
  assert.match(later.get('SignatureBox'), NONCED);

  const save = new FormData();
  save.append('SignatureBox', PNG);
  formdata[0].listener({ target: new FakeForm(), formData: save });
  assert.match(save.get('SignatureBox'), NONCED);

  const other = new FormData();
  other.append('SignatureBox', PNG);
  formdata[0].listener({ target: new FakeForm({ action: ORIGIN + '/carlos/somewhere' }), formData: other });
  assert.equal(other.get('SignatureBox'), PNG);
});

test('without the formdata event, wraps form.submit() and the submit event instead', () => {
  const { listeners, nativeSubmit, nativeSubmits } = load({ formDataEvent: false });
  assert.equal(listeners.some(l => l.type === 'formdata'), false);
  const submit = listeners.filter(l => l.type === 'submit');
  assert.equal(submit.length, 1);
  assert.notEqual(submit[0].capture, true, 'bubble phase, after the template\'s own submit handlers');
  assert.equal(listeners.filter(l => l.type === 'click' && l.capture === true).length, 1,
    'the submitter comes from the click: these browsers lack SubmitEvent.submitter');
  assert.notEqual(FakeForm.prototype.submit, nativeSubmit);
  // A form that is not an eForm save passes straight through.
  new FakeForm({ action: ORIGIN + '/carlos/somewhere' }).submit();
  assert.equal(nativeSubmits(), 1);
});
