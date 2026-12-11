#!/usr/bin/env node
/*
 * Browser regression check for cross-window logout broadcast.
 *
 * Defaults are for the local devcontainer:
 *   node scripts/logout-broadcast-playwright-checks.js
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=<required>
 *   TEST_PASSWORD=<required>
 *   TEST_PIN=<required>
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */


const { sqlString, validateBaseUrl } = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

const baseUrl = validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos');

function appUrl(appPath) {
  if (!appPath.startsWith('/') || appPath.startsWith('//')) {
    throw new Error(`Application path must be root-relative, got ${appPath}`);
  }
  const url = new URL(baseUrl.href);
  url.pathname = `${baseUrl.pathname}${appPath}`.replace(/\/{2,}/g, '/');
  url.search = '';
  return url.toString();
}

function safeGoto(page, appPath, options = {}) {
  return page.goto(appUrl(appPath), options); // nosemgrep // appUrl restricts paths and validateBaseUrl restricts hosts.
}

async function assert(condition, message) {
  if (!condition) {
    throw new Error(message);
  }
}

async function assertNotBlank(page, label, minHtml = 100) {
  const bodyText = (await page.locator('body').innerText({ timeout: 10000 })).trim();
  const bodyHtml = (await page.locator('body').innerHTML({ timeout: 10000 })).trim();
  await assert(bodyText.length > 0 || bodyHtml.length >= minHtml, `${label} rendered blank content`);
}

async function assertAuthenticatedPage(page, label) {
  await assertNotBlank(page, label, 1000);
  const html = await page.content();
  await assert(html.includes('window.__carlosLogoutActive=true;'), `${label} did not include logout broadcast listener`);
  await assert(html.includes("BroadcastChannel('carlos_logout')"), `${label} did not include BroadcastChannel listener`);
  await assert(!html.includes('var ready='), `${label} still includes stale logout grace-period code`);
}

async function openScriptOwnedAppWindow(page, label) {
  const popupPromise = page.waitForEvent('popup', { timeout: 10000 });
  await page.evaluate((target) => {
    window.open(target, '_blank', 'width=900,height=700');
  }, appUrl('/provider/providercontrol'));
  const popup = await popupPromise;
  popup.on('console', (message) => {
    if (message.type() === 'error') {
      console.log(`${label} console error: ${message.text()}`);
    }
  });
  await popup.waitForLoadState('domcontentloaded');
  await popup.waitForURL(/provider\/(providercontrol|ViewAppointmentAdminDay)/, { timeout: 20000 });
  await assertAuthenticatedPage(popup, label);
  return popup;
}

async function waitForClosed(page, label, timeoutMs = 5000) {
  if (page.isClosed()) {
    return;
  }
  await Promise.race([
    page.waitForEvent('close'),
    new Promise((_, reject) => setTimeout(() => reject(new Error(`${label} did not close within ${timeoutMs}ms`)), timeoutMs)),
  ]);
}

async function waitForClosedOrLoginRedirect(page, label, timeoutMs = 5000) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    if (page.isClosed()) {
      return 'closed';
    }
    if (/\/index|\/logout|login/i.test(page.url())) {
      await assertNotBlank(page, `${label} login redirect`);
      return 'redirected';
    }
    const bodyText = await page.locator('body').innerText({ timeout: 500 }).catch(() => '');
    if (/Logged out|logged out/i.test(bodyText)) {
      return 'logged-out-overlay';
    }
    await page.waitForTimeout(100);
  }
  throw new Error(`${label} did not close or redirect after logout; final URL: ${page.url()}`);
}

