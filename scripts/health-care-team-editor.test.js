/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Runs the Health Care Team panel's own script (js/demographic/team-editor.js) in a browser with the
// controls manageHealthCareTeam.jsp renders, and reads the requests it sends.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const web = path.join(__dirname, '../src/main/webapp');
const assets = {
  '/jquery.js': fs.readFileSync(path.join(web, 'library/jquery/jquery-3.7.1.min.js'), 'utf8'),
  '/compat.js': fs.readFileSync(path.join(web, 'library/jquery/jquery-compat.js'), 'utf8'),
  '/team-editor.js': fs.readFileSync(path.join(web, 'js/demographic/team-editor.js'), 'utf8'),
};
const TEAM = `<table id="listHealthCareTeam"><tbody><tr data-team-contact="37" data-team-type="2" data-team-link="71">
  <td><input type="button" id="edit2_71" class="actionlink" value="edit"></td></tr></tbody></table>`;
const panel = (searchLabel) => `<!DOCTYPE html><html><head><script src="/jquery.js"></script><script src="/compat.js"></script>
  <script src="/team-editor.js" data-placeholder="FAKE placeholder" data-patient="42" data-context-path="/carlos"></script></head><body>
  <div id="teamRequestError" hidden></div>${TEAM}
  <table id="addEditHealthCareTeam"><tbody><tr>
  <td><select id="searchInternalExternal"><option value="0">Internal</option><option value="2" selected>External</option></select></td>
  <td class="internal"><select id="internalProviderList"><option value="900001">FAKE, Provider (Dermatology)</option></select>
    <input type="button" id="addHealthCareTeamButton" value="Add"></td>
  <td class="external"><select id="selectHealthCareTeamRoleType"><option value="12">Dermatology</option></select></td>
  <td class="external"><input type="text" id="searchHealthCareTeamInput"></td>
  <td class="external"><input type="button" id="searchHealthCareTeamButton" value="${searchLabel}"></td>
  </tr></tbody></table></body></html>`;

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/** Opens the panel, runs the steps, and returns what the steps return with the save requests that were sent. */
async function withPanel(searchLabel, steps) {
  const context = await browser.newContext();
  const saves = [];
  try {
    await context.route('**/*', (route) => {
      const url = new URL(route.request().url());
      if (assets[url.pathname]) return route.fulfill({ contentType: 'text/javascript', body: assets[url.pathname] });
      if (url.pathname === '/carlos/demographic/Contact') {
        saves.push(new URLSearchParams(route.request().postData()));
        return route.fulfill({ contentType: 'text/html', body: `<html><body>${TEAM}</body></html>` });
      }
      return route.fulfill({ contentType: 'text/html', body: url.pathname === '/panel' ? panel(searchLabel) : '' });
    });
    const page = await context.newPage();
    await page.goto('http://carlos.invalid/panel');
    const result = await steps(page);
    return { result, saves };
  } finally {
    await context.close();
  }
}

/** Hands a saved contact back to the panel as professional-contact-editor.js does, and waits for the refreshed list. */
const handBack = (contact) => (page) => page.evaluate((data) => new Promise((resolve, reject) => {
  popUpData(JSON.stringify(data), resolve, () => reject(new Error('the panel reported an error')));
}), { contactId: '37', contactName: 'FAKE, External', contactType: '2', method: 'saveManage', ...contact });

test('keeps the role of an edited member as it is stored', async () => {
  // The eChart's doctor panels look the role up by its exact text.
  const { saves } = await withPanel('Search', handBack({ demographicContactId: '71', contactRole: 'Family Doctor' }));
  assert.equal(saves.length, 1);
  assert.equal(saves[0].get('procontact_1.id'), '71');
  assert.equal(saves[0].get('procontact_1.role'), 'Family Doctor');
});

test('adds a new member with the role in capitals, or with the chosen specialty when there is none', async () => {
  const named = await withPanel('Search', handBack({ demographicContactId: '0', contactRole: 'Dermatology' }));
  assert.equal(named.saves[0].get('procontact_1.role'), 'DERMATOLOGY');
  const picked = await withPanel('Search', handBack({ demographicContactId: '0', contactRole: '' }));
  assert.equal(picked.saves[0].get('procontact_1.role'), '12');
});

test('asks the search window to search, whatever the Search button is called', async () => {
  // The window searches for the word Search, not for the translated label.
  const { result } = await withPanel('Rechercher', async (page) => {
    await page.locator('#searchHealthCareTeamInput').fill('FAKE');
    const [popup] = await Promise.all([page.waitForEvent('popup'), page.locator('#searchHealthCareTeamButton').click()]);
    await popup.waitForURL('**/ViewProContactSearch**');
    return popup.url();
  });
  const asked = new URL(result).searchParams;
  assert.equal(asked.get('submit'), 'Search');
  assert.equal(asked.get('keyword'), 'FAKE');
  assert.equal(asked.get('list'), 'all');
});
