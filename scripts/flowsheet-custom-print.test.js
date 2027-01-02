/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// "Select All" on the flowsheet's Custom Print must reach every box. A browser ignores the checked
// attribute of a box the user has clicked before, so only the property selects or clears it.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, beforeEach, afterEach, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const web = path.join(__dirname, '../src/main/webapp');
const libraries = ['library/jquery/jquery-3.7.1.min.js', 'library/jquery/jquery-compat.js', 'js/carlosPage.js']
  .map((name) => fs.readFileSync(path.join(web, name), 'utf8'));
const pageScript = fs.readFileSync(path.join(web, 'js/encounter/flowsheet/carlosTemplateFlowsheetPrint.js'), 'utf8');
const ITEMS = ['A1C', 'BP', 'LDL'];
let browser;
let page;

before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });
afterEach(async () => { await page?.close(); });
beforeEach(async () => {
  page = await browser.newPage();
  page.on('pageerror', (error) => assert.fail(error));
  await page.setContent(`<div id="printFlowsheetBody" data-start="flowsheetPrint.init" data-settings='{"activeView":"all"}'>
    <form id="flowsheetPrintForm" data-on-submit="flowsheetPrint.submit">
    <input type="checkbox" id="select-all-chk" data-on-click="flowsheetPrint.selectAll">Select All
    ${ITEMS.map((item) => `<input type="checkbox" name="printHP" id="printHP${item}" value="${item}" data-on-click="flowsheetPrint.toggleItem">
      <div id="refine-results-${item}" style="display:none"><select id="refineSelect-${item}" data-measure="${item}" data-on-change="flowsheetPrint.changeStyle"><option value="all"></select></div>`).join('')}
    </form></div>`);
  for (const library of libraries) await page.addScriptTag({ content: library });
  await page.addScriptTag({ content: `window.flatpickr = function () {};${pageScript}` });
  await page.evaluate(() => document.dispatchEvent(new Event('DOMContentLoaded')));
});

const selected = () => page.evaluate(() => new FormData(document.forms[0]).getAll('printHP'));
const choices = () => page.evaluate(() => [...document.querySelectorAll('[id^=refine-results-]')]
  .filter((choice) => choice.style.display !== 'none').map((choice) => choice.id.replace('refine-results-', '')));

test('Select All selects an item the user ticked and unticked before', async () => {
  await page.click('#printHPBP');
  await page.click('#printHPBP');
  await page.click('#select-all-chk');
  assert.deepEqual(await selected(), ITEMS);
  assert.deepEqual(await choices(), ITEMS);
});

test('clearing Select All clears an item the user ticked before', async () => {
  await page.click('#printHPLDL');
  await page.click('#select-all-chk');
  await page.click('#select-all-chk');
  assert.deepEqual(await selected(), []);
  assert.deepEqual(await choices(), []);
});

test('Select All can be used again after a single item was cleared', async () => {
  await page.click('#select-all-chk');
  await page.click('#printHPA1C');
  assert.deepEqual(await selected(), ['BP', 'LDL']);
  await page.click('#select-all-chk');
  await page.click('#select-all-chk');
  assert.deepEqual(await selected(), ITEMS);
});
