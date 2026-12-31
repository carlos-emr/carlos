/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * The calculation handlers and their helpers come from SearchDrug3.jsp.
 * These include dose formatting, input and focus handling, requestRxCalculation,
 * applyRxCalculation, validation, conflict detection, status display and retry.
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */
/*
 * Prescribing card calculation, sequence-acknowledgement, retry and status-rendering
 * state machine for the classic and CarlosRx medication editors (#7327).
 *
 * Linked from both search pages with a SHA-384 integrity digest (never from prescribe.jsp,
 * because carlos-ajax.js only evaluates inline scripts inside dynamically inserted cards).
 * All DOM updates use textContent / value / attribute APIs (never innerHTML).
 */
var RxSigCard = (function () {
    'use strict';

    function formatPlainDose(value) {
        if (typeof value === 'number') {
            if (!Number.isFinite(value)) return '';
        } else {
            return value == null ? '' : String(value);
        }
        const text = String(value);
        const match = /^(-?)(\d+)(?:\.(\d+))?[eE]([+-]?\d+)$/.exec(text);
        if (!match) return text;
        const sign = match[1];
        const digits = match[2] + (match[3] || '');
        const pos = match[2].length + Number(match[4]);
        if (pos <= 0) return sign + '0.' + '0'.repeat(-pos) + digits;
        if (pos >= digits.length) return sign + digits + '0'.repeat(pos - digits.length);
        return sign + digits.slice(0, pos) + '.' + digits.slice(pos);
    }

    function isStaleRxCalculationConflict(transport) {
        if (!transport || Number(transport.status) !== 409) return false;
        if (transport.responseJSON && transport.responseJSON.error === 'STALE_RX_STASH') return true;
        try {
            return JSON.parse(transport.responseText || '{}').error === 'STALE_RX_STASH';
        } catch (error) {
            return false;
        }
    }

    function validRxCalculation(result, sequence) {
        return Boolean(result && result.calculationSequence === sequence
            && ['takeMin', 'takeMax'].every(key => result[key] === null || Number.isFinite(result[key]))
            && typeof result.prn === 'boolean' && typeof result.calQuantity === 'string'
            && Array.isArray(result.policyViolations)
            && result.policyViolations.every(message => typeof message === 'string')
            && ['method', 'route', 'frequency', 'duration', 'durationUnit', 'unitName', 'priceQuantity']
                .every(key => result[key] === null || typeof result[key] === 'string'));
    }

    /**
     * Creates an isolated card-calculation controller bound to the provided window/DOM environment.
     * Each browser window (or Node test fixture) owns its own calculation window token.
     */
    function create(env, actionPath = 'rx') {
        if (actionPath !== 'rx' && actionPath !== 'carlosrx') throw new Error('Invalid prescribing workspace');
        const host = env || (typeof window !== 'undefined' ? window : globalThis);
        const doc = () => host.document;

        // Quantity blur displays a calculation status above the buttons. Keep the pressed
        // button under the pointer until a real click (including touch) has completed.
        function keepQuantityFocusedUntilSaveClick(event) {
            if (event.isPrimary && event.button === 0
                    && doc().activeElement?.matches('#drugForm input[id^="quantity_"]')) {
                event.preventDefault();
            }
        }

        function commitRxQuantityOnBlur(element, nextFocus) {
            // A calculation ends the unchanged-renewal exemption. Tabbing through the field is not an edit.
            const card = doc().getElementById('set_' + element.id.split('_')[1]);
            if (card?.dataset?.unchangedRenewal === 'true' && !card._rxQuantityTyped
                    && element.value === element.defaultValue && !card._rxSequence) return;
            updateQty(element, nextFocus);
        }

        function updateQty(element, nextFocus) {
            // The button's click focuses it and commits the edit before the existing save
            // validation runs. A refused calculation still blocks both saving and printing.
            const movingToSave = nextFocus?.id === 'saveButton' || nextFocus?.id === 'saveOnlyButton';
            return requestRxCalculation(element, 'updateQty', false, movingToSave);
        }

        function parseIntr(element, deferPrice) {
            return requestRxCalculation(element, 'parseInstructions', deferPrice);
        }

        function markRxDoseInput(field) {
            field._rxUnsentDose = field.value !== (field.dataset.storedDose || '');
            if (host.RxInputValidation && typeof host.RxInputValidation.showDoseNotation === 'function') {
                host.RxInputValidation.showDoseNotation(field, 'rxDoseNotation_' + field.id.split('_')[1]);
            }
        }

        // A typed quantity is the prescriber's own, so directions that cannot be counted leave it in place.
        function markRxQuantityInput(field) {
            const rand = field.id.split('_')[1];
            const card = doc().getElementById('set_' + rand);
            if (card) {
                card._rxQuantityTyped = true;
                // A queued rename can start after this input but before blur, even if the number was retyped.
                card._rxUnsentQuantity = true;
            }
            if (typeof host.clearDrugPrice === 'function') {
                host.clearDrugPrice('cost_' + rand);
            }
        }

        function markRxTextInput(field) {
            const rand = field.id.split('_')[1];
            const card = doc().getElementById('set_' + rand);
            if (!card) return;
            card._rxTypingProperties ??= new Set();
            card._rxTypingProperties.add(field.id);
            if (card._rxCalculationPending) card._rxNeedsReconciliation = true;
            showRxCalculationState(card, rand);
        }

        function requestRxCalculation(element, action, deferPrice, finishBeforeSave = false) {
            if (!element) return false;
            const rand = element.id.split('_')[1];
            const card = doc().getElementById('set_' + rand);
            if (!card || card._rxCalculationConflict) return false;

            const instructions = action === 'parseInstructions';
            const revision = doc().getElementById('draftRevision_' + rand);
            const ackElement = doc().getElementById('calculationAck_' + rand);
            const acknowledged = card._rxObservedSequence
                ?? Number(ackElement ? ackElement.value : 0);
            // Windows can share a draft, but only this page may supersede its unacknowledged calculations.
            requestRxCalculation.windowId ??= Array.from(host.crypto.getRandomValues(new Uint8Array(16)),
                value => value.toString(16).padStart(2, '0')).join('');
            const sequence = (card._rxSequence ?? Number(card.dataset?.calculationSequence || 0)) + 1;
            const submittedValue = element.value;
            const quantityAtSubmit = card.querySelector?.('#quantity_' + rand)?.value;
            const calculation = {};
            const propertyVersions = Object.assign({}, card._rxPropertyVersions);
            card._rxSequence = sequence;
            card._rxCalculation = calculation;
            card._rxCalculationPending = true;
            card._rxCalculationConflict = false;
            card._rxCalculationErrors ??= {};
            if (!instructions && card._rxQuantityTyped) {
                card._rxUnsentQuantity = false;
                card._rxPendingQuantityUpdate = { sequence, value: submittedValue };
            }
            const pendingQty = instructions ? card._rxPendingQuantityUpdate : null;
            const carryingPendingQuantity = Boolean(pendingQty && typeof pendingQty.value === 'string');
            showRxCalculationState(card, rand);
            let failed = false;
            const current = () => doc().getElementById('set_' + rand) === card && card._rxCalculation === calculation;
            const fail = transport => {
                failed = true;
                if (!current()) return;
                card._rxCalculationPending = false;
                if (isStaleRxCalculationConflict(transport)) {
                    card._rxCalculationConflict = true;
                    card._rxNeedsReconciliation = false;
                    card._rxPendingPropertyEdits = {};
                    card._rxFailedPropertyEdits = {};
                    delete card._rxPendingQuantityUpdate;
                    delete card._rxCalculationErrors[action];
                } else {
                    card._rxCalculationErrors[action] = element;
                    if (!instructions && element.value === submittedValue) {
                        const panel = typeof host.clearDrugPrice === 'function'
                            ? host.clearDrugPrice('cost_' + rand) : null;
                        if (panel && typeof host.showRxLookupError === 'function') {
                            host.showRxLookupError(panel, host.jsMsg.quantityUpdateFailed, transport?.status);
                        }
                    }
                }
                showRxCalculationState(card, rand);
            };
            const data = 'parameterValue=updateDrug&randomId=' + rand + '&action=' + action
                + '&' + (instructions ? 'instruction' : 'quantity') + '=' + encodeURIComponent(submittedValue)
                + (carryingPendingQuantity ? '&pendingQuantity=' + encodeURIComponent(pendingQty.value) : '')
                + '&draftRevision=' + encodeURIComponent(revision ? revision.value : '') + '&calculationSequence=' + sequence
                + '&calculationAck=' + acknowledged + '&calculationWindow=' + requestRxCalculation.windowId
                + '&quantityTyped=' + Boolean(card._rxQuantityTyped);

            // parseInstructions and finishBeforeSave stay synchronous by contract so staged session state
            // settles before Save/Print or calculateRxData's subsequent updateQty reads it.
            host.CarlosAjax.request(host.ctx + '/' + actionPath + (instructions ? '/UpdateScript' : '/WriteScript'), {
                method: 'POST', parameters: data, synchronous: instructions || finishBeforeSave,
                failureTimeoutMs: 15000,
                requestHeaders: {Accept: 'application/json'},
                onFailure: fail,
                onSuccess(transport) {
                    if (!current()) return;
                    let result;
                    try { result = JSON.parse(transport.responseText); } catch (error) { fail(); return; }
                    if (!validRxCalculation(result, sequence)) {
                        fail();
                        return;
                    }
                    card._rxCalculationPending = false;
                    card._rxCalculationConflict = false;
                    card._rxObservedSequence = sequence;
                    delete card._rxCalculationErrors[action];
                    // A successful full directions edit supersedes a refused LU annotation.
                    if (instructions && card._rxFailedPropertyEdits?.instructions) {
                        delete card._rxFailedPropertyEdits.instructions;
                        element.removeAttribute('aria-invalid');
                        delete element._rxInvalidMessage;
                    }
                    const quantityUnchangedDuringSubmit = quantityAtSubmit === undefined
                        || doc().getElementById('quantity_' + rand)?.value === quantityAtSubmit;
                    const appliedPendingQuantity = carryingPendingQuantity && quantityUnchangedDuringSubmit;
                    if (card._rxPendingQuantityUpdate && sequence >= card._rxPendingQuantityUpdate.sequence) {
                        delete card._rxPendingQuantityUpdate;
                    }
                    if (appliedPendingQuantity && card._rxCalculationErrors) {
                        delete card._rxCalculationErrors.updateQty;
                    }
                    const acknowledgement = doc().getElementById('calculationAck_' + rand);
                    if (acknowledgement) acknowledgement.value = String(sequence);
                    applyRxCalculation(card, rand, result, {propertyVersions, quantityAtSubmit, instructions,
                        appliedPendingQuantity,
                        refreshPrice: !deferPrice && (instructions || element.value === submittedValue)});
                    // A normal-to-custom rename replaces the card. Apply its other queued edits first.
                    const pendingEntries = Object.entries(card._rxPendingPropertyEdits || {}).sort(([a], [b]) =>
                        Number(a.startsWith('drugName_')) - Number(b.startsWith('drugName_')));
                    if (pendingEntries.length > 0) {
                        const hadCalculationPending = pendingEntries.some(([id]) =>
                            /^(method|route|frequency|minimum|maximum|duration|durationUnit|prnVal)_/.test(id));
                        card._rxDrainingPropertyEdits = true;
                        card._rxBatchAcceptedCalculationEdit = false;
                        try {
                            for (const [pendingId, resume] of pendingEntries) {
                                if (card._rxCalculationConflict) break;
                                if (!card._rxPendingPropertyEdits
                                        || card._rxPendingPropertyEdits[pendingId] !== resume) continue;
                                delete card._rxPendingPropertyEdits[pendingId];
                                // Converting a catalogue product replaces the whole card. An edit made while
                                // waiting for the quantity reply only reaches the draft on change or blur.
                                const product = pendingId.startsWith('drugName_') && doc().getElementById('drugName_' + rand);
                                const focused = doc().activeElement;
                                if (product && !product.hasAttribute('data-custom-note') && focused?.matches('input, textarea')
                                        && card.contains(focused)) {
                                    focused.addEventListener('blur', () => {
                                        // The name itself may have been edited again, converted or cancelled.
                                        if (product.isConnected && !product.disabled && product.value !== product.defaultValue) resume();
                                    }, {once: true});
                                    continue;
                                }
                                resume();
                            }
                        } finally {
                            card._rxDrainingPropertyEdits = false;
                            card._rxBatchAcceptedCalculationEdit = false;
                        }
                        if (hadCalculationPending && card._rxNeedsReconciliation
                                && !card._rxCalculationConflict && !card._rxCalculationPending) {
                            const qtyEl = doc().getElementById('quantity_' + rand);
                            card._rxNeedsReconciliation = false;
                            const reconcileQty = typeof host.updateQty === 'function' ? host.updateQty : updateQty;
                            if (typeof reconcileQty === 'function' && qtyEl) {
                                reconcileQty(qtyEl);
                            } else {
                                if (acknowledgement && Number.isInteger(card._rxObservedSequence)) {
                                    acknowledgement.value = String(card._rxObservedSequence);
                                }
                                showRxCalculationState(card, rand);
                            }
                        } else if (!card._rxCalculationConflict && !card._rxCalculationPending
                                && !card._rxNeedsReconciliation
                                && acknowledgement && Number.isInteger(card._rxObservedSequence)) {
                            acknowledgement.value = String(card._rxObservedSequence);
                        }
                    }
                }
            });
            return !failed;
        }

        // A product rename, like an instruction edit, can change every derived field at once.
        function applyRxCalculation(card, rand, result,
                {propertyVersions, quantityAtSubmit, instructions, refreshPrice, rename = false,
                    appliedPendingQuantity = false}) {
            card._rxPolicy = result.policyViolations;
            card._rxQuantityNotice = result.quantityNotice || '';
            const field = name => doc().getElementById(name + '_' + rand);
            const hasPendingEdit = name => Boolean(card._rxPendingPropertyEdits
                && (Object.prototype.hasOwnProperty.call(card._rxPendingPropertyEdits, name + '_' + rand)
                    || Object.prototype.hasOwnProperty.call(card._rxPendingPropertyEdits, name)));
            const hasFailedEdit = name => Boolean((!instructions || rename) && card._rxFailedPropertyEdits
                && Object.prototype.hasOwnProperty.call(card._rxFailedPropertyEdits, name));
            const isSuperseded = name => field(name)?._rxUnsentDose
                || card._rxTypingProperties?.has(name + '_' + rand) || hasPendingEdit(name)
                || hasFailedEdit(name)
                || (card._rxPropertyVersions?.[name] || 0) !== (propertyVersions[name] || 0);
            const updateQuantity = !instructions || (!card._rxUnsentQuantity && !(rename && card._rxCalculationErrors?.updateQty)
                && (result.clearCalculatedQuantity === true || !['', '0'].includes(result.calQuantity))
                && (quantityAtSubmit === undefined || field('quantity')?.value === quantityAtSubmit)
                && !isSuperseded('quantity'));
            for (const [property, name] of Object.entries({
                method: 'method', route: 'route', frequency: 'frequency', takeMin: 'minimum', takeMax: 'maximum',
                duration: 'duration', durationUnit: 'durationUnit'
            })) {
                if (isSuperseded(name)) continue;
                if (instructions && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits[name];
                const value = result[property];
                const formatted = property === 'takeMin' || property === 'takeMax' ? formatPlainDose(value) : value;
                const el = field(name);
                if (!el) continue;
                const display = formatted == null || String(formatted).toLowerCase() === 'null' ? '' : formatted;
                el.value = display;
                if (name === 'minimum' || name === 'maximum') {
                    el.dataset ??= {};
                    el.dataset.storedDose = display;
                }
                if (typeof el.removeAttribute === 'function') el.removeAttribute('aria-invalid');
                delete el._rxInvalidMessage;
            }
            if (updateQuantity) {
                for (const [property, name] of Object.entries({calQuantity: 'quantityStr', unitName: 'unitName'})) {
                    const value = result[property];
                    const el = field(name);
                    if (el) el.textContent = value == null || String(value).toLowerCase() === 'null' ? '' : value;
                }
            }
            if (!isSuperseded('minimum')) {
                const minEl = field('minimum');
                if (minEl && host.RxInputValidation && typeof host.RxInputValidation.showDoseNotation === 'function') {
                    host.RxInputValidation.showDoseNotation(minEl, 'rxDoseNotation_' + rand);
                }
            }
            if (!isSuperseded('maximum')) {
                const maxEl = field('maximum');
                if (maxEl && host.RxInputValidation && typeof host.RxInputValidation.showDoseNotation === 'function') {
                    host.RxInputValidation.showDoseNotation(maxEl, 'rxDoseNotation_' + rand);
                }
            }
            if (!isSuperseded('prnVal')) {
                if (instructions && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits['prnVal'];
                const prnEl = field('prn');
                if (prnEl) {
                    prnEl.textContent = result.prn ? 'prn' : '';
                    if (prnEl.style) prnEl.style.textDecoration = 'none';
                }
                const prnValEl = field('prnVal');
                if (prnValEl) {
                    prnValEl.value = result.prn;
                    if (typeof prnValEl.removeAttribute === 'function') prnValEl.removeAttribute('aria-invalid');
                    delete prnValEl._rxInvalidMessage;
                }
            }
            if (instructions && updateQuantity) {
                if (card._rxCalculationErrors) delete card._rxCalculationErrors.updateQty;
                card._rxQuantityTyped = false;
                const qtyEl = field('quantity');
                const unitNameEl = field('unitName');
                if (qtyEl) {
                    const previousQty = qtyEl.value;
                    const nextQty = [result.calQuantity, unitNameEl ? unitNameEl.textContent : ''].filter(Boolean).join(' ');
                    qtyEl.value = nextQty;
                    if (result.clearCalculatedQuantity && previousQty && previousQty.trim() && !nextQty) {
                        card._rxClearedQuantityAt = Date.now();
                    } else {
                        delete card._rxClearedQuantityAt;
                    }
                }
            }
            showRxCalculationState(card, rand);
            if (refreshPrice && !card._rxUnsentQuantity && (!instructions || updateQuantity || rename || appliedPendingQuantity)
                    && typeof host.refreshDrugPrice === 'function') {
                host.refreshDrugPrice(rand, result.priceQuantity);
            }
        }

        // Only mark a literal excerpt still present in the current directions. Keep
        // abbreviated, stale and unrecognized translations as plain text.
        function highlightDirections(status, rand) {
            const message = status.textContent;
            const start = message.indexOf('“');
            const first = start < 0 ? message.indexOf('« ') : start;
            if (first < 0) return;
            const from = first + (start < 0 ? 2 : 1);
            const to = message.lastIndexOf(start < 0 ? ' »' : '”');
            if (to <= from) return;
            const excerpt = message.slice(from, to);
            if (!doc().getElementById('instructions_' + rand)?.value.includes(excerpt)) return;
            const mark = doc().createElement('mark');
            mark.textContent = excerpt;
            status.replaceChildren(message.slice(0, from), mark, message.slice(to));
        }

        function showRxCalculationState(card, rand) {
            if (!card) return;
            const errors = Object.keys(card._rxCalculationErrors || {});
            const conflict = Boolean(card._rxCalculationConflict);
            const pending = Boolean(card._rxCalculationPending || card._rxNeedsReconciliation
                || card._rxTypingProperties?.size);
            const blocked = pending || conflict || errors.length > 0 || card._rxPolicy?.length;
            if (blocked) card.setAttribute('data-calculation-blocked', 'true');
            else card.removeAttribute('data-calculation-blocked');
            const status = doc().getElementById('rxCalculationStatus_' + rand);
            if (status) {
                // The quantity notice only informs: it must not join _rxPolicy, which blocks saving.
                status.textContent = conflict ? (status.dataset.conflict || status.dataset.failure)
                    : (errors.length ? status.dataset.failure
                        : (pending ? status.dataset.pending
                            : ((card._rxPolicy || []).join(' ')
                                || (card._rxQuantityNotice ?? status.dataset.quantityNotice ?? ''))));
                if (!blocked) highlightDirections(status, rand);
            }
            const retry = doc().getElementById('rxCalculationRetry_' + rand);
            if (retry) {
                retry.hidden = conflict || !errors.length || Boolean(card._rxCalculationPending);
            }
            if (conflict || card._rxCalculationReopenShown) {
                const reopen = doc().getElementById('rxCalculationReopen_' + rand);
                if (reopen) reopen.hidden = !conflict;
                card._rxCalculationReopenShown = conflict;
            }
        }

        function retryRxCalculation(button) {
            const card = button?.closest?.('fieldset');
            if (!card) return;
            const errors = card._rxCalculationErrors || {};
            const action = errors.parseInstructions ? 'parseInstructions' : 'updateQty';
            if (errors[action]) requestRxCalculation(errors[action], action, false);
        }

        return {
            keepQuantityFocusedUntilSaveClick,
            commitRxQuantityOnBlur,
            updateQty,
            parseIntr,
            formatPlainDose,
            isStaleRxCalculationConflict,
            markRxDoseInput,
            markRxQuantityInput,
            markRxTextInput,
            requestRxCalculation,
            applyRxCalculation,
            validRxCalculation,
            showRxCalculationState,
            retryRxCalculation
        };
    }

    const api = {
        create,
        formatPlainDose,
        isStaleRxCalculationConflict,
        validRxCalculation
    };

    if (typeof window !== 'undefined') {
        Object.assign(window, create(window, document.currentScript.dataset.rxActionPath));
    }

    return api;
}());
if (typeof module !== 'undefined' && module.exports) module.exports = RxSigCard;
