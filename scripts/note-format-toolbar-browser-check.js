/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors. */
// Real Chromium companion to note-format-toolbar.test.js: a formatting button must be one step on
// the note box's own undo stack. Setting textarea.value would drop every edit typed before it from
// that stack, so Ctrl+Z could neither take the marks out nor undo the typing.
// Run explicitly, once Chromium is installed (the *.test.js run in CI comes before that):
//   node --test scripts/note-format-toolbar-browser-check.js
// FAKE text only; the page is built in the browser, with no server.
const assert = require('node:assert/strict');
const path = require('node:path');
const { before, after, test } = require('node:test');
const { chromium } = require('playwright');

const TOOLBAR = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'noteFormatToolbar.js');
const TYPED = 'FAKE dose 2 mg';

let browser;
before(async () => {
  browser = await chromium.launch({ executablePath: process.env.CHROMIUM_EXECUTABLE || undefined });
});
after(async () => {
  await browser?.close();
});

/** A note box as the legacy editor has it, with the bar's script, and TYPED typed and selected. */
async function typedNote(t) {
  const context = await browser.newContext();
  t.after(() => context.close());
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.setContent('<!doctype html><html><head><meta charset="utf-8"><title>FAKE note</title></head>'
    + '<body><textarea name="caseNote_note" rows="4" cols="60"></textarea></body></html>');
  await page.addScriptTag({ path: TOOLBAR });
  const box = page.locator('textarea[name="caseNote_note"]');
  await box.click();
  await page.keyboard.type(TYPED);
  await page.keyboard.press('ControlOrMeta+a');
  // The legacy editor tracks changes on input: one per change, as typing gives.
  await page.evaluate(() => {
    window.noteInputs = 0;
    document.querySelector('textarea').addEventListener('input', () => { window.noteInputs++; });
  });
  return { page, box, errors };
}

for (const [action, formatted] of [['bold', '**' + TYPED + '**'], ['numbers', '1. ' + TYPED]]) {
  test(`${action}: the first Undo takes the marks out, the second undoes the typing before them`, async (t) => {
    const { page, box, errors } = await typedNote(t);
    await page.locator('.note-format-' + action).click();
    assert.equal(await box.inputValue(), formatted);
    assert.equal(await page.evaluate(() => window.noteInputs), 1);
    await page.keyboard.press('ControlOrMeta+z');
    assert.equal(await box.inputValue(), TYPED);
    await page.keyboard.press('ControlOrMeta+z');
    assert.equal(await box.inputValue(), '');
    assert.deepEqual(errors, []);
  });
}
