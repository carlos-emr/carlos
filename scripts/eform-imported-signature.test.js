/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

// Execute the installed control's JavaScript with just the DOM touched by a saved eForm.
function openPad(value, signatureContext = '/carlos') {
  const jsp = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp'), 'utf8');
  const display = { replaceChildren(image) { this.image = image; } };
  const field = { val(next) { if (next !== undefined) value = next; return value; } };
  const window = { location: new URL('https://clinic.example' + signatureContext + '/eform/efmshowform_data') };
  const context = {
    window, URL, URLSearchParams, signatureContext,
    document: {
      createElement: () => ({}),
      querySelector: selector => selector === '#signatureDisplay' ? display : null,
    },
    jQuery: selector => selector === '#signatureValue' ? field : { length: 1 },
  };
  vm.runInNewContext(jsp.slice(jsp.indexOf('function signatureUrl('), jsp.lastIndexOf('<%')), context);
  context.signatureControl.initialize({ eform: true, demographicNo: '1', width: 200, height: 60 });
  return { window, display, field, context };
}

test('an imported OSCAR pad displays the local original and keeps the saved reference until re-signing', () => {
  const original = '/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=42&r=501';
  const { window, display, field } = openPad(original);
  assert.match(display.image.src, /^\/carlos\/imageRenderingServlet\?source=signature_stored&digitalSignatureId=42&r=\d+$/);
  assert.equal(field.val(), original);
  window.signatureHandler({ isSave: true, storedImageUrl: '/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=56' });
  assert.match(display.image.src, /digitalSignatureId=56&/);
  assert.equal(field.val(), display.image.src);
});

test('a custom OSCAR context resolves even when CARLOS is deployed at the root', () => {
  const { display } = openPad('/oscar_19/imageRenderingServlet?digitalSignatureId=7', '');
  assert.match(display.image.src, /^\/imageRenderingServlet\?source=signature_stored&digitalSignatureId=7&/);
});

test('HTML-escaped separators and a root deployment map to the same local pad', () => {
  for (const prefix of ['', '/oscar']) {
    const original = prefix + '/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42&amp;r=501';
    const { display, field } = openPad(original);
    assert.match(display.image.src, /^\/carlos\/imageRenderingServlet\?source=signature_stored&digitalSignatureId=42&r=\d+$/);
    assert.equal(field.val(), original);
  }
});

test('the image URL keeps a padded positive id exactly as referenced', () => {
  const { display } = openPad('/oscar/imageRenderingServlet?digitalSignatureId=0007');
  assert.match(display.image.src, /digitalSignatureId=0007&/);
});

test('decoding a single encoded id preserves the stored reference', () => {
  const original = '/carlos/imageRenderingServlet?digitalSignature%49d=%34%32';
  const { display, field } = openPad(original);
  assert.match(display.image.src, /digitalSignatureId=42&/);
  assert.equal(field.val(), original);
});

test('opening an unresolved pad neither shows a different mark nor clears the saved reference', () => {
  for (const value of [
    'https://example.invalid/oscar/imageRenderingServlet?digitalSignatureId=7',
    '//oscar/imageRenderingServlet?digitalSignatureId=7',
    '/one/two/imageRenderingServlet?digitalSignatureId=7',
    '/../imageRenderingServlet?digitalSignatureId=7',
    '/oscar/imageRenderingServlet?digitalSignatureId=7&digitalSignatureId=8',
    '/oscar/imageRenderingServlet?digitalSignatureId=7&amp;digitalSignatureId=8',
    '/oscar/imageRenderingServlet?digitalSignatureId=7&digitalSignature%49d=8',
    '/oscar/imageRenderingServlet?digitalSignatureId=%3',
    '/oscar/imageRenderingServlet?digitalSignatureId=2147483648',
    '/oscar/imageRenderingServlet?digitalSignatureId=000',
    '/oscar/imageRenderingServlet?digitalSignatureId=0',
    '/oscar/imageRenderingServlet?digitalSignatureId=7#fragment',
    '/oscar/imageRenderingServlet?source=signature_preview&signatureRequestId=123',
  ]) {
    const { display, field } = openPad(value);
    assert.equal(display.image, undefined, value);
    assert.equal(field.val(), value);
  }
});

test('a letter displays the local image and only restores an unchanged signature on save', () => {
  const { context } = openPad('');
  const control = fs.readFileSync(path.join(__dirname, '../src/main/webapp/library/eforms/imageControl.js'), 'utf8');
  const original = '/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=42&r=304';
  const attrs = { src: original };
  const img = {
    attr(key, next) { if (next === undefined) return attrs[key]; attrs[key] = next; },
    setAttribute(key, value) { attrs[key] = value; },
    removeAttr(key) { delete attrs[key]; },
  };
  const images = { each(callback) { callback.call(img); } };
  const node = { append() { return this; }, find() { return images; }, html() { return attrs.src; } };
  const $ = element => element === img ? img : node;
  $.fn = images;
  context.jQuery = $;
  context.document.implementation = { createHTMLDocument() { return {}; } };
  vm.runInNewContext(control, context);
  const local = '/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42';
  assert.equal(images.convertImagePaths(original), local);
  assert.equal(images.restoreImagePaths(local), original);
  assert.deepEqual(attrs, { src: original });
  attrs.src = '/oscar_19/imageRenderingServlet?r=3&amp;digitalSignature%49d=%34%32&source=signature_stored';
  const encoded = attrs.src;
  assert.equal(images.convertImagePaths(encoded), local);
  assert.equal(images.restoreImagePaths(local), encoded);
  // Retain existing escapes exactly once while encoding other query characters.
  attrs.src = original + '&ref=ab|cd%2Fef%252F';
  assert.equal(images.convertImagePaths(attrs.src), local);
  assert.equal(images.restoreImagePaths(local), original + '&ref=ab%7Ccd%2Fef%252F');
  attrs.src = original;
  images.convertImagePaths(original);
  attrs.src = 'replacement.png';
  assert.equal(images.restoreImagePaths(attrs.src), 'replacement.png');
  assert.deepEqual(attrs, { src: 'replacement.png' });
  attrs.src = 'https://example.invalid' + original;
  assert.equal(images.convertImagePaths(attrs.src), 'https://example.invalid' + original);
});

