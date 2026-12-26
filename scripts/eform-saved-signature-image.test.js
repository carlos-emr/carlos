/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The eForm signature library (signatureControl.jsp) shows a saved signature when an eForm opens and a new
// one after the signature pad saves. This runs the library's own initialize() against a small page
// stand-in: a saved signature value is applied as an image source only, and only when it is a stored-
// signature address of this CARLOS; the image and the form then hold that address in its canonical form.
// Anything else shows no image, says so, and is left in the form as it was. An image that the server does
// not deliver is replaced by the same note.
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const vm = require('node:vm');
const { renderSignatureControl } = require('./lib/signature-control-library');

const ORIGIN = 'https://emr.example.invalid';
const CONTEXT = '/carlos';
const servlet = contextPath => `${contextPath}/imageRenderingServlet?source=signature_stored&digitalSignatureId=`;
const STORED = servlet(CONTEXT);
/** The note's text in the rendered library; the server writes the translated note here. */
const NOTE = 'FAKE note: the saved signature cannot be shown here.';
const NOT_ADDED = 'FAKE note: the new signature could not be added to this form.';

/** One element of the stand-in page: its value, its attributes and its child nodes. */
function element(tag) {
  return {
    tag, value: '', attrs: {}, children: [], css: {}, style: {}, markup: [], set width(size) { this.attrs.width = String(size); }, set height(size) { this.attrs.height = String(size); },
    setAttribute(name, value) { this.attrs[name] = String(value); },
    appendChild(child) { this.children.push(child); },
    replaceChildren(...children) { this.children = children; },
    querySelector(selector) {
      if (selector.startsWith('.')) {
        const cls = selector.slice(1);
        return this.children.find(child => child.className === cls) || null;
      }
      return null;
    },
  };
}

/** A page with the eForm's signature elements, and the calls the library makes on it. */
function page(savedValue, contextPath = CONTEXT) {
  const nodes = {
    '#signatureDisplay': element('div'),
    '#signatureInput': element('div'),
    '#signatureValue': Object.assign(element('input'), { value: savedValue }),
    '.DoNotPrint': element('div'),
  };
  const jQuery = selector => {
    const node = nodes[selector];
    const api = {
      length: node ? 1 : 0,
      get(index) { return index === 0 ? node : undefined; },
      first() { return api; },
      val(value) {
        if (value === undefined) return node ? node.value : undefined;
        if (node) node.value = value;
        return api;
      },
      html(markup) { if (node) node.markup.push(String(markup)); return api; },
      css(name, value) { if (node) node.css[name] = value; return api; },
      append(child) { if (node) node.children.push(child); return api; },
      attr(name, value) { if (node) node.attrs[name] = String(value); return api; },
    };
    return api;
  };
  const document = {
    querySelector: selector => nodes[selector] || null,
    createElement: element,
    createTextNode: text => ({ tag: '#text', textContent: text }),
  };
  const location = { href: `${ORIGIN}${contextPath}/eform/efmshowform_data?fdid=1`, origin: ORIGIN };
  const context = vm.createContext({ jQuery, document, location, alert() {}, URL, URLSearchParams });
  context.$ = jQuery;
  context.window = context;
  vm.runInContext(`${renderSignatureControl(contextPath, { notShown: NOTE, notAdded: NOT_ADDED })}\nthis.signatureControl = signatureControl;`, context);
  return { context, nodes };
}

/** The images now in the signature display, as address, text and size attributes. */
function images(nodes) {
  return nodes['#signatureDisplay'].children.filter(child => child.tag === 'img')
    .map(child => ({ src: child.src, alt: child.alt, ...child.attrs }));
}

/** The notes now in the signature display, as text. */
function notes(nodes) {
  return nodes['#signatureDisplay'].children.filter(child => child.tag === 'span').map(child => child.textContent);
}

/** What the browser tells the image when the server refuses or does not find it. */
function failToLoad(image) {
  assert.equal(typeof image.onerror, 'function', 'the image has no error handler');
  image.onerror({ type: 'error', target: image });
}

/** The one image shown, asserted to be the canonical address of that signature and the form's value too. */
function shownAndKept(nodes, id, contextPath = CONTEXT) {
  const [image, ...more] = images(nodes);
  assert.ok(image, 'no image shown');
  assert.deepEqual(more, []);
  assert.ok(image.src.startsWith(`${servlet(contextPath)}${id}&r=`), image.src);
  assert.match(image.src.slice(`${servlet(contextPath)}${id}&r=`.length), /^\d+$/);
  assert.equal(image.alt, 'signature');
  assert.equal(nodes['#signatureValue'].value, image.src);
  assert.deepEqual(nodes['#signatureDisplay'].markup, []);
  return image;
}

