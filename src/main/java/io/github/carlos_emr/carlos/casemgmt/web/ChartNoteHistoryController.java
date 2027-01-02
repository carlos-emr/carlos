/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.NoteAuditData;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The windows with the earlier versions of a chart note and with the notes of an issue.
 *
 * <p>Each of them needs the right to read the demographic, the chart and the notes of the patient, and that the patient
 * is in a program of the user. Who may not read one of the versions gets none: a later version can repeat the text of
 * an earlier one. A refusal says nothing about the patient or the reason.
 */
@Controller
public class ChartNoteHistoryController {

    private static final String READ_DEMOGRAPHIC = "_demographic";
    private static final List<String> CHART_OBJECTS = List.of(READ_DEMOGRAPHIC, "_eChart", "_casemgmt.notes");
    private static final String VERSIONS = "casemgmt/showHistory";
    private static final String PATIENT_NAME = "demoName";
    private static final String HISTORY = "history";

    private final CaseManagementManager caseManagement;
    private final SecurityInfoManager security;
    private final GroupNoteDao groupNotes;
    private final SystemPreferencesDao preferences;
    private final ProviderManager providerManager;

    public ChartNoteHistoryController(CaseManagementManager caseManagement, SecurityInfoManager security,
            GroupNoteDao groupNotes, SystemPreferencesDao preferences, ProviderManager providerManager) {
        this.caseManagement = caseManagement;
        this.security = security;
        this.groupNotes = groupNotes;
        this.preferences = preferences;
        this.providerManager = providerManager;
    }

    /** All versions of a note, each with its date and its author. */
    @GetMapping("/CaseManagementEntryNoteHistory")
    @RequiresPrivilege(READ_DEMOGRAPHIC)
    public String noteHistory(@RequestParam("noteId") long noteId, LoggedInInfo user, Locale locale, Model model,
            HttpServletRequest request) {
        return showVersions(readableVersions(noteId, user, request), user, locale, model);
    }

