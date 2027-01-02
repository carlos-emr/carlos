/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// js/provider/preferencesSaved.js in a browser: what the window of the Preferences page does after a save.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {after, before, test} = require('node:test');
const {launchTestChromium} = require('./lib/test-chromium');

const SITE = 'http://carlos.example.invalid';
const webapp = (file) => fs.readFileSync(path.join(__dirname, '../src/main/webapp', file), 'utf8');

// The parts of a schedule that the window of the Preferences page calls, and its listener.
const SCHEDULE = `
  window.heard = [];
  window.applyScheduleNavigationPreference = (mode) => heard.push('applied ' + mode);
  window.refresh1 = () => heard.push('drawn again');
  new BroadcastChannel('carlos_schedule_navigation_mode').onmessage = ({data}) => heard.push('told ' + data.mode);`;

const FILES = {
  '/schedule': ['text/html', '<!DOCTYPE html><title>Schedule</title><script src="/schedule.js"></script>'],
  '/other': ['text/html', '<!DOCTYPE html><title>A page without a schedule</title>'],
  '/schedule.js': ['text/javascript', SCHEDULE],
  '/carlosPage.js': ['text/javascript', webapp('js/carlosPage.js')],
  '/preferencesSaved.js': ['text/javascript', webapp('js/provider/preferencesSaved.js')],
};

const saved = (mode) => `<!DOCTYPE html><title>Saved</title><script src="/carlosPage.js" defer></script>
  <script src="/preferencesSaved.js" defer></script>
  <div data-start="provider.preferencesSaved" data-navigation-mode="${mode}"></div>`;

let browser;
before(async () => { browser = await launchTestChromium(); });
after(() => browser?.close());

/** Opens the answer to a save from a page, as the Preferences window does, and waits until it has closed. */
async function save(from, mode) {
  const context = await browser.newContext();
  const problems = [];
  context.on('weberror', (error) => problems.push(String(error.error())));
  await context.route('**/*', (route) => {
    const address = new URL(route.request().url());
    const [contentType, body] = address.pathname === '/saved'
      ? ['text/html', saved(address.searchParams.get('mode'))] : FILES[address.pathname] ?? ['text/plain', ''];
    return route.fulfill({contentType, body, headers: {'Content-Security-Policy': "script-src 'self'; script-src-attr 'none'"}});
  });
  const page = await context.newPage();
  await page.goto(SITE + from);
  const closed = context.waitForEvent('page').then((popup) => popup.isClosed() || popup.waitForEvent('close'));
  await page.evaluate((address) => { window.open(address, 'preferences'); }, `/saved?mode=${mode}`);
  await closed;
  return {context, page, problems};
}

test('the schedule learns how its links open, is drawn again, and the window closes', async () => {
  const {context, page, problems} = await save('/schedule', 'focused');
  await page.waitForFunction(() => window.heard.length === 3);
  assert.deepEqual((await page.evaluate(() => window.heard)).sort(), ['applied focused', 'drawn again', 'told focused']);
  const {mode, source, timestamp} = JSON.parse(await page.evaluate(() => localStorage.getItem('carlos_schedule_navigation_mode')));
  assert.deepEqual([mode, source, typeof timestamp], ['focused', 'provider-preference', 'number']);
  assert.deepEqual(problems, []);
  await context.close();
});

test('a choice of a group only draws the schedule again', async () => {
  const {context, page, problems} = await save('/schedule', '');
  await page.waitForFunction(() => window.heard.length > 0);
  assert.deepEqual(await page.evaluate(() => window.heard), ['drawn again']);
  assert.equal(await page.evaluate(() => localStorage.getItem('carlos_schedule_navigation_mode')), null);
  assert.deepEqual(problems, []);
  await context.close();
});

test('the window closes as well when no schedule has opened it', async () => {
  const {context, problems} = await save('/other', 'tab');
  assert.deepEqual(problems, []);
  await context.close();
});
