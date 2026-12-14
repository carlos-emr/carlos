/* SPDX-License-Identifier: GPL-2.0-or-later */
/* Browser checks use the actual shared panel markup/JS with synthetic API fixtures.
 * Java tests verify action access/account boundaries; targeted JSPC verifies both host views.
 * Run: HEAVY_SLOTS=1 heavy node scripts/portal-booking-prompt-playwright-checks.js
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const { chromium } = require('playwright');
const root = path.join(__dirname, '..');
const labels = Object.fromEntries(fs.readFileSync(path.join(root, 'src/main/resources/oscarResources_en.properties'), 'utf8')
  .split('\n').filter(line => line.startsWith('portal.booking.')).map(line => {
    const split = line.indexOf('='); return [line.slice(0, split), line.slice(split + 1)];
  }));
const escape = value => value.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;'); // nosemgrep: javascript.audit.detect-replaceall-sanitization.detect-replaceall-sanitization -- Test-only: escapes this repo's own English label file into a synthetic fixture page; no user input reaches it.
function markup(appointment, readOnly = false, lateCsrf = false, rejectCsrf = false) {
  let html = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/demographic/portalBookingPrompt.jsp'), 'utf8');
  html = html.slice(html.indexOf('<section'), html.indexOf('</section>') + 10);
  if (readOnly) {
    html = html.replace(/<% if \(portalMayCreate\) \{ %>[\s\S]*?<% } %>/, '')
      .replace(/<% if \(portalMayWrite\) \{ %>[\s\S]*?<% } %>/, '');
  }
  html = html.replace(/<fmt:message key="([^"]+)" var="[^"]+"\/>/g, '')
    .replace(/\$\{carlos:forHtmlAttribute\(portalBookingCloseLabel\)\}/, escape(labels['portal.booking.close']))
    .replace(/<fmt:message key="([^"]+)"\/>/g, (_, key) => escape(labels[key]))
    .replace(/data-actor="[^\n]*"/, 'data-actor="999998"')
    .replace(/data-patient="[^"]*"/, 'data-patient="123"')
    .replace(/data-patient-input="[^\n]*"/, `data-patient-input="${appointment ? '#demographic_no' : ''}"`)
    .replace(/data-endpoint="[^\n]*"/, 'data-endpoint="/demographic/portalBookingPrompt"')
    .replace(/<%[\s\S]*?%>/g, '');
  // lateCsrf: like csrf-token.jspf, the token arrives after DOMContentLoaded, and the panel script is
  // deferred as on the real pages, so it runs before that.
  // rejectCsrf: the bootstrap's fetch fails, but another form on the page already carries the token.
  const csrf = rejectCsrf
    ? '<input type="hidden" name="CSRF-TOKEN" value=""><form method="post"><input type="hidden" name="CSRF-TOKEN" value="synthetic-csrf"></form>'
      + '<script>window.csrfTokenReady = null; document.addEventListener("DOMContentLoaded", function () {'
      + 'window.csrfTokenReady = Promise.reject(new Error("fetch failed")); window.csrfTokenReady.catch(function () {}); });</script>'
    : lateCsrf
    ? '<input type="hidden" name="CSRF-TOKEN" value=""><script>window.csrfTokenReady = null;'
      + 'document.addEventListener("DOMContentLoaded", function () { window.csrfTokenReady = new Promise(function (resolve) {'
      + 'setTimeout(function () { document.querySelector(\'input[name="CSRF-TOKEN"]\').value = "synthetic-csrf"; resolve(); }, 300); }); });'
      + '</script>'
    : '<input type="hidden" name="CSRF-TOKEN" value="synthetic-csrf">';
  return '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">'
    + '<link rel="stylesheet" href="/panel.css">' + csrf
    + (appointment ? '<input id="demographic_no" value="123" readonly><input id="keyword" value="Synthetic Patient">' : '')
    + html + (lateCsrf || rejectCsrf ? '<script defer src="/panel.js"></script>' : '<script src="/panel.js"></script>');
}
function prompt(id = 7, state = 'sent') {
  return { id, state, urgency: 'routine', appointmentType: 'follow_up', createdAt: '2026-10-01T12:00:00Z',
    readAt: state === 'read' ? '2026-10-01T13:00:00Z' : null };
}
async function main() {
  let active = true, readOnly = false, outage = false, loseCreate = false, loseWithdraw = false;
  let malformed = false, refuseCreate = false, createBadRequest = false;
  // Offering open times (#3850): what the panel says about it (null: an older panel with no such part),
  // the providers the server lists, and why a create with times is refused.
  let offering = null, providersList = [], providersOutage = false, offerRefusal = null;
  let prompts = [], notifications = 0, calls = [];
  const operations = new Map();
  // Provider lookups for these window lengths are answered only once the scenario releases them.
  const providersHeld = new Map();
  const server = http.createServer(async (req, res) => {
    if (req.url === '/panel.js' || req.url === '/panel.css') {
      const type = req.url.endsWith('.js') ? 'js' : 'css';
      res.setHeader('Content-Type', type === 'js' ? 'text/javascript' : 'text/css');
      res.end(fs.readFileSync(path.join(root, `src/main/webapp/${type}/portalBookingPrompt.${type}`))); return;
    }
    if (['/master', '/appointment', '/master-late-csrf', '/master-reject-csrf'].includes(req.url)) {
      res.setHeader('Content-Type', 'text/html');
      res.end(markup(req.url === '/appointment', readOnly, req.url === '/master-late-csrf', req.url === '/master-reject-csrf')); return;
    }
    if (req.url !== '/demographic/portalBookingPrompt') { res.writeHead(404).end(); return; }
    let raw = ''; for await (const chunk of req) { raw += chunk; }
    const params = Object.fromEntries(new URLSearchParams(raw)); calls.push(params);
    assert.equal(req.method, 'POST'); assert.equal(req.headers['csrf-token'], 'synthetic-csrf');
    assert.equal(params.demographicNo, '123');
    res.setHeader('Content-Type', 'application/json');
    if (outage) { res.writeHead(503).end('{"ok":false}'); return; }
    let body;
    if (params.method === 'panel') {
      body = { ok: true, accountActive: active, mayCreate: !readOnly, mayWithdraw: !readOnly, prompts };
      if (offering && !readOnly) { body.offering = offering; }
      if (malformed) { delete body.accountActive; }
    } else if (params.method === 'providers') {
      if (providersOutage) { res.writeHead(503).end('{"ok":false}'); return; }
      await providersHeld.get(params.offerWithinDays);
      // A one-day window has no bookable time for anyone: the list is empty.
      body = { ok: true, codesConfigured: !!offering && offering.codesConfigured,
        providers: params.offerWithinDays === '1' ? [] : providersList };
    } else if (params.method === 'create') {
      if (refuseCreate) { res.writeHead(404).end('{"ok":false,"code":"portal_account_inactive"}'); return; }
      if (createBadRequest) { res.writeHead(400).end('{"ok":false}'); return; }
      if (params.offerFrom && offerRefusal) {
        res.writeHead(409).end(JSON.stringify({ ok: false, reason: offerRefusal, message: 'refused' })); return;
      }
      const created = !operations.has(params.operationId);
      if (created) {
        const item = { ...prompt(), urgency: params.urgency, appointmentType: params.appointmentType };
        operations.set(params.operationId, item); prompts = [item]; notifications++;
      }
      body = { ok: true, created, prompt: operations.get(params.operationId),
        offeredTimes: params.offerFrom ? Number(params.offerCount) : 0 };
      if (loseCreate) { loseCreate = false; res.writeHead(502).end('{"ok":false}'); return; }
    } else if (params.method === 'withdraw') {
      prompts = prompts.map(item => item.id === Number(params.promptId) ? { ...item, state: 'withdrawn' } : item);
      body = { ok: true, prompt: prompts.find(item => item.id === Number(params.promptId)) };
      if (loseWithdraw) { loseWithdraw = false; res.writeHead(502).end('{"ok":false}'); return; }
    } else { res.writeHead(400).end(); return; }
    res.end(JSON.stringify(body));
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const url = `http://127.0.0.1:${server.address().port}`;
  // Every navigation goes through here: the origin is this script's own loopback fixture server and
  // each route is a fixed literal, so no user-controlled value can reach goto.
  const visit = (target, route) => target.goto(url + route); // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- loopback fixture origin plus fixed literal routes
  const browser = await chromium.launch({ headless: true, ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) });
  const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await context.newPage();
  const errors = []; page.on('pageerror', error => errors.push(error.message));
  const status = page.locator('[data-role="status"]');
  const send = page.locator('[data-role="send"]');
  // The controls are in a dialog opened from the box; every check works with it open, so a hidden
  // control is hidden by the panel's own rules, not because the dialog is shut.
  const openDialog = async () => {
    await page.locator('[data-role="open"]').waitFor({ state: 'visible' });
    if (!(await page.locator('[data-role="dialog"]').evaluate(dialog => dialog.open))) {
      await page.locator('[data-role="open"]').click();
    }
  };
  const waitReady = () => openDialog().then(() => send.waitFor({ state: 'visible' }))
    .then(() => page.waitForFunction(() => !document.querySelector('[data-role="send"]').disabled));
  try {
    await visit(page, '/master'); await waitReady();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('confirmed'));
    assert.equal(notifications, 1); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.match(await page.locator('[data-role="prompts"]').innerText(), /Unread/);
    console.log('PASS active master control, CSRF, confirmation and mobile layout');
    // The box on the page sums the requests up; closing the dialog returns to its button.
    assert.match(await page.locator('[data-role="summary"]').innerText(), /^Last: Follow-up · Routine · .+ · Sent · Unread$/);
    assert.equal(await page.locator('[data-role="openCount"]').innerText(), 'Open requests: 1');
    await page.locator('.portal-booking-dialog-footer [data-role="close"]').click();
    assert.equal(await page.locator('[data-role="dialog"]').evaluate(dialog => dialog.open), false);
    assert.equal(await page.evaluate(() => document.activeElement.dataset.role), 'open');
    await openDialog();
    assert.equal(await page.evaluate(() => !!document.activeElement.closest('[data-role="dialog"]')), true);
    await page.keyboard.press('Escape');
    assert.equal(await page.locator('[data-role="dialog"]').evaluate(dialog => dialog.open), false);
    assert.equal(await page.evaluate(() => document.activeElement.dataset.role), 'open');
    await openDialog();
    console.log('PASS box summary, open count, focus into the dialog, and closing it by button or Escape');
    // The box names the newest request, whatever the list order, and counts only open ones.
    prompts = [{ ...prompt(5, 'withdrawn'), createdAt: '2026-09-20T12:00:00Z' },
      { ...prompt(6, 'read'), appointmentType: 'lab_review', createdAt: '2026-10-05T12:00:00Z' },
      { ...prompt(4, 'choice_pending'), createdAt: '2026-09-25T12:00:00Z' }];
    await page.locator('[data-role="refresh"]').click();
    await page.waitForFunction(() => document.querySelector('[data-role="summary"]').textContent.includes('Lab review'));
    assert.match(await page.locator('[data-role="summary"]').innerText(), /^Last: Lab review · Routine · .+ · Read$/);
    assert.equal(await page.locator('[data-role="openCount"]').innerText(), 'Open requests: 2');
    console.log('PASS box picks the newest of several requests and counts the open ones');
    prompts = [prompt(7, 'read')]; await page.locator('[data-role="refresh"]').click();
    await page.waitForFunction(() => document.querySelector('[data-role="prompts"]').textContent.includes('Read'));
    assert.match(await page.locator('[data-role="prompts"]').innerText(), /Read/);
    console.log('PASS read status');
    loseCreate = true; await page.selectOption('[data-role="urgency"]', 'soon');
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    const first = calls.filter(call => call.method === 'create').at(-1);
    assert.match(await page.locator('[data-role="note"]').innerText(), /could not be confirmed/);
    assert.equal(await page.locator('[data-role="urgency"]').isDisabled(), true);
    await page.reload(); await openDialog(); await waitReady(); assert.match(await send.innerText(), /same request/);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('confirmed'));
    const retry = calls.filter(call => call.method === 'create').at(-1);
    assert.equal(retry.operationId, first.operationId); assert.equal(retry.urgency, 'soon'); assert.equal(notifications, 2);
    console.log('PASS lost-response retry keeps identity and choices across reload, one notification');
    loseCreate = true; await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    const bookedRequest = calls.filter(call => call.method === 'create').at(-1);
    const bookedPrompt = { ...operations.get(bookedRequest.operationId), state: 'booked' };
    operations.set(bookedRequest.operationId, bookedPrompt); prompts = [bookedPrompt];
    const noticesBeforeRetry = notifications;
    await page.reload(); await waitReady(); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('confirmed')
      && document.querySelector('[data-role="prompts"]').textContent.includes('Booked'));
    assert.equal(calls.filter(call => call.method === 'create').at(-1).operationId, bookedRequest.operationId);
    assert.equal(notifications, noticesBeforeRetry);
    assert.match(await status.innerText(), /Check its current status below/);
    assert.doesNotMatch(await status.innerText(), /No appointment has been booked/);
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    console.log('PASS booked retry confirms original request without a false booking claim or new notification');
    for (const state of ['declined_all', 'expired', 'booked', 'choice_pending', 'withdrawn']) {
      prompts = [prompt(7, state)];
      await page.locator('[data-role="refresh"]').click();
      await page.waitForFunction(label => document.querySelector('[data-role="summary"]').textContent.includes(label),
        labels['portal.booking.state.' + state]);
      const expected = ['declined_all', 'expired'].includes(state);
      for (const role of ['summary', 'prompts']) {
        assert.equal((await page.locator(`[data-role="${role}"]`).innerText())
          .includes(labels['portal.booking.reviewFollowUp']), expected, `${state} ${role}`);
      }
    }
    console.log('PASS staff review hint only for declined or expired prompts, in summary and table');
    for (const state of ['choice_pending', 'declined_all', 'booked', 'expired']) {
      prompts = [prompt(7, state)]; await page.locator('[data-role="refresh"]').click();
      const withdraw = page.locator('[data-role="prompts"] button'); await withdraw.waitFor();
      await withdraw.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('withdrawn'));
      assert.equal(prompts[0].state, 'withdrawn'); assert.equal(await withdraw.count(), 0);
    }
    console.log('PASS withdrawal across supported non-withdrawn states');
    prompts = [prompt()]; loseWithdraw = true; await page.locator('[data-role="refresh"]').click();
    const withdraw = page.locator('[data-role="prompts"] button'); await withdraw.waitFor(); await withdraw.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('withdrawal could not'));
    assert.equal(await withdraw.isDisabled(), true);
    assert.match(await page.locator('[data-role="note"]').innerText(), /withdrawal could not/);
    await page.locator('[data-role="refresh"]').click();
    await page.waitForFunction(() => !document.querySelector('[data-role="prompts"] button'));
    assert.equal(await page.locator('[data-role="note"]').isHidden(), true);
    console.log('PASS uncertain withdrawal requires refreshed status');
    active = false; await page.reload(); await openDialog(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('not active'));
    assert.equal(await page.locator('[data-role="create"]').isHidden(), true);
    assert.match(await page.locator('[data-role="note"]').innerText(), /not active/);
    console.log('PASS inactive account hides create, and the box says so');
    active = true; outage = true; await page.reload(); await openDialog(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be checked'));
    assert.equal(await page.locator('[data-role="create"]').isHidden(), true);
    console.log('PASS outage does not appear as inactive account');
    outage = false; malformed = true; await page.reload(); await openDialog(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be checked'));
    assert.equal(await page.locator('[data-role="create"]').isHidden(), true); malformed = false;
    console.log('PASS missing eligibility fails closed');
    loseCreate = true; await page.reload(); await openDialog(); await waitReady(); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    active = false; await page.reload(); await openDialog();
    await page.waitForFunction(() => { const text = document.querySelector('[data-role="status"]').textContent;
      return text.includes('could not be confirmed') && text.includes('not active'); });
    assert.equal(await page.locator('[data-role="create"]').isHidden(), true);
    console.log('PASS unconfirmed request with an inactive account shows both');
    active = true; outage = true; await page.reload(); await openDialog();
    await page.waitForFunction(() => { const text = document.querySelector('[data-role="status"]').textContent;
      return text.includes('could not be confirmed') && text.includes('could not be checked'); });
    console.log('PASS unconfirmed request during an outage shows both');
    outage = false; const notified = notifications; await page.reload(); await openDialog(); await waitReady();
    assert.match(await send.innerText(), /same request/); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    assert.equal(notifications, notified); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    console.log('PASS unconfirmed request retried once the portal is back, no second notice');
    await page.reload(); await openDialog(); await waitReady(); refuseCreate = true; active = false; await send.click();
    await page.waitForFunction(() => { const text = document.querySelector('[data-role="status"]').textContent;
      return text.includes('was not sent') && text.includes('not active'); });
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.equal(await page.locator('[data-role="create"]').isHidden(), true);
    refuseCreate = false; active = true;
    console.log('PASS a refused first attempt drops its retry identity and says it was not sent');
    loseCreate = true; await page.reload(); await openDialog(); await waitReady(); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    const unconfirmed = calls.filter(call => call.method === 'create').at(-1).operationId;
    await page.reload(); await openDialog(); await waitReady();
    refuseCreate = true; await send.click();
    await page.waitForFunction(() => !document.querySelector('[data-role="send"]').disabled
      && document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    assert.equal(JSON.parse(await page.evaluate(() => sessionStorage.getItem('portal.booking.pending:999998:123'))).operationId, unconfirmed);
    refuseCreate = false; const noticesBefore = notifications; await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    assert.equal(calls.filter(call => call.method === 'create').at(-1).operationId, unconfirmed);
    assert.equal(notifications, noticesBefore);
    console.log('PASS a refusal after an unconfirmed attempt (and a reload) keeps the identity; no second notice');
    // A page that died mid-send leaves its entry in storage; a refusal of the retry must keep it.
    const stranded = '0f8d2c1e-5b7a-4c3d-9e1f-2a3b4c5d6e7f';
    await page.evaluate(id => sessionStorage.setItem('portal.booking.pending:999998:123',
      JSON.stringify({ operationId: id, urgency: 'routine', appointmentType: 'follow_up' })), stranded);
    await page.reload(); await openDialog(); await waitReady(); refuseCreate = true; await send.click();
    await page.waitForFunction(() => !document.querySelector('[data-role="send"]').disabled
      && document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    assert.doesNotMatch(await status.innerText(), /was not sent/);
    assert.equal(JSON.parse(await page.evaluate(() => sessionStorage.getItem('portal.booking.pending:999998:123'))).operationId, stranded);
    refuseCreate = false; await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    assert.equal(calls.filter(call => call.method === 'create').at(-1).operationId, stranded);
    console.log('PASS a stored entry from an interrupted page is kept when its retry is refused');
    await visit(page, '/master-late-csrf'); await openDialog();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('shown below'));
    await waitReady(); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    console.log('PASS waits for the page CSRF bootstrap on first load');
    await visit(page, '/master-reject-csrf'); await openDialog();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('shown below'));
    console.log('PASS a failed CSRF bootstrap falls back to a token already on the page');
    const plain = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const plainPage = await plain.newPage(); plainPage.on('pageerror', error => errors.push(error.message));
    await plainPage.addInitScript(() => { delete Crypto.prototype.randomUUID; });
    await visit(plainPage, '/master');
    await plainPage.locator('[data-role="open"]').click();
    await plainPage.locator('[data-role="send"]').waitFor({ state: 'visible' });
    await plainPage.waitForFunction(() => !document.querySelector('[data-role="send"]').disabled);
    await plainPage.locator('[data-role="send"]').click();
    await plainPage.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    assert.match(calls.filter(call => call.method === 'create').at(-1).operationId, /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    await plain.close();
    console.log('PASS operation IDs without randomUUID (plain HTTP) are random version-4 UUIDs');
    readOnly = true; prompts = [prompt()]; await page.reload(); await openDialog();
    await page.waitForFunction(() => document.querySelector('[data-role="prompts"]').textContent.includes('Unread'));
    assert.equal(await send.count(), 0); assert.equal(await page.locator('[data-role="prompts"] button').count(), 0); readOnly = false;
    console.log('PASS read-only fixture shows history with no mutations');
    await visit(page, '/appointment'); await waitReady();
    let before = calls.filter(call => call.method === 'create').length;
    await page.evaluate(() => { document.getElementById('demographic_no').value = '456'; });
    await send.click(); assert.match(await status.innerText(), /Save and reopen/);
    assert.equal(calls.filter(call => call.method === 'create').length, before);
    console.log('PASS programmatic patient switch blocks mutation without native events');
    await page.reload(); await openDialog(); await waitReady();
    // The open dialog makes the form behind it inert: staff close it, edit the patient, reopen.
    await page.locator('.portal-booking-dialog-footer [data-role="close"]').click();
    await page.fill('#keyword', 'Other patient');
    assert.match(await page.locator('[data-role="summary"]').innerText(), /Save and reopen/);
    assert.equal(await page.locator('[data-role="openCount"]').isHidden(), true);
    await openDialog();
    assert.equal(await page.locator('[data-role="create"]').isHidden(), true);
    assert.match(await status.innerText(), /Save and reopen/);
    assert.equal(calls.filter(call => call.method === 'create').length, before);
    console.log('PASS unresolved free-text patient edit disables controls');
    await page.reload(); await openDialog(); await waitReady();
    await page.evaluate(() => { document.getElementById('keyword').value = 'Autocomplete preview'; });
    await send.click(); assert.match(await status.innerText(), /Save and reopen/);
    assert.equal(calls.filter(call => call.method === 'create').length, before);
    console.log('PASS autocomplete name preview blocks stale-patient mutation');
    await page.reload(); await openDialog(); await waitReady();
    await page.evaluate(() => { sessionStorage.setItem('portal.booking.pending:999998:123',
      JSON.stringify({ operationId: 'x', urgency: 'routine', appointmentType: 'follow_up' })); });
    await page.reload(); await openDialog(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('cannot retain'));
    assert.equal(await send.isDisabled(), true);
    assert.doesNotMatch(await status.innerText(), /could not be confirmed/);
    console.log('PASS corrupt pending storage refuses fresh identity');
    // ---- Offering open times with the request (#3850): the provider list the server builds, the
    // window and count, the clinic's one visit mode shown read-only, and each refusal said as itself.
    const until = async condition => {
      for (let attempt = 0; attempt < 100; attempt++) {
        if (condition()) { return; }
        await new Promise(resolve => setTimeout(resolve, 50));
      }
      assert.fail('timed out waiting for the page');
    };
    const offerBox = page.locator('[data-role="offer"]');
    const offerToggle = page.locator('[data-role="offerToggle"]');
    const offerNote = page.locator('[data-role="offerNote"]');
    const offerProvider = page.locator('[data-role="offerProvider"]');
    const creates = () => calls.filter(call => call.method === 'create');
    const providerCalls = () => calls.filter(call => call.method === 'providers');
    const mayOffer = { mayOffer: true, codesConfigured: true, syncEnabled: true, visitMode: 'phone', visitModes: ['phone'],
      defaultWithinDays: 14,
      maxWithinDays: 92, maxAfterDays: 365, defaultCount: 4, maxCount: 8 };
    const fresh = async () => {
      await page.evaluate(() => sessionStorage.clear());
      await page.reload(); await openDialog(); await waitReady();
    };
    const listed = count => page.waitForFunction(
      expected => document.querySelector('[data-role="offerProvider"]').options.length === expected, count);
    providersList = [{ providerNo: '101', name: 'Alpha, Ann' }, { providerNo: '102', name: 'Zeta, Zoe' }];
    offering = mayOffer; await fresh();
    assert.equal(await offerBox.isVisible(), true);
    assert.equal(await page.locator('[data-role="offerFields"]').isHidden(), true);
    await offerToggle.check(); await listed(3);
    assert.equal(providerCalls().at(-1).offerAfterDays, '0'); assert.equal(providerCalls().at(-1).offerWithinDays, '14');
    assert.equal(await send.isDisabled(), true);
    assert.match(await page.locator('[data-role="offerMode"]').innerText(), /shown to the patient as: By phone/);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    await offerProvider.selectOption('101'); assert.equal(await send.isDisabled(), false);
    if (process.env.PORTAL_BOOKING_OFFER_SCREENSHOT) {
      await page.screenshot({ path: process.env.PORTAL_BOOKING_OFFER_SCREENSHOT, fullPage: true });
    }
    await page.fill('[data-role="offerWithin"]', '7');
    await until(() => providerCalls().at(-1).offerWithinDays === '7');
    await listed(3); assert.equal(await offerProvider.inputValue(), '101');
    await page.fill('[data-role="offerCount"]', '3'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request: 3'));
    assert.deepEqual([creates().at(-1).offerFrom, creates().at(-1).offerAfterDays, creates().at(-1).offerWithinDays,
      creates().at(-1).offerCount], ['101', '0', '7', '3']);
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    console.log('PASS offering times: server-built provider list, window, count, the clinic mode read-only, one request');
    offerRefusal = 'no_open_times'; await fresh(); await offerToggle.check(); await listed(3);
    await offerProvider.selectOption('101'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('No bookable times were found'));
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.equal(await send.isDisabled(), false); assert.equal(await offerProvider.inputValue(), '101');
    offerRefusal = null;
    console.log('PASS no open time in the window is said as that, nothing is kept, and the window can be changed');
    offering = { ...mayOffer, codesConfigured: false }; await fresh();
    assert.equal(await offerToggle.isDisabled(), true);
    assert.match(await offerNote.innerText(), /not set up/);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    assert.equal(creates().at(-1).offerFrom, undefined);
    console.log('PASS no bookable template codes: offering says it is not set up, and the request still goes without times');
    offering = { ...mayOffer, mayOffer: false }; await fresh();
    assert.equal(await offerToggle.isDisabled(), true); assert.match(await offerNote.innerText(), /needs schedule access/);
    console.log('PASS without schedule access offering is off and says why');
    offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3); await offerProvider.selectOption('101');
    const beforeInvalid = creates().length;
    // The provider chosen for the old window is set aside the moment the window changes (even to an
    // invalid one), so Send waits for a provider from a list read for a window the action accepts.
    await page.fill('[data-role="offerWithin"]', '0');
    assert.equal(await offerProvider.inputValue(), ''); assert.equal(await send.isDisabled(), true);
    assert.equal(creates().length, beforeInvalid);
    assert.equal(await page.locator('[data-role="offerWithin"]').evaluate(input => !input.checkValidity()), true);
    console.log('PASS a window the action would refuse is stopped in the field, nothing is sent');
    await fresh(); await offerToggle.check(); await listed(3); await page.fill('[data-role="offerWithin"]', '1');
    await until(() => providerCalls().at(-1).offerWithinDays === '1'); await listed(1);
    assert.match(await offerNote.innerText(), /No provider has open times/); assert.equal(await send.isDisabled(), true);
    providersOutage = true; await page.fill('[data-role="offerWithin"]', '5');
    await page.waitForFunction(() => document.querySelector('[data-role="offerNote"]').textContent.includes('could not be listed'));
    providersOutage = false; await page.fill('[data-role="offerWithin"]', '6'); await listed(3);
    console.log('PASS an empty window and a failed provider list are each said, and a new window recovers');
    loseCreate = true; await fresh(); await offerToggle.check(); await listed(3); await offerProvider.selectOption('102');
    await page.fill('[data-role="offerAfter"]', '2'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    const offerFirst = creates().at(-1);
    await page.reload(); await openDialog(); await waitReady();
    assert.equal(await offerToggle.isChecked(), true); assert.equal(await offerProvider.inputValue(), '102');
    assert.equal(await page.locator('[data-role="offerAfter"]').inputValue(), '2');
    assert.equal(await offerProvider.isDisabled(), true);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    const offerRetry = creates().at(-1);
    assert.deepEqual([offerRetry.operationId, offerRetry.offerFrom, offerRetry.offerAfterDays, offerRetry.offerWithinDays, offerRetry.offerCount],
      [offerFirst.operationId, '102', '2', '14', '4']);
    console.log('PASS a retry after an unconfirmed send keeps its offer, so the same times come back');
    // ---- A per-request visit mode: the clinic enabled several, so staff choose; with one it stays
    // read-only and nothing is sent (the clinic default). The mode chosen is kept with a retry.
    const visitModeField = page.locator('[data-role="offerVisitModeField"]');
    const visitModeSelect = page.locator('[data-role="offerVisitMode"]');
    assert.equal(creates().at(-1).offerVisitMode, 'phone');
    offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3);
    assert.equal(await visitModeField.isHidden(), true);
    assert.equal(await page.locator('[data-role="offerMode"]').isVisible(), true);
    await offerProvider.selectOption('101'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    // The mode on screen is the mode sent, even when it is the clinic's only one (review of #6427).
    assert.equal(creates().at(-1).offerVisitMode, 'phone');
    console.log('PASS one enabled visit mode stays read-only, and the mode shown is the mode sent');
    offering = { ...mayOffer, visitModes: ['phone', 'video', 'in_person'] }; await fresh(); await offerToggle.check(); await listed(3);
    assert.equal(await visitModeField.isVisible(), true);
    assert.equal(await page.locator('[data-role="offerMode"]').isHidden(), true);
    assert.deepEqual(await visitModeSelect.locator('option').allInnerTexts(), ['By phone', 'By video', 'In person']);
    assert.equal(await visitModeSelect.inputValue(), 'phone');
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    await visitModeSelect.selectOption('video'); await offerProvider.selectOption('101'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    assert.equal(creates().at(-1).offerVisitMode, 'video');
    console.log('PASS several enabled visit modes: staff choose one and it is sent with the request');
    loseCreate = true; await fresh(); await offerToggle.check(); await listed(3);
    await visitModeSelect.selectOption('in_person'); await offerProvider.selectOption('102'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    const modeFirst = creates().at(-1);
    await page.reload(); await openDialog(); await waitReady();
    assert.equal(await visitModeSelect.inputValue(), 'in_person'); assert.equal(await visitModeSelect.isDisabled(), true);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    assert.deepEqual([creates().at(-1).operationId, creates().at(-1).offerVisitMode], [modeFirst.operationId, 'in_person']);
    console.log('PASS a retry keeps the visit mode it was first sent with');
    // ---- Review of #6427 (Michael, 30 Nov): booking sync off, a refusal on a kept retry, the mode
    // shown is the mode sent, and a provider list that belongs to an earlier window.
    offering = { ...mayOffer, syncEnabled: false }; await fresh();
    assert.equal(await offerToggle.isDisabled(), true);
    assert.match(await offerNote.innerText(), /Booking sync is off/);
    const beforeSyncOff = creates().length;
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('portal confirmed it'));
    assert.equal(creates().length, beforeSyncOff + 1); assert.equal(creates().at(-1).offerFrom, undefined);
    console.log('PASS booking sync off: times cannot be offered, and the request still goes without them');
    // Sync turned off after the panel was read: the action refuses the times, nothing is kept, and the
    // refreshed panel says why.
    offering = mayOffer; offerRefusal = 'sync_off'; await fresh(); await offerToggle.check(); await listed(3);
    await offerProvider.selectOption('101'); offering = { ...mayOffer, syncEnabled: false };
    await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Booking sync is off'));
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.equal(await offerToggle.isDisabled(), true);
    offerRefusal = null;
    console.log('PASS sync turned off after the panel was read: the times are refused, nothing is kept, the panel catches up');
    // A kept request (its response was lost) retried while the action refuses it for good must not leave
    // staff on a Retry that can only fail again.
    offering = mayOffer; loseCreate = true; await fresh(); await offerToggle.check(); await listed(3);
    await offerProvider.selectOption('101'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    assert.notEqual(await page.evaluate(() => sessionStorage.length), 0);
    // Right after the first attempt it could still be on its way to the action, so the kept request stays
    // (retry protection); once it cannot be, a server-confirmed refusal releases it.
    offerRefusal = 'no_open_times';
    let sentBefore = creates().length; await send.click(); await until(() => creates().length === sentBefore + 1);
    await page.waitForFunction(() => !document.querySelector('[data-role="send"]').disabled);
    assert.notEqual(await page.evaluate(() => sessionStorage.length), 0);
    assert.match(await status.innerText(), /could not be confirmed/);
    await page.evaluate(() => { const real = Date.now.bind(Date); Date.now = () => real() + 60000; });
    await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('No bookable times were found'));
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.equal(await offerToggle.isDisabled(), false); assert.equal(await send.isDisabled(), false);
    offerRefusal = null;
    console.log('PASS a definite offer refusal of a kept retry clears it once the earlier attempt cannot be running');
    createBadRequest = false;
    loseCreate = true; await fresh(); await offerToggle.check(); await listed(3);
    await offerProvider.selectOption('101'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    createBadRequest = true;
    await page.evaluate(() => { const real = Date.now.bind(Date); Date.now = () => real() + 60000; });
    await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('was not sent'));
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.equal(await offerToggle.isDisabled(), false);
    createBadRequest = false;
    console.log('PASS a bad-request refusal of a kept retry clears it too');
    // The mode on screen is the mode sent. The clinic changes its only mode after the panel was read: the
    // action refuses the stale one, the panel is read again, and the next send carries the new mode.
    offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3); await offerProvider.selectOption('101');
    offerRefusal = 'visit_mode_unavailable'; offering = { ...mayOffer, visitMode: 'video', visitModes: ['video'] };
    await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('The clinic changed how times can be offered'));
    assert.equal(creates().at(-1).offerVisitMode, 'phone');
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
    assert.match(await page.locator('[data-role="offerMode"]').innerText(), /By video/);
    offerRefusal = null; await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    assert.equal(creates().at(-1).offerVisitMode, 'video');
    console.log('PASS the mode shown is the mode sent, and a mode the clinic no longer enables is refused and re-read');
    // A provider chosen from one window's list cannot be sent after the list for the next window failed.
    offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3); await offerProvider.selectOption('101');
    providersOutage = true; await page.fill('[data-role="offerWithin"]', '9');
    await page.waitForFunction(() => document.querySelector('[data-role="offerNote"]').textContent.includes('could not be listed'));
    assert.equal(await offerProvider.inputValue(), ''); await listed(1); assert.equal(await send.isDisabled(), true);
    providersOutage = false; await page.fill('[data-role="offerWithin"]', '10'); await listed(3);
    assert.equal(await send.isDisabled(), true);
    console.log('PASS a failed provider lookup leaves no stale provider selected');
    // The provider chosen for the previous window is set aside the moment the window changes, not only
    // when the lookup fails: nothing can be sent from it during the typing pause and the lookup.
    offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3); await offerProvider.selectOption('101');
    await page.fill('[data-role="offerWithin"]', '8');
    assert.equal(await offerProvider.inputValue(), ''); assert.equal(await send.isDisabled(), true);
    await until(() => providerCalls().at(-1).offerWithinDays === '8'); await listed(3);
    assert.equal(await offerProvider.inputValue(), '101');
    console.log('PASS changing the window sets the chosen provider aside until the new list has it');
    // The lookup for an earlier window can answer while the next change is still waiting out the typing
    // pause. That answer must not bring its provider back or enable Send.
    const hold = within => {
      let release; providersHeld.set(within, new Promise(resolve => { release = resolve; })); return release;
    };
    offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3); await offerProvider.selectOption('101');
    const releaseEarlier = hold('6'), releaseLatest = hold('5');
    await page.fill('[data-role="offerWithin"]', '6');
    await until(() => providerCalls().at(-1).offerWithinDays === '6');
    const earlierAnswer = page.waitForResponse(response => (response.request().postData() || '').includes('offerWithinDays=6'));
    await page.fill('[data-role="offerWithin"]', '5'); releaseEarlier();
    await (await earlierAnswer).finished();
    await page.evaluate(() => new Promise(resolve => setTimeout(resolve, 50)));
    assert.equal(await offerProvider.inputValue(), ''); assert.equal(await send.isDisabled(), true);
    releaseLatest(); await until(() => providerCalls().at(-1).offerWithinDays === '5');
    await page.waitForFunction(() => !document.querySelector('[data-role="send"]').disabled);
    assert.equal(await offerProvider.inputValue(), '101');
    providersHeld.clear();
    console.log('PASS a late answer for an earlier window brings no provider back');
    // A kept request that carried times is shown from what was saved with it, even when the clinic has
    // cleared its template codes since: not hidden, and not told it can be sent without times.
    loseCreate = true; offering = mayOffer; await fresh(); await offerToggle.check(); await listed(3);
    await offerProvider.selectOption('102'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    offering = { ...mayOffer, codesConfigured: false };
    await page.reload(); await openDialog(); await waitReady();
    assert.equal(await offerToggle.isChecked(), true); assert.equal(await page.locator('[data-role="offerFields"]').isVisible(), true);
    assert.equal(await offerProvider.inputValue(), '102'); assert.equal(await offerNote.isHidden(), true);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    assert.equal(creates().at(-1).offerFrom, '102');
    console.log('PASS a kept request with times is shown and retried as saved after the template codes were cleared');
    // A visit mode the clinic has retired since an unconfirmed send is said read-only on the retry and is
    // never added to the select, so the next request cannot pick it.
    loseCreate = true; offering = { ...mayOffer, visitModes: ['phone', 'video', 'in_person'] };
    await fresh(); await offerToggle.check(); await listed(3);
    await visitModeSelect.selectOption('in_person'); await offerProvider.selectOption('101'); await send.click();
    await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('could not be confirmed'));
    offering = { ...mayOffer, visitModes: ['phone', 'video'] };
    await page.reload(); await openDialog(); await waitReady();
    assert.equal(await visitModeField.isHidden(), true);
    assert.match(await page.locator('[data-role="offerMode"]').innerText(), /In person/);
    await send.click(); await page.waitForFunction(() => document.querySelector('[data-role="status"]').textContent.includes('Open times sent with the request'));
    assert.equal(creates().at(-1).offerVisitMode, 'in_person');
    assert.deepEqual(await visitModeSelect.locator('option').allInnerTexts(), ['By phone', 'By video']);
    console.log('PASS a retired visit mode on a retry is shown read-only and never reaches the next request');
    offering = null;
    assert.deepEqual(errors, []);
    if (process.env.PORTAL_BOOKING_SCREENSHOT) {
      await page.evaluate(() => sessionStorage.clear()); await page.reload(); await openDialog(); await waitReady();
      await page.screenshot({ path: process.env.PORTAL_BOOKING_SCREENSHOT, fullPage: true });
    }
    console.log('PASS all browser scenarios; no page errors');
  } finally { await browser.close(); await new Promise(resolve => server.close(resolve)); }
}
require('./lib/legacy-check').runLegacyCheck('portal-booking-prompt', main);
