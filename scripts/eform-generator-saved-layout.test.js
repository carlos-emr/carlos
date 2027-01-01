/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Save and Restore of a layout in the eForm Generator. The page's own buttons and script run in Chromium,
 * with a stand-in for the drawing code, so the browser's real storage decides what can be kept.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, beforeEach, afterEach, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const GENERATOR = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/eform/eformGenerator.jsp'), 'utf8');
const GENERATOR_JS = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/js/eform/eformGenerator.js'), 'utf8');

function only(source, label, pattern) {
  const found = source.match(pattern);
  assert.ok(found, `Not found in ${label}: ${pattern}`);
  return found[1];
}
const SAVE = only(GENERATOR, 'eformGenerator.jsp', /key="eFormGenerator\.generateSaveButton"\/>'\s*data-gen-action="([^"]+)"/);
const RESTORE = only(GENERATOR, 'eformGenerator.jsp', /key="eFormGenerator\.generateRestoreSaveButton"\/>'\s*data-gen-action="([^"]+)"/);
assert.ok(GENERATOR_JS.includes(`case '${SAVE}': saveLayout(); break;`));
assert.ok(GENERATOR_JS.includes(`case '${RESTORE}': restoreSaved(); break;`));
const SCRIPT = only(GENERATOR_JS, 'eformGenerator.js', /(var SAVED_LAYOUT =[\s\S]*?)\n\(function \(\) \{/);

const row = (number, text) => `Text|10|${number}|80|20|field${number}|Arial, sans-serif|normal|normal|12|left|white||${text}||`;
const LARGE = Array.from({ length: 80 }, (unused, number) => row(number, 'FAKE text'));
const PUNCTUATED = [row(1, 'Left foot, no ulcer'), row(2, 'ok; fine'), row(3, '"FAKE" \u00e9 \\ 100 % = <b>')];

let browser;
let page;
let messages;
let errors;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });
beforeEach(async () => {
  page = await browser.newPage();
  messages = [];
  errors = [];
  page.on('dialog', (dialog) => { messages.push(dialog.message()); return dialog.accept(); });
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route('**/*', (route) => route.fulfill({ contentType: 'text/html', body: `<!DOCTYPE html>
    <script>var DrawData = []; var inputCounter = 1; var drawn = 0; function RedrawAll() { drawn = DrawData.length; }
    var generatorSettings = {layoutSavedMessage: 'layoutSavedMessage', layoutNotSavedMessage: 'layoutNotSavedMessage', layoutNotRestoredMessage: 'layoutNotRestoredMessage'};</script>
    <button id="save" data-gen-action="${SAVE}"></button><button id="restore" data-gen-action="${RESTORE}"></button>
    <script>${SCRIPT}</script>
    <script>document.querySelectorAll('[data-gen-action]').forEach(function (el) { el.addEventListener('click', function () { window[el.dataset.genAction](); }); });</script>` }));
  await page.goto('http://carlos.invalid/carlos/eform/generator');
});
afterEach(async () => { await page.close(); });

const lay = (rows, counter) => page.evaluate(([data, next]) => { window.DrawData = data; window.inputCounter = next; }, [rows, counter]);
const press = (button) => page.click(`#${button}`);
const drawn = () => page.evaluate(() => [window.DrawData, window.inputCounter, window.drawn]);

for (const [name, rows] of [['80 fields', LARGE], ['commas, semicolons and quotes in its texts', PUNCTUATED]]) {
  test(`a layout with ${name} comes back as it was saved`, async () => {
    await lay(rows, 81);
    await press('save');
    await page.reload();
    await press('restore');
    assert.deepEqual(await drawn(), [rows, 81, rows.length]);
    assert.deepEqual(messages, ['layoutSavedMessage']);
    assert.deepEqual(errors, []);
  });
}

test('the last save replaces a smaller one', async () => {
  await lay(PUNCTUATED, 4);
  await press('save');
  await lay(LARGE, 81);
  await press('save');
  await page.reload();
  await press('restore');
  assert.deepEqual(await drawn(), [LARGE, 81, 80]);
});

test('a save the browser refuses is reported, and the layout on the page stays', async () => {
  await lay([row(1, 'x'.repeat(6 * 1024 * 1024))], 2);
  await press('save');
  assert.deepEqual(messages, ['layoutNotSavedMessage']);
  assert.equal((await drawn())[0].length, 1);
  assert.deepEqual(errors, []);
});

test('Restore without a saved layout says so and keeps the layout on the page', async () => {
  await lay(PUNCTUATED, 4);
  await press('restore');
  assert.deepEqual(messages, ['layoutNotRestoredMessage']);
  assert.deepEqual((await drawn())[0], PUNCTUATED);
  assert.deepEqual(errors, []);
});

test('Restore of something else than a layout says so and keeps the layout on the page', async () => {
  await lay(PUNCTUATED, 4);
  await press('save');
  for (const damaged of ['{', '"text"', '{"drawData":"Text"}', 'null']) {
    messages.length = 0;
    await page.evaluate((text) => Object.keys(localStorage).forEach((key) => localStorage.setItem(key, text)), damaged);
    await press('restore');
    assert.deepEqual(messages, ['layoutNotRestoredMessage'], damaged);
  }
  assert.deepEqual((await drawn())[0], PUNCTUATED);
  assert.deepEqual(errors, []);
});
