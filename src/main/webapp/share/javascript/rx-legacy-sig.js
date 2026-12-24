/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Server-backed quantity preview and safe administration-unit redraw helpers for
 * WriteScript.jsp (#7327 Stage 2 / S14).
 *
 * Linked from WriteScript.jsp with a SHA-384 integrity digest.
 * All DOM updates use value / dataset / textContent APIs (never innerHTML).
 */
var RxLegacySig = (function () {
    'use strict';

    const STRENGTH_UNITS = new Set(['MG', 'MCG', 'G', 'GM', '%', 'IU', 'MEQ', 'MMOL']);

    function isBareQuantity(amount) {
        return /^(?:\d+(?:\.\d*)?|\.\d+|\d+\/0*[1-9]\d*)$/.test(String(amount || '').trim());
    }

    function comparableDispensingUnit(value) {
        return String(value || '').trim().normalize('NFC').toLowerCase().replace(/[ \t]+/g, ' ')
            .replace(/\b(?:tabs?|tablets?)\b/g, 'tablet')
            .replace(/\b(?:caps?|capsules?)\b/g, 'capsule')
            .replace(/\b(puff|drop|inhaler|bottle|tube|vial|syringe|pen|pack|sachet|spray|unit|day|week|month)s\b/g, '$1')
            .replace(/\b(patch|box)es\b/g, '$1').replace(/\bsuppositories\b/g, 'suppository');
    }

    function normalizeStrengthUnitToken(unit) {
        const cleaned = String(unit || '').trim().normalize('NFC').toUpperCase();
        if (!cleaned) return '';
        if (cleaned === 'MICG' || cleaned === 'UG' || cleaned === '\u00B5G' || cleaned === '\u03BCG') {
            return 'MCG';
        }
        return cleaned;
    }

    function isKnownStrengthUnit(unit) {
        const cleaned = String(unit || '').trim().normalize('NFC').toUpperCase();
        if (!cleaned) return false;
        const slash = cleaned.indexOf('/');
        const base = slash >= 0 ? cleaned.slice(0, slash).trim() : cleaned;
        return STRENGTH_UNITS.has(normalizeStrengthUnitToken(base));
    }

    function administrationUnitForForm(drugForm) {
        const upper = String(drugForm || '').trim().toUpperCase();
        if (!upper) return '';
        if (/TABLET|CAPLET|LOZENGE|WAFER/.test(upper)) return 'Tabs';
        if (/CAPSULE/.test(upper)) return 'Caps';
        if (/OPHTHALMIC|OTIC|DROPS/.test(upper)) return 'Drops';
        if (/SUSPENSION|SYRUP|ELIXIR|SOLUTION|LIQUID|TINCTURE/.test(upper)) return 'mL';
        if (/PATCH/.test(upper)) return 'Patch';
        if (/AEROSOL|INHALER|INHALATION/.test(upper)) return 'Puffs';
        if (/SPRAY/.test(upper)) return 'Squirts';
        if (/SUPPOSITORY/.test(upper)) return 'Supp';
        if (/CREAM|OINTMENT|GEL|LOTION|PASTE|POWDER/.test(upper)) return 'gm';
        return '';
    }

    /**
     * Resolves the dose unit to print when redrawing directions from structured fields (S14).
     * Never prints a DrugRef strength or concentration unit alongside a converted administration count;
     * maps through server-provided {@code data-administration-unit} (or the drugForm fallback) and
     * refuses redraw when no safe administration unit is known.
     */
    function resolveAdministrationUnit(unitSelect) {
        const selected = unitSelect && unitSelect.options ? unitSelect.options[unitSelect.selectedIndex] : null;
        const doseUnitText = selected && selected.text ? selected.text : '';
        const unitValue = selected && selected.value ? String(selected.value).trim() : '';
        const strengthUnit = (unitSelect && unitSelect.dataset && unitSelect.dataset.strengthUnit || '').trim();
        const normalizedText = normalizeStrengthUnitToken(doseUnitText);
        const normalizedValue = normalizeStrengthUnitToken(unitValue);
        const normalizedStrength = normalizeStrengthUnitToken(strengthUnit);

        const isStrengthUnit = Boolean(doseUnitText.trim()) && (
            doseUnitText.includes('/') || unitValue.includes('/')
            || (Boolean(normalizedStrength) && isKnownStrengthUnit(strengthUnit)
                && (normalizedText === normalizedStrength || normalizedValue === normalizedStrength))
        );
        if (!isStrengthUnit) {
            return { ok: true, unit: doseUnitText };
        }
        const serverUnit = (unitSelect && unitSelect.dataset && unitSelect.dataset.administrationUnit || '').trim();
        const formUnit = serverUnit || administrationUnitForForm(unitSelect && unitSelect.dataset && unitSelect.dataset.drugForm);
        if (!formUnit) {
            return { ok: false, unit: '' };
        }
        return { ok: true, unit: formUnit };
    }

    function canRedrawDirections(frm) {
        if (!frm || !frm.special || !frm.special.value) return true;
        const dataset = frm.quantity && frm.quantity.dataset;
        if (dataset && (dataset.calendarDependent === 'true' || dataset.canRedraw === 'false')) {
            return false;
        }
        return true;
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
        const supply = String(frm.unitName && frm.unitName.value || '').trim();
        if (!supply) return false;
        const doseUnit = resolveAdministrationUnit(frm.unit);
        const doseText = doseUnit.ok && doseUnit.unit
            ? doseUnit.unit
            : (frm.unit && frm.unit.options && frm.unit.options[frm.unit.selectedIndex]
                ? frm.unit.options[frm.unit.selectedIndex].text || '' : '');
        return comparableDispensingUnit(supply) !== comparableDispensingUnit(doseText);
    }

    function buildPreviewParams(frm, freqMin, freqMax) {
        const index = frm.frequencyCode ? frm.frequencyCode.selectedIndex : -1;
        const dailyMin = Array.isArray(freqMin) && Number.isFinite(freqMin[index]) ? String(freqMin[index]) : '';
        const dailyMax = Array.isArray(freqMax) && Number.isFinite(freqMax[index]) ? String(freqMax[index]) : '';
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

        const params = new URLSearchParams();
        params.set('parameterValue', 'previewLegacyQuantity');
        if (frm.demographicNo && frm.demographicNo.value != null) params.set('demographicNo', String(frm.demographicNo.value));
        if (frm.randomId && frm.randomId.value != null) params.set('randomId', String(frm.randomId.value));
        if (frm.draftRevision && frm.draftRevision.value != null) params.set('draftRevision', String(frm.draftRevision.value));
        params.set('takeMin', String(frm.takeMin && frm.takeMin.value || ''));
        params.set('takeMax', String(frm.takeMax && frm.takeMax.value || ''));
        params.set('useExactMin', String(useExactMin));
        params.set('useExactMax', String(useExactMax));
        params.set('frequencyCode', String(frm.frequencyCode && frm.frequencyCode.value || ''));
        params.set('dailyMin', dailyMin);
        params.set('dailyMax', dailyMax);
        params.set('duration', String(frm.duration && frm.duration.value || ''));
        params.set('durationUnit', String(frm.durationUnit && frm.durationUnit.value || ''));
        params.set('doseUnit', doseUnit);
        params.set('unitName', String(frm.unitName && frm.unitName.value || ''));
        params.set('quantity', String(frm.quantity && frm.quantity.value || ''));
        params.set('sites', sites);
        params.set('calendarDependent', calendarDependent);
        return params;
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

    function requestQuantityPreview(env) {
        const frm = env && env.frm;
        const clear = env && typeof env.clearSuggestion === 'function' ? env.clearSuggestion : function () {};
        const apply = env && typeof env.applySuggestion === 'function' ? env.applySuggestion : function () {};
        const ajax = env && env.CarlosAjax;
        if (quantitySuggestionUnavailable(frm) || !ajax || typeof ajax.request !== 'function') {
            clear();
            return undefined;
        }
        const url = (typeof frm.getAttribute === 'function' && frm.getAttribute('action'))
            || frm.action || '/rx/writeScript';
        const params = buildPreviewParams(frm, env.freqMin, env.freqMax);
        let maximum = undefined;
        let handled = false;
        ajax.request(url, {
            method: 'POST',
            parameters: params.toString(),
            synchronous: true,
            requestHeaders: { Accept: 'application/json' },
            onSuccess: function (transport) {
                handled = true;
                const result = parsePreviewPayload(transport);
                if (!result || result.available !== true
                        || !Number.isSafeInteger(result.suggestedMin) || result.suggestedMin <= 0
                        || !Number.isSafeInteger(result.suggestedMax) || result.suggestedMax < result.suggestedMin) {
                    clear();
                    return;
                }
                if (typeof result.administrationUnit === 'string' && result.administrationUnit
                        && frm.unit && frm.unit.dataset) {
                    frm.unit.dataset.administrationUnit = result.administrationUnit;
                }
                frm.sugQtyMin.value = result.suggestedMin;
                frm.sugQtyMax.value = result.suggestedMax;
                maximum = result.suggestedMax;
                apply(result);
            },
            onFailure: function () {
                handled = true;
                clear();
            }
        });
        if (!handled) {
            clear();
        }
        return maximum;
    }

    return {
        isBareQuantity: isBareQuantity,
        comparableDispensingUnit: comparableDispensingUnit,
        normalizeStrengthUnitToken: normalizeStrengthUnitToken,
        administrationUnitForForm: administrationUnitForForm,
        resolveAdministrationUnit: resolveAdministrationUnit,
        canRedrawDirections: canRedrawDirections,
        quantitySuggestionUnavailable: quantitySuggestionUnavailable,
        buildPreviewParams: buildPreviewParams,
        requestQuantityPreview: requestQuantityPreview
    };
}());
if (typeof module !== 'undefined' && module.exports) module.exports = RxLegacySig;
