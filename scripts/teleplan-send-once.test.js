/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Issue #7011: Send on the BC Teleplan submission page uploads a batch's claims to MSP. A
// double click used to post two Sends, and both uploaded the batch, so MSP received every
// claim twice. The server now commits a claim for the whole file before uploading it
// (TeleplanBatchSendService, pinned by its unit and integration tests). The page also
// stops a second click from asking again while the first Send is on its way, and gives Send
// back when no request could be sent at all. This runs the page's extracted script against
// a small fake DOM and carlosPage registry.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const PAGE = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp'),
  'utf8');
const SCRIPT = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/billing/CA/BC/teleplanSubmission.js'),
  'utf8');

// The year of the archive the page shows. A Send names it, so the page that comes back after the
// Send shows the same year's batches rather than the current year's (CodeRabbit review of #7019).
const SHOWN_YEAR = '2025';
const SEND_ACTION = '/carlos/billing/CA/BC/ManageTeleplanSendFile';

class FakeElement {
  constructor(tag, dataset = {}) {
    this.tagName = tag.toUpperCase();
    this.dataset = { ...dataset };
    this.children = [];
    this.attributes = new Map();
    this.textContent = '';
  }
  appendChild(child) { this.children.push(child); return child; }
  setAttribute(name, value) { this.attributes.set(name, String(value)); }
  getAttribute(name) { return this.attributes.has(name) ? this.attributes.get(name) : null; }
  removeAttribute(name) { this.attributes.delete(name); }
  closest(selector) {
    assert.equal(selector, '[data-send-action]');
    return { dataset: { sendAction: SEND_ACTION, year: SHOWN_YEAR } };
  }
}

// Loads the extracted page script with carlosSubmitForm answering each submit with the next of
// `answers`, and window.confirm answering each question with the next of `confirms` (true when none are left).
function loadPage(answers, confirms = []) {
  const submitted = [];
  const listeners = {};
  const handlers = {};
  const starters = {};
  const links = [];
  const body = new FakeElement('body');
  const document = {
    body,
    createElement: (tag) => new FakeElement(tag),
    querySelectorAll: (selector) => {
      assert.equal(selector, '[data-send-label]');
      return links.filter((link) => link.getAttribute('data-send-label') !== null);
    },
    getElementById: () => null,
  };
  const asked = [];
  const window = {
    addEventListener: (type, listener) => { listeners[type] = listener; },
    confirm: (question) => {
      asked.push(question);
      return confirms.length ? confirms.shift() : true;
    },
  };
  const carlosPage = {
    start: (name, fn) => { starters[name] = fn; },
    on: (type, map) => {
      handlers[type] = { ...(handlers[type] || {}), ...map };
    },
  };
  const context = {
    document,
    window,
    carlosPage,
    carlosSubmitForm: (form) => {
      const fields = Object.fromEntries(form.children.map((input) => [input.name, input.value]));
      submitted.push({ action: form.action, method: form.method, fields });
      return answers.shift() || Promise.resolve();
    },
  };
  vm.createContext(context);
  vm.runInContext(SCRIPT, context);
  assert.equal(typeof starters['billing.teleplan.submission'], 'function');
  starters['billing.teleplan.submission']({ dataset: { sendAction: SEND_ACTION, year: SHOWN_YEAR } });
  const sendAction = handlers.click['billing.teleplan.send'];
  assert.equal(typeof sendAction, 'function');
  const newLink = (batchId, reconciledAttempt) => {
    const dataset = { batchId };
    if (reconciledAttempt) dataset.reconciledAttempt = reconciledAttempt;
    const link = new FakeElement('button', dataset);
    link.textContent = '\n                        Send\n                    ';
    links.push(link);
    return link;
  };
  return { sendAction, submitted, listeners, newLink, asked };
}

test('the page links the extracted script with scriptPolicy and zero inline scripts or handlers', () => {
  assert.match(PAGE, /<carlos:scriptPolicy\s*\/>/);
  assert.match(PAGE, /<carlos:script\s+src="\/js\/billing\/CA\/BC\/teleplanSubmission\.js"/);
  assert.match(PAGE, /data-start="billing\.teleplan\.submission"/);
  assert.match(PAGE, /data-send-action="\$\{pageContext\.request\.contextPath\}\/billing\/CA\/BC\/ManageTeleplanSendFile"/);
  assert.match(PAGE, /data-year="\$\{carlos:forHtmlAttribute\(page\.thisYear\)\}"/);
  assert.doesNotMatch(PAGE, /<script(?![^>]*\bsrc=)/i);
  assert.doesNotMatch(PAGE, /\sonclick\s*=/i);
});

