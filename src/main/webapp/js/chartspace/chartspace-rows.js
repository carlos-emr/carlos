/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * ChartSpace list blocks (#4349): Documents, Labs, Ticklers, Measurements,
 * Consultations, eConsults, Forms, eForms and the history boxes all answer the same row JSON (RowBlockDto),
 * so one renderer serves them. Each turns the JSON of
 * encounter/chartspace/block?id=<id> into a view model and renders it; never
 * throws and never rejects: anything unexpected becomes the ERROR state.
 *
 * One dense line per row: its title (a link to the legacy page that opens it,
 * in a new window), an optional short value, its markers and its date. Every
 * marker is said in text (a visible tag, or hidden text for "unread", which
 * is bold), never by colour alone. All server strings go through textContent;
 * a path becomes a link only when it is application-relative ("/x", never
 * "//host").
 */
(function (root) {
  'use strict';

  // Row detail text (chartspace-tip.js): plain text, one fact per line.
  var tipText = typeof module === 'object' && module.exports
    ? require('./chartspace-tip.js').tipText
    : function () { return root.ChartSpace.tip.tipText.apply(null, arguments); };

  var LIST_BLOCKS = ['documents', 'labs', 'ticklers', 'measurements', 'consultations', 'econsults', 'forms', 'eforms',
    // The history boxes (CppNoteBlockLoader): one note per row, read-only, no link.
    'socialHistory', 'medicalHistory', 'concerns', 'reminders', 'familyHistory', 'otherMeds', 'riskFactors',
    'familyDoctor', 'messenger', 'hrm', 'diseaseRegistry', 'unresolvedIssues', 'resolvedIssues', 'dsAlerts', 'careTeam'];
  // CHANGED is a widget box's only: the widget it was built from is not one the server still has
  // (ChartSpaceWidgetResolver), so it shows that rather than another widget's rows.
  var STATES = ['OK', 'EMPTY', 'NO_ACCESS', 'CHANGED'];
  var STATE_MESSAGE = { EMPTY: 'msgEmpty', NO_ACCESS: 'msgNoAccess', ERROR: 'msgError', CHANGED: 'msgChanged' };
  var STATE_ICON = { EMPTY: 'cs-icon-empty', NO_ACCESS: 'cs-icon-no-access', ERROR: 'cs-icon-error',
    CHANGED: 'cs-icon-changed' };
  var APP_PATH = /^\/(?![\/\\])/;
  // How each RowFlag is said: a visible tag, or hidden text (the row style shows it).
  var FLAGS = {
    ABNORMAL: 'tag',
    URGENT: 'tag',
    OVERDUE: 'tag',
    HIGH_PRIORITY: 'tag',
    NO_REPORT: 'tag',
    REPORT_UNKNOWN: 'tag',
    UNAVAILABLE: 'tag',
    UNREAD: 'hidden'
  };

  var fetchBlock = typeof module === 'object' && module.exports
    ? require('./chartspace-block-fetch.js').fetchBlock
    : function () { return root.ChartSpace.fetchBlock.apply(null, arguments); };

  function text(value) {
    return typeof value === 'string' ? value : '';
  }

  function appPath(value) {
    return typeof value === 'string' && APP_PATH.test(value) ? value : '';
  }

  function knownFlags(value) {
    if (!Array.isArray(value)) {
      return [];
    }
    return value.filter(function (flag, index) {
      return typeof flag === 'string' && Object.prototype.hasOwnProperty.call(FLAGS, flag)
        && value.indexOf(flag) === index;
    });
  }

  /** The row's labelled facts: well-formed {key, value} text pairs only. */
  function details(list) {
    return (Array.isArray(list) ? list : []).filter(function (d) {
      return d && typeof d.key === 'string' && typeof d.value === 'string' && d.value.trim() !== '';
    }).map(function (d) {
      return { key: d.key, value: d.value.trim() };
    });
  }

  /**
   * "Label: value" lines for the row tip. A key the page has no label for is left out; a coded value
   * (a consultation's status) is named from detailCodes, and left out when the code is unknown. A
   * value that only repeats the row's own text (a lab named by its discipline) is left out.
   */
  function detailLines(items, labels, title) {
    var names = labels.details || {};
    var codes = labels.detailCodes || {};
    var lines = [];
    items.forEach(function (d) {
      var label = Object.prototype.hasOwnProperty.call(names, d.key) ? text(names[d.key]) : '';
      if (!label) {
        return;
      }
      var value = d.value;
      if (Object.prototype.hasOwnProperty.call(codes, d.key)) {
        var named = codes[d.key];
        value = named && Object.prototype.hasOwnProperty.call(named, value) ? text(named[value]) : '';
      }
      if (value && value !== title) {
        lines.push(label + ': ' + value);
      }
    });
    return lines;
  }

  function toViewModel(json) {
    if (!json || typeof json !== 'object' || STATES.indexOf(json.status) === -1) {
      return { state: 'ERROR', items: [] };
    }
    if (json.status !== 'OK') {
      return { state: json.status, items: [] };
    }
    if (!Array.isArray(json.items)) {
      return { state: 'ERROR', items: [] };
    }
    return {
      state: 'OK',
      incomplete: json.incomplete === true,
      items: json.items.map(function (row) {
        var r = row && typeof row === 'object' ? row : {};
        return {
          title: text(r.title),
          value: text(r.value),
          date: text(r.date),
          hint: text(r.hint),
          path: appPath(r.path),
          flags: knownFlags(r.flags),
          details: details(r.details)
        };
      })
    };
  }

  function element(tag, className, content) {
    var el = root.document.createElement(tag);
    if (className) {
      el.className = className;
    }
    if (content !== undefined) {
      el.textContent = content;
    }
    return el;
  }

  function cssName(flag) {
    return flag.toLowerCase().replace(/_/g, '-');
  }

  function render(bodyEl, viewModel, i18n, options) {
    var labels = i18n || {};
    while (bodyEl.firstChild) {
      bodyEl.removeChild(bodyEl.firstChild);
    }
    if (viewModel.state !== 'OK') {
      var note = element('p', 'cs-state cs-state-' + viewModel.state.toLowerCase().replace('_', '-'));
      var icon = element('span', 'cs-icon ' + (STATE_ICON[viewModel.state] || ''));
      icon.setAttribute('aria-hidden', 'true');
      note.appendChild(icon);
      note.appendChild(element('span', 'cs-state-text', text(labels[STATE_MESSAGE[viewModel.state]])));
      bodyEl.appendChild(note);
      return;
    }

    if (viewModel.incomplete) {
      var warning = element('p', 'cs-state cs-state-error', text(labels.msgIncomplete || labels.msgError));
      warning.setAttribute('role', 'status');
      bodyEl.appendChild(warning);
    }
    var flagLabels = labels.flags || {};
    var contextPath = text((options || {}).contextPath);
    var list = element('ul', 'cs-row-list');
    viewModel.items.forEach(function (item) {
      var classes = ['cs-row'];
      item.flags.forEach(function (flag) {
        classes.push('cs-row-' + cssName(flag));
      });
      var row = element('li', classes.join(' '));
      // Resting on the row shows it whole, with its markers, date and the loader's detail.
      row.setAttribute('data-tip', tipText([item.title + (item.value ? ' \u00b7 ' + item.value : ''),
        item.flags.map(function (flag) { return text(flagLabels[flag]); }).join(', '), item.date, item.hint]
        .concat(detailLines(item.details || [], labels, item.title))));
      var name;
      if (item.path) {
        name = element('a', 'cs-row-name', item.title);
        name.setAttribute('href', contextPath + item.path);
        name.setAttribute('target', '_blank');
        name.setAttribute('rel', 'noopener');
      } else {
        name = element('span', 'cs-row-name', item.title);
      }
      row.appendChild(name);
      if (item.value) {
        row.appendChild(element('span', 'cs-row-value', item.value));
      }
      item.flags.forEach(function (flag) {
        var label = text(flagLabels[flag]);
        row.appendChild(FLAGS[flag] === 'hidden'
          ? element('span', 'visually-hidden', label)
          : element('span', 'cs-tag cs-tag-' + cssName(flag), label));
      });
      if (item.date) {
        row.appendChild(element('span', 'cs-row-date', item.date));
      }
      list.appendChild(row);
    });
    bodyEl.appendChild(list);
  }

  /** The block API for one list block id. */
  function rowBlock(id) {
    return {
      id: id,
      // Loads through the shared block request, so the page may ask for it together with others.
      batchable: true,
      toViewModel: toViewModel,
      load: function (contextPath, demographicNo, fetchImpl, options) {
        return fetchBlock(contextPath, id, demographicNo, fetchImpl, options);
      },
      render: render
    };
  }

  var api = { LIST_BLOCKS: LIST_BLOCKS, rowBlock: rowBlock, toViewModel: toViewModel, render: render };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.blocks = root.ChartSpace.blocks || {};
    LIST_BLOCKS.forEach(function (id) {
      root.ChartSpace.blocks[id] = rowBlock(id);
    });
    // Widgets of the provider's layout (w1, w2...) answer the same rows; chartspace.js registers them.
    root.ChartSpace.rowBlock = rowBlock;
  }
})(typeof window !== 'undefined' ? window : this);
