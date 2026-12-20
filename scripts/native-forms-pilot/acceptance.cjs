/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

// Launch against exactly one fresh, local, synthetic deployment. No saved browser state.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {execFileSync} = require('node:child_process');
const {createHash} = require('node:crypto');
const {chromium} = require('playwright');
const {singleChart, source: src, combined: route, verifySaveReceipt} = require('./single-chart.cjs');
const base = 'http://127.0.0.1:13657/carlos';
const origin = new URL(base).origin;
const klass = 'Rourke2009',
  table = 'formRourke2009';
const release = 'bce7169ba20efb66e995d2f77acbcf642f5e5addabedc46abb2d4b9c315d0da0';
assert.equal(process.argv.length, 5, 'Pass fresh pilot directory, protected MariaDB client options and same-day stock reference directory');
const [root, client, stock] = process.argv.slice(2).map(p => fs.realpathSync(p));
const output = path.join(root, 'evidence');
const evidence = {
  screens: [],
  saves: [],
  reports: [],
  errors: [],
  ok: false
};
const write = () => fs.writeFileSync(path.join(output, 'result.json'), JSON.stringify(evidence, null, 2) + '\n');
const hash = b => createHash('sha256').update(b).digest('hex');
const original = JSON.parse(fs.readFileSync(path.join(root, 'expected.json'), 'utf8'));
assert.equal(hash(JSON.stringify(original)), 'e5ab85bd97a1c060e71d7a25cdbc2e41b7f33911afe1b4abe1c8beb842e46276');
assert.equal(hash(fs.readFileSync(path.join(root, 'stage/rourke-2009/manifest.json'))), release);
assert.equal(hash(fs.readFileSync(path.join(root, 'catalog.json'))), '7d2b34c5dbbe9e1d84647d3d11f1ef649ab763a661bb393b75da12fe779a794e');
const keys = Object.keys(original);
assert.equal(keys.length, 1227);
assert.equal(fs.statSync(client).mode & 0o077, 0, 'Use a private MariaDB options file');
const options = [
  '--defaults-file=' + client, '--protocol=tcp', '--host=127.0.0.1', '--port=13658',
  '--database=carlos_rourke_pilot', '--default-character-set=utf8mb4', '--skip-column-names', '--raw', '--batch'
];

function sql(statement) {
  return execFileSync('mariadb', options, {
    encoding: 'utf8',
    input: "SET SESSION time_zone='+00:00'; START TRANSACTION READ ONLY;\n" + statement + ";\nCOMMIT;\n",
    stdio: ['pipe', 'pipe', 'inherit']
  }).trimEnd();
}

function row(id, archive = false) {
  assert(Number.isSafeInteger(id) && id > 0);
  const fields = keys.map(k => "IFNULL(CONCAT('h',HEX(CAST(`" + k + "` AS BINARY))),'-')").join(',');
  const name = archive ? 'formRourke2009_archive' : table;
  const values = sql('SELECT ' + fields + ' FROM ' + name + ' WHERE demographic_no=555005 AND ID=' + id).split('\t');
  assert.equal(values.length, keys.length);
  return Object.fromEntries(keys.map((k, i) => [k, values[i] === '-' ? null : Buffer.from(values[i].slice(1), 'hex').toString('utf8')]));
}
const rows = () => sql('SELECT ID FROM formRourke2009 WHERE demographic_no=555005 ORDER BY ID').split('\n').map(Number);
const latest = () => rows().at(-1);

function reference(suffix) {
  const meta = JSON.parse(fs.readFileSync(path.join(stock, 'rourke-2009' + suffix + '.json'), 'utf8'));
  assert.equal(meta.status, 200);
  assert.equal(meta.scroll.length, 2);
  assert(meta.scroll.every(v => Number.isInteger(v) && v >= 0));
  return meta;
}

function compareScreens() {
  const captures = [['full', ''], ...['', '--p2', '--p3', '--p4'].map(s => ['viewport', s])];
  evidence.comparisons = captures.map(([mode, suffix]) => {
    const before = fs.readFileSync(path.join(stock, mode, 'rourke-2009' + suffix + '.png'));
    const after = fs.readFileSync(path.join(output, mode, 'blank' + suffix + '.png'));
    return {
      screen: mode + suffix,
      reference: hash(before),
      pilot: hash(after),
      matched: after.equals(before)
    };
  });
  write();
}
let browser, ctx, revisions;

