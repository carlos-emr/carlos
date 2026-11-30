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
 * ChartSpace Labs block (#4349): turns the JSON of
 * encounter/chartspace/block?id=labs into a view model and renders it.
 * Never throws and never rejects: anything unexpected becomes the ERROR state.
 *
 * As the legacy eChart's Lab Result box: one line per lab with its service date,
 * unread labs (the legacy *name*) in bold and abnormal ones in red, each also
 * said in text. Each name opens the legacy lab viewer in a new window. All
 * server strings go through textContent; a viewer path is used only when it is
 * an application-relative path.
 */
(function (root) {
  'use strict';

  var STATES = ['OK', 'EMPTY', 'NO_ACCESS'];
  var STATE_MESSAGE = { EMPTY: 'msgEmpty', NO_ACCESS: 'msgNoAccess', ERROR: 'msgError' };
  var STATE_ICON = { EMPTY: 'cs-icon-empty', NO_ACCESS: 'cs-icon-no-access', ERROR: 'cs-icon-error' };
  // Only an application-relative path ("/x", never "//host" or "/\\host") becomes a link.
  var APP_PATH = /^\/(?![\/\\])/;

  var fetchBlock = typeof module === 'object' && module.exports
    ? require('./chartspace-block-fetch.js').fetchBlock
    : function () { return root.ChartSpace.fetchBlock.apply(null, arguments); };

  function text(value) {
    return typeof value === 'string' ? value : '';
  }

  function flag(value) {
    return value === true;
  }

  function appPath(value) {
    return typeof value === 'string' && APP_PATH.test(value) ? value : '';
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

  function toViewModelWith(json, mapRow) {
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
        return mapRow(row && typeof row === 'object' ? row : {});
      })
    };
  }

  /** Clears the body and, for any state but OK, writes the state message; true when OK. */
  function renderState(bodyEl, viewModel, labels) {
    while (bodyEl.firstChild) {
      bodyEl.removeChild(bodyEl.firstChild);
    }
    if (viewModel.state === 'OK') {
      return true;
    }
    var note = element('p', 'cs-state cs-state-' + viewModel.state.toLowerCase().replace('_', '-'));
    var icon = element('span', 'cs-icon ' + (STATE_ICON[viewModel.state] || ''));
    icon.setAttribute('aria-hidden', 'true');
    note.appendChild(icon);
    note.appendChild(element('span', 'cs-state-text', text(labels[STATE_MESSAGE[viewModel.state]])));
    bodyEl.appendChild(note);
    return false;
  }

  /** The row's name: a link to its legacy viewer in a new window when it has one, else text. */
  function nameElement(className, label, path, options) {
    if (!path) {
      return element('span', className, label);
    }
    var link = element('a', className, label);
    link.setAttribute('href', text((options || {}).contextPath) + path);
    link.setAttribute('target', '_blank');
    link.setAttribute('rel', 'noopener');
    return link;
  }

  function toViewModel(json) {
    return toViewModelWith(json, function (r) {
      return {
        name: text(r.name),
        date: text(r.date),
        abnormal: flag(r.abnormal),
        unread: flag(r.unread),
        path: appPath(r.path)
      };
    });
  }

  /** GET this block's data through the shared block request; always resolves. */
  function load(contextPath, demographicNo, fetchImpl, options) {
    return fetchBlock(contextPath, 'labs', demographicNo, fetchImpl, options);
  }

  function render(bodyEl, viewModel, i18n, options) {
    var labels = i18n || {};
    if (!renderState(bodyEl, viewModel, labels)) {
      return;
    }
    var tags = labels.lab || {};
    var list = element('ul', 'cs-row-list');
    viewModel.items.forEach(function (item) {
      var row = element('li', 'cs-row' + (item.abnormal ? ' cs-row-abnormal' : '') + (item.unread ? ' cs-row-unread' : ''));
      row.appendChild(nameElement('cs-row-name', item.name, item.path, options));
      if (item.unread) {
        row.appendChild(element('span', 'visually-hidden', text(tags.unread)));
      }
      if (item.abnormal) {
        row.appendChild(element('span', 'cs-tag cs-tag-abnormal', text(tags.abnormal)));
      }
      if (item.date) {
        row.appendChild(element('span', 'cs-row-date', item.date));
      }
      list.appendChild(row);
    });
    bodyEl.appendChild(list);
  }

  var api = { id: 'labs', toViewModel: toViewModel, load: load, render: render };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.blocks = root.ChartSpace.blocks || {};
    root.ChartSpace.blocks.labs = api;
  }
})(typeof window !== 'undefined' ? window : this);
