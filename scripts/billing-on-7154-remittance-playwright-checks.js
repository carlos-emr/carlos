#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { randomInt } = require('node:crypto');
const { settleOperations } = require('./graceful-signal-cancellation');
const { trackWrite, retainFixtures, hasUncertainWrites } = require('./lib/uncertain-server-writes');
const { runWorkflow } = require('./lib/workflow-session');
const { check, stepRunner } = require('./lib/billing-on-step-runner');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { createOwnedPatient, removeOwnedPatient } = require('./lib/owned-patient');
const { readRegular, retireOwnedFile } = require('./lib/owned-file-retirement');
const { propertyValue } = require('./lib/download-contract');
const { createOutboxLedger } = require('./lib/mcedt-local-state');
const { createBillingFixture, openAdministration, openAdminFrame } = require('./billing-on-ohip-simulation-report-playwright-checks');
const { buildRemittance, uploadMohFile, raRow } = require('./billing-on-ra-import-playwright-checks');
const { adminFrame, navigates } = require('./billing-on-admin-config-playwright-checks');

const NAME = 'billing-on-7154-remittance';
const P_UPLOAD = '/servlet/io.github.carlos_emr.DocumentUploadServlet';
const REPORT_UPLOAD = '/oscarBilling/DocumentErrorReportUpload';
const textOf = async locator => (await locator.innerText()).replace(/\s+/g, ' ').trim();
const number = value => /^-?\d+(?:\.\d+)?$/.test(value || '') ? Number(value) : NaN;
const same = (left, right) => JSON.stringify(left) === JSON.stringify(right);

// A browser timeout can follow dispatch while the server is still mutating fixtures. Wait for the
// completed HTTP exchange and retain the whole browser's fixtures if its outcome cannot be known.
function observePost(context, route, action, timeout = 60000) {
  const receipts = new Map();
  const started = request => {
    if (request.method() !== 'POST' || !new URL(request.url()).pathname.endsWith(route)) return;
    let finish;
    const acknowledged = new Promise(resolve => { finish = resolve; });
    receipts.set(request, { finish, acknowledged });
  };
  const finished = async request => {
    const receipt = receipts.get(request);
    if (!receipt) return;
    try {
      const response = await request.response();
      receipt.finish(response && response.status() >= 200 && response.status() < 400);
    } catch {
      receipt.finish(false);
    }
  };
  const failed = request => receipts.get(request)?.finish(false);
  context.on('request', started);
  context.on('requestfinished', finished);
  context.on('requestfailed', failed);
  const operation = (async () => {
    let timer;
    try {
      const value = await action();
      check(receipts.size === 1, 'The browser did not dispatch exactly one expected POST');
      return value;
    } finally {
      try {
        const count = receipts.size;
        const confirmed = await Promise.race([
          Promise.all([...receipts.values()].map(r => r.acknowledged)),
          new Promise(resolve => { timer = setTimeout(() => resolve([false]), timeout); }),
        ]);
        if (receipts.size !== count || !confirmed.every(Boolean)) {
          retainFixtures(context);
          check(false, 'A dispatched POST has no confirmed outcome; owned fixtures retained for reconciliation');
        }
      } finally {
        clearTimeout(timer);
        context.off('request', started);
        context.off('requestfinished', finished);
        context.off('requestfailed', failed);
      }
    }
  })();
  trackWrite(context, operation);
  return operation;
}

function uploadDirs() {
  return [...new Set([
    process.env.RA_DOCUMENT_DIR || '/var/lib/carlos-emr/CarlosDocument/carlos/document',
    process.env.RA_EDT_INBOX || '/var/lib/carlos-emr/CarlosDocument/carlos/onEDTDocs/inbox',
  ].map(dir => {
    check(path.isAbsolute(dir) && fs.statSync(dir).isDirectory(), 'MOH upload directory is unavailable');
    return fs.realpathSync(dir);
  }))];
}

function candidates(dir, name) {
  return fs.readdirSync(dir).filter(entry => entry === name ||
    entry.startsWith(name + '-') && /^\d+$/.test(entry.slice(name.length + 1)));
}

function uploadLedger(s, names) {
  const dirs = uploadDirs();
  const payloads = new Map();
  for (const name of names) {
    check(dirs.every(dir => !candidates(dir, name).length), 'An upload filename or numbered copy already exists');
    check(s.sql.value('SELECT COUNT(*) FROM raheader WHERE filename=? OR filename LIKE ?', [name, name + '-%']) === '0',
      'An upload filename is already recorded');
    payloads.set(name, []);
  }
  for (const dir of dirs) for (const name of names) s.cleanup(() => {
    for (const entry of candidates(dir, name)) {
      retireOwnedFile(path.join(dir, entry), bytes => payloads.get(name).some(owned => bytes.equals(owned)));
    }
    check(!candidates(dir, name).length, 'An owned upload remains on disk');
  });
  return {
    dirs,
    async upload(admin, name, text) {
      check(payloads.has(name), 'An upload did not pass name preflight');
      payloads.get(name).push(Buffer.from(text, 'latin1'));
      const route = name.startsWith('P') ? P_UPLOAD : REPORT_UPLOAD;
      const result = await observePost(s.context, route, () => uploadMohFile(s, admin, name, text, route));
      check(result.status === 200, 'The upload did not reach the report page with HTTP 200');
      return result.frame;
    },
  };
}