    /** The versions of a note as the one text that the note itself keeps of them. The classic chart opens it. */
    @GetMapping("/CaseManagementEntryHistory")
    @RequiresPrivilege(READ_DEMOGRAPHIC)
    public String history(@RequestParam("noteId") long noteId, LoggedInInfo user, Locale locale, Model model,
            HttpServletRequest request) {
        NoteVersions found = readableVersions(noteId, user, request);
        if (found.shared()) {
            // The text that the note keeps can contain versions that were never shared with this patient.
            return showVersions(found, user, locale, model);
        }
        String patient = found.patient();
        model.addAttribute(PATIENT_NAME, caseManagement.getDemoName(patient));
        model.addAttribute("demoAge", caseManagement.getDemoAge(patient));
        model.addAttribute("demoDOB", caseManagement.getDemoDOB(patient));
        model.addAttribute(HISTORY, found.note().getHistory());
        model.addAttribute("caseNote_history", found.note().getHistory());
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_CME_NOTE, Long.toString(noteId),
                request.getRemoteAddr(), patient, NoteAuditData.describe(found.note()));
        return "casemgmt/historyview";
    }

    /** The notes that were ever filed under one of the issues, also those that are not any more. */
    @GetMapping("/CaseManagementEntryIssueHistory")
    @RequiresPrivilege(READ_DEMOGRAPHIC)
    public String issueHistory(@RequestParam("issueIds") String issueIds, LoggedInInfo user, Locale locale, Model model,
            HttpServletRequest request) {
        String patient = requireReadableChart(user, request);
        List<CaseManagementNote> notes = caseManagement.getIssueHistory(issueIds, patient);
        if (notes == null || !allOf(patient, notes) || !mayReadAll(user, notes, ChartProgramContext.resolve(request))) {
            throw refused();
        }

        List<CaseManagementNote> shown = new ArrayList<>();
        List<Boolean> current = new ArrayList<>();
        for (CaseManagementNote note : notes) {
            CaseManagementNote latest = caseManagement.getMostRecentNote(note.getUuid());
            if (!latest.isLocked()) {
                shown.add(note);
                current.add(latest.getUpdate_date().compareTo(note.getUpdate_date()) <= 0);
            }
        }
        String demoName = caseManagement.getDemoName(patient);
        String title = issueNames(issueIds) + " " + text(locale, "encounter.history.title");
        model.addAttribute(PATIENT_NAME, demoName);
        model.addAttribute(HISTORY, shown);
        model.addAttribute("current", current);
        model.addAttribute("title", title);
        model.addAttribute("page", ShowHistoryViewModel.assemble(title, demoName, shown, current, false,
                providerManager, locale));
        return VERSIONS;
    }

    /** What the user may see of a note: its versions, or those that were shared with the patient. */
    private record NoteVersions(String patient, long noteId, CaseManagementNote note, List<CaseManagementNote> versions,
                                boolean shared) {
    }

    private NoteVersions readableVersions(long noteId, LoggedInInfo user, HttpServletRequest request) {
        if (noteId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String patient = requireReadableChart(user, request);
        CaseManagementNote note = caseManagement.getNote(Long.toString(noteId));
        if (note == null || !StringUtils.isNumeric(note.getDemographic_no())) {
            throw refused();
        }
        boolean shared = !patient.equals(note.getDemographic_no());
        List<CaseManagementNote> versions = shared
                ? sharedVersions(Integer.valueOf(patient), noteId, note)
                : caseManagement.getHistory(Long.toString(noteId));
        if (versions == null || versions.isEmpty() || !allOf(note.getDemographic_no(), versions)) {
            throw refused();
        }
        if (!shared && !mayReadAll(user, versions, ChartProgramContext.resolve(request))) {
            throw refused();
        }
        return new NoteVersions(patient, noteId, note, versions, shared);
    }

    /** The checks before the first look at a note: rights for the patient, the lock of the record, the program. */
    private String requireReadableChart(LoggedInInfo user, HttpServletRequest request) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        for (String object : CHART_OBJECTS) {
            if (!security.hasPrivilege(user, object, SecurityInfoManager.READ, patient)) {
                throw refused();
            }
        }
        if (!security.isAllowedAccessToPatientRecord(user, Integer.valueOf(patient))
                || !caseManagement.isClientInProgramDomain(user.getLoggedInProviderNo(), patient)) {
            throw refused();
        }
        return patient;
    }

    /**
     * The versions of a group note that a link gives to this patient, up to the chosen one. A link stands for one saved
     * version and not for the others of the note, and it needs no access to the chart of the patient who owns the note.
     */
    private List<CaseManagementNote> sharedVersions(Integer patient, long chosen, CaseManagementNote note) {
        if (!Objects.equals(chosen, note.getId())
                || !preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)) {
            return List.of();
        }
        Set<Long> linked = groupNotes.findLinksByDemographic(patient).stream()
                .filter(link -> link.isActive() && patient.equals(link.getDemographicNo()))
                .map(GroupNoteLink::getNoteId).filter(Objects::nonNull).map(Integer::longValue)
                .collect(Collectors.toSet());
        if (!linked.contains(chosen)) {
            return List.of();
        }
        List<CaseManagementNote> versions = StringUtils.isBlank(note.getUuid())
                ? List.of(note) : caseManagement.getHistory(Long.toString(chosen));
        if (!allOf(note.getDemographic_no(), versions)
                || versions.stream().anyMatch(version -> !Objects.equals(note.getUuid(), version.getUuid()))) {
            throw refused();
        }
        List<CaseManagementNote> visible = versions.stream()
                .filter(version -> version.getId() != null && version.getId() <= chosen && linked.contains(version.getId()))
                .map(ChartNoteHistoryController::withoutOlderText).toList();
        return visible.stream().anyMatch(version -> Objects.equals(chosen, version.getId())) ? visible : List.of();
    }

    /** A copy without the text of the versions before it: some of them may not be shared. */
    private static CaseManagementNote withoutOlderText(CaseManagementNote version) {
        CaseManagementNote copy = version.copyForRevision();
        copy.setId(version.getId());
        copy.setHistory(null);
        return copy;
    }

    /** Shows nothing if the reading cannot be entered in the log. */
    private String showVersions(NoteVersions found, LoggedInInfo user, Locale locale, Model model) {
        LogAction.addLogStrict(user, LogConst.READ, LogConst.CON_CME_NOTE, Long.toString(found.noteId()),
                found.patient(), null);
        String demoName = caseManagement.getDemoName(found.patient());
        String title = text(locale, "encounter.noteHistory.title");
        model.addAttribute(PATIENT_NAME, demoName);
        model.addAttribute(HISTORY, found.versions());
        model.addAttribute("showStoredNoteHistory", !found.shared());
        model.addAttribute("title", title);
        model.addAttribute("page", ShowHistoryViewModel.assemble(title, demoName, found.versions(), null,
                !found.shared(), providerManager, locale));
        return VERSIONS;
    }

    /** Whether the filter of the chart (role, program, facility) lets the user read every one of the notes. */
    private boolean mayReadAll(LoggedInInfo user, List<CaseManagementNote> notes, String program) {
        return caseManagement.filterNotes(user, user.getLoggedInProviderNo(), notes, program).size() == notes.size();
    }

    private static boolean allOf(String patient, List<CaseManagementNote> notes) {
        return notes.stream().allMatch(note -> note != null && patient.equals(note.getDemographic_no()));
    }

    private String issueNames(String issueIds) {
        return Stream.of(issueIds.split(",")).map(String::trim).filter(id -> !id.isEmpty())
                .map(caseManagement::getIssue).filter(Objects::nonNull).map(Issue::getDescription)
                .collect(Collectors.joining(", "));
    }

    private static String text(Locale locale, String key) {
        return ResourceBundle.getBundle("oscarResources", locale).getString(key);
    }

    private static ResponseStatusException refused() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
