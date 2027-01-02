/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
// Shared state of the classic chart scripts. Declare it without resetting an open editor.
var ctx, providerNo, demographicNo, case_program_id, requireIssue, requireObsDate, strToday;
var notesIncrement, maxNcId, savedNoteId, caseNote, origCaseNote, noteIssuesChanged;
var tmpSaveNeeded, pendingEncounterMessage, reason, updatedNoteId, origObservationDate;

/* The chart replaces its form on filter/save. Use the same initializer for
 * standalone navigation and replacement, without evaluating response text. */
function initializeChartNotes(container) {
    const panel = container.querySelector('[data-chart-notes]');
    if (!panel || panel.dataset.initialized) return;
    panel.dataset.initialized = 'true';
    const data = panel.dataset;
    ctx = data.context;
    imgPrintgreen.src = ctx + '/encounter/graphics/printerGreen.png';
    providerNo = data.provider;
    demographicNo = data.patient;
    case_program_id = data.program;
    requireIssue = data.requireIssue === 'true';
    requireObsDate = data.requireDate === 'true';
    strToday = data.today;
    notesIncrement = Number.parseInt(data.increment, 10);
    if (data.lockError) alert(data.lockError);

    // Let the caller finish restoring the filter selections first.
    jQuery(function () {
        if (!panel.isConnected) return;
        notesLoadFirstPage();
        initializeIssueAutocomplete(document);
    });
}

document.addEventListener('DOMContentLoaded', function () {
    initializeChartNotes(document);
});

document.addEventListener('keypress', function (event) {
    if (event.target.matches('[data-issue-key]') && submitIssue(event) === false) event.preventDefault();
    if (event.target.matches('[data-template-key]') && grabEnterGetTemplate(event) === false) {
        event.preventDefault();
    }
});

document.addEventListener('dblclick', function (event) {
    if (event.target.matches('[data-observation-date]')) event.target.value = '';
});
document.addEventListener('input', function (event) {
    if (event.target.matches('[data-track-issue-input]')) noteIssuesChanged = true;
});
document.addEventListener('change', function (event) {
    const control = event.target;
    if (control.matches('[data-track-issue-input], [data-track-issue-change]')) noteIssuesChanged = true;
    if (control.matches('[data-issue-mutation]')) queueIssueMutation('issueChange', control);
});

// Capture control clicks before the note's own fullView listener. These controls
// are also rebuilt client-side as a note expands, collapses or becomes editable.
document.addEventListener('click', function (event) {
    const control = event.target.closest('[data-note-action]');
    if (!control) return;
    const data = control.dataset;
    const form = document.forms.caseManagementEntryForm;
    if (control.matches('a, input[type=image]')) event.preventDefault();
    event.stopPropagation();
    if (data.noteAction !== 'calculators' && data.noteAction !== 'calculator'
            && typeof setChartCalculatorsOpen === 'function') {
        setChartCalculatorsOpen(false);
    }
    switch (data.noteAction) {
        case 'quick': return viewFullChart(fullChart !== 'true');
        case 'showFilter': return showFilter();
        case 'calculators': return toggleChartCalculators();
        case 'calculator':
            return openChartCalculator(Number(data.height), Number(data.width), data.url,
                data.window, data.external === 'true');
        case 'hideFilter': return filter(false);
        case 'filter': return filter(true);
        case 'check': return filterCheckBox(control);
        case 'student': return doStudentParticipationCheck(demographicNo);
        case 'consent': return doInformedConsent(demographicNo);
        case 'retry': return notesRetryLoad();
        case 'pasteTimer': return pasteTimer();
        case 'timer': return toggleATimer(control);
        case 'group':
            return selectGroup(form.elements['caseNote.program_no'].value, form.elements.demographicNo.value);
        case 'save': return saveNoteAjax('save', 'list');
        case 'new': return newNote(event);
        case 'sign':
        case 'verify':
        case 'bill':
            form.sign.value = 'on';
            if (data.noteAction === 'verify') form.verify.value = 'on';
            if (data.noteAction === 'bill') form.toBill.value = 'true';
            return savePage('saveAndExit', '');
        case 'close': return closeEnc(event);
        case 'discardDraft': return discardOutdatedDraft(control);
        case 'printSetup': return printSetup(event);
        case 'browser':
            return popupPage(500, 200, 'noteBrowser' + data.patient,
                chartActionUrl('/casemgmt/ViewNoteBrowser?demographic_no=' + encodeURIComponent(data.patient) + '&FirstTime=1'));
        case 'all': return notesLoadAll();
        case 'expand': return toggleFullViewForAll();
        case 'collapse': return toggleCollapseViewForAll();
        case 'min': return minView(event);
        case 'full': return fullView(event);
        case 'expandNote': return xpandView(event);
        case 'collapseNote': return collapseView(event);
        case 'minReadOnly': return minNonEditableNoteView(data.noteId);
        case 'print': return togglePrint(control.id.substring(5), event);
        case 'assignNoteIssue': return assignNoteIssue(event);
        case 'toggleIssueChecklist': return toggleIssueChecklist(control);
        case 'displayIssue': return displayIssue(data.issueWindow);
        case 'issueDelete': return queueIssueMutation('issueDelete', control);
        case 'changeDiagnosisResolved': return changeDiagnosisResolved(data.issueId);
        case 'changeDiagnosisUnresolved': return changeDiagnosisUnresolved(data.issueId);
        case 'history': return showHistory(data.noteId, event);
        case 'noPrivs': return noPrivs(event);
        case 'edit': return editNote(event);
        case 'client': return popupPage(700, 1000, 'Master1', data.url);
        case 'document': return popupPage(1000, 1200, data.window, data.url);
        case 'eform': return popupPage(700, 800, data.window, data.url + '&appointment=' + encodeURIComponent(appointmentNo));
        case 'form':
        case 'popup': return popupPage(700, 800, data.window, data.url);
        case 'email': return viewEmailByLogId(1100, 1000, data.url);
    }
}, true);

