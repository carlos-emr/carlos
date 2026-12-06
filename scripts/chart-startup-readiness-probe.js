/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { closeChart } = require('./lib/echart-module-list');
const { runWorkflow } = require('./lib/workflow-session');

const PRINT_ICON = '/encounter/graphics/printer.png';
const MODES = ['cold', 'warm'];
const SAMPLES = 12;

function seedChart(s, count) {
  const { sql, patient, provider, marker } = s;
  const allergy = marker + ' baseline allergy';
  const recentBody = marker + ' recent note';
  let allergyId;
  s.cleanup(() => {
    if (allergyId) sql.execute('DELETE FROM allergies WHERE allergyid=? AND demographic_no=?', [allergyId, patient]);
    const ids = 'SELECT note_id FROM casemgmt_note WHERE demographic_no=?';
    for (const table of ['casemgmt_issue_notes', 'casemgmt_note_ext', 'casemgmt_note_link']) {
      sql.execute('DELETE FROM ' + table + ' WHERE note_id IN (' + ids + ')', [patient]);
    }
    for (const table of ['casemgmt_note', 'casemgmt_tmpsave', 'casemgmt_note_lock']) {
      sql.execute('DELETE FROM ' + table + ' WHERE demographic_no=?', [patient]);
    }
    sql.execute('DELETE FROM eChart WHERE demographicNo=?', [patient]);
    h.assert(sql.value('SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=?', [patient]) === '0',
      'The chart fixture retained notes');
    h.assert(sql.value('SELECT COUNT(*) FROM allergies WHERE demographic_no=?', [patient]) === '0',
      'The chart fixture retained allergies');
  });
  const program = sql.value("SELECT id FROM program WHERE name='OSCAR' ORDER BY id LIMIT 1");
  const role = sql.value('SELECT role_id FROM program_provider WHERE provider_no=? AND program_id=? LIMIT 1', [provider, program]);
  h.assert(program && role, 'The provider requires a program and role on the installed chart');
  allergyId = h.insertId(sql, "INSERT INTO allergies (demographic_no,entry_date,start_date,DESCRIPTION,TYPECODE,reaction,nonDrug,severity_of_reaction,onset_of_reaction,archived,position,lastUpdateDate,providerNo) VALUES (?,CURDATE(),CURDATE(),?,0,?,1,'2','1',0,0,NOW(),?)",
    'startup allergy', [patient, allergy, marker + ' fixture', provider]);
  const row = "(NOW(), DATE_SUB(NOW(), INTERVAL ? DAY), ?, ?, ?, 1, ?, '', ?, ?, 'x', UUID(), '0', 0)";
  const values = [];
  for (let index = 0; index < count; index++) {
    values.push(index + 1, patient, provider, recentBody + ' ' + index, provider, program, role);
  }
  sql.execute('INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,signed,signing_provider_no,encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived) VALUES ' +
    Array(count).fill(row).join(','), values);
  const recent = sql.rows('SELECT note_id, note FROM casemgmt_note WHERE demographic_no=? ORDER BY observation_date DESC, note_id DESC LIMIT 20', [patient]);
  h.assert(recent.length === Math.min(count, 20) && recent.every(([id, body]) => /^[1-9][0-9]*$/.test(id) && body.startsWith(recentBody)),
    'The owned recent note page was not seeded');
  return { allergy, recent };
}

