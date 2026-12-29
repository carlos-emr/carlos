/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
/**
 * The browser for *.test.js files that need a real page.
 *
 * The CI job runs every *.test.js file before it downloads Playwright's own Chromium for the
 * browser checks that follow. Its runner image has Google Chrome, so that one is used until then.
 * CHROME_PATH, CHROME_BIN, CARLOS_SMOKE_CHROMIUM or the native form driver's CHROMIUM can name another browser.
 */
const fs = require('node:fs');

const INSTALLED_CHROME = '/usr/bin/google-chrome';

/** What to hand to chromium.launch(): nothing when Playwright's own browser is there. */
function launchOptions(ownBrowser, env = process.env, exists = fs.existsSync) {
  const named = env.CHROME_PATH || env.CHROME_BIN || env.CARLOS_SMOKE_CHROMIUM || env.CHROMIUM;
  if (named) return { executablePath: named };
  // With neither browser, Playwright's own message says how to install one.
  return !exists(ownBrowser) && exists(INSTALLED_CHROME) ? { executablePath: INSTALLED_CHROME } : {};
}

function launchTestChromium() {
  const { chromium } = require('playwright');
  return chromium.launch(launchOptions(chromium.executablePath()));
}

module.exports = { launchOptions, launchTestChromium };
