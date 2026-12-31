/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * The BC MSP Quick Billing page (WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp) with its script, in a browser.
 *
 * "add" sends the patient's name and number and the diagnosis code. A browser keeps the address of every page it opens in
 * its history, so the line belongs in the body of the form and never in the address.
 *
 * Run with:
 *   node --test scripts/bc-quick-billing-form-post.test.js
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { after, before, beforeEach, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const webapp = path.join(__dirname, '..', 'src', 'main', 'webapp');
const PAGE = fs.readFileSync(path.join(webapp, 'WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp'), 'utf8');
const APP = '/carlos';
const LINE = { ptName: 'FAKE-Beta, Bob', ptNumber: '2', billingCode: '00100', halfBilling: '1.0', dxCode1: '401' };

/** Draws the page as the server does: with one physician and place, and with two bills when the header is fixed. */
function draw(locked) {
  const choices = { 'page.providers': [['999998', 'FAKE-Doctor']], 'page.locations': [['A', 'FAKE Office']] };
  const drawn = PAGE
    .replace(/<%--[\s\S]*?--%>|<%@[\s\S]*?%>|<fmt:setBundle[^>]*>|<carlos:scriptPolicy\/>/g, '')
    .replace(/<c:if test="\$\{not empty page\.\w+}">[\s\S]*?<\/c:if>/g, '')
    .replace(/<c:forEach items="\$\{(page\.(?:providers|locations))}" var="choice">([\s\S]*?)<\/c:forEach>/g, (all, list, body) =>
      choices[list].map(([value, name]) => body.replace('${carlos:forHtmlAttribute(choice.value)}', value)
        .replace(/\$\{choice\.value eq [^}]*}/, locked ? 'selected' : '').replace('<carlos:encode value="${choice.name}"/>', name)).join(''))
    .replace(/<c:forEach items="\$\{bill\.services}"[\s\S]*?<\/c:forEach>/, '')
    .replace(/<c:forEach items="\$\{page\.bills}" var="bill">([\s\S]*?)<\/c:forEach>/, (all, body) =>
      ['4', '7'].map((number) => body.replace('${carlos:forHtmlAttribute(bill.number)}', number)).join(''))
    .replace(/<c:if test="\$\{page\.locked}">([\s\S]*?)<\/c:if>/g, (all, body) => (locked ? body : ''))
    .replaceAll("${page.locked ? 'disabled' : ''}", locked ? 'disabled' : '')
    .replace("${page.locked or not empty page.typed ? '' : 'hidden'}", locked ? '' : 'hidden')
    .replace("${empty page.typed ? '1.0' : carlos:forHtmlAttribute(page.typed.halfBilling)}", '1.0')
    .replace(/<carlos:script src="([^"]+)"/g, `<script src="${APP}$1"`).replace(/(<script [^>]*)\/>/g, '$1></script>')
    .replace(/<carlos:stylesheet href="([^"]+)"\/>/g, `<link rel="stylesheet" href="${APP}$1">`)
    .replace(/<fmt:message key="[^"]+" var="[^"]+"\/>/g, '').replace(/<fmt:message key="([^"]+)"\/>/g, '$1')
    .replaceAll('${pageContext.request.contextPath}', APP)
    .replace('${carlos:forHtmlAttribute(choosePatient)}', 'Choose a patient').replace('${carlos:forHtmlAttribute(searchFailed)}', 'Search failed');
  // What is left shows a value of the empty line or of a bill.
  return drawn.replace(/<fmt:formatNumber[^>]*>|<carlos:encode[^>]*>/g, '').replace(/\$\{[^}]*}/g, '');
}

let browser, server, base, context, page, locked, posted, problems, searchFails;

