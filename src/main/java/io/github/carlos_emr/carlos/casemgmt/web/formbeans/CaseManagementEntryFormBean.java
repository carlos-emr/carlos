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

package io.github.carlos_emr.carlos.casemgmt.web.formbeans;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.web.CheckBoxBean;
import io.github.carlos_emr.carlos.casemgmt.web.CheckIssueBoxBean;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

/**
 * Retains the note editor's note, CPP, issue selections and submitted form fields between requests.
 * The entry action stores it under {@code ChartProgramContext.formKey}: patient and authenticated
 * chart context for current callers, or the patient-only key for legacy callers. Request rendering
 * also exposes the selected form as {@code caseManagementEntryForm}.
 *
 * <p>The form and its editor model are serializable so an HTTP session can be passivated or restored;
 * the explicit serial version gives the form a stable serialization identity. Stored form fields do
 * not replace the controller's patient, program, permission or note-lock validation.</p>
 */
public class CaseManagementEntryFormBean implements Serializable {
    private static final long serialVersionUID = 1L;

    // The form monitor protects the note and its draft selection across chart and Rx requests.
    private CaseManagementNote caseNote;
    private boolean restoredDraftPending;
    private Integer selectedDraftId;
    private volatile boolean lockPending;
    private volatile String pageId;
    private volatile long lastUsed = System.currentTimeMillis();
    private boolean unsavedText;
    private CaseManagementCPP cpp;
    private String demoNo;
    private String noteId;
    private List<CheckBoxBean> issueCheckList;
    private CheckIssueBoxBean[] newIssueCheckList;
    private List newIssueList;
    private String sign;
    private String includeIssue;
    private String method;
    private String showList;
    private String searString;
    private String deleteId;
    private String lineId;
    private String demographicNo;
    private String providerNo;
    private String programNo;
    private String demoName;
    private String caseNote_note;
    private String caseNote_history;
    private String chain;
    private String appointmentNo;
    private String appointmentDate;
    private String startTime;
    private String billRegion;
    private String apptProvider;
    private String providerview;

    private String observation_date;

    private boolean groupNote;
    private String[] groupNoteClientIds;
    private int groupNoteTotalAnonymous;

    private Integer hourOfEncounterTime;
    private Integer minuteOfEncounterTime;
    private Integer hourOfEncTransportationTime;
    private Integer minuteOfEncTransportationTime;

    public CaseManagementEntryFormBean() {
        super();
        this.caseNote = new CaseManagementNote();
    }

    public String getObservation_date() {
        return this.observation_date;
    }

    public void setObservation_date(String date) {
        this.observation_date = date;
    }

    public String getCaseNote_history() {
        return caseNote_history;
    }

    public void setCaseNote_history(String caseNote_history) {
        this.caseNote_history = caseNote_history;
    }

    public String getDeleteId() {
        return deleteId;
    }

    public void setDeleteId(String deleteId) {
        this.deleteId = deleteId;
    }

    public String getIncludeIssue() {
        return includeIssue;
    }

    public void setIncludeIssue(String includeIssue) {
        this.includeIssue = includeIssue;
    }

    public List<CheckBoxBean> getIssueCheckList() {
        return issueCheckList;
    }

    public void setIssueCheckList(List<CheckBoxBean> issueCheckList) {
        this.issueCheckList = issueCheckList;
    }

    public String getLineId() {
        return lineId;
    }

