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
 * ChartSpace layout as plain data: which block sits in which region, and which
 * regions a block lands in once its load status is known. No DOM access, so it
 * can be tested with node --test.
 *
 * The layout comes from the server (ChartSpaceLayoutService: the provider's own,
 * else the clinic default, else Family practice; ChartSpaceLayoutValidator has
 * already checked it). This file checks it again against the blocks this page
 * has, and places blocks by their mode and load status:
 *   auto   - in its region; an EMPTY block moves to the hidden panel
 *   always - in its region even when EMPTY
 *   tuck   - in the hidden panel ("More boxes")
 *   off    - not shown while it is empty; patient data is never hidden
 *            silently, so an off block that loads with data (OK) goes to the
 *            hidden panel. It is loaded for that reason.
 *
 * While the chart is searched (chartspace-search.js), a block with matching
 * rows is shown in its own region whatever its mode, so a search never leaves
 * a match tucked away where the provider does not look.
 */
(function (root) {
  'use strict';

  // The legacy eChart's four, and room for more once the area above the notes is made taller.
  var TOP_MAX = 12;
  // The page's sizes (ChartSpacePageSizes): column widths in percent of the page, the height above
  // the notes in rows, and how many boxes sit side by side there. Out of range is the preset's own.
  var SIZES = {
    left: { min: 10, max: 40 },
    right: { min: 10, max: 40 },
    topRows: { min: 0, max: 60 },
    topColumns: { min: 1, max: 4 }
  };
  var MIN_MAIN = 30;
  // The side columns a layout may switch off (ChartSpacePageSizes leftColumn/rightColumn).
  var COLUMNS = { left: 'leftColumn', right: 'rightColumn' };
  // The legacy eChart's regions: the row of boxes above the notes and the left
  // and right columns. The hidden panel holds tucked and empty blocks.
  var VISIBLE = ['top', 'left', 'right'];
  var MODES = ['auto', 'always', 'tuck', 'off'];

  function asArray(value) {
    return Array.isArray(value) ? value : [];
  }

  function modeOf(source, id) {
    var boxes = source.boxes && typeof source.boxes === 'object' ? source.boxes : {};
    var box = Object.prototype.hasOwnProperty.call(boxes, id) ? boxes[id] : null;
    var mode = box && typeof box === 'object' ? box.mode : null;
    return MODES.indexOf(mode) === -1 ? 'auto' : mode;
  }

  /**
   * Returns a fresh layout { top, left, right, hidden, off, modes } with only
   * known ids, each at most once (the first of top, left, right wins). Top is
   * capped at TOP_MAX; overflow goes to the start of right. A tucked block is in
   * hidden and an off block in off, not in its region; modes holds every placed
   * block's mode, and order every region's blocks in layout order whatever their
   * mode (where a search brings a tucked block back to). An older layout's
   * "hidden" list counts as tucked. A box in a side column that is switched
   * off (closed) is in hidden, as if tucked, unless it is off; it keeps its
   * place in order for when the column is switched on again. Never mutates its
   * input.
   */
  function normalizeLayout(raw, knownIds) {
    var known = asArray(knownIds);
    var source = raw && typeof raw === 'object' ? raw : {};
    var seen = Object.create(null);
    var placed = { top: [], left: [], right: [] };
    var out = { top: [], left: [], right: [], hidden: [], off: [], modes: {}, order: null, closed: closedOf(source.sizes) };

    VISIBLE.forEach(function (region) {
      asArray(source[region]).forEach(function (id) {
        if (known.indexOf(id) === -1 || seen[id]) {
          return;
        }
        seen[id] = true;
        placed[region].push(id);
      });
    });
    if (placed.top.length > TOP_MAX) {
      placed.right = placed.top.slice(TOP_MAX).concat(placed.right);
      placed.top = placed.top.slice(0, TOP_MAX);
    }

    VISIBLE.forEach(function (region) {
      placed[region].forEach(function (id) {
        var mode = modeOf(source, id);
        out.modes[id] = mode;
        if (mode === 'tuck' || (mode !== 'off' && out.closed[region])) {
          out.hidden.push(id);
        } else if (mode === 'off') {
          out.off.push(id);
        } else {
          out[region].push(id);
        }
      });
    });
    out.order = placed;
    asArray(source.hidden).forEach(function (id) {
      if (known.indexOf(id) === -1 || seen[id]) {
        return;
      }
      seen[id] = true;
      out.modes[id] = 'tuck';
      out.hidden.push(id);
    });
    return out;
  }

  /**
   * Applies load statuses to a normalized layout. Only EMPTY blocks are
   * auto-hidden, and not an "always" one: NO_ACCESS, ERROR and LOADING stay
   * visible so "no access" is never mistaken for "no data". An off block is in
   * hidden when it has data or a read failed. Only a confirmed EMPTY stays absent after loading.
   * hiddenHasData is true when a hidden block holds data (OK), and hiddenHasError
   * when one could not be read (ERROR or NO_ACCESS), so the UI can flag either.
   *
   * matches, while the chart is searched, holds each block's number of matching
   * rows; a block with any is placed in its own region (in layout order) even
   * when it is tucked or off. Without matches (null) nothing changes.
   */
  function partition(layout, statuses, matches) {
    var state = statuses || {};
    var src = layout || {};
    var modes = src.modes || {};
    var out = { top: [], left: [], right: [], hidden: asArray(src.hidden).slice() };

    VISIBLE.forEach(function (region) {
      asArray(src[region]).forEach(function (id) {
        if (state[id] === 'EMPTY' && modes[id] !== 'always') {
          out.hidden.push(id);
        } else {
          out[region].push(id);
        }
      });
    });
    asArray(src.off).forEach(function (id) {
      if (['OK', 'ERROR', 'NO_ACCESS'].indexOf(state[id]) !== -1) {
        out.hidden.push(id);
      }
    });

    if (matches && src.order) {
      var found = function (id) {
        return Object.prototype.hasOwnProperty.call(matches, id) && matches[id] > 0;
      };
      VISIBLE.forEach(function (region) {
        if (src.closed && src.closed[region]) {
          return; // a switched-off column is never shown; its matches stay in More boxes
        }
        out[region] = asArray(src.order[region]).filter(function (id) {
          return out[region].indexOf(id) !== -1 || found(id);
        });
      });
      out.hidden = out.hidden.filter(function (id) {
        return !VISIBLE.some(function (region) {
          return out[region].indexOf(id) !== -1;
        });
      });
    }

    out.hiddenHasData = out.hidden.some(function (id) {
      return state[id] === 'OK';
    });
    out.hiddenHasError = out.hidden.some(function (id) {
      return state[id] === 'ERROR' || state[id] === 'NO_ACCESS';
    });
    return out;
  }

  // A box's rows setting of 0 means no limit: it shows every row. Boxes listed here have no limit
  // until their rows are set (Allergies: a clinician should never have to open the box to see one).
  var ROWS_NO_LIMIT = 0;
  var NO_LIMIT_BY_DEFAULT = ['allergies'];

  /**
   * How many rows a box shows by its own setting.
   *
   * @param {string} id      the box id
   * @param {*} rows         its rows setting, if any
   * @return {number} Infinity for no limit, the setting (1 or more), or 0 for the page default
   */
  function rowLimit(id, rows) {
    if (rows === ROWS_NO_LIMIT || (typeof rows !== 'number' && NO_LIMIT_BY_DEFAULT.indexOf(id) !== -1)) {
      return Infinity;
    }
    return typeof rows === 'number' && rows >= 1 ? rows : 0;
  }

  /**
   * The side columns a layout switches off.
   *
   * @param {*} sizes the layout's sizes
   * @return {{left: boolean, right: boolean}} true for a column that is off
   */
  function closedOf(sizes) {
    var source = sizes && typeof sizes === 'object' ? sizes : {};
    return { left: source[COLUMNS.left] === false, right: source[COLUMNS.right] === false };
  }

  /**
   * The layout's page sizes, checked as the server checks them (ChartSpaceLayoutValidator.sizes):
   * each a whole number in its range or left out, and a right column that would leave the notes
   * less than MIN_MAIN percent narrowed to leave it that. A side column switched off is kept as
   * false; on is the default and not stored.
   *
   * @param {*} raw the layout's sizes
   * @return {object} only the sizes that are set
   */
  function sizesOf(raw) {
    var source = raw && typeof raw === 'object' ? raw : {};
    var out = {};
    Object.keys(SIZES).forEach(function (key) {
      var value = source[key];
      if (typeof value === 'number' && Math.floor(value) === value
          && value >= SIZES[key].min && value <= SIZES[key].max) {
        out[key] = value;
      }
    });
    if (out.left && out.right && out.left + out.right > 100 - MIN_MAIN) {
      out.right = 100 - MIN_MAIN - out.left;
    }
    Object.keys(COLUMNS).forEach(function (side) {
      if (source[COLUMNS[side]] === false) {
        out[COLUMNS[side]] = false;
      }
    });
    return out;
  }

  var api = {
    TOP_MAX: TOP_MAX,
    SIZES: SIZES,
    MIN_MAIN: MIN_MAIN,
    COLUMNS: COLUMNS,
    sizesOf: sizesOf,
    closedOf: closedOf,
    ROWS_NO_LIMIT: ROWS_NO_LIMIT,
    rowLimit: rowLimit,
    normalizeLayout: normalizeLayout,
    partition: partition
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.layout = api;
  }
})(typeof window !== 'undefined' ? window : this);
