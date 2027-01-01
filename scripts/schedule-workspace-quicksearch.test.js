/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the quick search's rules, ported from the legacy day sheet. The
 * pending booking another schedule page leaves in sessionStorage holds scheduling coordinates
 * only; anything else in it is refused. The Appt badge books the patient's provider's next free
 * slot, or says why it cannot. All values below are FAKE.
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const quickSearch = require('../src/main/webapp/js/schedule-workspace/workspace-quicksearch');
const workspaceApi = require('../src/main/webapp/js/schedule-workspace/workspace-api');

// The globals the stand-in pages replace, as they were before any test.
const ORIGINALS = Object.fromEntries(['document', 'setTimeout', 'clearTimeout', 'fetch', 'popupPage', 'popupPage2', 'alert',
  'sessionStorage', 'addEventListener']
  .map((name) => [name, globalThis[name]]));

/** Puts them all back, whichever page of a test is the last to be taken down. */
function restoreGlobals() {
  for (const [name, original] of Object.entries(ORIGINALS)) {
    if (original === undefined) delete globalThis[name];
    else globalThis[name] = original;
  }
}

/** The legacy page's own rule, taken out of its source. */
function legacyRule() {
  const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp'), 'utf8');
  assert.match(page, /<carlos:script src="\/js\/provider\/appointmentDay\.js"/, 'the legacy page loads appointmentDay.js');
  const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/provider/appointmentDay.js'), 'utf8');
  const source = script.match(/^ {4}function detectSearchType\(query\) \{$[\s\S]*?^ {4}\}$/m);
  assert.ok(source, 'the legacy script has the rule');
  return new Function(`${source[0]} return detectSearchType;`)();
}

test('detectSearchType infers the search the legacy page infers', () => {
  const cases = {
    // Ten digits are a health number or a phone number, however the card's groups, province and version are typed.
    '6500000015': 'hinOrPhone', '6500 000 015': 'hinOrPhone', '6500-000-015': 'hinOrPhone', '905-555-0144': 'hinOrPhone',
    '6500000015ZZ': 'hinOrPhone', '6500000015 ZZ': 'hinOrPhone', '6500-000-015-Z': 'hinOrPhone', '6500 000 015 zz': 'hinOrPhone',
    'ON6500000015': 'hinOrPhone', 'on 6500 000 015 ZZ': 'hinOrPhone', 'BC6500000015': 'hinOrPhone',
    '650000001': 'phone', '16500000015': 'phone', '+1 905 555 0144': 'phone', 'FAKE12345678': 'hin',
    'ABC6500000015': 'hin', '6500000015 ZZZ': 'address', '6500000015 Fake Street': 'address',
    'FAKE, ALEX': 'name', 'fake': 'name', '19800101': 'dob', '1980010': 'phone', '(555) 010-0000': 'phone',
    '555-0100': 'phone', 'ON123456789': 'hin', 'AB1234': 'hin', 'ABCDE1234': 'name', '12 Fake Street': 'address',
    'fake 12': 'name'
  };
  const legacy = legacyRule();
  for (const [query, type] of Object.entries(cases)) {
    assert.equal(quickSearch.detectSearchType(query), type, query);
    assert.equal(legacy(query), type, `${query} on the legacy page`);
  }
});

test('endTime is the start plus the duration less a minute, wrapping at midnight', () => {
  assert.equal(quickSearch.endTime('09:00', 15), '09:14');
  assert.equal(quickSearch.endTime('9:45', '30'), '10:14');
  assert.equal(quickSearch.endTime('23:50', 15), '00:04');
  assert.equal(quickSearch.endTime('00:00', 1), '00:00');
});

