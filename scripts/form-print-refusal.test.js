/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const h = require('./lib/playwright-harness');
const { assertPageNotInstalled, isPageNotInstalled, passOn } = require('./lib/form-print-refusal');

const headers = { [h.APPLICATION_HEADER]: 'none', 'content-type': 'text/html;charset=UTF-8' };
const messages = fs.readFileSync(path.join(__dirname, '../src/main/resources/oscarResources_en.properties'), 'utf8')
  .split('\n');
const message = key => messages.find(line => line.startsWith('error.refusal.' + key + '=')).split('=').slice(1).join('=');
const words = message('formPrintedPageMissing');
const refusal = { status: 422, headers, body: Buffer.from(`<p>${words}</p>`) };

test('the refusal is known by the words that CARLOS shows', () => {
  assert.equal(isPageNotInstalled(refusal), true);
  assertPageNotInstalled(refusal);
  assertPageNotInstalled({ ...refusal, body: message('formPrintLayoutMissing') });
});

for (const [label, change] of [['a PDF', { status: 200, body: '%PDF-1.7' }], ['the words under another status', { status: 500 }],
  ['another refusal', { body: '<p>The payment is not clear.</p>' }], ['no body', { body: undefined }],
  ['an answer that is not of CARLOS', { headers: { 'content-type': 'text/html' } }]]) {
  test(`${label} is a failure`, () => {
    assert.throws(() => assertPageNotInstalled({ ...refusal, ...change }, 'Print Pdf'), /Print Pdf answered HTTP/);
  });
}

test('the browser gets the expected refusal without a failed load, and every other answer as it is', async () => {
  const given = async answer => {
    const response = { status: () => answer.status, headers: () => answer.headers };
    let options;
    await passOn({ fulfill: async given => { options = given; } }, response, answer.body);
    assert.equal(options.response, response);
    assert.equal(options.body, answer.body);
    return options.status;
  };
  assert.equal(await given(refusal), 200);
  assert.equal(await given({ ...refusal, status: 500 }), undefined);
});
