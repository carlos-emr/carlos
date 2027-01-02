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
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.form.JSONUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.JsonUtil;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Endpoints for chart issue search, assignment, diagnosis replacement, deletion, status updates,
 * and tickler note saves. Holds no mutable per-request state.
 *
 * @since 2026-12-31
 */
@Controller
public class CaseManagementIssueController {

    private static final Logger logger = MiscUtils.getLogger();

    private final CaseManagementEntrySupport support;
    private final CaseManagementManager caseManagementMgr;
    private final EncounterDraftService encounterDrafts;
    private final CaseManagementIssueListLoader issueListLoader;
    private final SecurityInfoManager securityInfoManager;
    private final TicklerManager ticklerManager;
    private final TicklerNotePersister ticklerNotePersister;

    /**
     * Creates the chart issue controller.
     *
     * @param support CaseManagementEntrySupport shared authorization and request helpers
     * @param caseManagementMgr CaseManagementManager clinical issue and note manager
     * @param encounterDrafts EncounterDraftService lock acquisition on first edit
     * @param issueListLoader CaseManagementIssueListLoader issue display loader
     * @param securityInfoManager SecurityInfoManager privilege checks
     * @param ticklerManager TicklerManager tickler demographic lookup
     * @param ticklerNotePersister TicklerNotePersister transactional tickler note persistence
     */
    public CaseManagementIssueController(CaseManagementEntrySupport support,
                                         CaseManagementManager caseManagementMgr,
                                         EncounterDraftService encounterDrafts,
                                         CaseManagementIssueListLoader issueListLoader,
                                         SecurityInfoManager securityInfoManager,
                                         TicklerManager ticklerManager,
                                         TicklerNotePersister ticklerNotePersister) {
        this.support = support;
        this.caseManagementMgr = caseManagementMgr;
        this.encounterDrafts = encounterDrafts;
        this.issueListLoader = issueListLoader;
        this.securityInfoManager = securityInfoManager;
        this.ticklerManager = ticklerManager;
        this.ticklerNotePersister = ticklerNotePersister;
    }

    /**
     * Opens the issue search page for adding new issues to the open note editor.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String view name for issue search, expired session, or error close page
     */
    @PostMapping(value = "/CaseManagementEntryAddNewIssue", params = "!method")
    @RequiresPrivilege("_demographic")
    public String addNewIssue(HttpServletRequest request, HttpServletResponse response) {
        if (support.restoreEditor(request, response) == null) {
            return null;
        }
        logger.debug("addNewIssue");

        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }

