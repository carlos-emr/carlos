#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Browser regression checks for high-value schedule-page links.
 *
 * The script follows the same links a user sees after login, opening the
 * schedule top-nav links for Tickler, Consultations, Scratch Pad, Reports,
 * Inbox, and eDoc. It fails on unexpected HTTP errors, CARLOS error pages, and
 * severe browser JavaScript failures.
 *
 * Defaults are for the local devcontainer:
 *   node scripts/schedule-links-playwright-checks.js
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc
 *   TEST_PASSWORD=carlos2026
 *   TEST_PIN=2026
 *   TEST_PROVIDER_LAST_NAME=optional provider last-name prefix; blank lists active providers
 *   TEST_PROVIDER_SEARCH_ONLY=true to skip the pre-existing schedule-link checks
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */


const legacyHarness=require('./lib/legacy-check');
const { validateBaseUrl } = require('./lib/playwright-harness');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const h = require('./lib/playwright-harness');
const { clickOpensPopupOrNavigates } = require('./lib/playwright-ui');

const baseUrl = validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos');
const chromePath = process.env.CHROME_PATH || '';
const testUser = process.env.TEST_USER || 'carlosdoc';
const testPassword = process.env.TEST_PASSWORD || 'carlos2026';
const testPin = process.env.TEST_PIN || '2026';
const testProviderLastName = process.env.TEST_PROVIDER_LAST_NAME || '';
const testProviderSearchOnly = process.env.TEST_PROVIDER_SEARCH_ONLY === 'true';

// Mirrors org.owasp.csrfguard.TokenName; used only when the rendered name cannot be read.
const DEFAULT_CSRF_TOKEN_NAME = 'CSRF-TOKEN';

const findings = [];
const visited = [];
const recorder = h.createRecorder();

const scheduleLinks = [
  { label: 'schedule-tickler-link', selector: 'a:has(#oscar_new_tickler)', path: '/tickler/ViewTicklerMain' },
  { label: 'schedule-consultations-link', selector: 'a:has(#oscar_aged_consults)', path: '/encounter/IncomingConsultation' },
  { label: 'schedule-scratch-link', selector: "a[onclick*='/Scratch']", path: '/Scratch' },
  { label: 'schedule-report-link', selector: "a[onclick*='/report/ViewReportindex'], a[href*='/report/ViewReportindex']", path: '/report/ViewReportindex' },
  { label: 'schedule-inbox-link', selector: '#inboxLink', path: '/web/inboxhub/Inboxhub' },
  { label: 'schedule-edoc-link', selector: "a[onclick*='/documentManager/ViewDocumentReport'], a[href*='/documentManager/ViewDocumentReport']", path: '/documentManager/ViewDocumentReport' },
];

function appUrl(appPath, search = '') {
  if (!appPath.startsWith('/') || appPath.startsWith('//')) {
    throw new Error(`Application path must be root-relative, got ${appPath}`);
  }
  const url = new URL(baseUrl.href);
  url.pathname = `${baseUrl.pathname}${appPath}`.replace(/\/{2,}/g, '/');
  url.search = search;
  return url.toString();
}

function safeGoto(page, appPath, options, search = '') {
  return page.goto(appUrl(appPath, search), options); // nosemgrep // NOSONAR - appUrl validates local-only BASE_URL and root-relative paths.
}

function isExpectedMissingAsset(status, responseUrl) {
  return status === 404 && (/\/imageRenderingServlet\?/.test(responseUrl) || /\/favicon\.ico$/.test(responseUrl));
}

function isExpectedConsoleNoise(message) {
  const text = message.text();
  return /Content Security Policy.*report-only/i.test(text)
    || /Master token \[CSRF-TOKEN\]/.test(text)
    || /Hidden token fields .* were updated with new token value/.test(text);
}

function isSevereConsoleMessage(message) {
  if (isExpectedConsoleNoise(message)) {
    return false;
  }
  const text = message.text();
  if (message.type() === 'error') {
    return !/imageRenderingServlet\?|favicon\.ico/i.test(text);
  }
  return /(ReferenceError|TypeError|SyntaxError|DataTable is not a function|redeclaration|Cannot read|Cannot set)/i.test(text);
}

