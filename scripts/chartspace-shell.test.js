/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const { FakeDocument, byClass, descendants, make } = require('./chartspace-fake-dom.js');

const JS_DIR = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace');
const SHELL_PATH = path.join(JS_DIR, 'chartspace.js');
const layout = require(path.join(JS_DIR, 'chartspace-layout.js'));
const ALLERGIES_PATH = path.join(JS_DIR, 'chartspace-allergies.js');

const I18N = {
  btnHidden: 'Hidden',
  msgHiddenHasData: '{0} with data',
  msgLoading: 'Loading…',
  msgEmpty: 'No records',
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  announceLoaded: '{0}: {1} records',
  announceEmpty: '{0}: no records, moved to hidden sections',
  announceNoAccess: '{0}: no access',
  announceError: '{0}: could not be loaded',
  countOf: '{0} of {1}',
  countTitle: 'Showing {0} of {1}',
  moreHover: '{0} more, hover or click to see all',
  moreClick: '{0} more, click to see all',
  showLess: 'Show less',
  titles: { allergies: 'Allergies' },
  severity: { severe: 'Severe', moderate: 'Moderate', mild: 'Mild', none: 'No reaction', unknown: 'Unknown severity' }
};

/** The static frame chartSpace.jsp renders, built on the fake DOM. */
function buildPage() {
  const doc = new FakeDocument();
  const b = doc.body;
  make(doc, b, 'section', { id: 'cs-top' });
  make(doc, b, 'section', { id: 'cs-left' });
  make(doc, b, 'section', { id: 'cs-right' });
  // "More boxes": the toggle is the drawer's title bar, then the chips, then the panel.
  const drawer = make(doc, b, 'div', { id: 'cs-drawer', hidden: true });
  make(doc, drawer, 'button', { id: 'cs-hidden-toggle', 'aria-expanded': 'false', 'data-has-data': 'false', disabled: true });
  make(doc, drawer, 'div', { id: 'cs-drawer-chips' });
  const panel = make(doc, drawer, 'section', { id: 'cs-hidden-panel', hidden: true });
  make(doc, panel, 'h2', { id: 'cs-hidden-title', tabindex: '-1' });
  make(doc, panel, 'button', { id: 'cs-hidden-close' });
  make(doc, panel, 'div', { id: 'cs-hidden-body' });
  make(doc, b, 'div', { id: 'cs-announcer', role: 'status', 'aria-live': 'polite' });
  return doc;
}

/**
 * Loads chartspace.js fresh on a fake window, runs init with a block that
 * resolves `json` (real allergies view model and renderer unless overridden)
 * and waits for the load to settle. The allergies module is also required
 * fresh so its renderer captures the fake window as its root.
 */
async function startShell(json, overrides, initOptions) {
  const doc = buildPage();
  global.window = { document: doc };
  [SHELL_PATH, ALLERGIES_PATH].forEach((p) => delete require.cache[require.resolve(p)]);
  try {
    const real = require(ALLERGIES_PATH);
    const block = Object.assign({
      id: 'allergies',
      load: () => Promise.resolve(json),
      toViewModel: real.toViewModel,
      render: real.render
    }, overrides);
    global.window.ChartSpace = { layout, blocks: { allergies: block } };
    require(SHELL_PATH);
    global.window.ChartSpace.init(Object.assign({ contextPath: '/carlos', demographicNo: '2', i18n: I18N,
      layout: { version: 1, top: [], left: [], right: ['allergies'], hidden: [] } }, initOptions));
    for (let i = 0; i < 5; i++) {
      await new Promise((resolve) => setImmediate(resolve));
    }
  } finally {
    delete global.window;
    [SHELL_PATH, ALLERGIES_PATH].forEach((p) => delete require.cache[require.resolve(p)]);
  }
  const $ = (id) => doc.getElementById(id);
  return { doc, $, card: byClass(doc.body, 'cs-block')[0] };
}

const OK_JSON = {
  status: 'OK',
  items: [
    { description: 'Penicillin', severityCode: '3', reaction: 'Hives', startDate: '2020-03-15' },
    { description: 'Latex', severityCode: '1', reaction: '', startDate: '' }
  ]
};

