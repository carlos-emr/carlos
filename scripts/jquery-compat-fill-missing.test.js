/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * jquery-compat.js only ever adds what the loaded jQuery lacks.
 *
 * Both eForm renderers load it directly after jQuery, so it runs on every eForm, not only the
 * OSCAR 19 forms it was restored for. That is safe because each polyfill is guarded: a form
 * written for jQuery 3 finds every member jQuery 3 has exactly as jQuery defined it. This test
 * reads every member the shipped file assigns, gives a stand-in jQuery its own copy of each, and
 * checks that loading the file replaces none of them. A future polyfill that overwrote a member
 * instead of filling a gap would fail here.
 *
 * $.ajax is the one deliberate wrapper (it adds the jQuery 1.x jqXHR callbacks to each request);
 * jquery-compat-jqxhr-callbacks.test.js covers it.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const compatPath = path.join(__dirname, '../src/main/webapp/library/jquery/jquery-compat.js');
const source = fs.readFileSync(compatPath, 'utf8');

/** Every `$.name = ...` and `$.fn.name = ...` the shipped file contains, except $.ajax. */
function assignedMembers() {
  const statics = new Set();
  const prototypes = new Set();
  for (const match of source.matchAll(/\$\.(fn\.)?([A-Za-z_$][\w$]*)\s*=(?!=)/g)) {
    (match[1] ? prototypes : statics).add(match[2]);
  }
  statics.delete('ajax');
  return { statics: [...statics].sort(), prototypes: [...prototypes].sort() };
}

function loadCompat($) {
  const sandbox = { navigator: { userAgent: 'node' }, console: { warn() {} }, jQuery: $ };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox, { filename: compatPath });
}

test('every member the loaded jQuery already has is left exactly as jQuery defined it', () => {
  const { statics, prototypes } = assignedMembers();
  // Guards against a vacuous pass if the file's assignment style ever changes.
  assert.ok(statics.includes('browser') && statics.includes('trim'), 'static polyfills found');
  assert.ok(prototypes.includes('live') && prototypes.includes('size'), 'prototype polyfills found');

  const own = {};
  const ownFn = {};
  const $ = { fn: { addBack() {}, on() {}, off() {} }, each() {} };
  for (const name of statics) $[name] = own[name] = { jqueryOwn: name };
  for (const name of prototypes) $.fn[name] = ownFn[name] = function jqueryOwn() {};

  loadCompat($);

  for (const name of statics) assert.equal($[name], own[name], '$.' + name + ' was replaced');
  for (const name of prototypes) assert.equal($.fn[name], ownFn[name], '$.fn.' + name + ' was replaced');
});