function wirePage(page, label) {
  h.wireStrictPage(page, label, recorder, { baseline: [] });
  page.on('response', (response) => {
    const responseUrl = response.url();
    const status = response.status();
    if (status >= 400 && !isExpectedMissingAsset(status, responseUrl)) {
      findings.push({ label, type: 'http', status, url: responseUrl });
    }
  });
  page.on('console', (message) => {
    if (isSevereConsoleMessage(message)) {
      findings.push({ label, type: `console:${message.type()}`, text: message.text(), location: message.location() });
    }
  });
  page.on('pageerror', (error) => {
    findings.push({ label, type: 'pageerror', text: error.stack || error.message });
  });
}

async function assertNoErrorPage(page, label) {
  const bodyText = await page.locator('body').innerText().catch(() => '');
  if (/CARLOS has encountered an unexpected error|HTTP Status 500|Exception Report/i.test(bodyText)) {
    findings.push({
      label,
      type: 'error-page',
      url: page.url(),
      body: bodyText.replace(/\s+/g, ' ').slice(0, 500),
    });
  }
}

async function login(context) {
  const page = await context.newPage();
  wirePage(page, 'schedule');
  await safeGoto(page, '/', { waitUntil: 'domcontentloaded', timeout: 30000 });
  await page.locator('#username').fill(testUser);
  await page.locator('#password').fill(testPassword);
  await page.locator('#pin').fill(testPin);
  await Promise.all([
    page.waitForURL(/providercontrol/, { timeout: 30000 }),
    page.locator('input[type="submit"], button[type="submit"]').first().click(),
  ]);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  visited.push({ label: 'schedule', url: page.url() });
  await assertNoErrorPage(page, 'schedule');
  return page;
}

async function clickScheduleLink(context, schedulePage, linkSpec) {
  const locator = schedulePage.locator(linkSpec.selector).first();
  // Wait for the link to attach rather than reading count() once: selecting a provider
  // reloads the schedule window, and its navigation commits (URL updates) before the body
  // renders, so an immediate count() races the reload and reports every link missing.
  try {
    await locator.waitFor({ state: 'attached', timeout: 15000 });
  } catch {
    findings.push({ label: linkSpec.label, type: 'missing-user-link', selector: linkSpec.selector });
    return;
  }

  // Focused schedule navigation uses the current tab; legacy navigation opens
  // popups. The old fallback inspected the last context page (often Scratch),
  // allowing Report/Inbox/eDoc to pass without judging their actual destination.
  const onPopup = popup => wirePage(popup, linkSpec.label);
  const scheduleUrl = new URL(schedulePage.url());
  const scheduleLocation = new URL(appUrl('/provider/providercontrol'));
  if (scheduleUrl.origin !== scheduleLocation.origin || scheduleUrl.pathname !== scheduleLocation.pathname) {
    throw new Error('Schedule navigation started outside the expected application view');
  }
  context.on('page', onPopup);
  let outcome;
  try {
    outcome = await clickOpensPopupOrNavigates(schedulePage, locator,
      { context, label: linkSpec.label, timeout: 30000, checkErrorPage: false });
    const targetPage = outcome.page;
    visited.push({ label: linkSpec.label, url: targetPage.url() });
    await assertNoErrorPage(targetPage, linkSpec.label);
    const expected = `${baseUrl.pathname}${linkSpec.path}`;
    if (new URL(targetPage.url()).pathname !== expected) {
      findings.push({ label: linkSpec.label, type: 'unexpected-destination',
        path: new URL(targetPage.url()).pathname, expected });
    }
  } finally {
    context.off('page', onPopup);
    if (outcome && outcome.isPopup && !outcome.page.isClosed()) await outcome.page.close();
    if (outcome && !outcome.isPopup) {
      // Reopen the observed schedule address with GET; history may otherwise
      // replay the provider-selection POST that produced the schedule.
      await safeGoto(schedulePage, '/provider/providercontrol',
        { waitUntil: 'domcontentloaded', timeout: 30000 }, scheduleUrl.search);
      await schedulePage.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    }
  }
}

