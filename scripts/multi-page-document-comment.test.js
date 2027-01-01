/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Comment on the page of a document with all its pages. The functions are read from
// MultiPageDocDisplay.jsp itself and run together with documentMetadataSave.js against stubbed
// browser objects. The forms keep their fields from one click to the next, as those of the page do.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp', 'utf8');
const multiPageScript = fs.readFileSync('src/main/webapp/js/documentManager/multiPageDocDisplay.js', 'utf8');
const metadata = fs.readFileSync('src/main/webapp/js/documentMetadataSave.js', 'utf8');
assert.match(jsp, /data-start="documentManager\.multiPageDocDisplay"/);
assert.match(jsp, /data-on-click="documentManager\.multiPageDocDisplay\.comment"/);
assert.match(jsp, /data-on-submit="documentManager\.multiPageDocDisplay\.acknowledge"/);

/** The page of document 7, which is stored for a patient and which the user has not reviewed yet. */
function openPage() {
  const seen = {alerts: [], reloads: 0, comments: [], acknowledgements: []};
  const nodes = new Map();
  const node = (id, properties = {}) => {
    const item = {id, value: '', type: 'hidden', style: {}, setAttribute() {}, appendChild() {}, ...properties};
    nodes.set(id, item);
    return item;
  };
  const form = (id, fields) => node(id, {
    elements: Object.entries(fields).map(([name, [value, fieldId]]) => Object.assign(node(fieldId || `${id}-${name}`), {name, value})),
    querySelector: () => null,
    querySelectorAll: () => []
  });
  form('forms_7', {documentId: ['7'], demog: ['101', 'demofind7'], saved: ['true', 'saved7']});
  const review = form('acknowledgeForm_7', {
    segmentID: ['7'], providerNo: ['999998'], status: ['A'], labType: ['DOC'], comment: ['FAKE comment']
  });
  const entries = selected => selected.elements.map(field => [field.name, field.value]);
  const jQuery = selector => ({serialize: () => new URLSearchParams(entries(nodes.get(selector.slice(1)))).toString()});
  jQuery.ajax = options => seen.comments.push(options);
  let starter;
  const handlers = {};
  const windowObj = {
    jQuery,
    location: {reload() { seen.reloads++; }},
    addEventListener() {},
    CarlosDocumentMetadataContext: '/carlos',
    alert(message) { seen.alerts.push(message); },
    carlosPage: {
      start(name, fn) { if (name === 'documentManager.multiPageDocDisplay') starter = fn; },
      on(type, map) { handlers[type] = {...handlers[type], ...map}; },
    },
  };
  const context = {
    jQuery, URLSearchParams,
    FormData: class { constructor(selected) { return entries(selected); } },
    document: {
      getElementById: id => nodes.get(id) || null,
      querySelector: () => ({value: 'FAKE-token'}),
      createElement: () => node('created')
    },
    window: windowObj,
    fetch: (url, options) => { seen.acknowledgements.push({url, body: new URLSearchParams(options.body)}); return new Promise(() => {}); },
    alert(message) { seen.alerts.push(message); }
  };
  vm.createContext(context);
  vm.runInContext(metadata, context);
  vm.runInContext(multiPageScript, context, {filename: 'multiPageDocDisplay.js'});
  assert.equal(typeof starter, 'function', 'documentManager.multiPageDocDisplay starter is missing');
  starter({
    dataset: {
      settings: JSON.stringify({contextPath: '/carlos', docId: '7', totalPage: 2, providerNo: '999998', curAckStatus: 'N'}),
      msgCommentNotSaved: 'msgCommentNotSaved',
    },
  });
  return {
    seen, review,
    /** Sends a comment that the server answers with this HTTP status. */
    comment(httpStatus) {
      handlers.click['documentManager.multiPageDocDisplay.comment']({dataset: {docId: '7', ackStatus: 'N'}});
      const request = seen.comments.at(-1);
      request[httpStatus === 200 ? 'success' : 'error']({status: httpStatus});
      return {url: request.url, fields: new URLSearchParams(request.data)};
    },
    acknowledge() {
      handlers.submit['documentManager.multiPageDocDisplay.acknowledge'](review, {preventDefault() {}});
      return seen.acknowledgements.at(-1);
    }
  };
}

test('a comment is sent with the status that the report has', () => {
  const {url, fields} = openPage().comment(200);
  assert.equal(url, '/carlos/oscarMDS/AddReportComment');
  assert.deepEqual(Object.fromEntries(fields),
    {segmentID: '7', providerNo: '999998', status: 'N', labType: 'DOC', comment: 'FAKE comment'});
});

test('a stored comment draws the page again', () => {
  const page = openPage();
  page.comment(200);
  assert.deepEqual([page.seen.alerts, page.seen.reloads], [[], 1]);
});

test('a refused comment is reported and the page stays as it is', () => {
  const page = openPage();
  page.comment(403);
  assert.deepEqual([page.seen.alerts, page.seen.reloads], [['msgCommentNotSaved'], 0]);
});

test('Acknowledge after a refused comment still acknowledges the document', () => {
  const page = openPage();
  page.comment(500);
  const {url, body} = page.acknowledge();
  assert.equal(url, '/carlos/oscarMDS/UpdateStatus');
  assert.deepEqual(body.getAll('status'), ['A']);
  assert.equal(body.get('comment'), 'FAKE comment');
});
