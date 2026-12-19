/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const APCACHE_SRC = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/library/eforms/APCache.js'),
  'utf8',
);
const IMAGE_CONTROL_SRC = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/library/eforms/imageControl.js'),
  'utf8',
);
const PRINT_CONTROL_SRC = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/library/eforms/printControl.js'),
  'utf8',
);
const SIGNATURE_CONTROL_JSP = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp'),
  'utf8',
);

function extractSignatureControlJs(contextPath = '/carlos') {
  const start = SIGNATURE_CONTROL_JSP.indexOf('(function (global)');
  const end = SIGNATURE_CONTROL_JSP.lastIndexOf('})(window);') + '})(window);'.length;
  assert.ok(start >= 0 && end > start, 'signatureControl.jsp must contain IIFE body');
  return SIGNATURE_CONTROL_JSP.slice(start, end)
    .replace('${carlos:forJavaScript(pageContext.request.contextPath)}', contextPath)
    .replace('${carlos:forJavaScript(msgSavedSignatureNotShown)}', 'Saved signature cannot be shown')
    .replace('${carlos:forJavaScript(msgNewSignatureNotAdded)}', 'New signature could not be added');
}

function makeFragmentJQuery(inputs) {
  const collection = {
    filter: () => collection,
    find: () => ({ each: () => {} }),
    add: () => collection,
    each(fn) {
      for (const item of inputs) {
        fn.call(item);
      }
    },
  };
  function jq(arg) {
    if (typeof arg === 'string') {
      return collection;
    }
    return {
      attr: (k) => (k === 'name' ? arg.name : undefined),
      val: () => arg.value,
    };
  }
  return jq;
}

test('APCache exposes required methods without clear(), isolates renderer URL, and handles stale/mismatch/failures', () => {
  const ajaxCalls = [];
  const appendedBanners = [];
  const fakeBody = {
    firstChild: null,
    insertBefore(node) {
      appendedBanners.push(node);
    },
  };
  const fakeDocument = {
    body: fakeBody,
    getElementById(id) {
      if (id === 'carlosEformRendererApCacheUrl') {
        return { value: '/carlos/EFormApCacheForPdfGenerationServlet' };
      }
      return null;
    },
    createElement(tag) {
      const el = {
        tagName: tag.toUpperCase(),
        children: [],
        attrs: {},
        style: {},
        textContent: '',
        setAttribute(k, v) { this.attrs[k] = v; },
        appendChild(c) { this.children.push(c); },
        addEventListener() {},
      };
      return el;
    },
  };

  const jq = makeFragmentJQuery([
    { name: 'oscarAPCacheLookupType', value: 'patient_name' },
    { name: 'patient_name', value: 'Line1\nLine2' },
    { name: 'oscarAPCacheLookupFailures', value: 'missing_key<script>' },
  ]);
  jq.ajax = (opts) => { ajaxCalls.push(opts); };

  const ctx = {
    window: { location: { search: '?fid=12&demographic_no=99' } },
    document: fakeDocument,
    jQuery: jq,
  };
  vm.createContext(ctx);
  vm.runInContext(APCACHE_SRC, ctx);

  const cache = ctx.createCache({ cacheResponseErrorHandler: () => {} });
  assert.equal('clear' in cache, false, 'APCache must not invent a clear() method');

  let receivedType = null;
  cache.lookup('patient_name', undefined, {
    isCurrent: () => true,
    onResponse: (t) => { receivedType = t; },
  });

  assert.equal(ajaxCalls.length, 1);
  assert.equal(ajaxCalls[0].url, '/carlos/EFormApCacheForPdfGenerationServlet');
  assert.equal(ajaxCalls[0].data, 'oscarAPCacheLookupType=patient_name&key=patient_name');
  assert.equal('timeout' in ajaxCalls[0], false, 'unspecified timeout must not override ajaxSettings.timeout');

  ajaxCalls[0].success('<inputs/>');
  assert.equal(receivedType, 'patient_name');
  assert.equal(cache.get('patient_name'), 'Line1<br>Line2');
  assert.equal(cache.contains('oscarAPCacheLookupFailures'), false);
  assert.equal(appendedBanners.length, 1);
  assert.equal(appendedBanners[0].id, 'carlos-apcache-lookup-failure');
  assert.equal(appendedBanners[0].attrs.role, 'alert');
  assert.match(appendedBanners[0].children[0].textContent, /missing_key<script>/);

  // Stale response suppresses cache mutation
  let staleCalled = false;
  cache.lookup('other_key', 2500, {
    isCurrent: () => false,
    onStale: () => { staleCalled = true; },
  });
  assert.equal(ajaxCalls[1].timeout, 2500);
  ajaxCalls[1].success('<inputs/>');
  assert.equal(staleCalled, true);
  assert.equal(cache.contains('patient_name'), false);

  // Mismatched lookupType routes to onError before mutating cache
  let parseErrStatus = null;
  cache.lookup('expected_key', undefined, {
    onResponse: () => { assert.fail('onResponse must not fire on mismatch'); },
    onError: (_xhr, status) => { parseErrStatus = status; },
  });
  ajaxCalls[2].success('<inputs/>');
  assert.equal(parseErrStatus, 'parsererror');
  assert.equal(cache.contains('patient_name'), false);
});