        CaseManagementEntryFormBean sessionFrm = support.openEditor(request);
        String noteText = request.getParameter("caseNote_note");
        if (sessionFrm == null) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return support.rejectedFullFormSave(request, response, noteText);
        }
        request.setAttribute("change_flag", "true");
        String demono = support.getDemographicNo(request);
        sessionFrm.setCaseNote_note(StringUtils.trimToNull(noteText));
        support.populatePatientHeader(request, demono);
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        if (!support.allowsSelectedRole(request, "_casemgmt.issues", SecurityInfoManager.WRITE)) {
            return "redirect:/securityError?type=_casemgmt.issues";
        }
        request.setAttribute("showList", "false");
        return support.publishIssueSearch(request, null);
    }

    /**
     * Returns matching catalogue issues as JSON for the chart autocomplete field.
     *
     * @param request HttpServletRequest the current GET request
     * @param response HttpServletResponse the JSON response
     * @throws Exception if JSON serialization or writing fails
     */
    @GetMapping(value = "/CaseManagementEntryIssueList", params = "!method")
    @RequiresPrivilege("_demographic")
    public void issueList(HttpServletRequest request, HttpServletResponse response) throws Exception {
        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String programId = ChartProgramContext.resolve(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        List<Issue> searchResults = caseManagementMgr.searchIssues(providerNo, programId, request.getParameter("term"));
        JSONUtil.jsonResponse(response, JsonUtil.pojoCollectionToJson(searchResults));
    }

    /**
     * Searches catalogue issues excluding those already present on the patient chart.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @param messages PageMessages feedback messages for conflict responses
     * @return String view name for issue search or expired session
     */
    @PostMapping(value = "/CaseManagementEntryIssueSearch", params = "!method")
    @RequiresPrivilege("_demographic")
    public String issueSearch(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (support.restoreEditor(request, response) == null) {
            return null;
        }
        logger.debug("issueSearch");

        LoggedInInfo loggedInInfo = support.requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        CaseManagementEntryFormBean sessionFrm = support.openEditor(request);
        if (sessionFrm == null) {
            return refuseChangedIssues(request, response, messages);
        }
        String programId = ChartProgramContext.resolve(request);
        String demono = support.getDemographicNo(request);
        String search = request.getParameter("searString");

        List<Issue> searchResults = caseManagementMgr.searchIssues(providerNo, programId, search);
        List<Issue> filteredSearchResults = new ArrayList<>();
        List<CaseManagementIssue> existingIssues = caseManagementMgr.filterIssues(
                loggedInInfo, providerNo, caseManagementMgr.getIssues(Integer.parseInt(demono)), programId);
        Map<Long, CaseManagementIssue> existingIssuesMap = CaseManagementEntrySupport.convertIssueListToMap(existingIssues);
        for (Issue issue : searchResults) {
            if (existingIssuesMap.get(issue.getId()) == null) {
                filteredSearchResults.add(issue);
            }
        }

        CheckIssueBoxBean[] issueList = new CheckIssueBoxBean[filteredSearchResults.size()];
        for (int i = 0; i < filteredSearchResults.size(); i++) {
            issueList[i] = new CheckIssueBoxBean();
            issueList[i].setIssue(filteredSearchResults.get(i));
        }
        logger.debug("Community issue reconciliation complete");
        sessionFrm.setNewIssueCheckList(issueList);
        sessionFrm.setShowList("true");
        return issueSearchPage(request, issueList);
    }

    /**
     * Adds the issue chosen in the chart autocomplete field.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String view name for the editor or issue list fragment, or null on status response
     * @throws Exception if persisting the issue fails unexpectedly
     */
    @PostMapping(value = "/CaseManagementEntryIssueAssign", params = "!method")
    @RequiresPrivilege("_demographic")
    public String makeIssue(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireIssueWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        CaseManagementEntrySupport.NoteTimes times = support.readNoteTimes(request, response);
        if (times == null) {
            return null;
        }
        if (request.getSession().getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        String chosenId = request.getParameter("newIssueId");
        Issue chosen = CaseManagementEntrySupport.isIssueNumber(chosenId) ? caseManagementMgr.getIssue(chosenId) : null;
        if (chosen == null || support.openEditor(request) == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        try {
            return addIssues(request, response, times, List.of(chosen));
        } catch (RuntimeException failure) {
            if (!CaseManagementEntrySupport.isIssuesConflict(failure)) {
                throw failure;
            }
            CaseManagementEntrySupport.markIssuesChanged(response);
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }
    }

    /**
     * Adds the issues ticked on the issue search page to the patient chart and open note editor.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @param messages PageMessages error messages returned to the search page
     * @return String view name for the editor, issue list fragment, search page, or expired session
     * @throws Exception if persisting issues fails unexpectedly
     */
    @PostMapping(value = "/CaseManagementEntryIssueAdd", params = "!method")
    @RequiresPrivilege("_demographic")
    public String issueAdd(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws Exception {
        CaseManagementEntrySupport.EditorContext ctx;
        if (!support.requireIssueWriteAccess(request, response)
                || (ctx = support.restoreEditor(request, response)) == null) {
            return null;
        }
        CaseManagementEntrySupport.NoteTimes times = support.readNoteTimes(request, response);
        if (times == null) {
            return null;
        }
        if (request.getSession().getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        List<Issue> ticked = tickedIssues(request, response, messages, ctx.newIssueCheckList());
        if (ticked.isEmpty()) {
            return issueSearchPage(request, response.getStatus() == HttpServletResponse.SC_CONFLICT
                    ? null : ctx.newIssueCheckList());
        }
        try {
            return addIssues(request, response, times, ticked);
        } catch (RuntimeException failure) {
            if (!CaseManagementEntrySupport.isIssuesConflict(failure)) {
                throw failure;
            }
            return refuseChangedIssues(request, response, messages);
        }
    }

    /**
     * Opens the issue search page to replace an existing patient issue diagnosis.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String view name for issue search or expired session
     */
    @PostMapping(value = "/CaseManagementEntryChangeDiagnosis", params = "!method")
    @RequiresPrivilege("_demographic")
    public String changeDiagnosis(HttpServletRequest request, HttpServletResponse response) {
        if (support.restoreEditor(request, response) == null) {
            return null;
        }
        logger.debug("changeDiagnosis");
        if (request.getSession().getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }
        String demono = support.getDemographicNo(request);
        support.populatePatientHeader(request, demono);
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        request.setAttribute("change_diagnosis", Boolean.TRUE);
        request.setAttribute(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID,
                request.getParameter(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID));
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, demono));
        String typed = request.getParameter("caseNote_note");
        if (sessionFrm != null && typed != null) {
            sessionFrm.setCaseNote_note(StringUtils.trimToNull(typed));
        }
        if (!support.allowsSelectedRole(request, "_casemgmt.issues", SecurityInfoManager.WRITE)) {
            return "redirect:/securityError?type=_casemgmt.issues";
        }
        request.setAttribute("showList", "false");
        return support.publishIssueSearch(request, null);
    }

    /**
     * Applies the replacement diagnosis selected on the issue search page.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @param messages PageMessages error messages returned to the search page
     * @return String view name for editor, search page, or expired session
     */
    @PostMapping(value = "/CaseManagementEntryChangeDiagnosisSave", params = "!method")
    @RequiresPrivilege("_demographic")
    public String submitChangeDiagnosis(HttpServletRequest request, HttpServletResponse response,
                                        PageMessages messages) {
        CaseManagementEntrySupport.EditorContext ctx;
        if (!support.requireIssueWriteAccess(request, response)
                || (ctx = support.restoreEditor(request, response)) == null) {
            return null;
        }
        logger.debug("submitChangeDiagnosis");
        if (request.getSession().getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }

        request.setAttribute("change_flag", "true");
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        String demono = support.getDemographicNo(request);

        List<CheckBoxBean> oldList = ctx.issueCheckList();
        CheckBoxBean selected = CaseManagementEntrySupport.findIssueMutationTarget(
                request, oldList, CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID);
        if (selected == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        CaseManagementIssue currentIssue = support.requireCurrentIssueWriteAccess(request, selected.getIssue(), demono);
        support.populatePatientHeader(request, demono);
        if (!CaseManagementEntrySupport.issueIdentity(currentIssue)
                .equals(request.getParameter(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID))) {
            return refuseChangedIssues(request, response, messages);
        }

        List<Issue> ticked = tickedIssues(request, response, messages, ctx.newIssueCheckList());
        if (ticked.size() > 1) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            messages.addError("casemgmt.issueSearch.msgOneIssueOnly");
        }
        if (ticked.size() != 1) {
            return issueSearchPage(request, response.getStatus() == HttpServletResponse.SC_CONFLICT
                    ? null : ctx.newIssueCheckList());
        }

        long newIssueId = ticked.getFirst().getId();
        Issue newIssue = caseManagementMgr.getIssue(String.valueOf(newIssueId));
        if (newIssue == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        support.requireReplacementIssueWriteAccess(request, currentIssue, newIssue);
        try {
            selected.setIssue(caseManagementMgr.changeDiagnosis(currentIssue, newIssueId));
        } catch (RuntimeException failure) {
            if (!CaseManagementEntrySupport.isIssuesConflict(failure)) {
                throw failure;
            }
            return refuseChangedIssues(request, response, messages);
        }
        CaseManagementEntrySupport.showDiagnosis(selected.getIssueDisplay(), newIssue);
        CaseManagementEntrySupport.showStatus(selected.getIssueDisplay(), selected.getIssue());
        return support.editorPage(request);
    }

    /**
     * Replaces an existing issue's diagnosis via AJAX autocomplete selection.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String view name for the issue list fragment or expired session, or null on status response
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @PostMapping(value = "/CaseManagementEntryIssueReplace", params = "!method")
    @RequiresPrivilege("_demographic")
    public String ajaxChangeDiagnosis(HttpServletRequest request, HttpServletResponse response) {
        if (!support.requireIssueWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        logger.debug("ajaxChangeDiagnosis");

        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            return "casemgmt/expired";
        }

        String substitution = request.getParameter("newIssueId");
        String demono = support.getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);

        List<CheckBoxBean> curIssues = sessionFrm == null ? null : sessionFrm.getIssueCheckList();
        CheckBoxBean selected = CaseManagementEntrySupport.findIssueMutationTarget(
                request, curIssues, CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID);
        if (selected == null || sessionFrm.getCaseNote() == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if (substitution != null && !CaseManagementEntrySupport.isPositiveIssueId(substitution)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        CaseManagementIssue currentIssue = support.requireCurrentIssueWriteAccess(request, selected.getIssue(), demono);
        if (!CaseManagementEntrySupport.issueIdentity(currentIssue)
                .equals(request.getParameter(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID))) {
            CaseManagementEntrySupport.markIssuesChanged(response);
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return null;
        }

        if (substitution != null) {
            Issue iss = caseManagementMgr.getIssue(substitution);
            if (iss == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            support.requireReplacementIssueWriteAccess(request, currentIssue, iss);
            try {
                selected.setIssue(caseManagementMgr.changeDiagnosis(currentIssue, iss.getId()));
            } catch (RuntimeException failure) {
                if (!CaseManagementEntrySupport.isIssuesConflict(failure)) {
                    throw failure;
                }
                CaseManagementEntrySupport.markIssuesChanged(response);
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return null;
            }
            CaseManagementEntrySupport.showDiagnosis(selected.getIssueDisplay(), iss);
            CaseManagementEntrySupport.showStatus(selected.getIssueDisplay(), selected.getIssue());

            Set<CaseManagementIssue> issueset = new HashSet<>();
            for (CheckBoxBean checkBoxBean : curIssues) {
                if ("on".equalsIgnoreCase(checkBoxBean.getChecked())) {
                    issueset.add(checkBoxBean.getIssue());
                }
            }
            synchronized (sessionFrm) {
                sessionFrm.getCaseNote().setIssues(issueset);
            }
        }

        sessionFrm.setIssueCheckList(curIssues);
        request.setAttribute("caseManagementEntryForm", sessionFrm);
        return support.publishIssueList(request, sessionFrm);
    }

    /**
     * Deletes an unused issue, atomically saving the open note revision when one is loaded.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String view name for the editor, issue list fragment, or error close page, or null on status response
     * @throws Exception if deleting or saving fails unexpectedly
     */
    @SuppressFBWarnings(
            value = {"IMPROPER_UNICODE", "BEAN_PROPERTY_INJECTION"},
            justification = "IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value; BEAN_PROPERTY_INJECTION: Copies server-owned CaseManagementEntryFormBean session state to a same-type staging copy")
    @PostMapping(value = "/CaseManagementEntryIssueDelete", params = "!method")
    @RequiresPrivilege("_demographic")
    public String issueDelete(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireIssueWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        String rawObservationDate = request.getParameter("observation_date");
        String rawNoteText = request.getParameter("caseNote_note");
        try {
            if (support.rejectFutureObservationDate(request, response,
                    NoteObservationDate.parse(rawObservationDate, LocaleUtils.resolveBundleLocale(request)))) {
                return support.editorAfterRejection(request, response, rawNoteText);
            }
        } catch (ParseException unreadable) {
            support.rejectObservationDate(request, response);
            return support.editorAfterRejection(request, response, rawNoteText);
        }
        CaseManagementEntrySupport.NoteTimes times = support.readNoteTimes(request, response);
        if (times == null) {
            return support.editorAfterRejection(request, response, rawNoteText);
        }
        logger.debug("issueDelete");

        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }

        String demono = support.getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);
        if (sessionFrm == null || sessionFrm.getCaseNote() == null || sessionFrm.getIssueCheckList() == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        Long openedNoteId = sessionFrm.getCaseNote().getId();
        boolean savesNote = openedNoteId != null;
        if (savesNote) {
            if (!support.requireNoteWriteAccess(request, response)) {
                return null;
            }
            if (!encounterDrafts.takeLockOnFirstEdit(request, response, demono, openedNoteId)
                    || !support.hasNoteLock(request, demono)) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return Boolean.parseBoolean(request.getParameter("ajax")) ? null
                        : support.editorAfterRejection(request, response, rawNoteText);
            }
            if (!demono.equals(sessionFrm.getCaseNote().getDemographic_no())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            if (StringUtils.isBlank(rawNoteText)) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        }
        List<CheckBoxBean> oldList = sessionFrm.getIssueCheckList();
        CheckBoxBean selected = CaseManagementEntrySupport.findIssueMutationTarget(request, oldList, "caseIssueId");
        if (selected == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        CaseManagementIssue removedIssue = support.requireCurrentIssueWriteAccess(request, selected.getIssue(), demono);
        if (!CaseManagementEntrySupport.issueIdentity(removedIssue).equals(request.getParameter("caseIssueId"))) {
            return refuseIssueDeletion(request, response, rawNoteText);
        }
        if (savesNote) {
            CaseManagementEntryFormBean staged = new CaseManagementEntryFormBean();
            BeanUtils.copyProperties(sessionFrm, staged);
            synchronized (sessionFrm) {
                CaseManagementNote stagedNote = sessionFrm.getCaseNote().copyForRevision();
                stagedNote.setId(sessionFrm.getCaseNote().getId());
                staged.setCaseNote(stagedNote);
            }
            List<CheckBoxBean> stagedIssues = new ArrayList<>();
            for (CheckBoxBean original : oldList) {
                CheckBoxBean checkbox = new CheckBoxBean();
                checkbox.setIssue(CaseManagementEntrySupport.copyIssueForRevision(original.getIssue()));
                checkbox.setIssueDisplay(original.getIssueDisplay());
                checkbox.setChecked(original.getChecked());
                checkbox.setUsed(original.isUsed());
                stagedIssues.add(checkbox);
            }
            staged.setIssueCheckList(stagedIssues);
            CaseManagementEntrySupport.StagedFullNoteSave stagedSave = support.prepareFullNoteSave(request, response, staged);
            CaseManagementEntrySupport.NoteSaveResult result = stagedSave == null
                    ? CaseManagementEntrySupport.NoteSaveResult.REJECTED
                    : new CaseManagementNoteSaver(support).save(stagedSave, request, response, removedIssue, null);
            if (result.noteId() < 0) {
                return Boolean.parseBoolean(request.getParameter("ajax")) ? null
                        : support.editorAfterRejection(request, response, rawNoteText);
            }
            CaseManagementEntrySupport.publishCommittedEditor(session, sessionFrmName, sessionFrm, staged);
            sessionFrm = staged;
        } else {
            try {
                caseManagementMgr.deleteUnusedIssue(removedIssue);
            } catch (RuntimeException failure) {
                if (!CaseManagementEntrySupport.isIssuesConflict(failure)) {
                    throw failure;
                }
                return refuseIssueDeletion(request, response, rawNoteText);
            }
            List<CheckBoxBean> remaining = new ArrayList<>(oldList);
            remaining.remove(selected);
            sessionFrm.setIssueCheckList(remaining);
            synchronized (sessionFrm) {
                times.applyTo(sessionFrm.getCaseNote());
            }
        }
        request.setAttribute("change_flag", "true");
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        support.populatePatientHeader(request, demono);

        if ("true".equalsIgnoreCase(request.getParameter("ajax"))) {
            request.setAttribute("caseManagementEntryForm", sessionFrm);
            if (savesNote) {
                request.setAttribute("newNote", "false");
                request.setAttribute("ajaxsave", sessionFrm.getCaseNote().getId());
                request.setAttribute("origNoteId", openedNoteId);
                request.setAttribute("noteTxt", rawNoteText);
            }
            return support.publishIssueList(request, sessionFrm);
        }
        return support.editorPage(request);
    }

    /**
     * Updates the acute, certain, major, or resolved status flags of an existing patient issue.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     * @return String view name for the editor or issue list fragment, or null on status response
     * @throws Exception if persisting the status update fails unexpectedly
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @PostMapping(value = "/CaseManagementEntryIssueChange", params = "!method")
    @RequiresPrivilege("_demographic")
    public String issueChange(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!support.requireIssueWriteAccess(request, response)
                || support.restoreEditor(request, response) == null) {
            return null;
        }
        CaseManagementEntrySupport.NoteTimes times = support.readNoteTimes(request, response);
        if (times == null) {
            return null;
        }
        logger.debug("issueChange");

        HttpSession session = request.getSession();
        if (session.getAttribute("userrole") == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        String demono = support.getDemographicNo(request);
        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);

        CheckBoxBean selected = CaseManagementEntrySupport.findIssueMutationTarget(
                request, sessionFrm == null ? null : sessionFrm.getIssueCheckList(), "caseIssueId");
        String acute = request.getParameter("issueAcute");
        String certain = request.getParameter("issueCertain");
        String major = request.getParameter("issueMajor");
        String resolved = request.getParameter("issueResolved");
        if (selected == null || StringUtils.isAllBlank(acute, certain, major, resolved)
                || invalidIssueFlag(acute) || invalidIssueFlag(certain)
                || invalidIssueFlag(major) || invalidIssueFlag(resolved)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        CaseManagementIssue currentIssue = support.requireCurrentIssueWriteAccess(request, selected.getIssue(), demono);
        if (!CaseManagementEntrySupport.issueIdentity(currentIssue).equals(request.getParameter("caseIssueId"))) {
            CaseManagementEntrySupport.markIssuesChanged(response);
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        request.setAttribute("change_flag", "true");
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        request.setAttribute("issueStatusChanged", "true");
        support.populatePatientHeader(request, demono);
        synchronized (sessionFrm) {
            if (sessionFrm.getCaseNote() != null) {
                times.applyTo(sessionFrm.getCaseNote());
            }
        }
        CaseManagementIssue listed = CaseManagementEntrySupport.copyIssueForRevision(selected.getIssue());
        for (CaseManagementIssue issue : List.of(currentIssue, listed)) {
            if (acute != null) {
                issue.setAcute(Boolean.parseBoolean(acute));
            }
            if (certain != null) {
                issue.setCertain(Boolean.parseBoolean(certain));
            }
            if (major != null) {
                issue.setMajor(Boolean.parseBoolean(major));
            }
            if (resolved != null) {
                issue.setResolved(Boolean.parseBoolean(resolved));
            }
        }
        try {
            caseManagementMgr.saveIssueStatus(currentIssue);
        } catch (RuntimeException failure) {
            if (!CaseManagementEntrySupport.isIssuesConflict(failure)) {
                throw failure;
            }
            CaseManagementEntrySupport.markIssuesChanged(response);
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return null;
        }

        listed.takeOver(currentIssue);
        selected.setIssue(listed);
        CaseManagementEntrySupport.showStatus(selected.getIssueDisplay(), listed);

        if ("true".equalsIgnoreCase(request.getParameter("ajax"))) {
            request.setAttribute("caseManagementEntryForm", sessionFrm);
            return support.publishIssueList(request, sessionFrm);
        }
        return support.editorPage(request);
    }

    /**
     * Appends a visible tickler note and its tickler link atomically via {@link TicklerNotePersister}.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal or error status
     */
    @PostMapping(value = "/CaseManagementEntryTicklerNoteSave", params = "!method")
    @RequiresPrivilege("_demographic")
    public void ticklerSaveNote(HttpServletRequest request, HttpServletResponse response) {
        if (!support.requireNoteWriteAccess(request, response)) {
            return;
        }
        String strNote = request.getParameter("value");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = support.getDemographicNo(request);
        AuthorizedTickler tickler = authorizedTickler(request, response);
        if (tickler == null) {
            return;
        }
        if (!Integer.valueOf(demographicNo).equals(tickler.demographicNo())
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", demographicNo)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (StringUtils.isBlank(strNote)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        Long noteId = TicklerNotePersister.parseExistingNoteId(request.getParameter("noteId"));
        String program = (String) request.getAttribute(CaseManagementEntrySupport.AUTHORIZED_NOTE_PROGRAM);
        int status = ticklerNotePersister.persist(loggedInInfo, tickler.id(), tickler.demographicNo(),
                program, strNote, noteId);
        if (status != HttpServletResponse.SC_OK) {
            response.setStatus(status);
        }
    }

    private String issueSearchPage(HttpServletRequest request, CheckIssueBoxBean[] results) {
        String demono = support.getDemographicNo(request);
        request.setAttribute("change_flag", "true");
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));
        support.populatePatientHeader(request, demono);
        if (request.getParameter("change_diagnosis") != null) {
            request.setAttribute("change_diagnosis", request.getParameter("change_diagnosis"));
        }
        if (request.getParameter(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID) != null) {
            request.setAttribute(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID,
                    request.getParameter(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID));
        }
        if (!support.allowsSelectedRole(request, "_casemgmt.issues", SecurityInfoManager.WRITE)) {
            return "redirect:/securityError?type=_casemgmt.issues";
        }
        request.setAttribute("newIssueCheckList", results);
        request.setAttribute("showList", Boolean.toString(results != null));
        return support.publishIssueSearch(request, results);
    }

    private String refuseChangedIssues(HttpServletRequest request, HttpServletResponse response,
                                       PageMessages messages) {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        messages.addError("casemgmt.issueSearch.msgIssuesChanged");
        return issueSearchPage(request, null);
    }

    private List<Issue> tickedIssues(HttpServletRequest request, HttpServletResponse response,
                                     PageMessages messages, CheckIssueBoxBean[] newIssueCheckList) {
        List<String> ids = List.of(ArrayUtils.nullToEmpty(request.getParameterValues("issueId")));
        Map<String, Issue> results = new HashMap<>();
        if (newIssueCheckList != null) {
            for (CheckIssueBoxBean row : newIssueCheckList) {
                results.put(row.getIssue().getId().toString(), row.getIssue());
            }
        }
        if (newIssueCheckList == null || !results.keySet().containsAll(ids)) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            messages.addError("casemgmt.issueSearch.msgResultsReplaced");
            return List.of();
        }
        if (ids.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            messages.addError("casemgmt.issueSearch.msgNothingSelected");
        }
        return ids.stream().distinct().map(results::get).toList();
    }

    private String addIssues(HttpServletRequest request, HttpServletResponse response,
                             CaseManagementEntrySupport.NoteTimes times, List<Issue> chosen) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HttpSession session = request.getSession();
        String rawObservationDate = request.getParameter("observation_date");
        try {
            if (support.rejectFutureObservationDate(request, response,
                    NoteObservationDate.parse(rawObservationDate, LocaleUtils.resolveBundleLocale(request)))) {
                return support.editorAfterRejection(request, response, request.getParameter("caseNote_note"));
            }
        } catch (ParseException unreadable) {
            // IssueSearch sends no encounter date; keep the existing draft date in this path.
        }
        logger.debug("issueAdd");
        request.setAttribute("change_flag", "true");
        request.setAttribute("from", CaseManagementEntrySupport.sanitizeFromParam(request.getParameter("from")));

        String demono = support.getDemographicNo(request);
        support.populatePatientHeader(request, demono);

        String sessionFrmName = ChartProgramContext.formKey(request, demono);
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session form bean keyed by validated demographic scope
        CaseManagementEntryFormBean sessionFrm = (CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);
        List<CheckBoxBean> caseIssueList = new ArrayList<>(sessionFrm.getIssueCheckList());

        String programIdStr = ChartProgramContext.resolve(request);
        Integer programId = programIdStr == null ? null : Integer.valueOf(programIdStr);

        List<CaseManagementIssue> stored = caseManagementMgr.addCaseIssues(Integer.valueOf(demono),
                chosen.stream().map(issue -> CaseManagementEntrySupport.prepareCaseIssue(demono, issue, programId))
                        .toList());

        synchronized (sessionFrm) {
            CaseManagementNote current = sessionFrm.getCaseNote();
            if (current != null) {
                try {
                    Date posted = NoteObservationDate.parse(rawObservationDate,
                            LocaleUtils.resolveBundleLocale(request));
                    if (posted != null) {
                        current.setObservation_date(posted);
                    }
                } catch (ParseException _) {
                    logger.debug("issueAdd kept the note's encounter date: the posted one could not be read");
                }
                String encounterType = request.getParameter("caseNote.encounter_type");
                if (encounterType != null) {
                    current.setEncounter_type(encounterType);
                }
                times.applyTo(current);
            }
        }

        for (CaseManagementIssue issue : stored) {
            issue.setResolved(false);
            CheckBoxBean entry = caseIssueList.stream()
                    .filter(listed -> issue.getId().equals(listed.getIssue().getId()))
                    .findFirst().orElse(null);
            if (entry == null) {
                entry = new CheckBoxBean();
                entry.setIssue(issue);
                entry.setIssueDisplay(issueListLoader.getIssueDisplay(loggedInInfo, providerNo, programId, issue));
                caseIssueList.add(entry);
            } else {
                support.showStored(request, entry, issue);
            }
            entry.setChecked("on");
        }
        sessionFrm.setIssueCheckList(caseIssueList);

        if (Boolean.parseBoolean(request.getParameter("ajax"))) {
            request.setAttribute("caseManagementEntryForm", sessionFrm);
            return support.publishIssueList(request, sessionFrm);
        }
        return support.editorPage(request);
    }

    private String refuseIssueDeletion(HttpServletRequest request, HttpServletResponse response, String rawNoteText) {
        CaseManagementEntrySupport.markIssuesChanged(response);
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        return Boolean.parseBoolean(request.getParameter("ajax")) ? null
                : support.editorAfterRejection(request, response, rawNoteText);
    }

    private static boolean invalidIssueFlag(String value) {
        return value != null && !"true".equals(value) && !"false".equals(value);
    }

    private record AuthorizedTickler(int id, int demographicNo) {
    }

    private AuthorizedTickler authorizedTickler(HttpServletRequest request, HttpServletResponse response) {
        String raw = request.getParameter("ticklerNo");
        int id;
        try {
            if (raw == null || !raw.matches("[1-9]\\d*")) {
                throw new NumberFormatException();
            }
            id = Integer.parseInt(raw);
        } catch (NumberFormatException _) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !securityInfoManager.hasPrivilege(login, "_tickler", "r", null)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        Integer patient = ticklerManager.getTicklerDemographicNo(login, id);
        if (patient == null || patient <= 0) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        return new AuthorizedTickler(id, patient);
    }
}
