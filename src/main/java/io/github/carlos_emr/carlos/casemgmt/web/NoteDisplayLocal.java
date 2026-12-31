/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.CppUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;

public class NoteDisplayLocal implements NoteDisplay {
    private CaseManagementNote caseManagementNote;
    // ChartNotesAjax owns these display objects. Never put this snapshot on a session or managed note.
    private boolean linkLoaded;
    private CaseManagementNoteLink latestLink;
    private boolean editable = false;
    private boolean readonly;
    private boolean groupNote;
    private boolean newerRevision;
    private String location;
    private boolean isCpp = false;

    private final List<CaseManagementIssue> caseManagementIssues;
    private final List<String> timelineEditorNames;

    public NoteDisplayLocal(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote) {
        this(loggedInInfo, caseManagementNote, caseManagementNote.getId() == null ? List.of()
                : SpringUtils.getBean(CaseManagementIssueNotesDao.class).getNoteIssues(caseManagementNote.getId().intValue()));
    }

    /** Build a display from the issue associations already read for the authorized page. */
    public NoteDisplayLocal(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote, List<CaseManagementIssue> issues) {
        this(loggedInInfo, caseManagementNote, issues, null);
    }

    /** Keep page-specific names on the display, separate from the note's full provider list. */
    public NoteDisplayLocal(LoggedInInfo loggedInInfo, CaseManagementNote caseManagementNote,
                            List<CaseManagementIssue> issues, List<String> editorNames) {
        this.timelineEditorNames = editorNames;
        this.caseManagementNote = caseManagementNote;
        this.caseManagementIssues = issues;
        this.isCpp = calculateIsCpp();
        if (loggedInInfo != null)
            editable = !caseManagementNote.isSigned() || (loggedInInfo.getLoggedInProviderNo().equals(caseManagementNote.getProviderNo()) && !caseManagementNote.isLocked());


    }

    public boolean containsIssue(String issueCode) {
        if (this.caseManagementIssues == null) {
            return false;
        }


        for (CaseManagementIssue caseManagementIssue : this.caseManagementIssues) {
            if (caseManagementIssue.getIssue().getCode().equals(issueCode)) {
                return (true);
            }
        }
        return false;
    }

    private boolean calculateIsCpp() {
        if (this.caseManagementIssues == null) {
            return false;
        }

        for (CaseManagementIssue caseManagementIssue : this.caseManagementIssues) {
            for (int cppIdx = 0; cppIdx < CppUtils.cppCodes.length; cppIdx++) {
                if (caseManagementIssue.getIssue().getCode().equals(CppUtils.cppCodes[cppIdx])) {
                    return (true);
                }
            }
        }

        return (false);
    }

    public void setReadOnly(boolean ro) {
        readonly = ro;
    }

    public String getEncounterType() {
        return (caseManagementNote.getEncounter_type());
    }

    public boolean getHasHistory() {
        return (caseManagementNote.getHasHistory());
    }

    public String getLocation() {
        if (location != null) return location;
        return ("local");
    }

    public String getNote() {
        return (caseManagementNote.getNote());
    }

    public Integer getNoteId() {
        if (caseManagementNote.getId() == null) {
            return null;
        }
        return (caseManagementNote.getId().intValue());
    }

    public Date getObservationDate() {
        return (caseManagementNote.getObservation_date());
    }

    public String getProgramName() {
        return (caseManagementNote.getProgramName());
    }

    public String getProviderName() {
        return (caseManagementNote.getProviderName());
    }

    public String getProviderNo() {
        return (caseManagementNote.getProviderNo());
    }

    public String getRevision() {
        return (caseManagementNote.getRevision());
    }

    public String getRoleName() {
        return (caseManagementNote.getRoleName());
    }

    public String getStatus() {
        return (caseManagementNote.getStatus());
    }

    public Date getUpdateDate() {
        return (caseManagementNote.getUpdate_date());
    }

    public String getUuid() {
        return (caseManagementNote.getUuid());
    }

    Long localNoteId() {
        return caseManagementNote.getId();
    }

    /** A null result is a known absence, distinct from displays that still use lazy lookups. */
    void setLatestLink(CaseManagementNoteLink link) {
        latestLink = link;
        linkLoaded = true;
    }

    private boolean linkedTo(Integer type) {
        return latestLink != null && type.equals(latestLink.getTableName());
    }

