/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Uploads files with the production documentUploader.jsp in Chromium. Only the server's answers are a fixture: each
// upload waits until the test answers it, so rows can be removed while a batch is being sent.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const ROOT = path.join(__dirname, '..');
function labelsFor(locale) {
  const bundle = fs.readFileSync(path.join(ROOT, `src/main/resources/oscarResources_${locale}.properties`), 'utf8');
  return Object.fromEntries(bundle.split(/\r?\n/).map((line) => /^([\w.-]+)\s*[=:]\s*(.*)$/.exec(line))
    .filter(Boolean).map(([, key, value]) => [key, value
      .replace(/\\u([a-fA-F0-9]{4})/g, (_, code) => String.fromCharCode(parseInt(code, 16)))
      .replace(/\\([:=#!])/g, '$1')]));
}
const STORED = { status: 200, body: (name) => JSON.stringify([{ name, size: 9 }]) };

/** The page with its JSP expressions filled in: one queue, no providers, Pending Docs. */
function uploaderPage(locale) {
  const labels = labelsFor(locale);
  const jsp = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/documentManager/documentUploader.jsp'), 'utf8')
    .replace(/<%--[\s\S]*?--%>/g, '').replace(/<%@[\s\S]*?%>/g, '');
  const values = {
    'pageContext.request.locale.language': locale, 'pageContext.request.contextPath': '',
    'uploaderViewModel.uploadDestination()': 'pendingDocs', 'uploaderViewModel.incomingFolder()': 'Mail',
    'uploaderViewModel.selectedProviderNo()': '0', 'uploaderViewModel.selectedQueueId()': '1',
  };
  for (const [, key, name] of jsp.matchAll(/<fmt:message key="([^"]+)" var="([^"]+)"\/>/g)) values[name] = labels[key];
  const html = jsp.replace(/<fmt:message key="[^"]+" var="[^"]+"\/>|<fmt:setBundle[^>]*\/>/g, '')
    .replace(/<carlos:scriptPolicy\s*\/>/g, '')
    .replace(/<carlos:stylesheet\s+href="([^"]+)"\s*\/>/g, '<link rel="stylesheet" href="$1"/>')
    .replace(/<carlos:script\s+src="([^"]+)"\s+defer="defer"\s*\/>/g, '<script src="$1" defer></script>')
    .replace(/<c:forEach var="q"[\s\S]*?<\/c:forEach>/, '<option value="1" selected>default</option>')
    .replace(/<c:forEach[\s\S]*?<\/c:forEach>/g, '').replace(/<c:if [\s\S]*?<\/c:if>/g, '')
    .replace(/<csrf:tokenname\/>/g, 'CSRF-TOKEN').replace(/<csrf:tokenvalue\/>/g, 'FAKE-TOKEN')
    .replace(/<fmt:message key="([^"]+)"\/>/g, (_, key) => labels[key])
    .replace(/\$\{carlos:\w+\(([\w.()]+)\)\}/g, (whole, name) => {
      assert.ok(Object.hasOwn(values, name), `No fixture value for ${whole}`);
      return values[name];
    });
  assert.doesNotMatch(html, /<%|\$\{|<\/?(?:c|fmt|csrf|carlos):/, 'Unrendered JSP in the browser fixture');
  return html;
}

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

async function withUploader(steps, locale = 'en') {
  const context = await browser.newContext();
  const sent = [];
  const waiting = [];
  const choices = [];
  const choiceStatus = { next: 204 };
  const errors = [];
  try {
    await context.route('**/*', (route) => {
      const request = route.request();
      if (request.method() !== 'POST') {
        const pathname = new URL(request.url()).pathname;
        if (pathname === '/js/documentManager/documentUploader.js') {
          return route.fulfill({
            contentType: 'application/javascript; charset=UTF-8',
            body: fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/documentManager/documentUploader.js'), 'utf8'),
          });
        }
        return route.fulfill(request.isNavigationRequest() ? { contentType: 'text/html', body: uploaderPage(locale) } : { status: 404 });
      }
      if (/\/SaveUpload/.test(request.url())) {
        choices.push([new URL(request.url()).pathname, request.postData()]);
        return route.fulfill({ status: choiceStatus.next });
      }
      sent.push(/filename="([^"]+)"/.exec(request.postDataBuffer().toString('latin1'))[1]);
      waiting.push(route);
      return undefined;
    });
    const page = await context.newPage();
    page.setDefaultTimeout(5000);
    page.on('pageerror', (error) => errors.push(error.message));
    await page.goto('http://carlos.invalid/documentManager/ViewDocumentUploader');
    const choose = (...names) => page.setInputFiles('#fileInput',
      names.map((name) => ({ name, mimeType: 'application/pdf', buffer: Buffer.from('%PDF-FAKE') })));
    await steps({
      page, sent, choose, choices, choiceStatus,
      upload: () => page.click('#btnUpload'),
      remove: (row) => page.locator('#fileList .btn-remove').nth(row).click(),
      rows: () => page.locator('#fileList tr').allTextContents(),
      /** Waits until that file is being sent, then answers it and waits for the page to show the answer. */
      answer: async (name, { status, body } = STORED) => {
        for (let i = 0; !waiting.length && i < 100; i++) await page.waitForTimeout(20);
        assert.equal(sent.at(-1), name, 'the file being sent');
        const answered = page.waitForResponse((response) => response.request().method() === 'POST');
        await waiting.shift().fulfill({ status, contentType: 'application/json', body: typeof body === 'function' ? body(name) : body });
        await (await answered).finished();
        await page.waitForTimeout(50);
      },
      finished: async () => {
        await page.waitForFunction(() => !document.getElementById('btnUpload').disabled);
        assert.deepEqual(waiting, [], 'nothing is still being sent');
      },
    });
    assert.deepEqual(errors, []);
  } finally {
    await context.close();
  }
}

const uploaded = (...names) => names.map((name) => `${name} — Uploaded (${name})`);

test('Spanish uploader labels the file picker, accepts a removed file again and reports success', () => withUploader(async (uploader) => {
  const { page } = uploader;
  assert.equal(await page.title(), 'Cargar múltiples documentos');
  assert.deepEqual(await page.locator('#destinationDrop option').allTextContents(), ['Documentos pendientes', 'Documentos Entrantes']);
  assert.equal(await page.locator('#drop-area').getAttribute('role'), null);
  assert.equal(await page.locator('#drop-area').getAttribute('tabindex'), null);
  assert.equal(await page.getByLabel('Seleccionar archivos PDF para cargar').count(), 1);
  assert.equal(await page.locator('#drop-hint').textContent(), 'Suelte los archivos PDF aquí o selecciónelos abajo.');
  assert.equal(await page.getByRole('button', { name: 'Agregar múltiples documentos' }).count(), 1);
  assert.equal(await page.getByRole('button', { name: 'Restablecer' }).count(), 1);
  await uploader.choose('FAKE-1.pdf');
  await uploader.remove(0);
  assert.equal(await page.inputValue('#fileInput'), '');
  await uploader.choose('FAKE-1.pdf');
  await page.getByRole('button', { name: 'Cargar', exact: true }).click();
  await uploader.answer('FAKE-1.pdf');
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), ['FAKE-1.pdf — Cargado (FAKE-1.pdf)']);
}, 'es'));

test('sends every file when nothing is removed', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
  await uploader.upload();
  await uploader.answer('FAKE-1.pdf');
  assert.equal(await uploader.page.textContent('#globalProgress'), '50%');
  await uploader.answer('FAKE-2.pdf');
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), uploaded('FAKE-1.pdf', 'FAKE-2.pdf'));
  assert.equal(await uploader.page.textContent('#globalProgress'), '100%');
}));

