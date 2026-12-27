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

/**
 * The page's body, the element in it with the focus, and whether the keyboard put it there;
 * startCalendar starts it afresh.
 */
const focused = {body: null, node: null, keyboard: true};

/** Whether an element has the class, the attribute, or the attribute and value, of a selector: what the calendar uses. */
function selected(node, selector) {
  if (selector.startsWith('.')) return node.className.split(/\s+/).includes(selector.slice(1));
  const [, name, value] = /^\[([\w-]+)(?:="([^"]*)")?\]$/.exec(selector);
  return value === undefined ? node.getAttribute(name) !== null : node.getAttribute(name) === value;
}

/** Elements with just what the calendar and the renderers touch. */
function element(tag) {
  const attributes = {};
  const listeners = {};
  const node = {
    tagName: String(tag).toUpperCase(), nodeType: 1, childNodes: [], style: {}, className: '', hidden: false,
    parentNode: null, value: '', offsetWidth: 0, offsetHeight: 0, scrollWidth: 0, clientWidth: 0,
    classList: {
      add(name) { node.className = node.className ? node.className + ' ' + name : name; },
      contains(name) { return node.className.split(/\s+/).includes(name); },
      remove(name) { node.className = node.className.split(/\s+/).filter((value) => value && value !== name).join(' '); },
      toggle(name, force) {
        node.classList.remove(name);
        if (force) node.classList.add(name);
      }
    },
    get firstChild() { return node.childNodes[0] || null; },
    get lastChild() { return node.childNodes.at(-1) || null; },
    setAttribute(name, value) { attributes[name] = String(value); },
    getAttribute(name) { return Object.hasOwn(attributes, name) ? attributes[name] : null; },
    /** As the browser's: an element that loses its tabindex loses the focus, even if it gets one back. */
    removeAttribute(name) {
      if (name === 'tabindex' && name in attributes && focused.node === node) focused.node = null;
      delete attributes[name];
    },
    hasAttribute(name) { return Object.hasOwn(attributes, name); },
    querySelectorAll(selector) { return all(node, (child) => selected(child, selector)); },
    querySelector(selector) { return node.querySelectorAll(selector)[0] || null; },
    closest(selector) {
      for (let at = node; at; at = at.parentNode) if (at.getAttribute && selected(at, selector)) return at;
      return null;
    },
    contains(other) {
      for (let at = other; at; at = at.parentNode) {
        if (at === node) return true;
      }
      return false;
    },
    /** As the browser's: an element outside the page gets no focus, and one in it takes it and says so, once. */
    focus() {
      if (focused.node === node || !focused.body.contains(node)) return;
      focused.node = node;
      for (let at = node; at; at = at.parentNode) if (at.fire) at.fire('focusin', {target: node});
    },
    matches(selector) { return selector === ':focus-visible' && focused.node === node && focused.keyboard; },
    appendChild(child) { child.parentNode = node; node.childNodes.push(child); return child; },
    insertBefore(child, next) {
      child.parentNode = node;
      node.childNodes.splice(node.childNodes.indexOf(next), 0, child);
      return child;
    },
    /** As the browser's: the focus is lost with whatever is taken out of the page around it. */
    removeChild(child) {
      if (child.contains && child.contains(focused.node)) focused.node = null;
      node.childNodes = node.childNodes.filter((c) => c !== child);
      child.parentNode = null;
      return child;
    },
    addEventListener(type, listener) { (listeners[type] = listeners[type] || []).push(listener); },
    removeEventListener(type, listener) { listeners[type] = (listeners[type] || []).filter((other) => other !== listener); },
    fire(type, extra) {
      const event = Object.assign({preventDefault() {}, stopPropagation() {}, currentTarget: node}, extra);
      (listeners[type] || []).forEach((listener) => listener(event));
    },
    getBoundingClientRect() { return {top: 0, bottom: 10, left: 0, right: 0}; },
    scrollIntoView() {},
    get textContent() { return node.childNodes.map((child) => child.textContent).join(''); },
    set textContent(value) {
      node.childNodes.slice().forEach(node.removeChild);
      node.childNodes = [{nodeType: 3, textContent: String(value)}];
    }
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
  return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate()));
}

/** Midnight a number of days away, in the UTC fields that hold the clinic's clock on this page. */
function addDays(date, days) {
  return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate() + days));
}

/**
 * The dates FullCalendar would show for a view and a date, whose weeks start on firstDay. A month has six
 * weeks unless fixedWeekCount is false: then it ends with the week of its last day.
 */
