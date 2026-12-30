#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

/*
 * Page-health crawl of the E-Chart navigation modules, one click deep.
 *
 * User path: login > Schedule > Search > FAKE- > patient row > Master Record > E-Chart >
 * every link in the left and right navigation bars (Allergies, Preventions, Rx, Labs,
 * Documents, eForms, Measurements, Forms, Consultations, Tickler, ... the "+" entry
 * forms and anything that closes the chart are skipped as echart-navbar-modules does).
 *
 * echart-navbar-modules proves each module link opens without an error. This check
 * judges the destinations with lib/page-health-engine.js: no literal "null" / "undefined"
 * / "NaN" / "???key???" / "[object Object]" / unresolved ${...} / double-encoded entity
 * in visible text or pre-filled fields, no off-host or mixed-content request (aborted and
 * recorded), the front door's security headers once each on every document.
 *
 * Uses an existing demo patient and submits no forms. Run with --residue-audit
 * to restore the signed-in provider's quick-list preference after the crawl.
 *
 * Implements: wave-7 `page-health` sweep (E-Chart modules: Rx, eForms, billing links).
 */

const h = require('./lib/playwright-harness');
const { catalogueLinks, dedupe } = require('./lib/playwright-link-audit');
const { closeBrowserWithChartCleanup } = require('./lib/chart-lock-cleanup');
const { assertHealthy, beginEntry, crawl, judgePage, startSession } = require('./lib/page-health-engine');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');
const { NAVBAR_SELECTOR, SKIP_ITEMS, navbarRefreshHooks, openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

async function main() {
  const config = h.readConfig();
  const timeout = Number(process.env.PAGE_HEALTH_TIMEOUT_MS || '20000');
  const session = await startSession(config);
  try {
    // Search, the Master Record and the chart's own start-up are judged with the crawl, not discarded.
    const entry = beginEntry(session);
    const { masterPage } = await openMasterRecord(session.context, session.schedulePage, session.recorder, {
      searchTerm: process.env.ECHART_NAV_SEARCH || 'FAKE-',
      preferredDemographicNo: process.env.ECHART_NAV_DEMOGRAPHIC_NO || '2',
      timeout,
    });
    const chartPage = await openChart(session.context, masterPage, session.recorder, timeout);
    await waitForNavbars(chartPage, timeout);
    await judgePage(session.ledger, session.probe, 'echart (landing)', chartPage, {});
    const catalogued = dedupe(await catalogueLinks(chartPage, { selector: NAVBAR_SELECTOR, identity: true }));
    // The Preventions heading rebuilds the row handlers with a new reload URL.
    // Open these rows while their full original popup identities still match.
    const preventionRow = item => item.identity.onclick.includes('addPreventionData');
    const items = [...catalogued.filter(preventionRow), ...catalogued.filter(item => !preventionRow(item))];
    h.assert(items.length > 0, 'The E-Chart navigation loaded but offered no navigable links');
    const refresh = navbarRefreshHooks(session.context, config.baseUrl, chartPage, timeout);
    const result = await crawl({
      context: session.context, hostPage: chartPage, items, recorder: session.recorder, probe: session.probe,
      labelPrefix: 'echart-nav', timeout, entry: { window: entry, label: 'echart (entry)' }, skipRules: SKIP_ITEMS, ledger: session.ledger,
      ...refresh,
    });
    await refresh.beforeItem();
    console.log(`  opened ${result.opened.length} E-Chart module link(s), skipped ${result.skipped}`);
    assertHealthy(result, { surface: 'the E-Chart navigation', minimumOpened: 5 });
  } finally {
    await closeBrowserWithChartCleanup(session.browser, config.baseUrl);
  }
}

if (require.main === module) {
  h.runCheck({ name: 'page-health-echart-navbar', run: main });
}

module.exports = { main };
