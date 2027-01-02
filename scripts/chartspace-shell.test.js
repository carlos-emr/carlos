/* Copyright (c) 2026 CARLOS Contributors. */
/* SPDX-License-Identifier: GPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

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
  msgChanged: 'This box has changed. Reload the chart to show it.',
  announceLoaded: '{0}: {1} records',
  announceEmpty: '{0}: no records, moved to hidden sections',
  announceNoAccess: '{0}: no access',
  announceError: '{0}: could not be loaded',
  announceChanged: '{0}: changed, reload the chart',
  countOf: '{0} of {1}',
  countTitle: 'Showing {0} of {1}',
  moreHover: '{0} more, hover or click to see all',
  moreClick: '{0} more, click to see all',
  showLess: 'Show less',
  searchNoMatch: 'no match',
  searchFound: 'Found {0}',
  searchNone: 'No matches',
  searchKeepTyping: 'Keep typing',
  titles: { allergies: 'Allergies' },
  severity: { severe: 'Severe', moderate: 'Moderate', mild: 'Mild', none: 'No reaction', unknown: 'Unknown severity' }
};

/** The static frame chartSpace.jsp renders, built on the fake DOM. */
function buildPage() {
  const doc = new FakeDocument();
  const b = doc.body;
  make(doc, b, 'input', { id: 'cs-search', type: 'search' });
  make(doc, b, 'span', { id: 'cs-search-sum' });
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
async function startShell(json, overrides, initOptions, windowProps, pageSetup) {
  const doc = buildPage();
  if (pageSetup) {
    pageSetup(doc);
  }
  const fakeWindow = global.window = Object.assign({ document: doc }, windowProps);
  [SHELL_PATH, ALLERGIES_PATH].forEach((p) => delete require.cache[require.resolve(p)]);
  try {
    const real = require(ALLERGIES_PATH);
    const block = Object.assign({
      id: 'allergies',
      load: () => Promise.resolve(json),
      toViewModel: real.toViewModel,
      render: real.render
    }, overrides);
    global.window.ChartSpace = { layout, widgets: require(path.join(JS_DIR, 'chartspace-widgets.js')), blocks: { allergies: block } };
    // Anything else a test puts on window.ChartSpace (fetchBlocks), from windowProps.chartSpace.
    Object.assign(global.window.ChartSpace, (windowProps && windowProps.chartSpace) || {});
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
  return { doc, $, card: byClass(doc.body, 'cs-block')[0], window: fakeWindow };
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

test('CARLOS Rx launches from an empty medication box for the patient whose chart is open', async () => {
  const box = { id: 'medications', load: () => Promise.resolve({ status: 'EMPTY', items: [] }),
    toViewModel: () => ({ state: 'EMPTY', items: [] }), render() {} };
  const { $, card } = await startShell(null, undefined, {
    carlosRx: true, contextPath: '/clinic', demographicNo: '47', chartContext: 'chart.123',
    layout: { version: 2, right: ['medications'] }
  }, { chartSpace: { blocks: { medications: box } } });
  assert.equal(card.parentNode, $('cs-right'));
  const link = byClass(card, 'cs-rx-link')[0];
  assert.equal(link.getAttribute('href'), '/clinic/carlosrx/prescribe?demographicNo=47&chartContext=chart.123');
  assert.equal(link.getAttribute('rel'), 'opener');
  assert.equal(link.getAttribute('target'), '_blank');
});

test('a provider who leaves CARLOS Rx off can open legacy Rx from either block', async () => {
  for (const [id, action] of [['medications', 'choosePatient'], ['allergies', 'showAllergy']]) {
    const box = { id, load: () => Promise.resolve({ status: 'EMPTY', items: [] }),
      toViewModel: () => ({ state: 'EMPTY', items: [] }), render() {} };
    const { card, $ } = await startShell(null, undefined, {
      carlosRx: false, chartContext: 'ctx', layout: { version: 2, right: [id] }
    }, { chartSpace: { blocks: { [id]: box } } });
    assert.equal(card.parentNode, $('cs-right'));
    const link = byClass(card, 'cs-rx-link')[0];
    assert.equal(link.getAttribute('href'), '/carlos/rx/' + action + '?demographicNo=2&chartContext=ctx');
    assert.equal(link.getAttribute('rel'), 'opener');
    assert.equal(link.textContent, 'Rx');
  }
});

test('both Rx modules paste into the matching ChartSpace editor without advancing its saved note', async () => {
  for (const route of ['rx', 'carlosrx']) {
    const { doc, window } = await startShell(OK_JSON, undefined, { carlosRx: route === 'carlosrx', chartContext: 'ctx' });
    const frame = make(doc, doc.body, 'iframe', { id: 'cs-notes-frame' });
    const elements = { demographicNo: { value: '2' }, chartContext: { value: 'ctx' } };
    const calls = [];
    frame.contentDocument = { forms: { caseManagementEntryForm: { elements } } };
    frame.contentWindow = { document: frame.contentDocument, pasteToEncounterNote(text, editor, callback, source, requireImmediate) {
      assert.equal(requireImmediate, true);
      calls.push(text);
      return true;
    } };
    const jsp = fs.readFileSync(path.join(JS_DIR, '../../WEB-INF/jsp', route, 'ViewScript2.jsp'), 'utf8');
    assert.match(jsp, new RegExp(`<carlos:script\\s+src="/js/${route}/viewScript\\.js"`));
    const script = fs.readFileSync(path.join(JS_DIR, '..', route, 'viewScript.js'), 'utf8');
    const source = script.slice(script.indexOf('    function printPaste2Parent('), script.indexOf('    function writeToEncounter('));
    assert.ok(source.includes('function printPaste2Parent(') && source.includes('function matchesRxChart('));
    const win = {
      parent: { opener: window }, notesConflict: false, hasPreview: true, isReprint: false,
      faxQueued: false, faxSubmissionPending: false, faxSubmissionUncertain: false, faxPreviewReloading: false,
      frames: { preview: { document: { getElementById: () => ({}) } } },
      alert: () => calls.push('refused')
    };
    const state = {
      document: doc, window: win, config: {}, msgs: { msgNoteRefused: 'refused', msgNoteDraft: 'draft' },
      viewScriptDemographicNo: '2', viewScriptChartContext: 'ctx',
      matchesFaxPreview: () => true,
      printIframe: () => calls.push('print'), writeToEncounter: () => calls.push('server append')
    };
    vm.runInNewContext(source, state);
    const print = () => state.printPaste2Parent(true, false, true, 'prescription');
    assert.equal(await print(), true);
    assert.match(calls.shift(), /prescription/);
    assert.deepEqual(calls.splice(0), ['print']);
    elements.chartContext.value = 'different';
    assert.equal(await print(), false);
    elements.chartContext.value = 'ctx';
    elements.demographicNo.value = '3';
    assert.equal(await print(), false);
    elements.demographicNo.value = '2';
    frame.contentWindow.pasteToEncounterNote = () => false;
    assert.equal(await print(), false);
    frame.contentDocument = null;
    assert.equal(await print(), false);
    assert.deepEqual(calls, ['refused', 'refused', 'refused', 'refused']);
    assert.equal(win.faxPasteCanRetry, true);
  }
});

test('CARLOS Rx offers allergies only on successful patient reads, after personal opt-in', async () => {
  for (const json of [OK_JSON, { status: 'EMPTY', items: [] }]) {
    const { card, $ } = await startShell(json, undefined, { carlosRx: true });
    assert.equal(card.parentNode, $('cs-right'));
    assert.equal(byClass(card, 'cs-rx-link')[0].getAttribute('href'), '/carlos/carlosrx/allergies?demographicNo=2');
  }
  for (const [json, options] of [[OK_JSON, {}], [OK_JSON, { carlosRx: true, template: { sample: 'test' } }],
    [{ status: 'NO_ACCESS' }, { carlosRx: true }], [{ status: 'ERROR' }, { carlosRx: true }]]) {
    const { doc } = await startShell(json, undefined, options);
    assert.equal(byClass(doc.body, 'cs-rx-link').length, 0);
  }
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
  assert.equal(chip.getAttribute('draggable'), null, 'not draggable while the layout editor is off');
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

test('a tucked or off box that fails to load waits in More boxes marked as failed, never as empty', async () => {
  for (const mode of ['tuck', 'off']) {
    const layoutWith = { version: 2, right: ['allergies'], boxes: { allergies: { mode } } };
    const { $, card } = await startShell({ status: 'ERROR', items: [] }, undefined, { layout: layoutWith });
    assert.equal(card.parentNode, $('cs-hidden-body'), mode + ': kept in More boxes');
    const chip = byClass($('cs-drawer-chips'), 'cs-chip')[0];
    assert.ok(chip.className.split(' ').includes('has-error'), mode + ': not styled as empty');
    assert.equal(chip.getAttribute('aria-label'), 'Allergies: This section could not be loaded');
  }
});

test('a tucked box the provider may not read is marked in More boxes with its own wording', async () => {
  const layoutWith = { version: 2, right: ['allergies'], boxes: { allergies: { mode: 'tuck' } } };
  const { $ } = await startShell({ status: 'NO_ACCESS', items: [] }, undefined, { layout: layoutWith });
  const chip = byClass($('cs-drawer-chips'), 'cs-chip')[0];
  assert.ok(chip.className.split(' ').includes('has-error'), 'not styled as empty');
  assert.equal(chip.getAttribute('aria-label'), 'Allergies: You do not have access to this section');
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
  const { doc, card } = await startShell(allergies(8), undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 6 } } } });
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

test('a box\'s closed height is set on its own, leaving where an open box was placed', async () => {
  const { card } = await startShell(allergies(8), undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 6 } } } }, undefined, (doc) => {
      const create = doc.createElement.bind(doc);
      doc.createElement = (tag) => {
        const node = create(tag);
        if (tag === 'article') {
          node.style = { props: { '--cs-shift': '-40px' }, setProperty(name, value) { this.props[name] = value; } };
        }
        return node;
      };
    });
  assert.equal(card.style.props['--rows'], '6');
  assert.equal(card.style.props['--cs-shift'], '-40px', 'a whole style attribute would have dropped it');
  assert.equal(card.getAttribute('style'), null);
});

