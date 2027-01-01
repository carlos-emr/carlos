/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/**
 * Shared tickler-note dialog logic for ticklerMain.jsp (Tickler Manager) and
 * ticklerDemoMain.jsp (Schedule-view tickler popup). Both pages render the same
 * #note-form dialog markup.
 *
 * CaseManagementEntryTicklerNote answers with {} (not null) when a tickler has no note yet, so callers
 * must only assign a DOM field when the corresponding response property is present -
 * otherwise assigning `undefined` stringifies into the literal text "undefined".
 */

let ticklerNoteReload = 0;

function clearTicklerNoteComparison() {
    document.getElementById('tickler_note_saved').value = '';
    document.getElementById('tickler_note_conflict').hidden = true;
}

function resetTicklerNoteFields() {
    ticklerNoteReload++;
    const revisionLink = document.getElementById('tickler_note_revision_url');
    document.getElementById('tickler_note_noteId').value = '';
    document.getElementById('tickler_note').value = '';
    document.getElementById('tickler_note_revision').textContent = '';
    revisionLink.setAttribute('href', '#');
    revisionLink.setAttribute('data-history-url', '');
    document.getElementById('tickler_note_editor').textContent = '';
    document.getElementById('tickler_note_obsDate').textContent = '';
    clearTicklerNoteComparison();
}

function applyTicklerNoteFields(data, contextPath, keepDraft = false) {
    if (data == null) {
        return;
    }
    if (data.noteId != null) {
        const revisionLink = document.getElementById('tickler_note_revision_url');
        const historyUrl = contextPath + '/CaseManagementEntryNoteHistory?noteId=' + encodeURIComponent(data.noteId)
            + '&demographicNo=' + encodeURIComponent(document.getElementById('tickler_note_demographicNo').value);
        document.getElementById('tickler_note_noteId').value = data.noteId;
        revisionLink.setAttribute('href', historyUrl);
        revisionLink.setAttribute('data-history-url', historyUrl);
    }
    if (!keepDraft && data.note != null) {
        document.getElementById('tickler_note').value = data.note;
    }
    if (data.revision != null) {
        document.getElementById('tickler_note_revision').textContent = data.revision;
    }
    if (data.editor != null) {
        document.getElementById('tickler_note_editor').textContent = data.editor;
    }
    if (data.obsDate != null) {
        document.getElementById('tickler_note_obsDate').textContent = data.obsDate;
    }
}

/** Loads the current revision for comparison while the clinician's draft stays in the edit field. */
function reloadTicklerNoteAfterConflict(contextPath, onFailure) {
    const tickler = document.getElementById('tickler_note_ticklerNo');
    const patient = document.getElementById('tickler_note_demographicNo');
    const revision = document.getElementById('tickler_note_noteId');
    const requestedTickler = tickler.value;
    const requestedPatient = patient.value;
    const submittedRevision = revision.value;
    const requestNumber = ++ticklerNoteReload;
    const sameEditor = () => requestNumber === ticklerNoteReload
        && tickler.value === requestedTickler && patient.value === requestedPatient
        && revision.value === submittedRevision;

    clearTicklerNoteComparison();
    const url = contextPath + '/CaseManagementEntryTicklerNote?ticklerNo=' + encodeURIComponent(requestedTickler)
        + '&demographicNo=' + encodeURIComponent(requestedPatient);
    carlosPage.get(url)
        .then(function (response) {
            return response.json();
        })
        .then(function (data) {
            if (!sameEditor()) return;
            if (!data || !/^[1-9]\d*$/.test(String(data.noteId)) || typeof data.note !== 'string') {
                onFailure();
                return;
            }
            applyTicklerNoteFields(data, contextPath, true);
            document.getElementById('tickler_note_saved').value = data.note;
            document.getElementById('tickler_note_conflict').hidden = false;
        })
        .catch(function () {
            if (sameEditor()) onFailure();
        });
}