test('bookingUrl builds the legacy booking form address', () => {
  const url = quickSearch.bookingUrl('/carlos', {demographicNo: 42, providerNo: '101', year: 2026, month: 3, day: 7,
    startTime: '09:00', endTime: '09:14', duration: 15});
  assert.equal(url, '/carlos/appointment/addappointment?demographic_no=42&provider_no=101&bFirstDisp=true'
    + '&year=2026&month=03&day=07&start_time=09%3A00&end_time=09%3A14&duration=15');
  const noPatient = quickSearch.bookingUrl('/carlos', {providerNo: '101', year: 2026, month: 12, day: 21,
    startTime: '09:00', duration: 15});
  assert.equal(new URL(noPatient, 'https://clinic.example').searchParams.has('demographic_no'), false);
  assert.equal(new URL(noPatient, 'https://clinic.example').searchParams.get('end_time'), '');
});

function storage(value) {
  const items = new Map(value === undefined ? [] : [['carlosPendingAppt', value]]);
  return {items, getItem: key => (items.has(key) ? items.get(key) : null), removeItem: key => items.delete(key)};
}

const pending = {demographicNo: 42, providerNo: '101', startTime: '09:00', endTime: '09:14', duration: 15,
  year: 2026, month: 12, day: 21};

test('takePending returns a well-formed booking once and removes it', () => {
  const store = storage(JSON.stringify(pending));
  assert.deepEqual(quickSearch.takePending(store), pending);
  assert.equal(store.items.size, 0);
  assert.equal(quickSearch.takePending(store), null);
});

test('takePending refuses a malformed booking and still removes it', () => {
  const bad = [
    '{', 'null', '"x"', JSON.stringify(Object.assign({}, pending, {startTime: '9am'})),
    JSON.stringify(Object.assign({}, pending, {providerNo: '../x'})),
    JSON.stringify(Object.assign({}, pending, {providerNo: '<b>'})),
    JSON.stringify(Object.assign({}, pending, {year: 26})),
    JSON.stringify(Object.assign({}, pending, {month: '1x'})),
    JSON.stringify(Object.assign({}, pending, {day: 123})),
    JSON.stringify(Object.assign({}, pending, {duration: 'long'})),
    JSON.stringify(Object.assign({}, pending, {demographicNo: 'FAKE'}))
  ];
  for (const raw of bad) {
    const store = storage(raw);
    assert.equal(quickSearch.takePending(store), null, raw);
    assert.equal(store.items.size, 0, raw);
  }
  const withoutPatient = Object.assign({}, pending);
  delete withoutPatient.demographicNo;
  assert.deepEqual(quickSearch.takePending(storage(JSON.stringify(withoutPatient))), withoutPatient);
});

test('takePending reports nothing when storage is unavailable', () => {
  assert.equal(quickSearch.takePending({getItem() {throw new Error('SecurityError');}}), null);
  assert.equal(quickSearch.takePending(storage()), null);
});

// A minimal stand-in for the page's quick-search elements: enough for install() to bind its
// handlers, so the keyboard and Clear behaviour can be driven without a browser.
function fakeElement(extra) {
  const handlers = {};
  return Object.assign({
    hidden: false,
    value: '',
    attributes: {},
    addEventListener(type, handler) {
      handlers[type] = handler;
    },
    fire(type, event) {
      handlers[type](Object.assign({preventDefault() {}}, event));
    },
    setAttribute(name, value) {
      this.attributes[name] = value;
    },
    removeAttribute(name) {
      delete this.attributes[name];
    },
    focus() {},
    contains() {
      return true;
    }
  }, extra);
}

// The fakes stay in place until the test ends: the handlers read document and the timers when
// they fire, not when they are bound.
function installed(t, rows, api) {
  const elements = {
    quickSearch: fakeElement(),
    quickSearchClear: fakeElement(),
    quickSearchDropdown: fakeElement({hidden: true, querySelectorAll: () => rows}),
    quickSearchWrapper: fakeElement({contains: (node) => node !== 'FAKE-outside'})
  };
  const timers = new Map();
  let nextTimer = 1;
  globalThis.document = Object.assign(fakeElement(), {getElementById: (id) => elements[id] || null});
  globalThis.setTimeout = (callback) => {
    timers.set(nextTimer, callback);
    return nextTimer++;
  };
  globalThis.clearTimeout = (id) => timers.delete(id);
  t.after(restoreGlobals);
  const searched = [];
  quickSearch.install({
    config: {contextPath: '/carlos', providerNo: '999998'},
    api: api || {postForm: (url) => {
      searched.push(url);
      return new Promise(() => {});
    }},
    label: (key, fallback) => fallback,
    today: () => '2026-12-21'
  });
  return {elements, timers, searched};
}

