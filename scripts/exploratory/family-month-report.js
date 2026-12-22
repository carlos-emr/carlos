// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Compare the family physician's local OHIP simulation with the saved services.
// Includes both identical dates and one-day-earlier From controls on both systems.
'use strict';
const assert = require('node:assert/strict');
const h = require('../lib/playwright-harness');
const { app, base, legacy, config, sql, login, field, compact } = require('./billing-pairs');
const { provider, jobs } = require('./family-month');
const dates = [...new Set(jobs.map((j) => j.day))];
const previous = (day) => new Date(Date.parse(day) - 86400000).toISOString().slice(0, 10);
const sum = (rows) => (rows.reduce((n, r) => n + Math.round(Number(r[5]) * 100), 0) / 100).toFixed(2);
function snapshot(end) {
  return sql(`SELECT h.billing_date,h.appointment_no,h.pay_program,h.status,i.service_code,i.fee,i.id,i.status
    FROM billing_on_cheader1 h JOIN billing_on_item i ON h.id=i.ch1_id WHERE h.provider_no=?
    AND h.billing_date BETWEEN '2026-11-01' AND ? ORDER BY h.id,i.id`, [provider, end]);
}
async function main() {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(process.env.QA_7277_FAMILY_MONTH, 'yes');
  assert.equal(String(config.baseUrl), 'http://127.0.0.1:19081/carlos');
  const weeks = Number(process.env.MONTH_WEEKS || 4);
  assert.ok([1, 2, 3, 4].includes(weeks));
  const last = dates[weeks * 5 - 1];
  const data = snapshot(last);
  assert.equal(new Set(data.map((r) => r[1])).size, 100 * weeks);
  const browser = await h.launchBrowser(config);
  try {
    const context = await login(browser);
    const p = await context.newPage();
    p.setDefaultTimeout(45000);
    const run = async (label, first, end) => {
      await p.goto(
        base + '/billing/CA/ON/' + (legacy ? 'billingOHIPsimulation.jsp' : 'ViewBillingOHIPsimulation')
      );
      await field(p, legacy ? 'provider' : 'providers').selectOption(provider);
      for (const [name, date] of [
        ['xml_vdate', first],
        ['xml_appointment_date', end],
      ]) {
        const input = legacy ? field(p, name) : p.locator('#' + name);
        await input.fill(date);
        await p.locator('body').click({ position: { x: 2, y: 2 } });
        assert.equal(await input.inputValue(), date);
      }
      const [res] = await Promise.all([
        p.waitForNavigation(),
        p
          .locator(legacy ? '[type=submit]' : '#serviceform button[type=submit]')
          .first()
          .click(),
      ]);
      const text = compact(await p.locator('body').innerText());
      const count = text.match(/(\d+) RECORDS? PROCESSED/i)?.[1];
      const errors = text.match(/(\d+) ERROR/i)?.[1];
      const total = text.match(/TOTAL:\s*\$?([\d,.-]+)/i)?.[1]?.replaceAll(',', '');
      const items = data.filter(
        ([day, , pay, status, , , , itemStatus]) =>
          day >= first &&
          day <= end &&
          ['HCP', 'WCB', 'RMB'].includes(pay) &&
          ['O', 'W'].includes(status) &&
          itemStatus !== 'D'
      );
      const afterStart = items.filter(([day]) => day > first);
      if (!count || !total || errors !== '0') console.error("%s %s", label, text.slice(-270));
      console.log(
        JSON.stringify({
          app,
          label,
          first,
          end,
          http: res.status(),
          count,
          errors,
          total,
          inclusive: items.length,
          inclusiveSum: sum(items),
          exclusive: afterStart.length,
          exclusiveSum: sum(afterStart),
        })
      );
    };
    if (process.env.MONTH_AFTER_FILE === 'yes') {
      assert.equal(data.filter((r) => r[3] === 'B').length, 468);
      await run('after file', '2026-11-01', '2026-11-30');
      assert.deepEqual(snapshot(last), data);
      return;
    }
    for (let i = 0; i < weeks; i++) {
      const first = dates[i * 5],
        end = dates[i * 5 + 4];
      await run('week ' + (i + 1), first, end);
      await run('week ' + (i + 1) + ' from Sunday', previous(first), end);
    }
    if (weeks === 4) {
      await run('month', dates[0], last);
      await run('month from Sunday', previous(dates[0]), last);
      for (const [i, day] of dates.entries()) {
        await run('day ' + (i + 1), day, day);
        await run('day ' + (i + 1) + ' from previous day', previous(day), day);
      }
    }
    assert.deepEqual(snapshot(last), data);
  } finally {
    await browser.close();
  }
}
main().catch((e) => {
  console.error(e.stack.slice(0, 400));
  process.exitCode = 1;
});
