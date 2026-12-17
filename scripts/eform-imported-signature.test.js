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
  return { window, display, field };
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

test('the PDF renderer requires the mapped image before considering an incomplete-output approval', () => {
  const java = fs.readFileSync(path.join(__dirname,
    '../src/main/java/io/github/carlos_emr/carlos/eform/util/EFormBrowserPdfService.java'), 'utf8');
  // Exercise the actual check run by WebDriver after the images settle.
  const lines = java.split('\n');
  const start = lines.findIndex(line => line.includes('const signatureImage = document.querySelector'));
  const end = lines.findIndex(line => line.includes('if (signatureImage && signatureImage.complete'));
  assert.ok(start > 0 && end > start);
  const script = lines.slice(start, end).filter(line => line.trim().startsWith('+'))
    .map(line => JSON.parse(line.slice(line.indexOf('"')))).join('');
  const location = new URL('https://clinic.example/carlos/render');
  const src = '/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42';
  const loaded = { complete: true, naturalWidth: 200, currentSrc: new URL(src, location).href };
  function check(image, marker = { dataset: { src } }) {
    const document = {
      querySelector: selector => selector === '#signatureDisplay img' ? image : null,
      getElementById: id => id === 'carlos-required-pad' ? marker : null,
    };
    vm.runInNewContext(script, { document, URL, location });
  }
  check(loaded);
  check(null, null); // Unsigned form.
  for (const image of [null, { ...loaded, complete: false }, { ...loaded, naturalWidth: 0 },
    { ...loaded, currentSrc: loaded.currentSrc + '1' }]) {
    assert.throws(() => check(image), /Required imported eForm signature unavailable/);
  }
});
