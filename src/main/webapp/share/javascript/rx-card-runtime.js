/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Modifications by CARLOS Contributors, 2026.
 *
 * Extracted from WEB-INF/jspf/rx-card-{history,properties,custom-name,search,resources,
 * calculation,save,recovery,policy}.jspf.
 * Shared medication card runtime for both Rx workspaces (rx/SearchDrug3.jsp and carlosrx/SearchDrug.jsp).
 */
const rxCardDataset = (typeof document !== 'undefined' && document.currentScript && document.currentScript.dataset) || {};
const rxCardActionPath = rxCardDataset.rxActionPath || '';
const rxCardMsgRenalUnavailable = rxCardDataset.msgRenalUnavailable || '';
const rxCardMsgDraftReviewRequired = rxCardDataset.msgDraftReviewRequired || '';

    // An in-place custom rename keeps the draft revision. Bind the examples to the
    // accepted product as well, without invalidating them on unrelated dose edits.
    function rxHistorySelection(randomId) {
        const field = document.getElementById('draftRevision_' + randomId);
        const name = document.getElementById('drugName_' + randomId);
        const card = document.getElementById('set_' + randomId);
        const revision = field?.value;
        const product = name?.value;
        function current() {
            return revision && field.isConnected && field.value === revision && name?.isConnected
                && !name.disabled && name.value === product && name.getAttribute('aria-invalid') !== 'true'
                && !card?._rxCalculationConflict && !card?._rxPendingPropertyEdits?.[name.id]
                && (name.dataset.customNote === undefined || (name._rxAcceptedName ?? name.defaultValue) === product);
        }
        if (!current()) return null;
        return {
            revision,
            current,
            guard(frame) {
                frame.onload = () => {
                    frame.contentDocument?.addEventListener('click', event => {
                        if (current()) return;
                        event.stopImmediatePropagation();
                        mb.hide();
                        reportRefusedRequest({status: 409});
                    }, true);
                };
            }
        };
    }

    function updateProperty(elementId){
         var randomId=elementId.split("_")[1];
         if(randomId!=null){
             var special = elementId === 'siInput_' + randomId;
             var url = ctx + "/" + rxCardActionPath + "/writeScriptUpdate" + (special ? "SpecialInstruction" : "Property");
             var el=document.getElementById(elementId);
             var data="";
             var value = el.value;
             // Only the field's latest edit decides its invalid state: a late answer to an older
             // request must not clear or set it over a newer edit, including one refused here.
             var version = (el.carlosPropertyVersion || 0) + 1;
             el.carlosPropertyVersion = version;
             var card = document.getElementById('set_' + randomId);
             if (card && card._rxCalculationConflict) return;
             if (/^(minimum|maximum)_/.test(elementId)) el._rxUnsentDose = false;
             if (card?._rxTypingProperties?.delete(elementId)) showRxCalculationState(card, randomId);
             var affectsCalculation = /^(method|route|frequency|minimum|maximum|duration|durationUnit|prnVal)_/.test(elementId);
             var startedDuringCalculation = Boolean(card && card._rxCalculationPending);
             if (card) {
                 card._rxPropertyVersions = card._rxPropertyVersions || {};
                 var propName = elementId.split('_')[0];
                 card._rxPropertyVersions[propName] = (card._rxPropertyVersions[propName] || 0) + 1;
                 if (startedDuringCalculation && affectsCalculation) {
                     card._rxNeedsReconciliation = true;
                 }
             }
             var hasPendingCalculationEdit = function () {
                 if (!card || !card._rxPendingPropertyEdits) return false;
                 return Object.keys(card._rxPendingPropertyEdits).some(function (id) {
                     return /^(method|route|frequency|minimum|maximum|duration|durationUnit|prnVal)_/.test(id);
                 });
             };
             // A Min/Max that is not a number is refused here, on the field, and the card keeps
             // its staged dose; the server refuses it too (400, never the old HTTP 500) (#5003).
             if (/^(minimum|maximum)_/.test(elementId) && !RxInputValidation.isDoseAmount(value, el.dataset.storedDose,
                        document.getElementById(elementId.replace(/^(minimum|maximum)/, bound => bound === 'minimum' ? 'maximum' : 'minimum'))?.dataset?.storedDose)) {
                 if (card && card._rxPendingPropertyEdits) delete card._rxPendingPropertyEdits[elementId];
                 if (card) {
                     card._rxFailedPropertyEdits = card._rxFailedPropertyEdits || {};
                     card._rxFailedPropertyEdits[propName] = true;
                 }
                 if (card && card._rxNeedsReconciliation && !card._rxBatchAcceptedCalculationEdit && !hasPendingCalculationEdit()) {
                     card._rxNeedsReconciliation = false;
                     if (typeof showRxCalculationState === 'function' && card._rxCalculationErrors) {
                         showRxCalculationState(card, randomId);
                     }
                 }
                 reportInvalidProperty(el, RxInputValidation.format(jsMsg.doseInvalid, value));
                 return;
             }
             if (startedDuringCalculation) {
                 // Wait for this window's calculation acknowledgement before sending a
                 // conditional edit; a synchronous XHR cannot run the pending callback.
                 card._rxPendingPropertyEdits = card._rxPendingPropertyEdits || {};
                 card._rxPendingPropertyEdits[elementId] = function () {
                     // Only the queued LU append can use updateProperty. Later manual
                     // directions go through parseIntr when the textarea changes.
                     if (elementId === 'instructions_' + randomId && el.value !== value) return;
                     updateProperty(elementId);
                 };
                 return;
             }
             var revision = document.getElementById('draftRevision_' + randomId);
             var acknowledgement = document.getElementById('calculationAck_' + randomId);
             var ackValue = acknowledgement ? acknowledgement.value : '';
             if (card && Number.isInteger(card._rxObservedSequence)) {
                 var domAck = /^\d+$/.test(String(ackValue)) ? Number(ackValue) : -1;
                 if (card._rxObservedSequence > domAck) {
                     ackValue = String(card._rxObservedSequence);
                 }
             }
             data = special
                 ? "randomId=" + encodeURIComponent(randomId) + "&specialInstruction=" + encodeURIComponent(value)
                 : "elementId=" + elementId + "&propertyValue=" + encodeURIComponent(value);
             if (propName === 'duration') {
                 var durationUnitEl = document.getElementById('durationUnit_' + randomId);
                 if (durationUnitEl) data += "&durationUnit=" + encodeURIComponent(durationUnitEl.value);
             }
             data += "&draftRevision=" + encodeURIComponent(revision ? revision.value : '')
                 + "&calculationAck=" + encodeURIComponent(ackValue);
             data = data + "&rand="+Math.floor(Math.random()*10001);
             // Finish the card update before a Save click can submit the previous staged dose.
             CarlosAjax.request(url, {method: 'post',parameters:data,synchronous:true,
                 onSuccess: function (transport) {
                     var parsed = null;
                     if (transport && transport.responseJSON) {
                         parsed = transport.responseJSON;
                     } else if (transport && typeof transport.responseText === 'string' && transport.responseText.trim()) {
                         try {
                             parsed = JSON.parse(transport.responseText);
                         } catch (ignore) {}
                     }
                     // A corrected value was accepted: the field is no longer invalid.
                     if (el.carlosPropertyVersion === version && !el._rxUnsentDose && !card?._rxTypingProperties?.has(elementId)) {
                         if (special) el.defaultValue = value;
                         if (parsed && typeof parsed.restoredValue === 'string') {
                             el.value = parsed.restoredValue;
                             if (typeof RxInputValidation !== 'undefined' && typeof RxInputValidation.showDoseNotation === 'function') {
                                 RxInputValidation.showDoseNotation(el, 'rxDoseNotation_' + randomId);
                             }
                         }
                         if (/^(minimum|maximum)_/.test(elementId)) el.dataset.storedDose = el.value.trim();
                         el.removeAttribute('aria-invalid');
                         if (card && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits[propName];
                         delete el._rxInvalidMessage;
                     }
                     // Apply server-clamped dose values (for example Min raising Max) before
                     // accepting the acknowledgement so Save matches the displayed card.
                     var syncDoseField = function (fieldName, doseText) {
                         if (typeof doseText !== 'string') return;
                         var fieldId = fieldName + '_' + randomId;
                         var targetEl = document.getElementById(fieldId);
                         if (!targetEl || targetEl._rxUnsentDose || card?._rxTypingProperties?.has(fieldId)) return;
                         if (targetEl === el && el.carlosPropertyVersion !== version) return;
                         if (targetEl !== el && (fieldName === 'duration' || fieldName === 'durationUnit')
                                 && card?._rxFailedPropertyEdits?.[fieldName]) return;
                         if (targetEl !== el && card && card._rxPendingPropertyEdits
                                 && Object.prototype.hasOwnProperty.call(card._rxPendingPropertyEdits, fieldId)) {
                             return;
                         }
                         targetEl.value = doseText;
                         if (fieldName === 'minimum' || fieldName === 'maximum') targetEl.dataset.storedDose = doseText;
                         if (typeof targetEl.removeAttribute === 'function') targetEl.removeAttribute('aria-invalid');
                         if (card && card._rxFailedPropertyEdits) delete card._rxFailedPropertyEdits[fieldName];
                         delete targetEl._rxInvalidMessage;
                         if ((fieldName === 'minimum' || fieldName === 'maximum') && typeof RxInputValidation !== 'undefined'
                                 && typeof RxInputValidation.showDoseNotation === 'function') {
                             RxInputValidation.showDoseNotation(targetEl, 'rxDoseNotation_' + randomId);
                         }
                     };
                     if (parsed) {
                         syncDoseField('minimum', parsed.takeMin);
                         syncDoseField('maximum', parsed.takeMax);
                         syncDoseField('duration', parsed.duration);
                         syncDoseField('durationUnit', parsed.durationUnit);
                         const courseEnd = document.getElementById('favoriteCourseEnd_' + randomId);
                         if (courseEnd && typeof parsed.favoriteEndDateRequired === 'boolean') {
                             courseEnd.hidden = !parsed.favoriteEndDateRequired;
                         }
                         if (card && (typeof parsed.quantityNotice === 'string'
                                 || (Array.isArray(parsed.policyViolations)
                                         && parsed.policyViolations.every(m => typeof m === 'string')))) {
                             if (typeof parsed.quantityNotice === 'string') {
                                 card._rxQuantityNotice = parsed.quantityNotice;
                             }
                             if (Array.isArray(parsed.policyViolations)
                                     && parsed.policyViolations.every(m => typeof m === 'string')) {
                                 card._rxPolicy = parsed.policyViolations;
                             }
                             if (typeof showRxCalculationState === 'function') showRxCalculationState(card, randomId);
                         }
                     }
                     var serverSequence = parsed && Number.isInteger(parsed.calculationSequence) ? parsed.calculationSequence : null;
                     if (serverSequence !== null) {
                         if (card) {
                             card._rxObservedSequence = Math.max(card._rxObservedSequence ?? -1, serverSequence);
                             card._rxSequence = Math.max(card._rxSequence ?? Number(card.dataset?.calculationSequence || 0), serverSequence);
                             if (card.dataset) card.dataset.calculationSequence = String(card._rxSequence);
                         }
                         if (!card || (!card._rxCalculationPending && !card._rxNeedsReconciliation && !card._rxDrainingPropertyEdits)) {
                             var ackEl = document.getElementById('calculationAck_' + randomId);
                             if (ackEl) ackEl.value = String(serverSequence);
                         }
                     }
                     // If an async calculation was already in flight, supersede it so its stale
                     // response cannot overwrite this newer edit and dependent fields stay aligned.
                     if (affectsCalculation && card && (card._rxCalculationPending || card._rxNeedsReconciliation)) {
                         if (card._rxDrainingPropertyEdits) {
                             card._rxBatchAcceptedCalculationEdit = true;
                         } else {
                             var qtyEl = document.getElementById('quantity_' + randomId);
                             card._rxNeedsReconciliation = false;
                             if (typeof updateQty === 'function' && qtyEl) {
                                 updateQty(qtyEl);
                             } else {
                                 var fallbackAck = document.getElementById('calculationAck_' + randomId);
                                 if (fallbackAck && Number.isInteger(card._rxObservedSequence)) {
                                     fallbackAck.value = String(card._rxObservedSequence);
                                 }
                                 if (typeof showRxCalculationState === 'function' && card._rxCalculationErrors) {
                                     showRxCalculationState(card, randomId);
                                 }
                             }
                         }
                     }
                 },
                 onFailure: function (transport) {
                     if (isStaleRxCalculationConflict(transport)) {
                         if (card) {
                             card._rxCalculation = null;
                             card._rxCalculationPending = false;
                             card._rxNeedsReconciliation = false;
                             card._rxDrainingPropertyEdits = false;
                             card._rxBatchAcceptedCalculationEdit = false;
                             card._rxPendingPropertyEdits = {};
                             card._rxFailedPropertyEdits = {};
                             card._rxCalculationConflict = true;
                             card._rxCalculationErrors = {};
                             showRxCalculationState(card, randomId);
                         }
                         return;
                     }
                     var error = transport && transport.responseJSON ? transport.responseJSON.error : null;
                     if (!error && transport && typeof transport.responseText === 'string' && transport.responseText.trim()) {
                         try {
                             error = JSON.parse(transport.responseText).error || null;
                         } catch (ignore) {}
                     }
                     var isValidationError = error === 'INVALID_RX_DOSE' || error === 'INVALID_RX_DOSE_RANGE'
                         || error === 'INVALID_RX_REPEATS' || error === 'INVALID_RX_DURATION';
                     if (el.carlosPropertyVersion === version) {
                         if (card) {
                             card._rxFailedPropertyEdits = card._rxFailedPropertyEdits || {};
                             card._rxFailedPropertyEdits[propName] = true;
                         }
                         if (!isValidationError) {
                             delete el._rxInvalidMessage;
                             el.setAttribute('aria-invalid', 'true');
                         }
                     }
                     if (affectsCalculation && card && card._rxNeedsReconciliation && !card._rxBatchAcceptedCalculationEdit && !hasPendingCalculationEdit()) {
                         card._rxNeedsReconciliation = false;
                         if (!isValidationError && !card._rxDrainingPropertyEdits
                                 && !card._rxCalculationPending && typeof updateQty === 'function') {
                             var retryQtyEl = document.getElementById('quantity_' + randomId);
                             if (retryQtyEl) updateQty(retryQtyEl);
                         } else if (typeof showRxCalculationState === 'function' && card._rxCalculationErrors) {
                             showRxCalculationState(card, randomId);
                         }
                     }
                     if (el.carlosPropertyVersion !== version && isValidationError) {
                         return;
                     }
                     if (error === 'INVALID_RX_DOSE') {
                         reportInvalidProperty(el, RxInputValidation.format(jsMsg.doseInvalid, value));
                     } else if (error === 'INVALID_RX_DOSE_RANGE') {
                         reportInvalidProperty(el, jsMsg.doseRangeInvalid);
                     } else if (error === 'INVALID_RX_DURATION') {
                         reportInvalidProperty(el, RxInputValidation.format(jsMsg.durationInvalid, value));
                     } else if (error === 'INVALID_RX_REPEATS') {
                         reportInvalidProperty(el, RxInputValidation.format(jsMsg.repeatsInvalid, value));
                     } else {
                         if (el.carlosPropertyVersion === version) {
                             delete el._rxInvalidMessage;
                             el.setAttribute('aria-invalid', 'true');
                         }
                         reportRefusedRequest(transport);
                     }
                 }});
         }
    }

    /**
     * The card's optional pick-up date/time (#5002). Clearing either is a valid choice and saves
     * as no pick-up, so a blank value raises nothing; checkDate.js's isValidDate/isValidTime
     * alerted on it, and quoted a regular expression instead of the entry. A non-blank value
     * that is not a real yyyy-mm-dd day / HH:MM time is named in the message and cleared, as
     * before, so it cannot be saved.
     */
    function checkPickupField(el, kind) {
        var result = kind === 'time' ? RxInputValidation.pickupTime(el.value) : RxInputValidation.pickupDate(el.value);
        el.value = result.value;
        if (!result.ok) {
            alert(RxInputValidation.format(kind === 'time' ? jsMsg.pickupTimeInvalid : jsMsg.pickupDateInvalid, result.value));
            el.value = '';
        }
    }

    /** Marks a card field whose value was refused and tells the prescriber how to correct it. */
    function reportInvalidProperty(el, message) {
        el._rxInvalidMessage = message;
        el.className = 'highlight';
        el.setAttribute('aria-invalid', 'true');
        alert(message);
    }

    /** A refused inline edit must be corrected before saving the older staged value. */
    function validateCardProperties() {
        // Enter or a programmatic Save can submit while this clinical text box still has focus.
        // Persist the edit through its dedicated POST before submitting the rest of the card.
        for (const input of document.querySelectorAll('#drugForm textarea[id^="siInput_"]')) {
            if (typeof input.defaultValue === 'string' && input.value !== input.defaultValue
                    && input.getAttribute('aria-invalid') !== 'true') updateProperty(input.id);
        }
        for (const input of document.querySelectorAll('#drugForm input[data-custom-note]')) {
            if (input.value !== (input._rxAcceptedName ?? input.defaultValue)) saveCustomName(input);
        }
        var calculating = document.querySelector('#drugForm [data-calculation-blocked]');
        if (calculating) {
            var status = calculating.querySelector('[data-calculation-status]');
            if (status && status.textContent) alert(status.textContent);
            return false;
        }
        // S5: Pause once when a calculation just cleared a shown quantity so the prescriber sees the notice before Save.
        for (const clearedCard of document.querySelectorAll('#drugForm [id^="set_"]')) {
            if (clearedCard._rxClearedQuantityAt && Date.now() - clearedCard._rxClearedQuantityAt < 1000) {
                delete clearedCard._rxClearedQuantityAt;
                var clearedQty = clearedCard.querySelector('input[id^="quantity_"]');
                if (clearedQty && !clearedQty.value.trim() && typeof clearedQty.focus === 'function') clearedQty.focus();
                return false;
            }
        }
        var invalid = document.querySelector('#drugForm [aria-invalid="true"]');
        if (invalid) {
            var message = invalid._rxInvalidMessage;
            if (!message) {
                var value = invalid.value;
                if (/^(minimum|maximum)_/.test(invalid.id) && !RxInputValidation.isDoseAmount(value, invalid.dataset.storedDose,
                        document.getElementById(invalid.id.replace(/^(minimum|maximum)/, bound => bound === 'minimum' ? 'maximum' : 'minimum'))?.dataset?.storedDose)) {
                    message = RxInputValidation.format(jsMsg.doseInvalid, value);
                } else if (/^duration_/.test(invalid.id) && !/^\d{0,9}$/.test((value || '').trim())) {
                    message = RxInputValidation.format(jsMsg.durationInvalid, value);
                } else if (/^repeats_/.test(invalid.id) && !/^\d{0,9}$/.test((value || '').trim())) {
                    message = RxInputValidation.format(jsMsg.repeatsInvalid, value);
                } else {
                    message = jsMsg.requestRefused;
                }
            }
            reportInvalidProperty(invalid, message);
            if (typeof invalid.focus === 'function') invalid.focus();
            return false;
        }
        if (typeof document.querySelectorAll === 'function') {
            var cards = document.querySelectorAll('#drugForm [id^="set_"]');
            for (var i = 0; i < cards.length; i++) {
                var failed = cards[i]._rxFailedPropertyEdits;
                if (failed && Object.keys(failed).length > 0) {
                    alert(jsMsg.requestRefused);
                    return false;
                }
            }
        }
        return true;
    }
    function finishDoseOnEnter(event, field) {
        if (event.key === 'Enter' && !event.isComposing) {
            event.preventDefault();
            field.blur();
        }
    }
    function lookNonEdittable(elementId){
        document.getElementById(elementId).className='';
    }
    function lookEdittable(elementId){
        document.getElementById(elementId).className='highlight';
    }
    function setPrn(randomId){
        var prnEl=document.getElementById('prn_'+randomId);
        var prnStr=prnEl.textContent.trim();
        var prnStyle=prnEl.style.textDecoration || getComputedStyle(prnEl).textDecoration;
        if(prnStr=='prn' || prnStr=='PRN'|| prnStr=='Prn'){
            if(prnStyle.match("line-through")!=null){
                prnEl.style.textDecoration='none';
                document.getElementById('prnVal_'+randomId).value=true;
            }else{
                prnEl.style.textDecoration='line-through';
                document.getElementById('prnVal_'+randomId).value=false;
            }
        }
    }

function saveCustomName(element) {
    if (!validateCustomName(element)) return;
    const cardId = element.id.substring('drugName_'.length);
    const card = document.getElementById('set_' + cardId);
    if (!card || card._rxCalculationConflict) return;
    if (card._rxCalculationPending) {
        card._rxPendingPropertyEdits = card._rxPendingPropertyEdits || {};
        card._rxPendingPropertyEdits[element.id] = () => saveCustomName(element);
        return;
    }
    if (element._rxAcceptedName === element.value) return;
    const acknowledgement = document.getElementById('calculationAck_' + cardId);
    const observed = Number.isInteger(card._rxObservedSequence) ? card._rxObservedSequence : -1;
    const sequence = Math.max(observed, Number(acknowledgement.value));
    const submittedName = element.value;
    const quantityAtSubmit = document.getElementById('quantity_' + cardId)?.value;
    const propertyVersions = Object.assign({}, card._rxPropertyVersions);
    const data = 'customName=' + encodeURIComponent(submittedName)
        + '&randomId=' + encodeURIComponent(cardId)
        + '&draftRevision=' + encodeURIComponent(document.getElementById('draftRevision_' + cardId)?.value || '')
        + '&calculationAck=' + encodeURIComponent(sequence);
    CarlosAjax.request(ctx + '/' + rxCardActionPath + '/writeScriptSaveCustomName', {method: 'post', synchronous: true, parameters: data,
        onFailure(transport) {
            element.setAttribute('aria-invalid', 'true');
            if (isStaleRxCalculationConflict(transport)) {
                card._rxCalculationConflict = true;
                showRxCalculationState(card, cardId);
            } else {
                reportRefusedRequest(transport);
            }
        },
        onSuccess(transport) {
            if (document.getElementById('set_' + cardId) !== card) return;
            let result;
            try {
                result = JSON.parse(transport.responseText);
            } catch {
                result = null;
            }
            const accepted = result?.calculationSequence;
            const medication = element.dataset.customNote !== 'true';
            if (!Number.isSafeInteger(accepted) || (accepted !== sequence && accepted !== sequence + 1)
                    || (medication && (!validRxCalculation(result, accepted) || typeof result.quantityNotice !== 'string'
                        || (result.calQuantity === '') !== (result.clearCalculatedQuantity === true)))) {
                element.setAttribute('aria-invalid', 'true');
                reportRefusedRequest(transport);
                return;
            }
            if (medication) {
                applyRxCalculation(card, cardId, result, {propertyVersions, quantityAtSubmit,
                    instructions: true, refreshPrice: true, rename: true});
            }
            element.removeAttribute('aria-invalid');
            element._rxAcceptedName = submittedName;
            card._rxObservedSequence = accepted;
            card._rxSequence = accepted;
            acknowledgement.value = String(accepted);
        }});
}
function validateCustomName(element) {
    const valid = Array.from(element.value).length <= 120 && !/^[Nn][Uu][Ll][Ll]$/.test(element.value.trim());
    if (valid) element.removeAttribute('aria-invalid');
    else element.setAttribute('aria-invalid', 'true');
    return valid;
}

function initRxDrugSearch({ setDrugSearchAlert, toDrugSearchItem, searchResultsHandler, unavailableMessage } = {}) {
    let drugSearchSequence = 0;
    let pendingDrugSearch = null;

    function cancelDrugSearch() {
        drugSearchSequence++;
        if (pendingDrugSearch) {
            pendingDrugSearch.abort();
            pendingDrugSearch = null;
        }
    }

    const drugSearchBox = jQuery("#searchString");
    function closePreviousDrugSuggestions() {
        cancelDrugSearch();
        drugSearchBox.autocomplete("close");
    }
    drugSearchBox.on("input", closePreviousDrugSuggestions);
    jQuery("#searchParamSet, #drugCategorySet").on("change", function () {
        closePreviousDrugSuggestions();
        drugSearchBox.autocomplete("search");
    });
    drugSearchBox.autocomplete({
        source: function (request, respond) {
            cancelDrugSearch();
            const sequence = drugSearchSequence;
            const parameters = jQuery("#searchParamSet").serialize()
                + "&query=" + encodeURIComponent(request.term.toUpperCase());
            const search = jQuery.ajax({
                url: ctx + "/" + rxCardActionPath + "/searchDrugSuggestions",
                type: "POST",
                timeout: 30000,
                data: parameters,
                dataType: "json",
                success: function (data) {
                    if (sequence !== drugSearchSequence) {
                        respond([]);
                        return;
                    }
                    if (!data || !Array.isArray(data.results) || !data.results.length
                            || data.results.some(item => !item || item.id == null)) {
                        setDrugSearchAlert(unavailableMessage);
                        respond([]);
                        return;
                    }
                    setDrugSearchAlert(null);
                    respond(jQuery.map(data.results, function (item) {
                        return toDrugSearchItem(item, request.term);
                    }));
                },
                error: function (xhr, status) {
                    respond([]);
                    if (sequence === drugSearchSequence && status !== "abort" && xhr.statusText !== "abort") {
                        setDrugSearchAlert(unavailableMessage);
                    }
                }
            });
            pendingDrugSearch = search;
            search.always(function () {
                if (pendingDrugSearch === search) pendingDrugSearch = null;
            });
        },
        delay: 400,
        minLength: 3,
        search: function (event, ui) {
            jQuery(ui).empty();
        },
        focus: function (event, ui) {
            event.preventDefault();
        },
        select: function (event, ui) {
            event.preventDefault();
            // The arrow keys can highlight the no-match note and Enter selects it, so refuse it here:
            // it stages nothing and keeps the typed text.
            if (ui.item.noMatch) {
                return;
            }
            searchResultsHandler(null, ui.item);
            jQuery('#searchString').val("");
        },
        open: function () {
            jQuery(this).removeClass("ui-corner-all").addClass("ui-corner-top");
            jQuery(this).autocomplete("widget").css({"width": (jQuery(this).width() + "px")});
            jQuery(".ui-autocomplete").css("z-index", 1000);
        },
        close: function () {
            jQuery(this).removeClass("ui-corner-top").addClass("ui-corner-all");
        }
    });
    return drugSearchBox;
}

    var resHidden2 = 0;
    function showHiddenRes(){
        var list = document.querySelectorAll('div.hiddenResource');
        if(resHidden2 == 0){
          list.forEach(function(el) { el.style.display = ''; });
          resHidden2 = 1;
          document.getElementById('showHiddenResWord').textContent='hide';
          var url = ctx + "/" + rxCardActionPath + "/ViewUpdateHiddenResources";
          var params="hiddenResources=&rand="+ Math.floor(Math.random()*10001);
          CarlosAjax.request(url, {method: 'post',parameters:params});
        }else{
            document.getElementById('showHiddenResWord').textContent='show';
            list.forEach(function(el) { el.style.display = 'none'; });
            resHidden2 = 0;
        }
    }
    var showOrHide=0;
    function showOrHideRes(hiddenRes){
        hiddenRes=hiddenRes.replace(/\{/g,"");
        hiddenRes=hiddenRes.replace(/\}/g,"");
        hiddenRes=hiddenRes.replace(/\s/g,"");
        var arr=hiddenRes.split(",");
        var numberOfHiddenResources=0;
        if(showOrHide==0){
            numberOfHiddenResources=0;
            for(var i=0;i<arr.length;i++){
                var element=arr[i];
                element=element.replace("mydrugref","");
                var elementArr=element.split("=");
                var resId=elementArr[0];
                var resUpdated=elementArr[1];
                var id=resId+"."+resUpdated;
                document.getElementById(id).style.display="";
                document.getElementById('show_'+id).style.display="none";
                document.getElementById('showHideWord').textContent='hide';

                showOrHide=1;
                numberOfHiddenResources++;
            }
        }else{
            numberOfHiddenResources=0
            for(var i=0;i<arr.length;i++){
                var element=arr[i];
                element=element.replace("mydrugref","");
                var elementArr=element.split("=");
                var resId=elementArr[0];
                var resUpdated=elementArr[1];
                var id=resId+"."+resUpdated;
                oscarLog("id="+id);
                document.getElementById(id).style.display="none";
                document.getElementById('show_'+id).style.display="";
                document.getElementById('showHideWord').textContent='show';
                showOrHide=0;
                numberOfHiddenResources++;
            }
        }
        document.getElementById('showHideNumber').textContent=numberOfHiddenResources;

    }
   // var totalHiddenResources=0;


    var addTextView=0;
    function showAddText(randId){
        var addTextId="addText_"+randId;
        var addTextWordId="addTextWord_"+randId;
        if(addTextView==0){
            document.getElementById(addTextId).style.display="";
            addTextView=1;
            document.getElementById(addTextWordId).textContent="less"
        }
        else{
            document.getElementById(addTextId).style.display="none";
            addTextView=0;
            document.getElementById(addTextWordId).textContent="more"
        }
    }

    function addLuCode(eleId,luCode){
        const instructions = document.getElementById(eleId);
        if (!instructions) return;
        instructions.value += " LU Code: " + luCode;
        // Append the annotation without recalculating a reviewed dose or dispense quantity.
        // updateProperty queues it behind any quantity change still awaiting acknowledgement.
        updateProperty(eleId);
    }

         function getRenalDosingInformation(divId,atcCode){
               var panel = document.getElementById(divId);
               if (!panel) return;
               var requestNumber = (panel.renalDosingRequest || 0) + 1;
               panel.renalDosingRequest = requestNumber;
               var url = ctx + "/" + rxCardActionPath + "/ViewRenalDosing";
               var ran_number=Math.round(Math.random()*1000000);
               var demoNo = (typeof window !== 'undefined' && window.RxPatientContext && window.RxPatientContext.demographicNo)
                   || (document.querySelector && document.querySelector('script[data-demographic-no]')?.dataset.demographicNo)
                   || '';
               var params = "demographicNo="+encodeURIComponent(demoNo)+"&atcCode="+encodeURIComponent(atcCode)+"&divId="+encodeURIComponent(divId)+"&rand="+ran_number;
               CarlosAjax.request(url, {method:'get',parameters:params,onComplete:function(transport) {
                   // A slow earlier response must not replace more recently requested guidance.
                   if (panel.renalDosingRequest === requestNumber && document.getElementById(divId) === panel) {
                       if (transport.status === 200 && transport.responseJSON
                               && transport.responseJSON.renalState === 'no-guidance') {
                           panel.innerHTML = '';
                           return;
                       }
                       var renderable = false;
                       if ((transport.status >= 200 && transport.status < 300) || transport.status === 400) {
                           var fragment = document.createElement('template');
                           fragment.innerHTML = transport.responseText || '';
                           renderable = !!fragment.content.querySelector('[data-renal-dosing-panel]');
                       }
                       if (renderable) {
                           panel.innerHTML = transport.responseText;
                       } else {
                           // Clear stale guidance, including on an initial failure, and keep a retry.
                           var unavailable = document.createElement('div');
                           unavailable.setAttribute('data-renal-dosing-unavailable', '');
                           var details = document.createElement('details');
                           details.open = true;
                           var summary = document.createElement('summary');
                           summary.textContent = rxCardMsgRenalUnavailable;
                           var heading = document.createElement('h3');
                           heading.textContent = 'Dosing Information ';
                           var small = document.createElement('small');
                           var refreshButton = document.createElement('button');
                           refreshButton.type = 'button';
                           refreshButton.className = 'btn btn-link';
                           refreshButton.textContent = 'Refresh';
                           refreshButton.addEventListener('click', function() {
                               getRenalDosingInformation(divId, atcCode);
                           });
                           small.appendChild(refreshButton);
                           heading.appendChild(small);
                           var output = document.createElement('output');
                           output.textContent = 'N/A';
                           details.appendChild(summary);
                           details.appendChild(heading);
                           details.appendChild(output);
                           unavailable.appendChild(details);
                           panel.replaceChildren(unavailable);
                       }
                   }
               }});
         }
         function getLUC(divId, randomId, din) {
             var panel = document.getElementById(divId);
             if (!panel) return;
             var url = ctx + "/" + rxCardActionPath + "/ViewLimitedUseCode";
             var params = "randomId=" + randomId + "&din=" + encodeURIComponent(din);
             CarlosAjax.updater({success: panel}, url, {
                 method: 'get',
                 parameters: params,
                 onSuccess: function (response) {
                     checkRxLookupFragment(panel, jsMsg.limitedUseLookupFailed, url, response);
                 },
                 onFailure: function (response) {
                     showRxLookupError(panel, jsMsg.limitedUseLookupFailed, response.status);
                 }
             });
         }

         function refreshDrugPrice(randomId, quantity) {
            var panel = document.getElementById('cost_' + randomId);
            if (!panel) return;
            if (/^[0-9]{8}$/.test(panel.dataset.din)) {
                getCost(panel.id, randomId, panel.dataset.din, quantity == null ? '' : quantity);
            } else {
                clearDrugPrice(panel.id);
            }
         }

         function clearDrugPrice(divId) {
            var costElement = document.getElementById(divId);
            if (!costElement) return null;
            var previousRequest = costElement._priceRequest;
            costElement._priceRequest = null;
            if (previousRequest) previousRequest.abort();
            costElement.textContent = '';
            return costElement;
         }

         function getCost(divId, randomId, din, qty) {
            var costElement = clearDrugPrice(divId);
            if (!costElement) return;
            var url = ctx + "/" + rxCardActionPath + "/ViewDrugPrice";
            var params = "randomId=" + randomId + "&din=" + encodeURIComponent(din) + "&qty=" + encodeURIComponent(qty);
            var request = CarlosAjax.updater({success: costElement}, url, {
                method: 'get',
                parameters: params,
                onSuccess: function (response) {
                    if (costElement._priceRequest !== request) {
                        response.responseText = null;
                        return;
                    }
                    checkRxLookupFragment(costElement, jsMsg.costLookupFailed, url, response);
                },
                onFailure: function (response) {
                    if (costElement._priceRequest === request) {
                        showRxLookupError(costElement, jsMsg.costLookupFailed, response.status);
                    }
                },
                onComplete: function () {
                    if (costElement._priceRequest === request) costElement._priceRequest = null;
                }
            });
            costElement._priceRequest = request;
         }

         function checkRxLookupFragment(panel, message, url, response) {
             // An expired session can return an HTTP 200 sign-in page. The updater
             // calls onSuccess before insertion, and skips a null response body.
             try {
                 var expected = new URL(url, window.location.href);
                 var actual = new URL(response.responseURL, window.location.href);
                 if (response.responseURL && actual.origin === expected.origin && actual.pathname === expected.pathname
                         && !/<(?:!doctype\s+html|html)\b/i.test(response.responseText || '')) return;
             } catch (invalidUrl) { /* An unrecognizable landing cannot confirm this lookup. */ }
             response.responseText = null;
             showRxLookupError(panel, message);
         }

         function showRxLookupError(panel, message, status) {
             var notice = document.createElement('span');
             notice.setAttribute('role', 'alert');
             notice.textContent = status > 0 ? message + ' (HTTP ' + status + ')' : message;
             panel.replaceChildren(notice);
         }

         function validateRxDate() {
            var x = true;
             jQuery('input[name^="rxDate_"]:enabled').each(function(){
                 var str1  = jQuery(this).val();

                 var dt = str1.split("-");
                 if (dt.length>3) {
                    jQuery(this).focus();
                     alert(jsMsg.startDateWrongFormat);
                     x = false;
                     return;
                 }

                 var dt1=1, mon1=0, yr1=parseInt(dt[0],10);
                 if (isNaN(yr1) || yr1<0 || yr1>9999) {
                    jQuery(this).focus();
                     alert(jsMsg.startDateInvalidYear);
                     x = false;
                     return;
                 }
                 if (dt.length>1) {
                    mon1 = parseInt(dt[1],10)-1;
                    if (isNaN(mon1) || mon1<0 || mon1>11) {
                        jQuery(this).focus();
                        alert(jsMsg.startDateInvalidMonth);
                         x = false;
                         return;
                    }
                 }
                 if (dt.length>2) {
                    dt1 = parseInt(dt[2],10);
                     if (isNaN(dt1) || dt1<1 || dt1>31) {
                        jQuery(this).focus();
                         alert(jsMsg.startDateInvalidDay);
                         x = false;
                         return;
                     }
                 }
                 if (dt.length === 3 && !RxInputValidation.fullDateIsReal(str1)) {
                     jQuery(this).focus();
                     alert(RxInputValidation.format(jsMsg.dateNotOnCalendar, str1));
                     x = false;
                     return;
                 }
                 var date1 = new Date(yr1, mon1, dt1);
                 var now  = new Date();

                 if(date1 > now) {
                    jQuery(this).focus();
                     alert(jsMsg.startDateFuture + ' (' + str1 +')');
                     x = false;
                     return;
                }
             });
             return x;
         }

    function validateWrittenDate() {
        var x = true;
        jQuery('input[name^="writtenDate_"]').each(function(){
            var str1  = jQuery(this).val();

            var dt = str1.split("-");
            if (dt.length>3) {
                jQuery(this).focus();
                alert(jsMsg.writtenDateWrongFormat);
                x = false;
                return;
            }

            var dt1=1, mon1=0, yr1=parseInt(dt[0],10);
            if (isNaN(yr1) || yr1<0 || yr1>9999) {
                jQuery(this).focus();
                alert(jsMsg.writtenDateInvalidYear);
                x = false;
                return;
            }
            if (dt.length>1) {
                mon1 = parseInt(dt[1],10)-1;
                if (isNaN(mon1) || mon1<0 || mon1>11) {
                    jQuery(this).focus();
                    alert(jsMsg.writtenDateInvalidMonth);
                    x = false;
                    return;
                }
            }
            if (dt.length>2) {
                dt1 = parseInt(dt[2],10);
                if (isNaN(dt1) || dt1<1 || dt1>31) {
                    jQuery(this).focus();
                    alert(jsMsg.writtenDateInvalidDay);
                    x = false;
                    return;
                }
                // The day-range check let 2026-02-31 through; the save then stored 2026-03-03,
                // a date the prescriber never entered (#5003). Refuse it and keep the card.
                if (!RxInputValidation.fullDateIsReal(str1)) {
                    jQuery(this).focus();
                    alert(RxInputValidation.format(jsMsg.dateNotOnCalendar, str1));
                    x = false;
                    return;
                }
            }
            var date1 = new Date(yr1, mon1, dt1);
            var now  = new Date();

            if(date1 > now) {
                jQuery(this).focus();
                alert(jsMsg.writtenDateFuture + ' (' + str1 +')');
                x = false;
                return;
            }
        });
        return x;
    }

    function updateSaveAllDrugsPrintContinue(){
        if (!validateCardProperties()) return false;
        if(!validateWrittenDate()) {
            return false;
        }
        if(!validateRxDate()) {
            return false;
        }

        if (typeof checkMedTerm === 'function' && !checkMedTerm()) {
            return false;
        }
        setPharmacyId();
        // The search box is not prescription data; submitting it again can trigger
        // WAF signatures even though the staged drug's name has a prose exclusion.
        var saveFields = new FormData(document.getElementById('drugForm'));
        saveFields.delete('searchString');
        var data=new URLSearchParams(saveFields).toString();
        var url= ctx + "/" + rxCardActionPath + "/writeScriptSaveAllDrugs?rand="+ Math.floor(Math.random()*10001);
        CarlosAjax.request(url,
        {method: 'post',postBody:data,synchronous:true,
          requestHeaders: { 'Accept': 'application/json' },
            onSuccess:function(transport){
                const hasDrugs = jQuery("[id^='drugName_']").length > 0;
                if (hasDrugs) {
                    openSavedPrescriptionPreview(transport);
                } else {
                    alert(jsMsg.pleaseAddDrugFirst);
                }
            },
            // The server refuses (409) a save that does not name an open Rx window's patient, e.g.
            // after the session's per-patient state was dropped. Say so: failing silently leaves
            // the prescriber believing the prescription was saved (#3875).
            onFailure: reportRefusedSave});
        return false;
    }

    function updateSaveAllDrugsContinue(){
        if (!validateCardProperties()) return false;
        if(!validateWrittenDate()) {
            return false;
        }
        if(!validateRxDate()) {
            return false;
        }

        if (typeof checkMedTerm === 'function' && !checkMedTerm()) {
            return false;
        }
        setPharmacyId();
        // The search box is not prescription data; submitting it again can trigger
        // WAF signatures even though the staged drug's name has a prose exclusion.
        var saveFields = new FormData(document.getElementById('drugForm'));
        saveFields.delete('searchString');
        var data=new URLSearchParams(saveFields).toString() + '&clearSaved=true';
        var url= ctx + "/" + rxCardActionPath + "/writeScriptSaveAllDrugs?rand="+ Math.floor(Math.random()*10001);
        CarlosAjax.request(url,
        {method: 'post',postBody:data,synchronous:true,
            requestHeaders: { 'Accept': 'application/json' },
            onSuccess:function(transport){
                // The save removes its persisted cards while holding the workspace lock. A
                // separate clearStash request could delete a draft staged by another window.
                var saved;
                try { saved = JSON.parse(transport.responseText); } catch (error) { saved = null; }
                if (!saved || !/^[1-9]\d*$/.test(String(saved.scriptId))) {
                    reportRefusedSave(transport);
                    return;
                }
                rxSaveNeedsReconciliation = false;
                refreshDrugProfile();
                clearStashDisplay();
            },
            onFailure: reportRefusedSave});
        return false;
    }

    /**
     * Error codes updateSaveAllDrugs sends with a 5xx status only when it refuses a save before
     * writing anything. Any other 5xx may follow a commit (#5686).
     */
    var RX_SAVE_PRE_WRITE_ERRORS = ['RX_DRAFT_VALIDATION_FAILED'];
    var rxSaveNeedsReconciliation = false;
    /**
     * Set once this page shows cards whose rendered versions the server has consumed and will not
     * give back: an earlier version of them was saved, or their save cannot be settled from here.
     * Nothing this page sends for those cards can succeed any more.
     */
    var rxPageNeedsReopen = false;

    /**
     * Shows the standing recovery notice: what happened and the way on. An alert alone left the
     * page where every further Save or Remove was refused, with a manual reload the only way out.
     *
     * @param {string} message the translated explanation
     * @param {(string|number)} [scriptId] a prescription this page saved, offered for printing
     */
    function showRxRecoveryNotice(message, scriptId) {
        if (typeof document === 'undefined') return;
        var notice = document.getElementById('rxRecoveryNotice');
        if (!notice) return;
        document.getElementById('rxRecoveryMessage').textContent = message;
        var openSaved = document.getElementById('rxRecoveryOpenSaved');
        var canOpen = /^[1-9]\d*$/.test(String(scriptId));
        // Offered, never opened unasked: opening for print can sign the prescription.
        openSaved.onclick = canOpen ? function () { popForm2(scriptId, true); } : null;
        openSaved.style.display = canOpen ? '' : 'none';
        notice.style.display = '';
    }

    /**
     * Brings the page in line with a save the server confirms it already stored unchanged, as the
     * lost reply would have. Cards the server still keeps staged (Save And Print keeps them for
     * correction) take their acknowledged versions, so they can be saved or removed again; any
     * other spent cards leave the page. Nothing unsaved is lost: the server answers "already saved"
     * only when this page posted exactly what was stored.
     *
     * @param {Object} saved the RX_ALREADY_SAVED answer: scriptId and, optionally, draftRevisions
     */
    function acknowledgeSavedCards(saved) {
        if (typeof document === 'undefined') return;
        var form = document.getElementById('drugForm');
        var revisions = saved && saved.draftRevisions ? saved.draftRevisions : {};
        var keys = Object.keys(revisions).filter(function (key) { return /^[0-9]+$/.test(key); });
        if (form && keys.length) {
            keys.forEach(function (key) {
                var field = form.elements.namedItem('draftRevision_' + key);
                if (field) field.value = revisions[key];
                var acknowledgement = document.getElementById('calculationAck_' + key);
                if (acknowledgement) acknowledgement.value = '0';
                var card = document.getElementById('set_' + key);
                if (card) {
                    card._rxSequence = 0;
                    card._rxObservedSequence = 0;
                    if (card.dataset) card.dataset.calculationSequence = '0';
                }
            });
        } else {
            clearStashDisplay();
        }
        showRxRecoveryNotice(jsMsg.alreadySaved, saved ? saved.scriptId : null);
    }

    /**
     * Whether a save the server did not confirm may still have committed (#5686). Only a refusal
     * proves nothing was written, so only a refusal may be reported as NOT saved:
     * - a 4xx: the controller, a filter (login, CSRFGuard, method guard), the WAF or the proxy
     *   refused the request before anything was written;
     * - a 5xx naming one of RX_SAVE_PRE_WRITE_ERRORS;
     * - a 2xx from another page: a login or facility-selection redirect, followed by the XHR,
     *   means the request never reached the controller that saves.
     * Everything else may follow a commit, and a retry can then issue a duplicate prescription:
     * no response at all (status 0: a lost or aborted reply, a timeout, a network failure), any
     * other 5xx (the controller can fail after its transaction commits, and a proxy can time out
     * while Tomcat completes the save) and a 2xx from the save without the saved script id.
     *
     * @param {Object} transport the CarlosAjax transport of the request, or nothing
     * @return {boolean} true when the prescriber must check the medication profile before retrying
     */
    function isUncertainSaveOutcome(transport) {
        var status = transport ? Number(transport.status) : 0;
        if (!(status > 0)) return true;
        if (status >= 400 && status < 500) return false;
        if (status >= 500) {
            var error = transport.responseJSON ? transport.responseJSON.error : null;
            return RX_SAVE_PRE_WRITE_ERRORS.indexOf(error) === -1;
        }
        var landed = String(transport.responseURL || '').split(/[?#]/)[0];
        return !(status < 300 && landed && !landed.endsWith('/' + rxCardActionPath + '/writeScriptSaveAllDrugs'));
    }

    /**
     * Tells the prescriber a save was not confirmed. A definite refusal says the prescription was
     * NOT saved: the save answers 409 when the request does not name the patient of an
     * open Rx window (per-patient Rx state, #3875). An outcome that may follow a commit says so
     * instead and reloads the medication profile to check against (#5686).
     *
     * @param {Object} transport the CarlosAjax transport of the failed or unconfirmed request
     */
    function reportRefusedSave(transport) {
        if (transport && transport.responseJSON && transport.responseJSON.error === 'RX_DRAFT_REVIEW_REQUIRED') {
            rxSaveNeedsReconciliation = false;
            alert(rxCardMsgDraftReviewRequired);
            reopenRxPage(true);
        } else if (transport && transport.responseJSON
                && /^RX_(ALREADY_SAVED|SAVED_EARLIER_VERSION)$/.test(transport.responseJSON.error)) {
            // The draft these cards were rendered from is saved, so the outcome is known. Whether
            // this request is that save again or an edit of it is the server's call, from what was
            // posted: an edit is neither "already saved" (it is not) nor "may be saved".
            var editedSinceSaved = transport.responseJSON.error === 'RX_SAVED_EARLIER_VERSION';
            alert(editedSinceSaved ? jsMsg.earlierVersionSaved : jsMsg.alreadySaved);
            rxSaveNeedsReconciliation = false;
            if (typeof retireSavedRenewals === 'function') retireSavedRenewals();
            refreshDrugProfile();
            if (editedSinceSaved) {
                // The edited cards stay on screen to read from; they cannot be saved from here.
                rxPageNeedsReopen = true;
                showRxRecoveryNotice(jsMsg.earlierVersionSaved);
            } else {
                acknowledgeSavedCards(transport.responseJSON);
            }
        } else if (rxSaveNeedsReconciliation) {
            // A later CSRF/login/stale refusal cannot establish the outcome of the earlier attempt.
            alert(jsMsg.saveUncertain);
            refreshDrugProfile();
            // A conflict on top of it means the server no longer accepts these cards from here.
            if (transport && transport.status === 409) showRxRecoveryNotice(jsMsg.reopenToContinue);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'RX_SOURCE_CHANGED') {
            alert(jsMsg.sourceChanged);
            refreshDrugProfile();
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'RX_SAVE_OUTCOME_UNKNOWN') {
            // The server holds these cards locked under versions this page was never given.
            rxSaveNeedsReconciliation = true;
            rxPageNeedsReopen = true;
            alert(jsMsg.saveUncertain);
            refreshDrugProfile();
            showRxRecoveryNotice(jsMsg.reopenToContinue);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INCOMPLETE_RX_SAVE') {
            alert(jsMsg.saveIncomplete);
        } else if (transport && transport.status === 409 && transport.responseJSON
                && transport.responseJSON.error === 'STALE_RX_STASH') {
            alert(jsMsg.staleDraft);
        } else if (transport && transport.status === 409) {
            var dispensing = typeof transport.getResponseHeader === 'function'
                && transport.getResponseHeader('X-Carlos-Rx-Review') === 'dispensing';
            alert(dispensing ? jsMsg.dispensingReviewRequired : jsMsg.saveRefused);
        } else if (transport && transport.responseJSON && /^INVALID_RX_PICKUP_(DATE|TIME)$/.test(transport.responseJSON.error)) {
            var kind = transport.responseJSON.error === 'INVALID_RX_PICKUP_TIME' ? 'time' : 'date';
            var badPickup = jQuery('input[name^="' + (kind === 'time' ? 'pickupTime_' : 'pickupDate_') + '"]').filter(function () {
                return !(kind === 'time' ? RxInputValidation.pickupTime(this.value) : RxInputValidation.pickupDate(this.value)).ok;
            }).first();
            alert(RxInputValidation.format(kind === 'time' ? jsMsg.pickupTimeInvalid : jsMsg.pickupDateInvalid,
                badPickup.length ? badPickup.val() : ''));
            if (badPickup.length) badPickup.focus();
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_RX_DOSE_RANGE') {
            alert(jsMsg.doseRangeInvalid);
        } else if (transport?.responseJSON?.error === 'AMBIGUOUS_RX_DIRECTIONS') {
            alert(transport.responseJSON.message);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_RX_DRAFT') {
            alert(jsMsg.invalidDraft);
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_FAVORITE_END_DATE') {
            var cardId = transport.responseJSON.cardId;
            var courseEnd = document.getElementById('favoriteCourseEnd_' + cardId);
            var endDate = document.getElementById('favoriteEndDate_' + cardId);
            if (courseEnd) courseEnd.hidden = false;
            alert(jsMsg.favoriteCourseEndDate);
            if (endDate) endDate.focus();
        } else if (transport && transport.responseJSON && transport.responseJSON.error === 'INVALID_RX_DATE') {
            // The server refused a written/start date that is not a real day (#5003); the cards
            // stay staged, so point at the field to correct.
            var badDate = jQuery('input[name^="writtenDate_"], input[name^="rxDate_"]').filter(function () {
                return !RxInputValidation.fullDateIsReal(this.value);
            }).first();
            alert(RxInputValidation.format(jsMsg.dateNotOnCalendar, badDate.length ? badDate.val() : ''));
            if (badDate.length) badDate.focus();
        } else if (isUncertainSaveOutcome(transport)) {
            // The staged cards stay as they are: an unsaved draft must survive, and the server
            // refuses a replay of cards a committed save consumed. The profile is reloaded after
            // the alert, which blocks the page, so it shows what the server now holds.
            var status = transport ? Number(transport.status) : 0;
            rxSaveNeedsReconciliation = true;
            alert(jsMsg.saveUncertain + (status > 0 ? ' (HTTP ' + status + ')' : ''));
            refreshDrugProfile();
        } else {
            alert(jsMsg.saveRefused + ' (HTTP ' + (transport ? transport.status : '?') + ')');
        }
    }

    /**
    * Gets the selected preferred pharmacy id and then sets it into the
    * rxPharmacyId hidden input for submission with each drug in
    * a prescription.
    */
    function setPharmacyId() {
        var selectedPharmacy = jQuery("#Calcs option:selected").val();
        var selectedPharmacyId = "";
        if(selectedPharmacy) {
            selectedPharmacyId = JSON.parse(selectedPharmacy).id;
        }
        jQuery("#rxPharmacyId").val(selectedPharmacyId);
    }

function checkEnterSendRx(){
        popupRxSearchWindow();
        return false;
}

/**
 * Restores server-computed policy warnings on a re-rendered card without reparsing directions.
 *
 * @param {HTMLElement|null} card the card fieldset carrying data-restored-policy
 */
function restoreRxCardPolicy(card) {
    if (!card || !card.dataset || !card.dataset.restoredPolicy) return;
    const row = card.id.slice('set_'.length);
    card._rxPolicy = [card.dataset.restoredPolicy];
    showRxCalculationState(card, row);
}
