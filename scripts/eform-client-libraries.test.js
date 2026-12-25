/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const APCACHE_SOURCE = fs.readFileSync(
  path.join(ROOT, 'src/main/webapp/library/eforms/APCache.js'),
  'utf8',
);
const PRINT_CONTROL_SOURCE = fs.readFileSync(
  path.join(ROOT, 'src/main/webapp/library/eforms/printControl.js'),
  'utf8',
);

function createMockDom() {
  const byId = new Map();
  const bodyChildren = [];
  const body = {
    get firstChild() {
      return bodyChildren[0] || null;
    },
    appendChild(node) {
      node.parentNode = body;
      bodyChildren.push(node);
      if (node.id) byId.set(node.id, node);
      return node;
    },
    insertBefore(node, ref) {
      node.parentNode = body;
      const idx = bodyChildren.indexOf(ref);
      if (idx === -1) bodyChildren.push(node);
      else bodyChildren.splice(idx, 0, node);
      if (node.id) byId.set(node.id, node);
      return node;
    },
    removeChild(node) {
      const idx = bodyChildren.indexOf(node);
      if (idx !== -1) bodyChildren.splice(idx, 1);
      if (node.id) byId.delete(node.id);
      node.parentNode = null;
      return node;
    },
  };

  function makeNode(tag) {
    const attrs = {};
    const listeners = {};
    const children = [];
    const node = {
      tagName: tag.toUpperCase(),
      id: '',
      className: '',
      style: {},
      children,
      _textContent: '',
      _innerHTML: '',
      get textContent() {
        return this._textContent;
      },
      set textContent(val) {
        this._textContent = String(val);
      },
      get innerHTML() {
        return this._innerHTML;
      },
      set innerHTML(_val) {
        throw new Error('innerHTML assignment is forbidden in showLookupFailureNotice');
      },
      setAttribute(name, value) {
        attrs[name] = String(value);
      },
      getAttribute(name) {
        return attrs[name];
      },
      appendChild(child) {
        child.parentNode = node;
        children.push(child);
        return child;
      },
      addEventListener(type, fn) {
        listeners[type] = listeners[type] || [];
        listeners[type].push(fn);
      },
      click() {
        for (const fn of listeners.click || []) fn();
      },
      querySelector(sel) {
        if (sel.startsWith('.')) {
          const cls = sel.slice(1);
          return children.find((c) => c.className === cls) || null;
        }
        return null;
      },
    };
    return node;
  }

  return {
    byId,
    bodyChildren,
    document: {
      body,
      getElementById(id) {
        return byId.get(id) || null;
      },
      createElement(tag) {
        return makeNode(tag);
      },
    },
  };
}

function loadApCacheEnv({ search = '?fid=5', demographicNo, rendererUrl } = {}) {
  const requests = [];
  const dom = createMockDom();
  if (rendererUrl !== undefined) {
    dom.byId.set('carlosEformRendererApCacheUrl', { value: rendererUrl });
  }

  const jquery = (response) => {
    if (!Array.isArray(response)) {
      return {
        attr: (name) => response[name],
        val: () => response.value,
      };
    }
    response.filter = (selector) => {
      const m = selector.match(/name="([^"]+)"/);
      const name = m ? m[1] : '';
      const matches = Array.prototype.filter.call(response, (item) => item.name === name);
      matches.val = () => matches[0]?.value;
      return matches;
    };
    return response;
  };
  jquery.ajax = (opts) => requests.push(opts);

  const context = {
    window: { location: { search } },
    document: dom.document,
    jQuery: jquery,
    alert() {},
    console,
  };
  if (demographicNo !== undefined) {
    context.demographicNo = demographicNo;
  }
  vm.createContext(context);
  vm.runInContext(APCACHE_SOURCE, context);
  return { context, requests, dom };
}

