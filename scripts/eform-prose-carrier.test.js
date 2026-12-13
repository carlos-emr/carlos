/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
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
  constructor({ action = '../eform/addEForm?efmfid=1', method = 'post' } = {}) {
    this.attributes = { action, method };
  }
  getAttribute(name) { return Object.hasOwn(this.attributes, name) ? this.attributes[name] : null; }
}

function load({ formDataEvent = true } = {}) {
  const listeners = [];
  FakeForm.prototype.submit = function () {};
  const context = {
    eformFormDataEventSupported: formDataEvent,
    HTMLFormElement: FakeForm,
    document: {
      baseURI: ORIGIN + '/carlos/eform/efmformadd_data?fid=1',
      addEventListener: (type, listener, capture) => listeners.push({ type, listener, capture }),
    },
    window: { location: { origin: ORIGIN } },
    URL, Map, Set, WeakMap, Array, Uint8Array, crypto, Element: class {},
    setTimeout: () => {},
  };
  vm.runInNewContext(carrierSource + '\nthis.carrier = eformProseCarrier;', context);
  return { carrier: context.carrier, listeners };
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

test('never carries reserved CARLOS structural parameters even if they contain prose', () => {
  const { carrier } = load();
  for (const name of ['efmfid', 'EFMFID', 'efmdemographic_no', 'eform_link', 'CSRF-TOKEN',
    'docNo', 'recipientFaxNumber', 'carlosEformSubmission', 'carlos-data-uri', 'carlos-eform-prose']) {
    assert.equal(carrier.isCarriable(name, 'day 3 post op\nSutures out'), false, name);
  }
});

test('does not rewrite submissions to routes other than POST /eform/addEForm', () => {
  const { carrier } = load();
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: '../eform/addEForm?efmfid=1', method: 'post' }), null), true);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: '../eform/addEForm', method: 'get' }), null), false);
  assert.equal(carrier.postsToEFormSave(new FakeForm({ action: '../other/action', method: 'post' }), null), false);
});
