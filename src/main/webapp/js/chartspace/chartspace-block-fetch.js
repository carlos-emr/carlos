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
 * ChartSpace block request (#4349): GET encounter/chartspace/block?id=<blockId>
 * for one block, or ?ids=<a,b,c> for several (fetchBlocks). Shared by every block module so each one loads, times out and
 * fails the same way: the promise always resolves, and anything that is not the
 * expected JSON becomes {status: 'ERROR'}.
 */
(function (root) {
  'use strict';

  // Upper bound for one block request; a hung request ends as the ERROR state.
  var LOAD_TIMEOUT_MS = 15000;
  // A request for several blocks: the server loads them one after another.
  var BATCH_TIMEOUT_MS = 30000;
  var WIDGET_ID = /^w[1-9][0-9]{0,5}$/;

  // The page layout's widget definitions (setWidgetDefinitions). A widget the provider's saved
  // layout does not hold yet (one added to a chart's unsaved layout) is loaded from its definition,
  // which the server checks as it checks any layout; a saved widget of the same id always wins.
  var widgetDefinitions = {};

  /** @param {object} definitions the page layout's widgets, by id */
  function setWidgetDefinitions(definitions) {
    widgetDefinitions = definitions && typeof definitions === 'object' ? definitions : {};
  }

  /** The &widgets= parameter for the widgets among ids, or '' when there are none. */
  function widgetsParam(ids) {
    var out = {};
    var any = false;
    ids.forEach(function (id) {
      if (WIDGET_ID.test(id) && Object.prototype.hasOwnProperty.call(widgetDefinitions, id)) {
        out[id] = widgetDefinitions[id];
        any = true;
      }
    });
    return any ? '&widgets=' + encodeURIComponent(JSON.stringify(out)) : '';
  }

  /**
   * GET the block data. Always resolves: the parsed JSON on success, or
   * {status: 'ERROR'} for a non-ok status, a non-JSON content type, a body that
   * does not parse, a network failure, or no answer within LOAD_TIMEOUT_MS.
   *
   * The last two parameters exist for tests only: fetchImpl replaces
   * window.fetch, and options = {timeoutMs, setTimeoutImpl, clearTimeoutImpl}.
   * Production callers pass the first three.
   *
   * At the deadline the request is aborted through AbortController when the
   * browser has one, and the result is forced to ERROR regardless, so a fetch
   * implementation that ignores the signal cannot leave the block loading.
   * The timer is always cleared.
   */
  function fetchBlock(contextPath, blockId, demographicNo, fetchImpl, options) {
    return getJson(contextPath + '/encounter/chartspace/block?id=' + encodeURIComponent(blockId) +
      '&demographicNo=' + encodeURIComponent(demographicNo) + widgetsParam([blockId]), fetchImpl, options);
  }

  /** GET url as fetchBlock describes: always resolves, to the JSON or {status: 'ERROR'}. */
  function getJson(url, fetchImpl, options) {
    var doFetch = fetchImpl || (typeof root.fetch === 'function' ? root.fetch.bind(root) : null);
    var failure = { status: 'ERROR' };
    if (!doFetch) {
      return Promise.resolve(failure);
    }
    var opts = options || {};
    var timeoutMs = typeof opts.timeoutMs === 'number' ? opts.timeoutMs : LOAD_TIMEOUT_MS;
    var setTimer = opts.setTimeoutImpl || function (fn, ms) { return setTimeout(fn, ms); };
    var clearTimer = opts.clearTimeoutImpl || function (id) { clearTimeout(id); };
    var controller = typeof AbortController === 'function' ? new AbortController() : null;
    var timerId = null;

    var deadline = new Promise(function (resolve) {
      timerId = setTimer(function () {
        if (controller) {
          try {
            controller.abort();
          } catch (e) {
            // Aborting is best effort; the race below still ends the wait.
          }
        }
        resolve(failure);
      }, timeoutMs);
    });

    var request = Promise.resolve()
      .then(function () {
        var init = { credentials: 'same-origin', headers: { Accept: 'application/json' } };
        if (controller) {
          init.signal = controller.signal;
        }
        return doFetch(url, init);
      })
      .then(function (response) {
        var type = response && response.headers && response.headers.get('content-type');
        if (!response || !response.ok || !type || type.toLowerCase().indexOf('application/json') !== 0) {
          return failure;
        }
        return response.json();
      })
      .catch(function () {
        return failure;
      });

    return Promise.race([request, deadline]).then(function (result) {
      clearTimer(timerId);
      return result;
    }, function () {
      clearTimer(timerId);
      return failure;
    });
  }

  /**
   * GET several blocks in one request (ChartSpaceBlock2Action, ids=a,b,c): the page's first load
   * asks for its boxes in a few requests rather than one each. Always resolves: an object of block
   * id to that block's JSON, as fetchBlock would give it. A block the answer leaves out (an unknown
   * id) and every block of a request that failed, timed out or did not answer JSON is
   * {status: 'ERROR'}, so each box settles exactly as it would after a failed single request.
   *
   * The last two parameters exist for tests only, as for fetchBlock.
   */
  function fetchBlocks(contextPath, blockIds, demographicNo, fetchImpl, options) {
    var ids = Array.isArray(blockIds) ? blockIds : [];
    var opts = Object.assign({ timeoutMs: BATCH_TIMEOUT_MS }, options || {});
    var url = contextPath + '/encounter/chartspace/block?ids=' + ids.map(encodeURIComponent).join(',')
      + '&demographicNo=' + encodeURIComponent(demographicNo) + widgetsParam(ids);
    return getJson(url, fetchImpl, opts).then(function (result) {
      var blocks = result && result.blocks && typeof result.blocks === 'object' ? result.blocks : {};
      var out = {};
      ids.forEach(function (id) {
        var block = Object.prototype.hasOwnProperty.call(blocks, id) ? blocks[id] : null;
        out[id] = block && typeof block === 'object' ? block : { status: 'ERROR' };
      });
      return out;
    });
  }

  var api = { fetchBlock: fetchBlock, fetchBlocks: fetchBlocks, setWidgetDefinitions: setWidgetDefinitions,
    LOAD_TIMEOUT_MS: LOAD_TIMEOUT_MS, BATCH_TIMEOUT_MS: BATCH_TIMEOUT_MS };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.fetchBlock = fetchBlock;
    root.ChartSpace.fetchBlocks = fetchBlocks;
    root.ChartSpace.setWidgetDefinitions = setWidgetDefinitions;
  }
})(typeof window !== 'undefined' ? window : this);
