/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Uploads files with the production html5AddDocuments.jsp and noswfupload.js in Chromium. Only the server is a fixture.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const WEBAPP = path.join(__dirname, '..', 'src/main/webapp');
const PAGE = '/documentManager/ViewHtml5AddDocuments';

/** The page with its JSP parts filled in: the default queue, and the provider FAKE-Alpha (101). */
function uploadPage() {
  const html = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/documentManager/html5AddDocuments.jsp'), 'utf8')
    .replace(/<%--[\s\S]*?--%>/g, '').replace(/<%@[\s\S]*?%>/g, '')
    .replace(/<carlos:scriptPolicy\s*\/>/g, '')
    .replace(/<carlos:stylesheet\s+href="([^"]+)"\s*\/>/g, '<link rel="stylesheet" href="$1"/>')
    .replace(/<carlos:script\s+src="([^"]+)"([^>]*)\/>/g, '<script src="$1"$2></script>')
    .replace(/<c:forEach\s+items="\$\{page\.queues\(\)\}"[\s\S]*?<\/c:forEach>/, '<option value="1" selected="selected">default</option>')
    .replace(/<c:forEach\s+items="\$\{page\.providers\(\)\}"[\s\S]*?<\/c:forEach>/, '<option value="101">FAKE-Alpha</option>')
    .replace(/\$\{pageContext\.response\.locale\.language\}/g, 'en')
    .replace(/\$\{pageContext\.request\.contextPath\}/g, '')
    .replace(/\$\{carlos:forHtmlAttribute\(page\.queueId\(\)\)\}/g, '1')
    .replace(/\$\{carlos:forHtmlAttribute\(page\.defaultProviderNo\(\)\)\}/g, '0')
    .replace(/<fmt:message\s+key="dms\.documentUploader\.none"\s*\/>/g, 'None')
    .replace(/<fmt:[^>]*\/>/g, '');
  assert.doesNotMatch(html, /<%|\$\{|<\/?(?:security|fmt|carlos|c):/, 'Unrendered JSP in the browser fixture');
  return html;
}

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/**
 * Runs the steps on a page whose server answers each file with `answers[name]`: a refusal, or stored when missing.
 * A real server, because Chromium sends no upload events for an intercepted request.
 */
