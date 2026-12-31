/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';

// The Enter key in a field of a form presses its first button. The windows for a group and for repeats must not book,
// replace, cancel or delete appointments that way: only a button that is pressed does.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGES = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/appointment');

for (const page of ['appointmentgrouprecords.jsp', 'appointmenteditrepeatbooking.jsp']) {
  const source = fs.readFileSync(path.join(PAGES, page), 'utf8');
  const form = source.match(/<form name="groupappt"(?:<%[\s\S]*?%>|"[^"]*"|[^">])*>/)[0];
  const [, handler] = form.match(/onkeydown="([^"]*)"/) ?? [];
  const goesOn = (key, tagName, type) => vm.runInNewContext(`(event => { ${handler} })(event)`,
    { event: { key, target: { tagName, type } } }) !== false;

  test(`${page} does nothing when Enter is pressed in a field`, () => {
    for (const type of ['checkbox', 'radio', 'text']) assert.equal(goesOn('Enter', 'INPUT', type), false, type);
  });

  test(`${page} leaves the other keys, and Enter on a button, a link and a list, to the browser`, () => {
    for (const key of [' ', 'Tab', 'a']) assert.equal(goesOn(key, 'INPUT', 'checkbox'), true, key);
    for (const type of ['submit', 'button']) {
      assert.equal(goesOn('Enter', 'INPUT', type), true, type);
      assert.equal(goesOn('Enter', 'BUTTON', type), true, type);
    }
    assert.equal(goesOn('Enter', 'A', ''), true);
    assert.equal(goesOn('Enter', 'SELECT', 'select-one'), true);
  });
}
