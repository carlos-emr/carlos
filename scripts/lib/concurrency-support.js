/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Shared plumbing for the `concurrency` (lost update / stale edit) checks.
 *
 * Every check drives TWO real browser sessions of the same login (the application supports
 * simultaneous sessions) against one owned fixture: session A opens a form, session B changes and
 * saves the same record, then session A saves from the form it loaded BEFORE B's save. The
 * correct behaviour is a refusal or a merge; a silent overwrite is the defect. Nothing here counts
 * global rows and nothing writes outside the owned fixture.
 */
const h = require('./playwright-harness');
const { openMasterRecord } = require('../master-record-tabs-playwright-checks');

/**
 * Log a second session of the shared test login in (its own browser context, strict page wiring)
 * and, unless `openMaster` is false, open the owned patient's Master Record in it.
 * The context is closed with the workflow's browser.
 */
async function openSecondSession(s, { label = 'second-session', openMaster = true, config = s.config, dialogHandler } = {}) {
  const context = await h.newContext(s.context.browser(), config);
  context.setDefaultTimeout(20000);
  context.on('page', page => h.wireStrictPage(page, label, s.recorder, dialogHandler ? { dialogHandler } : {}));
  const schedule = await h.login(context, config, s.recorder);
  let master = null;
  if (openMaster) {
    ({ masterPage: master } = await openMasterRecord(context, schedule, s.recorder, {
      searchTerm: s.marker, preferredDemographicNo: s.patient, timeout: 20000,
    }));
    h.assert(new URL(master.url()).searchParams.get('demographic_no') === s.patient,
      'The second session opened a patient other than the owned fixture');
  }
  return { context, schedule, master };
}

/** Snapshot of the recorder's failure buffers, taken before a step that deliberately fails. */
function failureMark(recorder) {
  return { responses: recorder.badResponses.length, console: recorder.consoleIssues.length, failures: recorder.requestFailures.length };
}

/**
 * Consume exactly the one HTTP failure a negative step asserts (method, status, URL path pattern);
 * anything else the recorder collected stays a finding.
 */
function consumeExpectedFailure(recorder, mark, { status, method = 'POST', path, appConsole, max = 1 }) {
  const errors = recorder.badResponses.slice(mark.responses);
  h.assert(errors.length >= 1 && errors.length <= max && errors.every(e => e.status === status && e.method === method
    && path.test(new URL(e.url).pathname)),
  `Expected ${max === 1 ? 'exactly one' : `1 to ${max}`} HTTP ${status} on ${method} ${path} and nothing else`);
  const urls = new Set(errors.map(e => h.withoutQueryStrings(e.url)));
  recorder.badResponses.splice(mark.responses, errors.length);
  for (let i = recorder.consoleIssues.length - 1; i >= mark.console; i--) {
    const entry = recorder.consoleIssues[i];
    if (entry.location && urls.has(h.withoutQueryStrings(entry.location.url)) && entry.text.startsWith('Failed to load resource:')
        && entry.text.includes(`status of ${status} (`)) recorder.consoleIssues.splice(i, 1);
    // The page's own handler logging the refusal it just showed the user (console.error(new Error('HTTP 409'))).
    else if (appConsole && appConsole.test(entry.text)) recorder.consoleIssues.splice(i, 1);
  }
}

/**
 * A refused fetch whose body the page never reads is reported as ERR_ABORTED once the page navigates
 * away. Consume exactly those entries (fetch, ERR_ABORTED, path) recorded since `mark`.
 */
function consumeAbortedFetch(recorder, mark, path) {
  for (let i = recorder.requestFailures.length - 1; i >= mark.failures; i--) {
    const entry = recorder.requestFailures[i];
    if (entry.resourceType === 'fetch' && /ERR_ABORTED/.test(entry.errorText) && path.test(new URL(entry.url).pathname)) {
      recorder.requestFailures.splice(i, 1);
    }
  }
}

/**
 * Drop console entries matching `pattern` recorded since `mark`: a defect the application already has on
 * the page the check must pass through (named by the caller), so it does not mask the step under test.
 */
function consumeKnownConsole(recorder, mark, pattern) {
  for (let i = recorder.consoleIssues.length - 1; i >= mark.console; i--) {
    if (pattern.test(recorder.consoleIssues[i].text)) recorder.consoleIssues.splice(i, 1);
  }
  // The same missing asset also shows up as a failed request / bad response.
  for (let i = recorder.requestFailures.length - 1; i >= mark.failures; i--) {
    if (pattern.test(recorder.requestFailures[i].url)) recorder.requestFailures.splice(i, 1);
  }
  for (let i = recorder.badResponses.length - 1; i >= mark.responses; i--) {
    if (pattern.test(recorder.badResponses[i].url)) recorder.badResponses.splice(i, 1);
  }
}

