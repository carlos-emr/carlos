/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const { writeFileSync } = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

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
  const read = () => s.sql.rows('SELECT id,name,value FROM property WHERE provider_no=' + provider
    + ' AND name IN (' + Object.keys(values).map(quote).join(',') + ') ORDER BY id');
  h.assert(read().length === 0, 'Fresh dedicated test account already has window preferences');
  let original;
  function owned(rows) {
    return rows.length === 3 && new Set(rows.map(row => row[1])).size === 3
      && rows.every(([id, key, val]) => /^[1-9]\d*$/.test(id) && Object.hasOwn(values, key) && val === values[key]);
  }
  s.cleanup(() => {
    const rows = read();
    if (!rows.length && !original) return;
    h.assert(owned(rows) && (!original || JSON.stringify(rows) === JSON.stringify(original)),
      'Dedicated sizing fixtures changed ownership or values');
    s.sql.execute('DELETE FROM property WHERE provider_no=' + provider + ' AND id IN ('
      + rows.map(row => row[0]).join(',') + ')');
    h.assert(read().length === 0, 'Dedicated sizing preferences survived cleanup');
  });
  const tuples = Object.entries(values).map(([name, val]) => '(' + [provider, quote(name), quote(val)].join(',') + ')');
  s.sql.execute('INSERT INTO property(provider_no,name,value) VALUES ' + tuples.join(','));
  original = read();
  h.assert(owned(original), 'Could not create the dedicated sizing preferences');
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
