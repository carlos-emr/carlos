/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// The choice of the providers to whom a lab is forwarded, in a browser with the scripts of the application: in the dialog
// that oscarMDSIndex.js opens in the Inbox, and as the window of a lab page.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {after, before, beforeEach, test} = require('node:test');
const {launchTestChromium} = require('./lib/test-chromium');

const webapp = path.join(__dirname, '../src/main/webapp');
const jsp = (name) => fs.readFileSync(path.join(webapp, 'WEB-INF/jsp', name), 'utf8');
const APP = '/carlos';
const PAGES_WITH_DIALOG = ['web/inboxhub/Inboxhub.jsp', 'oscarMDS/Index.jsp', 'oscarMDS/documentsInQueues.jsp', 'lab/CA/ALL/labDisplay.jsp',
  'documentManager/MultiPageDocDisplay.jsp', 'documentManager/showDocument.jsp'];
const linkedScripts = (text) => [...text.matchAll(/<(?:carlos:)?script\b[^>]*?\bsrc="(?:\$\{[^}]*\})?([^"$]+)"/g)].map(([, file]) => file);

/** Draws the page as the server does, with two favourites. */
function draw(name, asWindow) {
  const favourites = [['11', 'FAKE-One, Anna'], ['12', 'FAKE-Two, Ben']];
  return jsp(name)
    .replace(/<%--[\s\S]*?--%>|<%@[\s\S]*?%>|<fmt:setBundle[^>]*>|<carlos:scriptPolicy\/>/g, '')
    .replace(/<jsp:include page="\/WEB-INF\/jsp\/([^"]+)"\/>/g, (all, part) => draw(part, asWindow))
    .replace(/<c:if test="\$\{page\.window}">([\s\S]*?)<\/c:if>/, (all, body) => (asWindow ? body : ''))
    .replace(/<c:forEach[^>]*>([\s\S]*?)<\/c:forEach>/, (all, body) => favourites.map(([number, text]) => body
      .replaceAll('${carlos:forHtmlAttribute(favourite.providerNo)}', number).replace('<carlos:encode value="${favourite.name}"/>', text)).join(''))
    .replace(/<carlos:script src="([^"]+)"/g, `<script src="${APP}$1?v=17"`).replace(/(<script [^>]*)\/>/g, '$1></script>')
    .replace(/<carlos:stylesheet href="([^"]+)"\/>/g, `<link rel="stylesheet" href="${APP}$1">`)
    .replace(/<fmt:message key="[^"]+" var="[^"]+"\/>/g, '').replace(/<fmt:message key="([^"]+)"\/>/g, '$1')
    .replaceAll('${carlos:forHtmlAttribute(pageContext.request.contextPath)}', APP).replaceAll('${pageContext.request.contextPath}', APP)
    .replace(/\$\{carlos:forHtmlAttribute\((msg\w+)\)}/g, '$1').replace(/\$\{[^}]*}/g, '');
}

let browser, server, base, context, page, problems, asked, posted, found, refusal;

