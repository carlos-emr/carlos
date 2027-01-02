/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The eForm timer shim's Content-Security-Policy listener, run from the shipped source.
 *
 * CARLOS serves two policies on a rendered eForm: the enforced page policy and the report-only
 * nonce policy of BrowserPolicyInterceptor. A report-only violation blocks nothing, so it must not mark the form as failed or
 * show the "could not run a legacy timer" banner; an enforced one that stops an inline or eval
 * script still must. The stand-in window and document below carry only what the shim touches while
 * installing and while handling the event.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const shimPath = path.join(__dirname, '../src/main/webapp/eform/eform-runtime-compat.js');
const source = fs.readFileSync(shimPath, 'utf8');

function installShim() {
  const listeners = {};
  const body = {
    children: [],
    firstChild: null,
    insertBefore(node) { body.children.unshift(node); return node; },
  };
  const document = {
    readyState: 'complete',
    body,
    head: null,
    documentElement: null,
    addEventListener(type, handler) { (listeners[type] = listeners[type] || []).push(handler); },
    removeEventListener() {},
    getElementById(id) { return body.children.find(node => node.id === id) || null; },
    createElement() {
      const children = [];
      let text = '';
      return {
        style: {},
        setAttribute() {},
        addEventListener() {},
        appendChild(child) { children.push(child); return child; },
        get textContent() { return text + children.map(child => child.textContent).join(''); },
        set textContent(value) { text = value; },
      };
    },
  };
  const dispatched = [];
  const window = {
    setTimeout, clearTimeout, setInterval, clearInterval,
    addEventListener() {},
    removeEventListener() {},
    dispatchEvent(event) { dispatched.push(event.type); },
    CustomEvent: class { constructor(type) { this.type = type; } },
  };
  window.window = window;
  window.document = document;
  vm.runInNewContext(source, window, { filename: shimPath });
  return {
    status: window.__carlosEformTimerCompat,
    dispatched,
    banner: () => document.getElementById('carlos-eform-timer-compat-error'),
    violation(event) { (listeners.securitypolicyviolation || []).forEach(handler => handler(event)); },
  };
}

test('a report-only inline-handler violation leaves the form healthy', () => {
  const page = installShim();
  page.violation({ disposition: 'report', blockedURI: 'inline', violatedDirective: 'script-src-attr' });
  page.violation({ disposition: 'report', blockedURI: 'eval', violatedDirective: 'script-src' });

  assert.equal(page.status.installed, true);
  assert.equal(page.status.failed, false);
  assert.equal(page.status.errorMessage, null);
  assert.equal(page.banner(), null);
  assert.deepEqual(page.dispatched, []);
});

for (const blockedURI of ['inline', 'eval']) {
  test(`an enforced ${blockedURI} script violation marks the form and shows the advisory`, () => {
    const page = installShim();
    page.violation({ disposition: 'enforce', blockedURI, violatedDirective: 'script-src-elem' });

    assert.equal(page.status.failed, true);
    assert.equal(page.status.errorMessage, 'Content Security Policy blocked timer compatibility');
    assert.match(page.banner().textContent, /could not run a legacy timer/);
    assert.deepEqual(page.dispatched, ['carlos:eform-timer-compat-error']);
  });
}

test('a browser that reports no disposition is treated as enforcing', () => {
  const page = installShim();
  page.violation({ blockedURI: 'inline', violatedDirective: 'script-src' });

  assert.equal(page.status.failed, true);
});

test('an enforced violation of another directive is not a timer failure', () => {
  const page = installShim();
  page.violation({ disposition: 'enforce', blockedURI: 'inline', violatedDirective: 'style-src-attr' });
  page.violation({ disposition: 'enforce', blockedURI: 'http://localhost/x.js', violatedDirective: 'script-src-elem' });

  assert.equal(page.status.failed, false);
  assert.equal(page.banner(), null);
});