async function withUploadPage(answers, steps) {
  const html = uploadPage();
  const sent = [];
  const errors = [];
  const server = http.createServer(async (request, response) => {
    const { pathname, searchParams } = new URL(request.url, 'http://fixture');
    if (request.method === 'POST') {
      if (Object.values(answers).some(({ early, content }) => early && content.length < request.headers['content-length'])) {
        response.writeHead(413, { Connection: 'close' }).end();
        return setTimeout(() => request.socket.destroy(), 300);
      }
      const chunks = [];
      for await (const chunk of request) {
        chunks.push(chunk);
        if (chunk.includes('CUT OFF WHILE SENDING')) return request.socket.destroy();
      }
      const name = /filename="([^"]+)"/.exec(Buffer.concat(chunks).toString('latin1'))[1];
      sent.push({ name, providers: searchParams.get('providers'), queue: searchParams.get('queue') });
      const { status = 200, reason, broken, during } = answers[name] || {};
      if (during) await during();
      if (broken) return request.socket.destroy();
      return response.writeHead(status, reason ? { oscar_error: reason } : {}).end();
    }
    if (pathname === PAGE) return response.writeHead(200, { 'Content-Type': 'text/html; charset=UTF-8' }).end(html);
    const file = path.join(WEBAPP, path.normalize(pathname));
    if (!/^\/(?:share|js|css)\//.test(pathname) || !fs.existsSync(file)) return response.writeHead(404).end();
    return response.writeHead(200, { 'Content-Type': file.endsWith('.css') ? 'text/css' : 'application/javascript' })
      .end(fs.readFileSync(file));
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const context = await browser.newContext({ baseURL: `http://127.0.0.1:${server.address().port}` });
  try {
    const page = await context.newPage();
    page.setDefaultTimeout(5000);
    page.on('pageerror', (error) => errors.push(error.message));
    await page.goto(PAGE);
    await steps({
      page, sent,
      // Transferring the 8 MiB fixtures to Chromium can exceed five seconds before the upload even starts.
      choose: (...names) => page.setInputFiles('div.noswfupload input[type=file]', names.map((name) => ({ name,
        mimeType: 'application/pdf', buffer: answers[name]?.content || Buffer.from('%PDF-FAKE') })), { timeout: 30000 }),
      upload: () => page.click('#noswfuploadSubmit'),
      // Chromium itself repeats a request when a connection it kept open breaks.
      names: () => sent.map(({ name }) => name).filter((name, i, all) => name !== all[i - 1]),
      listed: () => page.locator('div.noswfupload li').allTextContents(),
      info: () => page.locator('div.noswfupload .info').evaluate((info) => Array.from(info.childNodes)
        .filter((node) => node.nodeType === Node.TEXT_NODE).map((node) => node.data)),
      /** Waits for the page to accept new files again. */
      ready: () => page.waitForFunction(() => !document.getElementById('noswfuploadSubmit').disabled
        && !document.querySelector('div.noswfupload input[type=file]').disabled),
    });
    assert.deepEqual(errors, []);
  } finally {
    await context.close();
    server.closeAllConnections();
    await new Promise((resolve) => server.close(resolve));
  }
}

test('stores every file and empties the list', () => withUploadPage({}, async (uploader) => {
  await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
  await uploader.upload();
  await uploader.ready();
  assert.deepEqual(uploader.names(), ['FAKE-2.pdf', 'FAKE-1.pdf']);
  assert.deepEqual(await uploader.listed(), []);
  assert.deepEqual(await uploader.info(), ['']);
}));

const refusal = { status: 400, reason: 'File is empty' };

test('sends the files after a refused one and keeps the refused one in the list', () => withUploadPage({ 'FAKE-2.pdf': refusal },
  async (uploader) => {
    await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf', 'FAKE-3.pdf');
    await uploader.upload();
    await uploader.ready();
    assert.deepEqual(uploader.names(), ['FAKE-3.pdf', 'FAKE-2.pdf', 'FAKE-1.pdf']);
    assert.deepEqual(await uploader.listed(), ['FAKE-2.pdf'], 'the stored files are not offered for a second upload');
    assert.deepEqual(await uploader.info(), ['WARNING: Unable to upload FAKE-2.pdf(File is empty)']);
  }));

test('names every refused file, also the first and the last one sent', () => withUploadPage(
  { 'FAKE-3.pdf': refusal, 'FAKE-1.pdf': { status: 502 } }, async (uploader) => {
    await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf', 'FAKE-3.pdf');
    await uploader.upload();
    await uploader.ready();
    assert.deepEqual(uploader.names(), ['FAKE-3.pdf', 'FAKE-2.pdf', 'FAKE-1.pdf']);
    assert.deepEqual(await uploader.listed(), ['FAKE-3.pdf', 'FAKE-1.pdf']);
    assert.deepEqual(await uploader.info(), ['WARNING: Unable to upload FAKE-3.pdf(File is empty)',
      'WARNING: Unable to upload FAKE-1.pdf(Upload failed (502))']);
    const [info, button] = await Promise.all(['div.noswfupload .info', '#noswfuploadSubmit']
      .map((part) => uploader.page.locator(part).boundingBox()));
    assert.ok(info.y + info.height <= button.y + 1, 'the button does not cover the warnings');
  }));

for (const [when, answer] of [
  ['before the server answers', { broken: true }],
  ['while a file is being sent', { content: Buffer.concat([Buffer.from('%PDF CUT OFF WHILE SENDING'), Buffer.alloc(8 << 20)]) }],
]) {
  test(`goes on when the connection breaks ${when}`, () => withUploadPage({ 'FAKE-2.pdf': answer }, async (uploader) => {
    await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
    await uploader.upload();
    await uploader.ready();
    assert.equal(uploader.names().at(-1), 'FAKE-1.pdf');
    assert.deepEqual(await uploader.listed(), ['FAKE-2.pdf']);
    assert.deepEqual(await uploader.info(), ['WARNING: Unable to upload FAKE-2.pdf(Upload failed (the connection was interrupted))']);
  }));
}

test('goes on when the server refuses a file before it has received all of it', () => withUploadPage(
  { 'FAKE-2.pdf': { early: true, content: Buffer.alloc(8 << 20) } }, async (uploader) => {
    await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf');
    await uploader.upload();
    await uploader.ready();
    assert.deepEqual(uploader.names(), ['FAKE-1.pdf']);
    assert.deepEqual(await uploader.listed(), ['FAKE-2.pdf']);
    assert.deepEqual(await uploader.info(), ['WARNING: Unable to upload FAKE-2.pdf(Upload failed (413))']);
  }));

test('sends a refused file again with the next press of the button', () => {
  const answers = { 'FAKE-1.pdf': refusal };
  return withUploadPage(answers, async (uploader) => {
    await uploader.choose('FAKE-1.pdf');
    await uploader.upload();
    await uploader.ready();
    delete answers['FAKE-1.pdf'];
    await uploader.upload();
    await uploader.ready();
    assert.equal(uploader.sent.length, 2);
    assert.deepEqual(await uploader.listed(), []);
    assert.deepEqual(await uploader.info(), ['']);
  });
});

test('does not send a waiting file that is removed during the upload', () => {
  const answers = {};
  return withUploadPage(answers, async (uploader) => {
    answers['FAKE-3.pdf'] = { during: () => uploader.page.locator('div.noswfupload li a', { hasText: 'FAKE-2.pdf' }).dblclick() };
    await uploader.choose('FAKE-1.pdf', 'FAKE-2.pdf', 'FAKE-3.pdf');
    await uploader.upload();
    await uploader.ready();
    assert.deepEqual(uploader.names(), ['FAKE-3.pdf', 'FAKE-1.pdf']);
    assert.deepEqual(await uploader.listed(), []);
  });
});

test('sends a file to Unassigned when the provider is changed back to None', () => withUploadPage({}, async (uploader) => {
  const send = async (name) => {
    await uploader.choose(name);
    await uploader.upload();
    await uploader.ready();
  };
  await send('FAKE-untouched.pdf');
  await uploader.page.selectOption('#providerDrop', { label: 'FAKE-Alpha' });
  await send('FAKE-alpha.pdf');
  await uploader.page.selectOption('#providerDrop', { label: 'None' });
  await send('FAKE-none.pdf');
  assert.deepEqual(uploader.sent.map(({ providers }) => providers), ['0', '101', '0']);
}));

test('noswfupload.sendFile settles each XHR at most once when upload error and xhr load race', async () => {
  const vm = require('node:vm');
  const script = fs.readFileSync(path.join(WEBAPP, 'share/javascript/noswfupload.js'), 'utf8');
  const instances = [];
  class FakeEventTarget {
    constructor() { this.listeners = {}; }
    addEventListener(name, fn) { (this.listeners[name] ||= []).push(fn); }
    dispatchEvent(event) { for (const fn of this.listeners[event.type] || []) fn(event); }
  }
  class FakeXHR extends FakeEventTarget {
    constructor() {
      super();
      this.upload = new FakeEventTarget();
      this.readyState = 4;
      this.status = 413;
      instances.push(this);
    }
    open() {}
    setRequestHeader() {}
    getResponseHeader() { return null; }
    send() {}
  }
  const sandbox = {
    XMLHttpRequest: FakeXHR,
    FormData: class FakeFormData { append() {} },
    ProgressEvent: class ProgressEvent { constructor(type) { this.type = type; } },
    setTimeout, clearTimeout, setInterval, clearInterval,
    document: {}, window: {},
  };
  sandbox.window = sandbox;
  vm.runInNewContext(script, sandbox);

  // Case 1: xhr load fires first (413 early response), then upload error fires before the 15ms poll settles.
  const calls1 = [];
  sandbox.noswfupload.sendFile({
    url: '/upload', file: { fileSize: 10 },
    onload: () => calls1.push('load'),
    onerror: (msg) => calls1.push(`error:${msg}`),
    onabort: () => calls1.push('abort'),
  }, -1);
  const xhr1 = instances.at(-1);
  xhr1.dispatchEvent({ type: 'load' });
  xhr1.upload.dispatchEvent({ type: 'error' });
  await new Promise((resolve) => setTimeout(resolve, 40));
  assert.deepEqual(calls1, ['error:Upload failed (413)']);

  // Case 2: upload error fires first, then xhr load fires afterwards — must not settle twice.
  const calls2 = [];
  sandbox.noswfupload.sendFile({
    url: '/upload', file: { fileSize: 10 },
    onload: () => calls2.push('load'),
    onerror: () => calls2.push('error'),
    onabort: () => calls2.push('abort'),
  }, -1);
  const xhr2 = instances.at(-1);
  xhr2.status = 200;
  xhr2.upload.dispatchEvent({ type: 'error' });
  xhr2.dispatchEvent({ type: 'load' });
  await new Promise((resolve) => setTimeout(resolve, 40));
  assert.deepEqual(calls2, ['error']);

  // Case 3: upload abort fires first, then xhr load fires — must not invoke onload.
  const calls3 = [];
  sandbox.noswfupload.sendFile({
    url: '/upload', file: { fileSize: 10 },
    onload: () => calls3.push('load'),
    onerror: () => calls3.push('error'),
    onabort: () => calls3.push('abort'),
  }, -1);
  const xhr3 = instances.at(-1);
  xhr3.status = 200;
  xhr3.upload.dispatchEvent({ type: 'abort' });
  xhr3.dispatchEvent({ type: 'load' });
  await new Promise((resolve) => setTimeout(resolve, 40));
  assert.deepEqual(calls3, ['abort']);
});
