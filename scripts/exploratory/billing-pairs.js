// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in, local disposable Docker demos only. Leaves synthetic claims
// for review. Never runs a submission, export or adjudication.
'use strict';
const assert = require('node:assert/strict');
const { bulk, dockerDb, withFixtureLock } = require('./fixture-db');
const h = require('../lib/playwright-harness');
const jobs = require('./billing-pair-plan');
const config = h.readConfig();
const legacy = process.env.QA_7277_OSCAR19 === 'yes';
const base = legacy ? 'http://127.0.0.1:19083/oscar' : config.baseUrl;
const app = legacy ? 'OSCAR19' : 'CARLOS';
const month = '2026-11';
const date = (d) => month + '-' + String(d).padStart(2, '0');
const prices = [
  ['X729A', '12.34', 1],
  ['X729A', '23.45', 7],
  ['X730A', '5.67', 7],
  ['X731A', '11.11', 1],
  ['X732A', '3.57', 1],
  ['X733A', '0.05', 1],
  ['X735A', '0.00', 1, '0.10'],
  ['X736A', '0.00', 1, '0.20'],
  ['X737A', '0.00', 1, '0.10'],
  ['X738A', '0.00', 1, '0.10'],
];
const field = (p, key) => p.locator('[name="' + key + '"]').first();
const compact = (s) => s.replace(/\s+/g, ' ').trim();
const debug = (...args) => {
  if (process.env.PAIR_DEBUG) console.error(...args);
};
const sql = dockerDb(legacy ? 'oscar' : 'carlos');
function checkDemo() {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(process.env.QA_7277_BILLING_PAIRS, 'yes');
  assert.equal(String(config.baseUrl), 'http://127.0.0.1:19081/carlos');
}
function prepare() {
  assert.deepEqual(
    sql("SELECT provider_no FROM provider WHERE provider_no='999998' AND ohip_no='' AND billing_no=''"),
    [['999998']]
  );
  assert.deepEqual(
    sql(
      "SELECT service_code FROM billingservice WHERE service_code IN ('X729A','X730A','X731A','X732A','X733A','X734A','X735A','X736A','X737A','X738A')"
    ),
    []
  );
  assert.deepEqual(sql("SELECT service_code FROM billingperclimit WHERE service_code IN ('X737A','X738A')"), []);
  sql.transaction([
    { query: `INSERT INTO billingperclimit(service_code,min,max,effective_date) VALUES
        ('X737A','1.50','3.00','2026-11-01'),('X737A','2.00','4.50','2026-11-07'),('X738A','2.00','4.50','2026-11-07')` },
    { query: "UPDATE provider SET ohip_no='960727',billing_no='960727' WHERE provider_no='999998' AND ohip_no='' AND billing_no=''" },
    bulk('INSERT INTO billingservice(service_code,description,value,billingservice_date,region,anaesthesia,percentage)',
      "(?,'FAKE-PAIR7277',?,?,'ON','00',?)",
      prices.map(([code, fee, day, perc]) => [code, fee, date(day), perc ?? null])),
  ]);
}
function restore() {
  // Only recover a committed PAIR fixture. A missing or edited marker needs manual review.
  const installed = sql("SELECT service_code,billingservice_date FROM billingservice WHERE description='FAKE-PAIR7277'");
  assert.deepEqual(installed.sort(), prices.map(([code, , day]) => [code, date(day)]).sort(),
    'Expected the complete synthetic fee set before restoring');
  sql.transaction([
    { query: `DELETE FROM billingperclimit
        WHERE (service_code='X737A' AND effective_date='2026-11-01' AND min=1.50 AND max=3.00)
           OR (service_code IN ('X737A','X738A') AND effective_date='2026-11-07' AND min=2.00 AND max=4.50)` },
    { query: "DELETE FROM billingservice WHERE description='FAKE-PAIR7277' AND service_code IN ('X729A','X730A','X731A','X732A','X733A','X735A','X736A','X737A','X738A')" },
    { query: "UPDATE provider SET ohip_no='',billing_no='' WHERE provider_no='999998' AND ohip_no='960727' AND billing_no='960727'" },
  ]);
}
function seed(id) {
  assert.ok(Number.isSafeInteger(id) && id >= 727730 && id < 730000);
  assert.deepEqual(sql('SELECT id FROM billing_on_cheader1 WHERE demographic_no=?', [id]), []);
  sql(`INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,
    sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver,middleNames,pref_name,
    lastUpdateUser,address,city,postal,phone,phone2,email,chart_no,family_doctor,patient_status_date,date_joined)
    VALUES (?,?,'Control','1980','01','02','F','AC','999998','ON','ON','NR',NOW(),'9876543217','ZZ',
    '','','999998','FAKE-ROAD','Ottawa','K1A0B1','','','',?,'',CURDATE(),CURDATE())`, [id, 'FAKE-PAIR' + id, 'QA' + id]);
}
const stored = (id) =>
  sql(`SELECT h.id,h.billing_date,h.total,h.location,h.ref_num,h.pay_program,h.man_review,h.status,
  h.visittype,h.provider_no,i.service_code,i.ser_num,i.service_date,i.fee,i.dx,i.dx1,i.dx2,h.facilty_num,h.admission_date,1
  FROM billing_on_cheader1 h LEFT JOIN billing_on_item i ON i.ch1_id=h.id
  WHERE h.demographic_no=? ORDER BY h.billing_date,h.id,i.id`, [id]).map((r) => r.slice(0, -1));