// Runs before the new chart document parses. Cross-window time origins allow each recorded
// frame to be compared with the originating Master Record link's trusted click.
function observeDocument(fixture) {
  if (window.top !== window) return;
  performance.setResourceTimingBufferSize(1500);
  const first = {};
  let observedFrames = 0;
  let timer;
  let frame;
  window.carlosStartupProbe = first;
  function visible(element) {
    if (!element || !element.getClientRects().length || getComputedStyle(element).visibility !== 'visible') return false;
    const box = element.getBoundingClientRect();
    let left = Math.max(0, box.left), right = Math.min(innerWidth, box.right);
    let top = Math.max(0, box.top), bottom = Math.min(innerHeight, box.bottom);
    for (let parent = element.parentElement; parent; parent = parent.parentElement) {
      const style = getComputedStyle(parent);
      if (style.overflowY !== 'visible') {
        const clip = parent.getBoundingClientRect();
        top = Math.max(top, clip.top);
        bottom = Math.min(bottom, clip.bottom);
      }
      if (style.overflowX !== 'visible') {
        const clip = parent.getBoundingClientRect();
        left = Math.max(left, clip.left);
        right = Math.min(right, clip.right);
      }
    }
    return right > left && bottom > top;
  }
  // Only fixed boolean flags leave this document if a real milestone times out.
  window.carlosStartupDiagnostics = () => {
    const pane = document.getElementById('encMainDiv');
    const cards = fixture.recent.map(([id, body]) => [document.getElementById('n' + id), body])
      .filter(([card]) => card && pane?.contains(card));
    const form = document.getElementById('caseManagementEntryForm');
    const editor = form?.querySelector('textarea[name="caseNote_note"]');
    const state = window.carlosNavbarLoadState;
    const allergy = document.getElementById('allergies');
    const alerts = document.getElementById('Guidelines');
    return {
      note: !!first.note, editor: !!first.editor, allergies: !!first.allergies,
      alerts: !!first.alerts, sidebars: !!first.sidebars,
      observerRan: observedFrames > 0, foreground: !document.hidden,
      pane: !!pane, card: cards.length > 0,
      matchingBody: cards.some(([c, b]) => c.innerText.includes(b)),
      visibleCard: cards.some(([c]) => visible(c)),
      form: !!form, textarea: !!editor, visibleTextarea: visible(editor),
      writable: !!editor && !editor.disabled && !editor.readOnly,
      saveControl: !!form?.querySelector('#saveImg, #signSaveImg'),
      allergyModule: state?.modules?.allergies?.status === 'loaded',
      allergyBody: !!allergy?.innerText.includes(fixture.allergy),
      allergyTitle: !!allergy && [...allergy.querySelectorAll('a[title]')].some(a => a.title.includes(fixture.allergy)),
      visibleAllergy: visible(allergy), alertsModule: state?.modules?.Guidelines?.status === 'loaded',
      alertsLabel: !!alerts && [...alerts.querySelectorAll('a')].some(a => a.getClientRects().length && a.textContent.trim()),
    };
  };
  function sample() {
    observedFrames++;
    if (document.hidden) return;
    const now = performance.timeOrigin + performance.now();
    const pane = document.getElementById('encMainDiv');
    if (!first.note && pane && fixture.recent.some(([id, body]) => {
      const card = document.getElementById('n' + id);
      return card && pane.contains(card) && visible(card) && card.innerText.includes(body);
    })) first.note = now;
    const form = document.getElementById('caseManagementEntryForm');
    const editor = form && form.querySelector('textarea[name="caseNote_note"]');
    if (!first.editor && visible(editor) && !editor.disabled && !editor.readOnly &&
        [...form.querySelectorAll('#saveImg, #signSaveImg')].some(button => button.getClientRects().length && !button.disabled && button.getAttribute('aria-disabled') !== 'true')) first.editor = now;
    const state = window.carlosNavbarLoadState;
    if (state) {
      const allergies = document.getElementById('allergies');
      if (!first.allergies && state.modules?.allergies?.status === 'loaded' && visible(allergies) &&
          allergies.innerText.includes(fixture.allergy)) first.allergies = now;
      const alerts = [...document.querySelectorAll('#Guidelines a')].find(a => a.getClientRects().length && a.textContent.trim());
      if (!first.alerts && state.modules?.Guidelines?.status === 'loaded' && alerts) first.alerts = now;
      if (!first.sidebars && state.scheduled && state.pending === 0 && state.failed?.length === 0 &&
          document.querySelector('#leftNavBar a') && document.querySelector('#rightNavBar a')) first.sidebars = now;
    }
    if (Object.keys(first).length === 5) {
      clearInterval(timer);
      cancelAnimationFrame(frame);
      document.removeEventListener('visibilitychange', sample);
      window.removeEventListener('pageshow', sample);
    }
  }
  function sampleFrame() {
    sample();
    if (Object.keys(first).length < 5) frame = requestAnimationFrame(sampleFrame);
  }
  // A named clinical popup can navigate an initial document before its first
  // animation callback. Preserve a live sampler throughout that transition.
  document.addEventListener('visibilitychange', sample);
  window.addEventListener('pageshow', sample);
  timer = setInterval(sample, 50);
  frame = requestAnimationFrame(sampleFrame);
}

