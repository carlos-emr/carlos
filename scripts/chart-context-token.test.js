/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chartContextFields, forgeChartContext } = require('./lib/chart-context-token');

const NONCE = '0a'.repeat(16);

test('a chart context names its patient, program and window', () => {
  assert.deepEqual(chartContextFields(`3076_0_${NONCE}_${'5'.repeat(64)}`), ['3076', '0', NONCE]);
  assert.deepEqual(chartContextFields(`3076__${NONCE}_${'5'.repeat(64)}`), ['3076', '', NONCE], 'a chart without a program');
});

test('a text of another form names nothing', () => {
  const former = `${Buffer.from('11:0:nonce').toString('base64url')}.${'A'.repeat(43)}`;
  for (const text of ['', undefined, null, former, `0_0_${NONCE}_${'5'.repeat(64)}`, `11_0_${NONCE}`,
    `11_0_${NONCE}_${'5'.repeat(63)}`, `11_0_${NONCE}_${'5'.repeat(64)}\n`]) {
    assert.deepEqual(chartContextFields(text), [], String(text));
  }
});

test('a forged chart context always carries another signature', () => {
  const payload = `3076_10001_${NONCE}`;
  for (const middle of [0x00, 0x11, 0xff]) {
    const mac = Buffer.alloc(32, middle);
    const forged = forgeChartContext(`${payload}_${mac.toString('hex')}`);
    const signature = forged.slice(-64);
    assert.equal(forged.slice(0, -64), `${payload}_`);
    assert.match(signature, /^[0-9a-f]{64}$/);
    assert.equal(Buffer.from(signature, 'hex').equals(mac), false, 'the forged signature is another one');
  }
  assert.throws(() => forgeChartContext('no-signature'), /no signature to forge/);
});

test('only the shared helper takes the token of a chart apart', () => {
  const files = [__dirname, path.join(__dirname, 'lib')].flatMap(folder => fs.readdirSync(folder)
    .filter(name => name.endsWith('.js') && name !== path.basename(__filename)).map(name => path.join(folder, name)));
  const own = files.filter(file => {
    const source = fs.readFileSync(file, 'utf8');
    return /chartContext/.test(source) && /[tT]okens?(?:\[\w+\])?\)?\.(?:split|indexOf|lastIndexOf)\(['\x22][._]['\x22]/.test(source);
  });
  assert.deepEqual(own.map(file => path.basename(file)), []);
});
