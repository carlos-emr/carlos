/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';

// Runs src/main/webapp/js/schedule-workspace/workspace-calendar.js (#7452) in a Node VM with a
// stand-in FullCalendar and page, so its state handling (loads during a drag or a move, status
// clicks, the views a login may open, group and site changes, reason choices, drag-select
// booking, the month strip) can be driven without a browser. The real renderers and
// toolbar helpers run; the requests are answered by the test, one at a time. All names and
// values are FAKE.

const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.resolve(__dirname, '..', '..');
const moduleDir = path.join(root, 'src/main/webapp/js/schedule-workspace');
const calendarFile = path.join(moduleDir, 'workspace-calendar.js');
const api = require(path.join(moduleDir, 'workspace-api.js'));
const render = require(path.join(moduleDir, 'workspace-renderers.js'));
const toolbar = require(path.join(moduleDir, 'workspace-toolbar.js'));

/** Elements with just what the calendar and the renderers touch. */
function element(tag) {
  const attributes = {};
  const listeners = {};
  const node = {
    tagName: String(tag).toUpperCase(), nodeType: 1, childNodes: [], style: {}, className: '', hidden: false,
    parentNode: null, value: '', offsetWidth: 0, offsetHeight: 0,
    classList: {
      add(name) { node.className = node.className ? node.className + ' ' + name : name; },
      contains(name) { return node.className.split(/\s+/).includes(name); },
      toggle() {}
    },
    get firstChild() { return node.childNodes[0] || null; },
    setAttribute(name, value) { attributes[name] = String(value); },
    getAttribute(name) { return Object.hasOwn(attributes, name) ? attributes[name] : null; },
    removeAttribute(name) { delete attributes[name]; },
    /** The one form the calendar uses: every element that has an attribute. */
    querySelectorAll(selector) {
      const name = /^\[([\w-]+)\]$/.exec(selector)[1];
      return all(node, (child) => child.getAttribute(name) !== null);
    },
    appendChild(child) { child.parentNode = node; node.childNodes.push(child); return child; },
    removeChild(child) { node.childNodes = node.childNodes.filter((c) => c !== child); child.parentNode = null; return child; },
    addEventListener(type, listener) { (listeners[type] = listeners[type] || []).push(listener); },
    fire(type, extra) {
      const event = Object.assign({preventDefault() {}, stopPropagation() {}}, extra);
      (listeners[type] || []).forEach((listener) => listener(event));
    },
    getBoundingClientRect() { return {top: 0, bottom: 10, left: 0}; },
    get textContent() { return node.childNodes.map((child) => child.textContent).join(''); },
    set textContent(value) { node.childNodes = [{nodeType: 3, textContent: String(value)}]; }
  };
  return node;
}

function all(node, predicate, found = []) {
  for (const child of node.childNodes || []) {
    if (child.nodeType === 1) {
      if (predicate(child)) found.push(child);
      all(child, predicate, found);
    }
  }
  return found;
}

function startOfDay(date) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

/**
 * Local midnight a number of calendar days away. Counted in days, not in 24-hour steps: a day
 * that changes the clocks is 23 or 25 hours long.
 */
function addDays(date, days) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() + days);
}

/** The dates FullCalendar would show for a view and a date (weeks start on Sunday here). */
function viewRange(type, date) {
  const day = startOfDay(date);
  if (type === 'timeGridWeek') {
    const start = addDays(day, -day.getDay());
    return {start, end: addDays(start, 7), currentStart: start};
  }
  if (type === 'dayGridMonth') {
    const first = new Date(day.getFullYear(), day.getMonth(), 1);
    const start = addDays(first, -first.getDay());
    return {start, end: addDays(start, 42), currentStart: first};
  }
  return {start: day, end: addDays(day, 1), currentStart: day};
}

/** A FullCalendar that keeps the options and the view, and reports date changes as the real one does. */
class FakeCalendar {
  constructor(host, options) {
    this.options = options;
    this.sources = [];
    this.sourceAdds = 0;
    this.view = null;
    FakeCalendar.last = this;
  }

