/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/web/inboxhub/InboxhubForm.jsp'), 'utf8');
const fetchStart = jsp.indexOf('    function fetchInboxhubListData()');
const fetchEnd = jsp.indexOf('    function addDataInInboxhubListTable(data)', fetchStart);
assert(fetchStart >= 0 && fetchEnd > fetchStart);
const source = jsp.slice(fetchStart, fetchEnd).replace(/<carlos:encode[^>]*\/>/g, '/carlos');
function fixture(mode, appendPreview) {
  const requests = [];
  const added = [];
  const controls = new Map();
  let errors = 0;
  function jQuery(selector) {
    return {
      prop(name, value) { controls.set(selector + ':' + name, value); return this; },
      hide() { controls.set(selector + ':hidden', true); },
      html: appendPreview, append: appendPreview,
    };
  }
  jQuery.ajax = options => {
    const xhr = { abort() { options.error(xhr, 'abort'); } };
    requests.push({ options, xhr });
    return xhr;
  };
  const context = vm.createContext({
    jQuery, hasMoreData: true, isFetchingData: false, currentFetchRequest: null,
    inboxhubResultSetGeneration: 1, page: 2, pageSize: 20, listPageSize: 100,
    inboxSearchFormData: 'status=N', filter: '', listBoundary: null, inboxContextPath: '/carlos',
    updateInboxhubListProgress() {},
    ShowSpin() {}, HideSpin() {}, toastErrorMessage() { errors++; },
    addDataInInboxhubViewTable(data) { added.push(data); },
    addDataInInboxhubListTable(data) { added.push(data); },
    document: { getElementById() { return { value: mode === 'preview' ? 'true' : 'false' }; } },
    bootstrap: { Toast: { getOrCreateInstance() { return { hide() {} }; } } },
  });
  vm.runInContext(source, context);
  const fetch = () => context[mode === 'preview' ? 'fetchInboxhubViewData' : 'fetchInboxhubListData']();
  const success = (index, data) => requests[index].options.success(data, 'success', requests[index].xhr);
  const fail = (index, status = 'error') => requests[index].options.error(requests[index].xhr, status);
  return { context, requests, controls, added, fetch, success, fail, errors: () => errors };
}

for (const mode of ['list', 'preview']) {
  test(mode + ' retries the failed page and blocks overlapping requests', () => {
    const inbox = fixture(mode);
    inbox.fetch();
    inbox.fetch();
    assert.equal(inbox.requests.length, 1);
    inbox.fail(0);
    assert.equal(inbox.context.isFetchingData, false);
    assert.equal(inbox.context.currentFetchRequest, null);
    assert.equal(inbox.context.page, 2);
    assert.equal(inbox.errors(), 1);
    assert.equal(inbox.controls.get('#inboxhubFormSearchBtn:disabled'), false);
    inbox.context.retryInboxhubPage();
    inbox.context.retryInboxhubPage();
    assert.equal(inbox.requests.length, 2);
    assert.equal(inbox.requests[1].options.data, inbox.requests[0].options.data);
    inbox.success(1, 'retried-page');
    assert.deepEqual(inbox.added, ['retried-page']);
    assert.equal(inbox.context.page, 3);
    assert.equal(inbox.requests.length, 2, 'a successful request does not start another page');
  });

  test(mode + ' ignores callbacks from an abandoned result set', () => {
    const inbox = fixture(mode);
    inbox.fetch();
    inbox.context.inboxhubResultSetGeneration++;
    inbox.context.isFetchingData = false;
    inbox.context.currentFetchRequest = null;
    inbox.context.page = 1;
    inbox.fetch();
    const current = inbox.context.currentFetchRequest;
    inbox.success(0, 'stale-results');
    inbox.fail(0);
    assert.deepEqual(inbox.added, []);
    assert.equal(inbox.context.isFetchingData, true);
    assert.equal(inbox.context.currentFetchRequest, current);
    assert.equal(inbox.context.page, 1);
    assert.equal(inbox.errors(), 0);
  });

  test(mode + ' ignores late callbacks from a replaced request in the same result set', () => {
    const inbox = fixture(mode);
    inbox.fetch();
    inbox.context.currentFetchRequest.abort();
    assert.equal(inbox.errors(), 0);
    inbox.fetch();
    const current = inbox.context.currentFetchRequest;
    inbox.success(0, 'aborted-results');
    inbox.fail(0);
    assert.deepEqual(inbox.added, []);
    assert.equal(inbox.context.currentFetchRequest, current);
    assert.equal(inbox.context.isFetchingData, true);
    assert.equal(inbox.context.page, 2);
    assert.equal(inbox.errors(), 0);
  });
}

test('preview pages past hidden rows without an incomplete notice until it can scroll or reaches the end', () => {
  const viewStart = jsp.indexOf('    function addDataInInboxhubViewTable(');
  const viewEnd = jsp.indexOf('    function autoCompleteProvider()', viewStart);
  const endCheckStart = jsp.indexOf('    function isInboxhubPreviewScrolledToEnd()');
  const endCheckEnd = jsp.indexOf('    /**', endCheckStart);
  assert(viewStart >= 0 && viewEnd > viewStart && endCheckStart >= 0 && endCheckEnd > endCheckStart);
  for (const lastPage of [false, true]) {
    const container = {scrollTop: 0, clientHeight: 400, scrollHeight: 400};
    const inbox = fixture('preview', data => {
      if (data === 'cards') { container.scrollHeight = 800; }
      if (data === 'end') { inbox.context.hasMoreData = false; }
    });
    const context = inbox.context;
    context.page = 1;
    context.consumeInboxCompletenessNotice = data => data;
    context.settlePendingPreviewAdvance = () => {};
    context.document.getElementById = id => id === 'inboxViewItems' ? container : null;
    vm.runInContext(jsp.slice(endCheckStart, endCheckEnd) + jsp.slice(viewStart, viewEnd), context);
    inbox.fetch();
    inbox.success(0, '');
    inbox.success(1, '');
    inbox.success(2, lastPage ? 'end' : 'cards');
    assert.deepEqual(inbox.requests.map(({options}) => new URLSearchParams(options.data).get('page')), ['1', '2', '3']);
    assert.equal(context.isFetchingData, false);
  }
});
