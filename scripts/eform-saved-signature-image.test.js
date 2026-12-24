/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The eForm signature library (signatureControl.jsp) shows a saved signature when an eForm opens and a new
// one after the signature pad saves. This runs the library's own initialize() against a small page
// stand-in: a saved signature value is applied as an image source only, and only when it is a stored-
// signature address of this CARLOS; the image and the form then hold that address in its canonical form.
// Anything else shows no image, says so, and is left in the form as it was.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp'), 'utf8');
const ORIGIN = 'https://emr.example.invalid';
const CONTEXT = '/carlos';
const servlet = contextPath => `${contextPath}/imageRenderingServlet?source=signature_stored&digitalSignatureId=`;
const STORED = servlet(CONTEXT);
/** The note's text in the rendered library; the server writes the translated note here. */
const NOTE = 'FAKE note: the saved signature cannot be shown here.';
const NOT_ADDED = 'FAKE note: the new signature could not be added to this form.';

/** What the server's JavaScript-string encoder makes of text: a backslash, quotes, a slash and anything
 * outside printable ASCII are escaped, so a context path with a quote reaches the page as the same text.
 * The test renders through it so the encoding step is exercised, not bypassed. */
function forJavaScript(text) {
  return text.replace(/[\\'"\/&<>\u0000-\u001f\u007f-￿]/g, ch => {
    if ('\\\'"/'.includes(ch)) return `\\${ch}`;
    const code = ch.charCodeAt(0);
    return code < 256 ? `\\x${code.toString(16).padStart(2, '0')}` : `\\u${code.toString(16).padStart(4, '0')}`;
  });
}

/** The library as the server sends it, with eForm signatures on. */
function render(contextPath) {
  const script = jsp
    .replace(/<%--[\s\S]*?--%>/g, '')
    .replace(/<%@[\s\S]*?%>/g, '')
    .replaceAll('${carlos:forJavaScript(pageContext.request.contextPath)}',
      forJavaScript(contextPath))
    .replace(/<%[\s\S]*?%>/g, '')
    // Only the tags that print nothing: a message without var= would write text into the script.
    .replace(/<fmt:(?:setLocale|setBundle)\b[^>]*\/>/g, '')
    .replace(/<fmt:message\b[^>]*\bvar="[^"]+"[^>]*\/>/g, '')
    .replace(/<c:if\s+test="\$\{(?:not empty requestScope\.bundleLocale|requestScope\.eformSignatureEnabled)\}">/g, '')
    .replace(/<\/c:if>/g, '')
    .replaceAll('${carlos:forJavaScript(signatureNotShownNote)}', NOTE)
    .replaceAll('${carlos:forJavaScript(signatureNotAddedNote)}', NOT_ADDED);
  assert.doesNotMatch(script, /<%|<fmt:|<c:|\$\{/, 'the library carries a server expression this test does not render');
  return script;
}

/** One element of the stand-in page: its value, its attributes and its child nodes. */
function element(tag) {
  return {
    tag, value: '', attrs: {}, children: [], css: {}, markup: [], set width(size) { this.attrs.width = String(size); }, set height(size) { this.attrs.height = String(size); },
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
  vm.runInContext(`${render(contextPath)}\nthis.signatureControl = signatureControl;`, context);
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
  ['a reference under another context path', `/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`],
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

test('a signature saved from the pad is shown and kept as the stored-signature address', () => {
  const { context, nodes } = page('');
  context.signatureControl.initialize({ eform: true });
  context.signatureHandler({ isDirty: false, isSave: true, storedImageUrl: `${STORED}99` });
  shownAndKept(nodes, 99);
  assert.deepEqual(notes(nodes), []);
});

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

  test(`in ${label}, an address under another context, another source or a bad id is still refused`, () => {
    for (const refused of [
      `/other${stored}1`,
      `${contextPath}/x/imageRenderingServlet?source=signature_stored&digitalSignatureId=1`,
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
