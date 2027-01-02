/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, '..', 'src/main/webapp/WEB-INF/jsp');

for (const [url, accepted] of [
  ['http://127.0.0.1:8080/carlos/admin/ViewUpdateDrugref', true],
  ['https://example.invalid/carlos/admin/ViewUpdateDrugref', false],
  ['http://127.0.0.1:8081/carlos/admin/ViewUpdateDrugref', false],
  ['http://127.0.0.1:8080/other/admin/ViewUpdateDrugref', false],
  ['http://127.0.0.1:8080/carlos/admin/ViewUpdateDrugref/extra', false],
]) {
  test(`DrugRef popup validation ${accepted ? 'accepts' : 'rejects'} ${url}`, () => {
    const source = fs.readFileSync(path.join(__dirname, 'drugref-update-playwright-checks.js'), 'utf8');
    const start = source.indexOf('const popupUrl = new URL(popup.url());');
    const end = source.indexOf('// Step 1:', start);
    assert.ok(start >= 0 && end > start);
    const check = () => vm.runInNewContext(source.slice(start, end), {
      URL, assert, popup: { url: () => url }, config: { baseUrl: new URL('http://127.0.0.1:8080/carlos/') },
    });
    if (accepted) assert.doesNotThrow(check);
    else assert.throws(check, /unexpected origin or path/);
    assert.doesNotMatch(source, /page\.goto\(pageUrl\)/);
    assert.equal((source.match(/gotoApp\(page, config\.baseUrl, '\/admin\/ViewUpdateDrugref'\)/g) || []).length, 2);
  });
}

async function flushPromises() {
  for (let i = 0; i < 6; i++) {
    await new Promise(resolve => setImmediate(resolve));
  }
}

async function adminState() {
  const source = fs.readFileSync(path.join(__dirname, '..', 'src/main/webapp/js/admin/updateDrugref.js'), 'utf8');
  const nodes = new Map();
  const timers = new Map();
  const actions = {};
  let starter = null;
  let sequence = 0;
  let versionHandler = async () => ({ lastUpdate: '2026-09-10', version: 'fixture', drugDatabase: 'DPD' });
  let statusHandler = async () => ({ state: 'IDLE' });
  let startHandler = async () => ({ result: 'running' });

  const carlosPage = {
    start(name, fn) { if (name === 'admin.updateDrugref') starter = fn; },
    on(type, map) { actions[type] = Object.assign(actions[type] || {}, map); },
    async get(url) {
      const data = url.includes('drugrefVersion') ? await versionHandler() : await statusHandler();
      return { ok: true, status: 200, json: async () => data };
    },
    async send() {
      const data = await startHandler();
      return { ok: true, status: 200, json: async () => data };
    },
  };
  const context = vm.createContext({
    URLSearchParams, Date, Number, console: { error() {}, warn() {} },
    carlosPage,
    window: { CarlosCsrf: { token: async () => 'fake-csrf' } },
    document: { getElementById(id) {
      if (!nodes.has(id)) nodes.set(id, { style: {}, textContent: '' });
      return nodes.get(id);
    } },
    setTimeout(fn) { const id = ++sequence; timers.set(id, fn); return id; },
    clearTimeout(id) { timers.delete(id); },
  });
  vm.runInContext(source, context);
  assert.ok(starter, 'admin.updateDrugref starter not registered');
  starter({
    dataset: {
      canTriggerUpdate: 'true',
      versionAddress: '/carlos/rx/drugrefVersion?fresh=true',
      statusAddress: '/carlos/rx/drugrefUpdateStatus',
      startAddress: '/carlos/rx/startDrugrefUpdate',
    },
  });
  await flushPromises();

  return {
    nodes,
    timers,
    setAnswers(state, lastUpdate) {
      statusHandler = async () => ({ state });
      versionHandler = async () => ({ lastUpdate, version: 'fixture', drugDatabase: 'DPD' });
    },
    setStartHandler(fn) { startHandler = fn; },
    async clickStart() {
      actions.click['admin.updateDrugref.start']();
      await flushPromises();
    },
    async runNextTimer() {
      const [id, fn] = timers.entries().next().value || [];
      assert.ok(fn, 'expected a scheduled poll timer');
      timers.delete(id);
      await fn();
      await flushPromises();
    },
  };
}