function remittance(s, billing, label, names, claims, { unlinked = false } = {}) {
  const payable = s.marker + '-' + label;
  const ids = () => s.sql.rows('SELECT raheader_no,filename FROM raheader WHERE TRIM(payable)=? ORDER BY raheader_no',
    [payable]);
  check(!ids().length, 'The RA payable marker is already in use');
  s.cleanup(() => {
    for (const [id, name] of ids()) {
      check(names.includes(name), 'RA filename ownership changed');
      const details = s.sql.rows('SELECT billing_no,providerohip_no FROM radetail WHERE raheader_no=?', [id]);
      check(details.every(([bill, provider]) => provider === billing.ohipNo
        && (unlinked && bill === '-1' || claims.some(claim => claim.id === bill))), 'RA detail ownership changed');
      check(s.sql.value('SELECT COUNT(*) FROM billing_on_premium WHERE raheader_no=? AND NOT (providerohip_no <=> ?)',
        [id, billing.ohipNo]) === '0', 'RA premium ownership changed');
      s.sql.transaction([
        { query: 'DELETE FROM billing_on_premium WHERE raheader_no=? AND providerohip_no=?', parameters: [id, billing.ohipNo] },
        { query: 'DELETE FROM radetail WHERE raheader_no=? AND providerohip_no=?', parameters: [id, billing.ohipNo] },
        { query: 'DELETE FROM raheader WHERE raheader_no=? AND filename=? AND TRIM(payable)=?', parameters: [id, name, payable] },
      ]);
      check(s.sql.value('SELECT (SELECT COUNT(*) FROM radetail WHERE raheader_no=?) + (SELECT COUNT(*) FROM billing_on_premium WHERE raheader_no=?)',
        [id, id]) === '0', 'Owned RA children remain after cleanup');
    }
    check(!ids().length, 'Owned RA headers remain after cleanup');
  });
  const text = buildRemittance({ owned: billing, marker: payable, claims }).text;
  return { payable, ids, text };
}

function claim(billing, tag, code, paid) {
  const { id } = billing.addClaim({ tag, date: '2004-05-12', status: 'B', items: [{ code, fee: paid }] });
  return { id, code, fee: paid, paid, error: '' };
}

async function b1(s) {
  const billing = createBillingFixture(s);
  const name = 'P1' + s.marker.slice(7) + '.001';
  const files = uploadLedger(s, [name]);
  const claims = [claim(billing, 'B1-ob', 'P006A', '30.00'), claim(billing, 'B1-col', 'A004A', '12.00')];
  const ra = remittance(s, billing, 'B1', [name], claims);
  const admin = await openAdministration(s);
  await files.upload(admin, name, ra.text);
  const ids = ra.ids();
  check(ids.length === 1 && ids[0][1] === name, 'B1 import did not create its single RA header');
  const id = ids[0][0];
  const details = s.sql.rows('SELECT billing_no, service_code, amountpay FROM radetail WHERE raheader_no=? AND providerohip_no=?',
    [id, billing.ohipNo]);
  check(details.length === 2 && claims.every(c => details.some(d => d[0] === c.id && d[1] === c.code && number(d[2]) === number(c.paid))),
    'The RA did not retain its two linked claim payments');
  const frame = await openAdminFrame(admin, '/billing/CA/ON/ViewGenRA', 'table');
  const row = raRow(frame, ra.payable);
  const initialHeader = s.sql.value('SELECT content FROM raheader WHERE raheader_no=?', [id]);
  const summary = await observePost(s.context, '/ViewOnGenRASummary', () => s.popup(frame.page(), row.getByText('Summary', { exact: true }), 'B1-summary'));
  check(await summary.locator('select[name=proNo]').inputValue() === billing.ohipNo
    && await summary.locator('select[name=proNo] option[value=all]').count() === 0
    && number(await textOf(summary.locator('#amountPay'))) === 42,
  'The first summary view did not open on the provider with paid claims');
  check(s.sql.value('SELECT content FROM raheader WHERE raheader_no=?', [id]) === initialHeader,
    'Opening a summary changed stored header totals');
  await observePost(s.context, '/ViewOnGenRASummary', () => clickAndAwaitReload(summary, summary.locator('input[type=submit][value=Generate]')));
  const displayed = await summary.locator('#ra_table tbody tr').evaluateAll(rows => rows.map(r => Array.from(r.cells, c => c.innerText.trim())));
  check(claims.every(c => displayed.some(r => r[0] === c.id && r[6] === c.code && number(r[8]) === number(c.paid)))
    && number(await textOf(summary.locator('#amountPay'))) === 42, 'RA Summary did not display both payments totalling 42.00');
  const summaryOb = number(await textOf(summary.locator('#OBPay')));
  const saved = s.sql.value('SELECT content FROM raheader WHERE raheader_no=?', [id]);
  const storedOb = number(/<xml_ob_total>([0-9.]+)<\/xml_ob_total>/.exec(saved)?.[1]);
  const storedCo = number(/<xml_co_total>([0-9.]+)<\/xml_co_total>/.exec(saved)?.[1]);
  await summary.close();
  const report = await observePost(s.context, '/ViewGenRADesc', () => s.popup(frame.page(), row.getByText('Report', { exact: true }), 'B1-report'));
  const body = await textOf(report.locator('body'));
  const reportOb = number(/OB Total\s*:\s*([0-9.]+)/i.exec(body)?.[1]);
  const reportCo = number(/Colposcopy Total\s*:\s*([0-9.]+)/i.exec(body)?.[1]);
  check(summaryOb === 30 && storedOb === 30 && storedCo === 12 && reportOb === 30 && reportCo === 12,
    'Expected OB 30.00 and colposcopy 12.00; summary OB ' + summaryOb + ', stored ' + storedOb + '/' + storedCo
    + ', Report ' + reportOb + '/' + reportCo);
  if (s.config.screenshotDir) {
    // Crop to the two validated lines. The Report also contains clinic and accounting details.
    const clip = await report.evaluate(() => {
      const lines = [...document.body.childNodes].filter(n => n.nodeType === Node.TEXT_NODE);
      const ob = lines.find(n => /^\s*OB Total\s*:\s*30(?:\.0+)?\s*$/i.test(n.textContent));
      const co = lines.find(n => /^\s*Colposcopy Total\s*:\s*12(?:\.0+)?\s*$/i.test(n.textContent));
      if (!ob || !co || ob.nextElementSibling?.tagName !== 'BR' || ob.nextElementSibling.nextSibling !== co) return null;
      const range = document.createRange();
      range.setStartBefore(ob);
      range.setEndAfter(co);
      const rect = range.getBoundingClientRect();
      return { x: Math.floor(rect.left + scrollX), y: Math.floor(rect.top + scrollY),
        width: Math.ceil(rect.width) + 1, height: Math.ceil(rect.height) + 1 };
    });
    check(clip && clip.width > 1 && clip.height > 1, 'Could not isolate the two validated RA report totals for evidence');
    await report.screenshot({ path: path.join(s.config.screenshotDir, '7154-b1-ra-provider-totals.png'), clip });
  }
}

