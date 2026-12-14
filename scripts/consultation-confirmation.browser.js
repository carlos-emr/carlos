/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// Run with node --test scripts/consultation-confirmation.browser.js and Playwright Chromium.
// Exercises the shipped confirmation script on a synthetic origin without creating a consultation.
'use strict';
const {test, before, after} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright');

const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConfirmConsultationRequest.jsp'), 'utf8');
const base = 'https://consult.example.test/clinic';
const list = base + '/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests';
const script = jsp.match(/<script>([\s\S]*?function closeOrReturn[\s\S]*?)<\/script>/)[1];
// Substitute the JSP's URL and preview fields only. Use the page's patient-number pattern.
const valid = new RegExp(JSON.parse(jsp.match(/fallbackDemographicNo\.matches\(("[^"]+")\)/)[1]));
const fallback = jsp.match(/String fallbackUrl = request\.getContextPath\(\) \+ "([^"]+)"/)[1];
function render(url) {
  const patient = (url.searchParams.get('demographicNo') || url.searchParams.get('de') || '').trim();
  const target = '/clinic' + fallback + (valid.test(patient) ? '?de=' + patient : '');
  const js = script.replace(/<carlos:encode value='<%= fallbackUrl %>' context="javaScriptBlock"\/>/, target)
    .replace(/<carlos:encode [^\n]+?\/>/g, 'null');
  const warning = url.searchParams.has('warning') ? '<div id="consultAttachmentsNotIncluded"></div>' : '';
  return warning + '<button id="closeButton">Close</button><span id="countdown">5</span><script>' + js + '</script>';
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
    await page.goto(base + '/confirm?demographicNo=123');
    await finish(page, mode);
    await page.waitForURL(list + '?de=123');
  });
}

test('invalid patient parameter is omitted and an attachment warning prevents automatic close', async t => {
  const page = await fixture(t);
  await page.goto(base + '/confirm?de=12x&warning=1');
  await page.clock.runFor(6000);
  assert.equal(await page.locator('#consultAttachmentsNotIncluded').count(), 1);
  await page.click('#closeButton');
  await page.waitForURL(list);
});