for (const outcome of ['transport', 'null-result']) {
  test(`DrugRef ${outcome} outcome locks retries and does not trust a stale success`, async () => {
    const state = await adminState();
    let posts = 0;
    state.setStartHandler(async () => {
      posts++;
      if (outcome === 'transport') throw new Error('response lost');
      return { result: null };
    });
    state.setAnswers('SUCCEEDED', '2026-09-10');
    await state.clickStart();
    assert.equal(state.nodes.get('updateButton').style.display, 'none');
    assert.match(state.nodes.get('updateResult').textContent, /did not confirm/i);
    await state.clickStart();
    assert.equal(posts, 1);
    await state.runNextTimer();
    assert.match(state.nodes.get('updateResult').textContent, /still unknown/i);
    assert.equal(state.nodes.get('updateButton').style.display, 'none');
    assert.equal(state.timers.size, 1);
  });
}

for (const finalState of ['SUCCEEDED', 'FAILED']) {
  test(`DrugRef permits retry only after observing the uncertain run then ${finalState}`, async () => {
    const state = await adminState();
    state.setStartHandler(async () => ({ result: null }));
    await state.clickStart();
    state.setAnswers('RUNNING', 'updating');
    await state.runNextTimer();
    assert.match(state.nodes.get('updateResult').textContent, /running/i);
    assert.equal(state.nodes.get('updateButton').style.display, 'none');
    state.setAnswers(finalState, '2026-09-10');
    await state.runNextTimer();
    assert.equal(state.nodes.get('updateButton').style.display, 'block');
    assert.equal(state.timers.size, 0);
  });
}

test('DrugRef can confirm a completed missed run from a changed known timestamp', async () => {
  const state = await adminState();
  state.setStartHandler(async () => ({ result: null }));
  await state.clickStart();
  state.setAnswers('UNAVAILABLE', '2026-09-12');
  await state.runNextTimer();
  assert.match(state.nodes.get('updateResult').textContent, /completed update at 2026-09-12/);
  assert.equal(state.nodes.get('updateButton').style.display, 'block');
});

for (const timestamp of ['2026-09-09', 'not-a-timestamp']) {
  test(`DrugRef does not confirm an uncertain request from ${timestamp}`, async () => {
    const state = await adminState();
    state.setStartHandler(async () => ({ result: null }));
    await state.clickStart();
    state.setAnswers('SUCCEEDED', timestamp);
    await state.runNextTimer();
    assert.match(state.nodes.get('updateResult').textContent, /still unknown/i);
    assert.equal(state.nodes.get('updateButton').style.display, 'none');
  });
}

function prescriptionHeader() {
  const source = fs.readFileSync(path.join(__dirname, '..', 'src/main/webapp/js/rx/topLinks2.js'), 'utf8');
  const assembler = fs.readFileSync(path.join(__dirname, '..',
    'src/main/java/io/github/carlos_emr/carlos/prescript/web/RxTopLinks2ViewModelAssembler.java'), 'utf8');
  assert.match(assembler, /workspacePrefix \+ "\/drugrefVersion"/);
  assert.match(assembler, /!carlosRx\);/);
  const start = source.indexOf('let settings = null;');
  const end = source.indexOf('window.carlosPage.start(', start);
  assert.ok(start >= 0 && end > start, 'getDrugRefStatus not found in js/rx/topLinks2.js');
  const script = source.slice(start, end) + '\nsettings = headerSettings;';
  const nodes = Object.fromEntries(['drugrefHeaderAlert', 'drugrefHeaderMetadata', 'dbDateTime', 'drugDatabaseVersion', 'drugDatabase'].map(id => [id, { textContent: '', hidden: false }]));
  const timers = [];
  const context = vm.createContext({
    Intl, Date,
    headerSettings: {
      statusUrl: '/carlos/rx/drugrefVersion',
      supportsAutoRefresh: true,
      msgUpdating: 'updating',
      msgUnavailable: 'unavailable',
      msgUnavailableContact: 'contact',
    },
    document: Object.assign(new EventTarget(), {
      hidden: false,
      getElementById(id) {
        assert.ok(nodes[id], `must not replace metadata parent ${id}`);
        return nodes[id];
      },
    }),
    setTimeout(fn, delay) { timers.push({ fn, delay }); },
  });
  context.window = context;
  vm.runInContext(script, context);
  return { context, nodes, timers };
}

