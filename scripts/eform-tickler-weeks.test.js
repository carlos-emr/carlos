/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Forms built in the visual editor with "Include Set Tickler" before the weeks box had a name show
// a number the clinician can change, but the browser never sends a box without a name. The page
// script every eForm loads must send it, or the tickler comes after another number of weeks than
// the form says.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const web = path.join(__dirname, '../src/main/webapp');
const toolbar = fs.readFileSync(path.join(web, 'eform/eformFloatingToolbar/eform_floating_toolbar.js'), 'utf8');
const jquery = fs.readFileSync(path.join(web, 'library/jquery/jquery-3.7.1.min.js'), 'utf8');
let browser;

before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/** Opens a form as the eForm pages do, and returns the tickler fields a save would send. */
async function sent(ticklerFields, typedWeeks) {
  const page = await browser.newPage();
  try {
    await page.route('**/*', (route) => route.request().isNavigationRequest()
      ? route.fulfill({ contentType: 'text/html', body: `<!DOCTYPE html><html><head>
          <script>${jquery}</script><script>${toolbar}</script></head><body>
          <form id="inputForm" method="POST" action="/carlos/eform/addEForm">
            <input type="hidden" id="context" value="/carlos"><input type="hidden" id="fid" value="1">
            <input id="subject" name="subject">${ticklerFields}</form></body></html>` })
      : route.fulfill({ contentType: 'text/html', body: '' }));
    await page.goto('http://carlos.invalid/eform');
    if (typedWeeks) await page.fill('#tickler_weeks', typedWeeks);
    return await page.evaluate(() => [...new FormData(document.forms[0])]
      .filter(([name]) => name.startsWith('tickler')).map((entry) => entry.join('=')));
  } finally {
    await page.close();
  }
}

const VISUAL = '<input type="hidden" id="tickler_send_to" name="tickler_send_to" value="900001">'
  + '<input type="hidden" id="tickler_patient_id" name="tickler_patient_id" value="123">';

test('sends the weeks the clinician chose on a visual eForm whose box has no name', async () => {
  const fields = await sent(`<input type="number" id="tickler_weeks" value="5">${VISUAL}`, '3');
  assert.deepEqual(fields, ['tickler_weeks=3', 'tickler_send_to=900001', 'tickler_patient_id=123']);
});

test('sends the weeks a saved form shows when it is sent again', async () => {
  // AddEFormController keeps the chosen number in the stored form, also in a box that has no name.
  const fields = await sent(`<input type="number" id="tickler_weeks" value="3">${VISUAL}`);
  assert.deepEqual(fields, ['tickler_weeks=3', 'tickler_send_to=900001', 'tickler_patient_id=123']);
});

test('sends the weeks once when the box has its name', async () => {
  const fields = await sent(`<input type="number" id="tickler_weeks" name="tickler_weeks" value="5">${VISUAL}`);
  assert.deepEqual(fields, ['tickler_weeks=5', 'tickler_send_to=900001', 'tickler_patient_id=123']);
});

test('leaves the forms of the other generator alone, which send their own tickler request', async () => {
  const fields = await sent('<input type="hidden" id="tickler_weeks" value="6">'
    + '<input type="hidden" id="tickler_send_to" value="900001"><input type="hidden" id="tickler_patient_id" value="123">');
  assert.deepEqual(fields, []);
});
