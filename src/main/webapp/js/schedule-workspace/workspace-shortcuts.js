/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the legacy schedule's keyboard shortcuts.
 *
 * Alt+letter opens what the legacy day and month sheets open (Admin, Calendar, eDoc, Resources,
 * Help, Tickler, Lab, Msg, Month, Con, Report, Pref, Search, Today, View all, Workflow, and on the
 * month view Billing), and Ctrl+Q signs out. The key codes and the addresses come from the server
 * (config.shortcuts), which reads the codes from the same message keys the legacy pages use
 * (global.adminShortcut and so on). Pressing "*" shows or hides the appointment reasons of every
 * provider on the screen, as the "*" header buttons do one provider at a time.
 *
 * None of them fires while the user is typing in a field. A list is not typing for the Alt and Ctrl
 * shortcuts: it keeps the focus after a choice, and no list acts on them.
 */
(function (root, factory) {
  'use strict';
  var shortcuts = factory(root);
  if (typeof module === 'object' && module.exports) {
    module.exports = shortcuts;
  } else {
    root.CarlosScheduleWorkspace = root.CarlosScheduleWorkspace || {};
    root.CarlosScheduleWorkspace.shortcuts = shortcuts;
  }
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  /** Shortcuts the page carries out itself; every other kind opens the address the server sent. */
  var ACTIONS = ['calendar', 'month', 'today', 'viewall', 'logout'];

  /** Shortcuts whose address may be outside CARLOS: the clinic's own resource and help pages. */
  var EXTERNAL = ['resources', 'help'];

  /** The key code of a key event, as the legacy pages compare it (A is 65). */
  function keyCodeOf(event) {
    if (event.keyCode) {
      return event.keyCode;
    }
    var letter = /^Key([A-Z])$/.exec(event.code || '');
    return letter ? letter[1].charCodeAt(0) : 0;
  }

  /** Whether the key went to something the user types in. */
  function isTyping(target) {
    if (!target || target.nodeType !== 1) {
      return false;
    }
    if (target.isContentEditable) {
      return true;
    }
    var tag = String(target.tagName || '').toLowerCase();
    if (tag === 'textarea') {
      return true;
    }
    if (tag !== 'input') {
      return false;
    }
    var type = String(target.type || 'text').toLowerCase();
    return ['button', 'submit', 'reset', 'checkbox', 'radio', 'image', 'file', 'range', 'color'].indexOf(type) === -1;
  }

  /**
   * The shortcut a key event asks for, or null: Alt with the shortcut's key, or Ctrl+Q for
   * logout. A month-only shortcut (Billing) answers only on the month view.
   */
  function match(event, list, mode) {
    if (!event || event.defaultPrevented || event.isComposing || event.repeat) {
      return null;
    }
    var code = keyCodeOf(event);
    var alt = !!event.altKey && !event.ctrlKey && !event.metaKey;
    var ctrl = !!event.ctrlKey && !event.altKey && !event.metaKey;
    for (var i = 0; i < (list || []).length; i++) {
      var shortcut = list[i];
      if (!shortcut || shortcut.keyCode !== code) {
        continue;
      }
      if (shortcut.monthOnly && mode !== 'month') {
        continue;
      }
      if (shortcut.kind === 'logout' ? ctrl : alt) {
        return shortcut;
      }
    }
    return null;
  }

  /** Whether the key is the reason toggle: "*" with no modifier but Shift. */
  function isReasonKey(event) {
    return !!event && event.key === '*' && !event.altKey && !event.ctrlKey && !event.metaKey
      && !event.defaultPrevented && !event.isComposing && !event.repeat;
  }

  /** Whether a shortcut's address may be opened from this page. */
  function openable(shortcut, contextPath) {
    var url = shortcut && shortcut.url;
    if (typeof url !== 'string' || url === '' || /[\u0000-\u001f\\]/.test(url)) {
      return false;
    }
    if (url.charAt(0) === '/') {
      // The clinic's own pages may be anywhere on its server, as the legacy schedule opens them.
      return url.charAt(1) !== '/'
        && (EXTERNAL.indexOf(shortcut.kind) !== -1 || url.indexOf((contextPath || '') + '/') === 0);
    }
    if (EXTERNAL.indexOf(shortcut.kind) === -1) {
      return false;
    }
    try {
      var parsed = new URL(url);
      return parsed.protocol === 'https:' || parsed.protocol === 'http:';
    } catch (invalid) {
      return false;
    }
  }

  /**
   * Binds the shortcuts to the page.
   *
   * options: config (page settings: contextPath, shortcuts, toggleReasonByProvider),
   *          actions: calendar(), month(), today(), viewall(), logout(), toggleReasons(), mode()
   */
  function install(options) {
    var doc = root.document;
    var config = options.config;
    var actions = options.actions;
    var list = Array.isArray(config.shortcuts) ? config.shortcuts : [];
    var ctx = config.contextPath || '';

    function run(shortcut) {
      if (ACTIONS.indexOf(shortcut.kind) !== -1) {
        actions[shortcut.kind]();
        return true;
      }
      if (!openable(shortcut, ctx)) {
        return false;
      }
      if (shortcut.kind === 'admin') {
        root.newWindow(shortcut.url, 'admin');
      } else {
        root.popupOscarRx(shortcut.height || 700, shortcut.width || 1024, shortcut.url);
      }
      return true;
    }

    function onKey(event) {
      if (isTyping(event.target)) {
        return;
      }
      var inList = String((event.target && event.target.tagName) || '').toLowerCase() === 'select';
      if (config.toggleReasonByProvider && !inList && isReasonKey(event)) {
        event.preventDefault();
        actions.toggleReasons();
        return;
      }
      var shortcut = match(event, list, actions.mode());
      if (shortcut && run(shortcut)) {
        event.preventDefault();
        event.stopPropagation();
      }
    }

    doc.addEventListener('keydown', onKey);
    return {
      remove: function () {
        doc.removeEventListener('keydown', onKey);
      }
    };
  }

  return {
    ACTIONS: ACTIONS,
    keyCodeOf: keyCodeOf,
    isTyping: isTyping,
    match: match,
    isReasonKey: isReasonKey,
    openable: openable,
    install: install
  };
});
