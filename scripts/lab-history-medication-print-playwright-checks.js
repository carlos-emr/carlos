#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Ontario PC05.05–07. Enter three CML reports through the Inbox, then follow the
// latest result from the chart to the printable table, plot and medication overlay.
// LAB_UPLOAD_DOCUMENT_STORE points to the disposable install's lab archive directory.
const assert = require('node:assert/strict');
const { statSync } = require('node:fs');
const { SkipCheck } = require('./lib/playwright-harness');
const { randomBytes } = require('node:crypto');
const { runWorkflow } = require('./lib/workflow-session');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { openLabMenuItem, submitCreateLab } = require('./lab-manual-entry-cumulative-playwright-checks');
const { removeOwnedHl7Labs } = require('./lab-forwarding-rules-playwright-checks');

const DIN = '00123456';
const TEST = { code: '2013', name: 'HEMATOCRIT', unit: 'L/L', low: '0.36', high: '0.46' };
const RESULTS = [
  { date: '2026-09-30', time: '16:30', value: '0.52', flag: 'A' },
  { date: '2026-09-30', time: '09:10', value: '0.39', flag: 'N' },
  { date: '2026-09-03', time: '09:00', value: '0.42', flag: 'N' },
];

async function enterLab(s, { date, time, value, flag }) {
  const { sql, patient } = s;
  const accession = 'LH' + randomBytes(6).toString('hex').toUpperCase();
  const ids = () => sql.rows('SELECT lab_no FROM hl7TextInfo WHERE accessionNum=?', [accession]).flat();
  assert.deepEqual(ids(), [], 'The test accession is in use');
  let savedId;
  s.cleanup(() => {
    const labs = ids();
    if (savedId && !labs.includes(savedId)) labs.push(savedId);
    for (const id of labs) {
      assert.equal(sql.value(`SELECT COUNT(*) FROM patientLabRouting
        WHERE lab_type='HL7' AND lab_no=? AND demographic_no<>?`, [id, patient]), '0',
      'Another patient has a route to the synthetic lab');
    }
    removeOwnedHl7Labs(sql, labs);
    assert.deepEqual(ids(), []);
  });
  const { form, inbox } = await submitCreateLab(s, {
    accession, date, time, label: 'lab-history-' + date + '-' + time.replace(':', ''), tests: [{ ...TEST, value, flag }],
  });
  await form.close();
  if (inbox !== s.schedule) await inbox.close();
  const labs = ids();
  assert.equal(labs.length, 1);
  savedId = labs[0];
  assert.deepEqual(sql.rows("SELECT demographic_no FROM patientLabRouting WHERE lab_type='HL7' AND lab_no=?",
    [savedId]), [[patient]]);
  return savedId;
}

function prescribe({ sql, patient, provider, marker, cleanup }) {
  cleanup(() => {
    sql.execute('DELETE FROM drugs WHERE demographic_no=? AND BN=?', [patient, marker]);
    assert.equal(sql.value('SELECT COUNT(*) FROM drugs WHERE demographic_no=?', [patient]), '0');
  });
  sql.execute(`INSERT INTO drugs (provider_no,demographic_no,rx_date,end_date,written_date,BN,GCN_SEQNO,
      regional_identifier,dosage,unit,takemin,takemax,freqcode,duration,durunit,quantity,\`repeat\`,special,
      archived,archived_reason,position,dispenseInternal,create_date,lastUpdateDate)
    VALUES (?,?,'2026-09-01','2026-10-15','2026-09-01',?,0,?,'10','mg',1,1,'OD','45','D','45',0,?,
      0,'',0,0,NOW(),NOW())`, [provider, patient, marker, DIN, marker + ' 10 mg']);
}