test('Allergies has no limit by default: every row shows and nothing needs opening', async () => {
  const { card } = await startShell(allergies(12));
  assert.doesNotMatch(card.className, /has-more/);
  assert.equal(card.getAttribute('style'), '--rows: 12');
  assert.equal(byClass(card, 'cs-block-count')[0].textContent, '12');
});

test('a box set to rows 0 has no limit', async () => {
  const { card } = await startShell(allergies(9), undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 0 } } } });
  assert.equal(card.getAttribute('style'), '--rows: 9');
});

test('rowLimit: 0 or a default-no-limit box is Infinity, a number is kept, else the page default', () => {
  assert.equal(layout.rowLimit('labs', 0), Infinity);
  assert.equal(layout.rowLimit('allergies', undefined), Infinity);
  assert.equal(layout.rowLimit('allergies', 4), 4);
  assert.equal(layout.rowLimit('labs', undefined), 0);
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
  const { card } = await startShell(allergies(8), undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 6 } } } });
  const more = byClass(card, 'cs-more')[0];
  more.click();
  assert.match(card.className, /\bis-open\b/);
  assert.equal(more.getAttribute('aria-expanded'), 'true');
  assert.deepEqual(byText(more, 'cs-when-open'), ['Show less']);
  more.click();
  assert.doesNotMatch(card.className, /is-open/);
  assert.equal(more.getAttribute('aria-expanded'), 'false');
});

test('"Show less" keeps the box closed against the hover and focus it was pressed with, until each leaves', async () => {
  const { doc, card } = await startShell(allergies(8), undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 6 } } } });
  const more = byClass(card, 'cs-more')[0];
  const head = byClass(card, 'cs-block-head')[0];
  head.dispatch('mouseenter');
  card.dispatch('focusin', { relatedTarget: doc.body });
  more.focus();
  more.click();
  more.click();
  assert.match(card.className, /\bis-shut-hover\b/);
  assert.match(card.className, /\bis-shut-focus\b/);
  assert.equal(more.getAttribute('aria-expanded'), 'false');
  card.dispatch('mouseleave');
  assert.doesNotMatch(card.className, /is-shut-hover/, 'the pointer has left: its next visit opens the box');
  assert.match(card.className, /\bis-shut-focus\b/, 'the focus is still on the button: still closed');
  head.dispatch('mouseenter');
  card.dispatch('focusout', { relatedTarget: doc.body });
  assert.doesNotMatch(card.className, /is-shut/);

  more.focus();
  more.click();
  more.click();
  card.dispatch('focusout', { relatedTarget: null });
  assert.match(card.className, /\bis-shut-hover\b/, 'the pointer is still over it');
  card.dispatch('mouseleave');
  assert.doesNotMatch(card.className, /is-shut/);
});

test('a "Show less" pressed without moving the focus ends with the pointer, and a new focus entry opens the box', async () => {
  const { doc, card } = await startShell(allergies(8), undefined,
    { layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 6 } } } });
  const more = byClass(card, 'cs-more')[0];
  more.click();
  more.click();
  card.dispatch('mouseleave');
  assert.doesNotMatch(card.className, /is-shut/, 'the focus was never inside');
  more.focus();
  more.click();
  more.click();
  card.dispatch('focusout', { relatedTarget: doc.body });
  assert.doesNotMatch(card.className, /is-shut/, 'no pointer over it either');
});

