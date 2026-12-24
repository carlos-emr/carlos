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

/** Presses a button of the filled form: the button's own handler runs, then the form's if the button submits it. */
function press(id, {copy, type = 'DIRECT', answer = true, complete = true}) {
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
  const seen = {sent: false, questions: [], spinning: false, closed: false, cancelled: false};
  const elements = {
    unconfirmedEmailCopy: field ? {value: String(copy)} : null,
    transactionType: {value: type},
    emailComposeForm: {submit() { seen.cancelled = this.action.endsWith('/email/emailSendAction?method=cancel'); }},
  };
  const context = vm.createContext({
    document: {getElementById: name => elements[name]},
    window: {close: () => { seen.closed = true; }},
    validateForm: () => complete,
    ShowSpin: () => { seen.spinning = true; },
    confirm: question => { seen.questions.push(question); return answer; },
    emailComposeUnconfirmedCopyConfirmMsg: 'Send the copy anyway?',
  });
  vm.runInContext(functionText('validateEmailForm') + functionText('cancelEmail'), context);
  const run = handler => vm.runInContext(`(function () { ${handler} })()`, context);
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

test('Cancel closes a copy without asking whether to send it', () => {
  const {sent, questions, spinning, closed} = press('btnCancel', {copy: true});
  assert.deepEqual({sent, questions, spinning, closed}, {sent: false, questions: [], spinning: false, closed: true});
});

test('Cancel leaves an email of an eForm by the cancel address only', () => {
  assert.deepEqual(press('btnCancel', {copy: false, type: 'EFORM'}),
    {sent: false, questions: [], spinning: false, closed: false, cancelled: true});
});
