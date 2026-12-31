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
const CANCELLED = path.join(path.dirname(COMPOSE), 'emailCancelled.jsp');
const [SEND, CANCEL] = ['${ctx}/email/SendEmail', '${ctx}/email/CancelEmail'];

/**
 * Presses a button of the filled window, which runs the handler of the form that the button submits.
 * Without a sender or a valid recipient the page has switched the form off before.
 */
function press(id, {copy, answer = true, complete = true, senders = 1, recipients = 1}) {
  const source = fs.readFileSync(COMPOSE, 'utf8');
  const functionText = name => {
    const start = source.indexOf(`function ${name}() {`);
    assert.ok(start >= 0, `${name} not found in emailCompose.jsp`);
    return source.slice(start, source.indexOf('\n    }\n', start) + 7);
  };
  const attribute = (tag, name) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1];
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
    emailComposeForm: {elements: controls},
  };
  const seen = {sentTo: null, questions: [], spinning: false};
  const context = vm.createContext({
    bootstrap: {Modal: class { show() {} }},
    document: {getElementById: name => elements[name]},
    validateForm: () => complete,
    ShowSpin: () => { seen.spinning = true; },
    confirm: question => { seen.questions.push(question); return answer; },
    emailComposeUnconfirmedCopyConfirmMsg: 'Send the copy anyway?',
  });
  vm.runInContext(['validateEmailForm', 'disableForm', 'displayErrorOnInvalidEmail'].map(functionText).join('\n'), context);
  vm.runInContext('displayErrorOnInvalidEmail()', context);
  if (controls.find(control => control.id === id).disabled) return seen;
  const handler = attribute(form, 'onsubmit');
  if (!handler || vm.runInContext(`(function () { ${handler} })()`, context)) seen.sentTo = attribute(form, 'action');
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
  const [, script] = page.match(/<script\b[^>]*>([\s\S]*?)<\/script\b[^>]*>/i);
  let closed = false;
  vm.runInNewContext(script, {window: {close() { closed = true; }}});
  assert.equal(closed, true);
});

test('the reply to Cancel offers a working Close button if the window stays open', () => {
  const page = fs.readFileSync(CANCELLED, 'utf8');
  const [, click] = page.match(/<button\b[^>]*type="button"[^>]*onclick="([^"]+)"/);
  let closed = false;
  vm.runInNewContext(click, {window: {close() { closed = true; }}});
  assert.equal(closed, true);
});
