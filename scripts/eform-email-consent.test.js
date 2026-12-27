/* SPDX-License-Identifier: AGPL-3.0-or-later. Copyright (c) 2026 CARLOS Contributors */
'use strict';
// What the Email button of the eForm toolbar does with the patient's recorded email consent: it
// starts the email for explicit consent, asks first for implied or unknown consent, and stops for a
// patient who refused email, because the server does not send that email.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js'), 'utf8');
const start = source.indexOf('function remoteEmail() {');
const code = source.slice(start, source.indexOf('/**\n * Triggers the eForm print function', start));
assert.ok(start > 0 && code.length > 0, 'remoteEmail slice must exist');

function press(status, { answer = null, toolbarMessage } = {}) {
  const events = [];
  const fields = {
    hasValidRecipient: { value: 'true' },
    emailConsentStatus: { value: status },
    emailConsentName: { value: 'FAKE consent' },
    eform_floating_toolbar: toolbarMessage === undefined ? null
      : { getAttribute: (name) => (name === 'data-email-refused' ? toolbarMessage : null) },
  };
  const context = vm.createContext({
    document: { getElementById: (id) => fields[id] || null },
    editorStillLoading: () => false,
    alert: (text) => events.push(['alert', text]),
    prompt: (text) => { events.push(['prompt', text]); return answer; },
    clearWorkflowFlags: () => events.push(['clear']),
    setHiddenFormInput: (...args) => events.push(['flag', ...args]),
    remoteSave: () => events.push(['save']),
  });
  vm.runInContext(code, context);
  context.remoteEmail();
  return events;
}
const kinds = (events) => events.map((event) => event[0]);

test('a refusal stops the email without a question and saves nothing', () => {
  const events = press('Explicit Opt-Out', { answer: 'Yes', toolbarMessage: 'FAKE localized refusal' });
  assert.deepEqual(events, [['alert', 'FAKE localized refusal']]);
});

test('the refusal is told in English when the toolbar markup did not load', () => {
  const [[kind, text], ...rest] = press('Explicit Opt-Out', { answer: 'Yes' });
  assert.equal(kind, 'alert');
  assert.match(text, /refused email/);
  assert.deepEqual(rest, []);
});

for (const status of ['Implied Opt-In', 'Unknown']) {
  test(`${status} asks first`, () => {
    assert.deepEqual(kinds(press(status, { answer: 'No' })), ['prompt']);
    assert.deepEqual(kinds(press(status, { answer: 'Yes' })), ['prompt', 'clear', 'flag', 'save']);
  });
}

test('explicit consent starts the email at once', () => {
  assert.deepEqual(kinds(press('Explicit Opt-In')), ['clear', 'flag', 'save']);
});
