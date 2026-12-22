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

  /** Notices that stay until dismissed or replaced; the others clear themselves. */
  var TRANSIENT = {moved: 4000, rangeLoading: 4000};

  function minutes(count) {
    var value = Math.max(1, Math.min(240, Number(count) || 15));
    return String(Math.floor(value / 60)).padStart(2, '0') + ':' + String(value % 60).padStart(2, '0') + ':00';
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
    // A drag or resize in progress, and moves the server has not answered yet. While either is
    // non-zero the event sources must not be replaced: FullCalendar's revert() and the drop it is
    // finishing hold the instances on the screen, and a replacement would leave a stale copy
    // beside the reverted one. A load asked for meanwhile runs once both are back to zero.
    var activeDrags = 0;
    var pendingMoves = 0;
    // Counts the views opened (day, week, month, timeline): a move answered after another was opened
    // is not undone there.
    var viewsShown = 0;
    // Appointments whose move the server has not answered: held where they were dropped, so a
    // second drag cannot start from a position the first move's revert would undo.
    var moving = {};
    // Appointments whose status was just changed: held until a range brings their new version.
    var outdated = {};
    var pendingReload = false;
    // A reason or cancelled-visibility change made during a drag or a move, drawn once it settles.
    var pendingRedraw = false;
    var stopped = false;
    var pollTimer = null;
    var shownNotices = {};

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
        node.appendChild(button);
      });
      var close = doc.createElement('button');
      close.type = 'button';
      close.className = 'sw-notice-close';
      close.setAttribute('aria-label', label('dismiss', 'Dismiss'));
      close.textContent = '\u00d7';
      close.addEventListener('click', function () {
        clearNotice(kind);
      });
      node.appendChild(close);
      notices.appendChild(node);
      shownNotices[kind] = node;
      if (TRANSIENT[kind]) {
        root.setTimeout(function () {
          if (shownNotices[kind] === node) {
            clearNotice(kind);
          }
        }, TRANSIENT[kind]);
      }
    }

    function clearNotice(kind) {
      var node = shownNotices[kind];
      if (node && node.parentNode) {
        node.parentNode.removeChild(node);
      }
      delete shownNotices[kind];
    }

    function sessionEnded() {
      stopped = true;
      stopPolling();
      notice('sessionExpired', {actions: [{label: label('signIn', 'Sign in again'), href: ctx + '/'}]});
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
        notice('csrfFailed', {actions: [{label: label('reload', 'Reload page'), run: reloadPage}]});
        return;
      }
      if (kind === 'network') {
        notice('networkError', {actions: action === 'load' ? [{label: label('retry', 'Retry'), run: load}] : []});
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
      notice('loadFailed', {actions: [{label: label('retry', 'Retry'), run: load}]});
    }

    function reloadPage() {
      root.location.reload();
    }

    /** Opens the view shown now again from the server: its settings, selectors and messages. */
    function reopenPage() {
      root.location.href = toolbarModule.workspaceUrl(ctx, state);
    }

    // ----------------------------------------------------------- popups, sync

    var sync = syncModule.install({
      config: config,
      refresh: function () {
        load();
      },
      reloadPage: function () {
        // refresh1(), after the preferences or the provider finder have saved something: the page
        // is read again for its new settings, and a zoomed view is left, as on the legacy page.
        if (state.zoomProvider) {
          state.zoomProvider = null;
          reopenPage();
          return;
        }
        reloadPage();
      },
      notify: function (kind) {
        notice(kind, {level: 'warning'});
      }
    });

    /**
     * The top menu's Schedule tab while the page was opened with every provider shown. From another
     * view it goes back to the day sheet; on the day sheet it switches between every provider and
     * the scheduled ones, as the legacy page's reloads do (syncMenu keeps its key in step).
     */
    root.review = function (key) {
      if (state.mode !== 'day' && allowed('day')) {
        changeMode('day');
        return;
      }
      setViewAll(String(key) === '1');
    };

    function syncMenu() {
      var tab = doc.querySelector('[data-menu-action="review"]');
      if (tab) {
        tab.setAttribute('data-review-key', state.viewAll ? '0' : '1');
      }
    }

    /**
     * Records the appointment the next chart opens for (/provider/ViewStoreApptInSession). Best
     * effort, as on the legacy page: without it the chart names no current visit. The answer is
     * empty, so it is read and dropped rather than parsed.
     */
    function storeAppointment(appointmentNo) {
      return api.csrfToken().then(function (token) {
        return root.fetch(ctx + '/provider/ViewStoreApptInSession', {
          method: 'POST', credentials: 'same-origin', cache: 'no-store',
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            'X-Requested-With': 'XMLHttpRequest',
            'CSRF-TOKEN': token
          },
          body: 'appointment_no=' + encodeURIComponent(appointmentNo)
        });
      }).then(function (response) {
        return response.text();
      }).catch(function () {
        // The chart still opens; it just names no current visit.
      });
    }

    /**
     * POSTs a link's parameters to a window, as the legacy postViaForm does: a named one, or a new
     * tab for a login that opens tabs. The window is opened here, inside the click: once the token
     * has been waited for, a browser may no longer count an opening as the user's and block it.
     */
    function postToWindow(url, windowName, height, width) {
      var tab = sync.mode() === 'tab';
      var target = tab ? windowName + '-' + Date.now() : windowName;
      var opened = tab ? root.open('', target)
        : root.open('', target, syncModule.features(height || 700, width || 720));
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
        if (opened && !opened.closed) {
          opened.close();
        }
        report(failure, 'link');
      });
    }

    /** Opens a link from a cell or a header the way the legacy page opens it. */
    function openLink(link, appointment) {
      if (!render.openable(link, ctx, root.location.href)) {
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
      if (appointment && (link.kind === 'encounter' || link.kind === 'master' || link.kind === 'rx')) {
        storeAppointment(appointment.appointmentNo);
      }
      if (link.kind === 'encounter' && sync.mode() === 'tab') {
        sync.openTab(link.url);
        return;
      }
      sync.openWindow(height, width, link.url, link.window || (link.width ? 'apptProvider' : 'apptProviderSearch'));
    }

    // -------------------------------------------------------------- booking

    // The server writes a template's times to the second ("2026-12-21T09:00:00"), a clicked or
    // selected time is read to the minute. Compare minutes: as text, the longer form of a minute
    // sorts after the shorter one, and a slot would miss the template that starts with it.
    function minuteOf(time) {
      return String(time).slice(0, 16);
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
      var slot = range ? range.slotMinutes : config.everyMin;
      var templates;
      var duration;
      if (selectedMinutes) {
        templates = templatesIn(resourceId, date, selectedMinutes);
        duration = String(selectedMinutes);
      } else {
        var template = templateAt(resourceId, date);
        templates = template ? [template] : [];
        duration = template && template.duration ? String(template.duration) : '';
      }
      var length = selectedMinutes || Math.max(1, slot);
      var end = new Date(date.getTime() + (length - 1) * 60000);
      var query = new URLSearchParams();
      query.append('provider_no', resourceId);
      query.append('bFirstDisp', 'true');
      query.append('year', String(date.getFullYear()));
      query.append('month', String(date.getMonth() + 1));
      query.append('day', String(date.getDate()));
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
      if (ownWindow) {
        root.popupPage(600, 860, url);
      } else {
        root.popupPage2(url, 'appointment', 600, 860);
      }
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
      return arg && arg.date ? arg.date.getHours() * 60 + arg.date.getMinutes() : 0;
    }

    /** The one provider whose column is on the screen in the day and week views, else null. */
    function singleProvider() {
      if (state.mode === 'week') {
        return state.weekProvider || null;
      }
      return range && range.resources.length === 1 ? range.resources[0].id : null;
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

    function changeStatus(appointment) {
      if (!config.canEdit || !appointment.nextStatus) {
        return;
      }
      var key = String(appointment.appointmentNo);
      if (statusPending[key]) {
        return;
      }
      statusPending[key] = true;
      api.postForm(ctx + '/schedule/workspace/status', {
        appointmentNo: appointment.appointmentNo,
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
        load();
      }).catch(function (failure) {
        delete statusPending[key];
        report(failure, 'status');
      });
    }

    // -------------------------------------------------------------- moves

    function moveEnd(event, appointment) {
      if (event.end) {
        return event.end;
      }
      var length = new Date(appointment.end) - new Date(appointment.start);
      return new Date(event.start.getTime() + Math.max(length, 60000));
    }

    function confirmText(tokens) {
      return tokens.map(function (token) {
        return label(token, token);
      }).join('\n\n');
    }

    function move(info) {
      var event = info.event;
      var appointment = event.extendedProps.sw;
      var target = info.newResource ? info.newResource.id : appointment.resourceId;
      if (config.confirmRiskyDrag) {
        if (appointment.billed && !root.confirm(label('confirmMoveBilled', 'This appointment is billed. Move it anyway?'))) {
          info.revert();
          return;
        }
        if (target !== appointment.resourceId
            && !root.confirm(label('confirmMoveProvider', 'Move this appointment to another provider?'))) {
          info.revert();
          return;
        }
      }
      var fields = {
        appointmentNo: appointment.appointmentNo,
        editVersion: appointment.editVersion,
        providerNo: target,
        start: render.isoMinute(event.start),
        end: render.isoMinute(moveEnd(event, appointment))
      };
      var shownOn = viewsShown;
      pendingMoves++;
      moving[appointment.id] = true;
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
          notice('moved', {level: 'success'});
          load();
        }).catch(function (failure) {
          var asked = failure && failure.kind === 'confirm' ? failure.confirm.filter(function (code) {
            return acknowledged.indexOf(code) < 0;
          }) : [];
          if (asked.length) {
            if (root.confirm(confirmText(asked))) {
              send(acknowledged.concat(asked));
              return;
            }
            revert();
            settled();
            flushReload();
            return;
          }
          revert();
          settled();
          report(failure, 'move');
          // The revert shows where the drag started, which need not be where the server has it: a
          // failure without a reason (no answer, a server error, an answer that could not be read)
          // may have stored the move after all. Read the range again, whatever the polling
          // setting; a failed read says so and offers Retry. A reasoned refusal (a rule, the
          // CSRF guard, a lost session, a missing right) stored nothing, and a stale or missing
          // appointment has already been reloaded by report().
          if (!failure || failure.kind === 'network' || failure.kind === 'failed') {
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
      var box = info.el.getBoundingClientRect();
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
        list.push({
          id: 'a' + appointment.id,
          resourceId: appointment.resourceId,
          start: appointment.start,
          end: appointment.end,
          title: appointment.restricted ? label('restricted', 'Occupied (Restricted)') : (appointment.name || ''),
          editable: !!(config.canEdit && appointment.editable && !appointment.restricted),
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
          color: render.safeColour(template.colour) || undefined,
          extendedProps: {kind: 'template', sw: template}
        });
      });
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

    /** Puts the current range on the calendar in one batch. */
    function apply(force) {
      // The cell a tooltip belongs to is about to be replaced.
      hideTooltip();
      var slot = range ? range.slotMinutes + '|' + range.slotMinTime + '|' + range.slotMaxTime : '';
      var nextResources = JSON.stringify(range ? range.resources : []);
      calendar.batchRendering(function () {
        if (range && slot !== slotKey) {
          slotKey = slot;
          calendar.setOption('slotDuration', minutes(range.slotMinutes));
          calendar.setOption('slotHeaderInterval', minutes(range.slotMinutes));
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
      if (state.mode === 'week' && range && range.resources.length === 1) {
        // The week's provider need not have been on the view it was opened from.
        setWeekName(range.resources[0]);
      }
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
        if (!shownNotices[kind]) {
          notice(kind, {level: 'warning', text: label(kind, label('warning.other', 'Some schedule details could not be loaded.'))});
        }
      });
      renderToolbar();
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

    function interacting() {
      return activeDrags > 0 || pendingMoves > 0;
    }

    /** Runs the load or the redraw asked for during a drag or a move, once none is left. */
    function flushReload() {
      if (interacting()) {
        return;
      }
      if (pendingReload) {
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
        return Promise.resolve();
      }
      if (interacting()) {
        if (!poll) {
          pendingReload = true;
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
      }
      return api.getJson(url, controller.signal).then(function (answer) {
        if (mine !== sequence) {
          return;
        }
        if (interacting()) {
          // Started before the drag or move: its events would replace the ones being moved.
          pendingReload = true;
          return;
        }
        range = answer;
        rangeKey = JSON.stringify(parameters);
        outdated = {};
        var force = pendingRedraw;
        pendingRedraw = false;
        apply(force);
        clearNotice('loadFailed');
        clearNotice('networkError');
        clearNotice('rangeLoading');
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
        if (mine === sequence) {
          report(failure, 'load');
        }
      }).then(function () {
        if (inFlight === controller) {
          inFlight = null;
        }
        if (!poll) {
          setBusy(-1);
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
      if (!seconds || seconds < 10 || stopped) {
        return;
      }
      pollTimer = root.setInterval(function () {
        if (!doc.hidden) {
          load(true);
        }
      }, seconds * 1000);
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
      renderMiniMonths();
      syncMenu();
      try {
        root.history.replaceState(null, '', toolbarModule.workspaceUrl(ctx, state));
      } catch (refused) {
        // The address bar keeps the first view; reloading still works from the toolbar.
      }
    }

    // ----------------------------------------------------------- month strip

    var miniMonths = doc.getElementById('sw-mini-months');

    /** A date's name in the page's language, English when the browser does not know it. */
    function dateName(date, format) {
      try {
        return new Intl.DateTimeFormat(config.locale || 'en', format).format(date);
      } catch (unknownLocale) {
        return new Intl.DateTimeFormat('en', format).format(date);
      }
    }

    /**
     * The legacy month page's strip below the calendar: last month and next month, each with its
     * Last Month or Next Month link, its weeks opening the week view and its days the day view.
     * Shown in the month view only.
     */
    function renderMiniMonths() {
      if (!miniMonths) {
        return;
      }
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
        weekdays.push(dateName(new Date(2026, 0, 4 + dow), {weekday: 'short'}));
      }
      [-1, 1].forEach(function (offset) {
        var first = new Date(shown.getFullYear(), shown.getMonth() + offset, 1);
        var section = render.el(doc, 'section', 'sw-mini-month ' + (offset < 0 ? 'sw-mini-prev' : 'sw-mini-next'));
        var heading = render.el(doc, 'div', 'sw-mini-heading');
        var nav = render.el(doc, 'button', 'sw-mini-nav');
        nav.type = 'button';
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
          first.getFullYear() + '-' + (first.getMonth() + 1) + ' ' + dateName(first, {month: 'long'}));
        heading.appendChild(offset < 0 ? nav : caption);
        heading.appendChild(offset < 0 ? caption : nav);
        section.appendChild(heading);
        section.appendChild(render.miniMonthGrid(doc, first.getFullYear(), first.getMonth(), {
          weekdays: weekdays,
          weekLabel: label('miniWeek', 'Week'),
          weekTitle: label('weekView', 'Week view'),
          highlightDay: shown.getDate(),
          onWeek: allowed('week') ? openWeek : null,
          onDay: allowed('day') ? openDay : null
        }));
        miniMonths.appendChild(section);
      });
      miniMonths.hidden = false;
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
     * The date a week view opens on. Without weekends the week runs from Monday to Friday, and a
     * Sunday means the week after it: the row it starts on the month sheet, and the week the legacy
     * page shows. FullCalendar would take the week before.
     */
    function weekDate(date, mode) {
      var sunday = mode === 'week' && !config.weekends && toolbarModule.parseDate(date).getDay() === 0;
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
          calendar.setOption('weekends', mode === 'week' ? !!config.weekends : true);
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

    function zoom(resourceId) {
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
    });

    // Choices not answered yet, and whether the page is to be opened again once there are none.
    var contextPending = 0;
    var reopenDue = false;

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
          sessionOnly.hidden = answer.persisted !== false;
        }
        state.zoomProvider = null;
        resourcesKey = '';
        // A week is one provider's: after another group or site, that provider may not be in the
        // view (the server would refuse the week), so go back to the day of the new view, as the
        // legacy page does. A week opened next, from any view, starts from the new view too.
        state.weekProvider = null;
        if ('site' in fields) {
          reopenDue = true;
          if (state.mode === 'week') {
            state.mode = 'day';
          }
          return;
        }
        if (reopenDue) {
          return;
        }
        if (state.mode === 'week') {
          if (navigateTo(state.date, 'day')) {
            return;
          }
        }
        load();
      }, function (failure, unknown) {
        if (unknown) {
          // Never answered: the server may be using the new choice or the old one, and the choice may
          // still be on its way. Close the selectors until the page has been loaded again.
          ['mygroup_no', 'site'].forEach(function (id) {
            var selector = doc.getElementById(id);
            if (selector) {
              selector.disabled = true;
            }
          });
          notice('contextUnknown', {actions: [{label: label('reload', 'Reload page'), run: reloadPage}]});
          return;
        }
        report(failure, 'context');
      }).then(function () {
        contextPending--;
        if (reopenDue && contextPending === 0) {
          reopenPage();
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
      refresh: function () {
        load();
      }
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

    function headerNodes(resource, date) {
      var dto = resource.extendedProps.sw;
      var options = Object.assign({}, headerOptions, {zoomed: !!state.zoomProvider});
      return {domNodes: render.resourceHeaderNodes(doc, dto, dayOf(dto, date || parseDay(state.date)), options)};
    }

    function parseDay(value) {
      return toolbarModule.parseDate(value);
    }

    function unscheduled(resource, date) {
      var day = dayOf(resource, date);
      return day !== null && !day.scheduled;
    }

    var calendar = new root.FullCalendar.Calendar(host, {
      schedulerLicenseKey: config.licenseKey,
      initialView: VIEWS[state.mode],
      initialDate: state.date,
      locale: config.locale && config.locale !== 'en' ? config.locale : undefined,
      timeZone: 'local',
      headerToolbar: false,
      height: '100%',
      expandRows: false,
      allDaySlot: false,
      firstDay: config.weekends ? 0 : 1,
      weekends: state.mode === 'week' ? !!config.weekends : true,
      slotDuration: minutes(config.everyMin),
      slotHeaderInterval: minutes(config.everyMin),
      slotMinTime: hour(config.startHour, 8),
      slotMaxTime: hour(Math.min(24, Number(config.endHour) + 1), 19),
      slotHeaderFormat: {hour: '2-digit', minute: '2-digit', hour12: false},
      eventTimeFormat: {hour: '2-digit', minute: '2-digit', hour12: false},
      scrollTime: hour(config.startHour, 8),
      nowIndicator: !!config.displayTimeline,
      slotEventOverlap: false,
      eventMinHeight: 16,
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
      views: {
        dayGridMonth: {firstDay: 0, weekNumbers: true, navLinks: !!config.canDay}
      },
      weekNumberCalculation: monthRow,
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
          return {domNodes: render.appointmentNodes(doc, dto, {
            contextPath: ctx,
            base: root.location.href,
            canEdit: !!config.canEdit,
            showReason: reasonShown(dto.resourceId),
            label: label,
            open: function (link) {
              openLink(link, dto);
            },
            changeStatus: changeStatus
          })};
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
          if (dto.cancelled) {
            classes.push('Cancelled');
          }
          if (dto.restricted) {
            classes.push('sw-event-restricted');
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
          return {domNodes: render.templateNodes(doc, arg.event.extendedProps.sw)};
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
          return '';
        }
        return arg.dow === 0 ? 'sw-dow-sun' : arg.dow === 6 ? 'sw-dow-sat' : '';
      },
      backgroundEventClass: function (arg) {
        return 'sw-bg-' + arg.event.extendedProps.kind;
      },
      resourceDayHeaderContent: function (arg) {
        return headerNodes(arg.resource, arg.date);
      },
      resourceDayHeaderClass: function (arg) {
        var dto = arg.resource.extendedProps.sw;
        return (dto.order % 2 === 0 ? 'sw-header-a' : 'sw-header-b') + (dto.self ? ' sw-header-self' : '');
      },
      resourceCellContent: function (arg) {
        return headerNodes(arg.resource, null);
      },
      resourceColumnHeaderContent: function () {
        return {domNodes: [render.el(doc, 'span', 'sw-timeline-heading', label('timeline', 'Timeline'))]};
      },
      resourceLaneClass: function (arg) {
        return unscheduled(arg.resource.extendedProps.sw, parseDay(state.date)) ? 'sw-lane-unscheduled' : '';
      },
      dayLaneClass: function (arg) {
        if (arg.resource) {
          return unscheduled(arg.resource.extendedProps.sw, arg.date) ? 'sw-lane-unscheduled' : '';
        }
        if (state.mode === 'week') {
          return unscheduled(resourceById(state.weekProvider), arg.date) ? 'sw-lane-unscheduled' : '';
        }
        return '';
      },
      dayHeaderContent: function (arg) {
        if (state.mode !== 'week') {
          return true;
        }
        var holder = render.el(doc, 'div', 'sw-week-day');
        var button = render.el(doc, 'button', 'sw-week-day-link', arg.text);
        button.type = 'button';
        button.addEventListener('click', function () {
          navigateTo(render.isoDate(arg.date), 'day');
        });
        holder.appendChild(button);
        var day = dayOf(resourceById(state.weekProvider), arg.date);
        if (day) {
          holder.appendChild(render.el(doc, 'span', 'sw-week-count', '(' + day.count + ')'));
          if (!day.scheduled) {
            holder.appendChild(render.el(doc, 'span', 'sw-not-scheduled', '[' + label('notOnSchedule', 'not on Schedule') + ']'));
          }
        }
        return {domNodes: [holder]};
      },
      slotHeaderClass: function (arg) {
        return slotMinute(arg) % 60 === 0 ? 'sw-time-00' : 'sw-time-not00';
      },
      slotHeaderDidMount: function (arg) {
        // The legacy time column: the slot's range on hover, and a click books it when one
        // provider is on the screen (each of several providers had a time column of their own).
        var start = slotMinute(arg);
        arg.el.title = render.slotRangeTitle(start, (range && range.slotMinutes) || Number(config.everyMin) || 15);
        arg.el.addEventListener('click', function () {
          var provider = singleProvider();
          if (provider && state.mode !== 'month') {
            var day = toolbarModule.parseDate(state.date);
            book(provider, new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(start / 60), start % 60));
          }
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
        if (minutes > 0) {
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
      // FullCalendar calls the Stop before the Drop or Resize, which counts its move before any
      // load that the Stop let through can answer (answers are handled later, never inside it).
      eventDragStart: function () {
        activeDrags++;
        hideTooltip();
      },
      eventDragStop: function () {
        activeDrags = Math.max(0, activeDrags - 1);
        flushReload();
      },
      eventResizeStart: function () {
        activeDrags++;
        hideTooltip();
      },
      eventResizeStop: function () {
        activeDrags = Math.max(0, activeDrags - 1);
        flushReload();
      },
      // A second drag or resize of an appointment whose move is unanswered, or whose new version
      // has not been read yet, is not let go.
      eventAllow: function (span, dragged) {
        var dto = dragged && dragged.extendedProps ? dragged.extendedProps.sw : null;
        return !(dto && (moving[dto.id] || outdated[dto.id]));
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
          unzoomTo(date, dateMode());
        },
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
            changeMode('month');
          },
          today: controller.today,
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
    if (typeof root.refreshAllTabAlerts === 'function') {
      root.refreshAllTabAlerts();
    }
    if (quickSearchModule) {
      quickSearchModule.openPending(config);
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