test('a saved stored-signature address is shown as the image source', () => {
  const { context, nodes } = page(`${STORED}42&r=17`);
  context.signatureControl.initialize({ eform: true });
  shownAndKept(nodes, 42);
  assert.deepEqual(notes(nodes), []);
});

test('a saved stored-signature address without the refresh number is shown too', () => {
  const { context, nodes } = page(`${STORED}7`);
  context.signatureControl.initialize({ eform: true });
  shownAndKept(nodes, 7);
});

test('a saved signature value is applied as an image source only, never as markup', () => {
  const { context, nodes } = page(`${STORED}42' data-extra='1`);
  context.signatureControl.initialize({ eform: true });
  assert.deepEqual(images(nodes), []);
  assert.deepEqual(nodes['#signatureDisplay'].markup, []);
});

for (const [label, saved] of [
  ['another site', `https://example.invalid/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
  ['a protocol-relative address', `//example.invalid/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
  ['a scripted address', 'javascript:void(0)'],
  ['another image source', `${CONTEXT}/imageRenderingServlet?source=signature_preview&digitalSignatureId=1`],
  ['a signature id that is not a number', `${STORED}1a`],
  ['a repeated signature id', `${STORED}1&digitalSignatureId=2`],
  ['a fragment', `${STORED}1#top`],
  ['plain text', 'FAKE signature text'],
  ['a reference more than one path level away', `/clinic/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
  ['another image source under another application path', `/oscar/imageRenderingServlet?source=signature_preview&digitalSignatureId=1`],
  ['another page under another application path', `/oscar/otherServlet?source=signature_stored&digitalSignatureId=1`],
  ['an escaped id after a plain separator mix', `${CONTEXT}/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=1&r=2`],
  ['an escaped address with markup after the id', `${CONTEXT}/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=1' data-extra='1`],
  ['a doubly escaped address', `${CONTEXT}/imageRenderingServlet?source=signature_stored&amp;amp;digitalSignatureId=1`],
  ['an escape in place of the query mark', `${CONTEXT}/imageRenderingServlet?amp;source=signature_stored&amp;digitalSignatureId=1`],
  ['an escaped address with an escaped extra parameter', `${CONTEXT}/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=1&amp;r=2&amp;next=3`],
  ['an escaped address from another site', `https://example.invalid/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=1`],
]) {
  test(`a saved value that is ${label} shows no image, only the note`, () => {
    const { context, nodes } = page(saved);
    context.signatureControl.initialize({ eform: true });
    assert.deepEqual(images(nodes), []);
    assert.deepEqual(notes(nodes), [NOTE]);
    assert.deepEqual(nodes['#signatureDisplay'].markup, []);
    // The form keeps the value it was saved with: an imported reference survives a re-save.
    assert.equal(nodes['#signatureValue'].value, saved);
  });
}

for (const [label, saved] of [
  ['an extra parameter', `${STORED}1&r=2&next=3`],
  ['a dot segment in the path', `/carlos/../imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
  ['a single-dot segment in the path', `/carlos/./imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
  ['no context path', `/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
  ['an escaped refresh separator', `${CONTEXT}/imageRenderingServlet?source=signature_stored&digitalSignatureId=1&amp;r=2`],
]) {
  test(`a saved address with ${label} is shown and kept at its canonical address`, () => {
    const { context, nodes } = page(saved);
    context.signatureControl.initialize({ eform: true });
    shownAndKept(nodes, 1);
    assert.deepEqual(notes(nodes), []);
  });
}

// A form signed in OSCAR 19, or before the clinic changed its application path, keeps the path it was
// signed under. The signature id is what counts: this server's own address for it is shown and kept.
for (const [label, saved] of [
  ['/oscar', `${servlet('/oscar')}42&r=17`],
  ['/oscar_19, without the refresh number', `${servlet('/oscar_19')}42`],
  ['/oscar, in the older escaped form', `/oscar/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42&amp;r=17`],
  ['/clinic+east', `${servlet('/clinic+east')}42`],
]) {
  for (const contextPath of [CONTEXT, '']) {
    test(`a signature saved under ${label} is shown at the address of ${contextPath || 'a root deployment'}`, () => {
      const { context, nodes } = page(saved, contextPath);
      context.signatureControl.initialize({ eform: true });
      shownAndKept(nodes, 42, contextPath);
      assert.deepEqual(notes(nodes), []);
    });
  }
}

// The address of a signature that was not imported, or that belongs to another patient, looks like any
// other. Only the server's answer to the image request tells, and a broken picture says nothing to staff.
for (const [label, saved] of [
  ['under another application path', `${servlet('/oscar')}42&r=17`],
  ['of this server', `${STORED}42&r=17`],
]) {
  test(`a saved signature ${label} whose image is refused shows the note in place of the image`, () => {
    const { context, nodes } = page(saved);
    context.signatureControl.initialize({ eform: true, width: 200, height: 60 });
    const image = shownAndKept(nodes, 42);
    failToLoad(nodes['#signatureDisplay'].children[0]);
    assert.deepEqual(images(nodes), []);
    assert.deepEqual(notes(nodes), [NOTE]);
    // The form still names the signature, so saving it again loses nothing.
    assert.equal(nodes['#signatureValue'].value, image.src);
  });
}

test('a refused image that answers late does not remove the new signature', () => {
  const { context, nodes } = page(`${servlet('/oscar')}42`);
  context.signatureControl.initialize({ eform: true });
  const [earlier] = nodes['#signatureDisplay'].children;
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `${STORED}99` });
  failToLoad(earlier);
  shownAndKept(nodes, 99);
  assert.deepEqual(notes(nodes), []);
});

test('an empty saved value shows nothing, not even the note', () => {
  const { context, nodes } = page('');
  context.signatureControl.initialize({ eform: true });
  assert.deepEqual(images(nodes), []);
  assert.deepEqual(notes(nodes), []);
  assert.deepEqual(nodes['#signatureDisplay'].markup, []);
});

for (const [label, saved, id] of [
  ['with its refresh number', `${CONTEXT}/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42&amp;r=17`, 42],
  ['without the refresh number', `${CONTEXT}/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=7`, 7],
]) {
  test(`an older HTML-escaped stored-signature address ${label} is shown at its plain address`, () => {
    const { context, nodes } = page(saved);
    context.signatureControl.initialize({ eform: true });
    shownAndKept(nodes, id);
    assert.deepEqual(notes(nodes), []);
  });
}

test('pixel and percentage sizes are set on the image; other values are left out', () => {
  const saved = `${STORED}42`;
  for (const [options, expected] of [
    [{ width: 200, height: '60' }, { width: '200', height: '60' }],
    [{ width: '50%' }, { width: '50%' }],
    [{ width: "200' data-extra='1", height: '60px' }, {}],
    [{ width: 0, height: 5000 }, {}],
  ]) {
    const { context, nodes } = page(saved);
    context.signatureControl.initialize({ eform: true, ...options });
    const { src, alt, ...sizes } = shownAndKept(nodes, 42);
    assert.deepEqual(sizes, expected);
  }
});

// The same file drives EFormRenderPdfHtmlPipelineUnitTest, so the PDF places a signature where the screen does.
for (const { name, options, position, size } of require('./fixtures/eform/signature-position-cases.json').placed) {
  test(`the place and size of a signature are read from its options: ${name}`, () => {
    const { context, nodes } = page(`${STORED}42`);
    vm.runInContext(`signatureControl.initialize({eform: true, ${options}});`, context);
    const { src, alt, ...sizes } = shownAndKept(nodes, 42);
    assert.deepEqual(sizes, Object.fromEntries(Object.entries(size).map(([side, value]) => [side, value.replace('px', '')])));
    assert.deepEqual({ ...nodes['#signatureDisplay'].style },
      Object.keys(position).length ? { position: 'absolute', ...position } : {});
  });
}

test('a signature saved from the pad is shown and kept as the stored-signature address', () => {
  const { context, nodes } = page('');
  context.signatureControl.initialize({ eform: true });
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `${STORED}99` });
  shownAndKept(nodes, 99);
  assert.deepEqual(notes(nodes), []);
});

test('a form with its own signature handler is told of every pad event and keeps the signature itself', () => {
  const { context, nodes } = page(`${STORED}5`);
  const told = [];
  context.signatureControl.initialize({ eform: true, signatureHandler: event => told.push(event) });
  const earlier = shownAndKept(nodes, 5);
  context.signatureHandler({ isDirty: true, isSave: false });
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `${STORED}99` });
  assert.deepEqual(told.map(event => [event.isDirty, event.isSave]), [[true, false], [false, true]]);
  assert.ok(told[1].storedImageUrl.startsWith(`${STORED}99&r=`), told[1].storedImageUrl);
  assert.deepEqual(images(nodes), [earlier]);
  assert.equal(nodes['#signatureValue'].value, earlier.src);
  // An address that is no stored signature of this server is not handed on as a saved one.
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `https://example.invalid${STORED}99` });
  assert.equal(told.length, 2);
  assert.deepEqual(notes(nodes), [NOT_ADDED]);
});

for (const [mode, options] of [
  ['an eForm', { eform: true }],
  ['an eForm with its own handler', { eform: true, signatureHandler() {} }],
  ['another page', { sigHTML: `${CONTEXT}/signature_pad/tabletSignature?saveToDB=true`, demographicNo: '42' }],
]) {
  test(`${mode} reads the dirty and saved flags as values on the library and on the returned object`, () => {
    const { context } = page('');
    const control = context.signatureControl.initialize(options);
    const flags = () => [context.signatureControl, control].map(object => [object.isSignatureDirty, object.isSignatureSaved]);
    assert.deepEqual(flags(), [[false, false], [false, false]]);
    context.signatureHandler({ isDirty: true, isSave: false });
    assert.deepEqual(flags(), [[true, false], [true, false]]);
    context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `${STORED}99` });
    assert.deepEqual(flags(), [[false, true], [false, true]]);
    context.signatureHandler({ isDirty: true, isSave: false });
    assert.deepEqual(flags(), [[true, false], [true, false]]);
  });
}

test('a pad save the check refuses keeps the earlier signature and says the new one was not added', () => {
  const { context, nodes } = page(`${STORED}5`);
  context.signatureControl.initialize({ eform: true });
  const earlier = shownAndKept(nodes, 5);
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `/car los/imageRenderingServlet?source=signature_stored&digitalSignatureId=99` });
  assert.deepEqual(images(nodes), [earlier]);
  assert.deepEqual(notes(nodes), [NOT_ADDED]);
  assert.equal(nodes['#signatureValue'].value, earlier.src);
});

