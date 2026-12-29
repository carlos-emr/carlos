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

/** Runs the page's own handler; `panels` are the ids of the messages the page shows. */
function showError(panels) {
  const source = fs.readFileSync(COMPOSE, 'utf8');
  const start = source.indexOf('function showErrorAndClose() {');
  assert.ok(start >= 0, 'showErrorAndClose not found in emailCompose.jsp');
  const alerts = [];
  let closed = false;
  const context = {
    document: {
      getElementById: (id) => {
        if (id === 'emailErrorMessage') return { value: 'FAKE eForm not retired.\\nCheck the chart.' };
        return panels.includes(id) ? {} : null;
      },
    },
    alert: (message) => alerts.push(message),
    window: { close: () => { closed = true; } },
  };
  vm.runInNewContext(`${source.slice(start, source.indexOf('\n    }\n', start) + 7)}showErrorAndClose();`, context);
  return { alerts, closed };
}

test('the window stays open when the page also says that the chart note is missing', () => {
  assert.deepEqual(showError(['chartNoteMissingMessage']),
    { alerts: ['FAKE eForm not retired.\nCheck the chart.'], closed: false });
});

test('the window closes after the alert when there is nothing else to read', () => {
  assert.deepEqual(showError([]), { alerts: ['FAKE eForm not retired.\nCheck the chart.'], closed: true });
});
