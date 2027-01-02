/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
'use strict';
// The patient may already have an email whose delivery was not confirmed, so the compose window asks
// before it sends a copy of such an email. Every other email goes out without this question.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const COMPOSE = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/email/emailCompose.jsp');
const COMPOSE_JS = path.join(__dirname, '../src/main/webapp/js/email/emailCompose.js');
const CANCELLED = path.join(path.dirname(COMPOSE), 'emailCancelled.jsp');
const CARLOS_PAGE_JS = path.join(__dirname, '../src/main/webapp/js/carlosPage.js');
const [SEND, CANCEL] = ['${ctx}/email/SendEmail', '${ctx}/email/CancelEmail'];

function classList() {
  const names = new Set();
  return {
    add: name => names.add(name),
    remove: name => names.delete(name),
    toggle: (name, force) => (force === undefined
      ? (names.has(name) ? (names.delete(name), false) : (names.add(name), true))
      : (force ? (names.add(name), true) : (names.delete(name), false))),
  };
}

function errorEl() {
  return {
    textContent: '',
    parentNode: {firstElementChild: {classList: classList()}},
    scrollIntoView: () => {},
  };
}

/**
 * Presses a button of the filled window, which runs the handler of the form that the button submits.
 * Without a sender or a valid recipient the page has switched the form off before.
 */
function press(id, {copy, answer = true, complete = true, senders = 1, recipients = 1}) {
  const source = fs.readFileSync(COMPOSE, 'utf8');
  assert.match(source, /<carlos:script\s+src="\/js\/carlosPage\.js"/);
  assert.match(source, /<carlos:script\s+src="\/js\/email\/emailCompose\.js"/);
  const attribute = (tag, name) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1];
  const [root] = source.match(/<div\b[^>]*\sid="bodyrow"[^>]*>/);
  assert.equal(attribute(root, 'data-start'), 'email.compose');
  assert.equal(attribute(root, 'data-msg-unconfirmed-copy-confirm'), '${carlos:forHtmlAttribute(emailComposeUnconfirmedCopyConfirm)}');
  const [button] = source.match(new RegExp(`<button\\b[^>]*\\sid="${id}"[^>]*>`));
  assert.equal(attribute(button, 'type'), 'submit');
  const formId = attribute(button, 'form') ?? 'emailComposeForm';
  const [form] = source.match(new RegExp(`<form\\b[^>]*\\sid="${formId}"[^>]*>`));
  assert.equal(attribute(form, 'method'), 'post');

  const composeForm = source.slice(source.search(/<form\b[^>]*\sid="emailComposeForm"/));
  const controls = Array.from(composeForm.slice(0, composeForm.indexOf('</form>'))
    .matchAll(/<(?:input|button|select|textarea)\b[^>]*>/g), ([tag]) => ({
    id: attribute(tag, 'id'), name: attribute(tag, 'name'), type: attribute(tag, 'type'),
    disabled: /\sdisabled\b/.test(tag),
  }));
  const elements = {
    unconfirmedEmailCopy: {value: String(copy)}, totalSenderEmails: {value: String(senders)},
    totalRecipintEmails: {value: String(recipients)}, totalInvalidRecipintEmails: {value: '0'},
    emailComposeForm: {elements: controls, querySelectorAll: () => [], submit: () => {}},
    isEmailViewOnly: {value: 'false'}, isEmailError: {value: 'false'}, isEmailSuccessful: {value: ''},
    emailRejectedForLength: {value: 'false'}, emailPatientChartOption: {value: 'addFullNote'},
    encryptionSwitch: {checked: false}, encryptAttachmentSwitch: {checked: false},
    isEncryption: {textContent: '', classList: classList()}, encryptionOptions: {classList: classList()},
    isEmailEncrypted: {value: 'false'}, encryptionDisabledWarning: {classList: classList()},
    subjectEmail: {name: 'subjectEmail', id: 'subjectEmail', value: complete ? 'FAKE subject' : ''},
    bodyEmail: {name: 'bodyEmail', id: 'bodyEmail', value: complete ? 'FAKE body' : ''},
    subjectError: errorEl(), bodyError: errorEl(),
    addFullNoteOption: {checked: true}, internalCommentContainer: {classList: classList()},
    internalComment: {name: 'internalComment', id: 'internalComment', value: ''},
    internalCommentError: errorEl(),
  };
  const actions = {submit: {}, click: {}, change: {}};
  const starters = {};
  const seen = {sentTo: null, questions: [], spinning: false};
  const context = {
    bootstrap: {Modal: class { show() {} }},
    carlosPage: {
      on: (type, handlers) => Object.assign(actions[type], handlers),
      start: (name, starter) => { starters[name] = starter; },
    },
    document: {
      getElementById: name => elements[name] ?? null,
      getElementsByClassName: () => [],
      querySelectorAll: () => [],
      addEventListener: () => {},
    },
    Element: class {},
    TextEncoder,
    ShowSpin: () => { seen.spinning = true; },
    confirm: question => { seen.questions.push(question); return answer; },
    setTimeout: () => 0,
  };
  context.window = context;
  vm.createContext(context);
  vm.runInContext(fs.readFileSync(COMPOSE_JS, 'utf8'), context, {filename: COMPOSE_JS});
  starters['email.compose']({
    dataset: {
      slideUp: 'false', chartNoteMissing: 'false', autoSend: 'false',
      msgUnconfirmedCopyConfirm: 'Send the copy anyway?',
    },
  });
  if (controls.find(control => control.id === id).disabled) return seen;
  const submitAction = attribute(form, 'data-on-submit');
  let prevented = false;
  if (submitAction) {
    actions.submit[submitAction](form, {preventDefault() { prevented = true; }});
  }
  if (!prevented) seen.sentTo = attribute(form, 'action');
  return seen;
}