test('a block that loads OK sits in the right region and its count is announced', async () => {
  const { $, card } = await startShell(OK_JSON);
  assert.equal(card.getAttribute('data-block'), 'allergies');
  assert.equal(card.getAttribute('data-state'), 'OK');
  assert.equal(card.parentNode, $('cs-right'));
  assert.equal(card.hasAttribute('aria-busy'), false);
  assert.equal($('cs-announcer').textContent, 'Allergies: 2 records');
  assert.equal($('cs-hidden-toggle').disabled, true);
});

test('an EMPTY block moves to the hidden panel, enables the toggle and is announced', async () => {
  const { $, card } = await startShell({ status: 'EMPTY', items: [] });
  assert.equal(card.getAttribute('data-state'), 'EMPTY');
  assert.equal(card.parentNode, $('cs-hidden-body'));
  const toggle = $('cs-hidden-toggle');
  assert.equal(toggle.disabled, false);
  assert.match(toggle.textContent, /\(1\)/);
  assert.equal(toggle.getAttribute('data-has-data'), 'false');
  assert.equal($('cs-announcer').textContent, 'Allergies: no records, moved to hidden sections');
});

test('More boxes shows a chip per box inside it: faded when empty, never draggable without editing', async () => {
  const { $ } = await startShell({ status: 'EMPTY', items: [] });
  assert.equal($('cs-drawer').hidden, false, 'the drawer appears once it holds a box');
  const chips = byClass($('cs-drawer-chips'), 'cs-chip');
  assert.equal(chips.length, 1);
  assert.equal(chips[0].textContent, 'Allergies');
  assert.equal(chips[0].getAttribute('data-block'), 'allergies');
  assert.doesNotMatch(chips[0].className, /has-data/);
  assert.equal(chips[0].getAttribute('draggable'), null);
});

test('a tucked box with data gets a counted chip and the toggle says how many have data', async () => {
  const { $ } = await startShell(OK_JSON, undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { mode: 'tuck' } } }, canEdit: true });
  const chip = byClass($('cs-drawer-chips'), 'cs-chip')[0];
  assert.match(chip.className, /\bhas-data\b/);
  assert.deepEqual(byText(chip, 'cs-chip-n'), ['2']);
  assert.equal(chip.getAttribute('draggable'), 'true', 'draggable when the provider may edit the layout');
  const toggle = $('cs-hidden-toggle');
  assert.equal(toggle.getAttribute('data-has-data'), 'true');
  assert.match(toggle.textContent, /Hidden \(1\).*1 with data/);
});

test('an off box with no data stays out of the page; with data it waits in More boxes', async () => {
  const off = { version: 2, right: ['allergies'], boxes: { allergies: { mode: 'off' } } };
  const empty = await startShell({ status: 'EMPTY', items: [] }, undefined, { layout: off });
  assert.equal(empty.card, undefined, 'no card anywhere in the page');
  assert.equal(empty.$('cs-drawer').hidden, true);
  const withData = await startShell(OK_JSON, undefined, { layout: off });
  assert.equal(withData.card.parentNode, withData.$('cs-hidden-body'));
});

test('a NO_ACCESS block stays visible and is announced', async () => {
  const { $, card } = await startShell({ status: 'NO_ACCESS', items: [] });
  assert.equal(card.getAttribute('data-state'), 'NO_ACCESS');
  assert.equal(card.parentNode, $('cs-right'));
  assert.equal($('cs-announcer').textContent, 'Allergies: no access');
});

test('a render that throws ends in ERROR with the error message and an announcement', async () => {
  const { $, card } = await startShell(OK_JSON, {
    render() { throw new Error('boom'); }
  });
  assert.equal(card.getAttribute('data-state'), 'ERROR');
  assert.equal(card.parentNode, $('cs-right'));
  assert.equal(byClass(card, 'cs-block-body')[0].textContent, I18N.msgError);
  assert.equal(card.hasAttribute('aria-busy'), false);
  assert.equal($('cs-announcer').textContent, 'Allergies: could not be loaded');
});

