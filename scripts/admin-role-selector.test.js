#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/providerPrivilege.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/admin/providerPrivilege.js'), 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/admin\/providerPrivilege\.js"/);
assert.match(jsp, /name="roleUserGroup" data-on-change="admin\.providerPrivilege\.roleChanged"/);
for (const role of ['', 'doctor', '0']) {
  test(`role selection updates the provider selector without removed object controls: ${role}`, () => {
    const primary = {value: role};
    const provider = {style: {}};
    const fields = {roleUserGroup: primary, roleUserGroup1: provider};
    const document = {forms: {namedItem(name) {
      assert.equal(name, 'myform2');
      return {elements: {namedItem: name => fields[name]}};
    }}};
    let handler;
    const carlosPage = {
      start() {},
      on(type, map) {
        if (type === 'change') handler = map['admin.providerPrivilege.roleChanged'];
      },
    };
    const context = vm.createContext({document, carlosPage});
    vm.runInContext(script, context);
    assert.equal(typeof handler, 'function');
    handler();
    assert.equal(provider.style.backgroundColor, role ? 'silver' : 'white');
    assert.equal(provider.style.color, role ? 'silver' : 'black');
    primary.value = '';
    handler();
    assert.equal(provider.style.backgroundColor, 'white');
    assert.equal(provider.style.color, 'black');
  });
}