test('with hover turned off the page has no hover class and the button says to click', async () => {
  const { doc, card } = await startShell(allergies(8), undefined,
    { expandOnHover: false, layout: { version: 2, right: ['allergies'], boxes: { allergies: { rows: 6 } } } });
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

/** A window whose timers run at once, so a search runs on the input event itself. */
const NOW = { setTimeout: (fn) => fn(), clearTimeout: () => {} };
const SEARCH_PATH = path.join(JS_DIR, 'chartspace-search.js');

/** startShell with the search module loaded, as chartSpace.jsp loads it. */
async function startSearchShell(initOptions) {
  const search = require(SEARCH_PATH);
  // The shell reads window.ChartSpace.search; startShell builds window.ChartSpace, so add it there.
  return startShell(OK_JSON, {
    load() {
      global.window.ChartSpace.search = search;
      return Promise.resolve(OK_JSON);
    }
  }, initOptions, NOW);
}

function type(field, value) {
  field.value = value;
  field.dispatch('input');
}

function rowsOf(card) {
  return descendants(card).filter((n) => n.tagName === 'LI');
}

test('search hides the rows that miss, marks the match and sums it up next to the field', async () => {
  const { $, card } = await startSearchShell();
  type($('cs-search'), 'hives');
  assert.deepEqual(rowsOf(card).map((r) => r.hidden), [false, true]);
  assert.equal(byClass(card, 'cs-hit')[0].textContent, 'Hives');
  assert.equal($('cs-search-sum').textContent, 'Found 1');
  assert.doesNotMatch(card.className, /is-nomatch/);
});

test('a box that settles during a search adds its matches to the summary', async () => {
  const search = require(SEARCH_PATH);
  let answer = null;
  const { $ } = await startShell(null, {
    load() {
      global.window.ChartSpace.search = search;
      return new Promise((resolve) => { answer = resolve; });
    }
  }, undefined, NOW);
  type($('cs-search'), 'hives');
  assert.equal($('cs-search-sum').textContent, 'No matches', 'nothing loaded yet');
  answer(OK_JSON);
  await settleAll();
  assert.equal($('cs-search-sum').textContent, 'Found 1');
});

test('search shrinks a box with nothing matching to its title bar and keeps it in its column', async () => {
  const { $, card } = await startSearchShell();
  type($('cs-search'), 'zzz');
  assert.match(card.className, /is-nomatch/);
  assert.equal(card.parentNode, $('cs-right'));
  assert.equal($('cs-search-sum').textContent, 'No matches');
  type($('cs-search'), 'z');
  assert.doesNotMatch(card.className, /is-nomatch/, 'one character is not a search');
  assert.equal($('cs-search-sum').textContent, 'Keep typing');
});

test('search brings a tucked box with matches back into its column, and only while searching', async () => {
  const { $, card } = await startSearchShell({
    layout: { version: 2, top: [], left: [], right: ['allergies'], boxes: { allergies: { mode: 'tuck' } } }
  });
  assert.equal(card.parentNode, $('cs-hidden-body'));
  type($('cs-search'), 'latex');
  assert.equal(card.parentNode, $('cs-right'));
  type($('cs-search'), '');
  assert.equal(card.parentNode, $('cs-hidden-body'));
});

test('Escape in the field empties it and shows every row again; on an empty field it does nothing more', async () => {
  const { $, card } = await startSearchShell();
  const field = $('cs-search');
  type(field, 'zzz');
  const event = field.dispatch('keydown', { key: 'Escape' });
  assert.equal(event.defaultPrevented, true, 'the More boxes panel leaves this Escape alone');
  assert.equal(field.value, '');
  assert.deepEqual(rowsOf(card).map((r) => r.hidden), [false, false]);
  assert.equal(byClass(card, 'cs-hit').length, 0);
  assert.equal($('cs-search-sum').textContent, '');
});

test('"/" jumps to the search field, but not while typing in another field', async () => {
  const { doc, $ } = await startSearchShell();
  doc.dispatch('keydown', { key: '/', target: doc.body });
  assert.equal(doc.activeElement, $('cs-search'));
  const other = make(doc, doc.body, 'textarea');
  other.focus();
  const typed = doc.dispatch('keydown', { key: '/', target: other });
  assert.equal(typed.defaultPrevented, false);
  assert.equal(doc.activeElement, other);
});

/** A fake BroadcastChannel registry and timers the test runs by hand. */
function refreshWindow() {
  const channels = {};
  const timers = [];
  class FakeChannel {
    constructor(name) {
      this.name = name;
      channels[name] = this;
    }
  }
  return {
    channels,
    flush() {
      while (timers.some(Boolean)) {
        // Keep IDs unique so clearing a previous refresh cannot cancel a sibling.
        const pending = timers.filter(Boolean);
        timers.fill(null);
        pending.forEach((fn) => fn());
      }
    },
    props: {
      BroadcastChannel: FakeChannel,
      setTimeout: (fn) => timers.push(fn),
      clearTimeout: (n) => { if (n) { timers[n - 1] = null; } }
    }
  };
}

const settleAll = async () => {
  for (let i = 0; i < 6; i++) {
    await new Promise((resolve) => setImmediate(resolve));
  }
};

/** Starts the shell with a load that answers from a queue the test controls. */
async function startRefreshShell(legacyBoxes) {
  const win = refreshWindow();
  const answers = [];
  let calls = 0;
  const shell = await startShell(null, {
    load() {
      calls++;
      if (calls === 1) {
        return Promise.resolve(OK_JSON);
      }
      return new Promise((resolve) => answers.push(resolve));
    }
  }, { legacyBoxes: legacyBoxes || { allergies: 'allergies', tickler: 'allergies' } }, win.props);
  return Object.assign(shell, { win, answers, calls: () => calls });
}

const fakeAllergies = (n) => ({ status: 'OK', items: Array.from({ length: n }, (_, i) => ({ description: 'FAKE-' + i, severityCode: '1' })) });

test('a box another window changed reloads alone, keeps its rows meanwhile and is outlined after', async () => {
  const shell = await startRefreshShell();
  const channel = shell.win.channels.carlos_chart_refresh_2;
  channel.onmessage({ data: { nav: 'allergies' } });
  shell.win.flush();
  await settleAll();
  assert.equal(shell.calls(), 2);
  assert.equal(shell.card.getAttribute('data-refresh'), 'loading');
  assert.equal(descendants(shell.card).filter((n) => n.tagName === 'LI').length, 2, 'old rows stay while loading');
  shell.answers[0](fakeAllergies(3));
  await settleAll();
  assert.equal(descendants(shell.card).filter((n) => n.tagName === 'LI').length, 3);
  assert.equal(shell.card.getAttribute('data-refresh'), 'done');
  shell.win.flush();
  assert.equal(shell.card.hasAttribute('data-refresh'), false, 'the outline goes after a moment');
});

test('an answer to an older refresh never replaces a newer one', async () => {
  const shell = await startRefreshShell();
  const channel = shell.win.channels.carlos_chart_refresh_2;
  channel.onmessage({ data: { block: 'allergies' } });
  shell.win.flush();
  await settleAll();
  channel.onmessage({ data: { block: 'allergies' } });
  shell.win.flush();
  await settleAll();
  assert.equal(shell.calls(), 3);
  shell.answers[1](fakeAllergies(1));
  await settleAll();
  shell.answers[0](fakeAllergies(5));
  await settleAll();
  assert.equal(descendants(shell.card).filter((n) => n.tagName === 'LI').length, 1);
});

test('two messages for one change reload the box once, and the Tickler channel counts', async () => {
  const shell = await startRefreshShell();
  shell.win.channels.carlos_tickler_refresh_2.onmessage({ data: 'refresh' });
  shell.win.channels.carlos_chart_refresh_2.onmessage({ data: { nav: 'tickler' } });
  shell.win.flush();
  await settleAll();
  assert.equal(shell.calls(), 2);
});

test('a refresh for an unknown or inherited name, or a malformed message, loads nothing', async () => {
  const shell = await startRefreshShell();
  const channel = shell.win.channels.carlos_chart_refresh_2;
  [{ nav: 'constructor' }, { nav: 'Rx' }, { block: 'toString' }, { block: 'labs' }, 'refresh', null, { nav: 7 }]
    .forEach((data) => channel.onmessage({ data }));
  shell.win.channels.carlos_tickler_refresh_2.onmessage({ data: { action: 'other' } });
  shell.win.flush();
  await settleAll();
  assert.equal(shell.calls(), 1);
});

test('a legacy popup opened from ChartSpace reloads a box through opener.reloadNav', async () => {
  const shell = await startRefreshShell();
  shell.window.reloadNav('allergies');
  shell.win.flush();
  await settleAll();
  assert.equal(shell.calls(), 2);
});

test('returning from either Rx link reloads both allergies and medications', async () => {
  const win = refreshWindow();
  const listeners = {};
  win.props.addEventListener = (type, fn) => { (listeners[type] = listeners[type] || []).push(fn); };
  const loads = { allergies: 0, medications: 0 };
  const blocks = {};
  for (const id of Object.keys(loads)) {
    blocks[id] = {
      id,
      load() { loads[id]++; return Promise.resolve({ state: 'EMPTY', items: [] }); },
      toViewModel: answer => answer,
      render() {}
    };
  }
  const { doc } = await startShell(null, undefined, {
    carlosRx: true, layout: { version: 2, right: Object.keys(blocks) }
  }, { ...win.props, chartSpace: { blocks } });
  const links = byClass(doc.body, 'cs-rx-link');
  assert.equal(links.length, 2);
  for (const [index, link] of links.entries()) {
    doc.dispatch('click', { target: link });
    listeners.focus.forEach(fn => fn({ type: 'focus' }));
    win.flush();
    await settleAll();
    assert.deepEqual(loads, { allergies: index + 2, medications: index + 2 });
  }
  // A prescriber can consult the chart before saving or open Rx via a middle click.
  // Exercise both modules without relying on an opener or another click on the chart.
  let expected = 3;
  for (const directory of ['carlosrx/js', 'share/javascript']) {
    const events = {};
    const tab = {
      addEventListener(name, fn) {
        assert.equal(events[name], undefined, 'initialize refresh once per tab');
        events[name] = fn;
      },
      BroadcastChannel: class {
        constructor(name) { this.listener = win.channels[name]; }
        postMessage(data) { this.listener?.onmessage({ data }); }
        close() {}
      }
    };
    tab.top = tab;
    const context = require(path.join(JS_DIR, '../..', directory, 'rx-patient-context.js'));
    context.create('2').install(tab);
    context.create('2').install(tab);
    for (const trigger of ['blur', 'blur', 'pagehide']) {
      events[trigger]();
      win.flush();
      await settleAll();
      expected++;
      assert.deepEqual(loads, { allergies: expected, medications: expected });
    }
    context.create('3').install(tab);
    events.blur();
    win.flush();
    await settleAll();
    assert.deepEqual(loads, { allergies: expected, medications: expected }, 'different patient');
  }
});

test('a box whose row link opened a new window reloads once when the chart has the focus again', async () => {
  const win = refreshWindow();
  const listeners = {};
  win.props.addEventListener = (type, fn) => { (listeners[type] = listeners[type] || []).push(fn); };
  const answers = [];
  let calls = 0;
  const shell = await startShell(null, {
    load() {
      calls++;
      return calls === 1 ? Promise.resolve(OK_JSON) : new Promise((resolve) => answers.push(resolve));
    },
    render(body) {
      make(body.ownerDocument, body, 'a', { id: 'cs-test-row-link', target: '_blank' });
    }
  }, undefined, win.props);
  const focus = () => (listeners.focus || []).forEach((fn) => fn({ type: 'focus' }));
  const link = shell.$('cs-test-row-link');
  assert.ok(link, 'the block drew its row link');
  focus();
  win.flush();
  await settleAll();
  assert.equal(calls, 1, 'focus alone reloads nothing');
  shell.doc.dispatch('click', { target: link });
  shell.doc.dispatch('click', { target: link });
  shell.doc.dispatch('click', { target: shell.card });
  focus();
  win.flush();
  await settleAll();
  assert.equal(calls, 2, 'the box reloads once for both clicks');
  focus();
  win.flush();
  await settleAll();
  assert.equal(calls, 2, 'a later focus with no link followed reloads nothing');
});

test('a More boxes chip is draggable only while the layout editor is on', async () => {
  const layout = { version: 2, right: ['allergies'], boxes: { allergies: { mode: 'tuck' } } };
  const editing = await startShell(OK_JSON, undefined, { layout, canEdit: true }, undefined,
    (doc) => { doc.body.className = 'cs-page cs-editing'; });
  assert.equal(byClass(editing.$('cs-drawer-chips'), 'cs-chip')[0].getAttribute('draggable'), 'true');
  const reader = await startShell(OK_JSON, undefined, { layout, canEdit: false }, undefined,
    (doc) => { doc.body.className = 'cs-page cs-editing'; });
  assert.equal(byClass(reader.$('cs-drawer-chips'), 'cs-chip')[0].getAttribute('draggable'), null,
    'never without the right to edit');
});

test('the first load asks for a batchable block with others through fetchBlocks, not on its own', async () => {
  const asked = [];
  const { card } = await startShell(null, {
    batchable: true,
    load: () => { throw new Error('a batchable block is not loaded alone on the first load'); }
  }, null, {
    chartSpace: {
      fetchBlocks: (contextPath, ids, demographicNo) => {
        asked.push([contextPath, ids, demographicNo]);
        return Promise.resolve({ allergies: OK_JSON });
      }
    }
  });
  assert.deepEqual(asked, [['/carlos', ['allergies'], '2']]);
  assert.equal(card.getAttribute('data-state'), 'OK');
});

test('a block a batch answers with an error, or a batch that fails, shows its error state', async () => {
  const { card } = await startShell(null, { batchable: true }, null, {
    chartSpace: { fetchBlocks: () => Promise.reject(new Error('x')) }
  });
  assert.equal(card.getAttribute('data-state'), 'ERROR');
});

/** The page's columns as chartSpace.jsp has them: More boxes at the end of the right column. */
function withColumns(editing) {
  return (doc) => {
    doc.body.className = 'cs-page' + (editing ? ' cs-editing' : '');
    const grid = make(doc, doc.body, 'div', { id: 'cs-layout' });
    const left = make(doc, grid, 'aside', {});
    const main = make(doc, grid, 'main', {});
    const right = make(doc, grid, 'aside', {});
    left.appendChild(doc.getElementById('cs-left'));
    main.appendChild(doc.getElementById('cs-top'));
    right.appendChild(doc.getElementById('cs-right'));
    right.appendChild(doc.getElementById('cs-drawer'));
  };
}

test('a side column shows when it has boxes or the layout is edited, and never when switched off', async () => {
  const placed = { version: 2, right: ['allergies'] };
  const reading = await startShell(OK_JSON, undefined, { layout: placed, canEdit: true }, undefined, withColumns(false));
  assert.equal(reading.$('cs-layout').getAttribute('data-empty-left'), 'true', 'an empty column gives its width away');
  assert.equal(reading.$('cs-layout').getAttribute('data-empty-right'), 'false');
  const editing = await startShell(OK_JSON, undefined, { layout: placed, canEdit: true }, undefined, withColumns(true));
  assert.equal(editing.$('cs-layout').getAttribute('data-empty-left'), 'false', 'while editing, a place to drop a box');

  const rightOff = { version: 2, right: ['allergies'], sizes: { rightColumn: false } };
  const off = await startShell(OK_JSON, undefined, { layout: rightOff, canEdit: true }, undefined, withColumns(true));
  assert.equal(off.$('cs-layout').getAttribute('data-empty-right'), 'true', 'off, even while editing');
  assert.equal(off.$('cs-drawer').hidden, false, 'its box waits in More boxes');
  assert.equal(off.$('cs-drawer').parentNode, off.$('cs-left').parentNode, 'More boxes moves to the left column');
  assert.equal(off.$('cs-layout').getAttribute('data-empty-left'), 'false');

  const bothOff = { version: 2, right: ['allergies'], sizes: { leftColumn: false, rightColumn: false } };
  const none = await startShell(OK_JSON, undefined, { layout: bothOff, canEdit: true }, undefined, withColumns(false));
  assert.equal(none.$('cs-drawer').parentNode, none.$('cs-top').parentNode, 'above the notes when both are off');
  assert.equal(none.$('cs-top').nextSibling, none.$('cs-drawer'));
});

test('opening More boxes, or pointing at it, leaves it at the end of its column', async () => {
  const shell = await startShell({ status: 'EMPTY', items: [] }, undefined,
    { layout: { version: 2, right: ['allergies'] }, canEdit: true }, undefined, withColumns(false));
  const drawer = shell.$('cs-drawer');
  const column = shell.$('cs-right').parentNode;
  assert.equal(drawer.parentNode, column);
  drawer.dispatch('mouseenter');
  assert.equal(drawer.parentNode, column, 'the pointer only measures the window');
  shell.$('cs-hidden-toggle').click();
  assert.equal(shell.$('cs-hidden-panel').hidden, false);
  assert.equal(drawer.parentNode, column, 'opening only measures the window');
});

/** A sessionStorage of the chart window's own. */
function fakeStorage(initial) {
  const map = new Map(Object.entries(initial || {}));
  return {
    map,
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    removeItem: (k) => map.delete(k)
  };
}

const TEMPORARY_KEY = 'chartspace.layout.temporary';
const OWN = { version: 2, right: ['allergies'] };
const MOVED = { version: 2, left: ['allergies'] };

test('a chart shows the layout kept for it alone, and forgets one kept for another patient', async () => {
  const same = fakeStorage({ [TEMPORARY_KEY]: JSON.stringify({ demographicNo: '2', layout: MOVED }) });
  const kept = await startShell(OK_JSON, undefined, { layout: OWN, canEdit: true }, { sessionStorage: same }, (doc) => {
    make(doc, doc.body, 'span', { id: 'cs-layout-temporary', hidden: true });
  });
  assert.equal(kept.card.parentNode, kept.$('cs-left'), 'the kept layout, not the saved one');
  assert.equal(kept.$('cs-layout-temporary').hidden, false, 'marked as this chart only');
  assert.equal(kept.window.ChartSpace.chartShowsSaved(), false, 'and reported as such to a template editor');

  const other = fakeStorage({ [TEMPORARY_KEY]: JSON.stringify({ demographicNo: '9', layout: MOVED }) });
  const fresh = await startShell(OK_JSON, undefined, { layout: OWN, canEdit: true }, { sessionStorage: other });
  assert.equal(fresh.card.parentNode, fresh.$('cs-right'), 'the saved layout');
  assert.equal(other.getItem(TEMPORARY_KEY), null, 'another patient opened: forgotten');
});

test('a chart applies what its template editor sends: for it alone, or saved, and offers a reload for a new widget', async () => {
  const storage = fakeStorage();
  const shell = await startShell(OK_JSON, undefined, { layout: OWN, canEdit: true }, { sessionStorage: storage }, (doc) => {
    make(doc, doc.body, 'span', { id: 'cs-layout-temporary', hidden: true });
    make(doc, doc.body, 'p', { id: 'cs-layout-reload', hidden: true });
  });
  const cs = shell.window.ChartSpace;
  assert.deepEqual(JSON.parse(cs.chartLayout()), OWN, 'the template editor starts from what the chart shows');
  assert.equal(cs.chartShowsSaved(), true);

  cs.applyLayout(JSON.stringify(MOVED), false);
  assert.equal(shell.card.parentNode, shell.$('cs-left'));
  assert.deepEqual(JSON.parse(storage.getItem(TEMPORARY_KEY)), { demographicNo: '2', layout: MOVED, widgetKeys: {}, versions: {} },
    'an editor that sends no versions leaves the kept layout based on none');
  assert.equal(shell.$('cs-layout-temporary').hidden, false);
  assert.equal(shell.$('cs-layout-reload').hidden, true, 'no new widget: no reload');
  assert.equal(cs.chartShowsSaved(), false, 'the editor is told the chart shows a layout for it alone');

  cs.applyLayout(JSON.stringify(Object.assign({}, MOVED, { widgets: { w1: { type: 'latestResult', title: 'FAKE', settings: {} } } })), true);
  assert.equal(storage.getItem(TEMPORARY_KEY), null, 'saved: nothing kept for the chart alone');
  assert.equal(cs.chartShowsSaved(), true);
  assert.equal(shell.$('cs-layout-temporary').hidden, true);
  assert.equal(shell.$('cs-layout-reload').hidden, false, 'a widget with no box yet: the page offers a reload');
  cs.applyLayout('not json', false);
  assert.equal(storage.getItem(TEMPORARY_KEY), null, 'unreadable: ignored');
});

test('a chart takes the clinic version its editor stored, keeping its layout and an unknown basis unknown', async () => {
  const storage = fakeStorage();
  const shell = await startShell(OK_JSON, undefined, { layout: OWN, canEdit: true, layoutVersions: { provider: 'v1', clinic: 'c0' } },
    { sessionStorage: storage }, (doc) => {
      make(doc, doc.body, 'span', { id: 'cs-layout-temporary', hidden: true });
      make(doc, doc.body, 'p', { id: 'cs-layout-reload', hidden: true });
    });
  const cs = shell.window.ChartSpace;
  cs.adoptClinicVersion('c1');
  assert.deepEqual(JSON.parse(cs.chartLayoutVersions()), { provider: 'v1', clinic: 'c1' });
  assert.deepEqual(JSON.parse(cs.chartLayout()), OWN, 'the layout shown is unchanged');
  assert.equal(storage.getItem(TEMPORARY_KEY), null, 'nothing kept for a saved layout');

  cs.applyLayout(JSON.stringify(MOVED), false, undefined, JSON.stringify({ provider: 'v1', clinic: 'c1' }));
  cs.adoptClinicVersion('c2');
  assert.deepEqual(JSON.parse(storage.getItem(TEMPORARY_KEY)).versions, { provider: 'v1', clinic: 'c2' },
    'a layout for this chart alone keeps the new basis through a reload');
  assert.deepEqual(JSON.parse(cs.chartLayout()), MOVED);

  cs.applyLayout(JSON.stringify(MOVED), false);
  cs.adoptClinicVersion('c3');
  assert.deepEqual(JSON.parse(cs.chartLayoutVersions()), {}, 'a basis the chart does not know stays unknown');
  cs.adoptClinicVersion(undefined);
  assert.deepEqual(JSON.parse(storage.getItem(TEMPORARY_KEY)).versions, {});
});

test('a chart offers a reload when the template editor gives a widget id to another widget', async () => {
  const stub = (id) => ({
    id,
    load: () => Promise.resolve({ status: 'EMPTY', items: [] }),
    toViewModel: () => ({ state: 'EMPTY', items: [] }),
    render: () => {}
  });
  const latest = { type: 'latestResult', title: 'FAKE', settings: { types: ['BP'] } };
  const built = Object.assign({}, OWN, { widgets: { w1: latest } });
  const shell = await startShell(OK_JSON, undefined, { layout: built, canEdit: true },
    { sessionStorage: fakeStorage(), chartSpace: { rowBlock: stub } },
    (doc) => { make(doc, doc.body, 'p', { id: 'cs-layout-reload', hidden: true }); });
  const cs = shell.window.ChartSpace;
  const reordered = { settings: { types: ['BP'] }, title: 'FAKE', type: 'latestResult' };
  cs.applyLayout(JSON.stringify(Object.assign({}, OWN, { widgets: { w1: reordered } })), false);
  assert.equal(shell.$('cs-layout-reload').hidden, true, 'the same widget, its keys in another order');
  cs.applyLayout(JSON.stringify(Object.assign({}, OWN, { widgets: { w1: { type: 'photos', title: 'FAKE', settings: {} } } })), false);
  assert.equal(shell.$('cs-layout-reload').hidden, false, 'w1 is now another widget: its box was built for the old one');
  cs.applyLayout(JSON.stringify(Object.assign({}, OWN, { widgets: { w1: Object.assign({}, latest, { settings: { types: ['WT'] } }) } })), false);
  assert.equal(shell.$('cs-layout-reload').hidden, false, 'other settings load other rows');
  cs.applyLayout(JSON.stringify(built), false);
  assert.equal(shell.$('cs-layout-reload').hidden, true);
});

/*
 * The #6446 review: the template editor reuses a free widget id, so "w1" can be Blood pressure in
 * the saved layout and Weight in a layout kept for one chart, or in a window opened before another
 * window saved a change. Each widget box must read the widget it shows. These tests use the real
 * row widget and block request, against a fake server that answers each widget by the key it was
 * issued with, as ChartSpaceWidgetResolver does (an unknown or missing key answers CHANGED).
 */
const FETCH_PATH = path.join(JS_DIR, 'chartspace-block-fetch.js');
const ROWS_PATH = path.join(JS_DIR, 'chartspace-rows.js');
const KEY_BP = 'b'.repeat(64);
const KEY_WT = 'a'.repeat(64);
const BP = { type: 'latestResult', title: 'Blood pressure', settings: { types: ['BP'] } };
const WT = { type: 'latestResult', title: 'Weight', settings: { types: ['WT'] } };
const SAVED_BP = Object.assign({}, OWN, { left: ['w1'], widgets: { w1: BP } });
const KEPT_WT = Object.assign({}, OWN, { left: ['w1'], widgets: { w1: WT } });
// As the server answers: each names the type and settings it was read for, never the title.
const ROWS = {
  [KEY_BP]: { status: 'OK', widget: { type: BP.type, settings: BP.settings },
    items: [{ title: 'FAKE-BP', value: '120/80', date: '2026-12-01', flags: [] }] },
  [KEY_WT]: { status: 'OK', widget: { type: WT.type, settings: WT.settings },
    items: [{ title: 'FAKE-WT', value: '74', date: '2026-12-02', flags: [] }] }
};

/** A block endpoint that answers each widget box from the definition its key names, never by id alone. */
function keyedServer(rows) {
  const urls = [];
  const answer = (id, keys) => (Object.prototype.hasOwnProperty.call(rows, keys[id])
    ? rows[keys[id]] : { status: 'CHANGED', items: [] });
  return {
    urls,
    fetch(url) {
      urls.push(url);
      const query = new URL(url, 'http://chart.test').searchParams;
      const keys = {};
      (query.get('keys') || '').split(',').filter(Boolean).forEach((pair) => {
        const [id, key] = pair.split(':');
        keys[id] = key;
      });
      let body;
      if (query.has('ids')) {
        body = { blocks: {} };
        query.get('ids').split(',').forEach((id) => { body.blocks[id] = answer(id, keys); });
      } else {
        body = answer(query.get('id'), keys);
      }
      return Promise.resolve({ ok: true, headers: { get: () => 'application/json' }, json: () => Promise.resolve(body) });
    }
  };
}

/** A chart whose widget boxes load through the real block request and row widget, against server. */
function startKeyedChart(server, initOptions, windowProps, pageSetup) {
  [FETCH_PATH, ROWS_PATH].forEach((p) => delete require.cache[require.resolve(p)]);
  const fetcher = require(FETCH_PATH);
  // Required once the chart's window exists: the row widget draws into the document it finds then.
  let rows = null;
  const chartSpace = {
    setWidgetKeys: fetcher.setWidgetKeys,
    fetchBlocks: (contextPath, ids, demographicNo) => fetcher.fetchBlocks(contextPath, ids, demographicNo, server.fetch),
    rowBlock: (id) => {
      rows = rows || require(ROWS_PATH);
      return Object.assign(rows.rowBlock(id), {
        load: (contextPath, demographicNo) => fetcher.fetchBlock(contextPath, id, demographicNo, server.fetch)
      });
    }
  };
  return startShell(OK_JSON, undefined, Object.assign({ canEdit: true }, initOptions),
    Object.assign({}, windowProps, { chartSpace }), (doc) => {
      make(doc, doc.body, 'span', { id: 'cs-layout-temporary', hidden: true });
      make(doc, doc.body, 'p', { id: 'cs-layout-reload', hidden: true });
      if (pageSetup) {
        pageSetup(doc);
      }
    });
}

/** What the widget box shows: its heading, and each row's value. */
function widgetBox(shell, id) {
  const card = byClass(shell.doc.body, 'cs-block').find((c) => c.getAttribute('data-block') === id);
  return {
    card,
    title: byText(card, 'cs-block-title')[0],
    values: byText(card, 'cs-row-value'),
    state: card.getAttribute('data-state'),
    message: byText(card, 'cs-state-text')[0]
  };
}

test('a partial result uses natural height and still counts its records in More boxes', async () => {
  const server = keyedServer({ [KEY_BP]: { ...ROWS[KEY_BP], incomplete: true } });
  const shell = await startKeyedChart(server, { layout: SAVED_BP, widgetKeys: { w1: KEY_BP } });
  const { card } = widgetBox(shell, 'w1');
  assert.equal(byClass(card, 'cs-state-error').length, 1);
  assert.doesNotMatch(card.className, /\bis-sized\b/);
  shell.window.ChartSpace.applyLayout(JSON.stringify({ ...SAVED_BP, boxes: { w1: { mode: 'tuck' } } }), false);
  const chip = byClass(shell.$('cs-drawer-chips'), 'cs-chip').find((el) => el.getAttribute('data-block') === 'w1');
  assert.match(chip.className, /\bhas-data\b/);
  assert.deepEqual(byText(chip, 'cs-chip-n'), ['1']);
});

test('refreshing a sized box into a partial result clears stale row clipping before fitRegion measures it', async () => {
  const manyItems = (label) => Array.from({ length: 10 }, (_, i) => ({
    title: `${label}-${i}`, value: String(100 + i), date: '2026-12-01', flags: []
  }));
  const responses = {
    [KEY_BP]: { status: 'OK', widget: { type: BP.type, settings: BP.settings }, items: manyItems('FAKE-BP') },
    [KEY_WT]: { status: 'OK', widget: { type: WT.type, settings: WT.settings }, items: manyItems('FAKE-WT') }
  };
  const server = keyedServer(responses);
  const win = refreshWindow();
  const layout = {
    version: 2,
    left: ['w1', 'w2'],
    widgets: { w1: BP, w2: WT }
  };
  let measuredClipped = false;
  const shell = await startKeyedChart(
    server,
    { layout, widgetKeys: { w1: KEY_BP, w2: KEY_WT }, legacyBoxes: { measurements: 'measurements' } },
    Object.assign({
      sessionStorage: fakeStorage(),
      innerHeight: 400,
      scrollY: 0,
      matchMedia: () => ({ matches: false }),
      getComputedStyle: () => ({ marginBottom: '0px', getPropertyValue: () => '' })
    }, win.props),
    (doc) => {
      const attachStyle = (node) => {
        const props = new Map();
        node.style = {
          setProperty(name, value) {
            props.set(name, String(value));
            node.setAttribute('style', `${name}: ${value}`);
          },
          removeProperty(name) {
            props.delete(name);
            if (props.size === 0) {
              node.removeAttribute('style');
            }
          },
          getPropertyValue(name) {
            return props.get(name) || '';
          }
        };
      };
      const origCreate = doc.createElement.bind(doc);
      doc.createElement = (tag) => {
        const node = origCreate(tag);
        attachStyle(node);
        node.querySelector = (selector) => {
          if (selector === '.cs-block-head') {
            const head = byClass(node, 'cs-block-head')[0] || null;
            if (head) head.getBoundingClientRect = () => ({ height: 30, top: 0, bottom: 30 });
            return head;
          }
          if (selector === '.cs-block-body > ul > li') {
            return { getBoundingClientRect: () => ({ height: 20, top: 0, bottom: 20 }) };
          }
          return null;
        };
        node.getBoundingClientRect = () => {
          if (node.getAttribute('data-block') === 'w1') {
            const clipped = /\bis-sized\b/.test(node.className) || node.style.getPropertyValue('--rows') !== '';
            if (clipped) {
              measuredClipped = true;
              return { height: 50, top: 0, bottom: 50 };
            }
            return { height: 230, top: 0, bottom: 230 };
          }
          return { height: 30, top: 0, bottom: 30 };
        };
        return node;
      };
      const left = doc.getElementById('cs-left');
      left.offsetParent = doc.body;
      left.getBoundingClientRect = () => ({ top: 0, bottom: 400, height: 400 });
      left.querySelector = (selector) => {
        if (selector === '.cs-block-body > ul > li') {
          return { getBoundingClientRect: () => ({ height: 20, top: 0, bottom: 20 }) };
        }
        return null;
      };
    }
  );

  const w1 = widgetBox(shell, 'w1').card;
  const w2 = widgetBox(shell, 'w2').card;
  assert.match(w1.className, /\bis-sized\b/);
  assert.notEqual(w1.style.getPropertyValue('--rows'), '');

  // Now reload w1 as an incomplete partial result; fitRegion must measure w1 unclipped.
  measuredClipped = false;
  responses[KEY_BP] = { ...responses[KEY_BP], incomplete: true };
  win.channels.carlos_chart_refresh_2.onmessage({ data: { nav: 'measurements' } });
  win.flush();
  await settleAll();

  assert.equal(measuredClipped, false, 'fitRegion must not measure stale is-sized/--rows clipping on w1');
  assert.doesNotMatch(w1.className, /\bis-sized\b/);
  assert.equal(w1.style.getPropertyValue('--rows'), '');
  // Room 400 - 10 (half row) - 230 (w1 natural height) - 30 (w2 head) = 130 => floor(130 / 20) = 6 rows.
  assert.equal(w2.style.getPropertyValue('--rows'), '6');
});

test('a reused widget id kept for this chart only shows that widget\'s label and value after the reload', async () => {
  const server = keyedServer(ROWS);
  const storage = fakeStorage();
  const before = await startKeyedChart(server, { layout: SAVED_BP, widgetKeys: { w1: KEY_BP } }, { sessionStorage: storage });
  assert.equal(widgetBox(before, 'w1').title, 'Blood pressure');
  assert.deepEqual(widgetBox(before, 'w1').values, ['120/80']);
  assert.match(server.urls[0], new RegExp('keys=w1%3A' + KEY_BP), 'the first load names the definition it was built from');

  // The template editor removed Blood pressure and added Weight, which reused w1, for this chart only.
  before.window.ChartSpace.applyLayout(JSON.stringify(KEPT_WT), false, JSON.stringify({ w1: KEY_WT }));
  assert.equal(before.$('cs-layout-reload').hidden, false, 'w1 is another widget now: the page offers a reload');
  assert.deepEqual(JSON.parse(storage.getItem(TEMPORARY_KEY)).widgetKeys, { w1: KEY_WT });

  // The reload: the server sends the saved layout (Blood pressure under w1) and its key again.
  const after = await startKeyedChart(server, { layout: SAVED_BP, widgetKeys: { w1: KEY_BP } }, { sessionStorage: storage });
  const shown = widgetBox(after, 'w1');
  assert.equal(shown.title, 'Weight');
  assert.deepEqual(shown.values, ['74'], 'Weight\'s value, not the saved Blood pressure under the same id');
  assert.match(server.urls[server.urls.length - 1], new RegExp('keys=w1%3A' + KEY_WT));
  assert.equal(after.$('cs-layout-reload').hidden, true, 'nothing more to reload');
});

test('a widget box refreshed after another window saved a widget under its id keeps its label and value', async () => {
  const server = keyedServer(ROWS);
  const win = refreshWindow();
  const shell = await startKeyedChart(server, { layout: SAVED_BP, widgetKeys: { w1: KEY_BP },
    legacyBoxes: { measurements: 'measurements' } }, Object.assign({ sessionStorage: fakeStorage() }, win.props));
  assert.deepEqual([widgetBox(shell, 'w1').title, widgetBox(shell, 'w1').values], ['Blood pressure', ['120/80']]);

  // Another window saved Weight as w1, then measurements changed: this window's boxes refresh.
  const fetched = server.urls.length;
  win.channels.carlos_chart_refresh_2.onmessage({ data: { nav: 'measurements' } });
  win.flush();
  await settleAll();
  assert.equal(server.urls.length, fetched + 1, 'the widget box was read again');
  assert.match(server.urls[fetched], new RegExp('[?&]id=w1&.*keys=w1%3A' + KEY_BP));
  assert.deepEqual([widgetBox(shell, 'w1').title, widgetBox(shell, 'w1').values], ['Blood pressure', ['120/80']],
    'the box still shows the widget it was built from, with that widget\'s value');
});

test('a widget box the server no longer has a definition for shows that it changed, and offers a reload', async () => {
  // A layout kept for this chart only, whose keys this session does not hold (it was checked in
  // an earlier session): the box shows nothing of another widget, and the kept layout is let go.
  const server = keyedServer({ [KEY_BP]: ROWS[KEY_BP] });
  const storage = fakeStorage({ [TEMPORARY_KEY]: JSON.stringify({ demographicNo: '2', layout: KEPT_WT, widgetKeys: { w1: KEY_WT } }) });
  const shell = await startKeyedChart(server, { layout: SAVED_BP, widgetKeys: { w1: KEY_BP } }, { sessionStorage: storage });
  const shown = widgetBox(shell, 'w1');
  assert.equal(shown.title, 'Weight');
  assert.equal(shown.state, 'CHANGED');
  assert.deepEqual(shown.values, [], 'no rows: never the saved Blood pressure under Weight\'s heading');
  assert.equal(shown.message, 'This box has changed. Reload the chart to show it.');
  assert.equal(shell.$('cs-layout-reload').hidden, false);
  assert.equal(storage.getItem(TEMPORARY_KEY), null, 'the reload shows the saved layout');
  assert.equal(shell.$('cs-announcer').textContent, 'Weight: changed, reload the chart');

  // A layout kept before keys were issued with it reads as changed too, rather than by id alone.
  const keyless = fakeStorage({ [TEMPORARY_KEY]: JSON.stringify({ demographicNo: '2', layout: KEPT_WT }) });
  const old = await startKeyedChart(keyedServer(ROWS), { layout: SAVED_BP, widgetKeys: { w1: KEY_BP } }, { sessionStorage: keyless });
  assert.equal(widgetBox(old, 'w1').state, 'CHANGED');
});

test('the template editor\'s script is tried again from "Edit layout" when it fails to load', async () => {
  let head = null;
  const shell = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, template: { sample: 'some', from: '' }, editorScript: '/editor.js' },
    { sessionStorage: fakeStorage() },
    (doc) => {
      head = make(doc, doc.body, 'div', {});
      doc.head = head;
      make(doc, doc.body, 'button', { id: 'cs-layout-edit' });
      make(doc, doc.body, 'p', { id: 'cs-layout-edit-failed', hidden: true });
    });
  assert.equal(head.children.length, 1, 'the template editor loads its script at once');
  head.children[0].onerror(new Error('offline'));
  await settleAll();
  assert.equal(shell.$('cs-layout-edit-failed').hidden, false, 'the failure is shown, not silent');
  shell.$('cs-layout-edit').dispatch('click');
  assert.equal(head.children.length, 2, 'the button tries again');
  assert.equal(head.children[1].src, '/editor.js');
  assert.equal(shell.$('cs-layout-edit-failed').hidden, true, 'trying again hides the message');
});