  show(type, date) {
    const range = viewRange(type, date);
    this.view = {type, activeStart: range.start, activeEnd: range.end, currentStart: range.currentStart,
      title: 'FAKE ' + type};
    this.options.datesSet({start: range.start, end: range.end, view: this.view});
  }

  render() { this.show(this.options.initialView, toolbar.parseDate(this.options.initialDate)); }
  changeView(type, date) { this.show(type, toolbar.parseDate(date)); }
  // FullCalendar 7.2 sends datesSet for every gotoDate, even to a date inside the range shown:
  // CHANGE_DATE builds a new date profile, the root compares it by reference, and with no
  // rerenderDelay the render (and datesSet) runs before gotoDate returns.
  gotoDate(date) { this.show(this.view.type, toolbar.parseDate(date)); }
  batchRendering(fn) { fn(); }
  unselect() { this.unselects = (this.unselects || 0) + 1; }
  setOption(name, value) { this.options[name] = value; }
  removeAllEventSources() { this.sources = []; }
  addEventSource(source) { this.sources.push(source); this.sourceAdds++; }
  events() { return this.sources.flatMap((source) => source.events); }
}

/**
 * Starts the calendar. Options: config (merged over a day-view default), storage (an object
 * with getItem/setItem), confirm (answers to window.confirm). The booking windows opened and the
 * alerts shown are kept in popups and alerts, the questions asked in questions. Others: token (the
 * CSRF token's promise), navigationMode ('tab' or 'popup'), reviewTab (the menu's Schedule tab),
 * groups (the group selector's values; the first is selected). What the toolbar was given is kept in
 * shownMessages and shownWeek, the readings of the menu's counts in alertReads and the time that
 * passes for the page in clock.now.
 */
