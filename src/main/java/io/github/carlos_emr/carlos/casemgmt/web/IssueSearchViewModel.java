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

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import jakarta.servlet.http.HttpServletRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable page model for {@code casemgmt/IssueSearch.jsp}.
 *
 * @param demographicNo          String patient id
 * @param providerNo             String provider id
 * @param demoName               String patient name
 * @param chartContext           String signed chart program context token, or empty
 * @param changeDiagnosis        String change diagnosis flag ({@code true} or empty)
 * @param changeDiagnosisIssueId String issue identity being replaced, or empty
 * @param fromCasemgmt           boolean whether navigation came from {@code casemgmt}
 * @param showList               boolean whether search results table should be rendered
 * @param rows                   List&lt;IssueRow&gt; matching issues
 * @param addActionPath          String context-relative POST action for adding/replacing issues
 * @param backUrl                String full context-prefixed URL back to the note editor
 * @since 2027-01-01
 */
public record IssueSearchViewModel(
        String demographicNo,
        String providerNo,
        String demoName,
        String chartContext,
        String changeDiagnosis,
        String changeDiagnosisIssueId,
        boolean fromCasemgmt,
        boolean showList,
        List<IssueRow> rows,
        String addActionPath,
        String backUrl) {

    public IssueSearchViewModel {
        demographicNo = Objects.toString(demographicNo, "");
        providerNo = Objects.toString(providerNo, "");
        demoName = Objects.toString(demoName, "");
        chartContext = Objects.toString(chartContext, "");
        changeDiagnosis = Objects.toString(changeDiagnosis, "");
        changeDiagnosisIssueId = Objects.toString(changeDiagnosisIssueId, "");
        rows = rows == null ? List.of() : List.copyOf(rows);
        addActionPath = Objects.toString(addActionPath, "");
        backUrl = Objects.toString(backUrl, "");
    }

    /**
     * One search result row in the issue search table.
     *
     * @param issueId     String persistent issue id
     * @param community   boolean true for community issues, false for local issues
     * @param code        String issue code
     * @param description String issue description
     * @param role        String issue role
     * @param allergy     boolean true when priority equals {@code allergy}
     */
    public record IssueRow(
            String issueId,
            boolean community,
            String code,
            String description,
            String role,
            boolean allergy) {
    }

    /**
     * Assembles the issue search page model from the request and prepared attributes.
     *
     * @param request HttpServletRequest current request carrying demographic/provider/header attributes
     * @param results CheckIssueBoxBean[] search results, or {@code null} before searching
     * @return IssueSearchViewModel immutable model
     */
    public static IssueSearchViewModel assemble(HttpServletRequest request, CheckIssueBoxBean[] results) {
        String demographicNo = Objects.toString(request.getParameter("demographicNo"), "");
        String providerNo = Objects.toString(request.getParameter("providerNo"), "");
        String demoName = Objects.toString(request.getAttribute("demoName"), "");
        String demoAge = Objects.toString(request.getAttribute("demoAge"), "");
        String demoDOB = Objects.toString(request.getAttribute("demoDOB"), "");
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        String changeDiagnosis = Objects.toString(request.getAttribute("change_diagnosis"), "");
        String changeDiagnosisIssueId = Objects.toString(
                request.getAttribute(CaseManagementEntrySupport.CHANGE_DIAGNOSIS_ISSUE_ID), "");
        boolean fromCasemgmt = "casemgmt".equals(request.getParameter("from"))
                || "casemgmt".equals(request.getAttribute("from"));
        boolean isChange = "true".equals(changeDiagnosis);

        List<IssueRow> rows = new ArrayList<>();
        if (results != null) {
            for (CheckIssueBoxBean row : results) {
                if (row == null || row.getIssue() == null) {
                    continue;
                }
                Issue issue = row.getIssue();
                rows.add(new IssueRow(
                        issue.getId() == null ? "" : issue.getId().toString(),
                        !"false".equals(row.getCommunityString()),
                        Objects.toString(issue.getCode(), ""),
                        Objects.toString(issue.getDescription(), ""),
                        Objects.toString(issue.getRole(), ""),
                        "allergy".equals(issue.getPriority())));
            }
        }

        String contextPath = Objects.toString(request.getContextPath(), "");
        String addActionPath = contextPath + (isChange
                ? "/CaseManagementEntryChangeDiagnosisSave"
                : "/CaseManagementEntryIssueAdd");
        LocalAddress back = LocalAddress.of("/casemgmt/ViewCaseManagementEntry")
                .with("demographicNo", demographicNo)
                .with("providerNo", providerNo)
                .with("demoName", demoName)
                .with("demoAge", demoAge)
                .with("demoDOB", demoDOB)
                .withOptional("chartContext", chartContext);
        if (fromCasemgmt) {
            back.with("from", "casemgmt");
        }
        return new IssueSearchViewModel(
                demographicNo,
                providerNo,
                demoName,
                chartContext,
                changeDiagnosis,
                changeDiagnosisIssueId,
                fromCasemgmt,
                results != null,
                rows,
                addActionPath,
                contextPath + back);
    }
}