function viewRange(type, date, firstDay, sixWeeks) {
  const day = startOfDay(date);
  const weekOf = (from) => addDays(from, -((from.getUTCDay() - firstDay + 7) % 7));
  if (type === 'timeGridWeek') {
    const start = weekOf(day);
    return {start, end: addDays(start, 7), currentStart: start};
  }
  if (type === 'dayGridMonth') {
    const first = new Date(Date.UTC(day.getUTCFullYear(), day.getUTCMonth(), 1));
    const start = weekOf(first);
    const next = new Date(Date.UTC(day.getUTCFullYear(), day.getUTCMonth() + 1, 1));
    const lastWeek = weekOf(addDays(next, -1));
    return {start, end: sixWeeks ? addDays(start, 42) : addDays(lastWeek, 7), currentStart: first};
  }
  return {start: day, end: addDays(day, 1), currentStart: day};
}

/** A FullCalendar that keeps the options and the view, and reports date changes as the real one does. */
class FakeCalendar {
  constructor(host, options) {
    this.options = options;
    this.sources = [];
    this.sourceAdds = 0;
    this.host = host;
    this.drawn = [];
    this.view = null;
    FakeCalendar.last = this;
  }

  show(type, date) {
    // FullCalendar 7 builds its weeks from the calendar's own firstDay: one inside views does nothing.
    const range = viewRange(type, date, this.options.firstDay || 0, this.options.fixedWeekCount !== false);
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
  removeAllEventSources() {
    this.sources = [];
    this.drawn.splice(0).forEach(({event, el, isStart}) => {
      this.options.eventWillUnmount({event, el, isStart});
      this.host.removeChild(el);
    });
  }
  /** Draws each appointment into an element of its own, as FullCalendar does within the batch. */
  addEventSource(source) {
    this.sources.push(source);
    this.sourceAdds++;
    source.events.filter((event) => event.extendedProps.kind === 'appointment').forEach((event) => {
      const el = element('div');
      this.options.eventContent({event}).domNodes.forEach((node) => el.appendChild(node));
      this.host.appendChild(el);
      this.drawn.push({event, el});
      this.options.eventDidMount({event, el});
    });
  }
  /** Draws the part of a visit that a week shows in the next day, after midnight. */
  drawAfterMidnight(id) {
    const {event} = this.drawn.find((entry) => entry.event.id === id);
    const el = element('div');
    this.options.eventContent({event, isStart: false}).domNodes.forEach((node) => el.appendChild(node));
    this.host.appendChild(el);
    this.drawn.push({event, el, isStart: false});
    this.options.eventDidMount({event, el, isStart: false});
    return el;
  }
  /** Draws a visit's content again inside the same element, as FullCalendar does when a drag begins and ends. */
  redrawContent(id) {
    const {event, el} = this.drawn.find((entry) => entry.event.id === id);
    el.childNodes.slice().forEach((node) => el.removeChild(node));
    this.options.eventContent({event}).domNodes.forEach((node) => el.appendChild(node));
  }
  events() { return this.sources.flatMap((source) => source.events); }
}

/**
 * Starts the calendar. Options: config (merged over a day-view default), storage (an object
 * with getItem/setItem), confirm (answers to window.confirm). The booking windows opened and the
 * alerts shown are kept in popups and alerts, the questions asked in questions. Others: token (the
 * CSRF token's promise), navigationMode ('tab' or 'popup'), reviewTab (the menu's Schedule tab),
 * groups (the group selector's values; the first is selected). What the toolbar was given is kept in
 * shownMessages and shownWeek, the readings of the menu's counts in alertReads, the visits a chart was
 * opened for in visitsStored (visitStore answers for the server, else each is stored) and the time
 * that passes for the page in clock.now.
 */
function startCalendar(options = {}) {
  focused.node = null;
  focused.keyboard = true;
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
      doc.body.appendChild(ids[id]);
    }
    return ids[id];
  };
  const pageListeners = [];
  const blocked = {popups: false};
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
    get activeElement() { return focused.node || doc.body; },
    addEventListener(type, listener) { pageListeners.push({type, listener}); }
  };
  focused.body = doc.body;
  if (options.groups) doc.body.appendChild(ids.mygroup_no);
  const requests = [];
  const posts = [];
  const popups = [];
  const alerts = [];
  const visitsStored = [];
  const pending = (list, entry) => new Promise((resolve, reject) => list.push(Object.assign(entry, {resolve, reject})));
  const fakeApi = Object.assign({}, api, {
    getJson: (url, signal) => pending(requests, {url, signal}),
    postForm(url, fields) {
      if (!url.endsWith('/provider/ViewStoreApptInSession')) return pending(posts, {url, fields});
      visitsStored.push(fields.appointment_no);
      return options.visitStore ? options.visitStore(fields.appointment_no, fields) : Promise.resolve(null);
    },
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
  const sizeWatchers = [];
  class SizeWatcher {
    constructor(callback) {
      this.callback = callback;
      this.watched = new Set();
      sizeWatchers.push(this);
    }
    observe(node) { this.watched.add(node); }
    unobserve(node) { this.watched.delete(node); }
  }
  const windowListeners = [];
  const soon = [];
  const sandbox = {
    addEventListener(type, listener) { windowListeners.push({type, listener}); },
    ResizeObserver: SizeWatcher,
    refreshAllTabAlerts: () => alertReads.push(clock.now),
    URL, URLSearchParams, JSON, Math, Date: PageDate, Object, Array, String, Number, Promise, console,
    AbortController, crypto: require('node:crypto').webcrypto,
    document: doc,
    location: {
      href: 'https://clinic.invalid/carlos/schedule/workspace?mode=' + config.mode,
      reload: () => reloads.push(true)
    },
    history: {replaceState() {}},
    localStorage: options.storage || {getItem: () => null, setItem() {}},
    sessionStorage: {getItem: () => null, setItem() {}},
    innerWidth: 1400, innerHeight: 900,
    setTimeout: (callback, delay) => {
      if (!delay) soon.push(callback);
      return 0;
    },
    clearTimeout() {}, setInterval: (callback, delay) => timers.push({callback, delay}), clearInterval() {},
    confirm: (question) => {
      questions.push(question);
      return options.confirm ? options.confirm.shift() : true;
    },
    alert: (message) => alerts.push(message),
    // Its answer is the window, or null when the browser blocks it (page.blockPopups).
    popupPage: (height, width, url) => {
      if (blocked.popups) return null;
      popups.push({kind: 'own', url});
      return {closed: false};
    },
    popupPage2: (url, name) => {
      if (blocked.popups) return null;
      popups.push({kind: name, url});
      return {closed: false};
    },
    open: (url, name, features) => {
      const window = {url, name, features, closed: false, close() { this.closed = true; }};
      opened.push(window);
      return window;
    },
    FullCalendar: {Calendar: FakeCalendar}, Event,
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
          return {
            mode: () => options.navigationMode || 'popup',
            openWindow: (height, width, url, name) => (blocked.popups ? null : popups.push({kind: name, url})),
            openTab: (url) => (blocked.popups ? null : popups.push({kind: 'tab', url}))
          };
        },
        features: (height, width) => 'height=' + height + ',width=' + width
      },
      quickSearch: options.quickSearch || null,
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
    shownMessages, shownWeek, alertReads, clock, visitsStored,
    /** Whether the browser blocks the windows this page opens from now on. */
    blockPopups: (block) => { blocked.popups = block; },
    /** Something that happens on the page as a whole. */
    pageEvent: (type, event = {}) => pageListeners.filter((entry) => entry.type === type)
      .forEach((entry) => entry.listener(event)),
    /** The main button goes down on the calendar, and is let go. */
    press: () => byId('sw-calendar').fire('pointerdown', {isPrimary: true, button: 0}),
    letGo() {
      this.pageEvent('pointerup');
      this.soon();
    },
    /** What was put off to right after the browser's current event. */
    soon: () => soon.splice(0).forEach((callback) => callback()),
    /** What the browser tells the window, printing among it. */
    windowEvent: (type, event = {}) => windowListeners.filter((entry) => entry.type === type)
      .forEach((entry) => entry.listener(event)),
    /** Whether the keyboard put the focus where it is (:focus-visible). */
    keyboard: (used) => { focused.keyboard = used; },
    /** The element an appointment is drawn in. */
    visit: (id) => calendar.drawn.find((entry) => entry.event.id === id).el,
    /** What a ResizeObserver tells the page once an element it watches has its size. */
    sized: (node) => sizeWatchers.filter((watcher) => watcher.watched.has(node))
      .forEach((watcher) => watcher.callback([{target: node}])),
    /** Elements currently watched by every ResizeObserver on the page. */
    watchedSizes: () => sizeWatchers.flatMap((watcher) => Array.from(watcher.watched)),
    /** The refresh timer's turn. */
    poll: () => timers.forEach((timer) => timer.callback()),
    pollDelays: () => timers.map((timer) => timer.delay),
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