function startCalendar(options = {}) {
  const config = Object.assign({
    contextPath: '/carlos', mode: 'day', date: '2026-12-21', today: '2026-12-21', providerNo: '999998',
    canDay: true, canMonth: true, canEdit: true, everyMin: 15, startHour: 8, endHour: 18, weekends: true,
    displayTimeline: true, refreshSeconds: 0, labels: {}
  }, options.config || {});
  const ids = {};
  if (options.groups) {
    ids.mygroup_no = Object.assign(element('select'), {
      options: options.groups.map((value) => ({value})), value: options.groups[0]
    });
  }
  const byId = (id) => {
    if (!ids[id]) {
      ids[id] = element('div');
      ids[id].id = id;
    }
    return ids[id];
  };
  const doc = {
    readyState: 'complete', hidden: false,
    body: Object.assign(element('body'), {
      getAttribute: (name) => (name === 'data-sw-config' ? JSON.stringify(config) : null)
    }),
    getElementById: byId,
    // The one selector the calendar asks for: the top menu's Schedule tab.
    querySelector: (selector) => (selector === '[data-menu-action="review"]' ? options.reviewTab || null : null),
    createElement: (tag) => (tag === 'form' ? Object.assign(element(tag), {
      submit() { submitted.push(this); }
    }) : element(tag)),
    createTextNode: (value) => ({nodeType: 3, textContent: String(value)}),
    addEventListener() {}
  };
  const requests = [];
  const posts = [];
  const popups = [];
  const alerts = [];
  const pending = (list, entry) => new Promise((resolve, reject) => list.push(Object.assign(entry, {resolve, reject})));
  const fakeApi = Object.assign({}, api, {
    getJson: (url, signal) => pending(requests, {url, signal}),
    postForm: (url, fields) => pending(posts, {url, fields}),
    csrfToken: options.token || (() => Promise.resolve('FAKE-token'))
  });
  const questions = [];
  const reloads = [];
  const opened = [];
  const submitted = [];
  const shownMessages = [];
  const shownWeek = [];
  const alertReads = [];
  const timers = [];
  const clock = {now: Date.UTC(2026, 11, 21, 15)};
  class PageDate extends Date {
    static now() { return clock.now; }
  }
  let syncOptions = null;
  const sandbox = {
    refreshAllTabAlerts: () => alertReads.push(clock.now),
    URL, URLSearchParams, JSON, Math, Date: PageDate, Object, Array, String, Number, Promise, console,
    AbortController,
    document: doc,
    location: {
      href: 'https://clinic.invalid/carlos/schedule/workspace?mode=' + config.mode,
      reload: () => reloads.push(true)
    },
    history: {replaceState() {}},
    localStorage: options.storage || {getItem: () => null, setItem() {}},
    sessionStorage: {getItem: () => null, setItem() {}},
    innerWidth: 1400, innerHeight: 900,
    setTimeout: () => 0, clearTimeout() {}, setInterval: (callback) => timers.push(callback), clearInterval() {},
    confirm: (question) => {
      questions.push(question);
      return options.confirm ? options.confirm.shift() : true;
    },
    alert: (message) => alerts.push(message),
    popupPage: (height, width, url) => popups.push({kind: 'own', url}),
    popupPage2: (url, name) => popups.push({kind: name, url}),
    open: (url, name, features) => {
      const window = {url, name, features, closed: false, close() { this.closed = true; }};
      opened.push(window);
      return window;
    },
    FullCalendar: {Calendar: FakeCalendar},
    CarlosScheduleWorkspace: {
      api: fakeApi, render,
      toolbar: Object.assign({}, toolbar, {install: () => ({
        render(state) {
          if (options.toolbarRenders) {
            options.toolbarRenders.push(state.date);
          }
        },
        showWeekProviders: (providers, selected) => shownWeek.push({providers, selected}),
        showClinicMessages: (messages) => shownMessages.push(messages)
      })}),
      sync: {
        install: (installed) => {
          syncOptions = installed;
          return {mode: () => options.navigationMode || 'popup'};
        },
        features: (height, width) => 'height=' + height + ',width=' + width
      },
      quickSearch: null,
      shortcuts: options.shortcuts || null
    }
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(fs.readFileSync(calendarFile, 'utf8'), sandbox, {filename: 'workspace-calendar.js'});
  const calendar = FakeCalendar.last;
  const settle = () => new Promise((resolve) => setImmediate(resolve));
  return {
    config, doc, byId, sandbox, calendar, requests, posts, popups, alerts, questions, reloads, opened, submitted, settle,
    shownMessages, shownWeek, alertReads, clock,
    /** The refresh timer's turn. */
    poll: () => timers.forEach((callback) => callback()),
    /** What the page handed to workspace-sync.js: refresh and reloadPage, for windows it opened. */
    sync: () => syncOptions,
    controller: sandbox.CarlosScheduleWorkspace.controller,
    /** Answers the oldest unanswered range request. */
    async answer(range) {
      const request = requests.find((entry) => !entry.done);
      request.done = true;
      request.resolve(range);
      await settle();
      return request;
    },
    /** Fails the oldest unanswered range request. */
    async refuse(failure) {
      const request = requests.find((entry) => !entry.done);
      request.done = true;
      request.reject(failure);
      await settle();
      return request;
    },
    unanswered: () => requests.filter((entry) => !entry.done),
    all
  };
}

/** A range answer with one provider and the given appointments. */
function rangeAnswer(extra = {}) {
  return Object.assign({
    mode: 'day', start: '2026-12-21', end: '2026-12-22', today: '2026-12-21', slotMinutes: 15,
    slotMinTime: '08:00:00', slotMaxTime: '19:00:00',
    resources: [{id: '999998', title: 'FAKE-DOCTOR', order: 0, self: true, days: [{date: '2026-12-21', count: 1, scheduled: true}]}],
    appointments: [], templates: [], shifts: [], holidays: [], warnings: []
  }, extra);
}

function appointment(extra = {}) {
  return Object.assign({
    id: 'a-1', appointmentNo: 1, editVersion: '1766300000000', resourceId: '999998',
    start: '2026-12-21T09:00:00', end: '2026-12-21T09:15:00', name: 'FAKE-PATIENT', status: 't',
    nextStatus: 'H', statusIcon: 'images/starbill.gif', statusTitle: 'FAKE status', reason: 'FAKE reason',
    editable: true, valid: true, links: [], badges: [], tooltip: []
  }, extra);
}

module.exports = {startCalendar, rangeAnswer, appointment, all, element};
