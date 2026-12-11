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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.CppUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A ChartSpace issue list (#4349): the patient's unresolved or resolved issues, as the legacy boxes
 * list them ({@code EctDisplayIssues2Action}, {@code EctDisplayResolvedIssues2Action}). The issues
 * pass through the chart's CAISI program filter, which shows nothing without a program, exactly as
 * on the legacy page. CPP issues (Social History and the like) are left out, as they have their own
 * boxes; an unresolved issue linked more than once is listed once. A row is the issue's
 * description; rows have no link, since the legacy one filters a notes list ChartSpace does not
 * have yet. {@link ChartSpaceIssueBlocks} registers the two boxes.
 *
 * @since 2026-12-03
 */
public class IssueListBlockLoader implements ChartSpaceBlockLoader {

    private static final Set<String> CPP_CODES = Set.copyOf(Arrays.asList(CppUtils.cppCodes));

    private final String blockId;
    private final boolean resolved;
    private final CaseManagementManager caseManagementManager;
    private final SecurityInfoManager securityInfoManager;

    /**
     * @param blockId               the block id in layouts and on the page
     * @param resolved              {@code true} for the resolved issues, {@code false} for the unresolved
     * @param caseManagementManager the issues
     * @param securityInfoManager   the box's own check: read of the patient's issues
     */
    IssueListBlockLoader(String blockId, boolean resolved, CaseManagementManager caseManagementManager,
                         SecurityInfoManager securityInfoManager) {
        this.blockId = blockId;
        this.resolved = resolved;
        this.caseManagementManager = caseManagementManager;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public String blockId() {
        return blockId;
    }

    /** @return whether the box lists resolved issues */
    boolean resolved() {
        return resolved;
    }

    @Override
    public boolean needsProgram() {
        return true;
    }

    /** Without the chart's program the legacy filter shows nothing. */
    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        return load(new ChartSpaceBlockContext(info, demographicNo, ""));
    }

    @Override
    public RowBlockDto load(ChartSpaceBlockContext context) {
        LoggedInInfo info = context.loggedInInfo();
        // The issues are diagnoses: the box checks their own object for the patient, beyond the
        // endpoint's chart checks and the legacy navbar gate (the legacy box has no check of its own).
        if (!securityInfoManager.hasPrivilege(info, "_casemgmt.issues", SecurityInfoManager.READ,
                String.valueOf(context.demographicNo()))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<CaseManagementIssue> issues = caseManagementManager.getIssues(context.demographicNo());
        String program = context.programId() == null ? "" : context.programId();
        issues = caseManagementManager.filterIssues(info, info.getLoggedInProviderNo(),
                issues == null ? new ArrayList<>() : issues, program);
        List<RowBlockDto.Row> rows = new ArrayList<>();
        Set<Long> listed = new HashSet<>();
        for (CaseManagementIssue issue : issues == null ? List.<CaseManagementIssue>of() : issues) {
            if (issue.getIssue() == null || CPP_CODES.contains(issue.getIssue().getCode()) || issue.isResolved() != resolved) {
                continue;
            }
            // The legacy unresolved box lists an issue once however often it is linked; the resolved box does not.
            if (!resolved && !listed.add(issue.getIssue_id())) {
                continue;
            }
            String description = issue.getIssue().getDescription() == null ? "" : issue.getIssue().getDescription();
            rows.add(new RowBlockDto.Row(description, "", "", description, "", List.of()));
        }
        return RowBlockDto.of(rows);
    }
}