// Printing opens Chromium's built-in PDF viewer. Its static resources have no HTTP origin.
function isPdfViewerAsset(method, url) {
  if (method !== 'GET' || !/^\/[A-Za-z0-9_./-]+\.(?:css|js|woff2)$/.test(url.pathname)) return false;
  return (url.protocol === 'chrome-extension:' && url.host === 'mhjfbmdgcfjbbpaeojofohoefgiehjai')
      || (url.protocol === 'chrome:' && url.host === 'resources');
}

async function initialize() {
  assert.equal(sql('SELECT DATABASE()'), 'carlos_rourke_pilot');
  assert.equal(sql("SELECT COUNT(*) FROM demographic"), '1');
  assert.equal(sql("SELECT COUNT(*) FROM demographic WHERE demographic_no=555005 AND first_name='Sam' AND last_name='DEMO'"), '1');
  assert.equal(sql("SELECT COUNT(*) FROM provider WHERE provider_no='999998'"), '1');
  assert.equal(sql("SELECT phase FROM native_form_partition_profile WHERE logical_name='formRourke2009'"), 'READY');
  const pin = sql("SELECT LOWER(HEX(manifest_sha256)) FROM native_form_ledger " +
      "WHERE record_id=734001 AND origin='OSCAR19' AND demographic_no=555005");
  assert.equal(pin, release);
  assert.deepEqual(rows(), [src]);
  const nextId = name => Number(sql('SELECT AUTO_INCREMENT FROM information_schema.TABLES ' +
      "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='" + name + "'"));
  evidence.firstId = nextId('formRourke2009_archive');
  revisions = singleChart(evidence.firstId);
  assert.equal(nextId('native_rourke2009'), evidence.firstId, 'Unexpected partition sequence');
  assert.deepEqual(row(src, true), original);
  assert.deepEqual(row(src), original);
  browser = await chromium.launch({
    headless: false,
    args: ['--hide-scrollbars'],
    executablePath: process.env.CHROMIUM || undefined
  });
  ctx = await browser.newContext({
    baseURL: base + '/form/' + route,
    locale: 'en-CA',
    timezoneId: 'America/Toronto',
    viewport: {
      width: 1280,
      height: 960
    },
    deviceScaleFactor: 1,
    serviceWorkers: 'block'
  });
  ctx.setDefaultTimeout(45000);
  ctx.setDefaultNavigationTimeout(80000);
  let logged = false;
  await ctx.route('**/*', async handler => {
    const req = handler.request(),
      u = new URL(req.url());
    if (isPdfViewerAsset(req.method(), u)) return handler.continue();
    if (u.origin === origin && u.pathname.startsWith('/carlos/') && !/\/eforms?(?:\/|$)/i.test(u.pathname)
        && ['GET', 'HEAD'].includes(req.method())) return handler.continue();
    if (!logged && u.origin === origin && u.pathname.split(';')[0] === '/carlos/login' && req.method() === 'POST') {
      logged = true;
      return handler.continue();
    }
    if (logged && u.origin === origin && u.pathname === '/carlos/form/formname' && req.method() === 'POST') {
      const d = req.headers()['content-type']?.includes('multipart') ? await new Response(req.postDataBuffer(), {
        headers: req.headers()
      }).formData() : new URLSearchParams(req.postData());
      if (d.get('demographic_no') === '555005' && d.get('form_class') === klass
          && ['preview', 'previewall', 'save'].includes(d.get('submit'))
          && d.get('form_link') === route + '.jsp' && d.get('nativePatch')) {
        return handler.continue();
      }
    }
    evidence.errors.push(`Blocked ${req.method()} ${req.resourceType()} request outside this trial`);
    return handler.abort();
  });
  const login = await ctx.newPage();
  const response = await login.goto(base + '/');
  assert(response.ok());
  const pending = login.waitForResponse(r => new URL(r.url()).pathname.split(';')[0] === '/carlos/login' && r.request().method() === 'POST', {
    timeout: 120000
  });
  console.log('Sign in once with the synthetic local clinician account within two minutes.');
  await pending;
  await login.waitForLoadState('load');
  assert(logged, 'No local sign-in');
  await login.close();
}