function malformedAccounting(text) {
  const lines = text.split('\r\n');
  check(lines.filter(line => line.startsWith('HR4')).length === 1, 'Malformed-reference fixture requires one HR4 record');
  return lines.map(line => line.startsWith('HR4') ? line.slice(0, 23) + '12-3'.padEnd(8) + line.slice(31) : line).join('\r\n');
}

async function b3(s) {
  const billing = createBillingFixture(s);
  const name = 'P3' + s.marker.slice(7) + '.001';
  const files = uploadLedger(s, [name]);
  const ra = remittance(s, billing, 'B3', [name], [claim(billing, 'B3', 'A004A', '12.00')], { unlinked: true });
  const frame = await files.upload(await openAdministration(s), name, malformedAccounting(ra.text));
  const failed = await frame.locator('.alert-danger').filter({ hasText: 'RA import failed' }).count();
  const details = s.sql.rows('SELECT d.billing_no,d.providerohip_no,d.service_code FROM radetail d JOIN raheader h ON h.raheader_no=d.raheader_no WHERE h.filename=? AND TRIM(h.payable)=?',
    [name, ra.payable]);
  check(!failed && ra.ids().length === 1 && same(details, [['-1', billing.ohipNo, 'A004A']]),
    'Malformed accounting number: RA import failed banner=' + Boolean(failed) + ', retained details=' + details.length
    + ', unlinked=' + details.filter(d => d[0] === '-1').length);
}

function raSnapshot(sql, ra) {
  return ra.ids().map(([id]) => ({
    header: sql.rows('SELECT * FROM raheader WHERE raheader_no=?', [id]),
    details: sql.rows('SELECT * FROM radetail WHERE raheader_no=? ORDER BY radetail_no', [id]),
    premiums: sql.rows('SELECT * FROM billing_on_premium WHERE raheader_no=? ORDER BY premium_id', [id]),
  }));
}