test('"Edit layout" on a chart opens the template editor in its window, and loads no editor here', async () => {
  const opened = [];
  const shell = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, templateUrl: '/carlos/encounter/chartspace/template?from=echart', editorScript: '/editor.js' },
    { sessionStorage: fakeStorage(), open: (url, name) => { opened.push([url, name]); return null; } },
    (doc) => { make(doc, doc.body, 'button', { id: 'cs-layout-edit' }); });
  shell.$('cs-layout-edit').dispatch('click');
  assert.deepEqual(opened, [['/carlos/encounter/chartspace/template?from=echart', '_blank']]);
  assert.equal(shell.window.ChartSpace.editor, undefined, 'the in-place editor is not loaded on a chart');
});

test('the template editor opened from a chart starts from what that chart shows', async () => {
  const opener = { closed: false, ChartSpace: { chartLayout: () => JSON.stringify(MOVED) } };
  const shell = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, template: { sample: 'some', from: 'echart' } }, { opener, sessionStorage: fakeStorage() });
  assert.equal(shell.card.parentNode, shell.$('cs-left'));
  const alone = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, template: { sample: 'some', from: 'echart' } }, { opener: { closed: true }, sessionStorage: fakeStorage() });
  assert.equal(alone.card.parentNode, alone.$('cs-right'), 'the chart has closed: the saved layout');
});

