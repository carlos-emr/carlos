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
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.plan.ExportFormat;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ResourceBundle;
import java.util.Set;

/** Explain absent elements from the authorized revision and the writer's actual missing list. */
final class XmlExportReview {
    private XmlExportReview() { }

    /** Only package identifiers and fixed explanations belong here. Never copy values into this report. */
    static String describe(ExportedForm saved, ExportFormat format, List<String> missing,
                           boolean include, ResourceBundle messages) {
        var absent = Set.copyOf(missing);
        var reasons = new LinkedHashMap<String, List<String>>();
        var defaults = new ArrayList<String>();
        for (var field : format.fields()) {
            if (field.unassessed() != null) {
                defaults.add(field.name());
                continue;
            }
            var names = field.integerList() == null ? List.of(field.name()) : field.integerList().names();
            for (String name : names) {
                if (!absent.contains(name)) continue;
                String reason = absent.contains(field.name()) ? reason(saved.record(), field) : "LIST_TOO_SHORT";
                String source = field.patient() != null ? field.patient() : field.answer();
                if (!field.ticks().isEmpty())
                    source = String.join(", ", field.ticks().stream().map(ExportFormat.Tick::answer).toList());
                reasons.computeIfAbsent(reason, key -> new ArrayList<>()).add(name + " <- " + source);
            }
        }
        if (missing.isEmpty() && defaults.isEmpty()) return "";
        var text = new StringBuilder();
        if (!missing.isEmpty()) {
            text.append(messages.getString(include ? "forms.review.included" : "forms.review.withheld")).append('\n');
            text.append(messages.getString("forms.review.missing")).append(" (").append(missing.size()).append(")\n");
        }
        text.append(messages.getString("forms.review.scope")).append('\n');
        if (!defaults.isEmpty()) reasons.put("NO_SOURCE_QUESTION", defaults);
        reasons.forEach((code, lines) -> {
            text.append('\n').append(code).append(" (").append(lines.size()).append(")\n")
                    .append(messages.getString("forms.review." + code)).append('\n');
            for (String line : lines) text.append("  ").append(line).append('\n');
        });
        return text.toString();
    }

    private static String reason(StoredRecord record, ExportFormat.Field field) {
        if (field.patient() != null) return "PATIENT_FACT_UNAVAILABLE";
        var answers = record.answers().values();
        if (!field.ticks().isEmpty()) {
            boolean marked = false;
            for (var tick : field.ticks()) {
                if (record.unreadable().contains(tick.answer())) return "UNREADABLE";
                var answer = answers.getOrDefault(tick.answer(), Answer.NULL);
                if (answer.state() == Answer.State.UNREPRESENTED) return "RECORDED_NOT_USABLE";
                if (Answer.YES.equals(answer)) marked = true;
            }
            return marked ? "CONFLICTING_SELECTION" : "NO_SELECTION";
        }
        if (record.unreadable().contains(field.answer())) return "UNREADABLE";
        var answer = answers.getOrDefault(field.answer(), Answer.NULL);
        if (!answer.isRecorded()) return "NOT_RECORDED";
        if (field.integerList() != null) return "LIST_NOT_USABLE";
        if (answer.text().equals(field.omitCode())) return "UNSET_CODE";
        return "RECORDED_NOT_USABLE";
    }
}
