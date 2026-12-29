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
 * The DHDR links on the prescribing screen (plan section 11.2; DHDR12.01 and DHDR12.02).
 *
 * rx/SearchDrug3.jsp holds an empty, hidden placeholder (#dhdrRxLinks) beside "Timeline Drug
 * Profile", rendered on Ontario installs only. This script asks GET dhdr/rxLinks for the
 * page's patient and copies the links of the fragment it returns into the placeholder:
 *
 * - the DHDR link, which opens the DHDR page for this patient in a window, as the drug
 *   profile opens;
 * - the ODB Formulary and Exceptional Access Program links, which open in a new window without
 *   a referrer.
 *
 * Only anchors marked data-dhdr-link are read, and only their address, text and title; the
 * links are built again here, so no markup or handler from the reply reaches the page. The DHDR
 * address must be exactly this patient's DHDR page and a coverage address must be https.
 *
 * The patient is the one rx-patient-context.js was given (window.RxPatientContext), so this
 * script must load after it. The links are a convenience on a page that works without them:
 * when the fragment cannot be had (not Ontario, session ended, no access) the placeholder stays
 * hidden and the rest of the page is untouched.
 *
 * @since 2026-12-08
 */
(function (root) {
    'use strict';

    var PLACEHOLDER_ID = 'dhdrRxLinks';
    var SCRIPT_SUFFIX = '/share/javascript/dhdr/dhdr-rx-links.js';
    var ROUTE = '/dhdr/rxLinks';
    var HISTORY_ROUTE = '/dhdr/history?demographicNo=';
    var MAX_TEXT = 200;
    var WINDOW_HEIGHT = 720;
    var WINDOW_WIDTH = 920;
    var UNSAFE_ADDRESS = /[\s"'<>\\\u0000-\u001f\u007f]/;

    /**
     * The context path CARLOS is served under, read from this script's own address.
     *
     * @param {string} scriptSrc this script's address
     * @param {{origin: string, href: string}} location the page's location
     * @returns {string|null} the context path ('' at the root), or null when the address is not
     *          this script on the page's own origin
     */
    function contextPath(scriptSrc, location) {
        if (typeof scriptSrc !== 'string' || !scriptSrc || !location || typeof URL !== 'function') {
            return null;
        }
        var address;
        try {
            address = new URL(scriptSrc, location.href);
        } catch (e) {
            return null;
        }
        if (address.origin !== location.origin) {
            return null;
        }
        var path = address.pathname;
        if (path.length < SCRIPT_SUFFIX.length || path.slice(-SCRIPT_SUFFIX.length) !== SCRIPT_SUFFIX) {
            return null;
        }
        return path.slice(0, path.length - SCRIPT_SUFFIX.length);
    }

    /**
     * @param {Window} win the page
     * @returns {string|null} the page's patient number, or null when the page has none
     */
    function patientNo(win) {
        var context = win && win.RxPatientContext;
        var value = context ? context.demographicNo : null;
        return value !== null && value !== undefined && /^[1-9]\d{0,9}$/.test(String(value)) ? String(value) : null;
    }

    function text(value) {
        var collapsed = String(value || '').replace(/\s+/g, ' ').trim();
        return collapsed.length > MAX_TEXT ? collapsed.slice(0, MAX_TEXT) : collapsed;
    }

    function isCoverageAddress(href) {
        if (typeof href !== 'string' || href.indexOf('https://') !== 0 || UNSAFE_ADDRESS.test(href)
                || typeof URL !== 'function') {
            return false;
        }
        try {
            var address = new URL(href);
            return address.protocol === 'https:' && !!address.hostname && !address.username && !address.password;
        } catch (e) {
            return false;
        }
    }

    /**
     * The links to show, read from the fragment's anchors and checked.
     *
     * @param {Array<{getAttribute: function(string): ?string, textContent: string}>} anchors
     *        the fragment's anchors marked data-dhdr-link
     * @param {string} base the context path
     * @param {string} patient the page's patient number
     * @returns {Array<{kind: string, href: string, label: string, title: string}>} the links,
     *          in the fragment's order; anything not acceptable is left out
     */
    function readLinks(anchors, base, patient) {
        var links = [];
        var historyAddress = base + HISTORY_ROUTE + patient;
        Array.prototype.forEach.call(anchors || [], function (anchor) {
            var kind = anchor.getAttribute('data-dhdr-link');
            var href = anchor.getAttribute('href');
            var label = text(anchor.textContent);
            if (!label) {
                return;
            }
            var acceptable = (kind === 'history' && href === historyAddress)
                    || (kind === 'coverage' && isCoverageAddress(href));
            if (acceptable) {
                links.push({kind: kind, href: href, label: label, title: text(anchor.getAttribute('title'))});
            }
        });
        return links;
    }

    function anchorsOf(win, html) {
        var parsed = new win.DOMParser().parseFromString(html, 'text/html');
        return parsed.querySelectorAll('a[data-dhdr-link]');
    }

    function isPlainClick(event) {
        return event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey;
    }

    function openHistory(win, href, patient) {
        var name = 'DhdrHistory' + patient;
        if (typeof win.popupWindow === 'function') {
            win.popupWindow(WINDOW_HEIGHT, WINDOW_WIDTH, href, name);
        } else {
            win.open(href, name, 'height=' + WINDOW_HEIGHT + ',width=' + WINDOW_WIDTH
                    + ',location=no,scrollbars=yes,resizable=yes');
        }
    }

    /**
     * Builds the links into the placeholder, each followed by the spacing its neighbours use,
     * and shows the placeholder when there is at least one.
     */
    function render(win, holder, links, patient) {
        var doc = win.document;
        links.forEach(function (link) {
            var anchor = doc.createElement('a');
            anchor.setAttribute('href', link.href);
            anchor.textContent = link.label;
            if (link.title) {
                anchor.setAttribute('title', link.title);
            }
            if (link.kind === 'coverage') {
                anchor.setAttribute('target', '_blank');
                anchor.setAttribute('rel', 'noopener noreferrer');
            } else {
                anchor.addEventListener('click', function (event) {
                    if (isPlainClick(event)) {
                        event.preventDefault();
                        openHistory(win, link.href, patient);
                    }
                });
            }
            holder.appendChild(anchor);
            holder.appendChild(doc.createTextNode('  '));
        });
        holder.hidden = links.length === 0;
    }

    /**
     * Fetches the fragment and fills the placeholder.
     *
     * @param {Window} win the page
     * @param {string} scriptSrc this script's address
     * @returns {Promise<number>} how many links were shown
     */
    function start(win, scriptSrc) {
        var doc = win && win.document;
        var holder = doc && doc.getElementById ? doc.getElementById(PLACEHOLDER_ID) : null;
        var base = contextPath(scriptSrc, win && win.location);
        var patient = patientNo(win);
        if (!holder || base === null || !patient || typeof win.fetch !== 'function'
                || typeof win.DOMParser !== 'function') {
            return Promise.resolve(0);
        }
        return win.fetch(base + ROUTE + '?demographicNo=' + encodeURIComponent(patient), {
            method: 'GET',
            credentials: 'same-origin',
            cache: 'no-store',
            // An ended session answers with a redirect to the login page: show nothing then.
            redirect: 'error',
            headers: {'Accept': 'text/html'}
        }).then(function (response) {
            var type = response.ok && response.headers ? response.headers.get('Content-Type') || '' : '';
            return /^text\/html\b/i.test(type) ? response.text() : '';
        }).then(function (html) {
            var links = html ? readLinks(anchorsOf(win, html), base, patient) : [];
            render(win, holder, links, patient);
            return links.length;
        }).catch(function () {
            return 0;
        });
    }

    var api = {contextPath: contextPath, patientNo: patientNo, readLinks: readLinks, start: start};
    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root && root.document) {
        var src = root.document.currentScript ? root.document.currentScript.src : '';
        var go = function () {
            start(root, src);
        };
        if (root.document.readyState === 'loading') {
            root.document.addEventListener('DOMContentLoaded', go);
        } else {
            go();
        }
    }
})(typeof window !== 'undefined' ? window : null);
