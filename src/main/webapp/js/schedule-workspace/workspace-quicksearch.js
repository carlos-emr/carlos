/*
 * SPDX-License-Identifier: AGPL-3.0-or-later AND GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * The search and its shortcuts come from the legacy day sheet
 * (appointmentprovideradminday.jsp), where Peter Hutten-Czapski added the patient search in 2026.
 * That part keeps the day sheet's licence, GPL-3.0-or-later, and its notice:
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Schedule Workspace (#7452): the patient quick search of the toolbar.
 *
 * The behaviour is the legacy day sheet's (appointmentprovideradminday.jsp): it searches
 * /demographic/SearchDemographic as the user types, shows each patient with M (master record),
 * E (eChart) and Rx shortcuts, and the Appt badge finds the patient's provider's next free slot
 * (/demographic/FindNextAvailableSlot), moves the schedule to that day and opens the booking form
 * there. The pending booking is kept in sessionStorage under the legacy key (carlosPendingAppt):
 * only scheduling coordinates, never a name. Here a failed search is shown in the dropdown rather
 * than only written to the console.
 */
(function (root, factory) {
  'use strict';
  var quickSearch = factory(root);
  if (typeof module === 'object' && module.exports) {
    module.exports = quickSearch;
  } else {
    root.CarlosScheduleWorkspace = root.CarlosScheduleWorkspace || {};
    root.CarlosScheduleWorkspace.quickSearch = quickSearch;
  }
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  var SEARCH_MIN_LENGTH = 2;
  var DEBOUNCE_DELAY = 300;
  var PENDING_KEY = 'carlosPendingAppt';

  /**
   * The search type the legacy page infers: a comma is a name, eight digits a date of birth, ten
   * digits (with a province or a version code, or without) a health number or a phone number, other
   * digits and separators a phone number, letters then digits a health number, a number then
   * words an address, anything else a name.
   */
  function detectSearchType(query) {
    if (query.indexOf(',') !== -1) {
      return 'name';
    }
    if (/^\d{8}$/.test(query)) {
      return 'dob';
    }
    if (/^(?:[A-Za-z]{2}[\s\-]*)?(?:\d[\s\-().+]*){9}\d[\s\-]*[A-Za-z]{0,2}$/.test(query)) {
      return 'hinOrPhone';
    }
    if (/^[\d\s\-().+]+$/.test(query)) {
      return 'phone';
    }
    if (/^[A-Za-z]{2,4}\d{4,}/i.test(query)) {
      return 'hin';
    }
    if (/^\d+\s+[A-Za-z]/i.test(query)) {
      return 'address';
    }
    return 'name';
  }

  /** "HH:mm" for a start time plus a duration less one minute (the legacy end_time). */
  function endTime(startTime, duration) {
    var parts = String(startTime).split(':');
    var minutes = parseInt(parts[0], 10) * 60 + parseInt(parts[1], 10) + Number(duration) - 1;
    var hours = Math.floor(minutes / 60) % 24;
    var rest = minutes % 60;
    return String(hours).padStart(2, '0') + ':' + String(rest).padStart(2, '0');
  }

  /** The booking form's address, as the legacy page builds it. */
  function bookingUrl(contextPath, booking) {
    var query = new URLSearchParams();
    if (booking.demographicNo !== undefined && booking.demographicNo !== null) {
      query.append('demographic_no', String(booking.demographicNo));
    }
    query.append('provider_no', String(booking.providerNo));
    query.append('bFirstDisp', 'true');
    query.append('year', String(booking.year));
    query.append('month', String(booking.month).padStart(2, '0'));
    query.append('day', String(booking.day).padStart(2, '0'));
    query.append('start_time', String(booking.startTime));
    query.append('end_time', String(booking.endTime || ''));
    query.append('duration', String(booking.duration));
    return contextPath + '/appointment/addappointment?' + query.toString();
  }

  /** Reads and removes the pending booking another page left; null when there is none or it is malformed. */
  function takePending(storage) {
    var pending;
    try {
      var raw = storage.getItem(PENDING_KEY);
      if (!raw) {
        return null;
      }
      storage.removeItem(PENDING_KEY);
      pending = JSON.parse(raw);
    } catch (unavailable) {
      return null;
    }
    if (!pending || typeof pending !== 'object' || !/^\d{1,2}:\d{2}$/.test(String(pending.startTime))
        || !/^[A-Za-z0-9._-]{1,32}$/.test(String(pending.providerNo))
        || !/^\d{4}$/.test(String(pending.year)) || !/^\d{1,2}$/.test(String(pending.month))
        || !/^\d{1,2}$/.test(String(pending.day)) || !/^\d{1,4}$/.test(String(pending.duration))
        || (pending.demographicNo !== undefined && !/^\d{1,10}$/.test(String(pending.demographicNo)))) {
      return null;
    }
    return pending;
  }

  /**
   * Binds the quick search.
   *
   * options: config, api, label(key, fallback), today() (the shown date, yyyy-MM-dd),
   *          gotoDate(yyyy-MM-dd) (moves the schedule to a day view of that date),
   *          tell(text) (an alert that a late answer calls for, once nothing is dragged),
   *          openBooking(url) (opens the booking form, for which there has been no click just before),
   *          sessionEnded() (says the session has ended)
   */
  function install(options) {
    var doc = root.document;
    var config = options.config;
    var ctx = config.contextPath || '';
    var self = config.providerNo;
    var input = doc.getElementById('quickSearch');
    var clearButton = doc.getElementById('quickSearchClear');
    var dropdown = doc.getElementById('quickSearchDropdown');
    var wrapper = doc.getElementById('quickSearchWrapper');
    if (!input || !dropdown || !wrapper) {
      return null;
    }
    var label = options.label;
    var abortController = null;
    var debounceTimer = null;
    var activeIndex = -1;
    // Counts the "Appt" lookups: only the latest one's answer may open the booking form.
    var slotLookup = 0;

    function clear(node) {
      while (node.firstChild) {
        node.removeChild(node.firstChild);
      }
    }

    function show() {
      dropdown.hidden = false;
      input.setAttribute('aria-expanded', 'true');
    }

    /** Drops a search waiting out the debounce and the request in flight, so neither can show rows. */
    function cancelPending() {
      root.clearTimeout(debounceTimer);
      debounceTimer = null;
      if (abortController) {
        abortController.abort();
        abortController = null;
      }
    }

    /**
     * Closes the dropdown and drops its rows, so no patient's name, birth date, health number or
     * telephone number stays in the page once the list is dismissed; whatever search was still
     * coming cannot open it again.
     */
    function hide() {
      cancelPending();
      dropdown.hidden = true;
      clear(dropdown);
      input.setAttribute('aria-expanded', 'false');
      input.removeAttribute('aria-activedescendant');
      activeIndex = -1;
    }

    /** Whether a request failed because the session ended; the page then says so, as for any other. */
    function signedOut(failure) {
      if (!failure || failure.kind !== 'session' || !options.sessionEnded) {
        return false;
      }
      options.sessionEnded();
      return true;
    }

    function encounterUrl(demographicNo) {
      return ctx + '/encounter/IncomingEncounter?demographicNo=' + encodeURIComponent(demographicNo)
        + '&providerNo=' + encodeURIComponent(self) + '&curProviderNo=' + encodeURIComponent(self)
        + '&curDate=' + encodeURIComponent(options.today()) + '&encType=&status=';
    }

    function badge(text, className, title, onClick) {
      var button = doc.createElement('button');
      button.type = 'button';
      button.className = 'qs-badge ' + className;
      button.title = title;
      button.textContent = text;
      button.addEventListener('click', onClick);
      return button;
    }

    function iconAndText(parent, iconClass, text) {
      var icon = doc.createElement('i');
      icon.className = iconClass;
      icon.setAttribute('aria-hidden', 'true');
      parent.appendChild(icon);
      parent.appendChild(doc.createTextNode('\u00a0' + text));
    }

    function message(className, text) {
      var node = doc.createElement('div');
      node.className = className;
      node.textContent = text;
      return node;
    }

    function addPatientLink() {
      var holder = doc.createElement('div');
      holder.className = 'qs-add-link';
      var add = doc.createElement('button');
      add.type = 'button';
      add.className = 'sw-link-button';
      add.textContent = label('quickSearch.addNewPatient', 'Add New Patient');
      add.addEventListener('click', function (event) {
        event.stopPropagation();
        root.popupPage2(ctx + '/demographic/ViewDemographicAddARecordHtm');
        hide();
      });
      holder.appendChild(add);
      return holder;
    }

    function nextAvailable(item, badgeElement) {
      if (typeof item.providerNo !== 'string' || item.providerNo.trim() === '') {
        root.alert(label('quickSearch.noMrpAlert', 'Patient has no Most Responsible Provider assigned.'));
        return;
      }
      var original = badgeElement.textContent;
      badgeElement.textContent = '...';
      badgeElement.disabled = true;
      function restore() {
        badgeElement.textContent = original;
        badgeElement.disabled = false;
      }
      var mine = ++slotLookup;
      options.api.getJson(ctx + '/demographic/FindNextAvailableSlot?providerNos='
        + encodeURIComponent(item.providerNo)).then(function (slot) {
        if (mine !== slotLookup) {
          // Another patient's booking was asked for meanwhile: this form would replace it.
          restore();
          return;
        }
        if (!slot || !slot.found) {
          restore();
          options.tell(label('quickSearch.noSlotsAlert', 'No available slots found in the next {0} days.')
            .replace('{0}', slot && slot.lookaheadDays ? slot.lookaheadDays : 90));
          return;
        }
        var booking = {
          demographicNo: item.demographicNo, providerNo: slot.providerNo, startTime: slot.startTime,
          endTime: endTime(slot.startTime, slot.duration), duration: slot.duration,
          year: slot.year, month: slot.month, day: slot.day
        };
        restore();
        var date = String(slot.year) + '-' + String(slot.month).padStart(2, '0') + '-'
          + String(slot.day).padStart(2, '0');
        options.gotoDate(date);
        options.openBooking(bookingUrl(ctx, booking));
      }).catch(function (failure) {
        restore();
        if (signedOut(failure) || mine !== slotLookup) {
          return;
        }
        options.tell(label('quickSearch.slotErrorAlert', 'Unable to find an available slot. Please try again.'));
      });
      hide();
    }

    function resultRow(item, index) {
      var row = doc.createElement('div');
      row.className = 'qs-result-row' + (index % 2 === 1 ? ' qs-alt' : '');
      row.id = 'qs-result-' + index;
      row.setAttribute('role', 'option');
      row.setAttribute('aria-selected', 'false');
      row.addEventListener('click', function (event) {
        if (event.target.closest && event.target.closest('.qs-badge')) {
          return;
        }
        if (item.demographicNo) {
          root.popupPage(800, 1200, encounterUrl(item.demographicNo));
          hide();
        }
      });

      var line1 = doc.createElement('div');
      line1.className = 'qs-line1';
      var name = doc.createElement('strong');
      name.className = 'qs-patient-name';
      name.textContent = item.formattedName || '';
      if (item.status) {
        var status = doc.createElement('span');
        status.className = 'qs-status-label';
        status.textContent = ' (' + item.status + ')';
        name.appendChild(status);
      }
      line1.appendChild(name);
      var badges = doc.createElement('div');
      badges.className = 'qs-badges';
      badges.appendChild(badge('M', 'qs-badge-m', label('quickSearch.badgeMasterFile', 'Master File'), function (event) {
        event.stopPropagation();
        root.popupPage(800, 1200, ctx + '/demographic/DemographicEdit?demographic_no=' + encodeURIComponent(item.demographicNo));
        hide();
      }));
      badges.appendChild(badge('E', 'qs-badge-e', label('quickSearch.badgeEChart', 'E-Chart'), function (event) {
        event.stopPropagation();
        root.popupPage(800, 1200, encounterUrl(item.demographicNo));
        hide();
      }));
      badges.appendChild(badge('Rx', 'qs-badge-rx', label('quickSearch.badgePrescriptions', 'Prescriptions'), function (event) {
        event.stopPropagation();
        root.popupPage(800, 1200, ctx + (config.rxPath || '/rx/choosePatient') + '?providerNo=' + encodeURIComponent(self)
          + '&demographicNo=' + encodeURIComponent(item.demographicNo));
        hide();
      }));
      line1.appendChild(badges);
      row.appendChild(line1);

      var line2 = doc.createElement('div');
      line2.className = 'qs-line2 qs-muted';
      var dobHin = doc.createElement('span');
      var dobLabel = doc.createElement('strong');
      dobLabel.textContent = label('quickSearch.labelDob', 'DOB:') + ' ';
      dobHin.appendChild(dobLabel);
      dobHin.appendChild(doc.createTextNode((item.formattedDob || '\u2014') + '\u00a0\u00a0'));
      var hinLabel = doc.createElement('strong');
      hinLabel.textContent = label('quickSearch.labelHin', 'HIN:') + ' ';
      dobHin.appendChild(hinLabel);
      dobHin.appendChild(doc.createTextNode(item.hin || '\u2014'));
      line2.appendChild(dobHin);
      var active = !item.status || item.status === 'AC';
      var hasMrp = typeof item.providerNo === 'string' && item.providerNo.trim() !== '';
      // Only a login that may book is offered the booking.
      if (active && hasMrp && config.canEdit) {
        var appointment = badge('Appt', 'qs-badge-appt', label('quickSearch.badgeApptTitle', 'Book next available appointment'),
          function (event) {
            event.stopPropagation();
            nextAvailable(item, appointment);
          });
        line2.appendChild(appointment);
      }
      row.appendChild(line2);

      var line3 = doc.createElement('div');
      line3.className = 'qs-line3 qs-muted';
      var cell = typeof item.cellPhone === 'string' ? item.cellPhone.trim() : '';
      var phone = typeof item.phone === 'string' ? item.phone.trim() : '';
      var email = typeof item.email === 'string' ? item.email.trim() : '';
      if (cell) {
        iconAndText(line3, 'fa-solid fa-mobile-screen-button', cell);
      } else if (phone) {
        iconAndText(line3, 'fa-solid fa-phone', phone);
      }
      if (email) {
        if (cell || phone) {
          line3.appendChild(doc.createTextNode('\u00a0\u00a0'));
        }
        iconAndText(line3, 'fa-solid fa-envelope', email);
      }
      if (!cell && !phone && !email) {
        line3.appendChild(doc.createTextNode('\u2014'));
      }
      row.appendChild(line3);

      var doctor = item.providerName || item.provider || '';
      if (doctor) {
        var line4 = doc.createElement('div');
        line4.className = 'qs-line4 qs-muted';
        iconAndText(line4, 'fa-solid fa-user-doctor', doctor);
        row.appendChild(line4);
      }
      return row;
    }

    function render(data) {
      clear(dropdown);
      input.removeAttribute('aria-activedescendant');
      activeIndex = -1;
      if (!Array.isArray(data) || data.length === 0) {
        dropdown.appendChild(message('qs-no-results', label('quickSearch.noPatientsFound', 'No patients found')));
      } else {
        data.forEach(function (item, index) {
          dropdown.appendChild(resultRow(item, index));
        });
      }
      dropdown.appendChild(addPatientLink());
      show();
    }

    function failed() {
      clear(dropdown);
      dropdown.appendChild(message('qs-no-results sw-quicksearch-failed', label('quickSearch.failed', 'The patient search failed.')));
      dropdown.appendChild(addPatientLink());
      show();
    }

    function search(query) {
      if (abortController) {
        abortController.abort();
        abortController = null;
      }
      if (query.length < SEARCH_MIN_LENGTH) {
        hide();
        return;
      }
      var controller = new root.AbortController();
      abortController = controller;
      // A POST, which keeps the search text out of the server's access log.
      options.api.postForm(ctx + '/demographic/SearchDemographic',
        {jqueryJSON: 'true', term: query, searchType: detectSearchType(query)}, controller.signal
      ).then(function (data) {
        if (abortController === controller) {
          render(data);
        }
      }).catch(function (failure) {
        if (failure && failure.name === 'AbortError') {
          return;
        }
        if (abortController !== controller) {
          return;
        }
        if (signedOut(failure)) {
          hide();
          return;
        }
        failed();
      });
    }

    /** The focus stays in the search box: the box names the row the arrow keys are on, for a screen reader. */
    function updateActive(rows) {
      if (activeIndex < 0) {
        input.removeAttribute('aria-activedescendant');
      }
      Array.prototype.forEach.call(rows, function (row, index) {
        var isActive = index === activeIndex;
        row.classList.toggle('qs-active', isActive);
        row.setAttribute('aria-selected', isActive ? 'true' : 'false');
        if (isActive) {
          input.setAttribute('aria-activedescendant', row.id);
          row.scrollIntoView({block: 'nearest'});
        }
      });
    }

    input.addEventListener('input', function () {
      var query = input.value.trim();
      if (clearButton) {
        clearButton.hidden = !query;
      }
      // The rows on screen answer the previous text: hide them (and drop the search for it) so
      // none can be picked, or arrive, under what is typed now.
      hide();
      debounceTimer = root.setTimeout(function () {
        debounceTimer = null;
        search(query);
      }, DEBOUNCE_DELAY);
    });
    if (clearButton) {
      clearButton.addEventListener('click', function () {
        input.value = '';
        clearButton.hidden = true;
        hide();
        input.focus();
      });
    }
    input.addEventListener('keydown', function (event) {
      // Keys that confirm, choose or cancel an input method's composition (Enter, the arrows,
      // Escape) belong to it, not to the result list.
      if (event.isComposing || event.keyCode === 229) {
        return;
      }
      // Escape and Tab dismiss even while the list is hidden: typing hides it until the debounced
      // search answers, and that answer must not open it after the user has dismissed it.
      if (event.key === 'Escape') {
        hide();
        return;
      }
      if (event.key === 'Tab') {
        // Shown results keep their place, so Tab can reach their Rx, Appt and Add New Patient
        // buttons; focus leaving the search closes them (focusout below).
        if (dropdown.hidden) {
          hide();
        } else {
          cancelPending();
        }
        return;
      }
      // A hidden dropdown has no rows for the keys to pick.
      if (dropdown.hidden) {
        return;
      }
      var rows = dropdown.querySelectorAll('.qs-result-row');
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        activeIndex = Math.min(activeIndex + 1, rows.length - 1);
        updateActive(rows);
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        activeIndex = Math.max(activeIndex - 1, -1);
        updateActive(rows);
      } else if (event.key === 'Enter' && activeIndex >= 0 && rows[activeIndex]) {
        event.preventDefault();
        rows[activeIndex].click();
      }
    });
    // Escape from a result's button closes the list and gives the search box its focus back.
    dropdown.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && !event.isComposing && event.keyCode !== 229) {
        hide();
        input.focus();
      }
    });
    // Focus moving on to a control outside the search closes the results. Focus going nowhere (a
    // press on a result row, which takes no focus, or another window) is left to the click rule:
    // hiding the list then would take the row away before its click.
    wrapper.addEventListener('focusout', function (event) {
      var next = event.relatedTarget;
      if (next && !wrapper.contains(next)) {
        hide();
      }
    });
    doc.addEventListener('click', function (event) {
      if (!wrapper.contains(event.target)) {
        hide();
      }
    });

    return {search: search, hide: hide};
  }

  /**
   * Opens the booking another page left pending (the legacy day sheet's Appt badge navigates to
   * the schedule, which is this page for a user who chose the workspace). openBooking(url) opens it.
   */
  function openPending(config, openBooking) {
    var pending;
    try {
      pending = takePending(root.sessionStorage);
    } catch (unavailable) {
      pending = null;
    }
    if (!pending) {
      return false;
    }
    var url = bookingUrl(config.contextPath || '', pending);
    var open = function () {
      openBooking(url);
    };
    if (root.document.readyState === 'complete') {
      open();
    } else {
      root.addEventListener('load', open, {once: true});
    }
    return true;
  }

  return {
    PENDING_KEY: PENDING_KEY,
    detectSearchType: detectSearchType,
    endTime: endTime,
    bookingUrl: bookingUrl,
    takePending: takePending,
    install: install,
    openPending: openPending
  };
});