function verifyResponse(lastUpdate, cached = false) {
  const headers = new Map(cached ? [['X-DrugRef-Verify-Cache', 'HIT']] : []);
  return { ok: true, headers, json: async () => ({ lastUpdate, version: 'fixture', drugDatabase: 'DPD' }) };
}

test('a cached prescription header rechecks once without extending the idle session', async () => {
  const { context, nodes, timers } = prescriptionHeader();
  const requests = [];
  context.fetch = async (url) => {
    requests.push(url.slice(url.indexOf('/rx/')));
    return requests.length === 1 ? verifyResponse('2026-09-12', true) : verifyResponse(null);
  };
  await context.getDrugRefStatus();
  assert.equal(nodes.drugrefHeaderAlert.hidden, true);
  assert.deepEqual(timers.map(timer => timer.delay), [60000]);
  await timers.shift().fn();
  assert.deepEqual(requests, ['/rx/drugrefVersion', '/rx/drugrefVersion?autoRefresh=true']);
  assert.equal(nodes.drugrefHeaderAlert.hidden, false);
  assert.equal(nodes.drugrefHeaderAlert.textContent, 'unavailable');
  assert.equal(nodes.drugrefHeaderMetadata.hidden, true);
  assert.equal(timers.length, 0);
});

test('a hidden prescription page defers its check until visible and a second hit stops there', async () => {
  const { context, timers } = prescriptionHeader();
  let calls = 0;
  context.fetch = async () => {
    calls++;
    return verifyResponse('2026-09-12', true);
  };
  await context.getDrugRefStatus();
  context.document.hidden = true;
  await timers.shift().fn();
  assert.equal(calls, 1);
  context.document.hidden = false;
  context.document.dispatchEvent(new Event('visibilitychange'));
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(calls, 2);
  assert.equal(timers.length, 0);
});

test('a live prescription verify schedules no follow-up', async () => {
  const { context, timers } = prescriptionHeader();
  context.fetch = async () => verifyResponse('2026-09-12');
  await context.getDrugRefStatus();
  assert.equal(timers.length, 0);
});

test('a late cache hit cannot clear a newer prescription warning or schedule another verify', async () => {
  const { context, nodes, timers } = prescriptionHeader();
  let complete;
  context.fetch = () => new Promise(resolve => { complete = resolve; });
  const initial = context.getDrugRefStatus();
  context.fetch = async () => verifyResponse(null);
  await context.getDrugRefStatus();
  complete(verifyResponse('2026-09-12', true));
  await initial;
  assert.equal(nodes.drugrefHeaderAlert.textContent, 'unavailable');
  assert.equal(timers.length, 0);
});

for (const outage of ['transport', 'updating', 'unavailable']) {
  test(`prescription header retains its metadata nodes across ${outage} and recovery`, async () => {
    const { context, nodes } = prescriptionHeader();
    context.fetch = async () => {
      if (outage === 'transport') throw new Error('offline');
      return verifyResponse(outage === 'updating' ? 'updating' : null);
    };
    await context.getDrugRefStatus();
    assert.equal(nodes.drugrefHeaderMetadata.hidden, true);
    context.fetch = async () => verifyResponse('2026-09-12');
    await context.getDrugRefStatus();
    assert.equal(nodes.drugrefHeaderAlert.hidden, true);
    assert.equal(nodes.drugrefHeaderMetadata.hidden, false);
    assert.equal(nodes.drugDatabase.textContent, 'DPD');
    assert.equal(nodes.drugDatabaseVersion.textContent, 'fixture');
    assert.ok(nodes.dbDateTime.textContent);
  });
}

