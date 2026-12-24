/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// The document previews of the Inbox and of the incoming-document queue, for a provider whose
// "Display Document As" preference is PDF. Every page's baseline Content-Security-Policy carries
// object-src 'none' (#6903), which refuses an <object>, <embed> or <applet> without telling the
// user: the preview was blank. Both previews now embed the display route in a frame.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const root = path.join(__dirname, '..');
const read = relative => fs.readFileSync(path.join(root, relative), 'utf8');
const inboxScript = read('src/main/webapp/share/javascript/oscarMDSIndex.js');
const queuePage = read('src/main/webapp/WEB-INF/jsp/oscarMDS/documentsInQueues.jsp');
const DISPLAY = /^\/carlos\/documentManager\/ManageDocument\?method=display&doc_no=42&rand=[0-9.e-]+#view=fitV&page=1$/;

/** One named function from a page, delimited by brace matching. */
function functionSource(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name + ' not found');
  let depth = 0;
  for (let at = source.indexOf('{', start); at < source.length; at++) {
    if (source[at] === '{') depth++;
    if (source[at] === '}' && --depth === 0) return source.slice(start, at + 1);
  }
  throw new Error('unbalanced braces reading ' + name);
}

/** A page holding one preview container, for document {@code id}, with an earlier preview in it. */
function page(id = '42') {
  const nodes = new Map();
  const created = [];
  function element(tag) {
    const attributes = new Map();
    let text = '';
    const node = {
      tagName: tag.toUpperCase(), children: [], style: {}, parentNode: null,
      setAttribute(name, value) { attributes.set(name, String(value)); },
      getAttribute(name) { return attributes.has(name) ? attributes.get(name) : null; },
      appendChild(child) { child.parentNode = this; this.children.push(child); return child; },
      removeChild(child) { this.children = this.children.filter(value => value !== child); child.parentNode = null; return child; },
      get firstChild() { return this.children[0] || null; },
    };
    Object.defineProperty(node, 'textContent', {get: () => text, set: value => { text = String(value); node.children = []; }});
    created.push(node.tagName);
    return node;
  }
  const container = element('div');
  container.appendChild(element('span'));
  nodes.set('docDispPDF_' + id, container);
  const context = {
    console, URLSearchParams,
    document: {getElementById: id => nodes.get(id) || null, createElement: element},
    getHeight: () => 900, getWidth: () => 1500,
  };
  vm.createContext(context);
  return {context, container, created};
}

/** What the preview's element says, whether the page set it as a property or an attribute. */
const attribute = (node, name) => node.getAttribute(name) ?? node[name] ?? null;

function assertFramedPreview({container, created}) {
  assert.equal(container.children.length, 1, 'the earlier preview is replaced, not stacked');
  const frame = container.children[0];
  assert.equal(frame.tagName, 'IFRAME');
  assert.match(attribute(frame, 'src'), DISPLAY);
  assert.equal(attribute(frame, 'id'), 'docPDF_42');
  assert.ok(attribute(frame, 'title'), 'a frame needs an accessible name');
  assert.equal(frame.style.border, '0');
  assert.deepEqual(created.filter(tag => ['OBJECT', 'EMBED', 'APPLET'].includes(tag)), []);
  return frame;
}

test('shouldFrameTheDisplayRoute_forTheInboxPdfPreview', () => {
  const p = page();
  vm.runInContext(inboxScript, p.context, {filename: 'oscarMDSIndex.js'});
  p.context.showPDF('42', '/carlos');
  const frame = assertFramedPreview(p);
  assert.equal(frame.style.width, '100%');
  assert.equal(frame.style.display, 'block');
});

test('shouldEncodeTheDocumentNumber_forTheInboxPdfPreview', () => {
  const p = page('4 2&x');
  vm.runInContext(inboxScript, p.context, {filename: 'oscarMDSIndex.js'});
  p.context.showPDF('4 2&x', '/carlos');
  assert.match(attribute(p.container.children[0], 'src'), /[?&]doc_no=4%202%26x&rand=/);
});

test('shouldFrameTheDisplayRoute_forTheQueuePdfPreview', () => {
  const p = page();
  vm.runInContext(functionSource(queuePage, 'showPDF'), p.context, {filename: 'documentsInQueues.jsp'});
  p.context.showPDF('42', '/carlos');
  const frame = assertFramedPreview(p);
  // The queue page sizes its preview from the window, as its <object> did.
  assert.equal(frame.getAttribute('width'), '850');
  assert.equal(frame.getAttribute('height'), '850');
});

test('shouldLeaveTheContainerAlone_whenThePreviewIsNotOnThePage', () => {
  const p = page();
  p.context.document.getElementById = () => null;
  vm.runInContext(inboxScript, p.context, {filename: 'oscarMDSIndex.js'});
  assert.doesNotThrow(() => p.context.showPDF('42', '/carlos'));
  assert.equal(p.container.children.length, 1);
});

// The policy is on every page, so an <object>, <embed> or <applet> anywhere in the web
// application renders nothing. Comments may name the elements; markup with attributes and
// elements built in script may not.
//
// Three billing pages still carry Internet Explorer's ActiveX print control in the else branch
// of `if (window.print)`, which no supported browser takes. They are listed here, not fixed with
// this preview, and the list must shrink when they go.
const IE_PRINT_FALLBACK = '<OBJECT ID="WebBrowser1" WIDTH=0 HEIGHT=0 CLASSID="CLSID:8856F961-340A-11D0-A96B-00C04FD705A2">';
const UNREACHABLE = new Set([
  'src/main/webapp/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp',
  'src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCorrection.jsp',
  'src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingOB2.jsp',
]);

test('shouldUseNoElementThePolicyRefuses_inTheWebApplication', () => {
  const offenders = [];
  const listed = [];
  const walk = directory => {
    for (const entry of fs.readdirSync(directory, {withFileTypes: true})) {
      const full = path.join(directory, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (/\.(jsp|jspf|js|html|tag)$/.test(entry.name)) {
        const relative = path.relative(root, full).split(path.sep).join('/');
        let source = fs.readFileSync(full, 'utf8');
        if (UNREACHABLE.has(relative) && source.includes(IE_PRINT_FALLBACK)
            && /if \(window\.print\) \{\s*window\.print\(\);\s*\} else \{/.test(source)) {
          listed.push(relative);
          source = source.split(IE_PRINT_FALLBACK).join('');
        }
        const built = /createElement\(\s*['"](object|embed|applet)['"]\s*\)/i.exec(source);
        const markup = /<(object|embed|applet)\s+[a-z-]+\s*=/i.exec(source);
        if (built || markup) offenders.push(relative + ': ' + (built || markup)[0]);
      }
    }
  };
  walk(path.join(root, 'src/main/webapp'));
  assert.deepEqual(offenders, []);
  assert.deepEqual(listed.sort(), [...UNREACHABLE].sort(), 'remove a listed page once its fallback is gone');
});
