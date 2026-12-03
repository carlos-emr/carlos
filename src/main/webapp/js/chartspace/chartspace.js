/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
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
 * fitted (phones, the main area, the hidden panel).
 *
 * Opening direction: when a box opens it stays inside the window (placeOpen). It opens downwards
 * when it fits; otherwise it moves up just enough, never above the sticky patient bar; and if
 * even the whole window cannot hold its rows it shows what fits and scrolls inside the box, so
 * opening a box never makes the page scroll.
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

  // Settled state -> i18n key of the short message written to #cs-announcer.
  var ANNOUNCE = {
    OK: 'announceLoaded',
    EMPTY: 'announceEmpty',
    NO_ACCESS: 'announceNoAccess',
    ERROR: 'announceError'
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
      var value = parseInt(root.getComputedStyle(root.document.body).getPropertyValue(name), 10);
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

  /** Rows a block rendered: every renderer draws its items as the one list in its body. */
  function itemCount(body) {
    var kids = body.children || [];
    for (var i = 0; i < kids.length; i++) {
      if (kids[i].tagName === 'UL') {
        return kids[i].children.length;
      }
    }
    return 0;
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
    // The provider's layout, sent by the server; validated here against the blocks this page has.
    var layout = cs.layout.normalizeLayout(options.layout, Object.keys(blocks));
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
    var panel = doc.getElementById('cs-hidden-panel');
    var closeBtn = doc.getElementById('cs-hidden-close');
    var panelTitle = doc.getElementById('cs-hidden-title');
    // One page-level polite status region (WCAG 4.1.3). Cards are not live
    // regions, so each settle is announced once, with the block title.
    var announcer = doc.getElementById('cs-announcer');
    var statuses = {};
    var cards = {};
    var bodies = {};
    var counts = {};
    var mores = {};
    var expandOnHover = options.expandOnHover !== false;
    if (expandOnHover) {
      doc.body.className = (doc.body.className ? doc.body.className + ' ' : '') + 'cs-hover-expand';
    }
    var visibleRows = cssCount('--cs-visible-rows', DEFAULT_VISIBLE_ROWS);
    var expandRows = cssCount('--cs-expand-rows', DEFAULT_EXPAND_ROWS);
    // Rows per box from fitting its column to the screen; a box not listed uses visibleRows.
    var fitRows = {};

    ids.forEach(function (id) {
      var card = el('article', 'cs-block');
      card.setAttribute('data-block', id);
      card.setAttribute('data-state', 'LOADING');
      card.setAttribute('aria-busy', 'true');
      var box = el('div', 'cs-box');
      var head = el('div', 'cs-block-head');
      head.appendChild(el('h3', 'cs-block-title', titles[id] || ''));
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
      // Placed before it opens: hover opens after a delay, so this runs first.
      card.addEventListener('mouseenter', function () {
        placeOpen(id);
      });
      card.addEventListener('focusin', function () {
        placeOpen(id);
      });
      head.appendChild(more);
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

    function setPinned(id, pinned) {
      var card = cards[id];
      var base = card.className.replace(/\s*is-open\b/g, '');
      card.className = pinned ? base + ' is-open' : base;
      mores[id].setAttribute('aria-expanded', pinned ? 'true' : 'false');
      size(id);
      placeOpen(id);
    }

    /**
     * Sizes a settled card: a loaded list gets the reserved closed height (CSS variable --rows)
     * and its count, which is a button that opens the box when it has more rows than it shows.
     * Any other state keeps its natural height so its message is never clipped.
     */
    function size(id) {
      var card = cards[id];
      var total = statuses[id] === 'OK' ? itemCount(bodies[id]) : 0;
      var pinned = card.className.indexOf('is-open') !== -1;
      var shown = fitRows[id] || visibleRows;
      var hasMore = total > shown;
      card.className = 'cs-block' + (total ? ' is-sized' : '') + (hasMore ? ' has-more' : '') + (pinned && hasMore ? ' is-open' : '');
      if (!total) {
        card.removeAttribute('style');
        counts[id].hidden = true;
        mores[id].hidden = true;
        return;
      }
      card.setAttribute('style', '--rows: ' + Math.min(total, shown));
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
      var total = statuses[id] === 'OK' ? itemCount(bodies[id]) : 0;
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
        ['left', 'right'].forEach(function (region) {
          fitRegion(regions[region]);
        });
      }
      ids.forEach(size);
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
        var gap = parseFloat(root.getComputedStyle(card).marginBottom) || 0;
        var total = statuses[id] === 'OK' ? itemCount(bodies[id]) : 0;
        if (total) {
          fitted.push(id);
          totals.push(total);
          room -= card.querySelector('.cs-block-head').getBoundingClientRect().height + gap;
        } else {
          room -= card.getBoundingClientRect().height + gap; // loading, empty or no-access message
        }
      });
      var rows = allocateRows(totals, Math.floor(room / rowPx));
      fitted.forEach(function (id, index) {
        fitRows[id] = rows[index];
      });
    }

    function isOpen() {
      return !panel.hidden;
    }

    function setOpen(open) {
      panel.hidden = !open;
      toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
    }

    function updateToggle(parts) {
      var count = parts.hidden.length;
      var hasData = parts.hiddenHasData;
      toggle.setAttribute('data-has-data', hasData ? 'true' : 'false');
      toggle.className = 'btn btn-sm ' + (hasData ? 'btn-danger' : 'btn-outline-secondary');
      toggle.textContent = (i18n.btnHidden || '') + ' (' + count + ')';
      if (hasData) {
        toggle.appendChild(el('span', 'cs-hidden-flag', i18n.msgHiddenHasData || ''));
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

    function place() {
      var parts = cs.layout.partition(layout, statuses);
      var focusWasInPanel = panel.contains(doc.activeElement);
      ['top', 'left', 'right', 'hidden'].forEach(function (region) {
        parts[region].forEach(function (id) {
          if (cards[id].parentNode !== regions[region]) {
            regions[region].appendChild(cards[id]);
          }
        });
      });
      updateToggle(parts);
      // A side column with nothing shown gives its width to the main area.
      if (layoutEl) {
        layoutEl.setAttribute('data-empty-left', parts.left.length ? 'false' : 'true');
        layoutEl.setAttribute('data-empty-right', parts.right.length ? 'false' : 'true');
      }
      if (focusWasInPanel && !panel.contains(doc.activeElement)) {
        toggle.focus();
      }
    }

    // Records the settled state, re-places the cards and announces the change.
    // With several blocks, the last one to settle overwrites the message.
    function settle(id, state, count) {
      statuses[id] = state;
      cards[id].setAttribute('data-state', state);
      cards[id].removeAttribute('aria-busy');
      size(id);
      place();
      fit();
      // An off block that stays out of the page (no data) is not announced.
      if (announcer && cards[id].parentNode) {
        announcer.textContent = fmt(i18n[ANNOUNCE[state]], [titles[id] || '', count]);
      }
    }

    place();

    if (typeof root.addEventListener === 'function') {
      var resizeTimer = null;
      root.addEventListener('resize', function () {
        root.clearTimeout(resizeTimer);
        resizeTimer = root.setTimeout(fit, 120);
      });
    }

    ids.forEach(function (id) {
      var block = blocks[id];
      block.load(options.contextPath, options.demographicNo).then(function (json) {
        var vm = block.toViewModel(json);
        block.render(bodies[id], vm, i18n, { contextPath: options.contextPath });
        settle(id, vm.state, vm.items.length);
      }).catch(function () {
        // A failed load, view-model or render must never leave the card in LOADING.
        while (bodies[id].firstChild) {
          bodies[id].removeChild(bodies[id].firstChild);
        }
        bodies[id].appendChild(el('p', 'cs-state cs-state-error', i18n.msgError || ''));
        settle(id, 'ERROR', 0);
      });
    });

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
})(typeof window !== 'undefined' ? window : this);
