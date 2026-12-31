#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Static guards for Key Pair Creation (issue #6009), run without a deployment:
 *  - LabKeyPairService.createClientKeys stores nothing until the CARLOS key exists, and the page has
 *    no other way to store a client key;
 *  - the key file the page writes and the parser admin-keygen-create-key-retry relies on agree,
 *    so a change to either cannot leave the browser check reading the wrong section.
 */
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {workflow, parseKeyFile} = require('./admin-keygen-create-key-retry-playwright-checks');

const admin = path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/admin');
const controller = fs.readFileSync(path.join(admin, 'web/LabKeyController.java'), 'utf8');
const service = fs.readFileSync(path.join(admin, 'service/LabKeyPairService.java'), 'utf8');

test('the client key branch asks createClientKeys and never stores the client key first', () => {
  assert.match(controller, /keys\.createClientKeys\(user, form\.name\(\), /);
  const create = service.match(/public ClientKeys createClientKeys\([\s\S]*?\n    \}\n/)[0];
  assert.equal(service.match(/clientKeys\.persist\(/g).length, 1, 'only createClientKeys stores a client key');
  const stored = create.indexOf('clientKeys.persist(');
  for (const refusal of ['NAME_TAKEN', 'CARLOS_KEY_MISSING', 'CARLOS_KEY_UNUSABLE']) {
    const at = create.lastIndexOf(`ClientKeyStatus.${refusal}`);
    assert.ok(at >= 0 && at < stored, `${refusal} is answered before the client key is stored`);
  }
  assert.match(controller, /case CARLOS_KEY_MISSING[\s\S]*?The CARLOS key pair has not been created yet/);
});

test('the oscar branch tolerates a failed creation instead of dereferencing null', () => {
  assert.match(service, /public boolean createCarlosKeys\(LoggedInInfo user\)/, 'the answer is a boolean, which is never null');
  assert.match(controller, /keys\.createCarlosKeys\(user\) \? null : /);
});

test('the key file the page writes is the one the browser check parses', () => {
  const template = controller.match(/return ("-------- Service Name[\s\S]*?);\n/);
  assert.ok(template, 'LabKeyController no longer builds the key file');
  // Readable placeholders in the base64 alphabet (+, / and = included), not key material.
  const clientKey = 'FAKEclientPrivateKey==';
  const carlosKey = 'FAKE+CARLOS/publicKey=';
  const text = vm.runInNewContext(template[1], {name: 'fake-lab.client', clientKey, carlosKey});
  assert.deepEqual(parseKeyFile(text), {service: 'fake-lab.client', clientPrivate: clientKey, carlosPublic: carlosKey});
});

test('the parser joins base64 that a client wrapped over several lines', () => {
  const text = '-------- Service Name --------\nsvc\n------------------------------\n'
    + '----- Client Private Key -----\nAAAA\nBBBB\n------------------------------\n'
    + '------ Oscar Public Key ------\nCCCC\r\nDD==\n------------------------------';
  assert.deepEqual(parseKeyFile(text), {service: 'svc', clientPrivate: 'AAAABBBB', carlosPublic: 'CCCCDD=='});
});

for (const outcome of ['duplicate', 'interrupted', 'http-error']) {
  test(`cleanup leaves a concurrently created CARLOS key after a ${outcome} request`, async () => {
    const statements = [];
    let cleanup;
    const page = {
      url: () => 'https://127.0.0.1/carlos/admin/ViewKeygenCreateKey',
      locator: selector => ({
        fill: async () => {}, selectOption: async () => {},
        innerText: async () => selector === '#fail' ? 'Failed: Key pair has already been created' : 'Key Pair Creation',
        allTextContents: async () => [],
      }),
      getByRole: () => ({click: async () => {}}),
      waitForResponse: async () => {
        if (outcome === 'interrupted') throw new Error('synthetic interrupted request');
        return {status: () => outcome === 'http-error' ? 500 : 200};
      },
      waitForLoadState: async () => {},
    };
    const s = {
      marker: 'FAKE-PWconcurrent', config: {baseUrl: 'https://127.0.0.1/carlos'},
      context: {newPage: async () => page},
      sql: {
        execute: (query, params) => statements.push({query, params}),
        value: query => {
          if (query.includes('COUNT(*) FROM publicKeys')) return '0';
          if (query.includes('COUNT(*) FROM oscarKeys')) return '1';
          throw new Error('An unsuccessful creation must never capture a public key');
        },
      },
      cleanup: callback => {cleanup = callback;},
      step: async (name, callback) => {
        if (name === "the page creates the CARLOS key pair under the service name 'oscar'") await callback();
      },
    };
    await assert.rejects(workflow(s), outcome === 'interrupted' ? /synthetic interrupted/ : outcome === 'http-error' ? /HTTP 500/ : /already been created/);
    assert.throws(cleanup, /cannot show it created/);
    assert.deepEqual(statements, [{query: 'DELETE FROM publicKeys WHERE service = ?', params: ['FAKE-PWconcurrent.lab']}]);
  });
}