test('a double click on Send posts one Send', async () => {
  const page = loadPage([]);
  const link = page.newLink('7');

  page.sendAction(link);
  page.sendAction(link);
  await Promise.resolve();

  assert.equal(page.submitted.length, 1);
  assert.deepEqual(page.submitted[0], {
    action: SEND_ACTION,
    method: 'post',
    fields: { id: '7', year: SHOWN_YEAR },
  });
  assert.equal(link.textContent, 'Sending…');
  assert.equal(link.getAttribute('aria-disabled'), 'true');
});

test('a second batch is not sent while the first Send is on its way', () => {
  const page = loadPage([]);

  page.sendAction(page.newLink('7'));
  page.sendAction(page.newLink('8'));

  assert.equal(page.submitted.length, 1);
  assert.equal(page.submitted[0].fields.id, '7');
});

test('Send works again when no request could be sent', async () => {
  const page = loadPage([Promise.reject(new Error('no CSRF token'))]);
  const link = page.newLink('7');
  const label = link.textContent;

  page.sendAction(link);
  await new Promise((resolve) => setImmediate(resolve));

  assert.equal(link.textContent, label);
  assert.equal(link.getAttribute('aria-disabled'), null);
  page.sendAction(link);
  assert.equal(page.submitted.length, 2);
});

test('Back to a cached page gives Send back without posting anything', () => {
  const page = loadPage([new Promise(() => {})]);
  const link = page.newLink('7');
  page.sendAction(link);
  assert.ok(page.listeners.pageshow, 'the page listens for pageshow');

  page.listeners.pageshow({ persisted: false });
  assert.equal(link.textContent, 'Sending…');

  page.listeners.pageshow({ persisted: true });
  assert.match(link.textContent, /Send/);
  assert.doesNotMatch(link.textContent, /Sending/);
  assert.equal(page.submitted.length, 1);
  page.sendAction(link);
  assert.equal(page.submitted.length, 2);
});

test('the Send button passes its batch id through data attributes', () => {
  assert.match(PAGE, /data-on-click="billing\.teleplan\.send"\s+data-batch-id="\$\{carlos:forHtmlAttribute\(batch\.id\)\}"/);
});

test('Send and Send again are buttons that look like the links they were', () => {
  // A Send posts; it is not a link to anywhere, so keyboard and screen-reader users get a button.
  assert.match(PAGE, /<button type="button" class="btn btn-link p-0 teleplan-send-button"\s+data-on-click="billing\.teleplan\.send"\s+data-batch-id="\$\{carlos:forHtmlAttribute\(batch\.id\)\}">/);
  assert.doesNotMatch(PAGE, /<a\b[^>]*billing\.teleplan\.send/);
  assert.match(PAGE, /\.teleplan-send-button \{ font: inherit; vertical-align: baseline; \}/);
});

// An upload whose outcome CARLOS could not confirm is shown beside its batch with Send again, which names that
// upload. The server refuses every other Send of the batch, so the user is asked first whether MSP confirmed the
// earlier upload did not arrive.
test('Send again names the unconfirmed upload once the user confirms', async () => {
  const page = loadPage([]);
  const link = page.newLink('7', '1765000000123');
  link.setAttribute('data-confirm', 'Send it again now?');

  page.sendAction(link);

  assert.deepEqual(page.asked, ['Send it again now?']);
  assert.equal(page.submitted.length, 1);
  assert.deepEqual(page.submitted[0].fields,
    { id: '7', year: SHOWN_YEAR, reconciledAttempt: '1765000000123' });
});

test('Send again posts nothing when the user does not confirm, and stays usable', () => {
  const page = loadPage([], [false]);
  const link = page.newLink('7', '1765000000123');
  link.setAttribute('data-confirm', 'Send it again now?');
  const label = link.textContent;

  page.sendAction(link);

  assert.equal(page.submitted.length, 0);
  assert.equal(link.textContent, label);
  page.sendAction(link);
  assert.equal(page.submitted.length, 1);
});

test('a plain Send asks nothing and names no upload', () => {
  const page = loadPage([]);

  page.sendAction(page.newLink('7'));

  assert.deepEqual(page.asked, []);
  assert.deepEqual(page.submitted[0].fields, { id: '7', year: SHOWN_YEAR });
});

test('the Send again button asks first and names the upload the page warns about', () => {
  assert.match(PAGE, /<button type="button" class="teleplan-send-again btn btn-link p-0 teleplan-send-button"\s+data-on-click="billing\.teleplan\.send"\s+data-batch-id="\$\{carlos:forHtmlAttribute\(batch\.id\)\}"\s+data-reconciled-attempt="\$\{carlos:forHtmlAttribute\(batch\.unconfirmedAttempt\)\}"\s+data-confirm="\$\{carlos:forHtmlAttribute\(sendAgainConfirm\)\}">/);
});
