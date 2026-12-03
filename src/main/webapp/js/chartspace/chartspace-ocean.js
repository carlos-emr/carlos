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
 * The Ocean widget (#4349): a box the Ocean toolbar draws itself into, as it does on the legacy
 * eChart. The toolbar's loader (js/custom/ocean/cme.js, included by chartSpace.jsp only when the
 * layout has this widget and Ocean may show) looks for #ocean_placeholder for ten seconds and then
 * loads the toolbar from the clinic's Ocean host into it. This file only provides that element:
 * nothing is fetched from CARLOS, and nothing from Ocean passes through here.
 *
 * When Ocean may not show (not configured, the clinic's Show Ocean setting, or the provider's
 * Display OCEAN UI preference) the box says so instead, as its EMPTY state.
 */
(function (root) {
  'use strict';

  var PLACEHOLDER_ID = 'ocean_placeholder';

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

  function toViewModel(json) {
    var state = json && (json.status === 'OK' || json.status === 'EMPTY') ? json.status : 'ERROR';
    return { state: state, items: [] };
  }

  function render(bodyEl, viewModel, i18n) {
    var labels = i18n || {};
    while (bodyEl.firstChild) {
      bodyEl.removeChild(bodyEl.firstChild);
    }
    // A layout holds one Ocean widget (the server keeps one), and the toolbar needs a unique id.
    if (viewModel.state === 'OK' && !root.document.getElementById(PLACEHOLDER_ID)) {
      var placeholder = element('div', 'cs-ocean');
      placeholder.setAttribute('id', PLACEHOLDER_ID);
      bodyEl.appendChild(placeholder);
      return;
    }
    var key = viewModel.state === 'ERROR' ? 'msgError' : 'oceanOff';
    var note = element('p', 'cs-state cs-state-' + (viewModel.state === 'ERROR' ? 'error' : 'empty'));
    note.appendChild(element('span', 'cs-state-text', typeof labels[key] === 'string' ? labels[key] : ''));
    bodyEl.appendChild(note);
  }

  /**
   * The block API for the layout's Ocean widget.
   *
   * @param {string} id      the widget id (w1, w2...)
   * @param {boolean} shown  whether Ocean may show on this page (decided by the server)
   */
  function oceanBlock(id, shown) {
    return {
      id: id,
      toViewModel: toViewModel,
      load: function () {
        return Promise.resolve({ status: shown ? 'OK' : 'EMPTY' });
      },
      render: render
    };
  }

  var api = { PLACEHOLDER_ID: PLACEHOLDER_ID, oceanBlock: oceanBlock, toViewModel: toViewModel, render: render };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.oceanBlock = oceanBlock;
  }
})(typeof window !== 'undefined' ? window : this);
