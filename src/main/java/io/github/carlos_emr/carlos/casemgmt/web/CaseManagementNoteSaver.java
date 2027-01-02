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
 * Modifications by CARLOS Contributors, 2026.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.casemgmt.service.PatientIssuesChangedException;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Non-bean request helper coordinating a full-form chart note save under its verified lock.
 * Kept outside {@link CaseManagementEntrySupport} so the Spring service bean does not appear to
 * combine lock acquisition and note saving as two transactions inside one service method.
 *
 * @since 2026-12-31
 */
final class CaseManagementNoteSaver {

    private final CaseManagementEntrySupport support;

    CaseManagementNoteSaver(CaseManagementEntrySupport support) {
        this.support = support;
    }

    /**
     * Saves a full-form note revision while holding its verified note lock.
     *
     * @param stagedSave CaseManagementEntrySupport.StagedFullNoteSave authorized editor and owned lock prepared by {@link CaseManagementEntrySupport}
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response for statuses and conflict headers
     * @param removedIssue CaseManagementIssue optional issue excluded during deletion
     * @param claim FormSubmissionGuard.Claim optional duplicate-submission claim for Sign &amp; Save
     * @return CaseManagementEntrySupport.NoteSaveResult saved note ID and entity, or {@code REJECTED}
     * @throws Exception if the underlying persistence operation throws an unexpected failure
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive form flags and null/empty sentinels; provider identities and secrets are not case-folded")
    CaseManagementEntrySupport.NoteSaveResult save(CaseManagementEntrySupport.StagedFullNoteSave stagedSave,
                                                   HttpServletRequest request,
                                                   HttpServletResponse response,
                                                   CaseManagementIssue removedIssue,
                                                   FormSubmissionGuard.Claim claim) throws Exception {
        LoggedInInfo loggedInInfo = stagedSave.loggedInInfo();
        String providerNo = stagedSave.providerNo();
        HttpSession session = stagedSave.session();
        String demo = stagedSave.demo();
        CaseManagementEntryFormBean sessionFrm = stagedSave.sessionFrm();
        CaseManagementNote opened = stagedSave.opened();
        Integer selectedDraft = stagedSave.selectedDraft();
        CaseManagementNote note = stagedSave.note();
        CasemgmtNoteLock selectedLock = stagedSave.selectedLock();
        List<CheckBoxBean> checklist = sessionFrm.getIssueCheckList();
        List<CheckBoxBean> checkedlist = checklist == null ? null : new ArrayList<>(checklist);
        if (!CaseManagementEntrySupport.matchesRenderedIssueChecklist(request, checkedlist)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
        }
        String noteTxt = StringUtils.trimToNull(request.getParameter("caseNote_note"));
        if (noteTxt == null || noteTxt.isEmpty()) {
            return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
        }

        Date dateObserve;
        try {
            dateObserve = NoteObservationDate.parse(
                    request.getParameter("observation_date"), LocaleUtils.resolveBundleLocale(request));
            if (support.rejectFutureObservationDate(request, response, dateObserve)) {
                return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
            }
        } catch (ParseException unreadable) {
            support.rejectObservationDate(request, response);
            return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
        }

        CaseManagementEntrySupport.NoteTimes times = support.readNoteTimes(request, response, true);
        if (times == null) {
            return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
        }

        support.bindNoteAppointment(request, note);
        note.setNote(noteTxt);

        Provider provider = loggedInInfo.getLoggedInProvider();
        String userName = provider != null ? provider.getFullName() : "";

        CaseManagementManager caseManagementMgr = support.caseManagementMgr();
        CaseManagementCPP cpp = caseManagementMgr.getCPP(demo);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(demo);
        }
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- ChartSessionKeys accepts only a digits-only patient number
        String lastSavedNoteString = (String) session.getAttribute(ChartSessionKeys.lastSavedNoteText(demo));

        String encounterType = request.getParameter("caseNote.encounter_type");
        if (encounterType != null) {
            note.setEncounter_type(encounterType);
        }

        times.applyTo(note);

        String sign = request.getParameter("sign");
        if (sign == null) {
            note.setSigning_provider_no("");
            note.setSigned(false);
            sessionFrm.setSign("off");
        } else if (sign.equalsIgnoreCase("persist")) {
            if (note.isSigned()) {
                note.setSigning_provider_no(providerNo);
                note.setSigned(true);
            } else {
                note.setSigning_provider_no("");
                note.setSigned(false);
                sessionFrm.setSign("off");
            }
        } else if (sign.equalsIgnoreCase("on")) {
            note.setSigning_provider_no(providerNo);
            note.setSigned(true);
        } else {
            note.setSigning_provider_no("");
            note.setSigned(false);
            sessionFrm.setSign("off");
        }

        note.setProviderNo(providerNo);
        if (provider != null) {
            note.setProvider(provider);
        }

        if (note.getProgram_no() == null || note.getProgram_no().isEmpty() || "0".equals(note.getProgram_no())) {
            String programId = ChartProgramContext.resolve(request);
            if (programId == null || "null".equalsIgnoreCase(programId)) {
                programId = new EctProgram(session).getProgram(providerNo);
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                ChartProgramContext.remember(request, programId);
            }
            note.setProgram_no(programId);
        }

        List<CaseManagementIssue> issuelist = new ArrayList<>();
        Set<CaseManagementIssue> issueset = new HashSet<>();
        Map<CheckBoxBean, CaseManagementIssue> listed = new LinkedHashMap<>();
        String ongoing = "";
        note.setIssues(issueset);
        if (checkedlist != null) {
            ongoing = support.prepareCheckedIssues(request, demo, issuelist, checkedlist, issueset, listed, ongoing,
                    removedIssue);
        }

        if (removedIssue != null && checkedlist != null) {
            checkedlist.removeIf(checkbox -> removedIssue.getId().equals(checkbox.getIssue().getId()));
        }

        sessionFrm.setIssueCheckList(checkedlist);
        note.setIssues(issueset);

        String noteString = CaseManagementEntrySupport.removeCurrentIssue(note.getNote());
        note.setNote(noteString);

        String resident = request.getParameter("resident");
        if (resident != null && !"null".equalsIgnoreCase(resident) && !resident.isEmpty()) {
            String reviewer = request.getParameter("reviewer");
            String residentMsg = "";
            if (!"null".equalsIgnoreCase(reviewer) && !StringUtils.isEmpty(reviewer)) {
                ProviderData providerData = support.providerDataDao().find(reviewer);
                residentMsg = "\n\n***Reviewed with " + providerData.getLastName() + ", "
                        + providerData.getFirstName() + "***\n";
            }
            String supervisor = request.getParameter("supervisor");
            if (!"null".equalsIgnoreCase(supervisor) && !StringUtils.isEmpty(supervisor)) {
                ProviderData providerData = support.providerDataDao().find(supervisor);
                residentMsg = "\n\n***Not yet verified by " + providerData.getLastName() + ", "
                        + providerData.getFirstName() + "***\n";
            }
            note.setNote(note.getNote() + residentMsg);
        }

        String includeIssue = request.getParameter("includeIssue");
        if (includeIssue == null || !includeIssue.equals("on")) {
            note.setIncludeissue(false);
            sessionFrm.setIncludeIssue("off");
        } else {
            note.setIncludeissue(true);
            String issueString = CaseManagementEntrySupport.createIssueString(issueset);
            String currentText = note.getNote();
            int index = currentText.indexOf("\n[[");
            if (index >= 0) {
                note.setNote(currentText.substring(0, index) + issueString + currentText.substring(index + 1));
            } else {
                note.setNote(currentText + issueString);
            }
        }

        String verifyStr = request.getParameter("verify");
        boolean verify = verifyStr != null && verifyStr.equalsIgnoreCase("on");

        Date now = new Date();
        if (dateObserve != null) {
            note.setObservation_date(dateObserve);
        } else if ((note.getId() == null || note.getId() <= 0) && note.getObservation_date() == null) {
            note.setObservation_date(now);
        }
        note.setUpdate_date(now);

        try {
            CaseManagementNote submitted = note;
            CaseManagementCPP chartSummary = cpp;
            String ongoingIssues = ongoing;
            boolean verified = verify;
            String draftProgram = ChartProgramContext.resolve(request);
            Integer openedDraftId = support.openedDraftId(request, demo);
            note = caseManagementMgr.saveWithOwnedNoteLock(selectedLock, support.replacingGroupNoteCopies(request,
                    note.getId(), () -> {
                        if (claim != null) {
                            claim.storageStarted();
                        }
                        if (openedDraftId != null) {
                            return caseManagementMgr.saveCaseManagementNote(loggedInInfo, submitted, issuelist,
                                    chartSummary, ongoingIssues, verified, request.getLocale(), now, userName,
                                    providerNo, request.getRemoteAddr(), lastSavedNoteString, draftProgram,
                                    removedIssue, openedDraftId);
                        }
                        return removedIssue == null
                                ? caseManagementMgr.saveCaseManagementNote(loggedInInfo, submitted, issuelist,
                                chartSummary, ongoingIssues, verified, request.getLocale(), now, userName,
                                providerNo, request.getRemoteAddr(), lastSavedNoteString, draftProgram)
                                : caseManagementMgr.saveCaseManagementNote(loggedInInfo, submitted, issuelist,
                                chartSummary, ongoingIssues, verified, request.getLocale(), now, userName,
                                providerNo, request.getRemoteAddr(), lastSavedNoteString, draftProgram,
                                removedIssue);
                    }, CaseManagementNote::getId), CaseManagementNote::getId);
        } catch (NoteLockLostException lost) {
            response.setHeader("X-Carlos-Note-Lock-Lost", "true");
            sessionFrm.retainFailedSaveText(opened, selectedDraft, note.getNote());
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
        } catch (RuntimeException e) {
            if (!CaseManagementEntrySupport.isIssuesConflict(e)) {
                throw e;
            }
            if (e instanceof PatientIssuesChangedException) {
                CaseManagementEntrySupport.markIssuesChanged(response);
            }
            sessionFrm.retainFailedSaveText(opened, selectedDraft, note.getNote());
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return CaseManagementEntrySupport.NoteSaveResult.REJECTED;
        }
        if (claim != null) {
            claim.saved(ChartNoteSubmission.of(request, note.getId()).result());
        }
        listed.forEach((entry, saved) -> {
            if (saved == null) {
                checkedlist.remove(entry);
            } else {
                support.showStored(request, entry, saved);
            }
        });
        if (checkedlist != null) {
            CaseManagementEntrySupport.removeRepeatedIssues(checkedlist);
        }
        caseManagementMgr.getEditors(note);
        sessionFrm.advanceIfSelected(opened, selectedDraft, note);

        selectedLock.setNoteId(note.getId());
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session lock keyed by validated patient
        CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock" + demo);
        if (cached != null && Objects.equals(cached.getId(), selectedLock.getId())) {
            cached.setNoteId(note.getId());
        }

        return new CaseManagementEntrySupport.NoteSaveResult(note.getId(), note);
    }
}