test('Clear cancels a search still waiting out its debounce', (t) => {
  const {elements, timers, searched} = installed(t, []);
  elements.quickSearch.value = 'FAKE';
  elements.quickSearch.fire('input');
  assert.equal(timers.size, 1);
  elements.quickSearchClear.fire('click');
  assert.equal(timers.size, 0, 'the debounced search was cancelled');
  assert.equal(elements.quickSearch.value, '');
  assert.deepEqual(searched, []);
});

test('the arrow and Enter keys do nothing while the results are hidden', (t) => {
  let clicked = 0;
  const row = {classList: {toggle() {}}, setAttribute() {}, scrollIntoView() {}, click: () => clicked++};
  const {elements} = installed(t, [row]);
  const dropdown = elements.quickSearchDropdown;
  let prevented = 0;
  const key = (name) => elements.quickSearch.fire('keydown', {key: name, preventDefault: () => prevented++});

  key('ArrowDown');
  key('Enter');
  assert.equal(clicked, 0, 'a hidden row was never chosen');
  assert.equal(prevented, 0, 'the keys keep their usual meaning while nothing is shown');

  dropdown.hidden = false;
  key('ArrowDown');
  key('Enter');
  assert.equal(clicked, 1, 'a shown row is chosen');
});

test('dismissing the results cancels a search still waiting out its debounce', (t) => {
  for (const [name, dismiss, whenShown] of [
    ['Escape', (elements) => elements.quickSearch.fire('keydown', {key: 'Escape'}), true],
    ['Tab', (elements) => elements.quickSearch.fire('keydown', {key: 'Tab'}), false],
    ['a click outside', (elements, doc) => doc.fire('click', {target: 'FAKE-outside'}), true],
    ['focus moving outside', (elements) => elements.quickSearchWrapper.fire('focusout',
      {relatedTarget: 'FAKE-outside'}), true]
  ]) {
    // Typing hides the list until the search answers, so a dismissal while it is hidden counts too.
    for (const shown of whenShown ? [true, false] : [false]) {
      const {elements, timers, searched} = installed(t, []);
      elements.quickSearch.value = 'FAKE';
      elements.quickSearch.fire('input');
      elements.quickSearchDropdown.hidden = !shown;
      assert.equal(timers.size, 1);
      dismiss(elements, globalThis.document);
      assert.equal(timers.size, 0, name + ': the debounced search cannot reopen the dropdown (shown: ' + shown + ')');
      assert.equal(elements.quickSearchDropdown.hidden, true, name);
      assert.deepEqual(searched, []);
    }
  }
});

test('Tab moves on into shown results, and focus leaving the search closes them', (t) => {
  const {elements, timers} = installed(t, []);
  const dropdown = elements.quickSearchDropdown;
  elements.quickSearch.value = 'FAKE';
  elements.quickSearch.fire('input');
  dropdown.hidden = false;
  let prevented = 0;
  elements.quickSearch.fire('keydown', {key: 'Tab', preventDefault: () => prevented++});
  assert.equal(dropdown.hidden, false, 'the Rx, Appt and Add New Patient buttons stay reachable');
  assert.equal(prevented, 0, 'Tab still moves the focus');
  assert.equal(timers.size, 0, 'no search still coming can replace the rows being tabbed through');

  const wrapper = elements.quickSearchWrapper;
  wrapper.fire('focusout', {relatedTarget: 'FAKE-result-button'});
  assert.equal(dropdown.hidden, false, 'focus moving within the search keeps the results');
  wrapper.fire('focusout', {relatedTarget: null});
  assert.equal(dropdown.hidden, false, 'a press on a row, which takes no focus, keeps them for its click');
  wrapper.fire('focusout', {relatedTarget: 'FAKE-outside'});
  assert.equal(dropdown.hidden, true, 'focus on a control outside the search closes them');
});

