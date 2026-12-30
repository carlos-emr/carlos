#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright');

function section(file, from, to) {
  const source = fs.readFileSync('src/main/webapp/' + file, 'utf8');
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, file + ' contains ' + from);
  return source.slice(start, end);
}

// Exercise both production menu paths and the real dialog. Only the network
// response is controlled, so we can change notes before it arrives.
async function fixture(page) {
  const english = fs.readFileSync('src/main/resources/oscarResources_en.properties', 'utf8');
  const dialog = section('WEB-INF/jsp/casemgmt/ChartNotes.jsp', '<dialog id="templatePlacement"', '</dialog>')
    .replace(/<fmt:message key="([^"]+)"\/>/g, (_, key) => {
      const line = english.split('\n').find(row => row.startsWith(key + '='));
      assert.ok(line, key);
      return line.slice(key.length + 1);
    });
  await page.setContent(`<!doctype html><textarea id="note"></textarea>
    <input id="enTemplate"><div id="enTemplate_list"></div>
    <div data-template="FAKE &amp; &lt;test&gt;"></div>${dialog}</dialog>`);
  await page.addStyleTag({path: 'src/main/webapp/css/encounterStyles.css'});
  await page.addScriptTag({path: 'src/main/webapp/share/javascript/select.js'});
  const chart = 'js/newCaseManagementView.js';
  await page.addScriptTag({content: `
    var caseNote = 'note', lostNoteLock = false, ctx = '', batch = document;
    var autoCompList = [], autoCompleted = {}, itemColours = {};
    var templateSearchPlaceholder = 'Search', templateSearchNoMatches = 'None';
    var requests = [], errors = [], insertTemplateError = 'Failed';
    var CarlosAjax = { request: (url, options) => requests.push(options) };
    window.alert = message => errors.push(message);
    ${section(chart, 'var noteSignPreflightPending', 'function grabEnterGetTemplate(')}
    ${section(chart, 'function adjustCaseNote()', 'function autoCompleteHideMenu(')}
    ${section('js/newEncounterLayout.js', 'var smartTmplVM = {', '// Encounter scroll routing:')}
    ${section('js/chartNotes.js', 'for (const element of batch.querySelectorAll(\'[data-template]\'))', '//start timer for autosave')}
  `});
}

(async () => {
  const browser = await chromium.launch({executablePath: process.env.CHROME_PATH});
  try {
    const page = await browser.newPage();
    page.setDefaultTimeout(4000);
    await fixture(page);
    const editor = page.locator('#note');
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
      await page.waitForFunction(() => requests.length === 1);
      await page.evaluate(([body, mime]) => {
        const request = requests.shift();
        if (body === null) request.onFailure();
        else request.onSuccess({responseText: body, getResponseHeader: () => mime});
      }, [text, type]);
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
      await page.waitForFunction(() => document.activeElement.id === 'note');
      assert.equal(await page.evaluate(() => requests.length), 0);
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
    await page.waitForFunction(() => requests.length === 1);
    await editor.press('Y');
    await respond();
    await check('A Y B', 3);

    await choose(2);
    await button('Insert at cursor').click();
    await page.waitForFunction(() => requests.length === 1);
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
    assert.deepEqual(await page.evaluate(() => errors), Array(6).fill('Failed'));
    console.log('PASS classic eChart template placement, undo, cancellation and stale responses');
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
