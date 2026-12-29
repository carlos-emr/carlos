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
                boolean whole = field.at("number").exists();
                boolean date = field.at("date").exists();
                if (answer.exists() || whole || date) {
                    var question = scalar(questions, answer);
                    var numeric = "wholeText".equals(field.at("number").text()) ? Question.Type.STRING : Question.Type.DECIMAL;
                    if (whole && question.type() != numeric || date && question.type() != Question.Type.DATE)
                        throw field.error(Code.REFERENCE, "Conversion does not match the question type");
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
                fields.add(new ExportFormat.Field(name, answer.text(), field.at("patient").text(), whole, date,
                        List.copyOf(ticks), Map.copyOf(codes), field.at("ifUnticked").text()));
            }
            result.put(format.key(), new ExportFormat(format.at("title").text(), format.at("element").text(),
                    format.at("namespace").text(), "latestOfEach".equals(format.at("records").text()), List.copyOf(fields)));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Question scalar(Map<String, Question> questions, Cursor answer) throws SpecException {
        var question = questions.get(answer.text());
        if (question == null || question.group() != null) throw answer.error(Code.REFERENCE, "Expected a scalar question");
        return question;
    }
}