test('a load that rejects ends in ERROR too', async () => {
  const { $, card } = await startShell(null, { load: () => Promise.reject(new Error('x')) });
  assert.equal(card.getAttribute('data-state'), 'ERROR');
  assert.equal($('cs-announcer').textContent, 'Allergies: could not be loaded');
});

test('card bodies are not live regions; the page announcer is the only one', async () => {
  const { doc, card } = await startShell(OK_JSON);
  [card].concat(byClass(card, 'cs-block-body')).forEach((n) => {
    assert.equal(n.getAttribute('aria-live'), null);
    assert.equal(n.getAttribute('role'), null);
  });
  const live = descendants(doc.body).filter((n) => n.getAttribute('aria-live'));
  assert.deepEqual(live.map((n) => n.id), ['cs-announcer']);
});

test('opening the hidden panel focuses its title; Esc closes it and returns focus to the toggle', async () => {
  const { doc, $ } = await startShell({ status: 'EMPTY', items: [] });
  const toggle = $('cs-hidden-toggle');
  const panel = $('cs-hidden-panel');
  toggle.focus();
  toggle.click();
  assert.equal(panel.hidden, false);
  assert.equal(toggle.getAttribute('aria-expanded'), 'true');
  assert.equal(doc.activeElement, $('cs-hidden-title'));

  doc.dispatch('keydown', { key: 'Escape' });
  assert.equal(panel.hidden, true);
  assert.equal(toggle.getAttribute('aria-expanded'), 'false');
  assert.equal(doc.activeElement, toggle);
});

test('the Close button closes the panel and returns focus to the toggle', async () => {
  const { doc, $ } = await startShell({ status: 'EMPTY', items: [] });
  const toggle = $('cs-hidden-toggle');
  toggle.click();
  $('cs-hidden-close').focus();
  $('cs-hidden-close').click();
  assert.equal($('cs-hidden-panel').hidden, true);
  assert.equal(doc.activeElement, toggle);
});

test('closing the panel with the toggle itself keeps focus on the toggle', async () => {
  const { doc, $ } = await startShell({ status: 'EMPTY', items: [] });
  const toggle = $('cs-hidden-toggle');
  toggle.click();
  toggle.focus();
  toggle.click();
  assert.equal($('cs-hidden-panel').hidden, true);
  assert.equal(toggle.getAttribute('aria-expanded'), 'false');
  assert.equal(doc.activeElement, toggle);
});

test('shell source uses no innerHTML-style sinks (secondary static check)', () => {
  const source = fs.readFileSync(SHELL_PATH, 'utf8');
  ['innerHTML', 'outerHTML', 'insertAdjacentHTML', 'document.write'].forEach((sink) => {
    assert.ok(!source.includes(sink), `source must not use ${sink}`);
  });
});

test('chartspace.css opens with the CARLOS /** header and uses a 3px focus ring', () => {
  const css = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'css', 'chartspace.css'), 'utf8');
  assert.ok(css.startsWith('/**\n * Copyright (c) 2026 CARLOS Contributors.'), 'license header opens with /**');
  assert.match(css, /outline: 3px solid #0b5ed7; outline-offset: 2px;/);
  assert.ok(!/outline: 2px solid/.test(css));
});

/** n allergy rows: enough to test a box that shows everything and one that has more. */
function allergies(n) {
  return { status: 'OK', items: Array.from({ length: n }, (_, i) => ({ description: 'FAKE-allergen ' + i, severityCode: '1' })) };
}
const byText = (node, cls) => byClass(node, cls).map((n) => n.textContent);

test('a box with more rows than it shows says "6 of 8" in a header button and reserves its closed height', async () => {
  const { doc, card } = await startShell(allergies(8));
  assert.match(card.className, /\bis-sized\b/);
  assert.match(card.className, /\bhas-more\b/);
  assert.equal(card.getAttribute('style'), '--rows: 6');
  assert.equal(byClass(card, 'cs-block-count')[0].hidden, true);
  const more = byClass(card, 'cs-more')[0];
  assert.equal(more.hidden, false);
  assert.ok(byClass(card, 'cs-block-head')[0].contains(more), 'the control sits in the header, not in an extra row');
  assert.deepEqual(byText(more, 'cs-when-closed'), ['6 of 8']);
  assert.deepEqual(byText(more, 'cs-when-open'), ['8']);
  assert.equal(more.getAttribute('aria-label'), 'Showing 6 of 8. 2 more, hover or click to see all');
  assert.match(doc.body.className, /\bcs-hover-expand\b/);
});

