#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

/*
 * The About / License footer links on Master Record sub-pages must open their popups.
 *
 * User path: login > Schedule > Search > FAKE- > patient row > Master Record >
 *   (1) Manage Contacts > footer "About" and "License";
 *   (2) Preventions > the first prevention type (the add-prevention form) > footer
 *       "About" and "License";
 *   (3) Preferences > Edit Text Signature > both footer links with an unsaved draft.
 *
 * Roughly forty pages end in
 *   <a href="javascript:popupStart(300,400,'.../encounter/ViewAbout')">About</a> | ...License
 * but popupStart is defined only by encounter/js/encounter.js, oscarMDSIndex.js and a
 * few pages' own scripts. On the rest the click throws "ReferenceError: popupStart is
 * not defined" and nothing opens. Asserts: each click opens a popup that is not an error
 * page, with no uncaught error recorded. The destination must be correct and have no
 * opener access, and the originating page and unsaved signature must stay intact.
 * Close is clicked inside each destination; closing a Playwright page is cleanup only.
 *
 * READ-ONLY on an existing demo patient, no fixtures, nothing submitted.
 *
 * Implements: wave-7 `page-health` sweep (footer links).
 */

const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { closeBrowserWithChartCleanup } = require('./lib/chart-lock-cleanup');
const { beginEntry, createLedger, entryFailures, startSession } = require('./lib/page-health-engine');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');
const { revealAuditLink } = require('./lib/playwright-link-audit');

/** Open a named Master Record hub and require a healthy destination before testing its footer. */
async function openHub(session, masterPage, name, timeout) {
  // callers supply only the fixed Manage Contacts and Preventions labels.
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
  const entry = masterPage.locator('a').filter({ hasText: new RegExp(`^\\s*${name}\\s*$`) }).first();
  h.assert(await entry.count() > 0, `The Master Record offers no "${name}" link`);
  const { page } = await ui.clickOpensPopupOrNavigates(masterPage, entry, {
    context: session.context, label: name, recorder: session.recorder, timeout,
  });
  return page;
}

/** Verify the destination and exercise its own Close control. */
async function verifyFooterPopup(session, page, popup, text, sourceUrl, timeout) {
  const destination = new URL(popup.url());
  const expected = new URL(h.appUrl(session.config.baseUrl, `/encounter/View${text}`));
  h.assert(destination.origin === expected.origin && destination.pathname === expected.pathname,
    `The ${text} footer opened the wrong destination`);
  h.assert(await popup.evaluate(() => window.opener === null), 'The footer destination has access to the editor window');
  const close = popup.locator('a[href="javascript:window.close()"]:visible').first();
  h.assert(await close.count() === 1, `The ${text} page has no Close control`);
  await Promise.all([popup.waitForEvent('close', { timeout }), close.click()]);
  h.assert(!page.isClosed() && page.url() === sourceUrl, 'A footer interaction replaced or closed the editor');
}

/** Click one footer link and require a healthy popup; returns the findings. */
async function footerLink(session, page, text, timeout, reported) {
  const labels = { About: /^\s*About\s*$/, License: /^\s*License\s*$/ };
  h.assert(Object.hasOwn(labels, text), 'Unsupported footer label');
  const link = page.locator(`a[href*="/encounter/View${text}"]`)
    .filter({ hasText: labels[text] });
  if (await link.count() !== 1) return [`expected one "${text}" footer link on ${page.url().split('?')[0].split('/').pop()}`];
  const problems = [];
  const before = session.recorder.pageErrors.length;
  const sourceUrl = page.url();
  try {
    const popup = await ui.clickOpensPopup(page, link, {
      context: session.context, label: `footer ${text}`, recorder: session.recorder, timeout,
    });
    try {
      await verifyFooterPopup(session, page, popup, text, sourceUrl, timeout);
    } finally { await popup.close().catch(() => {}); }
  } catch (error) {
    problems.push(`"${text}" footer link on ${sourceUrl.split('?')[0].split('/').pop()}: ${error.message}`);
  }
  for (const entry of session.recorder.pageErrors.slice(before)) {
    problems.push(`"${text}" footer link threw: ${entry.text.split('\n')[0]}`);
    reported.push(`uncaught ${entry.text.split('\n')[0]}`);
  }
  return problems;
}

/** Verify footer destinations, opener isolation and unsaved-draft retention through three real UI paths. */
async function main() {
  const config = h.readConfig();
  const timeout = Number(process.env.PAGE_HEALTH_TIMEOUT_MS || '20000');
  const session = await startSession(config);
  const problems = [];
  // Footer ReferenceErrors are reported per link above; everything else the browser recorded
  // while getting here and clicking is asserted at the end.
  const reported = [];
  // The session's ledger: it already holds the login/schedule off-host findings startSession() recorded.
  const ledger = session.ledger || createLedger();
  const entry = beginEntry(session);
  try {
    const { masterPage } = await openMasterRecord(session.context, session.schedulePage, session.recorder, {
      searchTerm: 'FAKE-', preferredDemographicNo: '2', timeout,
    });

    const contacts = await openHub(session, masterPage, 'Manage Contacts', timeout);
    for (const text of ['About', 'License']) problems.push(...await footerLink(session, contacts, text, timeout, reported));
    await contacts.close().catch(() => {});
    console.log(`  step page-health-footer-links: Manage Contacts footer links clicked, ${problems.length} problem(s) recorded`);

    const preventions = await openHub(session, masterPage, 'Preventions', timeout);
    const first = preventions.locator('a[onclick*="ViewAddPreventionData"], a[href*="ViewAddPreventionData"]').first();
    h.assert(await first.count() > 0, 'The Preventions index offers no add-prevention link');
    const form = await ui.clickOpensPopup(preventions, first, {
      context: session.context, label: 'add prevention', recorder: session.recorder, timeout,
    });
    for (const text of ['About', 'License']) problems.push(...await footerLink(session, form, text, timeout, reported));
    await form.close().catch(() => {});
    await preventions.close().catch(() => {});
    console.log(`  step page-health-footer-links: add-prevention form footer links clicked, ${problems.length} problem(s) recorded`);

    const preferences = await ui.clickOpensPopup(session.schedulePage,
      session.schedulePage.getByTitle(/Edit your personal setting/i).first(), {
        context: session.context, recorder: session.recorder, label: 'preferences', timeout,
      });
    const signatureLink = preferences.locator('a[href$="/provider/ViewEditSignature"]');
    await revealAuditLink(preferences, signatureLink, timeout);
    const signature = await ui.clickOpensPopup(preferences, signatureLink, {
      context: session.context, recorder: session.recorder, label: 'text-signature', timeout,
    });
    const draft = 'Unsaved footer-link regression draft';
    await signature.locator('#signature').fill(draft);
    for (const text of ['About', 'License']) {
      problems.push(...await footerLink(session, signature, text, timeout, reported));
      h.assert(await signature.locator('#signature').inputValue() === draft, 'A footer link discarded the unsaved signature');
    }
    await signature.close();
    await preferences.close();
    console.log(`  step page-health-footer-links: text-signature footer links preserve the unsaved draft, ${problems.length} problem(s) recorded`);

    problems.push(...entryFailures({ ...session, ledger }, entry, 'browser', reported), ...ledger.lines());
    h.assert(problems.length === 0,
      `${problems.length} problem(s) on the footer-link pages:\n    - ${problems.join('\n    - ')}`);
  } finally {
    await closeBrowserWithChartCleanup(session.browser, config.baseUrl);
  }
}

if (require.main === module) {
  h.runCheck({ name: 'page-health-footer-links', run: main });
}

module.exports = { main, verifyFooterPopup };
