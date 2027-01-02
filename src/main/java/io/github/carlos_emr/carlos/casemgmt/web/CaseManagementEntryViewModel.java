/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.UUID;

/**
 * Immutable page model for {@code casemgmt/CaseManagementEntry.jsp}.
 *
 * @since 2027-01-01
 */
public record CaseManagementEntryViewModel(
        boolean canEditNotes,
        boolean canWriteIssues,
        boolean canReadBilling,
        String demographicNo,
        String providerNo,
        boolean hasProviderParam,
        String chartContext,
        String programId,
        boolean fromCasemgmt,
        String demoName,
        String demoAge,
        String demoDOB,
        long noteId,
        String encounterDraftId,
        String encounterDraftEditor,
        String submissionToken,
        boolean lockPending,
        boolean textStored,
        boolean changeFlag,
        boolean showResolved,
        int groupNoteCharts,
        String noteText,
        String billingCode,
        String billingUrl,
        List<String> messages,
        List<IssueRow> issues,
        List<String> renderedIdentities,
        Settings settings) {

    public CaseManagementEntryViewModel {
        demographicNo = Objects.toString(demographicNo, "");
        providerNo = Objects.toString(providerNo, "");
        chartContext = Objects.toString(chartContext, "");
        programId = Objects.toString(programId, "");
        demoName = Objects.toString(demoName, "");
        demoAge = Objects.toString(demoAge, "");
        demoDOB = Objects.toString(demoDOB, "");
        encounterDraftId = Objects.toString(encounterDraftId, "");
        encounterDraftEditor = Objects.toString(encounterDraftEditor, "");
        submissionToken = Objects.toString(submissionToken, "");
        noteText = Objects.toString(noteText, "");
        billingCode = Objects.toString(billingCode, "");
        billingUrl = Objects.toString(billingUrl, "");
        messages = messages == null ? List.of() : List.copyOf(messages);
        issues = issues == null ? List.of() : List.copyOf(issues);
        renderedIdentities = renderedIdentities == null ? List.of() : List.copyOf(renderedIdentities);
    }

    /**
     * One row in the classic note editor issue association table.
     */
    public record IssueRow(
            int index,
            boolean visible,
            boolean evenRow,
            boolean checkboxDisabled,
            boolean fieldDisabled,
            boolean allergy,
            boolean local,
            boolean used,
            String description,
            String acute,
            String certain,
            String major,
            String resolved,
            String role,
            String issueIdentity) {
    }

    /**
     * Settings serialized to JSON for {@code js/casemgmt/caseManagementEntry.js}.
     */
    public record Settings(
            String changeFlag,
            boolean newNote,
            boolean issueChanged,
            String autosaveUrl,
            String entryUrl,
            String demographicNo,
            String noteId,
            String programId,
            String chartContext,
            String draftSavingLabel,
            String draftSavedLabel,
            String draftSaveFailedLabel,
            String draftSaveConflictLabel,
            String groupNoteReplaceText) {
    }

    /**
     * Assembles the classic note editor page model from the current request and session editor state.
     *
     * @param request         HttpServletRequest current request
     * @param loggedInInfo    LoggedInInfo authenticated viewer
     * @param selectedRoles   SelectedRoleAccess session-selected role checker
     * @param groupNoteCopies GroupNoteCopies group note copy lookup service
     * @return CaseManagementEntryViewModel immutable page model
     */
    public static CaseManagementEntryViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            SelectedRoleAccess selectedRoles,
            GroupNoteCopies groupNoteCopies) {
        HttpSession session = request.getSession(false);
        String userRole = session == null ? null : (String) session.getAttribute("userrole");
        String user = session == null ? null : (String) session.getAttribute("user");

        boolean canEditNotes = selectedRoles != null && selectedRoles.allows(
                loggedInInfo, userRole, user, "_casemgmt.notes", SecurityInfoManager.UPDATE);
        boolean canWriteIssues = selectedRoles != null && selectedRoles.allows(
                loggedInInfo, userRole, user, "_casemgmt.issues", SecurityInfoManager.WRITE);
        boolean canReadBilling = selectedRoles != null && selectedRoles.allows(
                loggedInInfo, userRole, user, "_billing", SecurityInfoManager.READ);

        String demographicNo = Objects.toString(request.getParameter("demographicNo"), "");
        String providerParam = request.getParameter("providerNo");
        boolean hasProviderParam = providerParam != null;
        String providerNo = hasProviderParam ? providerParam : Objects.toString(user, "");
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        String programId = Objects.toString(ChartProgramContext.resolve(request), "");
        boolean fromCasemgmt = "casemgmt".equals(request.getParameter("from"))
                || "casemgmt".equals(request.getAttribute("from"));

        String reqDemoName = Objects.toString(request.getAttribute("demoName"), "");
        String demoName = !reqDemoName.isEmpty() ? reqDemoName : Objects.toString(request.getParameter("demoName"), "");
        String demoAge = !reqDemoName.isEmpty()
                ? Objects.toString(request.getAttribute("demoAge"), "")
                : Objects.toString(request.getParameter("demoAge"), "");
        String demoDOB = !reqDemoName.isEmpty()
                ? Objects.toString(request.getAttribute("demoDOB"), "")
                : Objects.toString(request.getParameter("demoDOB"), "");

        CaseManagementEntryFormBean form = null;
        if (session != null) {
            String key = ChartProgramContext.formKey(request, demographicNo);
            Object attr = session.getAttribute(key);
            if (attr instanceof CaseManagementEntryFormBean bean) {
                form = bean;
            }
        }
        if (form == null && request.getAttribute("caseManagementEntryForm") instanceof CaseManagementEntryFormBean bean) {
            form = bean;
        }
        Long rawNoteId = form == null || form.getCaseNote() == null ? null : form.getCaseNote().getId();
        long noteId = rawNoteId == null || rawNoteId <= 0 ? 0L : rawNoteId;
        String changeFlagAttr = request.getAttribute("change_flag") == null
                ? null : request.getAttribute("change_flag").toString();
        boolean changeFlag = "true".equalsIgnoreCase(changeFlagAttr);
        boolean textStored = "false".equals(changeFlagAttr);
        boolean showResolved = Boolean.parseBoolean(request.getParameter("showResolved"));
        boolean newNote = "true".equalsIgnoreCase(Objects.toString(request.getAttribute("newNote"), ""));
        boolean issueChanged = "true".equalsIgnoreCase(Objects.toString(request.getAttribute("issueStatusChanged"), ""));
        int groupNoteCharts = form == null || groupNoteCopies == null ? 0
                : groupNoteCopies.chartsToAskAbout(loggedInInfo, form.getCaseNote(), programId);

        String submissionToken = session == null ? ""
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CHART_NOTE_EXIT, demographicNo);

        List<String> messages = new ArrayList<>();
        Object casemgmtAttr = request.getAttribute("casemgmt");
        if (casemgmtAttr instanceof Iterable<?> items) {
            for (Object item : items) {
                if (item != null) {
                    messages.add(item.toString());
                }
            }
        }

        List<IssueRow> issues = new ArrayList<>();
        List<String> renderedIdentities = new ArrayList<>();
        List<CheckBoxBean> checklist = form == null ? null : form.getIssueCheckList();
        if (checklist != null) {
            for (int i = 0; i < checklist.size(); i++) {
                CheckBoxBean cbb = checklist.get(i);
                if (cbb == null || cbb.getIssue() == null || cbb.getIssueDisplay() == null) {
                    continue;
                }
                String issueId = cbb.getIssue().getId() == null ? "" : cbb.getIssue().getId().toString();
                String catalogId = Long.toString(cbb.getIssue().getIssue_id());
                renderedIdentities.add(issueId + ":" + catalogId);
                boolean local = "local".equals(cbb.getIssueDisplay().getLocation());
                boolean writeAccess = cbb.getIssueDisplay().isWriteAccess();
                boolean fieldDisabled = !local || !writeAccess;
                boolean checkboxDisabled = local && fieldDisabled;
                boolean resolved = "resolved".equals(cbb.getIssueDisplay().getResolved());
                issues.add(new IssueRow(
                        i,
                        !resolved || showResolved,
                        (i + 1) % 2 == 0,
                        checkboxDisabled,
                        fieldDisabled,
                        "allergy".equals(cbb.getIssueDisplay().getPriority()),
                        local,
                        cbb.isUsed(),
                        Objects.toString(cbb.getIssueDisplay().getDescription(), ""),
                        Objects.toString(cbb.getIssueDisplay().getAcute(), ""),
                        Objects.toString(cbb.getIssueDisplay().getCertain(), ""),
                        Objects.toString(cbb.getIssueDisplay().getMajor(), ""),
                        Objects.toString(cbb.getIssueDisplay().getResolved(), ""),
                        Objects.toString(cbb.getIssueDisplay().getRole(), ""),
                        issueId + ":" + catalogId));
            }
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        String ctx = Objects.toString(request.getContextPath(), "");
        Settings settings = new Settings(
                changeFlagAttr,
                newNote,
                issueChanged,
                ctx + "/CaseManagementEntrySaveDraft",
                ctx + "/CaseManagementEntry",
                demographicNo,
                Long.toString(noteId),
                programId,
                chartContext,
                bundle.getString("encounter.draftSaving.msg"),
                bundle.getString("encounter.draftSaved.msg"),
                bundle.getString("encounter.draftSaveFailed.msg"),
                bundle.getString("encounter.draftSaveConflict.msg"),
                bundle.getString("encounter.groupNote.replaceCopies.msg"));

        return new CaseManagementEntryViewModel(
                canEditNotes,
                canWriteIssues,
                canReadBilling,
                demographicNo,
                providerNo,
                hasProviderParam,
                chartContext,
                programId,
                fromCasemgmt,
                demoName,
                demoAge,
                demoDOB,
                noteId,
                Objects.toString(request.getAttribute("encounterDraftId"), ""),
                UUID.randomUUID().toString(),
                submissionToken,
                form != null && form.isLockPending(),
                textStored,
                changeFlag,
                showResolved,
                groupNoteCharts,
                form == null || form.getCaseNote() == null ? "" : Objects.toString(form.getCaseNote().getNote(), ""),
                form == null || form.getCaseNote() == null ? "" : Objects.toString(form.getCaseNote().getBilling_code(), ""),
                Objects.toString(request.getAttribute("billing_url"), ""),
                messages,
                issues,
                renderedIdentities,
                settings);
    }
}
