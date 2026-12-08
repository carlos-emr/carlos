/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
                if (moving) {
                    wanted = 'show';
                } else {
                    instance.show();
                }
            },
            hide: function () {
                if (moving) {
                    wanted = 'hide';
                } else {
                    instance.hide();
                }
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
         * reports a window that leaves.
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

        function announce(message) {
            var region = doc.getElementById('dhdrAnnouncer');
            if (!region) {
                return;
            }
            region.textContent = '';
            window.setTimeout(function () {
                region.textContent = message;
            }, 50);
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
            try {
                return await response.json();
            } catch (unreadable) {
                throw new ReplyFailure(response.status);
            }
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
                link.href = contextPath + '/oneId/uaoSelect';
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
                announce(notice.text);
            }
        }

        function showPageNotice(notice) {
            pageNotices.textContent = '';
            if (notice) {
                pageNotices.appendChild(noticeElement(notice));
                announce(notice.text);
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
            announce(words.textContent);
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
            if (step && step.open) {
                return; // a step under way is never replaced by a prompt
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

        async function decide(decision) {
            if (!step || step.decision) {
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
            try {
                var answer = await post('/dhdr/consentDecision',
                    {searchRef: step.searchRef, decision: decision, reason: reason});
                if (answer.status === 'INVALID' || answer.status === 'INTERNAL_ERROR') {
                    stopElapsed();
                    setDeciding(true);
                    var reasons = (answer.errors || []).indexOf('REASON_TOO_LONG') >= 0
                        ? [text('consent.msg.reasonTooLong')] : [];
                    showPromptNotice({level: 'danger', text: answer.message || text('consent.msg.INTERNAL_ERROR'),
                        items: reasons});
                    return;
                }
                step.decision = answer.decision || decision;
                handle(answer);
            } catch (failure) {
                // The decision may or may not have been recorded; choosing again finds it.
                stopElapsed();
                setDeciding(true);
                showPromptNotice({level: 'danger', text: failureMessage(failure)});
            }
        }

        async function sendContext(takeOver) {
            if (!step || !step.overrideRef) {
                return;
            }
            showPromptNotice(null);
            promptActions.textContent = '';
            showWorking('consent.label.submitting');
            try {
                var answer = await post('/dhdr/consentContext',
                    {overrideRef: step.overrideRef, takeOver: takeOver ? 'true' : 'false'});
                if (takeOver && answer.status !== 'OTHER_SESSION_OPEN' && answer.status !== 'CONFLICT') {
                    announceTakeOver();
                }
                handle(answer);
            } catch (failure) {
                stopElapsed();
                showPromptNotice({level: 'danger', text: failureMessage(failure), actions: ['TRY_AGAIN', 'CANCEL']});
            }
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

        /** A decision that is finished: the modal closes and the page offers Search again. */
        function finishedOnPage(answer) {
            finishStep();
            closePrompt();
            viewletModal.hide();
            showPageNotice(noticeFor(answer, ['SEARCH_AGAIN']));
        }

        function handle(answer) {
            if (answer.overrideRef) {
                step.overrideRef = answer.overrideRef;
            }
            if (step.decision === 'CONTINUE' && step.overrideRef && !step.reported) {
                step.open = true;
                startPolling();
            }
            switch (answer.status) {
                case 'DECISION_RECORDED':
                    finishStep();
                    closePrompt();
                    showToast(answer.message);
                    showPageNotice({level: 'info', text: answer.message, actions: ['SEARCH_AGAIN']});
                    return;
                case 'VIEWLET_READY':
                    stopElapsed();
                    closePrompt();
                    openViewlet(answer);
                    return;
                case 'OTHER_SESSION_OPEN':
                case 'CONTEXT_FAILED':
                case 'PATIENT_OPEN_REFUSED':
                    // The step is still open: the user retries, takes over, connects or cancels.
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
                    finishStep();
                    stopElapsed();
                    showPromptNotice(noticeFor(answer, answer.actions && answer.actions.length
                        ? answer.actions.concat(['CANCEL']) : ['SEARCH_AGAIN', 'CANCEL']));
                    return;
                default:
                    // SESSION_SUPERSEDED, SEARCH_TOO_OLD, FINISHED, CONNECTION_CHANGED, CONFLICT,
                    // NOT_FOUND
                    finishedOnPage(answer);
            }
        }

        /** The answer to a close report: the outcome, the search that followed, and any notice. */
        function showOutcome(answer, message) {
            finishStep();
            closePrompt();
            viewletModal.hide();
            if (answer.toast) {
                showToast(answer.message);
            }
            var notice = noticeFor(answer);
            if (message && message.reasons.length) {
                notice.reasons = message.reasons;
            }
            if (!answer.search && !notice.actions.length) {
                notice.actions = ['SEARCH_AGAIN'];
            }
            var shown = notice.text || (notice.reasons && notice.reasons.length) || notice.extra.some(Boolean);
            showPageNotice(shown ? notice : null);
            if (answer.search) {
                history.showConsentSearch(answer.search, step ? step.period : null);
            }
        }

        /**
         * Reports how the consent session ended. Once per step: a second report is never sent,
         * and a report that could not be read is offered again with Try again.
         */
        async function reportEnding(ending, message) {
            if (!step || !step.overrideRef || step.reported) {
                return;
            }
            step.reported = true;
            stopPolling();
            stopViewlet();
            var params = {overrideRef: step.overrideRef, ending: ending};
            if (message) {
                params.successCode = message.successes;
                params.errorCode = message.errors;
                params.utilityCode = message.utility;
                params.dropped = String(message.dropped);
            }
            try {
                var answer = await post('/dhdr/viewletOutcome', params);
                if (answer.status === 'OUTCOME_RECORDED') {
                    showOutcome(answer, message);
                } else if (answer.status === 'INVALID' || answer.status === 'INTERNAL_ERROR') {
                    retryReport(answer.message, ending, message);
                } else {
                    finishedOnPage(answer);
                }
            } catch (failure) {
                retryReport(failureMessage(failure), ending, message);
            }
        }

        function retryReport(words, ending, message) {
            closePrompt();
            viewletModal.hide();
            step.reported = false;
            step.retry = function () {
                reportEnding(ending, message);
            };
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
                frame: null,
                loaded: false,
                loadTimer: null,
                settleTimer: null,
                connectionEndedShown: false,
                warned: false
            };
            viewletNotice.textContent = '';
            viewletModal.show();
            startTicking();
            loadAttempt();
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
            var recorded = viewlet.attempt < MAX_ATTEMPTS;
            if (recorded) {
                viewlet.attempt++;
            }
            viewlet.loaded = false;
            viewlet.blockedOrigin = '';
            var attemptNo = viewlet.attempt;
            loading.hidden = false;
            loadingText.textContent = text('consent.label.loading', [attemptNo, MAX_ATTEMPTS]);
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
            if (viewlet.attempt < MAX_ATTEMPTS) {
                loadAttempt();
                return;
            }
            // Three loads failed: the operation is cancelled and the close is sent (section 6.4).
            reportEnding('NOT_LOADED', null);
        }

        async function recordAttempt(attemptNo, status, blockedOrigin) {
            if (!step || !step.overrideRef || !step.viewlet) {
                return;
            }
            try {
                var answer = await post('/dhdr/viewletAttempt', {
                    overrideRef: step.overrideRef, attemptNo: String(attemptNo), status: status,
                    endpoint: step.viewlet.endpoint, blockedOrigin: blockedOrigin || null
                });
                if (answer.status !== 'ATTEMPT_RECORDED' && answer.status !== 'INVALID'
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
                viewletNotice.textContent = '';
                viewletNotice.appendChild(noticeElement({level: 'danger',
                    text: text('consent.msg.viewletBlocked', [blocked || event.blockedURI || ''])}));
                recordAttempt(viewlet.attempt, 'BLOCKED', blocked);
                return;
            }
            viewlet.blockedOrigin = blocked || 'blocked';
            viewletNotice.textContent = '';
            viewletNotice.appendChild(noticeElement({level: 'warning',
                text: text('consent.msg.viewletBlocked', [blocked || event.blockedURI || ''])}));
            loadFailed(viewlet.attempt, true, 'BLOCKED', blocked);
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
            if (!step || !step.open || !step.overrideRef || step.reported) {
                return;
            }
            var answer;
            try {
                answer = await post('/dhdr/consentSession', {overrideRef: step.overrideRef}, !asUser);
            } catch (failure) {
                if (failure instanceof ReplyFailure
                        && (failure.status === 200 || failure.status === 401 || failure.status === 403)) {
                    // A sign-in page or an error page: the CARLOS session has ended.
                    stopPolling();
                    viewletNotice.textContent = '';
                    viewletNotice.appendChild(noticeElement({level: 'danger', text: text('consent.msg.sessionEnded')}));
                }
                return; // a window that cannot reach CARLOS stays as it is until it can
            }
            if (!step || step.reported) {
                return;
            }
            if (answer.status === 'SESSION_SUPERSEDED') {
                // Closed at once; the one report lets the server send the close if it still can.
                viewletModal.hide();
                closePrompt();
                reportEnding('SUPERSEDED', null);
            } else if (answer.status === 'SESSION_CLOSED' || answer.status === 'NOT_FOUND'
                    || answer.status === 'FINISHED') {
                finishedOnPage(answer.status === 'SESSION_CLOSED'
                    ? {level: 'warning', message: text('consent.msg.FINISHED')} : answer);
            }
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
                    if (event.data === ORGANISATION_MESSAGE && step && step.open && !step.reported) {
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
            if (step && step.open && !step.reported && !step.viewlet) {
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
                if (step.retry) {
                    var retry = step.retry;
                    step.retry = null;
                    retry();
                } else {
                    sendContext(false);
                }
            } else if (action === 'TAKE_OVER') {
                sendContext(true);
            } else if (action === 'CONNECT') {
                // Leaving reports the open step as the window goes; the search runs on return.
                history.connect(step.period);
            } else if (action === 'CANCEL') {
                if (step.open && !step.reported) {
                    reportEnding('CONTEXT_ABANDONED', null);
                } else {
                    // The server has already closed the decision: leave what it said on the page,
                    // with what can still be done.
                    closePrompt();
                    var left = step.lastNotice || {level: 'info', text: ''};
                    left.actions = (left.actions || []).filter(function (kept) {
                        return kept === 'CONNECT' || kept === 'PICK_ORGANISATION';
                    }).concat(['SEARCH_AGAIN']);
                    showPageNotice(left);
                }
            } else if (action === 'SEARCH_AGAIN') {
                var period = step ? step.period : null;
                closePrompt();
                showPageNotice(null);
                step = null;
                history.search(period || history.currentPeriod());
            }
        }

        promptBox.addEventListener('click', onAction);
        pageNotices.addEventListener('click', onAction);
        doc.getElementById('dhdrViewletReload').addEventListener('click', function () {
            if (step && step.viewlet && !step.reported) {
                viewletNotice.textContent = '';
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
                sendWhileLeaving({overrideRef: step.overrideRef, ending: 'WINDOW_LEFT'});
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
