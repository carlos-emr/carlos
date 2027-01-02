/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const { appUrl, assert } = require('./playwright-harness');
const { noteAddress, noteOperation } = require('./chart-note-addresses');

function navigationContextError(error) {
  return /Execution context was destroyed(?:, most likely because of a navigation)?|Cannot find context with specified id|Target page, context or browser has been closed/.test(error?.message || '');
}

async function readChartLockForm(page, appRoot) {
  // A closing legacy popup can reload its opener during this read. Allow one
  // settled-document re-read; a live page that keeps navigating must fail cleanup.
  for (let attempt = 0; attempt < 2; attempt++) {
    if (page.isClosed() || !page.url().startsWith(appRoot)) return null;
    try {
      return await page.evaluate(expectedRoot => {
        // Recheck inside the same document as the form, in case navigation won
        // the race between the outer URL check and execution of this callback.
        if (!globalThis.location.href.startsWith(expectedRoot)) return null;
        const chart = document.forms.caseManagementEntryForm;
        // This is final teardown, not the print-triggered pagehide suppression.
        if (!chart || !chart.elements.noteId) return null;
        return {
          demographicNo: String(globalThis.demographicNo),
          noteId: chart.elements.noteId.value,
          'CSRF-TOKEN': globalThis.CarlosAjax?.getCsrfToken(),
        };
      }, appRoot);
    } catch (error) {
      if (!navigationContextError(error)) throw error;
      if (page.isClosed()) return null;
      if (attempt) throw error;
      try {
        await page.waitForLoadState('domcontentloaded', {timeout: 20000});
      } catch (waitError) {
        if (navigationContextError(waitError) && page.isClosed()) return null;
        throw waitError;
      }
    }
  }
}

// Browser/context.close() can terminate Chromium before a chart's pagehide
// beacon reaches the server. Await the same authenticated release operation
// before tearing down these test charts. Never force another lock,
// delete drafts, or use this helper to test the application's unload behaviour.
async function releaseChartLocks(context, baseUrl, pages = context.pages()) {
  const endpoint = appUrl(baseUrl, noteAddress('releaseNoteLock'));
  const appRoot = endpoint.slice(0, endpoint.lastIndexOf('/') + 1);
  for (const page of pages) {
    const form = await readChartLockForm(page, appRoot);
    if (!form) continue;
    assert(/^\d+$/.test(form.demographicNo) && /^-?\d+$/.test(form.noteId)
      && form['CSRF-TOKEN'], 'Chart lock cleanup requires the chart identity and CSRF token');
    const response = await context.request.post(endpoint, { form, maxRedirects: 0 });
    try {
      assert(response.status() === 200, `Chart lock cleanup returned HTTP ${response.status()}`);
    } finally {
      await response.dispose();
    }
  }
}

// An open editor renews its own note lock about once a minute (NoteLockLease, #6992). A check that compares whole
// lock rows stops that first, as it stops the autosave timer: then only what it asks about can change them.
async function pauseLockRenewal(pages) {
  for (const page of pages) {
    // Only charts are asked: the schedule beside them reloads itself, and can do so during the question.
    if (page.isClosed() || noteOperation(page.url()) !== 'openChart') continue;
    if (!await page.evaluate(() => typeof noteLockRenewalTimer !== 'undefined')) continue;
    await page.evaluate(() => clearInterval(noteLockRenewalTimer));
    // A renewal that has begun asks the session heartbeat before it touches the lock: give it the time to end.
    // A document younger than one renewal period has not begun any.
    await page.waitForFunction(() => performance.now() < NOTE_LOCK_RENEWAL_MS || Date.now() - noteLockRenewedAt > 10000);
  }
}

async function closeBrowserWithChartCleanup(browser, baseUrl) {
  try {
    for (const context of browser.contexts()) await releaseChartLocks(context, baseUrl);
  } finally {
    await browser.close();
  }
}

module.exports = { releaseChartLocks, pauseLockRenewal, closeBrowserWithChartCleanup };