async function login(browser) {
  const c = await browser.newContext({ timezoneId: 'America/Toronto' });
  c.setDefaultTimeout(30000);
  if (!legacy) await h.login(c, config, h.createRecorder());
  else {
    const { O19_USER, O19_PASSWORD, O19_PIN } = process.env;
    assert.ok(O19_USER && O19_PASSWORD && O19_PIN, 'Set the local OSCAR demo login');
    const p = await c.newPage();
    await p.goto(base + '/');
    await p.locator('#username').fill(O19_USER);
    await p.locator('#password2').fill(O19_PASSWORD);
    await p.locator('#pin2').pressSequentially(O19_PIN);
    await Promise.all([p.waitForNavigation(), p.locator('button[name=submit]').click()]);
    assert.match(await p.title(), /Appointment Access/);
  }
  return c;
}
async function openForm(c, id, hospital) {
  const master = await c.newPage();
  const path = legacy ? '/demographic/demographiceditdemographic.jsp' : '/demographic/DemographicEdit';
  assert.equal((await master.goto(base + path + '?demographic_no=' + id)).status(), 200);
  assert.ok((await master.locator('body').innerText()).includes('FAKE-PAIR' + id));
  const link = legacy
    ? hospital
      ? '[onclick*="billingShortcutPg1.jsp"]'
      : '[onclick*="billing.do?billRegion=ON"]'
    : hospital
      ? 'a[href*="billingShortcutPg1View"]'
      : 'a[href*="billRegion=ON"]';
  const [p] = await Promise.all([master.waitForEvent('popup'), master.locator(link).first().click()]);
  await p.waitForLoadState();
  p.setDefaultTimeout(25000);
  if (process.env.PAIR_DEBUG)
    debug(await p.title(), new URL(p.url()).pathname, compact(await p.locator('body').innerText()).slice(0, 220));
  if (process.env.PAIR_DEBUG)
    debug(
      await p
        .locator('select[name^=xml_],input[type=submit]')
        .evaluateAll((es) => es.map((e) => [e.name, e.value]))
    );
  await field(p, 'xml_provider').waitFor();
  return p;
}
async function history(c, id, onOpen) {
  const p = await c.newPage();
  const path = legacy ? '/billing/CA/ON/billinghistory.jsp' : '/billing/CA/ON/ViewBillingONHistory';
  const res = await p.goto(base + path + '?demographic_no=' + id);
  assert.equal(res.status(), 200);
  const rows = await p
    .locator('tr')
    .evaluateAll((es) =>
      es
        .filter((e) => e.cells.length >= 8 && e.querySelector('[onclick*="billing_no="]'))
        .map((e) => [...e.cells].slice(0, 8).map((a) => a.innerText.trim()))
    );
  debug('history', rows);
  if (onOpen) await onOpen(p);
  return rows.map(([key, , day, type, code, dx, balance, total]) => [
    key.match(/\d+/)?.[0],
    day,
    type,
    code,
    dx,
    total,
    balance,
  ]);
}
async function run(c, job, id) {
  seed(id);
  const p = await openForm(c, id, !!job.days);
  const result = { app, name: job.name, alerts: [] };
  p.on('dialog', async (d) => {
    result.alerts.push(compact(d.message()));
    await d.accept();
  });
  await operate(p, job, result);
  result.rows = stored(id);
  result.history = await history(c, id);
  if (job.post) await amend(c, id, result, job.post);
  return result;
}
async function main() {
  checkDemo();
  return withFixtureLock(sql, runPairs);
}
async function runPairs() {
  if (process.env.PAIR_RESTORE_ONLY === 'yes') return restore();
  const start = Number(process.env.PAIR_FIRST_ID || 727730);
  const filter = new RegExp(process.env.PAIR_CASES || '.');
  const browser = await h.launchBrowser(config);
  try {
    prepare();
    // Synchronous cleanup completes while the database lock is still held.
    const interrupt = (signal) => {
      try {
        restore();
      } finally {
        process.exit(signal === 'SIGINT' ? 130 : 143);
      }
    };
    process.once('SIGINT', interrupt);
    process.once('SIGTERM', interrupt);
    try {
      const c = await login(browser);
      for (const [i, job] of jobs.entries()) {
        if (!filter.test(job.name)) continue;
        const existing = new Set(c.pages());
        try {
          console.log(JSON.stringify(await run(c, job, start + i)));
        } catch (e) {
          console.error('%s %s', job.name, e.stack.slice(0, 700));
          process.exitCode = 1;
        } finally {
          for (const p of c.pages()) if (!existing.has(p)) await p.close().catch(() => {});
        }
      }
    } finally {
      process.off('SIGINT', interrupt);
      process.off('SIGTERM', interrupt);
      restore();
    }
  } finally {
    await browser.close();
  }
}
if (require.main === module)
  main().catch((e) => {
    console.error(e.message);
    process.exitCode = 1;
  });