async function open(id, name, readOnly = false, panel = 0) {
  const page = await ctx.newPage();
  page.on('pageerror', err => evidence.errors.push('script ' + err.message.slice(0, 95)));
  page.on('console', m => {
    if (m.type() === 'error' && !m.text().startsWith('Failed to load resource: the server responded with a status of 409')) {
      evidence.errors.push(m.text().slice(0, 140));
    }
  });
  page.on('dialog', d => {
    if (d.type() !== 'confirm') evidence.errors.push('Unexpected dialog');
    return d.accept();
  });
  // Anchor the navigation to the local CARLOS form directory, including combined views.
  const response = await page.goto('/carlos/form/' + revisions.location(id, readOnly, panel));
  assert.equal(response.status(), 200, 'Unexpected GET ' + id + ' status ' + response.status());
  await verify(page, id, name, readOnly);
  if (panel) {
    const landing = await page.evaluate(() => {
      const context = JSON.parse(document.getElementById('structured-data').dataset.payload).context;
      const panels = document.querySelectorAll('#sheet > .form-grid');
      const current = panels[context.initialSpreadPanel - 1].getBoundingClientRect();
      const expected = Math.min(scrollX + current.left, document.documentElement.scrollWidth - innerWidth);
      return {selected: context.initialSpreadPanel, panels: panels.length, top: scrollY,
        aligned: Math.abs(scrollX - expected) <= 1, visible: current.left >= -1 && current.left < innerWidth};
    });
    assert.deepEqual(landing, {selected: panel, panels: 4, top: 0, aligned: true, visible: true});
  }
  return page;
}

async function verify(page, id, name, readOnly = false) {
  await page.waitForFunction(() => !document.getElementById('native-form')?.inert || document.querySelector('#status.alert-danger'));
  const result = await page.evaluate(() => {
    const form = document.querySelector('#native-form');
    if (!form) return {
      missing: true
    };
    const d = JSON.parse(document.getElementById('structured-data').dataset.payload);
    const visible = [...document.querySelectorAll('#sheet input,#sheet textarea,#sheet select')].filter(e => e.getBoundingClientRect().width);
    return {
      mounted: !form.inert,
      page: d.context.pageNumber,
      fields: Object.keys(d.definition.fields).length,
      id: form.elements.namedItem('formId').value,
      chart: form.elements.namedItem('demographic_no').value,
      link: form.elements.namedItem('form_link').value,
      ro: d.readOnly,
      rendered: visible.length,
      wrapped: [...document.querySelectorAll('#sheet textarea[wrap="hard"]')].map(node => node.dataset.binding).sort(),
      editable: visible.filter(e => !e.readOnly && !e.disabled).length,
      values: Object.fromEntries(visible
        .filter(e => e.dataset.binding && e.id === 'item-' + e.dataset.binding)
        .map(e => [e.dataset.binding, ['checkbox', 'radio'].includes(e.type) ? e.checked : e.value]))
    };
  });
  assert(result.mounted, 'Native UI unavailable on ' + id);
  assert.equal(result.id, String(id));
  assert.equal(result.chart, '555005');
  assert.equal(result.ro, readOnly);
  if (readOnly) assert.equal(result.editable, 0);
  const from = id ? row(id) : null;
  assert.equal(result.link, route + '.jsp');
  assert.equal(result.fields, 1217);
  assert.deepEqual(result.wrapped, ['c_birthRemarks', 'p1_pConcern2w']);
  assert.equal(Object.keys(result.values).length, 1217);
  if (!id) assert.equal(Object.keys(result.values).filter(k => k.endsWith('NotDiscussed') && result.values[k] === true).length, 347);
  let compared = 0;
  if (from) for (const [k, v] of Object.entries(result.values)) {
    assert(Object.hasOwn(from, k), k);
    const raw = from[k];
    const display = (raw ?? '').replace(/^(\d{4})-(\d\d)-(\d\d)$/, '$3/$2/$1');
    // A textarea DOM value always exposes LF. Check the exact stored CRLF separately below.
    const text = result.wrapped.includes(k) ? display.replaceAll('\r\n', '\n') : display;
    const expected = typeof v === 'boolean' ? raw === '1' : text;
    assert.equal(v, expected, 'Rendered answer ' + k + ' differs');
    compared++;
  }
  if (from) assert(compared === 1217, 'Insufficient reopened answers');
  if (name) {
    for (const d of ['full', 'viewport']) await page.screenshot({
      path: path.resolve(output, d, name + '.png'),
      fullPage: d === 'full',
      animations: 'disabled'
    });
  }
  if (name === 'blank') {
    for (const suffix of ['--p2', '--p3', '--p4']) {
      const meta = reference(suffix);
      await page.evaluate(pos => window.scrollTo(...pos), meta.scroll);
      await page.screenshot({
        path: path.resolve(output, 'viewport', 'blank' + suffix + '.png'),
        animations: 'disabled'
      });
    }
  }
  if (name === 'blank') compareScreens();
  const info = {
    name,
    id,
    fields: result.fields,
    rendered: result.rendered,
    compared,
    readOnly
  };
  evidence.screens.push(info);
  write();
  console.log(JSON.stringify(info));
  return page;
}
const target = (page, key) => page.locator('#item-' + key);

