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
 * Row detail (#4349): resting on a row, or moving keyboard focus onto its link, shows the whole row
 * (never cut off by "…"), its date and what the box knows about the item, in one card that follows
 * the pointer's row. Each box's renderer puts that text on the row as data-tip (plain text, one
 * fact per line); this file only shows it, with textContent, so nothing in it is ever markup.
 *
 * A box opens from its title bar, so the rows are free for this hover.
 */
(function (root) {
  'use strict';

  var DELAY_MS = 350;
  var MARGIN = 4;

  /**
   * @return the non-empty parts, one per line, each once (a loader's detail may repeat the row's
   *         title): the text a row carries in data-tip
   */
  function tipText(parts) {
    var seen = [];
    (Array.isArray(parts) ? parts : []).forEach(function (part) {
      if (typeof part === 'string' && part.trim() !== '' && seen.indexOf(part.trim()) === -1) {
        seen.push(part.trim());
      }
    });
    return seen.join('\n');
  }

  /**
   * Where the card goes: under the row, inside the window; above the row when it does not fit below.
   *
   * @param {{left: number, top: number, bottom: number}} row the row's box on screen
   * @param {number} width   the card's width
   * @param {number} height  the card's height
   * @param {number} windowWidth  the window's width
   * @param {number} windowHeight the window's height
   * @return {{left: number, top: number}}
   */
  function place(row, width, height, windowWidth, windowHeight) {
    var left = Math.min(Math.max(MARGIN, row.left), windowWidth - width - MARGIN);
    var top = row.bottom + 2;
    if (top + height > windowHeight - MARGIN) {
      top = Math.max(MARGIN, row.top - height - 2);
    }
    return { left: Math.max(MARGIN, left), top: top };
  }

  function rowOf(target) {
    var row = target && typeof target.closest === 'function' ? target.closest('[data-tip]') : null;
    return row && row.getAttribute('data-tip') ? row : null;
  }

  /** Shows row detail on the page; one card for every box. */
  function attach() {
    var doc = root.document;
    var tip = doc.createElement('div');
    tip.id = 'cs-tip';
    tip.className = 'cs-tip';
    tip.setAttribute('role', 'tooltip');
    tip.hidden = true;
    doc.body.appendChild(tip);
    var timer = null;
    var described = null;

    function hide() {
      root.clearTimeout(timer);
      tip.hidden = true;
      if (described) {
        described.removeAttribute('aria-describedby');
        described = null;
      }
    }

    function show(row, focused) {
      if (!row.isConnected) {
        return;
      }
      tip.textContent = row.getAttribute('data-tip');
      tip.hidden = false;
      var at = place(row.getBoundingClientRect(), tip.offsetWidth, tip.offsetHeight, root.innerWidth, root.innerHeight);
      tip.style.left = at.left + 'px';
      tip.style.top = at.top + 'px';
      // A screen reader reads the detail with the focused link.
      if (focused) {
        described = focused;
        focused.setAttribute('aria-describedby', 'cs-tip');
      }
    }

    doc.addEventListener('mouseover', function (event) {
      var row = rowOf(event.target);
      if (!row || (event.relatedTarget && row.contains(event.relatedTarget))) {
        return;
      }
      hide();
      timer = root.setTimeout(function () {
        show(row, null);
      }, DELAY_MS);
    });
    doc.addEventListener('mouseout', function (event) {
      var row = rowOf(event.target);
      if (row && !(event.relatedTarget && row.contains(event.relatedTarget))) {
        hide();
      }
    });
    doc.addEventListener('focusin', function (event) {
      var row = rowOf(event.target);
      hide();
      if (row) {
        show(row, event.target);
      }
    });
    doc.addEventListener('focusout', hide);
    ['click', 'dragstart'].forEach(function (type) {
      doc.addEventListener(type, hide);
    });
    root.addEventListener('scroll', hide, true);
    doc.addEventListener('keydown', function (event) {
      if (event.key === 'Escape') {
        hide();
      }
    });
  }

  var api = { DELAY_MS: DELAY_MS, tipText: tipText, place: place, attach: attach };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.tip = api;
  }
})(typeof window !== 'undefined' ? window : this);
