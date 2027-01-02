/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.hibernate.Hibernate;
import org.hibernate.LazyInitializationException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable model for {@code casemgmt/noteIssueList.jsp}, whether rendered directly or included
 * inside {@code casemgmt/ChartNotesAjax.jsp}.
 *
 * @param noteIndex                String index suffix for summary/encounter-type ids
 * @param encSelectId              String id of the encounter-type select control
 * @param savedNoteId              String id returned by {@code ajaxsave}, or empty
 * @param readOnlySaved            boolean true when showing the saved read-only header
 * @param preserveEditor           boolean true when keeping the editor active after save
 * @param newNote                  boolean true when editing a new note
 * @param noteId                   String note id or empty
 * @param revision                 String note revision or empty
 * @param observationDateText      String fixed-English encounter date text
 * @param editorNames              List&lt;String&gt; formatted editor names
 * @param showEncounterTime        boolean true when encounter time controls/display are enabled
 * @param hourOfEncounterTime      String hour value or empty
 * @param minuteOfEncounterTime    String minute value or empty
 * @param groupNotesEnabled        boolean true when clinic group notes are enabled
 * @param groupNoteCharts          int count of other charts holding this group note
 * @param encounterType             String current encounter type or empty
 * @param assignedIssueDescriptions List&lt;String&gt; assigned issue descriptions shown above the checklist
 * @param renderedIdentities        List&lt;String&gt; hidden renderedIssueIdentity values ({@code id:issue_id})
 * @param resolvedIssues            List&lt;IssueRow&gt; resolved reference issue rows
 * @param unresolvedIssues          List&lt;IssueRow&gt; unresolved reference issue rows
 * @param origNoteId                String original note id attribute from ajaxsave
 * @param noteText                  String noteTxt attribute from ajaxsave
 * @param dateError                 String DateError request attribute
 * @since 2027-01-01
 */