async function measure(s, session, mode) {
  const routed = mode === 'cold-control' || mode === 'cold-delay';
  let held = 0;
  const icon = url => url.origin === s.config.baseUrl.origin && url.pathname.endsWith(PRINT_ICON);
  const routeIcon = async route => {
    held++;
    if (mode === 'cold-delay') await new Promise(resolve => setTimeout(resolve, 750));
    await route.continue();
  };
  if (mode !== 'warm') await session.send('Network.clearBrowserCache');
  if (routed) await s.context.route(icon, routeIcon);
  await s.master.evaluate(() => {
    window.carlosStartupClick = null;
    const link = [...document.querySelectorAll('a')].find(a => /^E-?Chart$/i.test(a.textContent.trim()));
    if (!link) throw new Error('Missing Master Record chart link');
    link.addEventListener('click', event => {
      if (event.isTrusted) window.carlosStartupClick = performance.timeOrigin + performance.now();
    }, { once: true, capture: true });
  });
  let chart;
  let activate;
  const activateChart = page => {
    activate = { page, done: page.bringToFront().then(() => true, () => false) };
  };
  s.context.once('page', activateChart);
  try {
    chart = await s.chart({ navbarTimeout: 30000 });
    if (activate) h.assert(activate.page === chart && await activate.done, 'The clinical popup could not be foregrounded');
    else await chart.bringToFront();
    try {
      await chart.waitForFunction(() => Object.keys(window.carlosStartupProbe || {}).length === 5, undefined, { timeout: 30000 });
    } catch (error) {
      const flags = await chart.evaluate(() => window.carlosStartupDiagnostics?.());
      if (flags) console.log('Startup flags ' + Object.entries(flags).map(([k, v]) => k + '=' + Number(v)).join(' '));
      throw error;
    }
    const start = await s.master.evaluate(() => window.carlosStartupClick);
    const record = await chart.evaluate(({ start, iconPath }) => {
      const nav = performance.getEntriesByType('navigation')[0];
      const resources = performance.getEntriesByType('resource');
      const icons = resources.filter(r => new URL(r.name).pathname.endsWith(iconPath));
      const scripts = [...document.scripts].map(node => node.textContent);
      const startsAtReady = scripts.some(source => /jQuery\(document\)\.ready\(function\s*\(\)\s*\{\s*viewFullChart\(false\);/.test(source));
      const startsAtLoad = scripts.some(source => /jQuery\(window\)\.on\("load",\s*function\s*\(\)\s*\{\s*viewFullChart\(false\);/.test(source));
      const startup = startsAtReady === startsAtLoad ? 'ambiguous' : startsAtReady ? 'after' : 'before';
      const result = {};
      for (const [key, value] of Object.entries(window.carlosStartupProbe)) result[key] = value - start;
      return { startup, times: { ...result, domReady: performance.timeOrigin + nav.domContentLoadedEventEnd - start,
          loaded: performance.timeOrigin + nav.loadEventEnd - start },
        requests: resources.length, iconRequests: icons.length, iconTransferBytes: icons.reduce((n, r) => n + r.transferSize, 0),
        sidebarRequests: resources.filter(r => /\/encounter\/display[A-Za-z]+$/.test(new URL(r.name).pathname)).length };
    }, { start, iconPath: PRINT_ICON });
    h.assert(record.startup === process.env.CARLOS_CHART_ARM.split('-')[0],
      'The live chart document did not render the expected startup callback');
    h.assert(Number.isFinite(start) && Object.values(record.times).every(n => Number.isFinite(n) && n > 0 && n < 60000),
      'The chart milestones were not bound to the initiating click');
    h.assert(record.iconRequests > 0 && record.sidebarRequests > 0 && (!routed || held > 0),
      'The installed chart did not load the expected nonclinical image and sidebar requests');
    await chart.waitForLoadState('networkidle', { timeout: 30000 });
    for (const key of Object.keys(record.times)) record.times[key] = Math.round(record.times[key] * 10) / 10;
    return record;
  } finally {
    s.context.removeListener('page', activateChart);
    if (chart && !chart.isClosed()) await closeChart(s, chart);
    if (routed) await s.context.unroute(icon, routeIcon);
  }
}

async function sampleChart(s, count, output) {
  const fixture = seedChart(s, count);
  await s.context.addInitScript(observeDocument, fixture);
  const cdp = await s.context.newCDPSession(s.master);
  try {
    await s.step('collect every clinical readiness milestone for the synthetic chart', async () => {
      await measure(s, cdp, 'cold');
      for (let cycle = 0; cycle < SAMPLES; cycle++) {
        for (const mode of MODES) {
          const record = await measure(s, cdp, mode);
          output.push({ history: count, cycle, mode, ...record });
        }
      }
    });
  } finally {
    await cdp.detach();
  }
}

async function main() {
  const output = [];
  for (const size of [1, 45]) {
    const result = await runWorkflow('installed chart startup ' + size, s => sampleChart(s, size, output));
    h.assert(result.outcome === 'PASS', 'The installed chart startup baseline did not complete');
  }
  for (const count of [1, 45]) for (const mode of MODES) {
    h.assert(output.filter(row => row.history === count && row.mode === mode).length === SAMPLES, 'Incomplete chart startup sample');
  }
  fs.writeFileSync('/root/carlos-chart-readiness.json', JSON.stringify({ samplesPerCondition: SAMPLES, arm: process.env.CARLOS_CHART_ARM, rows: output }) + '\n');
}

if (require.main === module) main().catch(error => { console.error(error.message); process.exitCode = 1; });
module.exports = { observeDocument };
