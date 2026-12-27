/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later. */
/*
 * Drug-drug interaction markers on the Rx page's staged prescription cards (issue #4506).
 *
 * Each staged card (fieldset set_<randomId>, rendered by prescribe.jsp) carries five hidden
 * markers, major_/moderate_/minor_/unknown_/unchecked_<randomId>, each marked data-rx-interaction.
 * The server (GET rx/interactionWarnings?demographicNo=N) checks every staged drug against the
 * other staged drugs and the patient's current medications and answers
 *   {status: 'checked'|'off'|'too_many_codes'|'unavailable', level, levelSource, warnings: [{randomId,
 *    severity, partner, summary, evidence, comment}], unchecked: [randomId], uncheckedCurrent: [name], maxCodes?: number}
 * A checked response marks cards without an ATC code as unchecked. When the entire list
 * exceeds the catalogue limit, the page clears old warnings and calls for a manual review.
 * An outage or malformed response displays "check unavailable" in #interactingDrugErrorMsg.
 *
 * The message element also carries data-check-status: "pending" from the moment a card change
 * is seen until its answer is drawn, then the status displayed by the renderer.
 *
 * DrugRef's drug names and comments are data: they are written with textContent and title only.
 */
(function (root) {
    'use strict';

    var SEVERITIES = ['major', 'moderate', 'minor', 'unknown'];
    var LABELS = {
        major: 'Major interaction',
        moderate: 'Moderate interaction',
        minor: 'Minor interaction',
        unknown: 'Interaction of unknown significance'
    };
    var UNAVAILABLE = 'Drug interaction check unavailable. '
        + 'Review the patient’s medications for interactions before prescribing.';
    var NOT_CHECKED = 'Interactions not checked';
    var NOT_CHECKED_DETAIL = 'This drug has no ATC code, so DrugRef cannot check it for interactions. '
        + 'Review its interactions before prescribing.';
    var CARD = /^set_/;

    function isText(value) {
        return typeof value === 'string';
    }

    function isWarning(item) {
        return !!item && isText(item.randomId) && SEVERITIES.indexOf(item.severity) >= 0
            && isText(item.partner) && isText(item.summary) && isText(item.evidence) && isText(item.comment);
    }

    function isTextList(values) {
        return Array.isArray(values) && values.every(isText);
    }

    function isAnswer(result) {
        if (result && (result.status === 'too_many_codes' || result.status === 'unavailable')) return true;
        return !!result && (result.status === 'checked' || result.status === 'off')
            && Array.isArray(result.warnings) && result.warnings.every(isWarning)
            && (result.unchecked === undefined || isTextList(result.unchecked))
            && (result.uncheckedCurrent === undefined || isTextList(result.uncheckedCurrent));
    }

    function clear(marker) {
        marker.style.display = 'none';
        marker.textContent = '';
        marker.title = '';
    }

    function setStatus(document, status, hasWarnings, hasUnchecked, level = 1) {
        var message = document.getElementById('interactingDrugErrorMsg');
        if (!message) return;
        // Keep the last displayed threshold during a refresh, including a timeout retry.
        // Default (0) and Low (1) both show all grades. Off (4) suppresses every grade.
        if (status !== 'pending') {
            message.setAttribute('data-interaction-level', String(status === 'off' ? 4 : Math.max(1, level)));
        }
        message.setAttribute('data-has-warnings', String(!!hasWarnings));
        message.setAttribute('data-has-unchecked', String(!!hasUnchecked));
        message.setAttribute('data-check-status', status);
    }

    function showMessage(message, text) {
        message.textContent = text;
        message.style.display = text ? 'block' : 'none';
    }

    function notice(result, labels) {
        if (result.status === 'unavailable') return UNAVAILABLE;
        if (result.status === 'too_many_codes') {
            var limit = Number.isSafeInteger(result.maxCodes) && result.maxCodes > 0
                ? ' of ' + result.maxCodes + ' distinct ATC codes' : '';
            return 'The medication list exceeds the DrugRef limit' + limit
                + '. Perform a manual interaction review of all medications before prescribing.';
        }
        var level = result.status === 'off' ? labels.off
            : result.level === 3 ? labels.high : result.level === 2 ? labels.medium : '';
        var source = ['patient', 'prescriber', 'clinic'].includes(result.levelSource) ? labels[result.levelSource] : '';
        return level ? level + (source ? ' (' + source + ')' : '') + '.' : '';
    }

    function unique(values) {
        return values.filter(function (value, index) { return values.indexOf(value) === index; });
    }

    /**
     * Shows one interaction-check answer on the page.
     *
     * @param document the Rx page's document
     * @param result   the parsed JSON answer, or null when the request failed
     */
    function render(document, result) {
        var markers = document.querySelectorAll('[data-rx-interaction]');
        Array.prototype.forEach.call(markers, clear);
        var message = document.getElementById('interactingDrugErrorMsg');
        if (!markers.length) {
            if (message) showMessage(message, '');
            setStatus(document, 'idle');
            return;
        }
        if (!isAnswer(result)) result = {status: 'unavailable'};
        var hasUnchecked = result.status !== 'off' && isTextList(result.uncheckedCurrent) && result.uncheckedCurrent.length > 0;
        if (message) {
            var text = notice(result, message.dataset);
            if (hasUnchecked) {
                var names = result.uncheckedCurrent.map(function (name) { return name.trim() || message.dataset.unnamed; });
                text += (text ? ' ' : '') + message.dataset.uncheckedCurrent + ' — ' + unique(names).join(', ');
            }
            showMessage(message, text);
        }
        if (result.status !== 'checked') {
            setStatus(document, result.status, false, hasUnchecked);
            return;
        }

        var hasWarnings = false;
        (result.unchecked || []).forEach(function (randomId) {
            var marker = document.getElementById('unchecked_' + randomId);
            if (!marker) return;
            marker.textContent = NOT_CHECKED;
            marker.title = NOT_CHECKED_DETAIL;
            marker.style.display = 'inline';
            hasUnchecked = true;
        });

        var groups = {};
        var order = [];
        result.warnings.forEach(function (warning) {
            var id = warning.severity + '_' + warning.randomId;
            if (!groups[id]) {
                groups[id] = [];
                order.push(id);
            }
            groups[id].push(warning);
        });
        order.forEach(function (id) {
            var marker = document.getElementById(id);
            if (!marker) return; // The card was removed while the check was running.
            var warnings = groups[id];
            marker.textContent = LABELS[warnings[0].severity] + ': '
                + unique(warnings.map(function (warning) { return warning.partner; })).join(', ');
            marker.title = warnings.map(function (warning) {
                return warning.summary + ' (evidence: ' + warning.evidence + ')'
                    + (warning.comment ? '\n' + warning.comment : '');
            }).join('\n\n');
            marker.style.display = 'inline';
            hasWarnings = true;
        });
        setStatus(document, 'checked', hasWarnings, hasUnchecked, result.level);
    }

    /**
     * A checker for one patient's Rx page. Only the answer to the newest request is shown, and a
     * card change seen after a request was sent discards that request's answer: it describes a
     * set of cards the page no longer has.
     *
     * @param options {document, url, fetch, setTimeout, clearTimeout, delay}: url already names
     *                the page's patient; delay (ms) batches the bursts of card changes one action
     *                makes (a multi-drug re-prescribe inserts several cards).
     * @return {refresh, schedule}
     */
    function create(options) {
        var latest = 0;
        var timer = null;
        var later = options.setTimeout || setTimeout;
        var cancel = options.clearTimeout || clearTimeout;

        // A new card change supersedes both the debounce and any slow-check notice.
        function begin() {
            latest++;
            if (timer !== null) cancel(timer);
            if (!options.document.querySelectorAll('[data-rx-interaction]').length) {
                render(options.document, null);
                return false;
            }
            setStatus(options.document, 'pending');
            return true;
        }

        function refresh() {
            if (!begin()) return;
            var request = latest;
            timer = later(function () {
                var message = options.document.getElementById('interactingDrugErrorMsg');
                if (request === latest && message) showMessage(message, message.dataset.pending);
            }, 1000);
            var deadline;
            function show(result) {
                clearTimeout(deadline);
                if (request !== latest) return;
                cancel(timer);
                timer = null;
                render(options.document, result);
            }
            try {
                // Keep the deadline through response.json(), including browsers without AbortSignal.timeout.
                var controller = new AbortController();
                deadline = setTimeout(function () { controller.abort(); }, 15000);
                options.fetch(options.url, {
                    credentials: 'same-origin',
                    cache: 'no-store',
                    signal: controller.signal,
                    headers: {Accept: 'application/json'}
                }).then(function (response) {
                    // An expired session follows a redirect to the login page: not JSON, so unavailable.
                    return response.ok ? response.json() : null;
                }).then(show, function () { show(null); });
            } catch (error) {
                show(null);
            }
        }

        function schedule() {
            if (!begin()) return;
            timer = later(function () {
                timer = null;
                refresh();
            }, options.delay === undefined ? 100 : options.delay);
        }

        return {refresh: refresh, schedule: schedule};
    }

    function touchesCard(node) {
        if (!node || node.nodeType !== 1) return false;
        if (CARD.test(node.id || '')) return true;
        return typeof node.querySelector === 'function' && node.querySelector('[id^="set_"]') !== null;
    }

    /**
     * Calls onChange whenever a staged card is added to or removed from the staging area, however
     * that happens (search, favourite, re-prescribe, the X button, clearing the stash, a reload).
     * Changes inside a card, including the markers render() writes, are ignored.
     *
     * @param container the staging area (#rxText)
     * @param onChange  called once per batch of mutations that adds or removes a card
     * @param Observer  MutationObserver (injected for tests)
     * @return the observer, or null when it cannot watch
     */
    function watch(container, onChange, Observer) {
        if (!container || typeof Observer !== 'function') return null;
        var observer = new Observer(function (records) {
            var changed = records.some(function (record) {
                return Array.prototype.some.call(record.addedNodes, touchesCard)
                    || Array.prototype.some.call(record.removedNodes, touchesCard);
            });
            if (changed) onChange();
        });
        observer.observe(container, {childList: true, subtree: true});
        return observer;
    }

    var api = {render: render, create: create, watch: watch, UNAVAILABLE: UNAVAILABLE, NOT_CHECKED: NOT_CHECKED};
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
    else root.RxInteractionWarnings = api;
}(typeof window === 'undefined' ? globalThis : window));
