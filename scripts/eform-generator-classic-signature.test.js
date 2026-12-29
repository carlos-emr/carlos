/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

/*
 * The classic signature area of forms built in the eForm Generator. The generator's own code writes the
 * form's script here, and that script then runs against a stand-in for the signature library.
 */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const GENERATOR = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/eform/eformGenerator.jsp');

function decode(html) {
  return html.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&amp;/g, '&');
}

/** The options that the generated form gives the signature library for this drawn box. */
function signatureOptions(box) {
  const source = fs.readFileSync(GENERATOR, 'utf8');
  const from = source.indexOf('//reference built in signatureControl');
  const to = source.indexOf('//reference Signature library', from);
  assert.ok(from >= 0 && to > from, 'the signature part of eformGenerator.jsp was not found');
  const generator = {
    textTop: '', sigOffset: 0, ...box, document: { getElementById: id => ({ checked: id === 'AddSignatureClassic' }) },
  };
  vm.runInNewContext(source.slice(from, to), generator);
  const [, script] = /<script type="text\/javascript">([\s\S]*?)<\/script>/.exec(decode(generator.textTop));
  const calls = [];
  const jQuery = () => ({ ready: run => run() });
  vm.runInNewContext(script, { document: {}, jQuery, signatureControl: { initialize: options => calls.push(options) } });
  assert.equal(calls.length, 1);
  return { ...calls[0] };
}

test('a drawn signature box gives the signature its place and size', () => {
  assert.deepEqual(
    signatureOptions({ SignatureHolderX: 30, SignatureHolderY: 870, SignatureHolderW: 210, SignatureHolderH: 64, sigOffset: 1100 }),
    { eform: true, height: 64, width: 210, top: 1970, left: 30 });
});

test('a box that was never drawn gives the signature no size, so it keeps its own', () => {
  assert.deepEqual(
    signatureOptions({ SignatureHolderX: 0, SignatureHolderY: 0, SignatureHolderW: 0, SignatureHolderH: 0 }),
    { eform: true, top: 0, left: 0 });
});

test('a box drawn as a line leaves out only the size it does not have', () => {
  assert.deepEqual(
    signatureOptions({ SignatureHolderX: 30, SignatureHolderY: 870, SignatureHolderW: 210, SignatureHolderH: 0 }),
    { eform: true, width: 210, top: 870, left: 30 });
});
