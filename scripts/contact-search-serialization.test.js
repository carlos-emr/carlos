/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/demographic/contact-search.js'), 'utf8');
const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/demographic/contactSearch.jsp'), 'utf8');

test('the contact popup preserves quotes, backslashes and newlines in its JSON handoff', () => {
  assert.ok(jsp.includes('/js/demographic/contact-search.js'), 'contactSearch.jsp must link contact-search.js');
  assert.ok(!/<script(?![^>]*\bsrc=)/i.test(jsp), 'contactSearch.jsp must not contain inline scripts');
  const sampleName = 'FAKE O\'Neil "A&B" \\ contact\nsecond line';
  const handlers = {};
  let starter;
  let received;
  let closed = false;
  let focused = false;
  const opener = { popUpData(json) { received = JSON.parse(json); } };
  const context = {
    JSON,
    carlosPage: {
      start(name, fn) { assert.equal(name, 'contact-search'); starter = fn; },
      on(type, map) { handlers[type] = map; },
      opener() { return opener; },
    },
    window: {
      focus() { focused = true; },
      self: { close() { closed = true; } },
    },
  };
  vm.runInNewContext(script, context, { timeout: 1000 });
  starter({ dataset: { settings: JSON.stringify({ form: 'contactForm', elementId: 'contact_1.contactId', elementName: 'contact_1.contactName' }) } });
  assert.equal(focused, true);
  handlers.click['contact-search.select']({ dataset: { contactId: '42', contactName: sampleName } });
  assert.deepEqual(received, { 'contact_1.contactId': '42', 'contact_1.contactName': sampleName });
  assert.equal(closed, true);
});
