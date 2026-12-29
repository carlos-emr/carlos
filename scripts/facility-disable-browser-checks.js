/* SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const {test, before, after} = require('node:test');
const {chromium} = require('playwright');

// CAISI multi-Facility management (ListFacilities.jsp / /PMmodule/FacilityManager) was retired
// in favor of single-clinic Clinic Settings + CARLOS Sites + Clinical Programs.
// Verify the legacy Facility UI is gone and verify per-row POST Deactivate/Activate forms on
// the replacement programAdminList.jsp parse and submit only the selected row in Chromium.
const retiredFacilityJsp = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/PMmodule/Admin/Facility/ListFacilities.jsp');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/programs/programAdminList.jsp'), 'utf8');
const programs = [
  {id: '20959291', name: "FAKE First 'program' & clinic", description: 'Owned first row', enrolled: '1', capacity: '10', waitlistEnabled: true, confidential: false, active: true},
  {id: '20959292', name: 'FAKE Second program', description: 'Owned second row', enrolled: '< 5', capacity: '', waitlistEnabled: false, confidential: true, active: false},
];
const htmlAttribute = value => String(value).replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
function renderRow(rowTemplate, prog) {
  let row = rowTemplate;
  row = row.replace(/<c:if test="\$\{not empty prog\.description\}">([\s\S]*?)<\/c:if>/g, (_, inner) => (prog.description ? inner : ''));
  row = row.replace(/<c:if test="\$\{multisiteEnabled\}">[\s\S]*?<\/c:if>/g, '');
  row = row.replace(/<c:if test="\$\{canWriteProgramAdmin\}">([\s\S]*?)<\/c:if>/g, '$1');
  row = row.replace(/<c:choose>\s*<c:when test="\$\{not empty prog\.capacity\}">([\s\S]*?)<\/c:when>\s*<c:otherwise>([\s\S]*?)<\/c:otherwise>\s*<\/c:choose>/g,
    (_, whenBody, otherwiseBody) => (prog.capacity ? whenBody : otherwiseBody));
  row = row.replace(/<c:choose>\s*<c:when test="\$\{prog\.waitlistEnabled\}">([\s\S]*?)<\/c:when>\s*<c:otherwise>([\s\S]*?)<\/c:otherwise>\s*<\/c:choose>/g,
    (_, whenBody, otherwiseBody) => (prog.waitlistEnabled ? whenBody : otherwiseBody));
  row = row.replace(/<c:choose>\s*<c:when test="\$\{prog\.confidential\}">([\s\S]*?)<\/c:when>\s*<c:otherwise>([\s\S]*?)<\/c:otherwise>\s*<\/c:choose>/g,
    (_, whenBody, otherwiseBody) => (prog.confidential ? whenBody : otherwiseBody));
  row = row.replace(/<c:choose>\s*<c:when test="\$\{prog\.active\}">([\s\S]*?)<\/c:when>\s*<c:otherwise>([\s\S]*?)<\/c:otherwise>\s*<\/c:choose>/g,
    (_, whenBody, otherwiseBody) => (prog.active ? whenBody : otherwiseBody));
  return row.replace(/\$\{([^}]+)\}/g, (_, expression) => {
    if (expression === 'pageContext.request.contextPath') return '/carlos';
    if (expression.includes('enrolledDisplay[prog.id]')) return htmlAttribute(prog.enrolled);
    const field = expression.match(/\bprog\.(id|name|description|capacity)\b/);
    assert.ok(field, 'Unknown row fixture expression: ' + expression);
    return htmlAttribute(prog[field[1]]);
  });
}
function fixtureHtml() {
  let body = jsp.replace(/<%--[\s\S]*?--%>/g, '').replace(/<%@[^%]*%>/g, '').replace(/<%[\s\S]*?%>/g, '');
  body = body.replace(/<fmt:setBundle[^>]*\/>/g, '');
  body = body.replace(/<c:set[^>]*\/>/g, '');
  body = body.replace(/<security:oscarSec[\s\S]*?<\/security:oscarSec>/g, '');
  body = body.replace(/<c:forEach\s+var="prog"\s+items="\$\{programs\}">([\s\S]*?)<\/c:forEach>/g,
    (_, row) => programs.map(prog => renderRow(row, prog)).join(''));
  body = body.replace(/<c:if test="\$\{not canReadProgramAdmin\}">[\s\S]*?<\/c:if>/g, '');
  body = body.replace(/<c:if test="\$\{not empty actionMessages\}">[\s\S]*?<\/c:if>/g, '');
  body = body.replace(/<c:if test="\$\{not empty actionErrors\}">[\s\S]*?<\/c:if>/g, '');
  body = body.replace(/<c:if test="\$\{multisiteEnabled\}">[\s\S]*?<\/c:if>/g, '');
  body = body.replace(/<c:if test="\$\{canWriteProgramAdmin\}">([\s\S]*?)<\/c:if>/g, '$1');
  body = body.replace(/<c:choose>\s*<c:when test="\$\{empty programs\}">[\s\S]*?<\/c:when>\s*<c:otherwise>([\s\S]*?)<\/c:otherwise>\s*<\/c:choose>/g, '$1');
  body = body.replace(/\$\{([^}]+)\}/g, (_, expression) => {
    if (expression === 'pageContext.request.contextPath') return '/carlos';
    if (expression.includes('pageContext.request.locale.language')) return 'fr';
    assert.fail('Unknown fixture expression: ' + expression);
  });
  assert.ok(!/<%|\$\{|<\/?(?:c|fmt|security):/.test(body), 'Unrendered JSP/JSTL in fixture');
  return body;
}
let browser;
before(async () => { browser = await chromium.launch({headless: true,
  ...(process.env.PLAYWRIGHT_BROWSER_PATH ? {executablePath: process.env.PLAYWRIGHT_BROWSER_PATH} : {})}); });
after(async () => { if (browser) await browser.close(); });

async function withPage(body) {
  const posts = [], errors = [];
  const server = http.createServer((req, res) => {
    if (req.method === 'POST') {
      let data = ''; req.on('data', chunk => data += chunk);
      req.on('end', () => {posts.push({url: req.url, fields: Object.fromEntries(new URLSearchParams(data))});res.writeHead(204);res.end();});
      return;
    }
    res.writeHead(200, {'Content-Type': 'text/html;charset=UTF-8'});res.end(fixtureHtml());
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const context = await browser.newContext(), page = await context.newPage();
  page.on('pageerror', error => errors.push(error.message));
  try {
    await page.goto(`http://127.0.0.1:${server.address().port}/carlos/programs/ProgramAdmin`); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- this test owns the server bound to literal 127.0.0.1; the OS assigns its port and the path is fixed; no user input enters the destination
    await body(page, posts);
    assert.deepEqual(errors, [], 'The production Deactivate/Activate forms must not throw');
  } finally {await context.close();server.closeAllConnections();await new Promise(resolve => server.close(resolve));}
}

test('retired ListFacilities.jsp is removed', () => {
  assert.equal(fs.existsSync(retiredFacilityJsp), false, 'Retired PMmodule ListFacilities.jsp must not exist');
});

test('every parsed program row retains its own POST form', async () => withPage(async page => {
  assert.equal(await page.locator('html').getAttribute('lang'), 'fr');
  const forms = page.locator('form[action="/carlos/programs/ProgramAdmin"]');
  assert.equal(await forms.count(), programs.length);
  for (const [index, prog] of programs.entries()) {
    const form = forms.nth(index);
    assert.equal(await form.getAttribute('method'), 'post');
    assert.equal(await form.locator('input[name=id]').inputValue(), prog.id);
    assert.equal(await form.locator('input[name=method]').inputValue(), prog.active ? 'deactivate' : 'activate');
  }
}));

test('Deactivate submits only the selected active program', async () => withPage(async (page, posts) => {
  const submitted = page.waitForRequest(request => request.method() === 'POST', {timeout: 5000});
  await page.getByRole('button', {name: 'Deactivate', exact: true}).click();
  await submitted;
  await page.waitForTimeout(50);
  assert.deepEqual(posts, [{url: '/carlos/programs/ProgramAdmin',
    fields: {method: 'deactivate', id: programs[0].id}}]);
}));

test('Activate submits only the selected inactive program', async () => withPage(async (page, posts) => {
  const submitted = page.waitForRequest(request => request.method() === 'POST', {timeout: 5000});
  await page.getByRole('button', {name: 'Activate', exact: true}).click();
  await submitted;
  await page.waitForTimeout(50);
  assert.deepEqual(posts, [{url: '/carlos/programs/ProgramAdmin',
    fields: {method: 'activate', id: programs[1].id}}]);
}));