test('sends the files still waiting when an uploaded row is removed', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf', 'FAKE-3.pdf');
  await uploader.upload();
  await uploader.answer('FAKE-1.pdf');
  await uploader.remove(0);
  await uploader.answer('FAKE-2.pdf');
  await uploader.answer('FAKE-3.pdf');
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), uploaded('FAKE-2.pdf', 'FAKE-3.pdf'));
}));

test('sends the files still waiting when a refused row is removed', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-refused.pdf', 'FAKE-2.pdf', 'FAKE-3.pdf');
  await uploader.upload();
  await uploader.answer('FAKE-refused.pdf', { status: 200, body: '[{"error":"FAKE refusal"}]' });
  await uploader.remove(0);
  await uploader.answer('FAKE-2.pdf');
  await uploader.answer('FAKE-3.pdf');
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), uploaded('FAKE-2.pdf', 'FAKE-3.pdf'));
}));

test('sends the next file when the row being sent is removed', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
  await uploader.upload();
  await uploader.remove(0);
  await uploader.answer('FAKE-1.pdf');
  await uploader.answer('FAKE-2.pdf');
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), uploaded('FAKE-2.pdf'));
}));

test('does not send a waiting file that was removed', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf', 'FAKE-3.pdf');
  await uploader.upload();
  await uploader.remove(1);
  await uploader.answer('FAKE-1.pdf');
  await uploader.answer('FAKE-3.pdf');
  await uploader.finished();
  assert.deepEqual(uploader.sent, ['FAKE-1.pdf', 'FAKE-3.pdf']);
}));

