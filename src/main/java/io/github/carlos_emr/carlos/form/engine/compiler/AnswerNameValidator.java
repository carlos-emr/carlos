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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Choice;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks the names of the answers that a report lists behind the form. There the reader has nothing but the name: with the topic alone a tick
 * at "no" says the opposite, and with one name for two answers it says nothing.
 */
final class AnswerNameValidator {
    private static final Pattern BLANKS = Pattern.compile("\\s+");
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final Checker check;
    private final Map<String, Question> questions;
    /** Words that tell an option from the others that it excludes, in the language of the questions. */
    private final Map<String, List<String>> options = new HashMap<>();

    AnswerNameValidator(Checker check, List<Choice> choices) {
        this.check = check;
        questions = check.scope().names().questions();
        for (var choice : choices) {
            if (choice.mirror() || choice.members().size() < 2) continue;
            var names = choice.members().stream().map(member -> words(name(questions.get(member), check.language()))).toList();
            int topic = topic(names);
            for (int i = 0; i < names.size(); i++) options.computeIfAbsent(choice.members().get(i), _ -> new ArrayList<>()).addAll(names.get(i).subList(topic, names.get(i).size()));
        }
    }

    /** @param list answers without a place, each with an {@code item} and perhaps a {@code label} */
    void validate(Cursor list) throws SpecException {
        for (String language : check.languages()) {
            var said = new HashMap<String, String>();
            for (var entry : list.entries()) {
                if (!isListed(entry)) continue;
                String item = entry.text("item", "");
                var label = entry.at("label");
                String name = label.exists() ? check.wording(label.node(), language) : name(questions.get(item), language);
                String other = said.putIfAbsent(BLANKS.matcher(name.strip().toLowerCase(Locale.ROOT)).replaceAll(" "), item);
                if (other != null) throw (label.exists() ? label : entry).error(Code.COVERAGE, "gives \"" + item + "\" the same name as \"" + other + "\", so nobody can tell the two answers apart");
            }
        }
        for (var entry : list.entries()) {
            var label = entry.at("label");
            if (!label.exists() || !isListed(entry)) continue;
            var missing = new ArrayList<>(options.getOrDefault(entry.text("item", ""), List.of()));
            String name = check.wording(label.node(), check.language());
            missing.removeAll(new HashSet<>(words(name)));
            if (!missing.isEmpty()) {
                throw label.error(Code.COVERAGE, "names \"" + entry.text("item", "") + "\" \"" + name + "\" and leaves out \"" + String.join(" ", missing) + "\", which tells this option from the others");
            }
        }
    }

    /** An answer that the package always leaves out needs no name, unless it is hidden: then the paper lists it all the same. */
    private boolean isListed(Cursor entry) {
        var question = questions.get(entry.text("item", ""));
        return entry.at("when").exists() || !"omit".equals(entry.text("print", "list")) || question.isHidden() && question.keptGroup() != KeptGroup.DETAILS;
    }

    /** The words of a question on paper when the report gives it no others. */
    private String name(Question question, String language) {
        if (question.text() != null && !question.text().isBlank()) return question.text();
        JsonNode label = question.control().source().path("label");
        return label.isMissingNode() || label.has("value") ? question.linkId() : check.wording(label, language);
    }

    /** Number of words that all names begin with. */
    private static int topic(List<List<String>> names) {
        int length = 0;
        while (true) {
            int next = length;
            if (names.stream().anyMatch(name -> name.size() <= next) || names.stream().map(name -> name.get(next)).distinct().count() > 1) return length;
            length++;
        }
    }

    private static List<String> words(String text) {
        var words = BETWEEN_WORDS.splitAsStream(text.toLowerCase(Locale.ROOT)).filter(word -> !word.isEmpty()).toList();
        // Signs like + and ++ are names as well.
        return words.isEmpty() ? List.of(text.strip()) : words;
    }
}
