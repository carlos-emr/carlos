/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';

// Runs src/main/webapp/share/javascript/mainMenu.js in a Node VM with just enough of a page
// around it (the script tag, the #contextPath input, the menu table, window and location) to
// drive its delegated click handler the way a browser would. Shared by main-menu-csp.test.js and
// clinic-help-link.test.js.

const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.resolve(__dirname, '..', '..');
const scriptFile = path.join(root, 'src/main/webapp/share/javascript/mainMenu.js');
const menuFile = path.join(root, 'src/main/webapp/WEB-INF/jsp/provider/mainMenu.jsp');

const HELPERS = ['popupPage2', 'popupPage', 'popupOscarRx', 'popup', 'newWindow', 'popupInboxManager'];

/**
 * Loads mainMenu.js. Options:
 *   scheduleNav  the data-schedule-nav value the server rendered (default false)
 *   scheduleRoot the data-schedule-root value (default false): the menu on the Schedule Workspace
 *   href         the page address (default a schedule address)
 *   helpers      false to leave the page without popup helpers, so the fallbacks install
 *   globals      extra globals the page defines before the menu (review, popupTab, ...)
 *   elements     extra elements by id
 */
function loadMainMenu(options = {}) {
  const {
    scheduleNav = false,
    scheduleRoot = false,
    href = 'https://clinic.invalid/carlos/provider/providercontrol?year=2026&month=12&day=21&viewall=1',
    helpers = true,
    globals = {},
    elements = {},
  } = options;
  const calls = [];
  const opened = [];
  let clickHandler = null;
  let bindings = 0;
  const menu = {
    attributes: new Map([['data-carlos-main-menu', '']]),
    hasAttribute(name) { return this.attributes.has(name); },
    setAttribute(name, value) { this.attributes.set(name, String(value)); },
    addEventListener(type, handler) {
      if (type === 'click') {
        clickHandler = handler;
        bindings++;
      }
    },
    contains(node) { return Boolean(node && node.inMenu); },
  };
  const byId = {contextPath: {value: '/carlos'}, ...elements};
  const sandbox = {
    URL,
    JSON,
    console,
    location: {href},
    innerHeight: 900,
    innerWidth: 1400,
    document: {
      currentScript: {getAttribute: name => (name === 'data-schedule-nav' ? String(scheduleNav)
        : name === 'data-schedule-root' ? String(scheduleRoot) : null)},
      getElementById: id => byId[id] || null,
      querySelector: selector => (selector === 'table[data-carlos-main-menu]' ? menu : null),
    },
    addEventListener() {},
    open: (...args) => {
      opened.push(args);
      return {focus() {}};
    },
  };
  if (helpers) {
    for (const name of HELPERS) {
      sandbox[name] = (...args) => calls.push([name, args]);
    }
  }
  Object.assign(sandbox, globals);
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(fs.readFileSync(scriptFile, 'utf8'), sandbox, {filename: 'mainMenu.js'});

  /** Clicks an entry carrying the given attributes; returns the event so callers can read it. */
  function click(attributes, {altKey = false, inMenu = true} = {}) {
    const entry = {
      inMenu,
      getAttribute: name => (Object.hasOwn(attributes, name) ? attributes[name] : null),
      hasAttribute: name => Object.hasOwn(attributes, name),
      closest() {
        return Object.hasOwn(attributes, 'data-menu-url') || Object.hasOwn(attributes, 'data-menu-action')
          ? this : null;
      },
    };
    const event = {
      target: entry,
      altKey,
      defaultPrevented: false,
      preventDefault() { this.defaultPrevented = true; },
    };
    clickHandler.call(menu, event);
    return event;
  }

  return {sandbox, calls, opened, click, menu, bindings: () => bindings};
}

module.exports = {loadMainMenu, scriptFile, menuFile, root};
