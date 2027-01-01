#!/usr/bin/env node
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

/*
 * Exercise the actual jobTypes.jsp script and body with vendored jQuery, jQuery UI and
 * DataTables in Chromium. Only the REST responses and translated fixture labels are supplied
 * here. No CARLOS server, database, credentials or scheduled jobs are used.
 *
 * Run: node scripts/job-types-datatable-browser-check.js
 * Set JOB_TYPES_JSP=/path/to/the/original.jsp for the old-behavior regression check.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { chromium } = require('playwright');

const ROOT = path.join(__dirname, '..');
const JSP = process.env.JOB_TYPES_JSP || path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/admin/jobTypes.jsp');
const LABELS = {
  'admin.jobTypes.addNew': 'Add job type',
  'admin.jobTypes.editorTitle': 'Job type',
};
const ASSETS = new Map([
  ['/jquery.js', 'library/jquery/jquery-3.7.1.min.js'],
  ['/jquery-ui.js', 'library/jquery/jquery-ui-1.14.2.min.js'],
  ['/jquery-ui.css', 'library/jquery/jquery-ui.structure-1.14.2.min.css'],
  ['/datatables.js', 'library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js'],
  ['/js/carlosPage.js', 'js/carlosPage.js'],
  ...['444444', 'ffffff', '777620', 'cc0000', '555555', '777777'].map(color => [
    `/images/ui-icons_${color}_256x240.png`, `library/jquery/images/ui-icons_${color}_256x240.png`,
  ]),
]);

const SCRIPT_LABELS = {
  jobTypesSaveLabel: 'Save',
  jobTypesCancelLabel: 'Cancel',
  jobTypesSaveErrorLabel: 'FAKE save failed',
  jobTypesSaveUnconfirmedLabel: 'FAKE create unconfirmed',
  jobTypesLoadErrorLabel: 'FAKE load failed',
};

function renderExternalizedScript() {
  const src = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/admin/jobTypes.js'), 'utf8');
  const close = src.lastIndexOf('}());');
  assert.ok(close > 0, 'The externalized jobTypes.js wrapper was not found');
  return src.slice(0, close)
    + '    window.getJobTypes = getJobTypes;\n'
    + "    Object.defineProperty(window, 'jobTypeTable', { get: function () { return jobTypeTable; } });\n"
    + src.slice(close);
}

function renderFixture() {
  const jsp = fs.readFileSync(JSP, 'utf8');
  const bodyMatch = jsp.match(/<body\b[^>]*>([\s\S]*?)<\/body>/i);
  assert.ok(bodyMatch, 'The JSP body was not found');
  let body = bodyMatch[1].replace(/<fmt:message\s+key=['"]([^'"]+)['"]\s*\/>/g,
    (_, key) => LABELS[key] || key);
  if (jsp.includes('/js/admin/jobTypes.js')) {
    body = body
      .replaceAll('${carlos:forHtmlAttribute(pageContext.request.contextPath)}', '')
      .replace(/\$\{carlos:forHtmlAttribute\(([^)]+)\)\}/g, (_, key) => SCRIPT_LABELS[key] ?? key);
    assert.ok(!/<%|\$\{/.test(body), 'A server-side expression remains in the fixture body');
    return `<!doctype html><html><head><link rel="stylesheet" href="/jquery-ui.css">
      <script src="/jquery.js" defer></script><script src="/jquery-ui.js" defer></script>
      <script src="/datatables.js" defer></script><script src="/js/carlosPage.js" defer></script>
      <script src="/js/admin/jobTypes.js" defer></script></head><body>${body}</body></html>`;
  }
  const inline = [...jsp.matchAll(/<script>\s*([\s\S]*?)<\/script>/gi)]
    .map(match => match[1]).find(script => script.includes('function getJobTypes()'));
  assert.ok(inline, 'The JSP inline job types script was not found');
  const script = inline
    .replaceAll('${carlos:forJavaScript(jobTypesSaveLabel)}', SCRIPT_LABELS.jobTypesSaveLabel)
    .replaceAll('${carlos:forJavaScript(jobTypesCancelLabel)}', SCRIPT_LABELS.jobTypesCancelLabel)
    .replaceAll('${carlos:forJavaScript(jobTypesSaveErrorLabel)}', SCRIPT_LABELS.jobTypesSaveErrorLabel)
    .replaceAll('${carlos:forJavaScript(jobTypesSaveUnconfirmedLabel)}', SCRIPT_LABELS.jobTypesSaveUnconfirmedLabel)
    .replaceAll('${carlos:forJavaScript(jobTypesLoadErrorLabel)}', SCRIPT_LABELS.jobTypesLoadErrorLabel)
    .replaceAll('${pageContext.request.contextPath}', '')
    .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '');
  assert.ok(!/<%|\$\{/.test(script), 'A server-side expression remains in the fixture script');
  return `<!doctype html><html><head><link rel="stylesheet" href="/jquery-ui.css">
    <script src="/jquery.js"></script><script src="/jquery-ui.js"></script>
    <script src="/datatables.js"></script><script>${script}</script></head><body>${body}</body></html>`;
}

const jobs = () => Array.from({ length: 30 }, (_, index) => ({
  id: index + 1, name: `FAKE job ${String(index + 1).padStart(2, '0')}`,
  description: 'FAKE description', className: 'FAKE.DisabledJob', currentlyValid: false,
  enabled: false, updated: '2026-10-22T12:00:00Z',
}));

async function withFixture(browser, exercise) {
  const state = { rows: jobs(), mode: 'array', saves: [], lists: [], deferLists: false, failLists: false,
    edits: [], deferEdits: false, failEdits: false, alerts: [], expectedAlerts: [], errors: [] };
  const server = http.createServer((request, response) => {
    try {
      const url = new URL(request.url, 'http://fixture');
      if (ASSETS.has(url.pathname)) {
        response.setHeader('Content-Type', url.pathname.endsWith('.css') ? 'text/css'
          : url.pathname.endsWith('.png') ? 'image/png' : 'application/javascript');
        response.end(fs.readFileSync(path.join(ROOT, 'src/main/webapp', ASSETS.get(url.pathname))));
      } else if (url.pathname === '/js/admin/jobTypes.js') {
        response.setHeader('Content-Type', 'application/javascript');
        response.end(renderExternalizedScript());
      } else if (url.pathname === '/') {
        response.setHeader('Content-Type', 'text/html');
        response.end(renderFixture());
      } else if (url.pathname === '/ws/rs/jobs/types/all') {
        response.setHeader('Content-Type', 'application/json');
        if (state.failLists) {
          response.writeHead(503).end('{}');
          return;
        }
        const body = JSON.stringify(state.mode === 'empty' ? {} : {
          types: state.mode === 'single' ? state.rows[0] : state.rows,
        });
        if (state.deferLists) state.lists.push({response, body});
        else response.end(body);
      } else if (/^\/ws\/rs\/jobs\/jobType\/\d+$/.test(url.pathname)) {
        response.setHeader('Content-Type', 'application/json');
        const row = state.rows.find(job => job.id === Number(url.pathname.split('/').pop()));
        assert.ok(row, 'The requested fixture job type must exist');
        if (state.failEdits) response.writeHead(503).end('{}');
        else if (state.deferEdits) state.edits.push({response, body: JSON.stringify({types: [row]})});
        else response.end(JSON.stringify({types: [row]}));
      } else if (url.pathname === '/ws/rs/jobs/saveJobType' && request.method === 'POST') {
        let body = '';
        request.setEncoding('utf8');
        request.on('data', chunk => { body += chunk; });
        request.on('end', () => { state.saves.push({ response, body }); });
      } else if (url.pathname === '/favicon.ico') {
        response.writeHead(204).end();
      } else {
        state.errors.push(`Unexpected fixture request: ${request.method} ${url.pathname}`);
        response.writeHead(404).end();
      }
    } catch (error) {
      state.errors.push(error.message);
      response.writeHead(500).end('FAKE fixture setup error');
    }
  });
  const context = await browser.newContext();
  const page = await context.newPage();
  page.setDefaultTimeout(5000);
  page.on('pageerror', error => { state.errors.push(error.message); });
  page.on('dialog', async dialog => {
    state.alerts.push(dialog.message());
    await dialog.dismiss().catch(() => {}); // The context may be closing after a failed assertion.
  });
  try {
    await new Promise((resolve, reject) => {
      server.once('error', reject);
      server.listen(0, '127.0.0.1', resolve);
    });
    await page.goto(`http://127.0.0.1:${server.address().port}/`); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- this script's own server binds 127.0.0.1 on an OS-assigned port; no user-controlled host or path
    await page.waitForFunction(() => typeof jobTypeTable !== 'undefined'
      && jobTypeTable && jobTypeTable.rows().count() === 30 && jQuery.active === 0);
    await exercise(page, state);
    assert.deepEqual(state.errors, [], 'The actual JSP script should not cause page or request errors');
    assert.deepEqual(state.alerts, state.expectedAlerts, 'Only the requested save-error alert is expected');
  } finally {
    try {
      await context.close();
    } finally {
      await new Promise(resolve => { server.close(resolve); server.closeAllConnections(); });
    }
  }
}

async function waitForRequests(page, requests, count) {
  await page.waitForFunction(() => jQuery.active > 0);
  const deadline = Date.now() + 5000;
  while (requests.length < count && Date.now() < deadline) {
    await new Promise(resolve => setTimeout(resolve, 10));
  }
  assert.equal(requests.length, count, 'Unexpected number of actual fixture requests');
}

async function waitForSave(page, state, count) {
  await waitForRequests(page, state.saves, count);
}

function completeSave(save, status) {
  save.response.writeHead(status, { 'Content-Type': 'application/json' });
  save.response.end('{}');
}

async function openNew(page) {
  await page.getByRole('button', { name: 'Add job type', exact: true }).click();
  await page.locator('#jobTypeName').fill('FAKE new job');
}

const CASES = [
  ['a delayed earlier refresh cannot replace newer table rows', async (page, state) => {
    state.deferLists = true;
    state.rows = [{...jobs()[0], name: 'FAKE older response'}];
    // Distinct URLs let Chromium dispatch both held reads without cache coalescing.
    await page.evaluate(() => { jQuery.ajaxSetup({cache: false}); getJobTypes(); });
    await waitForRequests(page, state.lists, 1);
    state.rows = [{...jobs()[0], name: 'FAKE newer response'}];
    await page.evaluate(() => { getJobTypes(); });
    await waitForRequests(page, state.lists, 2);
    state.lists[1].response.end(state.lists[1].body);
    await page.waitForFunction(() => jQuery.active === 1);
    assert.equal(await page.locator('#jobTypeTable tbody td').first().innerText(), 'FAKE newer response');
    state.lists[0].response.end(state.lists[0].body);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.locator('#jobTypeTable tbody td').first().innerText(), 'FAKE newer response');
    assert.equal(await page.evaluate(() => jobTypeTable.rows().count()), 1);
  }],
  ['refresh preserves page, ordering, search and one DataTable instance', async (page) => {
    const before = await page.evaluate(() => {
      jobTypeTable.page.len(10).order([[0, 'desc']]).search('FAKE').page(1).draw(false);
      return { page: jobTypeTable.page.info().page, order: jobTypeTable.order(), search: jobTypeTable.search() };
    });
    assert.equal(before.page, 1, 'The control should start on page two');
    await page.evaluate(async () => { await getJobTypes(); await getJobTypes(); });
    const after = await page.evaluate(() => ({
      page: jobTypeTable.page.info().page, order: jobTypeTable.order(), search: jobTypeTable.search(),
      instances: jQuery.fn.dataTable.settings.length,
    }));
    assert.equal(after.page, before.page, 'Refreshing rows reset the current page');
    assert.deepEqual(after.order, before.order);
    assert.equal(after.search, before.search);
    assert.equal(after.instances, 1);
  }],
  ['pending Save is disabled and duplicate handler calls send only one POST', async (page, state) => {
    await openNew(page);
    const active = await page.evaluate(() => {
      const dialog = jQuery('#new-jobtype');
      const save = dialog.dialog('option', 'buttons').saveJobType.click;
      save.call(dialog[0]);
      save.call(dialog[0]);
      return jQuery.active;
    });
    assert.equal(active, 1, 'Two rapid save callbacks started duplicate requests');
    await waitForSave(page, state, 1);
    assert.equal(await page.getByRole('button', { name: 'Save', exact: true }).isDisabled(), true);
    assert.equal(await page.locator('#jobTypeForm input, #jobTypeForm textarea')
      .evaluateAll(inputs => inputs.every(input => input.disabled)), true);
    assert.equal(new URLSearchParams(state.saves[0].body).get('jobType.name'), 'FAKE new job');
    assert.equal(new URLSearchParams(state.saves[0].body).get('jobType.id'), '0');
    completeSave(state.saves[0], 200);
    await page.waitForFunction(() => !jQuery('#new-jobtype').dialog('isOpen') && jQuery.active === 0);
    assert.equal(await page.locator('.ui-dialog-buttonpane button').first().isDisabled(), false);
    assert.equal(await page.locator('#jobTypeName').isDisabled(), false);
  }],
  ['failed Save keeps the dialog and inputs; retry succeeds and closes it', async (page, state) => {
    state.expectedAlerts = ['FAKE save failed'];
    await page.getByRole('link', {name: 'FAKE job 01', exact: true}).click();
    await page.waitForFunction(() => jQuery('#jobTypeId').val() === '1' && jQuery.active === 0);
    await page.locator('#jobTypeName').fill('FAKE edited job');
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    await waitForSave(page, state, 1);
    completeSave(state.saves[0], 500);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.evaluate(() => jQuery('#new-jobtype').dialog('isOpen')), true);
    assert.equal(await page.locator('#jobTypeName').inputValue(), 'FAKE edited job');
    assert.deepEqual(state.alerts, ['FAKE save failed']);
    assert.equal(await page.getByRole('button', { name: 'Save', exact: true }).isDisabled(), false);
    assert.equal(await page.locator('#jobTypeName').isDisabled(), false);
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    await waitForSave(page, state, 2);
    assert.equal(new URLSearchParams(state.saves[1].body).get('jobType.name'), 'FAKE edited job');
    assert.equal(new URLSearchParams(state.saves[1].body).get('jobType.id'), '1');
    completeSave(state.saves[1], 200);
    await page.waitForFunction(() => !jQuery('#new-jobtype').dialog('isOpen') && jQuery.active === 0);
  }],
  ['a committed create with a failed response refreshes the list and cannot be submitted again', async (page, state) => {
    state.expectedAlerts = ['FAKE create unconfirmed', 'FAKE create unconfirmed'];
    await openNew(page);
    await page.getByRole('button', {name: 'Save', exact: true}).click();
    await waitForSave(page, state, 1);
    state.rows.push({...jobs()[0], id: 31, name: 'FAKE new job'});
    completeSave(state.saves[0], 500);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.locator('#jobTypeName').inputValue(), 'FAKE new job');
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    assert.equal(await page.evaluate(() => jobTypeTable.rows().count()), 31);
    // The handler also refuses programmatic retries, independent of button state.
    await page.evaluate(() => {
      const dialog = jQuery('#new-jobtype');
      dialog.dialog('option', 'buttons').saveJobType.click.call(dialog[0]);
    });
    assert.equal(state.saves.length, 1);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    await openNew(page);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    await page.evaluate(() => jobTypeTable.search('FAKE new job').draw());
    state.deferEdits = true;
    await page.getByRole('link', {name: 'FAKE new job', exact: true}).click();
    await waitForRequests(page, state.edits, 1);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    await openNew(page);
    await page.locator('#jobTypeName').fill('FAKE reopened create');
    state.edits[0].response.end(state.edits[0].body);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.locator('#jobTypeId').inputValue(), '0');
    assert.equal(await page.locator('#jobTypeName').inputValue(), 'FAKE reopened create');
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    state.deferEdits = false;
    await page.getByRole('link', {name: 'FAKE new job', exact: true}).click();
    await page.waitForFunction(() => jQuery('#jobTypeId').val() === '31' && jQuery.active === 0);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), false);
    await page.getByRole('button', {name: 'Save', exact: true}).click();
    await waitForSave(page, state, 2);
    assert.equal(new URLSearchParams(state.saves[1].body).get('jobType.id'), '31');
    completeSave(state.saves[1], 200);
    await page.waitForFunction(() => !jQuery('#new-jobtype').dialog('isOpen') && jQuery.active === 0);
  }],
  ['a failed editor read leaves Save blocked until another editor is opened', async (page, state) => {
    state.expectedAlerts = ['FAKE load failed'];
    await page.getByRole('link', {name: 'FAKE job 01', exact: true}).click();
    await page.waitForFunction(() => jQuery('#jobTypeId').val() === '1' && jQuery.active === 0);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    state.failEdits = true;
    await page.getByRole('link', {name: 'FAKE job 02', exact: true}).click();
    await page.waitForFunction(() => jQuery.active === 0);
    for (const id of ['jobTypeName', 'jobTypeDescription', 'jobTypeClassName']) {
      assert.equal(await page.locator(`#${id}`).inputValue(), '', 'A failed load must not show another job type');
    }
    assert.equal(await page.locator('#jobTypeId').inputValue(), '0');
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    assert.equal(await page.locator('#jobTypeName').isDisabled(), false);
    assert.equal(state.saves.length, 0);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    await openNew(page);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), false);
  }],
  ['an earlier save completion cannot unlock a newer editor while it loads', async (page, state) => {
    await openNew(page);
    await page.getByRole('button', {name: 'Save', exact: true}).click();
    await waitForSave(page, state, 1);
    await page.getByRole('button', {name: 'Cancel', exact: true}).click();
    state.deferEdits = true;
    await page.getByRole('link', {name: 'FAKE job 01', exact: true}).click();
    await waitForRequests(page, state.edits, 1);
    assert.equal(await page.locator('#jobTypeName').isDisabled(), true);
    completeSave(state.saves[0], 200);
    await page.waitForFunction(() => jQuery.active === 1);
    assert.equal(await page.locator('#jobTypeName').isDisabled(), true);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    state.edits[0].response.end(state.edits[0].body);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.locator('#jobTypeId').inputValue(), '1');
    assert.equal(await page.locator('#jobTypeName').isDisabled(), false);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), false);
  }],
  ['an unconfirmed create stays blocked when its reconciliation read fails', async (page, state) => {
    state.expectedAlerts = ['FAKE create unconfirmed'];
    await openNew(page);
    await page.getByRole('button', {name: 'Save', exact: true}).click();
    await waitForSave(page, state, 1);
    state.failLists = true;
    completeSave(state.saves[0], 500);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.getByRole('button', {name: 'Save', exact: true}).isDisabled(), true);
    assert.equal(state.saves.length, 1);
  }],
  ['request setup failure restores Save and keeps the dialog open', async (page, state) => {
    state.expectedAlerts = ['FAKE save failed'];
    await openNew(page);
    await page.evaluate(() => { jQuery.post = () => { throw new Error('FAKE request setup failure'); }; });
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.evaluate(() => jQuery('#new-jobtype').dialog('isOpen')), true);
    assert.equal(await page.getByRole('button', { name: 'Save', exact: true }).isDisabled(), false);
    assert.deepEqual(state.alerts, ['FAKE save failed']);
    assert.equal(state.saves.length, 0);
  }],
  ['an earlier save response leaves a newly opened editor and its inputs intact', async (page, state) => {
    await openNew(page);
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    await waitForSave(page, state, 1);
    await page.getByRole('button', { name: 'Cancel', exact: true }).click();
    await openNew(page);
    await page.locator('#jobTypeName').fill('FAKE second editor');
    completeSave(state.saves[0], 200);
    await page.waitForFunction(() => jQuery.active === 0);
    assert.equal(await page.evaluate(() => jQuery('#new-jobtype').dialog('isOpen')), true,
      'The previous save must not close a newly opened editor');
    assert.equal(await page.locator('#jobTypeName').inputValue(), 'FAKE second editor');
    assert.equal(await page.getByRole('button', { name: 'Save', exact: true }).isDisabled(), false);
  }],
  ['shrinking results clamp invalid pages while retaining filters, order and text-safe rows', async (page, state) => {
    await page.evaluate(() => jobTypeTable.order([[0, 'desc']]).search('FAKE').page(2).draw(false));
    assert.equal(await page.evaluate(() => jobTypeTable.page.info().page), 2);
    const name = 'FAKE <img src=x onerror="window.__unsafeJobName=true">';
    state.rows = [{ ...state.rows[0], name }];
    state.mode = 'single';
    await page.evaluate(async () => { await getJobTypes(); });
    assert.equal(await page.evaluate(() => jobTypeTable.page.info().page), 0,
      'One matching row should be visible after the previous page becomes invalid');
    assert.equal(await page.locator('#jobTypeTable tbody td').first().innerText(), name);
    assert.equal(await page.locator('#jobTypeTable tbody img').count(), 0);
    state.rows = jobs();
    state.mode = 'array';
    await page.evaluate(async () => { await getJobTypes(); jobTypeTable.page(2).draw(false); });
    assert.equal(await page.evaluate(() => jobTypeTable.page.info().page), 2);
    state.mode = 'empty';
    await page.evaluate(async () => { await getJobTypes(); });
    assert.equal(await page.evaluate(() => jobTypeTable.rows().count()), 0);
    assert.equal(await page.evaluate(() => jobTypeTable.page.info().page), 0);
    assert.equal(await page.evaluate(() => jobTypeTable.search()), 'FAKE');
    assert.deepEqual(await page.evaluate(() => jobTypeTable.order()), [[0, 'desc']]);
    assert.equal(await page.evaluate(() => jQuery.fn.dataTable.settings.length), 1);
  }],
];

async function main() {
  const browser = await chromium.launch({ headless: true,
    ...(process.env.PLAYWRIGHT_BROWSER_PATH ? { executablePath: process.env.PLAYWRIGHT_BROWSER_PATH } : {}) });
  const results = [];
  try {
    for (const [name, exercise] of CASES) {
      try {
        await withFixture(browser, exercise);
        results.push({ name, passed: true });
      } catch (error) {
        results.push({ name, passed: false, error: error.message });
      }
    }
  } finally {
    await browser.close();
  }
  console.log(JSON.stringify({ jsp: JSP, results }, null, 2));
  if (results.some(result => !result.passed)) process.exitCode = 1;
}

if (require.main === module) main().catch(error => { console.error(error); process.exitCode = 1; });
