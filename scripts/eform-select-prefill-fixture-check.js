#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/*
 * A real browser reads the markup an eForm select prefill produces (CARLOS #6284).
 *
 * scripts/fixtures/eform/select-prefill-cases.json holds, for each case, the select as the template has it,
 * the database output, the markup the server edit produces (EFormSelectApPrefillUnitTest asserts that
 * exactly), and the value a browser submits for it. This check loads each edited markup into Chromium and
 * asserts the select submits that value, so the server's HTML parser and the browser agree on which option
 * is shown, and that every option keeps the value and text it had before the edit. For each read (a page,
 * and what its select named a submits with the page's first form, which is the form an eForm save posts) it
 * asserts the value Chromium submits: EFormSelectApPrefillUnitTest asserts that a database tag naming the
 * field binds that same value. No CARLOS server or login is needed; everything is FAKE.
 *
 * Not part of the live-stack Playwright suite (no scripts/playwright-suite.json entry).
 * Run: NODE_PATH=$(npm root -g) node scripts/eform-select-prefill-fixture-check.js
 */
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const { chromium } = require('playwright');
const { getLaunchOptions } = require('./lib/playwright-harness');

const fixtures = fs.readFileSync(path.join(__dirname, 'fixtures/eform/select-prefill-cases.json'));
// CI fingerprints this runner as evidence. Bind the shared case data to the same evidence.
assert.equal(createHash('sha256').update(fixtures).digest('hex'),
  '1387aa01070657f54052313201a589f31621985f18ef0408d00373a7b517f7f1', 'the reviewed select prefill cases changed');
const { cases, reads } = JSON.parse(fixtures);

(async () => {
  const chromePath = process.env.CHROME_PATH || process.env.CHROME_BIN || process.env.CARLOS_SMOKE_CHROMIUM;
  const browser = await chromium.launch(getLaunchOptions(chromePath));
  try {
    const page = await browser.newPage();
    for (const testCase of cases) {
      await page.setContent(`<!doctype html><html><body><form id="f">${testCase.before}</form></body></html>`); // nosemgrep: javascript.playwright.security.audit.playwright-setcontent-injection.playwright-setcontent-injection -- the markup is this repository's own FAKE fixture, loaded into a local headless page with no server or network
      // The value and text of every option of the select named a, as the page shows them.
      const before = await page.evaluate(() => Array.from(document.querySelectorAll('select[name="a"] option')).map(option => [option.value, option.text]));
      await page.setContent(`<!doctype html><html><body><form id="f">${testCase.after}</form></body></html>`); // nosemgrep: javascript.playwright.security.audit.playwright-setcontent-injection.playwright-setcontent-injection -- the markup is this repository's own FAKE fixture, loaded into a local headless page with no server or network
      const submitted = await page.evaluate(() => new FormData(document.getElementById('f')).get('a'));
      assert.equal(submitted, testCase.submitted, testCase.name);
      if (testCase.displayed !== undefined) {
        assert.equal(await page.locator('select[name="a"] option:checked').innerText(), testCase.displayed, testCase.name);
      }
      assert.deepEqual(await page.evaluate(() => Array.from(document.querySelectorAll('select[name="a"] option')).map(option => [option.value, option.text])), before, `${testCase.name}: the edit changes no option's value or text`);
      console.log(`ok - ${testCase.name}: submits ${JSON.stringify(submitted)}`);
    }
    console.log(`${cases.length} cases agree with Chromium`);
    for (const read of reads) {
      await page.setContent(`<!doctype html><html><body>${read.form}</body></html>`); // nosemgrep: javascript.playwright.security.audit.playwright-setcontent-injection.playwright-setcontent-injection -- the markup is this repository's own FAKE fixture, loaded into a local headless page with no server or network
      const submitted = await page.evaluate(() => new FormData(document.forms[0]).get('a'));
      assert.equal(submitted, read.submitted, read.name);
      console.log(`ok - ${read.name}: submits ${JSON.stringify(submitted)}`);
    }
    console.log(`${reads.length} reads agree with Chromium`);
  } finally {
    await browser.close();
  }
})().catch(error => {
  console.error(error);
  process.exit(1);
});
