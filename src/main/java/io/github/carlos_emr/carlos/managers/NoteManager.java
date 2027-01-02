/**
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.enumerator.CppCode;
import io.github.carlos_emr.carlos.demographic.pageUtil.Util;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.CaseManagementIssueConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteExtTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;

/**
 * Spring service managing retrieval and REST transfer-object conversion of Cumulative
 * Patient Profile (CPP) encounter notes and their structured clinical extensions.
 *
 * @since 2026-12-19
 */
@Service
public class NoteManager {

    private static final String EXT_KEY_AGE_AT_ONSET = "Age at Onset";
    private static final String EXT_KEY_EXPOSURE_DETAIL = "Exposure Details";
    private static final String EXT_KEY_HIDE_CPP = "Hide Cpp";
    private static final String EXT_KEY_LIFE_STAGE = "Life Stage";
    private static final String EXT_KEY_PROBLEM_DESC = "Problem Description";
    private static final String EXT_KEY_PROBLEM_STATUS = "Problem Status";
    private static final String EXT_KEY_PROCEDURE_DATE = "Procedure Date";
    private static final String EXT_KEY_RELATIONSHIP = "Relationship";
    private static final String EXT_KEY_RESOLUTION_DATE = "Resolution Date";
    private static final String EXT_KEY_START_DATE = "Start Date";
    private static final String EXT_KEY_TREATMENT = "Treatment";

    @Autowired
    private CaseManagementManager caseManagementManager;

    @Autowired
    private ProgramManager2 programManager2;

    @Autowired
    private io.github.carlos_emr.carlos.PMmodule.service.ProgramManager programManager;

    @Autowired
    private CaseManagementNoteDAO caseManagementNoteDAO;

    @Autowired
    private IssueDAO issueDAO;

