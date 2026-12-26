/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
(function (root) {
    'use strict';

    // Only results that were outstanding at Save need a second look. A warning
    // already visible on the page does not generate a second prompt.
    function needsReview(check) {
        const state = check.dataset.checkStatus;
        return (state !== 'checked' && state !== 'off') ||
            check.dataset.hasWarnings === 'true' || check.dataset.hasUnchecked === 'true';
    }

    function create(form, notice) {
        let waiting = false;
        let timedOut = null;

        function message(state) {
            notice.dataset.state = state;
            notice.textContent = notice.dataset[state] || '';
            notice.hidden = !state;
        }

        // Never send a modified prescription automatically, even if the user
        // added a second card while the first one's check was running.
        const snapshot = () => new URLSearchParams(new FormData(form)).toString();
        const pending = () => Array.from(form.querySelectorAll('[data-check-status="pending"]'));

        return function afterChecks(proceed) {
            if (waiting) return;
            const checks = pending();
            const previous = timedOut;
            timedOut = null;
            message('');
            if (!checks.length) return proceed();
            const draft = snapshot();
            if (previous && previous.draft === draft &&
                checks.every(check => previous.checks.includes(check))) return proceed();

            waiting = true;
            message('waiting');
            const observer = new MutationObserver(() => finish(false));
            observer.observe(form, {subtree: true, attributes: true, attributeFilter: ['data-check-status']});
            const timer = setTimeout(() => finish(true), 4000);

            function finish(expired) {
                const remaining = pending();
                if (!expired && remaining.length) return;
                observer.disconnect();
                clearTimeout(timer);
                waiting = false;
                if (snapshot() !== draft || checks.some(check => !form.contains(check))) {
                    return message('changed');
                }
                if (remaining.length) {
                    timedOut = {draft, checks: remaining};
                    return message('timeout');
                }
                if (checks.some(needsReview)) return message('review');
                message('');
                proceed();
            }
        };
    }

    if (typeof module !== 'undefined' && module.exports) module.exports = {create};
    else root.RxSaveChecks = {create};
}(typeof window === 'undefined' ? globalThis : window));
