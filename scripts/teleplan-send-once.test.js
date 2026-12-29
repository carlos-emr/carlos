/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Issue #7011: Send on the BC Teleplan submission page uploads a batch's claims to MSP. A
// double click used to post two Sends, and both uploaded the batch, so MSP received every
// claim twice. The server now holds the batch's row from its status check until it is marked
// sent (TeleplanBatchSendService, pinned by its unit and integration tests); the page also
// stops a second click from asking again while the first Send is on its way, and gives Send
// back when no request could be sent at all. This runs the page's own script against a small
// fake DOM.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const PAGE = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp'),
  'utf8');

// The year of the archive the page shows. A Send names it, so the page that comes back after the
// Send shows the same year's batches rather than the current year's (CodeRabbit review of #7019).
const SHOWN_YEAR = '2025';
const YEAR_EL = '${carlos:forJavaScript(thisYear)}';

// The inline script that defines sendTeleplanFile, with its context-path scriptlet and the
// encoded year of the shown archive replaced by fixed values.
function sendScript() {
  const blocks = [...PAGE.matchAll(/<script\b[^>]*>([\s\S]*?)<\/script\b[^>]*>/gi)].map((m) => m[1]);
  const script = blocks.find((block) => block.includes('function sendTeleplanFile('));
  assert.ok(script, 'the page defines sendTeleplanFile in an inline script');
  assert.ok(script.includes(YEAR_EL), 'a Send names the shown year through the null-safe JavaScript encoder');
  return script.replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos').split(YEAR_EL).join(SHOWN_YEAR);
}

class FakeElement {
  constructor(tag) {
    this.tagName = tag.toUpperCase();
    this.children = [];
    this.attributes = new Map();
    this.textContent = '';
  }
  appendChild(child) { this.children.push(child); return child; }
  setAttribute(name, value) { this.attributes.set(name, String(value)); }
  getAttribute(name) { return this.attributes.has(name) ? this.attributes.get(name) : null; }
  removeAttribute(name) { this.attributes.delete(name); }
}

// Loads the page script with carlosSubmitForm answering each submit with the next of `answers`, and
// window.confirm answering each question with the next of `confirms` (true when none are left).
function loadPage(answers, confirms = []) {
  const submitted = [];
  const listeners = {};
  const links = [];
  const body = new FakeElement('body');
  const document = {
    body,
    createElement: (tag) => new FakeElement(tag),
    querySelectorAll: (selector) => {
      assert.equal(selector, '[data-send-label]');
      return links.filter((link) => link.getAttribute('data-send-label') !== null);
    },
  };
  const asked = [];
  const window = {
    addEventListener: (type, listener) => { listeners[type] = listener; },
    confirm: (question) => {
      asked.push(question);
      return confirms.length ? confirms.shift() : true;
    },
  };
  const context = {
    document,
    window,
    carlosSubmitForm: (form) => {
      const fields = Object.fromEntries(form.children.map((input) => [input.name, input.value]));
      submitted.push({ action: form.action, method: form.method, fields });
      return answers.shift() || Promise.resolve();
    },
  };
  vm.createContext(context);
  vm.runInContext(sendScript(), context);
  const newLink = () => {
    const link = new FakeElement('button');
    link.textContent = '\n                        Send\n                    ';
    links.push(link);
    return link;
  };
  return { context, submitted, listeners, newLink, asked };
}

test('a double click on Send posts one Send', async () => {
  const page = loadPage([]);
  const link = page.newLink();

  page.context.sendTeleplanFile('7', link);
  page.context.sendTeleplanFile('7', link);
  await Promise.resolve();

  assert.equal(page.submitted.length, 1);
  assert.deepEqual(page.submitted[0], {
    action: '/carlos/billing/CA/BC/ManageTeleplan',
    method: 'post',
    fields: { id: '7', method: 'sendFile', year: SHOWN_YEAR },
  });
  assert.equal(link.textContent, 'Sending…');
  assert.equal(link.getAttribute('aria-disabled'), 'true');
});

test('a second batch is not sent while the first Send is on its way', () => {
  const page = loadPage([]);

  page.context.sendTeleplanFile('7', page.newLink());
  page.context.sendTeleplanFile('8', page.newLink());

  assert.equal(page.submitted.length, 1);
  assert.equal(page.submitted[0].fields.id, '7');
});

