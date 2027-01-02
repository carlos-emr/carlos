/*
    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
    Modifications by CARLOS Contributors, 2026.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

*/

    // Read once while the browser is executing this chart's own script tag.
    var chartSettings = document.currentScript.dataset;
    var invalidObservationDateError = chartSettings.invalidObservationDateLabel;

    var noteEditorLabel = chartSettings.noteEditorLabel;
    var noteLoadError = chartSettings.noteLoadErrorLabel;
    var noteEditRequest = 0;
    // The note the latest edit request is for (null for New Note). The server knows a lock only by this
    // window's session, not by the click that took it, so a stale or abandoned request gives a lock back only
    // when no newer request is for the same note: that newer request is using the lock.
    var noteEditTarget = null;
    // The note whose lock a stale answer kept because the latest request was for it (null for none). Cleared when
    // that request opens its editor, ends, or is replaced by a request for another note, so a later request that
    // opens nothing never gives back a lock this window, or another window of the same login, is using.
    var noteLockKeptForRequest = null;

    // Starts an edit request for note `target` (null for New Note) and returns its number. A lock a stale answer
    // kept for the request this one replaces is given back, unless this request is for the same note (it uses
    // the lock) or an editor here is open on that note: no request is left to use it.
    function startEditRequest(target) {
        var kept = noteLockKeptForRequest;
        if (kept !== null && kept !== target) {
            noteLockKeptForRequest = null;
            if (!editorOpenOn("n" + kept)) removeLock("n" + kept);
        }
        noteEditTarget = target;
        return ++noteEditRequest;
    }

    // Ends an edit request that opened nothing: its question was declined, a refusal was shown, its note could not
    // be read, or the user kept the note open here. Its note then stops being the latest request's target, so a
    // stale answer for that note arriving later gives its lock back. A lock a stale answer already kept for this
    // request is given back now, unless an editor here is open on that note. A newer request is left alone.
    function endEditRequest(request) {
        if (request !== noteEditRequest) return;
        var kept = noteLockKeptForRequest;
        noteEditTarget = null;
        noteLockKeptForRequest = null;
        if (kept !== null && !editorOpenOn("n" + kept)) removeLock("n" + kept);
    }

    // Releases of a note's lock that this window has sent and the server has not answered yet, by note id. Until
    // one is answered the server may still have the lock as this window's, and the release, arriving after a newer
    // Edit of the note took the lock again, would take it from that Edit's editor (its save is then refused).
    var noteLockReleases = {};

    // Records a release of note `nId`'s lock as sent. Returns the function to call once it is answered, or given
    // up on; when no release of the note is left unanswered, that runs the Edits waiting for one (whenNoteLockReleased).
    function noteLockReleaseSent(nId) {
        var release = noteLockReleases[nId] || (noteLockReleases[nId] = {unanswered: 0, waiting: []});
        release.unanswered++;
        var answered = false;
        return function () {
            if (answered) return;
            answered = true;
            if (--release.unanswered > 0) return;
            delete noteLockReleases[nId];
            release.waiting.forEach(function (next) { next(); });
        };
    }

    // How many releases of each note's lock sent from here have been answered, by note id. A release answered while
    // an Edit of the note waits for the server to confirm its lock (editNote) may have reached the server after that
    // confirmation and removed the lock, so the Edit compares this count from before it asked with the count when the
    // answer comes, and asks again when it changed.
    var noteLockReleaseAnswers = {};

    // Counts an answered release of note `nId`'s lock (removeLock).
    function noteLockReleaseAnswered(nId) {
        noteLockReleaseAnswers[nId] = noteLockReleasesAnswered(nId) + 1;
    }

    // How many releases of note `nId`'s lock sent from here have been answered.
    function noteLockReleasesAnswered(nId) {
        return Object.prototype.hasOwnProperty.call(noteLockReleaseAnswers, nId) ? noteLockReleaseAnswers[nId] : 0;
    }

    // Runs `next` once every release of note `nId`'s lock sent from here has been answered, and says whether it
    // waits; when none is unanswered it returns false and `next` is not run.
    function whenNoteLockReleased(nId, next) {
        var release = noteLockReleases[nId];
        if (!release) return false;
        release.waiting.push(next);
        return true;
    }

    // Late releases of a note's lock, by note id. A release is late from the moment an Edit of the note stops
    // waiting for it (removeLock) until it is answered and the lock has been checked again (checkNoteLockAgain).
    // Meanwhile the release can reach the server after the Edit's editor took the lock, and remove it until the
    // page takes it back. A save that reaches the server in that gap is refused as a lost lock, and the editor
    // would stop saving although the lock is about to be its own again. So:
    // - Until every late release of the note is answered, and while the lock is being checked again, the note's
    //   lock is settling (noteLockIsSettling): saves of the note wait (whenNoteLockSettled), their controls showing
    //   the save, and autosave skips its turns. A release still unanswered a minute after it went late is not
    //   waited for any longer: the page checks the lock itself, and the saves go.
    // - A background save of the note (Save, the note-switch save; a draft save, once, on its next turn) refused as
    //   a lost lock while a release of it is late, or after it was sent while one was, is sent once more after the
    //   lock has been checked again (retryNoteSaveAfterLockCheck). A second refusal is the lock lost while editing,
    //   as in OSCAR 19, and so is a first one after which the lock is still settling a minute later; the text stays
    //   in the editor. Sign & Save submits the whole page and is not sent again: the server's refusal of it keeps
    //   the typed text on the page it returns (docs/chart-note-locks.md).
    // A check gets a minute to answer; then it counts as done, so that nothing waits for it longer.
    var NOTE_LOCK_SETTLING_MAX_MS = 60000;
    // How long a question whether this window holds a note's lock (confirmNoteLockHeld) may go unanswered.
    var NOTE_LOCK_CHECK_TIMEOUT_MS = 20000;
    var noteLockLateReleases = {};

    // Records that a release of note `nId`'s lock has gone late. Returns the function to call once it is answered:
    // that checks the lock again, and forgets the release when the check is done.
    function noteLockSettling(nId) {
        var late = noteLockLateReleases[nId] || (noteLockLateReleases[nId] =
            {unanswered: 0, awaited: 0, checking: false, checks: [], waiting: [], autosaveRefused: false});
        late.unanswered++;
        late.awaited++;
        var answered = false;
        var awaited = true;
        function noLongerAwaited() {
            if (!awaited) return;
            awaited = false;
            late.awaited--;
        }
        var limit = setTimeout(function () {
            noLongerAwaited();
            checkNoteLockAgain(nId);
        }, NOTE_LOCK_SETTLING_MAX_MS);
        return function () {
            if (answered) return;
            answered = true;
            clearTimeout(limit);
            noLongerAwaited();
            checkNoteLockAgain(nId, function () { late.unanswered--; });
        };
    }

    // Checks whether this window still holds note `nId`'s lock, and takes it again for an editor open here if it is
    // free (retakeNoteLockAfterLateRelease); `done`, if given, runs once that is over. Asked while a check runs, the
    // check is made again when it ends: the release may have removed the lock after it was checked. When the last
    // check ends, the late releases that have been answered are forgotten, and the saves waiting for the lock go.
    function checkNoteLockAgain(nId, done) {
        var late = noteLockLateReleases[nId];
        if (!late) {
            if (done) done();
            return;
        }
        late.checks.push(done || function () {});
        if (late.checking) return;
        check();

        function check() {
            late.checking = true;
            var asked = late.checks.length;
            var over = false;
            var limit = setTimeout(checked, NOTE_LOCK_SETTLING_MAX_MS);
            retakeNoteLockAfterLateRelease(nId, checked);

            function checked() {
                if (over) return;
                over = true;
                clearTimeout(limit);
                if (late.checks.length > asked) {
                    check();
                    return;
                }
                late.checking = false;
                var checks = late.checks;
                late.checks = [];
                checks.forEach(function (doneChecking) { doneChecking(); });
                if (late.unanswered === 0 && noteLockLateReleases[nId] === late) delete noteLockLateReleases[nId];
                if (noteLockIsSettling(nId)) return;
                var waiting = late.waiting;
                late.waiting = [];
                waiting.forEach(function (send) { send(); });
            }
        }
    }

    // Whether a release of note `nId`'s lock is late (noteLockSettling) and not yet forgotten.
    function noteLockReleaseLate(nId) {
        return nId != null && Object.prototype.hasOwnProperty.call(noteLockLateReleases, String(nId));
    }

    // Whether note `nId`'s lock is settling: a late release of it is still awaited (answered neither in time nor
    // within the minute after), or the lock is being checked again.
    function noteLockIsSettling(nId) {
        if (!noteLockReleaseLate(nId)) return false;
        var late = noteLockLateReleases[String(nId)];
        return late.awaited > 0 || late.checking;
    }

    // Runs `send`, a save of note `nId`, at once, or once the note's lock has settled (noteLockIsSettling).
    function whenNoteLockSettled(nId, send) {
        if (!noteLockIsSettling(nId)) {
            send();
            return;
        }
        noteLockLateReleases[String(nId)].waiting.push(send);
    }

    // Whether a save of note `nId` refused as a lost lock may have been refused because of a late release of the
    // note's lock: one is late now, or was when the save was sent (`lateWhenSent`). Such a save is sent once more
    // (retryNoteSaveAfterLockCheck), not reported as a lost lock.
    function noteLockRefusalMayBeLateRelease(nId, lateWhenSent) {
        return lateWhenSent || noteLockReleaseLate(nId);
    }

    // Has note `nId`'s lock checked again (checkNoteLockAgain), then runs `retry`, the refused save sent once more.
    // When no release of the note is late any more, that check has been made since the save was sent: `retry`
    // runs at once. If the lock is still settling a minute later, `giveUp` runs instead.
    function retryNoteSaveAfterLockCheck(nId, retry, giveUp) {
        if (!noteLockReleaseLate(nId)) {
            retry();
            return;
        }
        var decided = false;
        var limit = setTimeout(function () {
            if (decided) return;
            decided = true;
            giveUp();
        }, NOTE_LOCK_SETTLING_MAX_MS);
        noteLockLateReleases[String(nId)].waiting.push(function () {
            if (decided) return;
            decided = true;
            clearTimeout(limit);
            retry();
        });
        checkNoteLockAgain(String(nId));
    }

    // Whether an autosave of note `nId` refused as a lost lock may have been refused because of a late release of
    // its lock. Only the first such refusal while the release is late is taken so: the lock is checked again, and
    // the next turn sends the draft. A second one is the lock lost.
    function autosaveRefusalMayBeLateRelease(nId, lateWhenSent) {
        if (!noteLockRefusalMayBeLateRelease(nId, lateWhenSent)) return false;
        if (!noteLockReleaseLate(nId)) return true;
        var late = noteLockLateReleases[String(nId)];
        if (late.autosaveRefused) return false;
        late.autosaveRefused = true;
        checkNoteLockAgain(String(nId));
        return true;
    }

    // The id of the note this window's editor is open on, as its element names it ("n" + id), or null.
    function editorNoteId() {
        var editor = $(caseNote);
        var holder = editor ? editor.parentNode : null;
        return holder && /^n/.test(holder.id) ? holder.id.substr(1) : null;
    }

    // Whether this window's editor is open on note element `txt` ("n" + note id), and so is using its lock.
    function editorOpenOn(txt) {
        return $(caseNote) != null && $(caseNote).parentNode.id === txt;
    }

    var ctx;        //url context
    var providerNo;
    var demographicNo;
    var case_program_id;
    // Captured once by the containing chart. AJAX fragments must never replace it with
    // the most recently opened window's context for the same patient.
    var chartContext = window.carlosChartContext || '';

    function chartActionUrl(path) {
        var url = ctx + path;
        if (!chartContext) return url;
        var query = url.indexOf('?');
        return query === -1
            ? url + '?chartContext=' + encodeURIComponent(chartContext)
            : url.substring(0, query + 1) + 'chartContext=' + encodeURIComponent(chartContext)
                + '&' + url.substring(query + 1);
    }

    // A rendering failure after the JSP buffer fills can still arrive as a 200.
    // Check the raw response before replacing the editor or running any scripts.
    function chartPanelComplete(request) {
        if (request.responseText?.trimEnd().endsWith("<!--carlos-chart-panel-end-->")) return true;
        showChartLoadError("notCPP", "");
        return false;
    }

    var requireIssue = true;
    var requireObsDate = true;
    var needToReleaseLock = true;

    var X = 10;
    var small = 60;
    var normal = 166;
    var medium = 272;
    var large = 378;
    var full = 649;

    var itemColours = new Object();
    var autoCompleted = Object.create(null);
    var autoCompList = new Array();
    var measurementWindows = new Array();
    var openWindows = new Object();
    var origCaseNote = "";
    var origObservationDate = "";
    var calendar;
    var reloadWindows = new Object();
    var updateDivTimer = null;
    var echartDoctorPanels = [];
    if (chartSettings.showFamilyDoctor === "true") {
        echartDoctorPanels.push({path: "/encounter/displayFamilyDoctor", id: "fDoc"});
    }
    if (chartSettings.showReferringDoctor === "true") {
        echartDoctorPanels.push({path: "/encounter/displayReferringDoctor", id: "rDoc"});
    }
    var activeCCWindows = [];

    function openCCEHRWindow(url, demographicNo) {
        var w = window.open(url, 'CC_EHR_' + demographicNo, 'width=800,height=650');
        activeCCWindows.push(w);
    }

    function popupPage(vheight, vwidth, name, varpage) { //open a new popup window
        if (varpage == null || varpage == -1) {
            return false;
        }
        if (typeof ctx === 'string' && varpage.startsWith('../')) {
            varpage = ctx + varpage.substr(2);
        }
        var page = "" + varpage;
        windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=600,screenY=200,top=0,left=0";
        // A named popup may still have a different chart as its opener, even for the same patient.
        var eform = typeof ctx === 'string' && page.startsWith(ctx + '/eform/');
        var popup = window.open(page, eform ? '_blank' : name, windowprops);
        if (!popup) {
            // The navigation link registers its reload target before attempting to open.
            if (!openWindows[name]) {
                delete reloadWindows[name];
                delete reloadWindows[name + "div"];
            }
            return false;
        }
        openWindows[name] = popup;
        if (eform) registerEformFaxWindow(popup);

        if (page.indexOf("/encounter/oscarMeasurements/SetupMeasurements") !== -1
                || page.indexOf("/encounter/oscarMeasurements/ViewTemplateFlowSheet") !== -1
                || page.indexOf("/encounter/oscarMeasurements/ViewAddMeasurementData") !== -1) {
            registerMeasurementWindow(openWindows[name]);
        }

        if (popup.opener == null) popup.opener = self;
        popup.focus();
        if (updateDivTimer == null) {
            updateDivTimer = setInterval(function () {
                Object.keys(openWindows).forEach(function (key) {
                    if (openWindows[key] && !openWindows[key].closed) return;

                    var url = reloadWindows[key];
                    var div = reloadWindows[key + "div"];
                    delete openWindows[key];
                    delete reloadWindows[key];
                    delete reloadWindows[key + "div"];
                    if (url != null) loadDiv(div, url, 0);
                });
                if (Object.keys(openWindows).length === 0) {
                    clearInterval(updateDivTimer);
                    updateDivTimer = null;
                }
            }, 1000);
        }
    }

    // Keep the binding in this chart, never in shared browser storage. The cover
    // replaces the eForm document, but its window identity survives navigation.
    var eformFaxTargets = new WeakMap();
    var insertedFaxJobs = new Set();

    function registerEformFaxWindow(source, chooser) {
        if (eformFaxTargets.has(source)) return;
        if (chooser) {
            // Inherit the original binding, even if the chart changed while selecting a form.
            var original = eformFaxTargets.get(chooser);
            if (original) eformFaxTargets.set(source, original);
            return;
        }
        var editor = document.getElementById(caseNote);
        var reference = heldNoteReference();
        var form = document.forms.caseManagementEntryForm;
        var draft = form?.elements.encounterDraftEditor?.value;
        if (form?.elements.demographicNo?.value !== String(demographicNo)) return;
        if (!editor || editor.readOnly || editor.disabled || reference === null || !draft
                || document.getElementById('signed' + editorNoteId())?.value !== 'false') return;
        eformFaxTargets.set(source, {editor: editor, reference: reference, draft: draft, form: form,
            patient: String(demographicNo), provider: String(providerNo), context: chartContext,
            visit: form.elements.appointmentNo?.value});
    }

    function recordQueuedEformFax(source) {
        var target = eformFaxTargets.get(source);
        if (!target || source.closed || source.location.pathname !== ctx + '/fax/faxAction') return false;
        var receipt = source.document.getElementById('eformFaxReceipt')?.dataset;
        if (!receipt?.job || !receipt.text || receipt.patient !== target.patient || receipt.provider !== target.provider
                || target.patient !== String(demographicNo) || target.provider !== String(providerNo)
                || target.context !== chartContext || heldNoteReference() !== target.reference
                || document.forms.caseManagementEntryForm !== target.form
                || target.form.elements.demographicNo?.value !== target.patient
                || target.form.elements.appointmentNo?.value !== target.visit
                || target.form.elements.encounterDraftEditor?.value !== target.draft
                || document.getElementById(caseNote) !== target.editor
                || document.getElementById('signed' + editorNoteId())?.value !== 'false') return false;
        if (insertedFaxJobs.has(receipt.job)) return true;
        if (departingNote || noteSwitchSavePending || noteLockIsSettling(editorNoteId())) return false;
        return pasteToEncounterNote(receipt.text, target.editor, function (editor) {
            insertedFaxJobs.add(receipt.job);
            editor.dispatchEvent(new Event('input', {bubbles: true}));
        }, source, true);
    }

    function urlencode(str) {
        return encodeURIComponent(str);
    }

    function registerMeasurementWindow(measurementWindow) {
        if (measurementWindow == null) {
            return;
        }
        for (var idx = 0; idx < measurementWindows.length; ++idx) {
            if (measurementWindows[idx] === measurementWindow) {
                return;
            }
        }
        measurementWindows.push(measurementWindow);
    }

    function registerNestedMeasurementWindow(parentWindow, measurementWindow) {
        if (!isExpectedMeasurementSource(parentWindow)) {
            return;
        }
        registerMeasurementWindow(measurementWindow);
    }

    // Bind a new prevention to the exact chart editor that opened it. A named popup
    // can be reused, and the clinician can change notes while the form is open.
    var flowsheetPreventions = new WeakMap();
    function registerFlowsheetPrevention(source, patient, type, label) {
        flowsheetPreventions.delete(source);
        var reference = heldNoteReference();
        var editor = document.getElementById(caseNote);
        if (!isExpectedMeasurementSource(source) || patient !== String(demographicNo)
                || !editor || editor.readOnly || reference === null || !type || !label) return;
        flowsheetPreventions.set(source, {editor: editor, reference: reference, type: type, label: label,
            draftEditor: document.forms.caseManagementEntryForm.elements.encounterDraftEditor?.value});
    }

    function completeFlowsheetPrevention(source, saved) {
        var target = flowsheetPreventions.get(source);
        flowsheetPreventions.delete(source);
        if (!target || saved.patient !== String(demographicNo) || saved.provider !== String(providerNo)
                || saved.type !== target.type || !saved.date || heldNoteReference() !== target.reference
                || document.forms.caseManagementEntryForm.elements.encounterDraftEditor?.value !== target.draftEditor) return;
        var text = target.label + ' (' + saved.completed + ') ' + saved.date;
        pasteToEncounterNote(text, target.editor, function (editor) {
            editor.dispatchEvent(new Event('input', {bubbles: true}));
            autoSave();
        }, source);
    }

    function measurementLoaded(name) {
        registerMeasurementWindow(openWindows[name]);
    }

    function onClosing() {
        for (var idx = 0; idx < measurementWindows.length; ++idx) {
            if (!measurementWindows[idx].closed)
                measurementWindows[idx].parentChanged = true;
        }

        var editor = document.forms['caseManagementEntryForm'];
        if (needToReleaseLock && editor && editor.noteId) {
            //release lock on note via sendBeacon (reliable on page unload)
            var url = chartActionUrl("/CaseManagementEntry");
            var nId = editor.noteId.value;
            var params = "method=releaseNoteLock&providerNo=" + providerNo + "&demographicNo=" + demographicNo + "&noteId=" + nId;
            var csrfToken = CarlosAjax.getCsrfToken();
            if (csrfToken) {
                params += "&CSRF-TOKEN=" + encodeURIComponent(csrfToken);
            }
            navigator.sendBeacon(url, new Blob([params], {type: 'application/x-www-form-urlencoded'}));
        }
    }

    /** A prescription, group note or form window opened from this chart may still use its editor. */
    function chartWindowIsOpen() {
        return Object.keys(openWindows).some(function (name) {
            return openWindows[name] && !openWindows[name].closed;
        });
    }

    /**
     * Tells the server to let go of the editor it keeps for this window. Nothing is sent for an editor
     * with unsaved changes, and the server refuses for one that has a stored draft.
     */
    function releaseEditorForm(event) {
        var form = document.forms['caseManagementEntryForm'];
        var editorName = form && form.elements && form.elements.encounterDraftEditor;
        var editor = $(caseNote);
        var observationDate = $("observationDate");
        // needToReleaseLock is false while Sign & Save leaves the chart: that save releases the editor.
        // A page in the browser's back/forward cache can come back with its editor.
        if ((event && event.persisted) || !needToReleaseLock || !editorName || !editorName.value || !editor
                || origCaseNote !== editor.value || noteIssuesChanged
                || (observationDate && origObservationDate !== observationDate.value) || chartWindowIsOpen()) return;
        navigator.sendBeacon(chartActionUrl("/CaseManagementEntry"), new URLSearchParams({
            method: "cleanup",
            demographicNo: demographicNo,
            encounterDraftEditor: editorName.value,
            "CSRF-TOKEN": CarlosAjax.getCsrfToken()
        }));
    }

    // Use pagehide for lock release on actual page unload (navigation, tab close, window close).
    // Do NOT use visibilitychange here — it fires on tab switch and minimize, which would
    // prematurely release the note lock while the user is still editing.
    window.addEventListener('pagehide', function(event) {
        onClosing();
        releaseEditorForm(event);
    });

    var numMenus = 3;
    function showMenu(menuNumber, eventObj) {
        var menuId = 'menu' + menuNumber;
        return showPopup(menuId, eventObj);
    }

    /*
    *Set expand and collapse images for navbar divs and show/hide lines above threshold
    *Store function event listeners so we start/stop listening
    */
    var imgfunc = new Object();
    var obj = {};
    function listDisplay(Id, threshold) {
        if (threshold == 0)
            return;

        var listId = Id + "list";
        var list = $(listId);
        // Folder panels manage visibility with their own disclosure buttons. The flat-row
        // image indices and column cutoff must not count or toggle folder headers/children.
        if (list.getAttribute('data-filed-in-folders') === 'true')
            return;

        var saveThreshold = Id + "threshold";
        if ($(saveThreshold) != null)
            $(saveThreshold).value = threshold;

        var items = list.getElementsByTagName('li');
        items = $A(items);

        var topName = "img" + Id + "0";
        var midName = "img" + Id + (threshold - 1);
        var lastName = "img" + Id + (items.length - 1);
        var topImage = $(topName);
        var midImage = $(midName);
        var lastImage = $(lastName);
        var expand;
        var expandPath = ctx + "/encounter/graphics/expand.gif";
        var collapsePath = ctx + "/messenger/img/collapse.gif";
        var transparentPath = ctx + "/images/clear.gif";

        for (var idx = threshold; idx < items.length; ++idx) {
            if (items[idx].style.display != 'none') {
                items[idx].carlosExpandedDisplay = items[idx].style.display;
                items[idx].style.display = 'none';
                expand = true;
            } else {
                items[idx].style.display = items[idx].carlosExpandedDisplay !== undefined
                    ? items[idx].carlosExpandedDisplay : 'flex';
                expand = false;
            }
        }

        if (expand) {
            topImage.src = transparentPath;
            lastImage.src = transparentPath;
            midImage.src = expandPath;
            midImage.title = (items.length - threshold) + " items more";

            Element.stopObserving(topImage, "click", imgfunc[topName]);
            Element.stopObserving(lastImage, "click", imgfunc[lastName]);

            imgfunc[midName] = clickListDisplay.bindAsEventListener(obj, Id, threshold);
            Element.observe(midImage, "click", imgfunc[midName]);
        } else {
            topImage.src = collapsePath;
            lastImage.src = collapsePath;
            midImage.src = transparentPath;
            midImage.title = "";

            Element.stopObserving(midImage, "click", imgfunc[midName]);

            imgfunc[topName] = clickListDisplay.bindAsEventListener(obj, Id, threshold);
            Element.observe(topImage, "click", imgfunc[topName]);

            imgfunc[lastName] = clickListDisplay.bindAsEventListener(obj, Id, threshold);
            Element.observe(lastImage, "click", imgfunc[lastName]);
        }

    }

    function clickListDisplay(e) {
        Event.stop(e);
        var data = $A(arguments);
        data.shift();
        listDisplay(data[0], data[1]);
    }


    function grabEnter(id, event) {
        var keyCode = event.keyCode ? event.keyCode : event.which ? event.which : event.charCode;
        if (keyCode == 13) {
            $(id).click();
            return false;
        }

        return true;
    }
    /**
     * Initializes the active note textarea after it is loaded via AJAX.
     * Resizes the textarea to fit content, scrolls it into view, binds
     * wheel passthrough and input.autosize handlers, and sets initial focus.
     * Called from ChartNotesAjax.jsp on initial note load.
     */
    function setupNotes() {
        adjustCaseNote();
        var noteEl = document.getElementById(caseNote);
        if (!noteEl) return;
        var $caseNoteElement = jQuery(noteEl);
        // The note batch may arrive after the user has started navigating the ChartSpace
        // headings or an add menu. Both setCaretPosition and jQuery.focus move keyboard focus.
        var frame = typeof chartSpaceNotesOnly !== 'undefined' && chartSpaceNotesOnly && window.frameElement;
        var chart = frame && frame.ownerDocument;
        var focusNote = !chart || chart.activeElement === frame
            || (chart.activeElement === chart.body && chart.hasFocus());
        if (focusNote) {
            setCaretPosition(noteEl, noteEl.value.length);
        } else {
            noteEl.setSelectionRange(noteEl.value.length, noteEl.value.length);
        }

        // Scroll the wrapper so the note textarea is visible at the top
        scrollToNote();

        enableNotePassthroughScroll($caseNoteElement);

        // Auto-expand textarea as user types or presses Enter
        $caseNoteElement.off('input.autosize').on('input.autosize', function() {
            adjustCaseNote();
        });

        if (focusNote) $caseNoteElement.focus();
    }

    // Scrolls encMainDivWrapper so the active note textarea is at the top of the visible area
    function scrollToNote() {
        if (!caseNote) return;
        var $note = jQuery("#" + caseNote);
        var $wrapper = jQuery("#encMainDivWrapper");
        if (!$note.length || !$wrapper.length) return;

        // Calculate note position relative to the wrapper's scroll content
        var noteOffsetTop = $note.offset().top;
        var wrapperOffsetTop = $wrapper.offset().top;
        var currentScroll = $wrapper.scrollTop();
        $wrapper.scrollTop(currentScroll + noteOffsetTop - wrapperOffsetTop);
    }

    // Forward trackpad/wheel scroll events from the note textarea to the page wrapper
    // so that scrolling works when the cursor is inside the textarea
    function enableNotePassthroughScroll($note) {
        if (!$note.length) return;
        $note.off('wheel.passthrough').on('wheel.passthrough', function(e) {
            var wrapper = document.getElementById('encMainDivWrapper');
            if (wrapper) {
                wrapper.scrollTop += e.originalEvent.deltaY;
                e.preventDefault();
            }
        });
    }

    jQuery(function() {

        // Keyboard shortcuts
        jQuery(document).on('keydown', function(e) {
            // Ctrl+B — Bill (sign, save & bill)
            if (e.ctrlKey && !e.shiftKey && !e.altKey && e.key === 'b') {
                e.preventDefault();
                if (noteSwitchSavePending) {
                    alert(noteSavingMessage);
                    return;
                }
                document.forms['caseManagementEntryForm'].sign.value = 'on';
                document.forms['caseManagementEntryForm'].toBill.value = 'true';
                savePage('saveAndExit', '');
            }
        });
    });





    function scrollDownInnerBar() {
        scrollToNote();
    }

    function popperup(vheight, vwidth, varpage, pageName) { //open a new popup window
        var page = varpage;
        windowprops = "height=" + vheight + ",width=" + vwidth + ",status=yes,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=100,left=100";
        var popup = window.open(varpage, pageName, windowprops);
        popup.pastewin = opener;
        popup.focus();
    }

    var fullChart = "false";
    function viewFullChart(displayFullChart) {
        if (deferNoteSaveUntilIssues(function () { viewFullChart(displayFullChart); })) return false;
        var editor = $(caseNote);
        if (editor && (origCaseNote !== editor.value || noteIssuesChanged
                || ($("observationDate") && origObservationDate !== $("observationDate").value))) {
            if (!confirm(unsavedNoteWarning)) return false;
            var noteId = editor.parentNode.id.substr(1);
            ajaxSaveNote('sig' + noteId, noteId, editor.value, function (succeeded) {
                if (succeeded) loadFullChart(displayFullChart);
            }, true);
            return false;
        }
        return loadFullChart(displayFullChart);
    }

    function loadFullChart(displayFullChart) {

        var url = chartActionUrl("/CaseManagementEntry");
        var params = assembleMainChartParams(displayFullChart);
        var editorForm = document.forms["caseManagementEntryForm"];
        if ($(caseNote) && editorForm && editorForm.noteId) {
            params += "&previousNoteId=" + encodeURIComponent(editorForm.noteId.value);
        }

        // Keep the live editor until the request succeeds. Freeze its controls
        // after serialization so edits cannot race the replacement response.
        var restoreControls = beginNoteSwitchSave();
        var chartLoaded = false;
        try {
            CarlosAjax.request(
                url,
                {
                    method: 'post',
                    postBody: params,
                    evalScripts: true,
                    onSuccess: function (request) {
                        if (!chartPanelComplete(request)) return;
                        var responseChart = new DOMParser().parseFromString(request.responseText, 'text/html').getElementById('encMainDiv');
                        if (!responseChart || responseChart.getAttribute('data-chart-patient') !== String(demographicNo)) {
                            showChartLoadError("notCPP", request.status);
                            return;
                        }
                        fullChart = displayFullChart ? "true" : "false";
                        destroyNoteIssueAutocomplete();
                        $("notCPP").update(request.responseText);
                        if (typeof initializeChartNotes === "function") initializeChartNotes($("notCPP"));
                        chartLoaded = true;
                        var qc = $("quickChart");
                        if (displayFullChart) {
                            if (qc) {
                                qc.textContent = quickChartMsg;
                            }
                            scrollDownInnerBar();
                        } else {
                            if (qc) {
                                qc.textContent = fullChartMsg;
                            }
                            scrollDownInnerBar();
                        }
                    },
                    onFailure: function (request) {
                        showChartLoadError("notCPP", request.status);
                    },
                    onComplete: function () {
                        restoreControls();
                        if (!chartLoaded && $(caseNote)) {
                            clearAutoSaveTimer();
                            setTimer();
                        }
                    }
                }
            );
        } catch (error) {
            restoreControls();
            showChartLoadError("notCPP", 0);
            if ($(caseNote)) {
                clearAutoSaveTimer();
                setTimer();
            }
        }
        return false;
    }
    /*
 *Draw the cpp views
 */
    var socHistoryLabel;
    var medHistoryLabel;
    var onGoingLabel;
    var remindersLabel;
    var oMedsLabel;
    var famHistoryLabel;
    var riskFactorsLabel;

    /*
	Loads issue notes: Social History, Medical History, Ongoing Concerns, Reminders
*/
    function loadCppPanelsBatch(panels, limit) {
        if (!panels || !panels.length) {
            return;
        }
        var apptParam = typeof appointmentNo === "undefined" || appointmentNo == null ? "0" : appointmentNo;
        if (panels.length === 1) {
            // listNotes reads appointment_no from the URL and retains it for single-panel reloads.
            loadDiv(panels[0].id, panels[0].url + "&appointment_no=" + encodeURIComponent(apptParam), limit);
            return;
        }
        var parts = [
            "demographicNo=" + encodeURIComponent(demographicNo),
            "providerNo=" + encodeURIComponent(providerNo),
            "appointmentNo=" + encodeURIComponent(apptParam),
            "appointment_no=" + encodeURIComponent(apptParam)
        ];
        if (chartContext) {
            parts.push("chartContext=" + encodeURIComponent(chartContext));
        }
        for (var i = 0; i < panels.length; i++) {
            parts.push("panelId=" + encodeURIComponent(panels[i].id));
            parts.push("panelIssueCode=" + encodeURIComponent(panels[i].issueCode));
            parts.push("panelTitle=" + encodeURIComponent(panels[i].title || ""));
            parts.push("panelHc=" + encodeURIComponent(panels[i].hc || "996633"));
        }
        var batchUrl = chartActionUrl("/CaseManagementView?method=listNotesBatch");
        function failAll(status) {
            for (var idx = 0; idx < panels.length; idx++) {
                showChartLoadError(panels[idx].id, status);
            }
        }
        try {
            CarlosAjax.request(batchUrl, {
                method: 'post',
                postBody: parts.join("&"),
                onSuccess: function (request) {
                    var payload;
                    try {
                        payload = JSON.parse(request.responseText);
                    } catch (parseErr) {
                        failAll(request.status);
                        return;
                    }
                    if (!payload || !Array.isArray(payload.panels)) {
                        failAll(request.status);
                        return;
                    }
                    var byId = {};
                    for (var idx = 0; idx < payload.panels.length; idx++) {
                        var item = payload.panels[idx];
                        if (item && typeof item.id === "string") {
                            byId[item.id] = item;
                        }
                    }
                    for (var j = 0; j < panels.length; j++) {
                        var panel = panels[j];
                        var entry = byId[panel.id];
                        if (entry && entry.status === 200 && typeof entry.html === "string") {
                            var container = $(panel.id);
                            if (container) {
                                try {
                                    container.update(entry.html);
                                    if (typeof notifyDivLoaded === "function") notifyDivLoaded(container.id);
                                } catch (renderError) {
                                    // Each quadrant used to have its own callback. Keep failures local.
                                    showChartLoadError(panel.id, 500);
                                }
                            }
                        } else {
                            showChartLoadError(panel.id, entry && entry.status ? entry.status : 500);
                        }
                    }
                },
                onFailure: function (request) {
                    failAll(request.status);
                }
            });
        } catch (error) {
            failAll(0);
            throw error;
        }
    }

    function showIssueNotes() {
        issueNoteUrls = {
            divR1I1: chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=SocHistory&title=" + socHistoryLabel + "&cmd=divR1I1",
            divR1I2: chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=MedHistory&title=" + medHistoryLabel + "&cmd=divR1I2",
            divR2I1: chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=Concerns&title=" + onGoingLabel + "&cmd=divR2I1",
            divR2I2: chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=Reminders&title=" + remindersLabel + "&cmd=divR2I2"
        };
        var limit = 5;
        loadCppPanelsBatch([
            {id: "divR1I1", issueCode: "SocHistory", title: socHistoryLabel, hc: "996633", url: issueNoteUrls.divR1I1},
            {id: "divR1I2", issueCode: "MedHistory", title: medHistoryLabel, hc: "996633", url: issueNoteUrls.divR1I2},
            {id: "divR2I1", issueCode: "Concerns", title: onGoingLabel, hc: "996633", url: issueNoteUrls.divR2I1},
            {id: "divR2I2", issueCode: "Reminders", title: remindersLabel, hc: "996633", url: issueNoteUrls.divR2I2}
        ], limit);
    }

    /*
	Loads issue notes at custom position: Social History, Medical History, Ongoing Concerns, Reminders
*/
    function showCustomIssueNotes(socialHistoryPositon, medicalHistoryPosition, ongoingConcernsPosition, remindersPosition) {
        issueNoteUrls = {};
        var panels = [];

        // If any position variable is empty, it means that the corresponding issue is hidden
        if (socialHistoryPositon) {
            issueNoteUrls[socialHistoryPositon] = chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=SocHistory&title=" + socHistoryLabel + "&cmd=div" + socialHistoryPositon;
            panels.push({id: "div" + socialHistoryPositon, issueCode: "SocHistory", title: socHistoryLabel, hc: "996633", url: issueNoteUrls[socialHistoryPositon]});
        }
        if (medicalHistoryPosition) {
            issueNoteUrls[medicalHistoryPosition] = chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=MedHistory&title=" + medHistoryLabel + "&cmd=div" + medicalHistoryPosition;
            panels.push({id: "div" + medicalHistoryPosition, issueCode: "MedHistory", title: medHistoryLabel, hc: "996633", url: issueNoteUrls[medicalHistoryPosition]});
        }
        if (ongoingConcernsPosition) {
            issueNoteUrls[ongoingConcernsPosition] = chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=Concerns&title=" + onGoingLabel + "&cmd=div" + ongoingConcernsPosition;
            panels.push({id: "div" + ongoingConcernsPosition, issueCode: "Concerns", title: onGoingLabel, hc: "996633", url: issueNoteUrls[ongoingConcernsPosition]});
        }
        if (remindersPosition) {
            issueNoteUrls[remindersPosition] = chartActionUrl("/CaseManagementView?hc=996633&method=listNotes&providerNo=") + providerNo + "&demographicNo=" + demographicNo + "&issue_code=Reminders&title=" + remindersLabel + "&cmd=div" + remindersPosition;
            panels.push({id: "div" + remindersPosition, issueCode: "Reminders", title: remindersLabel, hc: "996633", url: issueNoteUrls[remindersPosition]});
        }

        var limit = 5;
        loadCppPanelsBatch(panels, limit);
    }

    // --- Notes pagination state ---
    var notesOffset = 0;              // current offset into the full notes list
    var notesIncrement = 20;          // batch size for each pagination fetch
    var notesRetrieveOk = false;      // the scroll poll can fetch or retry a page
    var notesScrollCheckInterval = null;
    // Chart search observes outstanding requests. Only the current pane's request can
    // install a batch, defer Load All, or hold off Retry and the scroll poll.
    var notesLoadsInFlight = 0;
    var notesActiveLoad = null;
    // A valid ChartNotesAjax.jsp marker reports the count, including 0 at the end of
    // the chart. A missing marker leaves -1 (load failed, issue #3609).
    var notesLastBatchSize = -1;
    const MAXNOTES = 1000000;         // upper bound to stop pagination
    /*
     * Consecutive fetches that rendered nothing, reset by any fetch that did. The poll retries
     * a failed batch each time the reader is back at the top, which on a persistent error is
     * one request a second — the loop #3589 fixed. After this many in a row the poll stops and
     * the indicator's Retry link is the only way to ask again.
     */
    var notesFailedLoads = 0;
    const NOTES_MAX_FAILED_LOADS = 3;
    // True while the batch that failed was a Load All, so the Retry link asks for the
    // whole chart again rather than for one page of it.
    var notesFailedLoadAll = false;
    // The first page of notes brings an editor of its own. A new note is therefore not opened while that page
    // loads (newNote waits for it), and the page is not loaded behind an open note: Save would join both texts.
    var notesFirstPageLoading = false;
    var newNoteAwaitsNotes = false;
    // Load All Notes, pressed before the first page is there. Kept until it is, also when that takes a Retry.
    var loadAllAwaitsNotes = false;
    // The filter in use for the notes on this page, as request parameters.
    var notesFilterParams = "";

    /**
     * Stops the 1s poll that loads older notes when the user is at the top of the chart.
     * Called once the server reports the chart is fully loaded, or after
     * NOTES_MAX_FAILED_LOADS fetches in a row rendered nothing; idempotent.
     */
    function stopNotesScrollCheck() {
        if (notesScrollCheckInterval !== null) {
            clearInterval(notesScrollCheckInterval);
            notesScrollCheckInterval = null;
        }
    }

    /**
     * Arms the 1s poll that pages older notes in while the reader is at the top of the chart.
     *
     * Filter and save reloads re-render ChartNotes.jsp into #notCPP and call this again in the
     * same window; the stop first means the earlier handle is never overwritten and left
     * polling, unstoppable, for the life of the chart. The Retry link also comes through here
     * after the failure cap cleared the poll.
     */
    function startNotesScrollCheck() {
        stopNotesScrollCheck();
        notesScrollCheckInterval = setInterval(notesIncrementAndLoadMore, 1000);
    }

    /**
     * Loads the newest page of a freshly rendered notes fragment and arms the poll. Every
     * render of ChartNotes.jsp comes through here: the chart opening, the Full/Quick chart
     * toggle, a filter apply or reset, and a note save.
     *
     * The pagination state lives in this script, not in the fragment, so a re-render must
     * start it over. Left where paging had reached, notesOffset made the next scroll to the
     * top ask for the batch after that point, and the batches in between (already shown
     * once, then replaced by the reload) were never shown again.
     */
    function notesLoadFirstPage() {
        notesOffset = 0;
        notesFailedLoads = 0;
        notesFailedLoadAll = false;
        notesRetrieveOk = false;
        notesShowLoadFailure(false);
        notesTakeAppliedFilter();
        notesLoader(0, notesIncrement, demographicNo);
        startNotesScrollCheck();
    }

    /**
     * Takes what the freshly rendered filter panel holds as the filter in use: every page of
     * these notes is asked for with it, and the line above the notes names it. A box ticked
     * later counts only once the filter is applied, which renders the panel again.
     */
    function notesTakeAppliedFilter() {
        notesFilterParams = jQuery("input[name='filter_providers'],input[name='filter_roles'],input[name='issues'],input[name='note_sort']").serialize();
        var summary = $("filteredresults");
        if (!summary) {
            return;
        }
        var hidesNotes = false;
        var controls = Array.from(document.querySelectorAll("#filter input:checked"));
        summary.querySelectorAll("[data-filter]").forEach(function (line) {
            var name = line.dataset.filter;
            var chosen = controls.filter(function (control) { return control.name === name; });
            var none = chosen.filter(function (control) { return name === "issues" && control.value === "n"; });
            // As DefaultNoteService reads them: All is no filter, and None outweighs other issues.
            if (chosen.some(function (control) { return control.value === "a"; })) chosen = [];
            else if (none.length > 0) chosen = none;
            line.querySelector("[data-filter-values]").textContent = chosen.map(function (control) {
                return control.closest("label").textContent.replace(/\s+/g, " ").trim();
            }).join("; ");
            line.hidden = chosen.length === 0;
            if (chosen.length > 0 && name !== "note_sort") hidesNotes = true;
        });
        summary.querySelector("[data-filter-notice]").hidden = !hidesNotes;
        summary.hidden = summary.querySelector("[data-filter]:not([hidden])") === null;
    }

    /**
     * Shows or hides the "notes could not be loaded" indicator next to the loading throbber.
     * Null-safe: the span lives in ChartNotes.jsp and a chart layout without it just has no
     * indicator, the fetch bookkeeping is unaffected.
     *
     * @param {boolean} failed - true after a fetch rendered nothing, false once one did
     */
    function notesShowLoadFailure(failed) {
        var indicator = $("notesLoadFailed");
        if (!indicator) {
            return;
        }
        if (failed) {
            indicator.show();
        } else {
            indicator.hide();
        }
    }

    /**
     * Whether the next page to load is the first one while a note is already open: a new note, started after the
     * first page failed. The chart is then loaded anew (viewFullChart), which saves or closes that note first.
     */
    function notesFirstPageMeetsOpenNote() {
        return notesOffset + notesIncrement === 0 && $(caseNote) != null;
    }

    /**
     * Opens the new note that was asked for while the first page was loading, now that the page is there or has
     * failed. When the chart opened a new note itself, that is the one.
     */
    function notesOpenAwaitedNewNote() {
        if (!newNoteAwaitsNotes) return;
        newNoteAwaitsNotes = false;
        var form = document.forms["caseManagementEntryForm"];
        // Inert: the chart is closing, because its note is open in another window.
        if (form.inert || ($(caseNote) != null && form.noteId.value === "0")) return;
        newNote(null);
    }

    /**
     * The indicator's Retry link: asks for the batch that failed again, right now, without
     * waiting for a scroll, and re-arms the poll the failure cap may have cleared.
     *
     * A click while a fetch is still pending is ignored rather than stacked behind it; the
     * pending fetch's own completion decides what happens next. The offset was rolled back by
     * the failure, so the same arithmetic the poll uses lands on the batch that never rendered
     * (the first page, after a failed initial load).
     */
    function notesRetryLoad() {
        if (notesActiveLoad) {
            return;
        }
        if (notesFirstPageMeetsOpenNote()) {
            viewFullChart(fullChart === "true");
            return;
        }
        notesFailedLoads = 0;
        notesShowLoadFailure(false);
        startNotesScrollCheck();
        if (notesFailedLoadAll) {
            // A failed Load All is retried as a Load All: everything that is left, and the
            // offset parked past MAXNOTES afterwards so the poll cannot re-request it.
            notesLoadAll();
            return;
        }
        notesOffset += notesIncrement;
        notesRetrieveOk = false;
        notesLoader(notesOffset, notesIncrement, demographicNo);
    }

    /**
     * Records where the topmost note sits in the notes pane, so a batch of older notes
     * inserted above it can be followed by a scroll that keeps the reader on that note.
     *
     * Must run immediately before the insert,
     * not when the request is sent: the reader may scroll while the fetch is in flight,
     * and restoring a position measured back then would yank the pane away from them.
     *
     * The anchor is the first note that is rendered and reaches into the visible pane, not
     * simply the first child: ChartNotesAjax.jsp emits notes hidden by the
     * encounter.hide_* properties and hidden issues as display:none, and a note with no
     * layout box never moves, so anchoring to one would leave the pane jumping as before.
     *
     * @param {HTMLElement} notesContainer - The #encMainDiv the batch is about to go into
     * @return {?{element: HTMLElement, top: number}} the anchor note and its distance from
     *     the top of the visible pane, or null when there is nothing to anchor to (no note
     *     is rendered, or a filter/save reload replaced the container this load targets)
     */
    function notesCaptureScrollAnchor(notesContainer) {
        var wrapper = $("encMainDivWrapper");
        if (!wrapper || !notesContainer || !wrapper.contains(notesContainer)) {
            return null;
        }
        var paneTop = wrapper.getBoundingClientRect().top;
        var anchor = null;
        for (var child = notesContainer.firstElementChild; child; child = child.nextElementSibling) {
            if (child.getClientRects().length === 0) {
                continue; // display:none — no box to follow
            }
            anchor = child;
            if (child.getBoundingClientRect().bottom > paneTop) {
                break; // first rendered note still (at least partly) in view
            }
        }
        if (!anchor) {
            return null;
        }
        return {
            element: anchor,
            top: anchor.getBoundingClientRect().top - paneTop
        };
    }

    /**
     * Scrolls the notes pane so the anchor note is back where the reader last saw it,
     * after older notes were inserted above it.
     *
     * The adjustment is the anchor's movement, measured against the pane itself, rather
     * than the scrollHeight delta: a browser that already applied its own scroll anchoring
     * (possible when the pane was not at scrollTop 0) reports no movement, and the
     * restore then does nothing instead of scrolling twice.
     *
     * @param {?{element: HTMLElement, top: number}} scrollAnchor - from notesCaptureScrollAnchor
     */
    function notesRestoreScrollAnchor(scrollAnchor) {
        var wrapper = $("encMainDivWrapper");
        if (!scrollAnchor || !wrapper || !wrapper.contains(scrollAnchor.element)) {
            return;
        }
        var top = scrollAnchor.element.getBoundingClientRect().top - wrapper.getBoundingClientRect().top;
        wrapper.scrollTop += top - scrollAnchor.top;
    }

    /**
     * Triggered when the user scrolls to the top of the notes wrapper.
     * Loads the next batch of older notes (inserted at top of the list).
     */
    function notesIncrementAndLoadMore() {
        if (notesActiveLoad || !notesRetrieveOk || notesFirstPageMeetsOpenNote()) {
            return;
        }
        var wrapper = $("encMainDivWrapper");
        if (!wrapper || wrapper.scrollTop !== 0 || wrapper.scrollHeight <= wrapper.getHeight()) {
            return;
        }
        // The poll can beat a manual Retry while the reader is still at the top.
        if (notesFailedLoadAll) {
            notesLoadAll();
            return;
        }
        notesOffset += notesIncrement;
        notesRetrieveOk = false;
        if (notesOffset < MAXNOTES) {
            notesLoader(notesOffset, notesIncrement, demographicNo);
        } else {
            stopNotesScrollCheck();
        }
    }

    function notesLoadAll() {
        if (notesActiveLoad) {
            // Keep first-page intent across a retry or editor reload. Later pages
            // own their queued click, so replacing the pane cancels it (#7697).
            if (notesFirstPageLoading) loadAllAwaitsNotes = true;
            else notesActiveLoad.loadAllAfter = true;
            return;
        }
        loadAllAwaitsNotes = notesFirstPageMeetsOpenNote();
        if (loadAllAwaitsNotes) {
            viewFullChart(fullChart === "true");
            return;
        }
        if (notesOffset + notesIncrement >= MAXNOTES) return;
        notesOffset += notesIncrement;
        notesRetrieveOk = false;
        notesLoader(notesOffset, MAXNOTES, demographicNo);
    }

    /**
     * Fetches a batch of clinical notes via AJAX and inserts them at the top of #encMainDiv.
     *
     * On initial load (offset === 0), scrolls to the bottom to show the most recent notes.
     * Pagination loads (offset > 0) keep the reader's place: the batch lands above the
     * note that was on top, and the pane is scrolled by however far that note moved, so it
     * stays exactly where it was on screen. Browser scroll anchoring cannot do this — the
     * poll only pages when scrollTop is 0, and at 0 there is no anchor to preserve.
     *
     * Callers are never turned away: a filter or save reload replaces #encMainDiv and issues
     * a new initial load while an earlier one may still be pending, and the newest load must
     * run or the surviving container is left empty.
     *
     * @param {number} offset - Zero-based offset into the patient's note list (0 = newest batch)
     * @param {number} numToReturn - Maximum number of notes to fetch in this batch
     * @param {number} demoNo - Demographic (patient) number to load notes for
     */
    function notesLoader(offset, numToReturn, demoNo) {
        var load = {loadAllAfter: false};
        notesActiveLoad = load;
        notesLoadsInFlight++;
        notesFirstPageLoading = offset === 0;
        notesLastBatchSize = -1;
        $("notesLoading").show();
        var params = "method=viewNotesOpt&offset=" + offset + "&numToReturn=" + numToReturn + "&demographicNo=" + demoNo;
        var opening = globalThis.document?.body?.dataset;
        if (offset === 0 && opening?.timelineOpening) {
            params += "&formOpening=" + encodeURIComponent(opening.timelineOpening);
            delete opening.timelineOpening;
        }
        if (notesFilterParams.length > 0) {
            params = params + "&" + notesFilterParams;
        }
        var notesContainer = $("encMainDiv");
        // The updater writes before onComplete. Stage each successful response in
        // its own inert template so even a late or incomplete 200 cannot touch the
        // live chart or borrow a previous batch's marker.
        var response = document.createElement("template");
        CarlosAjax.updater({success: response},
            chartActionUrl("/CaseManagementView"),
            {
                method: 'post',
                postBody: params,
                evalScripts: false,
                onComplete: function (request) {
                    notesLoadsInFlight--;
                    if (load !== notesActiveLoad) return;
                    notesActiveLoad = null;
                    notesFirstPageLoading = false;
                    if (!notesContainer || notesContainer !== $("encMainDiv")) return;
                    $("notesLoading").hide();

                    var markers = response.content.querySelectorAll("[data-note-batch]");
                    var batch = markers[0];
                    var size = batch && Number(batch.dataset.size);
                    if (!request?.responseText?.trimEnd().endsWith("<!--carlos-note-batch-end-->")
                            || markers.length !== 1 || batch.dataset.offset !== String(offset) || !/^\d+$/.test(batch.dataset.size)
                            || !Number.isSafeInteger(size)) {
                        // Roll back to the last confirmed page. Retry can then fetch
                        // everything from the gap, even if Load All was still queued.
                        notesFailedLoads++;
                        notesFailedLoadAll = numToReturn >= MAXNOTES || load.loadAllAfter;
                        notesOffset = offset - notesIncrement;
                        notesRetrieveOk = notesFailedLoads < NOTES_MAX_FAILED_LOADS;
                        if (!notesRetrieveOk) {
                            stopNotesScrollCheck();
                        }
                        notesShowLoadFailure(true);
                        notesOpenAwaitedNewNote();
                        return;
                    }
                    var scrollAnchor = offset > 0 ? notesCaptureScrollAnchor(notesContainer) : null;
                    batch.remove();
                    notesContainer.prepend(response.content);
                    notesLastBatchSize = size;
                    initializeNoteBatch(batch);
                    notesFailedLoads = 0;
                    notesFailedLoadAll = false;
                    notesShowLoadFailure(false);
                    // Only park the offset once the full response has been confirmed.
                    if (numToReturn >= MAXNOTES) notesOffset = offset + MAXNOTES;
                    notesRetrieveOk = size > 0 && notesOffset < MAXNOTES;
                    if (!notesRetrieveOk) {
                        stopNotesScrollCheck();
                    }
                    // The initial load scrolls to the newest notes at the bottom; a
                    // pagination load puts the reader back on the note they were reading.
                    if (offset === 0) {
                        var wrapper = $("encMainDivWrapper");
                        if (wrapper) {
                            wrapper.scrollTop = wrapper.scrollHeight;
                        }
                    } else {
                        notesRestoreScrollAnchor(scrollAnchor);
                    }
                    if (loadAllAwaitsNotes || load.loadAllAfter) {
                        loadAllAwaitsNotes = false;
                        if (notesRetrieveOk) notesLoadAll();
                    }
                    notesOpenAwaitedNewNote();
                }
            });
    }

    // Track the actual module requests, independently of chart-note polling.
    // Empty successful fragments are legitimate (provider preferences/permissions).
    function updateNavbarLoadState(state) {
        if (window.carlosNavbarLoadState !== state) return;
        var pending = {leftNavBar: 0, rightNavBar: 0};
        state.failed = [];
        Object.keys(state.modules).forEach(function (name) {
            var module = state.modules[name];
            if (module.status === "loading") pending[module.column]++;
            if (module.status === "error") state.failed.push(name);
        });
        state.pending = pending.leftNavBar + pending.rightNavBar;
        ["leftNavBar", "rightNavBar"].forEach(function (column) {
            var busy = !state.scheduled || pending[column] > 0;
            var element = document.getElementById(column);
            if (element) element.setAttribute("aria-busy", String(busy));
            if (!busy) {
                var loader = document.getElementById(column === "leftNavBar" ? "leftColLoader" : "rightColLoader");
                if (loader) Element.remove(loader);
            }
        });
    }

    function requestNavbarColumn(url, div, params, column) {
        var state = window.carlosNavbarLoadState;
        if (!state) return;
        // Every window owns its patient and appointment, including popup-triggered reloads.
        // A login-wide session bean cannot identify which chart issued this request.
        params = (params ? params + "&" : "") + "demographicNo=" + encodeURIComponent(demographicNo)
            + "&appointmentNo=" + encodeURIComponent(typeof appointmentNo === "undefined" || appointmentNo == null ? "0" : appointmentNo)
            + (chartContext ? "&chartContext=" + encodeURIComponent(chartContext) : "");
        var opening = globalThis.document?.body?.dataset;
        if (div === "forms" && opening?.sidebarOpening) {
            params += "&formOpening=" + encodeURIComponent(opening.sidebarOpening);
            delete opening.sidebarOpening;
        }
        var previous = state.modules[div];
        var module = {column: column || (previous && previous.column), status: "loading"};
        if (module.column !== "leftNavBar" && module.column !== "rightNavBar") {
            var element = document.getElementById(div);
            module.column = element && element.closest("#rightNavBar") ? "rightNavBar" : "leftNavBar";
        }
        state.modules[div] = module;
        updateNavbarLoadState(state);
        function current() {
            return window.carlosNavbarLoadState === state && state.modules[div] === module;
        }
        function failed(request) {
            if (!current()) return;
            module.status = "error";
            var element = document.getElementById(div);
            if (element) element.textContent = div + " Error: " + request.status;
            updateNavbarLoadState(state);
        }
        // Every encounter/display* navbar action renders a read-only fragment, even though it uses POST.
        var displayPrefix = ctx + "/encounter/";
        var path = typeof url === "string" ? url.split(/[?#]/)[0] : "";
        var canRetry = path.indexOf(displayPrefix) === 0
            && /^display(?:FamilyDoctor|ReferringDoctor|Prevention|Tickler|Messages|Documents|Labs|HRM|Measurements|Consultation|Econsultation|Forms|EForms|Disease|Allergy|Rx|Issues|ResolvedIssues|DecisionSupportAlerts|Episodes|Programs|Pregnancies|Contacts)$/
                .test(path.slice(displayPrefix.length));
        var retryTimeoutMs = 15000;

        function send(retry) {
            try {
                var xhr = CarlosAjax.request(url, {
                    method: 'post', postBody: params, evalScripts: true,
                    onSuccess: function (request) {
                        if (!current()) return;
                        try {
                            // Preferences may have intentionally removed the module.
                            var element = $(div);
                            if (element) element.update(request.responseText);
                            module.status = "loaded";
                            module.recovered = retry;
                            updateNavbarLoadState(state);
                        } catch (error) {
                            failed(request);
                            throw error;
                        }
                    },
                    onComplete: function (request) {
                        if (!current() || module.status !== "loading") return;
                        if (request.networkError && canRetry && !retry) {
                            // Let the browser retire the failed connection before trying again.
                            setTimeout(function () {
                                if (current() && module.status === "loading") send(true);
                            }, 0);
                        } else {
                            failed(request);
                        }
                    }
                });
                if (xhr) {
                    // Bound the replacement attempt so a stalled retry surfaces an error instead of
                    // leaving module.status === "loading" and its column busy indefinitely.
                    if (retry) xhr.timeout = retryTimeoutMs;
                    if (typeof xhr.addEventListener === "function") {
                        xhr.addEventListener("abort", function () {
                            if (module.status === "loading") failed({status: 0});
                        });
                        xhr.addEventListener("timeout", function () {
                            if (module.status === "loading") failed({status: 0});
                        });
                    }
                }
                return xhr;
            } catch (error) {
                failed({status: 0});
                // Continue scheduling the remaining modules after a synchronous send failure.
                console.error("Navbar request failed:", error);
            }
        }

        return send(false);
    }

    function navBarLoader() {

        this.arrLeftDivs = new Array();
        this.arrRightDivs = new Array();
        this.rightTotal = 0;
        this.leftTotal = 0;
        this.leftDivs = 11;
        this.rightDivs = 3;
        this.leftReported = 0;
        this.rightReported = 0;

        //init ajax calls for all sections of the navbars and create a div for each ajax request
        this.load = function () {

            var previous = window.carlosNavbarLoadState;
            var state = {generation: previous ? previous.generation + 1 : 1,
                scheduled: false, modules: {}, pending: 0, failed: []};
            window.carlosNavbarLoadState = state;
            this.arrLeftDivs = [];
            this.arrRightDivs = [];
            updateNavbarLoadState(state);

            var leftNavBar = [
                ctx + "/encounter/displayPrevention?hC=" + Colour.prevention,
                ctx + "/encounter/displayTickler?hC=" + Colour.tickler,
                ctx + "/encounter/displayMessages?hC=" + Colour.messages,
                ctx + "/encounter/displayDocuments?hC=" + Colour.documents,
                ctx + "/encounter/displayLabs?hC=" + Colour.labs,
                ctx + "/encounter/displayHRM?hC=" + Colour.hrmDocuments,
                ctx + "/encounter/displayMeasurements?hC=" + Colour.measurements,
                ctx + "/encounter/displayConsultation?hC=" + Colour.consultation,
                // The Documents box leaves imported eConsult reports to this box; most charts get no answer.
                ctx + "/encounter/displayEconsultation?hC=" + Colour.consultation,
                ctx + "/encounter/displayForms?hC=" + Colour.forms,
                ctx + "/encounter/displayEForms?hC=" + Colour.eForms,
            ];
            var leftNavBarTitles = ["preventions", "tickler", "msgs", "docs", "labs", "HRM", "measurements", "consultation", "eConsult", "forms", "eforms"];
            // Family Doctor / Referring Doctor panels go first in the column, as OSCAR 19 placed its
            // fDoc/rDoc widgets; which of them this provider sees is decided server-side above.
            for (var panelIdx = echartDoctorPanels.length - 1; panelIdx >= 0; --panelIdx) {
                leftNavBar.unshift(ctx + echartDoctorPanels[panelIdx].path + "?hC=" + Colour.contacts);
                leftNavBarTitles.unshift(echartDoctorPanels[panelIdx].id);
            }
            var rightNavBar = [
                ctx + "/encounter/displayDisease?hC=" + Colour.disease,
                chartActionUrl("/CaseManagementView?hc=") + Colour.familyHistory + "&method=listNotes&providerNo=" + providerNo + "&demographicNo=" + demographicNo + "&issue_code=FamHistory&title=" + famHistoryLabel + "&cmd=FamHistory" + "&appointment_no=" + appointmentNo,
                ctx + "/encounter/displayAllergy?hC=" + Colour.allergy,
                ctx + "/encounter/displayRx?hC=" + Colour.rx + "&numToDisplay=12",
                chartActionUrl("/CaseManagementView?hc=") + Colour.omed + "&method=listNotes&providerNo=" + providerNo + "&demographicNo=" + demographicNo + "&issue_code=OMeds&title=" + oMedsLabel + "&cmd=OMeds" + "&appointment_no=" + appointmentNo,
                chartActionUrl("/CaseManagementView?hc=") + Colour.riskFactors + "&method=listNotes&providerNo=" + providerNo + "&demographicNo=" + demographicNo + "&issue_code=RiskFactors&title=" + riskFactorsLabel + "&cmd=RiskFactors" + "&appointment_no=" + appointmentNo,
                ctx + "/encounter/displayIssues?hC=" + Colour.unresolvedIssues,
                ctx + "/encounter/displayResolvedIssues?hC=" + Colour.resolvedIssues,
                ctx + "/encounter/displayDecisionSupportAlerts?hC=" + Colour.contacts + "&providerNo=" + providerNo + "&demographicNo=" + demographicNo,
                ctx + "/encounter/displayEpisodes?hC=" + Colour.episode,
                ctx + "/encounter/displayPrograms?hC=" + Colour.episode,
                ctx + "/encounter/displayPregnancies?hC=" + Colour.episode,
                ctx + "/encounter/displayContacts?hC=" + Colour.contacts
            ];

            var rightNavBarTitles = ["Dx", "FamHistory", "allergies", "Rx", "OMeds", "RiskFactors", "unresolvedIssues", "resolvedIssues", "Guidelines", "episode", "clinicalPrograms", "pregnancy", "contacts"];
            var hiddenPanels = {};
            if (typeof encounter !== "undefined" && encounter && encounter.enable === "on") {
                var panelDisplayPrefs = {
                    preventions: encounter.preventionsDisplay,
                    Dx: encounter.dxRegistryDisplay,
                    forms: encounter.formsDisplay,
                    eforms: encounter.eformsDisplay,
                    docs: encounter.documentsDisplay,
                    labs: encounter.labsDisplay,
                    measurements: encounter.measurementsDisplay,
                    consultation: encounter.consultationsDisplay,
                    HRM: encounter.hrmDisplay,
                    allergies: encounter.allergiesDisplay,
                    Rx: encounter.medicationsDisplay,
                    OMeds: encounter.otherMedsDisplay,
                    RiskFactors: encounter.riskFactorsDisplay,
                    FamHistory: encounter.familyHxDisplay,
                    unresolvedIssues: encounter.unresolvedIssuesDisplay,
                    resolvedIssues: encounter.resolvedIssuesDisplay,
                    episode: encounter.episodesDisplay
                };
                Object.keys(panelDisplayPrefs).forEach(function (panelId) {
                    if (!panelDisplayPrefs[panelId]) {
                        hiddenPanels[panelId] = true;
                    }
                });
            }

            try {
                if (typeof BroadcastChannel !== "undefined" && !window._carlosClinicalProgramsBc) {
                    var selfNav = this;
                    window._carlosClinicalProgramsBc = new BroadcastChannel("carlos-clinical-programs");
                    window._carlosClinicalProgramsBc.onmessage = function (ev) {
                        if (ev && ev.data && ev.data.type === "referral-updated"
                                && String(ev.data.demographicNo) === String(demographicNo)
                                && document.getElementById("clinicalPrograms")) {
                            selfNav.popColumn(ctx + "/encounter/displayPrograms?hC=" + Colour.episode, "clinicalPrograms", "clinicalPrograms", "rightNavBar", selfNav);
                        }
                    };
                }
            } catch (e) { /* BroadcastChannel optional */ }


            var navbar = "leftNavBar";
            for (var idx = 0; idx < leftNavBar.length; ++idx) {
                if (hiddenPanels[leftNavBarTitles[idx]]) continue;
                var div = document.getElementById(leftNavBarTitles[idx]) || document.createElement("div");
                div.className = "leftBox";
                // Note: develop had div.style.visiblity (typo) which never took effect.
                // The display() function that sets visibility:visible is commented out,
                // so these divs were always visible by accident. Keep them visible intentionally.
                div.id = leftNavBarTitles[idx];
                $(navbar).appendChild(div);
                this.arrLeftDivs.push(div);

                this.popColumn(leftNavBar[idx], leftNavBarTitles[idx], leftNavBarTitles[idx], navbar, this);

            }

            navbar = "rightNavBar";
            for (var idx = 0; idx < rightNavBar.length; ++idx) {
                if (hiddenPanels[rightNavBarTitles[idx]]) continue;
                var div = document.getElementById(rightNavBarTitles[idx]) || document.createElement("div");
                div.className = "leftBox";
                div.id = rightNavBarTitles[idx];
                $(navbar).appendChild(div);
                this.arrRightDivs.push(div);
                this.popColumn(rightNavBar[idx], rightNavBarTitles[idx], rightNavBarTitles[idx], navbar, this);
            }

            state.scheduled = true;
            updateNavbarLoadState(state);

        };

        //update each ajax div with info from request
        this.popColumn = function (url, div, params, navBar, navBarObj) {
            // Use numToDisplay from URL if specified, otherwise default to 6
            var displayCount = "6";
            var match = url.match(/numToDisplay=(\d+)/);
            if (match) displayCount = match[1];
            params = "reloadURL=" + url + "&numToDisplay=" + displayCount + "&cmd=" + params;

            return requestNavbarColumn(url, div, params, navBar);
        };

        //format display and show divs in navbars
        this.display = function (navBar, div) {

            //add number of items plus header to total
            var reported = 0;
            var numDivs = 0;
            var arrDivs;
            if (navBar == "leftNavBar") {
                this.leftTotal += parseInt($F(div + "num")) + 1;
                reported = ++this.leftReported;
                numDivs = this.leftDivs;
                arrDivs = this.arrLeftDivs;
            } else if (navBar == "rightNavBar") {
                this.rightTotal += parseInt($F(div + "num")) + 1;
                reported = ++this.rightReported;
                numDivs = this.rightDivs;
                arrDivs = this.arrRightDivs;
            }

            if (arrDivs && reported == numDivs) {
                // The provider's saved window size can take effect while modules load.
                var total = navBar == "leftNavBar" ? this.leftTotal : this.rightTotal;
                var overflow = total - Math.floor($(navBar).getHeight() / 14);
                if (overflow > 0) this.adjust(arrDivs, total, overflow);
            }
        };

        this.adjust = function (divs, total, overflow) {
            //spread reduction across all divs weighted according to number of lines each div has
            var num2reduce;
            var numLines;
            var threshold;

            for (var idx = 0; idx < divs.length; ++idx) {
                numLines = parseInt($F(divs[idx].id + "num"));
                num2reduce = Math.ceil(overflow * (numLines / total));
                if (num2reduce == numLines && num2reduce > 0)
                    --num2reduce;

                threshold = numLines - num2reduce;
                listDisplay(divs[idx].id, threshold);
                divs[idx].style.visibility = "visible";
            }
        };

    }

// display in place editor
    function showEdit(e, title, noteId, editors, date, revision, note, url, containerDiv, reloadUrl, noteIssues, noteExts, demoNo) {
        //Event.extend(e);
        //e.stop();

        var limit = containerDiv + "threshold";
        var editElem = "showEditNote";

        var coords = null;
        if (document.getElementById("measurements_div") == null) {
            coords = Position.page($("topContent"));
        } else {
            coords = Position.positionedOffset($("cppBoxes"));
        }

        var top = Math.max(coords[1], 0);
        var right = Math.round(coords[0] / 0.66);
        var height = $("showEditNote").getHeight();
        var gutterMargin = 150;

        if (right < gutterMargin)
            right = gutterMargin;


        $("noteEditTxt").value = note;

        var editorUl = "<ul style='list-style: none outside none; margin:0;'>";

        if (editors.length > 0) {
            var editorArray = editors.split(";");
            var idx;
            for (idx = 0; idx < editorArray.length; ++idx) {
                if (idx % 2 === 0)
                    editorUl += "<li>" + editorArray[idx];
                else
                    editorUl += "; " + editorArray[idx] + "</li>";
            }

            if (idx % 2 == 0)
                editorUl += "</li>";
        }
        editorUl += "</ul>";

        var noteIssueUl = "<ul id='issueIdList' style='list-style: none; margin:0;'>";

        if (noteIssues.length > 0) {
            var issueArray = noteIssues.split(";").map(function (value) { return decodeURIComponent(value); });
            var idx, rows;
            var cppDisplay = "";
            for (idx = 0, rows = 0; idx < issueArray.length; idx += 3, ++rows) {
                if (rows % 2 === 0) {
                    noteIssueUl += "<li><label><input type='checkbox' name='issue_id' checked value='" + escapeNoteText(issueArray[idx]) + "'>" + escapeNoteText(issueArray[idx + 2]) + "</label>";
                } else {
                    noteIssueUl += "&nbsp; <label><input type='checkbox' name='issue_id' checked value='" + escapeNoteText(issueArray[idx]) + "'>" + escapeNoteText(issueArray[idx + 2]) + "</label></li>";
                }
                if (cppDisplay == "") cppDisplay = getCPP(issueArray[idx + 1]);
            }

            if (rows % 2 !== 0) {
                noteIssueUl += "</li>";
            }
        }
        noteIssueUl += "</ul>";

        var noteInfo = "<div style='width: 50%;text-align: right;float: right;clear: both;'><i>Encounter Date:&nbsp;" + date + "&nbsp;rev<a href='#' data-note-action='history' data-note-id='" + noteId + "'>" + revision + "</a></i></div>" +
            "<div style='width: 50%;text-align:left;'><label>Editors: </label>" + editorUl + "</div><div style='width:100%'>" + noteIssueUl + "</div>";

        $("issueNoteInfo").update(noteInfo);
        $("frmIssueNotes").action = url;
        $("reloadUrl").value = reloadUrl;
        $("containerDiv").value = containerDiv;
        $("winTitle").update(title);

        $(editElem).style.right = right + "px";
        $(editElem).style.top = top + "px";
        $(editElem).style.display = "table";

        prepareExtraFields(cppDisplay, noteExts);

        //Set note position order
        var elementNum = containerDiv + "num";
        var numNotes = $F(elementNum);
        var positionElement = containerDiv + noteId;
        var position;
        if (noteId === "") {
            position = 0;
        } else {
            position = $F(positionElement);
        }

        var curElem;
        var numOptions = $("position").length;
        var max = numNotes > numOptions ? numNotes : numOptions;
        var optId;
        var option;
        var opttxt;

        for (curElem = 0; curElem < max; ++curElem) {

            optId = "popt" + curElem;
            if ($(optId) == null) {
                option = document.createElement("OPTION");
                option.id = optId;
                opttxt = curElem + 1;
                option.text = "" + opttxt;
                option.value = curElem;
                $("position").options.add(option, curElem);
            }

            if (position == curElem) {
                $(optId).selected = true;
            }
        }

        if (max == numNotes) {
            optId = "popt" + max;
            if ($(optId) == null) {
                option = document.createElement("OPTION");
                option.id = optId;
                opttxt = 1 * max + 1;
                option.text = "" + opttxt;
                option.value = max;
                $("position").options.add(option, max);
            }

        }

        for (curElem = max - 1; curElem > 0; --curElem) {

            optId = "popt" + curElem;
            if (curElem > numNotes) {
                Element.remove(optId);
            }
        }


        $("noteEditTxt").focus();

        return false;
    }

    var cppIssues = new Array(7);
    var cppNames = new Array(7);
    cppIssues[0] = "SocHistory";
    cppIssues[1] = "MedHistory";
    cppIssues[2] = "FamHistory";
    cppIssues[3] = "Concerns";
    cppIssues[4] = "RiskFactors";
    cppIssues[5] = "Reminders";
    cppIssues[6] = "OMeds";
    cppNames[0] = "Social History";
    cppNames[1] = "Medical History";
    cppNames[2] = "Family History";
    cppNames[3] = "Ongoing Concerns";
    cppNames[4] = "Risk Factors";
    cppNames[5] = "Reminders";
    cppNames[6] = "Other Meds";

    function getCPP(issueCode) {
        for (var i = 0; i < cppIssues.length; i++) {
            if (issueCode == cppIssues[i]) {
                return cppNames[i];
            }
        }
        return "";
    }

    var exFields = new Array(12);
    var exKeys = new Array(12);

    exFields[0] = "startdate";
    exFields[1] = "resolutiondate";
    exFields[2] = "proceduredate";
    exFields[3] = "ageatonset";
    exFields[4] = "treatment";
    exFields[5] = "problemstatus";
    exFields[6] = "exposuredetail";
    exFields[7] = "relationship";
    exFields[8] = "lifestage";
    exFields[9] = "hidecpp";
    exFields[10] = "problemdescription";
    exFields[11] = "procedure";

    exKeys[0] = "Start Date";
    exKeys[1] = "Resolution Date";
    exKeys[2] = "Procedure Date";
    exKeys[3] = "Age at Onset";
    exKeys[4] = "Treatment";
    exKeys[5] = "Problem Status";
    exKeys[6] = "Exposure Details";
    exKeys[7] = "Relationship";
    exKeys[8] = "Life Stage";
    exKeys[9] = "Hide Cpp";
    exKeys[10] = "Problem Description";
    exKeys[11] = "Procedure";

    function prepareExtraFields(cpp, exts) {
        //commented out..this causes a problem in Firefox

        console.log("prepare Extra Fields");
        var rowIDs = new Array(12);
        for (var i = 2; i < exFields.length; i++) {
            console.log(i);
            rowIDs[i] = "Item" + exFields[i];
            $(rowIDs[i]).hide();
        }

        if (cpp == cppNames[1]) $(rowIDs[2], rowIDs[4], rowIDs[5], rowIDs[8], rowIDs[9], rowIDs[11]).invoke("show");
        if (cpp == cppNames[2]) $(rowIDs[3], rowIDs[4], rowIDs[7], rowIDs[8], rowIDs[9]).invoke("show");
        if (cpp == cppNames[3]) $(rowIDs[5], rowIDs[8], rowIDs[9], rowIDs[10]).invoke("show");
        if (cpp == cppNames[4]) $(rowIDs[3], rowIDs[6], rowIDs[8], rowIDs[9]).invoke("show");

        for (var i = 0; i < exFields.length; i++) {
            $(exFields[i]).value = "";
        }

        var extsArr = exts.split(";");
        for (var i = 0; i < extsArr.length; i += 2) {
            for (var j = 0; j < exFields.length; j++) {
                if (extsArr[i] == exKeys[j]) {
                    // Decode each value only after splitting the transport delimiters.
                    $(exFields[j]).value = decodeURIComponent(extsArr[i + 1]);
                    continue;
                }
            }
        }

    }


function updateCPPNote() {
    if (noteSwitchSavePending) {
        alert(noteSavingMessage);
        return false;
    }
    var complete;
    try {
    sanitizeElementByPattern(document.forms["frmIssueNotes"].elements["noteEditTxt"], CONTROL_CHAR_PATTERN_2);
   var url = $("frmIssueNotes").action;
   var reloadUrl = $("reloadUrl").value;
   var div = $("containerDiv").value;

        if ($('channel')) $('channel').style.visibility = 'visible';
        $('showEditNote').style.display = 'none';

        var curItems = document.forms["frmIssueNotes"].querySelectorAll('input[name="issue_id"]');
        if (curItems != null && typeof curItems.length != "undefined") {
            size = curItems.length;

            for (var idx = 0; idx < size; ++idx) {
                if (!curItems[idx].checked) {
                    $("issueChange").value = true;
                    break;
                }
            }
        } else {
            $("issueChange").value = true;
        }

        var params = $("frmIssueNotes").serialize();
        var sigId = "sig" + caseNote.substr(13);
        // Own one barrier slot from the CPP POST through both issue refreshes.
        // An encounter save requested before this response must wait too.
        complete = beginIssueUpdate();
        CarlosAjax.request(
            url,
            {
                method: 'post',
                evalScripts: true,
                postBody: params,
                onSuccess: function (request) {
                    // A saved item is answered by the redirect to its refreshed CPP listing
                    // (issueNoteSave's listCPPNotes result), so that landing counts as saved too.
                    if (!saveAnsweredByAction(request, url)
                            && !saveAnsweredByAction(request, ctx + "/CaseManagementView")) {
                        // Not saved: reopen the editor with the typed text.
                        complete(false);
                        $('showEditNote').style.display = 'block';
                        if ($('channel')) $('channel').style.visibility = 'hidden';
                        alertSessionEndedNotSaved();
                        return;
                    }
                    try {
                        if (request.responseText.length > 0) {
                            $(div).update(request.responseText);
                        }
                        // A CPP save can create a patient issue even when every checkbox
                        // stays checked. Refresh the note fields and Unresolved Issues
                        // after every successful save, independently of issueChange.
                        ajaxUpdateIssues("edit", sigId, true, complete);
                        $("issueChange").value = false;

                        if (typeof notifyDivLoaded === 'function') notifyDivLoaded($(div).id);
                    } catch (e) {
                        complete(false);
                        alert(updateIssueError);
                        console.error("CPP refresh error:", e);
                    }
                },
                onFailure: function (request) {
                    complete(false);
                    $('showEditNote').style.display = 'block';
                    if ($('channel')) $('channel').style.visibility = 'hidden';
                    // The save names the date box it could not read; nothing was saved.
                    var dateField = request.status == 400 ? request.getResponseHeader?.("X-Carlos-Cpp-Date-Field") : null;
                    if (request.status == 401) alertSessionEndedNotSaved();
                    else if (dateField) {
                        alert(cppDateError);
                        $(dateField).focus();
                        $(dateField).select();
                    } else alert(cppSaveError + " " + request.status);
                }
            }
        );
    } catch (e) {
        if (complete) complete(false);
        $('showEditNote').style.display = 'block';
        if ($('channel')) $('channel').style.visibility = 'hidden';
        alert(cppSaveError);
        console.error("updateCPPNote error:", e);
    }
    return false;

    }

    function clickLoadDiv(e) {
        var data = $A(arguments);
        Event.stop(e);
        data.shift();
        loadDiv(data[0], data[1], 0);
    }

    function loadDiv(div, url, limit, complete) {
        var refreshed = false;
        var completed = false;
        var navKey = typeof div === 'string' ? div : (div && div.id);
        var navState = typeof window !== 'undefined' ? window.carlosNavbarLoadState : null;
        var navModule = null;
        // Share navbar module ownership with requestNavbarColumn so a newer loadDiv
        // refresh (such as onIssueUpdate) supersedes queued or in-flight navbar retries.
        if (navKey && navState && navState.modules && Object.prototype.hasOwnProperty.call(navState.modules, navKey)) {
            navModule = {column: navState.modules[navKey].column, status: 'loading'};
            navState.modules[navKey] = navModule;
            if (typeof updateNavbarLoadState === 'function') updateNavbarLoadState(navState);
        }
        function navCurrent() {
            return !navModule || (typeof window !== 'undefined'
                && window.carlosNavbarLoadState === navState
                && navState.modules[navKey] === navModule);
        }
        function settleNav(status) {
            if (!navModule || !navCurrent()) return;
            navModule.status = status;
            if (typeof updateNavbarLoadState === 'function') updateNavbarLoadState(navState);
        }
        function finish(ok) {
            if (completed) return;
            completed = true;
            if (complete) complete(ok);
        }

        var xhr;
        try {
            xhr = CarlosAjax.request(
                url,
                {
                    method: 'post',
                    // ChartNotes.jsp's standalone route loads this script without the chart layout's
                    // appointmentNo global; an undeclared name must mean "no appointment", not a ReferenceError.
                    postBody: 'demographicNo=' + encodeURIComponent(demographicNo)
                        + '&appointmentNo=' + encodeURIComponent(typeof appointmentNo === 'undefined' || appointmentNo == null ? '0' : appointmentNo)
                        + (chartContext ? '&chartContext=' + encodeURIComponent(chartContext) : ''),
                    evalScripts: true,
                    onSuccess: function (request) {
                        if (!navCurrent()) return;
                        try {
                            $(div).update(request.responseText);
                            if (typeof notifyDivLoaded === 'function') notifyDivLoaded($(div).id);
                            refreshed = true;
                            settleNav('loaded');
                        } catch (error) {
                            settleNav('error');
                            throw error;
                        }
                    },
                    onFailure: function (request) {
                        if (!navCurrent()) return;
                        showChartLoadError(div, request.status);
                        settleNav('error');
                    },
                    onComplete: function (request) {
                        if (navModule && navCurrent() && navModule.status === 'loading') {
                            settleNav('error');
                        }
                        finish(!navCurrent() || (refreshed && request.status >= 200 && request.status < 300));
                    }
                }
            );
        } catch (error) {
            settleNav('error');
            finish(false);
            throw error;
        }
        if ((navModule || complete) && xhr && typeof xhr.addEventListener === 'function') {
            xhr.addEventListener('abort', function () {
                if (navModule && navModule.status === 'loading') settleNav('error');
                finish(!navCurrent());
            });
            xhr.addEventListener('timeout', function () {
                if (navModule && navModule.status === 'loading') settleNav('error');
                finish(!navCurrent());
            });
        }
        return false;

    }

    function showChartLoadError(id, status) {
        var panel = $(id);
        if (!panel) return;
        var error = panel.querySelector('[data-carlos-load-error]');
        if (!error) {
            error = document.createElement('p');
            error.setAttribute('data-carlos-load-error', '');
            error.setAttribute('role', 'alert');
            panel.appendChild(error);
        }
        // Keep the existing editor and its recoverable text in the DOM.
        error.textContent = chartLoadError + " " + status;
    }

    /*
 *Manage issues attached to notes
 */
    var expandedIssues = new Array();
    function displayIssue(id) {
        //if issue has been changed/deleted remove it from array and return

        if ($(id) == null) {
            removeIssue(id);
            return false;
        }
        var idx;
        var parent = $(id).parentNode;
        $(id).toggle();
        if ($(id).style.display != "none") {
            parent.style.backgroundColor = "#dde3eb";
            parent.style.border = "1px solid #464f5a";

            if ((idx = expandedIssues.indexOf(id)) == -1)
                expandedIssues.push(id);
        } else {
            parent.style.backgroundColor = "";
            parent.style.border = "";

            removeIssue(id);
        }
        return false;
    }

    function removeIssue(id) {
        var idx;

        if ((idx = expandedIssues.indexOf(id)) > -1)
            expandedIssues.splice(idx, 1);
    }

    function reset() {
        rowOneSmall();
        rowTwoSmall();
    }

    function rowOneX() {
        $("cpp.socialHistory").style.overflow = "auto";
        $("cpp.familyHistory").style.overflow = "auto";
        $("cpp.medicalHistory").style.overflow = "auto";
        $("cpp.socialHistory").style.height = X;
        $("cpp.familyHistory").style.height = X;
        $("cpp.medicalHistory").style.height = X;
        $("rowOneSize").value = X;
    }

    function rowOneSmall() {
        $("cpp.socialHistory").style.overflow = "auto";
        $("cpp.familyHistory").style.overflow = "auto";
        $("cpp.medicalHistory").style.overflow = "auto";
        $("cpp.socialHistory").style.height = small;
        $("cpp.familyHistory").style.height = small;
        $("cpp.medicalHistory").style.height = small;
        $("rowOneSize").value = small;
    }

    function rowOneNormal() {
        $("cpp.socialHistory").style.overflow = "auto";
        $("cpp.familyHistory").style.overflow = "auto";
        $("cpp.medicalHistory").style.overflow = "auto";
        $("cpp.socialHistory").style.height = normal;
        $("cpp.familyHistory").style.height = normal;
        $("cpp.medicalHistory").style.height = normal;
        $("rowOneSize").value = normal;
    }

    function rowOneLarge() {
        $("cpp.socialHistory").style.overflow = "auto";
        $("cpp.familyHistory").style.overflow = "auto";
        $("cpp.medicalHistory").style.overflow = "auto";
        $("cpp.socialHistory").style.height = large;
        $("cpp.familyHistory").style.height = large;
        $("cpp.medicalHistory").style.height = large;
        $("rowOneSize").value = large;
    }
    function rowOneFull() {
        $("cpp.socialHistory").style.overflow = "auto";
        $("cpp.familyHistory").style.overflow = "auto";
        $("cpp.medicalHistory").style.overflow = "auto";
        $("cpp.socialHistory").style.height = full;
        $("cpp.familyHistory").style.height = full;
        $("cpp.medicalHistory").style.height = full;
        $("rowOneSize").value = full;
    }
    function rowTwoX() {
        $("cpp.ongoingConcerns").style.overflow = "auto";
        $("cpp.reminders").style.overflow = "auto";
        $("cpp.ongoingConcerns").style.height = X;
        $("cpp.reminders").style.height = X;
        $("rowTwoSize").value = X;
    }
    function rowTwoSmall() {
        $("cpp.ongoingConcerns").style.overflow = "auto";
        $("cpp.reminders").style.overflow = "auto";
        $("cpp.ongoingConcerns").style.height = small;
        $("cpp.reminders").style.height = small;
        $("rowTwoSize").value = small;
    }
    function rowTwoNormal() {
        $("cpp.ongoingConcerns").style.overflow = "auto";
        $("cpp.reminders").style.overflow = "auto";
        $("cpp.ongoingConcerns").style.height = normal;
        $("cpp.reminders").style.height = normal;
        $("rowTwoSize").value = normal;
    }
    function rowTwoLarge() {
        $("cpp.ongoingConcerns").style.overflow = "auto";
        $("cpp.reminders").style.overflow = "auto";
        $("cpp.ongoingConcerns").style.height = large;
        $("cpp.reminders").style.height = large;
        $("rowTwoSize").value = large;
    }
    function rowTwoFull() {
        $("cpp.ongoingConcerns").style.overflow = "auto";
        $("cpp.reminders").style.overflow = "auto";
        $("cpp.ongoingConcerns").style.height = full;
        $("cpp.reminders").style.height = full;
        $("rowTwoSize").value = full;
    }

    function getActiveText(e) {
        // The keyword search box is optional in the encounter layout.
        if (!$("keyword")) {
            return true;
        }
        if (document.all) {

            text = document.selection.createRange().text;
            if (text != "" && $F("keyword") == "") {
                $("keyword").value += text;
            }
            if (text != "" && $F("keyword") != "") {
                $("keyword").value = text;
            }
        } else {
            text = window.getSelection();

            if (text.toString().length == 0) {  //for firefox
                var txtarea = $(caseNote);
                var selLength = txtarea.textLength;
                var selStart = txtarea.selectionStart;
                var selEnd = txtarea.selectionEnd;
                if (selEnd == 1 || selEnd == 2) selEnd = selLength;
                text = (txtarea.value).substring(selStart, selEnd);
            }
            //
            $("keyword").value = text;
        }

        return true;
    }

    function setCaretPosition(inpu, pos) {
        if (inpu.setSelectionRange) {
            inpu.focus();
            inpu.setSelectionRange(pos, pos);
            if (inpu.value.trim().length == 0) {
                inpu.value = inpu.value.trim();
            }
            var ev;
            try {
                ev = document.createEvent('KeyEvents');
                ev.initKeyEvent('keypress', true, true, window, false, false, false, false, 0, 0);
            } catch (e) {
                ev = document.createEvent("UIEvents");
                ev.initEvent("keypress", true, true);
                /*
                    Safari doesn't support these funcs but seems to scroll without them
                    ev.initUIEvent( 'keypress', true, true, window, 1 );
                    ev.keyCode = inpu.value.charCodeAt(pos-1);
                    */

            }

            inpu.dispatchEvent(ev); // causes the scrolling

        } else if (inpu.createTextRange) {
            var range = inpu.createTextRange();
            range.collapse(true);
            range.moveEnd('character', pos);
            range.moveStart('character', pos);
            range.select();

            var ev = document.createEventObject();
            ev.keyCode = inpu.value.charCodeAt(pos - 1);
            inpu.fireEvent("onkeydown", ev);
        }

    }

    // Hold insertions while Sign & Save checks the text the clinician chose to sign, or while
    // a measurement group saves its draft snapshot. Apply them as edits when the hold ends.
    var noteSignPreflightPending = false;
    var heldNoteInsertions = [];
    function noteInsertionHeld() {
        return noteSignPreflightPending || (typeof measurementDraftPending !== 'undefined' && measurementDraftPending);
    }
    function holdNoteInsertion(apply, sourceWindow) {
        if (!noteInsertionHeld()) return false;
        // A calculator stays open during preflight. Keep its latest explicit Paste at its
        // original position alongside other calculators and template insertions.
        var pending = sourceWindow && heldNoteInsertions.find(function (entry) { return entry.sourceWindow === sourceWindow; });
        if (pending) pending.insert = apply;
        else heldNoteInsertions.push({insert: apply, sourceWindow: sourceWindow});
        return true;
    }
    function releaseHeldNoteInsertions() {
        noteSignPreflightPending = false;
        var held = heldNoteInsertions;
        heldNoteInsertions = [];
        held.forEach(function (entry) { entry.insert(); });
        return held.length;
    }

    function pasteToEncounterNote(txt, expectedEditor, onInserted, sourceWindow, requireImmediate) {
        // Rx offers a separate retry. Never queue a second paste behind the one the clinician retries.
        if (requireImmediate && noteInsertionHeld()) return false;
        var caseNoteElement = document.getElementById(caseNote);
        if (!caseNoteElement || (expectedEditor && expectedEditor !== caseNoteElement) || caseNoteElement.readOnly) return false;
        if (holdNoteInsertion(function () {
            pasteToEncounterNote(txt, caseNoteElement, onInserted, sourceWindow);
        }, sourceWindow)) return true;
        if (caseNoteElement.disabled) return false;
        caseNoteElement.value += "\n" + txt;
        try {
            adjustCaseNote();
            setCaretPosition(caseNoteElement, caseNoteElement.value.length);
        } catch (error) {
            // Text is already inserted. Layout/focus failure is not a failed paste.
            console.error('Encounter text inserted; could not update layout');
        }
        if (onInserted) onInserted(caseNoteElement);
        return true;
    }

    function writeToEncounterNote(request) {
        if (holdNoteInsertion(function () { writeToEncounterNote(request); })) return;

        var text = decodeEncounterText(request.responseText);

        //if( $(caseNote).value.length > 0 )
        //$(caseNote).value += "\n\n";

        var curPos = $(caseNote).value.length;
        //subtract \r chars from total length for IE
        if (document.all) {
            var newLines = $(caseNote).value.match(/.*\n.*/g);
            if (newLines != null) {
                curPos -= newLines.length;
            }
        }
        ++curPos;

        //if insert text begins with a new line char jump to second new line
        var newlinePos;
        if ((newlinePos = text.indexOf('\n')) == 0) {
            ++newlinePos;
            var subtxt = text.substr(newlinePos);
            curPos += subtxt.indexOf('\n');
        }

        $(caseNote).value += text;

        //setTimeout("$(caseNote).scrollTop="+scrollHeight, 0);  // setTimeout is needed to allow browser to realize that text field has been updated
        $(caseNote).focus();
        adjustCaseNote();
        setCaretPosition($(caseNote), curPos);
    }

    function decodeEncounterText(text) {
        // Preserve the legacy decoding order, including escaped backslashes.
        return text.replaceAll("\\u000A", "\n")
                .replaceAll("\\u000D", "")
                .replaceAll("\\u003E", ">")
                .replaceAll("\\u003C", "<")
                .replaceAll("\\u005C", "\\")
                .replaceAll("\\u0022", '"')
                .replaceAll("\\u0027", "'");
    }

    var insertTemplateError;
    function chooseTemplatePlacement(name) {
        if (name === 'null') return;
        const editor = document.getElementById(caseNote);
        if (!editor || editor.disabled || editor.readOnly || lostNoteLock) {
            alert(insertTemplateError);
            return;
        }
        const original = editor.value;
        const start = editor.selectionStart;
        const end = editor.selectionEnd;
        const direction = editor.selectionDirection;

        function applyTemplate(text, append) {
            // A response can also wait behind Sign & Save or a measurement draft.
            // Check the actual textarea (ids can be reused) and range after that wait.
            if (holdNoteInsertion(function () { applyTemplate(text, append); })) return;
            if (editor !== document.getElementById(caseNote) || editor.value !== original ||
                    editor.disabled || editor.readOnly || lostNoteLock ||
                    editor.selectionStart !== start || editor.selectionEnd !== end) {
                alert(insertTemplateError);
                return;
            }
            editor.focus();
            if (append) editor.setSelectionRange(original.length, original.length);
            else editor.setSelectionRange(start, end, direction);
            // Like noteFormatToolbar, use a native edit for Undo. Never fall back to
            // assigning .value over a selection: that clears the clinician's undo history.
            if (document.activeElement !== editor || !document.execCommand?.('insertText', false, text)) {
                editor.setSelectionRange(start, end, direction);
                alert(insertTemplateError);
                return;
            }
            adjustCaseNote();
        }

        if (start === original.length) {
            ajaxInsertTemplate(name, text => applyTemplate(text, true));
            return;
        }
        const dialog = document.getElementById('templatePlacement');
        dialog.querySelector('strong').textContent = name;
        dialog.querySelector('[value="insert"]').hidden = start !== end;
        dialog.querySelector('[value="replace"]').hidden = start === end;
        dialog.returnValue = 'cancel'; // Escape must not repeat a previous choice.
        dialog.addEventListener('close', function () {
            if (document.getElementById(caseNote) !== editor || editor.value !== original) return;
            // Closing a modal opened from the backslash shortcut can reset the
            // textarea selection. Restore it before starting the asynchronous load.
            editor.focus();
            editor.setSelectionRange(start, end, direction);
            const action = dialog.returnValue;
            if (action === 'append' || action === 'insert' || action === 'replace') {
                ajaxInsertTemplate(name, text => applyTemplate(text, action === 'append'));
            }
        }, {once: true});
        dialog.showModal();
    }

    function ajaxInsertTemplate(name, onLoaded) {
        CarlosAjax.request(ctx + "/encounter/InsertTemplate", {
            method: 'post',
            postBody: "templateName=" + encodeURIComponent(name) + "&version=2",
            onSuccess: function (response) {
                // A missing template can return only JSP whitespace. A session
                // redirect can return a login page with a successful HTTP status.
                const type = response.getResponseHeader('Content-Type');
                const text = decodeEncounterText(response.responseText);
                if (!/^text\/plain(?:;|$)/i.test(type) || !text.trim()) {
                    alert(insertTemplateError);
                    return;
                }
                onLoaded(text);
            },
            onFailure: function () { alert(insertTemplateError); }
        });
    }

    /**
     * Initialises the smart template tab-stop and shortcut features on the active case note textarea.
     * Called after template insertion and whenever a new or existing note becomes active.
     */
    function initTemplateFeatures() {
        try {
            var el = document.getElementById(caseNote);
            if (typeof smartTmpl !== 'undefined') { smartTmpl.init(el); }
            if (typeof templateShortcut !== 'undefined') { templateShortcut.init(el); }
        } catch (err) { console.error('Template feature init error:', err); }
    }

    function menuAction() {
        var name = document.getElementById('enTemplate').value;
        var action = autoCompleted[name];
        if (typeof action === 'function') action();
        else if (typeof action === 'string') openChartMenuItem(action);
        initTemplateFeatures();
    }

    // LeftNavBarDisplay supplies the same strings to both encounter views. Read
    // the two supported argument lists as data, never as executable source.
    function openChartMenuItem(action) {
        const formPrefix = 'openEncounterForm.apply(null,';
        if (action.startsWith(formPrefix) && action.endsWith(');')) {
            let args;
            try {
                args = JSON.parse(action.slice(formPrefix.length, -2));
            } catch {
                return;
            }
            if (Array.isArray(args) && args.length === 3 && args.every(value => typeof value === 'string')) {
                openEncounterForm(args[0], args[1], args[2]);
            }
            return;
        }

        // Documents can request screen dimensions. New eForms also supply a
        // fifth identity argument which popupPage has never consumed.
        const size = /^popupPage\(\s*(\d+|window\.screen\.width),\s*(\d+|window\.screen\.height),\s*/.exec(action);
        if (!size) return;
        const popup = /^'([\w-]+)',\s*'([^']+)'(?:,'[\d_]+')?\);?(?: return false;)?$/.exec(action.slice(size[0].length));
        if (!popup) return;
        // SafeEncode.forJavaScript encodes punctuation in document and HRM URLs.
        const url = popup[2].replaceAll(/\\(x[\da-f]{2}|u[\da-f]{4}|[\\/'"])/gi, (_, token) =>
            token.length === 1 ? token : String.fromCharCode(Number.parseInt(token.slice(1), 16)));
        try {
            if (new URL(url, window.location.href).origin !== window.location.origin) return;
        } catch {
            return;
        }
        const height = size[1] === 'window.screen.width' ? window.screen.width : Number(size[1]);
        const width = size[2] === 'window.screen.height' ? window.screen.height : Number(size[2]);
        popupPage(height, width, popup[1], url);
    }

    function grabEnterGetTemplate(event) {


        if (window.event && window.event.keyCode == 13) {
            return false;
        } else if (event && event.which == 13) {
            return false;
        }
    }

    function largeNote(note) {
        var THRESHOLD = 10;
        var isLarge = false;
        var pos = -1;

        for (var count = 0; (pos = note.indexOf("<br>", pos + 1)) != -1; ++count) {
            if (count == THRESHOLD) {
                isLarge = true;
                break;
            }
        }
        return isLarge;
    }

//Return display of Locked Note to normal
    function resetView(frm, error, e) {
        Element.remove(Event.element(e).id);
        Event.stop(e);
    }

    function removeLock(id) {
        var regEx = /\d+/;
        var nId = regEx.exec(id);
        // New editor DOM counters (01, 0.1) all represent the persisted lock0.
        if (nId && nId[0].charAt(0) === '0') nId = '0';
        var url = chartActionUrl("/CaseManagementEntry");
        params = "method=releaseNoteLock&providerNo=" + providerNo + "&demographicNo=" + demographicNo + "&noteId=" + nId + "&force=true";

        // An Edit of this note waits for the answer (editNote); one that never comes holds it up for ten seconds.
        // From then the release is late: the note's lock is checked again once it is answered, and its saves wait
        // for that (noteLockSettling). A new note's lock is never taken again, so its release is never late.
        var answered = noteLockReleaseSent(String(nId));
        var lateAnswered = null;
        var givenUp = setTimeout(function () {
            if (String(nId) !== "0") lateAnswered = noteLockSettling(String(nId));
            answered();
        }, 10000);
        CarlosAjax.request(
            url,
            {
                method: 'post',
                postBody: params,
                onComplete: function () {
                    clearTimeout(givenUp);
                    noteLockReleaseAnswered(String(nId));
                    answered();
                    if (lateAnswered) lateAnswered();
                }
            }
        );
    }

    /**
     * Checks note {@code nId}'s lock again while a release of it is late (checkNoteLockAgain): once the release is
     * answered, when it has gone unanswered for a minute, or after a save refused as a lost lock. An Edit that
     * stopped waiting for the release may have taken the lock and opened its editor before the release reached the
     * server, and the release then took the lock from it. When an editor here is open on the note and the server
     * no longer has the lock as this window's, the lock is taken again if it is free. If someone else has it by
     * then, the editor's next save or draft save says the lock was lost, as for any lock lost while editing.
     * {@code done} is called once this is over, whatever the answers.
     */
    function retakeNoteLockAfterLateRelease(nId, done) {
        if (nId.charAt(0) === "0" || !editorOpenOn("n" + nId)) {
            done();
            return;
        }
        // An unanswered check (null) goes on as "not held": isNoteEdited takes the lock only if it is free.
        confirmNoteLockHeld(nId, function (held) {
            if (held === true || !editorOpenOn("n" + nId)) {
                done();
                return;
            }
            jQuery.ajax({
                type: "POST",
                url: chartActionUrl("/CaseManagementEntry"),
                data: "method=isNoteEdited&providerNo=" + providerNo + "&demographicNo=" + demographicNo
                    + "&noteId=" + nId,
                dataType: "json",
                success: function (answer) {
                    // Taken for an editor that has closed while the server was asked: given back.
                    if (answer && answer.isNoteEdited === "unlocked" && !editorOpenOn("n" + nId)) {
                        removeLock("n" + nId);
                    }
                },
                complete: function () {
                    done();
                }
            });
        });
    }


    /**
     * Moves this provider's lock on note {@code nId}, held by another of their windows, to this window. When
     * {@code done} is given it is called with whether the server accepted the move. Accepted does not mean held: a
     * move can find the lock released, or handed to someone else once it went idle, and its answer does not always
     * say so. An editor opens only once the note has been read and the lock confirmed (editNote,
     * confirmNoteLockHeld).
     */
    function moveNoteLockHere(nId, done) {
        jQuery.ajax({
            type: "POST",
            url: chartActionUrl("/CaseManagementEntry"),
            data: "method=updateNoteLock&demographicNo=" + demographicNo + "&noteId=" + nId,
            success: function () {
                if (done) done(true);
            },
            error: function () {
                if (done) done(false);
            }
        });
    }

    /**
     * Asks the server whether this window holds the lock on note {@code nId}, renewing it if so, and calls
     * {@code done} with the answer: true when it does, false when it does not, and null when the question got no
     * answer (the request failed, or something other than renewNoteLock answered it). The lock row decides:
     * renewNoteLock answers 204 only for a lock this session holds, and 200 otherwise. A lock this window took when
     * the user clicked Edit can be lost before the editor opens, while the note open before is saved or a question
     * waits for an answer: an idle lock is handed to whoever asks for that note (docs/chart-note-locks.md).
     * A question unanswered after {@link NOTE_LOCK_CHECK_TIMEOUT_MS} is given up and answered null, so an Edit
     * waiting for it says the note could not be opened rather than nothing at all.
     */
    function confirmNoteLockHeld(nId, done) {
        jQuery.ajax({
            type: "POST",
            url: chartActionUrl("/CaseManagementEntry"),
            data: "method=renewNoteLock&demographicNo=" + demographicNo + "&noteId=" + nId,
            timeout: NOTE_LOCK_CHECK_TIMEOUT_MS,
            complete: function (xhr) {
                var status = xhr ? xhr.status : 0;
                done(status === 204 ? true : status === 200 ? false : null);
            }
        });
    }

    var noteIssuesChanged = false;
    var updatedNoteId = -1;  //used to store id of ajax saved note used below
    var selectBoxes = new Object();
    var unsavedNoteWarning;
    var editLabel;
    // afterSave runs once the open note has been saved and closed; onAbandon (optional) runs when the user keeps
    // the open note instead (declines the unsaved-changes question) or its save fails.
    function changeToView(id, afterSave, onAbandon) {
        // Deleting an issue saves the open note and renames its editor: the wait may end on a new id.
        if (deferNoteSaveUntilIssues(function () { changeToView($(id) ? id : caseNote, afterSave, onAbandon); })) return false;
        if ($(id) == null) return true;

        var parent = $(id).parentNode.id;
        var nId = parent.substr(1);

        var tmp = $(id).value;
        var sig = 'sig' + nId;

        // check if case note has been changed
        // if so, warn user that changes will be lost if not saved

        if (origCaseNote != $F(id) || origObservationDate != $("observationDate").value || noteIssuesChanged) {
            if (!confirm(unsavedNoteWarning)) {
                if (onAbandon) onAbandon();
                return false;
            } else {
                var saveStarted = ajaxSaveNote(sig, nId, tmp, function (succeeded) {
                    if (!succeeded) {
                        if (onAbandon) onAbandon();
                        return; // Keep the text and controls available for recovery.
                    }
                    finishChangeToView(id, true, tmp);
                    if (afterSave) afterSave();
                });
                // ajaxSaveNote refuses some saves before sending anything (a future observation date, a
                // missing issue or encounter type, a lost lock) and then never calls back: the open note
                // stays open, so whatever this switch took for the next note is given back here too.
                if (saveStarted === false && onAbandon) onAbandon();
                return false;
            }
        }
        finishChangeToView(id, false, tmp);
        return true;
    }

    function notePrintButton(id) {
        if (!/^\d+$/.test(String(id))) return '';
        var selected = noteIsQeued(id) >= 0;
        var pressed = selected ? "aria-pressed='true'" : "aria-pressed='false'";
        return "<button type='button' title='Print' id='print" + id
            + "' " + pressed
            + " data-note-action='print' style='float:right; margin-right:5px; border:0; padding:0; background:transparent; cursor:pointer; line-height:0;'>"
            + "<img alt='Toggle Print Note' src='" + ctx + "/encounter/graphics/" + (selected ? "printerGreen.png" : "printer.png") + "'></button>";
    }

    function minimizeNoteImage(id, readOnly = false, inObservation = false) {
        if (!/^\d+(?:\.\d+)?$/.test(String(id))) return "";
        const control = readOnly ? "readOnlyQuitImg" : "quitImg";
        const action = readOnly ? "minReadOnly" : "min";
        const style = inObservation ? "" : "float:right; margin-right:5px; margin-top:2px;";
        return "<img title='Minimize Display' alt='Minimize Display' id='" + control + id
            + "' data-note-action='" + action + "' data-note-id='" + id + "' style='" + style
            + "' src='" + ctx + "/encounter/graphics/triangle_up.gif'>";
    }

    function noteEditLink(id) {
        if (!/^\d+(?:\.\d+)?$/.test(String(id))) return "";
        const action = $F("editWarn" + id) === "true" ? "noPrivs" : "edit";
        const label = String(editLabel || "Edit").replace(/&/g, "&amp;").replace(/</g, "&lt;");
        return "<a title='Edit' id='edit" + id + "' href='#' data-note-action='" + action
            + "' style='float:right; margin-right:5px;'>" + label + "</a>";
    }

    // A chart window can open several independent editors using the same HTML form.
    function advanceDraftEditor(form) {
        var editor = form?.elements?.encounterDraftEditor;
        if (!editor) return;
        var parts = editor.value.split('.');
        editor.value = parts[0] + '.' + (Number(parts[1] || 0) + 1);
    }

    function finishChangeToView(id, saving, tmp) {
        noteIssuesChanged = false;
        // The save response can rename the note container to its new database ID.
        var parent = $(id).parentNode.id;
        var nId = parent.substr(1);
        var sig = 'sig' + nId;

        // These inputs sit outside noteIssues and belong only to this editor.
        // Leaving them in the retired signature duplicates the next editor's
        // field names and IDs, so validation and Save can read another note's time.
        var signature = document.getElementById(sig);
        if (signature) {
            signature.querySelectorAll('input[name="hourOfEncounterTime"], input[name="minuteOfEncounterTime"]').forEach(function (field) {
                field.parentNode.replaceChild(document.createTextNode(field.value), field);
            });
        }

        // remove lock from note
        removeLock(parent);

        //clear auto save
        clearTimeout(autoSaveTimer);
        if (!saving) deleteAutoSave();
        var draftField = document.forms?.caseManagementEntryForm?.elements?.encounterDraftId;
        if (draftField) draftField.value = '';
        advanceDraftEditor(document.forms?.caseManagementEntryForm);

    jQuery('#' + id).off('keyup', monitorCaseNote);
    jQuery('#' + caseNote).off('paste');
        Element.stopObserving(id, 'click', getActiveText);

        Element.remove(id);

        //remove observation date input text box but preserve date if there is one
        if (!saving && $("observationDate") != null) {
            var observationDate = $("observationDate").value;

            document.getElementById("observationDate").insertAdjacentHTML('afterend', " <span id='obs" + nId + "'>" + observationDate + "</span>");
            Element.remove("observationDate");
            Element.remove("observationDate_cal");

            var observationId = "observation" + nId;

            var html = $(observationId).innerHTML;

            html = html.substr(0, html.indexOf(":") + 1) + " <span id='obs" + nId + "'>" + observationDate + "<\/span>" + html.substr(html.indexOf(":") + 1);

            $(observationId).update(html);

        }

        if ($("autosaveTime") != null)
            Element.remove("autosaveTime");

        destroyNoteIssueAutocomplete();
        if ($("noteIssues") != null)
            Element.remove("noteIssues");

        if ($("noteIssues-resolved") != null)
            Element.remove("noteIssues-resolved");

        if ($("noteIssues-unresolved") != null)
            Element.remove("noteIssues-unresolved");

        var selectEnc = "encTypeSelect" + nId;

        if ($(selectEnc) != null) {
            var encTypeId = "encType" + nId;
            var content = $F(selectEnc);
            var encType;
            if (content.length > 0)
                encType = "&quot;" + content + "&quot;";
            else
                encType = "";
            Element.remove(selectEnc);
            $(encTypeId).update(encType);

        }
        if (tmp.length == 0)
            tmp = "&nbsp;";

        tmp = tmp.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
        tmp = tmp.replace(/\n/g, "<br>");

        if (!saving) {
            if (largeNote(tmp)) {
                var btmImg = "<img title='Minimize Display' id='bottomQuitImg" + nId + "' alt='Minimize Display' data-note-action='min' style='float:right; margin-right:5px; margin-bottom:3px; ' src='" + ctx + "/encounter/graphics/triangle_up.gif'>";
                $(sig).insertAdjacentHTML('beforebegin', btmImg);
            }

            var printImg = "print" + nId;
            var img = minimizeNoteImage(nId);
            var printimg = notePrintButton(nId);
            var input = "<div id='txt" + nId + "'>" + tmp + "<\/div>";

            var editAnchor = noteEditLink(nId);
            var editId = "edit" + nId;

            $(parent).insertAdjacentHTML('afterbegin', editAnchor);
            $(editId).insertAdjacentHTML('afterend', input);


            if (nId.substr(0, 1) != "0") {
                Element.remove(printImg);
                $(editId).insertAdjacentHTML('beforebegin', printimg);
                $(parent).insertAdjacentHTML('afterbegin', img);
            }

            $(parent).insertAdjacentHTML('afterbegin', img);

            $(parent).style.height = "auto";

        }
        return true;
    }

    // The note text handed to completeChangeToView() is the clinician's own typed text (the
    // save-on-switch fragment emits it as a JavaScript string), and it is spliced into
    // markup for insertAdjacentHTML/update below. It must be HTML-escaped first: with the
    // WAF no longer scoring the note body for XSS, this is the only thing between a note
    // containing a closing span tag and an image element with an onerror handler, and
    // script running in the chart.
    function escapeNoteText(text) {
        return String(text)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;")
            .replace(/'/g, "&#39;");
    }

    function completeChangeToView(note, newId) {
        //var newId = updatedNoteId;
        var parent = "n" + newId;

        var selectEnc = "encTypeSelect" + newId;
        if ($(selectEnc) != null) {
            var encTypeId = "encType" + newId;
            var content = $F(selectEnc);
            var encType;
            if (content.length > 0)
                encType = "&quot;" + content + "&quot;";
            else
                encType = "";
            Element.remove(selectEnc);
            $(encTypeId).update(encType);

        }

        note = escapeNoteText(note).replace(/\n/g, "<br>");
        if (largeNote(note)) {
            var btmImg = "<img title='Minimize Display' id='bottomQuitImg" + newId + "' alt='Minimize Display' data-note-action='min' style='float:right; margin-right:5px; margin-bottom:3px;' src='" + ctx + "/encounter/graphics/triangle_up.gif'>";
            $(parent).insertAdjacentHTML('afterbegin', btmImg);
        }

        var input = "<span id='txt" + newId + "'>" + note + "<\/span>";

        var printId = "print" + newId;
        var img = minimizeNoteImage(newId);
        var printimg = notePrintButton(newId);
        if ($(printId) != null) {
            Element.remove(printId);
        }

        var anchor = noteEditLink(newId);

        $(parent).insertAdjacentHTML('afterbegin', input);
        $(parent).insertAdjacentHTML('afterbegin', anchor);
        $(parent).insertAdjacentHTML('afterbegin', printimg);
        $(parent).insertAdjacentHTML('afterbegin', img);

        $(parent).style.height = "auto";

    }

    // The Maximize image of a note folded onto one line, and the click handler that expands the note through
    // xpandView, which removes the image again. minView and minStaleNoteView both fold a note this way; the
    // markup is here once so the two cannot drift apart or give a note the same image id twice.
    function addExpandImage(txt, nId) {
        $(txt).insertAdjacentHTML('afterbegin', "<img title='Maximize Display' alt='Maximize Display' id='xpImg" + nId + "' name='expandViewTrigger' data-note-action='expandNote' style='float:right; margin-right:5px; margin-top: 2px;' src='" + ctx + "/encounter/graphics/triangle_down.gif'>");
        Element.observe(txt, 'click', xpandView);
    }

    function minView(e) {
        var divHeight = "1.1em";
        var txt = Event.element(e).parentNode.id;
        //alert(txt);
        var nId = txt.substr(1);
        var img = Event.element(e).id;
        var dateId = "obs" + nId;
        var content = "c" + nId;
        var date = "d" + nId;
        var editAnchor = "edit" + nId;

        Event.stop(e);
        var imgs = $(txt).getElementsBySelector("img");
        for (i = 0; i < imgs.length; ++i) {
            if (imgs[i].id.indexOf("quitImg") > -1) {
                Element.remove(imgs[i]);
                break;
            }
        }

        Element.remove(editAnchor);

        $(txt).style.overflow = "hidden";
        //shrink(txt, 14);
        $(txt).setStyle('height', '14px');
        //$(txt).style.height = divHeight;

        var txtId = "txt" + nId;
        var line = noteSummaryHtml($(txtId), 90);
        var dateValue = $(dateId) != null ? $(dateId).innerHTML : "";
        dateValue = dateValue.substring(0, dateValue.indexOf(" "));
        line = "<div id='" + date + "' style='width:10%;'><b>" + dateValue + "<\/b><\/div><div id='" + content + "' style='float:left; width:70%;'>" + line + "<\/div>";
        $("txt" + nId).hide();
        $("sig" + nId).hide();
        $(txt).insertAdjacentHTML('afterbegin', line);


        var print = 'print' + nId;
        var anchor = noteEditLink(nId);
        $(print).insertAdjacentHTML('afterend', anchor);


        addExpandImage(txt, nId);
    }

    // Folds a shortened (stale) note onto one line with its date, as minView folds a note shown in full,
    // for the provider's single-line stale-note format (ChartNotesAjax.jsp). The note's full text is loaded
    // first, as fullView loads it, so expanding the folded note (xpandView) shows all of it.
    function minStaleNoteView(nId) {
        var txt = "n" + nId;
        if ($(txt) == null) return;
        // The shortened note expands when clicked (ChartNotesAjax.jsp); folded, it expands through xpandView.
        $(txt).removeEventListener('click', fullView);
        var trigger = $("quitImg" + nId);
        if (trigger != null) Element.remove(trigger);

        CarlosAjax.request(chartActionUrl("/CaseManagementView"), {
            method: 'post',
            postBody: "method=viewNote&raw=false&noteId=" + nId + "&demographicNo=" + encodeURIComponent(demographicNo),
            evalScripts: true,
            onSuccess: function (response) {
                $("txt" + nId).update(response.responseText.trim());
                $("full" + nId).value = "true";
            }
        });

        var dateValue = $("obs" + nId) != null ? $("obs" + nId).innerHTML : "";
        dateValue = dateValue.substring(0, dateValue.indexOf(" "));
        var line = noteSummaryHtml($("txt" + nId), 90);
        $(txt).style.overflow = "hidden";
        $(txt).setStyle('height', '14px');
        $("txt" + nId).hide();
        if ($("sig" + nId) != null) $("sig" + nId).hide();
        $(txt).insertAdjacentHTML('afterbegin', "<div id='d" + nId + "' style='width:10%;'><b>" + dateValue + "<\/b><\/div><div id='c" + nId + "' style='float:left; width:70%;'>" + line + "<\/div>");
        addExpandImage(txt, nId);
    }

    var idHeight;
    var curElemHeight;
    var shrinkTimer;
    function shrink(id, toScale) {
        idHeight = $(id).getHeight();
        curElemHeight = idHeight;
        var delta = Math.ceil(curElemHeight / 5);
        $(id).style.height = toScale + "px";
    }

// this func fires only if maximize button is clicked after fullView
    function xpandView(e) {
        // Expand the note whose div (n<id>) holds the click. The click can land on a child with no id of its
        // own, such as the bold date of a folded note, whose id would name no note.
        var note = Event.element(e);
        while (note != null && !(note.id && /^n\d+$/.test(note.id))) {
            note = note.parentNode;
        }
        if (note == null) return;
        xpandViewById(note.id);
        Event.stop(e);
    }

    function xpandViewById(id) {
        var regEx = /\d+/;
        var nId = regEx.exec(id);
        var txt = "n" + nId;
        var img = "xpImg" + nId;
        var content = "c" + nId;
        var date = "d" + nId;

        var imgTag = minimizeNoteImage(nId);


        Element.remove(img);
        Element.remove(date);
        Element.remove(content);


        $(txt).style.height = 'auto';
        $(txt).insertAdjacentHTML('afterbegin', imgTag);
        $("txt" + nId).show();
        $("sig" + nId).show();
        Element.stopObserving(txt, 'click', xpandView);

    }

    function fetchNote(nId, target, openEditor) {
        const attempt = startEditRequest(nId);
        const patient = String(demographicNo);
        const previousEditor = $(caseNote);
        const current = () => attempt === noteEditRequest && target.isConnected
            && String(demographicNo) === patient && $(caseNote) === previousEditor;
        const failed = () => {
            endEditRequest(attempt);
            if (current()) alert(noteLoadError);
        };

        CarlosAjax.request(chartActionUrl("/CaseManagementView"), {
            method: 'post',
            postBody: "method=viewNote&raw=true&format=json&noteId=" + encodeURIComponent(nId)
                + "&demographicNo=" + encodeURIComponent(patient),
            onFailure: failed,
            onSuccess: function (response) {
                if (!current()) {
                    endEditRequest(attempt);
                    return;
                }
                let note;
                try {
                    note = JSON.parse(response.responseText);
                } catch (error) {
                    failed();
                    return;
                }
                if (!note || note.noteId !== nId || note.patient !== patient || typeof note.text !== 'string') {
                    failed();
                    return;
                }
                // `current` goes with the text, so a caller that asks the server something more before it opens
                // the editor can check again that the chart is still the one this read was made for.
                openEditor(note.text, current);
            }
        });
    }

    function toggleFullViewForAll() {
    jQuery('[name="fullViewTrigger"], [name="expandViewTrigger"], [name="expandableReadonlyNoteText"]').each(function(){
            $(this).click();
        });
    }

    function toggleCollapseViewForAll() {
        jQuery('[title="Minimize Display"]').each(function () {
            $(this).click();
        });
    }

    function viewEmailByLogId(width, height, url) {
        window.open(url, "_blank", "width=1100,height=1000");
    }

//this func fires only if maximize button is clicked
    function fullView(e) {
        var id = Event.element(e).id;
        fullViewById(id);
        Event.stop(e);
    }

    function fullViewById(id) {
        var url = chartActionUrl("/CaseManagementView");

        var regEx = /\d+/;
        var nId = regEx.exec(id);


        var txt = "n" + nId;
        var img = "fullImg" + nId;
        var fullId = "full" + nId;
        var params = "method=viewNote&raw=false&noteId=" + nId + "&demographicNo=" + encodeURIComponent(demographicNo);
        var noteTxtId = "txt" + nId;
        Element.stopObserving(txt, 'click', fullView);


        CarlosAjax.request(
            url,
            {
                method: 'post',
                postBody: params,
                evalScripts: true,
                onSuccess: function (response) {
                    $(noteTxtId).update(response.responseText.trim());
                    $(fullId).value = "true";

                }
            }
        );

        // A shortened note and an email use different expand controls. Remove
        // the one that was rendered before installing the collapse control.
        document.getElementById(img)?.remove();
        document.getElementById("quitImg" + nId)?.remove();
        document.getElementById("readOnlyQuitImg" + nId)?.remove();
        const isEmailNote = document.getElementById("emailNote" + nId) !== null;
        $(txt).style.height = "auto";
        const observation = document.getElementById("observation" + nId);
        if (observation && !isEmailNote) {
            observation.insertAdjacentHTML("beforeend", minimizeNoteImage(nId, true, true));
            observation.style.fontSize = "10px";
        } else {
            $(txt).insertAdjacentHTML("afterbegin", minimizeNoteImage(nId, true));
        }
        Element.stopObserving(noteTxtId, 'click', fullView);
    }

    function minNonEditableNoteView(id) {
        const noteId = "n" + id;
        const noteTxtId = "txt" + id;
        const quitImgId = "readOnlyQuitImg" + id;
        $("full" + id).value = "false";
        const line = noteSummaryHtml($(noteTxtId), 50);
        $(noteTxtId).update(line);
        document.getElementById(quitImgId)?.remove();

    const isEmailNote = document.getElementById("emailNote" + id) !== null;
    const observationDivId = "#observation" + id;
    if (isEmailNote) {
        const maxDisplayImg = "<img title='Maximize Display' id='fullImg" + id + "' alt='Maximize Display' data-note-action='full' style='float: right;' src='" + ctx + "/encounter/graphics/triangle_down.gif' />";
        $("n" + id).insertAdjacentHTML('afterbegin', maxDisplayImg);
    } else {
        Element.observe(noteTxtId, 'click', fullView);
    }
}

    function resetEdit(e) {
        var txt = Event.element(e).id;
        var nId = txt.substr(1);

        var img = minimizeNoteImage(nId);
        var divHeight = 14;
        var divSize = "size";

        var payload;

        //if exit button fires func, we need to get id of textarea, which is grandfather of button
        if (txt == "") txt = Event.element(e).parentNode.parentNode.id;

        payload = $(caseNote).value;
        Element.remove(caseNote);

        payload = payload.replace(/^\s+|\s+$/g, "");
        var input = "<pre>" + escapeNoteText(payload) + "\n<\/pre>";
        $(txt).insertAdjacentHTML('afterbegin', input);
        $(txt).insertAdjacentHTML('afterbegin', img);

        //$(txt).style.height = divHeight;
        Element.observe(txt, 'click', editNote);

    }

    var sessionExpiredError;

// Check whether another provider currently has this note open for editing.
// Returns the server's edit-lock status as JSON-derived string ("true"/"false"/"").
    function NoteisLocked(nId) {

        var noteIsLocked = "";
        var url = chartActionUrl("/CaseManagementEntry");
        params = "method=isNoteEdited&providerNo=" + providerNo + "&demographicNo=" + demographicNo + "&noteId=" + nId;

        CarlosAjax.request(
            url,
            {
                method: 'post',
                postBody: params,
                evalScripts: true,
                synchronous: true,
                onSuccess: function (request) {
                    var json = JSON.parse(request.responseText);
                    noteIsLocked = json.isNoteEdited;
                }
            }
        );

        return noteIsLocked;
    }

    var sigCache = "";

    /**
     * The start of a shown note as escaped HTML for its one-line folded view: its visible text (not
     * the stored text in a formatted note's template), on one line, cut to max characters. Cutting
     * text rather than HTML never leaves half a tag or entity (#4349).
     */
    function noteSummaryHtml(el, max) {
        var text = "";
        if (el) {
            var clone = el.cloneNode(true);
            var hidden = clone.querySelectorAll ? clone.querySelectorAll("template") : [];
            for (var i = 0; i < hidden.length; i++) {
                hidden[i].parentNode.removeChild(hidden[i]);
            }
            var breaks = clone.getElementsByTagName("br");
            while (breaks.length > 0) {
                breaks[0].parentNode.replaceChild(document.createTextNode(" "), breaks[0]);
            }
            text = (clone.textContent || "").replace(/\s+/g, " ").trim();
        }
        var div = document.createElement("div");
        div.textContent = text.substr(0, max);
        return div.innerHTML;
    }

    // The plain text of a rendered note view: <br> elements as newlines, entities decoded.
    function renderedNoteText(el) {
        // A formatted note (#4349) keeps its stored text, marks and all, in a template.
        var source = el.querySelector ? el.querySelector("template.note-src") : null;
        if (source) {
            return source.content.textContent;
        }
        var clone = el.cloneNode(true);
        var breaks = clone.getElementsByTagName("br");
        while (breaks.length > 0) {
            breaks[0].parentNode.replaceChild(document.createTextNode("\n"), breaks[0]);
        }
        return clone.textContent !== undefined ? clone.textContent : clone.innerText;
    }

    // Assign raw note text through the DOM so leading newlines and literal markup
    // survive without an HTML parsing/serialization round trip.
    function createNoteTextarea(id, value, editing) {
        var input = document.createElement("textarea");
        input.id = id;
        input.name = "caseNote_note";
        input.cols = 84;
        input.rows = editing ? 10 : 1;
        input.className = "txtArea boxsizingBorder" + (editing ? " edit-textarea" : "");
        input.style.lineHeight = editing ? "1.1em" : "1.0em";
        input.setAttribute("aria-label", noteEditorLabel);
        // Only clinician-entered line breaks may reach the saved note (#3955).
        input.wrap = "soft";
        input.value = value;
        return input;
    }

    /**
     * Opens an existing clinical note for editing. Replaces the read-only note
     * display with a textarea, checks/acquires the concurrent edit lock, and
     * binds keyup, paste, input.autosize, and wheel passthrough handlers.
     *
     * @param {Event} e the click on the note's Edit control
     * @param {string} [storedText] the note's stored text, once read from the server
     * @param {string} [lockHeld] the note whose lock this same click already took or moved to this window. Set on
     *        the pass that runs again after the note that was open has been saved (#6916): asking the server again
     *        would find this window's own lock and show "You have started to edit this note in another window".
     *        That pass reads the note again and confirms the lock once the read is over (confirmNoteLockHeld).
     */
    // lockHeld: the note whose lock this click took or moved here, so it is not asked about again; it is confirmed
    // after the note's second read. afterFailedMove: an earlier pass asked to move this provider's lock here from
    // another window, so another window's lock is not asked about a second time.
    function editNote(e, storedText, lockHeld, afterFailedMove) {
        Event.stop(e);
        if (deferNoteSaveUntilIssues(function () { editNote(e, undefined, lockHeld, afterFailedMove); })) return false;

        var el = Event.element(e);
        var nId = /\d+/.exec(el.id)[0];
        if (nId.charAt(0) !== "0" && typeof storedText !== "string") {
            // A lock this click took or moved here is kept for the read that follows, so it is given back if that
            // read fails or is abandoned and no editor here is open on the note (endEditRequest, startEditRequest),
            // rather than left to block other users until it goes idle.
            if (lockHeld === nId) noteLockKeptForRequest = nId;
            // Keep the current editor and its autosave intact until this note has been read.
            fetchNote(nId, el, function (text, stillCurrent) {
                if (lockHeld !== nId) {
                    editNote(e, text, lockHeld, afterFailedMove);
                    return;
                }
                // This window took the lock, or moved it here, before this read. Another window of this login can
                // move it away while the note is read ("continue in this window" there), and a move's answer does
                // not always say whether it found the lock, so whether it is this window's is confirmed now, just
                // before the editor opens. A newer request deals with the lock kept for this one (startEditRequest).
                var readRequest = noteEditRequest;
                var confirmThenOpen = function () {
                    var releasesAnswered = noteLockReleasesAnswered(nId);
                    confirmNoteLockHeld(nId, function (held) {
                        if (readRequest !== noteEditRequest) return;
                        // The chart can change while the server is asked without a newer request (a filter draws
                        // it again, and this note may be gone from it): this Edit then opens nothing, and the lock
                        // kept for it is given back unless an editor here is open on the note (endEditRequest).
                        if (!stillCurrent()) {
                            endEditRequest(readRequest);
                            return;
                        }
                        // A release of this note's lock answered meanwhile (one this Edit stopped waiting for, in
                        // removeLock) may have reached the server after the confirmation and removed the lock:
                        // the lock is confirmed again before the editor opens.
                        if (held === true && noteLockReleasesAnswered(nId) !== releasesAnswered) {
                            confirmThenOpen();
                            return;
                        }
                        if (held === true) {
                            editNote(e, text, nId, afterFailedMove);
                            return;
                        }
                        if (held === null) {
                            // No answer: whether the lock is this window's is not known, and taken as lost it would
                            // be asked about as another window's. Nothing opens, as when the first question about
                            // the lock gets no answer, and the lock kept for this Edit is given back (a release
                            // removes only this session's lock), so the next Edit finds it free.
                            endEditRequest(readRequest);
                            alert("This note could not be opened for editing.  Try again.");
                            return;
                        }
                        // No longer this window's lock: nothing is kept for this request, and the note, read as a
                        // first click reads it, is asked about as a first click asks.
                        if (noteLockKeptForRequest === nId) noteLockKeptForRequest = null;
                        editNote(e, text, undefined, afterFailedMove);
                    });
                };
                confirmThenOpen();
            });
            return false;
        }
        var clickRequest = startEditRequest(nId);
        var txt = "n" + nId;
        var xpandId = "xpImg" + nId;
        // Whether a newer request than this click is for this same note, and so is using its lock.
        var supersededOnThisNote = function () {
            return clickRequest !== noteEditRequest && noteEditTarget === nId;
        };

        // Whether this click took a free lock, which it gives back if the note it is leaving is kept open.
        var tookFreeLock = false;
        // Whether this provider's lock on the note, held by another window, is to be moved to this one. It is moved
        // only once the note open here has been saved or closed: closing that note releases its own lock
        // (finishChangeToView), and releasing it before its save made the save fail for want of the lock. A user
        // who keeps the open note leaves the other window's lock where it is.
        var moveLockHere = false;
        if (lockHeld !== nId) {
            // A release of this note's lock sent earlier from here (the note closed, an Edit given up) may not have
            // reached the server yet. Asked now, the server could still have the lock as this window's, and the
            // release arriving afterwards would take it from the editor this click opens. This click starts again
            // once that release is answered.
            // Anything started in the chart meanwhile (an Edit of another note, New Note) replaces this click, which
            // then does not go on: going on would close the editor that newer request opened.
            if (nId.charAt(0) !== "0"
                    && whenNoteLockReleased(nId, function () {
                        if (clickRequest === noteEditRequest) editNote(e, storedText, lockHeld, afterFailedMove);
                    })) {
                endEditRequest(clickRequest);
                return false;
            }
            var noteLockStatus = NoteisLocked(nId);
            if (noteLockStatus == "user" && afterFailedMove) {
                Event.stop(e);
                endEditRequest(clickRequest);
                alert("This note is being edited in another window.  Try again later");
                return false;
            } else if (noteLockStatus == "user") {
                var viewEditedNote = confirm("You have started to edit this note in another window.\nDo you wish to continue?");
                if (viewEditedNote) {
                    moveLockHere = true;
                } else {
                    Event.stop(e);
                    endEditRequest(clickRequest);
                    return false;
                }
            } else if (noteLockStatus == "other") {
                Event.stop(e);
                endEditRequest(clickRequest);
                alert("This note is being edited by another user.  Try again later");
                return false;
            } else if (noteLockStatus == "unlocked") {
                tookFreeLock = true;
            } else if (nId.charAt(0) !== "0") {
                // No answer (the request failed or was refused): whether another user is editing the note is not
                // known, and an editor opened without its lock could not save. Nothing opens, and an open editor
                // stays as it is.
                Event.stop(e);
                endEditRequest(clickRequest);
                alert("This note could not be opened for editing.  Try again.");
                return false;
            }
        }

        if ($(xpandId) != null) {
            xpandView(e);
        } else {
            Event.stop(e);
        }

        // Runs once the open note has been saved or closed. The note is read again and the editor opens only once
        // the server has confirmed, after that read, that this window holds the note's lock: the lock moved here
        // from another window, or the lock this click took, which can be lost while the open note is saved. A
        // lock that is not, or a move that failed, is asked about again as a first click would ask: a free lock is
        // taken, another user's is refused and another window's is the "continue in this window" question, which
        // is not offered after a move. A lock this window still holds is never asked about again. New-note editors
        // (zero-prefixed IDs) each hold their provider's own new-note lock and go straight on, as before.
        var openWhenLockHeld = function () {
            if (nId.charAt(0) === "0") {
                if (moveLockHere) moveNoteLockHere(nId);
                editNote(e, undefined, nId);
                return;
            }
            // The lock this click took is kept for the note's second read, and confirmed once that read is over,
            // just before the editor opens (editNote): it can go idle and be handed to someone else while the open
            // note is saved, or be moved to another window of this login while the note is read.
            if (!moveLockHere) {
                editNote(e, undefined, nId, afterFailedMove);
                return;
            }
            // A click on another note, or a new note, while the move is answered makes this answer stale; a
            // lock moved here for this note is then given back (releasing a lock the move did not bring here
            // changes nothing: a release removes only this session's lock). A newer click on this same note makes it
            // stale too, but keeps the lock, which that click is using; if that click then opens nothing it gives
            // the lock back (endEditRequest). An editor already open on this note keeps its lock either way.
            var ticket = noteEditRequest;
            moveNoteLockHere(nId, function (moved) {
                if (ticket !== noteEditRequest) {
                    if (!moved || editorOpenOn(txt)) return;
                    if (noteEditTarget === nId) noteLockKeptForRequest = nId;
                    else removeLock(txt);
                    return;
                }
                // A move is not offered a second time, also when the lock moved here is gone after the read.
                if (moved) editNote(e, undefined, nId, true);
                else editNote(e, undefined, undefined, true);
            });
        };

        // if we have an edit textarea already open, close it. When it has unsaved text it is saved first and
        // the editor opens afterwards (openWhenLockHeld). If the user keeps the open note, or its save fails, this
        // click has opened nothing and ends, and a lock it took is given back so the note is not shown as being
        // edited.
        if ($(caseNote) != null && $(caseNote).parentNode.id != $(txt).id) {
            var abandonSwitch = function () {
                if (tookFreeLock && nId.charAt(0) !== "0" && !supersededOnThisNote()) removeLock(txt);
                endEditRequest(clickRequest);
            };
            if (!changeToView(caseNote, openWhenLockHeld, abandonSwitch)) {
                if ($(caseNote) != null) $(caseNote).focus();
                return;
            }
        }
        if (moveLockHere) {
            // The editor opens only once the lock is here.
            openWhenLockHeld();
            return false;
        }

        // This request opens its editor now, on the lock a stale answer may have kept for it.
        if (noteLockKeptForRequest === nId) noteLockKeptForRequest = null;

        //get rid of minimize and print buttons
        var nodes = $(txt).getElementsBySelector('img, button[id^="print"]');
        for (var i = 0; i < nodes.length; ++i) {
            nodes[i].remove();
        }


        var editAnchor = "edit" + nId;
        var date = "d" + nId;
        var content = "c" + nId;

        // remove edit anchor
        if ($(editAnchor) != null)
            Element.remove(editAnchor);

        //check for line item displayed when note is minimized
        if ($(date) != null) {
            Element.remove(date);
            Element.remove(content);
        }

        //place text in textarea for editing
        var txtId = "txt" + nId;
        var payload = typeof storedText === "string" ? storedText : renderedNoteText($(txtId));

        Element.remove(txtId);
        caseNote = "caseNote_note" + nId;
        // Lock loss belongs to the prior editor; this selected note has its own lock.
        lostNoteLock = false;

        var input = createNoteTextarea(caseNote, payload, true);
        $(txt).insertBefore(input, $(txt).firstChild);
        var printimg = "<div class='tool-button print-button'>" + notePrintButton(nId) + "</div>";

        var strNid = "" + nId;
        if (strNid.substr(0, 1) != "0") {
            $(txt).insertAdjacentHTML('afterbegin', printimg);
            var selectedForPrint = noteIsQeued(strNid) >= 0;
            setPrintControlSelected($("print" + strNid), selectedForPrint,
                    ctx + "/encounter/graphics/" + (selectedForPrint ? "printerGreen.png" : "printer.png"));
        }

        adjustCaseNote();
        setCaretPosition(input, input.value.length);
        input.focus();
        origCaseNote = input.value;
        Element.stopObserving(txt, 'click', fullView);

    jQuery('#' + caseNote).on('keyup', monitorCaseNote);
    jQuery('#' + caseNote).on('paste', function(e) {
		// Let the paste happen first, then resize
		setTimeout(adjustCaseNote, 0);
	});
        jQuery('#' + caseNote).off('input.autosize').on('input.autosize', adjustCaseNote);
        enableNotePassthroughScroll(jQuery('#' + caseNote));
        initTemplateFeatures();
        Element.observe(caseNote, 'click', getActiveText);

        //we check if we are dealing with a new note or not
        if (strNid.charAt(0) == "0") {
            document.forms["caseManagementEntryForm"].noteId.value = "0";
            document.forms["caseManagementEntryForm"].newNoteIdx.value = nId;
            document.forms["caseManagementEntryForm"].note_edit.value = "new";
        } else {
            document.forms["caseManagementEntryForm"].noteId.value = nId;
            document.forms["caseManagementEntryForm"].note_edit.value = "existing";
        }


        //we want to make sure update issue ajax call doesn't retrieve anything from autosave table
        document.forms["caseManagementEntryForm"].forceNote.value = "true";

        var divId = "sig" + nId;
        $(divId).className += " note-edit";
        //cache existing signature so we can recreate it if ajax call aborted
        sigCache = $(divId).innerHTML;
        ajaxUpdateIssues('edit', divId, null, null, noteFieldsLoadError);

        $(txt).style.height = "auto";


        //AutoCompleter for Issues

        //if note is already signed, remove save button to force edits to be signed
        var sign = "signed" + nId;
        if ($F(sign) == "true")
            $("saveImg").style.visibility = "hidden";
        else
            $("saveImg").style.visibility = "visible";

        //start AutoSave
        setTimer();
    }

    function collapseView(e) {
        var html;
        var divHeight = 14;
        var txt = Event.element(e).parentNode.id;
        var img = Event.element(e).id;

        Element.remove(img);

        $(txt).style.height = divHeight;
        //html = $(txt).innerHTML;
        //html = html.replace(/<span>|<\/span>|<pre>|<\/pre>/ig,"");
        //$(txt).innerHTML = html;
        $(txt).style.cursor = "pointer";

        Event.observe(txt, 'click', viewNote);
    }

    function viewNote(e) {
        var txt = Event.element(e).id;
        var html;
        var img = "<img alt='Minimize Display' id='quitImg" + txt.substr(1) + "' data-note-action='collapseNote' style='float:right; cursor:pointer;' src='" + ctx + "/encounter/graphics/triangle_up.gif'>";

        $(txt).style.height = "auto";
        //html = $(txt).innerHTML;
        //$(txt).innerHTML = "<pre>" + html + "<\/pre>";
        $(txt).style.cursor = "text";

        $(txt).insertAdjacentHTML('afterbegin', img);
        Event.stopObserving(txt, 'click', viewNote);
    }
    var showIssue = false;
    var expandedIssues = new Array();
    function toggleIssueChecklist(button) {
        // A fragment replacement creates a closed checklist and a fresh button.
        // The previous editor's global state must not swallow its first click.
        showIssue = button ? button.getAttribute('aria-expanded') !== 'true' : !showIssue;
        ['noteIssues-resolved', 'noteIssues-unresolved'].forEach(function (id) {
            if ($(id)) $(id).style.display = showIssue ? 'block' : 'none';
        });
        if (button) button.setAttribute('aria-expanded', String(showIssue));
        return false;
    }

    function showIssues(e) {

        Event.stop(e);
        Element.toggle('noteIssues');
        showIssue = !showIssue;

        if (showIssue) {
            $("noteIssues").scrollIntoView(false);
            if ($("issueAutocomplete")) { $("issueAutocomplete").focus(); }
        } else {
            $(caseNote).focus();
        }

        return false;

    }

    function showHideIssues(e, issueType) {

        Event.stop(e);
        //Element.toggle('noteIssues');
        if (issueType === "hide" || issueType === "")
            showIssue = false;
        else
            showIssue = true;

        if (showIssue) {
            if (issueType == "noteIssues-unresolved") {
                Element.toggle('noteIssues-unresolved');
                $("noteIssues-unresolved").scrollIntoView(false);
            } else if (issueType == "noteIssues-resolved") {
                Element.toggle('noteIssues-resolved');
                $("noteIssues-resolved").scrollIntoView(false);
            } else if (issueType == "noteIssues") {
                Element.toggle('noteIssues');
                $("noteIssues").scrollIntoView(false);
            }

            if ($("issueAutocomplete")) { $("issueAutocomplete").focus(); }
        } else {
            $(caseNote).focus();
        }

        return false;
    }

    function scrollEncDown() {
        $("noteIssues").scrollIntoView(false);
        var x = document.body.scrollHeight;
        x = x + 99999
        window.scrollTo(0, x);
    }


    function issueIsAssigned() {
        var prefix = "noteIssue";
        var idx = 0;
        var id = prefix + idx;

        while ($(id) != undefined) {
            if ($(id).checked)
                return true;

            ++idx;
            id = prefix + idx;
        }

        return false;
    }

    var filterError;

    function resetInputElements(elements) {
        if (!elements) return;
        // Named form controls can be a single input or a RadioNodeList.
        if (typeof elements.length === 'number' && !elements.tagName) {
            Array.from(elements).forEach(function (element) { element.checked = false; });
        } else {
            elements.checked = false;
        }
    }

    function filter(reset, clearIssues) {
        if (deferNoteSaveUntilIssues(function () { filter(reset, clearIssues); })) return false;
        // A filter reload replaces the editor just like opening another note.
        // Preserve unsaved text and assignments, and honor cancel/save failures.
        if (!changeToView(caseNote, function () { filter(reset, clearIssues); })) return false;
        var url = chartActionUrl("/CaseManagementEntry");
        var params = "ajaxview=ajaxView&fullChart=" + fullChart;
        document.forms["caseManagementEntryForm"].method.value = "edit";
        document.forms["caseManagementEntryForm"].note_edit.value = "new";
        document.forms["caseManagementEntryForm"].noteId.value = "0";
        document.forms["caseManagementEntryForm"].ajax.value = false;
        document.forms["caseManagementEntryForm"].chain.value = "list";

        document.forms["caseManagementViewForm"].method.value = "view";
        document.forms["caseManagementViewForm"].resetFilter.value = reset;

        // Heading clicks clear only issue constraints, after navigation can proceed.
        if (reset || clearIssues) {
            var checkIssue = document.getElementById('check_issue');
            if (checkIssue) checkIssue.value = '';
            resetInputElements(document.forms["caseManagementViewForm"].issues);
        }
        if (reset) {
            resetInputElements(document.forms["caseManagementViewForm"].filter_providers);
            resetInputElements(document.forms["caseManagementViewForm"].filter_roles);
            resetInputElements(document.forms["caseManagementViewForm"].note_sort);
        }

        var caseMgtEntryfrm = document.forms["caseManagementEntryForm"];
        var caseMgtViewfrm = document.forms["caseManagementViewForm"];
        var filterNames = ['filter_providers', 'filter_roles', 'note_sort', 'issues'];
        var selectedFilters = Array.from(caseMgtViewfrm.elements).filter(function (control) {
            return control.checked && filterNames.indexOf(control.name) !== -1;
        }).map(function (control) { return {name: control.name, value: control.value}; });
        var legacyIssueControl = document.getElementById('check_issue');
        var selectedLegacyIssue = legacyIssueControl ? legacyIssueControl.value : '';

        // Serialize caseMgtEntryfrm excluding demographicNo field, this is to avoid duplicate demographicNo
        var clonedForm = caseMgtEntryfrm.cloneNode(true);
        var demoField = clonedForm.demographicNo;
        if (demoField) {
            clonedForm.removeChild(demoField);
        }

        params += "&" + Form.serialize(clonedForm);
        params += "&" + Form.serialize(caseMgtViewfrm);

        CarlosAjax.request(
            url,
            {
                method: 'post',
                postBody: params,
                contentType: 'application/x-www-form-urlencoded',
                evalScripts: true,
                onSuccess: function (request) {
                    if (!chartPanelComplete(request)) return;
                    $("notCPP").update(request.responseText);
                    if (typeof initializeChartNotes === "function") initializeChartNotes($("notCPP"));
                    var replacementEditor = document.forms["caseManagementEntryForm"];
                    if (replacementEditor && replacementEditor !== caseMgtEntryfrm) {
                        lostNoteLock = false;
                    }
                    // The response replaces the form with unchecked controls. Restore the
                    // applied state before the deferred initial note load, including an empty Reset.
                    var refreshedForm = document.forms["caseManagementViewForm"];
                    if (refreshedForm) {
                        Array.from(refreshedForm.elements).forEach(function (control) {
                            if (filterNames.indexOf(control.name) !== -1) {
                                control.checked = selectedFilters.some(function (selected) {
                                    return selected.name === control.name && selected.value === control.value;
                                });
                            }
                        });
                    }
                    var refreshedIssueControl = document.getElementById('check_issue');
                    if (refreshedIssueControl) refreshedIssueControl.value = selectedLegacyIssue;
                },
                onFailure: function (request) {
                    showChartLoadError("notCPP", request.status);
                }
            }
        );
        return false;
    }

// find index of month
    function getMonthIdx(mnth) {
        var idx;
        var tmp;

        for (idx = 0; idx < month.length; ++idx) {
            tmp = month[idx].toLowerCase();

            if (mnth == tmp) {
                return idx;
            }
        }

        // The Edit fragment renders the encounter date with English months whatever the interface
        // language (NoteObservationDate, issue #4711); only the localized calendar writes the
        // month[] labels' language. Both have to be read.
        return ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"].indexOf(mnth);
    }

// make sure observation date is in the past
    var strToday;  // initialized in newCaseManagementView.jsp
    function validDate() {
        var strDate = $("observationDate").value;
        var day = strDate.substring(0, strDate.indexOf("-"));
        var mnth = strDate.substring(strDate.indexOf("-") + 1, strDate.lastIndexOf("-"));
        mnth = mnth.indexOf(".") != -1 ? mnth.substring(0, mnth.indexOf(".")) : mnth;
        mnth = mnth.toLowerCase();
        var mnthIdx = getMonthIdx(mnth);
        // A month this cannot read would become setMonth(-1), December of the year before, and be
        // judged on that. Leave it to the save, which refuses an unreadable date with a message.
        if (mnthIdx < 0) return true;
        var year = strDate.substring(strDate.lastIndexOf("-") + 1, strDate.indexOf(" "));
        var time = strDate.substr(strDate.indexOf(" ") + 1);
        var timeArr = time.split(":");

        var date = new Date();
        date.setMonth(mnthIdx);
        date.setDate(day);
        date.setYear(year);
        date.setHours(timeArr[0]);
        date.setMinutes(timeArr[1]);

        var today = new Date();
        today.setHours(23);
        today.setMinutes(59);

        if (date <= today)
            return true;
        else
            return false;
    }

    var pastObservationDateError;
    var assignObservationDateError;
    var assignIssueError;
    var savingNoteError;
    var noteLockLostError;
    var encTimeError;
    var encMinError;
    var encTimeMandatoryMsg;
    var encTimeMandatory;
    function validateEncounterTimeInputs() {
        var hourEl = document.getElementById("hourOfEncounterTime");
        if (hourEl == null) return true;
        var minEl = document.getElementById("minuteOfEncounterTime");
        var hourRaw = (hourEl.value || "").trim();
        var minRaw = minEl ? (minEl.value || "").trim() : "";
        var nonNegInt = /^\d+$/;
        if ((hourRaw !== "" && !nonNegInt.test(hourRaw)) ||
            (minRaw !== "" && !nonNegInt.test(minRaw))) {
            alert(encTimeError);
            return false;
        }
        var hours = hourRaw === "" ? 0 : parseInt(hourRaw, 10);
        var mins = minRaw === "" ? 0 : parseInt(minRaw, 10);
        if (mins > 59) {
            alert(encMinError);
            return false;
        }
        if (encTimeMandatory && hours === 0 && mins === 0) {
            alert(encTimeMandatoryMsg);
            return false;
        }
        return true;
    }

    /**
     * The other charts a group note was entered in keep their version when it is saved again, because text added since
     * can be about this patient only. Asks whether they show the version being saved now; the answer is for one save.
     */
    function askToReplaceGroupNoteCopies() {
        var issues = document.getElementById("noteIssues");
        var charts = issues && issues.dataset ? Number(issues.dataset.groupNoteCharts) : 0;
        return charts > 0 && confirm(groupNoteReplaceMsg.replace("{0}", charts));
    }

    /** The group window calls this once it has entered the note in `charts` other charts. */
    function groupNoteShared(noteId, charts) {
        var issues = document.getElementById("noteIssues");
        var form = document.forms["caseManagementEntryForm"];
        if (issues && form && String(form.noteId.value) === String(noteId) && /^\d+$/.test(charts)) {
            issues.dataset.groupNoteCharts = charts;
        }
    }

    function ajaxSaveNote(div, noteId, noteTxt, complete, preserveEditor) {

        if (lostNoteLock) {
            alert(noteLockLostError);
            return false;
        }

        if ($("observationDate") != null && $("observationDate").value.length > 0 && !validDate()) {
            alert(pastObservationDateError);
            return false;
        }

        if (typeof validateEncounterTimeInputs === "function" && !validateEncounterTimeInputs()) {
            return false;
        }
        var replaceCopies = askToReplaceGroupNoteCopies();

        document.forms["caseManagementEntryForm"].method.value = 'ajaxsave';

        var idx = 0;
        var issue = "noteIssue" + idx;
        var issueParams = "";
        while ($(issue) != null) {
            issueParams += "&issue" + idx + "=" + $F(issue);
            ++idx;
            issue = "noteIssue" + idx;
        }

        var demoNo = demographicNo;
        var encType = "encTypeSelect" + noteId;
        var caseMgtEntryfrm = document.forms["caseManagementEntryForm"];
        var url = chartActionUrl("/CaseManagementEntry");
        // encodeURIComponent, not encodeURI: encodeURI leaves & = + intact, so a note
        // containing "H&P" or a pasted link with "&cmd=" was cut off at the first "&"
        // on the server (ajaxsave() reads noteTxt, and the rest became stray
        // parameters) and a "+" arrived as a space. This is the save that runs when
        // the clinician opens another note or the new-note icon with unsaved text.
        var params = "nId=" + noteId + issueParams + "&demographicNo=" + demographicNo + "&providerNo=" + providerNo + "&numIssues=" + idx + "&obsDate=" + $F("observationDate") + "&encType=" + encodeURIComponent($F(encType)) + "&noteTxt=" + encodeURIComponent(noteTxt);
        var formParams = new URLSearchParams(Form.serialize(caseMgtEntryfrm));
        var issueList = document.getElementById("noteIssues");
        if (issueList) {
            formParams.delete("renderedIssueIdentity");
            issueList.querySelectorAll('input[name="renderedIssueIdentity"]').forEach(function (identity) {
                formParams.append("renderedIssueIdentity", identity.value);
            });
        }
        params += "&" + formParams.toString();
        if (replaceCopies) params += "&replaceGroupNote=true";
        // A chart refresh may still fail after this save succeeds. Keep the
        // acknowledged revision editable until its replacement chart arrives.
        if (preserveEditor) params += "&preserveEditor=true";

        updatedNoteId = -1;
        clearAutoSaveTimer();
        var restoreControls = beginNoteSwitchSave(true);
        var saveConfirmed = false;
        // Sent once a late release of the note's lock has settled; the controls show the save until then. Refused
        // as a lost lock because of such a release, it is sent once more (retryNoteSaveAfterLockCheck).
        whenNoteLockSettled(noteId, function () { send(false); });

        function lockLost() {
            lostNoteLock = true;
            alert(noteLockLostError);
        }

        function completed(status) {
            restoreControls();
            var succeeded = status >= 200 && status < 300 && saveConfirmed;
            if (!succeeded) {
                if (!lostNoteLock) setTimer();
                if (status >= 200 && status < 300) alert(savingNoteError);
            }
            if (complete) complete(succeeded);
        }

        function send(retried) {
            var lateWhenSent = noteLockReleaseLate(noteId);
            var retrying = false;
            CarlosAjax.request(
                url,
                {
                    method: 'post',
                    postBody: params,
                    onSuccess: function (request) {
                        // A login page or empty HTTP 200 is not a saved note. Validate the
                        // server acknowledgement before replacing any recoverable editor fields.
                        var responseDocument = new DOMParser().parseFromString(request.responseText, "text/html");
                        var issues = responseDocument.getElementById("noteIssues");
                        var savedId = issues ? issues.getAttribute("data-saved-note-id") : null;
                        if (!savedId || !/^[1-9][0-9]*$/.test(savedId)) return;
                        $(div).update(request.responseText);
                        if (typeof initializeNoteIssues === 'function') initializeNoteIssues(noteTxt);
                        saveConfirmed = String(updatedNoteId) === savedId;
                    },
                    onComplete: function (request) {
                        if (!retrying) completed(request.status);
                    },
                    onFailure: function (request) {
                        if (request.status == 409 && request.getResponseHeader?.("X-Carlos-Note-Lock-Lost") === "true") {
                            if (!retried && noteLockRefusalMayBeLateRelease(noteId, lateWhenSent)) {
                                // Nothing was saved. The controls keep showing the save until it is sent again.
                                retrying = true;
                                retryNoteSaveAfterLockCheck(noteId, function () { send(true); }, function () {
                                    lockLost();
                                    completed(request.status);
                                });
                                return;
                            }
                            lockLost();
                        } else if (request.status == 400) {
                            alert(invalidObservationDateError);
                        } else if (request.status == 403) {
                            alert(sessionExpiredError);
                        } else {
                            alert(savingNoteError + " " + request.status);
                        }
                    }
                }
            );
        }

        return true;
    }

    function saveNoteAjax(method, chain) {
        if (lostNoteLock) {
            alert(noteLockLostError);
            return false;
        }
        // Opening/editing a note refreshes its issue fields asynchronously. Save only
        // after both fragments finish, so the form and its issue selection stay intact.
        if (deferNoteSaveUntilIssues(function () { saveNoteAjax(method, chain); })) return false;

        var noteStr;
        noteStr = $F(caseNote);
        /*
    if( noteStr.replace(/^\s+|\s+$/g,"").length == 0 ) {
        alert("Please enter a note before saving");
        return false;
    }
    */

        if ($("observationDate") != undefined && $("observationDate").value.length > 0 && !validDate()) {
            alert(pastObservationDateError);
            return false;
        }

        if (typeof validateEncounterTimeInputs === "function" && !validateEncounterTimeInputs()) {
            return false;
        }
        var replaceCopies = askToReplaceGroupNoteCopies();
        document.forms["caseManagementEntryForm"].method.value = method;
        document.forms["caseManagementEntryForm"].ajax.value = false;
        document.forms["caseManagementEntryForm"].chain.value = chain;
        document.forms["caseManagementEntryForm"].includeIssue.value = "off";

        clearAutoSaveTimer();

        var caseMgtEntryfrm = document.forms["caseManagementEntryForm"];

        var params = Form.serialize(caseMgtEntryfrm);
        params += "&ajaxview=ajaxView&fullChart=" + fullChart;
        if (replaceCopies) params += "&replaceGroupNote=true";

        var url = chartActionUrl("/CaseManagementEntry");

        var restoreControls = beginNoteSwitchSave(true);
        var noteLockConflict = false;
        var noteId = editorNoteId();

        // Sent once a late release of the note's lock has settled; the controls show the save until then. Refused
        // as a lost lock because of such a release, it is sent once more (retryNoteSaveAfterLockCheck).
        whenNoteLockSettled(noteId, function () { send(false); });

        function lockLost() {
            noteLockConflict = true;
            lostNoteLock = true;
            alert(noteLockLostError);
        }

        function completed() {
            restoreControls();
            if (noteLockConflict) showAutosaveStatus("conflict", draftSaveConflictMessage);
        }

        function send(retried) {
            var lateWhenSent = noteLockReleaseLate(noteId);
            var retrying = false;
            CarlosAjax.request(
                url,
                {
                    method: 'post',
                    postBody: params,
                    evalScripts: true,
                    onSuccess: function (request) {
                        if (!saveAnsweredByAction(request, url)) {
                            // Not saved: keep the editor and its text in place.
                            alertSessionEndedNotSaved();
                            setTimer();
                            return;
                        }
                        if (!chartPanelComplete(request)) {
                            // Keep the existing editor protected as on a failed chart reload.
                            setTimer();
                            return;
                        }
                        destroyNoteIssueAutocomplete();
                        $("notCPP").update(request.responseText);
                        if (typeof initializeChartNotes === "function") initializeChartNotes($("notCPP"));
                        var qc = $("quickChart");
                        if (fullChart == "true") {
                            if (qc) { qc.textContent = quickChartMsg; }
                        } else {
                            if (qc) { qc.textContent = fullChartMsg; }
                        }
                    },
                    onFailure: function (request) {
                        // Keep the draft on any refusal. Stop autosave only when the action confirms loss of the lock.
                        if (request.status == 409 && request.getResponseHeader?.("X-Carlos-Note-Lock-Lost") === "true") {
                            if (!retried && noteLockRefusalMayBeLateRelease(noteId, lateWhenSent)) {
                                // Nothing was saved. The controls keep showing the save until it is sent again.
                                retrying = true;
                                retryNoteSaveAfterLockCheck(noteId, function () { send(true); }, function () {
                                    lockLost();
                                    completed();
                                });
                                return;
                            }
                            lockLost();
                        } else {
                            if (request.status == 401) alertSessionEndedNotSaved();
                            else alert(request.status == 400 ? invalidObservationDateError : savingNoteError + " " + request.status);
                            setTimer();
                        }
                    },
                    onComplete: function () {
                        if (!retrying) completed();
                    }
                }
            );
        }
        return false;
    }
    function savePage(method, chain, click) {
        // Keep Sign, Verify and Bill with this particular click. Validation can reject
        // it, or a plain Save can replace it while the note's issues are refreshing.
        var form = document.forms["caseManagementEntryForm"];
        var editor = document.getElementById(caseNote);
        if (!click && editor) click = {editor: editor, text: editor.value, intent: noteSignIntent(form)};
        resetNoteSignIntent(form);
        if (lostNoteLock) {
            alert(noteLockLostError);
            return false;
        }
        // Opening/editing a note refreshes its issue fields asynchronously. Save only
        // after both fragments finish, so the form and its issue selection stay intact.
        if (!click || click.editor !== editor || click.text !== editor.value) {
            alert(noteChangedDuringSignMessage);
            return false;
        }
        if (deferNoteSaveUntilIssues(function () { savePage(method, chain, click); })) return false;

        if ($("observationDate") != undefined && $("observationDate").value.length > 0 && !validDate()) {
            alert(pastObservationDateError);
            return false;
        }

        if (typeof validateEncounterTimeInputs === "function" && !validateEncounterTimeInputs()) {
            return false;
        }

        var replaceCopies = askToReplaceGroupNoteCopies();

        // While the sign-in check runs, autosave is paused and the note's controls are held
        // (the saving status shows, and Save, Sign and Bill wait), so the submission carries
        // the note as it was when Sign & Save was chosen and no other save starts meanwhile.
        clearAutoSaveTimer();
        var restoreControls = beginNoteSwitchSave(true);
        noteSignPreflightPending = true;
        // The check, and the submission, wait until a late release of the note's lock has settled.
        whenNoteLockSettled(editorNoteId(), function () {
            whenStillSignedIn(function () {
                // A disabled control is left out of a form submission: restore them first. A key
                // press during the check (Ctrl+B) may have changed Sign, Verify or Bill; submit the
                // choices made when Sign & Save was chosen.
                restoreControls();
                if (releaseHeldNoteInsertions() > 0 || document.getElementById(caseNote) !== click.editor || click.editor.value !== click.text) {
                    // Text arrived during the check and is in the note now. The user has not seen
                    // it, so nothing is signed: they review the note and choose Sign & Save again.
                    resetNoteSignIntent(form);
                    setTimer();
                    alert(noteChangedDuringSignMessage);
                    return;
                }
                applyNoteSignIntent(form, click.intent);
                // The answer is in the form for this submission only: an autosave or a later save must not repeat it.
                var answer = null;
                if (replaceCopies) {
                    answer = document.createElement("input");
                    answer.type = "hidden";
                    answer.name = "replaceGroupNote";
                    answer.value = "true";
                    form.appendChild(answer);
                }
                submitNotePage(method, chain);
                if (answer) form.removeChild(answer);
            }, function (reason) {
                restoreControls();
                releaseHeldNoteInsertions();
                // A later plain Save must not sign, verify or bill the note.
                resetNoteSignIntent(form);
                setTimer();
                if (reason === FACILITY_SELECTION_PENDING) alertFacilitySelectionPendingNotSaved();
                else alertSessionEndedNotSaved();
            });
        });
        return false;
    }

    // Sign, Verify and Bill set these hidden fields before Sign & Save; put back their
    // defaults when that save does not happen.
    var NOTE_SIGN_FIELDS = {sign: "off", verify: "off", toBill: "false"};
    function noteSignField(form, name) {
        var control = form && form.elements ? form.elements[name] : null;
        return control && control.type === "hidden" ? control : null;
    }
    function noteSignIntent(form) {
        var intent = {};
        Object.keys(NOTE_SIGN_FIELDS).forEach(function (name) {
            var control = noteSignField(form, name);
            if (control) intent[name] = control.value;
        });
        return intent;
    }
    function applyNoteSignIntent(form, intent) {
        Object.keys(intent).forEach(function (name) {
            var control = noteSignField(form, name);
            if (control) control.value = intent[name];
        });
    }
    function resetNoteSignIntent(form) {
        applyNoteSignIntent(form, NOTE_SIGN_FIELDS);
    }

    function submitNotePage(method, chain) {
        document.forms["caseManagementEntryForm"].method.value = method;
        document.forms["caseManagementEntryForm"].ajax.value = false;
        document.forms["caseManagementEntryForm"].chain.value = chain;
        document.forms["caseManagementEntryForm"].includeIssue.value = "off";

        document.forms["caseManagementViewForm"].method.value = method;

        var caseMgtEntryfrm = document.forms["caseManagementEntryForm"];

        clearAutoSaveTimer();

        if (method == "saveAndExit") {
            needToReleaseLock = false;
            var releaseEditor = caseMgtEntryfrm.elements && caseMgtEntryfrm.elements.releaseEditor;
            if (releaseEditor) releaseEditor.value = String(!chartWindowIsOpen());
        } else {
            needToReleaseLock = true;
        }

        origCaseNote = $F(caseNote);
        departingNote = {editor: $(caseNote), text: origCaseNote};
        caseMgtEntryfrm.submit();

        // A note add-on runs only if its page registered it here by name. The attribute used to be
        // eval()'d, which let any markup reaching the note page name code to run; nothing in CARLOS
        // renders span[note_addon], so add-ons must register in CARLOS_NOTE_ADDON_HANDLERS.
        var noteAddonHandlers = window.CARLOS_NOTE_ADDON_HANDLERS || {};
        jQuery("span[note_addon]").each(function (i) {
            var func = jQuery(this).attr('note_addon');
            if (func && Object.prototype.hasOwnProperty.call(noteAddonHandlers, func)
                    && typeof noteAddonHandlers[func] === 'function') {
                noteAddonHandlers[func]();
            }
        });


        jQuery("[submit_addon]").each(function () {
                jQuery("#" + jQuery(this).attr('submit_addon')).click();
            }
        );
    }

    var changeIssueMsg;
    function changeDiagnosis(issueId) {
        document.forms['caseManagementEntryForm'].elements.changeDiagnosisIssueId.value = issueId;
        var button = document.getElementById('asgnIssues');
        if (button) {
            button.value = changeIssueMsg;
            button.setAttribute('data-issue-method', 'ajaxChangeDiagnosis');
        }
        if ($("issueAutocomplete")) $("issueAutocomplete").focus();
        return false;
    }

    function changeDiagnosisResolved(issueId) {
        return changeDiagnosis(issueId);
    }

    function changeDiagnosisUnresolved(issueId) {
        return changeDiagnosis(issueId);
    }

    var closeWithoutSaveMsg;
    var departingNote = null;
    /**
     * The encounter window: the ChartSpace page when the chart is in its notes frame (#4349), and
     * this window otherwise, including where no distinct top window is reachable.
     */
    function encounterWindow() {
        var top = window.top;
        return top && top !== window ? top : window;
    }

    // Exit and ChartSpace navigation both discard this editor. Keep autosave running
    // if the provider stays, including when a save or incoming text is still pending.
    function prepareToLeaveEncounter() {
        if (noteSaveAwaitingConfirmation || heldNoteInsertions.length) {
            alert(noteSavingMessage);
            return false;
        }
        var editor = $(caseNote);
        var observationDate = $("observationDate");
        // Losing write authority never makes unsaved note changes safe to discard.
        var unsaved = (editor && origCaseNote !== editor.value)
                || (observationDate && origObservationDate !== observationDate.value) || noteIssuesChanged;
        if (unsaved && !confirm(closeWithoutSaveMsg)) return false;
        clearAutoSaveTimer();
        return true;
    }

    function closeEnc(e) {
        Event.stop(e);
        if (prepareToLeaveEncounter()) {
            var editor = $(caseNote);
            departingNote = editor && {editor: editor, text: editor.value};
            encounterWindow().close();
        }
        return false;
    }

    // Text typed for an older version of a note is shown beside the editor (outdatedDraft.jspf)
    // until the provider discards it. It leaves the page only once the server has answered.
    function discardOutdatedDraft(button) {
        if (!confirm(button.dataset.confirm)) return false;
        var url = chartActionUrl("/CaseManagementEntry");
        function stillKept() {
            button.disabled = false;
            alert(button.dataset.failed);
        }
        button.disabled = true;
        CarlosAjax.request(url, {
            method: 'post',
            postBody: "method=cancel&demographicNo=" + encodeURIComponent(demographicNo)
                + "&encounterDraftId=" + encodeURIComponent(button.dataset.draftId),
            onSuccess: function (response) {
                if (!saveAnsweredByAction(response, url)) return stillKept();
                button.closest('[data-outdated-draft]').remove();
            },
            onFailure: stillKept
        });
        return false;
    }

    // Bind each newly rendered editor once. AJAX replaces the note controls, while
    // the CPP dialog keeps its own form throughout the chart's lifetime.
    var disposeNoteIssueSearch = null;
    function destroyNoteIssueAutocomplete() {
        if (disposeNoteIssueSearch) {
            disposeNoteIssueSearch();
            disposeNoteIssueSearch = null;
        }
    }

    function initializeIssueAutocomplete(root) {
        jQuery(root).find('.issueAutocomplete').each(function () {
            var input = this;
            var form = input.form;
            if (!form || (form.name !== 'caseManagementEntryForm' && form.id !== 'frmIssueNotes')) return;
            var search = jQuery(input);
            if (search.autocomplete('instance')) return;
            if (form.name === 'caseManagementEntryForm') {
                destroyNoteIssueAutocomplete();
                input.disabled = issueUpdatesPending > 0;
                var assign = document.getElementById('asgnIssues');
                if (assign) assign.disabled = input.disabled;
                form.elements.newIssueId.value = '';
                form.elements.newIssueName.value = '';
                submitIssues = false;
            }
            var pendingSearch;
            var disposed = false;
            search.autocomplete({
                source: function (request, response) {
                    if (pendingSearch) pendingSearch.abort();
                    pendingSearch = jQuery.ajax({
                        url: chartActionUrl('/CaseManagementEntry'),
                        method: 'GET',
                        dataType: 'json',
                        data: {method: 'issueList', demographicNo: demographicNo,
                            providerNo: providerNo, term: request.term}
                    }).done(function (data) {
                        if (disposed || input.isConnected === false) return;
                        if (!Array.isArray(data)) {
                            response([]);
                            return;
                        }
                        response(jQuery.map(data, function (item) {
                            if (!item || typeof item.description !== 'string') return null;
                            var description = item.description.trim();
                            return {label: description + ' (' + item.code + ')',
                                value: description, id: item.id};
                        }));
                    }).fail(function () { if (!disposed) response([]); });
                },
                delay: 100,
                minLength: 3,
                select: function (event, ui) {
                    if (form.id === 'frmIssueNotes') {
                        addIssue2CPP(input, {id: ui.item.id, textContent: ui.item.value});
                    } else {
                        saveIssueId(input, {id: ui.item.id, textContent: ui.item.value});
                    }
                    return false;
                }
            });
            if (form.name === 'caseManagementEntryForm') {
                disposeNoteIssueSearch = function () {
                    disposed = true;
                    if (pendingSearch) pendingSearch.abort();
                    search.autocomplete('destroy');
                    search.off('.issueSelection');
                };
            }
            search.on('input.issueSelection', function () {
                if (form.name === 'caseManagementEntryForm') {
                    form.elements.newIssueId.value = '';
                    form.elements.newIssueName.value = '';
                    submitIssues = false;
                }
            });
        });
    }

    function addIssue2CPP(txtField, listItem) {
        var form = txtField.form;
        var nodeId = String(listItem.id);
        if (!form || form.id !== 'frmIssueNotes' || !/^[1-9]\d*$/.test(nodeId)) return;
        var list = form.querySelector('#issueIdList');
        if (!list) return;
        var existing = Array.from(form.querySelectorAll('input[name="issue_id"]')).find(function (input) {
            return input.value === nodeId;
        });
        if (existing) {
            existing.checked = true;
        } else {
            var node = document.createElement('li');
            var label = document.createElement('label');
            var checkbox = document.createElement('input');
            checkbox.type = 'checkbox';
            checkbox.name = 'issue_id';
            checkbox.value = nodeId;
            checkbox.checked = true;
            label.appendChild(checkbox);
            label.appendChild(document.createTextNode(listItem.textContent));
            node.appendChild(label);
            list.appendChild(node);
        }
        txtField.value = '';
        form.elements.issueChange.value = 'true';
    }

    function saveIssueId(txtField, listItem) {
        var form = txtField.form;
        var id = String(listItem.id);
        if (!form || form.name !== 'caseManagementEntryForm' || !/^[1-9]\d*$/.test(id)) return;
        form.elements.newIssueId.value = id;
        form.elements.newIssueName.value = listItem.textContent;
        txtField.value = listItem.textContent;
        submitIssues = true;
    }

    function assignNoteIssue(event) {
        var issues = document.getElementById('noteIssues');
        var button = document.getElementById('asgnIssues');
        var signature = issues ? issues.closest('.sig') : null;
        if (!signature || !button) return false;
        return updateIssues(event, button.getAttribute('data-issue-method') || 'makeIssue', signature.id);
    }

    var pickIssueMsg;
    var assignIssueMsg;
    function updateIssues(event, method, div) {
        Event.stop(event);
        var form = document.forms['caseManagementEntryForm'];
        var search = form.querySelector('#issueAutocomplete');
        if (!search || !/^[1-9]\d*$/.test(form.elements.newIssueId.value)
                || search.value !== form.elements.newIssueName.value) {
            alert(pickIssueMsg);
            return false;
        }
        // Repeated clicks must not race two replacements of the same issue fragment.
        if (issueUpdatesPending > 0) return false;
        noteIssuesChanged = true;
        ajaxUpdateIssues(method, div);
        submitIssues = false;
        return false;
    }
    var ajaxRequest;
    var updateIssueError;
    var issueSidebarRefreshError;
    var issueSaveError;
    var cppSaveError;
    var cppDateError = chartSettings.cppDateErrorText;
    var noteFieldsLoadError = chartSettings.noteFieldsLoadErrorText;
    var groupNoteReplaceMsg = chartSettings.groupNoteReplaceText;
    var chartLoadError;
    var issueUpdatesPending = 0;
    var issueUpdateFailed = false;
    var issueRefreshQueue = [];
    var issueRefreshPending = false;
    var pendingIssueDeletes = new Set();
    // The signature ids an open editor had before an issue deletion saved its note, each with its next id.
    var renamedNoteSignatures = new Map();
    var queuedNoteSave = null;
    var noteSwitchSavePending = false;
    var noteSaveAwaitingConfirmation = false;
    var noteSavingMessage = chartSettings.noteSavingLabel;
    var noteChangedDuringSignMessage = chartSettings.noteChangedDuringSignLabel;
    var sessionEndedNotSavedError = chartSettings.sessionEndedNotSavedText;
    var facilitySelectionPendingNotSavedError = chartSettings.facilitySelectionPendingNotSavedText;

    // A save counts only when the save action itself answered (#5868). Once the sign-in
    // has ended (the inactivity limit, or a facility still to be chosen), the login filter
    // redirects every request, AJAX included, and the browser follows that redirect to the
    // sign-in page as an ordinary HTTP 200. That page must never be taken for a saved note
    // or CPP item, or put in place of the text the clinician typed.
    function saveAnsweredByAction(response, requestUrl) {
        if (!(response.status >= 200 && response.status < 300)) return false;
        if (!response.responseURL) return true;
        try {
            var expected = new URL(requestUrl, window.location.href);
            var actual = new URL(response.responseURL, window.location.href);
            return actual.origin === expected.origin && actual.pathname === expected.pathname;
        } catch (invalidUrl) {
            return false;
        }
    }

    function alertSessionEndedNotSaved() {
        alert(sessionEndedNotSavedError || savingNoteError);
    }

    // The sign-in is live but still has to choose a facility: say that, not that it expired.
    function alertFacilitySelectionPendingNotSaved() {
        alert(facilitySelectionPendingNotSavedError || sessionEndedNotSavedError || savingNoteError);
    }

    // Sign and Save leaves the chart with a full form submission, so a sign-in page in
    // its place would discard the note before any script could notice. Ask the session
    // heartbeat first without following a redirect: a redirect, a 401/403,
    // {"valid":false} (the inactivity limit ended the sign-in) or
    // {"facilitySelectionPending":true} (a sign-in still choosing its facility) means the
    // submission would not be saved, and the note stays on screen. Any other outcome,
    // including no answer within the time limit, submits as before, so an unreachable
    // heartbeat never blocks a save. autoRefresh
    // keeps this check from counting as activity; the submission itself does. If the
    // limit passes in the moment between this answer and the submission, the submission
    // is redirected as before and only the autosave draft keeps the text.
    var SIGN_IN_CHECK_TIMEOUT_MS = 8000;
    var FACILITY_SELECTION_PENDING = "facilitySelectionPending";
    function whenStillSignedIn(proceed, refuse) {
        var settled = false;
        var timer = null;
        // Exactly one of proceed or refuse runs, whichever way the check ends; both
        // release the held controls and autosave.
        // signedIn is true to submit; otherwise refuse is told why ("facilitySelectionPending"
        // for a live sign-in still choosing a facility, "signedOut" for anything else), so the
        // message does not tell a signed-in user that their session has expired.
        function settle(signedIn) {
            if (settled) return;
            settled = true;
            if (timer) clearTimeout(timer);
            if (signedIn === true) proceed();
            else refuse(signedIn === FACILITY_SELECTION_PENDING ? FACILITY_SELECTION_PENDING : "signedOut");
        }
        if (typeof fetch !== "function") {
            settle(true);
            return;
        }
        var controller = typeof AbortController === "function" ? new AbortController() : null;
        timer = setTimeout(function () {
            if (controller) controller.abort();
            settle(true);
        }, SIGN_IN_CHECK_TIMEOUT_MS);
        async function checkSignIn() {
            let result = true;
            try {
                const response = await fetch(ctx + "/status/SessionHeartbeat?autoRefresh=true",
                        {credentials: "same-origin", redirect: "manual", cache: "no-store",
                            signal: controller ? controller.signal : undefined});
                if (response.type === "opaqueredirect" || response.status === 401 || response.status === 403) {
                    result = false;
                } else if (response.ok) {
                    const state = await response.json();
                    if (state?.valid === false) result = false;
                    // A signed-in session still choosing a facility is redirected on every
                    // route but this one, so the submission would be lost as well.
                    else if (state?.facilitySelectionPending === true) result = FACILITY_SELECTION_PENDING;
                }
            } catch {
                // Without a usable heartbeat answer, let the save action decide.
                result = true;
            }
            settle(result);
        }
        checkSignIn().catch(function () {
            // A callback failed after the decision. Never attempt a second submission.
            alert(savingNoteError);
        });
    }

    function beginNoteSwitchSave(protectNoteOnClose) {
        noteSwitchSavePending = true;
        var form = document.forms["caseManagementEntryForm"];
        // The first chart load runs before the note form has been rendered.
        if (!form) return function () { noteSwitchSavePending = false; };
        noteSaveAwaitingConfirmation = Boolean(protectNoteOnClose);
        // The toolbar's Save, Sign & Save, Sign, Bill and Attach are <input type="image">,
        // which form.elements leaves out: hold them too.
        var images = form.querySelectorAll ? Array.from(form.querySelectorAll('input[type="image"]')) : [];
        var controls = Array.from(form.elements).concat(images).map(function (control) {
            var disabled = control.disabled;
            control.disabled = true;
            return {control: control, disabled: disabled};
        });
        var status = $("autosaveTime");
        var previousStatus = status ? status.textContent : "";
        if (status) status.textContent = noteSavingMessage;
        form.setAttribute("aria-busy", "true");
        return function () {
            noteSwitchSavePending = false;
            noteSaveAwaitingConfirmation = false;
            controls.forEach(function (entry) { entry.control.disabled = entry.disabled; });
            if (status) status.textContent = previousStatus;
            form.removeAttribute("aria-busy");
        };
    }

    function deferNoteSaveUntilIssues(save) {
        if (noteSwitchSavePending) {
            alert(noteSavingMessage);
            return true;
        }
        if (issueUpdatesPending > 0) {
            // Keep one action, honoring the latest Save, Sign & Save, or navigation choice.
            queuedNoteSave = {editor: caseNote, save: save};
            return true;
        }
        if (issueUpdateFailed) {
            // Reconcile an uncertain/refused issue update with the server before
            // honoring this new Save/Sign/navigation intent. Never resurrect the
            // intent dropped by the failed operation.
            var editor = $(caseNote);
            if (!editor || !editor.parentNode) {
                alert(issueSaveError);
                return true;
            }
            queuedNoteSave = {editor: caseNote, save: save};
            ajaxUpdateIssues('edit', 'sig' + editor.parentNode.id.substr(1), true, null, issueSaveError);
            return true;
        }
        return false;
    }

    /**
     * Loads the date, encounter type and issues of the open note again when their request failed. The same request opens
     * the note on the server, which refuses every draft of a note it has not opened.
     */
    function reloadMissingNoteFields() {
        var editor = $(caseNote);
        // A request that is still waited for opens the note when the server gets to it.
        if (!issueUpdateFailed || issueUpdatesPending > 0 || !editor || !editor.parentNode) return;
        ajaxUpdateIssues('edit', 'sig' + editor.parentNode.id.substr(1), true, null, issueSaveError, null, true);
    }

    function setNoteIssueControlsBusy(busy) {
        if ($("issueAutocomplete")) $("issueAutocomplete").disabled = busy;
        if ($("asgnIssues")) $("asgnIssues").disabled = busy;
    }

    function finishIssueUpdate(succeeded) {
        issueUpdateFailed = issueUpdateFailed || !succeeded;
        issueUpdatesPending -= 1;
        setNoteIssueControlsBusy(issueUpdatesPending > 0);
        if (issueUpdatesPending === 0 && queuedNoteSave != null) {
            var queued = queuedNoteSave;
            queuedNoteSave = null;
            if (!issueUpdateFailed) {
                if (queued.editor === caseNote) queued.save();
                else alert(savingNoteError);
            }
        }
    }

    function beginIssueUpdate() {
        if (issueUpdatesPending === 0) issueUpdateFailed = false;
        issueUpdatesPending += 1;
        setNoteIssueControlsBusy(true);
        var finished = false;
        return function (succeeded) {
            if (finished) return;
            finished = true;
            finishIssueUpdate(succeeded);
        };
    }

    function runNextIssueRefresh() {
        if (issueRefreshPending || issueRefreshQueue.length === 0) return;
        issueRefreshPending = true;
        issueRefreshQueue.shift()();
    }

    function queueIssueMutation(method, control) {
        var row = control.closest('td');
        var checkbox = row.querySelector('input[type="checkbox"][data-issue-id]');
        var id = checkbox.getAttribute('data-issue-id');
        if (pendingIssueDeletes.has(id)) return false;

        var mutation = new URLSearchParams({caseIssueId: id});
        if (method === 'issueChange') {
            var flag = control.name.slice(control.name.lastIndexOf('.') + 1);
            mutation.set('issue' + flag.charAt(0).toUpperCase() + flag.slice(1), control.value);
        } else {
            removeIssue(row.querySelector('[id^="noteIssueDetails"]').id);
        }
        return ajaxUpdateIssues(method, control.closest('.sig').id, null, null, null, mutation);
    }

    // The editor's issue ticks and encounter fields, by control.
    function noteIssueChoices(form) {
        return {
            fields: Array.from(form.querySelectorAll(
                '.encTypeCombo, input[id$="_combo"], #observationDate, #hourOfEncounterTime, #minuteOfEncounterTime'
            )).map(function (control) { return {id: control.id, value: control.value}; }),
            issues: Array.from(form.querySelectorAll('input[type="checkbox"][data-issue-id]')).map(function (checkbox) {
                return [checkbox.getAttribute('data-issue-id'), checkbox.checked];
            })
        };
    }

    // quiet: the draft timer asks, and the user has been told that the fields are missing.
    function ajaxUpdateIssues(method, div, preserveSelections, complete, failureMessage, mutation, quiet) {
        // Mutations refresh the current editor; opening a different note must not
        // inherit the previous note's selections. Explicit edit refreshes opt in.
        if (preserveSelections == null) preserveSelections = method !== 'edit';
        failureMessage = failureMessage || updateIssueError;
        function reportFailure(message) {
            // A Save or another note that waits for this request goes no further, so its user is always told.
            if (!quiet || queuedNoteSave) alert(message);
        }
        if (noteSwitchSavePending) {
            if (complete) complete(false);
            alert(noteSavingMessage);
            return false;
        }
        complete = complete || beginIssueUpdate();
        // Status changes run in click order. Once deletion is queued, further
        // status or delete clicks for that issue cannot affect its final state.
        var deletedId = method === 'issueDelete' && mutation ? mutation.get('caseIssueId') : null;
        if (deletedId) pendingIssueDeletes.add(deletedId);
        // Serialize whole refresh pairs. An older editor-load response must not
        // replace the CPP-created issue fields after this refresh has installed them.
        issueRefreshQueue.push(function () {
            while (renamedNoteSignatures.has(div)) div = renamedNoteSignatures.get(div);
            var finished = false;
            var autosavePaused = false;
            function resumeAutosave() {
                if (!autosavePaused) return;
                autosavePaused = false;
                if (lostNoteLock) return;
                clearTimeout(autoSaveTimer);
                setTimer();
            }
            function refreshed(succeeded) {
                if (finished) return;
                finished = true;
                // Before a waiting Save starts, because that save stops autosave itself.
                resumeAutosave();
                issueRefreshPending = false;
                if (deletedId) pendingIssueDeletes.delete(deletedId);
                try { complete(succeeded); }
                finally { runNextIssueRefresh(); }
            }
            try {
                var frm = document.forms["caseManagementEntryForm"];
                frm.method.value = method;
                frm.ajax.value = true;

                var url = chartActionUrl("/CaseManagementEntry");
                var p = Form.serialize(frm);
                // Read editor fields from the refreshed form, but submit the
                // issue identity and status the clinician chose before it changed.
                if (mutation) p += '&' + mutation.toString();
                var assignedIssue = (method === 'makeIssue' || method === 'issueAdd') && frm.elements && frm.elements.newIssueId
                    ? String(frm.elements.newIssueId.value) : '';
                if (preserveSelections && method === 'edit') p += '&preserveIssueEditor=true&forceNote=true';
                var submitted;
                if (deletedId) {
                    // A deletion also saves the note as it is now. Its editor stays open on the saved
                    // revision, and a draft for the revision before that one would be refused.
                    p += '&preserveEditor=true';
                    submitted = noteIssueChoices(frm);
                    submitted.text = $F(caseNote);
                    clearAutoSaveTimer();
                    autosavePaused = true;
                }
                var selectedIssues;
                var editorFields;
                var originalDate;
                var issuesChanged;
                var captured = true;
                ajaxRequest = CarlosAjax.updater({success: div}, url, {
                    evalScripts: false, postBody: p,
                    // The updater calls onSuccess before replacing the fragment. Capture
                    // the latest unsaved choices by patient-issue id, since edit rebuilds
                    // the checklist from the persisted note and may reorder its indexes.
                    onSuccess: function (request) {
                        if (method === 'edit' && !preserveSelections && frm.elements?.encounterDraftId) {
                            var typedMeanwhile = acknowledgedDrafts.get($(caseNote));
                            if (typedMeanwhile) {
                                // Text typed before this answer came is stored already and stays this editor's draft.
                                // It is sent once more: opening a new note can clear the patient's draft on the
                                // server, and the line that shows a stored draft comes with this answer.
                                typedMeanwhile.needsRetry = true;
                            } else {
                                advanceDraftEditor(frm);
                                var draftId = request?.getResponseHeader?.('X-Carlos-Encounter-Draft-Id');
                                frm.elements.encounterDraftId.value = /^[1-9]\d*$/.test(draftId || '') ? draftId : '';
                            }
                        }
                        if (!preserveSelections) return;
                        try {
                            // Without the fields, the remembered date is still that of the note open before.
                            originalDate = $("observationDate") ? origObservationDate : undefined;
                            issuesChanged = noteIssuesChanged;
                            var choices = noteIssueChoices(frm);
                            editorFields = choices.fields;
                            selectedIssues = new Map(choices.issues);
                        } catch (e) {
                            captured = false;
                            reportFailure(failureMessage);
                        }
                    },
                    // onComplete runs after the updater installs the new issue fields.
                    onComplete: function (response) {
                        try {
                            // A sign-in page is answered with 200 too, and brings none of the note's fields.
                            var fieldsLoaded = method !== 'edit' || !!$("observationDate");
                            if (captured && fieldsLoaded && response.updateSucceeded === true && response.status >= 200 && response.status < 300) {
                                var openedEditor = caseNote;
                                if (typeof initializeNoteIssues === 'function') initializeNoteIssues();
                                if (submitted && caseNote !== openedEditor) {
                                    // Only what was sent is saved. Whatever was typed or chosen since then
                                    // is carried to the renamed editor as a change that is still unsaved.
                                    var openedId = openedEditor.replace('caseNote_note', '');
                                    var savedId = caseNote.replace('caseNote_note', '');
                                    renamedNoteSignatures.set(div, 'sig' + savedId);
                                    if (queuedNoteSave && queuedNoteSave.editor === openedEditor) queuedNoteSave.editor = caseNote;
                                    origCaseNote = submitted.text;
                                    issuesChanged = JSON.stringify([editorFields, Array.from(selectedIssues)])
                                        !== JSON.stringify([submitted.fields, submitted.issues]);
                                    originalDate = submitted.fields.filter(function (field) { return field.id === 'observationDate'; })
                                        .map(function (field) { return field.value; })[0];
                                    editorFields.forEach(function (field) {
                                        field.id = field.id.replace('encTypeSelect' + openedId, 'encTypeSelect' + savedId);
                                    });
                                }
                                if (selectedIssues) {
                                    frm.querySelectorAll('input[type="checkbox"][data-issue-id]').forEach(function (checkbox) {
                                        var id = checkbox.getAttribute('data-issue-id');
                                        // Assign explicitly selects its target. Retain the server's
                                        // result for that catalog issue and preserve all other ticks.
                                        if (selectedIssues.has(id) && !(assignedIssue
                                                && checkbox.getAttribute('data-catalog-issue-id') === assignedIssue)) {
                                            checkbox.checked = selectedIssues.get(id);
                                        }
                                    });
                                }
                                if (editorFields) {
                                    editorFields.forEach(function (field) {
                                        var control = $(field.id);
                                        if (!control) return;
                                        // Custom encounter types need their option retained as well.
                                        if (control.tagName === 'SELECT' && !Array.from(control.options).some(function (option) { return option.value === field.value; })) {
                                            var option = document.createElement('option');
                                            option.value = field.value;
                                            option.text = field.value;
                                            control.add(option);
                                        }
                                        control.value = field.value;
                                    });
                                    if (originalDate !== undefined) origObservationDate = originalDate;
                                    noteIssuesChanged = issuesChanged;
                                }
                                // The editor is on the saved revision. The side panels load without a time limit.
                                resumeAutosave();
                                onIssueUpdate(refreshed);
                            } else {
                                if (captured && response.status >= 200 && response.status < 300) reportFailure(failureMessage);
                                refreshed(false);
                            }
                        } catch (e) {
                            reportFailure(failureMessage);
                            refreshed(false);
                        }
                    },
                    onFailure: function (response) {
                        reportFailure(response.status + " " + failureMessage);
                    }
                });
            } catch (e) {
                reportFailure(failureMessage);
                refreshed(false);
            }
        });
        runNextIssueRefresh();

        return false;
    }

    function onIssueUpdate(complete) {
        if ($("issueAutocomplete")) $("issueAutocomplete").value = "";
        if ($("newIssueId")) $("newIssueId").value = "";
        if ($("newIssueName")) $("newIssueName").value = "";

        // Each response contains a whole module. Optional hidden modules have no
        // DOM target and require no presentation refresh; clinical issue fields
        // have already been refreshed by ajaxUpdateIssues before reaching here.
        var modules = ['unresolvedIssues', 'resolvedIssues'].filter(function (id) { return !!$(id); });
        if (!demographicNo || !modules.length) { complete(true); return; }
        var pending = modules.length;
        var succeeded = true;
        modules.forEach(function (id) {
            var action = id === 'resolvedIssues' ? 'displayResolvedIssues' : 'displayIssues';
            var module = $(id);
            var stored = module.querySelector ? module.querySelector('input[name="reloadUrl"]') : null;
            var colour = typeof Colour === 'undefined' ? '' : Colour[id];
            var baseUrl = stored && stored.value ? stored.value : ctx + "/encounter/" + action + "?hC=" + encodeURIComponent(colour || '');
            var reloadUrl = baseUrl + (baseUrl.indexOf('?') < 0 ? '?' : '&')
                + 'demographicNo=' + encodeURIComponent(demographicNo) + '&cmd=' + id
                + '&numToDisplay=6&reloadURL=' + encodeURIComponent(baseUrl);
            loadDiv(id, reloadUrl, 0, function (ok) {
                succeeded = succeeded && ok;
                if (--pending === 0) {
                    if (!succeeded) alert(issueSidebarRefreshError);
                    // The editor's clinical fields were confirmed before these
                    // optional presentation requests. A sidebar failure must not
                    // poison Save/Sign or discard a queued save.
                    complete(true);
                }
            });
        });
    }

    function submitIssue(event) {
        var keyCode = event.keyCode ? event.keyCode : event.which ? event.which : event.charCode;
        if (keyCode === 13) {
            if (submitIssues && $("asgnIssues")) {
                $("asgnIssues").click();
            }
            return false;
        }
    }



    function showFilter() {
        var panel = document.getElementById('filter');
        var toggle = document.getElementById('notesFilterToggle');
        if (!panel || !toggle) return false;
        var showing = panel.style.display === 'none';
        panel.style.display = showing ? 'block' : 'none';
        toggle.setAttribute('aria-expanded', String(showing));
        return false;
    }

    /*
     * Calculators drop-down beside Filter (ChartNotes.jsp). The notes panel is re-rendered by
     * script, so the menu is looked up on every call rather than cached, and the document-level
     * listeners below are registered once from here instead of in the panel's markup.
     */
    function setChartCalculatorsOpen(open) {
        var menu = document.getElementById('chartCalculatorsMenu');
        var toggle = document.getElementById('chartCalculatorsToggle');
        if (!menu || !toggle) return;
        if (open) bindChartCalculatorsListeners();
        menu.hidden = !open;
        toggle.setAttribute('aria-expanded', String(open));
        if (open) {
            var first = menu.querySelector('[role="menuitem"]');
            if (first) first.focus();
        }
    }

    function toggleChartCalculators() {
        var menu = document.getElementById('chartCalculatorsMenu');
        if (menu) setChartCalculatorsOpen(menu.hidden);
        return false;
    }

    // CARLOS's own calculators are opened from the chart window itself, so "paste to note" finds
    // this chart through window.opener. An outside site has nothing to paste and gets no handle
    // on the chart, with which its page could navigate the chart away. The application's
    // Cross-Origin-Opener-Policy already cuts that link, but browsers honour that header only on
    // HTTPS, so the popup is also opened with noopener (window.open then returns null).
    function openChartCalculator(height, width, url, windowName, external) {
        setChartCalculatorsOpen(false);
        var features = 'height=' + height + ',width=' + width
            + ',status=yes,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=100,left=100';
        if (external) features += ',noopener,noreferrer';
        var popup = window.open(url, windowName, features);
        if (popup) popup.focus();
        return false;
    }

    // Registered the first time the menu opens, not while this script loads: the chart script
    // touches no DOM at load, and the checks that evaluate it without a document rely on that.
    var chartCalculatorsListenersBound = false;

    function bindChartCalculatorsListeners() {
        if (chartCalculatorsListenersBound) return;
        chartCalculatorsListenersBound = true;

        document.addEventListener('click', function (event) {
            var menu = document.getElementById('chartCalculatorsMenu');
            if (!menu || menu.hidden) return;
            var wrapper = menu.parentNode;
            if (wrapper && !wrapper.contains(event.target)) setChartCalculatorsOpen(false);
        });

        document.addEventListener('keydown', function (event) {
            var menu = document.getElementById('chartCalculatorsMenu');
            if (!menu || menu.hidden) return;
            var items = Array.prototype.slice.call(menu.querySelectorAll('[role="menuitem"]'));
            var index = items.indexOf(document.activeElement);
            if (event.key === 'Escape') {
                setChartCalculatorsOpen(false);
                var toggle = document.getElementById('chartCalculatorsToggle');
                if (toggle) toggle.focus();
            } else if (event.key === 'ArrowDown' && items.length) {
                event.preventDefault();
                items[(index + 1) % items.length].focus();
            } else if (event.key === 'ArrowUp' && items.length) {
                event.preventDefault();
                items[(index - 1 + items.length) % items.length].focus();
            }
        });
    }

    function clearIssueFilter() {
        return filter(false, true);
    }

    function filterCheckBox(checkbox) {
        var checks = document.getElementsByName(checkbox.name);

        if (checkbox.value === "a" && checkbox.checked) {

            for (var idx = 0; idx < checks.length; ++idx) {
                if (checks[idx] != checkbox)
                    checks[idx].checked = false;
            }
        } else {
            for (var idx = 0; idx < checks.length; ++idx) {
                if (checks[idx].value === "a") {
                    if (checks[idx].checked)
                        checks[idx].checked = false;

                    break;
                }
            }
        }

    }

    function writeNewNote(newReason, txt, encType) {

        var origReason = reason;
        reason = newReason;

        $("encType").value = encType;

        newNote(null);

        $(caseNote).value += txt;
        adjustCaseNote();
        setCaretPosition($(caseNote), $(caseNote).value.length);
        reason = origReason;
        $("encType").value = "";
    }

    var newNoteCounter = 0; // incremented to generate unique IDs for successive new notes
    var reason = "";        // text a new note starts with (the appointment reason); the first page of notes brings it
    var hiddenDraftWarning = chartSettings.hiddenDraftWarningLabel;

    /**
     * Creates a new clinical note with a fresh textarea. Generates a unique note ID
     * using newNoteCounter, inserts the textarea into #encMainDiv, and binds keyup,
     * paste, input.autosize, and wheel passthrough handlers. Pre-populates with the
     * appointment reason text if available. While the first page of notes is loading, waits for it.
     *
     * @param {Event|null} e - The triggering event, or null if called programmatically
     */
    function newNote(e) {
        startEditRequest(null);
        if (e != null)
            Event.stop(e);
        if (notesFirstPageLoading) {
            newNoteAwaitsNotes = true;
            return false;
        }

        // Resume the whole navigation so the requested new editor is opened after the save.
        if (deferNoteSaveUntilIssues(function () { newNote(null); })) return false;

        // The chart opened on the provider's unsaved text, but the notes that bring it to the page did not load.
        // Opening a new note removes that text where a clinic keeps one draft for each patient, so ask first.
        var draftField = document.forms["caseManagementEntryForm"].elements?.encounterDraftId;
        if ($(caseNote) == null && draftField && draftField.value) {
            if (!confirm(hiddenDraftWarning)) return false;
            // It is not the draft of the new note, whose first autosave must not replace it.
            draftField.value = "";
        }

        ++newNoteCounter;
        var newNoteIdx = "0" + newNoteCounter;
        var safeNewNoteIdx = newNoteIdx.replace(/\s+/g, "");
        var safeNoteIdSuffix = safeNewNoteIdx.replace(/[^A-Za-z0-9\-_:.]/g, "");
        var id = "nc" + safeNewNoteIdx;
        var sigId = "sig" + safeNewNoteIdx;
        var safeSigId = sigId.replace(/[^A-Za-z0-9\-_:.]/g, "");
        var input = createNoteTextarea("caseNote_note" + safeNoteIdSuffix, reason, false);
        // the extra BR NBSP at the ends are for IE fix for selection box is out of scrolling pane view.
        var div = "<div id='" + id + "' class='newNote'><input type='hidden' id='signed" + safeNewNoteIdx + "' value='false'><input type='hidden' id='editWarn" + safeNewNoteIdx + "' value='false'><div id='n" + safeNewNoteIdx + "'><input type='hidden' id='full" + safeNewNoteIdx + "' value='true'>" +
            "<input type='hidden' id='bgColour" + safeNewNoteIdx + "' value='color:white;background-color:#CCCCFF;'><div class='sig' style='display:inline;' id='" + safeSigId + "'><\/div><\/div><\/div><br \/>&nbsp;<br \/>&nbsp;<br \/>&nbsp;<br \/>";


        if (changeToView(caseNote, function () { newNote(null); })) {

            caseNote = "caseNote_note" + safeNoteIdSuffix;
            // Clear stale editor state only after the previous editor can be left.
            lostNoteLock = false;
            document.forms["caseManagementEntryForm"].note_edit.value = "new";
            document.forms["caseManagementEntryForm"].noteId.value = "0";
            document.forms["caseManagementEntryForm"].newNoteIdx.value = newNoteIdx;
            document.getElementById("encMainDiv").insertAdjacentHTML('beforeend', div);
            $(safeSigId).parentNode.insertBefore(input, $(safeSigId));
            $(safeSigId).addClassName("sig");
            $(caseNote).focus();
            adjustCaseNote();
            if (reason.length > 0)
                setCaretPosition($(caseNote), $(caseNote).value.length);

        jQuery('#' + caseNote).on('keyup', monitorCaseNote);
        jQuery('#' + caseNote).on('paste', function(e) {
            // Let the paste happen first, then resize
            setTimeout(adjustCaseNote, 0);
        });
            jQuery('#' + caseNote).off('input.autosize').on('input.autosize', adjustCaseNote);
            enableNotePassthroughScroll(jQuery('#' + caseNote));
            initTemplateFeatures();
            Element.observe(caseNote, 'click', getActiveText);

            origCaseNote = $F(caseNote);
            ajaxUpdateIssues("edit", safeSigId, null, null, noteFieldsLoadError);

            //AutoCompleter for Issues

            //hide new note button
            //$("newNoteImg").hide();

            //enable saving of notes
            $("saveImg").style.visibility = "visible";

            //start AutoSave
            setTimer();
        } else
            $(caseNote).focus();


        return false;
    }

    function deleteAutoSave() {
        var url = chartActionUrl("/CaseManagementEntry");
        var frm = document.forms["caseManagementEntryForm"];
        frm.method.value = "cancel";

    CarlosAjax.request( url, {
                                method: 'post',
                                postBody: Form.serialize(frm)
                           }
                    );
}
var month=new Array(12);
var msgDraftSaved;
var lostNoteLock = false;
var autoSaveXhr = null;
var autoSaveOperation = null;
// A successful draft may differ from origCaseNote, which still represents the last
// explicit save. Keep each actual editor's acknowledged draft separately so reverting
// to its original (including empty) text also replaces an earlier nonempty draft.
var acknowledgedDrafts = new WeakMap();
var draftSavingMessage = chartSettings.draftSavingLabel;
var draftUnsavedChangesMessage = chartSettings.draftUnsavedChangesLabel;
var draftSaveFailedMessage = chartSettings.draftSaveFailedLabel;
var draftSaveConflictMessage = chartSettings.draftSaveConflictLabel;

function showAutosaveStatus(state, text) {
    var statusEl = $("autosaveTime");
    if (!statusEl) return;
    statusEl.setAttribute("data-autosave-state", state);
    statusEl.textContent = text;
}

function showDraftSavedTime() {
    var d = new Date();
    var min = d.getMinutes();
    min = min < 10 ? "0" + min : min;
    var seconds = d.getSeconds();
    seconds = seconds < 10 ? "0" + seconds : seconds;
    var fmtDate = msgDraftSaved + " " + d.getDate() + "-" + month[d.getMonth()] + "-" + d.getFullYear() + " " + d.getHours() + ":" + min + ":" + seconds;
    showAutosaveStatus("saved", fmtDate);
}

function autosaveAcknowledged(response, requestUrl) {
    if (!(response.status >= 200 && response.status < 300)
            || typeof response.responseText !== "string" || response.responseText.trim() !== "") return false;
    if (!response.responseURL) return true;
    try {
        var expected = new URL(requestUrl, window.location.href);
        var actual = new URL(response.responseURL, window.location.href);
        return actual.origin === expected.origin && actual.pathname === expected.pathname && actual.search === expected.search;
    } catch (invalidUrl) {
        return false;
    }
}

function autoSave() {
    // While a late release of the note's lock settles, a draft save could be refused as a lost lock: wait for the
    // next turn. The draft stays unsaved, so that turn sends it.
    if ((typeof measurementDraftPending !== 'undefined' && measurementDraftPending) || autoSaveOperation || lostNoteLock || noteLockIsSettling(editorNoteId())) return;
    var lateWhenSent = noteLockReleaseLate(editorNoteId());
    sanitizeElementByPattern(document.getElementById(caseNote), CONTROL_CHAR_PATTERN_2);
    var url = chartActionUrl("/CaseManagementEntry");
    var programId = case_program_id;
    var demoNo = demographicNo;
    var cmeFrm = document.forms["caseManagementEntryForm"];
    var nId = cmeFrm.noteId.value < 0 ? 0 : cmeFrm.noteId.value;
    var submittedText = $F(caseNote);
    var params = "method=autosave&demographicNo=" + demoNo + "&programId=" + programId + "&note_id=" + nId + "&note=" + encodeURIComponent(submittedText);
    params += "&encounterDraftId=" + encodeURIComponent(cmeFrm.elements?.encounterDraftId?.value || '');
    params += "&encounterDraftEditor=" + encodeURIComponent(cmeFrm.elements?.encounterDraftEditor?.value || '');
    var editor = document.getElementById(caseNote);
    // Whether this draft save is the one sent again after a refusal taken for a late release's
    // (autosaveRefusalMayBeLateRelease). Kept with the draft, not with the late release, which is forgotten once it
    // is answered and the lock checked: a refusal of this save is then the lock lost, whatever became of the release.
    var pendingDraft = acknowledgedDrafts.get(editor);
    var resentAfterLateRelease = !!(pendingDraft && pendingDraft.noteId === String(nId)
        && pendingDraft.resentAfterLateRelease);
    var operation = { cancelled: false, editor: editor, noteId: String(nId), text: submittedText };
    autoSaveOperation = operation;
    function currentEditor() {
        return !operation.cancelled && autoSaveOperation === operation
            && editor === document.getElementById(caseNote) && cmeFrm === document.forms["caseManagementEntryForm"]
            && String(cmeFrm.noteId.value < 0 ? 0 : cmeFrm.noteId.value) === String(nId);
    }
    function autosaveFailed(req, unexpectedResponse) {
        if (!currentEditor()) return;
        var refused = req.status == 409 && !unexpectedResponse;
        var lockLost = refused && req.getResponseHeader?.("X-Carlos-Note-Lock-Lost") === "true";
        // The request that brings a note's fields also opens the note on the server, and locks a new one. While the
        // fields are missing the server may not have handled it, and then refuses the draft without this editor having
        // lost anything. A saved note was locked before its editor opened: named as lost, that lock is lost.
        var notOpened = refused && !$("observationDate") && (nId == 0 || !lockLost);
        if (lockLost && !notOpened) {
            if (!resentAfterLateRelease && autosaveRefusalMayBeLateRelease(editorNoteId(), lateWhenSent)) {
                // A late release of the note's lock may have removed it: it is checked again, and the next turn
                // sends the draft, which is still unsaved. Once: that send's own refusal is the lock lost.
                var unsaved = acknowledgedDrafts.get(editor);
                if (!unsaved || unsaved.noteId !== String(nId)) unsaved = { noteId: String(nId) };
                unsaved.needsRetry = true;
                unsaved.resentAfterLateRelease = true;
                acknowledgedDrafts.set(editor, unsaved);
                return;
            }
            lostNoteLock = true;
            showAutosaveStatus("conflict", draftSaveConflictMessage);
            return;
        }
        // A network failure also has status zero. Only an explicit cancellation
        // may be ignored; a previous success timestamp must not hide a failed save.
        var previous = acknowledgedDrafts.get(editor);
        if (!previous || previous.noteId !== String(nId)) previous = { noteId: String(nId) };
        // A failed response can follow a committed request. Retry even if the
        // clinician has meanwhile reverted to the original empty note.
        previous.needsRetry = true;
        acknowledgedDrafts.set(editor, previous);
        showAutosaveStatus("failed", draftSaveFailedMessage);
        if (typeof console !== "undefined" && console.error) {
            console.error("CaseManagement autoSave failed", req.status,
                unexpectedResponse ? "Unexpected autosave response" : req.statusText);
        }
        if (notOpened) reloadMissingNoteFields();
    }
    function autosaveComplete() {
        if (autoSaveOperation === operation) {
            autoSaveXhr = null;
            autoSaveOperation = null;
        }
    }
    showAutosaveStatus("pending", draftSavingMessage);

        autoSaveXhr = CarlosAjax.request(url, {
                method: 'post',
                postBody: params,
                onSuccess: function (req) {
                    if (!currentEditor()) return;
                    // Session expiry may redirect this POST to a login page answering200.
                    // Only this action's empty acknowledgment confirms a persisted draft.
                    if (!autosaveAcknowledged(req, url)) {
                        autosaveFailed(req, true);
                        return;
                    }
                    var draftId = req.getResponseHeader?.('X-Carlos-Encounter-Draft-Id');
                    if (cmeFrm.elements?.encounterDraftId && /^[1-9]\d*$/.test(draftId || '')) {
                        cmeFrm.elements.encounterDraftId.value = draftId;
                    }
                    acknowledgedDrafts.set(editor, { noteId: String(nId), text: submittedText, needsRetry: false });
                    showDraftSavedTime();
                },
                onFailure: function (req) {
                    autosaveFailed(req, false);
                },
                onComplete: autosaveComplete
            }
        );
        // CarlosAjax returns the real asynchronous XHR. Bound this one clinical
        // request directly: a stalled POST must release the serialization guard
        // and allow the next backup to retry without changing other AJAX callers.
        if (autoSaveOperation === operation && autoSaveXhr) {
            autoSaveXhr.timeout = 45000;
            autoSaveXhr.ontimeout = function () {
                try {
                    autosaveFailed({ status: 0, statusText: "Request timed out" }, false);
                } finally {
                    autosaveComplete();
                }
            };
        }
    }


    // An open editor reports about once a minute that it is still there, so that its note lock
    // is not taken for one a closed window left behind (NoteLockLease, issue #3423). The report
    // has its own timer: it must not stop when autosave does. It asks the session heartbeat
    // first, which answers an ended sign-in without an error, and reports only to a live one,
    // where a lock that is no longer this editor's is answered without an error as well. So the
    // report never fails in the ordinary course, and it shows nothing: an editor that lost its
    // note is told by its next save or draft save, as before. autoRefresh keeps both requests
    // from counting as the clinician's own activity, so an untouched chart is still signed out
    // on time.
    var NOTE_LOCK_RENEWAL_MS = 45000;
    var noteLockRenewedAt = Date.now();

    /** The note this window is editing, as its lock names it, or null when no editor is open. */
    function heldNoteReference() {
        var form = document.forms["caseManagementEntryForm"];
        if (lostNoteLock || !$(caseNote) || !form || !form.noteId) return null;
        return form.noteId.value < 0 ? 0 : form.noteId.value;
    }

    function renewNoteLock() {
        if (heldNoteReference() === null || typeof fetch !== "function"
                || Date.now() - noteLockRenewedAt < NOTE_LOCK_RENEWAL_MS) return;
        noteLockRenewedAt = Date.now();
        async function renewIfSignedIn() {
            const response = await fetch(ctx + "/status/SessionHeartbeat?autoRefresh=true",
                    {credentials: "same-origin", redirect: "manual", cache: "no-store"});
            if (!response.ok) return;
            const state = await response.json();
            // The editor may have closed or moved to another note while the answer was awaited.
            const noteId = heldNoteReference();
            if (state?.valid !== true || state.facilitySelectionPending === true
                    || noteId === null) return;
            CarlosAjax.request(chartActionUrl("/CaseManagementEntry?autoRefresh=true"), {
                method: 'post',
                postBody: "method=renewNoteLock&demographicNo=" + demographicNo + "&noteId=" + noteId
            });
        }
        renewIfSignedIn().catch(function () {
            // No usable answer. The next report asks again.
        });
    }

    // Checked more often than it is due: a browser slows a hidden window's timers to about one a
    // minute, and the report must still go out on each of those.
    var noteLockRenewalTimer = setInterval(renewNoteLock, 15000);

    function draftTextChanged(editor) {
        var noteId = document.forms.caseManagementEntryForm?.noteId?.value;
        var nId = String(noteId < 0 ? 0 : noteId);
        var acknowledged = acknowledgedDrafts.get(editor);
        // A confirmed draft can be newer than the chart note used by explicit Save and Discard.
        return acknowledged && acknowledged.noteId === nId
            ? acknowledged.needsRetry || acknowledged.text !== editor.value
            : origCaseNote !== editor.value;
    }

    function backup() {
        var editor = $(caseNote);
        if (!editor) return;
        // The date comes with the note's other fields, after the editor, and may not come at all.
        var observationDate = $("observationDate");
        if (draftTextChanged(editor) || (observationDate && origObservationDate != observationDate.value)) {
            autoSave();
        }

        if (!lostNoteLock) {
            setTimer();
        }
    }

    var autoSaveTimer;
    function setTimer() {
        autoSaveTimer = setTimeout(backup, 5000);
    }

    function clearAutoSaveTimer() {
        clearTimeout(autoSaveTimer);
        // Abort any in-flight autosave so a late-landing POST cannot write a draft
        // the user never consented to (e.g., firing at T=4999ms then window.close()
        // at T=5000ms). See carlos-emr/carlos#1890.
        if (autoSaveXhr && typeof autoSaveXhr.abort === "function") {
            if (autoSaveOperation) {
                autoSaveOperation.cancelled = true;
                // Aborting the browser request cannot undo a server commit. If this
                // editor stays open, reconfirm its text even when it matches the last ACK.
                var draft = acknowledgedDrafts.get(autoSaveOperation.editor);
                if (!draft || draft.noteId !== autoSaveOperation.noteId) {
                    draft = { noteId: autoSaveOperation.noteId };
                }
                draft.needsRetry = true;
                acknowledgedDrafts.set(autoSaveOperation.editor, draft);
            }
            try { autoSaveXhr.abort(); } catch (ignored) { /* already done */ }
            autoSaveXhr = null;
            autoSaveOperation = null;
        }
    }

    var unsavedNoteMsg;
    function restore() {
        if (confirm(unsavedNoteMsg)) {
            document.caseManagementEntryForm.method.value = 'restore';
            document.caseManagementEntryForm.chain.value = 'list';
            document.caseManagementEntryForm.submit();
        }
    }

    function showHistory(noteId, event) {
        Event.stop(event);
        var rnd = Math.round(Math.random() * 1000);
        win = "win" + rnd;
        var url = chartActionUrl("/CaseManagementEntry?method=notehistory&noteId=") + encodeURIComponent(noteId)
            + "&demographicNo=" + encodeURIComponent(demographicNo);
        window.open(url, win, "scrollbars=yes, location=no, width=647, height=600", "");
        return false;
    }

    /*
 *Pop up window for Showing all notes that have linked to an issue
 */
    function showIssueHistory(demoNo, issueIds) {
        var rnd = Math.round(Math.random() * 1000);
        win = "win" + rnd;
        var url = chartActionUrl("/CaseManagementEntry?method=issuehistory&demographicNo=") + demoNo + "&issueIds=" + issueIds;
        window.open(url, win, "scrollbars=yes, location=no, width=647, height=600", "");
        return false;
    }

    var caseNote = "";  // ID of the active note textarea; only one editable textarea exists at a time
    var numChars = 0;   // character count at last resize check, used to detect significant changes

    /**
     * Keyup handler for the active note textarea. Checks for lost edit locks,
     * then triggers adjustCaseNote() on newlines or when the character count has
     * changed significantly (>=78 added or >=10 deleted). This provides coarse
     * auto-resize on keyup; the input.autosize handler provides per-keystroke resize.
     *
     * @param {KeyboardEvent} e - The keyup event
     */
    function monitorCaseNote(e) {

        //if we have lost the lock on the note alert the user
        if (lostNoteLock) {
            var openAgain = confirm(draftSaveConflictMessage + "\n Do you wish to reopen the chart now?");

            if (openAgain) {
                window.location.reload(true);
            }
        }

        var MAXCHARS = 78;
        var MINCHARS = -10;
    var newChars = jQuery('#' + caseNote).val().length - numChars;
        var newline = false;

        if (e.keyCode == 13)
            newline = true;

        if (newline) {
            adjustCaseNote();
        } else if (newChars >= MAXCHARS) {
            adjustCaseNote();
        } else if (newChars <= MINCHARS) {
            adjustCaseNote();
        }

    }

    /**
     * Auto-resizes the active note textarea to fit all content (no internal scrollbar),
     * then scrolls #encMainDivWrapper so the cursor line stays visible.
     *
     * Uses scrollHeight to determine actual content height, with a minimum of 20 lines.
     * Cursor tracking estimates vertical position by counting newlines before the cursor;
     * this is approximate and may lag on soft-wrapped paragraphs.
     */
    function adjustCaseNote() {
        var note = document.getElementById(caseNote);
        if (!note) return;

        // Minimum height: 20 lines
        var lineHeight = parseFloat(getComputedStyle(note).lineHeight) || 16;
        var minHeight = Math.ceil(lineHeight * 20);

        // Shrink to min first so scrollHeight reflects actual content
        note.style.height = minHeight + 'px';
        // Expand to fit all content (no internal textarea scrollbar)
        var contentHeight = note.scrollHeight;
        note.style.height = Math.max(contentHeight, minHeight) + 'px';

        // Scroll wrapper so the cursor line is visible at the bottom
        var wrapper = document.getElementById('encMainDivWrapper');
        if (wrapper) {
            // Estimate cursor Y position within the textarea
            var textBeforeCursor = note.value.substring(0, note.selectionEnd);
            var linesBeforeCursor = textBeforeCursor.split('\n').length;
            var cursorY = note.offsetTop + (linesBeforeCursor * lineHeight);
            var wrapperBottom = wrapper.scrollTop + wrapper.clientHeight;
            if (cursorY > wrapperBottom - lineHeight) {
                wrapper.scrollTop = cursorY - wrapper.clientHeight + lineHeight * 2;
            }
        }

        // Update character count
        numChars = note.value.length;
    }

    function autoCompleteHideMenu(element, update) {
        var el = (typeof update === 'string') ? $(update) : update;
        if (el) { el.classList.add('carlos-fade-out'); setTimeout(function() { el.style.display = 'none'; }, 300); }
        var tbl = $("issueTable"); if (tbl) { tbl.classList.add('carlos-fade-out'); setTimeout(function() { tbl.style.display = 'none'; }, 300); }
        var lst = $("issueList"); if (lst) { lst.classList.add('carlos-fade-out'); setTimeout(function() { lst.style.display = 'none'; }, 300); }
    }

    function autoCompleteShowMenu(element, update) {

        $("issueList").style.left = $("mainContent").style.left;
        $("issueList").style.top = $("mainContent").style.top;
        $("issueList").style.width = $("issueAutocompleteList").style.width;

        var lst = $("issueList"); if (lst) { lst.style.display = ''; lst.classList.remove('carlos-fade-out'); }
        var tbl = $("issueTable"); if (tbl) { tbl.style.display = ''; tbl.classList.remove('carlos-fade-out'); }
        var el = (typeof update === 'string') ? $(update) : update;
        if (el) { el.style.display = ''; el.classList.remove('carlos-fade-out'); }

    }

    function autoCompleteHideMenuCPP(element, update) {
        var el = (typeof update === 'string') ? $(update) : update;
        if (el) { el.classList.add('carlos-fade-out'); setTimeout(function() { el.style.display = 'none'; }, 300); }
        var lst = $("issueListCPP"); if (lst) { lst.classList.add('carlos-fade-out'); setTimeout(function() { lst.style.display = 'none'; }, 300); }
    }

    function autoCompleteShowMenuCPP(element, update) {
        var lst = $("issueListCPP"); if (lst) { lst.style.display = ''; lst.classList.remove('carlos-fade-out'); }
        var el = (typeof update === 'string') ? $(update) : update;
        if (el) { el.style.display = ''; el.classList.remove('carlos-fade-out'); }
    }

    function callInProgress(xmlhttp) {
        switch (xmlhttp.readyState) {
            case 1:
            case 2:
            case 3:
                return true;
            // Case 4 and 0
            default:
                return false;
        }
    }

    function printInfo(control, item) {
        var field = $(item);
        var selected = field.value !== "true";
        var icon = selected ? "printerGreen.png" : "printer.png";
        var printControl = $(control);
        if (printControl) setPrintControlSelected(printControl, selected, ctx + "/encounter/graphics/" + icon);
        field.value = String(selected);
        return false;
    }

    function noteIsQeued(noteId) {
        var foundIdx = -1;
        var curpos = 0;
        var arrNoteIds = $F("notes2print").split(",");

        for (var idx = 0; idx < arrNoteIds.length; ++idx) {
            if (arrNoteIds[idx] == noteId) {
                foundIdx = curpos;
                break;
            }
            curpos += arrNoteIds[idx].length + 1;
        }


        return foundIdx;
    }

    function setPrintControlSelected(control, selected, source) {
        var button = control.tagName === "BUTTON";
        var icon = button ? control.querySelector("img") : control;
        icon.src = source;
        if (button) {
            control.setAttribute("aria-pressed", String(selected));
        }
    }

    function togglePrint(noteId, e) {
        e.preventDefault();
        var selected = ctx + "/encounter/graphics/printerGreen.png";
        var unselected = ctx + "/encounter/graphics/printer.png";
        var imgId = "print" + noteId;
        var idx;
        var idx2;
        var tmp = "";

        //see whether we're called in a click event or not
        if (e) {
            Event.stop(e);
        }
        //if selected note has been inserted into print queue, remove it and update image src
        //else insert note into print queue
        idx = noteIsQeued(noteId);
        if (idx >= 0) {
            setPrintControlSelected($(imgId), false, unselected);

            //if we're slicing first note off list
            if (idx == 0) {
                idx2 = $F("notes2print").indexOf(",");
                if (idx2 > 0)
                    tmp = $F("notes2print").substring(idx2 + 1);
            }
            //or we're slicing after first element
            else {
                idx2 = $F("notes2print").indexOf(",", idx);
                //are we in the middle of the list?
                if (idx2 > 0) {
                    tmp = $F("notes2print").substring(0, idx);
                    tmp += $F("notes2print").substring(idx2 + 1);
                }
                //or are we at the end of the list; don't copy comma
                else
                    tmp = $F("notes2print").substring(0, idx - 1);

            }

            $("notes2print").value = tmp;
        } else {
            setPrintControlSelected($(imgId), true, selected);
            if ($F("notes2print").length > 0)
                $("notes2print").value += "," + noteId;
            else
                $("notes2print").value = noteId;
        }

        return false;
    }

    var imgPrintgreen = new Image();
    function addPrintQueue(noteId) {
        var imgId = "print" + noteId;

        setPrintControlSelected($(imgId), true, imgPrintgreen.src);
        if ($F("notes2print").length > 0)
            $("notes2print").value += "," + noteId;
        else
            $("notes2print").value = noteId;

    }

    function removePrintQueue(noteId, idx) {
        var unselected = ctx + "/encounter/graphics/printer.png";
        var imgId = "print" + noteId;
        var tmp = "";
        var idx2;

        setPrintControlSelected($(imgId), false, unselected);

        //if we're slicing first note off list
        if (idx == 0) {
            idx2 = $F("notes2print").indexOf(",");
            if (idx2 > 0)
                tmp = $F("notes2print").substring(idx2 + 1);
        }
        //or we're slicing after first element
        else {
            idx2 = $F("notes2print").indexOf(",", idx);
            //are we in the middle of the list?
            if (idx2 > 0) {
                tmp = $F("notes2print").substring(0, idx);
                tmp += $F("notes2print").substring(idx2 + 1);
            }
            //or are we at the end of the list; don't copy comma
            else
                tmp = $F("notes2print").substring(0, idx - 1);

        }

        $("notes2print").value = tmp;


    }

    var printDateMsg;
    var printDateOrderMsg;
    function printDateRange() {
        var sdate = $F("printStartDate");
        var edate = $F("printEndDate");
        if (sdate.length == 0 || edate.length == 0) {
            alert(printDateMsg);
            return false;
        }

        // Resolve abbreviated months from the date picker's own locale. Today retains
        // the server's legacy date string, so keep its existing Date.parse fallback.
        function printDateMillis(input, value) {
            var parts = value.split("-");
            if (parts.length !== 3) return NaN;
            var calendar = $(input)._flatpickr;
            var names = calendar && calendar.l10n.months.shorthand;
            if (names) {
                var monthName = parts[1].replace(/\.$/, "").toLowerCase();
                for (var i = 0; i < names.length; ++i) {
                    if (names[i].replace(/\.$/, "").toLowerCase() === monthName)
                        return new Date(Number(parts[2]), i, Number(parts[0])).getTime();
                }
            }
            return Date.parse(parts[1] + " " + parts[0] + ", " + parts[2]);
        }
        var msbeg = printDateMillis("printStartDate", sdate);
        var msend = printDateMillis("printEndDate", edate);
        if (!isFinite(msbeg) || !isFinite(msend)) {
            alert(printDateMsg);
            return false;
        }

        if (msbeg > msend) {
            alert(printDateOrderMsg);
            return false;
        }

        //cycle through container divs for each note
        var idx;
        var noteId;
        var notesDiv;
        var noteDate = null;
        var msnote;
        var pos;
        var imgId;

        for (idx = 1; idx <= maxNcId; ++idx) {

            if ($("nc" + idx) == null) continue;
            noteDate = null;
            notesDiv = $("nc" + idx).down('div');
            noteId = notesDiv.id.substr(1);  //get note id
            if (noteId == 0) continue;

            imgId = "print" + noteId;
            if ($(imgId) == null) continue;

            if ($("obs" + noteId) != null)
                noteDate = $("obs" + noteId).innerHTML;
            else if ($("observationDate") != null)
                noteDate = $F("observationDate");

            //trim leading and trailing whitespace from date
            noteDate = noteDate.replace(/^\s+|\s+$/g, "");

            if (noteDate != null) {
                //grab date and splice off time and format for js date object
                noteDate = noteDate.substr(0, noteDate.indexOf(" "));
                msnote = printDateMillis("printStartDate", noteDate);
                pos = noteIsQeued(noteId);

                if (msnote >= msbeg && msnote <= msend) {
                    if (pos == -1)
                        addPrintQueue(noteId);
                } else if (pos >= 0) {
                    removePrintQueue(noteId, pos);
                }
            }
        }

        return true;
    }

    // The two checkboxes belong to the submitted chart form, even though they
    // live in the dialog. A selected-note print must never include a whole file.
    function updatePrintRecordScope(reset) {
        var selected = $("printopSelected") && $("printopSelected").checked;
        [$("printDocuments"), $("printHRM")].forEach(function (option) {
            if (!option) return;
            option.disabled = selected;
            if (reset || selected) option.checked = false;
        });
    }

    function printSetup(e) {
        if ($F("notes2print").length > 0 && $F("notes2print") !== "ALL_NOTES")
            $("printopSelected").checked = true;
        else
            $("printopAll").checked = true;

        updatePrintRecordScope(true);
        var viewportWidth = window.innerWidth || (document.documentElement ? document.documentElement.clientWidth : 0);
        var viewportHeight = window.innerHeight || (document.documentElement ? document.documentElement.clientHeight : 0);
        var dialog = $("printOps");
        dialog.style.display = "block";
        dialog.style.right = Math.max(0, viewportWidth - Math.max(dialog.offsetWidth, Event.pointerX(e))) + "px";
        dialog.style.bottom = Math.max(0, viewportHeight - Math.max(dialog.offsetHeight, Event.pointerY(e))) + "px";
        return false;
    }

    var nothing2PrintMsg;
    function printNotes() {
        var queue = $F("notes2print");
        if ($("printopDates").checked && !printDateRange()) {
            return false;
        } else if ($("printopAll").checked) {
            printAll();
        }

        var records = [$("printDocuments"), $("printHRM")].filter(function (option) {
            return option && !option.disabled && option.checked;
        });
        if (!records.length && $F("notes2print").length == 0 && $F("printCPP") == "false" && $F("printRx") == "false" && $F("printLabs") == "false" && $F("printPreventions") == "false" && $F("printAllergies") == "false") {
            alert(nothing2PrintMsg);
            return false;
        }

        var url = chartActionUrl("/CaseManagementEntry");
        var frm = document.forms["caseManagementEntryForm"];

        frm.method.value = "print";

        frm.pStartDate.value = $F("printStartDate");
        frm.pEndDate.value = $F("printEndDate");
        frm.pType.value = $F("printopDates");

        // A PDF download must not navigate this editor: its unload handlers release
        // the note lock. A timed suppression races with later prints and slow
        // responses. Use a separate browsing context so errors remain visible there
        // and this editor retains both its lock and its normal close behavior.
        // Resolve date-range notes on the server even if this page has none loaded.
        if (records.length && $("printopDates").checked) printAll();
        var previousTarget = frm.getAttribute("target");
        frm.setAttribute("target", "_blank");
        try {
            frm.submit();
            records.forEach(function (option) { option.checked = false; });
        } finally {
            if (records.length) $("notes2print").value = queue;
            if (previousTarget === null) {
                frm.removeAttribute("target");
            } else {
                frm.setAttribute("target", previousTarget);
            }
        }

        return false;
    }


    //print today's notes
    function printToday(e) {
        // Today is a one-day range. Preserve an explicit request for records.
        clearAll(e, true);

        var isoToday = $("serverDate").getAttribute("data-print-date");
        var startCalendar = $("printStartDate")._flatpickr;
        var endCalendar = $("printEndDate")._flatpickr;
        if (isoToday && startCalendar && endCalendar) {
            // Keep server-day semantics while formatting both fields in the chart's locale.
            startCalendar.setDate(isoToday, false, "Y-m-d");
            endCalendar.setDate(isoToday, false, "Y-m-d");
        } else {
            // Compatibility for a cached notes fragment without the ISO server date.
            var today = $F("serverDate").split(" ");
            $("printStartDate").value = today[1].substr(0, today[1].indexOf(",")) + "-" + today[0] + "-" + today[2];
            $("printEndDate").value = $F("printStartDate");
        }
        printNotes();

    }

    function clearAll(e, printingToday) {
        if (e) Event.stop(e);

        // Reset the visible icons independently of paging bounds and queue sentinels.
        document.querySelectorAll('#encMainDiv img[id^="print"], #encMainDiv button[id^="print"]').forEach(function (control) {
            if (/^print[0-9]+$/.test(control.id)) {
                setPrintControlSelected(control, false, ctx + "/encounter/graphics/printer.png");
            }
        });
        $("notes2print").value = "";

        ["CPP", "Rx", "Labs", "Preventions", "Allergies"].forEach(function (section) {
            if ($F("print" + section) == "true") {
                printInfo("imgPrint" + section, "print" + section);
            }
        });

        // Clear date fields
        if ($("printStartDate"))
            $("printStartDate").value = "";
        if ($("printEndDate"))
            $("printEndDate").value = "";

        // The Today shortcut clears the queue and selects a one-day range.
        if ($("printopDates"))
            $("printopDates").checked = Boolean(printingToday);
        if ($("printopAll"))
            $("printopAll").checked = false;
        if ($("printopSelected"))
            $("printopSelected").checked = !printingToday;
        updatePrintRecordScope(!printingToday);

        return false;

    }

    function printAll() {
        var idx;
        var noteId;
        var notesDiv;
        var pos;

        $("notes2print").value = "ALL_NOTES";

        /*
        //cycle through container divs for each note
        for( idx = 1; idx <= maxNcId; ++idx ) {

        	if( $("nc" + idx) == null ) continue;

            notesDiv = $("nc" + idx).down('div');
            noteId = notesDiv.id.substr(1);  //get note id
          //if print img present, add note to print queue if not already there
            if( $("print"+noteId) != null ) {
                pos = noteIsQeued(noteId);
                if( pos == -1 )
                    addPrintQueue(noteId);
            }
        }
        */
    }

    var editUnsignedMsg;
    function noPrivs(e) {

        if (confirm(editUnsignedMsg)) {
            editNote(e);
        } else {
            Event.stop(e);
        }
    }

    function copyCppToCurrentNote(cppText) {
        // Read the CPP text now: the editor may be closed before a held copy is applied.
        var copied = cppText !== undefined ? cppText : jQuery("#noteEditTxt").val();
        return pasteToEncounterNote(copied);
    }

    function selectGroup(programId, demographicNo) {
        var noteId = document.forms["caseManagementEntryForm"].noteId.value;
        var url = ctx + '/casemgmt/ViewGroupNoteSelect?programId=' + encodeURIComponent(programId)
            + '&demographicNo=' + encodeURIComponent(demographicNo) + '&noteId=' + encodeURIComponent(noteId)
            + (chartContext ? '&chartContext=' + encodeURIComponent(chartContext) : '');
        popupPage(600, 700, 'group', url);

    }


    function setIssueCheckbox(val) {
        jQuery("input[name='issues']").each(function () {
            if (jQuery(this).val() == val)
                jQuery(this).prop("checked", true);
        });
    }

    function doStudentParticipationCheck(demographicNo) {
        var checked = jQuery("#studentParticipationConsentCheck").is(':checked');
        if (checked) {
            var forSure = window.confirm("Confirm that student participation consent has been granted.");
            if (forSure) {
                jQuery.post(ctx + "/DemographicExtService",
                    {method: "saveNewValue", demographicNo: demographicNo, key: "informedConsent", value: "yes"},
                    function (data, textStatus) {
                        if (data != undefined && parseInt(data.value) > 0) {
                            jQuery("#informedConsentDiv").remove();
                        }
                    }, 'json');

            } else {
                jQuery("#studentParticipationConsentCheck").attr("checked", false);
            }
        }
    }


    function doInformedConsent(demographicNo) {
        var checkbox = jQuery("#informedConsentCheck");
        var checked = checkbox.is(':checked');
        if (checked && !checkbox.prop("disabled")) {
            var forSure = window.confirm("Are you sure you would like to indicate that Informed Consent has been collected?");
            if (forSure) {
                // Keep further saves disabled until the chart reloads after an unconfirmed write.
                checkbox.prop("checked", false).prop("disabled", true);
                var unconfirmed = function () {
                    checkbox.prop("checked", false);
                    window.alert("Informed consent save could not be confirmed. Reopen the chart and retry only if consent is still absent.");
                };
                jQuery.post(ctx + "/DemographicExtService",
                    {method: "saveNewValue", demographicNo: demographicNo, key: "informedConsent", value: "yes"},
                    function (data, textStatus) {
                        var id = data && data.value;
                        var saved = (typeof id === "number" && Number.isSafeInteger(id) && id > 0)
                            || (typeof id === "string" && /^[1-9]\d*$/.test(id) && Number.isSafeInteger(Number(id)));
                        if (saved) {
                            jQuery("#informedConsentDiv").remove();
                        } else {
                            unconfirmed();
                        }
                    }, 'json').fail(unconfirmed);

            } else {
                checkbox.prop("checked", false);
            }
        }
    }



    window.addEventListener("message", receiveMessage, false);

    function isExpectedMeasurementSource(source) {
        for (var idx = 0; idx < measurementWindows.length; ++idx) {
            if (measurementWindows[idx] === source) {
                return true;
            }
        }
        return false;
    }

    // Save into the same recoverable draft the clinician is editing, leaving the standalone
    // note path for windows without an active chart editor. Hold the editor until the group
    // transaction completes so signing or an autosave cannot race the captured text.
    var measurementDraftPending = null;
    var confirmedMeasurementForms = new WeakMap();
    var measurementUnconfirmedMessage = chartSettings.measurementUnconfirmedLabel;
    function beginMeasurementDraft(source, params) {
        if (!isExpectedMeasurementSource(source) || String(params.get('demographicNo')) !== String(demographicNo)) {
            return null;
        }
        var form = params.toString();
        var saved = confirmedMeasurementForms.get(source);
        if (saved && saved.form === form) return function () { return Promise.resolve(saved.response.clone()); };
        if (measurementDraftPending) {
            if (measurementDraftPending.source === source && measurementDraftPending.form === form && measurementDraftPending.retry) {
                return measurementDraftPending.retry;
            }
            throw new Error(measurementDraftPending.retry ? measurementUnconfirmedMessage : noteSavingMessage);
        }
        var editor = document.getElementById(caseNote);
        if (!editor || editor.readOnly) return null;
        var reference = heldNoteReference();
        if (reference === null) throw new Error(draftSaveConflictMessage);
        if (editor.disabled || autoSaveOperation || noteSwitchSavePending
                || noteSignPreflightPending || issueUpdatesPending || noteLockIsSettling(reference)) {
            throw new Error(noteSavingMessage);
        }
        var original = editor.value;
        var token = params.get('carlosFormSubmission');
        if (!token) throw new Error(draftSaveFailedMessage);
        params.set('note', original);
        params.set('note_id', reference);
        params.set('encounterDraftId', document.forms.caseManagementEntryForm?.elements?.encounterDraftId?.value || '');
        params.set('encounterDraftEditor', document.forms.caseManagementEntryForm?.elements?.encounterDraftEditor?.value || '');
        if (chartContext) params.set('chartContext', chartContext);
        var release = beginNoteSwitchSave(true);
        var pending = {source: source, form: form, retry: null};
        measurementDraftPending = pending;
        function releaseEditor() {
            measurementDraftPending = null;
            release();
            releaseHeldNoteInsertions();
            if (editor.isConnected) adjustCaseNote();
        }
        // The chart owns the original request and editor lease even if the popup closes.
        return async function postGroup(url, options) {
            var target;
            try { target = new URL(url, window.location.href); } catch (invalid) { /* Refuse before posting. */ }
            if (!target || target.origin !== window.location.origin
                    || (target.pathname !== ctx + '/encounter/Measurements' && target.pathname !== ctx + '/encounter/Measurements2')) {
                releaseEditor();
                throw new Error(draftSaveFailedMessage);
            }
            var request = Object.assign({}, options, {headers: Object.assign({}, options.headers), body: params.toString()});
            async function receipt(sender) {
                var controller = typeof AbortController === 'function' ? new AbortController() : null;
                var timer;
                var deadline = new Promise(function (resolve, reject) {
                    timer = setTimeout(function () {
                        if (controller) controller.abort();
                        reject(new Error(measurementUnconfirmedMessage));
                    }, 30000);
                });
                try {
                    var response = await Promise.race([sender.fetch(target.href,
                        Object.assign({}, request, {signal: controller ? controller.signal : undefined})), deadline]);
                    if (!response.ok) {
                        // The popup reads this body to display validation errors. Keep that read
                        // within the deadline, while preserving a refusal whose body never arrives.
                        try {
                            await Promise.race([response.clone().text(), deadline]);
                        } catch (unreadableBody) {
                            response = new Response(null, {status: response.status, statusText: response.statusText});
                        }
                        return {response: response, uncertain: response.status === 408 || response.status >= 500};
                    }
                    var data = await Promise.race([response.clone().json(), deadline]);
                    if (Array.isArray(data.errors) && data.errors.length) {
                        var replacement = data.replacementSubmission;
                        return {response: response, replacement: data.submission === token
                            && String(data.demographicNo) === String(demographicNo)
                            && typeof replacement === 'string' && /^[0-9a-f-]{36}$/.test(replacement)
                            ? replacement : null};
                    }
                    if (!data.draftSaved || data.submission !== token || String(data.demographicNo) !== String(demographicNo)
                            || typeof data.encounterText !== 'string') throw new Error(measurementUnconfirmedMessage);
                    return {response: response, text: data.encounterText};
                } finally {
                    clearTimeout(timer);
                }
            }
            function apply(answer) {
                var savedText;
                if (answer.replacement) {
                    try {
                        var field = source.document.querySelector('input[name="carlosFormSubmission"]');
                        if (field && field.value === token) field.value = answer.replacement;
                    } catch (closedOrNavigated) { /* The old token has already been retired by the server. */ }
                }
                if (answer.text !== undefined) {
                    var draftField = document.forms.caseManagementEntryForm?.elements?.encounterDraftId;
                    var returnedId = answer.response.headers?.get('X-Carlos-Encounter-Draft-Id');
                    if (draftField && /^[1-9]\d*$/.test(returnedId || '')) draftField.value = returnedId;
                    savedText = original + answer.text;
                    editor.value += answer.text;
                    acknowledgedDrafts.set(editor, {noteId: String(reference), text: savedText, needsRetry: false});
                    confirmedMeasurementForms.set(source, {form: form, response: answer.response.clone()});
                }
                releaseEditor();
                if (savedText !== undefined && document.getElementById(caseNote) === editor
                        && String(heldNoteReference()) === String(reference) && !autoSaveOperation) {
                    if (editor.value === savedText) showDraftSavedTime();
                    else showAutosaveStatus('unsaved', draftUnsavedChangesMessage);
                }
                return answer.response;
            }
            function offerRetry() {
                pending.retry = retry;
                var status = document.getElementById('autosaveTime');
                if (!status) return;
                status.textContent = measurementUnconfirmedMessage + ' ';
                var button = document.createElement('button');
                button.type = 'button';
                button.textContent = chartSettings.measurementRetryLabel;
                button.onclick = function () {
                    button.disabled = true;
                    retry().catch(function () { /* offerRetry displays the failure and restores Retry. */ });
                };
                status.appendChild(button);
            }
            var retrying;
            function retry() {
                if (!retrying) {
                    retrying = receipt(window).then(function (answer) {
                        if (answer.text !== undefined || answer.replacement) return apply(answer);
                        // A refusal now cannot rule out an earlier commit with a lost response.
                        offerRetry();
                        return answer.response;
                    }, function (error) {
                        offerRetry();
                        throw error;
                    }).finally(function () { if (measurementDraftPending === pending) retrying = null; });
                }
                return retrying;
            }
            var first;
            try {
                first = await receipt(source);
            } catch (uncertain) {
                return retry();
            }
            if (first.uncertain) {
                offerRetry();
                return first.response;
            }
            return apply(first);
        };
    }

    function receiveMessage(event) {
        if (event.origin !== window.location.origin) {
            return;
        }
        if (!isExpectedMeasurementSource(event.source)) {
            return;
        }
        var data = event.data;
        if (typeof data === 'string') {
            try {
                data = JSON.parse(data);
            } catch (error) {
                return;
            }
        }
        if (data == null || typeof data !== 'object'
                || typeof data.encounterText !== 'string'
                || String(data.demographicNo) !== String(demographicNo)) {
            return;
        }
        // Guarded forms have already stored their text in a standalone note or confirmed
        // it against the held editor. Legacy popups still deliver text through this message.
        if (typeof data.draftSaved === 'boolean') return;
        if (data.encounterText.length > 0) {
            var x = {};
            x.responseText = data.encounterText;
            writeToEncounterNote(x);
        }

    }

    window.addEventListener("beforeunload", function (event) {
        // Exit already asked, and Sign & Save submits this text. Never exempt subsequent edits.
        var departing = departingNote;
        departingNote = null;
        var editor = $(caseNote);
        var checkDraft = !window.chartSpaceNotesOnly && editor
            && !(departing && departing.editor === editor && departing.text === editor.value);
        // A pending POST can still overwrite a reversion to the last acknowledged text.
        var pending = autoSaveOperation;
        if (noteSaveAwaitingConfirmation || heldNoteInsertions.length
                || (checkDraft && (draftTextChanged(editor)
                    || (pending && pending.editor === editor && pending.text !== editor.value)))) {
            event.preventDefault();
            event.returnValue = true;
        }
    });

    window.addEventListener("pagehide", function () {
        for (var x = 0; x < activeCCWindows.length; x++) {
            activeCCWindows[x].close();
        }
    });
