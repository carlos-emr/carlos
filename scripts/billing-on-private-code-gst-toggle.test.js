/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Ontario private billing code page (billingONEditPrivateCode.jsp), issue #7154 D1.
 *
 * The server keeps a code's stored GST flag whenever the posted gstFlag is blank or unusable, so the
 * page must post "1" when "Add GST" is ticked and "0" when it is unticked, whatever state it started in;
 * otherwise a user could never turn GST off. Runs the page's own setFlag() and checks the markup that
 * gives the hidden field and the checkbox their starting state.
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JSP = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'ON', 'billingONEditPrivateCode.jsp');
const source = fs.readFileSync(JSP, 'utf8');

function pageWith(checked, hiddenValue) {
  const start = source.indexOf('function setFlag() {');
  assert.ok(start >= 0, 'the page defines setFlag');
  const end = source.indexOf('\n            }', start);
  assert.ok(end > start, 'setFlag has a closing brace');
  const elements = {
    gstCheck: { checked },
    gstFlag: { value: hiddenValue },
  };
  const context = { document: { getElementById: (id) => elements[id] } };
  vm.runInNewContext(`${source.slice(start, end + '\n            }'.length)}\nthis.setFlag = setFlag;`, context);
  return { elements, setFlag: context.setFlag };
}

test('ticking the box posts 1 whatever the hidden field held', () => {
  for (const start of ['', '0', '1']) {
    const page = pageWith(true, start);
    page.setFlag();
    assert.equal(page.elements.gstFlag.value, '1', `starting from "${start}"`);
  }
});

test('unticking the box posts 0 whatever the hidden field held', () => {
  for (const start of ['', '0', '1']) {
    const page = pageWith(false, start);
    page.setFlag();
    assert.equal(page.elements.gstFlag.value, '0', `starting from "${start}"`);
  }
});

test('the checkbox calls setFlag on click, so every change reaches the hidden field', () => {
  assert.match(source, /<input type="checkbox" name="gstCheck" id="gstCheck" onclick="setFlag\(\)"/);
});

test('the page renders the stored flag as the hidden value and the checkbox state, never an empty hidden value', () => {
  assert.match(source, /<c:set var="gstChecked" value="\$\{privateCodeModel\.formFields\['gstFlag'\] == '1'\}"\/>/);
  assert.match(source, /<c:if test="\$\{gstChecked\}">checked<\/c:if>/);
  assert.match(source, /<input type="hidden" value='<carlos:encode value="\$\{gstChecked \? '1' : '0'\}" context="htmlAttribute"\/>' id="gstFlag" name="gstFlag"\/>/);
  assert.doesNotMatch(source, /value="" id="gstFlag"/);
});

test('the add path still posts 1 only when ticked: it shares the one checkbox and hidden field', () => {
  // One form serves add and edit; ServiceCodePersister.addCodeByStr stores "1".equals(posted).
  assert.equal(source.match(/name="gstFlag"/g).length, 1);
  const page = pageWith(false, '1');
  page.setFlag();
  assert.equal(page.elements.gstFlag.value, '0');
});
