/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/**
 * The search that waits while a DHDR window goes to ONE ID and back (plan section 6.5).
 *
 * A user can have DHDR open for two patients in two windows of one CARLOS session, so the
 * waiting search belongs to the window: it is kept in sessionStorage, which belongs to one
 * window and survives the trip to ONE ID. The note holds the patient number, the period on
 * screen and the time, and nothing else: no name, health card number, result or token.
 *
 * A second entry, the auto-connect mark, records that the page connected without being asked
 * (SSO01.01), so that it does so only once: if the search after the return again answers
 * "connect ONE ID", the page shows the button instead of going round again.
 *
 * Loaded by the DHDR page and by dhdr/resume, the page ONE ID returns to.
 *
 * @since 2026-12-08
 */
(function (window) {
    'use strict';

    var NOTE_KEY = 'carlos.dhdr.waitingSearch';
    var MARK_KEY = 'carlos.dhdr.autoConnect';
    var DEFAULT_MAX_AGE_MINUTES = 15;
    var MODES = ['DAYS_BACK', 'DATE_RANGE', 'ALL_EVENTS'];

    function storage() {
        try {
            return window.sessionStorage;
        } catch (blocked) {
            return null; // storage switched off: nothing waits, the user searches again
        }
    }

    function read(key) {
        var store = storage();
        if (!store) {
            return null;
        }
        try {
            var raw = store.getItem(key);
            return raw ? JSON.parse(raw) : null;
        } catch (unreadable) {
            store.removeItem(key);
            return null;
        }
    }

    function write(key, value) {
        var store = storage();
        if (!store) {
            return false;
        }
        try {
            store.setItem(key, JSON.stringify(value));
            return true;
        } catch (full) {
            return false;
        }
    }

    function remove(key) {
        var store = storage();
        if (store) {
            store.removeItem(key);
        }
    }

    function isWholeNumber(value) {
        return typeof value === 'string' && /^[1-9][0-9]{0,9}$/.test(value);
    }

    function isFresh(savedAt, maxAgeMinutes) {
        var limit = (maxAgeMinutes || DEFAULT_MAX_AGE_MINUTES) * 60 * 1000;
        var age = Date.now() - savedAt;
        return typeof savedAt === 'number' && age >= 0 && age <= limit;
    }

    /** Keeps only the fields a period has, each as a short string. */
    function cleanPeriod(period) {
        var source = period || {};
        var mode = MODES.indexOf(source.mode) >= 0 ? source.mode : 'DAYS_BACK';
        function short(value) {
            return typeof value === 'string' ? value.slice(0, 10) : '';
        }
        return {mode: mode, days: short(source.days), from: short(source.from), to: short(source.to)};
    }

    /**
     * Notes the search to run when this window comes back from ONE ID.
     *
     * @param {string} demographicNo the page's own patient
     * @param {{mode:string, days:string, from:string, to:string}} period the period on screen
     */
    function writeNote(demographicNo, period) {
        if (!isWholeNumber(String(demographicNo))) {
            return false;
        }
        return write(NOTE_KEY, {demographicNo: String(demographicNo), period: cleanPeriod(period), savedAt: Date.now()});
    }

    /**
     * Reads the waiting note without removing it, for dhdr/resume. A stale or malformed note is
     * removed and gives null.
     *
     * @param {number} maxAgeMinutes how old a note may be
     * @return {{demographicNo:string, period:Object}|null}
     */
    function peekNote(maxAgeMinutes) {
        var note = read(NOTE_KEY);
        if (!note || !isWholeNumber(note.demographicNo) || !isFresh(note.savedAt, maxAgeMinutes)) {
            remove(NOTE_KEY);
            return null;
        }
        return {demographicNo: note.demographicNo, period: cleanPeriod(note.period)};
    }

    /**
     * Takes the waiting note for a DHDR page: removes whatever note there is and returns its
     * period only when it names this page's own patient and is fresh.
     *
     * @param {string} demographicNo the page's own patient
     * @param {number} maxAgeMinutes how old a note may be
     * @return {Object|null} the period to search, or null
     */
    function takeNote(demographicNo, maxAgeMinutes) {
        var note = peekNote(maxAgeMinutes);
        remove(NOTE_KEY);
        if (!note || note.demographicNo !== String(demographicNo)) {
            return null;
        }
        return note.period;
    }

    function markAutoConnect() {
        return write(MARK_KEY, {savedAt: Date.now()});
    }

    /** Whether this window connected by itself within the last 15 minutes. */
    function hasAutoConnectMark() {
        var mark = read(MARK_KEY);
        if (!mark || !isFresh(mark.savedAt, DEFAULT_MAX_AGE_MINUTES)) {
            remove(MARK_KEY);
            return false;
        }
        return true;
    }

    function clearAutoConnectMark() {
        remove(MARK_KEY);
    }

    /** The CSRF token the page holds, from its bootstrap input or a form CSRFGuard filled. */
    function csrfToken() {
        var inputs = window.document.querySelectorAll('input[name="CSRF-TOKEN"]');
        for (var i = 0; i < inputs.length; i++) {
            if (inputs[i].value) {
                return inputs[i].value;
            }
        }
        return '';
    }

    /**
     * Posts the ONE ID connect form in this window, after making sure it carries the token.
     *
     * @param {HTMLFormElement} form the page's connect form
     * @return {boolean} false when no token could be found, so nothing was sent
     */
    function submitConnect(form) {
        var token = csrfToken();
        if (!token) {
            return false;
        }
        var field = form.querySelector('input[name="CSRF-TOKEN"]');
        if (!field) {
            field = window.document.createElement('input');
            field.type = 'hidden';
            field.name = 'CSRF-TOKEN';
            form.appendChild(field);
        }
        if (!field.value) {
            field.value = token;
        }
        form.submit();
        return true;
    }

    /**
     * A link or navigation to one of CARLOS's own pages, built from a path the server rendered
     * into the page (the context path, a route). Only plain absolute path segments are accepted,
     * and the URL starts with this page's own origin, so the value can never supply a scheme
     * (javascript:) or another host.
     *
     * @param {string} path the absolute path, such as "/carlos/oneId/uaoSelect"
     * @return {?string} the same-origin URL, or null when the path is not a plain absolute path
     */
    function localUrl(path) {
        if (typeof path !== 'string' || !/^(\/[A-Za-z0-9._~%-]+)+$/.test(path)) {
            return null;
        }
        return window.location.origin + path;
    }

    /** dhdr/resume: returns the window to its patient's DHDR page, or says what to do. */
    function resume() {
        var root = window.document.getElementById('dhdrResume');
        if (!root) {
            return;
        }
        var maxAge = parseInt(root.getAttribute('data-max-age-minutes'), 10) || DEFAULT_MAX_AGE_MINUTES;
        var note = peekNote(maxAge);
        var historyUrl = localUrl(root.getAttribute('data-history-path'));
        if (note && historyUrl) {
            window.location.replace(historyUrl + '?demographicNo=' + encodeURIComponent(note.demographicNo));
            return;
        }
        var waiting = window.document.getElementById('dhdrResumeWaiting');
        var nothing = window.document.getElementById('dhdrResumeNothing');
        if (waiting) {
            waiting.hidden = true;
        }
        if (nothing) {
            nothing.hidden = false;
        }
    }

    window.CarlosDhdrReconnect = {
        writeNote: writeNote,
        peekNote: peekNote,
        takeNote: takeNote,
        markAutoConnect: markAutoConnect,
        hasAutoConnectMark: hasAutoConnectMark,
        clearAutoConnectMark: clearAutoConnectMark,
        csrfToken: csrfToken,
        submitConnect: submitConnect,
        localUrl: localUrl
    };

    if (window.document.readyState === 'loading') {
        window.document.addEventListener('DOMContentLoaded', resume);
    } else {
        resume();
    }
})(window);