// The confirmed redirect can discard the XHR body before Playwright reads it.
// Observe just this response at the local endpoint, then deliver it unchanged.
async function captureSave(page, button, stale) {
  const endpoint = origin + '/carlos/form/formname';
  assert.equal(new URL(page.url()).origin, origin);
  const session = await page.context().newCDPSession(page);
  const captures = [];
  const failures = [];
  session.on('Fetch.requestPaused', async event => {
    const {requestId, request, responseStatusCode, responseHeaders} = event;
    try {
      assert.equal(request.url, endpoint);
      assert.equal(request.method, 'POST');
      assert.equal(responseStatusCode, stale ? 409 : 200);
      const types = responseHeaders.filter(header => header.name.toLowerCase() === 'content-type');
      assert.equal(types.length, 1);
      const {body, base64Encoded} = await session.send('Fetch.getResponseBody', {requestId});
      const bytes = Buffer.from(body, base64Encoded ? 'base64' : 'utf8');
      assert(bytes.length > 0);
      captures.push({bytes, contentType: types[0].value});
    } catch (error) {
      failures.push(error);
    } finally {
      try {
        await session.send('Fetch.continueRequest', {requestId});
      } catch (error) {
        failures.push(error);
      }
    }
  });
  try {
    await session.send('Fetch.enable', {patterns: [{urlPattern: endpoint, requestStage: 'Response'}]});
    const [result] = await Promise.all([
      page.waitForResponse(r => r.url() === endpoint && r.request().method() === 'POST', {timeout: 70000}),
      button.click()
    ]);
    if (failures.length) throw failures[0];
    assert.equal(captures.length, 1, 'Expected one server response');
    assert.equal(result.request().headers()['x-native-manual'], '1');
    assert.equal(result.request().resourceType(), 'xhr');
    assert.equal(result.status(), stale ? 409 : 200);
    assert.equal(captures[0].contentType, result.headers()['content-type']);
    return {result, receipt: stale ? null : JSON.parse(captures[0].bytes.toString('utf8'))};
  } finally {
    await session.detach();
  }
}

async function save(page, source, changes, stale = false) {
  const before = rows(),
    previous = source ? row(source) : null;
  for (const [key, value] of Object.entries(changes)) {
    const input = target(page, key);
    if (value === '@day') await input.dblclick();
    else if (typeof value === 'boolean') await input.setChecked(value);
    else if (key.startsWith('c_APGAR')) await input.selectOption(value);
    else await input.fill(value);
  }
  assert.deepEqual(row(src), original);
  const button = page.locator('button[data-action=save]').first();
  await button.focus();
  const editor = stale ? await page.locator('#native-form').elementHandle() : null;
  const location = page.url();
  const {result, receipt} = await captureSave(page, button, stale);
  const command = new URLSearchParams(result.request().postData());
  const patch = JSON.parse(command.get('nativePatch'));
  for (const key of ['c_birthRemarks', 'p1_pConcern2w']) assert(!command.has(key), 'Unexpected raw answer');
  if (source === 0) assert.equal(patch.c_birthRemarks, 'Reviewed after \r\nimport');
  const info = {
    source,
    stale,
    status: result.status(),
    keys: Object.keys(patch)
  };
  evidence.saves.push(info);
  write();
  assert.equal(command.get('formId'), String(source));
  for (const k of Object.keys(changes)) assert(Object.hasOwn(patch, k), 'Missing changed key ' + k);
  assert(info.keys.every(k => Object.hasOwn(changes, k) || k.startsWith('p1_breastFeeding1w')), 'Unexpected additional answers');
  if (stale) {
    await page.locator('#status.alert-danger:visible').waitFor();
    assert.equal(page.url(), location);
    assert(await editor.evaluate(form => form.isConnected && !form.inert));
    assert.equal(await target(page, 'p2_pConcern4m').inputValue(), changes.p2_pConcern4m);
    assert.deepEqual(row(source), previous);
    assert.deepEqual(rows(), before);
    info.draftRetained = true;
    write();
    return;
  }
  assert.equal(result.headers()['content-type'].split(';')[0].trim(), 'application/json');
  verifySaveReceipt(receipt, latest());
  await page.waitForFunction(id => document.getElementById('native-form')?.elements.namedItem('formId').value === id, String(receipt.formId), {
    timeout: 60000
  });
  await page.waitForLoadState('load');
  const after = rows(),
    id = after.at(-1),
    saved = row(id);
  assert.equal(receipt.formId, id);
  info.receipt = receipt;
  info.id = id;
  assert.equal(after.length, before.length + 1);
  assert(id > source);
  assert.equal(saved.provider_no, '999998');
  for (const [k, v] of Object.entries(patch)) {
    const expected = typeof v === 'boolean' ? v ? '1' : '0' : v.replace(/^(\d\d)\/(\d\d)\/(\d{4})$/, '$3-$2-$1');
    assert.equal(saved[k], expected, 'Stored answer ' + k);
  }
  if (previous) {
    assert.deepEqual(row(source), previous);
    info.preserved = 0;
    const replaced = new Set(['ID', 'formEdited', 'provider_no', ...Object.keys(patch)]);
    for (const key of keys) if (!replaced.has(key)) {
      assert.equal(saved[key], previous[key], 'Unexpected modification to ' + key);
      info.preserved++;
    }
  }
  const ledger = sql("SELECT form_key,edition,LOWER(HEX(manifest_sha256)),source_id,lastUpdateUser,origin " +
      "FROM native_form_ledger WHERE native_table='" + table + "' AND record_id=" + id + " AND demographic_no=555005").split('\t');
  assert.deepEqual(ledger, ['rourke-2009', '2009', release, String(source), '999998', 'MOUNTED']);
  info.ledger = true;
  write();
  await verify(page, id, 'saved-' + id, false);
  revisions.confirmAppend(id, after);
  return id;
}