test('Escape from a result button closes the results and returns to the search box', (t) => {
  const {elements} = installed(t, []);
  let focused = 0;
  elements.quickSearch.focus = () => focused++;
  const dropdown = elements.quickSearchDropdown;
  dropdown.hidden = false;
  dropdown.fire('keydown', {key: 'Escape', isComposing: true});
  assert.equal(dropdown.hidden, false, 'Escape cancelling a composition keeps the list');
  dropdown.fire('keydown', {key: 'Enter'});
  assert.equal(dropdown.hidden, false);
  dropdown.fire('keydown', {key: 'Escape'});
  assert.equal(dropdown.hidden, true);
  assert.equal(focused, 1);
});

test('typing again drops the search in flight and hides the rows of the old text', async (t) => {
  const signals = [];
  const {elements, timers} = installed(t, [], {postForm: (url, fields, signal) => {
    signals.push(signal);
    return new Promise(() => {});
  }});
  elements.quickSearch.value = 'FAKE-A';
  elements.quickSearch.fire('input');
  const [id, debounced] = [...timers][0];
  timers.delete(id); // a timer that has fired is gone, as in a browser
  debounced();
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(signals.length, 1);
  elements.quickSearchDropdown.hidden = false;

  elements.quickSearch.value = 'FAKE-B';
  elements.quickSearch.fire('input');
  assert.equal(signals[0].aborted, true, 'the answer for FAKE-A can no longer be shown');
  assert.equal(elements.quickSearchDropdown.hidden, true, 'no row for FAKE-A can be picked meanwhile');
  assert.equal(timers.size, 1, 'the search for FAKE-B still waits out the debounce');
});

test('Enter and the arrows confirming an input method composition never pick a row', (t) => {
  let clicked = 0;
  const row = {classList: {toggle() {}}, setAttribute() {}, scrollIntoView() {}, click: () => clicked++};
  const {elements} = installed(t, [row]);
  elements.quickSearchDropdown.hidden = false;
  const key = (name, extra) => elements.quickSearch.fire('keydown', Object.assign({key: name}, extra));

  key('ArrowDown', {isComposing: true});
  key('Enter', {isComposing: true});
  key('ArrowDown', {keyCode: 229});
  key('Enter', {keyCode: 229});
  key('Escape', {isComposing: true});
  key('Escape', {keyCode: 229});
  assert.equal(clicked, 0);
  assert.equal(elements.quickSearchDropdown.hidden, false, 'Escape cancelling a composition keeps the list');

  key('ArrowDown');
  key('Enter');
  assert.equal(clicked, 1, 'outside a composition the keys pick the row');
});

