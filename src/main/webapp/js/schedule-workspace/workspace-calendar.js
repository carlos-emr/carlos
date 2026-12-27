/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the calendar and everything the user does with it.
 *
 * The page carries no appointment. This script reads the page settings, draws FullCalendar 7 in
 * the view the page opened in (day sheet, week, month or timeline), and loads each range it shows
 * from /schedule/workspace/events; the refresh timer reads /schedule/workspace/poll. Each answer
 * replaces the whole range (resources, appointments, template strips, shifts) in one batch, and an
 * answer that arrives after a newer request is dropped. Clicking an empty slot opens the booking
 * form under the template's booking rule, clicking the status icon moves the appointment to the
 * next status (/status), and dragging or resizing an appointment moves it (/move) after the
 * server's checks: a refused or failed move is put back where it was and said so. Every failure
 * becomes a notice above the calendar; none is only logged.
 */
(function (root) {
  'use strict';

  var SW = root.CarlosScheduleWorkspace || {};
  var api = SW.api;
  var render = SW.render;
  var toolbarModule = SW.toolbar;
  var syncModule = SW.sync;
  var quickSearchModule = SW.quickSearch;
  var shortcutsModule = SW.shortcuts;

  /** FullCalendar view for each workspace mode. */
  var VIEWS = {
    day: 'resourceTimeGridDay',
    week: 'timeGridWeek',
    month: 'dayGridMonth',
    timeline: 'resourceTimelineDay'
  };

  /** The warning that names a right the login lacks, not a source that could not be read. */
  var RIGHT_MISSING = 'preventionsHidden';

  /** Notices that clear themselves, after these milliseconds; the others stay until dismissed or replaced. */
  var TRANSIENT = {moved: 8000, notMoved: 8000, rangeLoading: 4000};

  /**
   * The narrowest a provider's day or a day of the week may be, in pixels: the name and the links of
   * a visit fit on its one line, as on the legacy page. Where the columns do not fit the window the
   * calendar scrolls sideways instead of cutting the links off.
   */
  var COLUMN_WIDTHS = {day: 300, week: 255};

  /** What a column needs besides for times of its own (schedule-workspace.css, .sw-slot-time). */
  var OWN_TIMES_WIDTH = 36;

  /** The room a scroll bar may take at the calendar's right edge, in pixels. */
  var SCROLLBAR = 17;

  /** What the last line of a visit may be cut by without losing anything that is read, in pixels. */
  var UNDER_LETTERS = 3;

  /** The edge around a visit that is shown whole (schedule-workspace.css, .sw-appt-open), in pixels. */
  var EDGE = 4;

  /** The top menu's counts are not read again within this many milliseconds, whatever loads. */
  var ALERTS_PAUSE = 15000;

  /** The background refresh runs at most this often, in seconds: a clinic's shorter interval is raised to it. */
  var SHORTEST_REFRESH = 10;

  /** Minutes as the HH:mm:ss FullCalendar takes for a length or a time of the day. */
  function clock(count) {
    return String(Math.floor(count / 60)).padStart(2, '0') + ':' + String(count % 60).padStart(2, '0') + ':00';
  }

  /** The longest step of the time axis, in minutes. */
  var LONGEST_STEP = 240;

  function minutes(count) {
    return clock(Math.max(1, Math.min(LONGEST_STEP, Number(count) || 15)));
  }

  function hour(value, fallback) {
    var number = Number(value);
    if (!isFinite(number) || number < 0 || number > 24) {
      number = fallback;
    }
    return String(number).padStart(2, '0') + ':00:00';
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

  /** Stores a value; answers whether it was stored (private browsing or a full store refuses). */
  function writeStorage(name, key, value) {
    try {
      root[name].setItem(key, value);
      return true;
    } catch (unavailable) {
      return false;
    }
  }

  function start() {
    var doc = root.document;
    var config;
    var host = doc.getElementById('sw-calendar');
    var notices = doc.getElementById('sw-notices');
    try {
      config = api.readConfig(doc);
    } catch (broken) {
      showFatal(doc, notices, 'The schedule settings could not be read. Reload the page.');
      return;
    }
    function label(key, fallback) {
      return api.label(config, key, fallback);
    }
    if (typeof root.FullCalendar === 'undefined' || !root.FullCalendar.Calendar) {
      showFatal(doc, notices, label('loadFailed', 'The schedule could not be loaded.'));
      return;
    }

    var ctx = config.contextPath || '';
    var pageAddress = new URL(root.location.href);
    var extra = [];
    ['scheduleNav', 'record', 'module'].forEach(function (name) {
      var value = pageAddress.searchParams.get(name);
      if (value !== null && /^[A-Za-z0-9._-]{1,64}$/.test(value)) {
        extra.push([name, value]);
      }
    });

    var state = {
      mode: VIEWS[config.mode] ? config.mode : 'day',
      date: config.date,
      zoomProvider: config.zoomProvider || null,
      zoomName: config.zoomProviderName || '',
      weekProvider: config.weekProvider || null,
      viewAll: !!config.viewAll,
      allProviders: !!config.allProviders,
      hideCancelled: readStorage('localStorage', 'hideCancelled') === 'true',
      extra: extra
    };
    state.date = weekDate(state.date, state.mode);
    var range = null;
    // The request the range on screen answers (rangeParameters as JSON). Booking reads the
    // range's templates, so it waits until the range of the view now shown has arrived.
    var rangeKey = null;
    // The load Today started and the date it went to, until that load brings the server's today.
    var todayCheck = null;
    var resourcesKey = '';
    var slotKey = '';
    var sequence = 0;
    var inFlight = null;
    var busy = 0;
    // The view on the screen waits for a drag or a move before it can be read: shown as loading.
    var waiting = false;
    var alertsRead = 0;
    // A drag or resize in progress, and moves the server has not answered yet. While either is
    // non-zero the event sources must not be replaced: FullCalendar's revert() and the drop it is
    // finishing hold the instances on the screen, and a replacement would leave a stale copy
    // beside the reverted one. A load asked for meanwhile runs once both are back to zero.
    var activeDrags = 0;
    var pendingMoves = 0;
    // The mouse button (or a finger) is down on the calendar. FullCalendar copies what it needs to undo a
    // drag when the button goes down, and reports the drag only once the pointer has travelled a few
    // pixels: nothing may be replaced in between either.
    var pressed = false;
    // What late answers would do under the pointer (whenStill), in order.
    var held = [];
    // How far the clinic's clock is ahead of this computer's, which may be wrong or in another time zone:
    // the line for the current time is the clinic's, as on the legacy page. Until the clinic's time is
    // known, this computer's.
    var clockAhead = -new Date().getTimezoneOffset() * 60000;
    followClock(config.now);
    // Counts the views opened (day, week, month, timeline): a move answered after another was opened
    // is not undone there.
    var viewsShown = 0;
    // Appointments whose move the server has not answered: held where they were dropped, so a
    // second drag cannot start from a position the first move's revert would undo.
    var moving = {};
    // Appointments whose status was just changed: held until a range brings their new version. UNANSWERED
    // marks one whose change was never answered: until then nobody knows whether it was stored.
    var outdated = {};
    var UNANSWERED = 'unanswered';
    // Appointments moved, or perhaps moved, since the range was read, each with the kinds of its links that
    // still say the date, time or provider it had (ScheduleAppointmentComposer.links).
    var staleMovedLinks = {};
    // Of those, the ones whose move was never answered, each with the version it was sent for: a read that
    // still has that version may be older than a move the server is about to store.
    var unconfirmed = {};
    var pendingReload = false;
    // A reason or cancelled-visibility change made during a drag or a move, drawn once it settles.
    var pendingRedraw = false;
    // The server refused the view while a drag or a move held it: its visits go once that settles.
    var refusedView = false;
    // A change above the calendar asked for meanwhile: it would move the grid from under the pointer.
    var heldLayout = null;
    var stopped = false;
    var pollTimer = null;
    var shownNotices = {};
    var latestNotice = null;
    // How the page is to be opened again (leaveFor), and the notice of a failed change to be read first.
    var leaving = null;
    var unread = null;
    // Reading again does not give the login a right, so closing that notice settles it for this page.
    var rightsNoticeClosed = false;

    // ---------------------------------------------------------------- notices

    function notice(kind, options) {
      options = options || {};
      var existing = shownNotices[kind];
      if (existing && existing.parentNode) {
        existing.parentNode.removeChild(existing);
      }
      var node = doc.createElement('div');
      node.className = 'sw-notice sw-notice-' + (options.level || 'error');
      node.setAttribute('role', options.level === 'info' || options.level === 'success' ? 'status' : 'alert');
      node.setAttribute('data-sw-notice', kind);
      var text = doc.createElement('span');
      text.className = 'sw-notice-text';
      text.textContent = options.text || label(kind, kind);
      node.appendChild(text);
      (options.actions || []).forEach(function (action) {
        node.appendChild(noticeAction(kind, action));
      });
      var close = doc.createElement('button');
      close.type = 'button';
      close.className = 'sw-notice-close';
      close.setAttribute('aria-label', label('dismiss', 'Dismiss'));
      close.textContent = '\u00d7';
      close.addEventListener('click', function () {
        clearNotice(kind);
        if (!leaveIfDue() && options.closed) {
          options.closed();
        }
      });
      node.appendChild(close);
      notices.appendChild(node);
      shownNotices[kind] = node;
      latestNotice = kind;
      if (kind === unread) {
        // Shown again while the page waits for it: the way on goes with it.
        offerLeaving();
      }
      if (TRANSIENT[kind]) {
        root.setTimeout(function () {
          if (shownNotices[kind] === node) {
            clearNotice(kind);
          }
        }, TRANSIENT[kind]);
      }
    }

    /** A notice's button, or its link for an action with an address. */
    function noticeAction(kind, action) {
      var button = doc.createElement(action.href ? 'a' : 'button');
      button.className = 'sw-notice-action';
      button.textContent = action.label;
      if (action.href) {
        button.href = action.href;
      } else {
        button.type = 'button';
        button.addEventListener('click', function () {
          clearNotice(kind);
          action.run();
        });
      }
      return button;
    }

    function clearNotice(kind) {
      var node = shownNotices[kind];
      if (node && node.parentNode) {
        node.parentNode.removeChild(node);
      }
      delete shownNotices[kind];
      if (kind === unread) {
        unread = null;
      }
    }

    // The notices lie over the calendar's last rows, so that one that comes or goes moves nothing under
    // the pointer. A drag that starts on the calendar goes on beneath them until it is let go.
    host.addEventListener('pointerdown', function (event) {
      if (event.isPrimary && event.button === 0) {
        pressed = true;
        notices.setAttribute('data-sw-under', 'true');
      }
    }, true);
    doc.addEventListener('pointerup', letGo, true);
    doc.addEventListener('pointercancel', letGo, true);
    // Let go where the page did not see it: outside the window, on a scrollbar, over a menu.
    doc.addEventListener('pointermove', function (event) {
      if (event.pointerType === 'mouse' && event.buttons === 0) {
        letGo();
      }
    }, true);

    /**
     * FullCalendar 7.2 gives up a touch that begins on a visit or a shift, and goes on taking a finger to be
     * on the calendar (PointerDragging.cancel leaves isTouchDragging set): on a computer with a mouse too,
     * a click on a free time then booked nothing. So a second touch follows, at the same place, on what lies
     * under the visit. It ends as a touch should. It counts as one that scrolled, which books nothing, and
     * nothing around the calendar takes it for a touch.
     */
    var touched = null;

    root.addEventListener('touchstart', function (event) {
      var finger = event.touches.length === 1 && event.touches[0];
      if (finger) {
        // Where the touch began, not where its element is now: a visit a finger has selected before is
        // lifted, and so drawn again, before the window hears of the touch.
        var path = event.composedPath();
        var inside = path.slice(0, Math.max(0, path.indexOf(host)));
        var visit = inside.filter(function (element) {
          return element.classList.contains('sw-event-appointment') || element.classList.contains('sw-event-shift');
        })[0];
        touched = visit ? {under: inside.slice(inside.indexOf(visit) + 1), pageX: finger.pageX, pageY: finger.pageY} : null;
      }
      if (touched) {
        // On the element itself, for the same reason: nothing around the old one hears of it any more.
        event.target.addEventListener('touchmove', holdStill, {passive: false});
        event.target.addEventListener('touchend', endTouch);
        event.target.addEventListener('touchcancel', endTouch);
      }
    }, {passive: true});

    /** For FullCalendar, which would keep the browser from scrolling the calendar under a drag, but on the window. */
    function holdStill(event) {
      if (activeDrags > 0 && event.cancelable) {
        event.preventDefault();
      }
    }

    function endTouch(event) {
      var first = touched;
      if (!first || event.touches.length) {
        return;
      }
      touched = null;
      var under = first.under.filter(function (element) {
        return host.contains(element);
      })[0];
      if (!under) {
        return;
      }
      ['touchstart', 'scroll', 'touchend'].forEach(function (type) {
        // As in a browser, a scroll does not bubble. FullCalendar listens for it on the way down.
        var second = new root.Event(type, {bubbles: type !== 'scroll'});
        second.pageX = first.pageX;
        second.pageY = first.pageY;
        host.addEventListener(type, keepInside);
        under.dispatchEvent(second);
        host.removeEventListener(type, keepInside);
      });
    }

    function keepInside(event) {
      event.stopPropagation();
    }

    function letGo() {
      if (pressed) {
        pressed = false;
        notices.removeAttribute('data-sw-under');
        release();
      }
    }

    /**
     * Leaves for the sign-out page, as the legacy schedule's refresh does: it signs out the other windows
     * too, and ends a session the server still holds past its inactivity limit. Staying would leave the
     * patients readable where somebody has walked away. The notice is said until that page is here.
     */
    function sessionEnded() {
      stopped = true;
      leaving = null;
      stopPolling();
      endWait();
      var signOut = ctx + '/logoutPage';
      notice('sessionExpired', {actions: [{label: label('signIn', 'Sign in again'), href: signOut}]});
      root.location.href = signOut;
    }

    /** Turns a failed request into the notice that says what happened. */
    function report(failure, action) {
      if (!failure || failure.name === 'AbortError') {
        return;
      }
      var kind = failure.kind || 'failed';
      if (kind === 'session') {
        sessionEnded();
        return;
      }
      if (kind === 'csrf') {
        notice('csrfFailed', {actions: [{label: label('reload', 'Reload page'), run: goOn}]});
        return;
      }
      if (action === 'load' && kind !== 'forbidden') {
        // Never by loading again, whatever the kind: a read that is not found (CARLOS starting up,
        // or a version without this page) would be asked again at once, without end.
        notice(kind === 'network' ? 'networkError' : 'loadFailed', {actions: [{label: label('retry', 'Retry'), run: load}]});
        return;
      }
      if ((action === 'move' || action === 'status') && api.unanswered(failure)) {
        // It may have been stored. This stays until it is dismissed: the read that follows shows
        // what the server has, not what became of the change.
        if (action === 'move') {
          moveUnknown();
        } else {
          notice('statusUnknown', {level: 'warning'});
        }
        return;
      }
      if (kind === 'network') {
        notice('networkError');
        return;
      }
      if (kind === 'stale') {
        notice('stale', {level: 'warning'});
        load();
        return;
      }
      if (kind === 'forbidden') {
        notice('forbidden');
        return;
      }
      if (kind === 'notFound') {
        notice('notFound', {level: 'warning'});
        load();
        return;
      }
      if (action === 'status') {
        notice(kind === 'invalid' ? 'invalidTransition' : 'statusFailed', {level: kind === 'invalid' ? 'warning' : 'error'});
        load();
        return;
      }
      if (action === 'move') {
        var token = failure.error === 'templateSameDay' ? 'sameDay'
          : failure.error === 'templateSameWeek' ? 'sameWeek'
            : failure.error === 'crossesMidnight' ? 'crossesMidnight'
              : failure.error === 'siteMismatch' ? 'siteMismatch' : 'moveFailed';
        notice(token, {level: token === 'moveFailed' ? 'error' : 'warning'});
        return;
      }
      if (action === 'context') {
        notice('contextFailed');
        return;
      }
      notice('networkError');
    }

    /** Says that a move may not have been stored; closed once the visit has been looked at, it reads it again. */
    function moveUnknown() {
      notice('moveUnknown', {level: 'warning', closed: function () {
        if (Object.keys(unconfirmed).length) {
          // Read again now that it has been looked at, and held until then.
          Object.keys(unconfirmed).forEach(function (id) {
            outdated[id] = UNANSWERED;
          });
          unconfirmed = {};
          load();
        }
      }});
    }

    function reloadPage() {
      root.location.reload();
    }

    /** Opens the view shown now again from the server: its settings, selectors and messages. */
    function reopenPage() {
      root.location.href = toolbarModule.workspaceUrl(ctx, state);
    }

    /**
     * Opens the page again (another site, saved preferences) once nothing on it is held or waits for the
     * server's answer, and the notice of a move or a status change that failed meanwhile has been closed:
     * leaving at once would take the refusal, or the question, with it. Opening the page for saved
     * preferences covers another site too, so nothing takes its place.
     */
    function leaveFor(open, saved) {
      if (!leaving || saved) {
        leaving = open;
      }
      offerLeaving();
      leaveIfDue();
    }

    /** Leaves the page if it is to be opened again and nothing on it waits any more. Returns whether it did. */
    function leaveIfDue() {
      if (!leaving || unread || contextPending || interacting() || Object.keys(statusPending).length) {
        return false;
      }
      var open = leaving;
      leaving = null;
      open();
      return true;
    }

    /** Says what became of a move or a status change that failed. It is read before the page is opened again. */
    function reportChange(failure, action) {
      latestNotice = null;
      report(failure, action);
      if (latestNotice && !stopped && (leaving || contextPending)) {
        unread = latestNotice;
        offerLeaving();
      }
    }

    /** Adds the way on to the notice the page waits for, unless it has one. */
    function offerLeaving() {
      var node = shownNotices[unread];
      if (leaving && node && unread !== 'csrfFailed' && !node.getAttribute('data-sw-leaving')) {
        node.setAttribute('data-sw-leaving', 'true');
        node.insertBefore(noticeAction(unread, {label: label('reload', 'Reload page'), run: goOn}), node.lastChild);
      }
    }

    /** A notice's Reload page button: the page as it is to be opened next, once nothing on it waits, else this one. */
    function goOn() {
      unread = null;
      if (leaving) {
        leaveIfDue();
      } else {
        reloadPage();
      }
    }

    /**
     * After another site, and the way back from a group or site choice that was never answered: every
     * provider of the view the server has now. This page's own address may name the site from before the
     * choice, which would undo it, or a provider the new view does not offer, which would be refused.
     */
    function openServerView() {
      state.zoomProvider = null;
      state.weekProvider = null;
      if (state.mode === 'week') {
        state.mode = 'day';
      }
      reopenPage();
    }

    // ----------------------------------------------------------- popups, sync

    var sync = syncModule.install({
      config: config,
      refresh: refresh,
      reloadPage: function () {
        // refresh1(), after the preferences or the provider finder have saved something: the
        // schedule is opened again for the same view, in whichever page the preference now names,
        // and a zoomed view is left, as on the legacy page.
        leaveFor(function () {
          state.zoomProvider = null;
          root.location.href = toolbarModule.scheduleUrl(ctx, state);
        }, true);
      },
      notify: function (kind) {
        notice(kind, {level: 'warning'});
      },
      clear: clearNotice
    });

    /**
     * The top menu's Schedule tab while the page was opened with every provider shown. From another
     * view it goes back to the day sheet; on the day sheet it switches between every provider and
     * the scheduled ones, as the legacy page's reloads do (syncMenu keeps its key in step).
     */
    root.review = function (key) {
      whenStill(function () {
        if (state.mode !== 'day' && allowed('day')) {
          changeMode('day');
          return;
        }
        setViewAll(String(key) === '1');
      });
    };

    function syncMenu() {
      var tab = doc.querySelector('[data-menu-action="review"]');
      if (tab) {
        tab.setAttribute('data-review-key', state.viewAll ? '0' : '1');
      }
    }

    // The links whose pages ask the session which visit their patient was opened for.
    var VISIT_LINKS = ['encounter', 'master', 'rx'];

    // The server compares click numbers per patient and page, even if a timed-out POST reaches it late.
    var visitPage = Array.from(root.crypto.getRandomValues(new Uint32Array(4)), function (word) {
      return word.toString(16).padStart(8, '0');
    }).join('');
    var storedVisit = null;
    var storesAsked = 0;

    function storeVisit(appointment) {
      // A patient has one current visit across all windows. Clicking back to an earlier visit
      // must start a fresh store, even if its original request is still outstanding.
      Object.keys(openingVisit).forEach(function (key) {
        var pending = openingVisit[key].appointment;
        if (appointment.demographicNo && pending.demographicNo === appointment.demographicNo
            && pending.appointmentNo !== appointment.appointmentNo) {
          delete openingVisit[key];
        }
      });
      markOpening();
      var asked = ++storesAsked;
      storedVisit = null;
      return api.postForm(ctx + '/provider/ViewStoreApptInSession', {
        appointment_no: appointment.appointmentNo, visitPage: visitPage, visitSequence: asked
      }).then(function () {
        if (asked === storesAsked) {
          storedVisit = appointment.appointmentNo;
        }
      });
    }

    /** A visit's link as the schedule has it now, or null when it has it no more: it may have been read again since. */
    function linkNow(link, appointment) {
      var now = ((range && range.appointments) || []).filter(function (visit) {
        return visit.id === appointment.id;
      })[0];
      return !now ? link : (now.links || []).filter(function (other) {
        return other && other.kind === link.kind;
      })[0] || null;
    }

    // Those waiting for the server, so that a double click opens one window: by visit and link, the window
    // that every visit's link of that kind opens in, or null for a tab of its own. Only the latest click for
    // a window opens there: an answer that came late would put its patient over the one chosen since.
    var openingVisit = {};
    var latestInWindow = {};

    function isOpening(key) {
      var pending = openingVisit[key];
      return pending && (pending.windowName === null || latestInWindow[pending.windowName] === key);
    }

    /** Says on the links of the visits given, or of all on the calendar, which of them are on their way. */
    function markOpening(visits) {
      Array.prototype.forEach.call(visits || host.querySelectorAll('[data-sw-appointment]'), function (visit) {
        render.showOpening(doc, visit, label('opening', 'Opening'), function (kind) {
          return isOpening(visit.getAttribute('data-sw-appointment') + ' ' + kind);
        });
      });
    }

    /**
     * Opens a chart, master record or prescription page once the server has stored which visit it is
     * for (/provider/ViewStoreApptInSession). Health Tracker saves to that visit and the prescription
     * page takes its site from it: opened sooner, or after a failure, they would find the visit that
     * the same patient was opened for before. So a failure opens nothing, and its notice says why.
     *
     * @param {function(Object)} open opens the link it is given, and answers the window or null
     * @param {?string} windowName the window it opens in, or null for a tab of its own
     */
    function openForVisit(link, appointment, open, windowName) {
      var key = appointment.id + ' ' + link.kind;
      var waits = openingVisit[key];
      var entry = waits || {appointment: appointment, windowName: windowName};
      openingVisit[key] = entry;
      if (entry.windowName !== null) {
        latestInWindow[entry.windowName] = key;
      }
      if (waits) {
        markOpening();
        return;
      }
      clearNotice('windowBlocked');
      function show() {
        clearNotice('windowBlocked');
        // The visit may have been moved, or read again, during the wait.
        var now = linkNow(link, appointment);
        if (heldLink(link, appointment)) {
          sayHeld(appointment);
        } else if (!now) {
          notice('stale', {level: 'warning'});
        } else if (!open(now)) {
          // The answer took longer than the browser counts a click. On the button, it is one again.
          notice('windowBlocked', {actions: [{label: label('retry', 'Retry'), run: function () {
            if (storedVisit === appointment.appointmentNo) {
              show();
            } else {
              openForVisit(link, appointment, open, windowName);
            }
          }}]});
        }
      }
      /** Ends the wait. Returns whether the chart is still wanted. */
      function answered() {
        if (openingVisit[key] !== entry) {
          return false;
        }
        var wanted = isOpening(key);
        delete openingVisit[key];
        markOpening();
        return wanted;
      }
      storeVisit(appointment).then(function () {
        if (answered()) {
          show();
        }
      }).catch(function (failure) {
        if (answered() || failure && failure.kind === 'session') {
          report(failure, 'link');
        }
      });
    }

    /**
     * POSTs a link's parameters to a window, as the legacy postViaForm does: a named one, or a new
     * tab for a login that opens tabs. The window is opened here, inside the click: once the token
     * has been waited for, a browser may no longer count an opening as the user's and block it.
     */
    function postToWindow(url, windowName, height, width) {
      clearNotice('unbillBlocked');
      var tab = sync.mode() === 'tab';
      var target = tab ? windowName + '-' + Date.now() : windowName;
      var opened = tab ? root.open('', target)
        : root.open('', target, syncModule.features(height || 700, width || 720));
      if (!opened) {
        // The question before it may have been open for longer than the browser counts a click.
        notice('unbillBlocked', {actions: [{label: label('retry', 'Retry'), run: function () {
          postToWindow(url, windowName, height, width);
        }}]});
        return;
      }
      api.csrfToken().then(function (token) {
        var parts = url.split('?');
        var form = doc.createElement('form');
        form.method = 'post';
        form.action = parts[0];
        form.target = target;
        new URLSearchParams(parts[1] || '').forEach(function (value, name) {
          var input = doc.createElement('input');
          input.type = 'hidden';
          input.name = name;
          input.value = value;
          form.appendChild(input);
        });
        var csrf = doc.createElement('input');
        csrf.type = 'hidden';
        csrf.name = 'CSRF-TOKEN';
        csrf.value = token;
        form.appendChild(csrf);
        doc.body.appendChild(form);
        form.submit();
        doc.body.removeChild(form);
      }).catch(function (failure) {
        // Nothing was sent: do not leave the empty window behind.
        if (!opened.closed) {
          opened.close();
        }
        report(failure, 'link');
      });
    }

    /**
     * The same for a link opened by hand: the tab of a middle click waits as the click's window does. The
     * browser's menu opens its choice without asking the page, so the visit is stored when the menu comes up.
     *
     * @returns {boolean} whether the page opens the link itself
     */
    function openedByHand(link, appointment, event) {
      var middle = event.type === 'auxclick' && event.button === 1;
      if (VISIT_LINKS.indexOf(link.kind) < 0 || !middle && event.type !== 'contextmenu') {
        return false;
      }
      if (middle) {
        openForVisit(link, appointment, function (now) {
          return sync.openTab(now.url);
        }, null);
      } else {
        storeVisit(appointment).catch(function (failure) {
          report(failure, 'link');
        });
      }
      return middle;
    }

    /** Whether a visit's link names a time or a provider that a move not yet read back may have changed. */
    function heldLink(link, appointment) {
      return (moving[appointment.id] || staleMovedLinks[appointment.id] || []).indexOf(link.kind) >= 0;
    }

    /** Says why such a link does not open yet, and reads the schedule if that is all it waits for. */
    function sayHeld(appointment) {
      if (unconfirmed[appointment.id]) {
        // A read does not bring these back: they wait for the move's outcome to be looked at.
        moveUnknown();
        return;
      }
      notice('rangeLoading', {level: 'info'});
      if (!inFlight) {
        load();
      }
    }

    /** Opens a link from a cell or a header the way the legacy page opens it. */
    function openLink(link, appointment) {
      if (!render.openable(link, ctx, root.location.href)) {
        return;
      }
      if (appointment && heldLink(link, appointment)) {
        sayHeld(appointment);
        return;
      }
      var height = link.height || 700;
      var width = link.width || 1024;
      if (link.window === '_self') {
        root.location.href = link.url;
        return;
      }
      if (link.kind === 'unbill') {
        if (root.confirm(label('onUnbilled', 'Are you sure you want to unbill this appointment?'))) {
          postToWindow(link.url, link.window || 'unbilled', height, width);
        }
        return;
      }
      var windowName = link.window || (link.width ? 'apptProvider' : 'apptProviderSearch');
      function open(now) {
        return link.kind === 'encounter' && sync.mode() === 'tab' ? sync.openTab(now.url)
          : sync.openWindow(height, width, now.url, windowName);
      }
      if (appointment && VISIT_LINKS.indexOf(link.kind) >= 0) {
        openForVisit(link, appointment, open, sync.mode() === 'tab' ? null : windowName);
        return;
      }
      open(link);
    }

    // -------------------------------------------------------------- booking

    /**
     * Opens the booking form for a time that was looked up, or that another page left to be booked here.
     * No click comes right before it, so the browser may block the window: the button offered then is one.
     */
    function openBooking(url) {
      openForm(url, true);
    }

    /** Opens the booking form in a window of its own or in the one the next form takes over, or offers it under a button. */
    function openForm(url, ownWindow) {
      clearNotice('bookingBlocked');
      if (!(ownWindow ? root.popupPage(600, 860, url) : root.popupPage2(url, 'appointment', 600, 860))) {
        notice('bookingBlocked', {actions: [{label: label('openBooking', 'Open the appointment form'), run: function () {
          openForm(url, ownWindow);
        }}]});
      }
    }

    // The server writes a template's times to the second ("2026-12-21T09:00:00"), a clicked or
    // selected time is read to the minute. Compare minutes: as text, the longer form of a minute
    // sorts after the shorter one, and a slot would miss the template that starts with it.
    function minuteOf(time) {
      return String(time).slice(0, 16);
    }

    // Under receptionist_alt_view each provider's column has the slots of its own template, as on the
    // legacy day sheet: 10 minutes for one and 15 for the next. The time axis and FullCalendar's grid
    // are shared, so a click, a selection or a drop is brought to the slots of the column it is in.

    /** The slot length of a column on a date. */
    function columnSlot(resourceId, date) {
      var day = dayOf(resourceById(resourceId), date);
      return (day && day.slotMinutes) || (range && range.slotMinutes) || Number(config.everyMin) || 15;
    }

    /** Whether some column on the screen has slots other than the shared axis's. */
    function ownSlots() {
      return !!range && range.resources.some(function (resource) {
        return (resource.days || []).some(function (day) {
          return day.slotMinutes && day.slotMinutes !== range.axisMinutes;
        });
      });
    }

    /** The minutes every column's slots, counted from the first hour shown, can be placed on. */
    function snapMinutes() {
      var common = range.axisMinutes;
      range.resources.forEach(function (resource) {
        (resource.days || []).forEach(function (day) {
          var other = day.slotMinutes || common;
          while (other) {
            var rest = common % other;
            common = other;
            other = rest;
          }
        });
      });
      return common;
    }

    /**
     * Makes the hours shown a whole number of slots of the time axis. FullCalendar gives the last slot its
     * full size even when the hours end inside it. The day view then spreads the hours over that extra
     * height, so every visit is drawn below its time, more so later in the day, and a click past the end of
     * the hours has no answer. So the hours run to the end of the last slot. Where that would be past
     * midnight they stay, and the axis takes the longest step no longer than the slot that divides an hour,
     * as the hours shown start and end on one; each column then draws its own slots (ownSlots).
     */
    function fitAxis() {
      var first = render.clockMinute(range.slotMinTime);
      var axis = Math.min(LONGEST_STEP, range.slotMinutes);
      var end = first + Math.ceil((render.clockMinute(range.slotMaxTime) - first) / axis) * axis;
      if (end <= 1440) {
        range.slotMaxTime = clock(end);
      } else {
        axis = Math.min(60, axis);
        while (60 % axis) {
          axis--;
        }
      }
      range.axisMinutes = axis;
    }

    /**
     * A time brought to a column's slots, which start at the first hour shown: round is Math.floor
     * for the slot a time is in, Math.round for the nearest slot. Midnight ends the last slot, which can
     * then be shorter than the others. The day is the one the time belongs to, when not its own: that of
     * the start, for an end at midnight.
     */
    function toSlot(resourceId, date, round, day) {
      var on = day || date;
      var minute = date.getUTCHours() * 60 + date.getUTCMinutes();
      if (render.isoDate(date) > render.isoDate(on)) {
        minute = 1440;
      }
      var slot = columnSlot(resourceId, on);
      var first = render.clockMinute(range.slotMinTime);
      var from = first + Math.floor((minute - first) / slot) * slot;
      var length = Math.min(slot, 1440 - from) || slot;
      return new Date(Date.UTC(on.getUTCFullYear(), on.getUTCMonth(), on.getUTCDate(), 0,
        from + round((minute - from) / length) * length));
    }

    /** The slot of a column a visit dropped at a time starts in: the nearest one of that day. */
    function startSlot(resourceId, date) {
      var start = toSlot(resourceId, date, Math.round);
      return render.isoDate(start) === render.isoDate(date) ? start : toSlot(resourceId, date, Math.floor);
    }

    /** The template interval of a provider at a time, or null. */
    function templateAt(resourceId, date) {
      if (!range) {
        return null;
      }
      var at = render.isoMinute(date);
      for (var i = 0; i < range.templates.length; i++) {
        var template = range.templates[i];
        if (template.resourceId === resourceId && minuteOf(template.start) <= at && at < minuteOf(template.end)) {
          return template;
        }
      }
      return null;
    }

    /** Every template interval of a column that a booking from a time for some minutes touches. */
    function templatesIn(resourceId, date, minutes) {
      if (!range) {
        return [];
      }
      var from = render.isoMinute(date);
      var to = render.isoMinute(new Date(date.getTime() + minutes * 60000));
      return range.templates.filter(function (template) {
        return template.resourceId === resourceId && minuteOf(template.start) < to && from < minuteOf(template.end);
      });
    }

    /**
     * Opens the booking form for a slot, or for the time a drag selected, under the booking rule of
     * every template interval it touches: Day (today only) and Wk (within the week) refuse, Yes
     * (reserved) and Onc (on call, unless today) ask first. A click books one slot with the
     * template's own length, as the legacy day sheet does; a selection books the minutes selected.
     * Either starts and ends on the slots of the provider's own column.
     */
    function book(resourceId, date, selectedMinutes) {
      if (!config.canEdit || !resourceId) {
        return;
      }
      if (!range || rangeKey !== JSON.stringify(rangeParameters())) {
        // The range on screen is another view's, or this one's has not arrived (or failed): its
        // templates would book this slot without the rule, prompt or length that apply to it.
        notice('rangeLoading', {level: 'info'});
        return;
      }
      var slot = columnSlot(resourceId, date);
      if (selectedMinutes) {
        var until = toSlot(resourceId, new Date(date.getTime() + selectedMinutes * 60000 - 1), Math.floor);
        date = toSlot(resourceId, date, Math.floor);
        selectedMinutes = Math.round((until - date) / 60000) + slot;
        if (selectedMinutes === slot) {
          // Within one slot of a column whose slots are longer than the grid's steps: a click.
          selectedMinutes = 0;
        }
      } else {
        date = toSlot(resourceId, date, Math.floor);
      }
      var templates;
      var duration;
      var left = 1440 - (date.getUTCHours() * 60 + date.getUTCMinutes());
      if (selectedMinutes) {
        // Whole slots of the column can reach past midnight; the next day's rules are not this booking's.
        selectedMinutes = Math.min(selectedMinutes, left);
        templates = templatesIn(resourceId, date, selectedMinutes);
        duration = String(selectedMinutes);
      } else {
        var template = templateAt(resourceId, date);
        templates = template ? [template] : [];
        duration = template && template.duration ? String(template.duration) : '';
      }
      var length = selectedMinutes || Math.max(1, slot);
      if (Math.max(length, Number(duration)) > left) {
        // Midnight cuts the slot short: the form refuses a booking that ends on the next day.
        length = Math.min(length, left);
        duration = String(left);
      }
      var end = new Date(date.getTime() + (length - 1) * 60000);
      var query = new URLSearchParams();
      query.append('provider_no', resourceId);
      query.append('bFirstDisp', 'true');
      query.append('year', String(date.getUTCFullYear()));
      query.append('month', String(date.getUTCMonth() + 1));
      query.append('day', String(date.getUTCDate()));
      query.append('start_time', render.hhmm(date));
      query.append('end_time', render.hhmm(end));
      query.append('duration', duration);
      var url = ctx + '/appointment/addappointment?' + query.toString();
      var refusal = null;
      var questions = [];
      var ownWindow = false;
      function ask(question) {
        if (questions.indexOf(question) < 0) {
          questions.push(question);
        }
      }
      templates.forEach(function (template) {
        var rule = template.confirm;
        if (rule === 'Day' && !template.allowDay) {
          refusal = refusal || label('sameDay', 'This slot can only be booked on the same day.');
        } else if (rule === 'Wk' && !template.allowWeek) {
          refusal = refusal || label('sameWeek', 'This slot can only be booked within the same week.');
        } else if (rule === 'Yes') {
          ask(label('confirmBooking', 'This time slot is reserved. Book it anyway?'));
        } else if (rule === 'Onc' && !template.allowDay) {
          ask(label('confirmOnCall', 'This is an on-call slot. Book it anyway?'));
        }
        // The legacy sheet opens a reserved, same-day or on-call booking in a window of its own.
        ownWindow = ownWindow || rule === 'Yes' || rule === 'Day' || (rule === 'Onc' && !template.allowDay);
      });
      if (refusal) {
        root.alert(refusal);
        return;
      }
      // One prompt that names every reason to ask, as for a move.
      if (questions.length && !root.confirm(questions.join('\n\n'))) {
        return;
      }
      // Answering takes time, and a browser counts a click for a few seconds only: the window may be blocked.
      openForm(url, ownWindow);
    }

    // ----------------------------------------------------------- reasons

    // Choices made on this page that the browser would not store (private browsing, a full store):
    // they last for this page. A stored choice clears its entry, so another tab's change shows.
    var reasonOverrides = {};

    // The legacy page applies a stored choice (reason_<provider>) whatever the toggle setting.
    function reasonShown(resourceId) {
      if (Object.prototype.hasOwnProperty.call(reasonOverrides, resourceId)) {
        return reasonOverrides[resourceId];
      }
      var stored = readStorage('localStorage', 'reason_' + resourceId);
      if (stored === 'true' || stored === 'false') {
        return stored === 'true';
      }
      return !!config.showReasonDefault;
    }

    function setReasonShown(resourceId, shown) {
      if (writeStorage('localStorage', 'reason_' + resourceId, shown ? 'true' : 'false')) {
        delete reasonOverrides[resourceId];
      } else {
        reasonOverrides[resourceId] = shown;
      }
    }

    function toggleReason(resourceId) {
      setReasonShown(resourceId, !reasonShown(resourceId));
      redraw();
    }

    /** The minute of the day a time-axis slot starts at (FullCalendar gives it as a duration). */
    function slotMinute(arg) {
      if (arg && arg.time && typeof arg.time.milliseconds === 'number') {
        return Math.round(arg.time.milliseconds / 60000) % 1440;
      }
      return arg && arg.date ? arg.date.getUTCHours() * 60 + arg.date.getUTCMinutes() : 0;
    }

    /** The legacy month sheet's week numbers: the rows of the month shown, from 1. */
    function monthRow(date) {
      var first = calendar && calendar.view ? calendar.view.activeStart : date;
      return Math.round((date - first) / (7 * 86400000)) + 1;
    }

    /** The providers whose appointments are on the screen. */
    function shownProviders() {
      if (state.mode === 'week') {
        return state.weekProvider ? [state.weekProvider] : [];
      }
      if (state.mode === 'month' || !range) {
        return [];
      }
      return range.resources.map(function (resource) {
        return resource.id;
      });
    }

    /** "*": hides every shown provider's reasons when any is shown, else shows them all. */
    function toggleShownReasons() {
      var providers = shownProviders();
      if (!providers.length) {
        return;
      }
      var show = !providers.some(reasonShown);
      providers.forEach(function (providerNo) {
        setReasonShown(providerNo, show);
      });
      redraw();
    }

    // ------------------------------------------------------------ status

    // Appointments whose status change the server has not answered yet: a second click (a double
    // click) would send the same change again and come back 409, read as someone else's edit.
    var statusPending = {};

    /**
     * Whether an appointment has a change the server has not answered, or one that has not been read back:
     * the next change would be sent with its old version and provider, and refused as someone else's.
     */
    function waitsForServer(appointment) {
      return !!(statusPending[String(appointment.appointmentNo)] || moving[appointment.id] || outdated[appointment.id]);
    }

    function changeStatus(appointment) {
      if (!config.canEdit || !appointment.nextStatus) {
        return;
      }
      var key = String(appointment.appointmentNo);
      if (waitsForServer(appointment)) {
        return;
      }
      statusPending[key] = true;
      api.postForm(ctx + '/schedule/workspace/status', {
        appointmentNo: appointment.appointmentNo,
        editVersion: appointment.editVersion,
        providerNo: appointment.resourceId,
        currentStatus: appointment.status,
        nextStatus: appointment.nextStatus
      }).then(function (answer) {
        delete statusPending[key];
        // The version drawn is no longer the stored one: until the schedule has been read again,
        // another click or a drag of this appointment would come back as someone else's change.
        appointment.status = answer && answer.status ? answer.status : appointment.status;
        appointment.nextStatus = null;
        outdated[appointment.id] = true;
        if (!leaveIfDue()) {
          load();
        }
      }).catch(function (failure) {
        delete statusPending[key];
        reportChange(failure, 'status');
        if (api.unanswered(failure)) {
          // The status drawn may no longer be the stored one: hold the appointment until it is read.
          appointment.nextStatus = null;
          outdated[appointment.id] = UNANSWERED;
          load();
        }
      });
    }

    // -------------------------------------------------------------- moves

    function moveEnd(event, appointment) {
      if (event.end) {
        return event.end;
      }
      var length = render.wallTime(appointment.end) - render.wallTime(appointment.start);
      return new Date(event.start.getTime() + Math.max(length, 60000));
    }

    /** Leaves the links of some kinds out of a visit, whose addresses may name a time or provider it no longer has. */
    function withoutLinks(appointment, kinds) {
      if (Array.isArray(appointment.links)) {
        appointment.links = appointment.links.filter(function (link) {
          return !link || kinds.indexOf(link.kind) < 0;
        });
      }
      staleMovedLinks[appointment.id] = kinds;
    }

    /**
     * After a read, for the moves that were never answered: a visit with another version has been read
     * since its move was stored (or someone else changed it), and one that still has the version the move
     * was sent for may yet be moved, so its links go on waiting until the notice is closed.
     */
    function holdUnconfirmed() {
      range.appointments.forEach(function (appointment) {
        var sent = unconfirmed[appointment.id];
        if (sent && sent.version !== appointment.editVersion) {
          delete unconfirmed[appointment.id];
        } else if (sent) {
          withoutLinks(appointment, sent.kinds);
        }
      });
    }

    function confirmText(tokens) {
      return tokens.map(function (token) {
        return label(token, token);
      }).join('\n\n');
    }

    /** Where a move puts a visit, in words: a drop on the wrong column looks right at a glance. */
    function placeName(resourceId, begins, ends) {
      var provider = resourceById(resourceId);
      return (provider ? provider.title + ', ' : '') + render.isoDate(begins) + ' ' + render.hhmm(begins)
        + '\u2013' + render.hhmm(ends);
    }

    /** Asks about one move, naming the visit and the place it would go to. */
    function askAbout(appointment, place, question) {
      return root.confirm(render.fullName(appointment) + ' \u2014 ' + place + '\n\n' + question);
    }

    // The drag under way or the last one, and whether FullCalendar has reported it as a move.
    var lastDrag = {};

    /** Whether the pointer was let go on the visit itself, which is where it was held or put back. */
    function onItself(appointment, event) {
      var point = event.changedTouches ? event.changedTouches[0] : event;
      return drawnVisit(appointment.id).some(function (visit) {
        var box = visit.getBoundingClientRect();
        return point.clientX >= box.left && point.clientX <= box.right && point.clientY >= box.top && point.clientY <= box.bottom;
      });
    }

    /**
     * Says that a visit let go elsewhere was not moved: FullCalendar puts it back without a word when
     * the pointer is not over a time, or when the visit takes no change now (eventAllow).
     */
    function sayNotMoved(appointment, event) {
      if (onItself(appointment, event)) {
        return;
      }
      if (waitsForServer(appointment)) {
        sayHeld(appointment);
      } else {
        notice('notMoved', {level: 'info', text: label('notMoved',
          'The appointment was not moved. Let it go over a time on the schedule.')});
      }
    }

    function move(info) {
      lastDrag.moved = true;
      var event = info.event;
      var appointment = event.extendedProps.sw;
      var target = info.newResource ? info.newResource.id : appointment.resourceId;
      var begins = event.start;
      var ends = moveEnd(event, appointment);
      if (ownSlots()) {
        // Dropped on the grid the columns share: the nearest slot of the column it is in now.
        if (info.endDelta) {
          ends = toSlot(target, ends, Math.round, begins);
          if (ends <= begins) {
            ends = new Date(Math.min(begins.getTime() + columnSlot(target, begins) * 60000,
              Date.UTC(begins.getUTCFullYear(), begins.getUTCMonth(), begins.getUTCDate() + 1)));
          }
        } else {
          var length = ends - begins;
          begins = startSlot(target, begins);
          ends = new Date(begins.getTime() + length);
        }
        if (target === appointment.resourceId && render.isoMinute(begins) === appointment.start.slice(0, 16)
            && render.isoMinute(ends) === appointment.end.slice(0, 16)) {
          info.revert();
          return;
        }
        // Drawn where it is asked to go, not where it was let go, whatever the next read does.
        event.setDates(begins, ends);
      }
      var place = placeName(target, begins, ends);
      if (config.confirmRiskyDrag) {
        if (appointment.billed
            && !askAbout(appointment, place, label('confirmMoveBilled', 'This appointment is billed. Move it anyway?'))) {
          info.revert();
          return;
        }
        if (target !== appointment.resourceId
            && !askAbout(appointment, place, label('confirmMoveProvider', 'Move this appointment to another provider?'))) {
          info.revert();
          return;
        }
      }
      var fields = {
        appointmentNo: appointment.appointmentNo,
        editVersion: appointment.editVersion,
        providerNo: target,
        start: render.isoMinute(begins),
        end: render.isoMinute(ends)
      };
      var shownOn = viewsShown;
      // The links whose address says when the visit is and, if it changes provider, with whom. The edit
      // link says neither: its form reads the stored record. Added to those an earlier move left stale.
      var staleKinds = (staleMovedLinks[appointment.id] || []).concat('encounter', 'billing',
        target === appointment.resourceId ? [] : ['master', 'form']);
      pendingMoves++;
      moving[appointment.id] = staleKinds;
      send([]);

      // Puts the appointment back where it was, unless another view has been opened meanwhile:
      // FullCalendar would then add the old view's copy of it to the new one. That view is read
      // once the move is over in any case (settled moves let its waiting load run).
      function revert() {
        // The appointment leaves from under the pointer, which reports no leave: its tooltip would
        // stay on the page.
        hideTooltip();
        if (shownOn === viewsShown) {
          info.revert();
        } else {
          pendingReload = true;
        }
      }

      function settled() {
        pendingMoves = Math.max(0, pendingMoves - 1);
        delete moving[appointment.id];
      }

      /** Stored inclusive time range matching ScheduleAppointmentComposer.range ("9:00-9:14"). */
      function movedTimeRange(start, end) {
        var inclusiveEnd = end.getTime() > start.getTime() ? new Date(end.getTime() - 60000) : start;
        return start.getUTCHours() + ':' + String(start.getUTCMinutes()).padStart(2, '0') + '-'
          + inclusiveEnd.getUTCHours() + ':' + String(inclusiveEnd.getUTCMinutes()).padStart(2, '0');
      }

      /** Takes the stale links away until the range is read again, whether or not the visit is drawn anew. */
      function holdStaleLinks() {
        withoutLinks(appointment, staleKinds);
        syncMovedDom(appointment);
      }

      /** Updates the mounted cell's spoken time and disables its stale links until reload. */
      function syncMovedDom(movedAppointment) {
        drawnVisit(movedAppointment.id).forEach(function (visit) {
          Array.prototype.forEach.call(visit.querySelectorAll('[data-sw-spoken]'), function (node) {
            node.textContent = render.spokenText(movedAppointment);
          });
          Array.prototype.forEach.call(visit.querySelectorAll('[data-sw-control]'), function (node) {
            var control = node.getAttribute('data-sw-control') || '';
            if (staleKinds.indexOf(control.split(' ')[0]) >= 0) {
              node.removeAttribute('href');
              if (Object.prototype.hasOwnProperty.call(node, 'href')) {
                delete node.href;
              }
              node.setAttribute('aria-disabled', 'true');
              node.classList.add('sw-link-disabled');
            }
          });
        });
      }

      // The server names what needs confirming (a Yes or on-call template code, an overlap) and
      // accepts the move only when every one of those codes comes back. Ask only about codes not
      // yet confirmed: a code that appears between the first answer and the second (an overlap
      // after a template prompt) is asked about on its own, never covered by the earlier answer;
      // a code already confirmed covers any appointment it applies to. Each round adds at least
      // one code, so this ends.
      function send(acknowledged) {
        fields.acknowledged = acknowledged.length ? acknowledged.join(',') : null;
        api.postForm(ctx + '/schedule/workspace/move', fields).then(function (answer) {
          settled();
          // The appointment drawn is the stored one now. Until the range has been read again (or
          // if that fails), the next drag or click must start from its new column and version.
          appointment.resourceId = target;
          appointment.start = fields.start + ':00';
          appointment.end = fields.end + ':00';
          if (answer && answer.editVersion) {
            appointment.editVersion = answer.editVersion;
          }
          if (Array.isArray(appointment.tooltip)) {
            var movedTime = movedTimeRange(begins, ends);
            appointment.tooltip = appointment.tooltip.map(function (entry) {
              return entry && entry.kind === 'time' ? {kind: 'time', text: movedTime} : entry;
            });
          }
          holdStaleLinks();
          // Drawn with its old provider's choice, it would show the reason in a column that hides reasons.
          drawnVisit(appointment.id).forEach(function (visit) {
            render.showReasons(visit, reasonShown(target));
          });
          // The pointer that let it go may have opened the tooltip before this answer, with the old time.
          hideTooltip();
          notice('moved', {level: 'success', text: label('moved', 'Appointment moved: $0').split('$0').join(place)});
          if (!leaveIfDue()) {
            load();
          }
        }).catch(function (failure) {
          var asked = failure && failure.kind === 'confirm' ? failure.confirm.filter(function (code) {
            return acknowledged.indexOf(code) < 0;
          }) : [];
          if (asked.length) {
            whenStill(function () {
              if (askAbout(appointment, place, confirmText(asked))) {
                send(acknowledged.concat(asked));
                return;
              }
              revert();
              settled();
              flushReload();
            });
            return;
          }
          revert();
          settled();
          reportChange(failure, 'move');
          // The revert shows where the drag started, which need not be where the server has it: an
          // unanswered failure (no answer, a server error other than 503, an answer that could not be
          // read) may have stored the move after all. Read the range again, whatever the polling
          // setting; a failed read says so and offers Retry. A reasoned refusal (a rule, the CSRF
          // guard, a lost session, a missing right, a 429 or a 503) stored nothing, and a stale or
          // missing appointment has already been reloaded by reportChange().
          if (!failure || api.unanswered(failure)) {
            // Held until then: the place it was put back to may no longer be its own.
            outdated[appointment.id] = UNANSWERED;
            holdStaleLinks();
            if (api.unanswered(failure)) {
              unconfirmed[appointment.id] = {version: fields.editVersion, kinds: staleKinds};
            }
            pendingReload = true;
          }
          flushReload();
        });
      }
    }

    // ------------------------------------------------------------ tooltip

    var tooltip = doc.getElementById('sw-tooltip');

    function showTooltip(info) {
      var appointment = info.event.extendedProps.sw;
      if (!tooltip || !appointment || info.event.extendedProps.kind !== 'appointment') {
        return;
      }
      var lines = render.tooltipLines(appointment, reasonShown(appointment.resourceId));
      if (!lines.length) {
        return;
      }
      while (tooltip.firstChild) {
        tooltip.removeChild(tooltip.firstChild);
      }
      render.tooltipNodes(doc, lines).forEach(function (node) {
        tooltip.appendChild(node);
      });
      tooltip.hidden = false;
      placeTooltip(info.el);
    }

    function placeTooltip(visit) {
      var box = visit.getBoundingClientRect();
      var top = box.bottom + 4;
      var left = Math.max(4, Math.min(box.left, root.innerWidth - tooltip.offsetWidth - 8));
      if (top + tooltip.offsetHeight > root.innerHeight - 4) {
        top = Math.max(4, box.top - tooltip.offsetHeight - 4);
      }
      tooltip.style.top = top + 'px';
      tooltip.style.left = left + 'px';
    }

    function hideTooltip() {
      if (tooltip) {
        tooltip.hidden = true;
        // Not only hidden: no reason, note or alert stays in the page once the pointer has left.
        while (tooltip.firstChild) {
          tooltip.removeChild(tooltip.firstChild);
        }
      }
    }

    // ---------------------------------------------------- range to events

    function resourceById(id) {
      if (!range) {
        return null;
      }
      for (var i = 0; i < range.resources.length; i++) {
        if (range.resources[i].id === id) {
          return range.resources[i];
        }
      }
      return null;
    }

    function dayOf(resource, date) {
      if (!resource || !resource.days) {
        return null;
      }
      var key = render.isoDate(date);
      for (var i = 0; i < resource.days.length; i++) {
        if (resource.days[i].date === key) {
          return resource.days[i];
        }
      }
      return null;
    }

    function events() {
      var list = [];
      if (!range) {
        return list;
      }
      range.appointments.forEach(function (appointment) {
        if (state.hideCancelled && appointment.cancelled) {
          return;
        }
        // FullCalendar v7 colours an event from `color` and `contrastColor` alone: it no longer
        // reads v6's backgroundColor, borderColor or textColor, and drops them without a word, so
        // every appointment would take the theme's blue instead of its status colour. The site
        // colour is drawn inside the cell (render.appointmentNodes), as v7 has no border colour.
        var colour = render.safeColour(appointment.background);
        var mayMove = !!(config.canEdit && appointment.editable && !appointment.restricted);
        list.push({
          id: 'a' + appointment.id,
          resourceId: appointment.resourceId,
          start: appointment.start,
          end: appointment.end,
          title: appointment.restricted ? label('restricted', 'Occupied (Restricted)') : (appointment.name || ''),
          editable: mayMove,
          // Asked for by itself: without it FullCalendar lets any visit be dragged to another provider.
          resourceEditable: mayMove,
          color: colour || undefined,
          contrastColor: '#000000',
          extendedProps: {kind: 'appointment', sw: appointment}
        });
      });
      range.templates.forEach(function (template, index) {
        list.push({
          id: 't' + index,
          resourceId: template.resourceId,
          start: template.start,
          end: template.end,
          display: 'background',
          color: render.safeColour(template.colour) || render.TEMPLATE_COLOUR,
          extendedProps: {kind: 'template', sw: template}
        });
      });
      if (ownSlots() && (state.mode === 'day' || state.mode === 'week')) {
        range.resources.forEach(function (resource) {
          (resource.days || []).forEach(function (day) {
            list.push({
              id: 'c' + resource.id + day.date,
              resourceId: resource.id,
              start: day.date + 'T' + range.slotMinTime,
              end: new Date(toolbarModule.parseDate(day.date).setUTCHours(0, render.clockMinute(range.slotMaxTime))),
              display: 'background',
              color: 'transparent',
              extendedProps: {kind: 'slots', sw: {slotMinutes: day.slotMinutes || range.slotMinutes}}
            });
          });
        });
      }
      // A shift prints as text in its own month's cells; the grey days of the months either side
      // stay empty, as on the legacy month sheet.
      var shownMonth = state.date.substring(0, 7);
      range.shifts.forEach(function (shift, index) {
        if (shift.date.substring(0, 7) !== shownMonth) {
          return;
        }
        list.push({
          id: 's' + index,
          start: shift.date,
          allDay: true,
          title: shift.title,
          editable: false,
          color: 'transparent',
          contrastColor: '#00283c',
          extendedProps: {kind: 'shift', sw: shift}
        });
      });
      range.holidays.forEach(function (holiday, index) {
        list.push({
          id: 'h' + index,
          start: holiday.date,
          allDay: true,
          display: 'background',
          title: holiday.name,
          extendedProps: {kind: 'holiday', sw: holiday}
        });
      });
      return list;
    }

    function resources() {
      return (range ? range.resources : []).map(function (resource) {
        return {id: resource.id, title: resource.title, order: resource.order, extendedProps: {sw: resource}};
      });
    }

    // The element each visit, provider heading and day heading is drawn in, by a key it keeps.
    var drawn = {};
    // Ends the key of the part of a visit that goes on after midnight: a week draws it in the next day.
    var AFTER_MIDNIGHT = ' next';

    /** The key of the part of a visit that FullCalendar draws, or draws the content of. */
    function partKey(arg) {
      return arg.event.id + (arg.isStart === false ? AFTER_MIDNIGHT : '');
    }

    /** The elements a visit is drawn in: one, or two for one that a week shows on both sides of midnight. */
    function drawnVisit(id) {
      return [drawn['a' + id], drawn['a' + id + AFTER_MIDNIGHT]].filter(Boolean);
    }

    /** What has the keyboard focus: the visit or heading, and which of its controls. Else null. */
    function focusHeld() {
      var node = doc.activeElement;
      var id = Object.keys(drawn).filter(function (key) {
        return drawn[key].contains(node);
      })[0];
      return id ? {id: id, control: node.getAttribute('data-sw-control')} : null;
    }

    /**
     * Gives the focus back to the control that had it before its visit or heading was drawn again, or
     * to the visit when the control is gone: from the top of the page, the keyboard would have to come
     * all the way back after every status change and every refresh.
     */
    function restoreFocus(held) {
      var part = held && drawn[held.id];
      if (!part || part.contains(doc.activeElement)) {
        return;
      }
      var control = held.control && Array.prototype.filter.call(part.querySelectorAll('[data-sw-control]'), function (node) {
        return node.getAttribute('data-sw-control') === held.control;
      })[0];
      (control || part).focus({preventScroll: true});
    }

    /**
     * Whether a visit has no room for all of it: a visit of one line at the line's end, one of several
     * lines below them as well. The last line may lose the few pixels under its letters.
     */
    function cutOff(cell) {
      return cell.scrollWidth > cell.clientWidth
        || (!!cell.closest('.sw-event-lines') && cell.scrollHeight - cell.clientHeight > UNDER_LETTERS);
    }

    // Marks each visit that is cut off: "…" at its end offers the rest.
    var lineSizes = new root.ResizeObserver(function (entries) {
      entries.forEach(function (entry) {
        entry.target.classList.toggle('sw-appt-cut', cutOff(entry.target));
      });
    });
    // The lines measured, by the key of the part of the visit they are in (partKey).
    var observedLines = {};

    function unobserveLine(key, expected) {
      var node = observedLines[key];
      if (!node || (expected && expected !== node)) {
        return;
      }
      if (typeof lineSizes.unobserve === 'function') {
        lineSizes.unobserve(node);
      }
      delete observedLines[key];
    }

    /** Drops provider and day headings that no longer belong to the view shown. */
    function pruneDrawn() {
      var keep = {};
      if (range && (state.mode === 'day' || state.mode === 'timeline')) {
        range.resources.forEach(function (resource) {
          keep['h' + resource.id] = true;
        });
      }
      if (state.mode === 'week' && calendar.view && calendar.view.activeStart && calendar.view.activeEnd) {
        var day = new Date(Date.UTC(calendar.view.activeStart.getUTCFullYear(),
          calendar.view.activeStart.getUTCMonth(), calendar.view.activeStart.getUTCDate()));
        while (day < calendar.view.activeEnd) {
          keep['d' + render.isoDate(day)] = true;
          day = new Date(Date.UTC(day.getUTCFullYear(), day.getUTCMonth(), day.getUTCDate() + 1));
        }
      }
      Object.keys(drawn).forEach(function (key) {
        var prefix = key.charAt(0);
        if ((prefix === 'h' || prefix === 'd') && !keep[key]) {
          delete drawn[key];
        }
      });
    }

    /** Shows the whole of a visit, over what is beside and below it. */
    function openLine(cell) {
      if (cell.classList.contains('sw-appt-open')) {
        // The keyboard goes from one control of the visit to the next: it stays where it was opened.
        return;
      }
      var visit = cell.getBoundingClientRect();
      cell.classList.add('sw-appt-open');
      var room = host.getBoundingClientRect();
      var whole = cell.firstChild.getBoundingClientRect();
      // The last column has no room to its right.
      cell.classList.toggle('sw-appt-open-back', whole.right > room.right - SCROLLBAR);
      // Nor have the last times below: there it goes up instead, to the visit's own end at most.
      var up = whole.bottom + EDGE - Math.max(room.bottom, visit.bottom);
      cell.firstChild.style.top = up > 0 ? -up + 'px' : '';
    }

    /** A visit's content on the calendar: it is measured, and its "…" opens it. */
    function lineNodes(dto, key) {
      var nodes = visitNodes(dto);
      var more = nodes[0].querySelectorAll('[data-sw-more]')[0];
      unobserveLine(key);
      if (more) {
        observedLines[key] = nodes[0];
        lineSizes.observe(nodes[0]);
        more.addEventListener('click', function (event) {
          // Not the visit's own click, which opens its edit form.
          event.stopPropagation();
          openLine(nodes[0]);
        });
      }
      return nodes;
    }

    /**
     * Opens a visit's line when its "…" is clicked (lineNodes) or the keyboard comes to it, and never
     * for the pointer passing over. The line would then cover the visit the pointer is on its way to,
     * and the click would open the wrong patient's.
     *
     * FullCalendar mounts a visit once but draws its content again, as when a drag begins and ends, so
     * the content is looked up each time and never kept here.
     */
    function openableLine(visit, appointment) {
      function content() {
        return visit.querySelectorAll('[data-sw-appointment]')[0];
      }
      if (!content()) {
        return;
      }
      function close() {
        var cell = content();
        // None while FullCalendar puts new content in place of the old, which may have had the focus.
        if (cell) {
          cell.classList.remove('sw-appt-open');
          cell.classList.remove('sw-appt-open-back');
        }
      }
      visit.addEventListener('mouseleave', close);
      visit.addEventListener('focusin', function (event) {
        if (event.target.matches(':focus-visible')) {
          var cell = content();
          if (cell) {
            openLine(cell);
          }
          visit.setAttribute('aria-describedby', 'sw-tooltip');
          showTooltip({event: appointment, el: visit});
          root.setTimeout(function () {
            // The browser scrolls to what has the focus after it has said so.
            if (visit.contains(doc.activeElement)) {
              placeTooltip(visit);
            }
          }, 0);
        }
      });
      visit.addEventListener('focusout', function (event) {
        if (!visit.contains(event.relatedTarget)) {
          close();
          visit.removeAttribute('aria-describedby');
          hideTooltip();
        }
      });
    }

    // How many visits of a column the hours shown leave out, by its provider and date (outsideHours).
    var outside = {};

    /**
     * Counts the visits of each column that lie wholly outside the hours shown, which are the viewer's own
     * preference: the grid draws none of them. A cancelled one is not missed.
     */
    function outsideHours() {
      var counts = {};
      if (!range || state.mode === 'month') {
        return counts;
      }
      range.appointments.forEach(function (appointment) {
        var date = String(appointment.start).slice(0, 10);
        // One that starts at the end of the hours or later, or ends at their start or earlier, on its own day.
        var after = String(appointment.start) >= date + 'T' + range.slotMaxTime;
        if (appointment.cancelled || !(after || String(appointment.end) <= date + 'T' + range.slotMinTime)) {
          return;
        }
        var key = appointment.resourceId + ' ' + date;
        counts[key] = counts[key] || {before: 0, after: 0};
        counts[key][after ? 'after' : 'before']++;
      });
      return counts;
    }

    /** Puts the current range on the calendar in one batch. */
    function apply(force) {
      // The cell a tooltip belongs to is about to be replaced.
      hideTooltip();
      var held = focusHeld();
      var own = ownSlots();
      var slot = range ? [range.axisMinutes, range.slotMinTime, range.slotMaxTime, snapMinutes(), own].join('|') : '';
      outside = outsideHours();
      // The headings are drawn again when what they say has changed.
      var nextResources = JSON.stringify([range ? range.resources : [], outside]);
      calendar.batchRendering(function () {
        if (range && slot !== slotKey) {
          slotKey = slot;
          calendar.setOption('slotDuration', minutes(range.axisMinutes));
          calendar.setOption('slotHeaderInterval', minutes(range.axisMinutes));
          calendar.setOption('snapDuration', minutes(snapMinutes()));
          var width = COLUMN_WIDTHS[state.mode];
          calendar.setOption('dayMinWidth', width && own ? width + OWN_TIMES_WIDTH : width);
          host.setAttribute('data-sw-own-slots', own ? 'true' : 'false');
          calendar.setOption('slotMinTime', range.slotMinTime);
          calendar.setOption('slotMaxTime', range.slotMaxTime);
        }
        if (force || nextResources !== resourcesKey) {
          resourcesKey = nextResources;
          calendar.setOption('resources', resources());
        }
        calendar.removeAllEventSources();
        calendar.addEventSource({id: 'sw', events: events()});
      });
      pruneDrawn();
      restoreFocus(held);
      if (state.mode === 'week' && range && range.resources.length === 1) {
        // The week's provider need not have been on the view it was opened from.
        setWeekName(range.resources[0]);
        toolbar.showWeekProviders(range.selection ? range.selection.weekProviders : null, range.resources[0].id);
      }
      if (state.zoomProvider && resourceById(state.zoomProvider)) {
        state.zoomName = resourceById(state.zoomProvider).title;
      }
      markTimes();
      var resourceView = state.mode === 'day' || state.mode === 'timeline';
      if (range && resourceView && range.resources.length === 0) {
        notice('noProviders', {level: 'info'});
      } else {
        clearNotice('noProviders');
      }
      var warnings = range ? range.warnings || [] : [];
      Object.keys(shownNotices).forEach(function (kind) {
        if (kind.indexOf('warning.') === 0 && warnings.indexOf(kind.substring(8)) === -1) {
          clearNotice(kind);
        }
      });
      warnings.forEach(function (token) {
        var kind = 'warning.' + token;
        if (shownNotices[kind] || rightsNoticeClosed && token === RIGHT_MISSING) {
          return;
        }
        var options = {level: 'warning',
          text: label(kind, label('warning.other', 'Some schedule details could not be loaded.'))};
        if (token === RIGHT_MISSING) {
          options.closed = function () {
            rightsNoticeClosed = true;
          };
        } else {
          options.actions = [{label: label('retry', 'Retry'), run: load}];
        }
        notice(kind, options);
      });
      renderToolbar();
    }

    /**
     * Shows or hides the reasons in the visits and headings already drawn. While a drag or a move keeps
     * them from being drawn again, a server that is slow to answer must not leave readable what was just
     * hidden.
     */
    function followReasonChoices() {
      hideTooltip();
      var providers = {};
      range.appointments.forEach(function (dto) {
        providers[dto.id] = dto.resourceId;
      });
      // The copy that follows the pointer among them.
      Array.prototype.forEach.call(host.querySelectorAll('[data-sw-appointment]'), function (cell) {
        render.showReasons(cell, reasonShown(providers[cell.getAttribute('data-sw-appointment')]));
      });
      range.resources.forEach(function (resource) {
        if (drawn['h' + resource.id]) {
          render.showReasons(drawn['h' + resource.id], reasonShown(resource.id));
        }
      });
    }

    function redraw() {
      if (!range) {
        return;
      }
      if (interacting()) {
        // Rebuilding the event source now would drop the definitions FullCalendar keeps to undo the
        // drop: a refused move's revert would then put the appointment back beside its rebuilt
        // copy. Draw the change once the drag or the move is over (flushReload, or the load).
        pendingRedraw = true;
        followReasonChoices();
        return;
      }
      pendingRedraw = false;
      apply(true);
    }

    // -------------------------------------------------------------- loads

    function rangeParameters() {
      var view = calendar.view;
      var params = {
        mode: state.mode,
        start: render.isoDate(view.activeStart),
        end: render.isoDate(view.activeEnd),
        view: state.zoomProvider ? '1' : '0',
        viewall: state.viewAll ? '1' : '0'
      };
      if (state.zoomProvider) {
        params.curProvider = state.zoomProvider;
      }
      if (state.mode === 'week') {
        params.provider_no = state.weekProvider;
      }
      if (state.mode === 'month' && state.allProviders) {
        params.providerview = 'all';
      }
      return params;
    }

    function setBusy(delta) {
      busy = Math.max(0, busy + delta);
      var main = doc.getElementById('sw-main');
      var loading = doc.getElementById('sw-loading');
      if (main) {
        main.setAttribute('aria-busy', busy > 0 ? 'true' : 'false');
      }
      if (loading) {
        loading.hidden = busy === 0;
      }
    }

    /** Takes the clinic's time ("2026-12-21T14:06:00") from an answer. */
    function followClock(now) {
      var clinic = now ? render.wallTime(now).getTime() : NaN;
      if (!isNaN(clinic)) {
        clockAhead = clinic - Date.now();
      }
    }

    function interacting() {
      return dragging() || pendingMoves > 0;
    }

    /** Whether the pointer holds something on the calendar: a visit, or empty time being selected. */
    function dragging() {
      return pressed || activeDrags > 0;
    }

    /**
     * Runs what a late answer asks for (a question, another date) now, or once nothing is held. A question
     * takes the button's release for itself, and FullCalendar would go on with the drag at the next
     * click; another date changes the day the drop is stored on.
     */
    function whenStill(action) {
      if (dragging()) {
        held.push(action);
      } else {
        action();
      }
    }

    /**
     * After the button is let go, once FullCalendar has dealt with that: a drop is a move by then, and a
     * click has done what it does.
     */
    function release() {
      root.setTimeout(function () {
        while (held.length && !dragging()) {
          held.shift()();
        }
        flushReload();
      }, 0);
    }

    /** Whether the columns are of the date and view chosen: until they have been read they are empty. */
    function rangeShown() {
      return rangeKey === JSON.stringify(rangeParameters());
    }

    /**
     * A load waits for a drag or a move. When the range on the screen is not the one the view asks
     * for (its date was changed meanwhile), its empty columns would look like a free day: say it is
     * loading until the read has started.
     */
    function beginWait() {
      if (!waiting && !rangeShown()) {
        waiting = true;
        setBusy(1);
      }
    }

    function endWait() {
      if (waiting) {
        waiting = false;
        setBusy(-1);
      }
    }

    /**
     * Reads the top menu's counts (labs, messages, ticklers, consults) again. They go with every read
     * of the schedule, the background one included, as the legacy page brings them with each reload.
     */
    function refreshAlerts(always) {
      var now = Date.now();
      if (stopped || typeof root.refreshAllTabAlerts !== 'function' || (!always && now - alertsRead < ALERTS_PAUSE)) {
        return;
      }
      alertsRead = now;
      root.refreshAllTabAlerts();
    }

    /** The Refresh button, and refresh() from a page opened here: the schedule and the menu's counts. */
    function refresh() {
      refreshAlerts(true);
      load();
    }

    /** Runs the load or the redraw asked for during a drag or a move, once none is left. */
    function flushReload() {
      if (interacting()) {
        return;
      }
      if (leaving) {
        // Never inside eventDragStop itself: the drop it reports next is a move, and is waited for.
        Promise.resolve().then(leaveIfDue);
      }
      if (heldLayout) {
        heldLayout();
        heldLayout = null;
      }
      if (pendingReload || refusedView) {
        // The load draws the waiting redraw with its range.
        pendingReload = false;
        load();
      } else if (pendingRedraw) {
        // Never inside eventDragStop itself: FullCalendar reports the drop right after it, and a
        // source rebuilt in between would hold a copy of the appointment being dropped.
        Promise.resolve().then(function () {
          if (pendingRedraw && !interacting()) {
            redraw();
          }
        });
      }
    }

    /**
     * Loads the range the calendar shows. A poll is quiet: no busy state, and it never interrupts.
     * During a drag or a move nothing is replaced: a poll is skipped and any other load waits.
     */
    function load(poll) {
      if (stopped) {
        if (!poll) {
          // Still here: an unread day must not look like a free one.
          sessionEnded();
        }
        return Promise.resolve();
      }
      if (interacting()) {
        if (!poll) {
          pendingReload = true;
          beginWait();
        }
        return Promise.resolve();
      }
      if (poll && inFlight) {
        return Promise.resolve();
      }
      if (!poll) {
        // This read is the one that was waiting, if any was.
        pendingReload = false;
      }
      if (refusedView) {
        // Never inside eventDragStop itself: the drop it reports next is a move, and is waited for.
        Promise.resolve().then(function () {
          if (refusedView && !interacting()) {
            clearView();
          }
        });
      }
      if (inFlight) {
        inFlight.abort();
      }
      var controller = new root.AbortController();
      inFlight = controller;
      var mine = ++sequence;
      var parameters = rangeParameters();
      var url = api.appUrl(ctx, poll ? '/schedule/workspace/poll' : '/schedule/workspace/events', parameters);
      if (!poll) {
        setBusy(1);
        endWait();
      }
      refreshAlerts(false);
      return api.getJson(url, controller.signal).then(function (answer) {
        if (mine !== sequence) {
          return;
        }
        if (interacting()) {
          // Started before the drag or move: its events would replace the ones being moved.
          pendingReload = true;
          beginWait();
          return;
        }
        range = answer;
        followClock(answer.now);
        rangeKey = JSON.stringify(parameters);
        refusedView = false;
        fitAxis();
        outdated = {};
        staleMovedLinks = {};
        holdUnconfirmed();
        var force = pendingRedraw;
        pendingRedraw = false;
        apply(force);
        clearNotice('loadFailed');
        clearNotice('networkError');
        clearNotice('rangeLoading');
        toolbar.showClinicMessages(answer.clinicMessages);
        if (followSelection(answer.selection)) {
          return;
        }
        if (todayCheck && todayCheck.sequence === mine) {
          var asked = todayCheck.date;
          todayCheck = null;
          if (answer.today && answer.today !== asked) {
            // The date Today went to was the page's, and the clinic's day has turned since.
            unzoomTo(answer.today, dateMode());
          }
        }
      }).catch(function (failure) {
        if (todayCheck && todayCheck.sequence === mine) {
          todayCheck = null;
        }
        if (mine === sequence && !(failure.kind === 'forbidden' && leaveRefusedView())) {
          report(failure, 'load');
        }
      }).then(function () {
        if (inFlight === controller) {
          inFlight = null;
        }
        if (!poll) {
          setBusy(-1);
        }
        if (mine === sequence && pendingRedraw && !interacting()) {
          // The read that was to draw a change made during a move failed: draw it from what is shown.
          redraw();
        }
      });
    }

    function stopPolling() {
      if (pollTimer) {
        root.clearInterval(pollTimer);
        pollTimer = null;
      }
    }

    function startPolling() {
      stopPolling();
      var seconds = Number(config.refreshSeconds);
      if (!(seconds > 0) || stopped) {
        return;
      }
      pollTimer = root.setInterval(function () {
        if (!doc.hidden) {
          load(true);
        }
      }, Math.max(seconds, SHORTEST_REFRESH) * 1000);
    }

    doc.addEventListener('visibilitychange', function () {
      if (!doc.hidden && range && !stopped) {
        load(true);
      }
    });

    // --------------------------------------------------------- navigation

    function renderToolbar() {
      if (toolbar) {
        toolbar.render(state, calendar.view ? calendar.view.title : '');
      }
      var holiday = null;
      if (range && (state.mode === 'day' || state.mode === 'timeline')) {
        range.holidays.forEach(function (candidate) {
          if (candidate.date === state.date) {
            holiday = candidate;
          }
        });
      }
      var dateLabel = doc.getElementById('sw-date-label');
      if (dateLabel && holiday) {
        dateLabel.textContent = dateLabel.textContent + ' \u2014 ' + holiday.name;
      }
      var printed = doc.getElementById('sw-print-title');
      if (printed) {
        // What the paper is of. The day's provider heads its own column; a week's has only this.
        var title = calendar.view ? calendar.view.title : '';
        var weekName = doc.getElementById('sw-week-provider');
        printed.textContent = state.mode === 'month' ? title
          : state.mode === 'week' ? (weekName ? weekName.textContent + ' \u2014 ' : '') + title
            : dateLabel ? dateLabel.textContent : state.date;
      }
      renderMiniMonths();
      syncMenu();
      try {
        root.history.replaceState(null, '', toolbarModule.workspaceUrl(ctx, state));
      } catch (refused) {
        // The address bar keeps the first view; reloading still works from the toolbar.
      }
    }

    // ----------------------------------------------------------------- paper

    /**
     * What the screen says about the schedule and paper would not: that it is still being read, could
     * not be, or lacks something. Without it a day that was never read prints as a free one, and an
     * appointment whose move is not answered yet at its old time as if it were still there.
     */
    function paperNote() {
      var told = Object.keys(shownNotices).filter(function (kind) {
        return kind === 'noProviders' || /sw-notice-(error|warning)/.test(shownNotices[kind].className);
      }).map(function (kind) {
        return shownNotices[kind].firstChild.textContent;
      });
      if (!rangeShown() && (busy > 0 || !told.length)) {
        told.unshift(busy > 0 ? doc.getElementById('sw-loading').textContent
          : label('loadFailed', 'The schedule could not be loaded.'));
      }
      if (Object.keys(moving).length || Object.keys(statusPending).length || Object.keys(outdated).some(function (id) {
        return outdated[id] === UNANSWERED;
      })) {
        told.push(label('changeWaiting',
          'CARLOS had not confirmed a change to an appointment when this was printed. Print the schedule again.'));
      } else if (Object.keys(outdated).length) {
        // The visit has its new status letter, and still the old one's colour.
        told.push(label('changeUnread',
          'An appointment was changed, and the schedule had not been read again when this was printed. Print the schedule again.'));
      }
      return told.join(' ');
    }

    /** The days a week view shows. */
    function weekDates() {
      var dates = [];
      for (var date = new Date(calendar.view.activeStart); date < calendar.view.activeEnd; date.setUTCDate(date.getUTCDate() + 1)) {
        if (config.weekends || (date.getUTCDay() !== 0 && date.getUTCDay() !== 6)) {
          dates.push(new Date(date));
        }
      }
      return dates;
    }

    /** What is on the screen as the columns of the paper's table: the day's providers, or a week's days. */
    function paperColumns() {
      var visits = events().filter(function (event) {
        return event.extendedProps.kind === 'appointment';
      }).sort(function (one, other) {
        return one.start < other.start ? -1 : one.start > other.start ? 1 : 0;
      });
      var week = state.mode === 'week';
      var dates = week ? weekDates() : [parseDay(state.date)];
      var columns = [];
      range.resources.slice().sort(function (one, other) {
        return one.order - other.order;
      }).forEach(function (provider) {
        dates.forEach(function (date) {
          var key = render.isoDate(date);
          function inColumn(item) {
            return item.resourceId === provider.id && String(item.start).slice(0, 10) === key;
          }
          // A visit of the night before is on this day from midnight, if it goes on into its hours.
          function goesOn(event) {
            return event.resourceId === provider.id && String(event.start).slice(0, 10) < key
              && String(event.end) > key + 'T' + range.slotMinTime;
          }
          columns.push({
            heading: week ? [weekHeading(date, render.el(doc, 'span', '',
              dateName(date, {weekday: 'short', month: 'numeric', day: 'numeric'})))] : headingNodes(provider, date),
            scheduled: !unscheduled(provider, date),
            templates: range.templates.filter(inColumn),
            visits: visits.filter(function (event) {
              return inColumn(event) || goesOn(event);
            }).map(function (event) {
              return {start: inColumn(event) ? event.start : key + 'T00:00:00', end: event.end,
                colour: event.color, name: event.title, nodes: visitNodes(event.extendedProps.sw)};
            })
          });
        });
      });
      return columns;
    }

    var paper = doc.getElementById('sw-print-day');

    function emptyPaper() {
      paper.hidden = true;
      while (paper.firstChild) {
        paper.removeChild(paper.firstChild);
      }
    }

    // Columns not read yet are another date's: the note says so, over the empty calendar.
    root.addEventListener('beforeprint', function () {
      doc.getElementById('sw-print-note').textContent = paperNote();
      emptyPaper();
      if (state.mode !== 'month' && rangeShown()) {
        paper.appendChild(render.paperTable(doc, range, paperColumns()));
        paper.hidden = false;
      }
    });
    root.addEventListener('afterprint', emptyPaper);

    // ----------------------------------------------------------- month strip

    var miniMonths = doc.getElementById('sw-mini-months');
    // The month date the strip was drawn for; empty in the other views, null before the first one.
    var miniDate = null;

    /** A date's name in the page's language, English when the browser does not know it. */
    function dateName(date, format) {
      var shown = Object.assign({timeZone: 'UTC'}, format);
      try {
        return new Intl.DateTimeFormat(config.locale || 'en', shown).format(date);
      } catch (unknownLocale) {
        return new Intl.DateTimeFormat('en', shown).format(date);
      }
    }

    /**
     * The legacy month page's strip below the calendar: last month and next month, each with its
     * Last Month or Next Month link, its weeks opening the week view and its days the day view.
     * Shown in the month view only. Drawn again only for another date, so a background read leaves the
     * keyboard where it is, and the focus goes to the same control of the new months: a week or a day
     * that is not in them gives way to its month's Last Month or Next Month button.
     */
    function renderMiniMonths() {
      var date = state.mode === 'month' ? state.date : '';
      if (!miniMonths || date === miniDate) {
        return;
      }
      miniDate = date;
      var focusedControl = miniMonths.contains(doc.activeElement) ? doc.activeElement.getAttribute('data-sw-control') : null;
      while (miniMonths.firstChild) {
        miniMonths.removeChild(miniMonths.firstChild);
      }
      if (state.mode !== 'month') {
        miniMonths.hidden = true;
        return;
      }
      var shown = toolbarModule.parseDate(state.date);
      var weekdays = [];
      for (var dow = 0; dow < 7; dow++) {
        // 4 January 2026 was a Sunday.
        weekdays.push(dateName(new Date(Date.UTC(2026, 0, 4 + dow)), {weekday: 'short'}));
      }
      [-1, 1].forEach(function (offset) {
        var first = new Date(Date.UTC(shown.getUTCFullYear(), shown.getUTCMonth() + offset, 1));
        var section = render.el(doc, 'section', 'sw-mini-month ' + (offset < 0 ? 'sw-mini-prev' : 'sw-mini-next'));
        var heading = render.el(doc, 'div', 'sw-mini-heading');
        var nav = render.el(doc, 'button', 'sw-mini-nav');
        nav.type = 'button';
        nav.setAttribute('data-sw-control', offset < 0 ? 'prev' : 'next');
        var icon = render.el(doc, 'span', offset < 0 ? 'fa-solid fa-backward-step' : 'fa-solid fa-forward-step');
        icon.setAttribute('aria-hidden', 'true');
        var words = render.el(doc, 'span', '', offset < 0 ? label('lastMonth', 'Last Month') : label('nextMonthLink', 'Next Month'));
        if (offset < 0) {
          nav.appendChild(icon);
          nav.appendChild(words);
        } else {
          nav.appendChild(words);
          nav.appendChild(icon);
        }
        nav.addEventListener('click', function () {
          step(offset);
        });
        var caption = render.el(doc, 'span', 'sw-mini-caption',
          first.getUTCFullYear() + '-' + (first.getUTCMonth() + 1) + ' ' + dateName(first, {month: 'long'}));
        heading.appendChild(offset < 0 ? nav : caption);
        heading.appendChild(offset < 0 ? caption : nav);
        section.appendChild(heading);
        section.appendChild(render.miniMonthGrid(doc, first.getUTCFullYear(), first.getUTCMonth(), {
          weekdays: weekdays,
          weekLabel: label('miniWeek', 'Week'),
          weekTitle: label('weekView', 'Week view'),
          weekName: function (date, number) {
            return goTo(label('miniWeek', 'Week') + ' ' + number + ', '
              + dateName(date, {year: 'numeric', month: 'long', day: 'numeric'}));
          },
          dayName: function (date) {
            return goTo(dateName(date, {weekday: 'long', year: 'numeric', month: 'long', day: 'numeric'}));
          },
          highlightDay: shown.getUTCDate(),
          side: offset < 0 ? 'prev' : 'next',
          onWeek: allowed('week') ? openWeek : null,
          onDay: allowed('day') ? openDay : null
        }));
        miniMonths.appendChild(section);
      });
      miniMonths.hidden = false;
      if (focusedControl) {
        var controls = Array.prototype.slice.call(miniMonths.querySelectorAll('[data-sw-control]'));
        [focusedControl, focusedControl.split(' ')[0]].some(function (wanted) {
          var control = controls.filter(function (node) {
            return node.getAttribute('data-sw-control') === wanted;
          })[0];
          if (control) {
            control.focus({preventScroll: true});
          }
          return !!control;
        });
      }
    }

    /** What a link to a date is announced as, in the words FullCalendar has for its own (navLinkHint). */
    function goTo(target) {
      return label('goTo', 'Go to $0').split('$0').join(target);
    }

    /** Whether this login may show a mode: the month sheet needs _month, the others _day. */
    function allowed(mode) {
      return mode === 'month' ? !!config.canMonth : !!config.canDay;
    }

    /** The view a date opens in: its day, or its month for a login that may only see months. */
    function dateMode() {
      return config.canDay ? 'day' : 'month';
    }

    /**
     * The first day of a view's weeks: Monday for a week without weekends, Sunday for every other
     * view. FullCalendar 7 reads it from the calendar's own option; one inside views does nothing.
     */
    function firstDay(mode) {
      return mode === 'week' && !config.weekends ? 1 : 0;
    }

    /**
     * The date a week view opens on. Without weekends the week runs from Monday to Friday, and a
     * Sunday means the week after it: the row it starts on the month sheet, and the week the legacy
     * page shows. FullCalendar would take the week before.
     */
    function weekDate(date, mode) {
      var sunday = mode === 'week' && !config.weekends && toolbarModule.parseDate(date).getUTCDay() === 0;
      return sunday ? toolbarModule.jump(date, 'day', 1) : date;
    }

    /**
     * Shows a date (and optionally another mode). The range is read from datesSet. FullCalendar 7
     * sends datesSet for every date it is given, even one inside the range already shown
     * (CHANGE_DATE builds a new date profile, and the render runs at once), so that range is read
     * again. Whether a read started is taken from the load sequence, not assumed either way.
     * Returns whether a range read started.
     */
    function navigateTo(date, mode) {
      if (!allowed(mode || state.mode)) {
        return false;
      }
      // A date or view chosen after Today wins over Today's late answer, whether or not it starts
      // a read of its own. Today sets its own check after this call.
      todayCheck = null;
      var before = sequence;
      date = weekDate(date, mode || state.mode);
      state.date = date;
      if (mode && mode !== state.mode) {
        state.mode = mode;
        viewsShown++;
        resourcesKey = '';
        slotKey = '';
        range = null;
        rangeKey = null;
        calendar.batchRendering(function () {
          calendar.removeAllEventSources();
          calendar.setOption('firstDay', firstDay(mode));
          calendar.setOption('weekends', mode === 'week' ? !!config.weekends : true);
          calendar.setOption('dayMinWidth', COLUMN_WIDTHS[mode]);
          calendar.changeView(VIEWS[mode], date);
        });
        renderMiniMonths();
        return sequence !== before;
      }
      calendar.gotoDate(date);
      if (sequence === before) {
        // No datesSet (or the read waits for a drag): the toolbar still shows the new date.
        renderToolbar();
      }
      return sequence !== before;
    }

    /**
     * Leaves a zoomed provider for a date, as Today and the quick search do. The
     * columns change even when the range does not, and a range already shown sends no datesSet,
     * so that case loads here.
     */
    function unzoomTo(date, mode) {
      var zoomed = !!state.zoomProvider;
      state.zoomProvider = null;
      if (zoomed) {
        resourcesKey = '';
      }
      if (!navigateTo(date, mode) && zoomed) {
        load();
      }
    }

    /** Takes a refused view's visits off the screen now: the read that takes their place may fail. */
    function clearView() {
      refusedView = false;
      viewsShown++;
      range = null;
      rangeKey = null;
      calendar.removeAllEventSources();
    }

    /**
     * A week and a zoomed view name their provider, and the server refuses one that the group or site
     * now in use does not offer: another tab chose it, or an access rule changed. What is on the screen
     * is then a view that is no longer this login's, so every provider's day (or month) takes its
     * place. Returns false when the refused view named nobody: there is nothing else to show, and what the
     * login may no longer see is taken off the screen.
     */
    function leaveRefusedView() {
      if (interacting()) {
        // Not under a drag or an unanswered move: this is read, and refused, again after it.
        refusedView = true;
        pendingReload = true;
        beginWait();
        return true;
      }
      clearView();
      if (state.mode !== 'week' && !state.zoomProvider) {
        return false;
      }
      state.weekProvider = null;
      var before = sequence;
      unzoomTo(state.date, state.mode === 'week' ? 'day' : state.mode);
      if (sequence === before) {
        load();
      }
      notice('forbidden');
      return true;
    }

    function step(sign) {
      var unit = state.mode === 'week' ? 'week' : state.mode === 'month' ? 'month' : 'day';
      navigateTo(toolbarModule.jump(state.date, unit, sign));
    }

    function changeMode(mode) {
      if (!allowed(mode)) {
        return;
      }
      if (mode === 'week' && !state.weekProvider) {
        state.weekProvider = config.providerNo;
        setWeekName(resourceById(config.providerNo));
      }
      navigateTo(state.date, mode);
    }

    /** Opens the week of a date from the month: the one provider shown, else the week's own. */
    function openWeek(date) {
      if (!allowed('week')) {
        return;
      }
      var shown = range && range.resources.length === 1 ? range.resources[0] : null;
      if (shown) {
        state.weekProvider = shown.id;
        setWeekName(shown);
      }
      state.date = render.isoDate(date);
      changeMode('week');
    }

    function openDay(date) {
      if (!allowed('day')) {
        return;
      }
      state.date = render.isoDate(date);
      changeMode('day');
    }

    function isMonthView(arg) {
      return arg && arg.view ? arg.view.type === 'dayGridMonth' : state.mode === 'month';
    }

    function setWeekName(resource) {
      var name = doc.getElementById('sw-week-provider');
      if (name && resource) {
        name.textContent = resource.title;
      }
    }

    function goWeek(resourceId) {
      if (!allowed('week')) {
        return;
      }
      state.weekProvider = resourceId;
      setWeekName(resourceById(resourceId));
      navigateTo(state.date, 'week');
    }

    /** The week view's provider list: the same week of another provider. */
    function setWeekProvider(providerNo) {
      if (state.mode !== 'week' || !providerNo || providerNo === state.weekProvider) {
        return;
      }
      var chosen = ((range && range.selection && range.selection.weekProviders) || []).filter(function (provider) {
        return provider.id === providerNo;
      })[0];
      state.weekProvider = providerNo;
      if (chosen) {
        setWeekName({title: chosen.name});
      }
      // The first provider's week is on the screen under the other's name until the read arrives, and
      // a move of it still waiting for the server must not be put back into this one.
      viewsShown++;
      range = null;
      rangeKey = null;
      calendar.removeAllEventSources();
      var before = sequence;
      navigateTo(state.date);
      if (sequence === before) {
        load();
      }
    }

    function zoom(resourceId) {
      var shown = resourceById(resourceId);
      state.zoomName = !state.zoomProvider && shown ? shown.title : '';
      state.zoomProvider = state.zoomProvider ? null : resourceId;
      resourcesKey = '';
      load();
    }

    function setViewAll(on) {
      state.viewAll = !!on;
      renderToolbar();
      load();
    }

    function setAllProviders(on) {
      state.allProviders = !!on;
      renderToolbar();
      load();
    }

    function setHideCancelled(on) {
      state.hideCancelled = !!on;
      writeStorage('localStorage', 'hideCancelled', on ? 'true' : 'false');
      redraw();
      renderToolbar();
    }

    // Group and site choices go to the server one at a time, in the order they were made; a refused
    // choice rolls its selector back only if it is still the latest made there (toolbar.contextQueue).
    var submitContext = toolbarModule.contextQueue(function (fields) {
      return api.postForm(ctx + '/schedule/workspace/context', fields);
    }, api.unanswered);

    // Choices not answered yet, and whether the page is to be opened again once there are none.
    var contextPending = 0;
    var reopenDue = false;

    /**
     * Keeps the selectors in step with the view a range was read for: another tab of this session may
     * have chosen another group or site, and the schedule read since is that one's. A site decides
     * what the page itself shows, so for it, and for a group this page does not list, the page is
     * opened again, as after a choice made here. Returns whether it is. After a choice that was never
     * answered this tells which one the schedule shown was read for.
     */
    function followSelection(selection) {
      if (!selection || contextPending) {
        return false;
      }
      var group = doc.getElementById('mygroup_no');
      if (config.multisites) {
        if (selection.site !== config.site) {
          leaveFor(reopenPage);
          return true;
        }
        var site = doc.getElementById('site');
        if (site && site.value !== selection.site) {
          site.value = selection.site;
          site.setAttribute('data-sw-value', selection.site);
          toolbarModule.paintSite(site);
        }
      }
      if (group && group.value !== selection.group) {
        var listed = Array.prototype.some.call(group.options, function (option) {
          return option.value === selection.group;
        });
        if (!listed) {
          leaveFor(reopenPage);
          return true;
        }
        group.value = selection.group;
        group.setAttribute('data-sw-value', selection.group);
      }
      return false;
    }

    /**
     * Posts a group or site choice and reloads the schedule once the server has accepted it. A site
     * decides which groups and providers the group selector offers and which clinic messages are
     * shown, so after a site the page itself is opened again, as the legacy selector does.
     */
    function postContext(fields, select) {
      contextPending++;
      submitContext(fields, select, function (answer) {
        var sessionOnly = doc.getElementById('sw-session-only');
        if (sessionOnly && answer && 'group' in fields) {
          heldLayout = function () {
            sessionOnly.hidden = answer.persisted !== false;
          };
          if (!interacting()) {
            heldLayout();
            heldLayout = null;
          }
        }
        if ('site' in fields) {
          reopenDue = true;
        }
        whenStill(function () {
          if (reopenDue) {
            return;
          }
          state.zoomProvider = null;
          resourcesKey = '';
          // A week is one provider's: after another group or site, that provider may not be in the
          // view (the server would refuse the week), so go back to the day of the new view, as the
          // legacy page does. A week opened next, from any view, starts from the new view too.
          state.weekProvider = null;
          if (state.mode === 'week' && navigateTo(state.date, 'day')) {
            return;
          }
          load();
        });
      }, function (failure, unknown) {
        if (unknown) {
          // Never answered: the server may be using the new choice or the old one, and the choice may
          // still be on its way. Close the selectors until the page has been loaded again, and read
          // the schedule, which says which of the two it is.
          ['mygroup_no', 'site'].forEach(function (id) {
            var selector = doc.getElementById(id);
            if (selector) {
              selector.disabled = true;
            }
          });
          notice('contextUnknown', {actions: [{label: label('reload', 'Reload page'), run: openServerView}]});
          load();
          return;
        }
        report(failure, 'context');
      }).then(function () {
        contextPending--;
        if (contextPending) {
          return;
        }
        if (reopenDue) {
          leaveFor(openServerView);
        } else if (leaving) {
          leaveIfDue();
        } else {
          // The page stays, so no notice has to be read before it goes.
          unread = null;
        }
      });
    }

    ['mygroup_no', 'site'].forEach(function (id) {
      var select = doc.getElementById(id);
      if (select) {
        select.setAttribute('data-sw-value', select.value);
      }
    });

    var controller = {
      state: function () {
        return state;
      },
      step: step,
      navigate: function (date) {
        navigateTo(date);
      },
      changeMode: changeMode,
      today: function () {
        // The page's own today goes stale past midnight, and so does the last range's when nothing
        // has been loaded since. Go to the latest one known at once, and read the range in any case
        // (even when that date is already shown): its answer brings the clinic's today, and goes
        // there if the day has turned.
        var target = (range && range.today) || config.today;
        var before = sequence;
        unzoomTo(target, dateMode());
        if (sequence === before) {
          load();
        }
        todayCheck = sequence !== before ? {sequence: sequence, date: target} : null;
      },
      setViewAll: setViewAll,
      setAllProviders: setAllProviders,
      setHideCancelled: setHideCancelled,
      setGroup: function (value) {
        postContext({group: value}, doc.getElementById('mygroup_no'));
      },
      setSite: function (value) {
        postContext({site: value}, doc.getElementById('site'));
      },
      setWeekProvider: setWeekProvider,
      refresh: refresh
    };

    // ------------------------------------------------------------ calendar

    var headerOptions = {
      label: label,
      contextPath: ctx,
      open: function (link) {
        openLink(link, null);
      },
      week: goWeek,
      zoom: zoom,
      flip: function (link) {
        if (render.openable(link, ctx)) {
          root.location.href = link.url;
        }
      },
      toggleReason: toggleReason,
      reasonShown: reasonShown,
      toggleReasonByProvider: !!config.toggleReasonByProvider
    };

    /** A visit's content, on the calendar and on a timeline's paper. */
    function visitNodes(dto) {
      var nodes = render.appointmentNodes(doc, dto, {
        contextPath: ctx,
        base: root.location.href,
        canEdit: !!config.canEdit,
        showReason: reasonShown(dto.resourceId),
        label: label,
        open: function (link) {
          openLink(link, dto);
        },
        held: function (link) {
          return heldLink(link, dto);
        },
        byHand: function (link, event) {
          return openedByHand(link, dto, event);
        },
        changeStatus: changeStatus
      });
      markOpening(nodes);
      return nodes;
    }

    function headingNodes(provider, date) {
      return render.resourceHeaderNodes(doc, provider, dayOf(provider, date),
        Object.assign({}, headerOptions, {zoomed: !!state.zoomProvider}));
    }

    /** Adds what the hours shown leave out to the heading of a column: how many visits, before and after them. */
    function addOutside(holder, resourceId, date) {
      var count = outside[resourceId + ' ' + render.isoDate(date)];
      if (!range || !count) {
        return;
      }
      function line(visits, text, time) {
        if (visits) {
          holder.appendChild(render.el(doc, 'span', 'sw-outside-hours',
            text.replace('{0}', String(visits)).replace('{1}', String(time).slice(0, 5))));
        }
      }
      line(count.before, count.before === 1 ? label('visitBefore', '{0} visit before {1}')
        : label('visitsBefore', '{0} visits before {1}'), range.slotMinTime);
      line(count.after, count.after === 1 ? label('visitAfter', '{0} visit after {1}')
        : label('visitsAfter', '{0} visits after {1}'), range.slotMaxTime);
    }

    function headerNodes(resource, date) {
      var dto = resource.extendedProps.sw;
      var day = date || parseDay(state.date);
      var nodes = headingNodes(dto, day);
      addOutside(nodes[0], dto.id, day);
      drawn['h' + dto.id] = nodes[0];
      return {domNodes: nodes};
    }

    /** The heading of one day of a week: its name, how many visits it has, and whether and at which site it is worked. */
    function weekHeading(date, name) {
      var holder = render.el(doc, 'div', 'sw-week-day');
      holder.appendChild(name);
      var day = dayOf(resourceById(state.weekProvider), date);
      if (day) {
        holder.appendChild(render.el(doc, 'span', 'sw-week-count', '(' + day.count + ')'));
        render.addDaySite(doc, holder, day);
        if (!day.scheduled) {
          holder.appendChild(render.el(doc, 'span', 'sw-not-scheduled', '[' + label('notOnSchedule', 'not on Schedule') + ']'));
        }
      }
      return holder;
    }

    function parseDay(value) {
      return toolbarModule.parseDate(value);
    }

    // The provider whose times the keyboard books when several are on the screen.
    var chosenProvider = null;

    /** The providers whose day is beside the times. None in a week: it has several days beside them. */
    function timeProviders() {
      return config.canEdit && range && (state.mode === 'day' || state.mode === 'timeline') ? range.resources : [];
    }

    /** The provider a time books for: the one chosen with the arrow keys, else the first on the screen. */
    function timeProvider() {
      var providers = timeProviders();
      return providers.filter(function (provider) {
        return provider.id === chosenProvider;
      })[0] || providers[0] || null;
    }

    function timeOf(cell) {
      var day = parseDay(state.date);
      var minute = Number(cell.getAttribute('data-sw-minute'));
      return new Date(day.getTime() + minute * 60000);
    }

    /**
     * A time of the time column: its slot on hover, and a button while it books. Each of several
     * providers had a time column of their own on the legacy page. Here they share one, so the button
     * names the provider it books for, and that provider's slot, which can be longer or shorter.
     */
    function markTime(cell) {
      // The slot's length is the range's, and FullCalendar keeps a cell whose time stays on the grid.
      cell.title = render.slotRangeTitle(Number(cell.getAttribute('data-sw-minute')),
        (range && range.axisMinutes) || Number(config.everyMin) || 15);
      var provider = timeProvider();
      var choice = timeProviders().length > 1;
      var name = null;
      if (provider) {
        var start = toSlot(provider.id, timeOf(cell), Math.floor);
        // The time on the screen comes first: it is what someone who controls the page by voice says.
        name = (cell.textContent + ' ' + label('bookTime', 'Book') + ' '
          + render.slotRangeTitle(start.getUTCHours() * 60 + start.getUTCMinutes(), columnSlot(provider.id, start))
          + (choice ? ', ' + provider.title : '')).trim();
      }
      // Each is taken off only when it no longer applies: a cell without its tabindex, even for a
      // moment, loses the keyboard.
      var attributes = {
        role: provider ? 'button' : null,
        tabindex: provider ? '0' : null,
        'aria-label': name,
        'aria-keyshortcuts': choice ? providerKeys().join(' ') : null
      };
      Object.keys(attributes).forEach(function (attribute) {
        if (attributes[attribute] === null) {
          cell.removeAttribute(attribute);
        } else {
          cell.setAttribute(attribute, attributes[attribute]);
        }
      });
    }

    /** The keys that go to the provider before and after: columns side by side, or the timeline's rows. */
    function providerKeys() {
      return state.mode === 'timeline' ? ['ArrowUp', 'ArrowDown'] : ['ArrowLeft', 'ArrowRight'];
    }

    /** Whether the keyboard is on a time. */
    function onTime() {
      var node = doc.activeElement;
      return !!node && host.contains(node) && node.getAttribute('data-sw-minute') !== null && node.matches(':focus-visible');
    }

    /** Marks the heading of the provider the time under the keyboard books for, while there is a choice. */
    function markChosen(shown) {
      var chosen = shown && timeProviders().length > 1 ? timeProvider() : null;
      (range ? range.resources : []).forEach(function (provider) {
        var heading = drawn['h' + provider.id];
        if (heading) {
          heading.classList.toggle('sw-heading-chosen', provider === chosen);
        }
      });
    }

    /** All the times, once the providers or the choice among them change. */
    function markTimes() {
      Array.prototype.forEach.call(host.querySelectorAll('[data-sw-minute]'), markTime);
      exposeTimes();
      markChosen(onTime());
    }

    /**
     * FullCalendar hides its scale of times from a screen reader, whose table names the times in words.
     * While the times book, that would hide buttons the keyboard reaches: the scale is shown then, as
     * what the heading beside it holds. The heading keeps its own words as its name, or every cell of
     * its row would be read with the whole list of times.
     */
    function exposeTimes() {
      var cell = host.querySelectorAll('[data-sw-minute]')[0];
      var scale = cell && (cell.closest('[data-sw-times]') || cell.closest('[aria-hidden="true"]'));
      if (!scale || !host.contains(scale)) {
        return;
      }
      scale.setAttribute('data-sw-times', '');
      if (!timeProvider()) {
        scale.setAttribute('aria-hidden', 'true');
        return;
      }
      scale.removeAttribute('aria-hidden');
      var heading = scale.closest('[role="rowheader"]');
      if (!heading) {
        // The timeline's stands beside its scale, not around it.
        heading = scale.parentNode.querySelector('[role="columnheader"]');
        if (heading) {
          scale.id = scale.id || 'sw-times';
          heading.setAttribute('aria-owns', scale.id);
        }
      }
      if (heading && !heading.hasAttribute('aria-label')) {
        heading.setAttribute('aria-label', Array.prototype.filter.call(heading.childNodes, function (node) {
          return !node.contains(scale);
        }).map(function (node) {
          return node.textContent;
        }).join(' ').trim());
      }
    }

    function chooseProvider(step) {
      var providers = timeProviders();
      var next = providers[providers.indexOf(timeProvider()) + step];
      if (!next) {
        return;
      }
      chosenProvider = next.id;
      markTimes();
      markChosen(true);
      if (drawn['h' + next.id]) {
        // Its column can be off the screen: the calendar scrolls sideways.
        drawn['h' + next.id].scrollIntoView({block: 'nearest', inline: 'nearest'});
      }
    }

    function bookTime(cell) {
      var provider = timeProvider();
      if (provider) {
        book(provider.id, timeOf(cell));
      }
    }

    function timeKey(event) {
      if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey || !timeProvider()) {
        return;
      }
      var step = timeProviders().length > 1 ? [-1, 1][providerKeys().indexOf(event.key)] : 0;
      if (step) {
        event.preventDefault();
        chooseProvider(step);
      } else if (event.key === 'Enter' || event.key === ' ') {
        event.preventDefault();
        bookTime(event.currentTarget);
      }
    }

    function unscheduled(resource, date) {
      var day = dayOf(resource, date);
      return day !== null && !day.scheduled;
    }

    /**
     * Has a dragged visit go to the column or row under the pointer. FullCalendar takes the one under the
     * middle of the visit's box instead: held by the name at its left, a visit went to the next provider or
     * day before the pointer had left its own. That middle is taken within the place a component answers
     * for the pointer (queryHit), so the place is given as narrow as the pointer, across the columns or the
     * rows. Along the time it keeps its size: a drag still goes to the next slot half a slot away.
     */
    var pointerTarget = {
      name: 'carlos-pointer-target',
      componentInteractions: [function (settings) {
        var queryHit = settings.component.queryHit;
        settings.component.queryHit = function (isRtl, left, top) {
          var hit = queryHit.apply(this, arguments);
          if (hit && state.mode === 'timeline') {
            hit.rect.top = top - 0.5;
            hit.rect.bottom = top + 0.5;
          } else if (hit) {
            hit.rect.left = left - 0.5;
            hit.rect.right = left + 0.5;
          }
          return hit;
        };
        this.destroy = function () {};
      }]
    };

    var calendar = new root.FullCalendar.Calendar(host, {
      plugins: [pointerTarget],
      schedulerLicenseKey: config.licenseKey,
      initialView: VIEWS[state.mode],
      initialDate: state.date,
      locale: config.locale && config.locale !== 'en' ? config.locale : undefined,
      // The clinic's clock, as the server sends it, in every browser (render.wallTime): a browser
      // whose own clocks change that night would move a visit in the hour they skip.
      timeZone: 'UTC',
      headerToolbar: false,
      height: '100%',
      expandRows: false,
      allDaySlot: false,
      firstDay: firstDay(state.mode),
      weekends: state.mode === 'week' ? !!config.weekends : true,
      slotDuration: minutes(config.everyMin),
      slotHeaderInterval: minutes(config.everyMin),
      slotMinTime: hour(config.startHour, 8),
      slotMaxTime: hour(Math.min(24, Number(config.endHour) + 1), 19),
      slotHeaderFormat: {hour: '2-digit', minute: '2-digit', hour12: false},
      eventTimeFormat: {hour: '2-digit', minute: '2-digit', hour12: false},
      scrollTime: hour(config.startHour, 8),
      nowIndicator: !!config.displayTimeline,
      nowIndicatorLineClass: 'sw-now-line',
      now: function () {
        return new Date(Date.now() + clockAhead);
      },
      slotEventOverlap: false,
      // The height of one line of a visit: a five-minute one still shows the patient's name.
      eventMinHeight: 24,
      eventShortHeight: 40,
      // The same in the timeline, where a visit is as wide as it is long.
      eventMinWidth: 56,
      editable: false,
      eventResourceEditable: true,
      eventDurationEditable: true,
      // Dragging over empty time books it, for a login that may book. A click stays a dateClick
      // (the drag must travel a few pixels first), and a selection keeps to one column of one day.
      selectable: !!config.canEdit,
      selectMinDistance: 5,
      selectAllow: function (span) {
        if (state.mode === 'month' || span.allDay) {
          return false;
        }
        var last = new Date(span.end.getTime() - 1);
        return render.isoDate(span.start) === render.isoDate(last);
      },
      resourceOrder: 'order',
      resourceColumnsWidth: '18%',
      fixedWeekCount: false,
      // The legacy month sheet starts on Sunday and numbers its weeks; a week number opens the
      // week view and a day number the day sheet.
      dayMinWidth: COLUMN_WIDTHS[state.mode],
      views: {
        dayGridMonth: {weekNumbers: true, navLinks: !!config.canDay}
      },
      weekNumberCalculation: monthRow,
      // Not every language of FullCalendar's has it.
      navLinkHint: label('goTo', 'Go to $0'),
      navLinkWeekClick: openWeek,
      navLinkDayClick: openDay,
      dayMaxEvents: false,
      displayEventTime: false,
      resources: [],
      events: [],

      eventContent: function (arg) {
        var kind = arg.event.extendedProps.kind;
        var dto = arg.event.extendedProps.sw;
        if (kind === 'appointment') {
          // Not the copy that follows the pointer during a drag.
          return {domNodes: arg.isMirror ? visitNodes(dto) : lineNodes(dto, partKey(arg))};
        }
        if (kind === 'shift') {
          return {domNodes: render.shiftNodes(doc, dto)};
        }
        return true;
      },
      eventClass: function (arg) {
        var kind = arg.event.extendedProps.kind;
        var dto = arg.event.extendedProps.sw;
        var classes = ['sw-event', 'sw-event-' + kind];
        if (kind === 'appointment') {
          // A row of the timeline is as high as its visits need: nothing is cut off there.
          if (state.mode !== 'timeline') {
            classes.push(arg.isShort ? 'sw-event-line' : 'sw-event-lines');
          }
          if (dto.cancelled) {
            classes.push('Cancelled');
          }
          if (dto.restricted) {
            classes.push('sw-event-restricted');
          }
          if (/^#fff(?:fff)?$/i.test(String(dto.background || ''))) {
            classes.push('sw-event-white');
          }
          if (!dto.valid) {
            classes.push('sw-event-invalid');
          }
        }
        return classes.join(' ');
      },
      backgroundEventContent: function (arg) {
        var kind = arg.event.extendedProps.kind;
        if (kind === 'template') {
          var template = arg.event.extendedProps.sw;
          return {domNodes: range ? render.templateNodes(doc, template, Object.assign({}, range,
            {slotMinutes: columnSlot(template.resourceId, render.wallTime(template.start))}), state.mode === 'timeline') : []};
        }
        if (kind === 'slots') {
          return {domNodes: range ? render.slotNodes(doc, arg.event.extendedProps.sw.slotMinutes, range) : []};
        }
        if (kind === 'holiday') {
          return {domNodes: [render.el(doc, 'span', 'sw-holiday-name', arg.event.extendedProps.sw.name)]};
        }
        return true;
      },
      // The legacy month sheet: ivory days, grey outside the month, the date red on yellow, Sunday
      // red and Saturday green. Holidays (pink) arrive with the range, as background events.
      dayCellClass: function (arg) {
        if (!isMonthView(arg)) {
          return '';
        }
        return arg.isOther ? 'sw-month-other' : 'sw-month-day';
      },
      dayCellTopClass: function (arg) {
        if (!isMonthView(arg)) {
          return '';
        }
        // The week number sits in the first (Sunday) cell of each row: the date goes after it.
        return arg.dow === 0 ? 'sw-month-top sw-month-top-first' : 'sw-month-top';
      },
      dayCellTopInnerClass: function (arg) {
        return isMonthView(arg) ? 'sw-month-date' : '';
      },
      dayHeaderClass: function (arg) {
        if (!isMonthView(arg)) {
          return 'sw-column-head';
        }
        return arg.dow === 0 ? 'sw-dow-sun' : arg.dow === 6 ? 'sw-dow-sat' : '';
      },
      backgroundEventClass: function (arg) {
        return 'sw-bg-' + arg.event.extendedProps.kind;
      },
      resourceDayHeaderContent: function (arg) {
        return headerNodes(arg.resource, arg.date);
      },
      resourceDayHeaderWillUnmount: function (arg) {
        var key = arg.resource ? 'h' + arg.resource.id : null;
        if (key && drawn[key] && (!arg.el || arg.el.contains(drawn[key]))) {
          delete drawn[key];
        }
      },
      resourceDayHeaderClass: function (arg) {
        var dto = arg.resource.extendedProps.sw;
        return 'sw-column-head ' + (dto.order % 2 === 0 ? 'sw-header-a' : 'sw-header-b') + (dto.self ? ' sw-header-self' : '');
      },
      resourceCellContent: function (arg) {
        return headerNodes(arg.resource, null);
      },
      resourceCellWillUnmount: function (arg) {
        var key = arg.resource ? 'h' + arg.resource.id : null;
        if (key && drawn[key] && (!arg.el || arg.el.contains(drawn[key]))) {
          delete drawn[key];
        }
      },
      resourceColumnHeaderContent: function () {
        return {domNodes: [render.el(doc, 'span', 'sw-timeline-heading', label('timeline', 'Timeline'))]};
      },
      resourceLaneClass: function (arg) {
        return unscheduled(arg.resource.extendedProps.sw, parseDay(state.date)) ? 'sw-lane-unscheduled' : '';
      },
      // Beside the template strip, not over it (schedule-workspace.css).
      resourceLaneTopClass: 'sw-lane-top',
      dayLaneInnerClass: 'sw-lane-events',
      slotLaneClass: 'sw-slot-line',
      dayLaneClass: function (arg) {
        var provider = arg.resource ? arg.resource.extendedProps.sw
          : state.mode === 'week' ? resourceById(state.weekProvider) : null;
        return unscheduled(provider, arg.date) ? 'sw-lane sw-lane-unscheduled' : 'sw-lane';
      },
      dayHeaderContent: function (arg) {
        if (state.mode !== 'week') {
          return true;
        }
        var button = render.el(doc, 'button', 'sw-week-day-link', arg.text);
        button.type = 'button';
        button.setAttribute('data-sw-control', 'day');
        button.addEventListener('click', function () {
          navigateTo(render.isoDate(arg.date), 'day');
        });
        var holder = weekHeading(arg.date, button);
        addOutside(holder, state.weekProvider, arg.date);
        drawn['d' + render.isoDate(arg.date)] = holder;
        return {domNodes: [holder]};
      },
      dayHeaderDidMount: function (arg) {
        // FullCalendar tells a screen reader a heading's date and hides the heading that is drawn. The week's
        // has more to say: a button that opens the day, the count, and that nobody is scheduled.
        var heading = state.mode === 'week' ? arg.el.querySelector('[aria-hidden="true"]') : null;
        if (heading) {
          heading.removeAttribute('aria-hidden');
        }
      },
      dayHeaderWillUnmount: function (arg) {
        var key = arg.date ? 'd' + render.isoDate(arg.date) : null;
        if (key && drawn[key] && (!arg.el || arg.el.contains(drawn[key]))) {
          delete drawn[key];
        }
      },
      slotHeaderClass: function (arg) {
        return slotMinute(arg) % 60 === 0 ? 'sw-time-00' : 'sw-time-not00';
      },
      slotHeaderDidMount: function (arg) {
        // The legacy time column: the slot's range on hover, and a click books it when one
        // provider's day is on the screen. Beside several, a pointer has their own columns to click,
        // but the press of a screen reader (a click without a pointer, detail 0) counts as Enter.
        arg.el.setAttribute('data-sw-minute', String(slotMinute(arg)));
        markTime(arg.el);
        exposeTimes();
        arg.el.addEventListener('click', function (event) {
          if (timeProviders().length === 1 || event.detail === 0) {
            bookTime(arg.el);
          }
        });
        arg.el.addEventListener('keydown', timeKey);
        arg.el.addEventListener('focusin', function () {
          markChosen(onTime());
        });
        arg.el.addEventListener('focusout', function () {
          markChosen(false);
        });
      },
      select: function (info) {
        calendar.unselect();
        hideTooltip();
        if (state.mode === 'month' || info.allDay) {
          return;
        }
        var resourceId = info.resource ? info.resource.id : state.mode === 'week' ? state.weekProvider : null;
        var minutes = Math.round((info.end.getTime() - info.start.getTime()) / 60000);
        // A click that slips a few pixels is a selection of one step, and dateClick reports it too.
        if (minutes > (range ? snapMinutes() : Number(config.everyMin) || 15)) {
          book(resourceId, info.start, minutes);
        }
      },
      dateClick: function (info) {
        hideTooltip();
        if (state.mode === 'month') {
          navigateTo(render.isoDate(info.date), 'day');
          return;
        }
        var resourceId = info.resource ? info.resource.id : state.mode === 'week' ? state.weekProvider : null;
        book(resourceId, info.date);
      },
      eventClick: function (info) {
        var kind = info.event.extendedProps.kind;
        var dto = info.event.extendedProps.sw;
        info.jsEvent.preventDefault();
        hideTooltip();
        if (kind === 'shift') {
          navigateTo(dto.date, 'day');
          return;
        }
        if (kind !== 'appointment' || dto.restricted) {
          return;
        }
        var edit = render.editLink(dto, ctx);
        if (edit) {
          root.popupPage(edit.height || 600, edit.width || 860, edit.url);
        }
      },
      eventMouseEnter: showTooltip,
      eventMouseLeave: hideTooltip,
      eventDidMount: function (arg) {
        // Not the copy that follows the pointer during a drag.
        if (arg.event.extendedProps.kind === 'appointment' && !arg.isMirror) {
          drawn[partKey(arg)] = arg.el;
          openableLine(arg.el, arg.event);
        }
      },
      eventWillUnmount: function (arg) {
        var key = partKey(arg);
        if (drawn[key] === arg.el) {
          delete drawn[key];
        }
        var dto = arg.event.extendedProps && arg.event.extendedProps.sw;
        if (dto && arg.el) {
          var cell = arg.el.querySelectorAll('[data-sw-appointment]')[0];
          if (cell) {
            unobserveLine(key, cell);
          }
        }
      },
      // FullCalendar calls the Stop before the Drop or Resize, which counts its move before any
      // load that the Stop let through can answer (answers are handled later, never inside it).
      eventDragStart: function () {
        activeDrags++;
        lastDrag = {};
        hideTooltip();
        clearNotice('notMoved');
      },
      eventDragStop: function (info) {
        activeDrags = Math.max(0, activeDrags - 1);
        flushReload();
        var drag = lastDrag;
        held.unshift(function () {
          if (!drag.moved) {
            sayNotMoved(info.event.extendedProps.sw, info.jsEvent);
          }
        });
        release();
      },
      eventResizeStart: function () {
        activeDrags++;
        hideTooltip();
      },
      eventResizeStop: function () {
        activeDrags = Math.max(0, activeDrags - 1);
        flushReload();
        release();
      },
      // A second drag or resize of an appointment whose move or status change is unanswered, or whose
      // new version has not been read yet, is not let go.
      eventAllow: function (span, dragged) {
        var dto = dragged && dragged.extendedProps ? dragged.extendedProps.sw : null;
        return !(dto && waitsForServer(dto));
      },
      eventDrop: move,
      eventResize: move,
      datesSet: function (info) {
        var startDate = render.isoDate(info.start);
        var endDate = render.isoDate(info.end);
        if (!(startDate <= state.date && state.date < endDate)) {
          // FullCalendar moved the view itself (a month view opens on its first day).
          state.date = state.mode === 'month' ? render.isoDate(info.view.currentStart) : startDate;
        }
        // The grid shows the new dates now: so do the date label, the legacy link and the address,
        // while the range is read (a slot clicked meanwhile books nothing; see book()).
        renderToolbar();
        load();
      }
    });

    var toolbar = toolbarModule.install({config: config, controller: controller, label: label});
    if (quickSearchModule) {
      quickSearchModule.install({
        config: config,
        api: api,
        label: label,
        today: function () {
          return state.date;
        },
        gotoDate: function (date) {
          whenStill(function () {
            unzoomTo(date, dateMode());
          });
        },
        tell: function (text) {
          whenStill(function () {
            root.alert(text);
          });
        },
        openBooking: openBooking,
        sessionEnded: sessionEnded
      });
    }

    if (shortcutsModule) {
      shortcutsModule.install({
        config: config,
        actions: {
          calendar: function () {
            root.popupPage(425, 430, toolbarModule.calendarPopupUrl(ctx, state));
          },
          month: function () {
            whenStill(function () {
              changeMode('month');
            });
          },
          today: function () {
            whenStill(controller.today);
          },
          viewall: function () {
            setViewAll(!state.viewAll);
          },
          logout: function () {
            root.location.href = ctx + '/logoutPage';
          },
          toggleReasons: toggleShownReasons,
          mode: function () {
            return state.mode;
          }
        }
      });
    }

    calendar.render();
    startPolling();
    if (quickSearchModule) {
      quickSearchModule.openPending(config, openBooking);
    }
    SW.calendar = calendar;
    SW.controller = controller;
  }

  /** A failure before the calendar exists: say so where the calendar would be. */
  function showFatal(doc, notices, text) {
    var node = doc.createElement('div');
    node.className = 'sw-notice sw-notice-error';
    node.setAttribute('role', 'alert');
    node.textContent = text;
    (notices || doc.body).appendChild(node);
    var loading = doc.getElementById('sw-loading');
    if (loading) {
      loading.hidden = true;
    }
  }

  if (root.document.readyState === 'loading') {
    root.document.addEventListener('DOMContentLoaded', start);
  } else {
    start();
  }
})(window);
