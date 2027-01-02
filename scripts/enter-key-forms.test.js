/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';

// The Enter key in a field of a form presses its first button. These windows must not book, replace, cancel or delete
// appointments that way, nor write the empty form over a stored code or template: only a button that is pressed does.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGES = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp');

const FORMS = {
  'appointment/appointmentgrouprecords.jsp': 'groupappt',
  'appointment/appointmenteditrepeatbooking.jsp': 'groupappt',
  'schedule/scheduletemplatecodesetting.jsp': 'addtemplatecode',
  'schedule/scheduleedittemplate.jsp': 'addtemplatecode',
  'admin/providertemplate.jsp': 'template',
};

const EXTERNAL_KEY = {
  'appointment/appointmentgrouprecords.jsp': {
    file: '../src/main/webapp/js/appointment/appointmentgrouprecords.js',
    action: 'appointmentGroup.blockEnter',
  },
  'appointment/appointmenteditrepeatbooking.jsp': {
    file: '../src/main/webapp/js/appointment/appointmenteditrepeatbooking.js',
    action: 'appointmentRepeat.blockEnter',
  },
  'schedule/scheduletemplatecodesetting.jsp': {
    file: '../src/main/webapp/js/schedule/scheduletemplatecodesetting.js',
    action: 'schedule.blockEnter',
  },
  'schedule/scheduleedittemplate.jsp': {
    file: '../src/main/webapp/js/schedule/scheduleedittemplate.js',
    action: 'schedule.blockEnter',
  },
  'admin/providertemplate.jsp': {
    file: '../src/main/webapp/js/admin/providertemplate.js',
    action: 'admin.providertemplate.blockEnter',
  },
};

for (const [page, name] of Object.entries(FORMS)) {
  const source = fs.readFileSync(path.join(PAGES, page), 'utf8');
  const form = source.match(new RegExp(`<form name="${name}"(?:<%[\\s\\S]*?%>|"[^"]*"|[^">])*>`))[0];
  let goesOn;
  if (EXTERNAL_KEY[page]) {
    const { file, action } = EXTERNAL_KEY[page];
    assert.match(form, new RegExp(`data-on-keydown="${action.replaceAll('.', '\\.')}"`));
    const js = fs.readFileSync(path.join(__dirname, file), 'utf8');
    let handler;
    vm.runInNewContext(js, {
      carlosPage: {
        start() {},
        on(type, map) {
          if (type === 'keydown') handler = map[action];
        },
      },
      window: {},
      document: {},
    });
    assert.equal(typeof handler, 'function');
    goesOn = (key, tagName, type) => {
      let prevented = false;
      handler(null, { key, target: { tagName, type }, preventDefault() { prevented = true; } });
      return !prevented;
    };
  } else {
    const [, handler] = form.match(/onkeydown="([^"]*)"/) ?? [];
    goesOn = (key, tagName, type) => vm.runInNewContext(`(event => { ${handler} })(event)`,
      { event: { key, target: { tagName, type } } }) !== false;
  }

  test(`${page} does nothing when Enter is pressed in a field`, () => {
    for (const type of ['checkbox', 'radio', 'text']) assert.equal(goesOn('Enter', 'INPUT', type), false, type);
  });

  test(`${page} leaves the other keys, and Enter on a button, in a link, a list and a text area, to the browser`, () => {
    for (const key of [' ', 'Tab', 'a']) assert.equal(goesOn(key, 'INPUT', 'checkbox'), true, key);
    for (const type of ['submit', 'button', 'image', 'reset', 'file', 'color']) {
      assert.equal(goesOn('Enter', 'INPUT', type), true, type);
    }
    assert.equal(goesOn('Enter', 'BUTTON', 'submit'), true);
    assert.equal(goesOn('Enter', 'A', ''), true);
    assert.equal(goesOn('Enter', 'SELECT', 'select-one'), true);
    assert.equal(goesOn('Enter', 'TEXTAREA', 'textarea'), true);
  });
}
