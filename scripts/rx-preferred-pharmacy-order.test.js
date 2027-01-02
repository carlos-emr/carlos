/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const vm = require('node:vm');

const source = fs.readFileSync('src/main/webapp/js/rx/selectPharmacy.js', 'utf8');
for (const workspace of ['rx', 'carlosrx']) {
  const jsp = fs.readFileSync(`src/main/webapp/WEB-INF/jsp/${workspace}/SelectPharmacy2.jsp`, 'utf8');
  assert.match(jsp, /\/js\/rx\/selectPharmacy\.js/);
  assert.match(jsp, /data-on-click="rx\.selectPharmacy\.choose"/);
}

function choose(existing, id, ready = true) {
  const requests = [], alerts = [];
  const entries = existing.map(pharmId => ({ pharmId }));
  let starter, handlers = {}, success, failure, reloads = 0;
  const row = { attr() { return row; }, css() { return row; }, each() {} };
  const doc = {
    getElementById: elId => elId === 'demographicNo' ? { value: '123' } : null,
  };
  function $(selector) {
    if (selector === doc) return { ajaxError() {} };
    if (selector === '.pharmacyItem') return row;
    if (selector === 'html, body') return { animate() {} };
    if (typeof selector === 'object') return { attr: name => selector[name] };
    if (selector === '#preferredList div' || selector === '#preferredList > div[pharmId]') {
      // The empty list contains presentation divs that must not count as pharmacies.
      const rows = selector === '#preferredList div' ? (entries.length ? entries : [{}, {}]) : entries;
      return { length: rows.length, each(fn) { for (const entry of rows) if (fn.call(entry) === false) break; } };
    }
    if (/^#pharmacy[A-Za-z]*Search$/.test(selector)) return { val: () => '' };
    assert.fail(`Unexpected selector: ${selector}`);
  }
  $.post = (url, data, callback) => {
    if (String(url).includes('/patientPharmacies')) {
      if (ready) data([]);
      return { fail() { return this; } };
    }
    requests.push(new URLSearchParams(data));
    success = callback;
    return { fail(fn) { failure = fn; return this; } };
  };
  const carlosPage = {
    start(name, fn) { if (name === 'rx.selectPharmacy') starter = fn; },
    on(type, map) { handlers[type] = map; },
  };
  const win = { jQuery: $, location: { reload() { reloads++; } } };
  vm.runInNewContext(source, {
    carlosPage, document: doc, window: win,
    alert: msg => alerts.push(msg),
    URLSearchParams, encodeURIComponent,
  });
  assert.ok(starter, 'rx.selectPharmacy starter not registered');
  starter({ dataset: { settings: JSON.stringify({
    basePath: '/rx',
    patientPharmaciesUrl: '/carlos/rx/patientPharmacies',
    setPreferredPharmacyUrl: '/carlos/rx/setPreferredPharmacy',
  }) } });
  const click = pharmId => handlers.click['rx.selectPharmacy.choose']({ pharmId }, { target: { closest: () => null } });
  click(id);
  return { requests, alerts, click, succeed: data => success(data), fail: () => failure?.(), reloads: () => reloads };
}

test('the first pharmacy has order 1 despite the empty-list placeholder', () => {
  const { requests } = choose([], '11');
  assert.equal(requests.length, 1);
  assert.equal(requests[0].get('preferredOrder'), '1');
});

test('a second pharmacy is appended after the first', () => {
  assert.equal(choose(['11'], '22').requests[0].get('preferredOrder'), '2');
});

test('selecting an existing pharmacy alerts without changing its order', () => {
  const { requests, alerts } = choose(['11', '22'], '11');
  assert.equal(alerts.length, 1);
  assert.equal(requests.length, 0);
});

test('selection cannot write before the preferred list finishes loading', () => {
  assert.equal(choose([], '22', false).requests.length, 0);
});

test('rapid clicks cannot submit the same or another pharmacy until the list reloads', () => {
  const selection = choose([], '11');
  selection.click('11');
  selection.click('22');
  assert.equal(selection.requests.length, 1);
  selection.succeed({ id: 1 });
  assert.equal(selection.reloads(), 1);
  selection.click('11');
  selection.click('22');
  assert.equal(selection.requests.length, 1);
});

test('a rejected response reloads before selection can resume', () => {
  const selection = choose([], '11');
  selection.succeed({});
  assert.equal(selection.alerts.length, 1);
  assert.equal(selection.reloads(), 1);
  selection.click('11');
  selection.click('22');
  assert.equal(selection.requests.length, 1);
});

test('a transport or JSON failure reloads before selection can resume', () => {
  const selection = choose([], '11');
  selection.fail();
  assert.equal(selection.reloads(), 1);
  selection.click('11');
  selection.click('22');
  assert.equal(selection.requests.length, 1);
});
