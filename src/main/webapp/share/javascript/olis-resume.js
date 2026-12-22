/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
 * Window-scoped sessionStorage bridge for resuming an Ontario OLIS search after ONE ID
 * step-up or reconnect (/olis/resume). Stores only the patient demographic number and non-PHI
 * filter metadata — never names, health card numbers, tokens, or lab payloads.
 *
 * @since 2026-12-20
 */
(function (window) {
    'use strict';

    var STORAGE_KEY = 'carlos.olis.waitingSearch';
    var DEFAULT_MAX_AGE_MINUTES = 15;

    function getStorage() {
        try {
            return window.sessionStorage;
        } catch (err) {
            return null;
        }
    }

    function isPositiveIntString(value) {
        return typeof value === 'string' && /^[1-9][0-9]{0,9}$/.test(value);
    }

    function isFresh(savedAt, maxAgeMinutes) {
        var limitMs = (maxAgeMinutes || DEFAULT_MAX_AGE_MINUTES) * 60 * 1000;
        var age = Date.now() - savedAt;
        return typeof savedAt === 'number' && age >= 0 && age <= limitMs;
    }

    function saveWaitingSearch(note) {
        var store = getStorage();
        if (!store || !note) {
            return false;
        }
        var record = {
            demographicNo: note.demographicNo ? String(note.demographicNo) : '',
            transport: note.transport === 'HL7_SOAP' ? 'HL7_SOAP' : 'FHIR_R4',
            startDate: typeof note.startDate === 'string' ? note.startDate : '',
            endDate: typeof note.endDate === 'string' ? note.endDate : '',
            savedAt: Date.now()
        };
        try {
            store.setItem(STORAGE_KEY, JSON.stringify(record));
            return true;
        } catch (err) {
            return false;
        }
    }

    function peekWaitingSearch(maxAgeMinutes) {
        var store = getStorage();
        if (!store) {
            return null;
        }
        try {
            var raw = store.getItem(STORAGE_KEY);
            if (!raw) {
                return null;
            }
            var parsed = JSON.parse(raw);
            if (!parsed || !isFresh(parsed.savedAt, maxAgeMinutes)) {
                store.removeItem(STORAGE_KEY);
                return null;
            }
            return parsed;
        } catch (err) {
            store.removeItem(STORAGE_KEY);
            return null;
        }
    }

    function consumeWaitingSearch(maxAgeMinutes) {
        var store = getStorage();
        if (!store) {
            return null;
        }
        try {
            var raw = store.getItem(STORAGE_KEY);
            store.removeItem(STORAGE_KEY);
            if (!raw) {
                return null;
            }
            var parsed = JSON.parse(raw);
            if (!parsed || !isFresh(parsed.savedAt, maxAgeMinutes)) {
                return null;
            }
            return parsed;
        } catch (err) {
            store.removeItem(STORAGE_KEY);
            return null;
        }
    }

    function handleResumePage() {
        var root = document.getElementById('olisResume');
        if (!root) {
            return;
        }
        var searchPath = root.getAttribute('data-search-path') || '';
        var maxAge = parseInt(root.getAttribute('data-max-age-minutes') || '15', 10);
        var waiting = peekWaitingSearch(isNaN(maxAge) ? DEFAULT_MAX_AGE_MINUTES : maxAge);
        var waitingEl = document.getElementById('olisResumeWaiting');
        var nothingEl = document.getElementById('olisResumeNothing');

        if (waiting && searchPath && searchPath.charAt(0) === '/' && searchPath.indexOf('//') !== 0) {
            var target = searchPath;
            if (isPositiveIntString(waiting.demographicNo)) {
                target += '?demographicNo=' + encodeURIComponent(waiting.demographicNo) + '&resume=1';
            } else {
                target += '?resume=1';
            }
            window.location.replace(target);
            return;
        }

        if (waitingEl) {
            waitingEl.setAttribute('hidden', 'hidden');
        }
        if (nothingEl) {
            nothingEl.removeAttribute('hidden');
        }
    }

    window.CarlosOlisResume = {
        saveWaitingSearch: saveWaitingSearch,
        peekWaitingSearch: peekWaitingSearch,
        consumeWaitingSearch: consumeWaitingSearch
    };

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', handleResumePage);
    } else {
        handleResumePage();
    }
}(window));
