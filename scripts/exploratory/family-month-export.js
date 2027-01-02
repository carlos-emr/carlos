// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// FINAL, state-changing step. Generate a local file on an isolated synthetic demo.
// Never transmit, upload, or add the raw file or its account map to git.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { execFileSync } = require('node:child_process');
const path = require('node:path');
const { withFixtureLock } = require('./fixture-db');
const h = require('../lib/playwright-harness');
const { app, base, legacy, config, sql, login, field, compact } = require('./billing-pairs');
const { jobs, provider } = require('./family-month');
const directory = path.resolve(process.argv[2], app);
const inputs = () =>
  sql(`SELECT h.id,h.appointment_no,h.billing_date,h.billing_time,h.demographic_no,h.pay_program,
 h.status,h.header_id,h.hin,h.ver,h.dob,h.ref_num,h.facilty_num,h.location,i.service_code,i.fee,i.ser_num,i.service_date,i.dx,i.status,h.total
 FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id=h.id
 WHERE h.provider_no=? ORDER BY h.appointment_no,i.id`, [provider]);
const disks = () =>
  sql(`SELECT d.ohipfilename,d.claimrecord,d.total,d.status,f.claimrecord,f.total,f.status,d.id
 FROM billing_on_diskname d JOIN billing_on_filename f ON d.id=f.disk_id WHERE f.providerno=?`, [provider]);
const put = (name, obj) =>
  fs.writeFileSync(path.join(directory, name), JSON.stringify(obj), { mode: 0o600, flag: 'wx' });
async function main() {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(process.env.QA_7277_FAMILY_MONTH, 'yes');
  assert.equal(process.env.QA_7277_LOCAL_FILE, 'yes');
  assert.equal(String(config.baseUrl), 'http://127.0.0.1:19081/carlos');
  return withFixtureLock(sql, generate);
}
async function generate() {
  assert.deepEqual(sql("SELECT provider_no FROM provider WHERE ohip_no='960728' AND last_name='FAKE-FAMILY'"), [
    [provider],
  ]);
  const before = inputs();
  assert.equal(before.length, 492);
  assert.deepEqual(disks(), []);
  assert.equal(sql("SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no='727727'")[0][0], '400');
  for (const j of jobs) {
    const rows = before.filter((r) => r[1] === String(j.appt));
    assert.equal(rows.length, j.codes.length);
    for (const r of rows) {
      assert.equal(r[2], j.day);
      assert.equal(r[4], String(j.patient));
      assert.equal(r[6], j.payer[0]);
      assert.equal(r[8], '9000' + j.patient);
      assert.ok(j.codes.includes(r[14]));
    }
  }
  fs.mkdirSync(directory, { recursive: true, mode: 0o700 });
  const browser = await h.launchBrowser(config);
  try {
    const context = await login(browser);
    const p = await context.newPage();
    p.setDefaultTimeout(90000);
    p.on('dialog', async (d) => {
      console.error(d.message().slice(0, 160));
      await d.dismiss();
    });
    const open = async () => p.goto(base + '/billing/CA/ON/' + (legacy ? 'billingONMRI.jsp' : 'ViewBillingONMRI'));
    await open();
    const form = p.locator('form[name=form1]');
    await field(p, legacy ? 'provider' : 'providers').selectOption(provider);
    await field(p, 'billcenter').selectOption('N');
    await field(p, 'useProviderMOH').uncheck();
    for (const [name, date] of [
      ['xml_vdate', '2026-11-01'],
      ['xml_appointment_date', '2026-11-30'],
    ]) {
      const input = p.locator('#' + name);
      await input.fill(date);
      await p.locator('body').click({ position: { x: 2, y: 2 } });
      assert.equal(await input.inputValue(), date);
    }
    assert.equal(await field(p, legacy ? 'provider' : 'providers').inputValue(), provider);
    assert.equal(await field(p, 'billcenter').inputValue(), 'N');
    assert.equal(
      await form.evaluate((f) => f.action),
      base + '/billing/CA/ON/' + (legacy ? 'ongenreport.jsp' : 'ViewOngenreport')
    );
    if (process.env.EXPORT_PREVIEW === 'yes') {
      console.log(app, 'ready');
      return;
    }
    put('before.json', before);
    const [res] = await Promise.all([p.waitForNavigation(), form.locator('[name=Submit]').click()]);
    console.error(app, res.status(), compact(await p.locator('body').innerText()).slice(0, 510));
    const disk = disks();
    put('after.json', inputs());
    put('disks.json', disk);
    assert.equal(disk.length, 1);
    const filename = disk[0][0];
    assert.match(filename, /^H[A-L]960728\.\d{3}$/i);
    const home = legacy ? '/var/lib/OscarDocument/oscar' : '/var/lib/CarlosDocument/carlos';
    const bytes = execFileSync('docker', [
      'exec',
      legacy ? 'o19qa' : 'beta11qa',
      'cat',
      home + '/billing/download/' + filename,
    ], { timeout: 30000 });
    fs.writeFileSync(path.join(directory, filename), bytes, { mode: 0o600, flag: 'wx' });
    await open();
    const link = p.locator('a[href*="filename=' + filename + '"]').first();
    await link.waitFor({ state: 'attached' });
    const url = new URL(await link.getAttribute('href'), p.url());
    assert.equal(url.origin, new URL(base).origin);
    assert.ok(url.pathname.endsWith(legacy ? '/servlet/OscarDownload' : '/billing/CA/ON/OhipFileDownload'));
    const response = await context.request.get(url.href, { maxRedirects: 0 });
    const body = await response.body();
    const receipt = {
      app,
      http: response.status(),
      fileBytes: bytes.length,
      downloadBytes: body.length,
      identical: bytes.equals(body),
    };
    put('download.json', receipt);
    console.log(JSON.stringify(receipt));
    assert.ok(receipt.identical);
  } finally {
    await browser.close();
  }
}
main().catch((e) => {
  console.error(e.stack.slice(0, 540));
  process.exitCode = 1;
});
