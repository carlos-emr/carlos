/* SPDX-License-Identifier: GPL-2.0-or-later */
// Exercise actual Jasper-rendered synthetic fragments from PortalBookingPromptJspIntegrationTest.
// CARLOS_PORTAL_PROMPT_RENDER_DIR points at its captured output. PORTAL_OFF_REQUESTS=1
// is the negative-control expectation on the unpatched baseline; omit it for the fix.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const { chromium } = require('playwright');
const captures = process.env.CARLOS_PORTAL_PROMPT_RENDER_DIR;
assert(captures, 'CARLOS_PORTAL_PROMPT_RENDER_DIR is required');
const fragments = {
  off: fs.readFileSync(path.join(captures, 'portal-off.html'), 'utf8'),
  enabled: fs.readFileSync(path.join(captures, 'portal-enabled.html'), 'utf8'),
};
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/portalBookingPrompt.js'));
const calls = { off: 0, enabled: 0 };
const server = http.createServer((req, res) => {
  if (req.url === '/off' || req.url === '/enabled') {
    const view = req.url.slice(1); res.setHeader('content-type', 'text/html; charset=utf-8');
    return res.end(`<!doctype html><html><body>${fragments[view]}</body></html>`);
  }
  if (req.url === '/carlos/share/javascript/csrfTokenFetch.js') {
    res.setHeader('content-type', 'text/javascript');
    return res.end('async function fetchCsrfToken(){document.querySelector(\'input[name="CSRF-TOKEN"]\').value="synthetic-token";}');
  }
  if (req.url === '/carlos/js/portalBookingPrompt.js') {
    res.setHeader('content-type', 'text/javascript'); return res.end(script);
  }
  if (req.url === '/carlos/demographic/portalBookingPrompt' && req.method === 'POST') {
    const state = req.headers['x-synthetic-view']; let body = '';
    req.on('data', chunk => { body += chunk; });
    return req.on('end', () => {
      const form = new URLSearchParams(body);
      if (form.get('method') !== 'panel' || form.get('demographicNo') !== '42') { res.writeHead(400).end(); return; }
      calls[state]++; res.setHeader('content-type', 'application/json');
      res.end(JSON.stringify({ ok: true, accountActive: true, mayCreate: true, mayWithdraw: true, prompts: [] }));
    });
  }
  res.writeHead(404).end();
});
(async () => {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const base = `http://127.0.0.1:${server.address().port}`;
  let browser;
  try {
    browser = await chromium.launch({ headless: true, ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) });
    const offContext = await browser.newContext({ extraHTTPHeaders: { 'X-Synthetic-View': 'off' } });
    const onContext = await browser.newContext({ extraHTTPHeaders: { 'X-Synthetic-View': 'enabled' } });
    const offPage = await offContext.newPage(); const enabledPage = await onContext.newPage();
    const requests = { off: [], enabled: [] };
    for (const [view, page] of [['off', offPage], ['enabled', enabledPage]]) {
      page.on('request', request => {
        if (new URL(request.url()).pathname === '/carlos/demographic/portalBookingPrompt') requests[view].push(request);
      });
    }
    await offPage.goto(`${base}/off`); // fixed loopback fixture route
    const panel = enabledPage.waitForResponse(response => response.url().endsWith('/carlos/demographic/portalBookingPrompt'));
    await enabledPage.goto(`${base}/enabled`); // fixed loopback fixture route
    await panel;
    await enabledPage.waitForFunction(() => document.querySelector('[data-portal-booking]')?.dataset.mounted === 'true');
    await offPage.waitForTimeout(500); // Keep observing the off page through the enabled control.
    assert.equal(requests.off.length, Number(process.env.PORTAL_OFF_REQUESTS || '0'), 'all off-state panel requests');
    assert.equal(requests.enabled.length, 1, 'enabled panel requests');
    assert.equal(calls.enabled, 1, 'enabled valid panel POST');
    console.log(`PASS rendered portal panel: off=${requests.off.length}, enabled=${requests.enabled.length}`);
  } finally {
    if (browser) await browser.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