before(async () => {
  browser = await launchTestChromium();
  server = http.createServer(async (request, response) => {
    const address = new URL(request.url, base);
    const file = path.join(webapp, address.pathname.slice(APP.length));
    const answer = (type, body, status = 200) => { response.writeHead(status, {'Content-Type': type}); response.end(body); };
    let body = '';
    for await (const piece of request) body += piece;
    asked.push(address.pathname);
    const [, page] = /^\/carlos\/(.*)$/.exec(address.pathname) ?? [];
    if (/\.(js|css)$/.test(address.pathname) && fs.existsSync(file)) answer(file.endsWith('js') ? 'text/javascript' : 'text/css', fs.readFileSync(file));
    else if (page === 'inbox') {
      answer('text/html; charset=utf-8', `<!DOCTYPE html><html><head><script>var ctx = '${APP}', contextpath = '${APP}', providerNo = '1';</script>
        ${linkedScripts(jsp('web/inboxhub/Inboxhub.jsp').split('</head>')[0]).map((one) => `<script src="${APP}${one}"></script>`).join('')}</head><body>Inbox</body></html>`);
    } else if (page === 'lab') {
      answer('text/html; charset=utf-8', `<!DOCTYPE html><form name="reassignForm" method="post" action="${APP}/oscarMDS/Forward">
        <input type="hidden" name="labType" value="CML"><input type="checkbox" name="flaggedLabs" value="7">
        <input type="checkbox" name="flaggedLabs" value="8" data-lab-type="HL7"><input type="checkbox" name="flaggedLabs" value="9">
        <input type="hidden" name="searchProviderNo" value="5"><input type="hidden" name="status" value=""></form>
        <button onclick="window.open('${APP}/oscarMDS/ViewSelectProvider', 'choice', 'width=700,height=400')">Forward</button>`);
    } else if (page === 'oscarMDS/ViewSelectProvider') {
      if (refusal) answer('text/plain', 'test outage', refusal);
      else if (request.method === 'POST') answer('text/html; charset=utf-8', draw('oscarMDS/forwardRecipients.jsp', false));
      else answer('text/html; charset=utf-8', draw('oscarMDS/SelectProvider.jsp', true));
    } else if (page === 'provider/SearchProvider') {
      posted.push([request.method, page, body]);
      answer('application/json', JSON.stringify({results: found}));
    } else if (request.method === 'POST') {
      posted.push([request.method, page, body]);
      answer('text/html', 'forwarded');
    } else answer('text/plain', '', address.pathname.endsWith('.ico') ? 200 : 404);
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
  [asked, posted, problems, refusal] = [[], [], [], undefined];
  found = [{providerNo: '42', firstName: 'Synthetic', lastName: 'Provider'}];
  await context?.close();
  context = await browser.newContext();
  context.setDefaultTimeout(10000);
  context.on('page', (opened) => {
    opened.on('console', (message) => { if (message.type() === 'error') problems.push(message.text()); });
    opened.on('pageerror', (error) => problems.push(error.message));
  });
  page = await context.newPage();
});

const valuesOf = (where, id) => where.locator(`#${id} option`).evaluateAll((options) => options.map((option) => option.value));
const fieldsOf = (body) => Object.fromEntries([...new URLSearchParams(body)].map(([name, value]) => [name, value.startsWith('{') ? JSON.parse(value) : value]));

async function openDialog() {
  await page.goto(`${base}${APP}/inbox`);
  await page.evaluate(() => ForwardSelectedRows(['17:HL7', '18:DOC'], null, null));
  await page.waitForSelector('.ui-dialog:visible');
  return page.locator('.ui-dialog');
}

async function search(where) {
  await where.locator('#autocompleteprov').pressSequentially('Prov');
  await where.locator('.ui-menu-item:visible').click();
}

for (const name of PAGES_WITH_DIALOG) {
  test(`${name} links the shared page script before the script that opens the dialog`, () => {
    const scripts = linkedScripts(jsp(name));
    assert.ok(scripts.indexOf('/js/carlosPage.js') >= 0);
    assert.ok(scripts.indexOf('/js/carlosPage.js') < scripts.indexOf('/share/javascript/oscarMDSIndex.js'));
    assert.match(jsp(name), /src="[^\n]*\/library\/jquery\/jquery-ui-[\d.]+\.min\.js"/);
  });
}

test('the dialog of the Inbox searches a provider and forwards to the list', async () => {
  const dialog = await openDialog();
  assert.equal(await page.evaluate(() => document.activeElement.id), 'autocompleteprov');
  assert.deepEqual(await valuesOf(dialog, 'favorites'), ['11', '12']);
  await dialog.getByRole('button', {name: 'Forward', exact: true}).click();
  assert.equal(await dialog.locator('#fwdProviders.input-error').count(), 1);

  await search(dialog);
  assert.equal(posted[0][0], 'POST');
  assert.equal(new URLSearchParams(posted[0][2]).get('query'), 'Prov');
  assert.equal(await dialog.locator('#autocompleteprov').inputValue(), '');
  assert.deepEqual(await dialog.locator('#fwdProviders option').allTextContents(), ['Provider, Synthetic']);
  assert.deepEqual(await valuesOf(dialog, 'fwdProviders'), ['42']);
  await page.evaluate(() => { window.bulkInboxAction = (address, data) => { window.sent = [address, data]; }; });
  await dialog.getByRole('button', {name: 'Forward', exact: true}).click();
  const [address, data] = await page.evaluate(() => window.sent);
  assert.equal(address, `${APP}/oscarMDS/ReportReassign`);
  assert.deepEqual([data.flaggedLabs, data.selectedProviders, data.selectedFavorites].map(JSON.parse),
    [{files: ['17:HL7', '18:DOC']}, {providers: ['42']}, {favorites: ['11', '12']}]);
  assert.deepEqual(problems, []);
});

test('the dialog says nothing to choose when the search finds nobody', async () => {
  found = [];
  const dialog = await openDialog();
  const answered = page.waitForResponse('**/provider/SearchProvider');
  await dialog.locator('#autocompleteprov').pressSequentially('Prov');
  await answered;
  assert.equal(await page.locator('.ui-menu-item').count(), 0);
  assert.deepEqual(await valuesOf(dialog, 'fwdProviders'), []);
  assert.deepEqual(problems, []);
});

test('the dialog opens again with an empty list and loads no script twice', async () => {
  const dialog = await openDialog();
  await search(dialog);
  await dialog.getByRole('button', {name: 'Cancel', exact: true}).click();
  assert.equal(await dialog.isVisible(), false);
  await page.evaluate(() => ForwardSelectedRows('19:HL7', null, null));
  await page.waitForSelector('.ui-dialog:visible');
  assert.deepEqual(await valuesOf(dialog, 'fwdProviders'), []);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'autocompleteprov');
  await search(dialog);
  assert.deepEqual(await valuesOf(dialog, 'fwdProviders'), ['42']);
  const scripts = asked.filter((address) => address.endsWith('.js'));
  assert.deepEqual(scripts.filter((address, index) => scripts.indexOf(address) !== index), []);
  assert.deepEqual(problems, []);
});

test('a refused dialog says so, also after one that has worked', async () => {
  const dialog = await openDialog();
  await dialog.getByRole('button', {name: 'Cancel', exact: true}).click();
  refusal = 503;
  await page.evaluate(() => ForwardSelectedRows('19:HL7', null, null));
  await page.waitForSelector('.ui-dialog:visible');
  assert.match(await dialog.textContent(), /Failed to load the forwarding dialog/);
  assert.equal(problems.filter((text) => /^Forward dialog request failed: error Service Unavailable\s*$/.test(text)).length, 1);
});

test('favourites are copied once, by mouse and keyboard, and removed by a double click', async () => {
  const dialog = await openDialog();
  await dialog.locator('#favorites').selectOption(['11', '12']);
  await dialog.locator('input[value="<<"]').click();
  assert.deepEqual(await valuesOf(dialog, 'fwdProviders'), ['11', '12']);
  await dialog.locator('#favorites').selectOption('12');
  await dialog.locator('input[value="<<"]').press('Enter');
  assert.deepEqual(await valuesOf(dialog, 'fwdProviders'), ['11', '12']);
  await dialog.locator('#favorites option[value="12"]').dblclick();
  assert.deepEqual(await valuesOf(dialog, 'favorites'), ['11']);
  await dialog.locator('#fwdProviders').selectOption('12');
  await dialog.locator('input[value=">>"]').press('Space');
  assert.deepEqual(await valuesOf(dialog, 'favorites'), ['11', '12']);
  assert.deepEqual(problems, []);
});

test('the window posts the choice from the lab page and closes', async () => {
  await page.goto(`${base}${APP}/lab`);
  const opening = page.waitForEvent('popup');
  await page.click('button');
  const choice = await opening;
  await choice.waitForLoadState();
  const asked = [];
  choice.on('dialog', (dialog) => { asked.push(dialog.message()); dialog.accept(); });
  assert.equal(await choice.evaluate(() => document.activeElement.id), 'autocompleteprov');

  await choice.click('#submitButton');
  await page.check('[value="7"]');
  await page.check('[value="8"]');
  await choice.click('#submitButton');
  assert.deepEqual(asked, ['msgSelectOneLab', 'msgChooseProvider']);
  assert.equal(await choice.locator('#fwdProviders.input-error').count(), 1);

  await search(choice);
  await choice.locator('#favorites option[value="12"]').dblclick();
  const closed = choice.waitForEvent('close');
  await choice.click('#submitButton');
  await closed;
  await page.waitForURL('**/oscarMDS/Forward');
  assert.deepEqual(fieldsOf(posted.at(-1)[2]), {flaggedLabs: {files: ['7:CML', '8:HL7']}, selectedProviders: {providers: ['42']},
    selectedFavorites: {favorites: ['11']}, searchProviderNo: '5'});
  assert.deepEqual(problems, []);
});

test('the window stays open and says so when the lab page is gone', async () => {
  await page.goto(`${base}${APP}/oscarMDS/ViewSelectProvider`);
  const asked = [];
  page.on('dialog', (dialog) => { asked.push(dialog.message()); dialog.accept(); });
  await search(page);
  await page.click('#submitButton');
  assert.deepEqual(asked, ['msgOpenerGone']);
  assert.equal(posted.length, 1);
  assert.deepEqual(problems, []);
});
