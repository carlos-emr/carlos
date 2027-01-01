/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Runs the script of Assign Role/Rights to Object (providerPrivilege.jsp) with the shipped DataTables
// library over rows named as the page names them, and reads the form that Add posts.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const web = path.join(__dirname, '../src/main/webapp');
const source = fs.readFileSync(path.join(web, 'WEB-INF/jsp/admin/providerPrivilege.jsp'), 'utf8');
assert.match(source, /<carlos:script src="\/js\/carlosPage\.js"/);
assert.match(source, /<carlos:script src="\/js\/admin\/providerPrivilege\.js"/);
assert.match(source, /data-start="admin\.providerPrivilege"/);
const assets = {
  '/jquery.js': 'library/jquery/jquery-3.7.1.min.js',
  '/datatables.js': 'library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js',
  '/carlosPage.js': 'js/carlosPage.js',
  '/providerPrivilege.js': 'js/admin/providerPrivilege.js',
};
const objects = Array.from({ length: 20 }, (_, i) => `_fake.object${String(i + 1).padStart(2, '0')}`);
const row = (name) => `<tr><td></td><td><input type="checkbox" name="object$${name}"> ${name}</td>
  <td>${['r', 'w', 'x'].map((right) => `<input type="checkbox" name="privilege$${name}$${right}">`).join('')}</td>
  <td><select name="priority$${name}"><option value="">-</option><option value="5">5</option><option value="0" selected>0</option></select></td>
  <td><input type="submit" value="Add" class="add-privilege"></td></tr>`;
const markup = `<!DOCTYPE html><html><head><script src="/jquery.js"></script><script src="/datatables.js"></script>
  <script src="/carlosPage.js" defer></script><script src="/providerPrivilege.js" defer></script></head>
  <body data-start="admin.providerPrivilege">
  <form name="myform2" action="/carlos/admin/ProviderPrivilegeAdd" method="POST">
  <select name="roleUserGroup" data-on-change="admin.providerPrivilege.roleChanged"><option value="">-</option><option value="FAKE role">FAKE role</option></select>
  <select name="roleUserGroup1"><option value="">-</option></select>
  <table id="addtbl" data-all-label="All" data-language-url="/carlos/library/DataTables/i18n/en-GB.json"><thead><tr><th>Role</th><th>Object</th><th>Privilege</th><th>Priority</th><th>Action</th></tr></thead>
  <tbody>${objects.map(row).join('')}</tbody></table>
  <input type="text" name="object$Name1" value=""></form></body></html>`;

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/** Opens the page, runs the steps, presses the visible first Add and returns what was posted. */
async function postedAfter(steps) {
  const context = await browser.newContext();
  try {
    let posted;
    await context.route('**/*', (route) => {
      const { pathname } = new URL(route.request().url());
      if (assets[pathname]) {
        return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(web, assets[pathname]), 'utf8') });
      }
      if (pathname.endsWith('.json')) return route.fulfill({ contentType: 'application/json', body: '{}' });
      if (route.request().method() === 'POST') {
        posted = new URLSearchParams(route.request().postData());
        return route.fulfill({ contentType: 'text/html', body: '<p id="saved">saved</p>' });
      }
      return route.fulfill({ contentType: 'text/html', body: pathname === '/page' ? markup : '' });
    });
    const page = await context.newPage();
    await page.goto('http://carlos.invalid/page');
    await page.locator('#addtbl_paginate').waitFor();
    await page.locator('select[name="roleUserGroup"]').selectOption('FAKE role');
    await steps(page);
    await page.locator('#addtbl input.add-privilege').first().click();
    await page.locator('#saved').waitFor();
    return posted;
  } finally {
    await context.close();
  }
}

const tablePage = (page, number) => page.locator('#addtbl_paginate').getByText(String(number), { exact: true }).click();
const control = (page, name) => page.locator(`[name="${name}"]`);
const granted = (posted) => [...posted.keys()].filter((name) => /^(object|privilege)\$_/.test(name)).sort();

test('posts the rights ticked on every page of the table, each once', async () => {
  const posted = await postedAfter(async (page) => {
    await control(page, 'object$_fake.object02').check();
    await control(page, 'privilege$_fake.object02$r').check();
    await control(page, 'privilege$_fake.object02$w').check();
    await control(page, 'priority$_fake.object02').selectOption('5');
    await tablePage(page, 2);
    await control(page, 'object$_fake.object10').check();
    await control(page, 'privilege$_fake.object10$x').check();
    await tablePage(page, 3);
    await control(page, 'object$_fake.object20').check();
    await control(page, 'privilege$_fake.object20$r').check();
  });

  assert.deepEqual(granted(posted), ['object$_fake.object02', 'object$_fake.object10', 'object$_fake.object20',
    'privilege$_fake.object02$r', 'privilege$_fake.object02$w', 'privilege$_fake.object10$x', 'privilege$_fake.object20$r']);
  assert.deepEqual(['02', '10', '20'].map((n) => posted.getAll(`priority$_fake.object${n}`)), [['5'], ['0'], ['0']]);
  assert.equal(posted.get('roleUserGroup'), 'FAKE role');
});

test('posts a right that the search box hides, and none that was unticked again', async () => {
  const posted = await postedAfter(async (page) => {
    await control(page, 'object$_fake.object03').check();
    await control(page, 'privilege$_fake.object03$r').check();
    await tablePage(page, 2);
    await control(page, 'object$_fake.object11').check();
    await control(page, 'object$_fake.object11').uncheck();
    await page.locator('#addtbl_filter input').fill('object15');
  });

  assert.deepEqual(granted(posted), ['object$_fake.object03', 'privilege$_fake.object03$r']);
});
