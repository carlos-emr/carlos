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
 * The Ocean widget (#4349): a box the Ocean toolbar draws itself into, as it does on the legacy
 * eChart. The toolbar's loader (js/custom/ocean/cme.js, included by chartSpace.jsp only when the
 * saved layout has this widget and Ocean may show) looks for #ocean_placeholder for ten seconds and
 * then loads the toolbar from the clinic's Ocean host into it. This file provides that element, and
 * adds the loader itself when the page did not include it: a widget in a layout kept for one chart
 * only (chartspace.js applyLayout) is not in the saved layout the server looked at. Nothing is
 * fetched from CARLOS, and nothing from Ocean passes through here.
 *
 * When Ocean may not show (not configured, the clinic's Show Ocean setting, or the provider's
 * Display OCEAN UI preference) the box says so instead, as its EMPTY state.
 */
(function (root) {
  'use strict';

  var PLACEHOLDER_ID = 'ocean_placeholder';
  // The id the legacy pages give the loader's script tag; one on the page means it is loaded.
  var LOADER_ID = 'mainScript';
  var loaderAdded = false;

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
      // What the loader shows here when it cannot get the toolbar.
      placeholder.setAttribute('data-unavailable-message', labels.oceanUnavailable || '');
      placeholder.setAttribute('data-address-refused-message', labels.oceanAddressRefused || '');
      bodyEl.appendChild(placeholder);
      return true;
    }
    var key = viewModel.state === 'ERROR' ? 'msgError' : 'oceanOff';
    var note = element('p', 'cs-state cs-state-' + (viewModel.state === 'ERROR' ? 'error' : 'empty'));
    note.appendChild(element('span', 'cs-state-text', typeof labels[key] === 'string' ? labels[key] : ''));
    bodyEl.appendChild(note);
    return false;
  }

  /**
   * Adds the toolbar's loader once per page, as chartSpace.jsp would have: "section" named (the
   * toolbar otherwise waits for the legacy eChart's notes), jQuery first when the page has none, then
   * cme.js with the clinic's host in its ocean-host attribute, URI-encoded as the loader expects.
   *
   * @param {{host: string, jquery: string, loader: string}} ocean the page's Ocean settings
   */
  function addLoader(ocean) {
    var doc = root.document;
    if (loaderAdded || !ocean || !ocean.loader || doc.getElementById(LOADER_ID)) {
      return;
    }
    loaderAdded = true;
    if (typeof root.section !== 'string') {
      root.section = 'chartspace';
    }
    var parent = doc.head || doc.body;
    function addCme() {
      var script = doc.createElement('script');
      script.setAttribute('id', LOADER_ID);
      script.setAttribute('ocean-host', encodeURIComponent(String(ocean.host || '')));
      script.integrity = ocean.loaderIntegrity;
      script.src = ocean.loader;
      parent.appendChild(script);
    }
    if (root.jQuery || !ocean.jquery) {
      addCme();
      return;
    }
    var jquery = doc.createElement('script');
    jquery.integrity = ocean.jqueryIntegrity;
    jquery.src = ocean.jquery;
    jquery.onload = addCme;
    parent.appendChild(jquery);
  }

  /**
   * The block API for the layout's Ocean widget.
   *
   * @param {string} id      the widget id (w1, w2...)
   * @param {boolean} shown  whether Ocean may show on this page (decided by the server)
   * @param {{host: string, jquery: string, loader: string}} [ocean] where the loader and jQuery are,
   *     and the clinic's Ocean host; without it the box relies on the page's own loader
   */
  function oceanBlock(id, shown, ocean) {
    return {
      id: id,
      toViewModel: toViewModel,
      load: function () {
        return Promise.resolve({ status: shown ? 'OK' : 'EMPTY' });
      },
      render: function (bodyEl, viewModel, i18n) {
        if (render(bodyEl, viewModel, i18n) && shown) {
          addLoader(ocean);
        }
      }
    };
  }

  var api = {
    PLACEHOLDER_ID: PLACEHOLDER_ID,
    LOADER_ID: LOADER_ID,
    oceanBlock: oceanBlock,
    toViewModel: toViewModel,
    render: render
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.oceanBlock = oceanBlock;
  }
})(typeof window !== 'undefined' ? window : this);
