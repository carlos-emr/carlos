#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const {launchTestChromium} = require('./lib/test-chromium');
const {openChart, firstNotes, messages} = require('./lib/echart-notes-page');

(async () => {
  const browser = await launchTestChromium();
  try {
    let answer;
    const {page, errors, dialogs} = await openChart(browser, {
      notes: () => ({body: firstNotes().replace(/<\/div>$/, '<span data-template="FAKE &amp; &lt;test&gt;"></span></div>')}),
      entry: params => params.has('templateName') ? new Promise(resolve => { answer = resolve; }) : {body: ''}
    });
    const editor = page.locator('#caseNote_note0');
    await editor.waitFor();
    await page.addScriptTag({url: '/js/newEncounterLayout.js'});
    // Observe the real transport through loadend so a negative assertion
    // cannot pass simply because the post-response callback hasn't run.
    await page.evaluate(message => {
      window.insertTemplateError = message;
      const request = CarlosAjax.request;
      CarlosAjax.request = function (url, options) {
        const xhr = request(url, options);
        if (url.endsWith('/encounter/InsertTemplate')) {
          window.templatePending = true;
          xhr.addEventListener('loadend', () => { window.templatePending = false; });
        }
        return xhr;
      };
    }, messages['encounter.templateError.msg']);
    const original = 'A [replace] B';
    async function choose(start, end = start, value = original) {
      await editor.fill(value);
      await editor.evaluate((el, [a, b]) => el.setSelectionRange(a, b), [start, end]);
      const search = page.locator('#enTemplate');
      await search.fill('');
      await search.pressSequentially('FA');
      await page.locator('#enTemplate_list li').click();
    }
    async function respond(text = 'X', type = 'text/plain; charset=UTF-8') {
      await page.waitForFunction(() => window.templatePending);
      const deadline = Date.now() + 10000;
      while (!answer && Date.now() < deadline) await page.waitForTimeout(10);
      assert.ok(answer, 'template request reached the chart server');
      answer(text === null ? {status: 500, body: ''} : {body: text, contentType: type});
      answer = null;
      await page.waitForFunction(() => !window.templatePending);
    }
    async function check(text, position) {
      assert.deepEqual(await editor.evaluate(el =>
        [el.value, el.selectionStart, el.selectionEnd, document.activeElement === el]),
      [text, position, position, true]);
    }
    const button = label => page.getByRole('button', {name: label});
    await choose(2, 11);
    assert.equal(await button('Insert at cursor').count(), 0);
    await button('Replace selection').click();
    await respond();
    await check('A X B', 3);
    await editor.press('Control+z');
    assert.equal(await editor.inputValue(), original);

    await choose(2);
    await button('Insert at cursor').click();
    await respond();
    await check('A X[replace] B', 3);

    await choose(original.length);
    await respond();
    await check(original + 'X', original.length + 1);
    await choose(0, 0, '');
    await respond();
    await check('X', 1);

    await choose(2, 11);
    await page.keyboard.press('Enter'); // Append is the safe default.
    await respond();
    await check(original + 'X', original.length + 1);

    await editor.fill(original);
    await editor.press('Home');
    await editor.press('ArrowRight');
    await editor.press('ArrowRight');
    for (let i = 0; i < 9; i++) await editor.press('Shift+ArrowRight');
    await editor.press('Backslash');
    await page.locator('#templateShortcutOverlay input').press('Enter');
    await button('Replace selection').click();
    await respond('one\\u000D\\u000A\\u003Ctwo\\u003E');
    await check('A one\n<two> B', 11);

    for (const cancel of ['Escape', 'Cancel']) {
      await choose(2, 11);
      if (cancel === 'Escape') await page.keyboard.press('Escape');
      else await button('Cancel').click();
      await page.waitForFunction(() => document.activeElement.id === caseNote);
      assert.equal(await page.evaluate(() => window.templatePending), false);
      assert.equal(await editor.inputValue(), original);
    }
    for (const [text, type] of [[null], ['\n\n'], ['Login', 'text/html']]) {
      await choose(2, 11);
      await button('Replace selection').click();
      await respond(text, type);
      assert.equal(await editor.inputValue(), original);
    }
    await choose(2, 11);
    await button('Replace selection').click();
    await page.waitForFunction(() => window.templatePending);
    await editor.press('Y');
    await respond();
    await check('A Y B', 3);

    await choose(2);
    await button('Insert at cursor').click();
    await page.waitForFunction(() => window.templatePending);
    await editor.press('End');
    await respond();
    await check(original, original.length);

    await choose(original.length);
    await page.evaluate(() => { noteSignPreflightPending = true; });
    await respond();
    assert.equal(await editor.inputValue(), original);
    assert.equal(await page.evaluate(() => releaseHeldNoteInsertions()), 1);
    await check(original + 'X', original.length + 1);

    await choose(2, 11);
    await button('Replace selection').click();
    await page.evaluate(() => { noteSignPreflightPending = true; });
    await respond();
    assert.equal(await editor.inputValue(), original);
    await editor.evaluate(el => el.replaceWith(el.cloneNode()));
    await editor.fill(original);
    await editor.evaluate(el => el.setSelectionRange(2, 11));
    assert.equal(await page.evaluate(() => releaseHeldNoteInsertions()), 1);
    assert.equal(await editor.inputValue(), original);
    assert.deepEqual(errors, []);
    assert.deepEqual(dialogs, Array(6).fill(messages['encounter.templateError.msg']));
    console.log('PASS classic eChart template placement, undo, cancellation and stale responses');
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
