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
 * A widget's Java type owns its settings, access checks and clinical data. This table pairs
 * each supported type with its browser factory, picker and refresh behaviour. The server
 * catalogue supplies localized labels and one-per-layout constraints for this deployment.
 */
(function (root) {
  'use strict';

  function row(list, setting, many) {
    return {
      list: list,
      many: many,
      refreshWith: list === 'measurements' ? 'measurements' : null,
      create: function (cs, id) {
        return cs.rowBlock(id);
      },
      settings: function (picked) {
        var values = picked.map(function (input) {
          return list === 'eforms' ? Number.parseInt(input.value, 10) : input.value;
        });
        var result = {};
        result[setting] = many ? values : values[0];
        return result;
      }
    };
  }

  function photo(cs, id, options, refresh, refit) {
    function reconcile() {
      refresh(id);
      refresh('documents');
    }
    return cs.photoBlock(id, {
      sample: !!options.template,
      contextPath: options.contextPath,
      demographicNo: options.demographicNo,
      canWrite: !!(options.photo && options.photo.canWrite),
      onResize: refit,
      onSaved: reconcile,
      onUncertain: reconcile
    });
  }

  var types = new Map([
    ['latestResult', row('measurements', 'mtype', false)],
    ['findings', row('measurements', 'mtypes', true)],
    ['links', row('eforms', 'eforms', true)],
    ['ocean', {
      external: true,
      available: function (options) { return !!(options.ocean && options.ocean.configured); },
      create: function (cs, id, options) {
        return cs.oceanBlock(id, !!(options.ocean && options.ocean.shown), options.ocean);
      }
    }],
    ['photos', { create: photo }]
  ]);

  function choices(options, widgets) {
    var offered = [];
    var catalogue = options.widgetCatalogue || {};
    var used = new Set(Object.values(widgets || {}).map(function (widget) { return widget.type; }));
    types.forEach(function (spec, type) {
      var entry = catalogue[type];
      if (entry && !(entry.single && used.has(type)) && (!spec.available || spec.available(options))) {
        offered.push([type, entry.label]);
      }
    });
    return offered;
  }

  var api = {
    get: function (type) { return types.get(type); },
    choices: choices
  };
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.widgets = api;
  }
})(typeof window !== 'undefined' ? window : this);