/**
 * Select a provider through its popup and verify the matching POST and CSRF token.
 * Observe the response before the successful preference page closes itself.
 * @param {import('playwright').BrowserContext} context The owned browser context.
 * @param {import('playwright').Page} schedulePage The authenticated schedule opener.
 * @returns {Promise<void>} Resolves after recording any failures and settling the opener.
 */
async function selectProviderFromLastNameSearch(context, schedulePage) {
  const searchInput = schedulePage.locator('form[name="findprovider"] input[name="providername"]');
  if (!await searchInput.count()) {
    findings.push({ label: 'schedule-provider-search', type: 'missing-search-input' });
    return;
  }

  // The preference response refreshes the opener and closes its own popup.
  // Capture the response event before selection; request.response() can race
  // that normal close once the click has settled.
  const providerResponsePromise = context.waitForEvent('response', {
    predicate: response => response.request().method() === 'POST'
      && /\/provider\/ViewProviderUpdatePreference(?:\?|$)/.test(response.url()),
    timeout: 30000,
  }).catch(() => null);
  const requestPromise = context.waitForEvent('request', {
    predicate: (request) => request.method() === 'POST'
      && /\/provider\/ViewProviderUpdatePreference(?:\?|$)/.test(request.url()),
    timeout: 30000,
  }).catch(() => null);
  const providerSearchPath = new URL(appUrl('/provider/ViewReceptionistFindProvider')).pathname;
  const tokenNamePromise = context.waitForEvent('response', {
    predicate: (response) => response.request().resourceType() === 'document'
      && response.status() === 200
      && new URL(response.url()).pathname === providerSearchPath,
    timeout: 30000,
  }).then((response) => response.text())
    .then((html) => {
      const match = /id="providerSelectionCsrfToken"[^>]*\sname="([^"]+)"/.exec(html);
      return match ? match[1] : null;
    })
    .catch(() => null);
  const popupPromise = context.waitForEvent('page', { timeout: 10000 }).catch(() => null);
  await searchInput.fill(testProviderLastName);
  await searchInput.press('Enter');
  const resultPage = await popupPromise;
  if (!resultPage) {
    findings.push({ label: 'schedule-provider-search', type: 'missing-search-popup' });
    return;
  }
  wirePage(resultPage, 'schedule-provider-search');

  // The initial about:blank popup can already be loaded. Wait for the search document
  // before clicking a row, while still accepting an automatic single-result POST.
  const resultLoadedPromise = resultPage.waitForURL(url => url.pathname === providerSearchPath,
    { waitUntil: 'domcontentloaded', timeout: 30000 })
    .then(() => true)
    .catch(() => false);
  let providerRequest = await Promise.race([
    requestPromise,
    resultLoadedPromise.then(() => null),
  ]);
  if (!providerRequest) {
    const resultLoaded = await resultLoadedPromise;
    if (resultLoaded) {
      await resultPage.locator('a[onclick*="selectProvider("], a[data-on-click="provider.selectFound"]').first()
        .click({ timeout: 5000 })
        .catch(() => {});
    }
    providerRequest = await requestPromise;
    if (!providerRequest && !resultLoaded) {
      findings.push({ label: 'schedule-provider-search', type: 'search-popup-load-failure' });
    }
  }

  if (!providerRequest) {
    if (!findings.some((finding) => finding.label === 'schedule-provider-search'
        && finding.type === 'search-popup-load-failure')) {
      findings.push({ label: 'schedule-provider-search', type: 'missing-provider-result' });
    }
    await resultPage.close();
    return;
  }
  const response = await providerResponsePromise;
  if (response && response.request() !== providerRequest) {
    throw new Error('Provider selection response belongs to a different request');
  }
  const requestBody = providerRequest.postData() || '';

  // The page event is emitted only after the initial response starts loading, and every
  // selection navigates the popup by submitting the generated form. The context response
  // wait above is therefore registered before the search and preserves the result HTML.
  const capturedTokenName = await tokenNamePromise;
  const observedTokenName = capturedTokenName
    || await resultPage.locator('#providerSelectionCsrfToken')
      .getAttribute('name', { timeout: 2000 })
      .catch(() => null);
  if (!observedTokenName) {
    findings.push({ label: 'schedule-provider-search', type: 'csrf-token-name-unresolved' });
  }
  const tokenName = observedTokenName || DEFAULT_CSRF_TOKEN_NAME;

  visited.push({
    label: 'schedule-provider-search',
    url: providerRequest.url(),
    status: response ? response.status() : null,
  });
  if (!response) {
    findings.push({ label: 'schedule-provider-search', type: 'provider-post-no-response' });
  } else if (response.status() >= 400
      && !isExpectedMissingAsset(response.status(), response.url())
      && !findings.some((finding) => finding.label === 'schedule-provider-search'
        && finding.type === 'http' && finding.url === response.url())) {
    findings.push({
      label: 'schedule-provider-search',
      type: 'http',
      status: response.status(),
      url: response.url(),
    });
  }
  if (!new URLSearchParams(requestBody).get(tokenName)) {
    findings.push({ label: 'schedule-provider-search', type: 'missing-csrf-token', tokenName });
  }
  // Response headers can arrive while the search document is still current. Wait for
  // the POST document and its scripts before closing any popup left open (e.g. an error).
  if (response && !resultPage.isClosed()) {
    await resultPage.waitForURL(providerRequest.url(), { waitUntil: 'domcontentloaded', timeout: 30000 })
      .catch(error => { if (!resultPage.isClosed()) throw error; });
  }
  if (!resultPage.isClosed()) {
    await assertNoErrorPage(resultPage, 'schedule-provider-search');
    await resultPage.close();
  }
  // The successful preference page refreshes the MAIN schedule window before
  // closing itself, so schedulePage may still be mid-reload. Wait for that reload
  // to settle before the caller asserts the schedule nav links — otherwise every link
  // check races a torn-down DOM and reports a false "missing-user-link".
  await schedulePage.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
}