// A page that can build result rows, for the Appt badge: it finds the patient's provider's next
// free slot, moves the schedule to that day and opens the booking form there.
function searchPage(t, slotAnswer, extra = {}) {
  function node(tag) {
    const listeners = {};
    const element = {
      tagName: tag.toUpperCase(), nodeType: 1, childNodes: [], className: '', hidden: false, value: '',
      disabled: false, attributes: {},
      get firstChild() { return element.childNodes[0] || null; },
      appendChild(child) { element.childNodes.push(child); return child; },
      removeChild(child) { element.childNodes = element.childNodes.filter((c) => c !== child); return child; },
      setAttribute(name, value) { element.attributes[name] = String(value); },
      removeAttribute(name) { delete element.attributes[name]; },
      classList: {toggle() {}},
      scrollIntoView() {},
      addEventListener(type, listener) { (listeners[type] = listeners[type] || []).push(listener); },
      fire(type, event) {
        (listeners[type] || []).forEach((listener) => listener(Object.assign({preventDefault() {}, stopPropagation() {}},
          event)));
      },
      focus() {},
      contains: () => true,
      querySelectorAll: (selector) => (selector === '.qs-result-row'
        ? element.childNodes.filter((child) => /\bqs-result-row\b/.test(child.className)) : []),
      get textContent() { return element.childNodes.map((child) => child.textContent).join(''); },
      set textContent(value) { element.childNodes = [{nodeType: 3, textContent: String(value)}]; }
    };
    return element;
  }
  const elements = {quickSearch: node('input'), quickSearchClear: node('button'), quickSearchDropdown: node('div'),
    quickSearchWrapper: node('div')};
  const timers = [];
  const fetched = [];
  const searches = [];
  const opened = [];
  const alerts = [];
  const shownDates = [];
  t.after(restoreGlobals);
  const json = (body, status = 200) => Promise.resolve({ok: status === 200, status,
    headers: {get: () => 'application/json'}, json: () => Promise.resolve(body)});
  const signedOut = () => Promise.resolve({ok: true, status: 200, redirected: true,
    url: 'https://clinic.invalid/carlos/logoutPage', headers: {get: () => 'text/html'}, text: () => Promise.resolve('')});
  let sessionsEnded = 0;
  Object.assign(globalThis, {
    document: Object.assign(node('document'), {getElementById: (id) => elements[id] || null, createElement: node,
      createTextNode: (value) => ({nodeType: 3, textContent: String(value)}),
      querySelectorAll: () => [{value: 'FAKE-token'}]}),
    setTimeout: (callback) => timers.push(callback),
    clearTimeout() {},
    fetch: (url, init) => {
      fetched.push(url);
      if (url.includes('/demographic/SearchDemographic')) {
        searches.push(init);
        if (extra.searchSilent) {
          return new Promise((resolve, reject) => init.signal.addEventListener('abort',
            () => reject(Object.assign(new Error('aborted'), {name: 'AbortError'}))));
        }
        if (extra.searchSignedOut) {
          return signedOut();
        }
        return json([
          {demographicNo: 42, formattedName: 'FAKE, PATIENT', providerNo: '101', status: 'AC'},
          {demographicNo: 43, formattedName: 'FAKE, NOMRP', providerNo: '', status: 'AC'},
          {demographicNo: 44, formattedName: 'FAKE, INACTIVE', providerNo: '101', status: 'IN'}
        ]);
      }
      return slotAnswer();
    },
    popupPage: () => assert.fail('the page opens the booking: the browser may block a window after an answer'),
    popupPage2: (url) => opened.push(url),
    alert: () => assert.fail('a late answer asks the page to say it, which waits for a drag')
  });
  quickSearch.install({
    config: {contextPath: '/carlos', providerNo: '999998', canEdit: extra.canEdit !== false, rxPath: extra.rxPath},
    api: workspaceApi,
    label: (key, fallback) => fallback,
    today: () => '2026-12-21',
    gotoDate: (date) => shownDates.push(date),
    tell: (message) => alerts.push(message),
    openBooking: (url) => opened.push(url),
    sessionEnded: () => { sessionsEnded++; }
  });
  const settle = async () => {
    for (let i = 0; i < 5; i++) await new Promise((resolve) => setImmediate(resolve));
  };
  return {
    elements, fetched, searches, timers, opened, alerts, shownDates, settle, json, signedOut,
    sessionsEnded: () => sessionsEnded,
    /** Types a search and lets its debounce and answer run; returns the rows' Appt badges by patient. */
    async search(badgeClass = 'qs-badge-appt') {
      elements.quickSearch.value = 'FAKE';
      elements.quickSearch.fire('input');
      timers.pop()();
      await settle();
      const found = [];
      const walk = (parent) => parent.childNodes.forEach((child) => {
        if (child.nodeType === 1) {
          if (child.className.split(' ').includes(badgeClass)) found.push(child);
          walk(child);
        }
      });
      walk(elements.quickSearchDropdown);
      return found;
    }
  };
}