// Inspect the graph the browser decoded. Ignore the legend, where small swatches
// would otherwise make a chart without any readings or medication bar look valid.
async function checkPrintPlot(page, patient, withMedication) {
  await page.emulateMedia({ media: 'print' });
  const image = page.locator('#measurementGraph');
  await image.waitFor({ state: 'visible' });
  const query = new URL(await image.evaluate(img => img.src)).searchParams;
  assert.equal(query.get('demographic_no'), patient);
  assert.equal(query.get('testName'), TEST.name);
  assert.deepEqual(query.getAll('drug'), withMedication ? [DIN] : []);
  const plot = await image.evaluate(async img => {
    await img.decode();
    const canvas = document.createElement('canvas');
    const width = canvas.width = img.naturalWidth;
    const height = canvas.height = img.naturalHeight;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(img, 0, 0);
    const pixels = ctx.getImageData(0, 0, width, height).data;
    let first = width, last = -1, firstY, lastY, lowestX, lowestY = -1, green = 0;
    let leftLimit = width, rightLimit = -1, blue = 0;
    for (let y = 0; y < height * 0.9; y++) {
      for (let x = 0; x < width; x++) {
        const i = (y * width + x) * 4;
        const r = pixels[i], g = pixels[i + 1], b = pixels[i + 2];
        if (r > g + 60 && r > b + 60) {
          if (x < first) { first = x; firstY = y; }
          if (x > last) { last = x; lastY = y; }
          if (y > lowestY) { lowestX = x; lowestY = y; }
        }
        if (b > r + 40 && b > g + 40) {
          leftLimit = Math.min(leftLimit, x);
          rightLimit = Math.max(rightLimit, x);
          blue++;
        }
        if (y > height / 2 && g > r + 60 && g > b + 60) green++;
      }
    }
    return {
      resultSpan: (last - first) / width,
      // A screen y coordinate increases downwards. The morning dip and subsequent high
      // must both be near the right-hand date. Keeping either one alone fails this check.
      dipThenRise: lowestX > first + (last - first) * 0.9 && lowestY > firstY && firstY > lastY,
      limitsAtBothDates: blue > 20 && Math.abs(first - leftLimit) < width * 0.02
        && Math.abs(last - rightLimit) < width * 0.02,
      medicationArea: green / (width * height),
    };
  });
  assert.ok(plot.resultSpan > 0.25, `The printed lab series does not span the two collection dates (span ${plot.resultSpan})`);
  assert.ok(plot.dipThenRise, 'Expected 0.42, then the same-day dip to 0.39 and rise to 0.52 in print');
  assert.ok(plot.limitsAtBothDates, 'Expected reference ranges at both collection dates');
  assert.ok(withMedication ? plot.medicationArea > 0.05 : plot.medicationArea < 0.001,
    `The printed medication bar does not match the selection (area ${plot.medicationArea})`);
  await page.emulateMedia({ media: 'screen' });
}

async function workflow(s) {
  let latest, values;
  await s.step('file three results across two dates and add a prescription covering both dates', async () => {
    latest = await enterLab(s, RESULTS[0]);
    for (const result of RESULTS.slice(1)) await enterLab(s, result);
    prescribe(s);
  });
  await s.step('the printable history shows all three results with their timestamps, flags, units and limits', async () => {
    const grid = await openLabMenuItem(s, await s.chart(), 'Grid Display', 'lab-history-grid');
    const report = await s.popup(grid, grid.locator(`#cumulativeLabTable thead a[data-seg-id="${latest}"]`), 'lab-report');
    values = await s.popup(report, report.locator('a[href*="CA/ON/ViewLabValues"]').filter({ hasText: TEST.name }), 'lab-history');
    await values.emulateMedia({ media: 'print' });
    const rows = values.locator('#tblDiscs tbody tr:visible');
    assert.equal(await rows.count(), RESULTS.length);
    for (const { date, time, value, flag } of RESULTS) {
      const timestamp = date + ' ' + time;
      const row = rows.filter({ hasText: timestamp });
      const cells = (await row.locator('td:visible').allInnerTexts()).map(text => text.trim());
      assert.deepEqual(cells.slice(0, 5), [TEST.name, value, flag, '0.36 - 0.46', TEST.unit]);
      assert.ok(cells[5].startsWith(timestamp));
    }
    await values.emulateMedia({ media: 'screen' });
  });
  await s.step('Plot retains both same-day results and the reference range in print', async () => {
    await clickAndAwaitReload(values, values.getByRole('button', { name: 'Plot' }));
    await checkPrintPlot(values, s.patient, false);
  });
  await s.step('Add Meds to Graph adds a visible medication bar without losing the lab series', async () => {
    await values.locator(`input[name="drug"][value="${DIN}"]`).check();
    await clickAndAwaitReload(values, values.getByRole('button', { name: 'Add Meds to Graph' }));
    await checkPrintPlot(values, s.patient, true);
  });
}

function preflightConfig() {
  const store = process.env.LAB_UPLOAD_DOCUMENT_STORE;
  if (!store) throw new SkipCheck('LAB_UPLOAD_DOCUMENT_STORE is required for verified lab cleanup');
  assert.ok(statSync(store).isDirectory(), 'Expected the installed lab archive directory');
}

if (require.main === module) runWorkflow('lab-history-medication-print', workflow, {
  preflightConfig, contextOptions: { locale: 'en-US' },
});
module.exports = { workflow };
