/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { closeChart } = require('./lib/echart-module-list');

const PAIRS = 12;
const ROOT = 'usr/share/carlos-emr/webapp/carlos/';
const noStore = value => /(?:^|,)\s*no-store\s*(?:,|$)/i.test(value || '');

function packagedAssets(manifest, appPath) {
  const paths = new Set();
  for (const line of manifest.split('\n')) {
    const match = /^[0-9a-f]{32}  (.+)$/.exec(line);
    if (!match || !match[1].startsWith(ROOT) || !/\.(?:js|css)$/i.test(match[1])) continue;
    paths.add(appPath.replace(/\/$/, '') + '/' + match[1].slice(ROOT.length));
  }
  return paths;
}

function assetTotals(entries, paths, origin) {
  const totals = { requests: 0, unique: 0, transferBytes: 0, encodedBytes: 0, decodedBytes: 0, cacheHits: 0 };
  const seen = new Set();
  for (const r of entries) {
    const u = new URL(r.name);
    if (u.origin !== origin || !paths.has(u.pathname)) continue;
    h.assert([r.transferSize, r.encodedBodySize, r.decodedBodySize].every(x => Number.isSafeInteger(x) && x >= 0),
      'The browser did not provide valid same-origin transfer counts');
    totals.requests++;
    seen.add(u.pathname);
    totals.transferBytes += r.transferSize;
    totals.encodedBytes += r.encodedBodySize;
    totals.decodedBytes += r.decodedBodySize;
    if (r.transferSize === 0 && r.encodedBodySize > 0) totals.cacheHits++;
  }
  totals.unique = seen.size;
  return totals;
}

async function sample(s, surface, mode, paths, session) {
  if (mode === 'cold') await session.send('Network.clearBrowserCache');
  const rows = [];
  const base = s.config.baseUrl;
  const onResponse = response => {
    const u = new URL(response.url());
    if (u.origin !== base.origin) return;
    const request = response.request();
    const asset = paths.has(u.pathname);
    const main = request.isNavigationRequest();
    if (asset || main) rows.push({ response, asset, main, noStore: noStore(response.headers()['cache-control']) });
  };
  s.context.on('response', onResponse);
  let page;
  try {
    const start = performance.now();
    if (surface === 'schedule') {
      page = s.schedule;
      await page.reload({ waitUntil: 'domcontentloaded' });
      await page.locator('span.dateAppointment').first().waitFor({ state: 'visible' });
      await page.locator('input[name="weekview"]').first().waitFor({ state: 'visible' });
    } else {
      page = await s.chart({ navbarTimeout: 30000 });
      await page.locator('#encMainDiv textarea[name="caseNote_note"]').first().waitFor({ state: 'visible' });
    }
    const readyMs = Math.round((performance.now() - start) * 10) / 10;
    await page.waitForLoadState('load');
    await page.waitForLoadState('networkidle');
    const raw = await page.evaluate(() => ({
      entries: performance.getEntriesByType('resource').map(({ name, transferSize, encodedBodySize, decodedBodySize }) =>
        ({ name, transferSize, encodedBodySize, decodedBodySize })),
      loadMs: performance.getEntriesByType('navigation')[0].loadEventEnd,
    }));
    const totals = assetTotals(raw.entries, paths, base.origin);
    const own = rows.filter(row => {
      try { return row.response.frame().page() === page; } catch { return false; }
    });
    const doc = own.filter(x => x.main && x.response.request().frame() === page.mainFrame()
      && x.response.status() === 200 && x.response.url() === page.url());
    const assets = own.filter(x => x.asset && x.response.status() === 200);
    h.assert(doc.length === 1 && doc[0].noStore, 'The authenticated document did not return the required no-store policy');
    h.assert(totals.unique > 0 && assets.length > 0 && raw.loadMs > 0 && readyMs > 0, 'The browser did not observe the installed document and its packaged assets');
    return { surface, mode, readyMs, loadMs: Math.round(raw.loadMs * 10) / 10, ...totals,
      assetResponses: assets.length, assetNoStore: assets.filter(x => x.noStore).length, documentNoStore: doc[0].noStore };
  } finally {
    s.context.off('response', onResponse);
    if (surface === 'chart' && page && !page.isClosed()) await closeChart(s, page);
  }
}

async function main() {
  const results = [];
  const outcome = await runWorkflow('installed static asset cache baseline', async s => {
    const paths = packagedAssets(fs.readFileSync('/var/lib/dpkg/info/carlos-emr.md5sums', 'utf8'), s.config.baseUrl.pathname);
    h.assert(paths.size > 0, 'The installed package contains no identified JS or CSS assets');
    await s.context.addInitScript(() => performance.setResourceTimingBufferSize(3000));
    const session = await s.context.newCDPSession(s.schedule);
    try {
      for (const surface of ['schedule', 'chart']) {
        await s.step('measure ordinary cold and warm ' + surface + ' navigation', async () => {
          await sample(s, surface, 'cold', paths, session);
          for (let i = 0; i < PAIRS; i++) {
            for (const mode of ['cold', 'warm']) results.push({ pair: i, ...await sample(s, surface, mode, paths, session) });
          }
        });
      }
    } finally { await session.detach(); }
  });
  h.assert(outcome.outcome === 'PASS' && results.length === 4 * PAIRS, 'The installed asset baseline did not complete');
  fs.writeFileSync('/root/carlos-static-asset-baseline.json', JSON.stringify({ pairs: PAIRS, results }) + '\n');
}
if (require.main === module) main().catch(error => { console.error(error.message); process.exitCode = 1; });
module.exports = { assetTotals, noStore, packagedAssets };