    /**
     * Retrieves all CPP notes for the given patient across all standard {@link CppCode} issue codes
     * and converts them to {@link NoteTo1} transfer objects.
     *
     * @param loggedInInfo LoggedInInfo the active provider session context
     * @param demographicNo Integer the patient demographic identifier
     * @return List&lt;NoteTo1&gt; converted CPP notes (never {@code null})
     */
    public List<NoteTo1> getCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo) {
        Collection<CaseManagementNote> notes =
                caseManagementNoteDAO.findNotesByDemographicAndIssueCode(demographicNo, CppCode.toArray());
        return visibleCppNotes(loggedInInfo, demographicNo, notes);
    }

    /**
     * Retrieves active CPP notes for the given patient using all default {@link CppCode} issue codes.
     *
     * @param loggedInInfo LoggedInInfo the active provider session context
     * @param demographicNo Integer the patient demographic identifier
     * @return List&lt;NoteTo1&gt; converted active CPP notes (never {@code null})
     */
    public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return getActiveCppNotes(loggedInInfo, demographicNo, null);
    }

    /**
     * Retrieves active CPP notes for the given patient filtered by the supplied issue codes
     * (or all default {@link CppCode} codes when {@code newCppCodes} is null or empty).
     *
     * @param loggedInInfo LoggedInInfo the active provider session context
     * @param demographicNo Integer the patient demographic identifier
     * @param newCppCodes String[] optional override array of issue codes
     * @return List&lt;NoteTo1&gt; converted active CPP notes (never {@code null})
     */
    public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo, String[] newCppCodes) {
        String[] issueIds = getIssueIds(newCppCodes);
        List<CaseManagementNote> notes =
                caseManagementNoteDAO.getActiveNotesByDemographic(String.valueOf(demographicNo), issueIds);
        return visibleCppNotes(loggedInInfo, demographicNo, notes);
    }

    /**
     * Converts a {@link CaseManagementNote} domain entity, its {@link CaseManagementNoteExt}
     * extension records, and its assigned issues into a {@link NoteTo1} transfer object.
     *
     * @param loggedInInfo LoggedInInfo the active provider session context
     * @param caseManagementNote CaseManagementNote the source domain note
     * @return NoteTo1 the populated transfer object
     */
    public NoteTo1 convertNote(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote) {
        NoteTo1 target = new NoteTo1();
        if (caseManagementNote == null) {
            target.setCpp(false);
            return target;
        }

        // Core NoteTo1 fields mapped in strict alphabetical order.
        target.setAppointmentNo(caseManagementNote.getAppointmentNo());
        target.setEncounterType(caseManagementNote.getEncounter_type());
        target.setHasHistory(caseManagementNote.getHasHistory());
        target.setIsSigned(caseManagementNote.isSigned());
        target.setLocked(caseManagementNote.isLocked());
        target.setNote(caseManagementNote.getNote());
        target.setNoteId(caseManagementNote.getId() != null ? caseManagementNote.getId().intValue() : null);
        target.setObservationDate(caseManagementNote.getObservation_date());
        target.setPosition(caseManagementNote.getPosition());
        target.setProgramName(caseManagementNote.getProgramName());
        target.setProviderName(caseManagementNote.getProviderName());
        target.setProviderNo(caseManagementNote.getProviderNo());
        target.setRevision(caseManagementNote.getRevision());
        target.setRoleName(caseManagementNote.getRoleName());
        target.setRxAnnotation(caseManagementNote.isRxAnnotation());
        target.setStatus(caseManagementNote.getStatus());
        target.setUpdateDate(caseManagementNote.getUpdate_date());
        target.setUuid(caseManagementNote.getUuid());

        target.setCpp(false);
        target.setNoteExt(buildNoteExtensions(caseManagementNote));
        populateIssues(loggedInInfo, caseManagementNote, target);
        return target;
    }

    /**
     * Checks whether the given {@link CaseManagementIssue} carries a standard {@link CppCode}.
     *
     * @param cme CaseManagementIssue the issue association to inspect
     * @return boolean {@code true} when {@code cme} and its underlying {@link Issue} match a {@link CppCode}
     */
    public boolean isCppCode(CaseManagementIssue cme) {
        return cme != null
                && cme.getIssue() != null
                && CppCode.toStringList().contains(cme.getIssue().getCode());
    }

    /**
     * Resolves issue database IDs as strings for the supplied CPP issue codes, falling back to
     * {@link CppCode#toArray()} when {@code newCppCodes} is null or empty.
     *
     * @param newCppCodes String[] optional issue code array
     * @return String[] array of stringified {@link Issue} IDs (never {@code null})
     */
    public String[] getIssueIds(String[] newCppCodes) {
        String[] codes = (newCppCodes != null && newCppCodes.length > 0) ? newCppCodes : CppCode.toArray();
        List<Issue> matchedIssues = issueDAO.findIssueByCode(codes);
        if (matchedIssues == null || matchedIssues.isEmpty()) {
            return new String[0];
        }
        List<String> resolvedIds = new ArrayList<>(matchedIssues.size());
        for (Issue issue : matchedIssues) {
            if (issue != null && issue.getId() != null) {
                resolvedIds.add(String.valueOf(issue.getId()));
            }
        }
        return resolvedIds.toArray(new String[0]);
    }

    private List<NoteTo1> visibleCppNotes(LoggedInInfo login, Integer patient, Collection<CaseManagementNote> notes) {
        if (notes == null || notes.isEmpty()) return List.of();
        String provider = login.getLoggedInProviderNo();
        String program = "0";
        if (io.github.carlos_emr.CarlosProperties.getInstance().isProgramsEnabled()) {
            if (!caseManagementManager.isClientInProgramDomain(provider, patient.toString())) return List.of();
            var current = programManager2.getCurrentProgramInDomain(login, provider);
            if (current != null && current.getProgramId() != null && current.getProgramId() > 0) {
                program = current.getProgramId().toString();
            } else {
                Integer fallback = programManager.getProgramIdByProgramName(io.github.carlos_emr.CarlosProperties.DEFAULT_PROGRAM_NAME);
                if (fallback != null && fallback > 0) program = fallback.toString();
            }
        }
        var unlocked = notes.stream().filter(note -> note != null && !note.isLocked()).toList();
        return convertNoteCollection(login, caseManagementManager.filterNotes(login, provider, unlocked, program));
    }

    private List<NoteTo1> convertNoteCollection(LoggedInInfo loggedInInfo, Collection<CaseManagementNote> notes) {
        List<NoteTo1> converted = new ArrayList<>();
        if (notes == null) {
            return converted;
        }
        for (CaseManagementNote note : notes) {
            converted.add(convertNote(loggedInInfo, note));
        }
        return converted;
    }

    private NoteExtTo1 buildNoteExtensions(CaseManagementNote note) {
        NoteExtTo1 noteExt = new NoteExtTo1();
        noteExt.setNoteId(note.getId());

        List<CaseManagementNoteExt> extensions = caseManagementManager.getExtByNote(note.getId());
        if (extensions == null) {
            return noteExt;
        }

        // Extension keys mapped via switch in strict alphabetical order.
        for (CaseManagementNoteExt ext : extensions) {
            if (ext == null || ext.getKeyVal() == null) {
                continue;
            }
            switch (ext.getKeyVal()) {
                case EXT_KEY_AGE_AT_ONSET:
                    noteExt.setAgeAtOnset(ext.getValue());
                    break;
                case EXT_KEY_EXPOSURE_DETAIL:
                    noteExt.setExposureDetail(ext.getValue());
                    break;
                case EXT_KEY_HIDE_CPP:
                    noteExt.setHideCpp(ext.getValue());
                    break;
                case EXT_KEY_LIFE_STAGE:
                    noteExt.setLifeStage(ext.getValue());
                    break;
                case EXT_KEY_PROBLEM_DESC:
                    noteExt.setProblemDesc(ext.getValue());
                    break;
                case EXT_KEY_PROBLEM_STATUS:
                    noteExt.setProblemStatus(ext.getValue());
                    break;
                case EXT_KEY_PROCEDURE_DATE:
                    noteExt.setProcedureDate(Util.readPartialDate(ext));
                    break;
                case EXT_KEY_RELATIONSHIP:
                    noteExt.setRelationship(ext.getValue());
                    break;
                case EXT_KEY_RESOLUTION_DATE:
                    noteExt.setResolutionDate(Util.readPartialDate(ext));
                    break;
                case EXT_KEY_START_DATE:
                    noteExt.setStartDate(Util.readPartialDate(ext));
                    break;
                case EXT_KEY_TREATMENT:
                    noteExt.setTreatment(ext.getValue());
                    break;
                default:
                    break;
            }
        }
        return noteExt;
    }

    private void populateIssues(LoggedInInfo loggedInInfo, CaseManagementNote note, NoteTo1 target) {
        Set<CaseManagementIssue> issues = note.getIssues();
        if (issues == null || issues.isEmpty()) {
            target.setSummaryCode("");
            return;
        }

        List<String> summaryCodes = new ArrayList<>(issues.size());
        List<CaseManagementIssue> cmIssues = new ArrayList<>(issues.size());
        for (CaseManagementIssue cmIssue : issues) {
            if (cmIssue == null) {
                continue;
            }
            cmIssues.add(cmIssue);
            if (isCppCode(cmIssue)) {
                target.setCpp(true);
            }
            if (cmIssue.getIssue() != null && cmIssue.getIssue().getCode() != null) {
                summaryCodes.add(cmIssue.getIssue().getCode());
            }
        }

        target.setSummaryCode(String.join(", ", summaryCodes));
        target.setAssignedIssues(new CaseManagementIssueConverter().getAllAsTransferObjects(loggedInInfo, cmIssues));
    }
}
