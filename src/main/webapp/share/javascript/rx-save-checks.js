/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function (root) {
    'use strict';

    // Only results that were outstanding at Save need a second look. A warning
    // already visible on the page does not generate a second prompt.
    function needsReview(check) {
        const state = check.dataset.checkStatus;
        return (state !== 'checked' && state !== 'off') ||
            check.dataset.hasWarnings === 'true' || check.dataset.hasUnchecked === 'true';
    }

    function create(form, notice, refreshInteractions, refreshAllergy) {
        let waiting = false;
        const saveButtons = ['saveButton', 'saveOnlyButton']
            .map(id => form.ownerDocument.getElementById(id)).filter(Boolean);
        let attempt = 0;
        let timedOut = null;
        let retryDraft = null;
        let changeVersion = 0;
        let blurVersion = 0;
        let pendingChanges = 0;
        let cancelWait = null;

        // Another chart window may change the medication or allergy list.
        // Do not resume a pending submission when the prescriber returns.
        form.ownerDocument.defaultView?.addEventListener('blur', () => {
            // The legacy editor can still be clearing unstaged renewals after the
            // check observer has stopped. Its callback must revalidate the review.
            blurVersion++;
            if (!cancelWait && !timedOut) return;
            cancelWait?.();
            timedOut?.observer.disconnect();
            timedOut = retryDraft = null;
            message('review');
        });

        // A removal or profile edit can change interaction inputs before the
        // response updates the page. Invalidate an earlier save immediately.
        function beginChange() {
            changeVersion++;
            pendingChanges++;
            return () => { pendingChanges--; };
        }

        // Track requests that can change a staged card before the response
        // updates the form. A failed edit also invalidates the original Save.
        afterChecks.change = function (send, options) {
            const finish = beginChange();
            try {
                return send({failureTimeoutMs: 15000, ...options, onComplete(transport) {
                    finish();
                    options.onComplete?.(transport);
                }});
            } catch (error) {
                finish();
                throw error;
            }
        };
        afterChecks.beginRemoval = beginChange;
        afterChecks.profileChangeOptions = function () {
            const finish = beginChange();
            return {
                failureTimeoutMs: 15000,
                onComplete() {
                    finish();
                    refreshInteractions();
                }
            };
        };

        // A second click cannot switch between Save and Save & Print during a check.
        // Show the chosen action and make both controls unavailable until it settles.
        function setWaiting(value) {
            waiting = value;
            for (const button of saveButtons) button.disabled = value;
        }

        afterChecks.clearNotice = () => message('');
        function message(state) {
            // A reset can empty the pad before the last asynchronous callback arrives.
            const stage = form.ownerDocument.getElementById('rxText');
            if (stage && !stage.querySelector('input[name^="drugName_"]')) state = '';
            notice.dataset.state = state;
            notice.textContent = notice.dataset[state] || '';
            notice.hidden = !state;
        }

        // Never send a modified prescription automatically, even if the user
        // added a second card while the first one's check was running.
        function snapshot() {
            const fields = new URLSearchParams(new FormData(form));
            fields.delete('searchString');
            fields.delete('wildcard');
            // Dose, PRN and special instructions are saved separately on blur or change.
            // FormData omits these unnamed fields even while the prescriber is editing them.
            const inline = form.querySelectorAll('#rxText :is(input, textarea):not([name]):not([type="button"])');
            // The pharmacy selector is outside the form. Its hidden ID is only set at submission.
            const pharmacy = form.ownerDocument.getElementById('Calcs');
            return JSON.stringify([changeVersion, fields.toString(), Array.from(inline, field => [field.id, field.value, field.checked, field.disabled]),
                pharmacy?.value ?? '']);
        }

        function visibleInteractions() {
            const markers = form.querySelectorAll('#interactingDrugErrorMsg, [data-rx-interaction]');
            return JSON.stringify(Array.from(markers, node => [node.textContent, node.title]));
        }

        const pending = () => Array.from(form.querySelectorAll('[data-check-status="pending"]'));

        function results() {
            const nodes = form.querySelectorAll('[data-check-status]');
            return JSON.stringify([blurVersion, visibleInteractions(), Array.from(nodes, node => [
                node.dataset.checkStatus, node.dataset.interactionLevel,
                node.dataset.hasWarnings, node.dataset.hasUnchecked, node.textContent
            ])]);
        }

        function afterChecks(proceed, confirmSelection) {
            if (pendingChanges) return message('changed');
            if (waiting) return;
            const request = ++attempt;

            // Clearing unstaged ReRx selections is asynchronous. Revalidate the reviewed
            // draft and displayed checks at the last callback before reading the form.
            function submit() {
                if (!confirmSelection) return proceed();
                const reviewed = snapshot();
                const warnings = results();
                confirmSelection(() => {
                    if (attempt !== request) return;
                    if (snapshot() !== reviewed) return message('changed');
                    if (pending().length || results() !== warnings) return message('review');
                    proceed();
                });
            }

            message('');
            const prior = new Map();
            if (timedOut) {
                const previous = timedOut;
                timedOut = null;
                previous.observer.disconnect();
                // A retry still waits for pending checks and pauses for any late warning.
                if (previous.hasNewWarning()) return message('review');
                // Pending notices have replaced the text reviewed before the timeout.
                // Reuse that baseline only while the same draft waits on the same nodes.
                if (retryDraft === snapshot()) {
                    for (const check of pending()) {
                        if (previous.prior.has(check)) prior.set(check, previous.prior.get(check));
                    }
                }
            }

            // Another window may have changed the patient's allergies or medication list.
            // Supersede staging probes, which may already have read the old chart.
            const interaction = form.querySelector('#interactingDrugErrorMsg');
            const priorLevel = Number(interaction?.dataset.interactionLevel ?? 1);
            function displayed(check) {
                return check === interaction ? visibleInteractions() : check.textContent;
            }
            for (const table of form.querySelectorAll('[data-rx-allergy]')) {
                if (prior.has(table)) continue;
                prior.set(table, table.dataset.checkStatus === 'pending' ? null : displayed(table));
                refreshAllergy(table.dataset.rxAllergy, table.dataset.atc, table.dataset.din);
            }
            // A previous outage, code limit or disabled setting may no longer apply.
            if (interaction && interaction.dataset.checkStatus !== 'idle' && !prior.has(interaction)) {
                prior.set(interaction, interaction.dataset.checkStatus === 'pending' ? null : displayed(interaction));
                refreshInteractions();
            }
            // A synchronous request failure can render a result without a pending phase.
            if (Array.from(prior.keys()).some(newWarning)) return message('review');
            const checks = pending();
            if (!checks.length) {
                retryDraft = null;
                return submit();
            }
            const draft = snapshot();

            const selected = form.ownerDocument.activeElement;
            message('waiting');
            if (saveButtons.includes(selected)) notice.textContent = selected.value + ' — ' + notice.textContent;
            setWaiting(true);
            const observer = new MutationObserver(records => {
                // Include checks started after Save, even if a pending/settled pair
                // was delivered together in a single observer batch.
                for (const {target, oldValue} of records) {
                    if (!checks.includes(target) && (oldValue === 'pending' || target.dataset.checkStatus === 'pending')) {
                        checks.push(target);
                    }
                }
                finish(false);
            });
            observer.observe(form, {subtree: true, attributeOldValue: true, attributeFilter: ['data-check-status']});
            // A retry of the same draft allows the 15-second transport limits to settle.
            // Otherwise a consistently slow service would time out on every attempt.
            const timer = setTimeout(() => finish(true), retryDraft === draft ? 16000 : 4000);
            retryDraft = null;
            cancelWait = () => {
                observer.disconnect();
                clearTimeout(timer);
                cancelWait = null;
                setWaiting(false);
            };

            function newWarning(check) {
                if (check.dataset.checkStatus === 'pending') return false;
                // Raising the threshold can remove the very warning the prescriber was reviewing.
                if (check === interaction && Number(check.dataset.interactionLevel) > priorLevel) return true;
                return needsReview(check) &&
                    (!prior.has(check) || prior.get(check) !== displayed(check));
            }

            function hasNewWarning() {
                return checks.some(newWarning);
            }

            function finish(expired) {
                const remaining = pending();
                if (!expired && remaining.length) return;
                const changed = snapshot() !== draft || checks.some(check => !form.contains(check));
                if (expired && remaining.length && !changed) {
                    // Keep watching for a late warning but never auto-save after a timeout.
                    cancelWait = null;
                    setWaiting(false);
                    timedOut = {observer, hasNewWarning, prior};
                    retryDraft = draft;
                    return message('timeout');
                }
                const resume = waiting;
                if (resume) cancelWait();
                else observer.disconnect();
                if (changed) {
                    timedOut = null;
                    return message('changed');
                }
                // Retain a late result until the next click pauses for review.
                if (hasNewWarning()) return message('review');
                timedOut = null;
                if (resume) {
                    message('');
                    submit();
                }
            }
        }
        return afterChecks;
    }

    if (typeof module !== 'undefined' && module.exports) module.exports = {create};
    else root.RxSaveChecks = {create};
}(typeof window === 'undefined' ? globalThis : window));
