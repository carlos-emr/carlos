/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
(function (root) {
    'use strict';

    // A late response is usable for the immediate manual retry, not a future visit to the tab.
    const RETRY_WINDOW_MS = 60_000;

    // Only results that were outstanding at Save need a second look. A warning
    // already visible on the page does not generate a second prompt.
    function needsReview(check) {
        const state = check.dataset.checkStatus;
        return (state !== 'checked' && state !== 'off') ||
            check.dataset.hasWarnings === 'true' || check.dataset.hasUnchecked === 'true';
    }

    function create(form, notice, refreshInteractions, allergyChecks) {
        let stopWatching = null;
        let timedOut = null;
        let leftWindow = false;
        let revision = 0;
        const editing = new Set();
        // Another window can change this patient's allergies or medications.
        // Cancel this save even if the outstanding checks finish while away.
        // Read-only profiles omit the prescribing form.
        form?.ownerDocument?.defaultView?.addEventListener('blur', () => {
            leftWindow = true;
            if (!stopWatching && !timedOut) return;
            stopWatching?.();
            timedOut = null;
            message('review');
        });

        // A card stays visible until the server acknowledges its removal. A
        // pending Save must stop as soon as the edit starts, even if it fails
        // or the final rendered fields happen to match the old ones.
        function change(send, options) {
            const edit = ++revision;
            editing.add(edit);
            try {
                return send({...options, onComplete(transport) {
                    editing.delete(edit);
                    options.onComplete?.(transport);
                }});
            } catch (error) {
                editing.delete(edit);
                throw error;
            }
        }

        function message(state) {
            notice.dataset.state = state;
            notice.textContent = notice.dataset[state] || '';
            notice.hidden = !state;
        }

        // Never send a modified prescription automatically, even if the user
        // added a second card while the first one's check was running.
        function snapshot() {
            // FormData omits the unnamed dose and special-instruction editors.
            // Their values can still be posted separately by validation on Save.
            const fields = form.querySelectorAll('input:not(#searchString), textarea, select');
            const pharmacy = form.ownerDocument.getElementById('Calcs');
            return JSON.stringify([revision, pharmacy?.value, Array.from(fields, field =>
                [field.id, field.name, field.value, field.checked, field.disabled])]);
        }

        function visibleInteractions() {
            const markers = form.querySelectorAll('#interactingDrugErrorMsg, [data-rx-interaction]');
            return JSON.stringify(Array.from(markers, node => [node.textContent, node.title]));
        }

        const pending = () => Array.from(form.querySelectorAll('[data-check-status="pending"]'));

        function afterChecks(proceed) {
            if (stopWatching && !timedOut) return;
            if (editing.size) return message('changed');
            message('');
            if (timedOut) {
                const previous = timedOut;
                timedOut = null;
                stopWatching?.();
                if (Date.now() < previous.expires && previous.draft === snapshot() &&
                    pending().every(check => previous.checks.includes(check))) return proceed();
            }

            // Another window may have changed the patient's medications or allergies
            // since staging. Never reuse an in-flight check across a window change.
            const refreshPending = leftWindow;
            leftWindow = false;
            const interaction = form.querySelector('#interactingDrugErrorMsg');
            const prior = new Map();
            const result = check => check === interaction ? visibleInteractions() : check.textContent;
            // Even a warning-free answer may now be filtered or switched off.
            // Only a full, unrestricted interaction check has an empty notice.
            const newWarning = check => (needsReview(check) || (check === interaction && check.textContent)) &&
                (!prior.has(check) || prior.get(check) !== result(check));
            const status = interaction?.dataset.checkStatus;
            if (status && status !== 'idle' && (status !== 'pending' || refreshPending)) {
                prior.set(interaction, status === 'pending' ? null : result(interaction));
                refreshInteractions();
            }
            if (allergyChecks) {
                for (const table of form.querySelectorAll('[id^="alleg_tbl_"]')) {
                    const refresh = allergyChecks.get(table);
                    const outstanding = table.dataset.checkStatus === 'pending';
                    if (!refresh || (outstanding && !refreshPending)) continue;
                    prior.set(table, outstanding ? null : result(table));
                    refresh();
                }
            }
            // An immediate failure may have completed before the observer is attached.
            for (const check of prior.keys()) {
                if (check.dataset.checkStatus !== 'pending' && newWarning(check)) return message('review');
            }
            const checks = pending();
            if (!checks.length) return proceed();
            const draft = snapshot();

            message('waiting');
            const observer = new MutationObserver(() => finish(false));
            observer.observe(form, {subtree: true, attributes: true, attributeFilter: ['data-check-status']});
            const timer = setTimeout(() => finish(true), 4000);
            stopWatching = () => {
                observer.disconnect();
                clearTimeout(timer);
                stopWatching = null;
            };

            function finish(expired) {
                const remaining = pending();
                if (!expired && remaining.length) return;
                const changed = snapshot() !== draft || checks.some(check => !form.contains(check));
                if (expired && remaining.length && !changed) {
                    // Keep watching for a late warning but never auto-save after a timeout.
                    timedOut = {draft, checks: remaining, expires: Date.now() + RETRY_WINDOW_MS};
                    return message('timeout');
                }
                stopWatching();
                const late = Boolean(timedOut);
                timedOut = null;
                if (changed) return message('changed');
                if (late) {
                    // The timer already asked for a second click. Starting the same
                    // slow request again on that click would prevent saving forever.
                    timedOut = {draft, checks: [], expires: Date.now() + RETRY_WINDOW_MS};
                    return message('review');
                }
                if (checks.some(newWarning)) return message('review');
                message('');
                proceed();
            }
        }
        return {afterChecks, change};
    }

    if (typeof module !== 'undefined' && module.exports) module.exports = {create};
    else root.RxSaveChecks = {create};
}(typeof window === 'undefined' ? globalThis : window));