async function pdf(name, response) {
  const buf = await response.body(),
    status = response.status(),
    mime = response.headers()['content-type'];
  console.log('report', name, status, mime, buf.length);
  assert.equal(status, 200);
  assert(mime.startsWith('application/pdf'));
  const location = path.resolve(output, name + '.pdf');
  fs.writeFileSync(location, buf);
  const n = Number(execFileSync('pdfinfo', [location], {
    encoding: 'utf-8'
  }).match(/Pages:\s*(\d+)/)[1]);
  assert(n > 0);
  const text = execFileSync('pdftotext', ['-raw', location, '-'], {
    encoding: 'utf8',
    maxBuffer: 8000000,
    stdio: ['ignore', 'pipe', 'inherit']
  });
  const result = {
    name,
    status,
    bytes: buf.length,
    pages: n,
    notDiscussed: (text.match(/Not discussed/gi) || []).length
  };
  const short = Object.entries({
    headUrl: 1,
    lengthUrl: 2,
    notesUrl: 3
  }).find(([k]) => name.endsWith(k));
  assert.equal(n, short ? short[1] : 11);
  if (!short) assert.equal(result.notDiscussed, name.startsWith('source-') || name.startsWith('fresh-') ? 347 : 346);
  evidence.reports.push(result);
  write();
  return text;
}

async function reportSaved(id, name, reports = ['printUrl', 'fullReportUrl', 'notesUrl', 'lengthUrl', 'headUrl']) {
  const page = await open(id, 'history-' + id, true);
  const links = await page.evaluate(() => JSON.parse(document.getElementById('structured-data').dataset.payload).context);
  for (const key of reports) {
    assert(links[key]?.startsWith('/carlos/form/'), 'Missing ' + key);
    const url = new URL(links[key], origin);
    assert.equal(url.origin, origin);
    assert.equal(url.searchParams.get('demographic_no'), '555005');
    if (key === 'fullReportUrl') assert.equal(url.searchParams.get('formId'), String(id));
    const response = await ctx.request.get(url.href, {
      maxRedirects: 0
    });
    const text = await pdf(name + '-' + key, response);
    if (key.toLowerCase().includes('print') || key === 'fullReportUrl') {
      if (id === src) assert(text.includes('Routine delivery'), 'Original remarks missing');
      if (row(id).p1_pNutrition1w === 'Continuation review') assert(text.includes('Continuation review'), 'Absent continuation');
      assert(!text.includes('Unsaved review'), 'Unsaved value persisted');
    }
  }
  await page.close();
}

