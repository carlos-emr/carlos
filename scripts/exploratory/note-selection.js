// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Run with node --test scripts/exploratory/note-selection.js.
// Opt-in until the regression is fixed. No server, login or patient data.
'use strict';

const assert = require('node:assert/strict');
const path = require('node:path');
const {after, before, test} = require('node:test');
const {chromium} = require('playwright');
const {getLaunchOptions} = require('../lib/playwright-harness');

let browser;
before(async () => {
  browser = await chromium.launch(getLaunchOptions(process.env.CHROME_PATH));
});
after(async () => browser?.close());

const initial = 'FAKE start\nReview plan\nFAKE end';
const changed = 'FAKE start\nChanged\nFAKE end';
const selected = 'Review plan';
const start = initial.indexOf(selected);
const end = start + selected.length;

for (const [operation, expectedLine] of Object.entries({
  typing: 'Updated',
  bold: '**Review plan**',
  shortcut: '*Review plan*',
  heading: '## Review plan',
  bullets: '- Review plan',
  numbers: '1. Review plan',
  link: '[Review plan](https://)',
})) {
  test(`Undo after ${operation} keeps replacement inside the selected line`, async t => {
    const page = await browser.newPage();
    t.after(() => page.close());
    await page.setContent('<textarea name="caseNote_note" rows="6" cols="60"></textarea>');
    await page.addScriptTag({path: path.resolve(__dirname, '../../src/main/webapp/js/noteFormatToolbar.js')});
    const box = page.locator('textarea');
    await box.fill(initial);
    await box.press('Control+Home');
    await box.press('ArrowDown');
    await box.press('Shift+End');
    const selection = () => box.evaluate(el => [el.selectionStart, el.selectionEnd]);
    assert.deepEqual(await selection(), [start, end]);
    if (operation === 'typing') await page.keyboard.type('Updated');
    else if (operation === 'shortcut') await box.press('Control+i');
    else await page.locator('.note-format-' + operation).click();
    assert.equal(await box.inputValue(), initial.replace(selected, expectedLine));
    await box.press('Control+z');
    assert.equal(await box.inputValue(), initial);
    const restored = await selection();
    await page.keyboard.type('Changed');
    assert.deepEqual({restored, text: await box.inputValue()}, {restored: [start, end], text: changed});
  });
}