// Run the exact function passed to Chromium in a context separate from form scripts.
const renderer = fs.readFileSync(path.join(__dirname,
  '../src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfService.java'), 'utf8');
const verify = /CHECK_REQUIRED_SIGNATURES_JS = """([\s\S]*?)""";/.exec(renderer)[1];
const location = new URL('https://clinic.example/carlos/render');
const src = '/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42';
const loaded = {
  complete: true, naturalWidth: 200, currentSrc: new URL(src, location).href,
  checkVisibility: options => options.opacityProperty && options.visibilityProperty,
  getBoundingClientRect: () => ({ width: 200, height: 60, left: 36, top: 80, right: 236, bottom: 140 }),
  intersectionRect: { width: 200, height: 60 },
};

function check(images, required = [src]) {
  const nodes = [];
  class IntersectionObserver {
    constructor(callback, options) {
      this.callback = callback;
      assert.equal(options.rootMargin, '0px 900px 3100px 0px');
      queueMicrotask(() => this.callback(nodes));
    }
    observe(image) { nodes.push(image); }
    disconnect() {}
  }
  const document = {
    documentElement: { scrollWidth: 900, scrollHeight: 3100 },
    querySelector: selector => images[Number(/signature="(\d+)"/.exec(selector)[1])],
  };
  return vm.runInNewContext('(' + verify + ')(required)', {
    document, URL, location, required, IntersectionObserver, setTimeout, clearTimeout,
    getComputedStyle: el => ({ filter: 'none', maskImage: 'none', display: 'block', ...el.style }),
    window: { scrollX: 0, scrollY: 0 },
  });
}

test('print layout requires each expected signature even if a form removes the entire pad', async () => {
  assert.equal(await check([loaded]), true);
  const second = { ...loaded, currentSrc: loaded.currentSrc + '1' };
  assert.equal(await check([loaded, second], [src, src + '1']), true);
  assert.equal(await check([loaded, loaded], [src, src + '1']), false);
  assert.equal(await check([loaded], [src, src + '1']), false);
  for (const image of [null, { ...loaded, complete: false }, { ...loaded, naturalWidth: 0 },
    { ...loaded, currentSrc: loaded.currentSrc + '1' }, { ...loaded, checkVisibility: () => false },
    { ...loaded, getBoundingClientRect: () => ({ width: 0, height: 0, right: 0, bottom: 0 }) }]) {
    assert.equal(await check([image]), false);
  }
});

test('print clipping uses the browser intersection for all signatures across the full document', async () => {
  for (const intersectionRect of [{ width: 0, height: 60 }, { width: 200, height: 0 }]) {
    assert.equal(await check([loaded, { ...loaded, intersectionRect }], [src, src]), false);
  }
});

test('a screen-only letter image requires a printable copy of the same signature', async () => {
  const screen = { ...loaded, closest: selector => selector === '.DoNotPrint', checkVisibility: () => false };
  assert.equal(await check([screen, loaded], [src, src]), true);
  assert.equal(await check([screen]), false);
  assert.equal(await check([screen, screen], [src, src]), false);
  assert.equal(await check([screen, loaded], [src + '1', src]), false);
});

test('an opacity filter on the image or its parent cannot erase a required signature', async () => {
  const hidden = { style: { filter: 'opacity(0)' } };
  assert.equal(await check([{ ...loaded, ...hidden }]), false);
  assert.equal(await check([{ ...loaded, parentElement: hidden }]), false);
  const styled = filter => ({ ...loaded, parentElement: { style: { filter } } });
  assert.equal(await check([styled('grayscale(0.1) opacity(0)')]), false);
  assert.equal(await check([styled('grayscale(0.1)')]), true);
  assert.equal(await check([styled('opacity(0.5)')]), true);
});

test('a hidden duplicate can use a padded ID but its print copy must load the exact expected URL', async () => {
  const padded = src.replace('=42', '=0042');
  const screen = { ...loaded, closest: () => true, checkVisibility: () => false };
  assert.equal(await check([screen, loaded], [padded, src]), true);
  assert.equal(await check([screen, loaded], [src, padded]), false);
  const printed = { ...loaded, currentSrc: new URL(padded, location).href };
  assert.equal(await check([screen, printed], [src, padded]), true);
  assert.equal(await check([screen, printed], [src + '1', padded]), false);
});

test('an SVG filter or CSS mask cannot silently remove the printed mark', async () => {
  for (const style of [
    { filter: 'url("#erase")' },
    { filter: 'grayscale(0.1) url("https://clinic.example/carlos/render#erase")' },
    { maskImage: 'linear-gradient(transparent, transparent)' },
  ]) {
    assert.equal(await check([{ ...loaded, style }]), false);
    assert.equal(await check([{ ...loaded, parentElement: { style } }]), false);
  }
});

test('a print stylesheet can hide a duplicate only if the same mark prints elsewhere', async () => {
  const hidden = { ...loaded, checkVisibility: () => false };
  assert.equal(await check([hidden, loaded], [src, src]), true);
  assert.equal(await check([hidden, loaded], [src + '1', src]), false);
  assert.equal(await check([hidden]), false);
});