test('sends every new file when the list is reset during an upload', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
  await uploader.upload();
  await uploader.page.click('#btnReset');
  await uploader.choose('FAKE-3.pdf', 'FAKE-4.pdf');
  await uploader.answer('FAKE-1.pdf');
  await uploader.answer('FAKE-3.pdf');
  await uploader.answer('FAKE-4.pdf');
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), uploaded('FAKE-3.pdf', 'FAKE-4.pdf'));
}));

test('sends a refused file again with the next press of Upload', () => withUploader(async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
  await uploader.upload();
  await uploader.answer('FAKE-1.pdf', { status: 200, body: '[{"error":"FAKE refusal"}]' });
  await uploader.answer('FAKE-2.pdf');
  await uploader.finished();
  assert.deepEqual(uploader.sent, ['FAKE-1.pdf', 'FAKE-2.pdf'], 'a refused file is tried once in a run');
  await uploader.upload();
  await uploader.answer('FAKE-1.pdf');
  await uploader.finished();
  assert.deepEqual(uploader.sent, ['FAKE-1.pdf', 'FAKE-2.pdf', 'FAKE-1.pdf']);
}));

test('shows the reason the server gives for refusing a file', () => withUploader(async (uploader) => {
  const reason = 'You do not have access to this document queue. <b>FAKE</b>';
  await uploader.choose('FAKE-1.pdf');
  await uploader.upload();
  await uploader.answer('FAKE-1.pdf', { status: 403, body: JSON.stringify([{ error: reason }]) });
  await uploader.finished();
  assert.deepEqual(await uploader.rows(), [`FAKE-1.pdf — Error: ${reason}`]);
  assert.equal(await uploader.page.textContent('#msg'), reason);
}));

for (const [what, body] of [['an error page', '<html>FAKE error page</html>'], ['no reason', '[{}]'], ['nothing', ''], ['null', 'null']]) {
  test(`says that the upload failed when the refusal carries ${what}`, () => withUploader(async (uploader) => {
    await uploader.choose('FAKE-1.pdf');
    await uploader.upload();
    await uploader.answer('FAKE-1.pdf', { status: 403, body });
    await uploader.finished();
    assert.deepEqual(await uploader.rows(), ['FAKE-1.pdf — Error: Upload failed, check the file']);
  }));
}

test('stores each choice at its address and says so when that fails', () => withUploader(async (uploader) => {
  const { page, choices, choiceStatus } = uploader;
  const message = () => page.textContent('#msg');
  const choose = async (selector, value) => {
    const answered = page.waitForResponse((response) => response.url().includes('/SaveUpload'));
    await page.selectOption(selector, value);
    await (await answered).finished();
    await page.waitForTimeout(50);
  };
  await choose('#destinationDrop', 'incomingDocs');
  assert.equal(await message(), '');
  choiceStatus.next = 403;
  await choose('#carlos-upload-folder-select', 'Fax');
  assert.equal(await message(), labelsFor('en')['dms.documentUploader.choiceNotSaved']);
  assert.equal(await page.inputValue('#destFolder'), 'Fax', 'the choice still holds for the files of this page');
  choiceStatus.next = 204;
  await choose('#carlos-upload-folder-select', 'File');
  assert.equal(await message(), '');
  assert.deepEqual(choices, [
    ['/documentManager/SaveUploadDestination', 'destination=incomingDocs'],
    ['/documentManager/SaveUploadIncomingFolder', 'destFolder=Fax'],
    ['/documentManager/SaveUploadIncomingFolder', 'destFolder=File'],
  ]);
}));
