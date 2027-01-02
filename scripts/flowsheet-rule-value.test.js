/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Update Flowsheet checks every rule value before it sends the form. A value the server stores must
// pass that check, or the item of the flowsheet that carries it can no longer be changed.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const web = path.join(__dirname, '../src/main/webapp');
const cases = require('./fixtures/flowsheet/rule-value-cases.json');
let browser;
let page;

before(async () => {
  browser = await launchTestChromium();
  page = await browser.newPage();
  page.on('pageerror', (error) => assert.fail(error));
  await page.setContent('<div id="updateFlowsheetBody" data-start="updateFlowsheet.init" data-settings=\'{"valueRefused":"valueRefused","answerRefused":"answerRefused"}\'></div>');
  await page.addScriptTag({ path: path.join(web, 'library/jquery/jquery-3.7.1.min.js') });
  await page.addScriptTag({ path: path.join(web, 'js/carlosPage.js') });
  await page.addScriptTag({ path: path.join(web, 'js/encounter/flowsheet/carlosUpdateFlowsheet.js') });
  await page.evaluate(() => document.dispatchEvent(new Event('DOMContentLoaded')));
});
after(async () => { await browser?.close(); });

/** The message at each value after the form is sent, and whether the browser may send it. */
const check = (rows) => page.evaluate((conditions) => {
  const host = document.getElementById('updateFlowsheetBody');
  host.innerHTML = `<form data-on-submit="updateFlowsheet.validate">${conditions.map((_, index) => `<div><select name="type1c${index + 1}"></select></div>
    <div><input name="param1c${index + 1}"></div>
    <div><input class="ruleValue" name="value1c${index + 1}"><div class="errorRuleValue"></div></div>`).join('')}</form>`;
  const form = host.querySelector('form');
  const { elements } = form;
  conditions.forEach(({ type, param, value }, index) => {
    elements[`type1c${index + 1}`].add(new Option(type, type, true, true));
    elements[`param1c${index + 1}`].value = param || '';
    elements[`value1c${index + 1}`].value = value;
  });
  const event = new Event('submit', { bubbles: true, cancelable: true });
  const sent = form.dispatchEvent(event);
  return { sent, messages: [...form.querySelectorAll('.errorRuleValue')].map((message) => message.textContent) };
}, rows);
const rowsOf = (group) => Object.entries(group).flatMap(([type, values]) => values.map((value) => ({ type, value })));
const messageFor = ({ type }) => (type === 'isDataEqualToYes' ? 'answerRefused' : 'valueRefused');

test('every value the server stores can be sent', async () => {
  const rows = rowsOf(cases.accepted);
  const { sent, messages } = await check(rows);
  assert.deepEqual(rows.filter((_, index) => messages[index]), []);
  assert.equal(sent, true);
});

test('every value the server refuses is explained at the field', async () => {
  for (const group of [cases.refused, cases.refusedOnlyByThePage]) {
    const rows = rowsOf(group);
    const { sent, messages } = await check(rows);
    assert.deepEqual(messages, rows.map(messageFor));
    assert.equal(sent, false);
  }
});

test('a blank row for a new condition is no obstacle, a condition without its value is', async () => {
  const empty = [{ type: 'monthrange', value: '' }, { type: 'lastValueAsInt', value: ' ' }, { type: '-1', value: '' }];
  assert.deepEqual(await check(empty), { sent: true, messages: ['', '', ''] });
  assert.deepEqual(await check([{ type: 'monthrange', param: 'WT', value: '' }]), { sent: false, messages: ['valueRefused'] });
});

test('the rules of the shipped flowsheets can be sent as they are', async () => {
  const flowsheets = path.join(__dirname, '../src/main/resources/oscar/encounter/oscarMeasurements/flowsheets');
  const rows = fs.readdirSync(flowsheets).filter((name) => name.endsWith('.xml')).flatMap((name) =>
    [...fs.readFileSync(path.join(flowsheets, name), 'utf8').matchAll(/<recommendation[\s\S]*?<\/recommendation>/g)]
      .flatMap(([rule]) => [...rule.matchAll(/<condition ([^>]*)\/>/g)]).map(([, attributes]) => {
        const attribute = (key) => (attributes.match(new RegExp(`\\b${key}="([^"]*)"`))?.[1] || '')
          .replaceAll('&gt;', '>').replaceAll('&lt;', '<');
        return { name, type: attribute('type'), param: attribute('param'), value: attribute('value') };
      }));
  assert.ok(rows.length > 100, `only ${rows.length} conditions were found`);
  const { messages } = await check(rows);
  assert.deepEqual(rows.filter((_, index) => messages[index]), []);
});
