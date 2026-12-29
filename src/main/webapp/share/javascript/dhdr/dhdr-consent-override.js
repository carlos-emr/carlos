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
 * The DHDR consent override (plan section 6): the prompt after a blocked search, the context
 * steps, the PCOI viewlet window, and the reports that close a consent session.
 *
 * The page decides nothing about the outcome. It records the user's choice, shows what the
 * server answers, loads the viewlet, and reports how the session ended with the viewlet's return
 * codes only; the server applies the rules and searches again (DHDR11.02).
 *
 * Rules kept here:
 * - Messages are read only when both their origin and their source window are the viewlet
 *   frame's. Only return codes that match [A-Z0-9_]{1,64} are posted; the viewlet's own text is
 *   shown to the user and never sent to CARLOS.
 * - From Continue until the close is reported, the page asks every 15 seconds whether its
 *   session is still the current one, with autoRefresh=true so the poll never keeps an idle
 *   session alive. Stay signed in sends the same request without the marker.
 * - A window that leaves the page with a consent step open reports it with a keepalive request.
 * - A take-over and an organisation switch are announced on same-origin BroadcastChannels, which
 *   carry one fixed word and nothing about the user or patient.
 * - Every value from a reply or a message is written with textContent.
 *
 * Depends on dhdr-reconnect.js, dhdr-views.js and dhdr-history.js, loaded before it, and on
 * Bootstrap's modal and toast.
 *
 * @since 2026-12-08
 */
