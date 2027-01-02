#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/keygen/keyManager.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/admin/keyManager.js'), 'utf8');
for (const contextPath of ['', '/carlos', '/clinic/carlos']) {
  test(`key manager handlers keep the application context ${contextPath || '(root)'}`, () => {
    const rendered = jsp.replaceAll('${carlos:forHtmlAttribute(pageContext.request.contextPath)}', contextPath);
    const getUrl = rendered.match(/data-get-url="([^"]+)"/)[1];
    const updateUrl = rendered.match(/data-update-url="([^"]+)"/)[1];
    const createUrl = rendered.match(/value="Create New Key" data-on-click="admin\.openCreateKey"\s+data-url="([^"]+)"/)[1];
    const values = {
      keyManagerTable: {dataset: {getUrl, updateUrl}},
      selectKeyList: {value: 'owned-service'},
      selectProfessionalSpecialistList: {value: '42'},
    };
    let submitted;
    let confirmation;
    const clickHandlers = {};
    const document = {getElementById: id => values[id]};
    let saved = true;
    const context = vm.createContext({
      document,
      carlosPage: {
        start() {},
        on(type, handlers) {
          if (type === 'click') Object.assign(clickHandlers, handlers);
        },
      },
      getSelectListValue: select => select.value,
      alert: text => { confirmation = text; },
      jQuery: {post(url, params, done) {
        submitted = {url, params};
        if (saved) done();
        return {fail(failed) { if (!saved) failed(); }};
      }},
    });
    vm.runInContext(js, context);
    clickHandlers['admin.updateMatchingSpecialist']();
    assert.equal(submitted.url, `${contextPath}/admin/ViewKeygenUpdateMatchingProfessionalSpecialist`);
    assert.equal(submitted.params.serviceName, 'owned-service');
    assert.equal(submitted.params.professionalSpecialistId, '42');
    assert.equal(confirmation, 'Changes saved.');
    saved = false;
    clickHandlers['admin.updateMatchingSpecialist']();
    assert.equal(confirmation, 'The change was not saved.');
    clickHandlers['admin.openCreateKey']({dataset: {url: createUrl}});
    assert.equal(document.location, `${contextPath}/admin/ViewKeygenCreateKey`);
  });
}
