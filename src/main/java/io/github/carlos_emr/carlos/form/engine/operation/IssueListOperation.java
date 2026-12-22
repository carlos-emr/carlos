/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/**
 * Issues of the chart, unresolved ones first, then the latest changed first. When the user may not read some of those that
 * were asked for, every row says {@code withheld}, and without any other row the answer is a refusal.
 */
@Component
class IssueListOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "issue.list@1").needs("_eChart", "r").needs("_casemgmt.issues", "r")
            .optional(ValueType.TEXTS, "codes").option(ValueType.BOOLEAN, "resolved")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "system", "description").gives(ValueType.DATE, "date")
            .gives(ValueType.BOOLEAN, "resolved", "acute", "certain", "major", WITHHELD).rows();

    private final ChartNoteReader chart;

    IssueListOperation(SecurityInfoManager security, ChartNoteReader chart) {
        super(CONTRACT, security);
        this.chart = chart;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var codes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        codes.addAll(input.texts("codes"));
        var issues = chart.issues(context, (Boolean) input.values().get("resolved"));
        Predicate<CaseManagementIssue> asked = found -> !input.values().containsKey("codes") || codes.contains(Objects.toString(found.getIssue().getCode(), ""));
        var rows = issues.readable().stream().filter(asked)
                .sorted(Comparator.comparing(CaseManagementIssue::isResolved)
                        .thenComparing(CaseManagementIssue::getUpdate_date, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(CaseManagementIssue::getId))
                .map(found -> new Row().text("code", found.getIssue().getCode()).text("system", found.getIssue().getType())
                        .text("description", found.getIssue().getDescription()).date("date", found.getUpdate_date()).put("resolved", found.isResolved())
                        .put("acute", found.isAcute()).put("certain", found.isCertain()).put("major", found.isMajor())).toList();
        return readable(rows, issues.withheld().stream().anyMatch(asked));
    }
}