(function (window) {
    'use strict';

    var doc = window.document;
    var POLL_MS = 15 * 1000;
    var MAX_ATTEMPTS = 3;
    var LOAD_SETTLE_MS = 300;
    var WARN_BEFORE_MS = 2 * 60 * 1000;
    var REASON_MAX = 512;
    var CODE = /^[A-Z0-9_]{1,64}$/;
    var MAX_CODES = 20;
    var MAX_SHOWN_REASON = 300;
    var TAKE_OVER_CHANNEL = 'carlos_dhdr_consent_';
    var TAKE_OVER_MESSAGE = 'consent-take-over';
    var ORGANISATION_CHANNEL = 'carlos_oneid_organisation_';
    var ORGANISATION_MESSAGE = 'organisation-switch';
    var LEVEL_ICONS = {
        danger: 'fa-circle-xmark', warning: 'fa-triangle-exclamation', info: 'fa-circle-info',
        success: 'fa-circle-check'
    };

    /** A reply that is not what the route answers: a sign-in page, an error page, a dropped call. */
    function ReplyFailure(status) {
        this.status = status;
    }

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

    function originOf(address) {
        try {
            return new window.URL(address).origin;
        } catch (unreadable) {
            return '';
        }
    }

    /**
     * The return codes of one viewlet message, kept apart as successes, errors and utility codes,
     * and the reasons to show. A code is a string or a number (the guide lists 201); anything
     * else, and anything past twenty in one list, is dropped and counted.
     */
    function readViewletMessage(data) {
        if (typeof data === 'string') {
            try {
                data = JSON.parse(data);
            } catch (unreadable) {
                return null;
            }
        }
        if (!data || typeof data !== 'object' || Array.isArray(data)) {
            return null;
        }
        if (!Array.isArray(data.successes) && !Array.isArray(data.errors)
                && !(data.utility && typeof data.utility === 'object')) {
            return null; // not a result message
        }
        var read = {successes: [], errors: [], utility: [], dropped: 0, reasons: []};

        /** Adds the entry's valid codes to the list and returns them; the rest are counted. */
        function take(list, codes) {
            var kept = [];
            (Array.isArray(codes) ? codes : [codes]).forEach(function (code) {
                var value = typeof code === 'number' && isFinite(code) ? String(code)
                    : (typeof code === 'string' ? code.trim() : null);
                if (value !== null && CODE.test(value) && list.length < MAX_CODES) {
                    list.push(value);
                    kept.push(value);
                } else if (code !== undefined && code !== null) {
                    read.dropped++;
                }
            });
            return kept;
        }

        function entries(source, list, kind) {
            (Array.isArray(source) ? source : []).forEach(function (entry) {
                if (!entry || typeof entry !== 'object') {
                    read.dropped++;
                    return;
                }
                var codes = take(list, entry.code);
                var reason = typeof entry.reason === 'string' ? entry.reason.trim().substring(0, MAX_SHOWN_REASON) : '';
                if (codes.length || reason) {
                    read.reasons.push({kind: kind, codes: codes, text: reason});
                }
            });
        }

        entries(data.successes, read.successes, 'success');
        entries(data.errors, read.errors, 'error');
        if (data.utility && typeof data.utility === 'object') {
            take(read.utility, data.utility.code);
        }
        return read;
    }

    /**
     * A Bootstrap modal that does what it was last asked. Bootstrap ignores hide() while a
     * modal is still opening and show() while it is closing, so a step that ends within the
     * opening (three blocked loads, a take-over or an organisation switch straight away) would
     * leave the window open on a finished step, and a prompt asked for while the last one closes
     * would never appear. A request made during a transition is kept and done when it ends.
     */
    function modalControl(box) {
        var instance = window.bootstrap.Modal.getOrCreateInstance(box);
        var moving = false;
        var wanted = null;
        var asked = 'hide';

        function settle() {
            moving = false;
            var next = wanted;
            wanted = null;
            if (next === 'show') {
                instance.show();
            } else if (next === 'hide') {
                instance.hide();
            }
        }

        box.addEventListener('show.bs.modal', function () {
            moving = true;
        });
        box.addEventListener('hide.bs.modal', function () {
            moving = true;
        });
        box.addEventListener('shown.bs.modal', settle);
        box.addEventListener('hidden.bs.modal', settle);
        return {
            show: function () {
                asked = 'show';
                if (moving) {
                    wanted = 'show';
                } else {
                    instance.show();
                }
            },
            hide: function () {
                asked = 'hide';
                if (moving) {
                    wanted = 'hide';
                } else {
                    instance.hide();
                }
            },
            /** Whether the window was last asked to show, whether or not it has finished opening. */
            isAsked: function () {
                return asked === 'show';
            }
        };
    }

    function init() {
        var page = doc.getElementById('dhdrPage');
        var promptBox = doc.getElementById('dhdrConsentModal');
        var viewletBox = doc.getElementById('dhdrViewletModal');
        if (!page || !promptBox || !viewletBox || !window.bootstrap || !window.CarlosDhdrViews
                || !window.CarlosDhdrReconnect || !window.CarlosDhdrHistory) {
            return;
        }
        var reconnect = window.CarlosDhdrReconnect;
        var history = window.CarlosDhdrHistory;
        var labels = parseLabels(page.getAttribute('data-labels'));
        var contextPath = page.getAttribute('data-context-path') || '';
        var demographicNo = page.getAttribute('data-demographic-no') || '';
        var language = doc.documentElement.getAttribute('lang') || undefined;

        var promptModal = modalControl(promptBox);
        var viewletModal = modalControl(viewletBox);
        var reasonField = doc.getElementById('dhdrConsentReason');
        var promptStatus = doc.getElementById('dhdrConsentStatus');
        var promptNotice = doc.getElementById('dhdrConsentNotice');
        var promptActions = doc.getElementById('dhdrConsentActions');
        var decisionButtons = doc.getElementById('dhdrConsentDecisions');
        var pageNotices = doc.getElementById('dhdrConsentNotices');
        var frameBox = doc.getElementById('dhdrViewletFrameBox');
        var loading = doc.getElementById('dhdrViewletLoading');
        var loadingText = doc.getElementById('dhdrViewletLoadingText');
        var viewletNotice = doc.getElementById('dhdrViewletNotice');
        var limitsText = doc.getElementById('dhdrViewletLimitsText');
        var connectionText = doc.getElementById('dhdrViewletConnectionText');
        var stayButton = doc.getElementById('dhdrViewletStay');

        /*
         * One consent step at a time. "open" holds from the Continue reply until the close is
         * reported or the server says the decision is finished; while it holds the page polls and
         * reports a window that leaves. "ending" is the first ending decided for the step, the
         * only one ever reported: once it is set, replies to anything else the step asked are
         * left alone, and a report that went unanswered is sent again as it was. "waiting" is
         * the prompt for a search that ran while the step was still ending; it opens once the
         * ending is answered.
         */
        var step = null;
        var pollTimer = null;
        var tickTimer = null;
        var elapsedTimer = null;
        var lastUserRequestAt = Date.now();
        var takeOverChannel = null;

        function text(key, values) {
            return window.CarlosDhdrViews.text(labels, key, values);
        }

        /**
         * @param {string} message what to say
         * @param {boolean} [passing] true for work under way, which a quick answer replaces
         */
        function announce(message, passing) {
            window.CarlosDhdrViews.announce(doc.getElementById('dhdrAnnouncer'), message, passing);
        }

        /**
         * Says a notice, or, for a danger notice, which is an alert read as it appears, drops the
         * work-under-way message it makes out of date.
         */
        function announceNotice(notice) {
            if (notice.level === 'danger') {
                window.CarlosDhdrViews.dropPassing(doc.getElementById('dhdrAnnouncer'));
            } else {
                announce(spokenText(notice));
            }
        }

        /** What a notice says aloud: its text, then what became of a close, as it is shown. */
        function spokenText(notice) {
            return [notice.text].concat(notice.extra || []).filter(Boolean).join(' ');
        }

        function clockTime(ms) {
            try {
                return new Date(ms).toLocaleTimeString(language, {hour: '2-digit', minute: '2-digit'});
            } catch (unsupported) {
                return new Date(ms).toTimeString().substring(0, 5);
            }
        }

        function minutesAndSeconds(ms) {
            var seconds = Math.max(0, Math.floor(ms / 1000));
            var rest = seconds % 60;
            return Math.floor(seconds / 60) + ':' + (rest < 10 ? '0' : '') + rest;
        }

        // ------------------------------------------------------------- requests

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

        function requestBody(params) {
            var body = new URLSearchParams();
            body.append('demographicNo', demographicNo);
            Object.keys(params).forEach(function (name) {
                var value = params[name];
                if (Array.isArray(value)) {
                    value.forEach(function (item) {
                        body.append(name, item);
                    });
                } else if (value !== undefined && value !== null) {
                    body.append(name, value);
                }
            });
            return body.toString();
        }

        /**
         * Posts to a consent route and reads its JSON. A reply that is not JSON, such as a sign-in
         * page or an error page, is a ReplyFailure; the consent routes answer every outcome they
         * know with JSON, whatever its status.
         *
         * @param {boolean} poll true for the page's own poll, which CARLOS's idle timers ignore
         */
        async function post(path, params, poll) {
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
            if (poll) {
                params.autoRefresh = 'true';
            } else {
                lastUserRequestAt = Date.now();
            }
            var response;
            try {
                response = await window.fetch(contextPath + path, {
                    method: 'POST',
                    credentials: 'same-origin',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
                        'X-Requested-With': 'XMLHttpRequest',
                        'CSRF-TOKEN': token,
                        'Accept': 'application/json'
                    },
                    body: requestBody(params)
                });
            } catch (network) {
                throw new ReplyFailure(0);
            }
            if ((response.headers.get('Content-Type') || '').toLowerCase().indexOf('application/json') !== 0) {
                throw new ReplyFailure(response.status);
            }
            var answer;
            try {
                answer = await response.json();
            } catch (unreadable) {
                throw new ReplyFailure(response.status);
            }
            // Every step answer names its status. JSON without one is some other reply, such as
            // the 401 {"error":"unauthorized"} CARLOS gives when a ONE ID session's grant has
            // ended, and is reported like a sign-in page rather than taken for a closed step.
            if (response.status === 401 || !answer || typeof answer.status !== 'string') {
                throw new ReplyFailure(response.status);
            }
            return answer;
        }

        /** The report a window sends as it goes; the browser delivers it after the page has gone. */
        function sendWhileLeaving(params) {
            var token = reconnect.csrfToken();
            if (!token || typeof window.fetch !== 'function') {
                return;
            }
            try {
                window.fetch(contextPath + '/dhdr/viewletOutcome', {
                    method: 'POST',
                    credentials: 'same-origin',
                    keepalive: true,
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
                        'X-Requested-With': 'XMLHttpRequest',
                        'CSRF-TOKEN': token
                    },
                    body: requestBody(params)
                });
            } catch (ignored) {
                // Nothing can be done as the page goes; the session stays recorded as open.
            }
        }

        // ------------------------------------------------------------- notices

        function noticeElement(notice) {
            var level = LEVEL_ICONS[notice.level] ? notice.level : 'info';
            var box = element('div', 'alert alert-' + level + ' mb-2');
            box.setAttribute('role', level === 'danger' ? 'alert' : 'status');
            var head = element('div', 'd-flex align-items-start gap-2');
            head.appendChild(icon(LEVEL_ICONS[level] + ' mt-1'));
            var body = element('div', 'flex-grow-1');
            if (notice.text) {
                body.appendChild(element('div', 'fw-semibold', notice.text));
            }
            if (notice.items && notice.items.length) {
                var list = element('ul', 'mb-1 mt-1');
                notice.items.forEach(function (item) {
                    list.appendChild(element('li', null, item));
                });
                body.appendChild(list);
            }
            if (notice.reasons && notice.reasons.length) {
                body.appendChild(element('div', 'small mt-1', text('consent.msg.viewletReported')));
                var reasons = element('ul', 'small mb-1');
                notice.reasons.forEach(function (reason) {
                    var line = element('li');
                    line.appendChild(icon(reason.kind === 'error' ? 'fa-circle-xmark' : 'fa-circle-check'));
                    var codes = (reason.codes || []).join(', ');
                    line.appendChild(doc.createTextNode(' ' + (codes && reason.text ? codes + ': ' + reason.text
                        : codes || reason.text)));
                    reasons.appendChild(line);
                });
                body.appendChild(reasons);
            }
            (notice.extra || []).forEach(function (line) {
                if (line) {
                    body.appendChild(element('div', 'small mt-1', line));
                }
            });
            var facts = [];
            if (notice.event) {
                facts.push(text('consent.label.event', [notice.event]));
            }
            if (notice.code) {
                facts.push(text('label.notice.code', [notice.code]));
            }
            if (notice.reason) {
                facts.push(text('consent.label.serviceReason', [notice.reason]));
            }
            if (notice.supportRef) {
                facts.push(text('label.notice.supportRef', [notice.supportRef]));
            }
            if (facts.length) {
                body.appendChild(element('div', 'small mt-1', facts.join(' · ')));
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

        var ACTION_LOOK = {
            TRY_AGAIN: {style: 'btn-outline-primary', icon: 'fa-rotate-right', label: 'btn.tryAgain'},
            CONNECT: {style: 'btn-primary', icon: 'fa-plug', label: 'btn.connect'},
            TAKE_OVER: {style: 'btn-primary', icon: 'fa-right-left', label: 'consent.btn.takeOver'},
            CANCEL: {style: 'btn-outline-secondary', icon: 'fa-xmark', label: 'consent.btn.cancel'},
            SEARCH_AGAIN: {style: 'btn-outline-primary', icon: 'fa-magnifying-glass', label: 'consent.btn.searchAgain'}
        };

        function actionControl(action) {
            if (action === 'PICK_ORGANISATION') {
                var link = element('a', 'btn btn-sm btn-outline-primary');
                var pickUrl = reconnect.localUrl(contextPath + '/oneId/uaoSelect');
                if (pickUrl) {
                    link.href = pickUrl;
                } else {
                    link.classList.add('disabled');
                    link.setAttribute('aria-disabled', 'true');
                }
                link.target = '_blank';
                link.rel = 'noopener noreferrer';
                link.appendChild(icon('fa-sitemap'));
                link.appendChild(doc.createTextNode(' ' + text('btn.pickOrganisation')));
                return link;
            }
            var look = ACTION_LOOK[action] || ACTION_LOOK.TRY_AGAIN;
            var button = element('button', 'btn btn-sm ' + look.style);
            button.type = 'button';
            button.setAttribute('data-consent-action', action);
            button.appendChild(icon(look.icon));
            button.appendChild(doc.createTextNode(' ' + text(look.label)));
            return button;
        }

        /** What the page shows for one step answer. */
        function noticeFor(answer, actions) {
            return {
                level: answer.level || 'info',
                text: answer.message || '',
                items: answer.items || [],
                event: answer.failedEvent || '',
                code: answer.eventCode || '',
                reason: answer.eventReason || '',
                supportRef: answer.supportRef || '',
                extra: [answer.closeNotice, answer.supersededNotice],
                actions: actions || answer.actions || []
            };
        }

        function showPromptNotice(notice) {
            promptNotice.textContent = '';
            if (step) {
                step.lastNotice = notice;
            }
            if (notice) {
                promptNotice.appendChild(noticeElement(notice));
                announceNotice(notice);
            }
        }

        /**
         * @param {boolean} [quiet] true when the notice is said with the search shown after it,
         *                          whose announcement would otherwise replace it
         */
        function showPageNotice(notice, quiet) {
            pageNotices.textContent = '';
            if (notice) {
                pageNotices.appendChild(noticeElement(notice));
                if (!quiet) {
                    announceNotice(notice);
                }
            }
        }

        function showToast(message) {
            var box = doc.getElementById('dhdrConsentToast');
            if (!box || !message) {
                return;
            }
            doc.getElementById('dhdrConsentToastText').textContent = message;
            window.bootstrap.Toast.getOrCreateInstance(box).show();
        }

        // ------------------------------------------------------------- prompt

        function setDeciding(on) {
            decisionButtons.hidden = !on;
            reasonField.disabled = !on;
            decisionButtons.querySelectorAll('button').forEach(function (button) {
                button.disabled = !on;
            });
        }

        function showWorking(key) {
            stopElapsed();
            promptStatus.hidden = false;
            var started = Date.now();
            var words = doc.getElementById('dhdrConsentStatusText');
            function paint() {
                words.textContent = key === 'consent.label.submitting'
                    ? text(key, [Math.floor((Date.now() - started) / 1000)]) : text(key);
            }
            paint();
            announce(words.textContent, true);
            if (key === 'consent.label.submitting') {
                elapsedTimer = window.setInterval(paint, 1000);
            }
        }

        function stopElapsed() {
            if (elapsedTimer) {
                window.clearInterval(elapsedTimer);
                elapsedTimer = null;
            }
            promptStatus.hidden = true;
        }

        function openPrompt(searchRef, period) {
            if (step && (step.open || step.busy)) {
                // A step under way, or whose decision is on its way, is never replaced by a
                // prompt: the answer could open a session. The prompt for a search that ran
                // meanwhile opens once that step has ended (section 6.2).
                step.waiting = {searchRef: searchRef, period: period};
                return;
            }
            step = {searchRef: searchRef, period: period, overrideRef: '', decision: '', open: false,
                viewlet: null, reported: false};
            reasonField.value = '';
            doc.getElementById('dhdrConsentMessage').textContent = labels['mandated.consentBlocked'] || '';
            showPromptNotice(null);
            promptActions.textContent = '';
            stopElapsed();
            setDeciding(true);
            promptModal.show();
        }

        function closePrompt() {
            stopElapsed();
            promptModal.hide();
        }

        /**
         * True when a reply no longer has a say: the page has moved to another step, or this
         * step has finished or decided its ending, whose own report decides what the page shows.
         */
        function moved(mine) {
            return step !== mine || mine.reported || !!mine.ending;
        }

        async function decide(decision) {
            var mine = step;
            if (!mine || mine.decision || mine.busy) {
                return;
            }
            var reason = (reasonField.value || '').trim();
            if (reason.length > REASON_MAX) {
                showPromptNotice({level: 'danger', text: text('consent.msg.reasonTooLong')});
                return;
            }
            setDeciding(false);
            showPromptNotice(null);
            showWorking(decision === 'CONTINUE' ? 'consent.label.submitting' : 'consent.label.recording');
            mine.busy = true;
            try {
                var answer = await post('/dhdr/consentDecision',
                    {searchRef: mine.searchRef, decision: decision, reason: reason});
                mine.busy = false;
                if (moved(mine) || settleDeferred(mine, answer)) {
                    return;
                }
                if (answer.status === 'CONFLICT' && answer.decision === 'CONTINUE' && answer.overrideRef
                        && decision !== 'CONTINUE') {
                    // An earlier Continue for this search was recorded though its answer never
                    // came. The user has now chosen not to go on: that step is ended and reported,
                    // so a session it may have opened is closed.
                    mine.overrideRef = answer.overrideRef;
                    mine.decision = 'CONTINUE';
                    mine.open = true;
                    reportEnding('CONTEXT_ABANDONED', null);
                    return;
                }
                if (answer.status === 'INVALID' || answer.status === 'INTERNAL_ERROR') {
                    stopElapsed();
                    setDeciding(true);
                    var reasons = (answer.errors || []).indexOf('REASON_TOO_LONG') >= 0
                        ? [text('consent.msg.reasonTooLong')] : [];
                    showPromptNotice({level: 'danger', text: answer.message || text('consent.msg.INTERNAL_ERROR'),
                        items: reasons});
                    return;
                }
                mine.decision = answer.decision || decision;
                handle(answer);
            } catch (failure) {
                mine.busy = false;
                if (moved(mine) || settleDeferred(mine, null, failureMessage(failure))) {
                    return;
                }
                // The decision may or may not have been recorded; choosing again finds it.
                stopElapsed();
                setDeciding(true);
                showPromptNotice({level: 'danger', text: failureMessage(failure)});
            }
        }

        async function sendContext(takeOver) {
            var mine = step;
            if (!mine || !mine.overrideRef || moved(mine)) {
                return;
            }
            showPromptNotice(null);
            promptActions.textContent = '';
            showWorking('consent.label.submitting');
            mine.busy = true;
            try {
                var answer = await post('/dhdr/consentContext', {
                    overrideRef: mine.overrideRef,
                    takeOver: takeOver ? 'true' : 'false',
                    takeOverRef: takeOver ? mine.otherRef : null
                });
                mine.busy = false;
                if (takeOver && (answer.supersededNotice || (answer.status !== 'OTHER_SESSION_OPEN'
                        && answer.status !== 'CONFLICT' && answer.status !== 'INVALID'))) {
                    // An error can come after the other session was taken over, and so can an
                    // offer of a session or a conflict, which then say what became of its close;
                    // the poll this brings in another window changes nothing there when it was not.
                    announceTakeOver();
                }
                if (moved(mine) || settleDeferred(mine, answer)) {
                    return;
                }
                if (answer.status === 'INVALID') {
                    unreadable(answer);
                    return;
                }
                if (answer.status === 'INTERNAL_ERROR') {
                    contextUnanswered(answer.message || text('consent.msg.INTERNAL_ERROR'));
                    return;
                }
                handle(answer);
            } catch (failure) {
                mine.busy = false;
                if (takeOver) {
                    // A take-over whose answer was lost may still have taken the other session over.
                    announceTakeOver();
                }
                if (!moved(mine) && !settleDeferred(mine, null, failureMessage(failure))) {
                    contextUnanswered(failureMessage(failure));
                }
            }
        }

        /** Answers after which the server may still hold the step open, with its session. */
        var STILL_OPEN = ['VIEWLET_READY', 'OTHER_SESSION_OPEN', 'CONTEXT_FAILED', 'PATIENT_OPEN_REFUSED',
            'INTERNAL_ERROR'];

        /**
         * After the answer to a request that was on its way when the page moved on (another
         * search, an organisation switch). The ending decided meanwhile is reported now, so it
         * never overtakes what that request sent (section 6.2). When the step cannot be on the
         * server any more, or nothing is known of it, it ends on the page and a prompt that
         * waited for it opens.
         *
         * @param {Object} mine the step
         * @param {?Object} answer the reply, or null when none came
         * @param {string} [words] what went wrong when none came
         * @return {boolean} true when the step was ended here and the answer has nothing left to do
         */
        function settleDeferred(mine, answer, words) {
            var deferred = mine.deferred;
            if (!deferred) {
                return false;
            }
            mine.deferred = null;
            if (answer && answer.overrideRef) {
                mine.overrideRef = answer.overrideRef;
            }
            if (answer && answer.status === 'OUTCOME_RECORDED') {
                // The request's answer is already the report of the step's ending (a take-over
                // the server found while it ran, which sent the close): nothing is reported
                // again, and the answer is shown with what became of that close.
                mine.leftBehind = true;
                return false;
            }
            var continuing = mine.decision === 'CONTINUE' || !!(answer && answer.decision === 'CONTINUE');
            var mayBeOpen = !answer || STILL_OPEN.indexOf(answer.status) >= 0
                || (answer.status === 'CONFLICT' && answer.decision === 'CONTINUE');
            // A step taken over meanwhile takes any ending as its report (section 6.2).
            var superseded = deferred === 'SUPERSEDED' || takenOver(answer);
            if (mine.overrideRef && (superseded || (continuing && mayBeOpen))) {
                if (superseded) {
                    viewletModal.hide();
                    closePrompt();
                }
                mine.decision = 'CONTINUE';
                mine.open = true;
                keepTakeOverNotice(mine, answer);
                reportEnding(deferred, null);
                return true;
            }
            if (!answer || answer.status === 'INVALID' || answer.status === 'INTERNAL_ERROR') {
                if (!mine.overrideRef && deferred === 'ORGANISATION_SWITCH') {
                    // A decision whose answer did not come: the prompt stays, as it would had the
                    // switch come before Continue, and the user's next choice there finds a
                    // Continue that was recorded (decide).
                    return false;
                }
                leaveStep({level: 'danger', text: words || answer.message || text('consent.msg.INTERNAL_ERROR')});
                return true;
            }
            mine.leftBehind = true; // the answer closed the step; handle() leaves it on the page
            return false;
        }

        /**
         * Ends a step the page has moved past or the server has closed: what it said goes on the
         * page, with what can still be done, and a prompt that waited for it opens.
         */
        function leaveStep(notice) {
            var ended = step;
            finishStep();
            closePrompt();
            var left = notice || {level: 'info', text: ''};
            left.actions = (left.actions || []).filter(function (kept) {
                return kept === 'CONNECT' || kept === 'PICK_ORGANISATION';
            }).concat(['SEARCH_AGAIN']);
            showPageNotice(left);
            openWaitingPrompt(ended);
        }

        /**
         * A context request with no step answer. The step stays open: Try again asks again, and
         * Cancel reports it, so the patient context it may have opened is closed (section 6.2).
         */
        function contextUnanswered(words) {
            stopElapsed();
            showPromptNotice({level: 'danger', text: words, actions: ['TRY_AGAIN', 'CANCEL']});
        }

        // ------------------------------------------------------------- step answers

        /** Ends the step on this page: nothing more is polled or reported for it. */
        function finishStep() {
            if (step) {
                step.open = false;
                step.reported = true;
            }
            stopPolling();
            stopViewlet();
        }

        /**
         * A request CARLOS could not read. Sent again it would be read the same way, so the step
         * ends on the page; the server offers to close what it left open at the user's next
         * override (section 6.2).
         */
        function unreadable(answer) {
            finishedOnPage({level: 'danger', message: answer.message || text('consent.msg.INVALID')});
        }

        /** A decision that is finished: the modal closes and the page offers Search again. */
        function finishedOnPage(answer) {
            var ended = step;
            finishStep();
            closePrompt();
            viewletModal.hide();
            showPageNotice(withTakeOverNotice(noticeFor(answer, ['SEARCH_AGAIN']), ended));
            openWaitingPrompt(ended);
        }

        /**
         * An answer that a report of the step's ending replaces, unshown, can be a take-over's: what
         * it said of the other session's close is kept, and said with the report's answer.
         */
        function keepTakeOverNotice(mine, answer) {
            if (answer && answer.supersededNotice) {
                mine.takeOverNotice = answer.supersededNotice;
            }
        }

        /** @return {Object} the notice, with what a replaced take-over answer said of its close */
        function withTakeOverNotice(notice, ended) {
            var kept = ended && ended.takeOverNotice;
            if (kept && notice.extra.indexOf(kept) < 0) {
                notice.extra = notice.extra.concat([kept]);
            }
            return notice;
        }

        /** Opens the prompt for a search that ran while the step that has now ended was ending. */
        function openWaitingPrompt(ended) {
            var waiting = ended && ended.waiting;
            if (waiting && step === ended) {
                ended.waiting = null;
                openPrompt(waiting.searchRef, waiting.period);
            }
        }

        function handle(answer) {
            if (answer.overrideRef) {
                step.overrideRef = answer.overrideRef;
            }
            if (step.decision === 'CONTINUE' && step.overrideRef && !step.reported) {
                step.open = true;
                startPolling();
            }
            if (takenOver(answer) && step.open) {
                keepTakeOverNotice(step, answer);
                reportTakenOver();
                return;
            }
            var ended = step;
            switch (answer.status) {
                case 'DECISION_RECORDED':
                    finishStep();
                    closePrompt();
                    showToast(answer.message);
                    showPageNotice({level: 'info', text: answer.message, actions: ['SEARCH_AGAIN']});
                    openWaitingPrompt(ended);
                    return;
                case 'VIEWLET_READY':
                    stopElapsed();
                    closePrompt();
                    openViewlet(answer);
                    if (answer.supersededNotice) {
                        // A take-over that went on to the viewlet: what became of the other
                        // session's close is said in the window the user now sees (section 6.2),
                        // which keeps it (openViewlet), and again with the step's ending, since the
                        // window can close before it is read (three blocked loads, a switch).
                        keepTakeOverNotice(ended, answer);
                        announce(answer.supersededNotice);
                    }
                    return;
                case 'OTHER_SESSION_OPEN':
                case 'CONTEXT_FAILED':
                case 'PATIENT_OPEN_REFUSED':
                    // The step is still open: the user retries, takes over, connects or cancels.
                    // A take-over names the session this answer offered, so it never ends a
                    // session the user has not been shown (section 6.2).
                    if (answer.status === 'OTHER_SESSION_OPEN') {
                        ended.otherRef = answer.otherRef || null;
                    }
                    stopElapsed();
                    showPromptNotice(noticeFor(answer));
                    return;
                case 'OUTCOME_RECORDED':
                    showOutcome(answer, null);
                    return;
                case 'NOT_STARTED':
                case 'CONNECT_REQUIRED':
                case 'AUTHORITY_PENDING':
                    // The server has closed the decision; what is left is to connect, choose an
                    // organisation or search again.
                    if (ended.waiting || ended.leftBehind) {
                        // The page has moved on: this goes on the page, and the prompt that waited opens.
                        leaveStep(noticeFor(answer, answer.actions || []));
                        return;
                    }
                    finishStep();
                    stopElapsed();
                    showPromptNotice(noticeFor(answer, answer.actions && answer.actions.length
                        ? answer.actions.concat(['CANCEL']) : ['SEARCH_AGAIN', 'CANCEL']));
                    return;
                default:
                    // SESSION_SUPERSEDED, SEARCH_TOO_OLD, FINISHED, CONNECTION_CHANGED, CONFLICT,
                    // NOT_FOUND
                    if (answer.status === 'CONFLICT' && answer.decision === 'CONTINUE' && !answer.finalOutcome
                            && ended.open) {
                        // Another request changed this step first: one still under way (a Continue
                        // or a context request sent again while the first ran) may open a session
                        // this page cannot show, and a take-over may have lost to another. The step
                        // is ended and reported, so any session it holds is closed, and the page
                        // says why it ended (section 6.2).
                        ended.endedBecause = noticeFor(answer, ['SEARCH_AGAIN']);
                        // A take-over that lost its own step still says what became of the other
                        // session's close when the report's answer replaces this one.
                        keepTakeOverNotice(ended, answer);
                        reportEnding('CONTEXT_ABANDONED', null);
                        return;
                    }
                    finishedOnPage(answer);
            }
        }

        /** The answer to a close report: the outcome, the search that followed, and any notice. */
        function showOutcome(answer, message) {
            var ended = step;
            finishStep();
            closePrompt();
            viewletModal.hide();
            var notice = noticeFor(answer);
            if (ended.endedBecause && answer.finalOutcome === 'CONTEXT_ABANDONED') {
                // The page ended the step for a reason of its own: that reason is what it says,
                // with what became of the close. A step that ended otherwise meanwhile (taken over)
                // says how it ended instead.
                notice = Object.assign({}, ended.endedBecause,
                    {extra: ended.endedBecause.extra.concat(notice.extra)});
            } else if (answer.toast) {
                showToast(answer.message);
            }
            withTakeOverNotice(notice, ended);
            if (message && message.reasons.length) {
                notice.reasons = message.reasons;
            }
            // A search the user started while this ending was being reported is newer than the
            // one that followed it, and is the one left on the page.
            var search = ended.searchedSince ? null : answer.search;
            if (!search && !notice.actions.length) {
                notice.actions = ['SEARCH_AGAIN'];
            }
            var shown = notice.text || (notice.reasons && notice.reasons.length) || notice.extra.some(Boolean);
            showPageNotice(shown ? notice : null, !!search);
            if (search) {
                // The search shown is newer than any waiting prompt's, and brings its own prompt
                // when the block still stands. A danger notice is an alert, read by itself.
                ended.waiting = null;
                history.showConsentSearch(search, ended.period,
                    shown && notice.level !== 'danger' ? spokenText(notice) : '');
            } else {
                openWaitingPrompt(ended);
            }
        }

        /**
         * Reports how the consent session ended. Once per step: the first ending decided is the
         * only one reported. A report that went unanswered, or failed on the server, is offered
         * again with Try again and sent again by itself when another search starts; one CARLOS
         * could not read is not, since it would be read the same way. Called with no ending, it
         * sends that first one again.
         */
        async function reportEnding(ending, message) {
            var mine = step;
            if (!mine || !mine.overrideRef || mine.reported) {
                return;
            }
            var again = !!mine.ending;
            if (!mine.ending) {
                mine.ending = {ending: ending, message: message || null};
            }
            var decided = mine.ending;
            mine.reported = true;
            stopPolling();
            stopViewlet();
            showEnding(again);
            try {
                var answer = await post('/dhdr/viewletOutcome', endingParams(mine.overrideRef, decided));
                if (step !== mine) {
                    // Not reached: a step stays the page's until its ending is answered, and an
                    // answer for another step has nothing on the page to change.
                    return;
                }
                if (answer.status === 'OUTCOME_RECORDED') {
                    showOutcome(answer, decided.message);
                } else if (answer.status === 'INVALID') {
                    unreadable(answer);
                } else if (answer.status === 'INTERNAL_ERROR') {
                    retryReport(mine, answer.message || text('consent.msg.INTERNAL_ERROR'));
                } else {
                    finishedOnPage(answer);
                }
            } catch (failure) {
                if (step === mine) {
                    retryReport(mine, failureMessage(failure));
                }
            }
        }

        /** The report of one ending, with the viewlet's return codes when it sent a result. */
        function endingParams(overrideRef, decided) {
            var params = {overrideRef: overrideRef, ending: decided.ending};
            var message = decided.message;
            if (message) {
                params.successCode = message.successes;
                params.errorCode = message.errors;
                params.utilityCode = message.utility;
                params.dropped = String(message.dropped);
            }
            return params;
        }

        /**
         * While an ending's report is on its way, the window that shows the step says so, with
         * no buttons to press meanwhile. A report sent again from the page's own notice replaces
         * that notice and its Try again.
         */
        function showEnding(again) {
            if (!again && promptModal.isAsked()) {
                promptActions.textContent = '';
                showPromptNotice(null);
                setDeciding(false);
                showWorking('consent.label.ending');
            } else if (!again && viewletModal.isAsked()) {
                showViewletNotice(null);
                loading.hidden = false;
                loadingText.textContent = text('consent.label.ending');
                announce(loadingText.textContent, true);
            } else {
                showPageNotice({level: 'info', text: text('consent.label.ending')}, true);
                announce(text('consent.label.ending'), true);
            }
        }

        function retryReport(mine, words) {
            closePrompt();
            viewletModal.hide();
            mine.reported = false;
            var message = mine.ending.message;
            showPageNotice({level: 'danger', text: words, reasons: message ? message.reasons : [],
                actions: ['TRY_AGAIN']});
        }

        // ------------------------------------------------------------- viewlet

        function openViewlet(answer) {
            var now = Date.now();
            step.viewlet = {
                url: answer.launchUrl,
                origin: answer.viewletOrigin || originOf(answer.launchUrl),
                endpoint: answer.viewletEndpoint,
                loadMs: Math.max(1, answer.loadSeconds || 15) * 1000,
                idleMs: answer.idleSeconds ? answer.idleSeconds * 1000 : 0,
                fixedEndAt: answer.fixedEndSeconds !== null && answer.fixedEndSeconds !== undefined
                    ? now + answer.fixedEndSeconds * 1000 : 0,
                usableUntil: answer.usableSeconds !== null && answer.usableSeconds !== undefined
                    ? now + answer.usableSeconds * 1000 : 0,
                attempt: 0,
                recorded: false,
                failures: 0,
                frame: null,
                loaded: false,
                loadTimer: null,
                settleTimer: null,
                connectionEndedShown: false,
                warned: false,
                kept: answer.supersededNotice ? {level: 'info', text: answer.supersededNotice} : null
            };
            showViewletNotice(null);
            viewletModal.show();
            startTicking();
            loadAttempt();
        }

        /**
         * Replaces what the viewlet window says. A notice the step keeps there, what became of the
         * other session's close after a take-over, stays above whatever replaces it.
         */
        function showViewletNotice(notice) {
            viewletNotice.textContent = '';
            var kept = step && step.viewlet && step.viewlet.kept;
            if (kept) {
                viewletNotice.appendChild(noticeElement(kept));
            }
            if (notice) {
                viewletNotice.appendChild(noticeElement(notice));
            }
        }

        function stopViewlet() {
            var viewlet = step && step.viewlet;
            if (viewlet) {
                window.clearTimeout(viewlet.loadTimer);
                window.clearTimeout(viewlet.settleTimer);
                if (viewlet.frame) {
                    viewlet.frame.remove();
                    viewlet.frame = null;
                }
            }
            stopTicking();
        }

        /** One load of the frame: a fresh iframe, timed for the gateway timeout period (VF05.01). */
        function loadAttempt() {
            var viewlet = step.viewlet;
            window.clearTimeout(viewlet.loadTimer);
            window.clearTimeout(viewlet.settleTimer);
            if (viewlet.frame) {
                viewlet.frame.remove();
            }
            // The first three loads are recorded, as attempts 1 to 3; a Reload after them is not.
            var recorded = viewlet.attempt < MAX_ATTEMPTS;
            if (recorded) {
                viewlet.attempt++;
            }
            viewlet.recorded = recorded;
            viewlet.loaded = false;
            viewlet.blockedOrigin = '';
            var attemptNo = viewlet.attempt;
            loading.hidden = false;
            loadingText.textContent = text('consent.label.loading', [viewlet.failures + 1, MAX_ATTEMPTS]);
            var frame = doc.createElement('iframe');
            frame.className = 'dhdr-viewlet-frame';
            frame.title = text('consent.title.viewlet');
            frame.setAttribute('sandbox', 'allow-forms allow-scripts allow-same-origin allow-modals');
            frame.addEventListener('load', function () {
                if (viewlet.frame !== frame || viewlet.loaded) {
                    return;
                }
                // A frame the policy blocked fires load too; wait for the browser's report first.
                window.clearTimeout(viewlet.settleTimer);
                viewlet.settleTimer = window.setTimeout(function () {
                    if (viewlet.frame !== frame || viewlet.loaded || viewlet.blockedOrigin) {
                        return;
                    }
                    viewlet.loaded = true;
                    viewlet.failures = 0;
                    window.clearTimeout(viewlet.loadTimer);
                    loading.hidden = true;
                    if (recorded) {
                        recordAttempt(attemptNo, 'LOADED', '');
                    }
                }, LOAD_SETTLE_MS);
            });
            viewlet.frame = frame;
            viewlet.loadTimer = window.setTimeout(function () {
                if (viewlet.frame === frame && !viewlet.loaded) {
                    loadFailed(attemptNo, recorded, 'FAILED', '');
                }
            }, viewlet.loadMs);
            frame.src = viewlet.url;
            frameBox.appendChild(frame);
        }

        function loadFailed(attemptNo, recorded, status, blockedOrigin) {
            var viewlet = step.viewlet;
            window.clearTimeout(viewlet.loadTimer);
            window.clearTimeout(viewlet.settleTimer);
            if (recorded) {
                recordAttempt(attemptNo, status, blockedOrigin);
            }
            // Only loads that failed in a row count: a Reload of a viewlet that has loaded starts
            // the count again.
            viewlet.failures++;
            if (viewlet.failures < MAX_ATTEMPTS) {
                loadAttempt();
                return;
            }
            // Three loads failed in a row: the operation is cancelled and the close is sent (section 6.4).
            // The third load's record can reach CARLOS after this report; it is recorded all the same.
            reportEnding('NOT_LOADED', null);
        }

        async function recordAttempt(attemptNo, status, blockedOrigin) {
            var mine = step;
            if (!mine || !mine.overrideRef || !mine.viewlet) {
                return;
            }
            try {
                var answer = await post('/dhdr/viewletAttempt', {
                    overrideRef: mine.overrideRef, attemptNo: String(attemptNo), status: status,
                    endpoint: mine.viewlet.endpoint, blockedOrigin: blockedOrigin || null
                });
                if (moved(mine)) {
                    return;
                }
                if (takenOver(answer)) {
                    reportTakenOver();
                } else if (answer.status !== 'ATTEMPT_RECORDED' && answer.status !== 'INVALID'
                        && answer.status !== 'INTERNAL_ERROR') {
                    // The decision finished elsewhere: the viewlet must not stay open on it.
                    finishedOnPage(answer);
                }
            } catch (ignored) {
                // A record that did not arrive changes nothing on screen; the outcome still closes.
            }
        }

        /**
         * The page's own frame policy blocked a load (section 6.4). A report-only violation,
         * which the packaged web server's policy raises, is not a block.
         */
        function onPolicyViolation(event) {
            var viewlet = step && step.viewlet;
            if (!viewlet || !viewlet.frame || event.disposition !== 'enforce') {
                return;
            }
            var directive = event.effectiveDirective || event.violatedDirective || '';
            if (directive.indexOf('frame-src') !== 0) {
                return;
            }
            var blocked = originOf(event.blockedURI) || '';
            if (viewlet.loaded) {
                // The viewlet navigated to an origin the page does not allow: shown, and the user
                // chooses between Reload and Close.
                showViewletNotice({level: 'danger',
                    text: text('consent.msg.viewletBlocked', [blocked || event.blockedURI || ''])});
                if (viewlet.recorded) {
                    recordAttempt(viewlet.attempt, 'BLOCKED', blocked);
                }
                return;
            }
            viewlet.blockedOrigin = blocked || 'blocked';
            showViewletNotice({level: 'warning',
                text: text('consent.msg.viewletBlocked', [blocked || event.blockedURI || ''])});
            loadFailed(viewlet.attempt, viewlet.recorded, 'BLOCKED', blocked);
        }

        function onViewletMessage(event) {
            var viewlet = step && step.viewlet;
            if (!viewlet || !viewlet.frame || event.origin !== viewlet.origin
                    || event.source !== viewlet.frame.contentWindow) {
                return;
            }
            var message = readViewletMessage(event.data);
            if (!message) {
                return;
            }
            reportEnding('MESSAGE', message);
        }

        // ------------------------------------------------------------- time limits

        function startTicking() {
            stopTicking();
            paintLimits();
            tickTimer = window.setInterval(paintLimits, 1000);
        }

        function stopTicking() {
            if (tickTimer) {
                window.clearInterval(tickTimer);
                tickTimer = null;
            }
        }

        /**
         * The window says from the start when the user will be signed out (section 6.4). The page
         * counts from its own last request that was the user's, so activity elsewhere can only
         * make the real time later than the one shown.
         */
        function paintLimits() {
            var viewlet = step && step.viewlet;
            if (!viewlet) {
                return;
            }
            var now = Date.now();
            var signOutAt = viewlet.idleMs ? lastUserRequestAt + viewlet.idleMs : 0;
            var fixedFirst = viewlet.fixedEndAt && (!signOutAt || viewlet.fixedEndAt <= signOutAt);
            var limitsBox = doc.getElementById('dhdrViewletLimits');
            if (fixedFirst) {
                limitsText.textContent = text('consent.label.sessionEndsAt', [clockTime(viewlet.fixedEndAt)]);
                stayButton.hidden = true;
            } else if (signOutAt) {
                var soon = signOutAt - now <= WARN_BEFORE_MS;
                limitsText.textContent = text(soon ? 'consent.label.signOutSoon' : 'consent.label.signOutAt',
                    [clockTime(signOutAt)]);
                stayButton.hidden = false;
                if (soon && !viewlet.warned) {
                    viewlet.warned = true;
                    announce(limitsText.textContent);
                } else if (!soon) {
                    viewlet.warned = false;
                }
            } else {
                limitsText.textContent = '';
                stayButton.hidden = true;
            }
            var ending = fixedFirst ? viewlet.fixedEndAt - now <= WARN_BEFORE_MS
                : (signOutAt && signOutAt - now <= WARN_BEFORE_MS);
            limitsBox.className = 'small px-3 py-2 border-bottom ' + (ending ? 'bg-warning-subtle' : 'bg-body-tertiary');
            if (viewlet.usableUntil) {
                var left = viewlet.usableUntil - now;
                if (left > 0) {
                    connectionText.textContent = text('consent.label.connectionLeft', [minutesAndSeconds(left)]);
                } else {
                    connectionText.textContent = text('consent.msg.connectionEnded');
                    if (!viewlet.connectionEndedShown) {
                        viewlet.connectionEndedShown = true;
                        announce(connectionText.textContent);
                    }
                }
            } else {
                connectionText.textContent = '';
            }
        }

        // ------------------------------------------------------------- polling

        function startPolling() {
            if (!pollTimer) {
                pollTimer = window.setInterval(poll, POLL_MS);
            }
        }

        function stopPolling() {
            if (pollTimer) {
                window.clearInterval(pollTimer);
                pollTimer = null;
            }
        }

        /** Asks whether this window's session is still the current one (section 6.2). */
        async function poll(asUser) {
            var mine = step;
            if (!mine || !mine.open || mine.busy || !mine.overrideRef || mine.reported || mine.ending) {
                // While a context request is under way its own answer says how the step stands.
                return;
            }
            var answer;
            try {
                answer = await post('/dhdr/consentSession', {overrideRef: mine.overrideRef}, !asUser);
            } catch (failure) {
                if (moved(mine) || mine.busy) {
                    // A request sent meanwhile meets the same failure and says it itself.
                    return;
                }
                if (failure instanceof ReplyFailure
                        && (failure.status === 200 || failure.status === 401 || failure.status === 403)) {
                    // A sign-in page or an error page: the CARLOS session has ended. It is said
                    // in whichever window shows the step, which keeps the buttons that can still
                    // end it: the prompt has no other way out.
                    stopPolling();
                    var ended = {level: 'danger', text: text('consent.msg.sessionEnded')};
                    if (viewletModal.isAsked()) {
                        showViewletNotice(ended);
                    } else if (promptModal.isAsked()) {
                        var shown = mine.lastNotice && mine.lastNotice.actions;
                        ended.actions = shown && shown.length ? shown : ['CANCEL'];
                        showPromptNotice(ended);
                    } else {
                        showPageNotice(ended);
                    }
                }
                return; // a window that cannot reach CARLOS stays as it is until it can
            }
            if (moved(mine)) {
                return;
            }
            if (mine.busy) {
                // A request sent after this check is on its way, and its answer says how the step
                // stands. A take-over learned meanwhile is reported once that answer comes, so the
                // report never overtakes it (settleDeferred).
                if (answer.status === 'SESSION_SUPERSEDED' || takenOver(answer)) {
                    mine.deferred = mine.deferred || 'SUPERSEDED';
                }
                return;
            }
            if (answer.status === 'SESSION_SUPERSEDED' || takenOver(answer)) {
                reportTakenOver();
            } else if (answer.status === 'SESSION_CLOSED' || answer.status === 'NOT_FOUND'
                    || answer.status === 'FINISHED') {
                finishedOnPage(answer.status === 'SESSION_CLOSED'
                    ? {level: 'warning', message: text('consent.msg.FINISHED')} : answer);
            }
        }

        /**
         * A step another window, or another browser, has taken over. It is closed at once and
         * reported: the server takes any ending a superseded window reports as its report, and
         * this window may be the only one that can still send that session's close (section 6.2).
         */
        function reportTakenOver() {
            viewletModal.hide();
            closePrompt();
            reportEnding('SUPERSEDED', null);
        }

        /** An answer saying the step was taken over: FINISHED, with the outcome the take-over recorded. */
        function takenOver(answer) {
            return !!answer && answer.status === 'FINISHED' && answer.finalOutcome === 'SUPERSEDED';
        }

        // ------------------------------------------------------------- other windows

        function announceTakeOver() {
            if (takeOverChannel) {
                try {
                    takeOverChannel.postMessage(TAKE_OVER_MESSAGE);
                } catch (ignored) {
                    // the other windows' polls find it within 15 seconds
                }
            }
        }

        function listen() {
            if (typeof window.BroadcastChannel === 'undefined') {
                return;
            }
            try {
                takeOverChannel = new window.BroadcastChannel(TAKE_OVER_CHANNEL + contextPath);
                takeOverChannel.addEventListener('message', function (event) {
                    if (event.data === TAKE_OVER_MESSAGE && step && step.open) {
                        poll(false); // the server says whether this window was the one taken over
                    }
                });
                var organisation = new window.BroadcastChannel(ORGANISATION_CHANNEL + contextPath);
                organisation.addEventListener('message', function (event) {
                    // A step whose ending is decided keeps it: its report is sent again as it was.
                    if (event.data === ORGANISATION_MESSAGE && step && (step.open || step.busy)
                            && !step.reported && !step.ending) {
                        if (step.busy) {
                            // Reported once the request under way is answered (settleDeferred).
                            step.deferred = step.deferred || 'ORGANISATION_SWITCH';
                            return;
                        }
                        viewletModal.hide();
                        closePrompt();
                        reportEnding('ORGANISATION_SWITCH', null);
                    }
                });
            } catch (ignored) {
                // without the channels, the polls still find a take-over
            }
        }

        // ------------------------------------------------------------- wiring

        page.addEventListener('dhdr:consentBlocked', function (event) {
            var detail = event.detail || {};
            if (detail.searchRef) {
                openPrompt(String(detail.searchRef), detail.period || null);
            }
        });
        page.addEventListener('dhdr:searchStarted', function () {
            showPageNotice(null);
            if (!step) {
                return;
            }
            // A prompt waiting for an earlier search is out of date: this search, if it is
            // blocked too, brings its own.
            step.waiting = null;
            if (step.ending) {
                // This search, not the one that follows the ending's report, is left on the page.
                step.searchedSince = true;
            }
            if (step.reported) {
                return;
            }
            if (step.ending) {
                // An ending that could not be recorded is sent again first; a prompt the new
                // search brings waits for its answer.
                reportEnding();
            } else if (step.busy && !step.viewlet) {
                // A decision or context request is on its way: the step is left once it is
                // answered, so that its report never overtakes what that request sends.
                step.deferred = step.deferred || 'CONTEXT_ABANDONED';
            } else if (step.open && !step.viewlet) {
                // A context left part-way while another search starts (section 6.2).
                reportEnding('CONTEXT_ABANDONED', null);
            }
        });
        decisionButtons.addEventListener('click', function (event) {
            var button = event.target.closest('button[data-consent-decision]');
            if (button) {
                decide(button.getAttribute('data-consent-decision'));
            }
        });

        function onAction(event) {
            var button = event.target.closest('button[data-consent-action]');
            if (!button) {
                return;
            }
            var action = button.getAttribute('data-consent-action');
            if (!step && action !== 'SEARCH_AGAIN') {
                return;
            }
            if (action === 'TRY_AGAIN') {
                if (step.ending) {
                    reportEnding(); // the ending whose report could not be read
                } else {
                    sendContext(false);
                }
            } else if (action === 'TAKE_OVER') {
                sendContext(true);
            } else if (action === 'CONNECT') {
                // Leaving reports the open step as the window goes; the search runs on return.
                history.connect(step.period);
            } else if (action === 'CANCEL') {
                if (step.busy || (step.ending && step.reported)) {
                    return; // a request, or the ending's report, is on its way and says what follows
                }
                if (step.open && !step.reported) {
                    reportEnding('CONTEXT_ABANDONED', null);
                } else {
                    // The server has already closed the decision: leave what it said on the page,
                    // with what can still be done.
                    leaveStep(step.lastNotice);
                }
            } else if (action === 'SEARCH_AGAIN') {
                var period = step ? step.period : null;
                closePrompt();
                showPageNotice(null);
                if (step && !step.open && !step.busy) {
                    step = null; // an open step, or one whose request is on its way, stays: the search ends it
                }
                history.search(period || history.currentPeriod());
            }
        }

        promptBox.addEventListener('click', onAction);
        pageNotices.addEventListener('click', onAction);
        doc.getElementById('dhdrViewletReload').addEventListener('click', function () {
            if (step && step.viewlet && !step.reported && !step.ending) {
                showViewletNotice(null);
                loadAttempt();
            }
        });
        doc.getElementById('dhdrViewletClose').addEventListener('click', function () {
            if (step && step.viewlet && !step.reported) {
                reportEnding('CLOSED_NO_MESSAGE', null);
            } else {
                viewletModal.hide();
            }
        });
        stayButton.addEventListener('click', function () {
            poll(true).then(paintLimits);
        });
        window.addEventListener('message', onViewletMessage);
        doc.addEventListener('securitypolicyviolation', onPolicyViolation);
        window.addEventListener('pagehide', function () {
            if (step && step.open && step.overrideRef && !step.reported) {
                step.reported = true;
                // An ending whose report could not be read goes as it was decided.
                sendWhileLeaving(endingParams(step.overrideRef, step.ending || {ending: 'WINDOW_LEFT', message: null}));
            }
        });
        listen();

        window.CarlosDhdrConsent = {readViewletMessage: readViewletMessage};
    }

    if (doc.readyState === 'loading') {
        doc.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})(window);
