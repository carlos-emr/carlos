/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// The questionnaires of the rehabilitation study (js/form/questionnaire.js with form/formScripts.js) in a browser: three
// parts with one question of two boxes each, and the buttons of the form.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {after, before, beforeEach, test} = require('node:test');
const {launchTestChromium} = require('./lib/test-chromium');

const file = (name) => fs.readFileSync(path.join(__dirname, '../src/main/webapp', name), 'utf8');
const parts = [1, 2, 3].map((number) => ({answers: [[`Q${number}Y`, `Q${number}N`]], end: `Q${number}Cmt`}));
const part = (number) => `<table id="page${number}" ${number > 1 ? 'style="display: none"' : ''}><tr><td>
  <input type="checkbox" name="Q${number}Y"><input type="checkbox" name="Q${number}N"><input type="text" name="Q${number}Cmt">
  <button type="button" id="back${number}" data-on-click="questionnaire.previous">Back</button>
  <button type="button" id="next${number}" data-on-click="questionnaire.next">Next</button></td></tr></table>`;
const PAGE = `<!DOCTYPE html><form action="/saved" data-start="questionnaire" data-parts='${JSON.stringify(parts)}'>
  <input type="hidden" name="submit" value="exit">${part(1)}${part(2)}${part(3)}
  <input type="submit" id="save" value="Save" data-on-click="questionnaire.save">
  <input type="submit" id="saveExit" value="Save and exit" data-on-click="questionnaire.save-exit"></form>
  <input type="button" id="exit" data-on-click="questionnaire.exit">`;

let browser, page, asked, answer;

before(async () => { browser = await launchTestChromium(); });
after(() => browser?.close());

beforeEach(async () => {
  await page?.context().close();
  page = await (await browser.newContext()).newPage();
  page.setDefaultTimeout(10000);
  asked = [];
  answer = () => true;
  page.on('dialog', async (dialog) => {
    asked.push(dialog.message());
    await (answer(dialog.message()) ? dialog.accept() : dialog.dismiss());
  });
  await page.route('**/*', (route) => route.fulfill({contentType: 'text/html', body: route.request().url().includes('/form/SaveForm') ? 'saved' : PAGE}));
  await page.addInitScript(() => { window.resizeTo = (...size) => { window.size = size; }; });
  await page.goto('http://127.0.0.1/form');
  for (const name of ['js/carlosPage.js', 'form/formScripts.js', 'js/form/questionnaire.js']) await page.addScriptTag({content: file(name)});
  // The scripts came after the page here, so the page starts now.
  await page.evaluate(() => window.carlosPage.begin(document));
});

const shown = () => page.locator('table:visible').evaluateAll((all) => all.map((one) => one.id));
const NOT_ALL = /You have not filled in all the question/;

test('a part follows the other when each of its questions has one answer', async () => {
  assert.deepEqual(await page.evaluate(() => window.size), [768, 768]);
  await page.check('[name=Q1Y]');
  await page.click('#next1');
  assert.deepEqual(await shown(), ['page2']);
  await page.focus('#back2');
  await page.keyboard.press('Enter');
  assert.deepEqual(await shown(), ['page1']);
  assert.deepEqual(asked, []);
  assert.equal(page.url(), 'http://127.0.0.1/form');
});

test('the user decides about a question without an answer, and cannot give two', async () => {
  answer = () => false;
  await page.click('#next1');
  assert.deepEqual(await shown(), ['page1']);
  answer = () => true;
  await page.click('#next1');
  assert.deepEqual(await shown(), ['page2']);
  assert.equal(asked.length, 2);
  assert.match(asked[1], NOT_ALL);

  await page.check('[name=Q2Y]');
  await page.check('[name=Q2N]');
  await page.click('#next2');
  assert.deepEqual(await shown(), ['page2']);
  assert.match(asked[2], /one item only/);
  assert.equal(await page.getAttribute('[name=Q2Y]', 'class'), 'checkboxError');
});

test('saving asks once and says what to do afterwards', async () => {
  answer = () => false;
  await page.click('#save');
  assert.equal(page.url(), 'http://127.0.0.1/form');
  answer = () => true;
  await page.click('#save');
  await page.waitForURL('**/form/SaveForm?*');
  assert.match(page.url(), /[?&]submit=save&/);
  assert.deepEqual(asked, Array(2).fill('Are you sure you want to save this form?'));
});

test('two answers to a question on any part stop the saving', async () => {
  await page.evaluate(() => { for (const name of ['Q3Y', 'Q3N']) document.forms[0][name].checked = true; });
  await page.click('#save');
  assert.equal(page.url(), 'http://127.0.0.1/form');
  assert.match(asked[0], /one item only/);
});

test('saving and leaving asks about each part, or on the last part only about this one', async () => {
  answer = (text) => !NOT_ALL.test(text);
  await page.click('#saveExit');
  assert.equal(page.url(), 'http://127.0.0.1/form');
  assert.equal(asked.length, 1);

  answer = () => true;
  await page.click('#next1');
  await page.click('#next2');
  asked = [];
  await page.check('[name=Q3Y]');
  await page.click('#saveExit');
  await page.waitForURL('**/form/SaveFormAndClose?*');
  assert.match(page.url(), /[?&]submit=exit&/);
  assert.deepEqual(asked, ['Are you sure you wish to save and close this window?']);
});

test('leaving without saving asks before it closes the window', async () => {
  answer = () => false;
  await page.click('#exit');
  assert.match(asked[0], /exit without saving/);
  assert.equal(page.isClosed(), false);
});
