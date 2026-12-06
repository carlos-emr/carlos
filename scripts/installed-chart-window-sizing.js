/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const { writeFileSync } = require('node:fs');
const h = require('/root/carlos/scripts/lib/playwright-harness');
const { runWorkflow } = require('/root/carlos/scripts/lib/workflow-session');
const { waitForNavbars } = require('/root/carlos/scripts/echart-navbar-modules-playwright-checks');

const mode = process.argv[2];
const width = 928;
const height = 672;
h.assert(['saved', 'maximized'].includes(mode), 'Choose a supported sizing preference');
h.assert(process.env.CARLOS_DISPOSABLE_HOST === 'true', 'Sizing qualification requires its own disposable installation');

function preparePreferences(s) {
  const quote = h.sqlString;
  const values = {
    encounterWindowWidth: String(width),
    encounterWindowHeight: String(height),
    encounterWindowMaximize: mode === 'maximized' ? 'yes' : 'no',
  };
  const provider = quote(s.provider);
  const read = () => s.sql.rows('SELECT id,name,value IS NULL,COALESCE(value,\'\') FROM property WHERE provider_no='
    + provider + ' AND name IN (' + Object.keys(values).map(quote).join(',') + ') ORDER BY id');
  const original = read();
  const priorByName = new Map(original.map(row => [row[1], row]));
  h.assert(priorByName.size === original.length && original.every(row => /^[1-9]\d*$/.test(row[0])),
    'The dedicated test account has ambiguous window preferences');
  const predicate = ([id, name]) => 'id=' + id + ' AND provider_no=' + provider + ' AND name=' + quote(name);
  const sqlValue = row => row[2] === '1' ? 'NULL' : quote(row[3]);
  const transaction = statements => s.sql.execute(['START TRANSACTION', ...statements, 'COMMIT'].join(';'));
  function matchesFixture(rows) {
    return rows.length === 3 && new Set(rows.map(row => row[1])).size === 3 && rows.every(row =>
      /^[1-9]\d*$/.test(row[0]) && Object.hasOwn(values, row[1]) && row[2] === '0' && row[3] === values[row[1]]
      && (!priorByName.has(row[1]) || row[0] === priorByName.get(row[1])[0]));
  }
  s.cleanup(() => {
    const rows = read();
    if (JSON.stringify(rows) === JSON.stringify(original)) return;
    h.assert(matchesFixture(rows), 'Dedicated sizing fixtures changed ownership or values');
    transaction(rows.map(row => {
      const prior = priorByName.get(row[1]);
      const write = prior ? 'UPDATE property SET value=' + sqlValue(prior) : 'DELETE FROM property';
      return write + ' WHERE ' + predicate(row) + ' AND value=' + quote(values[row[1]]);
    }));
    h.assert(JSON.stringify(read()) === JSON.stringify(original), 'Dedicated sizing preferences survived cleanup');
  });
  transaction(Object.entries(values).map(([name, val]) => {
    const prior = priorByName.get(name);
    if (prior) return 'UPDATE property SET value=' + quote(val) + ' WHERE ' + predicate(prior)
      + ' AND (value <=> ' + sqlValue(prior) + ')';
    return 'INSERT INTO property(provider_no,name,value) VALUES ('
      + [provider, quote(name), quote(val)].join(',') + ')';
  }));
  h.assert(matchesFixture(read()), 'Could not create the dedicated sizing preferences');
}

async function check(s) {
  h.assert(['127.0.0.1', 'localhost', '[::1]'].includes(s.config.baseUrl.hostname), 'Expected a local package installation');
  preparePreferences(s);
  await s.context.addInitScript(() => {
    const original = window.resizeTo;
    const calls = [];
    Object.defineProperty(window, '__observedChartResize', { value: calls });
    window.resizeTo = function(...args) {
      calls.push({ width: args[0], height: args[1], phase: document.readyState,
        sidebarStarted: Boolean(window.carlosNavbarLoadState) });
      return Reflect.apply(original, this, args);
    };
  });
  const icon = h.appUrl(s.config.baseUrl, '/encounter/graphics/printer.png');
  let release;
  const barrier = new Promise(resolve => { release = resolve; });
  const retainImage = async route => { await barrier; await route.continue(); };
  await s.context.route(icon, retainImage);
  async function observe() {
    try {
      const request = await s.context.waitForEvent('request', { predicate: r => r.url() === icon
        && r.resourceType() === 'image', timeout: 30000 });
      const chart = request.frame().page();
      await chart.bringToFront();
      await waitForNavbars(chart, 30000);
      const editor = chart.locator('#caseManagementEntryForm textarea[name="caseNote_note"]');
      await editor.waitFor({state:'visible', timeout:30000});
      h.assert(await editor.isEditable(), 'Expected an editable clinical note');
      const state = await chart.evaluate(() => ({ calls: window.__observedChartResize, phase: document.readyState,
        screen: [screen.width, screen.height], patient: String(window.demographicNo), provider: String(window.providerNo),
        sidebars: ['leftNavBar','rightNavBar'].map(id => document.getElementById(id).getBoundingClientRect().height),
      }));
      h.assert(state.phase === 'interactive' && state.patient === String(s.patient)
        && state.provider === String(s.provider), 'Expected the correct chart before its real image loaded');
      h.assert(state.calls.length === 1 && state.calls[0].phase === 'interactive' && !state.calls[0].sidebarStarted,
        'Expected exactly one native window resize before sidebar startup');
      const expected = mode === 'saved' ? [width, height] : state.screen;
      h.assert(expected.every(x => x > 0) && state.calls[0].width === expected[0] && state.calls[0].height === expected[1],
        'The installed application requested the wrong chart dimensions');
      h.assert(state.sidebars.length === 2 && state.sidebars.every(x => x > 0), 'Expected both measured sidebar columns');
      return chart;
    } finally { release(); }
  }
  try {
    await s.step('saved dimensions reach the browser before the chart loads its clinical panes', async () => {
      const [checked, opened] = await Promise.allSettled([observe(), s.chart({navbarTimeout:30000})]);
      if (checked.status === 'rejected') throw checked.reason;
      if (opened.status === 'rejected') throw opened.reason;
      h.assert(checked.value === opened.value, 'Expected the Master Record to open the checked chart');
    });
  } finally {
    release();
    await s.context.unroute(icon, retainImage);
  }
}

runWorkflow('installed-chart-' + mode + '-sizing', check, {contextOptions:{viewport:null}})
  .then(result => {
    const passed = result.outcome === 'PASS';
    writeFileSync('/root/chart-sizing-' + mode + '.json', JSON.stringify({mode, passed}), {mode:0o600});
    if (!passed) process.exitCode = 1;
  }).catch(() => { process.exitCode = 1; });