test('a search posts its text with the token, and one that is never answered says that it failed', async (t) => {
  const page = searchPage(t, () => assert.fail('no slot is looked for'), {searchSilent: true});
  await page.search();
  assert.equal(page.searches.length, 1);
  assert.equal(page.searches[0].headers['CSRF-TOKEN'], 'FAKE-token');
  assert.deepEqual(Object.fromEntries(new URLSearchParams(page.searches[0].body)),
    {jqueryJSON: 'true', term: 'FAKE', searchType: 'name'});
  const dropdown = page.elements.quickSearchDropdown;
  assert.equal(dropdown.textContent, '', 'nothing is known yet');

  page.timers.pop()(); // the time limit of the request
  await page.settle();
  assert.match(dropdown.textContent, /The patient search failed\./);
  assert.equal(dropdown.hidden, false);
});

test('the search box names the result the arrow keys are on, and none once the list is gone', async (t) => {
  const page = searchPage(t);
  await page.search();
  const {quickSearch: box, quickSearchDropdown: list} = page.elements;
  const key = (name) => box.fire('keydown', {key: name});
  const named = () => list.childNodes.filter((row) => row.id && row.id === box.attributes['aria-activedescendant'])
    .map((row) => row.textContent.slice(0, 13));
  const ids = list.childNodes.filter((row) => row.id).map((row) => row.id);
  assert.equal(new Set(ids).size, 3, 'each result can be told from the others');
  assert.equal('aria-activedescendant' in box.attributes, false, 'nothing is chosen until a key chooses it');
  key('ArrowDown');
  assert.deepEqual(named(), ['FAKE, PATIENT']);
  key('ArrowDown');
  assert.deepEqual(named(), ['FAKE, NOMRP (']);
  key('ArrowUp');
  key('ArrowUp');
  assert.equal('aria-activedescendant' in box.attributes, false, 'back in the text');
  key('ArrowDown');
  await page.search();
  assert.equal('aria-activedescendant' in box.attributes, false, 'new results: none is chosen yet');
  key('ArrowDown');
  key('Escape');
  assert.equal('aria-activedescendant' in box.attributes, false, 'the list is closed');
});

test('Appt finds the provider\'s next free slot, moves the schedule to its day and opens the booking there', async (t) => {
  const page = searchPage(t, () => page.json({found: true, providerNo: '101', startTime: '09:30', duration: 15,
    year: 2027, month: 1, day: 5}));
  const badges = await page.search();
  assert.equal(badges.length, 1, 'only the active patient with a provider is offered a booking');
  badges[0].fire('click');
  assert.equal(badges[0].disabled, true, 'a second press cannot start another search meanwhile');
  assert.equal(page.elements.quickSearchDropdown.hidden, true);
  assert.equal(page.elements.quickSearchDropdown.childNodes.length, 0, 'no patient stays in the page once it is closed');
  await page.settle();

  assert.equal(page.fetched[1], '/carlos/demographic/FindNextAvailableSlot?providerNos=101');
  assert.deepEqual(page.shownDates, ['2027-01-05']);
  const url = new URL(page.opened[0], 'https://clinic.invalid');
  assert.equal(url.pathname, '/carlos/appointment/addappointment');
  assert.deepEqual(Object.fromEntries(['demographic_no', 'provider_no', 'year', 'month', 'day', 'start_time', 'end_time',
    'duration'].map((name) => [name, url.searchParams.get(name)])), {demographic_no: '42', provider_no: '101',
    year: '2027', month: '01', day: '05', start_time: '09:30', end_time: '09:44', duration: '15'});
  assert.equal(badges[0].textContent, 'Appt');
  assert.equal(badges[0].disabled, false);
  assert.deepEqual(page.alerts, []);
});

test('only the latest Appt lookup opens a booking, whichever is answered first', async (t) => {
  const answers = [];
  const page = searchPage(t, () => new Promise((resolve) => answers.push(resolve)));
  const [first] = await page.search();
  first.fire('click');
  const [second] = await page.search();
  second.fire('click');
  await page.settle();
  const slot = (day) => page.json({found: true, providerNo: '101', startTime: '09:30', duration: 15, year: 2027, month: 1, day});
  answers[1](slot(6));
  await page.settle();
  answers[0](slot(5));
  await page.settle();
  assert.equal(page.opened.length, 1, 'the first patient\'s form would replace the second\'s');
  assert.match(page.opened[0], /day=06/);
  assert.deepEqual(page.shownDates, ['2027-01-06']);
  assert.equal(first.disabled, false);

  first.fire('click');
  second.fire('click');
  await page.settle();
  answers[2](page.json({}, 500));
  await page.settle();
  assert.deepEqual(page.alerts, [], 'nor does an overtaken lookup report its own failure');
});

