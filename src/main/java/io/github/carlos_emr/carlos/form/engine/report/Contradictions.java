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
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest.Cell;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Answers that exclude each other and are both stored as yes, as the earlier program allowed. Nobody can tell from the record
 * which one is right, so the paper marks all of them and says that they contradict each other.
 */
final class Contradictions {
    private Contradictions() { }

    /** The remarks of the request, and one for each of these answers that names the others. */
    static Map<Cell, String> remarks(ReportValues values, ReportRequest request) {
        var remarks = new HashMap<>(request.remarks());
        Behaviour behaviour = values.plan().behaviour();
        for (Behaviour.Choice choice : behaviour == null ? List.<Behaviour.Choice>of() : behaviour.choices()) {
            if (choice.mirror()) continue;
            String group = values.plan().questions().get(choice.members().getFirst()).group();
            if (group == null) add(values, remarks, choice.members(), null, request.answers().values());
            else for (Answers.Row row : request.answers().rows().getOrDefault(group, List.of())) add(values, remarks, choice.members(), row.key(), row.values());
        }
        return remarks;
    }

    private static void add(ReportValues values, Map<Cell, String> remarks, List<String> members, String row, Map<String, Answer> answers) {
        List<String> chosen = members.stream().filter(member -> Answer.YES.equals(answers.get(member))).toList();
        if (chosen.size() < 2) return;
        for (String member : chosen) {
            String others = chosen.stream().filter(other -> !other.equals(member)).map(other -> values.label(values.plan().questions().get(other))).collect(Collectors.joining(", "));
            remarks.merge(new Cell(member, row), values.word("contradicts", others), (one, other) -> one + "; " + other);
        }
    }
}
