// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in checks on the synthetic deployment. No persistent writes.
// The report check uses the finished queue fixture described in the runbook.
'use strict';

const assert = require('node:assert/strict');
const {before, after, test} = require('node:test');
const fs = require('node:fs/promises');
const h = require('../lib/playwright-harness');

let browser, config;
before(async () => {
  config = h.readConfig();
  browser = await h.launchBrowser(config);
});
after(async () => browser?.close());

test('French sign-in fits narrow and landscape windows and keeps the keyboard path', async t => {
  const context = await h.newContext(browser, config, {locale: 'fr-CA'});
  t.after(() => context.close());
  const page = await context.newPage();
  await h.gotoApp(page, config.baseUrl, '/', 'load');
  assert.match(await page.locator('html').getAttribute('lang'), /^fr/i);
  for (const [width, height] of [[320, 568], [390, 844], [568, 320], [768, 1024]]) {
    await page.setViewportSize({width, height});
    const fits = await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth
      && [...document.querySelectorAll('form input, form button')].filter(el => el.offsetWidth)
        .every(el => el.getBoundingClientRect().left >= 0 && el.getBoundingClientRect().right <= innerWidth));
    assert.ok(fits, 'horizontal spill at ' + width);
  }
  await page.locator('#username').focus();
  for (const selector of ['input[id="password"]', 'input[id="pin"]', 'input[type=submit]']) {
    await page.keyboard.press('Tab');
    assert.ok(await page.locator(selector + ':focus').count(), 'Tab should reach ' + selector);
  }
});

test('mixed PDF orientations survive cancelling then undoing a third import', async t => {
  const context = await h.newContext(browser, config);
  t.after(() => context.close());
  await h.login(context, config, h.createRecorder());
  const page = await context.newPage();
  await h.gotoApp(page, config.baseUrl, '/eform/visualEformEditor', 'load');
  const blank = await context.newPage();
  const add = async (landscape, cancel = false) => {
    const buffer = await blank.pdf({format: 'Letter', landscape});
    await page.selectOption('#pdfMode', 'background');
    await page.setInputFiles('#pdfFile', {name: 'FAKE.pdf', mimeType: 'application/pdf', buffer});
    await page.locator('#pdfApply:enabled').waitFor();
    await page.click(cancel ? '#pdfCancel' : '#pdfApply');
    await page.locator('#pdfReview').waitFor({state: 'hidden'});
  };
  const orientations = async count => {
    await page.waitForFunction(n => {
      const images = [...document.querySelectorAll('#inputForm img.gen-layer1')];
      return images.length === n && images.every(img => img.complete && img.naturalWidth > 0);
    }, count);
    return page.locator('#inputForm img.gen-layer1').evaluateAll(images =>
      images.map(img => img.naturalWidth > img.naturalHeight ? 'landscape' : 'portrait'));
  };
  await add(false);
  assert.deepEqual(await orientations(1), ['portrait']);
  await add(true);
  const original = ['portrait', 'landscape'];
  assert.deepEqual(await orientations(2), original);
  await add(false, true);
  assert.deepEqual(await orientations(2), original);
  await add(false);
  assert.deepEqual(await orientations(3), [...original, 'portrait']);
  await page.click('#pdfUndo');
  assert.deepEqual(await orientations(2), original);
});

test('one-day Program Report and CSV agree across all four final states', async t => {
  const day = process.env.QA_QUEUE_DAY;
  assert.match(day || '', /^\d{4}-\d{2}-\d{2}$/, 'Set QA_QUEUE_DAY to the fixture date in clinic time');
  const context = await h.newContext(browser, config);
  t.after(() => context.close());
  await h.login(context, config, h.createRecorder());
  const page = await context.newPage();
  await h.gotoApp(page, config.baseUrl, '/programs/ProgramReport', 'load');
  const name = 'FAKE C Queue';
  await page.selectOption('#reportProgramId', {label: name});
  await page.fill('#reportStartDate', day);
  await page.fill('#reportEndDate', day);
  await page.getByRole('button', {name: 'Run Report'}).click();
  const expected = [name, '4', '0', '0', '1', '1', '1', '1'];
  const cells = await page.locator('tbody td').allInnerTexts();
  assert.deepEqual(cells.map(text => text.trim()).slice(0, 8), expected);
  const event = page.waitForEvent('download');
  await page.getByRole('link', {name: 'Export CSV'}).click();
  const download = await event;
  assert.equal(download.suggestedFilename(), 'clinical-program-report.csv');
  const lines = (await fs.readFile(await download.path(), 'utf8')).trim().split(/\r?\n/);
  assert.equal(lines.length, 2);
  assert.ok(lines[1].startsWith(expected.map(field => '"' + field + '"').join(',') + ','));
});