test('a chart keeps the versions its layout is based on, for the template editor it opens, through a reload too', async () => {
  const storage = fakeStorage();
  const shell = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, layoutVersions: { provider: 'v1', clinic: 'c1' } }, { sessionStorage: storage });
  const cs = shell.window.ChartSpace;
  assert.deepEqual(JSON.parse(cs.chartLayoutVersions()), { provider: 'v1', clinic: 'c1' }, 'the page\'s own');

  cs.applyLayout(JSON.stringify(MOVED), false, undefined, JSON.stringify({ provider: 'v1', clinic: 'c1' }));
  assert.deepEqual(JSON.parse(storage.getItem(TEMPORARY_KEY)).versions, { provider: 'v1', clinic: 'c1' },
    'a layout for this chart alone keeps the versions it was made from');
  const reloaded = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, layoutVersions: { provider: 'v2', clinic: 'c1' } }, { sessionStorage: storage });
  assert.deepEqual(JSON.parse(reloaded.window.ChartSpace.chartLayoutVersions()), { provider: 'v1', clinic: 'c1' },
    'the kept layout is still based on v1, not on the newer saved layout the page loaded');

  cs.applyLayout(JSON.stringify(OWN), true, undefined, JSON.stringify({ provider: 'v3', clinic: 'c1' }));
  assert.deepEqual(JSON.parse(cs.chartLayoutVersions()), { provider: 'v3', clinic: 'c1' }, 'saved: its versions');
});

