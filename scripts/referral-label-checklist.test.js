/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function checklist() {
  let revision = 0;
  const listeners = {}, elements = {}, requests = [], navigation = [], cells = [];
  function element(id) {
    return elements[id] ||= {
      dataset: {}, isConnected: true, matches: () => false,
      addEventListener(type, handler) { listeners[id + type] = handler; },
      requestSubmit(submitter) { navigation.push(submitter); },
    };
  }
  element('checked_items').dataset = {empty: 'None', printUrl: 'print-labels', revision: '0'};
  element('checked_items').dataset.updateUrl = '/admin/ManageBillingReferralUpdateLabelList';
  const box = {dataset: {referralId: '7'}, matches: () => true};
  const boxes = [box];
  const document = {
    addEventListener(type, handler) { listeners[type] = handler; },
    getElementById: element,
    querySelectorAll() { return boxes; },
    querySelector() { return {
      replaceChildren() { cells.length = 0; },
      insertRow() { return {insertCell() { const cell = {}; cells.push(cell); return cell; }}; },
    }; },
  };
  const $ = {ajax(options) {
    const request = {options, fail(fn) { this.reject = fn; return this; }, done(fn) { this.resolve = rows => fn(rows, 'success', {getResponseHeader: () => String(++revision)}); return this; }};
    requests.push(request);
    return request;
  }};
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/referral-label-checklist.js'), 'utf8');
  vm.runInNewContext(source, {document, $, window: {location: {assign(url) { navigation.push(url); }}}});
  function change(checked, target = box) { target.checked = checked; listeners.change({target}); }
  function submit(form, submitter) {
    let stopped = false;
    listeners.submit({target: form, submitter, preventDefault() {}, stopImmediatePropagation() { stopped = true; }});
    return stopped;
  }
  return {element, requests, navigation, cells, box, boxes, change, submit, click: id => listeners[id + 'click']()};
}

test('check, clear and check are acknowledged in click order before batch printing', () => {
  const f = checklist();
  const rows = [{id: 7, formattedName: 'A < B & C'}];
  f.change(true);
  f.click('clearReferralLabels');
  f.change(true);
  f.click('printReferralLabels');
  assert.equal(f.requests.length, 1);
  assert.equal(f.requests[0].options.timeout, 15000);
  f.requests[0].resolve(rows);
  assert.equal(f.requests[1].options.data.clear, true);
  f.requests[1].resolve([]);
  assert.equal(f.requests[2].options.data.checked, true);
  assert.equal(f.navigation.length, 0);
  f.requests[2].resolve(rows);
  assert.deepEqual(f.navigation, ['print-labels?revision=3']);
  assert.equal(f.cells[0].textContent, rows[0].formattedName);
  assert.equal(f.box.checked, true);
});

test('a print click cannot replace a held search while an update is in flight', () => {
  const f = checklist();
  f.change(true);
  assert.equal(f.submit(f.element('referralSearch'), 'Search'), true);
  assert.equal(f.element('printReferralLabels').disabled, true);
  f.click('printReferralLabels');
  f.requests[0].resolve([{id: 7, formattedName: 'Fake specialist'}]);
  assert.deepEqual(f.navigation, ['Search']);
  assert.equal(f.element('printReferralLabels').disabled, false);
});

for (const failure of ['timeout', 'unconfirmed selection', 'invalid response']) {
  test(failure + ' cancels held search and paging until the user confirms a retry', () => {
    const f = checklist();
    const pager = {matches: () => true, isConnected: true, requestSubmit: s => f.navigation.push(s)};
    f.change(true);
    assert.equal(f.submit(f.element('referralSearch'), 'Search'), true);
    assert.equal(f.submit(pager, 'Next'), true);
    const first = f.requests[0];
    if (failure === 'timeout') first.reject();
    else first.resolve(failure === 'invalid response' ? {} : []);
    assert.equal(f.element('labelUpdateError').hidden, false);
    f.click('printReferralLabels');
    assert.equal(f.submit(f.element('referralSearch'), 'Search'), true);
    f.click('retryLabelUpdate');
    f.requests[1].resolve([{id: 7, formattedName: 'Fake specialist'}]);
    assert.equal(f.element('labelUpdateError').hidden, true);
    assert.deepEqual(f.navigation, []);
    f.change(false);
    assert.equal(f.submit(pager, 'Next'), true);
    f.requests[2].resolve([]);
    assert.deepEqual(f.navigation, ['Next']);
    assert.equal(f.box.checked, false);
    assert.equal(f.cells[0].textContent, 'None');
  });
}

test('an acknowledged revision is required on retry and a rejected selection can be replaced', () => {
  const f = checklist();
  f.change(true);
  assert.equal(f.requests[0].options.data.revision, '0');
  f.requests[0].reject();
  f.click('retryLabelUpdate');
  assert.equal(f.requests[1].options.data.revision, '0');
  f.requests[1].reject({status: 409, getResponseHeader: () => '12'});
  f.change(false);
  assert.equal(f.requests[2].options.data.revision, '12');
  assert.equal(f.requests[2].options.data.checked, false);
  f.requests[2].resolve([]);
  f.change(true);
  f.requests[3].reject({status: 404});
  f.click('clearReferralLabels');
  assert.equal(f.requests[4].options.data.clear, true);
  f.requests[4].resolve([]);
  assert.equal(f.element('labelUpdateError').hidden, true);
  assert.equal(f.box.checked, false);
});

test('a full batch refuses the extra referral and prints after a different referral is removed', () => {
  const f = checklist();
  const full = Array.from({length: 200}, (_, i) => ({id: i + 8, formattedName: 'Referral ' + (i + 8)}));
  const selected = {dataset: {referralId: '8'}, checked: true, matches: () => true};
  f.boxes.push(selected);
  f.change(true);
  f.click('printReferralLabels');
  f.requests[0].reject({status: 400, responseJSON: full, getResponseHeader: () => '0'});
  assert.equal(f.box.checked, false);
  assert.equal(selected.checked, true);
  assert.equal(f.cells.length, 200);
  assert.equal(f.element('labelBatchFull').hidden, false);
  assert.deepEqual(f.navigation, []);

  f.change(false, selected);
  assert.equal(f.requests[1].options.data.id, '8');
  assert.equal(f.requests[1].options.data.checked, false);
  assert.equal(f.requests[1].options.data.revision, '0');
  f.click('printReferralLabels');
  assert.deepEqual(f.navigation, []);
  f.requests[1].resolve(full.slice(1));
  assert.equal(f.element('labelBatchFull').hidden, true);
  assert.equal(f.cells.length, 199);
  assert.equal(f.box.checked, false);
  assert.equal(selected.checked, false);
  assert.deepEqual(f.navigation, ['print-labels?revision=1']);
});
