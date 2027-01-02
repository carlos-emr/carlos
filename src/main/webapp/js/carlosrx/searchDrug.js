/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for WEB-INF/jsp/carlosrx/SearchDrug.jsp without inline scripts,
 * event-handler attributes, or javascript: URLs.
 */
(function () {
    'use strict';

    var configEl = document.getElementById('rxSearchDrugConfig');
    if (!configEl) {
        return;
    }
    var config;
    try {
        config = JSON.parse(configEl.dataset.config || '{}');
    } catch (_err) {
        return;
    }

    if (config.rxEnhanceClose) {
        if (window.opener) {
            window.opener.location = window.opener.location;
        }
        window.close();
        return;
    }

    var ds = configEl.dataset;
    var ctx = config.ctx || '';
    var demoNo = String(config.demographicNo || '');
    var selectedReRxIDs = new Set();
    var jsMsg = {
        favoriteNameTooLong: ds.msgFavoriteNameTooLong || '',
        profileLoadFailed: ds.msgProfileLoadFailed || '',
        favoriteLoadFailed: ds.msgFavoriteLoadFailed || '',
        favoriteRefreshFailed: ds.msgFavoriteRefreshFailed || '',
        drugSearchNoMatch: ds.msgDrugSearchNoMatch || '',
        handlerNotRemoved: ds.msgHandlerNotRemoved || '',
        confirmMedRecComplete: ds.msgConfirmMedRecComplete || '',
        medRecCompleted: ds.msgMedRecCompleted || '',
        customFormConflict: ds.msgCustomFormConflict || '',
        confirmChangeDrugName: ds.msgConfirmChangeDrugName || '',
        confirmDeletePrescriptions: ds.msgConfirmDeletePrescriptions || '',
        confirmCustomNote: ds.msgConfirmCustomNote || '',
        confirmCustomDrug: ds.msgConfirmCustomDrug || '',
        startDateWrongFormat: ds.msgStartDateWrongFormat || '',
        startDateInvalidYear: ds.msgStartDateInvalidYear || '',
        startDateInvalidMonth: ds.msgStartDateInvalidMonth || '',
        startDateInvalidDay: ds.msgStartDateInvalidDay || '',
        startDateFuture: ds.msgStartDateFuture || '',
        writtenDateWrongFormat: ds.msgWrittenDateWrongFormat || '',
        writtenDateInvalidYear: ds.msgWrittenDateInvalidYear || '',
        writtenDateInvalidMonth: ds.msgWrittenDateInvalidMonth || '',
        writtenDateInvalidDay: ds.msgWrittenDateInvalidDay || '',
        writtenDateFuture: ds.msgWrittenDateFuture || '',
        pleaseAddDrugFirst: ds.msgPleaseAddDrugFirst || '',
        reviewDrugSpecifyTerm: ds.msgReviewDrugSpecifyTerm || '',
        unstagedReRxSingle: ds.msgUnstagedReRxSingle || '',
        unstagedReRxMultiple: ds.msgUnstagedReRxMultiple || '',
        saveWarning: ds.msgSaveWarning || '',
        savePrompt: ds.msgSavePrompt || '',
        saveRefused: ds.msgSaveRefused || '',
        reorderStaged: ds.msgReorderStaged || '',
        sourceChanged: ds.msgSourceChanged || '',
        leaveDraft: ds.msgLeaveDraft || '',
        longTermConflict: ds.msgLongTermConflict || '',
        alreadySaved: ds.msgAlreadySaved || '',
        earlierVersionSaved: ds.msgEarlierVersionSaved || '',
        reopenToContinue: ds.msgReopenToContinue || '',
        saveIncomplete: ds.msgSaveIncomplete || '',
        saveUncertain: ds.msgSaveUncertain || '',
        discontinueFailed: ds.msgDiscontinueFailed || '',
        staleDraft: ds.msgStaleDraft || '',
        removeRefused: ds.msgRemoveRefused || '',
        requestRefused: ds.msgRequestRefused || '',
        dispensingReviewRequired: ds.msgDispensingReviewRequired || '',
        favoriteCourseEndDate: ds.msgFavoriteCourseEndDate || '',
        omittedOrder: ds.msgOmittedOrder || '',
        cdsReviewRequired: ds.msgCdsReviewRequired || '',
        limitedUseLookupFailed: ds.msgLimitedUseLookupFailed || '',
        costLookupFailed: ds.msgCostLookupFailed || '',
        quantityUpdateFailed: ds.msgQuantityUpdateFailed || '',
        deleteRefused: ds.msgDeleteRefused || '',
        previewUnavailable: ds.msgPreviewUnavailable || '',
        dateNotOnCalendar: ds.msgDateNotOnCalendar || '',
        pickupDateInvalid: ds.msgPickupDateInvalid || '',
        pickupTimeInvalid: ds.msgPickupTimeInvalid || '',
        doseInvalid: ds.msgDoseInvalid || '',
        doseRangeInvalid: ds.msgDoseRangeInvalid || '',
        invalidDraft: ds.msgInvalidDraft || '',
        durationInvalid: ds.msgDurationInvalid || '',
        repeatsInvalid: ds.msgRepeatsInvalid || ''
    };

    window.ctx = ctx;
    window.selectedReRxIDs = selectedReRxIDs;
    window.jsMsg = jsMsg;
    window.counterRx = 0;

    function beginInsertedCards() {
        var stage = document.getElementById('rxText');
        if (stage && window.carlosPage && typeof window.carlosPage.begin === 'function') {
            window.carlosPage.begin(stage);
        }
    }

    function confirmLeavingDraft() {
        return (!selectedReRxIDs.size && !document.querySelector('#rxText fieldset.rx-card')) ||
            window.confirm(jsMsg.leaveDraft);
    }

    function confirmDraftNavigation(event) {
        if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
            return;
        }
        var link = event.target.closest('a[href]');
        if (!link || (link.target && link.target !== '_self') || !/^https?:$/.test(link.protocol) ||
                link.getAttribute('href').startsWith('#')) {
            return;
        }
        if (!confirmLeavingDraft()) {
            event.preventDefault();
        }
    }
    document.addEventListener('click', confirmDraftNavigation);

    function saveLinks(randNumber) {
        ['method_', 'route_', 'frequency_', 'minimum_', 'maximum_', 'duration_', 'durationUnit_'].forEach(function (prefix) {
            var id = prefix + randNumber;
            if (typeof window.lookNonEdittable === 'function') {
                window.lookNonEdittable(id);
            }
            if (typeof window.updateProperty === 'function') {
                window.updateProperty(id);
            }
        });
    }

    function onPrint(cfgPage) {
        var docF = document.getElementById('printFormDD');
        docF.action = ctx + '/form/createpdf?__title=Rx&__cfgfile=' + cfgPage + '&__template=a6blank';
        docF.target = '_blank';
        docF.submit();
        return true;
    }

    function buildRoute() {
        window.pickRoute = '';
    }

    function popupRxSearchWindow() {
        var winX = document.all ? window.screenLeft : window.screenX;
        var winY = document.all ? window.screenTop : window.screenY;
        var url = ctx + '/carlosrx/searchDrug?rx2=true&demographicNo=' + demoNo +
            '&searchString=' + encodeURIComponent(document.getElementById('searchString').value);
        window.popup2(600, 800, winY + 70, winX + 110, url, 'carlosRxSearch' + demoNo);
    }

    function popupRxReasonWindow(demographic, id) {
        var winX = document.all ? window.screenLeft : window.screenX;
        var winY = document.all ? window.screenTop : window.screenY;
        var url = ctx + '/carlosrx/RxReason?demographicNo=' + demographic + '&drugId=' + encodeURIComponent(id);
        window.popup2(575, 650, winY + 70, winX + 110, url, 'carlosRxReason' + demoNo);
    }

    function sortablesInit() {
        if (!document.getElementsByTagName) {
            return;
        }
        var tbls = document.getElementsByTagName('table');
        for (var ti = 0; ti < tbls.length; ti++) {
            var thisTbl = tbls[ti];
            if (((' ' + thisTbl.className + ' ').indexOf('sortable') !== -1) && thisTbl.id) {
                tsMakeSortable(thisTbl);
            }
        }
    }

    function tsMakeSortable(table) {
        if (!table.rows || table.rows.length === 0) {
            return;
        }
        var firstRow = table.rows[0];
        if (!firstRow) {
            return;
        }
        for (var i = 0; i < firstRow.cells.length; i++) {
            (function (colIndex) {
                var cell = firstRow.cells[colIndex];
                if (cell.classList.contains('rx-action') || cell.querySelector('.sortheader')) {
                    return;
                }
                var txt = tsGetInnerText(cell);
                var link = document.createElement('a');
                link.href = '#';
                link.className = 'sortheader';
                link.addEventListener('click', function (event) {
                    event.preventDefault();
                    tsResortTable(link, colIndex);
                });
                link.textContent = txt;
                var span = document.createElement('span');
                span.className = 'sortarrow';
                link.appendChild(span);
                cell.textContent = '';
                cell.appendChild(link);
            }(i));
        }
    }

    function tsGetInnerText(el) {
        if (typeof el === 'string' || typeof el === 'undefined') {
            return el;
        }
        if (el.innerText) {
            return el.innerText;
        }
        var str = '';
        for (var i = 0; i < el.childNodes.length; i++) {
            var node = el.childNodes[i];
            if (node.nodeType === 1) {
                str += tsGetInnerText(node);
            } else if (node.nodeType === 3) {
                str += node.nodeValue;
            }
        }
        return str;
    }

    function profileComparator(column, numeric, descending) {
        var text = function (row) {
            return tsGetInnerText(row.cells[column]).trim().toLowerCase();
        };
        return function (a, b) {
            var left = text(a);
            var right = text(b);
            var direction = descending ? -1 : 1;
            if (!numeric) {
                return direction * left.localeCompare(right);
            }
            var x = Number.parseFloat(left);
            var y = Number.parseFloat(right);
            if (Number.isNaN(x) || Number.isNaN(y)) {
                return Number.isNaN(x) - Number.isNaN(y);
            }
            return direction * (x - y);
        };
    }

    function getParent(el, pTagName) {
        if (el == null) {
            return null;
        }
        if (el.nodeType === 1 && el.tagName.toLowerCase() === pTagName.toLowerCase()) {
            return el;
        }
        return getParent(el.parentNode, pTagName);
    }

    function tsResortTable(lnk, clid) {
        var span;
        for (var ci = 0; ci < lnk.childNodes.length; ci++) {
            if (lnk.childNodes[ci].tagName && lnk.childNodes[ci].tagName.toLowerCase() === 'span') {
                span = lnk.childNodes[ci];
            }
        }
        var td = lnk.parentNode;
        var table = getParent(td, 'TABLE');
        if (table.rows.length <= 1) {
            return;
        }
        var descending = span.getAttribute('sortdir') === 'down';
        var newRows = Array.from(table.rows).slice(1);
        newRows.sort(profileComparator(clid, td.dataset.sort === 'number', descending));
        span.setAttribute('sortdir', descending ? 'up' : 'down');
        for (var i = 0; i < newRows.length; i++) {
            if (!newRows[i].className || newRows[i].className.indexOf('sortbottom') === -1) {
                table.tBodies[0].appendChild(newRows[i]);
            }
        }
        for (var j = 0; j < newRows.length; j++) {
            if (newRows[j].className && newRows[j].className.indexOf('sortbottom') !== -1) {
                table.tBodies[0].appendChild(newRows[j]);
            }
        }
        var allspans = document.getElementsByTagName('span');
        for (var k = 0; k < allspans.length; k++) {
            if (allspans[k].className === 'sortarrow' && getParent(allspans[k], 'table') === getParent(lnk, 'table')) {
                allspans[k].textContent = '';
            }
        }
        span.textContent = descending ? '\u00a0\u00a0\u2191' : '\u00a0\u00a0\u2193';
    }

    function addEvent(elm, evType, fn, useCapture) {
        if (elm.addEventListener) {
            elm.addEventListener(evType, fn, useCapture);
            return true;
        }
        if (elm.attachEvent) {
            return elm.attachEvent('on' + evType, fn);
        }
        window.alert(jsMsg.handlerNotRemoved);
    }

    function checkFav() {
        var url = new URL(window.location.href);
        if (url.searchParams.get('usefav') !== 'true') {
            return;
        }
        var id = url.searchParams.get('favid');
        url.searchParams.delete('usefav');
        url.searchParams.delete('favid');
        window.history.replaceState(window.history.state, '', url.href);
        if (/^[1-9]\d*$/.test(id)) {
            useFav2(id);
        }
    }

    function renderRxStage() {
        document.getElementById('rxText').style.display = '';
        document.getElementById('prescriptionStageSet').style.display = '';
    }

    function moveDrug(direction, drugId, swapDrugId, demographicNo) {
        window.CarlosAjax.request(ctx + '/carlosrx/reorderDrug', {
            method: 'post',
            parameters: {direction: direction, drugId: drugId, swapDrugId: swapDrugId, demographicNo: demographicNo},
            onSuccess: function (transport) {
                if (transport.responseText && transport.responseText.trim() === 'ok') {
                    refreshDrugProfile();
                } else {
                    reportRefusedRequest(transport);
                }
            },
            onFailure: reportRefusedRequest
        });
    }

    function showPreviousPrints(scriptNo) {
        window.popupWindow(720, 1080, ctx + '/carlosrx/ViewShowPreviousPrints?scriptNo=' + scriptNo, 'carlosPreviousPrints' + demoNo);
    }

    function cngClass(obj) {
        var previous = document.querySelector('#rxViews [aria-current="true"]');
        if (previous) {
            previous.removeAttribute('aria-current');
        }
        obj.setAttribute('aria-current', 'true');
    }

    function toggleStartDateUnknown(rand) {
        var cb = document.getElementById('startDateUnknown_' + rand);
        var txt = document.getElementById('rxDate_' + rand);
        if (cb.checked) {
            txt.disabled = true;
            txt.value = config.today || '';
        } else {
            txt.disabled = false;
        }
    }

    function completeMedRec() {
        if (window.confirm(jsMsg.confirmMedRecComplete)) {
            window.CarlosAjax.request(ctx + '/carlosrx/ViewCompleteMedRec', {
                method: 'post',
                parameters: 'demographicNo=' + demoNo,
                onSuccess: function () {
                    window.alert(jsMsg.medRecCompleted);
                }
            });
        }
    }

    function stagedRenewals() {
        var ids = new Set();
        document.querySelectorAll('#rxText fieldset[data-drug-ref-id]').forEach(function (card) {
            var id = Number(card.dataset.drugRefId);
            if (id > 0) {
                ids.add(id);
            }
        });
        return ids;
    }

    function retireSavedRenewals() {
        document.querySelectorAll('#rxText fieldset[data-drug-ref-id]').forEach(function (card) {
            card.dataset.drugRefId = '0';
        });
    }

    function printDrugProfile() {
        var ids = new Set(Array.from(selectedReRxIDs).concat(Array.from(stagedRenewals())));
        var query = ids.size ? '?ids=' + Array.from(ids).join(',') : '';
        window.popupWindow(720, 1080, ctx + '/carlosrx/ViewPrintDrugProfile2' + query, 'carlosPrintProfile' + demoNo);
    }

    function changeLt(element, drugId) {
        if (!window.confirm(ds.msgChangeLongTermConfirm || '')) {
            checkboxRevertStatus(element);
            return;
        }
        var data = 'ltDrugId=' + encodeURIComponent(drugId) + '&isLongTerm=' + element.checked +
            '&originalVersion=' + encodeURIComponent(element.dataset.version) + '&rand=' + Math.floor(Math.random() * 10001);
        changeProfile(ctx + '/carlosrx/updateLongTermStatus', {
            method: 'post',
            parameters: data,
            onSuccess: function (transport) {
                var json;
                try {
                    json = JSON.parse(transport.responseText);
                } catch (_e) {
                    checkboxRevertStatus(element);
                    reportRefusedRequest(transport);
                    return;
                }
                if (json && (json.success === 'true' || json.success === true)) {
                    refreshAfterProfileChange(element.dataset.imported === 'true' ? undefined : drugId);
                } else {
                    checkboxRevertStatus(element);
                    if (json && json.error === 'TREATMENT_TYPE_REQUIRES_REVIEW') {
                        window.alert(ds.msgReviewTreatmentType || '');
                    } else {
                        reportRefusedRequest(transport);
                    }
                }
            },
            onFailure: function (transport) {
                checkboxRevertStatus(element);
                if (transport && transport.status === 409) {
                    refreshAfterProfileChange();
                    window.alert(jsMsg.longTermConflict);
                } else {
                    reportRefusedRequest(transport);
                }
            }
        });
    }

    function checkboxRevertStatus(checkbox) {
        window.setTimeout(function () {
            checkbox.checked = !checkbox.checked;
        }, 500);
    }

    function checkReRxLongTerm() {
        var url = new URL(window.location.href);
        if (url.searchParams.get('ltm') !== 'true') {
            return;
        }
        url.searchParams.delete('ltm');
        window.history.replaceState(window.history.state, '', url.href);
        rePrescribeLongTerm();
    }

    function changeContainerHeight() {
        var ss = document.getElementById('searchString').value.trim();
        document.getElementById('autocomplete_choices').style.height = ss.length === 0 ? '0%' : '100%';
    }

    function addInstruction(content, randomId) {
        var instrEl = document.getElementById('instructions_' + randomId);
        instrEl.value = content;
        if (typeof window.RxInputValidation !== 'undefined' &&
                typeof window.RxInputValidation.showDoseNotation === 'function') {
            window.RxInputValidation.showDoseNotation(instrEl, 'rxDoseNotation_' + randomId);
        }
        window.parseIntr(instrEl);
    }

    function addSpecialInstruction(content, randomId) {
        var siEl = document.getElementById('siAutoComplete_' + randomId);
        if (siEl.style.display === 'none' || window.getComputedStyle(siEl).display === 'none') {
            siEl.style.display = '';
            siEl.classList.remove('carlos-collapsed');
        }
        document.getElementById('siInput_' + randomId).value = content;
        window.updateProperty('siInput_' + randomId);
    }

    var mb = {
        hide: function () {
            var frame = document.getElementById('xmaskframe');
            if (frame) {
                frame.remove();
            }
        }
    };

    function hideMedHistory() {
        mb.hide();
    }

    function displayMedHistory(randomId) {
        var selection = window.rxHistorySelection(randomId);
        var refused = function () {
            reportRefusedRequest({status: 409});
        };
        if (!selection) {
            return refused();
        }
        var card = document.getElementById('set_' + randomId);
        if (card && card._rxCalculationPending) {
            return waitForCardCalculations(card, [card], function () {
                if (!selection.current()) {
                    return refused();
                }
                displayMedHistory(randomId);
            }, refused);
        }
        var params = new URLSearchParams({randomId: randomId, draftRevision: selection.revision});
        var ack = document.getElementById('calculationAck_' + randomId);
        if (ack) {
            params.set('calculationAck', ack.value);
        }
        var frame = document.createElement('iframe');
        frame.id = 'xmaskframe';
        frame.title = 'Medication history';
        Object.assign(frame.style, {
            position: 'fixed', top: '0px', right: '0px', width: 'min(390px, 100vw)',
            height: '200px', backgroundColor: '#F5F5F5', zIndex: '106'
        });
        selection.guard(frame);
        frame.src = window.RxPatientContext.withPatient(ctx + '/carlosrx/ViewDisplayMedHistory?' + params);
        document.getElementById('dragifm').replaceChildren(frame);
    }

    function displayInstructions(randomId) {
        displayMedHistory(randomId);
    }

    function updateMoreLess(button) {
        var details = document.getElementById(button.getAttribute('aria-controls'));
        var show = details.style.display === 'none';
        details.style.display = show ? '' : 'none';
        button.setAttribute('aria-expanded', String(show));
        button.textContent = show ? button.dataset.less : button.dataset.more;
    }

    function changeDrugName(randomId, origDrugName) {
        var card = document.getElementById('set_' + randomId);
        var input = document.getElementById('drugName_' + randomId);
        if (!card || !input || card._rxCalculationConflict || input.value === origDrugName) {
            return;
        }
        if (card._rxCalculationPending) {
            card._rxPendingPropertyEdits = card._rxPendingPropertyEdits || {};
            card._rxPendingPropertyEdits[input.id] = function () {
                changeDrugName(randomId, origDrugName);
            };
            return;
        }
        var invalid = card.querySelector ? card.querySelector('[aria-invalid="true"]') : null;
        if (invalid || Object.keys(card._rxFailedPropertyEdits || {}).length ||
                Object.keys(card._rxCalculationErrors || {}).length) {
            input.value = origDrugName;
            reportRefusedRequest({status: 409});
            if (invalid && invalid.focus) {
                invalid.focus();
            }
            return;
        }
        var formChoice = document.getElementById('drugForm_' + randomId);
        if (formChoice && formChoice.options) {
            var original = Array.from(formChoice.options).find(function (option) {
                return option.defaultSelected;
            }) || formChoice.options[0];
            if (original && formChoice.value !== original.value) {
                input.value = origDrugName;
                window.alert(jsMsg.customFormConflict);
                formChoice.focus();
                return;
            }
        }
        if (!input.value.trim() || Array.from(input.value).length > 120 || !window.confirm(jsMsg.confirmChangeDrugName)) {
            input.value = origDrugName;
            return;
        }
        var ack = document.getElementById('calculationAck_' + randomId);
        var revision = document.getElementById('draftRevision_' + randomId);
        var sequence = Math.max(Number(ack.value), card._rxObservedSequence != null ? card._rxObservedSequence : -1);
        var data = new URLSearchParams({
            randomId: randomId,
            customDrugName: input.value,
            draftRevision: revision.value,
            calculationAck: String(sequence)
        });
        var parent = card.parentNode;
        var next = card.nextSibling;
        card._rxCalculationPending = true;
        card._rxCalculationErrors = card._rxCalculationErrors || {};
        card.inert = true;
        window.showRxCalculationState(card, randomId);
        input.disabled = true;
        function restore(failure, stale) {
            if (!card.isConnected) {
                parent.insertBefore(card, next && next.isConnected ? next : null);
            }
            card._rxCalculationPending = false;
            card.inert = false;
            input.disabled = false;
            input.value = origDrugName;
            if (stale) {
                card._rxCalculationConflict = true;
            }
            window.showRxCalculationState(card, randomId);
            reportRefusedRequest(failure);
        }
        function restoreSaveFields(replacement) {
            var keep = new Set([
                'longTerm', 'shortTerm', 'favoriteEndDate', 'codingSystem', 'reasonCode', 'jsonDxSearch',
                'refillDuration', 'refillQuantity', 'dispenseInterval', 'ocheck', 'outsideProviderName',
                'outsideProviderOhip', 'pastMed', 'patientCompliance', 'nonAuthoritativeN', 'nosubs',
                'rxDate', 'startDateUnknown', 'lastRefillDate', 'writtenDate', 'protocol', 'pickupDate',
                'pickupTime', 'rxComment', 'eTreatmentType', 'rxStatus', 'drugForm'
            ].map(function (name) {
                return name + '_' + randomId;
            }));
            for (var i = 0; i < card.elements.length; i++) {
                var source = card.elements[i];
                if (!keep.has(source.name)) {
                    continue;
                }
                var field = replacement.elements.namedItem(source.id);
                if (!field || field.name !== source.name || field.type !== source.type) {
                    continue;
                }
                if (field.name === 'drugForm_' + randomId &&
                        !Array.from(field.options).some(function (option) {
                            return option.value === source.value;
                        })) {
                    continue;
                }
                if (source.type === 'radio' || source.type === 'checkbox') {
                    field.checked = source.checked;
                } else {
                    field.value = source.value;
                }
                if (source.id === 'rxDate_' + randomId) {
                    field.disabled = source.disabled;
                }
            }
            var provider = replacement.querySelector('#otext_' + randomId);
            var ocheck = replacement.elements.namedItem('ocheck_' + randomId);
            if (provider) {
                provider.style.display = ocheck && ocheck.checked ? '' : 'none';
            }
            var more = '#moreLessWord_' + randomId;
            var oldMore = card.querySelector(more);
            var newMore = replacement.querySelector(more);
            if (oldMore && oldMore.getAttribute('aria-expanded') === 'true' &&
                    newMore && newMore.getAttribute('aria-expanded') === 'false') {
                updateMoreLess(newMore);
            }
        }
        stageCards(ctx + '/carlosrx/writeScriptChangeToCustomDrug', {
            method: 'post',
            parameters: data.toString(),
            evalScripts: true,
            insertion: 'bottom',
            onFailure: function (transport) {
                restore(transport, window.isStaleRxCalculationConflict(transport));
            },
            onSuccess: function (transport) {
                var fragment = new DOMParser().parseFromString(transport.responseText || '', 'text/html');
                var accepted = fragment.getElementById('calculationAck_' + randomId);
                var draft = fragment.getElementById('draftRevision_' + randomId);
                if (!fragment.getElementById(card.id) || !accepted || Number(accepted.value) !== sequence + 1 ||
                        !draft || draft.value !== revision.value) {
                    restore(transport, true);
                    throw new Error('Prescription card response could not be verified');
                }
                card.remove();
            },
            onComplete: function (transport) {
                if (transport.updateSucceeded) {
                    beginInsertedCards();
                    var replacement = document.getElementById(card.id);
                    if (replacement && replacement !== card) {
                        restoreSaveFields(replacement);
                    }
                    renderRxStage();
                } else if (!card.isConnected) {
                    restore(transport, true);
                }
            }
        });
    }

    function clearStashDisplay(renewalsToClear) {
        var toClear = renewalsToClear || selectedReRxIDs;
        document.getElementById('rxText').textContent = '';
        toClear.forEach(function (id) {
            selectedReRxIDs.delete(id);
        });
        syncRenewals();
        renderRxStage();
        document.getElementById('searchString').focus();
    }

    function resetStash() {
        var url = ctx + '/carlosrx/clearStash';
        var revisions = function () {
            return Array.from(document.querySelectorAll('#rxText input[name^="draftRevision_"]'));
        };
        function displayedDrafts() {
            var fields = revisions();
            var data = new URLSearchParams({draftCount: fields.length});
            fields.forEach(function (field) {
                data.append(field.name, field.value);
                var ack = document.getElementById(field.name.replace('draftRevision_', 'calculationAck_'));
                if (ack) {
                    data.append(ack.name, ack.value);
                }
            });
            return data.toString();
        }
        var cards = document.getElementById('rxText');
        if (cards.inert) {
            return;
        }
        if (cards.querySelector && cards.querySelector('fieldset[inert]')) {
            return reportRefusedRemoval();
        }
        var renewalsToClear = new Set(selectedReRxIDs);
        var original = revisions().map(function (field) {
            return {field: field, revision: field.value};
        });
        var pending = original.map(function (entry) {
            return document.getElementById(entry.field.name.replace('draftRevision_', 'set_'));
        }).filter(function (card) {
            return card && card._rxCalculationPending;
        });
        if (!pending.length) {
            return sendReset();
        }
        waitForCardCalculations(cards, pending, function () {
            var current = revisions();
            if (current.length !== original.length || original.some(function (entry, i) {
                return current[i] !== entry.field || entry.field.value !== entry.revision;
            })) {
                return reportRefusedRemoval();
            }
            sendReset();
        });
        function sendReset() {
            var data = displayedDrafts();
            cards.inert = true;
            try {
                changeDraft(function (tracked) {
                    return window.CarlosAjax.request(url, tracked);
                }, {
                    method: 'post',
                    parameters: data,
                    onSuccess: function () {
                        if (displayedDrafts() === data) {
                            clearStashDisplay(renewalsToClear);
                        } else {
                            window.showRxRecoveryNotice(jsMsg.reopenToContinue);
                        }
                    },
                    onFailure: function (transport) {
                        if (transport.status === 409) {
                            window.showRxRecoveryNotice(jsMsg.reopenToContinue);
                        } else {
                            reportRefusedRemoval(transport);
                        }
                    },
                    onComplete: function () {
                        cards.inert = false;
                    }
                });
            } catch (error) {
                cards.inert = false;
                throw error;
            }
        }
    }

    function waitForCardCalculations(target, pending, resume, refused) {
        var onRefused = refused || reportRefusedRemoval;
        var finish = afterRxChecks.beginRemoval();
        var deadline = Date.now() + 15000;
        target.inert = true;
        function check() {
            var failed = pending.some(function (card) {
                return !card.isConnected || card._rxCalculationConflict ||
                    Object.keys(card._rxCalculationErrors || {}).length ||
                    Object.keys(card._rxFailedPropertyEdits || {}).length;
            });
            var busy = pending.some(function (card) {
                return card._rxCalculationPending || card._rxNeedsReconciliation ||
                    card._rxDrainingPropertyEdits || Object.keys(card._rxPendingPropertyEdits || {}).length;
            });
            var expired = Date.now() >= deadline;
            if (!failed && busy && !expired) {
                return window.setTimeout(check, 50);
            }
            target.inert = false;
            finish();
            if (failed || expired) {
                return onRefused();
            }
            resume();
        }
        check();
    }

    function iterateStash() {
        var workspace = document.getElementById('searchDrugWrapper');
        stageCards(ctx + '/carlosrx/writeScriptShowStash', {
            method: 'POST',
            requestHeaders: {Accept: 'application/json'},
            evalScripts: true,
            insertion: 'bottom',
            onComplete: function (transport) {
                workspace.inert = false;
                if (!transport.updateSucceeded) {
                    reportRefusedRequest(transport);
                    window.showRxRecoveryNotice(jsMsg.reopenToContinue);
                    return;
                }
                beginInsertedCards();
                if (transport.responseText) {
                    renderRxStage();
                }
                checkFav();
                checkReRxLongTerm();
            }
        });
    }

    function rxPageSizeSelect() {
        var ranNumber = Math.round(Math.random() * 1000000);
        window.CarlosAjax.request(ctx + '/carlosrx/GetRxPageSizeInfo?method=view', {
            method: 'post',
            parameters: 'demographicNo=' + demoNo + '&rand=' + ranNumber
        });
    }

    var historyRequest = 0;
    async function toggleReprints(button, refresh) {
        var list = document.getElementById('reprint');
        var request = ++historyRequest;
        if (!refresh) {
            list.hidden = !list.hidden;
        }
        button.setAttribute('aria-expanded', String(!list.hidden));
        list.replaceChildren();
        if (list.hidden) {
            list.removeAttribute('aria-busy');
            return;
        }
        list.setAttribute('aria-busy', 'true');
        try {
            var response = await window.fetch(window.RxPatientContext.withPatient(ctx + '/carlosrx/ViewListDrugs?history=true'), {cache: 'no-store'});
            if (!response.ok || response.redirected) {
                throw new Error();
            }
            var history = new DOMParser().parseFromString(await response.text(), 'text/html').getElementById('reprintHistory');
            if (!history) {
                throw new Error();
            }
            if (request === historyRequest) {
                list.replaceChildren.apply(list, Array.from(history.childNodes));
            }
        } catch (_err) {
            if (request === historyRequest) {
                list.textContent = jsMsg.profileLoadFailed;
            }
        } finally {
            if (request === historyRequest) {
                list.removeAttribute('aria-busy');
            }
        }
    }

    function reprint2(scriptNo) {
        var list = document.getElementById('reprint');
        if (list.inert) {
            return false;
        }
        list.inert = true;
        try {
            changeDraft(function (tracked) {
                return window.CarlosAjax.request(ctx + '/carlosrx/reprintPrescription', tracked);
            }, {
                method: 'post',
                postBody: 'scriptNo=' + encodeURIComponent(scriptNo),
                onSuccess: function () {
                    list.inert = false;
                    var expanded = document.querySelector('[aria-controls="reprint"][aria-expanded="true"]');
                    if (expanded) {
                        toggleReprints(expanded, true);
                    }
                    popForm2(scriptNo);
                },
                onFailure: function (transport) {
                    list.inert = false;
                    reportRefusedRequest(transport);
                }
            });
        } catch (error) {
            list.inert = false;
            throw error;
        }
        return false;
    }

    function deletePrescribe(randomId, draftRevision, onRemoved) {
        var card = document.getElementById('set_' + randomId);
        var ack = document.getElementById('calculationAck_' + randomId);
        if (!card || !ack || card.inert || (card.closest && card.closest('#rxText[inert]'))) {
            return reportRefusedRemoval();
        }
        if (card._rxCalculationPending) {
            return waitForCardCalculations(card, [card], function () {
                var rev = document.getElementById('draftRevision_' + randomId);
                if (document.getElementById(card.id) !== card || !rev || rev.value !== draftRevision) {
                    return reportRefusedRemoval();
                }
                deletePrescribe(randomId, draftRevision, onRemoved);
            });
        }
        var data = 'randomId=' + encodeURIComponent(randomId) +
            '&draftRevision=' + encodeURIComponent(draftRevision) +
            '&calculationAck=' + encodeURIComponent(ack.value);
        card.inert = true;
        try {
            changeDraft(function (tracked) {
                return window.CarlosAjax.request(ctx + '/carlosrx/deleteStashCard', tracked);
            }, {
                method: 'post',
                parameters: data,
                onSuccess: function () {
                    if (document.getElementById('set_' + randomId) !== card) {
                        return;
                    }
                    var revision = card.querySelector('input[name="draftRevision_' + randomId + '"]');
                    if (!revision || revision.value !== draftRevision) {
                        return;
                    }
                    card.remove();
                    if (onRemoved) {
                        onRemoved();
                    }
                },
                onFailure: reportRefusedRemoval,
                onComplete: function () {
                    card.inert = false;
                }
            });
        } catch (error) {
            card.inert = false;
            throw error;
        }
    }

    function useFav2(favoriteId) {
        var randomId = Math.round(Math.random() * 1000000);
        stageCards(ctx + '/carlosrx/stageFavorite', {
            method: 'post',
            parameters: 'favoriteId=' + favoriteId + '&randomId=' + randomId,
            evalScripts: true,
            insertion: 'bottom',
            onComplete: function (transport) {
                if (transport.status >= 200 && transport.status < 300) {
                    beginInsertedCards();
                    renderRxStage();
                }
            },
            onFailure: reportRefusedRequest
        });
    }

    function calculateRxData(randomId, initialPriceQuantity, carriedDirections) {
        if (carriedDirections) {
            var statusEl = document.getElementById('rxCalculationStatus_' + randomId);
            var policy = statusEl && statusEl.dataset ? statusEl.dataset.policy : '';
            if (policy) {
                var card = document.getElementById('set_' + randomId);
                card._rxPolicy = [policy];
                window.showRxCalculationState(card, randomId);
            }
            window.refreshDrugPrice(randomId, initialPriceQuantity);
            return false;
        }
        if (window.parseIntr(document.getElementById('instructions_' + randomId), true)) {
            var qtyEl = document.getElementById('quantity_' + randomId);
            if (qtyEl && typeof qtyEl.value === 'string' && qtyEl.value.trim()) {
                window.updateQty(qtyEl);
            } else if (typeof window.clearDrugPrice === 'function') {
                window.clearDrugPrice('cost_' + randomId);
            }
        }
    }

    function changeProfile(url, options) {
        return changeDraft(function (tracked) {
            return window.CarlosAjax.request(url, tracked);
        }, options);
    }

    function refreshAfterProfileChange(retiredId) {
        if (retiredId != null) {
            selectedReRxIDs.delete(Number(retiredId));
        }
        refreshDrugProfile();
        updateCurrentInteractions();
    }

    function delete2(element) {
        if (window.confirm(jsMsg.confirmDeletePrescriptions)) {
            changeProfile(ctx + '/carlosrx/deleteDrug', {
                method: 'post',
                postBody: 'deleteRxId=' + encodeURIComponent(element.id),
                onSuccess: function () {
                    refreshAfterProfileChange(element.id.split('_')[1]);
                },
                onFailure: reportRefusedDelete
            });
        }
        return false;
    }

    function checkAllergy(id, atcCode, din) {
        var target = document.getElementById('alleg_tbl_' + id);
        if (!target) {
            return;
        }
        target._rxAllergyCheck = display;
        function display(result) {
            if (document.getElementById('alleg_tbl_' + id) === target && target._rxAllergyCheck === display) {
                window.CarlosAllergyAlert.render(document, id, result);
            }
        }
        if (target.dataset && target.dataset.checkStatus === 'review') {
            target.dataset.checkStatus = 'pending';
        } else {
            display({pending: true});
        }
        window.CarlosAjax.request(ctx + '/carlosrx/checkDrugAllergies', {
            method: 'post',
            postBody: 'demographicNo=' + demoNo + '&atcCode=' + encodeURIComponent(atcCode) + '&din=' + encodeURIComponent(din || ''),
            failureTimeoutMs: 15000,
            requestHeaders: {Accept: 'application/json'},
            onSuccess: function (transport) {
                var result = null;
                try {
                    result = JSON.parse(transport.responseText);
                } catch (_e) {
                    result = null;
                }
                display(result);
            },
            onFailure: function () {
                display(null);
            }
        });
    }

    function checkIfInactive(id, dinNumber) {
        var target = document.getElementById('inactive_' + id);
        if (!target) {
            return;
        }
        target.setAttribute('role', 'status');
        target.dataset.checkStatus = 'pending';
        target.textContent = 'Checking drug status\u2026';
        function unavailable() {
            target.textContent = 'Drug status could not be checked. Please verify before prescribing.';
            target.dataset.checkStatus = 'review';
        }
        window.CarlosAjax.request(ctx + '/carlosrx/searchDrugInactiveDate', {
            method: 'post',
            postBody: 'din=' + encodeURIComponent(dinNumber),
            failureTimeoutMs: 15000,
            onSuccess: function (transport) {
                var result;
                try {
                    result = JSON.parse(transport.responseText);
                } catch (_e) {
                    unavailable();
                    return;
                }
                if (!result || result.checked !== true) {
                    unavailable();
                    return;
                }
                if (result.inactiveDate === null) {
                    target.textContent = '';
                    target.dataset.checkStatus = 'checked';
                    return;
                }
                var parts = typeof result.inactiveDate === 'string'
                    ? /^(\d{4})-(\d{2})-(\d{2})$/.exec(result.inactiveDate) : null;
                if (!parts) {
                    unavailable();
                    return;
                }
                var year = Number(parts[1]);
                var month = Number(parts[2]);
                var day = Number(parts[3]);
                var leapYear = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
                var monthDays = [31, leapYear ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
                if (month < 1 || month > 12 || day < 1 || day > monthDays[month - 1]) {
                    unavailable();
                    return;
                }
                target.textContent = 'Inactive Drug Since: ' + result.inactiveDate;
                target.dataset.checkStatus = 'review';
            },
            onFailure: unavailable
        });
    }

    function discontinue(event, element) {
        var id = element.id.split('_')[1];
        var panel = document.getElementById('discontinueUI');
        var reason = document.getElementById('disReason');
        document.getElementById('disDrugId').value = id;
        document.getElementById('disDrug').textContent = document.getElementById('prescrip_' + id).textContent;
        reason.value = '';
        document.getElementById('disComment').value = '';
        document.getElementById('disReasonRequired').hidden = true;
        document.getElementById('discontinueChanged').hidden = true;
        if (!panel.open) {
            panel.show();
        }
        var link = element.getBoundingClientRect();
        var gap = 8;
        var left = link.left - panel.offsetWidth - gap;
        var top = link.top + (link.height - panel.offsetHeight) / 2;
        panel.style.left = Math.max(gap, Math.min(left, document.documentElement.clientWidth - panel.offsetWidth - gap)) + 'px';
        panel.style.top = Math.max(gap, Math.min(top, window.innerHeight - panel.offsetHeight - gap)) + 'px';
        reason.focus();
    }

    function discontinue2(id, reason, comment, drugSpecial) {
        if (!reason || !reason.trim()) {
            document.getElementById('disReasonRequired').hidden = false;
            document.getElementById('disReason').focus();
            return;
        }
        var stillSelected = function () {
            return document.getElementById('disDrugId').value === String(id);
        };
        var data = 'drugId=' + encodeURIComponent(id) + '&reason=' + encodeURIComponent(reason) +
            '&comment=' + encodeURIComponent(comment) + '&demoNo=' + demoNo +
            '&drugSpecial=' + encodeURIComponent(drugSpecial) + '&rand=' + Math.floor(Math.random() * 10001);
        changeProfile(ctx + '/carlosrx/discontinueDrug', {
            method: 'post',
            postBody: data,
            onSuccess: function (transport) {
                var json = null;
                try {
                    json = JSON.parse(transport.responseText);
                } catch (_e) {
                    reportRefusedRequest();
                    return;
                }
                if (!json || String(json.id) !== String(id)) {
                    reportRefusedRequest();
                    return;
                }
                if (stillSelected()) {
                    document.getElementById('discontinueUI').close();
                }
                refreshAfterProfileChange(id);
            },
            onFailure: function (transport) {
                if (transport && transport.status === 409 && transport.responseJSON &&
                        transport.responseJSON.error === 'STALE_RX_DISCONTINUE') {
                    refreshAfterProfileChange(id);
                    if (stillSelected()) {
                        document.getElementById('discontinueChanged').hidden = false;
                    }
                } else if (transport && transport.responseJSON &&
                        transport.responseJSON.error === 'RX_DISCONTINUE_FAILED') {
                    window.alert(jsMsg.discontinueFailed);
                } else {
                    reportRefusedRequest();
                }
            }
        });
    }

    function rePrescribeLongTerm() {
        var data = 'demoNo=' + demoNo + '&showall=' + Boolean(config.showAll);
        stageCards(ctx + '/carlosrx/rePrescribeAllLongTerm', {
            onFailure: reportRefusedRequest,
            method: 'post',
            parameters: data,
            insertion: 'bottom',
            evalScripts: true,
            onSuccess: renderRxStage,
            onComplete: function (transport) {
                if (transport.updateSucceeded) {
                    beginInsertedCards();
                }
            }
        });
        return false;
    }

    function customNoteWarning() {
        if (window.confirm(jsMsg.confirmCustomNote)) {
            var randomId = Math.round(Math.random() * 1000000);
            stageCards(ctx + '/carlosrx/writeScriptNewCustomNote', {
                onFailure: reportRefusedRequest,
                method: 'post',
                parameters: 'randomId=' + randomId,
                evalScripts: true,
                insertion: 'bottom',
                onSuccess: renderRxStage,
                onComplete: function (transport) {
                    if (transport.updateSucceeded) {
                        beginInsertedCards();
                    }
                }
            });
        }
    }

    function customWarning2() {
        if (window.confirm(jsMsg.confirmCustomDrug)) {
            var randomId = Math.round(Math.random() * 1000000);
            var searchString = document.getElementById('searchString').value;
            stageCards(ctx + '/carlosrx/writeScriptNewCustomDrug', {
                onFailure: reportRefusedRequest,
                method: 'post',
                parameters: 'name=' + encodeURIComponent(searchString) + '&randomId=' + randomId,
                evalScripts: true,
                insertion: 'bottom',
                onComplete: function (transport) {
                    if (transport.updateSucceeded) {
                        beginInsertedCards();
                        renderRxStage();
                    }
                }
            });
        }
    }

    function openSavedPrescriptionPreview(transport) {
        var saved;
        try {
            saved = JSON.parse(transport.responseText);
        } catch (_e) {
            saved = null;
        }
        if (!saved || !/^[1-9]\d*$/.test(String(saved.scriptId))) {
            window.reportRefusedSave(transport);
            return;
        }
        retireSavedRenewals();
        refreshDrugProfile();
        window.rxSaveNeedsReconciliation = false;
        if (saved.draftRevisions) {
            Object.keys(saved.draftRevisions).forEach(function (key) {
                if (!/^[0-9]+$/.test(key)) {
                    return;
                }
                var field = document.getElementById('drugForm').elements.namedItem('draftRevision_' + key);
                if (field) {
                    field.value = saved.draftRevisions[key];
                }
                var acknowledgement = document.getElementById('calculationAck_' + key);
                if (acknowledgement) {
                    acknowledgement.value = '0';
                }
                var card = document.getElementById('set_' + key);
                if (card) {
                    card._rxSequence = 0;
                    card._rxObservedSequence = 0;
                    if (card.dataset) {
                        card.dataset.calculationSequence = '0';
                    }
                }
            });
        }
        popForm2(saved.scriptId, true);
    }

    function popForm2(scriptId, saveAndPrint) {
        var historyList = document.getElementById('reprint');
        if (historyList && historyList.inert) {
            return;
        }
        try {
            var preview = ctx + (saveAndPrint === true ? '/carlosrx/viewScriptWithStamp' : '/carlosrx/viewScript') + '?scriptId=' + scriptId;
            var url = window.RxPatientContext.withPatient(preview);
            var calcs = window.jQuery('#Calcs').val();
            if (calcs) {
                try {
                    var pharmacy = JSON.parse(calcs);
                    if (pharmacy && pharmacy.id != null) {
                        url = window.RxPatientContext.withPatient(preview + '&pharmacyId=' + encodeURIComponent(pharmacy.id));
                    }
                } catch (_e) {
                    // ignore malformed pharmacy JSON
                }
            }
            var modalBody = document.getElementById('carlosModalBody');
            var csrfToken = document.querySelector('input[name="CSRF-TOKEN"]');
            if (!csrfToken || !csrfToken.value) {
                throw new Error('Prescription preview requires a valid CSRF token; reload the prescription page.');
            }
            modalBody.textContent = '';
            var iframe = document.createElement('iframe');
            iframe.title = document.getElementById('carlosModalLabel').textContent.trim();
            iframe.name = 'carlosPrescriptionPreview';
            modalBody.appendChild(iframe);
            var previewRequest = document.createElement('form');
            previewRequest.method = 'post';
            previewRequest.action = url;
            previewRequest.target = iframe.name;
            previewRequest.hidden = true;
            var previewToken = document.createElement('input');
            previewToken.type = 'hidden';
            previewToken.name = 'CSRF-TOKEN';
            previewToken.value = csrfToken.value;
            previewRequest.appendChild(previewToken);
            modalBody.appendChild(previewRequest);
            try {
                previewRequest.submit();
            } finally {
                previewRequest.remove();
            }
            var modalDialog = document.querySelector('#carlosModal .modal-dialog');
            modalDialog.style.maxWidth = '100vw';
            var closeBtn = document.getElementById('carlosModalCloseBtn');
            closeBtn.textContent = ds.msgEditRx || '';
            closeBtn.onclick = null;
            var modalEl = document.getElementById('carlosModal');
            var existingModal = window.bootstrap.Modal.getInstance(modalEl);
            if (existingModal) {
                existingModal.dispose();
            }
            new window.bootstrap.Modal(modalEl).show();
            if (historyList) {
                historyList.inert = true;
                modalEl.addEventListener('hidden.bs.modal', function () {
                    historyList.inert = false;
                }, {once: true});
            }
        } catch (er) {
            if (typeof window.oscarLog === 'function') {
                window.oscarLog(er);
            }
        }
    }

    var drugProfile = document.getElementById('drugProfile');
    var rxProfileLoader = window.RxProfileLoader.create({
        updater: window.CarlosAjax.updater,
        url: ctx + '/carlosrx/ViewListDrugs',
        demographicNo: demoNo,
        loading: function (loading) {
            document.getElementById('rxProfileLoading').hidden = !loading;
            if (!loading) {
                syncRenewals();
            }
            drugProfile.hidden = loading;
            drugProfile.setAttribute('aria-busy', String(loading));
        },
        failed: function () {
            drugProfile.textContent = jsMsg.profileLoadFailed;
        }
    });

    function selectDrugProfile(view, link) {
        cngClass(link);
        rxProfileLoader.select(view);
    }

    function refreshDrugProfile() {
        var historyButton = document.querySelector('[aria-controls="reprint"][aria-expanded="true"]');
        if (historyButton) {
            toggleReprints(historyButton, true);
        }
        rxProfileLoader.refresh();
    }

    var rxInteractionCheck = window.RxInteractionWarnings.create({
        document: document,
        url: ctx + '/carlosrx/interactionWarnings?demographicNo=' + demoNo,
        fetch: window.fetch.bind(window),
        setTimeout: window.setTimeout.bind(window),
        clearTimeout: window.clearTimeout.bind(window)
    });

    function updateCurrentInteractions() {
        var staged = countStagedMedications();
        var countEl = document.getElementById('rxStageCount');
        if (countEl) {
            countEl.textContent = staged;
        }
        if (!staged && afterRxChecks) {
            afterRxChecks.clearNotice();
        }
        syncRenewals();
        rxInteractionCheck.schedule();
    }

    function toDrugSearchItem(item, keyword) {
        if (String(item.id) === '0') {
            return {label: jsMsg.drugSearchNoMatch, value: '', id: null, noMatch: true, keyword: keyword};
        }
        return {
            label: item.name,
            value: item.description,
            id: item.id,
            active: item.isInactive,
            keyword: keyword
        };
    }

    function searchResultsHandler(_type, args) {
        var randomId = Math.round(Math.random() * 1000000);
        var params = 'demographicNo=' + demoNo + '&drugId=' + encodeURIComponent(args.id) +
            '&text=' + encodeURIComponent(args.label) + '&randomId=' + randomId;
        stageCards(ctx + '/carlosrx/writeScriptNewDrug', {
            onFailure: reportRefusedRequest,
            method: 'POST',
            parameters: params,
            evalScripts: true,
            requestHeaders: {Accept: 'application/json'},
            insertion: 'top',
            onSuccess: renderRxStage,
            onComplete: function (transport) {
                if (transport.updateSucceeded) {
                    beginInsertedCards();
                }
            }
        });
    }

    var favoriteRefresh = 0;
    function refreshFavorites() {
        var current = ++favoriteRefresh;
        function failed() {
            if (current === favoriteRefresh) {
                window.alert(jsMsg.favoriteRefreshFailed);
            }
        }
        window.CarlosAjax.request(ctx + '/carlosrx/ViewSideLinksEditFavorites2', {
            method: 'get',
            requestHeaders: {'Cache-Control': 'no-cache'},
            onFailure: failed,
            onSuccess: function (transport) {
                if (current !== favoriteRefresh) {
                    return;
                }
                var page = new DOMParser().parseFromString(transport.responseText, 'text/html');
                var list = page.querySelector('.rx-favorites');
                var previous = document.querySelector('.rx-favorites');
                if (!list || !previous) {
                    return failed();
                }
                previous.replaceWith(list);
            }
        });
    }

    function addFav(randomId, brandName) {
        var field = document.getElementById('drugName_' + randomId);
        var reviewedName = field ? field.value : undefined;
        var suggested = Array.from((field ? field.value : brandName) || '').slice(0, 50).join('');
        var name = window.prompt('Please enter a name for the Favorite:', suggested);
        if (name == null || !name.trim()) {
            return;
        }
        if (Array.from(name).length > 50) {
            window.alert(jsMsg.favoriteNameTooLong);
            return;
        }
        var card = document.getElementById('set_' + randomId);
        var revisionEl = document.getElementById('draftRevision_' + randomId);
        var revision = revisionEl ? revisionEl.value : '';
        var noSubs = document.getElementById('nosubs_' + randomId);
        if (!card || !revision || !noSubs) {
            reportRefusedRequest({status: 409});
            return;
        }
        var favoriteNoSubstitutions = noSubs.checked;
        if (card._rxSavingFavorite || card.inert) {
            return;
        }
        var formChoice = card.querySelector('select[name^="drugForm_"]');
        var favoriteDrugForm = formChoice ? formChoice.value : undefined;
        card._rxSavingFavorite = true;
        card.inert = true;
        function saveReviewedCard() {
            var liveRev = document.getElementById('draftRevision_' + randomId);
            if (document.getElementById('set_' + randomId) !== card ||
                    noSubs.checked !== favoriteNoSubstitutions ||
                    (formChoice ? formChoice.value : undefined) !== favoriteDrugForm ||
                    !liveRev || liveRev.value !== revision || card._rxCalculationConflict ||
                    Object.keys(card._rxCalculationErrors || {}).length ||
                    Object.keys(card._rxFailedPropertyEdits || {}).length ||
                    (card._rxPolicy && card._rxPolicy.length) || card.querySelector('[aria-invalid="true"]')) {
                card.inert = false;
                card._rxSavingFavorite = false;
                reportRefusedRequest({status: 409});
                return;
            }
            if (card._rxCalculationPending || card._rxNeedsReconciliation || card._rxDrainingPropertyEdits ||
                    (card._rxTypingProperties && card._rxTypingProperties.size) ||
                    Object.keys(card._rxPendingPropertyEdits || {}).length) {
                window.setTimeout(saveReviewedCard, 50);
                return;
            }
            card.inert = false;
            if ((field ? field.value : undefined) !== reviewedName ||
                    (field && field.dataset.customNote !== undefined &&
                        reviewedName !== (field._rxAcceptedName != null ? field._rxAcceptedName : field.defaultValue))) {
                card.inert = false;
                card._rxSavingFavorite = false;
                reportRefusedRequest({status: 409});
                if (field) {
                    field.focus();
                }
                return;
            }
            var ackEl = document.getElementById('calculationAck_' + randomId);
            var data = new URLSearchParams({
                randomId: randomId,
                favoriteName: name,
                favoriteNoSubstitutions: favoriteNoSubstitutions,
                draftRevision: revision,
                calculationAck: ackEl ? ackEl.value : ''
            });
            if (formChoice) {
                data.set('favoriteDrugForm', favoriteDrugForm);
            }
            window.CarlosAjax.request(ctx + '/carlosrx/addFavorite', {
                method: 'post',
                parameters: data.toString(),
                onFailure: reportRefusedRequest,
                onSuccess: refreshFavorites,
                onComplete: function () {
                    card._rxSavingFavorite = false;
                }
            });
        }
        saveReviewedCard();
    }

    function setSearchedDrug(drugId, name) {
        var randomId = Math.round(Math.random() * 1000000);
        var params = 'demographicNo=' + demoNo + '&drugId=' + encodeURIComponent(drugId) +
            '&text=' + encodeURIComponent(name) + '&randomId=' + randomId;
        stageCards(ctx + '/carlosrx/writeScriptNewDrug', {
            onFailure: reportRefusedRequest,
            method: 'POST',
            parameters: params,
            evalScripts: true,
            requestHeaders: {Accept: 'application/json'},
            insertion: 'bottom',
            onSuccess: renderRxStage,
            onComplete: function (transport) {
                if (transport.updateSucceeded) {
                    beginInsertedCards();
                }
            }
        });
        document.getElementById('searchString').value = '';
    }

    function reportRefusedRemoval(transport) {
        var conflict = transport && Number(transport.status) === 409;
        if (globalThis.rxPageNeedsReopen || (globalThis.rxSaveNeedsReconciliation && conflict)) {
            window.alert(jsMsg.reopenToContinue);
            window.showRxRecoveryNotice(jsMsg.reopenToContinue);
            return;
        }
        window.alert(jsMsg.removeRefused);
    }

    function reportRefusedRequest(transport) {
        var review = transport && transport.status === 409 && typeof transport.getResponseHeader === 'function'
            ? transport.getResponseHeader('X-Carlos-Rx-Review') : null;
        if (review === 'dose-range') {
            window.alert(jsMsg.doseRangeInvalid);
        } else if (review === 'staged-renewal') {
            window.alert(jsMsg.reorderStaged);
        } else if (review === 'dispensing') {
            window.alert(jsMsg.dispensingReviewRequired);
        } else if (review === 'voided-order') {
            window.alert(jsMsg.omittedOrder);
        } else if (review === 'cds-reconciliation') {
            window.alert(jsMsg.cdsReviewRequired);
        } else {
            window.alert(jsMsg.requestRefused);
        }
    }

    function reportRefusedDelete() {
        window.alert(jsMsg.deleteRefused);
    }

    function setRenewalChecked(drugId, checked) {
        document.querySelectorAll('input[id="reRxCheckBox_' + drugId + '"]').forEach(function (box) {
            box.checked = checked;
        });
    }

    function syncRenewals() {
        var staged = stagedRenewals();
        staged.forEach(function (id) {
            selectedReRxIDs.delete(id);
        });
        document.querySelectorAll('input[id^="reRxCheckBox_"]').forEach(function (box) {
            var id = Number(box.id.split('_')[1]);
            box.checked = staged.has(id) || selectedReRxIDs.has(id);
        });
        updateReRxStageConfirmBoxVisibility();
    }

    function updateReRxStatusForPrescribedDrug(element, drugId) {
        if (element.checked) {
            selectedReRxIDs.add(drugId);
        } else if (!selectedReRxIDs.delete(drugId)) {
            setRenewalChecked(drugId, true);
            var card = document.querySelector('#rxText fieldset[data-drug-ref-id="' + drugId + '"]');
            if (card) {
                removePrescribingDrug(card, drugId);
            } else {
                reportRefusedRemoval();
            }
            return;
        }
        setRenewalChecked(drugId, element.checked);
        updateReRxStageConfirmBoxVisibility();
    }

    function updateReRxStageConfirmBoxVisibility() {
        var confirmBox = document.getElementById('reRxConfirmBox');
        if (!confirmBox) {
            return;
        }
        var count = selectedReRxIDs.size;
        document.getElementById('selectedCount').innerText = count;
        if (count > 0) {
            confirmBox.classList.add('show');
        } else {
            confirmBox.classList.remove('show');
        }
    }

    function cancelAndClearSelection() {
        selectedReRxIDs.forEach(function (id) {
            setRenewalChecked(id, false);
        });
        selectedReRxIDs.clear();
        updateReRxStageConfirmBoxVisibility();
    }

    function stageSelectedReRxMedications() {
        var selected = Array.from(selectedReRxIDs);
        if (!selected.length) {
            return;
        }
        rePrescribeMulti(selected);
    }

    function rePrescribeMulti(drugIds) {
        var url = ctx + '/carlosrx/rePrescribeSelected';
        stageCards(url, {
            method: 'post',
            parameters: 'drugIds=' + encodeURIComponent(drugIds.join(',')),
            synchronous: true,
            evalScripts: true,
            insertion: 'bottom',
            onFailure: reportRefusedRequest,
            onSuccess: function (transport) {
                var accepted = false;
                try {
                    var expected = new URL(url, window.location.href);
                    var actual = new URL(transport.responseURL);
                    accepted = actual.origin === expected.origin && actual.pathname === expected.pathname &&
                        !/<(?:!doctype|html)\b/i.test(transport.responseText || '');
                } catch (_e) {
                    accepted = false;
                }
                if (!accepted) {
                    transport.responseText = null;
                    transport.status = 403;
                    reportRefusedRequest();
                }
            },
            onComplete: function (transport) {
                if (transport.updateSucceeded) {
                    beginInsertedCards();
                    renderRxStage();
                }
            }
        });
    }

    function removePrescribingDrug(cardId, drugId) {
        var uiRefId = cardId.id.split('_')[1];
        var revision = cardId.querySelector('input[name="draftRevision_' + uiRefId + '"]');
        if (!revision || !revision.value) {
            reportRefusedRemoval();
            return;
        }
        deletePrescribe(uiRefId, revision.value, function () {
            if (drugId) {
                setRenewalChecked(drugId, false);
            }
        });
    }

    function countStagedMedications() {
        var form = document.getElementById('drugForm');
        return form ? form.querySelectorAll('input[name^="drugName_"]').length : 0;
    }

    function stageCards(url, options) {
        return changeDraft(function (tracked) {
            return window.CarlosAjax.updater({success: 'rxText'}, url, tracked);
        }, options);
    }

    var rxSaveForm = document.getElementById('drugForm');
    var afterRxChecks = rxSaveForm && window.RxSaveChecks.create(
        rxSaveForm,
        document.getElementById('rxSaveStatus'),
        function () {
            rxInteractionCheck.refresh();
        },
        checkAllergy
    );
    var changeDraft = afterRxChecks ? afterRxChecks.change : function (send, options) {
        return send(options);
    };

    function updateSaveAllDrugsPrintCheckContinue() {
        if (countStagedMedications() === 0) {
            window.alert(jsMsg.pleaseAddDrugFirst);
            return false;
        }
        if (typeof window.validateCardProperties === 'function' && !window.validateCardProperties()) {
            return false;
        }
        afterRxChecks(window.updateSaveAllDrugsPrintContinue, showUnstagedReRxConfirmation);
    }

    function updateSaveAllDrugsCheckContinue() {
        if (countStagedMedications() === 0) {
            window.alert(jsMsg.pleaseAddDrugFirst);
            return false;
        }
        if (typeof window.validateCardProperties === 'function' && !window.validateCardProperties()) {
            return false;
        }
        afterRxChecks(window.updateSaveAllDrugsContinue, showUnstagedReRxConfirmation);
    }

    function buildConfirmationMessage(count) {
        var statusMessage = count === 1
            ? jsMsg.unstagedReRxSingle
            : jsMsg.unstagedReRxMultiple.replace('{0}', count);
        return statusMessage + '\n' + jsMsg.saveWarning + '\n' + jsMsg.savePrompt;
    }

    function showUnstagedReRxConfirmation(onConfirm) {
        if (selectedReRxIDs.size === 0) {
            onConfirm();
            return;
        }
        if (window.confirm(buildConfirmationMessage(selectedReRxIDs.size))) {
            cancelAndClearSelection();
            onConfirm();
        }
    }

    function reopenRxPage(reviewRequired) {
        if (reviewRequired !== true && !confirmLeavingDraft()) {
            return;
        }
        window.location.href = window.RxPatientContext.withPatient(ctx + '/carlosrx/prescribe');
    }

    function isMedTermChecked(rnd) {
        var longTermY = window.jQuery('#longTermY_' + rnd);
        var longTermN = window.jQuery('#longTermN_' + rnd);
        var medTermWrap = window.jQuery('#medTerm_' + rnd);
        if (longTermY.is(':checked') || longTermN.is(':checked')) {
            medTermWrap.css('color', 'black');
            return true;
        }
        medTermWrap.css('color', 'red');
        return false;
    }

    function checkMedTerm() {
        var cards = document.querySelectorAll('#drugForm fieldset[id^="set_"]');
        var valid = cards.length > 0;
        cards.forEach(function (card) {
            if (!isMedTermChecked(card.id.slice(4))) {
                valid = false;
            }
        });
        if (!valid) {
            window.alert(jsMsg.reviewDrugSpecifyTerm);
        }
        return valid;
    }

    function medTermCheckOne(rnd, el) {
        var longTerm = window.jQuery('#longTerm_' + rnd);
        var shortTerm = window.jQuery('#shortTerm_' + rnd);
        if (el.prop('checked')) {
            if (el.attr('id') === 'longTerm_' + rnd) {
                shortTerm.attr('checked', false);
            } else {
                longTerm.attr('checked', false);
            }
        }
    }

    function updateShortTerm(rand, val) {
        window.jQuery('#shortTerm_' + rand).prop('checked', Boolean(val));
    }

    function updateLongTerm(rand) {
        if (!config.selectLongTermWhenRepeat) {
            return;
        }
        var repeats = window.jQuery('#repeats_' + rand).val().trim();
        if (!Number.isNaN(Number(repeats)) && Number(repeats) > 0) {
            window.jQuery('#longTermY_' + rand).prop('checked', true);
            updateShortTerm(rand, false);
        }
    }

    window.confirmDraftNavigation = confirmDraftNavigation;
    window.confirmLeavingDraft = confirmLeavingDraft;
    window.saveLinks = saveLinks;
    window.onPrint = onPrint;
    window.buildRoute = buildRoute;
    window.popupRxSearchWindow = popupRxSearchWindow;
    window.popupRxReasonWindow = popupRxReasonWindow;
    window.sortables_init = sortablesInit;
    window.ts_makeSortable = tsMakeSortable;
    window.ts_getInnerText = tsGetInnerText;
    window.ts_resortTable = tsResortTable;
    window.getParent = getParent;
    window.profileComparator = profileComparator;
    window.addEvent = addEvent;
    window.checkFav = checkFav;
    window.renderRxStage = renderRxStage;
    window.moveDrug = moveDrug;
    window.showPreviousPrints = showPreviousPrints;
    window.CngClass = cngClass;
    window.toggleStartDateUnknown = toggleStartDateUnknown;
    window.completeMedRec = completeMedRec;
    window.stagedRenewals = stagedRenewals;
    window.retireSavedRenewals = retireSavedRenewals;
    window.printDrugProfile = printDrugProfile;
    window.changeLt = changeLt;
    window.checkboxRevertStatus = checkboxRevertStatus;
    window.checkReRxLongTerm = checkReRxLongTerm;
    window.changeContainerHeight = changeContainerHeight;
    window.addInstruction = addInstruction;
    window.addSpecialInstruction = addSpecialInstruction;
    window.hideMedHistory = hideMedHistory;
    window.mb = mb;
    window.displayMedHistory = displayMedHistory;
    window.displayInstructions = displayInstructions;
    window.updateMoreLess = updateMoreLess;
    window.changeDrugName = changeDrugName;
    window.clearStashDisplay = clearStashDisplay;
    window.resetStash = resetStash;
    window.waitForCardCalculations = waitForCardCalculations;
    window.iterateStash = iterateStash;
    window.rxPageSizeSelect = rxPageSizeSelect;
    window.toggleReprints = toggleReprints;
    window.reprint2 = reprint2;
    window.deletePrescribe = deletePrescribe;
    window.useFav2 = useFav2;
    window.calculateRxData = calculateRxData;
    window.changeProfile = changeProfile;
    window.refreshAfterProfileChange = refreshAfterProfileChange;
    window.Delete2 = delete2;
    window.checkAllergy = checkAllergy;
    window.checkIfInactive = checkIfInactive;
    window.Discontinue = discontinue;
    window.Discontinue2 = discontinue2;
    window.RePrescribeLongTerm = rePrescribeLongTerm;
    window.customNoteWarning = customNoteWarning;
    window.customWarning2 = customWarning2;
    window.openSavedPrescriptionPreview = openSavedPrescriptionPreview;
    window.popForm2 = popForm2;
    window.rxProfileLoader = rxProfileLoader;
    window.selectDrugProfile = selectDrugProfile;
    window.refreshDrugProfile = refreshDrugProfile;
    window.rxInteractionCheck = rxInteractionCheck;
    window.updateCurrentInteractions = updateCurrentInteractions;
    window.toDrugSearchItem = toDrugSearchItem;
    window.searchResultsHandler = searchResultsHandler;
    window.refreshFavorites = refreshFavorites;
    window.addFav = addFav;
    window.setSearchedDrug = setSearchedDrug;
    window.reportRefusedRemoval = reportRefusedRemoval;
    window.reportRefusedRequest = reportRefusedRequest;
    window.reportRefusedDelete = reportRefusedDelete;
    window.setRenewalChecked = setRenewalChecked;
    window.syncRenewals = syncRenewals;
    window.updateReRxStatusForPrescribedDrug = updateReRxStatusForPrescribedDrug;
    window.updateReRxStageConfirmBoxVisibility = updateReRxStageConfirmBoxVisibility;
    window.cancelAndClearSelection = cancelAndClearSelection;
    window.stageSelectedReRxMedications = stageSelectedReRxMedications;
    window.rePrescribeMulti = rePrescribeMulti;
    window.removePrescribingDrug = removePrescribingDrug;
    window.countStagedMedications = countStagedMedications;
    window.stageCards = stageCards;
    window.afterRxChecks = afterRxChecks;
    window.changeDraft = changeDraft;
    window.updateSaveAllDrugsPrintCheckContinue = updateSaveAllDrugsPrintCheckContinue;
    window.updateSaveAllDrugsCheckContinue = updateSaveAllDrugsCheckContinue;
    window.showUnstagedReRxConfirmation = showUnstagedReRxConfirmation;
    window.buildConfirmationMessage = buildConfirmationMessage;
    window.reopenRxPage = reopenRxPage;
    if (config.strictMedTerm) {
        window.checkMedTerm = checkMedTerm;
        window.isMedTermChecked = isMedTermChecked;
    }
    window.medTermCheckOne = medTermCheckOne;
    window.updateShortTerm = updateShortTerm;
    window.updateLongTerm = updateLongTerm;

    var initialView = document.querySelector('#rxViews [data-view]');
    if (initialView) {
        selectDrugProfile(initialView.dataset.view, initialView);
    } else {
        refreshDrugProfile();
    }

    window.RxInteractionWarnings.watch(
        document.getElementById('rxText'),
        updateCurrentInteractions,
        window.MutationObserver
    );

    window.jQuery(document).ready(function () {
        if (config.strictMedTerm) {
            window.jQuery(document).on('change', '.med-term', function () {
                var randId = window.jQuery(this).attr('id').split('_').pop();
                isMedTermChecked(randId);
            });
        }
        if (!document.getElementById('searchString')) {
            return;
        }
        window.jQuery('#searchString').on('keypress', function (e) {
            var code = e.keyCode ? e.keyCode : e.which;
            if (code === 13) {
                return false;
            }
        });
        function setDrugSearchAlert(text) {
            var panel = document.getElementById('searchDrugSet');
            if (!panel) {
                return;
            }
            var alertNode = document.getElementById('drugSearchAlert');
            if (!text) {
                if (alertNode) {
                    alertNode.remove();
                }
                return;
            }
            if (!alertNode) {
                alertNode = document.createElement('div');
                alertNode.id = 'drugSearchAlert';
                alertNode.className = 'text-danger';
                alertNode.style.fontWeight = 'bold';
                alertNode.setAttribute('role', 'alert');
                panel.appendChild(alertNode);
            }
            alertNode.textContent = text;
        }
        var drugSearchBox = window.initRxDrugSearch({
            setDrugSearchAlert: setDrugSearchAlert,
            toDrugSearchItem: toDrugSearchItem,
            searchResultsHandler: searchResultsHandler,
            unavailableMessage: ds.msgDrugrefUnavailableContact || window.msgDrugrefUnavailableContact || ''
        });
        drugSearchBox.data('ui-autocomplete')._renderItem = function (ul, item) {
            if (item.noMatch) {
                return window.jQuery('<li class="ui-state-disabled"></li>')
                    .data('item.autocomplete', item)
                    .append(window.jQuery('<div></div>').text(item.label))
                    .appendTo(ul);
            }
            var inactivedrug = item.active ? ' inactiveDrug' : '';
            var product = window.jQuery('<a>', {href: '#', id: item.id, class: 'drugitem' + inactivedrug});
            var terms = new RegExp('(' + window.jQuery.ui.autocomplete.escapeRegex(item.keyword) + ')', 'ig');
            String(item.label || '').split(terms).forEach(function (part, index) {
                product.append(index % 2 ? window.jQuery('<strong>').text(part) : document.createTextNode(part));
            });
            return window.jQuery('<li>').data('item.autocomplete', item).append(product).appendTo(ul);
        };
    });

    window.addEventListener('load', function () {
        sortablesInit();
        if (document.getElementById('drugForm')) {
            iterateStash();
            rxPageSizeSelect();
        }
        if (typeof window.load === 'function') {
            window.load();
        }
    });

    if (window.carlosPage) {
        window.carlosPage.on('click', {
            'rx-search.cancel-rerx': function () {
                cancelAndClearSelection();
            },
            'rx-search.stage-rerx': function () {
                stageSelectedReRxMedications();
            },
            'rx-search.popup-search': function () {
                popupRxSearchWindow();
            },
            'rx-search.custom-drug': function () {
                customWarning2();
            },
            'rx-search.custom-note': function () {
                customNoteWarning();
            },
            'rx-search.reset-stash': function () {
                resetStash();
            },
            'rx-search.omd-lookup': function (_control, event) {
                event.preventDefault();
                if (typeof window.goOMD === 'function') {
                    window.goOMD();
                }
            },
            'rx-search.save-and-print': function (control) {
                control.focus();
                updateSaveAllDrugsPrintCheckContinue();
            },
            'rx-search.save-only': function (control) {
                control.focus();
                updateSaveAllDrugsCheckContinue();
            },
            'rx-search.close-recovery': function () {
                document.getElementById('rxRecoveryNotice').style.display = 'none';
            },
            'rx-search.reopen': function () {
                reopenRxPage();
            },
            'rx-search.print-profile': function () {
                printDrugProfile();
            },
            'rx-search.toggle-reprints': function (control) {
                toggleReprints(control);
            },
            'rx-search.represcribe-lt': function () {
                rePrescribeLongTerm();
            },
            'rx-search.timeline-profile': function () {
                window.popupWindow(720, 1080, ctx + '/carlosrx/ViewChartDrugProfile?demographic_no=' + demoNo, 'carlosChartProfile' + demoNo);
            },
            'rx-search.select-view': function (control) {
                selectDrugProfile(control.dataset.view, control);
            },
            'rx-search.change-view': function () {
                window.popupPage(230, 860, ctx + '/viewRxProfileView');
            },
            'rx-search.discontinue-cancel': function () {
                document.getElementById('discontinueUI').close();
            },
            'rx-search.discontinue-confirm': function () {
                discontinue2(
                    document.getElementById('disDrugId').value,
                    document.getElementById('disReason').value,
                    document.getElementById('disComment').value,
                    document.getElementById('disDrug').textContent
                );
            },
            'rx-search.hide-layer': function () {
                if (typeof window.hidepic === 'function') {
                    window.hidepic('Layer1');
                }
            }
        });
        window.carlosPage.on('change', {
            'rx-search.discontinue-reason': function () {
                document.getElementById('disReasonRequired').hidden = true;
            }
        });
        window.carlosPage.on('pointerdown', {
            'rx-search.keep-qty-focus': function (_control, event) {
                if (typeof window.keepQuantityFocusedUntilSaveClick === 'function') {
                    window.keepQuantityFocusedUntilSaveClick(event);
                }
            }
        });
        window.carlosPage.on('submit', {
            'rx-search.drug-form': function (_form, event) {
                if (typeof window.checkEnterSendRx === 'function' && window.checkEnterSendRx() === false) {
                    event.preventDefault();
                }
            }
        });
    }
}());
