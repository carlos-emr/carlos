#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');
const { assertReplyPost } = require('./messenger-reply-send-archive-playwright-checks');

// Exercise native submission: URLSearchParams alone does not reproduce the
// browser's textarea newline encoding or omission of disabled checked controls.
(async () => {
  const browser = await chromium.launch({ headless: true, args: ['--no-sandbox'],
    ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) });
  try {
    const page = await browser.newPage();
    await page.route('https://fixture.test/**', route => route.fulfill({ contentType: 'text/html; charset=utf-8',
      body: `<!doctype html><meta charset="utf-8"><form method="post" accept-charset="UTF-8">
        <input name="archiveMessageId" value="123">
        <input name="subject">
        <textarea name="message"></textarea><div id="messagediv"></div>
        <input name="provider" type="checkbox" value="1-0" checked disabled>
        <button type="submit">Send</button></form>` }));
    await page.goto('https://fixture.test/');
    const expected = { messageId: '123', subject: '  Re:reply & archive  ',
      message: 'retry H&P + café 中文\nfirst line\nsecond line' };
    await page.locator('input[name="subject"]').fill(expected.subject);
    await page.locator('textarea').fill(expected.message);
    const [request] = await Promise.all([
      page.waitForRequest(request => request.method() === 'POST'),
      page.locator('button').click(),
    ]);
    const posted = new URLSearchParams(request.postData());
    assert.equal(posted.get('message'), expected.message.replace(/\n/g, '\r\n'));
    assert.notEqual(posted.get('message'), expected.message, 'Reproduce the old byte-for-byte assertion failure');
    assertReplyPost(posted, expected);
    // Only newline encoding is equivalent: missing carriers, whitespace loss,
    // changed text, and a recipient that should be disabled must still fail.
    for (const [field, value, error] of [['archiveMessageId', '999', /lost the original reply carrier/],
      ['subject', expected.subject.trim(), /changed the typed subject/],
      ['message', expected.message.replace('café', 'cafe'), /changed the typed message/],
      ['provider', '1-0', /disabled recipient was included/]]) {
      const changed = new URLSearchParams(posted);
      changed.set(field, value);
      assert.throws(() => assertReplyPost(changed, expected), error);
    }
    for (const [field, error] of [['archiveMessageId', /lost the original reply carrier/],
      ['subject', /changed the typed subject/], ['message', /changed the typed message/]]) {
      const missing = new URLSearchParams(posted);
      missing.delete(field);
      assert.throws(() => assertReplyPost(missing, expected), error);
    }
    console.log('PASS messenger reply native form encoding and refusal assertions');

    // Use the actual compose-page initialization and editor. A restored draft
    // used to gain a leading newline on every refusal, hidden by textarea-only checks.
    const web = path.join(__dirname, '../src/main/webapp');
    const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/messenger/CreateMessage.jsp'), 'utf8');
    assert.ok(/<carlos:script src="\/library\/dompurify\/purify\.min\.js"/.test(jsp), 'CreateMessage.jsp loads DOMPurify');
    assert.ok(/<carlos:script src="\/js\/carlosPage\.js"/.test(jsp), 'CreateMessage.jsp loads carlosPage.js');
    assert.ok(/<carlos:script src="\/share\/javascript\/messengerMarkdown\.js"/.test(jsp),
      'CreateMessage.jsp loads messengerMarkdown.js');
    assert.ok(/<carlos:script src="\/js\/messenger\/createMessage\.js"/.test(jsp),
      'CreateMessage.jsp loads createMessage.js');
    assert.ok(/data-start="messenger\.createMessage"/.test(jsp), 'CreateMessage.jsp starts messenger.createMessage');
    const createMessageJsPath = path.join(web, 'js/messenger/createMessage.js');
    const createMessageJs = fs.readFileSync(createMessageJsPath, 'utf8');
    assert.match(createMessageJs, /editor\.setMarkdown\([^;]+;\s*editor\.moveCursorToStart\(\);/,
      'createMessage.js initializes the editor markdown and cursor position');
    const escapeHtml = value => value
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
    const captureEditorDraft = async (initialBody, submissionError) => {
      const editorPage = await browser.newPage();
      const editorErrors = [];
      editorPage.on('pageerror', error => editorErrors.push(error.message));
      try {
        const settingsJson = JSON.stringify({
          attachmentKey: 'fixture-key',
          answeredMessageId: 0,
          chartPatientNo: '',
          demographicNo: '',
          demoName: '',
          submissionError,
          searchDemoUrl: '',
          searchAutocompleteUrl: '',
          attachmentFramesetUrl: '',
          subjectMaxLength: 100,
          editorLanguage: 'en-US',
          editorLoadWarning: 'Editor failed to load',
          msgEmptyMessage: 'Message is empty',
          msgNoProvider: 'No provider selected',
          msgSubjectTooLong: 'Subject too long',
          msgSelectDemographic: 'Select demographic',
        });
        await editorPage.route('https://fixture.test/**', route => route.fulfill({
          contentType: 'text/html; charset=utf-8',
          body: `<!doctype html><meta charset="utf-8">`
            + `<div data-start="messenger.createMessage" data-settings="${escapeHtml(settingsJson)}">`
            + `<div id="msg-alert-container"></div>`
            + `<form method="post" accept-charset="UTF-8">`
            + `<input name="archiveMessageId" value="123"><input name="archiveAfterSend" value="">`
            + `<input name="subject" id="subject"><div id="messagediv"></div>`
            + `<textarea name="message">${escapeHtml(initialBody)}</textarea>`
            + `<input name="provider" type="checkbox" value="1-0" checked>`
            + `<button type="button" id="capture" data-on-click="messenger.prepareSend">Capture</button>`
            + `</form></div>`,
        }));
        await editorPage.goto('https://fixture.test/');
        await editorPage.addScriptTag({ path: path.join(web, 'library/dompurify/purify.min.js') });
        await editorPage.addScriptTag({ path: path.join(web, 'library/toastui/toastui-editor-all.min.js') });
        await editorPage.addScriptTag({ path: path.join(web, 'share/javascript/messengerMarkdown.js') });
        await editorPage.addScriptTag({ path: path.join(web, 'js/carlosPage.js') });
        await editorPage.addScriptTag({ path: createMessageJsPath });
        await editorPage.locator('#capture').click();
        const markdown = await editorPage.locator('textarea[name="message"]').inputValue();
        assert.deepEqual(editorErrors, []);
        return markdown;
      } finally {
        await editorPage.close();
      }
    };
    const draft = await captureEditorDraft(expected.message, 'No valid recipients selected');
    const repeated = await captureEditorDraft(draft, 'No valid recipients selected');
    const freshReply = await captureEditorDraft(expected.message, '');
    assert.equal(draft, expected.message, 'The restored editor must retain the draft without a new blank line');
    assert.equal(repeated, expected.message, 'Repeated refusal must preserve the draft');
    assert.equal(freshReply, `\n${expected.message}`, 'Fresh replies retain the blank line before their quote');
    console.log('PASS messenger refused draft editor restoration');
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