test('a booking another page left pending is handed over once this page has loaded, and once only', (t) => {
  t.after(restoreGlobals);
  const stored = {[quickSearch.PENDING_KEY]: JSON.stringify({demographicNo: '42', providerNo: '101', startTime: '09:30',
    endTime: '09:44', duration: '15', year: '2027', month: '1', day: '5'})};
  let loaded = null;
  Object.assign(globalThis, {
    sessionStorage: {getItem: (key) => (key in stored ? stored[key] : null), removeItem: (key) => { delete stored[key]; }},
    document: {readyState: 'interactive'},
    addEventListener: (type, listener) => { loaded = listener; }
  });
  const opened = [];
  assert.equal(quickSearch.openPending({contextPath: '/carlos'}, (url) => opened.push(url)), true);
  assert.deepEqual(opened, []);
  loaded();
  assert.equal(opened.length, 1);
  assert.match(opened[0], /^\/carlos\/appointment\/addappointment\?.*demographic_no=42/);
  assert.equal(quickSearch.openPending({contextPath: '/carlos'}, () => assert.fail('opened twice')), false);
});

test('Appt says so when no slot is free or the search fails, and books nothing', async (t) => {
  for (const [answer, message] of [
    [(page) => page.json({found: false, lookaheadDays: 30}), 'No available slots found in the next 30 days.'],
    [(page) => page.json({found: false}), 'No available slots found in the next 90 days.'],
    [(page) => page.json({}, 500), 'Unable to find an available slot. Please try again.'],
    [() => Promise.reject(new TypeError('FAKE network failure')), 'Unable to find an available slot. Please try again.']
  ]) {
    const page = searchPage(t, () => answer(page));
    const [badge] = await page.search();
    badge.fire('click');
    await page.settle();
    assert.deepEqual(page.alerts, [message]);
    assert.deepEqual(page.opened, [], message);
    assert.deepEqual(page.shownDates, [], message);
    assert.equal(badge.textContent, 'Appt', 'the badge is ready to try again');
    assert.equal(badge.disabled, false);
  }
});

test('a login that may not book is not offered the booking', async (t) => {
  const page = searchPage(t, () => page.json({}), {canEdit: false});
  assert.deepEqual(await page.search(), []);
  assert.match(page.elements.quickSearchDropdown.textContent, /FAKE, PATIENT/, 'the patients are still found');
});

test('a session that ended during a search or a slot lookup is said so, not taken for a failed search', async (t) => {
  const slot = searchPage(t, () => slot.signedOut());
  const [badge] = await slot.search();
  badge.fire('click');
  await slot.settle();
  assert.equal(slot.sessionsEnded(), 1);
  assert.deepEqual(slot.alerts, []);

  const search = searchPage(t, () => search.json({}), {searchSignedOut: true});
  await search.search();
  assert.equal(search.sessionsEnded(), 1);
  assert.equal(search.elements.quickSearchDropdown.hidden, true);
  assert.equal(search.elements.quickSearchDropdown.childNodes.length, 0);
});

test('the stand-in pages of the tests above leave nothing behind', () => {
  for (const [name, original] of Object.entries(ORIGINALS)) {
    assert.equal(globalThis[name], original, name);
  }
});

test('Rx in quick search uses the signed-in provider’s entry point and the selected patient', async (t) => {
  for (const rxPath of [undefined, '/carlosrx/prescribe']) {
    const page = searchPage(t, null, {rxPath});
    const [button] = await page.search('qs-badge-rx');
    let destination;
    globalThis.popupPage = (height, width, url) => { destination = url; };
    button.fire('click');
    assert.equal(destination, '/carlos' + (rxPath || '/rx/choosePatient') + '?providerNo=999998&demographicNo=42');
  }
});