// notesLoader passes the marker from the batch it just installed.
function initializeNoteBatch(batch) {
    const data = batch.dataset;
    const maximum = Number(data.maxId);
    maxNcId = Number(data.offset) > 0 && Number.isFinite(window.maxNcId)
        ? Math.max(maxNcId, maximum) : maximum;
    if (data.found === 'true') savedNoteId = Number(data.savedId);
    for (const item of batch.querySelectorAll('[data-unlocked]')) {
        const note = document.getElementById('n' + item.dataset.unlocked);
        if (note) note.addEventListener('click', fullView);
    }
    initializeNoteIssues();
    if (data.initial !== 'true') return;

    caseNote = "caseNote_note" + data.savedId;
    const editor = document.getElementById(caseNote);
    if (editor) {
        origCaseNote = editor.value;
        if (data.restoredDraftPending === 'true') {
            // Recovery already has a backup. Switching notes still requires an explicit save.
            acknowledgedDrafts.set(editor, {noteId: data.savedId, text: editor.value, needsRetry: false});
            origCaseNote = null;
        }
    }

    if (data.locked === 'true') {
        alert("Another user is currently editing this note.  Please try again later.");
    }

    if (data.sameUser === 'true') {
        var viewEditedNote = confirm("You have started to edit this note in another window at " + data.lockAddress + ".\nDo you wish to continue?");
        if (!viewEditedNote) {
            // The lock stays with the other editor. A tab opened by the user may
            // refuse close(), so leave no writable editor or running draft timer.
            lostNoteLock = true;
            needToReleaseLock = false;
            clearAutoSaveTimer();
            const form = document.forms.caseManagementEntryForm;
            form.inert = true;
            // Keep the explanation readable by assistive technology outside the inert form.
            const status = document.getElementById("autosaveTime");
            if (status) form.before(status);
            showAutosaveStatus("conflict", draftSaveConflictMessage);
            encounterWindow().close();
            return;
        }
        doscroll();
        var params = "method=updateNoteLock&demographicNo=" + demographicNo;
        jQuery.ajax({
            type: "POST",
            url: chartActionUrl("/CaseManagementEntry"),
            data: params,
            success: function () {
                //force save when exiting chart in case we loaded edited note in other chart
                origCaseNote = null;
                tmpSaveNeeded = true;
            }
        });
    }

    jQuery(document).ready(function () {
        if (data.singleLine === 'true') {
            // The provider's single-line format: fold each shortened (stale) note onto one line with its
            // date. These notes carry the Maximize image (name fullViewTrigger). Clicking it twice, to expand
            // the note and fold it again, stopped working when fullViewById began adding a Minimize image of
            // its own beside it: the second click hit the Maximize image and expanded the note again.
            jQuery("img[name='fullViewTrigger'][id^='quitImg']").each(function () {
                minStaleNoteView(this.id.substring('quitImg'.length));
            });
        }
    });

    document.forms["caseManagementEntryForm"].noteId.value = data.savedId;

    // The chart render owns its message; asynchronous fragments never borrow another window's bean.
    var encounterMessage = typeof pendingEncounterMessage === 'string'
        ? pendingEncounterMessage : "";
    if (encounterMessage && document.getElementById(caseNote)) {
        document.getElementById(caseNote).value += "\n\n" + encounterMessage;
        if (typeof pendingEncounterMessage === 'string') pendingEncounterMessage = '';
    }
    const body = batch.querySelector('[data-body]');
    if (body && document.getElementById(caseNote)) {
        document.getElementById(caseNote).value += "\n\n" + body.dataset.body;
    }

    // Existing note: flag note_edit as "existing". New note: init newNoteIdx.
    if (data.found === 'true') {
        document.forms["caseManagementEntryForm"].note_edit.value = "existing";
    } else {
        document.forms["caseManagementEntryForm"].newNoteIdx.value = data.savedId;
    }

    setupNotes();
    jQuery('#' + caseNote).on('keyup', monitorCaseNote);
    jQuery('#' + caseNote).on('paste', function(e) {
        // Let the paste happen first, then resize
        setTimeout(adjustCaseNote, 0);
    });

    document.getElementById(caseNote).addEventListener('click', getActiveText);

    //flag for determining if we want to submit case management entry form with enter key pressed in auto completer text box
    window.submitIssues = false;
    noteIssuesChanged = false;

    for (const element of batch.querySelectorAll('[data-template]')) {
        const name = element.dataset.template;
        autoCompleted[name] = function () { chooseTemplatePlacement(name); };
        if (!autoCompList.includes(name)) autoCompList.push(name);
        itemColours[name] = "99CCCC";
    }
    try {
         new Autocompleter.Local('enTemplate', 'enTemplate_list', autoCompList, {
             colours: itemColours,
             afterUpdateElement: menuAction
         });
    } catch (error) {
        console.error("Failed to initialize Autocompleter.Local:", error);
    }

    //start timer for autosave
    setTimer();

    reason = data.reason;

    if (typeof messagesLoaded == 'function') {
        messagesLoaded(data.savedId);
    }
}

