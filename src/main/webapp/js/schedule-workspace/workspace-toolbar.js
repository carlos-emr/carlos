/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the toolbar above the calendar (the legacy schedule's ivory bar).
 *
 * Previous and next, the calendar popup, the M-/W-/multiplier/W+/M+ and 2W/4W/3M/6M jumps, the
 * cancelled-appointment toggle, "All" providers, the view buttons, the group and site selectors,
 * "Find a Provider", the clinic messages and the link back to the legacy schedule. A jump by months
 * stops at the last day of the month asked for: a month from 31 January is 28 or 29 February, where the
 * legacy schedule goes on to March. The storage keys are the legacy ones (dateMultiplier,
 * hideCancelled), so a choice made on one schedule holds on the other.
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

  /** A day ("2026-12-21") as a Date that has it in its UTC fields, as every Date of the page; null for none. */
  function parseDate(value) {
    var parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value));
    if (!parts) {
      return null;
    }
    var date = new Date(Date.UTC(Number(parts[1]), Number(parts[2]) - 1, Number(parts[3])));
    return date.getUTCMonth() === Number(parts[2]) - 1 ? date : null;
  }

  function formatDate(date) {
    return date.getUTCFullYear() + '-' + String(date.getUTCMonth() + 1).padStart(2, '0') + '-'
      + String(date.getUTCDate()).padStart(2, '0');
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
      date.setUTCDate(date.getUTCDate() + count);
    } else if (unit === 'week') {
      date.setUTCDate(date.getUTCDate() + count * 7);
    } else if (unit === 'month') {
      var day = date.getUTCDate();
      date.setUTCDate(1);
      date.setUTCMonth(date.getUTCMonth() + count);
      date.setUTCDate(Math.min(day, new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 0)).getUTCDate()));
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
    var januaryFirst = new Date(Date.UTC(date.getUTCFullYear(), 0, 1));
    var firstSunday = new Date(januaryFirst);
    firstSunday.setUTCDate(1 - januaryFirst.getUTCDay());
    var sunday = new Date(date);
    sunday.setUTCDate(date.getUTCDate() - date.getUTCDay());
    var weeks = Math.round((sunday - firstSunday) / (7 * 86400000)) + 1;
    var nextJanuaryFirst = new Date(Date.UTC(date.getUTCFullYear() + 1, 0, 1));
    var nextSunday = new Date(nextJanuaryFirst);
    nextSunday.setUTCDate(1 - nextJanuaryFirst.getUTCDay());
    return sunday.getTime() === nextSunday.getTime() ? 1 : weeks;
  }

  /**
   * The parameters of a workspace address for a view: the date, the mode and the context that
   * travels with it. extra holds parameters kept from the page's own address (scheduleNav).
   */
  function viewParameters(state) {
    var date = parseDate(state.date);
    var params = [
      ['year', String(date.getUTCFullYear())],
      ['month', String(date.getUTCMonth() + 1)],
      ['day', String(date.getUTCDate())],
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
    if (state.zoomProvider && state.zoomName) {
      // The legacy day sheet heads a zoomed provider's column with this name and looks none up.
      params.push(['curProviderName', state.zoomName]);
    }
    return contextPath + '/provider/providercontrol?' + query(params);
  }

  /**
   * The schedule for the same view, whichever page the saved preference opens it in: the legacy
   * address without scheduleView. The timeline, a day sheet to the legacy page, is named so that the
   * workspace opens in it again.
   */
  function scheduleUrl(contextPath, state) {
    return legacyUrl(contextPath, state).replace('scheduleView=legacy&', '')
      + (state.mode === 'timeline' ? '&mode=timeline' : '');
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
      + '&year=' + date.getUTCFullYear() + '&month=' + (date.getUTCMonth() + 1)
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
   *          setSite(value), setWeekProvider(value), refresh()), label(key, fallback), notify(kind)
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
        root.popupPage(300, 400, ctx + '/provider/ViewReceptionistFindProvider?pyear=' + date.getUTCFullYear()
          + '&pmonth=' + (date.getUTCMonth() + 1) + '&pday=' + date.getUTCDate()
          + '&providername=' + encodeURIComponent(name ? name.value : ''));
      });
    }

    var weekSelect = byId('sw-week-select');
    if (weekSelect) {
      weekSelect.addEventListener('change', function () {
        controller.setWeekProvider(weekSelect.value);
      });
    }

    var clinicMessages = installClinicMessages(doc, label);

    return {render: render, showWeekProviders: showWeekProviders, showClinicMessages: clinicMessages.show};

    /** Offers the week view's providers, with the one shown selected; a list of one is no choice. */
    function showWeekProviders(providers, selected) {
      if (!weekSelect) {
        return;
      }
      while (weekSelect.firstChild) {
        weekSelect.removeChild(weekSelect.firstChild);
      }
      (providers || []).forEach(function (provider) {
        var option = doc.createElement('option');
        option.value = provider.id;
        option.textContent = provider.name;
        weekSelect.appendChild(option);
      });
      weekSelect.value = selected || '';
      showWeekName(true);
    }

    /** In the week view the provider is the list, or their name when the list has nothing to offer. */
    function showWeekName(week) {
      var choice = !!weekSelect && weekSelect.children.length > 1;
      if (weekSelect) {
        weekSelect.hidden = !week || !choice;
      }
      var weekName = byId('sw-week-provider');
      if (weekName) {
        weekName.hidden = !week || choice;
      }
    }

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
        // The name says what a press does, so there is no pressed state beside it to contradict it.
        viewAll.textContent = state.viewAll ? viewAll.getAttribute('data-label-on')
          : viewAll.getAttribute('data-label-off');
        viewAll.hidden = state.mode === 'month' || state.mode === 'week';
      }
      var allProviders = byId('sw-all-providers');
      if (allProviders) {
        allProviders.hidden = state.mode !== 'month';
        allProviders.setAttribute('aria-pressed', state.allProviders ? 'true' : 'false');
      }
      showWeekName(state.mode === 'week');
      if (cancelledButton) {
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
        weekday = new Intl.DateTimeFormat(config.locale || 'en', {weekday: 'short', timeZone: 'UTC'}).format(date);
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
   * message dismissed on either schedule stays hidden on both. show() replaces them with the ones a
   * later read brought: a page left open all day would otherwise never show a new one.
   */
  function installClinicMessages(doc, label) {
    var banner = doc.getElementById('clinic_messages_banner');
    if (!banner) {
      return {show: function () {}};
    }
    // For this page, when the browser does not let it use session storage.
    var dismissed = Object.create(null);
    function update() {
      var visible = banner.querySelectorAll('.clinic-message-item:not([hidden])');
      banner.hidden = visible.length === 0;
    }
    function bind(item) {
      var key = item.getAttribute('data-dismiss-key');
      if (dismissed[key] || readStorage('sessionStorage', key) === '1') {
        item.hidden = true;
      }
      var button = item.querySelector('.clinic-msg-dismiss-btn');
      if (button) {
        button.addEventListener('click', function () {
          dismissed[key] = true;
          writeStorage('sessionStorage', key, '1');
          item.hidden = true;
          update();
        });
      }
    }
    function element(tag, className, text) {
      var node = doc.createElement(tag);
      node.className = className;
      if (text) {
        node.textContent = text;
      }
      return node;
    }
    /** What the banner holds: each message's key, which names its text too, and whether some are missing. */
    function shown() {
      var keys = Array.prototype.map.call(banner.querySelectorAll('.clinic-message-item[data-dismiss-key]'), function (item) {
        return item.getAttribute('data-dismiss-key');
      });
      return JSON.stringify([keys, banner.querySelectorAll('.sw-clinic-messages-failed').length > 0]);
    }
    function show(answer) {
      if (!answer || !Array.isArray(answer.messages) || shown() === JSON.stringify([answer.messages.map(function (message) {
        return message.dismissKey;
      }), !!answer.failed])) {
        return;
      }
      while (banner.firstChild) {
        banner.removeChild(banner.firstChild);
      }
      answer.messages.forEach(function (message) {
        var item = element('div', 'clinic-message-item');
        item.setAttribute('data-dismiss-key', message.dismissKey);
        var text = element('span', 'clinic-message-text');
        text.appendChild(element('strong', '', label('clinicMessage', 'Clinic message')));
        text.appendChild(doc.createTextNode(' ' + message.text));
        item.appendChild(text);
        var dismiss = element('button', 'clinic-msg-dismiss-btn', '\u00d7');
        dismiss.type = 'button';
        dismiss.setAttribute('aria-label', label('dismiss', 'Dismiss'));
        item.appendChild(dismiss);
        banner.appendChild(item);
        bind(item);
      });
      if (answer.failed) {
        var failed = element('div', 'clinic-message-item sw-clinic-messages-failed',
          label('clinicMessagesFailed', 'Clinic messages could not be loaded.'));
        failed.setAttribute('role', 'alert');
        banner.appendChild(failed);
      }
      update();
    }
    Array.prototype.forEach.call(banner.querySelectorAll('.clinic-message-item[data-dismiss-key]'), bind);
    update();
    return {show: show};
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
   * have been applied all the same; a refusal (503, CARLOS not taking requests, or 429 included) was not. The selector keeps the choice for now and the caller is told the
   * outcome is unknown, since the old value may no longer be the server's. It is not sent again: by then a
   * newer choice, made in another tab, may stand. Nor is any choice after it sent from this page: the
   * lost one may still be on its way, and would undo a later one it overtook. Each is answered with the
   * same unknown outcome, until the page is loaded again.
   *
   * @param {function(Object): Promise} post sends one choice's fields and settles with the answer
   * @param {function(Object): boolean} lost whether a failure leaves the outcome unknown (api.unanswered)
   * @return {function(Object, Object, function(*), function(*, boolean)): Promise} submits fields for
   *     a selector (or none), calling the third argument with the answer, or the fourth with the
   *     failure and whether the outcome is unknown
   */
  function contextQueue(post, lost) {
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
    scheduleUrl: scheduleUrl,
    queryTail: queryTail,
    calendarPopupUrl: calendarPopupUrl,
    contextQueue: contextQueue,
    paintSite: paintSite,
    installClinicMessages: installClinicMessages,
    install: install
  };
});
