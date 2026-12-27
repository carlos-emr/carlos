/*
 * SPDX-License-Identifier: AGPL-3.0-or-later AND GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * The bare quantity check in isBareQuantity adapts the corresponding
 * function from WriteScript.jsp.
 * These portions retain GPL-3.0-or-later and the notice below.
 * The remaining original CARLOS code is AGPL-3.0-or-later.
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
 * Server-backed quantity preview and safe administration-unit redraw helpers for
 * WriteScript.jsp (#7327 Stage 2 / S14).
 *
 * Linked from WriteScript.jsp with a SHA-384 integrity digest.
 * All DOM updates use value / dataset / textContent APIs (never innerHTML).
 */
var RxLegacySig = (function () {
    'use strict';

    // Kept in 1:1 parity with DoseUnit.isStrengthUnitText in prescript.sig.
    const STRENGTH_UNITS = new Set([
        'MG', 'MGS', 'MILLIGRAM', 'MILLIGRAMS',
        'MCG', 'MCGS', 'MICROGRAM', 'MICROGRAMS',
        'G', 'GM', 'GMS', 'GRAM', 'GRAMS',
        '%', 'IU', 'UNIT', 'UNITS',
        'MEQ', 'MILLIEQUIVALENT', 'MILLIEQUIVALENTS',
        'MMOL', 'MILLIMOLE', 'MILLIMOLES'
    ]);

    const U_SLASH_DENOMINATORS = new Set([
        'ml', 'mls', 'cc', 'l', 'milliliter', 'milliliters', 'millilitre', 'millilitres',
        'act', 'acts', 'actuation', 'actuations', 'puff', 'puffs', 'spray', 'sprays', 'squirt', 'squirts',
        'inh', 'inhalation', 'inhalations', 'blister', 'blisters', 'metered', 'dose', 'doses',
        'g', 'gm', 'gms', 'gram', 'grams', 'kg',
        'h', 'hr', 'hrs', 'hour', 'hours',
        'tab', 'tabs', 'tablet', 'tablets', 'cap', 'caps', 'capsule', 'capsules',
        'drop', 'drops', 'gtt', 'gtts', 'vial', 'vials', 'amp', 'amps', 'ampoule', 'ampoules',
        'ampule', 'ampules', 'syringe', 'syringes', 'pen', 'pens', 'patch', 'patches'
    ]);

    function isBareQuantity(amount) {
        return /^(?:\d+(?:\.\d+)?|\.\d+|\d+\/0*[1-9]\d*)$/.test(String(amount || '').trim());
    }

    // Kept in 1:1 parity with DoseUnit.comparableDispensingUnit / SINGULAR_CONTAINERS in prescript.sig.
    const CANONICAL_DISPENSING_UNITS = (function () {
        const table = new Map();
        const groups = [
            ['tablet', 'tab tabs tablet tablets tabl table tables pill pills caplet caplets cp cpr cprs'],
            ['capsule', 'cap caps capsule capsules'],
            ['patch', 'patch patches'],
            ['suppository', 'supp supps suppository suppositories'],
            ['puff', 'puff puffs inhalation inhalations'],
            ['spray', 'spray sprays spr sprs squirt squirts'],
            ['drop', 'drop drops gtt gtts gtte gttes'],
            ['lozenge', 'lozenge lozenges troche troches pastille pastilles'],
            ['sachet', 'sachet sachets packet packets'],
            ['applicator', 'applicator applicators applicatorful'],
            ['application', 'application applications'],
            ['pump', 'pump pumps'],
            ['scoop', 'scoop scoops scoopful scoopfuls capful capfuls'],
            ['ml', 'ml mls cc milliliter milliliters millilitre millilitres'],
            ['tsp', 'tsp tsps teaspoon teaspoons teaspoonful teaspoonfuls teaspoonsful'],
            ['tbsp', 'tbsp tbsps tablespoon tablespoons tablespoonful tablespoonfuls'],
            ['mg', 'mg mgs milligram milligrams'],
            ['mcg', 'mcg mcgs \u00b5g \u03bcg ug microgram micrograms'],
            ['g', 'g gm gms gram grams'],
            ['unit', 'iu unit units'],
            ['meq', 'meq milliequivalent milliequivalents'],
            ['mmol', 'mmol millimole millimoles'],
            ['dose', 'dose doses'],
            ['inhaler', 'inhalers'],
            ['bottle', 'bottles'],
            ['tube', 'tubes'],
            ['vial', 'vials'],
            ['ampoule', 'amp amps ampule ampules ampoule ampoules'],
            ['nebule', 'nebules'],
            ['neb', 'nebs'],
            ['syringe', 'syringes'],
            ['pen', 'pens'],
            ['pack', 'packs'],
            ['box', 'boxes'],
            ['strip', 'strips'],
            ['lancet', 'lancets'],
            ['film', 'films'],
            ['wafer', 'wafers'],
            ['gummy', 'gummies'],
            ['ring', 'rings'],
            ['insert', 'inserts'],
            ['pessary', 'pessaries'],
            ['ovule', 'ovules'],
            ['enema', 'enemas'],
            ['tampon', 'tampons'],
            ['can', 'cans'],
            ['piece', 'pieces'],
            ['day', 'days'],
            ['week', 'weeks'],
            ['month', 'months']
        ];
        for (const [canonical, words] of groups) {
            for (const word of words.split(' ')) {
                table.set(word, canonical);
            }
        }
        return table;
    }());

    function comparableDispensingUnit(value) {
        const normalized = String(value || '').trim().normalize('NFC').toLowerCase();
        if (!normalized) return '';
        return normalized.split(/[ \t]+/).map(token => CANONICAL_DISPENSING_UNITS.get(token) || token).join(' ');
    }

    function normalizeStrengthUnitToken(unit) {
        const lower = String(unit || '').trim().normalize('NFC').toLowerCase();
        if (!lower) return '';
        if (lower === 'micg' || lower === 'ug' || lower === '\u00b5g' || lower === '\u03bcg') {
            return 'MCG';
        }
        return lower.toUpperCase();
    }

    function isValidUnitDenominator(denom) {
        const match = /^\s*(?:\d+(?:\.\d+)?|\.\d+)?\s*([a-z]+)(?:\s|$|\/)/.exec(denom);
        return Boolean(match && U_SLASH_DENOMINATORS.has(match[1]));
    }

    function isKnownStrengthUnit(unit) {
        const lower = String(unit || '').trim().normalize('NFC').toLowerCase();
        if (!lower) return false;
        const slash = lower.indexOf('/');
        const base = (slash >= 0 ? lower.slice(0, slash) : lower).trim();
        if (!base) return false;
        if (base === '%' || base.startsWith('% ')) return true;
        if (base === 'u' && slash >= 0) {
            return isValidUnitDenominator(lower.slice(slash + 1));
        }
        return STRENGTH_UNITS.has(normalizeStrengthUnitToken(base));
    }

    function isDoseUnitUserSelected(unitSelect) {
        return Boolean(unitSelect && unitSelect.dataset && unitSelect.dataset.userSelected === 'true');
    }

    /**
     * Resolves the dose unit to print when redrawing directions from structured fields (S14).
     * Never prints a DrugRef-seeded strength or concentration unit alongside a converted administration
     * count; trusts server-provided {@code data-administration-unit} verbatim and refuses redraw (fails
     * closed) when no safe administration unit is known. When the prescriber explicitly chose a
     * non-concentration unit from the dropdown ({@code data-user-selected="true"}), preserves that
     * explicit selection so it is never silently rewritten to a tablet/capsule count.
     */
    function resolveAdministrationUnit(unitSelect) {
        const selected = unitSelect && unitSelect.options ? unitSelect.options[unitSelect.selectedIndex] : null;
        const doseUnitText = selected && selected.text ? selected.text : '';
        const unitValue = selected && selected.value ? String(selected.value).trim() : '';
        const strengthUnit = (unitSelect && unitSelect.dataset && unitSelect.dataset.strengthUnit || '').trim();
        const normalizedText = normalizeStrengthUnitToken(doseUnitText);
        const normalizedValue = normalizeStrengthUnitToken(unitValue);
        const normalizedStrength = normalizeStrengthUnitToken(strengthUnit);

        const trimmedDoseText = doseUnitText.trim();
        const isConcentrationUnit = Boolean(trimmedDoseText) && (
            ((trimmedDoseText.includes('/') || trimmedDoseText.startsWith('%')) && isKnownStrengthUnit(trimmedDoseText))
            || ((unitValue.includes('/') || unitValue.startsWith('%')) && isKnownStrengthUnit(unitValue))
        );
        const matchesCatalogStrength = !isDoseUnitUserSelected(unitSelect)
            && Boolean(normalizedStrength) && isKnownStrengthUnit(strengthUnit)
            && (normalizedText === normalizedStrength || normalizedValue === normalizedStrength);
        const isStrengthUnit = isConcentrationUnit || matchesCatalogStrength;
        if (!isStrengthUnit) {
            return { ok: true, unit: doseUnitText };
        }
        const serverUnit = (unitSelect && unitSelect.dataset && unitSelect.dataset.administrationUnit || '').trim();
        if (!serverUnit) {
            return { ok: false, unit: '' };
        }
        return { ok: true, unit: serverUnit };
    }

    function canRedrawDirections(frm) {
        if (!frm || !frm.special || !frm.special.value) return true;
        const dataset = frm.quantity && frm.quantity.dataset;
        if (dataset && (dataset.calendarDependent === 'true' || dataset.canRedraw === 'false')) {
            return false;
        }
        return true;
    }

    // A saved "5 mg" can correspond to a structured dose of one tablet. If the amount or
    // dropdown changes, render the new number and its administration unit as a single edit.
    function redrawDoseDetails(unitSelect, details, unitChanged) {
        const resolved = resolveAdministrationUnit(unitSelect);
        if (!resolved.ok) return null;
        const match = /^([ \t]*)([^ \t]+)/.exec(details);
        const written = match?.[2] || '';
        const selected = unitSelect?.options?.[unitSelect.selectedIndex]?.text || '';
        if (!unitChanged) {
            if (comparableDispensingUnit(written) === comparableDispensingUnit(resolved.unit)) return details;
            if (!isKnownStrengthUnit(selected) && !isKnownStrengthUnit(written)) return details;
            // Only substitute an old strength when the server confirmed the structured count.
            if (!isKnownStrengthUnit(written) || resolved.unit !== unitSelect?.dataset?.administrationUnit) return null;
        }
        const editable = /^(?:Tabs|Caps|mL|Squirts|Sprays|gm|mg|µg|Drops|Patch|Puffs|Supp|Units|Inhalations)$/i;
        if (!match || !resolved.unit || !editable.test(written)) return null;
        return (match[1] || ' ') + resolved.unit + details.slice(match[0].length);
    }

    const MAX_SAFE_SUGGESTED_SCALED = 9007199254740991n * 1000000n;

    function parseSuggestedQuantity(value) {
        if (typeof value === 'number') {
            if (!Number.isFinite(value) || value <= 0) return null;
            value = String(value);
        } else if (typeof value !== 'string') {
            return null;
        }
        const trimmed = value.trim();
        if (!/^(?:\d+(?:\.\d{1,6})?|\.\d{1,6})$/.test(trimmed)) return null;
        const dot = trimmed.indexOf('.');
        const wholeRaw = dot >= 0 ? trimmed.slice(0, dot) : trimmed;
        const fracRaw = dot >= 0 ? trimmed.slice(dot + 1) : '';
        const scaled = BigInt((wholeRaw || '0') + fracRaw.padEnd(6, '0'));
        if (scaled <= 0n || scaled > MAX_SAFE_SUGGESTED_SCALED) return null;
        const whole = (wholeRaw || '0').replace(/^0+(?=\d)/, '');
        const frac = fracRaw.replace(/0+$/, '');
        const text = frac ? whole + '.' + frac : whole;
        const numeric = Number(text);
        if (!Number.isFinite(numeric) || numeric <= 0) return null;
        return { text: text, scaled: scaled, value: frac ? text : numeric };
    }

    function isValidSuggestedQuantity(value) {
        return parseSuggestedQuantity(value) !== null;
    }

    const FORM_STATE = new WeakMap();

    function getFormState(frm) {
        if (!frm || typeof frm !== 'object') return null;
        let state = FORM_STATE.get(frm);
        if (!state) {
            state = {
                seq: 0,
                debounceTimer: null,
                clearTimer: null,
                inFlight: false,
                cachedCalcKey: null,
                cachedFullKey: null,
                cachedResult: null,
                manualQuantityEdited: false,
                pendingAutoApply: false
            };
            FORM_STATE.set(frm, state);
        }
        return state;
    }

    function cancelPendingDebounce(state) {
        if (state && state.debounceTimer !== null) {
            const cancel = typeof state.clearTimer === 'function' ? state.clearTimer : clearTimeout;
            cancel(state.debounceTimer);
            state.debounceTimer = null;
            state.clearTimer = null;
        }
    }

    /**
     * Cancels any pending debounced request, advances the sequence guard so in-flight responses are
     * discarded on arrival, and clears cached preview state for {@code frm}.
     */
    function invalidatePreview(frm) {
        const state = getFormState(frm);
        if (!state) return;
        // A directions edit can cancel the only request that would replace a stale automatic count.
        // Keep the save guard until a fresh preview or a deliberate quantity edit confirms it.
        if (state.pendingAutoApply && frm.autoQty?.checked) {
            frm._rxUnconfirmedAutoQuantity = true;
        }
        cancelPendingDebounce(state);
        state.seq += 1;
        state.inFlight = false;
        state.cachedCalcKey = null;
        state.cachedFullKey = null;
        state.cachedResult = null;
        state.pendingAutoApply = false;
    }

    function isIncompatibleSupplyUnit(frm) {
        if (!frm) return false;
        const doseUnit = resolveAdministrationUnit(frm.unit);
        // An explicit empty server value means no substitution is safe. An unseeded form can ask the server.
        if (!doseUnit.ok && frm.unit?.dataset?.administrationUnit === '') return true;
        const supply = String(frm.unitName && frm.unitName.value || '').trim();
        const unit = comparableDispensingUnit(doseUnit.unit);
        if (supply) return comparableDispensingUnit(supply) !== unit;
        // An explicit mass dose cannot be counted as tablets. Grams can also be a measured dispense unit.
        if (!isDoseUnitUserSelected(frm.unit) || !isKnownStrengthUnit(doseUnit.unit)) return false;
        const admin = comparableDispensingUnit(frm.unit.dataset.administrationUnit);
        return unit !== 'g' || (admin !== '' && admin !== 'g');
    }

    function quantitySuggestionUnavailable(frm) {
        if (!frm || !frm.quantity) return true;
        const dataset = frm.quantity.dataset;
        if ((dataset && (dataset.calendarDependent === 'true' || dataset.dispensingSites === '0'))
                || (frm.takeOther && frm.takeOther.validity && frm.takeOther.validity.valid === false)
                || !(Number(frm.takeMin && frm.takeMin.value) > 0
                    && Number(frm.takeMax && frm.takeMax.value) >= Number(frm.takeMin && frm.takeMin.value))) {
            return true;
        }
        const quantity = String(frm.quantity.value || '').trim();
        if (quantity && !isBareQuantity(quantity)) return true;
        return isIncompatibleSupplyUnit(frm);
    }

    function clearUnavailablePreview(frm, clear) {
        if (!quantitySuggestionUnavailable(frm)) return false;
        invalidatePreview(frm);
        // Local rejections have the same save semantics as a server response of available=false.
        clear({ available: false, quantityNotice: '' });
        return true;
    }

    function readRawDailyRate(selectedOption, key, fallbackArray, index) {
        const raw = selectedOption && selectedOption.dataset && selectedOption.dataset[key];
        if (typeof raw === 'string' && raw.trim()) {
            return raw.trim();
        }
        return Array.isArray(fallbackArray) && Number.isFinite(fallbackArray[index]) ? String(fallbackArray[index]) : '';
    }

    function buildPreviewParams(frm, freqMin, freqMax) {
        const index = frm.frequencyCode ? frm.frequencyCode.selectedIndex : -1;
        const selectedFreq = frm.frequencyCode && frm.frequencyCode.options
            ? frm.frequencyCode.options[index] : null;
        const dailyMin = readRawDailyRate(selectedFreq, 'dailyMin', freqMin, index);
        const dailyMax = readRawDailyRate(selectedFreq, 'dailyMax', freqMax, index);
        const useExactMin = Boolean(frm.takeMin && frm.takeMin.dataset && frm.takeMin.dataset.exactDose
            && frm.takeMin.value === frm.takeMin.dataset.recordedDose);
        const useExactMax = Boolean(frm.takeMax && frm.takeMax.dataset && frm.takeMax.dataset.exactDose
            && frm.takeMax.value === frm.takeMax.dataset.recordedDose);
        const selectedUnit = frm.unit && frm.unit.options ? frm.unit.options[frm.unit.selectedIndex] : null;
        const doseUnit = (selectedUnit && selectedUnit.text) || (frm.unit && frm.unit.value) || '';
        const sites = frm.quantity && frm.quantity.dataset && frm.quantity.dataset.dispensingSites != null
            ? String(frm.quantity.dataset.dispensingSites) : '1';
        const calendarDependent = frm.quantity && frm.quantity.dataset && frm.quantity.dataset.calendarDependent === 'true'
            ? 'true' : 'false';
        const autoQty = Boolean(frm.autoQty?.checked || frm._rxUnconfirmedAutoQuantity);
        const doseUnitUserSelected = isDoseUnitUserSelected(frm.unit);

        const params = new URLSearchParams();
        params.set('parameterValue', 'previewLegacyQuantity');
        if (frm.demographicNo && frm.demographicNo.value != null) params.set('demographicNo', String(frm.demographicNo.value));
        if (frm.randomId && frm.randomId.value != null) params.set('randomId', String(frm.randomId.value));
        if (frm.draftRevision && frm.draftRevision.value != null) params.set('draftRevision', String(frm.draftRevision.value));
        params.set('takeMin', frm.takeMin && frm.takeMin.value != null ? String(frm.takeMin.value) : '');
        params.set('takeMax', frm.takeMax && frm.takeMax.value != null ? String(frm.takeMax.value) : '');
        params.set('useExactMin', String(useExactMin));
        params.set('useExactMax', String(useExactMax));
        params.set('frequencyCode', frm.frequencyCode && frm.frequencyCode.value != null ? String(frm.frequencyCode.value) : '');
        params.set('dailyMin', dailyMin);
        params.set('dailyMax', dailyMax);
        params.set('duration', frm.duration && frm.duration.value != null ? String(frm.duration.value) : '');
        params.set('durationUnit', frm.durationUnit && frm.durationUnit.value != null ? String(frm.durationUnit.value) : '');
        params.set('doseUnit', doseUnit);
        params.set('doseUnitUserSelected', String(doseUnitUserSelected));
        params.set('unitName', frm.unitName && frm.unitName.value != null ? String(frm.unitName.value) : '');
        params.set('quantity', frm.quantity && frm.quantity.value != null ? String(frm.quantity.value) : '');
        params.set('sites', sites);
        params.set('calendarDependent', calendarDependent);
        params.set('autoQty', String(autoQty));
        return params;
    }

    function calculationCacheKey(params) {
        const copy = new URLSearchParams(params);
        copy.delete('quantity');
        copy.delete('autoQty');
        return copy.toString();
    }

    function seedInitialPreview(frm, freqMin, freqMax) {
        const state = getFormState(frm);
        if (!state || quantitySuggestionUnavailable(frm)) return;
        const min = parseSuggestedQuantity(frm.sugQtyMin && frm.sugQtyMin.value);
        const max = parseSuggestedQuantity(frm.sugQtyMax && frm.sugQtyMax.value);
        if (!min || !max || max.scaled < min.scaled) {
            return;
        }
        const params = buildPreviewParams(frm, freqMin, freqMax);
        state.cachedFullKey = params.toString();
        state.cachedCalcKey = calculationCacheKey(params);
        state.cachedResult = {
            available: true,
            suggestedMin: min.value,
            suggestedMax: max.value,
            suggestedMinText: min.text,
            suggestedMaxText: max.text,
            administrationUnit: (frm.unit && frm.unit.dataset && frm.unit.dataset.administrationUnit) || '',
            canRedrawFromFields: !(frm.quantity && frm.quantity.dataset && frm.quantity.dataset.canRedraw === 'false'),
            quantityNotice: ''
        };
    }

    function markManualQuantityEdit(frm) {
        const state = getFormState(frm);
        if (state) {
            state.manualQuantityEdited = true;
            state.pendingAutoApply = false;
        }
    }

    function hasPendingPreview(frm, freqMin, freqMax) {
        if (quantitySuggestionUnavailable(frm)) return false;
        const state = getFormState(frm);
        if (!state) return true;
        if (state.inFlight || state.debounceTimer !== null) return true;
        if (!state.cachedResult || state.cachedResult.available !== true) return true;
        const calcKey = calculationCacheKey(buildPreviewParams(frm, freqMin, freqMax));
        return state.cachedCalcKey !== calcKey;
    }

    function parsePreviewPayload(transport) {
        if (!transport) return null;
        let payload = transport.responseJSON;
        if (!payload && typeof transport.responseText === 'string' && transport.responseText.trim()) {
            try {
                payload = JSON.parse(transport.responseText);
            } catch (error) {
                return null;
            }
        }
        if (!payload || typeof payload !== 'object') return null;
        return payload;
    }

    /**
     * Requests a server-computed quantity preview. Defaults to asynchronous XHR with optional
     * debouncing and monotonic sequence discarding so late responses never overwrite newer edits
     * without canceling in-flight network requests.
     */
    function requestQuantityPreview(env) {
        const frm = env && env.frm;
        const clear = env && typeof env.clearSuggestion === 'function' ? env.clearSuggestion : function () {};
        const apply = env && typeof env.applySuggestion === 'function' ? env.applySuggestion : function () {};
        const ajax = env && env.CarlosAjax;
        const synchronous = Boolean(env && env.synchronous === true);
        const useCached = Boolean(env && env.useCached === true);
        const autoUpdateQuantity = Boolean(env && env.autoUpdateQuantity === true);
        const debounceMs = !synchronous && env && Number(env.debounceMs) > 0 ? Number(env.debounceMs) : 0;
        const previewErrorMessage = env && typeof env.previewErrorMessage === 'string' ? env.previewErrorMessage : '';
        const state = getFormState(frm);

        if (clearUnavailablePreview(frm, clear)) return undefined;
        if (!ajax || typeof ajax.request !== 'function') {
            invalidatePreview(frm);
            clear({ previewError: true, quantityNotice: previewErrorMessage });
            return undefined;
        }

        const params = buildPreviewParams(frm, env.freqMin, env.freqMax);
        const fullKey = params.toString();
        const calcKey = calculationCacheKey(params);

        if (useCached && state && !state.inFlight && state.debounceTimer === null
                && state.cachedResult && state.cachedResult.available === true
                && state.cachedCalcKey === calcKey) {
            if (frm.sugQtyMin) frm.sugQtyMin.value = state.cachedResult.suggestedMin;
            if (frm.sugQtyMax) frm.sugQtyMax.value = state.cachedResult.suggestedMax;
            return state.cachedResult.suggestedMax;
        }

        const url = (typeof frm.getAttribute === 'function' && frm.getAttribute('action'))
            || frm.action || '/rx/writeScript';
        let maximum = undefined;

        const dispatch = function (requestSeq, dispatchFullKey, dispatchCalcKey) {
            if (state) {
                state.inFlight = true;
            }
            let handled = false;
            let dispatching = true;
            ajax.request(url, {
                method: 'POST',
                parameters: dispatchFullKey,
                synchronous: synchronous,
                requestHeaders: { Accept: 'application/json' },
                onSuccess: function (transport) {
                    handled = true;
                    if (state && requestSeq !== state.seq) {
                        return;
                    }
                    if (state) {
                        state.inFlight = false;
                    }
                    if (clearUnavailablePreview(frm, clear)) return;
                    const result = parsePreviewPayload(transport);
                    if (result && typeof result.administrationUnit === 'string' && frm.unit && frm.unit.dataset) {
                        frm.unit.dataset.administrationUnit = result.administrationUnit;
                    }
                    if (!result) {
                        if (state) {
                            state.cachedCalcKey = null;
                            state.cachedFullKey = null;
                            state.cachedResult = null;
                            state.pendingAutoApply = false;
                        }
                        clear({ previewError: true, quantityNotice: previewErrorMessage });
                        return;
                    }
                    const rawMin = result.suggestedMinText !== undefined && result.suggestedMinText !== null && result.suggestedMinText !== ''
                        ? result.suggestedMinText : result.suggestedMin;
                    const rawMax = result.suggestedMaxText !== undefined && result.suggestedMaxText !== null && result.suggestedMaxText !== ''
                        ? result.suggestedMaxText : result.suggestedMax;
                    const parsedMin = result.available === true ? parseSuggestedQuantity(rawMin) : null;
                    const parsedMax = result.available === true ? parseSuggestedQuantity(rawMax) : null;
                    if (result.available !== true || !parsedMin || !parsedMax || parsedMax.scaled < parsedMin.scaled) {
                        if (state) {
                            state.cachedCalcKey = null;
                            state.cachedFullKey = null;
                            state.cachedResult = null;
                            state.pendingAutoApply = false;
                        }
                        clear(result.available === false ? result : { previewError: true, quantityNotice: previewErrorMessage });
                        return;
                    }
                    const normalizedResult = Object.assign({}, result, {
                        suggestedMin: parsedMin.value,
                        suggestedMax: parsedMax.value,
                        suggestedMinText: parsedMin.text,
                        suggestedMaxText: parsedMax.text
                    });
                    if (frm.sugQtyMin) frm.sugQtyMin.value = parsedMin.value;
                    if (frm.sugQtyMax) frm.sugQtyMax.value = parsedMax.value;
                    const allowAutoFill = (autoUpdateQuantity || Boolean(state && state.pendingAutoApply))
                        && (!state || !state.manualQuantityEdited);
                    if (state) {
                        state.cachedCalcKey = dispatchCalcKey;
                        state.cachedFullKey = dispatchFullKey;
                        state.cachedResult = normalizedResult;
                        state.pendingAutoApply = false;
                    }
                    maximum = parsedMax.value;
                    apply(normalizedResult, { allowAutoFill: allowAutoFill, async: !dispatching });
                },
                onFailure: function () {
                    handled = true;
                    if (state && requestSeq !== state.seq) {
                        return;
                    }
                    if (state) {
                        state.inFlight = false;
                        state.cachedCalcKey = null;
                        state.cachedFullKey = null;
                        state.cachedResult = null;
                        state.pendingAutoApply = false;
                    }
                    clear({ previewError: true, quantityNotice: previewErrorMessage });
                }
            });
            dispatching = false;
            if (synchronous && !handled) {
                if (state && requestSeq === state.seq) {
                    state.inFlight = false;
                    state.cachedCalcKey = null;
                    state.cachedFullKey = null;
                    state.cachedResult = null;
                    state.pendingAutoApply = false;
                }
                clear({ previewError: true, quantityNotice: previewErrorMessage });
            }
        };

        if (state) {
            cancelPendingDebounce(state);
            if (autoUpdateQuantity) {
                state.manualQuantityEdited = false;
                state.pendingAutoApply = true;
            }
            const requestSeq = ++state.seq;
            if (debounceMs > 0) {
                const scheduleTimer = env && typeof env.setTimeout === 'function' ? env.setTimeout : setTimeout;
                state.clearTimer = env && typeof env.clearTimeout === 'function' ? env.clearTimeout : clearTimeout;
                state.debounceTimer = scheduleTimer(function () {
                    state.debounceTimer = null;
                    state.clearTimer = null;
                    if (requestSeq !== state.seq) {
                        return;
                    }
                    if (clearUnavailablePreview(frm, clear)) return;
                    const freshParams = buildPreviewParams(frm, env.freqMin, env.freqMax);
                    dispatch(requestSeq, freshParams.toString(), calculationCacheKey(freshParams));
                }, debounceMs);
                return undefined;
            }
            dispatch(requestSeq, fullKey, calcKey);
            return maximum;
        }

        dispatch(0, fullKey, calcKey);
        return maximum;
    }

    return {
        isBareQuantity: isBareQuantity,
        isValidSuggestedQuantity: isValidSuggestedQuantity,
        comparableDispensingUnit: comparableDispensingUnit,
        normalizeStrengthUnitToken: normalizeStrengthUnitToken,
        resolveAdministrationUnit: resolveAdministrationUnit,
        redrawDoseDetails: redrawDoseDetails,
        canRedrawDirections: canRedrawDirections,
        quantitySuggestionUnavailable: quantitySuggestionUnavailable,
        buildPreviewParams: buildPreviewParams,
        seedInitialPreview: seedInitialPreview,
        markManualQuantityEdit: markManualQuantityEdit,
        invalidatePreview: invalidatePreview,
        hasPendingPreview: hasPendingPreview,
        requestQuantityPreview: requestQuantityPreview
    };
}());
if (typeof module !== 'undefined' && module.exports) module.exports = RxLegacySig;