public record NoteIssueListViewModel(
        String noteIndex,
        String encSelectId,
        String savedNoteId,
        boolean readOnlySaved,
        boolean preserveEditor,
        boolean newNote,
        String noteId,
        String revision,
        String observationDateText,
        List<String> editorNames,
        boolean showEncounterTime,
        String hourOfEncounterTime,
        String minuteOfEncounterTime,
        boolean groupNotesEnabled,
        int groupNoteCharts,
        String encounterType,
        List<String> assignedIssueDescriptions,
        List<String> renderedIdentities,
        List<IssueRow> resolvedIssues,
        List<IssueRow> unresolvedIssues,
        String origNoteId,
        String noteText,
        String dateError) {

    /** Request attribute name read by {@code casemgmt/noteIssueList.jsp}. */
    public static final String ATTRIBUTE = "issueList";

    public NoteIssueListViewModel {
        noteIndex = Objects.toString(noteIndex, "0");
        encSelectId = Objects.toString(encSelectId, "encTypeSelect0");
        savedNoteId = Objects.toString(savedNoteId, "");
        noteId = Objects.toString(noteId, "");
        revision = Objects.toString(revision, "");
        observationDateText = Objects.toString(observationDateText, "");
        editorNames = editorNames == null ? List.of() : List.copyOf(editorNames);
        hourOfEncounterTime = Objects.toString(hourOfEncounterTime, "");
        minuteOfEncounterTime = Objects.toString(minuteOfEncounterTime, "");
        encounterType = Objects.toString(encounterType, "");
        assignedIssueDescriptions = assignedIssueDescriptions == null ? List.of() : List.copyOf(assignedIssueDescriptions);
        renderedIdentities = renderedIdentities == null ? List.of() : List.copyOf(renderedIdentities);
        resolvedIssues = resolvedIssues == null ? List.of() : List.copyOf(resolvedIssues);
        unresolvedIssues = unresolvedIssues == null ? List.of() : List.copyOf(unresolvedIssues);
        origNoteId = Objects.toString(origNoteId, "");
        noteText = Objects.toString(noteText, "");
        dateError = Objects.toString(dateError, "");
    }

    /**
     * One reference issue entry rendered in the resolved or unresolved issue checklist.
     *
     * @param index          int original index in {@code issueCheckList}
     * @param winame         String DOM id suffix for the inline issue details panel
     * @param issueId        String case-management issue id
     * @param catalogIssueId String catalogue issue id
     * @param checked        boolean true when checked on the note
     * @param writeAccess    boolean true when editable by the viewer
     * @param description    String issue description
     * @param used           boolean true when already used on a saved note
     * @param role           String issue role label
     */
    public record IssueRow(
            int index,
            String winame,
            String issueId,
            String catalogIssueId,
            boolean checked,
            boolean writeAccess,
            String description,
            boolean used,
            String role) {
    }

    /**
     * Assembles the issue-list fragment model from the request and editor form bean.
     *
     * @param request         HttpServletRequest current request
     * @param loggedInInfo    LoggedInInfo authenticated viewer
     * @param form            CaseManagementEntryFormBean request or session editor bean
     * @param clinicPrefsDao  SystemPreferencesDao clinic preference store
     * @param programDao      ProgramDao program lookup for encounter-time toggle
     * @param groupNoteCopies GroupNoteCopies group note copy lookup service
     * @return NoteIssueListViewModel immutable fragment model
     */
    public static NoteIssueListViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            CaseManagementEntryFormBean form,
            SystemPreferencesDao clinicPrefsDao,
            ProgramDao programDao,
            GroupNoteCopies groupNoteCopies) {
        CaseManagementEntryFormBean effective = form;
        if (effective == null && request != null) {
            Object reqAttr = request.getAttribute("caseManagementEntryForm");
            if (reqAttr instanceof CaseManagementEntryFormBean bean) {
                effective = bean;
            } else {
                HttpSession session = request.getSession(false);
                if (session != null) {
                    String key = ChartProgramContext.formKey(request, request.getParameter("demographicNo"));
                    Object sessAttr = session.getAttribute(key);
                    if (sessAttr instanceof CaseManagementEntryFormBean bean) {
                        effective = bean;
                    }
                }
            }
        }
        CaseManagementNote note = effective == null ? null : effective.getCaseNote();
        boolean preserveEditor = request != null && "true".equals(request.getParameter("preserveEditor"));
        Object ajaxSaveAttr = request == null ? null : request.getAttribute("ajaxsave");
        String savedNoteId = ajaxSaveAttr == null ? "" : ajaxSaveAttr.toString();
        boolean readOnlySaved = !savedNoteId.isEmpty() && !preserveEditor;
        String newNoteAttr = request == null ? null : Objects.toString(request.getAttribute("newNote"), "");
        boolean newNote = !"false".equals(newNoteAttr);

        String noteId = note == null || note.getId() == null ? "" : note.getId().toString();
        String noteIndex;
        if (noteId.isEmpty()) {
            String newNoteIdx = request == null ? null : request.getParameter("newNoteIdx");
            noteIndex = newNoteIdx != null && !newNoteIdx.isEmpty() ? newNoteIdx : "0";
        } else {
            noteIndex = noteId;
        }
        String encSelectId = "encTypeSelect" + noteIndex;
        String observationDateText = NoteObservationDate.format(note == null ? null : note.getObservation_date());

        List<String> editorNames = new ArrayList<>();
        if (note != null && note.getEditors() != null) {
            for (Provider editor : note.getEditors()) {
                editorNames.add(editor == null ? "" : Objects.toString(editor.getFormattedName(), ""));
            }
        }

        boolean clinicEncounterTimeEnabled = clinicPrefsDao != null && clinicPrefsDao.isReadBooleanPreference(
                SystemPreferences.CLINIC_SETTINGS_KEYS.enable_encounter_time);
        boolean clinicGroupNotesEnabled = clinicPrefsDao != null && clinicPrefsDao.isReadBooleanPreference(
                SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes);
        String programId = request == null ? null : ChartProgramContext.resolve(request);
        Program currentProgram = null;
        if (programId != null && !programId.isBlank() && programDao != null) {
            try {
                currentProgram = programDao.getProgram(Integer.valueOf(programId));
            } catch (NumberFormatException ignored) {
                currentProgram = null;
            }
        }
        boolean showEncounterTime = clinicEncounterTimeEnabled
                || (currentProgram != null && Boolean.TRUE.equals(currentProgram.getEnableEncounterTime()));
        int groupNoteCharts = clinicGroupNotesEnabled && effective != null && loggedInInfo != null && groupNoteCopies != null
                ? groupNoteCopies.chartsToAskAbout(loggedInInfo, note, programId) : 0;

        List<String> renderedIdentities = new ArrayList<>();
        List<IssueRow> resolved = new ArrayList<>();
        List<IssueRow> unresolved = new ArrayList<>();
        Map<Long, String> descriptionByCaseMgmtIssueId = new HashMap<>();
        Map<Long, String> descriptionByCatalogIssueId = new HashMap<>();
        List<CheckBoxBean> checklist = effective == null ? null : effective.getIssueCheckList();
        if (checklist != null) {
            for (int i = 0; i < checklist.size(); i++) {
                CheckBoxBean item = checklist.get(i);
                if (item == null || item.getIssue() == null) {
                    continue;
                }
                Long caseMgmtIssueId = item.getIssue().getId();
                long rawCatalogIssueId = item.getIssue().getIssue_id();
                String issueId = caseMgmtIssueId == null ? "" : caseMgmtIssueId.toString();
                String catalogIssueId = Long.toString(rawCatalogIssueId);
                renderedIdentities.add(issueId + ":" + catalogIssueId);
                boolean writeAccess = item.getIssueDisplay() != null && item.getIssueDisplay().isWriteAccess();
                String description = item.getIssueDisplay() == null ? "" : Objects.toString(item.getIssueDisplay().getDescription(), "");
                if (caseMgmtIssueId != null && !description.isEmpty()) {
                    descriptionByCaseMgmtIssueId.putIfAbsent(caseMgmtIssueId, description);
                }
                if (rawCatalogIssueId != 0L && !description.isEmpty()) {
                    descriptionByCatalogIssueId.putIfAbsent(rawCatalogIssueId, description);
                }
                String role = item.getIssueDisplay() == null ? "" : Objects.toString(item.getIssueDisplay().getRole(), "");
                IssueRow row = new IssueRow(
                        i,
                        "noteIssueDetails" + issueId,
                        issueId,
                        catalogIssueId,
                        "on".equals(item.getChecked()),
                        writeAccess,
                        description,
                        item.isUsed(),
                        role);
                if (item.getIssue().isResolved()) {
                    resolved.add(row);
                } else {
                    unresolved.add(row);
                }
            }
        }

        List<String> assignedIssueDescriptions = new ArrayList<>();
        if (note != null && note.getIssues() != null && Hibernate.isInitialized(note.getIssues())) {
            for (CaseManagementIssue noteIssue : note.getIssues()) {
                if (noteIssue == null) {
                    continue;
                }
                String desc = null;
                if (noteIssue.getIssue() != null && Hibernate.isInitialized(noteIssue.getIssue())) {
                    desc = noteIssue.getIssue().getDescription();
                } else if (noteIssue.getId() != null && descriptionByCaseMgmtIssueId.containsKey(noteIssue.getId())) {
                    desc = descriptionByCaseMgmtIssueId.get(noteIssue.getId());
                } else if (descriptionByCatalogIssueId.containsKey(noteIssue.getIssue_id())) {
                    desc = descriptionByCatalogIssueId.get(noteIssue.getIssue_id());
                } else if (noteIssue.getIssue() != null) {
                    try {
                        desc = noteIssue.getIssue().getDescription();
                    } catch (LazyInitializationException ignored) {
                        continue;
                    }
                }
                assignedIssueDescriptions.add(Objects.toString(desc, ""));
            }
        }

        return new NoteIssueListViewModel(
                noteIndex,
                encSelectId,
                savedNoteId,
                readOnlySaved,
                preserveEditor,
                newNote,
                noteId,
                note == null ? "" : Objects.toString(note.getRevision(), ""),
                observationDateText,
                editorNames,
                showEncounterTime,
                note == null || note.getHourOfEncounterTime() == null ? "" : note.getHourOfEncounterTime().toString(),
                note == null || note.getMinuteOfEncounterTime() == null ? "" : note.getMinuteOfEncounterTime().toString(),
                clinicGroupNotesEnabled,
                groupNoteCharts,
                note == null ? "" : Objects.toString(note.getEncounter_type(), ""),
                assignedIssueDescriptions,
                renderedIdentities,
                resolved,
                unresolved,
                request == null ? "" : Objects.toString(request.getAttribute("origNoteId"), ""),
                request == null ? "" : Objects.toString(request.getAttribute("noteTxt"), ""),
                request == null ? "" : Objects.toString(request.getAttribute("DateError"), ""));
    }
}