test('the template editor opened from a chart saves against the versions of the layout that chart shows', async () => {
  let attached = null;
  const opener = { closed: false, ChartSpace: {
    chartLayout: () => JSON.stringify(MOVED),
    chartLayoutVersions: () => JSON.stringify({ provider: 'v1', clinic: 'c1' })
  } };
  await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, template: { sample: 'some', from: 'echart' }, layoutVersions: { provider: 'v2', clinic: 'c2' } },
    { opener, sessionStorage: fakeStorage(), chartSpace: { editor: { attach: (page) => { attached = page; } } } });
  assert.deepEqual(attached.layout(), MOVED);
  assert.deepEqual(attached.options.layoutVersions, { provider: 'v1', clinic: 'c1' },
    'the chart\'s versions, never those of the layout the template loaded since');
  assert.deepEqual(attached.options.savedLayoutVersions, { provider: 'v2', clinic: 'c2' }, 'which Discard goes back to');

  const older = { closed: false, ChartSpace: { chartLayout: () => JSON.stringify(MOVED) } };
  await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, template: { sample: 'some', from: 'echart' }, layoutVersions: { provider: 'v2', clinic: 'c2' } },
    { opener: older, sessionStorage: fakeStorage(), chartSpace: { editor: { attach: (page) => { attached = page; } } } });
  assert.deepEqual(attached.options.layoutVersions, {}, 'a chart that cannot say: no basis, so a save is refused, never misplaced');
});

