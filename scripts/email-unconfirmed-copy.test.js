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
const CANCEL = '${ctx}/email/emailSendAction?method=cancel';

/** Presses a button of the filled form: the button's own handler runs, then the form's if the button submits it. */
function press(id, {copy, type = 'DIRECT', answer = true, complete = true, senders = 1, recipients = 1}) {
  const source = fs.readFileSync(COMPOSE, 'utf8');
  const functionText = name => {
    const start = source.indexOf(`function ${name}() {`);
    assert.ok(start >= 0, `${name} not found in emailCompose.jsp`);
    return source.slice(start, source.indexOf('\n    }\n', start) + 7);
  };
  const attribute = (tag, name) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1];
  const [button] = source.match(new RegExp(`<button\\b[^>]*\\sid="${id}"[^>]*>`));
  const [form] = source.match(/<form\b[^>]*\sid="emailComposeForm"[^>]*>/);
  const field = source.match(/<input type="hidden" name="unconfirmedEmailCopy" id="unconfirmedEmailCopy"/);
  const fields = source.slice(source.indexOf(form), source.indexOf('</form>', source.indexOf(form)));
  const controls = Array.from(fields.matchAll(/<(?:input|button|select|textarea)\b[^>]*>/g), ([tag]) => ({
    id: attribute(tag, 'id'), name: attribute(tag, 'name'), type: attribute(tag, 'type'),
    disabled: /\sdisabled\b/.test(tag),
  }));
  // A form token can be added after the JSP is rendered.
  controls.push({name: 'FAKE_POST_TOKEN', type: 'hidden', disabled: false});
  const expected = {demographicId: '42', transactionType: type, emailAttachmentKey: 'FAKE-window',
    fdid: type === 'EFORM' ? '17' : '', FAKE_POST_TOKEN: 'FAKE-token'};
  for (const control of controls) {
    if (Object.hasOwn(expected, control.name)) control.value = expected[control.name];
  }
  const seen = {sent: false, questions: [], spinning: false, closed: false, posts: []};
  const elements = {
    unconfirmedEmailCopy: field ? {value: String(copy)} : null,
    transactionType: {value: type},
    totalSenderEmails: {value: String(senders)},
    totalRecipintEmails: {value: String(recipients)},
    totalInvalidRecipintEmails: {value: '0'},
    emailComposeForm: {
      elements: controls,
      getElementsByTagName: () => controls,
      method: attribute(form, 'method'),
      submit() {
        for (const name of ['demographicId', 'transactionType', 'emailAttachmentKey', 'fdid']) {
          assert.ok(fields.includes('name="' + name + '"'), 'compose form missing ' + name);
        }
        // Disabled controls are omitted by a native form submission.
        const submitted = controls.filter(control => !control.disabled);
        for (const [name, value] of Object.entries(expected)) {
          assert.deepEqual(submitted.filter(control => control.name === name).map(control => control.value),
            [value], 'Cancel must include exactly one ' + name);
        }
        seen.posts.push([this.method, this.action]);
      },
    },
  };
  const context = vm.createContext({
    bootstrap: {Modal: class { show() {} }},
    document: {getElementById: name => elements[name]},
    window: {close: () => { seen.closed = true; }},
    validateForm: () => complete,
    ShowSpin: () => { seen.spinning = true; },
    confirm: question => { seen.questions.push(question); return answer; },
    emailComposeUnconfirmedCopyConfirmMsg: 'Send the copy anyway?',
  });
  vm.runInContext(functionText('validateEmailForm') + functionText('cancelEmail'), context);
  const run = handler => vm.runInContext(`(function () { ${handler} })()`, context);
  if (!senders || !recipients) {
    vm.runInContext(functionText('disableForm') + functionText('displayErrorOnInvalidEmail'), context);
    run('displayErrorOnInvalidEmail()');
    const disabled = id => controls.find(control => control.id === id).disabled;
    assert.equal(disabled('btnSend'), true);
    assert.equal(disabled('subjectEmail'), true);
    assert.equal(disabled('btnCancel'), false);
  }
  run(attribute(button, 'onclick') ?? '');
  // A button without a type submits its form too.
  if ((attribute(button, 'type') ?? 'submit') === 'submit') seen.sent = run(attribute(form, 'onsubmit'));
  return seen;
}

/** What pressing Send does. */
function submit(options) {
  const {sent, questions, spinning} = press('btnSend', options);
  return {sent, questions, spinning};
}

test('a copy of an unconfirmed email is sent only after the sender agrees', () => {
  assert.deepEqual(submit({copy: true}), {sent: true, questions: ['Send the copy anyway?'], spinning: true});
  assert.deepEqual(submit({copy: true, answer: false}),
    {sent: false, questions: ['Send the copy anyway?'], spinning: false});
});

test('any other email is sent without the question', () => {
  assert.deepEqual(submit({copy: false}), {sent: true, questions: [], spinning: true});
});

test('an incomplete copy is refused before the question', () => {
  assert.deepEqual(submit({copy: true, complete: false}), {sent: false, questions: [], spinning: false});
});

test('Cancel posts the window key once before the reply closes a copy, without asking to send it', () => {
  const seen = press('btnCancel', {copy: true});
  assert.deepEqual(seen, {sent: false, questions: [], spinning: false, closed: false, posts: [['post', CANCEL]]});

  const page = fs.readFileSync(CANCELLED, 'utf8');
  const [, script] = page.match(/<script\b[^>]*>([\s\S]*?)<\/script\b[^>]*>/i);
  vm.runInNewContext(script, {window: {close() { seen.closed = true; }}});
  assert.equal(seen.closed, true, 'the reply must close the compose window');
});

test('the cancellation reply offers a working Close button if the window stays open', () => {
  const page = fs.readFileSync(CANCELLED, 'utf8');
  const [, click] = page.match(/<button\b[^>]*type="button"[^>]*onclick="([^"]+)"/);
  let closed = false;
  vm.runInNewContext(click, {window: {close() { closed = true; }}});
  assert.equal(closed, true);
});

test('Cancel leaves an email of an eForm by the cancel address only', () => {
  assert.deepEqual(press('btnCancel', {copy: false, type: 'EFORM'}),
    {sent: false, questions: [], spinning: false, closed: false, posts: [['post', CANCEL]]});
});

for (const type of ['DIRECT', 'EFORM']) {
  for (const [missing, senders, recipients] of [['sender', 0, 1], ['valid recipient', 1, 0]]) {
    test(type + ' Cancel still posts the window key once when there is no ' + missing, () => {
      assert.deepEqual(press('btnCancel', {type, senders, recipients, copy: true}),
        {sent: false, questions: [], spinning: false, closed: false, posts: [['post', CANCEL]]});
    });
  }
}
