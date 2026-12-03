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

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.security.SecurityManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Vector;

/**
 * A ChartSpace history box (#4349): the patient's notes filed under one CPP issue, such as Social
 * History or Risk Factors. One class serves all of them; {@link ChartSpaceCppBlocks} registers one
 * bean per issue.
 *
 * <p>It reads what the legacy box reads ({@code CaseManagementView?method=listNotes}): the active
 * notes linked to the issue (not archived, latest revision of each note), in the legacy order
 * (position, then newest observation date), filtered by the chart's CAISI program when there is
 * one. It makes the legacy box's checks: {@code _casemgmt.notes} read for the patient, the
 * role-based read of {@code _<issue code>}, and for four of the boxes a {@code _newCasemgmt.*}
 * object privilege. ({@code _eChart} and {@code _demographic} reads are already checked by the
 * shared endpoint.) A box the user may not read answers {@link BlockStatus#NO_ACCESS}.</p>
 *
 * <p>Notes are read-only here. A row shows the note's first line; the whole note is its tooltip.
 * Rows have no link, since the legacy box opens an inline editor rather than a page.</p>
 *
 * @since 2026-12-03
 */
public class CppNoteBlockLoader implements ChartSpaceBlockLoader {

    /** Longest tooltip, in characters: a whole note can be very long. */
    static final int MAX_HINT_LENGTH = 2000;

    private final String blockId;
    private final String issueCode;
    private final String objectPrivilege;
    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;
    private final RoleChecks roles;

    /**
     * @param blockId               the block id in layouts and on the page
     * @param issueCode             the CPP issue code, such as {@code SocHistory}
     * @param objectPrivilege       the extra legacy object privilege ({@code _newCasemgmt.riskFactors}),
     *                              or {@code null} when the legacy box has none
     * @param securityInfoManager   patient-level privilege checks
     * @param caseManagementManager the notes
     * @param roles                 the legacy role-based checks
     */
    CppNoteBlockLoader(String blockId, String issueCode, String objectPrivilege, SecurityInfoManager securityInfoManager,
                       CaseManagementManager caseManagementManager, RoleChecks roles) {
        this.blockId = blockId;
        this.issueCode = issueCode;
        this.objectPrivilege = objectPrivilege;
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
        this.roles = roles;
    }

    @Override
    public String blockId() {
        return blockId;
    }

    /** @return the CPP issue code the box lists */
    public String issueCode() {
        return issueCode;
    }

    /** @return the extra legacy object privilege the box checks, or {@code null} */
    String objectPrivilege() {
        return objectPrivilege;
    }

    @Override
    public boolean needsProgram() {
        return true;
    }

    /** Without the request's role names the role-based checks cannot pass: no access. */
    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        return load(new ChartSpaceBlockContext(info, demographicNo, ""));
    }

    @Override
    public RowBlockDto load(ChartSpaceBlockContext context) {
        LoggedInInfo info = context.loggedInInfo();
        String patient = String.valueOf(context.demographicNo());
        if (!securityInfoManager.hasPrivilege(info, "_casemgmt.notes", "r", patient)
                || !roles.hasReadAccess("_" + issueCode, context.roleNames())
                || (objectPrivilege != null && !roles.hasObjectPrivilege(objectPrivilege, context.roleNames()))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        String providerNo = info.getLoggedInProviderNo();
        List<Issue> issues = caseManagementManager.getIssueInfoByCode(providerNo, new String[]{issueCode});
        if (issues == null || issues.isEmpty()) {
            return RowBlockDto.of(List.of());
        }
        String[] issueIds = issues.stream().map(issue -> String.valueOf(issue.getId())).toArray(String[]::new);
        List<CaseManagementNote> notes = caseManagementManager.getActiveNotes(info, patient, issueIds);
        String program = context.programId();
        // As the legacy box: no program (or "0") means no program filter.
        if (program != null && !program.isBlank() && !"0".equals(program)) {
            notes = caseManagementManager.filterNotes(info, providerNo, notes, program);
        }
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (CaseManagementNote note : notes == null ? List.<CaseManagementNote>of() : notes) {
            String text = note.getNote() == null ? "" : note.getNote().strip();
            if (text.isEmpty()) {
                continue;
            }
            String hint = text.length() > MAX_HINT_LENGTH ? text.substring(0, MAX_HINT_LENGTH) + "…" : text;
            rows.add(new RowBlockDto.Row(firstLine(text), "", "", hint, "", List.of()));
        }
        return RowBlockDto.of(rows);
    }

    /** The note's first line, with "…" when more lines follow. */
    static String firstLine(String text) {
        int end = text.indexOf('\n');
        if (end < 0) {
            return text;
        }
        return text.substring(0, end).strip() + " …";
    }

    /** The legacy role-based checks, so a unit test can supply them. */
    interface RoleChecks {

        /** {@code SecurityManager.hasReadAccess}, as the legacy box checks {@code _<issue code>}. */
        boolean hasReadAccess(String objectName, String roleNames);

        /** {@code OscarRoleObjectPrivilege.checkPrivilege}, as the legacy box checks {@code _newCasemgmt.*}. */
        boolean hasObjectPrivilege(String objectName, String roleNames);
    }

    /** The legacy implementations of {@link RoleChecks}. */
    static final class LegacyRoleChecks implements RoleChecks {

        @Override
        public boolean hasReadAccess(String objectName, String roleNames) {
            return new SecurityManager().hasReadAccess(objectName, roleNames);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean hasObjectPrivilege(String objectName, String roleNames) {
            Vector<Object> privilege = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
            return OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) privilege.get(0),
                    (List<String>) privilege.get(1));
        }
    }
}