async function calendar(p, days) {
  await p.locator('#trigger').click();
  if (legacy) {
    const cal = p.locator('.calendar:visible');
    for (let i = 0; i < 60; i++) {
      const title = (await cal.locator('td.title').innerText()).trim();
      if (title === 'November, 2026') break;
      const current = Date.parse(title.replace(',', ' 1,') + ' 12:00');
      assert.ok(Number.isFinite(current));
      await cal
        .locator('td.nav')
        .filter({ hasText: current > Date.UTC(2026, 10, 1, 12) ? '‹' : '›' })
        .click();
    }
    assert.equal((await cal.locator('td.title').innerText()).trim(), 'November, 2026');
    for (const d of days)
      await cal
        .locator('tbody td.day:not(.wn):not(.othermonth)')
        .getByText(String(d), { exact: true })
        .first()
        .click();
    await cal.getByText('×', { exact: true }).first().click();
  } else {
    const cal = p.locator('.flatpickr-calendar.open');
    const target = () => cal.locator('[aria-label="November 2, 2026"]:not(.prevMonthDay):not(.nextMonthDay)');
    for (let step = 0; step < 60 && !(await target().count()); step++)
      await cal.locator('.flatpickr-prev-month').click();
    for (const d of days)
      await cal
        .locator('[aria-label="November ' + d + ', 2026"]:not(.prevMonthDay):not(.nextMonthDay)')
        .first()
        .click();
    await p.locator('form[name=titlesearch] b').first().click();
  }
  return compact(await field(p, 'billDate').inputValue());
}
const button = (p, label) => p.getByRole('button', { name: label, exact: true }).first();
async function next(p, r) {
  const count = r.alerts.length;
  const response = p.waitForNavigation({ timeout: 25000 }).catch(() => null);
  await field(p, 'submit').click();
  const nav = await response;
  if (!nav && r.alerts.length > count && (await field(p, 'xml_provider').isVisible())) {
    r.stopped = 'prompt';
    return false;
  }
  assert.ok(nav, 'Next did not navigate');
  const review = compact(await p.locator('body').innerText());
  debug('review', nav.status(), review.slice(0, 680));
  if (nav.status() >= 400) {
    r.stopped = 'HTTP ' + nav.status();
    return false;
  }
  const labels = p.locator('tr').filter({ hasText: 'SLI Code' });
  const location = (await labels.count()) ? await labels.last().innerText() : '';
  const total = (await p.locator('input#total:visible').count())
    ? await p.locator('input#total:visible').first().inputValue()
    : review.match(/Total:\s*([0-9.]+)/)?.[1];
  const charges = await p
    .locator('input[name^=percCodeSubtotal_]:visible')
    .evaluateAll((es) => es.map((e) => e.value));
  r.reviews.push({
    total,
    charges,
    warning: review.match(/(?:Warning|Error):.{1,110}/i)?.[0],
    amounts: review.match(/\b\d+\.\d\d\b/g) || [],
    sli: compact(location).slice(0, 45),
    referral: review.includes('234567'),
    dates: review.match(/2026-11-\d\d/g) || [],
  });
  if (!(await button(p, 'Save').isVisible()) || !(await button(p, 'Save').isEnabled())) {
    r.stopped = 'no Save';
    return false;
  }
  return true;
}
async function operate(p, job, r) {
  const hospital = !!job.days;
  r.reviews = [];
  const select = async (key, prefix) => {
    const el = field(p, key);
    const value = await el
      .locator('option')
      .evaluateAll((es, p) => es.find((e) => e.value.startsWith(p))?.value, prefix);
    assert.ok(value, 'Option missing ' + key + ' ' + prefix);
    if ((await el.inputValue()) !== value) await el.selectOption(value);
  };
  await select('xml_provider', '999998');
  await select('xml_visittype', hospital ? '02' : '00');
  const payer = job.payer || (job.wcb ? 'WCB' : 'ODP');
  if (['PAT', 'OCF', 'ODS', 'CPP', 'STD', 'BON'].includes(payer)) {
    const [reply] = await Promise.all([p.waitForNavigation({ timeout: 15000 }), select('xml_billtype', payer)]);
    r.payerStatus = reply.status();
    debug(
      'payer',
      payer,
      reply.status(),
      await p.title(),
      compact(await p.locator('body').innerText()).slice(0, 120)
    );
    if (!reply.ok()) {
      r.stopped = 'payer HTTP ' + reply.status();
      return;
    }
    await select('xml_provider', '999998');
  } else await select('xml_billtype', payer);
  r.chosen = (await field(p, 'xml_billtype').inputValue()).slice(0, 3);
  if (r.chosen !== payer) {
    r.stopped = 'payer reverted to ' + r.chosen;
    return;
  }
  await select('xml_location', hospital ? '3642' : '3866');
  await select('xml_slicode', job.sli || (hospital ? 'HIP' : 'OFF'));
  if (hospital) {
    if (job.all) await select('rulePerc', 'allAboveCode');
    r.picked = await calendar(p, job.days);
    assert.deepEqual(r.picked.split(' ').sort(), job.days.map(date).sort());
    await field(p, 'xml_vdate').fill(date(1));
  } else {
    await field(p, 'rfcheck').setChecked(!!job.checked);
    await field(p, 'm_review').setChecked(!!job.manual);
  }
  const fill = (key, value) => field(p, key).fill(String(value));
  for (const [i, [code, units]] of job.lines.entries()) {
    await fill((hospital ? 'serviceDate' : 'serviceCode') + i, code);
    await fill('serviceUnit' + i, units);
  }
  if (job.times) await fill('serviceAt0', job.times);
  r.entered = await Promise.all(job.lines.map((_, i) => field(p, 'serviceUnit' + i).inputValue()));
  for (const [i, dx] of (job.dx || ['250']).entries()) await fill('dxCode' + (i || ''), dx);
  await fill('referralCode', job.ref || '');
  await fill('referralDocName', job.ref ? 'FAKE-EDIT' : '');
  await p.keyboard.press('Escape');
  if (!(await next(p, r))) return;
  if (job.edit || job.cancel || job.back) {
    await Promise.all([p.waitForNavigation(), button(p, 'Back to Edit').click()]);
    await field(p, 'xml_provider').waitFor();
    r.returned = await Promise.all(
      ['referralCode', 'xml_slicode', 'xml_billtype', 'xml_location'].map((k) => field(p, k).inputValue())
    );
    if (job.cancel) {
      r.stopped = 'cancelled';
      await p.close();
      return;
    }
    if (job.reopen) r.reopened = await calendar(p, []);
    if (job.reselect) await select('xml_slicode', job.sli);
    if (job.edit) await fill('serviceUnit0', job.edit);
    if (!(await next(p, r))) return;
  }
  if (job.price) {
    const input = job.price.total ? p.locator('input#total') : field(p, 'percCodeSubtotal_' + job.price.line);
    if (!(await input.isEditable())) {
      r.stopped = 'price locked';
      return;
    }
    await input.fill(job.price.total || job.price.value);
    await input.press('Tab');
    r.editedTotal = await field(p, 'total').inputValue();
    r.editedLines = await p
      .locator('input[name^=percCodeSubtotal_]:visible')
      .evaluateAll((es) => es.map((e) => e.value));
  }
  const saved = p
    .waitForResponse((res) => res.request().isNavigationRequest() && res.request().method() === 'POST', {
      timeout: 20000,
    })
    .catch(() => null);
  await button(p, 'Save').click();
  const response = await saved;
  r.save = response?.status() || 'no response';
  if (!p.isClosed()) await p.waitForEvent('close', { timeout: 1500 }).catch(() => {});
  if (process.env.PAIR_DEBUG && !p.isClosed())
    debug(
      'after Save',
      compact(
        await p
          .locator('body')
          .innerText()
          .catch(() => '')
      ).slice(0, 180)
    );
}
async function amend(c, id, r, post) {
  const target = (post.last ? r.rows.at(-1) : r.rows[0])[0];
  assert.match(target, /^\d+$/);
  // The only selectable claim belongs to the unique synthetic patient just billed.
  assert.deepEqual(
    sql(`SELECT d.last_name FROM demographic d JOIN billing_on_cheader1 h
    ON h.demographic_no=d.demographic_no WHERE h.id=? AND d.demographic_no=?`, [target, id]),
    [['FAKE-PAIR' + id]]
  );
  await history(c, id, async (panel) => {
    const row = panel
      .locator('tr')
      .filter({
        has: panel.locator(`a[onclick*="billing_no=${target}'"]`),
      })
      .last();
    const alert = async (d) => {
      r.alerts.push(compact(d.message()));
      if (post.unbill === 'dismiss') await d.dismiss();
      else await d.accept();
    };
    panel.setDefaultTimeout(20000);
    if (post.unbill) {
      panel.on('dialog', alert);
      const receipt =
        post.unbill === 'accept'
          ? c
              .waitForEvent('response', {
                predicate: (res) => /billingDeleteNoAppt/i.test(res.url()),
                timeout: 6000,
              })
              .catch(() => null)
          : null;
      await row.getByText('Unbill', { exact: true }).click();
      if (receipt) r.postSave = (await receipt)?.status();
      return;
    }
    const link = legacy ? row.locator('a[title="Billing Correction"]') : row.getByText('Edit', { exact: true });
    const [p] = await Promise.all([panel.waitForEvent('popup'), link.click()]);
    p.on('dialog', alert);
    await p.waitForLoadState();
    p.setDefaultTimeout(20000);
    debug('correction', await p.title(), compact(await p.locator('body').innerText()).slice(0, 150));
    assert.equal(await field(p, 'xml_billing_no').inputValue(), target);
    if (post.events) return payments(c, p, r, target, post.events);
    const line = post.line || 0;
    const before = r.rows.filter((a) => a[0] === target)[line];
    assert.equal(await field(p, 'servicecode' + line).inputValue(), before[10]);
    assert.equal(await field(p, 'billingunit' + line).inputValue(), before[11]);
    if (post.units) await field(p, 'billingunit' + line).fill(String(post.units));
    if (post.diagnosis) await field(p, 'xml_diagnostic_detail').fill(post.diagnosis);
    await p.keyboard.press('Escape');
    const response = p
      .waitForResponse((res) => res.request().isNavigationRequest() && res.request().method() === 'POST', {
        timeout: 20000,
      })
      .catch(() => null);
    await button(p, 'Save').click();
    r.postSave = (await response)?.status() || 'no response';
  });
  r.after = stored(id);
  r.status = sql(`SELECT h.billing_date,h.status,i.status FROM billing_on_cheader1 h
    LEFT JOIN billing_on_item i ON i.ch1_id=h.id WHERE h.demographic_no=? ORDER BY h.billing_date,i.id`, [id]);
  r.historyAfter = await history(c, id);
}
module.exports = { app, base, legacy, config, sql, seed, login, field, compact };
async function payments(c, correction, r, target, events) {
  const link = correction.locator('#thirdPartyPymnt a', { hasText: 'Payments List' });
  const [p] = await Promise.all([c.waitForEvent('page'), link.first().click()]);
  await p.waitForLoadState();
  const form = p.locator('#editPayment');
  await form.waitFor();
  const messages = [];
  p.on('dialog', async (d) => {
    messages.push(compact(d.message()));
    await d.accept();
  });
  const items = sql('SELECT id,service_code FROM billing_on_item WHERE ch1_id=? ORDER BY id', [target]);
  assert.deepEqual(items.map((a) => a[1]).sort(), ['X731A', 'X732A']);
  r.events = [];
  for (const [action, first, second, discount, settle] of events) {
    const marker = messages.length;
    const entered = {};
    for (const [id, code] of items) {
      const index = await form
        .locator('input[name^=itemId]')
        .evaluateAll((els, id) => els.find((e) => e.value === id)?.name.slice(6), id);
      assert.match(index, /^\d+$/);
      await p.locator('#sel' + index).selectOption(action);
      const amount = p.locator('#payment' + index);
      await amount.fill(code === 'X731A' ? first : second);
      await amount.press('Tab');
      entered[code] = await amount.inputValue();
      if (discount && code === 'X731A') {
        await p.locator('#discount' + index).fill(discount);
        await p.locator('#discount' + index).press('Tab');
      }
    }
    await form.locator('input[name=paymentType]').first().check();
    const [reply] = await Promise.all([
      p
        .waitForResponse(
          (res) => res.request().resourceType() === 'xhr' && /billingON3rdPayments/i.test(res.url()),
          { timeout: 18000 }
        )
        .catch(() => null),
      p.locator(settle ? '#saveAndSettleBtn' : '#saveBtn').click(),
    ]);
    if (reply) {
      await reply.finished();
      // Both applications announce the result in a dialog, then reload the popup.
      await p.waitForEvent('load', { timeout: 9000 }).catch(() => {});
    }
    await form.waitFor();
    const shown = compact(await form.innerText());
    debug(r.name, 'payment', shown.slice(0, 360), messages.slice(marker));
    const paid = sql(`SELECT status,pay_program,total,paid FROM billing_on_cheader1 WHERE id=?`, [target])[0];
    const payments = sql(`SELECT total_payment,total_discount,total_credit,total_refund
      FROM billing_on_payment WHERE billing_no=? ORDER BY payment_id`, [target]);
    const allocations = sql(`SELECT i.service_code,ip.paid,ip.discount,ip.credit,ip.refund
      FROM billing_on_item_payment ip JOIN billing_on_item i ON i.id=ip.billing_on_item_id
      WHERE ip.ch1_id=? ORDER BY ip.billing_on_payment_id,i.service_code`, [target]);
    r.events.push({
      entered,
      dialogs: messages.slice(marker),
      http: reply?.status(),
      paid,
      payments,
      allocations,
      balances: shown.match(/Balance:\s*[^\d\s]*\s*[\d.]+/gi) || [],
    });
  }
}