test('a chart-only widget replacement refuses a saved result under the wrong heading after reload and refresh', async () => {
  const bp = { type: 'latestResult', title: 'Blood pressure', settings: { mtype: 'BP' } };
  const weight = { type: 'latestResult', title: 'Weight', settings: { mtype: 'WT' } };
  const layoutWith = widget => ({ version: 2, right: ['w1'], widgets: { w1: widget } });
  const storage = fakeStorage({ [TEMPORARY_KEY]: JSON.stringify({ demographicNo: '2', layout: layoutWith(weight) }) });
  const timers = refreshWindow();
  let payload = { status: 'OK', items: ['120/80'], widget: bp };
  const rowBlock = () => ({
    batchable: true, load: () => Promise.resolve(payload),
    toViewModel: json => ({ state: json.status, items: json.items }),
    render(body, vm) { body.textContent = vm.items[0]; }
  });
  const shell = await startShell(OK_JSON, undefined,
    { layout: layoutWith(bp), legacyBoxes: { measurements: 'measurements' } },
    { ...timers.props, sessionStorage: storage, chartSpace: { rowBlock, fetchBlocks: async () => ({ w1: payload }) } });
  const card = byClass(shell.doc.body, 'cs-block').find(el => el.getAttribute('data-block') === 'w1');
  assert.equal(byClass(card, 'cs-block-title')[0].textContent, 'Weight');
  assert.equal(card.getAttribute('data-state'), 'ERROR');
  assert.ok(!card.textContent.includes('120/80'));
  const refresh = async () => { shell.window.reloadNav('measurements'); timers.flush(); await settleAll(); };
  payload = { status: 'OK', items: ['74'], widget: weight };
  await refresh();
  assert.ok(card.textContent.includes('74'));
  payload = { status: 'OK', items: ['120/80'], widget: bp };
  await refresh();
  assert.equal(card.getAttribute('data-state'), 'ERROR');
  assert.ok(!card.textContent.includes('120/80') && !card.textContent.includes('74'));
});

test('returning from measurement history refreshes the box, latest result and findings together', async () => {
  const timers = refreshWindow();
  const calls = [];
  const listeners = {};
  const block = id => ({
    load: async () => { calls.push(id); return { status: 'OK', items: [id], widget: widgets[id] }; },
    toViewModel: json => ({ state: json.status, items: json.items }),
    render(body) { make(body.ownerDocument, body, 'a', { target: '_blank', className: 'history-' + id }); }
  });
  const widgets = {
    w1: { type: 'latestResult', title: 'FAKE BP' },
    w2: { type: 'findings', title: 'FAKE Findings' }
  };
  const shell = await startShell(OK_JSON, undefined, { layout: { version: 2, right: ['measurements', 'w1', 'w2'], widgets } },
    { ...timers.props, addEventListener(type, fn) { listeners[type] = fn; },
      chartSpace: { blocks: { measurements: block('measurements') }, rowBlock: block } });
  for (const origin of ['measurements', 'w1', 'w2']) {
    calls.length = 0;
    const link = byClass(shell.doc.body, 'history-' + origin)[0];
    assert.ok(link);
    shell.doc.dispatch('click', { target: link });
    listeners.focus();
    timers.flush();
    await settleAll();
    assert.deepEqual(calls.sort(), ['measurements', 'w1', 'w2']);
  }
});

test('a saved or temporary new header field loads on demand and a late answer cannot restore a removed field', async () => {
  const header = require(path.join(JS_DIR, 'chartspace-header.js'));
  const requests = [];
  let drawn = [];
  const shell = await startShell(OK_JSON, undefined, { layout: OWN, canEdit: true }, {
    sessionStorage: fakeStorage(), chartSpace: {
      header: { ...header, apply({ rows, values }) { drawn = rows.flat().filter(id => values && values[id]); } },
      fetchHeader(ctx, ids) { return new Promise(resolve => requests.push({ ids, resolve })); }
    }
  });
  const withCell = { ...OWN, header: [['name', 'dob', 'cellPhone', 'editLayout']] };
  const apply = (layout, saved) => shell.window.ChartSpace.applyLayout(JSON.stringify(layout), saved);
  apply(withCell, false);
  assert.deepEqual(requests[0].ids, ['cellPhone']);
  apply(OWN, false);
  requests[0].resolve({ cellPhone: { text: 'FAKE' } });
  await settleAll();
  assert.deepEqual(drawn, []);
  apply(withCell, true);
  requests[1].resolve({ cellPhone: { text: 'FAKE' } });
  await settleAll();
  assert.deepEqual(drawn, ['cellPhone']);
});

test('an off box whose read fails waits in More boxes saying so, on the first load and on a refresh', async () => {
  const win = refreshWindow();
  const answers = [];
  const off = { version: 2, right: ['allergies'], boxes: { allergies: { mode: 'off' } } };
  const shell = await startShell(null, {
    load: () => new Promise((resolve, reject) => answers.push({ resolve, reject }))
  }, { layout: off, legacyBoxes: { allergies: 'allergies' } }, win.props);
  const { $, doc } = shell;
  // Where the box is (null while it is out of the page), what it says, and what More boxes says.
  const seen = () => {
    const card = byClass(doc.body, 'cs-block')[0];
    return {
      where: card ? card.parentNode.id : null,
      state: card ? card.getAttribute('data-state') : null,
      drawerShown: !$('cs-drawer').hidden,
      flagsError: $('cs-hidden-toggle').textContent.includes(I18N.msgError)
    };
  };
  const reread = async (outcome) => {
    shell.window.reloadNav('allergies');
    win.flush();
    await settleAll();
    outcome(answers[answers.length - 1]);
    await settleAll();
  };
  const unavailable = { where: 'cs-hidden-body', state: 'ERROR', drawerShown: true, flagsError: true };
  const withData = { where: 'cs-hidden-body', state: 'OK', drawerShown: true, flagsError: false };

  answers[0].reject(new Error('FAKE first read failed'));
  await settleAll();
  assert.deepEqual(seen(), unavailable, 'a first read that fails is not taken for "no allergies"');
  assert.equal($('cs-announcer').textContent, 'Allergies: could not be loaded');

  await reread((a) => a.resolve(OK_JSON));
  assert.deepEqual(seen(), withData);

  await reread((a) => a.resolve({ status: 'ERROR', items: [] }));
  assert.deepEqual(seen(), unavailable, 'the recorded allergy does not vanish without a sign');
  assert.equal($('cs-announcer').textContent, 'Allergies: could not be loaded');

  await reread((a) => a.resolve(OK_JSON));
  assert.deepEqual(seen(), withData);
});

test('a notes search whose request is refused settles the summary on the failure, with no box matching', async () => {
  const NOTE_HITS_PATH = path.join(JS_DIR, 'chartspace-note-hits.js');
  const i18n = { ...I18N, searchSearching: 'Searching…', notesFailed: 'The notes could not be searched.',
    searchFoundBoth: '{0} in boxes, {1} in notes' };
  const { $ } = await startShell(OK_JSON, undefined, { i18n }, {
    ...NOW,
    URLSearchParams,
    fetch: () => Promise.reject(new TypeError('FAKE network down')),
    chartSpace: {
      search: require(SEARCH_PATH),
      // The real notes search, loaded on this page's window (it reads fetch and timers from it).
      noteHits: { attach(opts) { delete require.cache[NOTE_HITS_PATH]; return require(NOTE_HITS_PATH).attach(opts); } }
    }
  }, (doc) => {
    make(doc, doc.body, 'div', { id: 'cs-note-hits', hidden: true });
    const token = make(doc, doc.body, 'input', { name: 'CSRF-TOKEN' });
    token.value = 'FAKE-TOKEN';
    const fallback = doc.querySelector.bind(doc);
    doc.querySelector = (selector) => (selector === 'input[name="CSRF-TOKEN"]' ? token : fallback(selector));
  });
  type($('cs-search'), 'zzz');
  assert.equal($('cs-search-sum').textContent, 'Searching…', 'the notes\' answer is on its way');
  await settleAll();
  assert.equal($('cs-search-sum').textContent, 'The notes could not be searched.');
  assert.equal($('cs-note-hits').textContent, 'The notes could not be searched.');
});

test('reopening a chart editor focuses it without navigating away from an edit in progress', async () => {
  const opened = [];
  const shell = await startShell(OK_JSON, undefined,
    { layout: OWN, canEdit: true, templateUrl: '/carlos/encounter/chartspace/template?from=echart' },
    { sessionStorage: fakeStorage(), open(url, target) {
      const win = { target, closed: false, focuses: 0, focus() { this.focuses++; } };
      opened.push(win);
      return win;
    } },
    doc => make(doc, doc.body, 'button', { id: 'cs-layout-edit' }));
  const click = () => shell.$('cs-layout-edit').dispatch('click');
  click();
  click();
  assert.equal(opened.length, 1);
  assert.equal(opened[0].target, '_blank');
  assert.equal(opened[0].focuses, 2);
  opened[0].closed = true;
  click();
  assert.equal(opened.length, 2);
});

test('a missing widget renderer warns without blocking the other clinical boxes', async () => {
  const layout = { version: 2, right: ['w1', 'allergies'], widgets: { w1: { type: 'future', settings: {} } } };
  const shell = await startShell(OK_JSON, undefined, { layout }, {}, doc => {
    make(doc, doc.body, 'p', { id: 'cs-layout-unavailable' }).hidden = true;
  });
  assert.equal(shell.$('cs-layout-unavailable').hidden, false);
  assert.equal(byClass(shell.doc.body, 'cs-block').some(el => el.getAttribute('data-block') === 'allergies'), true);
  assert.equal(layout.widgets.w1.type, 'future');
});

