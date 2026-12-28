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
 * The DHDR page (plan section 11.3): the search period, the search itself, the notices, the
 * DHDR side of the identity, saving a default period, the printout, and the connect to ONE ID.
 *
 * Every request is a fetch() POST with the CSRF token in its header and a form-encoded body.
 * Every reply is expected as JSON (or a PDF for the printout); any other reply, such as a
 * sign-in page or a privilege error page, becomes a notice to the user and never silence
 * (plan section 12). Every value from a reply is written with textContent.
 *
 * Depends on dhdr-reconnect.js and dhdr-views.js, loaded before it.
 *
 * @since 2026-12-08
 */
(function (window) {
    'use strict';

    var doc = window.document;
    var NOTE_MAX_AGE_MINUTES = 15;
    var PDF_URL_LIFETIME_MS = 60 * 1000;
    var LEVEL_ICONS = {danger: 'fa-circle-xmark', warning: 'fa-triangle-exclamation', info: 'fa-circle-info'};

    function element(tag, className, content) {
        var node = doc.createElement(tag);
        if (className) {
            node.className = className;
        }
        if (content !== undefined && content !== null) {
            node.textContent = String(content);
        }
        return node;
    }

    function icon(name) {
        var node = element('i', 'fa-solid ' + name);
        node.setAttribute('aria-hidden', 'true');
        return node;
    }

    function parseLabels(raw) {
        try {
            var parsed = JSON.parse(raw || '{}');
            return parsed && typeof parsed === 'object' ? parsed : {};
        } catch (unreadable) {
            return {};
        }
    }

    /** A reply that is not what the route answers: a sign-in page, an error page, a dropped call. */
    function ReplyFailure(status) {
        this.status = status;
    }

    /*
     * Settles once csrf-token.jspf has started fetching the token, which it does at
     * DOMContentLoaded. This deferred script runs before that event, so the search that waited
     * while the window went to ONE ID, started from init(), would otherwise find no token and
     * never be sent.
     */
    var pageReady = new Promise(function (resolve) {
        if (doc.readyState === 'complete') {
            resolve();
            return;
        }
        doc.addEventListener('DOMContentLoaded', resolve, {once: true});
        window.addEventListener('load', resolve, {once: true});
    });

    function init() {
        var page = doc.getElementById('dhdrPage');
        if (!page || !window.CarlosDhdrViews || !window.CarlosDhdrReconnect) {
            return;
        }
        var reconnect = window.CarlosDhdrReconnect;
        var labels = parseLabels(page.getAttribute('data-labels'));
        var config = {
            contextPath: page.getAttribute('data-context-path') || '',
            demographicNo: page.getAttribute('data-demographic-no') || '',
            setUp: page.getAttribute('data-set-up') === 'true',
            earliest: page.getAttribute('data-earliest') || '',
            latest: page.getAttribute('data-latest') || '',
            language: page.getAttribute('data-flatpickr-language') || 'en'
        };
        var form = doc.getElementById('dhdrSearchForm');
        var results = doc.getElementById('dhdrResults');
        var notices = doc.getElementById('dhdrNotices');
        var searchButton = doc.getElementById('dhdrSearchButton');
        var views = window.CarlosDhdrViews.create(results, labels, doc.getElementById('dhdrToolbar'));
        var lastPeriod = null;
        var lastResult = null;
        var busy = false;

        function text(key, values) {
            return window.CarlosDhdrViews.text(labels, key, values);
        }

        function announce(message) {
            window.CarlosDhdrViews.announce(doc.getElementById('dhdrAnnouncer'), message);
        }

        function showBanner(message) {
            var banner = doc.getElementById('jsAlertBanner');
            doc.getElementById('jsAlertText').textContent = message;
            banner.hidden = !message;
        }

        // ------------------------------------------------------------- period

        function checkedMode() {
            var checked = form.querySelector('input[name="mode"]:checked');
            return checked ? checked.value : 'DAYS_BACK';
        }

        function showPeriodFields() {
            var mode = checkedMode();
            form.querySelectorAll('[data-period-field]').forEach(function (field) {
                field.hidden = field.getAttribute('data-period-field') !== mode;
            });
        }

        function currentPeriod() {
            return {
                mode: checkedMode(),
                days: (doc.getElementById('dhdrDays').value || '').trim(),
                from: (doc.getElementById('dhdrFrom').value || '').trim(),
                to: (doc.getElementById('dhdrTo').value || '').trim()
            };
        }

        function applyPeriod(period) {
            var radio = form.querySelector('input[name="mode"][value="' + period.mode + '"]');
            if (radio) {
                radio.checked = true;
            }
            if (period.days) {
                doc.getElementById('dhdrDays').value = period.days;
            }
            ['from', 'to'].forEach(function (name) {
                var input = doc.getElementById(name === 'from' ? 'dhdrFrom' : 'dhdrTo');
                if (period[name]) {
                    if (input._flatpickr) {
                        input._flatpickr.setDate(period[name], false, 'Y-m-d');
                    } else {
                        input.value = period[name];
                    }
                }
            });
            showPeriodFields();
        }

        /** Only the fields the chosen mode reads are sent. */
        function periodParameters(period) {
            var params = {mode: period.mode};
            if (period.mode === 'DAYS_BACK') {
                params.days = period.days;
            } else if (period.mode === 'DATE_RANGE') {
                params.from = period.from;
                params.to = period.to;
            }
            return params;
        }

        function initDatePickers() {
            if (typeof window.flatpickr !== 'function') {
                return; // the inputs still take yyyy-mm-dd typed by hand
            }
            var options = {dateFormat: 'Y-m-d', allowInput: true, minDate: config.earliest, maxDate: config.latest};
            if (config.language !== 'en' && window.flatpickr.l10ns && window.flatpickr.l10ns[config.language]) {
                options.locale = config.language;
            }
            window.flatpickr('#dhdrFrom', options);
            window.flatpickr('#dhdrTo', options);
        }

        // ------------------------------------------------------------- requests

        async function post(path, params) {
            await pageReady;
            if (window.csrfTokenReady) {
                try {
                    await window.csrfTokenReady;
                } catch (ignored) {
                    // the token check below reports it
                }
            }
            var token = reconnect.csrfToken();
            if (!token) {
                throw new ReplyFailure('token');
            }
            var body = new URLSearchParams();
            Object.keys(params).forEach(function (name) {
                if (params[name] !== undefined && params[name] !== null) {
                    body.append(name, params[name]);
                }
            });
            try {
                return await window.fetch(config.contextPath + path, {
                    method: 'POST',
                    credentials: 'same-origin',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
                        'X-Requested-With': 'XMLHttpRequest',
                        'CSRF-TOKEN': token,
                        'Accept': 'application/json, application/pdf'
                    },
                    body: body.toString()
                });
            } catch (network) {
                throw new ReplyFailure(0);
            }
        }

        function isType(response, type) {
            return (response.headers.get('Content-Type') || '').toLowerCase().indexOf(type) === 0;
        }

        /**
         * Reads a DHDR route's JSON. No DHDR route answers 401: that is CARLOS's reply when a ONE
         * ID session's grant has ended ({"error":"unauthorized"}), reported like a sign-in page.
         */
        async function readJson(response) {
            if (!isType(response, 'application/json') || response.status === 401) {
                throw new ReplyFailure(response.status);
            }
            var data;
            try {
                data = await response.json();
            } catch (unreadable) {
                throw new ReplyFailure(response.status);
            }
            if (!data || typeof data !== 'object') {
                throw new ReplyFailure(response.status);
            }
            return data;
        }

        function failureMessage(failure) {
            if (!(failure instanceof ReplyFailure)) {
                return text('msg.unexpectedReply', ['']);
            }
            if (failure.status === 'token') {
                return text('msg.noToken');
            }
            if (failure.status === 0) {
                return text('msg.noReply');
            }
            if (failure.status === 403) {
                return text('msg.forbidden');
            }
            if (failure.status === 404) {
                return text('msg.unavailable');
            }
            return text('msg.unexpectedReply', [failure.status]);
        }

        // ------------------------------------------------------------- notices

        function actionControl(action) {
            var control;
            if (action === 'PICK_ORGANISATION') {
                control = element('a', 'btn btn-sm btn-outline-primary');
                var pickUrl = reconnect.localUrl(config.contextPath + '/oneId/uaoSelect');
                if (pickUrl) {
                    control.href = pickUrl;
                } else {
                    control.classList.add('disabled');
                    control.setAttribute('aria-disabled', 'true');
                }
                control.target = '_blank';
                control.rel = 'noopener noreferrer';
                control.appendChild(icon('fa-sitemap'));
                control.appendChild(doc.createTextNode(' ' + text('btn.pickOrganisation')));
                return control;
            }
            control = element('button', action === 'CONNECT' ? 'btn btn-sm btn-primary' : 'btn btn-sm btn-outline-primary');
            control.type = 'button';
            control.setAttribute('data-action', action);
            control.appendChild(icon(action === 'CONNECT' ? 'fa-plug' : 'fa-rotate-right'));
            control.appendChild(doc.createTextNode(' ' + text(action === 'CONNECT' ? 'btn.connect' : 'btn.tryAgain')));
            return control;
        }

        function noticeElement(notice) {
            var level = LEVEL_ICONS[notice.level] ? notice.level : 'info';
            var box = element('div', 'alert alert-' + level + ' mb-2');
            box.setAttribute('role', level === 'danger' ? 'alert' : 'status');
            var head = element('div', 'd-flex align-items-start gap-2');
            head.appendChild(icon(LEVEL_ICONS[level] + ' mt-1'));
            var body = element('div', 'flex-grow-1');
            body.appendChild(element('div', 'fw-semibold', notice.text));
            if (notice.items && notice.items.length) {
                var list = element('ul', 'mb-1 mt-1');
                notice.items.forEach(function (item) {
                    list.appendChild(element('li', null, item));
                });
                body.appendChild(list);
            }
            var facts = [];
            if (notice.code) {
                facts.push(text('label.notice.code', [notice.code]));
            }
            if (notice.severity) {
                facts.push(text('label.notice.severity', [notice.severity]));
            }
            if (notice.at) {
                facts.push(text('label.notice.at', [notice.at]));
            }
            if (notice.supportRef) {
                facts.push(text('label.notice.supportRef', [notice.supportRef]));
            }
            if (facts.length) {
                body.appendChild(element('div', 'small', facts.join(' · ')));
            }
            if (notice.actions && notice.actions.length) {
                var actions = element('div', 'd-flex flex-wrap gap-2 mt-2');
                notice.actions.forEach(function (action) {
                    actions.appendChild(actionControl(action));
                });
                body.appendChild(actions);
            }
            head.appendChild(body);
            box.appendChild(head);
            return box;
        }

        function showNotices(list) {
            notices.textContent = '';
            (list || []).forEach(function (notice) {
                notices.appendChild(noticeElement(notice));
            });
        }

        function showConnecting() {
            notices.textContent = '';
            var box = element('div', 'alert alert-info mb-2');
            box.setAttribute('role', 'status');
            var spinner = element('span', 'spinner-border spinner-border-sm me-2');
            spinner.setAttribute('aria-hidden', 'true');
            box.appendChild(spinner);
            box.appendChild(doc.createTextNode(text('msg.connecting')));
            notices.appendChild(box);
            announce(text('msg.connecting'));
        }

        // ------------------------------------------------------------- identity

        function identityCell(content, marker) {
            var td = element('td');
            if (marker) {
                td.className = 'table-warning';
                td.appendChild(icon(marker.icon));
                td.appendChild(doc.createTextNode(' '));
            }
            td.appendChild(doc.createTextNode(content));
            if (marker) {
                td.appendChild(element('div', 'small fw-semibold', marker.words));
            }
            return td;
        }

        function withAge(item, valueText, age) {
            return item.name === 'BIRTH_DATE' && valueText && age ? valueText + ' (' + text('label.age', [age]) + ')' : valueText;
        }

        function showIdentity(identity) {
            if (!identity || !identity.items || !identity.items.length) {
                return;
            }
            var body = doc.getElementById('dhdrIdentityBody');
            body.textContent = '';
            var searched = identity.items.some(function (item) {
                return item.state !== 'NOT_SEARCHED';
            });
            var emrRow = element('tr');
            var emrHead = element('th', null, text('label.source.emr'));
            emrHead.scope = 'row';
            emrRow.appendChild(emrHead);
            var dhdrRow = element('tr');
            var dhdrHead = element('th', null, text('label.source.dhdr'));
            dhdrHead.scope = 'row';
            dhdrRow.appendChild(dhdrHead);
            identity.items.forEach(function (item) {
                var emrMissing = searched && item.state === 'MISSING' && !item.emr;
                emrRow.appendChild(identityCell(withAge(item, item.emr || '', identity.emrAge),
                    emrMissing ? {icon: 'fa-triangle-exclamation', words: text('label.identity.missing')} : null));
            });
            if (!searched) {
                var waiting = element('td', 'text-body-secondary fst-italic', text('label.identity.notSearched'));
                waiting.colSpan = identity.items.length;
                dhdrRow.appendChild(waiting);
            } else {
                identity.items.forEach(function (item) {
                    var marker = null;
                    if (item.state === 'MISMATCH') {
                        marker = {icon: 'fa-not-equal', words: text('label.identity.mismatch')};
                    } else if (item.state === 'MISSING' && !item.dhdr) {
                        marker = {icon: 'fa-triangle-exclamation', words: text('label.identity.missing')};
                    }
                    dhdrRow.appendChild(identityCell(withAge(item, item.dhdr || '', identity.dhdrAge), marker));
                });
            }
            body.appendChild(emrRow);
            body.appendChild(dhdrRow);
        }

        // ------------------------------------------------------------- header

        function showConnection(result) {
            var badge = doc.getElementById('dhdrConnection');
            var words = doc.getElementById('dhdrConnectionText');
            var organisation = doc.getElementById('dhdrOrganisation');
            if (result.organisationName) {
                organisation.textContent = text('label.organisation', [result.organisationName]);
            }
            if (result.connectRequired) {
                badge.className = 'badge text-bg-warning';
                words.textContent = text('label.connection.notConnected');
            } else if (result.status === 'SUCCESS' || result.status === 'FAILURE') {
                badge.className = 'badge text-bg-success';
                words.textContent = text('label.connection.connected');
            }
        }

        // ------------------------------------------------------------- search

        function setBusy(on) {
            busy = on;
            doc.getElementById('dhdrSearching').hidden = !on;
            if (searchButton) {
                searchButton.disabled = on || !config.setUp;
            }
        }

        function connect(period) {
            reconnect.writeNote(config.demographicNo, period || currentPeriod());
            if (!reconnect.submitConnect(doc.getElementById('dhdrConnectForm'))) {
                showBanner(text('msg.noToken'));
                return false;
            }
            return true;
        }

        /**
         * Shows one search result.
         *
         * @param {string} [lead] what to say before the result, for a search that follows a
         *                        consent step: one announcement carries both, so neither
         *                        replaces the other in the live region
         */
        function showResult(result, lead) {
            lastResult = result;
            showBanner('');
            if (result.connectRequired && result.connectUnasked && !reconnect.hasAutoConnectMark()) {
                // SSO01.01: the user has already signed in with ONE ID, so connect without asking,
                // once. A second "connect" answer straight after shows the button instead.
                reconnect.markAutoConnect();
                showConnection(result);
                showConnecting();
                if (connect(lastPeriod)) {
                    return;
                }
            }
            if (!result.connectRequired) {
                reconnect.clearAutoConnectMark();
            }
            showConnection(result);
            showNotices(result.notices);
            showIdentity(result.identity);
            doc.getElementById('dhdrPeriodText').textContent = result.periodText || '';
            doc.getElementById('dhdrSearchedAt').textContent =
                result.searchedAt ? text('label.searchedAt', [result.searchedAt]) : '';
            // A consent block may withhold only some records: the events that came with it are listed.
            var listed = result.outcome === 'RESULTS' || result.outcome === 'NO_RECORDS'
                || (result.drugEvents || []).length > 0 || (result.serviceEvents || []).length > 0;
            var said = '';
            if (listed) {
                views.show(result);
                results.hidden = false;
                doc.getElementById('dhdrPrint').disabled = !result.printToken;
                doc.getElementById('dhdrPrintForm').querySelector('input[name="printToken"]').value =
                    result.printToken || '';
                said = text('label.announce.results', [result.drugTotal, result.serviceTotal]);
                // The totals leave out events that are in the lists, records that could not be read
                // and records the patient has blocked, so what they leave out is said too. That access
                // is blocked is said first.
                (result.notices || []).forEach(function (notice) {
                    if (notice.kind === 'CONSENT_BLOCKED') {
                        said = notice.text + ' ' + said;
                    } else if (notice.kind === 'NOT_COMPLETED' || notice.kind === 'UNREAD_RECORDS'
                            || notice.kind === 'BLOCKED_PARTIAL') {
                        said += ' ' + notice.text;
                    }
                });
            } else {
                views.clear();
                results.hidden = true;
                if (result.notices && result.notices.length) {
                    said = result.notices[0].text;
                }
            }
            said = [lead, said].filter(Boolean).join(' ');
            if (said) {
                announce(said);
            }
            if (result.consentBlocked) {
                // The consent step (plan section 6) listens for this.
                page.dispatchEvent(new window.CustomEvent('dhdr:consentBlocked', {
                    detail: {searchRef: result.searchRef, period: lastPeriod}
                }));
            }
        }

        function showUnreadable(failure) {
            showNotices([{level: 'danger', text: failureMessage(failure), items: [], actions: ['TRY_AGAIN']}]);
            views.clear();
            results.hidden = true;
            announce(failureMessage(failure));
        }

        /**
         * Runs one search for the period and shows its result.
         *
         * @return {Promise<Object|null>} the result, or null when none could be read
         */
        async function search(period) {
            if (busy) {
                return null;
            }
            setBusy(true);
            lastPeriod = period;
            // The consent step (plan section 6.2) reports a context left part-way when another
            // search starts.
            page.dispatchEvent(new window.CustomEvent('dhdr:searchStarted'));
            var params = periodParameters(period);
            params.demographicNo = config.demographicNo;
            try {
                var response = await post('/dhdr/search', params);
                var data = await readJson(response);
                if (typeof data.outcome !== 'string') {
                    // Every search answer names its outcome; JSON without one is some other reply.
                    throw new ReplyFailure(response.status);
                }
                if (response.status === 503 || data.outcome === 'INTERNAL_ERROR') {
                    showNotices([{level: 'danger', text: data.message || text('msg.INTERNAL_ERROR'),
                        items: [], actions: ['TRY_AGAIN']}]);
                    views.clear();
                    results.hidden = true;
                    return null;
                }
                showResult(data);
                return data;
            } catch (failure) {
                showUnreadable(failure);
                return null;
            } finally {
                setBusy(false);
            }
        }

        // ------------------------------------------------------------- save default

        async function saveDefault() {
            var saved = doc.getElementById('dhdrDefaultSaved');
            saved.hidden = true;
            var params = periodParameters(currentPeriod());
            params.demographicNo = config.demographicNo;
            try {
                var response = await post('/dhdr/searchDefault', params);
                var data = await readJson(response);
                if (data.saved) {
                    showBanner('');
                    saved.textContent = data.message || '';
                    saved.hidden = false;
                    announce(data.message || '');
                    return;
                }
                var reasons = (data.invalidFields || []).map(function (code) {
                    return text('label.invalid.' + code);
                });
                showBanner([data.message || text('msg.INVALID_REQUEST')].concat(reasons).join(' '));
            } catch (failure) {
                showBanner(failureMessage(failure));
            }
        }

        // ------------------------------------------------------------- printout

        function openPdf(win, blob) {
            var url = window.URL.createObjectURL(blob);
            if (win && !win.closed) {
                win.location.href = url;
            } else {
                var link = element('a');
                link.href = url;
                link.download = 'dhdr-history.pdf';
                doc.body.appendChild(link);
                link.click();
                link.remove();
            }
            window.setTimeout(function () {
                window.URL.revokeObjectURL(url);
            }, PDF_URL_LIFETIME_MS);
        }

        async function requestPdf(token) {
            return post('/dhdr/print', {demographicNo: config.demographicNo, printToken: token});
        }

        async function print() {
            if (!lastResult || !lastResult.printToken) {
                return;
            }
            // Opened inside the click so that no pop-up blocker stops it; filled when the PDF is ready.
            var win = window.open('', '_blank');
            if (win) {
                win.opener = null;
                win.document.title = text('label.preparingPrint');
                if (win.document.body) {
                    win.document.body.textContent = text('label.preparingPrint');
                }
            }
            try {
                var response = await requestPdf(lastResult.printToken);
                if (response.status === 409) {
                    // The kept result has expired: search the same period again, then print that.
                    var again = await search(lastPeriod);
                    if (!again || !again.printToken) {
                        if (win) {
                            win.close();
                        }
                        return;
                    }
                    response = await requestPdf(again.printToken);
                }
                if (response.ok && isType(response, 'application/pdf')) {
                    openPdf(win, await response.blob());
                    return;
                }
                if (win) {
                    win.close();
                }
                var data = await readJson(response);
                showBanner(data.message || failureMessage(new ReplyFailure(response.status)));
            } catch (failure) {
                if (win && !win.closed) {
                    win.close();
                }
                showBanner(failureMessage(failure));
            }
        }

        // ------------------------------------------------------------- wiring

        initDatePickers();
        showPeriodFields();
        form.querySelectorAll('input[name="mode"]').forEach(function (radio) {
            radio.addEventListener('change', showPeriodFields);
        });
        form.addEventListener('submit', function (event) {
            event.preventDefault();
            if (config.setUp) {
                search(currentPeriod());
            }
        });
        var saveButton = doc.getElementById('dhdrSaveDefault');
        if (saveButton) {
            saveButton.addEventListener('click', saveDefault);
        }
        doc.getElementById('dhdrPrint').addEventListener('click', print);
        notices.addEventListener('click', function (event) {
            var button = event.target.closest('button[data-action]');
            if (!button) {
                return;
            }
            var action = button.getAttribute('data-action');
            if (action === 'TRY_AGAIN') {
                search(lastPeriod || currentPeriod());
            } else if (action === 'CONNECT') {
                connect(lastPeriod || currentPeriod());
            }
        });

        // A search that was waiting while this window connected to ONE ID (plan section 6.5).
        var waiting = reconnect.takeNote(config.demographicNo, NOTE_MAX_AGE_MINUTES);
        if (waiting && config.setUp) {
            applyPeriod(waiting);
            search(waiting);
        }

        /**
         * Shows a search that ran on the server after a consent step (DHDR11.02), as if this page
         * had asked for it, so that a block that still stands brings the prompt again.
         *
         * @param {string} [lead] the consent step's own outcome, said before the result
         */
        function showConsentSearch(result, period, lead) {
            if (period) {
                lastPeriod = period;
            }
            showResult(result, lead);
        }

        window.CarlosDhdrHistory = {
            search: search,
            connect: connect,
            currentPeriod: currentPeriod,
            showConsentSearch: showConsentSearch
        };
    }

    if (doc.readyState === 'loading') {
        doc.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})(window);
