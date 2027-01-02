/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = null;
    let form = null;
    let flag = null;
    let autosaveTimer = null;
    let autosavePending = false;
    let autosaveStopped = false;
    let autosaveSuspended = false;
    let autosaveController = null;
    // Opened by a plain link, the note is not locked yet and no draft of it is kept.
    // The first change sends a draft at once, which takes the lock.
    let legacyEditing = true;
    // The text stored as the note or its draft; null when opened on text that is neither.
    let legacyKeptText = null;
    let legacyShowAgain = null;

    function setChangeFlag(change) {
        flag = change;
        const msg = document.getElementById('spanMsg');
        if (msg) {
            msg.textContent = 'This note has not been saved yet!';
            msg.style.color = 'red';
        }
    }

    function validateIssuecheck() {
        // Resolved issues can leave gaps in rendered indexes. Inspect actual controls.
        const activeForm = form || document.caseManagementEntryForm;
        return Array.prototype.some.call(activeForm.elements, (field) => (
            field.type === 'checkbox'
                && /^issueCheckList\[\d+\]\.checked$/.test(field.name)
                && field.checked
        ));
    }

    function validateEnounter() {
        const activeForm = form || document.caseManagementEntryForm;
        const val = activeForm.elements['caseNote.encounter_type'].value;
        return val !== '' && val !== ' ';
    }

    function validateSignStatus() {
        const activeForm = form || document.caseManagementEntryForm;
        return Boolean(activeForm.sign.checked);
    }

    // The other charts a group note was entered in keep their version unless the user replaces them at this save.
    function askToReplaceGroupNoteCopies(answer) {
        if (!answer) {
            return;
        }
        const charts = Number(answer.dataset.groupNoteCharts);
        answer.value = String(charts > 0 && confirm(answer.dataset.question.replace('{0}', String(charts))));
    }

    function validateSave() {
        const str1 = 'You cannot save a note when there is no issue checked, please add an issue or check a currently available issue before save.';
        const str3 = 'Please choose encounter type before saving the note.';
        const str4 = 'Are you sure that you want to save without signing?';
        if (!validateEnounter()) {
            alert(str3);
            return false;
        }
        if (!validateIssuecheck()) {
            alert(str1);
            return false;
        }
        if (!validateSignStatus() && !confirm(str4)) {
            return false;
        }
        const activeForm = form || document.caseManagementEntryForm;
        askToReplaceGroupNoteCopies(activeForm.replaceGroupNote);
        return true;
    }

    function startLegacyEditing() {
        if (legacyEditing) {
            return;
        }
        legacyEditing = true;
        autoSave();
    }

    function showLegacyAutosaveStatus(state, text) {
        const status = document.getElementById('legacyAutosaveStatus');
        if (!status) {
            return;
        }
        status.setAttribute('data-autosave-state', state);
        status.textContent = text;
    }

    function legacyAutosaveAcknowledged(response, bodyText, requestUrl) {
        if (!response.ok || typeof bodyText !== 'string' || bodyText.trim() !== '') {
            return false;
        }
        if (!response.url) {
            return true;
        }
        try {
            const expected = new URL(requestUrl, window.location.href);
            const actual = new URL(response.url, window.location.href);
            return actual.origin === expected.origin
                && actual.pathname === expected.pathname
                && actual.search === expected.search;
        } catch {
            return false;
        }
    }

    function setTimer() {
        clearTimeout(autosaveTimer);
        if (!autosaveStopped) {
            autosaveTimer = setTimeout(autoSave, 60000);
        }
    }

    async function autoSave() {
        clearTimeout(autosaveTimer);
        if (!settings || !form || !legacyEditing || autosavePending || autosaveStopped) {
            return;
        }
        const noteField = document.getElementById('caseNote_note');
        if (!noteField) {
            return;
        }
        const sentText = noteField.value;
        const autosaveUrl = settings.autosaveUrl;
        autosavePending = true;
        showLegacyAutosaveStatus('pending', settings.draftSavingLabel);

        const controller = new AbortController();
        autosaveController = controller;
        const timeoutId = setTimeout(() => controller.abort(), 45000);

        try {
            if (!window.CarlosCsrf) {
                throw new Error('CSRF helper missing');
            }
            const token = await window.CarlosCsrf.token();
            if (autosaveController !== controller || autosaveStopped) {
                return;
            }
            const params = new URLSearchParams();
            if (settings.chartContext) {
                params.set('chartContext', settings.chartContext);
            }
            params.set('demographicNo', settings.demographicNo);
            params.set('programId', settings.programId);
            params.set('note_id', settings.noteId);
            params.set('note', sentText);
            params.set('encounterDraftId', form.elements.encounterDraftId.value);
            params.set('encounterDraftEditor', form.elements.encounterDraftEditor.value);

            const response = await fetch(autosaveUrl, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'CSRF-TOKEN': token,
                    'X-Requested-With': 'XMLHttpRequest'
                },
                body: params,
                signal: controller.signal
            });
            if (autosaveController !== controller) {
                return;
            }
            const bodyText = await response.text();
            if (autosaveController !== controller || autosaveStopped) {
                return;
            }
            if (legacyAutosaveAcknowledged(response, bodyText, autosaveUrl)) {
                legacyKeptText = sentText;
                const draftId = response.headers.get('X-Carlos-Encounter-Draft-Id');
                if (/^[1-9]\d*$/.test(draftId || '')) {
                    form.elements.encounterDraftId.value = draftId;
                }
                showLegacyAutosaveStatus('saved', settings.draftSavedLabel);
            } else if (response.status === 409 && response.headers.get('X-Carlos-Note-Lock-Lost') === 'true') {
                // Only a confirmed lock loss stops autosave; unmarked 409 keeps renewing the lease.
                autosaveStopped = true;
                showLegacyAutosaveStatus('conflict', settings.draftSaveConflictLabel);
            } else {
                showLegacyAutosaveStatus('failed', settings.draftSaveFailedLabel);
            }
        } catch {
            if (autosaveController === controller && !autosaveStopped) {
                showLegacyAutosaveStatus('failed', settings.draftSaveFailedLabel);
            }
        } finally {
            clearTimeout(timeoutId);
            if (autosaveController === controller) {
                autosaveController = null;
                autosavePending = false;
                if (!autosaveStopped) {
                    setTimer();
                    const next = legacyShowAgain;
                    legacyShowAgain = null;
                    if (next && legacyKeptText === sentText) {
                        showNoteAgain(next.resolvedIssues);
                    }
                }
            }
        }
    }

    function showNoteAgain(resolvedIssues) {
        const noteField = document.getElementById('caseNote_note');
        if (noteField && noteField.value !== legacyKeptText) {
            legacyShowAgain = { resolvedIssues };
            legacyEditing = true;
            autoSave();
            return;
        }
        const elements = form.elements;
        const fields = {
            from: 'casemgmt',
            demographicNo: elements.demographicNo.value,
            providerNo: elements.providerNo.value
        };
        if (elements.chartContext) {
            fields.chartContext = elements.chartContext.value;
        }
        if (resolvedIssues) {
            fields.showResolved = 'true';
        }
        const address = settings.entryUrl;
        legacyEditing = false;
        if (elements.noteId.value === '0') {
            fields.note_edit = 'new';
            fields.resumeDraft = 'true';
            window.carlosPostForm(address, fields);
        } else {
            fields.noteId = elements.noteId.value;
            window.location.href = address + '?' + new URLSearchParams(fields);
        }
    }

    window.addEventListener('pagehide', () => {
        if (!autosaveStopped) {
            autosaveSuspended = true;
        }
        autosaveStopped = true;
        clearTimeout(autosaveTimer);
        if (autosaveController) {
            const abandoned = autosaveController;
            autosaveController = null;
            autosavePending = false;
            abandoned.abort();
        }
    });

    window.addEventListener('pageshow', (event) => {
        if (!event.persisted || !autosaveSuspended) {
            return;
        }
        autosaveSuspended = false;
        autosaveStopped = false;
        setTimer();
    });

    carlosPage.start('casemgmt.entry', (entryForm) => {
        form = entryForm;
        settings = JSON.parse(entryForm.dataset.settings || '{}');
        flag = settings.changeFlag === 'true' ? true : settings.changeFlag === 'false' ? false : null;
        legacyEditing = entryForm.dataset.lockPending !== 'true';
        const noteField = document.getElementById('caseNote_note');
        const text = noteField ? noteField.value : '';
        const stored = entryForm.dataset.textStored === 'true'
            && (entryForm.elements.noteId.value !== '0'
                || entryForm.elements.encounterDraftId.value !== ''
                || text.trim() === '');
        legacyKeptText = stored ? text : null;
        entryForm.addEventListener('input', startLegacyEditing);
        entryForm.addEventListener('change', startLegacyEditing);
        setTimer();
        const opener = carlosPage.opener();
        if (opener) {
            opener.location.reload();
        }
    });

    carlosPage.on('change', {
        'casemgmt.entry.markChanged': () => setChangeFlag(true)
    });

    carlosPage.on('click', {
        'casemgmt.entry.showResolved': (button) => {
            showNoteAgain(button.dataset.showResolved === 'true');
        },
        'casemgmt.entry.validateSave': (_button, event) => {
            if (!validateSave()) {
                event.preventDefault();
            }
        },
        'casemgmt.entry.openBilling': (button, event) => {
            event.preventDefault();
            if (button.dataset.url) {
                window.open(button.dataset.url, '', 'scrollbars=yes,menubars=no,toolbars=no,resizable=yes');
            }
        }
    });
}());