legacyHarness.runLegacyCheck('schedule-links',async context=>{
  await (async({cancellation})=>{
  const launchOptions = {
    headless: true,
    args: ['--no-sandbox', '--disable-dev-shm-usage'],
  };
  if (chromePath) {
    launchOptions.executablePath = chromePath;
  }

  const browser = await chromium.launch({...(launchOptions),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
  try {
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1440, height: 1000 } });
    cancellation?.throwIfCancelled();
    context.on('page', page => h.wireStrictPage(page, 'schedule-links-page', recorder, { baseline: [] }));
    const schedulePage = await login(context);
    cancellation?.throwIfCancelled();

    await selectProviderFromLastNameSearch(context, schedulePage);
    cancellation?.throwIfCancelled();

    if (!testProviderSearchOnly) {
      for (const linkSpec of scheduleLinks) {
        await clickScheduleLink(context, schedulePage, linkSpec);
    cancellation?.throwIfCancelled();
      }
    }

    console.log(JSON.stringify({ visited, findings }, null, 2));

    const blockingFindings = findings.filter((finding) => finding.type !== 'dialog');
    if (blockingFindings.length) {
      throw new Error(`schedule link browser check found ${blockingFindings.length} issue(s)`);
    }
    h.assertStrictPage(recorder);

    console.log(testProviderSearchOnly
      ? 'PASS schedule provider search submitted a CSRF-protected selection'
      : 'PASS schedule links rendered without HTTP or browser console failures');
  } finally {
    await browser.close();
  }
})(context).catch((error) => {
  console.error('FAIL schedule link Playwright check');
  console.error(error.stack || error.message);
  console.error(JSON.stringify(h.buildFailureDetails(recorder), null, 2));
  {process.exitCode=1;return;}
});
});