test('APCache exposes only the documented public surface and stores mappings privately', () => {
  const { context } = loadApCacheEnv();
  assert.equal(typeof context.createCache, 'function');
  assert.equal(typeof context.showLookupFailureNotice, 'function');

  const cache = context.createCache({});
  assert.deepEqual(
    Object.keys(cache).sort(),
    ['addMapping', 'contains', 'flushCache', 'get', 'getMapping', 'isEmpty', 'lookup', 'put', 'values'],
  );
  assert.equal('mappings' in cache, false);
  assert.equal('clear' in cache, false);

  const mapping = cache.addMapping({
    name: 'letterhead',
    values: ['clinic_name'],
    storeInCacheHandler() {},
    cacheResponseHandler() {},
  });
  assert.deepEqual(Object.keys(mapping).sort(), ['name', 'onStoreInCache', 'values']);
  assert.equal(cache.getMapping('letterhead'), mapping);
});

test('APCache supports storeInCacheHandler, cacheResponseHandler with mapping `this`, and newline normalization', () => {
  const { context, requests } = loadApCacheEnv();
  const events = [];
  const cache = context.createCache({});
  cache.addMapping({
    name: 'letterhead',
    values: ['clinic_name', 'doctor'],
    storeInCacheHandler(key, value) {
      events.push(`store:${this.name}:${key}=${value}`);
      cache.put(this.name, `${cache.get('clinic_name') || ''}|${cache.get('doctor') || ''}`);
    },
    cacheResponseHandler(lookupKey) {
      events.push(`done:${this.name}:${lookupKey}:${cache.get(this.name)}`);
    },
  });

  cache.lookup('letterhead');
  assert.equal(requests.length, 1);
  assert.equal('timeout' in requests[0], false, 'unspecified timeout must not override ajaxSettings');

  requests[0].success([
    { name: 'oscarAPCacheLookupType', value: 'letterhead' },
    { name: 'clinic_name', value: 'Line 1\r\nLine 2' },
    { name: 'doctor', value: 'Dr. FAKE' },
  ]);

  assert.equal(cache.get('clinic_name'), 'Line 1<br>Line 2');
  assert.equal(cache.get('letterhead'), 'Line 1<br>Line 2|Dr. FAKE');
  assert.equal(events.filter((e) => e.startsWith('store:letterhead:')).length, 1);
  assert.equal(events.at(-1), 'done:letterhead:letterhead:Line 1<br>Line 2|Dr. FAKE');
});

test('APCache invokes composite activeMapping.onStoreInCache once after all fields are stored and once on empty responses', () => {
  const { context, requests } = loadApCacheEnv();
  const cache = context.createCache({});
  let storeCalls = 0;
  let emptyStoreCalls = 0;

  cache.addMapping({
    name: 'closing',
    values: ['first_part', 'second_part'],
    storeInCacheHandler() {
      storeCalls++;
      // Must see BOTH sibling fields already in cache on the very first invocation.
      assert.equal(cache.get('first_part'), 'Regards');
      assert.equal(cache.get('second_part'), 'Dr. FAKE');
      cache.put('closing', `${cache.get('first_part')}, ${cache.get('second_part')}`);
    },
  });

  cache.lookup('closing');
  requests[0].success([
    { name: 'oscarAPCacheLookupType', value: 'closing' },
    { name: 'first_part', value: 'Regards' },
    { name: 'second_part', value: 'Dr. FAKE' },
  ]);
  assert.equal(storeCalls, 1);
  assert.equal(cache.get('closing'), 'Regards, Dr. FAKE');

  cache.addMapping({
    name: 'empty_composite',
    values: ['missing_a', 'missing_b'],
    storeInCacheHandler(k) {
      emptyStoreCalls++;
      assert.equal(k, 'empty_composite');
    },
  });
  cache.lookup('empty_composite');
  requests[1].success([{ name: 'oscarAPCacheLookupType', value: 'empty_composite' }]);
  assert.equal(emptyStoreCalls, 1);
});

test('APCache renderer capability URL isolates query from page location and global demographicNo', () => {
  const { context, requests } = loadApCacheEnv({
    search: '?fid=99&demographic_no=777&secret=dropme',
    demographicNo: { value: '777' },
    rendererUrl: '/carlos/EFormApCacheForPdfGenerationServlet?token=cap123',
  });
  const cache = context.createCache({});
  cache.lookup('today', 4500);

  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, '/carlos/EFormApCacheForPdfGenerationServlet?token=cap123');
  assert.equal(requests[0].data, 'oscarAPCacheLookupType=today&key=today');
  assert.equal(requests[0].timeout, 4500);
});

