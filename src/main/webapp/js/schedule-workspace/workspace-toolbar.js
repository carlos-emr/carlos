/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the toolbar above the calendar (the legacy schedule's ivory bar).
 *
 * Previous and next, the calendar popup, the M-/W-/multiplier/W+/M+ and 2W/4W/3M/6M jumps, the
 * cancelled-appointment toggle, "All" providers, the view buttons, the group and site selectors,
 * "Find a Provider", the clinic messages and the link back to the legacy schedule. The jumps keep
 * the legacy arithmetic (JavaScript Date: a month from 31 January is 3 March) and the legacy
 * storage keys (dateMultiplier, hideCancelled), so the two schedules behave alike side by side.
 */
(function (root, factory) {
  'use strict';
  var toolbar = factory(root);
  if (typeof module === 'object' && module.exports) {
    module.exports = toolbar;
  } else {
    root.CarlosScheduleWorkspace = root.CarlosScheduleWorkspace || {};
    root.CarlosScheduleWorkspace.toolbar = toolbar;
  }
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  var MODES = ['day', 'week', 'month', 'timeline'];

  function parseDate(value) {
    var parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value));
    if (!parts) {
      return null;
    }
    var date = new Date(Number(parts[1]), Number(parts[2]) - 1, Number(parts[3]));
    return date.getMonth() === Number(parts[2]) - 1 ? date : null;
  }

  function formatDate(date) {
    return date.getFullYear() + '-' + String(date.getMonth() + 1).padStart(2, '0') + '-'
      + String(date.getDate()).padStart(2, '0');
  }

  /**
   * The date count days, weeks or months away. A month without the day (31 January and a month) gives
   * its last day; Date arithmetic alone would run into the month after and skip the one asked for.
   */
  function jump(value, unit, count) {
    var date = parseDate(value);
    if (!date) {
      throw new Error('Not a date: ' + value);
    }
    if (unit === 'day') {
      date.setDate(date.getDate() + count);
    } else if (unit === 'week') {
      date.setDate(date.getDate() + count * 7);
    } else if (unit === 'month') {
      var day = date.getDate();
      date.setDate(1);
      date.setMonth(date.getMonth() + count);
      date.setDate(Math.min(day, new Date(date.getFullYear(), date.getMonth() + 1, 0).getDate()));
    } else {
      throw new Error('Not a unit: ' + unit);
    }
    return formatDate(date);
  }

  /** The multiplier input's value as the legacy page accepts it: a whole number from 1 to 99. */
  function multiplier(text) {
    var value = String(text).trim();
    if (!/^\d{1,2}$/.test(value)) {
      return null;
    }
    var number = parseInt(value, 10);
    return number >= 1 && number <= 99 ? number : null;
  }

  /**
   * The week number the legacy header prints (java.util.Calendar's WEEK_OF_YEAR for a Sunday-first
   * locale whose first week is the one holding 1 January).
   */
  function weekOfYear(value) {
    var date = parseDate(value);
    var januaryFirst = new Date(date.getFullYear(), 0, 1);
    var firstSunday = new Date(januaryFirst);
    firstSunday.setDate(1 - januaryFirst.getDay());
    var sunday = new Date(date);
    sunday.setDate(date.getDate() - date.getDay());
    var weeks = Math.round((sunday - firstSunday) / (7 * 86400000)) + 1;
    var nextJanuaryFirst = new Date(date.getFullYear() + 1, 0, 1);
    var nextSunday = new Date(nextJanuaryFirst);
    nextSunday.setDate(1 - nextJanuaryFirst.getDay());
    return sunday.getTime() === nextSunday.getTime() ? 1 : weeks;
  }

  /**
   * The parameters of a workspace address for a view: the date, the mode and the context that
   * travels with it. extra holds parameters kept from the page's own address (scheduleNav).
   */
  function viewParameters(state) {
    var date = parseDate(state.date);
    var params = [
      ['year', String(date.getFullYear())],
      ['month', String(date.getMonth() + 1)],
      ['day', String(date.getDate())],
      ['mode', state.mode],
      ['view', state.zoomProvider ? '1' : '0'],
      ['viewall', state.viewAll ? '1' : '0']
    ];
    if (state.zoomProvider) {
      params.push(['curProvider', state.zoomProvider]);
    }
    if (state.mode === 'week' && state.weekProvider) {
      params.push(['provider_no', state.weekProvider]);
    }
    if (state.mode === 'month' && state.allProviders) {
      params.push(['providerview', 'all']);
    }
    (state.extra || []).forEach(function (pair) {
      params.push(pair);
    });
    return params;
  }

  function query(params) {
    var search = new URLSearchParams();
    params.forEach(function (pair) {
      search.append(pair[0], pair[1]);
    });
    return search.toString();
  }

  /** The workspace address for a view. */
  function workspaceUrl(contextPath, state) {
    return contextPath + '/schedule/workspace?' + query(viewParameters(state));
  }

  /**
   * The legacy schedule for the same view (scheduleView=legacy opens it whatever the preference
   * says). The timeline is a day sheet there.
   */
  function legacyUrl(contextPath, state) {
    var month = state.mode === 'month';
    var params = [['scheduleView', 'legacy'],
      ['displaymode', month ? 'month' : 'day'],
      ['dboperation', month ? 'searchappointmentmonth' : 'searchappointmentday']];
    viewParameters(state).forEach(function (pair) {
      if (pair[0] !== 'mode' && !(pair[0] === 'provider_no' && state.mode !== 'week')) {
        params.push(pair);
      }
    });
    if (state.mode === 'week') {
      params.push(['weekView', 'true']);
    }
    return contextPath + '/provider/providercontrol?' + query(params);
  }

  /**
   * A query tail ("&name=value...") the calendar popup accepts and appends to its return address:
   * every byte outside [A-Za-z0-9_.-] percent-encoded, which its validator requires.
   */
  function queryTail(params) {
    return params.map(function (pair) {
      return '&' + strictEncode(pair[0]) + '=' + strictEncode(pair[1]);
    }).join('');
  }

  function strictEncode(value) {
    return encodeURIComponent(String(value)).replace(/[!'()*~]/g, function (c) {
      return '%' + c.charCodeAt(0).toString(16).toUpperCase();
    });
  }

  /** The calendar popup's address: it reopens this page on the chosen date, in the same view. */
  function calendarPopupUrl(contextPath, state) {
    var date = parseDate(state.date);
    var params = viewParameters(state).filter(function (pair) {
      return pair[0] !== 'year' && pair[0] !== 'month' && pair[0] !== 'day';
    });
    return contextPath + '/share/CalendarPopup?urlfrom=' + encodeURIComponent(contextPath + '/schedule/workspace')
      + '&year=' + date.getFullYear() + '&month=' + (date.getMonth() + 1)
      + '&param=' + encodeURIComponent(queryTail(params));
  }

  // The storage is named, not passed: reading root.localStorage itself throws a SecurityError
  // where the browser blocks storage, so the lookup has to happen inside the try.
  function readStorage(name, key) {
    try {
      return root[name].getItem(key);
    } catch (unavailable) {
      return null;
    }
  }

  function writeStorage(name, key, value) {
    try {
      root[name].setItem(key, value);
    } catch (unavailable) {
      // Private browsing: the choice lasts for this page only.
    }
  }

  /**
   * Binds the toolbar to the controller.
   *
   * options: config, controller (state(), step(sign), navigate(date), changeMode(mode), today(),
   *          setViewAll(on), setAllProviders(on), setHideCancelled(on), setGroup(value),
   *          setSite(value), refresh()), label(key, fallback), notify(kind)
   */
  function install(options) {
    var doc = root.document;
    var config = options.config;
    var controller = options.controller;
    var label = options.label;
    var ctx = config.contextPath || '';

    function byId(id) {
      return doc.getElementById(id);
    }

    function on(id, type, handler) {
      var node = byId(id);
      if (node) {
        node.addEventListener(type, handler);
      }
      return node;
    }

    on('sw-prev', 'click', function () {
      controller.step(-1);
    });
    on('sw-next', 'click', function () {
      controller.step(1);
    });
    on('sw-date', 'click', function () {
      root.popupPage(425, 430, calendarPopupUrl(ctx, controller.state()));
    });
    on('sw-today', 'click', function () {
      controller.today();
    });
    on('sw-refresh', 'click', function () {
      controller.refresh();
    });

    var multiplierInput = byId('dateMultiplier');
    if (multiplierInput) {
      var stored = multiplier(readStorage('localStorage', 'dateMultiplier') || '');
      if (stored) {
        multiplierInput.value = String(stored);
      }
      multiplierInput.addEventListener('change', function () {
        var value = multiplier(multiplierInput.value);
        if (value) {
          writeStorage('localStorage', 'dateMultiplier', String(value));
        }
      });
    }
    Array.prototype.forEach.call(doc.querySelectorAll('[data-sw-jump]'), function (button) {
      button.addEventListener('click', function () {
        var unit = button.getAttribute('data-sw-jump');
        var count = Number(button.getAttribute('data-sw-count'));
        if (!count) {
          count = multiplier(multiplierInput ? multiplierInput.value : '1');
          if (!count) {
            root.alert(label('multiplierError', 'Please enter a number between 1 and 99.'));
            return;
          }
          count *= Number(button.getAttribute('data-sw-sign')) || 1;
        }
        controller.navigate(jump(controller.state().date, unit, count));
      });
    });

    var cancelledButton = byId('toggleCancelledBtn');
    if (cancelledButton) {
      cancelledButton.addEventListener('click', function () {
        controller.setHideCancelled(!controller.state().hideCancelled);
      });
    }
    on('sw-viewall', 'click', function () {
      controller.setViewAll(!controller.state().viewAll);
    });
    on('sw-all-providers', 'click', function () {
      controller.setAllProviders(!controller.state().allProviders);
    });
    Array.prototype.forEach.call(doc.querySelectorAll('[data-sw-view]'), function (button) {
      button.addEventListener('click', function () {
        var mode = button.getAttribute('data-sw-view');
        if (MODES.indexOf(mode) !== -1) {
          controller.changeMode(mode);
        }
      });
    });

    var group = byId('mygroup_no');
    if (group) {
      group.addEventListener('change', function () {
        controller.setGroup(group.value);
      });
    }
    var site = byId('site');
    if (site) {
      paintSite(site);
      site.addEventListener('change', function () {
        paintSite(site);
        controller.setSite(site.value);
      });
    }

    var finder = byId('sw-find-provider');
    if (finder) {
      finder.addEventListener('submit', function (event) {
        event.preventDefault();
        var date = parseDate(controller.state().date);
        var name = finder.querySelector('input[name="providername"]');
        root.popupPage(300, 400, ctx + '/provider/ViewReceptionistFindProvider?pyear=' + date.getFullYear()
          + '&pmonth=' + (date.getMonth() + 1) + '&pday=' + date.getDate()
          + '&providername=' + encodeURIComponent(name ? name.value : ''));
      });
    }

    installClinicMessages(doc);

    return {render: render};

    function render(state, calendarTitle) {
      var dateLabel = byId('sw-date-label');
      if (dateLabel) {
        dateLabel.textContent = dateText(state, calendarTitle);
      }
      var legacy = byId('sw-legacy');
      if (legacy) {
        legacy.href = legacyUrl(ctx, state);
      }
      var prev = byId('sw-prev');
      var next = byId('sw-next');
      var unit = state.mode === 'week' ? 'Week' : state.mode === 'month' ? 'Month' : 'Day';
      if (prev) {
        prev.title = label('prev' + unit, prev.title);
        prev.setAttribute('aria-label', prev.title);
      }
      if (next) {
        next.title = label('next' + unit, next.title);
        next.setAttribute('aria-label', next.title);
      }
      Array.prototype.forEach.call(doc.querySelectorAll('[data-sw-view]'), function (button) {
        button.setAttribute('aria-pressed', button.getAttribute('data-sw-view') === state.mode ? 'true' : 'false');
      });
      var viewAll = byId('sw-viewall');
      if (viewAll) {
        viewAll.setAttribute('aria-pressed', state.viewAll ? 'true' : 'false');
        viewAll.textContent = state.viewAll ? viewAll.getAttribute('data-label-on')
          : viewAll.getAttribute('data-label-off');
        viewAll.hidden = state.mode === 'month' || state.mode === 'week';
      }
      var allProviders = byId('sw-all-providers');
      if (allProviders) {
        allProviders.hidden = state.mode !== 'month';
        allProviders.setAttribute('aria-pressed', state.allProviders ? 'true' : 'false');
      }
      var weekName = byId('sw-week-provider');
      if (weekName) {
        weekName.hidden = state.mode !== 'week';
      }
      if (cancelledButton) {
        cancelledButton.setAttribute('aria-pressed', state.hideCancelled ? 'true' : 'false');
        cancelledButton.title = state.hideCancelled ? cancelledButton.getAttribute('data-title-show')
          : cancelledButton.getAttribute('data-title-hide');
        var icon = byId('toggleCancelledIcon');
        if (icon) {
          icon.classList.toggle('cancelled-hidden', state.hideCancelled);
          icon.classList.toggle('fa-eye', !state.hideCancelled);
          icon.classList.toggle('fa-eye-slash', state.hideCancelled);
        }
      }
    }

    function dateText(state, calendarTitle) {
      if (state.mode === 'month') {
        return calendarTitle || state.date.substring(0, 7);
      }
      if (state.mode === 'week') {
        return label('week', 'Week') + ' ' + weekOfYear(state.date);
      }
      var date = parseDate(state.date);
      var weekday = '';
      try {
        weekday = new Intl.DateTimeFormat(config.locale || 'en', {weekday: 'short'}).format(date);
      } catch (unsupported) {
        weekday = '';
      }
      return (weekday ? weekday + ', ' : '') + state.date;
    }
  }

  /** The site selector takes the chosen site's colour, as on the legacy page. */
  function paintSite(select) {
    var option = select.options ? select.options[select.selectedIndex] : null;
    var colour = option ? option.getAttribute('data-sw-colour') : '';
    select.style.backgroundColor = colour && /^#[0-9a-fA-F]{3,8}$|^[a-zA-Z]{3,30}$/.test(colour) ? colour : '';
  }

  /**
   * Clinic messages: each can be dismissed for the session. The key is the legacy page's, so a
   * message dismissed on either schedule stays hidden on both.
   */
  function installClinicMessages(doc) {
    var banner = doc.getElementById('clinic_messages_banner');
    if (!banner) {
      return;
    }
    function update() {
      var visible = banner.querySelectorAll('.clinic-message-item:not([hidden])');
      banner.hidden = visible.length === 0;
    }
    Array.prototype.forEach.call(banner.querySelectorAll('.clinic-message-item[data-dismiss-key]'), function (item) {
      var key = item.getAttribute('data-dismiss-key');
      if (readStorage('sessionStorage', key) === '1') {
        item.hidden = true;
      }
      var button = item.querySelector('.clinic-msg-dismiss-btn');
      if (button) {
        button.addEventListener('click', function () {
          writeStorage('sessionStorage', key, '1');
          item.hidden = true;
          update();
        });
      }
    });
    update();
  }

  /**
   * Sends group and site choices to the server one at a time, in the order they were made, so a
   * quick second change is never applied before the first.
   *
   * A selector's data-sw-value attribute holds the last value the server accepted for it. A refused
   * choice puts the selector back to that value, but only when no later choice has been made on the
   * same selector: each choice takes the selector's next revision, and only the latest may roll it
   * back. Comparing values is not enough: after A, B and A again, a refusal of the first A would
   * otherwise undo the last A while the server goes on to accept it.
   *
   * A choice whose answer was lost (no connection, a server error, an answer that cannot be read) may
   * have been applied all the same. The selector keeps the choice and the caller is told the outcome
   * is unknown, since the old value may no longer be the server's. It is not sent again: by then a
   * newer choice, made in another tab, may stand. Nor is any choice after it sent from this page: the
   * lost one may still be on its way, and would undo a later one it overtook. Each is answered with the
   * same unknown outcome, until the page is loaded again.
   *
   * @param {function(Object): Promise} post sends one choice's fields and settles with the answer
   * @return {function(Object, Object, function(*), function(*, boolean)): Promise} submits fields for
   *     a selector (or none), calling the third argument with the answer, or the fourth with the
   *     failure and whether the outcome is unknown
   */
  function contextQueue(post) {
    function lost(failure) {
      return !!failure && (failure.kind === 'network' || failure.kind === 'failed');
    }
    var halted = null;
    var tail = Promise.resolve();
    var revisions = new WeakMap();
    return function submit(fields, select, accepted, refused) {
      var submitted = select ? select.value : null;
      var revision = 0;
      if (select) {
        revision = (revisions.get(select) || 0) + 1;
        revisions.set(select, revision);
      }
      tail = tail.then(function () {
        if (halted) {
          throw halted;
        }
        return post(fields);
      }).then(function (answer) {
        if (select) {
          select.setAttribute('data-sw-value', submitted);
        }
        accepted(answer);
      }, function (failure) {
        if (lost(failure)) {
          halted = failure;
          refused(failure, true);
          return;
        }
        var previous = select ? select.getAttribute('data-sw-value') : null;
        if (select && previous !== null && revisions.get(select) === revision) {
          select.value = previous;
          // Setting the value fires no change event: give the site selector back its colour too.
          if (select.id === 'site') {
            paintSite(select);
          }
        }
        refused(failure, false);
      }).catch(function () {
        // Keep the queue usable whatever a callback did.
      });
      return tail;
    };
  }

  return {
    MODES: MODES,
    parseDate: parseDate,
    formatDate: formatDate,
    jump: jump,
    multiplier: multiplier,
    weekOfYear: weekOfYear,
    viewParameters: viewParameters,
    workspaceUrl: workspaceUrl,
    legacyUrl: legacyUrl,
    queryTail: queryTail,
    calendarPopupUrl: calendarPopupUrl,
    contextQueue: contextQueue,
    install: install
  };
});
