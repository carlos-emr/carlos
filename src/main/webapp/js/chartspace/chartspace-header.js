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
 * ChartSpace's patient bar (#4349): up to three rows of header items, as the layout places them
 * (ChartSpaceLayout header, ChartSpaceHeaderItem). As on OSCAR 19's eChart header, an item is a
 * detail of the patient (name, age, HIN, phone, city...), one of the page's own controls (Edit
 * layout, chart search, the layout's name, Open legacy eChart), a link to a legacy patient page
 * (master record, appointment history, calculators) or a space that pushes what follows to the
 * end of its row.
 *
 * The page's own items are drawn by chartSpace.jsp and wait in #cs-header-parts; this file moves
 * them into their rows, so their listeners stay. A patient detail is built here, as text, from the
 * value the server sent (ChartSpaceHeaderViewModelAssembler); a detail with a tel: or mailto: link
 * is that link, any other copies its value when clicked, as the legacy header does. The rows are
 * checked as the server checks them: "Edit layout" is always in one.
 */
(function (root) {
  'use strict';

  var MAX_ROWS = 3;
  var EDIT_LAYOUT = 'editLayout';
  var SPACER = 'spacer';
  // Every item and what it is (ChartSpaceHeaderItem; scripts/chartspace-header.test.js keeps the
  // two lists the same).
  var ITEMS = {
    name: 'patient', age: 'patient', dob: 'patient', sex: 'patient', gender: 'patient',
    pronoun: 'patient', hin: 'patient', phone: 'patient', cellPhone: 'patient', homePhone: 'patient',
    workPhone: 'patient', email: 'patient', address: 'patient', city: 'patient', province: 'patient',
    postal: 'patient', mrp: 'patient', nextAppointment: 'patient', rosterStatus: 'patient',
    patientStatus: 'patient', chartNo: 'patient', language: 'patient',
    layoutName: 'page', editLayout: 'page', search: 'page', legacyChart: 'page',
    masterRecord: 'link', appointmentHistory: 'link', calculators: 'link',
    spacer: 'spacer'
  };
  var DEFAULT_ROWS = [['name', 'age', 'layoutName', 'editLayout', 'spacer', 'search', 'legacyChart']];
  // Details shown without a label: the name and age speak for themselves.
  var UNLABELLED = ['name', 'age'];
  var COPIED_MS = 1500;

  function own(object, key) {
    return Object.prototype.hasOwnProperty.call(object, key);
  }

  function copyRows(rows) {
    return rows.map(function (row) {
      return row.slice();
    });
  }

  /**
   * The header rows, checked as ChartSpaceLayoutValidator.header checks them: at most three rows of
   * known item ids, each item once (the spacer once per row), rows with nothing but a spacer
   * dropped; none left is the default. "Edit layout" is put back at the end of the first row when
   * it is missing.
   *
   * @param {*} raw the layout's header
   * @return {string[][]} fresh rows
   */
  function normalize(raw) {
    if (!Array.isArray(raw)) {
      return copyRows(DEFAULT_ROWS);
    }
    var placed = {};
    var rows = [];
    raw.forEach(function (rawRow) {
      if (rows.length >= MAX_ROWS || !Array.isArray(rawRow)) {
        return;
      }
      var row = [];
      var spacer = false;
      rawRow.forEach(function (id) {
        if (typeof id !== 'string' || !own(ITEMS, id)) {
          return;
        }
        if (id === SPACER) {
          if (!spacer) {
            spacer = true;
            row.push(id);
          }
        } else if (!placed[id]) {
          placed[id] = true;
          row.push(id);
        }
      });
      if (row.some(function (id) { return id !== SPACER; })) {
        rows.push(row);
      }
    });
    if (!rows.length) {
      return copyRows(DEFAULT_ROWS);
    }
    if (!placed[EDIT_LAYOUT]) {
      rows[0].push(EDIT_LAYOUT);
    }
    return rows;
  }

  /** Adds or removes one class, leaving the others. */
  function setClass(node, name, on) {
    var classes = String(node.className || '').split(/\s+/).filter(function (c) {
      return c && c !== name;
    });
    if (on) {
      classes.push(name);
    }
    node.className = classes.join(' ');
  }

  /** The first child of parent whose attribute name is value, or null. */
  function childWith(parent, name, value) {
    var kids = parent.children || [];
    for (var i = 0; i < kids.length; i++) {
      if (kids[i].getAttribute && kids[i].getAttribute(name) === value) {
        return kids[i];
      }
    }
    return null;
  }

  /** Only the links the server gives: a phone number or an email address. */
  function safeHref(href) {
    return typeof href === 'string' && /^(tel|mailto):/i.test(href) ? href : '';
  }

  /**
   * Builds one patient detail: its label (but for the name and age) and its value, a link for a
   * tel: or mailto: value, otherwise a button that copies the value.
   *
   * @return {?Element} null when the server sent no value (the record has none)
   */
  function detail(doc, id, value, labels, i18n) {
    if (!value || typeof value.text !== 'string' || !value.text) {
      return null;
    }
    var item = doc.createElement('span');
    item.className = 'cs-hd';
    item.setAttribute('data-header-item', id);
    item.setAttribute('data-generated', 'true');
    var label = typeof labels[id] === 'string' ? labels[id] : '';
    if (label && UNLABELLED.indexOf(id) === -1) {
      var labelEl = doc.createElement('span');
      labelEl.className = 'cs-hd-label';
      labelEl.textContent = label;
      item.appendChild(labelEl);
    }
    var href = safeHref(value.href);
    var valueEl;
    if (href) {
      valueEl = doc.createElement('a');
      valueEl.setAttribute('href', href);
    } else {
      valueEl = doc.createElement('button');
      valueEl.setAttribute('type', 'button');
      valueEl.setAttribute('title', i18n.clickToCopy || '');
      valueEl.addEventListener('click', function () {
        copy(valueEl, value.text, i18n);
      });
    }
    valueEl.className = 'cs-hd-value';
    valueEl.textContent = value.text;
    if (label) {
      valueEl.setAttribute('aria-label', label + ': ' + value.text);
    }
    item.appendChild(valueEl);
    return item;
  }

  /** Copies text, then says so on the button for a moment; without the clipboard API nothing happens. */
  function copy(button, text, i18n) {
    var clipboard = root.navigator && root.navigator.clipboard;
    if (!clipboard || typeof clipboard.writeText !== 'function') {
      return;
    }
    clipboard.writeText(text).then(function () {
      button.setAttribute('data-copied', i18n.copied || '');
      setClass(button, 'is-copied', true);
      root.setTimeout(function () {
        setClass(button, 'is-copied', false);
      }, COPIED_MS);
    }).catch(function () {
      // Refused by the browser: the value stays on screen to select by hand.
    });
  }

  /**
   * Places the header items in their rows. Can be called again with other rows (the layout editor):
   * everything goes back to #cs-header-parts first, so an item left out of the rows is kept, not
   * lost, and a patient detail is built once.
   *
   * @param {object} options doc, rows (normalize), values (item id -> {text, href}), i18n
   *        ({labels, clickToCopy, copied})
   * @return {?{placed: string[]}} the ids shown, or null when the page has no header
   */
  function apply(options) {
    var doc = options.doc || root.document;
    var header = doc.getElementById('cs-header');
    var parts = doc.getElementById('cs-header-parts');
    if (!header || !parts) {
      return null;
    }
    var rows = options.rows || copyRows(DEFAULT_ROWS);
    var values = options.values && typeof options.values === 'object' ? options.values : {};
    var i18n = options.i18n || {};
    var labels = i18n.labels || {};
    var rowEls = [0, 1, 2].map(function (n) {
      return childWith(header, 'data-row', String(n));
    });

    // Everything back to the parts first; spacers are made again for each placing.
    rowEls.forEach(function (rowEl) {
      if (!rowEl) {
        return;
      }
      while (rowEl.firstChild) {
        var child = rowEl.firstChild;
        if (child.getAttribute && child.getAttribute('data-header-item') === SPACER) {
          rowEl.removeChild(child);
        } else {
          parts.appendChild(child);
        }
      }
    });

    function part(id) {
      var found = childWith(parts, 'data-header-item', id);
      if (found) {
        return found;
      }
      if (ITEMS[id] === 'patient' && own(values, id)) {
        return detail(doc, id, values[id], labels, i18n);
      }
      return null;
    }

    var shown = [];
    rows.forEach(function (row, index) {
      var rowEl = rowEls[index];
      if (!rowEl) {
        return;
      }
      row.forEach(function (id) {
        var node;
        if (id === SPACER) {
          node = doc.createElement('span');
          node.className = 'cs-header-spacer';
          node.setAttribute('data-header-item', SPACER);
          node.setAttribute('aria-hidden', 'true');
        } else {
          node = part(id);
        }
        if (node) {
          rowEl.appendChild(node);
          shown.push(id);
        }
      });
    });
    rowEls.forEach(function (rowEl, index) {
      if (rowEl) {
        rowEl.hidden = index >= rows.length || !rowEl.firstChild;
      }
    });

    // The page keeps its one h1 with the patient's name: when the layout leaves the name out, it
    // stays at the start of the first row for screen readers, visually hidden.
    var title = childWith(parts, 'data-header-item', 'name') || rowEls.reduce(function (found, rowEl) {
      return found || (rowEl ? childWith(rowEl, 'data-header-item', 'name') : null);
    }, null);
    if (title && title.tagName === 'H1') {
      var nameShown = shown.indexOf('name') !== -1;
      setClass(title, 'visually-hidden', !nameShown);
      if (!nameShown && rowEls[0]) {
        rowEls[0].insertBefore(title, rowEls[0].firstChild);
        rowEls[0].hidden = false;
      }
    }
    return { placed: shown };
  }

  var api = {
    MAX_ROWS: MAX_ROWS,
    ITEMS: ITEMS,
    DEFAULT_ROWS: DEFAULT_ROWS,
    normalize: normalize,
    safeHref: safeHref,
    apply: apply
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.header = api;
  }
})(typeof window !== 'undefined' ? window : this);