async function b4(s) {
  const names = ['PA0001.001', 'PA0001.002', 'P0' + s.marker.slice(7) + '.001'];
  const billing = createBillingFixture(s);
  const files = uploadLedger(s, names);
  const ra = remittance(s, billing, 'B4', names.slice(0, 2), [claim(billing, 'B4', 'A004A', '12.00')]);
  const empty = remittance(s, billing, 'B4zero', [names[2]], []);
  const admin = await openAdministration(s);
  await files.upload(admin, names[0], ra.text);
  const first = ra.ids();
  check(first.length === 1 && first[0][1] === names[0] && s.sql.value('SELECT COUNT(*) FROM radetail WHERE raheader_no=?',
    [first[0][0]]) === '1', 'First RA upload did not create its header and detail');
  const original = raSnapshot(s.sql, ra);
  const originals = files.dirs.map(dir => path.join(dir, names[0])).filter(file => fs.existsSync(file));
  check(originals.length > 0, 'The imported RA was not stored');
  const bytes = originals.map(file => fs.readFileSync(file));
  const again = await files.upload(admin, names[1], ra.text);
  const warning = await again.locator('.alert-warning').filter({ hasText: 'Remittance advice not imported' }).allInnerTexts();
  const named = warning.some(message => message.includes(names[0]));
  check(files.dirs.every(dir => !candidates(dir, names[1]).length),
    'The refused renamed RA remained in the document directory or inbox');
  check(originals.every((file, i) => fs.readFileSync(file).equals(bytes[i])),
    'Refusing a renamed RA changed the original file');
  const renamed = ra.ids();
  const originalUnchanged = same(raSnapshot(s.sql, ra), original);
  await files.upload(admin, names[2], empty.text);
  const zero = empty.ids();
  check(zero.length === 1 && s.sql.value('SELECT COUNT(*) FROM radetail WHERE raheader_no=?', [zero[0][0]]) === '0',
    'First zero-claim upload did not create a header with zero details');
  const emptyOriginal = raSnapshot(s.sql, empty);
  await files.upload(admin, names[2], empty.text);
  const emptyUnchanged = same(raSnapshot(s.sql, empty), emptyOriginal);
  const repeated = empty.ids();
  check(named && same(first, renamed) && same(zero, repeated) && originalUnchanged && emptyUnchanged, 'Renamed RA: original named=' + named + ', headers=' + renamed.length
    + ', original rows unchanged=' + originalUnchanged + '; repeated zero-claim RA: headers=' + repeated.length
    + ', original rows unchanged=' + emptyUnchanged);
}

function xReport(token) {
  return ('M01' + token.padEnd(20) + '00079' + 'MSG' + ' '.repeat(8) + 'FAKE RECORD').padEnd(79) + '\r\n';
}

async function b7(s) {
  const x = 'X1234.001', q = 'Q1234.001';
  const files = uploadLedger(s, [x, q]);
  const admin = await openAdministration(s);
  const tokens = ['A', 'B'].map(suffix => 'FAKE-' + s.marker.slice(-12) + suffix);
  const texts = tokens.map(xReport);
  for (let i = 0; i < texts.length; i++) {
    const frame = await files.upload(admin, x, texts[i]);
    const body = await textOf(frame.locator('body'));
    check(body.includes('Claim File Rejection Report') && body.includes(tokens[i]), 'X report did not parse the submitted M01 row');
  }
  const present = (dir, name, text) => readRegular(path.join(dir, name))?.bytes.equals(Buffer.from(text, 'latin1')) || false;
  const firstIntact = files.dirs.every(dir => present(dir, x, texts[0]));
  const secondPreserved = files.dirs.every(dir => present(dir, x + '-2', texts[1]));
  const refused = await files.upload(admin, q, xReport('FAKE-Q' + s.marker.slice(-10)));
  const refusal = (await textOf(refused.locator('body'))).includes('The File format is incorrect! Report cannot be generated.');
  const qCopies = files.dirs.reduce((count, dir) => count + candidates(dir, q).length, 0);
  check(firstIntact && secondPreserved && refusal && !qCopies, 'Repeat X upload: original intact=' + firstIntact
    + ', numbered copy intact=' + secondPreserved + '; unsupported Q: visible refusal=' + refusal + ', files=' + qCopies);
}

function feeLine(base, effective, termination, fees) {
  check(/^[A-Z]\d{3}$/.test(base) && /^\d{8}$/.test(effective) && /^\d{8}$/.test(termination)
    && fees.length === 5 && fees.every(fee => Number.isSafeInteger(fee) && fee >= 0 && fee < 1e11),
  'Invalid fixed-width fee schedule fixture');
  return base + effective + termination + fees.map(fee => String(fee).padStart(11, '0')).join('');
}

async function scheduleUpload(admin, rows, { flatFees = false, force = false } = {}) {
  const frame = await adminFrame(admin, '/billing/CA/ON/ViewBenefitScheduleUpload', 'input[name=importFile]');
  const form = frame.locator('form:has(input[name=importFile])');
  const hint = (await textOf(form)).includes('§4.11');
  await form.locator('input[name=importFile]').setInputFiles({
    name: 'FAKE-schedule.001', mimeType: 'text/plain', buffer: Buffer.from(rows.join('\r\n') + '\r\n', 'ascii'),
  });
  await form.locator('input[name=showChangedCodes]').check();
  await form.locator('input[name=showNewCodes]').check();
  await form.locator('input[name=forceUpdate]').setChecked(force);
  if (flatFees) {
    await form.locator('input[name=updateAssistantFees]').check();
    await form.locator('#updateAssistantFeesValue').fill('5.00');
    await form.locator('input[name=updateAnaesthetistFees]').check();
    await form.locator('#updateAnaesthetistFeesValue').fill('7.00');
  }
  await observePost(admin.context(), '/benefitScheduleUpload', () => navigates(admin, frame, form.locator('input[type=submit]')));
  check(new URL(frame.url()).pathname.endsWith('/benefitScheduleUpload'), 'Fee schedule preview did not reach its result');
  return { frame, hint };
}

