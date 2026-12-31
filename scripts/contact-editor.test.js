/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/demographic/addEditContact.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/demographic/contact-editor.js'), 'utf8');
assert.ok(jsp.includes('/js/demographic/contact-editor.js'));
function setup(locale, includeLastName = true) {
  const properties = fs.readFileSync(path.join(__dirname, `../src/main/resources/oscarResources_${locale}.properties`), 'utf8');
  const message = key => {
    const line = properties.split('\n').find(line => line.startsWith(key + '='));
    assert.ok(line, `Missing ${locale} message ${key}`);
    return line.slice(key.length + 1).replace(/\\u([\da-f]{4})/gi, (_, value) => String.fromCharCode(parseInt(value, 16)));
  };
  const variables = {};
  for (const [, key, variable] of jsp.matchAll(/<fmt:message key="([^"]+)" var="([^"]+)"\s*\/>/g)) variables[variable] = message(key);
  const source = script;
  for (const field of ['contactLastNameRequired', 'contactFirstNameRequired']) {
    assert.ok(jsp.includes('${carlos:forHtmlAttribute(' + field + ')}'));
  }
  const events = [];
  const last = { value: 'Contact', focus() { events.push('focus'); }, select() { events.push('select'); } };
  const first = { value: 'Synthetic' };
  const elements = { firstName: first };
  if (includeLastName) elements.lastName = last;
  const context = vm.createContext({ document: { currentScript: { dataset: variables }, forms: [{ elements }] }, focus() {}, alert: value => events.push(value) });
  vm.runInContext(source, context);
  return { context, events, last, first, message };
}

for (const locale of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
  test(`contact editor parses translated quotes, focuses the real field and preserves validation text (${locale})`, () => {
    const s = setup(locale);
    assert.equal(s.context.onSave(), true);
    s.context.setfocus();
    assert.deepEqual(s.events.splice(0), ['focus', 'select']);
    assert.equal(s.context.checkAllFields(), true);
    s.last.value = '';
    assert.equal(s.context.checkAllFields(), false);
    assert.deepEqual(s.events.splice(0), [s.message('demographic.contactForm.msgLastNameRequired')]);
    s.last.value = 'Contact';
    s.first.value = '';
    assert.equal(s.context.checkAllFields(), false);
    assert.deepEqual(s.events, [s.message('demographic.contactForm.msgFirstNameRequired')]);
  });
}

test('contact editor sends no person without a last and a first name', () => {
  for (const field of ['last', 'first']) {
    const s = setup('en');
    s[field].value = '  ';
    assert.equal(s.context.onSave(), false);
    assert.equal(s.events.length, 1);
  }
});

test('contact editor keeps the form when a name is missing, and leaves the professional editor to submit itself', () => {
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/demographic/record-actions.js'), 'utf8');
  for (const [answer, stopped] of [[false, true], [true, false], [undefined, false]]) {
    let click;
    const save = { addEventListener(name, listener) { if (name === 'click') click = listener; } };
    const document = {
      body: {},
      querySelectorAll: selector => selector === '[data-record-click="on-save"]' ? [save] : [],
      getElementById: () => null,
    };
    vm.runInNewContext(source, { window: { addEventListener() {} }, document, onSave: () => answer });
    let prevented = false;
    click.call(save, { preventDefault() { prevented = true; } });
    assert.equal(prevented, stopped);
  }
});

test('contact focus tolerates an unavailable last-name control', () => {
  const s = setup('en', false);
  assert.doesNotThrow(() => s.context.setfocus());
  assert.deepEqual(s.events, []);
});

test('contact save waits for load and only closes after refreshing an accessible opener', () => {
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/demographic/record-actions.js'), 'utf8');
  const result = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/demographic/close.jsp'), 'utf8');
  assert.match(result, /data-record-load="contact-saved"/);
  assert.match(result, /include file="record-policy.jspf"/);
  for (const state of ['open', 'missing', 'closed', 'cross-origin']) {
    const events = [];
    const notice = {hidden: true};
    const body = {};
    const document = {
      body,
      querySelectorAll: selector => selector === '[data-record-load="contact-saved"]' ? [body] : [],
      getElementById: id => id === 'contactRefreshUnavailable' ? notice : null,
    };
    let onLoad;
    const window = {
      addEventListener(name, callback) { assert.equal(name, 'load'); onLoad = callback; },
      close() { events.push('close'); },
      opener: state === 'missing' ? null : {
        closed: state === 'closed',
        get location() {
          if (state === 'cross-origin') throw new DOMException('blocked', 'SecurityError');
          return {reload() { events.push('reload'); }};
        },
      },
    };
    vm.runInNewContext(source, {window, document});
    assert.deepEqual(events, []);
    onLoad();
    assert.deepEqual(events, state === 'open' ? ['reload', 'close'] : []);
    assert.equal(notice.hidden, state === 'open');
  }
});
