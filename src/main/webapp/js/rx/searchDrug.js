/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for WEB-INF/jsp/rx/SearchDrug3.jsp without inline scripts,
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
    var selectedReRxIDs = [];
    var jsMsg = {
        favoriteNameTooLong: ds.msgFavoriteNameTooLong || '',
        profileLoadFailed: ds.msgProfileLoadFailed || '',
        favoriteLoadFailed: ds.msgFavoriteLoadFailed || '',
        drugSearchNoMatch: ds.msgDrugSearchNoMatch || '',
        handlerNotRemoved: ds.msgHandlerNotRemoved || '',
        confirmMedRecComplete: ds.msgConfirmMedRecComplete || '',
        medRecCompleted: ds.msgMedRecCompleted || '',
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

    function buildRoute() {
        window.pickRoute = '';
    }

    function popupRxSearchWindow() {
        var winX = document.all ? window.screenLeft : window.screenX;
        var winY = document.all ? window.screenTop : window.screenY;
        var url = ctx + '/rx/searchDrug?rx2=true&demographicNo=' +
            encodeURIComponent(window.RxPatientContext.demographicNo) +
            '&searchString=' + encodeURIComponent(document.getElementById('searchString').value);
        window.popup2(600, 800, winY + 70, winX + 110, url, 'windowNameRxSearch' + demoNo);
    }

    function popupRxReasonWindow(demographic, id) {
        var winX = document.all ? window.screenLeft : window.screenX;
        var winY = document.all ? window.screenTop : window.screenY;
        var url = ctx + '/rx/RxReason?demographicNo=' + demographic + '&drugId=' + encodeURIComponent(id);
        window.popup2(575, 650, winY + 70, winX + 110, url, 'windowNameRxReason' + demoNo);
    }

    var SORT_COLUMN_INDEX;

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

    function getParent(el, pTagName) {
        if (el == null) {
            return null;
        }
        if (el.nodeType === 1 && el.tagName.toLowerCase() === pTagName.toLowerCase()) {
            return el;
        }
        return getParent(el.parentNode, pTagName);
    }

    function tsSortDate(a, b) {
        var aa = tsGetInnerText(a.cells[SORT_COLUMN_INDEX]);
        var bb = tsGetInnerText(b.cells[SORT_COLUMN_INDEX]);
        var dt1 = aa.length === 10
            ? aa.substr(6, 4) + aa.substr(3, 2) + aa.substr(0, 2)
            : (parseInt(aa.substr(6, 2), 10) < 50 ? '20' : '19') + aa.substr(6, 2) + aa.substr(3, 2) + aa.substr(0, 2);
        var dt2 = bb.length === 10
            ? bb.substr(6, 4) + bb.substr(3, 2) + bb.substr(0, 2)
            : (parseInt(bb.substr(6, 2), 10) < 50 ? '20' : '19') + bb.substr(6, 2) + bb.substr(3, 2) + bb.substr(0, 2);
        return dt1 === dt2 ? 0 : (dt1 < dt2 ? -1 : 1);
    }

    function tsSortNumeric(a, b) {
        var aa = parseFloat(tsGetInnerText(a.cells[SORT_COLUMN_INDEX]));
        var bb = parseFloat(tsGetInnerText(b.cells[SORT_COLUMN_INDEX]));
        return (Number.isNaN(aa) ? 0 : aa) - (Number.isNaN(bb) ? 0 : bb);
    }

    function tsSortCaseInsensitive(a, b) {
        var aa = tsGetInnerText(a.cells[SORT_COLUMN_INDEX]).toLowerCase();
        var bb = tsGetInnerText(b.cells[SORT_COLUMN_INDEX]).toLowerCase();
        return aa === bb ? 0 : (aa < bb ? -1 : 1);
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
        var itm = tsGetInnerText(table.rows[1].cells[clid]).trim();
        var sortfn = tsSortCaseInsensitive;
        if (itm.match(/^\d\d[/-]\d\d[/-]\d\d(\d\d)?$/)) {
            sortfn = tsSortDate;
        }
        if (itm.match(/^[\d.]+$/)) {
            sortfn = tsSortNumeric;
        }
        SORT_COLUMN_INDEX = clid;
        var newRows = [];
        for (var j = 1; j < table.rows.length; j++) {
            newRows[j - 1] = table.rows[j];
        }
        newRows.sort(sortfn);
        var arrow;
        if (span.getAttribute('sortdir') === 'down') {
            arrow = '\u00a0\u00a0\u2191';
            newRows.reverse();
            span.setAttribute('sortdir', 'up');
        } else {
            arrow = '\u00a0\u00a0\u2193';
            span.setAttribute('sortdir', 'down');
        }
        for (var i = 0; i < newRows.length; i++) {
            if (!newRows[i].className || newRows[i].className.indexOf('sortbottom') === -1) {
                table.tBodies[0].appendChild(newRows[i]);
            }
        }
        for (var m = 0; m < newRows.length; m++) {
            if (newRows[m].className && newRows[m].className.indexOf('sortbottom') !== -1) {
                table.tBodies[0].appendChild(newRows[m]);
            }
        }
        var allspans = document.getElementsByTagName('span');
        for (var k = 0; k < allspans.length; k++) {
            if (allspans[k].className === 'sortarrow' && getParent(allspans[k], 'table') === getParent(lnk, 'table')) {
                allspans[k].textContent = '';
            }
        }
        span.textContent = arrow;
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
        var usefav = config.usefav || '';
        var favid = config.favid || '';
        if (usefav === 'true' && favid && favid !== 'null') {
            useFav2(favid);
        }
    }

    function renderRxStage() {
        document.getElementById('rxText').style.display = '';
        document.getElementById('prescriptionStageSet').style.display = '';
    }

    function moveDrug(direction, drugId, swapDrugId, demographicNo) {
        window.CarlosAjax.request(ctx + '/rx/reorderDrug', {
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

    function moveDrugDown(drugId, swapDrugId, demographicNo) {
        moveDrug('down', drugId, swapDrugId, demographicNo);
    }

    function moveDrugUp(drugId, swapDrugId, demographicNo) {
        moveDrug('up', drugId, swapDrugId, demographicNo);
    }

    function showPreviousPrints(scriptNo) {
        window.popupWindow(720, 700, ctx + '/rx/ViewShowPreviousPrints?scriptNo=' + scriptNo, 'ShowPreviousPrints');
    }

    var lst;
    function cngClass(obj) {
        var current = document.getElementById('selected_default');
        if (current) {
            current.removeAttribute('style');
        }
        if (lst) {
            lst.className = '';
        }
        obj.className = 'selected';
        lst = obj;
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
            window.CarlosAjax.request(ctx + '/rx/ViewCompleteMedRec', {
                method: 'post',
                parameters: 'demographicNo=' + demoNo,
                onSuccess: function () {
                    window.alert(jsMsg.medRecCompleted);
                }
            });
        }
    }

    function printDrugProfile() {
        var ids = [];
        window.jQuery("input[type='checkbox'][id ^= 'reRxCheckBox']").each(function () {
            if (window.jQuery(this).is(':checked')) {
                ids.push(window.jQuery(this).attr('name').substring(9));
            }
        });
        var url = ctx + '/rx/ViewPrintDrugProfile2' + (ids.length > 0 ? '?ids=' + ids.join(',') : '');
        window.popupWindow(720, 700, url, 'PrintDrugProfile');
    }

    function changeLt(element, drugId) {
        if (window.confirm(ds.msgChangeLongTermConfirm || '') !== true) {
            checkboxRevertStatus(element);
            return;
        }
        var data = 'ltDrugId=' + encodeURIComponent(drugId) + '&isLongTerm=' + element.checked +
            '&originalVersion=' + encodeURIComponent(element.dataset.version) + '&rand=' + Math.floor(Math.random() * 10001);
        window.CarlosAjax.request(ctx + '/rx/updateLongTermStatus', Object.assign({
            method: 'post',
            parameters: data,
            onSuccess: function (transport) {
                var json = null;
                try {
                    json = JSON.parse(transport.responseText);
                } catch (_e) {
                    checkboxRevertStatus(element);
                    return;
                }
                if (json && (json.success === 'true' || json.success === true)) {
                    refreshDrugProfile();
                } else {
                    checkboxRevertStatus(element);
                    if (json && json.error === 'TREATMENT_TYPE_REQUIRES_REVIEW') {
                        window.alert(ds.msgReviewTreatmentType || '');
                    }
                }
            },
            onFailure: function (transport) {
                checkboxRevertStatus(element);
                if (transport && transport.status === 409) {
                    refreshDrugProfile();
                    window.alert(jsMsg.longTermConflict);
                }
            }
        }, typeof afterRxChecks === 'function' ? afterRxChecks.profileChangeOptions() : {}));
    }

    function checkboxRevertStatus(checkbox) {
        window.setTimeout(function () {
            checkbox.checked = !checkbox.checked;
        }, 500);
    }

    function checkReRxLongTerm() {
        if (window.location.href.indexOf('ltm=true') > -1) {
            rePrescribeLongTerm();
        }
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

    function ModalBox() {
        this.show = function (randomId, displaySRC, H, selection) {
            if (!document.getElementById('xmaskframe')) {
                var divFram = document.createElement('iframe');
                divFram.setAttribute('id', 'xmaskframe');
                divFram.setAttribute('name', 'xmaskframe');
                divFram.setAttribute('allowtransparency', 'false');
                document.body.appendChild(divFram);
                var divSty = divFram.style;
                divSty.position = 'fixed';
                divSty.top = '0px';
                divSty.right = '0px';
                divSty.width = '390px';
                divSty.backgroundColor = '#F5F5F5';
                divSty.zIndex = '45';
            }
            this.waitifrm = document.getElementById('xmaskframe');
            if (selection) {
                selection.guard(this.waitifrm);
            } else {
                this.waitifrm.onload = null;
            }
            this.waitifrm.setAttribute('src', window.RxPatientContext.withPatient(displaySRC + '?randomId=' + encodeURIComponent(randomId)));
            this.waitifrm.style.display = 'block';
            this.waitifrm.style.height = H;
            document.getElementById('dragifm').appendChild(this.waitifrm);
            this.waitifrm.style.display = '';
            this.waitifrm.classList.remove('carlos-fade-out');
        };
        this.hide = function () {
            var frame = document.getElementById('xmaskframe');
            if (frame) {
                frame.classList.add('carlos-fade-out');
                window.setTimeout(function () {
                    frame.style.display = 'none';
                }, 300);
            }
        };
    }
    var mb = new ModalBox();

    function hideMedHistory() {
        mb.hide();
    }

    function displayMedHistory(randomId) {
        var selection = window.rxHistorySelection(randomId);
        if (!selection && document.getElementById('set_' + randomId)) {
            return reportRefusedRequest({status: 409});
        }
        window.CarlosAjax.request(ctx + '/rx/writeScriptListPreviousInstructions', {
            method: 'post',
            parameters: 'randomId=' + randomId,
            synchronous: true,
            onSuccess: function () {
                mb.show(randomId, ctx + '/rx/ViewDisplayMedHistory', '200px', selection);
            }
        });
    }

    function displayInstructions(randomId) {
        displayMedHistory(randomId);
    }

    function updateMoreLess(elementId) {
        var el = document.getElementById(elementId);
        if (el) {
            el.textContent = el.textContent === 'more' ? 'less' : 'more';
        }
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
        window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/writeScriptChangeToCustomDrug', {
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
                    renderRxStage();
                } else if (!card.isConnected) {
                    restore(transport, true);
                }
            }
        });
    }

    function clearStashDisplay() {
        document.getElementById('rxText').textContent = '';
        selectedReRxIDs.length = 0;
        window.jQuery("input[type='checkbox'][id^='reRxCheckBox_']").prop('checked', false);
        updateReRxStageConfirmBoxVisibility();
        renderRxStage();
        document.getElementById('searchString').focus();
    }

    function resetStash() {
        window.CarlosAjax.request(ctx + '/rx/clearStash', {
            method: 'post',
            parameters: 'rand=' + Math.floor(Math.random() * 10001),
            onSuccess: clearStashDisplay,
            failureTimeoutMs: 15000,
            onComplete: afterRxChecks.beginRemoval(),
            onFailure: reportRefusedRemoval
        });
    }

    function iterateStash() {
        window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/writeScriptShowStash', {
            method: 'POST',
            parameters: 'rand=' + Math.floor(Math.random() * 10001),
            requestHeaders: {Accept: 'application/json'},
            evalScripts: true,
            insertion: 'bottom',
            onSuccess: function (data) {
                if (data.responseText) {
                    renderRxStage();
                }
            },
            onFailure: reportRefusedRequest,
            onComplete: function (transport) {
                if (transport.status >= 200 && transport.status < 300) {
                    beginInsertedCards();
                    checkFav();
                }
            }
        });
    }

    function rxPageSizeSelect() {
        var ranNumber = Math.round(Math.random() * 1000000);
        window.CarlosAjax.request(ctx + '/rx/GetRxPageSizeInfo?method=view', {
            method: 'post',
            parameters: 'demographicNo=' + demoNo + '&rand=' + ranNumber
        });
    }

    function reprint2(scriptNo) {
        window.CarlosAjax.request(ctx + '/rx/reprintPrescription', {
            method: 'post',
            postBody: 'scriptNo=' + scriptNo + '&rand=' + Math.floor(Math.random() * 10001),
            onSuccess: function () {
                popForm2(scriptNo);
            },
            onFailure: reportRefusedRequest
        });
        return false;
    }

    function deletePrescribe(randomId, draftRevision, onRemoved) {
        var card = document.getElementById('set_' + randomId);
        var data = 'randomId=' + encodeURIComponent(randomId) + '&draftRevision=' + encodeURIComponent(draftRevision);
        window.CarlosAjax.request(ctx + '/rx/deleteStashCard', {
            method: 'post',
            parameters: data,
            onSuccess: function () {
                if (!card || document.getElementById('set_' + randomId) !== card) {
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
            failureTimeoutMs: 15000,
            onComplete: afterRxChecks.beginRemoval()
        });
    }

    function useFav2(favoriteId) {
        var randomId = Math.round(Math.random() * 1000000);
        window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/stageFavorite', {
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

    function delete2(element) {
        if (window.confirm(jsMsg.confirmDeletePrescriptions)) {
            var id = element.id.split('_')[1];
            window.CarlosAjax.request(ctx + '/rx/deleteDrug', Object.assign({
                method: 'post',
                postBody: 'deleteRxId=' + element.id + '&rand=' + Math.floor(Math.random() * 10001),
                onSuccess: function () {
                    ['rxDate_', 'reRx_', 'del_', 'discont_', 'prescrip_'].forEach(function (prefix) {
                        document.getElementById(prefix + id).style.textDecoration = 'line-through';
                    });
                    reopenRxPage();
                },
                onFailure: reportRefusedDelete
            }, typeof afterRxChecks === 'function' ? afterRxChecks.profileChangeOptions() : {}));
        }
        return false;
    }

    function checkAllergy(id, atcCode, din) {
        var tableId = 'alleg_tbl_' + id;
        var table = document.getElementById(tableId);
        if (!table) {
            return;
        }
        function finish(result) {
            if (document.getElementById(tableId) !== table || table._rxAllergyCheck !== finish) {
                return;
            }
            delete table._rxAllergyCheck;
            window.CarlosAllergyAlert.render(document, id, result);
        }
        table._rxAllergyCheck = finish;
        window.CarlosAllergyAlert.render(document, id, {pending: true});
        var probe = window.CarlosAjax.request(ctx + '/rx/checkDrugAllergies', {
            method: 'post',
            postBody: 'demographicNo=' + demoNo + '&atcCode=' + encodeURIComponent(atcCode) + '&din=' + encodeURIComponent(din || ''),
            requestHeaders: {Accept: 'application/json'},
            onSuccess: function (transport) {
                var result = null;
                try {
                    result = JSON.parse(transport.responseText);
                } catch (_e) {
                    result = null;
                }
                finish(result);
            },
            onFailure: function () {
                finish(null);
            }
        });
        probe.onabort = probe.ontimeout = function () {
            finish(null);
        };
        probe.timeout = 15000;
    }

    function checkIfInactive(id, dinNumber) {
        var target = document.getElementById('inactive_' + id);
        if (!target) {
            return;
        }
        target.setAttribute('role', 'status');
        target.textContent = 'Checking drug status\u2026';
        function unavailable() {
            target.textContent = 'Drug status could not be checked. Please verify before prescribing.';
        }
        window.CarlosAjax.request(ctx + '/rx/searchDrugInactiveDate', {
            method: 'post',
            postBody: 'din=' + encodeURIComponent(dinNumber),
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
            },
            onFailure: unavailable
        });
    }

    function discontinue(_event, element) {
        var id = element.id.split('_')[1];
        var panel = document.getElementById('discontinueUI');
        var reason = document.getElementById('disReason');
        document.getElementById('disDrugId').value = id;
        document.getElementById('disDrug').textContent = document.getElementById('prescrip_' + id).textContent;
        reason.value = '';
        document.getElementById('disComment').value = '';
        document.getElementById('disReasonRequired').hidden = true;
        document.getElementById('discontinueChanged').hidden = true;
        panel.style.display = '';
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
        window.CarlosAjax.request(ctx + '/rx/discontinueDrug', Object.assign({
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
                    document.getElementById('discontinueUI').style.display = 'none';
                }
                document.getElementById('rxDate_' + json.id).style.textDecoration = 'line-through';
                document.getElementById('reRx_' + json.id).style.textDecoration = 'line-through';
                document.getElementById('del_' + json.id).style.textDecoration = 'line-through';
                document.getElementById('discont_' + json.id).textContent = json.reason;
                document.getElementById('prescrip_' + json.id).style.textDecoration = 'line-through';
                if (typeof afterRxChecks !== 'function') {
                    updateCurrentInteractions();
                }
            },
            onFailure: function (transport) {
                if (transport && transport.status === 409 && transport.responseJSON &&
                        transport.responseJSON.error === 'STALE_RX_DISCONTINUE') {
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
        }, typeof afterRxChecks === 'function' ? afterRxChecks.profileChangeOptions() : {}));
    }

    function rePrescribeLongTerm() {
        window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/rePrescribeAllLongTerm', {
            onFailure: reportRefusedRequest,
            method: 'post',
            parameters: 'demoNo=' + demoNo + '&showall=' + Boolean(config.showAll),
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
            window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/writeScriptNewCustomNote', {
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
            window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/writeScriptNewCustomDrug', {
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
        try {
            var preview = ctx + (saveAndPrint === true ? '/rx/viewScriptWithStamp' : '/rx/viewScript') + '?scriptId=' + scriptId;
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
            iframe.style.cssText = 'width:100%;height:890px;border:none;display:block;';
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
            modalDialog.style.maxWidth = '980px';
            var closeBtn = document.getElementById('carlosModalCloseBtn');
            closeBtn.textContent = ds.msgEditRx || '';
            closeBtn.onclick = null;
            var modalEl = document.getElementById('carlosModal');
            var existingModal = window.bootstrap.Modal.getInstance(modalEl);
            if (existingModal) {
                existingModal.dispose();
            }
            new window.bootstrap.Modal(modalEl).show();
        } catch (er) {
            if (typeof window.oscarLog === 'function') {
                window.oscarLog(er);
            }
        }
    }

    var drugProfile = document.getElementById('drugProfile');
    var rxProfileLoader = window.RxProfileLoader.create({
        updater: window.CarlosAjax.updater,
        url: ctx + '/rx/ViewListDrugs',
        demographicNo: demoNo,
        loading: function (loading) {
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
        rxProfileLoader.refresh();
    }

    var rxInteractionCheck = window.RxInteractionWarnings.create({
        document: document,
        url: ctx + '/rx/interactionWarnings?demographicNo=' + demoNo,
        fetch: window.fetch.bind(window),
        setTimeout: window.setTimeout.bind(window),
        clearTimeout: window.clearTimeout.bind(window)
    });

    function updateCurrentInteractions() {
        if (afterRxChecks && countStagedMedications() === 0) {
            afterRxChecks.clearNotice();
        }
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
        window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/writeScriptNewDrug', {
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
        if (!card || !revision) {
            reportRefusedRequest({status: 409});
            return;
        }
        var noSubs = document.getElementById('nosubs_' + randomId);
        var favoriteNoSubstitutions = noSubs ? noSubs.checked : undefined;
        if (card._rxSavingFavorite) {
            return;
        }
        var formChoice = card.querySelector('select[name^="drugForm_"]');
        var favoriteDrugForm = formChoice ? formChoice.value : undefined;
        card._rxSavingFavorite = true;
        function saveReviewedCard() {
            var liveRev = document.getElementById('draftRevision_' + randomId);
            if (document.getElementById('set_' + randomId) !== card ||
                    (noSubs ? noSubs.checked : undefined) !== favoriteNoSubstitutions ||
                    (formChoice ? formChoice.value : undefined) !== favoriteDrugForm ||
                    !liveRev || liveRev.value !== revision || card._rxCalculationConflict ||
                    Object.keys(card._rxCalculationErrors || {}).length ||
                    Object.keys(card._rxFailedPropertyEdits || {}).length ||
                    (card._rxPolicy && card._rxPolicy.length) || card.querySelector('[aria-invalid="true"]')) {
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
            if ((field ? field.value : undefined) !== reviewedName ||
                    (field && field.dataset.customNote !== undefined &&
                        reviewedName !== (field._rxAcceptedName != null ? field._rxAcceptedName : field.defaultValue))) {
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
                draftRevision: revision,
                calculationAck: ackEl ? ackEl.value : ''
            });
            if (noSubs) {
                data.set('favoriteNoSubstitutions', String(favoriteNoSubstitutions));
            }
            if (formChoice) {
                data.set('favoriteDrugForm', favoriteDrugForm);
            }
            window.CarlosAjax.request(ctx + '/rx/addFavorite', {
                method: 'post',
                parameters: data.toString(),
                onFailure: function (transport) {
                    card._rxSavingFavorite = false;
                    reportRefusedRequest(transport);
                },
                onSuccess: function () {
                    window.location.href = window.RxPatientContext.withPatient(ctx + '/rx/choosePatient');
                }
            });
        }
        saveReviewedCard();
    }

    function setSearchedDrug(drugId, name) {
        var randomId = Math.round(Math.random() * 1000000);
        var params = 'demographicNo=' + demoNo + '&drugId=' + encodeURIComponent(drugId) +
            '&text=' + encodeURIComponent(name) + '&randomId=' + randomId;
        window.CarlosAjax.updater({success: 'rxText'}, ctx + '/rx/writeScriptNewDrug', {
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

    function removeReRxDrugId(drugId, onRemoved, onFailure, onComplete) {
        if (drugId != null) {
            window.CarlosAjax.request(ctx + '/rx/writeScriptRemoveFromReRxList', {
                method: 'post',
                parameters: 'reRxDrugId=' + encodeURIComponent(drugId) + '&rand=' + Math.floor(Math.random() * 10001),
                onSuccess: onRemoved,
                onComplete: onComplete,
                failureTimeoutMs: 15000,
                onFailure: onFailure || reportRefusedRemoval
            });
        }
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

    function updateReRxStatusForPrescribedDrug(element, drugId) {
        var uiRefId = element.id.split('_')[1];
        if (drugId == null || uiRefId == null) {
            return;
        }
        if (element.checked === true) {
            addDrugToReRxListInSession(uiRefId, drugId);
            selectedReRxIDs.push(drugId);
        } else {
            removeDrugFromReRxList(drugId);
        }
        updateReRxStageConfirmBoxVisibility();
    }

    function updateReRxStageConfirmBoxVisibility() {
        var count = selectedReRxIDs.length;
        document.getElementById('selectedCount').innerText = count;
        var confirmBox = document.getElementById('reRxConfirmBox');
        if (count > 0) {
            confirmBox.classList.add('show');
        } else {
            confirmBox.classList.remove('show');
        }
    }

    function cancelAndClearSelection(onCleared) {
        var selected = selectedReRxIDs.slice();
        if (selected.length === 0) {
            if (typeof onCleared === 'function') {
                onCleared();
            }
            return;
        }
        var remaining = selected.length;
        var failed = false;
        selected.forEach(function (drugId) {
            removeReRxDrugId(drugId, function () {
                var checkbox = document.getElementById('reRxCheckBox_' + drugId);
                if (checkbox) {
                    checkbox.checked = false;
                }
                selectedReRxIDs = selectedReRxIDs.filter(function (id) {
                    return id !== drugId;
                });
                window.selectedReRxIDs = selectedReRxIDs;
                updateReRxStageConfirmBoxVisibility();
                remaining--;
                if (remaining === 0 && !failed && typeof onCleared === 'function') {
                    onCleared();
                }
            }, function () {
                failed = true;
                remaining--;
                reportRefusedRemoval();
            });
        });
    }

    function stageSelectedReRxMedications() {
        var selected = selectedReRxIDs.slice();
        if (selected.length === 0) {
            return;
        }
        rePrescribeMulti(selected, function () {
            selectedReRxIDs = selectedReRxIDs.filter(function (id) {
                return !selected.includes(id);
            });
            window.selectedReRxIDs = selectedReRxIDs;
            updateReRxStageConfirmBoxVisibility();
        });
    }

    function rePrescribeMulti(drugIds, onStaged) {
        var url = ctx + '/rx/rePrescribeSelected';
        window.CarlosAjax.updater({success: 'rxText'}, url, {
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
                if (transport.status >= 200 && transport.status < 300) {
                    beginInsertedCards();
                    renderRxStage();
                    if (onStaged) {
                        onStaged();
                    }
                }
            }
        });
    }

    function addDrugToReRxListInSession(uiRefId, drugId) {
        window.CarlosAjax.request(ctx + '/rx/writeScriptAddToReRxList', {
            method: 'post',
            parameters: 'reRxDrugId=' + encodeURIComponent(drugId) + '&rand=' + uiRefId,
            onFailure: function () {
                var checkbox = document.getElementById('reRxCheckBox_' + drugId);
                if (checkbox) {
                    checkbox.checked = false;
                }
                selectedReRxIDs = selectedReRxIDs.filter(function (id) {
                    return id !== drugId;
                });
                window.selectedReRxIDs = selectedReRxIDs;
                updateReRxStageConfirmBoxVisibility();
                reportRefusedRequest();
            }
        });
    }

    function removeDrugFromReRxList(drugId) {
        removeReRxDrugId(drugId, function () {
            selectedReRxIDs = selectedReRxIDs.filter(function (id) {
                return id !== drugId;
            });
            window.selectedReRxIDs = selectedReRxIDs;
            updateReRxStageConfirmBoxVisibility();
            var stagingPane = document.getElementById('rxText');
            if (stagingPane) {
                stagingPane.querySelectorAll('fieldset[data-drug-ref-id]').forEach(function (card) {
                    if (card.getAttribute('data-drug-ref-id') === String(drugId)) {
                        card.remove();
                    }
                });
            }
        }, function () {
            var checkbox = document.getElementById('reRxCheckBox_' + drugId);
            if (checkbox) {
                checkbox.checked = true;
            }
            reportRefusedRemoval();
        }, afterRxChecks.beginRemoval());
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
                var checkbox = document.getElementById('reRxCheckBox_' + drugId);
                if (checkbox) {
                    checkbox.checked = false;
                }
            }
        });
    }

    function countStagedMedications() {
        var form = document.getElementById('drugForm');
        return form ? form.querySelectorAll('input[name^="drugName_"]').length : 0;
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
        if (selectedReRxIDs.length === 0) {
            onConfirm();
            return;
        }
        if (window.confirm(buildConfirmationMessage(selectedReRxIDs.length))) {
            cancelAndClearSelection(onConfirm);
        }
    }

    function reopenRxPage() {
        window.location.href = window.RxPatientContext.withPatient(ctx + '/rx/choosePatient');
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
        var firstUnanswered = null;
        window.jQuery("fieldset[id^='set_']").each(function () {
            var randId = window.jQuery(this).attr('id').replace('set_', '');
            if (!isMedTermChecked(randId) && firstUnanswered === null) {
                firstUnanswered = randId;
            }
        });
        if (firstUnanswered === null) {
            return true;
        }
        window.alert(jsMsg.reviewDrugSpecifyTerm);
        window.jQuery('#longTermY_' + firstUnanswered).focus();
        return false;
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
        }
    }

    window.saveLinks = saveLinks;
    window.buildRoute = buildRoute;
    window.popupRxSearchWindow = popupRxSearchWindow;
    window.popupRxReasonWindow = popupRxReasonWindow;
    window.sortables_init = sortablesInit;
    window.ts_makeSortable = tsMakeSortable;
    window.ts_getInnerText = tsGetInnerText;
    window.ts_resortTable = tsResortTable;
    window.getParent = getParent;
    window.addEvent = addEvent;
    window.checkFav = checkFav;
    window.renderRxStage = renderRxStage;
    window.moveDrug = moveDrug;
    window.moveDrugDown = moveDrugDown;
    window.moveDrugUp = moveDrugUp;
    window.showPreviousPrints = showPreviousPrints;
    window.CngClass = cngClass;
    window.toggleStartDateUnknown = toggleStartDateUnknown;
    window.completeMedRec = completeMedRec;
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
    window.iterateStash = iterateStash;
    window.rxPageSizeSelect = rxPageSizeSelect;
    window.reprint2 = reprint2;
    window.deletePrescribe = deletePrescribe;
    window.useFav2 = useFav2;
    window.calculateRxData = calculateRxData;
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
    window.addFav = addFav;
    window.setSearchedDrug = setSearchedDrug;
    window.removeReRxDrugId = removeReRxDrugId;
    window.reportRefusedRemoval = reportRefusedRemoval;
    window.reportRefusedRequest = reportRefusedRequest;
    window.reportRefusedDelete = reportRefusedDelete;
    window.updateReRxStatusForPrescribedDrug = updateReRxStatusForPrescribedDrug;
    window.updateReRxStageConfirmBoxVisibility = updateReRxStageConfirmBoxVisibility;
    window.cancelAndClearSelection = cancelAndClearSelection;
    window.stageSelectedReRxMedications = stageSelectedReRxMedications;
    window.rePrescribeMulti = rePrescribeMulti;
    window.addDrugToReRxList = addDrugToReRxListInSession;
    window.addDrugToReRxListInSession = addDrugToReRxListInSession;
    window.removeDrugFromReRxList = removeDrugFromReRxList;
    window.removePrescribingDrug = removePrescribingDrug;
    window.countStagedMedications = countStagedMedications;
    window.afterRxChecks = afterRxChecks;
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

    refreshDrugProfile();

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
            var panel = document.getElementById('statusDisplay');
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
                alertNode.style.color = 'red';
                alertNode.style.fontWeight = 'bold';
                alertNode.style.flexBasis = '100%';
                alertNode.style.textAlign = 'right';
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
        iterateStash();
        rxPageSizeSelect();
        checkReRxLongTerm();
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
            'rx-search.print-profile': function (_control, event) {
                event.preventDefault();
                printDrugProfile();
            },
            'rx-search.toggle-reprints': function (_control, event) {
                event.preventDefault();
                var rp = document.getElementById('reprint');
                rp.style.display = rp.style.display === 'none' ? '' : 'none';
            },
            'rx-search.represcribe-lt': function (_control, event) {
                event.preventDefault();
                rePrescribeLongTerm();
            },
            'rx-search.timeline-profile': function (_control, event) {
                event.preventDefault();
                window.popupWindow(720, 920, ctx + '/rx/ViewChartDrugProfile?demographic_no=' + demoNo, 'PrintDrugProfile2');
            },
            'rx-search.reprint-script': function (control, event) {
                event.preventDefault();
                reprint2(control.dataset.scriptNo);
            },
            'rx-search.previous-prints': function (control, event) {
                event.preventDefault();
                showPreviousPrints(control.dataset.scriptNo);
            },
            'rx-search.select-view': function (control, event) {
                event.preventDefault();
                selectDrugProfile(control.dataset.view, control);
            },
            'rx-search.change-view': function (_control, event) {
                event.preventDefault();
                window.popupPage(230, 860, ctx + '/viewRxProfileView');
            },
            'rx-search.discontinue-cancel': function () {
                document.getElementById('discontinueUI').style.display = 'none';
            },
            'rx-search.discontinue-confirm': function () {
                discontinue2(
                    document.getElementById('disDrugId').value,
                    document.getElementById('disReason').value,
                    document.getElementById('disComment').value,
                    document.getElementById('disDrug').textContent
                );
            },
            'rx-search.hide-layer': function (_control, event) {
                event.preventDefault();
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