test('APCache suppresses stale responses and rejects mismatched lookupType before mutating cache', () => {
  const { context, requests } = loadApCacheEnv();
  const cache = context.createCache({ flushCache: false });
  let staleCalled = false;
  let errorCalled = false;

  cache.lookup('today', 1000, {
    isCurrent: () => false,
    onStale: () => {
      staleCalled = true;
    },
    onResponse: () => {
      throw new Error('stale response must not call onResponse');
    },
  });
  requests[0].success([
    { name: 'oscarAPCacheLookupType', value: 'today' },
    { name: 'today', value: '2026-12-19' },
  ]);
  assert.equal(staleCalled, true);
  assert.equal(cache.contains('today'), false);

  cache.lookup('today', 1000, {
    isCurrent: () => true,
    onResponse: () => {
      throw new Error('mismatched type must not call onResponse');
    },
    onError: (_xhr, status) => {
      errorCalled = status === 'parsererror';
    },
  });
  requests[1].success([
    { name: 'oscarAPCacheLookupType', value: 'other_key' },
    { name: 'today', value: '2026-12-19' },
  ]);
  assert.equal(errorCalled, true);
  assert.equal(cache.contains('today'), false);
});

test('APCache showLookupFailureNotice renders failure keys strictly via textContent and can be dismissed', () => {
  const { context, requests, dom } = loadApCacheEnv();
  const cache = context.createCache({});
  cache.lookup('missing_ap');
  requests[0].success([
    { name: 'oscarAPCacheLookupType', value: 'missing_ap' },
    { name: 'oscarAPCacheLookupFailures', value: '<img src=x onerror=alert(1)>' },
  ]);

  assert.equal(cache.contains('oscarAPCacheLookupFailures'), false);
  const banner = dom.document.getElementById('carlos-apcache-lookup-failure');
  assert.ok(banner, 'failure notice banner should be created');
  assert.equal(banner.getAttribute('role'), 'alert');
  assert.equal(banner.className, 'DoNotPrint');
  const msg = banner.querySelector('.carlos-apcache-lookup-failure-message');
  assert.match(msg.textContent, /<img src=x onerror=alert\(1\)>/);

  const dismissBtn = banner.children.find((c) => c.tagName === 'BUTTON');
  dismissBtn.click();
  assert.equal(dom.document.getElementById('carlos-apcache-lookup-failure'), null);
});

test('APCache lookup-failure notice leaves every part of the form where it was', async (t) => {
  const { launchTestChromium } = require('./lib/test-chromium');
  const browser = await launchTestChromium();
  t.after(() => browser.close());
  const page = await browser.newPage();
  // A scanned page in the normal flow, with its fields placed relative to the page.
  await page.setContent(`<!DOCTYPE html><html><body>
    <img id="scan" alt="FAKE form" width="700" height="900">
    <form><input id="field" style="position:absolute;left:100px;top:200px"></form>
    <button id="below" type="button">Below</button></body></html>`);
  await page.addScriptTag({ path: path.join(ROOT, 'src/main/webapp/library/jquery/jquery-3.7.1.min.js') });
  await page.addScriptTag({ content: APCACHE_SOURCE });
  const tops = () => page.evaluate(() => ['scan', 'field', 'below']
    .map((id) => document.getElementById(id).getBoundingClientRect().top + window.scrollY));
  const before = await tops();

  await page.evaluate(() => {
    window.jQuery.ajax = (options) => options.success(
      '<input name="oscarAPCacheLookupType" value="patient_name">'
      + '<input name="oscarAPCacheLookupFailures" value="patient_name,doctor">',
    );
    createCache({}).lookup('patient_name');
  });

  const notice = page.locator('#carlos-apcache-lookup-failure');
  assert.equal(await notice.isVisible(), true);
  assert.deepEqual(await tops(), before);
  const text = await notice.innerText();
  assert.match(text, /patient_name,doctor/);
  assert.match(text, /blank/i, 'the notice says that the fields are blank');
  assert.match(text, /check .* before/i, 'the notice asks to check the fields before saving');

  await page.evaluate(() => window.scrollTo(0, 400));
  const box = await notice.boundingBox();
  assert.equal(box.y, 0, 'the notice stays in view');
  assert.ok(box.width <= await page.evaluate(() => document.documentElement.clientWidth));
  await notice.getByRole('button', { name: 'Dismiss' }).click();
  assert.equal(await notice.count(), 0);

  // A fixed notice does not scroll, so its button must stay inside the window under a long list too.
  await page.setViewportSize({ width: 480, height: 600 });
  await page.evaluate(() => window.showLookupFailureNotice(
    Array.from({ length: 12 }, (_, n) => `FAKE_lookup_key_${n}`).join(',')));
  const button = await notice.getByRole('button', { name: 'Dismiss' }).boundingBox();
  assert.ok(button.x + button.width <= 480, `Dismiss ends at ${button.x + button.width} of 480`);
});

