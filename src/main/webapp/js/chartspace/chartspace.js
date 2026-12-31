/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * ChartSpace page shell: builds one card per block, loads each block, and
 * places the cards in their region (or the hidden panel) from the load state.
 * DOM is built with createElement/textContent only.
 *
 * Box sizing (#4349): a loaded box shows --cs-visible-rows rows. When it has more, the count in
 * its header becomes a "6 of 18" button and the last row fades, so a box that is showing
 * everything is visibly different from one that is not, without spending a row on it. The box
 * opens in place (overlaying the boxes below) on hover when the provider's preference allows it,
 * on keyboard focus, or pinned by the header button. The card reserves the closed height so
 * opening never moves the column.
 *
 * Fit to screen: on anything wider than a phone, each side column gets the window height below
 * its top, and its rows are shared among its boxes (allocateRows), so the last box is on screen
 * without scrolling, as far as the window allows. --cs-visible-rows applies where nothing is
 * fitted (phones, the hidden panel, and the area above the notes unless it has a height).
 *
 * Page sizes (the layout's sizes, set in the editor): the side columns' widths, and above the
 * notes how many boxes sit side by side and how tall the area is. With a height, each line of
 * boxes there gets an equal share of it (fitTop); without one, each box shows its own rows. The
 * area never takes the room the encounter notes need (topRoom): as it grows the notes shrink, down
 * to their minimum (chartspace-notes.js), and no further.
 *
 * Opening direction: when a box opens it stays inside the window (placeOpen). It opens downwards
 * when it fits; otherwise it moves up just enough, never above the sticky patient bar; and if
 * even the whole window cannot hold its rows it shows what fits and scrolls inside the box, so
 * opening a box never makes the page scroll.
 *
 * Search (chartspace-search.js): the field in the patient bar filters every box as you type, and
 * the encounter notes are searched on the server (chartspace-note-hits.js). A box
 * then counts, sizes and opens on its matching rows only; one whose rows all miss shrinks to a
 * dimmed title bar, and a tucked or off box with matches comes back into its column. "/" jumps to
 * the field and Escape empties it.
 *
 * Refresh: a window that changes the chart says which box changed on the patient's
 * BroadcastChannel, carlos_chart_refresh_<demographicNo>, as {block: <block id>} or, from the
 * legacy eChart (its reloadNav), {nav: <legacy command>}; the Tickler popups' own
 * carlos_tickler_refresh_<demographicNo> counts as the ticklers box. Only that box is fetched
 * again; its rows stay until the new ones arrive, and it is outlined for a moment afterwards.
 */
(function (root) {
  'use strict';

  function el(tag, className, content) {
    var node = root.document.createElement(tag);
    if (className) {
      node.className = className;
    }
    if (content !== undefined) {
      node.textContent = content;
    }
    return node;
  }

  /**
   * className without the given class names. Split on spaces rather than matched with a pattern
   * such as /\s*is-hover\b/, which backtracks over runs of spaces and also strips the end of a
   * longer name ("this-hover").
   */
  function withoutClasses(className, names) {
    return String(className || '').split(' ').filter(function (name) {
      return name !== '' && names.indexOf(name) === -1;
    }).join(' ');
  }

  // Settled state -> i18n key of the short message written to #cs-announcer.
  var ANNOUNCE = {
    OK: 'announceLoaded',
    EMPTY: 'announceEmpty',
    NO_ACCESS: 'announceNoAccess',
    ERROR: 'announceError',
    CHANGED: 'announceChanged'
  };

  /** Replaces {0}, {1}, ... in pattern with args as plain text (no MessageFormat). */
  function fmt(pattern, args) {
    return String(pattern || '').replace(/\{(\d)\}/g, function (match, index) {
      return args[index] !== undefined ? String(args[index]) : match;
    });
  }

  // Fallback for the --cs-visible-rows variable in chartspace.css.
  var DEFAULT_VISIBLE_ROWS = 6;

  /** A positive whole-number CSS variable from the page, or the fallback (no CSS, tests). */
  function cssCount(name, fallback) {
    try {
      var value = Number.parseInt(root.getComputedStyle(root.document.body).getPropertyValue(name), 10);
      return value > 0 ? value : fallback;
    } catch (e) {
      return fallback;
    }
  }

  /**
   * Shares a column's row budget among its boxes: every box with rows gets one, then one more at a
   * time in turn while the budget lasts. A short box shows all its rows; the long ones split what
   * is left evenly. Never gives a box more rows than it has, or a box with rows fewer than one.
   *
   * @param {number[]} totals rows each box has
   * @param {number} budget rows the column has room for
   * @return {number[]} rows to show for each box
   */
  function allocateRows(totals, budget) {
    var rows = totals.map(function (total) {
      return total > 0 ? 1 : 0;
    });
    var left = budget - rows.reduce(function (a, b) {
      return a + b;
    }, 0);
    var grew = true;
    while (left > 0 && grew) {
      grew = false;
      for (var i = 0; i < rows.length && left > 0; i++) {
        if (rows[i] < totals[i]) {
          rows[i]++;
          left--;
          grew = true;
        }
      }
    }
    return rows;
  }

  // Phones stack the columns (chartspace.css), so nothing is fitted there.
  var PHONE_QUERY = '(max-width: 639.98px)';
  // Fallback row height in px when no row has been drawn yet (18px is the CSS default).
  var DEFAULT_ROW_PX = 18;
  // chartspace-editor.js's key: set when the page reloads to come back in editing.
  var EDITOR_REOPEN_KEY = 'chartspace.editing.reopen';
  // A layout the template editor changed for one chart and the provider has not saved
  // ({demographicNo, layout}), kept in the chart window's own storage: it lasts while that window
  // shows that patient, and goes when it opens another (or closes).
  var TEMPORARY_KEY = 'chartspace.layout.temporary';
  var TEMPLATE_FEATURES = 'width=1400,height=900,resizable=yes,scrollbars=yes';
  // The first load: these blocks take longest on the server (they read and parse the most), so each
  // is asked for alone; the others are asked for in groups of BATCH_SIZE (loadAll).
  var SOLO_BLOCKS = ['preventions', 'labs', 'hrm', 'forms'];
  var BATCH_SIZE = 6;
  // Boxes side by side above the notes when the layout does not say (chartspace.css --cs-top-cols).
  var DEFAULT_TOP_COLUMNS = 2;
  // Fallback for --cs-expand-rows, and the gap an open box keeps from the window's edges.
  var DEFAULT_EXPAND_ROWS = 20;
  var EDGE_PX = 4;

  /**
   * Where an open box goes so that it stays inside the window.
   *
   * @param {number} top the box's closed top, in window pixels
   * @param {number} rowPx row height (the header is one more row's worth, headPx)
   * @param {number} headPx header height
   * @param {number} total rows the box has
   * @param {number} expandRows most rows an open box shows (--cs-expand-rows)
   * @param {number} roomTop highest pixel the box may use (below the sticky patient bar)
   * @param {number} roomBottom lowest pixel the box may use
   * @return {{rows: number, shift: number}} rows to show open and how far to move the box up
   */
  function openPlacement(top, rowPx, headPx, total, expandRows, roomTop, roomBottom) {
    var fits = Math.max(1, Math.floor((roomBottom - roomTop - headPx) / rowPx));
    var rows = Math.min(total, expandRows, fits);
    var bottom = top + headPx + rows * rowPx;
    var shift = Math.max(0, Math.min(bottom - roomBottom, top - roomTop));
    return { rows: rows, shift: shift };
  }

  /**
   * Puts nodes into parent in the given order, after any children it does not manage (a heading),
   * moving a node only when it is out of place. Moving a node drops keyboard focus inside it and
   * cancels a drag that started on it, so a re-placement that changes nothing must touch nothing.
   */
  function order(parent, nodes) {
    var managed = nodes.slice();
    var kids = parent.children || [];
    var at = 0;
    while (at < kids.length && managed.indexOf(kids[at]) === -1 && !kids[at].getAttribute('data-block')) {
      at++;
    }
    managed.forEach(function (node, index) {
      var current = parent.children[at + index] || null;
      if (current !== node) {
        parent.insertBefore(node, current);
      }
    });
  }

  /**
   * Rows a block shows: every renderer draws its items as the one list in its body. Rows a search
   * hid are not counted, so a box sizes and counts on its matches.
   */
  function itemCount(body) {
    var kids = body.children || [];
    for (var i = 0; i < kids.length; i++) {
      if (kids[i].tagName === 'UL') {
        return kids[i].children.filter ? kids[i].children.filter(shown).length
          : Array.prototype.filter.call(kids[i].children, shown).length;
      }
    }
    return 0;
  }

  // A wrapping partial-result warning needs natural height. The drawer still counts its list.
  function rowsForSizing(body) {
    var first = (body.children || [])[0];
    return first && first.tagName === 'P' ? 0 : itemCount(body);
  }

  function shown(row) {
    return !row.hidden;
  }

  // Waits this long after the last keystroke before searching, so typing stays smooth.
  var SEARCH_DELAY_MS = 80;
  // One change can arrive on two channels (a tickler save): requests this close are one reload.
  var REFRESH_DELAY_MS = 250;
  // How long a reloaded box stays outlined.
  var REFRESHED_MS = 1800;
  var CHART_CHANNEL = 'carlos_chart_refresh_';
  var TICKLER_CHANNEL = 'carlos_tickler_refresh_';

  function own(object, key) {
    return !!object && typeof key === 'string' && Object.prototype.hasOwnProperty.call(object, key);
  }

  /** A value as JSON text that does not depend on the order of its objects' keys. */
  function canonical(value) {
    if (Array.isArray(value)) {
      return '[' + value.map(canonical).join(',') + ']';
    }
    if (value && typeof value === 'object') {
      // Code-unit order, not localeCompare: the key order must not depend on the browser's
      // locale, and no two different keys may compare equal.
      return '{' + Object.keys(value).sort(function (a, b) {
        return a < b ? -1 : (a > b ? 1 : 0);
      }).map(function (key) {
        return JSON.stringify(key) + ':' + canonical(value[key]);
      }).join(',') + '}';
    }
    return JSON.stringify(value === undefined ? null : value);
  }

  /**
   * A widget's definition (type, title, settings) as text that does not depend on key order, so a
   * layout the server sent back and one the editor built compare equal when they say the same.
   */
  function widgetKey(widget) {
    var w = widget && typeof widget === 'object' ? widget : {};
    return canonical({ type: w.type, title: w.title, settings: w.settings || {} });
  }

  /**
   * What a widget's data is read for: its type and settings, as text that does not depend on key
   * order. A block answer names the ones it was read for (ChartSpaceBlockAction); the title is
   * not part of it, since it changes only the box's heading.
   */
  function readKey(widget) {
    var w = widget && typeof widget === 'object' ? widget : {};
    return canonical({ type: w.type, settings: w.settings || {} });
  }

  /** This window's unsaved layout for a chart, or null. */
  function readTemporary() {
    try {
      var raw = root.sessionStorage.getItem(TEMPORARY_KEY);
      var kept = raw ? JSON.parse(raw) : null;
      return kept && typeof kept === 'object' ? kept : null;
    } catch (e) {
      return null;
    }
  }

  /** Keeps (or, with null, forgets) this window's unsaved layout; without storage it lasts the page. */
  function writeTemporary(kept) {
    try {
      if (kept) {
        root.sessionStorage.setItem(TEMPORARY_KEY, JSON.stringify(kept));
      } else {
        root.sessionStorage.removeItem(TEMPORARY_KEY);
      }
    } catch (e) {
      // No storage: the change still shows until the page is reloaded.
    }
  }

  /**
   * What the chart that opened the template editor shows: its layout, read through that chart's
   * page (same origin) as JSON. Null when it was not a chart, or it has closed.
   */
  function layoutOfChart(opener) {
    try {
      var chart = opener && !opener.closed && opener.ChartSpace;
      var json = chart && typeof chart.chartLayout === 'function' ? chart.chartLayout() : null;
      var layout = typeof json === 'string' ? JSON.parse(json) : null;
      return layout && typeof layout === 'object' ? layout : null;
    } catch (e) {
      return null;
    }
  }

  /**
   * The versions of the stored layouts the chart's layout is based on (chartLayoutVersions): what
   * the editor opened from it sends back with a save, so that a save of what the chart shows is
   * checked against the version it was made from, not against a layout loaded afterwards. Null when
   * the chart cannot say (closed, or an older page).
   */
  function versionsOfChart(opener) {
    try {
      var chart = opener && !opener.closed && opener.ChartSpace;
      var json = chart && typeof chart.chartLayoutVersions === 'function' ? chart.chartLayoutVersions() : null;
      return validVersions(typeof json === 'string' ? JSON.parse(json) : null);
    } catch (e) {
      return null;
    }
  }

  /** A copy of {provider, clinic} versions when both are strings, else null. */
  function validVersions(value) {
    if (!value || typeof value !== 'object' || typeof value.provider !== 'string' || typeof value.clinic !== 'string') {
      return null;
    }
    return { provider: value.provider, clinic: value.clinic };
  }

  function init(options) {
    var doc = root.document;
    var cs = root.ChartSpace;
    var i18n = options.i18n || {};
    var titles = i18n.titles || {};

    // Block registry: each chartspace-<block>.js file registers itself in
    // window.ChartSpace.blocks. Only the blocks the layout places are built and
    // loaded, so a registered block the layout leaves out costs no request.
    var blocks = cs.blocks || {};
    // Every box and the note search read under this window's chart program (ChartProgramContext).
    if (typeof cs.setChartContext === 'function') {
      cs.setChartContext(options.chartContext, options.appointmentNo);
    }
    // The provider's layout document as the server sent it (ChartSpaceLayout), kept so that edits
    // on the page (chartspace-editor.js) change it and save it; layout is it checked against the
    // blocks this page has and split by mode.
    var serverLayout = options.layout || {};
    // The key the server issued with each of the layout's widgets (ChartSpaceIssuedWidgets): a widget
    // box sends it with its reads, so it is answered from the widget it was built from, never from
    // another widget that has its id elsewhere (the saved layout, another window).
    var serverKeys = options.widgetKeys;
    // The template editor (options.template) has no patient: no notes to search, no notes frame.
    // Opened from a chart, it edits what that chart shows, and that chart only, until saved.
    var template = options.template && typeof options.template === 'object' ? options.template : null;
    var temporary = false;
    // The versions of the stored layouts serverLayout is based on (see versionsOfChart).
    var layoutVersions = validVersions(options.layoutVersions);
    if (template && template.from === 'echart') {
      var shown = layoutOfChart(root.opener);
      if (shown) {
        serverLayout = shown;
        // The editor edits what the chart shows, so its writes are based on the chart's versions.
        // The template's own, of the freshly loaded saved layout, are what Discard goes back to.
        options.savedLayoutVersions = options.layoutVersions;
        options.layoutVersions = versionsOfChart(root.opener) || {};
      }
    } else if (!template) {
      var kept = readTemporary();
      if (kept && kept.demographicNo === String(options.demographicNo || '') && kept.layout) {
        serverLayout = kept.layout;
        // Issued when the template editor checked it; a layout kept without keys reads as changed.
        serverKeys = kept.widgetKeys;
        // Based on the versions the editor had when it checked it; one kept without them is based
        // on none, so a save of it is refused rather than overwrite a layout saved since.
        layoutVersions = validVersions(kept.versions) || {};
        temporary = true;
      } else if (kept) {
        // Another patient's chart opened in this window: its unsaved layout is gone.
        writeTemporary(null);
      }
    }
    // The layout's own widgets (w1, w2...): the data widgets answer the shared row JSON, so they load
    // and render like a list block, under the title the provider gave them.
    var widgetSpecs = new Map();
    // What each widget box was built from: a later layout that gives the same id another type,
    // title or settings needs a reload, because a box is never rebuilt in place.
    var builtWidgets = {};
    // What each widget box's data must have been read for (readKey): an answer read for anything
    // else is not shown.
    var builtReads = {};
    // The server's key for each widget box's definition, which its reads send (chartspace-block-fetch.js).
    var builtKeys = {};
    var layoutKeys = serverKeys && typeof serverKeys === 'object' ? serverKeys : {};
    var layoutWidgets = serverLayout.widgets && typeof serverLayout.widgets === 'object' ? serverLayout.widgets : {};
    Object.keys(layoutWidgets).forEach(function (id) {
      var widget = layoutWidgets[id];
      if (!widget || typeof widget !== 'object' || own(blocks, id)) {
        return;
      }
      var spec = cs.widgets && cs.widgets.get(widget.type);
      // A stale asset or missing module must not take down every other box.
      try {
        if (!spec) {
          throw new Error('unavailable widget');
        }
        blocks[id] = spec.create(cs, id, options, refresh, refit);
      } catch (error) {
        var warning = doc.getElementById('cs-layout-unavailable');
        if (warning) {
          warning.hidden = false;
        }
        return;
      }
      widgetSpecs.set(id, spec);
      titles[id] = typeof widget.title === 'string' ? widget.title : '';
      builtWidgets[id] = widgetKey(widget);
      builtReads[id] = readKey(widget);
      if (own(layoutKeys, id) && typeof layoutKeys[id] === 'string') {
        builtKeys[id] = layoutKeys[id];
      }
    });
    // Boxes are never rebuilt in place, so each widget box reads by the same key for the page's life.
    if (typeof cs.setWidgetKeys === 'function') {
      cs.setWidgetKeys(builtKeys);
    }
    var additions = new Map();
    var showRxLinks = typeof options.carlosRx === 'boolean' && options.demographicNo && !template;
    function chartLayout() {
      var view = cs.layout.normalizeLayout(serverLayout, Object.keys(blocks));
      if (showRxLinks) {
        // An empty list still has a first prescription or allergy to add. Respect explicit tuck/off.
        ['medications', 'allergies'].forEach(function (id) {
          if (view.modes[id] === 'auto') view.modes[id] = 'always';
        });
      }
      additions.forEach(function (_, id) {
        if (view.modes[id] === 'auto') view.modes[id] = 'always';
      });
      return view;
    }
    var layout = chartLayout();
    var layoutEl = doc.getElementById('cs-layout');
    // Off blocks load too: one that turns out to hold data is shown in the hidden
    // panel, because patient data is never hidden silently.
    var ids = layout.top.concat(layout.left, layout.right, layout.hidden, layout.off);

    var regions = {
      top: doc.getElementById('cs-top'),
      left: doc.getElementById('cs-left'),
      right: doc.getElementById('cs-right'),
      hidden: doc.getElementById('cs-hidden-body')
    };
    var toggle = doc.getElementById('cs-hidden-toggle');
    // "More boxes": the toggle is the drawer's title bar; chips name the boxes inside it.
    var drawer = doc.getElementById('cs-drawer');
    var chips = doc.getElementById('cs-drawer-chips');
    var panel = doc.getElementById('cs-hidden-panel');
    var closeBtn = doc.getElementById('cs-hidden-close');
    var panelTitle = doc.getElementById('cs-hidden-title');
    // One page-level polite status region (WCAG 4.1.3). Cards are not live
    // regions, so each settle is announced once, with the block title.
    var announcer = doc.getElementById('cs-announcer');
    var statuses = {};
    var cards = {};
    var boxes = {};
    var chipEls = {};
    var bodies = {};
    var counts = {};
    var mores = {};
    var rxLinks = new Map();
    var expandOnHover = options.expandOnHover !== false;
    if (expandOnHover) {
      doc.body.className = (doc.body.className ? doc.body.className + ' ' : '') + 'cs-hover-expand';
    }
    var visibleRows = cssCount('--cs-visible-rows', DEFAULT_VISIBLE_ROWS);
    var expandRows = cssCount('--cs-expand-rows', DEFAULT_EXPAND_ROWS);
    // Rows per box from fitting its column to the screen; a box not listed uses visibleRows.
    var fitRows = {};
    // The chart search: the query ('' when not searching) and each searched box's matching rows.
    var query = '';
    var matched = {};
    var searchEl = doc.getElementById('cs-search');
    // Called after every fit, so the editor's size handles follow the columns.
    var fitListeners = [];
    var searchSum = doc.getElementById('cs-search-sum');
    // Matching encounter notes (chartspace-note-hits.js): null until the server has answered.
    var notesFound = null;
    var noteHits = null;

    ids.forEach(function (id) {
      var card = el('article', 'cs-block');
      card.setAttribute('data-block', id);
      if (widgetSpecs.has(id)) {
        card.setAttribute('data-widget-type', layoutWidgets[id].type);
      }
      card.setAttribute('data-state', 'LOADING');
      card.setAttribute('aria-busy', 'true');
      var box = el('div', 'cs-box');
      var head = el('div', 'cs-block-head');
      boxes[id] = box;
      head.appendChild(el('h3', 'cs-block-title', titles[id] || ''));
      if (showRxLinks && (id === 'medications' || id === 'allergies')) {
        var label = options.carlosRx ? 'CARLOS Rx' : 'Rx';
        var link = el('a', 'cs-rx-link text-reset text-nowrap text-decoration-underline', label);
        var paths = options.carlosRx
          ? {medications: '/carlosrx/prescribe', allergies: '/carlosrx/allergies'}
          : {medications: '/rx/choosePatient', allergies: '/rx/showAllergy'};
        var path = paths[id];
        link.setAttribute('href', options.contextPath + path + '?demographicNo=' + encodeURIComponent(options.demographicNo)
            + (options.chartContext ? '&chartContext=' + encodeURIComponent(options.chartContext) : ''));
        link.setAttribute('target', '_blank');
        // Only these fixed same-origin Rx routes need the opener to paste into the active note.
        link.setAttribute('rel', 'opener');
        link.setAttribute('aria-label', (titles[id] || '') + ' — ' + label);
        rxLinks.set(id, {head: head, link: link});
      }
      var count = el('span', 'cs-block-count');
      count.hidden = true;
      head.appendChild(count);
      // Replaces the count when the box has more rows than it shows.
      var more = el('button', 'cs-more');
      more.setAttribute('type', 'button');
      more.setAttribute('aria-expanded', 'false');
      more.hidden = true;
      more.addEventListener('click', function () {
        setPinned(id, card.className.indexOf('is-open') === -1);
      });
      // A box opens from its title bar (after the hover delay, in CSS) and stays open while the
      // pointer is over it, so its rows are free for their own detail (chartspace-tip.js). It is
      // placed before it opens.
      head.addEventListener('mouseenter', function () {
        placeOpen(id);
        if (expandOnHover && card.className.indexOf(' is-hover') === -1) {
          card.className += ' is-hover';
        }
      });
      card.addEventListener('mouseleave', function () {
        card.className = withoutClasses(card.className, ['is-hover']);
        unshut(card, 'hover');
        if (!card.contains(doc.activeElement)) {
          unshut(card, 'focus');
        }
      });
      card.addEventListener('focusin', function (event) {
        if (!(event.relatedTarget && card.contains(event.relatedTarget))) {
          unshut(card, 'focus'); // focus coming in from outside: a new visit opens the box
        }
        placeOpen(id);
      });
      card.addEventListener('focusout', function (event) {
        if (event.relatedTarget && card.contains(event.relatedTarget)) {
          return;
        }
        unshut(card, 'focus');
        if (card.className.indexOf('is-hover') === -1) {
          unshut(card, 'hover');
        }
      });
      head.appendChild(more);
      // Shown (CSS) while a search finds nothing in a box that has rows.
      head.appendChild(el('span', 'cs-nomatch', i18n.searchNoMatch || ''));
      box.appendChild(head);
      var body = el('div', 'cs-block-body');
      body.appendChild(el('p', 'cs-state cs-state-loading', i18n.msgLoading || ''));
      box.appendChild(body);
      card.appendChild(box);
      cards[id] = card;
      bodies[id] = body;
      counts[id] = count;
      mores[id] = more;
      statuses[id] = 'LOADING';
    });

    /** Text for one state of the count or the "more" bar: shown closed, or shown open. */
    function swap(node, closedText, openText) {
      while (node.firstChild) {
        node.removeChild(node.firstChild);
      }
      node.appendChild(el('span', 'cs-when-closed', closedText));
      node.appendChild(el('span', 'cs-when-open', openText));
    }

    function boxSettings(id) {
      var all = serverLayout.boxes && typeof serverLayout.boxes === 'object' ? serverLayout.boxes : {};
      var box = Object.prototype.hasOwnProperty.call(all, id) ? all[id] : null;
      return box && typeof box === 'object' ? box : {};
    }

    /** The box's own "rows to show" setting: Infinity for no limit, or 0 for the default. */
    function ownRows(id) {
      return cs.layout.rowLimit(id, boxSettings(id).rows);
    }

    /**
     * Whether a loaded box is sized by height rather than by rows: one whose block can fit its
     * content to a height (the Photos widget scales its photo, chartspace-photo.js fitTo). Such a
     * box takes part in sharing a column's height like a list, asking for the rows its content
     * would like (wantRows) and drawing itself in the rows it gets.
     */
    function resizable(id) {
      var block = blocks[id];
      return statuses[id] === 'OK' && !!block && typeof block.fitTo === 'function' && typeof block.wantRows === 'function';
    }

    /** The rows a loaded box has (a list) or would like (a resizable box), for sharing a column. */
    function rowsOf(id, rowPx) {
      if (statuses[id] !== 'OK') {
        return 0;
      }
      return resizable(id) ? Math.max(0, Math.ceil(blocks[id].wantRows(bodies[id], rowPx)) || 0) : rowsForSizing(bodies[id]);
    }

    /** One row of text in px (--cs-row-h), for turning a resizable box's rows into a height. */
    function rowHeight() {
      try {
        var value = String(root.getComputedStyle(doc.body).getPropertyValue('--cs-row-h') || '').trim();
        var n = Number.parseFloat(value);
        if (/rem$/.test(value)) {
          n *= Number.parseFloat(root.getComputedStyle(doc.documentElement).fontSize) || 16;
        }
        return n > 0 ? n : DEFAULT_ROW_PX;
      } catch (e) {
        return DEFAULT_ROW_PX;
      }
    }

    // A resizable box whose content changed size (a photo loaded) asks for the page to fit again.
    var refitTimer = null;
    function refit() {
      if (!root.setTimeout) {
        return;
      }
      root.clearTimeout(refitTimer);
      refitTimer = root.setTimeout(fit, 30);
    }

    function gapOf(node) {
      return root.getComputedStyle ? (Number.parseFloat(root.getComputedStyle(node).marginBottom) || 0) : 0;
    }

    /**
     * Applies a box's display settings (heading colour, text size, bold heading) to its inner box,
     * not to the card, whose class and style the sizing code owns. Values were checked by the
     * server and again here: only a #rrggbb colour and the listed sizes are used.
     */
    function styleBox(id) {
      var box = boxes[id];
      if (!box || !box.style || typeof box.style.setProperty !== 'function') {
        return; // no styling outside a real browser (tests)
      }
      var settings = boxSettings(id);
      var color = typeof settings.color === 'string' && /^#[0-9a-f]{6}$/i.test(settings.color) ? settings.color : '';
      if (color) {
        box.style.setProperty('--cs-box-color', color);
        box.style.setProperty('--cs-box-fg', cs.edit ? cs.edit.textOn(color) : '#ffffff');
      } else {
        box.style.removeProperty('--cs-box-color');
        box.style.removeProperty('--cs-box-fg');
      }
      var sizes = { sm: 'cs-text-sm', lg: 'cs-text-lg', xl: 'cs-text-xl' };
      box.className = 'cs-box' + (sizes[settings.text] ? ' ' + sizes[settings.text] : '')
        + (settings.bold === true ? ' cs-bold-head' : '');
    }

    function setPinned(id, pinned) {
      var card = cards[id];
      var base = withoutClasses(card.className, ['is-open', 'is-shut-hover', 'is-shut-focus']);
      // "Show less" keeps the box shut against the hover and focus that would hold it open
      // (chartspace.css): the button it was pressed on still has both. unshut ends each as it leaves.
      card.className = base + (pinned ? ' is-open' : ' is-shut-hover is-shut-focus');
      mores[id].setAttribute('aria-expanded', pinned ? 'true' : 'false');
      size(id);
      placeOpen(id);
    }

    /** Ends a "Show less" (setPinned) for the pointer ('hover') or the focus ('focus'). */
    function unshut(card, by) {
      card.className = withoutClasses(card.className, ['is-shut-' + by]);
    }

    /**
     * Sizes a settled card: a loaded list gets the reserved closed height (CSS variable --rows)
     * and its count, which is a button that opens the box when it has more rows than it shows.
     * Any other state keeps its natural height so its message is never clipped.
     */
    function size(id) {
      var card = cards[id];
      if (resizable(id)) {
        // Drawn in the rows the column gave it (or its own setting, or, where nothing is fitted,
        // as large as it would like), never as a list with "6 of 18".
        var limit = ownRows(id) === Infinity ? Infinity : fitRows[id] || ownRows(id) || Infinity;
        card.className = 'cs-block' + (card.className.indexOf('is-hover') !== -1 ? ' is-hover' : '');
        card.removeAttribute('style');
        counts[id].hidden = true;
        mores[id].hidden = true;
        blocks[id].fitTo(bodies[id], limit === Infinity ? Infinity : limit * rowHeight());
        return;
      }
      var total = statuses[id] === 'OK' ? rowsForSizing(bodies[id]) : 0;
      var pinned = card.className.indexOf('is-open') !== -1;
      // A box with no limit shows every row, whatever room the column has.
      var shown = ownRows(id) === Infinity ? total : fitRows[id] || ownRows(id) || visibleRows;
      var hasMore = total > shown;
      var hovered = card.className.indexOf('is-hover') !== -1;
      var shut = (card.className.match(/\bis-shut-(hover|focus)\b/g) || []).join(' ');
      var noMatch = !!query && matched[id] === 0;
      card.className = 'cs-block' + (total ? ' is-sized' : '') + (hasMore ? ' has-more' : '') + (pinned && hasMore ? ' is-open' : '')
        + (hovered ? ' is-hover' : '') + (shut && hasMore ? ' ' + shut : '') + (noMatch ? ' is-nomatch' : '');
      if (!total) {
        card.removeAttribute('style');
        counts[id].hidden = true;
        mores[id].hidden = true;
        return;
      }
      var rows = String(Math.min(total, shown));
      if (card.style && typeof card.style.setProperty === 'function') {
        // Only --rows: an open box keeps where placeOpen put it (--cs-shift, --cs-open-rows).
        card.style.setProperty('--rows', rows);
      } else {
        card.setAttribute('style', '--rows: ' + rows);
      }
      counts[id].hidden = hasMore;
      mores[id].hidden = !hasMore;
      if (!hasMore) {
        counts[id].textContent = String(total);
        counts[id].setAttribute('title', fmt(i18n.countTitle, [total, total]));
        return;
      }
      swap(mores[id], fmt(i18n.countOf, [shown, total]), pinned ? (i18n.showLess || '') : String(total));
      var hint = fmt(expandOnHover ? i18n.moreHover : i18n.moreClick, [total - shown]);
      mores[id].setAttribute('title', hint);
      mores[id].setAttribute('aria-label', fmt(i18n.countTitle, [shown, total]) + '. ' + hint);
    }

    /** Sets where card id goes when open (openPlacement); a no-op outside a real browser window. */
    function placeOpen(id) {
      var card = cards[id];
      if (!card.style || typeof root.innerHeight !== 'number' || !card.getBoundingClientRect) {
        return;
      }
      var total = statuses[id] === 'OK' ? rowsForSizing(bodies[id]) : 0;
      if (!total) {
        return;
      }
      var sample = bodies[id].querySelector('ul > li');
      var rowPx = (sample && sample.getBoundingClientRect().height) || DEFAULT_ROW_PX;
      var headPx = card.querySelector('.cs-block-head').getBoundingClientRect().height || rowPx;
      var header = doc.querySelector('.cs-header');
      var sticky = header && root.getComputedStyle(header).position === 'sticky';
      var roomTop = (sticky ? header.getBoundingClientRect().bottom : 0) + EDGE_PX;
      var place = openPlacement(card.getBoundingClientRect().top, rowPx, headPx, total, expandRows,
        roomTop, root.innerHeight - EDGE_PX);
      card.style.setProperty('--cs-open-rows', String(place.rows));
      card.style.setProperty('--cs-shift', place.shift + 'px');
    }

    /**
     * Fits the two side columns to the window (see the file comment) and re-sizes every card.
     * Without a real browser window (tests) or on a phone, every box uses visibleRows.
     */
    function fit() {
      fitRows = {};
      var fits = typeof root.innerHeight === 'number' && typeof root.matchMedia === 'function'
        && !root.matchMedia(PHONE_QUERY).matches;
      if (fits) {
        // Release stale row clipping and expansion before measuring cards that now use natural
        // height (for example, a block that reloaded into a partial result with incomplete=true).
        ids.forEach(function (id) {
          if (!resizable(id) && (statuses[id] !== 'OK' || rowsForSizing(bodies[id]) === 0)) {
            var card = cards[id];
            if (/\b(is-sized|is-open|has-more)\b/.test(card.className)) {
              card.className = card.className.replace(/\s*\b(is-sized|is-open|has-more)\b/g, '').trim();
            }
            if (card.style && typeof card.style.removeProperty === 'function') {
              card.style.removeProperty('--rows');
              card.style.removeProperty('--cs-open-rows');
              card.style.removeProperty('--cs-shift');
            } else {
              card.removeAttribute('style');
            }
          }
        });
        // Above the notes first: its height decides where the side columns' room is measured from
        // only through the page's own flow, which the side columns do not share.
        fitTop(regions.top);
        ['left', 'right'].forEach(function (region) {
          fitRegion(regions[region]);
        });
      } else if (regions.top && regions.top.style && typeof regions.top.style.removeProperty === 'function') {
        regions.top.style.removeProperty('min-height'); // a phone stacks everything and scrolls
      }
      ids.forEach(size);
      // A box open while another one settles may have moved, or have less room: placed again so it
      // stays inside the window.
      ids.forEach(function (id) {
        var card = cards[id];
        if (/\bis-(open|hover)\b/.test(card.className) || (doc.activeElement !== doc.body && card.contains(doc.activeElement))) {
          placeOpen(id);
        }
      });
      fitListeners.forEach(function (listener) {
        listener();
      });
    }

    /**
     * The layout editor (chartspace-editor.js, the page's largest script), for a provider who may
     * edit. Most chart openings never edit, so unless the page already has it, it is loaded only
     * when "Edit layout" is clicked, and then turns editing on as that click would; or at once when
     * the page reopens in editing (after adding a widget, chartspace-editor.js REOPEN_KEY).
     */
    function startEditor(page) {
      if (cs.editor) {
        cs.editor.attach(page);
        return;
      }
      var button = doc.getElementById('cs-layout-edit');
      if (!options.editorScript || !button) {
        return;
      }
      var loading = null;
      // Shown when the script could not be loaded, so the click is not met with silence; it says
      // that "Edit layout" tries again, and is hidden as soon as it does.
      var failed = doc.getElementById('cs-layout-edit-failed');
      function showFailed(shown) {
        if (failed) {
          failed.hidden = !shown;
        }
      }
      function load() {
        if (!loading) {
          showFailed(false);
          loading = new Promise(function (resolve, reject) {
            var script = doc.createElement('script');
            script.integrity = options.editorIntegrity;
            script.src = options.editorScript;
            script.onload = resolve;
            script.onerror = reject;
            doc.head.appendChild(script);
          }).then(function () {
            return cs.editor.attach(page);
          });
          loading.catch(function () {
            // The editor could not be loaded: the next click tries again.
            loading = null;
            showFailed(true);
          });
        }
        return loading;
      }
      var reopen = false;
      try {
        reopen = root.sessionStorage.getItem(EDITOR_REOPEN_KEY) === '1';
      } catch (e) {
        reopen = false;
      }
      function ignore() {
        // load() has already reset itself for the next click; nothing else to do here.
      }
      // The template editor opens editing at once: editing is what it is for. Both early loads
      // still leave the click below in place, so a script that failed to load is tried again.
      if (options.template) {
        load().then(function (editor) {
          if (editor) {
            editor.open();
          }
        }).catch(ignore);
      } else if (reopen) {
        load().catch(ignore);
      }
      button.addEventListener('click', function first() {
        if (cs.editor) {
          return; // loaded: the editor's own click handler turns editing on
        }
        load().then(function (editor) {
          button.removeEventListener('click', first);
          if (editor) {
            editor.open();
          }
        }).catch(ignore);
      });
    }

    var headerRequest = 0;
    var loadedFields = cs.header ? cs.header.normalize((options.layout || {}).header).flat() : [];

    /** Places the patient bar's items in their rows (chartspace-header.js), from the layout's header. */
    function applyHeader() {
      if (!cs.header) {
        return;
      }
      var rows = cs.header.normalize(serverLayout.header);
      var mine = ++headerRequest;
      var error = doc.getElementById('cs-header-error');
      if (error) {
        error.hidden = true;
      }
      function draw() {
        cs.header.apply({ doc: doc, rows: rows, template: !!template, values: options.headerValues,
          i18n: i18n.header || {} });
      }
      draw();
      if (template || !options.canEdit || !cs.fetchHeader) {
        return;
      }
      var needed = rows.flat().filter(function (id) {
        return cs.header.ITEMS[id] === 'patient' && loadedFields.indexOf(id) === -1;
      });
      if (needed.length) {
        cs.fetchHeader(options.contextPath, needed, options.demographicNo).then(function (values) {
          if (mine !== headerRequest) {
            return;
          }
          if (!values || values.status === 'ERROR') {
            if (error) {
              error.hidden = false;
            }
            return;
          }
          loadedFields = loadedFields.concat(needed);
          options.headerValues = Object.assign({}, options.headerValues, values);
          draw();
          fit();
        });
      }
    }

    /**
     * Applies the layout's page sizes (chartspace-layout.js sizesOf) as CSS variables: on the page
     * for the column widths, which then win over the preset's own (chartspace.css), and on the area
     * above the notes for its boxes side by side and its height. A size not set is removed, so the
     * preset's applies again.
     */
    function applySizes() {
      var sizes = cs.layout.sizesOf(serverLayout.sizes);
      var set = function (node, name, value) {
        if (!node || !node.style || typeof node.style.setProperty !== 'function') {
          return; // no styling outside a real browser (tests)
        }
        if (value === undefined) {
          node.style.removeProperty(name);
        } else {
          node.style.setProperty(name, String(value));
        }
      };
      set(doc.body, '--cs-left-w', sizes.left === undefined ? undefined : sizes.left + '%');
      set(doc.body, '--cs-right-w', sizes.right === undefined ? undefined : sizes.right + '%');
      set(regions.top, '--cs-top-cols', sizes.topColumns);
      set(regions.top, '--cs-top-rows', sizes.topRows);
      if (regions.top) {
        if (sizes.topRows === undefined) {
          regions.top.removeAttribute('data-height');
        } else {
          regions.top.setAttribute('data-height', 'set');
        }
      }
    }

    /**
     * The most height the boxes above the notes may take without leaving the encounter notes less
     * than their minimum (chartspace-notes.js MIN_HEIGHT), measured as the notes frame is sized:
     * down to the bottom of the window as if the page were scrolled to the top. Whatever sits
     * between the boxes and the frame (the list of matching notes, a size handle) is kept too.
     *
     * @return {number} px, Infinity where there is no notes frame to keep
     */
    function topRoom() {
      var frame = doc.getElementById('cs-notes-frame');
      var host = regions.top;
      if (!frame || !host || !frame.getBoundingClientRect || typeof root.innerHeight !== 'number') {
        return Infinity;
      }
      var top = host.getBoundingClientRect();
      var between = Math.max(0, frame.getBoundingClientRect().top - top.bottom);
      var notesMin = cs.notes ? cs.notes.MIN_HEIGHT : 300;
      var gap = cs.notes ? cs.notes.BOTTOM_GAP : 16;
      return Math.max(0, root.innerHeight - (top.top + (root.scrollY || 0)) - between - notesMin - gap);
    }

    /**
     * A box's height with its own rows, worked out rather than measured: a card's drawn height is
     * whatever the previous fit gave it. A card without rows (loading, empty, no access) is as drawn.
     */
    function naturalHeight(card, rowPx) {
      var id = card.getAttribute('data-block');
      var gap = Number.parseFloat(root.getComputedStyle(card).marginBottom) || 0;
      var total = rowsOf(id, rowPx);
      if (!total) {
        return card.getBoundingClientRect().height + gap;
      }
      var own = ownRows(id);
      var rows = own === Infinity ? total : Math.min(total, own || (resizable(id) ? total : visibleRows));
      return card.querySelector('.cs-block-head').getBoundingClientRect().height + gap + rows * rowPx;
    }

    /**
     * Sizes the boxes above the notes. With a height set, it is shared among the lines of boxes
     * there: every box on a line gets the same rows, at most its own rows setting, and at least one,
     * so a height of 0 leaves each box its title bar and one row. Without a height each box shows
     * its own rows. Either way the area never takes the room the notes need (topRoom): a height
     * set taller than the window allows is drawn at what fits, and boxes too tall to fit share
     * what fits. A box with no limit shows every row and may still push the notes down.
     */
    function fitTop(host) {
      if (!host || !host.offsetParent) {
        return;
      }
      var sizes = cs.layout.sizesOf(serverLayout.sizes);
      var cards = Array.prototype.filter.call(host.children, function (card) {
        return card.className.indexOf('cs-block') !== -1;
      });
      var sample = host.querySelector('.cs-block-body > ul > li');
      var rowPx = sample ? sample.getBoundingClientRect().height : DEFAULT_ROW_PX;
      if (!(rowPx > 0)) {
        rowPx = DEFAULT_ROW_PX;
      }
      // Measured with the area at its own height, not the one a previous fit gave it.
      host.style.removeProperty('min-height');
      var room = topRoom();
      var columns = sizes.topColumns || DEFAULT_TOP_COLUMNS;
      var lines = Math.ceil(cards.length / columns);
      var height;
      if (sizes.topRows !== undefined) {
        height = Math.min(sizes.topRows, Math.floor(room / rowPx)) * rowPx;
        host.style.minHeight = height + 'px';
      } else {
        // Each line is as tall as its tallest box; only when they need more than there is room
        // for are they fitted.
        var need = 0;
        for (var line = 0; line < lines; line++) {
          var tallest = 0;
          cards.slice(line * columns, line * columns + columns).forEach(function (card) {
            tallest = Math.max(tallest, naturalHeight(card, rowPx));
          });
          need += tallest;
        }
        if (need <= room) {
          return;
        }
        height = room;
      }
      if (!cards.length) {
        return;
      }
      var perLine = height / lines;
      cards.forEach(function (card) {
        var id = card.getAttribute('data-block');
        var total = rowsOf(id, rowPx);
        if (!total || ownRows(id) === Infinity) {
          return;
        }
        var headPx = card.querySelector('.cs-block-head').getBoundingClientRect().height;
        var gap = Number.parseFloat(root.getComputedStyle(card).marginBottom) || 0;
        var rows = Math.max(1, Math.floor((perLine - headPx - gap) / rowPx));
        var cap = ownRows(id) || (resizable(id) ? total : sizes.topRows === undefined ? visibleRows : rows);
        fitRows[id] = Math.min(rows, cap);
      });
    }

    function fitRegion(host) {
      if (!host || !host.offsetParent) {
        return; // a column the layout hides
      }
      var sample = host.querySelector('.cs-block-body > ul > li');
      var rowPx = sample ? sample.getBoundingClientRect().height : DEFAULT_ROW_PX;
      if (!(rowPx > 0)) {
        rowPx = DEFAULT_ROW_PX;
      }
      // Room from the column's top to the bottom of the window, less half a row of breathing room.
      var room = root.innerHeight - (host.getBoundingClientRect().top + (root.scrollY || 0)) - rowPx / 2;
      var fitted = [];
      var totals = [];
      Array.prototype.forEach.call(host.children, function (card) {
        if (card.className.indexOf('cs-block') === -1) {
          return; // the visually-hidden column heading takes no room
        }
        var id = card.getAttribute('data-block');
        var gap = Number.parseFloat(root.getComputedStyle(card).marginBottom) || 0;
        var total = rowsOf(id, rowPx);
        if (total && ownRows(id) === Infinity) {
          // No limit: every row, taken from the room before the other boxes share it.
          room -= card.querySelector('.cs-block-head').getBoundingClientRect().height + gap + total * rowPx;
        } else if (total) {
          fitted.push(id);
          // A box's own row setting caps its share of the column.
          totals.push(Math.min(total, ownRows(id) || total));
          room -= card.querySelector('.cs-block-head').getBoundingClientRect().height + gap;
        } else {
          room -= card.getBoundingClientRect().height + gap; // loading, empty or no-access message
        }
      });
      if (drawer && drawer.offsetParent && drawer.parentNode === host.parentNode) {
        room -= drawer.getBoundingClientRect().height + gapOf(drawer);
      }
      var rows = allocateRows(totals, Math.floor(room / rowPx));
      fitted.forEach(function (id, index) {
        fitRows[id] = rows[index];
      });
    }

    function isOpen() {
      return !panel.hidden;
    }

    /**
     * "More boxes" opens over the page, below its title bar when there is room, otherwise above it,
     * and never taller than the window allows (it scrolls inside).
     */
    function placeDrawer() {
      if (!drawer || !drawer.getBoundingClientRect || typeof root.innerHeight !== 'number' || !panel.style) {
        return;
      }
      var r = drawer.getBoundingClientRect();
      var below = root.innerHeight - r.bottom - EDGE_PX;
      var above = r.top - EDGE_PX;
      var up = below < 240 && above > below;
      drawer.classList.toggle('opens-up', up);
      panel.style.setProperty('--cs-drawer-max', Math.max(120, up ? above : below) + 'px');
    }

    function setOpen(open) {
      if (open) {
        placeDrawer();
      }
      panel.hidden = !open;
      toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
    }

    function updateToggle(parts) {
      var count = parts.hidden.length;
      var hasData = parts.hiddenHasData;
      var unavailable = parts.hiddenHasError;
      toggle.setAttribute('data-has-data', hasData ? 'true' : 'false');
      toggle.textContent = (i18n.btnHidden || '') + ' (' + count + ')';
      if (hasData) {
        // Grey with a yellow mark, not red: red in the chart means an abnormal result.
        var withData = parts.hidden.filter(function (id) {
          return statuses[id] === 'OK';
        }).length;
        var flag = el('span', 'cs-hidden-flag');
        flag.appendChild(el('span', 'cs-warn-mark', '\u25B2'));
        flag.appendChild(el('span', '', ' ' + fmt(i18n.msgHiddenHasData, [withData])));
        toggle.appendChild(flag);
      }
      if (unavailable) {
        toggle.appendChild(el('span', 'cs-hidden-flag', ' ⚠ ' + (i18n.msgError || '')));
      }
      if (count === 0) {
        toggle.disabled = true;
        if (isOpen()) {
          setOpen(false);
        }
      } else {
        toggle.disabled = false;
      }
    }

    /**
     * One chip per box in "More boxes", boxes with data first: solid with a yellow side and the
     * number of records, or dashed and faded when empty. The toggle opens the boxes themselves; when
     * the provider may edit the layout, a chip can also be dragged back into a column.
     */
    function updateChips(parts) {
      if (!chips) {
        return;
      }
      // Boxes that could not be read (failed, or no access) first, then those with data: neither
      // may pass for an empty box.
      var rank = function (id) {
        return statuses[id] === 'ERROR' || statuses[id] === 'NO_ACCESS' ? 2 : statuses[id] === 'OK' ? 1 : 0;
      };
      var ordered = parts.hidden.slice().sort(function (a, b) {
        return rank(b) - rank(a);
      });
      // Chips are kept and updated, not rebuilt, so one being dragged is never replaced.
      ordered.forEach(function (id) {
        var n = statuses[id] === 'OK' ? itemCount(bodies[id]) : 0;
        var chip = chipEls[id];
        if (!chip) {
          chip = chipEls[id] = el('span', 'cs-chip');
          chip.setAttribute('data-block', id);
          if (options.canEdit && /(^|\s)cs-editing(\s|$)/.test(doc.body.className || '')) {
            // While the layout editor is on, a chip can be dragged back into a column
            // (chartspace-editor.js, which also turns this on and off with the editor).
            chip.setAttribute('draggable', 'true');
          }
        }
        var failed = statuses[id] === 'ERROR' || statuses[id] === 'NO_ACCESS';
        var why = statuses[id] === 'NO_ACCESS' ? (i18n.msgNoAccess || '') : (i18n.msgError || '');
        var label = (titles[id] || '') + (n ? ' ' + n : '') + (failed ? ' !' + statuses[id] : '');
        if (chip.getAttribute('data-label') !== label) {
          chip.setAttribute('data-label', label);
          chip.className = 'cs-chip' + (n ? ' has-data' : '') + (failed ? ' has-error' : '');
          chip.textContent = titles[id] || '';
          if (n) {
            chip.appendChild(el('span', 'cs-chip-n', String(n)));
          }
          if (failed) {
            // Not an empty box: its data could not be read, which the chip says in words too.
            var mark = el('span', 'cs-chip-error', '\u26A0');
            mark.setAttribute('aria-hidden', 'true');
            chip.appendChild(mark);
            chip.setAttribute('title', why);
            chip.setAttribute('aria-label', (titles[id] || '') + ': ' + why);
          } else {
            chip.removeAttribute('title');
            chip.removeAttribute('aria-label');
          }
        }
      });
      Object.keys(chipEls).forEach(function (id) {
        if (ordered.indexOf(id) === -1 && chipEls[id].parentNode) {
          chips.removeChild(chipEls[id]);
        }
      });
      order(chips, ordered.map(function (id) {
        return chipEls[id];
      }));
      if (drawer) {
        drawer.hidden = parts.hidden.length === 0;
      }
    }

    /**
     * Puts "More boxes" at the end of a side column (left or right), or above the notes (null) when
     * both are switched off. It is only moved when its place changes. Named apart from placeDrawer
     * (which sizes the open panel): one name for both made every call, the toggle's and the
     * pointer's included, run this one, and a mouseenter event read as no side.
     */
    function dockDrawer(side) {
      if (!drawer || !drawer.parentNode || !regions.top) {
        return;
      }
      if (side && regions[side]) {
        var column = regions[side].parentNode;
        if (column.lastChild !== drawer) {
          column.appendChild(drawer);
        }
      } else if (regions.top.nextSibling !== drawer) {
        regions.top.parentNode.insertBefore(drawer, regions.top.nextSibling);
      }
    }

    function place() {
      var parts = cs.layout.partition(layout, statuses, query ? matched : null);
      var focusWasInPanel = panel.contains(doc.activeElement);
      var placed = {};
      ['top', 'left', 'right', 'hidden'].forEach(function (region) {
        parts[region].forEach(function (id) {
          placed[id] = true;
        });
        order(regions[region], parts[region].map(function (id) {
          return cards[id];
        }));
      });
      // An off block without data, or one an edit turned off, leaves the page.
      ids.forEach(function (id) {
        if (!placed[id] && cards[id].parentNode) {
          cards[id].parentNode.removeChild(cards[id]);
        }
      });
      updateToggle(parts);
      updateChips(parts);
      // A side column switched off (layout.closed) is never shown. One with nothing shown gives
      // its width to the main area, except while the layout is edited: then it stays, empty, as a
      // place to drop a box. "More boxes" is at the end of the right column, or of the left one
      // when the right is off, or above the notes when both are; the right column stays while it
      // holds "More boxes" with anything in it.
      if (layoutEl) {
        var editing = options.canEdit && /(^|\s)cs-editing(\s|$)/.test(doc.body.className || '');
        var drawerSide = !layout.closed.right ? 'right' : (!layout.closed.left ? 'left' : null);
        dockDrawer(drawerSide);
        var shows = function (side) {
          return !layout.closed[side] && (editing || parts[side].length > 0
              || (side === drawerSide && parts.hidden.length > 0));
        };
        layoutEl.setAttribute('data-empty-left', shows('left') ? 'false' : 'true');
        layoutEl.setAttribute('data-empty-right', shows('right') ? 'false' : 'true');
      }
      if (focusWasInPanel && !panel.contains(doc.activeElement)) {
        toggle.focus();
      }
    }

    function addLink(path, text, opener) {
      var link = el('a', '', text);
      link.setAttribute('href', path);
      link.setAttribute('target', '_blank');
      link.setAttribute('rel', opener ? 'opener' : 'noopener');
      return link;
    }

    function addFailed() {
      root.alert(i18n.msgError);
    }

    // The notes window owns the duplicate-form check and registers measurement popups for
    // transfer into the active note. A new window avoids reusing a different chart's opener.
    function openChoice(id, choice, index) {
      var frame = doc.getElementById('cs-notes-frame');
      var notes = frame && frame.contentDocument && frame.contentWindow;
      var method = id === 'forms' ? 'openEncounterForm' : 'popupPage';
      if (!notes || typeof notes[method] !== 'function'
          || String(notes.demographicNo) !== String(options.demographicNo)) {
        addFailed();
        return;
      }
      var path = options.contextPath + choice.path;
      var name = 'cs_' + id + '_' + options.demographicNo + '_' + index + '_' + Date.now();
      followedFrom[id] = true;
      if (id === 'forms') {
        notes.openEncounterForm(path, name, choice.label);
      } else {
        notes.popupPage(500, 1000, name, path);
      }
    }

    // The chooser is a native dialog so a sized box or the drawer cannot clip its choices.
    var menus = new Map();
    function showChoices(head, id, label, choices) {
      var dialog = el('dialog', 'cs-add-menu');
      function discard() {
        if (menus.get(id) === dismiss) menus.delete(id);
        dialog.remove();
      }
      function dismiss() {
        dialog.close();
        // Opening an editor can put this window in the background before the close event fires.
        discard();
      }
      dialog.setAttribute('aria-label', label);
      var header = el('header');
      header.appendChild(el('strong', '', label));
      var close = el('button', 'btn btn-sm btn-outline-secondary', i18n.close);
      close.type = 'button';
      close.addEventListener('click', dismiss);
      header.appendChild(close);
      dialog.appendChild(header);
      choices.forEach(function (choice, index) {
        var option = el('button', 'cs-option', choice.label);
        option.type = 'button';
        option.addEventListener('click', function () {
          dismiss();
          openChoice(id, choice, index);
        });
        dialog.appendChild(option);
      });
      dialog.addEventListener('keydown', function (event) { event.stopPropagation(); });
      menus.set(id, dismiss);
      dialog.addEventListener('close', discard);
      head.appendChild(dialog);
      dialog.showModal();
    }

    // A fresh answer replaces the previous permission and menu, even on denial or failure.
    function updateAdd(id, choices, rx) {
      if (menus.has(id)) menus.get(id)();
      var old = additions.get(id);
      if (old) {
        old.remove();
        additions.delete(id);
      }
      if (template || !options.demographicNo || !Array.isArray(choices) || !choices.length || !choices[0]) return;
      var head = counts[id].parentNode;
      var label = i18n.add + ' — ' + titles[id];
      var control;
      if (rx && choices[0].editor === 'rx') {
        control = addLink(rx.link.getAttribute('href'), '+', true);
      } else if (choices[0].editor === 'cpp' && cs.notes && cs.notes.addCpp) {
        control = el('button', '', '+');
        control.type = 'button';
        control.addEventListener('click', function () {
          if (isOpen()) setOpen(false);
          cs.notes.addCpp(doc, options.demographicNo, id, function () {
            refresh(id);
            refresh('unresolvedIssues');
          }, addFailed);
        });
      } else {
        choices = choices.filter(function (item) {
          return item && typeof item.path === 'string' && /^\/[a-zA-Z]/.test(item.path)
            && !/[\\\x00-\x1f]/.test(item.path);
        });
        if (!choices.length) return;
        if (id === 'forms' || id === 'measurements') {
          control = el('button', '', '+');
          control.type = 'button';
          control.setAttribute('aria-haspopup', 'dialog');
          control.addEventListener('click', function () { showChoices(head, id, label, choices); });
        } else {
          control = addLink(options.contextPath + choices[0].path, '+', false);
        }
      }
      control.className = 'cs-add';
      control.setAttribute('aria-label', label);
      control.setAttribute('title', label);
      head.appendChild(control);
      additions.set(id, control);
    }

    // Records the settled state, re-places the cards and announces the change.
    // With several blocks, the last one to settle overwrites the message.
    function settle(id, state, count, choices) {
      statuses[id] = state;
      var rx = rxLinks.get(id);
      if (rx) {
        // Attach only after this patient's block read succeeds, including on refresh.
        if (state === 'OK' || state === 'EMPTY') {
          if (!rx.link.parentNode) rx.head.appendChild(rx.link);
        } else {
          rx.link.remove();
        }
      }
      var hadAdd = additions.has(id);
      updateAdd(id, state === 'OK' || state === 'EMPTY' ? choices : null, rx);
      if (hadAdd !== additions.has(id)) layout = chartLayout();
      if (state === 'CHANGED') {
        changed();
      }
      cards[id].setAttribute('data-state', state);
      cards[id].removeAttribute('aria-busy');
      searchBox(id);
      size(id);
      place();
      fit();
      if (query) {
        // A box that settles during a search adds its rows to the count beside the field.
        summarize();
      }
      // An off block that stays out of the page (no data) is not announced.
      if (announcer && cards[id].parentNode) {
        var message = (rx || additions.has(id)) && state === 'EMPTY' && cards[id].parentNode !== regions.hidden ? 'announceLoaded' : ANNOUNCE[state];
        announcer.textContent = fmt(i18n[message], [titles[id] || '', count]);
      }
    }

    /**
     * Shows a changed layout document (an edit on the page, or the server's answer to a save or
     * reset) without reloading any block: re-checks it, re-styles the boxes and re-places them.
     */
    function relayout(next) {
      serverLayout = next || {};
      layout = chartLayout();
      ids.forEach(styleBox);
      applyHeader();
      applySizes();
      place();
      fit();
    }

    /**
     * Applies the current query to one box's rows and records its matches; a box that has not
     * loaded data, or has no rows (a message, Ocean), is not searched and keeps its place.
     */
    function searchBox(id) {
      delete matched[id];
      if (statuses[id] !== 'OK') {
        return;
      }
      var result = cs.search && cs.search.filter(bodies[id], query);
      if (cs.tip && cs.tip.prepare) {
        cs.tip.prepare(bodies[id], doc.activeElement);
      }
      if (result && query) {
        matched[id] = result.matched;
      }
    }

    /** Writes the search's result next to the field: rows found, nothing, or keep typing. */
    function summarize() {
      if (!searchSum) {
        return;
      }
      if (!query) {
        var typed = searchEl && String(searchEl.value || '').trim();
        searchSum.textContent = typed ? (i18n.searchKeepTyping || '') : '';
        return;
      }
      var rows = 0;
      Object.keys(matched).forEach(function (id) {
        rows += matched[id];
      });
      if (notesFound === 'failed') {
        searchSum.textContent = (rows ? fmt(i18n.searchFound, [rows]) + ' ' : '') + (i18n.notesFailed || '');
        return;
      }
      if (notesFound === null) {
        // The notes' answer is still on its way: say what the boxes found, or that it is searching.
        searchSum.textContent = rows ? fmt(i18n.searchFound, [rows])
          : (noteHits ? (i18n.searchSearching || '') : (i18n.searchNone || ''));
        return;
      }
      searchSum.textContent = rows || notesFound ? fmt(i18n.searchFoundBoth, [rows, notesFound]) : (i18n.searchNone || '');
    }

    /** Runs a search for raw (the field's text) over every loaded box and re-places the boxes. */
    function runSearch(raw) {
      var next = cs.search ? cs.search.queryOf(raw) : '';
      if (next !== query) {
        query = next;
        if (noteHits) {
          noteHits.search(query);
        }
        ids.forEach(searchBox);
        place();
        fit();
      }
      summarize();
    }

    ids.forEach(styleBox);
    applyHeader();
    applySizes();
    place();

    if (cs.noteHits && !template) {
      noteHits = cs.noteHits.attach({
        doc: doc,
        contextPath: options.contextPath,
        demographicNo: options.demographicNo,
        chartContext: options.chartContext,
        i18n: i18n,
        onResult: function (total) {
          notesFound = total;
          summarize();
        }
      });
    }

    if (searchEl) {
      var searchTimer = null;
      searchEl.addEventListener('input', function () {
        root.clearTimeout(searchTimer);
        searchTimer = root.setTimeout(function () {
          runSearch(searchEl.value);
        }, SEARCH_DELAY_MS);
      });
      // Escape empties the field (the "More boxes" panel's own Escape then leaves it alone); on an
      // empty field it hands the keyboard back to the page.
      searchEl.addEventListener('keydown', function (event) {
        if (event.key !== 'Escape') {
          return;
        }
        event.preventDefault();
        if (searchEl.value) {
          root.clearTimeout(searchTimer);
          searchEl.value = '';
          runSearch('');
        } else if (typeof searchEl.blur === 'function') {
          searchEl.blur();
        }
      });
      // "/" jumps to the field from anywhere on the page except where it is typed as text.
      doc.addEventListener('keydown', function (event) {
        var target = event.target || {};
        if (event.key !== '/' || event.ctrlKey || event.metaKey || event.altKey || event.defaultPrevented) {
          return;
        }
        if (target.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName || '')) {
          return;
        }
        if (doc.querySelector('.modal.show')) {
          return;
        }
        event.preventDefault();
        searchEl.focus();
      });
    }

    // Row detail on hover and focus (chartspace-tip.js).
    if (cs.tip) {
      cs.tip.attach();
    }
    // The encounter notes frame (chartspace-notes.js).
    if (cs.notes && !template) {
      cs.notes.attach({ contextPath: options.contextPath });
    }

    /** "Edit layout" on a chart: the template editor in its window, for this chart. */
    function openTemplateEditor() {
      var button = doc.getElementById('cs-layout-edit');
      if (!button || !options.templateUrl) {
        return;
      }
      // A named target can be reused by another chart or Preferences, replacing work in progress.
      // Keep one handle per chart and refocus it without navigating it.
      var opened = null;
      button.addEventListener('click', function () {
        if (!opened || opened.closed) {
          opened = root.open(options.templateUrl, '_blank', TEMPLATE_FEATURES);
        }
        if (opened && typeof opened.focus === 'function') {
          opened.focus();
        }
      });
    }

    /** Shows whether this chart shows a layout changed for it alone and not saved. */
    function markTemporary() {
      var mark = doc.getElementById('cs-layout-temporary');
      if (mark) {
        mark.hidden = !temporary;
      }
    }

    /**
     * A layout from the template editor this chart opened: checked by the server, then either
     * saved (the provider's own layout now) or for this chart only, kept until it shows another
     * patient. It is shown at once; a widget this page has no box for needs a reload, which the
     * page offers rather than does, so a note being written is never lost.
     *
     * @param {string} json  the layout, as JSON (the editor's window has its own objects)
     * @param {boolean} saved whether it is the provider's saved layout
     * @param {string} [keysJson] for a layout for this chart only, the keys the server issued with
     *        its widgets when it checked it, as JSON: the boxes built from it after a reload read by them
     * @param {string} [versionsJson] the versions of the stored layouts it is based on, as JSON
     *        ({provider, clinic}); the next editor this chart opens saves against them
     */
    function applyLayout(json, saved, keysJson, versionsJson) {
      var next;
      var keys = null;
      var versions = null;
      try {
        next = JSON.parse(json);
        keys = typeof keysJson === 'string' ? JSON.parse(keysJson) : null;
        versions = typeof versionsJson === 'string' ? validVersions(JSON.parse(versionsJson)) : null;
      } catch (e) {
        return;
      }
      if (!next || typeof next !== 'object') {
        return;
      }
      temporary = !saved;
      // An editor that sends no versions leaves none: its layout's basis is unknown.
      layoutVersions = versions || {};
      writeTemporary(saved ? null : { demographicNo: String(options.demographicNo || ''), layout: next,
        widgetKeys: keys && typeof keys === 'object' ? keys : {}, versions: layoutVersions });
      if (doc.body && next.preset) {
        doc.body.setAttribute('data-preset', String(next.preset));
      }
      relayout(next);
      markTemporary();
      var nextWidgets = next.widgets && typeof next.widgets === 'object' ? next.widgets : {};
      var reload = doc.getElementById('cs-layout-reload');
      if (reload) {
        // A new widget, or an id the editor reused for another widget, has no box of its own here.
        reload.hidden = Object.keys(nextWidgets).every(function (id) {
          return Object.prototype.hasOwnProperty.call(blocks, id)
            && Object.prototype.hasOwnProperty.call(builtWidgets, id)
            && builtWidgets[id] === widgetKey(nextWidgets[id]);
        });
      }
    }

    /**
     * A widget box answered CHANGED: the server no longer has the widget it was built from (this
     * session ended since a layout kept for this chart only was checked, say). The box shows that,
     * and the page offers a reload; a layout kept for this chart only is let go, since its widgets
     * can no longer be read, so the reload shows the saved layout.
     */
    function changed() {
      if (temporary) {
        writeTemporary(null);
      }
      var reload = doc.getElementById('cs-layout-reload');
      if (reload) {
        reload.hidden = false;
      }
    }

    // Read the current frame on each click. A save can replace its editor, and a
    // loading or error page has no editor to consult.
    function prepareToLeaveChart() {
      var frame = doc.getElementById('cs-notes-frame');
      var notes = frame && frame.contentDocument && frame.contentWindow;
      return !notes || typeof notes.prepareToLeaveEncounter !== 'function' || notes.prepareToLeaveEncounter();
    }

    // A separate server append would advance the session's note ID behind the live editor.
    // Check the current frame at paste time, including after a save or a fax retry.
    if (showRxLinks) {
      cs.pasteRxToEncounter = function (text, matchesChart) {
        var frame = doc.getElementById('cs-notes-frame');
        var notes = frame && frame.contentDocument && frame.contentWindow;
        if (!notes || typeof notes.pasteToEncounterNote !== 'function' ||
            !matchesChart(notes.document.forms.caseManagementEntryForm)) {
          return false;
        }
        return notes.pasteToEncounterNote(text, null, null, null, true);
      };
    }

    var legacyLink = doc.getElementById('cs-legacy-link');
    if (legacyLink && !template) {
      legacyLink.addEventListener('click', function (event) {
        // Opening another tab or window leaves this note and its autosave alone.
        if (event.defaultPrevented || event.button > 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
          return;
        }
        if (!prepareToLeaveChart()) {
          event.preventDefault();
        }
      });
    }

    var reloadButton = doc.getElementById('cs-layout-reload-button');
    if (reloadButton) {
      reloadButton.addEventListener('click', function () {
        if (prepareToLeaveChart()) {
          root.location.reload();
        }
      });
    }

    var editorPage = {
      doc: doc,
      options: options,
      cards: cards,
      regions: regions,
      drawer: drawer,
      layout: function () {
        return serverLayout;
      },
      relayout: relayout,
      layoutEl: layoutEl,
      topRoom: topRoom,
      onFit: function (listener) {
        fitListeners.push(listener);
      },
      hasData: function (id) {
        return statuses[id] === 'OK';
      }
    };
    if (options.canEdit && !template) {
      // On a chart, "Edit layout" opens the template editor (made-up patient, no PHI), which sends
      // its changes back here (applyLayout).
      openTemplateEditor();
      markTemporary();
      cs.chartLayout = function () {
        return JSON.stringify(serverLayout);
      };
      // The versions that layout is based on: the page's own, or those the editor sent with it.
      cs.chartLayoutVersions = function () {
        return JSON.stringify(layoutVersions || {});
      };
      // Whether that layout is the provider's saved one, not one changed for this chart alone: a
      // change to the saved layout made in the editor (a clinic reset) is shown here only then.
      cs.chartShowsSaved = function () {
        return !temporary;
      };
      cs.applyLayout = applyLayout;
      // After the editor's own clinic save or reset: the clinic version that layout now stands on,
      // which the next editor opened from here sends. The layout itself stays as it is, and so does
      // a basis this chart does not know (it stays unknown: its saves are refused as stale).
      cs.adoptClinicVersion = function (version) {
        var known = validVersions(layoutVersions);
        if (typeof version !== 'string' || !known) {
          return;
        }
        layoutVersions = { provider: known.provider, clinic: version };
        if (temporary) {
          var kept = readTemporary();
          if (kept && kept.demographicNo === String(options.demographicNo || '')) {
            kept.versions = layoutVersions;
            writeTemporary(kept);
          }
        }
      };
    } else if (options.canEdit) {
      startEditor(editorPage);
    }

    if (typeof root.addEventListener === 'function') {
      var resizeTimer = null;
      root.addEventListener('resize', function () {
        root.clearTimeout(resizeTimer);
        resizeTimer = root.setTimeout(fit, 120);
      });
    }

    // The latest load of each block: an answer to an older one (a refresh overtook it) is dropped.
    var loads = {};

    /** Draws a block's answer, unless a newer load of it has started since; never throws. */
    function present(id, seq, json) {
      if (loads[id] !== seq) {
        return;
      }
      try {
        // A chart-only edit or another window can reuse w1 for a different result. The read is
        // bound to the box's key on the server; this checks again that the answer was read for
        // the box's own type and settings, for the first batch and every refresh alike.
        if (!template && own(builtReads, id) && !widgetSpecs.get(id).external
            && (json.status === 'OK' || json.status === 'EMPTY')
            && (!json.widget || readKey(json.widget) !== builtReads[id])) {
          failed(id, seq);
          return;
        }
        var vm = blocks[id].toViewModel(json);
        blocks[id].render(bodies[id], vm, i18n, { contextPath: options.contextPath });
        settle(id, vm.state, vm.items.length, json.add);
      } catch (e) {
        failed(id, seq);
      }
    }

    /** A failed load, view-model or render must never leave the card in LOADING. */
    function failed(id, seq) {
      if (loads[id] !== seq) {
        return;
      }
      while (bodies[id].firstChild) {
        bodies[id].removeChild(bodies[id].firstChild);
      }
      bodies[id].appendChild(el('p', 'cs-state cs-state-error', i18n.msgError || ''));
      settle(id, 'ERROR', 0);
    }

    /**
     * Loads one block and draws it. The rows already drawn stay until the answer arrives, so a
     * refresh never empties a box.
     *
     * @return {Promise} settles once the block is drawn, or once a newer load has replaced this one
     */
    function loadBlock(id) {
      var seq = loads[id] = (loads[id] || 0) + 1;
      var block = blocks[id];
      return Promise.resolve().then(function () {
        return block.load(options.contextPath, options.demographicNo);
      }).then(function (json) {
        present(id, seq, json);
      }, function () {
        failed(id, seq);
      }).then(function () {
        return seq;
      });
    }

    /** Loads several blocks in one request (chartspace-block-fetch.js fetchBlocks) and draws each. */
    function loadBatch(group) {
      var seqs = group.map(function (id) {
        return (loads[id] = (loads[id] || 0) + 1);
      });
      return cs.fetchBlocks(options.contextPath, group, options.demographicNo).then(function (answers) {
        group.forEach(function (id, at) {
          present(id, seqs[at], answers[id]);
        });
      }, function () {
        group.forEach(function (id, at) {
          failed(id, seqs[at]);
        });
      });
    }

    /**
     * The first load of every block, in a few requests rather than one per block: a browser opens
     * only a few connections to one server, so 30-odd requests queued for them, and each repeated
     * the patient checks. The blocks known to take longest go alone, first, so they never hold the
     * quick ones back; the rest go in groups of BATCH_SIZE, in layout order (the columns before
     * "More boxes" and off boxes). A block that loads its own way (Ocean) loads alone.
     */
    function loadAll(list) {
      var batched = typeof cs.fetchBlocks === 'function';
      var grouped = list.filter(function (id) {
        return batched && blocks[id].batchable === true && SOLO_BLOCKS.indexOf(id) === -1;
      });
      list.filter(function (id) {
        return grouped.indexOf(id) === -1;
      }).forEach(loadBlock);
      for (var at = 0; at < grouped.length; at += BATCH_SIZE) {
        loadBatch(grouped.slice(at, at + BATCH_SIZE));
      }
    }

    loadAll(ids);

    var refreshTimers = {};

    /**
     * Reloads one box after a window said it changed: the box shows that it is reloading, then is
     * outlined for a moment. Ocean is never reloaded (it holds the Ocean toolbar, not chart data).
     */
    function refresh(id) {
      if (!own(cards, id) || (widgetSpecs.has(id) && widgetSpecs.get(id).external) || !root.setTimeout) {
        return;
      }
      root.clearTimeout(refreshTimers[id]);
      refreshTimers[id] = root.setTimeout(function () {
        cards[id].setAttribute('data-refresh', 'loading');
        loadBlock(id).then(function (seq) {
          if (loads[id] !== seq) {
            return;
          }
          cards[id].setAttribute('data-refresh', 'done');
          root.setTimeout(function () {
            if (loads[id] === seq) {
              cards[id].removeAttribute('data-refresh');
            }
          }, REFRESHED_MS);
        }).catch(function () {
          // loadBlock draws its own failures; should drawing itself throw, the box stops saying
          // that it is reloading rather than say so for good.
          cards[id].removeAttribute('data-refresh');
        });
      }, REFRESH_DELAY_MS);
    }

    /** Reloads the box a legacy command names (reloadNav('Rx')), and the measurement widgets. */
    function refreshLegacy(command) {
      var legacyBoxes = options.legacyBoxes || {};
      if (!own(legacyBoxes, command)) {
        return;
      }
      refreshRelated(legacyBoxes[command]);
    }

    // A popup can change the shared record behind several independently configured boxes.
    function refreshRelated(id) {
      var spec = widgetSpecs.get(id);
      var record = (spec && spec.refreshWith) || id;
      refresh(record);
      widgetSpecs.forEach(function (other, widget) {
        if (other.refreshWith === record && widget !== record) {
          refresh(widget);
        }
      });
    }

    /** Listens on one BroadcastChannel; without BroadcastChannel the chart simply does not refresh. */
    function listen(name, onMessage) {
      try {
        if (typeof root.BroadcastChannel !== 'function') {
          return;
        }
        var channel = new root.BroadcastChannel(name);
        channel.onmessage = function (event) {
          onMessage(event.data);
        };
      } catch (e) {
        // No refresh: the boxes still show what was loaded, and a page reload brings it up to date.
      }
    }

    // A legacy popup opened from this page tells its opener which box changed the legacy way,
    // opener.reloadNav(command), so this page answers to that name too.
    if (typeof root.reloadNav !== 'function') {
      root.reloadNav = refreshLegacy;
    }

    // A row's link opens its record in a new window (target=_blank, rel=noopener), which has no
    // opener to tell. The box the link was in reloads when this window has the focus again, so a
    // change made there shows here without reloading the page. A box is reloaded once however
    // many of its links were followed.
    var followedFrom = {};
    doc.addEventListener('click', function (event) {
      var link = null;
      for (var n = event.target; n && n !== doc.body; n = n.parentNode) {
        if (!link && n.tagName === 'A' && n.getAttribute('target') === '_blank') {
          link = n;
        }
        var id = n.getAttribute && n.getAttribute('data-block');
        if (link && id && own(cards, id)) {
          // Open same-site clinical eForms through the notes frame, as for measurements.
          // Modified clicks and unrelated links retain their normal noopener behaviour.
          var path = link.getAttribute('href') || '';
          if (!event.defaultPrevented && event.button === 0 && !event.ctrlKey && !event.metaKey
              && !event.shiftKey && !event.altKey && path.startsWith(options.contextPath + '/eform/')
              && /^\/eform\/(efmshowform_data|efmformadd_data|efmformslistadd|efmpatientformlist)\?/.test(path.slice(options.contextPath.length))) {
            var notes = doc.getElementById('cs-notes-frame')?.contentWindow;
            if (typeof notes?.popupPage === 'function' && String(notes.demographicNo) === String(options.demographicNo)) {
              event.preventDefault();
              notes.popupPage(800, 960, 'cs_eform_' + Date.now(), path);
            }
          }
          // Both Rx entry points let the provider edit medications and allergies in the same tab.
          var rx = rxLinks.get(id);
          if (rx && (rx.link === link || additions.get(id) === link)) {
            rxLinks.forEach(function (_, block) { followedFrom[block] = true; });
          } else {
            followedFrom[id] = true;
          }
          return;
        }
      }
    }, true);
    if (typeof root.addEventListener === 'function') {
      root.addEventListener('focus', function () {
        var followed = Object.keys(followedFrom);
        followedFrom = {};
        followed.forEach(refreshRelated);
      });
    }

    var patient = String(options.demographicNo || '');
    if (patient) {
      listen(CHART_CHANNEL + patient, function (data) {
        if (!data || typeof data !== 'object') {
          return;
        }
        if (typeof data.block === 'string') {
          refreshRelated(data.block);
        }
        if (typeof data.nav === 'string') {
          refreshLegacy(data.nav);
        }
      });
      // The Tickler popups' channel, which the legacy eChart already listens on.
      listen(TICKLER_CHANNEL + patient, function (data) {
        if (data === 'refresh' || (data && data.action === 'refresh')) {
          refreshLegacy('tickler');
        }
      });
    }

    if (drawer) {
      drawer.addEventListener('mouseenter', placeDrawer);
    }

    toggle.addEventListener('click', function () {
      if (toggle.disabled) {
        return;
      }
      var opening = !isOpen();
      setOpen(opening);
      // Opening moves focus into the panel (keeps it in view on narrow screens);
      // closing with the toggle leaves focus on the toggle itself.
      if (opening && panelTitle) {
        panelTitle.focus();
      }
    });
    closeBtn.addEventListener('click', function () {
      setOpen(false);
      toggle.focus();
    });
    // Esc only acts while the panel is open, and leaves Bootstrap modals alone.
    doc.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape' || !isOpen() || event.defaultPrevented) {
        return;
      }
      if (doc.querySelector('.modal.show')) {
        return;
      }
      setOpen(false);
      toggle.focus();
    });
  }

  root.ChartSpace = root.ChartSpace || {};
  root.ChartSpace.init = init;
  root.ChartSpace.allocateRows = allocateRows;
  root.ChartSpace.openPlacement = openPlacement;
  root.ChartSpace.widgetKey = widgetKey;
})(typeof window !== 'undefined' ? window : this);
