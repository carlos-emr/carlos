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
 * ChartSpace Preventions block (#4349): turns the JSON of
 * encounter/chartspace/block?id=preventions into a view model and renders it.
 * Never throws and never rejects: anything that is not the expected JSON
 * (including the server's ERROR status for an unreadable prevention history)
 * becomes the ERROR state, which the page shows as text.
 *
 * One dense line per prevention, as the legacy eChart box: the legacy symbol
 * (its shape differs per state, so it never depends on colour alone), the name
 * and the newest date. The state is also written out for screen readers and as
 * the tooltip, with the prevention's description. All server strings go through
 * textContent.
 */
(function (root) {
  'use strict';

  // Row detail text (chartspace-tip.js): plain text, one fact per line.
  var tipText = typeof module === 'object' && module.exports
    ? require('./chartspace-tip.js').tipText
    : function () { return root.ChartSpace.tip.tipText.apply(null, arguments); };

  var STATES = ['OK', 'EMPTY', 'NO_ACCESS'];
  var STATE_MESSAGE = { EMPTY: 'msgEmpty', NO_ACCESS: 'msgNoAccess', ERROR: 'msgError' };
  var STATE_ICON = { EMPTY: 'cs-icon-empty', NO_ACCESS: 'cs-icon-no-access', ERROR: 'cs-icon-error' };
  // The legacy box's symbols, by row state; an unknown state reads as not documented.
  var SYMBOL = {
    DUE: '⚠',
    TIMING_REVIEW: '◷',
    STATUS_UNKNOWN: '?',
    CATALOGUE_REVIEW: '⚠',
    UP_TO_DATE: '✓',
    DECLINED: '✗',
    INELIGIBLE: '–',
    PENDING: '⏳',
    NOT_DOCUMENTED: '○'
  };

  var fetchBlock = typeof module === 'object' && module.exports
    ? require('./chartspace-block-fetch.js').fetchBlock
    : function () { return root.ChartSpace.fetchBlock.apply(null, arguments); };

  function text(value) {
    return typeof value === 'string' ? value : '';
  }

  function rowState(value) {
    return typeof value === 'string' && Object.prototype.hasOwnProperty.call(SYMBOL, value)
      ? value : 'NOT_DOCUMENTED';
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
      items: json.items.map(function (row) {
        var r = row && typeof row === 'object' ? row : {};
        return {
          name: text(r.name),
          description: text(r.description),
          state: rowState(r.state),
          date: text(r.date)
        };
      })
    };
  }

  /** GET this block's data through the shared block request; always resolves. */
  function load(contextPath, demographicNo, fetchImpl, options) {
    return fetchBlock(contextPath, 'preventions', demographicNo, fetchImpl, options);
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

  function render(bodyEl, viewModel, i18n) {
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

    var stateLabels = labels.prevention || {};
    var list = element('ul', 'cs-prev-list');
    viewModel.items.forEach(function (item) {
      var stateClass = item.state.toLowerCase().replace(/_/g, '-');
      var row = element('li', 'cs-prev cs-prev-' + stateClass);
      var stateLabel = text(stateLabels[item.state]);
      row.setAttribute('data-tip', tipText([item.name, stateLabel, item.date, item.description]));
      var symbol = element('span', 'cs-prev-symbol', SYMBOL[item.state]);
      symbol.setAttribute('aria-hidden', 'true');
      row.appendChild(symbol);
      row.appendChild(element('span', 'cs-prev-name', item.name));
      row.appendChild(element('span', 'visually-hidden', stateLabel));
      if (item.date) {
        row.appendChild(element('span', 'cs-prev-date', item.date));
      }
      list.appendChild(row);
    });
    bodyEl.appendChild(list);
  }

  var api = {
    // Loads through the shared block request, so the page may ask for it together with others.
    batchable: true,
    id: 'preventions',
    toViewModel: toViewModel,
    load: load,
    render: render
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.blocks = root.ChartSpace.blocks || {};
    root.ChartSpace.blocks.preventions = api;
  }
})(typeof window !== 'undefined' ? window : this);
