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
package io.github.carlos_emr.carlos.form.engine.report;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.math.BigDecimal;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Everything a report turns into text: values, package wording, answers as a reader sees them, and the engine's own words. */
final class ReportValues {
    private static final String WORDS = "native-forms/report";
    private final FormPlan plan;
    private final String language;
    private final EvaluationContext context;
    private final Locale locale;
    private final ResourceBundle words;

    ReportValues(ReportRequest request) {
        plan = request.plan();
        context = request.context();
        language = Objects.requireNonNullElse(request.language(), plan.language());
        locale = Locale.forLanguageTag(language);
        words = ResourceBundle.getBundle(WORDS, locale, ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    FormPlan plan() {
        return plan;
    }

    String language() {
        return language;
    }

    EvaluationContext context() {
        return context;
    }

    /** One of the engine's own phrases in the language of the form. */
    String word(String key, Object... arguments) {
        return new MessageFormat(words.getString(key), locale).format(arguments);
    }

    Expression expression(Located node) {
        Expression compiled = plan.reports().expressions().get(node.pointer());
        if (compiled == null) throw new IllegalStateException("reports.json " + node.pointer() + " has no compiled expression");
        return compiled;
    }

    Object evaluate(Located node, EvaluationContext scope) {
        return node.present() ? expression(node).evaluate(scope) : null;
    }

    /** True without a condition. A condition with a missing value does not hold. */
    boolean holds(Located node, String condition, EvaluationContext scope) {
        return !node.has(condition) || Boolean.TRUE.equals(evaluate(node.at(condition), scope));
    }

    /** Value of an expression as text; a plain date question keeps the way its control writes dates. */
    String text(Located node, EvaluationContext scope) {
        Object value = evaluate(node, scope);
        Question question = node.node().size() == 1 ? plan.questions().get(node.node().path("item").asText()) : null;
        return value instanceof LocalDate date && question != null ? dateFormat(question).format(date) : text(value);
    }

    String text(Object value) {
        return switch (value) {
            case null -> "";
            case BigDecimal number -> number.toPlainString();
            case Boolean flag -> word(flag ? "yes" : "no");
            case List<?> list -> list.stream().filter(Objects::nonNull).map(this::text).collect(Collectors.joining(", "));
            default -> value.toString();
        };
    }

    String message(Located node, EvaluationContext scope) {
        JsonNode source = node.node();
        if (source.has("text")) return wording(source.get("text").asText(), name -> text(node.at("with").at(name), scope));
        return source.has("value") ? text(node.at("value"), scope) : source.asText("");
    }

    String message(Message message) {
        if (message == null) return "";
        if (message.literal() != null) return message.literal();
        if (message.value() != null) return text(message.value().evaluate(context));
        return wording(message.key(), name -> message.with().containsKey(name) ? text(message.with().get(name).evaluate(context)) : "");
    }

    private String wording(String key, Function<String, String> places) {
        String text = plan.locales().getOrDefault(language, Map.of()).get(key);
        if (text == null) text = plan.locales().getOrDefault(plan.language(), Map.of()).getOrDefault(key, key);
        var result = new StringBuilder();
        int from = 0;
        for (int open; (open = text.indexOf('{', from)) >= 0 && text.indexOf('}', open) > 0; ) {
            int close = text.indexOf('}', open);
            result.append(text, from, open).append(places.apply(text.substring(open + 1, close)));
            from = close + 1;
        }
        return result.append(text.substring(from)).toString();
    }

    /** Wording of a question, or the accessible name of its control, or its link id. */
    String label(Question question) {
        if (question.text() != null && !question.text().isBlank()) return question.text();
        JsonNode label = question.control() == null ? null : question.control().source().get("label");
        if (label == null || label.has("value")) return question.linkId();
        return message(new Located(label, ""), context);
    }

    /** An answer as a reader sees it. A stored value that the question cannot express is shown as it is stored. */
    String shown(Question question, Answer answer) {
        if (answer == null || !answer.isRecorded()) return "";
        String text = answer.text();
        if (answer.state() == Answer.State.UNREPRESENTED) return text;
        return switch (question.type()) {
            case BOOLEAN -> word(Boolean.parseBoolean(text) ? "yes" : "no");
            case DATE -> dateFormat(question).format(LocalDate.parse(text));
            case CHOICE -> question.options().stream().filter(option -> text.equals(option.code())).map(Question.Option::display)
                    .filter(display -> display != null && !display.isBlank()).findFirst().orElse(text);
            default -> text;
        };
    }

    static String control(Question question) {
        if (question.control() != null && question.control().control() != null) return question.control().control();
        return switch (question.type()) {
            case BOOLEAN -> "checkbox";
            case TEXT -> "textarea";
            case CHOICE -> "select";
            default -> "text";
        };
    }

    private static DateTimeFormatter dateFormat(Question question) {
        JsonNode date = question.control() == null ? null : question.control().source().get("date");
        String order = date == null ? "year-first" : date.path("order").asText("year-first");
        String separator = date == null ? "-" : date.path("separator").asText("year-first".equals(order) ? "-" : "/");
        return DateTimeFormatter.ofPattern(String.join("'" + separator + "'", switch (order) {
            case "day-first" -> List.of("dd", "MM", "uuuu");
            case "month-first" -> List.of("MM", "dd", "uuuu");
            default -> List.of("uuuu", "MM", "dd");
        }));
    }
}
