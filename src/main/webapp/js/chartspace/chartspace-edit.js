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
 * Editing a ChartSpace layout as plain data (#4349): every function takes the
 * layout document (the server's ChartSpaceLayout JSON) and returns a new one,
 * never changing its input. No DOM access, so it can be tested with node --test.
 *
 * The server checks every saved layout again (ChartSpaceLayoutValidator); these
 * functions only keep the page's own edits tidy: a box is in exactly one region,
 * and a box's settings entry is removed once nothing in it differs from the
 * defaults.
 */
(function (root) {
  'use strict';

  var REGIONS = ['top', 'left', 'right'];
  var TOP_MAX = 12;
  var MODES = ['auto', 'always', 'tuck', 'off'];
  var TEXT_SIZES = ['sm', 'lg', 'xl'];
  var MIN_ROWS = 1;
  var MAX_ROWS = 30;
  var COLOR = /^#[0-9a-f]{6}$/i;

  /** chartspace-header.js, which checks header rows as the server does; under node it is required. */
  function headerApi() {
    if (root.ChartSpace && root.ChartSpace.header) {
      return root.ChartSpace.header;
    }
    return require('./chartspace-header.js');
  }

  /** chartspace-layout.js, which checks sizes as the server does; under node it is required. */
  function layoutApi() {
    if (root.ChartSpace && root.ChartSpace.layout) {
      return root.ChartSpace.layout;
    }
    return require('./chartspace-layout.js');
  }

  function own(object, key) {
    return Object.prototype.hasOwnProperty.call(object, key);
  }

  /** A deep copy through JSON: the layout is plain JSON data. */
  function copy(layout) {
    var out = JSON.parse(JSON.stringify(layout || {}));
    REGIONS.forEach(function (region) {
      out[region] = Array.isArray(out[region]) ? out[region] : [];
    });
    out.boxes = out.boxes && typeof out.boxes === 'object' ? out.boxes : {};
    return out;
  }

  /** @return the region holding id, or null */
  function regionOf(layout, id) {
    for (var i = 0; i < REGIONS.length; i++) {
      if ((layout[REGIONS[i]] || []).indexOf(id) !== -1) {
        return REGIONS[i];
      }
    }
    return null;
  }

  /** @return the box's settings with defaults filled in: mode auto, nothing else */
  function settingsOf(layout, id) {
    var boxes = layout.boxes || {};
    var box = own(boxes, id) && boxes[id] && typeof boxes[id] === 'object' ? boxes[id] : {};
    return {
      mode: MODES.indexOf(box.mode) === -1 ? 'auto' : box.mode,
      rows: box.rows,
      color: box.color,
      text: box.text,
      bold: box.bold === true
    };
  }

  /** Drops a box's settings entry when only defaults are left in it. */
  function tidy(layout, id) {
    var box = layout.boxes[id];
    if (!box) {
      return layout;
    }
    Object.keys(box).forEach(function (key) {
      if (box[key] === undefined || box[key] === null || box[key] === false) {
        delete box[key];
      }
    });
    if (box.mode === 'auto') {
      delete box.mode;
    }
    if (!Object.keys(box).length) {
      delete layout.boxes[id];
    } else if (!box.mode) {
      box.mode = 'auto';
    }
    return layout;
  }

  /**
   * Changes one setting of one box. A value outside the allowed ones resets that
   * setting to its default, as the server would.
   *
   * @param {object} layout the layout
   * @param {string} id     a box id the layout places
   * @param {string} key    mode, rows, color, text or bold
   * @param {*} value       the new value; null or undefined for the default
   * @return {object} the new layout
   */
  function setSetting(layout, id, key, value) {
    var out = copy(layout);
    if (!regionOf(out, id)) {
      return out;
    }
    var box = own(out.boxes, id) && out.boxes[id] && typeof out.boxes[id] === 'object' ? out.boxes[id] : {};
    var clean = null;
    if (key === 'mode') {
      clean = MODES.indexOf(value) === -1 ? 'auto' : value;
    } else if (key === 'rows') {
      var n = typeof value === 'number' ? value : Number.parseInt(value, 10);
      // 0 is "no limit" (chartspace-layout.js).
      clean = n === 0 || (Math.floor(n) === n && n >= MIN_ROWS && n <= MAX_ROWS) ? n : null;
    } else if (key === 'color') {
      clean = typeof value === 'string' && COLOR.test(value) ? value.toLowerCase() : null;
    } else if (key === 'text') {
      clean = TEXT_SIZES.indexOf(value) === -1 ? null : value;
    } else if (key === 'bold') {
      clean = value === true ? true : null;
    } else {
      return out;
    }
    box[key] = clean;
    out.boxes[id] = box;
    return tidy(out, id);
  }

  /**
   * Changes one of the page's sizes (chartspace-layout.js SIZES). A value out of range, or null,
   * is the preset's own size again; the result is checked as the server checks it.
   *
   * @param {object} layout the layout
   * @param {string} key    left, right, topRows or topColumns
   * @param {*} value       a whole number, or null for the preset's
   * @return {object} the new layout
   */
  function setSize(layout, key, value) {
    var out = copy(layout);
    var sizesOf = layoutApi().sizesOf;
    var sizes = sizesOf(out.sizes);
    var n = typeof value === 'number' ? value : Number.parseInt(value, 10);
    sizes[key] = isNaN(n) ? undefined : n;
    out.sizes = sizesOf(sizes);
    return out;
  }

  /**
   * Switches a side column on or off. A column switched off is never shown and takes no width; its
   * boxes are in "More boxes" and keep their places for when it is switched on again.
   *
   * @param {object} layout the layout
   * @param {string} side   left or right
   * @param {boolean} on    whether the column is shown
   * @return {object} the new layout
   */
  function setColumn(layout, side, on) {
    var out = copy(layout);
    var api = layoutApi();
    var key = api.COLUMNS[side];
    if (!key) {
      return out;
    }
    var sizes = api.sizesOf(out.sizes);
    if (on) {
      delete sizes[key];
    } else {
      sizes[key] = false;
    }
    out.sizes = api.sizesOf(sizes);
    return out;
  }

  /** @return a layout with every size its preset's again; the columns stay switched on or off */
  function resetSizes(layout) {
    var out = copy(layout);
    var api = layoutApi();
    var kept = api.sizesOf(out.sizes);
    out.sizes = {};
    Object.keys(api.COLUMNS).forEach(function (side) {
      if (kept[api.COLUMNS[side]] === false) {
        out.sizes[api.COLUMNS[side]] = false;
      }
    });
    return out;
  }

  // ---- Header rows ---------------------------------------------------------------------------
  // A header item is found by its place, {row, index}: the spacer may be in several rows.

  /** @return the layout's header rows, checked (chartspace-header.js normalize), as a fresh copy */
  function headerOf(layout) {
    return headerApi().normalize(layout && layout.header);
  }

  function withHeader(layout, rows) {
    var out = copy(layout);
    out.header = headerApi().normalize(rows);
    return out;
  }

  function itemAt(rows, at) {
    return at && rows[at.row] ? rows[at.row][at.index] : undefined;
  }

  /**
   * Moves a header item to another place: a row (0 to 2; a row after the last one starts a new
   * row) and the index it should have there, counted before it is taken out.
   *
   * @param {object} layout the layout
   * @param {{row: number, index: number}} from where the item is
   * @param {{row: number, index: number}} to   where it goes; an index past the end is the end
   * @return {?object} the new layout, or null when from is not an item, or when a spacer would join
   *     a row that has one already
   */
  function moveHeaderItem(layout, from, to) {
    var rows = headerOf(layout);
    var id = itemAt(rows, from);
    if (id === undefined || !to || to.row < 0 || to.row >= headerApi().MAX_ROWS) {
      return null;
    }
    var row = Math.min(to.row, rows.length);
    // A row holds one spacer (the header's normalize keeps the first): moved into a row that has
    // one, it would simply be lost from its own row.
    if (id === 'spacer' && row !== from.row && rows[row] && rows[row].indexOf('spacer') !== -1) {
      return null;
    }
    var index = Math.max(0, to.index);
    if (row === from.row && from.index < index) {
      index--;
    }
    rows[from.row].splice(from.index, 1);
    while (rows.length <= row) {
      rows.push([]);
    }
    rows[row].splice(Math.min(index, rows[row].length), 0, id);
    return withHeader(layout, rows);
  }

  /**
   * Takes a header item out. A required item (chartspace-header.js REQUIRED: the patient's name and
   * date of birth, and "Edit layout") is never taken out.
   *
   * @return {?object} the new layout, or null for a required item or a place with no item
   */
  function removeHeaderItem(layout, at) {
    var rows = headerOf(layout);
    var id = itemAt(rows, at);
    if (id === undefined || headerApi().isRequired(id)) {
      return null;
    }
    rows[at.row].splice(at.index, 1);
    return withHeader(layout, rows);
  }

  /**
   * Adds an item at the end of a row (a row after the last one starts a new row). An item is in the
   * header at most once; the spacer once per row.
   *
   * @return {?object} the new layout, or null when the item is unknown or already there
   */
  function addHeaderItem(layout, id, row) {
    var api = headerApi();
    var rows = headerOf(layout);
    if (!Object.prototype.hasOwnProperty.call(api.ITEMS, id) || row < 0 || row >= api.MAX_ROWS) {
      return null;
    }
    var target = Math.min(row, rows.length);
    var placed = id === 'spacer' ? (rows[target] || []).indexOf(id) !== -1
      : rows.some(function (r) { return r.indexOf(id) !== -1; });
    if (placed) {
      return null;
    }
    while (rows.length <= target) {
      rows.push([]);
    }
    rows[target].push(id);
    return withHeader(layout, rows);
  }

  /** @return the items not in the header yet, in the list's order; the spacer is always offered */
  function headerChoices(layout) {
    var rows = headerOf(layout);
    return Object.keys(headerApi().ITEMS).filter(function (id) {
      return id === 'spacer' || !rows.some(function (r) { return r.indexOf(id) !== -1; });
    });
  }

  /** @return a layout where the box has its default settings again (its place is kept) */
  function resetBox(layout, id) {
    var out = copy(layout);
    delete out.boxes[id];
    return out;
  }

  /**
   * Moves a box to a region, before another box or at the end. Moving it into a
   * column also takes it out of "More boxes": an empty box becomes "always shown"
   * (otherwise the empty-box rule would tuck it straight back), a box with data
   * that was tucked or off becomes "shown".
   *
   * @param {object} layout  the layout
   * @param {string} id      the box to move
   * @param {string} region  top, left or right
   * @param {?string} before the box to move it in front of; null or unknown for the end
   * @param {boolean} hasData whether the box has data now
   * @return {?object} the new layout, or null when the region is the full top row
   */
  function moveTo(layout, id, region, before, hasData) {
    var out = copy(layout);
    if (REGIONS.indexOf(region) === -1 || !regionOf(out, id)) {
      return out;
    }
    if (region === 'top' && regionOf(out, id) !== 'top' && out.top.length >= TOP_MAX) {
      return null;
    }
    REGIONS.forEach(function (r) {
      out[r] = out[r].filter(function (x) {
        return x !== id;
      });
    });
    var at = before ? out[region].indexOf(before) : -1;
    if (at === -1) {
      out[region].push(id);
    } else {
      out[region].splice(at, 0, id);
    }
    var mode = settingsOf(out, id).mode;
    if (!hasData) {
      out = setSetting(out, id, 'mode', 'always');
    } else if (mode === 'tuck' || mode === 'off') {
      out = setSetting(out, id, 'mode', 'auto');
    }
    return out;
  }

  /**
   * Moves a box one place up (-1) or down (+1) in its region.
   *
   * @return {object} the new layout; unchanged at either end
   */
  function moveBy(layout, id, delta) {
    var out = copy(layout);
    var region = regionOf(out, id);
    if (!region) {
      return out;
    }
    var list = out[region];
    var from = list.indexOf(id);
    var to = from + delta;
    if (to < 0 || to >= list.length) {
      return out;
    }
    list.splice(from, 1);
    list.splice(to, 0, id);
    return out;
  }

  /**
   * Adds a widget at the top of a region, "always shown" so the provider sees it even before it has
   * data. Its id is the next free w1, w2...
   *
   * @param {object} layout the layout
   * @param {{type: string, title: string, settings: object}} widget the widget
   * @param {string} region top, left or right
   * @return {?{layout: object, id: string}} the new layout and the widget's id, or null when the
   *         region is the full top row
   */
  function addWidget(layout, widget, region) {
    var out = copy(layout);
    if (REGIONS.indexOf(region) === -1 || (region === 'top' && out.top.length >= TOP_MAX)) {
      return null;
    }
    out.widgets = out.widgets && typeof out.widgets === 'object' ? out.widgets : {};
    var n = 1;
    while (own(out.widgets, 'w' + n)) {
      n++;
    }
    var id = 'w' + n;
    out.widgets[id] = { type: widget.type, title: widget.title, settings: widget.settings };
    out[region].unshift(id);
    out.boxes[id] = { mode: 'always' };
    return { layout: out, id: id };
  }

  /** @return a layout without the widget: its place, settings and definition are all removed */
  function removeWidget(layout, id) {
    var out = copy(layout);
    if (!out.widgets || !own(out.widgets, id)) {
      return out;
    }
    delete out.widgets[id];
    delete out.boxes[id];
    REGIONS.forEach(function (region) {
      out[region] = out[region].filter(function (x) {
        return x !== id;
      });
    });
    return out;
  }

  /** @return whether id is one of the layout's own widgets */
  function isWidget(layout, id) {
    return !!(layout && layout.widgets && typeof layout.widgets === 'object' && own(layout.widgets, id));
  }

  /** @return white or black heading text, whichever reads on the colour */
  function textOn(color) {
    if (typeof color !== 'string' || !COLOR.test(color)) {
      return '';
    }
    var n = Number.parseInt(color.slice(1), 16);
    // Perceived brightness (ITU-R BT.601 weights).
    var light = (0.299 * (n >> 16) + 0.587 * ((n >> 8) & 255) + 0.114 * (n & 255)) / 255;
    return light > 0.6 ? '#000000' : '#ffffff';
  }

  var api = {
    TOP_MAX: TOP_MAX,
    MIN_ROWS: MIN_ROWS,
    MAX_ROWS: MAX_ROWS,
    ROWS_NO_LIMIT: 0,
    regionOf: regionOf,
    settingsOf: settingsOf,
    setSetting: setSetting,
    setSize: setSize,
    headerOf: headerOf,
    moveHeaderItem: moveHeaderItem,
    removeHeaderItem: removeHeaderItem,
    addHeaderItem: addHeaderItem,
    headerChoices: headerChoices,
    resetSizes: resetSizes,
    setColumn: setColumn,
    resetBox: resetBox,
    moveTo: moveTo,
    moveBy: moveBy,
    addWidget: addWidget,
    removeWidget: removeWidget,
    isWidget: isWidget,
    textOn: textOn
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.edit = api;
  }
})(typeof window !== 'undefined' ? window : this);
