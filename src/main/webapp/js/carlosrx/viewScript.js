/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for WEB-INF/jsp/carlosrx/ViewScript2.jsp.
 * Reads configuration and i18n messages from #rxViewScriptConfig before carlosrx/print/actions.js runs
 * (both scripts load with defer in document order).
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

    // Expose globals read by carlosrx/print/actions.js and Preview2.jsp parent callbacks.
    window.pendingNotesSave = Promise.resolve();
    window.confirmedNotesText = undefined;
    window.printPending = false;
    window.pendingFaxCancellation = null;
    window.signaturePreviewReady = false;
    window.notesSaving = false;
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
    window.faxPastePending = false;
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
    }
    window.hasStoredSignature = Boolean(config.hasStoredSignature);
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

    function closePrescriptionWindow() {
        if (!canLeavePreview()) {
            return;
        }
        if (typeof window.parent.confirmLeavingDraft === 'function' && !window.parent.confirmLeavingDraft()) {
            return;
        }
        window.parent.window.close();
    }

    function startNewPrescription() {
        if (!canLeavePreview()) {
            return;
        }
        if (typeof window.parent.reopenRxPage === 'function') {
            window.parent.reopenRxPage();
        } else {
            window.location.href = window.RxPatientContext.withPatient(ctx + '/carlosrx/prescribe');
        }
    }

    function cancelPendingFax() {
        if (window.pendingFaxCancellation) {
            var cancel = window.pendingFaxCancellation;
            window.pendingFaxCancellation = null;
            cancel();
        }
    }

    function canLeavePreview() {
        cancelPendingFax();
        if (window.printPending || window.faxPastePending || window.faxSubmissionPending || window.signatureAssociationPending) {
            return false;
        }
        var editor = document.getElementById('additionalNotes');
        if (editor && document.activeElement === editor) {
            editor.blur();
        }
        if (window.notesSaving) {
            return false;
        }
        return (!window.isSignatureDirty && notesAreConfirmed()) || window.confirm(msgs.msgLeaveUnsaved || '');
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
        function beforeHide(event) {
            if (!canLeavePreview()) {
                event.preventDefault();
            }
        }
        modal.addEventListener('hide.bs.modal', beforeHide);
        window.addEventListener('pagehide', function (event) {
            cancelPendingFax();
            if (!event.persisted) {
                modal.removeEventListener('hide.bs.modal', beforeHide);
            }
        });
    }

    function notesAreConfirmed() {
        var editor = document.getElementById('additionalNotes');
        return !window.notesSaving && !window.notesConflict &&
            (!editor || editor.value === (window.confirmedNotesText !== undefined ? window.confirmedNotesText : editor.defaultValue));
    }

    function printHalfLetter(method, scriptId) {
        if (!window.hasPreview || !window.frames.preview ||
                !window.signaturePreviewReady || signatureUnconfirmed() ||
                window.printPending || window.faxSubmissionPending || window.faxPreviewReloading || !notesAreConfirmed()) {
            return;
        }
        var note = document.getElementById('addToNote');
        if (note && note.checked && !note.disabled) {
            var size = document.getElementById('printPageSize');
            size.value = 'PageSize.HALFLETTER';
            size.dispatchEvent(new Event('change'));
            document.getElementById('printButton').click();
            return;
        }
        onPrint2(method, scriptId, null, false, null, null, 'PageSize.HALFLETTER');
    }

    function onPrint2(method, scriptId, faxDocumentId, pasteAfterSuccess, capturedPasteText,
            previousUnloadHandler, pageSizeOverride) {
        if (method === 'oscarRxFax' && (window.faxQueued || window.faxSubmissionUncertain ||
                window.faxPreviewReloading || signatureUnconfirmed())) {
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
        var frame;
        var previewForm;
        try {
            frame = document.getElementById('preview');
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
        if (!matchesFaxPreview(previewForm)) {
            window.hasPreview = false;
            if (method === 'oscarRxFax') {
                resetFailedFaxSubmission(previousUnloadHandler);
            }
            document.getElementById('faxPreviewChanged').hidden = false;
            return false;
        }
        if (method === 'oscarRxFax') {
            var cancelledNotice = document.getElementById('faxCancelledBeforeSend');
            if (cancelledNotice) {
                cancelledNotice.hidden = true;
            }
            var faxPostStarted = false;
            var cancelled = false;
            var cancelDeferred = function () {
                cancelled = true;
                if (cancelledNotice) {
                    cancelledNotice.hidden = false;
                }
                resetFailedFaxSubmission(previousUnloadHandler);
            };
            window.pendingFaxCancellation = cancelDeferred;
            var stopFaxResultWait = function () {};
            window.pendingNotesSave.then(function () {
                if (cancelled) {
                    return;
                }
                if (!notesAreConfirmed()) {
                    throw new Error('The displayed notes have not been saved');
                }
                if (!frame.contentDocument || frame.contentDocument.getElementById('preview2Form') !== previewForm) {
                    window.hasPreview = false;
                    document.getElementById('faxPreviewChanged').hidden = false;
                    updateSignatureAssociationControls();
                }
                if (!window.hasPreview || !window.signaturePreviewReady) {
                    cancelPendingFax();
                    return;
                }
                previewForm.elements.previewCommentHash.value = window.savedAdditionalNotesHash;
                previewForm.elements.previewSignatureId.value =
                    frame.contentDocument.getElementById('signature').dataset.signatureId;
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
                            window.faxSubmissionPending = false;
                            document.getElementById('faxQueuedNotice').hidden = false;
                            document.getElementById('faxRefusal').hidden = true;
                            previewFrame.src = previewFrame.getAttribute('src');
                            if (pasteAfterSuccess) {
                                window.faxPastePending = true;
                                printPaste2Parent(false, true, true, capturedPasteText, false, faxSucceeded.dataset.queuedAt)
                                    .then(function (pasted) {
                                        if (!pasted) {
                                            enterFaxPasteRecovery(window.lastFaxPasteText || capturedPasteText);
                                        }
                                    }, function (e) {
                                        console.error('Encounter paste failed after the fax was queued', e);
                                        enterFaxPasteRecovery(window.lastFaxPasteText || capturedPasteText);
                                    }).finally(function () {
                                        window.faxPastePending = false;
                                    });
                            }
                        } else {
                            var refusal = document.getElementById('faxRefusal');
                            refusal.textContent = faxFailed.textContent.trim();
                            refusal.hidden = false;
                            if (faxFailed.dataset.stalePreview === 'true') {
                                window.hasPreview = false;
                                window.faxSubmissionPending = false;
                                window.onbeforeunload = previousUnloadHandler;
                                setFaxControlsDisabled(true);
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
                confirmationTimeout = setTimeout(function () {
                    stopFaxResultWait();
                    markFaxSubmissionUncertain(capturedPasteText);
                }, 120000);
                var faxLine = previewForm.elements.clinicFax;
                var callback = faxLine ? faxLine.value : undefined;
                if (faxLine) {
                    faxLine.value = document.getElementById('faxNumber').value;
                }
                try {
                    faxPostStarted = true;
                    previewForm.submit();
                } finally {
                    if (faxLine) {
                        faxLine.value = callback;
                    }
                }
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
            previewForm.elements.previewSignatureId.value =
                frame.contentDocument.getElementById('signature').dataset.signatureId;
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
            notesInput.value = initialComment;
        }
    }

    function setDefaultAddr() {
        var url = window.RxPatientContext.withPatient(ctx + '/carlosrx/ViewSetDefaultAddr');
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
        if (!window.hasPreview) {
            return false;
        }
        if (window.faxSubmissionPending || window.faxQueued || window.faxSubmissionUncertain || window.faxPreviewReloading) {
            if (window.faxNotesState) {
                window.faxNotesState.notes.value = window.faxNotesState.value;
            }
            return false;
        }
        var url = window.RxPatientContext.withPatient(ctx + '/carlosrx/ViewAddRxComment');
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
                window.confirmedNotesText = rawComment;
                window.notesConflict = false;
            });
        });
        window.notesSaving = true;
        var progress = document.getElementById('notesSavingNotice');
        if (progress) {
            progress.hidden = false;
        }
        updateHalfLetterPrintControls();
        var currentNotesSave = window.pendingNotesSave;
        currentNotesSave.then(function () {
            if (window.pendingNotesSave !== currentNotesSave) {
                return;
            }
            window.notesSaving = false;
            if (progress) {
                progress.hidden = true;
            }
            updateHalfLetterPrintControls();
            if (saveWarning) {
                saveWarning.hidden = true;
            }
        }, function () {
            if (window.pendingNotesSave !== currentNotesSave) {
                return;
            }
            window.notesSaving = false;
            if (progress) {
                progress.hidden = true;
            }
            window.notesConflict = true;
            updateHalfLetterPrintControls();
            if (saveWarning) {
                saveWarning.hidden = false;
            }
        });
        try {
            setComment();
        } catch (_previewError) {
            // Do not turn a preview access failure into a failed or duplicated save.
        }
    }

    function printIframe() {
        if (!window.signaturePreviewReady || signatureUnconfirmed()) {
            return false;
        }
        if (!notesAreConfirmed()) {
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
        if (!matchesFaxPreview(previewFrame.document.getElementById('preview2Form'))) {
            document.getElementById('faxPreviewChanged').hidden = false;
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
            document.getElementById('printNotice').hidden = false;
        }
    }

    function printPaste2Parent(print, fax, pasteRx, capturedPasteText, useCapturedPasteTextAsIs, queuedAt) {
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
                    !matchesFaxPreview(window.frames.preview.document.getElementById('preview2Form')))) {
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
                    text += 'Prescription prepared for printing by ' + (config.loggedInProviderName || '') + '\n';
                } else if (fax) {
                    var ph = window.initialPharmacy;
                    text = '[Rx fax queued for ' + (ph && ph.name ? ph.name : '') +
                        ' Fax#: ' + (ph && ph.fax ? ph.fax : '') +
                        (config.pharmacyPhoneSegment || '') +
                        ' prescribed by ' + (config.loggedInProviderName || '') +
                        (queuedAt ? ', ' + queuedAt : '') + ']\n';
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
                    var pharmacyName = encounterPharmacyName();
                    if (pharmacyName) {
                        text += pharmacyName + '\n';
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

    function encounterPharmacyName() {
        var removeBox = document.getElementById('removePharmacy');
        if (removeBox && removeBox.checked) {
            return '';
        }
        return config.prefPharmacy || '';
    }

    function writeToEncounter(print, text) {
        try {
            var url = ctx + '/carlosrx/WriteToEncounter';
            var prefPharmacy = encounterPharmacyName();
            var body = 'prefPharmacy=' + encodeURIComponent(prefPharmacy) +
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
                var heading = window.frames.preview.document.getElementById('printClinicName');
                if (heading && addressSel.selectedOptions && addressSel.selectedOptions[0]) {
                    heading.textContent = addressSel.selectedOptions[0].textContent;
                }
            }
        }
        if (config.comment != null) {
            setComment();
        }
    }

    function lockFaxNotes() {
        var notes = document.getElementById('additionalNotes');
        if (!notes || window.faxNotesState) {
            return;
        }
        window.faxNotesState = {
            notes: notes,
            value: notes.value,
            readOnly: notes.readOnly,
            disabled: notes.disabled
        };
        notes.readOnly = true;
    }

    function unlockFaxNotes() {
        if (!window.faxNotesState) {
            return;
        }
        window.faxNotesState.notes.value = window.faxNotesState.value;
        window.faxNotesState.notes.readOnly = window.faxNotesState.readOnly;
        window.faxNotesState.notes.disabled = window.faxNotesState.disabled;
        window.faxNotesState = null;
    }

    function setFaxControlsDisabled(disabled) {
        var button = document.getElementById('faxButton');
        if (button) {
            button.disabled = disabled;
        }
        var frozen = window.printPending || !window.hasPreview || window.faxSubmissionPending ||
            window.faxQueued || window.faxSubmissionUncertain || window.faxPreviewReloading;
        var padFrame = document.getElementById('signatureFrame');
        var pad = padFrame ? padFrame.parentElement : null;
        var choices = document.getElementById('signatureChoices');
        if (pad) {
            pad.inert = frozen;
        }
        if (choices) {
            choices.inert = frozen;
        }
        ['addToNote', 'faxNumber', 'removePharmacy', 'addressSel'].forEach(function (id) {
            var control = document.getElementById(id);
            if (control) {
                control.disabled = frozen;
            }
        });
    }

    function shouldDisableFaxControls() {
        var removeBox = document.getElementById('removePharmacy');
        return window.printPending || window.faxSubmissionPending || window.faxQueued ||
            window.faxSubmissionUncertain || window.faxPreviewReloading || !window.signaturePreviewReady ||
            signatureUnconfirmed() || !window.hasPreview || !window.hasFaxNumber || !window.hasFaxSenderAccount ||
            !window.canFaxScript || Boolean(removeBox && removeBox.checked) ||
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

    function checkFaxRecipient(form) {
        if (window.initialPharmacy && window.initialPharmacy.fax && form &&
                form.elements.faxPharmacyId && form.elements.faxPharmacyId.value === window.initialPharmacy.id &&
                form.elements.pharmaFax && form.elements.pharmaFax.value === window.initialPharmacy.fax &&
                form.elements.pharmaName && form.elements.pharmaName.value === window.initialPharmacy.name) {
            return true;
        }
        window.hasFaxNumber = false;
        setFaxControlsDisabled(true);
        document.getElementById('faxRecipientChanged').hidden = false;
        return false;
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
                window.faxPastePending || window.faxSubmissionUncertain) {
            return false;
        }
        window.faxPastePending = true;
        var retryButton = document.getElementById('faxPasteRetryButton');
        if (retryButton) {
            retryButton.disabled = true;
        }
        printPaste2Parent(false, true, true, window.faxPasteRetryText, true).then(function (pasted) {
            window.faxPastePending = false;
            if (pasted) {
                window.faxPasteRetryText = null;
                window.lastFaxPasteText = null;
                var retryRow = document.getElementById('faxPasteRetryRow');
                if (retryRow) {
                    retryRow.style.display = 'none';
                }
            } else {
                enterFaxPasteRecovery(window.faxPasteRetryText);
            }
        }, function (e) {
            console.error('Encounter paste retry failed', e);
            window.faxPastePending = false;
            window.faxPasteCanRetry = false;
            enterFaxPasteRecovery(window.faxPasteRetryText);
        });
        return true;
    }

    function refreshImage(storedId) {
        if (storedId && /^[1-9][0-9]*$/.test(storedId)) {
            refreshImage.confirmedId = storedId;
        }
        window.signaturePreviewReady = false;
        var frame = window.frames.preview;
        if (!window.hasPreview || !frame) {
            return;
        }
        var doc;
        try {
            doc = frame.document;
        } catch (_unavailablePreview) {
            return;
        }
        if (!doc || !matchesFaxPreview(doc.getElementById('preview2Form'))) {
            return;
        }
        if (doc.getElementById('voidedOrder')) {
            window.hasPreview = false;
            var notes = document.getElementById('additionalNotes');
            if (notes) {
                notes.readOnly = true;
            }
            var warning = document.getElementById('voidedOrderNotice');
            if (warning) {
                warning.hidden = false;
            }
            document.getElementById('rxPreviewLoading').hidden = true;
            updateSignatureAssociationControls();
            return;
        }
        var image = doc.getElementById('signature');
        var id = refreshImage.confirmedId;
        var notice = document.getElementById('rxPreviewLoading');
        function checkImage() {
            if (doc !== frame.document || id !== refreshImage.confirmedId) {
                return;
            }
            var needsImage = id || window.hasStoredSignature || (image && image.dataset.signatureId);
            window.signaturePreviewReady = !needsImage || Boolean(
                image && image.dataset.signatureId && image.complete && image.naturalWidth > 0
            );
            notice.hidden = window.signaturePreviewReady;
            updateSignatureAssociationControls();
        }
        if (image) {
            image.onload = checkImage;
            image.onerror = checkImage;
            if (id && image.dataset.signatureId !== id) {
                image.dataset.signatureId = id;
                image.src = ctx + '/imageRenderingServlet?source=signature_stored&digitalSignatureId=' + id;
            }
        }
        checkImage();
    }

    function sendFax(pasteAfterSuccess) {
        if (typeof window.canFaxScript === 'undefined' || shouldDisableFaxControls()) {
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
            if (!checkFaxRecipient(window.frames.preview.document.getElementById('preview2Form'))) {
                return false;
            }
        } catch (_previewAccessError) {
            document.getElementById('rxPreviewLoading').hidden = false;
            return false;
        }
        var previousUnloadHandler = window.onbeforeunload;
        window.onbeforeunload = null;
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

    function signatureUnconfirmed() {
        return window.isSignatureDirty || window.signatureAssociationPending || window.signatureAssociationFailed;
    }

    function signatureHandler(e) {
        if (window.isReprint || !document.getElementById('signatureFrame') || !window.hasPreview) {
            return;
        }
        var changed = window.isSignatureDirty !== e.isDirty;
        window.isSignatureDirty = e.isDirty;
        window.isSignatureSaved = false;
        e.target.onbeforeunload = null;
        if (changed && !e.isSave) {
            if (window.isSignatureDirty) {
                cancelPendingFax();
            }
            updateSignatureAssociationControls();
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
        var print = document.getElementById('printButton');
        if (print) {
            print.disabled = window.printPending || !window.hasPreview || !window.signaturePreviewReady || signatureUnconfirmed();
        }
        var paper = document.getElementById('paperSignature');
        if (paper) {
            paper.disabled = signatureUnconfirmed();
        }
        if (window.isSignatureSaved && !window.isSignatureDirty) {
            document.getElementById('signedNotice').hidden = false;
            var choices = document.getElementById('signatureChoices');
            if (choices) {
                choices.hidden = true;
            }
            var signFirst = document.getElementById('signFirst');
            if (signFirst) {
                signFirst.hidden = true;
            }
            var pad = document.getElementById('signatureFrame');
            if (pad) {
                pad.parentElement.hidden = true;
            }
        }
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
        var blocked = !window.signaturePreviewReady || signatureUnconfirmed() || window.printPending || !notesAreConfirmed();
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
            window.hasStoredSignature = true;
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
        return window.fetch(ctx + '/carlosrx/saveDigitalSignature', {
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
        addLine('Tel: ', [json.phone1, json.phone2], ' ');
        addLine('Fax: ', [json.fax], '');
        if (json.name && lines.length) {
            lines[0] = '<strong>' + lines[0] + '</strong>';
        }
        var text = lines.join('<br>');
        lines = [];
        addLine('Email: ', [json.email], '');
        addLine('Note: ', [json.notes], '');
        if (lines.length) {
            text += '<span class="rx-paper-only">' + (text ? '<br>' : '') + lines.join('<br>') + '</span>';
        }
        text += "<input type='hidden' name='pharmacyInfo' value='" + pharmacyText(id) + "' />";
        window.pharmacyPreviewHtml = text;
        applyPharmacyPreview();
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

    function reducePreview() {
        window.pharmacyPreviewHtml = '';
        applyPharmacyPreview();
    }

    window.getCsrfToken = getCsrfToken;
    window.closePrescriptionWindow = closePrescriptionWindow;
    window.startNewPrescription = startNewPrescription;
    window.cancelPendingFax = cancelPendingFax;
    window.canLeavePreview = canLeavePreview;
    window.notesAreConfirmed = notesAreConfirmed;
    window.printHalfLetter = printHalfLetter;
    window.onPrint2 = onPrint2;
    window.setComment = setComment;
    window.setDefaultAddr = setDefaultAddr;
    window.addNotes = addNotes;
    window.printIframe = printIframe;
    window.printPaste2Parent = printPaste2Parent;
    window.matchesRxChart = matchesRxChart;
    window.encounterPharmacyName = encounterPharmacyName;
    window.writeToEncounter = writeToEncounter;
    window.openEncounter = openEncounter;
    window.addressSelect = addressSelect;
    window.lockFaxNotes = lockFaxNotes;
    window.unlockFaxNotes = unlockFaxNotes;
    window.setFaxControlsDisabled = setFaxControlsDisabled;
    window.shouldDisableFaxControls = shouldDisableFaxControls;
    window.resetFailedFaxSubmission = resetFailedFaxSubmission;
    window.matchesFaxPreview = matchesFaxPreview;
    window.checkFaxRecipient = checkFaxRecipient;
    window.restoreFaxPreviewAfterFailure = restoreFaxPreviewAfterFailure;
    window.markFaxSubmissionUncertain = markFaxSubmissionUncertain;
    window.enterFaxPasteRecovery = enterFaxPasteRecovery;
    window.retryFaxPaste = retryFaxPaste;
    window.refreshImage = refreshImage;
    window.sendFax = sendFax;
    window.unloadMess = unloadMess;
    window.signatureUnconfirmed = signatureUnconfirmed;
    window.signatureHandler = signatureHandler;
    window.updateSignatureAssociationControls = updateSignatureAssociationControls;
    window.updateHalfLetterPrintControls = updateHalfLetterPrintControls;
    window.associateSavedSignature = associateSavedSignature;
    window.setDigitalSignatureToRx = setDigitalSignatureToRx;
    window.pharmacyText = pharmacyText;
    window.printPharmacy = printPharmacy;
    window.applyPharmacyPreview = applyPharmacyPreview;
    window.reducePreview = reducePreview;

    bindFaxModalCancellation();
    if (window.initialPharmacy) {
        printPharmacy(window.initialPharmacy.id);
    }

    var additionalNotesEditor = document.getElementById('additionalNotes');
    if (additionalNotesEditor) {
        // Attach directly before carlosrx/print/actions.js so addNotes queues the save before waitForNotes runs.
        additionalNotesEditor.addEventListener('change', addNotes);
    }

    if (window.carlosPage) {
        window.carlosPage.on('click', {
            'rx-view.close-window': function () {
                if (canLeavePreview()) {
                    window.close();
                }
            },
            'rx-view.retry-fax-paste': function () {
                retryFaxPaste();
            },
            'rx-view.reload-form': function () {
                if (canLeavePreview()) {
                    window.location.reload();
                }
            },
            'rx-view.new-rx': function () {
                startNewPrescription();
            },
            'rx-view.back-to-oscar': function () {
                closePrescriptionWindow();
            }
        });
        window.carlosPage.on('change', {
            'rx-view.address-change': function () {
                addressSelect(true);
            }
        });
        window.carlosPage.on('input', {
            'rx-view.notes-input': function () {
                setComment();
            }
        });
    }
}());
