/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Run with node --test scripts/consultation-confirmation.browser.js and Playwright Chromium.
// Exercises the shipped confirmation script on a synthetic origin without creating a consultation.
'use strict';
const {test, before, after} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright');

const carlosPageScript = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/carlosPage.js'), 'utf8');
const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/encounter/carlosConfirmConsultation.js'), 'utf8');
const base = 'https://consult.example.test/clinic';
const list = base + '/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests';
const listOfAllPatients = base + '/encounter/ViewConsultation';
// ConsultationAttachmentsNotIncludedNoticeJspIntegrationTest checks the real JSP's
// parameter validation. These two fixed server responses exercise navigation only.
function render(url) {
  const target = url.searchParams.has('warning') ? listOfAllPatients : list + '?de=123';
  const warning = url.searchParams.has('warning') ? '<div id="consultAttachmentsNotIncluded"></div>' : '';
  return '<div data-start="encounter.confirmConsultation" data-fallback-url="' + target
    + '" data-download-preview="false">' + warning
    + '<button type="button" id="closeButton" data-on-click="encounter.confirmConsultation.close">Close</button>'
    + '<span id="countdown">5</span></div><script>' + carlosPageScript + '\n' + script + '</script>';
}

let browser;
before(async () => { browser = await chromium.launch({executablePath: process.env.CHROMIUM_PATH}); });
after(async () => { await browser?.close(); });

async function fixture(t) {
  const context = await browser.newContext();
  context.setDefaultTimeout(5000);
  const errors = [];
  context.on('page', page => page.on('pageerror', e => errors.push(e.message)));
  t.after(async () => {
    await context.close();
    assert.deepEqual(errors, []);
  });
  await context.route('**/*', route => {
    const url = new URL(route.request().url());
    const body = url.pathname === '/clinic/confirm' ? render(url) :
      '<a id="here" href="confirm">Here</a><a id="popup" href="confirm" target="_blank" rel="opener">Popup</a>';
    return route.fulfill({contentType: 'text/html', body});
  });
  const page = await context.newPage();
  await page.clock.install();
  return page;
}

async function finish(page, mode) {
  if (mode === 'button') return page.click('#closeButton');
  await page.clock.runFor(3000);
  assert.equal(await page.textContent('#countdown'), '2');
  await page.clock.runFor(2100).catch(error => {
    if (!page.isClosed()) throw error;
  });
}

for (const mode of ['button', 'countdown']) {
  test('popup closes and leaves the opener in place via ' + mode, async t => {
    const opener = await fixture(t);
    await opener.goto(base + '/start');
    const [page] = await Promise.all([opener.waitForEvent('popup'), opener.click('#popup')]);
    await page.waitForSelector('#closeButton');
    await Promise.all([page.waitForEvent('close'), finish(page, mode)]);
    assert.equal(opener.url(), base + '/start');
  });

  test('same-tab history returns to the referring page via ' + mode, async t => {
    const page = await fixture(t);
    await page.goto(base + '/start');
    await page.click('#here');
    await finish(page, mode);
    await page.waitForURL(base + '/start');
  });

  test('direct entry returns to the consultation list via ' + mode, async t => {
    const page = await fixture(t);
    await page.goto(base + '/confirm');
    await finish(page, mode);
    await page.waitForURL(list + '?de=123');
  });
}

test('an attachment warning prevents automatic close and Close opens the consultations of all patients', async t => {
  const page = await fixture(t);
  await page.goto(base + '/confirm?warning=1');
  await page.clock.runFor(6000);
  assert.equal(await page.locator('#consultAttachmentsNotIncluded').count(), 1);
  await page.click('#closeButton');
  await page.waitForURL(listOfAllPatients);
});
