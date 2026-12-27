/* Copyright (c) 2026 CARLOS Contributors. */
/* SPDX-License-Identifier: GPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const SOURCE_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-medications.js');
const medications = require(SOURCE_PATH);
const { FakeDocument, byTag, byClass } = require('./chartspace-fake-dom.js');

const ITEM = {
  name: 'FAKE BRAND', instructions: 'FAKE AMOXICILLIN 500 MG 1 TID', longTerm: false, current: true,
  expiringSoon: false, external: false, discontinued: false
};

test('toViewModel maps OK rows and derives "expired" as neither long-term nor current', () => {
  const vm = medications.toViewModel({
    status: 'OK',
    items: [ITEM, { ...ITEM, current: false }, { ...ITEM, current: false, longTerm: true }]
  });
  assert.equal(vm.state, 'OK');
  assert.deepEqual(vm.items.map((i) => i.expired), [false, true, false]);
  assert.deepEqual(vm.items.map((i) => i.longTerm), [false, false, true]);
  assert.equal(vm.items[0].text, 'FAKE AMOXICILLIN 500 MG 1 TID');
});

test('toViewModel falls back to the name when there is no outline, and ignores non-boolean flags', () => {
  const vm = medications.toViewModel({ status: 'OK', items: [{ name: 'FAKE ONLY NAME', longTerm: 'true', current: 1 }] });
  assert.equal(vm.items[0].text, 'FAKE ONLY NAME');
  assert.equal(vm.items[0].longTerm, false, 'only a JSON true counts');
  assert.equal(vm.items[0].expired, true);
});

test('toViewModel keeps EMPTY and NO_ACCESS and turns anything unexpected into ERROR', () => {
  assert.deepEqual(medications.toViewModel({ status: 'EMPTY', items: [] }), { state: 'EMPTY', items: [] });
  assert.deepEqual(medications.toViewModel({ status: 'NO_ACCESS', items: [] }), { state: 'NO_ACCESS', items: [] });
  [null, '<!DOCTYPE html>', {}, { status: 'ERROR' }, { status: 'OK' }, { status: 'OK', items: 'x' }]
    .forEach((input) => assert.equal(medications.toViewModel(input).state, 'ERROR'));
});

test('load asks the shared block endpoint for the medications block', async () => {
  const calls = [];
  const fetchImpl = (url) => {
    calls.push(url);
    return Promise.resolve({
      ok: true,
      headers: { get: () => 'application/json' },
      json: async () => ({ status: 'EMPTY', items: [] })
    });
  };
  const json = await medications.load('/carlos', '2', fetchImpl);
  assert.deepEqual(json, { status: 'EMPTY', items: [] });
  assert.deepEqual(calls, ['/carlos/encounter/chartspace/block?id=medications&demographicNo=2']);
});

function withDom(fn) {
  const doc = new FakeDocument();
  global.window = { document: doc };
  delete require.cache[require.resolve(SOURCE_PATH)];
  try {
    return fn(require(SOURCE_PATH), doc);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(SOURCE_PATH)];
  }
}

const I18N = {
  msgEmpty: 'No records',
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  medication: { longTerm: 'Long-term', expiringSoon: 'Ends soon', expired: 'Expired', discontinued: 'Discontinued', external: 'External' }
};

test('render writes each status as a text tag and a row class, never colour alone', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [
        { ...ITEM, longTerm: true },
        { ...ITEM, expiringSoon: true },
        { ...ITEM, current: false },
        { ...ITEM, external: true, discontinued: true },
        ITEM
      ]
    }), I18N);
    const rows = byTag(body, 'li');
    assert.equal(rows.length, 5);
    assert.deepEqual(rows.map((r) => byClass(r, 'cs-tag').map((t) => t.textContent)),
      [['Long-term'], ['Ends soon'], ['Expired'], ['Discontinued', 'External'], []]);
    assert.ok(rows[0].className.split(' ').includes('cs-med-longTerm'));
    assert.ok(rows[2].className.split(' ').includes('cs-med-expired'));
  });
});

test('render shows the dates the provider\'s CPP preferences add after the line, and in the tooltip', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({ status: 'OK', items: [
      { ...ITEM, dates: 'Start Date:2026-01-05 End Date:2026-02-05' }, ITEM] }), I18N);
    const rows = byTag(body, 'li');
    assert.deepEqual(rows.map((r) => byClass(r, 'cs-med-dates').map((d) => d.textContent)),
      [['Start Date:2026-01-05 End Date:2026-02-05'], []]);
    assert.match(rows[0].getAttribute('data-tip'), /Start Date:2026-01-05/);
  });
});

test('CSS lets a medication\'s dates give way before its text in a narrow row, never cutting a text that fits', () => {
  // Both preference dates (about 237px) used to be flex: none and squeezed the medication text to
  // 0px in a 234px sidebar row. flex: 0 1000 auto then still took a fraction of a pixel from a short
  // text whenever the dates were wider than their room, which cut its last word ("FAKE-ASA 81 ...").
  // With a flex basis of 0 the dates never shrink into the text; they grow into what it leaves.
  // Measured in headless Chromium: a 100px text keeps 100px in 231px to 379px sidebar rows, and a
  // 377px text gets the row less the dates' 96px minimum.
  const css = fs.readFileSync(path.join(__dirname, '../src/main/webapp/css/chartspace.css'), 'utf8');
  const dates = /\.cs-block-body > ul > li > \.cs-med-dates \{([^}]*)\}/.exec(css);
  assert.ok(dates, 'a .cs-med-dates rule that outranks the row children\'s min-width: 0');
  assert.match(dates[1], /flex: 1000000 1 0;/, 'the dates start from nothing and take the room the text leaves');
  assert.match(dates[1], /min-width: min\(50%, 8em\);/, 'down to half the row at most');
  assert.match(dates[1], /text-align: right;/, 'at the end of the row, as other boxes\' dates');
  assert.doesNotMatch(css, /\.cs-med-dates[^{]*\{[^}]*flex: none/, 'the dates never refuse to shrink');
  assert.doesNotMatch(css, /\.cs-med-dates[^{]*\{[^}]*flex: \d+ \d+ auto/, 'nor shrink from their own width into the text');
});

test('render shows markup-looking drug text as text and never creates elements from it', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    const payload = '<img src=x onerror=alert(1)>';
    block.render(body, block.toViewModel({ status: 'OK', items: [{ ...ITEM, instructions: payload }] }), I18N);
    assert.equal(byClass(body, 'cs-med-text')[0].textContent, payload);
    assert.equal(byTag(body, 'img').length, 0);
  });
});

test('render shows NO_ACCESS as text with a decorative icon', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, { state: 'NO_ACCESS', items: [] }, I18N);
    assert.equal(body.textContent, I18N.msgNoAccess);
    assert.equal(byClass(body, 'cs-icon')[0].getAttribute('aria-hidden'), 'true');
  });
});

test('render source uses no innerHTML-style sinks (secondary static check)', () => {
  const source = fs.readFileSync(SOURCE_PATH, 'utf8');
  ['innerHTML', 'outerHTML', 'insertAdjacentHTML', 'document.write'].forEach((sink) => {
    assert.ok(!source.includes(sink), `source must not use ${sink}`);
  });
});
