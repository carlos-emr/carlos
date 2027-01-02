/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for WEB-INF/jsp/rx/ViewScript2.jsp without inline scripts,
 * event-handler attributes, or javascript: URLs.
 */
(function () {
    'use strict';

    var configEl = document.getElementById('rxViewScriptConfig');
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
    var viewScriptDemographicNo = String(config.demographicNo);
    var viewScriptChartContext = config.chartContext || '';
    var satelliteAddresses = Array.isArray(config.satelliteAddresses) ? config.satelliteAddresses : [];
    var rxFaxEnabled = Boolean(config.rxFaxEnabled);

    window.POLL_TIME = 1500;
    window.counter = 0;
    window.isRxFaxEnabled = String(rxFaxEnabled);
    window.pendingNotesSave = Promise.resolve();
    window.pendingFaxCancellation = null;
    window.savedAdditionalNotesHash = config.savedAdditionalNotesHash || '';
    window.notesConflict = false;
    window.faxScriptNo = config.scriptId || '';
    window.hasPreview = Boolean(config.hasPreview);
    window.isReprint = Boolean(config.isReprint);
    window.faxSubmissionPending = false;
    window.faxSubmissionUncertain = false;
    window.faxPreviewReloading = false;
    window.faxNotesState = null;
    window.faxQueued = false;
    window.faxPasteRetryText = null;
    window.lastFaxPasteText = null;
    window.faxPasteCanRetry = false;
    window.faxPasteRetryPending = false;
    window.isSignatureDirty = false;
    window.isSignatureSaved = false;
    window.signatureAssociationPending = false;
    window.signatureAssociationFailed = false;
    window.signatureAssociationSequence = 0;
    window.signatureAssociationQueue = Promise.resolve();
    if (rxFaxEnabled) {
        window.hasFaxNumber = Boolean(config.hasPharmacyFax);
        window.hasFaxSenderAccount = Boolean(config.hasFaxSenderAccount);
        window.canFaxScript = Boolean(config.canFaxScript);
        window.hasStoredSignature = Boolean(config.hasStoredSignature);
    }
    window.requestIdKey = config.signatureRequestId || '';
    window.rxToPaste = null;
    window.initialPharmacy = config.initialPharmacy || null;
    window.pharmacyPreviewHtml = '';

    function getCsrfToken() {
        var el = document.querySelector('input[name="CSRF-TOKEN"]');
        if (!el) {
            console.warn('CSRF-TOKEN hidden input not found. POST requests will be rejected.');
            return '';
        }
        return el.value;
    }

    function cancelPendingFax() {
        if (window.pendingFaxCancellation) {
            var cancel = window.pendingFaxCancellation;
            window.pendingFaxCancellation = null;
            cancel();
        }
    }

    function bindFaxModalCancellation() {
        var modal;
        try {
            modal = window.parent.document.getElementById('carlosModal');
        } catch (_error) {
            return;
        }
        if (!modal) {
            return;
        }
        modal.addEventListener('hide.bs.modal', cancelPendingFax);
        window.addEventListener('pagehide', function (event) {
            cancelPendingFax();
            if (!event.persisted) {
                modal.removeEventListener('hide.bs.modal', cancelPendingFax);
            }
        });
    }

    function resetStash() {
        cancelPendingFax();
        var url = ctx + '/rx/clearStash';
        return window.fetch(url, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': getCsrfToken()
            },
            credentials: 'same-origin',
            body: 'demographicNo=' + viewScriptDemographicNo
        }).then(function (response) {
            if (!response.ok || response.redirected) {
                throw new Error('Prescription reset was refused');
            }
            if (typeof window.parent.clearStashDisplay === 'function') {
                window.parent.clearStashDisplay();
                var modalElement = window.parent.document.getElementById('carlosModal');
                var modalApi = window.parent.bootstrap || (typeof window.bootstrap !== 'undefined' ? window.bootstrap : null);
                var modal = modalElement && modalApi && modalApi.Modal ? modalApi.Modal.getInstance(modalElement) : null;
                if (modal && modalElement.classList.contains('show')) {
                    var hideAfterOpening = function () {
                        modal.hide();
                    };
                    modalElement.addEventListener('shown.bs.modal', hideAfterOpening, {once: true});
                    modalElement.addEventListener('hidden.bs.modal', function () {
                        modalElement.removeEventListener('shown.bs.modal', hideAfterOpening);
                    }, {once: true});
                    modal.hide();
                }
            } else {
                window.location.href = window.RxPatientContext.withPatient(
                    ctx + '/rx/choosePatient?demographicNo=' + viewScriptDemographicNo
                );
            }
            return true;
        }).catch(function () {
            window.alert(msgs.msgRemoveRefused || '');
            return false;
        });
    }

    function printHalfLetter(method, scriptId) {
        if (!window.hasPreview || !window.frames.preview ||
                window.signatureAssociationPending || window.signatureAssociationFailed) {
            return;
        }
        onPrint2(method, scriptId, null, false, null, null, 'PageSize.HALFLETTER');
    }

    function onPrint2(method, scriptId, faxDocumentId, pasteAfterSuccess, capturedPasteText,
            previousUnloadHandler, pageSizeOverride) {
        if (method === 'oscarRxFax' && (window.faxQueued || window.faxSubmissionUncertain ||
                window.faxPreviewReloading || window.signatureAssociationPending || window.signatureAssociationFailed)) {
            return false;
        }
        var useSC = false;
        var scAddress = '';
        var rxPageSize = pageSizeOverride || document.getElementById('printPageSize').value;
        var addressSel = document.getElementById('addressSel');
        if (addressSel && satelliteAddresses.length > 0) {
            var idx = Number(addressSel.value);
            if (Number.isInteger(idx) && idx >= 0 && idx < satelliteAddresses.length) {
                useSC = true;
                scAddress = encodeURIComponent(satelliteAddresses[idx]);
            }
        }
        var action = config.pdfActionBase + '?__title=Rx&__method=' + method + '&useSC=' + useSC +
            '&scAddress=' + scAddress + '&rxPageSize=' + rxPageSize + '&scriptId=' + scriptId;
        var previewForm;
        try {
            var frame = document.getElementById('preview');
            previewForm = frame && frame.contentWindow.document.getElementById('preview2Form');
        } catch (_previewAccessError) {
            previewForm = null;
        }
        if (!previewForm) {
            if (method === 'oscarRxFax') {
                resetFailedFaxSubmission(previousUnloadHandler);
            }
            var notice = document.getElementById('rxPreviewLoading');
            if (notice) {
                notice.hidden = false;
            }
            return false;
        }
        if (method === 'oscarRxFax') {
            if (!matchesFaxPreview(previewForm)) {
                window.hasPreview = false;
                resetFailedFaxSubmission(previousUnloadHandler);
                document.getElementById('faxPreviewChanged').hidden = false;
                return false;
            }
            var faxPostStarted = false;
            var cancelled = false;
            var cancelDeferred = function () {
                cancelled = true;
                resetFailedFaxSubmission(previousUnloadHandler);
            };
            window.pendingFaxCancellation = cancelDeferred;
            var stopFaxResultWait = function () {};
            window.pendingNotesSave.then(function () {
                if (cancelled) {
                    return;
                }
                if (window.pendingFaxCancellation === cancelDeferred) {
                    window.pendingFaxCancellation = null;
                }
                previewForm.target = '';
                previewForm.action = action;
                previewForm.querySelector('#pdfId').value = faxDocumentId;
                var previewFrame = document.getElementById('preview');
                var confirmationTimeout;
                stopFaxResultWait = function () {
                    clearTimeout(confirmationTimeout);
                    previewFrame.removeEventListener('load', faxResultHandler);
                };
                var faxResultHandler = function () {
                    try {
                        var faxSucceeded = window.frames.preview.document.getElementById('fax-success');
                        var faxFailed = window.frames.preview.document.getElementById('fax-failure');
                        if (!faxSucceeded && !faxFailed) {
                            if (!window.frames.preview.document.getElementById('preview2Form')) {
                                stopFaxResultWait();
                                markFaxSubmissionUncertain(capturedPasteText);
                            }
                            return;
                        }
                        stopFaxResultWait();
                        if (faxSucceeded) {
                            window.faxQueued = true;
                            if (pasteAfterSuccess) {
                                printPaste2Parent(false, true, true, capturedPasteText).then(function (pasted) {
                                    if (pasted) {
                                        window.setTimeout(function () {
                                            window.top.close();
                                        }, 3000);
                                    } else {
                                        enterFaxPasteRecovery(window.lastFaxPasteText || capturedPasteText);
                                    }
                                }, function (e) {
                                    console.error('Encounter paste failed after the fax was queued', e);
                                    enterFaxPasteRecovery(window.lastFaxPasteText || capturedPasteText);
                                });
                            } else {
                                window.setTimeout(function () {
                                    window.top.close();
                                }, 3000);
                            }
                        } else {
                            if (faxFailed.dataset && faxFailed.dataset.stalePreview === 'true') {
                                window.hasPreview = false;
                                resetFailedFaxSubmission(previousUnloadHandler);
                                document.getElementById('faxPreviewChanged').hidden = false;
                                return;
                            }
                            resetFailedFaxSubmission(previousUnloadHandler);
                            restoreFaxPreviewAfterFailure();
                        }
                    } catch (e) {
                        stopFaxResultWait();
                        markFaxSubmissionUncertain(capturedPasteText);
                        console.error('Could not confirm fax result', e);
                    }
                };
                previewFrame.addEventListener('load', faxResultHandler);
                confirmationTimeout = window.setTimeout(function () {
                    stopFaxResultWait();
                    markFaxSubmissionUncertain(capturedPasteText);
                }, 120000);
                faxPostStarted = true;
                previewForm.submit();
            }).catch(function (e) {
                if (window.pendingFaxCancellation === cancelDeferred) {
                    window.pendingFaxCancellation = null;
                }
                if (cancelled) {
                    return;
                }
                stopFaxResultWait();
                if (faxPostStarted) {
                    markFaxSubmissionUncertain(capturedPasteText);
                    console.error('Fax submission outcome is unknown', e);
                    return;
                }
                console.error('Additional notes save failed; fax cancelled', e);
                window.alert(msgs.msgNoteSaveFailed || '');
                resetFailedFaxSubmission(previousUnloadHandler);
            });
        } else {
            previewForm.action = action;
            previewForm.target = '_blank';
            previewForm.submit();
        }
        return true;
    }

    function setComment() {
        if (!window.hasPreview || !window.frames.preview) {
            return;
        }
        var previewDocument;
        try {
            previewDocument = window.frames.preview.document;
        } catch (_previewAccessError) {
            return;
        }
        if (!previewDocument) {
            return;
        }
        var editor = document.getElementById('additionalNotes');
        var initialComment = editor ? editor.value : (config.comment || '');
        var notes = previewDocument.getElementById('additNotes');
        if (notes) {
            notes.style.whiteSpace = 'pre-wrap';
            notes.textContent = initialComment;
        }
        var notesInput = previewDocument.getElementsByName('additNotes')[0];
        if (notesInput) {
            notesInput.value = initialComment.replace(/\n/g, '\r\n');
        }
    }

    function setDefaultAddr() {
        var url = ctx + '/rx/ViewSetDefaultAddr';
        var ranNumber = Math.round(Math.random() * 1000000);
        var addr = encodeURIComponent(document.getElementById('addressSel').value);
        window.fetch(url, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': getCsrfToken()
            },
            credentials: 'same-origin',
            body: 'addr=' + addr + '&rand=' + ranNumber
        });
    }

    function addNotes() {
        if (window.faxSubmissionPending || window.faxQueued || window.faxSubmissionUncertain || window.faxPreviewReloading) {
            if (window.faxNotesState) {
                window.faxNotesState.notes.value = window.faxNotesState.value;
            }
            return false;
        }
        var url = ctx + '/rx/ViewAddRxComment';
        var ranNumber = Math.round(Math.random() * 1000000);
        var rawComment = document.getElementById('additionalNotes').value;
        var params = 'scriptNo=' + encodeURIComponent(window.faxScriptNo) +
            '&comment=' + encodeURIComponent(rawComment) + '&rand=' + ranNumber;
        var saveWarning = document.getElementById('additionalNotesSaveError');
        if (saveWarning) {
            saveWarning.hidden = true;
        }
        window.pendingNotesSave = window.pendingNotesSave.catch(function () {
            return undefined;
        }).then(function () {
            return window.fetch(url, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': getCsrfToken()
                },
                credentials: 'same-origin',
                body: params + '&originalCommentHash=' + encodeURIComponent(window.savedAdditionalNotesHash)
            }).then(function (response) {
                if (response.status === 409) {
                    window.notesConflict = true;
                }
                if (!response.ok || response.redirected || !response.headers ||
                        response.headers.get('X-Carlos-Rx-Comment') !== 'written' ||
                        !/^[a-f0-9]{64}$/.test(response.headers.get('X-Carlos-Rx-Comment-Hash'))) {
                    throw new Error('ViewAddRxComment returned HTTP ' + response.status);
                }
                window.savedAdditionalNotesHash = response.headers.get('X-Carlos-Rx-Comment-Hash');
                window.notesConflict = false;
            });
        });
        var currentNotesSave = window.pendingNotesSave;
        currentNotesSave.then(function () {
            if (window.pendingNotesSave === currentNotesSave && saveWarning) {
                saveWarning.hidden = true;
            }
        }, function () {
            if (window.pendingNotesSave === currentNotesSave) {
                window.notesConflict = true;
                if (saveWarning) {
                    saveWarning.hidden = false;
                }
            }
        });
        try {
            var previewFrame = window.frames.preview;
            var previewDocument = previewFrame && previewFrame.document;
            if (previewDocument) {
                var additNotesEl = previewDocument.getElementById('additNotes');
                if (additNotesEl) {
                    additNotesEl.style.whiteSpace = 'pre-wrap';
                    additNotesEl.textContent = rawComment;
                }
                var additNotesInput = previewDocument.getElementsByName('additNotes')[0];
                if (additNotesInput) {
                    additNotesInput.value = rawComment.replace(/\n/g, '\r\n');
                }
            }
        } catch (_previewError) {
            // Do not turn a preview access failure into a failed or duplicated save.
        }
    }

    function printIframe() {
        if (window.notesConflict) {
            document.getElementById('additionalNotesSaveError').hidden = false;
            return false;
        }
        if (!window.hasPreview || !window.frames.preview) {
            return;
        }
        var previewFrame = window.frames.preview;
        try {
            if (!previewFrame.document || !previewFrame.document.getElementById('preview2Form')) {
                var notice = document.getElementById('rxPreviewLoading');
                if (notice) {
                    notice.hidden = false;
                }
                return false;
            }
        } catch (_previewAccessError) {
            var inaccessibleNotice = document.getElementById('rxPreviewLoading');
            if (inaccessibleNotice) {
                inaccessibleNotice.hidden = false;
            }
            return false;
        }
        if (navigator.appName === 'Microsoft Internet Explorer') {
            window.alert(msgs.msgMsieNotPermitted || '');
        } else {
            if (typeof window.onbeforeunload === 'function') {
                window.onbeforeunload = null;
            }
            previewFrame.focus();
            previewFrame.print();
            window.self.onfocus = function () {
                window.self.setTimeout(function () {
                    window.self.parent.close();
                }, 1000);
            };
            window.self.focus();
        }
    }

    function printPaste2Parent(print, fax, pasteRx, capturedPasteText, useCapturedPasteTextAsIs) {
        if (window.notesConflict) {
            document.getElementById('additionalNotesSaveError').hidden = false;
            return Promise.resolve(false);
        }
        if (window.faxSubmissionUncertain || window.faxPreviewReloading ||
                ((window.isReprint || !window.hasPreview || window.faxQueued || window.faxSubmissionPending) && !fax)) {
            return Promise.resolve(false);
        }
        try {
            if (!fax && (!window.frames.preview || !window.frames.preview.document ||
                    !window.frames.preview.document.getElementById('preview2Form'))) {
                var loadingNotice = document.getElementById('rxPreviewLoading');
                if (loadingNotice) {
                    loadingNotice.hidden = false;
                }
                return Promise.resolve(false);
            }
        } catch (_previewAccessError) {
            document.getElementById('rxPreviewLoading').hidden = false;
            return Promise.resolve(false);
        }
        window.faxPasteCanRetry = true;
        try {
            var text = '';
            if (fax && pasteRx && useCapturedPasteTextAsIs && typeof capturedPasteText === 'string') {
                text = capturedPasteText;
            } else {
                if (config.pasteAsterisk) {
                    text += '**********************************************************************************\n';
                }
                if (print) {
                    text += 'Prescribed and printed by ' + (config.loggedInProviderName || '') + '\n';
                } else if (fax) {
                    text = '[Rx faxed to ' + (config.prefPharmacy || '') + ' Fax#: ' + (config.pharmacyFax || '') +
                        (config.pharmacyPhoneSegment || '') +
                        ' prescribed by ' + (config.loggedInProviderName || '') +
                        ', ' + (config.faxTimestamp || '') + ']\n';
                }
                if (pasteRx) {
                    if (typeof capturedPasteText === 'string') {
                        text += capturedPasteText;
                    } else if (document.all) {
                        text += window.frames.preview.document.forms[0].rx_no_newlines.value;
                    } else {
                        text += window.frames.preview.document.forms[0].rx_no_newlines.value + '\n';
                    }
                    var notesEl = document.getElementById('additionalNotes');
                    if (typeof capturedPasteText !== 'string' && notesEl !== null) {
                        var additionalNotes = notesEl.value.trim();
                        if (additionalNotes) {
                            text += additionalNotes + '\n';
                        }
                    }
                }
                if (config.pasteAsterisk) {
                    if (config.prefPharmacy && config.prefPharmacy.trim()) {
                        text += config.prefPharmacy + '\n';
                    }
                    text += '****' + (config.providerName || '') +
                        '********************************************************************************\n';
                }
            }
            if (fax && pasteRx && typeof text === 'string' && text.length > 0) {
                window.lastFaxPasteText = text;
            }
            var noteEditor = 'noteEditor' + viewScriptDemographicNo;
            var pasteResult = Promise.resolve(true);
            if (window.parent.opener) {
                var opener = window.parent.opener;
                var chartSpace = opener.ChartSpace;
                if (chartSpace || matchesRxChart(opener.document.forms.caseManagementEntryForm)) {
                    window.faxPasteCanRetry = false;
                    var inserted = chartSpace
                        ? typeof chartSpace.pasteRxToEncounter === 'function' && chartSpace.pasteRxToEncounter(text, matchesRxChart)
                        : opener.pasteToEncounterNote(text, null, null, null, true);
                    if (inserted === false) {
                        window.faxPasteCanRetry = true;
                        if (print) {
                            window.alert(msgs.msgNoteRefused || '');
                        }
                        return Promise.resolve(false);
                    }
                    if (fax && pasteRx && inserted === true) {
                        window.alert(msgs.msgNoteDraft || '');
                    }
                    if (print) {
                        printIframe();
                    }
                } else if (matchesRxChart(opener.document.encForm)) {
                    window.faxPasteCanRetry = false;
                    opener.document.encForm.enTextarea.value = opener.document.encForm.enTextarea.value + text;
                    if (print) {
                        printIframe();
                    }
                } else if (!viewScriptChartContext && opener.document.getElementById(noteEditor) !== null) {
                    window.faxPasteCanRetry = false;
                    opener.document.getElementById(noteEditor).value = opener.document.getElementById(noteEditor).value + text;
                    if (print) {
                        printIframe();
                    }
                } else if (pasteRx) {
                    pasteResult = writeToEncounter(print, text);
                }
            } else {
                pasteResult = writeToEncounter(print, text);
            }
            return pasteResult;
        } catch (e) {
            window.alert('ERROR: could not paste to EMR' + e);
            if (print) {
                printIframe();
            }
            return Promise.resolve(false);
        }
    }

    function matchesRxChart(form) {
        return Boolean(
            form && form.elements.demographicNo &&
            form.elements.demographicNo.value === viewScriptDemographicNo &&
            ((form.elements.chartContext && form.elements.chartContext.value) || '') === viewScriptChartContext
        );
    }

    function writeToEncounter(print, text) {
        try {
            var url = ctx + '/rx/WriteToEncounter';
            var body = 'prefPharmacy=' + encodeURIComponent(config.prefPharmacy || '') +
                '&expectedDemographicNo=' + viewScriptDemographicNo +
                '&demographicNo=' + viewScriptDemographicNo +
                (viewScriptChartContext ? '&chartContext=' + encodeURIComponent(viewScriptChartContext) : '') +
                '&additionalNotes=&body=' + encodeURIComponent(text);
            window.faxPasteCanRetry = false;
            return window.fetch(url, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': getCsrfToken()
                },
                credentials: 'same-origin',
                body: body
            }).then(function (ret) {
                var outcome = ret.headers.get('X-Carlos-Encounter-Write');
                if (!ret.ok || ret.redirected || outcome !== 'written') {
                    window.faxPasteCanRetry = !ret.redirected && outcome === 'not-written';
                    throw new Error('WriteToEncounter returned HTTP ' + ret.status);
                }
                try {
                    if (print) {
                        printIframe();
                    }
                    openEncounter(ret.headers.get('X-Carlos-Encounter-Note-Id'));
                } catch (e) {
                    console.error('Encounter note saved; could not open encounter', e);
                }
                return true;
            }).catch(function (e) {
                window.alert('ERROR: could not paste to EMR' + e);
                if (print) {
                    printIframe();
                }
                return false;
            });
        } catch (e) {
            window.alert('ERROR: could not paste to EMR' + e);
            return Promise.resolve(false);
        }
    }

    function openEncounter(savedNoteId) {
        var windowprops = 'height=710,width=1024,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=20,left=20';
        var currentDate = new Date().toISOString().substring(0, 10);
        var url = ctx + '/encounter/IncomingEncounter?providerNo=' + encodeURIComponent(config.providerNo || '') +
            '&demographicNo=' + viewScriptDemographicNo +
            '&curProviderNo=' + encodeURIComponent(config.providerNo || '') +
            '&userName=' + encodeURIComponent(config.providerName || '') +
            '&curDate=' + currentDate;
        if (/^[1-9][0-9]*$/.test(savedNoteId)) {
            url += '&noteId=' + savedNoteId;
        }
        if (viewScriptChartContext) {
            url += '&chartContext=' + encodeURIComponent(viewScriptChartContext);
        }
        if (window.parent.opener && matchesRxChart(window.parent.opener.document.forms.caseManagementEntryForm)) {
            window.parent.opener.location = url;
            return window.parent.opener;
        }
        return window.open(url, 'encounter' + viewScriptDemographicNo + '_' + viewScriptChartContext, windowprops);
    }

    function pasteRxToEchart() {
        var encounterWindow = openEncounter();
        encounterWindow.rxToPaste = window.rxToPaste;
    }

    function addressSelect(rememberChoice) {
        if (!window.hasPreview || !window.frames.preview) {
            return;
        }
        if (satelliteAddresses.length > 0) {
            if (rememberChoice) {
                setDefaultAddr();
            }
            var addressSel = document.getElementById('addressSel');
            var idx = addressSel ? Number(addressSel.value) : -1;
            var clinicAddress = window.frames.preview.document.getElementById('clinicAddress');
            if (clinicAddress && Number.isInteger(idx) && idx >= 0 && idx < satelliteAddresses.length) {
                clinicAddress.innerHTML = satelliteAddresses[idx];
            }
        }
        if (config.comment != null) {
            setComment();
        }
    }

    function popupPrint(vheight, vwidth, varpage) {
        var page = '' + varpage;
        var windowprops = 'height=' + vheight + ',width=' + vwidth + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        var popup = window.open(page, 'groupno', windowprops);
        if (popup !== null) {
            if (popup.opener == null) {
                popup.opener = window.self;
            }
            popup.focus();
        }
    }

    function resizeFrame(height) {
        document.getElementById('preview').height = (parseInt(height, 10) + 10) + 'px';
    }

    function lockFaxNotes() {
        var notes = document.getElementById('additionalNotes');
        if (!notes || window.faxNotesState) {
            return;
        }
        var saveButton = document.getElementById('saveAdditionalNotes');
        window.faxNotesState = {
            notes: notes,
            value: notes.value,
            readOnly: notes.readOnly,
            disabled: notes.disabled,
            saveButton: saveButton,
            saveDisabled: saveButton ? saveButton.disabled : false
        };
        notes.readOnly = true;
        if (saveButton) {
            saveButton.disabled = true;
        }
    }

    function unlockFaxNotes() {
        if (!window.faxNotesState) {
            return;
        }
        window.faxNotesState.notes.value = window.faxNotesState.value;
        window.faxNotesState.notes.readOnly = window.faxNotesState.readOnly;
        window.faxNotesState.notes.disabled = window.faxNotesState.disabled;
        if (window.faxNotesState.saveButton) {
            window.faxNotesState.saveButton.disabled = window.faxNotesState.saveDisabled;
        }
        window.faxNotesState = null;
    }

    function setFaxControlsDisabled(disabled) {
        ['faxButton', 'faxPasteButton'].forEach(function (id) {
            var control = document.getElementById(id);
            if (control) {
                control.disabled = disabled;
            }
        });
        var printPasteButton = document.getElementById('printPasteButton');
        if (printPasteButton) {
            printPasteButton.disabled = window.isReprint || !window.hasPreview || window.faxSubmissionPending ||
                window.faxQueued || window.faxSubmissionUncertain || window.faxPreviewReloading;
        }
    }

    function shouldDisableFaxControls() {
        return window.faxSubmissionPending || window.faxQueued || window.faxSubmissionUncertain ||
            window.faxPreviewReloading || window.signatureAssociationPending || window.signatureAssociationFailed ||
            !window.hasPreview || !window.hasFaxNumber || !window.hasFaxSenderAccount || !window.canFaxScript ||
            !(window.isSignatureSaved || window.hasStoredSignature);
    }

    function resetFailedFaxSubmission(previousUnloadHandler) {
        window.faxSubmissionPending = false;
        window.lastFaxPasteText = null;
        unlockFaxNotes();
        setFaxControlsDisabled(shouldDisableFaxControls());
        window.onbeforeunload = previousUnloadHandler;
    }

    function matchesFaxPreview(form) {
        return Boolean(
            form && form.getAttribute('data-script-id') === window.faxScriptNo &&
            form.elements.demographic_no && form.elements.demographic_no.value === viewScriptDemographicNo
        );
    }

    function restoreFaxPreviewAfterFailure() {
        window.faxPreviewReloading = true;
        lockFaxNotes();
        setFaxControlsDisabled(true);
        var frame = document.getElementById('preview');
        var ready = function () {
            frame.removeEventListener('load', ready);
            try {
                window.faxPreviewReloading = !matchesFaxPreview(frame.contentWindow.document.getElementById('preview2Form'));
                if (!window.faxPreviewReloading) {
                    unlockFaxNotes();
                } else {
                    document.getElementById('faxPreviewChanged').hidden = false;
                }
            } catch (error) {
                console.error('Could not reload the rejected fax preview', error);
            }
            setFaxControlsDisabled(shouldDisableFaxControls());
        };
        frame.addEventListener('load', ready);
        frame.src = frame.getAttribute('src');
    }

    function markFaxSubmissionUncertain(capturedPasteText) {
        window.faxSubmissionPending = false;
        window.faxSubmissionUncertain = true;
        window.faxPasteCanRetry = false;
        setFaxControlsDisabled(shouldDisableFaxControls());
        var message = document.getElementById('faxSubmissionUncertain');
        if (message) {
            message.hidden = false;
        }
        var recoveryText = document.getElementById('faxSubmissionRecoveryText');
        if (recoveryText && capturedPasteText) {
            recoveryText.value = capturedPasteText;
            recoveryText.hidden = false;
        }
        window.onbeforeunload = null;
    }

    function enterFaxPasteRecovery(capturedPasteText) {
        window.faxSubmissionPending = false;
        window.faxQueued = true;
        setFaxControlsDisabled(shouldDisableFaxControls());
        window.faxPasteRetryText = capturedPasteText;
        var retryRow = document.getElementById('faxPasteRetryRow');
        if (retryRow) {
            retryRow.style.display = '';
        }
        var retryButton = document.getElementById('faxPasteRetryButton');
        if (retryButton) {
            retryButton.disabled = !window.faxPasteCanRetry;
        }
        var uncertain = document.getElementById('faxPasteUncertain');
        if (uncertain) {
            uncertain.hidden = window.faxPasteCanRetry;
        }
        var recoveryText = document.getElementById('faxPasteRecoveryText');
        if (recoveryText) {
            recoveryText.value = capturedPasteText;
        }
    }

    function retryFaxPaste() {
        if (typeof window.faxPasteRetryText !== 'string' || !window.faxPasteCanRetry ||
                window.faxPasteRetryPending || window.faxSubmissionUncertain) {
            return false;
        }
        window.faxPasteRetryPending = true;
        var retryButton = document.getElementById('faxPasteRetryButton');
        if (retryButton) {
            retryButton.disabled = true;
        }
        printPaste2Parent(false, true, true, window.faxPasteRetryText, true).then(function (pasted) {
            window.faxPasteRetryPending = false;
            if (pasted) {
                window.faxPasteRetryText = null;
                window.lastFaxPasteText = null;
                var retryRow = document.getElementById('faxPasteRetryRow');
                if (retryRow) {
                    retryRow.style.display = 'none';
                }
                window.setTimeout(function () {
                    window.top.close();
                }, 3000);
            } else {
                enterFaxPasteRecovery(window.faxPasteRetryText);
            }
        }, function (e) {
            console.error('Encounter paste retry failed', e);
            window.faxPasteRetryPending = false;
            window.faxPasteCanRetry = false;
            enterFaxPasteRecovery(window.faxPasteRetryText);
        });
        return true;
    }

    function refreshImage(storedId) {
        if (storedId && /^[1-9][0-9]*$/.test(storedId)) {
            refreshImage.confirmedId = storedId;
        }
        if (!refreshImage.confirmedId || !window.hasPreview || !window.frames.preview) {
            return;
        }
        var previewDocument;
        try {
            previewDocument = window.frames.preview.document;
        } catch (_unavailablePreview) {
            return;
        }
        if (!previewDocument) {
            return;
        }
        window.counter += 1;
        var signatureImage = previewDocument.getElementById('signature');
        if (signatureImage) {
            signatureImage.src = ctx + '/imageRenderingServlet?source=signature_stored&digitalSignatureId=' +
                refreshImage.confirmedId + '&rand=' + window.counter;
        }
        var imageField = previewDocument.getElementById('imgFile');
        if (imageField) {
            imageField.value = '';
        }
    }

    function sendFax(pasteAfterSuccess) {
        if (window.faxSubmissionPending || window.faxQueued || window.faxSubmissionUncertain ||
                window.faxPreviewReloading || window.signatureAssociationPending || window.signatureAssociationFailed) {
            return false;
        }
        var faxNumber = document.getElementById('faxNumber');
        if (!faxNumber || faxNumber.selectedIndex < 0) {
            return false;
        }
        try {
            if (!window.frames.preview || !window.frames.preview.document ||
                    !window.frames.preview.document.getElementById('finalFax')) {
                document.getElementById('rxPreviewLoading').hidden = false;
                return false;
            }
        } catch (_previewAccessError) {
            document.getElementById('rxPreviewLoading').hidden = false;
            return false;
        }
        var previousUnloadHandler = window.onbeforeunload;
        window.onbeforeunload = null;
        window.frames.preview.document.getElementById('finalFax').value =
            faxNumber.options[faxNumber.selectedIndex].value;
        var faxDocumentId = (config.signatureRequestId || '') + '-' + Date.now() + '-' + Math.random().toString(36).slice(2, 12);
        var capturedPasteText = null;
        if (pasteAfterSuccess) {
            var previewForm = document.getElementById('preview').contentWindow.document.getElementById('preview2Form');
            capturedPasteText = previewForm.elements.rx_no_newlines.value + (document.all ? '' : '\n');
            var notesEl = document.getElementById('additionalNotes');
            if (notesEl !== null) {
                var additionalNotes = notesEl.value.trim();
                if (additionalNotes) {
                    capturedPasteText += additionalNotes + '\n';
                }
            }
        }
        window.lastFaxPasteText = null;
        window.faxSubmissionPending = true;
        setFaxControlsDisabled(true);
        try {
            lockFaxNotes();
            onPrint2('oscarRxFax', window.faxScriptNo, faxDocumentId, Boolean(pasteAfterSuccess),
                capturedPasteText, previousUnloadHandler);
        } catch (e) {
            resetFailedFaxSubmission(previousUnloadHandler);
            throw e;
        }
        return true;
    }

    function unloadMess() {
        return window.isSignatureDirty ? (msgs.msgSignatureDirty || '') : (msgs.msgSignatureSent || '');
    }

    function signatureHandler(e) {
        window.isSignatureDirty = e.isDirty;
        window.isSignatureSaved = false;
        e.target.onbeforeunload = null;
        if (rxFaxEnabled) {
            setFaxControlsDisabled(shouldDisableFaxControls());
        }
        if (e.isSave) {
            if (rxFaxEnabled && window.hasFaxNumber) {
                e.target.onbeforeunload = unloadMess;
            }
            if (config.scriptId) {
                associateSavedSignature(e, config.scriptId);
            }
        }
    }

    function updateSignatureAssociationControls() {
        var warning = document.getElementById('signatureAssociationError');
        if (warning) {
            warning.hidden = !window.signatureAssociationFailed;
        }
        updateHalfLetterPrintControls();
        if (typeof window.canFaxScript !== 'undefined') {
            setFaxControlsDisabled(shouldDisableFaxControls());
        }
    }

    function updateHalfLetterPrintControls() {
        var button;
        try {
            var previewFrame = window.frames.preview;
            button = previewFrame && previewFrame.document ? previewFrame.document.getElementById('halfLetterPrint') : null;
        } catch (_unavailablePreview) {
            return;
        }
        if (!button) {
            return;
        }
        var blocked = window.signatureAssociationPending || window.signatureAssociationFailed;
        button.disabled = blocked;
        button.style.opacity = blocked ? '0.5' : '';
        button.style.cursor = window.signatureAssociationPending ? 'wait' : (window.signatureAssociationFailed ? 'not-allowed' : 'pointer');
    }

    function associateSavedSignature(event, scriptId) {
        cancelPendingFax();
        if (window.faxSubmissionPending || window.faxQueued || window.faxSubmissionUncertain) {
            return Promise.resolve(false);
        }
        var sequence = ++window.signatureAssociationSequence;
        var storedImageUrl = event.storedImageUrl;
        window.signatureAssociationPending = true;
        window.signatureAssociationFailed = false;
        window.isSignatureSaved = false;
        updateSignatureAssociationControls();
        var attempt = window.signatureAssociationQueue.catch(function () {}).then(function () {
            var signId = new URL(storedImageUrl, window.location.href).searchParams.get('digitalSignatureId');
            if (!/^[1-9][0-9]*$/.test(signId || '')) {
                throw new Error('Invalid signature identifier');
            }
            return setDigitalSignatureToRx(signId, scriptId);
        });
        window.signatureAssociationQueue = attempt;
        return attempt.then(function () {
            if (sequence !== window.signatureAssociationSequence) {
                return;
            }
            window.isSignatureSaved = true;
            if (typeof window.hasStoredSignature !== 'undefined') {
                window.hasStoredSignature = true;
            }
            refreshImage(new URL(storedImageUrl, window.location.href).searchParams.get('digitalSignatureId'));
        }).catch(function () {
            if (sequence !== window.signatureAssociationSequence) {
                return;
            }
            window.isSignatureSaved = false;
            window.signatureAssociationFailed = true;
        }).finally(function () {
            if (sequence !== window.signatureAssociationSequence) {
                return;
            }
            window.signatureAssociationPending = false;
            updateSignatureAssociationControls();
        });
    }

    function setDigitalSignatureToRx(digitalSignatureId, scriptId) {
        return window.fetch(ctx + '/rx/saveDigitalSignature', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': getCsrfToken()
            },
            credentials: 'same-origin',
            body: 'digitalSignatureId=' + encodeURIComponent(digitalSignatureId) +
                '&scriptId=' + encodeURIComponent(scriptId) +
                '&demographicNo=' + viewScriptDemographicNo
        }).then(function (response) {
            if (!response.ok || response.redirected || response.headers.get('X-Carlos-Signature-Write') !== 'written') {
                throw new Error('Signature association was not confirmed');
            }
        });
    }

    function toggleFaxButtons(disabled) {
        document.getElementById('faxButton').disabled = disabled;
        document.getElementById('faxPasteButton').disabled = disabled;
    }

    function enableExistingSignature() {
        toggleFaxButtons(false);
        window.frames.preview.document.onreadystatechange = function () {
            if (window.frames.preview.document.readyState === 'complete') {
                refreshImage();
            }
        };
    }

    function showFaxWarning() {
        if (typeof window.hasFaxNumber !== 'undefined' && !window.hasFaxNumber) {
            var warning = document.getElementById('faxWarningNote');
            if (warning) {
                warning.style.display = 'block';
            }
        }
    }

    function clearPending() {
        cancelPendingFax();
        var form = document.forms.RxClearPendingForm;
        if (form) {
            form.submit();
        } else {
            console.warn('RxClearPendingForm not found, skipping clearPending()');
        }
    }

    function clearPendingFax() {
        window.parent.window.location = config.closeUrl;
        try {
            var m = window.parent.document.getElementById('carlosModal');
            if (m) {
                var bs = typeof window.parent.bootstrap !== 'undefined'
                    ? window.parent.bootstrap
                    : (typeof window.bootstrap !== 'undefined' ? window.bootstrap : null);
                if (bs) {
                    var modal = bs.Modal.getInstance(m);
                    if (modal) {
                        modal.hide();
                    }
                }
            }
        } catch (_e) {
            window.parent.window.location = config.closeUrl;
        }
    }

    function showDrugInfo(drug, din) {
        window.open(
            ctx + '/rx/drugInfo?GN=' + encodeURIComponent(drug || '') +
                (din && din !== 'null' && din !== '0' ? '&DIN=' + encodeURIComponent(din) : ''),
            '_blank',
            'location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes'
        );
    }

    function pharmacyText(value) {
        return String(value == null ? '' : value).replace(/[&<>"']/g, function (character) {
            return {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[character];
        });
    }

    function printPharmacy(id) {
        var json = window.initialPharmacy;
        if (!json || String(json.id) !== String(id)) {
            return;
        }
        var lines = [];
        function addLine(label, values, separator) {
            var value = values.map(function (item) {
                return item == null ? '' : String(item).trim();
            }).filter(function (item) {
                return item !== '';
            }).join(separator);
            if (value) {
                lines.push(label + pharmacyText(value));
            }
        }
        addLine('', [json.name], '');
        addLine('', [json.address], '');
        addLine('', [json.city, json.province, json.postalCode], ', ');
        addLine('Tel:', [json.phone1, json.phone2], ' ');
        addLine('Fax:', [json.fax], '');
        addLine('Email:', [json.email], '');
        addLine('Note:', [json.notes], '');
        var text = lines.join('<br>');
        text += '<br><br><a class="noprint" style="text-align:center;" data-on-click="rx-preview.remove-pharmacy" href="#">' +
            pharmacyText(msgs.msgRemovePharmacyInfo || '') + '</a>';
        text += "<input type='hidden' name='pharmacyInfo' value='" + pharmacyText(id) + "' />";
        expandPreview(text);
    }

    function applyPharmacyPreview() {
        var frame = document.getElementById('preview');
        var target;
        try {
            target = frame && frame.contentWindow.document.getElementById('pharmInfo');
        } catch (_error) {
            return false;
        }
        if (!target) {
            return false;
        }
        target.innerHTML = window.pharmacyPreviewHtml;
        return true;
    }

    function expandPreview(text) {
        window.pharmacyPreviewHtml = text;
        try {
            var dlg = window.parent.document.querySelector('#carlosModal .modal-dialog');
            if (dlg) {
                dlg.classList.add('modal-xl');
            }
        } catch (_e) {
            // cross-origin or standalone window
        }
        var frame = document.getElementById('preview');
        if (frame) {
            frame.style.width = '600px';
        }
        applyPharmacyPreview();
        var warning = document.getElementById('selectedPharmacy');
        if (warning) {
            warning.hidden = !frame;
        }
    }

    function reducePreview() {
        window.pharmacyPreviewHtml = '';
        try {
            var dlg = window.parent.document.querySelector('#carlosModal .modal-dialog');
            if (dlg) {
                dlg.classList.remove('modal-xl');
            }
        } catch (_e) {
            // cross-origin or standalone window
        }
        var frame = document.getElementById('preview');
        if (frame) {
            frame.style.width = '460px';
        }
        applyPharmacyPreview();
        var warning = document.getElementById('selectedPharmacy');
        if (warning) {
            warning.hidden = true;
        }
    }

    window.getCsrfToken = getCsrfToken;
    window.resetStash = resetStash;
    window.cancelPendingFax = cancelPendingFax;
    window.printHalfLetter = printHalfLetter;
    window.onPrint2 = onPrint2;
    window.setComment = setComment;
    window.setDefaultAddr = setDefaultAddr;
    window.addNotes = addNotes;
    window.printIframe = printIframe;
    window.printPaste2Parent = printPaste2Parent;
    window.matchesRxChart = matchesRxChart;
    window.writeToEncounter = writeToEncounter;
    window.openEncounter = openEncounter;
    window.pasteRxToEchart = pasteRxToEchart;
    window.addressSelect = addressSelect;
    window.popupPrint = popupPrint;
    window.resizeFrame = resizeFrame;
    window.lockFaxNotes = lockFaxNotes;
    window.unlockFaxNotes = unlockFaxNotes;
    window.setFaxControlsDisabled = setFaxControlsDisabled;
    window.shouldDisableFaxControls = shouldDisableFaxControls;
    window.resetFailedFaxSubmission = resetFailedFaxSubmission;
    window.matchesFaxPreview = matchesFaxPreview;
    window.restoreFaxPreviewAfterFailure = restoreFaxPreviewAfterFailure;
    window.markFaxSubmissionUncertain = markFaxSubmissionUncertain;
    window.enterFaxPasteRecovery = enterFaxPasteRecovery;
    window.retryFaxPaste = retryFaxPaste;
    window.refreshImage = refreshImage;
    window.sendFax = sendFax;
    window.unloadMess = unloadMess;
    window.signatureHandler = signatureHandler;
    window.updateSignatureAssociationControls = updateSignatureAssociationControls;
    window.updateHalfLetterPrintControls = updateHalfLetterPrintControls;
    window.associateSavedSignature = associateSavedSignature;
    window.setDigitalSignatureToRx = setDigitalSignatureToRx;
    window.toggleFaxButtons = toggleFaxButtons;
    window.enableExistingSignature = enableExistingSignature;
    window.showFaxWarning = showFaxWarning;
    window.clearPending = clearPending;
    window.clearPendingFax = clearPendingFax;
    window.ShowDrugInfo = showDrugInfo;
    window.pharmacyText = pharmacyText;
    window.printPharmacy = printPharmacy;
    window.applyPharmacyPreview = applyPharmacyPreview;
    window.expandPreview = expandPreview;
    window.reducePreview = reducePreview;

    bindFaxModalCancellation();

    var previewFrame = document.getElementById('preview');
    if (previewFrame) {
        previewFrame.addEventListener('load', function () {
            setComment();
            updateHalfLetterPrintControls();
            applyPharmacyPreview();
            var notice = document.getElementById('rxPreviewLoading');
            if (notice) {
                notice.hidden = true;
            }
        });
        printPharmacy(window.initialPharmacy ? window.initialPharmacy.id : '');
    }

    window.addEventListener('load', function () {
        addressSelect(false);
        showFaxWarning();
    });

    if (window.carlosPage) {
        window.carlosPage.on('click', {
            'rx-view.print': function () {
                printIframe();
            },
            'rx-view.print-paste': function () {
                printPaste2Parent(true, false, true);
            },
            'rx-view.fax': function () {
                sendFax(false);
            },
            'rx-view.fax-paste': function () {
                sendFax(true);
            },
            'rx-view.retry-fax-paste': function () {
                retryFaxPaste();
            },
            'rx-view.new-rx': function () {
                resetStash();
            },
            'rx-view.back-to-oscar': function () {
                clearPending();
                window.parent.window.close();
            },
            'rx-view.save-notes': function () {
                addNotes();
            },
            'rx-view.reload-form': function () {
                window.location.reload();
            },
            'rx-view.drug-info': function (control, event) {
                event.preventDefault();
                showDrugInfo(control.dataset.gn || '', control.dataset.din || '');
            }
        });
        window.carlosPage.on('change', {
            'rx-view.address-change': function () {
                addressSelect(true);
            },
            'rx-view.notes-change': function () {
                addNotes();
            }
        });
    }
}());