async function openStoredDocumentPopup(s) {
  const { sql, provider, patient, marker } = s;
  const documentNo = sql.value(`INSERT INTO document
    (doctype,docClass,docdesc,docfilename,doccreator,source,program_id,updatedatetime,status,contenttype,
     contentdatetime,public1,observationdate,number_of_pages,restrictToProgram,docxml)
    VALUES ('others','',${sqlString(marker)},${sqlString(marker + '.html')},${sqlString(provider)},'',0,NOW(),'A',
      'text/html; charset=UTF-8',NOW(),0,CURDATE(),1,0,${sqlString('<p id="document-body">' + marker + '</p>'
        + '<script>document.body.setAttribute("data-script-ran", "yes")</script>'
        + '<div id="document-tail" style="height:3000px"></div>')});
    SELECT LAST_INSERT_ID()`);
  await assert(/^[1-9]\d*$/.test(documentNo), 'HTML document fixture was not created');
  s.cleanup(() => {
    sql.execute(`DELETE FROM log WHERE action='read' AND content='document' AND contentId=${sqlString(documentNo)}
      AND demographic_no=${patient};
      DELETE FROM ctl_document WHERE module='demographic' AND module_id=${patient} AND document_no=${documentNo};
      DELETE FROM document WHERE document_no=${documentNo} AND docdesc=${sqlString(marker)}`);
    assertFixtureRemoved(sql, documentNo);
  });
  sql.execute(`INSERT INTO ctl_document (module,module_id,document_no,status)
    VALUES ('demographic',${patient},${documentNo},'A')`);

  const report = new URL(appUrl('/documentManager/ViewDocumentReport'));
  report.searchParams.set('function', 'demographic');
  report.searchParams.set('functionid', patient);
  const documentList = await s.context.newPage();
  await documentList.goto(report.toString(), { waitUntil: 'domcontentloaded' }); // nosemgrep // appUrl restricts the origin and path.
  const [popup] = await Promise.all([
    documentList.waitForEvent('popup', { timeout: 20000 }),
    documentList.getByRole('link', { name: marker, exact: true }).click(),
  ]);
  await popup.waitForURL(url => url.pathname.endsWith('/documentManager/ManageDocument')
    && url.searchParams.get('doc_no') === documentNo, { timeout: 20000 });
  await popup.waitForLoadState('domcontentloaded');
  await assertAuthenticatedPage(popup, 'standalone HTML document viewer');
  const iframe = popup.locator('iframe[sandbox]');
  // allow-same-origin only lets the viewer size the frame for printing; scripts stay disabled.
  await assert(await iframe.getAttribute('sandbox') === 'allow-same-origin',
    'Stored document iframe grants sandbox permissions beyond allow-same-origin');
  const frame = iframe.contentFrame();
  const body = frame.locator('#document-body');
  await body.waitFor({ state: 'visible' });
  await assert(await body.innerText() === marker, 'Stored HTML body was not rendered in the popup');
  await assert(await frame.locator('body').getAttribute('data-script-ran') === null,
    'A script in the stored HTML document ran inside the viewer');
  await consumeBlockedFixtureScript(s.recorder);
  // A viewport-sized frame prints one clipped page; the viewer grows it to the document.
  await popup.waitForFunction(() => {
    const viewer = document.getElementById('storedDocument');
    return viewer && viewer.getBoundingClientRect().height >= 3000;
  }, null, { timeout: 10000 });
  return popup;
}

/**
 * The fixture's script is meant to be refused, and Chromium reports that refusal as a console
 * error. Require exactly one such report from the sandboxed viewer, which proves the browser
 * blocked it, and remove only that entry so every other console problem still fails the check.
 */
async function consumeBlockedFixtureScript(recorder) {
  const blocked = entry => entry.type === 'error'
    && entry.text.startsWith("Blocked script execution in 'about:srcdoc' because the document's frame is sandboxed")
    && entry.text.includes("'allow-scripts' permission is not set");
  const started = Date.now();
  while (!recorder.consoleIssues.some(blocked) && Date.now() - started < 5000) {
    await new Promise(resolve => setTimeout(resolve, 100));
  }
  const reports = recorder.consoleIssues.filter(blocked);
  await assert(reports.length === 1,
    `Expected the sandbox to report one blocked fixture script, saw ${reports.length}`);
  recorder.consoleIssues = recorder.consoleIssues.filter(entry => !reports.includes(entry));
}

function assertFixtureRemoved(sql, documentNo) {
  if (sql.value(`SELECT COUNT(*) FROM document WHERE document_no=${documentNo}`) !== '0') {
    throw new Error('HTML document fixture was not removed');
  }
}

if (require.main === module) {
  runWorkflow('logout-broadcast', async s => {
    const { context, schedule: primary } = s;
    await assertAuthenticatedPage(primary, 'post-login page');
    const popup = await openScriptOwnedAppWindow(primary, 'script-owned popup');
    const secondPopup = await openScriptOwnedAppWindow(primary, 'second script-owned popup');
    const htmlDocument = await openStoredDocumentPopup(s);

    const tab = await context.newPage();
    await safeGoto(tab, '/provider/providercontrol', { waitUntil: 'domcontentloaded' });
    await tab.waitForURL(/provider\/(providercontrol|ViewAppointmentAdminDay)/, { timeout: 20000 });
    await assertAuthenticatedPage(tab, 'same-session tab');

    await safeGoto(primary, '/logoutPage', { waitUntil: 'domcontentloaded' });
    await Promise.all([
      waitForClosed(popup, 'script-owned popup'),
      waitForClosed(secondPopup, 'second script-owned popup'),
      waitForClosed(htmlDocument, 'standalone HTML document'),
    ]);
    const tabResult = await waitForClosedOrLoginRedirect(tab, 'same-session tab');
    await primary.waitForURL(/\/index|\/logout|login/i, { timeout: 10000 }).catch(() => {});
    console.log(`PASS logout broadcast closed script-owned windows and ${tabResult} same-session tab`);
  }, { openMaster: false });
}
