/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const LOCAL = require('./fixtures/mcedt-local-addresses.json');
const { mayAskTheMinistry } = require('./lib/mcedt-service-routes');

test('an address that sends to the Ministry or reads from it is caught', () => {
  for (const address of ['/mcedt/uploadAndSubmitToMcedt', '/mcedt/autoUploadToMcedt', '/mcedt/autoUploadSubmitToMcedt',
    '/mcedt/kaiautodl', '/mcedt/kaiautodlDownload', '/mcedt/downloadList', '/mcedt/downloadSelected', '/mcedt/sentList',
    '/mcedt/sentDelete', '/mcedt/reSubmit', '/mcedt/resourceInfo', '/mcedt/mcedt']) {
    assert.equal(mayAskTheMinistry(address), true, address);
    assert.equal(mayAskTheMinistry(`/carlos${address}`), true, `/carlos${address}`);
  }
});

test('an address that nobody has looked at yet is caught', () => {
  assert.equal(mayAskTheMinistry('/carlos/mcedt/addedLater'), true);
  assert.equal(mayAskTheMinistry('/carlos/mcedt/%75pload'), true);
});

test('the local addresses, the files of the pages and other pages are not', () => {
  for (const pathname of [...LOCAL, '/mcedt/mailbox/css/mcedt.css', '/billing/CA/ON/ViewBillingONMRI']) {
    assert.equal(mayAskTheMinistry(`/carlos${pathname}`), false, pathname);
  }
});

test('every local address is one of the application', () => {
  const table = path.join(__dirname, '../src/test/resources/mvc/page-routes.tsv');
  const addresses = new Set(fs.readFileSync(table, 'utf8').split('\n').map((row) => row.split('\t')[0]));
  assert.deepEqual(LOCAL.filter((address) => !addresses.has(address)), []);
});
