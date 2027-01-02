/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// The message page's Reply, Reply All, Forward and Delete buttons submit the page's one
// form, each to its own address. MessageController reads the message from the database, so
// the read-only body box must not be a named control: posted back, ordinary message text
// (a pasted link carrying "&", a line ending "day 3 post op") is refused by the packaged
// firewall before the controller runs, and the clinician cannot reply to the message at all.
// scripts/waf/check-clinical-policy.py pins that refusal on the real engine. The page's own script finds the
// box by id. The browser check messenger-demographic-link pins the rendered request.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const ROOT = path.join(__dirname, '..');
const PAGE = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/messenger/ViewMessage.jsp'), 'utf8');
const VIEW_JS = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/messenger/viewMessage.js'), 'utf8');
const PACKAGE = path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil');
const CONTROLLER = fs.readFileSync(path.join(PACKAGE, 'MessageController.java'), 'utf8');
const CONTROLLERS = CONTROLLER + fs.readFileSync(path.join(PACKAGE, 'MessageListController.java'), 'utf8');

// The form of the message, from its opening tag to its closing tag, without JSP comments.
function messageForm() {
  const source = PAGE.replace(/<%--[\s\S]*?--%>/g, '');
  // The action opens with an expression (the context path), so find the route, then its tag.
  const route = source.indexOf('/messenger/ReplyToSender" method="post"');
  assert.ok(route >= 0, 'the page posts to messenger/ReplyToSender');
  const start = source.lastIndexOf('<form', route);
  assert.ok(start >= 0 && !source.slice(start, route).includes('>\n'), 'the route is the form tag\'s action');
  const end = source.indexOf('</form>', start);
  assert.ok(end > start, 'the form is closed');
  return source.slice(start, end);
}

test('the message body box is found by id and is not a posted control', () => {
  const form = messageForm();
  const box = form.match(/<textarea\b[^>]*\bid="msgBody"[^>]*>/);
  assert.ok(box, 'the body box is inside the form');
  assert.doesNotMatch(box[0], /\bname\s*=/, 'the body box has no name, so it is not posted');
  assert.doesNotMatch(form, /\bname\s*=\s*["']Message["']/, 'no control in the form posts Message');
  assert.match(PAGE, /<carlos:script\s+src="\/js\/messenger\/viewMessage\.js"/, 'the page loads viewMessage.js');
  assert.match(VIEW_JS, /getElementById\(['"]msgBody['"]\)/, 'the page script reads the box by id');
});

test('every button sends the form to its own address', () => {
  const addresses = [...messageForm().matchAll(/<button type="submit"[^>]*?formaction="\$\{pageContext\.request\.contextPath\}\/messenger\/(\w+)"/g)]
    .map(match => match[1]);
  assert.deepEqual(addresses, ['ReplyToSender', 'ReplyToAll', 'ForwardMessage', 'DeleteMessage']);
  for (const address of addresses) {
    assert.ok(CONTROLLERS.includes(`Mapping("/messenger/${address}")`), `${address} has a handler`);
  }
});

test('the quoted body is read from the database, not from the request', () => {
  const params = [...CONTROLLER.matchAll(/getParameter\(([^)]+)\)/g)].map(match => match[1].trim());
  assert.deepEqual(params, ['"searchString"', '"orderby"', 'MessengerScheduleNavService.PARAM'],
    'only GET mailbox navigation parameters are read via getParameter');
  const answerStart = CONTROLLER.indexOf('@GetOrPostMapping("/messenger/ReplyToSender")');
  assert.ok(answerStart >= 0, 'reply/forward handlers exist');
  assert.doesNotMatch(CONTROLLER.slice(answerStart), /getParameter\(/);
  assert.match(CONTROLLER, /message\.getMessage\(\)/);
  const form = fs.readFileSync(path.join(PACKAGE, 'MessageAnswerForm.java'), 'utf8');
  assert.match(form, /record MessageAnswerForm\(Integer messageNo, String chartPatientNo, String demographic_no,\s+String attachmentKey\)/);
});
