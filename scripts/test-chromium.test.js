/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// The CI job runs these files before it downloads Playwright's Chromium: a test that asks for that
// browser alone fails there, however green it is on a developer's machine.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const { launchOptions } = require('./lib/test-chromium');

const OWN = '/playwright/chrome';
const CHROME = '/usr/bin/google-chrome';
const has = (...files) => (file) => files.includes(file);

test("uses Playwright's own browser when it is installed", () => {
  assert.deepEqual(launchOptions(OWN, {}, has(OWN, CHROME)), {});
});

test('uses the installed Google Chrome before that browser is downloaded', () => {
  assert.deepEqual(launchOptions(OWN, {}, has(CHROME)), { executablePath: CHROME });
});

test('uses the browser that the environment names', () => {
  assert.deepEqual(launchOptions(OWN, { CHROME_BIN: '/opt/chrome' }, has(OWN, CHROME)), { executablePath: '/opt/chrome' });
  assert.deepEqual(launchOptions(OWN, { CHROMIUM: '/opt/chromium' }, has()), { executablePath: '/opt/chromium' });
});

test("leaves the error message to Playwright when there is no browser", () => {
  assert.deepEqual(launchOptions(OWN, {}, has()), {});
});

test('every test file starts its browser through the helper', () => {
  const direct = fs.readdirSync(__dirname).filter((file) => file.endsWith('.test.js') && file !== path.basename(__filename))
    .filter((file) => /await\s[^\n]*chromium\.launch\(/.test(fs.readFileSync(path.join(__dirname, file), 'utf8')));
  assert.deepEqual(direct, []);
});
