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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Current notes under the named issues, for example the risk factors of the chart, in the order of the chart. Locked notes are withheld. */
@Component
class NoteByIssueOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "note.byIssue@1").needs("_eChart", "r").needs("_casemgmt.notes", "r")
            .fixed(ValueType.TEXTS, "issues").givesNumber(ValueType.TEXT, "issue").gives(ValueType.TEXT, "text", "provider").gives(ValueType.DATE, "date")
            .gives(ValueType.BOOLEAN, WITHHELD).rows();

    private final ChartNoteReader chart;

    NoteByIssueOperation(SecurityInfoManager security, ChartNoteReader chart) {
        super(CONTRACT, security);
        this.chart = chart;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var rows = new ArrayList<Row>();
        boolean withheld = false;
        for (var issue : input.texts("issues")) {
            var notes = chart.notes(context, issue);
            withheld |= !notes.withheld().isEmpty();
            notes.readable().stream().filter(note -> Row.blankToNull(note.getNote()) != null).forEach(note -> rows.add(new Row().text("issue", issue)
                    .text("text", note.getNote()).text("provider", note.getProviderName()).date("date", note.getObservation_date())));
        }
        return readable(rows, withheld);
    }
}
