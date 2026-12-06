/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
const { EventEmitter, once } = require('node:events');
const assert = require('node:assert/strict');

const POLL_INTERVAL = 60_000;
const TIMEOUT = 20_000;

/** Hold a real, authenticated heartbeat response while the provider page reloads. */
async function checkHeartbeatOnReload(page, scheduleUrl, heartbeatUrl) {
  const events = new EventEmitter();
  await page.clock.install();
  await page.goto(scheduleUrl, {waitUntil: 'load', timeout: TIMEOUT});
  await page.route(heartbeatUrl, route => events.emit('heartbeat', route), {times: 1});
  const [[route]] = await Promise.all([
    once(events, 'heartbeat', {signal: AbortSignal.timeout(TIMEOUT)}),
    page.clock.fastForward(POLL_INTERVAL),
  ]);

  const answer = await route.fetch({timeout: TIMEOUT});
  try {
    assert.equal(answer.status(), 200);
    assert.equal((await answer.json()).valid, true, 'The departing page must have a live session');
    const [abandoned] = await Promise.all([
      page.waitForEvent('requestfailed', {predicate: request => request === route.request(), timeout: TIMEOUT}),
      page.reload({waitUntil: 'load', timeout: TIMEOUT}),
    ]);
    assert.equal(abandoned.failure()?.errorText, 'net::ERR_ABORTED');
    await route.fulfill({response: answer});
  } finally {
    await answer.dispose();
  }

  const [next] = await Promise.all([
    page.waitForResponse(heartbeatUrl, {timeout: TIMEOUT}),
    page.clock.fastForward(POLL_INTERVAL),
  ]);
  assert.equal(next.status(), 200);
  assert.equal((await next.json()).valid, true, 'The reloaded page must poll its live session again');
  // The calling workflow's strict recorder also checks warnings from the departing page.
}
module.exports = { checkHeartbeatOnReload };
