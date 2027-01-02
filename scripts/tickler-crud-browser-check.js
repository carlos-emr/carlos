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
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {chromium} = require('playwright');
const {getLaunchOptions} = require('./lib/playwright-harness');

const source = fs.readFileSync(path.join(__dirname, 'tickler-crud-playwright-checks.js'), 'utf8');
function section(text, start, end) {
  const from = text.indexOf(start);
  const to = text.indexOf(end, from);
  assert(from >= 0 && to > from, `Missing tickler function ${start}`);
  return text.slice(from, to);
}
const helpers = {assert, URL};
vm.runInNewContext(
  section(source, 'async function waitForTicklerDraw(', 'async function setTicklerListStatus(')
  + section(source, 'async function searchTicklerList(', 'async function openDemoTicklerList(')
  + '\nthis.ready = waitForTicklerListReady; this.probe = probeTicklerSearch; this.refresh = refreshTicklerListAfter;',
  helpers);

async function checkAddFormFocus(browser) {
  const web = path.join(__dirname, '../src/main/webapp');
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/tickler/ticklerAdd.jsp'), 'utf8');
  assert.ok(/<carlos:script src="\/share\/javascript\/tickler-validation\.js"/.test(jsp),
    'Missing tickler-validation.js include');
  assert.ok(/<carlos:script src="\/share\/javascript\/tickler-calendar\.js"/.test(jsp),
    'Missing tickler-calendar.js include');
  assert.ok(/<carlos:script src="\/js\/carlosPage\.js"/.test(jsp), 'Missing carlosPage.js include');
  assert.ok(/<carlos:script src="\/js\/tickler\/ticklerAdd\.js"/.test(jsp), 'Missing ticklerAdd.js include');
  assert.ok(/data-start="tickler\.add"/.test(jsp), 'Missing tickler.add startup marker');
  const assets = new Map([
    ['/share/javascript/tickler-validation.js', path.join(web, 'share/javascript/tickler-validation.js')],
    ['/share/javascript/tickler-calendar.js', path.join(web, 'share/javascript/tickler-calendar.js')],
    ['/js/carlosPage.js', path.join(web, 'js/carlosPage.js')],
    ['/js/tickler/ticklerAdd.js', path.join(web, 'js/tickler/ticklerAdd.js')],
  ]);
  const settingsAttr = JSON.stringify({
    addUrl: '/tickler/DbTicklerAdd',
    writeAndAddUrl: '/tickler/DbTicklerWriteAndAdd',
    broadcastDemoNo: '0',
    multisitesEnabled: false,
    hasSavedPreference: false,
    showPreferenceOption: false,
    taskTo: '',
    taskToNameBinValue: '',
    sites: [],
    messages: {quickPickTooltip: 'Quick pick'},
  }).replace(/&/g, '&amp;').replace(/'/g, '&#39;');
  const html = `<!doctype html><html><head><script>
    window.focusRequests = 0;
    const focusWindow = window.focus.bind(window);
    window.focus = () => { window.focusRequests++; focusWindow(); };
    </script>
    <script src="/share/javascript/tickler-validation.js" defer></script>
    <script src="/share/javascript/tickler-calendar.js" defer></script>
    <script src="/js/carlosPage.js" defer></script>
    <script src="/js/tickler/ticklerAdd.js" defer></script>
    </head><body><div data-start="tickler.add" data-settings='${settingsAttr}'>
    <form name="ADDAPPT"><input name="keyword" value="patient"><input name="taskTo" disabled></form>
    <form name="serviceform"><textarea id="ticklerMessage" name="ticklerMessage">reminder</textarea>
      <select name="task_assigned_to"><option></option><option value="1">One</option></select>
      <input name="xml_appointment_date"><div id="quickPickDateOptions"></div></form>
    <img src="/slow-image" alt=""></div></body></html>`;

  for (const [edit, focus, keyword, reminder] of [
    [null, 'keyword', 'X', 'reminder'],
    ['ticklerMessage', 'ticklerMessage', 'patient', 'rXinder'],
    ['keyword', 'keyword', 'pXient', 'reminder'],
  ]) {
    const page = await browser.newPage();
    let releaseAssets;
    const pendingAssets = new Promise(resolve => { releaseAssets = resolve; });
    try {
      const errors = [];
      page.on('pageerror', error => errors.push(error.message));
      await page.route('http://tickler-focus.test/**', async route => {
        const pathname = new URL(route.request().url()).pathname;
        if (pathname === '/') {
          return route.fulfill({contentType: 'text/html', body: html});
        }
        if (pathname === '/js/tickler/ticklerAdd.js') {
          await pendingAssets;
          return route.fulfill({contentType: 'text/javascript', body: fs.readFileSync(assets.get(pathname))});
        }
        if (assets.has(pathname)) {
          return route.fulfill({contentType: 'text/javascript', body: fs.readFileSync(assets.get(pathname))});
        }
        await pendingAssets;
        return route.fulfill({contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg"/>'});
      });
      // Holding ticklerAdd.js and the image lets a clinician begin editing before startup runs.
      await page.goto('http://tickler-focus.test/', {waitUntil: 'commit'});
      await page.locator('[name="keyword"]').waitFor({state: 'visible'});
      if (edit) {
        const input = page.locator(`[name="${edit}"]`);
        await input.focus();
        await input.evaluate(element => element.setSelectionRange(1, 3));
      }
      releaseAssets();
      await page.waitForLoadState('load');
      assert.equal(await page.evaluate(() => window.focusRequests), edit ? 0 : 1);
      assert.equal(await page.evaluate(() => document.activeElement.name), focus);
      await page.keyboard.insertText('X');
      assert.equal(await page.locator('[name="keyword"]').inputValue(), keyword);
      assert.equal(await page.locator('#ticklerMessage').inputValue(), reminder);
      assert.deepEqual(errors, []);
      assert(await page.locator('#quickPickDateOptions button').count() > 0);
      await page.locator('[name="task_assigned_to"]').selectOption('1');
      assert.equal(await page.locator('[name="taskTo"]').inputValue(), '1');
      assert.deepEqual(errors, []);
    } finally {
      releaseAssets();
      await page.close();
    }
  }
  console.log('PASS tickler add initial focus, early reminder edits, and patient search selection');
}

(async () => {
  const chromePath = process.env.CHROME_BIN || process.env.CHROME_PATH || process.env.CARLOS_SMOKE_CHROMIUM;
  const browser = await chromium.launch(getLaunchOptions(chromePath));
  let releaseReset = () => {};
  try {
    await checkAddFormFocus(browser);
    const page = await browser.newPage();
    const failures = [], errors = [], searches = [];
    page.on('requestfailed', request => failures.push(request.failure()?.errorText));
    page.on('pageerror', error => errors.push(error.message));
    page.on('console', message => { if (message.type() === 'error') errors.push(message.text()); });
    let resetStarted;
    const resetReceived = new Promise(resolve => { resetStarted = resolve; });
    const resetGate = new Promise(resolve => { releaseReset = resolve; });
    let holdReset = false;
    let rowMessage = 'owned tickler';
    await page.route('http://tickler.test/**', async route => {
      const url = new URL(route.request().url());
      if (url.pathname === '/') {
        // Chromium refuses unload listeners (on a share of page loads from 146, on all of them
        // from 155) and logs a console error for each one (#6346). Refuse them here as well, so a
        // fixture that registers one fails on every Chromium rather than on some page loads.
        await route.fulfill({contentType: 'text/html', headers: {'Permissions-Policy': 'unload=()'},
          body: '<!doctype html>'
          + '<button id="save">Save edit</button><table id="ticklerResults">'
          + '<thead><tr><th>Message</th></tr></thead><tbody></tbody></table>'});
        return;
      }
      if (url.pathname === '/favicon.ico') {
        await route.fulfill({status: 204, body: ''});
        return;
      }
      assert.equal(url.pathname, '/tickler/ListTicklers');
      const needle = url.searchParams.get('search[value]') || '';
      searches.push(needle);
      if (holdReset && needle === '') {
        holdReset = false;
        resetStarted();
        await resetGate;
      }
      const rows = !needle || rowMessage.includes(needle) ? [{message: rowMessage}] : [];
      await route.fulfill({contentType: 'application/json', body: JSON.stringify({
        draw: Number(url.searchParams.get('draw')), recordsTotal: 1, recordsFiltered: rows.length, data: rows,
      })});
    });
    await page.goto('http://tickler.test/');
    const library = path.join(__dirname, '../src/main/webapp/library');
    await page.addScriptTag({path: path.join(library, 'jquery/jquery-3.7.1.min.js')});
    await page.addScriptTag({path: path.join(library, 'DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js')});
    const refreshListener = await page.evaluateHandle(() => {
      const table = window.jQuery('#ticklerResults').DataTable({
        serverSide: true, processing: true, ajax: '/tickler/ListTicklers', columns: [{data: 'message'}],
      });
      const listener = new BroadcastChannel('tickler-fixture');
      listener.onmessage = () => table.ajax.reload(null, false);
      document.getElementById('save').addEventListener('click', () => {
        const sender = new BroadcastChannel('tickler-fixture');
        sender.postMessage({action: 'refresh'});
        sender.close();
      });
      return listener;
    });
    await helpers.ready(page);
    holdReset = true;
    let settled = false;
    const probe = helpers.probe(page, 'owned tickler').then(result => { settled = true; return result; });
    // An error before the reset must still be reported by the outer await.
    probe.catch(() => {});
    await Promise.race([resetReceived, probe.then(() => { throw new Error('Probe returned before reset started'); })]);
    assert.equal(settled, false, 'Search must remain pending while its reset response is held');
    releaseReset();
    assert.equal(await probe, true);
    assert.deepEqual(searches, ['', 'owned tickler', ''], 'Native input must issue exactly one request per search/reset');

    assert.equal(await helpers.probe(page, 'missing tickler'), false);
    assert.deepEqual(searches, ['', 'owned tickler', '', 'missing tickler', '']);
    const beforeRefresh = searches.length;
    rowMessage = 'edited tickler';
    await helpers.refresh(page, () => page.locator('#save').click());
    assert.equal(searches.length, beforeRefresh + 1, 'An edit must refresh the list exactly once');
    assert.equal(await page.locator('#ticklerResults tbody').innerText(), 'edited tickler');
    // Explicit teardown replaces the refused unload cleanup; the checks below still see its errors.
    await refreshListener.evaluate(listener => listener.close());
    await refreshListener.dispose();
    assert.deepEqual(failures, []);
    assert.deepEqual(errors, []);
    console.log('PASS tickler CRUD synchronization: native DataTables searches, held reset, and broadcast refresh');
  } finally {
    releaseReset();
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