function priceRow(frame, code) {
  return frame.locator('#sbForm tr').filter({ has: frame.getByRole('cell', { name: code, exact: true }) });
}

function feeState(sql, code) {
  return sql.rows('SELECT billingservice_no, billingservice_date, value, termination_date, description FROM billingservice WHERE service_code=? ORDER BY billingservice_no', [code]);
}

function seedFee(s, code, date, price) {
  const description = s.marker + '-' + code;
  check(s.sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=? AND billingservice_date=?', [code, date]) === '0',
    'Fixture fee version is already in use');
  const foreignHistory = () => feeState(s.sql, code).filter(row => row[4] !== description);
  const before = foreignHistory();
  // Marker and absent version establish ownership even when the INSERT acknowledgement is lost.
  s.cleanup(() => {
    s.sql.execute('DELETE FROM billingservice WHERE service_code=? AND description=? AND billingservice_date=?',
      [code, description, date]);
    check(same(foreignHistory(), before) && s.sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=? AND description=? AND billingservice_date=?',
      [code, description, date]) === '0', 'Fee cleanup did not preserve the original history and remove its owned version');
  });
  return s.sql.insertId("INSERT INTO billingservice (service_code,description,value,billingservice_date,termination_date,region) VALUES (?,?,?,?,'9999-12-31','ON')",
    [code, description, price, date]);
}

async function d2(s) {
  const codes = ['J102B', 'J102C', 'R441B', 'R441C'];
  const target = [26, 28.5, 5, 7], flat = [5, 7, 5, 7];
  const [[today, fileDate]] = s.sql.rows("SELECT CURDATE(), DATE_FORMAT(DATE_ADD(CURDATE(), INTERVAL 1 DAY),'%Y%m%d')");
  const histories = codes.map(code => feeState(s.sql, code));
  for (const [i, code] of codes.entries()) {
    check(!histories[i].some(row => row[1].replaceAll('-', '') === fileDate), 'A future-dated fee occupies the D2 file date');
    const latest = s.sql.rows('SELECT value FROM billingservice WHERE service_code=? AND billingservice_date<=CURDATE() ORDER BY billingservice_date DESC LIMIT 1', [code]);
    if (latest.length && ([target[i], flat[i]].includes(number(latest[0][0])) || !number(latest[0][0]))) {
      seedFee(s, code, today, '1.23');
    }
  }
  const before = codes.map(code => feeState(s.sql, code));
  const lines = ['J102', 'R441'].map(code => feeLine(code, fileDate, '99999999', [100000, 260000, 0, 0, 285000]));
  const { frame, hint } = await scheduleUpload(await openAdministration(s), lines, { flatFees: true });
  const observed = [];
  for (const code of codes) {
    const row = priceRow(frame, code);
    observed.push(await row.count() === 1 ? number(await textOf(row.locator('td').nth(3))) : NaN);
  }
  check(codes.every((code, i) => same(feeState(s.sql, code), before[i])), 'Preview changed a stored B/C fee');
  check(same(observed, target) && hint, 'J102B/C and R441B/C previewed ' + observed.join('/') + ', expected 26/28.50/5/7; §4.11 hint=' + hint);
}

