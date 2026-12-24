// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in Master Record and registration browser regression. Exercises both ISO lists
// with real responses in reversed order. No Update Record or fixture writes.
'use strict';

const assert = require('node:assert/strict');
const {before, after, test} = require('node:test');
const h = require('../lib/playwright-harness');

let browser, context, config;
before(async () => {
  config = h.readConfig();
  browser = await h.launchBrowser(config);
  context = await h.newContext(browser, config);
  context.setDefaultTimeout(30000);
  await h.login(context, config, h.createRecorder());
});
after(async () => browser?.close());

async function openAddressForm(page, screen) {
  if (screen === 'Master Record') {
    await h.gotoApp(page, config.baseUrl, '/demographic/DemographicEdit?demographic_no=2', 'load');
    await page.locator('#editBtn').click();
    return;
  }
  await h.gotoApp(page, config.baseUrl, '/demographic/ViewSearch', 'load');
  await page.locator('input[name=keyword]').first().fill('FAKE-PW7277');
  await page.locator('input[type=submit]').first().click();
  await page.locator('form[action$="/demographic/ViewDemographicAddARecordHtm"] button[type=submit]').first().click();
}

for (const screen of ['Master Record', 'Registration']) {
  for (const [country, province] of [['country', 'province'], ['residentialCountry', 'residentialProvince']]) {
    test(`${screen} ${province} retains a Canadian choice after a slower US response`, async t => {
      const page = await context.newPage();
      t.after(() => page.close());
      await openAddressForm(page, screen);
      const countries = page.locator('#' + country);
      const provinces = page.locator('#' + province);
      await countries.locator('option[value="US"]').waitFor({state: 'attached'});
      await page.waitForFunction(() => window.jQuery.active === 0);
      // Hold only the earlier US response. Serve the app's original content.
      const gate = Promise.withResolvers();
      t.after(() => gate.resolve());
      await page.route('**/demographicSupport*', async route => {
        const data = new URLSearchParams(route.request().postData());
        if (data.get('country') !== 'US') return route.continue();
        const response = await route.fetch();
        await gate.promise;
        await route.fulfill({response});
      });
      const usa = page.waitForResponse(response =>
        new URL(response.url()).pathname.endsWith('/demographicSupport')
        && new URLSearchParams(response.request().postData()).get('country') === 'US');
      await countries.selectOption('US');
      const canada = page.waitForResponse(response =>
        new URL(response.url()).pathname.endsWith('/demographicSupport')
        && new URLSearchParams(response.request().postData()).get('country') === 'CA');
      await countries.selectOption('CA');
      assert.equal((await canada).status(), 200);
      await page.waitForFunction(id => document.getElementById(id).value === '', province);
      await provinces.selectOption('CA-QC');
      assert.equal(await provinces.inputValue(), 'CA-QC');
      gate.resolve();
      assert.equal((await usa).status(), 200);
      await page.waitForFunction(() => window.jQuery.active === 0);
      assert.deepEqual({
        country: await countries.inputValue(),
        province: await provinces.inputValue(),
        usOptions: await provinces.locator('option[value^="US-"]').count() > 0,
        formValue: await provinces.evaluate(el => new FormData(el.form).get(el.name)),
      }, {country: 'CA', province: 'CA-QC', usOptions: false, formValue: 'CA-QC'});
    });
  }
}
