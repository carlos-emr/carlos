// SPDX-License-Identifier: GPL-2.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in Master Record browser regression. Exercises both ISO lists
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
  context.setDefaultTimeout(15000);
  await h.login(context, config, h.createRecorder());
});
after(async () => browser?.close());

for (const [country, province] of [['country', 'province'], ['residentialCountry', 'residentialProvince']]) {
  test(`${province} retains a Canadian choice after a slower US response`, async t => {
    const page = await context.newPage();
    t.after(() => page.close());
    await h.gotoApp(page, config.baseUrl, '/demographic/DemographicEdit?demographic_no=2', 'load');
    await page.locator('#editBtn').click();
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
    await countries.selectOption('CA');
    await provinces.selectOption('CA-QC');
    assert.equal(await provinces.inputValue(), 'CA-QC');
    gate.resolve();
    assert.equal((await usa).status(), 200);
    await page.waitForFunction(() => window.jQuery.active === 0);
    assert.deepEqual([await countries.inputValue(), await provinces.inputValue()], ['CA', 'CA-QC']);
    assert.equal(await provinces.locator('option[value="US-NY"]').count(), 0);
  });
}