test('a box that shows everything has a plain count and no "more" button', async () => {
  const { card } = await startShell(allergies(2));
  assert.match(card.className, /\bis-sized\b/);
  assert.doesNotMatch(card.className, /has-more/);
  assert.equal(card.getAttribute('style'), '--rows: 2');
  const count = byClass(card, 'cs-block-count')[0];
  assert.equal(count.hidden, false);
  assert.equal(count.textContent, '2');
  assert.equal(byClass(card, 'cs-more')[0].hidden, true);
});

test('the "more" button pins the box open and closes it again', async () => {
  const { card } = await startShell(allergies(8));
  const more = byClass(card, 'cs-more')[0];
  more.click();
  assert.match(card.className, /\bis-open\b/);
  assert.equal(more.getAttribute('aria-expanded'), 'true');
  assert.deepEqual(byText(more, 'cs-when-open'), ['Show less']);
  more.click();
  assert.doesNotMatch(card.className, /is-open/);
  assert.equal(more.getAttribute('aria-expanded'), 'false');
});

test('with hover turned off the page has no hover class and the button says to click', async () => {
  const { doc, card } = await startShell(allergies(8), undefined, { expandOnHover: false });
  assert.doesNotMatch(doc.body.className, /cs-hover-expand/);
  assert.equal(byClass(card, 'cs-more')[0].getAttribute('title'), '2 more, click to see all');
});

test('an EMPTY box keeps its natural height: no reserved size, count or "more" button', async () => {
  const { card } = await startShell({ status: 'EMPTY', items: [] });
  assert.doesNotMatch(card.className, /is-sized/);
  assert.equal(card.getAttribute('style'), null);
  assert.equal(byClass(card, 'cs-block-count')[0].hidden, true);
  assert.equal(byClass(card, 'cs-more')[0].hidden, true);
});

test('allocateRows gives every box a row, then shares the rest in turn, never past a box\'s own rows', () => {
  global.window = { document: new FakeDocument() };
  delete require.cache[require.resolve(SHELL_PATH)];
  try {
    require(SHELL_PATH);
    const allocate = global.window.ChartSpace.allocateRows;
    // A short box shows everything; the long ones split the rest evenly.
    assert.deepEqual(allocate([3, 81, 256, 0], 20), [3, 9, 8, 0]);
    // Room for everything: every box shows all its rows.
    assert.deepEqual(allocate([2, 5], 100), [2, 5]);
    // Less room than boxes: still one row each, the column then scrolls.
    assert.deepEqual(allocate([10, 10, 10], 2), [1, 1, 1]);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(SHELL_PATH)];
  }
});

test('openPlacement opens down when it fits, moves up just enough near the bottom, and caps rows at the window', () => {
  global.window = { document: new FakeDocument() };
  delete require.cache[require.resolve(SHELL_PATH)];
  try {
    require(SHELL_PATH);
    const place = global.window.ChartSpace.openPlacement;
    // Room below: no shift (box 100..100+18+20*18=478, window 30..946).
    assert.deepEqual(place(100, 18, 18, 81, 20, 30, 946), { rows: 20, shift: 0 });
    // Near the bottom: moves up by exactly the overflow (800+18+360=1178, 1178-946=232).
    assert.deepEqual(place(800, 18, 18, 81, 20, 30, 946), { rows: 20, shift: 232 });
    // A short window: rows capped at what fits (floor((546-30-18)/18)=27 > 20 so 20; then 10-row window).
    assert.deepEqual(place(400, 18, 18, 256, 40, 30, 246), { rows: 11, shift: 370 });
    // Never above the patient bar: the shift stops at the top of the room.
    assert.deepEqual(place(40, 18, 18, 256, 40, 30, 246).shift, 10);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(SHELL_PATH)];
  }
});