test('APCache lookup-failure notice stays off the printed form', async (t) => {
  const { launchTestChromium } = require('./lib/test-chromium');
  const browser = await launchTestChromium();
  t.after(() => browser.close());
  const page = await browser.newPage();
  // The rule that the eForm generator writes into a form; a fixed box would be printed on every page.
  await page.setContent(`<!DOCTYPE html><html><head><style>
    @media print { .DoNotPrint { display: none; } }</style></head>
    <body><p>FAKE Clinic</p></body></html>`);
  await page.addScriptTag({ content: APCACHE_SOURCE });
  const notice = page.locator('#carlos-apcache-lookup-failure');

  // A notice that was dismissed and one that was shown anew behave the same.
  for (const keys of ['patient_name', 'doctor']) {
    await page.evaluate((failed) => {
      window.showLookupFailureNotice(failed);
      window.showLookupFailureNotice(`${failed},age`);
    }, keys);
    assert.match(await notice.innerText(), new RegExp(`${keys},age`));
    await page.emulateMedia({ media: 'print' });
    assert.equal(await notice.isVisible(), false, 'the notice is not printed');
    await page.emulateMedia({ media: 'screen' });
    assert.equal(await notice.isVisible(), true, 'the notice is back on the screen after printing');
    await notice.getByRole('button', { name: 'Dismiss' }).click();
    assert.equal(await notice.count(), 0);
  }
});

