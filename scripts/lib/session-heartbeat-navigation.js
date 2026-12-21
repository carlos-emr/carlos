/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
const {EventEmitter, once} = require('node:events');
const assert = require('node:assert/strict');

const POLL_INTERVAL = 60_000;
const TIMEOUT = 20_000;

function isHeartbeatWarning(message) {
  return message.type() === 'warning' && message.text().startsWith('CARLOS session heartbeat error:');
}

async function expectLiveHeartbeat(page, heartbeatUrl) {
  const [response] = await Promise.all([
    page.waitForResponse(heartbeatUrl, {timeout: TIMEOUT}),
    page.clock.fastForward(POLL_INTERVAL),
  ]);
  assert.equal(response.status(), 200);
  assert.equal((await response.json()).valid, true, 'The provider page must poll its live session');
}

/** Hold a real, authenticated heartbeat response while the provider page reloads. */
async function checkHeartbeatOnReload(page, scheduleUrl, heartbeatUrl) {
  const events = new EventEmitter();
  const warnings = [];
  const onConsole = message => {
    if (isHeartbeatWarning(message)) warnings.push(message.text());
  };
  page.on('console', onConsole);
  try {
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
    await expectLiveHeartbeat(page, heartbeatUrl);
    assert.deepEqual(warnings, [], 'The departing heartbeat logged a warning during reload');
  } finally {
    page.off('console', onConsole);
  }
}

/** On a separate page in the same clocked context, a live network failure must still warn. */
async function checkLiveHeartbeatWarning(page, scheduleUrl, heartbeatUrl) {
  await page.goto(scheduleUrl, {waitUntil: 'load', timeout: TIMEOUT});
  const activeUrl = page.url();
  await page.route(heartbeatUrl, route => route.abort('connectionreset'), {times: 1});
  const [failed] = await Promise.all([
    page.waitForEvent('requestfailed', {predicate: request => request.url() === heartbeatUrl, timeout: TIMEOUT}),
    page.waitForEvent('console', {predicate: isHeartbeatWarning, timeout: TIMEOUT}),
    page.clock.fastForward(POLL_INTERVAL),
  ]);
  assert.equal(failed.failure()?.errorText, 'net::ERR_CONNECTION_RESET');
  assert.equal(page.url(), activeUrl, 'The injected transport failure belongs to a live provider page');
  await expectLiveHeartbeat(page, heartbeatUrl);
}

module.exports = {checkHeartbeatOnReload, checkLiveHeartbeatWarning};
