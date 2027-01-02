/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const jsp = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler/ticklerMain.jsp'), 'utf8');
const carlosPageJs = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/carlosPage.js'), 'utf8');
const ticklerMainJs = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler/ticklerMain.js'), 'utf8');

function escapeTextNode(text) {
  return String(text).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function decodeHtmlAttr(value) {
  return value
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&amp;/g, '&');
}

function loadTicklerMain() {
  const opened = [];
  const starters = new Map();
  const clickActions = new Map();
  let messageRender;
  const noop = () => {};
  const chain = { dialog: noop, off: () => chain, on: () => chain, prepend: noop };
  const jQuery = selector => selector === '#ticklerResults'
    ? { DataTable(config) { messageRender = config.columns[9].render; return { ajax: { reload: noop } }; } }
    : chain;

  class Element {}
  class BroadcastChannel { close() {} }
  const document = {
    readyState: 'loading',
    addEventListener(type, listener) {
      if (type === 'click') this.clickListener = listener;
    },
    createTextNode: text => ({ text }),
    createElement() {
      const children = [];
      return {
        appendChild(node) { children.push(node); },
        get innerHTML() { return children.map(node => escapeTextNode(node.text)).join(''); },
      };
    },
    getElementById: () => null,
    querySelector: () => null,
    querySelectorAll: () => [],
  };
  const window = {
    addEventListener: noop,
    location: { reload: noop, origin: 'https://clinic.invalid' },
    open(address, target, features) {
      opened.push({ address, target, features });
      return { focus: noop };
    },
  };
  window.window = window;
  const context = {
    window,
    document,
    Element,
    BroadcastChannel,
    performance: { getEntriesByType: () => [] },
    localStorage: { getItem: () => null, setItem: noop },
    jQuery,
    console: { error: noop, warn: noop },
    setTimeout,
    URL,
  };
  vm.createContext(context);
  vm.runInContext(carlosPageJs, context);
  const realOn = context.window.carlosPage.on;
  const realStart = context.window.carlosPage.start;
  context.window.carlosPage = Object.freeze({
    ...context.window.carlosPage,
    on(type, handlers) {
      if (type === 'click') {
        for (const [name, fn] of Object.entries(handlers)) clickActions.set(name, fn);
      }
      return realOn(type, handlers);
    },
    start(name, starter) {
      starters.set(name, starter);
      return realStart(name, starter);
    },
  });
  context.carlosPage = context.window.carlosPage;
  vm.runInContext(ticklerMainJs, context);
  assert.ok(starters.has('tickler.main'), 'ticklerMain.js must register the tickler.main starter');
  starters.get('tickler.main')({
    dataset: {
      settings: JSON.stringify({
        contextPath: '/carlos',
        refreshChannelScope: 'all',
        messages: {
          attachmentRestricted: 'Restricted',
          tooltipViewAttachment: 'View attachment',
        },
      }),
    },
  });
  assert.equal(typeof messageRender, 'function', 'the attachment link column renderer was not found');
  return { messageRender, opened, clickListener: document.clickListener, Element };
}

// Clicks the link the page builds through carlosPage's real open-window handler, as a browser does.
function openedBy(link) {
  const { messageRender, opened, clickListener, Element } = loadTicklerMain();
  const html = messageRender({ demographicNo: 42, message: '', links: [link] });
  const anchorMatch = /<a\b([^>]*)>/.exec(html);
  if (!anchorMatch) return [];
  const attrs = anchorMatch[1];
  const attribute = name => (new RegExp(`\\b${name}="([^"]*)"`).exec(attrs) || [])[1];
  const rawHref = attribute('href');
  assert.ok(rawHref !== undefined, 'an attachment link must provide an href attribute');
  const href = decodeHtmlAttr(rawHref);
  const lowerHref = href.toLowerCase();
  assert.ok(
    !lowerHref.startsWith('data:') && !lowerHref.startsWith('vbscript:') && !lowerHref.startsWith('javascript:'),
    'attachment links must not use script or data URLs',
  );
  assert.ok(href.startsWith('/carlos/'), 'attachment links must stay inside the application context path');
  assert.equal(attribute('data-on-click'), 'open-window', 'attachment links must delegate to carlosPage open-window');

  const anchor = new Element();
  anchor.href = href;
  anchor.dataset = {
    window: attribute('data-window'),
    windowSize: attribute('data-window-size'),
  };
  anchor.relList = { contains: () => false };
  anchor.hasAttribute = name => name === 'data-on-click';
  anchor.getAttribute = name => (name === 'data-on-click' ? 'open-window' : null);

  const event = {
    type: 'click',
    button: 0,
    defaultPrevented: false,
    cancelBubble: false,
    preventDefault() { this.defaultPrevented = true; },
    composedPath: () => [anchor],
  };
  clickListener(event);
  assert.equal(event.defaultPrevented, true, 'open-window must prevent navigating the tickler list');
  return opened.map(entry => entry.address);
}

test('ticklerMain.jsp loads carlosPage.js and ticklerMain.js for attachment links', () => {
  assert.ok(jsp.includes('/js/carlosPage.js'));
  assert.ok(jsp.includes('/js/tickler/ticklerMain.js'));
  assert.ok(jsp.includes('data-start="tickler.main"'));
});

test('a form attachment opens whatever its name contains', () => {
  for (const formName of ['FAKE Annual', "FAKE Women's", 'FAKE A & B', 'FAKE 100% <"x">']) {
    const [address, ...more] = openedBy({ tableName: 'FORM', tableId: 11, formName });
    assert.deepEqual(more, []);
    const url = new URL(address, 'https://clinic.invalid');
    assert.equal(url.pathname, '/carlos/form/forwardshortcutname');
    assert.deepEqual([...url.searchParams], [['formname', formName], ['demographic_no', '42'], ['formId', '11']]);
  }
});

test('each other attachment opens its own viewer', () => {
  for (const [tableName, address] of Object.entries({
    MDS: '/carlos/oscarMDS/ViewSegmentDisplay?segmentID=11',
    CML: '/carlos/lab/CA/ON/ViewCMLDisplay?segmentID=11',
    HL7: '/carlos/lab/CA/ALL/ViewLabDisplay?segmentID=11',
    BCP: '/carlos/lab/CA/BC/ViewLabDisplay?segmentID=11',
    DOC: '/carlos/documentManager/ManageDocumentDisplay?doc_no=11',
    HRM: '/carlos/hospitalReportManager/Display?id=11&segmentID=11',
    EFORM: '/carlos/eform/efmshowform_data?fdid=11',
  })) assert.deepEqual(openedBy({ tableName, tableId: 11 }), [address]);
});

test('an attachment that cannot be opened is not a link', () => {
  assert.deepEqual(openedBy({ restricted: true }), []);
  assert.deepEqual(openedBy({ tableName: 'FORM', tableId: 11 }), []);
});
