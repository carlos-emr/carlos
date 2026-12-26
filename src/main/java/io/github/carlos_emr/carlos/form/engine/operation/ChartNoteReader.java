/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Issues and notes that the user may read in the chart: patient, program, role and section are all checked, as the chart does. */
@Component
class ChartNoteReader {
    private final CaseManagementManager chart;
    private final EctProgramManager programs;
    private final SecurityInfoManager security;

    ChartNoteReader(CaseManagementManager chart, EctProgramManager programs, SecurityInfoManager security) {
        this.chart = chart;
        this.programs = programs;
        this.security = security;
    }

    /** Entries that the user may read, and those that exist besides them. Of the latter only the fact may be told. */
    record Part<T>(List<T> readable, List<T> withheld) { }

    /** @param resolved null for both kinds */
    Part<CaseManagementIssue> issues(OperationContext context, Boolean resolved) {
        var program = program(context);
        var stored = chart.getIssues(context.demographicNo(), resolved).stream().filter(found -> found.getIssue() != null).toList();
        var readable = chart.filterIssues(context.user(), context.user().getLoggedInProviderNo(), new ArrayList<>(stored), program).stream()
                .filter(found -> mayRead(context, found.getIssue())).toList();
        return part(stored, readable);
    }

    /** Current notes under one issue. An issue code that this clinic does not have gives none. */
    Part<CaseManagementNote> notes(OperationContext context, String code) {
        var program = program(context);
        var issue = chart.getIssueByCode(code);
        if (issue == null) return new Part<>(List.of(), List.of());
        if (!mayRead(context, issue)) throw new SecurityException("missing required sec object (_casemgmt.notes)");
        var stored = chart.getActiveNotes(context.user(), Integer.toString(context.demographicNo()), new String[] {issue.getId().toString()}).stream()
                .filter(note -> !note.isArchived()).toList();
        var readable = chart.filterNotes(context.user(), context.user().getLoggedInProviderNo(), stored, program).stream().filter(note -> !note.isLocked()).toList();
        return part(stored, readable);
    }

    private static <T> Part<T> part(List<T> stored, List<T> readable) {
        return new Part<>(readable, stored.stream().filter(one -> readable.stream().noneMatch(shown -> shown == one)).toList());
    }

    private boolean mayRead(OperationContext context, Issue issue) {
        return issue.getCode() != null
                && ChartIssueAccess.canReadIssueCode(security, context.user(), Integer.toString(context.demographicNo()), issue.getCode());
    }

    private String program(OperationContext context) {
        var provider = context.user().getLoggedInProviderNo();
        if (!chart.isClientInProgramDomain(provider, Integer.toString(context.demographicNo()))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return EctProgram.programFor(programs, provider);
    }
}
