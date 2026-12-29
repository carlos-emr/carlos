/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// The message page's Reply, Reply All, Forward and Delete buttons submit the page's one
// form to messenger/HandleMessages. That action reads the message from the database, so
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
const ACTION = fs.readFileSync(path.join(ROOT,
  'src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/MsgHandleMessagesController.java'), 'utf8');

// The HandleMessages form, from its opening tag to its closing tag, without JSP comments.
function handleMessagesForm() {
  const source = PAGE.replace(/<%--[\s\S]*?--%>/g, '');
  // The action opens with a scriptlet (the context path), so find the route, then its tag.
  const route = source.indexOf('/messenger/HandleMessages" method="post"');
  assert.ok(route >= 0, 'the page posts to messenger/HandleMessages');
  const start = source.lastIndexOf('<form', route);
  assert.ok(start >= 0 && !source.slice(start, route).includes('>\n'), 'the route is the form tag\'s action');
  const end = source.indexOf('</form>', start);
  assert.ok(end > start, 'the HandleMessages form is closed');
  return source.slice(start, end);
}

test('the message body box is found by id and is not a posted control', () => {
  const form = handleMessagesForm();
  const box = form.match(/<textarea\b[^>]*\bid="msgBody"[^>]*>/);
  assert.ok(box, 'the body box is inside the HandleMessages form');
  assert.doesNotMatch(box[0], /\bname\s*=/, 'the body box has no name, so it is not posted');
  assert.doesNotMatch(form, /\bname\s*=\s*["']Message["']/, 'no control in the form posts Message');
  assert.match(PAGE, /getElementById\("msgBody"\)/, 'the page script reads the box by id');
});

test('HandleMessages reads the quoted body from the database, not from the request', () => {
  assert.doesNotMatch(ACTION, /getParameter\("Message"\)/);
  assert.doesNotMatch(ACTION, /public void setMessage\(/);
  assert.match(ACTION, /messagingManager\.getMessage\(loggedInInfo, requestedMessageId\)/);
});
