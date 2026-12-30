// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
// Opt-in on a disposable packaged install only. See docs/testing/echart-admission.md.
'use strict';
const assert = require('node:assert/strict');
const {setTimeout: sleep} = require('node:timers/promises');
const h = require('../../lib/playwright-harness');
const {csrfTokenPresent} = require('../../lib/playwright-ui');
const {createRecoverablePatientFixture, newOwnedMarker} = require('../../lib/owned-patient');
const {throwawayLoginFixture} = require('../../lib/throwaway-login-fixture');
const {cleanupOwnedWorkflow} = require('../../lib/workflow-session');
const {admission, trial} = require('./workload');

function seed(sql, provider, size, cleanup) {
  const fixture = createRecoverablePatientFixture({sql, provider, marker: newOwnedMarker()});
  cleanup.push(() => fixture.cleanup({browserClosed: true}));
  const patient = fixture.create();
  // seq_1_to_N is MariaDB's virtual sequence table. Give every row a unique date.
  sql.execute(`INSERT INTO casemgmt_note (update_date, observation_date, demographic_no, provider_no, note,
      signed, signing_provider_no, encounter_type, program_no, reporter_caisi_role, history, uuid, locked, archived)
    SELECT NOW(), DATE_SUB(NOW(), INTERVAL seq DAY), ?, ?, CONCAT('FAKE history ',seq), 1, ?, '',
      program_id, role_id, 'x', UUID(), '0', 0 FROM seq_1_to_${size}
    CROSS JOIN (SELECT program_id, role_id FROM program_provider pp JOIN program p ON pp.program_id=p.id
      WHERE p.name='OSCAR' AND pp.provider_no=? ORDER BY p.id LIMIT 1) author`, [patient, provider, provider, provider]);
  const ids = sql.rows('SELECT note_id FROM casemgmt_note WHERE demographic_no=? ORDER BY observation_date DESC',
    [patient]).flat();
  assert.equal(ids.length, size);
  return {patient, ids};
}

async function doctor(config, sql, browser, provider, cleanup) {
  const login = throwawayLoginFixture({sql, marker: newOwnedMarker(), provider, testUser: config.testUser});
  cleanup.push(() => login.cleanup());
  login.create({roleNames: ['doctor']});
  sql.execute(`INSERT INTO program_provider (program_id,provider_no,role_id,team_id)
    SELECT program_id,?,role_id,team_id FROM program_provider WHERE provider_no=?`, [login.providerNo, provider]);
  const context = await h.newContext(browser, config);
  const page = await h.login(context, {...config, testUser: login.username}, h.createRecorder());
  const token = await csrfTokenPresent(page);
  await page.close();
  return {context, token, provider: login.providerNo};
}

function validate(html, ids, offset, count) {
  const expected = ids.slice(offset, offset + count).reverse();
  const marker = html.indexOf('data-note-batch');
  if (marker < 0 || marker !== html.lastIndexOf('data-note-batch')
      || !html.startsWith(`data-note-batch data-size="${expected.length}" data-offset="${offset}"`, marker)
      || !html.trimEnd().endsWith('<!--carlos-note-batch-end-->')) {
    return 'incomplete';
  }
  // editWarn0 is the empty editor, never a saved note.
  const actual = [...html.matchAll(/id="editWarn([1-9]\d*)"/g)].map(match => match[1]);
  return actual.length === expected.length && actual.every((id, i) => id === expected[i]) ? 'ok' : 'order';
}

async function post(url, {context, token}, {patient, ids}, kind) {
  const offset = kind === 'first' ? 0 : 20;
  const count = kind === 'all' ? 1000000 : 20;
  const response = await context.request.post(url, {
    form: {method: 'viewNotesOpt', offset, numToReturn: count, demographicNo: patient},
    headers: {'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest'},
    timeout: 90000, maxRedirects: 0,
  });
  try {
    if (!Object.hasOwn(response.headers(), h.APPLICATION_HEADER)) return 'proxy' + response.status();
    if (response.status() === 403 && /data-note-batch|id="editWarn|FAKE history/.test(await response.text())) {
      return 'denied-with-notes';
    }
    if (response.status() !== 200) return 'http' + response.status();
    return validate(await response.text(), ids, offset, count);
  } finally {
    await response.dispose();
  }
}

