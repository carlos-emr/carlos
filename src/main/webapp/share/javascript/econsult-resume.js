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
 * The eConsult launch that waits while its window goes to ONE ID and back.
 *
 * The chart opens one eConsult window for each patient, and all of them share one CARLOS session.
 * The waiting launch therefore belongs to the window: it is kept in sessionStorage, which belongs
 * to one window and survives the trip to ONE ID, so a window can only come back to the patient it
 * left with. The note holds the numbers of the patient, the encounter and the service request and
 * the time, and nothing else: no name, health card number or token.
 *
 * Loaded by the launch page (/econsult) and by /econsult/resume, the page ONE ID returns to.
 *
 * @since 2026-12-25
 */
(function (window) {
    'use strict';

    var NOTE_KEY = 'carlos.econsult.waitingLaunch';
    var DEFAULT_MAX_AGE_MINUTES = 15;
    var LONGEST_REFERENCE = 255;

    function storage() {
        try {
            return window.sessionStorage;
        } catch (blocked) {
            return null; // storage switched off: nothing waits, the user opens eConsult again
        }
    }

    function isPatientNumber(value) {
        return typeof value === 'string' && /^[1-9][0-9]{0,8}$/.test(value);
    }

    function reference(value) {
        return typeof value === 'string' && value.length <= LONGEST_REFERENCE ? value : '';
    }

    /**
     * Notes the launch to go on with when this window comes back from ONE ID.
     *
     * @param {{demographicNo:string, encounterId:string, serviceRequestId:string}} launch the page's own launch
     * @return {boolean} whether the note was kept
     */
    function writeNote(launch) {
        var store = storage();
        if (!store) {
            return false;
        }
        try {
            // A note of an earlier launch in this window must not outlive this one.
            store.removeItem(NOTE_KEY);
            if (!isPatientNumber(launch.demographicNo)) {
                return false;
            }
            store.setItem(NOTE_KEY, JSON.stringify({
                demographicNo: launch.demographicNo,
                encounterId: reference(launch.encounterId),
                serviceRequestId: reference(launch.serviceRequestId),
                savedAt: Date.now()
            }));
            return true;
        } catch (full) {
            return false;
        }
    }

    /**
     * Takes the window's note, which is then gone.
     *
     * @param {number} maxAgeMinutes how old a note may be
     * @return {?{demographicNo:string, encounterId:string, serviceRequestId:string}} the waiting launch,
     *         or null when there is none, or it is too old or unreadable
     */
    function takeNote(maxAgeMinutes) {
        var store = storage();
        if (!store) {
            return null;
        }
        var note;
        try {
            note = JSON.parse(store.getItem(NOTE_KEY));
        } catch (unreadable) {
            note = null;
        }
        store.removeItem(NOTE_KEY);
        if (!note || !isPatientNumber(note.demographicNo) || typeof note.savedAt !== 'number') {
            return null;
        }
        var age = Date.now() - note.savedAt;
        if (age < 0 || age > maxAgeMinutes * 60 * 1000) {
            return null;
        }
        return {
            demographicNo: note.demographicNo,
            encounterId: reference(note.encounterId),
            serviceRequestId: reference(note.serviceRequestId)
        };
    }

    /** The launch page: notes its patient when the user leaves for ONE ID. */
    function watchLeaving(page) {
        function remember() {
            writeNote({
                demographicNo: page.getAttribute('data-demographic-no'),
                encounterId: page.getAttribute('data-encounter-id'),
                serviceRequestId: page.getAttribute('data-service-request-id')
            });
        }
        var ways = page.querySelectorAll('[data-econsult-leave]');
        for (var i = 0; i < ways.length; i++) {
            ways[i].addEventListener(ways[i].tagName === 'FORM' ? 'submit' : 'click', remember);
        }
    }

    /**
     * The address of the launch page on this page's own origin. Only plain path segments are
     * accepted, so the rendered value can never supply a scheme or another host.
     */
    function launchUrl(path, note) {
        if (typeof path !== 'string' || !/^(\/[A-Za-z0-9._~%-]+)+$/.test(path)) {
            return null;
        }
        var url = window.location.origin + path + '?demographicNo=' + encodeURIComponent(note.demographicNo);
        if (note.encounterId) {
            url += '&encounterId=' + encodeURIComponent(note.encounterId);
        }
        if (note.serviceRequestId) {
            url += '&serviceRequestId=' + encodeURIComponent(note.serviceRequestId);
        }
        return url + '&resumed=1';
    }

    /** /econsult/resume: returns the window to its own patient's launch, or says what to do. */
    function resume(page) {
        var note = takeNote(parseInt(page.getAttribute('data-max-age-minutes'), 10) || DEFAULT_MAX_AGE_MINUTES);
        var url = note ? launchUrl(page.getAttribute('data-econsult-path'), note) : null;
        if (url) {
            window.location.replace(url);
            return;
        }
        window.document.getElementById('econsultResumeWaiting').hidden = true;
        window.document.getElementById('econsultResumeNothing').hidden = false;
    }

    function start() {
        var launchPage = window.document.getElementById('econsultLaunch');
        if (launchPage) {
            watchLeaving(launchPage);
        }
        var resumePage = window.document.getElementById('econsultResume');
        if (resumePage) {
            resume(resumePage);
        }
    }

    if (window.document.readyState === 'loading') {
        window.document.addEventListener('DOMContentLoaded', start);
    } else {
        start();
    }
})(window);
