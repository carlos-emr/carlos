/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;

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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.CaseManagementIssueConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteExtTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;

/**
 * Service retrieving Cumulative Patient Profile (CPP) case-management notes and mapping them
 * to {@link NoteTo1} transfer objects without emitting PHI to application logs.
 *
 * @since 2026-12-19
 */
@Service
public class NoteManager {

    @Autowired
    private CaseManagementManager caseManagementManager;

    @Autowired
    private CaseManagementNoteDAO caseManagementNoteDAO;

    @Autowired
    private IssueDAO issueDAO;

    /**
     * Constructs a new {@link NoteManager} bean.
     */
    public NoteManager() {
    }

    /**
     * Retrieves all CPP notes for the given patient demographic across standard CPP issue codes.
     *
     * @param loggedInInfo current session context
     * @param demographicNo patient demographic number
     * @return converted list of {@link NoteTo1} records
     */
    public List<NoteTo1> getCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo) {
        Collection<CaseManagementNote> notes =
                caseManagementNoteDAO.findNotesByDemographicAndIssueCode(demographicNo, CppCode.toArray());
        return convertNotes(loggedInInfo, notes);
    }

    /**
     * Retrieves active CPP notes for the given patient using the default CPP issue codes.
     *
     * @param loggedInInfo current session context
     * @param demographicNo patient demographic number
     * @return converted list of active {@link NoteTo1} records
     */
    public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return getActiveCppNotes(loggedInInfo, demographicNo, null);
    }

    /**
     * Retrieves active CPP notes for the given patient matching either the supplied issue codes
     * or the default {@link CppCode} set when {@code newCppCodes} is null or empty.
     *
     * @param loggedInInfo current session context
     * @param demographicNo patient demographic number
     * @param newCppCodes optional override array of CPP issue codes
     * @return converted list of active {@link NoteTo1} records
     */
    public List<NoteTo1> getActiveCppNotes(LoggedInInfo loggedInInfo, Integer demographicNo, String[] newCppCodes) {
        String[] issueIds = getIssueIds(newCppCodes);
        Collection<CaseManagementNote> notes =
                caseManagementNoteDAO.getActiveNotesByDemographic(String.valueOf(demographicNo), issueIds);
        return convertNotes(loggedInInfo, notes);
    }

    /**
     * Converts a domain {@link CaseManagementNote} (including its extensions and assigned issues)
     * into a {@link NoteTo1} transfer object.
     *
     * @param loggedInInfo current session context
     * @param caseManagementNote source domain note
     * @return populated {@link NoteTo1} transfer object
     */
    public NoteTo1 convertNote(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote) {
        NoteTo1 target = new NoteTo1();
        if (caseManagementNote == null) {
            return target;
        }

        if (caseManagementNote.getId() != null) {
            target.setNoteId(caseManagementNote.getId().intValue());
        }
        target.setIsSigned(caseManagementNote.isSigned());
        target.setRevision(caseManagementNote.getRevision());
        target.setObservationDate(caseManagementNote.getObservation_date());
        target.setUpdateDate(caseManagementNote.getUpdate_date());
        target.setProviderName(caseManagementNote.getProviderName());
        target.setProviderNo(caseManagementNote.getProviderNo());
        target.setStatus(caseManagementNote.getStatus());
        target.setProgramName(caseManagementNote.getProgramName());
        target.setRoleName(caseManagementNote.getRoleName());
        target.setUuid(caseManagementNote.getUuid());
        target.setHasHistory(caseManagementNote.getHasHistory());
        target.setLocked(caseManagementNote.isLocked());
        target.setNote(caseManagementNote.getNote());
        target.setRxAnnotation(caseManagementNote.isRxAnnotation());
        target.setEncounterType(caseManagementNote.getEncounter_type());
        target.setPosition(caseManagementNote.getPosition());
        target.setAppointmentNo(caseManagementNote.getAppointmentNo());
        target.setCpp(false);

        NoteExtTo1 noteExt = buildNoteExt(caseManagementNote.getId());
        target.setNoteExt(noteExt);

        Set<CaseManagementIssue> issues = caseManagementNote.getIssues();
        List<CaseManagementIssue> cmIssues = new ArrayList<>();
        StringJoiner summaryJoiner = new StringJoiner(", ");
        if (issues != null) {
            for (CaseManagementIssue issue : issues) {
                if (issue == null) {
                    continue;
                }
                if (isCppCode(issue)) {
                    target.setCpp(true);
                }
                if (issue.getIssue() != null && issue.getIssue().getCode() != null) {
                    summaryJoiner.add(issue.getIssue().getCode());
                }
                cmIssues.add(issue);
            }
        }
        target.setSummaryCode(summaryJoiner.toString());
        target.setAssignedIssues(new CaseManagementIssueConverter().getAllAsTransferObjects(loggedInInfo, cmIssues));

        return target;
    }

    /**
     * Checks whether a case-management issue corresponds to a standard CPP code (case-sensitive).
     *
     * @param cme case-management issue to inspect
     * @return {@code true} if the issue's code is listed in {@link CppCode#toStringList()}
     */
    public boolean isCppCode(CaseManagementIssue cme) {
        return cme != null
                && cme.getIssue() != null
                && CppCode.toStringList().contains(cme.getIssue().getCode());
    }

    /**
     * Resolves issue database IDs as strings for the requested CPP codes (or default CPP codes).
     *
     * @param newCppCodes optional CPP issue codes
     * @return array of resolved issue ID strings
     */
    public String[] getIssueIds(String[] newCppCodes) {
        String[] codes = (newCppCodes != null && newCppCodes.length > 0)
                ? newCppCodes
                : CppCode.toArray();
        List<Issue> issues = issueDAO.findIssueByCode(codes);
        if (issues == null || issues.isEmpty()) {
            return new String[0];
        }
        String[] ids = new String[issues.size()];
        for (int i = 0; i < issues.size(); i++) {
            Issue issue = issues.get(i);
            ids[i] = issue != null && issue.getId() != null ? String.valueOf(issue.getId()) : "";
        }
        return ids;
    }

    private List<NoteTo1> convertNotes(LoggedInInfo loggedInInfo, Collection<CaseManagementNote> notes) {
        List<NoteTo1> converted = new ArrayList<>();
        if (notes == null) {
            return converted;
        }
        for (CaseManagementNote note : notes) {
            converted.add(convertNote(loggedInInfo, note));
        }
        return converted;
    }

    private NoteExtTo1 buildNoteExt(Long noteId) {
        NoteExtTo1 noteExt = new NoteExtTo1();
        noteExt.setNoteId(noteId);
        if (noteId == null) {
            return noteExt;
        }
        List<CaseManagementNoteExt> exts = caseManagementManager.getExtByNote(noteId);
        if (exts == null) {
            return noteExt;
        }
        for (CaseManagementNoteExt ext : exts) {
            if (ext == null || ext.getKeyVal() == null) {
                continue;
            }
            String key = ext.getKeyVal();
            if (CaseManagementNoteExt.STARTDATE.equals(key)) {
                noteExt.setStartDate(ext.getDateValueStr());
            } else if (CaseManagementNoteExt.RESOLUTIONDATE.equals(key)) {
                noteExt.setResolutionDate(ext.getDateValueStr());
            } else if (CaseManagementNoteExt.PROCEDUREDATE.equals(key)) {
                noteExt.setProcedureDate(ext.getDateValueStr());
            } else if (CaseManagementNoteExt.AGEATONSET.equals(key)) {
                noteExt.setAgeAtOnset(ext.getValue());
            } else if (CaseManagementNoteExt.TREATMENT.equals(key)) {
                noteExt.setTreatment(ext.getValue());
            } else if (CaseManagementNoteExt.PROBLEMSTATUS.equals(key)) {
                noteExt.setProblemStatus(ext.getValue());
            } else if (CaseManagementNoteExt.EXPOSUREDETAIL.equals(key)) {
                noteExt.setExposureDetail(ext.getValue());
            } else if (CaseManagementNoteExt.RELATIONSHIP.equals(key)) {
                noteExt.setRelationship(ext.getValue());
            } else if (CaseManagementNoteExt.LIFESTAGE.equals(key)) {
                noteExt.setLifeStage(ext.getValue());
            } else if (CaseManagementNoteExt.HIDECPP.equals(key)) {
                noteExt.setHideCpp(ext.getValue());
            } else if (CaseManagementNoteExt.PROBLEMDESC.equals(key)) {
                noteExt.setProblemDesc(ext.getValue());
            }
        }
        return noteExt;
    }
}
