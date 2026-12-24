/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): what the rest of CARLOS expects of the schedule window.
 *
 * Pages opened from the schedule call back on their opener: refresh() after an appointment is
 * saved, refresh1() after the preferences are saved, callRefreshTabAlerts(id) after a lab or a
 * message is read, applyScheduleNavigationPreference(mode) when the navigation mode changes. Pages
 * opened as tabs have no opener and post on the carlos_schedule_refresh channel instead. The legacy
 * schedule defines these as globals, so the workspace defines the same globals with the same
 * meaning. It also defines the popup helpers (popupPage, popupPage2, popup, popupOscarRx,
 * popupInboxManager, newWindow) so they follow the user's schedule navigation mode, as on the
 * legacy page, and the top menu's fallbacks defer to them.
 */
(function (root, factory) {
  'use strict';
  var sync = factory(root);
  if (typeof module === 'object' && module.exports) {
    module.exports = sync;
  } else {
    root.CarlosScheduleWorkspace = root.CarlosScheduleWorkspace || {};
    root.CarlosScheduleWorkspace.sync = sync;
  }
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  /** The top menu's alert slots, in the order the legacy page refreshes them. */
  var TAB_ALERT_IDS = ['oscar_new_lab', 'oscar_new_msg', 'oscar_new_tickler', 'oscar_aged_consults', 'oscar_scratch'];

  /** How long one count may take, its body included, in milliseconds: as long as a read of the schedule. */
  var TAB_ALERT_LIMIT = 60000;

  /** The ids the tab alert fragment may carry (the message counts). */
  var FRAGMENT_IDS = ['demographicMessageCount', 'totalMessageCount', 'integratorMessageCount'];

  /** Window features the legacy popups use. */
  function features(height, width) {
    return 'height=' + height + ',width=' + width
      + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
  }

  function normalizeMode(mode) {
    return mode === 'tab' || mode === 'focused' ? mode : 'popup';
  }

  /**
   * Pages that must open as windows whatever the mode: Oscar.js forceWindowPaths (this page does
   * not load Oscar.js) plus the provider finder. They report back through window.opener (booking,
   * editing and deleting an appointment refresh the schedule with self.opener.refresh()), which a
   * tab opened here never has.
   */
  var FORCED_WINDOW = /\/(?:addappointment|editappointment|appointmentsearch|CalendarPopup(?:\.jsp)?|Scratch|ViewAddTickler|ForwardDemographicTickler|ViewProviderPreference|ViewReceptionistFindProvider)$/;

  function forcedWindow(url) {
    if (typeof root.isForceWindowUrl === 'function') {
      try {
        if (root.isForceWindowUrl(url)) {
          return true;
        }
      } catch (ignored) {
        // fall through to this page's own list
      }
    }
    return FORCED_WINDOW.test(String(url).split('#')[0].split('?')[0]);
  }

  /**
   * Whether an address leaves CARLOS: anything that does not resolve to the page's own origin
   * (the URL parser reads "//host" and "/\host" as other sites, as browsers do). An address
   * that cannot be parsed counts as leaving.
   */
  function external(url, base) {
    try {
      return new URL(String(url), base).origin !== new URL(base).origin;
    } catch (invalid) {
      return true;
    }
  }

  /**
   * Copies the tab alert fragment into the menu slot as new nodes: spans (with the tabalert class
   * and the message count ids), sup and the scratch pad image. Any other element contributes only
   * its text, so the fragment can never add a link, a handler or a script to the page.
   */
  function copyAllowed(doc, source, target, contextPath) {
    Array.prototype.forEach.call(source.childNodes, function (child) {
      if (child.nodeType === 3) {
        target.appendChild(doc.createTextNode(child.nodeValue));
        return;
      }
      if (child.nodeType !== 1) {
        return;
      }
      var tag = child.tagName.toLowerCase();
      if (tag === 'span' || tag === 'sup') {
        var copy = doc.createElement(tag);
        if (tag === 'span' && /(?:^|\s)tabalert(?:\s|$)/.test(child.getAttribute('class') || '')) {
          copy.className = 'tabalert';
        }
        var id = child.getAttribute('id');
        if (id && FRAGMENT_IDS.indexOf(id) !== -1 && !doc.getElementById(id)) {
          copy.id = id;
        }
        var title = child.getAttribute('title');
        if (title) {
          copy.title = title;
        }
        copyAllowed(doc, child, copy, contextPath);
        target.appendChild(copy);
        return;
      }
      if (tag === 'img') {
        var src = child.getAttribute('src') || '';
        // Only the clinic's own /images/<name> files: a relative ../images/ address, or the same
        // path under this context. A prefix check, not a pattern built from the context path.
        var ownImages = (contextPath || '') + '/images/';
        var image = /^\.\.\/images\/[\w.-]+$/.test(src) ? (contextPath || '') + src.substring(2)
          : (src.indexOf(ownImages) === 0 && /^[\w.-]+$/.test(src.substring(ownImages.length)) ? src : '');
        if (image) {
          var img = doc.createElement('img');
          img.src = image;
          img.alt = child.getAttribute('title') || '';
          if (child.getAttribute('title')) {
            img.title = child.getAttribute('title');
          }
          target.appendChild(img);
        }
        return;
      }
      target.appendChild(doc.createTextNode(child.textContent || ''));
    });
  }

  /** Replaces a menu slot's content with the allowed part of an HTML fragment. */
  function replaceSlot(doc, slot, html, contextPath) {
    var parsed = new root.DOMParser().parseFromString('<body>' + html + '</body>', 'text/html');
    // Empty the slot first: the counts it held carry the ids the fresh copy must take over.
    while (slot.firstChild) {
      slot.removeChild(slot.firstChild);
    }
    var fresh = doc.createDocumentFragment();
    copyAllowed(doc, parsed.body, fresh, contextPath);
    slot.appendChild(fresh);
  }

  /**
   * Installs the opener contract and the popup helpers.
   *
   * options: config (the page settings), refresh() (reload the schedule data in place),
   *          reloadPage() (reload the page), notify(kind) (show a notice), clear(kind) (take it away)
   */
  function install(options) {
    var config = options.config;
    var contextPath = config.contextPath || '';
    var mode = normalizeMode(config.navigationMode);
    var doc = root.document;
    // The menu slots whose latest refresh failed, each with that request: one notice for as long as any does.
    var failingTabAlerts = {};

    function inTab(url) {
      return mode === 'tab' && !forcedWindow(url);
    }

    function leaves(url) {
      return external(url, root.location.href);
    }

    // A page on another site (a clinic quick link, the resource or help address) opens with
    // noopener, so it gets no handle on this page. open() then answers null by design: that is not
    // a blocked popup, and nothing here treats it as one.
    function openExternal(url, name, windowFeatures) {
      root.open(url, name, windowFeatures ? windowFeatures + ',noopener' : 'noopener');
      return null;
    }

    function openTab(url) {
      if (leaves(url)) {
        return openExternal(url, '_blank', '');
      }
      if (typeof root.popupTab === 'function') {
        return root.popupTab(url);
      }
      var opened = root.open(url, '_blank');
      if (opened) {
        opened.opener = null;
        opened.focus();
      }
      return opened;
    }

    function openWindow(height, width, url, name) {
      if (inTab(url)) {
        return openTab(url);
      }
      if (leaves(url)) {
        return openExternal(url, name, features(height, width));
      }
      var opened = root.open(url, name, features(height, width));
      if (opened) {
        if (opened.opener == null) {
          opened.opener = root;
        }
        opened.focus();
      }
      return opened;
    }

    root.popupPage = function (height, width, url) {
      return openWindow(height, width, '' + url, 'apptProvider');
    };
    root.popupPage2 = function (url, name, height, width) {
      return openWindow(height || 700, width || 1024, '' + url, name || 'apptProviderSearch');
    };
    root.popup = function (height, width, url, name) {
      return openWindow(height, width, '' + url, name || 'apptProvider');
    };
    root.popUpEncounter = function (height, width, url) {
      return openWindow(height, width, '' + url, 'Encounter');
    };
    root.popupOscarRx = function (height, width, url) {
      return openWindow(height, width, '' + url, 'oscarRx_appt');
    };
    root.popupInboxManager = function (url, height, width) {
      return openWindow(height || 700, width || 1215, '' + url, 'apptProviderInbox');
    };
    root.newWindow = function (url, name) {
      return openWindow(root.innerHeight || 700, root.innerWidth || 1024, '' + url, name);
    };

    // A page opened from here calls these after it saves something.
    root.refresh = function () {
      options.refresh();
    };
    root.refresh1 = function () {
      options.reloadPage();
    };

    var previousApply = root.applyScheduleNavigationPreference;
    root.applyScheduleNavigationPreference = function (next) {
      mode = normalizeMode(next);
      if (typeof previousApply === 'function' && previousApply !== root.applyScheduleNavigationPreference) {
        previousApply(next);
      }
    };
    // The top menu (mainMenu.js) starts in popup mode: give it this provider's saved mode.
    if (typeof previousApply === 'function') {
      previousApply(mode);
    }

    // Per menu slot, the latest request sent and the latest one answered. An answer or a failure is
    // dropped only when a newer request has been answered, or an older count could replace the newer
    // one. One that a newer request has merely been sent after still counts: a server that takes longer
    // than the refresh interval would otherwise never bring a count.
    var tabAlertRequests = {};
    var tabAlertsAnswered = {};

    function refreshTabAlerts(id) {
      if (TAB_ALERT_IDS.indexOf(id) === -1) {
        return Promise.resolve();
      }
      var slot = doc.getElementById(id);
      if (!slot) {
        // The menu shows this slot only to roles that may see it; the server refuses the others.
        return Promise.resolve();
      }
      var request = tabAlertRequests[id] = (tabAlertRequests[id] || 0) + 1;
      var controller = new root.AbortController();
      var timer = root.setTimeout(function () {
        controller.abort();
      }, TAB_ALERT_LIMIT);
      return root.fetch(contextPath + '/provider/ViewTabAlertsRefresh?id=' + encodeURIComponent(id), {
        method: 'GET', credentials: 'same-origin', cache: 'no-store', signal: controller.signal,
        headers: {'X-Requested-With': 'XMLHttpRequest', 'Accept': 'text/html'}
      }).then(function (response) {
        return response.text().then(function (text) {
          var type = response.headers.get('Content-Type') || '';
          if (!response.ok || response.redirected || !/text\/html/i.test(type)) {
            throw new Error('tab alerts unavailable');
          }
          if (request > (tabAlertsAnswered[id] || 0)) {
            tabAlertsAnswered[id] = request;
            replaceSlot(doc, slot, text, contextPath);
            if (failingTabAlerts[id] < request) {
              delete failingTabAlerts[id];
              if (!Object.keys(failingTabAlerts).length) {
                options.clear('tabAlertsFailed');
              }
            }
          }
        });
      }).catch(function () {
        if (request > (tabAlertsAnswered[id] || 0)) {
          var known = Object.keys(failingTabAlerts).length > 0;
          failingTabAlerts[id] = Math.max(request, failingTabAlerts[id] || 0);
          if (!known) {
            options.notify('tabAlertsFailed');
          }
        }
      }).then(function () {
        root.clearTimeout(timer);
      });
    }

    root.refreshTabAlerts = refreshTabAlerts;
    root.callRefreshTabAlerts = function (id) {
      root.setTimeout(function () {
        refreshTabAlerts(id);
      }, 10);
    };
    root.refreshAllTabAlerts = function () {
      return Promise.all(TAB_ALERT_IDS.map(refreshTabAlerts));
    };

    // Billing pages opened as tabs have no opener; they post here instead.
    try {
      var channel = new root.BroadcastChannel('carlos_schedule_refresh');
      channel.onmessage = function () {
        options.refresh();
      };
    } catch (unsupported) {
      // Without BroadcastChannel the poll still brings the change in.
    }

    return {
      openWindow: openWindow,
      openTab: openTab,
      mode: function () {
        return mode;
      }
    };
  }

  return {
    TAB_ALERT_IDS: TAB_ALERT_IDS,
    features: features,
    normalizeMode: normalizeMode,
    forcedWindow: forcedWindow,
    external: external,
    copyAllowed: copyAllowed,
    replaceSlot: replaceSlot,
    install: install
  };
});