/** Poll `read()` until it returns a truthy value or the deadline passes. */
async function waitUntil(read, description, timeout = 15000) {
  const deadline = Date.now() + timeout;
  let last;
  do {
    last = await read();
    if (last) return last;
    await new Promise(resolve => setTimeout(resolve, 200));
  } while (Date.now() < deadline);
  throw new Error(`timed out waiting for ${description}`);
}

/**
 * Page side of watchLockReports, run in the chart window: from now on every renewNoteLock post
 * the editor sends through CarlosAjax is counted until its request ends, and once `stopped` is set
 * the editor sends none. It must stay self-contained: Playwright sends its source to the page.
 *
 * @returns {boolean} false when the window has no CarlosAjax to watch
 */
function gateLockReports() {
  if (window.__carlosLockReports) return true;
  if (typeof CarlosAjax === 'undefined' || typeof CarlosAjax.request !== 'function') return false;
  const gate = window.__carlosLockReports = { inFlight: 0, stopped: false, withheld: 0 };
  const send = CarlosAjax.request;
  CarlosAjax.request = function (url, options) {
    const body = options && typeof options.postBody === 'string' ? options.postBody : '';
    if (new URLSearchParams(body).get('method') !== 'renewNoteLock') return send.apply(this, arguments);
    if (gate.stopped) {
      // A heartbeat answered after the window "slept": its continuation must not renew the lock.
      gate.withheld += 1;
      return undefined;
    }
    const request = send.apply(this, arguments);
    if (request && typeof request.addEventListener === 'function') {
      gate.inFlight += 1;
      request.addEventListener('loadend', () => { gate.inFlight -= 1; });
    }
    return request;
  };
  return true;
}

/**
 * Watch an open chart's own reports that its editor is still there: the session heartbeat a
 * report asks first and the renewNoteLock post that follows it. Attach it when the chart opens,
 * before a report can be due.
 *
 * `stop()` ends the editor's timers, as a closed laptop does, and returns once no renewal is on its
 * way. Clearing the timers stops new reports only: a report already waiting for its heartbeat
 * answer would still post renewNoteLock when the answer arrives, and renew a lock the check is
 * about to age by hand. So the chart's renewNoteLock posts are counted in the page from the moment
 * the watcher attaches, and once stopped a post the editor tries is withheld. `resume()` lets the
 * editor post again, for a check that then makes the returning window report on purpose.
 */
function watchLockReports(chart) {
  const gated = chart.evaluate(gateLockReports);
  gated.catch(() => {}); // stop() awaits it and reports the failure there
  // A backstop for a post the page sent before the gate was in place.
  const pending = new Set();
  const isRenewal = request => request.method() === 'POST' && h.pathOnly(request.url()).endsWith('/CaseManagementEntry')
    && new URLSearchParams(request.postData() || '').get('method') === 'renewNoteLock';
  chart.on('request', request => { if (isRenewal(request)) pending.add(request); });
  const settled = request => pending.delete(request);
  chart.on('requestfinished', settled);
  chart.on('requestfailed', settled);
  return {
    async stop() {
      h.assert(await gated, 'The chart has no CarlosAjax, so its lock reports cannot be watched');
      const stopped = await chart.evaluate(() => {
        const gate = window.__carlosLockReports;
        if (!gate) return false;
        gate.stopped = true;
        clearAutoSaveTimer();
        // A build without the editor's report has no such timer; the check must then fail on
        // what the provider sees, not here.
        if (typeof noteLockRenewalTimer !== 'undefined') clearInterval(noteLockRenewalTimer);
        return true;
      });
      h.assert(stopped, 'The chart was reloaded after its lock reports were watched, so they are no longer counted');
      // Nothing new can be sent now; wait for every renewal already sent to be answered.
      const deadline = Date.now() + 20000;
      for (;;) {
        const inFlight = await chart.evaluate(() => window.__carlosLockReports.inFlight);
        if (inFlight === 0 && pending.size === 0) return;
        h.assert(Date.now() < deadline, 'A chart lock report was still on its way 20 seconds after the editor\'s timers stopped');
        await chart.waitForTimeout(50);
      }
    },
    async resume() {
      await chart.evaluate(() => { window.__carlosLockReports.stopped = false; });
    },
  };
}

module.exports = { openSecondSession, failureMark, consumeExpectedFailure, consumeAbortedFetch, consumeKnownConsole, waitUntil,
  watchLockReports, gateLockReports };
