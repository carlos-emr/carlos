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
 * ChartSpace Medications block (#4349): turns the JSON of
 * encounter/chartspace/block?id=medications into a view model and renders it.
 * Never throws and never rejects: anything that is not the expected JSON becomes
 * the ERROR state, which the page shows as text.
 *
 * As the legacy eChart's Medications box: one line per medication, its outline
 * (drug, dose, directions), long-term medications emphasised and expired ones
 * dimmed. Every status the colour carries is also written as a short text tag,
 * so nothing depends on colour alone. All server strings go through textContent.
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
  // Tag order on a line; each is an i18n.medication key and a cs-med-<tag> class.
  var TAGS = ['longTerm', 'expiringSoon', 'expired', 'discontinued', 'external'];

  var fetchBlock = typeof module === 'object' && module.exports
    ? require('./chartspace-block-fetch.js').fetchBlock
    : function () { return root.ChartSpace.fetchBlock.apply(null, arguments); };

  function text(value) {
    return typeof value === 'string' ? value : '';
  }

  function flag(value) {
    return value === true;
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
        var longTerm = flag(r.longTerm);
        var current = flag(r.current);
        return {
          // The outline is the legacy box's line; the name stands in when there is none.
          text: text(r.instructions) || text(r.name),
          longTerm: longTerm,
          expiringSoon: flag(r.expiringSoon),
          // The legacy box's "expired": neither long-term nor current.
          expired: !longTerm && !current,
          discontinued: flag(r.discontinued),
          external: flag(r.external),
          // The start and end dates the provider's CPP preferences add, as the legacy box shows them.
          dates: text(r.dates)
        };
      })
    };
  }

  /** GET this block's data through the shared block request; always resolves. */
  function load(contextPath, demographicNo, fetchImpl, options) {
    return fetchBlock(contextPath, 'medications', demographicNo, fetchImpl, options);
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

    var tagLabels = labels.medication || {};
    var list = element('ul', 'cs-med-list');
    viewModel.items.forEach(function (item) {
      var classes = ['cs-med'];
      TAGS.forEach(function (tag) {
        if (item[tag]) {
          classes.push('cs-med-' + tag);
        }
      });
      var row = element('li', classes.join(' '));
      row.setAttribute('data-tip', tipText([item.text, item.dates, TAGS.filter(function (tag) {
        return item[tag];
      }).map(function (tag) {
        return text(tagLabels[tag]);
      }).join(', ')]));
      row.appendChild(element('span', 'cs-med-text', item.text));
      if (item.dates) {
        row.appendChild(element('span', 'cs-med-dates', item.dates));
      }
      TAGS.forEach(function (tag) {
        if (item[tag]) {
          row.appendChild(element('span', 'cs-tag cs-tag-' + tag, text(tagLabels[tag])));
        }
      });
      list.appendChild(row);
    });
    bodyEl.appendChild(list);
  }

  var api = {
    // Loads through the shared block request, so the page may ask for it together with others.
    batchable: true,
    id: 'medications',
    toViewModel: toViewModel,
    load: load,
    render: render
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.blocks = root.ChartSpace.blocks || {};
    root.ChartSpace.blocks.medications = api;
  }
})(typeof window !== 'undefined' ? window : this);