before(async () => {
  browser = await launchTestChromium();
  server = http.createServer(async (request, response) => {
    const address = new URL(request.url, base);
    const file = path.join(webapp, address.pathname.slice(APP.length));
    const answer = (type, body, status = 200) => { response.writeHead(status, { 'Content-Type': type }); response.end(body); };
    let body = '';
    for await (const piece of request) body += piece;
    if (address.pathname.endsWith('/carlosCsrfForm.js')) {
      // The token comes from CSRFGuard, which is not here.
      answer('text/javascript', "window.CarlosCsrf = { token: async () => 'FAKE' };");
    } else if (/\.(js|css)$/.test(address.pathname) && fs.existsSync(file)) {
      answer(file.endsWith('js') ? 'text/javascript' : 'text/css', fs.readFileSync(file));
    } else if (address.pathname === `${APP}/demographic/SearchDemographic`) {
      posted.push([request.url, Object.fromEntries(new URLSearchParams(body))]);
      if (searchFails) answer('text/plain', 'test outage', 500);
      else answer('application/json', JSON.stringify({ results: [
        { formattedName: 'FAKE-Gamma, Gail', fomattedDob: '1980-01-02', demographicNo: 3, status: 'AC' },
        { formattedName: 'FAKE-Gamma, Gone', fomattedDob: '1980-01-02', demographicNo: 4, status: 'IN' }] }));
    } else if (request.method === 'POST' && !address.pathname.includes('csrf')) {
      posted.push([request.url, Object.fromEntries(new URLSearchParams(body))]);
      // Slowly, so that a second click comes before the answer.
      setTimeout(() => answer('text/html', 'done'), 300);
    } else if (address.pathname === `${APP}/quickBillingBC`) answer('text/html; charset=utf-8', draw(locked));
    else answer('text/plain', '', address.pathname.endsWith('.ico') ? 200 : 404);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  base = `http://127.0.0.1:${server.address().port}`;
});

after(async () => {
  await browser?.close();
  server?.closeAllConnections();
  server?.close();
});

beforeEach(async () => {
  [posted, problems, searchFails, locked] = [[], [], false, true];
  await context?.close();
  context = await browser.newContext();
  context.setDefaultTimeout(10000);
  page = await context.newPage();
  page.on('pageerror', (error) => problems.push(error.message));
  page.on('dialog', (dialog) => { problems.push(dialog.message()); dialog.dismiss(); });
});

const open = () => page.goto(`${base}${APP}/quickBillingBC`);

async function choosePatient() {
  await page.locator('#ptName').pressSequentially('FAKE-G');
  await page.locator('ul.ui-autocomplete li').first().waitFor();
  assert.deepEqual(await page.locator('ul.ui-autocomplete li').allInnerTexts(), ['FAKE-Gamma, Gail : 1980-01-02']);
  await page.locator('ul.ui-autocomplete li').click();
}

async function fill(line) {
  await page.locator('#ptNumber').evaluate((field, number) => { field.value = number; }, line.ptNumber);
  await page.locator('#ptName').evaluate((field, name) => { field.value = name; field.setCustomValidity(''); }, line.ptName);
  for (const name of ['billingCode', 'halfBilling', 'dxCode1']) await page.locator(`#${name}`).fill(line[name]);
}

test('adding a line posts it in the form body, with nothing about the patient in the address', async () => {
  await open();
  await fill(LINE);
  await Promise.all([page.waitForURL('**/quickBillingBCAddBill'), page.locator('#addDemo').click()]);

  assert.deepEqual(posted, [[`${APP}/quickBillingBCAddBill`, LINE]]);
  assert.deepEqual(problems, []);
});

test('a second click on add or Submit sends nothing more', async () => {
  for (const [button, address] of [['#addDemo', 'quickBillingBCAddBill'], ['#submitList', 'saveQuickBillingBC']]) {
    posted.length = 0;
    await open();
    await fill(LINE);
    await Promise.all([page.waitForURL(`**/${address}`), page.locator(button).evaluate((one) => { one.click(); one.click(); })]);
    assert.deepEqual(posted.map(([url]) => url), [`${APP}/${address}`]);
  }
});

test('removing a line sends its number and nothing of the line that is being typed', async () => {
  await open();
  await page.locator('#billingCode').fill('00100');
  await Promise.all([page.waitForURL('**/quickBillingBCRemoveBill'), page.locator('button[form="removeBill"]').nth(1).click()]);

  assert.deepEqual(posted, [[`${APP}/quickBillingBCRemoveBill`, { bill: '7' }]]);
});

test('a bill goes only to a patient who was chosen from the list for the name that is shown', async () => {
  await open();
  assert.equal(await page.evaluate(() => document.activeElement.id), 'ptName');
  await choosePatient();
  assert.deepEqual(posted, [[`${APP}/demographic/SearchDemographic`, { query: 'FAKE-G' }]]);
  assert.equal(await page.locator('#ptNumber').inputValue(), '3');
  assert.equal(await page.locator('#ptName').evaluate((field) => field.checkValidity()), true);

  await page.locator('#ptName').press('Backspace');
  assert.equal(await page.locator('#ptNumber').inputValue(), '');
  await page.locator('#billingCode').fill('00100');
  await page.locator('#dxCode1').fill('401');
  posted.length = 0;
  await page.locator('#addDemo').click();
  assert.equal(await page.locator('#ptName').evaluate((field) => field.validationMessage), 'Choose a patient');
  assert.deepEqual(posted.filter(([url]) => url.includes('AddBill')), []);
  assert.deepEqual(problems, []);
});

test('a search that fails says so', async () => {
  searchFails = true;
  await open();
  await page.locator('#ptName').pressSequentially('FAKE-G');
  await page.waitForFunction(() => document.getElementById('searchProblem').textContent === 'Search failed');
});

test('a unit that cannot be billed is not sent', async () => {
  await open();
  await fill(LINE);
  for (const [units, valid] of [['0', false], ['.00', false], ['3', false], ['-1', false], ['x', false], ['', false],
    ['1.0', true], ['0.5', true], ['.25', true], ['2.9', true]]) {
    await page.locator('#halfBilling').fill(units);
    assert.equal(await page.locator('#halfBilling').evaluate((field) => field.checkValidity()), valid, `unit "${units}"`);
  }
});

test('the patient line appears once physician, place and day are chosen', async () => {
  locked = false;
  await open();
  await page.locator('#visitDate').click();
  assert.equal(await page.locator('.flatpickr-calendar.open').count(), 0);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'providers');
  assert.equal(await page.locator('#apeture').isVisible(), false);

  await page.locator('#providers').selectOption('999998');
  await page.locator('#visitLocation').selectOption('A');
  await page.locator('#visitDate').click();
  await page.locator('.flatpickr-calendar.open .flatpickr-day.today').click();
  await page.locator('#ptName').waitFor();
  assert.match(await page.locator('#visitDate').inputValue(), /^\d{2}-\d{2}-\d{4}$/);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'ptName');
  assert.deepEqual(problems, []);
});
