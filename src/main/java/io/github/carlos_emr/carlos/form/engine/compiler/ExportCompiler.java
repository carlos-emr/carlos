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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.plan.ExportFormat;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolve every link at installation. A repeating answer needs a format that can express rows. */
final class ExportCompiler {
    private ExportCompiler() { }

    static Map<String, ExportFormat> compile(Cursor source, Map<String, Question> questions) throws SpecException {
        var result = new LinkedHashMap<String, ExportFormat>();
        for (var format : source.at("exports").entries()) {
            var fields = new ArrayList<ExportFormat.Field>();
            var names = new HashSet<String>();
            for (var field : format.at("fields").entries()) {
                String name = field.at("name").text();
                if (!names.add(name)) throw field.error(Code.REFERENCE, "Duplicate element");
                var answer = field.at("answer");
                var list = integerList(field, names);
                String omitCode = field.at("omitCode").text();
                if (answer.exists()) checkType(field, scalar(questions, answer), omitCode);
                var scale = field.at("scale");
                var lines = new ArrayList<String>();
                for (var line : field.at("textLines").entries()) {
                    if (!text(scalar(questions, line))) throw line.error(Code.REFERENCE, "Expected a text question");
                    lines.add(line.text());
                }
                var ticks = new ArrayList<ExportFormat.Tick>();
                for (var tick : field.at("firstTicked").entries()) {
                    var item = tick.at("answer");
                    if (scalar(questions, item).type() != Question.Type.BOOLEAN)
                        throw item.error(Code.REFERENCE, "Expected a boolean question");
                    ticks.add(new ExportFormat.Tick(item.text(), tick.at("code").text()));
                }
                var codes = new LinkedHashMap<String, String>();
                for (var code : field.at("codes").entries()) codes.put(code.key(), code.text());
                fields.add(new ExportFormat.Field(name, answer.text(), field.at("patient").text(),
                        field.at("number").text(), field.at("date").text(), List.copyOf(ticks),
                        Map.copyOf(codes), field.at("ifUnticked").text(), field.at("unassessed").text(),
                        List.copyOf(lines), list, omitCode, scale.exists() ? new ExportFormat.Scale(
                                scale.number("factor", 0), scale.number("below", 0)) : null));
            }
            result.put(format.key(), new ExportFormat(format.at("title").text(), format.at("element").text(),
                    format.at("namespace").text(), "latestOfEach".equals(format.at("records").text()),
                    format.flag("allFieldsRequired", false), List.copyOf(fields)));
        }
        return Collections.unmodifiableMap(result);
    }

    private static ExportFormat.IntegerList integerList(Cursor field, Set<String> names) throws SpecException {
        var list = field.at("integerList");
        if (!list.exists()) return null;
        var slots = new ArrayList<String>();
        slots.add(field.at("name").text());
        for (var slot : list.at("following").entries()) {
            if (!names.add(slot.text())) throw slot.error(Code.REFERENCE, "Duplicate element");
            slots.add(slot.text());
        }
        int min = list.number("minimum", 0);
        int max = list.number("maximum", 0);
        if (min > max) throw list.error(Code.REFERENCE, "Reversed integer range");
        return new ExportFormat.IntegerList(List.copyOf(slots), min, max);
    }

    private static boolean text(Question question) {
        return question.type() == Question.Type.STRING || question.type() == Question.Type.TEXT;
    }

    private static void checkType(Cursor field, Question question, String omitCode) throws SpecException {
        var numeric = "wholeText".equals(field.at("number").text()) ? Question.Type.STRING : Question.Type.DECIMAL;
        if (field.at("number").exists() && question.type() != numeric
                || field.at("date").exists() && question.type() != Question.Type.DATE
                || field.at("integerList").exists() && !text(question)
                || omitCode != null && question.options().stream().noneMatch(option -> omitCode.equals(option.code())))
            throw field.error(Code.REFERENCE, "Conversion does not match the question type");
    }

    private static Question scalar(Map<String, Question> questions, Cursor answer) throws SpecException {
        var question = questions.get(answer.text());
        if (question == null || question.group() != null) throw answer.error(Code.REFERENCE, "Expected a scalar question");
        return question;
    }
}
