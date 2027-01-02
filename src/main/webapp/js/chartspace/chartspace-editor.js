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
 * Editing the layout on the ChartSpace page (#4349). Attached by chartspace.js
 * only when the provider may change their own layout (_pref w).
 *
 *  - Editing is a mode: "Edit layout" in the patient bar turns it on and "Done"
 *    off, and every page opens with it off. Only while it is on can a box be
 *    dragged, its gear be seen, and a widget be added, the layout reset or saved
 *    as the clinic default; the rest of the time the chart is only read.
 *
 *  - Drag a box by its title bar, or a "More boxes" chip, to a place in the left
 *    or right column or above the notes, or onto "More boxes" to tuck it away.
 *  - The gear in a box's title bar opens its settings: column, position, mode,
 *    rows, heading colour, bold heading and text size. It does everything
 *    dragging does, from the keyboard.
 *  - The patient bar: drag a header item by its grip (or move it with the arrow
 *    keys) within its row or to another row, take it out with x ("Edit layout"
 *    stays), or add one from "Add to header".
 *  - The page's sizes: drag the handle on a side column's inner edge for its
 *    width, or the one under the boxes above the notes for their height (more
 *    boxes fit there once it is taller); "Page sizes" sets them as numbers, with
 *    how many boxes sit side by side above the notes.
 *  - Every change shows at once and is saved to the provider's own layout
 *    (encounter/chartspace/layoutSave, POST with the CSRF token); "Reset my layout"
 *    removes it, and an administrator can save it as the clinic default or reset
 *    the clinic default to the built-in layout (both ask first).
 *
 * Layout changes go through chartspace-edit.js, which never mutates its input;
 * handlers always read the current layout when they run, never a copy captured
 * earlier. DOM is built with createElement/textContent only.
 */
(function (root) {
  'use strict';

  var SAVE_DELAY_MS = 500;
  // The layout format this editor reads (ChartSpaceLayout.CURRENT_VERSION). An answer in any other
  // format is refused rather than shown, so raising the server's version without teaching this
  // editor the new format fails a save instead of corrupting the screen; scripts/chartspace-editor.test.js
  // fails the build while the two differ.
  var LAYOUT_VERSION = 2;
  // Set just before the page reloads after adding a widget, so the editor comes back on.
  var REOPEN_KEY = 'chartspace.editing.reopen';
  // Beside it, the message to show once the page is back: a reload to show another window's layout
  // would otherwise wipe the only word of why the provider's change is gone. Holds an i18n key.
  var NOTICE_KEY = 'chartspace.editing.notice';

  /**
   * HTTP boundary for layout writes and chart-only checks. No editor state or rendering: which of an
   * answer's versions the page takes is for the caller, who knows what the page goes on to show.
   */
  function layoutClient(doc, contextPath) {
    var base = contextPath + '/encounter/chartspace/';

    /**
     * The CSRF token for a layout request. The page's own token request (csrf-token.jspf) is waited
     * for; when it failed, the token is asked for again, within a time limit (carlosEnsureCsrfParam),
     * so a later save is not sent with the same empty token and refused.
     */
    function csrfToken() {
      var ready = root.csrfTokenReady ? Promise.resolve(root.csrfTokenReady).catch(function () {}) : Promise.resolve();
      return ready.then(function () {
        if (typeof root.carlosEnsureCsrfParam !== 'function') {
          var input = doc.querySelector('input[name="CSRF-TOKEN"]');
          return input ? input.value : '';
        }
        return root.carlosEnsureCsrfParam(new root.URLSearchParams(), contextPath).then(function (params) {
          return params.get('CSRF-TOKEN');
        });
      });
    }

    /**
     * POSTs one operation; resolves with its JSON answer, rejects on any other answer.
     *
     * @param {string} operation  the last part of its address, for example 'layoutSave'
     */
    function post(operation, params) {
      var body = new root.URLSearchParams(params);
      return csrfToken().then(function (token) {
        return send(base + operation, body, token);
      }).catch(function (error) {
        if (error && !error.conflict) {
          // No usable answer: whether the server stored this is unknown (a lost response, say).
          error.params = params;
        }
        throw error;
      });
    }

    function send(url, body, token) {
      return root.fetch(url, {
        method: 'POST',
        credentials: 'same-origin',
        // fetch() is not hijacked by CSRFGuard's script: the token goes in the header itself.
        headers: { 'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest' },
        body: body
      }).then(function (response) {
        var type = response.headers.get('Content-Type') || '';
        // 409: another window saved the layout since this page's version. Its answer holds what is
        // stored now, which the caller shows instead of the refused change.
        var conflict = response.status === 409;
        if ((!response.ok && !conflict) || type.indexOf('application/json') !== 0) {
          throw new Error('layout request failed');
        }
        return response.json().then(function (answer) {
          return { answer: answer, conflict: conflict };
        });
      }).then(function (reply) {
        var answer = reply.answer;
        if (!answer || !answer.layout || answer.layout.version !== LAYOUT_VERSION) {
          throw new Error('missing or unsupported layout in response');
        }
        if (reply.conflict) {
          var refused = new Error('layout changed in another window');
          refused.conflict = answer;
          throw refused;
        }
        return answer;
      });
    }

    return post;
  }

  function attach(page) {
    var doc = page.doc;
    var options = page.options;
    var i18n = options.i18n || {};
    var t = i18n.edit || {};
    var titles = i18n.titles || {};
    var edit = root.ChartSpace.edit;
    // The versions of the stored layouts this page's edits are based on (the provider's own, and the
    // clinic's). Every write sends the one it is based on (basedOn); a provider save also sends the
    // clinic's (clinicBasedOn), which the server checks while the layout shown is the inherited clinic
    // one. When another window has written since, the server refuses the write (409) rather than
    // silently undo that window's change. Opened from a chart, these are the versions of the layout
    // that chart shows (chartspace.js), not of a freshly loaded one. A page given none sends none,
    // which the server refuses as stale.
    var versions = options.layoutVersions && typeof options.layoutVersions === 'object'
      ? { provider: options.layoutVersions.provider, clinic: options.layoutVersions.clinic } : {};
    // After a clinic save or reset is refused because another administrator changed the clinic
    // default first: { version, reset } for that refusal, so only a retry of the same clinic action,
    // confirmed again, uses that version knowingly (a refused clinic save never arms a blind clinic
    // reset, or vice versa). Kept apart from versions.clinic, which stays the basis of the layout
    // this page shows: a provider save of a draft made from the inherited clinic layout must still
    // be refused once that layout has been replaced, not pass because an administrative write was
    // refused in between. Null when none.
    var clinicConfirmed = null;
    var post = layoutClient(doc, options.contextPath);

    /**
     * Takes an answer's versions as the basis of the next writes, but only those this page now
     * stands on: the scope the operation itself wrote, and, when the page shows the answer's layout,
     * whatever that layout came from (the provider's own, or the inherited clinic one). Any other
     * version stays where the page last saw it, so a provider autosave never quietly moves the
     * clinic's basis past a clinic change this page never showed, nor a clinic save the provider's.
     *
     * @param {object} answer  the server's answer
     * @param {?string} scope  'provider' or 'clinic', the scope the operation wrote; null for none
     * @param {boolean} shown  whether the page now shows answer.layout
     */
    function adopt(answer, scope, shown) {
      if (!answer) {
        return;
      }
      if ((scope === 'provider' || shown) && typeof answer.version === 'string') {
        versions.provider = answer.version;
      }
      if ((scope === 'clinic' || (shown && answer.source !== 'PROVIDER')) && typeof answer.clinicVersion === 'string') {
        versions.clinic = answer.clinicVersion;
        // Written, or shown here: the clinic layout this page now stands on is that one.
        clinicConfirmed = null;
      }
    }

    /** A write's parameters, with the version it is based on when the page has one. */
    function versioned(params, basis) {
      if (typeof basis === 'string') {
        params.basedOn = basis;
      }
      return params;
    }

    function saveOwn(layout) {
      var params = versioned({ layout: layout }, versions.provider);
      if (typeof versions.clinic === 'string') {
        params.clinicBasedOn = versions.clinic;
      }
      return post('layoutSave', params);
    }

    /** The version a clinic save or reset is based on: the one confirmed after its refusal, else the page's. */
    function clinicBasis(reset) {
      return clinicConfirmed !== null && clinicConfirmed.reset === reset ? clinicConfirmed.version : versions.clinic;
    }
    // The template editor (ViewChartSpaceTemplateController). Opened from a chart (from=echart), its
    // changes are for that chart only: the server checks each one (layoutCheck) and stores nothing,
    // the chart shows it (its ChartSpace.applyLayout) until it opens another patient, and "Save"
    // stores it as the provider's own layout.
    var template = options.template && typeof options.template === 'object' ? options.template : null;
    var forChart = !!(template && template.from === 'echart');
    var originalChart;
    try {
      originalChart = forChart && root.opener && root.opener.ChartSpace;
    } catch (ignored) {
      // The originating window has navigated away.
    }

    function el(tag, className, content) {
      var node = doc.createElement(tag);
      if (className) {
        node.className = className;
      }
      if (content !== undefined) {
        node.textContent = content;
      }
      return node;
    }

    function fmt(pattern, args) {
      return String(pattern || '').replace(/\{(\d)\}/g, function (match, index) {
        return args[index] !== undefined ? String(args[index]) : match;
      });
    }

    // ---- Saving ---------------------------------------------------------------------------

    var status = doc.getElementById('cs-layout-status');
    var resetButton = doc.getElementById('cs-layout-reset');
    var clinicButton = doc.getElementById('cs-layout-save-clinic');
    var editedMark = doc.getElementById('cs-layout-edited');
    var saveTimer = null;
    var saving = false;
    var pending = false;
    // A change made and not sent yet (its timer is running), and whether the last save failed: what
    // flush() needs before the page is left.
    var dirty = false;
    var saveFailed = false;
    // A save at the latest revision was refused because another window saved first: leaving (Done,
    // another sample) waits once, so the provider sees that message rather than lose the change unseen.
    var conflicted = false;
    // Whether that refusal left a newer draft on the page (not the stored layout): Done then says so.
    var draftConflicted = false;
    // The same for the clinic default: a clinic save or reset refused because another administrator
    // changed it first. Leaving waits once so its own message is seen.
    var clinicConflicted = false;
    // Whether that refused clinic write was a reset, which Done's message then names.
    var clinicConflictedReset = false;
    // An automatic chart-only check cannot retry an explicit persistent write.
    var writeFailed = { provider: false, clinic: false };
    var keeping = 0;
    // A failed Reset, preset, import or addition belongs only to that layout revision.
    var failedReplacement = -1;
    // Moved on by every change and by every action that replaces the layout (Save, Discard, Reset,
    // the layout text). A save's answer is shown, and passed to the chart, only while its revision
    // is still the latest: an older answer would bring back a layout the provider has moved past.
    var revision = 0;
    // The layout's writes, one after another. Every write of the provider's layout (each save, Save
    // from a chart, Reset, a preset, the layout text, an added widget or header detail) is sent only
    // once the one before it has been answered, whichever started first, so the server applies them
    // in the order they were made and an older one never lands on top of a newer one.
    var inflight = Promise.resolve();
    var queued = 0;
    // Moved on, per scope, by every write refused because another window wrote first. A write queued
    // before that is never sent: it was made, and for the clinic confirmed, against the layout this
    // page showed then, and sending it now would carry the version the refusal brought and so
    // overwrite that window's change after all. It fails instead, with the refusal's answer, as if it
    // had been refused itself, and its own handler reports it.
    var conflicts = { provider: 0, clinic: 0 };
    var lastConflict = { provider: null, clinic: null };
    // Layout sent by a provider save whose response was lost, for the next provider write only.
    var unanswered = null;

    /** Whether two layouts are the same, whatever the order of their keys. */
    function sameLayout(a, b) {
      if (a === b) {
        return true;
      }
      if (!a || !b || typeof a !== 'object' || typeof b !== 'object' || Array.isArray(a) !== Array.isArray(b)) {
        return false;
      }
      var keys = Object.keys(a);
      if (keys.length !== Object.keys(b).length) {
        return false;
      }
      return keys.every(function (key) {
        return Object.prototype.hasOwnProperty.call(b, key) && sameLayout(a[key], b[key]);
      });
    }

    /**
     * A provider save always creates a customised provider layout. Another window can reset to
     * an identical clinic layout or preset, so check the source before comparing layouts.
     * If the server filled in defaults or cleaned titles, ask it to normalise the sent layout
     * without storing it (layoutCheck). Only a match allows a retry with the returned version.
     *
     * @return {Promise<boolean>} never rejects
     */
    function ownLostSave(answer) {
      var sent = unanswered;
      unanswered = null; // A later conflict belongs to a new edit, even if this one did not match.
      if (sent === null || !answer || answer.source !== 'PROVIDER' || answer.customised !== true) {
        return Promise.resolve(false);
      }
      var mine;
      try {
        mine = JSON.parse(sent);
      } catch (e) {
        return Promise.resolve(false);
      }
      if (sameLayout(mine, answer.layout)) {
        return Promise.resolve(true);
      }
      return post('layoutCheck', { layout: sent }).then(function (checked) {
        return !!checked && sameLayout(checked.layout, answer.layout);
      }, function () {
        return false;
      });
    }

    /**
     * Sends a write after every write queued before it.
     *
     * @param {function(): Promise} send starts the request
     * @param {string} [scope] whose failure this records: 'provider', 'clinic' or 'replacement'
     * @param {string} [writes] the stored layout the request writes, 'provider' or 'clinic'; none
     *        for a chart-only check. Such a write is cancelled when a write of the same scope is
     *        refused as stale while it waits.
     * @return {Promise} the request's own outcome
     */
    function queue(send, scope, writes) {
      queued++;
      var mine = revision;
      var generation = writes ? conflicts[writes] : 0;
      function attempt() {
        return send().then(function (answer) {
          if (writes === 'provider') {
            unanswered = null;
          }
          return answer;
        }, function (error) {
          if (writes && error && error.conflict) {
            var own = writes === 'provider' ? ownLostSave(error.conflict) : Promise.resolve(false);
            // Settled before anything queued behind this write runs (it waits for this result).
            return own.then(function (stored) {
              if (stored) {
                // Stored after all: send this write again, based on that save's version.
                adopt(error.conflict, 'provider', false);
                return attempt();
              }
              // Before anything queued behind this write runs: the next one checks the generation.
              conflicts[writes]++;
              lastConflict[writes] = error.conflict;
              throw error;
            });
          }
          if (writes === 'provider' && error && error.params && typeof error.params.layout === 'string') {
            unanswered = error.params.layout;
          }
          throw error;
        });
      }
      var result = inflight.then(function () {
        if (writes && conflicts[writes] !== generation) {
          var cancelled = new Error('layout changed in another window');
          cancelled.conflict = lastConflict[writes];
          cancelled.cancelled = true;
          throw cancelled;
        }
        return attempt();
      });
      function done(failed) {
        if (scope === 'replacement') {
          if (failed) {
            failedReplacement = mine;
          }
        } else if (scope) {
          writeFailed[scope] = failed;
        }
        queued--;
      }
      inflight = result.then(function () { done(false); }, function () { done(true); });
      return result;
    }

    function say(text) {
      if (status) {
        status.textContent = text || '';
      }
    }

    /** Shows whose layout this is now: "(edited)" and Reset only for the provider's own. */
    function showSource(source, customised) {
      var own = source === 'PROVIDER' && customised === true;
      if (editedMark) {
        editedMark.hidden = !customised;
      }
      if (resetButton) {
        resetButton.hidden = !own;
      }
    }

    /**
     * A chart-only change needs a live recipient. A saved change stands even if the chart
     * closed before the answer arrived. A layout for that
     * chart alone goes with the keys the server issued for its widgets when it checked it, which
     * that chart's widget boxes read by (ChartSpaceIssuedWidgets).
     */
    function tellChart(layout, saved, widgetKeys) {
      try {
        var chart = root.opener && !root.opener.closed && root.opener.ChartSpace;
        if (forChart && chart && chart === originalChart && typeof chart.applyLayout === 'function') {
          // With the versions this layout stands on, which the chart keeps for the next editor it opens.
          chart.applyLayout(JSON.stringify(layout), saved, widgetKeys ? JSON.stringify(widgetKeys) : undefined,
            JSON.stringify(versions));
          return;
        }
      } catch (e) {
        // The opening window may have navigated away.
      }
      if (forChart && !saved) {
        // layoutCheck stores nothing. Keep the edit available for Save or Discard.
        throw new Error('chart could not receive the layout');
      }
    }

    /**
     * After a clinic save or reset of this page's own: hands the chart that opened this editor the
     * clinic version the page now stands on. The chart keeps its layout (saved, or for it alone),
     * but the next editor it opens is based on the clinic layout this administrator wrote, not the
     * one it replaced; otherwise that editor's first save would be refused as changed elsewhere.
     */
    function tellChartClinicVersion() {
      try {
        var chart = root.opener && !root.opener.closed && root.opener.ChartSpace;
        if (forChart && chart && chart === originalChart && typeof chart.adoptClinicVersion === 'function'
          && typeof versions.clinic === 'string') {
          chart.adoptClinicVersion(versions.clinic);
        }
      } catch (e) {
        // The opening window may have navigated away.
      }
    }

    /**
     * Whether the chart that opened this editor shows the provider's saved layout, not a change for
     * it alone (its ChartSpace.chartShowsSaved). A chart that closed or cannot say counts as not:
     * what this page shows may then be all that is left of the change.
     */
    function chartShowsSaved() {
      try {
        var chart = root.opener && !root.opener.closed && root.opener.ChartSpace;
        return !!(chart && chart === originalChart && typeof chart.chartShowsSaved === 'function' && chart.chartShowsSaved());
      } catch (e) {
        return false;
      }
    }

    /**
     * Where a changed layout goes: saved as the provider's own, or, opened from a chart, checked by
     * the server (nothing stored) and shown on that chart only.
     *
     * @param {object} layout the layout
     * @param {number} sent   the revision it was made at: the chart is only told while that is the latest
     * @return {Promise<object>} the server's answer, whose layout the page then shows
     */
    function store(layout, sent) {
      if (!forChart) {
        return saveOwn(JSON.stringify(layout)).then(function (answer) {
          adopt(answer, 'provider', false);
          return answer;
        });
      }
      return post('layoutCheck', { layout: JSON.stringify(layout) }).then(function (answer) {
        if (sent === revision) {
          tellChart(answer.layout, false, answer.widgetKeys);
        }
        return answer;
      });
    }

    /**
     * Starts an action that replaces the layout: what is waiting to be saved, an earlier failed save
     * and older answers all give way to it (the action reports its own outcome).
     */
    function supersede() {
      root.clearTimeout(saveTimer);
      dirty = false;
      pending = false;
      saveFailed = false;
      conflicted = false;
      draftConflicted = false;
      writeFailed.clinic = false;
      revision++;
    }

    /**
     * A save refused because another window saved first: nothing waiting here is sent (it would
     * replace that window's layout after all; queue() cancels what was already queued), and the
     * page shows the layout now stored, whose versions it then stands on.
     *
     * @param {object} answer the refusal's answer: the layout now stored, whose it is and its version
     */
    function changedElsewhere(answer) {
      supersede();
      conflicted = true;
      setSaved(answer);
      adopt(answer, null, true);
      showSource(answer.source, answer.customised);
      if (forChart) {
        tellChart(answer.layout, true);
      }
      showHere(answer.layout, 'changedElsewhere');
      say(t.changedElsewhere);
    }

    /** Resolves once no write is queued or in flight (a save that sends itself again included). */
    function idle() {
      return queued === 0 && !saving ? Promise.resolve() : inflight.then(idle);
    }

    function save() {
      if (saving) {
        pending = true;
        return;
      }
      saving = true;
      pending = false;
      dirty = false;
      var sent = revision;
      say(t.saving);
      queue(function () {
        // The layout as it is when the save is sent: a change made while waiting goes with it.
        return store(page.layout(), sent);
      }, null, forChart ? null : 'provider').then(function (answer) {
        saving = false;
        saveFailed = false;
        if (pending) {
          save();
          return;
        }
        if (sent !== revision) {
          return; // a later change, or an action that replaced the layout, has the last word
        }
        if (!forChart) {
          showSource(answer.source, answer.customised);
        }
        // The server's copy wins: it may have dropped something this page could not check. A header
        // item moved with the arrow keys keeps the focus through the redraw (its grip is rebuilt).
        var moved = headerPlace(doc.activeElement);
        page.relayout(answer.layout);
        if (moved && !headerBar.contains(doc.activeElement)) {
          focusHeaderItem(answer.layout, moved.id, moved.row);
        }
        say(forChart ? t.forChartOnly : t.saved);
      }).catch(function (error) {
        saving = false;
        if (error && error.conflict) {
          // Unless an action that replaces the layout (Reset, a preset, the layout text, an added
          // widget or header detail) has started since: it was queued behind this save, so it is
          // refused with this answer too and reports it itself. Showing it here as well would leave
          // that action's answer, if it had one, drawn under a conflict it never had.
          if (sent === revision || dirty || pending) {
            changedElsewhere(error.conflict);
          }
          return;
        }
        // Only the latest layout is sent again. One an action has replaced since (Reset, a preset,
        // Discard) stays given up, or Done would save it over that action; a later change sends
        // itself (dirty or pending).
        saveFailed = sent === revision;
        if (pending) {
          save();
          return;
        }
        if (sent === revision) {
          say(t.saveFailed);
        }
      });
    }

    /** Shows a changed layout at once and saves it shortly after (a burst of changes saves once). */
    function change(next) {
      if (!next) {
        return;
      }
      revision++;
      dirty = true;
      conflicted = false;
      draftConflicted = false;
      writeFailed.clinic = false;
      page.relayout(next);
      root.clearTimeout(saveTimer);
      saveTimer = root.setTimeout(save, SAVE_DELAY_MS);
    }

    /**
     * Sends a change still waiting for its timer and waits for every save, before the page is left
     * (Done, another sample patient). Rejects when the last save failed: the editor then stays, so
     * the provider can try again rather than lose the change.
     */
    function flush() {
      if ((dirty || saveFailed) && !(forChart && (writeFailed.clinic || clinicConflicted))) {
        // A failed save is sent again: leaving is when it is wanted.
        root.clearTimeout(saveTimer);
        save();
      }
      return idle().then(function () {
        if (conflicted) {
          // Once: the page now shows the other window's layout, and leaving again keeps it.
          conflicted = false;
          var refused = new Error('layout changed in another window');
          refused.conflict = draftConflicted ? 'draft' : 'provider';
          draftConflicted = false;
          throw refused;
        }
        if (clinicConflicted) {
          // Once, as above: the clinic default this administrator asked for was not saved.
          clinicConflicted = false;
          var clinicRefused = new Error('clinic layout changed in another window');
          clinicRefused.conflict = clinicConflictedReset ? 'clinicReset' : 'clinic';
          throw clinicRefused;
        }
        if (dirty || saveFailed || failedReplacement === revision || writeFailed.provider || writeFailed.clinic) {
          throw new Error('layout not saved');
        }
      });
    }

    // From a chart, "Reset my layout" would change the saved layout behind the chart's back: the
    // chart editor offers Save and Discard instead, and Preferences keeps Reset.
    if (resetButton && forChart) {
      resetButton.remove();
      resetButton = null;
    }
    var keepButton = doc.getElementById('cs-layout-keep');
    var discardButton = doc.getElementById('cs-layout-discard');
    [keepButton, discardButton].forEach(function (button) {
      if (button) {
        button.hidden = !forChart;
      }
    });
    // The layout the provider has saved, which Discard goes back to, and the answer it came with
    // (its versions): at first the template's own, freshly loaded.
    var savedLayout = options.layout || {};
    var savedAnswer = null;
    // Settles once every Save from a chart has been answered and its answer handled, a refusal's
    // included: Discard waits for this, not only for the request, since a refusal's handler is what
    // makes the layout now stored the one Discard goes back to.
    var keptHandled = Promise.resolve();
    if (options.savedLayoutVersions && typeof options.savedLayoutVersions === 'object') {
      savedAnswer = { layout: savedLayout, source: options.layoutSource,
        version: options.savedLayoutVersions.provider, clinicVersion: options.savedLayoutVersions.clinic };
    }

    function setSaved(answer) {
      savedLayout = answer.layout;
      savedAnswer = answer;
    }

    /**
     * Shows a layout here; a reload when its widgets differ from this page's (they need boxes).
     *
     * @param {object} layout  the layout
     * @param {string} [notice] the i18n key of a message to show, after the reload too
     */
    function showHere(layout, notice) {
      if (JSON.stringify(layout.widgets || {}) !== JSON.stringify(page.layout().widgets || {})) {
        try {
          root.sessionStorage.setItem(REOPEN_KEY, '1');
          if (notice) {
            root.sessionStorage.setItem(NOTICE_KEY, notice);
          }
        } catch (e) {
          // The template editor opens editing anyway.
        }
        root.location.reload();
        return;
      }
      page.relayout(layout);
    }

    if (forChart && keepButton) {
      keepButton.addEventListener('click', function () {
        // Saves what the page shows, the change still waiting included; a check in flight is not
        // passed to the chart after it.
        supersede();
        var mine = revision;
        say(t.saving);
        var kept = JSON.stringify(page.layout());
        keeping++;
        var handled = queue(function () {
          return saveOwn(kept);
        }, 'provider', 'provider').then(function (answer) {
          setSaved(answer);
          adopt(answer, 'provider', false);
          showSource(answer.source, answer.customised);
          if (mine !== revision) {
            return; // changed since: that change's own check tells the chart
          }
          tellChart(answer.layout, true);
          page.relayout(answer.layout);
          say(t.keptSaved);
        }).catch(function (error) {
          if (error && error.conflict) {
            // Another window saved first: the chart and this page go back to that layout.
            writeFailed.provider = false;
            if (mine === revision) {
              changedElsewhere(error.conflict);
            } else {
              // Changed here since. The newer draft stays on the page and on the chart, still based
              // on the version it was made from (that version is not taken), so Save sends it with
              // that version and is refused again rather than replace the other window's layout
              // unseen; Discard goes back to the layout now stored. Said now, and once more on Done.
              // Not the stored layout on show: say that this draft is unsaved, and how to see that one.
              setSaved(error.conflict);
              conflicted = true;
              draftConflicted = true;
              say(t.changedElsewhereDraft);
            }
            return;
          }
          if (mine === revision) {
            say(t.saveFailed);
          }
        }).finally(function () {
          keeping--;
        });
        var before = keptHandled;
        keptHandled = before.then(function () {
          return handled;
        }).catch(function () {
          // A handler that failed has nothing more to change; Discard still goes on.
        });
      });
    }
    if (forChart && discardButton) {
      discardButton.addEventListener('click', function () {
        supersede();
        var mine = revision;
        function restore() {
          if (mine === revision) {
            writeFailed.provider = false;
            writeFailed.clinic = false;
            clinicConflicted = false;
            clinicConflictedReset = false;
            if (savedAnswer) {
              // Back on the saved layout: its versions are the basis of the next writes again.
              adopt(savedAnswer, null, true);
            }
            tellChart(savedLayout, true);
            // A Save refused while Discard waited: what is restored is the other window's layout.
            draftConflicted = false;
            say(conflicted ? t.changedElsewhere : t.discarded);
            showHere(savedLayout, conflicted ? 'changedElsewhere' : undefined);
          }
        }
        // Discard cancels the preview, but cannot undo a provider write already sent. It waits for
        // that write and for its answer's handler, a refusal's too (setSaved), so what it restores
        // is the layout now stored. Neither wait rejects (the queue settles inflight either way, and
        // keptHandled catches), so restore runs once both are done, and nothing waits on the result.
        if (keeping) {
          void inflight.then(function () {
            return keptHandled;
          }).then(restore);
        } else {
          restore();
        }
      });
    }

    if (resetButton) {
      resetButton.addEventListener('click', function () {
        supersede();
        var mine = revision;
        say(t.saving);
        queue(function () {
          return post('layoutReset', versioned({}, versions.provider));
        }, 'replacement', 'provider').then(function (answer) {
          adopt(answer, 'provider', mine === revision);
          if (mine !== revision) {
            return;
          }
          showSource(answer.source, answer.customised);
          say(t.resetDone);
          // The layout reset to may bring widgets this page has no box for: showHere reloads then.
          showHere(answer.layout);
        }).catch(function (error) {
          if (mine !== revision) {
            return;
          }
          if (error && error.conflict) {
            changedElsewhere(error.conflict);
            return;
          }
          say(t.saveFailed);
        });
      });
    }

    var resetClinicButton = doc.getElementById('cs-layout-reset-clinic');
    if (resetClinicButton) {
      // The endpoint checks _admin w again; the button is only rendered for administrators.
      resetClinicButton.hidden = !options.canSaveClinic;
      resetClinicButton.addEventListener('click', function () {
        if (!root.confirm(t.confirmResetClinic || '')) {
          return;
        }
        // Only the clinic's layout is reset, so the provider's own edits are not superseded as
        // Reset, a preset or the layout text supersede them. A change still waiting for its timer
        // is sent now, ahead of the reset, so the reset's answer already holds it.
        if (dirty) {
          root.clearTimeout(saveTimer);
          save();
        }
        var mine = revision;
        say(t.saving);
        keeping++;
        queue(function () {
          return post('layoutClinicReset', versioned({}, clinicBasis(true))).then(function (answer) {
            // Reset as asked: an earlier clinic refusal is resolved, so Done need not stop for it.
            clinicConflicted = false;
            adopt(answer, 'clinic', false);
            if (forChart) {
              // The provider's saved layout, which Discard goes back to: the clinic's new one when
              // they have none of their own. Checks never change it, so this answer is the latest.
              setSaved(answer);
              showSource(answer.source, answer.customised);
              tellChartClinicVersion();
            }
            return answer;
          });
        }, 'clinic', 'clinic').then(function (answer) {
          if (mine !== revision) {
            return;
          }
          say(t.clinicResetDone);
          // A provider save still to be answered, sent again or retried by Done has the last word
          // on the provider's layout. Drawing this older answer would replace the change on the
          // page, and the next save, which sends what the page shows, would store the older layout.
          if (saving || dirty || saveFailed) {
            return;
          }
          if (!forChart) {
            showSource(answer.source, answer.customised);
          } else if (chartShowsSaved()) {
            adopt(answer, null, true);
            tellChart(answer.layout, true);
          } else {
            // The chart shows a change for it alone, and this page shows the same: Save still
            // stores that change, and Discard goes back to the saved layout above.
            return;
          }
          // What this administrator now sees: unchanged when they have their own layout.
          adopt(answer, null, true);
          showHere(answer.layout);
        }).catch(function (error) {
          if (error && error.conflict) {
            clinicChangedElsewhere(error, true);
            return;
          }
          if (mine === revision) {
            say(t.saveFailed);
          }
        }).finally(function () {
          keeping--;
        });
      });
    }

    // Switching preset: the server stores the choice and drops the provider's own layout; the page
    // reloads (a preset can bring widgets this page has no card for) with the editor still on.
    var presetSelect = doc.getElementById('cs-layout-preset');
    if (presetSelect) {
      var chosenPreset = presetSelect.value;
      presetSelect.addEventListener('change', function () {
        var next = presetSelect.value;
        var name = presetSelect.options[presetSelect.selectedIndex].textContent;
        // Only a customised layout has anything to lose.
        if (editedMark && !editedMark.hidden && !root.confirm(fmt(t.confirmPreset, [name]))) {
          presetSelect.value = chosenPreset;
          return;
        }
        supersede();
        var mine = revision;
        presetSelect.disabled = true;
        say(t.saving);
        // From a chart, the preset is for that chart only until saved: checked, not switched to.
        // Sent after a save in flight, which would otherwise land on top of the preset.
        var asked = queue(function () {
          return forChart
            ? post('layoutCheck', { preset: next }).then(function (answer) {
              if (mine === revision) {
                tellChart(answer.layout, false, answer.widgetKeys);
              }
            })
            : post('layoutPreset', versioned({ preset: next }, versions.provider)).then(function (answer) {
              adopt(answer, 'provider', false);
            });
        }, 'replacement', forChart ? null : 'provider');
        asked.then(function () {
          if (mine !== revision) {
            // Save, Discard or another change came first: it has the last word, and the page stays.
            // Away from a chart the server did store the preset, so the list shows it.
            if (forChart) {
              presetSelect.value = chosenPreset;
            } else {
              chosenPreset = next;
            }
            presetSelect.disabled = false;
            return;
          }
          say(fmt(t.presetDone, [name]));
          try {
            root.sessionStorage.setItem(REOPEN_KEY, '1');
          } catch (e) {
            // Without storage the page simply opens with the editor off.
          }
          root.location.reload();
        }).catch(function (error) {
          presetSelect.value = chosenPreset;
          presetSelect.disabled = false;
          if (mine !== revision) {
            return;
          }
          if (error && error.conflict) {
            changedElsewhere(error.conflict);
            return;
          }
          say(t.saveFailed);
        });
      });
    }

    /**
     * A clinic save or reset refused because another administrator's window changed the clinic
     * default first (or cancelled because one queued before it was). This page keeps what it shows.
     * The refused write's own answer brings the clinic's version now stored, so a new "Save as clinic
     * default", confirmed again, replaces that layout knowingly; a write only cancelled takes nothing,
     * since it was never refused itself and its confirmation was given for the older clinic layout.
     * Done and another sample patient then stop once for the message. A refused reset asks the
     * administrator to review the clinic layout now stored and reset again, not to save one.
     *
     * @param {Error} error the refusal
     * @param {boolean} [reset] whether the refused write was a clinic reset
     */
    function clinicChangedElsewhere(error, reset) {
      writeFailed.clinic = false;
      if (!error.cancelled) {
        var answer = error.conflict;
        // Only a retry of the same clinic action takes this version; the layout shown is still
        // the one it was made from (see clinicConfirmed).
        if (answer && typeof answer.clinicVersion === 'string') {
          clinicConfirmed = { version: answer.clinicVersion, reset: !!reset };
        }
        if (reset && answer && (answer.source === 'CLINIC' || answer.source === 'BUILT_IN')) {
          if (forChart) {
            setSaved(answer);
          }
          // Safe to display the clinic layout now in place only when no personal override or
          // unsaved draft is on screen (a personal override's answer holds the provider's layout).
          if (!dirty && !saving && !saveFailed && (!forChart || chartShowsSaved())) {
            adopt(answer, null, true);
            showSource(answer.source, answer.customised);
            if (forChart) {
              tellChart(answer.layout, true);
            }
            showHere(answer.layout, 'clinicResetChangedElsewhere');
          }
        }
        clinicConflicted = true;
        clinicConflictedReset = !!reset;
        say(reset ? t.clinicResetChangedElsewhere : t.clinicChangedElsewhere);
      }
    }

    if (clinicButton) {
      clinicButton.hidden = !options.canSaveClinic;
      clinicButton.addEventListener('click', function () {
        if (!root.confirm(t.confirmClinic || '')) {
          return;
        }
        // Only a queued chart preview can be replaced by the clinic answer. Preferences
        // still owes a provider save, and an in-flight check finishes before this queued write.
        var deferredPreview = forChart && dirty;
        if (deferredPreview) {
          root.clearTimeout(saveTimer);
          dirty = false;
          pending = false;
        }
        var mine = revision;
        say(t.saving);
        var snapshot = JSON.stringify(page.layout());
        keeping++;
        queue(function () {
          return post('layoutClinicSave', versioned({ layout: snapshot }, clinicBasis(false))).then(function (answer) {
            // Saved as asked: an earlier clinic refusal is resolved, so Done need not stop for it.
            clinicConflicted = false;
            adopt(answer, 'clinic', false);
            setSaved(answer);
            showSource(answer.source, answer.customised);
            if (forChart) {
              tellChartClinicVersion();
            }
            return answer;
          });
        }, 'clinic', 'clinic').then(function (answer) {
          if (mine !== revision) {
            return;
          }
          if (forChart && answer.source === 'CLINIC') {
            saveFailed = false; // Done must not retry an older preview over the saved layout.
            adopt(answer, 'clinic', true);
            tellChart(answer.layout, true);
          } else if (deferredPreview) {
            save();
          }
          say(t.clinicSaved);
        }).catch(function (error) {
          // The clinic save did not replace the chart's preview: keep the deferred preview dirty
          // so leaving after acknowledging the failure still sends it to the chart.
          if (deferredPreview && mine === revision) {
            dirty = true;
          }
          if (error && error.conflict) {
            clinicChangedElsewhere(error);
            return;
          }
          if (mine === revision) {
            say(t.saveFailed);
          }
        }).finally(function () {
          keeping--;
        });
      });
    }

    showSource(options.layoutSource, options.layoutCustomised);

    // ---- Title bar controls ---------------------------------------------------------------

    Object.keys(page.cards).forEach(function (id) {
      var head = page.cards[id].querySelector('.cs-block-head');
      var gear = el('button', 'cs-gear', '⚙');
      gear.setAttribute('type', 'button');
      gear.setAttribute('aria-label', fmt(t.settings, [titles[id] || '']));
      gear.setAttribute('title', fmt(t.settings, [titles[id] || '']));
      gear.addEventListener('click', function () {
        openSettings(id, gear);
      });
      head.insertBefore(gear, head.querySelector('.cs-block-count'));
    });

    // ---- Drag and drop --------------------------------------------------------------------

    var dragId = null;
    // How far above a side column a drop still counts as that column's top: the gap below the
    // patient bar, and a little of the bar's edge.
    var SIDE_REACH_PX = 24;
    var body = doc.body;

    function sourceOf(target) {
      var node = target.closest && target.closest('.cs-block-head, .cs-chip');
      if (!node) {
        return null;
      }
      var holder = node.closest('[data-block]');
      return holder ? holder.getAttribute('data-block') : null;
    }

    function clearMarks() {
      Array.prototype.forEach.call(doc.querySelectorAll('.cs-drop-before, .cs-drop-after, .cs-drop-zone'), function (n) {
        n.classList.remove('cs-drop-before', 'cs-drop-after', 'cs-drop-zone');
      });
    }

    /** Where a drop lands: "More boxes", or before or after a card in a region, or a region's end. */
    function targetOf(event) {
      var target = event.target;
      if (!target.closest) {
        return null;
      }
      if (target.closest('#cs-drawer')) {
        return { drawer: page.drawer };
      }
      var host = target.closest('#cs-top, #cs-left, #cs-right');
      if (!host) {
        // The empty space under a side column's last box belongs to that column, and so does the
        // strip between the patient bar and the column's top, where a box is dropped to go first.
        var side = target.closest('.cs-side-left, .cs-side-right') || sideAbove(event);
        host = side ? side.querySelector('#cs-left, #cs-right') : null;
      }
      if (!host) {
        return null;
      }
      var region = host.id.replace('cs-', '');
      var card = target.closest('.cs-block');
      if (card && host.contains(card) && card.getAttribute('data-block') !== dragId) {
        var rect = card.getBoundingClientRect();
        return { region: region, host: host, card: card, after: event.clientY > rect.top + rect.height / 2 };
      }
      // Not over a box (a box's very edge, the gap between two boxes, above the first): in a side
      // column, the box goes before the first box whose middle is below the pointer, so aiming at
      // the top puts it first; the end only below the last box. Above the notes, the boxes sit side
      // by side: only above the first one is first.
      var cards = shownCards(host);
      for (var i = 0; i < cards.length; i++) {
        var r = cards[i].getBoundingClientRect();
        if (region === 'top' ? (i === 0 && event.clientY < r.top) : event.clientY < r.top + r.height / 2) {
          return { region: region, host: host, card: cards[i], after: false };
        }
      }
      return { region: region, host: host };
    }

    /** The boxes shown in a region, in order, other than the one being dragged. */
    function shownCards(host) {
      return Array.prototype.filter.call(host.querySelectorAll('.cs-block'), function (card) {
        return card.offsetParent && card.getAttribute('data-block') !== dragId;
      });
    }

    /** The side column whose top the pointer is just above, between it and the patient bar. */
    function sideAbove(event) {
      var sides = doc.querySelectorAll('.cs-side-left, .cs-side-right');
      for (var i = 0; i < sides.length; i++) {
        var r = sides[i].offsetParent ? sides[i].getBoundingClientRect() : null;
        if (r && event.clientX >= r.left && event.clientX <= r.right && event.clientY < r.top
            && event.clientY >= r.top - SIDE_REACH_PX) {
          return sides[i];
        }
      }
      return null;
    }

    /** The box a drop should go in front of: the card itself, the one after it, or the end. */
    function beforeId(layout, drop) {
      if (!drop.card) {
        return null;
      }
      var id = drop.card.getAttribute('data-block');
      if (!drop.after) {
        return id;
      }
      var list = (layout[drop.region] || []).filter(function (x) {
        return x !== dragId;
      });
      var next = list[list.indexOf(id) + 1];
      return next === undefined ? null : next;
    }

    // A box dragged out of the open "More boxes" panel: the first quick move can leave the panel
    // before the browser starts the drag; the panel would close and cancel it. So it stays open
    // while the button is held down in it.
    doc.addEventListener('mousedown', function (event) {
      if (event.button === 0 && page.drawer && event.target.closest && event.target.closest('#cs-drawer')) {
        page.drawer.classList.add('is-held');
      }
    });
    doc.addEventListener('mouseup', function () {
      if (page.drawer) {
        page.drawer.classList.remove('is-held');
      }
    });

    doc.addEventListener('dragstart', function (event) {
      dragId = editMode ? sourceOf(event.target) : null;
      if (!dragId) {
        return;
      }
      event.dataTransfer.effectAllowed = 'move';
      event.dataTransfer.setData('text/plain', titles[dragId] || dragId);
      // Only after the drag has started: hiding the dragged element (a box in the open "More
      // boxes" panel) during dragstart makes the browser cancel the drag. Then no box opens on
      // hover while dragging, since an opening box would cover the places to drop.
      root.setTimeout(function () {
        body.classList.remove('cs-hover-expand');
        body.classList.add('cs-dragging');
        if (page.drawer) {
          page.drawer.classList.remove('is-held');
        }
      }, 0);
    });

    doc.addEventListener('dragover', function (event) {
      if (!dragId) {
        return;
      }
      var drop = targetOf(event);
      if (!drop) {
        return;
      }
      event.preventDefault();
      clearMarks();
      if (drop.drawer) {
        drop.drawer.classList.add('cs-drop-zone');
      } else if (drop.card) {
        drop.card.classList.add(drop.after ? 'cs-drop-after' : 'cs-drop-before');
      } else {
        drop.host.classList.add('cs-drop-zone');
      }
    });

    doc.addEventListener('drop', function (event) {
      if (!dragId) {
        return;
      }
      var drop = targetOf(event);
      if (!drop) {
        return;
      }
      event.preventDefault();
      var id = dragId;
      var layout = page.layout();
      if (drop.drawer) {
        change(edit.setSetting(layout, id, 'mode', 'tuck'));
      } else {
        var next = edit.moveTo(layout, id, drop.region, beforeId(layout, drop), page.hasData(id));
        if (next) {
          change(next);
        } else {
          say(fmt(t.topFull, [edit.TOP_MAX]));
        }
      }
      endDrag();
    });

    function endDrag() {
      dragId = null;
      clearMarks();
      body.classList.remove('cs-dragging');
      if (options.expandOnHover !== false) {
        body.classList.add('cs-hover-expand');
      }
    }

    doc.addEventListener('dragend', endDrag);

    // ---- Box settings dialog --------------------------------------------------------------

    var dialog = el('dialog', 'cs-dialog');
    dialog.setAttribute('aria-labelledby', 'cs-dialog-title');
    body.appendChild(dialog);
    // The box whose settings the dialog shows (not edit mode, which is editMode below).
    var settingsId = null;
    var returnFocus = null;

    /** The rows a closed box shows by default (--cs-visible-rows in chartspace.css). */
    function visibleRowsSetting() {
      var n = Number.parseInt(root.getComputedStyle(body).getPropertyValue('--cs-visible-rows'), 10);
      return n >= edit.MIN_ROWS && n <= edit.MAX_ROWS ? n : 6;
    }

    function field(labelText, control, help) {
      var row = el('div', 'cs-field');
      var label = el('label', '', labelText);
      label.setAttribute('for', control.id);
      row.appendChild(label);
      var holder = el('div', 'cs-field-control');
      holder.appendChild(control);
      if (help) {
        holder.appendChild(el('div', 'cs-field-help', help));
      }
      row.appendChild(holder);
      return row;
    }

    function select(id, choices, value) {
      var node = el('select', 'form-select form-select-sm');
      node.id = id;
      choices.forEach(function (choice) {
        var option = el('option', '', choice[1]);
        option.value = choice[0];
        node.appendChild(option);
      });
      node.value = value;
      return node;
    }

    /**
     * Where a box can go: above the notes or a side column that is switched on. A switched-off
     * column is listed only when it is where the box is now (keep), marked as off.
     */
    function columnChoices(keep) {
      var closed = root.ChartSpace.layout.closedOf(page.layout().sizes);
      return [['top', t.columnTop], ['left', t.columnLeft], ['right', t.columnRight]].filter(function (c) {
        return !closed[c[0]] || c[0] === keep;
      }).map(function (c) {
        return closed[c[0]] ? [c[0], fmt(t.columnOff, [c[1]])] : c;
      });
    }

    function build() {
      var id = settingsId;
      var layout = page.layout();
      var settings = edit.settingsOf(layout, id);
      var region = edit.regionOf(layout, id);
      while (dialog.firstChild) {
        dialog.removeChild(dialog.firstChild);
      }
      dialog.appendChild(el('h2', 'cs-dialog-title', fmt(t.dialogTitle, [titles[id] || ''])));
      dialog.lastChild.id = 'cs-dialog-title';

      var column = select('cs-d-column', columnChoices(region), region);
      column.addEventListener('change', function () {
        var next = edit.moveTo(page.layout(), id, column.value, null, page.hasData(id));
        if (next) {
          change(next);
        } else {
          say(fmt(t.topFull, [edit.TOP_MAX]));
        }
        build();
      });
      dialog.appendChild(field(t.column, column));

      var list = layout[region] || [];
      var position = el('div', 'cs-position');
      position.id = 'cs-d-position';
      [['moveUp', -1, '↑'], ['moveDown', 1, '↓']].forEach(function (m) {
        var button = el('button', 'btn btn-sm btn-outline-secondary', m[2] + ' ' + (t[m[0]] || ''));
        button.setAttribute('type', 'button');
        var to = list.indexOf(id) + m[1];
        button.disabled = to < 0 || to >= list.length;
        button.addEventListener('click', function () {
          change(edit.moveBy(page.layout(), id, m[1]));
          build();
          // Keep the keyboard on the same button after the dialog is rebuilt.
          var again = dialog.querySelector('[data-move="' + m[0] + '"]');
          if (again && !again.disabled) {
            again.focus();
          }
        });
        button.setAttribute('data-move', m[0]);
        position.appendChild(button);
      });
      position.appendChild(el('span', 'cs-field-help', fmt(t.positionOf, [list.indexOf(id) + 1, list.length])));
      var positionRow = field(t.position, position);
      positionRow.querySelector('label').removeAttribute('for');
      dialog.appendChild(positionRow);

      var mode = select('cs-d-mode', [['auto', t.modeAuto], ['always', t.modeAlways], ['tuck', t.modeTuck], ['off', t.modeOff]],
        settings.mode);
      mode.addEventListener('change', function () {
        change(edit.setSetting(page.layout(), id, 'mode', mode.value));
      });
      dialog.appendChild(field(t.shows, mode));

      var rows = el('input', 'form-control form-control-sm');
      rows.id = 'cs-d-rows';
      rows.type = 'number';
      rows.min = String(edit.MIN_ROWS);
      rows.max = String(edit.MAX_ROWS);
      var noLimit = root.ChartSpace.layout.rowLimit(id, settings.rows) === Infinity;
      rows.value = settings.rows ? String(settings.rows) : '';
      rows.disabled = noLimit;
      rows.addEventListener('change', function () {
        change(edit.setSetting(page.layout(), id, 'rows', rows.value === '' ? null : Number(rows.value)));
      });
      dialog.appendChild(field(t.rows, rows, t.rowsHelp));

      // No limit: the box shows every row (rows 0). Allergies has no limit until its rows are set.
      var all = el('input', 'form-check-input');
      all.id = 'cs-d-nolimit';
      all.type = 'checkbox';
      all.checked = noLimit;
      all.addEventListener('change', function () {
        var value = null;
        if (all.checked) {
          value = edit.ROWS_NO_LIMIT;
        } else if (rows.value !== '') {
          value = Number(rows.value);
        } else if (root.ChartSpace.layout.rowLimit(id, null) === Infinity) {
          // A box with no limit by default needs a number to have one: the page's closed-box rows.
          value = visibleRowsSetting();
          rows.value = String(value);
        }
        rows.disabled = all.checked;
        change(edit.setSetting(page.layout(), id, 'rows', value));
      });
      dialog.appendChild(field(t.noLimit, all, t.noLimitHelp));

      var colour = el('input', 'form-control form-control-color');
      colour.id = 'cs-d-colour';
      colour.type = 'color';
      var current = page.cards[id].querySelector('.cs-block-head');
      colour.value = settings.color || rgbToHex(root.getComputedStyle(current).backgroundColor) || '#5a5a5a';
      colour.addEventListener('input', function () {
        change(edit.setSetting(page.layout(), id, 'color', colour.value));
      });
      var colourBox = el('div', 'cs-colour');
      colourBox.appendChild(colour);
      var colourReset = el('button', 'btn btn-sm btn-outline-secondary', t.colourDefault || '');
      colourReset.setAttribute('type', 'button');
      colourReset.addEventListener('click', function () {
        change(edit.setSetting(page.layout(), id, 'color', null));
        build();
      });
      colourBox.appendChild(colourReset);
      dialog.appendChild(field(t.colour, colourBox));

      var bold = el('input', 'form-check-input');
      bold.id = 'cs-d-bold';
      bold.type = 'checkbox';
      bold.checked = settings.bold;
      bold.addEventListener('change', function () {
        change(edit.setSetting(page.layout(), id, 'bold', bold.checked));
      });
      dialog.appendChild(field(t.bold, bold));

      var text = select('cs-d-text', [['sm', t.textSm], ['md', t.textMd], ['lg', t.textLg], ['xl', t.textXl]],
        settings.text || 'md');
      text.addEventListener('change', function () {
        change(edit.setSetting(page.layout(), id, 'text', text.value === 'md' ? null : text.value));
      });
      dialog.appendChild(field(t.textSize, text));

      var actions = el('div', 'cs-dialog-actions');
      var reset = el('button', 'btn btn-sm btn-outline-secondary', t.resetBox || '');
      reset.setAttribute('type', 'button');
      reset.addEventListener('click', function () {
        change(edit.resetBox(page.layout(), id));
        build();
      });
      actions.appendChild(reset);
      if (edit.isWidget(layout, id)) {
        var remove = el('button', 'btn btn-sm btn-outline-danger', t.removeWidget || '');
        remove.setAttribute('type', 'button');
        remove.addEventListener('click', function () {
          returnFocus = null;
          change(edit.removeWidget(page.layout(), id));
          dialog.close();
          say(t.widgetRemoved);
        });
        actions.appendChild(remove);
      }
      var close = el('button', 'btn btn-sm btn-primary', t.close || '');
      close.setAttribute('type', 'button');
      close.addEventListener('click', function () {
        dialog.close();
      });
      actions.appendChild(close);
      dialog.appendChild(actions);
    }

    function rgbToHex(rgb) {
      var m = /^rgba?\((\d+),\s*(\d+),\s*(\d+)/.exec(rgb || '');
      if (!m) {
        return '';
      }
      return '#' + [m[1], m[2], m[3]].map(function (n) {
        return ('0' + Number(n).toString(16)).slice(-2);
      }).join('');
    }

    function openSettings(id, opener) {
      settingsId = id;
      returnFocus = opener;
      build();
      dialog.showModal();
    }

    dialog.addEventListener('close', function () {
      settingsId = null;
      if (returnFocus && returnFocus.isConnected) {
        returnFocus.focus();
      }
    });

    // ---- Add a widget -------------------------------------------------------------------

    var registry = root.ChartSpace.widgets;
    var addButton = doc.getElementById('cs-layout-add-widget');
    var adder = el('dialog', 'cs-dialog cs-adder');
    adder.setAttribute('aria-labelledby', 'cs-adder-title');
    body.appendChild(adder);
    var optionCache = {};

    var optionAddresses = {
      measurements: '/encounter/chartspace/widgetOptionsMeasurements',
      eforms: '/encounter/chartspace/widgetOptionsEforms'
    };

    /** The choices for one list, fetched once per page. */
    function choicesFor(list) {
      if (!optionCache[list]) {
        optionCache[list] = root.fetch(options.contextPath + optionAddresses[list], {
          credentials: 'same-origin'
        }).then(function (response) {
          var type = response.headers.get('Content-Type') || '';
          if (!response.ok || type.indexOf('application/json') !== 0) {
            throw new Error('widget options failed');
          }
          return response.json();
        }).then(function (items) {
          // Only plain values and labels are kept; labels are written with textContent.
          return (Array.isArray(items) ? items : []).filter(function (item) {
            return item && (typeof item.value === 'string' || typeof item.value === 'number') && typeof item.label === 'string';
          });
        }).catch(function (error) {
          delete optionCache[list];
          throw error;
        });
      }
      return optionCache[list];
    }

    function openAdder() {
      while (adder.firstChild) {
        adder.removeChild(adder.firstChild);
      }
      var form = el('form', 'cs-adder-form');
      form.setAttribute('method', 'dialog');
      var heading = el('h2', 'cs-dialog-title', t.addWidget || '');
      heading.id = 'cs-adder-title';
      form.appendChild(heading);

      var typeChoices = registry ? registry.choices(options, page.layout().widgets) : [];
      if (!typeChoices.length) {
        say(t.widgetOptionsFailed);
        return;
      }
      var type = select('cs-w-type', typeChoices, typeChoices[0][0]);
      form.appendChild(field(t.widgetType, type));
      var columns = columnChoices(null);
      var column = select('cs-w-column', columns, columns.some(function (c) {
        return c[0] === 'right';
      }) ? 'right' : columns[columns.length - 1][0]);
      form.appendChild(field(t.column, column));
      var title = el('input', 'form-control form-control-sm');
      title.id = 'cs-w-title';
      title.type = 'text';
      title.maxLength = 40;
      var titleTouched = false;
      title.addEventListener('input', function () {
        titleTouched = true;
      });
      form.appendChild(field(t.widgetTitle, title));

      var search = el('input', 'form-control form-control-sm');
      search.id = 'cs-w-search';
      search.type = 'search';
      search.setAttribute('autocomplete', 'off');
      var searchField = field(t.widgetSearch, search);
      form.appendChild(searchField);
      var choices = el('fieldset', 'cs-choices');
      choices.id = 'cs-w-choices';
      var legend = el('legend', 'visually-hidden', t.widgetChoices || '');
      choices.appendChild(legend);
      var list = el('div', 'cs-choice-list');
      choices.appendChild(list);
      form.appendChild(choices);
      var message = el('p', 'cs-field-help', '');
      message.setAttribute('role', 'status');
      form.appendChild(message);

      var actions = el('div', 'cs-dialog-actions');
      var cancel = el('button', 'btn btn-sm btn-outline-secondary', t.cancel || '');
      cancel.setAttribute('type', 'button');
      cancel.addEventListener('click', function () {
        adder.close();
      });
      actions.appendChild(cancel);
      var submit = el('button', 'btn btn-sm btn-primary', t.widgetAdd || '');
      submit.setAttribute('type', 'submit');
      actions.appendChild(submit);
      form.appendChild(actions);
      adder.appendChild(form);

      function chosen() {
        return Array.prototype.filter.call(list.querySelectorAll('input'), function (input) {
          return input.checked;
        });
      }

      /** Fills the title from what is chosen, until the provider types one of their own. */
      function suggestTitle() {
        if (titleTouched) {
          return;
        }
        var picked = chosen();
        var spec = registry.get(type.value);
        if (spec.list && !spec.many) {
          title.value = picked.length ? picked[0].getAttribute('data-label') : '';
        } else {
          title.value = options.widgetCatalogue[type.value].label;
        }
      }

      function filter() {
        var query = search.value.trim().toLowerCase();
        var shown = 0;
        Array.prototype.forEach.call(list.children, function (row) {
          var match = !query || row.getAttribute('data-search').indexOf(query) !== -1;
          row.hidden = !match;
          shown += match ? 1 : 0;
        });
        message.textContent = shown || !list.children.length ? '' : (t.widgetNone || '');
      }

      // Each fill() of the choices: an answer for a type chosen earlier (a slow eForm list after a
      // switch to Findings) is dropped rather than added to the current type's list.
      var filling = 0;

      function fill() {
        var spec = registry.get(type.value);
        var current = ++filling;
        while (list.firstChild) {
          list.removeChild(list.firstChild);
        }
        searchField.hidden = !spec.list;
        choices.hidden = !spec.list;
        if (!spec.list) {
          message.textContent = '';
          suggestTitle();
          return;
        }
        message.textContent = t.widgetLoading || '';
        choicesFor(spec.list).then(function (items) {
          if (current !== filling) {
            return;
          }
          message.textContent = '';
          items.forEach(function (item, index) {
            var row = el('div', 'form-check');
            var input = el('input', 'form-check-input');
            input.type = spec.many ? 'checkbox' : 'radio';
            input.name = 'cs-w-choice';
            input.id = 'cs-w-choice-' + index;
            input.value = String(item.value);
            input.setAttribute('data-label', item.label);
            input.addEventListener('change', suggestTitle);
            var label = el('label', 'form-check-label', item.label + (spec.list === 'measurements' ? ' (' + item.value + ')' : ''));
            label.setAttribute('for', input.id);
            row.setAttribute('data-search', (item.label + ' ' + item.value).toLowerCase());
            row.appendChild(input);
            row.appendChild(label);
            list.appendChild(row);
          });
          filter();
          suggestTitle();
        }).catch(function () {
          if (current === filling) {
            message.textContent = t.widgetOptionsFailed || '';
          }
        });
      }

      type.addEventListener('change', function () {
        fill();
      });
      search.addEventListener('input', filter);
      form.addEventListener('submit', function (event) {
        event.preventDefault();
        var picked = chosen();
        var spec = registry.get(type.value);
        if (!spec || (spec.list && !picked.length)) {
          message.textContent = t.widgetPickOne || '';
          return;
        }
        var added = edit.addWidget(page.layout(), {
          type: type.value,
          title: title.value.trim() || (picked.length ? picked[0].getAttribute('data-label')
            : options.widgetCatalogue[type.value].label),
          settings: spec.settings ? spec.settings(picked) : {}
        }, column.value);
        if (!added) {
          message.textContent = fmt(t.topFull, [edit.TOP_MAX]);
          return;
        }
        submit.disabled = true;
        supersede();
        var mine = revision;
        message.textContent = t.saving || '';
        // A new widget needs its own card and data, so the page reloads once it is saved, after any
        // save in flight (the server would otherwise be left with that older layout).
        queue(function () {
          return store(added.layout, mine);
        }, 'replacement', forChart ? null : 'provider').then(function () {
          if (mine !== revision) {
            // The dialog was closed and the layout changed, saved or discarded while this was
            // sent: that has the last word, and a reload now could cut off its save.
            submit.disabled = false;
            message.textContent = '';
            return;
          }
          try {
            root.sessionStorage.setItem(REOPEN_KEY, '1');
          } catch (e) {
            // Without storage the page simply opens with the editor off.
          }
          root.location.reload();
        }).catch(function (error) {
          submit.disabled = false;
          if (error && error.conflict) {
            // Another window saved first: the page shows that layout, without this widget.
            if (mine === revision) {
              changedElsewhere(error.conflict);
              message.textContent = t.changedElsewhere || '';
            }
            return;
          }
          message.textContent = mine === revision ? (t.saveFailed || '') : '';
        });
      });

      fill();
      adder.showModal();
      search.focus();
    }

    if (addButton) {
      addButton.addEventListener('click', openAdder);
      adder.addEventListener('close', function () {
        addButton.focus();
      });
    }

    // ---- Page sizes -------------------------------------------------------------------------

    // The column widths and the area above the notes (the layout's sizes, chartspace-layout.js
    // SIZES): dragged by the handles on the columns' inner edges and under the boxes above the
    // notes, moved by the arrow keys on a focused handle, or typed in the "Page sizes" dialog. A
    // drag shows at once and saves once, when it ends.
    var layoutApi = root.ChartSpace.layout;
    var SIZES = layoutApi.SIZES;
    var layoutEl = page.layoutEl;
    var leftSide = layoutEl ? layoutEl.querySelector('.cs-side-left') : null;
    var rightSide = layoutEl ? layoutEl.querySelector('.cs-side-right') : null;

    function sizes() {
      return layoutApi.sizesOf(page.layout().sizes);
    }

    /** The grid's own width (inside its padding), which the columns' percentages are of. */
    function gridBox() {
      var r = layoutEl.getBoundingClientRect();
      var style = root.getComputedStyle(layoutEl);
      var padLeft = Number.parseFloat(style.paddingLeft) || 0;
      var padRight = Number.parseFloat(style.paddingRight) || 0;
      return { left: r.left + padLeft, right: r.right - padRight, width: Math.max(1, r.width - padLeft - padRight) };
    }

    /** One row of text in px (--cs-row-h), what the height above the notes is counted in. */
    function rowPx() {
      var value = String(root.getComputedStyle(body).getPropertyValue('--cs-row-h') || '').trim();
      var n = Number.parseFloat(value);
      if (/rem$/.test(value)) {
        n *= Number.parseFloat(root.getComputedStyle(doc.documentElement).fontSize) || 16;
      }
      return n > 0 ? n : 18;
    }

    /** The size now, set or the preset's as drawn: a column's percent, or the rows above the notes. */
    function current(key) {
      var set = sizes()[key];
      if (set !== undefined) {
        return set;
      }
      if (key === 'topRows') {
        return Math.round(page.regions.top.getBoundingClientRect().height / rowPx());
      }
      if (key === 'topColumns') {
        return 2;
      }
      var side = key === 'left' ? leftSide : rightSide;
      return Math.round(side.getBoundingClientRect().width / gridBox().width * 100);
    }

    /** The largest a column may be now: its own maximum, less what the other column leaves the notes. */
    function maxOf(key) {
      if (key === 'left' || key === 'right') {
        var other = key === 'left' ? 'right' : 'left';
        var otherShown = (other === 'left' ? leftSide : rightSide).offsetParent ? current(other) : 0;
        return Math.max(SIZES[key].min, Math.min(SIZES[key].max, 100 - layoutApi.MIN_MAIN - otherShown));
      }
      if (key === 'topRows' && page.topRoom) {
        // No taller than leaves the notes their minimum on this window (chartspace.js topRoom).
        var room = page.topRoom();
        return room === Infinity ? SIZES.topRows.max
          : Math.max(SIZES.topRows.min, Math.min(SIZES.topRows.max, Math.floor(room / rowPx())));
      }
      return SIZES[key].max;
    }

    function clamp(key, value) {
      return Math.max(SIZES[key].min, Math.min(maxOf(key), Math.round(value)));
    }

    function valueText(key, value) {
      return fmt(key === 'topRows' ? t.rowsValue : t.percent, [value]);
    }

    function handle(key, className, label, orientation) {
      var node = el('div', 'cs-size-handle ' + className);
      node.setAttribute('role', 'separator');
      node.setAttribute('tabindex', '0');
      node.setAttribute('aria-orientation', orientation);
      node.setAttribute('aria-label', label || '');
      node.setAttribute('aria-valuemin', String(SIZES[key].min));
      node.setAttribute('title', (label || '') + '. ' + (t.handleHint || ''));
      node.setAttribute('data-size', key);
      return node;
    }

    var handles = {
      left: handle('left', 'cs-size-col', t.handleLeft, 'vertical'),
      right: handle('right', 'cs-size-col', t.handleRight, 'vertical'),
      topRows: handle('topRows', 'cs-size-top', t.handleTop, 'horizontal')
    };
    var sizeLabel = el('div', 'cs-size-label');
    sizeLabel.hidden = true;
    if (layoutEl) {
      layoutEl.appendChild(handles.left);
      layoutEl.appendChild(handles.right);
      layoutEl.appendChild(sizeLabel);
    }
    if (page.regions.top && page.regions.top.parentNode) {
      // Under the boxes above the notes, in the page's flow: it is there only while editing.
      page.regions.top.parentNode.insertBefore(handles.topRows, page.regions.top.nextSibling);
    }

    /** Puts the column handles on the columns' inner edges, in the gap; hides one whose column is not shown. */
    function placeHandles() {
      if (!layoutEl || !body.classList.contains('cs-editing')) {
        return;
      }
      var box = layoutEl.getBoundingClientRect();
      var gap = Number.parseFloat(root.getComputedStyle(layoutEl).columnGap) || 0;
      [['left', leftSide], ['right', rightSide]].forEach(function (pair) {
        var node = handles[pair[0]];
        var side = pair[1];
        node.hidden = !side || !side.offsetParent;
        if (node.hidden) {
          return;
        }
        var r = side.getBoundingClientRect();
        var edge = pair[0] === 'left' ? r.right + gap / 2 : r.left - gap / 2;
        node.style.left = (edge - box.left - node.offsetWidth / 2) + 'px';
      });
      Object.keys(handles).forEach(function (key) {
        var value = current(key);
        handles[key].setAttribute('aria-valuenow', String(value));
        handles[key].setAttribute('aria-valuemax', String(maxOf(key)));
        handles[key].setAttribute('aria-valuetext', valueText(key, value));
      });
    }

    function showLabel(key, value, event) {
      if (!layoutEl) {
        return;
      }
      var box = layoutEl.getBoundingClientRect();
      sizeLabel.textContent = valueText(key, value);
      sizeLabel.hidden = false;
      sizeLabel.style.left = (event.clientX - box.left + 12) + 'px';
      sizeLabel.style.top = (event.clientY - box.top + 12) + 'px';
    }

    /** The size the pointer asks for: a column's percent of the grid, or rows from the area's top. */
    function valueAt(key, event) {
      if (key === 'topRows') {
        return clamp(key, (event.clientY - page.regions.top.getBoundingClientRect().top) / rowPx());
      }
      var grid = gridBox();
      var px = key === 'left' ? event.clientX - grid.left : grid.right - event.clientX;
      return clamp(key, px / grid.width * 100);
    }

    Object.keys(handles).forEach(function (key) {
      var node = handles[key];
      node.addEventListener('pointerdown', function (event) {
        if (event.button !== 0) {
          return;
        }
        event.preventDefault();
        if (node.setPointerCapture) {
          node.setPointerCapture(event.pointerId);
        }
        var latest = null;
        body.classList.add('cs-resizing');
        body.style.cursor = key === 'topRows' ? 'row-resize' : 'col-resize';
        node.classList.add('is-dragging');
        function move(e) {
          var value = valueAt(key, e);
          showLabel(key, value, e);
          if (value !== latest) {
            latest = value;
            page.relayout(edit.setSize(page.layout(), key, value));
          }
        }
        function up() {
          node.removeEventListener('pointermove', move);
          node.removeEventListener('pointerup', up);
          node.removeEventListener('pointercancel', up);
          body.classList.remove('cs-resizing');
          body.style.cursor = '';
          node.classList.remove('is-dragging');
          sizeLabel.hidden = true;
          if (latest !== null) {
            change(page.layout());
          }
        }
        node.addEventListener('pointermove', move);
        node.addEventListener('pointerup', up);
        node.addEventListener('pointercancel', up);
      });
      // The keyboard: the arrows grow or shrink by one (five with Shift), Delete puts back the
      // preset's size. The left column grows to the right, the right one to the left.
      node.addEventListener('keydown', function (event) {
        var step = event.shiftKey ? 5 : 1;
        var grow = { left: 'ArrowRight', right: 'ArrowLeft', topRows: 'ArrowDown' }[key];
        var shrink = { left: 'ArrowLeft', right: 'ArrowRight', topRows: 'ArrowUp' }[key];
        var next;
        if (event.key === grow) {
          next = clamp(key, current(key) + step);
        } else if (event.key === shrink) {
          next = clamp(key, current(key) - step);
        } else if (event.key === 'Delete' || event.key === 'Backspace') {
          next = null;
        } else {
          return;
        }
        event.preventDefault();
        change(edit.setSize(page.layout(), key, next));
      });
    });

    if (page.onFit) {
      page.onFit(placeHandles);
    }

    // The "Page sizes" dialog: the same sizes as numbers. An empty field is the preset's size.
    var sizesButton = doc.getElementById('cs-layout-sizes');
    var sizer = el('dialog', 'cs-dialog cs-sizer');
    sizer.setAttribute('aria-labelledby', 'cs-sizer-title');
    body.appendChild(sizer);

    function openSizer() {
      while (sizer.firstChild) {
        sizer.removeChild(sizer.firstChild);
      }
      var heading = el('h2', 'cs-dialog-title', t.sizes || '');
      heading.id = 'cs-sizer-title';
      sizer.appendChild(heading);
      var inputs = {};
      var fields = [
        ['left', t.leftWidth, fmt(t.widthHelp, [SIZES.left.min, SIZES.left.max])],
        ['right', t.rightWidth, fmt(t.widthHelp, [SIZES.right.min, SIZES.right.max])],
        ['topRows', t.topRows, fmt(t.topRowsHelp, [SIZES.topRows.min, maxOf('topRows')])],
        ['topColumns', t.topColumns, fmt(t.topColumnsHelp, [SIZES.topColumns.max])]
      ];
      var switches = {};
      /** Shows what the layout holds now: the numbers, and each column on or off. */
      function show() {
        var closed = root.ChartSpace.layout.closedOf(page.layout().sizes);
        ['left', 'right'].forEach(function (side) {
          if (switches[side]) {
            switches[side].checked = !closed[side];
          }
        });
        var set = sizes();
        fields.forEach(function (f) {
          var input = inputs[f[0]];
          input.value = set[f[0]] === undefined ? '' : String(set[f[0]]);
          // The size drawn now, as a hint, when the preset's applies.
          // A column that is off has no width to set, nor one drawn now.
          input.disabled = !!closed[f[0]];
          input.placeholder = input.disabled ? '' : String(current(f[0]));
        });
      }
      fields.forEach(function (f) {
        var input = el('input', 'form-control form-control-sm');
        input.id = 'cs-sz-' + f[0];
        input.type = 'number';
        input.min = String(SIZES[f[0]].min);
        input.max = String(maxOf(f[0]));
        input.step = '1';
        input.addEventListener('change', function () {
          var value = input.value === '' ? null : Number(input.value);
          change(edit.setSize(page.layout(), f[0], value === null ? null : clamp(f[0], value)));
          // The server's rule may have narrowed the other column: show what the layout holds now.
          show();
        });
        inputs[f[0]] = input;
        sizer.appendChild(field(f[1], input, f[2]));
      });
      // Each side column on or off. A column switched off is never shown and takes no width; its
      // boxes wait in "More boxes", in their places, until it is switched on again.
      var columnsBox = el('fieldset', 'cs-choices');
      columnsBox.appendChild(el('legend', 'cs-field-help', t.columnsShown || ''));
      ['left', 'right'].forEach(function (side) {
        var holder = el('div', 'form-check form-check-inline');
        var box = el('input', 'form-check-input');
        box.type = 'checkbox';
        box.id = 'cs-sz-' + side + 'Column';
        box.addEventListener('change', function () {
          change(edit.setColumn(page.layout(), side, box.checked));
          show();
        });
        var label = el('label', 'form-check-label', side === 'left' ? t.columnLeft : t.columnRight);
        label.setAttribute('for', box.id);
        holder.appendChild(box);
        holder.appendChild(label);
        columnsBox.appendChild(holder);
        switches[side] = box;
      });
      columnsBox.appendChild(el('div', 'cs-field-help', t.columnsHelp || ''));
      sizer.insertBefore(columnsBox, heading.nextSibling);
      show();
      var actions = el('div', 'cs-dialog-actions');
      var reset = el('button', 'btn btn-sm btn-outline-secondary', t.resetSizes || '');
      reset.setAttribute('type', 'button');
      reset.addEventListener('click', function () {
        change(edit.resetSizes(page.layout()));
        show();
      });
      actions.appendChild(reset);
      var close = el('button', 'btn btn-sm btn-primary', t.close || '');
      close.setAttribute('type', 'button');
      close.addEventListener('click', function () {
        sizer.close();
      });
      actions.appendChild(close);
      sizer.appendChild(actions);
      sizer.showModal();
      switches.left.focus();
    }

    if (sizesButton) {
      sizesButton.addEventListener('click', openSizer);
      sizer.addEventListener('close', function () {
        sizesButton.focus();
      });
    }

    // ---- Layout as text ---------------------------------------------------------------------

    // The whole layout (columns, boxes, widgets, sizes, header) as JSON, to copy and keep or share,
    // or to paste and use at once. Pasted text is never shown as it is: it goes to the server, which
    // checks it as it checks any save (ChartSpaceLayoutValidator.parseSubmitted), and the page then
    // shows what the server kept (reloading when the widgets changed). Boxes this server lacks are
    // left out, but a widget whose settings it cannot use (an eForm not active here) refuses the
    // whole text, as a save would. A refused or unreadable text changes nothing.
    var textButton = doc.getElementById('cs-layout-text');
    var texter = el('dialog', 'cs-dialog cs-texter');
    texter.setAttribute('aria-labelledby', 'cs-texter-title');
    body.appendChild(texter);

    /** The layout as the text the dialog shows: indented, so it reads and diffs line by line. */
    function layoutText() {
      return JSON.stringify(page.layout(), null, 2);
    }

    function openTexter() {
      while (texter.firstChild) {
        texter.removeChild(texter.firstChild);
      }
      var heading = el('h2', 'cs-dialog-title', t.asText || '');
      heading.id = 'cs-texter-title';
      texter.appendChild(heading);
      texter.appendChild(el('p', 'cs-field-help', t.asTextHelp || ''));
      var area = el('textarea', 'form-control form-control-sm cs-layout-json');
      area.id = 'cs-layout-json';
      area.rows = 14;
      area.spellcheck = false;
      area.setAttribute('aria-labelledby', 'cs-texter-title');
      area.value = layoutText();
      texter.appendChild(area);
      var status = el('p', 'cs-texter-status');
      status.setAttribute('role', 'status');
      status.setAttribute('aria-live', 'polite');
      texter.appendChild(status);

      var actions = el('div', 'cs-dialog-actions');
      var left = el('div', 'cs-dialog-actions-start');
      var copy = el('button', 'btn btn-sm btn-outline-secondary', t.copy || '');
      copy.setAttribute('type', 'button');
      copy.addEventListener('click', function () {
        area.focus();
        area.select();
        var clip = root.navigator && root.navigator.clipboard;
        if (!clip || typeof clip.writeText !== 'function') {
          status.textContent = t.copyFailed || '';
          return;
        }
        clip.writeText(area.value).then(function () {
          status.textContent = t.copied || '';
        }, function () {
          status.textContent = t.copyFailed || '';
        });
      });
      left.appendChild(copy);
      var use = el('button', 'btn btn-sm btn-outline-primary', t.useText || '');
      use.setAttribute('type', 'button');
      use.addEventListener('click', function () {
        var parsed;
        try {
          parsed = JSON.parse(area.value);
        } catch (e) {
          parsed = null;
        }
        if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
          status.textContent = t.notJson || '';
          return;
        }
        // Whatever was waiting to be saved is replaced by the text, sent once a save in flight is done.
        supersede();
        var mine = revision;
        use.disabled = true;
        status.textContent = t.saving || '';
        var widgetsBefore = JSON.stringify(page.layout().widgets || {});
        queue(function () {
          return store(parsed, mine);
        }, 'replacement', forChart ? null : 'provider').then(function (answer) {
          if (mine !== revision) {
            use.disabled = false;
            return; // edited since: the page keeps the newer layout
          }
          if (JSON.stringify((answer.layout && answer.layout.widgets) || {}) !== widgetsBefore) {
            // A widget added, taken out or changed needs its own card and data, as when one is
            // added: the page reloads, with the editor open again.
            try {
              root.sessionStorage.setItem(REOPEN_KEY, '1');
            } catch (e) {
              // Without storage the page simply opens with the editor off.
            }
            root.location.reload();
            return;
          }
          use.disabled = false;
          if (!forChart) {
            showSource(answer.source, answer.customised);
          }
          page.relayout(answer.layout);
          area.value = layoutText();
          status.textContent = t.textUsed || '';
          say(forChart ? t.forChartOnly : t.saved);
        }).catch(function (error) {
          use.disabled = false;
          if (error && error.conflict) {
            // Another window saved first: the page, and this text, show that layout instead.
            if (mine === revision) {
              changedElsewhere(error.conflict);
              area.value = layoutText();
              status.textContent = t.changedElsewhere || '';
            }
            return;
          }
          status.textContent = t.textRefused || '';
        });
      });
      left.appendChild(use);
      actions.appendChild(left);
      var close = el('button', 'btn btn-sm btn-primary', t.close || '');
      close.setAttribute('type', 'button');
      close.addEventListener('click', function () {
        texter.close();
      });
      actions.appendChild(close);
      texter.appendChild(actions);
      texter.showModal();
      area.focus();
    }

    if (textButton) {
      textButton.addEventListener('click', openTexter);
      texter.addEventListener('close', function () {
        textButton.focus();
      });
    }

    // ---- Header rows --------------------------------------------------------------------------

    // The patient bar's items (chartspace-header.js), while editing: drag an item by its grip to
    // another place in its row or another row (an empty row, shown while editing, starts a new
    // one); the grip's arrow keys move it one place, or to the row above or below; x takes it out.
    // The required items (the patient's name and date of birth, "Edit layout") have no x: they move
    // but stay, so whose chart is open is never mistaken. "Add to header" lists what is not in the
    // header yet.
    var headerItems = root.ChartSpace.header;
    var headerBar = doc.getElementById('cs-header');
    var headerValues = options.headerValues && typeof options.headerValues === 'object' ? options.headerValues : {};
    var headerLabels = (i18n.header && i18n.header.labels) || {};
    var headerDrag = null;

    /** The place of the header item holding node: {row, index, id, wrapper}, or null. */
    function headerPlace(node) {
      var wrapper = node && node.closest ? node.closest('.cs-hi') : null;
      if (!wrapper || !headerBar || !headerBar.contains(wrapper)) {
        return null;
      }
      return {
        row: Number.parseInt(wrapper.getAttribute('data-row'), 10),
        index: Number.parseInt(wrapper.getAttribute('data-index'), 10),
        id: wrapper.getAttribute('data-header-item'),
        wrapper: wrapper
      };
    }

    /** Focuses the grip of the item now at row/index after the header was placed again. */
    function focusHeaderItem(layout, id, row) {
      var rows = edit.headerOf(layout);
      var at = null;
      rows.forEach(function (items, r) {
        items.forEach(function (item, i) {
          if (item === id && (at === null || (id === 'spacer' && r === Math.min(row, rows.length - 1)))) {
            at = { row: r, index: i };
          }
        });
      });
      if (!at) {
        return;
      }
      var grip = headerBar.querySelector('.cs-hi[data-row="' + at.row + '"][data-index="' + at.index + '"] .cs-hi-grip');
      if (grip) {
        grip.focus();
      }
    }

    function headerLabel(id) {
      return typeof headerLabels[id] === 'string' ? headerLabels[id] : id;
    }

    /** Where in a row a drop lands: before the first item the pointer is before, else the end. */
    function headerDropIndex(rowEl, event) {
      var wrappers = Array.prototype.filter.call(rowEl.children, function (n) {
        return n.classList.contains('cs-hi');
      });
      for (var i = 0; i < wrappers.length; i++) {
        var r = wrappers[i].getBoundingClientRect();
        if (event.clientY < r.top || (event.clientY <= r.bottom && event.clientX < r.left + r.width / 2)) {
          return { index: Number.parseInt(wrappers[i].getAttribute('data-index'), 10), before: wrappers[i] };
        }
      }
      return { index: wrappers.length ? Number.parseInt(wrappers[wrappers.length - 1].getAttribute('data-index'), 10) + 1 : 0 };
    }

    function clearHeaderMarks() {
      if (!headerBar) {
        return;
      }
      Array.prototype.forEach.call(headerBar.querySelectorAll('.cs-hi-drop-before, .cs-row-drop'), function (n) {
        n.classList.remove('cs-hi-drop-before', 'cs-row-drop');
      });
    }

    if (headerBar && headerItems) {
      headerBar.addEventListener('dragstart', function (event) {
        var grip = event.target.closest ? event.target.closest('.cs-hi-grip') : null;
        var at = editMode && grip ? headerPlace(grip) : null;
        if (!at) {
          return;
        }
        headerDrag = at;
        event.dataTransfer.effectAllowed = 'move';
        event.dataTransfer.setData('text/plain', headerLabel(at.id));
        // A header item cannot go among the boxes, nor a box into the header.
        event.stopPropagation();
        root.setTimeout(function () {
          body.classList.add('cs-header-dragging');
        }, 0);
      });
      headerBar.addEventListener('dragover', function (event) {
        var rowEl = headerDrag && event.target.closest ? event.target.closest('.cs-header-row') : null;
        if (!rowEl) {
          return;
        }
        event.preventDefault();
        clearHeaderMarks();
        var drop = headerDropIndex(rowEl, event);
        if (drop.before) {
          drop.before.classList.add('cs-hi-drop-before');
        } else {
          rowEl.classList.add('cs-row-drop');
        }
      });
      headerBar.addEventListener('drop', function (event) {
        var rowEl = headerDrag && event.target.closest ? event.target.closest('.cs-header-row') : null;
        if (!rowEl) {
          return;
        }
        event.preventDefault();
        var from = headerDrag;
        var to = { row: Number.parseInt(rowEl.getAttribute('data-row'), 10), index: headerDropIndex(rowEl, event).index };
        endHeaderDrag();
        var next = edit.moveHeaderItem(page.layout(), from, to);
        if (next) {
          change(next);
        }
      });
      headerBar.addEventListener('dragend', endHeaderDrag);

      headerBar.addEventListener('keydown', function (event) {
        var grip = event.target.closest ? event.target.closest('.cs-hi-grip') : null;
        var at = editMode && grip ? headerPlace(grip) : null;
        if (!at) {
          return;
        }
        var to = {
          ArrowLeft: { row: at.row, index: at.index - 1 },
          ArrowRight: { row: at.row, index: at.index + 2 },
          ArrowUp: { row: at.row - 1, index: Number.MAX_SAFE_INTEGER },
          ArrowDown: { row: at.row + 1, index: Number.MAX_SAFE_INTEGER }
        }[event.key];
        if (!to) {
          return;
        }
        event.preventDefault();
        if (to.index < 0 || to.row < 0) {
          return;
        }
        var next = edit.moveHeaderItem(page.layout(), at, to);
        if (next) {
          change(next);
          focusHeaderItem(next, at.id, to.row);
        }
      });

      headerBar.addEventListener('click', function (event) {
        var button = event.target.closest ? event.target.closest('.cs-hi-remove') : null;
        var at = editMode && button ? headerPlace(button) : null;
        if (!at) {
          return;
        }
        var next = edit.removeHeaderItem(page.layout(), at);
        if (next) {
          change(next);
          say(fmt(t.headerRemoved, [headerLabel(at.id)]));
        }
      });
    }

    function endHeaderDrag() {
      headerDrag = null;
      clearHeaderMarks();
      body.classList.remove('cs-header-dragging');
    }

    // "Add to header": what is not in the header yet, patient details first, and the row to add to.
    var headerButton = doc.getElementById('cs-layout-add-header');
    var headerAdder = el('dialog', 'cs-dialog cs-header-adder');
    headerAdder.setAttribute('aria-labelledby', 'cs-header-adder-title');
    body.appendChild(headerAdder);

    function openHeaderAdder() {
      while (headerAdder.firstChild) {
        headerAdder.removeChild(headerAdder.firstChild);
      }
      var heading = el('h2', 'cs-dialog-title', t.addToHeader || '');
      heading.id = 'cs-header-adder-title';
      headerAdder.appendChild(heading);
      var rows = edit.headerOf(page.layout());
      var rowChoices = [];
      for (var r = 0; r < Math.min(rows.length + 1, headerItems.MAX_ROWS); r++) {
        rowChoices.push([String(r), fmt(t.headerRow, [r + 1])]);
      }
      var rowSelect = select('cs-ha-row', rowChoices, String(rows.length - 1));
      headerAdder.appendChild(field(t.headerRowLabel, rowSelect));
      var message = el('p', 'cs-dialog-msg');
      message.setAttribute('role', 'status');
      var choices = edit.headerChoices(page.layout());
      // Several items may be picked, then added together: the page saves and reloads at most once.
      var picked = [];
      var addButton2 = el('button', 'btn btn-sm btn-primary', t.headerAddPicked || '');
      addButton2.setAttribute('type', 'button');
      addButton2.disabled = true;
      function showPicked() {
        addButton2.disabled = !picked.length;
        addButton2.textContent = fmt(t.headerAddPicked, [picked.length]);
      }
      [['patient', t.headerPatient], ['other', t.headerControls]].forEach(function (group) {
        var ids = choices.filter(function (id) {
          return (headerItems.ITEMS[id] === 'patient') === (group[0] === 'patient');
        });
        if (!ids.length) {
          return;
        }
        headerAdder.appendChild(el('h3', 'cs-dialog-sub', group[1] || ''));
        var list = el('div', 'cs-header-choices');
        ids.forEach(function (id) {
          var button = el('button', 'btn btn-sm btn-outline-secondary', headerLabel(id));
          button.setAttribute('type', 'button');
          button.setAttribute('aria-pressed', 'false');
          button.addEventListener('click', function () {
            var at = picked.indexOf(id);
            if (at === -1) {
              picked.push(id);
            } else {
              picked.splice(at, 1);
            }
            button.setAttribute('aria-pressed', at === -1 ? 'true' : 'false');
            showPicked();
          });
          list.appendChild(button);
        });
        headerAdder.appendChild(list);
      });
      addButton2.addEventListener('click', function () {
        var row = Number.parseInt(rowSelect.value, 10);
        var next = page.layout();
        var added = [];
        picked.forEach(function (id) {
          var after = edit.addHeaderItem(next, id, row);
          if (after) {
            next = after;
            added.push(id);
          }
        });
        if (!added.length) {
          return;
        }
        var needsValues = added.some(function (id) {
          return headerItems.ITEMS[id] === 'patient' && !Object.prototype.hasOwnProperty.call(headerValues, id);
        });
        if (needsValues) {
          // The page has only the details already in the header: save, then reload once for the new ones.
          addButton2.disabled = true;
          supersede();
          var mine = revision;
          message.textContent = t.saving || '';
          queue(function () {
            return store(next, mine);
          }, 'replacement', forChart ? null : 'provider').then(function () {
            if (mine !== revision) {
              // Closed, then changed, saved or discarded while this was sent: as for a new widget.
              addButton2.disabled = false;
              message.textContent = '';
              return;
            }
            try {
              root.sessionStorage.setItem(REOPEN_KEY, '1');
            } catch (e) {
              // Without storage the page simply opens with the editor off.
            }
            root.location.reload();
          }).catch(function (error) {
            addButton2.disabled = false;
            if (error && error.conflict) {
              // Another window saved first: the page shows that layout, without these details.
              if (mine === revision) {
                changedElsewhere(error.conflict);
                message.textContent = t.changedElsewhere || '';
              }
              return;
            }
            message.textContent = mine === revision ? (t.saveFailed || '') : '';
          });
          return;
        }
        change(next);
        headerAdder.close();
        say(fmt(t.headerAdded, [added.map(headerLabel).join(', ')]));
      });
      headerAdder.appendChild(message);
      var actions = el('div', 'cs-dialog-actions');
      var close = el('button', 'btn btn-sm btn-outline-secondary', t.cancel || t.close || '');
      close.setAttribute('type', 'button');
      close.addEventListener('click', function () {
        headerAdder.close();
      });
      actions.appendChild(addButton2);
      actions.appendChild(close);
      headerAdder.appendChild(actions);
      showPicked();
      headerAdder.showModal();
      rowSelect.focus();
    }

    if (headerButton) {
      headerButton.addEventListener('click', openHeaderAdder);
      headerAdder.addEventListener('close', function () {
        headerButton.focus();
      });
    }

    // ---- Edit mode ------------------------------------------------------------------------

    var editButton = doc.getElementById('cs-layout-edit');
    var doneButton = doc.getElementById('cs-layout-done');
    var editMode = false;

    /**
     * Turns the layout editor on or off: the title bars and "More boxes" chips become draggable
     * (or stop being), and the page's cs-editing class shows the gears and the layout buttons
     * (chartspace.css). Turning it off closes any open dialog.
     */
    function setEditing(on) {
      editMode = on;
      body.classList.toggle('cs-editing', on);
      Object.keys(page.cards).forEach(function (id) {
        var head = page.cards[id].querySelector('.cs-block-head');
        if (on) {
          head.setAttribute('draggable', 'true');
          head.setAttribute('title', t.dragHint || '');
        } else {
          head.removeAttribute('draggable');
          head.removeAttribute('title');
        }
      });
      Array.prototype.forEach.call(doc.querySelectorAll('#cs-drawer-chips .cs-chip'), function (chip) {
        if (on) {
          chip.setAttribute('draggable', 'true');
        } else {
          chip.removeAttribute('draggable');
        }
      });
      if (!on) {
        [dialog, adder, sizer, texter, headerAdder].forEach(function (open) {
          if (open.open) {
            open.close();
          }
        });
      }
      if (editButton) {
        // While editing, "Edit layout" is a header item to move like the others (by its grip); the
        // editing controls, Done among them, are in the fixed bar at the top of the patient bar.
        editButton.setAttribute('aria-pressed', on ? 'true' : 'false');
        editButton.disabled = on;
      }
      say(on ? t.editingOn : '');
      // An empty side column is shown while editing, as a place to drop a box (chartspace.js place).
      page.relayout(page.layout());
      placeHandles();
    }

    // The template editor is for editing only: Done leaves it, closing the window it was opened in,
    // or going back where it was opened from.

    if (doneButton) {
      doneButton.addEventListener('click', function () {
        if (template) {
          // The last change may still be waiting for its save (or, from a chart, its check).
          doneButton.disabled = true;
          flush().then(leaveTemplate, function (error) {
            doneButton.disabled = false;
            say(leaveRefusal(error));
          });
          return;
        }
        setEditing(false);
        if (editButton) {
          editButton.focus();
        }
      });
    }

    /** What to say when flush() keeps the editor open. */
    function leaveRefusal(error) {
      if (error && error.conflict === 'clinic') {
        return t.clinicChangedElsewhere;
      }
      if (error && error.conflict === 'clinicReset') {
        return t.clinicResetChangedElsewhere;
      }
      if (error && error.conflict === 'draft') {
        return t.changedElsewhereDraft;
      }
      return error && error.conflict ? t.changedElsewhere : t.saveFailed;
    }

    function leaveTemplate() {
      if (root.opener && !root.opener.closed) {
        root.close();
      } else if (root.history && root.history.length > 1) {
        root.history.back();
      }
    }

    // The made-up patient: choosing another reloads the page with it, once the layout is saved.
    var sampleSelect = doc.getElementById('cs-template-sample');
    if (template && sampleSelect) {
      var sample = sampleSelect.value;
      sampleSelect.addEventListener('change', function () {
        var chosen = sampleSelect.value;
        sampleSelect.disabled = true;
        flush().then(function () {
          var params = new root.URLSearchParams(root.location.search);
          params.set('sample', chosen);
          try {
            root.sessionStorage.setItem(REOPEN_KEY, '1');
          } catch (e) {
            // The template editor opens editing anyway.
          }
          root.location.search = params.toString();
        }, function (error) {
          // Back to the patient shown, so choosing again tries again.
          sampleSelect.value = sample;
          sampleSelect.disabled = false;
          say(leaveRefusal(error));
        });
      });
    }
    if (editButton) {
      editButton.addEventListener('click', function () {
        setEditing(true);
        // The button is disabled while editing, so the keyboard goes on to Done.
        if (doneButton) {
          doneButton.focus();
        }
      });
    }
    var reopen = false;
    var notice = null;
    try {
      reopen = root.sessionStorage.getItem(REOPEN_KEY) === '1';
      root.sessionStorage.removeItem(REOPEN_KEY);
      notice = root.sessionStorage.getItem(NOTICE_KEY);
      root.sessionStorage.removeItem(NOTICE_KEY);
    } catch (e) {
      reopen = false;
    }
    setEditing(reopen || !!template);
    // Why the page was reloaded (showHere): another window's layout replaced a change made here.
    if (notice && Object.prototype.hasOwnProperty.call(t, notice)) {
      say(t[notice]);
    }

    return {
      /** Turns editing on as the "Edit layout" button does (the page loads this file on that click). */
      open: function () {
        setEditing(true);
        if (doneButton) {
          doneButton.focus();
        }
      }
    };
  }

  root.ChartSpace = root.ChartSpace || {};
  root.ChartSpace.editor = { attach: attach };
})(typeof window !== 'undefined' ? window : this);