async function controls(read, revoke) {
  // Hold one slot deterministically. Only the queued operation gets revoked.
  const submit = admission(1, 2);
  const barrier = Promise.withResolvers();
  const holder = submit(() => barrier.promise);
  const obsolete = new AbortController();
  const cancelled = submit(() => read(0, 'all'), obsolete.signal);
  const denied = submit(() => read(1, 'all'));
  await assert.rejects(submit(() => read(2, 'all')), /full/);
  obsolete.abort();
  await assert.rejects(cancelled, {name: 'AbortError'});
  const retry = submit(() => read(2, 'all'));
  // Observe both waiters immediately, even if the foreground request stalls
  // longer than the queue deadline.
  const settled = Promise.allSettled([holder, denied, retry]);
  try {
    assert.equal(await read(3, 'first'), 'ok');
    revoke();
  } finally {
    barrier.resolve();
    await settled;
  }
  assert.equal(await denied, 'http403');
  assert.equal(await retry, 'ok');
}

async function run() {
  const config = h.readConfig();
  assert.equal(process.env.QA_7759_DISPOSABLE, 'yes', 'Use a disposable CARLOS installation');
  assert.ok(['localhost', '127.0.0.1'].includes(config.baseUrl.hostname) && config.baseUrl.protocol === 'https:');
  h.validateMysqlHost(config.mysql.host, {});
  assert.ok(['forward', 'reverse'].includes(process.argv[2]), 'Specify forward or reverse');
  const reverse = process.argv[2] === 'reverse';
  const sql = h.createSqlRunner(config.mysql);
  const cleanup = [];
  let browser;
  try {
    const provider = sql.value('SELECT provider_no FROM security WHERE user_name=?', [config.testUser]);
    assert.ok(provider);
    const charts = [300, 2890].map(size => seed(sql, provider, size, cleanup));
    browser = await h.launchBrowser(config);
    const doctors = [];
    for (let i = 0; i < 21; i++) doctors.push(await doctor(config, sql, browser, provider, cleanup));
    const url = h.appUrl(config.baseUrl, '/CaseManagementView');
    const reader = chart => (index, kind) => post(url, doctors[index], chart, kind);

    for (const chart of charts) {
      const read = reader(chart);
      for (const i of doctors.keys()) assert.equal(await read(i, 'first'), 'ok');
      for (let i = 0; i < 4; i++) assert.equal(await read(i, 'all'), 'ok');
    }
    const cells = charts.flatMap(chart => [25, 400].flatMap(spacing =>
      [Infinity, 4, 8, 2].map(limit => ({chart, spacing, limit}))));
    if (reverse) cells.reverse();
    // The first concurrent workload on a new JVM can be unusually slow.
    // Repeat the same schedule on that JVM and report both blocks separately.
    for (const block of [1, 2]) {
      for (const {chart, spacing, limit} of cells) {
        await sleep(1000);
        const result = await trial(reader(chart), spacing, limit);
        console.log(JSON.stringify({size: chart.ids.length, reverse, block, ...result}));
        if (result.rows.some(row => row.outcome !== 'ok')) process.exitCode = 1;
      }
    }
    await controls(reader(charts[0]), () => sql.execute(
      'UPDATE secUserRole SET activeyn=0 WHERE provider_no=?', [doctors[1].provider]));
    console.error('PASS cancellation, full backlog, foreground bypass, revocation and retry');
  } finally {
    await cleanupOwnedWorkflow({browser, sql, cleanups: [], independentCleanups: cleanup.reverse()});
  }
}

if (require.main === module) run().catch(error => {
  console.error(error.name, error.code, error.stack.split('\n').filter(line => line.startsWith('    at ')).slice(-4));
  process.exitCode = 1;
});
module.exports = {validate};
