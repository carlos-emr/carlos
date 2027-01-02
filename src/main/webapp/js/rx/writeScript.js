/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for the retired legacy editor WEB-INF/jsp/rx/WriteScript.jsp without
 * inline scripts, event-handler attributes, or javascript: URLs.
 */
(function () {
    'use strict';

    var configEl = document.getElementById('rxWriteScriptConfig');
    if (!configEl) {
        return;
    }
    var config;
    try {
        config = JSON.parse(configEl.dataset.config || '{}');
    } catch (_err) {
        return;
    }
    var msgs = configEl.dataset;
    var ctx = config.ctx || '';
    var frm = null;
    var freqMin = Array.isArray(config.freqMin) ? config.freqMin.map(Number) : [];
    var freqMax = Array.isArray(config.freqMax) ? config.freqMax.map(Number) : [];
    var first = config.first !== false;
    var warningArray = [];
    var addTextView = 0;
    var resHidden = 0;
    var resHidden2 = 0;

    function showAddText(randId) {
        var addTextId = 'addText_' + randId;
        var addTextWordId = 'addTextWord_' + randId;
        if (addTextView === 0) {
            document.getElementById(addTextId).style.display = '';
            addTextView = 1;
            document.getElementById(addTextWordId).textContent = 'less';
        } else {
            document.getElementById(addTextId).style.display = 'none';
            addTextView = 0;
            document.getElementById(addTextWordId).textContent = 'more';
        }
    }

    function takeChg(debounceMs) {
        var customDose = frm.take.value === 'Other';
        frm.takeOther.parentElement.hidden = !customDose;
        if (!customDose) {
            frm.takeOther.value = frm.take.value;
        }
        if (frm.take.value === '1/2') {
            frm.takeOther.value = 0.5;
        }
        if (frm.take.value === '1/4') {
            frm.takeOther.value = 0.25;
        }
        var parts = frm.takeOther.value.trim().split('-');
        var decimal = /^(?:\d{1,9}(?:\.\d{1,9})?|\.\d{1,9})$/;
        var scaledDose = function (part) {
            var pieces = part.trim().split('.');
            var whole = pieces[0];
            var fraction = pieces[1] || '';
            return BigInt((whole || '0') + fraction.padEnd(9, '0'));
        };
        var valid = parts.length <= 2 && parts.every(function (part) {
            return decimal.test(part.trim()) && scaledDose(part) > 0n;
        }) && (parts.length === 1 || scaledDose(parts[0]) <= scaledDose(parts[1]));
        frm.takeOther.setCustomValidity(valid ? '' : (msgs.msgInvalidDose || ''));
        if (!valid) {
            clearUnconfirmedQuantitySuggestion({available: false, quantityNotice: frm.takeOther.validationMessage});
            return;
        }
        frm.takeMin.value = parts[0].trim();
        frm.takeMax.value = parts.at(-1).trim();
        calcQty(debounceMs);
    }

    function brandChg() {
        submitForm('update');
    }

    function submitForm(action) {
        if (frm.takeOther && frm.takeOther.validity && !frm.takeOther.reportValidity()) {
            return;
        }
        var pendingAutoQuantity = frm.autoQty && frm.autoQty.checked &&
            typeof window.RxLegacySig !== 'undefined' &&
            typeof window.RxLegacySig.hasPendingPreview === 'function' &&
            window.RxLegacySig.hasPendingPreview(frm, freqMin, freqMax);
        if (pendingAutoQuantity || frm._rxUnconfirmedAutoQuantity) {
            var maximum = refreshSuggestedQuantity({synchronous: true, useCached: true});
            if (typeof window.RxLegacySig !== 'undefined' && window.RxLegacySig.isValidSuggestedQuantity(maximum)) {
                applyAutomaticQuantity(maximum);
                writeScriptDisplay();
            } else {
                var previewErr = msgs.msgPreviewError || '';
                var noticeEl = document.getElementById('legacyQuantityNotice');
                if (noticeEl) {
                    noticeEl.setAttribute('role', 'alert');
                    if (!noticeEl.textContent) {
                        noticeEl.textContent = previewErr;
                    }
                }
                window.alert((noticeEl && noticeEl.textContent) || previewErr);
                if (frm.quantity && typeof frm.quantity.focus === 'function') {
                    frm.quantity.focus();
                }
                return;
            }
        }
        var quantityValid = chkQty(frm.quantity.value);
        var durationValid = validCourse();
        var durationControl = frm.cmbDuration.value === 'Other' ? frm.txtDuration : frm.cmbDuration;
        showEditorValidity(frm.quantity, 'quantityError', quantityValid);
        showEditorValidity(durationControl, 'durationError', durationValid);
        if (!durationValid || !quantityValid) {
            (durationValid ? frm.quantity : durationControl).focus();
            return;
        }
        if (frm.endDate && needsFavoriteEndDate()) {
            frm.endDate.min = frm.rxDate.value.trim();
            if (!frm.endDate.reportValidity()) {
                return;
            }
        }
        if ((Number(frm.takeMin && frm.takeMin.value) > 0) !== (Number(frm.takeMax && frm.takeMax.value) > 0) &&
                !(frm.special && frm.special.value.trim())) {
            window.alert(frm.takeOther.placeholder);
            frm.takeOther.focus();
            return;
        }
        var unreconciled = typeof frm._rxUnreconciledSpecial === 'string';
        var manualDispensingConflict = frm._rxManuallyEditedFields &&
            frm._rxManuallyEditedFields.directions === frm.special.value &&
            replaceQuantityAndRepeats(frm.special.value, 'submit') === false;
        var manuallyCorrected = unreconciled && frm._rxManuallyEditedSpecial === frm.special.value &&
            frm.special.value !== frm._rxUnreconciledSpecial &&
            Object.entries(writtenPrescription()).every(function (entry) {
                return entry[0] === 'directions' || (frm._rxManuallyEditedFields && frm._rxManuallyEditedFields[entry[0]] === entry[1]);
            });
        if (manualDispensingConflict || (unreconciled && !manuallyCorrected &&
                JSON.stringify(frm._rxWrittenPrescription) !== JSON.stringify(writtenPrescription()))) {
            window.alert(msgs.msgManual || '');
            return;
        }
        frm.elements.action.value = action;
        frm.submit();
    }

    function writtenPrescription() {
        var fields = ['customName', 'method', 'takeMin', 'takeMax', 'unit', 'route', 'frequencyCode',
            'duration', 'durationUnit', 'quantity', 'unitName', 'repeat'];
        var result = {};
        fields.forEach(function (name) {
            result[name] = frm[name] ? frm[name].value : undefined;
        });
        result.methodText = frm.method && frm.method.options && frm.method.options[frm.method.selectedIndex]
            ? frm.method.options[frm.method.selectedIndex].text : undefined;
        result.unitText = frm.unit && frm.unit.options && frm.unit.options[frm.unit.selectedIndex]
            ? frm.unit.options[frm.unit.selectedIndex].text : undefined;
        result.routeText = frm.route && frm.route.options && frm.route.options[frm.route.selectedIndex]
            ? frm.route.options[frm.route.selectedIndex].text : undefined;
        result.prn = frm.prn ? frm.prn.checked : undefined;
        result.nosubs = frm.nosubs ? frm.nosubs.checked : undefined;
        result.directions = frm.special.value;
        return result;
    }

    function recordManualPrescriptionText(field) {
        frm._rxManuallyEditedSpecial = field.value;
        frm._rxManuallyEditedFields = writtenPrescription();
        invalidateQuantitySuggestion();
    }

    function invalidateQuantitySuggestion() {
        if (frm.quantity.dataset && frm.quantity.dataset.dispensingSites) {
            frm.quantity.dataset.dispensingSites = '0';
            clearUnconfirmedQuantitySuggestion();
        }
    }

    function showEditorValidity(field, id, valid) {
        field.setAttribute('aria-invalid', String(!valid));
        document.getElementById(id).hidden = valid;
    }

    function unchangedFavoriteCourse() {
        var original = frm.duration.dataset;
        return Boolean(original && original.favoriteDuration === frm.duration.value &&
            original.favoriteUnit === frm.durationUnit.value);
    }

    function availableCourseDays() {
        return (Date.UTC(9999, 11, 31) - Date.parse(frm.rxDate.value.trim())) / 86400000;
    }

    function needsFavoriteEndDate() {
        if (unchangedFavoriteCourse()) {
            return true;
        }
        if (Number(frm.duration.value) !== 0) {
            return false;
        }
        var unit = (frm.unitName ? frm.unitName.value : '').toLowerCase();
        var daysPerUnit = {d: 1, day: 1, days: 1, w: 7, wk: 7, wks: 7, week: 7, weeks: 7,
            m: 30, mo: 30, mos: 30, month: 30, months: 30}[unit];
        if (typeof daysPerUnit !== 'number') {
            return false;
        }
        var supply = frm.quantity.value === frm.quantity.defaultValue
            ? frm.endDate.dataset.stagedQuantity : frm.quantity.value;
        var parts = /^\+?(?:(\d+)\/(\d+)|(\d*)(?:\.(\d*))?)$/.exec(supply.trim());
        if (!parts) {
            return false;
        }
        var decimals = parts[4] || '';
        var numerator = BigInt(parts[1] || (parts[3] || '0') + decimals);
        var denominator = parts[2] ? BigInt(parts[2]) : 10n ** BigInt(decimals.length);
        var days = availableCourseDays();
        var fills = 1 + Math.max(0, Number(frm.repeat.value));
        return Number.isSafeInteger(days) && Number.isSafeInteger(fills) && denominator > 0n &&
            numerator * BigInt(daysPerUnit) * BigInt(fills) > BigInt(days) * denominator;
    }

    function validCourse() {
        if (unchangedFavoriteCourse()) {
            return true;
        }
        var value = frm.duration.value.trim();
        if (!value) {
            return true;
        }
        var whole = /^(?:\d+(?:\.0*)?|\.0+)$/.test(value);
        if (!whole && !(frm.durationUnit.value === 'M' && /^\d*\.\d0*$/.test(value))) {
            return false;
        }
        var course = Number(value);
        if (course === 0) {
            return true;
        }
        var daysPerUnit = {D: 1, W: 7, M: 30}[frm.durationUnit.value];
        return course * daysPerUnit * (1 + Math.max(0, Number(frm.repeat.value))) <= availableCourseDays();
    }

    function chkQty(value) {
        var amount = value.trim();
        if (!amount) {
            return value === '' && frm.quantity.defaultValue === '';
        }
        if (value === frm.quantity.defaultValue) {
            return true;
        }
        return window.RxLegacySig.isBareQuantity(amount);
    }

    function changeDuration() {
        var freqId = frm.frequencyCode.selectedIndex;
        var dailyMin = freqMin[freqId];
        if (dailyMin < 1) {
            var minDays = 1 / dailyMin;
            var bySeven = minDays / 7;
            var byThirty = minDays / 30;
            var currentDur = frm.cmbDuration.value;
            if (Math.floor(bySeven) === bySeven) {
                frm.durationUnit.value = 'W';
                if (currentDur < bySeven) {
                    frm.cmbDuration.value = bySeven;
                }
            } else if (Math.floor(byThirty) === byThirty) {
                frm.durationUnit.value = 'M';
                if (currentDur < byThirty) {
                    frm.cmbDuration.value = byThirty;
                }
            }
        }
        return true;
    }

    function quantitySuggestionUnavailable() {
        return window.RxLegacySig.quantitySuggestionUnavailable(frm);
    }

    function setQuantity() {
        var sugQtyLbl = document.getElementById('lblSugQty');
        while (sugQtyLbl.hasChildNodes()) {
            sugQtyLbl.removeChild(sugQtyLbl.firstChild);
        }
        frm.applySuggestedQuantity.disabled = frm.sugQtyMax.value === '';
        frm.autoQty.disabled = frm.applySuggestedQuantity.disabled;
        var newSugQty = frm.sugQtyMin.value;
        if (frm.sugQtyMin.value !== frm.sugQtyMax.value) {
            newSugQty = frm.sugQtyMin.value + ' - ' + frm.sugQtyMax.value;
        }
        sugQtyLbl.appendChild(document.createTextNode(newSugQty));
    }

    function clearUnconfirmedQuantitySuggestion(result) {
        if (typeof window.RxLegacySig !== 'undefined' && typeof window.RxLegacySig.invalidatePreview === 'function') {
            window.RxLegacySig.invalidatePreview(frm);
        }
        if (frm.autoQty.checked && ((result && result.previewError) || (result && result.available === false))) {
            frm._rxUnconfirmedAutoQuantity = true;
        }
        frm.autoQty.checked = false;
        frm.sugQtyMin.value = '';
        frm.sugQtyMax.value = '';
        var noticeEl = document.getElementById('legacyQuantityNotice');
        if (noticeEl) {
            var isError = Boolean((result && result.previewError) ||
                (frm._rxUnconfirmedAutoQuantity && !(result && result.quantityNotice)));
            if (isError) {
                noticeEl.setAttribute('role', 'alert');
            } else {
                noticeEl.removeAttribute('role');
            }
            if (result && typeof result.quantityNotice === 'string' && (result.quantityNotice !== '' || !isError)) {
                noticeEl.textContent = result.quantityNotice;
            } else if (isError) {
                noticeEl.textContent = (noticeEl.dataset && noticeEl.dataset.previewError) || msgs.msgPreviewError || '';
            } else {
                noticeEl.textContent = '';
            }
        }
        setQuantity();
    }

    function isBothEyes(route) {
        return /^O\.?U\.?$/i.test(route);
    }

    function applyAutomaticQuantity(maximum) {
        frm.quantity.value = String(maximum);
        frm.autoQty.checked = true;
        frm._rxUnconfirmedAutoQuantity = false;
    }

    function calcQty(debounceMs) {
        var oldRoute = frm._rxWrittenPrescription ? frm._rxWrittenPrescription.route : undefined;
        if (oldRoute !== undefined && frm.route.value !== oldRoute &&
                ((frm.quantity.dataset && frm.quantity.dataset.dispensingSites === '2') ||
                    isBothEyes(oldRoute) || isBothEyes(frm.route.value))) {
            invalidateQuantitySuggestion();
        }
        if (frm.cmbDuration.value === 'Other') {
            frm.txtDuration.style.display = '';
        } else {
            frm.txtDuration.style.display = 'none';
            frm.txtDuration.value = frm.cmbDuration.value;
        }
        frm.duration.value = frm.txtDuration.value;
        if (frm.cmbRepeat.value === 'Other') {
            frm.txtRepeat.style.display = '';
        } else {
            frm.txtRepeat.style.display = 'none';
            frm.txtRepeat.value = frm.cmbRepeat.value;
        }
        frm.repeat.value = frm.txtRepeat.value;
        refreshSuggestedQuantity({debounceMs: debounceMs || 0, autoUpdateQuantity: true});
        writeScriptDisplay();
    }

    function useQtyMax() {
        var maximum = refreshSuggestedQuantity({synchronous: true, useCached: true});
        if (typeof window.RxLegacySig === 'undefined' || !window.RxLegacySig.isValidSuggestedQuantity(maximum)) {
            return;
        }
        frm.quantity.value = String(maximum);
        frm._rxUnconfirmedAutoQuantity = false;
        var noticeEl = document.getElementById('legacyQuantityNotice');
        if (noticeEl) {
            noticeEl.textContent = '';
        }
        writeScriptDisplay();
    }

    function withUnit(amount, unit) {
        if (!amount) {
            return '';
        }
        return !unit || amount.toLowerCase().endsWith(' ' + unit.toLowerCase()) ? amount : amount + ' ' + unit;
    }

    function findInlineRepeatClause(rest, repeatLabels) {
        var best = null;
        repeatLabels.filter(Boolean).forEach(function (rLabel) {
            var token = rLabel + ':';
            var idx = rest.lastIndexOf(token);
            if (idx <= 0 || (rest[idx - 1] !== ' ' && rest[idx - 1] !== '\t')) {
                return;
            }
            var sepStart = idx - 1;
            while (sepStart > 0 && (rest[sepStart - 1] === ' ' || rest[sepStart - 1] === '\t')) {
                sepStart--;
            }
            var digitsMatch = /^[ \t]*\d+/.exec(rest.slice(idx + token.length));
            if (digitsMatch && (!best || sepStart > best.sepStart)) {
                best = {
                    sepStart: sepStart,
                    marker: rest.slice(sepStart, idx + token.length),
                    digitsLen: digitsMatch[0].length
                };
            }
        });
        return best;
    }

    function replaceQuantityAndRepeats(tail, manualMode) {
        var mode = manualMode || null;
        var quantityNumber = /^[ \t]*(?:\d+[ \t]+\d+\/\d+|\d+\/\d+|\d+(?:\.\d+)?|\.\d+)/;
        function matchQuantitySpan(qtyRest) {
            var numMatch = quantityNumber.exec(qtyRest);
            if (!numMatch) {
                return null;
            }
            var spanEnd = numMatch[0].length;
            var afterNumber = qtyRest.slice(spanEnd);
            if (/^[ \t]*,[ \t]*\d/.test(afterNumber)) {
                return null;
            }
            var unitMatch = /^[ \t]*(?:tabs?|tablets?|caps?|capsules?|mL|L|g|gm|mg|mcg|µg|units?|drops?|patch(?:es)?|puffs?|inhalations?|inhalers?|box(?:es)?|bottles?|tubes?|vials?|ampoules?|syringes?|pens?|packs?|blister[ \t]+packs?|sachets?|sprays?|squirts?|supps?|suppositor(?:y|ies)|pre-filled\/mL|days?|weeks?|months?|mo|d|w|m)(?=$|[ \t;,(])(?:[ \t]*\(\d+(?:\.\d+)?[ \t]*(?:mL|L|g|gm|mg|mcg|µg|units?|tabs?|tablets?|caps?|capsules?|puffs?|inhalations?|inhalers?|box(?:es)?|drops?|patch(?:es)?|vials?|ampoules?|syringes?|pens?|packs?|sachets?)\))?/i.exec(afterNumber);
            if (unitMatch) {
                spanEnd += unitMatch[0].length;
            }
            var remainder = qtyRest.slice(spanEnd);
            return (!remainder.trim() || /^[ \t]*[;,]/.test(remainder)) ? spanEnd : null;
        }
        function repeatSuffix(suffix) {
            var flag = /^[ \t]+No Subs\b/i.exec(suffix);
            if (flag && !(frm.nosubs && frm.nosubs.checked) && frm._rxWrittenPrescription &&
                    frm._rxWrittenPrescription.nosubs === false) {
                return null;
            }
            if (flag) {
                return frm.nosubs && frm.nosubs.checked ? suffix : suffix.slice(flag[0].length);
            }
            return getNoSubs('') + suffix;
        }
        var lines = tail.split('\n');
        var quantityLabels = ['Qty', 'Mitte', 'Qty/Mitte', 'Qté/Mitte', 'Cant/Mitte', 'Ilość/Mitte', 'Qtd/Mitte', frm.dataset && frm.dataset.qtyLabel];
        var repeatLabels = ['Repeats', 'Répétitions', 'Repite', 'ponownie', 'Repetições', frm.dataset && frm.dataset.repeatsLabel];
        var label = function (line) {
            return line.split(':', 1)[0].trim().normalize('NFC');
        };
        var quantityIndex = lines.findIndex(function (line) {
            return line.includes(':') && quantityLabels.includes(label(line));
        });
        var repeatsIndex = lines.findIndex(function (line) {
            return line.includes(':') && repeatLabels.includes(label(line));
        });
        var quantityText = withUnit(frm.quantity.value.trim(), frm.unitName.value.trim());
        var repeatText = frm.txtRepeat.value.trim();
        function comparable(value) {
            return window.RxLegacySig.comparableDispensingUnit(value)
                .replace(/^(\d+)\.(\d+)(?= |$)/, function (_, integer, decimals) {
                    var fraction = decimals.replace(/0+$/, '');
                    return integer + (fraction ? '.' + fraction : '');
                });
        }
        function countRatio(number) {
            if (number.includes('/')) {
                var slash = number.split('/');
                var parts = slash[0].split(' ');
                var denominator = BigInt(slash[1]);
                var numerator = parts.length === 1 ? BigInt(slash[0]) : BigInt(parts[0]) * denominator + BigInt(parts[1]);
                return [numerator, denominator];
            }
            var dot = number.split('.');
            var decimals = dot[1] || '';
            return [BigInt((dot[0] || '0') + decimals), 10n ** BigInt(decimals.length)];
        }
        function matchesWrittenAmount(written, recorded) {
            var amount = comparable(written);
            var full = comparable(recorded);
            if (amount === full) {
                return true;
            }
            if (matchQuantitySpan(amount) !== amount.length || matchQuantitySpan(full) !== full.length) {
                return false;
            }
            var left = quantityNumber.exec(amount)[0];
            var right = quantityNumber.exec(full)[0];
            var writtenUnit = comparable(amount.slice(left.length));
            if (writtenUnit && writtenUnit !== comparable(full.slice(right.length))) {
                return false;
            }
            var lr = countRatio(left);
            var rr = countRatio(right);
            return lr[1] > 0n && rr[1] > 0n && lr[0] * rr[1] === rr[0] * lr[1];
        }
        function reconciledAmount(written, count) {
            var saved = frm._rxWrittenPrescription;
            var recorded = withUnit((saved && saved.quantity) || '', (saved && saved.unitName) || '');
            var proposed = quantityText;
            var prior = recorded;
            var size = /([ \t]*\([^()]+\))$/.exec(written);
            if (size && saved && saved.directions) {
                var savedLine = saved.directions.split('\n').find(function (line) {
                    return line.includes(':') && quantityLabels.includes(label(line));
                });
                if (savedLine) {
                    var rest = savedLine.slice(savedLine.indexOf(':') + 1);
                    var marker = findInlineRepeatClause(rest, repeatLabels);
                    var field = marker ? rest.slice(0, marker.sepStart) : rest;
                    var savedEnd = matchQuantitySpan(field);
                    if (savedEnd !== null && comparable(field.slice(0, savedEnd)) === comparable(recorded + size[0])) {
                        prior += size[0];
                        if (quantityText && comparable(frm.unitName.value) === comparable(saved.unitName)) {
                            proposed += size[0];
                        }
                    }
                }
            }
            if (!mode) {
                return proposed;
            }
            var proposedMatches = matchesWrittenAmount(written, proposed);
            var allowPrior = mode === 'redraw';
            if ((!proposedMatches && !(allowPrior && matchesWrittenAmount(written, prior))) ||
                    (count.trim() !== repeatText && !(allowPrior && count.trim() === (saved && saved.repeat)))) {
                return false;
            }
            return proposedMatches ? written : proposed;
        }
        function replaceSingle(index, isQuantity) {
            var saved = frm._rxWrittenPrescription;
            if (!saved || (isQuantity ? Boolean(saved.repeat) : Boolean(saved.quantity))) {
                return null;
            }
            var line = lines[index];
            var colon = line.indexOf(':') + 1;
            var parts = /^([ \t]*)(.*?)([ \t]+No Subs)?([ \t]+LU Code:[ \t]*\d+(?:[ \t]+LU Code:[ \t]*\d+)*)?([ \t]*\r?)$/i.exec(line.slice(colon));
            if (!parts) {
                return null;
            }
            var space = parts[1];
            var written = parts[2];
            var flag = parts[3] || '';
            var codes = parts[4] || '';
            var trailing = parts[5] || '';
            var original = isQuantity ? withUnit(saved.quantity, saved.unitName) : saved.repeat;
            if (!written || !original) {
                return null;
            }
            if (isQuantity
                ? matchQuantitySpan(written) !== written.length || !matchesWrittenAmount(written, original)
                : !/^\d+$/.test(written) || comparable(written) !== comparable(original)) {
                return null;
            }
            var qtyLabels = ['Qty', 'Qté/Mitte', 'Cant/Mitte', 'Ilość/Mitte', 'Qtd/Mitte'];
            var countLabels = ['Repeats', 'Répétitions', 'Repite', 'ponownie', 'Repetições'];
            var englishQuantity = isQuantity && ['Qty/Mitte', 'Mitte'].includes(label(line));
            var language = englishQuantity ? 0 : (isQuantity ? qtyLabels : countLabels).indexOf(label(line));
            var qtyLabel = qtyLabels[language] || (frm.dataset && frm.dataset.qtyLabel) || 'Qty';
            var countLabel = countLabels[language] || (frm.dataset && frm.dataset.repeatsLabel) || 'Repeats';
            var prefix = line.slice(0, colon) + space;
            var next = isQuantity ? quantityText : repeatText;
            var value = comparable(next) === comparable(original) ? written : next;
            var amount = isQuantity ? value && prefix + value : quantityText && qtyLabel + ':' + quantityText;
            var repeats = isQuantity ? repeatText && countLabel + ':' + repeatText : value && prefix + value;
            var restriction = repeatSuffix(flag);
            if (restriction === null || (!amount && !repeats && restriction.trim())) {
                return null;
            }
            lines[index] = [amount, repeats].filter(Boolean).join(' ') + restriction + codes + trailing;
            return lines.join('\n');
        }
        if (lines.filter(function (line) { return line.includes(':') && quantityLabels.includes(label(line)); }).length > 1 ||
                lines.filter(function (line) { return line.includes(':') && repeatLabels.includes(label(line)); }).length > 1) {
            return null;
        }
        if (quantityIndex < 0) {
            return repeatsIndex < 0 ? null : replaceSingle(repeatsIndex, false);
        }
        if (repeatsIndex >= 0 && repeatsIndex <= quantityIndex) {
            return null;
        }
        if (repeatsIndex < 0) {
            var qtyLine = lines[quantityIndex];
            var qtyPrefix = qtyLine.slice(0, qtyLine.indexOf(':') + 1);
            var rest = qtyLine.slice(qtyPrefix.length);
            var inlineRepeat = findInlineRepeatClause(rest, repeatLabels);
            if (!inlineRepeat) {
                return replaceSingle(quantityIndex, true);
            }
            var qtyRest = rest.slice(0, inlineRepeat.sepStart);
            var spanEnd = matchQuantitySpan(qtyRest);
            if (spanEnd === null) {
                return null;
            }
            var countStart = inlineRepeat.sepStart + inlineRepeat.marker.length;
            var amount = reconciledAmount(qtyRest.slice(0, spanEnd), rest.slice(countStart, countStart + inlineRepeat.digitsLen));
            if (amount === false) {
                return false;
            }
            var preservedQtyNote = qtyRest.slice(spanEnd);
            var qtyTrail = preservedQtyNote.trim() ? preservedQtyNote : '';
            var suffix = repeatSuffix(rest.slice(countStart + inlineRepeat.digitsLen));
            if (suffix === null) {
                return null;
            }
            lines[quantityIndex] = qtyPrefix + amount + qtyTrail +
                (repeatText ? inlineRepeat.marker + repeatText : '') + suffix;
            return lines.join('\n');
        }
        var oldRepeats = lines[repeatsIndex];
        var repeatPrefix = oldRepeats.slice(0, oldRepeats.indexOf(':') + 1);
        var repeatDetails = /^[ \t]*\d+/.exec(oldRepeats.slice(repeatPrefix.length));
        if (!repeatDetails) {
            return null;
        }
        var multiQtyLine = lines[quantityIndex];
        var multiQtyPrefix = multiQtyLine.slice(0, multiQtyLine.indexOf(':') + 1);
        var multiQtyRest = multiQtyLine.slice(multiQtyPrefix.length);
        var multiSpanEnd = matchQuantitySpan(multiQtyRest);
        if (multiSpanEnd === null) {
            return null;
        }
        var multiAmount = reconciledAmount(multiQtyRest.slice(0, multiSpanEnd), repeatDetails[0]);
        if (multiAmount === false) {
            return false;
        }
        var multiQtyNote = multiQtyRest.slice(multiSpanEnd);
        var multiQtyTrail = multiQtyNote.trim() ? multiQtyNote : '';
        lines[quantityIndex] = multiQtyPrefix + multiAmount + multiQtyTrail;
        var multiSuffix = repeatSuffix(oldRepeats.slice(repeatPrefix.length + repeatDetails[0].length));
        if (multiSuffix === null) {
            return null;
        }
        if (repeatText) {
            lines[repeatsIndex] = repeatPrefix + repeatText + multiSuffix;
        } else if (multiSuffix.trim()) {
            lines[repeatsIndex] = multiSuffix.trimStart();
        } else {
            lines.splice(repeatsIndex, 1);
        }
        return lines.join('\n');
    }

    function replaceScriptDisplay() {
        var original = frm.special.value;
        frm._rxManuallyEditedSpecial = null;
        clearWarning();
        function cannotRedraw(warning) {
            frm._rxUnreconciledSpecial = original;
            if (warning) {
                addWarning(warning);
            }
            fillWarnings();
        }
        var nameEnd = original.indexOf('\n') + 1;
        if (nameEnd === 0) {
            return cannotRedraw(msgs.msgMissingName || '');
        }
        var body = original.slice(nameEnd);
        var line = body.split('\n', 1)[0];
        var dose = /(?:\d+(?:[.,]\d+)?|\.\d+)(?:[ \t]*[/–-][ \t]*(?:\d+(?:[.,]\d+)?|\.\d+))*/.exec(line);
        var methodText = (frm._rxWrittenPrescription && frm._rxWrittenPrescription.methodText) ||
            (frm.method && frm.method.options && frm.method.options[frm.method.selectedIndex]
                ? frm.method.options[frm.method.selectedIndex].text : '');
        var prefix = dose && line.slice(0, dose.index).trim();
        if (!dose || (prefix && prefix.toLowerCase() !== methodText.toLowerCase())) {
            return cannotRedraw(msgs.msgMissingDose || '');
        }
        var doseEnd = dose.index + dose[0].length;
        var afterDose = line.slice(doseEnd);
        var duration = /[ \t]+for[ \t]+(\d+(?:[.,]\d+)?(?:[ \t]*[/–-][ \t]*\d+(?:[.,]\d+)?)?)/i.exec(afterDose) ||
            /[ \t]+(\d+(?:[.,]\d+)?(?:[ \t]*[/–-][ \t]*\d+(?:[.,]\d+)?)?)(?=[ \t]*(?:Days?|Weeks?|Months?)\b)/i.exec(afterDose);
        if (!duration) {
            return cannotRedraw(msgs.msgMissingDuration || '');
        }
        var durationStart = doseEnd + duration.index;
        var durationPrefix = duration[0].slice(0, -duration[1].length);
        var durationEnd = durationStart + duration[0].length;
        var between = line.slice(doseEnd, durationStart).replace(/\bQ(?:\d+(?:-\d+)?H|\d+(?:Week|Month))\b/gi, '');
        if (/\p{N}/u.test(between) || /\bthen\b/i.test(line) || /\n[ \t]*then\b/i.test(body)) {
            return cannotRedraw(msgs.msgMultiple || '');
        }
        var previous = frm._rxWrittenPrescription || {};
        var current = writtenPrescription();
        var changed = function (field) {
            return current[field] !== previous[field] || current[field + 'Text'] !== previous[field + 'Text'];
        };
        if (frm.quantity.dataset && frm.quantity.dataset.calendarDependent === 'true' && changed('frequencyCode')) {
            return cannotRedraw(msgs.msgManual || '');
        }
        var needsManualEdit = false;
        function replaceField(text, field, pattern, replacement, label) {
            if (!changed(field)) {
                return text;
            }
            var matches = Array.from(text.matchAll(pattern));
            if (matches.length !== 1) {
                needsManualEdit = true;
                addWarning('Could not update the ' + label + ' in the directions');
                return text;
            }
            var match = matches[0];
            return text.slice(0, match.index) + match[1] + replacement + text.slice(match.index + match[0].length);
        }
        var method = replaceField(body.slice(0, dose.index), 'method',
            /^([ \t]*)(?:Take|Apply|Rub(?: well)? in)(?=[ \t]*$)/g, current.methodText, 'method');
        var doseDetails = body.slice(doseEnd, durationStart);
        var doseChanged = changed('takeMin') || changed('takeMax') || changed('unit');
        if (doseChanged) {
            doseDetails = window.RxLegacySig.redrawDoseDetails(frm.unit, doseDetails, changed('unit'),
                Boolean(frm._rxManuallyEditedFields));
            if (doseDetails === null || !(Number(current.takeMin) > 0 && Number(current.takeMax) > 0)) {
                return cannotRedraw(msgs.msgManual || '');
            }
        }
        doseDetails = replaceField(doseDetails, 'route',
            /(^|[ \t]+)(?:PO|SL|IM|SC|PATCH|TOP\.?|INH|SUPP|O\.D\.|O\.S\.|O\.U\.)(?=[ \t]|$)/g,
            current.routeText, 'route');
        doseDetails = replaceField(doseDetails, 'frequencyCode',
            /(^|[ \t]+)(?:OD|BID|TID|QID|Q1H|Q2H|Q1-2H|Q3-4H|Q4H|Q4-6H|Q6H|Q8H|Q12H|QAM|QPM|QHS|Q1Week|Q2Week|Q1Month|Q3Month|twice weekly)(?=[ \t]|$)/g,
            current.frequencyCode, 'frequency');
        if (changed('prn') && (!/^\s*(?:take|apply|rub(?: well)? in)\b/i.test(line) ||
                !/\b(?:OD|BID|TID|QID|Q\d+(?:-\d+)?H|QAM|QPM|QHS|Q\d+(?:Week|Month)|daily|weekly|monthly)\b/i.test(doseDetails) ||
                /\bPRN\b/i.test(line.slice(durationEnd)))) {
            return cannotRedraw(msgs.msgAsNeeded || '');
        }
        if (changed('prn')) {
            doseDetails = removePRNifNeeded(doseDetails).trimEnd();
            if (getPRN(doseDetails)) {
                doseDetails += ' PRN';
            }
        }
        var tail = replaceField(body.slice(durationEnd), 'durationUnit',
            /^([ \t]*)(?:Days?|Weeks?|Months?)(?=[ \t\r\n,;.]|$)/gi, getDurationUnit(), 'duration unit');
        if (needsManualEdit) {
            return cannotRedraw();
        }
        var manualEdit = frm._rxManuallyEditedFields && frm._rxManuallyEditedFields.directions === original;
        var updatedTail = replaceQuantityAndRepeats(tail, manualEdit ? 'redraw' : null);
        if (typeof updatedTail !== 'string') {
            return cannotRedraw(msgs.msgQuantityRepeats || '');
        }
        var drugName = frm.brandName ? original.slice(0, nameEnd) : frm.customName.value + '\n';
        var doseText = doseChanged ? getTakeValue() : dose[0];
        var durationText = changed('duration') ? getDurationValue() : duration[1];
        frm.special.value = drugName + method + doseText + doseDetails + durationPrefix + durationText + updatedTail;
        frm._rxUnreconciledSpecial = null;
        frm._rxWrittenPrescription = writtenPrescription();
        fillWarnings();
    }

    function removePRNifNeeded(str) {
        return frm.prn.checked ? str : str.replace(/\bPRN\b[ \t]*/i, '');
    }

    function getPRN(str) {
        return frm.prn.checked && !/\bPRN\b/i.exec(str) ? 'PRN ' : '';
    }

    function getNoSubs(str) {
        return frm.nosubs.checked && !/\bNo Subs\b/i.exec(str) ? ' No Subs ' : '';
    }

    function getTakeValue() {
        return frm.take.value !== 'Other' ? frm.take.value : frm.takeOther.value;
    }

    function getDurationValue() {
        return frm.cmbDuration.value === 'Other' ? frm.txtDuration.value : frm.cmbDuration.value;
    }

    function getDurationUnit() {
        return {D: 'Days', W: 'Weeks', M: 'Months'}[frm.durationUnit.value] || '';
    }

    function checkPatientCompliance(pc) {
        if (pc === 'Y' && frm.patientComplianceY.checked) {
            frm.patientComplianceN.checked = false;
        } else if (pc === 'N' && frm.patientComplianceN.checked) {
            frm.patientComplianceY.checked = false;
        }
        frm.elements.patientCompliance.value = frm.patientComplianceY.checked ? 'true'
            : (frm.patientComplianceN.checked ? 'false' : '');
        writeScriptDisplay();
    }

    function writeScriptDisplay() {
        if (frm.customName && frm._rxWrittenPrescription &&
                frm.customName.value !== frm._rxWrittenPrescription.customName) {
            invalidateQuantitySuggestion();
            document.getElementById('productChangedNotice').hidden = false;
        }
        if (!window.RxLegacySig.canRedrawDirections(frm)) {
            first = true;
        }
        var disabled = frm.customInstr.checked;
        if (disabled && frm._rxWrittenPrescription) {
            var previous = frm._rxWrittenPrescription;
            var current = writtenPrescription();
            if (Object.keys(current).some(function (key) {
                return key !== 'directions' && current[key] !== previous[key];
            }) && frm._rxUnreconciledSpecial == null) {
                frm._rxUnreconciledSpecial = frm.special.value;
                frm._rxManuallyEditedSpecial = null;
            }
        }
        if (!disabled) {
            if (!first) {
                if ((Number(frm.takeMin && frm.takeMin.value) > 0) !== (Number(frm.takeMax && frm.takeMax.value) > 0)) {
                    frm._rxUnreconciledSpecial = frm.special.value;
                    addWarning(frm.takeOther.placeholder);
                    fillWarnings();
                    return;
                }
                var preStr = frm.brandName
                    ? ((frm.brandName.value.trim() ? frm.brandName.value : ((frm.genericName && frm.genericName.value) || '')) + '\n')
                    : (frm.customName.value + '\n');
                preStr += frm.method.options[frm.method.selectedIndex].text + ' ' + getTakeValue();
                var resolvedUnit = window.RxLegacySig.resolveAdministrationUnit(frm.unit);
                if (!resolvedUnit.ok) {
                    frm._rxUnreconciledSpecial = frm.special.value;
                    addWarning(msgs.msgRedrawSelectUnit || '');
                    fillWarnings();
                    return;
                }
                var doseUnitText = resolvedUnit.unit;
                preStr += ' ' + doseUnitText;
                var sites = frm.quantity.dataset && frm.quantity.dataset.dispensingSites;
                var route = frm.route.options[frm.route.selectedIndex].text;
                if (sites === '2') {
                    route = 'in each ' + ((frm.quantity.dataset && frm.quantity.dataset.dispensingPlace) || 'eye');
                } else if (sites === '1' && isBothEyes(route) && /^drops?$/i.test(doseUnitText)) {
                    route = 'total for both eyes';
                }
                preStr += ' ' + route + ' ' + frm.frequencyCode.value + ' ';
                if (frm.prn.checked) {
                    preStr += 'PRN ';
                }
                preStr += 'for ' + getDurationValue() + getDurationUnit();
                if (frm.quantity.value.trim()) {
                    preStr += '\n' + (msgs.msgQtyMitte || '') + ':' + withUnit(frm.quantity.value.trim(), frm.unitName.value.trim());
                }
                if (frm.txtRepeat.value.trim()) {
                    preStr += '\n' + (msgs.msgRepeats || '') + ':' + frm.txtRepeat.value;
                }
                if (frm.nosubs.checked) {
                    preStr += (frm.quantity.value.trim() || frm.txtRepeat.value.trim() ? ' ' : '\n') + 'No Subs';
                }
                preStr += '\n';
                frm.special.value = preStr;
                frm._rxUnreconciledSpecial = null;
                frm._rxWrittenPrescription = writtenPrescription();
                first = true;
            } else {
                replaceScriptDisplay();
            }
        }
    }

    function appendPrescriptionText(text) {
        var before = frm.special.value;
        frm.special.value += text;
        if (frm._rxManuallyEditedSpecial === before) {
            frm._rxManuallyEditedSpecial = frm.special.value;
        }
        if (frm._rxManuallyEditedFields && frm._rxManuallyEditedFields.directions === before) {
            frm._rxManuallyEditedFields.directions = frm.special.value;
        }
    }

    function addLuCode(codeToAdd) {
        appendPrescriptionText('LU Code: ' + codeToAdd);
    }

    function clearWarning() {
        warningArray = [];
    }

    function addWarning(addit) {
        warningArray.push(addit);
    }

    function fillWarnings() {
        var warningDiv = document.getElementById('warningDiv');
        var warningList = document.getElementById('warningList');
        while (warningList.hasChildNodes()) {
            warningList.removeChild(warningList.firstChild);
        }
        warningArray.forEach(function (entry) {
            var newNode = document.createElement('li');
            newNode.appendChild(document.createTextNode(entry));
            warningList.appendChild(newNode);
        });
        warningDiv.style.display = warningArray.length === 0 ? 'none' : '';
    }

    function restoreEditorSelect(select, value) {
        select.value = value;
        if (select.value !== value) {
            select.add(new Option(value, value));
            select.value = value;
        }
    }

    function refreshSuggestedQuantity(options) {
        var opts = options || {};
        return window.RxLegacySig.requestQuantityPreview({
            frm: frm,
            freqMin: freqMin,
            freqMax: freqMax,
            synchronous: opts.synchronous === true,
            useCached: opts.useCached === true,
            debounceMs: opts.debounceMs || 0,
            autoUpdateQuantity: opts.autoUpdateQuantity === true,
            previewErrorMessage: msgs.msgPreviewError || '',
            setTimeout: opts.setTimeout,
            clearTimeout: opts.clearTimeout,
            CarlosAjax: typeof window.CarlosAjax !== 'undefined' ? window.CarlosAjax : null,
            clearSuggestion: clearUnconfirmedQuantitySuggestion,
            applySuggestion: function (result, meta) {
                var noticeEl = document.getElementById('legacyQuantityNotice');
                if (noticeEl) {
                    noticeEl.removeAttribute('role');
                    if (result && typeof result.quantityNotice === 'string') {
                        noticeEl.textContent = result.quantityNotice;
                    }
                }
                setQuantity();
                if (meta && meta.allowAutoFill && (frm.autoQty.checked || frm._rxUnconfirmedAutoQuantity)) {
                    applyAutomaticQuantity(result.suggestedMaxText != null ? result.suggestedMaxText : result.suggestedMax);
                    if (meta.async) {
                        writeScriptDisplay();
                    }
                }
                if (typeof opts.onApplied === 'function') {
                    opts.onApplied(result, meta);
                }
            }
        });
    }

    function customQty(quan, debounceMs) {
        frm._rxUnconfirmedAutoQuantity = false;
        if (frm.autoQty) {
            frm.autoQty.checked = false;
        }
        if (typeof window.RxLegacySig !== 'undefined' && typeof window.RxLegacySig.markManualQuantityEdit === 'function') {
            window.RxLegacySig.markManualQuantityEdit(frm);
        }
        if (quantitySuggestionUnavailable()) {
            refreshSuggestedQuantity({debounceMs: 0});
            return;
        }
        refreshSuggestedQuantity({
            debounceMs: debounceMs || 0,
            onApplied: function (result) {
                if (frm.autoQty) {
                    var liveQty = frm.quantity ? frm.quantity.value : quan;
                    var maxText = result ? (result.suggestedMaxText != null ? result.suggestedMaxText : result.suggestedMax) : '';
                    frm.autoQty.checked = Boolean(result && result.available &&
                        liveQty != null && String(liveQty).trim() !== '' &&
                        String(maxText) === String(liveQty).trim());
                }
            }
        });
    }

    function prepareOutsideProvider() {
        var checked = frm.outsideProviderName.value.length > 0 || frm.outsideProviderOhip.value.length > 0;
        document.getElementById('ocheck').checked = checked;
        document.getElementById('otext').style.display = checked ? '' : 'none';
    }

    function showHideOutsideProvider() {
        if (document.getElementById('ocheck').checked) {
            document.getElementById('otext').style.display = '';
            frm.outsideProviderName.focus();
        } else {
            frm.outsideProviderName.value = '';
            frm.outsideProviderOhip.value = '';
            document.getElementById('otext').style.display = 'none';
        }
    }

    function cmdSpecialClick() {
        if (frm.selSpecial.selectedIndex > -1) {
            appendPrescriptionText(frm.selSpecial.value + '\n');
            invalidateQuantitySuggestion();
        }
    }

    function submitPending(randomId, draftRevision, operation) {
        var stashForm = document.forms.RxStashForm;
        stashForm.elements.randomId.value = randomId;
        stashForm.elements.draftRevision.value = draftRevision;
        stashForm.action = ctx + '/rx/' + operation;
        stashForm.submit();
    }

    function showDrugInfo(gn, din) {
        window.open(
            ctx + '/rx/drugInfo?GN=' + encodeURIComponent(gn || '') +
                (din && din !== 'null' && din !== '0' ? '&DIN=' + encodeURIComponent(din) : ''),
            '_blank',
            'location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes'
        );
    }

    function addFavorite(randomId, brandName) {
        var suggested = Array.from(brandName || '').slice(0, 50).join('');
        var favoriteName = window.prompt('Please enter a name for the Favorite:', suggested);
        if (favoriteName == null || !favoriteName.trim()) {
            return;
        }
        if (Array.from(favoriteName).length > 50) {
            window.alert(msgs.msgFavoriteNameLength || '');
            return;
        }
        var form = document.getElementById('addFavoriteWriteScriptForm');
        var values = new URLSearchParams(new FormData(form));
        values.set('randomId', randomId);
        values.set('favoriteName', favoriteName);
        var cards = frm.elements;
        var revField = cards.namedItem('draftRevision_' + randomId);
        var ackField = cards.namedItem('calculationAck_' + randomId);
        values.set('draftRevision', revField ? revField.value : '');
        values.set('calculationAck', ackField ? ackField.value : '');
        window.CarlosAjax.request(form.action, {
            method: 'post',
            parameters: values.toString(),
            onSuccess: function () {
                window.alert(msgs.msgFavoriteSaved || '');
            },
            onFailure: function () {
                window.alert(msgs.msgFavoriteRequestRefused || '');
            }
        });
    }

    function getRenalDosingInformation() {
        var panel = document.getElementById('renalDosing');
        if (!panel) {
            return;
        }
        var sequence = (panel.renalDosingRequest || 0) + 1;
        panel.renalDosingRequest = sequence;
        var params = 'demographicNo=' + config.demographicNo +
            '&atcCode=' + encodeURIComponent(config.atcCode || '') +
            '&rand=' + Math.round(Math.random() * 1000000);
        window.CarlosAjax.request(ctx + '/rx/ViewRenalDosing', {
            method: 'GET',
            parameters: params,
            onComplete: function (transport) {
                if (panel.renalDosingRequest !== sequence) {
                    return;
                }
                if (transport.status === 200 && transport.responseJSON && transport.responseJSON.renalState === 'no-guidance') {
                    panel.innerHTML = '';
                    return;
                }
                var fragment = document.createElement('template');
                fragment.innerHTML = transport.responseText || '';
                if (transport.status >= 200 && transport.status < 300 &&
                        fragment.content.querySelector('[data-renal-dosing-panel]')) {
                    panel.innerHTML = transport.responseText;
                } else {
                    panel.textContent = '';
                    var p = document.createElement('p');
                    p.setAttribute('role', 'status');
                    p.appendChild(document.createTextNode((msgs.msgRenalUnavailable || '') + ' '));
                    var refreshBtn = document.createElement('button');
                    refreshBtn.type = 'button';
                    refreshBtn.textContent = msgs.msgRefresh || 'Refresh';
                    refreshBtn.addEventListener('click', getRenalDosingInformation);
                    p.appendChild(refreshBtn);
                    panel.appendChild(p);
                }
            }
        });
    }

    function showUntrustedRes() {
        var list = document.querySelectorAll('div.untrustedResource');
        if (resHidden === 0) {
            document.getElementById('showUntrustedResWord').textContent = 'hide';
            list.forEach(function (el) { el.style.display = ''; });
            resHidden = 1;
        } else {
            document.getElementById('showUntrustedResWord').textContent = 'show';
            list.forEach(function (el) { el.style.display = 'none'; });
            resHidden = 0;
        }
    }

    function showHiddenRes() {
        var list = document.querySelectorAll('div.hiddenResource');
        if (resHidden2 === 0) {
            list.forEach(function (el) { el.style.display = ''; });
            resHidden2 = 1;
            document.getElementById('showHiddenResWord').textContent = 'hide';
        } else {
            document.getElementById('showHiddenResWord').textContent = 'show';
            list.forEach(function (el) { el.style.display = 'none'; });
            resHidden2 = 0;
        }
    }

    function initFields() {
        frm = document.forms.frm;
        if (!frm) {
            return;
        }
        var minimum = Number(frm.takeMin.value) > 0;
        var maximum = Number(frm.takeMax.value) > 0;
        if (minimum && maximum) {
            frm.takeOther.value = Number(frm.takeMin.value) === Number(frm.takeMax.value)
                ? frm.takeMin.value : frm.takeMin.value + '-' + frm.takeMax.value;
        } else {
            frm.takeOther.value = '';
            if (minimum || maximum) {
                frm.takeOther.placeholder = frm.takeOther.dataset[minimum ? 'minimumOnly' : 'maximumOnly'];
            }
        }
        if (frm.takeOther.value === '0.5') {
            frm.takeOther.value = '1/2';
        }
        if (frm.takeOther.value === '0.25') {
            frm.takeOther.value = '1/4';
        }
        frm.take.value = frm.takeOther.value;
        if (!frm.takeOther.value || frm.take.value !== frm.takeOther.value) {
            frm.take.value = 'Other';
            frm.takeOther.parentElement.hidden = false;
        }

        frm.txtDuration.value = frm.duration.value;
        frm.cmbDuration.value = frm.txtDuration.value;
        if (frm.cmbDuration.value !== frm.txtDuration.value) {
            frm.cmbDuration.value = 'Other';
            frm.txtDuration.style.display = '';
        }

        frm.txtRepeat.value = frm.repeat.value;
        frm.cmbRepeat.value = frm.txtRepeat.value;
        if (frm.cmbRepeat.value !== frm.txtRepeat.value) {
            frm.cmbRepeat.value = 'Other';
            frm.txtRepeat.style.display = '';
        }

        restoreEditorSelect(frm.elements.method, config.method || '');
        restoreEditorSelect(frm.elements.unit, config.unit || '');
        restoreEditorSelect(frm.elements.route, config.route || '');
        restoreEditorSelect(frm.elements.frequencyCode, config.frequencyCode || '');
        restoreEditorSelect(frm.elements.durationUnit, config.durationUnit || '');
        setQuantity();
        frm._rxWrittenPrescription = writtenPrescription();
    }

    function pageLoad() {
        frm = document.forms.frm;
        if (frm.quantity && frm.quantity.dataset && frm.quantity.dataset.previewSeeded === 'true') {
            if (typeof window.RxLegacySig !== 'undefined' && typeof window.RxLegacySig.seedInitialPreview === 'function') {
                window.RxLegacySig.seedInitialPreview(frm, freqMin, freqMax);
            }
            setQuantity();
        } else {
            refreshSuggestedQuantity();
        }
        frm.quantity.restrict = '0-9';
        prepareOutsideProvider();
        if (config.renalDosingEnabled) {
            getRenalDosingInformation();
        }
    }

    window.showAddText = showAddText;
    window.takeChg = takeChg;
    window.brandChg = brandChg;
    window.submitForm = submitForm;
    window.setQuantity = setQuantity;
    window.calcQty = calcQty;
    window.useQtyMax = useQtyMax;
    window.customQty = customQty;
    window.cmdSpecial_click = cmdSpecialClick;
    window.submitPending = submitPending;
    window.ShowDrugInfo = showDrugInfo;
    window.addFavorite = addFavorite;
    window.getRenalDosingInformation = getRenalDosingInformation;
    window.showUntrustedRes = showUntrustedRes;
    window.showHiddenRes = showHiddenRes;
    window.pageLoad = pageLoad;

    initFields();
    window.addEventListener('load', pageLoad);

    if (window.carlosPage) {
        window.carlosPage.on('click', {
            'rx-write.odb-popup': function (control, event) {
                event.preventDefault();
                if (typeof window.popup === 'function') {
                    window.popup(725, 690, control.dataset.url || '', 'ODBInfo');
                }
            },
            'rx-write.use-qty-max': function () {
                useQtyMax();
            },
            'rx-write.redraw': function () {
                first = false;
                clearWarning();
                writeScriptDisplay();
                fillWarnings();
            },
            'rx-write.add-lu': function (control, event) {
                event.preventDefault();
                addLuCode(control.dataset.code || '');
            },
            'rx-write.cmd-special': function () {
                cmdSpecialClick();
            },
            'rx-write.toggle-outside': function () {
                showHideOutsideProvider();
            },
            'rx-write.submit-action': function (control) {
                submitForm(control.dataset.action || 'update');
            },
            'rx-write.submit-pending': function (control, event) {
                event.preventDefault();
                submitPending(control.dataset.rowId, control.dataset.draftRevision, control.dataset.operation);
            },
            'rx-write.drug-info': function (control, event) {
                event.preventDefault();
                showDrugInfo(control.dataset.gn || '', control.dataset.din || '');
            },
            'rx-write.add-favorite': function (control) {
                addFavorite(control.dataset.rowId, control.dataset.drugName || '');
            }
        });
        window.carlosPage.on('dblclick', {
            'rx-write.cmd-special': function () {
                cmdSpecialClick();
            }
        });
        window.carlosPage.on('change', {
            'rx-write.custom-name': function () {
                writeScriptDisplay();
            },
            'rx-write.calc-qty': function () {
                calcQty();
            },
            'rx-write.unit-change': function (control) {
                control.dataset.userSelected = 'true';
                calcQty();
            },
            'rx-write.take-change': function () {
                takeChg();
            },
            'rx-write.freq-change': function () {
                changeDuration();
                calcQty();
            },
            'rx-write.display': function () {
                writeScriptDisplay();
            },
            'rx-write.quantity-change': function (control) {
                if (chkQty(control.value)) {
                    writeScriptDisplay();
                    customQty(control.value, 0);
                }
            },
            'rx-write.flag-toggle': function (control) {
                frm.elements[control.dataset.hiddenName].value = String(control.checked);
                writeScriptDisplay();
            },
            'rx-write.compliance': function (control) {
                checkPatientCompliance(control.dataset.value || '');
            }
        });
        window.carlosPage.on('input', {
            'rx-write.take-input': function () {
                takeChg(180);
            },
            'rx-write.quantity-input': function (control) {
                customQty(control.value, 180);
            },
            'rx-write.dispensing-unit-input': function () {
                refreshSuggestedQuantity({debounceMs: 180});
            },
            'rx-write.special-input': function (control) {
                recordManualPrescriptionText(control);
            }
        });
        window.carlosPage.on('focus', {
            'rx-write.clear-refill-date': function (control) {
                control.value = '';
            }
        });
    }
}());