    public void setLineId(String lineId) {
        this.lineId = lineId;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public CheckIssueBoxBean[] getNewIssueCheckList() {
        return newIssueCheckList;
    }

    public void setNewIssueCheckList(CheckIssueBoxBean[] newIssueCheckList) {
        this.newIssueCheckList = newIssueCheckList;
    }

    public List getNewIssueList() {
        return newIssueList;
    }

    public void setNewIssueList(List newIssueList) {
        this.newIssueList = newIssueList;
    }

    public String getNoteId() {
        return noteId;
    }

    public void setNoteId(String noteId) {
        this.noteId = noteId;
    }

    public String getSearString() {
        return searString;
    }

    public void setSearString(String searString) {
        this.searString = searString;
    }

    public String getShowList() {
        return showList;
    }

    public void setShowList(String showList) {
        this.showList = showList;
    }

    public String getSign() {
        return sign;
    }

    public void setSign(String sign) {
        this.sign = sign;
    }

    public synchronized CaseManagementNote getCaseNote() {
        return caseNote;
    }

    public synchronized void setCaseNote(CaseManagementNote caseNote) {
        this.caseNote = caseNote;
        restoredDraftPending = false;
        selectedDraftId = null;
        unsavedText = false;
    }

    /** Database identity from restore or a committed autosave, never bound from a request. */
    public synchronized void trackDraft(Integer id) {
        selectedDraftId = id;
    }

    /** The note and the draft that the editor shows. */
    public record Selection(CaseManagementNote note, Integer draftId) { }

    /** Both are read together: an autosave can replace the draft, and the user can switch to another note. */
    public synchronized Selection selection() {
        return new Selection(caseNote, selectedDraftId);
    }

    /** Called only while holding the form monitor. A newer autosave or editor switch wins. */
    private boolean stillSelected(CaseManagementNote opened, Integer draftId) {
        return caseNote == opened && Objects.equals(selectedDraftId, draftId);
    }

    public synchronized void advanceIfSelected(CaseManagementNote opened, Integer draftId, CaseManagementNote saved) {
        if (stillSelected(opened, draftId)) setCaseNote(saved);
    }

    /** Preserve recovery text without publishing any uncommitted signature, issue or date changes. */
    public synchronized void retainFailedSaveText(CaseManagementNote opened, Integer draftId, String text) {
        if (stillSelected(opened, draftId)) setCaseNote_note(text);
    }

    /** A late cancel must not detach a newer autosave in this window. */
    public synchronized void forgetDraft(int discardedId) {
        if (Objects.equals(selectedDraftId, discardedId)) {
            selectedDraftId = null;
            restoredDraftPending = false;
        }
    }

    public synchronized Integer selectedDraftId() {
        return selectedDraftId;
    }

    /** Whether this editor opened on recovered text that differs from the stored note. */
    public synchronized boolean isRestoredDraftPending() {
        return restoredDraftPending;
    }

    public synchronized void setRestoredDraftPending(boolean restoredDraftPending) {
        this.restoredDraftPending = restoredDraftPending;
    }

    /** Whether a plain link opened this editor and its note is not locked until it is first changed. */
    public boolean isLockPending() {
        return lockPending;
    }

    public void setLockPending(boolean lockPending) {
        this.lockPending = lockPending;
    }

    /** The chart page this editor was rendered on. A page that is loaded again has another one. */
    public String getPageId() {
        return pageId;
    }

    public void setPageId(String pageId) {
        this.pageId = pageId;
    }

    /** The window of this editor is still open. */
    public void touch() {
        lastUsed = System.currentTimeMillis();
    }

    /** Whether this form, or a draft it leads to, holds text that is in no saved note. */
    public synchronized boolean holdsUnsavedWork() {
        return selectedDraftId != null || restoredDraftPending || unsavedText;
    }

    /** Whether this is a new note without any of the provider's work, and nobody used it since then. */
    public synchronized boolean isUnusedNewNote(long since) {
        return lastUsed < since && !holdsUnsavedWork() && !groupNote
                && (caseNote == null || caseNote.getId() == null || caseNote.getId() <= 0);
    }

    public String getDemoNo() {
        return demoNo;
    }

    public void setDemoNo(String demoNo) {
        this.demoNo = demoNo;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getDemoName() {
        return demoName;
    }

    public void setDemoName(String demoName) {
        this.demoName = demoName;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getProgramNo() {
        return programNo;
    }

    public void setProgramNo(String programNo) {
        this.programNo = programNo;
    }


    public CaseManagementCPP getCpp() {
        return cpp;
    }

    public void setCpp(CaseManagementCPP cpp) {
        this.cpp = cpp;
    }

    public synchronized String getCaseNote_note() {
        this.caseNote_note = getCaseNote().getNote();
        return caseNote_note;
    }

    public synchronized void setCaseNote_note(String caseNote_note) {
        unsavedText |= !Objects.equals(StringUtils.trimToEmpty(this.caseNote.getNote()), StringUtils.trimToEmpty(caseNote_note));
        this.caseNote.setNote(caseNote_note);
        this.caseNote_note = caseNote_note;
    }

    public String getChain() {
        return chain;
    }

    public void setChain(String chain) {
        this.chain = chain;
    }

    public String getAppointmentNo() {
        return appointmentNo;
    }

    public void setAppointmentNo(String appointmentNo) {
        this.appointmentNo = appointmentNo;
    }

    public String getAppointmentDate() {
        return this.appointmentDate;
    }

    public void setAppointmentDate(String appointmentDate) {
        this.appointmentDate = appointmentDate;
    }

    public String getStart_time() {
        return this.startTime;
    }

    public void setStart_time(String startTime) {
        this.startTime = startTime;
    }

    public String getBillRegion() {
        return this.billRegion;
    }

    public void setBillRegion(String billRegion) {
        this.billRegion = billRegion;
    }

    public String getApptProvider() {
        return this.apptProvider;
    }

    public void setApptProvider(String apptProvider) {
        this.apptProvider = apptProvider;
    }

    public String getProviderview() {
        return this.providerview;
    }

    public void setProviderview(String providerview) {
        this.providerview = providerview;
    }

    public boolean isGroupNote() {
        return groupNote;
    }

    public void setGroupNote(boolean groupNote) {
        this.groupNote = groupNote;
    }

    public String[] getGroupNoteClientIds() {
        return groupNoteClientIds;
    }

    public void setGroupNoteClientIds(String[] groupNoteClientIds) {
        this.groupNoteClientIds = groupNoteClientIds;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public int getGroupNoteTotalAnonymous() {
        return groupNoteTotalAnonymous;
    }

    public void setGroupNoteTotalAnonymous(int groupNoteTotalAnonymous) {
        this.groupNoteTotalAnonymous = groupNoteTotalAnonymous;
    }

    public String getTrimmedNoteText() {
        return StringUtils.trimToNull(this.getCaseNote_note());
    }

    public Integer getHourOfEncounterTime() {
        return hourOfEncounterTime;
    }

    public void setHourOfEncounterTime(Integer hourOfEncounterTime) {
        this.hourOfEncounterTime = hourOfEncounterTime;
    }

    public Integer getMinuteOfEncounterTime() {
        return minuteOfEncounterTime;
    }

    public void setMinuteOfEncounterTime(Integer minuteOfEncounterTime) {
        this.minuteOfEncounterTime = minuteOfEncounterTime;
    }

    public Integer getHourOfEncTransportationTime() {
        return hourOfEncTransportationTime;
    }

    public void setHourOfEncTransportationTime(Integer hourOfEncTransportationTime) {
        this.hourOfEncTransportationTime = hourOfEncTransportationTime;
    }

    public Integer getMinuteOfEncTransportationTime() {
        return minuteOfEncTransportationTime;
    }

    public void setMinuteOfEncTransportationTime(Integer minuteOfEncTransportationTime) {
        this.minuteOfEncTransportationTime = minuteOfEncTransportationTime;
    }

}