test('Send works again when no request could be sent', async () => {
  const page = loadPage([Promise.reject(new Error('no CSRF token'))]);
  const link = page.newLink();
  const label = link.textContent;

  page.context.sendTeleplanFile('7', link);
  await new Promise((resolve) => setImmediate(resolve));

  assert.equal(link.textContent, label);
  assert.equal(link.getAttribute('aria-disabled'), null);
  page.context.sendTeleplanFile('7', link);
  assert.equal(page.submitted.length, 2);
});

test('Back to a cached page gives Send back without posting anything', () => {
  const page = loadPage([new Promise(() => {})]);
  const link = page.newLink();
  page.context.sendTeleplanFile('7', link);
  assert.ok(page.listeners.pageshow, 'the page listens for pageshow');

  page.listeners.pageshow({ persisted: false });
  assert.equal(link.textContent, 'Sending…');

  page.listeners.pageshow({ persisted: true });
  assert.match(link.textContent, /Send/);
  assert.doesNotMatch(link.textContent, /Sending/);
  assert.equal(page.submitted.length, 1);
  page.context.sendTeleplanFile('7', link);
  assert.equal(page.submitted.length, 2);
});

test('the Send link passes itself to the guard', () => {
  assert.match(PAGE, /onclick="sendTeleplanFile\('\$\{billAct\.id\}', this\);"/);
});

test('Send and Send again are buttons that look like the links they were', () => {
  // A Send posts; it is not a link to anywhere, so keyboard and screen-reader users get a button.
  assert.match(PAGE, /<button type="button" class="btn btn-link p-0 teleplan-send-button"\s+onclick="sendTeleplanFile\('\$\{billAct\.id\}', this\);">/);
  assert.doesNotMatch(PAGE, /<a\b[^>]*sendTeleplanFile/);
  assert.match(PAGE, /\.teleplan-send-button \{ font: inherit; vertical-align: baseline; \}/);
});

// An upload whose outcome CARLOS could not confirm is shown beside its batch with Send again, which names that
// upload. The server refuses every other Send of the batch, so the user is asked first whether MSP confirmed the
// earlier upload did not arrive.
test('Send again names the unconfirmed upload once the user confirms', async () => {
  const page = loadPage([]);
  const link = page.newLink();
  link.setAttribute('data-confirm', 'Send it again now?');

  page.context.sendTeleplanFile('7', link, '1765000000123');

  assert.deepEqual(page.asked, ['Send it again now?']);
  assert.equal(page.submitted.length, 1);
  assert.deepEqual(page.submitted[0].fields,
    { id: '7', method: 'sendFile', year: SHOWN_YEAR, reconciledAttempt: '1765000000123' });
});

test('Send again posts nothing when the user does not confirm, and stays usable', () => {
  const page = loadPage([], [false]);
  const link = page.newLink();
  link.setAttribute('data-confirm', 'Send it again now?');
  const label = link.textContent;

  page.context.sendTeleplanFile('7', link, '1765000000123');

  assert.equal(page.submitted.length, 0);
  assert.equal(link.textContent, label);
  page.context.sendTeleplanFile('7', link, '1765000000123');
  assert.equal(page.submitted.length, 1);
});

test('a plain Send asks nothing and names no upload', () => {
  const page = loadPage([]);

  page.context.sendTeleplanFile('7', page.newLink());

  assert.deepEqual(page.asked, []);
  assert.deepEqual(page.submitted[0].fields, { id: '7', method: 'sendFile', year: SHOWN_YEAR });
});

test('the Send again link asks first and names the upload the page warns about', () => {
  assert.match(PAGE, /<button type="button" class="teleplan-send-again btn btn-link p-0 teleplan-send-button"\s+data-confirm="<carlos:encode value='\$\{sendAgainConfirm\}' context='htmlAttribute'\/>"/);
  assert.match(PAGE, /onclick="sendTeleplanFile\('\$\{billAct\.id\}', this, '<carlos:encode value='\$\{unconfirmedAttempt\[billAct\.id\]\}' context='javaScriptAttribute'\/>'\);"/);
});