async function preview(id) {
  const before = rows(),
    previous = id ? row(id) : null;
  const page = await open(id, id ? 'preview' : 'fresh-preview');
  await target(page, 'p1_pNutrition1w').fill('Unsaved review');
  const result = page.waitForResponse(r => new URL(r.url()).pathname === '/carlos/form/formname' && r.request().method() === 'POST', {
    timeout: 65000
  });
  await page.locator('button[data-action=browserPrint]').first().click();
  const text = await pdf(id ? 'preview-all' : 'fresh-preview', await result);
  assert(text.includes('Unsaved review'), 'Unsaved supplemental item not printed');
  assert.deepEqual(rows(), before);
  if (id) assert.deepEqual(previous, row(id));
  await page.close();
}

async function exercise() {
  await initialize();
  await (await open(0, 'blank')).close();
  const first = await open(src, 'original');
  const concurrent = await open(src, null);
  const updated = await save(first, src, {
    c_APGAR1min: '8',
    p1_pConcern1w: 'First concern',
    p2_pConcern4m: 'Évaluation',
    p3_pConcern9m: 'Follow up',
    p4_pConcern18m: 'Follow up 4',
    p1_breastFeeding1wOk: true,
    p1_alcohol: true,
    p1_date1w: '@day',
    p1_ht1w: '52.3',
    p1_pNutrition1w: 'Continuation review'
  });
  await save(concurrent, src, {
    p2_pConcern4m: 'Rejected stale'
  }, true);
  await concurrent.close();
  const changed = await save(first, updated, {
    p3_pConcern9m: 'Updated',
    p1_alcohol: false
  });
  await first.close();
  assert.equal(row(updated).p1_alcohol, '1');
  assert.equal(row(changed).p1_alcohol, '0');
  assert.deepEqual(evidence.saves.map(s => s.preserved || 0), [1211, 0, 1222]);
  await preview(latest());
  await reportSaved(src, 'source');
  await reportSaved(changed, 'latest');
  await preview(0);
  const page = await open(0, 'new');
  const created = await save(page, 0, {
    c_birthRemarks: 'Reviewed after import',
    p1_pConcern1w: 'First visit',
    p2_pConcern4m: '4 months',
    p3_pConcern9m: '9 months',
    p4_pConcern18m: '18 months'
  });
  await page.close();
  assert.equal(row(created).c_birthRemarks, 'Reviewed after \r\nimport');
  const defaults = keys.filter(key => key.endsWith('NotDiscussed'));
  assert.equal(defaults.length, 347);
  const fresh = row(created);
  assert(defaults.every(key => fresh[key] === '1'), 'Missing initial choices on the new visit');
  await reportSaved(created, 'fresh', ['fullReportUrl']);
  const ids = rows();
  assert.deepEqual(ids, [src, updated, changed, created]);
  for (const id of ids) await (await open(id, 'release-' + id, id !== latest())).close();
  for (const panel of [1, 2, 3, 4]) await (await open(src, 'alias-' + panel, true, panel)).close();
  const wrong = await ctx.request.get(base + '/form/' + route + '?demographic_no=555005&formId=734000', {
    maxRedirects: 0
  });
  assert([403, 404].includes(wrong.status()), 'Unknown record must be refused');
  assert.deepEqual(row(src, true), original);
  assert.deepEqual(row(src), original);
  for (const suffix of ['', '_p1', '_p2', '_p3', '_p4']) {
    assert.equal(sql('SELECT ID FROM native_rourke2009' + suffix + ' ORDER BY ID'), ids.slice(1).join('\n'));
  }
  const pins = sql("SELECT COUNT(*) FROM native_form_ledger WHERE native_table='formRourke2009' " +
      "AND demographic_no=555005 AND lastUpdateUser='999998' AND LOWER(HEX(manifest_sha256))='" + release + "'");
  assert.equal(pins, '4');
  assert.equal(evidence.reports.length, 13);
  assert.deepEqual(evidence.errors, []);
  assert(evidence.comparisons.every(c => c.matched), 'Stock images differ. Review the captured screenshots.');
  evidence.ok = true;
  console.log('Pilot passed. Inspect the screenshots and PDF continuations in the local evidence directory.');
}
fs.mkdirSync(output, {
  mode: 0o700
});
for (const mode of ['viewport', 'full']) fs.mkdirSync(path.join(output, mode));
exercise().catch(e => {
  console.error(e.name, e.message.slice(0, 180));
  process.exitCode = 1;
}).finally(async () => {
  write();
  await browser?.close();
});