// Run the same leave decision the notes frame uses for Exit, including its draft timer.
function encounterFrame() {
  const vm = require('node:vm');
  const source = fs.readFileSync(path.join(JS_DIR, '../newCaseManagementView.js'), 'utf8');
  const fields = { editor: { value: 'initial' }, observationDate: { value: 'today' } };
  const calls = [];
  const frame = vm.createContext({
    caseNote: 'editor', origCaseNote: 'initial', origObservationDate: 'today', noteIssuesChanged: false,
    noteSaveAwaitingConfirmation: false, heldNoteInsertions: [], noteSavingMessage: 'saving',
    closeWithoutSaveMsg: 'discard?', $: id => fields[id], alert: message => calls.push(message),
    confirm: message => { calls.push(message); return false; },
    clearAutoSaveTimer: () => calls.push('stop autosave')
  });
  vm.runInContext(source.slice(source.indexOf('    var closeWithoutSaveMsg;'),
    source.indexOf('    // Bind each newly rendered editor')), frame);
  return { frame, fields, calls };
}

async function chartNavigation() {
  const { frame, fields, calls } = encounterFrame();
  const { $ } = await startShell(OK_JSON, undefined, {}, {
    location: { reload: () => calls.push('reload') }
  }, doc => {
    const notes = make(doc, doc.body, 'iframe', { id: 'cs-notes-frame' });
    notes.contentWindow = frame;
    notes.contentDocument = {};
    make(doc, doc.body, 'a', { id: 'cs-legacy-link' });
    make(doc, doc.body, 'button', { id: 'cs-layout-reload-button' });
  });
  return { frame, fields, calls, legacy: $('cs-legacy-link'), reload: $('cs-layout-reload-button') };
}

for (const change of ['text', 'date', 'issues']) {
  test(`legacy navigation and layout reload keep unsaved ${change} changes when canceled`, async () => {
    const { frame, fields, calls, legacy, reload } = await chartNavigation();
    if (change === 'text') fields.editor.value = 'new text';
    if (change === 'date') fields.observationDate.value = 'yesterday';
    if (change === 'issues') frame.noteIssuesChanged = true;
    assert.equal(legacy.dispatch('click').defaultPrevented, true);
    reload.click();
    assert.deepEqual(calls, ['discard?', 'discard?']);
    frame.confirm = () => true;
    reload.click();
    assert.deepEqual(calls.slice(2), ['stop autosave', 'reload']);
  });
}

test('a pending save or held insertion blocks chart navigation without offering discard', async () => {
  const { frame, calls, legacy, reload } = await chartNavigation();
  frame.noteSaveAwaitingConfirmation = true;
  reload.click();
  frame.noteSaveAwaitingConfirmation = false;
  frame.heldNoteInsertions.push('pending text');
  assert.equal(legacy.dispatch('click').defaultPrevented, true);
  assert.deepEqual(calls, ['saving', 'saving']);
  frame.heldNoteInsertions.length = 0;
  assert.equal(legacy.dispatch('click').defaultPrevented, false);
  assert.deepEqual(calls.slice(2), ['stop autosave']);
});

test('opening the legacy chart in another tab keeps the draft timer running', async () => {
  const { fields, calls, legacy } = await chartNavigation();
  fields.editor.value = 'new text';
  for (const modifier of [{ ctrlKey: true }, { metaKey: true }, { shiftKey: true }, { button: 1 }]) {
    assert.equal(legacy.dispatch('click', modifier).defaultPrevented, false);
  }
  assert.deepEqual(calls, []);
});

test('declining lock transfer closes the chart and leaves the form inactive even if close is blocked', () => {
  const { frame, calls } = encounterFrame();
  const status = {};
  const form = { before: element => { form.notice = element; } };
  const batch = {
    dataset: { size: '0', maxId: '0', savedId: '0', initial: 'true', sameUser: 'true' },
    remove() {}, querySelectorAll: () => []
  };
  Object.assign(frame, {
    window: { top: { close: () => calls.push('close chart') } },
    document: { addEventListener() {}, forms: { caseManagementEntryForm: form },
      getElementById: id => id === 'autosaveTime' ? status : { value: '' }, querySelector: () => null },
    confirm: () => false, lostNoteLock: false, needToReleaseLock: true,
    draftSaveConflictMessage: 'conflict', showAutosaveStatus: state => calls.push(state),
    setTimer: () => assert.fail('no autosave without the lock'),
    setupNotes: () => assert.fail('do not start an editor after Cancel')
  });
  require('node:vm').runInContext(fs.readFileSync(path.join(JS_DIR, '../chartNotes.js'), 'utf8'), frame);
  frame.initializeNoteBatch(batch);
  assert.equal(form.inert, true);
  assert.equal(form.notice, status);
  assert.equal(frame.lostNoteLock, true);
  assert.equal(frame.needToReleaseLock, false);
  assert.deepEqual(calls, ['stop autosave', 'conflict', 'close chart']);
});

test('the add control follows the latest successful patient read, including permission loss', async () => {
  const shell = await startRefreshShell();
  const add = [{ path: '/prevention/ViewPreventionIndex?demographic_no=2' }];
  async function refresh(answer) {
    shell.window.reloadNav('allergies');
    shell.win.flush();
    await settleAll();
    shell.answers.shift()(answer);
    await settleAll();
    return byClass(shell.card, 'cs-add');
  }
  assert.equal(byClass(shell.card, 'cs-add').length, 0);
  const [link] = await refresh({ status: 'EMPTY', items: [], add });
  assert.equal(link.textContent, '+');
  assert.equal(link.getAttribute('href'), '/carlos' + add[0].path);
  assert.equal(link.getAttribute('rel'), 'noopener');
  assert.equal(shell.card.parentNode, shell.$('cs-right'));
  assert.equal((await refresh({ ...OK_JSON, add })).length, 1);
  assert.equal((await refresh({ status: 'NO_ACCESS', add })).length, 0);
  assert.equal((await refresh({ status: 'ERROR', add })).length, 0);
  assert.equal((await refresh({ ...OK_JSON, add: [{ path: '//outside.invalid' }] })).length, 0);
  assert.equal((await refresh({ status: 'EMPTY', items: [] })).length, 0);
  assert.equal(shell.card.parentNode, shell.$('cs-hidden-body'));
});

test('Rx plus uses the existing provider choice and chart context, never in the sample editor', async () => {
  const data = { status: 'EMPTY', items: [], add: [{ editor: 'rx' }] };
  for (const carlosRx of [true, false]) {
    const { card } = await startShell(data, undefined, { carlosRx, chartContext: 'test.ctx' });
    const plus = byClass(card, 'cs-add')[0];
    assert.equal(plus.getAttribute('href'), byClass(card, 'cs-rx-link')[0].getAttribute('href'));
    assert.equal(plus.getAttribute('rel'), 'opener');
    assert.match(plus.getAttribute('aria-label'), /Allergies/);
  }
  const { doc } = await startShell(data, undefined, { carlosRx: true, template: { sample: 'test' } });
  assert.equal(byClass(doc.body, 'cs-add').length, 0);
});

test('the form chooser labels choices as text and uses the patient frame duplicate check', async () => {
  const opened = [];
  const path = '/form/native?form=test&demographic_no=2&formId=new';
  const label = 'FAKE <form>';
  const block = { id: 'forms', load: async () => ({ state: 'EMPTY', items: [], add: [{ path, label }] }),
    toViewModel: answer => answer, render() {} };
  const { doc, card } = await startShell(null, undefined, {
    layout: { version: 2, right: ['forms'] }
  }, { chartSpace: { blocks: { forms: block } } }, page => {
    const frame = make(page, page.body, 'iframe', { id: 'cs-notes-frame' });
    frame.contentDocument = {};
    frame.contentWindow = { demographicNo: '2', openEncounterForm: (...args) => opened.push(args) };
    const create = page.createElement.bind(page);
    page.createElement = tag => Object.assign(create(tag), { showModal() {}, close() {} });
  });
  const button = byClass(card, 'cs-add')[0];
  assert.equal(button.getAttribute('aria-haspopup'), 'dialog');
  button.dispatch('click');
  const choice = byClass(doc.body, 'cs-option')[0];
  assert.equal(choice.textContent, label);
  assert.equal(choice.children.length, 0);
  choice.dispatch('click');
  assert.equal(opened[0][0], '/carlos' + path);
  assert.equal(opened[0][2], label);
});

test('a late notes batch leaves keyboard focus on the ChartSpace add control', () => {
  const { frame, fields, calls } = encounterFrame();
  const source = fs.readFileSync(path.join(JS_DIR, '../newCaseManagementView.js'), 'utf8');
  const chart = { activeElement: { className: 'cs-add' }, body: {}, hasFocus: () => true };
  fields.editor.setSelectionRange = (start, end) => calls.push([start, end]);
  Object.assign(frame, {
    chartSpaceNotesOnly: true, window: { frameElement: { ownerDocument: chart } },
    document: { getElementById: id => fields[id] },
    adjustCaseNote() {}, scrollToNote() {}, enableNotePassthroughScroll() {},
    setCaretPosition: () => calls.push('caret focus'),
    jQuery: () => ({ off() { return this; }, on() {}, focus() { calls.push('editor focus'); } })
  });
  vm.runInContext(source.slice(source.indexOf('    function setupNotes()'),
    source.indexOf('    function scrollToNote()')), frame);
  frame.setupNotes();
  const end = fields.editor.value.length;
  assert.deepEqual(calls, [[end, end]]);
  // Keep the normal initial focus when the provider has yet to choose a control.
  chart.activeElement = chart.body;
  frame.setupNotes();
  assert.deepEqual(calls.slice(1), ['caret focus', 'editor focus']);
});
