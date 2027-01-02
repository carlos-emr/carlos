/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// After a send, the compose window shows a problem in an alert and closes. The page below that alert
// can also say that the email's note is not in the chart, which the sender has to read and act on.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const COMPOSE = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/email/emailCompose.jsp');
const COMPOSE_JS = path.join(__dirname, '../src/main/webapp/js/email/emailCompose.js');

/** Runs the page's own handler; `panels` are the ids of the messages the page shows. */
function showError(panels) {
  const source = fs.readFileSync(COMPOSE, 'utf8');
  assert.match(source, /<carlos:script\s+src="\/js\/carlosPage\.js"/);
  assert.match(source, /<carlos:script\s+src="\/js\/email\/emailCompose\.js"/);
  const startMatch = source.match(/<div\b[^>]*\sid="bodyrow"[^>]*\sdata-start="([^"]+)"/);
  assert.ok(startMatch, 'emailCompose.jsp bodyrow must declare data-start');
  const starters = {};
  const alerts = [];
  let closed = false;
  const context = {
    carlosPage: {
      on: () => {},
      start: (name, starter) => { starters[name] = starter; },
    },
    document: {
      addEventListener: () => {},
      getElementById: (id) => {
        if (id === 'isEmailViewOnly') return { value: 'false' };
        if (id === 'isEmailError') return { value: 'true' };
        if (id === 'emailErrorMessage') return { value: 'FAKE eForm not retired.\\nCheck the chart.' };
        return panels.includes(id) ? {} : null;
      },
    },
    alert: (message) => alerts.push(message),
    close: () => { closed = true; },
  };
  context.window = context;
  vm.runInNewContext(fs.readFileSync(COMPOSE_JS, 'utf8'), context, { filename: COMPOSE_JS });
  assert.equal(typeof starters[startMatch[1]], 'function');
  starters[startMatch[1]]({ dataset: { slideUp: 'false' } });
  return { alerts, closed };
}

test('the window stays open when the page also says that the chart note is missing', () => {
  assert.deepEqual(showError(['chartNoteMissingMessage']),
    { alerts: ['FAKE eForm not retired.\nCheck the chart.'], closed: false });
});

test('the window closes after the alert when there is nothing else to read', () => {
  assert.deepEqual(showError([]), { alerts: ['FAKE eForm not retired.\nCheck the chart.'], closed: true });
});
