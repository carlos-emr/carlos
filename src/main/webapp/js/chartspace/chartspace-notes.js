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
 * ChartSpace's encounter notes (#4349): the legacy eChart's notes and note editor, in a frame
 * under ChartSpace's own boxes. The frame opens the legacy chart route with chartspaceNotes=true,
 * so the legacy page loads only its notes (its header, navbars and CPP boxes are what ChartSpace
 * already shows). Writing, signing, saving, printing and the note lock are all the legacy page's.
 *
 * What this file adds is how the frame fits the page:
 *  - it fills the centre column down to the bottom of the window, and never gets shorter than
 *    MIN_HEIGHT: as the boxes above it grow it shrinks, down to that;
 *  - when the legacy editor leaves the chart for another page (Sign, Save & Bill opens the
 *    billing form in the encounter window, a lost session the sign-in page), the whole window
 *    goes there, as the legacy encounter window would;
 *  - when the frame shows a chart page that is not the notes (a save error), the provider is
 *    offered "Reload notes". Sign & Save and Exit close this window from inside the frame.
 */
(function (root) {
  'use strict';

  // The least height the notes and editor keep: the editor's buttons above and below it and about
  // seven lines of note text. The boxes above the notes are held back so it always has this
  // (chartspace.js topRoom), and a window too short for it scrolls instead.
  var MIN_HEIGHT = 300;
  // The space the frame leaves below it, at the bottom of the window.
  var BOTTOM_GAP = 16;
  // Pages of the legacy chart itself; anything else replaces the whole window.
  var CHART_PATHS = [/\/CaseManagementEntry[A-Za-z]*$/, /\/CaseManagementView$/, /\/casemgmt\//, /\/encounter\//];
  // The legacy issue codes and message keys that /CaseManagementViewListNotes accepts.
  var CPP = new Map([
    ['socialHistory', ['SocHistory', 'socHistory']],
    ['medicalHistory', ['MedHistory', 'medHistory']],
    ['concerns', ['Concerns', 'onGoing']],
    ['reminders', ['Reminders', 'reminders']],
    ['familyHistory', ['FamHistory', 'famHistory']],
    ['otherMeds', ['OMeds', 'oMeds']],
    ['riskFactors', ['RiskFactors', 'riskFactors']]
  ]);

  /**
   * Load one legacy CPP panel on demand in the notes frame. Its authorized add link supplies
   * the issue ids, position count and save URL to the chart's own editor. The existing chart
   * keeps its note lock, signed program context, date validation and issue refreshes.
   */
  function addCpp(doc, demographicNo, blockId, onSaved, onFailure) {
    var issue = CPP.get(blockId);
    var frame = doc.getElementById('cs-notes-frame');
    var page = frame && frame.contentDocument;
    var win = frame && frame.contentWindow;
    var notes = page && page.getElementById('topContent');
    var editor = page && page.getElementById('showEditNote');
    var config = doc.getElementById('cs-config');
    var patient = String(demographicNo);
    var panelId = 'csCppPanel';
    var previous = page && page.getElementById(panelId);

    function ready() {
      return notes && editor && config && doc.getElementById('cs-notes-frame') === frame
        && frame.contentDocument === page && win.chartSpaceNotesOnly
        && notes === page.getElementById('topContent') && notes.getAttribute('data-patient') === patient
        && String(win.demographicNo) === patient && win.chartContext === config.getAttribute('data-chart-context')
        && !win.issueUpdatesPending && !win.noteSwitchSavePending && !win.noteSignPreflightPending
        && !win.noteSaveAwaitingConfirmation && !win.autoSaveOperation && !win.lostNoteLock
        && (!editor.style.display || editor.style.display === 'none');
    }

    if (!issue || !ready() || (previous && previous.hasAttribute('aria-busy'))) {
      return onFailure();
    }
    if (previous) previous.remove();
    var panel = page.createElement('div');
    panel.setAttribute('id', panelId);
    panel.setAttribute('aria-busy', 'true');
    panel.hidden = true;
    page.body.appendChild(panel);
    function loaded(ok) {
      if (!panel.hasAttribute('aria-busy')) return;
      panel.removeAttribute('aria-busy');
      var add = ok && ready() && panel.querySelector('.nav-menu-add-button a');
      if (!add) {
        panel.remove();
        return onFailure();
      }
      add.click();
      if (editor.style.display !== 'table') {
        panel.remove();
        return onFailure();
      }
      // The legacy chart offsets this editor by the width of its sidebars. The notes frame
      // has neither sidebar and can be as short as 300px. Keep every field and Save reachable.
      Object.assign(editor.style, { display: 'block', position: 'fixed', inset: '8px', overflow: 'auto' });
      panel.textContent = '';
      // updateCPPNote replaces just this panel with the saved listing. Cancel and rejected
      // saves leave it alone. Each invocation owns a new panel, so a retry cannot notify twice.
      var observer = new win.MutationObserver(function () {
        observer.disconnect();
        panel.remove();
        if (frame.contentDocument === page) onSaved();
      });
      observer.observe(panel, { childList: true });
    }
    try {
      var url = win.chartActionUrl('/CaseManagementViewListNotes?cmd=' + panelId
        + '&providerNo=' + encodeURIComponent(win.providerNo) + '&demographicNo=' + encodeURIComponent(patient)
        + '&appointment_no=' + encodeURIComponent(win.appointmentNo || 0)
        + '&issue_code=' + issue[0] + '&title=encounter.' + issue[1] + '.title');
      win.loadDiv(panelId, url, 0, loaded);
    } catch (error) {
      loaded(false);
    }
  }

  /**
   * What a page loaded in the notes frame is.
   *
   * @param {string} pathname    the frame's location path
   * @param {string} contextPath the application's context path
   * @param {boolean} hasNotes   whether the page holds the legacy notes (#notCPP)
   * @return {string} 'notes' (the editor), 'chart' (another chart page, such as a save error), or
   *         'leave' (a page the encounter window itself should show)
   */
  function classify(pathname, contextPath, hasNotes) {
    if (hasNotes) {
      return 'notes';
    }
    var path = typeof pathname === 'string' ? pathname : '';
    var ctx = typeof contextPath === 'string' ? contextPath : '';
    if (path === 'blank' || path === '') {
      return 'chart';
    }
    if (path.indexOf(ctx + '/') !== 0) {
      return 'leave';
    }
    var rest = path.slice(ctx.length);
    return CHART_PATHS.some(function (pattern) {
      return pattern.test(rest);
    }) ? 'chart' : 'leave';
  }

  /** The frame's height: down to the bottom of the window, never under MIN_HEIGHT. */
  function frameHeight(windowHeight, frameTop, gap) {
    return Math.max(MIN_HEIGHT, Math.floor(windowHeight - frameTop - gap));
  }

  /**
   * Wires the notes frame on the page; a no-op when the page has none.
   *
   * @param {object} options contextPath
   */
  function attach(options) {
    var doc = root.document;
    var frame = doc.getElementById('cs-notes-frame');
    var lost = doc.getElementById('cs-notes-lost');
    var reload = doc.getElementById('cs-notes-reload');
    if (!frame) {
      return;
    }
    var src = frame.getAttribute('src');
    var contextPath = (options && options.contextPath) || '';

    function size() {
      var rect = frame.getBoundingClientRect();
      frame.style.height = frameHeight(root.innerHeight, rect.top + root.scrollY, BOTTOM_GAP) + 'px';
    }

    function onFrameLoad() {
      var location;
      var hasNotes = false;
      try {
        location = frame.contentWindow.location;
        hasNotes = !!frame.contentDocument.getElementById('notCPP');
      } catch (e) {
        // Not this application's page (it never should be): leave the frame alone.
        return;
      }
      var kind = classify(location.pathname, contextPath, hasNotes);
      if (kind === 'leave') {
        root.location.assign(location.href);
        return;
      }
      if (lost) {
        lost.hidden = kind === 'notes';
      }
    }
    frame.addEventListener('load', onFrameLoad);
    // DOMContentLoaded, which this runs from, does not wait for the frame: a quick answer (an error
    // page, the sign-in page) may have loaded already, and its load event has gone. Such a page is
    // looked at now. The frame's first document, about:blank, is not: the src page is still coming.
    try {
      var loaded = frame.contentDocument;
      if (loaded && loaded.readyState === 'complete' && frame.contentWindow.location.href !== 'about:blank') {
        onFrameLoad();
      }
    } catch (e) {
      // Not this application's page: the load handler leaves it alone too.
    }
    if (reload) {
      reload.addEventListener('click', function () {
        if (lost) {
          lost.hidden = true;
        }
        frame.setAttribute('src', src);
      });
    }
    size();
    root.addEventListener('resize', size);
    // The boxes above the notes settle after the page loads; the frame follows them.
    if (typeof root.ResizeObserver === 'function') {
      var observer = new root.ResizeObserver(size);
      // The boxes above the notes, and the list of matching notes above the frame.
      ['cs-top', 'cs-note-hits'].forEach(function (id) {
        var node = doc.getElementById(id);
        if (node) {
          observer.observe(node);
        }
      });
    }
  }

  var api = { MIN_HEIGHT: MIN_HEIGHT, BOTTOM_GAP: BOTTOM_GAP, classify: classify, frameHeight: frameHeight,
    attach: attach, addCpp: addCpp };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.notes = api;
  }
})(typeof window !== 'undefined' ? window : this);