test('signatureControl validates same-origin stored URLs and rejects foreign contexts and malformed escapes', () => {
  const js = extractSignatureControlJs('/carlos');
  const ctx = {
    window: {
      location: { origin: 'https://emr.example', href: 'https://emr.example/carlos/eform/efmshowform_data?fdid=1' },
    },
    URL,
    Date: { now: () => 1234567890 },
  };
  vm.createContext(ctx);
  vm.runInContext(js, ctx);

  assert.equal(
    ctx.window.storedSignatureUrl('/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42'),
    '/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42&r=1234567890',
  );
  assert.equal(
    ctx.window.storedSignatureUrl('/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42&amp;r=9'),
    '/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42&r=1234567890',
  );
  // Reject foreign context, cross-origin, hash, non-positive id, and mixed/malformed escapes
  assert.equal(ctx.window.storedSignatureUrl('/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=42'), null);
  assert.equal(ctx.window.storedSignatureUrl('https://evil.example/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42'), null);
  assert.equal(ctx.window.storedSignatureUrl('/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=0'), null);
  assert.equal(ctx.window.storedSignatureUrl('/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42#frag'), null);
  assert.equal(ctx.window.storedSignatureUrl('/carlos/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42&extra=1'), null);
});

test('imageControl converts and restores literal and percent-encoded image markers without leaking globals', () => {
  const nodes = [
    { attrs: { src: '${oscar_image_path}logo.png' } },
    { attrs: { src: '$%7Boscar_image_path%7Dstamp.png' } },
    { attrs: { src: 'https://keep.example/a.png' } },
  ];
  function wrapNode(n) {
    return {
      attr(k, v) {
        if (v === undefined) return n.attrs[k];
        n.attrs[k] = v;
        return this;
      },
      removeAttr(k) { delete n.attrs[k]; return this; },
    };
  }
  const fn = {};
  function fakeJQuery(arg) {
    if (arg && arg.attrs) return wrapNode(arg);
    const list = arg === '<div></div>' ? nodes : nodes;
    const obj = {
      html: () => obj,
      find: () => obj,
      each(cb) { list.forEach((n) => cb.call(n)); return obj; },
    };
    return Object.assign(obj, fn);
  }
  fakeJQuery.fn = fn;

  const ctx = { jQuery: fakeJQuery, cfg_isrc: '../eform/displayImage?imagefile=' };
  vm.createContext(ctx);
  vm.runInContext(IMAGE_CONTROL_SRC, ctx);

  const wrapped = fakeJQuery(null);
  wrapped.convertImageNodes();
  assert.equal(nodes[0].attrs.src, '../eform/displayImage?imagefile=logo.png');
  assert.equal(nodes[0].attrs.template, '${oscar_image_path}logo.png');
  assert.equal(nodes[1].attrs.src, '../eform/displayImage?imagefile=stamp.png');
  assert.equal(nodes[1].attrs.template, '$%7Boscar_image_path%7Dstamp.png');
  assert.equal(nodes[2].attrs.src, 'https://keep.example/a.png');
  assert.equal(nodes[2].attrs.template, undefined);
});

test('printControl sets print/skipSave, calls saveRTL, submits form, and resets flags in finally even when saveRTL throws', () => {
  const holders = {};
  let submitted = 0;
  let saveRtlCalls = 0;
  let throwInSaveRtl = false;

  const formObj = {
    submit() { submitted++; },
    append(html) {
      if (html.includes('printHolder')) holders.printHolder = { value: 'true' };
      if (html.includes('saveHolder')) holders.saveHolder = { value: 'true' };
    },
  };

  function fakeJQuery(selector) {
    if (selector === 'form') {
      return { length: 1, 0: formObj, first: () => formObj };
    }
    if (selector === '#printHolder') {
      return {
        length: holders.printHolder ? 1 : 0,
        val(v) { if (v !== undefined) holders.printHolder.value = v; return holders.printHolder.value; },
      };
    }
    if (selector === '#saveHolder') {
      return {
        length: holders.saveHolder ? 1 : 0,
        val(v) { if (v !== undefined) holders.saveHolder.value = v; return holders.saveHolder.value; },
      };
    }
    if (selector === '#Letter') {
      return { length: 1, val() {} };
    }
    return { length: 0, ready() {} };
  }

  const ctx = {
    window: { needToConfirm: true },
    document: {},
    needToConfirm: true,
    jQuery: fakeJQuery,
    saveRTL() {
      saveRtlCalls++;
      if (throwInSaveRtl) throw new Error('blocked save');
    },
  };
  vm.createContext(ctx);
  vm.runInContext(PRINT_CONTROL_SRC, ctx);

  ctx.submitPrintButton(false);
  assert.equal(submitted, 1);
  assert.equal(saveRtlCalls, 1);
  assert.equal(ctx.needToConfirm, false);
  assert.equal(holders.printHolder.value, 'false');
  assert.equal(holders.saveHolder.value, 'false');

  throwInSaveRtl = true;
  assert.throws(() => ctx.submitPrintButton(true), /blocked save/);
  assert.equal(holders.printHolder.value, 'false');
  assert.equal(holders.saveHolder.value, 'false');
});
