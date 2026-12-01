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
    var ids = layout.top.concat(layout.left, layout.right, layout.hidden);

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
      var hasMore = total > visibleRows;
      card.className = 'cs-block' + (total ? ' is-sized' : '') + (hasMore ? ' has-more' : '') + (pinned && hasMore ? ' is-open' : '');
      if (!total) {
        card.removeAttribute('style');
        counts[id].hidden = true;
        mores[id].hidden = true;
        return;
      }
      card.setAttribute('style', '--rows: ' + Math.min(total, visibleRows));
      counts[id].hidden = hasMore;
      mores[id].hidden = !hasMore;
      if (!hasMore) {
        counts[id].textContent = String(total);
        counts[id].setAttribute('title', fmt(i18n.countTitle, [total, total]));
        return;
      }
      swap(mores[id], fmt(i18n.countOf, [visibleRows, total]), pinned ? (i18n.showLess || '') : String(total));
      var hint = fmt(expandOnHover ? i18n.moreHover : i18n.moreClick, [total - visibleRows]);
      mores[id].setAttribute('title', hint);
      mores[id].setAttribute('aria-label', fmt(i18n.countTitle, [visibleRows, total]) + '. ' + hint);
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
      if (announcer) {
        announcer.textContent = fmt(i18n[ANNOUNCE[state]], [titles[id] || '', count]);
      }
    }

    place();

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
})(typeof window !== 'undefined' ? window : this);