    public boolean isDocument() {
        return linkLoaded ? linkedTo(CaseManagementNoteLink.DOCUMENT) : caseManagementNote.isDocumentNote();
    }

    public boolean isEformData() {
        return linkLoaded ? linkedTo(CaseManagementNoteLink.EFORMDATA) : caseManagementNote.isEformData();
    }

    public boolean isEmailNote() {
        return linkLoaded ? linkedTo(CaseManagementNoteLink.EMAIL) : caseManagementNote.isEmailNote();
    }

    public CaseManagementNoteLink getNoteLink() {
        if (linkLoaded) {
            return latestLink;
        }
        CaseManagementNoteLinkDAO cmDao = (CaseManagementNoteLinkDAO) SpringUtils.getBean(CaseManagementNoteLinkDAO.class);
        return cmDao.getLastLinkByNote(caseManagementNote.getId());
    }

    public boolean isRxAnnotation() {
        return linkLoaded ? linkedTo(CaseManagementNoteLink.DRUGS) : caseManagementNote.isRxAnnotation();
    }

    public RxPrescriptionData.Prescription getRxFromAnnotation(CaseManagementNoteLink cmnl) {
        if (linkLoaded) {
            return isRxAnnotation() ? caseManagementNote.loadLinkedPrescription(latestLink) : null;
        }
        return caseManagementNote.getRxFromAnnotation(cmnl);
    }

    public boolean isEditable() {
        return (editable);
    }

    public boolean isLocked() {
        return (caseManagementNote.isLocked());
    }

    public boolean isSigned() {
        return (caseManagementNote.isSigned());
    }

    public ArrayList<String> getEditorNames() {
        if (timelineEditorNames != null) return new ArrayList<>(timelineEditorNames);
        ArrayList<String> editorNames = new ArrayList<String>();

        for (Provider provider : caseManagementNote.getEditors())
            editorNames.add(provider.getFormattedName());

        return (editorNames);
    }

    @Override
    public String getEncounterTime() {
        StringBuilder et = new StringBuilder();

        if (caseManagementNote.getHourOfEncounterTime() != null) {
            et.append(caseManagementNote.getHourOfEncounterTime());
            et.append(":");
        }

        if (caseManagementNote.getMinuteOfEncounterTime() != null) {
            et.append(caseManagementNote.getMinuteOfEncounterTime());
        }

        return et.toString();
    }

    @Override
    public String getEncounterTransportationTime() {
        StringBuilder et = new StringBuilder();

        if (caseManagementNote.getHourOfEncTransportationTime() != null) {
            et.append(caseManagementNote.getHourOfEncTransportationTime());
            et.append(":");
        }

        if (caseManagementNote.getMinuteOfEncTransportationTime() != null) {
            et.append(caseManagementNote.getMinuteOfEncTransportationTime());
        }

        return et.toString();
    }


    public ArrayList<String> getIssueDescriptions() {
        ArrayList<String> issueDescriptions = new ArrayList<String>();

        // Unsaved drafts have only in-memory links. Persisted notes use the
        // same snapshot as the CPP flags, including on a detached timeline.
        Collection<CaseManagementIssue> issues = caseManagementNote.getId() == null
                ? caseManagementNote.getIssues() : caseManagementIssues;
        if (issues != null) {
            // The legacy link table permits duplicate pairs. Preserve the
            // original Set semantics of CaseManagementNote.issues.
            for (CaseManagementIssue issue : new LinkedHashSet<>(issues)) {
                issueDescriptions.add(issue.getIssue().getDescription());
            }
        }

        return (issueDescriptions);
    }

    public boolean isReadOnly() {
        return readonly;
    }

    public boolean isGroupNote() {
        return groupNote;
    }

    public void setGroupNote(boolean groupNote) {
        this.groupNote = groupNote;
    }

    @Override
    public boolean hasNewerRevision() {
        return newerRevision;
    }

    public void setNewerRevision(boolean newerRevision) {
        this.newerRevision = newerRevision;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public boolean isCpp() {
        return (isCpp);
    }

    public boolean isEncounterForm() {
        return false;
    }

    public boolean isInvoice() {
        return false;
    }

    public boolean isTicklerNote() {
        return containsIssue("TicklerNote");
    }

    public boolean isExternalNote() {
        return containsIssue("ExternalNote");
    }

    @Override
    public Integer getAppointmentNo() {
        return caseManagementNote.getAppointmentNo();
    }
}
