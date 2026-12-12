/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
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
    caisiEnabled = !!panel.querySelector('[data-caisi]');
    requireIssue = data.requireIssue === 'true';
    requireObsDate = data.requireDate === 'true';
    strToday = data.today;
    notesIncrement = parseInt(data.increment, 10);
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
    if (event.target.matches('[data-template-key]') && grabEnterGetTemplate(event) === false) {
        event.preventDefault();
    }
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
        case 'assign': {
            const action = data.noteAction === 'group' ? selectGroup : assign;
            return action(form.elements['caseNote.program_no'].value, form.elements.demographicNo.value);
        }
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

function initializeNoteBatch(container) {
    const batch = container.querySelector('[data-note-batch]');
    if (!batch) return;
    batch.remove();
    const data = batch.dataset;
    const size = Number(data.size);
    if (!Number.isSafeInteger(size) || size < 0) return;
    const maximum = Number(data.maxId);
    maxNcId = Number(data.offset) > 0 && Number.isFinite(window.maxNcId)
        ? Math.max(maxNcId, maximum) : maximum;
    notesLastBatchSize = size;
    if (data.found === 'true') savedNoteId = Number(data.savedId);
    for (const item of batch.querySelectorAll('[data-unlocked]')) {
        const note = document.getElementById('n' + item.dataset.unlocked);
        if (note) note.addEventListener('click', fullView);
    }
    if (data.initial !== 'true') return;

    caseNote = "caseNote_note" + data.savedId;
    //save initial note to determine whether save is necessary
    if (document.getElementById(caseNote)) {
        origCaseNote = document.getElementById(caseNote).value;
    }

    if (data.locked === 'true') {
        alert("Another user is currently editing this note.  Please try again later.");
    }

    if (data.sameUser === 'true') {
        var viewEditedNote = confirm("You have started to edit this note in another window at " + data.lockAddress + ".\nDo you wish to continue?");
        if (viewEditedNote) {
            doscroll();
            var params = "method=updateNoteLock&demographicNo=" + demographicNo;
            jQuery.ajax({
                type: "POST",
                url: chartActionUrl("/CaseManagementEntry"),
                data: params,
                success: function () {
                    //force save when exiting chart in case we loaded edited note in other chart
                    origCaseNote += ".";
                    tmpSaveNeeded = true;
                }
            });
        } else {
            window.close();
        }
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
        autoCompleted[name] = function () { ajaxInsertTemplate(name); };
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