test('prescription metadata keeps its flex layout without overriding the hidden state', () => {
  const source = fs.readFileSync(path.join(root, 'rx/SearchDrug3.jsp'), 'utf8');
  assert.match(source, /#statusDisplay, #drugrefHeaderMetadata:not\(\[hidden\]\)\s*\{[^}]*display:\s*flex/);
});

test('prescribing resolves one active Rx chart and requires results before and after a rebuild', async () => {
  const source = fs.readFileSync(path.join(__dirname, 'drugref-update-playwright-checks.js'), 'utf8');
  const options = source.slice(source.indexOf('const chart ='), source.indexOf('const requireStatus ='));
  const helpers = source.slice(source.indexOf('async function checkMissingChart'), source.indexOf('async function callStatus'));
  const before = source.slice(source.indexOf("    phase = 'pre-update prescribing'"), source.indexOf('    // Step 2:'));
  const after = source.slice(source.indexOf("    phase = 'post-update prescribing'"), source.indexOf("    await screenshot(popup, config.screenshotDir, 'drugref-update-done'"));
  const run = (id, trigger, counts = [1, 1], env = {}, rxControl = 'button.rxBtn') => {
    const visits = [];
    const row = {
      count: async () => id ? 1 : 0,
      first: () => row,
      isVisible: async () => true,
      locator: selector => {
        if (selector === '#patientResults' || selector === 'td.demoIdSearch') return row;
        const controls = /^tr:has\((.+)\)$/.exec(selector);
        assert.ok(controls, 'Select the patient row by its Rx control');
        return controls[1].split(/,\s*/).includes(rxControl) ? row : { first: () => ({ count: async () => 0 }) };
      },
      innerText: async () => id,
    };
    const picker = {
      waitForLoadState: async () => {},
      locator: selector => ({
        isVisible: async () => selector !== '#rx-patient-unavailable',
        count: async () => 0,
        click: async () => visits.push('Patient Search'),
        waitFor: async () => {},
        pressSequentially: async term => assert.equal(term, 'amox'),
      }),
      waitForResponse: async () => ({
        ok: () => true, status: () => 200, json: async () => ({ results: Array(counts.shift()).fill({}) }),
      }),
      close: async () => {},
    };
    const result = vm.runInNewContext(`
      (async () => {
        let phase;
        ${options}
        ${helpers}
        ${before}
        if (trigger) { ${after} }
        return demographicNo;
      })()`, {
      process: { env }, admin: row, context: { newPage: async () => picker }, config: {}, recorder: {}, trigger,
      cancellation: null, searchTerm: 'amox', assert, wirePage() {}, assertNotErrorPage() {},
      gotoApp: async (page, base, url) => {
        if (page === row) {
          const search = new URL(url, 'https://localhost');
          assert.equal(search.pathname, '/demographic/DemographicSearch');
          assert.equal(search.searchParams.get('keyword'), ',');
          assert.equal(search.searchParams.get('ptstatus'), 'active');
        } else visits.push(url);
        return { ok: () => true, status: () => 200 };
      },
    });
    return { result, visits };
  };
  const empty = run(null, false);
  assert.equal(await empty.result, null);
  assert.deepEqual(empty.visits, []);
  const noChart = { DRUGREF_DEMOGRAPHIC_NO: 'none' };
  const recovery = run(null, false, [], noChart);
  assert.equal(await recovery.result, null);
  assert.deepEqual(recovery.visits, ['/rx/choosePatient?demographicNo=1', 'Patient Search']);
  await assert.rejects(run(null, true, [], noChart).result, /read-only/);
  const explicit = run('42', true, [1, 1], {
    DRUGREF_DEMOGRAPHIC_NO: '7', DRUGREF_MISSING_DEMOGRAPHIC_NO: '9',
  });
  assert.equal(await explicit.result, '7');
  assert.deepEqual(explicit.visits, [
    '/rx/choosePatient?demographicNo=9', 'Patient Search',
    '/rx/choosePatient?demographicNo=7', '/rx/choosePatient?demographicNo=7',
  ]);
  const upgrade = run('42', false, [1], {}, 'a.rxBtn');
  assert.equal(await upgrade.result, '42');
  assert.deepEqual(upgrade.visits, ['/rx/choosePatient?demographicNo=42']);
  const noRx = run('42', false, [1], {}, 'a.encounterBtn');
  await assert.rejects(noRx.result, /without prescribing access/);
  assert.deepEqual(noRx.visits, []);
  const blocked = run(null, true);
  await assert.rejects(blocked.result, /refusing to rebuild/);
  assert.deepEqual(blocked.visits, []);
  for (const id of ['42', '1']) {
    const seeded = run(id, true);
    assert.equal(await seeded.result, id);
    assert.deepEqual(seeded.visits, Array(2).fill('/rx/choosePatient?demographicNo=' + id));
  }
  await assert.rejects(run('42', true, [0]).result, /nothing BEFORE/);
  await assert.rejects(run('42', true, [1, 0]).result, /NOTHING after/);
  await assert.rejects(run('bad', false).result, /invalid demographic/);
});