function createPrintControlEnv({ hasLetter = false, hasSaveRtl = false, throwOnSubmit = false } = {}) {
  const elementsById = new Map();
  const elementsByName = new Map();
  const afterInserted = [];
  let submitCount = 0;
  let saveRtlCalls = 0;
  let timerSet = false;

  const rawForm = {
    submit() {
      submitCount++;
      if (throwOnSubmit) {
        throw new Error('synthetic submit error');
      }
    },
  };

  function makeEl(attrs) {
    const handlers = {};
    const el = {
      attrs: { ...attrs },
      value: attrs.value ?? '',
      click() {
        for (const fn of handlers.click || []) fn();
      },
      on(evt, fn) {
        handlers[evt] = handlers[evt] || [];
        handlers[evt].push(fn);
        return el;
      },
      val(next) {
        if (arguments.length === 0) return el.value;
        el.value = String(next);
        return el;
      },
      after(...nodes) {
        afterInserted.push(...nodes);
        return el;
      },
    };
    if (attrs.id) elementsById.set(attrs.id, el);
    if (attrs.name) elementsByName.set(attrs.name, el);
    return el;
  }

  const submitBtn = makeEl({ type: 'submit', name: 'SubmitButton', value: 'Submit' });
  const printSaveBtn = makeEl({ type: 'button', name: 'PrintSaveButton', value: 'Old Print & Save' });
  const letterEl = hasLetter ? makeEl({ id: 'Letter', name: 'Letter', value: '' }) : null;

  function wrap(list) {
    const arr = list.slice();
    arr.val = function (next) {
      if (arguments.length === 0) return arr[0]?.value;
      for (const item of arr) item.val(next);
      return arr;
    };
    arr.after = function (...nodes) {
      for (const item of arr) item.after(...nodes);
      return arr;
    };
    arr.eq = function (idx) {
      return wrap(arr[idx] ? [arr[idx]] : []);
    };
    arr.append = function (child) {
      return arr;
    };
    return arr;
  }

  const jquery = (selector, attrs) => {
    if (selector === '<input/>') {
      return makeEl(attrs || {});
    }
    if (selector === 'form') {
      const w = wrap([rawForm]);
      w.append = (child) => {
        if (child?.attrs?.id) elementsById.set(child.attrs.id, child);
        return w;
      };
      return w;
    }
    if (selector === "input[name='SubmitButton']") return wrap([submitBtn]);
    if (selector === "input[name='PrintSaveButton']") return wrap([printSaveBtn]);
    if (typeof selector === 'string' && selector.startsWith('#')) {
      const found = elementsById.get(selector.slice(1));
      return wrap(found ? [found] : []);
    }
    return {
      ready(fn) {
        fn();
      },
    };
  };

  const context = {
    jQuery: jquery,
    document: {},
    needToConfirm: true,
    setTimeout() {
      timerSet = true;
    },
    editControlContents: (name) => `<p>edited-${name}</p>`,
  };
  if (hasSaveRtl) {
    context.saveRTL = () => {
      saveRtlCalls++;
      if (letterEl) letterEl.value = '<p>saved-rtl</p>';
    };
  }

  vm.createContext(context);
  vm.runInContext(PRINT_CONTROL_SOURCE, context);

  return {
    context,
    elementsById,
    afterInserted,
    printSaveBtn,
    letterEl,
    submitCount: () => submitCount,
    saveRtlCalls: () => saveRtlCalls,
    timerSet: () => timerSet,
  };
}

test('printControl injects PDF buttons, relabels PrintSaveButton, and resets hidden holders in finally without timers', () => {
  const env = createPrintControlEnv({ hasLetter: true, hasSaveRtl: true });
  assert.equal(env.printSaveBtn.value, 'Submit & Print');
  assert.deepEqual(
    env.afterInserted.map((el) => [el.attrs.name, el.attrs.value]),
    [
      ['pdfButton', 'PDF'],
      ['pdfSaveButton', 'Submit & PDF'],
    ],
  );

  let observedPrint;
  let observedSkipSave;
  const origSubmit = env.context.jQuery('form')[0].submit;
  env.context.jQuery('form')[0].submit = function () {
    observedPrint = env.elementsById.get('printHolder').value;
    observedSkipSave = env.elementsById.get('saveHolder').value;
    origSubmit();
  };

  env.afterInserted[0].click();
  assert.equal(observedPrint, 'true');
  assert.equal(observedSkipSave, 'true');
  assert.equal(env.elementsById.get('printHolder').value, 'false');
  assert.equal(env.elementsById.get('saveHolder').value, 'false');
  assert.equal(env.context.needToConfirm, false);
  assert.equal(env.saveRtlCalls(), 1);
  assert.equal(env.submitCount(), 1);
  assert.equal(env.timerSet(), false);

  env.afterInserted[1].click();
  assert.equal(observedPrint, 'true');
  assert.equal(observedSkipSave, 'false');
  assert.equal(env.elementsById.get('printHolder').value, 'false');
  assert.equal(env.elementsById.get('saveHolder').value, 'false');
});

test('printControl falls back to editControlContents when saveRTL is absent and still resets holders on submit throw', () => {
  const env = createPrintControlEnv({ hasLetter: true, hasSaveRtl: false, throwOnSubmit: true });
  assert.throws(() => env.context.submitPrintButton(true), /synthetic submit error/);
  assert.equal(env.letterEl.value, '<p>edited-edit</p>');
  assert.equal(env.elementsById.get('printHolder').value, 'false');
  assert.equal(env.elementsById.get('saveHolder').value, 'false');
});
