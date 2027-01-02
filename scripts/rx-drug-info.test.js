/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

for (const [label, scriptPath] of [
  ['StaticScript2.jsp', '../src/main/webapp/js/staticScript.js'],
  ['ViewScript2.jsp', '../src/main/webapp/js/rx/viewScript.js'],
  ['WriteScript.jsp', '../src/main/webapp/js/rx/writeScript.js'],
]) {
  const script = fs.readFileSync(path.join(__dirname, scriptPath), 'utf8');
  const source = script.match(/function showDrugInfo\([^]*?\n    \}/)?.[0];
  assert.ok(source, `${label} (${scriptPath}) has no Info handler`);

  for (const din of ['02230711', null, undefined, '', 'null', '0']) {
    test(`${label} keeps Info on host and preserves the name with DIN ${String(din)}`, () => {
      const calls = [];
      const context = vm.createContext({
        ctx: '/carlos',
        settings: { drugInfoUrl: '/carlos/rx/drugInfo' },
        window: { open: (...args) => calls.push(args) },
      });
      vm.runInContext(source, context);
      const name = 'Synthetic & ingredient / 20mg # + "quoted"';
      context.showDrugInfo(name, din);
      assert.equal(calls.length, 1);
      const target = new URL(calls[0][0], 'https://clinic.example/carlos/');
      assert.equal(target.origin, 'https://clinic.example');
      assert.equal(target.pathname, '/carlos/rx/drugInfo');
      assert.equal(target.searchParams.get('GN'), name);
      assert.equal(target.searchParams.get('DIN'), din === '02230711' ? din : null);
      assert.equal(target.hash, '');
    });
  }
}