test('a copy of an unconfirmed email is sent only after the sender agrees', () => {
  assert.deepEqual(press('btnSend', {copy: true}),
    {sentTo: SEND, questions: ['Send the copy anyway?'], spinning: true});
  assert.deepEqual(press('btnSend', {copy: true, answer: false}),
    {sentTo: null, questions: ['Send the copy anyway?'], spinning: false});
});

test('any other email is sent without the question', () => {
  assert.deepEqual(press('btnSend', {copy: false}), {sentTo: SEND, questions: [], spinning: true});
});

test('an incomplete copy is refused before the question', () => {
  assert.deepEqual(press('btnSend', {copy: true, complete: false}), {sentTo: null, questions: [], spinning: false});
});

test('Cancel gives up a copy without asking whether to send it, filled in or not', () => {
  assert.deepEqual(press('btnCancel', {copy: true, complete: false}), {sentTo: CANCEL, questions: [], spinning: false});
});

for (const [missing, senders, recipients] of [['sender', 0, 1], ['valid recipient', 1, 0]]) {
  test(`only Cancel works when there is no ${missing}`, () => {
    assert.equal(press('btnSend', {copy: false, senders, recipients}).sentTo, null);
    assert.equal(press('btnCancel', {copy: false, senders, recipients}).sentTo, CANCEL);
  });
}

test('Cancel posts the key of the window and its eForm, each once and never switched off', () => {
  const source = fs.readFileSync(COMPOSE, 'utf8');
  const [form] = source.match(/<form\b[^>]*\sid="cancelEmailForm"[\s\S]*?<\/form>/);
  const fields = Array.from(form.matchAll(/<input\b[^>]*>/g), ([tag]) => tag);
  assert.deepEqual(fields.map(tag => tag.match(/\sname="([^"]*)"/)[1]), ['emailAttachmentKey', 'fdid']);
  assert.ok(fields.every(tag => /\stype="hidden"/.test(tag) && !/\sdisabled\b/.test(tag)));
});

test('the reply to Cancel closes the window', () => {
  const page = fs.readFileSync(CANCELLED, 'utf8');
  assert.match(page, /<carlos:script\s+src="\/js\/carlosPage\.js"/);
  const startMatch = page.match(/<body\b[^>]*\sdata-start="([^"]+)"/);
  assert.ok(startMatch, 'emailCancelled.jsp body must declare data-start');
  const listeners = {};
  let focused = false;
  let closed = false;
  class FakeElement {
    hasAttribute(name) { return name === 'data-start'; }
  }
  const body = Object.assign(new FakeElement(), {dataset: {start: startMatch[1]}});
  const context = {
    Element: FakeElement,
    document: {
      readyState: 'loading',
      addEventListener: (type, fn) => { listeners[type] = fn; },
      querySelectorAll: selector => (selector === '[data-start]' ? [body] : []),
    },
    performance: {getEntriesByType: () => []},
    console,
    setTimeout: () => 0,
    focus() { focused = true; },
    close() { closed = true; },
  };
  context.window = context;
  vm.runInNewContext(fs.readFileSync(CARLOS_PAGE_JS, 'utf8'), context, {filename: CARLOS_PAGE_JS});
  assert.equal(typeof listeners.DOMContentLoaded, 'function');
  listeners.DOMContentLoaded();
  assert.equal(focused, true);
  assert.equal(closed, true);
});

test('the reply to Cancel offers a working Close button if the window stays open', () => {
  const page = fs.readFileSync(CANCELLED, 'utf8');
  assert.match(page, /<carlos:script\s+src="\/js\/carlosPage\.js"/);
  const buttonMatch = page.match(/<button\b[^>]*type="button"[^>]*data-on-click="([^"]+)"/);
  assert.ok(buttonMatch, 'emailCancelled.jsp must offer a Close button with data-on-click');
  const listeners = {};
  let closed = false;
  class FakeElement {}
  const button = Object.assign(new FakeElement(), {
    hasAttribute: name => name === 'data-on-click',
    getAttribute: name => (name === 'data-on-click' ? buttonMatch[1] : null),
  });
  const context = {
    Element: FakeElement,
    document: {
      readyState: 'complete',
      addEventListener: (type, fn) => { listeners[type] = fn; },
      querySelectorAll: () => [],
    },
    performance: {getEntriesByType: () => []},
    console,
    close() { closed = true; },
  };
  context.window = context;
  vm.runInNewContext(fs.readFileSync(CARLOS_PAGE_JS, 'utf8'), context, {filename: CARLOS_PAGE_JS});
  assert.equal(typeof listeners.click, 'function');
  listeners.click({type: 'click', cancelBubble: false, composedPath: () => [button]});
  assert.equal(closed, true);
});