test('a refused pad save on an unsigned form adds nothing and says so', () => {
  const { context, nodes } = page('');
  context.signatureControl.initialize({ eform: true });
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `/car los/imageRenderingServlet?source=signature_stored&digitalSignatureId=99` });
  assert.deepEqual(images(nodes), []);
  assert.deepEqual(notes(nodes), [NOT_ADDED]);
  assert.equal(nodes['#signatureValue'].value, '');
});

// The address check uses the deployed context path as the server reports it (percent-encoded where a
// URL needs it), so a valid context that holds a character outside letters and digits shows its
// signature, keeps a replacement, and reads the older escaped form.
for (const contextPath of ['', '/clinic+east', '/a%20b', '/c@l!n(i)c;x=y', '/clinic.east~1', '/clinic/east', '/(a)[b]', "/it's", '/caf%C3%A9']) {
  const label = contextPath === '' ? 'the root context' : `the context ${contextPath}`;
  const stored = servlet(contextPath);

  test(`in ${label}, reopening an eForm shows its saved signature`, () => {
    const { context, nodes } = page(`${stored}42&r=17`, contextPath);
    context.signatureControl.initialize({ eform: true });
    shownAndKept(nodes, 42, contextPath);
    assert.deepEqual(notes(nodes), []);
  });

  test(`in ${label}, the older escaped address is shown at its plain address`, () => {
    const { context, nodes } = page(`${contextPath}/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42&amp;r=17`, contextPath);
    context.signatureControl.initialize({ eform: true });
    shownAndKept(nodes, 42, contextPath);
  });

  test(`in ${label}, replacing the signature shows the new one and replaces the form's value`, () => {
    const { context, nodes } = page(`${stored}5`, contextPath);
    context.signatureControl.initialize({ eform: true });
    context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `${stored}99` });
    shownAndKept(nodes, 99, contextPath);
    assert.deepEqual(notes(nodes), []);
  });

  test(`in ${label}, an address several levels away, another source or a bad id is still refused`, () => {
    for (const refused of [
      // One level away from a deployment at the root is another application path, which is accepted.
      `/other${contextPath || '/path'}/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`,
      `${contextPath || '/path'}/x/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`,
      `${contextPath}/imageRenderingServlet?source=signature_preview&digitalSignatureId=1`,
      `${stored}1a`,
      `https://example.invalid${stored}1`,
    ]) {
      const { context, nodes } = page(refused, contextPath);
      context.signatureControl.initialize({ eform: true });
      assert.deepEqual(images(nodes), [], refused);
      assert.deepEqual(notes(nodes), [NOTE], refused);
    }
  });
}
