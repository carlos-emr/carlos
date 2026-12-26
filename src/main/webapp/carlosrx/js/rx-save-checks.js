/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
(function (root) {
    'use strict';

    // Only results that were outstanding at Save need a second look. A warning
    // already visible on the page does not generate a second prompt.
    function needsReview(check) {
        const state = check.dataset.checkStatus;
        return (state !== 'checked' && state !== 'off') ||
            check.dataset.hasWarnings === 'true' || check.dataset.hasUnchecked === 'true';
    }

    function create(form, notice, refreshInteractions) {
        let waiting = false;
        let timedOut = null;

        function message(state) {
            notice.dataset.state = state;
            notice.textContent = notice.dataset[state] || '';
            notice.hidden = !state;
        }

        // Never send a modified prescription automatically, even if the user
        // added a second card while the first one's check was running.
        function snapshot() {
            const fields = new URLSearchParams(new FormData(form));
            fields.delete('searchString');
            return fields.toString();
        }

        function visibleInteractions() {
            const markers = form.querySelectorAll('#interactingDrugErrorMsg, [data-rx-interaction]');
            return JSON.stringify(Array.from(markers, node => [node.textContent, node.title]));
        }

        const pending = () => Array.from(form.querySelectorAll('[data-check-status="pending"]'));

        return function afterChecks(proceed) {
            if (waiting) return;
            message('');
            if (timedOut) {
                const previous = timedOut;
                timedOut = null;
                previous.observer.disconnect();
                if (previous.draft === snapshot() &&
                    pending().every(check => previous.checks.includes(check))) return proceed();
            }

            // Another window may have changed the patient's medication list since
            // this card was staged. Reuse an in-flight check or refresh a settled one.
            const interaction = form.querySelector('#interactingDrugErrorMsg');
            let prior;
            if (interaction && interaction.dataset.checkStatus === 'checked') {
                prior = visibleInteractions();
                refreshInteractions();
                if (interaction.dataset.checkStatus !== 'pending' && needsReview(interaction)) {
                    return message('review');
                }
            }
            const checks = pending();
            if (!checks.length) return proceed();
            const draft = snapshot();

            waiting = true;
            message('waiting');
            const observer = new MutationObserver(() => finish(false));
            observer.observe(form, {subtree: true, attributes: true, attributeFilter: ['data-check-status']});
            const timer = setTimeout(() => finish(true), 4000);

            function finish(expired) {
                const remaining = pending();
                if (!expired && remaining.length) return;
                const changed = snapshot() !== draft || checks.some(check => !form.contains(check));
                if (expired && remaining.length && !changed) {
                    // Keep watching for a late warning but never auto-save after a timeout.
                    waiting = false;
                    timedOut = {draft, checks: remaining, observer};
                    return message('timeout');
                }
                observer.disconnect();
                clearTimeout(timer);
                const resume = waiting;
                waiting = false;
                timedOut = null;
                if (changed) return message('changed');
                const lateWarning = checks.some(check => needsReview(check) &&
                    (check !== interaction || prior === undefined || prior !== visibleInteractions()));
                if (lateWarning) return message('review');
                if (resume) {
                    message('');
                    proceed();
                }
            }
        };
    }

    if (typeof module !== 'undefined' && module.exports) module.exports = {create};
    else root.RxSaveChecks = {create};
}(typeof window === 'undefined' ? globalThis : window));
