// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Verify Report Center visibility against the actual appointments and Ontario invoices.
'use strict';
const assert = require('node:assert/strict');
const { withFixtureLock } = require('./fixture-db');
const h = require('../lib/playwright-harness');
const { app, base, legacy, config, sql, login, field, compact } = require('./billing-pairs');
const { provider, jobs } = require('./family-month');
const dates = [...new Set(jobs.map((j) => j.day))];
async function main() {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(process.env.QA_7277_FAMILY_MONTH, 'yes');
  assert.equal(String(config.baseUrl), 'http://127.0.0.1:19081/carlos');
  return withFixtureLock(sql, compareReports);
}
async function compareReports() {
  const mismatches = [];
  assert.deepEqual(sql("SELECT last_name FROM provider WHERE provider_no='727727' AND ohip_no='960728'"), [
    ['FAKE-FAMILY'],
  ]);
  sql(
    "INSERT INTO reportprovider(provider_no,team,action,status) SELECT '727727','Docs','billingreport','A' WHERE NOT EXISTS (SELECT id FROM reportprovider WHERE provider_no='727727' AND action='billingreport')"
  );
  assert.deepEqual(sql("SELECT count(*) FROM reportprovider WHERE provider_no='727727' AND action='billingreport'"), [['1']]);
  const weeks = Number(process.env.MONTH_WEEKS || 4);
  assert.ok([1, 2, 3, 4].includes(weeks));
  const snapshot = () =>
    sql(`SELECT h.id,h.appointment_no,h.billing_date,h.total,h.status,h.billing_time,h.demographic_no
 FROM billing_on_cheader1 h WHERE h.provider_no=? AND h.billing_date BETWEEN '2026-11-02' AND ? ORDER BY h.id`,
      [provider, dates[weeks * 5 - 1]]);
  const rows = snapshot();
  assert.equal(rows.length, 100 * weeks);
  const browser = await h.launchBrowser(config);
  try {
    const context = await login(browser);
    const p = await context.newPage();
    p.setDefaultTimeout(50000);
    async function run(action, label, first, end) {
      // Doctor users are redirected to the two-filter dashboard. The separate
      // Report Control page exposes the three additional report types.
      const standard = action === 'billed' || action === 'unbilled';
      const route = standard
        ? legacy
          ? 'billingReportCenter.jsp'
          : 'ViewBillingReportCenter'
        : legacy
          ? 'billingReportControl.jsp'
          : 'ViewBillingReportControl';
      await p.goto(base + '/billing/CA/ON/' + route);
      const select = field(p, 'providerview');
      const options = await select.locator('option').evaluateAll((es) => es.map((e) => [e.value, e.innerText]));
      const providers = options.filter((o) => o[1].includes('FAKE-FAMILY'));
      assert.equal(providers.length, 1, 'Expected exactly one synthetic provider');
      const [option] = providers;
      assert.ok(option, 'Missing provider');
      assert.equal(option[0], provider);
      await select.selectOption(option[0]);
      await p.locator('[name=reportAction][value=' + action + ']').check();
      for (const [name, date] of [
        ['xml_vdate', first],
        ['xml_appointment_date', end],
      ]) {
        const input = field(p, name);
        await input.fill(date);
        assert.equal(await input.inputValue(), date);
      }
      const [res] = await Promise.all([p.waitForNavigation(), field(p, 'Submit').click()]);
      assert.equal(res.status(), 200);
      const size = p.locator('select[name$="_length"]').first();
      if (standard) {
        await size.waitFor();
        await size.selectOption('100');
      }
      const body = compact(await p.locator('body').innerText());
      const pageRows = async () =>
        await p
          .locator('tr')
          .evaluateAll((els) =>
            els
              .map((e) => [...e.cells].map((t) => t.innerText.trim()))
              .filter((a) => a.length >= 3 && a.some((s) => s.includes('FAKE-FP') && s.length < 65))
          );
      const lines = await pageRows();
      if (standard) {
        const all = Number(body.match(/of ([0-9,]+) entries/i)?.[1].replaceAll(',', ''));
        assert.ok(Number.isInteger(all) && all <= 400, 'Table count missing or unexpected');
        for (let limit = 100; limit < all; limit += 100) {
          await p.getByText('Next', { exact: true }).last().click();
          await p
            .getByText(new RegExp('Showing ' + (limit + 1) + ' to '))
            .last()
            .waitFor();
          lines.push(...(await pageRows()));
        }
        assert.equal(lines.length, all, 'Read every table row');
      }
      if (process.env.PAIR_DEBUG)
        console.error(action, option[0], res.status(), lines.length, lines[0], body.slice(-185));
      const want = rows.filter(
        ([, appt, date, , status]) =>
          date >= first &&
          date <= end &&
          ((action === 'billed' && !['S', 'B', 'D'].includes(status)) ||
            (action === 'unsettled' && status === 'B') ||
            (action === 'flu' && jobs[Number(appt) - 732000].codes.includes('G590A')))
      );
      const accounted = want.filter(([id, , date, fee, , time, chart]) =>
        lines.some(
          (a) =>
            a.includes(id) &&
            a.includes(date) &&
            a.some((s) => s.includes('FAKE-FP' + chart)) &&
            (action === 'flu'
              ? a.some((v) => Number(v.replaceAll('$', '').replaceAll(',', '')) === Number(fee))
              : a.some((v) => v.startsWith(time.slice(0, 5))))
        )
      );
      const totals = action === 'flu' ? body.match(/Total Count:\s*(\d+)\s+\$?([0-9.,]+)/i) : null;
      const fluTotal = totals?.[2];
      const allFees =
        action === 'flu'
          ? (want.reduce((sum, row) => sum + Math.round(100 * Number(row[3])), 0) / 100).toFixed(2)
          : undefined;
      // Collect the complete comparison even when a known OSCAR report disagrees.
      if (lines.length !== want.length || accounted.length !== want.length ||
          (action === 'flu' && want.length && (Number(totals?.[1]) !== want.length ||
            Number(fluTotal?.replaceAll(',', '')) !== Number(allFees)))) {
        mismatches.push({ action, label, expected: want.length, shown: lines.length, matched: accounted.length,
          allFees, fluTotal });
      }
      console.log(
        JSON.stringify({
          app,
          label,
          fluTotal,
          allFees,
          first,
          end,
          action,
          http: res.status(),
          expected: want.length,
          shown: lines.length,
          matched: accounted.length,
          message: /failed!!!/i.test(body)
            ? 'failed!!!'
            : res.status() !== 200
              ? 'HTTP error'
              : lines.length
                ? 'rows'
                : /no .*found|no .*records|no data available/i.test(body)
                  ? 'empty message'
                  : 'no rows',
        })
      );
    }
    if (process.env.MONTH_AFTER_FILE === 'yes') {
      assert.equal(rows.filter((r) => r[4] === 'B').length, 376);
      for (const action of ['billed', 'unbilled', 'unsettled', 'flu', 'billob'])
        await run(action, 'after file', '2026-11-01', '2026-11-30');
      assert.deepEqual(snapshot(), rows);
      assert.deepEqual(mismatches, [], 'Report Center differs from the stored claims');
      return;
    }
    for (let i = 0; i < weeks; i++)
      for (const action of ['billed', 'unbilled', 'unsettled', 'flu', 'billob'])
        await run(action, 'week ' + (i + 1), dates[i * 5], dates[i * 5 + 4]);
    if (weeks === 4) {
      for (const action of ['billed', 'unbilled', 'unsettled', 'flu', 'billob'])
        await run(action, 'month', dates[0], dates.at(-1));
      for (const [i, date] of dates.entries()) await run('billed', 'day ' + (i + 1), date, date);
    }
    assert.deepEqual(snapshot(), rows);
    assert.deepEqual(mismatches, [], 'Report Center differs from the stored claims');
  } finally {
    await browser.close();
  }
}
main().catch((e) => {
  console.error(e.stack.slice(0, 400));
  process.exitCode = 1;
});
