/* SPDX-License-Identifier: GPL-2.0-or-later */
// Exercise actual Jasper-rendered synthetic fragments from PortalBookingPromptJspIntegrationTest.
// CARLOS_PORTAL_PROMPT_RENDER_DIR points at its captured output. PORTAL_OFF_REQUESTS=1
// is the negative-control expectation on the unpatched baseline; omit it for the fix.
const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { launchBrowser, runCheck } = require('./lib/playwright-harness');

async function run() {
  const captures = process.env.CARLOS_PORTAL_PROMPT_RENDER_DIR;
  assert(captures, 'CARLOS_PORTAL_PROMPT_RENDER_DIR is required');
  const fragments = {
    off: fs.readFileSync(path.join(captures, 'portal-off.html')),
    enabled: fs.readFileSync(path.join(captures, 'portal-enabled.html')),
  };
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/portalBookingPrompt.js'));
  const calls = { off: 0, enabled: 0 };
  const unexpected = [];
  const requests = { off: [], enabled: [] };
  const browser = await launchBrowser({ chromePath: process.env.CHROME_PATH }, { logoutOnClose: false });
  try {
    async function fixturePage(view) {
      const context = await browser.newContext({ serviceWorkers: 'block' });
      // Intercept HTTP(S); only this fixed origin and the explicit routes below are served.
      await context.routeWebSocket('**/*', socket => { unexpected.push(socket.url()); return socket.close(); });
      await context.route('**/*', async route => {
        const request = route.request();
        const url = new URL(request.url());
        if (url.origin !== 'http://127.0.0.1:49157' || url.search || url.hash) {
          unexpected.push(request.url()); return route.abort();
        }
        if (request.method() === 'GET' && url.pathname === `/${view}`) {
          return route.fulfill({ contentType: 'text/html; charset=utf-8', body: `<!doctype html><html><body>${fragments[view]}</body></html>` });
        }
        if (request.method() === 'GET' && url.pathname === '/carlos/share/javascript/csrfTokenFetch.js') {
          return route.fulfill({ contentType: 'text/javascript', body: 'async function fetchCsrfToken(){document.querySelector(\'input[name="CSRF-TOKEN"]\').value="synthetic-token";}' });
        }
        if (request.method() === 'GET' && url.pathname === '/carlos/js/portalBookingPrompt.js') {
          return route.fulfill({ contentType: 'text/javascript', body: script });
        }
        if (request.method() === 'GET' && url.pathname === '/carlos/css/portalBookingPrompt.css') {
          return route.fulfill({ contentType: 'text/css', body: '' });
        }
        if (request.method() === 'POST' && url.pathname === '/carlos/demographic/portalBookingPrompt') {
          const form = new URLSearchParams(request.postData() || '');
          if (form.get('method') !== 'panel' || form.get('demographicNo') !== '42') return route.fulfill({ status: 400, body: '' });
          calls[view]++;
          return route.fulfill({ contentType: 'application/json', body: JSON.stringify({ ok: true, accountActive: true, mayCreate: true, mayWithdraw: true, prompts: [] }) });
        }
        unexpected.push(request.url()); return route.abort();
      });
      const page = await context.newPage();
      page.on('request', request => {
        if (new URL(request.url()).pathname === '/carlos/demographic/portalBookingPrompt') requests[view].push(request);
      });
      return page;
    }
    const offPage = await fixturePage('off');
    const enabledPage = await fixturePage('enabled');
    await offPage.goto('http://127.0.0.1:49157/off');
    const panel = enabledPage.waitForResponse(response => response.url().endsWith('/carlos/demographic/portalBookingPrompt'));
    await enabledPage.goto('http://127.0.0.1:49157/enabled');
    await panel;
    await enabledPage.waitForFunction(() => document.querySelector('[data-portal-booking]')?.dataset.mounted === 'true');
    await offPage.waitForTimeout(500); // Keep observing the off page through the enabled control.
    assert.equal(requests.off.length, Number(process.env.PORTAL_OFF_REQUESTS || '0'), 'all off-state panel requests');
    assert.equal(requests.enabled.length, 1, 'enabled panel requests');
    assert.equal(calls.enabled, 1, 'enabled valid panel POST');
    assert.deepEqual(unexpected, [], 'unexpected network requests');
  } finally {
    await browser.close();
  }
  console.log(`Rendered portal panel: off=${requests.off.length}, enabled=${requests.enabled.length}`);
  const proofPath = process.env.CARLOS_PORTAL_PROMPT_BROWSER_PROOF;
  if (proofPath) {
    fs.writeFileSync(proofPath, JSON.stringify({
      invocation: process.env.CARLOS_PORTAL_PROMPT_RENDER_INVOCATION,
      province: process.env.CARLOS_PORTAL_PROMPT_RENDER_PROVINCE,
      captures: Object.fromEntries(Object.entries(fragments)
        .map(([view, bytes]) => [view, createHash('sha256').update(bytes).digest('hex')])),
      disabledRequests: requests.off.length,
      enabledRequests: requests.enabled.length,
      enabledValidPosts: calls.enabled,
    }) + '\n', { flag: 'wx', mode: 0o600 });
  }
}

runCheck({ name: 'portal-booking-prompt-rendered', run })
  .catch(error => { console.error(error); process.exitCode = 1; });