// A compact save replaces the issue fragment before its acknowledgement
// can be used by a note switch. Consume the marker synchronously and only once.
function initializeNoteIssues(submittedText) {
    const marker = document.querySelector('[data-issue-fields]');
    if (!marker) return;
    const data = marker.dataset;
    marker.remove();
    if (!data.savedId) {
        initializeIssueAutocomplete(document.getElementById('noteIssues'));
    } else {
        destroyNoteIssueAutocomplete();
        var origId = data.originalId;
        var newId = data.savedId;
        var oldDiv;
        var newDiv;
        var prequel = ["n", "sig", "signed", "full", "bgColour", "print", "editWarn"];

        for (var idx = 0; idx < prequel.length; ++idx) {
            oldDiv = prequel[idx] + origId;
            newDiv = prequel[idx] + newId;
            if ($(oldDiv) != null)
                $(oldDiv).id = newDiv;
        }
        updatedNoteId = newId;

        var noteTxt = data.noteText;
        if (data.preserve === 'true') {
            // The following chart request can fail: retain the saved editor,
            // its controls and its new revision identity for a safe retry.
            var editor = $(caseNote);
            editor.id = "caseNote_note" + newId;
            caseNote = editor.id;
            document.forms["caseManagementEntryForm"].noteId.value = newId;
            document.forms["caseManagementEntryForm"].note_edit.value = "existing";
            // The server may have refreshed a generated issue summary. Keep later
            // typing dirty against the acknowledged revision if the chart load fails.
            if (typeof submittedText === 'string' && typeof noteTxt === 'string') {
                origCaseNote = noteTxt.replace(/\r\n?/g, '\n');
                if (editor.value === submittedText && editor.value !== origCaseNote) editor.value = origCaseNote;
            } else {
                origCaseNote = editor.value;
            }
            origObservationDate = $("observationDate").value;
            noteIssuesChanged = false;
            var printControl = $("print" + newId);
            if (printControl) {
                var printSelected = noteIsQeued(newId) >= 0;
                setPrintControlSelected(printControl, printSelected,
                        ctx + "/encounter/graphics/" + (printSelected ? "printerGreen.png" : "printer.png"));
            }
            initializeIssueAutocomplete(document.getElementById('noteIssues'));
        } else {
            completeChangeToView(noteTxt, newId);
        }

        if (origId.substr(0, 1) == "0") {
            // A first save turns a new-note container into a saved one so the print
            // loops (nc1..maxNcId) can find it. The container is not "nc" + origId: the
            // page renders the initial note as nc<offset><idx> ("nc00" for n0) and
            // newNote() as nc0N, so walk up from the note div renamed above instead.
            var savedNoteDiv = $("n" + newId);
            var noteContainer = savedNoteDiv != null ? savedNoteDiv.parentNode : null;
            if (noteContainer != null && noteContainer.id != null && noteContainer.id.indexOf("nc") == 0
                    && typeof maxNcId == "number" && !Number.isNaN(maxNcId)) {
                maxNcId = maxNcId + 1;
                noteContainer.id = "nc" + maxNcId;
            }
        }

        if (data.dateError) alert(data.dateError);
    }
    const backgroundColorId = "bgColour" + data.index;
    const backgroundColorInput = document.getElementById(backgroundColorId);
    let txtColour = "#000000";
    let background = "#CCCCFF";
    if (backgroundColorInput) {
        const txtStyles = backgroundColorInput.value.split(";");
        txtColour = txtStyles[0].substr(txtStyles[0].indexOf("#"));
        background = txtStyles[1].substr(txtStyles[1].indexOf("#"));
    }

    const observationDateInput = document.getElementById("observationDate");
    if (observationDateInput) {
        observationDateInput.style.color = txtColour;
        observationDateInput.style.backgroundColor = background;
    }


    const summaryId = "summary" + data.index;
    const summaryDiv = document.getElementById(summaryId);
    if (summaryDiv) {
        summaryDiv.style.color = txtColour;
        summaryDiv.style.backgroundColor = background;
    }

    const toggleIssueElement = document.getElementById("toggleIssue");
    if (toggleIssueElement) {
        toggleIssueElement.disabled = false;
        toggleIssueElement.setAttribute("aria-expanded", String(showIssue));
    }

    if (showIssue) {
        const resolvedElement = document.getElementById("noteIssues-resolved");
        if (resolvedElement) {
            resolvedElement.style.display = "block"; // Make visible
        }

        const unresolvedElement = document.getElementById("noteIssues-unresolved");
        if (unresolvedElement) {
            unresolvedElement.style.display = "block"; // Make visible
        }
        for (var idx = 0; idx < expandedIssues.length; ++idx)
            displayIssue(expandedIssues[idx]);
    }

    //do we have a custom encounter type?  if so add an option to the encounter type select
    var encounterType = data.encounterType;
    var selectEnc = data.select;
    const selectElement = document.getElementById(selectEnc);
    if (selectElement) {
        if ( selectElement.value == "" && encounterType != "" ) {
            const newOption = document.createElement('option');
            newOption.text = encounterType;
            newOption.value = encounterType;

            try
            {
                selectElement.add(newOption,null); // standards compliant
            }
            catch(ex)
            {
                selectElement.add(newOption); // IE only
            }

            selectElement.selectedIndex = selectElement.options.length - 1;
        }

        try {
        new Autocompleter.SelectBox(selectEnc);
        } catch (error) {
            console.error("Failed to initialize Autocompleter.SelectBox:", error);
        }

    }


    //store observation date so we know if user changes it
    if (observationDateInput) {
        origObservationDate = observationDateInput.value;

        //create calendar
        Calendar.setup({
            inputField: "observationDate",
            ifFormat: "%d-%b-%Y %H:%M",
            showsTime: true,
            button: "observationDate_cal",
            singleClick: true,
            step: 1
        });
    }
}