function syntheticCode(s) {
  for (let attempt = 0; attempt < 100; attempt++) {
    const base = 'U' + String(randomInt(1000)).padStart(3, '0');
    if (s.sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code LIKE ?', [base + '%']) === '0') return base;
  }
  throw new Error('Could not allocate a synthetic fee code');
}

async function applyOne(admin, frame, code) {
  const row = priceRow(frame, code);
  check(await row.count() === 1, 'A unique preview row is required before applying a fee');
  const form = frame.locator('#sbForm');
  for (const box of await form.locator('input[name=change]:checked').all()) await box.uncheck();
  await row.locator('input[name=change]').check();
  await observePost(admin.context(), '/benefitScheduleChange', () => navigates(admin, frame, form.locator('input[type=submit]')));
  check(new URL(frame.url()).pathname.endsWith('/benefitScheduleChange'), 'Selected fee was not posted to the address that applies it');
}

async function d3(s) {
  const base = syntheticCode(s), code = base + 'A';
  const id = String(seedFee(s, code, '2025-01-01', '10.00'));
  const admin = await openAdministration(s);
  const line = feeLine(base, '20250101', '20260400', [100000, 0, 0, 0, 0]);
  let { frame } = await scheduleUpload(admin, [line]);
  const row = priceRow(frame, code);
  const listed = await row.count() === 1;
  let rawDate = false, appliedText = false, appliedImage;
  if (listed) {
    rawDate = (await textOf(row.locator('td').nth(7))) === '20260400';
    await applyOne(admin, frame, code);
    appliedText = (await frame.locator('li').allInnerTexts()).some(text => text.includes(code) && /terminates on\s+2026-04-01/i.test(text));
    if (s.config.screenshotDir && appliedText) {
      const result = frame.locator('li').filter({ hasText: code }).filter({ hasText: /terminates on\s+2026-04-01/i });
      check(await result.count() === 1, 'Could not isolate the owned fee termination for evidence');
      appliedImage = await result.screenshot();
    }
  }
  const stored = feeState(s.sql, code);
  const inPlace = stored.length === 1 && stored[0][0] === id && stored[0][3] === '2026-04-01';
  ({ frame } = await scheduleUpload(admin, [line]));
  const noRepeat = await priceRow(frame, code).count() === 0;
  // Exercise an actual malformed second line. Scope force-update only to this owned code.
  const alternative = feeLine(base, '20250101', '20260400', [110000, 0, 0, 0, 0]);
  ({ frame } = await scheduleUpload(admin, [alternative, 'BAD-LINE'], { force: true }));
  const namedLine = (await frame.locator('.alert-danger').allInnerTexts()).some(text => /Line 2 of the file could not be read/i.test(text));
  const unchanged = same(stored, feeState(s.sql, code));

  const other = syntheticCode(s), historical = other + 'A';
  const early = String(seedFee(s, historical, '2023-01-01', '9.00'));
  const later = String(seedFee(s, historical, '2025-01-01', '10.00'));
  // An inserted historical version is legitimate. Only this run owns this previously unused code.
  s.cleanup(() => {
    const foreign = s.sql.rows('SELECT billingservice_no FROM billingservice WHERE service_code=? AND description<>?', [historical, s.marker + '-' + historical]);
    check(!foreign.length, 'Historical fee fixture ownership changed');
    s.sql.execute('DELETE FROM billingservice WHERE service_code=? AND description=? AND billingservice_no NOT IN (?,?)',
      [historical, s.marker + '-' + historical, early, later]);
  });
  const historyLine = feeLine(other, '20240101', '20240400', [100000, 0, 0, 0, 0]);
  ({ frame } = await scheduleUpload(admin, [historyLine]));
  const historicalListed = await priceRow(frame, historical).count() === 1;
  if (historicalListed) await applyOne(admin, frame, historical);
  const history = feeState(s.sql, historical);
  const historicalRecorded = history.some(r => r[1] <= '2024-01-01' && number(r[2]) === 10 && r[3] === '2024-04-01');
  const laterRow = history.find(r => r[0] === later);
  const currentPreserved = laterRow?.[1] === '2025-01-01' && number(laterRow[2]) === 10 && laterRow[3] === '9999-12-31';
  check(listed && rawDate && appliedText && inPlace && noRepeat && namedLine && unchanged && historicalListed && historicalRecorded && currentPreserved,
    'Same-date termination: listed=' + listed + ', preview 20260400=' + rawDate + ', applied 2026-04-01=' + appliedText
    + ', same row ended=' + inPlace + ', repeat empty=' + noRepeat + '; malformed line 2 named=' + namedLine
    + ', fee unchanged=' + unchanged + '; historical line listed=' + historicalListed + ', historical term recorded=' + historicalRecorded
    + ', later fee preserved=' + currentPreserved);
  if (appliedImage) fs.writeFileSync(path.join(s.config.screenshotDir, '7154-d3-fee-termination.png'), appliedImage);
}


function chart(s, label) {
  const identify = () => s.sql.rows('SELECT demographic_no FROM demographic WHERE last_name=? AND first_name=? AND provider_no=?',
    [s.marker, label, s.provider]);
  check(!identify().length, 'The fixture patient already exists');
  s.cleanup(() => {
    const patients = identify();
    check(patients.length <= 1, 'Fixture patient identity is ambiguous');
    if (patients.length) removeOwnedPatient(s.sql, patients[0][0], s.marker);
    check(!identify().length, 'The fixture patient remains');
  });
  const id = createOwnedPatient(s.sql, { marker: s.marker, provider: s.provider, firstName: label });
  const hin = '9' + String(randomInt(1000000000)).padStart(9, '0');
  check(s.sql.value('SELECT COUNT(*) FROM demographic WHERE hin=?', [hin]) === '0', 'Synthetic health number is already in use');
  s.sql.execute("UPDATE demographic SET hin=?,ver='ZZ',hc_type='ON' WHERE demographic_no=? AND last_name=? AND first_name=?",
    [hin, id, s.marker, label]);
  check(same(identify(), [[id]]) && s.sql.value('SELECT hin FROM demographic WHERE demographic_no=?', [id]) === hin,
    'Synthetic health number did not reach its owned chart');
  return { id, hin };
}

function obecLine(hin, code) {
  return (hin + 'ZZ' + code).padEnd(27) + '20991231'.padEnd(58) + 'FAKE'.padEnd(30);
}

async function e2(s) {
  const patients = [chart(s, 'E2System'), chart(s, 'E2Account')];
  const names = ['R2', 'R9'].map(prefix => prefix + s.marker.slice(7) + '.001');
  const files = uploadLedger(s, names);
  for (const { id } of patients) s.sql.execute(
    "INSERT INTO demographiccust (demographic_no,cust1,cust2,cust3,cust4,content) VALUES (?,'','',?,'','')",
    [id, s.marker + '-preexisting-alert']);
  const states = () => patients.map(({ id }) => s.sql.rows(
    'SELECT d.ver,c.cust3 FROM demographic d JOIN demographiccust c ON c.demographic_no=d.demographic_no WHERE d.demographic_no=? AND d.last_name=?',
    [id, s.marker]));
  const before = states();
  check(before.every(v => same(v, [['ZZ', s.marker + '-preexisting-alert']])), 'Expected initial version and existing alert on both charts');
  const admin = await openAdministration(s);
  const lines = patients.map((p, i) => obecLine(p.hin, ['99', '9C'][i]));
  const together = await files.upload(admin, names[0], lines.join('\r\n') + '\r\n');
  const body = await textOf(together.locator('body'));
  const listed = await together.locator('tr:has(td.dataTable)').evaluateAll(rows => rows.map(r => Array.from(r.querySelectorAll('td.dataTable'), c => c.innerText.trim())));
  const both = patients.every((p, i) => listed.some(cells => cells[0] === p.hin && cells[1] === 'ZZ' && cells[2] === ['99', '9C'][i]));
  const skipCount = /skipped 2 row\(s\); 0 demographic record\(s\) were updated/i.test(body);
  const reasons = body.includes('health card validation system information') && body.includes('not authorized for health card validation');
  const unchangedAfterBoth = same(states(), before);
  const refused = /file format is incorrect|could not be fully parsed/i.test(body);
  const single = await files.upload(admin, names[1], lines[0] + '\r\n');
  const singleBody = await textOf(single.locator('body'));
  const afterSingle = states();
  const singleSkipped = /skipped 1 row\(s\); 0 demographic record\(s\) were updated/i.test(singleBody)
    && singleBody.includes('health card validation system information');
  check(both && skipCount && reasons && unchangedAfterBoth && singleSkipped && same(afterSingle, before),
    'Mixed 99/9C: both rows=' + both + ', refused=' + refused + ', two skipped=' + skipCount + ', both reasons=' + reasons
    + ', charts unchanged=' + unchangedAfterBoth + '; 99 alone: skipped=' + singleSkipped + ', invalid version=' + (afterSingle[0][0]?.[0] === '##')
    + ', charts unchanged=' + same(afterSingle, before));
}

const OBEC_NAME = /^OBECE\d{13}\.TXT$/;
const directoryNames = dir => fs.existsSync(dir) ? fs.readdirSync(dir) : [];
const outputNames = dir => directoryNames(dir).filter(name => OBEC_NAME.test(name));

function onlyIssuedOutput(dir, before, issued) {
  const after = new Set(directoryNames(dir));
  return !before.has(issued) && after.has(issued) && after.size === before.size + 1
    && [...before].every(name => after.has(name));
}

function obecRecords(bytes) {
  if (!bytes || !/^OBEC01\d{10}[A-Z]{2}\r(?:\nOBEC01\d{10}[A-Z]{2}\r)*\n?$/.test(bytes.toString('latin1'))) return [];
  return bytes.toString('latin1').trimEnd().split('\r\n');
}

async function e3(s) {
  const start = '2026-01-31';
  const dates = ['2026-02-28', '2026-03-01', '2026-03-28', '2026-03-29'];
  const eligible = () => s.sql.value("SELECT COUNT(DISTINCT d.demographic_no) FROM appointment a JOIN demographic d ON d.demographic_no=a.demographic_no WHERE a.appointment_date BETWEEN ? AND ? AND d.hin<>'' AND UPPER(d.hc_type) IN ('ON','ONTARIO')",
    [start, dates.at(-1)]);
  check(eligible() === '0', 'The OBEC window already contains eligible appointments before fixture setup');
  const properties = fs.readFileSync(process.env.CARLOS_PROPERTIES_FILE || '/etc/carlos-emr/carlos.properties', 'utf8');
  const dirs = ['DOCUMENT_DIR', 'ONEDT_OUTBOX'].map(key => {
    const dir = process.env[key] || propertyValue(properties, key);
    check(dir && path.isAbsolute(dir) && fs.statSync(dir).isDirectory(), 'An OBEC storage directory is unavailable');
    return fs.realpathSync(dir);
  });
  const doc = path.join(dirs[0], 'obec'), outbox = dirs[1];
  const hadDir = fs.existsSync(doc);
  check(!hadDir || fs.lstatSync(doc).isDirectory(), 'OBEC document directory is not a real directory');
  const initial = new Set(directoryNames(doc));
  const ledger = createOutboxLedger({ outbox });
  const originalOutbox = new Set(directoryNames(outbox));
  const patients = [];
  for (const [i, day] of dates.entries()) {
    const p = chart(s, 'E3Day' + i);
    patients.push(p);
    s.cleanup(() => {
      s.sql.execute('DELETE FROM appointment WHERE demographic_no=? AND appointment_date=? AND provider_no=? AND notes=?',
        [p.id, day, s.provider, s.marker]);
      check(s.sql.value('SELECT COUNT(*) FROM appointment WHERE demographic_no=? AND notes=?', [p.id, s.marker]) === '0',
        'An owned OBEC appointment remains');
    });
    s.sql.execute("INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,demographic_no,notes,status,createdatetime,creator) VALUES (?,?,'09:00','09:14',?,?,?,'t',NOW(),?)",
      [s.provider, day, s.marker, p.id, s.marker, s.provider]);
  }
  check(eligible() === '4', 'The OBEC window does not contain precisely the four eligible synthetic patients');
  const ownedRecords = patients.map(p => 'OBEC01' + p.hin + 'ZZ');
  const owns = bytes => {
    const records = obecRecords(bytes);
    return records.length > 0 && records.every(record => ownedRecords.includes(record));
  };
  // A failed response may have created a file in only one of the two locations.
  s.cleanup(() => ledger.restore());
  s.cleanup(() => {
    for (const name of outputNames(outbox).filter(n => !originalOutbox.has(n))) {
      const out = readRegular(path.join(outbox, name));
      check(out && owns(out.bytes), 'Unrecognized new OBEC outbox file retained');
      ledger.expect(name, out.bytes);
    }
  });
  s.cleanup(() => {
    for (const name of outputNames(doc).filter(n => !initial.has(n))) retireOwnedFile(path.join(doc, name), owns);
    check(!outputNames(doc).some(n => !initial.has(n)), 'An owned generated OBEC file remains');
    if (!hadDir && fs.existsSync(doc)) fs.rmdirSync(doc);
  });

  const admin = await openAdministration(s);
  const link = admin.locator('a[href$="/oscarReport/obec"]').first();
  const panel = link.locator('xpath=ancestor::div[contains(@class,"accordion-collapse")][1]');
  if (await panel.count() && !await panel.isVisible()) await admin.locator('[data-bs-target="#' + await panel.getAttribute('id') + '"]').click();
  await link.click();
  const form = admin.locator('#dynamic-content #obecForm');
  await form.waitFor();
  await admin.waitForFunction(() => !!window.jQuery && !!window.jQuery('#obecForm').data('validator'));
  await form.locator('input[name=xml_vdate]').fill(start);
  await form.locator('input[name=numDays]').fill('56');
  await form.evaluate(node => { node.dataset.submitted = 'yes'; });
  const [answer] = await observePost(s.context, '/oscarReport/obec', () => settleOperations([
    admin.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/oscarReport/obec')),
    form.locator('input[type=submit][value="Create Report"]').click(),
  ]));
  const posted = new URLSearchParams(answer.request().postData());
  check(answer.status() === 200 && posted.get('xml_vdate') === start && posted.get('numDays') === '56', 'OBEC did not accept the specified window');
  await admin.locator('#dynamic-content #obecForm:not([data-submitted])').waitFor();
  const created = admin.locator('#dynamic-content .alert-success a[href*="/servlet/OscarDownload"]');
  check(await created.count() === 1, 'OBEC did not issue a download');
  const href = new URL(await created.getAttribute('href'), admin.url());
  const name = href.searchParams.get('filename');
  check(OBEC_NAME.test(name) && href.searchParams.get('homepath') === 'obecdownload' && !initial.has(name) && !originalOutbox.has(name),
    'OBEC download did not identify a newly generated file');
  const [download] = await Promise.all([admin.waitForEvent('download'), created.click()]);
  const stream = await download.createReadStream();
  const parts = [];
  for await (const chunk of stream) parts.push(chunk);
  const bytes = Buffer.concat(parts);
  check(owns(bytes) && [doc, outbox].every(dir => readRegular(path.join(dir, name))?.bytes.equals(bytes)),
    'OBEC download and its two stored copies must contain identical owned records');
  check(onlyIssuedOutput(doc, initial, name) && onlyIssuedOutput(outbox, originalOutbox, name),
    'Generating one report must add only its issued filename to both storage directories');
  const records = obecRecords(bytes);
  const hits = ownedRecords.map(record => records.filter(row => row === record).length);
  check(same(hits, [1, 1, 1, 0]), 'OBEC counts for Feb 28 / Mar 1 / Mar 28 / Mar 29 were ' + hits.join('/') + ', expected 1/1/1/0');
}

async function workflow(session) {
  const cases = [
    ['7154-B1', b1], ['7154-B3', b3], ['7154-B4', b4], ['7154-B7', b7],
    ['7154-D2', d2], ['7154-D3', d3], ['7154-E2', e2], ['7154-E3', e3],
  ];
  const steps = stepRunner(session, { name: NAME, stepCount: cases.length });
  for (const [label, run] of cases) {
    await steps.run(label, () => run(session));
    if (hasUncertainWrites(session.context)) break;
  }
  steps.finish();
}

if (require.main === module) runWorkflow(NAME, workflow, { openPatient: true, openMaster: false });
module.exports = { workflow, feeLine, malformedAccounting, xReport, candidates, obecLine, obecRecords, raSnapshot, onlyIssuedOutput, observePost };
